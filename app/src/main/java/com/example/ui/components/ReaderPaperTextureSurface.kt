package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LibraryManager
import com.example.data.ReaderPaperTheme
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosRed
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderWhitePaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Giấy cổ chiều sâu 3D lưu đệm ImageBitmap & Mực in nổi #1A140E) ====================

data class ReaderPaperPalette(
    val bgColor: Color,
    val inkColor: Color,
    val vignetteColor: Color,
    val isDark: Boolean,
    val hasProceduralGrain: Boolean = false
)

/**
 * Quản lý bảng màu giấy đọc sách và bộ đệm `ImageBitmap` cho mẫu nền mặc định **"Giấy cổ chiều sâu"**:
 * - Vẽ 1 lần bằng Compose `Canvas` (`CanvasDrawScope`) với `Brush.radialGradient` từ trung tâm `#F3ECDC`
 *   lan ra viền và 4 góc `#DDD0B8` -> `#C7B693`, phủ hạt giấy siêu mịn, đốm xơ hữu cơ `#B5A27E`
 *   (`alpha = 0.04f..0.07f`) và các đường gân sợi giấy mảnh ngẫu nhiên.
 * - Lưu đệm duy nhất trong bộ nhớ để cuộn dọc và lật trang 3D đạt 60–120fps, không tốn RAM.
 */
object ReaderPaperTextureCache {

    val DeepEspressoInk = Color(0xFF1A140E)
    val DeepBlackInk = DeepEspressoInk
    val DepthPaperCenter = Color(0xFFF3ECDC)
    val DepthPaperMid = Color(0xFFECE2CE)
    val DepthPaperEdge = Color(0xFFDDD0B8)
    val DepthPaperCorner = Color(0xFFC7B693)
    val FiberFleckBase = Color(0xFFB5A27E)
    val ClassicSampleBg = DepthPaperCenter

    /**
     * Đổ bóng sáng vi mô ngay dưới chân nét chữ tạo hiệu ứng chữ in nổi (letterpress) trên nền giấy có chiều sâu.
     */
    val LetterpressInkShadow = Shadow(
        color = Color(0x38FFFFFF),
        offset = Offset(0f, 1.2f),
        blurRadius = 0.6f
    )

    @Volatile
    private var cachedDepthPageBitmap: ImageBitmap? = null

    @Volatile
    private var cachedDepthSwatchBitmap: ImageBitmap? = null

    @Volatile
    private var cachedCustomPath: String? = null

    @Volatile
    private var cachedCustomUpdatedAt: Long = -1L

    @Volatile
    private var cachedCustomFileStamp: Long = -1L

    @Volatile
    private var cachedCustomBitmap: ImageBitmap? = null

    val CustomOverlayCreamBase = Color(0xFFF6EFE2)
    val CustomOverlayDarkBase = Color(0xFF12100E)

    fun clearCustomBackgroundCache() {
        cachedCustomPath = null
        cachedCustomUpdatedAt = -1L
        cachedCustomFileStamp = -1L
        cachedCustomBitmap = null
    }

