package com.example.translation

import android.content.Context
import android.util.Log
import com.example.data.ReaderMediaToken
import com.example.data.ReaderTranslationMode
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// ==================== PHẦN 6: DỊCH THUẬT TẠI CHỖ (ML Kit dịch đè, dịch song ngữ & bộ nhớ đệm) ====================

sealed interface ReaderTranslationStatus {
    data object Idle : ReaderTranslationStatus
    data object DetectingLanguage : ReaderTranslationStatus
    data class DownloadingModel(val sourceLanguageName: String) : ReaderTranslationStatus
    data class Translating(
        val sourceLanguageName: String,
        val completed: Int,
        val total: Int
    ) : ReaderTranslationStatus
    data class Ready(val sourceLanguageName: String) : ReaderTranslationStatus
    data object AlreadyVietnamese : ReaderTranslationStatus
    data class Error(val message: String) : ReaderTranslationStatus
}

data class DetectedLanguageInfo(
    val mlKitLanguageCode: String?,
    val displayName: String,
    val isVietnamese: Boolean
)

data class TranslationUpdateEvent(
    val bookId: String,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val translatedText: String,
    val sourceLanguageName: String
)

private data class CachedEntry(
    val hash: Int,
    val text: String
)

private data class ChapterCacheBucket(
    var sourceLangCode: String = "",
    var sourceLangName: String = "",
    val entries: ConcurrentHashMap<Int, CachedEntry> = ConcurrentHashMap()
)

/**
 * Pure Kotlin helper functions for translation priority ordering, language script heuristics,
 * TTS text source resolution, and bilingual slice pairing (100% JVM unit-testable).
 */
object BookTranslationLogic {

    private val VIETNAMESE_SPECIFIC_CHARS = setOf(
        'ă', 'â', 'đ', 'ê', 'ô', 'ơ', 'ư',
        'Ă', 'Â', 'Đ', 'Ê', 'Ô', 'Ơ', 'Ư',
        'á', 'à', 'ả', 'ã', 'ạ', 'ấ', 'ầ', 'ẩ', 'ẫ', 'ậ', 'ắ', 'ằ', 'ẳ', 'ẵ', 'ặ',
        'é', 'è', 'ẻ', 'ẽ', 'ẹ', 'ế', 'ề', 'ể', 'ễ', 'ệ',
        'í', 'ì', 'ỉ', 'ĩ', 'ị',
        'ó', 'ò', 'ỏ', 'õ', 'ọ', 'ố', 'ồ', 'ổ', 'ỗ', 'ộ', 'ớ', 'ờ', 'ở', 'ỡ', 'ợ',
        'ú', 'ù', 'ủ', 'ũ', 'ụ', 'ứ', 'ừ', 'ử', 'ữ', 'ự',
        'ý', 'ỳ', 'ỷ', 'ỹ', 'ỵ'
    )

    /**
     * Builds the deduplicated translation order:
     * 1. Current visible page paragraphs FIRST (so screen updates immediately).
     * 2. Next 1–2 prefetch pages SECOND (background cache warm-up for instant page turns).
     */
    fun buildPriorityOrder(
        totalParagraphs: Int,
        priorityRange: IntRange,
        prefetchRange: IntRange
    ): List<Int> {
        if (totalParagraphs <= 0) return emptyList()
        val maxIdx = totalParagraphs - 1
        val result = LinkedHashSet<Int>()
        val pStart = priorityRange.first.coerceIn(0, maxIdx)
        val pEnd = priorityRange.last.coerceIn(pStart, maxIdx)
        for (i in pStart..pEnd) {
            result.add(i)
        }
        if (!prefetchRange.isEmpty()) {
            val preStart = prefetchRange.first.coerceIn(0, maxIdx)
            val preEnd = prefetchRange.last.coerceIn(preStart, maxIdx)
            for (i in preStart..preEnd) {
                result.add(i)
            }
        }
        return result.toList()
    }

