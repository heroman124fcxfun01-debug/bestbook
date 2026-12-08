package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
 * - Hỗ trợ kéo thả tự do (`detectDragGestures`) có giới hạn trong khung màn hình an toàn.
 * - Tự động hút nam châm (`animateIntOffsetAsState`) sát mép trái hoặc mép phải gần nhất (cách mép `12.dp`).
 * - Tự động làm mờ thông minh sau 2.5 giây không tương tác (`dimmedAlpha = 0.62f`), đủ đậm rõ trên mọi nền sáng/tối; chạm hoặc kéo lập tức sáng rõ (`alpha = 1.0f`).
 * - Bấm 1 lần (`onClick`) để bật/tắt toàn bộ các icon chức năng mà không xung đột với Auto Click.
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
    testTagName: String = "assistive_floating_button"
) {
    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)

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
        var dragX by remember { mutableFloatStateOf(rightSnapX) }
        var dragY by remember { mutableFloatStateOf((containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY)) }
        var settledX by remember { mutableFloatStateOf(rightSnapX) }
        var settledY by remember { mutableFloatStateOf((containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY)) }

        // Đồng bộ vị trí ban đầu & tự căn lại khi xoay màn hình / thay đổi kích thước cửa sổ
        LaunchedEffect(containerWidthPx, containerHeightPx, minY, maxY) {
            if (!initialized) {
                val initY = (containerHeightPx * initialVerticalFraction).coerceIn(minY, maxY)
                settledX = rightSnapX
                settledY = initY
                dragX = rightSnapX
                dragY = initY
                snappedToRight = true
                initialized = true
            } else if (!isDragging) {
                val targetX = if (snappedToRight) rightSnapX else leftSnapX
                val clampedY = settledY.coerceIn(minY, maxY)
                settledX = targetX
                settledY = clampedY
                dragX = targetX
                dragY = clampedY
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

        // Tự động làm mờ nhẹ xuống dimmedAlpha (mặc định 0.62f) sau 2.5 giây không tương tác
        LaunchedEffect(interactionEpoch, isDragging, isPressed) {
            if (isDragging || isPressed) {
                isDimmed = false
            } else {
                isDimmed = false
                delay(2500L)
                isDimmed = true
            }
        }

        val animatedAlpha by animateFloatAsState(
            targetValue = if (isDimmed && !isDragging && !isPressed) dimmedAlpha else 1.0f,
            animationSpec = tween(durationMillis = if (isDimmed) 380 else 110),
            label = "assistive_touch_alpha"
        )

        val animatedScale by animateFloatAsState(
            targetValue = when {
                isDragging -> 1.08f
                isPressed -> 0.93f
                else -> 1.0f
            },
            animationSpec = spring(
                dampingRatio = 0.68f,
                stiffness = Spring.StiffnessMedium
            ),
            label = "assistive_touch_scale"
        )

        val animatedSnappedOffset by animateIntOffsetAsState(
            targetValue = IntOffset(settledX.roundToInt(), settledY.roundToInt()),
            animationSpec = spring(
                dampingRatio = 0.76f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "assistive_touch_snap_offset"
        )

        val displayOffset = if (isDragging) {
            IntOffset(dragX.roundToInt(), dragY.roundToInt())
        } else {
            animatedSnappedOffset
        }

        Box(
            modifier = Modifier
                .offset { displayOffset }
                .size(buttonSize)
                .graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                }
                .alpha(animatedAlpha)
                .shadow(
                    elevation = if (isDragging) 14.dp else 9.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.34f),
                    spotColor = Color.Black.copy(alpha = 0.40f)
                )
                .clip(CircleShape)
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
                            dragX = settledX
                            dragY = settledY
                            wakeButton()
                        },
                        onDragEnd = {
                            val centerX = dragX + buttonSizePx / 2f
                            val snapRight = centerX >= containerWidthPx / 2f
                            snappedToRight = snapRight
                            settledX = if (snapRight) rightSnapX else leftSnapX
                            settledY = dragY.coerceIn(minY, maxY)
                            isDragging = false
                            wakeButton()
                        },
                        onDragCancel = {
                            val centerX = dragX + buttonSizePx / 2f
                            val snapRight = centerX >= containerWidthPx / 2f
                            snappedToRight = snapRight
                            settledX = if (snapRight) rightSnapX else leftSnapX
                            settledY = dragY.coerceIn(minY, maxY)
                            isDragging = false
                            wakeButton()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragX = (dragX + dragAmount.x).coerceIn(0f, maxDragX)
                            dragY = (dragY + dragAmount.y).coerceIn(minY, maxY)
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

        // 7. Viền kép tương phản cao (viền tối ngoài + viền sáng trong) để luôn nổi rõ trên mọi trang web
        val rimStroke = 1.25.dp.toPx()
        drawCircle(
            color = Color(0xFF0F172A).copy(alpha = 0.58f),
            radius = radius - rimStroke / 2f,
            center = center,
            style = Stroke(width = rimStroke)
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.92f),
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.78f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            ),
            radius = radius - rimStroke * 1.35f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}
