package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Nút tròn trong suốt kiểu giọt nước nổi khối (Liquid Water-Droplet Button) dành riêng cho giao diện đọc sách:
 * - Đường kính mặc định `72.dp` (lớn gần gấp đôi icon tròn cũ `40.dp`), tạo cảm giác chạm thoải mái bằng ngón cái.
 * - Độ mờ cực thấp ở tâm để nhìn xuyên qua thấy rõ vân nền giấy sách bên dưới.
 * - Khúc xạ ánh sáng đa tầng: bóng mềm dưới giọt nước, điểm tụ sáng caustic, đốm lóe specular trên-trái
 *   và viền kính nổi 3D vát sáng.
 */
@Composable
fun ReaderWaterDropletButton(
    onClick: () -> Unit,
    isDarkReaderPaper: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    accentColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val squishScaleX by animateFloatAsState(
        targetValue = if (isPressed) 1.20f else 1f,
        animationSpec = spring(
            dampingRatio = 0.40f,
            stiffness = 460f
        ),
        label = "water_droplet_press_scale_x"
    )
    val squishScaleY by animateFloatAsState(
        targetValue = if (isPressed) 0.82f else 1f,
        animationSpec = spring(
            dampingRatio = 0.40f,
            stiffness = 460f
        ),
        label = "water_droplet_press_scale_y"
    )

    val rippleTint = when {
        accentColor != null -> accentColor
        isDarkReaderPaper -> Color.White
        else -> Color(0xFF3E2D1C)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = squishScaleX
                scaleY = squishScaleY
            }
            .drawBehind {
                val radius = this.size.minDimension / 2f
                val center = Offset(this.size.width / 2f, this.size.height / 2f)

                // 1. Bóng khúc xạ mềm + bóng nổi khối sắc nét nhẹ (đồng bộ phong cách nổi khối toàn app)
                val hardOffsetCenter = Offset(center.x + 1.8.dp.toPx(), center.y + 2.8.dp.toPx())
                drawCircle(
                    color = if (isDarkReaderPaper) Color(0x52000000) else Color(0x2E1C1917),
                    radius = radius,
                    center = hardOffsetCenter
                )
                val dropShadowCenter = Offset(center.x + 1.5.dp.toPx(), center.y + 4.dp.toPx())
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to if (isDarkReaderPaper) Color(0x48000000) else Color(0x2223180C),
                            0.72f to if (isDarkReaderPaper) Color(0x28000000) else Color(0x1223180C),
                            1.0f to Color.Transparent
                        ),
                        center = dropShadowCenter,
                        radius = radius * 1.12f
                    ),
                    radius = radius * 1.12f,
                    center = dropShadowCenter
                )

                // 2. Điểm tụ sáng caustic nhẹ dưới đáy giọt nước (ánh sáng xuyên qua nước chiếu xuống giấy)
                if (!isDarkReaderPaper) {
                    val causticCenter = Offset(center.x + radius * 0.14f, center.y + radius * 0.42f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                (accentColor ?: Color.White).copy(alpha = if (accentColor != null) 0.22f else 0.34f),
                                Color.Transparent
                            ),
                            center = causticCenter,
                            radius = radius * 0.65f
                        ),
                        radius = radius * 0.65f,
                        center = causticCenter
                    )
                }

                // 3. Thân giọt nước trong suốt (tâm gần như trong vắt để nhìn thấy nền giấy qua)
                val coreCenterAlpha = if (isDarkReaderPaper) 0.08f else 0.05f
                val bodyBrush = if (accentColor != null) {
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to accentColor.copy(alpha = 0.14f),
                            0.62f to accentColor.copy(alpha = 0.20f),
                            0.90f to accentColor.copy(alpha = 0.32f),
                            1.0f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.24f else 0.46f)
                        ),
                        center = Offset(center.x - radius * 0.16f, center.y - radius * 0.18f),
                        radius = radius * 1.18f
                    )
                } else {
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = coreCenterAlpha),
                            0.58f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.10f else 0.12f),
                            0.86f to if (isDarkReaderPaper) Color(0x28FFFFFF) else Color(0x36FFFDF8),
                            1.0f to if (isDarkReaderPaper) Color(0x38FFFFFF) else Color(0x52FFFFFF)
                        ),
                        center = Offset(center.x - radius * 0.12f, center.y - radius * 0.14f),
                        radius = radius * 1.15f
                    )
                }
                drawCircle(brush = bodyBrush, radius = radius, center = center)

                // 4. Vầng phản xạ trong lòng đáy giọt nước (tạo độ cong cầu 3D)
                val innerRimCenter = Offset(center.x + radius * 0.16f, center.y + radius * 0.50f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDarkReaderPaper) 0.18f else 0.42f),
                            Color.Transparent
                        ),
                        center = innerRimCenter,
                        radius = radius * 0.56f
                    ),
                    radius = radius * 0.56f,
                    center = innerRimCenter
                )

                // 5. Đốm lóe sáng nước specular đặc trưng phía trên-trái (oval nghiêng nhẹ)
                val glossCenter = Offset(center.x - radius * 0.30f, center.y - radius * 0.36f)
                rotate(degrees = -28f, pivot = glossCenter) {
                    val ovalW = radius * 0.58f
                    val ovalH = radius * 0.28f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDarkReaderPaper) 0.42f else 0.78f),
                                Color.White.copy(alpha = if (isDarkReaderPaper) 0.10f else 0.20f),
                                Color.Transparent
                            ),
                            center = glossCenter,
                            radius = ovalW * 0.62f
                        ),
                        topLeft = Offset(glossCenter.x - ovalW / 2f, glossCenter.y - ovalH / 2f),
                        size = Size(ovalW, ovalH)
                    )
                }

                // 6. Chấm lóe sáng nhỏ phụ kế bên
                val pinpointCenter = Offset(center.x - radius * 0.50f, center.y - radius * 0.10f)
                drawCircle(
                    color = Color.White.copy(alpha = if (isDarkReaderPaper) 0.32f else 0.66f),
                    radius = radius * 0.065f,
                    center = pinpointCenter
                )

                // 7. Viền khúc xạ kính 3D quanh chu vi giọt nước
                val strokeWidth = 1.5.dp.toPx()
                val rimBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.52f else 0.90f),
                        0.45f to (accentColor ?: Color.White).copy(
                            alpha = if (accentColor != null) 0.48f else if (isDarkReaderPaper) 0.20f else 0.34f
                        ),
                        0.82f to if (isDarkReaderPaper) Color(0x2A000000) else Color(0x363A2A1A),
                        1.0f to (accentColor ?: Color.White).copy(
                            alpha = if (isDarkReaderPaper) 0.34f else 0.62f
                        )
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(this.size.width, this.size.height)
                )
                drawCircle(
                    brush = rimBrush,
                    radius = radius - strokeWidth / 2f,
                    center = center,
                    style = Stroke(width = strokeWidth)
                )
                // 8. Nét viền mực nổi khối mảnh bên ngoài giúp giọt nước hòa quyện với giao diện nổi khối chung
                val neoRimWidth = 1.15.dp.toPx()
                drawCircle(
                    color = if (accentColor != null) {
                        accentColor.copy(alpha = 0.52f)
                    } else if (isDarkReaderPaper) {
                        Color(0x44FFFFFF)
                    } else {
                        Color(0x461C1917)
                    },
                    radius = radius - neoRimWidth / 2f,
                    center = center,
                    style = Stroke(width = neoRimWidth)
                )
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = rippleTint),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        content()
    }
}