    /**
     * Resolves the exact text that TTS (VieNeu-TTS / System TTS) must speak for a paragraph:
     * - Image blocks (`[[IMG:...]]`) always return empty string (skipped).
     * - `OFF` mode: speaks the original text on screen.
     * - `REPLACE` mode: speaks the Vietnamese translation directly.
     * - `BILINGUAL` mode: filters out the foreign original and speaks ONLY the Vietnamese translation.
     */
    fun resolveTtsTextForMode(
        originalParagraph: String,
        translatedParagraph: String?,
        mode: ReaderTranslationMode
    ): String {
        val trimmedOriginal = originalParagraph.trim()
        if (trimmedOriginal.isEmpty() || ReaderMediaToken.isImageParagraph(trimmedOriginal)) {
            return ""
        }
        return when (mode) {
            ReaderTranslationMode.OFF -> trimmedOriginal
            ReaderTranslationMode.REPLACE,
            ReaderTranslationMode.BILINGUAL -> {
                translatedParagraph?.trim()?.takeIf { it.isNotEmpty() } ?: trimmedOriginal
            }
        }
    }

    /**
     * Fast Unicode script heuristic fallback when ML Kit Language ID returns "und"
     * or when checking whether a book is already written in Vietnamese.
     */
    fun detectLanguageHeuristic(sampleText: String): DetectedLanguageInfo {
        val clean = sampleText.trim()
        if (clean.isEmpty()) {
            return DetectedLanguageInfo(TranslateLanguage.ENGLISH, "Tiếng Anh", isVietnamese = false)
        }
        var letters = 0
        var vietChars = 0
        var cjkHan = 0
        var kana = 0
        var hangul = 0
        var cyrillic = 0
        var thai = 0

        for (ch in clean) {
            if (!ch.isLetter()) continue
            letters++
            val code = ch.code
            when {
                ch in VIETNAMESE_SPECIFIC_CHARS -> vietChars++
                code in 0x3040..0x30FF -> kana++
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF -> hangul++
                code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> cjkHan++
                code in 0x0400..0x04FF -> cyrillic++
                code in 0x0E00..0x0E7F -> thai++
            }
        }
        if (letters == 0) {
            return DetectedLanguageInfo(TranslateLanguage.ENGLISH, "Tiếng Anh", isVietnamese = false)
        }
        val vietRatio = vietChars.toFloat() / letters.toFloat()
        if (vietChars >= 4 && vietRatio >= 0.08f) {
            return DetectedLanguageInfo(null, "Tiếng Việt", isVietnamese = true)
        }
        if (kana >= 3 && (kana + cjkHan) >= letters * 0.25f) {
            return DetectedLanguageInfo(TranslateLanguage.JAPANESE, "Tiếng Nhật", isVietnamese = false)
        }
        if (hangul >= 3 && hangul >= letters * 0.25f) {
            return DetectedLanguageInfo(TranslateLanguage.KOREAN, "Tiếng Hàn", isVietnamese = false)
        }
        if (cjkHan >= 4 && cjkHan >= letters * 0.25f) {
            return DetectedLanguageInfo(TranslateLanguage.CHINESE, "Tiếng Trung", isVietnamese = false)
        }
        if (cyrillic >= 4 && cyrillic >= letters * 0.30f) {
            return DetectedLanguageInfo(TranslateLanguage.RUSSIAN, "Tiếng Nga", isVietnamese = false)
        }
        if (thai >= 4 && thai >= letters * 0.30f) {
            return DetectedLanguageInfo(TranslateLanguage.THAI, "Tiếng Thái", isVietnamese = false)
        }
        return DetectedLanguageInfo(TranslateLanguage.ENGLISH, "Tiếng Anh", isVietnamese = false)
    }

    fun friendlyLanguageName(languageCode: String): String {
        return when (languageCode.lowercase(Locale.ROOT).substringBefore('-')) {
            "en" -> "Tiếng Anh"
            "zh" -> "Tiếng Trung"
            "ja" -> "Tiếng Nhật"
            "ko" -> "Tiếng Hàn"
            "fr" -> "Tiếng Pháp"
            "de" -> "Tiếng Đức"
            "es" -> "Tiếng Tây Ban Nha"
            "ru" -> "Tiếng Nga"
            "th" -> "Tiếng Thái"
            "it" -> "Tiếng Ý"
            "pt" -> "Tiếng Bồ Đào Nha"
            "id" -> "Tiếng Indonesia"
            "ar" -> "Tiếng Ả Rập"
            "hi" -> "Tiếng Hindi"
            "vi" -> "Tiếng Việt"
            else -> languageCode.uppercase(Locale.ROOT)
        }
    }

