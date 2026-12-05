package com.example

import com.example.audio.VietnameseTtsTextNormalizer
import com.example.data.CustomReplaceRule
import com.example.data.ErrorMemoryCategory
import com.example.data.ErrorMemoryRule
import com.example.pipeline.EnglishDictionary
import com.example.pipeline.OfflineVietnameseDict
import com.example.pipeline.SentenceSemanticViterbiEngine
import com.example.pipeline.UnifiedDeepCleanConfig
import com.example.pipeline.UnifiedDeepCleanEngine
import com.example.pipeline.VietnameseCompoundDictionary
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

            val compoundFreqFile = listOf(
                File("src/main/assets/vi_compounds_freq.tsv"),
                File("app/src/main/assets/vi_compounds_freq.tsv")
            ).firstOrNull { it.exists() }
                ?: error("Could not locate vi_compounds_freq.tsv asset")

            OfflineVietnameseDict.loadFromFiles(sylFile, wordsFile)
            EnglishDictionary.loadFromFile(enWordsFile)
            VietnameseCompoundDictionary.loadFromFile(compoundFreqFile)
            assertTrue(OfflineVietnameseDict.isLoaded)
            assertTrue(EnglishDictionary.isLoaded)
            assertTrue(VietnameseCompoundDictionary.isAssetLoaded)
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

    @Test
    fun layer2_compoundDictionaryHasOver40kWeightedEntries() {
        assertTrue(
            "Expected >= 40,000 weighted compounds, got ${VietnameseCompoundDictionary.compoundCount}",
            VietnameseCompoundDictionary.compoundCount >= 40_000
        )
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("thời", "gian") >= 95)
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("bàn", "tay") >= 95)
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("tự", "nhiên") >= 95)
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("nhất", "định") >= 95)
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("cô", "ta") >= 90)
        assertTrue(VietnameseCompoundDictionary.get2GramWeight("y", "hệt") >= 95)
        assertTrue(VietnameseCompoundDictionary.get4GramWeight("không", "có", "thời", "gian") >= 90)
    }

    @Test
    fun layer2_viterbiRepairsContextDependentSplitCompounds() {
        val viterbi = SentenceSemanticViterbiEngine()

        // Direct Layer 2 whole-sentence Viterbi tests
        assertEquals(
            "không có thời gian",
            viterbi.refineAndScoreParagraph("không có thờ i gian").cleanedText
        )
        assertEquals(
            "đưa bàn tay",
            viterbi.refineAndScoreParagraph("đưa bàn ta y").cleanedText
        )
        assertEquals(
            "tự nhiên",
            viterbi.refineAndScoreParagraph("tự nhi ên").cleanedText
        )
        assertEquals(
            "nhất định",
            viterbi.refineAndScoreParagraph("nhất đ ịnh").cleanedText
        )

        // End-to-end 2-layer UnifiedDeepCleanEngine test
        val rawSentence = "Anh ta không có thờ i gian để suy nghĩ, tự nhi ên đưa bàn ta y lên và nhất đ ịnh sẽ hoàn thành."
        val cleaned = engine.cleanParagraph(rawSentence).cleanedText
        assertEquals(
            "Anh ta không có thời gian để suy nghĩ, tự nhiên đưa bàn tay lên và nhất định sẽ hoàn thành.",
            cleaned
        )
    }

    @Test
    fun layer2_protectsPronounsFunctionWordsProperNounsAndForeignWords() {
        val viterbi = SentenceSemanticViterbiEngine()

        // Anti-false-merge: "cô ta y hệt" MUST NEVER merge "ta y" into "tay"!
        val pronounCase1 = "Cô ta y hệt chị gái của mình."
        assertEquals(pronounCase1, viterbi.refineAndScoreParagraph(pronounCase1).cleanedText)
        assertEquals(pronounCase1, engine.cleanParagraph(pronounCase1).cleanedText)

        val pronounCase2 = "cô ta y hệt"
        assertEquals(pronounCase2, viterbi.refineAndScoreParagraph(pronounCase2).cleanedText)
        assertEquals(pronounCase2, engine.cleanParagraph(pronounCase2).cleanedText)

        val pronounCase3 = "Anh ta y như cũ, còn ông ta y phục chỉnh tề."
        assertEquals(pronounCase3, viterbi.refineAndScoreParagraph(pronounCase3).cleanedText)
        assertEquals(pronounCase3, engine.cleanParagraph(pronounCase3).cleanedText)

        // Mid-sentence proper nouns & foreign words MUST remain intact
        val properAndForeign = "Hôm nay Nguyễn Văn An và Lâm Động dùng Android, Python, CleanBook tại Hà Nội."
        assertEquals(properAndForeign, viterbi.refineAndScoreParagraph(properAndForeign).cleanedText)
        assertEquals(properAndForeign, engine.cleanParagraph(properAndForeign).cleanedText)
    }

    @Test
    fun layer2_toggleOffPreservesLayer1AndDisablesSemanticPass() {
        val configOff = UnifiedDeepCleanConfig(
            enableSemanticLayer2 = false,
            detectSuspiciousSentences = true
        )
        // Layer 1 still repairs missing-vowel & 3-syllable boundary slides
        val resLayer1 = engine.cleanParagraph("Cô bé bật khó co à vì việc n ày rất thường xu yên.", configOff)
        assertEquals("Cô bé bật khóc òa vì việc này rất thường xuyên.", resLayer1.cleanedText)
        assertEquals(0, resLayer1.semanticLayer2Fixes)
        assertTrue(resLayer1.suspiciousSentences.isEmpty())
    }

    @Test
    fun layer2_detectsSuspiciousGluedAndGarbledSentencesWithoutFlaggingCleanProse() {
        val configDetect = UnifiedDeepCleanConfig(
            enableSemanticLayer2 = true,
            detectSuspiciousSentences = true
        )

        // Residual multi-syllable glued error that Layer 1 cannot safely split
        val gluedRes = engine.cleanParagraph("Hắn đầutócrốibù khôngbiếtlàm bước vào phòng.", configDetect)
        assertTrue(
            "Expected glued-word sentence to be flagged as suspicious (cleaned='${gluedRes.cleanedText}')",
            gluedRes.suspiciousSentences.isNotEmpty()
        )
        val gluedSuspects = gluedRes.suspiciousSentences.flatMap { it.suspectTokens }
        assertTrue(
            "Expected suspect tokens to include glued words, got $gluedSuspects",
            gluedSuspects.any { it.contains("đầutóc", ignoreCase = true) || it.contains("khôngbiết", ignoreCase = true) }
        )

        // Severe typo / garbled OCR token
        val garbledRes = engine.cleanParagraph("Cô ấy không thể tin nổi vào xzqkplm và khôgn hiểu gì.", configDetect)
        assertTrue(
            "Expected garbled-word sentence to be flagged as suspicious",
            garbledRes.suspiciousSentences.isNotEmpty()
        )
        assertTrue(
            garbledRes.suspiciousSentences.flatMap { it.suspectTokens }.any { it.equals("xzqkplm", ignoreCase = true) }
        )

        // Clean natural Vietnamese prose with proper nouns & English words MUST NOT be flagged
        val cleanRes = engine.cleanParagraph(
            "Hôm nay Nguyễn Văn An đi đến Hà Nội để phát triển ứng dụng Android và gặp bạn bè rất vui vẻ.",
            configDetect
        )
        assertTrue(
            "Expected clean prose NOT to be flagged, but got: ${cleanRes.suspiciousSentences}",
            cleanRes.suspiciousSentences.isEmpty()
        )
    }

    @Test
    fun layer1_fourPassOverlappingScannerFixes1To4WordSplitsAndProtectsForeignPhrases() {
        val configLayer1Only = UnifiedDeepCleanConfig(
            enableSemanticLayer2 = false,
            detectSuspiciousSentences = false
        )

        // Pass 1 + Pass 2: "hã y" -> "hãy", "n ày" -> "này"
        val res2 = engine.cleanParagraph("Anh hã y xem cuốn sách n ày đi.", configLayer1Only)
        assertEquals("Anh hãy xem cuốn sách này đi.", res2.cleanedText)

        // Pass 3: 3-word boundary shift "khó co à" -> "khóc òa"
        val res3 = engine.cleanParagraph("Cô bé bật khó co à giữa đêm.", configLayer1Only)
        assertEquals("Cô bé bật khóc òa giữa đêm.", res3.cleanedText)

        // Pass 4: 4-word multi-syllable split compound ("th ường xu yên", "bất kh ả thi")
        val res4 = engine.cleanParagraph("Việc này th ường xu yên xảy ra nhưng không bất kh ả thi đâu.", configLayer1Only)
        assertEquals("Việc này thường xuyên xảy ra nhưng không bất khả thi đâu.", res4.cleanedText)

        // Guardrail: Foreign/Japanese Romaji phrase MUST stay completely intact and NOT be flagged by Layer 2
        val foreignSentence = "Cô bé mỉm cười nói: Arigatou gozaimasu onee-chan!"
        val resForeign = engine.cleanParagraph(
            foreignSentence,
            UnifiedDeepCleanConfig(enableSemanticLayer2 = true, detectSuspiciousSentences = true)
        )
        assertEquals(foreignSentence, resForeign.cleanedText)
        assertTrue(
            "Foreign phrase should not be flagged as suspicious, got ${resForeign.suspiciousSentences}",
            resForeign.suspiciousSentences.isEmpty()
        )
    }

    @Test
    fun spellingMode_tracksGroupedAutoContextualAndUserMemorySources() {
        val userRule = ErrorMemoryRule(
            wrongText = "dầy",
            correctText = "dày",
            category = ErrorMemoryCategory.TONE_TYPO
        )
        val raw = "Môt nãm trước cuốn sách dầy khôgn bị gẫy ở chổ cũ và anh đã sử lý ổn thỏa."
        val res = engine.cleanParagraph(
            rawText = raw,
            config = UnifiedDeepCleanConfig(
                errorMemoryRules = listOf(userRule),
                enableVietnameseProofread = true,
                enableSemanticLayer2 = true
            )
        )

        assertTrue("Expected 'Một' in: ${res.cleanedText}", res.cleanedText.contains("Một"))
        assertTrue("Expected 'năm' in: ${res.cleanedText}", res.cleanedText.contains("năm"))
        assertTrue("Expected 'dày' in: ${res.cleanedText}", res.cleanedText.contains("dày"))
        assertTrue("Expected 'không' in: ${res.cleanedText}", res.cleanedText.contains("không"))
        assertTrue("Expected 'gãy' in: ${res.cleanedText}", res.cleanedText.contains("gãy"))
        assertTrue("Expected 'chỗ' in: ${res.cleanedText}", res.cleanedText.contains("chỗ"))
        assertTrue("Expected 'xử lý' in: ${res.cleanedText}", res.cleanedText.contains("xử lý"))

        val byPair = res.appliedSpellingChanges.associateBy { "${it.wrongText}->${it.rightText}" }
        assertEquals(
            com.example.pipeline.SpellingFixSource.USER_MEMORY,
            byPair["dầy->dày"]?.source
        )
        assertEquals(
            com.example.pipeline.SpellingFixSource.AUTO_FIX,
            byPair["khôgn->không"]?.source
        )
        assertEquals(
            com.example.pipeline.SpellingFixSource.CONTEXTUAL_VERIFIED,
            byPair["sử lý->xử lý"]?.source
        )
    }

    @Test
    fun suspiciousSection_groupsBySuspectTokenAndGeneratesAutoSuggestions() {
        val configDetect = UnifiedDeepCleanConfig(
            enableSemanticLayer2 = true,
            detectSuspiciousSentences = true
        )
        val viterbi = SentenceSemanticViterbiEngine()
        val gluedL2 = viterbi.refineAndScoreParagraph("Hắn khôngbiếtlàm gì cả.", detectSuspicious = true)
        assertTrue(gluedL2.suspiciousSentences.isNotEmpty())
        val firstGlued = gluedL2.suspiciousSentences.first()
        assertEquals("không biết làm", firstGlued.suggestedToken)
        assertEquals("Hắn không biết làm gì cả", firstGlued.suggestedSentence)

        val typoEndToEnd = engine.cleanParagraph("Hắn không thể tin đượcc chuyện đó.", configDetect)
        assertTrue(
            "Expected suspicious sentence for 'đượcc', cleaned='${typoEndToEnd.cleanedText}'",
            typoEndToEnd.suspiciousSentences.isNotEmpty()
        )
        val firstTypo = typoEndToEnd.suspiciousSentences.first()
        assertEquals("được", firstTypo.suggestedToken)
        assertEquals("Hắn không thể tin được chuyện đó", firstTypo.suggestedSentence)

        val entries = listOf(
            com.example.pipeline.SuspiciousSentenceEntry(
                id = "1",
                chapterFileName = "c1.xhtml",
                chapterTitle = "Chương 1",
                paragraphIndex = 0,
                sentenceText = "Cậu ứ đi đi.",
                paragraphText = "Cậu ứ đi đi.",
                semanticScore = 0.5f,
                suspectTokens = listOf("ứ"),
                suggestedToken = "cứ",
                suggestedSentence = "Cậu cứ đi đi."
            ),
            com.example.pipeline.SuspiciousSentenceEntry(
                id = "2",
                chapterFileName = "c2.xhtml",
                chapterTitle = "Chương 2",
                paragraphIndex = 1,
                sentenceText = "Nó ứ ngồi im đó.",
                paragraphText = "Nó ứ ngồi im đó.",
                semanticScore = 0.52f,
                suspectTokens = listOf("ứ"),
                suggestedToken = "cứ",
                suggestedSentence = "Nó cứ ngồi im đó."
            ),
            com.example.pipeline.SuspiciousSentenceEntry(
                id = "3",
                chapterFileName = "c3.xhtml",
                chapterTitle = "Chương 3",
                paragraphIndex = 2,
                sentenceText = "Hắn khôngbiết đường.",
                paragraphText = "Hắn khôngbiết đường.",
                semanticScore = 0.45f,
                suspectTokens = listOf("khôngbiết"),
                suggestedToken = "không biết",
                suggestedSentence = "Hắn không biết đường."
            )
        )
        val groups = com.example.ui.components.groupSuspiciousEntriesByToken(entries)
        assertEquals(2, groups.size)
        assertEquals("ứ", groups[0].displayToken)
        assertEquals(2, groups[0].totalCount)
        assertEquals("cứ", groups[0].dominantSuggestedToken)
        assertEquals("khôngbiết", groups[1].displayToken)
        assertEquals(1, groups[1].totalCount)
    }
}
