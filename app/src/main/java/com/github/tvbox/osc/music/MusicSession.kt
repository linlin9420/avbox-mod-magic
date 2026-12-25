package com.github.tvbox.osc.music

import android.content.Context
import android.content.Intent
import com.github.tvbox.osc.data.WatchProgressStore
import com.github.tvbox.osc.player.PlaybackService
import com.github.tvbox.osc.util.LOG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 音乐播放会话。
 *
 * 2.39：专门音乐播放器。点歌不再合成 VodInfo、也不再经过视频播放队列
 * 与 music:// 占位符——队列状态直接记在这里，取链后由播放引擎直接喂播放器
 * （见 playDirect / playSongAt，引擎侧 PlaybackEngine.playMusicDirect）。
 *
 * 队列、上一首/下一首、播放模式、歌词、历史、收藏都还在这里，不动。
 */
object MusicSession {

    /** 给播放器用的合成 sourceKey，不会和影视源冲突 */
    const val MUSIC_SOURCE_KEY = "__music__"

    /** 音乐进度 key / 会话 key 里的线路名（与旧 music:// 链路同式，位置记忆不断档） */
    const val AUDIO_FLAG = "AUDIO"

    private const val LIKED_KEY = "music_liked"
    private const val LIKED_SONGS_KEY = "music_liked_songs"
    private const val QUEUE_KEY = "music_queue"

    private val queueFlow = MutableStateFlow<List<MusicSong>>(emptyList())
    val queue: StateFlow<List<MusicSong>> = queueFlow

    private val indexFlow = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = indexFlow

    private val currentFlow = MutableStateFlow<MusicSong?>(null)
    val current: StateFlow<MusicSong?> = currentFlow

    private val likedFlow = MutableStateFlow(
        com.github.tvbox.osc.util.KV.get(LIKED_KEY, ArrayList<String>()).toSet(),
    )
    val liked: StateFlow<Set<String>> = likedFlow

    private var likedSongs: List<MusicSong> = loadLikedSongs()

    /**
     * 用户手动选的音质档位（按 dedupeKey 记）。
     *
     * 切音质 = 记下档位 + 重播当前这首，PlaybackStarter 会带着这个档位重新取链。
     * 不用改播放器一行代码。
     */
    private val qualityOverride = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun setQualityOverride(song: MusicSong, quality: String) {
        qualityOverride[song.dedupeKey] = quality
        LOG.i("music-quality override " + song.title + " -> " + quality)
    }

    fun qualityFor(song: MusicSong): String? = qualityOverride[song.dedupeKey]

    /** 实际取到的音质（取链成功后由 PlaybackStarter 回写，供 UI 显示） */
    private val resolvedQualityFlow = MutableStateFlow("")
    val resolvedQuality: StateFlow<String> = resolvedQualityFlow

    fun noteResolvedQuality(quality: String) {
        if (quality.isNotBlank()) resolvedQualityFlow.value = quality
    }

    // ============================================================ 起播（2.39 直接起播）

    /** 直接起播代次：旧的取链回来就丢掉，不喂播放器 */
    private val directGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    private val directScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 队列里一首歌的显示名（与旧 VodSeries 名同式，队列/进度 key/历史共用） */
    fun queueName(song: MusicSong): String =
        song.title + (if (song.artist.isNotBlank()) " - " + song.artist else "")

    /**
     * 音乐进度 key：与旧 music:// 链路同式
     * （vod.sourceKey + vod.id + playFlag + playIndex + series.name），
     * 以前存的位置记忆不断档。
     */
    fun musicProgressKey(song: MusicSong, index: Int): String =
        MUSIC_SOURCE_KEY + "music:" + song.sourceId + ":" + song.platform +
            AUDIO_FLAG + index + queueName(song)

    /** 音乐进度 owner：与 WatchProgressStore.ownerOf(vod) 同式（sourceKey|id） */
    fun musicOwner(song: MusicSong): String =
        MUSIC_SOURCE_KEY + "|" + "music:" + song.sourceId + ":" + song.platform

    /** 音乐会话 key：与 PlaybackSession.playbackKey() 同式 */
    fun musicPlaybackKey(song: MusicSong, index: Int): String =
        MUSIC_SOURCE_KEY + "|" + "music:" + song.sourceId + ":" + song.platform +
            "|" + AUDIO_FLAG + "|" + index

    /**
     * 点歌直接起播：队列状态记在这里，取链后引擎直接喂播放器，
     * 不经过 VodInfo、视频播放队列与 music:// 占位符。
     */
    fun playDirect(context: Context, songs: List<MusicSong>, index: Int) {
        if (songs.isEmpty()) return
        val safeIndex = index.coerceIn(0, songs.size - 1)
        queueFlow.value = songs
        indexFlow.value = safeIndex
        currentFlow.value = songs.getOrNull(safeIndex)
        persistQueue()
        playSongAt(context, safeIndex, removeProgress = false)
        openPlayer(context)
    }

