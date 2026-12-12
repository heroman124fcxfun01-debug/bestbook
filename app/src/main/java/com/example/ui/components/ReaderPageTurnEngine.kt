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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Geometric snapshot for an authentic bottom-right corner 3D book page curl.
 *
 * The fold crease is defined by a unit normal [nx, ny] pointing toward the bottom-right corner
 * `(W, H)` and a point `(mx, my)` on the fold line:
 * - Points with `(P - M) · N <= 0` remain flat on the top (unfolded) page.
 * - Points with `(P - M) · N >= 0` have lifted off the bottom-right corner, revealing the page
 *   underneath, and reflect across the fold line to form the curled-up back side of the paper.
 */
private data class CornerCurlGeometry(
    val unfoldedPath: Path,
    val foldedPath: Path,
    val curledBackPath: Path,
    val foldLineP1: Offset,
    val foldLineP2: Offset,
    val normal: Offset,
    val foldMidpoint: Offset,
    val maxBackDepth: Float,
    val progress: Float
)

/**
 * Clips a convex polygon against half-plane `(P - M) · N <= 0` (when [keepNegativeSide] is true)
 * or `(P - M) · N >= 0` (when false) using Sutherland-Hodgman clipping.
 */
private fun clipPolygonHalfPlane(
    polygon: List<Offset>,
    originX: Float,
    originY: Float,
    nx: Float,
    ny: Float,
    keepNegativeSide: Boolean
): List<Offset> {
    if (polygon.isEmpty()) return emptyList()
    val result = ArrayList<Offset>(polygon.size + 2)
    val count = polygon.size
    for (i in 0 until count) {
        val curr = polygon[i]
        val prev = polygon[(i + count - 1) % count]
        val dCurr = (curr.x - originX) * nx + (curr.y - originY) * ny
        val dPrev = (prev.x - originX) * nx + (prev.y - originY) * ny
        val currIn = if (keepNegativeSide) dCurr <= 0.001f else dCurr >= -0.001f
        val prevIn = if (keepNegativeSide) dPrev <= 0.001f else dPrev >= -0.001f

        if (currIn) {
            if (!prevIn) {
                val denom = dCurr - dPrev
                if (abs(denom) > 1e-6f) {
                    val t = (-dPrev / denom).coerceIn(0f, 1f)
                    result.add(Offset(prev.x + (curr.x - prev.x) * t, prev.y + (curr.y - prev.y) * t))
                }
            }
            result.add(curr)
        } else if (prevIn) {
            val denom = dCurr - dPrev
            if (abs(denom) > 1e-6f) {
                val t = (-dPrev / denom).coerceIn(0f, 1f)
                result.add(Offset(prev.x + (curr.x - prev.x) * t, prev.y + (curr.y - prev.y) * t))
            }
        }
    }
    return result
}

private fun polygonToPath(points: List<Offset>): Path {
    val path = Path()
    if (points.size >= 3) {
        path.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            path.lineTo(points[i].x, points[i].y)
        }
        path.close()
    }
    return path
}

/**
 * Computes exact resolution-independent geometry for curling a book page starting from its
 * **bottom-right corner** `(W, H)` diagonally upward and leftward across to `(0, 0)`.
 *
 * - At `progress = 0f`: 0% folded (flat page).
 * - At `progress = 0.1..0.4`: bottom-right paper corner lifts and rolls diagonally inward.
 * - At `progress = 0.5..0.9`: crease sweeps smoothly toward the left spine as the page flips over.
 * - At `progress = 1f`: 100% peeled past `(0, 0)`, seamlessly revealing the page underneath.
 */
