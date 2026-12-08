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
 * - Tự động làm mờ thông minh sau 2.5 giây không tương tác (`alpha = 0.3f`), chạm hoặc kéo lập tức sáng rõ (`alpha = 1.0f`).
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

        // Tự động làm mờ xuống alpha = 0.3f sau 2.5 giây không tương tác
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
            targetValue = if (isDimmed && !isDragging && !isPressed) 0.3f else 1.0f,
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

        // 1. Lớp nền kính lỏng mờ (Liquid Glass) dày dặn bán trong suốt
        // Trên nền sáng bổ sung sắc kính hơi sương nhẹ để luôn nổi khối 3D rõ nét trên giấy trắng
        val glassBodyBrush = if (isDarkSurface) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color(0xFFDCE6F4).copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.34f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xF0FFFFFF),
                    Color(0xD8E8EEF6),
                    Color(0xE8F7FAFF)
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
                colors = if (isDarkSurface) {
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color(0xFF141821).copy(alpha = 0.36f)
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.32f),
                        Color(0xFF1D2738).copy(alpha = 0.18f)
                    )
                },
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
                    Color.White.copy(alpha = if (isDarkSurface) 0.56f else 0.85f),
                    Color.White.copy(alpha = 0f)
                ),
                center = Offset(center.x - radius * 0.28f, center.y - radius * 0.36f),
                radius = radius * 0.72f
            ),
            radius = radius * 0.88f,
            center = center
        )

        // 4. Vòng tròn đồng tâm giữa (AssistiveTouch frosted ring)
        val outerRingRadius = radius * 0.54f
        drawCircle(
            color = if (isDarkSurface) {
                Color.White.copy(alpha = 0.24f)
            } else {
                Color(0xFF1E293B).copy(alpha = 0.12f)
            },
            radius = outerRingRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = if (isDarkSurface) 0.42f else 0.75f),
            radius = outerRingRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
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
                    glowColor.copy(alpha = if (isControlsVisible) 0.52f else 0.65f),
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
                        Color(0xFF93C5FD)
                    )
                } else if (isDarkSurface) {
                    listOf(
                        Color.White,
                        Color(0xFFE2E8F0).copy(alpha = 0.92f)
                    )
                } else {
                    listOf(
                        Color.White,
                        Color(0xFFE6EDF7)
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
                Color(0xFF2563EB).copy(alpha = 0.45f)
            } else if (isDarkSurface) {
                Color.White.copy(alpha = 0.65f)
            } else {
                Color(0xFF334155).copy(alpha = 0.24f)
            },
            radius = innerDotRadius,
            center = center,
            style = Stroke(width = 0.9.dp.toPx())
        )

        // 7. Viền sáng mỏng 1.dp tạo khối kính 3D nổi bật
        val rimStroke = 1.dp.toPx()
        drawCircle(
            brush = Brush.linearGradient(
                colors = if (isDarkSurface) {
                    listOf(
                        Color.White.copy(alpha = 0.90f),
                        Color.White.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.62f)
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.98f),
                        Color(0xFF64748B).copy(alpha = 0.35f),
                        Color.White.copy(alpha = 0.85f)
                    )
                },
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            ),
            radius = radius - rimStroke / 2f,
            center = center,
            style = Stroke(width = rimStroke)
        )
    }
}
