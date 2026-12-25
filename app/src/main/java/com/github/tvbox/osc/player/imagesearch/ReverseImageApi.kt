package com.github.tvbox.osc.player.imagesearch

import com.github.catvod.net.OkHttp
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.LOG
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.util.Collections

/**
 * 识图二合一之二：找图出处（反向识图），跟 avscan 的找片并列。
 *
 * 1.94：识图页顶上 找片 / 找图出处 切换；播放页 🔍 截帧、分享图进来都能切。
 * 找图走多个服务并行（有兜底：一个挂了只回其他的结果）：
 * - IQDB（iqdb.org）：免费、不用 key，搜 Danbooru / Gelbooru / Sankaku /
 *   yande.re / e-shuushuu / Zerochan / Konachan 等图站，POST 传图回 HTML，
 *   每条一个 div>table，里面有 "NN% similarity"、图站链接和缩略图。
 * - SauceNAO（saucenao.com）：要用户自己填免费 Key（跟 AI 助手填 key 一个
 *   路子，saucenao.com 注册就有，免费每天 200 次），POST 传图回 JSON，
 *   results[].header.similarity + data.ext_urls。没填 key 就只用 IQDB。
 * - trace.moe：免费、不用 key，认动漫截图（哪部番、哪集、几分几秒），
 *   POST 原图 JPEG 回 JSON；similarity 是 0~1；429/402 是免费额度用尽。
 *   实测云端一次搜要 75 秒以上（海外慢），手机上应该快得多，超时 120 秒。
 * - Yandex：免费、不用 key，multipart POST 传图回结果页，cbirSites.sites
 *   里是出处（标题/链接/缩略图/域名），没有相似度分数，只当候选。
 * - 百度识图：免费、不用 key，先 POST /upload 拿结果页链接，再 GET 结果页
 *   解析 window.cardData（same/simipic 两档），simipic 有 firstUrl 再跟
 *   一次拿更多相似图；没有相似度分数，只当候选。
 * - 谷歌智能镜头：结果页要 JS 渲染，接口解析不到，不进并行——只做上传这一步
 *   拿 vsrid 链接，调用方用应用内浏览器打开看结果（见 openLens）。
 * ascii2d 试过：POST 直接回 Cloudflare 403（带 token 也一样），App 里
 * 过不去，不要了。
 *
 * IQDB 跟 avscan 一个毛病：任何图都回一堆低分结果，必须按相似度分档显示，
 * 不许假装搜到了——分档照抄 ImageSearchApi（>=85 可信 / >=70 参考）。
 * 没分数的服务（Yandex / 百度）排在有分数的后面，显示“候选”不写分数。
 * 缩略图走 OkHttp 内存直取（不落盘），回调跑在后台线程，调用方自己贴回主线程。
 */
object ReverseImageApi {

    /** 识图页的模式：找片（avscan）/ 找图出处（反搜）。播放页弹窗和分享页共用。 */
    enum class ImageSearchMode { VIDEO, REVERSE }

    /** 反搜服务：前五个走接口并行，谷歌智能镜头走浏览器（见 openLens）。
     * 每个都能单独开关（KV 存，默认全开；SauceNAO 还要填 Key 才跑）。 */
    enum class ReverseService(val key: String, val label: String) {
        IQDB("iqdb", "IQDB"),
        SAUCENAO("saucenao", "SauceNAO"),
        TRACEMOE("tracemoe", "trace.moe"),
        YANDEX("yandex", "Yandex"),
        BAIDU("baidu", "百度"),
        LENS("lens", "谷歌智能镜头"),
    }

    data class ReverseMatch(
        val title: String,
        val url: String,
        val similarity: Double,
        val service: String,
        val thumb: String,
        /** 附加信息：trace.moe 是“第 N 集 mm:ss-mm:ss”，Yandex/百度是域名/来源。 */
        val extra: String = "",
    )

