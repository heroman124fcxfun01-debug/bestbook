package com.example.wde

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPreferences
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * Cấu hình giao diện Chế độ Đọc Sách trực tiếp trên trang Web (WebView Online Reader Mode).
 */
data class WdeWebReaderConfig(
    val enabled: Boolean = false,
    val paperTheme: ReaderPaperTheme = ReaderPaperTheme.BOOK_BROWN,
    val fontId: String = "literata",
    val fontSizeSp: Float = 18f,
    val customFontPath: String? = null,
    val fontWeight: ReaderFontWeight = ReaderFontWeight.REGULAR
)

/**
 * Hỗ trợ tiêm giao diện Đọc Sách trực tiếp vào trang web đang mở trong WebView:
 * - Cung cấp font `.ttf`/`.otf` offline (tích hợp sẵn & font người dùng nhập) và ảnh nền giấy
 *   thông qua route cùng nguồn `/__wde_local_asset__/...` (vượt mọi rào cản CORS/CSP, không tốn RAM Base64).
 * - Đổi trực tiếp nền trang web sang màu giấy hoặc kết cấu giấy sách (Giấy cũ, Ngả vàng, Sách tuổi, Dâu tằm, Giấy cổ hoa văn),
 *   giữ nguyên toàn bộ nút điều hướng & cuộn trang tự nhiên để chữ chạy mượt trên nền giấy.
 */
object WdeWebReaderStyleHelper {

    const val ASSET_PATH_PREFIX = "/__wde_local_asset__/"
    private const val FONT_PATH_PREFIX = "/__wde_local_asset__/font/"
    private const val PAPER_PATH_PREFIX = "/__wde_local_asset__/paper/"

    private val styleRevision = AtomicInteger(1)

    @Volatile
    private var activeCustomFontPaths: Map<String, String> = emptyMap()

    fun updateCustomFonts(customFonts: List<CustomImportedFont>) {
        activeCustomFontPaths = customFonts.associate { it.id to it.filePath }
    }

