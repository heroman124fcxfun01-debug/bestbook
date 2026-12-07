package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.HorizontalPageEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Khung lật trang sách tách biệt giữa "Chế độ đọc" và "Chế độ nghe":
 * - Chế độ đọc ([enableTapToTurn] = true, [enableHorizontalSwipe] = true):
 *   Cho phép cả chạm 2 bên mép (trái 30% lùi | giữa 40% menu | phải 30% tiếp) lẫn vuốt ngang mượt mà.
 * - Chế độ nghe ([enableTapToTurn] = false, [enableHorizontalSwipe] = true):
 *   Khóa hoàn toàn chạm lật trang (chạm vào chữ chỉ nhảy giọng đọc, không lật trang nhầm),
 *   vẫn giữ vuốt ngang mượt mà nếu người dùng muốn chủ động xem trang khác.
 *
 * Hỗ trợ đủ 6 hiệu ứng lật trang với tốc độ tùy chỉnh:
 * 1. [HorizontalPageEffect.PAGE_CURL] — Lật trang giấy 3D
 * 2. [HorizontalPageEffect.SLIDE]     — Đẩy ngang
 * 3. [HorizontalPageEffect.COVER]     — Chồng trang
 * 4. [HorizontalPageEffect.FLIP_3D]   — Gập trang 3D
 * 5. [HorizontalPageEffect.FADE]      — Mờ dần
 * 6. [HorizontalPageEffect.NONE]      — Không hiệu ứng
 */
