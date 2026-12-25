package com.github.tvbox.osc.ui.activity
import com.github.tvbox.osc.music.FloatLyric
import com.github.tvbox.osc.music.MusicLyricOffset
import com.github.tvbox.osc.music.MusicRepository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.ui.components.ControlEditHost
import com.github.tvbox.osc.ui.components.SheetHostScaffold
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.data.AppGraph
import com.github.tvbox.osc.data.EpisodeTotals
import com.github.tvbox.osc.data.HistoryWriter
import com.github.tvbox.osc.data.WatchProgressStore
import com.github.tvbox.osc.dlna.CastVideo
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.KernelDecision
import com.github.tvbox.osc.player.KernelReusePolicy
import com.github.tvbox.osc.player.MyVideoView
import com.github.tvbox.osc.player.PlaybackController
import com.github.tvbox.osc.player.PlaybackEngine
import com.github.tvbox.osc.player.PlaybackHostApi
import com.github.tvbox.osc.player.PlaybackPage
import com.github.tvbox.osc.player.PlaybackService
import com.github.tvbox.osc.player.PlaybackSession
import com.github.tvbox.osc.player.PlaybackViewBridge
import com.github.tvbox.osc.player.PlayerHelper
import com.github.tvbox.osc.player.state.CastSheetState
import com.github.tvbox.osc.player.state.PlayState
import com.github.tvbox.osc.ui.music.MusicLrc
import com.github.tvbox.osc.ui.music.MusicPlayMode
import com.github.tvbox.osc.ui.music.MusicPlayerScreen
import com.github.tvbox.osc.ui.music.MusicPlayerState
import com.github.tvbox.osc.ui.player.PlayerTipBridge
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import com.github.tvbox.osc.ui.theme.enableTransparentEdgeToEdge
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MusicSettings
import com.github.tvbox.osc.util.PermissionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.github.tvbox.osc.player.host.EngineTextureRenderViewFactory

private const val POSITION_TICK_MS = 400L

/** 单首歌拉歌词最多试几次（三源都空才算一次失败） */
private const val LYRIC_MAX_TRIES = 2

class MusicPlayerActivity : BaseActivity(), PlaybackPage {

    companion object {
        private const val EXTRA_HISTORY_SOURCE_KEY = "historySourceKey"

        fun start(context: Context, historySourceKey: String? = null) {
            context.startActivity(
                Intent(context, MusicPlayerActivity::class.java)
                    .putExtra(EXTRA_HISTORY_SOURCE_KEY, historySourceKey),
            )
        }
    }

    private lateinit var engine: PlaybackEngine
    private lateinit var controller: PlaybackController
    private lateinit var player: MyVideoView
    private lateinit var renderSlot: FrameLayout
    private lateinit var bridge: MusicPageBridge
    private lateinit var host: MusicHost

    private val ui = MusicPlayerState()
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /**
     * 视频 vod（py 歌 / 纯音频视频内容才有）。
     * 2.39 音乐直接起播没有 VodInfo，队列与当前歌从 MusicSession 读，
     * 这个字段在音乐模式下是 null。
     */
    private var vod: VodInfo? = null

    /** 2.39：当前是不是音乐直接起播（洛雪音乐），不是则走视频 vod 链路 */
    private var musicDirect: Boolean = false
    private var sourceKey = ""
    private var historySourceKey = ""
    private var ready = false
    private var lifecyclePaused = false
    private var lyricSource: String? = null
    private var lyricJob: Job? = null

    /**
     * 每首歌尝试拉歌词的次数。
     *
     * 三源串行失败（网络抖动/歌词库没收录）时不能永久放弃，
     * 但也不能每个 position tick 都重打一遍，所以限 2 次。
     */
    private val lyricTries = HashMap<String, Int>()

    override fun shouldRefreshAutoSize(): Boolean = true

    override fun hideSysBar() {}