    /** 回调跑在后台线程，调用方自己 post 回主线程（仿 ImageSearchApi 的回调套路）。 */
    interface SearchCallback {
        fun onSuccess(results: List<ReverseMatch>, ms: Long)
        fun onError(message: String)
    }

    private const val IQDB_BASE = "https://iqdb.org"
    private const val SAUCENAO_BASE = "https://saucenao.com"
    private const val TRACEMOE_API = "https://api.trace.moe/search?anilistInfo"
    private const val YANDEX_SEARCH = "https://yandex.com/images/search"
    private const val BAIDU_UPLOAD = "https://graph.baidu.com/upload"
    private const val LENS_UPLOAD = "https://lens.google.com/v3/upload"
    private const val READ_TIMEOUT_MS = 60_000L
    private const val TRACEMOE_TIMEOUT_MS = 120_000L
    private const val JOIN_TIMEOUT_MS = 120_000L

    const val UA = ImageSearchApi.UA

    /** 桌面浏览器 UA：Yandex / 百度 / Lens 的结果页按桌面版解析，手机 UA 会换版式。 */
    private const val BROWSER_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    /** 最近一次反搜用的原图（截帧 JPEG），反搜历史存缩略图用；只在 search() 入口写。 */
    @Volatile
    var lastQueryJpg: ByteArray? = null
        private set

    fun isServiceEnabled(service: ReverseService): Boolean =
        KV.get(HawkConfig.REV_SVC_PREFIX + service.key, true)

    fun setServiceEnabled(service: ReverseService, enabled: Boolean) {
        KV.put(HawkConfig.REV_SVC_PREFIX + service.key, enabled)
    }

    /** SauceNAO 免费 Key：用户自己填，不填就只用 IQDB。 */
    fun sauceNaoKey(): String = KV.get(HawkConfig.SAUCENAO_API_KEY, "")

    fun setSauceNaoKey(value: String) {
        KV.put(HawkConfig.SAUCENAO_API_KEY, value.trim())
    }

    private fun shortErr(e: Exception): String {
        return e.javaClass.simpleName + "：" + (e.message ?: "").take(60)
    }