@Composable
fun <T> TapPageTurnContainer(
    pageKey: Any,
    pageData: T,
    pageOrdinal: Int,
    effect: HorizontalPageEffect,
    pageTurnSpeed: Float,
    onTapPrevious: () -> Unit,
    onTapNext: () -> Unit,
    onTapCenter: () -> Unit,
    enableTapToTurn: Boolean = true,
    enableHorizontalSwipe: Boolean = true,
    modifier: Modifier = Modifier,
    pageContent: @Composable (T) -> Unit
) {
    val speedClamped = pageTurnSpeed.coerceIn(0.4f, 2.0f)
    val durationMs = remember(speedClamped) {
        (420f / speedClamped).roundToInt().coerceIn(160, 1050)
    }

    var settledKey by remember { mutableStateOf(pageKey) }
    var settledData by remember { mutableStateOf(pageData) }
    var settledOrdinal by remember { mutableIntStateOf(pageOrdinal) }

    var fromData by remember { mutableStateOf<T?>(null) }
    var toData by remember { mutableStateOf(pageData) }
    // +1 = forward (next page), -1 = backward (previous page)
    var direction by remember { mutableIntStateOf(1) }
    var isAnimating by remember { mutableStateOf(false) }

    val progress = remember { Animatable(1f) }

    // Synchronously keep current page data up-to-date when only formatting/data changes on same page
    if (pageKey == settledKey && !isAnimating) {
        settledData = pageData
        toData = pageData
        settledOrdinal = pageOrdinal
    }

    LaunchedEffect(pageKey) {
        if (pageKey == settledKey) {
            settledData = pageData
            toData = pageData
            settledOrdinal = pageOrdinal
            return@LaunchedEffect
        }

        val dir = if (pageOrdinal >= settledOrdinal) 1 else -1
        if (effect == HorizontalPageEffect.NONE) {
            settledKey = pageKey
            settledData = pageData
            settledOrdinal = pageOrdinal
            fromData = null
            toData = pageData
            isAnimating = false
            progress.snapTo(1f)
            return@LaunchedEffect
        }

        fromData = if (isAnimating) toData else settledData
        toData = pageData
        direction = dir
        isAnimating = true
        progress.snapTo(0f)

        val easing = when (effect) {
            HorizontalPageEffect.PAGE_CURL -> CubicBezierEasing(0.22f, 0.85f, 0.30f, 1.0f)
            HorizontalPageEffect.FLIP_3D -> CubicBezierEasing(0.32f, 0.0f, 0.24f, 1.0f)
            else -> FastOutSlowInEasing
        }

        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMs, easing = easing)
        )

        settledKey = pageKey
        settledData = pageData
        settledOrdinal = pageOrdinal
        fromData = null
        isAnimating = false
    }

    val latestOnTapPrevious by rememberUpdatedState(onTapPrevious)
    val latestOnTapNext by rememberUpdatedState(onTapNext)
    val latestOnTapCenter by rememberUpdatedState(onTapCenter)
    val latestEnableTapToTurn by rememberUpdatedState(enableTapToTurn)
    val latestEnableHorizontalSwipe by rememberUpdatedState(enableHorizontalSwipe)
    val swipeThresholdPx = with(LocalDensity.current) { 46.dp.toPx() }

    val p = progress.value.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(swipeThresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Final
                    )
                    val startPos = down.position
                    var triggered = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!triggered && latestEnableHorizontalSwipe) {
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.25f) {
                                triggered = true
                                if (dx < 0f) {
                                    latestOnTapNext()
                                } else {
                                    latestOnTapPrevious()
                                }
                            }
                        }
                        if (!change.pressed) break
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        if (!latestEnableTapToTurn) {
                            // Chế độ nghe: khóa hoàn toàn chạm mép lật trang (chỉ bật/tắt thanh công cụ khi chạm vùng trống)
                            latestOnTapCenter()
                            return@detectTapGestures
                        }
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val fraction = offset.x / width
                        when {
                            fraction < 0.30f -> latestOnTapPrevious()
                            fraction > 0.70f -> latestOnTapNext()
                            else -> latestOnTapCenter()
                        }
                    }
                )
            }
    ) {
        val prev = fromData
        if (!isAnimating || prev == null || effect == HorizontalPageEffect.NONE) {
            Box(modifier = Modifier.fillMaxSize()) {
                pageContent(toData)
            }
        } else {
            when (effect) {
                HorizontalPageEffect.SLIDE -> {
                    SlidePageTransition(
                        fromData = prev,
                        toData = toData,
                        direction = direction,
                        progress = p,
                        pageContent = pageContent
                    )
                }
                HorizontalPageEffect.COVER -> {
                    CoverPageTransition(
                        fromData = prev,
                        toData = toData,
                        direction = direction,
                        progress = p,
                        pageContent = pageContent
                    )
                }
                HorizontalPageEffect.PAGE_CURL -> {
                    PageCurlTransition(
                        fromData = prev,
                        toData = toData,
                        direction = direction,
                        progress = p,
                        pageContent = pageContent
                    )
                }
                HorizontalPageEffect.FLIP_3D -> {
                    Flip3DPageTransition(
                        fromData = prev,
                        toData = toData,
                        direction = direction,
                        progress = p,
                        pageContent = pageContent
                    )
                }
                HorizontalPageEffect.FADE -> {
                    FadePageTransition(
                        fromData = prev,
                        toData = toData,
                        progress = p,
                        pageContent = pageContent
                    )
                }
                HorizontalPageEffect.NONE -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        pageContent(toData)
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> SlidePageTransition(
    fromData: T,
    toData: T,
    direction: Int,
    progress: Float,
    pageContent: @Composable (T) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Outgoing page pushed off-screen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -direction * size.width * progress
                }
        ) {
            pageContent(fromData)
        }
        // Incoming page pushing in
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = direction * size.width * (1f - progress)
                }
        ) {
            pageContent(toData)
        }
    }
}

@Composable
private fun <T> CoverPageTransition(
    fromData: T,
    toData: T,
    direction: Int,
    progress: Float,
    pageContent: @Composable (T) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (direction >= 0) {
            // Forward: new page slides in OVER static old page
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black.copy(alpha = 0.22f * progress))
                    }
            ) {
                pageContent(fromData)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * (1f - progress)
                    }
            ) {
                pageContent(toData)
            }
            // Feathered drop shadow cast by incoming page's left edge
            Canvas(modifier = Modifier.fillMaxSize()) {
                val edgeX = size.width * (1f - progress)
                val shadowW = 36f.coerceAtMost(size.width * 0.14f)
                if (edgeX > 0f && edgeX < size.width) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.28f * (1f - progress * 0.35f)),
                            startX = (edgeX - shadowW).coerceAtLeast(0f),
                            endX = edgeX
                        ),
                        topLeft = Offset((edgeX - shadowW).coerceAtLeast(0f), 0f),
                        size = Size(shadowW.coerceAtMost(edgeX), size.height)
                    )
                }
            }
        } else {
            // Backward: old page slides off to the right revealing new page beneath
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black.copy(alpha = 0.22f * (1f - progress)))
                    }
            ) {
                pageContent(toData)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * progress
                    }
            ) {
                pageContent(fromData)
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val edgeX = size.width * progress
                val shadowW = 36f.coerceAtMost(size.width * 0.14f)
                if (edgeX > 0f && edgeX < size.width) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.28f * (1f - progress * 0.35f)),
                            startX = (edgeX - shadowW).coerceAtLeast(0f),
                            endX = edgeX
                        ),
                        topLeft = Offset((edgeX - shadowW).coerceAtLeast(0f), 0f),
                        size = Size(shadowW.coerceAtMost(edgeX), size.height)
                    )
                }
            }
        }
    }
}

