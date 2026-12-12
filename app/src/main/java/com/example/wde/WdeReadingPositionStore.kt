package com.example.wde

import android.content.Context
import com.example.audio.TtsWordHighlightTracker
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.text.Normalizer

/**
 * Vị trí dừng nghe chính xác tới từng chữ trong Giao diện Đọc sách / Nghe web (WDE).
 */
data class WdeAudioStopPosition(
    val urlKey: String,
    val dialogLineIndex: Int,
    val charOffsetInLine: Int,
    val wordAnchorSnippet: String,
    val savedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Vị trí đang đọc bằng mắt (tọa độ cuộn + cụm chữ đầu khung hình) trên từng trang web WDE.
 */
data class WdeWebReadPosition(
    val urlKey: String,
    val scrollY: Int,
    val scrollRatio: Float,
    val topWordAnchor: String,
    val savedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Kho lưu trữ bền vững vị trí đọc & vị trí dừng nghe chính xác tới từng chữ cho WDE Web Reader.
 * - Lưu dạng LRU tối đa 60 URL gần nhất trong SharedPreferences (an toàn luồng, siêu nhẹ).
 * - Tách thuần logic chuẩn hóa URL & khớp neo chữ (pure Kotlin) để kiểm thử đơn vị (JVM) 100%.
 */
object WdeReadingPositionStore {

    private const val PREFS_NAME = "wde_reading_positions_v1"
    private const val KEY_AUDIO_POSITIONS = "audio_positions_json"
    private const val KEY_READ_POSITIONS = "read_positions_json"
    private const val MAX_ENTRIES = 60

    private val lock = Any()

    /**
     * Chuẩn hóa URL thành khóa ổn định (bỏ #fragment và khoảng trắng thừa).
     */
    fun normalizeUrlKey(rawUrl: String?): String {
        val trimmed = rawUrl.orEmpty().trim()
        if (trimmed.isEmpty()) return ""
        val withoutFragment = trimmed.substringBefore('#').trim()
        return runCatching {
            val uri = URI(withoutFragment)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase()?.removePrefix("www.").orEmpty()
            if (scheme.isBlank() || host.isBlank()) {
                withoutFragment.trimEnd('/')
            } else {
                val path = (uri.rawPath ?: "").trimEnd('/')
                val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
                "$scheme://$host$path$query"
            }
        }.getOrElse { withoutFragment.trimEnd('/') }
    }

    /**
     * Trích xuất cụm neo 4–6 từ bắt đầu từ đúng vị trí ký tự `charOffset` trong dòng
     * để khôi phục chính xác đúng chữ đó ngay cả khi OCR/DOM lệch nhẹ 1–2 dòng.
     */
    fun extractWordAnchorSnippet(lineText: String, charOffset: Int, maxWords: Int = 5): String {
        if (lineText.isBlank()) return ""
        val sliced = TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(
            paragraph = lineText,
            tappedCharOffset = charOffset.coerceIn(0, (lineText.length - 1).coerceAtLeast(0))
        )
        val remaining = sliced.remainingText.ifBlank { lineText }
        val words = remaining.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return words.take(maxWords.coerceAtLeast(1)).joinToString(" ").take(96)
    }

    /**
     * Tìm lại chính xác `(lineIndex, charOffsetInLine)` tương ứng với vị trí nghe đã dừng trước đó.
     * Ưu tiên:
     * 1. Khớp cụm neo chữ tại đúng `saved.dialogLineIndex` hoặc các dòng lân cận.
     * 2. Khớp cụm neo chữ (hoặc 3 từ đầu của cụm neo) trên toàn trang.
     * 3. Nếu chữ trên trang đã khớp tỷ lệ, dự phòng theo `saved.dialogLineIndex` + `saved.charOffsetInLine`.
     */
    fun resolveAudioResumeLocation(
        dialogLines: List<String>,
        saved: WdeAudioStopPosition
    ): Pair<Int, Int>? {
        if (dialogLines.isEmpty()) return null
        val anchorWords = tokenizeForMatch(saved.wordAnchorSnippet)

        if (anchorWords.isNotEmpty()) {
            val searchOrder = buildProximityOrder(dialogLines.size, saved.dialogLineIndex)
            // Lượt 1: khớp trọn cụm neo (>= 2 từ hoặc đủ số từ neo hiện có)
            val fullNeed = anchorWords.size.coerceAtMost(4)
            val fullTarget = anchorWords.take(fullNeed)
            for (lineIdx in searchOrder) {
                val matchOffset = findWordSequenceStartOffset(dialogLines[lineIdx], fullTarget)
                if (matchOffset >= 0) {
                    return lineIdx to matchOffset
                }
            }
            // Lượt 2: khớp 2 từ đầu của cụm neo (chịu sai số OCR 1 ký tự ở các từ phía sau)
            if (anchorWords.size >= 2) {
                val shortTarget = anchorWords.take(2)
                for (lineIdx in searchOrder) {
                    val matchOffset = findWordSequenceStartOffset(dialogLines[lineIdx], shortTarget)
                    if (matchOffset >= 0) {
                        return lineIdx to matchOffset
                    }
                }
            }
            // Lượt 3: khớp đúng từ đầu tiên tại đúng dòng đã lưu
            if (saved.dialogLineIndex in dialogLines.indices) {
                val singleOffset = findWordSequenceStartOffset(
                    dialogLines[saved.dialogLineIndex],
                    listOf(anchorWords.first())
                )
                if (singleOffset >= 0) {
                    return saved.dialogLineIndex to singleOffset
                }
            }
        }

        // Dự phòng an toàn theo tọa độ dòng + ký tự đã lưu (chỉ khi dòng nằm hợp lệ trong trang)
        if (saved.dialogLineIndex in dialogLines.indices) {
            val line = dialogLines[saved.dialogLineIndex]
            val safeChar = saved.charOffsetInLine.coerceIn(0, (line.length - 1).coerceAtLeast(0))
            if (saved.dialogLineIndex > 0 || safeChar > 0) {
                return saved.dialogLineIndex to safeChar
            }
        }
        return null
    }

    private fun buildProximityOrder(size: Int, preferredIndex: Int): List<Int> {
        if (size <= 0) return emptyList()
        val clamped = preferredIndex.coerceIn(0, size - 1)
        val out = ArrayList<Int>(size)
        out.add(clamped)
        var delta = 1
        while (out.size < size) {
            if (clamped + delta < size) out.add(clamped + delta)
            if (clamped - delta >= 0) out.add(clamped - delta)
            delta++
        }
        return out
    }

    private fun normalizeToken(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFC)
        return decomposed.replace(Regex("[^\\p{L}\\p{N}]"), "")
    }

    private fun tokenizeForMatch(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text.trim()
            .split(Regex("\\s+"))
            .map { normalizeToken(it) }
            .filter { it.isNotEmpty() }
    }

    private fun findWordSequenceStartOffset(lineText: String, targetTokens: List<String>): Int {
        if (lineText.isBlank() || targetTokens.isEmpty()) return -1
        val spans = TtsWordHighlightTracker.extractWordSpans(lineText)
        if (spans.size < targetTokens.size) return -1
        val normalizedSpans = spans.map { normalizeToken(it.text) }
        val limit = normalizedSpans.size - targetTokens.size
        for (i in 0..limit) {
            var matched = true
            for (j in targetTokens.indices) {
                if (normalizedSpans[i + j] != targetTokens[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                return spans[i].startInParagraph
            }
        }
        return -1
    }

    // -------------------------------------------------------------------------
    // Persistence: Audio Stop Position
    // -------------------------------------------------------------------------

    fun saveAudioPosition(
        context: Context,
        rawUrl: String?,
        dialogLineIndex: Int,
        charOffsetInLine: Int,
        wordAnchorSnippet: String
    ) {
        val key = normalizeUrlKey(rawUrl)
        if (key.isEmpty()) return
        val entry = WdeAudioStopPosition(
            urlKey = key,
            dialogLineIndex = dialogLineIndex.coerceAtLeast(0),
            charOffsetInLine = charOffsetInLine.coerceAtLeast(0),
            wordAnchorSnippet = wordAnchorSnippet.trim().take(96),
            savedAtMillis = System.currentTimeMillis()
        )
        synchronized(lock) {
            val map = loadAllAudioPositionsLocked(context).toMutableMap()
            map[key] = entry
            val trimmed = map.values
                .sortedByDescending { it.savedAtMillis }
                .take(MAX_ENTRIES)
            val arr = JSONArray()
            for (item in trimmed) {
                arr.put(
                    JSONObject().apply {
                        put("urlKey", item.urlKey)
                        put("dialogLineIndex", item.dialogLineIndex)
                        put("charOffsetInLine", item.charOffsetInLine)
                        put("wordAnchorSnippet", item.wordAnchorSnippet)
                        put("savedAtMillis", item.savedAtMillis)
                    }
                )
            }
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_AUDIO_POSITIONS, arr.toString())
                .apply()
        }
    }

    fun loadAudioPosition(context: Context, rawUrl: String?): WdeAudioStopPosition? {
        val key = normalizeUrlKey(rawUrl)
        if (key.isEmpty()) return null
        synchronized(lock) {
            return loadAllAudioPositionsLocked(context)[key]
        }
    }

    fun clearAudioPosition(context: Context, rawUrl: String?) {
        val key = normalizeUrlKey(rawUrl)
        if (key.isEmpty()) return
        synchronized(lock) {
            val map = loadAllAudioPositionsLocked(context).toMutableMap()
            if (map.remove(key) != null) {
                val arr = JSONArray()
                map.values.sortedByDescending { it.savedAtMillis }.take(MAX_ENTRIES).forEach { item ->
                    arr.put(
                        JSONObject().apply {
                            put("urlKey", item.urlKey)
                            put("dialogLineIndex", item.dialogLineIndex)
                            put("charOffsetInLine", item.charOffsetInLine)
                            put("wordAnchorSnippet", item.wordAnchorSnippet)
                            put("savedAtMillis", item.savedAtMillis)
                        }
                    )
                }
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_AUDIO_POSITIONS, arr.toString())
                    .apply()
            }
        }
    }

    private fun loadAllAudioPositionsLocked(context: Context): Map<String, WdeAudioStopPosition> {
        val json = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_AUDIO_POSITIONS, null)
            .orEmpty()
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(json)
            val result = LinkedHashMap<String, WdeAudioStopPosition>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("urlKey").trim()
                if (key.isEmpty()) continue
                result[key] = WdeAudioStopPosition(
                    urlKey = key,
                    dialogLineIndex = obj.optInt("dialogLineIndex", 0).coerceAtLeast(0),
                    charOffsetInLine = obj.optInt("charOffsetInLine", 0).coerceAtLeast(0),
                    wordAnchorSnippet = obj.optString("wordAnchorSnippet", ""),
                    savedAtMillis = obj.optLong("savedAtMillis", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    // -------------------------------------------------------------------------
    // Persistence: Visual Web Reading Scroll & Top-Word Anchor Position
    // -------------------------------------------------------------------------

    fun saveReadPosition(
        context: Context,
        rawUrl: String?,
        scrollY: Int,
        scrollRatio: Float,
        topWordAnchor: String
    ) {
        val key = normalizeUrlKey(rawUrl)
        if (key.isEmpty()) return
        val safeScrollY = scrollY.coerceAtLeast(0)
        val safeRatio = scrollRatio.coerceIn(0f, 1f)
        val cleanAnchor = topWordAnchor.replace(Regex("\\s+"), " ").trim().take(96)
        if (safeScrollY <= 0 && cleanAnchor.isEmpty()) return
        val entry = WdeWebReadPosition(
            urlKey = key,
            scrollY = safeScrollY,
            scrollRatio = safeRatio,
            topWordAnchor = cleanAnchor,
            savedAtMillis = System.currentTimeMillis()
        )
        synchronized(lock) {
            val map = loadAllReadPositionsLocked(context).toMutableMap()
            map[key] = entry
            val trimmed = map.values
                .sortedByDescending { it.savedAtMillis }
                .take(MAX_ENTRIES)
            val arr = JSONArray()
            for (item in trimmed) {
                arr.put(
                    JSONObject().apply {
                        put("urlKey", item.urlKey)
                        put("scrollY", item.scrollY)
                        put("scrollRatio", item.scrollRatio.toDouble())
                        put("topWordAnchor", item.topWordAnchor)
                        put("savedAtMillis", item.savedAtMillis)
                    }
                )
            }
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_READ_POSITIONS, arr.toString())
                .apply()
        }
    }

    fun loadReadPosition(context: Context, rawUrl: String?): WdeWebReadPosition? {
        val key = normalizeUrlKey(rawUrl)
        if (key.isEmpty()) return null
        synchronized(lock) {
            return loadAllReadPositionsLocked(context)[key]
        }
    }

    private fun loadAllReadPositionsLocked(context: Context): Map<String, WdeWebReadPosition> {
        val json = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_READ_POSITIONS, null)
            .orEmpty()
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(json)
            val result = LinkedHashMap<String, WdeWebReadPosition>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("urlKey").trim()
                if (key.isEmpty()) continue
                result[key] = WdeWebReadPosition(
                    urlKey = key,
                    scrollY = obj.optInt("scrollY", 0).coerceAtLeast(0),
                    scrollRatio = obj.optDouble("scrollRatio", 0.0).toFloat().coerceIn(0f, 1f),
                    topWordAnchor = obj.optString("topWordAnchor", ""),
                    savedAtMillis = obj.optLong("savedAtMillis", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    /**
     * JS siêu nhẹ chụp chính xác tọa độ cuộn (`scrollY`), tỷ lệ cuộn (`scrollRatio`),
     * và cụm chữ đang hiển thị ngay đầu vùng đọc để khôi phục đúng dòng/chữ lần sau.
     */
    val CAPTURE_VISIBLE_POSITION_JS: String = """
        (function() {
            try {
                var se = document.scrollingElement || document.documentElement || document.body;
                var sy = Math.round(window.scrollY || (se ? se.scrollTop : 0) || 0);
                var maxScroll = Math.max(1, ((se ? se.scrollHeight : 0) || 0) - (window.innerHeight || 1));
                var ratio = Math.max(0, Math.min(1, sy / maxScroll));
                var anchor = "";
                var candidates = document.querySelectorAll('p, div, article p, section p, li, h1, h2, h3');
                var vh = window.innerHeight || 800;
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    if (!el || el.children && el.children.length > 6) continue;
                    var rect = el.getBoundingClientRect();
                    if (rect.height < 8 || rect.bottom < 20 || rect.top > vh * 0.45) continue;
                    var txt = (el.innerText || el.textContent || "").replace(/\s+/g, " ").trim();
                    if (txt.length >= 16) {
                        var words = txt.split(" ");
                        anchor = words.slice(0, 7).join(" ").substring(0, 90);
                        break;
                    }
                }
                return JSON.stringify({ scrollY: sy, scrollRatio: ratio, topWordAnchor: anchor });
            } catch (e) {
                return "";
            }
        })();
    """.trimIndent()

    /**
     * JS khôi phục vị trí đọc trên trang web:
     * ưu tiên cuộn đúng vào đoạn văn chứa `topWordAnchor` (khớp chính xác dù đổi cỡ chữ/nền giấy),
     * dự phòng cuộn theo `scrollY` hoặc `scrollRatio`.
     */
    fun buildRestoreVisiblePositionJs(pos: WdeWebReadPosition): String {
        val escapedAnchor = JSONObject.quote(pos.topWordAnchor)
        return """
            (function() {
                try {
                    var targetAnchor = ($escapedAnchor || "").replace(/\s+/g, " ").trim().toLowerCase();
                    var fallbackY = ${pos.scrollY};
                    var fallbackRatio = ${pos.scrollRatio};
                    function applyRestore() {
                        if (targetAnchor.length >= 12) {
                            var shortNeedle = targetAnchor.split(" ").slice(0, 5).join(" ");
                            var nodes = document.querySelectorAll('p, div, li, h1, h2, h3');
                            for (var i = 0; i < nodes.length; i++) {
                                var el = nodes[i];
                                if (!el || (el.children && el.children.length > 6)) continue;
                                var txt = (el.innerText || el.textContent || "").replace(/\s+/g, " ").trim().toLowerCase();
                                if (txt.length >= shortNeedle.length && txt.indexOf(shortNeedle) !== -1) {
                                    el.scrollIntoView({ behavior: 'auto', block: 'start' });
                                    window.scrollBy(0, -18);
                                    return true;
                                }
                            }
                        }
                        var se = document.scrollingElement || document.documentElement || document.body;
                        var maxScroll = Math.max(0, ((se ? se.scrollHeight : 0) || 0) - (window.innerHeight || 0));
                        var y = fallbackY > 0 ? Math.min(fallbackY, maxScroll) : Math.round(maxScroll * fallbackRatio);
                        if (y > 0) {
                            window.scrollTo(0, y);
                            return true;
                        }
                        return false;
                    }
                    applyRestore();
                    setTimeout(applyRestore, 280);
                } catch (e) {}
            })();
        """.trimIndent()
    }
}
