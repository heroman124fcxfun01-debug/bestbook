package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room table backing local reading progress, bookmarks, and cloud sync timestamps
 * keyed by the book's MD5 content identifier.
 */
@Entity(tableName = "reading_progress")
data class ReadingProgressEntity(
    @PrimaryKey
    val bookMd5: String,
    val localBookId: String,
    val title: String,
    val currentPage: Int,
    val currentParagraphIndex: Int = 0,
    val totalPages: Int,
    val bookmarksJson: String = "[]",
    val timestamp: Long
)