/**
 * Realistic 3D Page Curl:
 * - Underneath page sits steadily while receiving a moving spine shadow.
 * - Top page peels smoothly across with a curved back-of-paper roll cylinder, specular highlight,
 *   and soft drop shadow on the exposed lower page.
 */
@Composable
private fun <T> PageCurlTransition(
    fromData: T,
    toData: T,
    direction: Int,
    progress: Float,
    pageContent: @Composable (T) -> Unit
) {
    val isForward = direction >= 0
    val underData = if (isForward) toData else fromData
    val peelingData = if (isForward) fromData else toData
    // Fold position X as fraction of width:
    // Forward: moves from 1.0 (right edge) -> 0.0 (left spine)
    // Backward: moves from 0.0 (left spine) -> 1.0 (right edge)
    val foldFraction = if (isForward) 1f - progress else progress
    val curlIntensity = kotlin.math.sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Underneath page
        Box(modifier = Modifier.fillMaxSize()) {
            pageContent(underData)
        }

        // 2. Top peeling page clipped cleanly at the moving curl fold
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val foldX = size.width * foldFraction
                    clipRect(left = 0f, top = 0f, right = foldX, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            pageContent(peelingData)
        }

        // 3. 3D Paper Curl cylinder highlight, rolled paper back-strip & spine cast shadow
        Canvas(modifier = Modifier.fillMaxSize()) {
            val foldX = size.width * foldFraction
            val w = size.width
            val h = size.height
            val rollWidth = (w * 0.13f * (0.35f + 0.65f * curlIntensity)).coerceIn(16f, 110f)
            val castShadowW = (w * 0.18f * (0.4f + 0.6f * curlIntensity)).coerceIn(22f, 140f)

            // Spine shadow near left edge simulating open book gutter
            val spineW = (w * 0.045f).coerceIn(12f, 32f)
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.14f * curlIntensity),
                    1f to Color.Transparent,
                    startX = 0f,
                    endX = spineW
                ),
                topLeft = Offset.Zero,
                size = Size(spineW, h)
            )

            // Cast shadow falling onto the revealed page to the right of the curl
            val shadowRight = (foldX + castShadowW).coerceAtMost(w)
            if (shadowRight > foldX) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.34f * (0.3f + 0.7f * curlIntensity)),
                        0.38f to Color.Black.copy(alpha = 0.14f * curlIntensity),
                        1f to Color.Transparent,
                        startX = foldX,
                        endX = shadowRight
                    ),
                    topLeft = Offset(foldX, 0f),
                    size = Size(shadowRight - foldX, h)
                )
            }

            // Curved rolled paper back-strip on the left side of the fold edge
            val rollLeft = (foldX - rollWidth).coerceAtLeast(0f)
            val actualRollW = (foldX - rollLeft).coerceAtLeast(0f)
            if (actualRollW > 2f) {
                // Slight organic curved paper edge along the peel seam
                val bow = (rollWidth * 0.18f * curlIntensity)
                val curlPath = Path().apply {
                    moveTo(rollLeft, 0f)
                    lineTo(foldX, 0f)
                    quadraticBezierTo(foldX + bow, h * 0.5f, foldX, h)
                    lineTo(rollLeft, h)
                    quadraticBezierTo(rollLeft + bow * 0.4f, h * 0.5f, rollLeft, 0f)
                    close()
                }
                drawPath(
                    path = curlPath,
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.05f),
                        0.28f to Color.Black.copy(alpha = 0.16f * curlIntensity),
                        0.58f to Color(0xFFF6EFE0).copy(alpha = 0.78f * (0.4f + 0.6f * curlIntensity)),
                        0.82f to Color(0xFFD9CDB8).copy(alpha = 0.88f * (0.4f + 0.6f * curlIntensity)),
                        1.0f to Color.Black.copy(alpha = 0.24f),
                        startX = rollLeft,
                        endX = (foldX + bow).coerceAtLeast(rollLeft + 1f)
                    )
                )
            }
        }
    }
}

