package com.example

import com.example.data.HorizontalPageEffect
import com.example.data.LibraryManager
import com.example.data.ReaderMediaToken
import com.example.data.ReaderPaperTheme
import com.example.pipeline.EpubXhtmlTextExtractor
import com.example.pipeline.TextCleaningEngine
import com.example.ui.theme.ReaderBrownInk
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamInk
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderFontRegistry
import com.example.ui.theme.ReaderWhiteInk
import com.example.ui.theme.ReaderWhitePaper
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class ReaderUpgradeUnitTest {

    @Test
    fun `vietnamese core fonts and epub css override work cleanly`() {
        val ids = ReaderFontRegistry.builtInFonts.map { it.id }
        assertTrue(ids.containsAll(listOf("literata", "merriweather", "lora", "noto_serif", "roboto", "be_vietnam_pro")))

        val serifCss = ReaderFontRegistry.buildEpubFontOverrideCss("literata")
        assertTrue(serifCss.contains("""font-family: "Literata", serif !important;"""))
        assertTrue(serifCss.contains("max-width: 100% !important;"))

        val sansCss = ReaderFontRegistry.buildEpubFontOverrideCss("be_vietnam_pro")
        assertTrue(sansCss.contains("""font-family: "Be Vietnam Pro", sans-serif !important;"""))

        val nfd = Normalizer.normalize("Tiếng Việt chuẩn nét đồng đều", Normalizer.Form.NFD)
        val nfc = ReaderMediaToken.normalizeUnicodeNfc(nfd)
        assertTrue(Normalizer.isNormalized(nfc, Normalizer.Form.NFC))
        assertEquals("Tiếng Việt chuẩn nét đồng đều", nfc)
    }

    @Test
    fun `epub xhtml extractor preserves images and captions in exact reading order`() {
        val html = """
            <html><body>
              <h1>Chương 1: Sơ đồ mạch</h1>
              <p>Đoạn mở đầu trước hình.</p>
              <figure>
                <img src="../Images/diagram_01.png" alt="Biểu đồ cũ" />
                <figcaption>Hình 1.1: Sơ đồ khoa học</figcaption>
              </figure>
              <p>Đoạn tiếp theo sau hình.</p>
              <svg><image xlink:href="../Images/chart_02.jpg" /></svg>
            </body></html>
        """.trimIndent()

        val doc = Jsoup.parse(html)
        val extracted = EpubXhtmlTextExtractor.extractParagraphsWithImages(doc) { rawSrc ->
            when {
                rawSrc.endsWith("diagram_01.png") -> "/books/1/images/diagram_01.png"
                rawSrc.endsWith("chart_02.jpg") -> "/books/1/images/chart_02.jpg"
                else -> null
            }
        }

        assertEquals(5, extracted.size)
        assertEquals("Chương 1: Sơ đồ mạch", extracted[0])
        assertEquals("Đoạn mở đầu trước hình.", extracted[1])

        assertTrue(ReaderMediaToken.isImageParagraph(extracted[2]))
        val img1 = ReaderMediaToken.parseImageParagraph(extracted[2])
        assertNotNull(img1)
        assertEquals("/books/1/images/diagram_01.png", img1!!.absolutePath)
        assertEquals("Hình 1.1: Sơ đồ khoa học", img1.caption)

        assertEquals("Đoạn tiếp theo sau hình.", extracted[3])

        assertTrue(ReaderMediaToken.isImageParagraph(extracted[4]))
        val img2 = ReaderMediaToken.parseImageParagraph(extracted[4])
        assertNotNull(img2)
        assertEquals("/books/1/images/chart_02.jpg", img2!!.absolutePath)

        assertFalse(ReaderMediaToken.isImageParagraph(extracted[0]))
    }

    @Test
    fun `textured paper palettes match requested hex values`() {
        assertEquals(0xFFD8C8A8.toInt(), ReaderBrownPaper.value.toInt().let { (ReaderBrownPaper.alpha * 255).toInt() shl 24 or ((ReaderBrownPaper.red * 255).toInt() shl 16) or ((ReaderBrownPaper.green * 255).toInt() shl 8) or (ReaderBrownPaper.blue * 255).toInt() })
        assertEquals(0xFF3B3228.toInt(), ((ReaderBrownInk.alpha * 255).toInt() shl 24) or ((ReaderBrownInk.red * 255).toInt() shl 16) or ((ReaderBrownInk.green * 255).toInt() shl 8) or (ReaderBrownInk.blue * 255).toInt())
        assertEquals(0xFFE5D5B5.toInt(), ((ReaderCreamPaper.alpha * 255).toInt() shl 24) or ((ReaderCreamPaper.red * 255).toInt() shl 16) or ((ReaderCreamPaper.green * 255).toInt() shl 8) or (ReaderCreamPaper.blue * 255).toInt())
        assertEquals(0xFF3E362E.toInt(), ((ReaderCreamInk.alpha * 255).toInt() shl 24) or ((ReaderCreamInk.red * 255).toInt() shl 16) or ((ReaderCreamInk.green * 255).toInt() shl 8) or (ReaderCreamInk.blue * 255).toInt())
        assertEquals(0xFFE8E2D2.toInt(), ((ReaderWhitePaper.alpha * 255).toInt() shl 24) or ((ReaderWhitePaper.red * 255).toInt() shl 16) or ((ReaderWhitePaper.green * 255).toInt() shl 8) or (ReaderWhitePaper.blue * 255).toInt())
        assertEquals(0xFF333333.toInt(), ((ReaderWhiteInk.alpha * 255).toInt() shl 24) or ((ReaderWhiteInk.red * 255).toInt() shl 16) or ((ReaderWhiteInk.green * 255).toInt() shl 8) or (ReaderWhiteInk.blue * 255).toInt())

        assertEquals("Giấy cổ điển", ReaderPaperTheme.BOOK_BROWN.label)
        assertEquals("Giấy vàng ấm", ReaderPaperTheme.WARM_CREAM.label)
        assertEquals("Giấy ngà sáng", ReaderPaperTheme.PURE_WHITE.label)
    }

    @Test
    fun `all six page turn effects and legacy keys resolve properly`() {
        assertEquals(6, HorizontalPageEffect.entries.size)
        assertEquals(HorizontalPageEffect.PAGE_CURL, HorizontalPageEffect.fromKey("page_curl"))
        assertEquals(HorizontalPageEffect.SLIDE, HorizontalPageEffect.fromKey("slide"))
        assertEquals(HorizontalPageEffect.COVER, HorizontalPageEffect.fromKey("cover"))
        assertEquals(HorizontalPageEffect.FLIP_3D, HorizontalPageEffect.fromKey("flip_3d"))
        assertEquals(HorizontalPageEffect.FADE, HorizontalPageEffect.fromKey("fade"))
        assertEquals(HorizontalPageEffect.NONE, HorizontalPageEffect.fromKey("none"))

        // Backwards compatibility with previously saved preference keys
        assertEquals(HorizontalPageEffect.PAGE_CURL, HorizontalPageEffect.fromKey("book_flip"))
        assertEquals(HorizontalPageEffect.FADE, HorizontalPageEffect.fromKey("tap_fade"))

        // Default speed bounds
        assertEquals(1.0f, LibraryManager.DEFAULT_PAGE_TURN_SPEED, 0.001f)
        assertTrue(LibraryManager.MIN_PAGE_TURN_SPEED < LibraryManager.DEFAULT_PAGE_TURN_SPEED)
        assertTrue(LibraryManager.MAX_PAGE_TURN_SPEED > LibraryManager.DEFAULT_PAGE_TURN_SPEED)
    }

    @Test
    fun `unified css keeps responsive centered image rules`() {
        assertTrue(TextCleaningEngine.UNIFIED_STYLE_CSS.contains("max-width: 100%;"))
        assertTrue(TextCleaningEngine.UNIFIED_STYLE_CSS.contains("margin: 12px auto;"))
    }
}
