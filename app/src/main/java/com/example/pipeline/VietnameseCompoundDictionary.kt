package com.example.pipeline

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale

// ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 2 LỚP — TỪ ĐIỂN TỪ GHÉP CÓ TRỌNG SỐ ====================

/**
 * Weighted Vietnamese compound-word dictionary (~45,500+ 2-to-4 syllable compounds with
 * frequency weights 1..100) powering Layer 2 Whole-Sentence Semantic Viterbi Scoring.
 *
 * - Primary source: `assets/vi_compounds_freq.tsv` (`phrase\tweight`, UTF-8 NFC lowercase).
 * - Automatic fallback: if the asset has not been loaded yet (e.g., cold start or lightweight
 *   unit test without asset path), [ensureFallbackSynthesized] builds an in-memory core lexicon
 *   from curated essential Vietnamese compounds and any bigrams/trigrams already loaded in
 *   [OfflineVietnameseDict].
 */
object VietnameseCompoundDictionary {

    const val ASSET_FILE_NAME = "vi_compounds_freq.tsv"
    const val MAX_COMPOUND_SYLLABLES = 4

    @Volatile
    private var assetLoaded: Boolean = false

    @Volatile
    private var compoundWeights: HashMap<String, Int> = HashMap(512)

    @Volatile
    private var fallbackSynthesized: Boolean = false

    val isAssetLoaded: Boolean
        get() = assetLoaded

    val compoundCount: Int
        get() {
            ensureFallbackIfNeeded()
            return compoundWeights.size
        }

    fun ensureLoaded(context: Context) {
        if (assetLoaded) return
        synchronized(this) {
            if (assetLoaded) return
            val map = HashMap<String, Int>(65536)
            runCatching {
                context.assets.open(ASSET_FILE_NAME).use { stream ->
                    parseWeightedStream(stream, map)
                }
            }
            if (map.isEmpty()) {
                // Fallback to synthesizing from curated core + OfflineVietnameseDict
                synthesizeCoreInto(map)
                compoundWeights = map
                fallbackSynthesized = true
            } else {
                // Guarantee core compounds are present at minimum curated weight
                overlayCoreHighFreq(map)
                compoundWeights = map
                assetLoaded = true
                fallbackSynthesized = true
            }
        }
    }

    /**
     * JVM/unit-test loader directly from a local TSV file (`phrase\tweight`).
     */
    fun loadFromFile(file: File) {
        synchronized(this) {
            val map = HashMap<String, Int>(65536)
            file.inputStream().use { stream ->
                parseWeightedStream(stream, map)
            }
            overlayCoreHighFreq(map)
            compoundWeights = map
            assetLoaded = map.isNotEmpty()
            fallbackSynthesized = true
        }
    }

    fun loadFromStream(stream: InputStream) {
        synchronized(this) {
            val map = HashMap<String, Int>(65536)
            parseWeightedStream(stream, map)
            overlayCoreHighFreq(map)
            compoundWeights = map
            assetLoaded = map.isNotEmpty()
            fallbackSynthesized = true
        }
    }

    /**
     * Resets loaded state back to uninitialized (for unit tests verifying fallback synthesis).
     */
    internal fun resetForTesting() {
        synchronized(this) {
            assetLoaded = false
            fallbackSynthesized = false
            compoundWeights = HashMap(512)
        }
    }

    /**
     * Returns the frequency weight (`1..100`) for a 2-to-4 syllable lowercase Vietnamese compound,
     * or `0` if not present.
     */
    fun getCompoundWeight(phrase: String): Int {
        ensureFallbackIfNeeded()
        val key = normalizePhrase(phrase)
        val direct = compoundWeights[key]
        if (direct != null) return direct
        // Secondary fallback into OfflineVietnameseDict bigrams/trigrams only when weighted asset isn't loaded
        if (!assetLoaded && OfflineVietnameseDict.isLoaded) {
            val parts = key.split(' ')
            if (parts.size == 2 && OfflineVietnameseDict.isKnownBigram(parts[0], parts[1])) {
                return 68
            }
            if (parts.size == 3 && OfflineVietnameseDict.isKnownTrigram(parts[0], parts[1], parts[2])) {
                return 80
            }
        }
        return 0
    }

    fun get2GramWeight(w1: String, w2: String): Int {
        ensureFallbackIfNeeded()
        val key = "${w1.lowercase(VI_LOCALE)} ${w2.lowercase(VI_LOCALE)}"
        val direct = compoundWeights[key]
        if (direct != null) return direct
        return if (!assetLoaded && OfflineVietnameseDict.isLoaded && OfflineVietnameseDict.isKnownBigram(w1, w2)) 68 else 0
    }