    override fun init() {
        engine = PlaybackService.engine(this)
        controller = engine.controller()
        player = engine.player()
        musicDirect = controller.isMusicDirect()
        // 2.43：点歌第一次进播放页时取链还没回来，directSong 还是 null，
        // isMusicDirect() 是 false，走到视频分支又没 vod 就直接 finish，
        // 看起来就是点了没反应、要点第二次才进得去；这时只要 MusicSession
        // 里有当前歌，就按音乐直接起播走。
        if (!musicDirect && controller.vod() == null &&
            com.github.tvbox.osc.music.MusicSession.current.value != null
        ) {
            musicDirect = true
        }
        if (musicDirect) {
            // 音乐直接起播：没有 VodInfo，队列在 MusicSession 里。
            if (com.github.tvbox.osc.music.MusicSession.current.value == null) {
                finish()
                return
            }
            sourceKey = com.github.tvbox.osc.music.MusicSession.MUSIC_SOURCE_KEY
            historySourceKey = intent?.getStringExtra(EXTRA_HISTORY_SOURCE_KEY)
                ?.takeIf { it.isNotEmpty() }
                ?: sourceKey
        } else {
            val v = controller.vod() ?: run {
                finish()
                return
            }
            vod = v
            sourceKey = controller.sourceKey().orEmpty()
            historySourceKey = intent?.getStringExtra(EXTRA_HISTORY_SOURCE_KEY)
                ?.takeIf { it.isNotEmpty() }
                ?: sourceKey
        }
        enableTransparentEdgeToEdge()
        renderSlot = FrameLayout(this)
        addContentView(renderSlot, ViewGroup.LayoutParams(1, 1))
        bridge = MusicPageBridge(this, engine.headlessBridge())
        host = MusicHost()
        engine.attach(this)
        scope.launch(Dispatchers.Main.immediate) {
            player.playStateFlow.collect { playState -> onPlayStateChanged(playState) }
        }
        findViewById<ComposeView>(R.id.compose_view).setContent {
            AVBoxTheme {
                SheetHostScaffold {
                    MusicPlayerScreen(
                        state = ui,
                        onBack = { finish() },
                        onTogglePlay = { togglePlay() },
                        onPrevious = { host.playPrevious() },
                        onNext = { host.playNext(false) },
                        onSeek = { seekTo(it) },
                        onSelectQueue = { playAt(it, false) },
                        onCyclePlayMode = { cyclePlayMode() },
                        onToggleCollect = { toggleCollect() },
                        onCast = { showCast() },
                        onSelectQuality = { quality -> switchQuality(quality) },
                        onReloadLyric = { reloadLyric() },
                    )
                    // 3.07 第二阶段 C-edit：长按编辑弹窗宿主（音乐页根部）。
                    ControlEditHost()
                }
            }
        }
        ui.playMode = MusicPlayMode.of(MusicSettings.playMode())
        // 音乐模式收藏走本地「我喜欢」（refreshMeta 里读），不查影视收藏库。
        if (!musicDirect) {
            scope.launch {
                val v = vod ?: return@launch
                val isCollected = try {
                    withContext(Dispatchers.IO) { AppGraph.collectRepository.isVodCollect(sourceKey, v.id) }
                } catch (th: Throwable) {
                    LOG.e("MusicPlayerActivity", "collect state read failed: " + th, th)
                    false
                }
                ui.collected = isCollected
            }
        }
        refreshMeta()
        syncLyric()
        controller.setMusicAudioOnly(true)
        ready = true
        main.post(positionTick)
    }

    override fun renderSlot(): ViewGroup = renderSlot

    override fun viewBridge(): PlaybackViewBridge = bridge

    override fun isAudioOnlyPage(): Boolean = true

    override fun onServiceStopped() {
        main.removeCallbacksAndMessages(null)
        PlayerTipBridge.hide()
    }

    override fun onResume() {
        super.onResume()
        if (!ready) return
        LOG.i("echo-music page onResume lifecyclePaused=$lifecyclePaused playing=${player.isPlaying} audioOnly=${controller.isConfirmedAudioOnly()}")
        controller.setMusicAudioOnly(true)
        host.hostResume()
        main.removeCallbacks(positionTick)
        main.post(positionTick)
    }

    override fun onPause() {
        if (ready) {
            LOG.i("echo-music page onPause lifecyclePaused=$lifecyclePaused playing=${player.isPlaying} audioOnly=${controller.isConfirmedAudioOnly()}")
            host.hostPause()
            main.removeCallbacks(positionTick)
        }
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        scope.cancel()
        lyricJob = null
        if (ready) {
            PlayerTipBridge.hide()
            syncHistory()
            controller.setMusicAudioOnly(false)
            // 2026-12-06：音乐退出大播放器只退界面、不停歌。detach 会暂停 +
            // 停播 + 清会话（那是视频“退出就停播”的规矩），音乐走
            // detachForHandover 保持播放，前台服务和通知继续，底下小栏
            // 点“打开”可回来。视频页仍走 detach，不动。
            engine.detachForHandover(this)
        }
        super.onDestroy()
    }

