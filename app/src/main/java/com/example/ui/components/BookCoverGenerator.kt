package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.FileOutputStream

/**
 * Các mẫu bìa sách thủ công vẽ trực tiếp bằng Android Canvas & StaticLayout:
 * - 4 mẫu GIỮ NGUYÊN ẢNH BÌA CŨ (`preservesBaseCover = true`): giữ nguyên ảnh bìa hiện tại làm nền,
 *   phủ khung viền / dải chữ / thẻ nổi sắc nét với màu nhấn có thể tùy chỉnh.
 * - 5 mẫu BÌA VẼ MỚI (`preservesBaseCover = false`): vẽ bìa hoàn chỉnh từ đầu kèm bảng màu tùy chỉnh.
 */
enum class BookCoverTemplate(
    val id: String,
    val label: String,
    val shortLabel: String,
    val swatchHex: Long,
    val accentHex: Long,
    val preservesBaseCover: Boolean = false
) {
    PHOTO_CLASSIC_FRAME(
        id = "photo_classic_frame",
        label = "Khung viền giữ ảnh",
        shortLabel = "Khung ảnh",
        swatchHex = 0xFF2B241E,
        accentHex = 0xFFE3C07B,
        preservesBaseCover = true
    ),
    PHOTO_BOTTOM_BAND(
        id = "photo_bottom_band",
        label = "Dải màu giữ ảnh",
        shortLabel = "Dải đáy",
        swatchHex = 0xFF1F2A38,
        accentHex = 0xFFE86A33,
        preservesBaseCover = true
    ),
    PHOTO_FROSTED_PLAQUE(
        id = "photo_frosted_plaque",
        label = "Thẻ nổi giữ ảnh",
        shortLabel = "Thẻ nổi",
        swatchHex = 0xFFF7F2E8,
        accentHex = 0xFF2E5A4C,
        preservesBaseCover = true
    ),
    PHOTO_MAGAZINE_TOP(
        id = "photo_magazine_top",
        label = "Tạp chí giữ ảnh",
        shortLabel = "Tạp chí",
        swatchHex = 0xFF1C2331,
        accentHex = 0xFFD9463E,
        preservesBaseCover = true
    ),
    PHOTO_3D_HARDCOVER(
        id = "photo_3d_hardcover",
        label = "Bìa cứng 3D giữ ảnh",
        shortLabel = "Bìa 3D",
        swatchHex = 0xFF231D1A,
        accentHex = 0xFFD9A648,
        preservesBaseCover = true
    ),
    PHOTO_3D_FLOATING_CARD(
        id = "photo_3d_floating_card",
        label = "Khung nổi 3D giữ ảnh",
        shortLabel = "Nổi 3D",
        swatchHex = 0xFF1A2230,
        accentHex = 0xFF56CCF2,
        preservesBaseCover = true
    ),
    PHOTO_CINEMA_POSTER(
        id = "photo_cinema_poster",
        label = "Poster điện ảnh giữ ảnh",
        shortLabel = "Poster",
        swatchHex = 0xFF14161D,
        accentHex = 0xFFF2C94C,
        preservesBaseCover = true
    ),
    PHOTO_GOLD_ROYAL(
        id = "photo_gold_royal",
        label = "Viền hoàng kim giữ ảnh",
        shortLabel = "Hoàng kim",
        swatchHex = 0xFF2A1C16,
        accentHex = 0xFFE5B84B,
        preservesBaseCover = true
    ),
    PHOTO_POLAROID_GALLERY(
        id = "photo_polaroid_gallery",
        label = "Khung triển lãm giữ ảnh",
        shortLabel = "Triển lãm",
        swatchHex = 0xFFF5EFE4,
        accentHex = 0xFF7A3E24,
        preservesBaseCover = true
    ),
    PHOTO_3D_COLLECTOR_SLIPCASE(
        id = "photo_3d_collector_slipcase",
        label = "Hộp lụa 3D giữ ảnh",
        shortLabel = "Hộp 3D",
        swatchHex = 0xFF1D2A27,
        accentHex = 0xFFD9AE5F,
        preservesBaseCover = true
    ),
    PHOTO_3D_CRYSTAL_PRISM(
        id = "photo_3d_crystal_prism",
        label = "Kính nổi 3D giữ ảnh",
        shortLabel = "Kính 3D",
        swatchHex = 0xFF161E2E,
        accentHex = 0xFF7DD3FC,
        preservesBaseCover = true
    ),
    CLASSIC_PAPER(
        id = "classic_paper",
        label = "Giấy cổ điển",
        shortLabel = "Cổ điển",
        swatchHex = 0xFFF3E6CE,
        accentHex = 0xFF7A3E24,
        preservesBaseCover = false
    ),
    MODERN_MINIMAL(
        id = "modern_minimal",
        label = "Tối giản hiện đại",
        shortLabel = "Tối giản",
        swatchHex = 0xFF1F2733,
        accentHex = 0xFFE86A33,
        preservesBaseCover = false
    ),
    MYSTIC_WARM(
        id = "mystic_warm",
        label = "Huyền huyễn trầm ấm",
        shortLabel = "Huyền huyễn",
        swatchHex = 0xFF2B1C24,
        accentHex = 0xFFD9A648,
        preservesBaseCover = false
    ),
    ELEGANT_LITERARY(
        id = "elegant_literary",
        label = "Văn học thanh lịch",
        shortLabel = "Văn học",
        swatchHex = 0xFFEAF0EA,
        accentHex = 0xFF2E5A4C,
        preservesBaseCover = false
    ),
    HANDCRAFTED_LEATHER(
        id = "handcrafted_leather",
        label = "Bìa da thủ công",
        shortLabel = "Bìa da",
        swatchHex = 0xFF5A2B1D,
        accentHex = 0xFFE3C07B,
        preservesBaseCover = false
    ),
    COLLECTOR_3D_GILDED_TOME(
        id = "collector_3d_gilded_tome",
        label = "Sách cổ 3D mạ vàng",
        shortLabel = "Cổ thư 3D",
        swatchHex = 0xFF17362D,
        accentHex = 0xFFE5BE67,
        preservesBaseCover = false
    ),
    SCULPTED_3D_RELIEF_EDITION(
        id = "sculpted_3d_relief_edition",
        label = "Bìa 3D phù điêu ánh kim",
        shortLabel = "Phù điêu 3D",
        swatchHex = 0xFF1E293B,
        accentHex = 0xFFE6A95C,
        preservesBaseCover = false
    )
}

data class BookCoverColorOption(
    val id: String,
    val label: String,
    val argbInt: Int?
)

object BookCoverGenerator {

    val COLOR_PALETTE_OPTIONS: List<BookCoverColorOption> = listOf(
        BookCoverColorOption("default", "Mặc định", null),
        BookCoverColorOption("gold", "Vàng đồng", 0xFFD9A648.toInt()),
        BookCoverColorOption("coral", "Cam san hô", 0xFFE86A33.toInt()),
        BookCoverColorOption("crimson", "Đỏ rượu", 0xFFA62639.toInt()),
        BookCoverColorOption("emerald", "Lục bảo", 0xFF2E6F5E.toInt()),
        BookCoverColorOption("cobalt", "Lam cổ", 0xFF2B56C5.toInt()),
        BookCoverColorOption("plum", "Tím trầm", 0xFF6A42A8.toInt()),
        BookCoverColorOption("saddle", "Nâu gỗ", 0xFF7A3E24.toInt()),
        BookCoverColorOption("slate", "Than chì", 0xFF2C3643.toInt()),
        BookCoverColorOption("ivory", "Kem ngà", 0xFFE7DAC0.toInt())
    )

