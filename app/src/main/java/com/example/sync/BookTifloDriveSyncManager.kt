package com.example.sync

import android.content.Context
import com.example.data.AppDatabase
import com.example.data.BookCollection
import com.example.data.LibraryBook
import com.example.data.LibraryManager
import com.example.data.ReadingProgressDao
import com.example.data.ReadingProgressEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlin.math.abs

// -----------------------------------------------------------------------------
// Data Models: Reading Position Sync & Collection Upload / Download
// -----------------------------------------------------------------------------

data class BookReadingPositionRecord(
    val bookCode: String,
    val localBookId: String = "",
    val title: String = "",
    val chapterIndex: Int = 0,
    val paragraphIndex: Int = 0,
    val totalChapters: Int = 1,
    val updatedAtMillis: Long = 0L
)

data class ReadingPositionConflict(
    val bookCode: String,
    val localBookId: String,
    val bookTitle: String,
    val localChapterIndex: Int,
    val localParagraphIndex: Int,
    val localUpdatedAtMillis: Long,
    val remoteChapterIndex: Int,
    val remoteParagraphIndex: Int,
    val remoteUpdatedAtMillis: Long,
    val totalChapters: Int
)

enum class ConflictResolutionChoice {
    KEEP_LOCAL,
    USE_REMOTE
}

data class ReadingPositionSyncResult(
    val success: Boolean,
    val message: String,
    val updatedLocalCount: Int = 0,
    val totalSyncedBooks: Int = 0,
    val pendingConflicts: List<ReadingPositionConflict> = emptyList()
)

data class RemoteCollectionPreview(
    val folderId: String,
    val name: String,
    val bookCount: Int,
    val updatedAtMillis: Long,
    val manifestFileId: String? = null
)

data class CollectionTransferProgress(
    val isUpload: Boolean,
    val collectionName: String,
    val currentBookIndex: Int,
    val totalBooks: Int,
    val currentBookTitle: String,
    val transferredCount: Int,
    val skippedCount: Int,
    val failedCount: Int
)

data class CollectionTransferSummary(
    val success: Boolean,
    val cancelled: Boolean = false,
    val message: String,
    val processedCollections: Int = 0,
    val transferredBooks: Int = 0,
    val skippedBooks: Int = 0,
    val failedBooks: Int = 0
)

private data class ManifestBookEntry(
    val order: Int,
    val fileName: String,
    val title: String,
    val author: String,
    val bookMd5: String,
    val sizeBytes: Long,
    val sourceType: String
)

private data class CollectionManifest(
    val collectionName: String,
    val updatedAtMillis: Long,
    val books: List<ManifestBookEntry>
)

private data class PendingPositionMergeSession(
    val folderId: String,
    val autoMerged: LinkedHashMap<String, BookReadingPositionRecord>,
    val autoUpdatedFromRemoteCodes: LinkedHashSet<String>,
    val conflictsByCode: LinkedHashMap<String, ReadingPositionConflict>,
    val localByCode: Map<String, BookReadingPositionRecord>,
    val remoteByCode: Map<String, BookReadingPositionRecord>,
    val localBooksByCode: Map<String, LibraryBook>
)

/**
 * Bộ máy đồng bộ đám mây BookTiflo qua Google Drive (`https://www.googleapis.com/auth/drive.file`):
 *
 * 1. **Đồng bộ vị trí đọc**: lưu thành 1 tệp JSON duy nhất `BookTiflo/reading_positions.json`,
 *    lưu trữ cục bộ qua Room (`ReadingProgressDao`) và `LibraryManager`, tự chọn vị trí mới hơn
 *    và trả về danh sách xung đột khi không chắc để hỏi người dùng.
 * 2. **Tải lên bộ sưu tập**: mỗi bộ sưu tập là thư mục con `BookTiflo/Bộ sưu tập/<Tên bộ>` kèm
 *    tệp sách gốc và `manifest.json`; bỏ qua tệp sách đã tồn tại và không đổi trên Drive.
 * 3. **Tải về bộ sưu tập**: liệt kê các bộ trong `BookTiflo/Bộ sưu tập`, đọc `manifest.json`,
 *    kiểm tra dung lượng + định dạng (`.epub`, `.pdf`, `.txt`) + chữ ký tệp trước khi nạp vào bộ nhớ
 *    app, bỏ qua sách đã có trên máy và tái tạo đúng tên + thứ tự bộ sưu tập.
 *
 * Bảo mật: tuyệt đối không ghi log token, email hay nội dung sách; không thực thi nội dung tệp tải về.
 */
