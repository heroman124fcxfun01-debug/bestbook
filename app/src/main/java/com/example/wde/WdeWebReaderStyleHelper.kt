package com.example.wde

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryManager
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.ui.theme.ReaderFontRegistry
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Cấu hình giao diện Chế độ Đọc Sách trực tiếp trên trang Web (WDE Web Reader Mode),
 * hoàn toàn độc lập với Trình đọc sách chính của ứng dụng.
 */
data class WdeWebReaderConfig(
    val enabled: Boolean = false,
    val paperTheme: ReaderPaperTheme = ReaderPaperTheme.BOOK_BROWN,
    val customPaperBgPath: String? = null,
    val customPaperBgUpdatedAt: Long = 0L,
    val customPaperBgOverlayAlpha: Float = LibraryManager.DEFAULT_CUSTOM_BG_OVERLAY_ALPHA,
    val customPaperBgOverlayDark: Boolean = false,
    val fontId: String = LibraryManager.DEFAULT_FONT_ID,
    val fontSizeSp: Float = 18f,
    val customFontPath: String? = null,
    val fontWeight: ReaderFontWeight = ReaderFontWeight.LIGHT,
    val scrollDirection: ReaderScrollDirection = ReaderScrollDirection.VERTICAL,
    val horizontalPageEffect: HorizontalPageEffect = HorizontalPageEffect.PAGE_CURL,
    val pageTurnSpeed: Float = LibraryManager.DEFAULT_PAGE_TURN_SPEED,
    val pageMarginDp: Float = LibraryManager.DEFAULT_PAGE_MARGIN_DP,
    val topMarginDp: Float = LibraryManager.DEFAULT_TOP_MARGIN_DP,
    val bottomMarginDp: Float = LibraryManager.DEFAULT_BOTTOM_MARGIN_DP,
    val lineHeightMultiplier: Float = LibraryManager.DEFAULT_LINE_HEIGHT_MULT,
    val paragraphSpacingDp: Float = LibraryManager.DEFAULT_PARAGRAPH_SPACING_DP,
    val letterSpacingSp: Float = LibraryManager.DEFAULT_LETTER_SPACING_SP,
    val justifyText: Boolean = true
)

/**
 * Hỗ trợ tiêm giao diện Đọc Sách trực tiếp vào trang web đang mở trong WebView (WDE):
 * - Cung cấp đầy đủ 17 font sách offline (cả Variable Font trục `wght`/`opsz` lẫn Static Multi-Weight)
 *   và font người dùng nhập, loại bỏ hoàn toàn bóng chữ / faux-bold gây đậm nét bất thường.
 * - Hỗ trợ nền giấy màu trơn, Giấy cổ chiều sâu, 6 kết cấu giấy sách thật & Ảnh nền tùy chỉnh riêng của WDE.
 * - Áp dụng đồng bộ Cỡ chữ, Độ đậm, Lề trái/phải/trên/dưới, Giãn dòng, Khoảng cách đoạn, Giãn chữ.
 * - Hỗ trợ cả 2 chế độ đọc: Cuộn dọc mượt & Lật ngang phân trang kèm đủ 6 hiệu ứng + tốc độ lật trang.
 */
object WdeWebReaderStyleHelper {

    const val ASSET_PATH_PREFIX = "/__wde_local_asset__/"
    private const val FONT_PATH_PREFIX = "/__wde_local_asset__/font/"
    private const val PAPER_PATH_PREFIX = "/__wde_local_asset__/paper/"
    private const val CUSTOM_PAPER_PATH_PREFIX = "/__wde_local_asset__/custom_paper/"

    /**
     * Tỉ lệ hiển thị chuẩn khi duyệt web thường trong WDE (95% mức bình thường để chữ & icon gọn gàng,
     * không bị cảm giác phóng to hơn bình thường; tự động gỡ bỏ khi vào Chế độ Đọc web).
     */
    const val NORMAL_BROWSE_SCALE_CSS = "0.95"
    private const val NORMAL_BROWSE_STYLE_ID = "wde-normal-browse-scale"

    private val styleRevision = AtomicInteger(1)

    @Volatile
    private var activeCustomFontPaths: Map<String, String> = emptyMap()

    @Volatile
    private var activeCustomPaperBgPath: String? = null

    fun updateCustomFonts(customFonts: List<CustomImportedFont>) {
        activeCustomFontPaths = customFonts.associate { it.id to it.filePath }
    }

    fun fromReaderPreferences(
        enabled: Boolean,
        prefs: ReaderPreferences,
        customFonts: List<CustomImportedFont>
    ): WdeWebReaderConfig {
        updateCustomFonts(customFonts)
        activeCustomPaperBgPath = prefs.customPaperBgPath
        val customPath = customFonts.firstOrNull { it.id == prefs.fontId }?.filePath
        return WdeWebReaderConfig(
            enabled = enabled,
            paperTheme = prefs.paperTheme,
            customPaperBgPath = prefs.customPaperBgPath,
            customPaperBgUpdatedAt = prefs.customPaperBgUpdatedAt,
            customPaperBgOverlayAlpha = prefs.customPaperBgOverlayAlpha.coerceIn(
                LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
                LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
            ),
            customPaperBgOverlayDark = prefs.customPaperBgOverlayDark,
            fontId = prefs.fontId,
            fontSizeSp = prefs.fontSizeSp.coerceIn(
                LibraryManager.MIN_FONT_SIZE_SP,
                LibraryManager.MAX_FONT_SIZE_SP
            ),
            customFontPath = customPath,
            fontWeight = prefs.fontWeight,
            scrollDirection = prefs.scrollDirection,
            horizontalPageEffect = prefs.horizontalPageEffect,
            pageTurnSpeed = prefs.pageTurnSpeed.coerceIn(
                LibraryManager.MIN_PAGE_TURN_SPEED,
                LibraryManager.MAX_PAGE_TURN_SPEED
            ),
            pageMarginDp = prefs.pageMarginDp.coerceIn(
                LibraryManager.MIN_PAGE_MARGIN_DP,
                LibraryManager.MAX_PAGE_MARGIN_DP
            ),
            topMarginDp = prefs.topMarginDp.coerceIn(
                LibraryManager.MIN_TOP_MARGIN_DP,
                LibraryManager.MAX_TOP_MARGIN_DP
            ),
            bottomMarginDp = prefs.bottomMarginDp.coerceIn(
                LibraryManager.MIN_BOTTOM_MARGIN_DP,
                LibraryManager.MAX_BOTTOM_MARGIN_DP
            ),
            lineHeightMultiplier = prefs.lineHeightMultiplier.coerceIn(
                LibraryManager.MIN_LINE_HEIGHT_MULT,
                LibraryManager.MAX_LINE_HEIGHT_MULT
            ),
            paragraphSpacingDp = prefs.paragraphSpacingDp.coerceIn(
                LibraryManager.MIN_PARAGRAPH_SPACING_DP,
                LibraryManager.MAX_PARAGRAPH_SPACING_DP
            ),
            letterSpacingSp = prefs.letterSpacingSp.coerceIn(
                LibraryManager.MIN_LETTER_SPACING_SP,
                LibraryManager.MAX_LETTER_SPACING_SP
            ),
            justifyText = prefs.justifyText
        )
    }

    private data class PaperWebPalette(
        val bgHex: String,
        val inkHex: String,
        val linkHex: String,
        val borderRgba: String,
        val veilRgba: String,
        val drawableRes: Int? = null,
        val mimeType: String = "image/jpeg",
        val zoomPercent: Int = 100
    )

