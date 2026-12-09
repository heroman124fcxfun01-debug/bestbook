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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
 * Bộ điều chỉnh tăng/giảm chuẩn gọn `Tiêu đề (bên trái)   [ − ]  [ Số ở giữa ]  [ + ]`:
 * - Hoàn toàn không còn thanh kéo dài hay thanh tiến trình kéo ngang.
 * - Khi truyền `label != null`, tự động xếp 1 hàng gọn: tiêu đề nằm bên trái, cụm `[ − ] [ Số ] [ + ]` nằm bên phải.
 * - Khi `label == null`, chỉ vẽ cụm gọn `[ − ] [ Số ] [ + ]` để đặt bên phải tiêu đề của hàng cha.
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
    valueFormatter: ((Float) -> String)? = null,
    label: String? = null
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

    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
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

    val stepperCluster: @Composable (Modifier) -> Unit = { clusterMod ->
        Row(
            modifier = clusterMod,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Nút giảm (-) bên trái số
            LiquidStepperButton(
                symbol = "−",
                contentDesc = if (label != null) "Giảm $label" else "Giảm giá trị",
                enabled = canDecrease,
                accentColor = accentColor,
                btnBg = btnBg,
                inkBorder = inkBorder,
                hardShadow = hardShadow,
                inkText = inkText,
                onClick = { applyDelta(-1) }
            )

            // Số giá trị gọn ở giữa (không còn thanh kéo dài)
            Box(
                modifier = Modifier
                    .widthIn(min = 54.dp)
                    .height(32.dp)
                    .semantics {
                        stateDescription = centerText
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val cr = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        color = pillBg,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = cr
                    )
                    val sw = 1.2.dp.toPx()
                    drawRoundRect(
                        color = inkBorder.copy(alpha = if (enabled) 0.72f else 0.35f),
                        topLeft = Offset(sw / 2f, sw / 2f),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = cr,
                        style = Stroke(width = sw)
                    )
                }
                androidx.compose.material3.Text(
                    text = centerText,
                    fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    color = if (enabled) inkText else inkText.copy(alpha = 0.45f),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }

            // Nút tăng (+) bên phải số
            LiquidStepperButton(
                symbol = "+",
                contentDesc = if (label != null) "Tăng $label" else "Tăng giá trị",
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

    if (label != null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            androidx.compose.material3.Text(
                text = label,
                fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = if (enabled) inkText else inkText.copy(alpha = 0.45f),
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            stepperCluster(Modifier)
        }
    } else {
        stepperCluster(modifier)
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
        targetValue = if (isPressed) 1.10f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "stepper_btn_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "stepper_btn_sy"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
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
        Canvas(modifier = Modifier.size(32.dp)) {
            val cr = CornerRadius(size.height / 2f, size.height / 2f)
            val pressDy = if (isPressed) 1.2.dp.toPx() else 0f
            // Bóng đổ nổi khối nhẹ
            if (!isPressed) {
                drawRoundRect(
                    color = hardShadow.copy(alpha = 0.35f),
                    topLeft = Offset(1.2.dp.toPx(), 1.8.dp.toPx()),
                    size = size,
                    cornerRadius = cr
                )
            }
            // Nền nút tròn giấy nổi
            drawRoundRect(
                color = if (enabled) btnBg else btnBg.copy(alpha = 0.55f),
                topLeft = Offset(0f, pressDy),
                size = size,
                cornerRadius = cr
            )
            // Viền mực sắc nét
            val sw = 1.35.dp.toPx()
            drawRoundRect(
                color = if (enabled) inkBorder else inkBorder.copy(alpha = 0.38f),
                topLeft = Offset(sw / 2f, pressDy + sw / 2f),
                size = Size(size.width - sw, size.height - sw),
                cornerRadius = cr,
                style = Stroke(width = sw)
            )
        }
        androidx.compose.material3.Text(
            text = symbol,
            fontSize = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp),
            fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
            color = if (enabled) inkText else inkText.copy(alpha = 0.32f)
        )
    }
}

/**
 * Scope gắn thẻ vị trí cho từng mục lựa chọn bên trong [LiquidDropletSelectionContainer].
 * Cho phép giọt nước trắng sữa trong suốt tự động trượt ngang, dọc hoặc chéo theo đúng tọa độ mục đang chọn.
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
 * Khung chứa lựa chọn dùng **ĐÚNG giọt nước kính lỏng trắng sữa mờ trong suốt (`NeoLiquidGlassDropletPill`)**
 * giống hệt thanh Dock dưới cùng (`FloatingBottomNavBar`) và dải tab Thư viện (`Sách / Tác giả / Định dạng / Sưu tập`):
 * - Nội suy đồng thời `(X, Y, Rộng, Cao)` theo lò xo mượt (`dampingRatio = 0.64f, stiffness = 380f`).
 * - Giãn đàn hồi bè ngang/dọc theo hướng di chuyển (`dampingRatio = 0.44f, stiffness = 460f`).
 * - Lõi giọt nước trắng sữa đục trong suốt + vệt bóng nước specular trên đỉnh + viền phản xạ kính lỏng trắng + bóng nổi nhẹ.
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
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val glassTint = Color(0xFFEAF0F8)

    var containerOrigin by remember { mutableStateOf(Offset.Zero) }
    val itemBounds = remember { androidx.compose.runtime.mutableStateMapOf<Any, androidx.compose.ui.geometry.Rect>() }

    val targetRect = if (selectedKey != null) itemBounds[selectedKey] else null
    var hasInitialized by remember { mutableStateOf(false) }

    val dropletSpring = remember {
        spring<Float>(
            dampingRatio = 0.64f,
            stiffness = 380f
        )
    }

    val animX by animateFloatAsState(
        targetValue = targetRect?.left ?: 0f,
        animationSpec = if (hasInitialized) dropletSpring else tween(0),
        label = "droplet_sel_x"
    )
    val animY by animateFloatAsState(
        targetValue = targetRect?.top ?: 0f,
        animationSpec = if (hasInitialized) dropletSpring else tween(0),
        label = "droplet_sel_y"
    )
    val animW by animateFloatAsState(
        targetValue = targetRect?.width ?: 0f,
        animationSpec = if (hasInitialized) dropletSpring else tween(0),
        label = "droplet_sel_w"
    )
    val animH by animateFloatAsState(
        targetValue = targetRect?.height ?: 0f,
        animationSpec = if (hasInitialized) dropletSpring else tween(0),
        label = "droplet_sel_h"
    )

    val dxPx = if (targetRect != null) abs(animX - targetRect.left) else 0f
    val dyPx = if (targetRect != null) abs(animY - targetRect.top) else 0f
    val refSpan = if (targetRect != null) minOf(targetRect.width, targetRect.height).coerceAtLeast(42f) else 48f
    val normTravel = ((dxPx + dyPx) / refSpan).coerceIn(0f, 1.4f)
    val movingVertically = dyPx > dxPx * 1.15f

    val dropletStretchX by animateFloatAsState(
        targetValue = if (movingVertically) {
            (1f - normTravel * 0.10f).coerceAtLeast(0.84f)
        } else {
            (1f + normTravel * 0.20f).coerceAtMost(1.28f)
        },
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 460f),
        label = "droplet_sel_stretch_x"
    )
    val dropletSquishY by animateFloatAsState(
        targetValue = if (movingVertically) {
            (1f + normTravel * 0.18f).coerceAtMost(1.24f)
        } else {
            (1f - normTravel * 0.12f).coerceAtLeast(0.80f)
        },
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 460f),
        label = "droplet_sel_squish_y"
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
                val hasDroplet = targetRect != null && animW > 4f && animH > 4f
                val center = Offset(animX + animW / 2f, animY + animH / 2f)
                val crPx = cornerRadius.toPx().coerceAtMost(minOf(animW, animH) / 2f).coerceAtLeast(1f)
                val cr = CornerRadius(crPx, crPx)
                val effectiveRimColor = if (isDark) {
                    Color.White.copy(alpha = 0.48f)
                } else {
                    inkBorder.copy(alpha = 0.36f)
                }

                // LỚP DƯỚI: Viên giọt nước kính lỏng trắng sữa đục trong suốt (y hệt NeoLiquidGlassDropletPill trên thanh Dock & Tab Thư viện)
                if (hasDroplet) {
                    withTransform({
                        scale(scaleX = dropletStretchX, scaleY = dropletSquishY, pivot = center)
                    }) {
                        val shadowOff = 1.2.dp.toPx()
                        drawRoundRect(
                            color = if (isDark) Color(0x4A000000) else hardShadow.copy(alpha = 0.22f),
                            topLeft = Offset(animX + shadowOff, animY + shadowOff),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )

                        // 1. Nền kính lỏng trắng sữa đục trong suốt (milky frosted translucent glass)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(
                                        Color(0x52FFFFFF),
                                        Color(0x34DCE5F2),
                                        Color(0x46C7D4E8)
                                    )
                                } else {
                                    listOf(
                                        Color(0xC8FFFFFF),
                                        Color(0x8CDFE7F2),
                                        Color(0xAED0DCEB)
                                    )
                                },
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX, animY),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )

                        // 2. Lớp tán xạ sương đục mát (giống hệt NeoLiquidGlassDropletPill)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(
                                        glassTint.copy(alpha = 0.22f),
                                        glassTint.copy(alpha = 0.12f),
                                        glassTint.copy(alpha = 0.20f)
                                    )
                                } else {
                                    listOf(
                                        glassTint.copy(alpha = 0.34f),
                                        glassTint.copy(alpha = 0.18f),
                                        glassTint.copy(alpha = 0.30f)
                                    )
                                },
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX, animY),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )

                        // 3. Ánh sáng bóng nước specular trên đỉnh giọt nước
                        val glossInsetX = (animW * 0.05f).coerceAtMost(8.dp.toPx())
                        val glossInsetY = 1.4.dp.toPx()
                        val glossHeight = (animH * 0.46f).coerceAtLeast(4.dp.toPx())
                        val glossWidth = (animW - glossInsetX * 2f).coerceAtLeast(1f)
                        val glossCr = minOf(glossHeight / 2f, (crPx - glossInsetY).coerceAtLeast(1f))
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.56f else 0.90f),
                                    Color.White.copy(alpha = if (isDark) 0.16f else 0.34f),
                                    Color.Transparent
                                ),
                                startY = animY + glossInsetY,
                                endY = animY + glossInsetY + glossHeight
                            ),
                            topLeft = Offset(animX + glossInsetX, animY + glossInsetY),
                            size = Size(glossWidth, glossHeight),
                            cornerRadius = CornerRadius(glossCr, glossCr)
                        )

                        // 4. Viền phản xạ kính lỏng mỏng bên trong
                        val rimStroke = 1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.64f else 0.94f),
                                    Color.White.copy(alpha = 0.16f),
                                    Color.White.copy(alpha = if (isDark) 0.42f else 0.72f)
                                ),
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX + rimStroke, animY + rimStroke),
                            size = Size((animW - rimStroke * 2f).coerceAtLeast(1f), (animH - rimStroke * 2f).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((crPx - rimStroke).coerceAtLeast(1f), (crPx - rimStroke).coerceAtLeast(1f)),
                            style = Stroke(width = rimStroke)
                        )

                        // 5. Viền ngoài mảnh sắc nét (y hệt Dock & Tab Thư viện)
                        val outerStroke = 1.15.dp.toPx()
                        drawRoundRect(
                            color = effectiveRimColor,
                            topLeft = Offset(animX + outerStroke / 2f, animY + outerStroke / 2f),
                            size = Size((animW - outerStroke).coerceAtLeast(1f), (animH - outerStroke).coerceAtLeast(1f)),
                            cornerRadius = cr,
                            style = Stroke(width = outerStroke)
                        )
                    }
                }

                drawContent()

                // LỚP TRÊN: Thấu kính giọt nước trong suốt mỏng (để khi bọc các ô có màu/nền giấy/thẻ đục, giọt nước kính lỏng vẫn trượt mượt rõ nét phía trên)
                if (hasDroplet) {
                    withTransform({
                        scale(scaleX = dropletStretchX, scaleY = dropletSquishY, pivot = center)
                    }) {
                        val glossInsetX = (animW * 0.05f).coerceAtMost(8.dp.toPx())
                        val glossInsetY = 1.4.dp.toPx()
                        val glossHeight = (animH * 0.44f).coerceAtLeast(4.dp.toPx())
                        val glossWidth = (animW - glossInsetX * 2f).coerceAtLeast(1f)
                        val glossCr = minOf(glossHeight / 2f, (crPx - glossInsetY).coerceAtLeast(1f))

                        // Màng khúc xạ thủy tinh siêu trong
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.14f else 0.24f),
                                    glassTint.copy(alpha = if (isDark) 0.06f else 0.10f),
                                    Color.White.copy(alpha = if (isDark) 0.10f else 0.16f)
                                ),
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX, animY),
                            size = Size(animW, animH),
                            cornerRadius = cr
                        )

                        // Vệt lóe bóng nước cong phía trên
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.34f else 0.56f),
                                    Color.White.copy(alpha = if (isDark) 0.08f else 0.16f),
                                    Color.Transparent
                                ),
                                startY = animY + glossInsetY,
                                endY = animY + glossInsetY + glossHeight
                            ),
                            topLeft = Offset(animX + glossInsetX, animY + glossInsetY),
                            size = Size(glossWidth, glossHeight),
                            cornerRadius = CornerRadius(glossCr, glossCr)
                        )

                        // Viền phản xạ thủy tinh trắng bên trong + viền mực mảnh ngoài
                        val innerStroke = 1.1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.70f else 0.94f),
                                    Color.White.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = if (isDark) 0.48f else 0.78f)
                                ),
                                startY = animY,
                                endY = animY + animH
                            ),
                            topLeft = Offset(animX + innerStroke, animY + innerStroke),
                            size = Size((animW - innerStroke * 2f).coerceAtLeast(1f), (animH - innerStroke * 2f).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((crPx - innerStroke).coerceAtLeast(1f), (crPx - innerStroke).coerceAtLeast(1f)),
                            style = Stroke(width = innerStroke)
                        )

                        val outerStroke = 1.25.dp.toPx()
                        drawRoundRect(
                            color = effectiveRimColor,
                            topLeft = Offset(animX + outerStroke / 2f, animY + outerStroke / 2f),
                            size = Size((animW - outerStroke).coerceAtLeast(1f), (animH - outerStroke).coerceAtLeast(1f)),
                            cornerRadius = cr,
                            style = Stroke(width = outerStroke)
                        )
                    }
                }
            }
    ) {
        scope.content()
    }
}
