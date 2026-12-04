package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.data.ReaderPaperTheme
import com.example.ui.theme.ReaderBrownInk
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamInk
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderWhiteInk
import com.example.ui.theme.ReaderWhitePaper

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Màu nền trơn dịu mắt & độ tương phản chữ đen đậm) ====================

data class ReaderPaperPalette(
    val bgColor: Color,
    val inkColor: Color,
    val vignetteColor: Color,
    val isDark: Boolean,
    val hasProceduralGrain: Boolean = false
)

/**
 * Resolves clean, solid uniform paper background colors paired with crisp high-contrast ink.
 * All paper textures, floral patterns, grain overlays, and edge vignettes are intentionally removed.
 */
object ReaderPaperTextureCache {

    private val DeepBlackInk = Color(0xFF0D0D0D)

    fun resolvePalette(theme: ReaderPaperTheme): ReaderPaperPalette = when (theme) {
        ReaderPaperTheme.BOOK_BROWN -> ReaderPaperPalette(
            bgColor = ReaderBrownPaper,      // #D8C8A8 Cổ điển
            inkColor = ReaderBrownInk,       // #0D0D0D
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.WARM_CREAM -> ReaderPaperPalette(
            bgColor = ReaderCreamPaper,      // #E5D5B5 Vàng ấm
            inkColor = ReaderCreamInk,       // #0D0D0D
            vignetteColor = Color.Transparent,
            isDark = false,
            hasProceduralGrain = false
        )
        ReaderPaperTheme.PURE_WHITE -> ReaderPaperPalette(
            bgColor = ReaderWhitePaper,      // #E8E2D2 Ngà sáng
            inkColor = ReaderWhiteInk,       // #0D0D0D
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
    }
}

/**
 * Renders a pure, uniform solid-color reading backdrop with zero textures, floral patterns, or grain overlays.
 */
@Composable
fun ReaderPaperBackgroundLayer(
    theme: ReaderPaperTheme,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") showVignette: Boolean = false
) {
    val palette = remember(theme) { ReaderPaperTextureCache.resolvePalette(theme) }
    Box(modifier = modifier.background(palette.bgColor))
}
