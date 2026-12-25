package com.github.tvbox.osc.ui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.Image
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.ui.components.ControlElementKind
import com.github.tvbox.osc.ui.components.VodCard
import com.github.tvbox.osc.ui.components.VodCardStyle
import com.github.tvbox.osc.ui.components.resolveElementEffects
import com.github.tvbox.osc.ui.theme.EffectsConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 海报墙（影廊/折叠共用）：海报带 3D 透视倾斜、上下交错，
 * 排在页面底色上，不套深色底框；每张海报都是独立的，
 * 前一张不盖后一张；每张海报下面都带影片信息（标题、集数徽章）。
 * 立体感只靠倾斜角度和透视，不靠重叠。
 * 只改排布和视觉样式，不改数据源、分类逻辑和点击跳转。
 *
 * 影廊：一面有深浅错落的画廊墙——倾斜 ±30°、透视 4×密度，
 * 奇数位下沉 36px 且缩到 0.94（更远），每张海报处在明显不同的
 * 前后深度上，像墙上挂着的一幅幅画、有深有浅。
 * 折叠：一块连起来折的折叠屏——倾斜 ±15°、透视 2.5×密度、
 * 只留横向三折叠，不下沉，不做纵向折。海报与海报之间都有缝
 * （10dp，先保证缝：海报可以收窄，缝不能省）；缝里不放铰链销，
 * 就是一条干净的缝，折的时候绕竖直折线转。
 * 1/2/3/4 列全部用同一个三折叠格式（Mike 手绘图那个——
 * 上段上宽下窄、中段竖直、下段上窄下宽，外边朝前、中间在后，
 * 像一本打开的书（山谷形）；横向三折叠，折线竖直，只绕 Y 轴折，
 * 不做 rotationX）。列数一切样式不变，只有列数变。
 * 折数 = 列数：1 列一折、2 列二折、3 列三折、4 列四折
 * （像华为 Mate XT 三折叠那样），列数切了折叠跟着变。
 * 两者一眼能分开：影廊是深浅错落的画廊墙，折叠是一块折起来的
 * 折叠屏；折叠比影廊更立体，靠的是“折”这个结构本身。
 */

// 影廊立体感参数（加强后）：倾斜 ±20°（2.10：Mike 说 30° 太大，改成 20°）、下沉 36px、远景缩放 0.94。
const val GALLERY_TILT_DEG = 20f
const val GALLERY_SINK_PX = 36f
// 影廊远景缩放：奇数位海报缩到 0.94，看着更远，与偶数位拉开前后深度。
const val GALLERY_FAR_SCALE = 0.94f

// 1 列：一排只有一张海报，折叠也没东西可折——海报放大、居中，
// 像一张主打海报/大封面，带一点轻微倾斜（保留 3D 感），标题和集数
// 在下面。宽度收一收（内容宽的一半），别做成满宽大海报，不然一张
// 海报竖向占大半屏、一屏只能看一张。
const val SINGLE_COLUMN_WIDTH_FRACTION = 0.5f
const val SINGLE_COLUMN_TILT_DEG = 14f

// 折叠立体感参数：折角 ±15°（原来 ±28° 歪得太厉害，Mike 说减小，
// 15° 左右歪得轻、折的感觉还在）；透视 2.5×密度（比影廊的 4×
// 更强，补立体感）。
const val FOLD_TILT_DEG = 15f

// 曲面/悬浮立体接线（3.15）：墙面与列表页海报读卡片组的曲面/浮雕——
// 主题设置里调的就是卡片组；总开关关/种类不在范围时 resolveElementEffects
// 回落全局，和首页海报行同一份值。elementId 只用来定种类
// （resolveUserKind 不看 id），墙面行级读数没有单张海报的 id，走这个固定 id。
@Composable
fun wallPosterEffects(): EffectsConfig =
    resolveElementEffects("poster_wall", ControlElementKind.POSTER)

// 墙面折角倍率：曲面开关关 = 1.0（现在的角度原样）；
// 开 = 1 + 0.5 × 曲率 magnitude（滑杆 100 → 1.5 倍，200 → 2 倍）。
// 折角变了缺口算法也跟着变（foldGapAfter 拿 tiltDeg 当参数），缝还是保得住。
@Composable
fun wallTiltScale(): Float =
    1f + 0.5f * wallPosterEffects().curvatureMagnitude

