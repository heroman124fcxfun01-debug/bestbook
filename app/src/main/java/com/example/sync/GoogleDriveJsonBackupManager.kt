package com.example.sync

import android.content.Context
import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.data.AppDatabase
import com.example.data.LibraryManager
import com.example.data.ReadingProgressDao
import com.example.data.ReadingProgressEntity
import com.example.service.BookAudioPlaybackService
import com.example.ui.components.ReaderPaperTextureCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GoogleDriveJsonBackupResult(
    val success: Boolean,
    val message: String,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val report: GoogleDriveJsonReport? = null
)

data class GoogleDriveJsonRestoreResult(
    val success: Boolean,
    val message: String,
    val fileName: String = "",
    val restoredPrefsGroups: Int = 0,
    val restoredProgressCount: Int = 0,
    val updatedLocalBooksCount: Int = 0,
    val unchangedLocalBooksCount: Int = 0,
    val report: GoogleDriveJsonReport? = null
)

/**
 * Tạo tệp sao lưu JSON chứa dữ liệu ứng dụng (cài đặt đọc/nghe, tiến độ đọc, dấu trang,
 * từ điển làm sạch/sửa cách đọc) để tải lên Google Drive và khôi phục từ tệp sao lưu mới nhất.
 *
 * - Chỉ thao tác tệp do ứng dụng tạo trong thư mục riêng (`drive.file` scope).
 * - Không đưa token hay thông tin đăng nhập nhạy cảm vào nội dung bản sao lưu JSON.
 * - Giới hạn dung lượng tải về tối đa 50 MB theo [GoogleDriveProvider.MAX_DOWNLOAD_BYTES].
 * - Tuyệt đối không ghi log token, email hay nội dung tệp.
 */
