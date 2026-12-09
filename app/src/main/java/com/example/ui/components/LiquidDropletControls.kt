package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
 * Bộ điều chỉnh tăng/giảm dạng nút bấm `[-]` `[giá trị]` `[+]` nổi khối (thay thế hoàn toàn thanh kéo trượt):
 * - Giữ nguyên chữ ký hàm `LiquidDropletSlider` để tự động đồng bộ trên toàn bộ ứng dụng.
 * - Nút bấm `-` và `+` có vùng chạm rộng, hiệu ứng đàn hồi giọt nước khi nhấn và thanh chỉ mức trực quan ở giữa.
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
    accentColor: Color = IosBlue,
    stepDelta: Float? = null,
    valueFormatter: ((Float) -> String)? = null
) {
    val isDark = LocalIsDarkTheme.current
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val resolvedDelta = remember(valueRange, steps, stepDelta) {
        when {
            stepDelta != null && stepDelta > 0f -> stepDelta
            steps > 0 -> span / (steps + 1).toFloat()
            span <= 0.6f -> 0.05f
            span <= 1.6f -> 0.05f
            span <= 3.0f -> 0.1f
            span <= 12f -> 1f
            span <= 45f -> 1f
            span <= 160f -> 5f
            else -> (span / 20f).coerceAtLeast(1f)
        }
    }
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val normalizedValue = ((clampedValue - valueRange.start) / span).coerceIn(0f, 1f)
    val canDecrease = enabled && clampedValue > valueRange.start + resolvedDelta * 0.15f
    val canIncrease = enabled && clampedValue < valueRange.endInclusive - resolvedDelta * 0.15f

    val animatedProgress by animateFloatAsState(
        targetValue = normalizedValue,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "stepper_fill_progress"
    )

    val inkBorder = if (isDark) Color(0x52FFFFFF) else Color(0x4A1C1917)
    val hardShadow = if (isDark) Color(0x5A000000) else Color(0x281C1917)
    val pillBg = if (isDark) Color(0xFF23252C) else Color(0xFFF6F2EA)
    val btnBg = if (isDark) Color(0xFF2C2F38) else Color(0xFFFFFFFF)
    val inkText = if (isDark) Color(0xFFF3F4F6) else Color(0xFF1C1917)

    fun applyDelta(direction: Int) {
        if (!enabled) return
        val rawNext = clampedValue + direction * resolvedDelta
        val snapped = if (steps > 0) {
            val totalIntervals = steps + 1
            val frac = ((rawNext - valueRange.start) / span).coerceIn(0f, 1f)
            val idx = (frac * totalIntervals).roundToInt().coerceIn(0, totalIntervals)
            valueRange.start + (idx.toFloat() / totalIntervals.toFloat()) * span
        } else {
            val stepCount = ((rawNext - valueRange.start) / resolvedDelta).roundToInt()
            valueRange.start + stepCount * resolvedDelta
        }.coerceIn(valueRange.start, valueRange.endInclusive)
        onValueChange(snapped)
        onValueChangeFinished?.invoke()
    }

    val centerText = valueFormatter?.invoke(clampedValue) ?: run {
        when {
            valueRange.start >= 0f && valueRange.endInclusive <= 1.001f && span <= 1.001f ->
                "${(normalizedValue * 100f).roundToInt()}%"
            resolvedDelta >= 1f -> "${clampedValue.roundToInt()}"
            else -> String.format(java.util.Locale.US, "%.2f", clampedValue).trimEnd('0').trimEnd('.')
        }
    }

    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        // Nút giảm (-)
        LiquidStepperButton(
            symbol = "−",
            contentDesc = "Giảm giá trị",
            enabled = canDecrease,
            accentColor = accentColor,
            btnBg = btnBg,
            inkBorder = inkBorder,
            hardShadow = hardShadow,
            inkText = inkText,
            onClick = { applyDelta(-1) }
        )

        // Thanh hiển thị mức hiện tại (chỉ hiển thị, không cần kéo)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .semantics {
                    stateDescription = centerText
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
                val cr = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                // Bóng nổi khối nhẹ
                drawRoundRect(
                    color = hardShadow,
                    topLeft = Offset(1.dp.toPx(), 2.dp.toPx()),
                    size = size,
                    cornerRadius = cr
                )
                // Nền rãnh
                drawRoundRect(
                    color = pillBg,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = cr
                )
                // Dải mức đã đạt (mềm mại)
                val fillW = (size.width * animatedProgress).coerceIn(0f, size.width)
                if (fillW > 2f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (enabled) 0.24f else 0.12f),
                                accentColor.copy(alpha = if (enabled) 0.42f else 0.18f)
                            ),
                            startX = 0f,
                            endX = fillW
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height),
                        cornerRadius = cr
                    )
                }
                // Viền mực nổi khối
                val sw = 1.2.dp.toPx()
                drawRoundRect(
                    color = inkBorder,
                    topLeft = Offset(sw / 2f, sw / 2f),
                    size = Size(size.width - sw, size.height - sw),
                    cornerRadius = cr,
                    style = Stroke(width = sw)
                )
            }
            androidx.compose.material3.Text(
                text = centerText,
                fontSize = androidx.compose.ui.unit.TextUnit(12.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                color = if (enabled) inkText else inkText.copy(alpha = 0.45f),
                maxLines = 1
            )
        }

        // Nút tăng (+)
        LiquidStepperButton(
            symbol = "+",
            contentDesc = "Tăng giá trị",
            enabled = canIncrease,
            accentColor = accentColor,
            btnBg = btnBg,
            inkBorder = inkBorder,
            hardShadow = hardShadow,
            inkText = inkText,
            onClick = { applyDelta(+1) }
        )
    }
}