// 对称折角（山脊形：第 col 列的 rotationY；中间朝前、两边向内折，
// 最外侧为 ±tiltDeg）。2.10 起影廊不再用这个（改山谷形 foldStyleAngle，
// 见 wallPoster）——山脊组界是后边+后边，缝天生宽、压不到目标值；
// 函数留着（别处可能引用），不再作为墙面折角。
fun foldAngle(col: Int, columns: Int, tiltDeg: Float): Float {
    if (columns <= 1) return 0f
    return (2 * col - (columns - 1)) * tiltDeg / (columns - 1)
}

// 折叠三折叠的折角（1/2/3/4 列全部统一成同一个格式，
// 就是 Mike 手绘图那个山谷形）：外边朝前、中间在后，
// 像一本打开的书。手绘图是竖着画的、横着看：图里上段 = 左边海报、
// 中段 = 中间海报、下段 = 右边海报；横向三折叠，铰链竖直。
// 3 列是 [外边 +15°，中间 0°，外边 −15°]；单列就是平的（0°）。
// 2 列是 [+15°，−15°]；4 列是 [+15°，+5°，−5°，−15°]。
// rotationY 正 = 右边缘向后、左边缘朝前；负 = 左边缘向后、右边缘朝前。
fun foldStyleAngle(col: Int, columns: Int, tiltDeg: Float): Float {
    if (columns <= 1) return 0f
    return -(2 * col - (columns - 1)) * tiltDeg / (columns - 1)
}

// 折角 θ 的投影收进系数 k：斜着的海报每边投影收进 (C/2)*(1-cosθ) = C*k。
fun foldTiltK(tiltDeg: Float): Float =
    (1f - cos(tiltDeg * PI.toFloat() / 180f)) / 2f

// 第 col 列（共 columns 列）海报的收进系数（折叠样式的折角，
// 见 foldStyleAngle；影廊不用这个）。
fun foldAngleK(col: Int, columns: Int, tiltDeg: Float): Float =
    foldTiltK(foldStyleAngle(col, columns, tiltDeg))

// 折叠双排墙面：一行 n 张、行宽 W、目标缺口 targetGap → (卡片宽, 行间距)。
// 每对相邻海报的投影缺口 = 行间距 + C*(k_i + k_j)，k 各不相同
// （中间的海报斜得少、收进少，缺口容易贴上）；卡片宽按 k 的总和算，
// 行间距按最挤的那对（k 之和最大）算，保证每对的投影缺口都不小于
// targetGap。返回的行间距是“保底”的：最挤的那对正好是 targetGap，
// 其他对的缺口只会比它大一点（不会贴上，也不会差太多）。
// 4 列 15°、10dp、行宽 328dp：卡片 75.29dp、行间距 8.57dp，
// 三对投影缺口 [10.0, 8.86, 10.0]dp；2 列：卡片 161.76dp。
fun foldRowMetrics(rowWidth: Dp, columns: Int, tiltDeg: Float, targetGap: Dp): Pair<Dp, Dp> {
    val n = columns.coerceAtLeast(1)
    // 注意：这里不用 sumOf/maxOfOrNull（lambda 返回 Float 时重载歧义，
    // 编译不过），直接用显式循环累加，类型都写死成 Float。
    var kSum = 0f
    var maxPairK = 0f
    for (i in 0 until n - 1) {
        val pairK = foldAngleK(i, n, tiltDeg) + foldAngleK(i + 1, n, tiltDeg)
        kSum += pairK
        if (pairK > maxPairK) maxPairK = pairK
    }
    // 保缝优先（2026-12-06 崩修）：曲面开大时最挤那对的 k 会涨到让间距算出
    // 负数（3 列 30 度时 wrap 对 k=0.134，10-107*0.134 约 -4.4dp，负 padding
    // 直接崩）。卡片宽取 min(按行宽算的宽度, targetGap/maxPairK)，海报宁可
    // 变窄、缝也不省；再加一道底线：间距下限 0.dp，spacedBy/padding 永不吃负数。
    val rawCardWidth = (rowWidth.value - (n - 1) * targetGap.value) / (n - kSum)
    val cardWidth = if (maxPairK > 0f) minOf(rawCardWidth, targetGap.value / maxPairK) else rawCardWidth
    val spacing = (targetGap.value - maxPairK * cardWidth).coerceAtLeast(0f)
    return Dp(cardWidth) to Dp(spacing)
}

