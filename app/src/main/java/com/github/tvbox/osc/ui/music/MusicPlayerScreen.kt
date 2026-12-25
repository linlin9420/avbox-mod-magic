package com.github.tvbox.osc.ui.music

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.github.tvbox.osc.R
import com.github.tvbox.osc.music.AiDualTheme
import com.github.tvbox.osc.music.BuiltinDualTheme
import com.github.tvbox.osc.music.FloatLyric
import com.github.tvbox.osc.music.MusicAiTheme
import com.github.tvbox.osc.music.MusicBuiltinTheme
import com.github.tvbox.osc.music.MusicLyricOffset
import com.github.tvbox.osc.music.MusicLyricSearch
import com.github.tvbox.osc.music.MusicRepository
import com.github.tvbox.osc.music.MusicSong
import com.github.tvbox.osc.music.MusicVisualizer
import com.github.tvbox.osc.player.ui.CastSheet
import com.github.tvbox.osc.ui.components.AVBoxBottomSheet
import com.github.tvbox.osc.ui.components.ControlButton
import com.github.tvbox.osc.ui.components.ControlEditState
import com.github.tvbox.osc.ui.components.ControlElementKind
import com.github.tvbox.osc.ui.components.controlButtonModifier
import com.github.tvbox.osc.ui.components.controlContentColor
import com.github.tvbox.osc.ui.components.controlSurfaceModifier
import com.github.tvbox.osc.ui.components.ImagePalette
import com.github.tvbox.osc.ui.components.LocalTopBarGlassBackdrop
import com.github.tvbox.osc.ui.components.PosterBackdrop
import com.github.tvbox.osc.ui.components.ScallopShape
import com.github.tvbox.osc.ui.components.SettingsSwitchRow
import com.github.tvbox.osc.ui.components.TopBarActionBox
import com.github.tvbox.osc.ui.components.glassTopBarSurface
import com.github.tvbox.osc.ui.player.PlayerTipBridge
import com.github.tvbox.osc.ui.theme.AppThemeState
import com.github.tvbox.osc.ui.theme.ControlThemeStore
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.PermissionHelper
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun MusicPlayerScreen(
    state: MusicPlayerState,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelectQueue: (Int) -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleCollect: () -> Unit,
    onCast: () -> Unit,
    onSelectQuality: (String) -> Unit,
    // 2.95：搜歌词面板应用/导入/清除锁定后，强制重拉当前歌的歌词
    onReloadLyric: () -> Unit,
) {
    var queueVisible by remember { mutableStateOf(false) }
    var qualitySheet by remember { mutableStateOf(false) }
    // 2.95：搜歌词面板开关
    var lyricSearchSheet by remember { mutableStateOf(false) }
    val songKey = state.title + "|" + state.subtitle + "|" + state.queueIndex
    var seed by remember(songKey) { mutableStateOf<Int?>(null) }
    var lyricVisual by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_LYRIC_VISUALIZER, true)) }
    // 辉光包络（2.90）：0 自动（按行时长选档）、1 柔和、2 快速、3 脉冲，默认自动
    var lyricGlowMode by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_LYRIC_GLOW_MODE, 0).coerceIn(0, 3)) }
    var lyricFull by remember { mutableStateOf(false) }
    // 2.90 第 5 项 5B：全屏列表“回到当前行”按钮的触发计数（+1 即让全屏 MusicLyrics 跳回当前行）
    var lyricJumpTick by remember { mutableStateOf(0) }
    var settingsSheet by remember { mutableStateOf(false) }
    // 播放钮大小 + 呼吸方式（2.82）：状态提到播放页，长按手势和设置面板共用，改了立刻生效
    var buttonSizeIndex by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_PLAY_BUTTON_SIZE, 1).coerceIn(0, PlayButtonSizes.lastIndex)) }
    var breathMode by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_BREATH_MODE, 0).coerceIn(0, BreathModeNames.lastIndex)) }
    // 动效字体颜色（2.83）：0 自动（背景浅黑字、深白字）、1 白、2 黑、3 主题色，默认自动
    var lyricTextColorIndex by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_LYRIC_TEXT_COLOR, 0).coerceIn(0, LyricTextColorNames.lastIndex)) }
    // 动效模板（2.90 第 5 项 5A）：存 String 短 id，默认流光（现状原样）；切歌不丢，点选即存即生效
    // 只留星空：旧存的五个已删舞台 id 落到星空
    var lyricTemplateId by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_LYRIC_TEMPLATE, "liuguang").let { if (it in RemovedStageIds) "xingkongwutai" else it }) }
    // 2.98 舞台钮：进舞台前记下非舞台模板，退出舞台时回它（默认流光）
    var prevTemplateId by remember { mutableStateOf("liuguang") }
    // 2.98 舞台弹窗：点舞台钮打开，选哪个舞台就进哪个
    var stagePickerOpen by remember { mutableStateOf(false) }
    // 2.99 退出舞台：回进舞台前记下的非舞台模板并存 KV；全屏舞台 Dialog 的返回键/退出钮、舞台弹窗的退出舞台共用
    val exitStage: () -> Unit = {
        lyricTemplateId = prevTemplateId
        KV.put(HawkConfig.MUSIC_LYRIC_TEMPLATE, lyricTemplateId)
    }
    // 歌词浮窗（2.87）：系统悬浮窗，歌词浮在别的 App 上面；开要先给悬浮窗权限
    var floatLyricEnabled by remember { mutableStateOf(FloatLyric.isEnabled()) }
    val floatLyricContext = LocalContext.current
    // 2.92 歌词按歌校准：偏移按歌存（切歌回零、回来还记得）；key 用平台+id，悬浮窗共用同一把
    val lyricSongKey = remember(state.title, state.subtitle, state.musicPlatform, state.musicId) {
        MusicLyricOffset.songKey(
            state.musicPlatform.ifBlank { null },
            state.musicId.ifBlank { null },
            state.title,
            state.subtitle,
        )
    }
    var lyricFineMs by remember(lyricSongKey) { mutableStateOf(MusicLyricOffset.get(lyricSongKey).fineOffsetMs) }
    var lyricScale by remember(lyricSongKey) { mutableStateOf(MusicLyricOffset.get(lyricSongKey).scale) }
    var lyricShiftMs by remember(lyricSongKey) { mutableStateOf(MusicLyricOffset.get(lyricSongKey).shiftMs) }
    var twoPointArmed by remember(lyricSongKey) { mutableStateOf(false) }
    var twoPointPending by remember(lyricSongKey) { mutableStateOf(MusicLyricOffset.hasPending(lyricSongKey)) }
    LaunchedEffect(lyricSongKey) {
        val o = MusicLyricOffset.get(lyricSongKey)
        lyricFineMs = o.fineOffsetMs
        lyricScale = o.scale
        lyricShiftMs = o.shiftMs
        twoPointArmed = false
        twoPointPending = MusicLyricOffset.hasPending(lyricSongKey)
    }
    val lyricOff = MusicLyricOffset.Offsets(lyricFineMs, lyricScale, lyricShiftMs)
    // 歌词轴位置：音频时间 = scale * 歌词时间 + shift，fine 加在播放位置上；
    // 列表与动效都按歌词轴算，逐字填充不再漂。
    val lyricPositionMs = ((state.positionMs + lyricFineMs - lyricShiftMs) / lyricScale).toLong()
    val darkTheme = AppThemeState.isDark(isSystemInDarkTheme())
    // 3.5x 舞台律动：可视化音量提到播放页——舞台光束/光晕/歌词辉光跟音乐走；
    // MusicControls 共用同一份 stageLiveLevel（原来它自己建 Visualizer，行为不变：录音权限、
    // 静默 2 秒切固定呼吸、Visualizer 不可用时兜底，全照搬）。
    val stageContext = LocalContext.current
    val stageVisualizer = remember { MusicVisualizer() }
    var stageAudioGranted by remember { mutableStateOf(PermissionHelper.isRecordAudioGranted(stageContext)) }
    val stageActivity = stageContext as? Activity
    LaunchedEffect(state.playing) {
        if (state.playing && !stageAudioGranted) {
            PermissionHelper.requestRecordAudioAuto(stageActivity) { _, denied ->
                stageAudioGranted = denied.isEmpty()
            }
        }
    }
    LaunchedEffect(state.playing, state.buffering, stageAudioGranted) {
        if (state.playing && !state.buffering && stageAudioGranted) stageVisualizer.start() else stageVisualizer.stop()
    }
    DisposableEffect(Unit) {
        onDispose { stageVisualizer.stop() }
    }
    var stageSilentForMs by remember { mutableStateOf(0) }
    LaunchedEffect(state.playing, state.buffering) {
        if (!state.playing || state.buffering) {
            stageSilentForMs = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(200)
            stageSilentForMs = if (stageVisualizer.available && stageVisualizer.level <= 0.01f) stageSilentForMs + 200 else 0
        }
    }
    val stageUseFallback = !stageVisualizer.available || stageSilentForMs > 2000
    var stageFallbackLevel by remember { mutableStateOf(0.4f) }
    LaunchedEffect(stageUseFallback, state.playing, state.buffering) {
        if (!stageUseFallback || !state.playing || state.buffering) return@LaunchedEffect
        var t = 0f
        while (true) {
            delay(33)
            t += 0.033f
            stageFallbackLevel = 0.35f + 0.35f * sin(t * 2f * PI.toFloat() / 1.4f)
        }
    }
    val stageLiveLevel = if (stageUseFallback) stageFallbackLevel else stageVisualizer.level
    // 3.5x 舞台应景：氛围跟歌走（封面 seed → SongMood）+ 跟节日走（春节/圣诞窗口）
    val stageMood = remember(seed) { moodFromSeed(seed) }
    val stageFestival = remember { festivalMood() }
    // 每次打开换主题（2.90）：默认关 = 同一首歌每次打开主题相同（roll 按歌确定）；
    // 开 = 每次打开重抽（roll 与内置主题生成都用新随机数）。
    var themeReroll by remember { mutableStateOf(KV.get(HawkConfig.MUSIC_THEME_REROLL, false)) }
    val themeRoll = remember(songKey, themeReroll) {
        if (themeReroll) Random.nextInt() else songKey.hashCode()
    }
    var aiTheme by remember(songKey) { mutableStateOf<AiDualTheme?>(MusicAiTheme.cached(songKey)) }
    LaunchedEffect(songKey) {
        if (aiTheme != null) return@LaunchedEffect
        val snippet = state.lyrics.take(8).joinToString("\n") { it.text }.take(600)
        val generated = MusicAiTheme.generate(state.title, state.subtitle, snippet)
        if (generated != null) {
            MusicAiTheme.putCache(songKey, generated)
            aiTheme = generated
        }
    }
    // 内置双主题（2.90）：封面色一到即在 Dispatchers.Default 上同步纯计算生成，
    // 按歌缓存；无封面/封面加载失败时 coverSwatches 为空列表，走随机取色回落。
    var coverSwatches by remember(songKey) { mutableStateOf<List<Int>?>(null) }
    var builtinTheme by remember(songKey) {
        mutableStateOf(if (themeReroll) null else MusicBuiltinTheme.cached(songKey))
    }
    LaunchedEffect(songKey) {
        if (state.artwork.isEmpty()) coverSwatches = emptyList()
    }
    LaunchedEffect(songKey, coverSwatches, themeReroll) {
        val colors = coverSwatches ?: return@LaunchedEffect
        val generated = withContext(Dispatchers.Default) {
            if (themeReroll) {
                MusicBuiltinTheme.generateBuiltinDualTheme(colors, Random(Random.nextInt()))
            } else {
                MusicBuiltinTheme.cached(songKey)
                    ?: MusicBuiltinTheme.generateBuiltinDualTheme(colors, Random(songKey.hashCode().toLong()))
                        .also { MusicBuiltinTheme.putCache(songKey, it) }
            }
        }
        builtinTheme = generated
    }
    val builtinModeTheme = builtinTheme?.let { if (darkTheme) it.dark else it.light }
    val aiPrimary = aiTheme?.let { if (darkTheme) it.dark.primaryColor else it.light.primaryColor }
    val aiWordColors = aiTheme?.let { if (darkTheme) it.dark.wordColors else it.light.wordColors }.orEmpty()
    // 回落链：AI 主题 → 内置双主题 → 旧 rollSeed（封面主色/随机）。
    // 内置主题的 wordColors 为空，歌词动效仍用既有 themeSeed/themeRoll 配色。
    val themeSeed = if (aiPrimary != null) {
        MusicPlayerTheme.rollSeed(aiPrimary, themeRoll)
    } else if (builtinModeTheme != null) {
        MusicPlayerTheme.rollSeed(builtinModeTheme.primaryColor, themeRoll)
    } else {
        MusicPlayerTheme.rollSeed(seed, themeRoll)
    }
    val currentThemeName = aiTheme?.let { if (darkTheme) it.dark.name else it.light.name }
        ?: builtinModeTheme?.name.orEmpty()
    val colorScheme = remember(themeSeed, darkTheme, builtinModeTheme, aiTheme) {
        val base = AppThemeState.customScheme(themeSeed, darkTheme, AppThemeState.config.style)
        // 无 AI 且有内置主题时，四色直拼 ColorScheme（方案 B）；其余走旧链路。
        if (aiTheme == null && builtinModeTheme != null) {
            MusicBuiltinTheme.colorScheme(builtinModeTheme, darkTheme, base)
        } else {
            base
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        val backdrop = rememberLayerBackdrop(onDraw = { drawContent() })
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                PosterBackdrop(state.artwork)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                CompositionLocalProvider(LocalTopBarGlassBackdrop provides backdrop) {
                    MusicTopBar(
                        sourceName = state.sourceName,
                        qualityLabel = if (state.musicMode && state.quality.isNotBlank()) {
                            com.github.tvbox.osc.music.MusicQuality.label(state.quality)
                        } else {
                            ""
                        },
                        onBack = onBack,
                        onQualityClick = { qualitySheet = true },
                    )
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = minOf(maxWidth * 0.84f, maxHeight)
                    MusicCover(
                        artwork = state.artwork,
                        side = side,
                        playing = state.playing,
                        // 2.90：无条件赋值（含 null），否则切到无封面歌时主题串台。
                        onSeed = { argb -> seed = argb },
                        onSwatches = { coverSwatches = it },
                    )
                }

                MusicInfo(title = state.title, subtitle = state.subtitle, themeName = currentThemeName)

                if (state.lyrics.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            // 2.82：歌词框加大（封面收一点，歌词区多占高度），跳动的字不全屏也能全显示
                            .weight(1.6f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    ) {
                        LyricControlRow(
                            visual = lyricVisual,
                            onToggleVisual = {
                                lyricVisual = !lyricVisual
                                KV.put(HawkConfig.MUSIC_LYRIC_VISUALIZER, lyricVisual)
                            },
                            onFullscreen = { lyricFull = true },
                            // 2.98 舞台钮：点一下出弹窗，选哪个舞台就进哪个（不再循环切换）
                            isStage = lyricTemplateId in StageTemplateIds,
                            onOpenStagePicker = { stagePickerOpen = true },
                            offsetMs = lyricFineMs,
                            totalOffsetMs = lyricOff.totalApprox,
                            scale = lyricScale,
                            twoPointArmed = twoPointArmed,
                            onToggleTwoPoint = {
                                twoPointArmed = !twoPointArmed
                                if (!twoPointArmed) {
                                    MusicLyricOffset.clearPending(lyricSongKey)
                                    twoPointPending = false
                                } else {
                                    Toast.makeText(floatLyricContext, "点两句正在唱的歌词", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOffsetChange = {
                                lyricFineMs = it
                                MusicLyricOffset.setFine(lyricSongKey, it)
                            },
                            onResetAll = {
                                MusicLyricOffset.reset(lyricSongKey)
                                lyricFineMs = 0
                                lyricScale = 1.0
                                lyricShiftMs = 0
                                twoPointArmed = false
                                twoPointPending = false
                                Toast.makeText(floatLyricContext, "已回零", Toast.LENGTH_SHORT).show()
                            },
                        )
                        if (lyricVisual) {
                            MusicLyricVisualizer(
                                lines = state.lyrics,
                                positionMs = lyricPositionMs,
                                durationMs = state.durationMs,
                                seedArgb = themeSeed,
                                themeRoll = themeRoll,
                                playing = state.playing,
                                wordColors = aiWordColors,
                                textColorMode = lyricTextColorIndex,
                                template = LyricVisualTemplate.fromId(lyricTemplateId),
                                songKey = songKey,
                                glowMode = lyricGlowMode,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        } else {
                            MusicLyrics(
                                lines = state.lyrics,
                                positionMs = lyricPositionMs,
                                onSeekLine = { lyricMs ->
                                    if (twoPointArmed) {
                                        val r = MusicLyricOffset.calibrateTwoPointStep(lyricSongKey, lyricMs, state.positionMs)
                                        lyricFineMs = r.offsets.fineOffsetMs
                                        lyricScale = r.offsets.scale
                                        lyricShiftMs = r.offsets.shiftMs
                                        twoPointPending = r.pending
                                        if (r.done) twoPointArmed = false
                                        Toast.makeText(floatLyricContext, r.message, Toast.LENGTH_SHORT).show()
                                    } else {
                                        onSeek(lyricOff.mapLyricTime(lyricMs))
                                    }
                                },
                                onCalibrateLine = { line ->
                                    val o = MusicLyricOffset.calibrateOnePoint(lyricSongKey, line.timeMs, state.positionMs)
                                    lyricFineMs = o.fineOffsetMs
                                    lyricScale = o.scale
                                    lyricShiftMs = o.shiftMs
                                    twoPointArmed = false
                                    twoPointPending = false
                                    Toast.makeText(floatLyricContext, "已按本歌对齐", Toast.LENGTH_SHORT).show()
                                },
                                centered = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        }
                    }
                } else if (state.musicMode && state.lyricEmpty != LyricEmptyState.NONE) {
                    // 2.95 歌词空态：纯音乐 / 暂无歌词（歌词区同一高度，不挤播放控制）
                    Column(
                        modifier = Modifier
                            .weight(1.6f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (state.lyricEmpty == LyricEmptyState.INSTRUMENTAL) "纯音乐，请欣赏" else "暂无歌词",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // 3.07 百变控件：无歌词时搜歌词钮接控件主题，长按调编辑。
                            // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）。
                            if (!ControlThemeStore.isElementHidden("music_lyric_search")) {
                                ControlButton(
                                    buttonId = "music_lyric_search",
                                    onClick = { lyricSearchSheet = true },
                                    onLongPress = { ControlEditState.requestEdit("music_lyric_search") },
                                ) {
                                    Text("搜歌词", style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            if (state.lyricEmpty == LyricEmptyState.NOT_FOUND) {
                                // 3.07 百变控件：导入歌词钮接控件主题，长按调编辑。
                                // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）。
                                if (!ControlThemeStore.isElementHidden("music_lyric_import")) {
                                    ControlButton(
                                        buttonId = "music_lyric_import",
                                        onClick = { lyricSearchSheet = true },
                                        onLongPress = { ControlEditState.requestEdit("music_lyric_import") },
                                    ) {
                                        Text("导入歌词", style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }
                    }
                }

                MusicWaveProgress(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    waveSeed = state.waveSeed,
                    playing = state.playing,
                    onSeek = onSeek,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp)
                        .padding(top = 12.dp),
                )

                MusicControls(
                    playing = state.playing,
                    buffering = state.buffering,
                    liveLevel = stageLiveLevel,
                    onTogglePlay = onTogglePlay,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    buttonSizeIndex = buttonSizeIndex,
                    breathMode = breathMode,
                    onSizeChange = {
                        buttonSizeIndex = it
                        KV.put(HawkConfig.MUSIC_PLAY_BUTTON_SIZE, it)
                    },
                    onBreathChange = {
                        breathMode = it
                        KV.put(HawkConfig.MUSIC_BREATH_MODE, it)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                )

                Spacer(Modifier.height(22.dp))

                CompositionLocalProvider(LocalTopBarGlassBackdrop provides backdrop) {
                    MusicBottomActions(
                        playMode = state.playMode,
                        collected = state.collected,
                        onCyclePlayMode = onCyclePlayMode,
                        onToggleCollect = onToggleCollect,
                        onCast = onCast,
                        onOpenQueue = { queueVisible = true },
                        onOpenSettings = { settingsSheet = true },
                    )
                }

                Spacer(Modifier.height(16.dp))
            }

            MusicTipOverlay()
        }
        // 音质切档面板
        if (qualitySheet) {
            AVBoxBottomSheet(
                onDismissRequest = { qualitySheet = false },
                title = "音质",
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                isScrollable = false,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    state.qualityOptions.forEach { q ->
                        val current = q == state.quality
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    qualitySheet = false
                                    onSelectQuality(q)
                                }
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = com.github.tvbox.osc.music.MusicQuality.label(q),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (current) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = q,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (current) {
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "✓",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        if (queueVisible) {
            AVBoxBottomSheet(
                onDismissRequest = { queueVisible = false },
                title = stringResource(R.string.music_queue),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                isScrollable = false,
            ) {
                val queueListState = rememberLazyListState()
                LaunchedEffect(Unit) {
                    if (state.queueIndex in state.queue.indices) {
                        queueListState.scrollToItem(state.queueIndex)
                    }
                }
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    itemsIndexed(state.queue) { index, name ->
                        val current = index == state.queueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    queueVisible = false
                                    onSelectQueue(index)
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = name.ifEmpty { stringResource(R.string.music_song_index, index + 1) },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (current) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (current) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 歌词全屏（2.82）：点歌词行的「全屏」直接出来，当前是动效就全屏动效、是列表就全屏列表；点关闭或返回收回
        if (lyricFull && state.lyrics.isNotEmpty()) {
            Dialog(
                onDismissRequest = { lyricFull = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 3.05：歌词全屏只留歌手，不要歌名——音乐源歌 title=歌名/subtitle=歌手，py 歌 title=歌手/subtitle=歌名，按 musicMode 取歌手那一边。
                            Text(
                                text = if (state.musicMode) state.subtitle else state.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            // 3.07 百变控件：歌词全屏“回到当前行”钮接控件主题，长按调编辑。
                            // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）。
                            if (!ControlThemeStore.isElementHidden("music_lyric_jump_current")) {
                                ControlButton(
                                    buttonId = "music_lyric_jump_current",
                                    onClick = { lyricJumpTick++ },
                                    onLongPress = { ControlEditState.requestEdit("music_lyric_jump_current") },
                                ) {
                                    Text(text = "回到当前行", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            // 3.07 百变控件：歌词全屏关闭钮接控件主题，长按调编辑。
                            // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）。
                            if (!ControlThemeStore.isElementHidden("music_lyric_close")) {
                                ControlButton(
                                    buttonId = "music_lyric_close",
                                    onClick = { lyricFull = false },
                                    onLongPress = { ControlEditState.requestEdit("music_lyric_close") },
                                ) {
                                    Text(text = "关闭", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (lyricVisual) {
                            MusicLyricVisualizer(
                                lines = state.lyrics,
                                positionMs = lyricPositionMs,
                                durationMs = state.durationMs,
                                seedArgb = themeSeed,
                                themeRoll = themeRoll,
                                playing = state.playing,
                                wordColors = aiWordColors,
                                textColorMode = lyricTextColorIndex,
                                template = LyricVisualTemplate.fromId(lyricTemplateId),
                                songKey = songKey,
                                glowMode = lyricGlowMode,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        } else {
                            MusicLyrics(
                                lines = state.lyrics,
                                positionMs = lyricPositionMs,
                                onSeekLine = { lyricMs ->
                                    if (twoPointArmed) {
                                        val r = MusicLyricOffset.calibrateTwoPointStep(lyricSongKey, lyricMs, state.positionMs)
                                        lyricFineMs = r.offsets.fineOffsetMs
                                        lyricScale = r.offsets.scale
                                        lyricShiftMs = r.offsets.shiftMs
                                        twoPointPending = r.pending
                                        if (r.done) twoPointArmed = false
                                        Toast.makeText(floatLyricContext, r.message, Toast.LENGTH_SHORT).show()
                                    } else {
                                        onSeek(lyricOff.mapLyricTime(lyricMs))
                                    }
                                },
                                onCalibrateLine = { line ->
                                    val o = MusicLyricOffset.calibrateOnePoint(lyricSongKey, line.timeMs, state.positionMs)
                                    lyricFineMs = o.fineOffsetMs
                                    lyricScale = o.scale
                                    lyricShiftMs = o.shiftMs
                                    twoPointArmed = false
                                    twoPointPending = false
                                    Toast.makeText(floatLyricContext, "已按本歌对齐", Toast.LENGTH_SHORT).show()
                                },
                                jumpToCurrentTick = lyricJumpTick,
                                centered = true,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // 2.98 舞台弹窗：五款（星空 + 极光舞台 + 黑胶台 + 频谱台 + 霓虹台），选中即进全屏 Dialog；在舞台上时多一个退出舞台
        if (stagePickerOpen) {
            Dialog(onDismissRequest = { stagePickerOpen = false }) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("舞台", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(12.dp))
                        // 选项：星空；在舞台上时多一个退出舞台
                        // 3.00：舞台名用 StageTemplateNames——动效模板表已不含舞台，LyricTemplateNames 里查不到舞台 id
                        val options = buildList {
                            StageTemplateIds.forEachIndexed { i, id ->
                                add(StageTemplateNames[i] to id)
                            }
                            if (lyricTemplateId in StageTemplateIds) add("退出" to "")
                        }
                        val maxLen = options.maxOf { it.first.length }
                        val columns = when {
                            maxLen > 4 -> 2
                            maxLen > 3 -> 3
                            else -> 4
                        }
                        options.chunked(columns).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { (name, id) ->
                                    val selected = lyricTemplateId == id
                                    Button(
                                        onClick = {
                                            stagePickerOpen = false
                                            if (id.isEmpty()) {
                                                exitStage()
                                            } else {
                                                if (lyricTemplateId !in StageTemplateIds) prevTemplateId = lyricTemplateId
                                                lyricTemplateId = id
                                                lyricFull = false
                                            }
                                            KV.put(HawkConfig.MUSIC_LYRIC_TEMPLATE, lyricTemplateId)
                                        },
                                        // 2.63（主人定）：胶囊统一大小，字不换行
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        ),
                                    ) {
                                        Text(
                                            name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                // 补齐空位，让每行等宽
                                repeat(columns - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }

        // 2.99 全屏 3D 舞台（镜台）：星空 / 极光舞台 / 黑胶台 / 频谱台 / 霓虹台走全屏 Dialog——星空：黑底星空 + 暖橙光晕 + 跟唱歌词；极光：深蓝紫底 + 极光带 + 歌名/封面 + 跟唱歌词；黑胶：封面圆盘慢转 + 唱针；频谱：底部频谱柱；霓虹：霓虹带 + 灯牌歌名；顶栏可切换，返回键与退出钮都回 prevTemplateId。
        if (lyricTemplateId in StageTemplateIds) {
            FullscreenStageDialog(
                template = LyricVisualTemplate.fromId(lyricTemplateId),
                title = state.title,
                artist = state.subtitle,
                artwork = state.artwork,
                lines = state.lyrics,
                lyricPositionMs = lyricPositionMs,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                playing = state.playing,
                songKey = songKey,
                level = stageLiveLevel,
                mood = stageMood,
                festival = stageFestival,
                onSeek = onSeek,
                onExit = exitStage,
                // 2.16：舞台内切换升级成顶栏 ‹ ›：在 StageTemplateIds 里循环（首尾相接），Dialog 不关只换布景；
                // 不动 prevTemplateId（切换后退出舞台仍回进舞台前那个非舞台模板）。
                onSwitchStage = { dir ->
                    val idx = StageTemplateIds.indexOf(lyricTemplateId).takeIf { it >= 0 } ?: 0
                    val next = StageTemplateIds[(idx + dir + StageTemplateIds.size) % StageTemplateIds.size]
                    lyricTemplateId = next
                    KV.put(HawkConfig.MUSIC_LYRIC_TEMPLATE, lyricTemplateId)
                },
            )
        }

        // 播放设置（2.82）：底栏齿轮点开，播放按钮大小四档 + 呼吸方式四档，点了立刻生效，面板不关可以两样一起改
        // 2.83：第三组动效字体颜色（自动/白/黑/主题色）
        // 2.84：面板能滑（isScrollable=true）、组名加大字、四组选项全改成胶囊一排（选中主题主色底）
        // 2.89：变声整组删了（真机上变声不行），面板剩四组
        if (settingsSheet) {
            AVBoxBottomSheet(
                onDismissRequest = { settingsSheet = false },
                title = "播放设置",
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                // 2.84：面板能滑了——之前 isScrollable=false，四组 20 行顶出屏，底下的变声/字体颜色点不到
                isScrollable = true,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 2.90：当前主题 + 每次打开换主题开关，放在面板最顶上。
                    Text(
                        text = "当前主题：" + currentThemeName.ifBlank { "默认" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    SettingsSwitchRow(
                        title = "每次打开换主题",
                        subtitle = "关：同一首歌每次打开主题相同；开：每次打开重新抽取",
                        checked = themeReroll,
                        onCheckedChange = { checked ->
                            themeReroll = checked
                            KV.put(HawkConfig.MUSIC_THEME_REROLL, checked)
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    // 2.84：组名加大字（titleLarge 加粗），选项改成胶囊一排——选中那个是主题主色底，一眼认得出
                    Text(
                        text = "播放胶囊大小",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlayButtonSizeNames.forEachIndexed { index, name ->
                            SettingsChip(
                                text = name,
                                selected = index == buttonSizeIndex,
                                onClick = {
                                    buttonSizeIndex = index
                                    KV.put(HawkConfig.MUSIC_PLAY_BUTTON_SIZE, index)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "呼吸方式",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BreathModeNames.forEachIndexed { index, name ->
                            SettingsChip(
                                text = name,
                                selected = index == breathMode,
                                onClick = {
                                    breathMode = index
                                    KV.put(HawkConfig.MUSIC_BREATH_MODE, index)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "动效字体颜色",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LyricTextColorNames.forEachIndexed { index, name ->
                            SettingsChip(
                                text = name,
                                selected = index == lyricTextColorIndex,
                                onClick = {
                                    lyricTextColorIndex = index
                                    KV.put(HawkConfig.MUSIC_LYRIC_TEXT_COLOR, index)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    // 2.90 第 5 项 5A：动效模板——流光（默认，现状原样）/ 青澜 / 星图 / 霓虹（2.91 替换第 4 款）/ 气泡 / 云阶 / 空间画布 / 雨天 / 四季 / 雾笺 / 町景 / 商籁（2.99 补 ICHIGOMUSIC 11 款里缺的 8 款）；动效关时也不置灰（与“动效字体颜色”组同待遇）
                    Text(
                        text = "动效模板",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LyricTemplateNames.forEachIndexed { index, name ->
                            SettingsChip(
                                text = name,
                                selected = index == LyricTemplateIds.indexOf(lyricTemplateId),
                                onClick = {
                                    val id = LyricTemplateIds[index]
                                    // 3.00：动效模板里已无舞台——这里只会点到 12 款动效模板，舞台只在舞台弹窗里进
                                    lyricTemplateId = id
                                    KV.put(HawkConfig.MUSIC_LYRIC_TEMPLATE, lyricTemplateId)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "辉光包络",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LyricGlowModeNames.forEachIndexed { index, name ->
                            SettingsChip(
                                text = name,
                                selected = index == lyricGlowMode,
                                onClick = {
                                    lyricGlowMode = index
                                    KV.put(HawkConfig.MUSIC_LYRIC_GLOW_MODE, index)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "歌词浮窗",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsChip(
                            text = "开",
                            selected = floatLyricEnabled,
                            onClick = {
                                val ctx = floatLyricContext
                                if (!FloatLyric.hasPermission(ctx)) {
                                    try {
                                        ctx.startActivity(FloatLyric.requestPermissionIntent(ctx))
                                    } catch (ignored: Throwable) {
                                    }
                                    return@SettingsChip
                                }
                                if (FloatLyric.setEnabled(ctx, true)) floatLyricEnabled = true
                            },
                        )
                        SettingsChip(
                            text = "关",
                            selected = !floatLyricEnabled,
                            onClick = {
                                FloatLyric.setEnabled(floatLyricContext, false)
                                floatLyricEnabled = false
                            },
                        )
                    }
                    // 2.95：歌词组——有词时也能打开搜歌词面板（重搜/清除锁定）
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "歌词",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsChip(
                            text = "搜歌词",
                            selected = false,
                            onClick = {
                                settingsSheet = false
                                lyricSearchSheet = true
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // 2.95：搜歌词面板（无歌词空态 + 设置面板“歌词”组都进这里）
        if (lyricSearchSheet) {
            LyricSearchSheet(
                songKey = lyricSongKey,
                title = state.lyricSearchTitle,
                artist = state.lyricSearchArtist,
                platform = state.musicPlatform,
                musicId = state.musicId,
                durationSec = (state.durationMs / 1000L).toInt(),
                onClose = { lyricSearchSheet = false },
                onReloadLyric = onReloadLyric,
            )
        }

        state.castSheet?.let { sheet ->
            CastSheet(sheet) { state.castSheet = null }
        }
    }
}

@Composable
private fun MusicTopBar(
    sourceName: String,
    qualityLabel: String,
    onBack: () -> Unit,
    onQualityClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopBarActionBox(R.drawable.ic_arrow_left, stringResource(R.string.common_back), onClick = onBack)
        Spacer(Modifier.weight(1f))
        // 音质胶囊：点开切档（音乐模式才有）
        // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）。
        if (qualityLabel.isNotEmpty() && !ControlThemeStore.isElementHidden("music_quality")) {
            Box(
                modifier = Modifier
                    .height(40.dp)
                    // 3.07 百变控件：音质胶囊接控件主题（kind=CHIP）；combinedClickable 放
                    // 最外层（点按区含表面内边距），长按调编辑。
                    // 3.13：总开关开时玻璃面不画，只留控制层；关时原样保留。
                    .combinedClickable(
                        onClick = onQualityClick,
                        onLongClick = { ControlEditState.requestEdit("music_quality") },
                    )
                    .then(controlSurfaceModifier("music_quality", ControlElementKind.CHIP))
                    .clip(CapsuleShape)
                    .then(
                        if (ControlThemeStore.shouldDrawOriginalStyle()) {
                            Modifier.glassTopBarSurface(CapsuleShape, MaterialTheme.colorScheme.tertiaryContainer)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = qualityLabel,
                    style = MaterialTheme.typography.labelLarge,
                    // 3.11 字体颜色：总开关开时字走胶囊组字体颜色（默认白字），
                    // 关时走原字色 onTertiaryContainer。
                    color = if (ControlThemeStore.isControlThemeEnabled()) {
                        controlContentColor("music_quality", ControlElementKind.CHIP)
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        if (sourceName.isNotEmpty()) {
            MusicSourcePill(sourceName)
        }
    }
}

@Composable
private fun MusicSourcePill(sourceName: String) {
    Box(
        modifier = Modifier
            .height(40.dp)
            .glassTopBarSurface(CapsuleShape, MaterialTheme.colorScheme.surfaceBright)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = sourceName,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 170.dp),
        )
    }
}

@Composable
private fun MusicBottomActions(
    playMode: MusicPlayMode,
    collected: Boolean,
    onCyclePlayMode: () -> Unit,
    onToggleCollect: () -> Unit,
    onCast: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val modeIcon = when (playMode) {
        MusicPlayMode.SINGLE -> R.drawable.ic_repeat_one
        MusicPlayMode.LIST -> R.drawable.ic_repeat
        MusicPlayMode.ORDER -> R.drawable.ic_order_play
        MusicPlayMode.SHUFFLE -> R.drawable.ic_shuffle_play
    }
    // 3.07 第二阶段 C-edit：底部操作重排 + 隐藏——五段先按
    // 设置页存的顺序排，再去掉已隐藏的（分段形状按渲染后的位置取，
    // 不跟原下标）；全藏了整行不渲染；3.17：三档位置已删，恒居中。
    val bottomOrder = ControlThemeStore.getMusicBottomOrder()
    data class BottomSegment(
        val id: String,
        val iconRes: Int,
        val label: String,
        val active: Boolean,
        val activeColor: Color,
        val onActiveColor: Color,
        val onClick: () -> Unit,
    )
    val allSegments = listOf(
        BottomSegment(
            id = "music_bottom_playmode",
            iconRes = modeIcon,
            label = stringResource(playMode.labelRes),
            active = playMode != MusicPlayMode.ORDER,
            activeColor = MaterialTheme.colorScheme.primary,
            onActiveColor = MaterialTheme.colorScheme.onPrimary,
            onClick = onCyclePlayMode,
        ),
        BottomSegment(
            id = "music_bottom_collect",
            iconRes = if (collected) R.drawable.ic_tab_collect_filled else R.drawable.ic_tab_collect,
            label = stringResource(if (collected) R.string.detail_uncollect else R.string.common_collect),
            active = collected,
            activeColor = MaterialTheme.colorScheme.tertiary,
            onActiveColor = MaterialTheme.colorScheme.onTertiary,
            onClick = onToggleCollect,
        ),
        BottomSegment(
            id = "music_bottom_cast",
            iconRes = R.drawable.ic_detail_cast,
            label = stringResource(R.string.common_cast),
            active = false,
            activeColor = MaterialTheme.colorScheme.primary,
            onActiveColor = MaterialTheme.colorScheme.onPrimary,
            onClick = onCast,
        ),
        BottomSegment(
            id = "music_bottom_queue",
            iconRes = R.drawable.ic_music_queue,
            label = stringResource(R.string.music_episodes),
            active = false,
            activeColor = MaterialTheme.colorScheme.primary,
            onActiveColor = MaterialTheme.colorScheme.onPrimary,
            onClick = onOpenQueue,
        ),
        BottomSegment(
            id = "music_bottom_settings",
            iconRes = R.drawable.player_ic_gear,
            label = "设置",
            active = false,
            activeColor = MaterialTheme.colorScheme.primary,
            onActiveColor = MaterialTheme.colorScheme.onPrimary,
            onClick = onOpenSettings,
        ),
    )
    val byId = allSegments.associateBy { it.id }
    val visibleSegments = bottomOrder
        .mapNotNull { byId[it] }
        .filter { !ControlThemeStore.isElementHidden(it.id) }
    if (visibleSegments.isEmpty()) return
    val segmentCount = visibleSegments.size
    Box(
        modifier = Modifier.fillMaxWidth(),
        // 3.17：三档位置已删，音乐底栏恒居中。
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                // 2.82：多一个设置钮，胶囊加宽一段
                .width(PlaybackControlsWidth + 62.dp)
                .height(66.dp)
                .clip(CapsuleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // for 循环（不用 forEachIndexed）：weight 是 RowScope 扩展，
                // 必须留在 Row 的接收者作用域里，forEach 闭包会丢掉它。
                for ((index, segment) in visibleSegments.withIndex()) {
                    BottomActionItem(
                        iconRes = segment.iconRes,
                        label = segment.label,
                        active = segment.active,
                        activeColor = segment.activeColor,
                        onActiveColor = segment.onActiveColor,
                        shape = segmentShape(index = index, count = segmentCount),
                        onClick = segment.onClick,
                        // 3.07 百变控件：播放模式段 / 收藏段 / 投屏段 / 队列段 / 设置段。
                        controlId = segment.id,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomActionItem(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    activeColor: Color,
    onActiveColor: Color,
    shape: Shape,
    onClick: () -> Unit,
    // 3.07 百变控件：稳定元素 id（调用处写死，如 "music_bottom_cast"）。
    controlId: String,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "bottomActionScale",
    )
    val background by animateColorAsState(
        targetValue = if (active) activeColor else MaterialTheme.colorScheme.surfaceBright,
        animationSpec = tween(durationMillis = 250),
        label = "bottomActionColor",
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .scale(scale)
            .clip(shape)
            // 3.18：总开关开时宿主原底不画——controlButtonModifier 已画统一底
            // （水滴 / 轻透按风格开关），surfaceBright / activeColor 再铺一层
            // 就是两层底；关时走原样。激活信号改走控制层 selected（提亮底 +
            // 选中描边），不丢。
            .then(if (ControlThemeStore.shouldDrawOriginalStyle()) Modifier.background(background) else Modifier)
            // 3.07 百变控件：combinedClickable 同时处理点按与长按（长按调编辑，不吞点按）；
            // 原有按压缩放（interactionSource）与水波纹保留。
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
                onLongClick = { ControlEditState.requestEdit(controlId) },
            )
            // 3.07：只套轻量外观（形状裁剪 + slate 淡底 + 强调色描边），放点按内侧，
            // 不缩点按区；分段形状（segmentShape）仍由外层 clip 保留。
            // 3.19：底栏钮描边恢复——颜色走胶囊描边颜色卡（组 borderColorArgb，0 = 跟随主题
            // 强调色），仍在 controlButtonModifier 同一链里与底同一 bounds、同一形状画，不另起一层。
            .then(controlButtonModifier(controlId, selected = active)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = if (active) onActiveColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

private val SegmentCornerLarge = CornerSize(percent = 50)

private val SegmentCornerSmall = CornerSize(8.dp)

private fun segmentShape(index: Int, count: Int): Shape = when (index) {
    0 -> RoundedCornerShape(
        topStart = SegmentCornerLarge,
        topEnd = SegmentCornerSmall,
        bottomEnd = SegmentCornerSmall,
        bottomStart = SegmentCornerLarge,
    )

    count - 1 -> RoundedCornerShape(
        topStart = SegmentCornerSmall,
        topEnd = SegmentCornerLarge,
        bottomEnd = SegmentCornerLarge,
        bottomStart = SegmentCornerSmall,
    )

    else -> RoundedCornerShape(SegmentCornerSmall)
}

@Composable
private fun MusicCover(artwork: String, side: Dp, playing: Boolean, onSeed: (Int?) -> Unit, onSwatches: (List<Int>) -> Unit) {
    val scope = rememberCoroutineScope()
    val hasArtwork = artwork.isNotEmpty()
    var rotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, hasArtwork) {
        if (!playing || !hasArtwork) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dtMs = (now - last) / 1_000_000f
            last = now
            rotation = (rotation + dtMs * 360f / 20000f) % 360f
        }
    }
    Box(
        modifier = Modifier
            .size(side)
            .clip(if (hasArtwork) CircleShape else RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (hasArtwork) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotation },
                onSuccess = { result ->
                    val image = result.result.image
                    scope.launch {
                        // 同一份图上既算单主色（旧链路），也算多色（内置主题）。
                        val (argb, swatches) = withContext(Dispatchers.Default) {
                            ImagePalette.seedOf(image) to ImagePalette.swatchesOf(image, 5)
                        }
                        onSeed(argb)
                        onSwatches(swatches)
                    }
                },
                onError = {
                    onSeed(null)
                    onSwatches(emptyList())
                },
            )
        } else {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(72.dp),
            )
        }
    }
}

@Composable
private fun MusicInfo(title: String, subtitle: String, themeName: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // 2.90：当前主题名（内置如“绯色子夜 Built-in”，AI 按 AiTheme.name 原值）。
        if (themeName.isNotEmpty()) {
            Text(
                text = themeName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

// 2.99 全屏 3D 舞台（镜台）：星空 / 极光舞台 / 黑胶台 / 频谱台 / 霓虹台的全屏 Dialog。
// 2.16：画布按 template.kvId 分五支（drawStarryStage / drawAuroraStage / drawVinylStage / drawSpectrumStage / drawNeonStage）；
// 歌词跟唱（当前句高亮 + 自动滚动）五款共用；顶栏：左退出、中当前舞台名、右 ‹ › 循环切换。
// 星空画布：黑底星空（确定性种子，亮度不一、少量闪烁、轻微漂移）+ 暖橙光晕（左上大团、右下弱团，跟着音乐呼吸）+ 细网格 + 细线装饰 + 小星点（36 颗，细小空气颗粒）。
// 极光画布：深蓝紫底 + 3 条流动极光带（绿/青/紫）+ 暗星（20 颗、半亮）。
// 歌词：跟唱列表（卡拉 OK 式）：行列表、当前句高亮、自动滚动到当前句、行底暗底；左侧竖排 THEME 只在星空画；歌词同步、切行、底部进度一律不动；暂停时 timeSec 停住、景也停住。
// 2026-12-05：舞台两款（星空 + 极光舞台），演唱会/剧院/沙画/游子归家/武侠已删；散词排版已删（不好看、看不出唱到哪）。
private data class StageStar(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val twinkleSpeed: Float,
    val twinklePhase: Float,
    val driftSpeed: Float,
    val driftPhase: Float,
)

// 2.18 舞台导入视频背景：用户自选视频文件做舞台背景，按舞台 kvId 存（files/stage_video/<kvId>.mp4）。
// 导入是按舞台存的，与歌曲无关：切歌不重置，重启 App 还在；没有导入视频时走原来的 Canvas 画法。
// 视频只做画面：循环、静音，不碰音乐播放；音乐暂停时视频也停住，恢复时续播。
private const val StageVideoDirName = "stage_video"

private fun stageVideoFile(context: Context, kvId: String): File =
    File(File(context.filesDir, StageVideoDirName), "$kvId.mp4")

private fun stageImageFile(context: Context, kvId: String): File =
    File(File(context.filesDir, StageVideoDirName), "$kvId.img")

private fun hasStageVideo(context: Context, kvId: String): Boolean {
    if (!KV.get(HawkConfig.MUSIC_STAGE_VIDEO + kvId, false)) return false
    val f = stageVideoFile(context, kvId)
    return f.exists() && f.length() > 0L
}

// 2.18 舞台歌词颜色：预设五色（白/黑/金/青/粉），默认白色；当前行高亮默认金色（各舞台 activeColor 不动，跟现在一样）。
// 按舞台 kvId 存 KV（值是预设下标），切歌不重置，重启还在；颜色只改歌词文字本身（舞台背景/视频不动）。
private val StageLyricsColorPresets = listOf(
    "白色" to Color.White,
    "黑色" to Color.Black,
    "金色" to Color(0xFFFFD98A),
    "青色" to Color(0xFF22D3EE),
    "粉色" to Color(0xFFFF2D78),
)

private fun stageLyricsColorIndex(kvId: String): Int =
    KV.get(HawkConfig.MUSIC_STAGE_LYRICS_COLOR + kvId, 0).coerceIn(0, StageLyricsColorPresets.lastIndex)

// 2.19 舞台视频缩放倍率：按舞台 kvId 存 KV（Float，默认 1.0 = FIT 完整显示；范围 0.5–3.0）；切歌不重置，重启还在。
private fun stageVideoScale(kvId: String): Float =
    KV.get(HawkConfig.MUSIC_STAGE_VIDEO_SCALE + kvId, 1f).coerceIn(0.5f, 3f)

// 2.28 舞台视频拖动平移：按舞台 kvId 存 KV（两个 Float，默认 0,0）；与倍率一起存，切歌/重启都不丢；
//   倍率回 1.0 时手势把 offset 清零，存的也是 0,0；尺寸变化（旋转）后按新尺寸重钳制，防露出黑边。
private fun stageVideoOffset(kvId: String): Offset =
    Offset(
        KV.get(HawkConfig.MUSIC_STAGE_VIDEO_OFFSET_X + kvId, 0f),
        KV.get(HawkConfig.MUSIC_STAGE_VIDEO_OFFSET_Y + kvId, 0f),
    )

// 2.19 舞台视频背景：前景 FIT 完整显示（不裁切）+ 背景同一视频模糊放大填满舞台（无黑边）；
// 前景支持双指缩放 0.5x–3.0x + 放大后拖动平移，倍率与平移都按舞台存 KV（下次打开舞台还原）。
// 两个 ExoPlayer（一个播放器只能输出到一个 Surface）：前景 PlayerView（SurfaceView）+ 背景 TextureView（走视图层级，Compose blur 才能模糊它；
// SurfaceView 是独立 surface，RenderEffect 模糊不上去）。背景模糊半径 24dp + 黑色遮罩 0.4 压暗，保证前景视频和歌词可读。
// 退出舞台/切到没视频的舞台时释放。只设 volume=0，不调 setAudioAttributes，不抢音频焦点。
@Composable
private fun StageVideoBackground(
    videoFile: File,
    playing: Boolean,
    kvId: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // 前景播放器：FIT 完整显示
    val foregroundPlayer = remember(videoFile) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f // 静音：视频只做画面，音乐走播放引擎
            playWhenReady = playing
            prepare()
        }
    }
    // 背景播放器：同一视频，模糊放大做垫底（与前景错开一点也没关系，模糊后看不出不同步）
    val backgroundPlayer = remember(videoFile) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            playWhenReady = playing
            prepare()
        }
    }
    DisposableEffect(videoFile) {
        onDispose {
            foregroundPlayer.release()
            backgroundPlayer.release()
        }
    }
    LaunchedEffect(playing) {
        foregroundPlayer.playWhenReady = playing
        backgroundPlayer.playWhenReady = playing
    }
    // 2.19：缩放倍率按舞台存 KV（默认 1.0），切歌/重启都不丢；2.28：平移也按舞台存 KV，下次打开舞台还原位置；回到 1.0 时清零。
    var scale by remember(kvId) { mutableFloatStateOf(stageVideoScale(kvId)) }
    var offset by remember(kvId) { mutableStateOf(stageVideoOffset(kvId)) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // 捏完 400ms 后把倍率写 KV（手势进行中不反复写盘）
    LaunchedEffect(scale) {
        delay(400)
        KV.put(HawkConfig.MUSIC_STAGE_VIDEO_SCALE + kvId, scale)
    }
    // 2.28：拖完 400ms 后把平移写 KV（手势进行中不反复写盘；倍率回 1.0 时手势把 offset 清零，这里存的就是 0,0）
    LaunchedEffect(offset) {
        delay(400)
        KV.put(HawkConfig.MUSIC_STAGE_VIDEO_OFFSET_X + kvId, offset.x)
        KV.put(HawkConfig.MUSIC_STAGE_VIDEO_OFFSET_Y + kvId, offset.y)
    }
    // 2.28：按 FIT 显示尺寸算平移上限（放大后的视频始终盖住舞台，不露出黑边）；复用于手势内与尺寸变化后重钳制。
    fun maxPan(s: Float): Offset {
        if (boxSize == IntSize.Zero) return Offset.Zero
        val videoSize = foregroundPlayer.videoSize
        val fitW: Float
        val fitH: Float
        if (videoSize.width > 0 && videoSize.height > 0) {
            val videoAspect = videoSize.width.toFloat() / videoSize.height
            val boxAspect = boxSize.width.toFloat() / boxSize.height
            if (videoAspect > boxAspect) {
                fitW = boxSize.width.toFloat()
                fitH = fitW / videoAspect
            } else {
                fitH = boxSize.height.toFloat()
                fitW = fitH * videoAspect
            }
        } else {
            fitW = boxSize.width.toFloat()
            fitH = boxSize.height.toFloat()
        }
        return Offset(
            ((fitW * s - boxSize.width) / 2f).coerceAtLeast(0f),
            ((fitH * s - boxSize.height) / 2f).coerceAtLeast(0f),
        )
    }
    // 2.28：尺寸变化（旋转/进出全屏）后把已存的平移重钳制进新尺寸，防露出黑边。
    LaunchedEffect(boxSize) {
        if (boxSize != IntSize.Zero && scale > 1.01f) {
            val max = maxPan(scale)
            offset = Offset(
                offset.x.coerceIn(-max.x, max.x),
                offset.y.coerceIn(-max.y, max.y),
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
    ) {
        // 背景：同一视频铺满 + 模糊 + 压暗，填满舞台（无黑边）；TextureView 走视图层级，blur 才生效。
        // key(videoFile)：换视频时重建 TextureView，factory 里把新播放器挂上去（update 里反复挂会每帧新建 Surface）。
        key(videoFile) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { backgroundPlayer.setVideoTextureView(it) }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .blur(24.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f)),
        )
        // 前景：FIT 完整显示 + 双指缩放/拖动平移；手势只挂在视频区，顶栏按钮和歌词在上层照常可点。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(kvId) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(0.5f, 3f)
                        scale = newScale
                        if (newScale > 1.01f && boxSize != IntSize.Zero) {
                            // 按 FIT 显示尺寸钳制平移：放大后的视频始终盖住舞台，不露出黑边
                            val max = maxPan(newScale)
                            offset = Offset(
                                x = (offset.x + pan.x).coerceIn(-max.x, max.x),
                                y = (offset.y + pan.y).coerceIn(-max.y, max.y),
                            )
                        } else {
                            offset = Offset.Zero
                        }
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT // 2.19：完整显示，不裁切
                    }
                },
                update = { it.player = foregroundPlayer },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FullscreenStageDialog(
    template: LyricVisualTemplate,
    title: String,
    artist: String,
    artwork: String,
    lines: List<LyricLine>,
    lyricPositionMs: Long,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    songKey: String,
    level: Float, // 3.5x：可视化音量（播放页上提），光束/光晕/歌词辉光跟音乐走
    mood: SongMood, // 3.5x：跟歌走的氛围（封面取色）
    festival: FestivalMood?, // 3.5x：节日氛围（春节/圣诞窗口内才有）
    onSeek: (Long) -> Unit,
    onExit: () -> Unit,
    // 2.16：舞台内切换升级成顶栏 ‹ ›：dir = -1 上一款 / +1 下一款，在 StageTemplateIds 里循环（首尾相接）。
    onSwitchStage: (Int) -> Unit,
) {
    // 平滑时钟（复用 visualizer 的做法）：400ms tick 之间用帧时钟自己推，暂停停住，切歌/Seek 重锚。
    // 2.56 性能：帧时钟只写 State、不在组合里读——画布在绘制阶段读、歌词用 derivedStateOf
    // 只在换字/换行时重组，顶栏/进度不再每帧跟着重组（原来整棵舞台树 60fps 重组 = 打顿）。
    var anchorPos by remember { mutableStateOf(lyricPositionMs) }
    var anchorNanos by remember { mutableStateOf(0L) }
    val displayPosState = remember { mutableLongStateOf(lyricPositionMs) }
    LaunchedEffect(lyricPositionMs) {
        // 2.64 修打顿（主人报歌词停顿舞台跟着顿）：位置 tick 每几百毫秒
        // 回报一次且略滞后帧时钟，原来每次 tick 都把时钟拉回去 = 顿一下。
        // 现在只在偏差大（切歌/Seek，>800ms）时重锚，小偏差让帧时钟
        // 平滑走，舞台和歌词都不顿。
        val drift = lyricPositionMs - displayPosState.longValue
        if (kotlin.math.abs(drift) > 800L) {
            anchorPos = lyricPositionMs
            anchorNanos = System.nanoTime()
            displayPosState.longValue = lyricPositionMs
        }
    }
    LaunchedEffect(playing) {
        anchorNanos = 0L
        anchorPos = lyricPositionMs
        displayPosState.longValue = lyricPositionMs
        if (!playing) return@LaunchedEffect
        while (true) {
            withFrameNanos { nanos ->
                if (anchorNanos == 0L) {
                    anchorNanos = nanos
                    anchorPos = lyricPositionMs
                }
                displayPosState.longValue = anchorPos + (nanos - anchorNanos) / 1_000_000
            }
        }
    }
    val current by remember(lines) { derivedStateOf { lyricIndex(lines, displayPosState.longValue) } }
    // 2.29：画布里画歌词字用的测量器（流星雨粒子、环游轨道都要量字宽）
    val textMeasurer = rememberTextMeasurer()
    // 3.5x 律动：音量再平滑一档（attack 快、decay 柔），光束/光晕/歌词辉光都吃这个值；暂停时归零、景跟着静下来
    val smoothLevelState = animateFloatAsState(
        targetValue = if (playing) level.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(120),
        label = "stageLevel",
    )

    val context = LocalContext.current
    val stageScope = rememberCoroutineScope()
    // 2.18：该舞台的导入视频（有则播视频背景，无则走 Canvas）；导入/清除后 version+1 刷新。
    var stageVideoVersion by remember { mutableStateOf(0) }
    // 2.18：该舞台的歌词文字颜色（默认白色预设）；选色后写 KV + 刷新，切歌/重启都不丢（按 kvId 存）。
    var lyricsColorIndex by remember(template.kvId) {
        mutableStateOf(stageLyricsColorIndex(template.kvId))
    }
    val lyricsTextColor = StageLyricsColorPresets[lyricsColorIndex].second
    var showLyricsColorPicker by remember { mutableStateOf(false) }
    val stageVideo = remember(template.kvId, stageVideoVersion) {
        if (hasStageVideo(context, template.kvId)) stageVideoFile(context, template.kvId) else null
    }
    // 2.76（主人定）：舞台背景图片也能导入
    val stageImage = remember(template.kvId, stageVideoVersion) {
        stageImageFile(context, template.kvId).takeIf { it.exists() && it.length() > 0L }
    }
    // 2.18 导入视频背景：系统文件选择器（video/*），复制到 files/stage_video/<kvId>.mp4，同名覆盖即替换。
    val stageVideoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stageScope.launch {
            // 2.18：格式 MP4 优先，ExoPlayer 支持的 WebM/MKV 等常见格式也行；分辨率 720p/1080p 都行；时长不限（10–30 秒短循环效果最好）；
            // 文件大小不设硬上限，导入即复制到 App 私有目录，大文件占存储——成功提示里带上大小。
            val importedBytes = withContext(Dispatchers.IO) {
                runCatching {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    val target = if (mime.startsWith("image/")) stageImageFile(context, template.kvId) else stageVideoFile(context, template.kvId)
                    target.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("打不开选中的视频")
                    if (target.exists() && target.length() > 0L) target.length() else -1L
                }.getOrElse { -1L }
            }
            if (importedBytes <= 0L) {
                Toast.makeText(context, "视频导入失败", Toast.LENGTH_SHORT).show()
                return@launch
            }
            KV.put(HawkConfig.MUSIC_STAGE_VIDEO + template.kvId, true)
            stageVideoVersion++
            Toast.makeText(context, "已导入背景（%.1f MB）".format(importedBytes / (1024f * 1024f)), Toast.LENGTH_SHORT).show()
        }
    }

    // 2.16：舞台五款——星空 / 极光 / 黑胶 / 频谱 / 霓虹；2.18：变装秀、维密秀已删，回到五款。
    val stageBackground = when (template.kvId) {
        "jiguangwutai" -> Color(0xFF101736) // 极光：深蓝紫底
        "heijiao" -> darkenStageColor(mood.accent ?: Color(0xFF1A1A22), 0.25f) // 黑胶：封面主色压暗
        "pinpu" -> Color(0xFF0B0B18) // 频谱：深蓝黑底
        "nihongwutai" -> Color(0xFF050510) // 霓虹：近黑底
        "xuehuawutai" -> Color(0xFF0A1428) // 雪花：冬夜深蓝底
        else -> Color.Black // 星空：黑底
    }
    // 3.5x 舞台主色：纵深光晕/地板反光/暗角都吃这个色，不再只用平色底
    val stageAccent = when (template.kvId) {
        "jiguangwutai" -> mood.accent?.let { mixStageColor(Color(0xFF8B5CF6), it, 0.25f) } ?: Color(0xFF8B5CF6) // 极光：紫，往封面主色轻偏
        "heijiao" -> mood.accent ?: Color(0xFFFFB74D) // 黑胶：封面主色
        "pinpu" -> Color(0xFF22D3EE) // 频谱：青
        "nihongwutai" -> Color(0xFFFF2D78) // 霓虹：品红
        "xuehuawutai" -> Color(0xFFBFE3FF) // 雪花：冰蓝
        else -> Color(0xFFFFB74D) // 星空：暖橙
    }
    // 星空：确定性种子（同首歌每次打开布局一致）
    val starCount = 22 // 2.16：36 → 22，更大一点、更慢闪，弱化碎星
    val stars = remember(songKey, starCount) {
        val rnd = Random(songKey.hashCode().toLong())
        List(starCount) {
            StageStar(
                x = rnd.nextFloat(),
                y = rnd.nextFloat(),
                radiusDp = 1.2f + rnd.nextFloat() * 2.0f,
                baseAlpha = 0.35f + rnd.nextFloat() * 0.65f,
                twinkleSpeed = 0.4f + rnd.nextFloat() * 1.2f,
                twinklePhase = rnd.nextFloat() * 6.28f,
                driftSpeed = 0.03f + rnd.nextFloat() * 0.09f,
                driftPhase = rnd.nextFloat() * 6.28f,
            )
        }
    }
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black) // 3.5x：平色底改画布纵深渐变（drawStageDepth），黑底只作垫底
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 2.16：画布按 template.kvId 分五支；歌词层在下面，与画布无关。
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 2.56：帧时钟/音量在绘制阶段读，只触发重画、不触发重组。
                val pos = displayPosState.longValue
                val timeSec = pos / 1000f
                val smoothLevel = smoothLevelState.value
                val cur = lyricIndex(lines, pos)
                when (template.kvId) {
                    "jiguangwutai" -> drawAuroraStage(size.width, size.height, timeSec, smoothLevel, mood, stageBackground, stageAccent, stars, template, songKey, lines, cur, pos)
                    "heijiao" -> drawVinylStage(size.width, size.height, timeSec, smoothLevel, mood, festival, stageBackground, stageAccent)
                    "pinpu" -> drawSpectrumStage(size.width, size.height, timeSec, smoothLevel, mood, stageBackground, stageAccent, template, songKey, lines, cur, pos, textMeasurer)
                    "nihongwutai" -> drawNeonStage(size.width, size.height, timeSec, smoothLevel, mood, festival, stageBackground, stageAccent, template, songKey, lines, cur, pos, textMeasurer)
                    "xuehuawutai" -> drawSnowStage(size.width, size.height, timeSec, smoothLevel)
                    else -> drawStarryStage(size.width, size.height, timeSec, smoothLevel, mood, festival, stageBackground, stageAccent, stars, template, songKey, cur)
                }
                // 2.56 枫叶：只加神光一个舞台（Jack 定），歌词上方飘，画在布景之上、歌词之下
                if (template.kvId == "jiguangwutai") {
                    drawMapleLeaves(size.width, size.height, timeSec, songKey)
                }
            }
            // 歌词：跟唱列表（卡拉 OK 式）——行列表、当前句高亮、自动滚动到当前句、行底暗底保证可读；
            // 散词排版已删（不好看、看不出唱到哪）。五款共用同一套跟唱列表，只换排版与当前句颜色。
            if (stageVideo != null || stageImage != null) {
                // 2.18：有导入视频时，视频盖在画布上做背景（画布留作视频播不出来时的垫底），
                // 歌词用底部布局盖在视频上；原来的人物/模特内容不画（视频里已经有人）。
                if (stageImage != null) {
                    val bmp = remember(stageImage, stageVideoVersion) {
                        runCatching { android.graphics.BitmapFactory.decodeFile(stageImage.absolutePath) }.getOrNull()
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else if (stageVideo != null) {
                    StageVideoBackground(
                        videoFile = stageVideo,
                        playing = playing,
                        kvId = template.kvId,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // 底部深色渐变罩（歌词可读）
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.32f)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Black.copy(alpha = 0.70f),
                                ),
                            ),
                        ),
                )
                // 歌词：下沿，当前句跟舞台主色
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                        .padding(bottom = 92.dp)
                        .fillMaxHeight(0.30f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StageFollowLyrics(
                        lines = lines,
                        current = current,
                        activeColor = stageAccent,
                        textColor = lyricsTextColor,
                        onSeekLine = { onSeek(it) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
            when (template.kvId) {
                "jiguangwutai" -> {
                    // 2.30 神光：画布即舞台（背景随行变色 + 光束 + 雾光），歌词居中三行（演示式）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(top = 8.dp, bottom = 92.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StageLyricCenter(
                            lines = lines,
                            current = current,
                            displayPos = displayPosState,
                            level = smoothLevelState,
                            glowColor = Color(0xFFB18CFF),
                            textColor = lyricsTextColor,
                            onSeekLine = { onSeek(it) },
                            modifier = Modifier.fillMaxWidth(),
                            contextLines = 3,
                        )
                    }
                }
                "heijiao" -> {
                    // 黑胶：大封面圆盘慢转 + 唱针 + 外圈光环；歌词在下半区
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(top = 8.dp, bottom = 92.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.weight(0.58f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            VinylDisc(
                                artwork = artwork,
                                playing = playing,
                                displayPos = displayPosState,
                                level = smoothLevelState,
                                accent = stageAccent,
                                // 2.29：唱针跟随播放进度往里走（外圈 -32° → 内圈 -44°）
                                progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                            )
                        }
                        StageLyricCenter(
                            lines = lines,
                            current = current,
                            displayPos = displayPosState,
                            level = smoothLevelState,
                            glowColor = Color(0xFFFFD98A),
                            textColor = lyricsTextColor,
                            onSeekLine = { onSeek(it) },
                            modifier = Modifier.weight(0.42f).fillMaxWidth(),
                        )
                    }
                }
                "pinpu", "xuehuawutai" -> {
                    // 2.30 流星雨 + 波纹：画布即舞台（星、流星、涟漪、粒子），歌词居中三行（演示式）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(top = 8.dp, bottom = 92.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StageLyricCenter(
                            lines = lines,
                            current = current,
                            displayPos = displayPosState,
                            level = smoothLevelState,
                            glowColor = Color(0xFF7DD7FF),
                            textColor = lyricsTextColor,
                            onSeekLine = { onSeek(it) },
                            modifier = Modifier.fillMaxWidth(),
                            contextLines = 2,
                        )
                    }
                }
                "nihongwutai" -> {
                    // 2.30 环游 + 皮肤：画布即舞台（椭圆轨道歌词句 + 中心光晕），歌词居中三行、当前句流动金粉渐变字
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(top = 8.dp, bottom = 92.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StageLyricCenter(
                            lines = lines,
                            current = current,
                            displayPos = displayPosState,
                            level = smoothLevelState,
                            glowColor = Color(0xFF67E8F9),
                            textColor = lyricsTextColor,
                            onSeekLine = { onSeek(it) },
                            modifier = Modifier.fillMaxWidth(),
                            skinGradient = true,
                        )
                    }
                }
                else -> {
                    // 星空：跟唱歌词居中大区
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(bottom = 92.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StageFollowLyrics(
                            lines = lines,
                            current = current,
                            activeColor = Color(0xFFFFD98A),
                            textColor = lyricsTextColor,
                            onSeekLine = { onSeek(it) },
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f),
                        )
                    }
                }
            }
            }
            // 3.48 星空左侧竖排 THEME（视频同款，左缘竖字）
            if (template.id == 6) {
                Column(
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    "[THEME]".forEach { ch ->
                        Text(
                            text = ch.toString(),
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 11.sp,
                        )
                    }
                }
            }
            // 2.18：有导入视频时顶栏背后加一道深色渐变罩（亮背景视频上白字顶栏看不清）。
            if (stageVideo != null || stageImage != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }
            // 2.16 舞台顶栏：左退出、中当前舞台名、右 ‹ › 上一款/下一款（StageTemplateIds 里循环，首尾相接）；
            // Dialog 不关，只换布景。2.15 的“切换舞台”钮按顶栏方案改掉，不留两个切换入口。
            // 2.54/2.55：五个胶囊按字数匀称分整行（退出1.0、歌词颜色/导入视频1.55、«/»0.65 收窄让给四字，Jack 定字多胶囊大一点）；原来按内容宽度排，
            // 控件主题 sizeScale/系统字号一大就溢出——胶囊互相叠、» 被挤出屏外、舞台名挤没。
            // 舞台名那行字本来就被挤没了，这次拿掉，整行只放五个胶囊。
            Row(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 12.dp, start = 8.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左：退出（3.07 百变控件：接控件主题，长按调编辑；隐藏后不渲染，舞台内仍可按返回键退出）
                if (!ControlThemeStore.isElementHidden("music_stage_exit")) {
                    ControlButton(
                        buttonId = "music_stage_exit",
                        onClick = onExit,
                        modifier = Modifier.weight(1f).height(48.dp),
                        onLongPress = { ControlEditState.requestEdit("music_stage_exit") },
                        contentPaddingOverride = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "退出",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                // 2.18 歌词颜色：点开选歌词文字颜色（白/黑/金/青/粉），按舞台存；当前行高亮仍走各舞台 activeColor（默认金色）。
                ControlButton(
                    buttonId = "music_stage_lyrics_color",
                    onClick = { showLyricsColorPicker = true },
                    modifier = Modifier.weight(1.55f).height(48.dp),
                    contentPaddingOverride = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "歌词颜色",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 2.18 舞台视频背景：同一个位置，导入/清除二选一；导入后同名覆盖即替换，再导就是换视频。
                ControlButton(
                    buttonId = "music_stage_video_bg",
                    onClick = {
                        if (stageVideo == null && stageImage == null) {
                            stageVideoLauncher.launch("*/*")
                        } else {
                            stageScope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { stageVideoFile(context, template.kvId).delete(); stageImageFile(context, template.kvId).delete() }
                                }
                                KV.delete(HawkConfig.MUSIC_STAGE_VIDEO + template.kvId)
                                stageVideoVersion++
                                Toast.makeText(context, "已清除视频背景", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier.weight(1.55f).height(48.dp),
                    contentPaddingOverride = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (stageVideo == null && stageImage == null) "导入背景" else "清除背景",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ControlButton(
                    buttonId = "music_stage_prev",
                    onClick = { onSwitchStage(-1) },
                    modifier = Modifier.weight(0.65f).height(48.dp),
                    contentPaddingOverride = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "«",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                ControlButton(
                    buttonId = "music_stage_next",
                    onClick = { onSwitchStage(1) },
                    modifier = Modifier.weight(0.65f).height(48.dp),
                    contentPaddingOverride = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "»",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            // 底部细进度（复用波形进度条）
            MusicWaveProgress(
                positionMs = positionMs,
                durationMs = durationMs,
                waveSeed = songKey.hashCode(),
                playing = playing,
                onSeek = onSeek,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            )
            // 2.18 歌词颜色选择器：五色预设圆点 + 名字，点中即按舞台存 KV（切歌不重置，重启还在）。
            if (showLyricsColorPicker) {
                Dialog(onDismissRequest = { showLyricsColorPicker = false }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text("歌词颜色", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "歌词文字颜色（当前行高亮仍是金色）；按舞台保存",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                StageLyricsColorPresets.forEachIndexed { index, (name, color) ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                                .border(
                                                    width = if (index == lyricsColorIndex) 3.dp else 1.dp,
                                                    color = if (index == lyricsColorIndex) MaterialTheme.colorScheme.primary else Color.Gray,
                                                    shape = CircleShape,
                                                )
                                                .clickable {
                                                    lyricsColorIndex = index
                                                    KV.put(HawkConfig.MUSIC_STAGE_LYRICS_COLOR + template.kvId, index)
                                                    showLyricsColorPicker = false
                                                },
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(name, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showLyricsColorPicker = false }) {
                                    Text("关闭")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 2.16 黑胶圆盘：封面圆盘慢转（timeSec * 12°，暂停停住）+ 唱片纹 + 外圈呼吸光环 + 唱针（播放搭上、暂停抬起）。
// 唱针几何：支点在圆盘右上外，臂长 150dp；播放 -38° 时针尖落在盘面纹上（距盘心约 55dp），暂停 +10° 时针尖摆出盘外。
@Composable
private fun VinylDisc(
    artwork: String,
    playing: Boolean,
    displayPos: State<Long>,
    level: State<Float>,
    accent: Color,
    progress: Float = 0f, // 2.29：播放进度 0..1，唱针角度跟随往里走
    modifier: Modifier = Modifier,
) {
    val discSize = 272.dp
    // 唱针角度：播放搭上，角度随进度从外圈 -32° 走到内圈 -44°；暂停抬起 +10°，平滑过渡
    val needleAngleState = animateFloatAsState(
        targetValue = if (playing) (-32f - 12f * progress.coerceIn(0f, 1f)) else 10f,
        animationSpec = tween(600),
        label = "vinylNeedle",
    )
    Box(
        modifier = modifier.size(discSize + 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 外圈光环：随 level 呼吸 + 细环
        Canvas(modifier = Modifier.fillMaxSize()) {
            val level = level.value
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = (0.22f + level * 0.22f).coerceIn(0f, 0.5f)),
                        accent.copy(alpha = 0.06f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = r,
                ),
                radius = r,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.18f + level * 0.12f),
                radius = r * 0.94f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        // 圆盘：封面 + 唱片纹 + 中心标签，整体慢转
        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer { rotationZ = displayPos.value / 1000f * 12f }
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (artwork.isNotEmpty()) {
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0xFF1C1C22)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(64.dp),
                    )
                }
            }
            // 唱片纹：几圈细同心圆，淡白；中心标签 + 唱片孔
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                listOf(0.42f, 0.58f, 0.74f, 0.88f).forEach { f ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = r * f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
                drawCircle(color = accent.copy(alpha = 0.85f), radius = 24.dp.toPx(), center = center)
                drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = 4.dp.toPx(), center = center)
            }
        }
        // 唱针：右上支点，臂 8×150dp，绕顶端旋转；播放搭上、暂停抬起
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-24).dp, y = 4.dp)
                .size(8.dp, 150.dp)
                .graphicsLayer {
                    rotationZ = needleAngleState.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
        ) {
            // 臂杆
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFD8D8E0), RoundedCornerShape(4.dp)),
            )
            // 支点圆（在旋转原点上，转了也不动）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-8).dp)
                    .size(20.dp)
                    .background(Color(0xFF3A3A44), CircleShape),
            )
            // 针头
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(14.dp)
                    .background(accent, CircleShape),
            )
        }
    }
}

// 舞台跟唱歌词（卡拉 OK 式）：行列表、当前句高亮（更亮、暖金/极光绿、加粗稍大）、自动滚动让当前句
// 保持在可视区中部附近；用户手动拖动后 5 秒内不自动跟随；每行底下加半透明暗底，星空/极光花背景上也读得清。
// 同步用现成的 current（lyricIndex + displayPos），不另写同步逻辑；点行跳播（onSeekLine）。
// 2.30：星空专用（散词排版已删：不好看、看不出唱到哪）；其余四款舞台改用 StageLyricCenter（演示式居中三行）。
@Composable
private fun StageFollowLyrics(
    lines: List<LyricLine>,
    current: Int,
    activeColor: Color,
    onSeekLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White, // 2.18：歌词文字颜色（按舞台存，默认白色）；当前行仍用 activeColor 高亮（默认金色）
) {
    val listState = rememberLazyListState()
    var userScrolledAt by remember { mutableLongStateOf(0L) }
    var viewportH by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collectLatest { interaction ->
            if (interaction is DragInteraction.Stop || interaction is DragInteraction.Cancel) {
                userScrolledAt = System.currentTimeMillis()
            }
        }
    }
    LaunchedEffect(current, viewportH) {
        if (current < 0 || lines.isEmpty() || viewportH == 0) return@LaunchedEffect
        if (System.currentTimeMillis() - userScrolledAt < 5000L) return@LaunchedEffect
        // 当前句居中附近：行高按 54dp 估，目标行顶 = 视口一半 − 半行
        val itemH = with(density) { 54.dp.toPx() }
        val offset = (viewportH / 2f - itemH / 2f).toInt()
        listState.animateScrollToItem(current, scrollOffset = -offset)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.onSizeChanged { viewportH = it.height },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        itemsIndexed(lines) { index, line ->
            val active = index == current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = line.text,
                    style = if (active) {
                        MaterialTheme.typography.titleMedium.copy(fontSize = 22.sp)
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    color = if (active) activeColor else textColor.copy(alpha = 0.55f),
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(
                            // 2.18：深色圆角底保持；只有黑色文字配浅色底（否则在暗视频上看不清），其余颜色仍是深色底。
                            color = if (!active && textColor == Color.Black) Color.White.copy(alpha = 0.40f)
                            else Color.Black.copy(alpha = if (active) 0.45f else 0.30f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable { onSeekLine(line.timeMs) },
                )
            }
        }
    }
}

// 2.30：演示式居中歌词层（按五大平台演示页重做）：上一句暗淡、当前句居中大字（衬线体）、
// 下一句暗淡；当前句逐字点亮（唱到的字变白带辉光、正唱的字抬升放大），整句跟音量起伏轻缩放；
// 点上一句/当前句/下一句跳播。skinGradient=true 时当前句唱到的字用流动金粉渐变（酷我歌词皮肤）。
// 2.31：扩到 5 行（上两句/上一句/当前句/下一句/下两句，外两行更小更暗）+ 换行时整组淡入上滑（歌词动效）。
@Composable
private fun StageLyricCenter(
    lines: List<LyricLine>,
    current: Int,
    displayPos: State<Long>,
    level: State<Float>,
    glowColor: Color,
    textColor: Color = Color.White, // 2.52：歌词文字颜色（歌词颜色设置）；当前行发光仍走 glowColor
    onSeekLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    skinGradient: Boolean = false,
    contextLines: Int = 1, // 2.32：上下文行数（1 = 上/当/下 3 行，2 = 再各加一行共 5 行，3 = 再各加一行共 7 行）
) {
    // 副歌/高潮缩放移到下面 Row 的 graphicsLayer 里读 level（图层阶段，不触发重组）
    // 皮肤渐变流动（3.2 秒一圈，演示同款）
    val skinFlow = rememberInfiniteTransition(label = "skinFlow")
    val flow by skinFlow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable<Float>(
            animation = tween<Float>(3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "skinFlowValue",
    )
    // 正唱的字抬升量（演示：-0.09em）
    val liftPx = with(LocalDensity.current) { -0.09f * 26.sp.toPx() }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // 换行时整组淡入 + 上滑（300ms，歌词动效）
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                (fadeIn(animationSpec = tween<Float>(300)) + slideInVertically(animationSpec = tween<IntOffset>(300)) { it / 6 }) togetherWith
                    (fadeOut(animationSpec = tween<Float>(300)) + slideOutVertically(animationSpec = tween<IntOffset>(300)) { -it / 6 })
            },
            label = "lyricLines",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) { cur ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // 上三句（更暗更小，点行跳播；contextLines=3 时才显示）
                val prev3 = if (contextLines >= 3) lines.getOrNull(cur - 3) else null
                if (prev3 != null) {
                    Text(
                        text = prev3.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 11.sp,
                        ),
                        color = textColor.copy(alpha = 0.22f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp)
                            .clickable { onSeekLine(prev3.timeMs) },
                    )
                }
                // 上两句（更暗更小，点行跳播；contextLines=2 时才显示）
                val prev2 = if (contextLines >= 2) lines.getOrNull(cur - 2) else null
                if (prev2 != null) {
                    Text(
                        text = prev2.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 13.sp,
                        ),
                        color = textColor.copy(alpha = 0.30f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp)
                            .clickable { onSeekLine(prev2.timeMs) },
                    )
                }
                // 上一句（暗淡）
                val prev = lines.getOrNull(cur - 1)
                if (prev != null) {
                    Text(
                        text = prev.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 15.sp,
                        ),
                        color = textColor.copy(alpha = 0.42f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp)
                            .clickable { onSeekLine(prev.timeMs) },
                    )
                }
                // 当前句（逐字点亮）
                val line = lines.getOrNull(cur)
                if (line != null) {
                    val chars = remember(line) { line.text.toList() }
                    val charStarts = remember(lines, cur) { lyricCharStartTimes(line, lines, cur) }
                    // 正唱的字：最后一个已起唱的字。2.56：derivedStateOf 只在换字时才重组，
                    // 不再每帧重组整行逐字 Text（带辉光阴影，逐帧重画 = 打顿）。
                    val singing by remember(lines, cur) {
                        derivedStateOf {
                            val pos = displayPos.value
                            var sIdx = -1
                            charStarts.indices.forEach { i -> if (pos >= charStarts[i]) sIdx = i }
                            sIdx
                        }
                    }
                    // 行太长时字号缩小，免得一行放不下（中文歌词行一般 ≤15 字）
                    val fontSize = when {
                        chars.size > 14 -> 20.sp
                        chars.size > 10 -> 23.sp
                        else -> 26.sp
                    }
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                // 副歌/高潮：音量冲高时整句跳得更明显（演示：副歌 0.045、平时 0.025）
                                val lvl = level.value
                                val lineScale = 1f + lvl * (if (lvl > 0.72f) 0.045f else 0.025f)
                                scaleX = lineScale; scaleY = lineScale
                            }
                            .clickable { onSeekLine(line.timeMs) },
                    ) {
                        chars.forEachIndexed { i, ch ->
                            val sung = i <= singing
                            val isSinging = i == singing
                            val brush = if (skinGradient && sung) {
                                // 流动金粉渐变（演示：金 #ffd76e → 粉 #ff9d7a → 品红 #ff7ac0 → 金）
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFFFFD76E), Color(0xFFFF9D7A), Color(0xFFFF7AC0), Color(0xFFFFD76E)),
                                    start = Offset(flow * 240f - 120f, 0f),
                                    end = Offset(flow * 240f + 120f, 0f),
                                )
                            } else null
                            val charStyle = TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                fontSize = fontSize,
                                color = if (sung) textColor else textColor.copy(alpha = 0.34f),
                                shadow = if (sung) Shadow(
                                    color = glowColor,
                                    blurRadius = if (isSinging) 30f else 14f,
                                ) else null,
                            )
                            Text(
                                text = ch.toString(),
                                style = if (brush != null) charStyle.copy(brush = brush) else charStyle,
                                modifier = Modifier.graphicsLayer {
                                    if (isSinging) {
                                        translationY = liftPx
                                        scaleX = 1.14f
                                        scaleY = 1.14f
                                    }
                                },
                            )
                        }
                    }
                }
                // 下一句（暗淡）
                val next = lines.getOrNull(cur + 1)
                if (next != null) {
                    Text(
                        text = next.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 15.sp,
                        ),
                        color = textColor.copy(alpha = 0.42f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clickable { onSeekLine(next.timeMs) },
                    )
                }
                // 下两句（更暗更小；contextLines=2 时才显示）
                val next2 = if (contextLines >= 2) lines.getOrNull(cur + 2) else null
                if (next2 != null) {
                    Text(
                        text = next2.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 13.sp,
                        ),
                        color = textColor.copy(alpha = 0.30f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clickable { onSeekLine(next2.timeMs) },
                    )
                }
                // 下三句（更暗更小；contextLines=3 时才显示）
                val next3 = if (contextLines >= 3) lines.getOrNull(cur + 3) else null
                if (next3 != null) {
                    Text(
                        text = next3.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 11.sp,
                        ),
                        color = textColor.copy(alpha = 0.22f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clickable { onSeekLine(next3.timeMs) },
                    )
                }
            }
        }
    }
}

// 2.56 性能：舞台装饰的种子参数（星/粒子/蒲公英/烟雾/尘点）原来每帧新建 Random 重算一遍，
// 现在按歌缓存 FloatArray，帧内只读；文字布局（星座名/轨道歌词）原来每帧 measure，
// 现在缓存 TextLayoutResult 只换颜色画。都在主线程绘制里用，无并发问题。
private object StageSeedCache {
    private val map = HashMap<String, FloatArray>()
    fun get(key: String, size: Int, fill: (FloatArray) -> Unit): FloatArray {
        map[key]?.let { if (it.size == size) return it }
        if (map.size > 128) map.clear()
        val arr = FloatArray(size)
        fill(arr)
        map[key] = arr
        return arr
    }
}

private object StageTextCache {
    private val map = HashMap<String, TextLayoutResult>()
    fun layout(measurer: TextMeasurer, text: String, style: TextStyle): TextLayoutResult {
        val key = text + "|" + style.fontSize.value + "|" + style.fontFamily + "|" + style.fontWeight
        map[key]?.let { return it }
        if (map.size > 256) map.clear()
        val result = measurer.measure(text, style)
        map[key] = result
        return result
    }
}

// 2.56 枫叶（Jack 要加在歌词上面）：只在神光舞台，画布层画、歌词层之下；
// 叶子从屏顶飘落到歌词上方淡出，左右摇摆 + 翻转，像秋天落叶。形状是手绘枫叶多边形（单位坐标）。
private val MapleLeafPath: Path by lazy {
    // 单位枫叶：中心 (0,0)，叶尖朝上，半径 1；五裂片 + 叶柄
    val pts = listOf(
        0.00f to -1.00f, 0.14f to -0.62f, 0.38f to -0.86f, 0.36f to -0.48f,
        0.78f to -0.62f, 0.62f to -0.24f, 0.95f to -0.10f, 0.58f to 0.08f,
        0.72f to 0.42f, 0.34f to 0.30f, 0.30f to 0.66f, 0.07f to 0.44f,
        0.05f to 0.95f, -0.05f to 0.95f, -0.07f to 0.44f, -0.30f to 0.66f,
        -0.34f to 0.30f, -0.72f to 0.42f, -0.58f to 0.08f, -0.95f to -0.10f,
        -0.62f to -0.24f, -0.78f to -0.62f, -0.36f to -0.48f, -0.38f to -0.86f,
        -0.14f to -0.62f,
    )
    Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }
}

private fun DrawScope.drawMapleLeaves(width: Float, height: Float, timeSec: Float, songKey: String) {
    if (width <= 0f || height <= 0f) return
    val count = 14
    // 每片：baseX、周期、相位、大小dp、摇摆幅、摇摆速、旋转速、颜色号
    val params = StageSeedCache.get("maple|$songKey", count * 8) { arr ->
        repeat(count) { k ->
            val r = Random(songKey.hashCode() * 41L + k * 269L)
            val o = k * 8
            arr[o] = 0.04f + r.nextFloat() * 0.92f
            arr[o + 1] = 9f + r.nextFloat() * 7f
            arr[o + 2] = r.nextFloat()
            arr[o + 3] = 10f + r.nextFloat() * 12f
            arr[o + 4] = 24f + r.nextFloat() * 36f
            arr[o + 5] = 0.5f + r.nextFloat() * 0.6f
            arr[o + 6] = (r.nextFloat() - 0.5f) * 90f
            arr[o + 7] = (k % 4).toFloat()
        }
    }
    val colors = listOf(Color(0xFFE4572E), Color(0xFFF2A03D), Color(0xFFC1272D), Color(0xFFE8833A))
    repeat(count) { k ->
        val o = k * 8
        val progress = (timeSec / params[o + 1] + params[o + 2]) % 1f
        // 从屏顶上方落到歌词上方（约 48% 屏高）淡出，不挡歌词
        val cy = height * (-0.06f + progress * 0.54f)
        val cx = width * params[o] + sin(timeSec * params[o + 5] + k * 1.9f) * params[o + 4].dp.toPx()
        val fade = (progress / 0.10f).coerceIn(0f, 1f) * ((1f - progress) / 0.18f).coerceIn(0f, 1f)
        if (fade <= 0.01f) return@repeat
        val sizePx = params[o + 3].dp.toPx()
        val rot = timeSec * params[o + 6] + k * 37f
        // 翻转：横向缩放正弦变化，像叶子在空中翻面
        val flip = 0.35f + 0.65f * kotlin.math.abs(sin(timeSec * params[o + 5] * 1.7f + k * 2.3f))
        withTransform({
            translate(cx, cy)
            rotate(rot)
            scale(sizePx * flip, sizePx)
        }) {
            drawPath(
                path = MapleLeafPath,
                color = colors[params[o + 7].toInt()].copy(alpha = 0.88f * fade),
            )
        }
    }
}

// 2.16 星空画布（从 FullscreenStageDialog 抽出）：纵深打底 + 大团暖光晕 + 近景光粒 + 星点（22 颗，更大、更慢闪）+ 星座线 + 流星。
private fun DrawScope.drawStarryStage(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    festival: FestivalMood?,
    base: Color,
    accent: Color,
    stars: List<StageStar>,
    template: LyricVisualTemplate,
    songKey: String,
    lineIndex: Int,
) {
    // 3.5x 纵深打底：上下渐变 + 中央氛围光晕（跟歌取色、跟音乐呼吸）+ 地板 + 暗角；
    // 原来的整块平色底是“廉价感”头号来源，先换掉它
    drawStageDepth(width, height, base, accent, timeSec, level, mood, festival)
    // 3.48 星空暖光晕：视频里的大团暖橙光（左上、柔和、慢漂），画在星空之前
    // 3.5x：光晕跟着音乐呼吸（半径 +12%、亮度 +30%），不再是死板的固定团
    if (template.id == 6) {
        val blobCx = width * (0.32f + sin(timeSec * 0.10f) * 0.03f)
        val blobCy = height * (0.30f + cos(timeSec * 0.08f) * 0.02f)
        val blobR = minOf(width, height) * 0.62f * (1f + level * 0.12f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFB74D).copy(alpha = (0.39f * (1f + level * 0.3f)).coerceIn(0f, 0.6f)),
                    Color(0xFFFF8A3D).copy(alpha = (0.17f * (1f + level * 0.3f)).coerceIn(0f, 0.4f)),
                    Color.Transparent,
                ),
                center = Offset(blobCx, blobCy),
                radius = blobR,
            ),
            radius = blobR,
            center = Offset(blobCx, blobCy),
        )
        // 第二团弱暖光压在右下，像参考视频的摄影棚柔光；不画实体星体。
        val blob2Cx = width * (0.82f + sin(timeSec * 0.07f) * 0.025f)
        val blob2Cy = height * 0.76f
        val blob2R = minOf(width, height) * 0.48f * (1f + level * 0.10f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFC47A).copy(alpha = (0.13f * (1f + level * 0.3f)).coerceIn(0f, 0.3f)), Color.Transparent),
                center = Offset(blob2Cx, blob2Cy), radius = blob2R,
            ),
            radius = blob2R,
            center = Offset(blob2Cx, blob2Cy),
        )
    }
    // 近景光粒：金白双层，缓慢上浮并左右漂移；只在星空绘制。
    if (template.id == 6) {
        val seedParams = StageSeedCache.get("starryDust|$songKey", 42 * 3) { arr ->
            val rnd = Random(songKey.hashCode().toLong() xor 0x45AB12L)
            repeat(42) { i ->
                arr[i * 3] = rnd.nextFloat()
                arr[i * 3 + 1] = rnd.nextFloat()
                arr[i * 3 + 2] = 0.008f + rnd.nextFloat() * 0.018f
            }
        }
        repeat(42) { i ->
            val x0 = seedParams[i * 3]
            val y0 = seedParams[i * 3 + 1]
            val speed = seedParams[i * 3 + 2]
            val y = ((y0 - timeSec * speed) % 1f + 1f) % 1f
            val x = x0 + sin(timeSec * (0.14f + i % 4 * 0.035f) + i) * 0.018f
            val fade = (sin(y * 3.14159f) * 0.58f).coerceIn(0f, 0.58f)
            val center = Offset(width * x, height * y)
            val radius = (if (i % 5 == 0) 3.2f else 1.6f).dp.toPx() * (1f + level * 0.25f)
            if (i % 5 == 0) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFC16E).copy(alpha = fade * 0.48f), Color.Transparent),
                        center = center, radius = radius * 5f,
                    ),
                    radius = radius * 5f, center = center,
                )
            }
            drawCircle(
                color = (if (i % 3 == 0) Color.White else Color(0xFFFFCA81)).copy(alpha = fade),
                radius = radius, center = center,
            )
        }
    }
    // 星空：星点位置先算出来，画星和连星座线共用
    val starDraws = stars.map { star ->
        val twinkle = 0.65f + 0.35f * sin(timeSec * star.twinkleSpeed + star.twinklePhase)
        val dx = sin(timeSec * star.driftSpeed + star.driftPhase) * 4.dp.toPx()
        val dy = cos(timeSec * star.driftSpeed * 0.8f + star.driftPhase) * 3.dp.toPx()
        Triple(
            Offset(width * star.x + dx, height * star.y + dy),
            star.radiusDp.dp.toPx(),
            (star.baseAlpha * twinkle).coerceIn(0f, 1f),
        )
    }
    starDraws.forEach { (center, radius, alpha) ->
        drawCircle(
            color = Color.White.copy(alpha = alpha),
            radius = radius,
            center = center,
        )
    }
    // 2.16 星座线：前 12 颗星连成 3 组星座，细线 alpha 0.10，不抢歌词
    listOf(0 to 1, 1 to 2, 2 to 3, 4 to 5, 5 to 6, 6 to 7, 8 to 9, 9 to 10, 10 to 11).forEach { (a, b) ->
        if (a < starDraws.size && b < starDraws.size) {
            drawLine(
                color = Color.White.copy(alpha = 0.10f),
                start = starDraws[a].first,
                end = starDraws[b].first,
                strokeWidth = 1f,
            )
        }
    }
    // 2.16 流星：两颗，周期 14 秒 / 23 秒，间隔拉长；每周期只亮 1.2 秒
    drawMeteors(width, height, timeSec)
    // 舞台布景：星空布景，星空之后；暂停时 timeSec 停住、景也停住
    drawStarScenery(width, height, timeSec, template, songKey, lineIndex)
    // 星空不画光束（视频里没有光锥，只有暖光晕，3.48 已画）
}

// 2.63 雪花舞台（主人定单独一款）：冬夜深蓝渐变 + 右上月亮 +
// 地面雪光 + 下雪，歌词居中（排版同流星雨）。
private fun DrawScope.drawSnowStage(width: Float, height: Float, timeSec: Float, level: Float) {
    if (width <= 0f || height <= 0f) return
    // 雪花舞台个性（主人定要和其余舞台不一样）：
    // 冬夜 + 松树剪影 + 雪地越积越厚 + 玻璃霜边 + 近景大雪花晶体慢转
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF081222), Color(0xFF12233C), Color(0xFF1E3049)),
            startY = 0f,
            endY = height,
        ),
        size = Size(width, height),
    )
    // 月亮：右上带光晕
    val moonX = width * 0.82f
    val moonY = height * 0.13f
    val moonR = minOf(width, height) * 0.045f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFEAF4FF).copy(alpha = 0.35f), Color.Transparent),
            center = Offset(moonX, moonY),
            radius = moonR * 4f,
        ),
        radius = moonR * 4f,
        center = Offset(moonX, moonY),
    )
    drawCircle(color = Color(0xFFF4F9FF), radius = moonR, center = Offset(moonX, moonY))
    // 雪地：随歌曲越积越厚（60 秒涨满），波浪雪丘
    val ramp = (timeSec / 60f).coerceIn(0f, 1f)
    val groundTop = height * (0.94f - 0.10f * ramp)
    val ground = Path().apply {
        moveTo(0f, height)
        lineTo(0f, groundTop + height * 0.02f)
        quadraticBezierTo(width * 0.25f, groundTop - height * 0.025f, width * 0.5f, groundTop + height * 0.01f)
        quadraticBezierTo(width * 0.75f, groundTop + height * 0.04f, width, groundTop)
        lineTo(width, height)
        close()
    }
    drawPath(
        ground,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFF2F8FF), Color(0xFFB9D2EC)),
            startY = groundTop - height * 0.03f,
            endY = height,
        ),
    )
    // 下雪
    drawSnow(width, height, timeSec)
    // 近景大雪花晶体：3 片六角晶体慢慢转着飘过（别的舞台没有）
    for (i in 0 until 3) {
        val r = kotlin.random.Random(777 + i * 131)
        val phase = r.nextFloat()
        val speed = 0.016f + r.nextFloat() * 0.010f
        val fall = (phase + timeSec * speed) % 1.15f
        val cy = fall * height - height * 0.07f
        val cx = width * (0.18f + 0.32f * i) +
            kotlin.math.sin((timeSec * 0.5f + phase * 6.283f).toDouble()).toFloat() * width * 0.05f
        val cr = minOf(width, height) * (0.035f + i * 0.012f)
        val alpha = 0.5f
        rotate(timeSec * (6f + i * 4f) + phase * 360f, Offset(cx, cy)) {
            for (arm in 0 until 6) {
                rotate(arm * 60f, Offset(cx, cy)) {
                    drawLine(
                        Color.White.copy(alpha = alpha),
                        Offset(cx, cy),
                        Offset(cx, cy - cr),
                        strokeWidth = 2.2f,
                    )
                    drawLine(
                        Color.White.copy(alpha = alpha),
                        Offset(cx, cy - cr * 0.62f),
                        Offset(cx - cr * 0.30f, cy - cr * 0.88f),
                        strokeWidth = 1.8f,
                    )
                    drawLine(
                        Color.White.copy(alpha = alpha),
                        Offset(cx, cy - cr * 0.62f),
                        Offset(cx + cr * 0.30f, cy - cr * 0.88f),
                        strokeWidth = 1.8f,
                    )
                }
            }
            drawCircle(Color.White.copy(alpha = alpha), cr * 0.14f, Offset(cx, cy))
        }
    }
    // 玻璃霜边：四角结霜，呼吸明暗
    val frostAlpha = 0.20f + 0.06f * kotlin.math.sin((timeSec * 0.4f).toDouble()).toFloat()
    val frostR = minOf(width, height) * 0.55f
    listOf(0f to 0f, width to 0f, 0f to height, width to height).forEach { (fx, fy) ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFDFF1FF).copy(alpha = frostAlpha), Color.Transparent),
                center = Offset(fx, fy),
                radius = frostR,
            ),
            radius = frostR,
            center = Offset(fx, fy),
        )
    }
}

// 2.63 下雪：无状态雪花，种子写死（暂停时 timeSec 停住、雪也停住，
// 不在绘制里新建随机数，免得打顿）。每片有自己的落速、大小、透明度、
// 横向轻晃相位，落到底从顶上重新开始。
private val StageSnowFlakes = (0 until 140).map { i ->
    val r = kotlin.random.Random(20261213 + i * 7919)
    SnowFlake(
        x = r.nextFloat(),
        phase = r.nextFloat(),
        speed = 0.018f + r.nextFloat() * 0.030f,
        radiusDp = 1.2f + r.nextFloat() * 2.6f,
        alpha = 0.35f + r.nextFloat() * 0.55f,
        sway = 6f + r.nextFloat() * 14f,
        swaySpeed = 0.5f + r.nextFloat() * 0.9f,
        shape = r.nextInt(3),
        spin = (r.nextFloat() - 0.5f) * 90f,
    )
}

private data class SnowFlake(
    val x: Float,
    val phase: Float,
    val speed: Float,
    val radiusDp: Float,
    val alpha: Float,
    val sway: Float,
    val swaySpeed: Float,
    val shape: Int,
    val spin: Float,
)

private fun DrawScope.drawSnow(width: Float, height: Float, timeSec: Float) {
    // 2.63（主人定）：雪花灵活一点——阵风推着走、每片晃幅晃速不同、
    // 大小透明度轻微呼吸，远近两层（小而淡的慢、大而亮的快）
    val gust = kotlin.math.sin((timeSec * 0.35f).toDouble()).toFloat() * 26f +
        kotlin.math.sin((timeSec * 0.13f + 1.7f).toDouble()).toFloat() * 18f
    // 2.63（主人定）：雪由少到多、由小到大——60 秒内从 30 片小雪
    // 渐增到 140 片大雪，之后保持（切歌 timeSec 归零重新下）
    val ramp = (timeSec / 60f).coerceIn(0f, 1f)
    val visible = (30 + (StageSnowFlakes.size - 30) * ramp).toInt()
    val sizeScale = 0.6f + 0.7f * ramp
    for (flake in StageSnowFlakes.take(visible)) {
        val fall = (flake.phase + timeSec * flake.speed) % 1f
        val y = fall * (height + 40f) - 20f
        val sway = kotlin.math.sin(
            (timeSec * flake.swaySpeed + flake.phase * 6.283f).toDouble()
        ).toFloat() * flake.sway +
            kotlin.math.sin(
                (timeSec * flake.swaySpeed * 2.7f + flake.phase * 12.566f).toDouble()
            ).toFloat() * flake.sway * 0.35f
        val x = (flake.x * width + (sway + gust * flake.radiusDp / 2.5f).dp.toPx())
            .mod(width + 40f) - 20f
        val breathe = 0.85f + 0.15f * kotlin.math.sin(
            (timeSec * (1.2f + flake.swaySpeed) + flake.phase * 6.283f).toDouble()
        ).toFloat()
        val rPx = flake.radiusDp.dp.toPx() * breathe * sizeScale
        val flakeColor = Color.White.copy(alpha = (flake.alpha * breathe).coerceIn(0f, 1f))
        when (flake.shape) {
            1 -> {
                // 块状：圆角小方块，慢慢转
                val angle = (timeSec * flake.spin + flake.phase * 360f)
                rotate(angle, Offset(x, y)) {
                    drawRoundRect(
                        color = flakeColor,
                        topLeft = Offset(x - rPx, y - rPx * 0.75f),
                        size = androidx.compose.ui.geometry.Size(rPx * 2f, rPx * 1.5f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(rPx * 0.45f),
                    )
                }
            }
            2 -> {
                // 菱形雪片
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x, y - rPx * 1.5f)
                    lineTo(x + rPx, y)
                    lineTo(x, y + rPx * 1.5f)
                    lineTo(x - rPx, y)
                    close()
                }
                drawPath(path, flakeColor)
            }
            else -> {
                // 点状：柔边光点（天气应用那种虚化雪花）
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(flakeColor, Color.Transparent),
                        center = Offset(x, y),
                        radius = rPx * 1.8f,
                    ),
                    radius = rPx * 1.8f,
                    center = Offset(x, y),
                )
            }
        }
    }
}

// 2.16 流星：两颗，周期 14 秒 / 23 秒，间隔拉长；每周期只亮 1.2 秒，斜划过天空后淡出。
private val StageMeteorsBase = listOf(
    Triple(14f, 0.15f, 0.10f), // 周期（秒），起点 x 分数，起点 y 分数
    Triple(23f, 0.75f, 0.05f),
)
private val StageMeteorsExtra = StageMeteorsBase + listOf(
    Triple(7f, 0.45f, 0.02f),
    Triple(9f, 0.90f, 0.12f),
    Triple(11f, 0.30f, 0.20f),
    Triple(13f, 0.60f, 0.08f),
    // 2.47：流星再密一点，4 颗短周期（约每秒一颗划过）
    Triple(5f, 0.10f, 0.15f),
    Triple(6f, 0.55f, 0.03f),
    Triple(6.5f, 0.25f, 0.06f),
    Triple(8f, 0.85f, 0.18f),
)

private fun DrawScope.drawMeteors(width: Float, height: Float, timeSec: Float, extra: Boolean = false) {
    if (width <= 0f || height <= 0f) return
    val meteors = if (extra) StageMeteorsExtra else StageMeteorsBase
    meteors.forEachIndexed { mi, (period, x0f, y0f) ->
        val cycle = (timeSec + mi * 7f) % period
        if (cycle > 1.2f) return@forEachIndexed
        val p = cycle / 1.2f
        val headX = width * (x0f + p * 0.35f)
        val headY = height * (y0f + p * 0.22f)
        val tailX = headX - width * 0.10f
        val tailY = headY - height * 0.06f
        val fade = sin(p * 3.14159f).coerceIn(0f, 1f) // 中间最亮，两头淡
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.75f * fade), Color.Transparent),
                start = Offset(headX, headY),
                end = Offset(tailX, tailY),
            ),
            start = Offset(headX, headY),
            end = Offset(tailX, tailY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.9f * fade),
            radius = 2.5.dp.toPx(),
            center = Offset(headX, headY),
        )
    }
}

private val StageConstellations = listOf(
    Triple(
        "白羊座",
        listOf(0.30f to 0.14f, 0.42f to 0.20f, 0.54f to 0.18f, 0.62f to 0.26f),
        listOf(0 to 1, 1 to 2, 2 to 3),
    ),
    Triple(
        "金牛座",
        listOf(0.30f to 0.10f, 0.38f to 0.20f, 0.46f to 0.28f, 0.54f to 0.20f, 0.62f to 0.10f, 0.68f to 0.14f, 0.72f to 0.10f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 5 to 6),
    ),
    Triple(
        "双子座",
        listOf(0.30f to 0.10f, 0.34f to 0.20f, 0.38f to 0.30f, 0.42f to 0.38f, 0.48f to 0.10f, 0.50f to 0.20f, 0.52f to 0.30f, 0.54f to 0.38f),
        listOf(0 to 1, 1 to 2, 2 to 3, 4 to 5, 5 to 6, 6 to 7, 0 to 4),
    ),
    Triple(
        "巨蟹座",
        listOf(0.44f to 0.10f, 0.44f to 0.20f, 0.34f to 0.30f, 0.54f to 0.30f, 0.44f to 0.36f),
        listOf(0 to 1, 1 to 2, 1 to 3, 1 to 4),
    ),
    Triple(
        "狮子座",
        listOf(0.30f to 0.12f, 0.36f to 0.20f, 0.42f to 0.24f, 0.48f to 0.20f, 0.44f to 0.12f, 0.60f to 0.28f, 0.56f to 0.36f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 0, 2 to 5, 5 to 6, 6 to 2),
    ),
    Triple(
        "处女座",
        listOf(0.30f to 0.12f, 0.40f to 0.18f, 0.50f to 0.16f, 0.58f to 0.24f, 0.48f to 0.30f, 0.38f to 0.32f, 0.34f to 0.40f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 1 to 5),
    ),
    Triple(
        "天秤座",
        listOf(0.34f to 0.12f, 0.52f to 0.12f, 0.58f to 0.26f, 0.38f to 0.30f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0),
    ),
    Triple(
        "天蝎座",
        listOf(0.28f to 0.10f, 0.36f to 0.16f, 0.44f to 0.20f, 0.52f to 0.24f, 0.58f to 0.30f, 0.60f to 0.38f, 0.52f to 0.42f, 0.62f to 0.44f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 5 to 7),
    ),
    Triple(
        "射手座",
        listOf(0.30f to 0.12f, 0.40f to 0.10f, 0.50f to 0.14f, 0.44f to 0.22f, 0.54f to 0.26f, 0.62f to 0.20f, 0.48f to 0.32f, 0.58f to 0.36f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 3 to 6, 6 to 7, 4 to 7),
    ),
    Triple(
        "摩羯座",
        listOf(0.30f to 0.12f, 0.44f to 0.10f, 0.58f to 0.16f, 0.52f to 0.28f, 0.38f to 0.30f, 0.32f to 0.20f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 0),
    ),
    Triple(
        "水瓶座",
        listOf(0.28f to 0.12f, 0.36f to 0.20f, 0.44f to 0.14f, 0.52f to 0.22f, 0.60f to 0.16f, 0.52f to 0.30f, 0.64f to 0.32f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6),
    ),
    Triple(
        "双鱼座",
        listOf(0.30f to 0.12f, 0.38f to 0.20f, 0.46f to 0.28f, 0.54f to 0.20f, 0.62f to 0.12f, 0.46f to 0.34f, 0.54f to 0.34f),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 2 to 5, 2 to 6, 5 to 6),
    ),
)

// 2.47 流星雨星座：十二星座全套，15 秒一换、两头淡入淡出；
// 星座星一眨一眨（每颗相位不同），连线淡白，形状下方写星座名。2.56：不淡入淡出，一直完整显示。
private fun DrawScope.drawConstellations(width: Float, height: Float, timeSec: Float, textMeasurer: TextMeasurer) {
    if (width <= 0f || height <= 0f) return
    // 每座：名字 + 星点 (x, y 分数) + 连线（星点下标对）
    val cycle = 15f
    val idx = ((timeSec / cycle).toInt() % StageConstellations.size + StageConstellations.size) % StageConstellations.size
    // 2.56 Jack 定：不淡入淡出，一直完整显示（15 秒换一个，直接切换）
    val fade = 1f
    val (name, stars, edges) = StageConstellations[idx]
    for ((a, b) in edges) {
        val p1 = stars[a]
        val p2 = stars[b]
        drawLine(
            color = Color.White.copy(alpha = 0.28f * fade),
            start = Offset(width * p1.first, height * p1.second),
            end = Offset(width * p2.first, height * p2.second),
            strokeWidth = 1f.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    stars.forEachIndexed { i, (xf, yf) ->
        val phase = i * 1.7f + idx * 2.3f
        val tw = 0.5f + 0.5f * sin(timeSec * 1.8f + phase)
        val a = (0.15f + 0.85f * tw * tw) * fade
        val c = Offset(width * xf, height * yf)
        drawCircle(color = Color.White.copy(alpha = a * 0.25f), radius = 5.dp.toPx(), center = c)
        drawCircle(color = Color.White.copy(alpha = a), radius = 2.2.dp.toPx(), center = c)
    }
    // 名字：形状下方居中，衬线字，跟着星座一起淡入淡出
    // （Compose 1.12 的 Canvas 接口没有 nativeCanvas，用官方的 drawText + TextMeasurer。）
    val labelX = width * stars.map { it.first }.average().toFloat()
    val labelY = height * stars.maxOf { it.second } + 30.dp.toPx()
    val labelStyle = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
    )
    val labelLayout = StageTextCache.layout(textMeasurer, name, labelStyle)
    drawText(
        textLayoutResult = labelLayout,
        color = Color.White.copy(alpha = 0.65f * fade),
        topLeft = Offset(labelX - labelLayout.size.width / 2f, labelY),
    )
}

// 2.30：演示式舞台共用小件——暗角 + 无状态上升粒子 + 行色相。

// 暗角：中心透明、四周压暗（演示 vignette：透明 55% → rgba(0,0,10,.55)）
private fun DrawScope.drawStageVignette(width: Float, height: Float) {
    if (width <= 0f || height <= 0f) return
    drawRect(
        brush = Brush.radialGradient(
            0.55f to Color.Transparent,
            1f to Color(0xFF00000A).copy(alpha = 0.55f),
            center = Offset(width * 0.5f, height * 0.42f),
            radius = maxOf(width, height) * 0.75f,
        ),
        size = Size(width, height),
    )
}

// 上升粒子（无状态）：位置只由 timeSec + 种子决定，副歌时更多更亮；演示：每拍从中心附近升起、淡出。
private fun DrawScope.drawRisingParticles(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    seedKey: String,
    lineIndex: Int,
    count: Int,
    hueMin: Float,
    hueMax: Float,
    centerXFrac: Float = 0.5f,
    centerYFrac: Float = 0.5f,
    spreadXFrac: Float = 0.46f,
) {
    if (width <= 0f || height <= 0f) return
    val params = StageSeedCache.get("particles|$seedKey|$lineIndex|$count", count * 4) { arr ->
        repeat(count) { i ->
            val r = Random(seedKey.hashCode() * 31L + lineIndex * 7919L + i * 131L)
            arr[i * 4] = r.nextFloat()
            arr[i * 4 + 1] = 0.35f + r.nextFloat() * 0.9f
            arr[i * 4 + 2] = 0.8f + r.nextFloat() * 2.2f
            arr[i * 4 + 3] = r.nextFloat()
        }
    }
    repeat(count) { i ->
        val sx = params[i * 4]
        val speed = params[i * 4 + 1]
        val phase = ((timeSec * speed + sx) % 1f + 1f) % 1f
        val x0 = width * (centerXFrac + (sx - 0.5f) * 2f * spreadXFrac)
        val x = x0 + sin(timeSec + i * 1.7f) * width * 0.02f
        val y = height * centerYFrac - phase * height * 0.5f
        val alpha = (1f - phase) * (0.55f + level * 0.3f)
        val radius = params[i * 4 + 2].dp.toPx()
        val hue = hueMin + params[i * 4 + 3] * (hueMax - hueMin)
        drawCircle(
            color = Color.hsv(hue, 0.95f, 0.85f).copy(alpha = alpha.coerceIn(0f, 1f)),
            radius = radius,
            center = Offset(x, y),
        )
    }
}

// 行色相：按行文本哈希取色相（0–359），行内向下一行色相平滑过渡——神光背景随歌变色用。
private fun lineHue(lines: List<LyricLine>, current: Int, displayPos: Long): Float {
    val line = lines.getOrNull(current) ?: return 258f
    val hueOf: (LyricLine) -> Float = { (((it.text.hashCode() % 360) + 360) % 360).toFloat() }
    val hue = hueOf(line)
    val next = lines.getOrNull(current + 1) ?: return hue
    val dur = (next.timeMs - line.timeMs).coerceAtLeast(800L)
    val p = ((displayPos - line.timeMs).toFloat() / dur).coerceIn(0f, 1f)
    var dh = hueOf(next) - hue
    if (dh > 180f) dh -= 360f
    if (dh < -180f) dh += 360f
    return (hue + dh * p + 360f) % 360f
}

// 2.30 极光 → 神光（按五大平台演示页重做，替换 2.16 极光带/水面倒影/暗星）：
// 背景随行变色、底部三团雾化泛光、顶部镭射光束（5 道、副歌 9 道）、副歌粒子爆发。
// 2.32 歌词上方补料（网易云神光“烟雾弥漫 + 追光灯效”）：光束加宽成光柱（晕 + 芯双线）、
// 顶部加追光灯头强光、上半区加缓慢漂移的烟雾——歌词上面不再空。
private fun DrawScope.drawAuroraStage(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    base: Color,
    accent: Color,
    stars: List<StageStar>,
    template: LyricVisualTemplate,
    songKey: String,
    lines: List<LyricLine>,
    current: Int,
    displayPos: Long,
) {
    if (width <= 0f || height <= 0f) return
    val chorus = level > 0.72f
    val pulse = level
    // 背景：随行变色的竖向渐变（演示：hsl(hue,62%,13%) → hsl(hue+40,70%,6%)）
    val hue = lineHue(lines, current, displayPos)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.hsv(hue, 0.62f, 0.13f),
                Color.hsv((hue + 40f) % 360f, 0.70f, 0.06f),
            ),
            startY = 0f,
            endY = height,
        ),
        size = Size(width, height),
    )
    // 烟雾：上半区缓慢漂移的雾团（网易云神光“烟雾弥漫”），与背景同色相（种子只跟歌走，换行不跳位）
    val smokeParams = StageSeedCache.get("smoke|$songKey", 4 * 3) { arr ->
        repeat(4) { k ->
            val r = Random(songKey.hashCode() * 31L + k * 131L)
            arr[k * 3] = r.nextFloat()
            arr[k * 3 + 1] = 0.10f + r.nextFloat() * 0.25f
            arr[k * 3 + 2] = 0.28f + r.nextFloat() * 0.14f
        }
    }
    repeat(4) { k ->
        val baseX = smokeParams[k * 3]
        val baseY = smokeParams[k * 3 + 1]
        val sizeFrac = smokeParams[k * 3 + 2]
        val drift = sin(timeSec * 0.12f + k * 1.9f) * width * 0.12f
        val sx = width * baseX + drift
        val sy = height * baseY
        val smokeR = width * sizeFrac
        val smokeAlpha = (0.10f + pulse * 0.06f) * (0.6f + 0.4f * sin(timeSec * 0.5f + k * 2.3f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.hsv((hue + k * 40f) % 360f, 0.75f, 0.75f).copy(alpha = smokeAlpha.coerceIn(0f, 0.25f)),
                    Color.Transparent,
                ),
                center = Offset(sx, sy),
                radius = smokeR,
            ),
            radius = smokeR,
            center = Offset(sx, sy),
        )
    }
    // 2.47：顶部灯头圆球拿掉（Jack 不要）；光束直接从屏顶上方发出。
    // 镭射光束：顶部中心出发、扇形扫动，加色混合（演示：5 道、副歌 9 道，alpha 0.34+pulse*0.25）；
    // 2.32 每道画成光柱：宽晕（26dp，淡）+ 细芯（4dp，亮），不再是细线
    val beamCount = if (chorus) 9 else 5
    val mid = (beamCount - 1) / 2f
    val len = height * 1.15f
    val beamOrigin = Offset(width * 0.5f, -6f)
    repeat(beamCount) { b ->
        val angle = sin(timeSec * 0.7f + b * 1.7f) * 0.55f + (b - mid) * 0.16f
        val end = Offset(
            width * 0.5f + sin(angle) * len,
            -6f + cos(angle) * len,
        )
        val beamHue = (hue + b * 24f) % 360f
        // 2.47 光束横截面：中间亮、往两边淡——细长四边形 + 横向渐变（透明→亮→透明），
        // 向远端收窄成点、越远越淡；不再是两边硬边的线。
        val beamDir = end - beamOrigin
        val beamLen = beamDir.getDistance()
        if (beamLen > 0f) {
            val ux = beamDir.x / beamLen
            val uy = beamDir.y / beamLen
            val px = -uy
            val py = ux
            val halfTop = 14.dp.toPx()
            val halfEnd = 0.5.dp.toPx()
            val beamColor = Color.hsv(beamHue, 1f, 0.72f)
            val beamPath = Path().apply {
                moveTo(beamOrigin.x + px * halfTop, beamOrigin.y + py * halfTop)
                lineTo(end.x + px * halfEnd, end.y + py * halfEnd)
                lineTo(end.x - px * halfEnd, end.y - py * halfEnd)
                lineTo(beamOrigin.x - px * halfTop, beamOrigin.y - py * halfTop)
                close()
            }
            drawPath(
                path = beamPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        beamColor.copy(alpha = 0.50f + pulse * 0.30f),
                        Color.Transparent,
                    ),
                    start = Offset(beamOrigin.x + px * halfTop, beamOrigin.y + py * halfTop),
                    end = Offset(beamOrigin.x - px * halfTop, beamOrigin.y - py * halfTop),
                ),
                blendMode = BlendMode.Plus,
            )
        }
    }
    // 雾化泛光：底部三团，跟着节拍呼吸（演示：y=0.78H，半径 0.42W，alpha 0.13+pulse*0.08）
    repeat(3) { k ->
        val fx = 0.25f + k * 0.25f + sin(timeSec * 0.4f + k * 2.1f) * 0.02f
        val glowR = width * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.hsv((hue + k * 30f) % 360f, 0.90f, 0.62f).copy(alpha = 0.13f + pulse * 0.08f),
                    Color.Transparent,
                ),
                center = Offset(width * fx, height * 0.78f),
                radius = glowR,
            ),
            radius = glowR,
            center = Offset(width * fx, height * 0.78f),
        )
    }
    // 副歌粒子爆发：从中心附近升起（演示：副歌每拍 10 颗）
    drawRisingParticles(
        width = width, height = height, timeSec = timeSec, level = level,
        seedKey = songKey, lineIndex = current,
        count = if (chorus) 16 else 6,
        hueMin = 200f, hueMax = 310f,
        centerXFrac = 0.5f, centerYFrac = 0.55f, spreadXFrac = 0.30f,
    )
    // 2.47 神光：蒲公英（取代 2.45 的气球）——绒毛种子从底部往上飘，随风摇摆，
    // 有大有小，到顶淡出再从底下出来；画在歌词层底下，不挡字。
    drawAuroraDandelions(width, height, timeSec, songKey)
    drawStageVignette(width, height)
}