    private val positionTick = object : Runnable {
        override fun run() {
            ui.positionMs = player.currentPosition.coerceAtLeast(0L)
            ui.durationMs = player.duration.coerceAtLeast(0L)
            val state = player.playState
            ui.buffering = state == PlayState.PREPARING || state == PlayState.BUFFERING
            ui.playing = player.isPlaying
            main.postDelayed(this, POSITION_TICK_MS)
        }
    }

    private fun onPlayStateChanged(playState: PlayState) {
        when (playState) {
            PlayState.PREPARING, PlayState.BUFFERING -> ui.buffering = true
            PlayState.PREPARED, PlayState.BUFFERED -> ui.buffering = false
            PlayState.PLAYING -> {
                ui.buffering = false
                ui.playing = true
            }
            PlayState.PAUSED -> {
                ui.buffering = false
                ui.playing = false
            }
            PlayState.COMPLETED -> {
                ui.buffering = false
                ui.playing = false
                onSongCompleted()
            }
            PlayState.ERROR -> {
                ui.buffering = false
                ui.playing = false
            }
            PlayState.IDLE, PlayState.START_ABORT -> {}
        }
        ui.durationMs = player.duration.coerceAtLeast(0L)
        if (playState == PlayState.PREPARING
            || playState == PlayState.PREPARED
            || playState == PlayState.PLAYING
        ) {
            refreshMeta()
            syncLyric()
        }
    }

    private fun togglePlay() {
        if (player.isPlaying) player.pause() else player.start()
        ui.playing = player.isPlaying
        controller.updateMusicSession()
    }

