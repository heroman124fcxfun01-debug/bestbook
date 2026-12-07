package com.example.ui.components

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (11 chất liệu giấy khô thực tế lưu đệm ImageBitmap & Mực in mảnh sắc nét) ====================

enum class ReaderPaperTextureKind {
    /** Giấy cổ chiều sâu mẫu: bột giấy khô mịn loang mây ấm nhẹ tự nhiên, gân giấy rất mảnh hòa trong thớ giấy. */
    DEPTH_PARCHMENT_DRY,
    /** Sách giấy cũ ngoài đời thật: giấy in tiểu thuyết cổ có vân sọc ngang khuôn lưới (laid paper) + ố khô mịn + hạt bột gỗ li ti. */
    OLD_NOVEL_LAID,
    /** Kem cổ / Đá dăm matte: bề mặt hạt khoáng đá dăm khô nhám mịn + vết xước khô siêu mảnh kiểu đá mờ. */
    STONE_PEBBLE_MATTE,
    /** Sách tuổi: giấy sợi bông cổ đan chéo dệt thô + loang ố vàng đất ấm tự nhiên theo tuổi giấy. */
    AGED_COTTON_RAG,
    /** Giấy sách cổ: giấy da / giấy vellum khô loang vân mây đá cẩm thạch mịn màng + độ lì nhung nhẹ. */
    MARBLED_VELLUM,
    /** Sách dâu tằm / Giấy dó: nền ngà sáng + sợi tơ vỏ dó mờ mảnh uốn lượn nhẹ đan trong bột giấy khô. */
    MULBERRY_DO_PAPER,
    /** Giấy cổ điển / Kraft-Linen: vân dệt vải lanh vuông góc sắc nét khô ráo + đốm xơ rơm siêu nhỏ. */
    KRAFT_LINEN_WEAVE,
    /** Giấy vàng ấm: giấy cotton vỏ trứng mịn màng, hạt cực mịn dịu mắt đọc lâu. */
    EGGSHELL_COTTON,
    /** Sách ngả vàng: giấy in tiểu thuyết không tráng phủ (trade paperback) có hạt bột giấy khô đều + vân lô ép dọc nhẹ. */
    PAPERBACK_UNCOATED,
    /** Giấy ngà sáng: giấy in offset trắng ngà tự nhiên, hạt giấy khô rất mảnh để chống chói. */
    OFFSET_NATURAL_WHITE,
    /** Nền tối: mặt đá phiến than lì siêu mịn chống bệt dải màu OLED. */
    CHARCOAL_SLATE_DARK,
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
    val textureKind: ReaderPaperTextureKind = ReaderPaperTextureKind.EGGSHELL_COTTON,
    val pageTextureAlpha: Float = 1f,
    val swatchTextureAlpha: Float = 1f,
    val edgeShadeAlpha: Float = 0.08f
)

/**
 * Bộ máy sinh chất liệu giấy đọc sách khô thực tế ở mức từng điểm ảnh (`IntArray` -> `Bitmap` liền mạch 256×256px):
 * - Tuyệt đối không vẽ đốm tròn hay vệt loang ướt giống nước mưa; mọi mẫu giấy đều khô ráo, mịn lì như giấy ngoài đời thật.
 * - Mỗi mẫu trong 11 nền đọc sách có thuật toán cấu trúc bề mặt hoàn toàn khác biệt (giấy cổ loang mây mịn,
 *   giấy cũ khuôn lưới ngang, giấy xước đá dăm matte, giấy bông cổ, giấy vellum vân mây, giấy dó dâu tằm,
 *   giấy lanh kraft, giấy cotton vỏ trứng, giấy in tiểu thuyết, giấy offset ngà, đá phiến tối).
 * - Lưu đệm duy nhất trong bộ nhớ để cuộn dọc và lật trang đạt 60–120fps, hiển thị đồng bộ trên cả trang đọc & ô xem trước.
 */
object ReaderPaperTextureCache {

    val DeepEspressoInk = Color(0xFF2D2318)
    val DeepBlackInk = DeepEspressoInk
    val DepthPaperCenter = Color(0xFFE9E0C8)
    val DepthPaperMid = Color(0xFFE3D7BC)
    val DepthPaperEdge = Color(0xFFD8C9A8)
    val DepthPaperCorner = Color(0xFFC9B68F)
    val FiberFleckBase = Color(0xFF9E8762)
    val ClassicSampleBg = DepthPaperCenter