// 透视下斜着海报的边的投影半宽（dp）：rotationY 把海报一边朝观众转过来
// （前边）、另一边转过去（后边）。正交投影（cos 模型）里两边都收进，
// 但真透视下前边会被相机放大、往外扩，后边才收进——旧 cos 模型只算了
// 收进、没算前边外扩，所以组界那对（两边都是前边：上一组末列 −15° 的
// 右边 + 下一组首列 +15° 的左边）缝会被吃掉、直接重叠（2.07 截图：
// 17.3° 时重叠约 7dp，组界那对在真透视下是 −6.9dp 的负缝）。
// 这里按真透视算每条边的投影半宽：
//   前边 = (C/2)·cosθ·d/(d − (C/2)·sinθ)，后边 = (C/2)·cosθ·d/(d + (C/2)·sinθ)。
// 2.10：标称相机距离 d = 160dp。两个独立反推对不上：2.07 截图组界重叠约 7dp
// 对应 d 约 118dp，顶边两端高低差 31px 对应 d 约 220dp，取中间偏小 160dp——
// d 取小一点垫就大一点，最小缝更保险（d 在 150–250dp 摆动时折叠最小缝 8.6dp、
// 影廊最小缝 ~5dp，全部为正；d 取 200 时影廊最小缝只剩 2.4dp，太险）。
// 缝 = 布局垫 + 两边投影半宽 − 卡片宽（投影模型，clip 在里面、
// 海报旋转后不被裁回框，前边外扩是真的）；d 取 80 时组界垫 29dp、
// 组内垫 0.1dp，缝是 29dp 对 5dp 的六倍差（Mike 看到的“缝不一样”），
// 就是 d 取错的后果。d=160 时折叠 3 列在最可能 d=200 处缝是
// [9.5, 9.5, 11.5]dp，影廊 3 列是 [10.2, 10.2, 7.9]dp，基本统一。
private const val FOLD_EFFECTIVE_CAMERA_DP = 160f

// 宽 C、折角 angleDeg 的海报，某一边的投影半宽（dp）：isRightEdge =
// 是不是右边。rotationY 正 = 右边向后（后边）、左边朝前（前边）；
// 负 = 左边向后、右边朝前。平角（0°）两边都是 C/2。
fun foldProjectedHalfWidth(cardWidth: Float, angleDeg: Float, isRightEdge: Boolean): Float {
    val theta = angleDeg * PI.toFloat() / 180f
    val half = cardWidth / 2f
    // 该边朝观众的深度（正 = 朝观众、前边；负 = 远离、后边）。
    val depthTowardViewer = if (isRightEdge) -half * sin(theta) else half * sin(theta)
    val d = FOLD_EFFECTIVE_CAMERA_DP
    return half * cos(theta) * (d / (d - depthTowardViewer))
}

// 2.10 缝的模型（投影半宽模型——clip 在 graphicsLayer 里面，
// 海报先裁圆角、再整体旋转，旋转后不被裁回布局框，前边外扩是真的、
// 上下伸出也是真的，所以缝要按投影半宽算）：
// 视觉缝 = 布局垫 + 卡片宽 − 左边海报右边的投影半宽 − 右边海报左边的投影半宽
// + 远景缩放留出的固定空（影廊奇数位缩 0.94，每对恰好一张缩、一张不缩，
// 每对固定多出 (1−0.94)×C/2，调用方按 scaleGap 传；折叠不缩，0）。
// 垫 = 目标缝 − 远景空 + 两边投影半宽 − 卡片宽（≥0），逐对算；
// 组界那对两边都是前边（投影半宽都大），垫最大；组内那对一边后边、
// 一边平，垫小一点。这样每对视觉缝都接近目标值（折叠 10dp、影廊 6dp），
// 1/2/3/4 列、曲面拉满（折角×2）都算过，全部为正。影廊 2.10 起也是山谷形
// （见 wallPoster），和折叠同一套角度、同一个函数。斜着的海报本身算窄一点
// （调用方卡片宽 × cos(最大折角)，前后都有余量），垫只是补齐投影差，
// 不靠逐对精确透视——角度一变垫跟着投影走，不崩。
// 底线：补齐量永不为负（投影半宽之和小于卡片宽时缝本来就够，补 0 即可），
// 负 padding 会崩；下限 0.dp，缝最多贴到 0，永不崩。
// 第 i 对海报（第 i 张和第 i+1 张之间）的行内补齐量。
// 下一列是 (col+1) % columns：滚动行里一组的最后一张后面是下一组的第一张
// （第 0 列），那对缝也要按第 0 列的折角算。
// 折叠 15°、10dp、卡片 106dp（已按 cos15° 算窄）：组内垫约 5dp、组界垫约 14dp；
// 影廊 20°、6dp、卡片 103dp：组内垫约 0–4dp、组界垫约 11dp，视觉缝 6–10dp。
// （组界垫比组内大是透视的物理结果：前边外扩要靠垫顶住；d 取 160 后
// 组界缝 11.5dp、组内缝 9.5dp，差 2dp，肉眼基本一样，不再是 29dp 对 5dp。）
fun foldGapAfter(col: Int, columns: Int, cardWidth: Dp, tiltDeg: Float, targetGap: Dp, scaleGap: Dp = 0.dp): Dp {
    val n = columns.coerceAtLeast(1)
    val angleHere = foldStyleAngle(col, n, tiltDeg)
    val angleNext = foldStyleAngle((col + 1) % n, n, tiltDeg)
    val halfRight = foldProjectedHalfWidth(cardWidth.value, angleHere, isRightEdge = true)
    val halfLeft = foldProjectedHalfWidth(cardWidth.value, angleNext, isRightEdge = false)
    return (targetGap.value - scaleGap.value + halfRight + halfLeft - cardWidth.value).dp.coerceAtLeast(0.dp)
}