private fun computeBottomRightCornerCurl(
    width: Float,
    height: Float,
    progress: Float,
    touchYBias: Float = 0.78f
): CornerCurlGeometry? {
    val p = progress.coerceIn(0f, 1f)
    if (width <= 2f || height <= 2f || p <= 0.001f) return null

    // Start diagonal angle at bottom-right corner (~54 deg for bottom corner peel, slightly softer
    // when dragging higher up), straightening smoothly toward ~14 deg near the left spine as p -> 1.
    val startAngleDeg = (36f + touchYBias.coerceIn(0.25f, 1.0f) * 20f).coerceIn(38f, 56f)
    val endAngleDeg = 12f
    val angleBlend = p.toDouble().pow(0.82).toFloat()
    val angleRad = (startAngleDeg + (endAngleDeg - startAngleDeg) * angleBlend) * (PI / 180.0)
    val nx = cos(angleRad).toFloat()
    val ny = sin(angleRad).toFloat()

    // Exact maximum projection from bottom-right corner (W, H) to top-left corner (0, 0) along N
    val maxDist = width * nx + height * ny
    val dist = (p * maxDist).coerceIn(0f, maxDist)
    val mx = width - dist * nx
    val my = height - dist * ny

    val pageRect = listOf(
        Offset(0f, 0f),
        Offset(width, 0f),
        Offset(width, height),
        Offset(0f, height)
    )

    val unfoldedPts = clipPolygonHalfPlane(pageRect, mx, my, nx, ny, keepNegativeSide = true)
    val foldedPts = clipPolygonHalfPlane(pageRect, mx, my, nx, ny, keepNegativeSide = false)

    // Reflect every folded corner vertex across the fold crease line to build the lifted paper back
    var maxDepth = 0f
    val reflectedPts = ArrayList<Offset>(foldedPts.size)
    for (pt in foldedPts) {
        val signed = (pt.x - mx) * nx + (pt.y - my) * ny
        if (signed > maxDepth) maxDepth = signed
        // Slight inward cylindrical curl foreshortening (factor 1.88 instead of 2.0) makes the paper
        // look organically rolled in 3D rather than rigidly creased flat!
        val reflectFactor = 1.88f
        reflectedPts.add(
            Offset(
                x = pt.x - reflectFactor * signed * nx,
                y = pt.y - reflectFactor * signed * ny
            )
        )
    }

    // Extract the two endpoints where the fold line intersects the page edges
    val linePts = ArrayList<Offset>(2)
    for (pt in unfoldedPts) {
        val d = abs((pt.x - mx) * nx + (pt.y - my) * ny)
        if (d <= 0.75f) {
            linePts.add(pt)
        }
    }
    val p1 = linePts.firstOrNull() ?: Offset(mx - ny * height, my + nx * height)
    val p2 = linePts.lastOrNull() ?: Offset(mx + ny * height, my - nx * height)

    return CornerCurlGeometry(
        unfoldedPath = polygonToPath(unfoldedPts),
        foldedPath = polygonToPath(foldedPts),
        curledBackPath = polygonToPath(reflectedPts),
        foldLineP1 = p1,
        foldLineP2 = p2,
        normal = Offset(nx, ny),
        foldMidpoint = Offset(mx, my),
        maxBackDepth = maxDepth.coerceAtLeast(1f),
        progress = p
    )
}

/**
 * Draws realistic 3D cylindrical curl lighting, under-page cast shadow, lifted-flap drop shadow,
 * and curled paper back-sheet for [CornerCurlGeometry].
 */
