package com.github.tvbox.osc.util

import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.github.catvod.net.OkHttp
import com.github.catvod.utils.Trans
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.regex.Pattern
import javax.net.ssl.SSLException

/**
 * 壳子翻译（搬 muse-build 的 Translator，Liu 2026-12-06）：分类标题、影片卡片标题、详情页导演/演员、
 * 播放页影片标题、简介，显示时实时翻成中文。
 *
 * 只改「显示文字」：搜索/快搜关键词、推送、历史、收藏、链接点击用的都还是原文——Compose 这边显示走
 * [rememberTranslatedText]，点击/搜索仍用数据对象里的原名，天然分开。
 * 接口表 [table] 的先后就是轮询顺序（内置：谷歌词典 → 微软必应网页翻译 → 谷歌 gtx → appworlds，
 * 之后是设置里添加的自定义接口）。勾选按接口 key 存（存的是「没勾的」，新加的接口默认勾上）。
 * 同一条文本按顺序逐个试，前一个翻出来就结束，后面的不请求（不并发竞速）；失败/超时/限流才轮到下一个；
 * 全失败显示原文。连不上（DNS 失败、连接被拒/超时、TLS 被掐）或 429 → 该接口跳过 10 分钟；
 * 连接超时约 2 秒，读超时约 4 秒。
 * 中文字符 ≥30% 不翻；含假名判定为日文（接口 sl/from 均为 auto 自动识别），不受汉字占比限制——日文汉字与
 * 中文同码位，只按汉字占比会把「進撃の巨人」这类误判成中文不翻。纯汉字（无假名）分不出中日，按中文不翻。
 * 结果按原文缓存。先显示原文，译文回来再替换，不阻塞任何加载。浏览器、字幕不做。
 *
 * 与 muse 的差别：muse 是 View 版（bind(TextView) 直接改文字），这里是 Compose 版——[translate] 是挂起函数，
 * 显示位用 rememberTranslatedText 拿译文；合批/去重/缓存/接口健康逻辑照搬，等待位从 Sink 换成
 * CompletableDeferred（显示位滑走被回收时协程取消 → deferred 取消 → 合批时丢弃，同 muse 的 alive 检查）。
 * 设置存储从 Prefers 换成 KV；网络用专用 OkHttpClient（带 AVBox 的 DNS 和代理，但不挂蜘蛛来源拦截器，
 * 免得翻译请求把「真实域名兜底」记的来源冲掉）。
 */
object Translator {

    // ---------------- 接口表 ----------------

    /** 一个翻译接口。 */
    abstract class Api(val key: String, val name: String, val shortName: String, val batch: Boolean) {
        /** 返回译文原样（不判中文）；接口没给出结果返回 null；网络/HTTP 失败抛异常。 */
        abstract fun call(q: String): String?

        open fun isCustom(): Boolean = false
    }

    /** 谷歌 dict-chrome-ex（Liu xHamster 源 g_dict）。 */
    private class GoogleDict : Api("g_dict", "谷歌 词典接口（dict-chrome-ex）", "谷歌词典", true) {
        override fun call(q: String): String? {
            val url = "https://clients5.google.com/translate_a/t".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("client", "dict-chrome-ex")
                .addQueryParameter("sl", "auto")
                .addQueryParameter("tl", "zh-CN")
                .addQueryParameter("q", q)
                .build()
            val r = send(this, Request.Builder().url(url).header("User-Agent", UA).build())
            r.requireJson(this)
            val x = JSONArray(r.body).get(0)
            return if (x is JSONArray) x.optString(0, null) else x.toString()
        }
    }

    /** 谷歌 gtx（Liu xHamster 源 g_gtx）。 */
    private class GoogleGtx : Api("g_gtx", "谷歌 gtx 接口", "谷歌gtx", true) {
        override fun call(q: String): String? {
            val url = "https://translate.googleapis.com/translate_a/single".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("client", "gtx")
                .addQueryParameter("sl", "auto")
                .addQueryParameter("tl", "zh-CN")
                .addQueryParameter("dt", "t")
                .addQueryParameter("q", q)
                .build()
            val r = send(this, Request.Builder().url(url).header("User-Agent", UA).build())
            r.requireJson(this)
            return flatten(JSONArray(r.body).getJSONArray(0))
        }
    }

