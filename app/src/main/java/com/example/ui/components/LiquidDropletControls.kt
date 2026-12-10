package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IosBlue
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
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
            if (isDark) Color(0x3DFFFFFF) else Color(0x2E2A2622)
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

            // 1. Bóng mờ mềm rất nhẹ dưới rãnh kính nước
            drawRoundRect(
                color = if (isDark) Color(0x2E000000) else Color(0x14000000),
                topLeft = Offset(0f, trackTop + 1.2.dp.toPx()),
                size = Size(w, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr)
            )

            // 2. Rãnh kính nước trong suốt dịu mắt + màu nhấn khi bật
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        trackColor.copy(alpha = (trackColor.alpha * 0.88f).coerceIn(0f, 1f)),
                        trackColor
                    ),
                    startY = trackTop,
                    endY = trackTop + trackH
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackH),
                cornerRadius = CornerRadius(trackCr, trackCr)
            )

            // 3. Viền sáng nước mềm quanh rãnh
            val trackStroke = 1.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.42f else 0.76f),
                        Color.Black.copy(alpha = if (isDark) 0.24f else 0.12f)
                    ),
                    startY = trackTop,
                    endY = trackTop + trackH
                ),
                topLeft = Offset(trackStroke / 2f, trackTop + trackStroke / 2f),
                size = Size(w - trackStroke, trackH - trackStroke),
                cornerRadius = CornerRadius(trackCr, trackCr),
                style = Stroke(width = trackStroke)
            )

            // 4. Giọt nước trong suốt mềm mại tự nhiên (không ám xanh)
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
                // Bóng giọt nước mềm nhẹ
                drawCircle(
                    color = Color.Black.copy(alpha = if (activeInteraction) 0.16f else 0.11f),
                    radius = baseThumbRadius * 1.04f,
                    center = Offset(thumbCenterX, thumbCenterY + 1.4.dp.toPx())
                )

                // Thân giọt nước trong suốt tinh khiết (neutral crystal water)
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFAFFFFFF),
                            0.52f to Color(0xDCFFFFFF),
                            0.84f to Color(0xB8F9F8F5),
                            1.0f to Color(0xF6FFFFFF)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.22f, thumbCenterY - baseThumbRadius * 0.26f),
                        radius = baseThumbRadius * 1.28f
                    ),
                    radius = baseThumbRadius,
                    center = Offset(thumbCenterX, thumbCenterY)
                )

                // Đốm lóe sáng nước cong phía trên-trái
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0f)
                        ),
                        center = Offset(thumbCenterX - baseThumbRadius * 0.22f, thumbCenterY - baseThumbRadius * 0.34f),
                        radius = baseThumbRadius * 0.58f
                    ),
                    topLeft = Offset(thumbCenterX - baseThumbRadius * 0.56f, thumbCenterY - baseThumbRadius * 0.64f),
                    size = Size(baseThumbRadius * 0.84f, baseThumbRadius * 0.44f)
                )

                // Ánh sáng tụ đáy nhẹ của giọt nước thật (bottom caustic glow)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.65f),
                            Color.Transparent
                        ),
                        center = Offset(thumbCenterX, thumbCenterY + baseThumbRadius * 0.46f),
                        radius = baseThumbRadius * 0.52f
                    ),
                    topLeft = Offset(thumbCenterX - baseThumbRadius * 0.48f, thumbCenterY + baseThumbRadius * 0.22f),
                    size = Size(baseThumbRadius * 0.96f, baseThumbRadius * 0.42f)
                )

                // Viền ánh sáng kính nước mỏng mềm
                val rimWidth = 0.95.dp.toPx()
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.Black.copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.88f)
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
                indication = null,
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
                    color = hardShadow.copy(alpha = 0.32f),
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
            // Phản hồi nhấn tròn cực nhẹ ngay trong nút (tuyệt đối không có nền vuông xanh)
            if (isPressed && enabled) {
                drawRoundRect(
                    color = inkBorder.copy(alpha = 0.08f),
                    topLeft = Offset(0f, pressDy),
                    size = size,
                    cornerRadius = cr
                )
            }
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

