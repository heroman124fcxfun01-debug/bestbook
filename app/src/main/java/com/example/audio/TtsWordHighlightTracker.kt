package com.example.audio

import kotlin.math.roundToLong

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Đồng bộ vệt sáng từng chữ & chạm từ bất kỳ) ====================

/**
 * Pure Kotlin helper for exact word-by-word TTS highlight synchronization and
 * tap-anywhere exact-word playback resumption (without ever jumping back to paragraph start).
 */
object TtsWordHighlightTracker {

    data class WordSpan(
        val text: String,
        val startInParagraph: Int,
        val endInParagraph: Int,
        val weight: Float
    )

    data class TappedSliceResult(
        val snappedCharOffset: Int,
        val remainingText: String
    )

    /**
     * Snaps [tappedCharOffset] to the exact start of the tapped word inside [paragraph]
     * and returns the remaining paragraph suffix from that word onward.
     * Never jumps back to index 0 unless the tapped word actually begins at index 0.
     */
    fun extractSuffixFromTappedCharOffset(
        paragraph: String,
        tappedCharOffset: Int
    ): TappedSliceResult {
        if (paragraph.isEmpty() || tappedCharOffset <= 0) {
            return TappedSliceResult(0, paragraph)
        }
        val len = paragraph.length
        var idx = tappedCharOffset.coerceIn(0, len - 1)

        // If user tapped on whitespace or trailing punctuation, prefer the next word;
        // if at end of paragraph, fall back to the preceding word.
        if (!isWordCoreChar(paragraph[idx])) {
            var forward = idx
            while (forward < len && !isWordCoreChar(paragraph[forward])) {
                forward++
            }
            if (forward < len) {
                idx = forward
            } else {
                var backward = idx
                while (backward > 0 && !isWordCoreChar(paragraph[backward])) {
                    backward--
                }
                if (!isWordCoreChar(paragraph[backward])) {
                    return TappedSliceResult(0, paragraph)
                }
                idx = backward
            }
        }

        // Walk backward to the exact first character of this word
        var wordStart = idx
        while (wordStart > 0 && isWordMemberChar(paragraph, wordStart - 1)) {
            wordStart--
        }

        // Skip leading internal connector if any (e.g., stray leading '-' or '\'')
        while (wordStart < len && !isWordCoreChar(paragraph[wordStart])) {
            wordStart++
        }
        if (wordStart >= len) {
            return TappedSliceResult(0, paragraph)
        }

        return TappedSliceResult(
            snappedCharOffset = wordStart,
            remainingText = paragraph.substring(wordStart)
        )
    }

    /**
     * Locates [clauseOrSentence] inside [paragraph] starting at [searchFromOffset] so repeated
     * words or clauses in long paragraphs advance monotonically forward.
     * Returns an exclusive range [start, endExclusive) or null if not found.
     */
    fun locateClauseInParagraph(
        paragraph: String,
        clauseOrSentence: String,
        searchFromOffset: Int = 0
    ): IntRange? {
        val query = clauseOrSentence.trim()
        if (paragraph.isEmpty() || query.isEmpty()) return null
        val safeFrom = searchFromOffset.coerceIn(0, paragraph.length)

        // 1. Exact case-insensitive match from searchFromOffset
        val directForward = paragraph.indexOf(query, startIndex = safeFrom, ignoreCase = true)
        if (directForward >= 0) {
            return directForward until (directForward + query.length).coerceAtMost(paragraph.length)
        }

        // 2. Normalized whitespace / punctuation-tolerant prefix anchor match from searchFromOffset
        val queryWords = extractRawWords(query)
        if (queryWords.isNotEmpty()) {
            val anchor3 = queryWords.take(3).joinToString(" ")
            val anchor2 = queryWords.take(2).joinToString(" ")
            val anchor1 = queryWords.first()

            val startIdx = findWordAnchorIndex(paragraph, anchor3, safeFrom)
                ?: findWordAnchorIndex(paragraph, anchor2, safeFrom)
                ?: findWordAnchorIndex(paragraph, anchor1, safeFrom)
                ?: if (safeFrom > 0) {
                    // Fallback search from beginning only if forward search failed completely
                    paragraph.indexOf(query, startIndex = 0, ignoreCase = true).takeIf { it >= 0 }
                        ?: findWordAnchorIndex(paragraph, anchor2, 0)
                        ?: findWordAnchorIndex(paragraph, anchor1, 0)
                } else {
                    null
                }

            if (startIdx != null && startIdx >= 0) {
                val endIdx = estimateClauseEndIndex(paragraph, startIdx, queryWords)
                return startIdx until endIdx.coerceIn(startIdx + 1, paragraph.length)
            }
        }

        // 3. Last-resort global exact search
        if (safeFrom > 0) {
            val globalDirect = paragraph.indexOf(query, startIndex = 0, ignoreCase = true)
            if (globalDirect >= 0) {
                return globalDirect until (globalDirect + query.length).coerceAtMost(paragraph.length)
            }
        }
        return null
    }

