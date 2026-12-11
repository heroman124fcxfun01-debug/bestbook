package com.example.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Shared constants for Cleanbook Cloud Sync across Google Drive, Dropbox, and WebDAV.
 */
object CloudSyncConstants {
    const val SYNC_FOLDER_NAME = "MyBookReader_Sync"
    const val PROGRESS_FILE_NAME = "reading_progress.json"
    const val BOOKTIFLO_ROOT_FOLDER = "BookTiflo"
    const val BOOKTIFLO_COLLECTIONS_FOLDER = "Bộ sưu tập"
    const val BOOKTIFLO_POSITIONS_FILE = "reading_positions.json"
    const val COLLECTION_MANIFEST_FILE = "manifest.json"
}

enum class CloudProviderType(val storageKey: String, val displayName: String) {
    NONE("none", "Chưa kết nối"),
    GOOGLE_DRIVE("google_drive", "Google Drive"),
    DROPBOX("dropbox", "Dropbox"),
    WEBDAV("webdav", "WebDAV");

    companion object {
        fun fromKey(key: String?): CloudProviderType {
            return entries.firstOrNull { it.storageKey == key } ?: NONE
        }
    }
}

/**
 * Unified metadata entry returned by [CloudSyncProvider.listFiles].
 */
data class CloudFileItem(
    val name: String,
    val modifiedTime: Long,
    val sizeBytes: Long = 0L,
    val remoteId: String? = null,
    val md5Checksum: String? = null,
    val isFolder: Boolean = false
)

/**
 * Common modular interface implemented by GoogleDriveProvider, DropboxProvider, and WebDavProvider.
 */
interface CloudSyncProvider {
    suspend fun isConnected(): Boolean
    suspend fun disconnect()
    suspend fun uploadFile(localFile: File, remoteFileName: String): Boolean
    suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean
    suspend fun listFiles(): List<CloudFileItem>
}

/**
 * Bookmark / reading note entry serialized inside `reading_progress.json`.
 */
data class BookBookmark(
    val id: String,
    val chapterIndex: Int,
    val paragraphIndex: Int = 0,
    val label: String,
    val note: String = "",
    val timestamp: Long
)

/**
 * Per-book progress & bookmarks record stored in `reading_progress.json`.
 */
data class BookReadingProgressItem(
    val bookMd5: String,
    val title: String,
    val currentPage: Int,
    val currentParagraphIndex: Int = 0,
    val totalPages: Int,
    val bookmarks: List<BookBookmark> = emptyList(),
    val timestamp: Long
)

/**
 * Root JSON schema for `reading_progress.json`.
 */
