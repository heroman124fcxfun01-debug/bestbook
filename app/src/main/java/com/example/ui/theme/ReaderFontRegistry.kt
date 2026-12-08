package com.example.ui.theme

import android.content.Context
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
 * Bộ font chữ sách in hỗ trợ đầy đủ 100% bảng mã tiếng Việt mở rộng (Latin Extended Additional)
 * kèm biến thể nét siêu mảnh (`wght: 200`) khi phóng to cỡ chữ và font người dùng tự nhập (.ttf / .otf).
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
 * - Mặc định dùng `Crimson Pro` (font biến thiên chuẩn 100% tiếng Việt, trục `wght: 200..900`)
 *   dựng trực tiếp qua `android.graphics.fonts.Font.Builder` ở API 29+ để đảm bảo nét chữ siêu mảnh
 *   (`wght = 200`) đồng nhất trên mọi dòng máy kể cả khi phóng to cỡ chữ tối đa.
 * - Với font ngoài (.ttf / .otf) người dùng nhập vào: tự phát hiện font biến thiên (`fvar`) hay font tĩnh 1 độ đậm,
 *   và bật cờ `isFakeBoldText` tự động cho font tĩnh khi người dùng chọn `Đậm (600)`.
 */
object ReaderFontRegistry {

    const val DEFAULT_FONT_ID = "literata"