/**
 * Hộp chứa dạng viên thuốc nổi khối trong suốt (Raised Translucent 3D Glass Pill) dùng cho thanh phát âm thanh đọc sách:
 * - Cao gấp ~1.5x phiên bản cũ (`minHeight = 74.dp`), nổi khối rõ ràng với đáy dày khúc xạ và bóng mềm,
 *   nhưng vẫn trong suốt để lộ rõ nền giấy phía sau.
 */
@Composable
fun ReaderTranslucentGlassPillContainer(
    isDarkReaderPaper: Boolean,
    cornerRadius: Dp = 38.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .drawBehind {
                val rPx = cornerRadius.toPx()
                val corner = CornerRadius(rPx, rPx)

                // 1. Bóng đổ nổi khối mềm phía dưới viên thuốc
                val shadowOffsetY = 5.dp.toPx()
                val shadowOffsetX = 1.5.dp.toPx()
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x52000000) else Color(0x2821170C),
                    topLeft = Offset(shadowOffsetX, shadowOffsetY),
                    size = Size(size.width, size.height),
                    cornerRadius = corner
                )

                // 2. Độ dày cạnh khối 3D khúc xạ ngay dưới mép dưới viên thuốc
                val bevelDepth = 2.5.dp.toPx()
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x38000000) else Color(0x24332415),
                    topLeft = Offset(0f, bevelDepth),
                    size = Size(size.width, size.height),
                    cornerRadius = corner
                )

                // 3. Nền kính nước trong suốt đa tầng (thấy nền giấy xuyên qua)
                val glassBodyBrush = if (isDarkReaderPaper) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x40FFFFFF),
                            0.18f to Color(0x4A1D1F27),
                            0.72f to Color(0x3C14161D),
                            1.0f to Color(0x482B2E38)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x62FFFFFF),
                            0.24f to Color(0x2CFFFDF8),
                            0.74f to Color(0x22FAF6EE),
                            1.0f to Color(0x48FFFFFF)
                        )
                    )
                }
                drawRoundRect(
                    brush = glassBodyBrush,
                    size = size,
                    cornerRadius = corner
                )

                // 4. Dải phản xạ ánh sáng mỏng dọc cạnh trên (tạo độ bóng thủy tinh nổi khối)
                val sheenInset = 2.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDarkReaderPaper) 0.24f else 0.56f),
                            Color.Transparent
                        ),
                        startY = sheenInset,
                        endY = size.height * 0.44f
                    ),
                    topLeft = Offset(sheenInset, sheenInset),
                    size = Size(size.width - sheenInset * 2f, size.height * 0.42f),
                    cornerRadius = CornerRadius(rPx - sheenInset, rPx - sheenInset)
                )

                // 5. Viền vát kính 3D (sáng phía trên, tối khúc xạ phía dưới)
                val strokeWidth = 1.6.dp.toPx()
                val rimBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.52f else 0.92f),
                        0.50f to if (isDarkReaderPaper) Color(0x28FFFFFF) else Color(0x32FFFFFF),
                        1.0f to if (isDarkReaderPaper) Color(0x5A000000) else Color(0x42382716)
                    )
                )
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(rPx - strokeWidth / 2f, rPx - strokeWidth / 2f),
                    style = Stroke(width = strokeWidth)
                )
                // 6. Viền mực nổi khối mảnh tinh tế đồng bộ phong cách Neo-Paper toàn app
                val neoOuterStroke = 1.15.dp.toPx()
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x40FFFFFF) else Color(0x441C1917),
                    topLeft = Offset(neoOuterStroke / 2f, neoOuterStroke / 2f),
                    size = Size(size.width - neoOuterStroke, size.height - neoOuterStroke),
                    cornerRadius = CornerRadius(rPx - neoOuterStroke / 2f, rPx - neoOuterStroke / 2f),
                    style = Stroke(width = neoOuterStroke)
                )
            }
            .clip(shape)
    ) {
        content()
    }
}

