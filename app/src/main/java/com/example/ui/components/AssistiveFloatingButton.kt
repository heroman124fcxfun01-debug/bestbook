package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Nút nổi điều khiển kiểu AssistiveTouch (Liquid Glass — Kính lỏng mờ):
 * - Kích thước tròn `46.dp`, nằm trên lớp cao nhất (`zIndex = 100f`).
 * - Tối ưu đọc state trễ trong `.offset { }` và `.graphicsLayer { }` để kéo thả & bung menu
 *   chạy hoàn toàn trên RenderThread (không recompose mỗi frame, đạt 60–120fps mượt mà).
 * - Tự động hút nam châm sát mép trái hoặc mép phải gần nhất (cách mép `12.dp`).
 * - Tự động làm mờ thông minh sau 2.5 giây không tương tác (`dimmedAlpha = 0.62f`).
 */
@Composable
fun AssistiveFloatingButton(
    isControlsVisible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDarkSurface: Boolean = false,
    buttonSize: Dp = 46.dp,
    edgeMargin: Dp = 12.dp,
    initialVerticalFraction: Float = 0.72f,
    dimmedAlpha: Float = 0.62f,
    topMenuClearance: Dp = 54.dp,
    onDragStart: () -> Unit = {},
    testTagName: String = "assistive_floating_button",
    expandedMenuContent: (@Composable (isSnappedRight: Boolean, expandUpward: Boolean, maxMenuHeight: Dp) -> Unit)? = null
) {
    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDragStart by rememberUpdatedState(onDragStart)

    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100f)
    ) {
        val containerWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val buttonSizePx = with(density) { buttonSize.toPx() }
        val edgeMarginPx = with(density) { edgeMargin.toPx() }
        val topSafeMarginPx = statusBarTopPx + edgeMarginPx
        val bottomSafeMarginPx = navBarBottomPx + edgeMarginPx

        val leftSnapX = edgeMarginPx.coerceAtMost((containerWidthPx - buttonSizePx).coerceAtLeast(0f))
        val rightSnapX = (containerWidthPx - buttonSizePx - edgeMarginPx).coerceAtLeast(leftSnapX)
        val maxDragX = (containerWidthPx - buttonSizePx).coerceAtLeast(0f)
        val minY = topSafeMarginPx.coerceAtMost((containerHeightPx - buttonSizePx).coerceAtLeast(0f))
        val maxY = (containerHeightPx - buttonSizePx - bottomSafeMarginPx).coerceAtLeast(minY)

        var initialized by remember { mutableStateOf(false) }
        var snappedToRight by remember { mutableStateOf(true) }
        var isDragging by remember { mutableStateOf(false) }
        val dragXState = remember { mutableFloatStateOf(rightSnapX) }
        val dragYState = remember {
            mutableFloatStateOf((containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY))
        }
        var settledX by remember { mutableFloatStateOf(rightSnapX) }
        var settledY by remember { mutableFloatStateOf((containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY)) }

        // Đồng bộ vị trí ban đầu & tự căn lại khi xoay màn hình / thay đổi kích thước cửa sổ
        LaunchedEffect(containerWidthPx, containerHeightPx, minY, maxY) {
            if (!initialized) {
                val initY = (containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY)
                settledX = rightSnapX
                settledY = initY
                dragXState.floatValue = rightSnapX
                dragYState.floatValue = initY
                snappedToRight = true
                initialized = true
            } else if (!isDragging) {
                val targetX = if (snappedToRight) rightSnapX else leftSnapX
                val clampedY = settledY.coerceIn(minY, maxY)
                settledX = targetX
                settledY = clampedY
                dragXState.floatValue = targetX
                dragYState.floatValue = clampedY
            }
        }

        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()

        var interactionEpoch by remember { mutableIntStateOf(0) }
        var isDimmed by remember { mutableStateOf(false) }

        fun wakeButton() {
            isDimmed = false
            interactionEpoch++
        }

        // Giữ sáng rõ 100% khi đang mở menu icon/thanh web, đang kéo hoặc chạm; tự làm mờ sau 2.5 giây khi đã ẩn
        LaunchedEffect(interactionEpoch, isDragging, isPressed, isControlsVisible) {
            if (isControlsVisible || isDragging || isPressed) {
                isDimmed = false
            } else {
                isDimmed = false
                delay(2500L)
                isDimmed = true
            }
        }

        // Đọc State trễ bên trong graphicsLayer / offset để tránh recompose toàn bộ cây UI mỗi khung hình
        val animatedAlphaState = animateFloatAsState(
            targetValue = if (isDimmed && !isControlsVisible && !isDragging && !isPressed) dimmedAlpha else 1.0f,
            animationSpec = tween(durationMillis = if (isDimmed) 340 else 100),
            label = "assistive_touch_alpha"
        )

        val animatedScaleState = animateFloatAsState(
            targetValue = when {
                isDragging -> 1.08f
                isPressed -> 0.93f
                else -> 1.0f
            },
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessMedium
            ),
            label = "assistive_touch_scale"
        )

        val animatedSnappedOffsetState = animateIntOffsetAsState(
            targetValue = IntOffset(settledX.roundToInt(), settledY.roundToInt()),
            animationSpec = spring(
                dampingRatio = 0.80f,
                stiffness = Spring.StiffnessMedium
            ),
            label = "assistive_touch_snap_offset"
        )

        // Neo vị trí menu theo settledY (cố định khi đã đậu mép) -> tuyệt đối không relayout menu trong lúc kéo/hút mép
        val topMenuSafePx = statusBarTopPx + with(density) { topMenuClearance.toPx() }
        val bottomMenuSafePx = containerHeightPx - navBarBottomPx - edgeMarginPx
        val menuGapPx = with(density) { 8.dp.toPx() }
        val anchorY = settledY
        val spaceAbovePx = (anchorY - topMenuSafePx - menuGapPx).coerceAtLeast(0f)
        val spaceBelowPx = (bottomMenuSafePx - (anchorY + buttonSizePx) - menuGapPx).coerceAtLeast(0f)
        val expandUpward = spaceAbovePx >= spaceBelowPx
        val maxMenuHeightDp = with(density) {
            (if (expandUpward) spaceAbovePx else spaceBelowPx).coerceAtLeast(120f).toDp()
        }

        if (expandedMenuContent != null) {
            val menuAlign = when {
                snappedToRight && expandUpward -> Alignment.BottomEnd
                snappedToRight && !expandUpward -> Alignment.TopEnd
                !snappedToRight && expandUpward -> Alignment.BottomStart
                else -> Alignment.TopStart
            }
            val bottomPadDp = with(density) {
                (containerHeightPx - anchorY + menuGapPx).coerceAtLeast(0f).toDp()
            }
            val topPadDp = with(density) {
                (anchorY + buttonSizePx + menuGapPx).coerceAtLeast(0f).toDp()
            }
            val menuModifier = Modifier
                .align(menuAlign)
                .padding(
                    start = if (!snappedToRight) edgeMargin else 0.dp,
                    end = if (snappedToRight) edgeMargin else 0.dp,
                    top = if (!expandUpward) topPadDp else 0.dp,
                    bottom = if (expandUpward) bottomPadDp else 0.dp
                )
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }

            AnimatedVisibility(
                visible = isControlsVisible && !isDragging,
                enter = fadeIn(tween(145, easing = FastOutSlowInEasing)) +
                    slideInVertically(
                        initialOffsetY = { if (expandUpward) (it * 0.14f).roundToInt() else -(it * 0.14f).roundToInt() },
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = 560f
                        )
                    ) +
                    scaleIn(
                        initialScale = 0.86f,
                        transformOrigin = TransformOrigin(
                            pivotFractionX = if (snappedToRight) 0.92f else 0.08f,
                            pivotFractionY = if (expandUpward) 1f else 0f
                        ),
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = 560f
                        )
                    ),
                exit = fadeOut(tween(115, easing = FastOutLinearInEasing)) +
                    slideOutVertically(
                        targetOffsetY = { if (expandUpward) (it * 0.10f).roundToInt() else -(it * 0.10f).roundToInt() },
                        animationSpec = tween(115, easing = FastOutLinearInEasing)
                    ) +
                    scaleOut(
                        targetScale = 0.88f,
                        transformOrigin = TransformOrigin(
                            pivotFractionX = if (snappedToRight) 0.92f else 0.08f,
                            pivotFractionY = if (expandUpward) 1f else 0f
                        ),
                        animationSpec = tween(115, easing = FastOutLinearInEasing)
                    ),
                modifier = menuModifier
            ) {
                expandedMenuContent(snappedToRight, expandUpward, maxMenuHeightDp)
            }
        }

        val restingElevationPx = with(density) { 8.dp.toPx() }
        val draggingElevationPx = with(density) { 12.dp.toPx() }

        Box(
            modifier = Modifier
                .offset {
                    if (isDragging) {
                        IntOffset(dragXState.floatValue.roundToInt(), dragYState.floatValue.roundToInt())
                    } else {
                        animatedSnappedOffsetState.value
                    }
                }
                .size(buttonSize)
                .graphicsLayer {
                    val s = animatedScaleState.value
                    scaleX = s
                    scaleY = s
                    alpha = animatedAlphaState.value
                    shadowElevation = if (isDragging) draggingElevationPx else restingElevationPx
                    shape = CircleShape
                    clip = true
                }
                .semantics {
                    contentDescription = if (isControlsVisible) {
                        "Ẩn các nút điều khiển"
                    } else {
                        "Hiện các nút điều khiển"
                    }
                }
                .pointerInput(containerWidthPx, containerHeightPx, leftSnapX, rightSnapX, maxDragX, minY, maxY) {
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            dragXState.floatValue = settledX
                            dragYState.floatValue = settledY
                            wakeButton()
                            currentOnDragStart()
                        },
                        onDragEnd = {
                            val centerX = dragXState.floatValue + buttonSizePx / 2f
                            val snapRight = centerX >= containerWidthPx / 2f
                            snappedToRight = snapRight
                            settledX = if (snapRight) rightSnapX else leftSnapX
                            settledY = dragYState.floatValue.coerceIn(minY, maxY)
                            isDragging = false
                            wakeButton()
                        },
                        onDragCancel = {
                            val centerX = dragXState.floatValue + buttonSizePx / 2f
                            val snapRight = centerX >= containerWidthPx / 2f
                            snappedToRight = snapRight
                            settledX = if (snapRight) rightSnapX else leftSnapX
                            settledY = dragYState.floatValue.coerceIn(minY, maxY)
                            isDragging = false
                            wakeButton()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragXState.floatValue = (dragXState.floatValue + dragAmount.x).coerceIn(0f, maxDragX)
                            dragYState.floatValue = (dragYState.floatValue + dragAmount.y).coerceIn(minY, maxY)
                        }
                    )
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        wakeButton()
                        currentOnClick()
                    }
                )
                .testTag(testTagName)
        ) {
            LiquidGlassOrbCanvas(
                isControlsVisible = isControlsVisible,
                isDarkSurface = isDarkSurface,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun LiquidGlassOrbCanvas(
    isControlsVisible: Boolean,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        // 1. Lớp nền kính lỏng mờ (Liquid Glass) tông khói đậm vừa đủ nổi rõ trên cả nền web trắng lẫn nền tối
        val glassBodyBrush = if (isDarkSurface) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF3B475C).copy(alpha = 0.84f),
                    Color(0xFF1F2735).copy(alpha = 0.88f),
                    Color(0xFF334155).copy(alpha = 0.84f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xD62A3444),
                    Color(0xE01B2432),
                    Color(0xD6334155)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        }
        drawCircle(
            brush = glassBodyBrush,
            radius = radius,
            center = center
        )

        // 2. Lớp chiều sâu khúc xạ kính bên trong (Inner frosted depth)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.18f),
                    Color(0xFF0F172A).copy(alpha = 0.42f)
                ),
                center = Offset(center.x + radius * 0.12f, center.y + radius * 0.14f),
                radius = radius * 1.15f
            ),
            radius = radius - 1.dp.toPx(),
            center = center
        )

        // 3. Ánh sáng phản xạ vòm trên (Specular liquid highlight)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0f)
                ),
                center = Offset(center.x - radius * 0.28f, center.y - radius * 0.36f),
                radius = radius * 0.72f
            ),
            radius = radius * 0.88f,
            center = center
        )

        // 4. Vòng tròn đồng tâm giữa (AssistiveTouch frosted ring) sắc nét
        val outerRingRadius = radius * 0.56f
        drawCircle(
            color = Color.White.copy(alpha = 0.20f),
            radius = outerRingRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.62f),
            radius = outerRingRadius,
            center = center,
            style = Stroke(width = 1.15.dp.toPx())
        )

        // 5. Hào quang phát sáng nhẹ quanh chấm tròn trung tâm
        val glowColor = if (isControlsVisible) {
            Color(0xFF3B82F6)
        } else {
            Color.White
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    glowColor.copy(alpha = if (isControlsVisible) 0.58f else 0.52f),
                    glowColor.copy(alpha = 0f)
                ),
                center = center,
                radius = radius * 0.48f
            ),
            radius = radius * 0.48f,
            center = center
        )

        // 6. Chấm tròn đồng tâm phát sáng trung tâm
        val innerDotRadius = radius * 0.31f
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (isControlsVisible) {
                    listOf(
                        Color.White,
                        Color(0xFF60A5FA)
                    )
                } else {
                    listOf(
                        Color.White,
                        Color(0xFFE2E8F0)
                    )
                },
                center = Offset(center.x - innerDotRadius * 0.25f, center.y - innerDotRadius * 0.25f),
                radius = innerDotRadius * 1.35f
            ),
            radius = innerDotRadius,
            center = center
        )
        drawCircle(
            color = if (isControlsVisible) {
                Color(0xFF2563EB).copy(alpha = 0.55f)
            } else {
                Color.White.copy(alpha = 0.80f)
            },
            radius = innerDotRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )

        // 7. Viền kép nổi khối (viền mực nổi ngoài + viền sáng kính trong) đồng bộ giao diện chung
        val rimStroke = 1.55.dp.toPx()
        drawCircle(
            color = Color(0xFF1C1917).copy(alpha = 0.72f),
            radius = radius - rimStroke / 2f,
            center = center,
            style = Stroke(width = rimStroke)
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.94f),
                    Color.White.copy(alpha = 0.44f),
                    Color.White.copy(alpha = 0.80f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            ),
            radius = radius - rimStroke * 1.35f,
            center = center,
            style = Stroke(width = 1.05.dp.toPx())
        )
    }
}
