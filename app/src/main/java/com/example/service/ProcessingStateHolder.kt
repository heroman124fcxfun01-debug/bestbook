package com.example.service

import com.example.pipeline.CleaningOptions
import com.example.pipeline.EpubMetadata
import com.example.pipeline.ProcessingSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-scoped state holder bridging EpubCleanForegroundService and MainViewModel
 * so progress survives screen lock, backgrounding, and configuration changes.
 */
object ProcessingStateHolder {
    private val _snapshot = MutableStateFlow(ProcessingSnapshot())
    val snapshot: StateFlow<ProcessingSnapshot> = _snapshot.asStateFlow()

    @Volatile
    var pendingMetadata: EpubMetadata? = null

    @Volatile
    var pendingOptions: CleaningOptions = CleaningOptions()

    fun publish(newSnapshot: ProcessingSnapshot) {
        _snapshot.value = newSnapshot
    }

    fun updateActiveMetadata(metadata: EpubMetadata) {
        pendingMetadata = metadata
        _snapshot.update { current ->
            current.copy(
                metadata = metadata,
                workspace = current.workspace?.copy(
                    bookTitle = metadata.title,
                    bookAuthor = metadata.creator,
                    metadata = metadata
                )
            )
        }
    }

    fun toggleDiffAccepted(diffId: String) {
        _snapshot.update { current ->
            current.copy(
                diffs = current.diffs.map { item ->
                    if (item.id == diffId) item.copy(accepted = !item.accepted) else item
                }
            )
        }
    }

    fun setAllDiffsAccepted(accepted: Boolean) {
        _snapshot.update { current ->
            current.copy(
                diffs = current.diffs.map { it.copy(accepted = accepted) }
            )
        }
    }

    fun setRegenerateToc(enabled: Boolean) {
        _snapshot.update { current ->
            current.copy(regenerateToc = enabled)
        }
    }

    fun toggleGroupedSpellingSelected(fixId: String) {
        _snapshot.update { current ->
            current.copy(
                groupedSpellingFixes = current.groupedSpellingFixes.map { item ->
                    if (item.id == fixId) item.copy(selected = !item.selected) else item
                }
            )
        }
    }

    fun setAllGroupedSpellingSelected(selected: Boolean) {
        _snapshot.update { current ->
            current.copy(
                groupedSpellingFixes = current.groupedSpellingFixes.map { it.copy(selected = selected) }
            )
        }
    }

    fun toggleSuspiciousSuggestionAccepted(entryId: String) {
        _snapshot.update { current ->
            current.copy(
                suspiciousSentences = current.suspiciousSentences.map { item ->
                    if (item.id == entryId && !item.resolved && !item.suggestedSentence.isNullOrBlank()) {
                        item.copy(suggestionAccepted = !item.suggestionAccepted)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun setGroupSuspiciousSuggestionsAccepted(entryIds: Set<String>, accepted: Boolean) {
        _snapshot.update { current ->
            current.copy(
                suspiciousSentences = current.suspiciousSentences.map { item ->
                    if (item.id in entryIds && !item.resolved && !item.suggestedSentence.isNullOrBlank()) {
                        item.copy(suggestionAccepted = accepted)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun setAllSuspiciousSuggestionsAccepted(accepted: Boolean) {
        _snapshot.update { current ->
            current.copy(
                suspiciousSentences = current.suspiciousSentences.map { item ->
                    if (!item.resolved && !item.suggestedSentence.isNullOrBlank()) {
                        item.copy(suggestionAccepted = accepted)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun markSuspiciousEntriesResolved(resolvedUpdates: Map<String, Pair<String, String>>) {
        if (resolvedUpdates.isEmpty()) return
        _snapshot.update { current ->
            val updatedByLoc = HashMap<Pair<String, Int>, String>()
            val updatedSuspicious = current.suspiciousSentences.map { item ->
                val upd = resolvedUpdates[item.id]
                if (upd != null) {
                    updatedByLoc[item.chapterFileName to item.paragraphIndex] = upd.second
                    item.copy(
                        sentenceText = upd.first,
                        paragraphText = upd.second,
                        suggestionAccepted = false,
                        resolved = true
                    )
                } else {
                    item
                }
            }
            val updatedDiffs = if (updatedByLoc.isNotEmpty()) {
                current.diffs.map { diff ->
                    val newPara = updatedByLoc[diff.chapterFileName to diff.paragraphIndex]
                    if (newPara != null) diff.copy(afterText = newPara, accepted = true) else diff
                }
            } else {
                current.diffs
            }
            current.copy(
                suspiciousSentences = updatedSuspicious,
                diffs = updatedDiffs
            )
        }
    }

    fun updateSuspiciousSentence(
        entryId: String,
        updatedSentenceText: String,
        updatedParagraphText: String
    ) {
        _snapshot.update { current ->
            val target = current.suspiciousSentences.firstOrNull { it.id == entryId }
            val updatedSuspicious = current.suspiciousSentences.map { item ->
                if (item.id == entryId) {
                    item.copy(
                        sentenceText = updatedSentenceText,
                        paragraphText = updatedParagraphText,
                        suggestionAccepted = false,
                        resolved = true
                    )
                } else {
                    item
                }
            }
            val updatedDiffs = if (target != null) {
                current.diffs.map { diff ->
                    if (diff.chapterFileName == target.chapterFileName &&
                        diff.paragraphIndex == target.paragraphIndex
                    ) {
                        diff.copy(afterText = updatedParagraphText, accepted = true)
                    } else {
                        diff
                    }
                }
            } else {
                current.diffs
            }
            current.copy(
                suspiciousSentences = updatedSuspicious,
                diffs = updatedDiffs
            )
        }
    }

    fun reset() {
        pendingMetadata = null
        _snapshot.value = ProcessingSnapshot()
    }
}
