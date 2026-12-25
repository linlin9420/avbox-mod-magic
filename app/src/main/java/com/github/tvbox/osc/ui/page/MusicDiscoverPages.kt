package com.github.tvbox.osc.ui.page

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.R
import com.github.tvbox.osc.music.MusicRepository
import com.github.tvbox.osc.music.MusicSession
import com.github.tvbox.osc.music.MusicSong
import com.github.tvbox.osc.music.MusicStore
import com.github.tvbox.osc.music.WencoreMusicBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 发现区全量页 / 详情页（2.21，夫子 MusicLxListActivity /
 * MusicLxPlaylistActivity / MusicLxBoardActivity 对位）。
 *
 * 数据一律走 Java 层 LxBrowseSearch（经 WencoreMusicBridge，按平台取）：
 * 酷我/酷狗真分页（100 首一页，滚到底续页），QQ/网易/咪咕一次拉全。
 * 歌单详情与榜单歌曲都要能拉全——不再只显示前 30 首。
 * 歌曲的 extra 与同平台搜索线一致（Java 层 toAvBox 原样带回），点播不出错。
 */

/** 全部榜单（不是歌单 kind）：列表页用 kind=0 表示榜单全量（一次拉全，不分页）。 */
const val DISCOVER_KIND_BOARDS: Int = 0

private data class DiscoverPageResult(
    val songs: List<MusicSong>,
    val total: Int,
    val hasMore: Boolean,
    val detail: WencoreMusicBridge.BridgeDetail?,
)

// ============================================================ 歌单广场 / 全部榜单

/**
 * 歌单广场 / 全部榜单 / 热门歌单 全量列表页。
 *
 * kind = KIND_RECOMMEND（推荐歌单广场）/ KIND_HOT（热门歌单）/
 * DISCOVER_KIND_BOARDS（全部榜单，一次拉全）。
 * 点一张卡进详情页（歌单详情 / 榜单歌曲），不在此页直接播放。
 */
