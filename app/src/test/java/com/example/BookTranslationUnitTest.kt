package com.example

import com.example.data.ReaderTranslationMode
import com.example.translation.BookTranslationCacheStore
import com.example.translation.BookTranslationLogic
import com.example.translation.DetectedLanguageInfo
import com.google.mlkit.nl.translate.TranslateLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookTranslationUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun translationMode_roundTripsStorageKeysAndDefaultsToOff() {
        assertEquals(ReaderTranslationMode.OFF, ReaderTranslationMode.fromKey(null))
        assertEquals(ReaderTranslationMode.OFF, ReaderTranslationMode.fromKey("unknown"))
        assertEquals(ReaderTranslationMode.OFF, ReaderTranslationMode.fromKey("off"))
        assertEquals(ReaderTranslationMode.BILINGUAL, ReaderTranslationMode.fromKey("bilingual"))
        assertEquals(ReaderTranslationMode.REPLACE, ReaderTranslationMode.fromKey("replace"))

        assertFalse(ReaderTranslationMode.OFF.isActive)
        assertTrue(ReaderTranslationMode.BILINGUAL.isActive)
        assertTrue(ReaderTranslationMode.REPLACE.isActive)
    }

    @Test
    fun priorityOrder_putsCurrentPageFirstThenPrefetchWithoutDuplicates() {
        val order = BookTranslationLogic.buildPriorityOrder(
            totalParagraphs = 20,
            priorityRange = 4..7,
            prefetchRange = 4..13
        )
        assertEquals(listOf(4, 5, 6, 7, 8, 9, 10, 11, 12, 13), order)

        // Clamps out-of-bounds safely
        val clamped = BookTranslationLogic.buildPriorityOrder(
            totalParagraphs = 6,
            priorityRange = 3..10,
            prefetchRange = 3..25
        )
        assertEquals(listOf(3, 4, 5), clamped)
    }

    @Test
    fun ttsResolution_readsOnlyVietnameseInReplaceAndBilingualAndSkipsImages() {
        val originalEn = "The morning mist drifted quietly across the valley."
        val translatedVi = "Sương sớm lặng lẽ trôi qua thung lũng."

        // OFF -> original text
        assertEquals(
            originalEn,
            BookTranslationLogic.resolveTtsTextForMode(originalEn, translatedVi, ReaderTranslationMode.OFF)
        )

        // REPLACE -> Vietnamese translation
        assertEquals(
            translatedVi,
            BookTranslationLogic.resolveTtsTextForMode(originalEn, translatedVi, ReaderTranslationMode.REPLACE)
        )

        // BILINGUAL -> strictly ONLY Vietnamese translation (skipping foreign original above)
        assertEquals(
            translatedVi,
            BookTranslationLogic.resolveTtsTextForMode(originalEn, translatedVi, ReaderTranslationMode.BILINGUAL)
        )

        // Fallback if translation is not ready yet
        assertEquals(
            originalEn,
            BookTranslationLogic.resolveTtsTextForMode(originalEn, null, ReaderTranslationMode.BILINGUAL)
        )

        // Image tokens are always skipped in every mode
        val imgToken = "[[IMG:/tmp/diagram.png|Sơ đồ cấu tạo]]"
        assertEquals("", BookTranslationLogic.resolveTtsTextForMode(imgToken, translatedVi, ReaderTranslationMode.OFF))
        assertEquals("", BookTranslationLogic.resolveTtsTextForMode(imgToken, translatedVi, ReaderTranslationMode.REPLACE))
        assertEquals("", BookTranslationLogic.resolveTtsTextForMode(imgToken, translatedVi, ReaderTranslationMode.BILINGUAL))
    }

    @Test
    fun languageHeuristic_identifiesVietnameseAndCommonForeignScripts() {
        val vi = BookTranslationLogic.detectLanguageHeuristic(
            "Buổi sáng mùa thu ở Hà Nội dịu mát với hương hoa sữa thoang thoảng khắp con phố nhỏ."
        )
        assertTrue(vi.isVietnamese)
        assertNull(vi.mlKitLanguageCode)

        val en = BookTranslationLogic.detectLanguageHeuristic(
            "It was a bright cold day in April, and the clocks were striking thirteen."
        )
        assertFalse(en.isVietnamese)
        assertEquals(TranslateLanguage.ENGLISH, en.mlKitLanguageCode)

        val zh = BookTranslationLogic.detectLanguageHeuristic(
            "清晨的阳光透过窗棂洒在书桌上，空气中弥漫着淡淡的茶香。"
        )
        assertFalse(zh.isVietnamese)
        assertEquals(TranslateLanguage.CHINESE, zh.mlKitLanguageCode)

        val ja = BookTranslationLogic.detectLanguageHeuristic(
            "静かな朝の森の中で、鳥たちが優しく歌い始めた。"
        )
        assertFalse(ja.isVietnamese)
        assertEquals(TranslateLanguage.JAPANESE, ja.mlKitLanguageCode)

        val ko = BookTranslationLogic.detectLanguageHeuristic(
            "따뜻한 봄바람이 불어오며 작은 마을에 새로운 아침이 밝았다."
        )
        assertFalse(ko.isVietnamese)
        assertEquals(TranslateLanguage.KOREAN, ko.mlKitLanguageCode)
    }

    @Test
    fun proportionalBilingualSlice_preservesWordBoundaries() {
        val fullVi = "Sương sớm nhẹ nhàng trôi qua thung lũng xanh thẳm dưới ánh nắng đầu ngày ấm áp."
        val firstHalf = BookTranslationLogic.sliceTranslatedTextProportionally(fullVi, 0f, 0.5f)
        val secondHalf = BookTranslationLogic.sliceTranslatedTextProportionally(fullVi, 0.5f, 1f)

        assertTrue(firstHalf.isNotBlank())
        assertTrue(secondHalf.isNotBlank())
        assertTrue(fullVi.startsWith(firstHalf))
        assertTrue(fullVi.endsWith(secondHalf))
    }

    @Test
    fun perBookCacheStore_persistsReloadsAndValidatesSourceHashes() {
        val rootDir = tempFolder.newFolder("book_library")
        val bookId = "book_english_01"
        val paragraphs = listOf(
            "Chapter One begins at dawn.",
            "The traveler opened the wooden gate."
        )

        val store1 = BookTranslationCacheStore(rootDir)
        store1.saveDetectedBookLanguage(
            bookId,
            DetectedLanguageInfo(TranslateLanguage.ENGLISH, "Tiếng Anh", isVietnamese = false)
        )
        store1.putCachedParagraph(
            bookId = bookId,
            chapterIndex = 0,
            paragraphIndex = 0,
            originalText = paragraphs[0],
            translatedText = "Chương Một bắt đầu lúc bình minh.",
            sourceLangCode = TranslateLanguage.ENGLISH,
            sourceLangName = "Tiếng Anh"
        )
        store1.putCachedParagraph(
            bookId = bookId,
            chapterIndex = 0,
            paragraphIndex = 1,
            originalText = paragraphs[1],
            translatedText = "Người lữ hành mở cánh cổng gỗ.",
            sourceLangCode = TranslateLanguage.ENGLISH,
            sourceLangName = "Tiếng Anh"
        )
        store1.flushChapterToDisk(bookId, 0)

        // Fresh store instance simulates reopening the app (instant reload from per-book disk cache)
        val store2 = BookTranslationCacheStore(rootDir)
        val detected = store2.getDetectedBookLanguage(bookId)
        assertNotNull(detected)
        assertEquals(TranslateLanguage.ENGLISH, detected?.mlKitLanguageCode)

        val loaded = store2.loadCachedChapterMap(bookId, 0, paragraphs)
        assertEquals(2, loaded.size)
        assertEquals("Chương Một bắt đầu lúc bình minh.", loaded[0])
        assertEquals("Người lữ hành mở cánh cổng gỗ.", loaded[1])

        // If paragraph 1 text changed, stale cache entry is automatically ignored
        val modifiedParagraphs = listOf(
            paragraphs[0],
            "Completely rewritten second paragraph."
        )
        val reloadedAfterEdit = store2.loadCachedChapterMap(bookId, 0, modifiedParagraphs)
        assertEquals(1, reloadedAfterEdit.size)
        assertEquals("Chương Một bắt đầu lúc bình minh.", reloadedAfterEdit[0])
        assertNull(reloadedAfterEdit[1])

        // Clearing book cache removes disk + memory entries
        store2.clearBookCache(bookId)
        assertNull(store2.getDetectedBookLanguage(bookId))
        assertTrue(store2.loadCachedChapterMap(bookId, 0, paragraphs).isEmpty())
    }
}