// 2.47 神光蒲公英：小核 + 12 根放射细丝（末端带点）+ 细茎；种子跟歌走，
// 速度/大小/位置每首歌固定；上升 22~36 秒飘满一屏，两头淡入淡出。
private fun DrawScope.drawAuroraDandelions(
    width: Float,
    height: Float,
    timeSec: Float,
    songKey: String,
) {
    if (width <= 0f || height <= 0f) return
    val seed = songKey.hashCode()
    val params = StageSeedCache.get("dandelion|$songKey", 8 * 9) { arr ->
        repeat(8) { k ->
            val r = Random(seed * 31L + k * 197L)
            val o = k * 9
            arr[o] = 0.05f + r.nextFloat() * 0.9f
            arr[o + 1] = 0.6f + r.nextFloat() * 0.9f
            arr[o + 2] = 7f + r.nextFloat() * 5f
            arr[o + 3] = 22f + r.nextFloat() * 14f
            arr[o + 4] = r.nextFloat()
            arr[o + 5] = 18f + r.nextFloat() * 26f
            arr[o + 6] = 0.25f + r.nextFloat() * 0.3f
            arr[o + 7] = r.nextFloat() * 6.28f
            arr[o + 8] = (r.nextFloat() - 0.5f) * 0.4f
        }
    }
    repeat(8) { k ->
        val o = k * 9
        val baseX = params[o]
        val scale = params[o + 1]
        val cycle = params[o + 3]
        val phase = params[o + 4]
        val swayAmp = params[o + 5].dp.toPx()
        val swaySpeed = params[o + 6]
        val swayPhase = params[o + 7]
        val rotSpeed = params[o + 8]
        val progress = ((timeSec / cycle + phase) % 1f)
        // 2.56 Jack 定：底下小、飘到上面大——大小随上升进度长（0.55 倍 → 1.5 倍）
        val grow = 0.55f + progress * 0.95f
        val fluffR = params[o + 2].dp.toPx() * scale * grow
        val cy = height * (1.05f - progress * 1.17f)
        val cx = width * baseX +
            sin(timeSec * swaySpeed + swayPhase) * swayAmp +
            sin(timeSec * 0.11f + k * 1.7f) * width * 0.05f
        val fade = (progress / 0.12f).coerceIn(0f, 1f) * ((1f - progress) / 0.15f).coerceIn(0f, 1f)
        val alpha = 0.55f * fade
        if (alpha <= 0.01f) return@repeat
        val white = Color.White.copy(alpha = alpha)
        val rot = timeSec * rotSpeed + k * 0.7f
        repeat(12) { h ->
            val a = rot + h * (6.283f / 12f) + sin(timeSec * 0.5f + h * 1.3f) * 0.08f
            val ex = cx + cos(a) * fluffR
            val ey = cy + sin(a) * fluffR * 0.9f
            drawLine(
                color = white.copy(alpha = alpha * 0.7f),
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = 1f.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = white, radius = 1.1f.dp.toPx(), center = Offset(ex, ey))
        }
        drawCircle(color = white.copy(alpha = alpha * 0.9f), radius = 1.6f.dp.toPx(), center = Offset(cx, cy))
        drawLine(
            color = white.copy(alpha = alpha * 0.45f),
            start = Offset(cx, cy + fluffR * 0.4f),
            end = Offset(
                cx + sin(timeSec * swaySpeed + swayPhase) * 4.dp.toPx(),
                cy + fluffR * 0.4f + 10.dp.toPx() * scale * grow,
            ),
            strokeWidth = 1f.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

// 2.30 唱片机（按酷狗唱片机模式重做）：暖黑底 + 顶部两道暖金追光 + 圆盘后方金色柔光跟节拍呼吸；
// 圆盘 + 唱针仍是 VinylDisc（唱针跟进度，2.29 已做）；歌词层改用 StageLyricCenter（金色辉光）。
private fun DrawScope.drawVinylStage(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    festival: FestivalMood?,
    base: Color,
    accent: Color,
) {
    if (width <= 0f || height <= 0f) return
    // 背景：暖黑渐变
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF0D0A14), Color(0xFF050508)),
            startY = 0f,
            endY = height,
        ),
        size = Size(width, height),
    )
    // 顶部两道暖金追光（左右慢扫，加色混合）
    listOf(0f, PI.toFloat()).forEach { phase ->
        val apexX = width * (0.5f + sin(timeSec * 0.35f + phase) * 0.28f)
        val color = Color(0xFFFFD98A)
        val alpha = (0.20f + level * 0.12f).coerceIn(0f, 0.4f)
        val path = Path().apply {
            moveTo(apexX, -4f)
            lineTo(apexX - width * 0.09f, height * 0.42f)
            lineTo(apexX + width * 0.09f, height * 0.42f)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                startY = 0f,
                endY = height * 0.42f,
            ),
            blendMode = BlendMode.Plus,
        )
    }
    // 圆盘后方金色柔光（圆盘中心约 0.5w / 0.32h），跟着音乐呼吸
    val glowR = minOf(width, height) * 0.42f * (1f + level * 0.10f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = (0.16f + level * 0.10f).coerceIn(0f, 0.32f)), Color.Transparent),
            center = Offset(width * 0.5f, height * 0.32f),
            radius = glowR,
        ),
        radius = glowR,
        center = Offset(width * 0.5f, height * 0.32f),
    )
    drawStageVignette(width, height)
}

