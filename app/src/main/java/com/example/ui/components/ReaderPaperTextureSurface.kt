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
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Giấy cổ chiều sâu 3D lưu đệm ImageBitmap & Mực in nổi #1A140E) ====================

enum class ReaderPaperTextureKind {
    DEPTH_ANTIQUE,
    ANTIQUE_CREASES,
    MULBERRY_SILK,
    FINE_GRAIN_LIGHT,
    FINE_GRAIN_DARK,
    CUSTOM_IMAGE
}

data class ReaderPaperPalette(
    val bgColor: Color,
    val inkColor: Color,
    val vignetteColor: Color,
    val isDark: Boolean,
    val hasProceduralGrain: Boolean = true,
    val midColor: Color = bgColor,
    val edgeColor: Color = bgColor,
    val cornerColor: Color = bgColor,
    val textureKind: ReaderPaperTextureKind = ReaderPaperTextureKind.FINE_GRAIN_LIGHT,
    val pageTextureAlpha: Float = 0.075f,
    val swatchTextureAlpha: Float = 0.145f,
    val edgeShadeAlpha: Float = 0.06f
)

/**
 * Quản lý bảng màu giấy đọc sách và bộ đệm `ImageBitmap` cho mẫu nền mặc định **"Giấy cổ chiều sâu"**:
 * - Vẽ 1 lần bằng Compose `Canvas` (`CanvasDrawScope`) với `Brush.radialGradient` từ trung tâm `#F3ECDC`
 *   lan ra viền và 4 góc `#DDD0B8` -> `#C7B693`, phủ hạt giấy siêu mịn, đốm xơ hữu cơ `#B5A27E`
 *   (`alpha = 0.04f..0.07f`) và các đường gân sợi giấy mảnh ngẫu nhiên.
 * - Lưu đệm duy nhất trong bộ nhớ để cuộn dọc và lật trang 3D đạt 60–120fps, không tốn RAM.
 */
object ReaderPaperTextureCache {

    val DeepEspressoInk = Color(0xFF14100B)
    val DeepBlackInk = DeepEspressoInk
    val DepthPaperCenter = Color(0xFFEBE2CC)
    val DepthPaperMid = Color(0xFFE4D8BE)
    val DepthPaperEdge = Color(0xFFD6C5A3)
    val DepthPaperCorner = Color(0xFFC2AD85)
    val FiberFleckBase = Color(0xFF9C845D)
    val ClassicSampleBg = DepthPaperCenter