// 双排墙面（轮播顶部）一行 n 张、行宽 W、目标缺口 targetGap → 卡片宽。
// 先按 (W − (n−1)×目标缝)/n 粗算，再用 foldGapAfter 的各对垫反推，
// 让 n×卡片宽 + 各垫之和正好等于 W（一行占满行宽，不留空边）。
// 斜着的海报算窄一点是隐含的：卡片宽本来就按行宽收着（比滚动行的 110dp 窄），
// 垫按投影半宽补，前后都有余量。1 列不走这里（单张大海报，见 PosterWallPage 开头）。
fun wallGridCardWidth(rowWidth: Dp, columns: Int, tiltDeg: Float, targetGap: Dp, scaleGap: Dp = 0.dp): Dp {
    val n = columns.coerceAtLeast(1)
    if (n <= 1) return rowWidth
    val rough = (rowWidth.value - (n - 1) * targetGap.value) / n
    var padSum = 0f
    for (i in 0 until n - 1) {
        padSum += foldGapAfter(i, n, rough.dp, tiltDeg, targetGap, scaleGap).value
    }
    return ((rowWidth.value - padSum) / n).dp.coerceAtLeast(1.dp)
}

// 行宽 W、列数 n、折角 θ、目标缺口 targetGap → (卡片宽, 行间距)。
// 斜着的海报投影每边收进 (C/2)*(1-cosθ)，卡片加宽、间距取负值把它补回，
// 让相邻海报投影之间的缺口正好是 targetGap（0 = 贴紧成一组，不重叠）。
// 2.12：间距下限 0.dp（和 foldRowMetrics 同款底线）。曲面开大时 k 会涨到
// 让间距算出负数（影廊 30°、2 列时 −6.3dp，40° 时 −16dp），负 spacedBy
// 直接把格子拉进横向重叠。卡片宽照原样算，缝不够时间距只压到 0，不吃负数。
fun wallRowMetrics(rowWidth: Dp, columns: Int, tiltDeg: Float, targetGap: Dp): Pair<Dp, Dp> {
    val k = (1f - cos(tiltDeg * PI.toFloat() / 180f)) / 2f
    val n = columns.coerceAtLeast(1)
    val cardWidth = (rowWidth.value - (n - 1) * targetGap.value) / (n - (n - 1) * k)
    val spacing = (targetGap.value - k * cardWidth).coerceAtLeast(0f)
    return cardWidth.dp to spacing.dp
}

