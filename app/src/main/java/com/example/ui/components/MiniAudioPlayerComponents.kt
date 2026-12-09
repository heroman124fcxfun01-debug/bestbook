package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.BookAudioPlaybackState
import com.example.ui.theme.IosBlue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Animated 3-bar Apple-style live equalizer icon shown right next to the Headphones icon
 * whenever audiobook narration is actively running in the background.
 */
@Composable
fun AnimatedAudioPlayingBars(
    color: Color = IosBlue,
    maxHeight: Dp = 13.dp,
    barWidth: Dp = 2.4.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "audio_playing_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar3"
    )

    Row(
        modifier = modifier.height(maxHeight),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(maxHeight * fraction)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

/**
 * Icon đĩa than (Vinyl LP) đang quay kết hợp bìa sách đang nghe, luôn cố định góc phải dưới cùng
 * với đường kính đúng bằng chiều cao thanh dock chính (60.dp).
 * Chạm trực tiếp vào đĩa than sẽ nhảy thẳng vào giao diện nghe trong màn hình đọc sách.
 */
@Composable
fun FloatingVinylAudioDisc(
    playbackState: BookAudioPlaybackState,
    coverPath: String?,
    onOpenAudioReaderClick: () -> Unit,
    modifier: Modifier = Modifier,
    discSize: Dp = 60.dp
) {
    FloatingVinylAudioDisc(
        isPlaying = playbackState.isPlaying,
        title = playbackState.bookTitle.ifBlank { "Đang nghe sách" },
        coverPath = coverPath,
        onClick = onOpenAudioReaderClick,
        modifier = modifier,
        discSize = discSize
    )
}

@Composable
fun FloatingVinylAudioDisc(
    isPlaying: Boolean,
    title: String,
    coverPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    discSize: Dp = 60.dp
) {
    val hardShadow = neoHardShadowColor()
    val inkBorder = neoInkBorderColor()

    // Giải mã ảnh bìa sách đang phát trên luồng IO
    var coverBitmap by remember(coverPath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(coverPath) {
        coverBitmap = if (!coverPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(coverPath)
                    if (file.exists()) {
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = 2
                        }
                        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                    } else {
                        null
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    // Quay đĩa than mượt mà liên tục (~33⅓ RPM) và dừng đúng góc hiện tại khi tạm dừng phát
    var rotationDegrees by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    rotationDegrees = (rotationDegrees + deltaSec * 48f) % 360f
                }
                lastNanos = frameNanos
            }
        }
    }

    // Góc kim đọc đĩa than (hạ lên rãnh đĩa khi đang phát, nhấc nhẹ ra ngoài khi tạm dừng)
    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -18f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "vinyl_tonearm_angle"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = 520f
        ),
        label = "vinyl_disc_press_scale"
    )

    val bookTitle = title.ifBlank { "Đang nghe sách" }
    val initialChar = remember(bookTitle) {
        bookTitle.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "S"
    }
    val fallbackLabelGradient = remember(bookTitle) {
        val palettes = listOf(
            listOf(Color(0xFFD9822B), Color(0xFF8C3B16)),
            listOf(Color(0xFF4F7DF3), Color(0xFF23429A)),
            listOf(Color(0xFF3E9C7B), Color(0xFF1F5D47)),
            listOf(Color(0xFF9C51B6), Color(0xFF53246A)),
            listOf(Color(0xFFC95B4A), Color(0xFF7B2820))
        )
        palettes[(bookTitle.hashCode() and 0x7fffffff) % palettes.size]
    }

    val coverDiameter = discSize * 0.56f
    val spindleDiameter = discSize * 0.145f

    Box(
        modifier = modifier
            .padding(end = 3.5.dp, bottom = 3.5.dp)
            .size(discSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .neoHardOffsetShadow(
                cornerRadius = 999.dp,
                offsetX = 3.5.dp,
                offsetY = 3.5.dp,
                shadowColor = hardShadow
            )
            .clip(CircleShape)
            .semantics {
                contentDescription = "Mở giao diện nghe sách: $bookTitle"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = Color(0xFFF5B82E)),
                role = Role.Button,
                onClick = onClick
            )
            .testTag("background_audio_vinyl_button"),
        contentAlignment = Alignment.Center
    ) {
        // 1. Thân đĩa than xoay liên tục (rãnh đĩa + ánh phản xạ + bìa sách ở tâm)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotationDegrees },
            contentAlignment = Alignment.Center
        ) {
            // Bề mặt đĩa than đen mun có rãnh đồng tâm & ánh khúc xạ chéo
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFF1D1D22),
                            0.55f to Color(0xFF111115),
                            0.84f to Color(0xFF1C1C22),
                            1.0f to Color(0xFF0A0A0D)
                        ),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )

                // Ánh bóng satin xoay chéo đặc trưng trên mặt đĩa nhựa vinyl
                drawCircle(
                    brush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = 0.16f),
                            0.16f to Color.Transparent,
                            0.46f to Color.Transparent,
                            0.56f to Color.White.copy(alpha = 0.14f),
                            0.65f to Color.Transparent,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    ),
                    radius = radius * 0.96f,
                    center = center
                )

                // Các vòng rãnh đĩa than đồng tâm
                val grooveRatios = floatArrayOf(0.92f, 0.85f, 0.78f, 0.71f, 0.64f)
                grooveRatios.forEachIndexed { idx, ratio ->
                    drawCircle(
                        color = if (idx % 2 == 0) {
                            Color.White.copy(alpha = 0.15f)
                        } else {
                            Color(0xFFF5B82E).copy(alpha = 0.10f)
                        },
                        radius = radius * ratio,
                        center = center,
                        style = Stroke(width = 0.85.dp.toPx())
                    )
                }
            }

            // Nhãn bìa sách hình tròn ở tâm đĩa than (quay cùng đĩa)
            Box(
                modifier = Modifier
                    .size(coverDiameter)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(fallbackLabelGradient))
                    .border(
                        width = 1.3.dp,
                        color = Color(0xFFEBC36B),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                val bmp = coverBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = initialChar,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFFFF8E7),
                        maxLines = 1
                    )
                }

                // Lỗ trục giữa đĩa than
                Box(
                    modifier = Modifier
                        .size(spindleDiameter)
                        .clip(CircleShape)
                        .background(Color(0xFF141418))
                        .border(1.3.dp, Color(0xFFE7DFD0), CircleShape)
                )
            }
        }

        // 2. Viền ngoài cố định + kim đọc đĩa than (Tonearm) ở góc trên phải
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Viền ngoài nổi khối (ánh vàng ấm khi đang phát)
            drawCircle(
                color = if (isPlaying) Color(0xFFF5B82E) else inkBorder,
                radius = radius - 0.9.dp.toPx(),
                center = center,
                style = Stroke(width = 1.8.dp.toPx())
            )

            // Kim đọc đĩa than mini xoay theo trạng thái phát/tạm dừng
            val pivot = Offset(size.width * 0.82f, size.height * 0.18f)
            rotate(degrees = tonearmAngle, pivot = pivot) {
                val elbow = Offset(size.width * 0.85f, size.height * 0.43f)
                val stylusTip = Offset(size.width * 0.72f, size.height * 0.54f)

                // Đổ bóng mềm cho cần kim
                drawLine(
                    color = Color.Black.copy(alpha = 0.45f),
                    start = pivot + Offset(0.8.dp.toPx(), 1.dp.toPx()),
                    end = elbow + Offset(0.8.dp.toPx(), 1.dp.toPx()),
                    strokeWidth = 2.1.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.Black.copy(alpha = 0.45f),
                    start = elbow + Offset(0.8.dp.toPx(), 1.dp.toPx()),
                    end = stylusTip + Offset(0.8.dp.toPx(), 1.dp.toPx()),
                    strokeWidth = 2.3.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Thân cần kim ánh bạc
                drawLine(
                    color = Color(0xFFECEAE4),
                    start = pivot,
                    end = elbow,
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Đầu kim chạm rãnh đĩa
                drawLine(
                    color = Color(0xFFF5B82E),
                    start = elbow,
                    end = stylusTip,
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Chốt xoay tonearm
                drawCircle(
                    color = Color(0xFFE7DFD0),
                    radius = 3.2.dp.toPx(),
                    center = pivot
                )
                drawCircle(
                    color = Color(0xFF18181B),
                    radius = 1.3.dp.toPx(),
                    center = pivot
                )
            }
        }
    }
}