    private fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
        player.saveCurrentProgress()
        ui.positionMs = positionMs.coerceAtLeast(0L)
        controller.updateMusicSession()
    }

    /** 当前队列里各首歌的显示名（音乐模式从 MusicSession 读，视频模式从 vod 读） */
    private fun queueList(): List<String> =
        if (musicDirect) {
            com.github.tvbox.osc.music.MusicSession.queue.value.map {
                com.github.tvbox.osc.music.MusicSession.queueName(it)
            }
        } else {
            vod?.seriesMap?.get(vod?.playFlag)?.map { it.name.orEmpty() }.orEmpty()
        }

    /** 当前是队列第几首 */
    private fun currentQueueIndex(): Int =
        if (musicDirect) com.github.tvbox.osc.music.MusicSession.currentIndex.value
        else vod?.playIndex ?: 0

    private fun playAt(index: Int, removeProgress: Boolean) {
        if (musicDirect) {
            val size = com.github.tvbox.osc.music.MusicSession.queue.value.size
            if (index < 0 || index >= size || index == currentQueueIndex()) return
            com.github.tvbox.osc.music.MusicSession.playSongAt(this, index, removeProgress)
            ui.queueIndex = index
            refreshMeta()
            syncHistory()
            return
        }
        val v = vod ?: return
        val list = v.seriesMap?.get(v.playFlag).orEmpty()
        if (index < 0 || index >= list.size || index == v.playIndex) return
        controller.beginSwitchPlayback()
        if (removeProgress) {
            controller.progressKey()?.let { WatchProgressStore.clear(controller.progressOwner(), it, discard = true) }
        }
        v.playIndex = index
        list.forEachIndexed { i, series -> series.selected = i == index }
        controller.clearTriedLines()
        controller.setReusePlayerOnSwitch(true)
        engine.play(false)
        ui.queueIndex = index
        refreshMeta()
        syncHistory()
    }

    private fun syncHistory() {
        if (musicDirect) {
            val song = com.github.tvbox.osc.music.MusicSession.current.value ?: return
            val index = com.github.tvbox.osc.music.MusicSession.currentIndex.value
            val record = historyVodFor(song, index)
            EpisodeTotals.putFromVod(record)
            HistoryWriter.write(historySourceKey, record)
            return
        }
        val v = vod ?: return
        v.playNote = queueList().getOrNull(v.playIndex).orEmpty()
        EpisodeTotals.putFromVod(v)
        HistoryWriter.write(historySourceKey, v)
    }

    /**
     * 音乐在记录页里的那条 VodInfo 记录。
     *
     * 只做历史记录结构（记录库本来就不存 seriesMap，只存 id/名/图/序号/进度），
     * 播放不再经过它。字段与旧 buildPlaybackVod 产出的 vod 一致，
     * 所以记录页的显示、集数、进度百分比都不变。
     */
    private fun historyVodFor(
        song: com.github.tvbox.osc.music.MusicSong,
        index: Int,
    ): VodInfo {
        val queue = com.github.tvbox.osc.music.MusicSession.queue.value
        val series = queue.mapIndexed { i, item ->
            VodInfo.VodSeries(
                com.github.tvbox.osc.music.MusicSession.queueName(item),
                "",
            ).also { it.selected = i == index }
        }
        return VodInfo().apply {
            id = "music:" + song.sourceId + ":" + song.platform
            name = song.title
            pic = song.artwork
            type = "音乐"
            playFlag = com.github.tvbox.osc.music.MusicSession.AUDIO_FLAG
            playIndex = index
            playNote = series.getOrNull(index)?.name.orEmpty()
            sourceKey = com.github.tvbox.osc.music.MusicSession.MUSIC_SOURCE_KEY
            seriesFlags = arrayListOf(
                VodInfo.VodSeriesFlag(com.github.tvbox.osc.music.MusicSession.AUDIO_FLAG),
            )
            seriesMap = linkedMapOf(
                com.github.tvbox.osc.music.MusicSession.AUDIO_FLAG to series.toMutableList(),
            )
        }
    }

    private fun onSongCompleted() {
        when (ui.playMode) {
            MusicPlayMode.SINGLE -> replayCurrent()
            MusicPlayMode.LIST -> {
                val list = queueList()
                if (list.isEmpty()) return
                val cur = currentQueueIndex()
                val next = (cur + 1) % list.size
                if (next == cur) replayCurrent() else playAt(next, true)
            }
            MusicPlayMode.ORDER -> playAt(currentQueueIndex() + 1, true)
            MusicPlayMode.SHUFFLE -> {
                val list = queueList()
                if (list.isEmpty()) return
                val cur = currentQueueIndex()
                if (list.size == 1) {
                    replayCurrent()
                } else {
                    var r = kotlin.random.Random.nextInt(list.size)
                    if (r == cur) r = (r + 1) % list.size
                    playAt(r, true)
                }
            }
        }
    }

    private fun replayCurrent() {
        if (musicDirect) {
            com.github.tvbox.osc.music.MusicSession.replayCurrentDirect(this)
            return
        }
        controller.beginSwitchPlayback()
        controller.progressKey()?.let { WatchProgressStore.clear(controller.progressOwner(), it, discard = true) }
        controller.clearTriedLines()
        controller.setReusePlayerOnSwitch(true)
        engine.play(true)
    }

    private fun cyclePlayMode() {
        val mode = ui.playMode.toggled()
        ui.playMode = mode
        MusicSettings.setPlayMode(mode.name)
    }

    /**
     * 切音质：记档位 → 重播当前这首。
     *
     * 2.39：replayCurrent 走 MusicSession 直接重取链（带新档位），位置也保留。
     */
    private fun switchQuality(quality: String) {
        val song = musicSongForLyric() ?: return
        if (quality == ui.quality) return
        com.github.tvbox.osc.music.MusicSession.setQualityOverride(song, quality)
        ui.quality = quality
        LOG.i("echo-music switch quality -> " + quality)
        replayCurrent()
    }

    private fun toggleCollect() {
        // 音乐模式：收藏写本地「我喜欢」，不写影视收藏库
        val song = musicSongForLyric()
        if (song != null) {
            val nowLiked = com.github.tvbox.osc.music.MusicSession.toggleLiked(song)
            ui.collected = nowLiked
            Toast.makeText(
                this,
                if (nowLiked) "已收藏到我喜欢" else "已取消收藏",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val key = sourceKey
        val v = vod ?: return
        if (ui.collected) {
            scope.launch(Dispatchers.IO) {
                try {
                    AppGraph.collectRepository.deleteVodCollect(key, v)
                } catch (th: Throwable) {
                    LOG.e("MusicPlayerActivity", "collect delete failed: " + th, th)
                }
            }
            ui.collected = false
        } else {
            scope.launch(Dispatchers.IO) {
                try {
                    AppGraph.collectRepository.insertVodCollect(key, v)
                } catch (th: Throwable) {
                    LOG.e("MusicPlayerActivity", "collect insert failed: " + th, th)
                }
            }
            ui.collected = true
        }
    }

    private fun showCast() {
        val url = controller.webPlayUrl()
        if (url.isNullOrEmpty()) {
            Toast.makeText(this, getString(R.string.toast_no_cast_url), Toast.LENGTH_SHORT).show()
            return
        }
        val title = listOf(ui.title, ui.subtitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "TVBox" }
        val headers = controller.webHeaderMap()?.let { HashMap(it) }
        ui.castSheet = CastSheetState(
            CastVideo(
                controller.getCastUrl(url) ?: url,
                title,
                headers,
                player.currentPosition.coerceAtLeast(0L),
            ),
            onCastSuccess = {
                player.pause()
                controller.updateMusicSession()
            },
        )
    }

    private fun refreshMeta() {
        // 2.39 音乐直接起播：没有 VodInfo，元数据直接从队列里的当前歌读。
        val directSong = musicSongForLyric()
        if (musicDirect && directSong != null) {
            val index = com.github.tvbox.osc.music.MusicSession.currentIndex.value
            ui.title = directSong.title
            ui.subtitle = directSong.artist
            ui.sourceName = directSong.sourceName.ifBlank { directSong.platform.uppercase() }
            ui.artwork = directSong.artwork.ifBlank { controller.playArtwork().orEmpty() }
            ui.queue = queueList()
            ui.queueIndex = index
            // 与旧 vod.id（music:<sourceId>:<platform>）同式，波形种子不变
            ui.waveSeed = ("music:" + directSong.sourceId + ":" + directSong.platform + "#" + index).hashCode()
            ui.musicMode = true
            ui.qualityOptions = com.github.tvbox.osc.music.MusicQuality
                .preferOrder(directSong.qualities, directSong.platform)
            ui.collected = com.github.tvbox.osc.music.MusicSession.isLiked(directSong)
            // 初始音质：用户覆盖 > 全局首选（wencore rank 选档）> 上次实际取到 > 最高档
            ui.quality = com.github.tvbox.osc.music.MusicSession.qualityFor(directSong)
                ?.takeIf { it.isNotBlank() }
                ?: com.github.tvbox.osc.music.WencoreMusicBridge.pickQuality(
                    com.github.tvbox.osc.music.WencoreMusicBridge.preferredQuality,
                    ui.qualityOptions,
                )
                ?: com.github.tvbox.osc.music.MusicSession.resolvedQuality.value
                    .takeIf { it.isNotBlank() }
                // 2.37：默认显示 320k（与取链默认档位一致），SQ 只在用户手动选时才出现
                ?: com.github.tvbox.osc.music.MusicQuality.defaultOrder(directSong.qualities, directSong.platform)
                    .firstOrNull()
                ?: ui.qualityOptions.firstOrNull().orEmpty()
            LOG.i(
                "echo-music meta [" + directSong.title + "] qualities=" +
                    ui.qualityOptions.joinToString("/") + " liked=" + ui.collected,
            )
            // 2.92 歌词按歌校准：平台+id 进 state，主界面与悬浮窗用同一把 key
            ui.musicPlatform = directSong.platform
            ui.musicId = directSong.id
            ui.lyricSearchTitle = directSong.title
            ui.lyricSearchArtist = directSong.artist
            return
        }
        val v = vod ?: return
        val series = v.seriesMap?.get(v.playFlag)?.getOrNull(v.playIndex)
        val title = v.name.orEmpty().ifBlank { getString(R.string.music_default_name) }
        val sourceName = ApiConfig.get().getSource(sourceKey)?.name.orEmpty()
        ui.title = title
        ui.subtitle = series?.name?.takeIf { it.isNotBlank() }.orEmpty()
        ui.sourceName = sourceName
        ui.artwork = listOfNotNull(
            controller.currentArtwork()?.takeIf { it.isNotBlank() },
            controller.playArtwork()?.takeIf { it.isNotBlank() },
            v.pic?.takeIf { it.isNotBlank() },
        ).firstOrNull().orEmpty()
        ui.queue = queueList()
        ui.queueIndex = v.playIndex
        ui.waveSeed = (v.id.orEmpty() + "#" + v.playIndex).hashCode()
        ui.musicMode = false
        // 2.92 歌词按歌校准：平台+id 进 state，主界面与悬浮窗用同一把 key；py 的歌也算上
        val lyricSong = pySongForLyric()
        ui.musicPlatform = lyricSong?.platform.orEmpty()
        ui.musicId = lyricSong?.id.orEmpty()
        // 2.97 搜歌词预填用解析后的歌名/歌手——py 歌的 ui.title/ui.subtitle 是 vod.name/series.name（歌手/歌名-专辑），直接当歌名歌手会填错
        ui.lyricSearchTitle = lyricSong?.title ?: ui.title
        ui.lyricSearchArtist = lyricSong?.artist ?: ui.subtitle
    }

    // 2.87 歌词浮窗：歌词到手就推给 FloatLyric（系统悬浮窗），标题用当前歌名。
    // 2.92：带上按歌 key，悬浮窗与主界面共用同一套按歌校准映射。
    private fun pushFloatLyric(lines: List<com.github.tvbox.osc.ui.music.LyricLine>) {
        try {
            val song = musicSongForLyric() ?: pySongForLyric()
            val key = if (song != null) {
                MusicLyricOffset.songKey(song)
            } else {
                MusicLyricOffset.songKey(null, null, ui.title, ui.subtitle)
            }
            FloatLyric.setLyrics(lines, ui.title, key)
        } catch (ignored: Throwable) {
        }
    }

    private fun syncLyric() {
        val source = controller.playLyric()
        // 音乐模式：洛雪音源不提供歌词，走 MusicRepository 的歌词接口。
        // 靠 controller.isMusicDirect() 判断是不是音乐内容（2.39 直接起播，没有 VodInfo）。
        // 2.82：py 音乐源的歌 sourceKey 不是 __music__，也拼一首 MusicSong 走同一接口（网易云优先）；
        // py 自己带的 SSA 字幕只当回落，不再是显示歌词的主路。
        val musicSong = musicSongForLyric() ?: pySongForLyric()
        if (musicSong != null) {
            val key = "music-lyric:" + musicSong.platform + ":" + musicSong.id
            if (key == lyricSource) return
            // 失败过的 key 允许在后续 tick 再试一次（最多 2 次），
            // 否则初次网络抖动会让这首歌永远没有歌词。
            val tries = lyricTries[key] ?: 0
            if (tries >= LYRIC_MAX_TRIES) return
            lyricTries[key] = tries + 1
            lyricSource = key
            lyricJob?.cancel()
            // 2.95：新歌开始拉词时先清掉上一首的空态，旧歌词等新词到了再换
            ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NONE
            lyricJob = scope.launch {
                val result = try {
                    MusicRepository.lyricResult(musicSong)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LOG.i("echo-music lyric fetch failed: $e")
                    null
                }
                // 纯音乐：显示“纯音乐，请欣赏”，不再反复拉取
                if (result?.status == MusicRepository.LyricStatus.INSTRUMENTAL) {
                    if (key == lyricSource) {
                        ui.lyrics = emptyList()
                        ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.INSTRUMENTAL
                        pushFloatLyric(emptyList())
                    }
                    return@launch
                }
                val text = result?.text
                if (text.isNullOrBlank()) {
                    LOG.i("echo-music lyric empty for " + musicSong.title)
                    if (key == lyricSource) {
                        // App 接口没拿到（多半是 py 的歌），回落到 py 自己带的 SSA 字幕，别直接空着；SSA 也空才放开标记让下次 tick 重试
                        val ssaLines = try { MusicLrc.load(source) } catch (e: Exception) { emptyList() }
                        if (key == lyricSource) {
                            // 2.92：live 标题粗对齐（只一次、手动校准过不覆盖）
                            MusicLyricOffset.maybeAutoCalibrate(MusicLyricOffset.songKey(musicSong), ui.title, ui.subtitle, ssaLines)
                            ui.lyrics = ssaLines
                            pushFloatLyric(ssaLines)
                            if (ssaLines.isEmpty()) {
                                // 2.95：没找到歌词（SSA 也空），播放页显示“暂无歌词”+搜歌词/导入入口
                                ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NOT_FOUND
                                lyricSource = null
                            } else {
                                ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NONE
                                lyricSource = source
                            }
                        }
                    }
                    return@launch
                }
                val lines = try {
                    MusicLrc.parse(text)
                } catch (e: Exception) {
                    LOG.i("echo-music lyric parse failed: $e")
                    emptyList()
                }
                LOG.i("echo-music lyric parsed: " + lines.size + " lines")
                if (key == lyricSource) {
                    // 2.92：live 标题粗对齐（只一次、手动校准过不覆盖）
                    MusicLyricOffset.maybeAutoCalibrate(MusicLyricOffset.songKey(musicSong), ui.title, ui.subtitle, lines)
                    ui.lyrics = lines
                    pushFloatLyric(lines)
                    if (lines.isEmpty()) {
                        ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NOT_FOUND
                        lyricSource = null
                    } else {
                        ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NONE
                    }
                }
            }
            return
        }
        if (source.isNullOrBlank()) {
            if (lyricSource != null) {
                lyricSource = null
                ui.lyrics = emptyList()
                ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NONE
                pushFloatLyric(emptyList())
            }
            return
        }
        if (source == lyricSource) return
        lyricSource = source
        lyricJob?.cancel()
        lyricJob = scope.launch {
            val lines = try {
                MusicLrc.load(source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LOG.i("echo-music lyric parse failed: $e")
                emptyList()
            }
            LOG.i("echo-music lyric parsed: ${lines.size} lines")
            if (source == lyricSource) {
                ui.lyrics = lines
                pushFloatLyric(lines)
            }
        }
    }

    /** 2.95：搜歌词面板应用/导入/清除锁定后，强制重拉当前歌的歌词。 */
    private fun reloadLyric() {
        val musicSong = musicSongForLyric() ?: pySongForLyric()
        if (musicSong != null) {
            val key = "music-lyric:" + musicSong.platform + ":" + musicSong.id
            lyricTries.remove(key)
            lyricSource = null
            ui.lyrics = emptyList()
            ui.lyricEmpty = com.github.tvbox.osc.ui.music.LyricEmptyState.NONE
            syncLyric()
        }
    }

    /** 当前播的是不是音乐内容；是就返回对应歌曲（2.39：直接从队列读，不再经占位 url） */
    private fun musicSongForLyric(): com.github.tvbox.osc.music.MusicSong? {
        if (!musicDirect) return null
        return com.github.tvbox.osc.music.MusicSession.current.value
    }

    /** py 音乐源的歌（2.82）：sourceKey 不是 __music__，走不了 musicSongForLyric；从当前 vod/集数拼一首 MusicSong，让它也走 App 的歌词接口（网易云优先）。只认酷我 py，其他源不动。 */
    private fun pySongForLyric(): com.github.tvbox.osc.music.MusicSong? {
        val v = controller.vod() ?: return null
        if (v.sourceKey == com.github.tvbox.osc.music.MusicSession.MUSIC_SOURCE_KEY) return null
        val flag = v.playFlag ?: return null
        if (v.sourceKey?.contains("酷我") != true && !flag.contains("酷我")) return null
        val series = v.seriesMap?.get(flag)?.getOrNull(v.playIndex) ?: return null
        val rawName = series.name?.trim().orEmpty()
        if (rawName.isEmpty()) return null
        val title = rawName.substringBefore(" - ").trim()
        if (title.isEmpty()) return null
        val rid = series.url?.trim().orEmpty()
        if (rid.isEmpty()) return null
        val artist = v.name?.trim().orEmpty()
        val extra = org.json.JSONObject().apply { put("rid", rid) }
        return com.github.tvbox.osc.music.MusicSong(
            id = rid,
            title = title,
            artist = artist,
            platform = "kw",
            sourceId = v.sourceKey.orEmpty(),
            sourceName = v.sourceKey.orEmpty(),
            extra = extra,
        )
    }

    private fun applyPlayerConfig(forceKernel: Int) {
        val cfg = controller.playerCfg() ?: return
        if (forceKernel > 0) {
            PlayerHelper.updateCfg(player, cfg, forceKernel)
        } else {
            PlayerHelper.updateCfg(player, cfg)
        }
    }

    private fun startPlayback(url: String, headers: HashMap<String, String>?, forceExoPlayer: Boolean) {
        PlayerTipBridge.hide()
        if (player.mediaPlayer != null
            && !controller.isConfirmedAudioOnly()
            && player.needsRenderRebuild(player.factoryRenderType())
        ) {
            player.requireKernelRebuild()
            LOG.i("echo-render-changed: rebuild kernel on next start")
        }
        if (player.isKernelErrored()) {
            player.requireKernelRebuild()
            LOG.i("echo-kernel-error: rebuild errored kernel on start")
        }
        val rebuildKernel = player.consumeKernelRebuildRequired()
        val kernelPresent = player.mediaPlayer != null
        val reusePlayer = KernelReusePolicy.decide(kernelPresent, rebuildKernel, forceExoPlayer, true) == KernelDecision.REUSE
        val sameContent = reusePlayer && controller.isSameStartedContent()
        if (!reusePlayer && kernelPresent) engine.releasePlayer()
        if (sameContent) player.saveCurrentProgress()
        player.setProgressKey(controller.progressKey())
        player.setTrackMemoryKey("")
        controller.markContentStarted()
        if (headers != null) player.setUrl(url, headers) else player.setUrl(url)
        controller.startSwitchLinePlayTimeout()
        if (reusePlayer) {
            val base = controller.playTimeoutBasePosition()
            player.skipPositionWhenPlay((if (sameContent) player.resumePositionForReplay(base) else base).toInt())
            player.replay(false)
        } else {
            player.start()
        }
    }

    private inner class MusicHost : PlaybackHostApi {

        override fun setData(session: PlaybackSession) {
            engine.setData(session)
        }

        override fun play(reset: Boolean) {
            engine.play(reset)
        }

        override fun playNext(rmProgress: Boolean) {
            playAt(currentQueueIndex() + 1, rmProgress)
        }

        override fun playPrevious() {
            playAt(currentQueueIndex() - 1, false)
        }

        override fun selectQuality(position: Int): Boolean = controller.selectQuality(position)

        override fun setAutoSwitchLineEnabled(enabled: Boolean) {
            controller.setAutoSwitchLineEnabled(enabled)
        }

        override fun setPreviewMode(previewMode: Boolean) {}

        override fun toggleControllerControls() {}

        override fun onBackPressed(): Boolean = false

        override fun setExitingPreview(exitingPreview: Boolean) {}

        override fun setPlayTitle(show: Boolean) {}

        override fun stopForSourceSwitch(tip: String) {
            controller.markStoppedForSourceSwitch()
            controller.stopMusicSessionForFailedPlayback()
        }

        override fun clearSourceSwitchTip() {}

        override fun showCast() {}

        override fun onLocalSubtitlePicked(uri: Uri) {}

        override fun hostResume() {
            engine.consumeServiceLostKeep(true)
            if (lifecyclePaused) {
                lifecyclePaused = false
                player.resume()
            }
        }

        override fun hostPause() {
            if (!controller.isConfirmedAudioOnly()) {
                lifecyclePaused = player.isPlaying
                LOG.i("echo-music hostPause -> pause player (lifecyclePaused=$lifecyclePaused)")
                player.pause()
            }
        }

        override fun hostDestroy() {}

        override fun resumeFromMediaSession() {
            player.start()
            controller.updateMusicSession()
        }

        override fun pauseFromMediaSession() {
            player.pause()
            controller.updateMusicSession()
        }

        override fun stopFromMediaSession() {
            player.pause()
            controller.stopMusicSession()
        }

        override fun seekFromMediaSession(position: Long) {
            player.seekTo(position)
            controller.updateMusicSession()
        }
    }

    private class MusicPageBridge(
        private val activity: MusicPlayerActivity,
        private val base: PlaybackViewBridge,
    ) : PlaybackViewBridge by base {

        private val main = Handler(Looper.getMainLooper())

        override fun isPageAlive(): Boolean = !activity.isFinishing && !activity.isDestroyed

        override fun runOnUi(action: Runnable) {
            main.post { if (isPageAlive()) action.run() }
        }

        override fun context(): Context = activity

        override fun playbackHost(): PlaybackHostApi = activity.host

        override fun toast(text: CharSequence) {
            if (isPageAlive()) Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
        }

        override fun showTip(msg: String, loading: Boolean, error: Boolean) {
            PlayerTipBridge.setTip(msg.orEmpty(), loading, error)
        }

        override fun hideTipOnUiThread() {
            main.post { PlayerTipBridge.hide() }
        }

        override fun showErrorWithRetry(err: String, finish: Boolean) {
            PlayerTipBridge.setTip(err.orEmpty(), false, true)
            toast(err)
        }

        override fun requestNotificationPermission() {
            PermissionHelper.requestNotificationIfNeeded(activity)
        }

        override fun setArtwork(url: String) {
            activity.ui.artwork = url.orEmpty()
        }

        override fun clearArtwork() {
            activity.ui.artwork = ""
        }

        override fun clearLyric() {
            activity.lyricSource = null
            activity.ui.lyrics = emptyList()
        }

        override fun onNewPlayStarted(sameContent: Boolean) {
            activity.refreshMeta()
        }

        override fun applyPlayerConfigToView(forceKernel: Int) {
            activity.applyPlayerConfig(forceKernel)
        }

        override fun startVideoPlayback(
            url: String,
            headers: HashMap<String, String>?,
            forceExoPlayer: Boolean,
        ) {
            activity.startPlayback(url, headers, forceExoPlayer)
        }

        override fun useTextureRenderForAudio() {
            activity.player.setRenderViewFactory(EngineTextureRenderViewFactory.create())
        }

        override fun playExternalPlayer(
            playerType: Int,
            url: String,
            title: String,
            subtitle: String?,
            headers: HashMap<String, String>?,
            progress: Long,
        ): Boolean {
            if (!isPageAlive()) return false
            return PlayerHelper.runExternalPlayer(playerType, activity, url, title, subtitle.orEmpty(), headers, progress)
        }
    }
}