// 列表页（PartitionListActivity.VideoGrid）竖向行距。
// 倾斜海报的前边会被透视相机放大、上下伸出布局框——正交投影的 cos 模型
// 只算了左右收进，没算这部分；列表页上下两排都是海报，写死的
// 16dp（折叠）/12dp（影廊）不够，上下两排在前边角上重叠：
// 2 列折叠 −5dp、2 列影廊 −6~−41dp，曲面拉满（折角×2）时
// 3 列影廊要 21dp、2 列折叠要 82dp。
// 伸出量 = (m−1)×海报高（m = d/(d−z)，z = (C/2)·sinθ 是前边的深度）+
// 影廊的交错下沉（奇数位下沉 36px，顶边顶到上一排的底部）；
// 布局里已有的缓冲 = 标题上 6dp + 标题区约 20dp，再留 2dp 余量；
// 低于现值（折叠 16dp / 影廊 12dp）时保持现值，不动。
// 首页分类行不走这里：横向行的上下是标题/边距挡着，纵向缓冲够。
fun foldGridVerticalSpacing(
    cellWidth: Dp,
    tiltDeg: Float,
    isGallery: Boolean,
    sinkDp: Float,
    posterAspectRatio: Float,
): Dp {
    val baseSpacing = if (isGallery) 12f else 16f
    if (tiltDeg <= 0f || cellWidth.value <= 0f) return baseSpacing.dp
    // 影廊相机 4×密度、折叠 2.5×密度，距离比 1.6；按折叠有效距离 160dp 换算。
    val cameraDp = if (isGallery) FOLD_EFFECTIVE_CAMERA_DP * (4f / 2.5f) else FOLD_EFFECTIVE_CAMERA_DP
    val theta = tiltDeg * PI.toFloat() / 180f
    val zFront = cellWidth.value / 2f * sin(theta)
    val m = cameraDp / (cameraDp - zFront)
    val posterH = cellWidth.value * posterAspectRatio
    val needed = (m - 1f) * posterH + (if (isGallery) sinkDp else 0f) - 26f + 2f
    return maxOf(baseSpacing, needed).dp
}

// 滚动行（分类行）的行间距：卡片宽已知，直接按目标缺口算。
fun tiltSpacing(cardWidth: Dp, tiltDeg: Float, targetGap: Dp): Dp {
    val inset = cardWidth.value * (1f - cos(tiltDeg * PI.toFloat() / 180f)) / 2f
    return (targetGap.value - inset).dp
}

// 透视距离：越小透视越强。影廊 4×密度。
// 折叠 12×密度：120× 时透视弱到接近正交投影，rotationY 只剩 cos15°≈3.4% 的变窄，
// 山谷折形肉眼看不出来（Mike 2026-12-06 反馈“折叠不折叠了”），所以拉回 12×。
// 实测 2.5× 时 3 列海报顶边两端高低差约 31px（手机像素），高低差反比于相机距离，
// 12× 时 15° 约 6.5px、曲面拉满 30° 时约 12.5px——顶边是一条平缓的完整斜线，
// 不再断成两截（断线的真因是 clip 在外层把斜顶边裁回方框，见 foldPoster）。
// 折角（rotationY ±15°）不动。
@Composable
fun wallCameraDistance(): Float = 4f * LocalDensity.current.density

@Composable
fun foldCameraDistance(): Float = 2.5f * LocalDensity.current.density

// 影廊单张海报的墙面姿态：山谷折角（col/columns，2.10 起和折叠同一套
// foldStyleAngle，不再用山脊形的 foldAngle——山脊组界是后边+后边，天生宽
// 14–20dp、垫压不到 6dp；山谷组界是前边+前边，垫能管住，全缝 ~6–7dp）+
// 交错下沉（index 奇数位下沉 36px 且缩到 0.94，更远）+ 小圆角
// （8dp，别盖住海报画面）。每张海报处在明显不同的前后深度上，
// 像墙上挂着的一幅幅画、有深有浅。折角 20°（2.10：Mike 说 30° 太大）。
fun Modifier.wallPoster(col: Int, columns: Int, index: Int, cameraDistance: Float, tiltDeg: Float = GALLERY_TILT_DEG, cornerScale: Float = 1f): Modifier {
    val rotationY = foldStyleAngle(col, columns, tiltDeg)
    val far = index % 2 != 0
    val translationY = if (far) GALLERY_SINK_PX else 0f
    val scale = if (far) GALLERY_FAR_SCALE else 1f
    return this
        .graphicsLayer {
            this.rotationY = rotationY
            this.translationY = translationY
            this.scaleX = scale
            this.scaleY = scale
            this.cameraDistance = cameraDistance
        }
        .clip(RoundedCornerShape(8.dp * cornerScale))
}