    /**
     * Vẽ bìa sách độ phân giải cao với Tên sách, Tên tác giả, Thể loại, ảnh bìa gốc (nếu mẫu giữ ảnh)
     * và màu nhấn tùy chỉnh cập nhật theo thời gian thực.
     */
    fun renderCoverBitmap(
        template: BookCoverTemplate,
        title: String,
        author: String,
        genre: String = "",
        widthPx: Int = 900,
        heightPx: Int = 1300,
        baseCoverBitmap: Bitmap? = null,
        customAccentColor: Int? = null
    ): Bitmap {
        val safeW = widthPx.coerceAtLeast(120)
        val safeH = heightPx.coerceAtLeast(170)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cleanTitle = title.trim().ifBlank { "Tựa sách chưa đặt tên" }
        val cleanAuthor = author.trim().ifBlank { "Khuyết danh" }
        val cleanGenre = genre.trim()

        when (template) {
            BookCoverTemplate.PHOTO_CLASSIC_FRAME -> drawPhotoClassicFrame(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_BOTTOM_BAND -> drawPhotoBottomBand(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_FROSTED_PLAQUE -> drawPhotoFrostedPlaque(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_MAGAZINE_TOP -> drawPhotoMagazineTop(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_3D_HARDCOVER -> drawPhoto3dHardcover(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_3D_FLOATING_CARD -> drawPhoto3dFloatingCard(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_CINEMA_POSTER -> drawPhotoCinemaPoster(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_GOLD_ROYAL -> drawPhotoGoldRoyal(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_POLAROID_GALLERY -> drawPhotoPolaroidGallery(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_3D_COLLECTOR_SLIPCASE -> drawPhoto3dCollectorSlipcase(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.PHOTO_3D_CRYSTAL_PRISM -> drawPhoto3dCrystalPrism(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, baseCoverBitmap, customAccentColor
            )
            BookCoverTemplate.CLASSIC_PAPER -> drawClassicPaper(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.MODERN_MINIMAL -> drawModernMinimal(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.MYSTIC_WARM -> drawMysticWarm(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.ELEGANT_LITERARY -> drawElegantLiterary(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.HANDCRAFTED_LEATHER -> drawHandcraftedLeather(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.COLLECTOR_3D_GILDED_TOME -> drawCollector3dGildedTome(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
            BookCoverTemplate.SCULPTED_3D_RELIEF_EDITION -> drawSculpted3dReliefEdition(
                canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre, customAccentColor
            )
        }
        return bitmap
    }

    fun saveBitmapAsJpeg(bitmap: Bitmap, outputFile: File, quality: Int = 95): Boolean {
        return runCatching {
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 100), fos)
            }
            true
        }.getOrDefault(false)
    }

    // -------------------------------------------------------------------------
    // Photo-Preserving Templates (Giữ nguyên ảnh bìa cũ sắc nét)
    // -------------------------------------------------------------------------

    private fun drawBasePhotoOrFallback(
        canvas: Canvas,
        w: Int,
        h: Int,
        destRect: RectF,
        baseCoverBitmap: Bitmap?,
        fallbackAccent: Int
    ) {
        if (baseCoverBitmap != null && !baseCoverBitmap.isRecycled && baseCoverBitmap.width > 0 && baseCoverBitmap.height > 0) {
            val srcW = baseCoverBitmap.width.toFloat()
            val srcH = baseCoverBitmap.height.toFloat()
            val dstW = destRect.width().coerceAtLeast(1f)
            val dstH = destRect.height().coerceAtLeast(1f)
            val srcAspect = srcW / srcH
            val dstAspect = dstW / dstH

            val srcRect = if (srcAspect > dstAspect) {
                val cropW = srcH * dstAspect
                val left = ((srcW - cropW) * 0.5f).toInt().coerceAtLeast(0)
                Rect(left, 0, (left + cropW).toInt().coerceAtMost(baseCoverBitmap.width), baseCoverBitmap.height)
            } else {
                val cropH = srcW / dstAspect
                val top = ((srcH - cropH) * 0.5f).toInt().coerceAtLeast(0)
                Rect(0, top, baseCoverBitmap.width, (top + cropH).toInt().coerceAtMost(baseCoverBitmap.height))
            }
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            canvas.drawBitmap(baseCoverBitmap, srcRect, destRect, bmpPaint)
        } else {
            val topCol = darkenColor(fallbackAccent, 0.42f)
            val botCol = darkenColor(fallbackAccent, 0.72f)
            val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    destRect.left, destRect.top, destRect.right, destRect.bottom,
                    topCol, botCol, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(destRect, fallbackPaint)
        }
    }

    private fun drawPhotoClassicFrame(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#E3C07B")
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, accent)

        // Lớp tối mượt phía dưới để chữ nổi bật mà vẫn giữ phần ảnh chính ở trên nguyên vẹn rõ nét
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.44f, 0f, h.toFloat(),
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(darkenColor(accent, 0.78f), 175),
                    withAlpha(darkenColor(accent, 0.86f), 232)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, h * 0.44f, w.toFloat(), h.toFloat(), scrimPaint)

        // Khung viền kép cổ điển tinh tế ôm sát mép ảnh
        val outerM = w * 0.052f
        val innerM = w * 0.072f
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            strokeWidth = (w * 0.008f).coerceAtLeast(2.2f)
        }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(lightenColor(accent, 0.35f), 175)
            strokeWidth = (w * 0.0035f).coerceAtLeast(1.2f)
        }
        canvas.drawRect(outerM, outerM, w - outerM, h - outerM, outerPaint)
        canvas.drawRect(innerM, innerM, w - innerM, h - innerM, innerPaint)

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = "✦  ${genre.uppercase()}  ✦",
                centerX = w / 2f,
                topY = h * 0.59f,
                maxWidth = (w * 0.78f).toInt(),
                textSizePx = w * 0.036f,
                color = lightenColor(accent, 0.35f),
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.10f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w / 2f,
            topY = if (genre.isNotEmpty()) h * 0.645f else h * 0.625f,
            maxWidth = (w * 0.78f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.090f, minRatio = 0.054f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.14f,
            shadowColor = Color.argb(170, 0, 0, 0)
        )

        drawDiamondOrnament(canvas, w / 2f, h * 0.855f, w * 0.16f, accent)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w / 2f,
            topY = h * 0.88f,
            maxWidth = (w * 0.76f).toInt(),
            textSizePx = w * 0.048f,
            color = lightenColor(accent, 0.42f),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
    }

    private fun drawPhotoBottomBand(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#E86A33")
        val bandTop = h * 0.67f

        // Giữ trọn ảnh bìa cũ sắc nét ở 67% trên
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), bandTop + h * 0.02f), baseCoverBitmap, accent)

        // Dải màu xuất bản sắc nét ở 33% dưới
        val bandBase = if (isLightColor(accent)) accent else darkenColor(accent, 0.36f)
        val bandDeep = if (isLightColor(accent)) darkenColor(accent, 0.12f) else darkenColor(accent, 0.58f)
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, bandTop, w.toFloat(), h.toFloat(),
                bandBase, bandDeep, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, bandTop, w.toFloat(), h.toFloat(), bandPaint)

        // Đường kẻ nhấn phân cách ranh giới ảnh và dải chữ
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLightColor(accent)) darkenColor(accent, 0.45f) else lightenColor(accent, 0.25f)
            strokeWidth = (w * 0.011f).coerceAtLeast(3f)
        }
        canvas.drawLine(0f, bandTop, w.toFloat(), bandTop, stripePaint)

        val titleColor = if (isLightColor(bandBase)) Color.parseColor("#1B1D22") else Color.WHITE
        val subColor = if (isLightColor(bandBase)) Color.parseColor("#474E5A") else Color.parseColor("#E6ECF5")
        val padL = w * 0.085f

        if (genre.isNotEmpty()) {
            drawLeftAlignedText(
                canvas = canvas,
                text = genre.uppercase(),
                leftX = padL,
                topY = bandTop + h * 0.036f,
                maxWidth = (w * 0.83f).toInt(),
                textSizePx = w * 0.034f,
                color = if (isLightColor(bandBase)) darkenColor(accent, 0.55f) else lightenColor(accent, 0.45f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.13f
            )
        }

        drawLeftAlignedText(
            canvas = canvas,
            text = title,
            leftX = padL,
            topY = bandTop + (if (genre.isNotEmpty()) h * 0.080f else h * 0.052f),
            maxWidth = (w * 0.83f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.082f, minRatio = 0.050f),
            color = titleColor,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 2,
            lineSpacingMult = 1.12f
        )

        drawLeftAlignedText(
            canvas = canvas,
            text = author,
            leftX = padL,
            topY = h * 0.895f,
            maxWidth = (w * 0.83f).toInt(),
            textSizePx = w * 0.045f,
            color = subColor,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL),
            maxLines = 1
        )
    }

    private fun drawPhotoFrostedPlaque(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#2E5A4C")
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, accent)

        // Thẻ giấy nổi bán trong suốt thanh lịch ở nửa dưới, giữ ảnh bìa xung quanh trọn vẹn
        val cardLeft = w * 0.09f
        val cardRight = w * 0.91f
        val cardTop = h * 0.56f
        val cardBottom = h * 0.915f
        val radius = w * 0.036f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 0, 0)
        }
        canvas.drawRoundRect(
            RectF(cardLeft + w * 0.012f, cardTop + w * 0.014f, cardRight + w * 0.012f, cardBottom + w * 0.014f),
            radius, radius, shadowPaint
        )

        val cardBg = if (isLightColor(accent)) {
            withAlpha(blendColors(Color.WHITE, accent, 0.22f), 232)
        } else {
            Color.argb(232, 249, 246, 239)
        }
        val plaquePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBg
        }
        val plaqueRect = RectF(cardLeft, cardTop, cardRight, cardBottom)
        canvas.drawRoundRect(plaqueRect, radius, radius, plaquePaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = if (isLightColor(accent)) darkenColor(accent, 0.50f) else accent
            strokeWidth = (w * 0.0085f).coerceAtLeast(2.4f)
        }
        canvas.drawRoundRect(plaqueRect, radius, radius, borderPaint)

