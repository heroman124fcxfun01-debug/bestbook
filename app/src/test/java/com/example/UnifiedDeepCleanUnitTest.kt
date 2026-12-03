package com.example

import com.example.audio.VietnameseTtsTextNormalizer
import com.example.data.CustomReplaceRule
import com.example.data.ErrorMemoryCategory
import com.example.data.ErrorMemoryRule
import com.example.pipeline.EnglishDictionary
import com.example.pipeline.OfflineVietnameseDict
import com.example.pipeline.UnifiedDeepCleanConfig
import com.example.pipeline.UnifiedDeepCleanEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class UnifiedDeepCleanUnitTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun loadDictionaries() {
            val sylFile = listOf(
                File("src/main/assets/vi_syllables.txt"),
                File("app/src/main/assets/vi_syllables.txt")
            ).firstOrNull { it.exists() }
                ?: error("Could not locate vi_syllables.txt asset")

            val wordsFile = listOf(
                File("src/main/assets/vi_words.txt"),
                File("app/src/main/assets/vi_words.txt")
            ).firstOrNull { it.exists() }
                ?: error("Could not locate vi_words.txt asset")

            val enWordsFile = listOf(
                File("src/main/assets/en_words.txt"),
                File("app/src/main/assets/en_words.txt")
            ).firstOrNull { it.exists() }
                ?: error("Could not locate en_words.txt asset")

            OfflineVietnameseDict.loadFromFiles(sylFile, wordsFile)
            EnglishDictionary.loadFromFile(enWordsFile)
            assertTrue(OfflineVietnameseDict.isLoaded)
            assertTrue(EnglishDictionary.isLoaded)
        }
    }

    private val engine = UnifiedDeepCleanEngine()

    @Test
    fun deepClean_normalizesHiddenCharsAndLoneConsonants() {
        val raw = "  Đ\u200B ược\u00A0\u00A0rồi ,   ng ười   này   đ ược   ng ười   kia   giúp   đỡ .  "
        val result = engine.cleanParagraph(raw)

        assertFalse(result.cleanedText.contains('\u200B'))
        assertFalse(result.cleanedText.contains('\u00A0'))
        assertTrue(result.cleanedText.contains("Được"))
        assertTrue(result.cleanedText.contains("người"))
        assertTrue(result.cleanedText.contains("được"))
        assertEquals("Được rồi, người này được người kia giúp đỡ.", result.cleanedText)
    }

    @Test
    fun deepClean_mergesSingleSpaceBrokenVietnameseSyllables() {
        val raw = "Cuốn sách nà y củ a tô i có nhi ều đi ểm rất hay."
        val result = engine.cleanParagraph(raw)

        assertEquals("Cuốn sách này của tôi có nhiều điểm rất hay.", result.cleanedText)
        assertTrue(result.totalWhitespaceAndSyllableFixes > 0)
    }

    @Test
    fun deepClean_repairsSlidingSpaceFusedErrors() {
        val raw = "Anh cần chú ýt ới điều này vì cóm ột chi tiết quan trọng."
        val result = engine.cleanParagraph(raw)

        assertEquals("Anh cần chú ý tới điều này vì có một chi tiết quan trọng.", result.cleanedText)
    }

    @Test
    fun deepClean_protectsProperNounsEnglishWordsAndValidYCompounds() {
        val raw = "Hôm nay Lý Tiêu đi đến Hà Nội, vào khu A gặp lương y nghiên cứu y học và mở game, home, time, note, code, book, open, clean có thể dùng tốt."
        val result = engine.cleanParagraph(raw)

        assertTrue(result.cleanedText.contains("Lý Tiêu"))
        assertTrue(result.cleanedText.contains("Hà Nội"))
        assertTrue(result.cleanedText.contains("khu A"))
        assertTrue(result.cleanedText.contains("lương y"))
        assertTrue(result.cleanedText.contains("y học"))
        assertTrue(result.cleanedText.contains("game"))
        assertTrue(result.cleanedText.contains("home"))
        assertTrue(result.cleanedText.contains("time"))
        assertTrue(result.cleanedText.contains("note"))
        assertTrue(result.cleanedText.contains("code"))
        assertTrue(result.cleanedText.contains("book"))
        assertTrue(result.cleanedText.contains("open"))
        assertTrue(result.cleanedText.contains("clean"))
        assertTrue(result.cleanedText.contains("có thể"))
    }

    @Test
    fun deepClean_appliesCustomReplaceAndErrorMemoryLibraries() {
        val customRules = listOf(
            CustomReplaceRule(findText = "Lý Têu", replaceText = "Lý Tiêu")
        )
        val errorRules = listOf(
            ErrorMemoryRule(
                wrongText = "quạ chuối",
                correctText = "quả chuối",
                category = ErrorMemoryCategory.TONE_TYPO
            ),
            ErrorMemoryRule(
                wrongText = "Nguồn truyenfull.vn",
                correctText = "",
                category = ErrorMemoryCategory.JUNK_DELETION
            )
        )

        val raw = "Lý Têu cầm quạ chuối nà y ăn. Nguồn truyenfull.vn"
        val result = engine.cleanParagraph(
            rawText = raw,
            config = UnifiedDeepCleanConfig(
                customReplaceRules = customRules,
                errorMemoryRules = errorRules
            )
        )

        assertTrue("Expected 'Lý Tiêu' in: ${result.cleanedText}", result.cleanedText.contains("Lý Tiêu"))
        assertTrue("Expected 'quả chuối' in: ${result.cleanedText}", result.cleanedText.contains("quả chuối"))
        assertTrue("Expected 'này' in: ${result.cleanedText}", result.cleanedText.contains("này"))
        assertFalse("Expected no 'truyenfull.vn' in: ${result.cleanedText}", result.cleanedText.contains("truyenfull.vn"))
        assertTrue("Expected customReplaceFixes >= 1, got ${result.customReplaceFixes}", result.customReplaceFixes >= 1)
        assertTrue("Expected errorMemoryVocabFixes >= 1, got ${result.errorMemoryVocabFixes}", result.errorMemoryVocabFixes >= 1)
        assertTrue("Expected errorMemoryJunkDeletions >= 1, got ${result.errorMemoryJunkDeletions}", result.errorMemoryJunkDeletions >= 1)
    }

    @Test
    fun layer2Tts_autoAppliesQuickReplaceAndErrorMemoryWithoutMutatingSource() {
        val originalBookText = "BS. Lý Têu mua quạ chuối ở TP.HCM. Đọc tại webtruyen.com"
        val customRules = listOf(
            CustomReplaceRule(findText = "Lý Têu", replaceText = "Lý Tiêu")
        )
        val errorRules = listOf(
            ErrorMemoryRule(
                wrongText = "quạ chuối",
                correctText = "quả chuối",
                category = ErrorMemoryCategory.TONE_TYPO
            ),
            ErrorMemoryRule(
                wrongText = "Đọc tại webtruyen.com",
                correctText = "",
                category = ErrorMemoryCategory.JUNK_DELETION
            )
        )

        val spokenSentences = VietnameseTtsTextNormalizer.splitIntoSmartSentences(
            rawText = originalBookText,
            customRules = customRules,
            errorMemoryRules = errorRules
        )

        val combinedSpoken = spokenSentences.joinToString(" ")
        assertTrue(combinedSpoken.contains("Bác sĩ Lý Tiêu"))
        assertTrue(combinedSpoken.contains("quả chuối"))
        assertTrue(combinedSpoken.contains("Thành phố Hồ Chí Minh"))
        assertFalse(combinedSpoken.contains("webtruyen.com"))
        // Source text remains completely unmodified
        assertEquals("BS. Lý Têu mua quạ chuối ở TP.HCM. Đọc tại webtruyen.com", originalBookText)
    }

    @Test
    fun deepClean_restoresSplitWordsAndToneNormalization() {
        assertEquals("này", engine.cleanParagraph("n ày").cleanedText)
        assertEquals("xác", engine.cleanParagraph("x ác").cleanedText)
        assertEquals("xuyên", engine.cleanParagraph("xu yên").cleanedText)
        assertEquals("định", engine.cleanParagraph("đin h").cleanedText)
        assertEquals("định", engine.cleanParagraph("địn h").cleanedText)
        assertEquals("hoàn toàn", engine.cleanParagraph("hòa n toà n").cleanedText)

        // Contextual tone selection for broken "đin h"
        assertEquals("Anh ấy đã quyết định đi xuyên rừng.", engine.cleanParagraph("Anh ấy đã quyết đin h đi xu yên rừng.").cleanedText)
        assertEquals("Bác thợ đóng cây đinh vào cửa.", engine.cleanParagraph("Bác thợ đóng cây đin h vào cửa.").cleanedText)
        assertEquals("Cả gia đình quây quần bên nhau.", engine.cleanParagraph("Cả gia đin h quây quần bên nhau.").cleanedText)
    }

    @Test
    fun deepClean_restoresThreeWordSlidingBoundaries() {
        assertEquals("khóc òa", engine.cleanParagraph("khó co à").cleanedText)
        assertEquals(
            "Cô bé bật khóc òa giữa phòng.",
            engine.cleanParagraph("Cô bé bật khó co à giữa phòng.").cleanedText
        )
        assertEquals(
            "Nó x ác định việc n ày rất thường xu yên.".let {
                // Verify combined sentence repair
                engine.cleanParagraph(it).cleanedText
            },
            "Nó xác định việc này rất thường xuyên."
        )
    }

    @Test
    fun deepClean_protectsAcronymsProperNounsAndValidVietnamesePhrases() {
        val raw = "Kira dùng AI và API của NASA đọc file PDF, HTML tại TP HCM cùng Alice và Naruto. Em à, thật à? Đồng xu yên tĩnh nằm đó, ba ba đi chợ."
        val cleaned = engine.cleanParagraph(raw).cleanedText

        assertTrue("Expected 'Kira' preserved in: $cleaned", cleaned.contains("Kira"))
        assertTrue("Expected 'AI' preserved in: $cleaned", cleaned.contains("AI"))
        assertTrue("Expected 'API' preserved in: $cleaned", cleaned.contains("API"))
        assertTrue("Expected 'NASA' preserved in: $cleaned", cleaned.contains("NASA"))
        assertTrue("Expected 'PDF' preserved in: $cleaned", cleaned.contains("PDF"))
        assertTrue("Expected 'HTML' preserved in: $cleaned", cleaned.contains("HTML"))
        assertTrue("Expected 'TP HCM' preserved in: $cleaned", cleaned.contains("TP HCM"))
        assertTrue("Expected 'Alice' preserved in: $cleaned", cleaned.contains("Alice"))
        assertTrue("Expected 'Naruto' preserved in: $cleaned", cleaned.contains("Naruto"))
        assertTrue("Expected 'Em à, thật à?' preserved in: $cleaned", cleaned.contains("Em à, thật à?"))
        assertTrue("Expected 'Đồng xu yên tĩnh' preserved in: $cleaned", cleaned.contains("Đồng xu yên tĩnh"))
        assertTrue("Expected 'ba ba đi chợ' preserved in: $cleaned", cleaned.contains("ba ba đi chợ"))
    }

    @Test
    fun spacingRepairEngine_builtInSelfTestsAllPass() {
        val results = com.example.pipeline.SpacingRepairEngine.runBuiltInSelfTests()
        assertTrue(results.isNotEmpty())
        for (res in results) {
            assertTrue("Self-test failed: '${res.input}' -> '${res.actual}' (expected '${res.expected}')", res.passed)
        }
    }
}
