package com.github.tvbox.osc.music

import com.fongmi.android.tv.music.LxDnsAvoid
import com.fongmi.android.tv.music.LxResolveRace
import com.fongmi.android.tv.music.MusicQualityPref
import com.github.catvod.crawler.DebugLogStore
import com.github.tvbox.osc.net.OkGoHelper
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject

/**
 * 音乐总仓库。UI 只认它，不碰 LxRuntime / LxSearch。
 *
 * 三段：搜歌 → 取链 → 交给播放器。
 *
 * 关键设计：
 *  1. 搜歌并行跑所有启用的源，先到的先显示（不串行等最慢的那个）
 *  2. 取链失败时**按歌名+歌手在其它源重搜**再取，而不是拿别家的 extra 硬解
 *     （2.68 之前的坑：MF 歌的 extra 里没有洛雪的 songmid/hash，硬解必失败）
 *  3. 所有耗时操作都可以在 IO 线程调
 */
object MusicRepository {

    /** 搜索态：让 UI 能显示"正在搜 3 个源"而不是干转圈 */
    private val searchingFlow = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = searchingFlow

    /** 上一次搜索的失败摘要（只给一行小灰字，不倒堆栈） */
    private val lastErrorFlow = MutableStateFlow("")
    val lastError: StateFlow<String> = lastErrorFlow

    /** 搜索历史 */
    private val historyFlow = MutableStateFlow(loadHistory())
    val history: StateFlow<List<String>> = historyFlow

    /** 上一次取链的歌（去重键）：真换歌时开新一轮请求作用域，同歌重捕不重开。 */
    @Volatile
    private var lastResolvedKey = ""

    /** 详情短缓存（2.39，对标夫子 5 分钟）：refillExtra 的重搜结果按歌 key 缓存，命中不走网。 */
    @Volatile
    private var refillCacheKey = ""
    @Volatile
    private var refillCacheExtra: JSONObject? = null
    @Volatile
    private var refillCacheQualities: List<String> = emptyList()
    @Volatile
    private var refillCacheDurationSec = 0
    @Volatile
    private var refillCacheTime = 0L

    // ============================================================ 搜歌

    /**
     * 搜歌。所有启用的源并行。
     *
     * @param sourceId 传 null 表示搜全部源
     */
    suspend fun search(
        keyword: String,
        sourceId: String? = null,
        page: Int = 1,
        platform: String? = null,
    ): List<MusicSong> = withContext(Dispatchers.IO) {
        val query = keyword.trim()
        if (query.isEmpty()) return@withContext emptyList()

        // 按健康度排序：好用的源先跑，坏源排后面不拖累主线
        val candidates = MusicStore.searchableRanked().let { list ->
            if (sourceId != null) list.filter { it.id == sourceId } else list
        }.filter {
            // MusicFree 引擎没开时，直接跳过插件源（不影响洛雪）
            it.kind != MusicSourceKind.MUSIC_FREE || MusicStore.musicFreeEnabled.value
        }
        if (candidates.isEmpty()) {
            lastErrorFlow.value = "没有可用音源"
            return@withContext emptyList()
        }

        searchingFlow.value = true
        lastErrorFlow.value = ""
        rememberHistory(query)

        val collected = java.util.Collections.synchronizedList(ArrayList<MusicSong>())
        val seen = java.util.Collections.synchronizedSet(HashSet<String>())
        val failures = java.util.Collections.synchronizedList(ArrayList<String>())

        try {
            // 多个源并行：一个源挂了不影响别的
            val threads = candidates.map { source ->
                Thread {
                    try {
                        // 按源类型分流：洛雪走事件协议，MusicFree 走 module 协议
                        val got = when (source.kind) {
                            MusicSourceKind.LX -> searchByLx(source, query, page, collected, seen, failures, platform)
                            MusicSourceKind.MUSIC_FREE ->
                                searchByMusicFree(source, query, page, collected, seen, failures)
                        }
                        MusicStore.noteHealth(source.id, got > 0)
                    } catch (th: Throwable) {
                        LOG.e("music-search-source-failed " + source.name + " : " + th.message)
                        failures.add(source.name)
                        MusicStore.noteHealth(source.id, false)
                    }
                }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join(20_000) }

            val songs = ArrayList(collected)
            if (songs.isEmpty() && failures.isNotEmpty()) {
                lastErrorFlow.value = failures.size.toString() + " 个源暂不可用"
            }
            LOG.i("music-search [" + query + "] -> " + songs.size + " 首, 失败源 " + failures.size)
            songs
        } finally {
            searchingFlow.value = false
        }
    }

    // ============================================================ 取链

    /** 洛雪源的搜索 */
    private fun searchByLx(
        source: MusicSource,
        query: String,
        page: Int,
        collected: MutableList<MusicSong>,
        seen: MutableSet<String>,
        failures: MutableList<String>,
        platform: String? = null,
    ): Int {
        val runtime = LxRuntime.obtain(source)
        if (runtime == null) {
            failures.add(source.name)
            return 0
        }
        if (runtime.lastError.isNotBlank() && !runtime.isReady) {
            failures.add(source.name + "(" + runtime.lastError + ")")
            return 0
        }
        // 一个源可能支持多个平台，全都搜；指定了平台就只搜那一个
        val platforms = if (!platform.isNullOrBlank()) {
            setOf(platform)
        } else {
            runtime.sourcePlatforms.ifEmpty { setOf("kg") }
        }
        var got = 0
        for (platform in platforms) {
            val pageResult = LxSearch.search(
                runtime = runtime,
                platform = platform,
                keyword = query,
                page = page,
                sourceId = source.id,
                sourceName = source.name,
            )
            for (song in pageResult.songs) {
                // 跨源去重：同平台同 id 只留第一份
                if (seen.add(song.dedupeKey)) collected.add(song)
            }
            got += pageResult.songs.size
        }
        return got
    }

    /** MusicFree 插件的搜索 */
    private fun searchByMusicFree(
        source: MusicSource,
        query: String,
        page: Int,
        collected: MutableList<MusicSong>,
        seen: MutableSet<String>,
        failures: MutableList<String>,
    ): Int {
        val host = MusicFreeHost.obtain(source)
        if (!host.isReady) {
            failures.add(source.name + "(" + host.lastError.ifBlank { "未就绪" } + ")")
            return 0
        }
        val pageResult = host.search(query, page)
        var got = 0
        for (raw in pageResult.songs) {
            // MusicFree 的 song 没有 sourceId（mapper 里留空），这里补上
            val song = raw.copy(sourceId = source.id, sourceName = source.name)
            if (seen.add(song.dedupeKey)) collected.add(song)
            got++
        }
        return got
    }

    /**
     * 取播放地址（2.39：对标夫子并行竞速）。
     *
     * 先用自己的源；失败则按「歌名 + 歌手」在其它源重搜一首同款，
     * 拿它的洛雪原生 extra 再取——这条兜底是 2.68 之前的经验，别省。
     */
    suspend fun media(song: MusicSong, quality: String? = null): MusicMedia? =
        withContext(Dispatchers.IO) {
            // 先清掉上一次搜索/播放留下的原因，免得本次失败时显示旧错误。
            lastErrorFlow.value = ""
            // 2.91：小程序音乐（汽水等）走 AVBox 音乐播放器——当前首带直链，
            // 队列其余首切歌时按小程序规则现解析，不进洛雪竞速/试听判定。
            val directUrl = song.extra.optString("directUrl")
            if (directUrl.isNotEmpty()) {
                val headers = HashMap<String, String>()
                song.extra.optJSONObject("directHeaders")?.let { h ->
                    val keys = h.keys()
                    while (keys.hasNext()) { val k = keys.next(); headers[k] = h.optString(k) }
                }
                return@withContext MusicMedia(directUrl, headers, "")
            }
            val miniRule = song.extra.optString("miniappRule")
            val miniUrl = song.extra.optString("miniappUrl")
            if (miniRule.isNotEmpty() && miniUrl.isNotEmpty()) {
                val resolved = runCatching {
                    val ctx = com.github.tvbox.osc.base.App.getInstance()
                        ?: return@runCatching null
                    val rule = com.github.tvbox.osc.miniapp.HkSpider.ruleFor("hk://" + miniRule)
                        ?: return@runCatching null
                    val engine = com.github.tvbox.osc.miniapp.engine.MiniAppEngine(ctx)
                    val item = com.github.tvbox.osc.miniapp.engine.MiniAppListItem(
                        title = song.extra.optString("miniappTitle").ifEmpty { song.title },
                        pic = song.extra.optString("miniappPic"),
                        desc = song.extra.optString("miniappDesc"),
                        url = miniUrl,
                        type = song.extra.optString("miniappType"),
                        extra = song.extra.optString("miniappExtra"),
                    )
                    when (val act = engine.actionForItem(rule, item, 3)) {
                        is com.github.tvbox.osc.miniapp.engine.MiniAppEngine.ItemAction.Play ->
                            MusicMedia(act.url, act.headers, "")
                        else -> null
                    }
                }.getOrNull()
                if (resolved != null) return@withContext resolved
                lastErrorFlow.value = "小程序取不到播放地址"
                return@withContext null
            }
            // 真换歌才开新一轮请求作用域：上一首未完成的解析/取词请求按轮取消，
            // 切歌后旧请求不再占着网络干等；同歌重捕（换音质、重 tap）不开新轮。
            val key = song.dedupeKey
            if (key.isNotEmpty() && key != lastResolvedKey) {
                lastResolvedKey = key
                MusicRequestScope.beginRound()
            }
            val started = android.os.SystemClock.elapsedRealtime()
            var sawTrialDrop = false
            var ownOutcome: MediaOutcome? = null

            // 时长未知时补参考时长（试听判定要用）：拿歌名去其它洛雪平台搜同曲，取第一家
            // 有时长的版本作参考；搜不到就保持未知、试听判定照旧放行。只在时长未知时跑。
            val resolving = if (song.durationSec > 0) song
                else fillReferenceDuration(song)?.let { song.copy(durationSec = it) } ?: song

            // 1. 自身源取链
            val seat = MusicStore.find(song.sourceId)
            if (seat != null && seat.kind == MusicSourceKind.MUSIC_FREE) {
                // MF 插件源：单源单次取链（协议不同，不进洛雪竞速）
                val mf = tryMusicFreeSeat(resolving, quality)
                if (mf != null) {
                    WencoreMusicBridge.recordLatency(song.sourceId, android.os.SystemClock.elapsedRealtime() - started, true)
                    return@withContext mf
                }
                ownOutcome = MediaOutcome(null, ResolveFailure.OWN_FAILED, emptyList(), true, "插件源取不到播放地址")
            } else {
                // 洛雪：本平台竞速（席位源在前、其余启用源并行，先成先出声）
                val outcome = resolveLx(resolving, quality)
                ownOutcome = outcome
                if (outcome.trialDropped > 0) sawTrialDrop = true
                if (outcome.media != null) {
                    WencoreMusicBridge.recordLatency(song.sourceId, android.os.SystemClock.elapsedRealtime() - started, true)
                    return@withContext outcome.media
                }
            }

            // 2. 兜底：换源同曲——本源取不到时，拿歌名去其它平台搜同一首歌再试。
            //    按五平台固定序（跳过本平台），每个平台用支持它的其它源搜一次；
            //    同曲三关（标题归一、歌手交集、时长容差）挑出同一首，平台内竞速取到即停；
            //    搜到同曲但取不到链时换下一平台。
            LOG.i("music-media toggle for [" + song.title + " - " + song.artist + "]")
            val keyword = (song.title + " " + song.artist).trim()
            if (keyword.isNotEmpty()) {
                val others = MusicStore.searchable().filter { it.id != song.sourceId }
                for (platform in MusicToggleMatch.PLATFORM_ORDER) {
                    if (platform == song.platform) continue
                    for (other in others) {
                        val runtime = runCatching { LxRuntime.obtain(other) }.getOrNull() ?: continue
                        if (!runtime.isReady) continue
                        val platforms = runtime.sourcePlatforms.ifEmpty { setOf("kg") }
                        if (platform !in platforms) continue
                        val page = runCatching {
                            LxSearch.search(runtime, platform, keyword, 1, other.id, other.name)
                        }.getOrNull() ?: continue
                        val match = MusicToggleMatch.pick(song, page.songs) ?: continue
                        val toggleOutcome = runCatching { resolveLx(match, quality) }.getOrNull() ?: continue
                        if (toggleOutcome.trialDropped > 0) sawTrialDrop = true
                        val media = toggleOutcome.media
                        if (media != null) {
                            WencoreMusicBridge.recordLatency(match.sourceId, android.os.SystemClock.elapsedRealtime() - started, true)
                            LOG.i("music-media toggle hit via " + other.name + " platform=" + platform)
                            return@withContext media
                        }
                        // 这个平台搜到同曲但取不到链，换下一平台
                        break
                    }
                }
            }
            WencoreMusicBridge.recordLatency(song.sourceId, android.os.SystemClock.elapsedRealtime() - started, false)
            // 3. 失败：分层文案。自身源失败以自身名义报（不被回退的笼统话顶替）；
            //    全是试听时明说无完整版（试听已去掉，宁可不播）。
            lastErrorFlow.value = when {
                sawTrialDrop -> "只找到试听片段，已去掉，没有完整版可播，换首歌试试"
                ownOutcome != null && ownOutcome.ownAttempted -> ownOutcome.notice(ResolveFailure.OWN_FAILED)
                ownOutcome != null -> ownOutcome.notice()
                else -> "取不到播放地址"
            }
            null
        }

    /**
     * 加源时的一次性可用性测试：真搜一次，看这个源能不能用。
     *
     * 洛雪：加载脚本后在首个平台搜一页；MusicFree：启动插件后搜一页。
     * 关键词用常见歌名；8 秒内没结果（超时/异常/空结果）即判不能用。
     * 注意：这是一次性测试，判死只关开关；和长期健康账是两回事，别混成一套逻辑。
     */
    suspend fun testSourceUsable(source: MusicSource): Boolean = withContext(Dispatchers.IO) {
        withTimeoutOrNull(8_000) {
            val keyword = "周杰伦"
            if (source.kind == MusicSourceKind.MUSIC_FREE) {
                if (!MusicStore.musicFreeEnabled.value) return@withTimeoutOrNull false
                val host = MusicFreeHost.obtain(source)
                var waited = 0
                while (!host.isReady && host.lastError.isBlank() && waited < 4_000) {
                    delay(50)
                    waited += 50
                }
                if (!host.isReady) return@withTimeoutOrNull false
                val page = runCatching { host.search(keyword, 1) }.getOrNull()
                    ?: return@withTimeoutOrNull false
                page.songs.isNotEmpty()
            } else {
                val runtime = LxRuntime.obtain(source) ?: return@withTimeoutOrNull false
                if (!runtime.isReady) return@withTimeoutOrNull false
                val platform = runtime.sourcePlatforms.firstOrNull()
                    ?: return@withTimeoutOrNull false
                val page = runCatching {
                    LxSearch.search(runtime, platform, keyword, 1, source.id, source.name)
                }.getOrNull() ?: return@withTimeoutOrNull false
                page.songs.isNotEmpty()
            }
        } ?: false
    }

