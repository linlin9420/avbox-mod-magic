package com.github.tvbox.osc.ui.page

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fongmi.android.tv.music.MusicPlayHistoryStore
import com.github.tvbox.osc.R
import com.github.tvbox.osc.music.LxDiscover
import com.github.tvbox.osc.music.MusicPlatformNames
import com.github.tvbox.osc.music.MusicRepository
import com.github.tvbox.osc.music.MusicSession
import com.github.tvbox.osc.music.MusicSong
import com.github.tvbox.osc.music.MusicSourceKind
import com.github.tvbox.osc.music.MusicStore
import com.github.tvbox.osc.music.WencoreMusicBridge
import com.github.tvbox.osc.ui.components.SearchField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 音乐首页（对齐洛雪 / MusicFree 版式）。
 *
 * 一屏到底，从上到下：
 *   顶栏（源名 + 音源数 + 退出）
 *   搜索框（真输入框，回车即搜）
 *   源 chip（音源 + 每个启用的源，点哪个搜哪个；2.33：“全部”改成“音源”，默认就是全部音源）
 *   平台 chip（平台 + 当前源对应的平台，点哪个只搜哪个，也管发现区；2.33：“全部”改成“平台”；
 *   有体检数据就只显示体检说能用的平台（✔️ 的才显示），平台名统一短名（酷我/酷狗/网易云/QQ/咪咕），不带 ✓；没有体检数据就默认全部平台）
 *   内容区：三入口（我喜欢 / 队列 / 歌手）/ 最近播放 / 推荐歌单 /
 *     排行榜 / 热门歌单 / 搜索历史 / 我的歌单 / 结果列表
 *   底部迷你播放条（队列里有歌才出现，点它进播放详情）
 *
 * 发现区（2.21，夫子版式）：推荐歌单 → 排行榜 → 热门歌单，全部走 Java 层
 * LxBrowseSearch（WencoreMusicBridge，按平台取），每段只显示当前这一个平台的
 * 真实数据；不支持的段整个不显示，绝不拿别的平台的数据来充数。
 */
