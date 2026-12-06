package com.example.ui.theme

import android.graphics.Typeface
import android.os.Build
import androidx.annotation.FontRes
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.ReaderFontWeight
import com.example.pipeline.TextCleaningEngine
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

/**
 * Thông tin một font chữ dùng trong trình đọc sách (PHẦN 2):
 * Bộ 6 font chữ sách in hỗ trợ đầy đủ 100% bảng mã tiếng Việt mở rộng (Latin Extended Additional)
 * kèm đủ 5 biến thể độ đậm (300..700) và font người dùng tự nhập (.ttf / .otf).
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
 * Quản lý toàn bộ font chữ Offline cho BookReaderScreen (PHẦN 2):
 * - 6 font sách in chuẩn 100% tiếng Việt Latin Extended Additional (đ, ă, â, ê, ô, ơ, ư... đồng nhất độ dày nét tuyệt đối):
 *   `Literata` (mặc định), `Noto Serif`, `Merriweather`, `Lora`, `Be Vietnam Pro`, `Roboto`.
 * - Mỗi font gắn riêng từng tệp `.ttf` cho cả 5 bậc độ đậm (`Light 300`, `Regular 400`, `Medium 500`, `SemiBold 600`, `Bold 700`)
 *   cùng biến thể in nghiêng (`Italic 400`) để tiêu đề chương, số trang và chữ nội dung hiển thị chuẩn sách in giấy.
 * - Với font ngoài (.ttf / .otf) người dùng nhập vào: tự phát hiện font biến thiên (`fvar`) hay font tĩnh 1 độ đậm,
 *   và bật cờ `isFakeBoldText` tự động cho font tĩnh khi người dùng chọn `Hơi đậm (600)` hoặc `Đậm (700)`.
 */
object ReaderFontRegistry {

    const val DEFAULT_FONT_ID = "crimson_pro"

    private val customFontCache = ConcurrentHashMap<String, FontFamily>()
    private val customTypefaceCache = ConcurrentHashMap<String, Typeface>()
    private val customVariableFlagCache = ConcurrentHashMap<String, Boolean>()
    private val opticalVariableFamilyCache = ConcurrentHashMap<String, FontFamily>()