    private fun resolvePalette(config: WdeWebReaderConfig): PaperWebPalette {
        if (config.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && !config.customPaperBgPath.isNullOrBlank()) {
            val alpha = String.format(Locale.US, "%.2f", config.customPaperBgOverlayAlpha)
            return if (config.customPaperBgOverlayDark) {
                PaperWebPalette(
                    bgHex = "#161618",
                    inkHex = "#F4F1EA",
                    linkHex = "#7DD3FC",
                    borderRgba = "rgba(244, 241, 234, 0.24)",
                    veilRgba = "rgba(14, 14, 16, $alpha)"
                )
            } else {
                PaperWebPalette(
                    bgHex = "#F3ECDC",
                    inkHex = "#1A140E",
                    linkHex = "#6B3F1D",
                    borderRgba = "rgba(26, 20, 14, 0.22)",
                    veilRgba = "rgba(248, 242, 228, $alpha)"
                )
            }
        }
        return when (config.paperTheme) {
            ReaderPaperTheme.CLASSIC_SAMPLE,
            ReaderPaperTheme.CUSTOM_IMAGE -> PaperWebPalette(
                bgHex = "#E5DAC2",
                inkHex = "#1E160E",
                linkHex = "#6B3F1D",
                borderRgba = "rgba(30, 22, 14, 0.20)",
                veilRgba = "rgba(59, 44, 24, 0.08)"
            )
            ReaderPaperTheme.BOOK_BROWN -> PaperWebPalette(
                bgHex = "#D8C8A8",
                inkHex = "#3B3228",
                linkHex = "#6B3F1D",
                borderRgba = "rgba(59, 50, 40, 0.22)",
                veilRgba = "rgba(59, 44, 24, 0.08)"
            )
            ReaderPaperTheme.WARM_CREAM -> PaperWebPalette(
                bgHex = "#E5D5B5",
                inkHex = "#3E362E",
                linkHex = "#6B4423",
                borderRgba = "rgba(62, 54, 46, 0.20)",
                veilRgba = "rgba(62, 48, 28, 0.06)"
            )
            ReaderPaperTheme.PURE_WHITE -> PaperWebPalette(
                bgHex = "#E8E2D2",
                inkHex = "#333333",
                linkHex = "#1D5CD6",
                borderRgba = "rgba(51, 51, 51, 0.18)",
                veilRgba = "rgba(48, 42, 34, 0.05)"
            )
            ReaderPaperTheme.EINK_WHITE -> PaperWebPalette(
                bgHex = "#FFFFFF",
                inkHex = "#000000",
                linkHex = "#1D5CD6",
                borderRgba = "rgba(0, 0, 0, 0.18)",
                veilRgba = "rgba(0, 0, 0, 0)"
            )
            ReaderPaperTheme.DARK_NIGHT -> PaperWebPalette(
                bgHex = "#141416",
                inkHex = "#F4F1EA",
                linkHex = "#60A5FA",
                borderRgba = "rgba(244, 241, 234, 0.22)",
                veilRgba = "rgba(0, 0, 0, 0)"
            )
            ReaderPaperTheme.VINTAGE_FLORAL -> PaperWebPalette(
                bgHex = "#DDC088",
                inkHex = "#23160A",
                linkHex = "#7C2D12",
                borderRgba = "rgba(35, 22, 10, 0.25)",
                veilRgba = "rgba(255, 248, 234, 0.16)",
                drawableRes = R.drawable.bg_reader_vintage_floral,
                mimeType = "image/png"
            )
            ReaderPaperTheme.OLD_BOOK_PAPER -> PaperWebPalette(
                bgHex = "#E2D3B8",
                inkHex = "#23180E",
                linkHex = "#1E40AF",
                borderRgba = "rgba(35, 24, 14, 0.22)",
                veilRgba = "rgba(255, 249, 238, 0.10)",
                drawableRes = R.drawable.img_paper_old_book,
                mimeType = "image/jpeg"
            )
            ReaderPaperTheme.YELLOWED_BOOK_PAPER -> PaperWebPalette(
                bgHex = "#E7CA8C",
                inkHex = "#26190B",
                linkHex = "#7C2D12",
                borderRgba = "rgba(38, 25, 11, 0.22)",
                veilRgba = "rgba(255, 248, 231, 0.12)",
                drawableRes = R.drawable.img_paper_yellowed_book,
                mimeType = "image/jpeg"
            )
            ReaderPaperTheme.AGED_BOOK_PAPER -> PaperWebPalette(
                bgHex = "#D5B176",
                inkHex = "#221408",
                linkHex = "#7C2D12",
                borderRgba = "rgba(34, 20, 8, 0.25)",
                veilRgba = "rgba(255, 246, 227, 0.16)",
                drawableRes = R.drawable.img_paper_aged_book,
                mimeType = "image/jpeg",
                zoomPercent = 105
            )
            ReaderPaperTheme.MULBERRY_BOOK_PAPER -> PaperWebPalette(
                bgHex = "#F2EBDC",
                inkHex = "#1F1912",
                linkHex = "#1D4ED8",
                borderRgba = "rgba(31, 25, 18, 0.20)",
                veilRgba = "rgba(255, 253, 247, 0.06)",
                drawableRes = R.drawable.img_paper_mulberry_book,
                mimeType = "image/jpeg"
            )
            ReaderPaperTheme.ANTIQUE_PARCHMENT -> PaperWebPalette(
                bgHex = "#EDE1C8",
                inkHex = "#23180D",
                linkHex = "#7C2D12",
                borderRgba = "rgba(35, 24, 13, 0.22)",
                veilRgba = "rgba(255, 251, 242, 0.08)",
                drawableRes = R.drawable.img_paper_antique_parchment,
                mimeType = "image/jpeg"
            )
            ReaderPaperTheme.MATCHA_CELADON -> PaperWebPalette(
                bgHex = "#DFE7DC",
                inkHex = "#19271E",
                linkHex = "#245B43",
                borderRgba = "rgba(25, 39, 30, 0.20)",
                veilRgba = "rgba(72, 102, 74, 0.08)"
            )
            ReaderPaperTheme.SAKURA_SILK -> PaperWebPalette(
                bgHex = "#F2E6E2",
                inkHex = "#2B1C1E",
                linkHex = "#8E3B46",
                borderRgba = "rgba(43, 28, 30, 0.20)",
                veilRgba = "rgba(154, 102, 96, 0.08)"
            )
            ReaderPaperTheme.MIST_SLATE_BLUE -> PaperWebPalette(
                bgHex = "#DFE6EC",
                inkHex = "#162231",
                linkHex = "#1D4E89",
                borderRgba = "rgba(22, 34, 49, 0.20)",
                veilRgba = "rgba(74, 104, 136, 0.08)"
            )
            ReaderPaperTheme.MIDNIGHT_INDIGO -> PaperWebPalette(
                bgHex = "#151C28",
                inkHex = "#E6E2D6",
                linkHex = "#7CC4FA",
                borderRgba = "rgba(230, 226, 214, 0.22)",
                veilRgba = "rgba(6, 10, 18, 0.16)"
            )
        }
    }

    private data class ResolvedWebFontSpec(
        val assetId: String,
        val isVariable: Boolean,
        val cssWeight: Int,
        val variationSettingsCss: String,
        val allowSyntheticWeight: Boolean
    )

    private val variableOpticalFontIds = setOf(
        "crimson_pro",
        "newsreader",
        "source_serif_4",
        "cormorant_garamond",
        "petrona",
        "plus_jakarta_sans",
        "nunito_sans",
        "raleway"
    )

    private val opszFontRanges: Map<String, ClosedFloatingPointRange<Float>> = mapOf(
        "newsreader" to 6f..72f,
        "source_serif_4" to 8f..60f,
        "nunito_sans" to 6f..12f
    )

