package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IosBlue
import com.example.ui.theme.LocalIsDarkTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Nút gạt tắt/mở kiểu giọt nước kính lỏng mờ (Liquid Glass Water-Droplet Switch):
 * - Rãnh viên thuốc trong suốt màu đục phản xạ ánh sáng.
 * - Viên bi giọt nước màu trắng sữa bán trong suốt, khi ấn giữ hoặc kéo gạt ngang sẽ bè ngang & dẹt xuống
 *   (`scaleX` giãn ra, `scaleY` nén lại) kèm đàn hồi lò xo vật lý khi thả tay.
 * - Hỗ trợ cả bấm chạm 1 lần lẫn kéo gạt trực tiếp.
 */
@Composable
fun LiquidDropletSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = IosBlue
) {
    val isDark = LocalIsDarkTheme.current
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val currentEnabled by rememberUpdatedState(enabled)

    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val targetFraction = if (isDragging) dragFraction else if (checked) 1f else 0f
    val animFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = 460f
        ),
        label = "liquid_switch_fraction"
    )

    // Độ bè ngang khi đang di chuyển giữa 2 trạng thái (vật lý giọt nước trượt)
    val travelDistance = abs(animFraction - targetFraction).coerceIn(0f, 1f)
    val activeInteraction = isPressed || isDragging

    val thumbScaleX by animateFloatAsState(
        targetValue = when {
            activeInteraction -> 1.32f
            travelDistance > 0.04f -> 1f + travelDistance * 0.34f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 480f
        ),
        label = "liquid_switch_scale_x"
    )
    val thumbScaleY by animateFloatAsState(
        targetValue = when {
            activeInteraction -> 0.80f
            travelDistance > 0.04f -> 1f - travelDistance * 0.18f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 480f
        ),
        label = "liquid_switch_scale_y"
    )

    val trackColor by animateColorAsState(
        targetValue = if (animFraction >= 0.5f) {
            accentColor.copy(alpha = if (enabled) 0.78f else 0.35f)
        } else {
            if (isDark) Color(0x52E2E8F0) else Color(0x4A64748B)
        },
        animationSpec = tween(180),
        label = "liquid_switch_track_color"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 54.dp, height = 32.dp)
            .semantics {
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                stateDescription = if (checked) "Đang bật" else "Đang tắt"
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled || currentOnCheckedChange == null) return@awaitEachGesture
                    isPressed = true
                    val startX = down.position.x
                    val initialFrac = if (currentChecked) 1f else 0f
                    dragFraction = initialFrac
                    var moved = false
                    val slopPx = viewConfiguration.touchSlop * 0.65f
                    val travelPx = (size.width - size.height).coerceAtLeast(1).toFloat()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = change.position.x - startX
                        if (!moved && abs(dx) > slopPx) {
                            moved = true
                            isDragging = true
                        }
                        if (moved) {
                            dragFraction = (initialFrac + dx / travelPx).coerceIn(0f, 1f)
                            change.consume()
                        }
                        if (!change.pressed) {
                            if (moved) {
                                val nextState = dragFraction >= 0.5f
                                if (nextState != currentChecked) {
                                    currentOnCheckedChange?.invoke(nextState)
                                }
                            } else {
                                currentOnCheckedChange?.invoke(!currentChecked)
                            }
                            break
                        }
                    }
                    isDragging = false
                    isPressed = false
                }
            }
    ) {
        Canvas(modifier = Modifier.size(width = 54.dp, height = 32.dp)) {
            val w = size.width
            val h = size.height
            val trackH = 28.dp.toPx()
            val trackTop = (h - trackH) / 2f
            val trackCr = trackH / 2f

            // 1. Bóng mờ nhẹ dưới rãnh kính
            drawRoundRect(
                color = if (isDark) Color(0x40000000) else Color(0x1C1E293B),
                topLeft = Offset(0f, trackTop + 1.5.dp.toPx()),
                size = Size(w, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr)
            )

            // 2. Rãnh kính đục trong suốt + màu nhấn khi bật
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        trackColor.copy(alpha = (trackColor.alpha * 0.90f).coerceIn(0f, 1f)),
                        trackColor
                    ),
                    startY = trackTop,
                    endY = trackTop + trackH
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr)
            )

            // 3. Viền sáng kính lỏng quanh rãnh
            val trackStroke = 1.1.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.45f else 0.78f),
                        Color(0xFF1E293B).copy(alpha = if (isDark) 0.35f else 0.22f)
                    ),
                    startY = trackTop,
                    endY = trackTop + trackH
                ),
                topLeft = Offset(trackStroke / 2f, trackTop + trackStroke / 2f),
                size = Size(w - trackStroke, trackH - trackStroke),
                cornerRadius = CornerRadius(trackCr, trackCr),
                style = Stroke(width = trackStroke)
            )

            // 4. Giọt nước trắng sữa trong suốt (có hiệu ứng bè ngang + đàn hồi vật lý)
            val baseThumbRadius = (trackH - 5.dp.toPx()) / 2f
            val minCenterX = trackCr
            val maxCenterX = w - trackCr
            val thumbCenterX = minCenterX + (maxCenterX - minCenterX) * animFraction.coerceIn(0f, 1f)
            val thumbCenterY = h / 2f

            withTransform({
                scale(
                    scaleX = thumbScaleX,
                    scaleY = thumbScaleY,
                    pivot = Offset(thumbCenterX, thumbCenterY)
                )
            }) {
                // Bóng giọt nước
                drawCircle(
                    color = Color.Black.copy(alpha = if (activeInteraction) 0.28f else 0.20f),
                    radius = baseThumbRadius * 1.06f,
                    center = Offset(thumbCenterX, thumbCenterY + 1.8.dp.toPx())
                )

                // Thân giọt nước trắng đục trong suốt (milky frosted liquid glass)
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xF6FFFFFF),
                            0.62f to Color(0xE6EDF3FA),
                            0.88f to Color(0xD6DCE6F2),
                            1.0f to Color(0xF8FFFFFF)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.22f, thumbCenterY - baseThumbRadius * 0.24f),
                        radius = baseThumbRadius * 1.25f
                    ),
                    radius = baseThumbRadius,
                    center = Offset(thumbCenterX, thumbCenterY)
                )

                // Đốm lóe sáng nước phía trên-trái
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0f)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.24f, thumbCenterY - baseThumbRadius * 0.34f),
                        radius = baseThumbRadius * 0.56f
                    ),
                    topLeft = Offset(thumbCenterX - baseThumbRadius * 0.54f, thumbCenterY - baseThumbRadius * 0.62f),
                    size = Size(baseThumbRadius * 0.80f, baseThumbRadius * 0.42f)
                )

                // Viền sáng kính 1.dp quanh giọt nước
                val rimWidth = 1.dp.toPx()
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.98f),
                            Color(0xFF64748B).copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.85f)
                        ),
                        start = Offset(thumbCenterX - baseThumbRadius, thumbCenterY - baseThumbRadius),
                        end = Offset(thumbCenterX + baseThumbRadius, thumbCenterY + baseThumbRadius)
                    ),
                    radius = baseThumbRadius - rimWidth / 2f,
                    center = Offset(thumbCenterX, thumbCenterY),
                    style = Stroke(width = rimWidth)
                )
            }
        }
    }
}