/**
 * Authentic Center-Spine 3D Fold ("Gập trang 3D"):
 * Splits the page vertically along the center book spine.
 * - First half (`0.0..0.5`): outgoing half folds upward/across `0° -> ±90°` around the center spine.
 * - Second half (`0.5..1.0`): incoming half unfolds from `∓90° -> 0°` onto the opposite side.
 */
@Composable
private fun <T> Flip3DPageTransition(
    fromData: T,
    toData: T,
    direction: Int,
    progress: Float,
    pageContent: @Composable (T) -> Unit
) {
    val isForward = direction >= 0
    val firstHalf = progress < 0.5f

    Box(modifier = Modifier.fillMaxSize()) {
        // Static left half
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(left = 0f, top = 0f, right = size.width / 2f, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            pageContent(if (isForward) fromData else toData)
        }

        // Static right half
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(left = size.width / 2f, top = 0f, right = size.width, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            pageContent(if (isForward) toData else fromData)
        }

        // Moving 3D folding page leaf hinged at the vertical center spine
        val leafAngle = if (isForward) {
            if (firstHalf) -180f * progress else 180f * (1f - progress)
        } else {
            if (firstHalf) 180f * progress else -180f * (1f - progress)
        }
        val showRightHalfOfLeaf = (isForward && firstHalf) || (!isForward && !firstHalf)
        val leafData = if (firstHalf) fromData else toData
        val shadeAlpha = (abs(leafAngle) / 90f).coerceIn(0f, 1f) * 0.34f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    rotationY = leafAngle
                    cameraDistance = 26f * density
                }
                .drawWithContent {
                    val left = if (showRightHalfOfLeaf) size.width / 2f else 0f
                    val right = if (showRightHalfOfLeaf) size.width else size.width / 2f
                    clipRect(left = left, top = 0f, right = right, bottom = size.height) {
                        this@drawWithContent.drawContent()
                        drawRect(
                            color = Color.Black.copy(alpha = shadeAlpha),
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height)
                        )
                    }
                }
        ) {
            pageContent(leafData)
        }

        // Subtle center book spine shadow during fold
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val spineHalf = 18f
            val intensity = kotlin.math.sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.Black.copy(alpha = 0.24f * intensity),
                    1f to Color.Transparent,
                    startX = cx - spineHalf,
                    endX = cx + spineHalf
                ),
                topLeft = Offset(cx - spineHalf, 0f),
                size = Size(spineHalf * 2f, size.height)
            )
        }
    }
}

@Composable
private fun <T> FadePageTransition(
    fromData: T,
    toData: T,
    progress: Float,
    pageContent: @Composable (T) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - progress).coerceIn(0f, 1f) }
        ) {
            pageContent(fromData)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
        ) {
            pageContent(toData)
        }
    }
}

/**
 * Bộ điều khiển lật trang 3D chân thực cho phép kích hoạt lật trang từ thao tác chạm cạnh
 * hoặc tự động lật trang khi nghe sách (TTS) đồng bộ hoàn hảo với cử chỉ vuốt kéo tay thời gian thực.
 */
@Stable
class RealBook3DPageTurnController {
    internal var onTriggerNext: (() -> Unit)? = null
    internal var onTriggerPrev: (() -> Unit)? = null

    fun turnNext() {
        onTriggerNext?.invoke()
    }

    fun turnPrev() {
        onTriggerPrev?.invoke()
    }
}