    /** appworlds（国内可直连，Liu xHamster 源）。 */
    private class Appworlds : Api("appworlds", "appworlds（国内可直连）", "appworlds", true) {
        override fun call(q: String): String? {
            val url = "https://translate.appworlds.cn".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("text", q)
                .addQueryParameter("from", "auto")
                .addQueryParameter("to", "zh-CN")
                .build()
            val r = send(this, Request.Builder().url(url).header("User-Agent", UA).build())
            r.requireOk()
            val j = JSONObject(r.body)
            return if (j.optInt("code") == 200) j.optString("data", null) else null
        }
    }

    /**
     * 微软：必应网页翻译（www.bing.com/translator；国内可能被转到 cn.bing.com——取 token 和翻译都用最终的 host）。
     * 旧的 edge.microsoft.com/translate/auth 免费 token 接口已下线（固定 404），v2 不再用。
     * token 从翻译页取（IG、IID、params_AbusePreventionHelper = [key,"token",有效毫秒]），缓存到过期前 1 分钟
     * （最长 1 小时）；翻译返回不是 JSON 数组（如 {"statusCode":205}）就清 token 重取一次。
     */
    private class Bing : Api("ms_bing", "微软 必应网页翻译（bing.com/translator）", "微软", true) {
        private var host: String? = null
        private var ig: String? = null
        private var iid: String? = null
        private var tkey: String? = null
        private var token: String? = null
        private var until: Long = 0

        @Synchronized
        private fun reset() {
            token = null
            until = 0
        }

        /** {host, IG, IID, key, token} */
        @Synchronized
        private fun auth(): Array<String?> {
            val now = System.currentTimeMillis()
            if (token != null && now < until) return arrayOf(host, ig, iid, tkey, token)
            val req = Request.Builder().url("https://www.bing.com/translator")
                .header("User-Agent", UA)
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .build()
            val r = send(this, req)
            r.requireOk()
            val t = parseAuth(r.body) ?: throw Skip("bing 翻译页里没找到 token")
            host = if (r.host.isNullOrEmpty()) "www.bing.com" else r.host
            ig = t[0]
            iid = t[1]
            tkey = t[2]
            token = t[3]
            val ttl = minOf(t[4].toLong(), 3600000L)
            until = now + maxOf(60000L, ttl - 60000L)
            return arrayOf(host, ig, iid, tkey, token)
        }

        override fun call(q: String): String? {
            for (round in 0 until 2) {
                val a = auth()
                val url = ("https://" + a[0] + "/ttranslatev3").toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("isVertical", "1")
                    .addQueryParameter("IG", a[1])
                    .addQueryParameter("IID", a[2] + ".1")
                    .build()
                val body = FormBody.Builder()
                    .add("fromLang", "auto-detect")
                    .add("to", "zh-Hans")
                    .add("text", q)
                    .add("token", a[4] ?: "")
                    .add("key", a[3] ?: "")
                    .build()
                val req = Request.Builder().url(url)
                    .header("User-Agent", UA)
                    .header("Referer", "https://" + a[0] + "/translator")
                    .post(body)
                    .build()
                val r = send(this, req)
                val b = r.body?.trim() ?: ""
                if (r.code == 200 && b.startsWith("[")) {
                    return JSONArray(b).getJSONObject(0).getJSONArray("translations").getJSONObject(0)
                        .optString("text", null)
                }
                reset()
            }
            return null
        }

        companion object {
            private val P_IG = Pattern.compile("IG:\"([0-9A-Fa-f]+)\"")
            private val P_IID = Pattern.compile("data-iid=\"([^\"]+)\"")
            private val P_APH =
                Pattern.compile("params_AbusePreventionHelper\\s*=\\s*\\[\\s*(\\d+)\\s*,\\s*\"([^\"]+)\"\\s*,\\s*(\\d+)")

            /** 从翻译页 html 取 {IG, IID, key, token, 有效毫秒}；取不全返回 null。 */
            fun parseAuth(html: String?): Array<String>? {
                if (html == null) return null
                val ig = P_IG.matcher(html)
                val iid = P_IID.matcher(html)
                val aph = P_APH.matcher(html)
                if (!ig.find() || !iid.find() || !aph.find()) return null
                return arrayOf(ig.group(1), iid.group(1), aph.group(1), aph.group(2), aph.group(3))
            }
        }
    }

