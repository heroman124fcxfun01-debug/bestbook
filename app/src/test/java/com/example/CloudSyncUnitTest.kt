package com.example

import com.example.sync.BookBookmark
import com.example.sync.BookReadingProgressItem
import com.example.sync.CloudSyncSecurity
import com.example.sync.ReadingProgressPayload
import com.example.sync.SyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CloudSyncUnitTest {

    @Test
    fun testReadingProgressJsonRoundTrip() {
        val original = ReadingProgressPayload(
            version = 1,
            updatedAt = 1_750_000_000_000L,
            books = listOf(
                BookReadingProgressItem(
                    bookMd5 = "0123456789abcdef0123456789abcdef",
                    title = "Atomic Habits",
                    currentPage = 12,
                    currentParagraphIndex = 7,
                    totalPages = 24,
                    bookmarks = listOf(
                        BookBookmark(
                            id = "bm_1",
                            chapterIndex = 3,
                            paragraphIndex = 4,
                            label = "Thói quen nhỏ",
                            note = "Ý tưởng hay",
                            timestamp = 1_749_999_000_000L
                        )
                    ),
                    timestamp = 1_750_000_000_000L
                )
            )
        )

        val json = original.toJsonString()
        val decoded = ReadingProgressPayload.fromJsonString(json)

        assertEquals(1, decoded.version)
        assertEquals(1, decoded.books.size)
        val item = decoded.books[0]
        assertEquals("0123456789abcdef0123456789abcdef", item.bookMd5)
        assertEquals("Atomic Habits", item.title)
        assertEquals(12, item.currentPage)
        assertEquals(7, item.currentParagraphIndex)
        assertEquals(24, item.totalPages)
        assertEquals(1, item.bookmarks.size)
        assertEquals("Thói quen nhỏ", item.bookmarks[0].label)
        assertEquals(1_750_000_000_000L, item.timestamp)
    }

    @Test
    fun testMergeReadingProgressPrefersNewerTimestampPerBook() {
        val local = listOf(
            BookReadingProgressItem(
                bookMd5 = "md5_book_a",
                title = "Book A",
                currentPage = 5,
                totalPages = 20,
                timestamp = 1000L
            ),
            BookReadingProgressItem(
                bookMd5 = "md5_book_b",
                title = "Book B",
                currentPage = 15,
                totalPages = 30,
                timestamp = 5000L
            )
        )

        val remote = listOf(
            BookReadingProgressItem(
                bookMd5 = "md5_book_a",
                title = "Book A",
                currentPage = 11,
                totalPages = 20,
                timestamp = 3000L // newer than local 1000L -> should win
            ),
            BookReadingProgressItem(
                bookMd5 = "md5_book_b",
                title = "Book B",
                currentPage = 8,
                totalPages = 30,
                timestamp = 2000L // older than local 5000L -> local should win
            ),
            BookReadingProgressItem(
                bookMd5 = "md5_book_c",
                title = "Book C",
                currentPage = 3,
                totalPages = 10,
                timestamp = 4000L // cloud-only -> should be preserved
            )
        )

        val result = SyncManager.mergeReadingProgress(local, remote)
        val byMd5 = result.mergedBooks.associateBy { it.bookMd5 }

        assertEquals(3, byMd5.size)
        assertEquals(11, byMd5["md5_book_a"]?.currentPage)
        assertEquals(15, byMd5["md5_book_b"]?.currentPage)
        assertEquals(3, byMd5["md5_book_c"]?.currentPage)
        assertTrue("md5_book_a" in result.updatedFromRemoteMd5s)
        assertTrue("md5_book_c" in result.updatedFromRemoteMd5s)
        assertTrue("md5_book_b" !in result.updatedFromRemoteMd5s)
    }

    @Test
    fun testSecurityHelpersSanitizeFilenamesAndValidateWebDavUrls() {
        val baseDir = File(System.getProperty("java.io.tmpdir"), "cleanbook_sync_test").apply { mkdirs() }
        val resolved = CloudSyncSecurity.resolveSafeChildFile(baseDir, "../../etc/passwd/my_book.epub")
        assertTrue(resolved.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
        assertEquals("my_book.epub", resolved.name)

        val (httpsUrl, httpsWarn) = CloudSyncSecurity.validateAndNormalizeWebDavUrl(
            "https://cloud.example.com/remote.php/dav/files/alice"
        )
        assertEquals("https://cloud.example.com/remote.php/dav/files/alice/", httpsUrl)
        assertNull(httpsWarn)

        val (_, httpWarn) = CloudSyncSecurity.validateAndNormalizeWebDavUrl("http://nas.local/webdav")
        assertNotNull(httpWarn)

        var rejectedFileScheme = false
        try {
            CloudSyncSecurity.validateAndNormalizeWebDavUrl("file:///etc/passwd")
        } catch (_: IllegalArgumentException) {
            rejectedFileScheme = true
        }
        assertTrue("file:// scheme must be rejected", rejectedFileScheme)

        assertTrue(CloudSyncSecurity.parseCloudTimestamp("2026-12-01T14:30:00.000Z") > 0L)
        assertTrue(CloudSyncSecurity.parseCloudTimestamp("Tue, 01 Dec 2026 14:30:00 GMT") > 0L)
        assertTrue(
            "Pronunciation dictionary must be included in .zip backup",
            com.example.sync.BackupRestoreManager.shouldIncludeUserFile(
                com.example.audio.vieneu.PronunciationDictionaryManager.FILE_NAME
            )
        )

        val sampleRules = listOf(
            com.example.audio.vieneu.PronunciationRule(
                id = "b1",
                sourceText = "TP.HCM",
                spokenText = "Sài Gòn",
                scope = com.example.audio.vieneu.PronunciationScope.THIS_BOOK,
                bookId = "book_1"
            ),
            com.example.audio.vieneu.PronunciationRule(
                id = "b2",
                sourceText = "[chú thích]",
                spokenText = "",
                scope = com.example.audio.vieneu.PronunciationScope.ALL_BOOKS
            )
        )
        val encoded = com.example.audio.vieneu.PronunciationDictionaryManager.serializeJson(sampleRules)
        val decoded = com.example.audio.vieneu.PronunciationDictionaryManager.parseJson(encoded)
        assertEquals(2, decoded.size)
        assertEquals(com.example.audio.vieneu.PronunciationScope.THIS_BOOK, decoded[0].scope)
        assertEquals("book_1", decoded[0].bookId)
        assertEquals("", decoded[1].spokenText)
    }
}
