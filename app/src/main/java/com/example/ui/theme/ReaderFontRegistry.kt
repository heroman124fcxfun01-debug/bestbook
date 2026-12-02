package com.example.ui.theme

import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.CustomImportedFont
import com.example.pipeline.TextCleaningEngine
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Thông tin một font chữ có thể dùng trong trình đọc sách (gồm 19 font chuẩn Unicode tiếng Việt 100% tích hợp sẵn và font người dùng nhập).
 */
data class ReaderFontOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isCustom: Boolean = false,
    val filePath: String? = null,
    val isSansSerif: Boolean = false
)

/**
 * Quản lý toàn bộ font chữ Offline cho BookReaderScreen:
 * - Bộ 6 font chủ lực hỗ trợ 100% bảng mã tiếng Việt Unicode dựng sẵn:
 *   `Literata`, `Merriweather`, `Lora`, `Noto Serif`, `Roboto`, `Be Vietnam Pro`
 *   cùng 13 font sách in cổ điển & hiện đại tích hợp sẵn.
 * - Mỗi FontFamily đăng ký đầy đủ các bậc độ đậm (`Light`..`ExtraBold`) trên cùng một tệp font chuẩn
 *   để loại bỏ triệt để lỗi font fallback nét đậm / nét nhạt ở các chữ có dấu tiếng Việt.
 * - Hỗ trợ xuất CSS ép ghi đè toàn bộ EPUB (`* { font-family: "[Tên_Font]", serif !important; }`).
 */
object ReaderFontRegistry {

    const val DEFAULT_FONT_ID = "literata"

    private val customFontCache = ConcurrentHashMap<String, FontFamily>()

    private fun buildUniformFontFamily(@FontRes resId: Int): FontFamily = FontFamily(
        Font(resId, FontWeight.Light, FontStyle.Normal),
        Font(resId, FontWeight.Normal, FontStyle.Normal),
        Font(resId, FontWeight.Medium, FontStyle.Normal),
        Font(resId, FontWeight.SemiBold, FontStyle.Normal),
        Font(resId, FontWeight.Bold, FontStyle.Normal),
        Font(resId, FontWeight.ExtraBold, FontStyle.Normal)
    )

    private val literataFamily: FontFamily by lazy { buildUniformFontFamily(R.font.literata) }
    private val merriweatherFamily: FontFamily by lazy { buildUniformFontFamily(R.font.merriweather) }
    private val loraFamily: FontFamily by lazy { buildUniformFontFamily(R.font.lora) }
    private val notoSerifFamily: FontFamily by lazy { buildUniformFontFamily(R.font.noto_serif) }
    private val robotoFamily: FontFamily by lazy { buildUniformFontFamily(R.font.roboto) }
    private val beVietnamProFamily: FontFamily by lazy { buildUniformFontFamily(R.font.be_vietnam_pro) }

    private val sourceSerif4Family: FontFamily by lazy { buildUniformFontFamily(R.font.source_serif_4) }
    private val newsreaderFamily: FontFamily by lazy { buildUniformFontFamily(R.font.newsreader) }
    private val crimsonProFamily: FontFamily by lazy { buildUniformFontFamily(R.font.crimson_pro) }
    private val bitterFamily: FontFamily by lazy { buildUniformFontFamily(R.font.bitter) }
    private val ebGaramondFamily: FontFamily by lazy { buildUniformFontFamily(R.font.eb_garamond) }
    private val spectralFamily: FontFamily by lazy { buildUniformFontFamily(R.font.spectral) }
    private val alegreyaFamily: FontFamily by lazy { buildUniformFontFamily(R.font.alegreya) }
    private val vollkornFamily: FontFamily by lazy { buildUniformFontFamily(R.font.vollkorn) }
    private val ibmPlexSerifFamily: FontFamily by lazy { buildUniformFontFamily(R.font.ibm_plex_serif) }
    private val cormorantGaramondFamily: FontFamily by lazy { buildUniformFontFamily(R.font.cormorant_garamond) }
    private val patrickHandFamily: FontFamily by lazy { buildUniformFontFamily(R.font.patrick_hand) }
    private val libreBaskervilleFamily: FontFamily by lazy { buildUniformFontFamily(R.font.libre_baskerville) }
    private val philosopherFamily: FontFamily by lazy { buildUniformFontFamily(R.font.philosopher) }