// 折叠单张海报的墙面姿态（双排墙面用，row = 第几排）：只有横向三折叠
// （各列数的样式见 foldStyleAngle），不做纵向折（上下两排不再往反方向折，
// 看着干净、不乱）；不下沉；没有铰链销（缝里就是一条干净的缝）。
// 注意 clip 在 graphicsLayer 里面（先裁圆角、再整体旋转）：顶边就是海报自己
// 的一条完整斜线，不会断。clip 在外面时旋转后的斜顶边会被裁回方框，顶边断成
// “一段平、一段斜”两条线（Mike 2026-12-06 反馈），不要再把 clip 移回外面。
// 角伸出量：2.5× 相机时横向不伸出框（海报转后比框窄），纵向伸出随透视变大
// 但仍在 12dp/16dp 行距内，不会重叠；缝数学（foldRowMetrics /
// foldGapAfter）已按透视收进算过，缝先保证了，才谈别的。
fun Modifier.foldPoster(col: Int, columns: Int, row: Int, cameraDistance: Float, tiltDeg: Float = FOLD_TILT_DEG, cornerScale: Float = 1f): Modifier {
    val rotationY = foldStyleAngle(col, columns, tiltDeg)
    return this
        .graphicsLayer {
            this.rotationY = rotationY
            this.cameraDistance = cameraDistance
        }
        .clip(RoundedCornerShape(8.dp * cornerScale))
}

// 折叠单张海报的墙面姿态（单排行，分类行用）：只有横向折叠，没有纵向折；不下沉。
// clip 在 graphicsLayer 里面（先裁圆角、再整体旋转），顶边是一条完整斜线、不断（见 foldPoster）。
fun Modifier.foldPosterRow(col: Int, columns: Int, cameraDistance: Float, tiltDeg: Float = FOLD_TILT_DEG, cornerScale: Float = 1f): Modifier {
    val rotationY = foldStyleAngle(col, columns, tiltDeg)
    return this
        .graphicsLayer {
            this.rotationY = rotationY
            this.cameraDistance = cameraDistance
        }
        .clip(RoundedCornerShape(8.dp * cornerScale))
}

// 折叠单张海报的墙面姿态（列表页网格用）：只有横向三折叠，
// 不做纵向折（各行不再交替往反方向折，整页看着干净、不乱）；不下沉。
// clip 在 graphicsLayer 里面（先裁圆角、再整体旋转），顶边是一条完整斜线、不断（见 foldPoster）。
fun Modifier.foldGridPoster(index: Int, columns: Int, cameraDistance: Float, tiltDeg: Float = FOLD_TILT_DEG, cornerScale: Float = 1f): Modifier {
    val col = index % columns
    val rotationY = foldStyleAngle(col, columns, tiltDeg)
    return this
        .graphicsLayer {
            this.rotationY = rotationY
            this.cameraDistance = cameraDistance
        }
        .clip(RoundedCornerShape(8.dp * cornerScale))
}

// 1 列单张海报的姿态：轻微倾斜（保留 3D 感），不下沉、不缩放。
// 影廊和折叠在 1 列时都一样——一张大海报，没东西可折。
fun Modifier.singleColumnPoster(tiltDeg: Float, cameraDistance: Float, cornerScale: Float = 1f): Modifier {
    return this
        .graphicsLayer {
            this.rotationY = tiltDeg
            this.cameraDistance = cameraDistance
        }
        .clip(RoundedCornerShape(8.dp * cornerScale))
}

// 1 列时的倾斜方向：第 position 张左右交替，-14°/+14°。
fun singleColumnTilt(position: Int): Float =
    if (position % 2 == 0) -SINGLE_COLUMN_TILT_DEG else SINGLE_COLUMN_TILT_DEG

/**
 * 轮播顶部的海报墙页：一页 2 排、每排 columns 张，海报下面都带影片信息
 * （VodCard Stacked：海报图 + 右上集数徽章 + 下方标题），与分类行一致。
 * 没有深色底框，直接排在页面底色上；海报之间不重叠。
 * 影廊：缺口 6dp，透视倾斜 + 交错下沉（奇数位下沉 36px、缩 0.94，
 * 更远）。折叠：每对海报之间都有 10dp 缝（逐对补齐，中间那对也不贴），
 * 缝里不放铰链销；横向三折叠（折角 ±15°），立体感比影廊更强；
 * 上下两排之间留 16dp 竖向缝（2.10：透视会让海报上下伸出约 7dp/边，
 * 两排要 14dp 才不顶到，12dp 不够，加到 16dp；影廊 20° 要 18dp，
 * 从 6dp 加到 20dp）。分类行之间有标题隔着，够宽，不用动。
 * 1 列：折叠和影廊一样，一页一张正常宽的海报（平的，不切三条）；
 * 自动翻页靠轮播 4 秒一切（就是翻页），
 * 用户左右滑手动翻页；影廊是一页一张海报（轮播那种 cover-flow：中间一张、两边露出小海报，
 * 轻微倾斜 ±14° 按页交替），左右自动翻（4 秒翻一张），也能手动左右滑着翻，
 * 不要上下两排大海报竖着排；海报不用特意放大，按轮播的尺寸来。
 */