    /**
     * 加源后逐个平台的可用性测试（2.36）：5 大平台一个一个测，搜“周杰伦”一页，
     * 8 秒没结果即判该平台不能用。返回平台 -> 是否可用，调用方写 KV
     * （music_health_<源 id>），音乐首页立刻只显示能用的平台。
     * 洛雪：声明外的平台 search 直接返回空（不联网），测得快；MusicFree：单平台，
     * 只测它那一个。注意：这是导入后的一次性测试，和长期健康账（体检/检测站）
     * 是两回事，别混成一套逻辑。
     */
    suspend fun testSourcePlatforms(source: MusicSource): Map<String, Boolean> = withContext(Dispatchers.IO) {
        val keyword = "周杰伦"
        if (source.kind == MusicSourceKind.MUSIC_FREE) {
            if (!MusicStore.musicFreeEnabled.value) return@withContext emptyMap()
            val host = MusicFreeHost.obtain(source)
            var waited = 0
            while (!host.isReady && host.lastError.isBlank() && waited < 4_000) {
                delay(50)
                waited += 50
            }
            if (!host.isReady) return@withContext emptyMap()
            val ok = withTimeoutOrNull(8_000) {
                runCatching { host.search(keyword, 1) }.getOrNull()?.songs?.isNotEmpty() == true
            } ?: false
            val plat = host.platform.ifBlank { return@withContext emptyMap() }
            mapOf(plat to ok)
        } else {
            val runtime = LxRuntime.obtain(source) ?: return@withContext emptyMap()
            if (!runtime.isReady) return@withContext emptyMap()
            val out = LinkedHashMap<String, Boolean>()
            for (platform in LxDiscover.ALL_PLATFORMS) {
                val ok = withTimeoutOrNull(8_000) {
                    runCatching {
                        LxSearch.search(runtime, platform, keyword, 1, source.id, source.name)
                    }.getOrNull()?.songs?.isNotEmpty() == true
                } ?: false
                out[platform] = ok
            }
            out
        }
    }

    // ============================================================ 2.39 取链竞速（对标夫子）

    /** 竞速总预算：整轮最长等 30 秒；先成先出声，慢源超时后收摊（结果作废）。 */
    private const val RACE_TOTAL_TIMEOUT_MS = 30_000L
    /** 预解析预算（对标夫子 LxPreResolve.TIMEOUT_MS）：每地址最多 15 秒。 */
    private const val PRE_RESOLVE_TIMEOUT_MS = 15_000L
    /** 试听探针预算：流头只取 64KB、最多等 5 秒；探不到不判死刑。 */
    private const val TRIAL_PROBE_TIMEOUT_MS = 5_000L
    /** 详情短缓存 TTL（对标夫子 InterfaceMusicApi.DETAIL_CACHE_TTL_MS）：5 分钟。 */
    private const val REFILL_CACHE_TTL_MS = 5 * 60 * 1000L
    /** 桌面浏览器 UA：中转端点对客户端敏感，探链时按桌面浏览器口径出现（脚本自带 UA 时以脚本为准）。 */
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    /** 单源尝试结果（对标夫子 MusicRepository.AttemptResult）。 */
    private enum class ResolveResult {
        LOAD_FAILED, TIMEOUT, ERROR, EMPTY, AUTH_REJECTED, AVOIDED_DNS
    }

    /** 一个洛雪源的取地址尝试：源名 + 结果（成功时不记入 attempts）。 */
    private data class ResolveAttempt(val sourceName: String, val result: ResolveResult)

    /** 取播放地址失败的大类（对标夫子 MusicRepository.Failure）。 */
    private enum class ResolveFailure {
        NO_MAPPING, NO_LX_SOURCE, LX_FAILED, OWN_FAILED
    }

    /** 取播放地址的分层结果（对标夫子 MusicRepository.MediaOutcome）。 */
    private data class MediaOutcome(
        val media: MusicMedia?,
        val failure: ResolveFailure?,
        val attempts: List<ResolveAttempt>,
        val ownAttempted: Boolean,
        val ownFailure: String = "",
        val borrowedFrom: String = "",
        /** 本轮被当成试听丢掉的候选数（AVBox 多加的一道，夫子没有）。 */
        val trialDropped: Int = 0,
    ) {
        fun isSuccess() = media != null && media.url.isNotBlank()

        /** 失败时给用户看的人话（成功时为空串；绝不含原始异常文本）。 */
        fun notice(override: ResolveFailure? = null): String {
            if (isSuccess()) return ""
            val f = override ?: failure ?: return ""
            return when (f) {
                ResolveFailure.NO_MAPPING -> "这首歌没有对应的洛雪线路，换个源或换首歌试试"
                ResolveFailure.NO_LX_SOURCE ->
                    if (ownAttempted) "自身源暂时用不了，也没有可用的洛雪源，换个源或换首歌试试"
                    else "没有可用的洛雪源，换个源或换首歌试试"
                ResolveFailure.OWN_FAILED -> {
                    val sb = StringBuilder("自身源取播放地址失败，换个源或换首歌试试")
                    if (attempts.isNotEmpty()) {
                        sb.append("（")
                        attempts.forEachIndexed { i, a ->
                            if (i > 0) sb.append("；")
                            sb.append(a.sourceName).append("：").append(shortWord(a.result))
                        }
                        sb.append("）")
                    }
                    sb.toString()
                }
                ResolveFailure.LX_FAILED -> {
                    val sb = StringBuilder(primaryReason())
                    if (attempts.isNotEmpty()) {
                        sb.append("（")
                        attempts.forEachIndexed { i, a ->
                            if (i > 0) sb.append("；")
                            sb.append(a.sourceName).append("：").append(shortWord(a.result))
                        }
                        sb.append("）")
                    }
                    sb.toString()
                }
            }
        }

        private fun primaryReason(): String {
            var hasTimeout = false
            var hasLoadFailed = false
            var hasError = false
            var hasAuthRejected = false
            var hasAvoidedDns = false
            for (a in attempts) {
                when (a.result) {
                    ResolveResult.TIMEOUT -> hasTimeout = true
                    ResolveResult.LOAD_FAILED -> hasLoadFailed = true
                    ResolveResult.ERROR -> hasError = true
                    ResolveResult.AUTH_REJECTED -> hasAuthRejected = true
                    ResolveResult.AVOIDED_DNS -> hasAvoidedDns = true
                    else -> {}
                }
            }
            // 全部候选都在 DNS 避让窗内（暂缓问、非除名）时如实说域名，不许跌回笼统话。
            if (hasAvoidedDns && attempts.isNotEmpty() && attempts.all { it.result == ResolveResult.AVOIDED_DNS }) {
                return "洛雪源的域名暂时解析不了，过几分钟再试或换个源试试"
            }
            // 授权类拒绝是后端明说的原因，如实呈报；只有尝试过的源全军覆没于这一类时才升为首要原因。
            if (hasAuthRejected && !hasTimeout && !hasLoadFailed && !hasError &&
                attempts.all { it.result == ResolveResult.AUTH_REJECTED || it.result == ResolveResult.EMPTY }) {
                return "源后端拒绝（未授权客户端），这个源暂时用不了，换个源试试"
            }
            if (hasTimeout) return "洛雪源取地址超时，换个源或换首歌试试"
            if (hasLoadFailed) return "洛雪脚本没能加载，换个源或换首歌试试"
            if (hasError) return "洛雪源取地址出错，换个源或换首歌试试"
            return "洛雪源没给到播放地址，换个源或换首歌试试"
        }

        private fun shortWord(result: ResolveResult): String = when (result) {
            ResolveResult.LOAD_FAILED -> "没能加载"
            ResolveResult.TIMEOUT -> "超时"
            ResolveResult.ERROR -> "报错"
            ResolveResult.AUTH_REJECTED -> "被后端拒绝"
            ResolveResult.AVOIDED_DNS -> "域名暂不可达"
            ResolveResult.EMPTY -> "返回空"
        }
    }

    /** MF 插件源的自身取链：单源单次（协议不同，不进洛雪竞速）。 */
    private fun tryMusicFreeSeat(song: MusicSong, quality: String?): MusicMedia? {
        val source = MusicStore.find(song.sourceId) ?: return null
        val usable = if (hasPlatformId(song)) song else refillExtra(song) ?: song
        val levels = buildList {
            // 用户手动选过的档位优先
            MusicSession.qualityFor(usable)?.let { add(it) }
            if (!quality.isNullOrBlank()) add(quality)
            // 全局首选音质（没设偏好时返回 null，不占位）
            WencoreMusicBridge.resolvePlaybackQuality(usable)?.let { add(it) }
            // MusicFree 用本体档位名
            addAll(MusicFreeMapper.QUALITIES)
        }
        // 引擎没开就不尝试，避免摸到未验证的 QuickJS Promise 桥
        if (!MusicStore.musicFreeEnabled.value) {
            LOG.i("mf-media skipped: engine disabled")
            return null
        }
        return tryMusicFreeSource(source, usable, levels)
    }

    /**
     * 为一首歌挑音质档（对标夫子 LxPlayBridge.pickType）：
     * 候选 = 歌曲自带档位 ∩ 脚本声明档位（脚本未声明时用歌曲档位，歌曲也没有时用脚本档位，都空则 128k 保底）；
     * 先按偏好（手动选档 > 传入档位 > 全局首选，MusicQualityPref 同名/就近口径）挑，
     * 没偏好或挑不到时取不高于 320k 的最高档，再没有取最低档。
     */
    private fun pickType(song: MusicSong, scriptQualities: List<String>, preferred: String?): String {
        val candidates = ArrayList<String>()
        if (scriptQualities.isNotEmpty()) {
            for (type in song.qualities) if (scriptQualities.contains(type)) candidates.add(type)
            if (candidates.isEmpty()) candidates.addAll(scriptQualities)
        } else {
            candidates.addAll(song.qualities)
        }
        if (candidates.isEmpty()) return "128k"
        MusicQualityPref.resolve(preferred, candidates)?.let { return it }
        val cap = com.fongmi.android.tv.music.MusicQuality.rankOf("320k")
        var best: String? = null
        var bestRank = -1
        for (type in candidates) {
            val rank = com.fongmi.android.tv.music.MusicQuality.rankOf(type)
            if (rank <= cap && rank > bestRank) {
                best = type
                bestRank = rank
            }
        }
        if (best != null) return best
        var lowest = candidates[0]
        for (type in candidates) {
            if (com.fongmi.android.tv.music.MusicQuality.rankOf(type) <
                com.fongmi.android.tv.music.MusicQuality.rankOf(lowest)) lowest = type
        }
        return lowest
    }

    /** 解析顺序（对标夫子 LxPlayBridge.orderedCandidates）：席位源在最前，其余启用洛雪源按健康度排序。 */
    private fun orderedCandidates(song: MusicSong): List<MusicSource> {
        val ordered = MusicStore.searchableRanked()
            .filter { it.kind == MusicSourceKind.LX }
            .toMutableList()
        val seat = MusicStore.find(song.sourceId)
        if (seat != null && seat.kind == MusicSourceKind.LX && seat.enabled) {
            ordered.remove(seat)
            ordered.add(0, seat)
        }
        return ordered
    }

    /**
     * 取播放地址：本平台竞速（对标夫子 LxPlayBridge.resolve）。
     * 成功返回带 url+headers 的 MediaOutcome，失败带分层原因。
     */
    private fun resolveLx(song: MusicSong, quality: String?): MediaOutcome {
        if (song.platform.isBlank()) {
            return MediaOutcome(null, ResolveFailure.NO_MAPPING, emptyList(), false)
        }
        val candidates = orderedCandidates(song)
        if (candidates.isEmpty()) {
            return MediaOutcome(null, ResolveFailure.NO_LX_SOURCE, emptyList(), false)
        }
        // extra 完整性校验 + 自愈（老数据播不出兜底）：缺平台标识字段时同平台重搜补齐。
        val usable = if (hasPlatformId(song)) song else refillExtra(song) ?: song
        val preferred = MusicSession.qualityFor(usable) ?: quality
            ?: WencoreMusicBridge.resolvePlaybackQuality(usable)
        val totalStart = android.os.SystemClock.elapsedRealtime()
        val slots = arrayOfNulls<ResolveAttempt>(candidates.size)
        val failDetail = arrayOfNulls<String>(candidates.size)
        val trialDropped = AtomicInteger(0)
        val tries = ArrayList<LxResolveRace.Attempt<MusicMedia>>()
        val tryOf = IntArray(candidates.size) { -1 }
        for (i in candidates.indices) {
            val lx = candidates[i]
            // DNS 直败避让窗内暂缓问（不是除名）：槽位先记 AVOIDED_DNS 分层。
            if (LxDnsAvoid.shouldSkipNow(lx.id, song.platform)) {
                val remainSec = (LxDnsAvoid.remainingMsNow(lx.id, song.platform) + 999) / 1000
                LOG.i("music-media dns-avoid platform=" + song.platform + " source=" + lx.name + " 剩余=" + remainSec + "s")
                slots[i] = ResolveAttempt(lx.name, ResolveResult.AVOIDED_DNS)
                continue
            }
            val index = i
            tryOf[i] = tries.size
            tries.add(LxResolveRace.Attempt {
                tryResolveSource(usable, lx, preferred, totalStart, slots, index, failDetail, trialDropped)
            })
        }
        val race = LxResolveRace.race(tries, RACE_TOTAL_TIMEOUT_MS)
        // attempts：避让槽位本就是已定格的记录；竞速槽位只收裁定前已完成的（全败时全部完成）。
        val attempts = ArrayList<ResolveAttempt>()
        for (i in slots.indices) {
            val slot = slots[i] ?: continue
            if (tryOf[i] < 0 || race.finished[tryOf[i]]) attempts.add(slot)
        }
        // 健康记账（对标夫子 bookResolveHealth）：胜者记成、裁定前已完成的败者记败、
        // 迟到未完成与避让不记。只记账，永不据此处置任何源。
        for (i in candidates.indices) {
            if (tryOf[i] < 0) continue
            if (tryOf[i] == race.winnerIndex) {
                MusicStore.noteHealth(candidates[i].id, true)
            } else if (race.finished[tryOf[i]]) {
                MusicStore.noteHealth(candidates[i].id, false)
            }
        }
        val ownAttempted = candidates.any { it.id == song.sourceId }
        if (race.value != null) {
            return MediaOutcome(race.value, null, attempts, ownAttempted, trialDropped = trialDropped.get())
        }
        // 自身源（席位源）的真实失败原因：异常类名＋单行消息，或「返回空地址」。
        val seatIndex = candidates.indexOfFirst { it.id == song.sourceId }
        val ownFailure = if (seatIndex >= 0) (failDetail[seatIndex] ?: "") else ""
        return MediaOutcome(null, ResolveFailure.LX_FAILED, attempts, ownAttempted, ownFailure, trialDropped = trialDropped.get())
    }