    /**
     * Trả về ảnh nền "Giấy cổ chiều sâu" đã vẽ sẵn bằng Canvas (kích thước tối ưu 720×1280 ~3.5MB dùng chung mọi trang).
     */
    suspend fun getOrCreateDepthAntiquePaperBitmap(): ImageBitmap {
        cachedDepthPageBitmap?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedDepthPageBitmap ?: synchronized(this@ReaderPaperTextureCache) {
                cachedDepthPageBitmap ?: renderDepthAntiquePaperBitmap(
                    widthPx = 720,
                    heightPx = 1280,
                    grainCount = 7200,
                    fleckCount = 190,
                    veinCount = 46,
                    seed = 20261206L
                ).also { cachedDepthPageBitmap = it }
            }
        }
    }

    /**
     * Trả về ảnh thu nhỏ "Giấy cổ chiều sâu" dùng đồng bộ cho nút chọn nền ở menu `+` (PHẦN 2) và Cài đặt đọc sách (PHẦN 1).
     */
    suspend fun getOrCreateDepthAntiqueSwatchBitmap(): ImageBitmap {
        cachedDepthSwatchBitmap?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedDepthSwatchBitmap ?: synchronized(this@ReaderPaperTextureCache) {
                cachedDepthSwatchBitmap ?: renderDepthAntiquePaperBitmap(
                    widthPx = 360,
                    heightPx = 120,
                    grainCount = 900,
                    fleckCount = 34,
                    veinCount = 12,
                    seed = 20261209L
                ).also { cachedDepthSwatchBitmap = it }
            }
        }
    }

    private fun renderDepthAntiquePaperBitmap(
        widthPx: Int,
        heightPx: Int,
        grainCount: Int,
        fleckCount: Int,
        veinCount: Int,
        seed: Long
    ): ImageBitmap {
        val imageBitmap = ImageBitmap(widthPx, heightPx)
        val composeCanvas = ComposeCanvas(imageBitmap)
        val drawScope = CanvasDrawScope()
        val canvasSize = Size(widthPx.toFloat(), heightPx.toFloat())
        val rng = Random(seed)

        drawScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = canvasSize
        ) {
            val w = size.width
            val h = size.height

            // 1. Tạo chiều sâu 3D viền & 4 góc bằng Brush.radialGradient tỏa từ trung tâm kem ngà #F3ECDC
            //    lan dần ra cạnh #DDD0B8 tới 4 góc #C7B693
            val center = Offset(w * 0.50f, h * 0.47f)
            val radialRadius = hypot(w * 0.58f, h * 0.58f).coerceAtLeast(1f)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to DepthPaperCenter,
                        0.46f to DepthPaperMid,
                        0.76f to DepthPaperEdge,
                        1.00f to DepthPaperCorner
                    ),
                    center = center,
                    radius = radialRadius
                )
            )

            // 1b. Chiều sâu gáy/mép giấy rất nhẹ hai bên trái phải tạo cảm giác trang giấy cong tự nhiên
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x1AB09A74),
                        0.09f to Color(0x06B5A27E),
                        0.50f to Color.Transparent,
                        0.91f to Color(0x06B5A27E),
                        1.00f to Color(0x18B09A74)
                    )
                )
            )

            // 1c. Chiều sâu nhẹ ở mép trên & mép dưới trang
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x14B09A74),
                        0.08f to Color.Transparent,
                        0.91f to Color.Transparent,
                        1.00f to Color(0x18AA946E)
                    )
                )
            )

            // 2. Lớp hạt giấy siêu mịn (fine paper grain) phủ đều khắp mặt trang
            val warmLightGrain = Color(0xFFFFFDF7)
            val warmDarkGrain = Color(0xFF8C7754)
            repeat(grainCount) { idx ->
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val radius = 0.55f + rng.nextFloat() * 0.95f
                val isLightSpeck = (idx and 1) == 0
                val alpha = if (isLightSpeck) {
                    0.030f + rng.nextFloat() * 0.035f
                } else {
                    0.025f + rng.nextFloat() * 0.035f
                }
                drawCircle(
                    color = (if (isLightSpeck) warmLightGrain else warmDarkGrain).copy(alpha = alpha),
                    radius = radius,
                    center = Offset(x, y)
                )
            }

            // 3. Các đốm xơ giấy hữu cơ mờ (#B5A27E, alpha = 0.04f..0.07f) tạo chiều sâu vật liệu giấy cổ
            repeat(fleckCount) {
                val cx = rng.nextFloat() * w
                val cy = rng.nextFloat() * h
                val rx = 6f + rng.nextFloat() * 26f
                val ry = rx * (0.45f + rng.nextFloat() * 0.85f)
                val alpha = 0.040f + rng.nextFloat() * 0.030f // 0.04f .. 0.07f
                drawOval(
                    color = FiberFleckBase.copy(alpha = alpha),
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
                // Nhân xơ nhỏ bên trong một số đốm để bề mặt tự nhiên hơn
                if (rng.nextFloat() < 0.35f) {
                    val innerR = (rx * 0.28f).coerceAtLeast(1.8f)
                    drawCircle(
                        color = Color(0xFF9F8B66).copy(alpha = alpha * 0.85f),
                        radius = innerR,
                        center = Offset(cx + (rng.nextFloat() - 0.5f) * rx * 0.4f, cy + (rng.nextFloat() - 0.5f) * ry * 0.4f)
                    )
                }
            }

            // 4. Vài đường gân sợi giấy mảnh ngẫu nhiên (organic paper fiber veins)
            repeat(veinCount) {
                val startX = rng.nextFloat() * w
                val startY = rng.nextFloat() * h
                val angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
                val length = 14f + rng.nextFloat() * 44f
                val endX = startX + cos(angle) * length
                val endY = startY + sin(angle) * length
                val bend = (rng.nextFloat() - 0.5f) * length * 0.55f
                val ctrlX = (startX + endX) * 0.5f - sin(angle) * bend
                val ctrlY = (startY + endY) * 0.5f + cos(angle) * bend

                val veinPath = Path().apply {
                    moveTo(startX, startY)
                    quadraticTo(ctrlX, ctrlY, endX, endY)
                }
                val alpha = 0.042f + rng.nextFloat() * 0.028f // 0.042f .. 0.070f
                val strokeW = 0.65f + rng.nextFloat() * 0.70f
                drawPath(
                    path = veinPath,
                    color = FiberFleckBase.copy(alpha = alpha),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }

        return imageBitmap
    }

    suspend fun loadCustomBackgroundBitmap(
        path: String?,
        updatedAt: Long = 0L
    ): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists() || !file.isFile || file.length() <= 0L) return@runCatching null
                val fileStamp = file.lastModified() xor (file.length() shl 16)
                if (cachedCustomPath == path &&
                    cachedCustomUpdatedAt == updatedAt &&
                    cachedCustomFileStamp == fileStamp &&
                    cachedCustomBitmap != null
                ) {
                    return@runCatching cachedCustomBitmap
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxDim = LibraryManager.CUSTOM_READER_BG_MAX_PX
                var sampleSize = 1
                while ((bounds.outWidth / (sampleSize * 2)) >= maxDim ||
                    (bounds.outHeight / (sampleSize * 2)) >= maxDim
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                    ?: return@runCatching null
                val imageBitmap = decoded.asImageBitmap()
                cachedCustomPath = path
                cachedCustomUpdatedAt = updatedAt
                cachedCustomFileStamp = fileStamp
                cachedCustomBitmap = imageBitmap
                imageBitmap
            }.getOrNull()
        }
    }

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> ReaderPaperPalette(
            bgColor = DepthPaperCenter,      // #F3ECDC -> #DDD0B8 -> #C7B693 Giấy cổ chiều sâu
            inkColor = DeepEspressoInk,      // #1A140E
            vignetteColor = Color(0x36C7B693),
            isDark = false,
            hasProceduralGrain = true
        )
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,      // #D8C8A8 Cổ điển
            inkColor = DeepEspressoInk,      // #1A140E
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,      // #E5D5B5 Vàng ấm
            inkColor = DeepEspressoInk,      // #1A140E
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,      // #E8E2D2 Ngà sáng
            inkColor = DeepEspressoInk,      // #1A140E
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.DARK_NIGHT -> ReaderPaperPalette(
            bgColor = ReaderDarkPaper,
            inkColor = ReaderDarkInk,
            vignetteColor = Color.Transparent,
            isDark = true,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.VINTAGE_FLORAL -> ReaderPaperPalette(
            bgColor = Color(0xFFDFD2B8),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.OLD_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFE2D3B8),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFECE3CE),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.AGED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFD9BE8C),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFF2EBDC),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> ReaderPaperPalette(
            bgColor = Color(0xFFDDC397),
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.CUSTOM_IMAGE -> ReaderPaperPalette(
            bgColor = DepthPaperCenter,
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
    }
}