// 2.30 流星雨 + 字形波纹（按五大平台演示页重做，替换 2.16 频谱柱 + 2.29 字流星）：
// 深蓝底 + 90 颗闪烁星 + 流星 + 节拍上升粒子 + 中心光晕 + 节拍涟漪；频谱柱、峰值点、倒影全部去掉。
private fun DrawScope.drawSpectrumStage(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    base: Color,
    accent: Color,
    template: LyricVisualTemplate,
    songKey: String,
    lines: List<LyricLine>,
    current: Int,
    displayPos: Long,
    textMeasurer: TextMeasurer,
) {
    if (width <= 0f || height <= 0f) return
    val chorus = level > 0.72f
    val pulse = level
    // 背景：深蓝渐变（演示：#050914 → #0a1030）
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF050914), Color(0xFF0A1030)),
            startY = 0f,
            endY = height,
        ),
        size = Size(width, height),
    )
    // 月亮：右上一轮带光晕的月（QQ 流星雨的夜空），歌词上面不再空
    val moonC = Offset(width * 0.76f, height * 0.13f)
    val moonR = minOf(width, height) * 0.045f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFE8F1FF).copy(alpha = 0.35f),
                Color(0xFFB9D2FF).copy(alpha = 0.12f),
                Color.Transparent,
            ),
            center = moonC,
            radius = moonR * 3.2f,
        ),
        radius = moonR * 3.2f,
        center = moonC,
    )
    drawCircle(color = Color(0xFFF2F7FF), radius = moonR, center = moonC)
    drawCircle(color = Color(0xFFD9E6F5).copy(alpha = 0.8f), radius = moonR * 0.28f, center = Offset(moonC.x - moonR * 0.3f, moonC.y - moonR * 0.2f))
    drawCircle(color = Color(0xFFD9E6F5).copy(alpha = 0.6f), radius = moonR * 0.2f, center = Offset(moonC.x + moonR * 0.25f, moonC.y + moonR * 0.3f))
    // 90 颗闪烁星（演示同款，稍亮稍大；2.47：一眨一眨，亮灭更深）
    val starParams = StageSeedCache.get("spectrumStars|$songKey", 90 * 4) { arr ->
        val starR = Random(songKey.hashCode().toLong())
        repeat(90) { i ->
            arr[i * 4] = starR.nextFloat()
            arr[i * 4 + 1] = starR.nextFloat()
            arr[i * 4 + 2] = 0.5f + starR.nextFloat() * 1.7f
            arr[i * 4 + 3] = starR.nextFloat() * 6.2832f
        }
    }
    repeat(90) { i ->
        val sx = starParams[i * 4]
        val sy = starParams[i * 4 + 1]
        val sr = starParams[i * 4 + 2]
        val phase = starParams[i * 4 + 3]
        val tw = 0.5f + 0.5f * sin(timeSec * 1.6f + phase)
        val alpha = (0.10f + 0.90f * tw * tw).coerceIn(0f, 1f)
        drawCircle(
            color = Color.White.copy(alpha = alpha),
            radius = sr.dp.toPx(),
            center = Offset(width * sx, height * sy),
        )
    }
    // 2.47 星座：十二星座全套，15 秒一换、两头淡入淡出，形状下方写名字；
    // 星、流星、粒子、光晕都留着。
    drawConstellations(width, height, timeSec, textMeasurer)
    // 流星：6 颗无状态流星（2.33 加密：原来 2 颗大多时间看不见），斜向拖尾（演示：随机流星，斜线 + 渐变尾）
    drawMeteors(width, height, timeSec, extra = true)
    // 中心光晕（演示：alpha 0.10+pulse*0.07，半径 0.4W）
    val glowR = width * 0.4f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF7DD7FF).copy(alpha = 0.10f + pulse * 0.07f),
                Color.Transparent,
            ),
            center = Offset(width * 0.5f, height * 0.5f),
            radius = glowR,
        ),
        radius = glowR,
        center = Offset(width * 0.5f, height * 0.5f),
    )
    // 2.47：中心扩散波纹拿掉（Jack 不要）；星、流星、粒子、中心光晕都留着。
    // 节拍粒子：中心附近升起（演示：每拍 7 颗、副歌 16 颗）
    drawRisingParticles(
        width = width, height = height, timeSec = timeSec, level = level,
        seedKey = songKey, lineIndex = current,
        count = if (chorus) 16 else 7,
        hueMin = 200f, hueMax = 310f,
        centerXFrac = 0.5f, centerYFrac = 0.5f, spreadXFrac = 0.46f,
    )
    drawStageVignette(width, height)
}