    /**
     * Tokenizes [paragraph] within [startIndex, endExclusive) into individual [WordSpan] entries
     * with speech-duration weights (word length + natural punctuation pause weights).
     */
    fun extractWordSpans(
        paragraph: String,
        startIndex: Int = 0,
        endExclusive: Int = paragraph.length
    ): List<WordSpan> {
        if (paragraph.isEmpty()) return emptyList()
        val safeStart = startIndex.coerceIn(0, paragraph.length)
        val safeEnd = endExclusive.coerceIn(safeStart, paragraph.length)
        if (safeStart >= safeEnd) return emptyList()

        val spans = ArrayList<WordSpan>(16)
        var i = safeStart
        while (i < safeEnd) {
            if (!isWordCoreChar(paragraph[i])) {
                i++
                continue
            }
            val wordStart = i
            i++
            while (i < safeEnd && isWordMemberChar(paragraph, i)) {
                i++
            }
            // Trim any trailing hyphen/apostrophe not followed by a letter/digit
            var wordEnd = i
            while (wordEnd > wordStart && !isWordCoreChar(paragraph[wordEnd - 1])) {
                wordEnd--
            }
            if (wordEnd <= wordStart) continue

            // Measure immediate trailing punctuation pause weight before the next word
            var punctBonus = 0f
            var p = wordEnd
            while (p < safeEnd && !isWordCoreChar(paragraph[p])) {
                when (paragraph[p]) {
                    ',' -> punctBonus = maxOf(punctBonus, 1.35f)
                    ';', ':' -> punctBonus = maxOf(punctBonus, 1.85f)
                    '.', '!', '?', '…' -> punctBonus = maxOf(punctBonus, 2.25f)
                    '—', '–' -> punctBonus = maxOf(punctBonus, 1.40f)
                }
                p++
            }

            val wordText = paragraph.substring(wordStart, wordEnd)
            val baseWeight = 0.90f + (wordText.length.coerceAtMost(10) * 0.34f)
            spans.add(
                WordSpan(
                    text = wordText,
                    startInParagraph = wordStart,
                    endInParagraph = wordEnd,
                    weight = baseWeight + punctBonus
                )
            )
        }
        return spans
    }

    /**
     * Resolves the single active [WordSpan] at [progressFraction] in [0f, 1f], weighted by
     * spoken syllable length and punctuation pauses.
     */
    fun resolveWordSpanAtProgress(
        spans: List<WordSpan>,
        progressFraction: Float
    ): WordSpan? {
        val localIdx = resolveWordIndexAtProgress(spans, progressFraction)
        return spans.getOrNull(localIdx)
    }

    /**
     * Resolves the 0-based local index inside [spans] corresponding to [progressFraction] in [0f..1f]
     * using weighted spoken-syllable timing (Vietnamese tone/length weighted).
     */
    fun resolveWordIndexAtProgress(
        spans: List<WordSpan>,
        progressFraction: Float
    ): Int {
        if (spans.isEmpty()) return -1
        if (spans.size == 1) return 0
        val clamped = progressFraction.coerceIn(0f, 1f)
        if (clamped <= 0.001f) return 0
        if (clamped >= 0.999f) return spans.lastIndex

        var totalWeight = 0f
        for (s in spans) {
            totalWeight += s.weight.coerceAtLeast(0.2f)
        }
        if (totalWeight <= 0f) return 0

        val target = clamped * totalWeight
        var accum = 0f
        for (idx in spans.indices) {
            accum += spans[idx].weight.coerceAtLeast(0.2f)
            if (target < accum) return idx
        }
        return spans.lastIndex
    }