    /**
     * Tính chuẩn biến thể font, trục `wght`/`opsz` và cờ chống faux-bold sao cho hiển thị
     * trong WebView khớp 1:1 với Trình đọc sách chính (Crimson Pro nét siêu mảnh 200..260,
     * tuyệt đối không bị WebView tự làm đậm hay đổ bóng chữ).
     */
    private fun resolveWebFontSpec(config: WdeWebReaderConfig): ResolvedWebFontSpec {
        val fontId = config.fontId
        val weight = config.fontWeight
        val fontSizeSp = config.fontSizeSp

        if (fontId in variableOpticalFontIds) {
            val wght = ReaderFontRegistry.resolveVariableOpticalWeight(fontId, weight, fontSizeSp)
            val opszRange = opszFontRanges[fontId]
            val variationCss = if (opszRange != null) {
                val opsz = fontSizeSp.coerceIn(opszRange.start, opszRange.endInclusive).toInt()
                "'wght' $wght, 'opsz' $opsz"
            } else {
                "'wght' $wght"
            }
            return ResolvedWebFontSpec(
                assetId = fontId,
                isVariable = true,
                cssWeight = wght,
                variationSettingsCss = variationCss,
                allowSyntheticWeight = false
            )
        }

        if (fontId == "eb_garamond") {
            val wght = when (weight) {
                ReaderFontWeight.LIGHT -> 400
                ReaderFontWeight.REGULAR -> 400
                ReaderFontWeight.SEMI_BOLD -> 540
            }
            return ResolvedWebFontSpec(
                assetId = "eb_garamond",
                isVariable = true,
                cssWeight = wght,
                variationSettingsCss = "'wght' $wght",
                allowSyntheticWeight = false
            )
        }

        if (fontId == "spectral" || fontId == "ibm_plex_serif") {
            val assetId = when (weight) {
                ReaderFontWeight.LIGHT -> "${fontId}_extralight"
                ReaderFontWeight.REGULAR -> when {
                    fontSizeSp >= 24f -> "${fontId}_extralight"
                    fontSizeSp >= 17f -> "${fontId}_light"
                    else -> fontId
                }
                ReaderFontWeight.SEMI_BOLD -> "${fontId}_semibold"
            }
            return ResolvedWebFontSpec(
                assetId = assetId,
                isVariable = false,
                cssWeight = 400,
                variationSettingsCss = "normal",
                allowSyntheticWeight = false
            )
        }

        if (fontId in setOf("literata", "merriweather", "noto_serif", "be_vietnam_pro", "roboto")) {
            val assetId = when (weight) {
                ReaderFontWeight.LIGHT -> "${fontId}_light"
                ReaderFontWeight.REGULAR -> if (fontSizeSp >= 20f) "${fontId}_light" else fontId
                ReaderFontWeight.SEMI_BOLD -> "${fontId}_semibold"
            }
            return ResolvedWebFontSpec(
                assetId = assetId,
                isVariable = false,
                cssWeight = 400,
                variationSettingsCss = "normal",
                allowSyntheticWeight = false
            )
        }

        if (fontId == "lora") {
            val assetId = if (weight == ReaderFontWeight.SEMI_BOLD) "lora_semibold" else "lora"
            return ResolvedWebFontSpec(
                assetId = assetId,
                isVariable = false,
                cssWeight = 400,
                variationSettingsCss = "normal",
                allowSyntheticWeight = false
            )
        }

        // Custom imported font (.ttf/.otf)
        val customPath = config.customFontPath
        if (!customPath.isNullOrBlank()) {
            val isVar = ReaderFontRegistry.hasVariableWeightAxis(customPath)
            if (isVar) {
                val wght = weight.numericWeight
                return ResolvedWebFontSpec(
                    assetId = fontId,
                    isVariable = true,
                    cssWeight = wght,
                    variationSettingsCss = "'wght' $wght",
                    allowSyntheticWeight = false
                )
            }
            val emulateBold = weight == ReaderFontWeight.SEMI_BOLD
            return ResolvedWebFontSpec(
                assetId = fontId,
                isVariable = false,
                cssWeight = if (emulateBold) 600 else 400,
                variationSettingsCss = "normal",
                allowSyntheticWeight = emulateBold
            )
        }

        // Fallback built-in static font
        return ResolvedWebFontSpec(
            assetId = fontId,
            isVariable = false,
            cssWeight = if (weight == ReaderFontWeight.SEMI_BOLD) 600 else 400,
            variationSettingsCss = "normal",
            allowSyntheticWeight = weight == ReaderFontWeight.SEMI_BOLD
        )
    }

    private fun resolveBuiltInFontRes(fontId: String): Int? = when (fontId) {
        "literata" -> R.font.literata
        "literata_light" -> R.font.literata_light
        "literata_semibold" -> R.font.literata_semibold
        "merriweather" -> R.font.merriweather
        "merriweather_light" -> R.font.merriweather_light
        "merriweather_semibold" -> R.font.merriweather_semibold
        "noto_serif" -> R.font.noto_serif
        "noto_serif_light" -> R.font.noto_serif_light
        "noto_serif_semibold" -> R.font.noto_serif_semibold
        "lora" -> R.font.lora
        "lora_semibold" -> R.font.lora_semibold
        "roboto" -> R.font.roboto
        "roboto_light" -> R.font.roboto_light
        "roboto_semibold" -> R.font.roboto_semibold
        "be_vietnam_pro" -> R.font.be_vietnam_pro
        "be_vietnam_pro_light" -> R.font.be_vietnam_pro_light
        "be_vietnam_pro_semibold" -> R.font.be_vietnam_pro_semibold
        "source_serif_4" -> R.font.source_serif_4
        "newsreader" -> R.font.newsreader
        "crimson_pro" -> R.font.crimson_pro
        "petrona" -> R.font.petrona
        "raleway" -> R.font.raleway
        "plus_jakarta_sans" -> R.font.plus_jakarta_sans
        "nunito_sans" -> R.font.nunito_sans
        "bitter" -> R.font.bitter
        "eb_garamond" -> R.font.eb_garamond
        "cormorant_garamond" -> R.font.cormorant_garamond
        "libre_baskerville" -> R.font.libre_baskerville
        "philosopher" -> R.font.philosopher
        "patrick_hand" -> R.font.patrick_hand
        "spectral" -> R.font.spectral
        "spectral_extralight" -> R.font.spectral_extralight
        "spectral_light" -> R.font.spectral_light
        "spectral_semibold" -> R.font.spectral_semibold
        "alegreya" -> R.font.alegreya
        "vollkorn" -> R.font.vollkorn
        "ibm_plex_serif" -> R.font.ibm_plex_serif
        "ibm_plex_serif_extralight" -> R.font.ibm_plex_serif_extralight
        "ibm_plex_serif_light" -> R.font.ibm_plex_serif_light
        "ibm_plex_serif_semibold" -> R.font.ibm_plex_serif_semibold
        else -> null
    }

    /**
     * Phục vụ trực tiếp font `.ttf`/`.otf`, ảnh nền giấy có sẵn & ảnh nền tùy chỉnh riêng của WDE
     * thông qua đường dẫn cùng nguồn `/__wde_local_asset__/...` trong `WebViewClient.shouldInterceptRequest`.
     */
    fun interceptLocalAsset(context: Context, uri: Uri?): WebResourceResponse? {
        val scheme = uri?.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return null
        val path = uri?.path ?: return null
        if (!path.startsWith(ASSET_PATH_PREFIX)) return null

        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "public, max-age=3600"
        )

        if (path.startsWith(FONT_PATH_PREFIX)) {
            val rawId = path.removePrefix(FONT_PATH_PREFIX)
                .substringBefore('.')
                .trim()
            if (rawId.isEmpty() || rawId.contains("..") || rawId.contains('/') || rawId.contains('\\')) {
                return null
            }
            val builtInRes = resolveBuiltInFontRes(rawId)
            if (builtInRes != null) {
                return runCatching {
                    val stream = context.resources.openRawResource(builtInRes)
                    WebResourceResponse("font/ttf", null, 200, "OK", headers, stream)
                }.getOrNull()
            }
            val customPath = activeCustomFontPaths[rawId]
            if (!customPath.isNullOrBlank()) {
                val allowedRoot = runCatching { context.filesDir.canonicalPath }.getOrNull() ?: return null
                val file = runCatching { File(customPath).canonicalFile }.getOrNull() ?: return null
                val ext = file.extension.lowercase()
                val withinAppFiles = file.path.startsWith(allowedRoot + File.separator)
                if (withinAppFiles && (ext == "ttf" || ext == "otf") && file.exists() && file.isFile) {
                    return runCatching {
                        val mime = if (ext == "otf") "font/otf" else "font/ttf"
                        WebResourceResponse(mime, null, 200, "OK", headers, FileInputStream(file))
                    }.getOrNull()
                }
            }
            return null
        }

        if (path.startsWith(CUSTOM_PAPER_PATH_PREFIX)) {
            val customBgPath = activeCustomPaperBgPath
                ?: File(context.applicationContext.filesDir, LibraryManager.WDE_CUSTOM_READER_BG_FILE_NAME)
                    .takeIf { it.exists() }?.absolutePath
                ?: return null
            val allowedRoot = runCatching { context.applicationContext.filesDir.canonicalPath }.getOrNull() ?: return null
            val file = runCatching { File(customBgPath).canonicalFile }.getOrNull() ?: return null
            val withinAppFiles = file.path.startsWith(allowedRoot + File.separator)
            if (withinAppFiles && file.exists() && file.isFile) {
                return runCatching {
                    WebResourceResponse("image/jpeg", null, 200, "OK", headers, FileInputStream(file))
                }.getOrNull()
            }
            return null
        }