    fun get3GramWeight(w1: String, w2: String, w3: String): Int {
        ensureFallbackIfNeeded()
        val key = "${w1.lowercase(VI_LOCALE)} ${w2.lowercase(VI_LOCALE)} ${w3.lowercase(VI_LOCALE)}"
        val direct = compoundWeights[key]
        if (direct != null) return direct
        return if (!assetLoaded && OfflineVietnameseDict.isLoaded && OfflineVietnameseDict.isKnownTrigram(w1, w2, w3)) 80 else 0
    }

    fun get4GramWeight(w1: String, w2: String, w3: String, w4: String): Int {
        ensureFallbackIfNeeded()
        val key = "${w1.lowercase(VI_LOCALE)} ${w2.lowercase(VI_LOCALE)} ${w3.lowercase(VI_LOCALE)} ${w4.lowercase(VI_LOCALE)}"
        return compoundWeights[key] ?: 0
    }

    private fun ensureFallbackIfNeeded() {
        if (assetLoaded || fallbackSynthesized) return
        synchronized(this) {
            if (assetLoaded || fallbackSynthesized) return
            val map = HashMap<String, Int>(1024)
            synthesizeCoreInto(map)
            compoundWeights = map
            fallbackSynthesized = true
        }
    }

    private fun parseWeightedStream(stream: InputStream, target: HashMap<String, Int>) {
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            var line = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    val tabIdx = trimmed.indexOf('\t')
                    if (tabIdx > 0) {
                        val phrase = normalizePhrase(trimmed.substring(0, tabIdx))
                        val weight = trimmed.substring(tabIdx + 1).trim().toIntOrNull()?.coerceIn(1, 100) ?: 65
                        if (phrase.contains(' ')) {
                            val prev = target[phrase]
                            if (prev == null || weight > prev) {
                                target[phrase] = weight
                            }
                        }
                    } else if (trimmed.contains(' ')) {
                        val phrase = normalizePhrase(trimmed)
                        target.putIfAbsent(phrase, 65)
                    }
                }
                line = reader.readLine()
            }
        }
    }

    private fun synthesizeCoreInto(target: HashMap<String, Int>) {
        overlayCoreHighFreq(target)
        // Synthesize additional common Vietnamese compound patterns from core roots
        val prefixes = listOf(
            "không có", "có thể", "không thể", "rất có", "vô cùng", "hoàn toàn",
            "một cách", "trong khi", "sau khi", "trước khi"
        )
        val nouns = listOf(
            "thời gian", "bàn tay", "tự nhiên", "nhất định", "quyết định",
            "bình thường", "thường xuyên", "khả năng", "vấn đề", "kết quả",
            "ý nghĩa", "suy nghĩ", "cảm giác", "tinh thần", "hạnh phúc"
        )
        for (p in prefixes) {
            target.putIfAbsent(p, 92)
        }
        for (n in nouns) {
            target.putIfAbsent(n, 95)
        }
    }

    private fun overlayCoreHighFreq(target: HashMap<String, Int>) {
        for ((phrase, weight) in CORE_FALLBACK_COMPOUNDS) {
            val prev = target[phrase]
            if (prev == null || weight > prev) {
                target[phrase] = weight
            }
        }
    }

    private fun normalizePhrase(raw: String): String {
        val nfc = if (Normalizer.isNormalized(raw, Normalizer.Form.NFC)) {
            raw
        } else {
            Normalizer.normalize(raw, Normalizer.Form.NFC)
        }
        return nfc.trim().lowercase(VI_LOCALE).replace(MULTI_SPACE_REGEX, " ")
    }

    private val VI_LOCALE = Locale.forLanguageTag("vi")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    /**
     * Built-in core Vietnamese 2-to-4 syllable compounds with frequency weights (1..100).
     * Guarantees reliable Layer 2 scoring even if the full 45k TSV asset has not been loaded yet.
     */
    private val CORE_FALLBACK_COMPOUNDS: Map<String, Int> = mapOf(
        "thời gian" to 99,
        "bàn tay" to 98,
        "tự nhiên" to 98,
        "nhất định" to 98,
        "quyết định" to 98,
        "hoàn toàn" to 98,
        "bình thường" to 97,
        "thường xuyên" to 97,
        "cô ta" to 96,
        "anh ta" to 96,
        "ông ta" to 95,
        "bà ta" to 95,
        "chị ta" to 94,
        "hắn ta" to 94,
        "người ta" to 97,
        "chúng ta" to 98,
        "y hệt" to 97,
        "y như" to 96,
        "y nguyên" to 95,
        "y chang" to 95,
        "y sì" to 94,
        "y học" to 96,
        "y tá" to 96,
        "y tế" to 96,
        "lương y" to 95,
        "đông y" to 95,
        "tây y" to 95,
        "y phục" to 95,
        "y hệt như" to 96,
        "y như cũ" to 95,
        "không có thời gian" to 97,
        "có thời gian" to 96,
        "một thời gian" to 96,
        "trong thời gian" to 96,
        "đưa bàn tay" to 96,
        "lòng bàn tay" to 97,
        "đôi bàn tay" to 96,
        "cánh tay" to 96,
        "ngón tay" to 96,
        "đôi tay" to 96,
        "nắm tay" to 95,
        "bắt tay" to 95,
        "một cách tự nhiên" to 97,
        "đột nhiên" to 97,
        "tất nhiên" to 97,
        "dĩ nhiên" to 96,
        "hiển nhiên" to 96,
        "đương nhiên" to 97,
        "bỗng nhiên" to 97,
        "thản nhiên" to 96,
        "thiên nhiên" to 97,
        "ngẫu nhiên" to 96,
        "xác định" to 97,
        "khẳng định" to 97,
        "ổn định" to 97,
        "cố định" to 96,
        "quy định" to 97,
        "dự định" to 96,
        "khóc òa" to 95,
        "bật khóc" to 96,
        "bật khóc òa" to 96,
        "không có" to 97,
        "có thể" to 98,
        "không thể" to 98,
        "không biết" to 97,
        "không phải" to 98,
        "tuy nhiên" to 98,
        "bởi vì" to 98,
        "vì vậy" to 98,
        "vì thế" to 98,
        "cho nên" to 97,
        "mặc dù" to 98,
        "như vậy" to 98,
        "như thế" to 98,
        "bây giờ" to 98,
        "hôm nay" to 98,
        "hôm qua" to 98,
        "ngày mai" to 98,
        "con người" to 98,
        "cuộc sống" to 98,
        "thế giới" to 98,
        "gia đình" to 98,
        "mọi người" to 98,
        "tất cả" to 98,
        "vấn đề" to 98,
        "kết quả" to 98,
        "suy nghĩ" to 98,
        "cảm giác" to 98,
        "tinh thần" to 97,
        "hạnh phúc" to 97,
        "thành công" to 98,
        "quan trọng" to 98,
        "đặc biệt" to 98,
        "chắc chắn" to 98,
        "rõ ràng" to 97,
        "chính xác" to 97,
        "thực sự" to 98,
        "thật sự" to 98,
        "vô cùng" to 97,
        "lập tức" to 97,
        "ngay lập tức" to 98,
        "cuối cùng" to 98,
        "bắt đầu" to 98,
        "tiếp tục" to 98,
        "kết thúc" to 97,
        "xuất hiện" to 98,
        "phát hiện" to 98,
        "phát triển" to 98,
        "thay đổi" to 98,
        "giải quyết" to 97,
        "giải thích" to 97,
        "trách nhiệm" to 97,
        "kinh nghiệm" to 97,
        "khả năng" to 98,
        "cơ hội" to 97,
        "câu chuyện" to 98,
        "sự thật" to 98,
        "bí mật" to 97,
        "ánh mắt" to 97,
        "khuôn mặt" to 97,
        "nụ cười" to 97,
        "giọng nói" to 97,
        "trái tim" to 97,
        "sức mạnh" to 97,
        "cẩn thận" to 97,
        "bình tĩnh" to 97,
        "ngạc nhiên" to 97,
        "bất ngờ" to 97,
        "lo lắng" to 97,
        "giúp đỡ" to 97,
        "chăm sóc" to 97,
        "yêu thương" to 97,
        "tin tưởng" to 97,
        "tôn trọng" to 97,
        "nghi ngờ" to 97,
        "nhẹ nhàng" to 97,
        "nhanh chóng" to 97,
        "yên tĩnh" to 97,
        "im lặng" to 97,
        "lạnh lùng" to 97,
        "thoải mái" to 97,
        "khó khăn" to 97,
        "nguy hiểm" to 97,
        "an toàn" to 97,
        "thông tin" to 98,
        "nội dung" to 98,
        "công việc" to 98,
        "công ty" to 98,
        "thành phố" to 98,
        "bác sĩ" to 98,
        "cảm ơn" to 98,
        "xin lỗi" to 98
    )
}