@Composable
fun MusicHomePage(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sources by MusicStore.sources.collectAsState()
    val activeId by MusicStore.activeSourceId.collectAsState()
    val active = remember(activeId, sources) { sources.firstOrNull { it.id == activeId } }
    val searchable = remember(sources) { sources.filter { it.enabled && !it.codeMissing } }

    val searching by MusicRepository.searching.collectAsState()
    val searchError by MusicRepository.lastError.collectAsState()
    val historyList by MusicRepository.history.collectAsState()
    val queue by MusicSession.queue.collectAsState()
    val currentIndex by MusicSession.currentIndex.collectAsState()
    val current by MusicSession.current.collectAsState()
    val likedSet by MusicSession.liked.collectAsState()

    var query by remember { mutableStateOf("") }
    var scopeSourceId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<MusicSong>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(Panel.HOME) }
    // 顶部「源管理」入口：打开后铺满，返回即关闭
    var manageOpen by remember { mutableStateOf(false) }
    // wencore 接线面板（歌手 / 榜单·歌单 / MF 推荐）：打开后铺满，返回即关闭
    var wencorePanel by remember { mutableStateOf<WencorePanelKind?>(null) }

    // 平台切换：null = 全部；选中后搜索只搜该平台，发现区也跟着切
    var platformFilter by remember { mutableStateOf<String?>(null) }
    // 发现区平台 chip（2.95 用户口径）：列表代码写全五个，chip 只显示运行时
    // 能拉回非空数据的平台（榜单或推荐任一通即显示），不写死通/不通表；
    // 固定顺序：酷我/酷狗/QQ/网易云/咪咕
    var platforms by remember { mutableStateOf<List<String>>(emptyList()) }
    // 平台体检结果（2.33）：平台 -> 是否可用，来自音源管理页体检写的 KV
    // （music_health_<sourceId> = "tx:1,wy:0,kw:0,kg:1,mg:0"）；空 = 没体检过
    fun healthFor(sourceId: String): Map<String, Boolean>? {
        val raw = com.github.tvbox.osc.util.KV.get("music_health_$sourceId", "")
        if (raw.isBlank()) return null
        val map = raw.split(",").mapNotNull {
            val kv = it.split(":")
            if (kv.size == 2) kv[0] to (kv[1] == "1") else null
        }.toMap()
        return map.ifEmpty { null }
    }
    // 平台统一短名（2.35）：kw 酷我、kg 酷狗、wy 网易云、tx QQ、mg 咪咕；chip 上不带 ✓
    fun platformDisplayName(code: String): String = when (code) {
        "kw" -> "酷我"
        "kg" -> "酷狗"
        "wy" -> "网易云"
        "tx" -> "QQ"
        "mg" -> "咪咕"
        else -> LxDiscover.platformName(code)
    }
    // 平台显示名：源自己报的 name 优先（小秋/小芸这类品牌名），再查正名表，最后写死表
    var platformLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 发现区：推荐歌单 + 热门歌单 + 排行榜（2.21：全部走 Java 层 LxBrowseSearch，
    // 经 WencoreMusicBridge 按平台取；不用 Kotlin LxDiscover.kt 那套——它咪咕没接、
    // 只拉第一页）。LxDiscover 只留 ALL_PLATFORMS / platformName 两个常量。
    // MF 源走 Java 层 MfBrowseSearch（2.22，见下面 MF 分支）。
    var boards by remember { mutableStateOf<List<WencoreMusicBridge.BridgeBoardCard>>(emptyList()) }
    var recommend by remember { mutableStateOf<List<WencoreMusicBridge.BridgePlaylistCard>>(emptyList()) }
    var hotPlaylists by remember { mutableStateOf<List<WencoreMusicBridge.BridgePlaylistCard>>(emptyList()) }
    // 2.64 分类歌单：当前平台的分类表（分组），拉不到为空、整段不显示
    var categoryGroups by remember {
        mutableStateOf<List<WencoreMusicBridge.BridgeCategoryGroup>>(emptyList())
    }
    // MF 详情回传用（2.22，照夫子 loadMfSections 的 mfSheetRawById / mfTopById）：
    // 歌单卡 id → 原始 JSON，榜单卡 id → 榜单对象（含 rawJson）
    var mfSheetRawById by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var mfTopById by remember { mutableStateOf<Map<String, WencoreMusicBridge.BridgeTopList>>(emptyMap()) }
    var discoverLoading by remember { mutableStateOf(false) }
    // 五平台探测结果：平台 ->（榜单，推荐，热门），切平台时直接取，不再重拉
    var discoverData by remember {
        mutableStateOf<Map<String, DiscoverPlatformData>>(emptyMap())
    }
    // 发现区全量页 / 详情页（歌单广场 / 全部榜单 / 歌单详情 / 榜单歌曲）
    var discoverList by remember { mutableStateOf<DiscoverListTarget?>(null) }
    var discoverDetail by remember { mutableStateOf<DiscoverDetailTarget?>(null) }
    // 最近播放：本机播放历史有变化时 +1，触发重读
    var recentVersion by remember { mutableStateOf(0) }
    val recentList = remember(recentVersion) {
        MusicPlayHistoryStore.getByType("music")
    }
    // 结果页标题：搜索时是「搜索结果」
    var resultTitle by remember { mutableStateOf("搜索结果") }

    // 发现区用哪个源：框了源就用那个，没框就用当前活动源
    val discoverSource = remember(scopeSourceId, active, searchable) {
        searchable.firstOrNull { it.id == scopeSourceId } ?: active
    }
    // 发现区用哪个平台：选了平台就用它，没选就用第一个支持的平台
    val discoverPlatform = platformFilter ?: platforms.firstOrNull().orEmpty()
    // 防串台序号（夫子 loadSourceSections/sourceSeq 同款）：探测开始时 +1，取完回主线程
    // 时校验——期间源又切了（更新的探测已开始），旧结果直接丢弃，不盖新平台的内容
    var probeSeq by remember { mutableIntStateOf(0) }
    // 每个源记住自己的平台（夫子 DarkMusicState.getPlatform/putPlatform 同款）：
    // KV 键 music_platform_<sourceId>，存平台码，空串 = 全部
    fun savedPlatformFor(sourceId: String): String? {
        val saved = com.github.tvbox.osc.util.KV.get("music_platform_$sourceId", "")
        return saved.ifBlank { null }
    }
    fun savePlatformFor(sourceId: String, platform: String?) {
        com.github.tvbox.osc.util.KV.put("music_platform_$sourceId", platform.orEmpty())
    }

    // 平台列表 + 发现区可用性探测（2.95 用户口径）：源一切换就重取。五个平台并行
    // 拉榜单 + 推荐 + 热门，chip 只留至少一处有数据 的平台；各段按自己的数据显隐，
    // 不写死通/不通表。数据走 Java 层（WencoreMusicBridge，不依赖脚本加载）；
    // 平台显示名仍用源自己报的 name（小秋/小芸这类品牌名），取不到就用正名表。
    // 铁律：选哪个平台，发现区就只显示那个平台的真实数据——不支持的段整个不显示，
    // 绝不拿别的平台的数据来充数，也绝不拿「全部」混着显示。
    // 平台列表从当前源条目里来（夫子 LxTracks.platformsOf 同款口径）：源脚本 inited
    // 声明过的平台（runtime.platformNames 的 key）与五家取交集、按固定序排；
    // 脚本还没加载过（没声明）就五家全探，靠真实数据再筛一遍。
    LaunchedEffect(discoverSource) {
        val source = discoverSource
        // 防串台：序号 +1 并记下；取数期间源又切了，旧结果直接丢弃
        probeSeq++
        val mySeq = probeSeq
        // 源切了，先把旧源的数据清掉，别让旧平台的内容在新探测回来前闪一下
        discoverData = emptyMap()
        boards = emptyList()
        recommend = emptyList()
        hotPlaylists = emptyList()
        categoryGroups = emptyList()
        platforms = emptyList()
        if (source == null) {
            platformLabels = emptyMap()
            discoverLoading = false
            return@LaunchedEffect
        }
        // ---- MF 源（2.22，照夫子 DarkMusicActivity.loadMfSections）----
        // MF 插件单平台，不走洛雪五家 HTTP 榜单：推荐歌单 = 推荐 tag → 首 tag 第 1 页，
        // 排行榜 = getTopLists 全量；缺函数/抛错/空 → 整段省略（不拿洛雪数据充数）。
        // 原 JSON 留在 mfSheetRawById / mfTopById 里，点卡进详情时原样回传插件。
        // MF 没有“热门歌单”段，hotPlaylists 保持空。平台条已按 kind 门控隐藏。
        if (source.kind == MusicSourceKind.MUSIC_FREE) {
            discoverLoading = true
            val mfLoaded = withContext(Dispatchers.IO) {
                val sheets = runCatching {
                    val tags = WencoreMusicBridge.mfRecommendTags(source).all()
                    if (tags.isEmpty()) null
                    else WencoreMusicBridge.mfSheetsByTag(source, tags.first().rawJson, 1)
                }.getOrNull()
                val tops = runCatching { WencoreMusicBridge.mfTopLists(source) }
                    .getOrNull().orEmpty()
                sheets to tops
            }
            // 防串台校验：取数期间源又切了，旧结果直接丢弃
            if (mySeq != probeSeq) return@LaunchedEffect
            val sheets = mfLoaded.first
            val tops = mfLoaded.second
            recommend = sheets?.cards?.cards.orEmpty()
            mfSheetRawById = sheets?.rawById.orEmpty()
            boards = tops.map {
                WencoreMusicBridge.BridgeBoardCard(
                    // MusicSource.platform 字段已删（808fa2cb，平台只活在运行时内存）；
                    // MF 榜单卡的 platform 只作列表 key 的一部分，MF 详情走 mfRawJson
                    // 不用 platform，填空串即可
                    platform = "",
                    id = it.id,
                    name = it.title,
                    img = it.cover,
                )
            }
            mfTopById = tops.associateBy { it.id }
            hotPlaylists = emptyList()
            categoryGroups = emptyList()
            platforms = emptyList()
            platformFilter = null
            discoverLoading = false
            return@LaunchedEffect
        }
        val targets = if (scopeSourceId != null) {
            searchable.filter { it.id == scopeSourceId }
        } else {
            searchable
        }
        discoverLoading = true
        // 2.33：先读该源的体检平台 verdict（KV，体检时写的）；有就按它显示平台、没就走老逻辑
        val health = healthFor(source.id)
        val loaded = withContext(Dispatchers.IO) {
            coroutineScope {
                // 平台显示名：源自己报的 name 优先（与数据探测并行，别让脚本加载拖住发现区）；
                // 顺手记下当前源脚本声明过的平台（运行时内存 LxRuntime.sourcePlatforms，
                // 即 qualityMap.keys——AVBox 里平台只活在这里，不读 MusicSource.platform 字段）
                val namesDeferred = async {
                    val names = LinkedHashMap<String, String>()
                    var discoverDeclared = emptyList<String>()
                    for (s in targets) {
                        val runtime = runCatching {
                            com.github.tvbox.osc.music.LxRuntime.obtain(s)
                        }.getOrNull()
                        if (runtime != null && runtime.isReady) {
                            for ((code, name) in runtime.platformNames) {
                                if (!names.containsKey(code)) names[code] = name
                            }
                            if (s.id == source.id) {
                                discoverDeclared = runtime.sourcePlatforms.toList()
                            }
                        }
                    }
                    names to discoverDeclared
                }
                // 发现区数据：Java 层按平台取（榜单 + 推荐 + 热门），各平台策略不同：
                // 酷我/酷狗/ QQ 推荐+热门全有；网易只有热门（无独立推荐）；咪咕只有推荐（无热门）
                val probedDeferred = async {
                    LxDiscover.ALL_PLATFORMS.map { p ->
                        async {
                            // 主力走 Java 层；Java 层返回空时，用 Kotlin LxDiscover 补充
                            //（榜单/推荐是纯平台接口，脚本未加载也能出，不再被运行时 gate 挡住）。
                            var b = runCatching {
                                WencoreMusicBridge.browseBoards(p)
                            }.getOrNull().orEmpty()
                            if (b.isEmpty()) {
                                b = runCatching { LxDiscover.charts(source, p) }.getOrNull().orEmpty()
                                    .map {
                                        WencoreMusicBridge.BridgeBoardCard(
                                            platform = it.platform,
                                            id = it.id,
                                            name = it.name,
                                            img = it.cover,
                                        )
                                    }
                            }
                            var r = if (WencoreMusicBridge.browseSupports(p, WencoreMusicBridge.KIND_RECOMMEND)) {
                                runCatching {
                                    WencoreMusicBridge.browsePlaylists(p, WencoreMusicBridge.KIND_RECOMMEND, 1)
                                }.getOrNull()?.cards.orEmpty()
                            } else {
                                emptyList()
                            }
                            if (r.isEmpty() && WencoreMusicBridge.browseSupports(p, WencoreMusicBridge.KIND_RECOMMEND)) {
                                r = runCatching { LxDiscover.recommend(source, p) }.getOrNull().orEmpty()
                                    .map {
                                        WencoreMusicBridge.BridgePlaylistCard(
                                            platform = it.platform,
                                            id = it.id,
                                            name = it.name,
                                            img = it.cover,
                                            author = it.sub,
                                            playCount = "",
                                            desc = "",
                                            total = 0,
                                        )
                                    }
                            }
                            val h = if (WencoreMusicBridge.browseSupports(p, WencoreMusicBridge.KIND_HOT)) {
                                runCatching {
                                    WencoreMusicBridge.browsePlaylists(p, WencoreMusicBridge.KIND_HOT, 1)
                                }.getOrNull()?.cards.orEmpty()
                            } else {
                                emptyList()
                            }
                            // 2.64 分类歌单：五家都探，拉不到分类的平台不显示该段
                            val cats = runCatching {
                                WencoreMusicBridge.browseCategories(p)
                            }.getOrNull().orEmpty()
                            p to DiscoverPlatformData(boards = b, recommend = r, hot = h, categories = cats)
                        }
                    }.awaitAll().toMap()
                }
                val (names, discoverDeclared) = namesDeferred.await()
                val probedAll = probedDeferred.await()
                // 平台列表从当前源条目里来（夫子 LxTracks.platformsOf 同款口径）：
                // 读运行时内存里的平台集（LxRuntime.sourcePlatforms）；没声明过就五家全留；
                // 2.33：体检列出的平台也一起探（站方说有的平台，发现区也要能取到数据）
                val declared = discoverDeclared.filter { it in LxDiscover.ALL_PLATFORMS }.toSet()
                val keep = declared + (health?.keys?.filter { it in LxDiscover.ALL_PLATFORMS } ?: emptyList())
                val probed = if (keep.isNotEmpty()) {
                    probedAll.filterKeys { it in keep }
                } else {
                    probedAll
                }
                names to probed
            }
        }
        // 防串台校验：取数期间源又切了（更新的探测已开始），旧结果直接丢弃
        if (mySeq != probeSeq) return@LaunchedEffect
        platformLabels = loaded.first
        val probed = loaded.second
        discoverData = probed
        // chip 显示的平台（2.34）：有体检数据就只显示体检说能用的平台（✔️ 的才显示，✗ 的不显示）；
        // 没有体检数据就按脚本声明的；脚本也没声明就默认全部平台
        val displayPlatforms = when {
            health != null -> LxDiscover.ALL_PLATFORMS.filter { health[it] == true }
            probed.isNotEmpty() -> LxDiscover.ALL_PLATFORMS.filter { it in probed }
            else -> LxDiscover.ALL_PLATFORMS
        }
        platforms = displayPlatforms
        // 切源时恢复该源存过的平台（在显示列表里才恢复）；当前选中的平台若不在列表里，落回全部
        val saved = savedPlatformFor(source.id)
        platformFilter = when {
            saved != null && saved in displayPlatforms -> saved
            platformFilter != null && platformFilter in displayPlatforms -> platformFilter
            else -> null
        }
        discoverLoading = false
    }

    // 发现区：切平台时直接取探测结果，不再重拉。
    // 只取当前这一个平台的数据（没选平台时取第一个有数据的平台，也是单一平台，
    // 不混）；选了具体平台但该平台没数据时，三段全空、发现区不显示，绝不拿别的平台顶上。
    LaunchedEffect(discoverData, discoverPlatform, panel) {
        if (panel != Panel.HOME) return@LaunchedEffect
        val data = discoverData[discoverPlatform]
        boards = data?.boards.orEmpty()
        recommend = data?.recommend.orEmpty()
        hotPlaylists = data?.hot.orEmpty()
        categoryGroups = data?.categories.orEmpty()
    }

    // 分页：洛雪每页 30 首，滚到底自动续
    var page by remember { mutableStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun doSearch(keyword: String) {
        val q = keyword.trim()
        if (q.isEmpty()) {
            toast("输入歌名或歌手")
            return
        }
        query = q
        panel = Panel.RESULT
        page = 1
        hasMore = false
        resultTitle = "搜索结果"
        scope.launch {
            val list = MusicRepository.search(q, scopeSourceId, 1, platformFilter)
            results = list
            // 满一页才认为还有下一页
            hasMore = list.size >= 30
            searched = true
        }
    }

    /** 续页：把第 page+1 页追加到结果后面 */
    fun loadMore() {
        if (loadingMore || !hasMore || searching) return
        val q = query.trim()
        if (q.isEmpty()) return
        loadingMore = true
        val next = page + 1
        scope.launch {
            val list = MusicRepository.search(q, scopeSourceId, next, platformFilter)
            if (list.isEmpty()) {
                hasMore = false
            } else {
                // 去掉和已有结果重复的
                val existing = results.map { it.dedupeKey }.toHashSet()
                val fresh = list.filter { existing.add(it.dedupeKey) }
                results = results + fresh
                page = next
                hasMore = fresh.isNotEmpty()
            }
            loadingMore = false
        }
    }

    /** 点榜单/歌单：已改走详情页（MusicDiscoverDetailPage），不再进结果页。 */

    // 滚到底 3 项以内自动续页
    androidx.compose.runtime.LaunchedEffect(listState, hasMore, panel) {
        if (panel != Panel.RESULT || !hasMore) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last to info.totalItemsCount
        }.collect { (last, total) ->
            if (total > 0 && last >= total - 3) loadMore()
        }
    }

    /** 点一首：整批进队列并起播 */
    fun playSongs(songs: List<MusicSong>, index: Int) {
        if (songs.isEmpty()) return
        // 最近播放：记一笔（本机历史，上限 50，最新在前；点播用的平台 id 在
        // 历史里只存了 songId，复播时由 songFromHistory 按平台补回 extra）
        val played = songs.getOrNull(index)
        if (played != null) {
            runCatching {
                val entry = MusicPlayHistoryStore.Entry().apply {
                    type = "music"
                    songId = played.id
                    title = played.title
                    artist = played.artist
                    album = played.album
                    artwork = played.artwork
                    durationMs = played.durationSec * 1000L
                    sourceId = played.sourceId
                    sourceName = played.sourceName
                    platform = played.platform
                }
                MusicPlayHistoryStore.record(entry)
            }
            recentVersion++
        }
        // 2.39：直接起播。队列与起播都走 MusicSession 单例，不再合成 VodInfo
        // 进视频播放队列。这里不能靠 `context as? DetailActivity` 拿宿主：
        // 本页挂在 MainActivity 下，那个 cast 恒为 null。
        runCatching {
            MusicSession.playDirect(context, songs, index)
        }.onFailure { com.github.tvbox.osc.util.LOG.e("music-play-failed " + it.message) }
        toast("正在播放：" + songs[index].title)
    }

    // 源管理页：铺满整屏，导入后留在页内，返回即关闭
    if (manageOpen) {
        MusicSourceManagePage(
            onDismiss = { manageOpen = false },
        )
        return
    }

    // wencore 面板（歌手 / 榜单·歌单 / MF 推荐）：铺满整屏，返回即关闭
    val wencoreKind = wencorePanel
    if (wencoreKind != null) {
        WencoreMusicPanel(
            kind = wencoreKind,
            initialPlatform = platformFilter ?: "kw",
            contentPadding = contentPadding,
            onPlaySongs = ::playSongs,
            onBack = { wencorePanel = null },
        )
        return
    }

    // 发现区详情页（歌单详情 / 榜单歌曲）：铺满整屏，返回即关闭；
    // 从广场页点进来时，返回先回广场（discoverList 还在），再返回才回首页
    val detailTarget = discoverDetail
    if (detailTarget != null) {
        MusicDiscoverDetailPage(
            platform = detailTarget.platform,
            id = detailTarget.id,
            name = detailTarget.name,
            img = detailTarget.img,
            isBoard = detailTarget.isBoard,
            seatSourceId = discoverSource?.id,
            mfRawJson = detailTarget.mfRawJson,
            contentPadding = contentPadding,
            onPlaySongs = ::playSongs,
            onBack = { discoverDetail = null },
        )
        return
    }

    // 发现区全量页（歌单广场 / 全部榜单 / 热门歌单）：铺满整屏，返回即关闭
    val listTarget = discoverList
    if (listTarget != null) {
        MusicDiscoverListPage(
            platform = listTarget.platform,
            kind = listTarget.kind,
            title = listTarget.title,
            categoryId = listTarget.categoryId,
            contentPadding = contentPadding,
            onOpenDetail = { p, id, n, img, isBoard ->
                discoverDetail = DiscoverDetailTarget(
                    platform = p,
                    id = id,
                    name = n,
                    img = img,
                    isBoard = isBoard,
                )
            },
            onBack = { discoverList = null },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 2.68（主人定）：音乐页背景跟主题走，不吃首页氛围深色
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
    ) {
        MusicTopBar(
            sourceName = active?.name.orEmpty(),
            sourceCount = searchable.size,
            // MF 源只显示源名（2.22，照夫子 renderPlatformBar：kind != LX 就 GONE，
            // MF 插件单平台，平台切换无意义）
            platformLabel = if (discoverSource?.kind == MusicSourceKind.MUSIC_FREE || discoverPlatform.isBlank()) {
                ""
            } else {
                platformDisplayName(discoverPlatform)
            },
            onManage = { manageOpen = true },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    SearchField(
                        query = query,
                        onQueryChange = { query = it },
                        onSearch = { doSearch(query) },
                        hint = "搜歌、歌手、专辑",
                    )
                }
            }

            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        SourceChip(
                            label = "音源",
                            selected = scopeSourceId == null,
                            onClick = { scopeSourceId = null },
                        )
                    }
                    items(items = searchable, key = { it.id }) { s ->
                        SourceChip(
                            label = s.name,
                            selected = scopeSourceId == s.id,
                            onClick = { scopeSourceId = s.id },
                        )
                    }
                }
            }

            // 平台 chip（2.95）：只显示运行时能拉回榜单或推荐数据的平台；点哪个，搜索与发现区都只走哪个
            // MF 源不显示平台条（2.22，照夫子 renderPlatformBar：kind != LX 就 GONE）
            if (platforms.isNotEmpty() && discoverSource?.kind != MusicSourceKind.MUSIC_FREE) {
                item {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            SourceChip(
                                label = "平台",
                                selected = platformFilter == null,
                                onClick = {
                                    platformFilter = null
                                    discoverSource?.id?.let { savePlatformFor(it, null) }
                                    if (panel == Panel.RESULT && searched && query.isNotBlank()) {
                                        doSearch(query)
                                    }
                                },
                            )
                        }
                        items(items = platforms, key = { it }) { p ->
                            // 2.35：平台名统一短名（酷我/酷狗/网易云/QQ/咪咕），后面不加 ✓
                            SourceChip(
                                label = platformDisplayName(p),
                                selected = platformFilter == p,
                                iconRes = when (p) {
                                    "kw" -> com.github.tvbox.osc.R.drawable.ic_platform_kw
                                    "kg" -> com.github.tvbox.osc.R.drawable.ic_platform_kg
                                    "tx" -> com.github.tvbox.osc.R.drawable.ic_platform_tx
                                    "wy" -> com.github.tvbox.osc.R.drawable.ic_platform_wy
                                    "mg" -> com.github.tvbox.osc.R.drawable.ic_platform_mg
                                    else -> null
                                },
                                onClick = {
                                    platformFilter = p
                                    discoverSource?.id?.let { savePlatformFor(it, p) }
                                    if (panel == Panel.RESULT && searched && query.isNotBlank()) {
                                        doSearch(query)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (panel == Panel.HOME) {
                // 快捷入口（2.21 清理）：只留我喜欢 / 队列 / 歌手。
                // 去掉的四个——热门、新歌、榜单、MF 推荐——和新发现区（热门歌单、
                // 推荐歌单、排行榜）重复，且榜单与 MF 推荐本来就是坏的（显示“暂不可用”）。
                // 歌手留着：歌手线（LxSingerSearch）是通的，点进去能搜歌手、看他的歌并点播。
                item {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MusicEntry("我喜欢", "❤️", Modifier.weight(1f)) { panel = Panel.LIKED }
                        MusicEntry("队列", "📋", Modifier.weight(1f)) {
                            if (queue.isEmpty()) toast("队列是空的") else panel = Panel.QUEUE
                        }
                        MusicEntry("歌手", "🎤", Modifier.weight(1f)) { wencorePanel = WencorePanelKind.SINGER }
                    }
                }

                // 最近播放（本机历史）：点一行直接复播（平台 id 由 songFromHistory 补回
                // extra）；长按一行移除；清空整段；没记录时整段不显示
                if (recentList.isNotEmpty()) {
                    item {
                        Column {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "最近播放",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "清空",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        MusicPlayHistoryStore.clear("music")
                                        recentVersion++
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(
                                    items = recentList,
                                    key = { it.sourceId + "_" + it.songId },
                                ) { entry ->
                                    RecentCard(
                                        entry = entry,
                                        onClick = {
                                            val song = songFromHistory(entry)
                                            playSongs(listOf(song), 0)
                                        },
                                        onRemove = {
                                            MusicPlayHistoryStore.remove(entry.sourceId, entry.songId)
                                            recentVersion++
                                            toast("已移除")
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 发现区（夫子版式：推荐歌单 → 排行榜 → 热门歌单，跟着当前平台走，
                // 每段只显示当前这一个平台的真实数据；不支持的段整个不显示）
                if (discoverLoading) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "榜单加载中…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (platforms.isEmpty() && recommend.isEmpty() && boards.isEmpty() && hotPlaylists.isEmpty()) {
                    // 2.95：五个平台都没拉回数据时才显示，不针对某个平台写死。
                    // MF 源 platforms 本来就是空的，这里看三段是否全空（MF 插件没推荐/榜单时也显示）
                    item {
                        Text(
                            text = "榜单与推荐暂不可用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                } else {
                    if (recommend.isNotEmpty()) {
                        item {
                            Column {
                                DiscoverSectionHeader(
                                    title = "推荐歌单",
                                    moreText = "歌单广场 ›",
                                    onMore = {
                                        // MF 源：歌单广场在 MF 推荐面板里（全量 tag + 分页）
                                        if (discoverSource?.kind == MusicSourceKind.MUSIC_FREE) {
                                            wencorePanel = WencorePanelKind.MF_BROWSE
                                        } else {
                                            discoverList = DiscoverListTarget(
                                                platform = discoverPlatform,
                                                kind = WencoreMusicBridge.KIND_RECOMMEND,
                                                title = "歌单广场",
                                            )
                                        }
                                    },
                                )
                                Spacer(Modifier.height(8.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(items = recommend, key = { it.platform + "_" + it.id }) { pl ->
                                        PlaylistCard(
                                            playlist = pl,
                                            onClick = {
                                                discoverDetail = DiscoverDetailTarget(
                                                    platform = pl.platform,
                                                    id = pl.id,
                                                    name = pl.name,
                                                    img = pl.img,
                                                    isBoard = false,
                                                    // MF：原 JSON 回传插件进详情
                                                    mfRawJson = mfSheetRawById[pl.id],
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (boards.isNotEmpty()) {
                        item {
                            Column {
                                DiscoverSectionHeader(
                                    title = "排行榜",
                                    moreText = "全部榜单",
                                    onMore = {
                                        // MF 源：全部榜单在 MF 推荐面板里
                                        if (discoverSource?.kind == MusicSourceKind.MUSIC_FREE) {
                                            wencorePanel = WencorePanelKind.MF_BROWSE
                                        } else {
                                            discoverList = DiscoverListTarget(
                                                platform = discoverPlatform,
                                                kind = DISCOVER_KIND_BOARDS,
                                                title = "全部榜单",
                                            )
                                        }
                                    },
                                )
                                Spacer(Modifier.height(8.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(items = boards, key = { it.platform + "_" + it.id }) { board ->
                                        BoardCard(
                                            board = board,
                                            onClick = {
                                                discoverDetail = DiscoverDetailTarget(
                                                    platform = board.platform,
                                                    id = board.id,
                                                    name = board.name,
                                                    img = board.img,
                                                    isBoard = true,
                                                    // MF：原 JSON 回传插件进详情
                                                    mfRawJson = mfTopById[board.id]?.rawJson,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (hotPlaylists.isNotEmpty()) {
                        item {
                            Column {
                                DiscoverSectionHeader(
                                    title = "热门歌单",
                                    moreText = "更多 ›",
                                    onMore = {
                                        discoverList = DiscoverListTarget(
                                            platform = discoverPlatform,
                                            kind = WencoreMusicBridge.KIND_HOT,
                                            title = "热门歌单",
                                        )
                                    },
                                )
                                Spacer(Modifier.height(8.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(items = hotPlaylists, key = { it.platform + "_" + it.id }) { pl ->
                                        PlaylistCard(
                                            playlist = pl,
                                            onClick = {
                                                discoverDetail = DiscoverDetailTarget(
                                                    platform = pl.platform,
                                                    id = pl.id,
                                                    name = pl.name,
                                                    img = pl.img,
                                                    isBoard = false,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2.64 分类歌单：分组胶囊一行横滑（胶囊贴字宽），点分类看该分类歌单；
                // 当前平台拉不到分类时整段不显示（探通的才显示）。MF 源无此段。
                if (categoryGroups.isNotEmpty() &&
                    discoverSource?.kind != MusicSourceKind.MUSIC_FREE
                ) {
                    item {
                        Column {
                            DiscoverSectionHeader(
                                title = "分类歌单",
                                moreText = "",
                                onMore = {},
                            )
                            categoryGroups.forEach { group ->
                                if (group.name.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = group.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(items = group.categories, key = { it.id }) { cat ->
                                        SourceChip(
                                            label = cat.name,
                                            selected = false,
                                            onClick = {
                                                discoverList = DiscoverListTarget(
                                                    platform = discoverPlatform,
                                                    kind = WencoreMusicBridge.KIND_HOT,
                                                    title = cat.name,
                                                    categoryId = cat.id,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (historyList.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "搜索历史",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "清空",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        MusicRepository.clearHistory()
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(historyList) { word ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.clickable { doSearch(word) },
                                    ) {
                                        Text(
                                            text = word,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 6.dp,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = "我的歌单",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { panel = Panel.LIKED },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("我喜欢", style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = likedSet.size.toString() + " 首",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (searchable.isEmpty()) {
                    item { EmptySourceCard() }
                }
            }

            if (panel != Panel.HOME) {
                item {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (panel) {
                                Panel.RESULT -> resultTitle
                                Panel.LIKED -> "我喜欢"
                                else -> "播放队列"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "返回",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { panel = Panel.HOME },
                        )
                    }
                }

                val shown = when (panel) {
                    Panel.RESULT -> results
                    Panel.LIKED -> MusicSession.likedList()
                    else -> queue
                }

                if (searching && panel == Panel.RESULT) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "正在搜 " + searchable.size + " 个源…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (!searching && shown.isEmpty()) {
                    item {
                        Text(
                            text = when (panel) {
                                Panel.RESULT -> when {
                                    searchError.isNotBlank() -> searchError
                                    searched -> "没搜到结果，换个关键词或换音源试试"
                                    else -> ""
                                }

                                Panel.LIKED -> "还没收藏歌曲"
                                else -> "队列是空的"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                itemsIndexed(
                    items = shown,
                    key = { i, s -> MusicRepository.songKey(s) + "_" + i },
                ) { index, song ->
                    MusicRow(
                        song = song,
                        playing = panel == Panel.QUEUE && index == currentIndex,
                        liked = likedSet.contains(MusicRepository.songKey(song)),
                        onPlay = { playSongs(shown, index) },
                        onToggleLike = {
                            val now = MusicSession.toggleLiked(song)
                            toast(if (now) "已收藏" else "已取消收藏")
                        },
                    )
                }

                // 续页状态
                if (panel == Panel.RESULT) {
                    item {
                        when {
                            loadingMore -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "加载更多…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            !hasMore && shown.isNotEmpty() -> Text(
                                text = "— 共 ${shown.size} 首 —",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            )

                            hasMore -> Text(
                                text = "点击加载更多",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { loadMore() }
                                    .padding(16.dp),
                            )
                        }
                    }
                }
            }
        }

        current?.let { song ->
            MiniPlayer(song = song, onClick = { MusicSession.openPlayer(context) })
        }
    }
}

private enum class Panel { HOME, RESULT, LIKED, QUEUE }

/** 单个平台的发现区探测结果（榜单 + 推荐歌单 + 热门歌单）。 */
private data class DiscoverPlatformData(
    val boards: List<WencoreMusicBridge.BridgeBoardCard> = emptyList(),
    val recommend: List<WencoreMusicBridge.BridgePlaylistCard> = emptyList(),
    val hot: List<WencoreMusicBridge.BridgePlaylistCard> = emptyList(),
    val categories: List<WencoreMusicBridge.BridgeCategoryGroup> = emptyList(),
) {
    val hasData: Boolean
        get() = boards.isNotEmpty() || recommend.isNotEmpty() || hot.isNotEmpty() ||
            categories.isNotEmpty()
}

/** 发现区全量页目标（歌单广场 / 全部榜单 / 热门歌单）。 */
private data class DiscoverListTarget(
    val platform: String,
    val kind: Int,
    val title: String,
    val categoryId: String? = null,
)

/** 发现区详情页目标（歌单详情 / 榜单歌曲）。 */
private data class DiscoverDetailTarget(
    val platform: String,
    val id: String,
    val name: String,
    val img: String,
    val isBoard: Boolean,
    /** MF 详情回传用（2.22）：歌单/榜单卡片的原始 JSON，空 = 走洛雪详情 */
    val mfRawJson: String? = null,
)

/**
 * 把一条最近播放历史还原成 MusicSong。
 *
 * 历史里只存了 songId（就是平台 id：酷我 rid / 酷狗 hash / QQ songmid /
 * 网易 id / 咪咕 copyrightId），extra 丢了；这里按平台把 id 补回 extra，
 * 让 MusicRepository.hasPlatformId 直接通过，不用等 refillExtra 重搜。
 * 补不全时取链仍有 refillExtra 兜底（同平台按歌名+歌手重搜）。
 */
private fun songFromHistory(e: MusicPlayHistoryStore.Entry): MusicSong {
    val extra = JSONObject().apply {
        when (e.platform) {
            "kg" -> put("hash", e.songId)
            "tx" -> put("songmid", e.songId)
            "kw" -> {
                put("rid", e.songId)
                put("musicrid", e.songId)
            }
            "mg" -> put("copyrightId", e.songId)
            "wy" -> put("id", e.songId)
            else -> put("id", e.songId)
        }
        put("name", e.title)
        put("singer", e.artist)
        put("source", e.platform)
    }
    return MusicSong(
        id = e.songId,
        title = e.title,
        artist = e.artist,
        album = e.album,
        artwork = e.artwork,
        durationSec = (e.durationMs / 1000L).toInt(),
        platform = e.platform,
        sourceId = e.sourceId,
        sourceName = e.sourceName,
        extra = extra,
    )
}

// ============================================================ 顶栏

@Composable
private fun MusicTopBar(sourceName: String, sourceCount: Int, platformLabel: String, onManage: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // MainScreen 的 Scaffold 用了 contentWindowInsets = 0，
            // 内容会一直顶到屏幕最上面，被系统状态栏（时间/电量）压住。
            // 这里自己补一份状态栏高度，让标题和按钮落在状态栏下方。
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "音乐",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (sourceName.isBlank()) {
                    "$sourceCount 个音源"
                } else if (platformLabel.isBlank()) {
                    "$sourceName · $sourceCount 个音源"
                } else {
                    // 夫子顶栏口径：源名大字 + 平台名小签——切平台时这里跟着变
                    "$sourceName · $platformLabel · $sourceCount 个音源"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.clickable(onClick = onManage),
        ) {
            Text(
                text = "源管理",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, iconRes: Int? = null, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                start = if (iconRes != null) 8.dp else 14.dp,
                end = 14.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
        ) {
            if (iconRes != null) {
                // 2.63（主人定）：五大平台图标 + 短名（不带“音乐”二字）
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MusicEntry(
    title: String,
    emoji: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .height(80.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = emoji, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(text = title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

// ============================================================ 歌曲行

@Composable
private fun MusicRow(
    song: MusicSong,
    playing: Boolean,
    liked: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (playing) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onPlay),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (playing) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = song.subtitle.ifBlank { song.platform.uppercase() },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (song.sourceName.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "· " + song.sourceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (song.durationText.isNotBlank()) {
                Text(
                    text = song.durationText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
            }
            Icon(
                painter = painterResource(R.drawable.ic_music_heart),
                contentDescription = "收藏",
                tint = if (liked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggleLike)
                    .padding(8.dp),
            )
        }
    }
}

// ============================================================ 发现区卡片

@Composable
private fun DiscoverSectionHeader(title: String, moreText: String, onMore: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = moreText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onMore),
        )
    }
}

/** 歌单卡（夫子 playlistCards 口径：副标题 = 作者，有作者就不显示播放量）。 */
@Composable
private fun PlaylistCard(playlist: WencoreMusicBridge.BridgePlaylistCard, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .clickable(onClick = onClick),
    ) {
        if (playlist.img.isNotBlank()) {
            AsyncImage(
                model = playlist.img,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "♪", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = playlist.author.ifBlank { playlist.playCount }
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 榜单卡（夫子横滑榜单卡：封面 + 榜名，点进榜单歌曲页）。 */
@Composable
private fun BoardCard(board: WencoreMusicBridge.BridgeBoardCard, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .clickable(onClick = onClick),
    ) {
        if (board.img.isNotBlank()) {
            AsyncImage(
                model = board.img,
                contentDescription = board.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "♪", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = board.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 最近播放卡：封面 + 歌名 + 歌手；点一下复播，长按移除。 */
@Composable
private fun RecentCard(
    entry: MusicPlayHistoryStore.Entry,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .combinedClickable(onClick = onClick, onLongClick = onRemove),
    ) {
        if (entry.artwork.isNotBlank()) {
            AsyncImage(
                model = entry.artwork,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "♪", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.artist.isNotBlank()) {
            Text(
                text = entry.artist,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ============================================================ 迷你条

@Composable
private fun MiniPlayer(song: MusicSong, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "♪", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "打开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun EmptySourceCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "当前没有可用音源",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "点顶部「源管理」导入一个洛雪音源脚本，导入后这里就能搜歌、播放。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}