class GoogleDriveJsonBackupManager(
    context: Context,
    private val googleDriveProvider: GoogleDriveProvider,
    private val credentialStore: CloudSyncCredentialStore,
    private val libraryManager: LibraryManager = LibraryManager(context),
    private val progressDao: ReadingProgressDao = AppDatabase.getInstance(context).readingProgressDao()
) {
    private val appContext = context.applicationContext

    suspend fun backupToGoogleDrive(): GoogleDriveJsonBackupResult = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext GoogleDriveJsonBackupResult(
                success = false,
                message = "Vui lòng đăng nhập Google trước khi sao lưu lên Drive."
            )
        }

        val now = System.currentTimeMillis()
        val remoteFileName = CloudSyncConstants.PROGRESS_FILE_NAME
        val tempFile = File(appContext.cacheDir, "gdrive_reading_progress_$now.json")

        try {
            // Bảo đảm thông số đọc/nghe hiện tại đã được lưu mới nhất vào SharedPreferences
            val activeReaderPrefs = runCatching {
                val prefs = libraryManager.getReaderPreferences()
                libraryManager.saveReaderPreferences(prefs)
                prefs
            }.getOrNull()

            // 1. Gom toàn bộ SharedPreferences cá nhân (không chứa token/mật khẩu)
            val prefsRoot = JSONObject()
            val uploadedPrefLabels = mutableListOf<String>()
            for (prefName in USER_PREFS_NAMES) {
                val prefs = appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                val mergedEntries = LinkedHashMap<String, Any?>()
                mergedEntries.putAll(prefs.all)
                if (prefName == READER_PREFS_NAME && activeReaderPrefs != null) {
                    mergedEntries.putIfAbsent(LibraryManager.KEY_TOP_MARGIN_DP, activeReaderPrefs.topMarginDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_BOTTOM_MARGIN_DP, activeReaderPrefs.bottomMarginDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_PARAGRAPH_SPACING_DP, activeReaderPrefs.paragraphSpacingDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_UPDATED_AT, activeReaderPrefs.customPaperBgUpdatedAt)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_OVERLAY_ALPHA, activeReaderPrefs.customPaperBgOverlayAlpha)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_OVERLAY_DARK, activeReaderPrefs.customPaperBgOverlayDark)
                }
                if (mergedEntries.isNotEmpty()) {
                    prefsRoot.put(prefName, BackupRestoreManager.serializePrefsMapToJson(mergedEntries))
                    uploadedPrefLabels.add(friendlyPrefGroupLabel(prefName))
                }
            }

            // 2. Gom tiến độ đọc & dấu trang từ thư viện cục bộ và Room DB
            val (localBooks, _) = runCatching { libraryManager.loadLibraryIndex() }
                .getOrDefault(emptyList<com.example.data.LibraryBook>() to emptyList())
            val existingRoomByMd5 = runCatching { progressDao.getAll().associateBy { it.bookMd5 } }
                .getOrDefault(emptyMap())
            val mergedProgressMap = LinkedHashMap<String, ReadingProgressEntity>(existingRoomByMd5)

            for (book in localBooks) {
                val md5 = libraryManager.computeBookMd5(book)
                if (md5.isBlank()) continue
                val localTimestamp = maxOf(book.lastOpenedAtMillis, book.addedAtMillis)
                val existing = mergedProgressMap[md5]
                if (existing == null || localTimestamp >= existing.timestamp) {
                    val bookmarksJson = libraryManager.loadBookBookmarksJson(book.id)
                    val updated = ReadingProgressEntity(
                        bookMd5 = md5,
                        localBookId = book.id,
                        title = book.title,
                        currentPage = book.lastChapterIndex,
                        currentParagraphIndex = book.lastParagraphIndex,
                        totalPages = book.chapterCount.coerceAtLeast(1),
                        bookmarksJson = bookmarksJson,
                        timestamp = localTimestamp
                    )
                    mergedProgressMap[md5] = updated
                    runCatching { progressDao.upsert(updated) }
                }
            }

            val sortedProgressEntities = mergedProgressMap.values.sortedByDescending { it.timestamp }
            val progressArray = JSONArray()
            val compatBooksArray = JSONArray()
            val uploadedBookLines = mutableListOf<String>()
            var totalBookmarksCount = 0

            for (entity in sortedProgressEntities) {
                val parsedBookmarks = ReadingProgressPayload.parseBookmarksJson(entity.bookmarksJson)
                totalBookmarksCount += parsedBookmarks.size
                val displayTitle = entity.title.ifBlank { "Sách không tên" }
                val chapterDisplay = (entity.currentPage + 1).coerceAtLeast(1)
                val totalDisplay = entity.totalPages.coerceAtLeast(chapterDisplay)
                val bmSuffix = if (parsedBookmarks.isNotEmpty()) " • ${parsedBookmarks.size} dấu trang" else ""
                uploadedBookLines.add("$displayTitle — Chương $chapterDisplay/$totalDisplay$bmSuffix")

                progressArray.put(
                    JSONObject().apply {
                        put("bookMd5", entity.bookMd5)
                        put("localBookId", entity.localBookId)
                        put("title", entity.title)
                        put("currentPage", entity.currentPage)
                        put("currentParagraphIndex", entity.currentParagraphIndex)
                        put("totalPages", entity.totalPages)
                        put("bookmarksJson", entity.bookmarksJson)
                        put("timestamp", entity.timestamp)
                    }
                )
                val bookmarksArr = JSONArray()
                for (bm in parsedBookmarks) {
                    bookmarksArr.put(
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
                compatBooksArray.put(
                    JSONObject().apply {
                        put("md5", entity.bookMd5)
                        put("bookMd5", entity.bookMd5)
                        put("title", entity.title)
                        put("currentPage", entity.currentPage)
                        put("currentParagraphIndex", entity.currentParagraphIndex)
                        put("totalPages", entity.totalPages)
                        put("timestamp", entity.timestamp)
                        put("bookmarks", bookmarksArr)
                    }
                )
            }

            // 3. Gom từ điển ghi nhớ lỗi CleanBook & từ điển sửa cách đọc (nếu tồn tại)
            val errorMemoryFile = File(appContext.filesDir, ERROR_MEMORY_FILE_NAME)
            val errorMemoryRaw = readSafeJsonFile(errorMemoryFile)

            val pronunciationFile = File(appContext.filesDir, PronunciationDictionaryManager.FILE_NAME)
            val pronunciationRaw = readSafeJsonFile(pronunciationFile)

            val uploadedDictionaries = mutableListOf<String>()
            if (!errorMemoryRaw.isNullOrBlank()) {
                uploadedDictionaries.add("Từ điển ghi nhớ lỗi CleanBook (${formatSizeText(errorMemoryFile.length())})")
            }
            if (!pronunciationRaw.isNullOrBlank()) {
                uploadedDictionaries.add("Từ điển sửa cách đọc (${formatSizeText(pronunciationFile.length())})")
            }

            val payload = JSONObject().apply {
                put("version", JSON_BACKUP_FORMAT_VERSION)
                put("formatVersion", JSON_BACKUP_FORMAT_VERSION)
                put("appName", "BookTiflo")
                put("updatedAt", now)
                put("createdAtMillis", now)
                put("books", compatBooksArray)
                put("readingProgress", progressArray)
                put("preferences", prefsRoot)
                if (!errorMemoryRaw.isNullOrBlank()) {
                    put("errorMemoryJson", errorMemoryRaw)
                }
                if (!pronunciationRaw.isNullOrBlank()) {
                    put("pronunciationJson", pronunciationRaw)
                }
            }

            tempFile.writeText(payload.toString(2), Charsets.UTF_8)
            val sizeBytes = tempFile.length()

            val (folderId, folderErr) = googleDriveProvider.ensureFolderPath(
                listOf(CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER)
            )
            if (folderId.isNullOrBlank()) {
                return@withContext GoogleDriveJsonBackupResult(
                    success = false,
                    message = folderErr ?: "Không thể mở thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} trên Google Drive."
                )
            }

            val (uploaded, uploadMsg) = googleDriveProvider.uploadOrUpdateFileInFolder(
                folderId = folderId,
                localFile = tempFile,
                remoteFileName = remoteFileName,
                contentMime = "application/json"
            )
            if (!uploaded) {
                return@withContext GoogleDriveJsonBackupResult(
                    success = false,
                    message = uploadMsg
                )
            }

            val reportSections = mutableListOf<GoogleDriveJsonReportSection>()
            if (uploadedBookLines.isNotEmpty()) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Tiến độ đọc & dấu trang (${uploadedBookLines.size} sách, $totalBookmarksCount dấu trang)",
                        items = uploadedBookLines
                    )
                )
            } else {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Tiến độ đọc & dấu trang",
                        items = listOf("Chưa có sách nào được lưu tiến độ đọc.")
                    )
                )
            }
            if (uploadedPrefLabels.isNotEmpty()) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Cài đặt ứng dụng đã lưu (${uploadedPrefLabels.size} nhóm)",
                        items = uploadedPrefLabels
                    )
                )
            }
            if (uploadedDictionaries.isNotEmpty()) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Từ điển cá nhân đã lưu (${uploadedDictionaries.size} mục)",
                        items = uploadedDictionaries
                    )
                )
            }

            val formattedSize = formatSizeText(sizeBytes)
            val detailedSummaryMsg = buildString {
                append("Đã lưu ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER}/$remoteFileName ($formattedSize) lên Google Drive:")
                append("\n• Tiến độ đọc: ${uploadedBookLines.size} sách ($totalBookmarksCount dấu trang/ghi chú)")
                if (uploadedPrefLabels.isNotEmpty()) {
                    append("\n• Cài đặt (${uploadedPrefLabels.size} nhóm): ${uploadedPrefLabels.joinToString(", ")}")
                }
                if (uploadedDictionaries.isNotEmpty()) {
                    append("\n• Từ điển: ${uploadedDictionaries.joinToString(", ")}")
                }
            }

            val report = GoogleDriveJsonReport(
                type = GoogleDriveJsonReportType.UPLOAD_JSON,
                title = "Đã lưu JSON lên Google Drive",
                headline = "Đã tải lên tệp dữ liệu ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER}/$remoteFileName thành công.",
                fileInfo = "Dung lượng: $formattedSize • ${uploadedBookLines.size} sách • ${uploadedPrefLabels.size} nhóm cài đặt",
                sections = reportSections,
                footnote = "Lưu ý: Nút Lưu JSON chỉ lưu tiến độ đọc, dấu trang, cài đặt và từ điển (không bao gồm tệp sách .epub/.pdf).",
                hasChanges = true
            )

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            GoogleDriveJsonBackupResult(
                success = true,
                fileName = remoteFileName,
                sizeBytes = sizeBytes,
                message = detailedSummaryMsg,
                report = report
            )
        } catch (_: Throwable) {
            GoogleDriveJsonBackupResult(
                success = false,
                message = "Sao lưu dữ liệu lên Google Drive thất bại. Vui lòng thử lại."
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun restoreLatestFromGoogleDrive(): GoogleDriveJsonRestoreResult = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext GoogleDriveJsonRestoreResult(
                success = false,
                message = "Vui lòng đăng nhập Google trước khi khôi phục từ Drive."
            )
        }

        // Ưu tiên tìm đúng tệp BookTiflo/reading_progress.json, hỗ trợ dự phòng tệp sao lưu cũ nếu có
        var latestFile: CloudFileItem? = null
        var lookupError: String? = null
        val (bookTifloFolderId, folderErr) = googleDriveProvider.findFolderPath(
            listOf(CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER)
        )
        if (folderErr != null) {
            lookupError = folderErr
        } else if (!bookTifloFolderId.isNullOrBlank()) {
            val (exactFile, fileErr) = googleDriveProvider.findFileInFolder(
                folderId = bookTifloFolderId,
                remoteFileName = CloudSyncConstants.PROGRESS_FILE_NAME
            )
            latestFile = exactFile
            if (fileErr != null) lookupError = fileErr
        }
        if (latestFile == null && lookupError == null) {
            val (legacyFolderId, _) = googleDriveProvider.findFolderPath(
                listOf(CloudSyncConstants.SYNC_FOLDER_NAME)
            )
            if (!legacyFolderId.isNullOrBlank()) {
                val (legacyProgress, _) = googleDriveProvider.findFileInFolder(
                    folderId = legacyFolderId,
                    remoteFileName = CloudSyncConstants.PROGRESS_FILE_NAME
                )
                latestFile = legacyProgress
            }
        }
        if (latestFile == null && lookupError == null) {
            val (legacyBackup, backupErr) = googleDriveProvider.findLatestJsonBackupFile(BACKUP_FILE_PREFIX)
            latestFile = legacyBackup
            if (latestFile == null && backupErr != null) {
                lookupError = "Không tìm thấy tệp ${CloudSyncConstants.PROGRESS_FILE_NAME} trong thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} trên Google Drive."
            }
        }

        if (latestFile == null || latestFile.remoteId.isNullOrBlank()) {
            return@withContext GoogleDriveJsonRestoreResult(
                success = false,
                message = lookupError ?: "Không tìm thấy tệp ${CloudSyncConstants.PROGRESS_FILE_NAME} trên Google Drive."
            )
        }

        if (latestFile.sizeBytes > GoogleDriveProvider.MAX_DOWNLOAD_BYTES) {
            return@withContext GoogleDriveJsonRestoreResult(
                success = false,
                message = "Tệp ${latestFile.name} vượt quá giới hạn dung lượng tối đa 50 MB."
            )
        }

        val tempFile = File(appContext.cacheDir, "gdrive_restore_${System.currentTimeMillis()}.json")
        try {
            val downloadResult = googleDriveProvider.downloadFileByIdWithLimit(
                fileId = latestFile.remoteId,
                destinationFile = tempFile,
                maxBytes = GoogleDriveProvider.MAX_DOWNLOAD_BYTES
            )
            if (!downloadResult.success) {
                return@withContext GoogleDriveJsonRestoreResult(
                    success = false,
                    message = downloadResult.message
                )
            }
            if (!tempFile.isFile || tempFile.length() <= 0L) {
                return@withContext GoogleDriveJsonRestoreResult(
                    success = false,
                    message = "Tệp JSON tải về từ Google Drive bị rỗng."
                )
            }
            if (tempFile.length() > GoogleDriveProvider.MAX_DOWNLOAD_BYTES) {
                return@withContext GoogleDriveJsonRestoreResult(
                    success = false,
                    message = "Tệp JSON vượt quá giới hạn dung lượng tối đa 50 MB."
                )
            }

            val root = runCatching { JSONObject(tempFile.readText(Charsets.UTF_8)) }.getOrNull()
                ?: return@withContext GoogleDriveJsonRestoreResult(
                    success = false,
                    message = "Tệp trên Google Drive không đúng định dạng JSON hợp lệ."
                )

            val hasValidSection = root.has("preferences") ||
                root.has("readingProgress") ||
                root.has("books") ||
                root.has("errorMemoryJson") ||
                root.has("pronunciationJson")
            if (!hasValidSection) {
                return@withContext GoogleDriveJsonRestoreResult(
                    success = false,
                    message = "Tệp JSON trên Google Drive không chứa dữ liệu tiến độ hoặc cài đặt của ứng dụng."
                )
            }

            // 1. Khôi phục SharedPreferences (so sánh thay đổi thực tế để tránh báo nhầm)
            var restoredPrefsCount = 0
            val changedPrefLabels = mutableListOf<String>()
            val prefsObj = root.optJSONObject("preferences")
            if (prefsObj != null) {
                for (prefName in USER_PREFS_NAMES) {
                    val serialized = prefsObj.optString(prefName, "")
                    if (serialized.isNotBlank()) {
                        val beforeSnapshot = appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE).all.toMap()
                        BackupRestoreManager.restorePrefsFromJson(appContext, prefName, serialized)
                        val afterSnapshot = appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE).all.toMap()
                        restoredPrefsCount++
                        if (beforeSnapshot != afterSnapshot) {
                            changedPrefLabels.add(friendlyPrefGroupLabel(prefName))
                        }
                    }
                }
            }
            normalizeCustomPaperBackgroundAfterRestore()
            runCatching { ReaderPaperTextureCache.clearCustomBackgroundCache() }

            // 2. Khôi phục từ điển ghi nhớ lỗi & sửa cách đọc (chỉ ghi & báo khi thực sự có thay đổi)
            val changedDictionaries = mutableListOf<String>()
            val errorMemoryRaw = root.optString("errorMemoryJson", "")
            if (errorMemoryRaw.isNotBlank() && isValidJsonDocument(errorMemoryRaw)) {
                val existingErr = readSafeJsonFile(File(appContext.filesDir, ERROR_MEMORY_FILE_NAME))
                if (existingErr?.trim() != errorMemoryRaw.trim()) {
                    writeFixedFilesDirJson(ERROR_MEMORY_FILE_NAME, errorMemoryRaw)
                    changedDictionaries.add("Từ điển ghi nhớ lỗi CleanBook")
                }
            }

            val pronunciationRaw = root.optString("pronunciationJson", "")
            if (pronunciationRaw.isNotBlank() && isValidJsonDocument(pronunciationRaw)) {
                val existingPron = readSafeJsonFile(File(appContext.filesDir, PronunciationDictionaryManager.FILE_NAME))
                if (existingPron?.trim() != pronunciationRaw.trim()) {
                    writeFixedFilesDirJson(PronunciationDictionaryManager.FILE_NAME, pronunciationRaw)
                    runCatching { PronunciationDictionaryManager.reloadFromDisk(appContext) }
                    changedDictionaries.add("Từ điển sửa cách đọc")
                }
            }

            // 3. Đối chiếu từng sách: CHỈ đồng bộ & báo những sách có tiến độ / dấu trang mới thay đổi
            val progressArr = root.optJSONArray("readingProgress") ?: root.optJSONArray("books")
            val updatedBookLines = mutableListOf<String>()
            var unchangedLocalBooksCount = 0
            var unmatchedDriveRecordsCount = 0

            if (progressArr != null && progressArr.length() > 0) {
                val (localBooks, _) = runCatching { libraryManager.loadLibraryIndex() }
                    .getOrDefault(emptyList<com.example.data.LibraryBook>() to emptyList())
                val localByMd5 = LinkedHashMap<String, com.example.data.LibraryBook>()
                val localById = LinkedHashMap<String, com.example.data.LibraryBook>()
                for (book in localBooks) {
                    localById[book.id] = book
                    val md5 = libraryManager.computeBookMd5(book)
                    if (md5.isNotBlank()) localByMd5[md5] = book
                }
                val existingRoomByMd5 = runCatching { progressDao.getAll().associateBy { it.bookMd5 } }
                    .getOrDefault(emptyMap())

                for (i in 0 until progressArr.length()) {
                    val obj = progressArr.optJSONObject(i) ?: continue
                    val md5 = obj.optString("bookMd5", "").ifBlank { obj.optString("md5", "") }.trim()
                    if (md5.isEmpty()) continue
                    val localBookId = obj.optString("localBookId", "").trim()
                    val matchedBook = localByMd5[md5] ?: localById[localBookId]
                    val currentPage = obj.optInt("currentPage", 0).coerceAtLeast(0)
                    val currentParagraph = obj.optInt("currentParagraphIndex", 0).coerceAtLeast(0)
                    val totalPages = obj.optInt("totalPages", 1).coerceAtLeast(1)
                    val bookmarksJson = if (obj.has("bookmarksJson")) {
                        obj.optString("bookmarksJson", "[]")
                    } else {
                        obj.optJSONArray("bookmarks")?.toString() ?: "[]"
                    }
                    val timestamp = obj.optLong("timestamp", 0L)

                    if (matchedBook == null) {
                        // Sách chưa có trên máy: lưu âm thầm bản ghi vào Room (nếu mới hơn) để dùng khi tải sách về sau
                        val prevRoom = existingRoomByMd5[md5]
                        if (prevRoom == null || timestamp > prevRoom.timestamp) {
                            runCatching {
                                progressDao.upsert(
                                    ReadingProgressEntity(
                                        bookMd5 = md5,
                                        localBookId = localBookId,
                                        title = obj.optString("title", ""),
                                        currentPage = currentPage,
                                        currentParagraphIndex = currentParagraph,
                                        totalPages = totalPages,
                                        bookmarksJson = bookmarksJson,
                                        timestamp = timestamp
                                    )
                                )
                            }
                        }
                        unmatchedDriveRecordsCount++
                        continue
                    }

                    // So sánh tiến độ & dấu trang thực tế trên máy với bản trên Google Drive
                    val localChapter = matchedBook.lastChapterIndex.coerceAtLeast(0)
                    val localParagraph = matchedBook.lastParagraphIndex.coerceAtLeast(0)
                    val localBookmarks = ReadingProgressPayload.parseBookmarksJson(
                        libraryManager.loadBookBookmarksJson(matchedBook.id)
                    )
                    val remoteBookmarks = ReadingProgressPayload.parseBookmarksJson(bookmarksJson)

                    val chapterChanged = localChapter != currentPage
                    val paragraphChanged = localParagraph != currentParagraph
                    val progressChanged = chapterChanged || paragraphChanged
                    val bookmarksChanged = localBookmarks != remoteBookmarks

                    if (!progressChanged && !bookmarksChanged) {
                        // Không có thay đổi -> giữ nguyên, không đồng bộ đè
                        unchangedLocalBooksCount++
                        continue
                    }

                    // Có thay đổi mới -> cập nhật sách cục bộ và Room DB
                    runCatching {
                        if (progressChanged) {
                            libraryManager.updateReadingProgress(
                                bookId = matchedBook.id,
                                chapterIndex = currentPage,
                                paragraphIndex = currentParagraph,
                                nowMillis = if (timestamp > 0L) timestamp else System.currentTimeMillis()
                            )
                        }
                        if (bookmarksChanged) {
                            libraryManager.saveBookBookmarksJson(
                                matchedBook.id,
                                ReadingProgressPayload.serializeBookmarksJson(remoteBookmarks)
                            )
                        }
                        progressDao.upsert(
                            ReadingProgressEntity(
                                bookMd5 = md5,
                                localBookId = matchedBook.id,
                                title = matchedBook.title,
                                currentPage = currentPage,
                                currentParagraphIndex = currentParagraph,
                                totalPages = maxOf(totalPages, matchedBook.chapterCount, 1),
                                bookmarksJson = ReadingProgressPayload.serializeBookmarksJson(remoteBookmarks),
                                timestamp = if (timestamp > 0L) timestamp else System.currentTimeMillis()
                            )
                        )
                    }

                    val changeDesc = when {
                        chapterChanged && bookmarksChanged ->
                            "Chương ${localChapter + 1} → Chương ${currentPage + 1} (+ ${remoteBookmarks.size} dấu trang)"
                        chapterChanged ->
                            "Chương ${localChapter + 1} → Chương ${currentPage + 1}"
                        paragraphChanged && bookmarksChanged ->
                            "Chương ${currentPage + 1} (đoạn ${localParagraph + 1} → ${currentParagraph + 1}, + dấu trang)"
                        paragraphChanged ->
                            "Chương ${currentPage + 1} (đoạn ${localParagraph + 1} → ${currentParagraph + 1})"
                        else ->
                            "Cập nhật ${remoteBookmarks.size} dấu trang/ghi chú"
                    }
                    updatedBookLines.add("${matchedBook.title}: $changeDesc")
                }
            }

            if (changedPrefLabels.isNotEmpty() || changedDictionaries.isNotEmpty()) {
                runCatching { BookAudioPlaybackService.syncSettings(appContext) }
            }
            credentialStore.lastSyncAtMillis = System.currentTimeMillis()

            val hasBookUpdates = updatedBookLines.isNotEmpty()
            val hasOtherUpdates = changedPrefLabels.isNotEmpty() || changedDictionaries.isNotEmpty()
            val hasAnyChanges = hasBookUpdates || hasOtherUpdates

            val reportSections = mutableListOf<GoogleDriveJsonReportSection>()
            if (hasBookUpdates) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Sách đã cập nhật tiến độ mới (${updatedBookLines.size} sách)",
                        items = updatedBookLines
                    )
                )
            }
            if (changedPrefLabels.isNotEmpty()) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Nhóm cài đặt đã cập nhật (${changedPrefLabels.size} nhóm)",
                        items = changedPrefLabels
                    )
                )
            }
            if (changedDictionaries.isNotEmpty()) {
                reportSections.add(
                    GoogleDriveJsonReportSection(
                        title = "Từ điển đã cập nhật (${changedDictionaries.size} mục)",
                        items = changedDictionaries
                    )
                )
            }

            val footnote = buildString {
                if (unchangedLocalBooksCount > 0) {
                    append("Đã bỏ qua $unchangedLocalBooksCount sách không có thay đổi tiến độ.")
                }
                if (unmatchedDriveRecordsCount > 0) {
                    if (isNotEmpty()) append(" ")
                    append("Có $unmatchedDriveRecordsCount bản ghi trên Drive chưa có tệp sách tương ứng trên máy.")
                }
            }.ifBlank { null }

            val headline = when {
                hasBookUpdates ->
                    "Đã cập nhật tiến độ mới cho ${updatedBookLines.size} sách từ Google Drive."
                hasOtherUpdates ->
                    "Không có sách nào có tiến độ mới để đồng bộ xuống (chỉ cập nhật cài đặt/từ điển thay đổi)."
                else ->
                    "Không có sách nào có tiến độ mới để đồng bộ xuống. Dữ liệu trên máy đã khớp hoàn toàn với Google Drive."
            }

            val noticeMessage = buildString {
                append(headline)
                if (updatedBookLines.isNotEmpty()) {
                    updatedBookLines.take(5).forEach { line ->
                        append("\n• $line")
                    }
                    if (updatedBookLines.size > 5) {
                        append("\n• ...và ${updatedBookLines.size - 5} sách khác.")
                    }
                }
                if (unchangedLocalBooksCount > 0) {
                    append("\n(Bỏ qua $unchangedLocalBooksCount sách không thay đổi)")
                }
            }

            val report = GoogleDriveJsonReport(
                type = GoogleDriveJsonReportType.DOWNLOAD_JSON,
                title = if (hasBookUpdates) {
                    "Đã cập nhật tiến độ từ Drive"
                } else {
                    "Kết quả kiểm tra JSON từ Drive"
                },
                headline = headline,
                fileInfo = "Tệp nguồn: ${latestFile.name} (${formatSizeText(tempFile.length())})",
                sections = reportSections,
                footnote = footnote,
                hasChanges = hasAnyChanges
            )

            GoogleDriveJsonRestoreResult(
                success = true,
                fileName = latestFile.name,
                restoredPrefsGroups = changedPrefLabels.size,
                restoredProgressCount = updatedBookLines.size,
                updatedLocalBooksCount = updatedBookLines.size,
                unchangedLocalBooksCount = unchangedLocalBooksCount,
                message = noticeMessage,
                report = report
            )
        } catch (_: Throwable) {
            GoogleDriveJsonRestoreResult(
                success = false,
                message = "Khôi phục dữ liệu từ Google Drive thất bại. Vui lòng thử lại."
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun friendlyPrefGroupLabel(prefName: String): String {
        return when (prefName) {
            READER_PREFS_NAME -> "Cài đặt đọc & nghe sách"
            "epub_clean_ai_settings" -> "Cài đặt chung & AI"
            "epub_clean_custom_replace_prefs" -> "Từ điển thay thế văn bản"
            "epub_clean_error_memory_prefs" -> "Cấu hình ghi nhớ lỗi"
            "epub_clean_manual_editor_prefs" -> "Cài đặt sửa thủ công"
            "wde_scraper_prefs" -> "Cài đặt trình quét web (WDE)"
            else -> prefName
        }
    }

    private fun readSafeJsonFile(file: File): String? {
        if (!file.isFile || !file.canRead()) return null
        if (file.length() <= 0L || file.length() > MAX_EMBEDDED_DICTIONARY_BYTES) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun isValidJsonDocument(raw: String): Boolean {
        return runCatching {
            val parsed = JSONTokener(raw).nextValue()
            parsed is JSONObject || parsed is JSONArray
        }.getOrDefault(false)
    }

    private fun writeFixedFilesDirJson(fileName: String, content: String) {
        val target = CloudSyncSecurity.resolveSafeChildFile(appContext.filesDir, fileName)
        val tmp = File(appContext.filesDir, "$fileName.tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun normalizeCustomPaperBackgroundAfterRestore() {
        val prefs = appContext.getSharedPreferences(READER_PREFS_NAME, Context.MODE_PRIVATE)
        val savedPath = prefs.getString(KEY_CUSTOM_PAPER_BG_PATH, null)?.trim().orEmpty()
        val canonicalFile = File(appContext.filesDir, LibraryManager.CUSTOM_READER_BG_FILE_NAME)
        if (canonicalFile.isFile && canonicalFile.length() > 0L) {
            prefs.edit()
                .putString(KEY_CUSTOM_PAPER_BG_PATH, canonicalFile.absolutePath)
                .commit()
        } else if (savedPath.isNotEmpty() && !File(savedPath).isFile) {
            val editor = prefs.edit()
                .putString(KEY_CUSTOM_PAPER_BG_PATH, "")
                .putLong(LibraryManager.KEY_CUSTOM_PAPER_BG_UPDATED_AT, 0L)
            if (prefs.getString("reader_paper_theme", null) == "custom_image") {
                editor.putString("reader_paper_theme", "classic_sample")
            }
            editor.commit()
        }
    }

    private fun formatSizeText(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    companion object {
        const val BACKUP_FILE_PREFIX = "BookFlux_DriveBackup_"
        private const val JSON_BACKUP_FORMAT_VERSION = 1
        private const val READER_PREFS_NAME = "epub_clean_book_reader_prefs"
        private const val KEY_CUSTOM_PAPER_BG_PATH = "reader_custom_paper_bg_path"
        private const val ERROR_MEMORY_FILE_NAME = "error_memory_lib.json"
        private const val MAX_EMBEDDED_DICTIONARY_BYTES = 10L * 1024L * 1024L

        private val USER_PREFS_NAMES = listOf(
            READER_PREFS_NAME,
            "epub_clean_ai_settings",
            "epub_clean_custom_replace_prefs",
            "epub_clean_error_memory_prefs",
            "epub_clean_manual_editor_prefs",
            "wde_scraper_prefs"
        )

        fun buildJsonBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMillis))
            return "$BACKUP_FILE_PREFIX$stamp.json"
        }
    }
}