    /** 设置里添加的自定义接口：地址模板 {q}、GET/POST、请求体模板、Content-Type、请求头、结果路径。 */
    class Custom(
        key: String,
        name: String,
        val url: String,
        val method: String,
        val body: String,
        val ctype: String,
        val headers: String,
        val path: String,
        batch: Boolean,
    ) : Api(key, name, name, batch) {

        override fun isCustom(): Boolean = true

        override fun call(q: String): String? {
            val u = fill(url, q)
            val b = Request.Builder().url(u).header("User-Agent", UA)
            for (line in headers.split("\n")) {
                val i = line.indexOf(':')
                if (i > 0) b.header(line.substring(0, i).trim(), line.substring(i + 1).trim())
            }
            if (method == "POST") {
                val type = ctype.ifEmpty { "application/x-www-form-urlencoded" }.toMediaTypeOrNull()
                b.post(fill(body, q).toRequestBody(type))
            }
            val r = send(this, b.build())
            r.requireOk()
            return pick(r.body, path)
        }

        private fun fill(tpl: String, q: String): String {
            if (tpl.isEmpty()) return tpl
            var s = tpl
            if (s.contains("{q:url}")) s = s.replace("{q:url}", urlEnc(q))
            if (s.contains("{q:json}")) s = s.replace("{q:json}", jsonEsc(q))
            if (s.contains("{q}")) s = s.replace("{q}", q)
            return s
        }

        fun validate(): String? {
            if (name.trim().isEmpty()) return "名称不能为空"
            if (url.trim().isEmpty()) return "地址不能为空"
            if (!url.contains("{q}") && !url.contains("{q:url}") && !url.contains("{q:json}") &&
                !body.contains("{q}") && !body.contains("{q:url}") && !body.contains("{q:json}")
            ) return "地址或请求体里要有 {q} 占位"
            if (method == "POST" && body.trim().isEmpty()) return "POST 时请求体不能为空"
            return null
        }

        fun toJson(): JSONObject = JSONObject()
            .put("key", key).put("name", name).put("url", url).put("method", method)
            .put("body", body).put("ctype", ctype).put("headers", headers).put("path", path)
            .put("batch", batch)

        companion object {
            fun fromJson(o: JSONObject): Custom = Custom(
                o.optString("key"), o.optString("name"), o.optString("url"), o.optString("method"),
                o.optString("body"), o.optString("ctype"), o.optString("headers"), o.optString("path"),
                o.optBoolean("batch", false),
            )
        }
    }

    /** 内置接口，顺序 = 轮询顺序（Liu 2026-12-06 11:16 定）。加内置接口：写一个 Api 子类，放进这张表。 */
    private val BUILTIN: List<Api> = listOf(GoogleDict(), Bing(), GoogleGtx(), Appworlds())

    // ---------------- 常量与状态 ----------------

    private const val KEY_ON = "translate_on"
    private const val KEY_OFF = "translate_api_off"
    private const val KEY_CUSTOM = "translate_custom"
    private const val CONNECT_TIMEOUT = 2000
    private const val READ_TIMEOUT = 4000
    private const val CALL_TIMEOUT = 8000

    /** appworlds 服务器本身慢（2026-12-06 实测首字节约 3.5 s、总 4.0–4.6 s），读超时放宽到 7 s，连接超时仍 2 s。 */
    private const val SLOW_READ_TIMEOUT = 7000
    private const val SLOW_CALL_TIMEOUT = 10000
    private const val SKIP_MS = 10 * 60 * 1000L
    private const val MAX_Q = 1000
    private const val SHORT_MAX = 200
    private const val BATCH_MAX = 40
    private const val BATCH_DELAY = 150L
    private const val MAX_INFLIGHT = 2
    const val TEST_TEXT = "Hello, how are you today?"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val CACHE = LruCache<String, String>(800)

    /** 接口 key → 跳过到这个时间点（连不上 / 429）。 */
    private val DEAD = ConcurrentHashMap<String, Long>()

    /** 已确认连得上的接口（收到过 HTTP 响应）。没确认的接口同一时刻只让一个请求去探，其余直接轮到下一个。 */
    private val REACHED: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val PROBING: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // 以下三个只在主线程读写
    private val WAIT = HashMap<String, MutableList<CompletableDeferred<String?>>>()
    private val QUEUE = LinkedHashSet<String>()
    private val POOL = Executors.newFixedThreadPool(MAX_INFLIGHT + 1)

