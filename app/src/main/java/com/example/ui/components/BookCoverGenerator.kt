package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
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
 * 5 mẫu bìa sách thủ công vẽ trực tiếp bằng Android Canvas & StaticLayout.
 * Cho phép hiển thị xem trước theo thời gian thực (tên sách + tên tác giả)
 * và xuất thành ảnh JPEG sắc nét để lưu vào thư viện.
 */
enum class BookCoverTemplate(
    val id: String,
    val label: String,
    val shortLabel: String,
    val swatchHex: Long,
    val accentHex: Long
) {
    CLASSIC_PAPER(
        id = "classic_paper",
        label = "Giấy cổ điển",
        shortLabel = "Cổ điển",
        swatchHex = 0xFFF3E6CE,
        accentHex = 0xFF7A3E24
    ),
    MODERN_MINIMAL(
        id = "modern_minimal",
        label = "Tối giản hiện đại",
        shortLabel = "Tối giản",
        swatchHex = 0xFF1F2733,
        accentHex = 0xFFE86A33
    ),
    MYSTIC_WARM(
        id = "mystic_warm",
        label = "Huyền huyễn trầm ấm",
        shortLabel = "Huyền huyễn",
        swatchHex = 0xFF2B1C24,
        accentHex = 0xFFD9A648
    ),
    ELEGANT_LITERARY(
        id = "elegant_literary",
        label = "Văn học thanh lịch",
        shortLabel = "Văn học",
        swatchHex = 0xFFEAF0EA,
        accentHex = 0xFF2E5A4C
    ),
    HANDCRAFTED_LEATHER(
        id = "handcrafted_leather",
        label = "Bìa da thủ công",
        shortLabel = "Bìa da",
        swatchHex = 0xFF5A2B1D,
        accentHex = 0xFFE3C07B
    )
}

object BookCoverGenerator {

    /**
     * Vẽ bìa sách hoàn chỉnh với Tên sách và Tên tác giả cập nhật theo thời gian thực.
     */
    fun renderCoverBitmap(
        template: BookCoverTemplate,
        title: String,
        author: String,
        genre: String = "",
        widthPx: Int = 480,
        heightPx: Int = 700
    ): Bitmap {
        val safeW = widthPx.coerceAtLeast(120)
        val safeH = heightPx.coerceAtLeast(170)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cleanTitle = title.trim().ifBlank { "Tựa sách chưa đặt tên" }
        val cleanAuthor = author.trim().ifBlank { "Khuyết danh" }
        val cleanGenre = genre.trim()

        when (template) {
            BookCoverTemplate.CLASSIC_PAPER -> drawClassicPaper(canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre)
            BookCoverTemplate.MODERN_MINIMAL -> drawModernMinimal(canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre)
            BookCoverTemplate.MYSTIC_WARM -> drawMysticWarm(canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre)
            BookCoverTemplate.ELEGANT_LITERARY -> drawElegantLiterary(canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre)
            BookCoverTemplate.HANDCRAFTED_LEATHER -> drawHandcraftedLeather(canvas, safeW, safeH, cleanTitle, cleanAuthor, cleanGenre)
        }
        return bitmap
    }

