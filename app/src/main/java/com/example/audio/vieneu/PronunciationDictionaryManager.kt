package com.example.audio.vieneu

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Matcher
import java.util.regex.Pattern

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

enum class PronunciationScope(val storageKey: String) {
    THIS_BOOK("this_book"),
    ALL_BOOKS("all_books");

    companion object {
        fun fromKey(key: String?): PronunciationScope {
            return entries.firstOrNull { it.storageKey == key } ?: ALL_BOOKS
        }
    }
}

data class PronunciationRule(
    val id: String,
    val sourceText: String,
    val spokenText: String,
    val scope: PronunciationScope,
    val bookId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val isSkipRule: Boolean
        get() = spokenText.isBlank()
}

/**
 * Bộ xử lý "Sửa cách đọc" tối ưu RAM với cửa sổ đệm trượt chỉ 1–2 câu phía trước:
 * - Tuyệt đối không quét hay biến đổi toàn bộ văn bản cuốn sách trong RAM.
 * - Chỉ áp dụng quy tắc cho câu đang chuẩn bị đọc + tối đa 2 câu kế tiếp và giải phóng ngay
 *   các câu đã tiêu thụ ra khỏi bộ nhớ đệm.
 * - Quy tắc ưu tiên:
 *   1. Quy tắc "Chỉ cuốn này" ưu tiên hơn "Mọi sách".
 *   2. Cụm từ dài hơn được khớp trước cụm từ ngắn hơn.
 *   3. Khớp trọn từ / trọn cụm (ranh giới chữ-số Unicode), không phân biệt chữ hoa/thường.
 *   4. Nếu "Đọc là" để trống -> bỏ qua từ/cụm đó khi đọc nhưng vẫn giữ nguyên chữ hiển thị trên trang.
 */
