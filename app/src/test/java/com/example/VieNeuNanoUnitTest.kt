package com.example

import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.audio.vieneu.PronunciationRule
import com.example.audio.vieneu.PronunciationScope
import com.example.audio.vieneu.SentencePronunciationWindow
import com.example.audio.vieneu.VieNeuAudioDecoder
import com.example.audio.vieneu.VieNeuPhonemizer
import com.example.audio.vieneu.VieNeuTextNormalizer
import com.example.audio.vieneu.VieNeuVoiceCloner
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.ui.components.VieNeuVoiceFilter
import com.example.ui.components.filterVieNeuVoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VieNeuNanoUnitTest {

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
        val partialMultibyteIds = setOf(332, 365, 369, 371, 387, 394, 398, 402, 404, 405)
        val badIds = ids.filter { id ->
            id == 43 || id in 171..299 || id in partialMultibyteIds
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
    fun testNormalizerHandlesNumbersDatesBrandsUnits() {
        val sample = "Giá hôm nay là 4.200,5 điểm lúc 14:30 ngày 05/04/2026 tại TP.HCM, thanh toán qua ZaloPay hết 500k."
        val norm = VieNeuTextNormalizer.normalize(sample)

        assertTrue("Expected Vietnamese number reading, got: $norm", norm.contains("bốn nghìn hai trăm phẩy năm"))
        assertTrue("Expected time reading, got: $norm", norm.contains("mười bốn giờ ba mươi phút"))
        assertTrue("Expected date reading, got: $norm", norm.contains("ngày mùng năm tháng tư năm hai nghìn không trăm hai mươi sáu"))
        assertTrue("Expected TP.HCM expansion, got: $norm", norm.contains("thành phố hồ chí minh"))
        assertTrue("Expected ZaloPay brand rule, got: $norm", norm.contains("da lô pay"))
        assertTrue("Expected 500k currency rule, got: $norm", norm.contains("năm trăm nghìn"))
    }

    @Test
    fun testNormalizerChunkTextRespectsMaxChars() {
        val longText = "Đêm trăng trên đồi gió lộng, ánh bạc trải dài qua những rặng thông cổ thụ, " +
            "tiếng chuông chùa ngân vang từ phía thung lũng xa xăm khiến lòng người lắng lại. " +
            "Chương IV bắt đầu bằng cuộc gặp gỡ bất ngờ giữa hai người bạn cũ sau 10 năm xa cách."
        val normalized = VieNeuTextNormalizer.normalize(longText)
        val chunks = VieNeuTextNormalizer.chunkTextForNano(normalized, maxChars = 140)
        assertTrue("Expected multiple chunks", chunks.size >= 2)
        assertTrue("Every chunk must be <= 140 chars: $chunks", chunks.all { it.length <= 140 })
    }

    @Test
    fun testPhonemizerMatchesSeaG2pTonesAndTurboTokenizer() {
        val tokenizer = loadTurboTokenizer()

        // Verify all 6 Vietnamese tones match exact `sea-g2p` symbols
        assertEquals("mˈaː", VieNeuPhonemizer.phonemizeWord("ma"))
        assertEquals("mˌaː2", VieNeuPhonemizer.phonemizeWord("mà"))
        assertEquals("lˌaː2", VieNeuPhonemizer.phonemizeWord("là"))
        assertEquals("mˈaːɜ", VieNeuPhonemizer.phonemizeWord("má"))
        assertEquals("mˈaː4", VieNeuPhonemizer.phonemizeWord("mả"))
        assertEquals("mˈaː5", VieNeuPhonemizer.phonemizeWord("mã"))
        assertEquals("mˈaː6", VieNeuPhonemizer.phonemizeWord("mạ"))

        // Verify key verified sea-g2p words
        assertEquals("zˈaːɜ", VieNeuPhonemizer.phonemizeWord("giá"))
        assertEquals("bˈoɜn", VieNeuPhonemizer.phonemizeWord("bốn"))
        assertEquals("ŋˈi2n", VieNeuPhonemizer.phonemizeWord("nghìn"))
        assertEquals("ɗˈiɛ4m", VieNeuPhonemizer.phonemizeWord("điểm"))
        assertEquals("mˌo6t̪", VieNeuPhonemizer.phonemizeWord("một"))
        assertEquals("zˈi6c", VieNeuPhonemizer.phonemizeWord("dịch"))
        assertEquals("t̪ˌy2", VieNeuPhonemizer.phonemizeWord("từ"))
        assertEquals("mˈyə2j", VieNeuPhonemizer.phonemizeWord("mười"))
        assertEquals("xwˈi4w", VieNeuPhonemizer.phonemizeWord("khuỷu"))

        // Verify full sentence phonemization encodes cleanly in Turbo tokenizer.json (0 UNK, 0 raw bytes)
        val sentence = VieNeuTextNormalizer.normalize(
            "Xin chào, đây là giọng đọc sách VieNeu v3 Turbo. Hôm nay trời đẹp 25°C, tốc độ 50 km/h!"
        )
        val ipa = VieNeuPhonemizer.phonemize(sentence, emotionTags = emptyMap())
        assertTrue("IPA output must not be blank", ipa.isNotBlank())
        assertCleanTurboEncoding("full Vietnamese sentence", ipa, tokenizer)
        assertTrue("Encoded sequence should have meaningful length", tokenizer.encode(ipa).size > 20)
    }

    @Test
    fun testFinalCodaSeparationAndRoundedUWithNfcAndNfd() {
        val tokenizer = loadTurboTokenizer()

        // 1. Dedicated VieNeuAntiLispLibrary fixes ONLY "cách" (kˈaːɜc) and "sách" (sˈaːɜc)
        //    with open Vietnamese /aː/ + sắc /ɜ/ + palatal /c/ (crisp s / k + -ách),
        //    while ALL other -ch / -nh / -ng words remain 100% untouched!
        assertEquals("kˈaːɜc", VieNeuPhonemizer.phonemizeWord("cách"))
        assertEquals("sˈaːɜc", VieNeuPhonemizer.phonemizeWord("sách"))
        assertEquals("kˈaːɜc", com.example.audio.vieneu.VieNeuAntiLispLibrary.lookupIpa("CÁCH"))
        assertEquals("sˈaːɜc", com.example.audio.vieneu.VieNeuAntiLispLibrary.lookupIpa("Sách"))
        assertEquals(null, com.example.audio.vieneu.VieNeuAntiLispLibrary.lookupIpa("sạch"))
        assertEquals(null, com.example.audio.vieneu.VieNeuAntiLispLibrary.lookupIpa("anh"))
        assertEquals(null, com.example.audio.vieneu.VieNeuAntiLispLibrary.lookupIpa("động"))

        // Other -ch / -nh / -ng words stay completely unchanged
        assertEquals("xˈɛɜc", VieNeuPhonemizer.phonemizeWord("khách"))
        assertEquals("sˈɛ6c", VieNeuPhonemizer.phonemizeWord("sạch"))
        assertEquals("bˈɛ6c", VieNeuPhonemizer.phonemizeWord("bạch"))
        assertEquals("hwˈɛ6c", VieNeuPhonemizer.phonemizeWord("hoạch"))
        assertEquals("tˈiɜc", VieNeuPhonemizer.phonemizeWord("thích"))
        assertEquals("ˈeɜc", VieNeuPhonemizer.phonemizeWord("ếch"))
        assertEquals("lˈe6c", VieNeuPhonemizer.phonemizeWord("lệch"))
        assertEquals("ˈɛɲ", VieNeuPhonemizer.phonemizeWord("anh"))
        assertEquals("ɗˈo6ŋ", VieNeuPhonemizer.phonemizeWord("động"))

        // 2. Final -t -> exact sea-g2p dental /t̪/, strictly separated from /k/
        assertEquals("hˈaɜt̪", VieNeuPhonemizer.phonemizeWord("hắt"))
        assertEquals("hˈaɜk", VieNeuPhonemizer.phonemizeWord("hắc"))
        assertEquals("hˈɛɜc", VieNeuPhonemizer.phonemizeWord("hách"))
        assertEquals("tˈə6t̪", VieNeuPhonemizer.phonemizeWord("thật"))
        assertEquals("mˈəɜt̪", VieNeuPhonemizer.phonemizeWord("mất"))
        assertEquals("hˈeɜt̪", VieNeuPhonemizer.phonemizeWord("hết"))

        // 3. Final -c -> velar /k/, and rounded /u/ before -c/-ng
        assertEquals("lˈuɜk", VieNeuPhonemizer.phonemizeWord("lúc"))
        assertEquals("tʃˈuɜk", VieNeuPhonemizer.phonemizeWord("chúc"))
        assertEquals("ɗˈuɜŋ", VieNeuPhonemizer.phonemizeWord("đúng"))
        assertEquals("hˈɔ6k", VieNeuPhonemizer.phonemizeWord("học"))
        assertEquals("bˈaːɜk", VieNeuPhonemizer.phonemizeWord("bác"))

        // 4. NFD decomposed Unicode input must normalize to NFC and yield identical IPA with 'r' -> 'z'
        val nfdSample = java.text.Normalizer.normalize(
            VieNeuPhonemizer.DIAGNOSTIC_SAMPLE_TEXT,
            java.text.Normalizer.Form.NFD
        )
        val nfcIpa = VieNeuPhonemizer.phonemize(VieNeuPhonemizer.DIAGNOSTIC_SAMPLE_TEXT, emotionTags = emptyMap())
        val nfdIpa = VieNeuPhonemizer.phonemize(nfdSample, emotionTags = emptyMap())
        assertEquals("NFC and NFD inputs must produce identical IPA", nfcIpa, nfdIpa)
        assertEquals("kˈaːɜc sˈɛ6c tˈə6t̪ zˌaː lˈuɜk ˈəm tˈɛɲ", nfcIpa)
        assertCleanTurboEncoding("diagnostic sample", nfcIpa, tokenizer)

        // 5. Precision scanner matches ONLY standalone "sách" / "cách" (never "sạch", "khách", "tách", "anh", "động")
        assertTrue(VieNeuPhonemizer.containsPrecisionSachOrCach("Anh ấy mở từng trang sách cũ."))
        assertTrue(VieNeuPhonemizer.containsPrecisionSachOrCach("Tìm ra một cách giải thích thật mạch lạc."))
        assertTrue(
            VieNeuPhonemizer.containsPrecisionSachOrCach(
                java.text.Normalizer.normalize("Đọc sách theo cách riêng", java.text.Normalizer.Form.NFD)
            )
        )
        assertFalse(VieNeuPhonemizer.containsPrecisionSachOrCach("Anh ấy dọn dẹp rất sạch sẽ và hành động rất nhanh."))
        assertFalse(VieNeuPhonemizer.containsPrecisionSachOrCach("Khách ngồi tách riêng bên hiên nhà."))

        val longAchSentence =
            "Trong phòng đọc yên tĩnh anh ấy cẩn thận mở từng trang sách cũ và tìm ra một cách giải thích thật mạch lạc cho khách nghe."
        val longAchIpa = VieNeuPhonemizer.phonemize(longAchSentence, emotionTags = emptyMap())
        assertTrue("Expected 'sách' as sˈaːɜc in long sentence, got: $longAchIpa", longAchIpa.contains("sˈaːɜc"))
        assertTrue("Expected 'cách' as kˈaːɜc in long sentence, got: $longAchIpa", longAchIpa.contains("kˈaːɜc"))
        assertCleanTurboEncoding("long -ach sentence", longAchIpa, tokenizer)

        // Long comma-less sentence containing "sách"/"cách" splits cleanly into shorter focused phrases
        // without breaking "trang sách" or "một cách"
        val plan = com.example.audio.vieneu.VietnameseSemanticPhraser.planParagraph(longAchSentence)
        assertTrue("Expected long sentence with sách/cách to split into >= 2 focused phrases", plan.phrases.size >= 2)
        assertTrue(
            "Must keep 'trang sách' intact across split: ${plan.phrases.map { it.displayText }}",
            plan.phrases.any { it.displayText.contains("trang sách") }
        )
        assertTrue(
            "Must keep 'một cách' intact across split: ${plan.phrases.map { it.displayText }}",
            plan.phrases.any { it.displayText.contains("một cách") }
        )
    }

    @Test
    fun testWordBasedChunkingPreserves30To50WordsWithoutCommaSplitting() {
        val commaRichLongSentence =
            "Buổi sáng mùa thu, khi sương còn đọng trên lá, gió nhẹ thổi qua triền đồi, " +
                "tiếng chim hót vang khắp khu rừng, làm lòng người trở nên thật thanh thản, " +
                "nhẹ nhàng và tràn đầy hy vọng mới."
        val wordCount = VieNeuTextNormalizer.countWords(commaRichLongSentence)
        assertTrue("Expected test sentence between 30 and 50 words, got $wordCount", wordCount in 30..50)

        val chunks = VieNeuTextNormalizer.chunkTextByWordsForNano(
            commaRichLongSentence,
            minWords = 30,
            maxWords = 50
        )
        assertEquals(
            "A 30-50 word sentence with commas must stay as 1 unified chunk without comma splitting, got: $chunks",
            1,
            chunks.size
        )
    }

    @Test
    fun testEmotionTagMappingPreservesNativeTurboToken() {
        val tokenizer = loadTurboTokenizer()
        val ipa = VieNeuPhonemizer.phonemize("<|emotion_1|> Xin chào các bạn.", emotionTags = emptyMap())
        assertTrue("Turbo mode must preserve native <|emotion_1|> tag, got: $ipa", ipa.contains("<|emotion_1|>"))
        val ids = tokenizer.encode(ipa)
        assertTrue("Encoded IDs should contain emotion_1 token id 9", 9 in ids)
        assertCleanTurboEncoding("emotion sentence", ipa, tokenizer)
    }

    @Test
    fun testKaldi80MelFbankProducesCmnZeroMeanFeatures() {
        // 1 second of 440 Hz + 880 Hz test tone at 16 kHz
        val sr = 16_000
        val wav = FloatArray(sr) { i ->
            (0.5 * sin(2.0 * PI * 440.0 * i / sr) + 0.25 * sin(2.0 * PI * 880.0 * i / sr)).toFloat()
        }
        val (fbank, numFrames) = VieNeuAudioDecoder.computeKaldi80MelFbank(wav)

        // snip_edges=true: 1 + (16000 - 400) / 160 = 98 frames
        assertEquals(98, numFrames)
        assertEquals(numFrames * 80, fbank.size)
        assertTrue("All fbank features must be finite", fbank.all { it.isFinite() })

        // Verify utterance CMN: mean of each mel bin across all frames must be ~0.0
        for (m in 0 until 80) {
            var sum = 0.0
            for (t in 0 until numFrames) {
                sum += fbank[t * 80 + m]
            }
            val mean = sum / numFrames
            assertTrue("Bin $m mean should be ~0 after CMN, got $mean", abs(mean) < 1e-4)
        }
    }

    @Test
    fun testWindowedSincResamplerDownsamplingAndUpsampling() {
        val sr48 = 48_000
        val wav48 = FloatArray(sr48 / 2) { i ->
            (0.7 * sin(2.0 * PI * 300.0 * i / sr48)).toFloat()
        }
        val wav16 = VieNeuAudioDecoder.resample(wav48, 48_000, 16_000)
        assertEquals(8_000, wav16.size)
        assertTrue("Resampled 16 kHz signal must remain bounded", wav16.all { it in -1f..1f })

        val wav24 = VieNeuAudioDecoder.resample(wav16, 16_000, 24_000)
        assertEquals(12_000, wav24.size)
        assertTrue("Resampled 24 kHz signal must remain bounded", wav24.all { it in -1f..1f })
    }

    @Test
    fun testPrecleanReferenceAudioTrimsSilenceCollapsesPausesAndNormalizes() {
        val sr = 16_000
        // 1.0s leading silence + 1.0s quiet speech (0.04 amp) + 1.0s long dead pause + 1.0s quiet speech + 1.0s trailing silence
        val total = sr * 5
        val raw = FloatArray(total)
        for (i in sr until sr * 2) {
            raw[i] = (0.04 * sin(2.0 * PI * 320.0 * i / sr)).toFloat() + 0.02f // with DC offset
        }
        for (i in sr * 3 until sr * 4) {
            raw[i] = (0.04 * sin(2.0 * PI * 420.0 * i / sr)).toFloat() + 0.02f
        }

        val cleaned = VieNeuAudioDecoder.precleanReferenceAudio(raw, sr)
        // Leading/trailing 2s silence + ~0.9s of internal pause should be removed -> ~2.1s-2.4s remaining
        assertTrue(
            "Expected silence & long pause trimmed (got ${cleaned.size.toFloat() / sr}s)",
            cleaned.size in (sr * 1.8f).toInt()..(sr * 2.8f).toInt()
        )
        val peak = cleaned.maxOf { abs(it) }
        assertTrue("Expected normalized loudness > 0.10, got peak=$peak", peak > 0.10f)
        assertTrue("Expected no clipping <= 0.95, got peak=$peak", peak <= 0.95f)
    }

    @Test
    fun testExtractBestSpeechWindowSkipsSparseIntro() {
        val sr = 24_000
        // 10s audio: first 4s are sparse/quiet, seconds 4..9 are continuous dense speech
        val wav = FloatArray(sr * 10)
        for (i in (sr * 0.5).toInt() until (sr * 1.0).toInt()) {
            wav[i] = (0.08 * sin(2.0 * PI * 300.0 * i / sr)).toFloat()
        }
        for (i in sr * 4 until sr * 9) {
            wav[i] = (0.25 * sin(2.0 * PI * 350.0 * i / sr)).toFloat()
        }

        val best5s = VieNeuAudioDecoder.extractBestSpeechWindow(wav, sr, windowSec = 5.0f)
        assertEquals(sr * 5, best5s.size)
        // Verify selected 5s window has high speech RMS (came from seconds 4..9, not sparse 0..5)
        var sumSq = 0.0
        for (s in best5s) sumSq += s * s
        val rms = kotlin.math.sqrt(sumSq / best5s.size)
        assertTrue("Expected dense speech window with RMS > 0.14, got $rms", rms > 0.14)
    }

    @Test
    fun testOnnxDenoiserMixedRadix1680StftIstftRoundTrip() {
        // 0.25s multi-tone signal @ 44.1 kHz
        val sr = com.example.audio.vieneu.VieNeuOnnxDenoiser.WAV_RATE
        val n = sr / 4
        val orig = FloatArray(n) { i ->
            (0.45 * sin(2.0 * PI * 220.0 * i / sr) +
                0.30 * sin(2.0 * PI * 1100.0 * i / sr) +
                0.15 * sin(2.0 * PI * 4200.0 * i / sr)).toFloat()
        }
        val padded = FloatArray(n + com.example.audio.vieneu.VieNeuOnnxDenoiser.NPAD)
        System.arraycopy(orig, 0, padded, 0, n)

        val stft = com.example.audio.vieneu.VieNeuOnnxDenoiser.stft(padded)
        assertTrue("Expected positive STFT frames", stft.frames > 10)
        assertEquals(com.example.audio.vieneu.VieNeuOnnxDenoiser.N_FREQ * stft.frames, stft.mag.size)

        val rec = com.example.audio.vieneu.VieNeuOnnxDenoiser.istft(stft.mag, stft.cos, stft.sin, stft.frames)
        assertTrue("Reconstructed length should cover original length", rec.size >= n)

        // Compare interior away from tail replicate boundary
        var maxErr = 0f
        for (i in 0 until n - 1000) {
            val err = abs(rec[i] - orig[i])
            if (err > maxErr) maxErr = err
        }
        assertTrue("STFT->iSTFT 1680-pt roundtrip error too high: $maxErr", maxErr < 1e-4f)
    }

    @Test
    fun testPuncNormMatchesPhonemizeTextRules() {
        assertEquals("Xin chào bạn.", VieNeuTextNormalizer.puncNorm("Xin chào bạn!"))
        assertEquals("Chương một.", VieNeuTextNormalizer.puncNorm("Chương một..."))
        assertEquals(
            "Hôm nay trời rất đẹp phải không?",
            VieNeuTextNormalizer.puncNorm("Hôm nay trời rất đẹp phải không?")
        )
        assertEquals(
            "Một buổi sáng yên bình trên sườn đồi.",
            VieNeuTextNormalizer.puncNorm("Một buổi sáng yên bình trên sườn đồi")
        )
    }

    @Test
    fun testTurboWaveformPostProcessingProducesCleanBounded48kHzPcm16() {
        val sr = 48_000
        // 0.2s leading silence + 0.5s 440 Hz tone + 0.2s trailing silence
        val wav = FloatArray((sr * 0.9).toInt())
        val toneStart = (sr * 0.2).toInt()
        val toneEnd = (sr * 0.7).toInt()
        for (i in toneStart until toneEnd) {
            wav[i] = (0.5 * sin(2.0 * PI * 440.0 * i / sr)).toFloat()
        }
        val pcm = com.example.audio.vieneu.VieNeuTurboOnnxEngine.postProcessTurboWavToPcm16(
            wav = wav,
            sr = sr
        )
        assertTrue("Expected non-empty 48 kHz PCM output", pcm.size > sr / 4)
        assertEquals(0, pcm.first().toInt())
        assertEquals(0, pcm.last().toInt())
        assertTrue("PCM should have active energy", pcm.maxOf { abs(it.toInt()) } > 8000)
    }

    @Test
    fun testSpectralNoiseReductionOnVsOffAndMultiWindowExtraction() {
        val sr = 16_000
        val rng = java.util.Random(42L)
        // 8s audio: steady low-frequency hum (50 Hz) + broadband white noise + voiced bursts
        val raw = FloatArray(sr * 8) { i ->
            val hum = 0.03 * sin(2.0 * PI * 50.0 * i / sr)
            val noise = (rng.nextDouble() * 2.0 - 1.0) * 0.015
            val sec = i.toDouble() / sr
            val speech = if (sec in 1.0..3.0 || sec in 4.0..7.0) {
                0.28 * sin(2.0 * PI * 280.0 * i / sr) + 0.14 * sin(2.0 * PI * 640.0 * i / sr)
            } else {
                0.0
            }
            (hum + noise + speech).toFloat()
        }

        val offResult = VieNeuAudioDecoder.precleanReferenceAudioWithStats(
            samples = raw,
            sampleRate = sr,
            enableNoiseReduction = false
        )
        val onResult = VieNeuAudioDecoder.precleanReferenceAudioWithStats(
            samples = raw,
            sampleRate = sr,
            enableNoiseReduction = true
        )

        assertEquals(0f, offResult.estimatedNoiseReductionDb, 1e-5f)
        assertTrue(
            "Expected measurable spectral noise reduction (> 1.0 dB), got ${onResult.estimatedNoiseReductionDb} dB",
            onResult.estimatedNoiseReductionDb > 1.0f
        )
        assertTrue("Denoised signal must remain finite and bounded", onResult.samples.all { it.isFinite() && it in -1f..1f })

        val w1 = VieNeuAudioDecoder.extractTopSpeechWindows(onResult.samples, sr, windowSec = 2.0f, maxWindows = 1)
        val w3 = VieNeuAudioDecoder.extractTopSpeechWindows(onResult.samples, sr, windowSec = 2.0f, maxWindows = 3)
        assertEquals(1, w1.size)
        assertTrue("Expected multi-window extraction to return >= 2 windows on 6s+ cleaned audio, got ${w3.size}", w3.size >= 2)
    }

    @Test
    fun testVieNeuVoiceLibrarySearchAndFilter() {
        val voices = listOf(
            VieNeuVoiceMeta(name = "Ái Hân", description = "Nữ · Nam · Kể chuyện trầm ấm", gender = "female", refSeconds = 5.0f, isCustom = false),
            VieNeuVoiceMeta(name = "Adam", description = "Nam · Nam · Đọc truyện tự nhiên", gender = "male", refSeconds = 5.0f, isCustom = false),
            VieNeuVoiceMeta(name = "Minh Thư", description = "Nữ · Bắc · Tin tức rõ ràng", gender = "female", refSeconds = 5.0f, isCustom = false),
            VieNeuVoiceMeta(name = "Giọng của tôi", description = "Giọng tự tạo • 16 bước • Lọc ồn", gender = "male", refSeconds = 6.5f, isCustom = true, preferredSteps = 16, denoised = true)
        )

        // Custom voices sort first in ALL
        val all = filterVieNeuVoices(voices, "", VieNeuVoiceFilter.ALL)
        assertEquals("Giọng của tôi", all.first().name)

        // Unaccented Vietnamese query matches accented name
        val byName = filterVieNeuVoices(voices, "ai han", VieNeuVoiceFilter.ALL)
        assertEquals(listOf("Ái Hân"), byName.map { it.name })

        // Filter chips
        assertEquals(listOf("Giọng của tôi"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.CUSTOM).map { it.name })
        assertEquals(listOf("Ái Hân", "Minh Thư"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.FEMALE).map { it.name })
        assertEquals(listOf("Giọng của tôi", "Adam"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.MALE).map { it.name })
        assertEquals(listOf("Minh Thư"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.NORTH).map { it.name })
        assertEquals(listOf("Ái Hân", "Adam"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.SOUTH).map { it.name })
        assertEquals(listOf("Ái Hân", "Adam"), filterVieNeuVoices(voices, "", VieNeuVoiceFilter.STORY).map { it.name })
    }

    @Test
    fun testPronunciationWindowPriorityAndLowRamLookahead() {
        val bookRules = listOf(
            PronunciationRule(
                id = "b1",
                sourceText = "TP.HCM",
                spokenText = "Sài Gòn",
                scope = PronunciationScope.THIS_BOOK,
                bookId = "book_1"
            ),
            PronunciationRule(
                id = "b2",
                sourceText = "[chú thích]",
                spokenText = "",
                scope = PronunciationScope.THIS_BOOK,
                bookId = "book_1"
            )
        )
        val globalRules = listOf(
            PronunciationRule(
                id = "g1",
                sourceText = "TP.HCM",
                spokenText = "thành phố Hồ Chí Minh",
                scope = PronunciationScope.ALL_BOOKS
            ),
            PronunciationRule(
                id = "g2",
                sourceText = "n ày",
                spokenText = "này",
                scope = PronunciationScope.ALL_BOOKS
            ),
            PronunciationRule(
                id = "g3",
                sourceText = "hã y",
                spokenText = "hãy",
                scope = PronunciationScope.ALL_BOOKS
            ),
            PronunciationRule(
                id = "g4",
                sourceText = "ha y",
                spokenText = "hay",
                scope = PronunciationScope.ALL_BOOKS
            )
        )

        val window = SentencePronunciationWindow(bookRules = bookRules, globalRules = globalRules)

        // 1. THIS_BOOK ưu tiên hơn ALL_BOOKS, giữ nguyên dấu câu, bỏ qua từ có spokenText trống
        assertEquals(
            "Chuyến đi Sài Gòn, hôm này thật hay.",
            window.applyToSentence("Chuyến đi tp.hcm [chú thích], hôm N ày thật ha y.")
        )

        // 2. Khớp trọn từ không phân biệt hoa thường (không làm hỏng từ chứa chuỗi con)
        assertEquals(
            "hãy đọc thật hay nhưng không đổi ăn ày hay thay thế.",
            window.applyToSentence("HÃ Y đọc thật ha y nhưng không đổi ăn ày hay thay thế.")
        )

        // 3. Cửa sổ đệm trượt tối đa 2 câu phía trước & giải phóng ngay câu cũ khỏi RAM
        val sentences = listOf(
            "Câu 1 ở TP.HCM.",
            "Câu 2 hôm n ày.",
            "Câu 3 thật ha y.",
            "Câu 4 hã y nghe.",
            "Câu 5 kết thúc."
        )
        assertEquals("Câu 1 ở Sài Gòn.", window.consumeWithLookahead(0, sentences, 0))
        assertTrue("Lookahead buffer must hold at most 2 sentences", window.bufferedSentenceCount <= 2)
        assertEquals("Câu 2 hôm này.", window.consumeWithLookahead(0, sentences, 1))
        assertTrue("Lookahead buffer must hold at most 2 sentences", window.bufferedSentenceCount <= 2)
        assertEquals("Câu 5 kết thúc.", window.consumeWithLookahead(0, sentences, 4))
        assertEquals("No upcoming sentences left at tail", 0, window.bufferedSentenceCount)

        window.clear()
        assertEquals(0, window.bufferedSentenceCount)
    }

    @Test
    fun testNaturalSentenceSplittingPreservesWholeSentencesAndAvoidsFakeCommas() {
        // 1. Câu 22 từ chứa đầy đủ từ nối ("nhưng", "mà", "nên", "thì", "và") -> KHÔNG được băm nhỏ hay chèn phẩy giả
        val mediumSentence =
            "Trời hôm nay có mưa nhỏ nhưng không khí vẫn mát mẻ mà lại dễ chịu nên mọi người thì đi dạo và trò chuyện."
        val mediumChunks = VieNeuTextNormalizer.splitIntoNaturalSentences(mediumSentence)
        assertEquals(
            "Câu <= 30 từ có từ nối phải giữ nguyên 1 câu trọn vẹn: $mediumChunks",
            1,
            mediumChunks.size
        )
        assertEquals(mediumSentence, mediumChunks.first().text)

        // 2. Đoạn nhiều câu kết thúc bằng . ? ! ... và xuống dòng -> tách đúng theo ranh giới câu tự nhiên
        val paragraph = "Anh ấy dừng lại... Có thật không?\nQuá tuyệt vời! Giá 3.14 tại TP.HCM rất ổn."
        val sentences = VieNeuTextNormalizer.splitParagraphIntoNaturalSentences(paragraph)
        assertEquals(4, sentences.size)
        assertEquals("Anh ấy dừng lại...", sentences[0])
        assertEquals("Có thật không?", sentences[1])
        assertEquals("Quá tuyệt vời!", sentences[2])
        assertEquals("Giá 3.14 tại TP.HCM rất ổn.", sentences[3])

        // 3. Câu siêu dài > 30 từ có dấu phẩy tự nhiên -> chỉ tách tại dấu phẩy sẵn có, không chèn thêm phẩy giả
        val overlongSentence =
            "Trong khu vườn cổ tích nằm bên sườn đồi ngập tràn ánh nắng ban mai, " +
                "những bông hoa dại rung rinh trong làn gió nhẹ mang theo hương thơm dịu mát, " +
                "tiếng suối róc rách chảy qua khe đá rêu phong tạo nên một bản nhạc thiên nhiên êm đềm."
        assertTrue(VieNeuTextNormalizer.countWords(overlongSentence) > 30)
        val splitOverlong = VieNeuTextNormalizer.splitIntoNaturalSentences(overlongSentence, maxWords = 30)
        assertTrue("Expected overlong >30-word sentence to split at natural commas", splitOverlong.size >= 2)
        assertTrue(
            "Each piece should stay <= 30 words: $splitOverlong",
            splitOverlong.all { VieNeuTextNormalizer.countWords(it.text) <= 30 }
        )
    }

    @Test
    fun testVietnameseRAndRepeatedSyllableMispronunciationFixesAndFullOnsetSweep() {
        val tokenizer = loadTurboTokenizer()

        // 1. Regression for "âm thanh rì rào" / "âm thanh rò rào" ('r' -> 'z', zero untrained 'ʐ')
        val riRaoIpa = VieNeuPhonemizer.phonemize("âm thanh rì rào", emotionTags = emptyMap())
        assertEquals("ˈəm tˈɛɲ zˈi2 zˈaː2w", riRaoIpa)
        assertTrue("Must not emit untrained ʐ in Turbo IPA: $riRaoIpa", !riRaoIpa.contains('ʐ'))
        assertCleanTurboEncoding("âm thanh rì rào", riRaoIpa, tokenizer)

        val roRaoIpa = VieNeuPhonemizer.phonemize("âm thanh rò rào", emotionTags = emptyMap())
        assertEquals("ˈəm tˈɛɲ zˈɔ2 zˈaː2w", roRaoIpa)
        assertCleanTurboEncoding("âm thanh rò rào", roRaoIpa, tokenizer)

        // 2. Regression for "tí tách tí tách"
        val tiTachIpa = VieNeuPhonemizer.phonemize("tí tách tí tách", emotionTags = emptyMap())
        assertEquals("t̪ˈiɜ t̪ˈɛɜc t̪ˈiɜ t̪ˈɛɜc", tiTachIpa)
        assertCleanTurboEncoding("tí tách tí tách", tiTachIpa, tokenizer)

        // 3. Full sweep across every Vietnamese onset, rhyme, coda, and all 6 tones -> zero UNK/raw bytes
        val fullVietnameseSweep = listOf(
            "ba cà cha da đa ga ghe gia ha ka kha la ma na nga nghe nha pa pha qua ra sa ta tha tra va xa.",
            "rì rào róc rách rung rinh rực rỡ rạng ngời rừng rậm.",
            "tâm tăm tám tạch tách tích ếch lệch hắt hắc hách thật mất hết lúc chúc đúng học bác.",
            "tiêu yêu tươi hươu cuối ngoái xoay ngoáo ngoéo khuya khuỷu xoong boong.",
            "ma mà má mả mã mạ."
        )
        for (line in fullVietnameseSweep) {
            val ipa = VieNeuPhonemizer.phonemize(line, emotionTags = emptyMap())
            assertTrue("IPA must not be blank for '$line'", ipa.isNotBlank())
            assertCleanTurboEncoding("sweep '$line'", ipa, tokenizer)
        }
    }

    @Test
    fun testTurboOnlyEngineMigrationCalmerSamplingAndShortChunkMerging() {
        // 1. Nano removed: only SYSTEM_TTS and VIENEU_TURBO remain, legacy "vieneu_nano" migrates to VIENEU_TURBO
        assertEquals(2, com.example.data.TtsEngineType.entries.size)
        assertEquals(
            com.example.data.TtsEngineType.VIENEU_TURBO,
            com.example.data.TtsEngineType.fromKey("vieneu_nano")
        )
        assertEquals(
            com.example.data.TtsEngineType.VIENEU_TURBO,
            com.example.data.TtsEngineType.fromKey("vieneu_turbo")
        )
        assertEquals(
            com.example.data.TtsEngineType.SYSTEM_TTS,
            com.example.data.TtsEngineType.fromKey("system")
        )

        // 2. Calmer Turbo AR sampling defaults prevent repeated-syllable drift ("tí tách tí tách")
        assertEquals(0.65f, com.example.audio.vieneu.VieNeuTurboOnnxEngine.DEFAULT_TEMPERATURE, 1e-5f)
        assertEquals(20, com.example.audio.vieneu.VieNeuTurboOnnxEngine.DEFAULT_TOP_K)
        assertEquals(0.92f, com.example.audio.vieneu.VieNeuTurboOnnxEngine.DEFAULT_TOP_P, 1e-5f)
        assertEquals(1.12f, com.example.audio.vieneu.VieNeuTurboOnnxEngine.DEFAULT_REPETITION_PENALTY, 1e-5f)
        assertEquals(32, com.example.audio.vieneu.VieNeuTurboOnnxEngine.DEFAULT_REP_WINDOW)

        // 3. Short-sentence merging prevents fragile <20-char standalone chunks like "Tí tách tí tách."
        val shortParagraph = listOf(
            "Tí tách tí tách.",
            "Mưa rơi nhẹ bên hiên nhà tạo âm thanh rì rào suốt đêm."
        )
        val merged = com.example.audio.vieneu.VieNeuNanoStreamPlayer.mergeShortParagraphSentences(
            rawSentences = shortParagraph,
            resolvedSentences = shortParagraph.mapIndexed { idx, s -> idx to s }
        )
        assertEquals("Short sentence (<20 chars) should merge with next sentence", 1, merged.size)
        assertTrue(merged[0].spokenText.contains("Tí tách tí tách."))
        assertTrue(merged[0].spokenText.contains("âm thanh rì rào"))

        // Normal-length sentences stay independent
        val normalParagraph = listOf(
            "Ngoài đồi gió đang thổi rất mạnh qua từng tán thông xanh.",
            "Bên trong căn nhà gỗ ánh đèn vàng vẫn tỏa sáng dịu nhẹ."
        )
        val keptSeparate = com.example.audio.vieneu.VieNeuNanoStreamPlayer.mergeShortParagraphSentences(
            rawSentences = normalParagraph,
            resolvedSentences = normalParagraph.mapIndexed { idx, s -> idx to s }
        )
        assertEquals(2, keptSeparate.size)

        // 4. Turbo model manifest includes 9 core + 3 clone artifacts and helper formatting
        assertEquals(9, com.example.audio.vieneu.VieNeuTurboModelManager.CORE_ARTIFACTS.size)
        assertEquals(3, com.example.audio.vieneu.VieNeuTurboModelManager.CLONE_ARTIFACTS.size)
        assertEquals("denoiser.onnx", com.example.audio.vieneu.VieNeuTurboModelManager.FILE_DENOISER)
        assertEquals("1.0 MB", com.example.audio.vieneu.VieNeuTurboModelManager.formatBytes(1024L * 1024L))
    }

    @Test
    fun testFrontedAdjunctProsodyPhrasingAndCompoundProtection() {
        val tokenizer = loadTurboTokenizer()

        // 1. "Ngoài đồi gió đang trở lạnh." -> ngắt tự nhiên sau "đồi" ("Ngoài đồi, gió đang trở lạnh.")
        val ipa1 = VieNeuPhonemizer.phonemize("Ngoài đồi gió đang trở lạnh.", emotionTags = emptyMap())
        assertEquals("ŋwˌaː2j ɗˈo2j, zˈɔɜ ɗˌaːŋ tʃˈəː4 lˈɛ6ɲ.", ipa1)
        assertCleanTurboEncoding("fronted adjunct 1", ipa1, tokenizer)

        // 2. Danh từ địa điểm 2 tiếng ("bờ sông") được giữ trọn trước khi ngắt sang Chủ ngữ "gió đang..."
        val ipa2 = VieNeuPhonemizer.phonemize("Trên bờ sông gió đang thổi mạnh.", emotionTags = emptyMap())
        assertTrue("Pause should fall after 'bờ sông', got: $ipa2", ipa2.contains("sˈoŋ, zˈɔɜ ɗˌaːŋ"))
        assertCleanTurboEncoding("fronted adjunct 2", ipa2, tokenizer)

        // 3. Không bao giờ tách đôi danh từ ghép "phòng khách" khi "đang" đứng ngay sau nó
        val ipa3 = VieNeuPhonemizer.phonemize("Trong phòng khách đang có người.", emotionTags = emptyMap())
        assertTrue("Must not split 'phòng khách', got: $ipa3", !ipa3.contains(","))
        assertCleanTurboEncoding("compound protection", ipa3, tokenizer)

        // 4. Các câu thông thường và câu chứa "hắt ra ngoài sân đá" / "tạo âm thanh rì rào" / "ngày hôm qua" -> 0 unk
        val samples = listOf(
            "Hắt ra ngoài sân đá.",
            "Tạo âm thanh rì rào.",
            "Ngày hôm qua trời đẹp và mát mẻ."
        )
        for (s in samples) {
            val ipa = VieNeuPhonemizer.phonemize(s, emotionTags = emptyMap())
            assertCleanTurboEncoding(s, ipa, tokenizer)
        }
        val hatIpa = VieNeuPhonemizer.phonemize("Hắt ra ngoài sân đá.", emotionTags = emptyMap())
        assertTrue("Expected dental final -t (hˈaɜt̪) for 'hắt', got: $hatIpa", hatIpa.startsWith("hˈaɜt̪ "))
    }

    @Test
    fun testTurboNpyParserAndHeadsNpzLoaderSupportFloat32AndFloat16() {
        fun buildNpyFloat32(values: FloatArray, shape: String): ByteArray {
            val headerDict = "{'descr': '<f4', 'fortran_order': False, 'shape': $shape, }"
            val preamble = 10
            val padLen = (16 - ((preamble + headerDict.length + 1) % 16)) % 16
            val fullHeader = headerDict + " ".repeat(padLen) + "\n"
            val headerBytes = fullHeader.toByteArray(Charsets.US_ASCII)
            val bb = java.nio.ByteBuffer.allocate(preamble + headerBytes.size + values.size * 4)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            bb.put(0x93.toByte())
            bb.put("NUMPY".toByteArray(Charsets.US_ASCII))
            bb.put(1.toByte())
            bb.put(0.toByte())
            bb.putShort(headerBytes.size.toShort())
            bb.put(headerBytes)
            for (v in values) bb.putFloat(v)
            return bb.array()
        }

        fun buildNpyFloat16(halfBits: ShortArray, shape: String): ByteArray {
            val headerDict = "{'descr': '<f2', 'fortran_order': False, 'shape': $shape, }"
            val preamble = 10
            val padLen = (16 - ((preamble + headerDict.length + 1) % 16)) % 16
            val fullHeader = headerDict + " ".repeat(padLen) + "\n"
            val headerBytes = fullHeader.toByteArray(Charsets.US_ASCII)
            val bb = java.nio.ByteBuffer.allocate(preamble + headerBytes.size + halfBits.size * 2)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            bb.put(0x93.toByte())
            bb.put("NUMPY".toByteArray(Charsets.US_ASCII))
            bb.put(1.toByte())
            bb.put(0.toByte())
            bb.putShort(headerBytes.size.toShort())
            bb.put(headerBytes)
            for (h in halfBits) bb.putShort(h)
            return bb.array()
        }

        // IEEE-754 float16: 0x3C00 = 1.0, 0xC000 = -2.0, 0x3800 = 0.5, 0x0000 = 0.0
        val f16Bytes = buildNpyFloat16(shortArrayOf(0x3C00, 0xC000.toShort(), 0x3800, 0x0000), "(2, 2)")
        val parsedF16 = com.example.audio.vieneu.VieNeuTurboOnnxEngine.parseNpyArray(f16Bytes)
        assertTrue("Expected float16 NPY to parse cleanly", parsedF16 != null)
        assertEquals(listOf(2, 2), parsedF16!!.shape.toList())
        assertEquals(1.0f, parsedF16.data[0], 1e-4f)
        assertEquals(-2.0f, parsedF16.data[1], 1e-4f)
        assertEquals(0.5f, parsedF16.data[2], 1e-4f)
        assertEquals(0.0f, parsedF16.data[3], 1e-4f)

        // Synthetic vieneu_v3_heads.npz (tiny dimensions H=4, Vt=8, nVq=2, Va=6, spkDim=3)
        val cfg = com.example.audio.vieneu.VieNeuTurboOnnxEngine.Config(
            nVq = 2,
            hiddenSize = 4,
            numHiddenLayers = 1,
            localNumHiddenLayers = 1,
            localNumAttentionHeads = 2,
            audioPadTokenId = 5,
            textPromptStartTokenId = 3,
            textPromptEndTokenId = 4,
            speechGenerationStartTokenId = 5,
            speechGenerationEndTokenId = 6,
            audioRefSlotTokenId = 7,
            textVocabSize = 8,
            defaultStyleTokenId = 2,
            useSpeakerEmbedding = true,
            speakerEmbeddingDim = 3,
            sampleRate = 48_000
        )
        val tempNpz = File.createTempFile("vieneu_turbo_heads_", ".npz")
        try {
            java.util.zip.ZipOutputStream(tempNpz.outputStream()).use { zos ->
                fun putEntry(name: String, data: ByteArray) {
                    zos.putNextEntry(java.util.zip.ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
                putEntry("text_emb.npy", buildNpyFloat32(FloatArray(8 * 4) { it * 0.1f }, "(8, 4)"))
                putEntry("audio_emb.npy", buildNpyFloat32(FloatArray(2 * 6 * 4) { it * 0.05f }, "(2, 6, 4)"))
                // xvec_w [4, 3], xvec_b [4], xvec_ln_w [4], xvec_ln_b [4], xvec_ln_eps [1]
                putEntry("xvec_w.npy", buildNpyFloat32(floatArrayOf(1f, 0f, 0f, 0f, 2f, 0f, 0f, 0f, 3f, 1f, 1f, 1f), "(4, 3)"))
                putEntry("xvec_b.npy", buildNpyFloat32(floatArrayOf(0f, 0f, 0f, 0f), "(4,)"))
                putEntry("xvec_ln_w.npy", buildNpyFloat32(floatArrayOf(1f, 1f, 1f, 1f), "(4,)"))
                putEntry("xvec_ln_b.npy", buildNpyFloat32(floatArrayOf(0f, 0f, 0f, 0f), "(4,)"))
                putEntry("xvec_ln_eps.npy", buildNpyFloat32(floatArrayOf(1e-5f), "(1,)"))
            }

            val heads = com.example.audio.vieneu.VieNeuTurboOnnxEngine.loadHeadsFromNpz(tempNpz, cfg)
            assertTrue("Expected vieneu_v3_heads.npz to load cleanly", heads != null)
            assertEquals(8, heads!!.textVocab)
            assertEquals(2, heads.audioEmb.size)
            assertEquals(6, heads.audioVocab)
            assertEquals(3, heads.speakerDim)

            // Verify computeSpeakerAnchor matches linear + LayerNorm: spk = [1, 1, 1] -> raw = [1, 2, 3, 3]
            val anchor = com.example.audio.vieneu.VieNeuTurboOnnxEngine.computeSpeakerAnchor(
                speakerEmb = floatArrayOf(1f, 1f, 1f),
                cfg = cfg,
                w = heads
            )
            assertTrue("Expected non-null speaker anchor", anchor != null)
            assertEquals(4, anchor!!.size)
            // LayerNorm output with unit gamma and zero beta must have mean ~0 and unit variance
            val mean = anchor.average()
            assertTrue("Anchor mean should be ~0, got $mean", abs(mean) < 1e-4)
            assertTrue("Anchor[2] should equal Anchor[3] since raw=[1,2,3,3]", abs(anchor[2] - anchor[3]) < 1e-5f)
            assertTrue("Anchor must be monotonically ordered: ${anchor.toList()}", anchor[0] < anchor[1] && anchor[1] < anchor[2])
        } finally {
            tempNpz.delete()
        }
    }

    @Test
    fun testTurboSamplingRepetitionHistoryFrameCapBabbleAndWsola() {
        // 1. RepetitionHistory sliding window eviction
        val hist = com.example.audio.vieneu.VieNeuTurboOnnxEngine.RepetitionHistory(nChannels = 2, window = 3)
        hist.add(0, 10)
        hist.add(0, 20)
        hist.add(0, 10)
        assertEquals(setOf(10, 20), hist.seenKeys(0))
        hist.add(0, 30) // evicts oldest 10, one 10 still remains
        assertEquals(setOf(10, 20, 30), hist.seenKeys(0))
        hist.add(0, 40) // evicts 20
        assertEquals(setOf(10, 30, 40), hist.seenKeys(0))

        // 2. sampleLogits greedy + repetition penalty shifts argmax
        val logits1 = floatArrayOf(1.0f, 2.2f, 2.0f, 0.5f)
        val greedy = com.example.audio.vieneu.VieNeuTurboOnnxEngine.sampleLogits(
            logits = logits1.copyOf(),
            vocabSize = 4,
            temperature = 0f,
            topK = 4,
            topP = 1f,
            repPen = 1.0f,
            prev = null,
            rng = java.util.Random(7L)
        )
        assertEquals(1, greedy)
        val penalized = com.example.audio.vieneu.VieNeuTurboOnnxEngine.sampleLogits(
            logits = logits1.copyOf(),
            vocabSize = 4,
            temperature = 0f,
            topK = 4,
            topP = 1f,
            repPen = 1.5f,
            prev = setOf(1),
            rng = java.util.Random(7L)
        )
        assertEquals("Penalizing token 1 (2.2/1.5=1.46) should let token 2 (2.0) win", 2, penalized)

        // 3. stripEncoderPadFrame strips trailing pad row (code0 == 455)
        val nVq = 16
        val codesWithPad = IntArray(3 * nVq) { idx -> idx % 100 }
        codesWithPad[2 * nVq] = com.example.audio.vieneu.VieNeuTurboVoiceRepository.ENCODER_PAD_CODE
        val (stripped, keptFrames) = com.example.audio.vieneu.VieNeuTurboVoiceRepository.stripEncoderPadFrame(codesWithPad, 3, nVq)
        assertEquals(2, keptFrames)
        assertEquals(2 * nVq, stripped.size)

        // 4. padToCodecFrame aligns to 3840 samples at 48 kHz
        val padded48k = com.example.audio.vieneu.VieNeuTurboOnnxEngine.padToCodecFrame(FloatArray(4000), 48_000)
        assertEquals(7680, padded48k.size)

        // 5. syllableCount, maxExpectedFrames & babbleSuspect match core_utils.py
        val oneWordIpa = VieNeuPhonemizer.phonemize("chào")
        assertEquals(1, com.example.audio.vieneu.VieNeuTurboOnnxEngine.syllableCount(oneWordIpa))
        val cap1 = com.example.audio.vieneu.VieNeuTurboOnnxEngine.maxExpectedFrames(oneWordIpa)
        assertEquals(13, cap1)

        val sr = 48_000
        val twoBurstWav = FloatArray(sr)
        for (i in (sr * 0.05).toInt() until (sr * 0.25).toInt()) {
            twoBurstWav[i] = (0.4 * sin(2.0 * PI * 300.0 * i / sr)).toFloat()
        }
        for (i in (sr * 0.50).toInt() until (sr * 0.75).toInt()) {
            twoBurstWav[i] = (0.4 * sin(2.0 * PI * 300.0 * i / sr)).toFloat()
        }
        val babbleRes = com.example.audio.vieneu.VieNeuTurboOnnxEngine.babbleSuspect(
            wav = twoBurstWav,
            sr = sr,
            phonemes = oneWordIpa,
            capFrames = cap1,
            nFrames = 10
        )
        assertTrue("2 bursts for 1-syllable word should flag babbleSuspect", babbleRes.suspect)
        assertEquals(2, babbleRes.bursts)

        // 6. WSOLA time-scale at 48 kHz (1.25x faster -> ~0.8x length, 0.80x slower -> ~1.25x length)
        val tone48k = FloatArray(sr) { i -> (0.5 * sin(2.0 * PI * 260.0 * i / sr)).toFloat() }
        val faster = com.example.audio.vieneu.VieNeuTurboOnnxEngine.timeScaleWsola(tone48k, speed = 1.25f, sr = sr)
        val slower = com.example.audio.vieneu.VieNeuTurboOnnxEngine.timeScaleWsola(tone48k, speed = 0.80f, sr = sr)
        assertTrue("1.25x WSOLA should shorten 1.0s audio to ~0.72..0.88s, got ${faster.size.toFloat() / sr}s", faster.size in (sr * 0.72f).toInt()..(sr * 0.88f).toInt())
        assertTrue("0.80x WSOLA should lengthen 1.0s audio to ~1.12..1.35s, got ${slower.size.toFloat() / sr}s", slower.size in (sr * 1.12f).toInt()..(sr * 1.35f).toInt())

        // 7. 48 kHz PCM16 post-processing removes DC, limits peak <= 0.95, and fades edges to 0
        val pcm48 = com.example.audio.vieneu.VieNeuTurboOnnxEngine.postProcessTurboWavToPcm16(
            wav = FloatArray(sr / 2) { i -> (0.18 + 1.3 * sin(2.0 * PI * 440.0 * i / sr)).toFloat() },
            sr = sr
        )
        assertEquals(0, pcm48.first().toInt())
        assertEquals(0, pcm48.last().toInt())
        val maxAbs48 = pcm48.maxOf { abs(it.toInt()) }
        assertTrue("Peak must be capped <= 0.95 (~31130), got $maxAbs48", maxAbs48 <= 31160)

        // 8. Verify Turbo artifact manifest completeness (9 core + 3 lazy clone)
        assertEquals(9, com.example.audio.vieneu.VieNeuTurboModelManager.CORE_ARTIFACTS.size)
        assertEquals(3, com.example.audio.vieneu.VieNeuTurboModelManager.CLONE_ARTIFACTS.size)
    }

    @Test
    fun testBundledTurboConfigTokenizerAndVoicesAssets() {
        fun locateAsset(relPath: String): File = listOf(
            File("src/main/assets/$relPath"),
            File("app/src/main/assets/$relPath")
        ).firstOrNull { it.exists() } ?: error("Could not locate assets/$relPath")

        // 1. Verify official onnx_update/config.json fields
        val cfgText = locateAsset("vieneu_turbo/config.json").readText(Charsets.UTF_8)
        assertTrue(cfgText.contains("\"use_speaker_embedding\": true"))
        assertTrue(cfgText.contains("\"n_vq\": 16"))
        assertTrue(cfgText.contains("\"hidden_size\": 768"))
        assertTrue(cfgText.contains("\"num_hidden_layers\": 12"))
        assertTrue(cfgText.contains("\"local_num_hidden_layers\": 1"))
        assertTrue(cfgText.contains("\"default_style_token_id\": 16"))
        assertTrue(cfgText.contains("\"text_vocab_size\": 419"))
        assertTrue(cfgText.contains("\"audio_sample_rate\": 48000"))

        // 2. Verify bundled voices_v3_turbo.json contains default Hải Đăng, alias array, and 25 presets
        val voicesText = locateAsset("vieneu_turbo/voices_v3_turbo.json").readText(Charsets.UTF_8)
        assertTrue(voicesText.contains("\"default_voice\": \"Hải Đăng\""))
        assertTrue(voicesText.contains("\"aliases\": [\"Minh Quân Pro\", \"Minh Quân\"]"))
        val spkEmbMatches = Regex("\"speaker_emb\"\\s*:\\s*\\[").findAll(voicesText).count()
        assertEquals("Expected 25 curated Turbo voices with speaker_emb", 25, spkEmbMatches)

        // 3. Parse bundled tokenizer.json and run real 4-stage Byte-Level BPE tokenizer
        val tokText = locateAsset("vieneu_turbo/tokenizer.json").readText(Charsets.UTF_8)
        val vocabStart = tokText.indexOf("\"vocab\"")
        val vocabOpen = tokText.indexOf('{', vocabStart)
        val mergesStart = tokText.indexOf("\"merges\"", vocabOpen)
        val vocabBlock = tokText.substring(vocabOpen + 1, mergesStart)
        val vocabMap = LinkedHashMap<String, Int>()
        val entryRegex = Regex("\"((?:\\\\.|[^\"])*)\"\\s*:\\s*(\\d+)")
        for (m in entryRegex.findAll(vocabBlock)) {
            vocabMap[unescapeJsonString(m.groupValues[1])] = m.groupValues[2].toInt()
        }
        assertEquals("Turbo BPE vocab must have 419 entries", 419, vocabMap.size)
        val unkId = vocabMap["<|unk|>"] ?: 43
        assertEquals(43, unkId)

        val mergesBlock = tokText.substring(mergesStart)
        val mergeRanks = LinkedHashMap<Pair<String, String>, Int>()
        val mergePairRegex = Regex("\\[\\s*\"((?:\\\\.|[^\"])*)\"\\s*,\\s*\"((?:\\\\.|[^\"])*)\"\\s*\\]")
        var rank = 0
        for (m in mergePairRegex.findAll(mergesBlock)) {
            val left = unescapeJsonString(m.groupValues[1])
            val right = unescapeJsonString(m.groupValues[2])
            mergeRanks[left to right] = rank++
        }
        assertTrue("Expected non-empty BPE merges table, got ${mergeRanks.size}", mergeRanks.size > 100)

        val addedTokens = (0..7).map { i -> "<|emotion_$i|>" to (8 + i) }
        val tokenizer = com.example.audio.vieneu.VieNeuTurboTokenizer.fromTables(
            vocab = vocabMap,
            mergeRanks = mergeRanks,
            addedTokens = addedTokens,
            unkTokenId = unkId
        )

        // Emotion special token encodes directly to exact ID 9
        val emoIds = tokenizer.encode("<|emotion_1|>")
        assertEquals(listOf(9), emoIds.toList())

        // Real Vietnamese IPA (including dental coda `t̪` and fronted-adjunct pause) encodes with zero UNK
        val ipa = VieNeuPhonemizer.phonemize(
            normalizedText = "Xin chào, ngoài đồi gió đang trở lạnh và hắt ra sân.",
            emotionTags = emptyMap()
        )
        val ids = tokenizer.encode(ipa)
        assertTrue("Expected BPE encoded sequence length > 10, got ${ids.size}", ids.size > 10)
        assertTrue("All encoded BPE IDs must fall in 0..418", ids.all { it in 0 until 419 })
        assertTrue("Expected zero UNK ($unkId) tokens in IPA '$ipa', ids=${ids.toList()}", ids.none { it == unkId })
    }

    @Test
    fun testMidSentenceContinuityAndCompoundWordSplitProtection() {
        // Load bundled Vietnamese compound dictionary for JVM unit test verification
        val compoundFile = listOf(
            File("src/main/assets/vi_compounds_freq.tsv"),
            File("app/src/main/assets/vi_compounds_freq.tsv")
        ).firstOrNull { it.exists() }
        if (compoundFile != null) {
            com.example.pipeline.VietnameseCompoundDictionary.loadFromFile(compoundFile)
        }

        // 1. A continuous 24-word sentence containing "ngày hôm qua có 1 vấn đề" stays 1 unified chunk (TURBO_MAX_CHUNK_WORDS = 32)
        val continuous24 =
            "Anh ấy nói với mọi người rằng ngày hôm qua có 1 vấn đề khá nghiêm trọng xảy ra ngay tại khu vực trung tâm thành phố."
        val chunks24 = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = continuous24,
            maxWords = com.example.audio.vieneu.VieNeuNanoStreamPlayer.TURBO_MAX_CHUNK_WORDS
        )
        assertEquals("24-word continuous sentence must stay intact as 1 chunk: $chunks24", 1, chunks24.size)
        assertEquals(VieNeuTextNormalizer.SENTENCE_PAUSE_MS, chunks24[0].pauseAfterMs)

        // 2. Soft line-break mid-compound ("vấn\nđề") is stitched back into 1 continuous sentence
        val softWrapped = "Ngày hôm qua có 1 vấn\nđề lớn khiến cả nhóm phải thức trắng đêm để xử lý."
        val stitched = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = softWrapped,
            maxWords = com.example.audio.vieneu.VieNeuNanoStreamPlayer.TURBO_MAX_CHUNK_WORDS
        )
        assertEquals("Soft mid-sentence newline must be joined seamlessly: $stitched", 1, stitched.size)
        assertTrue("Expected 'vấn đề' intact in stitched sentence: ${stitched[0].text}", stitched[0].text.contains("vấn đề"))

        // 3. Forced split on an overlong comma-less sentence where "vấn" is word #18 and "đề" is word #19
        //    must NEVER cut between "vấn" and "đề", and must use FORCED_SPLIT_PAUSE_MS (0 ms) + continuation comma
        val overlongNoComma =
            "Trong buổi họp khẩn cấp kéo dài suốt nhiều giờ liền anh ấy kể rằng ngày hôm qua có 1 vấn đề cực kỳ phức tạp nhưng cuối cùng mọi người đều tìm thấy cách giải quyết ổn thỏa."
        val forcedParts = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = overlongNoComma,
            maxWords = 18
        )
        assertTrue("Expected overlong comma-less sentence to split into >= 2 chunks: $forcedParts", forcedParts.size >= 2)
        assertTrue(
            "Compound word 'vấn đề' must NEVER be split across chunk boundary: $forcedParts",
            forcedParts.any { it.text.contains("vấn đề") }
        )
        assertTrue(
            "Forced mid-sentence continuation chunk must have isForcedContinuation=true and 0 ms pause: $forcedParts",
            forcedParts.first().isForcedContinuation && forcedParts.first().pauseAfterMs == VieNeuTextNormalizer.FORCED_SPLIT_PAUSE_MS
        )

        // 4. Normalizing a continuation clause uses trailing comma (not falling full-stop period)
        val normContinuation = VieNeuTextNormalizer.normalize(
            rawText = forcedParts.first().text,
            continuationClause = true
        )
        assertTrue(
            "Continuation clause should end with ',' instead of falling '.', got: $normContinuation",
            normContinuation.endsWith(",")
        )
    }
}