    /**
     * When a very long paragraph is split across multiple horizontal pages in Bilingual mode,
     * split the Vietnamese translation proportionally on word boundaries so each page slice
     * shows its matching Vietnamese segment cleanly underneath.
     */
    fun sliceTranslatedTextProportionally(
        translatedText: String,
        originalSliceStartRatio: Float,
        originalSliceEndRatio: Float
    ): String {
        val clean = translatedText.trim()
        if (clean.isEmpty()) return ""
        val startR = originalSliceStartRatio.coerceIn(0f, 1f)
        val endR = originalSliceEndRatio.coerceIn(startR, 1f)
        if (startR <= 0.01f && endR >= 0.99f) return clean

        val len = clean.length
        var startIdx = (len * startR).toInt().coerceIn(0, len)
        var endIdx = (len * endR).toInt().coerceIn(startIdx, len)

        if (startIdx > 0 && startIdx < len) {
            val nextSpace = clean.indexOf(' ', startIdx)
            val prevSpace = clean.lastIndexOf(' ', startIdx)
            startIdx = when {
                nextSpace in startIdx..(startIdx + 12) -> nextSpace + 1
                prevSpace in (startIdx - 12).coerceAtLeast(0)..startIdx -> prevSpace + 1
                else -> startIdx
            }.coerceIn(0, len)
        }
        if (endIdx < len && endIdx > startIdx) {
            val nextSpace = clean.indexOf(' ', endIdx)
            val prevSpace = clean.lastIndexOf(' ', endIdx)
            endIdx = when {
                nextSpace in endIdx..(endIdx + 12) -> nextSpace
                prevSpace > startIdx -> prevSpace
                else -> endIdx
            }.coerceIn(startIdx, len)
        }
        return clean.substring(startIdx, endIdx).trim()
    }
}

/**
 * Disk-backed + in-memory per-book translation cache (`filesDir/book_library/books/{bookId}/translations/`).
 * Keeps page flips instantaneous across sessions and lets both UI & background AudioService share translations.
 */
