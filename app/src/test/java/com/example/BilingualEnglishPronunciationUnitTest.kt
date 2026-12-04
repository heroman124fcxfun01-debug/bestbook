package com.example

import com.example.audio.BilingualContextDetector
import com.example.audio.DetectedLanguage
import com.example.audio.EnglishIpaLexicon
import com.example.audio.vieneu.VieNeuPhonemizer
import com.example.audio.vieneu.VieNeuTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BilingualEnglishPronunciationUnitTest {

    private fun loadTurboTokenizer(): com.example.audio.vieneu.VieNeuTurboTokenizer {
        val candidates = listOf(
            File("src/main/assets/vieneu_turbo/tokenizer.json"),
            File("app/src/main/assets/vieneu_turbo/tokenizer.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate assets/vieneu_turbo/tokenizer.json")
        val tokText = file.readText(Charsets.UTF_8)
        val vocabStart = tokText.indexOf("\"vocab\"")
        val vocabOpen = tokText.indexOf('{', vocabStart)
        val mergesStart = tokText.indexOf("\"merges\"", vocabOpen)
        val vocabBlock = tokText.substring(vocabOpen + 1, mergesStart)

        val vocabMap = LinkedHashMap<String, Int>()
        val entryRegex = Regex("\"((?:\\\\.|[^\"])*)\"\\s*:\\s*(\\d+)")
        for (match in entryRegex.findAll(vocabBlock)) {
            vocabMap[unescapeJsonString(match.groupValues[1])] = match.groupValues[2].toInt()
        }

        val mergesBlock = tokText.substring(mergesStart)
        val mergeRanks = LinkedHashMap<Pair<String, String>, Int>()
        val mergePairRegex = Regex("\\[\\s*\"((?:\\\\.|[^\"])*)\"\\s*,\\s*\"((?:\\\\.|[^\"])*)\"\\s*\\]")
        var rank = 0
        for (m in mergePairRegex.findAll(mergesBlock)) {
            mergeRanks[unescapeJsonString(m.groupValues[1]) to unescapeJsonString(m.groupValues[2])] = rank++
        }

        val addedTokens = (0..7).map { i -> "<|emotion_$i|>" to (8 + i) }
        return com.example.audio.vieneu.VieNeuTurboTokenizer.fromTables(
            vocab = vocabMap,
            mergeRanks = mergeRanks,
            addedTokens = addedTokens,
            unkTokenId = vocabMap["<|unk|>"] ?: 43
        )
    }

    private fun assertCleanTurboEncoding(
        label: String,
        ipa: String,
        tokenizer: com.example.audio.vieneu.VieNeuTurboTokenizer
    ) {
        val ids = tokenizer.encode(ipa)
        assertTrue("Encoded IDs must not be empty for $label (ipa='$ipa')", ids.isNotEmpty())
        val badIds = ids.filter { id ->
            id == 43 || id in 171..299 || id in PARTIAL_MULTIBYTE_IDS
        }
        assertEquals(
            "Expected zero UNK/raw-byte fallback tokens for $label (ipa='$ipa', ids=${ids.toList()})",
            emptyList<Int>(),
            badIds
        )
    }

    private fun unescapeJsonString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    'u' -> {
                        val hex = raw.substring(i + 2, i + 6)
                        sb.append(hex.toInt(16).toChar())
                        i += 6
                    }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    else -> { sb.append(raw[i + 1]); i += 2 }
                }
            } else {
                sb.append(raw[i])
                i++
            }
        }
        return sb.toString()
    }

    @Test
    fun testEngUsLexiconLoadsAndMatchesTurboTokenizer() {
        val tokenizer = loadTurboTokenizer()
        EnglishIpaLexicon.ensureLoaded()
        assertTrue(
            "Expected eng_us.txt to load > 1500 entries, got ${EnglishIpaLexicon.entryCount} from ${EnglishIpaLexicon.activeSource}",
            EnglishIpaLexicon.entryCount > 1500
        )

        // Test exact eng_us.txt lookups, inflections, contractions, acronyms, and OOV fallback
        val sampleWords = listOf(
            "hello", "knowledge", "psychology", "software", "machine", "learning",
            "habits", "stopped", "running", "beautifully", "don't", "it's",
            "real-time", "AI", "API", "SDK", "CEO", "PDF", "EPUB", "cleanbook", "quantumification"
        )
        for (word in sampleWords) {
            val ipa = EnglishIpaLexicon.phonemizeEnglishWord(word)
            assertTrue("IPA for '$word' must not be blank", ipa.isNotBlank())
            assertCleanTurboEncoding("word '$word'", ipa, tokenizer)
        }

        // Verify multi-format line parser (ipa-dict, multi-variant, TSV, CMUdict ARPAbet)
        val parsedIpaDict = EnglishIpaLexicon.parseLine("schedule\t/ˈskɛdʒul/, /ˈʃɛdʒul/")
        assertNotNull(parsedIpaDict)
        assertEquals("schedule", parsedIpaDict?.first)
        assertEquals("ˈskɛdʒul", parsedIpaDict?.second)

        val parsedArpabet = EnglishIpaLexicon.parseLine("HELLO  HH AH0 L OW1")
        assertNotNull(parsedArpabet)
        assertEquals("hello", parsedArpabet?.first)
        assertEquals("həˈloʊ", parsedArpabet?.second)
    }

    @Test
    fun testBilingualContextDisambiguatesAmbiguousTokensAccurately() {
        BilingualContextDetector.ensureLoaded()

        // 1. Vietnamese "Ai" vs English "AI"
        val viAi = BilingualContextDetector.analyzeTokens("Ai đó đang gõ cửa?").filter { it.isWord }
        assertEquals("Expected 'Ai' in 'Ai đó đang gõ cửa?' to be VI", DetectedLanguage.VI, viAi[0].language)

        val enAi = BilingualContextDetector.analyzeTokens("Mô hình AI này chạy rất nhanh.").filter { it.isWord }
        val aiTok = enAi.first { it.text == "AI" }
        assertEquals("Expected 'AI' in 'Mô hình AI này chạy rất nhanh.' to be EN", DetectedLanguage.EN, aiTok.language)

        // 2. Vietnamese "can", "to" vs English "can", "do", "in"
        val viCanTo = BilingualContextDetector.analyzeTokens("Cái can nước này to quá.").filter { it.isWord }
        assertTrue(
            "Expected all words in 'Cái can nước này to quá.' to be VI, got: $viCanTo",
            viCanTo.all { it.language == DetectedLanguage.VI }
        )

        val enSentence = BilingualContextDetector.analyzeTokens("He can do it in the morning.").filter { it.isWord }
        assertTrue(
            "Expected all words in 'He can do it in the morning.' to be EN, got: $enSentence",
            enSentence.all { it.language == DetectedLanguage.EN }
        )

        // 3. Vietnamese "máy in ở nhà Nam" vs English "Sign in to your account now"
        val viInNam = BilingualContextDetector.analyzeTokens("Tôi dùng máy in ở nhà Nam.").filter { it.isWord }
        assertTrue(
            "Expected all words in 'Tôi dùng máy in ở nhà Nam.' to be VI, got: $viInNam",
            viInNam.all { it.language == DetectedLanguage.VI }
        )

        val enSignIn = BilingualContextDetector.analyzeTokens("Sign in to your account now.").filter { it.isWord }
        assertTrue(
            "Expected all words in 'Sign in to your account now.' to be EN, got: $enSignIn",
            enSignIn.all { it.language == DetectedLanguage.EN }
        )

        // 4. Mixed bilingual Vietnamese book sentence with English book title
        val mixed = BilingualContextDetector.analyzeTokens("Tôi đang đọc cuốn Atomic Habits về thói quen.").filter { it.isWord }
        assertEquals(DetectedLanguage.VI, mixed.first { it.text == "Tôi" }.language)
        assertEquals(DetectedLanguage.EN, mixed.first { it.text == "Atomic" }.language)
        assertEquals(DetectedLanguage.EN, mixed.first { it.text == "Habits" }.language)
        assertEquals(DetectedLanguage.VI, mixed.first { it.text == "thói" }.language)
    }

    @Test
    fun testVieNeuPhonemizerProducesValidTurboTokensForBilingualSentencesAndExplicitTags() {
        val tokenizer = loadTurboTokenizer()

        val sentences = listOf(
            "Ai đó đang gõ cửa?",
            "Mô hình AI này chạy rất nhanh trên Android với OpenAI và DeepSeek.",
            "Tôi đang đọc cuốn Atomic Habits, rất hay và thực tế!",
            "He can do it in the morning, before breakfast.",
            "Vui lòng mở <en>can do</en> trong cài đặt.",
            "Tính năng __start_en__in time__end_en__ đã sẵn sàng."
        )

        for (raw in sentences) {
            val normalized = VieNeuTextNormalizer.normalize(raw)
            val ipa = VieNeuPhonemizer.phonemize(normalized, emotionTags = emptyMap())
            assertTrue("IPA must not be blank for '$raw'", ipa.isNotBlank())
            assertCleanTurboEncoding("sentence '$raw'", ipa, tokenizer)
        }

        // Verify "Ai" in Vietnamese sentence gets Vietnamese IPA (not English /ˌeɪˈaɪ/)
        val viAiIpa = VieNeuPhonemizer.phonemize("Ai đó đang gõ cửa?", emotionTags = emptyMap())
        assertFalse("Vietnamese 'Ai' must NOT be phonemized as English ˌeɪˈaɪ: $viAiIpa", viAiIpa.contains("ˌeɪˈaɪ"))

        // Verify "AI" in tech sentence gets English IPA /ˌeɪˈaɪ/
        val enAiIpa = VieNeuPhonemizer.phonemize("Mô hình AI này chạy rất nhanh.", emotionTags = emptyMap())
        assertTrue("English 'AI' must be phonemized as ˌeɪˈaɪ: $enAiIpa", enAiIpa.contains("ˌeɪˈaɪ"))
    }

    companion object {
        // Unmerged UTF-8 lead-byte / partial-sequence tokens in `tokenizer.json` that only appear
        // when a non-ASCII symbol is missing from the trained BPE merge table.
        private val PARTIAL_MULTIBYTE_IDS = setOf(332, 365, 369, 371, 387, 394, 398, 402, 404, 405)
    }

    @Test
    fun testSystemTtsSegmentationAndVietnamesePhoneticFallback() {
        // Pure Vietnamese -> single VI span
        val pureVi = BilingualContextDetector.segmentForSystemTts("Cái can nước này to quá.")
        assertEquals(1, pureVi.size)
        assertEquals(DetectedLanguage.VI, pureVi[0].language)

        // Pure English -> single EN span
        val pureEn = BilingualContextDetector.segmentForSystemTts("He can do it in the morning.")
        assertEquals(1, pureEn.size)
        assertEquals(DetectedLanguage.EN, pureEn[0].language)

        // Mixed sentence -> clean VI / EN / VI spans
        val mixed = BilingualContextDetector.segmentForSystemTts("Tôi đang đọc cuốn Atomic Habits về thói quen.")
        assertEquals(3, mixed.size)
        assertEquals(DetectedLanguage.VI, mixed[0].language)
        assertEquals(DetectedLanguage.EN, mixed[1].language)
        assertTrue(mixed[1].text.contains("Atomic Habits"))
        assertEquals(DetectedLanguage.VI, mixed[2].language)

        // Vietnamese phonetic approximation fallback from eng_us.txt IPA
        val approx = BilingualContextDetector.transliterateEnglishSpanToVietnamese("Hello software knowledge")
        assertTrue("Expected non-blank phonetic approximation, got: '$approx'", approx.isNotBlank())
        assertFalse("Approximation should convert raw English words: '$approx'", approx.contains("knowledge", ignoreCase = true))
    }
}