@Composable
private fun LiquidStepperButton(
    symbol: String,
    contentDesc: String,
    enabled: Boolean,
    accentColor: Color,
    btnBg: Color,
    inkBorder: Color,
    hardShadow: Color,
    inkText: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleX by animateFloatAsState(
        targetValue = if (isPressed) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "stepper_btn_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "stepper_btn_sy"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 44.dp, height = 40.dp)
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .semantics {
                this.contentDescription = contentDesc
            }
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true, color = accentColor),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.size(width = 40.dp, height = 34.dp)) {
            val cr = CornerRadius(11.dp.toPx(), 11.dp.toPx())
            val pressDy = if (isPressed) 1.dp.toPx() else 0f
            // Bóng đổ nổi khối
            if (!isPressed) {
                drawRoundRect(
                    color = hardShadow,
                    topLeft = Offset(1.2.dp.toPx(), 2.2.dp.toPx()),
                    size = size,
                    cornerRadius = cr
                )
            }
            // Nền nút kính pha giấy nổi
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        if (enabled) btnBg else btnBg.copy(alpha = 0.55f),
                        if (enabled) accentColor.copy(alpha = 0.10f) else btnBg.copy(alpha = 0.45f)
                    )
                ),
                topLeft = Offset(0f, pressDy),
                size = size,
                cornerRadius = cr
            )
            // Ánh sáng kính trên cạnh
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                    startY = pressDy,
                    endY = pressDy + size.height * 0.46f
                ),
                topLeft = Offset(1.dp.toPx(), pressDy + 1.dp.toPx()),
                size = Size(size.width - 2.dp.toPx(), size.height * 0.44f),
                cornerRadius = cr
            )
            val sw = 1.25.dp.toPx()
            drawRoundRect(
                color = if (enabled) accentColor.copy(alpha = 0.65f) else inkBorder.copy(alpha = 0.4f),
                topLeft = Offset(sw / 2f, pressDy + sw / 2f),
                size = Size(size.width - sw, size.height - sw),
                cornerRadius = cr,
                style = Stroke(width = sw)
            )
        }
        androidx.compose.material3.Text(
            text = symbol,
            fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
            fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
            color = if (enabled) accentColor else inkText.copy(alpha = 0.32f)
        )
    }
}