    /**
     * 单个洛雪源的一次并行尝试（对标夫子 LxPlayBridge.tryResolveSource）：
     * 成功返回可用地址，未成返回 null 并把失败分层写入 slots[index]；
     * 试听片段直接丢掉（不写失败槽位、只计 trialDropped，AVBox 多加的一道）。
     * 本方法只动本源的脚本实例（各源宿主独立），不共享可变状态。
     */
    private fun tryResolveSource(
        song: MusicSong,
        lx: MusicSource,
        preferred: String?,
        totalStart: Long,
        slots: Array<ResolveAttempt?>,
        index: Int,
        failDetail: Array<String?>,
        trialDropped: AtomicInteger,
    ): MusicMedia? {
        val tag = MusicRequestScope.currentTag()
        MusicRequestScope.bind(tag)
        try {
            val loadStart = android.os.SystemClock.elapsedRealtime()
            val runtime = runCatching { LxRuntime.obtain(lx) }.getOrNull()
            if (runtime == null || !runtime.isReady) {
                val err = if (runtime == null) {
                    if (lx.codeMissing) "音源脚本为空，请重新导入" else "脚本运行时获取失败"
                } else {
                    runtime.lastError.ifBlank { "脚本未就绪（未注册请求处理器）" }
                }
                LOG.i("music-media resolve load-failed [" + song.title + "] source=" + lx.name + " err=" + err)
                slots[index] = ResolveAttempt(lx.name, ResolveResult.LOAD_FAILED)
                failDetail[index] = err
                return null
            }
            val loadMs = android.os.SystemClock.elapsedRealtime() - loadStart
            val resolveStart = android.os.SystemClock.elapsedRealtime()
            try {
                val type = pickType(song, runtime.qualityMap[song.platform] ?: emptyList(), preferred)
                val url = runtime.getMusicUrl(song.extra, type)
                val resolveMs = android.os.SystemClock.elapsedRealtime() - resolveStart
                if (!url.isNullOrBlank()) {
                    val media = MusicMedia(url = url, headers = headersFor(song.platform), quality = type)
                    // 取链日志：平台 / 源 / 请求档位 / 实际档位 / URL 主机（只打主机，不打完整 URL）/ 各段耗时
                    LOG.i(
                        "music-media resolved [" + song.title + "] platform=" + song.platform +
                            " source=" + lx.name + " reqQ=" + (preferred ?: "-") + " actualQ=" + type +
                            " host=" + runCatching { java.net.URI(url).host }.getOrNull().orEmpty() +
                            " loadMs=" + loadMs + " resolveMs=" + resolveMs +
                            " totalMs=" + (android.os.SystemClock.elapsedRealtime() - totalStart),
                    )
                    // 起播前预解析（对标夫子 LxPreResolve）：中转端点跟完重定向拿真链；授权拒绝淘汰本源；探不到保留原址。
                    val probe = preResolveDetailed(song.platform, media)
                    if (probe.isAuthRefused()) {
                        LOG.i("music-media auth-refused [" + song.title + "] source=" + lx.name + " msg=" + probe.authRefusal)
                        slots[index] = ResolveAttempt(lx.name, ResolveResult.AUTH_REJECTED)
                        failDetail[index] = probe.authRefusal
                        return null
                    }
                    val finalMedia = probe.media
                    // 试听检测（AVBox 多加的一道）：搜出时长 vs 实测流时长，差太多就丢掉换下一个。
                    if (isTrialClip(song, finalMedia)) {
                        trialDropped.incrementAndGet()
                        LOG.i("music-media trial-dropped [" + song.title + "] source=" + lx.name + " quality=" + finalMedia.quality)
                        return null
                    }
                    return finalMedia
                }
                slots[index] = ResolveAttempt(lx.name, ResolveResult.EMPTY)
                failDetail[index] = runtime.lastError.ifBlank { "返回空地址" }
                return null
            } catch (e: Exception) {
                if (LxDnsAvoid.isDnsFailure(e)) LxDnsAvoid.recordDnsFailureNow(lx.id, song.platform)
                slots[index] = ResolveAttempt(lx.name, if (isTimeout(e)) ResolveResult.TIMEOUT else ResolveResult.ERROR)
                failDetail[index] = e.javaClass.simpleName + ": " + (e.message ?: "").lines().firstOrNull().orEmpty()
                return null
            }
        } catch (e: Exception) {
            // 脚本加载段（obtain）异常
            if (LxDnsAvoid.isDnsFailure(e)) LxDnsAvoid.recordDnsFailureNow(lx.id, song.platform)
            slots[index] = ResolveAttempt(lx.name, if (isTimeout(e)) ResolveResult.TIMEOUT else ResolveResult.LOAD_FAILED)
            failDetail[index] = e.javaClass.simpleName + ": " + (e.message ?: "").lines().firstOrNull().orEmpty()
            return null
        } finally {
            MusicRequestScope.unbind()
        }
    }

    // --------------------------------------------------------------- 预解析（对标夫子 LxPreResolve）

    /** 预解析结论：media 为最终采用的地址；authRefusal 非空＝终点明回了授权类拒绝。 */
    private data class PreResolveProbe(val media: MusicMedia, val authRefusal: String) {
        fun isAuthRefused() = authRefusal.isNotEmpty()
    }