private class DropletCoordsRegistry(
    private val onBoundsUpdated: (Any, Rect) -> Unit
) {
    private var containerCoords: LayoutCoordinates? = null
    private val childCoords = LinkedHashMap<Any, LayoutCoordinates>()

    fun updateContainer(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        containerCoords = coords
        val iterator = childCoords.entries.iterator()
        while (iterator.hasNext()) {
            val (key, child) = iterator.next()
            if (!child.isAttached) {
                iterator.remove()
                continue
            }
            computeAndReport(coords, key, child)
        }
    }

    fun updateChild(key: Any, coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        childCoords[key] = coords
        val parent = containerCoords
        if (parent != null && parent.isAttached) {
            computeAndReport(parent, key, coords)
        }
    }

    private fun computeAndReport(
        parent: LayoutCoordinates,
        key: Any,
        child: LayoutCoordinates
    ) {
        val rect = runCatching {
            parent.localBoundingBoxOf(child, clipBounds = false)
        }.getOrNull() ?: return
        if (rect.width > 1f && rect.height > 1f) {
            onBoundsUpdated(key, rect)
        }
    }
}

/**
 * Scope gắn thẻ vị trí cho từng mục lựa chọn bên trong [LiquidDropletSelectionContainer].
 * Cho phép giọt nước trắng sữa trong suốt tự động trượt ngang, dọc hoặc chéo theo đúng tọa độ mục đang chọn.
 */
class LiquidDropletSelectionScope internal constructor(
    private val onRegisterChildCoords: (Any, LayoutCoordinates) -> Unit
) {
    fun Modifier.liquidDropletOption(key: Any): Modifier =
        this.onGloballyPositioned { coords ->
            if (coords.isAttached) {
                onRegisterChildCoords(key, coords)
            }
        }
}