data class ReadingProgressPayload(
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis(),
    val books: List<BookReadingProgressItem> = emptyList()
) {
    fun toJsonString(): String {
        val booksArr = JSONArray()
        for (book in books) {
            val bmArr = JSONArray()
            for (bm in book.bookmarks) {
                bmArr.put(
                    JSONObject().apply {
                        put("id", bm.id)
                        put("chapterIndex", bm.chapterIndex)
                        put("paragraphIndex", bm.paragraphIndex)
                        put("label", bm.label)
                        put("note", bm.note)
                        put("timestamp", bm.timestamp)
                    }
                )
            }
            booksArr.put(
                JSONObject().apply {
                    put("md5", book.bookMd5)
                    put("title", book.title)
                    put("currentPage", book.currentPage)
                    put("currentParagraphIndex", book.currentParagraphIndex)
                    put("totalPages", book.totalPages)
                    put("bookmarks", bmArr)
                    put("timestamp", book.timestamp)
                }
            )
        }
        return JSONObject().apply {
            put("version", version)
            put("updatedAt", updatedAt)
            put("books", booksArr)
        }.toString(2)
    }

    companion object {
        fun fromJsonString(raw: String): ReadingProgressPayload {
            if (raw.isBlank()) return ReadingProgressPayload()
            return runCatching {
                val root = JSONObject(raw)
                val version = root.optInt("version", 1)
                val updatedAt = root.optLong("updatedAt", 0L)
                val arr = root.optJSONArray("books") ?: JSONArray()
                val items = ArrayList<BookReadingProgressItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val md5 = obj.optString("md5").ifBlank { obj.optString("bookMd5") }.trim()
                    if (md5.isEmpty()) continue
                    val bookmarks = parseBookmarksJsonArray(obj.optJSONArray("bookmarks"))
                    items.add(
                        BookReadingProgressItem(
                            bookMd5 = md5,
                            title = obj.optString("title").trim(),
                            currentPage = obj.optInt("currentPage", 0).coerceAtLeast(0),
                            currentParagraphIndex = obj.optInt("currentParagraphIndex", 0).coerceAtLeast(0),
                            totalPages = obj.optInt("totalPages", 1).coerceAtLeast(1),
                            bookmarks = bookmarks,
                            timestamp = obj.optLong("timestamp", 0L)
                        )
                    )
                }
                ReadingProgressPayload(
                    version = version,
                    updatedAt = updatedAt,
                    books = items
                )
            }.getOrDefault(ReadingProgressPayload())
        }

        fun serializeBookmarksJson(bookmarks: List<BookBookmark>): String {
            val arr = JSONArray()
            for (bm in bookmarks) {
                arr.put(
                    JSONObject().apply {
                        put("id", bm.id)
                        put("chapterIndex", bm.chapterIndex)
                        put("paragraphIndex", bm.paragraphIndex)
                        put("label", bm.label)
                        put("note", bm.note)
                        put("timestamp", bm.timestamp)
                    }
                )
            }
            return arr.toString()
        }

        fun parseBookmarksJson(rawJson: String): List<BookBookmark> {
            if (rawJson.isBlank()) return emptyList()
            return runCatching {
                parseBookmarksJsonArray(JSONArray(rawJson))
            }.getOrDefault(emptyList())
        }

        private fun parseBookmarksJsonArray(arr: JSONArray?): List<BookBookmark> {
            if (arr == null) return emptyList()
            val list = ArrayList<BookBookmark>(arr.length())
            for (i in 0 until arr.length()) {
                val bm = arr.optJSONObject(i) ?: continue
                val id = bm.optString("id").ifBlank { "bm_$i" }
                list.add(
                    BookBookmark(
                        id = id,
                        chapterIndex = bm.optInt("chapterIndex", 0).coerceAtLeast(0),
                        paragraphIndex = bm.optInt("paragraphIndex", 0).coerceAtLeast(0),
                        label = bm.optString("label"),
                        note = bm.optString("note"),
                        timestamp = bm.optLong("timestamp", 0L)
                    )
                )
            }
            return list
        }
    }
}

