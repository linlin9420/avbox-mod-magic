package com.github.tvbox.osc.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.catvod.crawler.JsLoader
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.net.SearchHelper
import com.github.tvbox.osc.net.SearchSettings
import com.github.tvbox.osc.reading.T2S
import com.github.tvbox.osc.sourcedata.SearchRetry
import com.github.tvbox.osc.sourcedata.SourceViewModel
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.UA
import com.github.tvbox.osc.util.net.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class SearchViewModel : ViewModel() {

    enum class ResultState { Pending, Done }

    data class SourceResult(
        val sourceKey: String,
        val sourceName: String,
        val state: ResultState,
        val videos: List<Movie.Video>,
        val arrivedAt: Int = Int.MAX_VALUE,
        val page: Int = 1,
        val firstPageSize: Int = 0,
        val loadingNext: Boolean = false,
        val hasMore: Boolean = false,
    )

    val results = MutableStateFlow<List<SourceResult>>(emptyList())
    val running = MutableStateFlow(false)

    /** 搜索进度（照搬夫子 SearchProgress）：已完成站数 / 本站总数。 */
    data class SearchProgress(val current: Int, val total: Int, val finished: Boolean) {
        companion object {
            fun start(total: Int): SearchProgress {
                val t = total.coerceAtLeast(0)
                return SearchProgress(0, t, t == 0)
            }

            fun of(current: Int, total: Int): SearchProgress {
                val t = total.coerceAtLeast(0)
                val c = current.coerceIn(0, t)
                return SearchProgress(c, t, c >= t)
            }
        }
    }

    val searchProgress = MutableStateFlow(SearchProgress.start(0))
    val searchedTitle = MutableStateFlow("")
    val exactMatch = MutableStateFlow(false)
    val sitesEmpty = MutableStateFlow(false)

    val hotSearch = MutableStateFlow<List<String>>(emptyList())

    val suggest = MutableStateFlow<List<String>>(emptyList())

    private var suggestJob: Job? = null

    private var token = 0
    private var arriveSeq = 0
    private var semaphorePermits = KV.get(HawkConfig.SEARCH_THREADS, HawkConfig.SEARCH_THREADS_DEFAULT)
    private var semaphore = Semaphore(semaphorePermits)
    private val pendingSources = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Unit>>()
    private val nextPagePending = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Unit>>()
    private val scope = viewModelScope

    companion object {
        private val SEARCH_SEQ = java.util.concurrent.atomic.AtomicInteger(0)

        // 单站超时写死 30 秒（同步昏黄 SEARCH_TIMEOUT_MS）

        private const val SEARCH_TIMEOUT_MS = 30_000L

        private const val DOUBAN_HOT_URL =
            "https://movie.douban.com/j/new_search_subjects?sort=U&range=0,10&tags=&playable=1&start=0&year_range="

        private const val HOT_SEARCH_LIMIT = 20

        private const val SUGGEST_URL = "https://suggest.video.iqiyi.com/?if=mobile&key="

        private const val SUGGEST_LIMIT = 20

        @Volatile
        var checkedSources: HashMap<String, String>? = null
            private set

        @Volatile
        private var checkedSourcesApiUrl: String? = null

        @JvmStatic
        fun clearCheckedSources() {
            checkedSources = null
            checkedSourcesApiUrl = null
        }

        @JvmStatic
        fun loadCheckedSources() {
            val selection = SearchSettings.currentSelection()
            if (selection != null) {
                checkedSources = HashMap<String, String>().apply { selection.forEach { put(it, "1") } }
                checkedSourcesApiUrl = KV.get(HawkConfig.API_URL, "")
                return
            }
            val all = SearchHelper.getSources()
            if (all.isEmpty()) {
                checkedSources = null
                checkedSourcesApiUrl = null
                return
            }
            checkedSources = all
            checkedSourcesApiUrl = KV.get(HawkConfig.API_URL, "")
        }

        @JvmStatic
        fun isCheckedSourcesStale(): Boolean {
            if (checkedSources == null) return true
            if (checkedSourcesApiUrl != KV.get(HawkConfig.API_URL, "")) return true
            return SearchHelper.isSelectionStale(checkedSources)
        }
    }

    init {
        org.greenrobot.eventbus.EventBus.getDefault().register(this)
        fetchHotSearch()
    }

    override fun onCleared() {
        org.greenrobot.eventbus.EventBus.getDefault().unregister(this)
        try {
            searchCaller.cancelSearch()
        } catch (ignored: Throwable) {
            LOG.d("SearchViewModel", "cancel search requests failed")
        }
    }

    private fun fetchHotSearch() {
        scope.launch(Dispatchers.IO) {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                .format(java.util.Date())
            val cached = KV.get(HawkConfig.HOME_HOT, "")
            if (KV.get(HawkConfig.HOME_HOT_DAY, "") == today && cached.isNotEmpty()) {
                hotSearch.value = parseHotTitles(cached)
                return@launch
            }
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            try {
                val body = Http.get(DOUBAN_HOT_URL + year + "," + year) {
                    headers("User-Agent", UA.random())
                }
                if (body.isNotEmpty()) {
                    KV.put(HawkConfig.HOME_HOT, body)
                    KV.put(HawkConfig.HOME_HOT_DAY, today)
                }
                hotSearch.value = parseHotTitles(body)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                hotSearch.value = parseHotTitles(KV.get(HawkConfig.HOME_HOT, ""))
            }
        }
    }

    private fun parseHotTitles(json: String): List<String> = try {
        val arr = org.json.JSONObject(json).optJSONArray("data") ?: return emptyList()
        (0 until minOf(arr.length(), HOT_SEARCH_LIMIT))
            .mapNotNull { arr.optJSONObject(it)?.optString("title")?.takeIf { t -> t.isNotEmpty() } }
    } catch (_: Throwable) {
        emptyList()
    }

    fun fetchSuggest(text: String) {
        suggestJob?.cancel()
        suggestJob = scope.launch {
            try {
                val body = Http.get(SUGGEST_URL + java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20"))
                suggest.value = withContext(Dispatchers.IO) { parseSuggest(body) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun clearSuggest() {
        suggestJob?.cancel()
        suggest.value = emptyList()
    }

    private fun parseSuggest(json: String): List<String> = try {
        val arr = org.json.JSONObject(json).optJSONArray("data") ?: return emptyList()
        (0 until minOf(arr.length(), SUGGEST_LIMIT)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name")
            val title = o.optString("title")
            when {
                name.isNotEmpty() -> name
                title.isNotEmpty() -> title
                else -> null
            }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    fun search(title: String) {
        var t = title.trim()
        if (t.isEmpty()) return
        // 繁体关键词转简再搜（AVBox 自加：昏黄视频搜不转，只音乐/弹幕转；默认开，设置可关）
        if (SearchSettings.isKeywordT2sEnabled()) {
            t = T2S.convert(t)
        }
        val configured = KV.get(HawkConfig.SEARCH_THREADS, HawkConfig.SEARCH_THREADS_DEFAULT)
        if (configured != semaphorePermits) {
            semaphorePermits = configured
            semaphore = Semaphore(semaphorePermits)
        }
        token += 1
        val myToken = token
        val tokenStr = myToken.toString()
        searchedTitle.value = t
        exactMatch.value = SearchSettings.isExactMatchEnabled()
        HistoryHelper.setSearchHistory(title.trim())
        clearSuggest()
        try {
            JsLoader.stopAll()
        } catch (ignored: Throwable) {
            LOG.d("SearchViewModel", "JsLoader.stopAll failed, continue new search")
        }
        try {
            searchCaller.cancelSearch()
        } catch (ignored: Throwable) {
            LOG.d("SearchViewModel", "cancel previous search requests failed")
        }
        for (entry in pendingSources) {
            entry.value.complete(Unit)
        }
        pendingSources.clear()
        for (entry in nextPagePending) {
            entry.value.complete(Unit)
        }
        nextPagePending.clear()
        val home = ApiConfig.get().getHomeSourceBean()
        val checked = checkedSources
        // 可搜 + 勾选范围；只首页源置顶（同步昏黄）
        val sources = ApiConfig.get().getSourceBeanList()
            .filter { it.isSearchable() && (checked == null || checked.containsKey(it.key)) }
            .sortedBy { it.key != home.key }
        arriveSeq = 0
        results.value = sources.map { SourceResult(it.key.orEmpty(), it.name.orEmpty(), ResultState.Pending, emptyList()) }
        sitesEmpty.value = sources.isEmpty()
        searchProgress.value = SearchProgress.start(sources.size)
        if (sources.isEmpty()) {
            running.value = false
            return
        }
        running.value = true
        val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
        scope.launch {
            coroutineScope {
                sources.map { bean ->
                    // 同步昏黄：走通道回调（getSearch + done.await），结果由
                    // onSearchResultEvent 回填；searchDirect 留着不用。
                    // 2.42：首屏长句补搜（照搬 muse SearchRetry）——原词 0 条时换词再试，
                    // 首个非空即停；整轮共用 30 秒预算。
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (myToken != token) return@async
                            val key = bean.key.orEmpty()
                            try {
                                val completed = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                                    val firstWord = SearchRetry.wholeBracket(t).ifEmpty { t }
                                    var word = firstWord
                                    var got = searchOneWord(key, word, tokenStr, myToken)
                                    if (!got && myToken == token) {
                                        val base = if (firstWord != t) firstWord else t
                                        for (w in SearchRetry.candidates(base)) {
                                            if (myToken != token) break
                                            if (searchOneWord(key, w, tokenStr, myToken)) {
                                                word = w
                                                got = true
                                                break
                                            }
                                        }
                                    }
                                    SearchRetry.remember(key, t, if (got && word != t) word else null)
                                    true
                                }
                                // 超时仍无结果：标空，避免该站一直挂 Pending（昏黄是留 Pending）
                                if (completed == null && myToken == token) markSourceDoneEmpty(key)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                if (myToken == token) markSourceDoneEmpty(key)
                            } finally {
                                if (myToken == token) {
                                    val c = doneCount.incrementAndGet()
                                    searchProgress.value = SearchProgress.of(c, sources.size)
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            if (myToken == token) running.value = false
        }
    }

    /**
     * 用一个词向一站发首屏搜索，等通道回调回填后看该站是否有结果。
     * 返回 true = 该站已有非空结果；false = 空结果或本站无该站记录。
     * 每次尝试用自己的 done，复用 pendingSources 的完成信号。
     */
    private suspend fun searchOneWord(sourceKey: String, word: String, tokenStr: String, myToken: Int): Boolean {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        pendingSources[sourceKey] = done
        try {
            searchCaller.getSearch(sourceKey, word, tokenStr)
            done.await()
        } finally {
            pendingSources.remove(sourceKey, done)
        }
        if (myToken != token) return false
        val row = results.value.firstOrNull { it.sourceKey == sourceKey } ?: return false
        return row.state == ResultState.Done && row.videos.isNotEmpty()
    }

    private fun markSourceDoneEmpty(sourceKey: String) {
        if (results.value.none { it.sourceKey == sourceKey }) return
        results.update { current ->
            current.map {
                if (it.sourceKey == sourceKey && it.state == ResultState.Pending) {
                    it.copy(state = ResultState.Done, videos = emptyList(), arrivedAt = arriveSeq++)
                } else {
                    it
                }
            }
        }
    }

@org.greenrobot.eventbus.Subscribe(threadMode = org.greenrobot.eventbus.ThreadMode.MAIN)
    fun onSearchResultEvent(event: com.github.tvbox.osc.event.RefreshEvent) {
        if (event.type != com.github.tvbox.osc.event.RefreshEvent.TYPE_SEARCH_RESULT) return
        val data = event.obj as? AbsXml ?: return
        val myToken = token
        val page = parsePageToken(data.searchToken, myToken)
        if (page == null && data.searchToken != myToken.toString()) return
        val sourceKey = data.sourceKey ?: return
        if (results.value.none { it.sourceKey == sourceKey }) return
        val videos = data.movie?.videoList.orEmpty()
            .filter { !exactMatch.value || SearchSettings.isExactMatch(it.name, searchedTitle.value) }
            .sortedByDescending { it.name?.trim() == searchedTitle.value }
        if (page != null) {
            updateResultPage(sourceKey, page, videos)
            nextPagePending.remove(sourceKey)?.complete(Unit)
        } else {
            pendingSources.remove(sourceKey)?.complete(Unit)
            updateResult(sourceKey, videos)
        }
    }

    private fun updateResult(sourceKey: String, videos: List<Movie.Video>) {
        // 直通路径在 IO 线程上并发更新 results，用 update 做原子 CAS，避免读-改-写丢更新。
        results.update { current ->
            current.map {
                if (it.sourceKey == sourceKey) {
                    SourceResult(sourceKey, it.sourceName, ResultState.Done, videos, ++arriveSeq, 1, videos.size, false, videos.isNotEmpty())
                } else {
                    it
                }
            }
        }
    }

    private fun parsePageToken(searchToken: String?, myToken: Int): Int? {
        if (searchToken == null) return null
        val parts = searchToken.split(":")
        if (parts.size != 3) return null
        if (parts[0] != myToken.toString()) return null
        if (parts[1] != "page") return null
        val page = parts[2].toIntOrNull() ?: return null
        if (page < 2) return null
        return page
    }

    private fun pageToken(myToken: Int, page: Int): String {
        return "$myToken:page:$page"
    }

    private fun videoKey(sourceKey: String, video: Movie.Video): String {
        val id = video.id?.trim()
        if (!id.isNullOrEmpty()) return sourceKey + "|" + id
        return sourceKey + "|" + (video.name?.trim().orEmpty()) + "|" + (video.pic?.trim().orEmpty())
    }

    fun loadNextPages(selectedSource: String?) {
        if (selectedSource == null) {
            return
        }
        loadNextPage(selectedSource)
    }

    fun loadNextPage(sourceKey: String) {
        val current = results.value.firstOrNull { it.sourceKey == sourceKey } ?: return
        if (current.state != ResultState.Done) return
        if (!current.hasMore || current.loadingNext) return
        val title = searchedTitle.value
        if (title.isEmpty()) return
        val myToken = token
        val nextPage = current.page + 1
        // 翻页沿用第 1 页出结果的那个词（补搜获胜词 / 括号内词 / 原词）
        val word = SearchRetry.wordFor(sourceKey, title)
        results.update { list ->
            list.map {
                if (it.sourceKey == sourceKey) it.copy(loadingNext = true) else it
            }
        }
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        nextPagePending[sourceKey] = done
        scope.launch {
            try {
                withTimeoutOrNull(SearchSettings.searchTimeoutMs()) {
                    searchCaller.getSearchPage(sourceKey, word, pageToken(myToken, nextPage), nextPage)
                    done.await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                nextPagePending.remove(sourceKey, done)
            }
            if (myToken != token) return@launch
            val now = results.value.firstOrNull { it.sourceKey == sourceKey } ?: return@launch
            if (now.loadingNext && now.page == current.page) {
                results.update { list ->
                    list.map {
                        if (it.sourceKey == sourceKey) it.copy(loadingNext = false) else it
                    }
                }
            }
        }
    }

    private fun updateResultPage(sourceKey: String, page: Int, videos: List<Movie.Video>) {
        val current = results.value.firstOrNull { it.sourceKey == sourceKey } ?: return
        if (current.state != ResultState.Done) return
        if (page != current.page + 1) return
        if (videos.isEmpty()) {
            results.update { list ->
                list.map {
                    if (it.sourceKey == sourceKey) it.copy(loadingNext = false, hasMore = false) else it
                }
            }
            return
        }
        val existingKeys = current.videos.map { videoKey(sourceKey, it) }.toHashSet()
        val fresh = videos.filter { videoKey(sourceKey, it) !in existingKeys }
        if (fresh.isEmpty()) {
            results.update { list ->
                list.map {
                    if (it.sourceKey == sourceKey) it.copy(loadingNext = false, hasMore = false) else it
                }
            }
            return
        }
        val shortPage = current.firstPageSize >= 2 && videos.size < current.firstPageSize / 2
        results.update { list ->
            list.map {
                if (it.sourceKey == sourceKey) {
                    it.copy(videos = it.videos + fresh, page = page, loadingNext = false, hasMore = !shortPage)
                } else {
                    it
                }
            }
        }
    }

    private val searchCaller = SourceViewModel()
}
