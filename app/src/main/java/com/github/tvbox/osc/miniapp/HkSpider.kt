package com.github.tvbox.osc.miniapp

import android.content.Context
import android.util.Log
import com.github.catvod.crawler.Spider
import com.github.tvbox.osc.miniapp.engine.MiniAppEngine
import com.github.tvbox.osc.miniapp.engine.MiniAppListItem
import com.github.tvbox.osc.miniapp.engine.MiniAppRule
import com.github.tvbox.osc.miniapp.engine.headerDimension
import com.github.tvbox.osc.util.DiagLog
import com.github.tvbox.osc.util.Notify
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 1.51 魔影海阔小程序整套逻辑移植：
 * 规则当 [hk] 源，走标准 Spider 接口 + 标准界面（首页/分类/详情/搜索/播放）。
 * 映射照魔影 HkSiteAdapter：home/category/detail/search/player + toVods/pickCards/pickEpisodes。
 * JS 引擎用现成的 MiniAppHost（Rhino，1.49）。旧的 MiniAppRunActivity 已删，不再自绘列表。
 *
 * 魔影的映射要点（HkSiteAdapter）：
 * - home：分类来自规则 class_name/class_url；列表只取卡片（pickCards：先按规则 colType 筛，
 *   再筛掉动作链接 toast/copy/input/confirm/select/download/hiker://empty，最后全量兜底）；
 *   toVods 只收标题+链接都非空的项，无链接的纯文本（“当前选中…”）和搜索入口卡自然被滤掉。
 * - category：find_rule 按分类+页码跑，同样 pickCards + toVods。
 * - detail：detail_find_rule 跑出详情项，pickEpisodes 取剧集（优先 text_5，否则排除
 *   button/input/header/tab/title/text_1 且链接是 http/@lazyRule=/@rule=/js: 的项）。
 * - search：searchFind 跑搜索（为空时 MiniAppEngine 已兜底用 find_rule）。
 * - player：@lazyRule= 走 resolveLazy 解析出直链，@rule= 走 actionForItem。
 */