        if (path.startsWith(PAPER_PATH_PREFIX)) {
            val themeKey = path.removePrefix(PAPER_PATH_PREFIX)
                .substringBefore('.')
                .trim()
            if (themeKey.isEmpty() || themeKey.contains("..") || themeKey.contains('/') || themeKey.contains('\\')) {
                return null
            }
            val theme = ReaderPaperTheme.fromKey(themeKey)
            val palette = resolvePalette(WdeWebReaderConfig(paperTheme = theme))
            val resId = palette.drawableRes ?: return null
            return runCatching {
                val stream = context.resources.openRawResource(resId)
                WebResourceResponse(palette.mimeType, null, 200, "OK", headers, stream)
            }.getOrNull()
        }

        return null
    }

    /**
     * Tạo đoạn JavaScript tiêm trực tiếp nền giấy, font chữ sắc nét (không bóng chữ / không faux-bold),
     * lề, giãn dòng/đoạn/chữ & chế độ Cuộn dọc / Lật ngang (đủ 6 hiệu ứng + tốc độ) vào trang web hiện tại.
     */
    fun buildApplyReaderModeJs(config: WdeWebReaderConfig): String {
        val palette = resolvePalette(config)
        val rev = styleRevision.incrementAndGet()
        val fontSizePx = config.fontSizeSp.coerceIn(
            LibraryManager.MIN_FONT_SIZE_SP,
            LibraryManager.MAX_FONT_SIZE_SP
        )
        val headingH1Px = (fontSizePx * 1.28f).coerceAtMost(48f)
        val headingH2Px = (fontSizePx * 1.15f).coerceAtMost(40f)
        val fontExt = if (config.customFontPath?.lowercase()?.endsWith(".otf") == true) "otf" else "ttf"
        val fontFormat = if (fontExt == "otf") "opentype" else "truetype"
        val fontSpec = resolveWebFontSpec(config)
        val fontUrl = "${FONT_PATH_PREFIX}${Uri.encode(fontSpec.assetId)}.$fontExt?v=$rev"
        val fontFaceName = "WdeReaderFont_$rev"
        val fallbackStack = if (ReaderFontRegistry.isSansSerifFont(config.fontId)) {
            "'$fontFaceName', sans-serif"
        } else {
            "'$fontFaceName', Georgia, serif"
        }
        val fontSynthesisRule = if (fontSpec.allowSyntheticWeight) {
            "font-synthesis: weight !important; font-synthesis-weight: auto !important;"
        } else {
            "font-synthesis: none !important; font-synthesis-weight: none !important;"
        }

        val lineHeightStr = String.format(Locale.US, "%.2f", config.lineHeightMultiplier)
        val letterSpacingStr = String.format(Locale.US, "%.2fpx", config.letterSpacingSp)
        val pageMarginPx = config.pageMarginDp.toInt()
        val topMarginPx = config.topMarginDp.toInt()
        val bottomMarginPx = config.bottomMarginDp.toInt()
        val paragraphSpacingPx = config.paragraphSpacingDp.toInt()

        // Nền giấy cổ điển / hoa văn / giấy cũ / ảnh tùy chỉnh được vẽ trực tiếp bằng
        // ReaderPaperBackgroundLayer tràn viền 100% ở lớp Compose phía dưới WebView trong suốt,
        // loại bỏ hoàn toàn SVG feTurbulence & position:fixed box-shadow gây giật lag khi cuộn WebView!
        val paperBgCss = "background: transparent !important; display: none !important;"

        // Chế độ Đọc web luôn cuộn dọc tự nhiên (đã gỡ chức năng hiệu ứng lật trang trong WDE)
        val isHorizontalMode = false
        val effectKey = config.horizontalPageEffect.storageKey
        val turnDurationMs = (340f / config.pageTurnSpeed.coerceIn(0.4f, 2.0f)).toInt().coerceIn(140, 860)
        val textAlignCssRule = if (config.justifyText) {
            """
            p, #chapter-c, #chapter-c p, #chapter-c div, #chapter-content, #chapter-content p,
            .chapter-c, .chapter-c p, .chapter-c div, .chapter-content, .chapter-content p,
            .chapter-body, .chapter-body p, #vung_doc, #vung_doc p, #content_chap, #chapter_content,
            .reading-content, .reading-content p, .chapter-text, .box-chap,
            .nh-read__content, .nh-read__content p, #article p, .entry-content p,
            .post-content p, .story-content p, article p, main p, .content p,
            [id*="chapter"] p, [class*="chapter"] p {
              text-align: justify !important;
              text-justify: inter-word !important;
              text-align-last: left !important;
            }
            """.trimIndent()
        } else {
            """
            p, #chapter-c, #chapter-c p, #chapter-c div, #chapter-content, #chapter-content p,
            .chapter-c, .chapter-c p, .chapter-c div, .chapter-content, .chapter-content p,
            .chapter-body, .chapter-body p, #vung_doc, #vung_doc p, #content_chap, #chapter_content,
            .reading-content, .reading-content p, .chapter-text, .box-chap,
            .nh-read__content, .nh-read__content p, #article p, .entry-content p,
            .post-content p, .story-content p, article p, main p, .content p,
            [id*="chapter"] p, [class*="chapter"] p {
              text-align: left !important;
            }
            """.trimIndent()
        }

        val css = """
            @font-face {
              font-family: '$fontFaceName';
              src: url('$fontUrl') format('$fontFormat');
              font-weight: 100 900;
              font-style: normal;
              font-display: swap;
            }
            html {
              background: transparent !important;
              background-color: transparent !important;
              background-image: none !important;
              zoom: 1 !important;
              -webkit-text-size-adjust: 100% !important;
              text-size-adjust: 100% !important;
              scroll-behavior: auto !important;
            }
            body {
              background: transparent !important;
              background-color: transparent !important;
              background-image: none !important;
              color: ${palette.inkHex} !important;
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              letter-spacing: $letterSpacingStr !important;
              text-shadow: none !important;
              -webkit-text-stroke: 0 transparent !important;
              -webkit-font-smoothing: antialiased !important;
              $fontSynthesisRule
              position: relative !important;
              z-index: 1 !important;
              padding-left: ${pageMarginPx}px !important;
              padding-right: ${pageMarginPx}px !important;
              padding-top: ${topMarginPx}px !important;
              padding-bottom: ${bottomMarginPx}px !important;
              box-sizing: border-box !important;
              -webkit-overflow-scrolling: touch !important;
            }
            #wde-paper-backdrop {
              $paperBgCss
            }
            body main, body article, body section, body div:not(#wde-paper-backdrop):not(#wde-paged-overlay):not(#wde-paged-overlay *),
            body header, body footer, body nav, body aside, body ul, body ol, body li,
            body p, body span, body blockquote, body table, body tr, body td {
              background-color: transparent !important;
              background-image: none !important;
              color: ${palette.inkHex} !important;
              border-color: ${palette.borderRgba} !important;
              box-shadow: none !important;
            }
            body p, body div, body span, body article, body section, body main, body li, body blockquote, body td, body th, body a {
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              $fontSynthesisRule
              text-shadow: none !important;
              -webkit-text-stroke: 0 transparent !important;
              -webkit-text-fill-color: unset !important;
            }
            body h1, body h2, body h3, body h4, body h5, body h6, body b, body strong, body th {
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              $fontSynthesisRule
              text-shadow: none !important;
            }
            img {
              max-width: 100% !important;
              height: auto !important;
              display: block !important;
              margin: 12px auto !important;
            }
            p, p span, #chapter-c, #chapter-c span, #chapter-content, #chapter-content span,
            .chapter-c, .chapter-c span, .chapter-content, .chapter-content span, .chapter-body,
            #vung_doc, #vung_doc span, #content_chap, #chapter_content, .reading-content, .chapter-text,
            .box-chap, .nh-read__content, .nh-read__content span, #article, .entry-content, .post-content,
            .story-content, article, main p, article p, .content p, [id*="chapter"] p,
            [class*="chapter"] p, [id*="chapter"] div, [class*="chapter-c"] {
              font-size: ${fontSizePx}px !important;
              line-height: $lineHeightStr !important;
              letter-spacing: $letterSpacingStr !important;
              color: ${palette.inkHex} !important;
              text-shadow: none !important;
              -webkit-text-stroke: 0 transparent !important;
            }
            p, #chapter-c p, .chapter-c p, #chapter-content p, .chapter-content p,
            #vung_doc p, .reading-content p, .nh-read__content p, article p {
              margin-top: 0 !important;
              margin-bottom: ${paragraphSpacingPx}px !important;
            }
            $textAlignCssRule
            h1, .chapter-title, h1.chapter-title {
              font-size: ${headingH1Px}px !important;
              line-height: 1.35 !important;
              color: ${palette.inkHex} !important;
            }
            h2, h3 {
              font-size: ${headingH2Px}px !important;
              line-height: 1.4 !important;
              color: ${palette.inkHex} !important;
            }
            a, a span {
              color: ${palette.linkHex} !important;
            }
            button, input, select, textarea, .btn, [role="button"] {
              color: ${palette.inkHex} !important;
              border-color: ${palette.borderRgba} !important;
            }
            ins.adsbygoogle, .adsbygoogle, [id*="google_ads"], [class*="quangcao"], [id*="quangcao"] {
              display: none !important;
            }
            /* ---- WDE Horizontal Paginated Reader Overlay (only created when scrollDirection == HORIZONTAL) ---- */
            html.wde-paged-lock, body.wde-paged-lock {
              overflow: hidden !important;
              height: 100vh !important;
              touch-action: none !important;
            }
            #wde-paged-overlay {
              position: fixed !important;
              inset: 0 !important;
              width: 100vw !important;
              height: 100vh !important;
              z-index: 2147483630 !important;
              overflow: hidden !important;
              display: flex !important;
              flex-direction: column !important;
              box-sizing: border-box !important;
              $paperBgCss
              color: ${palette.inkHex} !important;
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              $fontSynthesisRule
              text-shadow: none !important;
              -webkit-text-stroke: 0 transparent !important;
              touch-action: pan-y !important;
              user-select: none !important;
              -webkit-user-select: none !important;
            }
            #wde-paged-stage {
              position: relative !important;
              flex: 1 1 auto !important;
              width: 100% !important;
              overflow: hidden !important;
              box-sizing: border-box !important;
              perspective: 1400px !important;
              -webkit-perspective: 1400px !important;
            }
            #wde-paged-track {
              position: absolute !important;
              top: ${topMarginPx}px !important;
              bottom: ${bottomMarginPx}px !important;
              left: 0 !important;
              right: 0 !important;
              overflow: hidden !important;
              transform-style: preserve-3d !important;
              will-change: transform, opacity !important;
            }
            #wde-paged-columns {
              height: 100% !important;
              column-fill: auto !important;
              -webkit-column-fill: auto !important;
              box-sizing: border-box !important;
              will-change: transform !important;
              font-family: $fallbackStack !important;
              font-size: ${fontSizePx}px !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              $fontSynthesisRule
              line-height: $lineHeightStr !important;
              letter-spacing: $letterSpacingStr !important;
              color: ${palette.inkHex} !important;
              text-align: left !important;
              word-break: break-word !important;
              overflow-wrap: break-word !important;
            }
            #wde-paged-columns h1.wde-paged-title {
              font-size: ${headingH1Px}px !important;
              line-height: 1.32 !important;
              margin: 0 0 ${(paragraphSpacingPx + 8)}px 0 !important;
              color: ${palette.inkHex} !important;
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              text-shadow: none !important;
            }
            #wde-paged-columns p.wde-paged-p {
              margin: 0 0 ${paragraphSpacingPx}px 0 !important;
              font-size: ${fontSizePx}px !important;
              line-height: $lineHeightStr !important;
              letter-spacing: $letterSpacingStr !important;
              color: ${palette.inkHex} !important;
              font-family: $fallbackStack !important;
              font-weight: ${fontSpec.cssWeight} !important;
              font-variation-settings: ${fontSpec.variationSettingsCss} !important;
              text-shadow: none !important;
              orphans: 2 !important;
              widows: 2 !important;
            }
            #wde-paged-columns img.wde-paged-img {
              max-width: 100% !important;
              max-height: 68vh !important;
              height: auto !important;
              margin: 8px auto !important;
              display: block !important;
              break-inside: avoid !important;
              -webkit-column-break-inside: avoid !important;
            }
            #wde-paged-fx-veil {
              position: absolute !important;
              inset: 0 !important;
              pointer-events: none !important;
              z-index: 5 !important;
              opacity: 0 !important;
            }
            #wde-paged-footer {
              flex: 0 0 auto !important;
              height: 36px !important;
              padding: 0 ${pageMarginPx.coerceAtLeast(14)}px 6px ${pageMarginPx.coerceAtLeast(14)}px !important;
              display: flex !important;
              align-items: center !important;
              justify-content: space-between !important;
              gap: 8px !important;
              box-sizing: border-box !important;
              font-size: 11.5px !important;
              color: ${palette.inkHex} !important;
              opacity: 0.78 !important;
            }
            .wde-paged-nav-btn {
              background: transparent !important;
              border: 1px solid ${palette.borderRgba} !important;
              border-radius: 999px !important;
              padding: 3px 10px !important;
              font-size: 11px !important;
              color: ${palette.inkHex} !important;
              font-family: $fallbackStack !important;
              cursor: pointer !important;
            }
        """.trimIndent()

        val canvasOverlayCss = if (config.paperTheme.isDarkPaper) {
            """
                position: fixed !important;
                inset: 0 !important;
                width: 100vw !important;
                height: 100vh !important;
                z-index: 2147483640 !important;
                pointer-events: none !important;
                background-color: rgba(20, 20, 22, 0.24) !important;
                mix-blend-mode: multiply !important;
            """.trimIndent()
        } else {
            """
                position: fixed !important;
                inset: 0 !important;
                width: 100vw !important;
                height: 100vh !important;
                z-index: 2147483640 !important;
                pointer-events: none !important;
                mix-blend-mode: multiply !important;
                opacity: 0.92 !important;
                $paperBgCss
            """.trimIndent()
        }

        val escapedCanvasOverlayCss = canvasOverlayCss
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")

        val escapedCss = css
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")

        return """
            (function() {
              try {
                var head = document.head || document.documentElement;
                if (!head) return 'NO_HEAD';
                var vw = window.innerWidth || 360;
                var vh = window.innerHeight || 640;
                var isCanvasOrImagePage = false;
                try {
                  var canvases = document.querySelectorAll('canvas');
                  for (var ci = 0; ci < canvases.length; ci++) {
                    var cr = canvases[ci].getBoundingClientRect ? canvases[ci].getBoundingClientRect() : null;
                    if (cr && cr.width >= vw * 0.45 && cr.height >= vh * 0.35) {
                      isCanvasOrImagePage = true;
                      break;
                    }
                  }
                  if (!isCanvasOrImagePage) {
                    var bodyTextLen = ((document.body && document.body.innerText) ? document.body.innerText : '').replace(/\s+/g, ' ').trim().length;
                    var imgs = document.querySelectorAll('img');
                    var largeImgCount = 0;
                    for (var ii = 0; ii < imgs.length; ii++) {
                      var ir = imgs[ii].getBoundingClientRect ? imgs[ii].getBoundingClientRect() : null;
                      if (ir && ir.width >= vw * 0.55 && ir.height >= vh * 0.35) largeImgCount++;
                    }
                    if (largeImgCount >= 1 && bodyTextLen < 220) {
                      isCanvasOrImagePage = true;
                    }
                  }
                } catch (eDet) {}

                var teardownPaged = function() {
                  try {
                    if (window.__wdePagedCleanup) {
                      window.__wdePagedCleanup();
                      window.__wdePagedCleanup = null;
                    }
                    var ov = document.getElementById('wde-paged-overlay');
                    if (ov && ov.parentNode) ov.parentNode.removeChild(ov);
                    document.documentElement.classList.remove('wde-paged-lock');
                    if (document.body) document.body.classList.remove('wde-paged-lock');
                  } catch (eT) {}
                };

                var normStyles = document.querySelectorAll('#$NORMAL_BROWSE_STYLE_ID');
                for (var ns = 0; ns < normStyles.length; ns++) {
                  if (normStyles[ns] && normStyles[ns].parentNode) {
                    normStyles[ns].parentNode.removeChild(normStyles[ns]);
                  }
                }
                try {
                  var vpMetaSnap = document.querySelector('meta[name="viewport"]');
                  if (vpMetaSnap && !vpMetaSnap.getAttribute('data-wde-orig-viewport')) {
                    vpMetaSnap.setAttribute('data-wde-orig-viewport', vpMetaSnap.getAttribute('content') || '');
                  }
                } catch (eSnap) {}

                var styleEl = document.getElementById('wde-web-reader-style');
                if (!styleEl) {
                  styleEl = document.createElement('style');
                  styleEl.id = 'wde-web-reader-style';
                  head.appendChild(styleEl);
                }

                var oldBackdrop = document.getElementById('wde-paper-backdrop');
                var oldCanvasOverlay = document.getElementById('wde-canvas-paper-overlay');

                if (isCanvasOrImagePage) {
                  teardownPaged();
                  if (oldBackdrop && oldBackdrop.parentNode) oldBackdrop.parentNode.removeChild(oldBackdrop);
                  styleEl.textContent = '#wde-canvas-paper-overlay { ' + `$escapedCanvasOverlayCss` + ' }';
                  if (document.body) {
                    var overlay = oldCanvasOverlay;
                    if (!overlay) {
                      overlay = document.createElement('div');
                      overlay.id = 'wde-canvas-paper-overlay';
                      overlay.setAttribute('aria-hidden', 'true');
                      document.body.appendChild(overlay);
                    }
                  }
                  return 'APPLIED_CANVAS_MULTIPLY';
                }

                if (oldCanvasOverlay && oldCanvasOverlay.parentNode) oldCanvasOverlay.parentNode.removeChild(oldCanvasOverlay);
                styleEl.textContent = `$escapedCss`;
                if (document.body) {
                  var backdrop = oldBackdrop;
                  if (!backdrop) {
                    backdrop = document.createElement('div');
                    backdrop.id = 'wde-paper-backdrop';
                    backdrop.setAttribute('aria-hidden', 'true');
                    document.body.insertBefore(backdrop, document.body.firstChild);
                  }
                }

                var wantHorizontal = ${if (isHorizontalMode) "true" else "false"};
                var pageEffect = '$effectKey';
                var turnMs = $turnDurationMs;
                var sideMarginPx = $pageMarginPx;

                if (!wantHorizontal) {
                  teardownPaged();
                  return 'APPLIED_DOM_VERTICAL';
                }

                // ---- Horizontal Paginated Reader Engine (non-destructive overlay) ----
                var findChapterContainer = function() {
                  var selectors = [
                    '#chapter-c', '.chapter-c', '#chapter-content', '.chapter-content',
                    '.chapter-body', '#vung_doc', '#content_chap', '#chapter_content',
                    '.reading-content', '.chapter-text', '.box-chap', '.nh-read__content',
                    '#article', '.entry-content', '.post-content', '.story-content',
                    'article', 'main'
                  ];
                  for (var s = 0; s < selectors.length; s++) {
                    var nodes = document.querySelectorAll(selectors[s]);
                    for (var k = 0; k < nodes.length; k++) {
                      var el = nodes[k];
                      if (!el || el.id === 'wde-paged-overlay' || el.closest('#wde-paged-overlay')) continue;
                      var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                      if (txt.length >= 260) return el;
                    }
                  }
                  var best = null;
                  var bestScore = 0;
                  var candidates = document.querySelectorAll('div, section');
                  for (var i = 0; i < candidates.length; i++) {
                    var c = candidates[i];
                    if (!c || c.id === 'wde-paged-overlay' || c.closest('#wde-paged-overlay')) continue;
                    var pCount = c.querySelectorAll('p').length;
                    var tLen = (c.innerText || '').replace(/\s+/g, ' ').trim().length;
                    if (tLen >= 400 && tLen < 250000) {
                      var score = pCount * 40 + Math.min(tLen, 8000) - (c.querySelectorAll('a').length * 35);
                      if (score > bestScore) {
                        bestScore = score;
                        best = c;
                      }
                    }
                  }
                  return best;
                };

                var findNavLink = function(isNext) {
                  var nextRe = /(chương\s*(sau|tiếp|kế)|tiếp\s*theo|next\s*chapter|next\s*page|trang\s*sau|»|›)/i;
                  var prevRe = /(chương\s*trước|quay\s*lại|prev(ious)?\s*chapter|prev(ious)?\s*page|trang\s*trước|«|‹)/i;
                  var idNextRe = /(next[_-]?chap|chap[_-]?next|btn[_-]?next|nextChapter)/i;
                  var idPrevRe = /(prev[_-]?chap|chap[_-]?prev|btn[_-]?prev|prevChapter)/i;
                  var links = document.querySelectorAll('a[href], button');
                  for (var i = 0; i < links.length; i++) {
                    var el = links[i];
                    if (el.closest('#wde-paged-overlay')) continue;
                    var label = ((el.innerText || el.textContent || '') + ' ' + (el.getAttribute('title') || '')).trim();
                    var idCls = (el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '');
                    if (isNext && (idNextRe.test(idCls) || (label.length <= 40 && nextRe.test(label)))) {
                      if (el.tagName === 'A' && (!el.getAttribute('href') || el.getAttribute('href') === '#')) continue;
                      return el;
                    }
                    if (!isNext && (idPrevRe.test(idCls) || (label.length <= 40 && prevRe.test(label)))) {
                      if (el.tagName === 'A' && (!el.getAttribute('href') || el.getAttribute('href') === '#')) continue;
                      return el;
                    }
                  }
                  return null;
                };

                var container = findChapterContainer();
                if (!container) {
                  teardownPaged();
                  return 'APPLIED_DOM_NO_CHAPTER_FALLBACK';
                }

                var existingPageIndex = 0;
                if (window.__wdePagedState && window.__wdePagedState.url === window.location.href) {
                  existingPageIndex = window.__wdePagedState.page || 0;
                }
                teardownPaged();

                var ov = document.createElement('div');
                ov.id = 'wde-paged-overlay';
                var stage = document.createElement('div');
                stage.id = 'wde-paged-stage';
                var track = document.createElement('div');
                track.id = 'wde-paged-track';
                var cols = document.createElement('div');
                cols.id = 'wde-paged-columns';
                var fxVeil = document.createElement('div');
                fxVeil.id = 'wde-paged-fx-veil';
                var footer = document.createElement('div');
                footer.id = 'wde-paged-footer';

                // Extract chapter title
                var titleNode = document.querySelector('h1, .chapter-title, .chapter-name, h2.chapter-title');
                var titleText = titleNode ? (titleNode.innerText || '').trim() : '';
                if (titleText && titleText.length <= 180) {
                  var h1 = document.createElement('h1');
                  h1.className = 'wde-paged-title';
                  h1.textContent = titleText;
                  cols.appendChild(h1);
                }

                // Extract clean paragraphs & images from chapter container
                var addedCount = 0;
                var rawParagraphs = container.querySelectorAll('p');
                if (rawParagraphs.length >= 2) {
                  for (var pi = 0; pi < rawParagraphs.length; pi++) {
                    var pn = rawParagraphs[pi];
                    var imgsInP = pn.querySelectorAll('img');
                    for (var im = 0; im < imgsInP.length; im++) {
                      var src = imgsInP[im].currentSrc || imgsInP[im].src;
                      if (src) {
                        var imgEl = document.createElement('img');
                        imgEl.className = 'wde-paged-img';
                        imgEl.src = src;
                        cols.appendChild(imgEl);
                        addedCount++;
                      }
                    }
                    var pt = (pn.innerText || '').replace(/\s+/g, ' ').trim();
                    if (pt.length > 0) {
                      var pEl = document.createElement('p');
                      pEl.className = 'wde-paged-p';
                      pEl.textContent = pt;
                      cols.appendChild(pEl);
                      addedCount++;
                    }
                  }
                }
                if (addedCount < 2) {
                  var rawText = (container.innerText || '').replace(/\r/g, '');
                  var lines = rawText.split(/\n+/);
                  for (var li = 0; li < lines.length; li++) {
                    var line = lines[li].trim();
                    if (line.length > 0 && line !== titleText) {
                      var lp = document.createElement('p');
                      lp.className = 'wde-paged-p';
                      lp.textContent = line;
                      cols.appendChild(lp);
                      addedCount++;
                    }
                  }
                }
                if (addedCount === 0) {
                  return 'APPLIED_DOM_EMPTY_FALLBACK';
                }

                var prevLinkEl = findNavLink(false);
                var nextLinkEl = findNavLink(true);

                var prevBtn = document.createElement('button');
                prevBtn.className = 'wde-paged-nav-btn';
                prevBtn.textContent = '‹ Trước';
                prevBtn.style.visibility = prevLinkEl ? 'visible' : 'hidden';
                prevBtn.addEventListener('click', function(e) {
                  e.stopPropagation();
                  if (prevLinkEl) prevLinkEl.click();
                });

                var pageIndicator = document.createElement('span');
                pageIndicator.id = 'wde-paged-counter';
                pageIndicator.textContent = 'Trang 1 / 1';

                var nextBtn = document.createElement('button');
                nextBtn.className = 'wde-paged-nav-btn';
                nextBtn.textContent = 'Sau ›';
                nextBtn.style.visibility = nextLinkEl ? 'visible' : 'hidden';
                nextBtn.addEventListener('click', function(e) {
                  e.stopPropagation();
                  if (nextLinkEl) nextLinkEl.click();
                });

                footer.appendChild(prevBtn);
                footer.appendChild(pageIndicator);
                footer.appendChild(nextBtn);

                track.appendChild(cols);
                stage.appendChild(track);
                stage.appendChild(fxVeil);
                ov.appendChild(stage);
                ov.appendChild(footer);

                document.documentElement.classList.add('wde-paged-lock');
                document.body.classList.add('wde-paged-lock');
                document.body.appendChild(ov);

                var currentPage = 0;
                var totalPages = 1;
                var pageStepWidth = window.innerWidth || 360;
                var animTimer = null;

                var layoutColumns = function(preserveRatio) {
                  var stageW = stage.clientWidth || window.innerWidth || 360;
                  var innerW = Math.max(180, stageW - sideMarginPx * 2);
                  var gap = Math.max(16, sideMarginPx * 2);
                  pageStepWidth = innerW + gap;
                  cols.style.paddingLeft = sideMarginPx + 'px';
                  cols.style.paddingRight = sideMarginPx + 'px';
                  cols.style.columnWidth = innerW + 'px';
                  cols.style.webkitColumnWidth = innerW + 'px';
                  cols.style.columnGap = gap + 'px';
                  cols.style.webkitColumnGap = gap + 'px';
                  var prevTotal = totalPages;
                  var scrollW = cols.scrollWidth || stageW;
                  totalPages = Math.max(1, Math.round((scrollW - sideMarginPx * 2 + gap) / pageStepWidth));
                  if (preserveRatio && prevTotal > 1) {
                    currentPage = Math.min(totalPages - 1, Math.max(0, Math.round((currentPage / (prevTotal - 1)) * (totalPages - 1))));
                  } else {
                    currentPage = Math.min(totalPages - 1, Math.max(0, currentPage));
                  }
                  applyTransformImmediate(0);
                  updateCounter();
                };

                var updateCounter = function() {
                  pageIndicator.textContent = 'Trang ' + (currentPage + 1) + ' / ' + totalPages;
                  window.__wdePagedState = { url: window.location.href, page: currentPage, total: totalPages };
                };

                var applyTransformImmediate = function(dragDx) {
                  cols.style.transition = 'none';
                  track.style.transition = 'none';
                  track.style.opacity = '1';
                  track.style.transform = 'none';
                  cols.style.transform = 'translate3d(' + (-(currentPage * pageStepWidth) + dragDx) + 'px, 0, 0)';
                };

                var goToPage = function(targetPage, dir) {
                  if (targetPage < 0) {
                    if (prevLinkEl) prevLinkEl.click();
                    return;
                  }
                  if (targetPage >= totalPages) {
                    if (nextLinkEl) nextLinkEl.click();
                    return;
                  }
                  if (animTimer) { clearTimeout(animTimer); animTimer = null; }
                  currentPage = targetPage;
                  updateCounter();

                  if (pageEffect === 'none') {
                    applyTransformImmediate(0);
                    return;
                  }

                  var dur = turnMs + 'ms';
                  var ease = 'cubic-bezier(0.22, 1, 0.36, 1)';
                  var targetX = -(currentPage * pageStepWidth);

                  if (pageEffect === 'fade') {
                    track.style.transition = 'opacity ' + Math.round(turnMs * 0.45) + 'ms ease';
                    track.style.opacity = '0.18';
                    animTimer = setTimeout(function() {
                      cols.style.transition = 'none';
                      cols.style.transform = 'translate3d(' + targetX + 'px, 0, 0)';
                      requestAnimationFrame(function() {
                        track.style.transition = 'opacity ' + Math.round(turnMs * 0.55) + 'ms ease';
                        track.style.opacity = '1';
                      });
                    }, Math.round(turnMs * 0.4));
                    return;
                  }

                  if (pageEffect === 'flip_3d') {
                    var startAngle = dir >= 0 ? 22 : -22;
                    cols.style.transition = 'none';
                    cols.style.transform = 'translate3d(' + targetX + 'px, 0, 0)';
                    track.style.transformOrigin = dir >= 0 ? 'left center' : 'right center';
                    track.style.transition = 'none';
                    track.style.transform = 'rotateY(' + startAngle + 'deg) scale(0.96)';
                    fxVeil.style.transition = 'none';
                    fxVeil.style.background = dir >= 0
                      ? 'linear-gradient(90deg, rgba(0,0,0,0.22) 0%, rgba(0,0,0,0) 45%)'
                      : 'linear-gradient(270deg, rgba(0,0,0,0.22) 0%, rgba(0,0,0,0) 45%)';
                    fxVeil.style.opacity = '1';
                    requestAnimationFrame(function() {
                      track.style.transition = 'transform ' + dur + ' ' + ease;
                      track.style.transform = 'rotateY(0deg) scale(1)';
                      fxVeil.style.transition = 'opacity ' + dur + ' ease';
                      fxVeil.style.opacity = '0';
                    });
                    return;
                  }

                  if (pageEffect === 'page_curl') {
                    cols.style.transition = 'transform ' + dur + ' ' + ease;
                    cols.style.transform = 'translate3d(' + targetX + 'px, 0, 0)';
                    fxVeil.style.transition = 'none';
                    fxVeil.style.background = dir >= 0
                      ? 'linear-gradient(90deg, rgba(0,0,0,0) 0%, rgba(0,0,0,0.16) 46%, rgba(255,255,255,0.28) 52%, rgba(0,0,0,0.22) 58%, rgba(0,0,0,0) 100%)'
                      : 'linear-gradient(270deg, rgba(0,0,0,0) 0%, rgba(0,0,0,0.16) 46%, rgba(255,255,255,0.28) 52%, rgba(0,0,0,0.22) 58%, rgba(0,0,0,0) 100%)';
                    fxVeil.style.transform = dir >= 0 ? 'translateX(45%)' : 'translateX(-45%)';
                    fxVeil.style.opacity = '0.95';
                    requestAnimationFrame(function() {
                      fxVeil.style.transition = 'transform ' + dur + ' ' + ease + ', opacity ' + dur + ' ease';
                      fxVeil.style.transform = dir >= 0 ? 'translateX(-55%)' : 'translateX(55%)';
                      fxVeil.style.opacity = '0';
                    });
                    return;
                  }

                  if (pageEffect === 'cover') {
                    cols.style.transition = 'transform ' + dur + ' ' + ease;
                    cols.style.transform = 'translate3d(' + targetX + 'px, 0, 0)';
                    fxVeil.style.transition = 'none';
                    fxVeil.style.background = 'rgba(0,0,0,0.12)';
                    fxVeil.style.opacity = '1';
                    requestAnimationFrame(function() {
                      fxVeil.style.transition = 'opacity ' + dur + ' ease';
                      fxVeil.style.opacity = '0';
                    });
                    return;
                  }

                  // Default: slide
                  cols.style.transition = 'transform ' + dur + ' ' + ease;
                  cols.style.transform = 'translate3d(' + targetX + 'px, 0, 0)';
                };

                var touchStartX = 0;
                var touchStartY = 0;
                var touchStartTime = 0;
                var isDraggingHoriz = false;
                var lastDx = 0;

                var onTouchStart = function(e) {
                  if (!e.touches || e.touches.length !== 1) return;
                  touchStartX = e.touches[0].clientX;
                  touchStartY = e.touches[0].clientY;
                  touchStartTime = Date.now();
                  isDraggingHoriz = false;
                  lastDx = 0;
                };

                var onTouchMove = function(e) {
                  if (!e.touches || e.touches.length !== 1) return;
                  var dx = e.touches[0].clientX - touchStartX;
                  var dy = e.touches[0].clientY - touchStartY;
                  if (!isDraggingHoriz && Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy) * 1.25) {
                    isDraggingHoriz = true;
                  }
                  if (isDraggingHoriz) {
                    e.preventDefault();
                    lastDx = dx;
                    if (pageEffect !== 'none' && pageEffect !== 'fade') {
                      applyTransformImmediate(dx * 0.65);
                    }
                  }
                };

                var onTouchEnd = function(e) {
                  var elapsed = Date.now() - touchStartTime;
                  if (isDraggingHoriz) {
                    isDraggingHoriz = false;
                    if (lastDx <= -36) {
                      goToPage(currentPage + 1, 1);
                    } else if (lastDx >= 36) {
                      goToPage(currentPage - 1, -1);
                    } else {
                      goToPage(currentPage, 0);
                    }
                    return;
                  }
                  if (elapsed < 320 && e.changedTouches && e.changedTouches.length === 1) {
                    var tx = e.changedTouches[0].clientX;
                    var ty = e.changedTouches[0].clientY;
                    if (Math.abs(tx - touchStartX) < 14 && Math.abs(ty - touchStartY) < 14) {
                      var w = stage.clientWidth || window.innerWidth || 360;
                      if (tx >= w * 0.68) {
                        goToPage(currentPage + 1, 1);
                      } else if (tx <= w * 0.32) {
                        goToPage(currentPage - 1, -1);
                      }
                    }
                  }
                };

                var onResize = function() { layoutColumns(true); };

                stage.addEventListener('touchstart', onTouchStart, { passive: true });
                stage.addEventListener('touchmove', onTouchMove, { passive: false });
                stage.addEventListener('touchend', onTouchEnd, { passive: true });
                window.addEventListener('resize', onResize);

                window.__wdePagedCleanup = function() {
                  stage.removeEventListener('touchstart', onTouchStart);
                  stage.removeEventListener('touchmove', onTouchMove);
                  stage.removeEventListener('touchend', onTouchEnd);
                  window.removeEventListener('resize', onResize);
                  if (animTimer) clearTimeout(animTimer);
                };

                currentPage = existingPageIndex;
                layoutColumns(false);
                if (document.fonts && document.fonts.ready) {
                  document.fonts.ready.then(function() { layoutColumns(true); }).catch(function() {});
                }
                setTimeout(function() { layoutColumns(true); }, 180);

                return 'APPLIED_DOM_HORIZONTAL';
              } catch (e) {
                return 'ERR:' + (e && e.message ? e.message : String(e));
              }
            })();
        """.trimIndent()
    }

    /**
     * Áp dụng tỉ lệ duyệt web thường 95% (thu gọn đều chữ, icon & bố cục) và chặn tự động phóng to chữ
     * trên trình duyệt WDE khi KHÔNG bật Chế độ Đọc web.
     */
    val APPLY_NORMAL_BROWSE_SCALE_JS: String = """
        (function() {
          try {
            var head = document.head || document.documentElement;
            if (!head) return 'NO_HEAD';
            if (document.getElementById('wde-web-reader-style')) return 'READER_ACTIVE';
            var styleEl = document.getElementById('$NORMAL_BROWSE_STYLE_ID');
            if (!styleEl) {
              styleEl = document.createElement('style');
              styleEl.id = '$NORMAL_BROWSE_STYLE_ID';
              head.appendChild(styleEl);
            }
            styleEl.textContent =
              'html { zoom: $NORMAL_BROWSE_SCALE_CSS !important; -webkit-text-size-adjust: 100% !important; text-size-adjust: 100% !important; }';
            return 'APPLIED_NORMAL_95';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()

    /**
     * Gỡ bỏ hoàn toàn mọi CSS/font/nền của Chế độ Đọc web trên tài liệu chính & iframe cùng nguồn,
     * đặt lại tỉ lệ zoom viewport nếu bị trình duyệt tự phóng to theo cỡ chữ đọc, và khôi phục ngay
     * giao diện duyệt web gốc ở mức chuẩn 95%.
     */
    val REMOVE_READER_MODE_JS: String = """
        (function() {
          try {
            var cleanDoc = function(doc) {
              if (!doc) return;
              var removeAll = function(sel) {
                var nodes = doc.querySelectorAll(sel);
                for (var i = 0; i < nodes.length; i++) {
                  if (nodes[i] && nodes[i].parentNode) {
                    nodes[i].parentNode.removeChild(nodes[i]);
                  }
                }
              };
              removeAll('#wde-paged-overlay');
              removeAll('#wde-web-reader-style');
              removeAll('#wde-paper-backdrop');
              removeAll('#wde-canvas-paper-overlay');
              if (doc.documentElement) {
                doc.documentElement.classList.remove('wde-paged-lock');
                doc.documentElement.style.removeProperty('zoom');
                doc.documentElement.style.removeProperty('font-size');
              }
              if (doc.body) {
                doc.body.classList.remove('wde-paged-lock');
                doc.body.style.removeProperty('zoom');
                doc.body.style.removeProperty('font-size');
              }
            };

            if (window.__wdePagedCleanup) {
              window.__wdePagedCleanup();
              window.__wdePagedCleanup = null;
            }
            cleanDoc(document);

            try {
              var frames = document.querySelectorAll('iframe');
              for (var f = 0; f < frames.length; f++) {
                try {
                  if (frames[f].contentDocument) cleanDoc(frames[f].contentDocument);
                } catch (eF) {}
              }
            } catch (eFrames) {}

            // Áp dụng lại ngay tỉ lệ duyệt web chuẩn 95% và chặn Text Autosizer phóng to sót lại từ chế độ đọc
            var head = document.head || document.documentElement;
            if (head) {
              var normStyle = document.getElementById('$NORMAL_BROWSE_STYLE_ID');
              if (!normStyle) {
                normStyle = document.createElement('style');
                normStyle.id = '$NORMAL_BROWSE_STYLE_ID';
                head.appendChild(normStyle);
              }
              normStyle.textContent =
                'html { zoom: $NORMAL_BROWSE_SCALE_CSS !important; -webkit-text-size-adjust: 100% !important; text-size-adjust: 100% !important; }';
            }

            // Nếu WebView bị phóng to visualViewport do đổi cỡ chữ lớn trong Chế độ Đọc web -> ép đặt lại scale 1.0 rồi trả viewport gốc
            try {
              var vv = window.visualViewport;
              var vpMeta = document.querySelector('meta[name="viewport"]');
              if (vpMeta) {
                var origContent = vpMeta.getAttribute('data-wde-orig-viewport');
                if (origContent === null) {
                  origContent = vpMeta.getAttribute('content') || '';
                }
                if (vv && vv.scale && vv.scale > 1.01) {
                  var stripped = origContent
                    .replace(/,?\s*(initial-scale|maximum-scale|minimum-scale)\s*=\s*[^,]+/gi, '')
                    .replace(/^[\s,]+|[\s,]+$/g, '');
                  var resetContent = (stripped ? stripped + ', ' : 'width=device-width, ') + 'initial-scale=1.0, maximum-scale=1.0';
                  vpMeta.setAttribute('content', resetContent);
                  requestAnimationFrame(function() {
                    requestAnimationFrame(function() {
                      if (vpMeta && vpMeta.parentNode) {
                        vpMeta.setAttribute('content', origContent);
                      }
                    });
                  });
                } else if (vpMeta.getAttribute('data-wde-orig-viewport') !== null) {
                  vpMeta.setAttribute('content', origContent);
                }
              }
            } catch (eVp) {}

            if (document.documentElement) {
              void document.documentElement.offsetHeight;
            }
            return 'REMOVED_AND_RESET_95';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()
}