@Composable
fun MusicDiscoverListPage(
    platform: String,
    kind: Int,
    title: String,
    // 2.64 分类歌单：非空时按分类取歌单（kind 忽略），点卡走现有详情。
    categoryId: String? = null,
    contentPadding: PaddingValues,
    onOpenDetail: (platform: String, id: String, name: String, img: String, isBoard: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    val isBoards = kind == DISCOVER_KIND_BOARDS
    var cards by remember { mutableStateOf<List<WencoreMusicBridge.BridgePlaylistCard>>(emptyList()) }
    var boards by remember { mutableStateOf<List<WencoreMusicBridge.BridgeBoardCard>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    fun loadPage(next: Int) {
        if (isBoards) return
        if (next == 1) loading = true else loadingMore = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (categoryId != null) {
                        WencoreMusicBridge.browsePlaylistsByCategory(platform, categoryId, next)
                    } else {
                        WencoreMusicBridge.browsePlaylists(platform, kind, next)
                    }
                }
            }.getOrNull()
            if (result == null) {
                if (next == 1) error = "拉取失败，换个平台或稍后再试"
            } else {
                val existing = cards.map { it.platform + "_" + it.id }.toHashSet()
                val fresh = result.cards.filter { existing.add(it.platform + "_" + it.id) }
                cards = if (next == 1) result.cards else cards + fresh
                total = result.total
                hasMore = result.hasMore
                page = next
            }
            if (next == 1) loading = false else loadingMore = false
        }
    }

    // 首屏：榜单一次拉全；歌单拉第 1 页
    LaunchedEffect(platform, kind, categoryId) {
        cards = emptyList()
        boards = emptyList()
        total = 0
        hasMore = false
        page = 1
        error = ""
        if (isBoards) {
            loading = true
            val result = runCatching {
                withContext(Dispatchers.IO) { WencoreMusicBridge.browseBoards(platform) }
            }.getOrNull()
            if (result == null) {
                error = "拉取失败，换个平台或稍后再试"
            } else {
                boards = result
                total = result.size
            }
            loading = false
        } else {
            loadPage(1)
        }
    }

    // 滚到底 3 项以内自动续页（歌单；榜单不分页）
    LaunchedEffect(listState, hasMore) {
        if (isBoards || !hasMore) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last to info.totalItemsCount
        }.collect { (last, totalCount) ->
            if (totalCount > 0 && last >= totalCount - 3 && !loadingMore) loadPage(page + 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        DiscoverTopBar(
            title = title + if (total > 0) " · $total" else "",
            onBack = onBack,
        )

        if (loading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "正在加载…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }

        if (error.isNotBlank()) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return
        }

        val empty = if (isBoards) boards.isEmpty() else cards.isEmpty()
        if (empty) {
            Text(
                text = "这个平台没有内容",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isBoards) {
                itemsIndexed(items = boards, key = { _, b -> b.platform + "_" + b.id }) { _, board ->
                    DiscoverPlaylistRow(
                        name = board.name,
                        img = board.img,
                        sub = "",
                        onClick = {
                            onOpenDetail(board.platform, board.id, board.name, board.img, true)
                        },
                    )
                }
            } else {
                itemsIndexed(items = cards, key = { _, c -> c.platform + "_" + c.id }) { _, card ->
                    DiscoverPlaylistRow(
                        name = card.name,
                        img = card.img,
                        sub = card.author.ifBlank { card.playCount },
                        onClick = {
                            onOpenDetail(card.platform, card.id, card.name, card.img, false)
                        },
                    )
                }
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

                        !hasMore && cards.isNotEmpty() -> Text(
                            text = "— 共 ${cards.size} 张 —",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        )

                        hasMore -> Text(
                            text = "点击加载更多",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { loadPage(page + 1) }
                                .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

// ============================================================ 歌单详情 / 榜单歌曲

/**
 * 歌单详情页 / 榜单歌曲页（夫子 MusicLxPlaylistActivity /
 * MusicLxBoardActivity 对位）。
 *
 * 封面头（名 / 作者 / 播放量 / 简介）+ 播放全部 + 收藏歌单（仅歌单）
 * + 歌曲列表（分页：酷我/酷狗滚到底续页，QQ/网易/咪咕一次拉全）。
 * 播放全部：先把剩余页拉全，再从第 1 首起播、整单做队列。
 * 点一行：从这首起播、已加载的列表做队列。
 */
@Composable
fun MusicDiscoverDetailPage(
    platform: String,
    id: String,
    name: String,
    img: String,
    isBoard: Boolean,
    seatSourceId: String?,
    /** MF 详情回传用（2.22）：歌单/榜单卡片的原始 JSON，非空 = 走 MF 详情 */
    mfRawJson: String? = null,
    contentPadding: PaddingValues,
    onPlaySongs: (List<MusicSong>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val likedSet by MusicSession.liked.collectAsState()

    var detail by remember { mutableStateOf<WencoreMusicBridge.BridgeDetail?>(null) }
    var songs by remember { mutableStateOf<List<MusicSong>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var playingAll by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    /** 拉一页（网络在 IO，状态回主线程写）。 */
    suspend fun fetchPage(next: Int): DiscoverPageResult? {
        return runCatching {
            withContext(Dispatchers.IO) {
                if (mfRawJson != null) {
                    // MF 详情（2.22）：原 JSON 回传插件；歌单走 mfSheetInfo（自带头信息），
                    // 榜单走 mfTopListDetail（头用传入的 name/img）。分页与播放全部复用
                    // 同一套 loadPage / playAll。
                    val seat = MusicStore.find(seatSourceId) ?: return@withContext null
                    if (isBoard) {
                        val top = WencoreMusicBridge.BridgeTopList(
                            groupTitle = "",
                            id = id,
                            title = name,
                            description = "",
                            cover = img,
                            rawJson = mfRawJson,
                        )
                        val r = WencoreMusicBridge.mfTopListDetail(seat, top, next)
                        DiscoverPageResult(songs = r.songs, total = r.total, hasMore = r.hasMore, detail = null)
                    } else {
                        val r = WencoreMusicBridge.mfSheetInfo(seat, mfRawJson, next)
                        DiscoverPageResult(songs = r.songs, total = r.total, hasMore = r.hasMore, detail = r)
                    }
                } else if (isBoard) {
                    val r = WencoreMusicBridge.browseBoardSongs(platform, id, next, seatSourceId)
                    DiscoverPageResult(songs = r.songs, total = r.total, hasMore = r.hasMore, detail = null)
                } else {
                    val r = WencoreMusicBridge.browsePlaylistDetail(platform, id, next, seatSourceId)
                    DiscoverPageResult(songs = r.songs, total = r.total, hasMore = r.hasMore, detail = r)
                }
            }
        }.getOrNull()
    }

    fun loadPage(next: Int) {
        if (next == 1) loading = true else loadingMore = true
        scope.launch {
            val result = fetchPage(next)
            if (result == null) {
                if (next == 1) error = "拉取失败，换个平台或稍后再试"
            } else {
                if (result.detail != null) detail = result.detail
                val existing = songs.map { it.dedupeKey }.toHashSet()
                val fresh = result.songs.filter { existing.add(it.dedupeKey) }
                songs = if (next == 1) result.songs else songs + fresh
                total = result.total
                hasMore = result.hasMore
                page = next
            }
            if (next == 1) loading = false else loadingMore = false
        }
    }

    /** 播放全部：先把剩余页拉全，再从第 1 首起播、整单做队列。 */
    fun playAll() {
        if (songs.isEmpty() || playingAll) return
        if (!hasMore) {
            onPlaySongs(songs, 0)
            return
        }
        playingAll = true
        scope.launch {
            var next = page + 1
            var more = hasMore
            val all = songs.toMutableList()
            while (more) {
                val result = fetchPage(next) ?: break
                val existing = all.map { it.dedupeKey }.toHashSet()
                all.addAll(result.songs.filter { existing.add(it.dedupeKey) })
                more = result.hasMore
                next++
            }
            songs = all
            hasMore = false
            page = next - 1
            playingAll = false
            onPlaySongs(all, 0)
        }
    }

    /** 收藏歌单：把已加载的歌全部加进「我喜欢」（已在的不重复加）。 */
    fun collectPlaylist() {
        if (songs.isEmpty()) return
        var added = 0
        for (song in songs) {
            val key = MusicRepository.songKey(song)
            if (!MusicSession.liked.value.contains(key)) {
                MusicSession.toggleLiked(song)
                added++
            }
        }
        toast(if (added > 0) "已收藏到我喜欢（$added 首）" else "已在「我喜欢」里")
    }

    LaunchedEffect(platform, id, isBoard, mfRawJson) {
        detail = null
        songs = emptyList()
        total = 0
        hasMore = false
        page = 1
        error = ""
        loadPage(1)
    }

    // 滚到底 3 项以内自动续页（酷我/酷狗真分页；QQ/网易/咪咕 hasMore=false，不续）
    LaunchedEffect(listState, hasMore) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last to info.totalItemsCount
        }.collect { (last, totalCount) ->
            if (totalCount > 0 && last >= totalCount - 3 && !loadingMore) loadPage(page + 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        DiscoverTopBar(title = name, onBack = onBack)

        if (loading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "正在加载…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }

        if (error.isNotBlank()) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return
        }

        // 封面头：封面 + 名 / 作者·播放量 / 简介 + 播放全部 / 收藏歌单
        val headerImg = detail?.img?.ifBlank { img }.orEmpty()
        val headerAuthor = detail?.author.orEmpty()
        val headerPlayCount = detail?.playCount.orEmpty()
        val headerDesc = detail?.desc.orEmpty()
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (headerImg.isNotBlank()) {
                AsyncImage(
                    model = headerImg,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "♪", style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOf(headerAuthor, headerPlayCount)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (total > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "共 $total 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (headerDesc.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = headerDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(enabled = songs.isNotEmpty() && !playingAll) {
                    playAll()
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (playingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (playingAll) "拉取中…" else "播放全部",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            if (!isBoard) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clickable(enabled = songs.isNotEmpty()) {
                        collectPlaylist()
                    },
                ) {
                    Text(
                        text = "收藏歌单",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (songs.isEmpty()) {
            Text(
                text = "这里没有歌",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(items = songs, key = { i, s -> MusicRepository.songKey(s) + "_" + i }) { index, song ->
                DiscoverSongRow(
                    song = song,
                    liked = likedSet.contains(MusicRepository.songKey(song)),
                    onPlay = { onPlaySongs(songs, index) },
                    onToggleLike = {
                        val now = MusicSession.toggleLiked(song)
                        toast(if (now) "已收藏" else "已取消收藏")
                    },
                )
            }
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

                    !hasMore && songs.isNotEmpty() -> Text(
                        text = "— 共 ${songs.size} 首 —",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )

                    hasMore -> Text(
                        text = "点击加载更多",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { loadPage(page + 1) }
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}

// ============================================================ 小组件

@Composable
private fun DiscoverTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "返回",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onBack),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DiscoverPlaylistRow(name: String, img: String, sub: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (img.isNotBlank()) {
                AsyncImage(
                    model = img,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "♪", style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DiscoverSongRow(
    song: MusicSong,
    liked: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
            androidx.compose.material3.Icon(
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
