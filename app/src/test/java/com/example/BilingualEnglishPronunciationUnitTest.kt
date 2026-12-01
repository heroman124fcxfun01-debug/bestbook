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

    private fun loadConfigVocab(): Map<String, Int> {
        val candidates = listOf(
            File("src/main/assets/vieneu_nano/config.json"),
            File("app/src/main/assets/vieneu_nano/config.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate assets/vieneu_nano/config.json")
        val text = file.readText(Charsets.UTF_8)
        val vocabStart = text.indexOf("\"vocab\"")
        val braceOpen = text.indexOf('{', vocabStart)
        val braceClose = text.indexOf('}', braceOpen)
        val vocabBlock = text.substring(braceOpen + 1, braceClose)

        val map = LinkedHashMap<String, Int>()
        val entryRegex = Regex("\"((?:\\\\.|[^\"])*)\"\\s*:\\s*(\\d+)")
        for (match in entryRegex.findAll(vocabBlock)) {
            val rawKey = match.groupValues[1]
            val key = unescapeJsonString(rawKey)
            map[key] = match.groupValues[2].toInt()
        }
        return map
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
    fun testEngUsLexiconLoadsAndMatchesConfigVocab() {
        val vocab = loadConfigVocab()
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
            val unknown = ipa.filter { ch -> ch.toString() !in vocab }
            assertEquals("Unknown vocab symbol '$unknown' in IPA '$ipa' for word '$word'", "", unknown)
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
    fun testVieNeuPhonemizerProducesValidVocabForBilingualSentencesAndExplicitTags() {
        val vocab = loadConfigVocab()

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
            val ipa = VieNeuPhonemizer.phonemize(normalized)
            assertTrue("IPA must not be blank for '$raw'", ipa.isNotBlank())
            val unknown = ipa.filter { ch -> ch.toString() !in vocab }
            assertEquals("Unknown vocab symbol '$unknown' in '$ipa' for '$raw'", "", unknown)
        }

        // Verify "Ai" in Vietnamese sentence gets Vietnamese IPA (not English /ˌeɪˈaɪ/)
        val viAiIpa = VieNeuPhonemizer.phonemize("Ai đó đang gõ cửa?")
        assertFalse("Vietnamese 'Ai' must NOT be phonemized as English ˌeɪˈaɪ: $viAiIpa", viAiIpa.contains("ˌeɪˈaɪ"))

        // Verify "AI" in tech sentence gets English IPA /ˌeɪˈaɪ/
        val enAiIpa = VieNeuPhonemizer.phonemize("Mô hình AI này chạy rất nhanh.")
        assertTrue("English 'AI' must be phonemized as ˌeɪˈaɪ: $enAiIpa", enAiIpa.contains("ˌeɪˈaɪ"))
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
