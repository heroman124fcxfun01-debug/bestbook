package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.ReaderPaperTheme
import com.example.ui.theme.ReaderBrownInk
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamInk
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderWhiteInk
import com.example.ui.theme.ReaderWhitePaper
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sin

data class ReaderPaperPalette(
    val bgColor: Color,
    val inkColor: Color,
    val vignetteColor: Color,
    val isDark: Boolean,
    val hasProceduralGrain: Boolean
)

/**
 * Generates deterministic, tileable natural paper fiber textures (192x192px) cached in memory
 * so all 3 textured paper reading themes render with organic anti-glare realism and zero jank.
 */
object ReaderPaperTextureCache {

    private val cache = ConcurrentHashMap<ReaderPaperTheme, ImageBitmap>()

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,      // #D8C8A8 Sepia Parchment
            inkColor = ReaderBrownInk,       // #3B3228
            vignetteColor = Color(0xFF4A3720),
            isDark = false,
            hasProceduralGrain = true
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,      // #E5D5B5 Warm Vintage
            inkColor = ReaderCreamInk,       // #3E362E
            vignetteColor = Color(0xFF56422A),
            isDark = false,
            hasProceduralGrain = true
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,      // #E8E2D2 Soft Ivory
            inkColor = ReaderWhiteInk,       // #333333
            vignetteColor = Color(0xFF4B4539),
            isDark = false,
            hasProceduralGrain = true
        )
        ReaderPaperTheme.DARK_NIGHT -> ReaderPaperPalette(
            bgColor = ReaderDarkPaper,
            inkColor = ReaderDarkInk,
            vignetteColor = Color.Black,
            isDark = true,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.VINTAGE_FLORAL -> ReaderPaperPalette(
            bgColor = Color(0xFFDFD2B8),
            inkColor = Color(0xFF282017),
            vignetteColor = Color(0xFF56432B),
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.OLD_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFE2D3B8),
            inkColor = Color(0xFF23180E),
            vignetteColor = Color(0xFF473520),
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFECE3CE),
            inkColor = Color(0xFF241D14),
            vignetteColor = Color(0xFF594930),
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.AGED_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFD5B176),
            inkColor = Color(0xFF221408),
            vignetteColor = Color(0xFF472F14),
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> ReaderPaperPalette(
            bgColor = Color(0xFFF2EBDC),
            inkColor = Color(0xFF1F1912),
            vignetteColor = Color(0xFF4A4235),
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> ReaderPaperPalette(
            bgColor = Color(0xFFDDC397),
            inkColor = Color(0xFF2C2318),
            vignetteColor = Color(0xFF5A3D1D),
            isDark = false,
            hasProceduralGrain = false
        )
    }

    fun getPaperGrainTile(theme: ReaderPaperTheme): ImageBitmap {
        return cache.getOrPut(theme) { generatePaperTile(theme) }
    }

    private fun generatePaperTile(theme: ReaderPaperTheme): ImageBitmap {
        val size = 192
        val pixels = IntArray(size * size)

        val (baseR, baseG, baseB, fiberStrength, grainStrength, warmSpotStrength, seedInit) = when (theme) {
            ReaderPaperTheme.BOOK_BROWN -> TileParams(0xD8, 0xC8, 0xA8, 9.5f, 7.5f, 4.5f, 104729)
            ReaderPaperTheme.WARM_CREAM -> TileParams(0xE5, 0xD5, 0xB5, 6.2f, 5.2f, 3.0f, 224737)
            ReaderPaperTheme.PURE_WHITE -> TileParams(0xE8, 0xE2, 0xD2, 4.2f, 3.8f, 2.0f, 350377)
            else -> TileParams(0xE5, 0xD5, 0xB5, 5.0f, 4.0f, 2.0f, 411111)
        }

        val twoPi = (Math.PI * 2.0) / size.toDouble()
        for (y in 0 until size) {
            val rowWave = sin(y * twoPi * 3.0 + 0.4) * 0.55 +
                sin(y * twoPi * 11.0 + 1.9) * 0.30 +
                sin(y * twoPi * 29.0 + 0.7) * 0.15
            for (x in 0 until size) {
                // Seamless periodic paper fiber + fine cellulose speckling
                val colWave = sin(x * twoPi * 2.0 + 1.1) * 0.45 +
                    sin(x * twoPi * 17.0 + 2.6) * 0.35 +
                    sin((x + y) * twoPi * 5.0) * 0.20

                val hash = mixHash(x, y, seedInit)
                val fineNoise = ((hash and 0xFF) / 127.5f) - 1.0f // -1..1
                val microFleck = if ((hash ushr 8) and 0x3FF == 0) -1.25f else 0f

                val cloudWave = sin(x * twoPi + sin(y * twoPi * 2.0) * 0.6) *
                    sin(y * twoPi + 0.8)

                val delta = (rowWave.toFloat() * 0.55f + colWave.toFloat() * 0.45f) * fiberStrength +
                    (fineNoise + microFleck) * grainStrength +
                    cloudWave.toFloat() * warmSpotStrength

                // Slight warm tint modulation on darker cellulose fibers
                val r = (baseR + delta * 1.04f).toInt().coerceIn(0, 255)
                val g = (baseG + delta * 0.96f).toInt().coerceIn(0, 255)
                val b = (baseB + delta * 0.82f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        return bitmap.asImageBitmap()
    }

    private fun mixHash(x: Int, y: Int, seed: Int): Int {
        var h = seed xor (x * 374761393) xor (y * 668265263)
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private data class TileParams(
        val r: Int,
        val g: Int,
        val b: Int,
        val fiberStrength: Float,
        val grainStrength: Float,
        val warmSpotStrength: Float,
        val seed: Int
    )
}

/**
 * Renders the full book-paper backdrop (textured cellulose paper grain + very soft 4-edge vignette shadow,
 * or archival photo paper, or dark night theme). Safe to render inside each turning page!
 */
@Composable
fun ReaderPaperBackgroundLayer(
    theme: ReaderPaperTheme,
    modifier: Modifier = Modifier,
    showVignette: Boolean = true
) {
    val palette = remember(theme) { ReaderPaperTextureCache.resolvePalette(theme) }

    Box(modifier = modifier.background(palette.bgColor)) {
        when (theme) {
            ReaderPaperTheme.BOOK_BROWN,
            ReaderPaperTheme.WARM_CREAM,
            ReaderPaperTheme.PURE_WHITE -> {
                val tile = remember(theme) { ReaderPaperTextureCache.getPaperGrainTile(theme) }
                val tileBrush = remember(tile) {
                    ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
                }
                val edgeAlpha = when (theme) {
                    ReaderPaperTheme.BOOK_BROWN -> 0.16f
                    ReaderPaperTheme.WARM_CREAM -> 0.13f
                    ReaderPaperTheme.PURE_WHITE -> 0.10f
                    else -> 0.12f
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(brush = tileBrush)
                    if (showVignette) {
                        val edgeX = (size.width * 0.10f).coerceIn(18f, 68f)
                        val edgeY = (size.height * 0.06f).coerceIn(18f, 64f)
                        val shadowColor = palette.vignetteColor.copy(alpha = edgeAlpha)
                        val midColor = palette.vignetteColor.copy(alpha = edgeAlpha * 0.30f)

                        // Left edge shadow
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.0f to shadowColor,
                                0.45f to midColor,
                                1.0f to Color.Transparent,
                                startX = 0f,
                                endX = edgeX
                            ),
                            topLeft = Offset.Zero,
                            size = Size(edgeX, size.height)
                        )
                        // Right edge shadow
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.55f to midColor,
                                1.0f to shadowColor,
                                startX = size.width - edgeX,
                                endX = size.width
                            ),
                            topLeft = Offset(size.width - edgeX, 0f),
                            size = Size(edgeX, size.height)
                        )
                        // Top edge shadow
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to shadowColor,
                                0.5f to midColor,
                                1.0f to Color.Transparent,
                                startY = 0f,
                                endY = edgeY
                            ),
                            topLeft = Offset.Zero,
                            size = Size(size.width, edgeY)
                        )
                        // Bottom edge shadow
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.5f to midColor,
                                1.0f to shadowColor,
                                startY = size.height - edgeY,
                                endY = size.height
                            ),
                            topLeft = Offset(0f, size.height - edgeY),
                            size = Size(size.width, edgeY)
                        )
                    }
                }
            }

            ReaderPaperTheme.VINTAGE_FLORAL -> {
                Image(
                    painter = painterResource(id = R.drawable.bg_reader_vintage_floral),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Ultra-light matte veil keeps floral damask subtle so dark ink stays crisp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x14F8F2E4))
                )
            }

            ReaderPaperTheme.OLD_BOOK_PAPER -> {
                Image(
                    painter = painterResource(id = R.drawable.img_paper_old_book),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x18FFF9EE))
                )
            }

            ReaderPaperTheme.YELLOWED_BOOK_PAPER -> {
                Image(
                    painter = painterResource(id = R.drawable.img_paper_yellowed_book),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x0CFDF8EB))
                )
            }

            ReaderPaperTheme.AGED_BOOK_PAPER -> {
                Image(
                    painter = painterResource(id = R.drawable.img_paper_aged_book),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.06f
                            scaleY = 1.06f
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x26FFF6E3))
                )
            }

            ReaderPaperTheme.MULBERRY_BOOK_PAPER -> {
                Image(
                    painter = painterResource(id = R.drawable.img_paper_mulberry_book),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x10FFFDF7))
                )
            }

            ReaderPaperTheme.ANTIQUE_PARCHMENT -> {
                Image(
                    painter = painterResource(id = R.drawable.img_paper_antique_parchment),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Gentle bright veil preserves authentic antique tan paper while keeping text contrast sharp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x1AFDF4E2))
                )
            }

            ReaderPaperTheme.DARK_NIGHT -> Unit
        }
    }
}
