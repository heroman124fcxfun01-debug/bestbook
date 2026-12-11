package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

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

                // 1. Bóng đổ nổi khối 3D đa tầng dưới giọt nước
                val hardOffsetCenter = Offset(center.x + 1.4.dp.toPx(), center.y + 3.2.dp.toPx())
                drawCircle(
                    color = if (isDarkReaderPaper) Color(0x6E000000) else Color(0x3E1C1917),
                    radius = radius,
                    center = hardOffsetCenter
                )
                val dropShadowCenter = Offset(center.x + 1.6.dp.toPx(), center.y + 4.8.dp.toPx())
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to if (isDarkReaderPaper) Color(0x5E000000) else Color(0x3023180C),
                            0.70f to if (isDarkReaderPaper) Color(0x34000000) else Color(0x1823180C),
                            1.0f to Color.Transparent
                        ),
                        center = dropShadowCenter,
                        radius = radius * 1.15f
                    ),
                    radius = radius * 1.15f,
                    center = dropShadowCenter
                )

                // 2. Điểm tụ sáng caustic dưới đáy giọt nước (ánh sáng xuyên qua nước chiếu xuống giấy)
                if (!isDarkReaderPaper) {
                    val causticCenter = Offset(center.x + radius * 0.14f, center.y + radius * 0.42f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                (accentColor ?: Color.White).copy(alpha = if (accentColor != null) 0.28f else 0.56f),
                                Color.Transparent
                            ),
                            center = causticCenter,
                            radius = radius * 0.68f
                        ),
                        radius = radius * 0.68f,
                        center = causticCenter
                    )
                }

                // 3. Thân giọt nước 3D lồi (tâm trong suốt thấy vân giấy, vành dưới khúc xạ đậm tạo khối cầu)
                val bodyBrush = if (accentColor != null) {
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to accentColor.copy(alpha = 0.16f),
                            0.55f to accentColor.copy(alpha = 0.24f),
                            0.84f to accentColor.copy(alpha = 0.44f),
                            1.00f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.36f else 0.66f)
                        ),
                        center = Offset(center.x - radius * 0.20f, center.y - radius * 0.22f),
                        radius = radius * 1.24f
                    )
                } else {
                    Brush.radialGradient(
                        colorStops = if (isDarkReaderPaper) {
                            arrayOf(
                                0.00f to Color(0x32FFFFFF),
                                0.44f to Color(0x14DCE2EC),
                                0.78f to Color(0x5A0A0D12),
                                0.94f to Color(0x4894A3B8),
                                1.00f to Color(0x64FFFFFF)
                            )
                        } else {
                            arrayOf(
                                0.00f to Color(0x8AFFFFFF),
                                0.46f to Color(0x28FFFDF8),
                                0.76f to Color(0x648E8476),
                                0.93f to Color(0x8C6B6155),
                                1.00f to Color(0xBAFFFFFF)
                            )
                        },
                        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.24f),
                        radius = radius * 1.28f
                    )
                }
                drawCircle(brush = bodyBrush, radius = radius, center = center)

                // 4. Vành độ dày khúc xạ bên trong (inner 3D meniscus bevel)
                val bevelWidth = 3.2.dp.toPx()
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = if (isDarkReaderPaper) {
                            arrayOf(
                                0.0f to Color.White.copy(alpha = 0.44f),
                                0.48f to Color(0x38000000),
                                0.86f to Color(0x6C000000),
                                1.0f to Color.White.copy(alpha = 0.34f)
                            )
                        } else {
                            arrayOf(
                                0.0f to Color.White.copy(alpha = 0.88f),
                                0.46f to Color(0x2A1C1917),
                                0.84f to Color(0x521C1917),
                                1.0f to Color.White.copy(alpha = 0.70f)
                            )
                        },
                        startY = center.y - radius,
                        endY = center.y + radius
                    ),
                    radius = (radius - bevelWidth * 0.65f).coerceAtLeast(1f),
                    center = center,
                    style = Stroke(width = bevelWidth)
                )

                // 5. Vầng phản xạ tụ sáng trong lòng đáy giọt nước (tạo độ cong cầu 3D)
                val innerRimCenter = Offset(center.x + radius * 0.16f, center.y + radius * 0.50f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDarkReaderPaper) 0.38f else 0.78f),
                            Color.Transparent
                        ),
                        center = innerRimCenter,
                        radius = radius * 0.56f
                    ),
                    radius = radius * 0.56f,
                    center = innerRimCenter
                )

                // 6. Đốm lóe sáng nước specular đặc trưng phía trên-trái (oval nghiêng sắc nét)
                val glossCenter = Offset(center.x - radius * 0.30f, center.y - radius * 0.36f)
                rotate(degrees = -28f, pivot = glossCenter) {
                    val ovalW = radius * 0.60f
                    val ovalH = radius * 0.28f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDarkReaderPaper) 0.74f else 0.96f),
                                Color.White.copy(alpha = if (isDarkReaderPaper) 0.22f else 0.38f),
                                Color.Transparent
                            ),
                            center = glossCenter,
                            radius = ovalW * 0.62f
                        ),
                        topLeft = Offset(glossCenter.x - ovalW / 2f, glossCenter.y - ovalH / 2f),
                        size = Size(ovalW, ovalH)
                    )
                }

                // 7. Chấm lóe sáng nhỏ phụ kế bên
                val pinpointCenter = Offset(center.x - radius * 0.50f, center.y - radius * 0.08f)
                drawCircle(
                    color = Color.White.copy(alpha = if (isDarkReaderPaper) 0.64f else 0.92f),
                    radius = radius * 0.075f,
                    center = pinpointCenter
                )

                // 8. Viền sáng Fresnel nằm sát bên trong viền ngoài
                val neoRimWidth = 1.75.dp.toPx()
                val innerRimWidth = 1.25.dp.toPx()
                val rimBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.76f else 0.98f),
                        0.46f to (accentColor ?: Color.White).copy(
                            alpha = if (accentColor != null) 0.42f else if (isDarkReaderPaper) 0.22f else 0.32f
                        ),
                        0.82f to if (isDarkReaderPaper) Color(0x40000000) else Color(0x423A2A1A),
                        1.0f to (accentColor ?: Color.White).copy(
                            alpha = if (isDarkReaderPaper) 0.54f else 0.86f
                        )
                    ),
                    startY = center.y - radius,
                    endY = center.y + radius
                )
                drawCircle(
                    brush = rimBrush,
                    radius = (radius - neoRimWidth - innerRimWidth * 0.25f).coerceAtLeast(1f),
                    center = center,
                    style = Stroke(width = innerRimWidth)
                )

                // 9. Viền xung quanh màu đậm sắc nét tạo ranh giới nổi khối 3D rõ ràng
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = if (accentColor != null) {
                            arrayOf(
                                0.0f to accentColor.copy(alpha = 0.86f),
                                1.0f to accentColor
                            )
                        } else if (isDarkReaderPaper) {
                            arrayOf(
                                0.0f to Color(0xE0F1F5F9),
                                0.5f to Color(0xA094A3B8),
                                1.0f to Color(0xDCE2E8F0)
                            )
                        } else {
                            arrayOf(
                                0.0f to Color(0xC82C2620),
                                0.5f to Color(0xE01C1917),
                                1.0f to Color(0xF512100E)
                            )
                        },
                        startY = center.y - radius,
                        endY = center.y + radius
                    ),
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
                // 6. Viền mực đậm nổi khối bao ngoài đồng bộ phong cách giọt nước 3D toàn app
                val neoOuterStroke = 1.65.dp.toPx()
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0xC2E2E8F0) else Color(0xDC1C1917),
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
                // Nét viền đậm nổi khối bao ngoài nút kính
                val neoStroke = 1.5.dp.toPx()
                drawRoundRect(
                    color = if (accentColor != null) {
                        accentColor.copy(alpha = 0.88f)
                    } else if (isDarkReaderPaper) {
                        Color(0xBCE2E8F0)
                    } else {
                        Color(0xD41C1917)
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

/**
 * Thanh kéo tời nhanh nhiều trang trong 1 chương dạng viên thuốc nằm ngang trong suốt 3D:
 * - Chiều cao mặc định khớp đúng icon cài đặt (`48.dp`), nằm ngang hàng giữa màn hình phía dưới.
 * - Nút kéo dạng giọt nước lỏng 3D (Liquid Water Droplet) co giãn đàn hồi theo vận tốc kéo.
 * - BẮT BUỘC ấn giữ (`~220ms`) rồi mới kéo tời trang; chạm nhanh bất kỳ điểm nào trên thanh sẽ
 *   KHÔNG nhảy trang để tránh chạm nhầm khi đang đọc sách.
 */
@Composable
fun ReaderLiquidPageScrubberPill(
    currentPage: Int,
    totalPages: Int,
    isDarkReaderPaper: Boolean,
    onScrubToPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    accentColor: Color = Color(0xFFFF8A2B),
    onScrubFinished: (Int) -> Unit = {}
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCurrent = currentPage.coerceIn(0, safeTotal - 1)
    val haptic = LocalHapticFeedback.current

    var isTouchHeld by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var scrubDisplayPage by remember { mutableIntStateOf(safeCurrent) }
    var dragStretchSignal by remember { mutableFloatStateOf(0f) }
    var holdHintNonce by remember { mutableIntStateOf(0) }
    var showHoldHint by remember { mutableStateOf(false) }

    val latestCurrentPage by rememberUpdatedState(safeCurrent)
    val latestOnScrubToPage by rememberUpdatedState(onScrubToPage)
    val latestOnScrubFinished by rememberUpdatedState(onScrubFinished)

    LaunchedEffect(holdHintNonce) {
        if (holdHintNonce > 0) {
            showHoldHint = true
            delay(1300L)
            showHoldHint = false
        }
    }

    val idleFraction = if (safeTotal <= 1) 0f else safeCurrent.toFloat() / (safeTotal - 1).toFloat()
    val visualFraction by animateFloatAsState(
        targetValue = if (isScrubbing) scrubFraction else idleFraction,
        animationSpec = if (isScrubbing) {
            spring(dampingRatio = 0.88f, stiffness = 1200f)
        } else {
            spring(dampingRatio = 0.78f, stiffness = 420f)
        },
        label = "scrubber_fraction"
    )
    val armedProgress by animateFloatAsState(
        targetValue = if (isScrubbing) 1f else if (isTouchHeld) 0.30f else 0f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 480f),
        label = "scrubber_armed_progress"
    )
    val liquidStretchX by animateFloatAsState(
        targetValue = if (isScrubbing) {
            1.14f + (abs(dragStretchSignal) * 0.18f).coerceAtMost(0.22f)
        } else if (isTouchHeld) {
            1.06f
        } else {
            1f
        },
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
        label = "scrubber_droplet_scale_x"
    )
    val liquidStretchY by animateFloatAsState(
        targetValue = if (isScrubbing) {
            1.08f - (abs(dragStretchSignal) * 0.14f).coerceAtMost(0.16f)
        } else if (isTouchHeld) {
            0.96f
        } else {
            1f
        },
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
        label = "scrubber_droplet_scale_y"
    )

    val displayPage = if (isScrubbing) scrubDisplayPage else safeCurrent
    val counterTint = if (isDarkReaderPaper) Color(0xFFE7E2D8) else Color(0xFF2B2118)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        // Bong bóng thông báo trang đang tời (hoặc nhắc giữ nhẹ khi chạm nhanh) nổi phía trên viên thuốc
        AnimatedVisibility(
            visible = isScrubbing || showHoldHint,
            enter = fadeIn(tween(130)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f)
            ),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.90f, animationSpec = tween(140))
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ReaderTranslucentGlassPillContainer(
                    isDarkReaderPaper = isDarkReaderPaper,
                    cornerRadius = 18.dp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = if (isScrubbing) {
                            "Trang ${displayPage + 1} / $safeTotal"
                        } else {
                            "Giữ giọt nước để tời trang"
                        },
                        fontSize = if (isScrubbing) 12.5.sp else 11.sp,
                        fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isScrubbing) {
                            if (isDarkReaderPaper) Color(0xFFFFB26B) else Color(0xFF8C450A)
                        } else {
                            counterTint.copy(alpha = 0.88f)
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.height(7.dp))
            }
        }

        // Thân viên thuốc ngang thanh mảnh (2/3 chiều cao icon cài đặt = 32.dp)
        // Đặt trong vùng chạm chuẩn tối thiểu 48.dp căn giữa dọc để vừa ngang tâm icon cài đặt vừa dễ ấn giữ kéo
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 148.dp, max = 252.dp)
                .height(height.coerceAtLeast(48.dp))
                .testTag("reader_chapter_page_scrubber")
                .semantics {
                    contentDescription = "Thanh tời nhanh trang trong chương, trang ${displayPage + 1} trên $safeTotal. Ấn giữ và kéo giọt nước để tời trang."
                }
                .pointerInput(safeTotal) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        if (safeTotal <= 1) {
                            return@awaitEachGesture
                        }

                        val downPos = down.position
                        val slop = viewConfiguration.touchSlop
                        val holdThresholdMs = 220L
                        isTouchHeld = true
                        var releasedEarly = false
                        var movedPastSlopBeforeArm = false

                        // Bước 1: Chờ ấn giữ ổn định 220ms. Nếu chạm nhanh hoặc lướt ngang vội -> hủy (KHÔNG nhảy trang!)
                        val earlyAbort = withTimeoutOrNull(holdThresholdMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    releasedEarly = true
                                    break
                                }
                                val dist = hypot(
                                    (change.position.x - downPos.x).toDouble(),
                                    (change.position.y - downPos.y).toDouble()
                                ).toFloat()
                                if (dist > slop) {
                                    movedPastSlopBeforeArm = true
                                    break
                                }
                                change.consume()
                            }
                        }

                        if (earlyAbort != null || releasedEarly || movedPastSlopBeforeArm) {
                            isTouchHeld = false
                            if (releasedEarly && !movedPastSlopBeforeArm) {
                                holdHintNonce++
                            }
                            return@awaitEachGesture
                        }

                        // Bước 2: Đã giữ đủ lâu -> Mở khóa tời trang tại đúng vị trí hiện tại (tuyệt đối không nhảy tới điểm chạm!)
                        val maxIdx = (safeTotal - 1).coerceAtLeast(1)
                        val thumbPadPx = (height.toPx() * 0.48f).coerceAtLeast(14.dp.toPx())
                        val trackTravelPx = (size.width - thumbPadPx * 2f).coerceAtLeast(1f)
                        var liveFraction = latestCurrentPage.coerceIn(0, maxIdx).toFloat() / maxIdx.toFloat()
                        var lastDispatchedPage = latestCurrentPage.coerceIn(0, maxIdx)
                        var lastHapticTimeMs = 0L

                        showHoldHint = false
                        isScrubbing = true
                        scrubFraction = liveFraction
                        scrubDisplayPage = lastDispatchedPage
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                        // Bước 3: Kéo ngang tương đối mượt mà để tời nhanh nhiều trang trong chương
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    break
                                }
                                val dx = change.positionChange().x
                                change.consume()
                                if (dx != 0f) {
                                    liveFraction = (liveFraction + dx / trackTravelPx).coerceIn(0f, 1f)
                                    scrubFraction = liveFraction
                                    dragStretchSignal = (dx / 16f).coerceIn(-1f, 1f)
                                    val targetPage = (liveFraction * maxIdx).roundToInt().coerceIn(0, maxIdx)
                                    if (targetPage != lastDispatchedPage) {
                                        lastDispatchedPage = targetPage
                                        scrubDisplayPage = targetPage
                                        latestOnScrubToPage(targetPage)
                                        val now = System.currentTimeMillis()
                                        if (now - lastHapticTimeMs >= 26L) {
                                            lastHapticTimeMs = now
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                } else {
                                    dragStretchSignal *= 0.68f
                                }
                            }
                        } finally {
                            isScrubbing = false
                            isTouchHeld = false
                            dragStretchSignal = 0f
                            latestOnScrubFinished(lastDispatchedPage)
                        }
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
            ) {
                val pillRadius = size.height / 2f
                val pillCorner = CornerRadius(pillRadius, pillRadius)

                // 1. Bóng đổ nổi khối 3D phía dưới viên thuốc (đồng bộ phong cách ReaderWaterDropletButton)
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x66000000) else Color(0x341C1917),
                    topLeft = Offset(1.5.dp.toPx(), 4.dp.toPx()),
                    size = size,
                    cornerRadius = pillCorner
                )
                drawRoundRect(
                    color = if (isDarkReaderPaper) Color(0x38000000) else Color(0x20332415),
                    topLeft = Offset(0f, 2.dp.toPx()),
                    size = size,
                    cornerRadius = pillCorner
                )

                // 2. Thân kính trong suốt hình viên thuốc (nhìn xuyên qua thấy nền giấy)
                val pillGlassBrush = if (isDarkReaderPaper) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x3EFFFFFF),
                            0.20f to Color(0x461B1D26),
                            0.74f to Color(0x3812141B),
                            1.0f to Color(0x46292D38)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x66FFFFFF),
                            0.24f to Color(0x2CFFFDF8),
                            0.74f to Color(0x20FAF6EE),
                            1.0f to Color(0x4AFFFFFF)
                        )
                    )
                }
                drawRoundRect(
                    brush = pillGlassBrush,
                    size = size,
                    cornerRadius = pillCorner
                )

                // 3. Dải bóng thủy tinh mỏng ở mép trên viên thuốc
                val sheenInset = 2.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDarkReaderPaper) 0.24f else 0.56f),
                            Color.Transparent
                        ),
                        startY = sheenInset,
                        endY = size.height * 0.45f
                    ),
                    topLeft = Offset(sheenInset, sheenInset),
                    size = Size(
                        (size.width - sheenInset * 2f).coerceAtLeast(1f),
                        size.height * 0.43f
                    ),
                    cornerRadius = CornerRadius(
                        (pillRadius - sheenInset).coerceAtLeast(1f),
                        (pillRadius - sheenInset).coerceAtLeast(1f)
                    )
                )

                // 4. Rãnh trượt thủy tinh thanh mảnh nằm chính giữa chiều dọc viên thuốc
                val trackPadPx = (size.height * 0.48f).coerceAtLeast(14.dp.toPx())
                val trackStartX = trackPadPx
                val trackEndX = (size.width - trackPadPx).coerceAtLeast(trackStartX + 1f)
                val trackCenterY = size.height / 2f
                val trackStrokeWidth = (size.height * 0.125f).coerceIn(3.dp.toPx(), 4.5.dp.toPx())

                // Rãnh nền chìm nhẹ
                drawLine(
                    color = if (isDarkReaderPaper) Color(0x46FFFFFF) else Color(0x2623190F),
                    start = Offset(trackStartX, trackCenterY),
                    end = Offset(trackEndX, trackCenterY),
                    strokeWidth = trackStrokeWidth,
                    cap = StrokeCap.Round
                )

                val thumbX = trackStartX + (trackEndX - trackStartX) * visualFraction.coerceIn(0f, 1f)

                // Dòng chảy tiến trình lỏng từ đầu rãnh tới tâm giọt nước
                if (thumbX > trackStartX + 1f) {
                    val activeTrackBrush = Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (isDarkReaderPaper) 0.52f else 0.44f),
                            accentColor.copy(alpha = if (isScrubbing) 0.94f else 0.72f)
                        ),
                        startX = trackStartX,
                        endX = thumbX
                    )
                    drawLine(
                        brush = activeTrackBrush,
                        start = Offset(trackStartX, trackCenterY),
                        end = Offset(thumbX, trackCenterY),
                        strokeWidth = trackStrokeWidth,
                        cap = StrokeCap.Round
                    )
                }

                // 5. Viền kính vát sáng bên trong & viền mực đậm bao ngoài viên thuốc
                val innerStroke = 1.4.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.54f else 0.92f),
                            0.52f to Color.White.copy(alpha = if (isDarkReaderPaper) 0.20f else 0.30f),
                            1.0f to if (isDarkReaderPaper) Color(0x56000000) else Color(0x3C382716)
                        )
                    ),
                    topLeft = Offset(innerStroke / 2f, innerStroke / 2f),
                    size = Size(size.width - innerStroke, size.height - innerStroke),
                    cornerRadius = CornerRadius(pillRadius - innerStroke / 2f, pillRadius - innerStroke / 2f),
                    style = Stroke(width = innerStroke)
                )
                val outerStroke = 1.65.dp.toPx()
                drawRoundRect(
                    color = when {
                        isScrubbing -> accentColor.copy(alpha = 0.92f)
                        isDarkReaderPaper -> Color(0xCCE2E8F0)
                        else -> Color(0xE01C1917)
                    },
                    topLeft = Offset(outerStroke / 2f, outerStroke / 2f),
                    size = Size(size.width - outerStroke, size.height - outerStroke),
                    cornerRadius = CornerRadius(pillRadius - outerStroke / 2f, pillRadius - outerStroke / 2f),
                    style = Stroke(width = outerStroke)
                )

                // 6. NÚT KÉO GIỌT NƯỚC LỎNG 3D (Liquid Water Droplet Thumb) co giãn đàn hồi
                val baseDropletRadius = (size.height * 0.34f).coerceIn(9.5.dp.toPx(), 14.5.dp.toPx())
                val dropletCenter = Offset(thumbX, trackCenterY)

                // Vầng hào quang tụ sáng mềm khi đã ấn giữ kích hoạt tời trang
                if (armedProgress > 0.02f) {
                    val haloRadius = baseDropletRadius * (1.42f + armedProgress * 0.28f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.34f * armedProgress),
                                accentColor.copy(alpha = 0.12f * armedProgress),
                                Color.Transparent
                            ),
                            center = dropletCenter,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = dropletCenter
                    )
                }

                scale(
                    scaleX = liquidStretchX,
                    scaleY = liquidStretchY,
                    pivot = dropletCenter
                ) {
                    val r = baseDropletRadius

                    // 6a. Bóng đổ nổi khối của giọt nước trên nền rãnh kính
                    drawCircle(
                        color = if (isDarkReaderPaper) Color(0x66000000) else Color(0x361C1917),
                        radius = r,
                        center = Offset(dropletCenter.x + 1.2.dp.toPx(), dropletCenter.y + 2.4.dp.toPx())
                    )

                    // 6b. Điểm tụ sáng caustic khúc xạ phía dưới-phải giọt nước
                    val causticCenter = Offset(dropletCenter.x + r * 0.20f, dropletCenter.y + r * 0.42f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                (if (isScrubbing) accentColor else Color.White).copy(
                                    alpha = if (isDarkReaderPaper) 0.40f else 0.72f
                                ),
                                Color.Transparent
                            ),
                            center = causticCenter,
                            radius = r * 0.62f
                        ),
                        radius = r * 0.62f,
                        center = causticCenter
                    )

                    // 6c. Thân giọt nước trong suốt (tâm cực trong, tụ khối ánh sáng ở viền cầu)
                    val dropBodyBrush = if (isDarkReaderPaper) {
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0x16FFFFFF),
                                0.56f to Color(0x361E2433),
                                0.84f to (if (isScrubbing) accentColor else Color(0xFFC8E3FF)).copy(alpha = 0.46f),
                                1.0f to Color.White.copy(alpha = 0.64f)
                            ),
                            center = Offset(dropletCenter.x - r * 0.14f, dropletCenter.y - r * 0.16f),
                            radius = r * 1.12f
                        )
                    } else {
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0x28FFFFFF),
                                0.52f to Color(0x38FFFDF7),
                                0.82f to (if (isScrubbing) accentColor else Color(0xFF9CD4FF)).copy(alpha = 0.36f),
                                1.0f to Color.White.copy(alpha = 0.86f)
                            ),
                            center = Offset(dropletCenter.x - r * 0.16f, dropletCenter.y - r * 0.18f),
                            radius = r * 1.12f
                        )
                    }
                    drawCircle(
                        brush = dropBodyBrush,
                        radius = r,
                        center = dropletCenter
                    )

                    // 6d. Đốm lóe sáng specular đặc trưng phía trên-trái của giọt nước lỏng
                    val glossCenter = Offset(dropletCenter.x - r * 0.30f, dropletCenter.y - r * 0.34f)
                    rotate(degrees = -26f, pivot = glossCenter) {
                        val ovalW = r * 0.62f
                        val ovalH = r * 0.30f
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDarkReaderPaper) 0.86f else 0.98f),
                                    Color.White.copy(alpha = if (isDarkReaderPaper) 0.28f else 0.42f),
                                    Color.Transparent
                                ),
                                center = glossCenter,
                                radius = ovalW * 0.62f
                            ),
                            topLeft = Offset(glossCenter.x - ovalW / 2f, glossCenter.y - ovalH / 2f),
                            size = Size(ovalW, ovalH)
                        )
                    }

                    // 6e. Chấm lóe phụ bên mép trái tạo độ bóng lỏng tự nhiên
                    drawCircle(
                        color = Color.White.copy(alpha = if (isDarkReaderPaper) 0.72f else 0.94f),
                        radius = r * 0.085f,
                        center = Offset(dropletCenter.x - r * 0.48f, dropletCenter.y - r * 0.06f)
                    )

                    // 6f. Viền sáng Fresnel bên trong & viền ngoài sắc nét
                    val dropRimStroke = 1.4.dp.toPx()
                    drawCircle(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDarkReaderPaper) 0.82f else 0.98f),
                                (if (isScrubbing) accentColor else Color(0xFF1C1917)).copy(
                                    alpha = if (isScrubbing) 0.92f else if (isDarkReaderPaper) 0.56f else 0.82f
                                )
                            ),
                            startY = dropletCenter.y - r,
                            endY = dropletCenter.y + r
                        ),
                        radius = (r - dropRimStroke / 2f).coerceAtLeast(1f),
                        center = dropletCenter,
                        style = Stroke(width = dropRimStroke)
                    )
                }
            }

            // Nhãn trang gọn gàng nằm lệch về phía còn trống trong viên thuốc (không bị giọt nước che)
            if (!isScrubbing) {
                val showOnLeft = visualFraction > 0.52f
                Box(
                    contentAlignment = if (showOnLeft) Alignment.CenterStart else Alignment.CenterEnd,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = "${displayPage + 1}/$safeTotal",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = counterTint.copy(alpha = 0.68f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Popup nhỏ dạng viên thuốc kèm icon hạt đậu nhỏ ("Về chỗ đọc") hiển thị phía trên thanh kéo tời trang
 * khi đang nghe sách và người dùng đã lướt sang trang khác; bấm vào để nhảy ngay về đúng chỗ đang đọc.
 */
@Composable
fun ReaderReturnToReadingBeanPill(
    isDarkReaderPaper: Boolean,
    accentColor: Color = Color(0xFFFF8A1F),
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "return_to_reading_bean_scale"
    )
    val labelTint = if (isDarkReaderPaper) Color(0xFFF5F2EB) else Color(0xFF1F1914)
    val rippleTint = if (isDarkReaderPaper) Color.White else accentColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics { contentDescription = "Về chỗ đang đọc" }
            .testTag("reader_return_to_audio_position_pill")
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .drawBehind {
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    // Bóng mềm nhỏ dưới popup
                    drawRoundRect(
                        color = if (isDarkReaderPaper) Color(0x55000000) else Color(0x2821170C),
                        topLeft = Offset(0f, 2.5.dp.toPx()),
                        size = size,
                        cornerRadius = corner
                    )
                    // Nền kính trong suốt ấm gọn
                    drawRoundRect(
                        brush = if (isDarkReaderPaper) {
                            Brush.verticalGradient(
                                listOf(Color(0xD8272932), Color(0xCC191B22))
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(Color(0xEBFFFDF8), Color(0xDDF4ECE0))
                            )
                        },
                        size = size,
                        cornerRadius = corner
                    )
                    // Viền nổi sắc nét
                    val strokePx = 1.2.dp.toPx()
                    drawRoundRect(
                        color = accentColor.copy(alpha = if (isDarkReaderPaper) 0.72f else 0.78f),
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = corner,
                        style = Stroke(width = strokePx)
                    )
                }
                .clip(RoundedCornerShape(50))
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = rippleTint),
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                )
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            // Icon hạt đậu nhỏ xinh (vẽ vector sắc nét)
            Canvas(modifier = Modifier.size(12.dp)) {
                val w = size.width
                val h = size.height
                val beanPath = Path().apply {
                    moveTo(w * 0.62f, h * 0.14f)
                    cubicTo(
                        w * 0.96f, h * 0.14f,
                        w * 0.98f, h * 0.64f,
                        w * 0.68f, h * 0.86f
                    )
                    cubicTo(
                        w * 0.36f, h * 1.02f,
                        w * 0.04f, h * 0.82f,
                        w * 0.12f, h * 0.48f
                    )
                    cubicTo(
                        w * 0.18f, h * 0.24f,
                        w * 0.42f, h * 0.44f,
                        w * 0.46f, h * 0.34f
                    )
                    cubicTo(
                        w * 0.50f, h * 0.22f,
                        w * 0.46f, h * 0.14f,
                        w * 0.62f, h * 0.14f
                    )
                    close()
                }
                drawPath(
                    path = beanPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFFB457),
                            accentColor,
                            Color(0xFFD9640C)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                )
                drawPath(
                    path = beanPath,
                    color = if (isDarkReaderPaper) Color(0x88FFF6E5) else Color(0x993B1F0B),
                    style = Stroke(width = 0.85.dp.toPx())
                )
                // Đường rãnh & chấm sáng đặc trưng của hạt đậu nhỏ
                val creasePath = Path().apply {
                    moveTo(w * 0.36f, h * 0.66f)
                    cubicTo(
                        w * 0.50f, h * 0.62f,
                        w * 0.62f, h * 0.50f,
                        w * 0.66f, h * 0.36f
                    )
                }
                drawPath(
                    path = creasePath,
                    color = Color(0xAAFFF8EB),
                    style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.78f),
                    radius = w * 0.08f,
                    center = Offset(w * 0.70f, h * 0.28f)
                )
            }

            Text(
                text = "Về chỗ đọc",
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                color = labelTint,
                maxLines = 1
            )
        }
    }
}