// 歌词皮肤场景（2.31，演示同款）：4 套插画场景（天空渐变 + 太阳 + 贝塞尔山丘），7 秒一换、最后 18% 交叉淡入。
private data class SkinScene(
    val skyTop: Color,
    val skyBottom: Color,
    val sun: Color,
    val hillBack: Color,
    val hillFront: Color,
)

private val StageSkinScenes = listOf(
    SkinScene(Color(0xFF6EC1F5), Color(0xFFD6F0FD), Color(0xFFFFF6BF), Color(0xFF79C47F), Color(0xFF5DAE6B)), // 晴空
    SkinScene(Color(0xFFFF9E64), Color(0xFFFFD9A0), Color(0xFFFFF0B8), Color(0xFF9B7BB5), Color(0xFF7E63A0)), // 黄昏
    SkinScene(Color(0xFF0A0F2E), Color(0xFF1E2C5E), Color(0xFFF2EFD9), Color(0xFF33497E), Color(0xFF26386B)), // 星夜
    SkinScene(Color(0xFFFFB3C7), Color(0xFFFFE3C2), Color(0xFFFFF9D6), Color(0xFFE58AA5), Color(0xFFD97594)), // 晨曦
)

private fun DrawScope.drawSkinScene(width: Float, height: Float, timeSec: Float) {
    if (width <= 0f || height <= 0f) return
    val scenes = StageSkinScenes
    val seg = 7f
    val idx = ((timeSec / seg).toInt() % scenes.size + scenes.size) % scenes.size
    val frac = (timeSec % seg) / seg
    val cur = scenes[idx]
    val nxt = scenes[(idx + 1) % scenes.size]
    val blend = if (frac > 0.82f) ((frac - 0.82f) / 0.18f).coerceIn(0f, 1f) else 0f
    val skyTop = lerp(cur.skyTop, nxt.skyTop, blend)
    val skyBottom = lerp(cur.skyBottom, nxt.skyBottom, blend)
    val sunColor = lerp(cur.sun, nxt.sun, blend)
    val hillBack = lerp(cur.hillBack, nxt.hillBack, blend)
    val hillFront = lerp(cur.hillFront, nxt.hillFront, blend)
    // 天空渐变
    drawRect(
        brush = Brush.verticalGradient(colors = listOf(skyTop, skyBottom), startY = 0f, endY = height),
        size = Size(width, height),
    )
    // 太阳（右上，带光晕，轻漂）
    val sunC = Offset(width * 0.78f + sin(timeSec * 0.1f) * width * 0.01f, height * 0.15f)
    val sunR = minOf(width, height) * 0.07f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(sunColor.copy(alpha = 0.9f), sunColor.copy(alpha = 0.25f), Color.Transparent),
            center = sunC,
            radius = sunR * 3f,
        ),
        radius = sunR * 3f,
        center = sunC,
    )
    drawCircle(color = sunColor, radius = sunR, center = sunC)
    // 云：天上缓慢漂移的白云（酷我歌词皮肤的插画场景里天空不空），三团；星夜里是淡淡的月光云
    repeat(3) { k ->
        val baseX = 0.18f + k * 0.30f
        val baseY = 0.08f + (k % 2) * 0.07f
        val drift = sin(timeSec * 0.08f + k * 2.2f) * width * 0.08f
        val ccx = width * baseX + drift
        val ccy = height * baseY
        val cr = width * (0.10f + k * 0.02f)
        listOf(-0.45f to 0.75f, 0f to 1f, 0.45f to 0.8f).forEach { (dx, rf) ->
            val px = ccx + dx * cr
            val pr = cr * rf
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(px, ccy),
                    radius = pr,
                ),
                radius = pr,
                center = Offset(px, ccy),
            )
        }
    }
    // 山丘（两层贝塞尔，底部）
    val backPath = Path().apply {
        moveTo(0f, height * 0.82f)
        cubicTo(width * 0.25f, height * 0.70f, width * 0.55f, height * 0.76f, width, height * 0.80f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
    drawPath(path = backPath, color = hillBack)
    val frontPath = Path().apply {
        moveTo(0f, height * 0.90f)
        cubicTo(width * 0.30f, height * 0.80f, width * 0.65f, height * 0.86f, width, height * 0.88f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
    drawPath(path = frontPath, color = hillFront)
}

// 辉光尘点（2.31：歌词上面一些点碎）：歌词区上方缓慢上浮、闪烁的微光点，无状态（位置只由 timeSec + 种子决定）。
private fun DrawScope.drawLyricDust(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    seedKey: String,
    lineIndex: Int,
) {
    if (width <= 0f || height <= 0f) return
    val colors = listOf(Color(0xFFFFFFFF), Color(0xFF7DD7FF), Color(0xFFFF9DE2), Color(0xFFFFD76E))
    val params = StageSeedCache.get("dust|$seedKey|$lineIndex", 24 * 3) { arr ->
        repeat(24) { i ->
            val r = Random(seedKey.hashCode() * 17L + lineIndex * 331L + i * 977L)
            arr[i * 3] = r.nextFloat()
            arr[i * 3 + 1] = 0.02f + r.nextFloat() * 0.05f
            arr[i * 3 + 2] = 0.8f + r.nextFloat() * 1.6f
        }
    }
    repeat(24) { i ->
        val sx = params[i * 3]
        val speed = params[i * 3 + 1] // 很慢：每秒上浮 2%–7% 屏高
        val phase = ((timeSec * speed + sx) % 1f + 1f) % 1f
        val x = width * sx + sin(timeSec * 0.3f + i * 1.3f) * width * 0.015f
        val y = height * 0.48f - phase * height * 0.30f // 歌词区上方带状
        val twinkle = 0.5f + 0.5f * sin(timeSec * 1.1f + i * 2.4f)
        val alpha = ((1f - phase) * 0.55f * twinkle * (0.6f + level * 0.4f)).coerceIn(0f, 1f)
        val radius = params[i * 3 + 2].dp.toPx()
        drawCircle(
            color = colors[i % colors.size].copy(alpha = alpha),
            radius = radius,
            center = Offset(x, y),
        )
    }
}

// 2.30 歌词环游 + 歌词皮肤（按五大平台演示页重做，替换 2.16 透视网格/霓虹带 + 2.29 小字环）：
// 大椭圆轨道（虚线环）上排附近歌词句、缓慢旋转、正面亮反面暗、当前句点亮 + 中心光晕；
// 当前句另在歌词层用流动金粉渐变字（酷我歌词皮肤，见 StageLyricCenter 的 skinGradient）。
// 2.31：补歌词皮肤场景（4 套插画场景 7 秒轮换，轨道后方加暗罩保可读）；
// 轨道改双圈（大圈 + 小圈分流歌词句，窗口 ±6，转速 0.05，不重叠不闪眼）；歌词上方加辉光尘点。
private fun DrawScope.drawNeonStage(
    width: Float,
    height: Float,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    festival: FestivalMood?,
    base: Color,
    accent: Color,
    template: LyricVisualTemplate,
    songKey: String,
    lines: List<LyricLine>,
    current: Int,
    displayPos: Long,
    textMeasurer: TextMeasurer,
) {
    if (width <= 0f || height <= 0f) return
    val pulse = level
    val cx = width * 0.5f
    val cy = height * 0.5f
    val minDim = minOf(width, height)
    // 歌词皮肤场景：天空 + 太阳 + 山丘（7 秒一换）
    drawSkinScene(width, height, timeSec)
    // 轨道后方暗罩：中央柔和压暗，保轨道字和歌词可读（太阳在右上，罩不到）
    val shadeR = minDim * 0.48f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent),
            center = Offset(cx, cy),
            radius = shadeR,
        ),
        radius = shadeR,
        center = Offset(cx, cy),
    )
    // 中心光晕（演示：alpha 0.16+pulse*0.1）
    val rBig = minDim * 0.38f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF67E8F9).copy(alpha = 0.16f + pulse * 0.10f),
                Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = rBig * 0.9f,
        ),
        radius = rBig * 0.9f,
        center = Offset(cx, cy),
    )
    // 双圈轨道：大圈 R=0.38·min + 小圈 R=0.24·min，虚线
    val rSmall = minDim * 0.24f
    val bigPath = Path().apply {
        addOval(Rect(cx - rBig, cy - rBig * 0.62f, cx + rBig, cy + rBig * 0.62f))
    }
    drawPath(
        path = bigPath,
        color = Color.White.copy(alpha = 0.25f + pulse * 0.15f),
        style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 9f), 0f)),
    )
    val smallPath = Path().apply {
        addOval(Rect(cx - rSmall, cy - rSmall * 0.62f, cx + rSmall, cy + rSmall * 0.62f))
    }
    drawPath(
        path = smallPath,
        color = Color.White.copy(alpha = 0.18f + pulse * 0.10f),
        style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f), 0f)),
    )
    // 轨道上的歌词句：当前句前后各 6 句；偶数偏移上大圈、奇数偏移上小圈；慢转 0.05 rad/s
    // 2.45：轨道歌词不重叠——当前句只在中间大字显示，轨道上不画；轨道句先算好矩形，
    // 撞上中央歌词区（歌词三行，约 cy-92dp~cy+8dp）或撞上已画的轨道句就跳过，不画出来。
    if (lines.isNotEmpty() && current >= 0) {
        val ringAngle = timeSec * 0.05f
        val style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
        val centerTop = cy - 92.dp.toPx()
        val centerBottom = cy + 8.dp.toPx()
        val gap = 6.dp.toPx()
        val placed = ArrayList<Rect>()
        val drawRingLine: DrawScope.(offset: Int, radius: Float, angle: Float) -> Unit = { offset, radius, angle ->
            if (offset != 0) {
                val j = current + offset
                val text = lines[j].text
                if (text.isNotEmpty()) {
                    val pos = Offset(cx + cos(angle) * radius, cy + sin(angle) * radius * 0.62f)
                    val brightness = 0.5f + 0.5f * sin(angle)
                    val alpha = (0.30f + 0.55f * brightness).coerceIn(0f, 1f)
                    val layout = StageTextCache.layout(textMeasurer, text, style)
                    val size = layout.size
                    val rect = Rect(
                        pos.x - size.width / 2f - gap,
                        pos.y - size.height / 2f - gap,
                        pos.x + size.width / 2f + gap,
                        pos.y + size.height / 2f + gap,
                    )
                    val hitsCenter = rect.bottom > centerTop && rect.top < centerBottom
                    val hitsPlaced = placed.any { it.overlaps(rect) }
                    if (!hitsCenter && !hitsPlaced) {
                        placed.add(rect)
                        drawText(
                            textLayoutResult = layout,
                            color = Color.White.copy(alpha = alpha),
                            topLeft = Offset(pos.x - size.width / 2f, pos.y - size.height / 2f),
                        )
                    }
                }
            }
        }
        val offsets = (-6..6).filter { current + it in lines.indices }
        val bigOffsets = offsets.filter { it % 2 == 0 }
        val smallOffsets = offsets.filter { it % 2 != 0 }
        bigOffsets.forEachIndexed { k, off ->
            val angle = ringAngle + k * (2f * PI.toFloat() / bigOffsets.size)
            drawRingLine(off, rBig, angle)
        }
        smallOffsets.forEachIndexed { k, off ->
            val angle = ringAngle + PI.toFloat() / smallOffsets.size + k * (2f * PI.toFloat() / smallOffsets.size)
            drawRingLine(off, rSmall, angle)
        }
    }
    // 歌词上方辉光尘点（2.31：歌词上面一些点碎）
    drawLyricDust(width, height, timeSec, level, songKey, current)
    drawStageVignette(width, height)
}