/**
 * Khung lật trang sách 3D vật lý mềm mại như giở trang sách giấy thật:
 * - Kéo thả thời gian thực (drag-tracking): kéo từ phải sang trái để lật trang sau,
 *   kéo từ trái sang phải để kéo trang trước trở lại. Vuốt quá 35% chiều rộng màn hình
 *   (hoặc vuốt nhanh) sẽ tự động hoàn tất lật trang; chưa tới 35% sẽ đàn hồi nhẹ về vị trí cũ.
 * - Điểm neo xoay `TransformOrigin(0f, 0.5f)` tại gáy sách mép trái màn hình với `cameraDistance`
 *   lớn (28f * density) để tạo góc nhìn 3D tự nhiên không bị méo gắt.
 * - Đường cong chuyển động `spring(DampingRatioNoBouncy, StiffnessLow)` cho cảm giác giấy nhẹ, lướt êm.
 * - Khi trang lật vượt quá 90 độ (`rotationY < -90°`): hiển thị mặt sau của tờ giấy với nội dung
 *   mặt trước xuyên mờ tinh tế qua lớp giấy.
 * - Đổ bóng mềm dọc nếp gấp khi trang đang uốn cong + lớp phủ tối tối đa 25% alpha trên trang dưới
 *   mờ dần về 0 khi trang trên lật mở hoàn toàn.
 * - Chỉ render tối đa 3 trang (trước, hiện tại, sau) bằng `graphicsLayer` giữ vững 60fps.
 * - Hỗ trợ chuyển chương liền mạch ngay khi chạm/vuốt qua trang cuối hoặc trang đầu của chương.
 */