class BookTranslationCacheStore(
    private val libraryRootDir: File
) {
    private val memoryChapters = ConcurrentHashMap<String, ChapterCacheBucket>()
    private val memoryBookLanguages = ConcurrentHashMap<String, DetectedLanguageInfo>()

    private fun chapterKey(bookId: String, chapterIndex: Int): String = "${bookId}__c${chapterIndex}"

    private fun bookTranslationsDir(bookId: String): File {
        return File(File(File(libraryRootDir, "books"), bookId), "translations")
    }

    private fun chapterCacheFile(bookId: String, chapterIndex: Int): File {
        return File(bookTranslationsDir(bookId), "chap_${chapterIndex}.cache")
    }

    private fun bookLanguageMetaFile(bookId: String): File {
        return File(bookTranslationsDir(bookId), "detected_lang.cache")
    }

    private fun escapeField(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeField(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> sb.append(raw[i + 1])
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    fun getDetectedBookLanguage(bookId: String): DetectedLanguageInfo? {
        memoryBookLanguages[bookId]?.let { return it }
        val file = bookLanguageMetaFile(bookId)
        if (!file.exists()) return null
        return runCatching {
            val parts = file.readText(Charsets.UTF_8).trim().split('\t')
            if (parts.size < 3) return null
            val isVi = parts[0] == "1"
            val code = unescapeField(parts[1]).takeIf { it.isNotBlank() }
            val name = unescapeField(parts[2]).ifBlank {
                if (isVi) "Tiếng Việt" else BookTranslationLogic.friendlyLanguageName(code ?: "en")
            }
            DetectedLanguageInfo(code, name, isVi).also {
                memoryBookLanguages[bookId] = it
            }
        }.getOrNull()
    }

    fun saveDetectedBookLanguage(bookId: String, info: DetectedLanguageInfo) {
        memoryBookLanguages[bookId] = info
        runCatching {
            val dir = bookTranslationsDir(bookId)
            dir.mkdirs()
            val payload = "${if (info.isVietnamese) "1" else "0"}\t${escapeField(info.mlKitLanguageCode ?: "")}\t${escapeField(info.displayName)}"
            bookLanguageMetaFile(bookId).writeText(payload, Charsets.UTF_8)
        }
    }

    private fun getOrLoadBucket(bookId: String, chapterIndex: Int): ChapterCacheBucket {
        val key = chapterKey(bookId, chapterIndex)
        memoryChapters[key]?.let { return it }

        val bucket = ChapterCacheBucket()
        val file = chapterCacheFile(bookId, chapterIndex)
        if (file.exists()) {
            runCatching {
                file.useLines(Charsets.UTF_8) { lines ->
                    lines.forEach { line ->
                        if (line.startsWith("#META\t")) {
                            val meta = line.split('\t')
                            if (meta.size >= 3) {
                                bucket.sourceLangCode = unescapeField(meta[1])
                                bucket.sourceLangName = unescapeField(meta[2])
                            }
                        } else if (line.isNotBlank()) {
                            val parts = line.split('\t', limit = 3)
                            if (parts.size == 3) {
                                val idx = parts[0].toIntOrNull()
                                val hash = parts[1].toIntOrNull()
                                val text = unescapeField(parts[2])
                                if (idx != null && hash != null && text.isNotBlank()) {
                                    bucket.entries[idx] = CachedEntry(hash, text)
                                }
                            }
                        }
                    }
                }
            }
        }
        val existing = memoryChapters.putIfAbsent(key, bucket)
        return existing ?: bucket
    }

    fun loadCachedChapterMap(
        bookId: String,
        chapterIndex: Int,
        paragraphs: List<String>
    ): Map<Int, String> {
        val bucket = getOrLoadBucket(bookId, chapterIndex)
        val result = LinkedHashMap<Int, String>(bucket.entries.size)
        for (i in paragraphs.indices) {
            val entry = bucket.entries[i] ?: continue
            if (entry.hash == paragraphs[i].trim().hashCode() && entry.text.isNotBlank()) {
                result[i] = entry.text
            }
        }
        return result
    }

    fun getCachedParagraph(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        originalText: String
    ): String? {
        val trimmed = originalText.trim()
        if (trimmed.isEmpty()) return null
        val bucket = getOrLoadBucket(bookId, chapterIndex)
        val entry = bucket.entries[paragraphIndex] ?: return null
        return if (entry.hash == trimmed.hashCode() && entry.text.isNotBlank()) {
            entry.text
        } else {
            null
        }
    }

    fun putCachedParagraph(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        originalText: String,
        translatedText: String,
        sourceLangCode: String,
        sourceLangName: String
    ) {
        val trimmedOrig = originalText.trim()
        val trimmedTrans = translatedText.trim()
        if (trimmedOrig.isEmpty() || trimmedTrans.isEmpty()) return
        val bucket = getOrLoadBucket(bookId, chapterIndex)
        bucket.sourceLangCode = sourceLangCode
        bucket.sourceLangName = sourceLangName
        bucket.entries[paragraphIndex] = CachedEntry(trimmedOrig.hashCode(), trimmedTrans)
    }

    @Synchronized
    fun flushChapterToDisk(bookId: String, chapterIndex: Int) {
        val bucket = memoryChapters[chapterKey(bookId, chapterIndex)] ?: return
        if (bucket.entries.isEmpty()) return
        runCatching {
            val dir = bookTranslationsDir(bookId)
            dir.mkdirs()
            val sb = StringBuilder(bucket.entries.size * 128)
            sb.append("#META\t")
                .append(escapeField(bucket.sourceLangCode))
                .append('\t')
                .append(escapeField(bucket.sourceLangName))
                .append('\n')
            bucket.entries.entries
                .sortedBy { it.key }
                .forEach { (idx, entry) ->
                    sb.append(idx)
                        .append('\t')
                        .append(entry.hash)
                        .append('\t')
                        .append(escapeField(entry.text))
                        .append('\n')
                }
            val target = chapterCacheFile(bookId, chapterIndex)
            val tmp = File(dir, "chap_${chapterIndex}.cache.tmp")
            tmp.writeText(sb.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    fun clearBookCache(bookId: String) {
        memoryBookLanguages.remove(bookId)
        val prefix = "${bookId}__c"
        memoryChapters.keys.filter { it.startsWith(prefix) }.forEach { memoryChapters.remove(it) }
        runCatching { bookTranslationsDir(bookId).deleteRecursively() }
    }
}

/**
 * Singleton On-Device ML Kit Translation Engine & Cache Coordinator.
 * Shared across `BookLibraryViewModel` (Reader UI) and `BookAudioPlaybackService` (VieNeu-TTS / System TTS).
 */
object BookTranslationManager {
    private const val TAG = "BookTranslationManager"

    @Volatile
    private var cacheStore: BookTranslationCacheStore? = null

    private val translators = ConcurrentHashMap<String, Translator>()
    private val verifiedDownloadedModels = ConcurrentHashMap.newKeySet<String>()
    private val modelDownloadMutex = Mutex()
    private val translateMutex = Mutex()

    private val _translationUpdates = MutableSharedFlow<TranslationUpdateEvent>(
        replay = 0,
        extraBufferCapacity = 64
    )
    val translationUpdates: SharedFlow<TranslationUpdateEvent> = _translationUpdates.asSharedFlow()

    private fun store(context: Context): BookTranslationCacheStore {
        val existing = cacheStore
        if (existing != null) return existing
        val created = BookTranslationCacheStore(
            File(context.applicationContext.filesDir, "book_library")
        )
        cacheStore = created
        return created
    }

    fun loadCachedChapterTranslations(
        context: Context,
        bookId: String,
        chapterIndex: Int,
        paragraphs: List<String>
    ): Map<Int, String> {
        return store(context).loadCachedChapterMap(bookId, chapterIndex, paragraphs)
    }

    fun getCachedParagraph(
        context: Context,
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        originalText: String
    ): String? {
        return store(context).getCachedParagraph(bookId, chapterIndex, paragraphIndex, originalText)
    }

    fun getCachedBookLanguage(context: Context, bookId: String): DetectedLanguageInfo? {
        return store(context).getDetectedBookLanguage(bookId)
    }

    /**
     * Auto-detects the source language of the chapter using Google ML Kit Language Identification
     * with Unicode script fallback. Results are cached per book for instant reuse.
     */
    suspend fun detectOrLoadSourceLanguage(
        context: Context,
        bookId: String,
        paragraphs: List<String>
    ): DetectedLanguageInfo = withContext(Dispatchers.IO) {
        val s = store(context)
        val cached = s.getDetectedBookLanguage(bookId)
        if (cached != null) return@withContext cached

        val sample = paragraphs
            .asSequence()
            .map { it.trim() }
            .filter { it.length >= 12 && !ReaderMediaToken.isImageParagraph(it) }
            .take(6)
            .joinToString("\n")
            .take(750)

        if (sample.isBlank()) {
            return@withContext DetectedLanguageInfo(
                mlKitLanguageCode = TranslateLanguage.ENGLISH,
                displayName = "Tiếng Anh",
                isVietnamese = false
            )
        }

        // Quick heuristic check for clearly Vietnamese text before invoking ML Kit
        val heuristic = BookTranslationLogic.detectLanguageHeuristic(sample)
        if (heuristic.isVietnamese) {
            s.saveDetectedBookLanguage(bookId, heuristic)
            return@withContext heuristic
        }

        val detected = runCatching {
            val identifier = LanguageIdentification.getClient(
                LanguageIdentificationOptions.Builder()
                    .setConfidenceThreshold(0.35f)
                    .build()
            )
            try {
                val rawTag = identifier.identifyLanguage(sample).awaitTask()
                when {
                    rawTag == "vi" -> DetectedLanguageInfo(null, "Tiếng Việt", isVietnamese = true)
                    rawTag == "und" || rawTag.isBlank() -> heuristic
                    else -> {
                        val mlKitLang = TranslateLanguage.fromLanguageTag(rawTag)
                        if (mlKitLang != null && mlKitLang != TranslateLanguage.VIETNAMESE) {
                            DetectedLanguageInfo(
                                mlKitLanguageCode = mlKitLang,
                                displayName = BookTranslationLogic.friendlyLanguageName(mlKitLang),
                                isVietnamese = false
                            )
                        } else {
                            heuristic
                        }
                    }
                }
            } finally {
                runCatching { identifier.close() }
            }
        }.getOrElse { err ->
            Log.w(TAG, "ML Kit Language ID failed, using heuristic fallback: ${err.message}")
            heuristic
        }

        s.saveDetectedBookLanguage(bookId, detected)
        detected
    }

    private fun getOrCreateTranslator(sourceLanguageCode: String): Translator {
        return translators.computeIfAbsent(sourceLanguageCode) { src ->
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(TranslateLanguage.VIETNAMESE)
                .build()
            Translation.getClient(options)
        }
    }

    /**
     * Ensures the offline ML Kit translation model for [sourceLanguageCode] -> Vietnamese is downloaded.
     * Emits [onStatusChanged] with `DownloadingModel` ONLY if a download is actually needed.
     */
    suspend fun ensureModelReady(
        sourceInfo: DetectedLanguageInfo,
        onStatusChanged: (ReaderTranslationStatus) -> Unit = {}
    ): Translator? {
        val srcCode = sourceInfo.mlKitLanguageCode ?: return null
        if (sourceInfo.isVietnamese || srcCode == TranslateLanguage.VIETNAMESE) return null

        val translator = getOrCreateTranslator(srcCode)
        if (verifiedDownloadedModels.contains(srcCode)) {
            return translator
        }

        return modelDownloadMutex.withLock {
            if (verifiedDownloadedModels.contains(srcCode)) {
                return@withLock translator
            }
            val remoteManager = RemoteModelManager.getInstance()
            val srcModel = TranslateRemoteModel.Builder(srcCode).build()
            val viModel = TranslateRemoteModel.Builder(TranslateLanguage.VIETNAMESE).build()

            val srcReady = runCatching { remoteManager.isModelDownloaded(srcModel).awaitTask() }
                .getOrDefault(false)
            val viReady = runCatching { remoteManager.isModelDownloaded(viModel).awaitTask() }
                .getOrDefault(false)

            if (!srcReady || !viReady) {
                onStatusChanged(ReaderTranslationStatus.DownloadingModel(sourceInfo.displayName))
            }

            // Allow downloading on either Wi-Fi or mobile data so first-time translation never hangs
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).awaitTask()
            verifiedDownloadedModels.add(srcCode)
            translator
        }
    }

    /**
     * Translates the visible page FIRST, then prefetches the next 1–2 pages in background,
     * persisting results to the per-book disk cache for instant subsequent page turns.
     */
    suspend fun translateWindowPrioritized(
        context: Context,
        bookId: String,
        chapterIndex: Int,
        paragraphs: List<String>,
        priorityRange: IntRange,
        prefetchRange: IntRange,
        onStatusChanged: (ReaderTranslationStatus) -> Unit,
        onParagraphTranslated: (Int, String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (paragraphs.isEmpty()) {
            onStatusChanged(ReaderTranslationStatus.Idle)
            return@withContext
        }

        val s = store(context)
        val cachedLang = s.getDetectedBookLanguage(bookId)
        if (cachedLang == null) {
            onStatusChanged(ReaderTranslationStatus.DetectingLanguage)
        }
        val langInfo = detectOrLoadSourceLanguage(context, bookId, paragraphs)
        if (langInfo.isVietnamese || langInfo.mlKitLanguageCode == null) {
            onStatusChanged(ReaderTranslationStatus.AlreadyVietnamese)
            return@withContext
        }

        val orderedIndices = BookTranslationLogic.buildPriorityOrder(
            totalParagraphs = paragraphs.size,
            priorityRange = priorityRange,
            prefetchRange = prefetchRange
        )
        val missingIndices = orderedIndices.filter { idx ->
            val raw = paragraphs[idx].trim()
            raw.isNotEmpty() &&
                !ReaderMediaToken.isImageParagraph(raw) &&
                s.getCachedParagraph(bookId, chapterIndex, idx, raw) == null
        }

        if (missingIndices.isEmpty()) {
            onStatusChanged(ReaderTranslationStatus.Ready(langInfo.displayName))
            return@withContext
        }

        val translator = try {
            ensureModelReady(langInfo, onStatusChanged)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to download ML Kit translation model", t)
            onStatusChanged(
                ReaderTranslationStatus.Error(
                    "Không tải được gói dịch ${langInfo.displayName}. Kiểm tra kết nối mạng ở lần dùng đầu."
                )
            )
            return@withContext
        } ?: return@withContext

        val prioritySet = priorityRange.toSet()
        val priorityMissingCount = missingIndices.count { it in prioritySet }
        var completedPriority = 0
        var dirty = false
        var flushedPriority = false

        if (priorityMissingCount > 0) {
            onStatusChanged(
                ReaderTranslationStatus.Translating(
                    sourceLanguageName = langInfo.displayName,
                    completed = 0,
                    total = priorityMissingCount
                )
            )
        }

        for (idx in missingIndices) {
            val raw = paragraphs[idx].trim()
            if (raw.isEmpty() || ReaderMediaToken.isImageParagraph(raw)) continue

            // Re-check cache in case background TTS already translated this paragraph
            val alreadyCached = s.getCachedParagraph(bookId, chapterIndex, idx, raw)
            val translated = if (alreadyCached != null) {
                alreadyCached
            } else {
                val res = runCatching {
                    translateMutex.withLock {
                        translator.translate(raw).awaitTask()
                    }
                }.getOrNull()?.trim()

                if (!res.isNullOrEmpty()) {
                    s.putCachedParagraph(
                        bookId = bookId,
                        chapterIndex = chapterIndex,
                        paragraphIndex = idx,
                        originalText = raw,
                        translatedText = res,
                        sourceLangCode = langInfo.mlKitLanguageCode,
                        sourceLangName = langInfo.displayName
                    )
                    dirty = true
                    res
                } else {
                    null
                }
            }

            if (translated != null) {
                onParagraphTranslated(idx, translated)
                _translationUpdates.tryEmit(
                    TranslationUpdateEvent(
                        bookId = bookId,
                        chapterIndex = chapterIndex,
                        paragraphIndex = idx,
                        translatedText = translated,
                        sourceLanguageName = langInfo.displayName
                    )
                )
            }

            if (idx in prioritySet) {
                completedPriority++
                if (completedPriority < priorityMissingCount) {
                    onStatusChanged(
                        ReaderTranslationStatus.Translating(
                            sourceLanguageName = langInfo.displayName,
                            completed = completedPriority,
                            total = priorityMissingCount
                        )
                    )
                } else if (!flushedPriority) {
                    flushedPriority = true
                    if (dirty) {
                        s.flushChapterToDisk(bookId, chapterIndex)
                        dirty = false
                    }
                    onStatusChanged(ReaderTranslationStatus.Ready(langInfo.displayName))
                }
            }
        }

        if (dirty) {
            s.flushChapterToDisk(bookId, chapterIndex)
        }
        onStatusChanged(ReaderTranslationStatus.Ready(langInfo.displayName))
    }

    /**
     * Used by `BookAudioPlaybackService` (VieNeu-TTS & System TTS) to fetch the Vietnamese
     * translation for a paragraph (reading from cache instantaneously, or translating on-device
     * on demand if the service auto-advanced ahead of the UI).
     */
    suspend fun getOrTranslateParagraphForTts(
        context: Context,
        bookId: String,
        chapterIndex: Int,
        paragraphs: List<String>,
        paragraphIndex: Int
    ): String = withContext(Dispatchers.IO) {
        val raw = paragraphs.getOrNull(paragraphIndex)?.trim().orEmpty()
        if (raw.isEmpty() || ReaderMediaToken.isImageParagraph(raw)) return@withContext ""

        val s = store(context)
        s.getCachedParagraph(bookId, chapterIndex, paragraphIndex, raw)?.let { return@withContext it }

        val langInfo = detectOrLoadSourceLanguage(context, bookId, paragraphs)
        if (langInfo.isVietnamese || langInfo.mlKitLanguageCode == null) {
            return@withContext raw
        }

        val translator = runCatching { ensureModelReady(langInfo) }.getOrNull()
            ?: return@withContext raw

        val translated = runCatching {
            translateMutex.withLock {
                translator.translate(raw).awaitTask()
            }
        }.getOrNull()?.trim()

        if (!translated.isNullOrEmpty()) {
            s.putCachedParagraph(
                bookId = bookId,
                chapterIndex = chapterIndex,
                paragraphIndex = paragraphIndex,
                originalText = raw,
                translatedText = translated,
                sourceLangCode = langInfo.mlKitLanguageCode,
                sourceLangName = langInfo.displayName
            )
            s.flushChapterToDisk(bookId, chapterIndex)
            _translationUpdates.tryEmit(
                TranslationUpdateEvent(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    paragraphIndex = paragraphIndex,
                    translatedText = translated,
                    sourceLanguageName = langInfo.displayName
                )
            )
            translated
        } else {
            raw
        }
    }

    /**
     * Translates a batch of paragraphs in-place for TTS streaming (e.g., VieNeu-TTS lookahead queue),
     * reusing cached values immediately and persisting any newly translated paragraphs.
     */
    suspend fun resolveBatchForTts(
        context: Context,
        bookId: String,
        chapterIndex: Int,
        paragraphs: List<String>,
        indices: IntRange
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (paragraphs.isEmpty() || indices.isEmpty()) return@withContext emptyMap()
        val s = store(context)
        val result = LinkedHashMap<Int, String>()
        val missing = mutableListOf<Int>()

        val start = indices.first.coerceIn(0, paragraphs.lastIndex)
        val end = indices.last.coerceIn(start, paragraphs.lastIndex)
        for (i in start..end) {
            val raw = paragraphs[i].trim()
            if (raw.isEmpty() || ReaderMediaToken.isImageParagraph(raw)) continue
            val cached = s.getCachedParagraph(bookId, chapterIndex, i, raw)
            if (cached != null) {
                result[i] = cached
            } else {
                missing.add(i)
            }
        }
        if (missing.isEmpty()) return@withContext result

        val langInfo = detectOrLoadSourceLanguage(context, bookId, paragraphs)
        if (langInfo.isVietnamese || langInfo.mlKitLanguageCode == null) {
            for (i in missing) {
                result[i] = paragraphs[i].trim()
            }
            return@withContext result
        }

        val translator = runCatching { ensureModelReady(langInfo) }.getOrNull()
        if (translator == null) {
            for (i in missing) {
                result[i] = paragraphs[i].trim()
            }
            return@withContext result
        }

        var dirty = false
        for (i in missing) {
            val raw = paragraphs[i].trim()
            val translated = runCatching {
                translateMutex.withLock {
                    translator.translate(raw).awaitTask()
                }
            }.getOrNull()?.trim()

            if (!translated.isNullOrEmpty()) {
                s.putCachedParagraph(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    paragraphIndex = i,
                    originalText = raw,
                    translatedText = translated,
                    sourceLangCode = langInfo.mlKitLanguageCode,
                    sourceLangName = langInfo.displayName
                )
                result[i] = translated
                dirty = true
                _translationUpdates.tryEmit(
                    TranslationUpdateEvent(
                        bookId = bookId,
                        chapterIndex = chapterIndex,
                        paragraphIndex = i,
                        translatedText = translated,
                        sourceLanguageName = langInfo.displayName
                    )
                )
            } else {
                result[i] = raw
            }
        }
        if (dirty) {
            s.flushChapterToDisk(bookId, chapterIndex)
        }
        result
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