class BookTifloDriveSyncManager(
    context: Context,
    private val googleDriveProvider: GoogleDriveProvider,
    private val credentialStore: CloudSyncCredentialStore,
    private val libraryManager: LibraryManager = LibraryManager(context),
    private val progressDao: ReadingProgressDao = AppDatabase.getInstance(context).readingProgressDao()
) {
    private val appContext = context.applicationContext

    @Volatile
    private var pendingMergeSession: PendingPositionMergeSession? = null

    fun loadLocalCollections(): List<BookCollection> {
        return runCatching { libraryManager.loadLibraryIndex().second }.getOrDefault(emptyList())
    }

    // -------------------------------------------------------------------------
    // CHỨC NĂNG 1: ĐỒNG BỘ VỊ TRÍ ĐỌC (`BookTiflo/reading_positions.json`)
    // -------------------------------------------------------------------------

    suspend fun syncReadingPositions(
        autoResolveSilently: Boolean = false
    ): ReadingPositionSyncResult = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext ReadingPositionSyncResult(
                success = false,
                message = "Chưa đăng nhập Google. Vui lòng đăng nhập trước khi đồng bộ vị trí đọc."
            )
        }

        val (rootFolderId, folderErr) = googleDriveProvider.ensureFolderPath(
            listOf(CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER)
        )
        if (rootFolderId.isNullOrBlank()) {
            return@withContext ReadingPositionSyncResult(
                success = false,
                message = folderErr ?: "Không thể tạo thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} trên Google Drive."
            )
        }

        val tempDir = File(appContext.cacheDir, "booktiflo_pos_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            // Bước 1: Đồng bộ trạng thái sách cục bộ vào bảng Room ReadingProgressDao hiện có
            val (localBooks, _) = libraryManager.loadLibraryIndex()
            val localBooksByCode = LinkedHashMap<String, LibraryBook>()
            val existingRoomByCode = progressDao.getAll().associateBy { it.bookMd5 }

            for (book in localBooks) {
                val code = libraryManager.computeBookMd5(book).ifBlank { book.id }
                localBooksByCode[code] = book
                val existing = existingRoomByCode[code]
                val localTs = maxOf(book.lastOpenedAtMillis, book.addedAtMillis)
                val bookmarksJson = libraryManager.loadBookBookmarksJson(book.id)
                if (existing == null || localTs >= existing.timestamp) {
                    progressDao.upsert(
                        ReadingProgressEntity(
                            bookMd5 = code,
                            localBookId = book.id,
                            title = book.title,
                            currentPage = book.lastChapterIndex,
                            currentParagraphIndex = book.lastParagraphIndex,
                            totalPages = book.chapterCount.coerceAtLeast(1),
                            bookmarksJson = bookmarksJson,
                            timestamp = localTs
                        )
                    )
                }
            }

            val localEntities = progressDao.getAll()
            val localByCode = LinkedHashMap<String, BookReadingPositionRecord>()
            for (entity in localEntities) {
                if (entity.bookMd5.isBlank()) continue
                localByCode[entity.bookMd5] = BookReadingPositionRecord(
                    bookCode = entity.bookMd5,
                    localBookId = entity.localBookId,
                    title = entity.title,
                    chapterIndex = entity.currentPage.coerceAtLeast(0),
                    paragraphIndex = entity.currentParagraphIndex.coerceAtLeast(0),
                    totalChapters = entity.totalPages.coerceAtLeast(1),
                    updatedAtMillis = entity.timestamp.coerceAtLeast(0L)
                )
            }

            // Bước 2: Tìm và tải tệp `BookTiflo/reading_positions.json` (nếu đã tồn tại trên Drive)
            val (remoteMeta, findErr) = googleDriveProvider.findFileInFolder(
                folderId = rootFolderId,
                remoteFileName = CloudSyncConstants.BOOKTIFLO_POSITIONS_FILE
            )
            if (findErr != null) {
                return@withContext ReadingPositionSyncResult(
                    success = false,
                    message = findErr
                )
            }

            val remoteByCode = LinkedHashMap<String, BookReadingPositionRecord>()
            if (remoteMeta?.remoteId != null) {
                if (remoteMeta.sizeBytes > GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES) {
                    return@withContext ReadingPositionSyncResult(
                        success = false,
                        message = "Tệp vị trí đọc trên Drive vượt quá giới hạn dung lượng 10 MB."
                    )
                }
                val remoteFile = CloudSyncSecurity.resolveSafeChildFile(
                    tempDir,
                    CloudSyncConstants.BOOKTIFLO_POSITIONS_FILE
                )
                val dl = googleDriveProvider.downloadFileByIdWithLimit(
                    fileId = remoteMeta.remoteId,
                    destinationFile = remoteFile,
                    maxBytes = GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES
                )
                if (!dl.success) {
                    return@withContext ReadingPositionSyncResult(
                        success = false,
                        message = dl.message
                    )
                }
                val parsed = parseReadingPositionsJson(remoteFile.readText(Charsets.UTF_8))
                for (item in parsed) {
                    if (item.bookCode.isNotBlank()) {
                        remoteByCode[item.bookCode] = item
                    }
                }
            }

            // Bước 3: Hợp nhất cục bộ <-> Google Drive và phát hiện xung đột chưa chắc chắn
            val merged = LinkedHashMap<String, BookReadingPositionRecord>()
            val updatedFromRemoteCodes = LinkedHashSet<String>()
            val conflictsByCode = LinkedHashMap<String, ReadingPositionConflict>()
            val allCodes = LinkedHashSet<String>().apply {
                addAll(localByCode.keys)
                addAll(remoteByCode.keys)
            }

            for (code in allCodes) {
                val local = localByCode[code]
                val remote = remoteByCode[code]
                when {
                    local != null && remote == null -> merged[code] = local
                    local == null && remote != null -> {
                        merged[code] = remote
                        updatedFromRemoteCodes.add(code)
                    }
                    local != null && remote != null -> {
                        val samePosition = local.chapterIndex == remote.chapterIndex &&
                            local.paragraphIndex == remote.paragraphIndex
                        if (samePosition) {
                            merged[code] = if (remote.updatedAtMillis > local.updatedAtMillis) {
                                remote.copy(localBookId = local.localBookId.ifBlank { remote.localBookId })
                            } else {
                                local
                            }
                        } else if (!autoResolveSilently && isUncertainPositionConflict(local, remote)) {
                            conflictsByCode[code] = ReadingPositionConflict(
                                bookCode = code,
                                localBookId = local.localBookId,
                                bookTitle = local.title.ifBlank { remote.title.ifBlank { "Sách chưa đặt tên" } },
                                localChapterIndex = local.chapterIndex,
                                localParagraphIndex = local.paragraphIndex,
                                localUpdatedAtMillis = local.updatedAtMillis,
                                remoteChapterIndex = remote.chapterIndex,
                                remoteParagraphIndex = remote.paragraphIndex,
                                remoteUpdatedAtMillis = remote.updatedAtMillis,
                                totalChapters = maxOf(local.totalChapters, remote.totalChapters, 1)
                            )
                        } else if (remote.updatedAtMillis > local.updatedAtMillis) {
                            merged[code] = remote.copy(
                                localBookId = local.localBookId.ifBlank { remote.localBookId },
                                title = local.title.ifBlank { remote.title }
                            )
                            updatedFromRemoteCodes.add(code)
                        } else {
                            merged[code] = local
                        }
                    }
                }
            }

            if (!autoResolveSilently && conflictsByCode.isNotEmpty()) {
                pendingMergeSession = PendingPositionMergeSession(
                    folderId = rootFolderId,
                    autoMerged = merged,
                    autoUpdatedFromRemoteCodes = updatedFromRemoteCodes,
                    conflictsByCode = conflictsByCode,
                    localByCode = localByCode,
                    remoteByCode = remoteByCode,
                    localBooksByCode = localBooksByCode
                )
                return@withContext ReadingPositionSyncResult(
                    success = true,
                    message = "Phát hiện ${conflictsByCode.size} sách có vị trí đọc khác nhau cần bạn xác nhận.",
                    pendingConflicts = conflictsByCode.values.toList()
                )
            }

            finalizeAndUploadReadingPositions(
                folderId = rootFolderId,
                merged = merged,
                updatedFromRemoteCodes = updatedFromRemoteCodes,
                localBooksByCode = localBooksByCode,
                tempDir = tempDir
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            ReadingPositionSyncResult(
                success = false,
                message = "Đồng bộ vị trí đọc thất bại. Vui lòng kiểm tra kết nối mạng và thử lại."
            )
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    suspend fun resolveReadingPositionConflicts(
        choices: Map<String, ConflictResolutionChoice>
    ): ReadingPositionSyncResult = withContext(Dispatchers.IO) {
        val session = pendingMergeSession ?: return@withContext ReadingPositionSyncResult(
            success = false,
            message = "Không còn xung đột vị trí đọc nào cần xử lý."
        )
        val tempDir = File(appContext.cacheDir, "booktiflo_pos_resolve_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val merged = LinkedHashMap(session.autoMerged)
            val updatedFromRemoteCodes = LinkedHashSet(session.autoUpdatedFromRemoteCodes)
            val now = System.currentTimeMillis()

            for ((code, conflict) in session.conflictsByCode) {
                val choice = choices[code] ?: ConflictResolutionChoice.KEEP_LOCAL
                val local = session.localByCode[code]
                val remote = session.remoteByCode[code]
                if (choice == ConflictResolutionChoice.USE_REMOTE && remote != null) {
                    merged[code] = remote.copy(
                        localBookId = local?.localBookId.orEmpty().ifBlank { remote.localBookId },
                        title = conflict.bookTitle,
                        updatedAtMillis = maxOf(remote.updatedAtMillis, now)
                    )
                    updatedFromRemoteCodes.add(code)
                } else if (local != null) {
                    merged[code] = local.copy(updatedAtMillis = maxOf(local.updatedAtMillis, now))
                }
            }

            pendingMergeSession = null
            finalizeAndUploadReadingPositions(
                folderId = session.folderId,
                merged = merged,
                updatedFromRemoteCodes = updatedFromRemoteCodes,
                localBooksByCode = session.localBooksByCode,
                tempDir = tempDir
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            ReadingPositionSyncResult(
                success = false,
                message = "Không thể hoàn tất xử lý xung đột vị trí đọc. Vui lòng thử lại."
            )
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    fun clearPendingPositionConflicts() {
        pendingMergeSession = null
    }

    private suspend fun finalizeAndUploadReadingPositions(
        folderId: String,
        merged: Map<String, BookReadingPositionRecord>,
        updatedFromRemoteCodes: Set<String>,
        localBooksByCode: Map<String, LibraryBook>,
        tempDir: File
    ): ReadingPositionSyncResult {
        val existingRoomByCode = progressDao.getAll().associateBy { it.bookMd5 }
        var updatedLocalCount = 0

        for (record in merged.values) {
            val localBook = localBooksByCode[record.bookCode]
            val prevRoom = existingRoomByCode[record.bookCode]
            val bookmarksJson = when {
                localBook != null -> libraryManager.loadBookBookmarksJson(localBook.id)
                prevRoom != null -> prevRoom.bookmarksJson
                else -> "[]"
            }
            progressDao.upsert(
                ReadingProgressEntity(
                    bookMd5 = record.bookCode,
                    localBookId = localBook?.id ?: record.localBookId.ifBlank { prevRoom?.localBookId.orEmpty() },
                    title = record.title.ifBlank { localBook?.title ?: prevRoom?.title.orEmpty() },
                    currentPage = record.chapterIndex,
                    currentParagraphIndex = record.paragraphIndex,
                    totalPages = record.totalChapters.coerceAtLeast(1),
                    bookmarksJson = bookmarksJson,
                    timestamp = record.updatedAtMillis
                )
            )
            if (record.bookCode in updatedFromRemoteCodes && localBook != null) {
                libraryManager.updateReadingProgress(
                    bookId = localBook.id,
                    chapterIndex = record.chapterIndex,
                    paragraphIndex = record.paragraphIndex,
                    nowMillis = if (record.updatedAtMillis > 0L) record.updatedAtMillis else System.currentTimeMillis()
                )
                updatedLocalCount++
            }
        }

        val uploadFile = CloudSyncSecurity.resolveSafeChildFile(
            tempDir,
            CloudSyncConstants.BOOKTIFLO_POSITIONS_FILE
        )
        uploadFile.writeText(serializeReadingPositionsJson(merged.values.toList()), Charsets.UTF_8)

        val (uploaded, uploadMsg) = googleDriveProvider.uploadOrUpdateFileInFolder(
            folderId = folderId,
            localFile = uploadFile,
            remoteFileName = CloudSyncConstants.BOOKTIFLO_POSITIONS_FILE,
            contentMime = "application/json"
        )
        if (!uploaded) {
            return ReadingPositionSyncResult(
                success = false,
                updatedLocalCount = updatedLocalCount,
                totalSyncedBooks = merged.size,
                message = uploadMsg
            )
        }

        credentialStore.lastSyncAtMillis = System.currentTimeMillis()
        return ReadingPositionSyncResult(
            success = true,
            updatedLocalCount = updatedLocalCount,
            totalSyncedBooks = merged.size,
            message = "Đồng bộ vị trí đọc thành công (${merged.size} sách; cập nhật $updatedLocalCount sách từ Drive)."
        )
    }

    /**
     * Trả về `true` khi 2 thiết bị có vị trí đọc khác nhau nhưng khó kết luận tự động:
     * - Một bên thiếu dấu thời gian (`<= 0`), HOẶC
     * - Dấu thời gian hai bên quá gần nhau (trong vòng 2 phút), HOẶC
     * - Bên có thời gian mới hơn lại đứng ở chương/đoạn lùi hơn bên còn lại.
     */
    private fun isUncertainPositionConflict(
        local: BookReadingPositionRecord,
        remote: BookReadingPositionRecord
    ): Boolean {
        if (local.updatedAtMillis <= 0L || remote.updatedAtMillis <= 0L) return true
        val diffMillis = abs(local.updatedAtMillis - remote.updatedAtMillis)
        if (diffMillis <= CONFLICT_UNCERTAIN_WINDOW_MS) return true

        val newer = if (remote.updatedAtMillis > local.updatedAtMillis) remote else local
        val older = if (remote.updatedAtMillis > local.updatedAtMillis) local else remote
        val newerIsBehind = newer.chapterIndex < older.chapterIndex ||
            (newer.chapterIndex == older.chapterIndex && newer.paragraphIndex < older.paragraphIndex)
        return newerIsBehind
    }

    // -------------------------------------------------------------------------
    // CHỨC NĂNG 2: TẢI LÊN BỘ SƯU TẬP (`BookTiflo/Bộ sưu tập/<Tên bộ>`)
    // -------------------------------------------------------------------------

    suspend fun uploadCollections(
        selectedCollectionIds: Set<String>? = null,
        onProgress: (CollectionTransferProgress) -> Unit = {}
    ): CollectionTransferSummary = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext CollectionTransferSummary(
                success = false,
                message = "Chưa đăng nhập Google. Vui lòng đăng nhập trước khi tải lên bộ sưu tập."
            )
        }

        val (allBooks, allCollections) = libraryManager.loadLibraryIndex()
        val targetCollections = if (selectedCollectionIds.isNullOrEmpty()) {
            allCollections
        } else {
            allCollections.filter { it.id in selectedCollectionIds }
        }
        if (targetCollections.isEmpty()) {
            return@withContext CollectionTransferSummary(
                success = false,
                message = "Không có bộ sưu tập nào để tải lên. Hãy tạo bộ sưu tập trong Thư viện trước."
            )
        }

        val booksById = allBooks.associateBy { it.id }
        val totalBookSteps = targetCollections.sumOf { col ->
            col.bookIds.count { it in booksById }
        }.coerceAtLeast(1)

        val (collectionsRootId, rootErr) = googleDriveProvider.ensureFolderPath(
            listOf(
                CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER,
                CloudSyncConstants.BOOKTIFLO_COLLECTIONS_FOLDER
            )
        )
        if (collectionsRootId.isNullOrBlank()) {
            return@withContext CollectionTransferSummary(
                success = false,
                message = rootErr ?: "Không thể mở thư mục BookTiflo/Bộ sưu tập trên Google Drive."
            )
        }

        val tempDir = File(appContext.cacheDir, "booktiflo_col_up_${System.currentTimeMillis()}").apply { mkdirs() }
        var processedCollections = 0
        var uploadedBooks = 0
        var skippedBooks = 0
        var failedBooks = 0
        var currentStep = 0

        try {
            for (collection in targetCollections) {
                currentCoroutineContext().ensureActive()

                val safeFolderName = sanitizeDriveFolderName(collection.name)
                val (colFolderId, colErr) = googleDriveProvider.ensureFolderPath(
                    listOf(
                        CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER,
                        CloudSyncConstants.BOOKTIFLO_COLLECTIONS_FOLDER,
                        safeFolderName
                    )
                )
                if (colFolderId.isNullOrBlank()) {
                    return@withContext CollectionTransferSummary(
                        success = false,
                        processedCollections = processedCollections,
                        transferredBooks = uploadedBooks,
                        skippedBooks = skippedBooks,
                        failedBooks = failedBooks + 1,
                        message = colErr ?: "Không thể tạo thư mục bộ sưu tập \"${collection.name}\" trên Drive."
                    )
                }

                val (remoteFiles, listErr) = googleDriveProvider.listChildrenInFolder(
                    folderId = colFolderId,
                    foldersOnly = false
                )
                if (listErr != null) {
                    return@withContext CollectionTransferSummary(
                        success = false,
                        processedCollections = processedCollections,
                        transferredBooks = uploadedBooks,
                        skippedBooks = skippedBooks,
                        failedBooks = failedBooks,
                        message = listErr
                    )
                }
                val remoteByLowerName = remoteFiles.associateBy { it.name.lowercase(Locale.ROOT) }
                val manifestBooks = mutableListOf<ManifestBookEntry>()

                for ((orderIndex, bookId) in collection.bookIds.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val book = booksById[bookId] ?: continue
                    currentStep++

                    onProgress(
                        CollectionTransferProgress(
                            isUpload = true,
                            collectionName = collection.name,
                            currentBookIndex = currentStep,
                            totalBooks = totalBookSteps,
                            currentBookTitle = book.title,
                            transferredCount = uploadedBooks,
                            skippedCount = skippedBooks,
                            failedCount = failedBooks
                        )
                    )

                    val syncFile = libraryManager.getOrBuildSyncableBookFile(book)
                    if (syncFile == null || !syncFile.isFile || syncFile.length() <= 0L) {
                        failedBooks++
                        continue
                    }

                    val ext = syncFile.extension.lowercase(Locale.ROOT)
                    if (ext !in ALLOWED_BOOK_EXTENSIONS) {
                        failedBooks++
                        continue
                    }

                    val localMd5 = libraryManager.computeFileMd5(syncFile)
                    val localSize = syncFile.length()
                    val remoteFileName = buildCollectionBookFileName(book.title, ext, localMd5)
                    val existingRemote = remoteByLowerName[remoteFileName.lowercase(Locale.ROOT)]

                    val unchangedOnDrive = existingRemote != null && (
                        (!existingRemote.md5Checksum.isNullOrBlank() &&
                            localMd5.isNotBlank() &&
                            existingRemote.md5Checksum.equals(localMd5, ignoreCase = true)) ||
                            (existingRemote.sizeBytes == localSize && localSize > 0L)
                        )

                    if (unchangedOnDrive) {
                        skippedBooks++
                    } else {
                        val (ok, errMsg) = googleDriveProvider.uploadOrUpdateFileInFolder(
                            folderId = colFolderId,
                            localFile = syncFile,
                            remoteFileName = remoteFileName
                        )
                        if (!ok) {
                            if (errMsg.contains("hết dung lượng", ignoreCase = true) ||
                                errMsg.contains("Mất kết nối mạng", ignoreCase = true)
                            ) {
                                return@withContext CollectionTransferSummary(
                                    success = false,
                                    processedCollections = processedCollections,
                                    transferredBooks = uploadedBooks,
                                    skippedBooks = skippedBooks,
                                    failedBooks = failedBooks + 1,
                                    message = errMsg
                                )
                            }
                            failedBooks++
                            continue
                        }
                        uploadedBooks++
                    }

                    manifestBooks.add(
                        ManifestBookEntry(
                            order = orderIndex,
                            fileName = remoteFileName,
                            title = book.title,
                            author = book.author,
                            bookMd5 = localMd5,
                            sizeBytes = localSize,
                            sourceType = ext.uppercase(Locale.ROOT)
                        )
                    )
                }

                // Luôn cập nhật manifest.json chứa tên bộ, danh sách sách và đúng thứ tự sắp xếp
                currentCoroutineContext().ensureActive()
                val manifestFile = File(tempDir, "manifest_${collection.id}.json")
                manifestFile.writeText(
                    serializeCollectionManifest(
                        collectionId = collection.id,
                        collectionName = collection.name,
                        updatedAtMillis = System.currentTimeMillis(),
                        books = manifestBooks
                    ),
                    Charsets.UTF_8
                )
                val (manifestOk, manifestErr) = googleDriveProvider.uploadOrUpdateFileInFolder(
                    folderId = colFolderId,
                    localFile = manifestFile,
                    remoteFileName = CloudSyncConstants.COLLECTION_MANIFEST_FILE,
                    contentMime = "application/json"
                )
                if (!manifestOk) {
                    return@withContext CollectionTransferSummary(
                        success = false,
                        processedCollections = processedCollections,
                        transferredBooks = uploadedBooks,
                        skippedBooks = skippedBooks,
                        failedBooks = failedBooks,
                        message = manifestErr
                    )
                }
                processedCollections++
            }

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            val summaryMsg = buildString {
                append("Tải lên hoàn tất $processedCollections bộ sưu tập: ")
                append("đã tải lên $uploadedBooks sách, bỏ qua $skippedBooks sách không đổi")
                if (failedBooks > 0) append(", lỗi $failedBooks sách")
                append(".")
            }
            CollectionTransferSummary(
                success = true,
                processedCollections = processedCollections,
                transferredBooks = uploadedBooks,
                skippedBooks = skippedBooks,
                failedBooks = failedBooks,
                message = summaryMsg
            )
        } catch (_: CancellationException) {
            CollectionTransferSummary(
                success = false,
                cancelled = true,
                processedCollections = processedCollections,
                transferredBooks = uploadedBooks,
                skippedBooks = skippedBooks,
                failedBooks = failedBooks,
                message = "Đã hủy tải lên bộ sưu tập (đã đẩy $uploadedBooks sách, bỏ qua $skippedBooks sách)."
            )
        } catch (_: Throwable) {
            CollectionTransferSummary(
                success = false,
                processedCollections = processedCollections,
                transferredBooks = uploadedBooks,
                skippedBooks = skippedBooks,
                failedBooks = failedBooks,
                message = "Lỗi khi tải lên bộ sưu tập. Vui lòng kiểm tra mạng và thử lại."
            )
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    // -------------------------------------------------------------------------
    // CHỨC NĂNG 3: LIỆT KÊ & TẢI VỀ BỘ SƯU TẬP (`BookTiflo/Bộ sưu tập`)
    // -------------------------------------------------------------------------

    suspend fun listRemoteCollections(): Pair<List<RemoteCollectionPreview>, String?> =
        withContext(Dispatchers.IO) {
            if (!googleDriveProvider.isConnected()) {
                return@withContext emptyList<RemoteCollectionPreview>() to
                    "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
            }

            val (collectionsFolderId, folderErr) = googleDriveProvider.findFolderPath(
                listOf(
                    CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER,
                    CloudSyncConstants.BOOKTIFLO_COLLECTIONS_FOLDER
                )
            )
            if (folderErr != null) {
                return@withContext emptyList<RemoteCollectionPreview>() to folderErr
            }
            if (collectionsFolderId.isNullOrBlank()) {
                return@withContext emptyList<RemoteCollectionPreview>() to
                    "Chưa có bộ sưu tập nào trong thư mục BookTiflo/Bộ sưu tập trên Google Drive."
            }

            val (subfolders, listErr) = googleDriveProvider.listChildrenInFolder(
                folderId = collectionsFolderId,
                foldersOnly = true
            )
            if (listErr != null) {
                return@withContext emptyList<RemoteCollectionPreview>() to listErr
            }
            if (subfolders.isEmpty()) {
                return@withContext emptyList<RemoteCollectionPreview>() to
                    "Chưa có bộ sưu tập nào trên Google Drive."
            }

            val tempDir = File(appContext.cacheDir, "booktiflo_col_list_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val previews = mutableListOf<RemoteCollectionPreview>()
                for (folder in subfolders) {
                    currentCoroutineContext().ensureActive()
                    val folderId = folder.remoteId ?: continue
                    val (manifestMeta, _) = googleDriveProvider.findFileInFolder(
                        folderId = folderId,
                        remoteFileName = CloudSyncConstants.COLLECTION_MANIFEST_FILE
                    )
                    var displayName = folder.name
                    var bookCount = 0
                    var updatedAt = folder.modifiedTime

                    if (manifestMeta?.remoteId != null &&
                        manifestMeta.sizeBytes <= GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES
                    ) {
                        val tmpManifest = File(tempDir, "m_${folderId.take(16)}.json")
                        val dl = googleDriveProvider.downloadFileByIdWithLimit(
                            fileId = manifestMeta.remoteId,
                            destinationFile = tmpManifest,
                            maxBytes = GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES
                        )
                        if (dl.success && tmpManifest.isFile) {
                            val parsed = parseCollectionManifest(tmpManifest.readText(Charsets.UTF_8))
                            if (parsed != null) {
                                if (parsed.collectionName.isNotBlank()) displayName = parsed.collectionName
                                bookCount = parsed.books.size
                                if (parsed.updatedAtMillis > 0L) updatedAt = parsed.updatedAtMillis
                            }
                        }
                    } else {
                        val (children, _) = googleDriveProvider.listChildrenInFolder(folderId, foldersOnly = false)
                        bookCount = children.count { isAllowedBookExtension(it.name) }
                    }

                    previews.add(
                        RemoteCollectionPreview(
                            folderId = folderId,
                            name = displayName,
                            bookCount = bookCount,
                            updatedAtMillis = updatedAt,
                            manifestFileId = manifestMeta?.remoteId
                        )
                    )
                }
                previews.sortedByDescending { it.updatedAtMillis } to null
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList<RemoteCollectionPreview>() to
                    "Không thể đọc danh sách bộ sưu tập trên Google Drive."
            } finally {
                runCatching { tempDir.deleteRecursively() }
            }
        }

    suspend fun downloadCollections(
        selectedCollections: List<RemoteCollectionPreview>,
        onProgress: (CollectionTransferProgress) -> Unit = {}
    ): CollectionTransferSummary = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext CollectionTransferSummary(
                success = false,
                message = "Chưa đăng nhập Google. Vui lòng đăng nhập trước khi tải về bộ sưu tập."
            )
        }
        if (selectedCollections.isEmpty()) {
            return@withContext CollectionTransferSummary(
                success = false,
                message = "Vui lòng chọn ít nhất một bộ sưu tập để tải về."
            )
        }

        val tempDir = File(appContext.cacheDir, "booktiflo_col_dl_${System.currentTimeMillis()}").apply { mkdirs() }
        var processedCollections = 0
        var downloadedBooks = 0
        var skippedBooks = 0
        var failedBooks = 0
        var currentStep = 0
        val estimatedTotalBooks = selectedCollections.sumOf { it.bookCount.coerceAtLeast(1) }.coerceAtLeast(1)

        try {
            // Xây dựng bảng MD5 sách hiện có trên máy để bỏ qua không ghi đè
            val (initialBooks, _) = libraryManager.loadLibraryIndex()
            val localMd5ToBookId = LinkedHashMap<String, String>()
            for (book in initialBooks) {
                val md5 = libraryManager.computeBookMd5(book)
                if (md5.isNotBlank()) localMd5ToBookId[md5.lowercase(Locale.ROOT)] = book.id
            }
            val progressByMd5 = progressDao.getAll().associateBy { it.bookMd5.lowercase(Locale.ROOT) }

            for (preview in selectedCollections) {
                currentCoroutineContext().ensureActive()

                val (remoteFiles, listErr) = googleDriveProvider.listChildrenInFolder(
                    folderId = preview.folderId,
                    foldersOnly = false
                )
                if (listErr != null) {
                    return@withContext CollectionTransferSummary(
                        success = false,
                        processedCollections = processedCollections,
                        transferredBooks = downloadedBooks,
                        skippedBooks = skippedBooks,
                        failedBooks = failedBooks,
                        message = listErr
                    )
                }
                val remoteFilesByLowerName = remoteFiles.associateBy { it.name.lowercase(Locale.ROOT) }

                // Đọc manifest.json (nếu có) để lấy đúng tên bộ sưu tập và thứ tự sách
                val manifestItem = remoteFilesByLowerName[CloudSyncConstants.COLLECTION_MANIFEST_FILE]
                val manifest = if (manifestItem?.remoteId != null &&
                    manifestItem.sizeBytes <= GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES
                ) {
                    val tmpManifest = CloudSyncSecurity.resolveSafeChildFile(
                        tempDir,
                        "manifest_${preview.folderId.take(12)}.json"
                    )
                    val dl = googleDriveProvider.downloadFileByIdWithLimit(
                        fileId = manifestItem.remoteId,
                        destinationFile = tmpManifest,
                        maxBytes = GoogleDriveProvider.MAX_JSON_DOWNLOAD_BYTES
                    )
                    if (dl.cancelled) {
                        return@withContext cancelledDownloadSummary(
                            processedCollections, downloadedBooks, skippedBooks, failedBooks
                        )
                    }
                    if (dl.success && tmpManifest.isFile) {
                        parseCollectionManifest(tmpManifest.readText(Charsets.UTF_8))
                    } else null
                } else {
                    null
                }

                val collectionName = manifest?.collectionName?.takeIf { it.isNotBlank() } ?: preview.name
                val orderedEntries = manifest?.books?.sortedBy { it.order } ?: remoteFiles
                    .filter { isAllowedBookExtension(it.name) }
                    .mapIndexed { idx, fileItem ->
                        ManifestBookEntry(
                            order = idx,
                            fileName = fileItem.name,
                            title = stripMd5Suffix(fileItem.name.substringBeforeLast('.')),
                            author = "",
                            bookMd5 = fileItem.md5Checksum.orEmpty(),
                            sizeBytes = fileItem.sizeBytes,
                            sourceType = fileItem.name.substringAfterLast('.', "").uppercase(Locale.ROOT)
                        )
                    }

                val orderedLocalBookIds = mutableListOf<String>()

                for (entry in orderedEntries) {
                    currentCoroutineContext().ensureActive()
                    currentStep++

                    onProgress(
                        CollectionTransferProgress(
                            isUpload = false,
                            collectionName = collectionName,
                            currentBookIndex = currentStep,
                            totalBooks = maxOf(estimatedTotalBooks, currentStep),
                            currentBookTitle = entry.title.ifBlank { entry.fileName },
                            transferredCount = downloadedBooks,
                            skippedCount = skippedBooks,
                            failedCount = failedBooks
                        )
                    )

                    // 1. Nếu sách đã có trên máy (trùng MD5) -> bỏ qua tải về, không ghi đè, vẫn giữ đúng thứ tự trong bộ
                    val manifestMd5Lower = entry.bookMd5.trim().lowercase(Locale.ROOT)
                    if (manifestMd5Lower.isNotBlank() && manifestMd5Lower in localMd5ToBookId) {
                        val existingId = localMd5ToBookId[manifestMd5Lower]!!
                        if (existingId !in orderedLocalBookIds) orderedLocalBookIds.add(existingId)
                        skippedBooks++
                        continue
                    }

                    // 2. Kiểm tra định dạng tệp hợp lệ (.epub, .pdf, .txt) trước khi tải
                    val safeName = CloudSyncSecurity.sanitizeFileName(entry.fileName)
                    val ext = safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext !in ALLOWED_BOOK_EXTENSIONS) {
                        failedBooks++
                        continue
                    }

                    val remoteFileItem = remoteFilesByLowerName[entry.fileName.lowercase(Locale.ROOT)]
                        ?: remoteFilesByLowerName[safeName.lowercase(Locale.ROOT)]
                    val remoteId = remoteFileItem?.remoteId
                    if (remoteId.isNullOrBlank()) {
                        failedBooks++
                        continue
                    }

                    // 3. Kiểm tra giới hạn dung lượng trước khi tải
                    if (remoteFileItem.sizeBytes > GoogleDriveProvider.MAX_DOWNLOAD_BYTES) {
                        failedBooks++
                        continue
                    }

                    // Kiểm tra MD5 từ metadata Drive một lần nữa trước khi tải
                    val remoteMd5Lower = remoteFileItem.md5Checksum?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    if (remoteMd5Lower.isNotBlank() && remoteMd5Lower in localMd5ToBookId) {
                        val existingId = localMd5ToBookId[remoteMd5Lower]!!
                        if (existingId !in orderedLocalBookIds) orderedLocalBookIds.add(existingId)
                        skippedBooks++
                        continue
                    }

                    val localTempBook = CloudSyncSecurity.resolveSafeChildFile(tempDir, safeName)
                    val dl = googleDriveProvider.downloadFileByIdWithLimit(
                        fileId = remoteId,
                        destinationFile = localTempBook,
                        maxBytes = GoogleDriveProvider.MAX_DOWNLOAD_BYTES
                    )
                    if (dl.cancelled) {
                        return@withContext cancelledDownloadSummary(
                            processedCollections, downloadedBooks, skippedBooks, failedBooks
                        )
                    }
                    if (!dl.success || !localTempBook.isFile) {
                        failedBooks++
                        continue
                    }

                    // 4. Kiểm tra dung lượng & chữ ký định dạng tệp trước khi nạp vào bộ nhớ ứng dụng
                    val (isValidBook, _) = validateDownloadedBookFile(localTempBook, ext)
                    if (!isValidBook) {
                        runCatching { localTempBook.delete() }
                        failedBooks++
                        continue
                    }

                    val downloadedMd5Lower = libraryManager.computeFileMd5(localTempBook).lowercase(Locale.ROOT)
                    if (downloadedMd5Lower.isNotBlank() && downloadedMd5Lower in localMd5ToBookId) {
                        val existingId = localMd5ToBookId[downloadedMd5Lower]!!
                        if (existingId !in orderedLocalBookIds) orderedLocalBookIds.add(existingId)
                        skippedBooks++
                        runCatching { localTempBook.delete() }
                        continue
                    }

                    // 5. Nạp sách an toàn vào thư viện cục bộ (không thực thi gì từ tệp)
                    val fallbackTitle = entry.title.ifBlank { stripMd5Suffix(localTempBook.nameWithoutExtension) }
                    val importResult = libraryManager.importBookFromLocalFile(
                        context = appContext,
                        localFile = localTempBook,
                        fallbackTitle = fallbackTitle
                    )
                    runCatching { localTempBook.delete() }

                    val imported = importResult.getOrNull()
                    if (imported == null) {
                        failedBooks++
                        continue
                    }

                    downloadedBooks++
                    orderedLocalBookIds.add(imported.id)
                    if (downloadedMd5Lower.isNotBlank()) {
                        localMd5ToBookId[downloadedMd5Lower] = imported.id
                        val syncedProgress = progressByMd5[downloadedMd5Lower]
                        if (syncedProgress != null) {
                            libraryManager.updateReadingProgress(
                                bookId = imported.id,
                                chapterIndex = syncedProgress.currentPage,
                                paragraphIndex = syncedProgress.currentParagraphIndex,
                                nowMillis = syncedProgress.timestamp
                            )
                            progressDao.upsert(syncedProgress.copy(localBookId = imported.id))
                        }
                    }
                }

                // 6. Tái tạo hoặc cập nhật bộ sưu tập với đúng tên và đúng thứ tự sách từ manifest.json
                if (orderedLocalBookIds.isNotEmpty() || manifest != null) {
                    reconstructCollectionWithOrder(collectionName, orderedLocalBookIds)
                }
                processedCollections++
            }

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            val msg = buildString {
                append("Tải về hoàn tất $processedCollections bộ sưu tập: ")
                append("thêm mới $downloadedBooks sách, bỏ qua $skippedBooks sách đã có")
                if (failedBooks > 0) append(", bỏ qua $failedBooks tệp lỗi/không hợp lệ")
                append(".")
            }
            CollectionTransferSummary(
                success = true,
                processedCollections = processedCollections,
                transferredBooks = downloadedBooks,
                skippedBooks = skippedBooks,
                failedBooks = failedBooks,
                message = msg
            )
        } catch (_: CancellationException) {
            cancelledDownloadSummary(processedCollections, downloadedBooks, skippedBooks, failedBooks)
        } catch (_: Throwable) {
            CollectionTransferSummary(
                success = false,
                processedCollections = processedCollections,
                transferredBooks = downloadedBooks,
                skippedBooks = skippedBooks,
                failedBooks = failedBooks,
                message = "Tải về bộ sưu tập thất bại. Vui lòng kiểm tra kết nối mạng và thử lại."
            )
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private fun cancelledDownloadSummary(
        processedCollections: Int,
        downloadedBooks: Int,
        skippedBooks: Int,
        failedBooks: Int
    ): CollectionTransferSummary {
        return CollectionTransferSummary(
            success = false,
            cancelled = true,
            processedCollections = processedCollections,
            transferredBooks = downloadedBooks,
            skippedBooks = skippedBooks,
            failedBooks = failedBooks,
            message = "Đã hủy tải về bộ sưu tập (đã tải $downloadedBooks sách, bỏ qua $skippedBooks sách)."
        )
    }

    private fun reconstructCollectionWithOrder(
        collectionName: String,
        orderedBookIds: List<String>
    ) {
        val cleanName = collectionName.trim().ifBlank { "Bộ sưu tập Drive" }
        val (_, existingCollections) = libraryManager.loadLibraryIndex()
        val existing = existingCollections.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        val targetId = if (existing != null) {
            existing.id
        } else {
            val createdList = libraryManager.createCollection(cleanName)
            createdList.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }?.id ?: return
        }
        val mergedOrderedIds = LinkedHashSet<String>()
        mergedOrderedIds.addAll(orderedBookIds)
        if (existing != null) {
            // Giữ lại các sách cục bộ trước đó thuộc cùng bộ sưu tập nếu không nằm trong manifest
            mergedOrderedIds.addAll(existing.bookIds)
        }
        libraryManager.setCollectionBooks(targetId, mergedOrderedIds)
    }

    // -------------------------------------------------------------------------
    // JSON Serialization & Security Validation Helpers
    // -------------------------------------------------------------------------

    private fun serializeReadingPositionsJson(records: List<BookReadingPositionRecord>): String {
        val arr = JSONArray()
        for (item in records.sortedByDescending { it.updatedAtMillis }) {
            arr.put(
                JSONObject().apply {
                    put("bookCode", item.bookCode)
                    put("localBookId", item.localBookId)
                    put("title", item.title)
                    put("chapterIndex", item.chapterIndex)
                    put("paragraphIndex", item.paragraphIndex)
                    put("totalChapters", item.totalChapters)
                    put("updatedAtMillis", item.updatedAtMillis)
                }
            )
        }
        return JSONObject().apply {
            put("formatVersion", 1)
            put("appName", CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER)
            put("updatedAtMillis", System.currentTimeMillis())
            put("positions", arr)
        }.toString(2)
    }

    private fun parseReadingPositionsJson(raw: String): List<BookReadingPositionRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("positions") ?: JSONArray()
            val list = ArrayList<BookReadingPositionRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val code = obj.optString("bookCode").trim()
                if (code.isEmpty()) continue
                list.add(
                    BookReadingPositionRecord(
                        bookCode = code,
                        localBookId = obj.optString("localBookId", "").trim(),
                        title = obj.optString("title", "").trim(),
                        chapterIndex = obj.optInt("chapterIndex", 0).coerceAtLeast(0),
                        paragraphIndex = obj.optInt("paragraphIndex", 0).coerceAtLeast(0),
                        totalChapters = obj.optInt("totalChapters", 1).coerceAtLeast(1),
                        updatedAtMillis = obj.optLong("updatedAtMillis", 0L).coerceAtLeast(0L)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun serializeCollectionManifest(
        collectionId: String,
        collectionName: String,
        updatedAtMillis: Long,
        books: List<ManifestBookEntry>
    ): String {
        val arr = JSONArray()
        for (book in books) {
            arr.put(
                JSONObject().apply {
                    put("order", book.order)
                    put("fileName", book.fileName)
                    put("title", book.title)
                    put("author", book.author)
                    put("bookMd5", book.bookMd5)
                    put("sizeBytes", book.sizeBytes)
                    put("sourceType", book.sourceType)
                }
            )
        }
        return JSONObject().apply {
            put("formatVersion", 1)
            put("collectionId", collectionId)
            put("collectionName", collectionName)
            put("updatedAtMillis", updatedAtMillis)
            put("books", arr)
        }.toString(2)
    }

    private fun parseCollectionManifest(raw: String): CollectionManifest? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val name = root.optString("collectionName", "").trim()
            val updatedAt = root.optLong("updatedAtMillis", 0L)
            val arr = root.optJSONArray("books") ?: JSONArray()
            val books = ArrayList<ManifestBookEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fileName = obj.optString("fileName", "").trim()
                if (fileName.isEmpty()) continue
                books.add(
                    ManifestBookEntry(
                        order = obj.optInt("order", i),
                        fileName = fileName,
                        title = obj.optString("title", "").trim(),
                        author = obj.optString("author", "").trim(),
                        bookMd5 = obj.optString("bookMd5", "").trim(),
                        sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                        sourceType = obj.optString("sourceType", "").trim()
                    )
                )
            }
            CollectionManifest(
                collectionName = name,
                updatedAtMillis = updatedAt,
                books = books
            )
        }.getOrNull()
    }

    private fun sanitizeDriveFolderName(rawName: String): String {
        val cleaned = rawName
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), "_")
            .replace("..", "_")
            .trim('.', ' ')
        return cleaned.take(100).ifBlank { "Bộ sưu tập" }
    }

    private fun buildCollectionBookFileName(title: String, ext: String, md5: String): String {
        val safeExt = ext.lowercase(Locale.ROOT).takeIf { it in ALLOWED_BOOK_EXTENSIONS } ?: "epub"
        val cleanTitle = CloudSyncSecurity.sanitizeFileName(title.ifBlank { "Sach" }).take(80)
        val shortHash = md5.take(8)
        return if (shortHash.isNotEmpty()) {
            "${cleanTitle}_${shortHash}.$safeExt"
        } else {
            "$cleanTitle.$safeExt"
        }
    }

    private fun stripMd5Suffix(nameWithoutExt: String): String {
        return nameWithoutExt.replace(Regex("_[0-9a-fA-F]{8}$"), "").ifBlank { nameWithoutExt }
    }

    private fun isAllowedBookExtension(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in ALLOWED_BOOK_EXTENSIONS
    }

    /**
     * Kiểm tra kích thước (<= 50 MB) và chữ ký nhị phân (magic bytes) của tệp sách tải từ Drive
     * trước khi ghi/nạp vào bộ nhớ ứng dụng. Chỉ chấp nhận `.epub`, `.pdf`, `.txt`.
     */
    internal fun validateDownloadedBookFile(file: File, expectedExtension: String): Pair<Boolean, String> {
        if (!file.isFile || !file.canRead()) {
            return false to "Tệp tải về không tồn tại."
        }
        val size = file.length()
        if (size <= 0L || size > GoogleDriveProvider.MAX_DOWNLOAD_BYTES) {
            return false to "Dung lượng tệp vượt quá giới hạn tối đa 50 MB hoặc tệp bị rỗng."
        }
        val ext = expectedExtension.lowercase(Locale.ROOT)
        if (ext !in ALLOWED_BOOK_EXTENSIONS) {
            return false to "Định dạng tệp .$ext không được phép tải về."
        }

        val header = ByteArray(4096)
        val bytesRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(-1)
        if (bytesRead <= 0) {
            return false to "Không thể đọc nội dung tệp tải về."
        }

        return when (ext) {
            "epub" -> {
                val isZipHeader = bytesRead >= 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
                if (isZipHeader) true to "" else false to "Tệp EPUB không đúng chữ ký định dạng hợp lệ."
            }
            "pdf" -> {
                val isPdfHeader = bytesRead >= 5 &&
                    header[0] == 0x25.toByte() && // %
                    header[1] == 0x50.toByte() && // P
                    header[2] == 0x44.toByte() && // D
                    header[3] == 0x46.toByte() && // F
                    header[4] == 0x2D.toByte()    // -
                if (isPdfHeader) true to "" else false to "Tệp PDF không đúng định dạng hợp lệ."
            }
            "txt" -> {
                val hasBinaryHeader = (bytesRead >= 4 && header[0] == 0x7F.toByte() && header[1] == 0x45.toByte() && header[2] == 0x4C.toByte() && header[3] == 0x46.toByte()) || // ELF
                    (bytesRead >= 2 && header[0] == 0x4D.toByte() && header[1] == 0x5A.toByte()) || // MZ
                    (bytesRead >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() && header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) || // ZIP/APK
                    (bytesRead >= 4 && header[0] == 0x64.toByte() && header[1] == 0x65.toByte() && header[2] == 0x78.toByte() && header[3] == 0x0A.toByte()) // DEX
                if (hasBinaryHeader) {
                    return false to "Tệp TXT chứa dữ liệu nhị phân không hợp lệ."
                }
                for (i in 0 until bytesRead) {
                    if (header[i] == 0x00.toByte()) {
                        return false to "Tệp TXT không phải văn bản thuần hợp lệ."
                    }
                }
                true to ""
            }
            else -> false to "Định dạng tệp không được hỗ trợ."
        }
    }

    companion object {
        private const val CONFLICT_UNCERTAIN_WINDOW_MS = 2L * 60L * 1000L // 2 phút
        val ALLOWED_BOOK_EXTENSIONS = setOf("epub", "pdf", "txt")
    }
}