/**
 * Lớp nền giấy đọc sách cho `PHẦN 2`:
 * - `CLASSIC_SAMPLE` ("Giấy cổ chiều sâu"): Hiển thị `ImageBitmap` đã vẽ bằng `Canvas` và lưu đệm trong RAM
 *   (tỏa `Brush.radialGradient` `#F3ECDC` -> `#DDD0B8` -> `#C7B693`, hạt giấy siêu mịn, xơ giấy `#B5A27E` & gân sợi mảnh).
 * - `CUSTOM_IMAGE`: Ảnh nền riêng từ thư viện máy kèm màng làm dịu đọc chữ.
 * - Các nền khác: Màu giấy dịu mắt đồng nhất.
 */
@Composable
fun ReaderPaperBackgroundLayer(
    theme: ReaderPaperTheme,
    modifier: Modifier = Modifier,
    customImagePath: String? = null,
    customImageUpdatedAt: Long = 0L,
    customOverlayAlpha: Float = LibraryManager.DEFAULT_CUSTOM_BG_OVERLAY_ALPHA,
    customOverlayDark: Boolean = false,
    @Suppress("UNUSED_PARAMETER") showVignette: Boolean = false
) {
    val palette = remember(theme) { ReaderPaperTextureCache.resolvePalette(theme) }
    val depthPaperBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = theme
    ) {
        value = if (theme == ReaderPaperTheme.CLASSIC_SAMPLE) {
            ReaderPaperTextureCache.getOrCreateDepthAntiquePaperBitmap()
        } else {
            null
        }
    }
    val customBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = theme,
        key2 = customImagePath,
        key3 = customImageUpdatedAt
    ) {
        value = if (theme == ReaderPaperTheme.CUSTOM_IMAGE) {
            ReaderPaperTextureCache.loadCustomBackgroundBitmap(customImagePath, customImageUpdatedAt)
        } else {
            null
        }
    }

    val fallbackBg = if (theme == ReaderPaperTheme.CUSTOM_IMAGE && customOverlayDark) {
        ReaderDarkPaper
    } else {
        palette.bgColor
    }

    Box(modifier = modifier.background(fallbackBg)) {
        when (theme) {
            ReaderPaperTheme.CLASSIC_SAMPLE -> {
                val cachedBmp = depthPaperBitmap
                if (cachedBmp != null) {
                    Image(
                        bitmap = cachedBmp,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Khung hình đầu tiên tức thì trong lúc tạo bộ đệm ImageBitmap trên nền phụ
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = hypot(size.width * 0.58f, size.height * 0.58f).coerceAtLeast(1f)
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to ReaderPaperTextureCache.DepthPaperCenter,
                                    0.46f to ReaderPaperTextureCache.DepthPaperMid,
                                    0.76f to ReaderPaperTextureCache.DepthPaperEdge,
                                    1.00f to ReaderPaperTextureCache.DepthPaperCorner
                                ),
                                center = Offset(size.width * 0.50f, size.height * 0.47f),
                                radius = radius
                            )
                        )
                    }
                }
            }
            ReaderPaperTheme.CUSTOM_IMAGE -> {
                val bmp = customBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    val clampedAlpha = customOverlayAlpha.coerceIn(
                        LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
                        LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
                    )
                    if (clampedAlpha > 0.001f) {
                        val overlayTint = if (customOverlayDark) {
                            ReaderPaperTextureCache.CustomOverlayDarkBase
                        } else {
                            ReaderPaperTextureCache.CustomOverlayCreamBase
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(overlayTint.copy(alpha = clampedAlpha))
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}

/**
 * Mẫu nền thu nhỏ **"Giấy cổ chiều sâu"** dùng đồng bộ trong bảng *Cài đặt đọc sách* (`PHẦN 1`)
 * và menu `+` của màn hình đọc sách (`PHẦN 2`).
 */
@Composable
fun DepthAntiquePaperSwatchBackdrop(
    modifier: Modifier = Modifier
) {
    val swatchBitmap by produceState<ImageBitmap?>(initialValue = null) {
        value = ReaderPaperTextureCache.getOrCreateDepthAntiqueSwatchBitmap()
    }
    val bmp = swatchBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = modifier
        )
    } else {
        Canvas(modifier = modifier) {
            val radius = hypot(size.width * 0.58f, size.height * 0.58f).coerceAtLeast(1f)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to ReaderPaperTextureCache.DepthPaperCenter,
                        0.48f to ReaderPaperTextureCache.DepthPaperMid,
                        0.78f to ReaderPaperTextureCache.DepthPaperEdge,
                        1.00f to ReaderPaperTextureCache.DepthPaperCorner
                    ),
                    center = Offset(size.width * 0.50f, size.height * 0.48f),
                    radius = radius
                )
            )
        }
    }
}