    @OptIn(ExperimentalTextApi::class)
    private fun buildVariableSerifFontFamily(
        @FontRes regularRes: Int,
        @FontRes italicRes: Int,
        lightWeight: Int,
        normalWeight: Int,
        semiBoldWeight: Int,
        boldWeight: Int
    ): FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        FontFamily(
            Font(
                resId = regularRes,
                weight = FontWeight.Light,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(lightWeight))
            ),
            Font(
                resId = regularRes,
                weight = FontWeight.Normal,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(normalWeight))
            ),
            Font(
                resId = regularRes,
                weight = FontWeight.Medium,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight((normalWeight + semiBoldWeight) / 2))
            ),
            Font(
                resId = regularRes,
                weight = FontWeight.SemiBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(semiBoldWeight))
            ),
            Font(
                resId = regularRes,
                weight = FontWeight.Bold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(boldWeight))
            ),
            Font(
                resId = regularRes,
                weight = FontWeight.ExtraBold,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(boldWeight))
            ),
            Font(
                resId = italicRes,
                weight = FontWeight.Light,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(lightWeight))
            ),
            Font(
                resId = italicRes,
                weight = FontWeight.Normal,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(normalWeight))
            ),
            Font(
                resId = italicRes,
                weight = FontWeight.SemiBold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(semiBoldWeight))
            ),
            Font(
                resId = italicRes,
                weight = FontWeight.Bold,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(boldWeight))
            )
        )
    } else {
        FontFamily(
            Font(regularRes, FontWeight.Light, FontStyle.Normal),
            Font(regularRes, FontWeight.Normal, FontStyle.Normal),
            Font(regularRes, FontWeight.SemiBold, FontStyle.Normal),
            Font(regularRes, FontWeight.Bold, FontStyle.Normal),
            Font(italicRes, FontWeight.Normal, FontStyle.Italic)
        )
    }

    private val crimsonProFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.crimson_pro,
            italicRes = R.font.crimson_pro_italic,
            lightWeight = 235,
            normalWeight = 330,
            semiBoldWeight = 500,
            boldWeight = 630
        )
    }

    private val ebGaramondFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.eb_garamond,
            italicRes = R.font.eb_garamond_italic,
            lightWeight = 400,
            normalWeight = 420,
            semiBoldWeight = 560,
            boldWeight = 680
        )
    }

    /**
     * Điều chỉnh trục độ dày `wght` theo cỡ chữ (`fontSizeSp`) cho font biến thiên để khi phóng to chữ
     * (24sp–40sp) nét chữ vẫn thanh mảnh, sắc nét như sách in cổ điển chứ không bị thô dày.
     */
    fun resolveFontFamilyForSize(
        fontId: String,
        fontSizeSp: Float,
        customFonts: List<CustomImportedFont>
    ): FontFamily {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && fontId == "crimson_pro") {
            val sizeBucket = (fontSizeSp.coerceIn(12f, 44f) / 2f).toInt()
            val cacheKey = "crimson_pro_$sizeBucket"
            return opticalVariableFamilyCache.getOrPut(cacheKey) {
                val bucketSp = sizeBucket * 2f
                val thinDelta = ((bucketSp - 17f).coerceAtLeast(0f) * 4.5f).toInt().coerceIn(0, 75)
                buildVariableSerifFontFamily(
                    regularRes = R.font.crimson_pro,
                    italicRes = R.font.crimson_pro_italic,
                    lightWeight = (255 - thinDelta).coerceIn(200, 255),
                    normalWeight = (340 - thinDelta).coerceIn(250, 340),
                    semiBoldWeight = (510 - thinDelta / 2).coerceIn(440, 510),
                    boldWeight = (630 - thinDelta / 2).coerceIn(560, 630)
                )
            }
        }
        return resolveFontFamily(fontId, customFonts)
    }

    /**
     * Tính độ đậm hiển thị tối ưu theo cỡ chữ: khi người dùng phóng to cỡ chữ (>= 22sp) ở mức Thường/Mảnh,
     * các font tĩnh đa độ đậm (Literata, Noto Serif, Merriweather, Be Vietnam Pro, Roboto) tự động ưu tiên
     * biến thể Light (300) giúp nét chữ luôn mảnh đẹp, thoáng mắt như sách in.
     */
    fun resolveEffectiveBodyFontWeight(
        fontId: String,
        weight: ReaderFontWeight,
        fontSizeSp: Float
    ): FontWeight = when (weight) {
        ReaderFontWeight.LIGHT -> FontWeight(300)
        ReaderFontWeight.REGULAR -> {
            val supportsLightStatic = fontId in setOf(
                "literata",
                "noto_serif",
                "merriweather",
                "be_vietnam_pro",
                "roboto"
            )
            if (supportsLightStatic && fontSizeSp >= 22f) {
                FontWeight(300)
            } else {
                FontWeight(400)
            }
        }
        ReaderFontWeight.SEMI_BOLD -> FontWeight(600)
    }

    private fun buildMultiWeightFontFamily(
        @FontRes lightRes: Int,
        @FontRes regularRes: Int,
        @FontRes mediumRes: Int,
        @FontRes semiBoldRes: Int,
        @FontRes boldRes: Int,
        @FontRes italicRes: Int
    ): FontFamily = FontFamily(
        Font(lightRes, FontWeight.Light, FontStyle.Normal),
        Font(regularRes, FontWeight.Normal, FontStyle.Normal),
        Font(mediumRes, FontWeight.Medium, FontStyle.Normal),
        Font(semiBoldRes, FontWeight.SemiBold, FontStyle.Normal),
        Font(boldRes, FontWeight.Bold, FontStyle.Normal),
        Font(boldRes, FontWeight.ExtraBold, FontStyle.Normal),
        Font(italicRes, FontWeight.Light, FontStyle.Italic),
        Font(italicRes, FontWeight.Normal, FontStyle.Italic),
        Font(italicRes, FontWeight.Medium, FontStyle.Italic),
        Font(italicRes, FontWeight.SemiBold, FontStyle.Italic),
        Font(italicRes, FontWeight.Bold, FontStyle.Italic)
    )

    private val literataFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.literata_light,
            regularRes = R.font.literata,
            mediumRes = R.font.literata_medium,
            semiBoldRes = R.font.literata_semibold,
            boldRes = R.font.literata_bold,
            italicRes = R.font.literata_italic
        )
    }

    private val notoSerifFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.noto_serif_light,
            regularRes = R.font.noto_serif,
            mediumRes = R.font.noto_serif_medium,
            semiBoldRes = R.font.noto_serif_semibold,
            boldRes = R.font.noto_serif_bold,
            italicRes = R.font.noto_serif_italic
        )
    }

    private val merriweatherFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.merriweather_light,
            regularRes = R.font.merriweather,
            mediumRes = R.font.merriweather_medium,
            semiBoldRes = R.font.merriweather_semibold,
            boldRes = R.font.merriweather_bold,
            italicRes = R.font.merriweather_italic
        )
    }

    private val loraFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.lora,
            regularRes = R.font.lora,
            mediumRes = R.font.lora_medium,
            semiBoldRes = R.font.lora_semibold,
            boldRes = R.font.lora_bold,
            italicRes = R.font.lora_italic
        )
    }

    private val beVietnamProFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.be_vietnam_pro_light,
            regularRes = R.font.be_vietnam_pro,
            mediumRes = R.font.be_vietnam_pro_medium,
            semiBoldRes = R.font.be_vietnam_pro_semibold,
            boldRes = R.font.be_vietnam_pro_bold,
            italicRes = R.font.be_vietnam_pro_italic
        )
    }

    private val robotoFamily: FontFamily by lazy {
        buildMultiWeightFontFamily(
            lightRes = R.font.roboto_light,
            regularRes = R.font.roboto,
            mediumRes = R.font.roboto_medium,
            semiBoldRes = R.font.roboto_semibold,
            boldRes = R.font.roboto_bold,
            italicRes = R.font.roboto_italic
        )
    }

    val builtInFonts: List<ReaderFontOption> = listOf(
        ReaderFontOption(
            id = "crimson_pro",
            displayName = "Crimson Pro",
            subtitle = "Mặc định • Nét mảnh thanh thoát chuẩn sách in, 100% tiếng Việt"
        ),
        ReaderFontOption(
            id = "eb_garamond",
            displayName = "EB Garamond",
            subtitle = "Sách in cổ điển nét mảnh tinh xảo, 100% tiếng Việt"
        ),
        ReaderFontOption(
            id = "noto_serif",
            displayName = "Noto Serif",
            subtitle = "Chuẩn Unicode tiếng Việt, nét thanh đều sắc nét"
        ),
        ReaderFontOption(
            id = "literata",
            displayName = "Literata",
            subtitle = "Sách in hiện đại 100% tiếng Việt, rõ ràng"
        ),
        ReaderFontOption(
            id = "merriweather",
            displayName = "Merriweather",
            subtitle = "Chữ sách giấy dày dặn, dấu thanh rõ ràng"
        ),
        ReaderFontOption(
            id = "lora",
            displayName = "Lora",
            subtitle = "Tiểu thuyết văn học mềm mại, chuẩn tiếng Việt"
        ),
        ReaderFontOption(
            id = "be_vietnam_pro",
            displayName = "Be Vietnam Pro",
            subtitle = "Thiết kế riêng cho tiếng Việt, hiện đại sắc nét",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "roboto",
            displayName = "Roboto",
            subtitle = "Không chân chuẩn bảng mã Việt, dễ đọc lâu",
            isSansSerif = true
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

    fun toComposeFontWeight(weight: ReaderFontWeight): FontWeight = when (weight) {
        ReaderFontWeight.LIGHT -> FontWeight(300)
        ReaderFontWeight.REGULAR -> FontWeight(400)
        ReaderFontWeight.SEMI_BOLD -> FontWeight(600)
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
            "crimson_pro" -> crimsonProFamily
            "eb_garamond" -> ebGaramondFamily
            "literata" -> literataFamily
            "noto_serif" -> notoSerifFamily
            "merriweather" -> merriweatherFamily
            "lora" -> loraFamily
            "be_vietnam_pro" -> beVietnamProFamily
            "roboto" -> robotoFamily
            else -> {
                val custom = customFonts.firstOrNull { it.id == fontId }
                if (custom != null) {
                    loadCustomFontFamily(custom.filePath) ?: crimsonProFamily
                } else {
                    crimsonProFamily
                }
            }
        }
    }

    /**
     * Kiểm tra xem font đang chọn có phải là tệp `.ttf`/`.otf` người dùng tự nhập chỉ có 1 độ đậm tĩnh hay không.
     */
    fun isSingleWeightCustomFont(fontId: String, customFonts: List<CustomImportedFont>): Boolean {
        val custom = customFonts.firstOrNull { it.id == fontId } ?: return false
        return !hasVariableWeightAxis(custom.filePath)
    }

    /**
     * Tự động kích hoạt chế độ giả lập đậm (`isFakeBoldText = true`) khi font ngoài chỉ có 1 độ đậm duy nhất
     * và người dùng chọn mức `Đậm (600)`.
     */
    fun needsFakeBoldEmulation(
        fontId: String,
        fontWeight: ReaderFontWeight,
        customFonts: List<CustomImportedFont>
    ): Boolean {
        if (fontWeight != ReaderFontWeight.SEMI_BOLD) {
            return false
        }
        return isSingleWeightCustomFont(fontId, customFonts)
    }

    fun resolveCustomTypeface(fontId: String, customFonts: List<CustomImportedFont>): Typeface? {
        val custom = customFonts.firstOrNull { it.id == fontId } ?: return null
        return loadCustomTypeface(custom.filePath)
    }

    fun loadCustomTypeface(filePath: String): Typeface? {
        customTypefaceCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val typeface = Typeface.createFromFile(file)
            customTypefaceCache[filePath] = typeface
            typeface
        }.getOrNull()
    }

    fun loadCustomFontFamily(filePath: String): FontFamily? {
        customFontCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val family = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVariableWeightAxis(filePath)) {
                FontFamily(
                    Font(file, FontWeight.Light, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(300))),
                    Font(file, FontWeight.Normal, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(400))),
                    Font(file, FontWeight.Medium, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(500))),
                    Font(file, FontWeight.SemiBold, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(600))),
                    Font(file, FontWeight.Bold, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(700))),
                    Font(file, FontWeight.ExtraBold, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(800)))
                )
            } else {
                val typeface = loadCustomTypeface(filePath) ?: Typeface.createFromFile(file)
                FontFamily(typeface)
            }
            customFontCache[filePath] = family
            family
        }.getOrNull()
    }

    /**
     * Đọc nhanh tiêu đề bảng SFNT của tệp `.ttf`/`.otf` để kiểm tra có bảng `fvar` (Variable Font) hay không.
     */
    fun hasVariableWeightAxis(filePath: String): Boolean {
        customVariableFlagCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || !file.isFile || file.length() < 12L) return false
        val isVar = runCatching {
            RandomAccessFile(file, "r").use { raf ->
                raf.readInt() // sfntVersion
                val numTables = raf.readUnsignedShort().coerceAtMost(128)
                raf.skipBytes(6)
                val tagBytes = ByteArray(4)
                for (i in 0 until numTables) {
                    if (raf.read(tagBytes) != 4) break
                    val tag = String(tagBytes, Charsets.US_ASCII)
                    if (tag == "fvar") return@use true
                    raf.skipBytes(12)
                }
                false
            }
        }.getOrDefault(false)
        customVariableFlagCache[filePath] = isVar
        return isVar
    }

    fun evictCachedFont(filePath: String) {
        customFontCache.remove(filePath)
        customTypefaceCache.remove(filePath)
        customVariableFlagCache.remove(filePath)
    }
}