@Composable
fun PosterWallPage(
    videos: List<Movie.Video>,
    onCardClick: (Movie.Video) -> Unit,
    onPosterImage: ((Movie.Video, Image) -> Unit)? = null,
    onCardLongClick: (Movie.Video) -> Unit = {},
    modifier: Modifier = Modifier,
    columns: Int = 3,
    fold: Boolean = false,
    // 影廊 1 列单张海报的倾斜方向按页交替（-14°/+14°）。
    pageIndex: Int = 0,
    // 2.13：顶上轮播的海报要平的（Mike：影廊轮播不要倾斜的，要正常那种，
    // 翻书过渡留着）。flat = true 时不加 singleColumnPoster 的静态倾斜；
    // 翻页动画（CarouselWallHero 自己的 rotationY 翻 180°）不受影响。
    // 分类行、列表页不传这个参数，保持原来的斜。
    flat: Boolean = false,
) {
    val cameraDistance = if (fold) foldCameraDistance() else wallCameraDistance()
    // 曲面接线：折角跟卡片组曲面走（关 = 现在的角度原样）。
    val tiltScale = wallTiltScale()
    val tiltDeg = (if (fold) FOLD_TILT_DEG else GALLERY_TILT_DEG) * tiltScale
    val wallFx = wallPosterEffects()
    val targetGap = if (fold) 10.dp else 6.dp
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cols = columns.coerceIn(1, 4)
        if (cols == 1) {
            if (fold) {
                // 折叠 1 列：一页一张正常宽的海报（平的，统一山谷形，
                // 单列就是平的，不切三条）；自动翻页靠轮播 4 秒一切
                // （就是翻页），用户左右滑手动翻页。海报内容、标题
                // 和集数看得清。
                val video = videos.firstOrNull()
                if (video != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        VodCard(
                            video = video,
                            onClick = { onCardClick(video) },
                            onLongClick = { onCardLongClick(video) },
                            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
                            style = VodCardStyle.Stacked,
                            effects = wallFx,
                            onPosterImage = onPosterImage?.let { handler ->
                                { image: Image -> handler(video, image) }
                            },
                        )
                    }
                }
            } else {
                // 影廊 1 列：一页一张海报，轮播那种 cover-flow——中间一张、
                // 两边露出小海报（ pager 内容边距 72dp + 离中心越远越小越淡，
                // 见 CarouselWallHero）；左右自动翻（4 秒翻一张，轮播的
                // 自动切就是翻页），也能手动左右滑着翻，不要上下两排
                // 大海报竖着排。海报不用特意放大，按轮播的尺寸来；
                // 倾斜方向按页交替（-14°/+14°），保留 3D 感。
                // 2.13：顶上轮播传 flat = true，海报平着（不加静态倾斜），
                // 翻书过渡（CarouselWallHero 的 180° 翻页）原样留着。
                val video = videos.firstOrNull()
                if (video != null) {
                    // 2.64（主人定）：影廊轮播左右再大一点、高度不变——
                    // 边距收窄后海报变宽，宽高比按原高反推，图裁切填充
                    val heroAspect = if (flat) {
                        val posterW = (maxWidth - 32.dp).value
                        val origW = (maxWidth - 96.dp).value.coerceAtLeast(1f)
                        com.github.tvbox.osc.ui.theme.EffectsState.config.posterAspectRatio * posterW / origW
                    } else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        VodCard(
                            video = video,
                            onClick = { onCardClick(video) },
                            onLongClick = { onCardLongClick(video) },
                            posterAspectOverride = null, // 2.74 横屏宽高比反推把海报压扁，去掉
                            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()
                                .let {
                                    if (flat) it
                                    else it.singleColumnPoster(singleColumnTilt(pageIndex) * tiltScale, cameraDistance, wallFx.cornerScale)
                                },
                            style = VodCardStyle.Stacked,
                            effects = wallFx,
                            onPosterImage = onPosterImage?.let { handler ->
                                { image: Image -> handler(video, image) }
                            },
                        )
                    }
                }
            }
            return@BoxWithConstraints
        }
        // 2.10：卡片宽按新模型算（wallGridCardWidth：先粗算、再用各对的垫反推，
        // 让一行正好占满行宽）；行间距不用统一的 spacedBy，每对的缝各垫各的
        // （foldGapAfter，投影半宽模型），折叠和影廊都一样（影廊也是山谷形）。
        // 影廊奇数位缩 0.94，每对恰好一张缩、一张不缩，缝里固定多出
        // (1−0.94)×卡片宽/2，垫里扣掉（scaleGap）。
        val roughCard = (maxWidth - 32.dp - targetGap * (cols - 1)) / cols
        val scaleGap = if (fold) 0.dp else ((1f - GALLERY_FAR_SCALE) * roughCard.value / 2f).dp
        val cardWidth = wallGridCardWidth(maxWidth - 32.dp, cols, tiltDeg, targetGap, scaleGap).let { if (maxWidth > 600.dp) it.coerceAtMost(((maxWidth - 32.dp) / 4)) else it.coerceAtMost(90.dp) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            WallRow(
                videos = videos.take(cols),
                startIndex = 0,
                row = 0,
                columns = cols,
                cardWidth = cardWidth,
                scaleGap = scaleGap,
                cameraDistance = cameraDistance,
                onCardClick = onCardClick,
                onCardLongClick = onCardLongClick,
                onPosterImage = onPosterImage,
                fold = fold,
                tiltDeg = tiltDeg,
                effects = wallFx,
            )
            if (videos.size > cols) {
                WallRow(
                    videos = videos.drop(cols).take(cols),
                    startIndex = cols,
                    row = 1,
                    columns = cols,
                    cardWidth = cardWidth,
                    scaleGap = scaleGap,
                    cameraDistance = cameraDistance,
                    onCardClick = onCardClick,
                    onCardLongClick = onCardLongClick,
                    onPosterImage = onPosterImage,
                    modifier = Modifier.padding(top = if (fold) 16.dp else 20.dp),
                    fold = fold,
                    tiltDeg = tiltDeg,
                    effects = wallFx,
                )
            }
        }
    }
}