data class ProviderNotice(
    val message: String,
    val isError: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class SyncProgressSummary(
    val success: Boolean,
    val localUpdatedCount: Int = 0,
    val cloudUploadedCount: Int = 0,
    val totalTrackedBooks: Int = 0,
    val message: String
)

data class SyncBooksSummary(
    val success: Boolean,
    val uploadedCount: Int = 0,
    val downloadedCount: Int = 0,
    val skippedCount: Int = 0,
    val message: String
)

data class FullSyncSummary(
    val success: Boolean,
    val progressSummary: SyncProgressSummary,
    val booksSummary: SyncBooksSummary,
    val completedAtMillis: Long = System.currentTimeMillis()
)

enum class GoogleDriveJsonReportType {
    UPLOAD_JSON,
    DOWNLOAD_JSON
}

data class GoogleDriveJsonReportSection(
    val title: String,
    val items: List<String>
)

data class GoogleDriveJsonReport(
    val type: GoogleDriveJsonReportType,
    val title: String,
    val headline: String,
    val fileInfo: String = "",
    val sections: List<GoogleDriveJsonReportSection> = emptyList(),
    val footnote: String? = null,
    val hasChanges: Boolean = true
)

enum class GoogleDriveSyncItemDirection {
    UPLOAD_BOOK,
    DOWNLOAD_BOOK,
    SYNC_DATA_JSON
}

data class GoogleDriveSyncPlanItem(
    val id: String,
    val title: String,
    val remoteFileName: String,
    val sizeBytes: Long,
    val direction: GoogleDriveSyncItemDirection,
    val localBookId: String? = null,
    val localBookMd5: String? = null,
    val remoteFileId: String? = null,
    val detailSubtitle: String = "",
    val selectable: Boolean = true,
    val warningNote: String? = null
)

data class GoogleDriveSyncPlan(
    val items: List<GoogleDriveSyncPlanItem>,
    val alreadySyncedBooksCount: Int = 0,
    val totalLocalBooksCount: Int = 0,
    val totalRemoteBooksCount: Int = 0
) {
    val uploadBookItems: List<GoogleDriveSyncPlanItem>
        get() = items.filter { it.direction == GoogleDriveSyncItemDirection.UPLOAD_BOOK }

    val downloadBookItems: List<GoogleDriveSyncPlanItem>
        get() = items.filter { it.direction == GoogleDriveSyncItemDirection.DOWNLOAD_BOOK }

    val selectableItems: List<GoogleDriveSyncPlanItem>
        get() = items.filter { it.selectable }
}

data class GoogleDriveSyncTransferProgress(
    val currentIndex: Int,
    val totalItems: Int,
    val currentItemTitle: String,
    val currentItemSizeBytes: Long,
    val completedBytes: Long,
    val totalBytes: Long,
    val directionLabel: String
)

data class GoogleDriveSelectiveSyncResult(
    val success: Boolean,
    val cancelled: Boolean = false,
    val uploadedBooksCount: Int = 0,
    val downloadedBooksCount: Int = 0,
    val updatedProgressBooksCount: Int = 0,
    val processedItemsCount: Int = 0,
    val totalSelectedItemsCount: Int = 0,
    val processedBytes: Long = 0L,
    val failedItems: List<String> = emptyList(),
    val message: String
)


/**
 * Security utilities for validating cloud filenames, preventing path traversal on downloads,
 * validating WebDAV URLs, and parsing ISO-8601 / HTTP-date timestamps.
 */
object CloudSyncSecurity {

    private val UNSAFE_FILE_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")

    /**
     * Strips path separators and unsafe characters to guarantee a single-level filename.
     */
    fun sanitizeFileName(rawName: String): String {
        val baseOnly = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = UNSAFE_FILE_CHARS.replace(baseOnly, "_")
            .replace("..", "_")
            .trim('.', ' ')
        return cleaned.take(160).ifBlank { "book_file.epub" }
    }

    /**
     * Resolves a remote filename inside [baseDir] and enforces strict canonical confinement
     * so malicious cloud responses cannot traverse outside [baseDir].
     */
    fun resolveSafeChildFile(baseDir: File, remoteFileName: String): File {
        val safeName = sanitizeFileName(remoteFileName)
        val canonicalBase = baseDir.canonicalFile
        val resolved = File(canonicalBase, safeName).canonicalFile
        val basePrefix = canonicalBase.path.trimEnd(File.separatorChar) + File.separatorChar
        require(resolved.path.startsWith(basePrefix)) {
            "Tên tệp không hợp lệ hoặc vượt ra ngoài thư mục an toàn."
        }
        return resolved
    }

    /**
     * Validates a user-entered WebDAV server URL (allows only http/https with valid host).
     * Returns Pair(normalizedUrl, warningMessageOrNull) or throws IllegalArgumentException.
     */
    fun validateAndNormalizeWebDavUrl(rawUrl: String): Pair<String, String?> {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "Vui lòng nhập URL máy chủ WebDAV." }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("URL WebDAV không đúng định dạng.")
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        require(scheme == "https" || scheme == "http") {
            "URL WebDAV chỉ hỗ trợ giao thức https:// hoặc http://."
        }
        val host = uri.host?.trim().orEmpty()
        require(host.isNotEmpty()) { "URL WebDAV thiếu tên miền hoặc địa chỉ máy chủ." }
        val normalized = trimmed.trimEnd('/') + "/"
        val warning = if (scheme == "http") {
            "Cảnh báo: Đang dùng kết nối HTTP không mã hóa. Khuyến nghị dùng HTTPS để bảo vệ mật khẩu."
        } else {
            null
        }
        return normalized to warning
    }

    /**
     * Parses RFC 3339 (Google Drive / Dropbox) or RFC 1123 (WebDAV) timestamps to epoch millis.
     */
    fun parseCloudTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss 'GMT'"
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(trimmed)?.time?.let { return it }
            }
        }
        return 0L
    }
}