private fun DrawScope.drawBottomRightCurlOverlay(
    geo: CornerCurlGeometry,
    paperBackColor: Color,
    isDarkPaper: Boolean
) {
    val p = geo.progress
    // Smooth entry/exit fade envelope prevents abrupt 0 -> 22% shadow pop at p ≈ 0 or p ≈ 1 (fixes cover flip shadow flicker)
    val enterFade = (p / 0.08f).coerceIn(0f, 1f)
    val exitFade = ((1f - p) / 0.08f).coerceIn(0f, 1f)
    val smoothEnvelope = enterFade * exitFade
    val curlPeak = (sin(p * PI).toFloat().coerceIn(0f, 1f)) * smoothEnvelope
    if (curlPeak <= 0.004f) return

    val nx = geo.normal.x
    val ny = geo.normal.y
    val mx = geo.foldMidpoint.x
    val my = geo.foldMidpoint.y

    // 1. Soft shadow cast onto the revealed lower page right behind the fold crease
    val underShadowWidth = (size.width * 0.22f * (0.35f + 0.65f * curlPeak)).coerceIn(22f, 175f)
    val underDimAlpha = (0.20f * (1f - p) * enterFade).coerceIn(0f, 0.20f)
    clipPath(geo.foldedPath) {
        if (underDimAlpha > 0.003f) {
            drawRect(Color.Black.copy(alpha = underDimAlpha))
        }
        drawRect(
            brush = Brush.linearGradient(
                0.0f to Color.Black.copy(alpha = 0.32f * curlPeak),
                0.35f to Color.Black.copy(alpha = 0.13f * curlPeak),
                1.0f to Color.Transparent,
                start = Offset(mx, my),
                end = Offset(mx + nx * underShadowWidth, my + ny * underShadowWidth)
            )
        )
    }

    // 2. Soft drop shadow cast by the elevated curled flap onto the flat top page
    val liftShadowDist = (geo.maxBackDepth * 0.24f).coerceIn(10f, 64f) * curlPeak
    val flapSpan = (geo.maxBackDepth * 0.92f).coerceAtLeast(14f)
    clipPath(geo.unfoldedPath) {
        drawRect(
            brush = Brush.linearGradient(
                0.0f to Color.Black.copy(alpha = 0.22f * curlPeak),
                0.55f to Color.Black.copy(alpha = 0.09f * curlPeak),
                1.0f to Color.Transparent,
                start = Offset(mx, my),
                end = Offset(
                    mx - nx * (flapSpan + liftShadowDist),
                    my - ny * (flapSpan + liftShadowDist)
                )
            )
        )
    }

    // 3. Curled-up Back of the Paper Flap with 3D cylindrical specular highlight & crease shade
    val backHighlight = if (isDarkPaper) {
        lerp(paperBackColor, Color.White, 0.16f)
    } else {
        lerp(paperBackColor, Color.White, 0.42f)
    }
    val backMidTone = if (isDarkPaper) {
        lerp(paperBackColor, Color.Black, 0.18f)
    } else {
        lerp(paperBackColor, Color(0xFF9C8A70), 0.16f)
    }
    val backCreaseShadow = if (isDarkPaper) {
        lerp(paperBackColor, Color.Black, 0.48f)
    } else {
        lerp(paperBackColor, Color(0xFF5D4E3B), 0.34f)
    }
    val backTipTone = if (isDarkPaper) {
        lerp(paperBackColor, Color.Black, 0.28f)
    } else {
        lerp(paperBackColor, Color(0xFF7D6B54), 0.24f)
    }

    drawPath(
        path = geo.curledBackPath,
        brush = Brush.linearGradient(
            0.00f to backCreaseShadow,
            0.14f to backMidTone,
            0.34f to backHighlight,
            0.64f to backMidTone,
            1.00f to backTipTone,
            start = Offset(mx, my),
            end = Offset(mx - nx * flapSpan, my - ny * flapSpan)
        )
    )

    // Delicate backlit paper-edge rim stroke on the lifted paper triangle for crisp depth
    drawPath(
        path = geo.curledBackPath,
        color = if (isDarkPaper) {
            Color.White.copy(alpha = 0.14f * curlPeak)
        } else {
            Color(0xFF6B5B45).copy(alpha = 0.24f * curlPeak)
        },
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Crisp dark hairline right along the inner fold crease
    drawLine(
        color = Color.Black.copy(alpha = (if (isDarkPaper) 0.45f else 0.22f) * curlPeak),
        start = geo.foldLineP1,
        end = geo.foldLineP2,
        strokeWidth = 1.2.dp.toPx()
    )
}

/**
 * Khung lật trang sách tách biệt giữa "Chế độ đọc" và "Chế độ nghe":
 * - Chế độ đọc ([enableTapToTurn] = true, [enableHorizontalSwipe] = true):
 *   Cho phép cả chạm 2 bên mép (trái 32% lùi | giữa 36% menu | phải 32% tiếp) lẫn vuốt ngang mượt mà.
 * - Chế độ nghe ([enableTapToTurn] = false, [enableHorizontalSwipe] = true):
 *   Khóa hoàn toàn chạm lật trang (chạm vào chữ chỉ nhảy giọng đọc, không lật trang nhầm),
 *   vẫn giữ vuốt ngang mượt mà nếu người dùng muốn chủ động xem trang khác.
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
    var direction by remember { mutableIntStateOf(1) }
    var isAnimating by remember { mutableStateOf(false) }

    val progress = remember { Animatable(1f) }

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
    val swipeThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }
    val fastFlickThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }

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
                    val startTime = down.uptimeMillis
                    var triggered = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!triggered && latestEnableHorizontalSwipe) {
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            val elapsedMs = (change.uptimeMillis - startTime).coerceAtLeast(1L)
                            val isDragSwipe = abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 0.95f
                            val isFastFlick = !change.pressed &&
                                abs(dx) >= fastFlickThresholdPx &&
                                abs(dx) > abs(dy) * 0.85f &&
                                elapsedMs <= 280L
                            if (isDragSwipe || isFastFlick) {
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
                            latestOnTapCenter()
                            return@detectTapGestures
                        }
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val fraction = offset.x / width
                        when {
                            fraction < 0.32f -> latestOnTapPrevious()
                            fraction > 0.68f -> latestOnTapNext()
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -direction * size.width * progress
                }
        ) {
            pageContent(fromData)
        }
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
 * Bottom-right corner 3D Page Curl transition used by [TapPageTurnContainer].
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
    val curlProgress = if (isForward) progress else (1f - progress)

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            pageContent(underData)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val geo = computeBottomRightCornerCurl(size.width, size.height, curlProgress)
                    if (geo == null) {
                        drawContent()
                    } else {
                        clipPath(geo.unfoldedPath) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
        ) {
            pageContent(peelingData)
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val geo = computeBottomRightCornerCurl(size.width, size.height, curlProgress)
            if (geo != null) {
                drawBottomRightCurlOverlay(
                    geo = geo,
                    paperBackColor = Color(0xFFF3EBDC),
                    isDarkPaper = false
                )
            }
        }
    }
}

/**
 * Authentic Center-Spine 3D Fold ("Gập trang 3D"):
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
 * Khung lật trang sách 3D kiểu **uốn cong từ góc phải dưới cùng** như lật trang sách giấy thật:
 * - Góc phải dưới của trang giấy cong dần lên theo đường chéo, để lộ trang kế tiếp bên dưới cùng
 *   bóng đổ mềm dọc nếp gấp và mặt sau tờ giấy có dải ánh sáng cong hình trụ chân thực.
 * - Vuốt kéo thả thời gian thực (kéo từ phải sang trái để lật tiếp, từ trái sang phải để lùi trang).
 *   Vuốt quá 30% chiều rộng (hoặc vuốt nhanh) sẽ hoàn tất lật trang mượt mà; chưa tới sẽ đàn hồi êm về.
 * - Chạm mép trái (< 35%) lùi trang/chương, chạm mép phải (> 65%) sang trang/chương, chạm giữa mở menu.
 * - Chỉ render tối đa 2–3 trang (trước, hiện tại, sau) đảm bảo 60fps mượt mà.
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
    chapterKey: Any = Unit,
    chapterBoundaryPlaceholder: @Composable (isNextChapter: Boolean) -> Unit,
    pageContent: @Composable (pageIndex: Int) -> Unit
) {
    val safePageCount = pageCount.coerceAtLeast(1)
    val safeCurrent = currentPageIndex.coerceIn(0, safePageCount - 1)
    val speedClamped = pageTurnSpeed.coerceIn(0.4f, 2.0f)
    val coroutineScope: CoroutineScope = rememberCoroutineScope()

    // +1: lật trang hiện tại từ góc phải dưới lên (0f -> 1f); -1: trải trang trước trở lại góc phải dưới (1f -> 0f); 0: nghỉ
    var activeTurnMode by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFoldProgress by remember { mutableFloatStateOf(0f) }
    var holdingChapterTransition by remember { mutableStateOf(false) }
    var containerWidthPx by remember { mutableIntStateOf(1) }
    var containerHeightPx by remember { mutableIntStateOf(1) }
    var curlTouchYBias by remember { mutableFloatStateOf(0.84f) }

    // 0f = trang nằm phẳng hoàn toàn, 1f = trang đã uốn cong lật hết qua mép trên trái
    val foldProgress = remember { Animatable(0f) }
    var activeAnimJob by remember { mutableStateOf<Job?>(null) }
    var pendingCommitPage by remember { mutableStateOf<Int?>(null) }
    var localCommittedPage by remember { mutableIntStateOf(safeCurrent) }

    // Reset seamlessly once the new chapter finishes loading so the previous cover page never flashes back
    LaunchedEffect(chapterKey) {
        pendingCommitPage = null
        localCommittedPage = safeCurrent
        if (holdingChapterTransition) {
            holdingChapterTransition = false
            activeTurnMode = 0
            dragFoldProgress = 0f
            foldProgress.snapTo(0f)
        }
    }

    LaunchedEffect(safePageCount, safeCurrent) {
        if (pendingCommitPage == null) {
            localCommittedPage = safeCurrent
        } else if (safeCurrent == pendingCommitPage) {
            pendingCommitPage = null
            localCommittedPage = safeCurrent
        }
        if (!isDragging && !holdingChapterTransition && activeTurnMode == 0 && foldProgress.value != 0f) {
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
        stiffness = (Spring.StiffnessLow * latestSpeed).coerceIn(140f, 520f)
    )

    fun paperTweenSpec() = tween<Float>(
        durationMillis = (420f / latestSpeed).roundToInt().coerceIn(180, 820),
        easing = CubicBezierEasing(0.24f, 0.80f, 0.28f, 1.0f)
    )

    /**
     * Nếu người dùng vuốt tiếp cực nhanh khi trang trước vẫn đang chạy animation lật 3D,
     * chốt ngay trang đang dở trước khi hủy animation để KHÔNG BAO GIỜ bị nuốt/kẹt trang.
     */
    fun commitPendingTurnIfNeeded(): Int {
        val pending = pendingCommitPage
        if (pending != null) {
            pendingCommitPage = null
            val clamped = pending.coerceIn(0, (latestCount - 1).coerceAtLeast(0))
            localCommittedPage = clamped
            latestOnPageCommitted(clamped)
            activeTurnMode = 0
            dragFoldProgress = 0f
            return clamped
        }
        return localCommittedPage.coerceIn(0, (latestCount - 1).coerceAtLeast(0))
    }

    fun animateForwardTurn(fromDrag: Boolean = false) {
        activeAnimJob?.cancel()
        val cur = if (fromDrag) {
            localCommittedPage.coerceIn(0, (latestCount - 1).coerceAtLeast(0))
        } else {
            commitPendingTurnIfNeeded()
        }
        val canGoNextPage = cur + 1 < latestCount
        val canGoNextChap = !canGoNextPage && latestHasNextChapter
        if (!canGoNextPage && !canGoNextChap) {
            activeTurnMode = 0
            dragFoldProgress = 0f
            coroutineScope.launch { foldProgress.snapTo(0f) }
            return
        }

        val targetPage = if (canGoNextPage) cur + 1 else null
        pendingCommitPage = targetPage
        activeAnimJob = coroutineScope.launch {
            if (!fromDrag) {
                curlTouchYBias = 0.86f
                activeTurnMode = +1
                dragFoldProgress = 0f
                foldProgress.snapTo(0f)
            } else {
                activeTurnMode = +1
                foldProgress.snapTo(dragFoldProgress.coerceIn(0f, 1f))
            }
            foldProgress.animateTo(
                targetValue = 1f,
                animationSpec = if (fromDrag) paperSpringSpec() else paperTweenSpec()
            )
            if (targetPage != null) {
                if (pendingCommitPage == targetPage) {
                    pendingCommitPage = null
                    localCommittedPage = targetPage
                    latestOnPageCommitted(targetPage)
                }
                activeTurnMode = 0
                dragFoldProgress = 0f
                foldProgress.snapTo(0f)
            } else {
                // Hold peeled state smoothly until chapterKey updates so cover page never flashes back
                holdingChapterTransition = true
                latestOnNextChapter()
                kotlinx.coroutines.delay(900L)
                if (holdingChapterTransition) {
                    holdingChapterTransition = false
                    activeTurnMode = 0
                    dragFoldProgress = 0f
                    foldProgress.snapTo(0f)
                }
            }
        }
    }

    fun animateBackwardTurn(fromDrag: Boolean = false) {
        activeAnimJob?.cancel()
        val cur = if (fromDrag) {
            localCommittedPage.coerceIn(0, (latestCount - 1).coerceAtLeast(0))
        } else {
            commitPendingTurnIfNeeded()
        }
        val canGoPrevPage = cur > 0
        val canGoPrevChap = !canGoPrevPage && latestHasPrevChapter
        if (!canGoPrevPage && !canGoPrevChap) {
            activeTurnMode = 0
            dragFoldProgress = 0f
            coroutineScope.launch { foldProgress.snapTo(0f) }
            return
        }

        val targetPage = if (canGoPrevPage) cur - 1 else null
        pendingCommitPage = targetPage
        activeAnimJob = coroutineScope.launch {
            if (!fromDrag) {
                curlTouchYBias = 0.86f
                activeTurnMode = -1
                dragFoldProgress = 1f
                foldProgress.snapTo(1f)
            } else {
                activeTurnMode = -1
                foldProgress.snapTo(dragFoldProgress.coerceIn(0f, 1f))
            }
            foldProgress.animateTo(
                targetValue = 0f,
                animationSpec = if (fromDrag) paperSpringSpec() else paperTweenSpec()
            )
            if (targetPage != null) {
                if (pendingCommitPage == targetPage) {
                    pendingCommitPage = null
                    localCommittedPage = targetPage
                    latestOnPageCommitted(targetPage)
                }
                activeTurnMode = 0
                dragFoldProgress = 0f
                foldProgress.snapTo(0f)
            } else {
                holdingChapterTransition = true
                latestOnPrevChapter()
                kotlinx.coroutines.delay(900L)
                if (holdingChapterTransition) {
                    holdingChapterTransition = false
                    activeTurnMode = 0
                    dragFoldProgress = 0f
                    foldProgress.snapTo(0f)
                }
            }
        }
    }

    fun cancelTurnSmoothly(mode: Int) {
        pendingCommitPage = null
        activeAnimJob?.cancel()
        activeAnimJob = coroutineScope.launch {
            foldProgress.snapTo(dragFoldProgress.coerceIn(0f, 1f))
            val restValue = if (mode > 0) 0f else 1f
            foldProgress.animateTo(
                targetValue = restValue,
                animationSpec = paperSpringSpec()
            )
            activeTurnMode = 0
            dragFoldProgress = 0f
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

    val density = LocalDensity.current
    val touchSlopPx = with(density) { 8.dp.toPx() }
    val fastFlickMinDistPx = with(density) { 14.dp.toPx() }
    val fastFlickConfirmDistPx = with(density) { 26.dp.toPx() }
    val minFlickVelocityPxPerSec = 240f

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged {
                containerWidthPx = it.width.coerceAtLeast(1)
                containerHeightPx = it.height.coerceAtLeast(1)
            }
            // Unified gesture recognizer: smooth real-time corner drag + ultra-responsive fast flick + left/right/center tap
            .pointerInput(touchSlopPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val startTime = down.uptimeMillis
                    var dragMode = 0
                    var dragStarted = false
                    var movedTooMuchForTap = false
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        val absDx = abs(dx)
                        val absDy = abs(dy)
                        val elapsedMs = (change.uptimeMillis - startTime).coerceAtLeast(1L)

                        if (!change.pressed) {
                            val trackerVx = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                            val avgVx = (dx / elapsedMs.toFloat()) * 1000f

                            if (dragStarted) {
                                // Cập nhật độ mở góc giấy theo đúng vị trí nhấc tay cuối cùng trước khi xét ngưỡng
                                val w = max(containerWidthPx.toFloat() * 0.92f, 1f)
                                if (dragMode > 0) {
                                    val upwardLift = (-dy).coerceAtLeast(0f) * 0.22f
                                    dragFoldProgress = ((-dx + upwardLift) / w).coerceIn(0f, 1f)
                                } else if (dragMode < 0) {
                                    dragFoldProgress = (1f - (dx / w)).coerceIn(0f, 1f)
                                }
                                isDragging = false

                                if (dragMode > 0) {
                                    val effectiveVx = kotlin.math.min(trackerVx, avgVx)
                                    val passed = dragFoldProgress >= 0.22f ||
                                        effectiveVx < -minFlickVelocityPxPerSec ||
                                        (dx < -fastFlickConfirmDistPx && elapsedMs <= 280L)
                                    if (passed) animateForwardTurn(fromDrag = true) else cancelTurnSmoothly(+1)
                                } else if (dragMode < 0) {
                                    val pulledOpen = 1f - dragFoldProgress
                                    val effectiveVx = kotlin.math.max(trackerVx, avgVx)
                                    val passed = pulledOpen >= 0.22f ||
                                        effectiveVx > minFlickVelocityPxPerSec ||
                                        (dx > fastFlickConfirmDistPx && elapsedMs <= 280L)
                                    if (passed) animateBackwardTurn(fromDrag = true) else cancelTurnSmoothly(-1)
                                } else {
                                    activeTurnMode = 0
                                    dragFoldProgress = 0f
                                    coroutineScope.launch { foldProgress.snapTo(0f) }
                                }
                            } else if (absDx >= fastFlickMinDistPx && absDx >= absDy * 0.85f) {
                                // Bắt trọn thao tác lướt/hất siêu nhanh (1–2 khung hình) trước khi kịp vào chế độ kéo tay
                                change.consume()
                                curlTouchYBias = (startPos.y / containerHeightPx.coerceAtLeast(1).toFloat())
                                    .coerceIn(0.55f, 0.94f)
                                if (dx < 0f) {
                                    animateForwardTurn(fromDrag = false)
                                } else {
                                    animateBackwardTurn(fromDrag = false)
                                }
                            } else if (!movedTooMuchForTap && !change.isConsumed && elapsedMs < 420L) {
                                // Clean tap on blank/margin/non-consumed surface
                                if (!latestEnableTap) {
                                    latestOnTapCenter()
                                } else {
                                    val w = containerWidthPx.coerceAtLeast(1).toFloat()
                                    val fraction = (startPos.x / w).coerceIn(0f, 1f)
                                    when {
                                        fraction < 0.35f -> animateBackwardTurn(fromDrag = false)
                                        fraction > 0.65f -> animateForwardTurn(fromDrag = false)
                                        else -> latestOnTapCenter()
                                    }
                                }
                            }
                            break
                        }

                        val distSq = dx * dx + dy * dy
                        if (distSq > touchSlopPx * touchSlopPx) {
                            movedTooMuchForTap = true
                        }

                        if (!dragStarted && absDx > touchSlopPx && absDx >= absDy * 0.85f) {
                            // Chốt ngay trang đang lật dở trước đó (nếu người dùng vuốt liên tiếp cực nhanh)
                            activeAnimJob?.cancel()
                            val curForDrag = commitPendingTurnIfNeeded()
                            if (dx < 0f) {
                                val canFwd = (curForDrag + 1 < latestCount) || latestHasNextChapter
                                if (canFwd) {
                                    holdingChapterTransition = false
                                    dragStarted = true
                                    isDragging = true
                                    dragMode = +1
                                    activeTurnMode = +1
                                    dragFoldProgress = 0f
                                    curlTouchYBias = (startPos.y / containerHeightPx.coerceAtLeast(1).toFloat())
                                        .coerceIn(0.55f, 0.94f)
                                }
                            } else {
                                val canBwd = (curForDrag > 0) || latestHasPrevChapter
                                if (canBwd) {
                                    holdingChapterTransition = false
                                    dragStarted = true
                                    isDragging = true
                                    dragMode = -1
                                    activeTurnMode = -1
                                    dragFoldProgress = 1f
                                    curlTouchYBias = (startPos.y / containerHeightPx.coerceAtLeast(1).toFloat())
                                        .coerceIn(0.55f, 0.94f)
                                }
                            }
                        }

                        if (dragStarted) {
                            change.consume()
                            val w = max(containerWidthPx.toFloat() * 0.92f, 1f)
                            val h = containerHeightPx.coerceAtLeast(1).toFloat()
                            // Low-pass filter vertical bias so fold angle & shadow never jitter during finger drag
                            val targetBias = (change.position.y / h).coerceIn(0.52f, 0.95f)
                            curlTouchYBias += (targetBias - curlTouchYBias) * 0.18f
                            if (dragMode > 0) {
                                val upwardLift = (-dy).coerceAtLeast(0f) * 0.22f
                                dragFoldProgress = ((-dx + upwardLift) / w).coerceIn(0f, 1f)
                            } else if (dragMode < 0) {
                                dragFoldProgress = (1f - (dx / w)).coerceIn(0f, 1f)
                            }
                        }
                    }
                }
            }
    ) {
        val displayCurrent = localCommittedPage.coerceIn(0, safePageCount - 1)
        val prevIdx = (displayCurrent - 1).takeIf { it >= 0 }
        val nextIdx = (displayCurrent + 1).takeIf { it < safePageCount }
        val currentFoldProgress = if (isDragging) dragFoldProgress else foldProgress.value

        // =========================================================================
        // HIỆU ỨNG LẬT TRANG 3D CONG TỪ GÓC PHẢI DƯỚI CÙNG (60FPS, CHỈ RENDER TỐI ĐA 3 TRANG)
        // =========================================================================

        // 1. LỚP TRANG SAU (chỉ hiện bên dưới góc giấy cong khi đang lật tiến +1)
        if (activeTurnMode > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
            ) {
                if (nextIdx != null) {
                    pageContent(nextIdx)
                } else {
                    chapterBoundaryPlaceholder(true)
                }
            }
        }

        // 2. LỚP TRANG HIỆN TẠI
        // - Khi đứng yên (0): hiển thị phẳng sắc nét.
        // - Khi lật tiến (+1): cắt gọn theo đường nếp gấp chéo từ góc phải dưới để lộ trang sau bên dưới.
        // - Khi lùi trang (-1): nằm ở dưới (zIndex 1f) cho trang trước trải ngược về góc phải dưới.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (activeTurnMode < 0) 1f else 2f)
                .drawWithContent {
                    if (activeTurnMode > 0) {
                        val p = currentFoldProgress.coerceIn(0f, 1f)
                        when {
                            p >= 0.996f -> Unit // Fully peeled away — skip degenerate empty clip path
                            p <= 0.004f -> drawContent()
                            else -> {
                                val geo = computeBottomRightCornerCurl(
                                    width = size.width,
                                    height = size.height,
                                    progress = p,
                                    touchYBias = curlTouchYBias
                                )
                                if (geo == null) {
                                    drawContent()
                                } else {
                                    clipPath(geo.unfoldedPath) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
                        }
                    } else {
                        drawContent()
                    }
                }
        ) {
            pageContent(displayCurrent)
        }

        // 3. LỚP TRANG TRƯỚC (chỉ hiện và trải cong từ trên trái xuống góc phải dưới khi lùi -1)
        if (activeTurnMode < 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
                    .drawWithContent {
                        val p = currentFoldProgress.coerceIn(0f, 1f)
                        when {
                            p >= 0.996f -> Unit
                            p <= 0.004f -> drawContent()
                            else -> {
                                val geo = computeBottomRightCornerCurl(
                                    width = size.width,
                                    height = size.height,
                                    progress = p,
                                    touchYBias = curlTouchYBias
                                )
                                if (geo == null) {
                                    drawContent()
                                } else {
                                    clipPath(geo.unfoldedPath) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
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

        // 4. LỚP PHỦ 3D: GÓC GIẤY CONG LÊN (MẶT SAU TỜ GIẤY) + ĐỔ BÓNG MỀM NẾP GẤP + ÁNH SÁNG HÌNH TRỤ
        if (activeTurnMode != 0) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3f)
            ) {
                val p = currentFoldProgress.coerceIn(0f, 1f)
                if (p in 0.004f..0.996f) {
                    val geo = computeBottomRightCornerCurl(
                        width = size.width,
                        height = size.height,
                        progress = p,
                        touchYBias = curlTouchYBias
                    )
                    if (geo != null) {
                        drawBottomRightCurlOverlay(
                            geo = geo,
                            paperBackColor = paperBackColor,
                            isDarkPaper = isDarkPaper
                        )
                    }
                }
            }
        }
    }
}