class HkSpider(
    private val srcKey: String?,
    private val srcApi: String?,
) : Spider() {

    data class DetailSeed(
        val item: MiniAppListItem,
        val detailItems: List<MiniAppListItem>,
        val startIndex: Int = 0,
        val resolvedUrl: String = "",
        val resolvedHeaders: Map<String, String> = emptyMap(),
        val sniffPageUrl: String = "",
    )

    companion object {
        const val SCHEME = "hk://"
        private const val TAG = "hk-spider"
        private const val CACHE_MAX = 600

        /** vod_id -> 列表项，供详情页取标题/海报/集数用（魔影 HkSiteAdapter.CACHE 同款）。 */
        private val CACHE = ConcurrentHashMap<String, MiniAppListItem>()

        // 2.91（主人定：首页/推荐/分类照搬海阔适配 AVBox，详情/播放走 AVBox，
        // 魔影同款分工）：海阔页点开详情时先把详情项种子存这里，AVBox 详情页
        // 按 vod_id 取，不重跑规则、也不把整份规则/长 @rule 链接塞 Intent。
        private val SEEDS = ConcurrentHashMap<String, DetailSeed>()
        private val DETAIL_CACHE = ConcurrentHashMap<String, Pair<Long, String>>()
        private val PLAY_CACHE = ConcurrentHashMap<String, Pair<Long, String>>()
        fun seedDetail(vodId: String, seed: DetailSeed) {
            if (SEEDS.size > 60) SEEDS.clear()
            SEEDS[vodId] = seed
            CACHE[vodId] = seed.item
        }
        fun startIndex(vodId: String?): Int = SEEDS[vodId]?.startIndex ?: 0

        /** 集数项编码：原链接常带 #/$（@rule JS、#isMusic=true#），
         *  vod_play_url 按 #/$ 拆集会拆烂；整项 JSON base64 后只剩安全字符，
         *  playerContent 再解回来走引擎分流。 */
        fun encodeEpisode(item: MiniAppListItem): String {
            val json = item.toJson().toString()
            return "hkep:" + android.util.Base64.encodeToString(
                json.toByteArray(Charsets.UTF_8),
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP,
            )
        }
        fun decodeEpisode(raw: String): MiniAppListItem? {
            if (!raw.startsWith("hkep:")) return null
            return try {
                val json = String(
                    android.util.Base64.decode(raw.removePrefix("hkep:"), android.util.Base64.URL_SAFE),
                    Charsets.UTF_8,
                )
                MiniAppListItem.fromJson(org.json.JSONObject(json))
            } catch (e: Throwable) { null }
        }
        /** 详情项里能当集数/章节/歌曲的项（ViewModel 判断要不要进 AVBox 详情共用）。 */
        fun episodesOf(items: List<MiniAppListItem>): List<MiniAppListItem> {
            val usableItems = items.filter { it.title.isNotBlank() && it.url.isNotBlank() }
            val text5 = usableItems.filter { it.type.trim().equals("text_5", ignoreCase = true) }
            if (text5.isNotEmpty()) return text5
            return usableItems.filter { item ->
                val t = item.type.lowercase()
                if (t.contains("button") || t.contains("input") || t.contains("header") ||
                    t.contains("tab") || t.contains("title") || t == "text_1"
                ) return@filter false
                val u = item.url.trim()
                if (isActionUrl(u)) return@filter false
                u.startsWith("http://") || u.startsWith("https://") ||
                    u.lowercase().startsWith("pics://") || u.startsWith("video://") ||
                    u.contains("@lazyRule=") || u.contains("@rule=") || u.startsWith("js:") ||
                    u.startsWith("hiker://page/")
            }
        }

        fun ruleTitleOf(api: String?): String = (api ?: "").removePrefix(SCHEME).trim()

        fun ruleFor(api: String?): MiniAppRule? {
            val title = ruleTitleOf(api)
            if (title.isEmpty()) return null
            val items = MiniAppStore.items.value
            val item = items.firstOrNull { it.name.trim() == title }
                ?: items.firstOrNull { it.name.trim().equals(title, ignoreCase = true) }
            if (item == null) {
                com.github.tvbox.osc.util.DiagLog.log("hk-rule: not found title=$title store=${items.size}")
                return null
            }
            return try {
                MiniAppRule.fromJson(item.ruleJson)
            } catch (e: Throwable) {
                com.github.tvbox.osc.util.DiagLog.log("hk-rule: parse fail title=$title err=$e")
                null
            }
        }

        fun typeDisplayName(rule: MiniAppRule): String {
            val t = rule.type.trim()
            if (t.isEmpty() || t.equals("other", ignoreCase = true)) return "小程序"
            return t
        }

        /** 魔影 siteOf 同款站名：标题⁽ʰᵏ⁾┃[类型]。 */
        fun siteName(ruleTitle: String, rule: MiniAppRule): String =
            "$ruleTitle⁽ʰᵏ⁾┃[${typeDisplayName(rule)}]"

        internal fun stripHtml(raw: String): String {
            var s = raw.replace(Regex("<[^>]*>"), "")
            s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&#34;", "\"")
            s = s.replace(Regex("[\u200B-\u200D\uFEFF\u0000-\u001F\u007F]"), "")
            s = s.replace(Regex("\\s+"), " ").trim()
            s = s.replace(Regex("^[\u201C\u201D\"'\u2018\u2019]+"), "").trim()
            return s
        }

        internal fun cleanLineName(raw: String): String {
            var s = stripHtml(raw).removePrefix("✓").trim()
            s = s.replace(Regex("[\\[（(]\\s*\\d+\\s*集\\s*[\\]）)]\\s*$"), "").trim()
            return s.replace("#", " ").replace("$", " ")
        }
        internal fun normalizeEpName(raw: String): String {
            var s = stripHtml(raw)
            s = s.replace(Regex("第\\s*0*(\\d+)\\s*集"), "第$1集")
            s = s.replace(Regex("^0+(\\d+)\\s*集$"), "$1集")
            return s.replace("#", " ").replace("$", " ").ifEmpty { "播放" }
        }

        /** 魔影 isActionUrl：动作链接不是内容。 */
        private fun isActionUrl(url: String): Boolean {
            val u = url.trim().lowercase()
            return u.startsWith("toast://") || u.startsWith("copy://") ||
                u.startsWith("input://") || u.startsWith("confirm://") ||
                u.startsWith("select://") || u.startsWith("download://") ||
                u == "hiker://empty"
        }

        private fun usable(item: MiniAppListItem): Boolean =
            item.title.isNotBlank() && item.url.isNotBlank()
    }

    private var rule: MiniAppRule? = null
    private lateinit var engine: MiniAppEngine

    override fun init(context: Context?) {
        super.init(context)
        val ctx = context?.applicationContext ?: context
        if (ctx != null) {
            engine = MiniAppEngine(ctx)
        }
        rule = ruleFor(srcApi)
        siteKey = srcKey
    }

    private fun engineOrNull(): MiniAppEngine? {
        if (::engine.isInitialized) return engine
        val ctx = com.github.tvbox.osc.base.App.getInstance() ?: return null
        engine = MiniAppEngine(ctx); return engine
    }
    private fun ruleOrNull(): MiniAppRule? {
        if (rule == null) rule = ruleFor(srcApi) ?: ruleFor(srcKey)
        return rule
    }

    // ---------- 魔影 pickCards / toVods ----------

    private fun pickCards(items: List<MiniAppListItem>, rule: MiniAppRule): List<MiniAppListItem> {
        if (items.isEmpty()) return emptyList()
        val colType = rule.colType.trim()
        if (colType.isNotEmpty()) {
            val byCol = items.filter { it.type.equals(colType, ignoreCase = true) && usable(it) }
            if (byCol.isNotEmpty()) return byCol
        }
        val noAction = items.filter { usable(it) && !isActionUrl(it.url) }
        if (noAction.isNotEmpty()) return noAction
        return items.filter { usable(it) }
    }

    private fun toVod(item: MiniAppListItem, ruleTitle: String): JSONObject? {
        val id = item.url.trim()
        val name = stripHtml(item.title).trim()
        if (id.isEmpty() || name.isEmpty()) return null
        if (CACHE.size > CACHE_MAX) CACHE.clear()
        CACHE[id] = item
        val j = JSONObject()
        j.put("vod_id", id)
        j.put("vod_name", name)
        j.put("vod_pic", item.pic.trim())
        val remarks = stripHtml(if (item.descMore.isNotEmpty()) item.descMore else item.desc)
        j.put("vod_remarks", remarks)
        j.put("vod_content", stripHtml(item.content))
        j.put("type_name", ruleTitle)
        return j
    }

    private fun toVodList(items: List<MiniAppListItem>, ruleTitle: String): JSONArray {
        val arr = JSONArray()
        for (item in items) {
            toVod(item, ruleTitle)?.let { arr.put(it) }
        }
        return arr
    }

    // ---------- 分类 / 筛选 ----------

    /** 规则 class_name/class_url -> (type_id=classUrl, type_name=className)，魔影 g22.f() 同款。 */
    private fun classesOf(rule: MiniAppRule): List<Pair<String, String>> {
        val names = rule.className.split("&").map { it.trim() }
        val values = rule.classUrl.split("&").map { it.trim() }
        val out = ArrayList<Pair<String, String>>()
        for (i in names.indices) {
            val n = names[i]
            if (n.isEmpty()) continue
            val v = if (i < values.size) values[i] else ""
            out.add(v to n)
        }
        if (out.isEmpty()) out.add("" to rule.title)
        return out
    }

    /**
     * 首页 header 项 -> 标准 filters：{typeId: [{key, name, value: [{n, v}]}]}。
     * 只收 area/year/sort 三个维度；class 维度是分类 tab，不进筛选。
     * tab 行（一项内含 & 分隔的全部选项）拆成多个选项；单项即一个选项。
     */
    private fun filtersOf(items: List<MiniAppListItem>, classes: List<Pair<String, String>>): JSONObject {
        val byDim = LinkedHashMap<String, LinkedHashMap<String, String>>()
        for (item in items) {
            if (item.type != "header") continue
            val dim = headerDimension(item.desc) ?: continue
            if (dim == "class") continue
            val opts = byDim.getOrPut(dim) { LinkedHashMap() }
            if (item.title.contains("&") && item.url.contains("&")) {
                val names = item.title.split("&")
                val values = item.url.split("&")
                for (i in names.indices) {
                    if (i >= values.size) break
                    val n = stripHtml(names[i]).trim()
                    if (n.isNotEmpty()) opts[n] = values[i].trim()
                }
            } else {
                val n = stripHtml(item.title).trim()
                if (n.isNotEmpty()) opts[n] = item.url.trim()
            }
        }
        val filters = JSONObject()
        if (byDim.isEmpty()) return filters
        val arr = JSONArray()
        for ((dim, opts) in byDim) {
            if (opts.isEmpty()) continue
            val f = JSONObject()
            f.put("key", dim)
            f.put("name", when (dim) {
                "area" -> "地区"
                "year" -> "年份"
                "sort" -> "排序"
                else -> dim
            })
            val values = JSONArray()
            for ((n, v) in opts) {
                val o = JSONObject()
                o.put("n", n)
                o.put("v", v)
                values.put(o)
            }
            f.put("value", values)
            arr.put(f)
        }
        for ((typeId, _) in classes) {
            filters.put(typeId, arr)
        }
        return filters
    }

    private fun loadHomeItems(rule: MiniAppRule, page: Int): List<MiniAppListItem>? {
        val eng = engineOrNull() ?: return null
        return when (val res = eng.loadHome(rule, page)) {
            is MiniAppEngine.PageResult.ListPage -> res.items
            is MiniAppEngine.PageResult.Error -> {
                Log.d(TAG, "loadHome fail rule=${rule.title} page=$page err=${res.message}")
                null
            }
        }
    }

    // ---------- Spider 接口 ----------

    override fun homeContent(filter: Boolean): String? {
        val r = ruleOrNull() ?: return null
        val classes = classesOf(r)
        val classArr = JSONArray()
        for ((typeId, typeName) in classes) {
            val c = JSONObject()
            c.put("type_id", typeId)
            c.put("type_name", typeName)
            classArr.put(c)
        }
        val items = loadHomeItems(r, 1) ?: return JSONObject()
            .put("class", classArr)
            .put("filters", JSONObject())
            .put("list", JSONArray()).toString()
        val cards = pickCards(items, r)
        val root = JSONObject()
        root.put("class", classArr)
        root.put("filters", if (filter) filtersOf(items, classes) else JSONObject())
        root.put("list", toVodList(cards, r.title))
        return root.toString()
    }

    override fun homeVideoContent(): String? {
        val r = ruleOrNull() ?: return null
        val items = loadHomeItems(r, 1) ?: return JSONObject().put("list", JSONArray()).toString()
        return JSONObject().put("list", toVodList(pickCards(items, r), r.title)).toString()
    }

    override fun categoryContent(
        tid: String?,
        pg: String,
        filter: Boolean,
        extend: HashMap<String, String>?,
    ): String? {
        val r = ruleOrNull() ?: return null
        val page = pg.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val copy = r.copy()
        if (!tid.isNullOrEmpty()) copy.classUrl = tid
        if (extend != null) {
            for ((k, v) in extend) {
                when (k) {
                    "area" -> copy.areaUrl = v
                    "year" -> copy.yearUrl = v
                    "sort" -> copy.sortUrl = v
                    "class" -> copy.classUrl = v
                }
            }
        }
        val items = loadHomeItems(copy, page) ?: return JSONObject()
            .put("list", JSONArray()).put("page", page).put("pagecount", 9999)
            .put("total", 9999).toString()
        val root = JSONObject()
        root.put("list", toVodList(pickCards(items, copy), r.title))
        root.put("page", page)
        root.put("pagecount", 9999)
        root.put("limit", 20)
        root.put("total", 9999)
        return root.toString()
    }

    // ---------- 详情 / 剧集 ----------

    /** 魔影 pickEpisodes（2.91 扩到 pics/音频/章节，见 episodesOf）。 */
    private fun pickEpisodes(items: List<MiniAppListItem>): List<MiniAppListItem> =
        episodesOf(items)

    override fun detailContent(ids: List<String>?): String? {
        val id = ids?.firstOrNull()?.trim().orEmpty()
        if (id.isEmpty()) return null
        DETAIL_CACHE[srcApi + "|" + id]?.let { (t, v) ->
            if (System.currentTimeMillis() - t < 300_000) return v
        }
        val seed0 = SEEDS[id]
        DiagLog.log("hk-detail: id=$id seed=${seed0 != null} resolved=${seed0?.resolvedUrl?.isNotEmpty()} items=${seed0?.detailItems?.size}")
        val r = ruleOrNull() ?: if (seed0 != null) MiniAppRule().apply { title = ruleTitleOf(srcApi) } else return null
        // 种子在时 detailItems 直接取种子、eng 根本用不上；引擎没就绪也别
        // 因为造一个假引擎把已解析直链挡在详情外（getInstance 为空更不能 !! 崩）。
        val eng = engineOrNull()
            ?: seed0?.let { com.github.tvbox.osc.base.App.getInstance()?.let { ctx -> MiniAppEngine(ctx) } }
            ?: return null
        val item = CACHE[id] ?: MiniAppListItem(url = id)
        val seed = SEEDS[id]
        val detailItems: List<MiniAppListItem> = when {
            seed != null -> seed.detailItems
            id.startsWith("hiker://page/") -> {
                val subRule = eng.routePage(r, id, item) ?: return null
                when (val res = eng.loadHome(subRule, 1)) {
                    is MiniAppEngine.PageResult.ListPage -> res.items
                    is MiniAppEngine.PageResult.Error -> return null
                }
            }
            id.contains("@rule=") || id.contains("@lazyRule=") -> {
                when (val act = eng.actionForItem(r, item, 1)) {
                    is MiniAppEngine.ItemAction.OpenItems -> act.items
                    is MiniAppEngine.ItemAction.OpenList ->
                        when (val res = eng.loadHome(act.rule, 1)) {
                            is MiniAppEngine.PageResult.ListPage -> res.items
                            is MiniAppEngine.PageResult.Error -> return null
                        }
                    is MiniAppEngine.ItemAction.OpenPage -> {
                        val subRule = eng.routePage(r, act.pageUrl, act.item) ?: return null
                        when (val res = eng.loadHome(subRule, 1)) {
                            is MiniAppEngine.PageResult.ListPage -> res.items
                            is MiniAppEngine.PageResult.Error -> return null
                        }
                    }
                    else -> return null
                }
            }
            else -> {
                val dRule = r.copyForDetail(item, 1)
                when (val res = eng.loadHome(dRule, 1)) {
                    is MiniAppEngine.PageResult.ListPage -> res.items
                    is MiniAppEngine.PageResult.Error -> return null
                }
            }
        }
        val vodName = stripHtml(item.title).ifEmpty {
            stripHtml(detailItems.firstOrNull { it.title.isNotBlank() }?.title ?: r.title)
        }
        val vodPic = item.pic.ifEmpty {
            detailItems.firstOrNull { it.pic.isNotBlank() && it.pic != "*" }?.pic ?: ""
        }
        val vodContent = stripHtml(item.content).ifEmpty {
            detailItems.filter { it.type.startsWith("text") || it.type == "long_text" }
                .mapNotNull { stripHtml(it.content.ifEmpty { it.desc }).takeIf { s -> s.isNotEmpty() } }
                .firstOrNull() ?: stripHtml(item.desc)
        }
        // 2.93：详情多线路拆分。线路 tab 只分组，不当集；无 tab 时单线路默认。
        val groups = LinkedHashMap<String, MutableList<MiniAppListItem>>()
        var currentFlag = "默认"
        for (item in detailItems) {
            val t = item.type.lowercase()
            val title = stripHtml(item.title).trim()
            // 2.94 P0：线路 tab 识别放宽——详情里 scroll_button/tab 只要不像集
            // （无 http、无 @lazyRule/@rule/js:/pics/video 直链）都当线路头，
            // 「线路/蓝光/源」关键词只作补充不再是唯一条件；明显不是线路的
            // 简介/评论/推荐类 tab 排除，免得把后面的集数吞进假线路。
            val u = item.url.trim().lowercase()
            val looksEpisode = u.startsWith("http://") || u.startsWith("https://") ||
                u.contains("@lazyrule=") || u.contains("@rule=") || u.startsWith("js:") ||
                u.startsWith("pics://") || u.startsWith("video://")
            val nonLineTab = listOf("简介", "剧情", "评论", "演员", "导演", "推荐", "相关", "详情介绍",
                "正序", "倒序", "排序", "筛选", "搜索", "上一页", "下一页", "翻页")
                .any { title.contains(it) }
            val lineKw = listOf("线路","蓝光","优质","无尽","量子","非凡","极速","高清","超清","原画","备用","主线","副线").any { title.contains(it) }
            // scroll_button/tab 即使用 @lazyRule 切线也是线路头，不当集数。
            val isLineTab = title.isNotEmpty() && !nonLineTab &&
                ((t.contains("scroll_button") || t.contains("tab")) ||
                    (!looksEpisode && (t.contains("button") || (lineKw && !t.startsWith("text_5")))))
            if (isLineTab) {
                currentFlag = cleanLineName(title).ifEmpty { "默认" }
                groups.getOrPut(currentFlag) { mutableListOf() }
            } else if (item in pickEpisodes(listOf(item))) {
                // 线路头没识别出来时两条线的集会混在默认组（第1集出现两次）：
                // 集名在同组重复且不是紧邻重复，就当新一条线拆开。
                val cur = groups.getOrPut(currentFlag) { mutableListOf() }
                if (title.isNotEmpty() && cur.any { stripHtml(it.title).trim() == title } &&
                    stripHtml(cur.lastOrNull()?.title ?: "").trim() != title) {
                    var n = 2; while (groups.containsKey("线路$n")) n++
                    currentFlag = "线路$n"
                    groups.getOrPut(currentFlag) { mutableListOf() }.add(item)
                } else if (cur.none { normalizeEpName(it.title) == normalizeEpName(item.title) && it.url == item.url }) cur.add(item)
            }
        }
        // 种子兜底必须用种子里起播那一项本身（url/标题/extra 与 seedMatches 对得上），
        // 不能用 CACHE 里的种子 item——它的标题被换成了片名，playerContent 里
        // seedMatches 比标题会判不命中，已解析直链就交不出去、又卡回详情。
        // 2.98：未选中的线路 tab（如无尽）页上没有集数，点 tab 跑一遍规则补齐，
        // 否则 AVBox 只剩当前线路（量子）甚至误报“默认”。
        for ((flag, eps) in groups) {
            if (eps.isNotEmpty()) continue
            val tab = detailItems.firstOrNull { stripHtml(it.title).trim() == flag && it.url.isNotBlank() } ?: continue
            try {
                val loaded = when (val act = eng.actionForItem(r, tab, 2)) {
                    is MiniAppEngine.ItemAction.OpenItems -> act.items
                    is MiniAppEngine.ItemAction.OpenList -> when (val res = eng.loadHome(act.rule, 1)) {
                        is MiniAppEngine.PageResult.ListPage -> res.items; else -> emptyList() }
                    is MiniAppEngine.ItemAction.OpenPage -> {
                        val sub = eng.routePage(r, act.pageUrl, act.item)
                        if (sub == null) emptyList() else when (val res = eng.loadHome(sub, 1)) {
                            is MiniAppEngine.PageResult.ListPage -> res.items; else -> emptyList() } }
                    else -> emptyList()
                }
                eps.addAll(pickEpisodes(loaded))
                DiagLog.log("hk-detail: line $flag expanded eps=${eps.size}")
            } catch (e: Throwable) { DiagLog.log("hk-detail: line $flag expand fail $e") }
        }
        if (groups.values.all { it.isEmpty() }) groups["默认"] = pickEpisodes(detailItems).toMutableList()
            .ifEmpty { mutableListOf(seed?.detailItems?.getOrNull(seed.startIndex) ?: item) }
        val flags = groups.filterValues { it.isNotEmpty() }.keys.toList().ifEmpty { listOf("默认") }
        val playUrl = flags.joinToString("$$$") { flag ->
            groups[flag].orEmpty().joinToString("#") { ep ->
                val name = normalizeEpName(ep.title)
                name + "$" + encodeEpisode(ep)
            }
        }
        val vod = JSONObject()
        vod.put("vod_id", id)
        vod.put("vod_name", vodName)
        vod.put("vod_pic", vodPic)
        vod.put("vod_content", vodContent)
        vod.put("vod_remarks", stripHtml(if (item.descMore.isNotEmpty()) item.descMore else item.desc))
        vod.put("type_name", r.title)
        vod.put("vod_play_from", flags.joinToString("$$$"))
        vod.put("vod_play_url", playUrl)
        val out = JSONObject().put("list", JSONArray().put(vod)).toString()
        if (DETAIL_CACHE.size > 60) DETAIL_CACHE.clear()
        DETAIL_CACHE[srcApi + "|" + id] = System.currentTimeMillis() to out
        return out
    }

    // ---------- 搜索 ----------

    private fun searchPage(keyword: String, page: Int): String? {
        val r = ruleOrNull() ?: return null
        val eng = engineOrNull() ?: return null
        return when (val res = eng.search(r, keyword, page)) {
            is MiniAppEngine.PageResult.ListPage -> {
                val root = JSONObject()
                root.put("list", toVodList(pickCards(res.items, r), r.title))
                root.put("page", page)
                root.put("pagecount", 9999)
                root.put("total", 9999)
                root.toString()
            }
            is MiniAppEngine.PageResult.Error -> {
                Log.d(TAG, "search fail rule=${r.title} kw=$keyword err=${res.message}")
                JSONObject().put("list", JSONArray()).toString()
            }
        }
    }

    override fun searchContent(key: String?, quick: Boolean): String? =
        searchPage(key ?: "", 1)

    override fun searchContent(key: String?, quick: Boolean, pg: String?): String? =
        searchPage(key ?: "", pg?.toIntOrNull()?.coerceAtLeast(1) ?: 1)

    // ---------- 播放 ----------

    /** 二级页内容转阅读器载荷：正文 -> novel://，图片集 -> pics://，
     *  都没有就取第一条可播项再分流一次。 */
    private fun chapterJson(ep: MiniAppListItem, items: List<MiniAppListItem>): String? {
        val texts = items.filter { it.type == "long_text" || it.type == "rich_text" }
            .map { stripHtml(it.content.ifEmpty { it.desc }.ifEmpty { it.title }) }
            .filter { it.isNotEmpty() }
        if (texts.isNotEmpty()) {
            val payload = JSONObject()
                .put("title", stripHtml(ep.title))
                .put("content", texts.joinToString("\n\n"))
            return playerJson("novel://" + payload.toString(), emptyMap())
        }
        val pics = items.flatMap { item ->
            when {
                item.url.lowercase().startsWith("pics://") ->
                    item.url.substring(7).split("&&")
                item.type.startsWith("pic_") && item.pic.isNotEmpty() && item.pic != "*" ->
                    listOf(item.pic)
                else -> emptyList()
            }
        }.map { it.trim() }.filter { it.startsWith("http") }
        if (pics.isNotEmpty()) return playerJson("pics://" + pics.joinToString("&&"), emptyMap())
        val first = episodesOf(items).firstOrNull() ?: return null
        val eng = engineOrNull() ?: return null
        val r = ruleOrNull() ?: return null
        return when (val act = eng.actionForItem(r, first, 3)) {
            is MiniAppEngine.ItemAction.Play -> playerJson(act.url, act.headers)
            is MiniAppEngine.ItemAction.OpenPics ->
                playerJson("pics://" + act.urls.joinToString("&&"), emptyMap())
            is MiniAppEngine.ItemAction.SniffPlay -> playerJson(act.pageUrl, act.headers, parse = 1)
            else -> null
        }
    }

    private fun playerJson(url: String, headers: Map<String, String>, parse: Int = 0): String {
        val root = JSONObject()
        root.put("parse", parse)
        root.put("url", url)
        if (headers.isNotEmpty()) {
            val h = JSONObject()
            for ((k, v) in headers) h.put(k, v)
            root.put("header", h)
        }
        return root.toString()
    }

    /** 2.94 P0：种子命中不能只靠 url——多集同 url、靠标题/extra 区分时
     *  只比 url 会播错集。url 相同且标题（都非空时）相同、extra（都非空时）
     *  相同才算命中当前集的已解析地址。 */
    private fun seedMatches(seed: DetailSeed, ep: MiniAppListItem): Boolean {
        val cur = seed.detailItems.getOrNull(seed.startIndex) ?: return false
        if (cur.url != ep.url) return false
        val t1 = stripHtml(cur.title).trim()
        val t2 = stripHtml(ep.title).trim()
        if (t1.isNotEmpty() && t2.isNotEmpty() && t1 != t2) return false
        if (cur.extra.isNotEmpty() && ep.extra.isNotEmpty() && cur.extra != ep.extra) return false
        return true
    }

    /** 2.94 P0：换集/换线取链失败要看得见——Toast + 日志，留在当前页
     *  重试/换线，不静默白屏。返回 null 让播放流程正常收尾。 */
    private fun failPlay(reason: String): String? {
        DiagLog.log("miniapp-play-fail: rule=${rule?.title} $reason")
        Notify.show(reason)
        return null
    }

    override fun playerContent(flag: String?, id: String, vipFlags: List<String>?): String? {
        decodeEpisode(id.trim())?.let { ep ->
            val seed = SEEDS.values.firstOrNull { it.resolvedUrl.isNotEmpty() && seedMatches(it, ep) }
            if (seed != null) { DiagLog.log("hk-play: seed direct url=${seed.resolvedUrl}"); return playerJson(seed.resolvedUrl, seed.resolvedHeaders) }
        }
        val r = ruleOrNull() ?: return failPlay("规则未找到，留在当前页重试或换线")
        val eng = engineOrNull() ?: return failPlay("引擎未就绪，留在当前页重试或换线")
        val raw = id.trim()
        if (raw.isEmpty()) return null
        // 2.91：集数编码解回原项，走引擎完整分流（影视/音乐/漫画/小说/嗅探）。
        decodeEpisode(raw)?.let { ep ->
            val seed = SEEDS.values.firstOrNull { it.resolvedUrl.isNotEmpty() && seedMatches(it, ep) }
            if (seed != null) return playerJson(seed.resolvedUrl, seed.resolvedHeaders)
            val sniffSeed = SEEDS.values.firstOrNull { it.sniffPageUrl.isNotEmpty() && seedMatches(it, ep) }
            if (sniffSeed != null) return playerJson(sniffSeed.sniffPageUrl, emptyMap(), parse = 1)
            val playKey = srcApi + "|" + ep.url + "|" + ep.title
            PLAY_CACHE[playKey]?.let { (t, v) ->
                if (System.currentTimeMillis() - t < 600_000) return v
            }
            return when (val act = eng.actionForItem(r, ep, 3)) {
                is MiniAppEngine.ItemAction.Play -> playerJson(act.url, act.headers).also {
                    if (PLAY_CACHE.size > 200) PLAY_CACHE.clear()
                    PLAY_CACHE[playKey] = System.currentTimeMillis() to it
                }
                is MiniAppEngine.ItemAction.OpenPics ->
                    playerJson("pics://" + act.urls.joinToString("&&"), emptyMap())
                is MiniAppEngine.ItemAction.SniffPlay -> playerJson(act.pageUrl, act.headers, parse = 1)
                is MiniAppEngine.ItemAction.OpenList -> {
                    // 章节页（小说正文/漫画图集常藏在二级页）：跑一页，
                    // long_text 拼 novel://、图片项拼 pics:// 交 AVBox 阅读器。
                    when (val res = eng.loadHome(act.rule, 1)) {
                        is MiniAppEngine.PageResult.ListPage -> chapterJson(ep, res.items)
                        is MiniAppEngine.PageResult.Error -> null
                    }
                }
                is MiniAppEngine.ItemAction.OpenItems -> chapterJson(ep, act.items)
                is MiniAppEngine.ItemAction.OpenPage -> {
                    val sub = eng.routePage(r, act.pageUrl, act.item)
                    if (sub == null) null else when (val res = eng.loadHome(sub, 1)) {
                        is MiniAppEngine.PageResult.ListPage -> chapterJson(ep, res.items)
                        is MiniAppEngine.PageResult.Error -> null
                    }
                }
                else -> null
            } ?: failPlay("这一集取链失败，留在当前页重试或换线")
        }
        if (raw.lowercase().startsWith("pics://")) return playerJson(raw, emptyMap())
        // @lazyRule=：走 resolveLazy 解析出直链（魔影 search/player 同款）。
        if (raw.contains("@lazyRule=")) {
            return when (val lazy = eng.resolveLazy(r, raw)) {
                is MiniAppEngine.LazyResult.Play -> playerJson(lazy.url, lazy.headers)
                is MiniAppEngine.LazyResult.Route -> playerJson(lazy.url, emptyMap(), parse = 1)
                is MiniAppEngine.LazyResult.Error -> failPlay("取链失败：" + lazy.message)
                else -> failPlay("取链失败，留在当前页重试或换线")
            }
        }
        // @rule=：走 actionForItem 解析。
        if (raw.contains("@rule=")) {
            val item = MiniAppListItem(url = raw)
            return when (val act = eng.actionForItem(r, item, 1)) {
                is MiniAppEngine.ItemAction.Play -> playerJson(act.url, act.headers)
                else -> playerJson(raw, emptyMap(), parse = 1)
            }
        }
        // 直链。
        val (url, headers) = eng.playDataForUrl(raw)
        return playerJson(url, headers)
    }
}