    /**
     * 切到第 index 首并直接起播（播放页切歌、后台切歌、单曲循环重播共用）。
     *
     * 序号先同步换掉（页 UI 与通知立刻显示新歌），取链在 IO 上跑，
     * 拿到地址再由引擎直接喂播放器；切歌途中有更新的切歌进来，
     * 旧的取链结果直接丢掉。
     */
    fun playSongAt(context: Context, index: Int, removeProgress: Boolean = false) {
        val songs = queueFlow.value
        if (index !in songs.indices) return
        val gen = directGeneration.incrementAndGet()
        indexFlow.value = index
        currentFlow.value = songs[index]
        persistQueue()
        val song = songs[index]
        val appContext = context.applicationContext
        // 引擎不存在时直接创建（首次点播），保证 beginSwitchPlayback 一定调上，
        // 否则取链回来后通知会话会被误判掉线。
        runCatching { PlaybackService.engine(appContext).controller() }.getOrNull()?.let { controller ->
            controller.beginSwitchPlayback()
            if (removeProgress) {
                controller.progressKey()?.let {
                    WatchProgressStore.clear(controller.progressOwner(), it, discard = true)
                }
            }
        }
        LOG.i("echo-music direct [" + song.title + "] index=" + index + "/" + songs.size + " platform=" + song.platform)
        directScope.launch(Dispatchers.IO) {
            val media = runCatching { MusicRepository.media(song) }.getOrNull()
            if (gen != directGeneration.get()) return@launch
            if (media == null) {
                val reason = MusicRepository.lastError.value.ifBlank { "取不到播放地址" }
                LOG.i("echo-music direct failed [" + song.title + "] " + reason)
                withContext(Dispatchers.Main) {
                    if (gen != directGeneration.get()) return@withContext
                    runCatching { PlaybackService.engine(appContext) }
                        .getOrNull()?.controller()?.handleResolvePlayUrlFailed(reason)
                }
                return@launch
            }
            noteResolvedQuality(media.quality)
            withContext(Dispatchers.Main) {
                if (gen != directGeneration.get()) return@withContext
                runCatching { PlaybackService.engine(appContext) }
                    .getOrNull()?.playMusicDirect(song, index, media)
            }
        }
    }

    /** 重播当前这首（切音质 / 单曲循环）：记档位在外层做，这里只负责清进度重取链 */
    fun replayCurrentDirect(context: Context) {
        playSongAt(context, currentIndex.value, removeProgress = true)
    }

    fun songAt(index: Int): MusicSong? = queueFlow.value.getOrNull(index)

    // ============================================================ 我喜欢

    fun isLiked(song: MusicSong): Boolean =
        likedFlow.value.contains(MusicRepository.songKey(song))

    fun toggleLiked(song: MusicSong): Boolean {
        val key = MusicRepository.songKey(song)
        val next = likedFlow.value.toMutableSet()
        val nowLiked = if (next.contains(key)) {
            next.remove(key)
            false
        } else {
            next.add(key)
            true
        }
        likedFlow.value = next
        com.github.tvbox.osc.util.KV.put(LIKED_KEY, ArrayList(next))

        likedSongs = if (nowLiked) {
            (listOf(song) + likedSongs).distinctBy { MusicRepository.songKey(it) }
        } else {
            likedSongs.filterNot { MusicRepository.songKey(it) == key }
        }
        com.github.tvbox.osc.util.KV.put(
            LIKED_SONGS_KEY,
            ArrayList(likedSongs.map { MusicSongCodec.encode(it) }),
        )
        return nowLiked
    }

    fun likedList(): List<MusicSong> = likedSongs

    private fun loadLikedSongs(): List<MusicSong> =
        com.github.tvbox.osc.util.KV.get(LIKED_SONGS_KEY, ArrayList<String>())
            .mapNotNull { MusicSongCodec.decode(it) }

    // ============================================================ 队列持久化

    private fun persistQueue() {
        runCatching {
            com.github.tvbox.osc.util.KV.put(
                QUEUE_KEY,
                ArrayList(queueFlow.value.map { MusicSongCodec.encode(it) }),
            )
        }
    }

    /** App 冷启动时恢复上次队列（不自动播放） */
    fun restoreQueue() {
        if (queueFlow.value.isNotEmpty()) return
        val songs = com.github.tvbox.osc.util.KV.get(QUEUE_KEY, ArrayList<String>())
            .mapNotNull { MusicSongCodec.decode(it) }
        if (songs.isNotEmpty()) {
            queueFlow.value = songs
            LOG.i("music-session restored " + songs.size + " songs")
        }
    }

    // ============================================================ 入口

    fun openPlayer(context: Context) {
        runCatching {
            context.startActivity(
                Intent(context, com.github.tvbox.osc.ui.activity.MusicPlayerActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/** MusicSong 的 JSON 编解码：存队列和「我喜欢」用，extra 必须带上 */
object MusicSongCodec {

    fun encode(song: MusicSong): String = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("album", song.album)
        put("artwork", song.artwork)
        put("duration", song.durationSec)
        put("platform", song.platform)
        put("sourceId", song.sourceId)
        put("sourceName", song.sourceName)
        put("qualities", JSONArray(song.qualities))
        put("extra", song.extra)
    }.toString()

    fun decode(text: String): MusicSong? = runCatching {
        val o = JSONObject(text)
        val qualities = ArrayList<String>()
        o.optJSONArray("qualities")?.let {
            for (i in 0 until it.length()) qualities.add(it.optString(i))
        }
        MusicSong(
            id = o.optString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            artwork = o.optString("artwork"),
            durationSec = o.optInt("duration"),
            platform = o.optString("platform"),
            sourceId = o.optString("sourceId"),
            sourceName = o.optString("sourceName"),
            qualities = qualities,
            extra = o.optJSONObject("extra") ?: JSONObject(),
        )
    }.getOrNull()
}