/**
 * Scope gắn thẻ vị trí cho từng mục lựa chọn bên trong [LiquidDropletSelectionContainer].
 * Cho phép giọt nước bao quanh tự động nhảy ngang, dọc hoặc chéo theo đúng tọa độ mục đang chọn.
 */
class LiquidDropletSelectionScope internal constructor(
    private val containerOriginProvider: () -> Offset,
    private val onRegisterBounds: (Any, androidx.compose.ui.geometry.Rect) -> Unit
) {
    fun Modifier.liquidDropletOption(key: Any): Modifier =
        this.onGloballyPositioned { coords ->
            if (coords.isAttached) {
                val origin = containerOriginProvider()
                val pos = coords.positionInRoot()
                val rel = androidx.compose.ui.geometry.Rect(
                    offset = Offset(pos.x - origin.x, pos.y - origin.y),
                    size = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                )
                onRegisterBounds(key, rel)
            }
        }
}

/**
 * Khung chứa lựa chọn có hiệu ứng **giọt nước kính lỏng nhảy bao quanh mục đang chọn**:
 * - Hỗ trợ nhảy ngang (Row), nhảy dọc (Column) và nhảy chéo nhiều dòng (Grid/FlowRow).
 * - Khi người dùng chạm chọn mục mới (font chữ, giọng đọc, độ đậm, nền giấy, âm thanh nền...),
 *   giọt nước trong suốt kèm ánh sáng specular và viền nổi khối nhẹ lập tức đàn hồi nhảy tới ôm trọn mục mới.
 */