    /**
     * Bóng nổi siêu gọn và sắc nét phía dưới-phải nét chữ tạo chiều sâu chữ tách nhẹ khỏi mặt giấy
     * mà tuyệt đối KHÔNG tạo quầng mờ làm phình dày nét chữ mảnh (`wght = 200`).
     */
    val LetterpressInkShadow = Shadow(
        color = Color(0x2C24180C),
        offset = Offset(0.70f, 1.45f),
        blurRadius = 1.15f
    )

    @Volatile
    private var cachedCustomPath: String? = null

    @Volatile
    private var cachedCustomUpdatedAt: Long = -1L

    @Volatile
    private var cachedCustomFileStamp: Long = -1L

    @Volatile
    private var cachedCustomBitmap: ImageBitmap? = null

    /**
     * Bộ đệm `ImageBitmap` lặp vân liền mạch (256×256px ~256 KB/mẫu) cho cả 11 chất liệu giấy.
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

    suspend fun getOrCreateDepthAntiquePaperBitmap(): ImageBitmap {
        return getOrCreatePaperTileBitmap(ReaderPaperTheme.CLASSIC_SAMPLE)
            ?: renderSeamlessDryPaperTile(ReaderPaperTheme.CLASSIC_SAMPLE)
    }

    suspend fun getOrCreateDepthAntiqueSwatchBitmap(): ImageBitmap {
        return getOrCreateDepthAntiquePaperBitmap()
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
        if (kind == ReaderPaperTextureKind.CUSTOM_IMAGE) return null
        return cachedPaperTiles[kind]
    }

    suspend fun getOrCreatePaperTileBitmap(theme: ReaderPaperTheme): ImageBitmap? {
        val kind = resolvePalette(theme).textureKind
        if (kind == ReaderPaperTextureKind.CUSTOM_IMAGE) return null
        cachedPaperTiles[kind]?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedPaperTiles[kind] ?: synchronized(this@ReaderPaperTextureCache) {
                cachedPaperTiles[kind] ?: renderSeamlessDryPaperTile(theme).also {
                    cachedPaperTiles[kind] = it
                }
            }
        }
    }

    // ==================== BỘ SINH NHIỄU LIỀN MẠCH (SEAMLESS PERIODIC NOISE) ====================

    private fun hash2i(ix: Int, iy: Int, seed: Int): Float {
        var h = ix * 374761393 + iy * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF).toFloat() / 2147483647f)
    }

    private fun periodicValueNoise(
        u: Float,
        v: Float,
        period: Int,
        seed: Int
    ): Float {
        val fx = u * period
        val fy = v * period
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val tx = fx - x0
        val ty = fy - y0
        val sx = tx * tx * (3f - 2f * tx)
        val sy = ty * ty * (3f - 2f * ty)

        val ix0 = ((x0 % period) + period) % period
        val iy0 = ((y0 % period) + period) % period
        val ix1 = (ix0 + 1) % period
        val iy1 = (iy0 + 1) % period

        val n00 = hash2i(ix0, iy0, seed)
        val n10 = hash2i(ix1, iy0, seed)
        val n01 = hash2i(ix0, iy1, seed)
        val n11 = hash2i(ix1, iy1, seed)

        val nx0 = n00 + (n10 - n00) * sx
        val nx1 = n01 + (n11 - n01) * sx
        return nx0 + (nx1 - nx0) * sy
    }

    private fun periodicFbm(
        u: Float,
        v: Float,
        basePeriod: Int,
        octaves: Int,
        seed: Int
    ): Float {
        var sum = 0f
        var amp = 0.55f
        var norm = 0f
        var period = basePeriod
        var s = seed
        for (o in 0 until octaves) {
            sum += periodicValueNoise(u, v, period, s) * amp
            norm += amp
            amp *= 0.5f
            period *= 2
            s += 97
        }
        return if (norm > 0f) sum / norm else 0.5f
    }

    /**
     * Nhiễu hạt đá dăm Worley liền mạch (trả về khoảng cách cạnh/lõi hạt đá siêu nhỏ giúp tạo chất liệu đá dăm khô tự nhiên).
     */
    private fun periodicPebbleStone(
        u: Float,
        v: Float,
        cells: Int,
        seed: Int
    ): Float {
        val fx = u * cells
        val fy = v * cells
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        var d1 = 9f
        var d2 = 9f
        for (dy in -1..1) {
            for (dx in -1..1) {
                val ncx = cx + dx
                val ncy = cy + dy
                val px = ((ncx % cells) + cells) % cells
                val py = ((ncy % cells) + cells) % cells
                val jx = hash2i(px, py, seed)
                val jy = hash2i(px, py, seed + 53)
                val distX = (ncx + jx) - fx
                val distY = (ncy + jy) - fy
                val d = sqrt(distX * distX + distY * distY)
                if (d < d1) {
                    d2 = d1
                    d1 = d
                } else if (d < d2) {
                    d2 = d
                }
            }
        }
        val edge = (d2 - d1).coerceIn(0f, 1f)
        return (edge * 0.72f + (1f - min(d1, 1f)) * 0.28f)
    }