    @Volatile
    private var handler: Handler? = null

    @Volatile
    private var client: OkHttpClient? = null

    @Volatile
    private var slowClient: OkHttpClient? = null

    @Volatile
    private var customsCache: List<Custom>? = null

    // 只在主线程读写
    private var flushPosted = false
    private var inflight = 0

    /** 自定义接口「测试」结果回调（主线程）。 */
    fun interface TestCallback {
        fun onResult(ok: Boolean, message: String)
    }

    // ---------------- 设置 ----------------

    fun isOn(): Boolean = KV.get(KEY_ON, false)

    fun setOn(on: Boolean) {
        KV.put(KEY_ON, on)
        _onFlow.value = on
        onFlowSynced = true
        resetHealth()
    }

    // 开关状态流：Compose 显示位收集它，设置里一开/关，已显示的标题立刻跟着翻/还原。
    private val _onFlow = kotlinx.coroutines.flow.MutableStateFlow(false)

    @Volatile
    private var onFlowSynced = false

    val onFlow: kotlinx.coroutines.flow.StateFlow<Boolean>
        get() {
            if (!onFlowSynced) {
                _onFlow.value = isOn()
                onFlowSynced = true
            }
            return _onFlow
        }

    /** 清掉「跳过 10 分钟」等记录（开关翻译、在接口弹窗点确定时调用——比如刚开/关了 VPN）。 */
    fun resetHealth() {
        DEAD.clear()
        REACHED.clear()
    }

    /** 全部接口：内置在前（固定顺序），自定义在后（添加顺序）。 */
    fun table(): List<Api> = BUILTIN + customs()

    private fun offKeys(): MutableSet<String> {
        val set = HashSet<String>()
        try {
            val a = JSONArray(KV.get(KEY_OFF, "[]"))
            for (i in 0 until a.length()) set.add(a.optString(i))
        } catch (ignored: Exception) {
        }
        return set
    }

    private fun saveOff(off: Set<String>) {
        KV.put(KEY_OFF, JSONArray(off).toString())
    }

    fun isEnabled(api: Api): Boolean = !offKeys().contains(api.key)

    /** 勾选/取消；取消后一个都不剩就拒绝并返回 false。 */
    fun setEnabled(key: String, on: Boolean): Boolean {
        val off = offKeys()
        if (on) {
            off.remove(key)
        } else {
            off.add(key)
            var any = false
            for (a in table()) if (!off.contains(a.key)) any = true
            if (!any) return false
        }
        saveOff(off)
        return true
    }

    /** 按表的顺序列出勾选了的接口；万一一个都没勾（比如删掉了唯一勾选的自定义接口），按全选处理。 */
    private fun chosen(): List<Api> {
        val off = offKeys()
        val all = table()
        val list = all.filter { !off.contains(it.key) }
        return list.ifEmpty { all }
    }

    fun getApiSummary(): String = chosen().joinToString("、") { it.shortName }