@Composable
private fun WallRow(
    videos: List<Movie.Video>,
    startIndex: Int,
    row: Int,
    columns: Int,
    cardWidth: Dp,
    scaleGap: Dp = 0.dp,
    cameraDistance: Float,
    onCardClick: (Movie.Video) -> Unit,
    onCardLongClick: (Movie.Video) -> Unit,
    onPosterImage: ((Movie.Video, Image) -> Unit)?,
    modifier: Modifier = Modifier,
    fold: Boolean = false,
    tiltDeg: Float = FOLD_TILT_DEG,
    effects: EffectsConfig? = null,
) {
    // 2.10：不用统一的 spacedBy——每对海报的缝各垫各的（foldGapAfter，
    // 投影半宽模型），折叠和影廊都一样（影廊也是山谷形）；Row 的间距设成 0，
    // 缝全靠每张海报后面的垫。目标缝：折叠 10dp、影廊 6dp。
    val targetGap = if (fold) 10.dp else 6.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        videos.forEachIndexed { i, video ->
            val index = startIndex + i
            // 2.11：垫不能吃海报的宽（和 HomePage 分类行同一个毛病）——
            // 垫跟在 width 后面会落在宽度里面，内容宽 = cardWidth − 垫。
            // 宽度先加回垫再垫，内容宽 = cardWidth 不变，每张一样大；
            // wallGridCardWidth 本来就是按 n×卡片宽 + 各垫 = 行宽算的，
            // 垫在外面才正好占满行宽、不留空边。
            val pairPad = if (i < videos.size - 1) foldGapAfter(i, columns, cardWidth, tiltDeg, targetGap, scaleGap) else 0.dp
            VodCard(
                video = video,
                onClick = { onCardClick(video) },
                onLongClick = { onCardLongClick(video) },
                modifier = Modifier
                    .width(cardWidth + pairPad)
                    .let {
                        if (fold) it.foldPoster(i, columns, row, cameraDistance, tiltDeg, (effects?.cornerScale ?: 1f))
                        else it.wallPoster(i, columns, index, cameraDistance, tiltDeg, (effects?.cornerScale ?: 1f))
                    }
                    // 垫在宽度外面：内容宽保持 cardWidth，垫只是后面留出来的空缝。
                    .let {
                        if (pairPad > 0.dp) it.padding(end = pairPad) else it
                    },
                style = VodCardStyle.Stacked,
                effects = effects,
                onPosterImage = onPosterImage?.let { handler ->
                    { image: Image -> handler(video, image) }
                },
            )
        }
    }
}
