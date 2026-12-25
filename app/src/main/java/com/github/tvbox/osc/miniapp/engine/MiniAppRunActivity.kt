package com.github.tvbox.osc.miniapp.engine

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.github.tvbox.osc.ui.page.jumpToDetail
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject


/**
 * 2.89：小程序播放/嗅探/换集的事件接线，独立页和首页内嵌共用一套。
 * ownerId 标明播放器是谁拉起来的：播放器点上下集时只让拉起它的那一页响应，
 * 首页内嵌和独立页同时存在也不会重复开集。
 */
internal class MiniAppPlaybackHost(
    private val activity: Activity,
    private val ownerId: String,
    private val viewModel: MiniAppRunViewModel,
) {
    private var lastEpisodes: List<MiniAppListItem> = emptyList()
    private var activeSniffer: MiniAppWebSniffer? = null

    fun start(scope: CoroutineScope) {
        scope.launch {
            viewModel.playEvents.collect { event ->
                if (event.isAudio) {
                    launchMusic(event)
                } else {
                    launchPlayer(event.url, event.headers, event.title, event.episodes, event.episodeIndex, false, event.pic)
                }
            }
        }
        scope.launch {
            viewModel.readerEvents.collect { event -> launchReader(event) }
        }
        scope.launch {
            viewModel.sniffEvents.collect { event ->
                Toast.makeText(activity, "正在嗅探播放地址…", Toast.LENGTH_SHORT).show()
                activeSniffer?.cancel()
                val sniffer = MiniAppWebSniffer(
                    activity = activity,
                    onFound = { url, headers ->
                        activeSniffer = null
                        launchPlayer(url, headers, event.title, event.episodes, event.episodeIndex, false, "")
                    },
                    onFail = { msg ->
                        activeSniffer = null
                        if (isMiniAppDirectVideoUrl(event.pageUrl)) {
                            launchPlayer(event.pageUrl, event.headers, event.title, event.episodes, event.episodeIndex, false, "")
                        } else {
                            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                activeSniffer = sniffer
                sniffer.start(event.pageUrl, event.headers)
            }
        }
        scope.launch {
            viewModel.webEvents.collect { url ->
                val intent = Intent(
                    activity,
                    com.github.tvbox.osc.ui.activity.BrowserActivity::class.java,
                )
                intent.putExtra("url", url)
                activity.startActivity(intent)
            }
        }
        // 不用 repeatOnLifecycle——播放器在上面时本页已 stop，换集请求要照常收到。
        scope.launch {
            MiniAppPlayerActivity.lineRequests.collect { (chipIndex, ordinal) ->
                if (MiniAppPlayerActivity.episodeOwner != ownerId) return@collect
                val chip = lastEpisodes.getOrNull(chipIndex) ?: return@collect
                com.github.tvbox.osc.util.DiagLog.log("miniapp-line-switch: chip=${chip.title} ordinal=$ordinal")
                viewModel.openItem(chip)
                // 等切线刷新完成（✓ 落到目标线）后播同序号集
                val target = com.github.tvbox.osc.miniapp.HkSpider.cleanLineName(chip.title)
                var tries = 0
                while (tries < 50) {
                    kotlinx.coroutines.delay(200)
                    tries++
                    val items = viewModel.state.value.stack.lastOrNull()?.items ?: continue
                    val checked = items.firstOrNull {
                        stripHtml(it.title).startsWith("✓") &&
                            com.github.tvbox.osc.miniapp.HkSpider.cleanLineName(it.title) == target
                    } ?: continue
                    val eps = com.github.tvbox.osc.miniapp.HkSpider.episodesOf(items)
                    val ep = eps.getOrNull(ordinal) ?: eps.firstOrNull() ?: break
                    lastEpisodes = items
                    viewModel.openItem(ep)
                    break
                }
            }
        }
        scope.launch {
            MiniAppPlayerActivity.episodeRequests.collect { index ->
                if (MiniAppPlayerActivity.episodeOwner != ownerId) return@collect
                val item = lastEpisodes.getOrNull(index) ?: return@collect
                viewModel.openItem(item)
            }
        }
    }

    fun dispose() {
        activeSniffer?.cancel()
        activeSniffer = null
    }

    // 2.92：影视点集走 AVBox 纯播放（详情页本身留在海阔页）（字幕/弹幕/选集/换线全套），
    // 种子带整表集数+起播位+已解析地址，详情页不重跑规则。
    private fun launchAvboxPlayer(
        url: String,
        headers: Map<String, String>,
        title: String,
        episodes: List<MiniAppListItem>,
        episodeIndex: Int,
        pic: String,
    ) {
        // 2.98：种子保留整页（含量子/无尽等线路 tab），只传集数会把线路丢成“默认”。
        val eps = episodes.ifEmpty { listOf(MiniAppListItem(title = title, url = url, pic = pic)) }
        val clicked = episodes.getOrNull(episodeIndex)
        // 起播位是当前线路内的集序号：从上一个线路 tab 后数可播项。
        var start = 0; var seen = 0
        for ((i, it) in episodes.withIndex()) {
            val t = it.type.lowercase()
            if (t.contains("scroll_button") || t.contains("tab")) seen = 0
            else if (com.github.tvbox.osc.miniapp.HkSpider.episodesOf(listOf(it)).isNotEmpty()) {
                if (i == episodeIndex) { start = seen; break }; seen++
            }
        }
        val item = clicked ?: eps.first()
        val vodId = "hkseed:play:" + System.nanoTime().toString(36)
        com.github.tvbox.osc.miniapp.HkSpider.seedDetail(
            vodId,
            com.github.tvbox.osc.miniapp.HkSpider.DetailSeed(
                item = item.copy(title = title.ifEmpty { item.title }, pic = pic.ifEmpty { item.pic }),
                detailItems = eps,
                startIndex = start,
                resolvedUrl = url,
                resolvedHeaders = headers,
            ),
        )
        activity.jumpToDetail(
            vodId, "hk://" + viewModel.storeName,
            title.ifEmpty { item.title }, pic.ifEmpty { item.pic },
            autoPlay = true, purePlayer = true,
        )
    }

    // 2.92：音乐点歌走 AVBox 音乐播放器（舞台/歌词/队列），不再是视频播放器出声。
    // 队列=本页歌曲，当前首带已解析直链，其余首切歌时按小程序规则现解析。
    private fun launchMusic(event: MiniAppPlayEvent) {
        val clicked = event.episodes.getOrNull(event.episodeIndex)
        // 2.92：队列只收可播项（歌曲），页上的 tab/按钮/标题行不进队列，
        // 免得下一首切到一个分类按钮上解析失败；认不出就退回整页有链接项。
        val playable = com.github.tvbox.osc.miniapp.HkSpider.episodesOf(event.episodes)
        val eps = if (playable.any { it.url == clicked?.url && it.title == clicked?.title }) {
            playable
        } else {
            event.episodes.filter { it.url.isNotBlank() && it.title.isNotBlank() }
        }
        val songs = (eps.ifEmpty {
            listOf(MiniAppListItem(title = event.title, pic = event.pic, url = event.url))
        }).map { ep ->
            val isCurrent = ep === clicked || (ep.url == clicked?.url && ep.title == clicked?.title)
            val extra = JSONObject()
                .put("miniappRule", viewModel.storeName)
                .put("miniappUrl", ep.url)
                .put("miniappTitle", ep.title)
                .put("miniappPic", ep.pic)
                .put("miniappDesc", ep.desc)
                .put("miniappType", ep.type)
                .put("miniappExtra", ep.extra)
            if (isCurrent) {
                extra.put("directUrl", event.url)
                val h = JSONObject()
                for ((k, v) in event.headers) h.put(k, v)
                extra.put("directHeaders", h)
            }
            com.github.tvbox.osc.music.MusicSong(
                id = "hk:" + Integer.toHexString((viewModel.storeName + ep.url).hashCode()),
                title = stripHtml(ep.title).ifEmpty { event.title },
                artist = stripHtml(ep.descMore.ifEmpty { ep.desc }).take(40),
                artwork = ep.pic.ifEmpty { event.pic },
                platform = "hk",
                sourceId = "hk://" + viewModel.storeName,
                sourceName = viewModel.storeName,
                extra = extra,
            )
        }
        val index = songs.indexOfFirst {
            it.extra.optString("directUrl").isNotEmpty()
        }.takeIf { it >= 0 } ?: 0
        com.github.tvbox.osc.util.DiagLog.log(
            "miniapp-music-avbox: rule=${viewModel.storeName} queue=${songs.size} index=$index",
        )
        com.github.tvbox.osc.music.MusicSession.playDirect(activity, songs, index)
    }

    // 2.92：小说/漫画点章节走 AVBox 阅读器（Legado 章节桥接的也是这个阅读器）。
    private fun launchReader(event: MiniAppReaderEvent) {
        val episodes = event.episodes.map {
            com.github.tvbox.osc.reader.ReaderEpisode(
                stripHtml(it.title).ifEmpty { event.title },
                com.github.tvbox.osc.miniapp.HkSpider.encodeEpisode(it),
            )
        }.ifEmpty {
            listOf(com.github.tvbox.osc.reader.ReaderEpisode(event.title, ""))
        }
        val content: com.github.tvbox.osc.reader.ReaderContent = if (event.isComic) {
            com.github.tvbox.osc.reader.ReaderContent.Comic(event.images, emptyMap())
        } else {
            com.github.tvbox.osc.reader.ReaderContent.Novel(event.text, null, emptyMap())
        }
        val session = com.github.tvbox.osc.reader.ReaderSession(
            token = java.util.UUID.randomUUID().toString(),
            sourceKey = "hk://" + viewModel.storeName,
            vodId = "hkreader:" + Integer.toHexString((viewModel.storeName + event.title).hashCode()),
            title = event.title,
            picture = event.pic,
            playFlag = "默认",
            episodes = episodes,
            startIndex = event.episodeIndex.coerceIn(0, episodes.size - 1),
            firstContent = content,
            firstResult = null,
        )
        val token = com.github.tvbox.osc.reader.ReaderSessions.put(session)
        if (event.isComic) {
            if (com.github.tvbox.osc.reader.ReaderStore.useWebReader()) {
                com.github.tvbox.osc.reader.WebComicReaderActivity.start(activity, token)
            } else {
                com.github.tvbox.osc.reader.ComicReaderActivity.start(activity, token)
            }
        } else {
            if (com.github.tvbox.osc.reader.ReaderStore.useWebReader()) {
                com.github.tvbox.osc.reader.WebNovelReaderActivity.start(activity, token)
            } else {
                com.github.tvbox.osc.reader.NovelReaderActivity.start(activity, token)
            }
        }
    }

    private fun launchPlayer(
        url: String,
        headers: Map<String, String>,
        title: String,
        episodes: List<MiniAppListItem> = emptyList(),
        episodeIndex: Int = -1,
        isAudio: Boolean = false,
        pic: String = "",
    ) {
        lastEpisodes = episodes
        MiniAppPlayerActivity.episodeOwner = ownerId
        val intent = Intent(activity, MiniAppPlayerActivity::class.java)
        intent.putExtra(MiniAppPlayerActivity.EXTRA_URL, url)
        intent.putExtra(MiniAppPlayerActivity.EXTRA_TITLE, title)
        val headersJson = JSONObject()
        for ((k, v) in headers) {
            headersJson.put(k, v)
        }
        intent.putExtra(MiniAppPlayerActivity.EXTRA_HEADERS_JSON, headersJson.toString())
        val episodesJson = JSONArray()
        for (item in episodes) {
            episodesJson.put(item.toJson())
        }
        intent.putExtra(MiniAppPlayerActivity.EXTRA_EPISODES_JSON, episodesJson.toString())
        intent.putExtra(MiniAppPlayerActivity.EXTRA_EPISODE_INDEX, episodeIndex)
        intent.putExtra(MiniAppPlayerActivity.EXTRA_IS_AUDIO, isAudio)
        intent.putExtra(MiniAppPlayerActivity.EXTRA_PIC, pic)
        activity.startActivity(intent)
    }
}

private var lastEmbedIdentity: String = ""

class MiniAppRunActivity : ComponentActivity() {

    private val viewModel: MiniAppRunViewModel by viewModels()

    private var playbackHost: MiniAppPlaybackHost? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_NAME) ?: ""
        val source = intent.getStringExtra(EXTRA_SOURCE) ?: ""
        // 2.88：规则优先从 MiniAppStore 按 source/name 取，Intent 里不再带
        // 整份规则（汽水 32 万字塞 extra 会 TransactionTooLarge 闪退）。
        // EXTRA_RULE_JSON 只作旧入口兜底。
        val stored = com.github.tvbox.osc.miniapp.MiniAppStore.items.value.let { items ->
            items.firstOrNull { source.isNotEmpty() && it.source == source }
                ?: items.firstOrNull { it.name == name }
                ?: items.firstOrNull { it.name.trim() == name.trim() }
        }
        val ruleJson = stored?.ruleJson ?: intent.getStringExtra(EXTRA_RULE_JSON) ?: ""
        com.github.tvbox.osc.util.DiagLog.log(
            "miniapp-open: name=$name source=$source stored=${stored != null} ruleChars=${ruleJson.length}",
        )
        com.github.tvbox.osc.miniapp.MiniAppRunRegistry.register(name, this)
        if (stored != null && stored.name.isNotBlank() && stored.name != name) {
            com.github.tvbox.osc.miniapp.MiniAppRunRegistry.register(stored.name, this)
        }
        viewModel.open(ruleJson, name)
        setContent {
            AVBoxTheme {
                RunScreen(viewModel) {
                    finish()
                }
            }
        }
        playbackHost = MiniAppPlaybackHost(this, "run-activity-" + System.identityHashCode(this), viewModel)
            .also { it.start(lifecycleScope) }
    }

    override fun onDestroy() {
        playbackHost?.dispose()
        playbackHost = null
        val name = intent.getStringExtra(EXTRA_NAME) ?: ""
        com.github.tvbox.osc.miniapp.MiniAppRunRegistry.unregister(name, this)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RULE_JSON = "miniapp_rule_json"
        const val EXTRA_NAME = "miniapp_name"
        const val EXTRA_SOURCE = "miniapp_source"
    }
}


/**
 * 2.89（主人定：小程序默认走海阔）：首页当前源是小程序时，首页内容直接是
 * 小程序自己的海阔页（首页/分类/详情/播放都在里面），不再套 AVBox 首页
 * 壳子显示“暂无分类”。顶栏源胶囊还在，点它能换别的源。
 * resetCounter 变了就重开到小程序首页（在订阅源里点它时）。
 */
@Composable
fun MiniAppEmbeddedHome(
    sourceKey: String,
    ruleTitle: String,
    resetCounter: Int,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? Activity
    val storeItems by com.github.tvbox.osc.miniapp.MiniAppStore.items.collectAsState()
    val item = storeItems.firstOrNull { it.name == ruleTitle }
        ?: storeItems.firstOrNull { it.name.trim() == ruleTitle }
        ?: storeItems.firstOrNull { candidate ->
            runCatching {
                MiniAppRule.fromJson(candidate.ruleJson)?.title?.trim() == ruleTitle
            }.getOrDefault(false)
        }
    if (item == null || activity == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("小程序规则找不着，请到配置管理→海阔里重新导入")
        }
        return
    }
    val viewModel: MiniAppRunViewModel = viewModel(key = "miniapp-home-" + sourceKey)
    val identity = item.source + "|" + item.name
    androidx.compose.runtime.LaunchedEffect(identity, resetCounter) {
        // 只在换源回来那一下重开回首页，源内点分类不重开。
        if (lastEmbedIdentity != identity || resetCounter != viewModel.lastResetCounter) {
            lastEmbedIdentity = identity
            viewModel.lastResetCounter = resetCounter
            com.github.tvbox.osc.util.DiagLog.log(
                "miniapp-home-embed: name=${item.name} reset=$resetCounter",
            )
            viewModel.open(item.ruleJson, item.name, identity)
        }
    }
    val playbackHost = remember(activity, viewModel, sourceKey) {
        MiniAppPlaybackHost(activity, "home-embed-" + sourceKey, viewModel)
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(playbackHost) {
        playbackHost.start(scope)
        onDispose { playbackHost.dispose() }
    }
    Box(modifier = modifier.fillMaxSize()) {
        RunScreen(viewModel, embedded = true, onClose = {})
    }
}

@Composable
internal fun RunScreen(viewModel: MiniAppRunViewModel, embedded: Boolean = false, onClose: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val page = state.stack.lastOrNull()
    val toastContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(state.toastSeq) {
        val msg = state.toast
        if (state.toastSeq > 0 && !msg.isNullOrBlank()) {
            Toast.makeText(toastContext, msg, Toast.LENGTH_SHORT).show()
        }
    }
    // 2.90：input/confirm/select 弹窗（海阔 dealUrlSimply 同款）
    state.dialog?.let { dialog ->
        var inputText by remember(dialog) {
            androidx.compose.runtime.mutableStateOf(dialog.defaultValue)
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.dismissDialog() },
            title = { Text(dialog.title.ifEmpty { "提示" }) },
            text = {
                when (dialog.kind) {
                    "input" -> OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "select" -> Column {
                        for (opt in dialog.options) {
                            TextButton(
                                onClick = { viewModel.confirmDialog(opt) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(opt) }
                        }
                    }
                    else -> Text(dialog.title)
                }
            },
            confirmButton = {
                if (dialog.kind != "select") {
                    TextButton(onClick = { viewModel.confirmDialog(inputText) }) {
                        Text("确定")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDialog() }) { Text("取消") }
            },
        )
    }
    // 内嵌在首页时：栈里有上一页才拦返回键；已在小程序首页就放行，
    // 让首页/底栏自己的返回逻辑走，不把人困在小程序里。
    BackHandler(enabled = !embedded || state.stack.size > 1) {
        if (!viewModel.back()) {
            onClose()
        }
    }
    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!embedded || state.stack.size > 1) {
                        TextButton(onClick = {
                            if (!viewModel.back()) {
                                onClose()
                            }
                        }) {
                            Text("‹")
                        }
                    }
                    Text(
                        text = page?.pageTitle?.ifEmpty { "小程序" } ?: "小程序",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!embedded) {
                        TextButton(onClick = onClose) {
                            Text("✕")
                        }
                    }
                }
                // 1.54：详情页不显示搜索框（海阔详情页没有搜索框）。
                if (page != null && !page.isDetail && page.rule.searchUrl.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = state.searchText,
                            onValueChange = { viewModel.onSearchTextChange(it) },
                            placeholder = { Text("搜索") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { viewModel.search() }) {
                            Text("搜索")
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                page == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("无内容")
                    }
                }
                page.loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                page.error != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(page.error ?: "解析失败")
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { viewModel.retry() }) {
                            Text("重试")
                        }
                    }
                }
                page.items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("没有内容")
                    }
                }
                else -> {
                    val blocks = remember(page.items) { groupIntoBlocks(page.items) }
                    // 1.60：无限滚动——划到底部自动加载下一页并追加，不再用底部上一页/下一页。
                    // 快到底（剩 3 个块）且不是详情页、没在加载、还有更多时，触发一次加载。
                    // 2.89：新页/刷新/切 tab（generation 变）滚动回顶，
                    // 不再停在上一页的底部把 tab 行挡在屏幕外。
                    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                    androidx.compose.runtime.LaunchedEffect(page.generation) {
                        listState.scrollToItem(0)
                    }
                    val nearBottom by androidx.compose.runtime.remember {
                        androidx.compose.runtime.derivedStateOf {
                            val info = listState.layoutInfo
                            val total = info.totalItemsCount
                            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 0 && last >= total - 3
                        }
                    }
                    // 2.89：追加完还贴着底（短页）要继续拉下一页，
                    // 只盯 nearBottom 的变化会停在半截不再加载。
                    androidx.compose.runtime.LaunchedEffect(
                        nearBottom,
                        page.items.size,
                        page.loadingMore,
                        page.hasMore,
                    ) {
                        if (nearBottom) viewModel.loadMore()
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(blocks) { block ->
                            when (block) {
                                is MiniAppBlock.Chips -> MiniAppChipRow(
                                    items = block.items,
                                    rule = page.rule,
                                    onFilterChipClick = { item, idx ->
                                        viewModel.onFilterChipClick(item, idx)
                                    },
                                    onItemClick = { item ->
                                        viewModel.openItem(item)
                                    },
                                )
                                is MiniAppBlock.Grid -> Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    for (row in block.rows) {
                                        MiniAppItemGridRow(
                                            row,
                                            onItemClick = { item -> viewModel.openItem(item) },
                                            onInputChange = { item, value ->
                                                viewModel.onInputChange(item, value)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        // 底部追加加载提示（详情页不显示，详情没有下一页）。
                        if (!page.isDetail && page.items.isNotEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (page.loadingMore) {
                                        Text("正在加载更多…")
                                    } else if (!page.hasMore) {
                                        Text("没有更多内容")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniAppItemRow(
    item: MiniAppListItem,
    onClick: () -> Unit,
    onInputChange: (MiniAppListItem, String) -> Unit = { _, _ -> },
) {
    // 2.62：input 类型渲染成能打字的输入框（py转换器粘贴路径/程序名称）
    if (item.type == "input") {
        val defaultValue = remember(item.extra) {
            try {
                org.json.JSONObject(item.extra).optString("defaultValue")
            } catch (_: Throwable) {
                ""
            }
        }
        var text by remember(item.title, defaultValue) {
            androidx.compose.runtime.mutableStateOf(defaultValue)
        }
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                text = value
                onInputChange(item, value)
            },
            label = { Text(stripHtml(item.title)) },
            placeholder = { Text(stripHtml(item.desc)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    // 2.90 对齐海阔各 col_type 的本职渲染（之前一律 72dp 小图+两行字）：
    when (item.type) {
        // 分隔线/空白块：只占位，不可点。
        "line" -> {
            androidx.compose.material3.HorizontalDivider()
            return
        }
        "line_blank", "blank_block" -> {
            Spacer(modifier = Modifier.height(12.dp))
            return
        }
        "big_blank_block" -> {
            Spacer(modifier = Modifier.height(32.dp))
            return
        }
        "big_big_blank_block" -> {
            Spacer(modifier = Modifier.height(64.dp))
            return
        }
        // 小说正文：long_text/rich_text 全文显示不截断，点按不走链接
        // （海阔点按翻屏；这里列表本身可滑，点按无动作不报错）。
        "long_text", "rich_text" -> {
            // extra.textSize（海阔默认 16.5）生效
            val textSizeSp = try {
                org.json.JSONObject(item.extra).optDouble("textSize", 0.0)
                    .takeIf { it > 0 }?.toFloat()
            } catch (_: Throwable) {
                null
            }
            val bodyStyle = if (textSizeSp != null) {
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(
                        textSizeSp,
                        androidx.compose.ui.unit.TextUnitType.Sp,
                    ),
                )
            } else {
                MaterialTheme.typography.bodyLarge
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                val t = stripHtml(item.title)
                if (t.isNotEmpty()) {
                    Text(text = t, style = bodyStyle)
                }
                val body = stripHtml(item.content.ifEmpty { item.desc })
                if (body.isNotEmpty() && body != t) {
                    Text(text = body, style = bodyStyle)
                }
            }
            return
        }
        // 漫画整页图：pic_1_full/pic_1_center 满宽按原比例显示。
        "pic_1_full", "pic_1_center", "pic_1" -> {
            val picUrl = item.pic.ifEmpty { item.url }
            if (picUrl.isNotEmpty() && picUrl != "*") {
                AsyncImage(
                    model = picUrl,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClick() },
                )
            }
            val t = stripHtml(item.title)
            if (t.isNotEmpty()) {
                Text(
                    text = t,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return
        }
        // 网页嵌入项：海阔 x5_webview_single 在列表里直接嵌网页。
        "x5_webview_single" -> {
            if (item.url.startsWith("http")) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            loadUrl(item.url)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(480.dp),
                )
            }
            return
        }
        "text_center_1" -> {
            Text(
                text = stripHtml(item.title),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick() }
                    .padding(vertical = 8.dp),
            )
            return
        }
    }
    val hasPic = item.pic.isNotEmpty() && item.pic != "*"
    val isTextType = item.type.startsWith("text") || item.type == "long_text" ||
        item.type == "rich_text" || item.type == "header" || item.type == "footer"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasPic && !isTextType) {
            AsyncImage(
                model = item.pic,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stripHtml(item.title),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subLine = stripHtml(if (item.descMore.isNotEmpty()) item.descMore else item.desc)
            if (subLine.isNotEmpty()) {
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val cleanContent = stripHtml(item.content)
            if (cleanContent.isNotEmpty()) {
                Text(
                    text = cleanContent,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// 海阔 60 格栅格：按 item 的 col_type span 分行，span 之和满 60 换行，
// 不满 60 的行尾补空白权重，保证每格宽度恒为 span/60，与海阔 GridLayoutManager 对齐。
internal fun groupIntoRows(items: List<MiniAppListItem>): List<List<Pair<MiniAppListItem, Int>>> {
    // 同 URL 只留后一次：规则常把同一影片既当大卡（movie_1）又放进网格（movie_3），
    // 留后一次即去掉前面的大卡、网格上移；空 URL（纯文本/提示项）不参与去重。
    // 2.89：去重按 url+标题，同 url 不同标题的入口/条目都要显示。
    val lastIndex = HashMap<String, Int>()
    for (i in items.indices) {
        val u = items[i].url
        if (u.isNotEmpty()) lastIndex[u + "\n" + items[i].title] = i
    }
    val deduped = items.filterIndexed { i, it ->
        it.url.isEmpty() || lastIndex[it.url + "\n" + it.title] == i
    }
    val rows = ArrayList<List<Pair<MiniAppListItem, Int>>>()
    var cur = ArrayList<Pair<MiniAppListItem, Int>>()
    var used = 0
    for (item in deduped) {
        val span = MiniAppColType.getByCode(item.type).spanCount.coerceIn(1, 60)
        if (cur.isNotEmpty() && used + span > 60) {
            rows.add(cur)
            cur = ArrayList()
            used = 0
        }
        cur.add(item to span)
        used += span
        if (used >= 60) {
            rows.add(cur)
            cur = ArrayList()
            used = 0
        }
    }
    if (cur.isNotEmpty()) rows.add(cur)
    return rows
}

sealed class MiniAppBlock {
    data class Chips(val items: List<MiniAppListItem>) : MiniAppBlock()
    data class Grid(val rows: List<List<Pair<MiniAppListItem, Int>>>) : MiniAppBlock()
}

// 简介/副行显示层去 HTML：规则常把 <small><font> 之类标签原样塞进
// desc/content，直接显示就是乱码；只清显示层，不动数据。另去首部成对
// 空引号（规则拼接残留的 "" 前缀）。
internal fun stripHtml(raw: String): String {
    var s = raw.replace(Regex("<[^>]*>"), "")
    s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&#34;", "\"")
    s = s.trim()
    s = s.replace(Regex("^[\u201C\u201D\"'\u2018\u2019]+"), "").trim()
    return s
}

// 筛选横排：连续的筛选类项聚成一行横向 chip（海阔 header tab /
// scroll_button / flex_button 同款），点 chip 即筛、同页重载；其余项
// 照旧走 60 格栅格。短文本项（无图无副文、标题 ≤8 字）也进 chip，
// 覆盖规则把类型/年份当纯文本项推的情形；长文本提示项不动。
internal fun isChipCandidate(item: MiniAppListItem): Boolean {
    return when (item.type) {
        "header", "scroll_button", "flex_button" -> true
        "text_1", "text_center_1" -> item.pic.isEmpty() && item.desc.isEmpty() &&
            item.descMore.isEmpty() && item.content.isEmpty() &&
            item.title.isNotEmpty() && item.title.length <= 8
        else -> false
    }
}

// 海阔 header tab 行：一项内含 & 分隔的全部选项，自身就是一行。
internal fun isTabRowItem(item: MiniAppListItem): Boolean {
    if (item.type != "header") return false
    if (!item.title.contains("&") || !item.url.contains("&")) return false
    val n = item.title.split("&").size
    val v = item.url.split("&").size
    return n > 1 && n == v
}

internal fun groupIntoBlocks(items: List<MiniAppListItem>): List<MiniAppBlock> {
    // 2.89：去重按 url+标题，同 url 不同标题的入口/条目都要显示。
    val lastIndex = HashMap<String, Int>()
    for (i in items.indices) {
        val u = items[i].url
        if (u.isNotEmpty()) lastIndex[u + "\n" + items[i].title] = i
    }
    val deduped = items.filterIndexed { i, it ->
        it.url.isEmpty() || lastIndex[it.url + "\n" + it.title] == i
    }
    val blocks = ArrayList<MiniAppBlock>()
    var chips = ArrayList<MiniAppListItem>()
    var grid = ArrayList<MiniAppListItem>()
    fun flushChips() {
        if (chips.isNotEmpty()) {
            blocks.add(MiniAppBlock.Chips(chips))
            chips = ArrayList()
        }
    }
    fun flushGrid() {
        if (grid.isNotEmpty()) {
            blocks.add(MiniAppBlock.Grid(groupIntoRows(grid)))
            grid = ArrayList()
        }
    }
    for (item in deduped) {
        // 网站什么样就显示什么：详情数据里带出来的「本地」线路行不要；
        // chip 行里的全空占位项（无标题无图无副文）只占位不显示，一并去掉。
        // 只拦 chip 类项：带图的海报/剧集项不动，避免打乱栅格结构。
        if (isChipCandidate(item) && (item.title == "本地" || (item.title.isEmpty() &&
            item.pic.isEmpty() && item.desc.isEmpty() && item.descMore.isEmpty() &&
            item.content.isEmpty() && item.url.isEmpty()))
        ) {
            continue
        }
        if (!isChipCandidate(item)) {
            flushChips()
            grid.add(item)
            continue
        }
        flushGrid()
        if (isTabRowItem(item)) {
            flushChips()
            blocks.add(MiniAppBlock.Chips(listOf(item)))
            continue
        }
        val prev = chips.lastOrNull()
        val split = prev != null && (
            prev.type != item.type ||
                (prev.type == "header" && item.type == "header" && prev.desc != item.desc) ||
                item.title == "全部"
        )
        if (split) flushChips()
        chips.add(item)
    }
    flushChips()
    flushGrid()
    return blocks
}

@Composable
private fun MiniAppChipRow(
    items: List<MiniAppListItem>,
    rule: MiniAppRule,
    onFilterChipClick: (MiniAppListItem, Int) -> Unit,
    onItemClick: (MiniAppListItem) -> Unit,
) {
    // 筛选换行排满（用户 2026-10-25 定）：chip 不再横滑切边，FlowRow
    // 按宽度换行排满，一眼看全。
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (items.size == 1 && isTabRowItem(items[0])) {
            val item = items[0]
            val names = item.title.split("&")
            val values = item.url.split("&")
            val current = headerFieldValue(rule, item.desc)
            for (i in names.indices) {
                // 1.54：名字空白的分类不画 chip（1234影视第 1 个 tab 名是空的，海阔里不显示空白 tab）。
                // 下标 i 保持原样传给 onFilterChipClick，applyHeaderFilter 按原下标取名字/链接。
                if (stripHtml(names[i]).isBlank()) continue
                FilterChip(
                    selected = current == values[i],
                    onClick = { onFilterChipClick(item, i) },
                    label = { Text(stripHtml(names[i])) },
                )
            }
        } else {
            for (item in items) {
                val isFilter = item.type == "header" && headerDimension(item.desc) != null &&
                    !item.url.contains("@rule=")
                val selected = isFilter && headerFieldValue(rule, item.desc) == item.url
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (isFilter) onFilterChipClick(item, -1) else onItemClick(item)
                    },
                    label = { Text(stripHtml(item.title)) },
                )
            }
        }
    }
}

@Composable
private fun MiniAppItemGridRow(
    row: List<Pair<MiniAppListItem, Int>>,
    onItemClick: (MiniAppListItem) -> Unit,
    onInputChange: (MiniAppListItem, String) -> Unit = { _, _ -> },
) {
    if (row.size == 1 && row[0].second >= 60) {
        MiniAppItemRow(row[0].first, { onItemClick(row[0].first) }, onInputChange)
        return
    }
    val used = row.sumOf { it.second }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for ((item, span) in row) {
            Box(
                modifier = Modifier
                    .weight(span.toFloat())
                    .clickable { onItemClick(item) },
                contentAlignment = Alignment.TopCenter,
            ) {
                MiniAppGridCell(item)
            }
        }
        if (used < 60) {
            Spacer(modifier = Modifier.weight((60 - used).toFloat()))
        }
    }
}

@Composable
private fun MiniAppGridCell(item: MiniAppListItem) {
    val hasPic = item.pic.isNotEmpty() && item.pic != "*"
    val isTextType = item.type.startsWith("text") || item.type == "long_text" ||
        item.type == "rich_text" || item.type == "header" || item.type == "footer"
    val isIconType = item.type.startsWith("icon")
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasPic && !isTextType) {
            if (isIconType || item.type == "avatar") {
                AsyncImage(
                    model = item.pic,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .then(
                            if (item.type == "avatar" || item.type.contains("round")) {
                                Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            } else {
                AsyncImage(
                    model = item.pic,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        Text(
            text = stripHtml(item.title),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        val subLine = stripHtml(if (item.descMore.isNotEmpty()) item.descMore else item.desc)
        if (subLine.isNotEmpty()) {
            Text(
                text = subLine,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