    private fun packPaperRgb(
        baseR: Int,
        baseG: Int,
        baseB: Int,
        deltaR: Float,
        deltaG: Float,
        deltaB: Float
    ): Int {
        val r = (baseR + deltaR).roundToInt().coerceIn(0, 255)
        val g = (baseG + deltaG).roundToInt().coerceIn(0, 255)
        val b = (baseB + deltaB).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Vẽ mẫu gạch vân giấy khô 256×256 liền mạch trực tiếp trên `IntArray` theo đúng loại giấy vật lý.
     * Thời gian tạo < 12ms/mẫu trên `Dispatchers.Default`, hoàn toàn khô ráo không có đốm tròn hay vệt mưa.
     */
    private fun renderSeamlessDryPaperTile(theme: ReaderPaperTheme): ImageBitmap {
        val palette = resolvePalette(theme)
        val size = 256
        val pixels = IntArray(size * size)
        val baseR = (palette.bgColor.red * 255f).roundToInt()
        val baseG = (palette.bgColor.green * 255f).roundToInt()
        val baseB = (palette.bgColor.blue * 255f).roundToInt()
        val invSize = 1f / size.toFloat()

        when (palette.textureKind) {
            ReaderPaperTextureKind.DEPTH_PARCHMENT_DRY -> {
                // Giấy cổ mẫu (giống ảnh tham chiếu): mây bột giấy ấm khô mịn + hạt giấy siêu mịn + gân giấy mảnh hòa dịu
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val cloud = periodicFbm(u, v, basePeriod = 4, octaves = 4, seed = 101) - 0.5f
                        val wU = u + cloud * 0.09f
                        val wV = v + (periodicValueNoise(u, v, 6, 137) - 0.5f) * 0.08f
                        val ridgeRaw = abs(periodicValueNoise(wU, wV, 12, 179) - 0.5f) * 2f
                        val dryVein = ((1f - ridgeRaw) * (1f - ridgeRaw) * (1f - ridgeRaw) - 0.12f)
                        val tooth = (hash2i(x, y, 211) - 0.5f) * 0.65f +
                            (periodicValueNoise(u, v, 64, 241) - 0.5f) * 0.55f
                        val d = cloud * 16f - dryVein * 8.5f + tooth * 7.5f
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, d * 0.94f, d * 0.98f, d * 1.12f)
                    }
                }
            }