    private val customFontCache = ConcurrentHashMap<String, FontFamily>()
    private val customTypefaceCache = ConcurrentHashMap<String, Typeface>()
    private val customVariableFlagCache = ConcurrentHashMap<String, Boolean>()
    private val opticalVariableFamilyCache = ConcurrentHashMap<String, FontFamily>()
    private val nativeVariableFamilyCache = ConcurrentHashMap<String, FontFamily>()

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
                weight = FontWeight.ExtraLight,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(lightWeight))
            ),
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
                weight = FontWeight.ExtraLight,
                style = FontStyle.Italic,
                variationSettings = FontVariation.Settings(FontVariation.weight(lightWeight))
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
            Font(regularRes, FontWeight.ExtraLight, FontStyle.Normal),
            Font(regularRes, FontWeight.Light, FontStyle.Normal),
            Font(regularRes, FontWeight.Normal, FontStyle.Normal),
            Font(regularRes, FontWeight.SemiBold, FontStyle.Normal),
            Font(regularRes, FontWeight.Bold, FontStyle.Normal),
            Font(italicRes, FontWeight.Normal, FontStyle.Italic)
        )
    }

    private data class VariableBookFontSpec(
        @FontRes val regularRes: Int,
        @FontRes val italicRes: Int,
        val minWght: Int,
        val maxWght: Int,
        val lightBase: Int,
        val regularBase: Int,
        val semiBoldBase: Int,
        val semiBoldFloor: Int,
        val opszRange: ClosedFloatingPointRange<Float>? = null
    )

    private val variableBookFontSpecs: Map<String, VariableBookFontSpec> = mapOf(
        "crimson_pro" to VariableBookFontSpec(
            regularRes = R.font.crimson_pro,
            italicRes = R.font.crimson_pro_italic,
            minWght = 200,
            maxWght = 900,
            lightBase = 200,
            regularBase = 260,
            semiBoldBase = 440,
            semiBoldFloor = 320
        ),
        "newsreader" to VariableBookFontSpec(
            regularRes = R.font.newsreader,
            italicRes = R.font.newsreader_italic,
            minWght = 200,
            maxWght = 800,
            lightBase = 200,
            regularBase = 270,
            semiBoldBase = 460,
            semiBoldFloor = 340,
            opszRange = 6f..72f
        ),
        "source_serif_4" to VariableBookFontSpec(
            regularRes = R.font.source_serif_4,
            italicRes = R.font.source_serif_4_italic,
            minWght = 200,
            maxWght = 900,
            lightBase = 200,
            regularBase = 270,
            semiBoldBase = 460,
            semiBoldFloor = 340,
            opszRange = 8f..60f
        ),
        "cormorant_garamond" to VariableBookFontSpec(
            regularRes = R.font.cormorant_garamond,
            italicRes = R.font.cormorant_garamond_italic,
            minWght = 300,
            maxWght = 700,
            lightBase = 300,
            regularBase = 340,
            semiBoldBase = 500,
            semiBoldFloor = 420
        ),
        "petrona" to VariableBookFontSpec(
            regularRes = R.font.petrona,
            italicRes = R.font.petrona_italic,
            minWght = 180,
            maxWght = 900,
            lightBase = 200,
            regularBase = 260,
            semiBoldBase = 440,
            semiBoldFloor = 320
        ),
        "plus_jakarta_sans" to VariableBookFontSpec(
            regularRes = R.font.plus_jakarta_sans,
            italicRes = R.font.plus_jakarta_sans_italic,
            minWght = 200,
            maxWght = 800,
            lightBase = 200,
            regularBase = 260,
            semiBoldBase = 440,
            semiBoldFloor = 320
        ),
        "nunito_sans" to VariableBookFontSpec(
            regularRes = R.font.nunito_sans,
            italicRes = R.font.nunito_sans_italic,
            minWght = 200,
            maxWght = 1000,
            lightBase = 200,
            regularBase = 260,
            semiBoldBase = 450,
            semiBoldFloor = 320,
            opszRange = 6f..12f
        ),
        "raleway" to VariableBookFontSpec(
            regularRes = R.font.raleway,
            italicRes = R.font.raleway_italic,
            minWght = 180,
            maxWght = 900,
            lightBase = 200,
            regularBase = 250,
            semiBoldBase = 440,
            semiBoldFloor = 310
        )
    )

    private val crimsonProFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.crimson_pro,
            italicRes = R.font.crimson_pro_italic,
            lightWeight = 200,
            normalWeight = 250,
            semiBoldWeight = 440,
            boldWeight = 580
        )
    }

    private val newsreaderFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.newsreader,
            italicRes = R.font.newsreader_italic,
            lightWeight = 200,
            normalWeight = 260,
            semiBoldWeight = 460,
            boldWeight = 600
        )
    }

    private val sourceSerif4Family: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.source_serif_4,
            italicRes = R.font.source_serif_4_italic,
            lightWeight = 200,
            normalWeight = 260,
            semiBoldWeight = 460,
            boldWeight = 600
        )
    }

    private val cormorantGaramondFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.cormorant_garamond,
            italicRes = R.font.cormorant_garamond_italic,
            lightWeight = 300,
            normalWeight = 330,
            semiBoldWeight = 500,
            boldWeight = 620
        )
    }

    private val petronaFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.petrona,
            italicRes = R.font.petrona_italic,
            lightWeight = 200,
            normalWeight = 250,
            semiBoldWeight = 440,
            boldWeight = 580
        )
    }

    private val plusJakartaSansFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.plus_jakarta_sans,
            italicRes = R.font.plus_jakarta_sans_italic,
            lightWeight = 200,
            normalWeight = 260,
            semiBoldWeight = 440,
            boldWeight = 580
        )
    }

    private val nunitoSansFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.nunito_sans,
            italicRes = R.font.nunito_sans_italic,
            lightWeight = 200,
            normalWeight = 260,
            semiBoldWeight = 450,
            boldWeight = 600
        )
    }

    private val ralewayFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.raleway,
            italicRes = R.font.raleway_italic,
            lightWeight = 200,
            normalWeight = 250,
            semiBoldWeight = 440,
            boldWeight = 580
        )
    }

    private val ebGaramondFamily: FontFamily by lazy {
        buildVariableSerifFontFamily(
            regularRes = R.font.eb_garamond,
            italicRes = R.font.eb_garamond_italic,
            lightWeight = 400,
            normalWeight = 400,
            semiBoldWeight = 540,
            boldWeight = 660
        )
    }

    private fun buildExtraLightSerifFontFamily(
        @FontRes extraLightRes: Int,
        @FontRes lightRes: Int,
        @FontRes regularRes: Int,
        @FontRes semiBoldRes: Int,
        @FontRes italicRes: Int
    ): FontFamily = FontFamily(
        Font(extraLightRes, FontWeight.ExtraLight, FontStyle.Normal),
        Font(lightRes, FontWeight.Light, FontStyle.Normal),
        Font(regularRes, FontWeight.Normal, FontStyle.Normal),
        Font(regularRes, FontWeight.Medium, FontStyle.Normal),
        Font(semiBoldRes, FontWeight.SemiBold, FontStyle.Normal),
        Font(semiBoldRes, FontWeight.Bold, FontStyle.Normal),
        Font(semiBoldRes, FontWeight.ExtraBold, FontStyle.Normal),
        Font(italicRes, FontWeight.ExtraLight, FontStyle.Italic),
        Font(italicRes, FontWeight.Light, FontStyle.Italic),
        Font(italicRes, FontWeight.Normal, FontStyle.Italic),
        Font(italicRes, FontWeight.SemiBold, FontStyle.Italic),
        Font(italicRes, FontWeight.Bold, FontStyle.Italic)
    )

    private val spectralFamily: FontFamily by lazy {
        buildExtraLightSerifFontFamily(
            extraLightRes = R.font.spectral_extralight,
            lightRes = R.font.spectral_light,
            regularRes = R.font.spectral,
            semiBoldRes = R.font.spectral_semibold,
            italicRes = R.font.spectral_italic
        )
    }

    private val ibmPlexSerifFamily: FontFamily by lazy {
        buildExtraLightSerifFontFamily(
            extraLightRes = R.font.ibm_plex_serif_extralight,
            lightRes = R.font.ibm_plex_serif_light,
            regularRes = R.font.ibm_plex_serif,
            semiBoldRes = R.font.ibm_plex_serif_semibold,
            italicRes = R.font.ibm_plex_serif_italic
        )
    }

    /**
     * Tính chính xác chỉ số trục biến thiên `wght` theo độ đậm và cỡ chữ cho các font sách biến thiên nét mảnh:
     * - Chế độ **Mảnh (LIGHT)**: giữ siêu mảnh (`200`, riêng Cormorant Garamond là `300`) trên mọi cỡ chữ.
     * - Chế độ **Đậm vừa (REGULAR)**: mảnh thanh lịch ở cỡ nhỏ và tự giảm tuyến tính về `minWght` khi phóng to
     *   để phóng to hết cỡ nét chữ vẫn mảnh thanh thoát, tuyệt đối không bị phình dày.
     * - Chế độ **Đậm (SEMI_BOLD)**: giữ nổi bật nhưng vẫn mảnh dần nhẹ khi phóng to.
     */
    fun resolveVariableOpticalWeight(
        fontId: String,
        weight: ReaderFontWeight,
        fontSizeSp: Float
    ): Int {
        val spec = variableBookFontSpecs[fontId] ?: variableBookFontSpecs.getValue("crimson_pro")
        val clampedSp = fontSizeSp.coerceIn(12f, 44f)
        val raw = when (weight) {
            ReaderFontWeight.LIGHT -> {
                if (clampedSp >= 16f) spec.lightBase else (spec.lightBase + 10)
            }
            ReaderFontWeight.REGULAR -> {
                val delta = ((clampedSp - 15f).coerceAtLeast(0f) * 5.0f).toInt()
                (spec.regularBase - delta).coerceIn(spec.minWght, spec.regularBase)
            }
            ReaderFontWeight.SEMI_BOLD -> {
                val delta = ((clampedSp - 16f).coerceAtLeast(0f) * 5.0f).toInt()
                (spec.semiBoldBase - delta).coerceIn(spec.semiBoldFloor, spec.semiBoldBase)
            }
        }
        return raw.coerceIn(spec.minWght, spec.maxWght)
    }

    fun resolveCrimsonProOpticalWeight(
        weight: ReaderFontWeight,
        fontSizeSp: Float
    ): Int = resolveVariableOpticalWeight("crimson_pro", weight, fontSizeSp)

    /**
     * Dựng `FontFamily` tối ưu theo cỡ chữ (`fontSizeSp`) và độ đậm (`weight`):
     * Trên Android 10+ (API 29+), nạp trực tiếp biến thể `wght` (và `opsz` nếu font hỗ trợ) của toàn bộ
     * bộ font sách nét mảnh (`Crimson Pro`, `Newsreader`, `Source Serif 4`, `Cormorant Garamond`, `Petrona`)
     * bằng `android.graphics.fonts.Font.Builder` + `Typeface.CustomFallbackBuilder` để Skia vẽ đúng nét
     * siêu mảnh đồng nhất trên mọi dòng máy.
     */
    fun resolveFontFamilyForSize(
        context: Context,
        fontId: String,
        fontSizeSp: Float,
        weight: ReaderFontWeight,
        customFonts: List<CustomImportedFont>
    ): FontFamily {
        val spec = variableBookFontSpecs[fontId]
        if (spec != null) {
            val targetWght = ((resolveVariableOpticalWeight(fontId, weight, fontSizeSp) / 10) * 10)
                .coerceIn(spec.minWght, spec.maxWght)
            val targetOpsz = spec.opszRange?.let { range ->
                val bucketed = ((fontSizeSp.coerceIn(12f, 48f) / 4f).toInt() * 4).toFloat()
                bucketed.coerceIn(range.start, range.endInclusive).toInt()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val variationString = if (targetOpsz != null) {
                    "'wght' $targetWght, 'opsz' $targetOpsz"
                } else {
                    "'wght' $targetWght"
                }
                val cacheKey = "native_${fontId}_${targetWght}_${targetOpsz ?: 0}"
                return nativeVariableFamilyCache.getOrPut(cacheKey) {
                    runCatching {
                        val regularNative = android.graphics.fonts.Font.Builder(
                            context.resources,
                            spec.regularRes
                        )
                            .setWeight(targetWght)
                            .setSlant(android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT)
                            .setFontVariationSettings(variationString)
                            .build()
                        val italicNative = android.graphics.fonts.Font.Builder(
                            context.resources,
                            spec.italicRes
                        )
                            .setWeight(targetWght)
                            .setSlant(android.graphics.fonts.FontStyle.FONT_SLANT_ITALIC)
                            .setFontVariationSettings(variationString)
                            .build()
                        val nativeFamily = android.graphics.fonts.FontFamily.Builder(regularNative)
                            .addFont(italicNative)
                            .build()
                        val typeface = Typeface.CustomFallbackBuilder(nativeFamily)
                            .setStyle(
                                android.graphics.fonts.FontStyle(
                                    targetWght,
                                    android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT
                                )
                            )
                            .build()
                        FontFamily(typeface)
                    }.getOrElse {
                        resolveFontFamilyForSize(fontId, fontSizeSp, customFonts)
                    }
                }
            }
            return resolveFontFamilyForSize(fontId, fontSizeSp, customFonts)
        }
        return resolveFontFamily(fontId, customFonts)
    }

    /**
     * Điều chỉnh trục độ dày `wght` theo cỡ chữ (`fontSizeSp`) cho font biến thiên ở API 26–28 hoặc dự phòng.
     */
    fun resolveFontFamilyForSize(
        fontId: String,
        fontSizeSp: Float,
        customFonts: List<CustomImportedFont>
    ): FontFamily {
        val spec = variableBookFontSpecs[fontId]
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && spec != null) {
            val sizeBucket = (fontSizeSp.coerceIn(12f, 44f) / 2f).toInt()
            val cacheKey = "${fontId}_$sizeBucket"
            return opticalVariableFamilyCache.getOrPut(cacheKey) {
                val bucketSp = sizeBucket * 2f
                val lightW = resolveVariableOpticalWeight(fontId, ReaderFontWeight.LIGHT, bucketSp)
                val normalW = resolveVariableOpticalWeight(fontId, ReaderFontWeight.REGULAR, bucketSp)
                val semiW = resolveVariableOpticalWeight(fontId, ReaderFontWeight.SEMI_BOLD, bucketSp)
                buildVariableSerifFontFamily(
                    regularRes = spec.regularRes,
                    italicRes = spec.italicRes,
                    lightWeight = lightW,
                    normalWeight = normalW,
                    semiBoldWeight = semiW,
                    boldWeight = (semiW + 120).coerceAtMost(spec.maxWght)
                )
            }
        }
        return resolveFontFamily(fontId, customFonts)
    }

    /**
     * Tính độ đậm hiển thị tối ưu theo cỡ chữ:
     * - Với các font sách biến thiên nét mảnh (`crimson_pro`, `newsreader`, `source_serif_4`,
     *   `cormorant_garamond`, `petrona`): trả đúng `FontWeight(targetWght)` khớp 1:1 với trục `wght`.
     * - Với các font sách tĩnh có biến thể `ExtraLight (200)` (`spectral`, `ibm_plex_serif`):
     *   dùng `200` cho mức Mảnh và tự hạ về `200`/`300` khi phóng to cỡ chữ.
     * - Với các font tĩnh đa độ đậm (`literata`, `noto_serif`, `merriweather`, `be_vietnam_pro`, `roboto`):
     *   ưu tiên biến thể Light (300) ở mức Mảnh và khi phóng to cỡ chữ (`>= 20sp`).
     */
    fun resolveEffectiveBodyFontWeight(
        fontId: String,
        weight: ReaderFontWeight,
        fontSizeSp: Float
    ): FontWeight {
        val spec = variableBookFontSpecs[fontId]
        if (spec != null) {
            val targetWght = ((resolveVariableOpticalWeight(fontId, weight, fontSizeSp) / 10) * 10)
                .coerceIn(spec.minWght, spec.maxWght)
            return FontWeight(targetWght.coerceIn(100, 900))
        }
        val supportsExtraLightStatic = fontId in setOf("spectral", "ibm_plex_serif")
        if (supportsExtraLightStatic) {
            return when (weight) {
                ReaderFontWeight.LIGHT -> FontWeight(200)
                ReaderFontWeight.REGULAR -> when {
                    fontSizeSp >= 24f -> FontWeight(200)
                    fontSizeSp >= 17f -> FontWeight(300)
                    else -> FontWeight(400)
                }
                ReaderFontWeight.SEMI_BOLD -> FontWeight(600)
            }
        }
        return when (weight) {
            ReaderFontWeight.LIGHT -> FontWeight(300)
            ReaderFontWeight.REGULAR -> {
                val supportsLightStatic = fontId in setOf(
                    "literata",
                    "noto_serif",
                    "merriweather",
                    "be_vietnam_pro",
                    "roboto"
                )
                if (supportsLightStatic && fontSizeSp >= 20f) {
                    FontWeight(300)
                } else {
                    FontWeight(400)
                }
            }
            ReaderFontWeight.SEMI_BOLD -> FontWeight(600)
        }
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
            subtitle = "Nét siêu mảnh thanh thoát chuẩn sách in, 100% tiếng Việt"
        ),
        ReaderFontOption(
            id = "newsreader",
            displayName = "Newsreader",
            subtitle = "Nét siêu mảnh • Chuyên đọc sách dài tập, tối ưu cỡ chữ quang học"
        ),
        ReaderFontOption(
            id = "source_serif_4",
            displayName = "Source Serif 4",
            subtitle = "Nét siêu mảnh • Font sách văn học Adobe, dấu Việt sắc nét"
        ),
        ReaderFontOption(
            id = "cormorant_garamond",
            displayName = "Cormorant Garamond",
            subtitle = "Nét mảnh cổ điển • Dáng chữ tiểu thuyết thanh tao, độ tương phản cao"
        ),
        ReaderFontOption(
            id = "petrona",
            displayName = "Petrona",
            subtitle = "Nét siêu mảnh • Chuyên sách văn học dịu mắt, phóng to vẫn thanh"
        ),
        ReaderFontOption(
            id = "raleway",
            displayName = "Raleway",
            subtitle = "Nét siêu mảnh thanh lịch • Không chân mảnh tối giản, 100% tiếng Việt",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "plus_jakarta_sans",
            displayName = "Plus Jakarta Sans",
            subtitle = "Nét mảnh hiện đại • Sạch thoáng dễ đọc lâu, 100% tiếng Việt",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "nunito_sans",
            displayName = "Nunito Sans",
            subtitle = "Nét mảnh dịu mắt • Bo tròn nhẹ nhàng, dấu tiếng Việt sắc nét",
            isSansSerif = true
        ),
        ReaderFontOption(
            id = "spectral",
            displayName = "Spectral",
            subtitle = "Nét siêu mảnh • Phong cách sách in Pháp tinh tế, đọc lâu không mỏi"
        ),
        ReaderFontOption(
            id = "ibm_plex_serif",
            displayName = "IBM Plex Serif",
            subtitle = "Nét mảnh hiện đại • Sạch thoáng, cực kỳ rõ ràng trên màn hình"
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
            "newsreader" -> newsreaderFamily
            "source_serif_4" -> sourceSerif4Family
            "cormorant_garamond" -> cormorantGaramondFamily
            "petrona" -> petronaFamily
            "raleway" -> ralewayFamily
            "plus_jakarta_sans" -> plusJakartaSansFamily
            "nunito_sans" -> nunitoSansFamily
            "spectral" -> spectralFamily
            "ibm_plex_serif" -> ibmPlexSerifFamily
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
