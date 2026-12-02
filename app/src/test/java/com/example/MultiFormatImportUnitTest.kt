package com.example

import com.example.data.LibraryBook
import com.example.data.LibraryManager
import com.example.pipeline.InputFileType
import com.example.pipeline.MobiAzw3Parser
import com.example.pipeline.MultiFormatBookConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MultiFormatImportUnitTest {

    @Test
    fun formatClassification_supportsAll8ExtensionsAndSeparatesComicsFromTextBooks() {
        val textCases = listOf(
            "truyen.epub" to InputFileType.EPUB,
            "tai_lieu.pdf" to InputFileType.PDF,
            "ghi_chu.txt" to InputFileType.TXT,
            "sach_kindle.mobi" to InputFileType.MOBI,
            "sach_kf8.azw3" to InputFileType.AZW3,
            "tieu_thuyet.fb2" to InputFileType.FB2,
            "tieu_thuyet.fb2.zip" to InputFileType.FB2
        )
        for ((name, expected) in textCases) {
            val detected = InputFileType.fromFileNameOrMime(name)
            assertEquals("Failed classifying $name", expected, detected)
            assertTrue("$name should be text book", detected!!.isTextBook)
            assertFalse("$name should not be comic", detected.isComic)
        }

        val comicCases = listOf(
            "conan_vol1.cbz" to InputFileType.CBZ,
            "doraemon_tap2.cbr" to InputFileType.CBR
        )
        for ((name, expected) in comicCases) {
            val detected = InputFileType.fromFileNameOrMime(name)
            assertEquals("Failed classifying $name", expected, detected)
            assertTrue("$name should be comic", detected!!.isComic)
            assertFalse("$name should not be text book", detected.isTextBook)
        }
    }

    @Test
    fun txtExtraction_splitsVietnameseChaptersWithoutRunningTextCleaning() {
        val workDir = Files.createTempDirectory("txt_test").toFile()
        try {
            val txtFile = File(workDir, "sample.txt")
            // Deliberately keep quirky spacing ("nà y") to verify NO cleaning runs in raw converter
            txtFile.writeText(
                """
                Chương 1: Khởi đầu
                Đoạn văn nà y giữ nguyên bản gốc.

                Chương 2: Tiếp nối
                Nội dung chương hai đầy đủ tiếng Việt.
                """.trimIndent(),
                Charsets.UTF_8
            )

            val outTextDir = File(workDir, "text")
            val result = MultiFormatBookConverter.extractTxtToXhtmlChapters(
                txtFile = txtFile,
                fallbackTitle = "Truyện TXT",
                outputTextDir = outTextDir
            )

            assertEquals(2, result.chapters.size)
            assertEquals("Chương 1: Khởi đầu", result.chapters[0].title)
            assertEquals("Chương 2: Tiếp nối", result.chapters[1].title)

            val chap1Html = File(result.chapters[0].filePath).readText(Charsets.UTF_8)
            assertTrue("Original spacing must stay untouched when not cleaning", chap1Html.contains("nà y"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun fb2Extraction_parsesMetadataSectionsAndEmbeddedBase64Image() {
        val workDir = Files.createTempDirectory("fb2_test").toFile()
        try {
            val fakePngBytes = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
            )
            val b64 = Base64.getEncoder().encodeToString(fakePngBytes)
            val fb2Xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <FictionBook xmlns:l="http://www.w3.org/1999/xlink">
                  <description>
                    <title-info>
                      <author><first-name>Nguyễn</first-name><last-name>Nhật Ánh</last-name></author>
                      <book-title>Mắt Biếc</book-title>
                      <coverpage><image l:href="#cover.png"/></coverpage>
                    </title-info>
                  </description>
                  <body>
                    <section>
                      <title><p>Chương Một</p></title>
                      <p>Đoạn mở đầu của câu chuyện.</p>
                      <image l:href="#cover.png"/>
                    </section>
                  </body>
                  <binary id="cover.png" content-type="image/png">$b64</binary>
                </FictionBook>
            """.trimIndent()

            val fb2File = File(workDir, "mat_biec.fb2").apply { writeText(fb2Xml, Charsets.UTF_8) }
            val result = MultiFormatBookConverter.extractFb2ToXhtmlChapters(
                fb2File = fb2File,
                fallbackTitle = "Fallback",
                outputTextDir = File(workDir, "text"),
                outputImagesDir = File(workDir, "images")
            )

            assertEquals("Mắt Biếc", result.title)
            assertEquals("Nguyễn Nhật Ánh", result.author)
            assertEquals(1, result.chapters.size)
            assertNotNull(result.coverBytes)
            assertEquals(1, result.imageRelativePaths.size)
            val xhtml = File(result.chapters[0].filePath).readText(Charsets.UTF_8)
            assertTrue(xhtml.contains("../Images/img_0001.png"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun mobiParser_extractsUncompressedPalmDocWithExthAndPageBreaks() {
        val workDir = Files.createTempDirectory("mobi_test").toFile()
        try {
            val htmlBody = "<html><body><h1>Chương 1</h1><p>Xin chào thế giới MOBI.</p>" +
                "<mbp:pagebreak/><h1>Chương 2</h1><p>Nội dung chương thứ hai.</p></body></html>"
            val mobiFile = File(workDir, "sample.mobi")
            mobiFile.writeBytes(
                buildMinimalMobiBytes(
                    title = "Sách MOBI Thử Nghiệm",
                    author = "Tác Giả Việt",
                    htmlBytes = htmlBody.toByteArray(StandardCharsets.UTF_8)
                )
            )

            val parsed = MobiAzw3Parser.extractToXhtmlChapters(
                inputFile = mobiFile,
                fallbackTitle = "Fallback",
                outputTextDir = File(workDir, "text"),
                outputImagesDir = File(workDir, "images")
            )

            assertEquals("Sách MOBI Thử Nghiệm", parsed.title)
            assertEquals("Tác Giả Việt", parsed.author)
            assertEquals(2, parsed.chapters.size)
            assertEquals("Chương 1", parsed.chapters[0].title)
            assertEquals("Chương 2", parsed.chapters[1].title)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun cbzComicImport_extractsNaturallySortedPagesAndSetsComicReadingMode() {
        val workDir = Files.createTempDirectory("cbz_test").toFile()
        try {
            val cbzFile = File(workDir, "manga_tap_1.cbz")
            val jpegStub = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
            ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
                // Intentionally unsorted + macOS junk files to verify filtering & natural sort
                for (name in listOf("page_10.jpg", "page_2.jpg", "page_1.jpg", "__MACOSX/._page_1.jpg", "notes.txt")) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(jpegStub + name.toByteArray())
                    zos.closeEntry()
                }
            }

            val pagesDir = File(workDir, "comic_pages")
            val extracted = MultiFormatBookConverter.extractComicPages(
                comicFile = cbzFile,
                fileType = InputFileType.CBZ,
                outputPagesDir = pagesDir,
                fallbackTitle = "Manga Tập 1"
            )

            assertEquals("Manga Tập 1", extracted.title)
            assertEquals(3, extracted.pagePaths.size)
            assertNotNull(extracted.coverSourcePath)
            // Verify natural order: page_1 -> page_2 -> page_10 (and __MACOSX + notes.txt filtered out)
            assertTrue(File(extracted.pagePaths[0]).readBytes().decodeToString().endsWith("page_1.jpg"))
            assertTrue(File(extracted.pagePaths[1]).readBytes().decodeToString().endsWith("page_2.jpg"))
            assertTrue(File(extracted.pagePaths[2]).readBytes().decodeToString().endsWith("page_10.jpg"))

            val comicBook = LibraryBook(
                id = "comic-1",
                title = extracted.title,
                author = "Truyện tranh CBZ",
                sourceType = "CBZ",
                coverPath = extracted.coverSourcePath,
                chapterCount = extracted.pagePaths.size,
                addedAtMillis = 1L,
                readingMode = LibraryManager.READING_MODE_COMIC_IMAGE
            )
            assertTrue(comicBook.isComic)
            assertFalse(comicBook.isNativePdf)

            val nativePdfBook = LibraryBook(
                id = "pdf-1",
                title = "Giáo trình gốc",
                author = "Tài liệu PDF gốc",
                sourceType = "PDF",
                coverPath = null,
                chapterCount = 12,
                addedAtMillis = 2L,
                readingMode = LibraryManager.READING_MODE_NATIVE_PDF
            )
            assertTrue(nativePdfBook.isNativePdf)
            assertFalse(nativePdfBook.isComic)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun rar5StoredCbrExtraction_extractsImageEntriesInNaturalOrder() {
        val workDir = Files.createTempDirectory("cbr_rar5_test").toFile()
        try {
            val cbrFile = File(workDir, "comic_rar5.cbr")
            cbrFile.writeBytes(
                buildMinimalRar5StoredArchive(
                    listOf(
                        "ch01/img_10.jpg" to "JPEG_TEN".toByteArray(),
                        "ch01/img_2.jpg" to "JPEG_TWO".toByteArray()
                    )
                )
            )

            val pagesDir = File(workDir, "pages")
            val res = MultiFormatBookConverter.extractComicPages(
                comicFile = cbrFile,
                fileType = InputFileType.CBR,
                outputPagesDir = pagesDir,
                fallbackTitle = "Comic RAR5"
            )

            assertEquals(2, res.pagePaths.size)
            assertEquals("JPEG_TWO", File(res.pagePaths[0]).readText())
            assertEquals("JPEG_TEN", File(res.pagePaths[1]).readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun buildMinimalMobiBytes(title: String, author: String, htmlBytes: ByteArray): ByteArray {
        val titleBytes = title.toByteArray(StandardCharsets.UTF_8)
        val authorBytes = author.toByteArray(StandardCharsets.UTF_8)

        // Build EXTH block (records: 100 = Author, 503 = Title)
        val exthOut = ByteArrayOutputStream()
        exthOut.write("EXTH".toByteArray(StandardCharsets.US_ASCII))
        exthOut.write(int32BE(12 + (8 + authorBytes.size) + (8 + titleBytes.size)))
        exthOut.write(int32BE(2))
        exthOut.write(int32BE(100))
        exthOut.write(int32BE(8 + authorBytes.size))
        exthOut.write(authorBytes)
        exthOut.write(int32BE(503))
        exthOut.write(int32BE(8 + titleBytes.size))
        exthOut.write(titleBytes)
        val exthBytes = exthOut.toByteArray()

        // Build Record 0: 16-byte PalmDOC + 232-byte MOBI header + EXTH
        val mobiHeaderLen = 232
        val rec0 = ByteArray(16 + mobiHeaderLen + exthBytes.size)
        // PalmDOC: compression=1 (none), textLen, recordCount=1, recordSize=4096, encryption=0
        putU16BE(rec0, 0, 1)
        putU32BE(rec0, 4, htmlBytes.size)
        putU16BE(rec0, 8, 1)
        putU16BE(rec0, 10, 4096)
        putU16BE(rec0, 12, 0)
        // MOBI header
        "MOBI".toByteArray(StandardCharsets.US_ASCII).copyInto(rec0, 16)
        putU32BE(rec0, 20, mobiHeaderLen)
        putU32BE(rec0, 28, 65001) // UTF-8
        putU32BE(rec0, 36, 6) // fileVersion
        putU32BE(rec0, 108, -1) // no images
        putU32BE(rec0, 128, 0x40) // EXTH present
        exthBytes.copyInto(rec0, 16 + mobiHeaderLen)

        // Build PalmDB header (78 bytes + 2 * 8-byte record entries = 94 bytes)
        val rec0Offset = 78 + 2 * 8
        val rec1Offset = rec0Offset + rec0.size
        val out = ByteArrayOutputStream()
        val pdbHeader = ByteArray(78)
        "TestMobi".toByteArray(StandardCharsets.US_ASCII).copyInto(pdbHeader, 0)
        "BOOKMOBI".toByteArray(StandardCharsets.US_ASCII).copyInto(pdbHeader, 60)
        putU16BE(pdbHeader, 76, 2)
        out.write(pdbHeader)

        val recTable = ByteArray(16)
        putU32BE(recTable, 0, rec0Offset)
        putU32BE(recTable, 8, rec1Offset)
        out.write(recTable)
        out.write(rec0)
        out.write(htmlBytes)
        return out.toByteArray()
    }

    private fun buildMinimalRar5StoredArchive(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        // RAR5 8-byte signature
        out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))

        for ((name, payload) in entries) {
            val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
            val headerBody = ByteArrayOutputStream()
            writeVint(headerBody, 2L) // headerType = File
            writeVint(headerBody, 0x0002L) // headerFlags = has data area
            writeVint(headerBody, payload.size.toLong()) // dataAreaSize
            writeVint(headerBody, 0L) // fileFlags (regular file, no mtime/crc)
            writeVint(headerBody, payload.size.toLong()) // unpackedSize
            writeVint(headerBody, 0L) // attributes
            writeVint(headerBody, 0L) // compInfo (method = 0 stored)
            writeVint(headerBody, 0L) // hostOS
            writeVint(headerBody, nameBytes.size.toLong())
            headerBody.write(nameBytes)

            val bodyBytes = headerBody.toByteArray()
            out.write(byteArrayOf(0, 0, 0, 0)) // dummy CRC32
            writeVint(out, bodyBytes.size.toLong())
            out.write(bodyBytes)
            out.write(payload)
        }
        return out.toByteArray()
    }

    private fun writeVint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            var b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v != 0L) b = b or 0x80
            out.write(b)
            if (v == 0L) break
        }
    }

    private fun putU16BE(arr: ByteArray, offset: Int, value: Int) {
        arr[offset] = ((value ushr 8) and 0xFF).toByte()
        arr[offset + 1] = (value and 0xFF).toByte()
    }

    private fun putU32BE(arr: ByteArray, offset: Int, value: Int) {
        arr[offset] = ((value ushr 24) and 0xFF).toByte()
        arr[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        arr[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        arr[offset + 3] = (value and 0xFF).toByte()
    }

    private fun int32BE(value: Int): ByteArray {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()
    }
}