    @Synchronized
    fun customs(): List<Custom> {
        customsCache?.let { return it }
        val list = ArrayList<Custom>()
        try {
            val a = JSONArray(KV.get(KEY_CUSTOM, "[]"))
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i)
                if (o != null && o.optString("key").isNotEmpty()) list.add(Custom.fromJson(o))
            }
        } catch (ignored: Exception) {
        }
        return list.toList().also { customsCache = it }
    }

    fun newCustomKey(): String = "c_" + System.currentTimeMillis()

    /** 新增或按 key 覆盖一个自定义接口（新增的默认勾选）。 */
    @Synchronized
    fun saveCustom(c: Custom) {
        val list = ArrayList(customs())
        var replaced = false
        for (i in list.indices) {
            if (list[i].key == c.key) {
                list[i] = c
                replaced = true
            }
        }
        if (!replaced) list.add(c)
        storeCustoms(list)
        DEAD.remove(c.key)
        REACHED.remove(c.key)
    }

    @Synchronized
    fun deleteCustom(key: String) {
        val list = ArrayList(customs())
        list.removeAll { it.key == key }
        storeCustoms(list)
        val off = offKeys()
        if (off.remove(key)) saveOff(off)
        DEAD.remove(key)
    }

    private fun storeCustoms(list: List<Custom>) {
        val a = JSONArray()
        for (c in list) {
            try {
                a.put(c.toJson())
            } catch (ignored: JSONException) {
            }
        }
        KV.put(KEY_CUSTOM, a.toString())
        customsCache = list.toList()
    }

    /** 自定义接口「测试」：用一句英文直接调这个接口（不走轮询，不影响跳过记录），结果回主线程。 */
    fun test(c: Custom, cb: TestCallback) {
        POOL.execute {
            val t0 = System.currentTimeMillis()
            var ok: Boolean
            var msg: String
            try {
                val out = (c.call(TEST_TEXT) ?: "").trim()
                val ms = System.currentTimeMillis() - t0
                ok = hasCjk(out)
                msg = (if (ok) "成功（" else "返回了结果，但没有中文（") + ms + " ms）：" + snippet(out)
            } catch (e: Throwable) {
                ok = false
                msg = "失败：" + describe(e)
            }
            main().post { cb.onResult(ok, msg) }
        }
    }

    // ---------------- 显示钩子（Compose） ----------------

    /** 已缓存的译文（没有返回 null）。显示位先拿它，避免已翻过的标题再闪一下原文。 */
    fun cached(raw: String?): String? {
        if (raw.isNullOrEmpty() || !isOn()) return null
        return CACHE.get(raw.trim())
    }

    /**
     * 翻一条显示文字：不需要翻 / 没开 / 全失败返回 null（调用方保持原文）。
     * 短文本走合批（150ms 内收集、最多 2 批在途），长文本（简介）立即翻。调用协程被取消
     * （显示位滑走回收）时等待位一并取消，合批时会把没人等的丢掉，不白发请求。
     */
    suspend fun translate(raw: String?): String? {
        val text = raw ?: return null
        if (!isOn() || !needs(text)) return null
        CACHE.get(text.trim())?.let { return it }
        val deferred = CompletableDeferred<String?>()
        main().post { request(text, deferred) }
        return try {
            deferred.await()
        } catch (e: CancellationException) {
            deferred.cancel()
            throw e
        }
    }

    /**
     * 只翻 full 里的 part（播放页标题里的片名），其余（集名等）不动；翻不出来原样返回 full。
     */
    suspend fun translatePart(full: String?, part: String?): String {
        val all = full ?: return ""
        val p = part?.trim().orEmpty()
        if (!isOn() || p.isEmpty() || !all.contains(p) || !needs(p)) return all
        val out = translate(p) ?: return all
        return all.replace(p, out.replace('\n', ' '))
    }

    // ---------------- 调度（主线程） ----------------

    private fun main(): Handler {
        handler?.let { return it }
        return Handler(Looper.getMainLooper()).also { handler = it }
    }

    private fun request(text: String, deferred: CompletableDeferred<String?>) {
        val key = text.trim()
        CACHE.get(key)?.let {
            deferred.complete(it)
            return
        }
        val existing = WAIT[key]
        if (existing != null) {
            existing.add(deferred)
            return
        }
        WAIT[key] = mutableListOf(deferred)
        if (key.length <= SHORT_MAX && !key.contains('\n')) {
            QUEUE.add(key)
            if (!flushPosted) {
                flushPosted = true
                main().postDelayed({ flush() }, BATCH_DELAY)
            }
        } else {
            val apis = chosen()
            POOL.execute {
                val out = translateLong(key, apis)
                main().post { deliver(key, out) }
            }
        }
    }

    /** 列表短文本合批：发之前先把已经滑走（没有活着的显示位）的丢掉，同时最多 2 批在途，防滑动时请求风暴。 */
    private fun flush() {
        flushPosted = false
        val apis = chosen()
        while (inflight < MAX_INFLIGHT && QUEUE.isNotEmpty()) {
            val batch = ArrayList<String>()
            var chars = 0
            val it = QUEUE.iterator()
            while (it.hasNext() && batch.size < BATCH_MAX) {
                val key = it.next()
                if (!anyAlive(key)) {
                    it.remove()
                    WAIT.remove(key)?.forEach { d -> d.complete(null) }
                    continue
                }
                if (batch.isNotEmpty() && chars + key.length + 1 > MAX_Q) break
                it.remove()
                batch.add(key)
                chars += key.length + 1
            }
            if (batch.isEmpty()) continue
            inflight++
            POOL.execute {
                val res = translateBatch(batch, apis)
                main().post {
                    inflight--
                    for (key in batch) deliver(key, res[key])
                    if (QUEUE.isNotEmpty() && !flushPosted) flush()
                }
            }
        }
    }

    private fun anyAlive(key: String): Boolean {
        val list = WAIT[key] ?: return false
        return list.any { it.isActive }
    }

    private fun deliver(key: String, out: String?) {
        if (out != null) CACHE.put(key, out)
        val list = WAIT.remove(key) ?: return
        val result = if (isOn()) out else null
        for (d in list) d.complete(result)
    }

    // ---------------- 翻译（后台线程） ----------------

    /**
     * 中文字符 ≥30% 不翻（同 Liu 源）；纯数字/符号不翻。
     * 日文（2026-12-08）：含假名即按日文翻，不看汉字占比——日文标题/简介汉字常占三成以上，
     * 只按汉字占比会误判成中文。假名是日文独有（中文文本基本不出现），误判面小；
     * 纯汉字无假名（如「進撃巨人」）与中文分不开，仍按中文不翻。
     * 中点「・」(U+30FB) 不算假名（见 isKana）：中文名也带它（如「约翰・列侬」），
     * 单独出现不触发翻译；日文标题基本都有其他假名，不受影响。
     */
    fun needs(text: String?): Boolean {
        if (text == null) return false
        val t = text.trim()
        if (t.isEmpty()) return false
        var cjk = 0
        var letters = 0
        var kana = 0
        for (c in t) {
            when {
                isKana(c) -> kana++
                c in '一'..'鿿' -> cjk++
                c.isLetter() -> letters++
            }
        }
        if (kana > 0) return kana + letters + cjk >= 2
        return letters >= 2 && cjk < t.length * 0.3
    }

    /**
     * 平假名/片假名/半角片假名（含长音符 ー），但不含中点「・」(U+30FB)：
     * 它中文名也常用，单独出现不能证明是日文；译文里留着它也只是标点，不算残留假名。
     * 判定门与译文验收共用此定义，两头一致。
     */
    private fun isKana(c: Char): Boolean =
        c != '・' && ((c in '぀'..'ヿ') || (c in 'ｦ'..'ﾝ'))

    private fun hasKana(text: String?): Boolean {
        if (text == null) return false
        for (c in text) if (isKana(c)) return true
        return false
    }

    /**
     * 译文是否可用：含中文，且不残留假名（中点「・」除外，译文留着它只是标点，可接受）。
     * 日文原文被接口原样退回时也含汉字，只查汉字会误收、还挡住后面接口回退；残留假名即视为没翻好，轮到下一个。
     */
    private fun usableOut(out: String?): Boolean = out != null && hasCjk(out) && !hasKana(out)

    private fun hasCjk(text: String?): Boolean {
        if (text == null) return false
        for (c in text) if (c in '一'..'鿿') return true
        return false
    }

    private fun usable(a: Api): Boolean {
        val t = DEAD[a.key] ?: return true
        if (System.currentTimeMillis() >= t) {
            DEAD.remove(a.key)
            return true
        }
        return false
    }

    private fun kill(a: Api) {
        DEAD[a.key] = System.currentTimeMillis() + SKIP_MS
        REACHED.remove(a.key)
        LOG.i("translate: 接口跳过10分钟 key=${a.key}")
    }

    /**
     * 用一个接口翻一次：返回含中文的译文（已按系统简繁转换），否则 null。不抛异常。
     * 连不上 / 429 → 这个接口跳过 10 分钟。没确认连得上的接口同一时刻只放一个请求去探（别的请求直接轮到下一个接口）。
     */
    private fun attempt(a: Api, q: String): String? {
        if (!usable(a)) return null
        val probe = !REACHED.contains(a.key)
        if (probe && !PROBING.add(a.key)) return null
        try {
            val out = a.call(q)?.trim() ?: return null
            return if (out.isNotEmpty() && usableOut(out)) Trans.s2t(out) else null
        } catch (e: Throwable) {
            if (unreachable(e)) kill(a)
            return null
        } finally {
            if (probe) PROBING.remove(a.key)
        }
    }

    /** 连接层失败（不是「连上了但慢/出错」）：DNS、拒绝、连接超时、TLS 被掐；以及 429 等 Skip。 */
    private fun unreachable(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is Skip || t is UnknownHostException || t is ConnectException ||
                t is NoRouteToHostException || t is SSLException
            ) return true
            val m = (t.message ?: "").lowercase(Locale.ROOT)
            if (t is SocketTimeoutException && m.contains("connect")) return true
            if (t is SocketException &&
                (m.contains("reset") || m.contains("refused") || m.contains("unreachable"))
            ) return true
            if (t == t.cause) break
            t = t.cause
        }
        return false
    }

    /** 按勾选的顺序逐个试；前一个成功（返回含中文）就结束，后面的不请求。 */
    private fun translate(q0: String, apis: List<Api>): String? {
        val q = if (q0.length > MAX_Q) q0.substring(0, MAX_Q) else q0
        for (a in apis) {
            val out = attempt(a, q)
            if (out != null) return out
        }
        return null
    }

    /**
     * 列表短文本：按接口顺序，支持合批的接口把剩下的多条用换行拼成一次请求、按行拆回；
     * 行数对得上就算这个接口答完了（某行没中文就保持原文，不再问后面的接口）；行数对不上、或接口不支持合批
     * （自定义接口默认不合批），就用这个接口逐条翻。接口整批失败才轮到下一个接口，只问还没翻出来的那些。
     */
    private fun translateBatch(batch: List<String>, apis: List<Api>): Map<String, String?> {
        val res = HashMap<String, String?>()
        val pending = ArrayList(batch)
        for (a in apis) {
            if (pending.isEmpty()) break
            if (!usable(a)) continue
            if (a.batch && pending.size > 1) {
                val out = attempt(a, pending.joinToString("\n"))
                if (out != null) {
                    val lines = ArrayList(out.replace("\r", "").split("\n"))
                    while (lines.isNotEmpty() && lines[lines.size - 1].trim().isEmpty()) {
                        lines.removeAt(lines.size - 1)
                    }
                    if (lines.size == pending.size) {
                        for (i in pending.indices) {
                            val line = lines[i].trim()
                            res[pending[i]] = if (line.isNotEmpty() && usableOut(line)) line else null
                        }
                        pending.clear()
                        break
                    }
                }
            }
            val it = pending.iterator()
            while (it.hasNext()) {
                if (!usable(a)) break
                val s = it.next()
                val out = attempt(a, s)
                if (out != null) {
                    res[s] = out
                    it.remove()
                }
            }
        }
        return res
    }

    /** 长文本（简介）按行拼成 ≤1000 字的块逐块翻；某块失败保留原文；一块都没成功返回 null。 */
    private fun translateLong(text: String, apis: List<Api>): String? {
        val chunks = ArrayList<String>()
        val cur = StringBuilder()
        for (rawLine in text.split("\n")) {
            var line = rawLine
            while (line.length > MAX_Q) {
                if (cur.isNotEmpty()) {
                    chunks.add(cur.toString())
                    cur.setLength(0)
                }
                chunks.add(line.substring(0, MAX_Q))
                line = line.substring(MAX_Q)
            }
            if (cur.isNotEmpty() && cur.length + 1 + line.length > MAX_Q) {
                chunks.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append('\n')
            cur.append(line)
        }
        if (cur.isNotEmpty()) chunks.add(cur.toString())
        val sb = StringBuilder()
        var any = false
        for (i in chunks.indices) {
            val c = chunks[i]
            val out = if (needs(c)) translate(c, apis) else null
            if (out != null) any = true
            if (i > 0) sb.append('\n')
            sb.append(out ?: c)
        }
        return if (any) sb.toString() else null
    }

    // ---------------- 网络 ----------------

    /** 429 / 被限流 / 接口失效：这个接口跳过 10 分钟。 */
    private class Skip(msg: String) : IOException(msg)

    private class Resp(val code: Int, val body: String?, val host: String?) {
        fun requireOk() {
            if (code != 200) throw IOException("HTTP $code")
        }

        /** 谷歌被限流时会跳到验证页（HTML），当成 429。 */
        fun requireJson(a: Api) {
            requireOk()
            val b = body?.trim() ?: ""
            if (b.startsWith("<")) throw Skip(a.shortName + " 返回网页（被限流）")
        }
    }

    private fun send(a: Api, req: Request): Resp {
        val httpClient = if (a is Appworlds) slowHttp() else http()
        httpClient.newCall(req).execute().use { res ->
            REACHED.add(a.key)
            val r = Resp(res.code, res.body?.string() ?: "", res.request.url.host)
            if (r.code == 429) throw Skip("HTTP 429")
            return r
        }
    }

    @Synchronized
    private fun slowHttp(): OkHttpClient {
        slowClient?.let { return it }
        return http().newBuilder()
            .readTimeout(SLOW_READ_TIMEOUT.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .callTimeout(SLOW_CALL_TIMEOUT.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
            .also { slowClient = it }
    }

    @Synchronized
    private fun http(): OkHttpClient {
        client?.let { return it }
        // 专用 client：带 AVBox 的 DNS 和代理（谷歌/必应可能要走代理），但不挂蜘蛛来源拦截器，
        // 免得翻译请求把「真实域名兜底」记的来源冲掉。翻译接口都是正规证书，不需要 trust-all。
        val builder = OkHttpClient.Builder()
            .dns(OkHttp.dns())
            .connectTimeout(CONNECT_TIMEOUT.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .callTimeout(CALL_TIMEOUT.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
        OkHttp.proxySelectorProvider?.invoke()?.let { builder.proxySelector(it) }
        OkHttp.proxyAuthenticatorProvider?.invoke()?.let { builder.proxyAuthenticator(it) }
        return builder.build().also { client = it }
    }

    // ---------------- 工具 ----------------

    private fun nz(s: String?): String = s ?: ""

    private fun urlEnc(q: String): String = try {
        URLEncoder.encode(q, "UTF-8").replace("+", "%20")
    } catch (e: Exception) {
        q
    }

    private fun jsonEsc(q: String): String {
        val s = JSONObject.quote(q)
        return s.substring(1, s.length - 1)
    }

    private fun snippet(s: String?): String {
        if (s == null) return ""
        val t = s.replace('\n', ' ').trim()
        return if (t.length > 120) t.substring(0, 120) + "…" else t
    }

    private fun describe(e: Throwable): String {
        val m = e.message
        if (e is UnknownHostException) return "域名解析失败（" + nz(m) + "）"
        if (e is ConnectException ||
            (e is SocketTimeoutException && nz(m).lowercase(Locale.ROOT).contains("connect"))
        ) return "连不上（" + nz(m) + "）"
        if (e is SocketTimeoutException) return "等待返回超时"
        if (e is JSONException) return "返回不是 JSON，或结果路径对不上（" + nz(m) + "）"
        return if (m.isNullOrEmpty()) e.javaClass.simpleName else m
    }

    /**
     * 按结果路径从返回里取译文。路径写法：data、[0][0]、translations.0.text、[0].translations[0].text；
     * 留空 = 返回本身就是译文（纯文本）。取到的是数组时，把每一项（或每一项的第一个元素）拼起来——
     * 兼容谷歌 gtx 那种分段返回。
     */
    private fun pick(body: String?, path: String?): String? {
        val b = body?.trim() ?: ""
        val p = path?.trim() ?: ""
        if (p.isEmpty()) return b.ifEmpty { null }
        var cur: Any? = JSONTokener(b).nextValue()
        for (tok0 in p.replace("[", ".").replace("]", "").split(".")) {
            val tok = tok0.trim()
            if (tok.isEmpty()) continue
            cur = when {
                cur is JSONObject -> (cur as JSONObject).opt(tok)
                cur is JSONArray && tok.matches(Regex("\\d+")) -> (cur as JSONArray).opt(tok.toInt())
                else -> return null
            }
            if (cur == null || cur == JSONObject.NULL) return null
        }
        if (cur is JSONArray) return flatten(cur)
        if (cur is JSONObject) return null
        val s = cur.toString()
        return s.ifEmpty { null }
    }

    private fun flatten(arr: JSONArray): String? {
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is JSONArray -> {
                    val first = item.opt(0)
                    if (first is String) sb.append(first)
                }
                is String -> sb.append(item)
            }
        }
        return if (sb.isEmpty()) null else sb.toString()
    }
}