    val builtInFonts: List<ReaderFontOption> = listOf(
        ReaderFontOption(
            id = "literata",
            displayName = "Literata",
            subtitle = "Chuẩn sách điện tử 100% tiếng Việt, đồng nhất nét"
        ),
        ReaderFontOption(
            id = "merriweather",
            displayName = "Merriweather",
            subtitle = "Sách in tiếng Việt rõ nét, dấu thanh cân đối"
        ),
        ReaderFontOption(
            id = "lora",
            displayName = "Lora",
            subtitle = "Tiểu thuyết văn học mềm mại, chuẩn Unicode Việt"
        ),
        ReaderFontOption(
            id = "noto_serif",
            displayName = "Noto Serif",
            subtitle = "Chuẩn Unicode Google, không lệch nét chữ có dấu"
        ),
        ReaderFontOption(
            id = "roboto",
            displayName = "Roboto",
            subtitle = "Không chân hiện đại, sắc nét chuẩn bảng mã Việt",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "be_vietnam_pro",
            displayName = "Be Vietnam Pro",
            subtitle = "Thiết kế riêng cho tiếng Việt, dấu cực chuẩn",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "source_serif_4",
            displayName = "Source Serif 4",
            subtitle = "Chuẩn sách in xuất bản (Adobe), nét thanh rõ"
        ),
        ReaderFontOption(
            id = "newsreader",
            displayName = "Newsreader",
            subtitle = "Chuẩn máy đọc sách dài (kiểu Bookerly), êm mắt"
        ),
        ReaderFontOption(
            id = "crimson_pro",
            displayName = "Crimson Pro",
            subtitle = "Chuẩn sách in cổ điển thanh thoát, nhẹ mắt"
        ),
        ReaderFontOption(
            id = "bitter",
            displayName = "Bitter",
            subtitle = "Chuẩn máy đọc sách E-Ink (kiểu Caecilia)"
        ),
        ReaderFontOption(
            id = "eb_garamond",
            displayName = "EB Garamond",
            subtitle = "Chữ sách in cổ điển châu Âu sang trọng"
        ),
        ReaderFontOption(
            id = "cormorant_garamond",
            displayName = "Cormorant Garamond",
            subtitle = "Chữ văn học cổ điển thanh mảnh, tinh tế"
        ),
        ReaderFontOption(
            id = "libre_baskerville",
            displayName = "Libre Baskerville",
            subtitle = "Chữ sách in cổ điển rõ nét, cân đối"
        ),
        ReaderFontOption(
            id = "philosopher",
            displayName = "Philosopher",
            subtitle = "Chữ cổ điển giàu cá tính, thanh lịch"
        ),
        ReaderFontOption(
            id = "patrick_hand",
            displayName = "Patrick Hand",
            subtitle = "Chữ viết tay tự nhiên, gần gũi dễ đọc"
        ),
        ReaderFontOption(
            id = "spectral",
            displayName = "Spectral",
            subtitle = "Chữ sách hiện đại êm mắt trên màn hình"
        ),
        ReaderFontOption(
            id = "alegreya",
            displayName = "Alegreya",
            subtitle = "Chữ văn học in sách, nhịp đọc tự nhiên"
        ),
        ReaderFontOption(
            id = "vollkorn",
            displayName = "Vollkorn",
            subtitle = "Chữ sách in dày dặn, ấm áp như mực thật"
        ),
        ReaderFontOption(
            id = "ibm_plex_serif",
            displayName = "IBM Plex Serif",
            subtitle = "Chữ sách in hiện đại sắc sảo, dễ quét nhanh"
        )
    )

    fun allFontOptions(customFonts: List<CustomImportedFont>): List<ReaderFontOption> {
        val customOptions = customFonts.map { cf ->
            ReaderFontOption(
                id = cf.id,
                displayName = cf.displayName,
                subtitle = "Font đã nhập (.ttf/.otf)",
                isCustom = true,
                filePath = cf.filePath
            )
        }
        return customOptions + builtInFonts
    }

    fun findFontOption(fontId: String, customFonts: List<CustomImportedFont>): ReaderFontOption {
        return allFontOptions(customFonts).firstOrNull { it.id == fontId }
            ?: builtInFonts.first()
    }

    fun findFontDisplayName(fontId: String, customFonts: List<CustomImportedFont>): String {
        return findFontOption(fontId, customFonts).displayName
    }

    fun isSansSerifFont(fontId: String, customFonts: List<CustomImportedFont> = emptyList()): Boolean {
        return findFontOption(fontId, customFonts).isSansSerif
    }

    /**
     * Sinh đoạn CSS ép ghi đè toàn bộ định dạng font gốc của tệp EPUB / WebView ngay khi người dùng đổi font.
     */
    fun buildEpubFontOverrideCss(
        fontId: String,
        customFonts: List<CustomImportedFont> = emptyList()
    ): String {
        val option = findFontOption(fontId, customFonts)
        return TextCleaningEngine.buildFontOverrideCss(
            fontName = option.displayName,
            isSansSerif = option.isSansSerif
        )
    }

    fun resolveFontFamily(fontId: String, customFonts: List<CustomImportedFont>): FontFamily {
        return when (fontId) {
            "literata" -> literataFamily
            "merriweather" -> merriweatherFamily
            "lora" -> loraFamily
            "noto_serif" -> notoSerifFamily
            "roboto" -> robotoFamily
            "be_vietnam_pro" -> beVietnamProFamily
            "source_serif_4" -> sourceSerif4Family
            "newsreader" -> newsreaderFamily
            "crimson_pro" -> crimsonProFamily
            "bitter" -> bitterFamily
            "eb_garamond" -> ebGaramondFamily
            "cormorant_garamond" -> cormorantGaramondFamily
            "libre_baskerville" -> libreBaskervilleFamily
            "philosopher" -> philosopherFamily
            "patrick_hand" -> patrickHandFamily
            "spectral" -> spectralFamily
            "alegreya" -> alegreyaFamily
            "vollkorn" -> vollkornFamily
            "ibm_plex_serif" -> ibmPlexSerifFamily
            else -> {
                val custom = customFonts.firstOrNull { it.id == fontId }
                if (custom != null) {
                    loadCustomFontFamily(custom.filePath) ?: literataFamily
                } else {
                    literataFamily
                }
            }
        }
    }

    fun loadCustomFontFamily(filePath: String): FontFamily? {
        customFontCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val typeface = Typeface.createFromFile(file)
            val family = FontFamily(typeface)
            customFontCache[filePath] = family
            family
        }.getOrNull()
    }

    fun evictCachedFont(filePath: String) {
        customFontCache.remove(filePath)
    }
}