            ReaderPaperTextureKind.OLD_NOVEL_LAID -> {
                // Giấy cũ ngoài đời thật: khuôn lưới giấy laid-paper sọc ngang rất tinh + vết ố khô đều + chấm bột gỗ 1px
                val twoPi = (2.0 * PI).toFloat()
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    val laidWire = sin(v * 32f * twoPi) * 0.55f + sin(v * 64f * twoPi + 0.7f) * 0.25f
                    val rowFiber = (periodicValueNoise(0.25f, v, 48, 307) - 0.5f)
                    for (x in 0 until size) {
                        val u = x * invSize
                        val ageCloud = periodicFbm(u, v, basePeriod = 3, octaves = 4, seed = 313) - 0.5f
                        val chainPos = (u * 4f) % 1f
                        val chainLine = if (chainPos < 0.014f || chainPos > 0.986f) -0.8f else 0f
                        val dryGrain = (hash2i(x, y, 353) - 0.5f) * 0.7f +
                            (periodicValueNoise(u, v, 48, 389) - 0.5f) * 0.5f
                        val pulpHash = hash2i(x, y, 401)
                        val woodPulpFleck = if (pulpHash > 0.992f) -15f * ((pulpHash - 0.992f) / 0.008f) else 0f

                        val lum = ageCloud * 20f + laidWire * 2.8f + rowFiber * 4.0f + chainLine * 3.0f +
                            dryGrain * 8.5f + woodPulpFleck
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.92f, lum * 0.98f, lum * 1.16f)
                    }
                }
            }

            ReaderPaperTextureKind.STONE_PEBBLE_MATTE -> {
                // Giấy xước xước như nền đá dăm khô matte: hạt đá dăm Worley + vân xước đá khô mịn + đốm khoáng phấn
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val pebbleFine = periodicPebbleStone(u, v, cells = 28, seed = 503) - 0.45f
                        val pebbleMicro = periodicPebbleStone(u, v, cells = 64, seed = 547) - 0.45f
                        val diagU = ((u * 0.85f + v * 0.52f) % 1f + 1f) % 1f
                        val diagV = ((v * 0.85f - u * 0.52f) % 1f + 1f) % 1f
                        val dryScratch = (periodicValueNoise(diagU, diagV, 40, 577) - 0.5f) * 0.6f +
                            (periodicValueNoise(diagV, diagU, 64, 599) - 0.5f) * 0.4f
                        val mineralSpeck = hash2i(x, y, 613)
                        val grit = when {
                            mineralSpeck > 0.972f -> -11.5f
                            mineralSpeck < 0.025f -> +8.5f
                            else -> (mineralSpeck - 0.5f) * 6.5f
                        }
                        val macroDry = (periodicFbm(u, v, 3, 3, 641) - 0.5f) * 10f
                        val lum = pebbleFine * 14f + pebbleMicro * 9.5f + dryScratch * 11f + grit + macroDry
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.96f, lum * 0.99f, lum * 1.06f)
                    }
                }
            }

            ReaderPaperTextureKind.AGED_COTTON_RAG -> {
                // Sách tuổi: giấy bông dệt thô cổ + vân ố vàng đất sâu mềm mại theo tuổi giấy
                val twoPi = (2.0 * PI).toFloat()
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    val weft = sin(v * 64f * twoPi) * 0.45f
                    for (x in 0 until size) {
                        val u = x * invSize
                        val warp = sin(u * 64f * twoPi + 0.5f) * 0.45f
                        val ragWeave = (warp + weft) * 2.6f
                        val patina = periodicFbm(u, v, basePeriod = 3, octaves = 4, seed = 701) - 0.5f
                        val foxNoise = periodicFbm(u, v, basePeriod = 7, octaves = 3, seed = 733)
                        val dryFoxing = if (foxNoise > 0.64f) -(foxNoise - 0.64f) * 28f else 0f
                        val micro = (hash2i(x, y, 757) - 0.5f) * 7.5f
                        val lum = patina * 21f + dryFoxing + ragWeave + micro
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.90f, lum * 1.00f, lum * 1.22f)
                    }
                }
            }

            ReaderPaperTextureKind.MARBLED_VELLUM -> {
                // Giấy sách cổ (vellum khô): mây loang hữu cơ uốn lượn mềm mượt + bề mặt da lì mịn màng
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val warpX = (periodicFbm(u, v, 3, 3, 809) - 0.5f) * 0.22f
                        val warpY = (periodicFbm(u, v, 3, 3, 827) - 0.5f) * 0.22f
                        val wu = ((u + warpX) % 1f + 1f) % 1f
                        val wv = ((v + warpY) % 1f + 1f) % 1f
                        val marble = periodicFbm(wu, wv, basePeriod = 4, octaves = 4, seed = 853) - 0.5f
                        val suede = (periodicValueNoise(u, v, 56, 877) - 0.5f) * 6.5f +
                            (hash2i(x, y, 887) - 0.5f) * 4.5f
                        val lum = marble * 24f + suede
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.92f, lum * 0.98f, lum * 1.15f)
                    }
                }
            }

            ReaderPaperTextureKind.MULBERRY_DO_PAPER -> {
                // Giấy dâu tằm / Giấy dó thủ công: bột giấy ngà sáng khô mịn + sợi tơ vỏ dó mỏng mờ đan xen tự nhiên
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val pulp = (periodicFbm(u, v, 4, 3, 911) - 0.5f) * 9f
                        val tooth = (hash2i(x, y, 929) - 0.5f) * 4.5f
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, pulp + tooth, pulp + tooth, (pulp + tooth) * 1.06f)
                    }
                }
                val fiberCount = 46
                for (i in 0 until fiberCount) {
                    val startX = hash2i(i, 1, 953) * size
                    val startY = hash2i(i, 2, 967) * size
                    val angle = hash2i(i, 3, 977) * (2f * PI.toFloat())
                    val length = 18f + hash2i(i, 4, 983) * 34f
                    val curve = (hash2i(i, 5, 991) - 0.5f) * 1.35f
                    val isLightSilk = (i % 3) != 0
                    val steps = (length * 1.6f).roundToInt().coerceAtLeast(18)
                    val invSteps = 1f / steps.toFloat()
                    for (s in 0..steps) {
                        val t = s * invSteps
                        val curAng = angle + sin(t * PI.toFloat()) * curve
                        val px = ((startX + cos(curAng) * length * t).roundToInt() % size + size) % size
                        val py = ((startY + sin(curAng) * length * t).roundToInt() % size + size) % size
                        val edgeFade = sin(t * PI.toFloat())
                        val idx = py * size + px
                        val c = pixels[idx]
                        val cr = (c ushr 16) and 0xFF
                        val cg = (c ushr 8) and 0xFF
                        val cb = c and 0xFF
                        val shift = if (isLightSilk) +7.5f * edgeFade else -11.0f * edgeFade
                        pixels[idx] = packPaperRgb(cr, cg, cb, shift * 0.92f, shift * 0.96f, shift * 1.12f)
                    }
                }
            }

            ReaderPaperTextureKind.KRAFT_LINEN_WEAVE -> {
                // Giấy cổ điển kraft/linen: vân dệt vải lanh 2 chiều khô ráo + đốm xơ rơm tự nhiên
                val twoPi = (2.0 * PI).toFloat()
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    val horizThread = sin(v * 84f * twoPi)
                    for (x in 0 until size) {
                        val u = x * invSize
                        val vertThread = sin(u * 84f * twoPi)
                        val weave = (horizThread * 0.55f + vertThread * 0.55f + (horizThread * vertThread) * 0.35f) * 3.6f
                        val kraftCloud = (periodicFbm(u, v, 4, 3, 1021) - 0.5f) * 12f
                        val h = hash2i(x, y, 1039)
                        val strawFleck = if (h > 0.988f) -13f else (h - 0.5f) * 6.5f
                        val lum = weave + kraftCloud + strawFleck
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.93f, lum * 0.99f, lum * 1.14f)
                    }
                }
            }

            ReaderPaperTextureKind.EGGSHELL_COTTON -> {
                // Giấy vàng ấm: bề mặt giấy cotton vỏ trứng êm mịn, hạt nhỏ đều rất dịu mắt
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val softCloud = (periodicFbm(u, v, 3, 3, 1103) - 0.5f) * 7.5f
                        val eggshell = (periodicValueNoise(u, v, 48, 1129) - 0.5f) * 5.2f +
                            (hash2i(x, y, 1151) - 0.5f) * 4.8f
                        val lum = softCloud + eggshell
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.96f, lum * 0.99f, lum * 1.07f)
                    }
                }
            }

            ReaderPaperTextureKind.PAPERBACK_UNCOATED -> {
                // Sách ngả vàng: giấy in tiểu thuyết không tráng phủ có hạt bột giấy khô đều + vân ép dọc rất nhẹ
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val calenderRoll = (periodicValueNoise(u, v * 0.25f, 36, 1201) - 0.5f) * 5.5f
                        val pulpGrain = (periodicValueNoise(u, v, 72, 1223) - 0.5f) * 6.5f +
                            (hash2i(x, y, 1249) - 0.5f) * 6.2f
                        val tone = (periodicFbm(u, v, 4, 3, 1277) - 0.5f) * 8.5f
                        val lum = calenderRoll + pulpGrain + tone
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum * 0.95f, lum * 0.98f, lum * 1.09f)
                    }
                }
            }

            ReaderPaperTextureKind.OFFSET_NATURAL_WHITE -> {
                // Giấy ngà sáng: giấy in offset trắng ngà khô ráo, hạt giấy mảnh tinh khiết
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val fineTooth = (periodicValueNoise(u, v, 64, 1301) - 0.5f) * 4.2f +
                            (hash2i(x, y, 1327) - 0.5f) * 4.4f
                        val subtleCloud = (periodicFbm(u, v, 3, 2, 1361) - 0.5f) * 4.5f
                        val lum = fineTooth + subtleCloud
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, lum, lum, lum * 1.04f)
                    }
                }
            }

            ReaderPaperTextureKind.CHARCOAL_SLATE_DARK -> {
                // Nền tối: đá phiến than lì siêu mịn chống dải màu trên màn hình OLED
                for (y in 0 until size) {
                    val v = y * invSize
                    val rowOff = y * size
                    for (x in 0 until size) {
                        val u = x * invSize
                        val slate = (periodicValueNoise(u, v, 48, 1409) - 0.5f) * 3.8f +
                            (hash2i(x, y, 1433) - 0.5f) * 4.2f
                        pixels[rowOff + x] = packPaperRgb(baseR, baseG, baseB, slate, slate, slate * 1.05f)
                    }
                }
            }

            ReaderPaperTextureKind.CUSTOM_IMAGE -> {
                pixels.fill((0xFF shl 24) or (baseR shl 16) or (baseG shl 8) or baseB)
            }
        }

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap.asImageBitmap()
    }

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> ReaderPaperPalette(
            bgColor = DepthPaperCenter,          // #E9E0C8 Giấy cổ khô mịn giống ảnh mẫu
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x28C4B087),
            isDark = false,
            hasProceduralGrain = true,
            midColor = DepthPaperMid,
            edgeColor = DepthPaperEdge,
            cornerColor = DepthPaperCorner,
            textureKind = ReaderPaperTextureKind.DEPTH_PARCHMENT_DRY,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.085f
        )
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,          // #D8C8A8 Giấy cổ điển (vân vải lanh kraft khô)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x24A89066),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFD2C19E),
            edgeColor = Color(0xFFC5B18B),
            cornerColor = Color(0xFFB7A077),
            textureKind = ReaderPaperTextureKind.KRAFT_LINEN_WEAVE,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.08f
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,          // #E5D5B5 Giấy vàng ấm (cotton vỏ trứng êm mịn)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x20B89E72),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE0CEA9),
            edgeColor = Color(0xFFD5C199),
            cornerColor = Color(0xFFC7B084),
            textureKind = ReaderPaperTextureKind.EGGSHELL_COTTON,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.065f
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,          // #E8E2D2 Giấy ngà sáng (offset tự nhiên hạt mịn)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x18B8AD94),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE5DFCE),
            edgeColor = Color(0xFFDCD5C2),
            cornerColor = Color(0xFFD0C7B0),
            textureKind = ReaderPaperTextureKind.OFFSET_NATURAL_WHITE,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.05f
        )
        ReaderPaperTheme.DARK_NIGHT -> ReaderPaperPalette(
            bgColor = ReaderDarkPaper,           // #141416 Đá phiến than lì OLED
            inkColor = ReaderDarkInk,
            vignetteColor = Color(0x22000000),
            isDark = true,
            hasProceduralGrain = true,
            midColor = Color(0xFF161514),
            edgeColor = Color(0xFF11100F),
            cornerColor = Color(0xFF0C0B0A),
            textureKind = ReaderPaperTextureKind.CHARCOAL_SLATE_DARK,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.0f
        )
        ReaderPaperTheme.VINTAGE_FLORAL -> ReaderPaperPalette(
            bgColor = Color(0xFFE2D8C4),         // Kem cổ / Nền đá dăm khô xước mịn matte
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x28AFA082),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFDDD1BA),
            edgeColor = Color(0xFFD0C2A5),
            cornerColor = Color(0xFFC0AF8E),
            textureKind = ReaderPaperTextureKind.STONE_PEBBLE_MATTE,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.085f
        )
        ReaderPaperTheme.OLD_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFE4D5B7),         // Sách giấy cũ (giấy khuôn lưới laid-paper ngoài đời thật)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x2EAE9368),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFDECDAC),
            edgeColor = Color(0xFFD0BA94),
            cornerColor = Color(0xFFC0A67C),
            textureKind = ReaderPaperTextureKind.OLD_NOVEL_LAID,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.11f
        )
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFECE2CA),         // Sách ngả vàng (giấy in tiểu thuyết không tráng phủ)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x20C2B088),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFE7DCBF),
            edgeColor = Color(0xFFDDCEAA),
            cornerColor = Color(0xFFD0BF96),
            textureKind = ReaderPaperTextureKind.PAPERBACK_UNCOATED,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.07f
        )
        ReaderPaperTheme.AGED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFD9BF8F),         // Sách tuổi (giấy bông cổ dệt chéo ố vàng đất sâu)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x32A6854C),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFD2B581),
            edgeColor = Color(0xFFC3A26A),
            cornerColor = Color(0xFFB18D52),
            textureKind = ReaderPaperTextureKind.AGED_COTTON_RAG,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.12f
        )
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFF4EFE2),         // Sách dâu tằm (giấy dó thủ công ngà sáng + sợi tơ mảnh)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x1EC8BA9D),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFF0E9DA),
            edgeColor = Color(0xFFE7DEC9),
            cornerColor = Color(0xFFDDD1B8),
            textureKind = ReaderPaperTextureKind.MULBERRY_DO_PAPER,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.065f
        )
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> ReaderPaperPalette(
            bgColor = Color(0xFFE0C99E),         // Giấy sách cổ (vellum khô loang vân mây mịn lì)
            inkColor = DeepEspressoInk,
            vignetteColor = Color(0x30A88550),
            isDark = false,
            hasProceduralGrain = true,
            midColor = Color(0xFFD9BF90),
            edgeColor = Color(0xFFC9AA77),
            cornerColor = Color(0xFFB7945F),
            textureKind = ReaderPaperTextureKind.MARBLED_VELLUM,
            pageTextureAlpha = 1f,
            swatchTextureAlpha = 1f,
            edgeShadeAlpha = 0.11f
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
 * - `CUSTOM_IMAGE`: Ảnh nền riêng từ thư viện máy kèm màng phủ dịu mắt.
 * - Toàn bộ 11 mẫu giấy (Giấy cổ chiều sâu, Giấy cũ, Đá dăm/Kem cổ, Sách tuổi, Sách cổ, Dâu tằm,
 *   Cổ điển, Vàng ấm, Ngả vàng, Ngà sáng, Tối): vẽ vân giấy khô thực tế liền mạch đã lưu đệm + chiều sâu viền góc nhẹ.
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
        if (theme == ReaderPaperTheme.CUSTOM_IMAGE) {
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
        } else {
            PaperThemeTextureBackdrop(
                theme = theme,
                isSwatch = false,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Vẽ chất liệu giấy khô thực tế bằng `ImageShader(TileMode.Repeated)` + chiều sâu tối nhẹ ở 4 góc,
 * dùng đồng bộ cho cả trang đọc toàn màn hình (`isSwatch = false`) lẫn từng nút xem trước nhỏ (`isSwatch = true`).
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

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1. Lớp chất liệu giấy khô thực tế lặp liền mạch theo đúng loại giấy
        if (tileBrush != null) {
            drawRect(brush = tileBrush)
        } else {
            drawRect(color = palette.bgColor)
        }

        // 2. Chuyển sắc tối nhẹ rất tự nhiên ở 4 góc tạo độ sâu trang sách in thật
        val radius = hypot(w * 0.62f, h * 0.62f).coerceAtLeast(1f)
        val cornerAlpha = if (palette.isDark) 0.24f else if (isSwatch) 0.22f else 0.26f
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.56f to Color.Transparent,
                    0.84f to palette.edgeColor.copy(alpha = cornerAlpha * 0.45f),
                    1.00f to palette.cornerColor.copy(alpha = cornerAlpha)
                ),
                center = Offset(w * 0.50f, h * 0.48f),
                radius = radius
            )
        )

        // 3. Bóng gáy / cạnh giấy siêu dịu giúp trang có chiều sâu nhưng không đóng khung gắt
        if (palette.edgeShadeAlpha > 0.001f) {
            val edgeTint = if (palette.isDark) Color.Black else Color(0xFF7B623B)
            val a = if (isSwatch) palette.edgeShadeAlpha * 1.1f else palette.edgeShadeAlpha
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to edgeTint.copy(alpha = a),
                        0.10f to edgeTint.copy(alpha = a * 0.20f),
                        0.50f to Color.Transparent,
                        0.90f to edgeTint.copy(alpha = a * 0.20f),
                        1.00f to edgeTint.copy(alpha = a)
                    )
                )
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to edgeTint.copy(alpha = a * 0.72f),
                        0.10f to Color.Transparent,
                        0.90f to Color.Transparent,
                        1.00f to edgeTint.copy(alpha = a * 0.85f)
                    )
                )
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
    PaperThemeTextureBackdrop(
        theme = ReaderPaperTheme.CLASSIC_SAMPLE,
        isSwatch = true,
        modifier = modifier
    )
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
