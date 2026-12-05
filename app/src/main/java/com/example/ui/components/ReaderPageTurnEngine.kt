package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.data.HorizontalPageEffect
import kotlin.math.abs
import kotlin.math.roundToInt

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