    /**
     * Đổ bóng mềm sâu phía dưới-phải nét chữ tạo chiều sâu nổi rõ rệt như chữ lơ lửng
     * cách mặt giấy cổ một khoảng nhỏ, sắc nét và dịu mắt như trang sách in thủ công.
     */
    val LetterpressInkShadow = Shadow(
        color = Color(0x5222160A),
        offset = Offset(1.35f, 2.35f),
        blurRadius = 3.1f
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

    /**
     * Bộ đệm `ImageBitmap` lặp vân liền mạch (256×256px ~256 KB/mẫu) cho toàn bộ các chất liệu giấy đọc sách.
     * Dùng chung đồng bộ cho cả trang đọc (`PHẦN 2`) và nút xem trước nhỏ (`PHẦN 1` & `PHẦN 2`).
     */
    private val cachedPaperTiles = ConcurrentHashMap<ReaderPaperTextureKind, ImageBitmap>()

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
                    grainCount = 8600,
                    fleckCount = 260,
                    veinCount = 115,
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
                    grainCount = 1100,
                    fleckCount = 48,
                    veinCount = 24,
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

            // 1. Nền giấy cổ ngà vàng ấm có chiều sâu viền & 4 góc tự nhiên
            val center = Offset(w * 0.50f, h * 0.48f)
            val radialRadius = hypot(w * 0.60f, h * 0.60f).coerceAtLeast(1f)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to DepthPaperCenter,
                        0.45f to DepthPaperMid,
                        0.76f to DepthPaperEdge,
                        1.00f to DepthPaperCorner
                    ),
                    center = center,
                    radius = radialRadius
                )
            )

            // 1b. Mảng loang ố vàng tự nhiên & vùng sáng/tối không đều giống giấy in cổ lâu năm
            val cloudCount = (fleckCount / 4).coerceAtLeast(18)
            val stainCloudWarm = Color(0xFF9E8153)
            val stainCloudDeep = Color(0xFF7D6137)
            val bleachedCloud = Color(0xFFFFF8E8)
            repeat(cloudCount) { idx ->
                val cx = rng.nextFloat() * w
                val cy = rng.nextFloat() * h
                val radius = (minOf(w, h) * (0.09f + rng.nextFloat() * 0.22f)).coerceAtLeast(18f)
                val isLight = (idx % 3 == 0)
                val cloudColor = when {
                    isLight -> bleachedCloud.copy(alpha = 0.08f + rng.nextFloat() * 0.08f)
                    idx % 2 == 0 -> stainCloudWarm.copy(alpha = 0.065f + rng.nextFloat() * 0.065f)
                    else -> stainCloudDeep.copy(alpha = 0.050f + rng.nextFloat() * 0.055f)
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to cloudColor,
                            0.55f to cloudColor.copy(alpha = cloudColor.alpha * 0.45f),
                            1.0f to Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset(cx, cy)
                )
            }

            // 1c. Chiều sâu gáy/mép giấy hai bên trái phải và trên dưới
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x289B8157),
                        0.09f to Color(0x0B9B8157),
                        0.50f to Color.Transparent,
                        0.91f to Color(0x0B9B8157),
                        1.00f to Color(0x249B8157)
                    )
                )
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x209B8157),
                        0.08f to Color.Transparent,
                        0.91f to Color.Transparent,
                        1.00f to Color(0x24957A4F)
                    )
                )
            )

            // 2. Lớp hạt giấy mịn sần (matte paper tooth) phủ đều khắp mặt trang
            val warmLightGrain = Color(0xFFFFFCF2)
            val warmDarkGrain = Color(0xFF7B6340)
            repeat(grainCount) { idx ->
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val radius = 0.55f + rng.nextFloat() * 1.05f
                val isLightSpeck = (idx and 1) == 0
                val alpha = if (isLightSpeck) {
                    0.055f + rng.nextFloat() * 0.065f
                } else {
                    0.048f + rng.nextFloat() * 0.068f
                }
                drawCircle(
                    color = (if (isLightSpeck) warmLightGrain else warmDarkGrain).copy(alpha = alpha),
                    radius = radius,
                    center = Offset(x, y)
                )
            }

            // 3. Các đốm ố cũ (foxing spots) & chấm sạn nâu li ti rõ tự nhiên trên mặt giấy
            val foxingBase = Color(0xFF8C6B3D)
            val gritDark = Color(0xFF5A4020)
            repeat(fleckCount) { idx ->
                val cx = rng.nextFloat() * w
                val cy = rng.nextFloat() * h
                val rx = 4f + rng.nextFloat() * 22f
                val ry = rx * (0.45f + rng.nextFloat() * 0.80f)
                val alpha = 0.060f + rng.nextFloat() * 0.065f
                drawOval(
                    color = foxingBase.copy(alpha = alpha),
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
                if (rng.nextFloat() < 0.55f) {
                    val speckR = 0.8f + rng.nextFloat() * 1.6f
                    drawCircle(
                        color = gritDark.copy(alpha = 0.10f + rng.nextFloat() * 0.12f),
                        radius = speckR,
                        center = Offset(
                            cx + (rng.nextFloat() - 0.5f) * rx * 0.6f,
                            cy + (rng.nextFloat() - 0.5f) * ry * 0.6f
                        )
                    )
                }
                if (idx % 2 == 0) {
                    // Chấm sạn giấy rời rạc rất chân thật
                    drawCircle(
                        color = gritDark.copy(alpha = 0.09f + rng.nextFloat() * 0.13f),
                        radius = 0.7f + rng.nextFloat() * 1.1f,
                        center = Offset(rng.nextFloat() * w, rng.nextFloat() * h)
                    )
                }
            }

            // 4. Vết xước mảnh, sợi giấy cũ và vết nhăn gấp mờ nổi rõ như trang giấy cổ thật
            val scratchDark = Color(0xFF6A4E2A)
            val scratchLight = Color(0xFFFFFAEC)
            repeat(veinCount) { idx ->
                val startX = rng.nextFloat() * w
                val startY = rng.nextFloat() * h
                val angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
                val length = if (idx % 4 == 0) 36f + rng.nextFloat() * 95f else 14f + rng.nextFloat() * 48f
                val endX = startX + cos(angle) * length
                val endY = startY + sin(angle) * length
                val bend = (rng.nextFloat() - 0.5f) * length * 0.42f
                val ctrlX = (startX + endX) * 0.5f - sin(angle) * bend
                val ctrlY = (startY + endY) * 0.5f + cos(angle) * bend

                val scratchPath = Path().apply {
                    moveTo(startX, startY)
                    quadraticTo(ctrlX, ctrlY, endX, endY)
                }
                val highlightPath = Path().apply {
                    moveTo(startX + 0.9f, startY + 0.9f)
                    quadraticTo(ctrlX + 0.9f, ctrlY + 0.9f, endX + 0.9f, endY + 0.9f)
                }
                val alpha = 0.095f + rng.nextFloat() * 0.095f
                val strokeW = 0.65f + rng.nextFloat() * 0.85f
                // Đường bắt sáng mảnh song song tạo rãnh vết xước 3D trên thớ giấy
                drawPath(
                    path = highlightPath,
                    color = scratchLight.copy(alpha = alpha * 1.15f),
                    style = Stroke(width = strokeW * 0.9f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = scratchPath,
                    color = scratchDark.copy(alpha = alpha),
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

    fun peekPaperTileBitmap(theme: ReaderPaperTheme): ImageBitmap? {
        val kind = resolvePalette(theme).textureKind
        return cachedPaperTiles[kind]
    }

    /**
     * Trả về mẫu vân giấy liền mạch `ImageBitmap` (256×256px) đã lưu đệm theo từng chất liệu giấy.
     * Được phủ lên nền màu giấy qua `ImageShader(TileMode.Repeated)` với độ mờ `0.06f..0.09f`.
     */
    suspend fun getOrCreatePaperTileBitmap(theme: ReaderPaperTheme): ImageBitmap? {
        val kind = resolvePalette(theme).textureKind
        if (kind == ReaderPaperTextureKind.DEPTH_ANTIQUE || kind == ReaderPaperTextureKind.CUSTOM_IMAGE) {
            return null
        }
        cachedPaperTiles[kind]?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedPaperTiles[kind] ?: synchronized(this@ReaderPaperTextureCache) {
                cachedPaperTiles[kind] ?: renderSeamlessPaperTileBitmap(kind).also {
                    cachedPaperTiles[kind] = it
                }
            }
        }
    }

    private fun renderSeamlessPaperTileBitmap(kind: ReaderPaperTextureKind): ImageBitmap {
        val tileSize = 256
        val tileF = tileSize.toFloat()
        val imageBitmap = ImageBitmap(tileSize, tileSize)
        val composeCanvas = ComposeCanvas(imageBitmap)
        val drawScope = CanvasDrawScope()

        drawScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(tileF, tileF)
        ) {
            when (kind) {
                ReaderPaperTextureKind.ANTIQUE_CREASES -> drawAntiqueCreasesTile(tileF)
                ReaderPaperTextureKind.MULBERRY_SILK -> drawMulberrySilkTile(tileF)
                ReaderPaperTextureKind.FINE_GRAIN_LIGHT -> drawFineGrainLightTile(tileF)
                ReaderPaperTextureKind.FINE_GRAIN_DARK -> drawFineGrainDarkTile(tileF)
                else -> Unit
            }
        }
        return imageBitmap
    }

    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWrapped(
        tileSize: Float,
        x: Float,
        y: Float,
        margin: Float,
        drawAt: (ox: Float, oy: Float) -> Unit
    ) {
        val xOffsets = buildList {
            add(0f)
            if (x - margin < 0f) add(tileSize)
            if (x + margin > tileSize) add(-tileSize)
        }
        val yOffsets = buildList {
            add(0f)
            if (y - margin < 0f) add(tileSize)
            if (y + margin > tileSize) add(-tileSize)
        }
        for (dx in xOffsets) {
            for (dy in yOffsets) {
                drawAt(x + dx, y + dy)
            }
        }
    }

    /**
     * Chất liệu giấy cổ cho **Giấy cũ, Sách cổ, Kem cổ, Sách tuổi**:
     * - Đốm ố nhẹ (foxing spots)
     * - Vết sạn nhỏ li ti (chấm nâu đất không đều)
     * - Vết nhăn / gấp giấy mảnh (đường gấp khúc mờ kèm viền bắt sáng mảnh)
     * - Hạt giấy nhám nền tự nhiên
     */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAntiqueCreasesTile(tileF: Float) {
        val rng = Random(20261211L)

        // 1. Đốm ố nhẹ tự nhiên (organic foxing patches)
        val stainBase = Color(0xFF7D5C31)
        val stainDeep = Color(0xFF634521)
        repeat(24) {
            val cx = rng.nextFloat() * tileF
            val cy = rng.nextFloat() * tileF
            val rx = 10f + rng.nextFloat() * 26f
            val ry = rx * (0.55f + rng.nextFloat() * 0.70f)
            val a = 0.28f + rng.nextFloat() * 0.34f
            drawWrapped(tileF, cx, cy, maxOf(rx, ry) + 2f) { ox, oy ->
                drawOval(
                    color = stainBase.copy(alpha = a),
                    topLeft = Offset(ox - rx, oy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
                if (rng.nextFloat() < 0.48f) {
                    val irx = rx * 0.42f
                    val iry = ry * 0.42f
                    drawOval(
                        color = stainDeep.copy(alpha = a * 0.72f),
                        topLeft = Offset(ox - irx, oy - iry),
                        size = Size(irx * 2f, iry * 2f)
                    )
                }
            }
        }

        // 2. Hạt giấy nền mịn (base matte paper tooth)
        val lightTooth = Color(0xFFFFFBF0)
        val darkTooth = Color(0xFF6E5330)
        repeat(1500) { idx ->
            val x = rng.nextFloat() * tileF
            val y = rng.nextFloat() * tileF
            val r = 0.55f + rng.nextFloat() * 0.85f
            val isLight = (idx and 1) == 0
            val a = if (isLight) 0.40f + rng.nextFloat() * 0.32f else 0.42f + rng.nextFloat() * 0.38f
            drawCircle(
                color = (if (isLight) lightTooth else darkTooth).copy(alpha = a),
                radius = r,
                center = Offset(x, y)
            )
        }

        // 3. Vết sạn nhỏ li ti (chấm nâu đất không đều của bột giấy thô)
        val gritColors = arrayOf(
            Color(0xFF3E2813),
            Color(0xFF54391C),
            Color(0xFF694926),
            Color(0xFF2F1D0C)
        )
        repeat(260) { idx ->
            val x = rng.nextFloat() * tileF
            val y = rng.nextFloat() * tileF
            val rx = 0.75f + rng.nextFloat() * 1.45f
            val ry = rx * (0.55f + rng.nextFloat() * 0.85f)
            val col = gritColors[idx % gritColors.size].copy(alpha = 0.65f + rng.nextFloat() * 0.35f)
            drawWrapped(tileF, x, y, maxOf(rx, ry) + 1f) { ox, oy ->
                drawOval(
                    color = col,
                    topLeft = Offset(ox - rx, oy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
            }
        }

        // 4. Vết nhăn / gấp giấy mảnh (đường gấp khúc mờ + viền sáng cạnh mép gấp)
        val creaseShadow = Color(0xFF473018)
        val creaseHighlight = Color(0xFFFFFAEE)
        repeat(13) {
            val startX = rng.nextFloat() * tileF
            val startY = rng.nextFloat() * tileF
            var angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
            val segments = 4 + rng.nextInt(4)
            val pts = ArrayList<Offset>(segments + 1)
            var curX = startX
            var curY = startY
            pts.add(Offset(curX, curY))
            var maxReach = 0f
            repeat(segments) {
                val segLen = 9f + rng.nextFloat() * 16f
                angle += (rng.nextFloat() - 0.5f) * 0.85f
                curX += cos(angle) * segLen
                curY += sin(angle) * segLen
                pts.add(Offset(curX, curY))
                maxReach = maxOf(maxReach, hypot(curX - startX, curY - startY))
            }

            val shadowAlpha = 0.60f + rng.nextFloat() * 0.35f
            val strokeWidth = 0.85f + rng.nextFloat() * 0.55f
            drawWrapped(tileF, startX, startY, maxReach + 4f) { ox, oy ->
                val dx = ox - startX
                val dy = oy - startY
                val shadowPath = Path().apply {
                    moveTo(pts[0].x + dx, pts[0].y + dy)
                    for (i in 1 until pts.size) {
                        lineTo(pts[i].x + dx, pts[i].y + dy)
                    }
                }
                val lightPath = Path().apply {
                    moveTo(pts[0].x + dx + 1.1f, pts[0].y + dy + 1.1f)
                    for (i in 1 until pts.size) {
                        lineTo(pts[i].x + dx + 1.1f, pts[i].y + dy + 1.1f)
                    }
                }
                drawPath(
                    path = lightPath,
                    color = creaseHighlight.copy(alpha = shadowAlpha * 0.65f),
                    style = Stroke(width = strokeWidth * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = shadowPath,
                    color = creaseShadow.copy(alpha = shadowAlpha),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }

    /**
     * Chất liệu giấy **Dâu tằm**:
     * - Hạt giấy nhám mịn (handmade matte tooth)
     * - Sợi tơ dâu tằm uốn cong mảnh đan xen nhiều lớp (tơ vỏ nâu sáng + tơ trắng ngà)
     */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMulberrySilkTile(tileF: Float) {
        val rng = Random(20261217L)

        // 1. Hạt giấy nhám mịn phủ đều mặt giấy trắng ngà
        val brightGrain = Color(0xFFFFFFFF)
        val warmGrain = Color(0xFF8C7A5C)
        repeat(1900) { idx ->
            val x = rng.nextFloat() * tileF
            val y = rng.nextFloat() * tileF
            val r = 0.5f + rng.nextFloat() * 0.85f
            val isLight = (idx and 1) == 0
            val a = if (isLight) 0.45f + rng.nextFloat() * 0.35f else 0.38f + rng.nextFloat() * 0.36f
            drawCircle(
                color = (if (isLight) brightGrain else warmGrain).copy(alpha = a),
                radius = r,
                center = Offset(x, y)
            )
        }

        // 2. Sợi tơ dâu tằm uốn cong mảnh đan xen (intertwining curved silk strands)
        val fiberPalette = arrayOf(
            Color(0xFF7D6949),
            Color(0xFF9C8765),
            Color(0xFF6B583B),
            Color(0xFFB39F7B),
            Color(0xFFFFFFFF)
        )
        repeat(82) { idx ->
            val sx = rng.nextFloat() * tileF
            val sy = rng.nextFloat() * tileF
            val angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
            val len = 18f + rng.nextFloat() * 44f
            val ex = sx + cos(angle) * len
            val ey = sy + sin(angle) * len

            val perpX = -sin(angle)
            val perpY = cos(angle)
            val bend1 = (rng.nextFloat() - 0.5f) * len * 0.65f
            val bend2 = (rng.nextFloat() - 0.5f) * len * 0.65f
            val c1x = sx + (ex - sx) * 0.33f + perpX * bend1
            val c1y = sy + (ey - sy) * 0.33f + perpY * bend1
            val c2x = sx + (ex - sx) * 0.67f + perpX * bend2
            val c2y = sy + (ey - sy) * 0.67f + perpY * bend2

            val isWhiteSheen = (idx % 5 == 4)
            val strokeColor = fiberPalette[idx % fiberPalette.size].copy(
                alpha = if (isWhiteSheen) 0.72f + rng.nextFloat() * 0.25f else 0.58f + rng.nextFloat() * 0.38f
            )
            val strokeW = if (isWhiteSheen) {
                0.85f + rng.nextFloat() * 0.75f
            } else {
                0.65f + rng.nextFloat() * 0.85f
            }
            val reach = len + maxOf(kotlin.math.abs(bend1), kotlin.math.abs(bend2)) + 3f

            drawWrapped(tileF, sx, sy, reach) { ox, oy ->
                val dx = ox - sx
                val dy = oy - sy
                val fiberPath = Path().apply {
                    moveTo(ox, oy)
                    cubicTo(c1x + dx, c1y + dy, c2x + dx, c2y + dy, ex + dx, ey + dy)
                }
                drawPath(
                    path = fiberPath,
                    color = strokeColor,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }
    }

    /**
     * Chất liệu giấy **hạt mịn (fine grain)** cho **Cổ điển, Vàng ấm, Ngà sáng, Ngả vàng**:
     * - Mật độ hạt giấy mịn đều tự nhiên, sáng/tối xen kẽ tạo bề mặt giấy in sách cao cấp.
     */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFineGrainLightTile(tileF: Float) {
        val rng = Random(20261223L)
        val lightSpeck = Color(0xFFFFFEF8)
        val darkSpeck = Color(0xFF5E4A2F)

        repeat(2800) { idx ->
            val x = rng.nextFloat() * tileF
            val y = rng.nextFloat() * tileF
            val r = 0.52f + rng.nextFloat() * 0.68f
            val isLight = (idx and 1) == 0
            val a = if (isLight) 0.50f + rng.nextFloat() * 0.36f else 0.46f + rng.nextFloat() * 0.42f
            drawCircle(
                color = (if (isLight) lightSpeck else darkSpeck).copy(alpha = a),
                radius = r,
                center = Offset(x, y)
            )
        }

        // Thêm các vết xước giấy mảnh, đốm ố nhẹ và xơ bột giấy ngắn tạo cảm giác giấy cổ thật
        val scratchDark = Color(0xFF614724)
        val scratchLight = Color(0xFFFFFAEE)
        repeat(16) {
            val cx = rng.nextFloat() * tileF
            val cy = rng.nextFloat() * tileF
            val rx = 12f + rng.nextFloat() * 24f
            val ry = rx * (0.55f + rng.nextFloat() * 0.7f)
            val stainAlpha = 0.22f + rng.nextFloat() * 0.26f
            drawWrapped(tileF, cx, cy, maxOf(rx, ry) + 2f) { ox, oy ->
                drawOval(
                    color = scratchDark.copy(alpha = stainAlpha),
                    topLeft = Offset(ox - rx, oy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
            }
        }
        repeat(42) {
            val sx = rng.nextFloat() * tileF
            val sy = rng.nextFloat() * tileF
            val angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
            val len = 10f + rng.nextFloat() * 28f
            val ex = sx + cos(angle) * len
            val ey = sy + sin(angle) * len
            val a = 0.42f + rng.nextFloat() * 0.36f
            drawWrapped(tileF, sx, sy, len + 3f) { ox, oy ->
                val dx = ex - sx
                val dy = ey - sy
                drawLine(
                    color = scratchLight.copy(alpha = a * 0.9f),
                    start = Offset(ox + 0.8f, oy + 0.8f),
                    end = Offset(ox + dx + 0.8f, oy + dy + 0.8f),
                    strokeWidth = 0.75f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = scratchDark.copy(alpha = a),
                    start = Offset(ox, oy),
                    end = Offset(ox + dx, oy + dy),
                    strokeWidth = 0.75f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    /**
     * Chất liệu hạt mịn mờ cho ô nền **Tối** (dịu mắt ban đêm, chống cảm giác màu đen phẳng).
     */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFineGrainDarkTile(tileF: Float) {
        val rng = Random(20261229L)
        val softLight = Color(0xFFE8E2D6)
        val deepShadow = Color(0xFF000000)

        repeat(2400) { idx ->
            val x = rng.nextFloat() * tileF
            val y = rng.nextFloat() * tileF
            val r = 0.50f + rng.nextFloat() * 0.68f
            val isLight = (idx % 3) == 0
            val a = if (isLight) 0.42f + rng.nextFloat() * 0.36f else 0.55f + rng.nextFloat() * 0.40f
            drawCircle(
                color = (if (isLight) softLight else deepShadow).copy(alpha = a),
                radius = r,
                center = Offset(x, y)
            )
        }
    }

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> ReaderPaperPalette(
            bgColor = DepthPaperCenter,      // #EBE2CC -> #D6C5A3 -> #C2AD85 Giấy cổ chiều sâu
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x3AC2AD85),
            isDark = false,
            hasProceduralGrain = true,
            midColor = DepthPaperMid,
            edgeColor = DepthPaperEdge,
            cornerColor = DepthPaperCorner,
            textureKind = ReaderPaperTextureKind.DEPTH_ANTIQUE,
            pageTextureAlpha = 0.24f,
            swatchTextureAlpha = 0.30f,
            edgeShadeAlpha = 0.16f
        )
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,      // #EBDDC0 Cổ điển (kem vàng ấm, gần như phẳng)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x14A89066),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFEADCBF),
            edgeColor = Color(0xFFE4D5B6),
            cornerColor = Color(0xFFDCCBA9),
            textureKind = ReaderPaperTextureKind.FINE_GRAIN_LIGHT,
            pageTextureAlpha = 0.07f,
            swatchTextureAlpha = 0.14f,
            edgeShadeAlpha = 0.04f
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,      // #E5D5B5 Vàng ấm
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x26B89E72),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE0CEA9),
            edgeColor = Color(0xFFD3BE94),
            cornerColor = Color(0xFFC4AC7E),
            textureKind = ReaderPaperTextureKind.FINE_GRAIN_LIGHT,
            pageTextureAlpha = 0.20f,
            swatchTextureAlpha = 0.27f,
            edgeShadeAlpha = 0.10f
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,      // #E8E2D2 Ngà sáng
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x20B8AD94),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE4DDD0),
            edgeColor = Color(0xFFD8D0BC),
            cornerColor = Color(0xFFCBC1A8),
            textureKind = ReaderPaperTextureKind.FINE_GRAIN_LIGHT,
            pageTextureAlpha = 0.16f,
            swatchTextureAlpha = 0.24f,
            edgeShadeAlpha = 0.08f
        )
        ReaderPaperTheme.DARK_NIGHT -> ReaderPaperPalette(
            bgColor = ReaderDarkPaper,       // Tối kèm hạt mịn mờ
            inkColor = ReaderDarkInk,
            vignetteColor = Color(0x28000000),
            isDark = true,
            hasProceduralGrain = true,
            midColor = Color(0xFF171614),
            edgeColor = Color(0xFF12110F),
            cornerColor = Color(0xFF0C0B0A),
            textureKind = ReaderPaperTextureKind.FINE_GRAIN_DARK,
            pageTextureAlpha = 0.10f,
            swatchTextureAlpha = 0.15f,
            edgeShadeAlpha = 0.0f
        )
        ReaderPaperTheme.VINTAGE_FLORAL -> ReaderPaperPalette(
            bgColor = Color(0xFFE3D7BF),     // Kem cổ (sạn + xước + nhăn + đốm ố rõ + viền sâu)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x32B29C76),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFDDD0B5),
            edgeColor = Color(0xFFCEBE9E),
            cornerColor = Color(0xFFBCAA85),
            textureKind = ReaderPaperTextureKind.ANTIQUE_CREASES,
            pageTextureAlpha = 0.25f,
            swatchTextureAlpha = 0.32f,
            edgeShadeAlpha = 0.15f
        )
        ReaderPaperTheme.OLD_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFE5D7BD),     // Giấy cũ (sạn + xước + nhăn + đốm ố rõ + viền sâu)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x36AE9368),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFDFCEB0),
            edgeColor = Color(0xFFD0BA94),
            cornerColor = Color(0xFFBEA479),
            textureKind = ReaderPaperTextureKind.ANTIQUE_CREASES,
            pageTextureAlpha = 0.27f,
            swatchTextureAlpha = 0.34f,
            edgeShadeAlpha = 0.16f
        )
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFECE3CE),     // Ngả vàng (vết xước mịn + đốm ố nhẹ + chuyển sắc tối 4 góc)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x24C2B088),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE7DCBF),
            edgeColor = Color(0xFFDCCEA9),
            cornerColor = Color(0xFFCEBD93),
            textureKind = ReaderPaperTextureKind.FINE_GRAIN_LIGHT,
            pageTextureAlpha = 0.20f,
            swatchTextureAlpha = 0.27f,
            edgeShadeAlpha = 0.10f
        )
        ReaderPaperTheme.AGED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFDDC494),     // Sách tuổi (sạn + xước + nhăn + đốm ố rõ + viền sâu)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x38A6854C),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFD5B983),
            edgeColor = Color(0xFFC4A368),
            cornerColor = Color(0xFFB08C4E),
            textureKind = ReaderPaperTextureKind.ANTIQUE_CREASES,
            pageTextureAlpha = 0.28f,
            swatchTextureAlpha = 0.35f,
            edgeShadeAlpha = 0.17f
        )
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFF5F0E4),     // Dâu tằm (nền trắng ngà + sợi tơ uốn cong đan xen + hạt nhám mịn)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x22C8BA9D),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFF1EADC),
            edgeColor = Color(0xFFE7DEC9),
            cornerColor = Color(0xFFDDD1B8),
            textureKind = ReaderPaperTextureKind.MULBERRY_SILK,
            pageTextureAlpha = 0.23f,
            swatchTextureAlpha = 0.30f,
            edgeShadeAlpha = 0.11f
        )
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> ReaderPaperPalette(
            bgColor = Color(0xFFE0C89E),     // Sách cổ (sạn + xước + nhăn + đốm ố rõ + viền sâu)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x3AA88550),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFD9BC8E),
            edgeColor = Color(0xFFC8A672),
            cornerColor = Color(0xFFB38F59),
            textureKind = ReaderPaperTextureKind.ANTIQUE_CREASES,
            pageTextureAlpha = 0.28f,
            swatchTextureAlpha = 0.35f,
            edgeShadeAlpha = 0.18f
        )
        ReaderPaperTheme.CUSTOM_IMAGE -> ReaderPaperPalette(
            bgColor = DepthPaperCenter,
            inkColor = DeepEspressoInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false,
            textureKind = ReaderPaperTextureKind.CUSTOM_IMAGE
        )
    }
}

/**
 * Lớp nền giấy đọc sách cho `PHẦN 2`:
 * - `CLASSIC_SAMPLE` ("Giấy cổ chiều sâu"): Hiển thị `ImageBitmap` vẽ sẵn bằng `Canvas` lưu đệm trong RAM.
 * - `CUSTOM_IMAGE`: Ảnh nền riêng từ thư viện máy kèm màng phủ dịu mắt.
 * - Toàn bộ các mẫu giấy còn lại (Giấy cũ, Sách cổ, Kem cổ, Sách tuổi, Dâu tằm, Cổ điển, Vàng ấm, Ngà sáng, Ngả vàng, Tối):
 *   Vẽ chuyển sắc chiều sâu 4 góc bằng `Canvas` + phủ `ImageBitmap` lặp vân chất liệu giấy thật (`alpha = 0.06f–0.09f`).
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
            else -> {
                PaperThemeTextureBackdrop(
                    theme = theme,
                    isSwatch = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/**
 * Vẽ chất liệu giấy thật bằng `Canvas` + `ImageBitmap` lặp vân (`TileMode.Repeated`) dùng đồng bộ
 * cho cả trang đọc toàn màn hình (`isSwatch = false`, `alpha = 0.06f–0.09f`) lẫn từng nút chọn nhỏ
 * trong bảng chọn nền ở `PHẦN 2` và `PHẦN 1` (`isSwatch = true`).
 */
@Composable
fun PaperThemeTextureBackdrop(
    theme: ReaderPaperTheme,
    isSwatch: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = remember(theme) { ReaderPaperTextureCache.resolvePalette(theme) }
    val tileBitmap by produceState<ImageBitmap?>(
        initialValue = ReaderPaperTextureCache.peekPaperTileBitmap(theme),
        key1 = theme
    ) {
        value = ReaderPaperTextureCache.getOrCreatePaperTileBitmap(theme)
    }
    val tileBrush = remember(tileBitmap) {
        tileBitmap?.let { bmp ->
            ShaderBrush(ImageShader(bmp, TileMode.Repeated, TileMode.Repeated))
        }
    }
    val overlayAlpha = if (isSwatch) palette.swatchTextureAlpha else palette.pageTextureAlpha

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1. Nền màu giấy + chuyển sắc tối nhẹ ở 4 góc tạo chiều sâu tự nhiên
        val radius = hypot(w * 0.58f, h * 0.58f).coerceAtLeast(1f)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to palette.bgColor,
                    0.48f to palette.midColor,
                    0.78f to palette.edgeColor,
                    1.00f to palette.cornerColor
                ),
                center = Offset(w * 0.50f, h * 0.48f),
                radius = radius
            )
        )

        // 2. Viền sẫm tạo chiều sâu gáy/cạnh trang cho nhóm giấy cổ & dâu tằm
        if (palette.edgeShadeAlpha > 0.001f) {
            val edgeTint = if (palette.isDark) Color.Black else Color(0xFF7D6238)
            val a = if (isSwatch) palette.edgeShadeAlpha * 1.15f else palette.edgeShadeAlpha
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to edgeTint.copy(alpha = a),
                        0.12f to edgeTint.copy(alpha = a * 0.25f),
                        0.50f to Color.Transparent,
                        0.88f to edgeTint.copy(alpha = a * 0.25f),
                        1.00f to edgeTint.copy(alpha = a)
                    )
                )
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to edgeTint.copy(alpha = a * 0.85f),
                        0.12f to Color.Transparent,
                        0.88f to Color.Transparent,
                        1.00f to edgeTint.copy(alpha = a * 0.95f)
                    )
                )
            )
        }

        // 3. Lớp vân giấy thật lặp liền mạch từ ImageBitmap đã lưu đệm (alpha 0.06f..0.09f trên trang đọc)
        if (tileBrush != null) {
            drawRect(
                brush = tileBrush,
                alpha = overlayAlpha
            )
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
