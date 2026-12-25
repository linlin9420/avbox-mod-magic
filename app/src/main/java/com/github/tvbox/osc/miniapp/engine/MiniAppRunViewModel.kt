package com.github.tvbox.osc.miniapp.engine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class MiniAppRunPage(
    val rule: MiniAppRule,
    val items: List<MiniAppListItem> = emptyList(),
    val pageTitle: String = "",
    val page: Int = 1,
    val loading: Boolean = true,
    val error: String? = null,
    val isSearch: Boolean = false,
    val keyword: String = "",
    val level: Int = 1,
    // 1.54：详情页（点影片进来的 OpenItems 页）。详情页不显示顶部搜索框和底部上一页/下一页，
    // 海阔的详情页就是这样的——只有海报、导演/主演、线路和集数。
    val isDetail: Boolean = false,
    // 1.60：无限滚动——划到底部自动加载下一页并追加（去重），不再用底部上一页/下一页。
    // loadingMore：正在追加加载；hasMore：还有更多（某页追加 0 条新内容时置 false）。
    val loadingMore: Boolean = false,
    val hasMore: Boolean = true,
    // 2.89：页面代号——新开/刷新/切 tab 换新代号，列表滚动位置跟着重置到顶；
    // loadMore 追加不换代号，滚动位置不动。之前刷新后还停在底部，
    // 顶部的分类 tab 在屏幕外，看着就像内容没了。
    val generation: Int = 0,
)

data class MiniAppRunState(
    val stack: List<MiniAppRunPage> = emptyList(),
    val searchText: String = "",
    // 2.90：toast/无动作提示走瞬时提示，不再把当前页换成错误页
    // （海阔 toast:// 只是弹提示，列表还在；之前点到空链接整页变错误）。
    val toast: String? = null,
    val toastSeq: Int = 0,
    val dialog: MiniAppDialogState? = null,
)

data class MiniAppDialogState(
    val kind: String,
    val title: String,
    val js: String,
    val options: List<String> = emptyList(),
    val defaultValue: String = "",
    val item: MiniAppListItem,
)

data class MiniAppPlayEvent(
    val url: String,
    val headers: Map<String, String>,
    val title: String,
    val isAudio: Boolean = false,
    val pic: String = "",
    // 1.74：当前页的条目列表（详情页就是剧集）+ 点中的序号，供播放器选集/上下集。
    val episodes: List<MiniAppListItem> = emptyList(),
    val episodeIndex: Int = -1,
)

// 2.92：详情页走海阔页，不再猜详情跳 AVBox 详情（2.91 猜错汽水歌单、
// 影视工厂详情，点开卡加载/播不了）。只在点集/点歌/点章节那一下进壳：
// 影视进播放器、音乐进舞台、小说/漫画进阅读器。
// 小说/漫画走 AVBox 阅读器（与 Legado 章节同一个阅读器界面）。
data class MiniAppReaderEvent(
    val isComic: Boolean,
    val title: String,
    val pic: String,
    val images: List<String> = emptyList(),
    val text: String = "",
    val episodes: List<MiniAppListItem> = emptyList(),
    val episodeIndex: Int = 0,
)

data class MiniAppSniffEvent(
    val pageUrl: String,
    val headers: Map<String, String>,
    val title: String,
    // 1.74：同上。
    val episodes: List<MiniAppListItem> = emptyList(),
    val episodeIndex: Int = -1,
)

class MiniAppRunViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = MiniAppEngine(application.applicationContext)

    // 2.89：首页内嵌时同一个 ViewModel 会留着，记下已打开的是哪个规则，
    // 避免每次回到首页都重开、也避免换了小程序还显示旧的。
    var openedIdentity: String = ""
        private set
    var lastResetCounter: Int = 0
    private var generationCounter = 0
    private fun nextGeneration(): Int = ++generationCounter

    private val _state = MutableStateFlow(MiniAppRunState())
    val state: StateFlow<MiniAppRunState> = _state

    private val _playEvents = MutableSharedFlow<MiniAppPlayEvent>()
    val playEvents: SharedFlow<MiniAppPlayEvent> = _playEvents
    private val _sniffEvents = MutableSharedFlow<MiniAppSniffEvent>()
    val sniffEvents: SharedFlow<MiniAppSniffEvent> = _sniffEvents
    private val _webEvents = MutableSharedFlow<String>()
    val webEvents: SharedFlow<String> = _webEvents
    private val _readerEvents = MutableSharedFlow<MiniAppReaderEvent>()
    val readerEvents: SharedFlow<MiniAppReaderEvent> = _readerEvents
    // 2.91：规则在 MiniAppStore 里的名字（hk:// 源 key 用它，不用规则 title）。
    var storeName: String = ""
        private set

    init {
        engine.host().onBackRequested = { back() }
        engine.host().onRefreshRequested = { reloadCurrent() }
        // 2.88：轮播 registerTask 的 updateItem 回到当前页列表（按 extra.id 找，
        // 其次 url/title）；新项没带 col_type/extra 时保留旧的，版式不跳。
        engine.host().onUpdateItem = { id, newItem ->
            val stack = _state.value.stack
            val top = stack.lastOrNull()
            if (top != null) {
                val idx = top.items.indexOfFirst { item ->
                    val extraId = try {
                        org.json.JSONObject(item.extra).optString("id")
                    } catch (_: Throwable) {
                        ""
                    }
                    extraId == id || item.url == id || item.title == id
                }
                if (idx >= 0) {
                    val old = top.items[idx]
                    val merged = old.copy(
                        title = newItem.title.ifEmpty { old.title },
                        pic = newItem.pic.ifEmpty { old.pic },
                        url = newItem.url.ifEmpty { old.url },
                    )
                    val items = top.items.toMutableList()
                    items[idx] = merged
                    _state.value = _state.value.copy(
                        stack = stack.dropLast(1) + top.copy(items = items),
                    )
                }
            }
        }
    }

    fun reloadCurrent() {
        val top = current() ?: return
        // 2.57：刷新前触发小程序 onRefresh 监听（后台执行，不堵刷新）
        val refreshTitle = top.rule.title
        Thread { engine.host().fireListeners(refreshTitle, "onRefresh") }.start()
        // 2.89：refreshPage 是回到第 1 页重拉（海阔同款），不是重拉当前页码。
        // 之前划到底 loadMore 把 page 涨到 2 以后，点分类 tab 触发刷新，
        // 拉的是第 2 页：tab 行（只在第 1 页输出）没了、内容只剩一截，
        // 看着就像小程序内容比海阔少一大截（汽水音乐就是这么报的）。
        if (top.isSearch) {
            search(top.keyword, replaceTop = true)
        } else {
            updateTop { it.copy(loading = true, error = null, loadingMore = false, hasMore = true) }
            loadHomePage(top.rule, 1, top.level, true)
        }
    }

    override fun onCleared() {
        // 2.57：关页触发小程序 onClose 监听（保存状态/清理），后台执行
        val title = current()?.rule?.title.orEmpty()
        if (title.isNotEmpty()) {
            Thread { engine.host().fireListeners(title, "onClose") }.start()
        }
        engine.destroyTasks()
        super.onCleared()
    }

    private fun current(): MiniAppRunPage? = _state.value.stack.lastOrNull()

    private fun updateTop(transform: (MiniAppRunPage) -> MiniAppRunPage) {
        val stack = _state.value.stack
        if (stack.isEmpty()) return
        _state.value = _state.value.copy(stack = stack.dropLast(1) + transform(stack.last()))
    }

    fun open(ruleJson: String, fallbackName: String, identity: String = "") {
        openedIdentity = identity
        storeName = fallbackName
        val rule = MiniAppRule.fromJson(ruleJson)
        if (rule == null) {
            _state.value = MiniAppRunState(
                stack = listOf(
                    MiniAppRunPage(
                        MiniAppRule(),
                        loading = false,
                        error = "规则解析失败",
                        generation = nextGeneration(),
                    ),
                ),
            )
            return
        }
        if (rule.title.isEmpty()) rule.title = fallbackName
        val page = MiniAppRunPage(
            rule = rule,
            pageTitle = rule.title,
            loading = true,
            generation = nextGeneration(),
        )
        _state.value = MiniAppRunState(stack = listOf(page))
        loadHomePage(rule, 1, 1, true)
    }

    private fun loadHomePage(rule: MiniAppRule, page: Int, level: Int, replaceTop: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val newPage = try {
                val result = engine.loadHome(rule, page)
                when (result) {
                    is MiniAppEngine.PageResult.ListPage -> MiniAppRunPage(
                        rule = rule,
                        items = result.items,
                        pageTitle = result.pageTitle.ifEmpty { rule.title },
                        page = page,
                        loading = false,
                        level = level,
                        generation = nextGeneration(),
                    )
                    is MiniAppEngine.PageResult.Error -> MiniAppRunPage(
                        rule = rule,
                        pageTitle = rule.title,
                        page = page,
                        loading = false,
                        error = result.message,
                        level = level,
                        generation = nextGeneration(),
                    )
                }
            } catch (e: Throwable) {
                MiniAppRunPage(
                    rule = rule,
                    pageTitle = rule.title,
                    page = page,
                    loading = false,
                    error = e.message ?: "加载失败",
                    level = level,
                    generation = nextGeneration(),
                )
            }
            if (replaceTop) {
                updateTop { newPage }
            } else {
                val stack = _state.value.stack
                _state.value = _state.value.copy(stack = stack + newPage)
            }
        }
    }

    /** 2.62：小程序 input 输入框——打字即执行 extra.onChange（input 变量=当前值）。 */
    fun onInputChange(item: MiniAppListItem, value: String) {
        val rule = current()?.rule ?: return
        val onChange = try {
            org.json.JSONObject(item.extra).optString("onChange")
        } catch (_: Throwable) {
            ""
        }
        if (onChange.isEmpty()) return
        Thread {
            try {
                engine.host().evalRuleJs(
                    rule,
                    "var input = '" + com.github.tvbox.osc.miniapp.engine.MiniAppText.escapeJsString(value) + "';\n" + onChange,
                )
            } catch (_: Throwable) {
            }
        }.start()
    }

    fun onSearchTextChange(text: String) {
        _state.value = _state.value.copy(searchText = text)
    }

    fun search(keywordOverride: String? = null, replaceTop: Boolean = false) {
        val page = current() ?: return
        val keyword = (keywordOverride ?: _state.value.searchText).trim()
        if (keyword.isEmpty()) return
        if (page.rule.searchUrl.isEmpty()) return
        val loadingPage = MiniAppRunPage(
            rule = page.rule,
            pageTitle = page.rule.title,
            page = 1,
            loading = true,
            isSearch = true,
            keyword = keyword,
            level = page.level,
            generation = nextGeneration(),
        )
        _state.value = if (replaceTop) {
            _state.value.copy(stack = _state.value.stack.dropLast(1) + loadingPage)
        } else {
            _state.value.copy(stack = _state.value.stack + loadingPage)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val done = try {
                val result = engine.search(page.rule, keyword, 1)
                when (result) {
                    is MiniAppEngine.PageResult.ListPage -> loadingPage.copy(
                        items = result.items,
                        pageTitle = result.pageTitle.ifEmpty { page.rule.title },
                        loading = false,
                    )
                    is MiniAppEngine.PageResult.Error -> loadingPage.copy(
                        loading = false,
                        error = result.message,
                    )
                }
            } catch (e: Throwable) {
                loadingPage.copy(loading = false, error = e.message ?: "搜索失败")
            }
            updateTop { done }
        }
    }

    // 2.92：章节表——点章节进阅读器时，目录用点之前那一页的章节项
    // （episodesOf 过滤掉按钮/tab 等），上下章按 hkep 编码回引擎解析；
    // 认不出章节表就只带当前一章，不猜。
    private fun chapterEpisodes(
        page: MiniAppRunPage,
        item: MiniAppListItem,
    ): Pair<List<MiniAppListItem>, Int> {
        val eps = com.github.tvbox.osc.miniapp.HkSpider.episodesOf(page.items)
        val idx = eps.indexOfFirst { it.url == item.url && it.title == item.title }
        if (idx >= 0) return eps to idx
        // 3.13 海阔小说/漫画自动下一章：episodesOf 只认 text_5 或
        // http/pics/@rule/hiker://page 链接，章节项是别的 col_type
        // （pic_2/text_2 等）或相对链接时整表被滤掉，阅读器只带当前一章，
        // 滑到底没有下一章可接。兜底：同 col_type、标题链接都非空、
        // 非按钮/tab/动作链接的项按原顺序当章节表（点中的那项在表里
        // 才用）；仍认不出才只带当前一章，不猜别的类型混进来。
        val t = item.type.trim().lowercase()
        if (t.isNotEmpty() && !t.contains("button") && !t.contains("tab")) {
            val sameType = page.items.filter {
                it.type.trim().lowercase() == t &&
                    it.title.isNotBlank() && it.url.isNotBlank() &&
                    !it.url.trim().lowercase().let { u ->
                        u.startsWith("toast://") || u.startsWith("copy://") ||
                            u.startsWith("input://") || u.startsWith("confirm://") ||
                            u.startsWith("select://") || u.startsWith("download://") ||
                            u == "hiker://empty"
                    }
            }
            val sameIdx = sameType.indexOfFirst { it.url == item.url && it.title == item.title }
            if (sameIdx >= 0 && sameType.size > 1) return sameType to sameIdx
        }
        return listOf(item) to 0
    }

    // 2.92：只认小说正文页（long_text/rich_text 且整页没有可播集数项），
    // 点章节才进 AVBox 阅读器。其余新页一律推海阔页显示——首页/推荐/
    // 分类/详情/歌单/章节表都不猜、不跳 AVBox 详情。2.91 的猜法
    // （详情规则页、text_5、无海报且可播项过半）把汽水歌单和影视工厂
    // 详情都猜成 AVBox 详情，种子集数再走详情页加载，卡加载/播不了；
    // 2.90 能播正因为没这层猜测，点集/点歌直接进播放器。
    private suspend fun tryOpenReaderText(
        page: MiniAppRunPage,
        item: MiniAppListItem,
        items: List<MiniAppListItem>,
    ): Boolean {
        val texts = items.filter { it.type == "long_text" || it.type == "rich_text" }
            .map { stripHtml(it.content.ifEmpty { it.desc }.ifEmpty { it.title }) }
            .filter { it.isNotEmpty() }
        if (texts.isEmpty()) return false
        if (com.github.tvbox.osc.miniapp.HkSpider.episodesOf(items).isNotEmpty()) return false
        val (episodes, index) = chapterEpisodes(page, item)
        com.github.tvbox.osc.util.DiagLog.log(
            "miniapp-novel-reader: rule=$storeName title=${item.title} chapters=${episodes.size} index=$index",
        )
        _readerEvents.emit(
            MiniAppReaderEvent(
                isComic = false,
                title = stripHtml(item.title).ifEmpty { page.pageTitle },
                pic = item.pic,
                text = texts.joinToString("\n\n"),
                episodes = episodes,
                episodeIndex = index,
            ),
        )
        return true
    }

    fun openItem(item: MiniAppListItem) {
        com.github.tvbox.osc.util.DiagLog.log("miniapp-click: rule=$storeName title=${item.title} type=${item.type} t=${System.currentTimeMillis()}")
        // 2.90：长文本/富文本/分隔线/空白块点按不走链接路由
        // （海阔 long_text/rich_text 点按只翻屏，见 RunScreen）。
        if (item.type in setOf(
                "long_text", "rich_text", "line", "line_blank",
                "blank_block", "big_blank_block", "big_big_blank_block",
            )
        ) return
        val page = current() ?: return
        if (engine.isHeaderFilter(item)) {
            val newRule = engine.applyHeaderFilter(page.rule, item, -1)
            if (newRule != null) {
                updateTop { it.copy(loading = true, error = null) }
                loadHomePage(newRule, 1, page.level, true)
                return
            }
        }
        // 点集先开播放页转圈，解析在后台跑，地址出来再换地址播。
        val t = stripHtml(item.title)
        if (page.isDetail && t.matches(Regex("第\\d+[集话期].*"))) {
            viewModelScope.launch {
                _playEvents.emit(MiniAppPlayEvent("", emptyMap(), item.title, false, item.pic, page.items, page.items.indexOf(item)))
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            handleAction(page, item) {
                engine.actionForItem(page.rule, item, page.level)
            }
        }
    }

    private suspend fun handleAction(
        page: MiniAppRunPage,
        item: MiniAppListItem,
        produce: () -> MiniAppEngine.ItemAction,
    ) {
            try {
                when (val action = produce()) {
                    is MiniAppEngine.ItemAction.OpenList -> {
                        val loadingPage = MiniAppRunPage(
                            rule = action.rule,
                            pageTitle = action.rule.title,
                            loading = true,
                            generation = nextGeneration(),
                            level = page.level + 1,
                            // 海阔思路：详情规则（copyForDetail）自带标记，建页即为详情页，
                            // 不显示搜索框和分页。点影片走的就是这条路。
                            isDetail = action.rule.isDetailPage,
                        )
                        val result = engine.loadHome(action.rule, 1)
                        if (result is MiniAppEngine.PageResult.ListPage &&
                            tryOpenReaderText(page, item, result.items)
                        ) {
                            return
                        }
                        _state.value = _state.value.copy(stack = _state.value.stack + loadingPage)
                        val done = when (result) {
                            is MiniAppEngine.PageResult.ListPage -> loadingPage.copy(
                                items = result.items,
                                pageTitle = result.pageTitle.ifEmpty { action.rule.title },
                                loading = false,
                            )
                            is MiniAppEngine.PageResult.Error -> loadingPage.copy(
                                loading = false,
                                error = result.message,
                            )
                        }
                        updateTop { done }
                    }
                    is MiniAppEngine.ItemAction.OpenPage -> {
                        val routed = engine.routePage(page.rule, action.pageUrl, action.item)
                        if (routed == null) {
                            updateTop { it.copy(error = "找不到页面：" + action.pageUrl) }
                        } else {
                            val loadingPage = MiniAppRunPage(
                                rule = routed,
                                pageTitle = routed.title,
                                loading = true,
                                generation = nextGeneration(),
                                level = page.level,
                                isDetail = routed.isDetailPage,
                            )
                            val result = engine.loadHome(routed, 1)
                            if (result is MiniAppEngine.PageResult.ListPage &&
                                tryOpenReaderText(page, item, result.items)
                            ) {
                                return
                            }
                            _state.value = _state.value.copy(stack = _state.value.stack + loadingPage)
                            val done = when (result) {
                                is MiniAppEngine.PageResult.ListPage -> loadingPage.copy(
                                    items = result.items,
                                    pageTitle = result.pageTitle.ifEmpty { routed.title },
                                    loading = false,
                                )
                                is MiniAppEngine.PageResult.Error -> loadingPage.copy(
                                    loading = false,
                                    error = result.message,
                                )
                            }
                            updateTop { done }
                        }
                    }
                    is MiniAppEngine.ItemAction.OpenItems -> {
                        if (tryOpenReaderText(page, item, action.items)) {
                            return
                        }
                        val newPage = MiniAppRunPage(
                            rule = action.rule,
                            items = action.items,
                            pageTitle = action.pageTitle.ifEmpty { action.rule.title },
                            loading = false,
                            generation = nextGeneration(),
                            level = page.level + 1,
                            isDetail = true,
                        )
                        _state.value = _state.value.copy(stack = _state.value.stack + newPage)
                    }
                    is MiniAppEngine.ItemAction.OpenPics -> {
                        // 2.91：漫画/图片集走 AVBox 漫画阅读器（上下章/目录都在），
                        // 不再是小程序里的竖排图片页。单图时把本页图片一并带上。
                        val urls = if (action.urls.size == 1) {
                            val all = page.items.map { it.url }
                                .filter { isMiniAppImageUrl(it) }
                                .map { clearHikerTags(it) }
                            if (all.size > 1 && action.urls[0] in all) all else action.urls
                        } else {
                            action.urls
                        }
                        val (chapters, chapterIndex) = chapterEpisodes(page, item)
                        _readerEvents.emit(
                            MiniAppReaderEvent(
                                isComic = true,
                                title = stripHtml(item.title).ifEmpty { page.pageTitle },
                                pic = item.pic,
                                images = urls,
                                episodes = chapters,
                                episodeIndex = chapterIndex,
                            ),
                        )
                    }
                    is MiniAppEngine.ItemAction.Play -> {
                        val playUrl = action.url
                        // 防御：播放地址仍是虚拟页则刷新，避免黑屏
                        if (playUrl.isBlank()) {
                            // 2.94 P0：空地址不进播放器，提示后留在海阔页。
                            showToast("取链失败：地址为空，留在当前页重试")
                        } else if (playUrl.startsWith("hiker://empty") && !playUrl.contains("@rule=")) {
                            reloadCurrent()
                        } else if (playUrl.startsWith("toast://")) {
                            updateTop { it.copy(error = playUrl.removePrefix("toast://")) }
                        } else {
                            _playEvents.emit(
                                MiniAppPlayEvent(
                                    playUrl, action.headers, item.title,
                                    action.isAudio, item.pic,
                                    page.items, page.items.indexOf(item),
                                ),
                            )
                        }
                    }
                    is MiniAppEngine.ItemAction.Refresh -> {
                        reloadCurrent()
                    }
                    is MiniAppEngine.ItemAction.SniffPlay -> {
                        updateTop { it.copy(error = null, loading = false) }
                        _sniffEvents.emit(
                            MiniAppSniffEvent(action.pageUrl, action.headers, item.title, page.items, page.items.indexOf(item)),
                        )
                    }
                    is MiniAppEngine.ItemAction.CopyText -> {
                        val ctx = getApplication<Application>()
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                        cm.setPrimaryClip(
                            android.content.ClipData.newPlainText("miniapp", action.text),
                        )
                        showToast("已复制")
                    }
                    is MiniAppEngine.ItemAction.OpenWeb -> {
                        _webEvents.emit(action.url)
                    }
                    is MiniAppEngine.ItemAction.ShowDialog -> {
                        _state.value = _state.value.copy(
                            dialog = MiniAppDialogState(
                                action.kind, action.title, action.js,
                                action.options, action.defaultValue, item,
                            ),
                        )
                    }
                    is MiniAppEngine.ItemAction.Toast -> {
                        showToast(action.message)
                    }
                    is MiniAppEngine.ItemAction.Nothing -> {
                        showToast(action.reason)
                    }
                }
            } catch (e: Throwable) {
                updateTop { it.copy(loading = false, error = e.message ?: "打开失败") }
            }
    }

    fun confirmDialog(input: String) {
        val dialog = _state.value.dialog ?: return
        _state.value = _state.value.copy(dialog = null)
        val page = current() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            handleAction(page, dialog.item) {
                engine.actionForDialogJs(page.rule, dialog.item, dialog.js, input, page.level)
            }
        }
    }

    fun dismissDialog() {
        _state.value = _state.value.copy(dialog = null)
    }

    private fun showToast(message: String) {
        if (message.isBlank()) return
        _state.value = _state.value.copy(
            toast = message,
            toastSeq = _state.value.toastSeq + 1,
        )
    }

    fun onFilterChipClick(item: MiniAppListItem, tabIndex: Int) {
        val page = current() ?: return
        if (engine.isHeaderFilter(item)) {
            val newRule = engine.applyHeaderFilter(page.rule, item, tabIndex) ?: return
            updateTop { it.copy(loading = true, error = null) }
            loadHomePage(newRule, 1, page.level, true)
        } else {
            openItem(item)
        }
    }

    // 1.60：无限滚动——划到底部自动加载下一页并追加（去重），不再用底部上一页/下一页。
    // 首页 home() 不按 MY_PAGE 分页时，翻页会返回重复内容，所以追加时按 URL 去重；
    // 某页追加 0 条新内容时 hasMore 置 false，不再加载。详情页不加载更多。
    fun loadMore() {
        val page = current() ?: return
        if (page.loading || page.loadingMore || !page.hasMore || page.isDetail) return
        val next = page.page + 1
        updateTop { it.copy(loadingMore = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                if (page.isSearch) {
                    engine.search(page.rule, page.keyword, next)
                } else {
                    engine.loadHome(page.rule, next)
                }
            } catch (e: Throwable) {
                null
            }
            when (result) {
                is MiniAppEngine.PageResult.ListPage -> {
                    val freshItems = result.items
                    updateTop { cur ->
                        // 2.89：去重按 url+标题——同 url 不同标题的条目
                        // （分类按钮、歌单入口常共用一个虚拟 url）之前被整批丢掉。
                        fun keyOf(item: MiniAppListItem) = item.url + "\n" + item.title
                        val existing = cur.items.map { keyOf(it) }.toSet()
                        val fresh = freshItems.filter { keyOf(it) !in existing }
                        cur.copy(
                            items = cur.items + fresh,
                            pageTitle = result.pageTitle.ifEmpty { cur.rule.title },
                            // 没有新内容就别涨页码，免得刷新/重试的页码越跑越偏。
                            page = if (fresh.isNotEmpty()) next else cur.page,
                            loadingMore = false,
                            hasMore = fresh.isNotEmpty(),
                        )
                    }
                }
                else -> updateTop { it.copy(loadingMore = false) }
            }
        }
    }

    fun nextPage() {
        loadMore()
    }

    fun prevPage() {
        val page = current() ?: return
        if (page.loading || page.loadingMore || page.page <= 1) return
        val prev = page.page - 1
        updateTop { it.copy(loading = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val done = try {
                val result = if (page.isSearch) {
                    engine.search(page.rule, page.keyword, prev)
                } else {
                    engine.loadHome(page.rule, prev)
                }
                when (result) {
                    is MiniAppEngine.PageResult.ListPage -> page.copy(
                        items = result.items,
                        pageTitle = result.pageTitle.ifEmpty { page.rule.title },
                        page = prev,
                        loading = false,
                        error = null,
                    )
                    is MiniAppEngine.PageResult.Error -> page.copy(
                        loading = false,
                        error = result.message,
                    )
                }
            } catch (e: Throwable) {
                page.copy(loading = false, error = e.message ?: "加载失败")
            }
            updateTop { done }
        }
    }

    fun retry() {
        val page = current() ?: return
        if (page.loading) return
        updateTop { it.copy(loading = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val done = try {
                val result = if (page.isSearch) {
                    engine.search(page.rule, page.keyword, page.page)
                } else {
                    engine.loadHome(page.rule, page.page)
                }
                when (result) {
                    is MiniAppEngine.PageResult.ListPage -> page.copy(
                        items = result.items,
                        pageTitle = result.pageTitle.ifEmpty { page.rule.title },
                        page = page.page,
                        loading = false,
                        error = null,
                    )
                    is MiniAppEngine.PageResult.Error -> page.copy(
                        loading = false,
                        error = result.message,
                    )
                }
            } catch (e: Throwable) {
                page.copy(loading = false, error = e.message ?: "加载失败")
            }
            updateTop { done }
        }
    }

    fun back(): Boolean {
        val stack = _state.value.stack
        if (stack.size <= 1) return false
        _state.value = _state.value.copy(stack = stack.dropLast(1))
        return true
    }
}