/**
 * Khung chứa lựa chọn dùng **giọt nước kính lỏng trắng sữa mờ trong suốt (`NeoLiquidGlassDropletPill`)**
 * giống thanh Dock dưới cùng và dải tab Thư viện:
 * - Đo tọa độ cục bộ bằng `localBoundingBoxOf` nên tuyệt đối ổn định trong danh sách cuộn & dropdown xổ ra.
 * - Trượt dọc (như danh sách âm thanh nền / font / giọng đọc) xê dịch thẳng êm ái, không nảy tưng lên cao rồi rơi xuống.
 * - Trượt ngang mượt nhẹ, không vẽ bóng đen hình vuông phía dưới giọt nước.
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

    val itemBounds = remember { androidx.compose.runtime.mutableStateMapOf<Any, Rect>() }
    val registry = remember {
        DropletCoordsRegistry { key, rect ->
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
    }

    val targetRect = if (selectedKey != null) itemBounds[selectedKey] else null

    val animX = remember { Animatable(0f) }
    val animY = remember { Animatable(0f) }
    val animW = remember { Animatable(0f) }
    val animH = remember { Animatable(0f) }
    var hasSnapped by remember { mutableStateOf(false) }
    var lastSelectedKey by remember { mutableStateOf<Any?>(null) }
    var isAnimatingSwitch by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(selectedKey, targetRect) {
        val rect = targetRect ?: return@LaunchedEffect
        if (rect.width <= 1f || rect.height <= 1f) return@LaunchedEffect

        val isKeySwitch = hasSnapped && lastSelectedKey != null && lastSelectedKey != selectedKey
        lastSelectedKey = selectedKey

        if (!hasSnapped || (!isKeySwitch && !isAnimatingSwitch)) {
            animX.snapTo(rect.left)
            animY.snapTo(rect.top)
            animW.snapTo(rect.width)
            animH.snapTo(rect.height)
            hasSnapped = true
        } else {
            isAnimatingSwitch = true
            val dx = abs(rect.left - animX.value)
            val dy = abs(rect.top - animY.value)
            val isVertical = dy > dx * 1.15f
            val moveSpec = if (isVertical) {
                spring<Float>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 420f
                )
            } else {
                spring<Float>(
                    dampingRatio = 0.84f,
                    stiffness = 430f
                )
            }
            try {
                coroutineScope {
                    launch { animX.animateTo(rect.left, animationSpec = moveSpec) }
                    launch { animY.animateTo(rect.top, animationSpec = moveSpec) }
                    launch { animW.animateTo(rect.width, animationSpec = moveSpec) }
                    launch { animH.animateTo(rect.height, animationSpec = moveSpec) }
                }
            } finally {
                isAnimatingSwitch = false
            }
        }
    }

    val curX = animX.value
    val curY = animY.value
    val curW = animW.value
    val curH = animH.value

    val dxPx = if (targetRect != null && hasSnapped) abs(curX - targetRect.left) else 0f
    val dyPx = if (targetRect != null && hasSnapped) abs(curY - targetRect.top) else 0f
    val refSpan = if (targetRect != null) minOf(targetRect.width, targetRect.height).coerceAtLeast(42f) else 48f
    val normTravel = ((dxPx + dyPx) / refSpan).coerceIn(0f, 1.0f)
    val movingVertically = dyPx > dxPx * 1.15f

    // Khi di chuyển dọc giữ nguyên tỷ lệ chuẩn để xê dịch êm thẳng lên/xuống; chỉ giãn mềm tự nhiên khi trượt ngang
    val dropletStretchX by animateFloatAsState(
        targetValue = if (movingVertically || !isAnimatingSwitch) {
            1f
        } else {
            (1f + normTravel * 0.08f).coerceAtMost(1.08f)
        },
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
        label = "droplet_sel_stretch_x"
    )
    val dropletSquishY by animateFloatAsState(
        targetValue = if (movingVertically || !isAnimatingSwitch) {
            1f
        } else {
            (1f - normTravel * 0.045f).coerceAtLeast(0.955f)
        },
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
        label = "droplet_sel_squish_y"
    )

    val scope = remember {
        LiquidDropletSelectionScope(
            onRegisterChildCoords = { key, coords ->
                registry.updateChild(key, coords)
            }
        )
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                registry.updateContainer(coords)
            }
            .drawWithContent {
                val hasDroplet = hasSnapped && targetRect != null && curW > 4f && curH > 4f
                val center = Offset(curX + curW / 2f, curY + curH / 2f)
                val crPx = cornerRadius.toPx().coerceAtMost(minOf(curW, curH) / 2f).coerceAtLeast(1f)
                val cr = CornerRadius(crPx, crPx)
                val outerWaterEdge = if (isDark) {
                    Color.White.copy(alpha = 0.34f)
                } else {
                    Color(0x1E000000)
                }

                // LỚP DƯỚI: Giọt nước tinh khiết trong suốt mềm mại (tuyệt đối không ám nền xanh)
                if (hasDroplet) {
                    withTransform({
                        scale(scaleX = dropletStretchX, scaleY = dropletSquishY, pivot = center)
                    }) {
                        // 1. Thân giọt nước trong suốt trung tính (pure crystal water)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(
                                        Color(0x3CFFFFFF),
                                        Color(0x1AFFFFFF),
                                        Color(0x28FFFFFF)
                                    )
                                } else {
                                    listOf(
                                        Color(0xBCFFFFFF),
                                        Color(0x5AFFFFFF),
                                        Color(0x82FFFFFF)
                                    )
                                },
                                startY = curY,
                                endY = curY + curH
                            ),
                            topLeft = Offset(curX, curY),
                            size = Size(curW, curH),
                            cornerRadius = cr
                        )

                        // 2. Độ phồng mềm khối 3D của mặt căng bề mặt nước (radial volume dome)
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = if (isDark) {
                                    listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color.White.copy(alpha = 0.05f),
                                        Color.Transparent
                                    )
                                } else {
                                    listOf(
                                        Color.White.copy(alpha = 0.56f),
                                        Color.White.copy(alpha = 0.14f),
                                        Color.Transparent
                                    )
                                },
                                center = Offset(curX + curW * 0.44f, curY + curH * 0.30f),
                                radius = maxOf(curW, curH) * 0.78f
                            ),
                            topLeft = Offset(curX, curY),
                            size = Size(curW, curH),
                            cornerRadius = cr
                        )

                        // 3. Ánh lóe bóng nước specular cong mềm phía đỉnh giọt nước
                        val glossInsetX = (curW * 0.08f).coerceAtMost(12.dp.toPx())
                        val glossInsetY = 1.6.dp.toPx()
                        val glossHeight = (curH * 0.44f).coerceAtLeast(4.dp.toPx())
                        val glossWidth = (curW - glossInsetX * 2f).coerceAtLeast(1f)
                        val glossCr = minOf(glossHeight / 2f, (crPx - glossInsetY).coerceAtLeast(1f))
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.46f else 0.86f),
                                    Color.White.copy(alpha = if (isDark) 0.10f else 0.24f),
                                    Color.Transparent
                                ),
                                startY = curY + glossInsetY,
                                endY = curY + glossInsetY + glossHeight
                            ),
                            topLeft = Offset(curX + glossInsetX, curY + glossInsetY),
                            size = Size(glossWidth, glossHeight),
                            cornerRadius = CornerRadius(glossCr, glossCr)
                        )

                        // 4. Ánh sáng tụ đáy nhẹ (bottom caustic glow) giúp giọt nước mềm và có chiều sâu thật
                        val causticHeight = (curH * 0.28f).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = if (isDark) 0.18f else 0.44f)
                                ),
                                startY = curY + curH - causticHeight,
                                endY = curY + curH
                            ),
                            topLeft = Offset(curX + glossInsetX, curY + curH - causticHeight),
                            size = Size(glossWidth, causticHeight),
                            cornerRadius = CornerRadius(causticHeight / 2f, causticHeight / 2f)
                        )

                        // 5. Viền khúc xạ nước sáng trắng bên trong
                        val rimStroke = 1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.62f else 0.94f),
                                    Color.White.copy(alpha = 0.10f),
                                    Color.White.copy(alpha = if (isDark) 0.40f else 0.72f)
                                ),
                                startY = curY,
                                endY = curY + curH
                            ),
                            topLeft = Offset(curX + rimStroke, curY + rimStroke),
                            size = Size((curW - rimStroke * 2f).coerceAtLeast(1f), (curH - rimStroke * 2f).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((crPx - rimStroke).coerceAtLeast(1f), (crPx - rimStroke).coerceAtLeast(1f)),
                            style = Stroke(width = rimStroke)
                        )

                        // 6. Viền mép nước siêu mảnh mềm (không cứng viền đen)
                        val outerStroke = 0.85.dp.toPx()
                        drawRoundRect(
                            color = outerWaterEdge,
                            topLeft = Offset(curX + outerStroke / 2f, curY + outerStroke / 2f),
                            size = Size((curW - outerStroke).coerceAtLeast(1f), (curH - outerStroke).coerceAtLeast(1f)),
                            cornerRadius = cr,
                            style = Stroke(width = outerStroke)
                        )
                    }
                }

                drawContent()

                // LỚP TRÊN: Màng thấu kính nước trong suốt siêu mỏng (hiển thị mềm mượt cả trên ô nền màu)
                if (hasDroplet) {
                    withTransform({
                        scale(scaleX = dropletStretchX, scaleY = dropletSquishY, pivot = center)
                    }) {
                        val glossInsetX = (curW * 0.08f).coerceAtMost(12.dp.toPx())
                        val glossInsetY = 1.6.dp.toPx()
                        val glossHeight = (curH * 0.40f).coerceAtLeast(4.dp.toPx())
                        val glossWidth = (curW - glossInsetX * 2f).coerceAtLeast(1f)
                        val glossCr = minOf(glossHeight / 2f, (crPx - glossInsetY).coerceAtLeast(1f))

                        // Ánh lóe cong mềm trên đỉnh giọt nước
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.28f else 0.46f),
                                    Color.White.copy(alpha = if (isDark) 0.05f else 0.10f),
                                    Color.Transparent
                                ),
                                startY = curY + glossInsetY,
                                endY = curY + glossInsetY + glossHeight
                            ),
                            topLeft = Offset(curX + glossInsetX, curY + glossInsetY),
                            size = Size(glossWidth, glossHeight),
                            cornerRadius = CornerRadius(glossCr, glossCr)
                        )

                        // Viền khúc xạ thủy tinh trắng mềm bên trong
                        val innerStroke = 1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDark) 0.60f else 0.88f),
                                    Color.White.copy(alpha = 0.12f),
                                    Color.White.copy(alpha = if (isDark) 0.36f else 0.66f)
                                ),
                                startY = curY,
                                endY = curY + curH
                            ),
                            topLeft = Offset(curX + innerStroke, curY + innerStroke),
                            size = Size((curW - innerStroke * 2f).coerceAtLeast(1f), (curH - innerStroke * 2f).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((crPx - innerStroke).coerceAtLeast(1f), (crPx - innerStroke).coerceAtLeast(1f)),
                            style = Stroke(width = innerStroke)
                        )
                    }
                }
            }
    ) {
        scope.content()
    }
}