// 2.29：当前句每字起唱时间（毫秒，绝对）；优先用 words 逐字时间轴，对不上正文时按字数均分行时长。
private fun lyricCharStartTimes(line: LyricLine, lines: List<LyricLine>, current: Int): LongArray {
    val text = line.text
    val nextStart = lines.getOrNull(current + 1)?.timeMs ?: (line.timeMs + 4000L)
    val lineDurMs = (nextStart - line.timeMs).coerceAtLeast(800L)
    val chars = text.toList()
    val charStarts = LongArray(chars.size) { i -> line.timeMs + lineDurMs * i / chars.size }
    val wordText = line.words.joinToString("") { it.text }
    if (line.words.isNotEmpty() && wordText == text) {
        var ci = 0
        line.words.forEachIndexed { wi, word ->
            val wordEnd = if (wi + 1 < line.words.size) line.words[wi + 1].timeMs else nextStart
            val wordDur = (wordEnd - word.timeMs).coerceAtLeast(1L)
            val wchars = word.text.toList()
            wchars.forEachIndexed { j, _ ->
                if (ci < chars.size) charStarts[ci] = word.timeMs + wordDur * j / wchars.size
                ci++
            }
        }
    }
    return charStarts
}

// 3.5x 纵深打底：平色底 → 三段纵深渐变（顶暗、中亮、底近黑）+ 中央氛围光晕（跟歌取色、跟音乐呼吸）
// + 地板（地平线光带 + 主色反光晕）+ 暗角。
// 原来的整块平色底是“廉价感”头号来源，先换掉它。
private fun DrawScope.drawStageDepth(
    width: Float,
    height: Float,
    base: Color,
    accent: Color,
    timeSec: Float,
    level: Float,
    mood: SongMood,
    festival: FestivalMood?,
) {
    if (width <= 0f || height <= 0f) return
    // 跟歌取色：氛围光晕色 = 舞台主色往封面主色偏 35%；节日窗口内再往节日主色偏 30%
    var halo = accent
    mood.accent?.let { halo = mixStageColor(halo, it, 0.35f) }
    festival?.let { halo = mixStageColor(halo, it.accent, 0.30f) }
    // 上下渐变：顶 0.45×、中原色、底 0.18×，拉出顶底纵深
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(darkenStageColor(base, 0.45f), base, darkenStageColor(base, 0.18f)),
            startY = 0f,
            endY = height,
        ),
        size = Size(width, height),
    )
    // 中央氛围光晕：歌词区背后一团柔光，跟着音乐呼吸
    val haloCx = width * 0.5f
    val haloCy = height * 0.42f
    val haloR = minOf(width, height) * 0.66f * (1f + level * 0.10f)
    val haloAlpha = (0.10f + level * 0.10f).coerceIn(0f, 0.28f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(halo.copy(alpha = haloAlpha), halo.copy(alpha = haloAlpha * 0.4f), Color.Transparent),
            center = Offset(haloCx, haloCy),
            radius = haloR,
        ),
        radius = haloR,
        center = Offset(haloCx, haloCy),
    )
    // 冷暖 wash：暖歌加一层极淡暖纱、冷歌加一层极淡冷纱，整台跟着歌的情绪偏色
    val wash = when {
        mood.warmth >= 0.65f -> Color(0xFFFF9A3D).copy(alpha = 0.05f)
        mood.warmth <= 0.35f -> Color(0xFF4D7DFF).copy(alpha = 0.05f)
        else -> null
    }
    wash?.let { drawRect(color = it, size = Size(width, height)) }
    // 地板：底部 10% 压暗 + 地平线光带（主色）+ 主色反光晕
    val floorTop = height * 0.90f
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
            startY = floorTop,
            endY = height,
        ),
        topLeft = Offset(0f, floorTop),
        size = Size(width, height - floorTop),
    )
    drawRect(
        color = halo.copy(alpha = 0.16f + level * 0.10f),
        topLeft = Offset(0f, floorTop - 1.dp.toPx()),
        size = Size(width, 2.dp.toPx()),
    )
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(halo.copy(alpha = (0.12f + level * 0.10f).coerceIn(0f, 0.3f)), Color.Transparent),
            center = Offset(width * 0.5f, floorTop),
            radius = width * 0.42f,
        ),
        topLeft = Offset(width * 0.08f, floorTop - 14.dp.toPx()),
        size = Size(width * 0.84f, 28.dp.toPx()),
    )
    // 暗角：四角压暗，中间亮出来，前景（歌词）自然浮在前面
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.32f)),
            center = Offset(width * 0.5f, height * 0.45f),
            radius = maxOf(width, height) * 0.72f,
        ),
        size = Size(width, height),
    )
    // 节日轻装饰：春节顶上挂红灯笼、圣诞飘雪；只画在背景层，不碰歌词
    festival?.let { drawFestivalDecor(width, height, timeSec, it) }
}