    fun fromReaderPreferences(
        enabled: Boolean,
        prefs: ReaderPreferences,
        customFonts: List<CustomImportedFont>
    ): WdeWebReaderConfig {
        updateCustomFonts(customFonts)
        val customPath = customFonts.firstOrNull { it.id == prefs.fontId }?.filePath
        return WdeWebReaderConfig(
            enabled = enabled,
            paperTheme = prefs.paperTheme,
            fontId = prefs.fontId,
            fontSizeSp = prefs.fontSizeSp.coerceIn(13f, 36f),
            customFontPath = customPath,
            fontWeight = prefs.fontWeight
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

    private fun resolvePalette(theme: ReaderPaperTheme): PaperWebPalette = when (theme) {
        ReaderPaperTheme.CLASSIC_SAMPLE,
        ReaderPaperTheme.CUSTOM_IMAGE -> PaperWebPalette(
            bgHex = "#EAE0CC",
            inkHex = "#0D0D0D",
            linkHex = "#6B3F1D",
            borderRgba = "rgba(13, 13, 13, 0.20)",
            veilRgba = "rgba(234, 224, 204, 0.08)",
            drawableRes = R.drawable.img_paper_mulberry_book,
            mimeType = "image/jpeg"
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
    }

    /** Chọn đúng file tĩnh theo độ đậm (font tĩnh không tự đổi nét, nên phải đổi sang file khác). */
    private fun weightVariantId(fontId: String, weight: ReaderFontWeight): String {
        val suffix = when (weight) {
            ReaderFontWeight.LIGHT -> "_light"
            ReaderFontWeight.SEMI_BOLD -> "_semibold"
            ReaderFontWeight.REGULAR -> ""
        }
        return when (fontId) {
            "spectral", "ibm_plex_serif" -> when (weight) {
                ReaderFontWeight.LIGHT -> "${fontId}_extralight"
                ReaderFontWeight.REGULAR -> "${fontId}_light"
                ReaderFontWeight.SEMI_BOLD -> "${fontId}_semibold"
            }
            "literata", "merriweather", "noto_serif" -> fontId + suffix
            else -> fontId
        }
    }

    private fun resolveBuiltInFontRes(fontId: String): Int? = when (fontId) {
        "literata" -> R.font.literata
        "literata_light" -> R.font.literata_light
        "literata_semibold" -> R.font.literata_semibold
        "merriweather_light" -> R.font.merriweather_light
        "merriweather_semibold" -> R.font.merriweather_semibold
        "noto_serif_light" -> R.font.noto_serif_light
        "noto_serif_semibold" -> R.font.noto_serif_semibold
        "merriweather" -> R.font.merriweather
        "lora" -> R.font.lora
        "noto_serif" -> R.font.noto_serif
        "roboto" -> R.font.roboto
        "be_vietnam_pro" -> R.font.be_vietnam_pro
        "source_serif_4" -> R.font.source_serif_4
        "newsreader" -> R.font.newsreader
        "crimson_pro" -> R.font.crimson_pro
        "petrona" -> R.font.petrona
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
     * Phục vụ trực tiếp font `.ttf`/`.otf` & ảnh nền giấy từ tài nguyên cục bộ của app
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

        if (path.startsWith(PAPER_PATH_PREFIX)) {
            val themeKey = path.removePrefix(PAPER_PATH_PREFIX)
                .substringBefore('.')
                .trim()
            if (themeKey.isEmpty() || themeKey.contains("..") || themeKey.contains('/') || themeKey.contains('\\')) {
                return null
            }
            val theme = ReaderPaperTheme.fromKey(themeKey)
            val palette = resolvePalette(theme)
            val resId = palette.drawableRes ?: return null
            return runCatching {
                val stream = context.resources.openRawResource(resId)
                WebResourceResponse(palette.mimeType, null, 200, "OK", headers, stream)
            }.getOrNull()
        }

        return null
    }

    /**
     * Tạo đoạn JavaScript tiêm trực tiếp nền giấy, màu chữ, cỡ chữ & font chữ vào trang web hiện tại.
     */
    fun buildApplyReaderModeJs(config: WdeWebReaderConfig): String {
        val palette = resolvePalette(config.paperTheme)
        val rev = styleRevision.incrementAndGet()
        val fontSizePx = config.fontSizeSp.coerceIn(13f, 36f)
        val headingH1Px = (fontSizePx * 1.32f).coerceAtMost(42f)
        val headingH2Px = (fontSizePx * 1.18f).coerceAtMost(36f)
        val fontExt = if (config.customFontPath?.lowercase()?.endsWith(".otf") == true) "otf" else "ttf"
        val fontFormat = if (fontExt == "otf") "opentype" else "truetype"
        val weightVariantId = weightVariantId(config.fontId, config.fontWeight)
        val cssWeight = config.fontWeight.numericWeight
        val fontUrl = "${FONT_PATH_PREFIX}${Uri.encode(weightVariantId)}.$fontExt?v=$rev"
        val fontFaceName = "WdeReaderFont_$rev"

        val isTexturedSolidPaper = config.paperTheme in setOf(
            ReaderPaperTheme.BOOK_BROWN,
            ReaderPaperTheme.WARM_CREAM,
            ReaderPaperTheme.PURE_WHITE,
            ReaderPaperTheme.EINK_WHITE
        )
        val paperBgCss = if (palette.drawableRes != null) {
            val ext = if (palette.mimeType == "image/png") "png" else "jpg"
            val paperUrl = "${PAPER_PATH_PREFIX}${config.paperTheme.storageKey}.$ext?v=$rev"
            val scaleRule = if (palette.zoomPercent > 100) {
                "transform: scale(${palette.zoomPercent / 100f});"
            } else {
                ""
            }
            """
                background-color: ${palette.bgHex} !important;
                background-image: linear-gradient(${palette.veilRgba}, ${palette.veilRgba}), url('$paperUrl') !important;
                background-size: cover !important;
                background-position: center center !important;
                background-repeat: no-repeat !important;
                box-shadow: inset 0 0 42px rgba(45, 32, 16, 0.14) !important;
                $scaleRule
            """.trimIndent()
        } else if (isTexturedSolidPaper) {
            val grainSvg = "data:image/svg+xml,%3Csvg xmlns=%27http://www.w3.org/2000/svg%27 width=%27140%27 height=%27140%27%3E%3Cfilter id=%27n%27%3E%3CfeTurbulence type=%27fractalNoise%27 baseFrequency=%270.82%27 numOctaves=%273%27 stitchTiles=%27stitch%27/%3E%3C/filter%3E%3Crect width=%27100%25%27 height=%27100%25%27 filter=%27url(%23n)%27 opacity=%270.075%27/%3E%3C/svg%3E"
            """
                background-color: ${palette.bgHex} !important;
                background-image: url("$grainSvg") !important;
                background-repeat: repeat !important;
                box-shadow: inset 0 0 48px ${palette.veilRgba}, inset 0 0 18px ${palette.veilRgba} !important;
            """.trimIndent()
        } else {
            "background-color: ${palette.bgHex} !important; background-image: none !important;"
        }

        val css = """
            @font-face {
              font-family: '$fontFaceName';
              src: url('$fontUrl') format('$fontFormat');
              font-weight: $cssWeight;
              font-style: normal;
              font-display: swap;
            }
            html {
              background-color: ${palette.bgHex} !important;
              background-image: none !important;
            }
            body {
              background: transparent !important;
              background-color: transparent !important;
              background-image: none !important;
              color: ${palette.inkHex} !important;
              font-family: '$fontFaceName', Georgia, serif !important;
              font-weight: $cssWeight !important;
              position: relative !important;
              z-index: 1 !important;
            }
            #wde-paper-backdrop {
              position: fixed !important;
              inset: 0 !important;
              width: 100vw !important;
              height: 100vh !important;
              z-index: -1 !important;
              pointer-events: none !important;
              $paperBgCss
            }
            body main, body article, body section, body div:not(#wde-paper-backdrop),
            body header, body footer, body nav, body aside, body ul, body ol, body li,
            body p, body span, body blockquote, body table, body tr, body td {
              background-color: transparent !important;
              background-image: none !important;
              color: ${palette.inkHex} !important;
              border-color: ${palette.borderRgba} !important;
            }
            body :not(i):not(svg):not(path):not(code):not(pre):not(.fa):not(.fas):not(.far):not(.fab):not(.glyphicon):not(.material-icons):not([class*="icon-"]):not([class*="fa-"]) {
              font-family: '$fontFaceName', serif !important;
              font-weight: $cssWeight !important;
            }
            body h1, body h2, body h3, body h4, body h5, body h6, body b, body strong, body th {
              font-weight: $cssWeight !important;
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
              line-height: 1.72 !important;
              color: ${palette.inkHex} !important;
              text-shadow: none !important;
            }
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
        """.trimIndent()

        val canvasOverlayCss = if (config.paperTheme == ReaderPaperTheme.DARK_NIGHT) {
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

                var styleEl = document.getElementById('wde-web-reader-style');
                if (!styleEl) {
                  styleEl = document.createElement('style');
                  styleEl.id = 'wde-web-reader-style';
                  head.appendChild(styleEl);
                }

                var oldBackdrop = document.getElementById('wde-paper-backdrop');
                var oldCanvasOverlay = document.getElementById('wde-canvas-paper-overlay');

                if (isCanvasOrImagePage) {
                  // Trang sách vẽ bằng Canvas / ảnh chụp / khóa copy: giữ nguyên nội dung hiển thị
                  // và phủ lớp kết cấu giấy ấm lên trên với pointer-events: none; mix-blend-mode: multiply;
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
                } else {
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
                  return 'APPLIED_DOM';
                }
              } catch (e) {
                return 'ERR:' + (e && e.message ? e.message : String(e));
              }
            })();
        """.trimIndent()
    }

    val REMOVE_READER_MODE_JS: String = """
        (function() {
          try {
            var styleEl = document.getElementById('wde-web-reader-style');
            if (styleEl && styleEl.parentNode) styleEl.parentNode.removeChild(styleEl);
            var backdrop = document.getElementById('wde-paper-backdrop');
            if (backdrop && backdrop.parentNode) backdrop.parentNode.removeChild(backdrop);
            var canvasOverlay = document.getElementById('wde-canvas-paper-overlay');
            if (canvasOverlay && canvasOverlay.parentNode) canvasOverlay.parentNode.removeChild(canvasOverlay);
            return 'REMOVED';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()
}