    private fun fmtTime(sec: Double): String {
        val s = sec.toInt().coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    /**
     * 上传一张 JPEG 找图出处。已勾选的接口服务并行，有分数的按相似度倒序在前、
     * 没分数的（Yandex / 百度）当候选排在后面，按链接去重、只留前 12。
     * 全部失败才回错，一个失败只回其他的结果（有兜底）。
     * 谷歌智能镜头不进并行（结果页要 JS，解析不到），走 openLens 单独打开。
     */
    fun search(jpgBytes: ByteArray, callback: SearchCallback) {
        if (jpgBytes.size < 100) {
            callback.onError("图片太小或读不出来")
            return
        }
        lastQueryJpg = jpgBytes
        val tasks = ArrayList<Pair<String, () -> List<ReverseMatch>>>()
        if (isServiceEnabled(ReverseService.IQDB)) tasks.add("IQDB" to { searchIqdb(jpgBytes) })
        val key = sauceNaoKey()
        if (isServiceEnabled(ReverseService.SAUCENAO) && key.isNotBlank()) {
            tasks.add("SauceNAO" to { searchSauceNao(jpgBytes, key) })
        }
        if (isServiceEnabled(ReverseService.TRACEMOE)) tasks.add("trace.moe" to { searchTraceMoe(jpgBytes) })
        if (isServiceEnabled(ReverseService.YANDEX)) tasks.add("Yandex" to { searchYandex(jpgBytes) })
        if (isServiceEnabled(ReverseService.BAIDU)) tasks.add("百度" to { searchBaidu(jpgBytes) })
        if (tasks.isEmpty()) {
            callback.onError("反搜服务都关了，先勾一个（SauceNAO 还要填 Key）")
            return
        }
        Thread({
            val t0 = System.currentTimeMillis()
            val results = Collections.synchronizedList(ArrayList<ReverseMatch>())
            val errors = Collections.synchronizedList(ArrayList<String>())
            val jobs = ArrayList<Thread>()
            for ((name, block) in tasks) {
                jobs.add(Thread({
                    try {
                        results.addAll(block())
                    } catch (e: Exception) {
                        errors.add(name + "：" + shortErr(e))
                        LOG.i("[revsrch] " + name + " fail " + shortErr(e))
                    }
                }, "revsrch-" + name))
            }
            jobs.forEach { it.start() }
            jobs.forEach { it.join(JOIN_TIMEOUT_MS) }
            val scored = results.filter { it.similarity > 0 }.sortedByDescending { it.similarity }
            val unscored = results.filter { it.similarity <= 0 }
            val merged = (scored + unscored)
                .distinctBy { if (it.url.isNotEmpty()) it.url else it.title + it.similarity }
                .take(12)
            val cost = System.currentTimeMillis() - t0
            LOG.i("[revsrch] done " + merged.size + " 条 " + cost + "ms err=" + errors.joinToString("；"))
            if (merged.isEmpty()) {
                callback.onError(if (errors.isEmpty()) "没搜到" else errors.joinToString("；"))
            } else {
                callback.onSuccess(merged, cost)
            }
        }, "revsrch-search").start()
    }

    /** IQDB：POST 传图，回 HTML 结果页。 */
    private fun searchIqdb(jpgBytes: ByteArray): List<ReverseMatch> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "shot.jpg", jpgBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
            .build()
        val request = Request.Builder()
            .url("$IQDB_BASE/")
            .post(body)
            .addHeader("User-Agent", UA)
            .addHeader("Referer", "$IQDB_BASE/")
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()
        OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            return parseIqdb(res.body.string())
        }
    }

    /**
     * IQDB 结果页：每条一个 div>table，
     * <tr><td class='image'><a href='图站链接'><img src='缩略图' alt='Rating: .. Tags: ..'>
     * <tr><td><img class='service-icon'>图站名
     * <tr><td>WxH [分级]
     * <tr><td>NN% similarity
     * 只认带 similarity 的表，没相似度的不要。
     */
    private fun parseIqdb(html: String): List<ReverseMatch> {
        val out = ArrayList<ReverseMatch>()
        val doc = Jsoup.parse(html)
        val simRe = Regex("(\\d+(?:\\.\\d+)?)%")
        for (table in doc.select("div > table")) {
            val simCell = table.select("td:contains(similarity)").firstOrNull() ?: continue
            val sim = simRe.find(simCell.text())?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val link = table.select("td.image a[href]").firstOrNull() ?: continue
            val url = link.attr("href").trim()
            if (url.isEmpty()) continue
            val img = table.select("td.image img[src]").firstOrNull()
            val thumbRaw = img?.attr("src")?.trim().orEmpty()
            val serviceCell = table.select("td:has(img.service-icon)").firstOrNull()
            val service = serviceCell?.ownText()?.trim().orEmpty().ifEmpty { "IQDB" }
            val alt = img?.attr("alt")?.trim().orEmpty()
            val title = alt.removePrefix("Rating:").trim().take(120).ifEmpty { service }
            out.add(
                ReverseMatch(
                    title = title,
                    url = url,
                    similarity = sim,
                    service = "IQDB · $service",
                    thumb = thumbRaw,
                ),
            )
        }
        return out
    }

    /** SauceNAO：POST 传图，回 JSON（output_type=2）。 */
    private fun searchSauceNao(jpgBytes: ByteArray, apiKey: String): List<ReverseMatch> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "shot.jpg", jpgBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
            .build()
        val url = "$SAUCENAO_BASE/search.php?output_type=2&numres=8&db=999&api_key=" + apiKey
        val request = Request.Builder()
            .url(url)
            .post(body)
            .addHeader("User-Agent", UA)
            .addHeader("Accept", "application/json")
            .build()
        OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            return parseSauceNao(res.body.string())
        }
    }

    /**
     * SauceNAO JSON：header.status 非 0 是报错（没 key 是 -1，key 错、超限
     * 也有对应文案），results[] 每条 header.similarity 是字符串分数、
     * header.thumbnail 是缩略图、data.ext_urls[0] 是出处链接、data.title
     * 没有时拿 member_name / source 顶。
     */
    private fun parseSauceNao(json: String): List<ReverseMatch> {
        val out = ArrayList<ReverseMatch>()
        val root = JSONObject(json)
        val header = root.optJSONObject("header")
        if (header != null && header.optInt("status", -1) != 0) {
            throw IllegalStateException(header.optString("message", "SauceNAO 报错").take(80))
        }
        val results = root.optJSONArray("results") ?: return out
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val h = item.optJSONObject("header") ?: continue
            val sim = h.optString("similarity", "0").toDoubleOrNull() ?: 0.0
            val thumb = h.optString("thumbnail", "")
            val d = item.optJSONObject("data") ?: continue
            val title = d.optString("title", "").ifEmpty {
                d.optString("member_name", "").ifEmpty { d.optString("source", "") }
            }.take(120)
            val urls = d.optJSONArray("ext_urls")
            val url = if (urls != null && urls.length() > 0) urls.optString(0, "") else ""
            if (url.isEmpty() && title.isEmpty()) continue
            out.add(
                ReverseMatch(
                    title = title.ifEmpty { "SauceNAO" },
                    url = url,
                    similarity = sim,
                    service = "SauceNAO",
                    thumb = thumb,
                ),
            )
        }
        return out
    }

    /**
     * trace.moe：POST 原图 JPEG（Content-Type: image/jpeg），回 JSON。
     * result[] 每条：anilist.title（native/romaji/english/chinese）、
     * anilist.id、episode、from/to（秒）、similarity（0~1）、image（预览图）。
     * 429/402 是免费额度用尽。云端实测一次搜要 75 秒以上（海外慢），
     * 手机上应该快得多；这里超时 120 秒。
     */
    private fun searchTraceMoe(jpgBytes: ByteArray): List<ReverseMatch> {
        val request = Request.Builder()
            .url(TRACEMOE_API)
            .post(jpgBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
            .addHeader("User-Agent", UA)
            .addHeader("Content-Type", "image/jpeg")
            .addHeader("Accept", "application/json")
            .build()
        OkHttp.client(TRACEMOE_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code == 429 || res.code == 402) {
                throw IllegalStateException("trace.moe 免费额度用尽，请稍后再试")
            }
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            return parseTraceMoe(res.body.string())
        }
    }

    private fun parseTraceMoe(json: String): List<ReverseMatch> {
        val out = ArrayList<ReverseMatch>()
        val root = JSONObject(json)
        val err = root.optString("error", "")
        if (err.isNotEmpty()) throw IllegalStateException("trace.moe：" + err.take(80))
        val results = root.optJSONArray("result") ?: return out
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val sim = row.optDouble("similarity", 0.0) * 100
            val anilist = row.optJSONObject("anilist") ?: continue
            val id = anilist.optInt("id", 0)
            val t = anilist.optJSONObject("title")
            val title = (t?.optString("chinese", "")?.takeIf { it.isNotEmpty() }
                ?: t?.optString("native", "")?.takeIf { it.isNotEmpty() }
                ?: t?.optString("romaji", "")?.takeIf { it.isNotEmpty() }
                ?: t?.optString("english", "")?.takeIf { it.isNotEmpty() }
                ?: row.optString("filename", "")).take(120)
            if (title.isEmpty()) continue
            val ep = row.optInt("episode", 0)
            val from = row.optDouble("from", 0.0)
            val to = row.optDouble("to", 0.0)
            val extra = buildString {
                if (ep > 0) append("第").append(ep).append("集")
                if (from > 0 || to > 0) {
                    if (isNotEmpty()) append(" ")
                    append(fmtTime(from))
                    if (to > from) append("-").append(fmtTime(to))
                }
            }
            out.add(
                ReverseMatch(
                    title = title,
                    url = if (id > 0) "https://anilist.co/anime/$id" else "",
                    similarity = sim,
                    service = "trace.moe",
                    thumb = row.optString("image", ""),
                    extra = extra,
                ),
            )
        }
        return out
    }

    /**
     * Yandex：multipart POST 传图（upfile），回结果页 HTML；结果在
     * div.Root[id^=ImagesApp-] 的 data-state 里（initialState.cbirSites.sites，
     * 每条 title/url/domain/thumb/originalImage）。注意 data-state 有好几个，
     * 取 Root 那个才有结果。没有相似度分数，只当候选。
     */
    private fun searchYandex(jpgBytes: ByteArray): List<ReverseMatch> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("prg", "1")
            .addFormDataPart("upfile", "image.png", jpgBytes.toRequestBody("image/png".toMediaTypeOrNull()))
            .build()
        val request = Request.Builder()
            .url("$YANDEX_SEARCH?rpt=imageview&cbir_page=sites")
            .post(body)
            .addHeader("User-Agent", BROWSER_UA)
            .addHeader("Accept", "text/html,application/xhtml+xml")
            .build()
        OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            return parseYandex(res.body.string())
        }
    }

    private fun parseYandex(html: String): List<ReverseMatch> {
        val doc = Jsoup.parse(html)
        val root = doc.select("div.Root[id^=ImagesApp-]").firstOrNull()
            ?: throw IllegalStateException("Yandex 结果页结构变了")
        val stateRaw = root.attr("data-state")
        if (stateRaw.isEmpty()) throw IllegalStateException("Yandex 结果页结构变了")
        val sites = JSONObject(stateRaw)
            .optJSONObject("initialState")
            ?.optJSONObject("cbirSites")
            ?.optJSONArray("sites") ?: return emptyList()
        val out = ArrayList<ReverseMatch>()
        for (i in 0 until sites.length()) {
            val site = sites.optJSONObject(i) ?: continue
            val title = Jsoup.parse(site.optString("title", "")).text().trim().take(120)
            val url = site.optString("url", "").trim()
            if (title.isEmpty() || url.isEmpty()) continue
            val thumbRaw = site.optJSONObject("thumb")?.optString("url", "").orEmpty()
            val thumb = if (thumbRaw.startsWith("//")) "https:" + thumbRaw else thumbRaw
            out.add(
                ReverseMatch(
                    title = title,
                    url = url,
                    similarity = 0.0,
                    service = "Yandex",
                    thumb = thumb,
                    extra = site.optString("domain", "").trim(),
                ),
            )
        }
        return out
    }

    /**
     * 百度识图：先 POST /upload 拿结果页链接，再 GET 结果页解析
     * window.cardData（same/simipic 两档），simipic 有 firstUrl 再跟一次
     * 拿更多相似图。status==1 且 msg==Reject 是百度拒了上传；结果页是
     * /errpage 也是拒了。没有相似度分数，只当候选。
     */
    private fun searchBaidu(jpgBytes: ByteArray): List<ReverseMatch> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("from", "pc")
            .addFormDataPart("image", "image.png", jpgBytes.toRequestBody("image/png".toMediaTypeOrNull()))
            .build()
        val request = Request.Builder()
            .url(BAIDU_UPLOAD)
            .post(body)
            .addHeader("User-Agent", BROWSER_UA)
            .addHeader("Acs-Token", "")
            .addHeader("Referer", "https://graph.baidu.com/")
            .addHeader("Origin", "https://graph.baidu.com")
            .build()
        val resultUrl: String
        OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            val payload = JSONObject(res.body.string())
            val status = payload.optInt("status", -1)
            if (status == 1 && payload.optString("msg", "") == "Reject") {
                throw IllegalStateException("百度识图拒绝了图片上传，请稍后重试或更换图片")
            }
            if (status != 0) throw IllegalStateException("百度识图返回异常")
            resultUrl = payload.optJSONObject("data")?.optString("url", "").orEmpty()
        }
        if (resultUrl.isEmpty() || !resultUrl.startsWith("https://graph.baidu.com/")) {
            throw IllegalStateException("百度识图返回异常")
        }
        if ("/errpage" in resultUrl) {
            throw IllegalStateException("百度识图拒绝了图片上传，请稍后重试或更换图片")
        }
        val cards = parseBaiduCards(fetchString(resultUrl))
        if (cards.any { it.optString("cardName", "") == "noresult" }) return emptyList()
        val out = ArrayList<ReverseMatch>()
        out.addAll(parseBaiduCardList(cards))
        val simFirst = cards.firstOrNull { it.optString("cardName", "") == "simipic" }
            ?.optJSONObject("tplData")?.optString("firstUrl", "").orEmpty()
        if (simFirst.startsWith("https://graph.baidu.com/")) {
            try {
                val more = JSONObject(fetchString(simFirst))
                val list = more.optJSONObject("data")?.optJSONArray("list")
                if (list != null) out.addAll(parseBaiduItems(list))
            } catch (e: Exception) {
                LOG.i("[revsrch] baidu simipic fail " + shortErr(e))
            }
        }
        return out
    }

    private fun fetchString(url: String): String {
        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("User-Agent", BROWSER_UA)
            .addHeader("Referer", "https://graph.baidu.com/")
            .build()
        OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
            if (res.code != 200) throw IllegalStateException("HTTP " + res.code)
            return res.body.string()
        }
    }

    /** window.cardData = [...]：按方括号配对取整段 JSON 数组。 */
    private fun parseBaiduCards(html: String): List<JSONObject> {
        val idx = html.indexOf("window.cardData")
        if (idx < 0) throw IllegalStateException("百度结果页结构变了")
        val start = html.indexOf('[', idx)
        if (start < 0) throw IllegalStateException("百度结果页结构变了")
        var depth = 0
        var quoted = false
        var escaped = false
        var end = -1
        for (i in start until html.length) {
            val c = html[i]
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
                continue
            }
            when (c) {
                '"' -> quoted = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        end = i + 1
                        break
                    }
                }
            }
        }
        if (end < 0) throw IllegalStateException("百度结果页结构变了")
        val arr = JSONArray(html.substring(start, end))
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }

    private fun parseBaiduCardList(cards: List<JSONObject>): List<ReverseMatch> {
        val out = ArrayList<ReverseMatch>()
        for (card in cards) {
            val name = card.optString("cardName", "")
            if (name != "same" && name != "simipic") continue
            val list = card.optJSONObject("tplData")?.optJSONArray("list") ?: continue
            out.addAll(parseBaiduItems(list))
        }
        return out
    }

    private fun parseBaiduItems(list: JSONArray): List<ReverseMatch> {
        val out = ArrayList<ReverseMatch>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val rawTitle = when (val t = item.opt("title")) {
                is JSONArray -> if (t.length() > 0) t.optString(0, "") else ""
                is String -> t
                else -> ""
            }
            val urlRaw = item.optString("url", "").ifEmpty { item.optString("fromUrl", "") }
            val url = resolveBaiduUrl(urlRaw)
            val title = Jsoup.parse(rawTitle).text().trim().take(120).ifEmpty { url }
            if (url.isEmpty()) continue
            var thumb = item.optString("image_src", "").ifEmpty { item.optString("thumbUrl", "") }
            if (thumb.startsWith("http://")) {
                val host = try {
                    java.net.URL(thumb).host
                } catch (e: Exception) {
                    ""
                }
                if (host.endsWith(".baidu.com")) thumb = "https:" + thumb.substring(5)
            }
            out.add(
                ReverseMatch(
                    title = title,
                    url = url,
                    similarity = 0.0,
                    service = "百度",
                    thumb = thumb,
                    extra = item.optString("site_name", "")
                        .ifEmpty { item.optString("from", "") }.trim(),
                ),
            )
        }
        return out
    }

    private fun resolveBaiduUrl(raw: String): String {
        val u = raw.trim()
        return when {
            u.startsWith("http://") || u.startsWith("https://") -> u
            u.startsWith("//") -> "https:" + u
            u.startsWith("/") -> "https://www.baidu.com" + u
            u.isEmpty() -> ""
            else -> u
        }
    }

    /**
     * 谷歌智能镜头：multipart POST 上传拿 303 跳转的 vsrid 链接，回调
     * (url, err)——成功时 url 非空，调用方用应用内浏览器打开看结果。
     * 结果页本身要 JS 渲染，接口解析不到，所以不进并行搜索。
     * 云端实测：上传回 303 + vsrid 链接，浏览器打开能出结果页。
     */
    fun openLens(jpgBytes: ByteArray, callback: (String?, String?) -> Unit) {
        Thread({
            try {
                val stcs = System.currentTimeMillis()
                val url = "$LENS_UPLOAD?hl=en&re=df&stcs=$stcs&vpw=1920&vph=1080&ep=subb"
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("encoded_image", "shot.jpg", jpgBytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
                    .build()
                val request = Request.Builder()
                    .url(url)
                    .post(body)
                    .addHeader("User-Agent", BROWSER_UA)
                    .addHeader("Referer", "https://www.google.com/?hl=en")
                    .addHeader("Accept", "text/html,application/xhtml+xml")
                    .build()
                OkHttp.noRedirect(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
                    val loc = res.header("Location").orEmpty()
                    if (loc.contains("vsrid=")) {
                        callback(loc, null)
                    } else {
                        callback(null, "谷歌智能镜头上传失败（HTTP " + res.code + "）")
                    }
                }
            } catch (e: Exception) {
                LOG.i("[revsrch] lens fail " + shortErr(e))
                callback(null, "谷歌智能镜头：" + shortErr(e))
            }
        }, "revsrch-lens").start()
    }

    /**
     * 缩略图内存直取（不落盘）：IQDB 的是站内相对路径（/danbooru/...），
     * SauceNAO 的是绝对地址；相对的补 IQDB 前缀，// 开头的补 https:。
     * trace.moe / Yandex / 百度的缩略图都是绝对地址或 // 开头，直接取。
     * 照 ImageSearchApi.fetchThumb 的路子，进程内缓存超 240 条清空。
     */
    private val thumbCache = LinkedHashMap<String, android.graphics.Bitmap>()

    fun fetchThumb(rawUrl: String, callback: (android.graphics.Bitmap?) -> Unit) {
        val url = when {
            rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
            rawUrl.startsWith("//") -> "https:" + rawUrl
            rawUrl.startsWith("/") -> IQDB_BASE + rawUrl
            rawUrl.isEmpty() -> {
                callback(null)
                return
            }
            else -> rawUrl
        }
        synchronized(thumbCache) {
            thumbCache[url]?.let {
                callback(it)
                return
            }
        }
        Thread({
            try {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("User-Agent", UA)
                    .addHeader("Referer", if (url.contains("saucenao.com")) "$SAUCENAO_BASE/" else "$IQDB_BASE/")
                    .build()
                var done = false
                OkHttp.client(READ_TIMEOUT_MS).newCall(request).execute().use { res ->
                    if (res.code == 200) {
                        val bytes = res.body.bytes()
                        if (bytes.isNotEmpty()) {
                            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (bmp != null) {
                                synchronized(thumbCache) {
                                    if (thumbCache.size > 240) thumbCache.clear()
                                    thumbCache[url] = bmp
                                }
                                callback(bmp)
                                done = true
                            }
                        }
                    }
                    if (!done) callback(null)
                }
            } catch (e: Exception) {
                LOG.e("revsrch", e)
                callback(null)
            }
        }, "revsrch-thumb").start()
    }
}