// 3.5x 节日轻装饰：春节 6 盏红灯笼（顶部轻摆）/ 圣诞 24 片雪花（缓慢飘落）；确定性位置，同首歌一致。
private fun DrawScope.drawFestivalDecor(width: Float, height: Float, timeSec: Float, festival: FestivalMood) {
    if (festival.lantern) {
        for (i in 0 until 6) {
            val fx = 0.08f + i * 0.168f
            val sway = sin(timeSec * 0.5f + i * 1.3f) * 4.dp.toPx()
            val cx = width * fx + sway
            val cy = height * 0.055f
            val w = 16.dp.toPx()
            val h = 20.dp.toPx()
            drawCircle(
                color = Color(0xFFFF3131).copy(alpha = 0.18f),
                radius = w,
                center = Offset(cx, cy),
            )
            drawRoundRect(
                color = Color(0xFFFF3131).copy(alpha = 0.85f),
                topLeft = Offset(cx - w / 2f, cy - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(6.dp.toPx()),
            )
            drawRect(
                color = Color(0xFFFFD98A).copy(alpha = 0.9f),
                topLeft = Offset(cx - w / 2f, cy - h / 2f - 3.dp.toPx()),
                size = Size(w, 3.dp.toPx()),
            )
            drawRect(
                color = Color(0xFFFFD98A).copy(alpha = 0.9f),
                topLeft = Offset(cx - w / 2f, cy + h / 2f),
                size = Size(w, 3.dp.toPx()),
            )
        }
    }
    if (festival.snow) {
        for (i in 0 until 24) {
            val seed = i * 41.3f
            val fx = abs(sin(seed)) * 0.96f + 0.02f
            val fallSpeed = 0.02f + abs(sin(seed * 1.7f)) * 0.025f
            val fy = ((timeSec * fallSpeed + abs(cos(seed * 1.9f))) % 1f) * height
            val swayX = sin(timeSec * 0.8f + seed) * 8.dp.toPx()
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = (1.2f + abs(sin(seed * 2.3f)) * 1.4f).dp.toPx(),
                center = Offset(width * fx + swayX, fy),
            )
        }
    }
}