@Composable
fun RealBook3DPageTurnContainer(
    pageCount: Int,
    currentPageIndex: Int,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    pageTurnSpeed: Float,
    paperBackColor: Color,
    isDarkPaper: Boolean,
    enableTapToTurn: Boolean,
    controller: RealBook3DPageTurnController,
    onPageCommitted: (Int) -> Unit,
    onCrossToPrevChapter: () -> Unit,
    onCrossToNextChapter: () -> Unit,
    onTapCenter: () -> Unit,
    modifier: Modifier = Modifier,
    chapterBoundaryPlaceholder: @Composable (isNextChapter: Boolean) -> Unit,
    pageContent: @Composable (pageIndex: Int) -> Unit
) {
    val safePageCount = pageCount.coerceAtLeast(1)
    val safeCurrent = currentPageIndex.coerceIn(0, safePageCount - 1)
    val speedClamped = pageTurnSpeed.coerceIn(0.4f, 2.0f)
    val coroutineScope: CoroutineScope = rememberCoroutineScope()

    // +1: lật trang hiện tại sang trái (0f -> 1f); -1: kéo trang trước từ trái về phải (1f -> 0f); 0: nghỉ
    var activeTurnMode by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var containerWidthPx by remember { mutableIntStateOf(1) }

    // 0f = trang lật nằm phẳng hoàn toàn bên phải (0°), 1f = trang lật mở hoàn toàn sang trái (-180°)
    val foldProgress = remember { Animatable(0f) }
    var activeAnimJob by remember { mutableStateOf<Job?>(null) }

    // Đặt lại trạng thái nghỉ khi chương đổi hoặc pageCount thay đổi mạnh
    LaunchedEffect(safePageCount, safeCurrent) {
        if (!isDragging && activeTurnMode == 0 && foldProgress.value != 0f) {
            foldProgress.snapTo(0f)
        }
    }

    val latestCurrent by rememberUpdatedState(safeCurrent)
    val latestCount by rememberUpdatedState(safePageCount)
    val latestHasPrevChapter by rememberUpdatedState(hasPrevChapter)
    val latestHasNextChapter by rememberUpdatedState(hasNextChapter)
    val latestSpeed by rememberUpdatedState(speedClamped)
    val latestEnableTap by rememberUpdatedState(enableTapToTurn)
    val latestOnPageCommitted by rememberUpdatedState(onPageCommitted)
    val latestOnPrevChapter by rememberUpdatedState(onCrossToPrevChapter)
    val latestOnNextChapter by rememberUpdatedState(onCrossToNextChapter)
    val latestOnTapCenter by rememberUpdatedState(onTapCenter)

    fun paperSpringSpec() = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = (Spring.StiffnessLow * latestSpeed).coerceIn(115f, 480f)
    )

    fun paperTweenSpec() = tween<Float>(
        durationMillis = (440f / latestSpeed).roundToInt().coerceIn(200, 820),
        easing = FastOutSlowInEasing
    )

    fun animateForwardTurn(fromDrag: Boolean = false) {
        val cur = latestCurrent
        val canGoNextPage = cur + 1 < latestCount
        val canGoNextChap = !canGoNextPage && latestHasNextChapter
        if (!canGoNextPage && !canGoNextChap) return

        activeAnimJob?.cancel()
        activeAnimJob = coroutineScope.launch {
            if (!fromDrag) {
                activeTurnMode = +1
                foldProgress.snapTo(0f)
            }
            foldProgress.animateTo(
                targetValue = 1f,
                animationSpec = if (fromDrag) paperSpringSpec() else paperTweenSpec()
            )
            if (canGoNextPage) {
                latestOnPageCommitted(cur + 1)
            } else {
                latestOnNextChapter()
            }
            activeTurnMode = 0
            foldProgress.snapTo(0f)
        }
    }

    fun animateBackwardTurn(fromDrag: Boolean = false) {
        val cur = latestCurrent
        val canGoPrevPage = cur > 0
        val canGoPrevChap = !canGoPrevPage && latestHasPrevChapter
        if (!canGoPrevPage && !canGoPrevChap) return

        activeAnimJob?.cancel()
        activeAnimJob = coroutineScope.launch {
            if (!fromDrag) {
                activeTurnMode = -1
                foldProgress.snapTo(1f)
            }
            foldProgress.animateTo(
                targetValue = 0f,
                animationSpec = if (fromDrag) paperSpringSpec() else paperTweenSpec()
            )
            if (canGoPrevPage) {
                latestOnPageCommitted(cur - 1)
            } else {
                latestOnPrevChapter()
            }
            activeTurnMode = 0
            foldProgress.snapTo(0f)
        }
    }

    fun cancelTurnSmoothly(mode: Int) {
        activeAnimJob?.cancel()
        activeAnimJob = coroutineScope.launch {
            val restValue = if (mode > 0) 0f else 1f
            foldProgress.animateTo(
                targetValue = restValue,
                animationSpec = paperSpringSpec()
            )
            activeTurnMode = 0
            foldProgress.snapTo(0f)
        }
    }

    controller.onTriggerNext = {
        if (!isDragging) {
            animateForwardTurn(fromDrag = false)
        }
    }
    controller.onTriggerPrev = {
        if (!isDragging) {
            animateBackwardTurn(fromDrag = false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        if (!latestEnableTap) {
                            latestOnTapCenter()
                            return@detectTapGestures
                        }
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val fraction = (offset.x / width).coerceIn(0f, 1f)
                        when {
                            fraction < 0.35f -> animateBackwardTurn(fromDrag = false)
                            fraction > 0.65f -> animateForwardTurn(fromDrag = false)
                            else -> latestOnTapCenter()
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                var dragMode = 0
                var dragAccumX = 0f
                val velocityTracker = VelocityTracker()

                detectHorizontalDragGestures(
                    onDragStart = {
                        activeAnimJob?.cancel()
                        isDragging = true
                        dragMode = 0
                        dragAccumX = 0f
                        velocityTracker.resetTracking()
                    },
                    onDragEnd = {
                        isDragging = false
                        val mode = dragMode
                        val vx = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                        if (mode > 0) {
                            // Kéo từ phải sang trái: vượt quá 35% chiều rộng màn hình hoặc vuốt nhanh thì hoàn tất lật
                            val passedThreshold = foldProgress.value >= 0.35f || vx < -520f
                            if (passedThreshold) {
                                animateForwardTurn(fromDrag = true)
                            } else {
                                cancelTurnSmoothly(+1)
                            }
                        } else if (mode < 0) {
                            // Kéo từ trái sang phải: phần kéo mở = (1f - foldProgress.value) >= 35% hoặc vuốt nhanh
                            val pulledOpen = 1f - foldProgress.value
                            val passedThreshold = pulledOpen >= 0.35f || vx > 520f
                            if (passedThreshold) {
                                animateBackwardTurn(fromDrag = true)
                            } else {
                                cancelTurnSmoothly(-1)
                            }
                        } else {
                            activeTurnMode = 0
                            coroutineScope.launch { foldProgress.snapTo(0f) }
                        }
                        dragMode = 0
                    },
                    onDragCancel = {
                        isDragging = false
                        val mode = dragMode
                        if (mode != 0) {
                            cancelTurnSmoothly(mode)
                        } else {
                            activeTurnMode = 0
                        }
                        dragMode = 0
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        dragAccumX += dragAmount
                        val width = containerWidthPx.coerceAtLeast(1).toFloat()

                        if (dragMode == 0 && abs(dragAccumX) > 4f) {
                            if (dragAccumX < 0f) {
                                val canFwd = (latestCurrent + 1 < latestCount) || latestHasNextChapter
                                if (canFwd) {
                                    dragMode = +1
                                    activeTurnMode = +1
                                }
                            } else {
                                val canBwd = (latestCurrent > 0) || latestHasPrevChapter
                                if (canBwd) {
                                    dragMode = -1
                                    activeTurnMode = -1
                                }
                            }
                        }

                        if (dragMode > 0) {
                            val nextProgress = (-dragAccumX / width).coerceIn(0f, 1f)
                            coroutineScope.launch { foldProgress.snapTo(nextProgress) }
                        } else if (dragMode < 0) {
                            val nextProgress = (1f - (dragAccumX / width)).coerceIn(0f, 1f)
                            coroutineScope.launch { foldProgress.snapTo(nextProgress) }
                        }
                    }
                )
            }
    ) {
        val prevIdx = (safeCurrent - 1).takeIf { it >= 0 }
        val nextIdx = (safeCurrent + 1).takeIf { it < safePageCount }

        // =========================================================================
        // TỐI ƯU HIỆU NĂNG 60FPS: CHỈ RENDER TỐI ĐA 3 TRANG (TRƯỚC - HIỆN TẠI - SAU)
        // Dùng graphicsLayer cho toàn bộ phép xoay 3D & chiếu sáng ở pha draw/layer
        // =========================================================================

        // 1. LỚP TRANG SAU (chỉ hiện bên dưới khi đang lật tiến +1)
        if (activeTurnMode > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .drawWithContent {
                        drawContent()
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        // Lớp phủ tối tối đa 25% alpha trên trang bên dưới và mờ dần khi trang trên lật mở hoàn toàn
                        val underDimAlpha = (0.25f * (1f - p)).coerceIn(0f, 0.25f)
                        if (underDimAlpha > 0.002f) {
                            drawRect(Color.Black.copy(alpha = underDimAlpha))
                        }
                        // Dải bóng đổ mềm dọc theo nếp gấp đổ xuống trang dưới
                        val curlPeak = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (p < 0.52f && curlPeak > 0.01f) {
                            val projectedEdgeX = (size.width * cos(p * PI).toFloat()).coerceIn(0f, size.width)
                            val shadowW = (size.width * 0.24f * (0.35f + 0.65f * curlPeak)).coerceIn(20f, 180f)
                            val shadowEnd = (projectedEdgeX + shadowW).coerceAtMost(size.width)
                            if (shadowEnd > projectedEdgeX) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.0f to Color.Black.copy(alpha = 0.28f * curlPeak),
                                        0.45f to Color.Black.copy(alpha = 0.12f * curlPeak),
                                        1.0f to Color.Transparent,
                                        startX = projectedEdgeX,
                                        endX = shadowEnd
                                    ),
                                    topLeft = Offset(projectedEdgeX, 0f),
                                    size = Size(shadowEnd - projectedEdgeX, size.height)
                                )
                            }
                        }
                        // Bóng gáy sách mảnh ở mép trái khi trang đang cong lên
                        val spineW = (size.width * 0.07f).coerceIn(14f, 44f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.16f * curlPeak),
                                1f to Color.Transparent,
                                startX = 0f,
                                endX = spineW
                            ),
                            topLeft = Offset.Zero,
                            size = Size(spineW, size.height)
                        )
                    }
            ) {
                if (nextIdx != null) {
                    pageContent(nextIdx)
                } else {
                    chapterBoundaryPlaceholder(true)
                }
            }
        }

        // 2. LỚP TRANG HIỆN TẠI
        // - Khi đứng yên (activeTurnMode == 0): hiển thị phẳng sắc nét không xoay.
        // - Khi lật tiến (+1): nằm trên cùng (zIndex 2f) và xoay 3D quanh gáy trái (0f, 0.5f) từ 0° -> -180°.
        // - Khi lùi trang (-1): nằm bên dưới (zIndex 1f) nhận bóng đổ tối đa 25% khi trang trước gập trở lại.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (activeTurnMode < 0) 1f else 2f)
                .graphicsLayer {
                    if (activeTurnMode > 0) {
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -180f * p
                        cameraDistance = 28f * density
                    } else {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = 0f
                    }
                }
                .drawWithContent {
                    if (activeTurnMode > 0) {
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        val curlPeak = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (p <= 0.5f) {
                            // Mặt trước của trang giấy (0° -> -90°)
                            drawContent()
                            // Dải ánh sáng & bóng nếp gấp mềm dọc thân trang đang uốn cong
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.18f * curlPeak),
                                    0.18f to Color.Transparent,
                                    0.72f to Color.White.copy(alpha = (if (isDarkPaper) 0.06f else 0.14f) * curlPeak),
                                    1.0f to Color.Black.copy(alpha = 0.22f * curlPeak)
                                )
                            )
                        } else {
                            // Mặt sau của trang giấy (> 90°): giữ nội dung mặt trước mờ nhẹ xuyên qua lớp giấy chân thực
                            drawContent()
                            drawRect(color = paperBackColor.copy(alpha = if (isDarkPaper) 0.88f else 0.84f))
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.22f * curlPeak),
                                    0.32f to Color.Black.copy(alpha = 0.07f * curlPeak),
                                    0.78f to Color.White.copy(alpha = (if (isDarkPaper) 0.05f else 0.12f) * curlPeak),
                                    1.0f to Color.Black.copy(alpha = 0.16f * curlPeak)
                                )
                            )
                        }
                    } else if (activeTurnMode < 0) {
                        // Đang kéo trang trước từ trái về phải -> trang hiện tại nằm dưới nhận lớp phủ tối tối đa 25%
                        drawContent()
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        val underDimAlpha = (0.25f * (1f - p)).coerceIn(0f, 0.25f)
                        if (underDimAlpha > 0.002f) {
                            drawRect(Color.Black.copy(alpha = underDimAlpha))
                        }
                        val curlPeak = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (p < 0.52f && curlPeak > 0.01f) {
                            val projectedEdgeX = (size.width * cos(p * PI).toFloat()).coerceIn(0f, size.width)
                            val shadowW = (size.width * 0.24f * (0.35f + 0.65f * curlPeak)).coerceIn(20f, 180f)
                            val shadowEnd = (projectedEdgeX + shadowW).coerceAtMost(size.width)
                            if (shadowEnd > projectedEdgeX) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.0f to Color.Black.copy(alpha = 0.28f * curlPeak),
                                        0.45f to Color.Black.copy(alpha = 0.12f * curlPeak),
                                        1.0f to Color.Transparent,
                                        startX = projectedEdgeX,
                                        endX = shadowEnd
                                    ),
                                    topLeft = Offset(projectedEdgeX, 0f),
                                    size = Size(shadowEnd - projectedEdgeX, size.height)
                                )
                            }
                        }
                    } else {
                        drawContent()
                    }
                }
        ) {
            pageContent(safeCurrent)
        }

        // 3. LỚP TRANG TRƯỚC (chỉ hiện và xoay 3D từ -180° -> 0° khi người dùng kéo/chạm lùi trang -1)
        if (activeTurnMode < 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
                    .graphicsLayer {
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -180f * p
                        cameraDistance = 28f * density
                    }
                    .drawWithContent {
                        val p = foldProgress.value.coerceIn(0f, 1f)
                        val curlPeak = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (p <= 0.5f) {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.18f * curlPeak),
                                    0.18f to Color.Transparent,
                                    0.72f to Color.White.copy(alpha = (if (isDarkPaper) 0.06f else 0.14f) * curlPeak),
                                    1.0f to Color.Black.copy(alpha = 0.22f * curlPeak)
                                )
                            )
                        } else {
                            drawContent()
                            drawRect(color = paperBackColor.copy(alpha = if (isDarkPaper) 0.88f else 0.84f))
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.22f * curlPeak),
                                    0.32f to Color.Black.copy(alpha = 0.07f * curlPeak),
                                    0.78f to Color.White.copy(alpha = (if (isDarkPaper) 0.05f else 0.12f) * curlPeak),
                                    1.0f to Color.Black.copy(alpha = 0.16f * curlPeak)
                                )
                            )
                        }
                    }
            ) {
                if (prevIdx != null) {
                    pageContent(prevIdx)
                } else {
                    chapterBoundaryPlaceholder(false)
                }
            }
        }
    }
}