    fun saveBitmapAsJpeg(bitmap: Bitmap, outputFile: File, quality: Int = 92): Boolean {
        return runCatching {
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 100), fos)
            }
            true
        }.getOrDefault(false)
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
        genre: String
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#F7EEDB"), Color.parseColor("#EAD7B7"), Color.parseColor("#DFC59C")),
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

        val borderColor = Color.parseColor("#7A3E24")
        val inkColor = Color.parseColor("#2B1A12")
        val mutedColor = Color.parseColor("#6D4A35")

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

        // Hoa văn hình thoi trang trí trên & dưới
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

        // Khung tựa đề trung tâm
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
    // Template 2: Tối giản hiện đại (Deep slate + crisp coral geometric block)
    // -------------------------------------------------------------------------
    private fun drawModernMinimal(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                Color.parseColor("#1D2530"),
                Color.parseColor("#131922"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Dải nhấn hình học cam-san hô hiện đại
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E86A33")
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.042f, accentPaint)

        // Đường dọc mảnh căn lề trái
        val padLeft = w * 0.11f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E86A33")
        }
        canvas.drawRoundRect(
            RectF(padLeft, h * 0.14f, padLeft + w * 0.16f, h * 0.155f),
            w * 0.01f, w * 0.01f,
            barPaint
        )

        // Khối hình tròn bán trong suốt tối giản ở góc phải dưới
        val geoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A3545")
        }
        canvas.drawCircle(w * 0.86f, h * 0.82f, w * 0.28f, geoPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#E86A33")
            alpha = 190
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
                color = Color.parseColor("#F5A27B"),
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

        // Đường kẻ phân tách tác giả
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4A596E")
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
    // Template 3: Huyền huyễn trầm ấm (Deep burgundy-plum + warm antique gold)
    // -------------------------------------------------------------------------
    private fun drawMysticWarm(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#351D26"), Color.parseColor("#21121B"), Color.parseColor("#140B12")),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val gold = Color.parseColor("#DFB256")
        val softGold = Color.parseColor("#B5893D")

        // Hào quang vầng trăng khuyết tối giản phía trên
        val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = gold
            alpha = 180
            strokeWidth = (w * 0.007f).coerceAtLeast(2f)
        }
        canvas.drawCircle(w / 2f, h * 0.165f, w * 0.075f, moonPaint)
        val innerStarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gold
        }
        drawFourPointStar(canvas, w / 2f, h * 0.165f, w * 0.042f, innerStarPaint)

        // Khung vòm huyền bí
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

        // Góc nhọn trang trí 4 góc
        val cornerLen = w * 0.05f
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = gold
            strokeWidth = (w * 0.009f).coerceAtLeast(2.2f)
        }
        val m = frameMargin + w * 0.028f
        // Top-left
        canvas.drawLine(m, m, m + cornerLen, m, cornerPaint)
        canvas.drawLine(m, m, m, m + cornerLen, cornerPaint)
        // Top-right
        canvas.drawLine(w - m, m, w - m - cornerLen, m, cornerPaint)
        canvas.drawLine(w - m, m, w - m, m + cornerLen, cornerPaint)
        // Bottom-left
        canvas.drawLine(m, h - m, m + cornerLen, h - m, cornerPaint)
        canvas.drawLine(m, h - m, m, h - m - cornerLen, cornerPaint)
        // Bottom-right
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
    // Template 4: Văn học thanh lịch (Soft sage & ivory split band, refined serif)
    // -------------------------------------------------------------------------
    private fun drawElegantLiterary(
        canvas: Canvas,
        w: Int,
        h: Int,
        title: String,
        author: String,
        genre: String
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F6F1")
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Dải màu xanh lục bảo trầm ở 1/3 dưới tạo bố cục xuất bản văn học tinh tế
        val lowerBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.64f, w.toFloat(), h.toFloat(),
                Color.parseColor("#2E5A4C"),
                Color.parseColor("#204137"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, h * 0.66f, w.toFloat(), h.toFloat(), lowerBandPaint)

        // Đường kẻ vàng đồng tinh tế ngăn đôi 2 mảng màu
        val goldLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7A56B")
            strokeWidth = (w * 0.008f).coerceAtLeast(2f)
        }
        canvas.drawLine(0f, h * 0.66f, w.toFloat(), h * 0.66f, goldLinePaint)

        // Khung mảnh phía trên
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#C3CFC6")
            strokeWidth = (w * 0.004f).coerceAtLeast(1.2f)
        }
        val m = w * 0.07f
        canvas.drawRect(m, m, w - m, h - m, framePaint)

        // Nhãn nhỏ ở đỉnh
        val topLabel = genre.ifBlank { "TÁC PHẨM CHỌN LỌC" }.uppercase()
        drawCenteredText(
            canvas = canvas,
            text = topLabel,
            centerX = w / 2f,
            topY = h * 0.135f,
            maxWidth = (w * 0.72f).toInt(),
            textSizePx = w * 0.036f,
            color = Color.parseColor("#2E5A4C"),
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            maxLines = 1,
            letterSpacing = 0.16f
        )

        val shortRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2E5A4C")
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
        genre: String
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#6D3523"), Color.parseColor("#522518"), Color.parseColor("#3B180F")),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Gáy da nổi và các gân dập ngang bên trái
        val spineW = w * 0.115f
        val spineDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#35140C")
        }
        canvas.drawRect(0f, 0f, spineW, h.toFloat(), spineDark)

        val spineSeam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8D5037")
            strokeWidth = (w * 0.006f).coerceAtLeast(1.8f)
        }
        canvas.drawLine(spineW, 0f, spineW, h.toFloat(), spineSeam)

        val ribPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A402B")
        }
        for (ratio in floatArrayOf(0.18f, 0.38f, 0.62f, 0.82f)) {
            canvas.drawRect(0f, h * ratio, spineW, h * ratio + h * 0.015f, ribPaint)
        }

        // Đường chỉ khâu thủ công chạy viền
        val stitchMargin = w * 0.065f
        val stitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#D4AE6E")
            alpha = 175
            strokeWidth = (w * 0.005f).coerceAtLeast(1.5f)
            pathEffect = DashPathEffect(floatArrayOf(w * 0.024f, w * 0.016f), 0f)
        }
        canvas.drawRoundRect(
            RectF(spineW + stitchMargin * 0.6f, stitchMargin, w - stitchMargin, h - stitchMargin),
            w * 0.025f, w * 0.025f,
            stitchPaint
        )

        // Khung dập chữ nhũ vàng cho tựa đề
        val contentCenterX = spineW + (w - spineW) / 2f
        val plaqueLeft = spineW + (w - spineW) * 0.11f
        val plaqueRight = w - (w - spineW) * 0.11f
        val plaqueTop = h * 0.21f
        val plaqueBottom = h * 0.63f

        val plaqueBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3E1A11")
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
    // Shared Typography & Ornament Helpers
    // -------------------------------------------------------------------------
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
        letterSpacing: Float = 0f
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSizePx
            this.typeface = typeface
            if (letterSpacing != 0f) {
                this.letterSpacing = letterSpacing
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
        letterSpacing: Float = 0f
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSizePx
            this.typeface = typeface
            if (letterSpacing != 0f) {
                this.letterSpacing = letterSpacing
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