// 星空：星轨（三条椭圆星轨，缓慢旋转）+ 月光（右上月盘 + 光晕，光晕轻脉动）。
// 3.50 星空背景按视频走：视频里没有月亮/星轨/银河/彗星/点块/光束，只有暗底 + 暖橙光晕 + 细网格 + 细线装饰 + 小星点。
// 月亮、星轨、银河、彗星、点块、光束全部撤掉（只改星空 id 6）；暖光晕（3.48，已在画布里画）与小星点（150 颗）留着。
// 细网格：全屏 40dp 间距、alpha 0.05；细线装饰：复用视觉器的 drawDecorations（模板 decor 参数，3.47 已设全 6 种、12 个、alpha 0.30、16–36dp）。
private fun DrawScope.drawStarScenery(
    width: Float,
    height: Float,
    timeSec: Float,
    template: LyricVisualTemplate,
    songKey: String,
    lineIndex: Int,
) {
    // 细网格：全屏淡格子
    val gridStep = 40.dp.toPx()
    val gridColor = Color.White.copy(alpha = 0.05f)
    var gx = 0f
    while (gx <= width) {
        drawLine(gridColor, Offset(gx, 0f), Offset(gx, height), strokeWidth = 1f)
        gx += gridStep
    }
    var gy = 0f
    while (gy <= height) {
        drawLine(gridColor, Offset(0f, gy), Offset(width, gy), strokeWidth = 1f)
        gy += gridStep
    }
    // 细线装饰：爱心/花/格/圆/加号/六边形（复用视觉器，与模板 decor 参数一致）
    drawDecorations(lineIndex, songKey.hashCode(), width, height, template)
}





