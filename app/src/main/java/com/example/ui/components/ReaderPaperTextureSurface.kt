package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.ReaderPaperTheme
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderWhitePaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Giấy cổ điển mẫu chuẩn, ảnh nền riêng & chữ đen sâu #0D0D0D) ====================

data class ReaderPaperPalette(
    val bgColor: Color,
    val inkColor: Color,
    val vignetteColor: Color,
    val isDark: Boolean,
    val hasProceduralGrain: Boolean = false
)

/**
 * Resolves reader paper palettes with crisp deep ink black (`#0D0D0D`) on all light themes,
 * plus the authentic antique warm cream paper (`#EAE0CC`) for `CLASSIC_SAMPLE` and custom images.
 */
object ReaderPaperTextureCache {

    val DeepBlackInk = Color(0xFF0D0D0D)
    val ClassicSampleBg = Color(0xFFEAE0CC)

    @Volatile
    private var cachedCustomPath: String? = null

    @Volatile
    private var cachedCustomBitmap: ImageBitmap? = null

    fun clearCustomBackgroundCache() {
        cachedCustomPath = null
        cachedCustomBitmap = null
    }

    suspend fun loadCustomBackgroundBitmap(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        if (cachedCustomPath == path && cachedCustomBitmap != null) {
            return cachedCustomBitmap
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists() || !file.isFile) return@runCatching null
                val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
                val imageBitmap = decoded.asImageBitmap()
                cachedCustomPath = path
                cachedCustomBitmap = imageBitmap
                imageBitmap
            }.getOrNull()
        }
    }

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> ReaderPaperPalette(
            bgColor = ClassicSampleBg,       // #EAE0CC Giấy cổ điển (Mẫu chuẩn)
            inkColor = DeepBlackInk,         // #0D0D0D
            vignetteColor = Color(0x30BFA87E),
            isDark = false,
            hasProceduralGrain = true
        )
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,      // #D8C8A8 Cổ điển
            inkColor = DeepBlackInk,         // #0D0D0D
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,      // #E5D5B5 Vàng ấm
            inkColor = DeepBlackInk,         // #0D0D0D
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,      // #E8E2D2 Ngà sáng
            inkColor = DeepBlackInk,         // #0D0D0D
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
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.OLD_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFE2D3B8),
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFECE3CE),
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.AGED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFD9BE8C),
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFF2EBDC),
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> ReaderPaperPalette(
            bgColor = Color(0xFFDDC397),
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.CUSTOM_IMAGE -> ReaderPaperPalette(
            bgColor = ClassicSampleBg,
            inkColor = DeepBlackInk,
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
    }
}

/**
 * Renders the reading page paper backdrop:
 * - `CLASSIC_SAMPLE`: Warm antique cream (`#EAE0CC`) blended softly with fine organic paper fibers
 *   (`img_paper_mulberry_book`) and a subtle warm edge vignette replicating classic printed books.
 * - `CUSTOM_IMAGE`: User-imported gallery photo with a subtle warm readability veil.
 * - All other themes: Pure uniform paper colors for crisp `#0D0D0D` ink contrast.
 */
@Composable
fun ReaderPaperBackgroundLayer(
    theme: ReaderPaperTheme,
    modifier: Modifier = Modifier,
    customImagePath: String? = null,
    @Suppress("UNUSED_PARAMETER") showVignette: Boolean = false
) {
    val palette = remember(theme) { ReaderPaperTextureCache.resolvePalette(theme) }
    val customBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = theme,
        key2 = customImagePath
    ) {
        value = if (theme == ReaderPaperTheme.CUSTOM_IMAGE) {
            ReaderPaperTextureCache.loadCustomBackgroundBitmap(customImagePath)
        } else {
            null
        }
    }

    Box(modifier = modifier.background(palette.bgColor)) {
        when (theme) {
            ReaderPaperTheme.CLASSIC_SAMPLE -> {
                // Fine organic mulberry paper fiber texture blended softly over #EAE0CC
                Image(
                    painter = painterResource(id = R.drawable.img_paper_mulberry_book),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.34f,
                    modifier = Modifier.fillMaxSize()
                )
                // Gentle antique cream edge aging vignette (never distracts from center text)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = maxOf(size.width, size.height) * 0.78f
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.62f to Color(0x0CCEB992),
                                1.0f to Color(0x36BCA47A)
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.48f),
                            radius = radius.coerceAtLeast(1f)
                        )
                    )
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
                    // Subtle warm readability veil so #0D0D0D ink remains easy on the eyes
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x1AF5EFE3))
                    )
                }
            }
            else -> Unit
        }
    }
}