/**
 * Nút con trong suốt nổi khối nằm bên trong thanh viên thuốc phát âm thanh (hình tròn hoặc viên thuốc nhỏ).
 */
@Composable
fun ReaderGlassInnerButton(
    onClick: () -> Unit,
    isDarkReaderPaper: Boolean,
    modifier: Modifier = Modifier,
    isCircle: Boolean = true,
    accentColor: Color? = null,
    filledAccent: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val innerScaleX by animateFloatAsState(
        targetValue = if (isPressed) 1.16f else 1f,
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 500f
        ),
        label = "glass_inner_btn_scale_x"
    )
    val innerScaleY by animateFloatAsState(
        targetValue = if (isPressed) 0.85f else 1f,
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = 500f
        ),
        label = "glass_inner_btn_scale_y"
    )
    val shape = if (isCircle) CircleShape else RoundedCornerShape(999.dp)
    val rippleTint = accentColor ?: if (isDarkReaderPaper) Color.White else Color(0xFF3E2D1C)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
            .graphicsLayer {
                scaleX = innerScaleX
                scaleY = innerScaleY
            }
            .drawBehind {
                val r = size.minDimension / 2f
                val corner = CornerRadius(r, r)

                // Bóng nổi khối nhẹ
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x42000000) else Color(0x2023180C),
                    topLeft = Offset(0.5.dp.toPx(), 2.dp.toPx()),
                    size = size,
                    cornerRadius = corner
                )

                // Nền trong suốt hoặc kính màu nhấn
                val fillBrush = when {
                    accentColor != null && filledAccent -> Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.88f),
                            accentColor.copy(alpha = 0.72f)
                        )
                    )
                    accentColor != null -> Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.34f),
                            accentColor.copy(alpha = 0.22f)
                        )
                    )
                    isDarkReaderPaper -> Brush.verticalGradient(
                        colors = listOf(
                            Color(0x2EFFFFFF),
                            Color(0x16FFFFFF)
                        )
                    )
                    else -> Brush.verticalGradient(
                        colors = listOf(
                            Color(0x52FFFFFF),
                            Color(0x24FFFFFF)
                        )
                    )
                }
                drawRoundRect(brush = fillBrush, size = size, cornerRadius = corner)

                // Điểm lóe bóng nước phía trên
                val glossInset = 1.5.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (filledAccent) 0.42f else if (isDarkReaderPaper) 0.22f else 0.54f),
                            Color.Transparent
                        ),
                        startY = glossInset,
                        endY = size.height * 0.48f
                    ),
                    topLeft = Offset(glossInset, glossInset),
                    size = Size(size.width - glossInset * 2f, size.height * 0.46f),
                    cornerRadius = CornerRadius(r, r)
                )

                // Viền kính mảnh nổi khối
                val stroke = 1.25.dp.toPx()
                val rim = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDarkReaderPaper) 0.46f else 0.86f),
                        if (accentColor != null) {
                            accentColor.copy(alpha = 0.56f)
                        } else if (isDarkReaderPaper) {
                            Color(0x36000000)
                        } else {
                            Color(0x34382716)
                        }
                    )
                )
                drawRoundRect(
                    brush = rim,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = stroke)
                )
                // Nét mực nổi khối nhẹ bao ngoài nút kính
                val neoStroke = 1.05.dp.toPx()
                drawRoundRect(
                    color = if (accentColor != null) {
                        accentColor.copy(alpha = 0.55f)
                    } else if (isDarkReaderPaper) {
                        Color(0x3AFFFFFF)
                    } else {
                        Color(0x3E1C1917)
                    },
                    topLeft = Offset(neoStroke / 2f, neoStroke / 2f),
                    size = Size(size.width - neoStroke, size.height - neoStroke),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = neoStroke)
                )
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = rippleTint),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        content()
    }
}
