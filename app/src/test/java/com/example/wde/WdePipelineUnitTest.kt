package com.example.wde

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class WdePipelineUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun contentCleaner_removesAdsUrlsDomainsStatsAndDuplicateHeadings() {
        val rawHtml = """
            <div id="chapter-c">
              <div class="ads">Bỏ qua quảng cáo</div>
              <p>Chương 1: Đêm Trăng Trên Đồi</p>
              <p>Lượt xem: 15,230 • 2025-11-01 12:30</p>
              <p>Gió thu thổi nhẹ qua hàng thông rì rào [Nguồn: truyenfull.vn] trên sườn núi.</p>
              <p>Đọc truyện nhanh nhất tại https://example-novel.vn/chuong-1 để ủng hộ nhóm dịch!</p>
              <p>***** ===== ~~~~~</p>
              <p>Ánh trăng bàng bạc rọi xuống con đường mòn dẫn về ngôi nhà gỗ cũ kỹ. t r u y e n f u l l . v n</p>
              <div class="comments"><p>Hay quá ad ơi ra chương mới đi</p></div>
              <p>Chương tiếp</p>
              <p>12345 | 678 | 90</p>
            </div>
        """.trimIndent()

        val cleaned = WdeContentCleaner.cleanExtractedChapter(
            rawChapterTitle = "Chương 1: Đêm Trăng Trên Đồi - Truyện Full",
            rawContentHtml = rawHtml,
            rawFallbackParagraphs = emptyList(),
            chapterIndex = 1
        )

        assertEquals("Chương 1: Đêm Trăng Trên Đồi", cleaned.title)
        assertEquals(2, cleaned.paragraphs.size)
        assertTrue(cleaned.paragraphs[0].contains("Gió thu thổi nhẹ qua hàng thông rì rào"))
        assertFalse(cleaned.paragraphs[0].contains("truyenfull"))
        assertTrue(cleaned.paragraphs[1].contains("Ánh trăng bàng bạc rọi xuống con đường mòn"))
        assertFalse(cleaned.paragraphs[1].contains("t r u y e n"))
    }

    @Test
    fun epubBuilder_createsValidOrderedEpubWithStoredMimetypeAndToc() {
        val outFile = File(tempFolder.root, "sample_wde.epub")
        val chapters = listOf(
            WdeScrapedChapter(
                index = 0,
                sourceUrl = "https://novel.example/c1",
                title = "Chương 1: Khởi đầu",
                paragraphs = listOf("Đoạn một của chương đầu tiên.", "Đoạn hai đầy cảm xúc.")
            ),
            WdeScrapedChapter(
                index = 1,
                sourceUrl = "https://novel.example/c2",
                title = "Chương 2: Lên đường",
                paragraphs = listOf("Sáng hôm sau trời trong xanh & mát mẻ.")
            )
        )

        WdeEpubBuilder.buildEpub(
            outputFile = outFile,
            bookTitle = "Hành Trình Gió Bụi",
            author = "Web • novel.example",
            chapters = chapters
        )

        assertTrue(outFile.exists() && outFile.length() > 200L)
        ZipFile(outFile).use { zip ->
            val entries = zip.entries().toList()
            assertEquals("mimetype", entries.first().name)
            assertEquals(java.util.zip.ZipEntry.STORED, entries.first().method)
            assertTrue(zip.getEntry("META-INF/container.xml") != null)
            assertTrue(zip.getEntry("OEBPS/content.opf") != null)
            assertTrue(zip.getEntry("OEBPS/toc.ncx") != null)
            assertTrue(zip.getEntry("OEBPS/nav.xhtml") != null)
            val chap2 = zip.getInputStream(zip.getEntry("OEBPS/chap_0002.xhtml")).bufferedReader().readText()
            assertTrue(chap2.contains("Chương 2: Lên đường"))
            assertTrue(chap2.contains("mát mẻ"))
            assertTrue(chap2.contains("&amp;"))
        }
    }

    @Test
    fun extractRawChapterFast_preservesRawTextAndStripsScriptsStylesAdsOnly() {
        val pageHtml = """
            <html>
              <head>
                <title>Chương 12: Trận Chiến Cuối</title>
                <style>.chapter-c { font-size: 18px; }</style>
                <script>console.log('tracking');</script>
              </head>
              <body>
                <h1 class="chapter-title">Chương 12: Trận Chiến Cuối</h1>
                <div id="chapter-c">
                  <div class="ads">Quảng cáo pop-up</div>
                  <p>Hắn khẽ cười: "Ngươi tưởng thật sao?" — nguyên văn giữ nguyên từng chữ.</p>
                  <script>alert('ad');</script>
                  <p>Thanh kiếm ánh lên tia sáng lạnh lẽo giữa màn đêm tĩnh lặng.</p>
                </div>
                <a id="next_chap" href="/truyen/kiem-dao/chuong-13.html">Chương sau »</a>
              </body>
            </html>
        """.trimIndent()

        val extracted = WdeContentCleaner.extractRawChapterFast(
            fullPageHtml = pageHtml,
            baseUrl = "https://novel.example/truyen/kiem-dao/chuong-12.html",
            fallbackTitle = "Chương 12",
            chapterIndex = 12
        )

        assertEquals("Chương 12: Trận Chiến Cuối", extracted.title)
        assertEquals(2, extracted.paragraphs.size)
        assertTrue(extracted.paragraphs[0].contains("nguyên văn giữ nguyên từng chữ"))
        assertTrue(extracted.paragraphs[1].contains("Thanh kiếm ánh lên"))
        assertFalse(extracted.paragraphs.any { it.contains("Quảng cáo") || it.contains("alert") })
        assertEquals("https://novel.example/truyen/kiem-dao/chuong-13.html", extracted.nextChapterUrl)
    }

    @Test
    fun extractStoryAndTocFromHtml_extractsTitleAuthorGenreCoverAndChapters() {
        val tocHtml = """
            <html>
              <head>
                <meta property="og:title" content="Phàm Nhân Tu Tiên - Truyện Full" />
                <meta property="og:image" content="https://cdn.novel.example/covers/pntt.jpg" />
              </head>
              <body>
                <h1>Phàm Nhân Tu Tiên</h1>
                <div class="info">
                  <div>Tác giả: <a itemprop="author" href="/tac-gia/vong-ngu">Vong Ngữ</a></div>
                  <div>Thể loại: <a itemprop="genre" href="/the-loai/tien-hiep">Tiên Hiệp</a></div>
                </div>
                <ul class="list-chapter">
                  <li><a href="/pham-nhan/chuong-1/">Chương 1: Thôn Sơn Biên</a></li>
                  <li><a href="/pham-nhan/chuong-2/">Chương 2: Thất Huyền Môn</a></li>
                  <li><a href="/pham-nhan/chuong-3/">Chương 3: Khảo Nghiệm</a></li>
                </ul>
              </body>
            </html>
        """.trimIndent()

        val detected = WdeContentCleaner.extractStoryAndTocFromHtml(
            fullPageHtml = tocHtml,
            baseUrl = "https://novel.example/pham-nhan/"
        )

        assertEquals(WdeDetectedPageType.TOC, detected.pageType)
        assertEquals("Phàm Nhân Tu Tiên", detected.bookTitle)
        assertEquals("Vong Ngữ", detected.author)
        assertEquals("Tiên Hiệp", detected.genre)
        assertEquals("https://cdn.novel.example/covers/pntt.jpg", detected.coverUrl)
        assertEquals(3, detected.chapters.size)
        assertEquals("https://novel.example/pham-nhan/chuong-1/", detected.chapters[0].url)
    }

    @Test
    fun collectRangeConfig_slicesChaptersAccuratelyForAllModes() {
        val links = (1..150).map { i ->
            WdeChapterLink(index = i, title = "Chương $i", url = "https://novel.example/c/$i")
        }

        val all = WdeCollectRangeConfig.sliceChapterLinks(links, WdeCollectRangeConfig(WdeCollectRangeMode.ALL))
        assertEquals(150, all.size)

        val custom = WdeCollectRangeConfig.sliceChapterLinks(
            links,
            WdeCollectRangeConfig(WdeCollectRangeMode.CUSTOM_RANGE, fromChapter = 10, toChapter = 25)
        )
        assertEquals(16, custom.size)
        assertEquals(10, custom.first().index)
        assertEquals(25, custom.last().index)

        val next50 = WdeCollectRangeConfig.sliceChapterLinks(
            links,
            WdeCollectRangeConfig(WdeCollectRangeMode.NEXT_50),
            startOffsetIndex = 5
        )
        assertEquals(50, next50.size)
        assertEquals(6, next50.first().index)
        assertEquals(55, next50.last().index)

        val next100 = WdeCollectRangeConfig.sliceChapterLinks(
            links,
            WdeCollectRangeConfig(WdeCollectRangeMode.NEXT_100),
            startOffsetIndex = 0
        )
        assertEquals(100, next100.size)
        assertEquals(1, next100.first().index)
        assertEquals(100, next100.last().index)
    }

    @Test
    fun epubBuilder_embedsGenreAndCoverImageWhenProvided() {
        val outFile = File(tempFolder.root, "sample_with_cover.epub")
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val chapters = listOf(
            WdeScrapedChapter(
                index = 0,
                sourceUrl = "https://novel.example/c1",
                title = "Chương 1: Mở màn",
                paragraphs = listOf("Nội dung gốc của chương 1.")
            )
        )

        WdeEpubBuilder.buildEpub(
            outputFile = outFile,
            bookTitle = "Tiên Nghịch",
            author = "Nhĩ Căn",
            genre = "Tiên Hiệp",
            coverImageBytes = fakeJpeg,
            chapters = chapters
        )

        ZipFile(outFile).use { zip ->
            val coverEntry = zip.getEntry("OEBPS/Images/cover.jpg")
            assertTrue(coverEntry != null)
            val opf = zip.getInputStream(zip.getEntry("OEBPS/content.opf")).bufferedReader().readText()
            assertTrue(opf.contains("<dc:subject>Tiên Hiệp</dc:subject>"))
            assertTrue(opf.contains("properties=\"cover-image\""))
            assertTrue(opf.contains("Images/cover.jpg"))
        }
    }
}