/**
 * Cụm điều khiển **"Import ảnh nền"** dùng chung đồng bộ cho cả menu `+` (`PHẦN 2`)
 * và bảng **Cài đặt đọc sách** (`PHẦN 1`):
 * - Ảnh thu nhỏ xem trước (kèm lớp phủ màu kem/đen trực tiếp) — chạm để bật **"Ảnh nền tùy chỉnh"**.
 * - Nút **"Import ảnh nền"** & nút **"Xóa ảnh"**.
 * - Thanh trượt **"Độ phủ dịu mắt" (0% – 70%, mặc định 25%)** kèm chọn tông phủ **Kem** / **Đen** ngay bên dưới.
 */
@Composable
fun CustomReaderBackgroundControlPanel(
    paperTheme: ReaderPaperTheme,
    customImagePath: String?,
    customImageUpdatedAt: Long,
    overlayAlpha: Float,
    overlayDark: Boolean,
    accentColor: Color = IosBlue,
    trayBg: Color = neoSecondaryPaperColor(),
    borderCol: Color = neoInkBorderColor(),
    hardShadow: Color = neoHardShadowColor(),
    primaryInk: Color = MaterialTheme.colorScheme.onSurface,
    secondaryInk: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tagPrefix: String,
    onSelectCustomTheme: () -> Unit,
    onImportClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onOverlayAlphaChange: (Float) -> Unit,
    onOverlayDarkChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasCustomBg = !customImagePath.isNullOrBlank()
    val isCustomBgSelected = paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && hasCustomBg
    val previewBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = customImagePath,
        key2 = customImageUpdatedAt
    ) {
        value = if (hasCustomBg) {
            ReaderPaperTextureCache.loadCustomBackgroundBitmap(customImagePath, customImageUpdatedAt)
        } else {
            null
        }
    }

    val clampedAlpha = overlayAlpha.coerceIn(
        LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
        LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
    )
    val overlayPercent = (clampedAlpha * 100f).roundToInt()
    val overlayBase = if (overlayDark) {
        ReaderPaperTextureCache.CustomOverlayDarkBase
    } else {
        ReaderPaperTextureCache.CustomOverlayCreamBase
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 1. Thẻ xem trước Ảnh nền tùy chỉnh (chạm để kích hoạt ngay)
        if (hasCustomBg) {
            NeoBrutalistPressBox(
                onClick = onSelectCustomTheme,
                cornerRadius = 11.dp,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = if (isCustomBgSelected) 2.dp else 1.3.dp,
                containerColor = trayBg,
                borderColor = if (isCustomBgSelected) accentColor else borderCol,
                shadowColor = hardShadow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("${tagPrefix}_paper_theme_custom_image")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    // Ảnh thu nhỏ xem trước sắc nét + lớp phủ dịu mắt trực tiếp
                    Box(
                        modifier = Modifier
                            .size(width = 50.dp, height = 36.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (overlayDark) ReaderDarkPaper else ReaderPaperTextureCache.DepthPaperCenter)
                            .border(
                                width = 1.1.dp,
                                color = if (isCustomBgSelected) accentColor else borderCol.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(7.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "Ảnh thu nhỏ nền tùy chỉnh",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (clampedAlpha > 0.001f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(overlayBase.copy(alpha = clampedAlpha))
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = secondaryInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "Aa",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (overlayDark) ReaderDarkInk else ReaderPaperTextureCache.DeepEspressoInk
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ảnh nền tùy chỉnh",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCustomBgSelected) accentColor else primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isCustomBgSelected) "Đang áp dụng • Phủ $overlayPercent%" else "Chạm để dùng ảnh nền này",
                            fontSize = 9.5.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isCustomBgSelected) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(accentColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Đang dùng Ảnh nền tùy chỉnh",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Hàng nút "Import ảnh nền" + nút "Xóa ảnh"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeoBrutalistPressBox(
                onClick = onImportClick,
                cornerRadius = 10.dp,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = if (isCustomBgSelected) 1.7.dp else 1.3.dp,
                containerColor = if (isCustomBgSelected) accentColor else trayBg,
                borderColor = borderCol,
                shadowColor = hardShadow,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .testTag("${tagPrefix}_import_custom_bg_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Import ảnh nền",
                        tint = if (isCustomBgSelected) Color.White else accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Import ảnh nền",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCustomBgSelected) Color.White else primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasCustomBg) {
                NeoBrutalistPressBox(
                    onClick = onDeleteClick,
                    cornerRadius = 10.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.3.dp,
                    containerColor = trayBg,
                    borderColor = borderCol,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("${tagPrefix}_clear_custom_bg_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Xóa ảnh",
                            tint = IosRed,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Xóa ảnh",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosRed,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. Thanh trượt "Độ phủ dịu mắt" (0% - 70%, mặc định 25%) + chọn lớp phủ Kem / Đen
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(trayBg)
                .border(1.1.dp, borderCol.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Độ phủ dịu mắt",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk,
                        maxLines = 1
                    )
                    Text(
                        text = "$overlayPercent%",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor
                    )
                }

                // Chọn tông lớp phủ bán trong suốt: Kem (chữ đen nâu) hoặc Đen (chữ sáng dịu)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(borderCol.copy(alpha = 0.10f))
                        .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (!overlayDark) ReaderPaperTextureCache.DepthPaperCenter else Color.Transparent)
                            .clickable { onOverlayDarkChange(false) }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("${tagPrefix}_custom_bg_overlay_cream"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Kem",
                            fontSize = 9.5.sp,
                            fontWeight = if (!overlayDark) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (!overlayDark) ReaderPaperTextureCache.DeepEspressoInk else secondaryInk
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (overlayDark) Color(0xFF1F1D1A) else Color.Transparent)
                            .clickable { onOverlayDarkChange(true) }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("${tagPrefix}_custom_bg_overlay_dark"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Đen",
                            fontSize = 9.5.sp,
                            fontWeight = if (overlayDark) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (overlayDark) Color(0xFFF3ECDC) else secondaryInk
                        )
                    }
                }
            }

            Slider(
                value = clampedAlpha,
                onValueChange = { raw ->
                    onOverlayAlphaChange(
                        raw.coerceIn(
                            LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
                            LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
                        )
                    )
                },
                valueRange = LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA..LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .testTag("${tagPrefix}_custom_bg_overlay_slider"),
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = borderCol.copy(alpha = 0.22f)
                )
            )
        }
    }
}