class SentencePronunciationWindow internal constructor(
    bookRules: List<PronunciationRule>,
    globalRules: List<PronunciationRule>,
    private val maxLookaheadSentences: Int = DEFAULT_LOOKAHEAD_SENTENCES
) {
    private val compiledPattern: Pattern?
    private val lookupMap: Map<String, String>
    private val lookaheadCache = LinkedHashMap<Long, String>(4)

    init {
        val merged = LinkedHashMap<String, PronunciationRule>()
        // Ưu tiên 1: "Chỉ cuốn này" (cụm dài trước, ngắn sau)
        bookRules
            .filter { it.sourceText.trim().isNotEmpty() }
            .sortedByDescending { it.sourceText.trim().length }
            .forEach { rule ->
                val key = normalizeLookupKey(rule.sourceText)
                if (!merged.containsKey(key)) {
                    merged[key] = rule
                }
            }
        // Ưu tiên 2: "Mọi sách" (cụm dài trước, ngắn sau; không ghi đè quy tắc trùng từ của "Chỉ cuốn này")
        globalRules
            .filter { it.sourceText.trim().isNotEmpty() }
            .sortedByDescending { it.sourceText.trim().length }
            .forEach { rule ->
                val key = normalizeLookupKey(rule.sourceText)
                if (!merged.containsKey(key)) {
                    merged[key] = rule
                }
            }

        if (merged.isEmpty()) {
            compiledPattern = null
            lookupMap = emptyMap()
        } else {
            // Sắp xếp lại theo độ dài giảm dần khi ghép nhánh alternation để cụm dài luôn khớp trước cụm ngắn
            val orderedEntries = merged.entries.sortedWith(
                compareByDescending<Map.Entry<String, PronunciationRule>> { it.value.sourceText.trim().length }
                    .thenBy { if (it.value.scope == PronunciationScope.THIS_BOOK) 0 else 1 }
            )
            val map = HashMap<String, String>(orderedEntries.size * 2)
            val patternParts = ArrayList<String>(orderedEntries.size)

            for ((key, rule) in orderedEntries) {
                val cleanSource = rule.sourceText.trim()
                map[key] = rule.spokenText.trim()
                patternParts.add(buildBoundaryRegexPart(cleanSource))
            }

            lookupMap = map
            compiledPattern = Pattern.compile(
                patternParts.joinToString("|"),
                Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
            )
        }
    }

    val hasRules: Boolean
        get() = compiledPattern != null

    /**
     * Số lượng câu hiện đang nằm trong cửa sổ đệm RAM (luôn <= [maxLookaheadSentences]).
     */
    internal val bufferedSentenceCount: Int
        get() = lookaheadCache.size

    /**
     * Áp dụng quy tắc "Sửa cách đọc" cho một câu duy nhất (giữ nguyên chuỗi gốc đầu vào).
     */
    fun applyToSentence(rawSentence: String): String {
        val pattern = compiledPattern ?: return rawSentence
        if (rawSentence.isBlank()) return rawSentence

        val matcher = pattern.matcher(rawSentence)
        if (!matcher.find()) return rawSentence

        val sb = StringBuffer(rawSentence.length + 16)
        matcher.reset()
        while (matcher.find()) {
            val matched = matcher.group()
            val key = normalizeLookupKey(matched)
            val replacement = lookupMap[key] ?: matched
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement))
        }
        matcher.appendTail(sb)

        return cleanupAfterSubstitution(sb.toString())
    }

    /**
     * Lấy câu đã áp dụng quy tắc cho vị trí [sentenceIndex], đồng thời chỉ xử lý đệm trước
     * tối đa 1–2 câu kế tiếp trong cùng đoạn và giải phóng ngay các câu đã đọc xong khỏi RAM.
     */
    fun consumeWithLookahead(
        paragraphIndex: Int,
        sentences: List<String>,
        sentenceIndex: Int
    ): String {
        if (sentenceIndex !in sentences.indices) return ""
        val rawCurrent = sentences[sentenceIndex].trim()
        if (!hasRules) return rawCurrent

        val currentKey = makeSentenceKey(paragraphIndex, sentenceIndex)
        val spokenCurrent = lookaheadCache.remove(currentKey) ?: applyToSentence(rawCurrent)

        // Xóa sạch mọi mục cũ nằm ngoài cửa sổ 1–2 câu phía trước
        val allowedKeys = HashSet<Long>(maxLookaheadSentences + 1)
        val lookaheadEnd = minOf(sentences.lastIndex, sentenceIndex + maxLookaheadSentences)
        for (aheadIdx in (sentenceIndex + 1)..lookaheadEnd) {
            val aheadKey = makeSentenceKey(paragraphIndex, aheadIdx)
            allowedKeys.add(aheadKey)
            if (!lookaheadCache.containsKey(aheadKey)) {
                lookaheadCache[aheadKey] = applyToSentence(sentences[aheadIdx].trim())
            }
        }
        val iterator = lookaheadCache.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() !in allowedKeys) {
                iterator.remove()
            }
        }

        return spokenCurrent
    }

    /**
     * Giải phóng ngay toàn bộ cửa sổ đệm trong RAM khi kết thúc hoặc tạm dừng đọc.
     */
    fun clear() {
        lookaheadCache.clear()
    }

    companion object {
        const val DEFAULT_LOOKAHEAD_SENTENCES = 2

        private val MULTI_SPACE_REGEX = Regex("\\s+")
        private val INLINE_SPACES_REGEX = Regex("[ \\t]{2,}")
        private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([,.;:!?])")
        private val SPACE_AFTER_OPEN_PUNCT_REGEX = Regex("([(\\[“\"])\\s+")
        private val LEADING_ORPHAN_PUNCT_REGEX = Regex("^[,;:\\s]+")

        private fun makeSentenceKey(paragraphIndex: Int, sentenceIndex: Int): Long {
            return (paragraphIndex.toLong() shl 32) or (sentenceIndex.toLong() and 0xFFFFFFFFL)
        }

        internal fun normalizeLookupKey(text: String): String {
            return text.trim()
                .replace(MULTI_SPACE_REGEX, " ")
                .lowercase(Locale.ROOT)
        }

        private fun buildBoundaryRegexPart(cleanSource: String): String {
            val tokens = cleanSource.split(MULTI_SPACE_REGEX).filter { it.isNotEmpty() }
            val body = tokens.joinToString("\\s+") { Pattern.quote(it) }
            val startsWithWordChar = Character.isLetterOrDigit(cleanSource.first())
            val endsWithWordChar = Character.isLetterOrDigit(cleanSource.last())
            val prefix = if (startsWithWordChar) "(?<![\\p{L}\\p{N}])" else ""
            val suffix = if (endsWithWordChar) "(?![\\p{L}\\p{N}])" else ""
            return "(?:$prefix$body$suffix)"
        }

        private fun cleanupAfterSubstitution(text: String): String {
            return text
                .replace(INLINE_SPACES_REGEX, " ")
                .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
                .replace(SPACE_AFTER_OPEN_PUNCT_REGEX, "$1")
                .replace(LEADING_ORPHAN_PUNCT_REGEX, "")
                .trim()
        }
    }
}