    /**
     * Resolves the single active [WordSpan] corresponding to a character index reported by
     * Android System TTS `UtteranceProgressListener.onRangeStart(start, end)`.
     */
    fun resolveWordSpanByRelativeCharIndex(
        spans: List<WordSpan>,
        sentenceStartInParagraph: Int,
        relativeCharStart: Int
    ): WordSpan? {
        if (spans.isEmpty()) return null
        val absChar = sentenceStartInParagraph + relativeCharStart.coerceAtLeast(0)
        return spans.firstOrNull { absChar in it.startInParagraph until it.endInParagraph }
            ?: spans.firstOrNull { it.startInParagraph >= absChar }
            ?: spans.last()
    }

    /**
     * Estimates spoken duration (ms) for System TTS fallback when `onRangeStart` is unavailable.
     */
    fun estimateUtteranceDurationMs(
        spans: List<WordSpan>,
        speechRate: Float
    ): Long {
        if (spans.isEmpty()) return 300L
        val safeRate = speechRate.coerceIn(0.55f, 2.5f)
        var totalWeight = 0f
        for (s in spans) {
            totalWeight += s.weight.coerceAtLeast(0.5f)
        }
        // Calibrated to natural Vietnamese TTS (~135 ms per weight unit at 1.0x -> ~290 ms/word)
        val rawMs = (totalWeight * 135f / safeRate).roundToLong()
        return rawMs.coerceIn(220L, 60_000L)
    }

    private fun isWordCoreChar(ch: Char): Boolean {
        return ch.isLetterOrDigit()
    }

    private fun isWordMemberChar(text: String, index: Int): Boolean {
        val ch = text[index]
        if (ch.isLetterOrDigit()) return true
        if ((ch == '\'' || ch == '’' || ch == '-') && index > 0 && index + 1 < text.length) {
            return text[index - 1].isLetterOrDigit() && text[index + 1].isLetterOrDigit()
        }
        return false
    }

    private fun extractRawWords(text: String): List<String> {
        val words = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            if (!isWordCoreChar(text[i])) {
                i++
                continue
            }
            val start = i
            i++
            while (i < text.length && isWordMemberChar(text, i)) {
                i++
            }
            var end = i
            while (end > start && !isWordCoreChar(text[end - 1])) {
                end--
            }
            if (end > start) {
                words.add(text.substring(start, end))
            }
        }
        return words
    }

    private fun findWordAnchorIndex(paragraph: String, anchor: String, startIndex: Int): Int? {
        if (anchor.isBlank()) return null
        val idx = paragraph.indexOf(anchor, startIndex = startIndex, ignoreCase = true)
        return idx.takeIf { it >= 0 }
    }

    private fun estimateClauseEndIndex(
        paragraph: String,
        startIdx: Int,
        queryWords: List<String>
    ): Int {
        val targetWordCount = queryWords.size.coerceAtLeast(1)
        var wordsSeen = 0
        var i = startIdx
        var lastWordEnd = startIdx
        while (i < paragraph.length && wordsSeen < targetWordCount) {
            while (i < paragraph.length && !isWordCoreChar(paragraph[i])) {
                i++
            }
            if (i >= paragraph.length) break
            while (i < paragraph.length && isWordMemberChar(paragraph, i)) {
                i++
            }
            lastWordEnd = i
            wordsSeen++
        }
        // Include immediate trailing punctuation attached to the final word
        while (lastWordEnd < paragraph.length && paragraph[lastWordEnd] in charArrayOf('.', ',', '!', '?', ';', ':', '…', '"', '”', '’', ')')) {
            lastWordEnd++
        }
        return lastWordEnd.coerceAtLeast((startIdx + 1).coerceAtMost(paragraph.length))
    }
}