@Composable
private fun LyricControlRow(
    visual: Boolean,
    onToggleVisual: () -> Unit,
    onFullscreen: () -> Unit,
    offsetMs: Int,
    totalOffsetMs: Int,
    onOffsetChange: (Int) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
    scale: Double = 1.0,
    twoPointArmed: Boolean = false,
    onToggleTwoPoint: () -> Unit = {},
    // 2.98 舞台钮：当前是否在舞台模板上（高亮），点一下出弹窗选舞台
    isStage: Boolean = false,
    onOpenStagePicker: () -> Unit = {},
) {
    // 2.94 回零不显示：回零钮删了，长按校准就是回零（onResetAll）。
    // TextButton 默认最小点按 48dp，2.93 只收内边距没用；整行去掉最小点按，
    // 钮按字 + 内边距走，− 0.00s + 那组收紧。
    // 3.00：不要居中那套——2.99 的三段式/Spacer 居中把按钮挤折行（全屏折成 全/屏、校准折成 校/准）。
    // 回到 2.98 单行 SpaceBetween（动效/全屏/舞台/校准/偏移组），只把间距收紧：
    // 钮横向内边距 4dp→2dp、−/+ 2dp→1dp、校准 4dp→2dp，一行放得下，不折行。
    // 数字仍在 − 和 + 中间，颜色仍是 onSurface 白。
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 3.07 第二阶段 C-edit（歌词控制行收窄）：三项由 ControlSurface
        // （kind=CHIP，横向内边距 12dp + 最小高 32dp）改成 controlButtonModifier
        // （横向 8dp / 纵向 4dp，无最小高），行总宽约 326dp → 约 266dp，
        // 320dp 窄屏不再折行；combinedClickable 仍同时处理点按与长按
        // （长按调编辑，不吞点按）；3.17：校准与 −/0.00s/+ 组也加胶囊框。
        // 隐藏后不渲染（设置页可恢复）。
        if (!ControlThemeStore.isElementHidden("music_lyric_visual")) {
            Text(
                text = if (visual) "动效" else "列表",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .combinedClickable(
                        onClick = onToggleVisual,
                        onLongClick = { ControlEditState.requestEdit("music_lyric_visual") },
                    )
                    .then(controlButtonModifier("music_lyric_visual", kind = ControlElementKind.CHIP))
                    .padding(horizontal = 3.dp)
                    .heightIn(min = 32.dp)
                    .wrapContentHeight(align = Alignment.CenterVertically),
            )
        }
        // 3.07 百变控件：全屏项只套表面外观（kind=CHIP），接法同上。
        if (!ControlThemeStore.isElementHidden("music_lyric_fullscreen")) {
            Text(
                text = "全屏",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .combinedClickable(
                        onClick = onFullscreen,
                        onLongClick = { ControlEditState.requestEdit("music_lyric_fullscreen") },
                    )
                    .then(controlButtonModifier("music_lyric_fullscreen", kind = ControlElementKind.CHIP))
                    .padding(horizontal = 3.dp)
                    .heightIn(min = 32.dp)
                    .wrapContentHeight(align = Alignment.CenterVertically),
            )
        }
        // 2.98 舞台钮：点一下出弹窗，选哪个舞台就进哪个；
        // 在舞台模板上时字变主题主色加粗（跟校准待命同款高亮）。回零已由长按校准替代，收紧间距后这里有位置。
        // 3.07 百变控件：舞台项只套表面外观（kind=CHIP），接法同上。
        if (!ControlThemeStore.isElementHidden("music_lyric_stage")) {
            Text(
                text = "舞台",
                style = MaterialTheme.typography.bodyLarge,
                color = if (isStage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isStage) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .combinedClickable(
                        onClick = onOpenStagePicker,
                        onLongClick = { ControlEditState.requestEdit("music_lyric_stage") },
                    )
                    .then(controlButtonModifier("music_lyric_stage", kind = ControlElementKind.CHIP))
                    .padding(horizontal = 3.dp)
                    .heightIn(min = 32.dp)
                    .wrapContentHeight(align = Alignment.CenterVertically),
            )
        }
        // 2.92 校准待命：点一下进两点校准，再点取消；待命时点行是校准点，不跳播
        // 2.94 回零不显示：回零钮删了，长按校准就是回零
        Text(
            text = "校准",
            style = MaterialTheme.typography.bodyLarge,
            color = if (twoPointArmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (twoPointArmed) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier
                .combinedClickable(
                    onClick = onToggleTwoPoint,
                    onLongClick = { onResetAll() },
                )
                .then(controlButtonModifier("music_lyric_calibrate", kind = ControlElementKind.CHIP))
                .padding(horizontal = 3.dp)
                .heightIn(min = 32.dp)
                .wrapContentHeight(align = Alignment.CenterVertically),
        )
        // 3.06：− / + 收紧——之前是 TextButton，钮内边距再小也有空荡，0.00s 离 − 太远；
        // 改成跟“校准”一样的纯 Text + clickable，横向只留 2dp，0.00s 往前贴近 −。
        // 3.17：−/0.00s/+ 整组一个胶囊框（id music_lyric_offset），与校准同款。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(controlButtonModifier("music_lyric_offset", kind = ControlElementKind.CHIP))
                .padding(horizontal = 3.dp)
                .heightIn(min = 32.dp)
                .wrapContentHeight(align = Alignment.CenterVertically),
        ) {
            Text(
                text = "−",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .clickable { onOffsetChange((offsetMs - 500).coerceAtLeast(-5000)) }
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            )
            Text(
                text = formatOffset(totalOffsetMs),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 2.dp),
                // 2.99：偏移数字跟 − / + 同色（onSurface）——之前 onSurfaceVariant 在棕色主题上显脏绿，跟两边白色不搭
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (scale != 1.0) {
                Text(
                    text = "×" + "%.2f".format(scale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "+",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .clickable { onOffsetChange((offsetMs + 500).coerceAtMost(5000)) }
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
    }
}

private fun formatOffset(ms: Int): String {
    val absMs = abs(ms)
    val sign = if (ms > 0) "+" else if (ms < 0) "−" else ""
    return sign + (absMs / 1000) + "." + (absMs % 1000 / 10).toString().padStart(2, '0') + "s"
}

// 2.90 第 5 项 5B：行级全屏列表——只有错落横排一种布局（plan.md §0.4 纠正：其余三款行级变体与 MUSIC_LYRIC_SCATTER_TEMPLATE 作废，不做）。
// 主区小列表：每行横向错开 x = (index % 3) × 24dp、左对齐，行间距 10dp，偶行 −2°、奇行 +2°。
// 2.91 第 3 项：全屏列表居中（centered = true）——错开 x 偏移删除、行文本 TextAlign.Center；其余不动。
// 2.94：主区小列表也居中（调用处 centered = true），与全屏一致；倾斜保留。
// 当前行主题主色 + Bold + ×1.12，非当前行 onSurfaceVariant。主区小列表与全屏列表共用同一 composable，两边同步。点行跳播、长按校准不动。
@Composable
private fun MusicLyrics(
    lines: List<LyricLine>,
    positionMs: Long,
    onSeekLine: (Long) -> Unit,
    onCalibrateLine: (LyricLine) -> Unit,
    modifier: Modifier = Modifier,
    jumpToCurrentTick: Int = 0,
    centered: Boolean = false,
) {
    val listState = rememberLazyListState()
    val current = remember(lines, positionMs) { lyricIndex(lines, positionMs) }
    // 手动滚动保护：用户手指拖动结束时记时间，5 秒内不自动跟随（5 秒无操作后下一行切换恢复跟随）；
    // 只认 DragInteraction（手指拖动），程序滚动（自动跟随/回到当前行）不触发。
    var userScrolledAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collectLatest { interaction ->
            if (interaction is DragInteraction.Stop || interaction is DragInteraction.Cancel) {
                userScrolledAt = System.currentTimeMillis()
            }
        }
    }
    LaunchedEffect(current) {
        if (current >= 0 && System.currentTimeMillis() - userScrolledAt >= 5000L) {
            listState.animateScrollToItem((current - 1).coerceAtLeast(0))
        }
    }
    // 全屏标题行“回到当前行”：清保护、立刻跳回当前行
    LaunchedEffect(jumpToCurrentTick) {
        if (jumpToCurrentTick > 0 && current >= 0) {
            userScrolledAt = 0L
            listState.animateScrollToItem((current - 1).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        itemsIndexed(lines) { index, line ->
            val active = index == current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { rotationZ = if (index % 2 == 0) -2f else 2f }
                    .padding(
                        start = if (centered) 0.dp else ((index % 3) * 24).dp,
                        top = 10.dp,
                        bottom = 10.dp,
                    ),
            ) {
                Text(
                    text = line.text,
                    style = if (active) {
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = MaterialTheme.typography.titleMedium.fontSize * 1.12f,
                        )
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onSeekLine(line.timeMs) },
                            onLongClick = { onCalibrateLine(line) },
                        ),
                )
            }
        }
    }
}

@Composable
private fun MusicWaveProgress(
    positionMs: Long,
    durationMs: Long,
    waveSeed: Int,
    playing: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val amplitudes = remember { WaveAmplitudeCache() }
    val duration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (positionMs.toFloat() / duration).coerceIn(0f, 1f)

    val phaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) {
            phaseState.value = 0f
            return@LaunchedEffect
        }
        var startNanos = 0L
        var lastEmitNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (startNanos == 0L) {
                    startNanos = now
                    lastEmitNanos = now
                }
                if (now - lastEmitNanos >= WAVE_FRAME_INTERVAL_NANOS) {
                    lastEmitNanos = now
                    val elapsed = (now - startNanos) % WAVE_PERIOD_NANOS
                    phaseState.value = elapsed.toFloat() / WAVE_PERIOD_NANOS.toFloat() * TWO_PI
                }
            }
        }
    }

    val playedColor = MaterialTheme.colorScheme.onSurface
    val idleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0) {
                            val target = (offset.x / size.width).coerceIn(0f, 1f)
                            onSeek((target * durationMs).toLong())
                        }
                    }
                }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragFraction = (dragFraction + delta / widthPx).coerceIn(0f, 1f)
                    },
                    onDragStarted = { offset ->
                        dragging = true
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    },
                    onDragStopped = {
                        dragging = false
                        if (durationMs > 0) onSeek((dragFraction * durationMs).toLong())
                    },
                ),
        ) {
            val barWidth = 3.dp.toPx()
            val step = barWidth + 1.5.dp.toPx()
            val count = (size.width / step).toInt().coerceAtLeast(1)
            val centerY = size.height / 2f
            val minHeight = 4.dp.toPx()
            val maxHeight = (size.height - 2.dp.toPx()).coerceAtLeast(minHeight)
            val playedX = size.width * fraction
            val phase = phaseState.value
            val amplitudeValues = amplitudes.get(count, waveSeed)

            for (index in 0 until count) {
                val amplitude = amplitudeValues[index] *
                    (0.84f + 0.16f * sin(phase + index * 0.35f))
                val barHeight = (minHeight + (maxHeight - minHeight) * amplitude)
                    .coerceIn(minHeight, maxHeight)
                val x = index * step + barWidth / 2f
                drawRoundRect(
                    color = if (x <= playedX) playedColor else idleColor,
                    topLeft = Offset(x - barWidth / 2f, centerY - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(if (dragging) (dragFraction * durationMs).toLong() else positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val SkipButtonSize = 64.dp

private val PlayButtonWidth = 84.dp

private val PlayButtonHeight = 76.dp

// 播放钮三档（2.82 四档，2.91 去掉特大）：小/中/大，12dp 一档；中档就是现在的 84×76。长按播放钮切换，存 KV。
// 2.84：设置面板里的胶囊选项——选中是主题主色底 + 白字，没选中是灰底 + 黑字，一眼认得出
/**
 * 搜歌词面板（2.95）：预填可编辑的“歌名 歌手”，候选逐词优先；点候选先预览，
 * 点“应用”按歌锁定；面板里也能导入本地 .lrc 文件或粘贴 lrc 文本。
 */
@Composable
private fun LyricSearchSheet(
    songKey: String,
    title: String,
    artist: String,
    platform: String,
    musicId: String,
    durationSec: Int,
    onClose: () -> Unit,
    onReloadLyric: () -> Unit,
) {
    var queryTitle by remember { mutableStateOf(title) }
    var queryArtist by remember { mutableStateOf(artist) }
    var candidates by remember { mutableStateOf<List<MusicLyricSearch.LyricCandidate>>(emptyList()) }
    var selected by remember { mutableStateOf<MusicLyricSearch.LyricCandidate?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchDone by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val hasLocked = MusicLyricSearch.Lock.getLocked(songKey) != null
    /**
     * 导入歌词：先按原样解析；纯文本（无时间标签）按时长均匀转成定时 LRC 再存，
     * 存的是能解析的版本，仍读不到有效行返回 false。
     */
    fun importText(raw: String): Boolean {
        if (raw.isBlank()) return false
        val timed = if (MusicLrc.parse(raw).isEmpty()) MusicLyricSearch.toTimedLrc(raw, durationSec) else raw
        if (MusicLrc.parse(timed).isEmpty()) return false
        MusicLyricSearch.Lock.saveLocked(songKey, timed, "导入")
        return true
    }
    val lrcLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                }.getOrNull()
            }.orEmpty()
            if (!importText(text)) {
                Toast.makeText(context, "没有读到有效歌词行", Toast.LENGTH_SHORT).show()
                return@launch
            }
            onReloadLyric()
            Toast.makeText(context, "已导入歌词", Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    fun doSearch() {
        val song = MusicSong(
            id = musicId,
            title = queryTitle.trim().ifBlank { title },
            artist = queryArtist.trim().ifBlank { artist },
            platform = platform,
            durationSec = durationSec,
        )
        searching = true
        searchDone = false
        selected = null
        scope.launch {
            val list = runCatching {
                MusicRepository.searchLyricCandidates(song, queryTitle, queryArtist)
            }.getOrElse { emptyList() }
            candidates = list
            searching = false
            searchDone = true
        }
    }
    AVBoxBottomSheet(
        onDismissRequest = onClose,
        title = "搜歌词",
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        isScrollable = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            OutlinedTextField(
                value = queryTitle,
                onValueChange = { queryTitle = it },
                label = { Text("歌名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = queryArtist,
                onValueChange = { queryArtist = it },
                label = { Text("歌手") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { doSearch() }) {
                    Text("搜索", style = MaterialTheme.typography.bodyLarge)
                }
                if (hasLocked) {
                    TextButton(onClick = {
                        MusicLyricSearch.Lock.clearLocked(songKey)
                        onReloadLyric()
                        Toast.makeText(context, "已清除锁定", Toast.LENGTH_SHORT).show()
                        onClose()
                    }) {
                        Text("清除锁定", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (searching) {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator()
            }
            if (searchDone && candidates.isEmpty() && !searching) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "没找到匹配的歌词，试试改歌名/歌手，或导入本地歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            candidates.forEach { candidate ->
                Spacer(Modifier.height(8.dp))
                LyricCandidateRow(
                    candidate = candidate,
                    selected = selected == candidate,
                    onClick = { selected = candidate },
                )
            }
            if (selected != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = selected!!.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    val c = selected ?: return@TextButton
                    MusicLyricSearch.Lock.saveLocked(songKey, c.lrc, c.source)
                    onReloadLyric()
                    Toast.makeText(context, "已锁定歌词（" + c.source + "）", Toast.LENGTH_SHORT).show()
                    onClose()
                }) {
                    Text("应用", style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "导入歌词",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pasteText,
                onValueChange = { pasteText = it },
                label = { Text("粘贴 lrc 文本") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                minLines = 4,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = {
                    if (!importText(pasteText)) {
                        Toast.makeText(context, "没有读到有效歌词行", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    onReloadLyric()
                    Toast.makeText(context, "已导入歌词", Toast.LENGTH_SHORT).show()
                    onClose()
                }) {
                    Text("导入粘贴的歌词", style = MaterialTheme.typography.bodyLarge)
                }
                TextButton(onClick = { lrcLauncher.launch("*/*") }) {
                    Text("选择 .lrc 文件", style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 搜歌词候选行：歌名/歌手/来源/时长/逐词或逐行标记/前两行预览；选中态用主题主色底。 */
@Composable
private fun LyricCandidateRow(
    candidate: MusicLyricSearch.LyricCandidate,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceContainer,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = candidate.title + " - " + candidate.artist,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = candidate.source +
                (if (candidate.durationSec > 0) " · " + candidate.durationText else "") +
                " · " + if (candidate.wordTimed) "逐词" else "逐行",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (candidate.preview.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = candidate.preview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

private val PlayButtonSizes = listOf(72.dp to 64.dp, 84.dp to 76.dp, 96.dp to 88.dp)
private val PlayButtonSizeNames = listOf("小", "中", "大")

// 呼吸方式四档（2.82）：跟音乐/慢呼吸/心跳/涟漪。长按涟漪环（按钮外圈）切换，存 KV。
private val BreathModeNames = listOf("跟音乐", "慢呼吸", "涟漪")
private val LyricTextColorNames = listOf("自动", "白色", "黑色", "主题色")
private val LyricGlowModeNames = listOf("自动", "柔和", "快速", "脉冲")

// 2.98 舞台钮：只留星空一款（2026-12-05：演唱会/剧院/沙画/游子归家/武侠已删）
// 2.16：舞台五款——星空 / 极光 / 黑胶 / 频谱 / 霓虹；2.18：变装秀、维密秀已删，回到五款。
private val StageTemplateIds = listOf("xingkongwutai", "jiguangwutai", "heijiao", "pinpu", "nihongwutai", "xuehuawutai")
// 2026-12-05 已删的五个舞台 id：旧存值落到星空
private val RemovedStageIds = listOf("yanchanghui", "juyuan", "shahua", "youzi", "wuxia", "bianzhuangxiu", "weimi") // 2.18：变装秀/维密秀已删，有旧存值时回星空
// 3.00：舞台名单独列——动效模板里不要舞台，舞台只在舞台弹窗里；LyricTemplateNames/Ids 从此不含舞台，舞台弹窗用这张名表
private val StageTemplateNames = listOf("星空", "神光", "唱片机", "流星雨", "歌词环游", "雪花")

// 2.90 第 5 项 5A：词级动效模板——流光（默认）/ 青澜 / 星图 / 霓虹（2.91 替换第 4 款）/ 气泡 / 云阶 / 空间画布 / 雨天 / 四季 / 雾笺 / 町景 / 商籁（2.99 补 ICHIGOMUSIC 11 款里缺的 8 款）；3.00 起不含舞台三款（舞台只在舞台弹窗）
private val LyricTemplateNames = listOf("流光", "青澜", "星图", "霓虹", "气泡", "云阶", "空间画布", "雨天", "四季", "雾笺", "町景", "商籁")
private val LyricTemplateIds = listOf("liuguang", "qinglan", "xingtu", "nihong", "qipao", "yunjie", "kongjian", "xiayu", "siji", "wujian", "tingjing", "shanglai")

private val SkipToPlayGap = 20.dp

private val PlayToSkipGap = 22.dp

private val PlaybackControlsWidth = SkipButtonSize * 2 + PlayButtonWidth + SkipToPlayGap + PlayToSkipGap

@Composable
private fun MusicControls(
    playing: Boolean,
    buffering: Boolean,
    liveLevel: Float, // 3.5x：可视化音量由播放页上提传入（与舞台共用同一份）
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    buttonSizeIndex: Int,
    breathMode: Int,
    onSizeChange: (Int) -> Unit,
    onBreathChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 播放钮大小四档（2.82）：长按播放钮切换；呼吸方式四档（2.82）：长按涟漪环切换。状态在播放页，设置面板共用。
    val buttonSize = PlayButtonSizes[buttonSizeIndex.coerceIn(0, PlayButtonSizes.lastIndex)]
    val buttonWidth = buttonSize.first
    val buttonHeight = buttonSize.second
    val buttonBoxSize = buttonWidth + 48.dp
    val tipScope = rememberCoroutineScope()
    var tipHideJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val targetLevel = if (playing && !buffering) liveLevel else 0f
    val smoothLevel by animateFloatAsState(
        targetValue = targetLevel,
        animationSpec = tween(120),
        label = "playRippleLevel",
    )

    // 呼吸方式（2.82）：0 跟音乐（按钮跟着音量胀缩）、1 慢呼吸（3 秒一呼一吸，不跟音乐）、
    // 2 涟漪（1.8 秒一胀一缩）。2.84 起不画圈了，三档全是按钮自己放大缩小。2.85：心跳去掉了（用户 2026-11-13 06:50），只剩三档。
    var modeTime by remember { mutableStateOf(0f) }
    LaunchedEffect(breathMode, playing, buffering) {
        if (!playing || buffering || breathMode == 0) return@LaunchedEffect
        while (true) {
            delay(33)
            modeTime += 0.033f
        }
    }
    val breathActive = playing && !buffering
    val breathLevel = when (breathMode) {
        1 -> if (!breathActive) 0f else 0.5f + 0.5f * sin(modeTime * 2f * PI.toFloat() / 3f)
        2 -> if (!breathActive) 0f else 0.5f + 0.5f * sin(modeTime * 2f * PI.toFloat() / 1.8f)
        else -> smoothLevel
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScallopControlButton(
            iconRes = R.drawable.player_ic_prev,
            label = stringResource(R.string.music_previous),
            onClick = onPrevious,
            // 3.07 百变控件：上一曲钮。
            controlId = "music_prev",
        )
        Spacer(Modifier.width(SkipToPlayGap))
        Box(
            modifier = Modifier.size(buttonBoxSize)
                // 2.82：长按按钮外圈区域切换呼吸方式；长按按钮本身是换大小。点外圈不做事，不出水波纹。
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = {
                        val next = (breathMode + 1) % BreathModeNames.size
                        onBreathChange(next)
                        PlayerTipBridge.setTip("呼吸：" + BreathModeNames[next], false, false)
                        tipHideJob?.cancel()
                        tipHideJob = tipScope.launch {
                            delay(1500)
                            PlayerTipBridge.hide()
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 2.84：外圈去掉了，不画环了——呼吸就是按钮自己放大缩小，胀幅加大到 0.25 才看得出
            Box(
                modifier = Modifier
                    .size(width = buttonWidth, height = buttonHeight)
                    .graphicsLayer {
                        val scale = 1f + 0.25f * breathLevel
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(PlayButtonShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .combinedClickable(
                        onClick = onTogglePlay,
                        onLongClick = {
                            val next = (buttonSizeIndex + 1) % PlayButtonSizes.size
                            onSizeChange(next)
                            PlayerTipBridge.setTip("播放胶囊：" + PlayButtonSizeNames[next], false, false)
                            tipHideJob?.cancel()
                            tipHideJob = tipScope.launch {
                                delay(1500)
                                PlayerTipBridge.hide()
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (buffering) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp),
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            if (playing) R.drawable.player_ic_pause else R.drawable.player_ic_play,
                        ),
                        contentDescription = stringResource(if (playing) R.string.common_pause else R.string.common_play),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(PlayToSkipGap))
        ScallopControlButton(
            iconRes = R.drawable.player_ic_next,
            label = stringResource(R.string.music_next),
            onClick = onNext,
            // 3.07 百变控件：下一曲钮。
            controlId = "music_next",
        )
    }
}

@Composable
private fun ScallopControlButton(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    // 3.07 百变控件：稳定元素 id（调用处写死，如 "music_prev"）。
    controlId: String,
) {
    // 3.07 第二阶段 C-edit：隐藏后不渲染（设置页可恢复）；上一曲 / 下一曲同进同出于此。
    if (ControlThemeStore.isElementHidden(controlId)) return
    Box(
        modifier = Modifier
            .size(SkipButtonSize)
            // 3.07 百变控件：combinedClickable 放尺寸之后、表面之前（点按区含表面内边距），
            // 长按调编辑，不吞点按；扇贝形状仍由内层 clip 保留。
            .combinedClickable(
                onClick = onClick,
                onLongClick = { ControlEditState.requestEdit(controlId) },
            )
            // 3.07：只套轻量外观（形状裁剪 + slate 淡底 + 强调色描边）。
            // 3.25：扇贝回来——surfaceBright 0.5 的扇贝底不再按总开关关掉，
            // 画在 controlButtonModifier 的胶囊底上面（clip 成扇贝形），
            // 就跟参考图一样（白扇贝在灰圆角方块上）；扇贝形底与圆角矩形底
            // 轮廓不同是正常的，参考图就是这样叠的。
            // 3.19：上一曲 / 下一曲描边恢复——与底栏同一道描边（controlButtonModifier 的 1dp
            // 边，颜色走胶囊描边颜色卡），仍在同一链里画；扇贝 clip 与底色不动。
            .then(controlButtonModifier(controlId))
            .clip(ScallopIconShape)
            .background(MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(28.dp),
        )
    }
}

private val CapsuleShape = RoundedCornerShape(percent = 50)

private val PlayButtonShape: Shape = EggShape()

private class EggShape(
    private val topControl: Float = 0.45f,
    private val bottomControl: Float = 0.60f,
) : Shape {

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val rx = w / 2f
        val path = Path().apply {
            moveTo(cx, 0f)
            cubicTo(cx + rx * topControl, 0f, cx + rx, h * 0.18f, cx + rx, h * 0.55f)
            cubicTo(cx + rx, h * 0.85f, cx + rx * bottomControl, h, cx, h)
            cubicTo(cx - rx * bottomControl, h, cx - rx, h * 0.85f, cx - rx, h * 0.55f)
            cubicTo(cx - rx, h * 0.18f, cx - rx * topControl, 0f, cx, 0f)
            close()
        }
        return Outline.Generic(path)
    }
}

private val ScallopIconShape: Shape = ScallopShape()

private val TWO_PI = (2f * PI).toFloat()

private const val WAVE_PERIOD_NANOS = 2_000_000_000L

private const val WAVE_FRAME_INTERVAL_NANOS = 1_000_000_000L / 30

@Composable
private fun MusicTipOverlay() {
    val tip = PlayerTipBridge.state
    if (tip.msg.isEmpty()) return
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tip.loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = tip.msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (tip.err) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private class WaveAmplitudeCache {
    private var seed = Int.MIN_VALUE
    private var count = -1
    private var values = FloatArray(0)

    fun get(count: Int, seed: Int): FloatArray {
        if (count != this.count || seed != this.seed) {
            this.count = count
            this.seed = seed
            values = FloatArray(count) { waveAmplitude(it, seed) }
        }
        return values
    }
}

private fun waveAmplitude(index: Int, seed: Int): Float {
    val fine = waveNoise(index, seed)
    val coarse = waveNoise(index / 5, seed + 17)
    return (0.35f + 0.65f * (0.6f * fine + 0.4f * coarse)).coerceIn(0.15f, 1f)
}

private fun waveNoise(value: Int, seed: Int): Float {
    var x = value * 374761393 + seed * 668265263
    x = (x xor (x shr 13)) * 1274126177
    x = x xor (x shr 16)
    return (x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
}

internal fun lyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.size - 1
    var result = -1
    while (low <= high) {
        val mid = (low + high) / 2
        if (lines[mid].timeMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

internal fun formatDuration(ms: Long): String {
    val safe = ms.coerceAtLeast(0L) / 1000
    val minute = safe / 60
    val second = safe % 60
    return "%d:%02d".format(minute, second)
}
