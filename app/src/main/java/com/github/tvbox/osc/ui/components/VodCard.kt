package com.github.tvbox.osc.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.github.tvbox.osc.ui.theme.ControlThemeStore
import com.github.tvbox.osc.ui.theme.EffectsConfig
import com.github.tvbox.osc.ui.theme.EffectsState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.bean.Movie

enum class VodCardStyle { Overlay, Stacked }

@Composable
fun VodCard(
    video: Movie.Video,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: VodCardStyle = VodCardStyle.Overlay,
    onPosterImage: ((coil3.Image) -> Unit)? = null,
    // 3.07 第二阶段 C-edit：海报层表面 modifier（只用于 Stacked 的
    // PressableCard 层）：多边形 / 心形只裁海报图，不裁下方标题字。
    // 默认空 = 不动；Overlay 仍走外层 modifier（标题在卡内，本就该一起裁）。
    posterSurfaceModifier: Modifier = Modifier,
    // 3.09 更正：true = 该海报由随心所欲接管（HomePage 海报行传）；总开关开时跳过
    // PressableCard 的原浮雕亮边（只留随心所欲那一层，避免双边）；总开关关时原浮雕照常画。
    controlThemeManaged: Boolean = false,
    // 海报卡标题长按出小编辑框：调用处传该海报的元素 id（posterElementId，
    // 与 posterSurfaceModifier 用同一个 id）；null = 不接长按（其他调用处）。
    // 只在 Stacked 样式里用——标题字在 PressableCard 外面，长按它不碰海报图。
    posterElementId: String? = null,
    // 3.15：直接传解析后的配置（墙面/列表页行级读数用：没有单张海报的
    // elementId 时走这里，读卡片组值）；null = 老路（有 id 按 id 解析，无 id 走全局）。
    effects: EffectsConfig? = null,
    // 2.64：海报宽高比覆盖（影廊轮播左右加宽、高度不变用）；null = 配置值
    posterAspectOverride: Float? = null,
) {
    // 3.10：单元素浮雕 / 曲面 / 光感覆盖的唯一解析点（海报）：posterElementId
    // 非空时按它解析（与 posterSurfaceModifier 同一个 id）；Overlay 与无 id
    // 的调用处为 null，走全局。解析一次，同时传给 PressableCard（浮雕 +
    // 成球判定）与 VodPoster（曲面 warp），两边用同一份配置，不会各读各的。
    // 首页 Stacked 接管海报（controlThemeManaged）总开关开时 PressableCard
    // 仍跳过 fxCardShadow——浮雕 / 光感覆盖在那条路下没有画的地方，见回报；
    // 曲面覆盖照常走 VodPoster。
    val posterEffects = effects ?: if (posterElementId != null) {
        resolveElementEffects(posterElementId, ControlElementKind.POSTER)
    } else {
        null
    }
    // 3.10 海报曲率大方框：图片到手时按同一个 elementId 上报给
    // PosterLoadState，controlSurfaceModifier 读到后在曲率开着时把 slate
    // 底 + 矩形描边收掉；没到手时底留着当衬底。只在 posterElementId 非空
    // 时上报（Stacked 首页/网格）；Overlay 与无 id 的调用处不报。
    // 调用方传的 onPosterImage 照常调（首页网格第 0 张的环境光种子）。
    // 3.16 占位图也要受控：图片到没到只在 VodPoster 内部知道，onImage
    // 回调上报；没到手时 PressableCard 不跳立体（球画不出来，立体得留着），
    // 到手后再按曲面成球的老逻辑跳。换图时重置。
    var posterLoaded by remember(video.pic) { mutableStateOf(false) }
    val posterImageLoaded: (coil3.Image) -> Unit = { image ->
        posterLoaded = true
        if (posterElementId != null) PosterLoadState.markLoaded(posterElementId)
        onPosterImage?.invoke(image)
    }
    // 73 海报透明: only the poster image fades (graphicsLayer alpha on
    // the VodPoster itself); title/subtitle/badge siblings stay fully
    // opaque, and the relief face (drawn by PressableCard's outer
    // modifier) is untouched. The card has no opaque background of
    // its own, so a faded poster lets the wallpaper show through.
    val posterAlpha = EffectsState.config.posterTransparencyFactor
    // 标题长按的 interactionSource：放函数顶层无条件 remember，避免条件分支里
    // remember 顺序变（posterElementId 为 null 时 combinedClickable 不挂它）。
    val titleInteractionSource = remember { MutableInteractionSource() }
    if (style == VodCardStyle.Stacked) {
        // 2.05 糖豆风三层（Mike 定：没有分割永远是一张海报，怎么调都是扁的）：
        // 下面一层影子、中间海报本体、上面一层高光，是三个真正的独立 Box，
        // 不是画在同一张海报上的 draw。影子层下面留出底部空间（间隙越大
        // 留越多），折叠行的 clip 裁的是 Column 的边，影子在 Column 里面，
        // 不被裁。圆弧边形状和随心所欲层同一套（jellyBulgeShapeFor），
        // 2.07：形状就是原圆角矩形（不鼓圆弧边），三层同尺寸；只有本体 +
        // 月牙高光 + 下面软影三样，warp 绕开、海报平着画。
        val jellyOn = ControlThemeStore.isControlThemeEnabled() && ControlThemeStore.isJellyEnabled()
        val jellyS = (posterEffects ?: EffectsState.config).reliefMagnitude
        val jellyLayerOn = jellyOn && jellyS > 0f
        val jellyCornerScale = (posterEffects ?: EffectsState.config).cornerScale
        // 2.07 新思路（做减法）：不再鼓圆弧边、不做书模型——形状就是原圆角矩形，
        // 三层同尺寸；只有本体 + 月牙高光 + 下面软影三样。warp 也绕开（海报平着画）。
        val jellyBulgeShape = if (jellyLayerOn) appCardShape(16.dp, jellyCornerScale) else null
        // 影子下面留的空间：间隙越大越远（0 → 18dp，200 → 28dp），影子核心在里面；
        // 影子更厚、离得更远，留的空间也得跟上，不然 fade 被裁出硬边。
        // 2.15：16.dp + bulgeDp*5（原来 12.dp + *4），新双椭圆影子更实、更靠下。
        val jellyShadowSpace = if (jellyLayerOn) (16.dp + (jellyBulgeDp() * 5f).dp) else 0.dp
        val jellyContentScale = 1f
        val jellyTopBottomScale = 1f
        val jellyBulge = 0.dp
        Column(modifier = modifier) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = jellyBulge,
                        end = jellyBulge,
                        top = jellyBulge,
                        bottom = jellyShadowSpace,
                    )
            ) {
                // 影子层（后/下）：和海报同尺寸，画软影椭圆；海报盖住它上半截，
                // 下面露出来就是浮起来的影子。
                // 影子是纯黑中性色（不取海报颜色）；峰值 0.34，强弱由拉杆管。
                if (jellyLayerOn) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio((posterAspectOverride ?: EffectsState.config.posterAspectRatio))
                            .graphicsLayer { scaleX = jellyTopBottomScale; scaleY = jellyTopBottomScale }
                            .jellyFloatShadow(jellyS)
                    )
                }
                PressableCard(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    // 3.07 第二阶段 C-edit：表面 modifier 套在海报卡这层（标题在外层 Column，
                    // 不进裁剪）；外层 modifier 不再带表面 modifier。
                    modifier = posterSurfaceModifier.then(
                        if (jellyLayerOn) Modifier.graphicsLayer { scaleX = jellyContentScale; scaleY = jellyContentScale } else Modifier
                    ),
                    shape = jellyBulgeShape
                        ?: appCardShape(16.dp, (posterEffects ?: EffectsState.config).cornerScale),
                    // 2.07：糖豆风开着海报平着画（warp 绕开），不做球面。
                    warp = !jellyLayerOn,
                    // 3.09 更正：接管的海报：总开关开 → 随心所欲层画、原浮雕不画；
                    // 总开关关 → 原浮雕画（恢复最初的 AVBox）。没接管的海报一律不动。
                    suppressRelief = jellyLayerOn && !ControlThemeStore.shouldDrawOriginalStyle(),
                    effects = posterEffects,
                    imageLoaded = posterLoaded,
                ) {
                    Box(modifier = Modifier.aspectRatio((posterAspectOverride ?: EffectsState.config.posterAspectRatio))) {
                        VodPoster(video.name, video.pic, year = video.year, sourceKey = video.sourceKey, tmdbCacheOnly = true, altName = video.en, onImage = posterImageLoaded, warp = !jellyLayerOn, effects = posterEffects, modifier = Modifier.graphicsLayer { alpha = posterAlpha })
                        RatingBadge(video, Modifier.align(Alignment.TopEnd))
                    }
                }
                // 高光层（前/上）：和海报同尺寸、同形状，盖在海报上面。
                // 2.15：垫子大面高光（jellyHighlightLayer / drawCushionFace）删掉——
                // 它的内面矩形（f = 1 - 0.12*s，360 时只有海报 57%）把白高光硬裁
                // 在矩形边上，就是强度拉满时海报中间的白色透明框框。
                // 现在只留两样：柔和边缘收暗（jellyEdgeShade，中心透明 → 边缘
                // 约 0.10 暗，平滑径向、不是硬暗带，鼓起靠它读成立体）+ 左上角
                // 月牙高光（jellyCrescentLayer）。鼓包强度仍跟糖豆风强度滑杆走
                // （s = reliefMagnitude = 强度/100）。warp 仍绕开（海报平着画）。
                // 糖豆风关着时不画。
                if (jellyLayerOn && jellyBulgeShape != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio((posterAspectOverride ?: EffectsState.config.posterAspectRatio))
                            .clip(jellyBulgeShape)
                            // 2.94 玻璃糖豆：海报图不糊，只加一圈玻璃亮边。
                            .border(1.2.dp, Color.White.copy(alpha = 0.35f * ControlThemeStore.glassHighlight()), jellyBulgeShape)
                            // 去掉垫子大面高光（drawCushionFace 的内面矩形就是白框框的根）；立体靠月牙 + 柔和边缘收暗 + 底软影
                            .jellyEdgeShade(jellyS)
                            .jellyCrescentLayer(jellyBulgeShape, jellyS)
                    )
                }
            }
            Text(
                text = rememberTranslatedText(video.name),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                // 海报卡标题长按出小编辑框（posterElementId 非空时才挂）：
                // 点标题字仍无反应（onClick 空实现、无涟漪），海报图点按播片 /
                // 长按出菜单一律不动（PressableCard 那边，没碰）。
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .then(
                        if (posterElementId != null) {
                            Modifier.combinedClickable(
                                interactionSource = titleInteractionSource,
                                indication = null,
                                onClick = {},
                                onLongClick = { ControlEditState.requestEdit(posterElementId) },
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        return
    }

    PressableCard(
        onClick = onClick,
        onLongClick = onLongClick,
        // 3.11 水光：Overlay 路没走 posterSurfaceModifier（无 id / 不上报
        // PosterLoadState），高光直接挂这里——总开关开且有解析值且强度 > 0
        // 才画，形状与卡片同款 16dp 圆角；Stacked 路走 controlSurfaceModifier
        // 里的中心水光，不重复挂。
        modifier = modifier.then(
            if (posterEffects != null && ControlThemeStore.isControlThemeEnabled() && posterEffects.waterGloss > 0) {
                Modifier.waterGlossSheen(appCardShape(16.dp, posterEffects.cornerScale), posterEffects.waterGloss / 200f)
            } else {
                Modifier
            },
        ),
        shape = appCardShape(16.dp, (posterEffects ?: EffectsState.config).cornerScale),
        warp = true,
        effects = posterEffects,
        imageLoaded = posterLoaded,
    ) {
        Box(modifier = Modifier.aspectRatio((posterAspectOverride ?: EffectsState.config.posterAspectRatio))) {
            VodPoster(video.name, video.pic, year = video.year, sourceKey = video.sourceKey, tmdbCacheOnly = true, altName = video.en, onImage = posterImageLoaded, warp = true, effects = posterEffects, modifier = Modifier.graphicsLayer { alpha = posterAlpha })
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.8f),
                        )
                    ),
            )
            RatingBadge(video, Modifier.align(Alignment.TopEnd))
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                Text(
                    text = rememberTranslatedText(video.name),
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    if (video.year > 0) append(video.year)
                    if (!video.area.isNullOrBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(video.area)
                    }
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingBadge(video: Movie.Video, modifier: Modifier = Modifier) {
    val badge = ratingBadgeText(video.note) ?: return
    Text(
        text = badge,
        // 悬浮立体: the badge text is engraved like the other
        // subtitles (RowSubtitle / subscription-card URL rows):
        // plain at strength 0, carved at +/-50. The pill itself
        // keeps its position, padding and clipping untouched — no
        // container bevel or shadow is added here.
        style = fxEngravedTextStyle(MaterialTheme.typography.labelMedium),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = modifier
            .padding(8.dp)
            .clip(appCardShape(12.dp))
            .background(wallpaperCardBackground(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), highTransparent = true))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private val RATING_SCORE_REGEX = Regex("评分[:：]?\\s*(\\d+(?:\\.\\d+)?)") // i18n: keep(源备注评分提取)
private val RATING_SCORE_SUFFIX_REGEX = Regex("^(\\d+(?:\\.\\d+)?)\\s*分$") // i18n: keep(源备注评分提取)

internal fun ratingBadgeText(note: String?): String? {
    val n = note?.trim().orEmpty()
    if (n.isEmpty()) return null
    val m = RATING_SCORE_REGEX.find(n)
        ?: RATING_SCORE_SUFFIX_REGEX.find(n)
    if (m != null) {
        val num = m.groupValues[1]
        return if (num.toFloatOrNull() == 0f) null else num
    }
    return n.takeIf { it.toFloatOrNull() != 0f }
}

internal fun isRatingNote(note: String?): Boolean {
    val n = note?.trim().orEmpty()
    if (n.isEmpty()) return false
    if (n.toFloatOrNull() != null) return true
    return ratingBadgeText(n) != n
}