        // Thanh màu nhấn ở đỉnh thẻ
        val topBarW = w * 0.22f
        val accentFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLightColor(accent)) darkenColor(accent, 0.45f) else accent
        }
        canvas.drawRoundRect(
            RectF(w / 2f - topBarW / 2f, cardTop + h * 0.025f, w / 2f + topBarW / 2f, cardTop + h * 0.033f),
            w * 0.01f, w * 0.01f, accentFill
        )

        val inkDark = Color.parseColor("#1B1F23")
        val accentText = if (isLightColor(accent)) darkenColor(accent, 0.55f) else accent

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = w / 2f,
                topY = cardTop + h * 0.048f,
                maxWidth = ((cardRight - cardLeft) * 0.86f).toInt(),
                textSizePx = w * 0.034f,
                color = accentText,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.12f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w / 2f,
            topY = cardTop + (if (genre.isNotEmpty()) h * 0.095f else h * 0.068f),
            maxWidth = ((cardRight - cardLeft) * 0.86f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.082f, minRatio = 0.050f),
            color = inkDark,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.13f
        )

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w / 2f,
            topY = cardBottom - h * 0.065f,
            maxWidth = ((cardRight - cardLeft) * 0.84f).toInt(),
            textSizePx = w * 0.044f,
            color = accentText,
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
    }

    private fun drawPhotoMagazineTop(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#D9463E")
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, accent)

        // Dải tối mượt ở đỉnh và đáy để giữ tâm ảnh bìa hoàn toàn trong trẻo
        val topScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.42f,
                intArrayOf(Color.argb(215, 14, 17, 24), Color.argb(120, 14, 17, 24), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.42f, topScrim)

        val bottomScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.78f, 0f, h.toFloat(),
                Color.TRANSPARENT, Color.argb(215, 14, 17, 24), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, h * 0.78f, w.toFloat(), h.toFloat(), bottomScrim)

        // Dải nhấn tạp chí mảnh ở đỉnh
        val mastheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.022f, mastheadPaint)

        val padL = w * 0.085f
        if (genre.isNotEmpty()) {
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val pillTextColor = if (isLightColor(accent)) Color.parseColor("#1A1D24") else Color.WHITE
            val pillTop = h * 0.052f
            val pillH = h * 0.044f
            val pillW = (w * 0.46f).coerceAtLeast(w * 0.30f)
            canvas.drawRoundRect(
                RectF(padL, pillTop, padL + pillW, pillTop + pillH),
                pillH * 0.5f, pillH * 0.5f, pillPaint
            )
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = padL + pillW * 0.5f,
                topY = pillTop + pillH * 0.23f,
                maxWidth = (pillW * 0.86f).toInt(),
                textSizePx = w * 0.032f,
                color = pillTextColor,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.09f
            )
        }

        drawLeftAlignedText(
            canvas = canvas,
            text = title,
            leftX = padL,
            topY = if (genre.isNotEmpty()) h * 0.118f else h * 0.068f,
            maxWidth = (w * 0.83f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.095f, minRatio = 0.056f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.10f,
            shadowColor = Color.argb(180, 0, 0, 0)
        )

        // Gạch đứng màu nhấn bên cạnh tên tác giả ở đáy
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRoundRect(
            RectF(padL, h * 0.885f, padL + w * 0.016f, h * 0.942f),
            w * 0.008f, w * 0.008f, barPaint
        )
        drawLeftAlignedText(
            canvas = canvas,
            text = author,
            leftX = padL + w * 0.042f,
            topY = h * 0.893f,
            maxWidth = (w * 0.78f).toInt(),
            textSizePx = w * 0.048f,
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 1
        )
    }

    // -------------------------------------------------------------------------
    // Photo Template 5: Bìa cứng 3D (Realistic 3D hardcover book with spine & page edges)
    // -------------------------------------------------------------------------
    private fun drawPhoto3dHardcover(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#D9A648")
        // 1. Nền studio có chiều sâu lấy sắc thái trầm từ màu nhấn + ảnh mờ rất nhẹ
        val studioTop = blendColors(Color.parseColor("#2A2420"), darkenColor(accent, 0.52f), 0.42f)
        val studioMid = blendColors(Color.parseColor("#1A1715"), darkenColor(accent, 0.68f), 0.35f)
        val studioBot = Color.parseColor("#100E0D")
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(studioTop, studioMid, studioBot),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Ánh sáng studio mềm chiếu từ trên trái
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                w * 0.1f, 0f, w * 0.85f, h * 0.7f,
                withAlpha(lightenColor(accent, 0.45f), 42),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)

        // Tọa độ cuốn sách 3D nổi giữa khung
        val bookLeft = w * 0.085f
        val bookTop = h * 0.068f
        val spineW = w * 0.085f
        val pageThickX = w * 0.044f
        val pageThickY = h * 0.022f
        val coverLeft = bookLeft + spineW
        val coverRight = w - w * 0.115f
        val coverBottom = h - h * 0.095f
        val cornerR = w * 0.020f

        // 2. Bóng đổ 3D nhiều tầng phía dưới và bên phải cuốn sách
        for (layer in 4 downTo 1) {
            val dx = w * 0.011f * layer
            val dy = h * 0.010f * layer
            val alpha = (28 + (5 - layer) * 14).coerceIn(18, 95)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(alpha, 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(
                    bookLeft + dx * 0.7f,
                    bookTop + dy * 0.8f,
                    coverRight + pageThickX + dx,
                    coverBottom + pageThickY + dy
                ),
                cornerR * 1.4f, cornerR * 1.4f, shadowPaint
            )
        }

        // 3. Khối mép giấy kem 3D lộ ra ở cạnh phải và cạnh đáy
        val backCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkenColor(accent, 0.58f)
        }
        canvas.drawRoundRect(
            RectF(
                coverLeft + pageThickX * 0.45f,
                bookTop + pageThickY * 0.7f,
                coverRight + pageThickX + w * 0.008f,
                coverBottom + pageThickY + h * 0.006f
            ),
            cornerR, cornerR, backCoverPaint
        )

        val pagesRect = RectF(
            coverLeft + pageThickX * 0.2f,
            bookTop + pageThickY * 0.45f,
            coverRight + pageThickX,
            coverBottom + pageThickY
        )
        val pagesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverRight, bookTop, coverRight + pageThickX, bookTop,
                intArrayOf(
                    Color.parseColor("#D5C7AE"),
                    Color.parseColor("#F5EEDB"),
                    Color.parseColor("#E3D5BC")
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(pagesRect, cornerR * 0.7f, cornerR * 0.7f, pagesPaint)

        // Các đường vân trang giấy siêu mảnh ở cạnh phải và đáy
        val leafLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(58, 92, 74, 52)
            strokeWidth = (w * 0.0018f).coerceAtLeast(1f)
        }
        val rightEdgeLines = 6
        for (i in 1..rightEdgeLines) {
            val lx = coverRight + (pageThickX * i / (rightEdgeLines + 1f))
            canvas.drawLine(lx, bookTop + pageThickY * 0.6f, lx, coverBottom + pageThickY * 0.75f, leafLinePaint)
        }
        val botEdgeLines = 4
        for (i in 1..botEdgeLines) {
            val ly = coverBottom + (pageThickY * i / (botEdgeLines + 1f))
            canvas.drawLine(coverLeft + w * 0.01f, ly, coverRight + pageThickX * 0.85f, ly, leafLinePaint)
        }

        // 4. Gáy sách 3D bên trái dạng trụ cong ánh sáng thực
        val spineBase = if (isLightColor(accent)) darkenColor(accent, 0.36f) else darkenColor(accent, 0.25f)
        val spinePath = Path().apply {
            addRoundRect(
                RectF(bookLeft, bookTop, coverLeft + w * 0.014f, coverBottom),
                floatArrayOf(cornerR * 1.6f, cornerR * 1.6f, 0f, 0f, 0f, 0f, cornerR * 1.6f, cornerR * 1.6f),
                Path.Direction.CW
            )
        }
        val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bookLeft, 0f, coverLeft, 0f,
                intArrayOf(
                    darkenColor(spineBase, 0.55f),
                    lightenColor(spineBase, 0.18f),
                    spineBase,
                    darkenColor(spineBase, 0.48f)
                ),
                floatArrayOf(0f, 0.28f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(spinePath, spinePaint)

        // Các gân gáy sách nổi 3D (embossed ribs)
        val ribLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(lightenColor(accent, 0.55f), 150)
            strokeWidth = (h * 0.0045f).coerceAtLeast(1.8f)
        }
        val ribDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 0, 0, 0)
            strokeWidth = (h * 0.0045f).coerceAtLeast(1.8f)
        }
        for (r in floatArrayOf(0.18f, 0.36f, 0.64f, 0.82f)) {
            val ry = bookTop + (coverBottom - bookTop) * r
            canvas.drawLine(bookLeft + w * 0.006f, ry, coverLeft - w * 0.004f, ry, ribLight)
            canvas.drawLine(bookLeft + w * 0.006f, ry + h * 0.005f, coverLeft - w * 0.004f, ry + h * 0.005f, ribDark)
        }

        // 5. Mặt bìa trước hiển thị ảnh gốc sắc nét bên trong khung bo góc bìa cứng
        val frontRect = RectF(coverLeft, bookTop, coverRight, coverBottom)
        val frontPath = Path().apply {
            addRoundRect(
                frontRect,
                floatArrayOf(0f, 0f, cornerR, cornerR, cornerR, cornerR, 0f, 0f),
                Path.Direction.CW
            )
        }
        canvas.save()
        canvas.clipPath(frontPath)
        drawBasePhotoOrFallback(canvas, w, h, frontRect, baseCoverBitmap, accent)

        // Rãnh gấp gáy sách (book hinge groove) tạo cảm giác vật lý 3D thật
        val grooveW = w * 0.030f
        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverLeft, 0f, coverLeft + grooveW, 0f,
                intArrayOf(
                    Color.argb(150, 0, 0, 0),
                    Color.argb(65, 255, 255, 255),
                    Color.argb(95, 0, 0, 0),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.35f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(coverLeft, bookTop, coverLeft + grooveW, coverBottom, groovePaint)

        // Lớp bóng sáng chéo nhẹ trên bìa cứng 3D
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverLeft, bookTop, coverRight, bookTop + (coverBottom - bookTop) * 0.55f,
                intArrayOf(Color.argb(54, 255, 255, 255), Color.argb(14, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(frontRect, sheenPaint)

        // Dải tối mượt phía dưới bìa trước để tên sách & tác giả sắc nét
        val frontScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, bookTop + (coverBottom - bookTop) * 0.52f, 0f, coverBottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(175, 14, 12, 10), Color.argb(235, 12, 10, 8)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(coverLeft, bookTop + (coverBottom - bookTop) * 0.52f, coverRight, coverBottom, frontScrim)

        // Đường viền kim loại mảnh bên trong mặt bìa trước
        val innerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(lightenColor(accent, 0.35f), 165)
            strokeWidth = (w * 0.004f).coerceAtLeast(1.3f)
        }
        canvas.drawRect(
            coverLeft + w * 0.036f,
            bookTop + h * 0.028f,
            coverRight - w * 0.030f,
            coverBottom - h * 0.028f,
            innerEdge
        )

        val frontCenterX = (coverLeft + coverRight) * 0.5f
        val frontW = coverRight - coverLeft

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = frontCenterX,
                topY = bookTop + (coverBottom - bookTop) * 0.635f,
                maxWidth = (frontW * 0.80f).toInt(),
                textSizePx = w * 0.031f,
                color = lightenColor(accent, 0.40f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.12f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = frontCenterX,
            topY = bookTop + (coverBottom - bookTop) * (if (genre.isNotEmpty()) 0.685f else 0.665f),
            maxWidth = (frontW * 0.82f).toInt(),
            textSizePx = adaptiveTitleSize(title, frontW.toInt(), baseRatio = 0.095f, minRatio = 0.056f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.12f,
            shadowColor = Color.argb(185, 0, 0, 0)
        )

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = frontCenterX,
            topY = coverBottom - h * 0.072f,
            maxWidth = (frontW * 0.78f).toInt(),
            textSizePx = w * 0.041f,
            color = lightenColor(accent, 0.45f),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
        canvas.restore()

        // Đường sáng viền cạnh bìa cứng sắc nét
        val rimHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(95, 255, 255, 255)
            strokeWidth = (w * 0.003f).coerceAtLeast(1.1f)
        }
        canvas.drawPath(frontPath, rimHighlight)
    }

    // -------------------------------------------------------------------------
    // Photo Template 6: Khung nổi 3D (Layered depth floating artwork + overlapping 3D ribbon)
    // -------------------------------------------------------------------------
    private fun drawPhoto3dFloatingCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#56CCF2")

        // 1. Nền ảnh mờ sâu phía sau tạo hiệu ứng chiều sâu 3D (depth of field)
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, accent)
        val atmosphereScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    withAlpha(darkenColor(accent, 0.78f), 208),
                    withAlpha(darkenColor(accent, 0.86f), 226),
                    Color.argb(242, 11, 14, 22)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), atmosphereScrim)

        // Khung ảnh chính nổi 3D ở 64% trên
        val cardL = w * 0.11f
        val cardT = h * 0.075f
        val cardR = w * 0.89f
        val cardB = h * 0.695f
        val cardRds = w * 0.042f
        val cardRect = RectF(cardL, cardT, cardR, cardB)

        // Tấm nền 3D nghiêng nhẹ phía sau khung ảnh để tạo chiều sâu xếp lớp
        canvas.save()
        canvas.rotate(-3.2f, w * 0.5f, (cardT + cardB) * 0.5f)
        val backPlatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accent, 95)
        }
        canvas.drawRoundRect(
            RectF(cardL - w * 0.01f, cardT + h * 0.008f, cardR + w * 0.01f, cardB + h * 0.008f),
            cardRds, cardRds, backPlatePaint
        )
        canvas.restore()

        // Bóng đổ 3D sâu nhiều tầng dưới khung ảnh chính
        for (i in 4 downTo 1) {
            val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(26 + (5 - i) * 14, 0, 0, 0)
            }
            val off = w * 0.009f * i
            canvas.drawRoundRect(
                RectF(cardL + off * 0.5f, cardT + off * 1.15f, cardR + off * 0.8f, cardB + off * 1.35f),
                cardRds, cardRds, sPaint
            )
        }

        // Vẽ ảnh bìa gốc sắc nét bên trong khung 3D nổi
        val cardClip = Path().apply { addRoundRect(cardRect, cardRds, cardRds, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(cardClip)
        drawBasePhotoOrFallback(canvas, w, h, cardRect, baseCoverBitmap, accent)

        // Ánh phản chiếu thủy tinh nhẹ góc trên trái
        val glassHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cardL, cardT, cardR, cardT + (cardB - cardT) * 0.45f,
                Color.argb(58, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(cardRect, glassHighlight)
        canvas.restore()

        // Viền sáng nổi 3D quanh khung ảnh
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            shader = LinearGradient(
                cardL, cardT, cardR, cardB,
                lightenColor(accent, 0.55f),
                accent,
                Shader.TileMode.CLAMP
            )
            strokeWidth = (w * 0.008f).coerceAtLeast(2.2f)
        }
        canvas.drawRoundRect(cardRect, cardRds, cardRds, cardBorderPaint)

        // Thẻ chữ 3D chồng lấp nhẹ lên cạnh dưới khung ảnh
        val badgeL = w * 0.075f
        val badgeR = w * 0.925f
        val badgeT = h * 0.645f
        val badgeB = h * 0.925f
        val badgeRds = w * 0.036f
        val badgeRect = RectF(badgeL, badgeT, badgeR, badgeB)

        val badgeShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(125, 0, 0, 0) }
        canvas.drawRoundRect(
            RectF(badgeL, badgeT + h * 0.012f, badgeR, badgeB + h * 0.016f),
            badgeRds, badgeRds, badgeShadow
        )

        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                badgeL, badgeT, badgeR, badgeB,
                Color.argb(242, 24, 30, 42),
                Color.argb(248, 14, 18, 28),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(badgeRect, badgeRds, badgeRds, badgeBg)

        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(lightenColor(accent, 0.32f), 205)
            strokeWidth = (w * 0.0055f).coerceAtLeast(1.8f)
        }
        canvas.drawRoundRect(badgeRect, badgeRds, badgeRds, badgeStroke)

        // Thanh sáng màu nhấn dọc cạnh trái thẻ
        val accentStripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRoundRect(
            RectF(badgeL + w * 0.032f, badgeT + h * 0.032f, badgeL + w * 0.048f, badgeB - h * 0.032f),
            w * 0.01f, w * 0.01f, accentStripe
        )

        val textLeft = badgeL + w * 0.078f
        val textMaxW = (badgeR - textLeft - w * 0.045f).toInt()
        if (genre.isNotEmpty()) {
            drawLeftAlignedText(
                canvas = canvas,
                text = genre.uppercase(),
                leftX = textLeft,
                topY = badgeT + h * 0.030f,
                maxWidth = textMaxW,
                textSizePx = w * 0.032f,
                color = lightenColor(accent, 0.30f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.11f
            )
        }

        drawLeftAlignedText(
            canvas = canvas,
            text = title,
            leftX = textLeft,
            topY = badgeT + (if (genre.isNotEmpty()) h * 0.074f else h * 0.046f),
            maxWidth = textMaxW,
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.080f, minRatio = 0.048f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 2,
            lineSpacingMult = 1.12f
        )

        drawLeftAlignedText(
            canvas = canvas,
            text = author,
            leftX = textLeft,
            topY = badgeB - h * 0.062f,
            maxWidth = textMaxW,
            textSizePx = w * 0.042f,
            color = Color.parseColor("#CBD5E1"),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL),
            maxLines = 1
        )
    }

    // -------------------------------------------------------------------------
    // Photo Template 7: Poster điện ảnh (Full-bleed cinematic typography & vignettes)
    // -------------------------------------------------------------------------
    private fun drawPhotoCinemaPoster(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#F2C94C")
        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, accent)

        // Vignette điện ảnh trên và dưới giữ trọn phần giữa ảnh bìa sống động
        val topVignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.24f,
                Color.argb(195, 8, 10, 14),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.24f, topVignette)

        val bottomVignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.50f, 0f, h.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(165, 8, 10, 14), Color.argb(244, 8, 10, 14)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, h * 0.50f, w.toFloat(), h.toFloat(), bottomVignette)

        // Dòng thể loại dạng credit điện ảnh ở đỉnh
        val topHeader = genre.ifBlank { "PHIÊN BẢN ĐẶC BIỆT" }.uppercase()
        drawCenteredText(
            canvas = canvas,
            text = topHeader,
            centerX = w * 0.5f,
            topY = h * 0.055f,
            maxWidth = (w * 0.80f).toInt(),
            textSizePx = w * 0.032f,
            color = lightenColor(accent, 0.35f),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 1,
            letterSpacing = 0.22f,
            shadowColor = Color.argb(160, 0, 0, 0)
        )
        val topRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accent, 190)
            strokeWidth = (w * 0.0035f).coerceAtLeast(1.2f)
        }
        canvas.drawLine(w * 0.36f, h * 0.098f, w * 0.64f, h * 0.098f, topRule)

        // Tiêu đề lớn điện ảnh ở 1/3 dưới
        drawCenteredText(
            canvas = canvas,
            text = title.uppercase(),
            centerX = w * 0.5f,
            topY = h * 0.64f,
            maxWidth = (w * 0.84f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.098f, minRatio = 0.056f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.08f,
            letterSpacing = 0.06f,
            shadowColor = Color.argb(215, 0, 0, 0)
        )

        // Ngôi sao nhỏ + đường kẻ nhấn điện ảnh
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        val divY = h * 0.855f
        canvas.drawLine(w * 0.18f, divY, w * 0.44f, divY, topRule)
        canvas.drawLine(w * 0.56f, divY, w * 0.82f, divY, topRule)
        drawFourPointStar(canvas, w * 0.5f, divY, w * 0.024f, starPaint)

        // Tên tác giả trải rộng chữ kiểu poster phim
        drawCenteredText(
            canvas = canvas,
            text = author.uppercase(),
            centerX = w * 0.5f,
            topY = h * 0.888f,
            maxWidth = (w * 0.82f).toInt(),
            textSizePx = w * 0.038f,
            color = lightenColor(accent, 0.38f),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 1,
            letterSpacing = 0.18f
        )
    }

    // -------------------------------------------------------------------------
    // Photo Template 8: Viền hoàng kim (Art-Deco royal metallic corner frame + cartouche)
    // -------------------------------------------------------------------------
    private fun drawPhotoGoldRoyal(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val gold = customAccentColor ?: Color.parseColor("#E5B84B")
        val lightGold = lightenColor(gold, 0.42f)
        val deepGold = darkenColor(gold, 0.32f)

        drawBasePhotoOrFallback(canvas, w, h, RectF(0f, 0f, w.toFloat(), h.toFloat()), baseCoverBitmap, gold)

        // Khung hoàng kim 2 lớp với góc hình học Art-Deco
        val m1 = w * 0.044f
        val m2 = w * 0.068f
        val metallicStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(lightGold, gold, deepGold, lightGold),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
            strokeWidth = (w * 0.011f).coerceAtLeast(3f)
        }
        val fineStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(lightGold, 210)
            strokeWidth = (w * 0.004f).coerceAtLeast(1.3f)
        }
        canvas.drawRect(m1, m1, w - m1, h - m1, metallicStroke)
        canvas.drawRect(m2, m2, w - m2, h - m2, fineStroke)

        // Họa tiết góc vuông Art-Deco ở 4 góc
        val cBox = w * 0.056f
        val cornerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(darkenColor(gold, 0.72f), 205) }
        val corners = listOf(
            RectF(m1, m1, m1 + cBox, m1 + cBox),
            RectF(w - m1 - cBox, m1, w - m1, m1 + cBox),
            RectF(m1, h - m1 - cBox, m1 + cBox, h - m1),
            RectF(w - m1 - cBox, h - m1 - cBox, w - m1, h - m1)
        )
        val starGold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lightGold }
        for (cRect in corners) {
            canvas.drawRect(cRect, cornerFill)
            canvas.drawRect(cRect, fineStroke)
            drawFourPointStar(canvas, cRect.centerX(), cRect.centerY(), cBox * 0.28f, starGold)
        }

        // Huy hiệu thể loại trên đỉnh (nếu có)
        if (genre.isNotEmpty()) {
            val crestW = w * 0.48f
            val crestH = h * 0.044f
            val crestTop = m2 - crestH * 0.25f
            val crestRect = RectF(w * 0.5f - crestW * 0.5f, crestTop, w * 0.5f + crestW * 0.5f, crestTop + crestH)
            val crestBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(228, 24, 17, 13) }
            canvas.drawRoundRect(crestRect, crestH * 0.5f, crestH * 0.5f, crestBg)
            canvas.drawRoundRect(crestRect, crestH * 0.5f, crestH * 0.5f, fineStroke)
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = w * 0.5f,
                topY = crestTop + crestH * 0.23f,
                maxWidth = (crestW * 0.86f).toInt(),
                textSizePx = w * 0.030f,
                color = lightGold,
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.11f
            )
        }

        // Khung biển tên nhung tối viền vàng ở đáy
        val plateL = w * 0.105f
        val plateR = w * 0.895f
        val plateT = h * 0.625f
        val plateB = h * 0.905f
        val plateRds = w * 0.026f
        val plateRect = RectF(plateL, plateT, plateR, plateB)

        val plateBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                plateL, plateT, plateR, plateB,
                Color.argb(232, 28, 19, 15),
                Color.argb(242, 16, 11, 9),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(plateRect, plateRds, plateRds, plateBg)
        canvas.drawRoundRect(plateRect, plateRds, plateRds, metallicStroke)

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w * 0.5f,
            topY = plateT + h * 0.032f,
            maxWidth = ((plateR - plateL) * 0.86f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.084f, minRatio = 0.050f),
            color = Color.parseColor("#FDF5E6"),
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.14f
        )

        drawDiamondOrnament(canvas, w * 0.5f, plateB - h * 0.072f, w * 0.18f, gold)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w * 0.5f,
            topY = plateB - h * 0.054f,
            maxWidth = ((plateR - plateL) * 0.82f).toInt(),
            textSizePx = w * 0.043f,
            color = lightGold,
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
    }

    // -------------------------------------------------------------------------
    // Photo Template 9: Khung triển lãm (Museum mat-board framing — 100% unobstructed artwork)
    // -------------------------------------------------------------------------
    private fun drawPhotoPolaroidGallery(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#7A3E24")
        val matBg = blendColors(Color.parseColor("#F6F1E7"), accent, 0.07f)
        val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = matBg }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), matPaint)

        // Đường viền mỏng tinh tế sát mép giấy triển lãm
        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(if (isLightColor(accent)) darkenColor(accent, 0.45f) else accent, 150)
            strokeWidth = (w * 0.005f).coerceAtLeast(1.5f)
        }
        val outerM = w * 0.036f
        canvas.drawRect(outerM, outerM, w - outerM, h - outerM, outerBorder)

        // Khung ảnh bìa cũ nguyên vẹn ở 65% trên — không che bất kỳ chữ nào lên tranh
        val artL = w * 0.088f
        val artT = h * 0.068f
        val artR = w * 0.912f
        val artB = h * 0.695f
        val artRect = RectF(artL, artT, artR, artB)

        // Bóng chìm nhẹ dưới khung tranh triển lãm
        val artShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 26, 20, 14) }
        canvas.drawRect(artL + w * 0.010f, artT + h * 0.008f, artR + w * 0.010f, artB + h * 0.008f, artShadow)

        drawBasePhotoOrFallback(canvas, w, h, artRect, baseCoverBitmap, accent)

        val artFrameStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#2B241E")
            strokeWidth = (w * 0.007f).coerceAtLeast(2f)
        }
        canvas.drawRect(artRect, artFrameStroke)

        // Dải ruy-băng đánh dấu sách nhỏ gọn ở góc trên phải khung tranh
        val ribbonW = w * 0.065f
        val ribbonH = h * 0.082f
        val ribL = artR - w * 0.115f
        val ribT = artT - h * 0.006f
        val ribbonPath = Path().apply {
            moveTo(ribL, ribT)
            lineTo(ribL + ribbonW, ribT)
            lineTo(ribL + ribbonW, ribT + ribbonH)
            lineTo(ribL + ribbonW * 0.5f, ribT + ribbonH * 0.78f)
            lineTo(ribL, ribT + ribbonH)
            close()
        }
        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLightColor(accent)) darkenColor(accent, 0.42f) else accent
        }
        canvas.drawPath(ribbonPath, ribbonPaint)

        // Phần chữ biên tập sang trọng ở lề giấy sạch phía dưới tranh
        val inkDark = Color.parseColor("#1E1A16")
        val accentInk = if (isLightColor(accent)) darkenColor(accent, 0.52f) else accent

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = w * 0.5f,
                topY = artB + h * 0.028f,
                maxWidth = (w * 0.80f).toInt(),
                textSizePx = w * 0.031f,
                color = accentInk,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.14f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w * 0.5f,
            topY = artB + (if (genre.isNotEmpty()) h * 0.068f else h * 0.042f),
            maxWidth = (w * 0.82f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.082f, minRatio = 0.048f),
            color = inkDark,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 2,
            lineSpacingMult = 1.12f
        )

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentInk, 175)
            strokeWidth = (w * 0.0045f).coerceAtLeast(1.4f)
        }
        canvas.drawLine(w * 0.40f, h * 0.875f, w * 0.60f, h * 0.875f, rulePaint)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w * 0.5f,
            topY = h * 0.892f,
            maxWidth = (w * 0.80f).toInt(),
            textSizePx = w * 0.042f,
            color = blendColors(inkDark, accentInk, 0.45f),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
    }

    // -------------------------------------------------------------------------
    // Template 1: Giấy cổ điển (Warm aged parchment, double ink frame, serif)
    // -------------------------------------------------------------------------
    private fun drawClassicPaper(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val topPaper = if (customAccentColor != null) {
            blendColors(Color.parseColor("#FAF6EE"), customAccentColor, 0.10f)
        } else {
            Color.parseColor("#F7EEDB")
        }
        val midPaper = if (customAccentColor != null) {
            blendColors(Color.parseColor("#EFE5D2"), customAccentColor, 0.16f)
        } else {
            Color.parseColor("#EAD7B7")
        }
        val botPaper = if (customAccentColor != null) {
            blendColors(Color.parseColor("#E3D3B7"), customAccentColor, 0.22f)
        } else {
            Color.parseColor("#DFC59C")
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(topPaper, midPaper, botPaper),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Gáy sách bên trái tạo chiều sâu cổ điển
        val spineW = w * 0.065f
        val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, spineW, 0f,
                Color.parseColor("#54301D14"),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, spineW, h.toFloat(), spinePaint)

        val borderColor = customAccentColor?.let {
            if (isLightColor(it)) darkenColor(it, 0.48f) else it
        } ?: Color.parseColor("#7A3E24")
        val inkColor = Color.parseColor("#2B1A12")
        val mutedColor = blendColors(inkColor, borderColor, 0.45f)

        val outerMargin = w * 0.075f
        val innerMargin = w * 0.105f

        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            strokeWidth = (w * 0.009f).coerceAtLeast(2f)
        }
        val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            alpha = 180
            strokeWidth = (w * 0.004f).coerceAtLeast(1.2f)
        }
        canvas.drawRect(outerMargin, outerMargin, w - outerMargin, h - outerMargin, outerBorder)
        canvas.drawRect(innerMargin, innerMargin, w - innerMargin, h - innerMargin, innerBorder)

        drawDiamondOrnament(canvas, w / 2f, h * 0.165f, w * 0.18f, borderColor)
        drawDiamondOrnament(canvas, w / 2f, h * 0.775f, w * 0.14f, borderColor)

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = w / 2f,
                topY = h * 0.21f,
                maxWidth = (w * 0.68f).toInt(),
                textSizePx = w * 0.040f,
                color = borderColor,
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.12f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w / 2f,
            topY = if (genre.isNotEmpty()) h * 0.29f else h * 0.26f,
            maxWidth = (w * 0.70f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.095f, minRatio = 0.056f),
            color = inkColor,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 5,
            lineSpacingMult = 1.18f
        )

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w / 2f,
            topY = h * 0.82f,
            maxWidth = (w * 0.68f).toInt(),
            textSizePx = w * 0.052f,
            color = mutedColor,
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 2
        )
    }

    // -------------------------------------------------------------------------
    // Template 2: Tối giản hiện đại (Deep slate + crisp geometric accent)
    // -------------------------------------------------------------------------
    private fun drawModernMinimal(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#E86A33")
        val bgTop = if (customAccentColor != null) {
            blendColors(Color.parseColor("#1D2530"), darkenColor(accent, 0.55f), 0.35f)
        } else {
            Color.parseColor("#1D2530")
        }
        val bgBot = if (customAccentColor != null) {
            blendColors(Color.parseColor("#131922"), darkenColor(accent, 0.72f), 0.35f)
        } else {
            Color.parseColor("#131922")
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                bgTop, bgBot, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.042f, accentPaint)

        val padLeft = w * 0.11f
        canvas.drawRoundRect(
            RectF(padLeft, h * 0.14f, padLeft + w * 0.16f, h * 0.155f),
            w * 0.01f, w * 0.01f,
            accentPaint
        )

        val geoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightenColor(bgTop, 0.12f)
        }
        canvas.drawCircle(w * 0.86f, h * 0.82f, w * 0.28f, geoPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            alpha = 195
            strokeWidth = (w * 0.008f).coerceAtLeast(2f)
        }
        canvas.drawCircle(w * 0.86f, h * 0.82f, w * 0.19f, ringPaint)

        if (genre.isNotEmpty()) {
            drawLeftAlignedText(
                canvas = canvas,
                text = genre.uppercase(),
                leftX = padLeft,
                topY = h * 0.185f,
                maxWidth = (w * 0.78f).toInt(),
                textSizePx = w * 0.039f,
                color = lightenColor(accent, 0.36f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.14f
            )
        }

        drawLeftAlignedText(
            canvas = canvas,
            text = title,
            leftX = padLeft,
            topY = if (genre.isNotEmpty()) h * 0.25f else h * 0.21f,
            maxWidth = (w * 0.78f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.105f, minRatio = 0.060f),
            color = Color.parseColor("#F8F6F0"),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 5,
            lineSpacingMult = 1.12f
        )

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightenColor(bgTop, 0.28f)
            strokeWidth = (w * 0.005f).coerceAtLeast(1.5f)
        }
        canvas.drawLine(padLeft, h * 0.78f, w * 0.62f, h * 0.78f, rulePaint)

        drawLeftAlignedText(
            canvas = canvas,
            text = author,
            leftX = padLeft,
            topY = h * 0.815f,
            maxWidth = (w * 0.74f).toInt(),
            textSizePx = w * 0.052f,
            color = Color.parseColor("#D5DCE6"),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL),
            maxLines = 2
        )
    }

    // -------------------------------------------------------------------------
    // Template 3: Huyền huyễn trầm ấm (Deep velvet + antique gold)
    // -------------------------------------------------------------------------
    private fun drawMysticWarm(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val gold = customAccentColor?.let { lightenColor(it, 0.22f) } ?: Color.parseColor("#DFB256")
        val softGold = customAccentColor ?: Color.parseColor("#B5893D")
        val bgC1 = customAccentColor?.let { darkenColor(it, 0.66f) } ?: Color.parseColor("#351D26")
        val bgC2 = customAccentColor?.let { darkenColor(it, 0.78f) } ?: Color.parseColor("#21121B")
        val bgC3 = customAccentColor?.let { darkenColor(it, 0.88f) } ?: Color.parseColor("#140B12")

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(bgC1, bgC2, bgC3),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = gold
            alpha = 185
            strokeWidth = (w * 0.007f).coerceAtLeast(2f)
        }
        canvas.drawCircle(w / 2f, h * 0.165f, w * 0.075f, moonPaint)
        val innerStarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
        drawFourPointStar(canvas, w / 2f, h * 0.165f, w * 0.042f, innerStarPaint)

        val frameMargin = w * 0.08f
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = softGold
            strokeWidth = (w * 0.006f).coerceAtLeast(1.8f)
        }
        canvas.drawRoundRect(
            RectF(frameMargin, frameMargin, w - frameMargin, h - frameMargin),
            w * 0.05f, w * 0.05f,
            framePaint
        )

        val cornerLen = w * 0.05f
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = gold
            strokeWidth = (w * 0.009f).coerceAtLeast(2.2f)
        }
        val m = frameMargin + w * 0.028f
        canvas.drawLine(m, m, m + cornerLen, m, cornerPaint)
        canvas.drawLine(m, m, m, m + cornerLen, cornerPaint)
        canvas.drawLine(w - m, m, w - m - cornerLen, m, cornerPaint)
        canvas.drawLine(w - m, m, w - m, m + cornerLen, cornerPaint)
        canvas.drawLine(m, h - m, m + cornerLen, h - m, cornerPaint)
        canvas.drawLine(m, h - m, m, h - m - cornerLen, cornerPaint)
        canvas.drawLine(w - m, h - m, w - m - cornerLen, h - m, cornerPaint)
        canvas.drawLine(w - m, h - m, w - m, h - m - cornerLen, cornerPaint)

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = "✦  ${genre.uppercase()}  ✦",
                centerX = w / 2f,
                topY = h * 0.26f,
                maxWidth = (w * 0.72f).toInt(),
                textSizePx = w * 0.036f,
                color = gold,
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.09f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w / 2f,
            topY = if (genre.isNotEmpty()) h * 0.325f else h * 0.295f,
            maxWidth = (w * 0.72f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.096f, minRatio = 0.056f),
            color = Color.parseColor("#FBEAD0"),
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 5,
            lineSpacingMult = 1.18f
        )

        drawDiamondOrnament(canvas, w / 2f, h * 0.755f, w * 0.20f, softGold)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w / 2f,
            topY = h * 0.80f,
            maxWidth = (w * 0.70f).toInt(),
            textSizePx = w * 0.050f,
            color = gold,
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL),
            maxLines = 2
        )
    }

    // -------------------------------------------------------------------------
    // Template 4: Văn học thanh lịch (Soft ivory & editorial split band)
    // -------------------------------------------------------------------------
    private fun drawElegantLiterary(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val bandPrimary = customAccentColor?.let {
            if (isLightColor(it)) darkenColor(it, 0.45f) else it
        } ?: Color.parseColor("#2E5A4C")
        val bandDeep = darkenColor(bandPrimary, 0.28f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blendColors(Color.parseColor("#F4F6F1"), bandPrimary, 0.05f)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val lowerBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.64f, w.toFloat(), h.toFloat(),
                bandPrimary, bandDeep, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, h * 0.66f, w.toFloat(), h.toFloat(), lowerBandPaint)

        val goldLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7A56B")
            strokeWidth = (w * 0.008f).coerceAtLeast(2f)
        }
        canvas.drawLine(0f, h * 0.66f, w.toFloat(), h * 0.66f, goldLinePaint)

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = blendColors(Color.parseColor("#C3CFC6"), bandPrimary, 0.25f)
            strokeWidth = (w * 0.004f).coerceAtLeast(1.2f)
        }
        val m = w * 0.07f
        canvas.drawRect(m, m, w - m, h - m, framePaint)

        val topLabel = genre.ifBlank { "TÁC PHẨM CHỌN LỌC" }.uppercase()
        drawCenteredText(
            canvas = canvas,
            text = topLabel,
            centerX = w / 2f,
            topY = h * 0.135f,
            maxWidth = (w * 0.72f).toInt(),
            textSizePx = w * 0.036f,
            color = bandPrimary,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 1,
            letterSpacing = 0.16f
        )

        val shortRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bandPrimary
            strokeWidth = (w * 0.005f).coerceAtLeast(1.5f)
        }
        canvas.drawLine(w * 0.42f, h * 0.185f, w * 0.58f, h * 0.185f, shortRule)

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w / 2f,
            topY = h * 0.235f,
            maxWidth = (w * 0.74f).toInt(),
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.095f, minRatio = 0.056f),
            color = Color.parseColor("#1D2A24"),
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 5,
            lineSpacingMult = 1.18f
        )

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w / 2f,
            topY = h * 0.755f,
            maxWidth = (w * 0.74f).toInt(),
            textSizePx = w * 0.056f,
            color = Color.parseColor("#F4F6F1"),
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL),
            maxLines = 2
        )
    }

    // -------------------------------------------------------------------------
    // Template 5: Bìa da thủ công (Saddle leather, embossed ribs, stitched trim)
    // -------------------------------------------------------------------------
    private fun drawHandcraftedLeather(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val baseLeather = customAccentColor?.let {
            if (isLightColor(it)) darkenColor(it, 0.56f) else darkenColor(it, 0.24f)
        } ?: Color.parseColor("#6D3523")
        val midLeather = darkenColor(baseLeather, 0.24f)
        val deepLeather = darkenColor(baseLeather, 0.46f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(baseLeather, midLeather, deepLeather),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val spineW = w * 0.115f
        val spineDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkenColor(deepLeather, 0.22f)
        }
        canvas.drawRect(0f, 0f, spineW, h.toFloat(), spineDark)

        val spineSeam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightenColor(baseLeather, 0.22f)
            strokeWidth = (w * 0.006f).coerceAtLeast(1.8f)
        }
        canvas.drawLine(spineW, 0f, spineW, h.toFloat(), spineSeam)

        val ribPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightenColor(midLeather, 0.16f)
        }
        for (ratio in floatArrayOf(0.18f, 0.38f, 0.62f, 0.82f)) {
            canvas.drawRect(0f, h * ratio, spineW, h * ratio + h * 0.015f, ribPaint)
        }

        val stitchMargin = w * 0.065f
        val stitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#D4AE6E")
            alpha = 185
            strokeWidth = (w * 0.005f).coerceAtLeast(1.5f)
            pathEffect = DashPathEffect(floatArrayOf(w * 0.024f, w * 0.016f), 0f)
        }
        canvas.drawRoundRect(
            RectF(spineW + stitchMargin * 0.6f, stitchMargin, w - stitchMargin, h - stitchMargin),
            w * 0.025f, w * 0.025f,
            stitchPaint
        )

        val contentCenterX = spineW + (w - spineW) / 2f
        val plaqueLeft = spineW + (w - spineW) * 0.11f
        val plaqueRight = w - (w - spineW) * 0.11f
        val plaqueTop = h * 0.21f
        val plaqueBottom = h * 0.63f

        val plaqueBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkenColor(midLeather, 0.26f)
        }
        val plaqueBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#E3C07B")
            strokeWidth = (w * 0.007f).coerceAtLeast(2f)
        }
        val plaqueRect = RectF(plaqueLeft, plaqueTop, plaqueRight, plaqueBottom)
        canvas.drawRoundRect(plaqueRect, w * 0.025f, w * 0.025f, plaqueBg)
        canvas.drawRoundRect(plaqueRect, w * 0.025f, w * 0.025f, plaqueBorder)

        val goldColor = Color.parseColor("#F2D59B")
        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = contentCenterX,
                topY = h * 0.135f,
                maxWidth = ((w - spineW) * 0.72f).toInt(),
                textSizePx = w * 0.036f,
                color = Color.parseColor("#D4AE6E"),
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.11f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = contentCenterX,
            topY = h * 0.265f,
            maxWidth = ((plaqueRight - plaqueLeft) * 0.84f).toInt(),
            textSizePx = adaptiveTitleSize(title, (w - spineW).toInt(), baseRatio = 0.098f, minRatio = 0.056f),
            color = goldColor,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 4,
            lineSpacingMult = 1.15f
        )

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = contentCenterX,
            topY = h * 0.74f,
            maxWidth = ((w - spineW) * 0.76f).toInt(),
            textSizePx = w * 0.052f,
            color = Color.parseColor("#E6C88C"),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 2
        )
    }

    // -------------------------------------------------------------------------
    // Photo 3D Template 10: Hộp lụa 3D giữ ảnh (Collector's Edition Hardcover sliding out of Slipcase)
    // -------------------------------------------------------------------------
    private fun drawPhoto3dCollectorSlipcase(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#D9AE5F")
        val caseBase = if (customAccentColor != null && !isLightColor(customAccentColor)) {
            darkenColor(customAccentColor, 0.45f)
        } else {
            Color.parseColor("#1D2A27")
        }
        val foilColor = if (isLightColor(accent)) accent else lightenColor(accent, 0.28f)

        // 1. Nền studio triển lãm trầm ấm có ánh rọi từ góc trên trái
        val studioBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    blendColors(Color.parseColor("#2A2622"), caseBase, 0.35f),
                    Color.parseColor("#181614"),
                    Color.parseColor("#0E0D0C")
                ),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), studioBg)

        val spotlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                w * 0.08f, 0f, w * 0.90f, h * 0.78f,
                withAlpha(foilColor, 46),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), spotlight)

        // 2. Tọa độ Hộp lụa 3D (trái) và Quyển sách bìa cứng 3D trượt ra (phải)
        val caseL = w * 0.065f
        val caseT = h * 0.075f
        val caseR = w * 0.245f
        val caseB = h * 0.905f
        val bookL = w * 0.195f
        val bookT = h * 0.092f
        val bookR = w * 0.870f
        val bookB = h * 0.888f
        val pageThickX = w * 0.048f
        val pageThickY = h * 0.024f
        val cornerR = w * 0.022f

        // Bóng đổ mềm nhiều tầng xuống mặt bàn studio
        for (layer in 4 downTo 1) {
            val dx = w * 0.012f * layer
            val dy = h * 0.011f * layer
            val shPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((24 + (5 - layer) * 14).coerceIn(18, 92), 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(caseL + dx * 0.4f, caseT + dy * 0.7f, bookR + pageThickX + dx, bookB + pageThickY + dy),
                cornerR * 1.4f, cornerR * 1.4f, shPaint
            )
        }

        // 3. Khối mép giấy kem 3D của quyển sách trượt ra bên phải & đáy
        val backBoard = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenColor(caseBase, 0.35f) }
        canvas.drawRoundRect(
            RectF(bookL + w * 0.04f, bookT + pageThickY * 0.65f, bookR + pageThickX + w * 0.008f, bookB + pageThickY + h * 0.006f),
            cornerR, cornerR, backBoard
        )
        val pagesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bookR, 0f, bookR + pageThickX, 0f,
                intArrayOf(Color.parseColor("#CFC1A6"), Color.parseColor("#F7F0DE"), Color.parseColor("#DFD1B5")),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(bookL + w * 0.03f, bookT + pageThickY * 0.42f, bookR + pageThickX, bookB + pageThickY),
            cornerR * 0.7f, cornerR * 0.7f, pagesPaint
        )
        val leafPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(62, 95, 76, 52)
            strokeWidth = (w * 0.0018f).coerceAtLeast(1f)
        }
        for (i in 1..6) {
            val lx = bookR + (pageThickX * i / 7f)
            canvas.drawLine(lx, bookT + pageThickY * 0.55f, lx, bookB + pageThickY * 0.78f, leafPaint)
        }
        for (i in 1..4) {
            val ly = bookB + (pageThickY * i / 5f)
            canvas.drawLine(bookL + w * 0.04f, ly, bookR + pageThickX * 0.86f, ly, leafPaint)
        }

        // 4. Mặt bìa trước của quyển sách hiển thị trọn ảnh gốc + rãnh ánh sáng 3D
        val frontRect = RectF(bookL, bookT, bookR, bookB)
        val frontPath = Path().apply {
            addRoundRect(frontRect, cornerR, cornerR, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(frontPath)
        drawBasePhotoOrFallback(canvas, w, h, frontRect, baseCoverBitmap, accent)

        // Bóng đổ sâu từ mép hộp lụa 3D đè sang bìa sách
        val caseShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                caseR - w * 0.01f, 0f, caseR + w * 0.075f, 0f,
                intArrayOf(Color.argb(195, 0, 0, 0), Color.argb(85, 0, 0, 0), Color.TRANSPARENT),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(bookL, bookT, caseR + w * 0.075f, bookB, caseShadow)

        // Ánh bóng lụa chéo nhẹ lên bìa cứng
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bookL, bookT, bookR, bookT + (bookB - bookT) * 0.50f,
                intArrayOf(Color.argb(46, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(frontRect, sheen)

        // Dải tối mượt phía đáy giữ sắc nét chữ
        val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, bookT + (bookB - bookT) * 0.54f, 0f, bookB,
                intArrayOf(Color.TRANSPARENT, Color.argb(180, 12, 14, 14), Color.argb(238, 10, 11, 12)),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(bookL, bookT + (bookB - bookT) * 0.54f, bookR, bookB, scrim)

        // Viền mạ vàng mảnh bên trong mặt bìa sách
        val foilStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(foilColor, 185)
            strokeWidth = (w * 0.0042f).coerceAtLeast(1.4f)
        }
        canvas.drawRect(
            caseR + w * 0.028f,
            bookT + h * 0.026f,
            bookR - w * 0.028f,
            bookB - h * 0.026f,
            foilStroke
        )

        val contentCenterX = (caseR + bookR) * 0.5f
        val contentW = (bookR - caseR).coerceAtLeast(w * 0.45f)
        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = "✦  ${genre.uppercase()}  ✦",
                centerX = contentCenterX,
                topY = bookT + (bookB - bookT) * 0.635f,
                maxWidth = (contentW * 0.84f).toInt(),
                textSizePx = w * 0.029f,
                color = foilColor,
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.10f
            )
        }
        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = contentCenterX,
            topY = bookT + (bookB - bookT) * (if (genre.isNotEmpty()) 0.682f else 0.660f),
            maxWidth = (contentW * 0.84f).toInt(),
            textSizePx = adaptiveTitleSize(title, contentW.toInt(), baseRatio = 0.105f, minRatio = 0.060f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.12f,
            shadowColor = Color.argb(190, 0, 0, 0)
        )
        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = contentCenterX,
            topY = bookB - h * 0.068f,
            maxWidth = (contentW * 0.80f).toInt(),
            textSizePx = w * 0.039f,
            color = lightenColor(foilColor, 0.25f),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
        canvas.restore()

        // Viền sáng cạnh bìa cứng
        val bookRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(90, 255, 255, 255)
            strokeWidth = (w * 0.0028f).coerceAtLeast(1.1f)
        }
        canvas.drawPath(frontPath, bookRim)

        // 5. Hộp lụa 3D bao ngoài bên trái có khuyết bán nguyệt móc tay (slipcase thumb notch) & viền nhũ vàng
        val notchCenterY = (caseT + caseB) * 0.50f
        val notchR = h * 0.044f
        val slipcasePath = Path().apply {
            moveTo(caseL + cornerR, caseT)
            lineTo(caseR, caseT)
            lineTo(caseR, notchCenterY - notchR)
            arcTo(
                RectF(caseR - notchR * 0.95f, notchCenterY - notchR, caseR + notchR * 0.95f, notchCenterY + notchR),
                -90f,
                -180f,
                false
            )
            lineTo(caseR, caseB)
            lineTo(caseL + cornerR, caseB)
            quadTo(caseL, caseB, caseL, caseB - cornerR)
            lineTo(caseL, caseT + cornerR)
            quadTo(caseL, caseT, caseL + cornerR, caseT)
            close()
        }
        val slipcasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                caseL, 0f, caseR, 0f,
                intArrayOf(
                    darkenColor(caseBase, 0.45f),
                    lightenColor(caseBase, 0.14f),
                    caseBase,
                    darkenColor(caseBase, 0.30f)
                ),
                floatArrayOf(0f, 0.24f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(slipcasePath, slipcasePaint)

        // Gân nhũ vàng sang trọng trên hộp lụa 3D
        val caseFoil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = foilColor
            strokeWidth = (w * 0.0045f).coerceAtLeast(1.5f)
        }
        canvas.drawLine(caseL + w * 0.025f, caseT + h * 0.06f, caseR - w * 0.018f, caseT + h * 0.06f, caseFoil)
        canvas.drawLine(caseL + w * 0.025f, caseT + h * 0.072f, caseR - w * 0.018f, caseT + h * 0.072f, caseFoil)
        canvas.drawLine(caseL + w * 0.025f, caseB - h * 0.06f, caseR - w * 0.018f, caseB - h * 0.06f, caseFoil)
        canvas.drawLine(caseL + w * 0.025f, caseB - h * 0.072f, caseR - w * 0.018f, caseB - h * 0.072f, caseFoil)

        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = foilColor }
        drawFourPointStar(canvas, (caseL + caseR) * 0.48f, caseT + h * 0.14f, w * 0.024f, starPaint)
        drawFourPointStar(canvas, (caseL + caseR) * 0.48f, caseB - h * 0.14f, w * 0.024f, starPaint)

        val caseRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(foilColor, 175)
            strokeWidth = (w * 0.004f).coerceAtLeast(1.3f)
        }
        canvas.drawPath(slipcasePath, caseRim)
    }

    // -------------------------------------------------------------------------
    // Photo 3D Template 11: Kính nổi 3D giữ ảnh (Levitating 3D Crystal Acrylic Frame)
    // -------------------------------------------------------------------------
    private fun drawPhoto3dCrystalPrism(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        baseCoverBitmap: Bitmap?,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#7DD3FC")
        val deepBgTop = blendColors(Color.parseColor("#111827"), darkenColor(accent, 0.55f), 0.35f)
        val deepBgBot = Color.parseColor("#090D16")

        // 1. Nền ánh sáng cực quang tinh tế
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(deepBgTop, Color.parseColor("#131B2E"), deepBgBot),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Luồng sáng chéo phát quang phía sau khối pha lê
        val auroraBeam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.12f, w.toFloat(), h * 0.72f,
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(accent, 75),
                    withAlpha(lightenColor(accent, 0.5f), 38),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.32f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), auroraBeam)

        // 2. Khối pha lê 3D nổi có vát cạnh dày (crystal bevel plinth)
        val frameL = w * 0.088f
        val frameT = h * 0.062f
        val frameR = w * 0.912f
        val frameB = h * 0.918f
        val frameRds = w * 0.048f
        val depthX = w * 0.022f
        val depthY = h * 0.016f

        // Bóng đổ nổi lơ lửng mềm mại nhiều lớp
        for (layer in 5 downTo 1) {
            val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((16 + (6 - layer) * 14).coerceIn(14, 96), 0, 0, 0)
            }
            val offX = w * 0.008f * layer
            val offY = h * 0.009f * layer
            canvas.drawRoundRect(
                RectF(frameL + offX * 0.6f, frameT + offY, frameR + depthX + offX, frameB + depthY + offY * 1.25f),
                frameRds, frameRds, sPaint
            )
        }

        // Thành cạnh pha lê 3D phía phải & đáy (độ dày kính trong suốt)
        val crystalSide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                frameL, frameT, frameR + depthX, frameB + depthY,
                intArrayOf(
                    withAlpha(lightenColor(accent, 0.55f), 195),
                    withAlpha(accent, 145),
                    withAlpha(darkenColor(accent, 0.35f), 210)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(frameL + depthX * 0.45f, frameT + depthY * 0.45f, frameR + depthX, frameB + depthY),
            frameRds, frameRds, crystalSide
        )

        // Mặt trước khối pha lê
        val outerRect = RectF(frameL, frameT, frameR, frameB)
        val glassBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                frameL, frameT, frameR, frameB,
                Color.argb(235, 22, 30, 46),
                Color.argb(245, 13, 18, 30),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(outerRect, frameRds, frameRds, glassBody)

        // Khung ảnh gốc sắc nét nằm gọn trong khung kính 3D
        val artPad = w * 0.036f
        val artRect = RectF(frameL + artPad, frameT + artPad, frameR - artPad, h * 0.665f)
        val artRds = w * 0.032f
        val artClip = Path().apply { addRoundRect(artRect, artRds, artRds, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(artClip)
        drawBasePhotoOrFallback(canvas, w, h, artRect, baseCoverBitmap, accent)

        // Phản chiếu lăng kính chéo sắc nét trên bề mặt ảnh
        val prismSheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                artRect.left, artRect.top, artRect.right, artRect.bottom,
                intArrayOf(
                    Color.argb(72, 255, 255, 255),
                    Color.argb(18, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.argb(30, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.28f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(artRect, prismSheen)
        canvas.restore()

        // Viền sáng mảnh quanh khung ảnh
        val artStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(lightenColor(accent, 0.55f), 190)
            strokeWidth = (w * 0.0045f).coerceAtLeast(1.5f)
        }
        canvas.drawRoundRect(artRect, artRds, artRds, artStroke)

        // Thanh sáng phát quang ngang giữa ảnh và phần tiêu đề
        val glowBarY = h * 0.688f
        val glowBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                artRect.left, glowBarY, artRect.right, glowBarY,
                intArrayOf(Color.TRANSPARENT, lightenColor(accent, 0.35f), accent, Color.TRANSPARENT),
                floatArrayOf(0f, 0.25f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
            strokeWidth = (h * 0.004f).coerceAtLeast(2.2f)
        }
        canvas.drawLine(artRect.left, glowBarY, artRect.right, glowBarY, glowBarPaint)

        // Chữ tiêu đề & tác giả trong khoang kính dưới
        val textW = (artRect.width() * 0.94f).toInt()
        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = w * 0.5f,
                topY = h * 0.706f,
                maxWidth = textW,
                textSizePx = w * 0.030f,
                color = lightenColor(accent, 0.35f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.14f
            )
        }
        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = w * 0.5f,
            topY = if (genre.isNotEmpty()) h * 0.742f else h * 0.720f,
            maxWidth = textW,
            textSizePx = adaptiveTitleSize(title, w, baseRatio = 0.078f, minRatio = 0.046f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 2,
            lineSpacingMult = 1.12f
        )
        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = w * 0.5f,
            topY = frameB - h * 0.056f,
            maxWidth = textW,
            textSizePx = w * 0.040f,
            color = Color.parseColor("#CBD5E1"),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL),
            maxLines = 1
        )

        // Đường sáng viền pha lê sắc nét bao ngoài
        val outerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            shader = LinearGradient(
                frameL, frameT, frameR, frameB,
                intArrayOf(Color.argb(220, 255, 255, 255), withAlpha(accent, 190), Color.argb(120, 255, 255, 255)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            strokeWidth = (w * 0.0065f).coerceAtLeast(2.2f)
        }
        canvas.drawRoundRect(outerRect, frameRds, frameRds, outerRim)
    }

    // -------------------------------------------------------------------------
    // Standalone 3D Template 6: Sách cổ 3D mạ vàng (Antique Royal Gilded Hardcover Tome)
    // -------------------------------------------------------------------------
    private fun drawCollector3dGildedTome(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val gold = Color.parseColor("#E5BE67")
        val goldBright = Color.parseColor("#FFF0B8")
        val goldDark = Color.parseColor("#9E7428")
        val leatherMain = if (customAccentColor != null && !isLightColor(customAccentColor)) {
            darkenColor(customAccentColor, 0.32f)
        } else {
            Color.parseColor("#17362D") // Xanh ngọc lục bảo cổ điển hoàng gia
        }
        val leatherDeep = darkenColor(leatherMain, 0.42f)

        // 1. Nền nhung trưng bày cổ điển có ánh đèn vàng ấm
        val studioBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#2A221A"), Color.parseColor("#191410"), Color.parseColor("#0F0C0A")),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), studioBg)

        val warmLamp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                w * 0.15f, 0f, w * 0.85f, h * 0.72f,
                Color.argb(48, 255, 224, 140),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), warmLamp)

        // 2. Hình khối quyển cổ thư 3D dày dặn (gáy tròn 5 gân nổi + mép trang giấy mạ vàng)
        val bookL = w * 0.085f
        val bookT = h * 0.068f
        val spineW = w * 0.092f
        val coverL = bookL + spineW
        val coverR = w * 0.868f
        val coverB = h * 0.892f
        val pageThickX = w * 0.052f
        val pageThickY = h * 0.026f
        val cornerR = w * 0.022f

        for (layer in 4 downTo 1) {
            val dx = w * 0.012f * layer
            val dy = h * 0.011f * layer
            val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((26 + (5 - layer) * 15).coerceIn(18, 96), 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(bookL + dx * 0.6f, bookT + dy * 0.75f, coverR + pageThickX + dx, coverB + pageThickY + dy),
                cornerR * 1.4f, cornerR * 1.4f, sPaint
            )
        }

        // Bìa sau & khối trang giấy mạ vàng óng ánh
        val backPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = leatherDeep }
        canvas.drawRoundRect(
            RectF(coverL + w * 0.02f, bookT + pageThickY * 0.65f, coverR + pageThickX + w * 0.010f, coverB + pageThickY + h * 0.008f),
            cornerR, cornerR, backPaint
        )
        val gildedPagesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverR, bookT, coverR + pageThickX, coverB,
                intArrayOf(Color.parseColor("#C79F4B"), Color.parseColor("#F5DF9E"), Color.parseColor("#B88C38")),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(coverL + w * 0.01f, bookT + pageThickY * 0.40f, coverR + pageThickX, coverB + pageThickY),
            cornerR * 0.7f, cornerR * 0.7f, gildedPagesPaint
        )
        val pageLeaf = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(68, 102, 72, 24)
            strokeWidth = (w * 0.0018f).coerceAtLeast(1f)
        }
        for (i in 1..6) {
            val lx = coverR + (pageThickX * i / 7f)
            canvas.drawLine(lx, bookT + pageThickY * 0.55f, lx, coverB + pageThickY * 0.78f, pageLeaf)
        }
        for (i in 1..4) {
            val ly = coverB + (pageThickY * i / 5f)
            canvas.drawLine(coverL + w * 0.01f, ly, coverR + pageThickX * 0.86f, ly, pageLeaf)
        }

        // 3. Gáy da 3D tròn nổi với 5 gân mạ vàng cổ điển
        val spinePath = Path().apply {
            addRoundRect(
                RectF(bookL, bookT, coverL + w * 0.015f, coverB),
                floatArrayOf(cornerR * 1.6f, cornerR * 1.6f, 0f, 0f, 0f, 0f, cornerR * 1.6f, cornerR * 1.6f),
                Path.Direction.CW
            )
        }
        val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bookL, 0f, coverL, 0f,
                intArrayOf(darkenColor(leatherDeep, 0.35f), lightenColor(leatherMain, 0.16f), leatherMain, leatherDeep),
                floatArrayOf(0f, 0.28f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(spinePath, spinePaint)

        val ribGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gold
            strokeWidth = (h * 0.0046f).coerceAtLeast(2.0f)
        }
        val ribShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 0, 0, 0)
            strokeWidth = (h * 0.0046f).coerceAtLeast(2.0f)
        }
        for (r in floatArrayOf(0.14f, 0.32f, 0.50f, 0.68f, 0.86f)) {
            val ry = bookT + (coverB - bookT) * r
            canvas.drawLine(bookL + w * 0.007f, ry, coverL - w * 0.005f, ry, ribGold)
            canvas.drawLine(bookL + w * 0.007f, ry + h * 0.0052f, coverL - w * 0.005f, ry + h * 0.0052f, ribShadow)
        }

        // 4. Mặt bìa da cứng 3D
        val frontRect = RectF(coverL, bookT, coverR, coverB)
        val frontPath = Path().apply {
            addRoundRect(
                frontRect,
                floatArrayOf(0f, 0f, cornerR, cornerR, cornerR, cornerR, 0f, 0f),
                Path.Direction.CW
            )
        }
        canvas.save()
        canvas.clipPath(frontPath)

        val frontLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverL, bookT, coverR, coverB,
                intArrayOf(lightenColor(leatherMain, 0.12f), leatherMain, leatherDeep),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(frontRect, frontLeatherPaint)

        // Rãnh gấp gáy da chân thực
        val hingePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverL, 0f, coverL + w * 0.036f, 0f,
                intArrayOf(Color.argb(170, 0, 0, 0), Color.argb(58, 255, 240, 200), Color.argb(95, 0, 0, 0), Color.TRANSPARENT),
                floatArrayOf(0f, 0.34f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(coverL, bookT, coverL + w * 0.036f, coverB, hingePaint)

        // Khung viền kép mạ vàng ép kim
        val padL = coverL + w * 0.056f
        val padR = coverR - w * 0.044f
        val padT = bookT + h * 0.040f
        val padB = coverB - h * 0.040f
        val goldGradient = LinearGradient(
            padL, padT, padR, padB,
            intArrayOf(goldBright, gold, goldDark, goldBright),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        val outerGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            shader = goldGradient
            strokeWidth = (w * 0.0082f).coerceAtLeast(2.6f)
        }
        val innerGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(gold, 185)
            strokeWidth = (w * 0.0032f).coerceAtLeast(1.2f)
        }
        canvas.drawRect(padL, padT, padR, padB, outerGoldPaint)
        canvas.drawRect(padL + w * 0.018f, padT + h * 0.014f, padR - w * 0.018f, padB - h * 0.014f, innerGoldPaint)

        // 4 góc đồng thau bọc góc sách cổ (brass corner guards)
        val cornerSpan = w * 0.072f
        val cornerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = goldGradient }
        val corners = listOf(
            Path().apply { moveTo(coverR, bookT); lineTo(coverR - cornerSpan, bookT); lineTo(coverR, bookT + cornerSpan); close() },
            Path().apply { moveTo(coverR, coverB); lineTo(coverR - cornerSpan, coverB); lineTo(coverR, coverB - cornerSpan); close() }
        )
        corners.forEach { canvas.drawPath(it, cornerFill) }

        // Huy hiệu hoàng kim dập chìm ở trung tâm phần trên
        val cx = (padL + padR) * 0.5f
        val frontInnerW = padR - padL
        val emblemY = bookT + (coverB - bookT) * 0.21f
        val emblemRx = frontInnerW * 0.24f
        val emblemRy = h * 0.068f
        val medalFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) }
        canvas.drawOval(RectF(cx - emblemRx, emblemY - emblemRy, cx + emblemRx, emblemY + emblemRy), medalFill)
        canvas.drawOval(RectF(cx - emblemRx, emblemY - emblemRy, cx + emblemRx, emblemY + emblemRy), outerGoldPaint)
        canvas.drawOval(
            RectF(cx - emblemRx * 0.82f, emblemY - emblemRy * 0.80f, cx + emblemRx * 0.82f, emblemY + emblemRy * 0.80f),
            innerGoldPaint
        )
        drawFourPointStar(canvas, cx, emblemY, emblemRy * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = goldGradient })

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = cx,
                topY = bookT + (coverB - bookT) * 0.335f,
                maxWidth = (frontInnerW * 0.84f).toInt(),
                textSizePx = w * 0.030f,
                color = goldBright,
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.14f
            )
        }

        // Khung chữ dập nổi trung tâm
        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = cx,
            topY = bookT + (coverB - bookT) * (if (genre.isNotEmpty()) 0.405f else 0.375f),
            maxWidth = (frontInnerW * 0.84f).toInt(),
            textSizePx = adaptiveTitleSize(title, frontInnerW.toInt(), baseRatio = 0.118f, minRatio = 0.066f),
            color = goldBright,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 4,
            lineSpacingMult = 1.14f,
            shadowColor = Color.argb(190, 0, 0, 0)
        )

        drawDiamondOrnament(canvas, cx, bookT + (coverB - bookT) * 0.745f, frontInnerW * 0.28f, gold)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = cx,
            topY = bookT + (coverB - bookT) * 0.795f,
            maxWidth = (frontInnerW * 0.82f).toInt(),
            textSizePx = w * 0.043f,
            color = gold,
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 2
        )

        // Ánh sáng phủ nhẹ mặt bìa da
        val topSheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverL, bookT, coverR, bookT + (coverB - bookT) * 0.46f,
                Color.argb(38, 255, 250, 235),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(frontRect, topSheen)
        canvas.restore()

        val rimStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(goldBright, 110)
            strokeWidth = (w * 0.003f).coerceAtLeast(1.1f)
        }
        canvas.drawPath(frontPath, rimStroke)
    }

    // -------------------------------------------------------------------------
    // Standalone 3D Template 7: Bìa 3D phù điêu ánh kim (Museum Paper-Cut Bas-Relief 3D Hardcover)
    // -------------------------------------------------------------------------
    private fun drawSculpted3dReliefEdition(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String,
        customAccentColor: Int?
    ) {
        val accent = customAccentColor ?: Color.parseColor("#E6A95C")
        val slateBase = if (customAccentColor != null && !isLightColor(customAccentColor)) {
            darkenColor(customAccentColor, 0.42f)
        } else {
            Color.parseColor("#1E293B")
        }
        val warmGold = if (isLightColor(accent)) accent else lightenColor(accent, 0.25f)

        // 1. Nền triển lãm tối giản làm nổi bật quyển sách 3D
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    blendColors(Color.parseColor("#2A2F3B"), slateBase, 0.35f),
                    Color.parseColor("#161A22"),
                    Color.parseColor("#0D1016")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 2. Quyển sách 3D (gáy vải satin + khối trang giấy ngà dày + đổ bóng mềm)
        val bookL = w * 0.088f
        val bookT = h * 0.068f
        val spineW = w * 0.082f
        val coverL = bookL + spineW
        val coverR = w * 0.870f
        val coverB = h * 0.892f
        val pageThickX = w * 0.048f
        val pageThickY = h * 0.024f
        val cornerR = w * 0.022f

        for (layer in 4 downTo 1) {
            val dx = w * 0.012f * layer
            val dy = h * 0.011f * layer
            val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((24 + (5 - layer) * 14).coerceIn(18, 92), 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(bookL + dx * 0.6f, bookT + dy * 0.75f, coverR + pageThickX + dx, coverB + pageThickY + dy),
                cornerR * 1.4f, cornerR * 1.4f, sh
            )
        }

        // Khối trang giấy ngà 3D
        val backCover = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenColor(slateBase, 0.35f) }
        canvas.drawRoundRect(
            RectF(coverL + w * 0.02f, bookT + pageThickY * 0.65f, coverR + pageThickX + w * 0.008f, coverB + pageThickY + h * 0.006f),
            cornerR, cornerR, backCover
        )
        val pageBlock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverR, 0f, coverR + pageThickX, 0f,
                intArrayOf(Color.parseColor("#D4CBB8"), Color.parseColor("#FAF6EC"), Color.parseColor("#E3DAC8")),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(coverL + w * 0.01f, bookT + pageThickY * 0.42f, coverR + pageThickX, coverB + pageThickY),
            cornerR * 0.7f, cornerR * 0.7f, pageBlock
        )
        val leafLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(56, 86, 78, 66)
            strokeWidth = (w * 0.0018f).coerceAtLeast(1f)
        }
        for (i in 1..6) {
            val lx = coverR + (pageThickX * i / 7f)
            canvas.drawLine(lx, bookT + pageThickY * 0.55f, lx, coverB + pageThickY * 0.76f, leafLine)
        }
        for (i in 1..4) {
            val ly = coverB + (pageThickY * i / 5f)
            canvas.drawLine(coverL + w * 0.01f, ly, coverR + pageThickX * 0.85f, ly, leafLine)
        }

        // Gáy sách vải satin 3D
        val spinePath = Path().apply {
            addRoundRect(
                RectF(bookL, bookT, coverL + w * 0.014f, coverB),
                floatArrayOf(cornerR * 1.6f, cornerR * 1.6f, 0f, 0f, 0f, 0f, cornerR * 1.6f, cornerR * 1.6f),
                Path.Direction.CW
            )
        }
        val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bookL, 0f, coverL, 0f,
                intArrayOf(darkenColor(slateBase, 0.45f), lightenColor(slateBase, 0.22f), slateBase, darkenColor(slateBase, 0.35f)),
                floatArrayOf(0f, 0.30f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(spinePath, spinePaint)

        // 3. Mặt bìa trước có 5 lớp vòm phù điêu cắt giấy 3D chồng chiều sâu + vầng trăng vàng
        val frontRect = RectF(coverL, bookT, coverR, coverB)
        val frontPath = Path().apply {
            addRoundRect(
                frontRect,
                floatArrayOf(0f, 0f, cornerR, cornerR, cornerR, cornerR, 0f, 0f),
                Path.Direction.CW
            )
        }
        canvas.save()
        canvas.clipPath(frontPath)

        val frontCenterX = (coverL + coverR) * 0.5f
        val frontW = coverR - coverL
        val frontH = coverB - bookT

        // Nền sâu nhất trong hốc phù điêu (bầu trời hoàng hôn ánh kim)
        val deepSky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverL, bookT, coverR, coverB,
                intArrayOf(darkenColor(slateBase, 0.45f), slateBase, blendColors(slateBase, accent, 0.38f)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(frontRect, deepSky)

        // Vầng mặt trời / ánh trăng vàng rực tỏa sáng giữa lòng vòm phù điêu 3D
        val sunY = bookT + frontH * 0.30f
        val sunR = frontW * 0.145f
        val sunGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                frontCenterX, sunY - sunR * 2.2f, frontCenterX, sunY + sunR * 2.2f,
                intArrayOf(withAlpha(warmGold, 110), withAlpha(warmGold, 30), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(frontCenterX, sunY, sunR * 2.1f, sunGlow)
        val sunOrb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                frontCenterX - sunR, sunY - sunR, frontCenterX + sunR, sunY + sunR,
                lightenColor(warmGold, 0.45f), accent, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(frontCenterX, sunY, sunR, sunOrb)

        // 5 lớp vòm phù điêu cắt giấy 3D lồng nhau (mỗi lớp có bóng đổ sâu & viền ánh kim nổi khối)
        val reliefLayers = listOf(
            Triple(0.38f, 0.50f, blendColors(slateBase, accent, 0.26f)),
            Triple(0.47f, 0.42f, blendColors(slateBase, accent, 0.16f)),
            Triple(0.56f, 0.34f, slateBase),
            Triple(0.66f, 0.25f, darkenColor(slateBase, 0.22f)),
            Triple(0.76f, 0.16f, darkenColor(slateBase, 0.42f))
        )
        reliefLayers.forEachIndexed { idx, (startYFrac, archLiftFrac, layerColor) ->
            val baseY = bookT + frontH * startYFrac
            val archPeakY = baseY - frontH * (archLiftFrac * 0.19f)
            val reliefPath = Path().apply {
                moveTo(coverL - w * 0.02f, coverB + h * 0.02f)
                lineTo(coverL - w * 0.02f, baseY)
                quadTo(frontCenterX, archPeakY, coverR + w * 0.02f, baseY)
                lineTo(coverR + w * 0.02f, coverB + h * 0.02f)
                close()
            }
            // Bóng đổ 3D phía trên mỗi tầng phù điêu
            canvas.save()
            canvas.translate(0f, -h * 0.008f)
            val layerShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(82 + idx * 10, 0, 0, 0)
            }
            canvas.drawPath(reliefPath, layerShadow)
            canvas.restore()

            val layerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, archPeakY, 0f, coverB,
                    lightenColor(layerColor, 0.08f),
                    darkenColor(layerColor, 0.18f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(reliefPath, layerFill)

            // Đường viền ánh kim siêu mảnh dọc mép trên vòm cắt giấy
            val edgeRim = Path().apply {
                moveTo(coverL, baseY)
                quadTo(frontCenterX, archPeakY, coverR, baseY)
            }
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = withAlpha(warmGold, (175 - idx * 18).coerceAtLeast(85))
                strokeWidth = (w * 0.0036f).coerceAtLeast(1.3f)
            }
            canvas.drawPath(edgeRim, rimPaint)
        }

        // Rãnh gấp gáy sách & ánh sáng chéo trên bề mặt bìa cứng
        val hinge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverL, 0f, coverL + w * 0.032f, 0f,
                intArrayOf(Color.argb(150, 0, 0, 0), Color.argb(54, 255, 255, 255), Color.argb(85, 0, 0, 0), Color.TRANSPARENT),
                floatArrayOf(0f, 0.35f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(coverL, bookT, coverL + w * 0.032f, coverB, hinge)

        // Khung chữ biên tập tinh tế trên các lớp phù điêu 3D
        val innerFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(warmGold, 155)
            strokeWidth = (w * 0.0038f).coerceAtLeast(1.3f)
        }
        canvas.drawRect(
            coverL + w * 0.044f,
            bookT + h * 0.032f,
            coverR - w * 0.036f,
            coverB - h * 0.032f,
            innerFrame
        )

        if (genre.isNotEmpty()) {
            drawCenteredText(
                canvas = canvas,
                text = genre.uppercase(),
                centerX = frontCenterX,
                topY = bookT + frontH * 0.070f,
                maxWidth = (frontW * 0.78f).toInt(),
                textSizePx = w * 0.030f,
                color = lightenColor(warmGold, 0.30f),
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                maxLines = 1,
                letterSpacing = 0.14f
            )
        }

        drawCenteredText(
            canvas = canvas,
            text = title,
            centerX = frontCenterX,
            topY = bookT + frontH * 0.565f,
            maxWidth = (frontW * 0.80f).toInt(),
            textSizePx = adaptiveTitleSize(title, frontW.toInt(), baseRatio = 0.105f, minRatio = 0.058f),
            color = Color.WHITE,
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD),
            maxLines = 3,
            lineSpacingMult = 1.12f,
            shadowColor = Color.argb(195, 0, 0, 0)
        )

        drawDiamondOrnament(canvas, frontCenterX, bookT + frontH * 0.815f, frontW * 0.22f, warmGold)

        drawCenteredText(
            canvas = canvas,
            text = author,
            centerX = frontCenterX,
            topY = bookT + frontH * 0.852f,
            maxWidth = (frontW * 0.78f).toInt(),
            textSizePx = w * 0.042f,
            color = lightenColor(warmGold, 0.32f),
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC),
            maxLines = 1
        )
        canvas.restore()

        val outerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(95, 255, 255, 255)
            strokeWidth = (w * 0.003f).coerceAtLeast(1.1f)
        }
        canvas.drawPath(frontPath, outerEdge)
    }

    // -------------------------------------------------------------------------
    // Color & Typography Helpers
    // -------------------------------------------------------------------------

    private fun darkenColor(color: Int, factor: Float): Int {
        val f = (1f - factor).coerceIn(0f, 1f)
        val r = (Color.red(color) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * f).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val f = factor.coerceIn(0f, 1f)
        val r = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val r = (Color.red(c1) * inv + Color.red(c2) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * t).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun isLightColor(color: Int): Boolean {
        val lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
        return lum > 0.64
    }

    private fun adaptiveTitleSize(
        title: String,
        refWidth: Int,
        baseRatio: Float,
        minRatio: Float
    ): Float {
        val len = title.length
        val factor = when {
            len <= 14 -> 1.0f
            len <= 28 -> 0.86f
            len <= 44 -> 0.74f
            len <= 64 -> 0.65f
            else -> 0.58f
        }
        return (refWidth * baseRatio * factor).coerceAtLeast(refWidth * minRatio)
    }

    private fun drawCenteredText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        topY: Float,
        maxWidth: Int,
        textSizePx: Float,
        color: Int,
        typeface: Typeface,
        maxLines: Int,
        lineSpacingMult: Float = 1.1f,
        letterSpacing: Float = 0f,
        shadowColor: Int = Color.TRANSPARENT
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSizePx
            this.typeface = typeface
            if (letterSpacing != 0f) {
                this.letterSpacing = letterSpacing
            }
            if (shadowColor != Color.TRANSPARENT) {
                setShadowLayer(textSizePx * 0.14f, 0f, textSizePx * 0.05f, shadowColor)
            }
        }
        val safeWidth = maxWidth.coerceAtLeast(40)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, lineSpacingMult)
            .setIncludePad(false)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setMaxLines(maxLines)
            .build()

        canvas.save()
        canvas.translate(centerX - safeWidth / 2f, topY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawLeftAlignedText(
        canvas: Canvas,
        text: String,
        leftX: Float,
        topY: Float,
        maxWidth: Int,
        textSizePx: Float,
        color: Int,
        typeface: Typeface,
        maxLines: Int,
        lineSpacingMult: Float = 1.1f,
        letterSpacing: Float = 0f,
        shadowColor: Int = Color.TRANSPARENT
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSizePx
            this.typeface = typeface
            if (letterSpacing != 0f) {
                this.letterSpacing = letterSpacing
            }
            if (shadowColor != Color.TRANSPARENT) {
                setShadowLayer(textSizePx * 0.14f, 0f, textSizePx * 0.05f, shadowColor)
            }
        }
        val safeWidth = maxWidth.coerceAtLeast(40)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, lineSpacingMult)
            .setIncludePad(false)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setMaxLines(maxLines)
            .build()

        canvas.save()
        canvas.translate(leftX, topY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawDiamondOrnament(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        halfSpan: Float,
        color: Int
    ) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = (halfSpan * 0.04f).coerceAtLeast(1.4f)
            alpha = 200
        }
        val diamondR = (halfSpan * 0.11f).coerceAtLeast(4f)
        canvas.drawLine(centerX - halfSpan, centerY, centerX - diamondR * 1.8f, centerY, linePaint)
        canvas.drawLine(centerX + diamondR * 1.8f, centerY, centerX + halfSpan, centerY, linePaint)

        val diamondPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val path = Path().apply {
            moveTo(centerX, centerY - diamondR)
            lineTo(centerX + diamondR, centerY)
            lineTo(centerX, centerY + diamondR)
            lineTo(centerX - diamondR, centerY)
            close()
        }
        canvas.drawPath(path, diamondPaint)
    }

    private fun drawFourPointStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        paint: Paint
    ) {
        val inner = radius * 0.28f
        val path = Path().apply {
            moveTo(cx, cy - radius)
            lineTo(cx + inner, cy - inner)
            lineTo(cx + radius, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, cy + radius)
            lineTo(cx - inner, cy + inner)
            lineTo(cx - radius, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        canvas.drawPath(path, paint)
    }
}