/**
 * Kho lưu trữ bền vững cho thư viện "Sửa cách đọc" (tệp JSON nằm trong `filesDir/pronunciation_rules.json`).
 * Được sao lưu & khôi phục trọn vẹn trong tệp `BookFlux_Backup_yyyyMMdd.zip`.
 */
object PronunciationDictionaryManager {

    const val FILE_NAME = "pronunciation_rules.json"
    private const val STORAGE_VERSION = 1

    private val lock = Any()
    private val revisionCounter = AtomicLong(1L)
    @Volatile
    private var isLoadedFromDisk = false

    private val _rulesFlow = MutableStateFlow<List<PronunciationRule>>(emptyList())
    val rulesFlow: StateFlow<List<PronunciationRule>> = _rulesFlow.asStateFlow()

    fun currentRevision(): Long = revisionCounter.get()

    fun getStorageFile(context: Context): File {
        return File(context.applicationContext.filesDir, FILE_NAME)
    }

    fun ensureLoaded(context: Context): List<PronunciationRule> {
        if (isLoadedFromDisk) return _rulesFlow.value
        return reloadFromDisk(context)
    }

    fun reloadFromDisk(context: Context): List<PronunciationRule> {
        synchronized(lock) {
            val file = getStorageFile(context)
            val parsed = if (file.exists() && file.isFile) {
                runCatching { parseJson(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            isLoadedFromDisk = true
            _rulesFlow.value = parsed
            revisionCounter.incrementAndGet()
            return parsed
        }
    }

    fun getAllRules(context: Context): List<PronunciationRule> {
        return ensureLoaded(context)
    }

    fun getTotalRuleCount(context: Context): Int {
        return ensureLoaded(context).size
    }

    fun getRulesForBook(context: Context, bookId: String?): List<PronunciationRule> {
        if (bookId.isNullOrBlank()) return emptyList()
        return ensureLoaded(context).filter {
            it.scope == PronunciationScope.THIS_BOOK && it.bookId == bookId
        }
    }

    fun getGlobalRules(context: Context): List<PronunciationRule> {
        return ensureLoaded(context).filter { it.scope == PronunciationScope.ALL_BOOKS }
    }

    fun createWindowForBook(context: Context, bookId: String?): SentencePronunciationWindow {
        val all = ensureLoaded(context)
        val bookRules = if (bookId.isNullOrBlank()) {
            emptyList()
        } else {
            all.filter { it.scope == PronunciationScope.THIS_BOOK && it.bookId == bookId }
        }
        val globalRules = all.filter { it.scope == PronunciationScope.ALL_BOOKS }
        return SentencePronunciationWindow(
            bookRules = bookRules,
            globalRules = globalRules
        )
    }

    /**
     * Thêm mới hoặc cập nhật một quy tắc "Sửa cách đọc".
     * - [spokenText] có thể rỗng -> bỏ qua từ này khi đọc.
     * - Trả về quy tắc đã lưu, hoặc `null` nếu [sourceText] trống.
     */
    fun upsertRule(
        context: Context,
        sourceText: String,
        spokenText: String,
        scope: PronunciationScope,
        bookId: String?,
        editingRuleId: String? = null
    ): PronunciationRule? {
        val cleanSource = sourceText.trim()
        if (cleanSource.isEmpty()) return null
        val cleanSpoken = spokenText.trim()
        val effectiveScope = if (scope == PronunciationScope.THIS_BOOK && bookId.isNullOrBlank()) {
            PronunciationScope.ALL_BOOKS
        } else {
            scope
        }
        val effectiveBookId = if (effectiveScope == PronunciationScope.THIS_BOOK) bookId else null
        val normalizedSourceKey = SentencePronunciationWindow.normalizeLookupKey(cleanSource)

        synchronized(lock) {
            val current = ensureLoaded(context).toMutableList()
            val now = System.currentTimeMillis()

            // Nếu đang sửa theo ID hoặc đã có mục trùng (source + scope + bookId), gộp sạch tránh trùng lặp
            val targetId = editingRuleId?.takeIf { id -> current.any { it.id == id } }
                ?: current.firstOrNull { existing ->
                    existing.scope == effectiveScope &&
                        existing.bookId == effectiveBookId &&
                        SentencePronunciationWindow.normalizeLookupKey(existing.sourceText) == normalizedSourceKey
                }?.id
                ?: UUID.randomUUID().toString()

            current.removeAll { existing ->
                existing.id == targetId || (
                    existing.scope == effectiveScope &&
                        existing.bookId == effectiveBookId &&
                        SentencePronunciationWindow.normalizeLookupKey(existing.sourceText) == normalizedSourceKey
                    )
            }

            val savedRule = PronunciationRule(
                id = targetId,
                sourceText = cleanSource,
                spokenText = cleanSpoken,
                scope = effectiveScope,
                bookId = effectiveBookId,
                updatedAtMillis = now
            )
            // Đưa mục mới/vừa sửa lên đầu danh sách để dễ nhìn thấy ngay
            current.add(0, savedRule)

            persistToDiskLocked(context, current)
            _rulesFlow.value = current.toList()
            revisionCounter.incrementAndGet()
            return savedRule
        }
    }

    fun deleteRule(context: Context, ruleId: String): Boolean {
        synchronized(lock) {
            val current = ensureLoaded(context).toMutableList()
            val removed = current.removeAll { it.id == ruleId }
            if (!removed) return false
            persistToDiskLocked(context, current)
            _rulesFlow.value = current.toList()
            revisionCounter.incrementAndGet()
            return true
        }
    }

    private fun persistToDiskLocked(context: Context, rules: List<PronunciationRule>) {
        runCatching {
            val targetFile = getStorageFile(context)
            targetFile.parentFile?.mkdirs()
            val tempFile = File(targetFile.parentFile, "$FILE_NAME.tmp")
            tempFile.writeText(serializeJson(rules), Charsets.UTF_8)
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        }
    }

    internal fun serializeJson(rules: List<PronunciationRule>): String {
        val arr = JSONArray()
        for (rule in rules) {
            val obj = JSONObject().apply {
                put("id", rule.id)
                put("sourceText", rule.sourceText)
                put("spokenText", rule.spokenText)
                put("scope", rule.scope.storageKey)
                if (!rule.bookId.isNullOrBlank()) {
                    put("bookId", rule.bookId)
                }
                put("updatedAtMillis", rule.updatedAtMillis)
            }
            arr.put(obj)
        }
        return JSONObject().apply {
            put("version", STORAGE_VERSION)
            put("rules", arr)
        }.toString(2)
    }

    internal fun parseJson(raw: String): List<PronunciationRule> {
        if (raw.isBlank()) return emptyList()
        val root = JSONObject(raw)
        val arr = root.optJSONArray("rules") ?: return emptyList()
        val list = ArrayList<PronunciationRule>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val sourceText = obj.optString("sourceText", "").trim()
            if (sourceText.isEmpty()) continue
            val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
            val spokenText = obj.optString("spokenText", "").trim()
            val scope = PronunciationScope.fromKey(obj.optString("scope", PronunciationScope.ALL_BOOKS.storageKey))
            val bookId = obj.optString("bookId", "").takeIf { it.isNotBlank() }
            val updatedAt = obj.optLong("updatedAtMillis", System.currentTimeMillis())
            list.add(
                PronunciationRule(
                    id = id,
                    sourceText = sourceText,
                    spokenText = spokenText,
                    scope = if (scope == PronunciationScope.THIS_BOOK && bookId == null) {
                        PronunciationScope.ALL_BOOKS
                    } else {
                        scope
                    },
                    bookId = if (scope == PronunciationScope.THIS_BOOK) bookId else null,
                    updatedAtMillis = updatedAt
                )
            )
        }
        return list
    }
}