@Composable
fun LiquidDropletSelectionContainer(
    selectedKey: Any?,
    modifier: Modifier = Modifier,
    accentColor: Color = IosBlue,
    cornerRadius: androidx.compose.ui.unit.Dp = 14.dp,
    content: @Composable LiquidDropletSelectionScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }
    val itemBounds = remember { androidx.compose.runtime.mutableStateMapOf<Any, androidx.compose.ui.geometry.Rect>() }

    val targetRect = if (selectedKey != null) itemBounds[selectedKey] else null
    var hasInitialized by remember { mutableStateOf(false) }

    val animX by animateFloatAsState(
        targetValue = targetRect?.left ?: 0f,
        animationSpec = if (hasInitialized) {
            spring(dampingRatio = 0.56f, stiffness = 360f)
        } else {
            tween(0)
        },
        label = "droplet_sel_x"
    )
    val animY by animateFloatAsState(
        targetValue = targetRect?.top ?: 0f,
        animationSpec = if (hasInitialized) {
            spring(dampingRatio = 0.56f, stiffness = 360f)
        } else {
            tween(0)
        },
        label = "droplet_sel_y"
    )
    val animW by animateFloatAsState(
        targetValue = targetRect?.width ?: 0f,
        animationSpec = if (hasInitialized) {
            spring(dampingRatio = 0.62f, stiffness = 380f)
        } else {
            tween(0)
        },
        label = "droplet_sel_w"
    )
    val animH by animateFloatAsState(
        targetValue = targetRect?.height ?: 0f,
        animationSpec = if (hasInitialized) {
            spring(dampingRatio = 0.62f, stiffness = 380f)
        } else {
            tween(0)
        },
        label = "droplet_sel_h"
    )

    androidx.compose.runtime.LaunchedEffect(targetRect != null) {
        if (targetRect != null && !hasInitialized) {
            hasInitialized = true
        }
    }

    val scope = remember {
        LiquidDropletSelectionScope(
            containerOriginProvider = { containerOrigin },
            onRegisterBounds = { key, rect ->
                val prev = itemBounds[key]
                if (prev == null ||
                    abs(prev.left - rect.left) > 0.5f ||
                    abs(prev.top - rect.top) > 0.5f ||
                    abs(prev.width - rect.width) > 0.5f ||
                    abs(prev.height - rect.height) > 0.5f
                ) {
                    itemBounds[key] = rect
                }
            }
        )
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    containerOrigin = coords.positionInRoot()
                }
            }
            .drawWithContent {
                // Vẽ bóng giọt nước nền phía sau nội dung đang chọn
                if (targetRect != null && animW > 4f && animH > 4f) {
                    val dx = abs(animX - targetRect.left)
                    val dy = abs(animY - targetRect.top)
                    val travelX = (dx / 140f).coerceIn(0f, 0.14f)
                    val travelY = (dy / 140f).coerceIn(0f, 0.14f)
                    val scaleX = 1f + travelX - travelY * 0.45f
                    val scaleY = 1f + travelY - travelX * 0.45f
                    val center = Offset(animX + animW / 2f, animY + animH / 2f)
                    val crPx = cornerRadius.toPx().coerceAtMost(minOf(animW, animH) / 2f)
                    val cr = CornerRadius(crPx, crPx)

                    withTransform({
                        scale(scaleX = scaleX, scaleY = scaleY, pivot = center)
                    }) {
                        // Bóng mềm nổi khối nhẹ dưới giọt nước
                        drawRoundRect(
                            color = if (isDark) Color(0x50000000) else accentColor.copy(alpha = 0.22f),
                            topLeft = Offset(animX + 1.dp.toPx(), animY + 2.5.dp.toPx()),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )
                        // Lõi kính lỏng pha màu nhấn trong suốt
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = if (isDark) 0.28f else 0.18f),
                                    accentColor.copy(alpha = if (isDark) 0.18f else 0.11f)
                                ),
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX, animY),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )
                    }
                }

                drawContent()

                // Vẽ lớp phản xạ giọt nước trong suốt + viền sáng nổi khối bao quanh nội dung
                if (targetRect != null && animW > 4f && animH > 4f) {
                    val dx = abs(animX - targetRect.left)
                    val dy = abs(animY - targetRect.top)
                    val travelX = (dx / 140f).coerceIn(0f, 0.14f)
                    val travelY = (dy / 140f).coerceIn(0f, 0.14f)
                    val scaleX = 1f + travelX - travelY * 0.45f
                    val scaleY = 1f + travelY - travelX * 0.45f
                    val center = Offset(animX + animW / 2f, animY + animH / 2f)
                    val crPx = cornerRadius.toPx().coerceAtMost(minOf(animW, animH) / 2f)
                    val cr = CornerRadius(crPx, crPx)

                    withTransform({
                        scale(scaleX = scaleX, scaleY = scaleY, pivot = center)
                    }) {
                        // Dải lóe sáng thủy tinh phía trên giọt nước
                        val inset = 1.8.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.26f else 0.52f),
                                    Color.Transparent
                                ),
                                startY = animY + inset,
                                endY = animY + animH * 0.44f
                            ),
                            topLeft = Offset(animX + inset, animY + inset),
                            size = Size((animW - inset * 2f).coerceAtLeast(1f), (animH * 0.42f).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((crPx - inset).coerceAtLeast(1f), (crPx - inset).coerceAtLeast(1f))
                        )
                        // Viền khúc xạ giọt nước màu nhấn sắc nét
                        val strokeW = 1.85.dp.toPx()
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.72f else 0.92f),
                                    accentColor.copy(alpha = 0.88f),
                                    accentColor.copy(alpha = 0.65f)
                                ),
                                start = Offset(animX, animY),
                                end = Offset(animX + animW, animY + animH)
                            ),
                            topLeft = Offset(animX + strokeW / 2f, animY + strokeW / 2f),
                            size = Size((animW - strokeW).coerceAtLeast(1f), (animH - strokeW).coerceAtLeast(1f)),
                            cornerRadius = cr,
                            style = Stroke(width = strokeW)
                        )
                    }
                }
            }
    ) {
        scope.content()
    }
}