/**
 * Thanh kéo trượt kiểu giọt nước kính lỏng mờ (Liquid Glass Water-Droplet Slider):
 * - Chạm hoặc kéo giữ lập tức làm giọt nước bè ngang & dẹt xuống theo lực tay + vận tốc kéo.
 * - Thả tay sẽ đàn hồi nảy mượt về dáng giọt nước tròn căng.
 */
@Composable
fun LiquidDropletSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    accentColor: Color = IosBlue
) {
    val isDark = LocalIsDarkTheme.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)

    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val normalizedValue = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var isPressed by remember { mutableStateOf(false) }
    var dragVelocityBoost by remember { mutableFloatStateOf(0f) }

    val thumbScaleX by animateFloatAsState(
        targetValue = if (isPressed) (1.34f + dragVelocityBoost).coerceAtMost(1.52f) else 1f,
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 460f
        ),
        label = "liquid_slider_scale_x"
    )
    val thumbScaleY by animateFloatAsState(
        targetValue = if (isPressed) (0.78f - dragVelocityBoost * 0.25f).coerceAtLeast(0.68f) else 1f,
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 460f
        ),
        label = "liquid_slider_scale_y"
    )

    val trackHeightScale by animateFloatAsState(
        targetValue = if (isPressed) 1.22f else 1f,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = 480f
        ),
        label = "liquid_slider_track_scale"
    )

    fun snapToStep(rawFraction: Float): Float {
        val clamped = rawFraction.coerceIn(0f, 1f)
        val totalIntervals = currentSteps + 1
        val snappedFraction = if (currentSteps > 0) {
            (clamped * totalIntervals).roundToInt().toFloat() / totalIntervals.toFloat()
        } else {
            clamped
        }
        val rangeSpan = (currentRange.endInclusive - currentRange.start).takeIf { it > 0f } ?: 1f
        return (currentRange.start + snappedFraction * rangeSpan)
            .coerceIn(currentRange.start, currentRange.endInclusive)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    isPressed = true
                    dragVelocityBoost = 0f

                    val padPx = 14.dp.toPx()
                    val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                    fun fractionForX(x: Float): Float = ((x - padPx) / usableW).coerceIn(0f, 1f)

                    var lastX = down.position.x
                    currentOnValueChange(snapToStep(fractionForX(down.position.x)))

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = abs(change.position.x - lastX)
                        lastX = change.position.x
                        if (dx > 0.5f) {
                            dragVelocityBoost = (dx / 32f).coerceIn(0f, 0.18f)
                            currentOnValueChange(snapToStep(fractionForX(change.position.x)))
                            change.consume()
                        }
                        if (!change.pressed) {
                            break
                        }
                    }
                    isPressed = false
                    dragVelocityBoost = 0f
                    currentOnFinished?.invoke()
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            val w = size.width
            val h = size.height
            val padPx = 14.dp.toPx()
            val usableW = (w - padPx * 2f).coerceAtLeast(1f)
            val trackH = 7.dp.toPx() * trackHeightScale
            val trackTop = (h - trackH) / 2f
            val trackCr = trackH / 2f
            val centerY = h / 2f
            val thumbCenterX = padPx + usableW * normalizedValue

            // 1. Rãnh nền kính mờ bán trong suốt
            drawRoundRect(
                color = if (isDark) Color(0x3CE2E8F0) else Color(0x33475569),
                topLeft = Offset(padPx, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr)
            )

            // 2. Dải chất lỏng đã kéo (active liquid fill)
            val activeW = (thumbCenterX - padPx).coerceAtLeast(0f)
            if (activeW > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (enabled) 0.65f else 0.30f),
                            accentColor.copy(alpha = if (enabled) 0.92f else 0.42f)
                        ),
                        startX = padPx,
                        endX = padPx + activeW
                    ),
                    topLeft = Offset(padPx, trackTop),
                    size = Size(activeW, trackH),
                    cornerRadius = CornerRadius(trackCr, trackCr)
                )
            }

            // Viền phản xạ nhẹ quanh rãnh
            drawRoundRect(
                color = Color.White.copy(alpha = if (isDark) 0.25f else 0.55f),
                topLeft = Offset(padPx, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // 3. Điểm chia bước tinh tế nếu có steps
            if (steps in 1..20) {
                val totalIntervals = steps + 1
                for (i in 1 until totalIntervals) {
                    val tickX = padPx + usableW * (i.toFloat() / totalIntervals.toFloat())
                    val isPassed = tickX <= thumbCenterX
                    drawCircle(
                        color = if (isPassed) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.35f),
                        radius = 1.6.dp.toPx(),
                        center = Offset(tickX, centerY)
                    )
                }
            }

            // 4. Giọt nước kéo (Milky Liquid Glass Droplet Thumb) bè ngang khi ấn/kéo
            val baseThumbRadius = 11.5.dp.toPx()
            withTransform({
                scale(
                    scaleX = thumbScaleX,
                    scaleY = thumbScaleY,
                    pivot = Offset(thumbCenterX, centerY)
                )
            }) {
                // Bóng mềm nổi 3D dưới giọt nước
                drawCircle(
                    color = Color.Black.copy(alpha = if (isPressed) 0.30f else 0.20f),
                    radius = baseThumbRadius * 1.08f,
                    center = Offset(thumbCenterX, centerY + 2.dp.toPx())
                )

                // Thân giọt nước trắng đục trong suốt
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xF6FFFFFF),
                            0.55f to Color(0xE2EDF4FC),
                            0.86f to Color(0xCFD6E2F2),
                            1.0f to Color(0xF5FFFFFF)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.22f, centerY - baseThumbRadius * 0.24f),
                        radius = baseThumbRadius * 1.24f
                    ),
                    radius = baseThumbRadius,
                    center = Offset(thumbCenterX, centerY)
                )

                // Hào quang màu nhấn nhẹ ở lõi khi đang kéo
                if (isPressed) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.26f),
                                Color.Transparent
                            ),
                            center = Offset(thumbCenterX, centerY),
                            radius = baseThumbRadius * 0.78f
                        ),
                        radius = baseThumbRadius * 0.78f,
                        center = Offset(thumbCenterX, centerY)
                    )
                }

                // Đốm lóe sáng specular trên mặt giọt nước
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0f)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.24f, centerY - baseThumbRadius * 0.32f),
                        radius = baseThumbRadius * 0.56f
                    ),
                    topLeft = Offset(thumbCenterX - baseThumbRadius * 0.54f, centerY - baseThumbRadius * 0.60f),
                    size = Size(baseThumbRadius * 0.82f, baseThumbRadius * 0.42f)
                )

                // Viền kính lỏng 1.dp sắc nét
                val rimStroke = 1.dp.toPx()
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.98f),
                            accentColor.copy(alpha = if (isPressed) 0.55f else 0.32f),
                            Color.White.copy(alpha = 0.85f)
                        ),
                        start = Offset(thumbCenterX - baseThumbRadius, centerY - baseThumbRadius),
                        end = Offset(thumbCenterX + baseThumbRadius, centerY + baseThumbRadius)
                    ),
                    radius = baseThumbRadius - rimStroke / 2f,
                    center = Offset(thumbCenterX, centerY),
                    style = Stroke(width = rimStroke)
                )
            }
        }
    }
}