    /** 常见音/视频文件扩展名（小写、无点）：带这些扩展名的直链跳过预解析。 */
    private val MEDIA_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "ape", "wma",
        "m3u8", "mp4", "m4v", "webm", "mkv", "ts", "mov",
    )

    /** URL 的路径部分（不含 query/fragment）；解析不了返回空串。 */
    private fun pathOf(url: String): String {
        var s = url
        val scheme = s.indexOf("://")
        if (scheme >= 0) {
            val slash = s.indexOf('/', scheme + 3)
            s = if (slash >= 0) s.substring(slash) else "/"
        }
        var cut = s.length
        val q = s.indexOf('?')
        if (q >= 0) cut = minOf(cut, q)
        val f = s.indexOf('#')
        if (f >= 0) cut = minOf(cut, f)
        return s.substring(0, cut)
    }

    /** 路径末段的文件扩展名（小写、无点）；末段没有扩展名返回空串。 */
    private fun extensionOf(path: String): String {
        var segment = path
        val slash = segment.lastIndexOf('/')
        if (slash >= 0) segment = segment.substring(slash + 1)
        val dot = segment.lastIndexOf('.')
        if (dot < 0 || dot == segment.length - 1) return ""
        return segment.substring(dot + 1).lowercase(Locale.ROOT)
    }

    /** URL 路径带常见媒体扩展名（直链特征）。 */
    private fun hasMediaExtension(url: String) = MEDIA_EXTENSIONS.contains(extensionOf(pathOf(url)))

    /**
     * 是否「解析端点形态」（需要预解析）：路径以 .php 结尾，或路径末段不带任何文件扩展名。
     * 带媒体扩展名的直链返回 false（跳过预解析）；其它带扩展名的路径（如 .html）不是直链特征，
     * 仍按端点处理——预解析探不到自然保留原址，不会误伤。
     */
    private fun isRelayEndpoint(url: String): Boolean {
        val path = pathOf(url)
        if (path.lowercase(Locale.ROOT).endsWith(".php")) return true
        val ext = extensionOf(path)
        if (ext.isEmpty()) return true
        return !MEDIA_EXTENSIONS.contains(ext)
    }

    /** 授权类拒绝定性（纯函数）：终点响应是否在明说「你没资格」。 */
    private fun authRefusalOf(code: Int, contentType: String?, body: String?): String {
        if (body.isNullOrBlank()) return ""
        val json = runCatching { JSONObject(body.trim()) }.getOrNull() ?: return ""
        var msg = ""
        for (key in arrayOf("msg", "message")) {
            if (json.has(key)) {
                val v = json.optString(key, "")
                if (v.isNotBlank()) {
                    msg = v
                    break
                }
            }
        }
        if (msg.isBlank()) return ""
        val jsonCode = if (json.has("code")) json.optInt("code", -1) else -1
        val lower = msg.lowercase(Locale.ROOT)
        val authWords = msg.contains("未授权") || msg.contains("未登录") || msg.contains("未登陆") ||
            msg.contains("签名") || lower.contains("unauthorized") || lower.contains("not authorized") ||
            lower.contains("invalid signature") || lower.contains("not logged in")
        val httpAuth = code == 401 || code == 403
        val jsonAuth = jsonCode == 401 || jsonCode == 403
        if ((httpAuth || jsonAuth) && authWords) return msg.trim()
        return ""
    }

    /**
     * 预解析结果是否可采用为真链：最终响应 2xx，且
     * Content-Type 以 audio/ 或 video/ 开头、或为 application/octet-stream、或最终 URL 路径带媒体扩展名。
     * text/html 等页面型响应（分享页被当媒体的典型形态）在最终 URL 无媒体扩展名时判失败。
     */
    private fun isMediaResult(code: Int, contentType: String?, finalUrl: String): Boolean {
        if (code < 200 || code >= 300) return false
        var type = contentType ?: ""
        val semi = type.indexOf(';')
        if (semi >= 0) type = type.substring(0, semi)
        type = type.trim().lowercase(Locale.ROOT)
        if (type.startsWith("audio/") || type.startsWith("video/")) return true
        if (type == "application/octet-stream") return true
        return hasMediaExtension(finalUrl)
    }

    /**
     * 对 media 的地址做桥内预解析（对标夫子 LxPreResolve）：
     * 端点形态才探；成功返回换上最终地址的新 MusicMedia（quality/headers 沿用脚本原样），
     * 其余一切情况原样返回入参 media。红线：任何探不到/探错（异常、超时、非 2xx、HTML 或不明类型）
     * 一律保留脚本原址原样返回，交播放器再试——绝不因预解析失败判歌曲死刑。
     * 本方法必须在后台线程调用（含网络）。
     */
    private fun preResolveDetailed(platform: String, media: MusicMedia): PreResolveProbe {
        if (media.url.isBlank()) return PreResolveProbe(media, "")
        if (!isRelayEndpoint(media.url)) return PreResolveProbe(media, "")
        val host = runCatching { java.net.URI(media.url).host }.getOrNull().orEmpty()
        val start = android.os.SystemClock.elapsedRealtime()
        val client = OkGoHelper.getDefaultClient() ?: return PreResolveProbe(media, "")
        val probeClient = client.newBuilder()
            .connectTimeout(PRE_RESOLVE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PRE_RESOLVE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        return try {
            val builder = Request.Builder().url(media.url).get()
            var scriptUa = false
            for ((k, v) in media.headers) {
                if (k.isBlank() || v.isBlank()) continue
                // r425：剥离 Accept-Encoding（OkHttp 自带该头时不解压）
                if (k.equals("Accept-Encoding", ignoreCase = true)) continue
                if (k.equals("User-Agent", ignoreCase = true)) scriptUa = true
                builder.header(k, v)
            }
            if (!scriptUa) builder.header("User-Agent", DESKTOP_UA)
            // 媒体结果只读响应头不读体：拿到最终状态/类型/地址后即关；
            // 非媒体结果才多看一眼小段体（peek 不消费）：只为把授权类拒绝定性出来，
            // 定性不改变「探不到就保留原址」的红线，结论由桥侧决定怎么呈现。
            val result = probeClient.newCall(builder.build()).execute().use { response ->
                val code = response.code
                val contentType = response.header("Content-Type")
                val finalUrl = response.request.url.toString()
                val cost = android.os.SystemClock.elapsedRealtime() - start
                val adopt = isMediaResult(code, contentType, finalUrl)
                var refusal = ""
                if (!adopt) {
                    refusal = runCatching { response.peekBody(4096).string() }
                        .getOrNull()?.let { authRefusalOf(code, contentType, it) }.orEmpty()
                }
                LOG.i(
                    "music-media pre-resolve platform=" + platform + " host=" + host +
                        " status=" + code + " type=" + (contentType ?: "") +
                        " finalHost=" + runCatching { java.net.URI(finalUrl).host }.getOrNull().orEmpty() +
                        " adopt=" + (if (adopt) "真链" else "保留原址") + " ms=" + cost +
                        (if (refusal.isEmpty()) "" else " 授权拒绝=" + refusal),
                )
                if (!adopt) PreResolveProbe(media, refusal)
                else if (finalUrl == media.url) PreResolveProbe(media, "")
                else PreResolveProbe(media.copy(url = finalUrl), "")
            }
            result
        } catch (e: Exception) {
            LOG.i(
                "music-media pre-resolve fail platform=" + platform + " host=" + host +
                    " ms=" + (android.os.SystemClock.elapsedRealtime() - start) + " err=" + e.message,
            )
            PreResolveProbe(media, "")
        }
    }

    /** 超时定性（对标夫子 MusicRepository.isTimeout）：异常链里出现 timeout 字样即算超时。 */
    private fun isTimeout(e: Throwable): Boolean {
        var cur: Throwable? = e
        for (i in 0 until 6) {
            if (cur == null) break
            val name = cur.javaClass.simpleName.lowercase(Locale.ROOT)
            if (name.contains("timeout")) return true
            val message = cur.message
            if (message != null) {
                val lower = message.lowercase(Locale.ROOT)
                if (lower.contains("timeout") || lower.contains("timed out")) return true
            }
            cur = cur.cause
        }
        return false
    }

    // --------------------------------------------------------------- 试听检测（AVBox 多加的一道，夫子没有）

    /**
     * 试听检测：搜出时长 vs 实测流时长。流头只取 64KB 解析音频头
     * （FLAC STREAMINFO / MP3 Xing / M4A mvhd），1–2 秒即可判定，不用等完整时长。
     * 探不到（未知格式/m3u8/网络失败）一律放行，不判死刑。
     * 试听判定：实测 ≤30 秒 且不到搜出时长的一半。
     */
    private fun isTrialClip(song: MusicSong, media: MusicMedia): Boolean {
        val searchedMs = song.durationSec * 1000L
        if (searchedMs <= 0) return false
        val probedMs = if (media.url.lowercase(Locale.ROOT).contains(".m3u8")) {
            probeM3u8DurationMs(media) ?: return false
        } else {
            probeStreamDurationMs(media) ?: return false
        }
        if (probedMs <= 0) return false
        val trial = probedMs <= 30_000 && probedMs * 2 < searchedMs
        if (trial) {
            LOG.i(
                "music-media trial-check [" + song.title + "] searched=" + song.durationSec +
                    "s probed=" + (probedMs / 1000) + "s -> 试听",
            )
        }
        return trial
    }

    /** 流头探针：Range 取前 64KB，依次试 FLAC / MP3 / M4A，探不到返回 null。 */
    private fun probeStreamDurationMs(media: MusicMedia): Long? {
        val client = OkGoHelper.getDefaultClient() ?: return null
        val probeClient = client.newBuilder()
            .connectTimeout(TRIAL_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(TRIAL_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        val head = fetchHeadBytes(probeClient, media, 65536) ?: return null
        parseFlacDurationMs(head)?.let { return it }
        parseMp3DurationMs(head)?.let { return it }
        parseM4aDurationMs(head)?.let { return it }
        // 头里没有：取文件尾 1MB 再试（M4A moov 在尾、OGG/Opus 末页总帧数）
        val tail = fetchTailBytes(probeClient, media, 1048576) ?: return null
        parseM4aTailDurationMs(tail)?.let { return it }
        if (containsOpusHead(head)) parseOggOpusDurationMs(tail)?.let { return it }
        return null
    }

    /** Range 取流头（最多 maxBytes），读完即关；服务器不认 Range 时只读前 maxBytes。 */
    private fun fetchHeadBytes(client: okhttp3.OkHttpClient, media: MusicMedia, maxBytes: Int): ByteArray? {
        return try {
            val builder = Request.Builder().url(media.url).get().header("Range", "bytes=0-" + (maxBytes - 1))
            for ((k, v) in media.headers) {
                if (k.isBlank() || v.isBlank()) continue
                if (k.equals("Accept-Encoding", ignoreCase = true)) continue
                builder.header(k, v)
            }
            client.newCall(builder.build()).execute().use { response ->
                val body = response.body ?: return@use null
                val stream = body.byteStream()
                val buf = ByteArray(maxBytes)
                var read = 0
                while (read < maxBytes) {
                    val n = stream.read(buf, read, maxBytes - read)
                    if (n < 0) break
                    read += n
                }
                if (read <= 0) null else buf.copyOf(read)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Range 取文件尾（最多 maxBytes）：只要 206 才认，服务器不认 Range 就返回 null。 */
    private fun fetchTailBytes(client: okhttp3.OkHttpClient, media: MusicMedia, maxBytes: Int): ByteArray? {
        return try {
            val builder = Request.Builder().url(media.url).get().header("Range", "bytes=-$maxBytes")
            for ((k, v) in media.headers) {
                if (k.isBlank() || v.isBlank()) continue
                if (k.equals("Accept-Encoding", ignoreCase = true)) continue
                builder.header(k, v)
            }
            client.newCall(builder.build()).execute().use { response ->
                if (response.code != 206) return@use null
                val body = response.body ?: return@use null
                val stream = body.byteStream()
                val buf = ByteArray(maxBytes)
                var read = 0
                while (read < maxBytes) {
                    val n = stream.read(buf, read, maxBytes - read)
                    if (n < 0) break
                    read += n
                }
                if (read <= 0) null else buf.copyOf(read)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** M4A：尾部 bytes 里扫 moov 标记，再读 mvhd（moov 在文件尾时用）。 */
    private fun parseM4aTailDurationMs(data: ByteArray): Long? {
        var i = 0
        while (i + 4 <= data.size) {
            if (data[i] == 'm'.code.toByte() && data[i + 1] == 'o'.code.toByte() &&
                data[i + 2] == 'o'.code.toByte() && data[i + 3] == 'v'.code.toByte()
            ) {
                parseMvhd(data, i + 4, data.size)?.let { return it }
            }
            i++
        }
        return null
    }

    /** 头里有没有 OpusHead（OGG/Opus 文件用 48kHz 算时长）。 */
    private fun containsOpusHead(data: ByteArray): Boolean {
        val magic = "OpusHead".toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..data.size - magic.size) {
            for (j in magic.indices) if (data[i + j] != magic[j]) continue@outer
            return true
        }
        return false
    }

    /** OGG/Opus：尾部最后一个 OggS 页的 granule（总采样数）/ 48000。 */
    private fun parseOggOpusDurationMs(data: ByteArray): Long? {
        var lastGranule = -1L
        var i = 0
        while (i + 27 <= data.size) {
            if (data[i] == 'O'.code.toByte() && data[i + 1] == 'g'.code.toByte() &&
                data[i + 2] == 'g'.code.toByte() && data[i + 3] == 'S'.code.toByte()
            ) {
                var granule = 0L
                for (j in 0 until 8) granule = granule or ((data[i + 6 + j].toLong() and 0xFF) shl (8 * j))
                if (granule > 0) lastGranule = granule
            }
            i++
        }
        if (lastGranule <= 0) return null
        return lastGranule * 1000 / 48000
    }

    /** m3u8：拉清单加总 EXTINF 时长；主清单（无 EXTINF）或拉不到就返回 null。 */
    private fun probeM3u8DurationMs(media: MusicMedia): Long? {
        return try {
            val client = OkGoHelper.getDefaultClient() ?: return null
            val probeClient = client.newBuilder()
                .connectTimeout(TRIAL_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(TRIAL_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build()
            val builder = Request.Builder().url(media.url).get()
            for ((k, v) in media.headers) {
                if (k.isBlank() || v.isBlank()) continue
                if (k.equals("Accept-Encoding", ignoreCase = true)) continue
                builder.header(k, v)
            }
            probeClient.newCall(builder.build()).execute().use { response ->
                val body = response.body ?: return@use null
                val text = body.source().readUtf8(524288) // 最多读 512KB 清单
                var sum = 0.0
                var found = false
                for (line in text.lineSequence()) {
                    val t = line.trim()
                    if (!t.startsWith("#EXTINF:")) continue
                    val num = t.substring(8).substringBefore(',').trim().toDoubleOrNull() ?: continue
                    if (num > 0) { sum += num; found = true }
                }
                if (!found || sum <= 0) null else (sum * 1000).toLong()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun readIntBE(data: ByteArray, off: Int): Int? {
        if (off < 0 || off + 4 > data.size) return null
        return ((data[off].toInt() and 0xFF) shl 24) or ((data[off + 1].toInt() and 0xFF) shl 16) or
            ((data[off + 2].toInt() and 0xFF) shl 8) or (data[off + 3].toInt() and 0xFF)
    }

    private fun readLongBE(data: ByteArray, off: Int): Long? {
        if (off < 0 || off + 8 > data.size) return null
        var v = 0L
        for (j in 0 until 8) v = (v shl 8) or (data[off + j].toLong() and 0xFF)
        return v
    }

    /** FLAC：STREAMINFO 块里的总采样数 / 采样率。 */
    private fun parseFlacDurationMs(data: ByteArray): Long? {
        if (data.size < 42) return null
        if (!(data[0] == 'f'.code.toByte() && data[1] == 'L'.code.toByte() &&
                data[2] == 'a'.code.toByte() && data[3] == 'C'.code.toByte())) return null
        // byte 4：块类型（低 7 位，0 = STREAMINFO）；5-7：块长度（24 位 BE，应为 34）
        if ((data[4].toInt() and 0x7F) != 0) return null
        val len = ((data[5].toInt() and 0xFF) shl 16) or ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
        if (len < 34 || data.size < 8 + 34) return null
        val o = 8
        // STREAMINFO：min/max blocksize(2+2) min/max framesize(3+3) = 10 字节后是 8 字节：
        // 采样率 20 位 + 声道 3 位 + 位深 5 位 + 总采样 36 位
        val sampleRate = ((data[o + 10].toInt() and 0xFF) shl 12) or
            ((data[o + 11].toInt() and 0xFF) shl 4) or ((data[o + 12].toInt() and 0xFF) shr 4)
        if (sampleRate <= 0) return null
        val totalSamples = ((data[o + 13].toLong() and 0x0F) shl 32) or
            ((data[o + 14].toLong() and 0xFF) shl 24) or
            ((data[o + 15].toLong() and 0xFF) shl 16) or
            ((data[o + 16].toLong() and 0xFF) shl 8) or
            (data[o + 17].toLong() and 0xFF)
        if (totalSamples <= 0) return null
        return totalSamples * 1000 / sampleRate
    }

    /** MP3：Xing/Info 头里的总帧数 × 每帧采样数 / 采样率。无 Xing 不估算（VBR 会误判）。 */
    private fun parseMp3DurationMs(data: ByteArray): Long? {
        var off = 0
        // 跳过 ID3v2（10 字节头 + 同步安全长度）
        if (data.size >= 10 && data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()) {
            val size = ((data[6].toInt() and 0x7F) shl 21) or ((data[7].toInt() and 0x7F) shl 14) or
                ((data[8].toInt() and 0x7F) shl 7) or (data[9].toInt() and 0x7F)
            off = 10 + size
        }
        // 找帧同步（11 位 1），最多扫前 8KB
        val limit = minOf(data.size - 4, off + 8192)
        var i = off
        while (i < limit) {
            if (data[i] == 0xFF.toByte() && (data[i + 1].toInt() and 0xE0) == 0xE0) break
            i++
        }
        if (i >= limit) return null
        val b1 = data[i + 1].toInt() and 0xFF
        val b2 = data[i + 2].toInt() and 0xFF
        val versionBits = (b1 shr 3) and 0x03 // 0=MPEG2.5 2=MPEG2 3=MPEG1
        val layerBits = (b1 shr 1) and 0x03 // 1=Layer III 2=Layer II 3=Layer I
        val bitrateIndex = (b2 shr 4) and 0x0F
        val sampleRateIndex = (b2 shr 2) and 0x03
        val channelMode = (data[i + 3].toInt() and 0xFF) shr 6 // 3=单声道
        if (versionBits == 1 || layerBits == 0 || bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) return null
        val sampleRate = when (versionBits) {
            3 -> intArrayOf(44100, 48000, 32000)[sampleRateIndex]
            2 -> intArrayOf(22050, 24000, 16000)[sampleRateIndex]
            else -> intArrayOf(11025, 12000, 8000)[sampleRateIndex]
        }
        val samplesPerFrame = when (layerBits) {
            1 -> if (versionBits == 3) 1152 else 576
            3 -> 384
            else -> 1152
        }
        // Xing/Info 偏移：帧头 4 字节 + 边信息（MPEG1 立体声 32/单声道 17；MPEG2/2.5 立体声 17/单声道 9）
        val xingOff = i + 4 + when {
            versionBits == 3 -> if (channelMode == 3) 17 else 32
            else -> if (channelMode == 3) 9 else 17
        }
        if (xingOff + 8 > data.size) return null
        val tag = String(data, xingOff, 4, Charsets.US_ASCII)
        if (tag != "Xing" && tag != "Info") return null
        val flags = readIntBE(data, xingOff + 4) ?: return null
        if (flags and 0x01 == 0) return null // 无总帧数
        val frames = readIntBE(data, xingOff + 8) ?: return null
        if (frames <= 0 || sampleRate <= 0) return null
        return frames.toLong() * samplesPerFrame * 1000 / sampleRate
    }

    /** M4A/MP4：moov/mvhd 里的 timescale + duration。moov 在文件尾时探不到，放行。 */
    private fun parseM4aDurationMs(data: ByteArray): Long? {
        if (data.size < 8) return null
        // 顶层 box 漫步找 moov（只在已取到的头里找）
        var off = 0
        while (off + 8 <= data.size) {
            val size = readIntBE(data, off) ?: return null
            val type = String(data, off + 4, 4, Charsets.US_ASCII)
            if (size < 8) return null
            if (type == "moov") {
                return parseMvhd(data, off + 8, off + size)
            }
            if (size == 1) return null // 64 位大尺寸，头里解析不了
            off += size
        }
        return null
    }

    private fun parseMvhd(data: ByteArray, start: Int, end: Int): Long? {
        var off = start
        while (off + 8 <= minOf(end, data.size)) {
            val size = readIntBE(data, off) ?: return null
            val type = String(data, off + 4, 4, Charsets.US_ASCII)
            if (size < 8) return null
            if (type == "mvhd") {
                val content = off + 8
                if (content >= data.size) return null
                val version = data[content].toInt() and 0xFF
                return if (version == 1) {
                    if (content + 32 > data.size) return null
                    val timescale = readIntBE(data, content + 20) ?: return null
                    val duration = readLongBE(data, content + 24) ?: return null
                    if (timescale <= 0 || duration <= 0) null else duration * 1000 / timescale
                } else {
                    if (content + 20 > data.size) return null
                    val timescale = readIntBE(data, content + 12) ?: return null
                    val duration = readIntBE(data, content + 16) ?: return null
                    if (timescale <= 0 || duration <= 0) null else duration.toLong() * 1000 / timescale
                }
            }
            off += size
        }
        return null
    }

    /** 判断 extra 里有没有脚本认的平台标识字段 */
    private fun hasPlatformId(song: MusicSong): Boolean {
        val e = song.extra
        return when (song.platform) {
            "kg" -> e.has("hash") || e.has("types")
            "tx" -> e.has("songmid") || e.has("songId") || e.has("mid")
            "kw" -> e.has("DC_TARGETID") || e.has("rid") || e.has("musicrid")
            "mg" -> e.has("copyrightId")
            "wy" -> e.has("id")
            else -> e.length() > 0
        }
    }

    /**
     * 在同平台重搜，拿一首同名歌的完整 extra。
     *
     * 这是「老数据播不出」的兜底：源和脚本都没坏，只是队列里存的那份 extra 不全。
     * 2.39 详情短缓存（对标夫子 5 分钟）：同一首歌 5 分钟内命中缓存，不再重搜。
     */
    private fun refillExtra(song: MusicSong): MusicSong? {
        val cacheKey = song.dedupeKey
        val cachedExtra = refillCacheExtra
        if (cacheKey.isNotEmpty() && cacheKey == refillCacheKey && cachedExtra != null &&
            android.os.SystemClock.elapsedRealtime() - refillCacheTime < REFILL_CACHE_TTL_MS) {
            LOG.i("music-media extra refill cached [" + song.title + "]")
            return song.copy(
                extra = cachedExtra,
                qualities = refillCacheQualities,
                durationSec = if (refillCacheDurationSec > 0) refillCacheDurationSec else song.durationSec,
            )
        }
        val source = MusicStore.find(song.sourceId) ?: return null
        if (source.kind != MusicSourceKind.LX) return null
        val runtime = runCatching { LxRuntime.obtain(source) }.getOrNull() ?: return null
        if (!runtime.isReady) return null
        val keyword = (song.title + " " + song.artist).trim()
        if (keyword.isEmpty()) return null
        val page = runCatching {
            LxSearch.search(runtime, song.platform, keyword, 1, source.id, source.name)
        }.getOrNull() ?: return null
        val match = page.songs.firstOrNull { it.title == song.title && it.artist == song.artist }
            ?: page.songs.firstOrNull { it.title == song.title }
            ?: return null
        if (!hasPlatformId(match)) return null
        if (cacheKey.isNotEmpty()) {
            refillCacheKey = cacheKey
            refillCacheExtra = match.extra
            refillCacheQualities = match.qualities
            refillCacheDurationSec = match.durationSec
            refillCacheTime = android.os.SystemClock.elapsedRealtime()
        }
        LOG.i("music-media extra refilled [" + song.title + "] keys=" +
            match.extra.keys().asSequence().joinToString(","))
        return song.copy(
            extra = match.extra,
            qualities = match.qualities,
            durationSec = if (match.durationSec > 0) match.durationSec else song.durationSec,
        )
    }

    /**
     * 参考时长：歌本身搜出时长未知时（老数据、插件没给时长），拿歌名去其它洛雪平台搜同曲，
     * 取第一家有时长的版本作试听判定的参考。只搜一页、命中即停；搜不到返回 null，调用方
     * 保持未知、试听判定照旧放行。调用方须在 IO 线程调（与换源同曲同路）。
     */
    private fun fillReferenceDuration(song: MusicSong): Int? {
        val keyword = (song.title + " " + song.artist).trim()
        if (keyword.isEmpty()) return null
        val others = MusicStore.searchable().filter { it.id != song.sourceId }
        for (platform in MusicToggleMatch.PLATFORM_ORDER) {
            if (platform == song.platform) continue
            for (other in others) {
                val runtime = runCatching { LxRuntime.obtain(other) }.getOrNull() ?: continue
                if (!runtime.isReady) continue
                val platforms = runtime.sourcePlatforms.ifEmpty { setOf("kg") }
                if (platform !in platforms) continue
                val page = runCatching {
                    LxSearch.search(runtime, platform, keyword, 1, other.id, other.name)
                }.getOrNull() ?: continue
                val match = MusicToggleMatch.pick(song, page.songs)
                    ?: page.songs.firstOrNull { it.title == song.title }
                if (match != null && match.durationSec > 0) {
                    LOG.i(
                        "music-media reference duration [" + song.title + "] platform=" + platform +
                            " duration=" + match.durationSec + "s",
                    )
                    return match.durationSec
                }
                // 这个平台搜到了但没时长，换下一平台（同平台其它源结果相同，不再试）。
                break
            }
        }
        return null
    }

    /**
     * MusicFree 源的取链。
     *
     * 只调一次 getMediaSource，把整个 extra 原样回传——
     * 插件靠里面的自定义字段认歌，我们不该按档位循环重试
     * （每次重试都是完整一次插件执行，很贵）。
     * 档位只作为提示传进去，插件不支持就自己降级。
     */
    private fun tryMusicFreeSource(
        source: MusicSource,
        song: MusicSong,
        levels: List<String>,
    ): MusicMedia? {
        val host = runCatching { MusicFreeHost.obtain(source) }.getOrNull() ?: return null
        if (!host.isReady) {
            LOG.i("mf-media not-ready " + source.name + " : " + host.lastError)
            return null
        }
        val primary = levels.firstOrNull() ?: "standard"
        val itemJson = song.extra.toString()
        val media = runCatching { host.getMediaSource(itemJson, primary) }.getOrNull()

        if (media == null || media.url.isBlank()) {
            MusicStore.noteHealth(source.id, false)
            LOG.i(
                "mf-media miss [" + song.title + "] quality=" + primary +
                    " plugin=" + source.name,
            )
            return null
        }

        // 试听同样丢掉（与洛雪竞速同口径）：检出试听按取不到处理，走换源同曲兜底。
        val withHeaders = media.copy(
            headers = if (media.headers.isEmpty()) headersFor(song.platform) else media.headers,
        )
        if (isTrialClip(song, withHeaders)) {
            MusicStore.noteHealth(source.id, false)
            LOG.i("mf-media trial dropped [" + song.title + "] plugin=" + source.name)
            return null
        }

        MusicStore.noteHealth(source.id, true)
        LOG.i("mf-media ok [" + song.title + "] quality=" + primary + " plugin=" + source.name)
        return media.copy(
            headers = if (media.headers.isEmpty()) headersFor(song.platform) else media.headers,
            quality = media.quality.ifBlank { primary },
        )
    }

    /** 各平台取到的直链普遍需要 Referer，否则 403 */
    private fun headersFor(platform: String): Map<String, String> = when (platform) {
        "kg" -> mapOf("User-Agent" to UA_PC)
        "kw" -> mapOf("User-Agent" to UA_PC, "Referer" to "http://www.kuwo.cn/")
        "tx" -> mapOf("User-Agent" to UA_PC, "Referer" to "https://y.qq.com/")
        "wy" -> mapOf("User-Agent" to UA_PC, "Referer" to "https://music.163.com/")
        "mg" -> mapOf("User-Agent" to UA_ANDROID)
        else -> mapOf("User-Agent" to UA_PC)
    }

    // ============================================================ 歌词

    /** 拉歌词。洛雪脚本不负责歌词，走公开的歌词接口。 */
    suspend fun lyric(song: MusicSong): String? = lyricResult(song).text

    enum class LyricStatus { FOUND, INSTRUMENTAL, NOT_FOUND }

    data class LyricResult(val status: LyricStatus, val text: String?)

    /**
     * 拉歌词（带空态，2.95）：锁定/导入 > 纯音乐标记 > MusicFree 插件 >
     * 平台链（网易→QQ→酷狗）> LRCLIB 兜底。
     */
    suspend fun lyricResult(song: MusicSong): LyricResult = withContext(Dispatchers.IO) {
        val key = MusicLyricOffset.songKey(song)
        // 手动锁定/导入的歌词优先，锁定后自动拉取不再覆盖
        val locked = MusicLyricSearch.Lock.getLocked(key)
        if (!locked.isNullOrBlank()) {
            DebugLogStore.add(
                "music",
                "歌词来源=锁定（" + MusicLyricSearch.Lock.lockedSource(key) + "） [" +
                    song.title + "] 长度=" + locked.length,
            )
            return@withContext LyricResult(LyricStatus.FOUND, locked)
        }
        // 标记过纯音乐：不再反复拉取
        if (MusicLyricSearch.Lock.isInstrumental(key)) {
            return@withContext LyricResult(LyricStatus.INSTRUMENTAL, null)
        }
        // MusicFree 插件如果实现了 getLyric，优先用它（前提是引擎开着）
        val src = MusicStore.find(song.sourceId)
        if (src != null && src.kind == MusicSourceKind.MUSIC_FREE &&
            MusicStore.musicFreeEnabled.value
        ) {
            val byPlugin = runCatching {
                MusicFreeHost.obtain(src).getLyric(song.extra.toString())
            }.getOrNull()
            if (!byPlugin.isNullOrBlank()) return@withContext LyricResult(LyricStatus.FOUND, byPlugin)
        }

        // 取词顺序（2.82，2026-11-12 实查：网易云那份最准——勇气/唯一与酷狗 hash 版时间一致，
        // 制作信息行都压在 0:00-0:15；QQ 那份把制作信息行拉长到 0:25、酷狗关键词搜曾拿到错版词。
        // 用户定：统一走网易云优先。py 的歌（酷我）也没有 hash，同样走网易云优先）：
        //   有 hash：酷狗 hash 精确查（带逐字时间）→ 网易云 → QQ
        //   没 hash：网易云 → QQ → 酷狗关键词搜
        lastLyricWordTimed = false
        val hash = song.extra.optString("hash")
        // 2.37：本平台优先——酷我/咪咕的歌先走自家取词器（夫子同款思路，接口沙箱实测可用），
        // 拿不到再走原有跨平台链（歌名+歌手在别家找词）。
        val ownAttempt = when (song.platform) {
            "kw" -> "kw" to { fetchKuwoLyric(song) }
            "mg" -> "mg" to { fetchMiguLyric(song) }
            else -> null
        }
        val baseAttempts = if (hash.isNotBlank()) {
            listOf(
                "kg" to { fetchKugouLyricByHash(song) },
                "wy" to { fetchNeteaseLyric(song) },
                "tx" to { fetchQqLyric(song) },
            )
        } else {
            listOf(
                "wy" to { fetchNeteaseLyric(song) },
                "tx" to { fetchQqLyric(song) },
                "kg" to { fetchKugouLyricByKeyword(song) },
            )
        }
        val attempts = listOfNotNull(ownAttempt) + baseAttempts
        for ((name, fetcher) in attempts) {
            val lrc = runCatching { fetcher() }.getOrElse { th ->
                LOG.i("echo-music lyric source failed [$name] " + th.message)
                null
            }
            if (!lrc.isNullOrBlank()) {
                LOG.i("echo-music lyric ok [" + song.title + "] from=" + name + " len=" + lrc.length)
                DebugLogStore.add(
                    "music",
                    "歌词来源=" + name + (if (lastLyricWordTimed) "·逐字" else "") +
                        " [" + song.title + "] 首行=" + firstLyricTag(lrc) + " 长度=" + lrc.length,
                )
                return@withContext LyricResult(LyricStatus.FOUND, lrc)
            }
        }
        // wencore 独立歌词包（2.03）：评分 LRCLIB + 多源拉取（网易→酷我→LRCLIB），逐词解析；
        // 仍在锁定/导入/纯音乐标记/平台链之后、旧 LRCLIB 兜底之前，拿不到就继续走旧兜底
        val wencore = runCatching { MusicLyricSearch.fetchWencoreLyric(song) }.getOrNull()
        if (wencore != null) {
            if (wencore.instrumental) {
                MusicLyricSearch.Lock.setInstrumental(key, true)
                return@withContext LyricResult(LyricStatus.INSTRUMENTAL, null)
            }
            if (!wencore.text.isNullOrBlank()) {
                lastLyricWordTimed = wencore.wordTimed
                LOG.i("echo-music lyric ok [" + song.title + "] from=wencore-" + wencore.source + " len=" + wencore.text.length)
                DebugLogStore.add(
                    "music",
                    "歌词来源=wencore-" + wencore.source + (if (wencore.wordTimed) "·逐字" else "") +
                        " [" + song.title + "] 首行=" + firstLyricTag(wencore.text) + " 长度=" + wencore.text.length,
                )
                return@withContext LyricResult(LyricStatus.FOUND, wencore.text)
            }
        }
        // LRCLIB 兜底（2.95）：平台链都没拿到时再试；纯音乐会记标记，下次不再拉
        val lrclib = runCatching { MusicLyricSearch.fetchLrclibLyric(song) }.getOrNull()
        if (lrclib != null) {
            if (lrclib.instrumental) {
                MusicLyricSearch.Lock.setInstrumental(key, true)
                return@withContext LyricResult(LyricStatus.INSTRUMENTAL, null)
            }
            if (!lrclib.text.isNullOrBlank()) {
                LOG.i("echo-music lyric ok [" + song.title + "] from=lrclib len=" + lrclib.text.length)
                DebugLogStore.add(
                    "music",
                    "歌词来源=lrclib" + (if (lrclib.synced) "" else "·纯文本") +
                        " [" + song.title + "] 首行=" + firstLyricTag(lrclib.text) +
                        " 长度=" + lrclib.text.length,
                )
                return@withContext LyricResult(LyricStatus.FOUND, lrclib.text)
            }
        }
        LOG.i("echo-music lyric miss [" + song.title + "] all sources empty")
        LyricResult(LyricStatus.NOT_FOUND, null)
    }

    /**
     * 搜歌词面板的候选（2.95）：按用户改过的“歌名 歌手”查，平台链（网易→QQ→酷狗）
     * + LRCLIB 兜底；逐词优先，其次按时长接近度。只返回能拿到 LRC 文本的候选。
     */
    suspend fun searchLyricCandidates(
        song: MusicSong,
        queryTitle: String,
        queryArtist: String,
    ): List<MusicLyricSearch.LyricCandidate> = withContext(Dispatchers.IO) {
        val title = queryTitle.trim().ifBlank { song.title }
        val artist = queryArtist.trim().ifBlank { song.artist }
        val out = ArrayList<MusicLyricSearch.LyricCandidate>()
        val seen = HashSet<String>()
        fun addCandidate(candidate: MusicLyricSearch.LyricCandidate) {
            val dedupKey = candidate.title + "|" + candidate.artist + "|" + candidate.source
            if (candidate.lrc.isBlank() || !seen.add(dedupKey)) return
            out.add(candidate)
        }
        // 网易云：搜歌名取前 3 个 id，各拉一次歌词
        runCatching {
            val keyword = java.net.URLEncoder.encode(title + " " + artist, "UTF-8")
            val body = httpGetWithHeaders(
                "https://music.163.com/api/search/get?s=$keyword&type=1&limit=3&offset=0",
                mapOf("Referer" to "https://music.163.com/"),
            )
            val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs")
                ?: return@runCatching
            for (i in 0 until songs.length()) {
                val item = songs.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                if (id <= 0L) continue
                val lrc = neteaseLyricById(id.toString()) ?: continue
                val singer = item.optJSONArray("ar")?.let { ar ->
                    buildList {
                        for (s in 0 until ar.length()) {
                            ar.optJSONObject(s)?.optString("name")
                                ?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }.joinToString("、")
                }.orEmpty()
                addCandidate(
                    MusicLyricSearch.LyricCandidate(
                        title = item.optString("name"),
                        artist = singer,
                        source = "网易云",
                        durationSec = item.optInt("dt", 0) / 1000,
                        wordTimed = MusicLyricSearch.isWordTimed(lrc),
                        preview = MusicLyricSearch.previewOf(lrc),
                        lrc = lrc,
                    ),
                )
            }
        }
        // QQ：搜歌名取前 3 个 mid，各拉一次歌词
        runCatching {
            val keyword = java.net.URLEncoder.encode(title + " " + artist, "UTF-8")
            val body = httpGetWithHeaders(
                "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=3&w=$keyword&format=json",
                mapOf("Referer" to "https://y.qq.com/"),
            )
            val list = JSONObject(body).optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list") ?: return@runCatching
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val mid = item.optString("songmid")
                if (mid.isBlank()) continue
                val lrc = qqLyricByMid(mid) ?: continue
                val singer = item.optJSONArray("singer")?.let { singers ->
                    buildList {
                        for (s in 0 until singers.length()) {
                            singers.optJSONObject(s)?.optString("name")
                                ?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }.joinToString("、")
                }.orEmpty()
                addCandidate(
                    MusicLyricSearch.LyricCandidate(
                        title = item.optString("songname"),
                        artist = singer,
                        source = "QQ",
                        durationSec = item.optInt("interval", 0),
                        wordTimed = MusicLyricSearch.isWordTimed(lrc),
                        preview = MusicLyricSearch.previewOf(lrc),
                        lrc = lrc,
                    ),
                )
            }
        }
        // 酷狗：关键词搜歌词，取前 3 条（KRC 优先，带逐词时间）
        runCatching {
            val keyword = java.net.URLEncoder.encode(title + " " + artist, "UTF-8")
            val body = httpGet(
                "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=$keyword&duration=&hash=",
            )
            val candidates = JSONObject(body).optJSONArray("candidates") ?: return@runCatching
            for (i in 0 until minOf(candidates.length(), 3)) {
                val c = candidates.optJSONObject(i) ?: continue
                val id = c.optString("id")
                val accessKey = c.optString("accesskey")
                if (id.isBlank() || accessKey.isBlank()) continue
                val lrc = downloadKugouKrc(id, accessKey)
                    ?: downloadKugouLrc(id, accessKey)
                    ?: continue
                addCandidate(
                    MusicLyricSearch.LyricCandidate(
                        title = c.optString("song"),
                        artist = c.optString("singer"),
                        source = "酷狗",
                        durationSec = (c.optLong("duration") / 1000L).toInt(),
                        wordTimed = MusicLyricSearch.isWordTimed(lrc),
                        preview = MusicLyricSearch.previewOf(lrc),
                        lrc = lrc,
                    ),
                )
            }
        }
        // LRCLIB 兜底
        runCatching {
            out.addAll(MusicLyricSearch.fetchLrclibCandidates(song, title, artist))
        }
        // wencore 歌词包：评分 LRCLIB + 多源拉取；逐词的排前面
        runCatching {
            val hit = MusicLyricSearch.fetchWencoreLyric(title, artist, song.album, song.durationSec)
            if (!hit.instrumental && !hit.text.isNullOrBlank()) {
                addCandidate(
                    MusicLyricSearch.LyricCandidate(
                        title = title,
                        artist = artist,
                        source = "wencore·" + hit.source,
                        durationSec = song.durationSec,
                        wordTimed = hit.wordTimed,
                        preview = MusicLyricSearch.previewOf(hit.text),
                        lrc = hit.text,
                    ),
                )
            }
        }
        // 逐词优先，其次按时长接近度（与当前歌的时长差）
        out.sortWith(
            compareByDescending<MusicLyricSearch.LyricCandidate> { it.wordTimed }
                .thenBy { Math.abs(it.durationSec - song.durationSec) },
        )
        out
    }

    private var lastLyricWordTimed = false

    private fun firstLyricTag(lrc: String): String {
        val m = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]").find(lrc) ?: return "-"
        return m.value
    }

    // ------------------------------------------------------------ 歌词：酷狗

    /**
     * 酷狗歌词。
     *
     * 注意域名是 lyrics.kugou.com 而不是老的 krcs.kugou.com——
     * 后者现在恒返回空 candidates，是这次"没有歌词"的直接原因。
     */
    private fun fetchKugouLyricByHash(song: MusicSong): String? {
        val hash = song.extra.optString("hash")
        if (hash.isBlank()) return null
        return fetchKugouLyricBySearch(
            song,
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=&duration=&hash=" + hash,
            preferKrc = true,
        )
    }

    private fun fetchKugouLyricByKeyword(song: MusicSong): String? {
        val keyword = java.net.URLEncoder.encode(song.title + " " + song.artist, "UTF-8")
        return fetchKugouLyricBySearch(
            song,
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=$keyword&duration=&hash=",
            preferKrc = false,
        )
    }

    private fun fetchKugouLyricBySearch(song: MusicSong, searchUrl: String, preferKrc: Boolean): String? {
        val body = httpGet(searchUrl)
        if (body.isBlank()) return null
        val candidates = JSONObject(body).optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        // 取时长最接近的那条，避免拿到同名不同版本
        val picked = pickKugouCandidate(candidates, song)
        val id = picked?.optString("id").orEmpty()
        val accessKey = picked?.optString("accesskey").orEmpty()
        if (id.isEmpty() || accessKey.isEmpty()) return null
        if (preferKrc) {
            val krc = downloadKugouKrc(id, accessKey)
            if (!krc.isNullOrBlank()) {
                lastLyricWordTimed = true
                return krc
            }
        }
        return downloadKugouLrc(id, accessKey)
    }

    private fun downloadKugouLrc(id: String, accessKey: String): String? {
        val content = runCatching {
            JSONObject(
                httpGet(
                    "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8" +
                        "&id=" + id + "&accesskey=" + accessKey,
                ),
            ).optString("content")
        }.getOrNull().orEmpty()
        if (content.isEmpty()) return null
        val text = runCatching {
            String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull().orEmpty()
        if (text.isBlank()) return null
        return text.replace("\r\n", "\n")
    }

    private fun downloadKugouKrc(id: String, accessKey: String): String? {
        val content = runCatching {
            JSONObject(
                httpGet(
                    "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=krc&charset=utf8" +
                        "&id=" + id + "&accesskey=" + accessKey,
                ),
            ).optString("content")
        }.getOrNull().orEmpty()
        if (content.isEmpty()) return null
        val bytes = runCatching {
            android.util.Base64.decode(content, android.util.Base64.DEFAULT)
        }.getOrNull() ?: return null
        return krcBytesToLrc(bytes)
    }

    // KRC 转带逐字标签的 LRC 文本。KRC 格式：4 字节 "krc1" 头 + 异或加密的 zlib 数据；
    // 解开后每行是 [行起毫秒,行长毫秒]词[词偏毫秒,词长毫秒]词…，词偏相对行起。
    // 转出的词时间写成绝对毫秒（行起 + 词偏），由现有 parseLrc 的 <> 标签路径直接认。
    private fun krcBytesToLrc(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        if (bytes[0] != 'k'.code.toByte() || bytes[1] != 'r'.code.toByte() ||
            bytes[2] != 'c'.code.toByte() || bytes[3] != '1'.code.toByte()
        ) return null
        val key = byteArrayOf(
            64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, -50, -46, 110, 105,
        )
        val xored = ByteArray(bytes.size - 4)
        for (i in xored.indices) {
            xored[i] = (bytes[i + 4].toInt() xor key[i % key.size].toInt()).toByte()
        }
        val inflated = runCatching {
            val inflater = java.util.zip.Inflater()
            inflater.setInput(xored)
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            inflater.end()
            out.toByteArray()
        }.getOrNull() ?: return null
        val text = runCatching { String(inflated, Charsets.UTF_8) }.getOrNull() ?: return null
        val tag = Regex("\\[(\\d+),(\\d+)\\]")
        val outLines = ArrayList<String>()
        for (rawLine in text.lineSequence()) {
            val matches = tag.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val lineStart = matches[0].groupValues[1].toLongOrNull() ?: continue
            val sb = StringBuilder()
            sb.append("[").append(formatLrcTime(lineStart)).append("]")
            if (matches.size == 1) {
                val body = rawLine.substring(matches[0].range.last + 1).trim()
                if (body.isEmpty()) continue
                sb.append(body)
            } else {
                for (i in 1 until matches.size) {
                    val m = matches[i]
                    val offset = m.groupValues[1].toLongOrNull() ?: continue
                    val end = if (i + 1 < matches.size) matches[i + 1].range.first else rawLine.length
                    val word = rawLine.substring(m.range.last + 1, end)
                    if (word.isEmpty()) continue
                    sb.append("<").append(formatLrcTime(lineStart + offset)).append(">").append(word)
                }
            }
            outLines.add(sb.toString())
        }
        if (outLines.isEmpty()) return null
        return outLines.joinToString("\n")
    }

    private fun formatLrcTime(ms: Long): String {
        val totalCs = ms / 10
        val mm = totalCs / 6000
        val ss = (totalCs % 6000) / 100
        val cs = totalCs % 100
        return String.format("%02d:%02d.%02d", mm, ss, cs)
    }

    private fun pickKugouCandidate(
        candidates: org.json.JSONArray,
        song: MusicSong,
    ): JSONObject? {
        var best: JSONObject? = null
        var bestScore = Long.MAX_VALUE
        for (i in 0 until candidates.length()) {
            val c = candidates.optJSONObject(i) ?: continue
            if (c.optString("accesskey").isBlank()) continue
            val titleScore = if (sameSongName(c.optString("song"), song.title)) 0L else 1_000_000L
            val durScore = runCatching {
                Math.abs(c.optLong("duration") / 1000L - song.durationSec.toLong())
            }.getOrDefault(0L) * 10L
            val score = titleScore + durScore
            if (score < bestScore) {
                bestScore = score
                best = c
            }
        }
        // 2.43：没有歌名对上的就不拿（之前拿时长最接近的，搜不到时就是别人的词）。
        if (best == null || bestScore >= 1_000_000L) return null
        return best
    }

    private fun sameSongName(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        fun norm(s: String) = s.lowercase().replace(Regex("[\\s\\-_()（）\\[\\]【】]"), "")
        val x = norm(a)
        val y = norm(b)
        return x == y || x.contains(y) || y.contains(x)
    }

    private fun sameArtistName(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        fun norm(s: String) = s.lowercase().replace(Regex("[\\s\\-_()（）\\[\\]【】,，、&/]"), "")
        val x = norm(a)
        val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.contains(y) || y.contains(x)
    }

    // 2.43：关键词搜词必须先验歌名——搜出来的第一条不一定是这首歌（同名翻唱、
    // 搜不到时搜库会返回别的歌），不验就直接拿词会把别人的词贴到这首歌上。
    // 候选按匹配度排：歌名+歌手都对的在前，只歌名对的在后；都对不上的不进列表。
    private fun orderLyricCandidates(
        song: MusicSong,
        candidates: List<Triple<String, String, String>>, // id、歌名、歌手
    ): List<String> {
        val both = ArrayList<String>()
        val titleOnly = ArrayList<String>()
        for ((id, name, artist) in candidates) {
            if (id.isBlank()) continue
            if (!sameSongName(name, song.title)) continue
            if (sameArtistName(artist, song.artist)) both.add(id) else titleOnly.add(id)
        }
        return both + titleOnly
    }

    // ------------------------------------------------------------ 歌词：QQ

    private fun fetchQqLyric(song: MusicSong): String? {
        // 有 songmid 就直取，省一次搜索
        val direct = song.extra.optString("songmid").ifBlank { song.extra.optString("mid") }
        if (direct.isNotBlank()) {
            val lrc = qqLyricByMid(direct)
            if (!lrc.isNullOrBlank()) return lrc
        }
        val keyword = java.net.URLEncoder.encode(song.title + " " + song.artist, "UTF-8")
        val body = httpGetWithHeaders(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=5&w=$keyword&format=json",
            mapOf("Referer" to "https://y.qq.com/"),
        )
        if (body.isBlank()) return null
        val list = JSONObject(body).optJSONObject("data")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?: return null
        // 2.43：先验歌名再拿词（之前直接取第一条，搜不到时拿到的就是别人的词）。
        val candidates = ArrayList<Triple<String, String, String>>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val mid = item.optString("songmid").orEmpty()
            if (mid.isBlank()) continue
            val name = item.optString("songname").orEmpty()
            val artist = item.optJSONArray("singer")?.optJSONObject(0)?.optString("name").orEmpty()
            candidates.add(Triple(mid, name, artist))
        }
        for (mid in orderLyricCandidates(song, candidates)) {
            val lrc = qqLyricByMid(mid)
            if (!lrc.isNullOrBlank()) return lrc
        }
        return null
    }

    private fun qqLyricByMid(mid: String): String? {
        val raw = httpGetWithHeaders(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid" +
                "&format=json&nobase64=0&g_tk=5381",
            mapOf("Referer" to "https://y.qq.com/portal/player.html"),
        )
        if (raw.isBlank()) return null
        // 这个接口会带 callback(...) 或前后杂字符，从第一个 { 开始截
        val start = raw.indexOf('{')
        if (start < 0) return null
        val json = runCatching { JSONObject(raw.substring(start)) }.getOrNull() ?: return null
        val encoded = json.optString("lyric")
        if (encoded.isBlank()) return null
        val text = runCatching {
            String(android.util.Base64.decode(encoded, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull().orEmpty()
        return text.replace("\r\n", "\n").ifBlank { null }
    }

    // ------------------------------------------------------------ 歌词：酷我（2.37）
    // 夫子 KuwoClient 同款思路，只取最简单的一档：mobi.s 直取（Base64 查询 → data.content
    // 是 Base64 编码的 LRC 文本，解开即带 <起始,时长> 逐字标签，MusicLrc 已能解析）。
    // 不搬 newlyric（XOR + 解压 + GB18030 三层），mobi.s 沙箱实测可用（rid 671614400 取到 9180 字）。
    private fun fetchKuwoLyric(song: MusicSong): String? {
        val rid = song.extra.optString("rid")
            .ifBlank { song.extra.optString("musicrid") }
            .ifBlank { song.extra.optString("DC_TARGETID") }
            .removePrefix("MUSIC_")
        if (rid.isNotBlank() && rid.all { it.isDigit() }) {
            val lrc = kuwoLyricByRid(rid)
            if (!lrc.isNullOrBlank()) return lrc
        }
        val keyword = java.net.URLEncoder.encode(song.title + " " + song.artist, "UTF-8")
        val body = httpGetWithHeaders(
            "https://search.kuwo.cn/r.s?all=$keyword&ft=music&newsearch=1&itemset=web_2013&client=kt&pn=0&rn=5&rformat=json&encoding=utf8",
            mapOf("Referer" to "https://www.kuwo.cn/"),
        )
        if (body.isBlank()) return null
        val list = runCatching { JSONObject(body).optJSONArray("abslist") }.getOrNull() ?: return null
        // 2.43：先验歌名再拿词（之前直接取第一条，搜不到时拿到的就是别人的词）。
        val candidates = ArrayList<Triple<String, String, String>>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optString("MUSICRID").orEmpty().removePrefix("MUSIC_")
            if (id.isBlank() || !id.all { it.isDigit() }) continue
            candidates.add(Triple(id, item.optString("SONGNAME").orEmpty(), item.optString("ARTIST").orEmpty()))
        }
        for (id in orderLyricCandidates(song, candidates)) {
            val lrc = kuwoLyricByRid(id)
            if (!lrc.isNullOrBlank()) return lrc
        }
        return null
    }

    private fun kuwoLyricByRid(rid: String): String? {
        // 2.38：三档——newlyric（XOR，逐字最全）→ mobi.s → openApi（行级兜底）。
        // newlyric 沙箱实测可用（rid 671614400 解出 6073 字）；openApi 是酷我官方接口。
        kuwoLyricFromNewLyric(rid)?.takeIf { it.isNotBlank() }?.let { return it }
        kuwoLyricFromMobi(rid)?.takeIf { it.isNotBlank() }?.let { return it }
        return kuwoLyricFromOpenApi(rid)
    }

    private val kuwoNewLyricKey = "yeelion".toByteArray(Charsets.US_ASCII)

    private fun kuwoLyricFromMobi(rid: String): String? {
        val q = android.util.Base64.encodeToString(
            ("type=lyric&req=2&lrcx=1&rid=$rid&songname=&artist=&corp=kuwo&fromchannel=bodian")
                .toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP,
        )
        val body = httpGetWithHeaders(
            "http://mlyric.kuwo.cn/mobi.s?f=bodian&q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&uid=-1&token=",
            mapOf("Referer" to "https://www.kuwo.cn/"),
        )
        if (body.isBlank()) return null
        val content = runCatching { JSONObject(body).optJSONObject("data")?.optString("content") }
            .getOrNull().orEmpty()
        if (content.isBlank()) return null
        val text = runCatching {
            String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull().orEmpty()
        if (text.isBlank()) return null
        return normalizeKuwoLrcx(text)
    }

    private fun kuwoLyricFromNewLyric(rid: String): String? {
        val query = buildKuwoNewLyricQuery(rid, true)
        val bytes = httpGetBytesWithHeaders(
            "http://newlyric.kuwo.cn/newlyric.lrc?$query",
            mapOf("Referer" to "https://www.kuwo.cn/"),
        ) ?: return null
        val decoded = decodeKuwoNewLyric(bytes, true) ?: return null
        return normalizeKuwoNewLyric(decoded).ifBlank { null }
    }

    private fun buildKuwoNewLyricQuery(rid: String, lrcx: Boolean): String {
        val params = "user=12345,web,web,web&requester=localhost&req=1&rid=MUSIC_$rid" +
            if (lrcx) "&lrcx=1" else ""
        val raw = params.toByteArray(Charsets.UTF_8)
        val xored = ByteArray(raw.size) { i ->
            (raw[i].toInt() xor kuwoNewLyricKey[i % kuwoNewLyricKey.size].toInt()).toByte()
        }
        return android.util.Base64.encodeToString(xored, android.util.Base64.NO_WRAP)
    }

    private fun decodeKuwoNewLyric(bytes: ByteArray, lrcx: Boolean): String? {
        if (bytes.size < 16) return null
        val header = String(bytes, 0, minOf(bytes.size, 10), Charsets.UTF_8)
        if (header != "tp=content") return null
        val offset = kuwoBodyOffset(bytes)
        if (offset < 0 || offset >= bytes.size) return null
        val inflated = runCatching {
            java.util.zip.InflaterInputStream(
                java.io.ByteArrayInputStream(bytes, offset, bytes.size - offset),
            ).use { it.readBytes() }
        }.getOrNull() ?: return null
        if (!lrcx) return String(inflated, Charset.forName("GB18030"))
        val encrypted = runCatching {
            android.util.Base64.decode(String(inflated, Charsets.US_ASCII).trim(), android.util.Base64.DEFAULT)
        }.getOrNull() ?: return null
        val decoded = ByteArray(encrypted.size) { i ->
            (encrypted[i].toInt() xor kuwoNewLyricKey[i % kuwoNewLyricKey.size].toInt()).toByte()
        }
        return String(decoded, Charset.forName("GB18030")).replace("\uFEFF", "")
    }

    private fun kuwoBodyOffset(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 3) {
            if (bytes[i] == '\r'.code.toByte() && bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() && bytes[i + 3] == '\n'.code.toByte()
            ) return i + 4
        }
        return -1
    }

    // newlyric 的 [kuwo:NNN] 是八进制偏移量，词时间要按它换算回毫秒（夫子 KuwoClient 同款算法）。
    private fun normalizeKuwoNewLyric(lrc: String): String {
        if (lrc.isEmpty() || !lrc.contains("<")) return lrc
        var offset = 1
        var offset2 = 1
        val builder = StringBuilder()
        val lrcLine = Regex("""^(\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?])(.*)$""")
        val lrcxWord = Regex("""<(-?\d+),(-?\d+)>([^<]*)""")
        for (raw in lrc.replace("\r", "").split("\n")) {
            val line = raw.trim()
            if (line.startsWith("[kuwo:")) {
                val start = line.indexOf(':') + 1
                val end = line.indexOf(']', start)
                var value = if (end > start) line.substring(start, end) else ""
                val split = value.indexOf("][")
                if (split >= 0) value = value.substring(0, split)
                runCatching {
                    val parsed = value.trim().toInt(8)
                    offset = maxOf(1, parsed / 10)
                    offset2 = maxOf(1, parsed % 10)
                }
                continue
            }
            val m = lrcLine.find(line)
            if (m == null) {
                builder.append(raw).append('\n')
                continue
            }
            val words = parseKuwoNewWords(m.groupValues[5], offset, offset2, lrcxWord)
            if (words.isEmpty()) {
                builder.append(raw).append('\n')
                continue
            }
            builder.append(m.groupValues[1])
            for (w in words) {
                builder.append('<').append(w.startMs).append(',').append(w.durationMs()).append('>').append(w.text)
            }
            builder.append('\n')
        }
        return builder.toString()
    }

    private data class KuwoNewWord(val startMs: Long, var endMs: Long, val text: String) {
        fun durationMs(): Long = maxOf(0, endMs - startMs)
    }

    private fun parseKuwoNewWords(
        text: String?,
        offset: Int,
        offset2: Int,
        wordRegex: Regex,
    ): ArrayList<KuwoNewWord> {
        val words = ArrayList<KuwoNewWord>()
        for (m in wordRegex.findAll(text.orEmpty())) {
            val value = m.groupValues[3]
            if (value.isBlank()) continue
            val a = m.groupValues[1].toLongOrNull() ?: 0
            val b = m.groupValues[2].toLongOrNull() ?: 0
            val start = Math.round(Math.abs((a + b) / (offset * 2.0)))
            val end = start + Math.round(Math.abs((a - b) / (offset2 * 2.0)))
            val prev = words.lastOrNull()
            if (prev != null && start < prev.endMs) prev.endMs = maxOf(prev.startMs, start)
            words.add(KuwoNewWord(start, maxOf(start, end), value))
        }
        return words
    }

    // mobi.s 返回的也是 lrcx 格式，词时长要归一化（夹在 240~3000ms 之间，夫子 normalizeLrcx 同款算法）。
    private fun normalizeKuwoLrcx(lrcx: String): String {
        if (lrcx.isEmpty() || !lrcx.contains("<")) return lrcx
        val lrcLine = Regex("""^(\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?])(.*)$""")
        val lrcxWord = Regex("""<(-?\d+),(-?\d+)>([^<]*)""")
        val rows = lrcx.replace("\r", "").split("\n").map { raw ->
            val m = lrcLine.find(raw.trim())
            if (m == null) {
                KuwoLrcRow(raw, "", -1, emptyList())
            } else {
                val words = lrcxWord.findAll(m.groupValues[5]).mapNotNull { wm ->
                    val v = wm.groupValues[3]
                    if (v.isBlank()) null else KuwoLrcWord(
                        wm.groupValues[1].toLongOrNull() ?: 0,
                        wm.groupValues[2].toLongOrNull() ?: 0,
                        v,
                    )
                }.toList()
                KuwoLrcRow(raw, m.groupValues[1], kuwoParseTime(m), words)
            }
        }
        val builder = StringBuilder()
        for (i in rows.indices) {
            val row = rows[i]
            if (row.words.isEmpty()) {
                builder.append(row.raw).append('\n')
                continue
            }
            val nextTime = rows.subList(i + 1, rows.size).firstOrNull { it.timeMs >= 0 }?.timeMs ?: -1
            val lineDuration = nextTime - row.timeMs
            builder.append(row.timeTag)
            for (j in row.words.indices) {
                val word = row.words[j]
                val start = word.startMs()
                var duration = word.durationMs()
                if (duration <= 0 && j + 1 < row.words.size) {
                    duration = maxOf(0, row.words[j + 1].startMs() - start)
                }
                if (lineDuration > start) {
                    duration = if (duration > 0) minOf(duration, lineDuration - start) else lineDuration - start
                }
                duration = minOf(maxOf(duration, 240), 3000)
                builder.append('<').append(start).append(',').append(duration).append('>').append(word.text)
            }
            builder.append('\n')
        }
        return builder.toString()
    }

    private data class KuwoLrcRow(
        val raw: String,
        val timeTag: String,
        val timeMs: Long,
        val words: List<KuwoLrcWord>,
    )

    private data class KuwoLrcWord(val start: Long, val value: Long, val text: String) {
        fun startMs(): Long = maxOf(0, Math.round((start + value) / 6.0))
        fun durationMs(): Long = maxOf(0, Math.round((start - value) / 6.0))
    }

    private fun kuwoParseTime(m: MatchResult): Long {
        val minute = m.groupValues[2].toLongOrNull() ?: 0
        val second = m.groupValues[3].toLongOrNull() ?: 0
        val fraction = m.groupValues[4]
        val millis = when {
            fraction.isEmpty() -> 0
            fraction.length == 1 -> (fraction.toLongOrNull() ?: 0) * 100
            fraction.length == 2 -> (fraction.toLongOrNull() ?: 0) * 10
            else -> fraction.substring(0, 3).toLongOrNull() ?: 0
        }
        return minute * 60_000 + second * 1000 + millis
    }

    private fun kuwoLyricFromOpenApi(rid: String): String? {
        val url = "https://www.kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=" +
            java.net.URLEncoder.encode(rid, "UTF-8") + "&httpsStatus=1&reqId=" +
            java.util.UUID.randomUUID().toString()
        val body = httpGetWithHeaders(url, mapOf("Referer" to "https://www.kuwo.cn/"))
        if (body.isBlank()) return null
        val array = runCatching {
            JSONObject(body).optJSONObject("data")?.optJSONArray("lrclist")
        }.getOrNull() ?: return null
        val builder = StringBuilder()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val text = item.optString("lineLyric").orEmpty()
            val time = Math.round((item.optString("time").toDoubleOrNull() ?: 0.0) * 1000)
            if (text.isBlank()) continue
            builder.append(lyricFormatTime(time)).append(text).append('\n')
        }
        return builder.toString().ifBlank { null }
    }

    private fun lyricFormatTime(timeMs: Long): String {
        val minute = timeMs / 60000
        val second = timeMs % 60000
        return "[%02d:%02d.%03d]".format(minute, second / 1000, second % 1000)
    }

    private fun httpGetBytesWithHeaders(url: String, headers: Map<String, String>): ByteArray? {
        val client = com.github.tvbox.osc.net.OkGoHelper.getDefaultClient() ?: return null
        val builder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", UA_PC)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            client.newCall(builder.build()).execute().use { it.body?.bytes() }
        }.getOrNull()
    }

    // ------------------------------------------------------------ 歌词：咪咕（2.37）
    // 夫子 MiguClient 同款思路，只取纯文本 LRC 一档：copyrightId → resourceinfo.do 拿 lrcUrl
    // → 直取文本。MRC 逐字词（TEA 解密）不搬，先保证有词可唱。
    // jadeite v3 搜索签名与 resourceinfo 沙箱实测可用（海阔天空 copyrightId 6005751YL8P，取到 909 字）。
    private fun fetchMiguLyric(song: MusicSong): String? {
        val direct = song.extra.optString("copyrightId")
        if (direct.isNotBlank()) {
            val lrc = miguLyricByCopyrightId(direct)
            if (!lrc.isNullOrBlank()) return lrc
        }
        val keyword = song.title + " " + song.artist
        // 2.43：先验歌名再拿词（之前直接取第一个 id，搜不到时拿到的就是别人的词）。
        for (id in orderLyricCandidates(song, miguSearchCopyrightIds(keyword))) {
            val lrc = miguLyricByCopyrightId(id)
            if (!lrc.isNullOrBlank()) return lrc
        }
        return null
    }

    private fun miguLyricByCopyrightId(copyrightId: String): String? {
        val body = httpGetWithHeaders(
            "https://app.c.nf.migu.cn/MIGUM3.0/v1.0/content/resourceinfo.do?copyrightId=" +
                java.net.URLEncoder.encode(copyrightId, "UTF-8") + "&resourceType=2",
            mapOf("Referer" to "https://app.c.nf.migu.cn/", "channel" to "0146921"),
        )
        if (body.isBlank()) return null
        val array = runCatching { JSONObject(body).optJSONArray("resource") }.getOrNull() ?: return null
        val data = array.optJSONObject(0) ?: return null
        // 2.38：先走 mrc 逐字词（TEA 解密），拿不到再退回纯文本 LRC（夫子 MiguClient 同款顺序）。
        // mrc 沙箱实测可用（海阔天空解密出 5183 字逐字词）。
        val mrcUrl = data.optString("mrcUrl").orEmpty()
        if (mrcUrl.isNotBlank()) {
            val mrcText = httpGetWithHeaders(
                mrcUrl,
                mapOf("Referer" to "https://app.c.nf.migu.cn/", "channel" to "0146921"),
            )
            val enhanced = miguMrcToEnhancedLrc(miguDecryptMrc(mrcText))
            if (enhanced.isNotBlank()) return enhanced
        }
        val lrcUrl = data.optString("lrcUrl").orEmpty()
        if (lrcUrl.isBlank()) return null
        val text = httpGetWithHeaders(
            lrcUrl,
            mapOf("Referer" to "https://app.c.nf.migu.cn/", "channel" to "0146921"),
        )
        return text.ifBlank { null }
    }

    // 咪咕 MRC：16 进制串 → XXTEA 解密 → 小端写回 → UTF-16LE 文本（夫子 MiguClient 同款算法）。
    // 注意：Java/Kotlin 的 Long 是有符号 64 位，>> 是算术移位；解密必须全程按有符号 Long 算，
    // 无符号解析出来的位模式要先转有符号再参与移位（沙箱 Python 验证：转错会解出乱码）。
    private val miguMrcDelta = 2654435769L
    private val miguMrcKey = longArrayOf(
        27303562373562475L,
        18014862372307051L,
        22799692160172081L,
        34058940340699235L,
        30962724186095721L,
        27303523720101991L,
        27303523720101998L,
        31244139033526382L,
        28992395054481524L,
    )

    private fun miguDecryptMrc(text: String): String {
        if (text.isEmpty() || text.length < 32) return text
        return runCatching {
            val data = miguMrcToLongArray(text.trim())
            if (data.isEmpty()) return ""
            miguXxteaDecrypt(data)
            val output = java.io.ByteArrayOutputStream(data.size * 8)
            for (value in data) miguWriteLong(output, value)
            String(output.toByteArray(), Charsets.UTF_16LE).replace("\u0000", "").replace("\uFEFF", "")
        }.getOrElse { text }
    }

    private fun miguMrcToLongArray(text: String): LongArray {
        val length = text.length / 16
        val data = LongArray(length)
        for (i in 0 until length) {
            data[i] = java.lang.Long.parseUnsignedLong(text.substring(i * 16, i * 16 + 16), 16)
        }
        return data
    }

    private fun miguXxteaDecrypt(data: LongArray) {
        val length = data.size
        var y = data[0]
        var sum = (6L + 52L / length) * miguMrcDelta
        while (sum != 0L) {
            val e = ((sum ushr 2) and 3).toInt()
            for (p in length - 1 downTo 1) {
                val z = data[p - 1]
                y = data[p] - (((y xor sum) + (z xor miguMrcKey[(p and 3) xor e])) xor
                    (((z shr 5) xor (y shl 2)) + ((y shr 3) xor (z shl 4))))
                data[p] = y
            }
            val z = data[length - 1]
            y = data[0] - (((miguMrcKey[e] xor z) + (y xor sum)) xor
                (((z shr 5) xor (y shl 2)) + ((y shr 3) xor (z shl 4))))
            data[0] = y
            sum -= miguMrcDelta
        }
    }

    private fun miguWriteLong(output: java.io.ByteArrayOutputStream, value: Long) {
        for (i in 0 until 8) output.write(((value shr (i * 8)) and 0xFF).toInt())
    }

    // MRC 转增强 LRC：行 [行起始毫秒,行长]词(词相对起始,词时长)词… → [mm:ss.cc]<词起始,词时长>词…
    // 有逐字就返回逐字版，没有逐字就返回行级版（夫子 MiguClient 同款算法）。
    private fun miguMrcToEnhancedLrc(mrc: String): String {
        if (mrc.isEmpty()) return ""
        val lineLrc = StringBuilder()
        val wordLrc = StringBuilder()
        val lineRegex = Regex("""^\s*\[(\d+),\d+\](.*)$""")
        val wordTagRegex = Regex("""\((\d+),(\d+)\)""")
        val wordAllRegex = Regex("""\(\d+,\d+\)""")
        for (raw in mrc.replace("\r", "").split("\n")) {
            val m = lineRegex.find(raw.trim()) ?: continue
            val lineStart = m.groupValues[1].toLongOrNull() ?: continue
            val words = m.groupValues[2]
            val text = wordAllRegex.replace(words, "").trim()
            if (text.isNotEmpty()) lineLrc.append(lyricFormatTime(lineStart)).append(text).append('\n')
            val enhanced = miguParseMrcWords(words, lineStart, wordTagRegex, true)
                .ifEmpty { miguParseMrcWords(words, lineStart, wordTagRegex, false) }
            if (enhanced.isNotEmpty()) {
                wordLrc.append(lyricFormatTime(lineStart)).append(enhanced).append('\n')
            }
        }
        return if (wordLrc.isNotEmpty()) wordLrc.toString() else lineLrc.toString()
    }

    private fun miguParseMrcWords(
        words: String?,
        lineStart: Long,
        tagRegex: Regex,
        tagAfterWord: Boolean,
    ): String {
        val builder = StringBuilder()
        val text = words.orEmpty()
        var cursor = 0
        for (m in tagRegex.findAll(text)) {
            val wordText = if (tagAfterWord) {
                text.substring(cursor, m.range.first)
            } else {
                miguNextMrcText(text, m.range.last + 1, tagRegex)
            }
            cursor = m.range.last + 1
            val clean = wordText.replace(Regex("<[^>]+>"), "").trim()
            if (clean.isEmpty()) continue
            val start = maxOf(0, (m.groupValues[1].toLongOrNull() ?: 0) - lineStart)
            val duration = maxOf(0, m.groupValues[2].toLongOrNull() ?: 0)
            builder.append('<').append(start).append(',').append(duration).append('>').append(clean)
        }
        return builder.toString()
    }

    private fun miguNextMrcText(words: String, start: Int, tagRegex: Regex): String {
        val next = tagRegex.findAll(words).firstOrNull { it.range.first >= start } ?: return words.substring(start)
        return words.substring(start, next.range.first)
    }

    private fun miguSearchCopyrightIds(keyword: String): List<Triple<String, String, String>> {
        val time = System.currentTimeMillis().toString()
        val sign = MD5.string2MD5(
            keyword + "6cdc72a439cef99a3418d2a78aa28c73" +
                "yyapp2d16148780a1dcc7408e06336b98cfd50" +
                "963B7AA0D21511ED807EE5846EC87D20" + time,
        ).orEmpty()
        val searchSwitch = java.net.URLEncoder.encode(
            "{\"song\":1,\"album\":0,\"singer\":0,\"tagSong\":1,\"mvSong\":0,\"bestShow\":1,\"songlist\":0,\"lyricSong\":0}",
            "UTF-8",
        )
        val body = httpGetWithHeaders(
            "https://jadeite.migu.cn/music_search/v3/search/searchAll?isCorrect=0&isCopyright=1" +
                "&searchSwitch=$searchSwitch&pageSize=8&text=" +
                java.net.URLEncoder.encode(keyword, "UTF-8") + "&pageNo=1&sort=0&sid=USS",
            mapOf(
                "uiVersion" to "A_music_3.6.1",
                "deviceId" to "963B7AA0D21511ED807EE5846EC87D20",
                "timestamp" to time,
                "sign" to sign,
                "channel" to "0146921",
            ),
        )
        if (body.isBlank()) return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        if (root.optString("code") != "000000") return emptyList()
        val resultList = root.optJSONObject("songResultData")?.optJSONArray("resultList")
            ?: return emptyList()
        val out = ArrayList<Triple<String, String, String>>()
        collectMiguCopyrightIds(resultList, out)
        return out
    }

    private fun collectMiguCopyrightIds(array: org.json.JSONArray, out: MutableList<Triple<String, String, String>>) {
        for (i in 0 until array.length()) {
            val item = array.opt(i) ?: continue
            if (item is org.json.JSONArray) {
                collectMiguCopyrightIds(item, out)
            } else if (item is JSONObject) {
                val id = item.optString("copyrightId").orEmpty()
                if (id.isBlank() || out.any { it.first == id }) continue
                val name = item.optString("songName").ifBlank { item.optString("name") }
                    .ifBlank { item.optString("title") }.orEmpty()
                val artist = item.optString("singerName").ifBlank { item.optString("singer") }
                    .ifBlank { item.optString("artist") }.orEmpty()
                out.add(Triple(id, name, artist))
            }
        }
    }

    // ------------------------------------------------------------ 歌词：网易云

    private fun fetchNeteaseLyric(song: MusicSong): String? {
        val direct = song.extra.optString("id").ifBlank { song.extra.optString("songId") }
        if (direct.isNotBlank() && direct.all { it.isDigit() && it.code < 128 }) {
            val lrc = neteaseLyricById(direct)
            if (!lrc.isNullOrBlank()) return lrc
        }
        // 关键词搜词：先走 EAPI match（老版 api/search/get 已坏，返回加密串），
        // 拿不到再走老接口兜底。
        for (id in neteaseMatchIds(song)) {
            val lrc = neteaseLyricById(id.toString())
            if (!lrc.isNullOrBlank()) return lrc
        }
        val keyword = java.net.URLEncoder.encode(song.title + " " + song.artist, "UTF-8")
        val body = httpGetWithHeaders(
            "https://music.163.com/api/search/get?s=$keyword&type=1&limit=5&offset=0",
            mapOf("Referer" to "https://music.163.com/"),
        )
        if (body.isBlank()) return null
        val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs") ?: return null
        // 2.43：先验歌名再拿词（之前直接取第一条，搜不到时拿到的就是别人的词）。
        val candidates = ArrayList<Triple<String, String, String>>()
        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            val id = item.optLong("id")
            if (id <= 0L) continue
            val name = item.optString("name").orEmpty()
            val artist = item.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
            candidates.add(Triple(id.toString(), name, artist))
        }
        for (id in orderLyricCandidates(song, candidates)) {
            val lrc = neteaseLyricById(id)
            if (!lrc.isNullOrBlank()) return lrc
        }
        return null
    }

    private fun neteaseLyricById(id: String): String? {
        val body = httpGetWithHeaders(
            "https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1",
            mapOf("Referer" to "https://music.163.com/"),
        )
        if (body.isBlank()) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val text = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
        return text.replace("\r\n", "\n").ifBlank { null }
    }

    // ------------------------------------------------------------ 歌词：网易云 EAPI
    // 老版 api/search/get 已坏（返回加密串、解析不到 songs），关键词搜词改走 EAPI
    // /api/search/match/new（夫子 NeteaseClient 同款，沙箱实测 code 200 能匹配到 id），
    // 拿到 id 后仍走已验证可用的 neteaseLyricById 直取。
    // QQ 歌词不走这条：老版 client_search_cp + 直取已实测端到端可用（retcode 0）。

    /** EAPI match：按歌名+歌手+时长匹配网易云歌曲 id 列表。 */
    private fun neteaseMatchIds(song: MusicSong): List<Long> {
        val persistId = MD5.string2MD5(song.title + "|" + song.artist).orEmpty()
        val item = JSONObject()
            .put("title", song.title)
            .put("album", song.album)
            .put("artist", song.artist)
            .put("duration", song.durationSec)
            .put("persistId", persistId)
        val body = JSONObject().put("songs", org.json.JSONArray().put(item).toString())
        val raw = postNeteaseEapi("/api/search/match/new", body) ?: return emptyList()
        val array = runCatching { JSONObject(raw) }.getOrNull()
            ?.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val ids = ArrayList<Long>()
        for (i in 0 until array.length()) {
            val id = array.optJSONObject(i)?.optLong("id") ?: 0L
            if (id > 0L) ids.add(id)
        }
        return ids
    }

    private fun postNeteaseEapi(path: String, body: JSONObject): String? {
        val text = body.toString()
        val digest = md5Hex("nobody" + path + "use" + text + "md5forencrypt") ?: return null
        val data = path + "-36cd479b6b5-" + text + "-36cd479b6b5-" + digest
        val params = aesEcbHex(data) ?: return null
        val client = com.github.tvbox.osc.net.OkGoHelper.getDefaultClient() ?: return null
        val form = okhttp3.FormBody.Builder().add("params", params).build()
        val url = "https://interface3.music.163.com/eapi" + path.removePrefix("/api")
        val request = okhttp3.Request.Builder()
            .url(url)
            .post(form)
            .header("User-Agent", UA_PC)
            .header("Referer", "https://music.163.com/")
            .header("Origin", "https://music.163.com")
            .build()
        return runCatching {
            client.newCall(request).execute().use { it.body?.string().orEmpty() }
        }.getOrNull()?.ifBlank { null }
    }

    private fun md5Hex(text: String): String? = runCatching {
        val digest = java.security.MessageDigest.getInstance("MD5")
            .digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append("%02x".format(b.toInt() and 0xff))
        sb.toString()
    }.getOrNull()

    private fun aesEcbHex(text: String): String? = runCatching {
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec("e82ckenh8dichen8".toByteArray(Charsets.UTF_8), "AES"),
        )
        val bytes = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append("%02x".format(b.toInt() and 0xff))
        sb.toString().uppercase(java.util.Locale.ROOT)
    }.getOrNull()

    // ------------------------------------------------------------ 歌词：HTTP

    private fun httpGet(url: String): String = httpGetWithHeaders(url, emptyMap())

    private fun httpGetWithHeaders(url: String, headers: Map<String, String>): String {
        val client = com.github.tvbox.osc.net.OkGoHelper.getDefaultClient() ?: return ""
        val builder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", UA_PC)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            client.newCall(builder.build()).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
    }

    // ============================================================ 搜索历史

    private const val HISTORY_KEY = "music_search_history"
    private const val HISTORY_MAX = 10

    private fun loadHistory(): List<String> =
        com.github.tvbox.osc.util.KV.get(
            HISTORY_KEY,
            ArrayList<String>(),
        )

    private fun rememberHistory(keyword: String) {
        val current = loadHistory().toMutableList()
        current.remove(keyword)
        current.add(0, keyword)
        while (current.size > HISTORY_MAX) current.removeAt(current.size - 1)
        com.github.tvbox.osc.util.KV.put(HISTORY_KEY, ArrayList(current))
        historyFlow.value = current
    }

    fun clearHistory() {
        com.github.tvbox.osc.util.KV.put(HISTORY_KEY, ArrayList<String>())
        historyFlow.value = emptyList()
    }

    // ============================================================ 工具

    /** 给歌曲一个稳定的 key，用于「我喜欢」和队列去重 */
    fun songKey(song: MusicSong): String =
        MD5.string2MD5(song.platform + "|" + song.id + "|" + song.sourceId).orEmpty()

    private const val UA_PC =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    private const val UA_ANDROID =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}

/** 音质排序：先用源支持的、再按用户偏好 */
object MusicQuality {
    private val ORDER = listOf("flac24bit", "flac", "320k", "128k")

    fun preferOrder(supported: List<String>, platform: String): List<String> {
        val base = if (supported.isEmpty()) ORDER else
            ORDER.filter { supported.contains(it) }.ifEmpty { ORDER }
        return base
    }

    /**
     * 默认取链档位（2.37）：封顶 320k。只取 ORDER 里 ≤320k 的档位（320k → 128k）；
     * 一首歌没有任何 ≤320k 的档位时，退到最低可用档，保证还能播。
     * 注意：不要改 preferOrder——播放页音质选择器用它生成可选档位列表，
     * 改了它 SQ 就从选择器消失、用户再也点不了 SQ。
     */
    fun defaultOrder(supported: List<String>, platform: String): List<String> {
        val capped = listOf("320k", "128k")
        val base = if (supported.isEmpty()) capped else capped.filter { supported.contains(it) }
        if (base.isNotEmpty()) return base
        return listOfNotNull(preferOrder(supported, platform).lastOrNull())
    }

    fun label(quality: String): String = when (quality) {
        "flac24bit" -> "24bit"
        "flac" -> "SQ"
        "320k" -> "HQ"
        "128k" -> "标准"
        else -> quality
    }
}