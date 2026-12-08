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
