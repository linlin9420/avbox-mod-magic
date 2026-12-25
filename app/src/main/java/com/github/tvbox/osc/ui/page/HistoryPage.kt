@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.github.tvbox.osc.ui.page

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.data.EpisodeTotals
import com.github.tvbox.osc.data.PlaybackProgress
import com.github.tvbox.osc.music.LxRuntime
import com.github.tvbox.osc.music.LxSearch
import com.github.tvbox.osc.music.MusicFreeHost
import com.github.tvbox.osc.music.MusicSession
import com.github.tvbox.osc.music.MusicSong
import com.github.tvbox.osc.music.MusicSourceKind
import com.github.tvbox.osc.music.MusicStore
import com.github.tvbox.osc.ui.components.LoadState
import com.github.tvbox.osc.ui.components.LoadStateBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class HistoryContent(
    val items: List<VodInfo>,
    val episodeTotals: Map<String, Int>,
    val playedPercents: Map<String, Int>,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryTab(
    vm: HistoryViewModel,
    listState: LazyListState,
    editMode: Boolean,
    selected: Set<String>,
    onToggleSelected: (String) -> Unit,
    onRequestDelete: (VodInfo) -> Unit,
    navStart: Dp,
    navBottom: Dp,
) {
    val context = LocalContext.current
    val replayScope = rememberCoroutineScope()
    val items by vm.items.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val episodeTotals by vm.episodeTotals.collectAsStateWithLifecycle()
    val playedPercents by vm.playedPercents.collectAsStateWithLifecycle()
    val placementAnim by vm.placementAnim.collectAsStateWithLifecycle()
    val incognito by vm.incognito.collectAsStateWithLifecycle()
    val nowMsState = rememberMinuteTickState()

    when {
        incognito -> LoadStateBox(
            state = LoadState.Empty,
            emptyText = stringResource(R.string.history_incognito),
            errorText = "",
            retryText = "",
            emptyIconRes = R.drawable.ic_empty_record,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = navBottom),
        )

        loading -> Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = navBottom),
            contentAlignment = Alignment.Center,
        ) {
            ContainedLoadingIndicator(Modifier.size(64.dp))
        }

        else -> AnimatedContent(
            targetState = HistoryContent(items, episodeTotals, playedPercents),
            contentKey = { it.items.isEmpty() },
            transitionSpec = {
                fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            },
            label = "historyContent",
        ) { content ->
            if (content.items.isEmpty()) {
                LoadStateBox(
                    state = LoadState.Empty,
                    emptyText = stringResource(R.string.history_empty),
                    errorText = "",
                    retryText = "",
                    emptyIconRes = R.drawable.ic_empty_record,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = navBottom),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp + navStart,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 8.dp + navBottom,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(content.items, key = { HistoryViewModel.key(it) }) { item ->
                        val itemKey = HistoryViewModel.key(item)
                        HistoryRow(
                            item = item,
                            totalEpisodes = content.episodeTotals[
                                EpisodeTotals.key(item.sourceKey, item.id),
                            ],
                            playedPercent = content.playedPercents[
                                PlaybackProgress.key(item.sourceKey, item.id),
                            ],
                            nowMs = nowMsState,
                            editMode = editMode,
                            selected = itemKey in selected,
                            modifier = Modifier.animateItem(
                                fadeInSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                placementSpec = if (placementAnim) {
                                    spring(stiffness = Spring.StiffnessMediumLow)
                                } else {
                                    null
                                },
                                fadeOutSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            ),
                            onClick = {
                                if (editMode) {
                                    onToggleSelected(itemKey)
                                } else if (item.sourceKey == MusicSession.MUSIC_SOURCE_KEY) {
                                    replayScope.launch(Dispatchers.IO) {
                                        replayMusicHistory(context, item)
                                    }
                                } else {
                                    context.jumpToDetail(item.id, item.sourceKey, item.name, item.pic)
                                }
                            },
                            onLongClick = {
                                if (editMode) onToggleSelected(itemKey) else onRequestDelete(item)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberMinuteTickState(): State<Long> {
    val nowMs = remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            nowMs.value = System.currentTimeMillis()
        }
    }
    return nowMs
}

private const val MINUTE_MS = 60_000L

/**
 * 记录页音乐条目直接回放：记录里只有歌名/封面/进度，没有 songmid，
 * 用记录 id 里编的源和平台（"music:<sourceId>:<platform>"）重搜一页，
 * 对齐 MusicRepository.refillExtra 的做法（LxSearch.search + 标题/歌手匹配）。
 * 搜到就直接播；搜不到只 Toast，不跳详情页。
 *
 * 注意：MF 插件源也认：MusicFreeHost.search 重搜一页、标题/歌手匹配后补上源 id 再播
 * （插件搜出的歌 sourceId 为空，playDirect 靠它找席位源）。记录 id 解析不出源/平台、
 * 源已被删、脚本没加载时直接 Toast。
 * 播过的进度不用另外处理：playDirect 起播时读的就是这条记录对应的已存位置。
 */
private suspend fun replayMusicHistory(context: Context, item: VodInfo) {
    val song = runCatching { findHistoryMusicSong(item) }.getOrNull()
    if (song == null) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, "找不到这首歌了", Toast.LENGTH_SHORT).show()
        }
        return
    }
    withContext(Dispatchers.Main) {
        MusicSession.playDirect(context, listOf(song), 0)
    }
}

/** 阻塞调用（LxRuntime.obtain 最多等脚本 8 秒），必须在 IO 线程调。 */
private fun findHistoryMusicSong(item: VodInfo): MusicSong? {
    val title = item.name.orEmpty().trim()
    if (title.isEmpty()) return null
    val id = item.id.orEmpty()
    if (!id.startsWith("music:")) return null
    val rest = id.removePrefix("music:")
    val platform = rest.substringAfterLast(":", "")
    val sourceId = rest.substringBeforeLast(":", "")
    if (sourceId.isEmpty() || platform.isEmpty()) return null
    val source = MusicStore.find(sourceId) ?: return null
    val artist = artistFromPlayNote(item)
    val keyword = (title + " " + artist).trim()
    if (source.kind == MusicSourceKind.MUSIC_FREE) {
        val host = runCatching { MusicFreeHost.obtain(source) }.getOrNull() ?: return null
        val page = runCatching { host.search(keyword, 1) }.getOrNull() ?: return null
        val match = page.songs.firstOrNull { it.title == title && it.artist == artist }
            ?: page.songs.firstOrNull { it.title == title }
            ?: return null
        // 插件搜出的歌 sourceId 为空：补上本源 id，playDirect 才能找到席位源走 MF 取链。
        return match.copy(sourceId = source.id)
    }
    if (source.kind != MusicSourceKind.LX) return null
    val runtime = runCatching { LxRuntime.obtain(source) }.getOrNull() ?: return null
    val page = runCatching {
        LxSearch.search(runtime, platform, keyword, 1, source.id, source.name)
    }.getOrNull() ?: return null
    return page.songs.firstOrNull { it.title == title && it.artist == artist }
        ?: page.songs.firstOrNull { it.title == title }
}

/** 记录的 playNote 是 MusicSession.queueName，即 "歌名 - 歌手"；没有歌手时为空。 */
private fun artistFromPlayNote(item: VodInfo): String {
    val title = item.name.orEmpty()
    val note = item.playNote.orEmpty()
    val prefix = title + " - "
    return if (title.isNotEmpty() && note.startsWith(prefix)) note.removePrefix(prefix) else ""
}
