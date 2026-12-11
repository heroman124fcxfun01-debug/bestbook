package com.example.sync

import android.content.Context
import android.content.Intent
import com.example.data.AppDatabase
import com.example.data.LibraryManager
import com.example.data.ReadingProgressDao
import com.example.data.ReadingProgressEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

/**
 * Central Cloud Sync Orchestrator (`SyncManager`) coordinating:
 * - Active provider selection & secure credential storage ([CloudSyncCredentialStore])
 * - Three modular [CloudSyncProvider] implementations (Google Drive, Dropbox, WebDAV)
 * - Two-way timestamp-based reading progress merge (`reading_progress.json` <-> Room/LibraryManager)
 * - Two-way EPUB/PDF book library sync (`MyBookReader_Sync`)
 */
class SyncManager(
    context: Context,
    val credentialStore: CloudSyncCredentialStore = CloudSyncCredentialStore(context),
    val googleDriveProvider: GoogleDriveProvider = GoogleDriveProvider(context, credentialStore),
    val dropboxProvider: DropboxProvider = DropboxProvider(credentialStore),
    val webDavProvider: WebDavProvider = WebDavProvider(credentialStore),
    private val libraryManager: LibraryManager = LibraryManager(context),
    private val progressDao: ReadingProgressDao = AppDatabase.getInstance(context).readingProgressDao()
) {
    private val appContext = context.applicationContext

    fun getActiveProviderType(): CloudProviderType = credentialStore.activeProvider

    fun setActiveProviderType(type: CloudProviderType) {
        credentialStore.activeProvider = type
    }

    fun getActiveProvider(): CloudSyncProvider? {
        return when (credentialStore.activeProvider) {
            CloudProviderType.GOOGLE_DRIVE -> googleDriveProvider
            CloudProviderType.DROPBOX -> dropboxProvider
            CloudProviderType.WEBDAV -> webDavProvider
            CloudProviderType.NONE -> null
        }
    }

    fun getProvider(type: CloudProviderType): CloudSyncProvider? {
        return when (type) {
            CloudProviderType.GOOGLE_DRIVE -> googleDriveProvider
            CloudProviderType.DROPBOX -> dropboxProvider
            CloudProviderType.WEBDAV -> webDavProvider
            CloudProviderType.NONE -> null
        }
    }

    // -------------------------------------------------------------------------
    // Authentication & Connection Flows
    // -------------------------------------------------------------------------

    fun buildGoogleSignInIntent(): Intent = googleDriveProvider.buildSignInIntent()

    fun handleGoogleSignInResult(data: Intent?): Pair<Boolean, String> {
        return googleDriveProvider.handleSignInResult(data)
    }

    suspend fun cacheGoogleAccessTokenAfterSignIn(): Boolean {
        return googleDriveProvider.cacheAccessTokenAfterSignIn()
    }

    fun startDropboxOAuth2PKCE(activityContext: Context): Pair<Boolean, String> {
        return dropboxProvider.startOAuth2PKCE(activityContext)
    }

    suspend fun consumeDropboxAuthOnResume(): Pair<Boolean, String>? {
        return dropboxProvider.consumePendingAuthResult()
    }

    suspend fun testWebDavConnection(
        serverUrl: String,
        username: String,
        password: String,
        persistOnSuccess: Boolean
    ): Pair<Boolean, String> {
        return webDavProvider.testAndSaveConnection(
            rawServerUrl = serverUrl,
            username = username,
            password = password,
            persistOnSuccess = persistOnSuccess
        )
    }

    suspend fun disconnectProvider(type: CloudProviderType) {
        getProvider(type)?.disconnect()
    }

    suspend fun listRemoteFiles(providerType: CloudProviderType = getActiveProviderType()): List<CloudFileItem> {
        val provider = getProvider(providerType) ?: return emptyList()
        if (!provider.isConnected()) return emptyList()
        return provider.listFiles().sortedByDescending { it.modifiedTime }
    }

    // -------------------------------------------------------------------------
    // 1. syncProgress(): Download reading_progress.json -> Merge by timestamp -> Upload back
    // -------------------------------------------------------------------------

    suspend fun syncProgress(
        providerOverride: CloudSyncProvider? = null
    ): SyncProgressSummary = withContext(Dispatchers.IO) {
        val provider = providerOverride ?: getActiveProvider()
            ?: return@withContext SyncProgressSummary(
                success = false,
                message = "Chưa chọn dịch vụ đồng bộ đám mây nào."
            )

        if (!provider.isConnected()) {
            return@withContext SyncProgressSummary(
                success = false,
                message = "Dịch vụ ${getActiveProviderType().displayName} chưa được kết nối."
            )
        }

        val syncTempDir = File(appContext.cacheDir, "cloud_sync_progress_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            // Step A: Refresh local Room records from LibraryManager so local state is up to date
            val (localBooks, _) = libraryManager.loadLibraryIndex()
            val bookByMd5 = LinkedHashMap<String, com.example.data.LibraryBook>()
            val existingRoomByMd5 = progressDao.getAll().associateBy { it.bookMd5 }

            for (book in localBooks) {
                val md5 = libraryManager.computeBookMd5(book)
                if (md5.isBlank()) continue
                bookByMd5[md5] = book
                val existing = existingRoomByMd5[md5]
                val localTimestamp = maxOf(book.lastOpenedAtMillis, book.addedAtMillis)
                val bookmarksJson = libraryManager.loadBookBookmarksJson(book.id)

                if (existing == null || localTimestamp >= existing.timestamp) {
                    progressDao.upsert(
                        ReadingProgressEntity(
                            bookMd5 = md5,
                            localBookId = book.id,
                            title = book.title,
                            currentPage = book.lastChapterIndex,
                            currentParagraphIndex = book.lastParagraphIndex,
                            totalPages = book.chapterCount.coerceAtLeast(1),
                            bookmarksJson = bookmarksJson,
                            timestamp = localTimestamp
                        )
                    )
                }
            }

            val localEntities = progressDao.getAll()
            val localItems = localEntities.map { entity ->
                BookReadingProgressItem(
                    bookMd5 = entity.bookMd5,
                    title = entity.title,
                    currentPage = entity.currentPage,
                    currentParagraphIndex = entity.currentParagraphIndex,
                    totalPages = entity.totalPages,
                    bookmarks = ReadingProgressPayload.parseBookmarksJson(entity.bookmarksJson),
                    timestamp = entity.timestamp
                )
            }

            // Step B: Download remote `reading_progress.json` (if it already exists on cloud)
            val remoteFile = CloudSyncSecurity.resolveSafeChildFile(
                syncTempDir,
                CloudSyncConstants.PROGRESS_FILE_NAME
            )
            val downloaded = runCatching {
                provider.downloadFile(CloudSyncConstants.PROGRESS_FILE_NAME, remoteFile)
            }.getOrDefault(false)

            val remotePayload = if (downloaded && remoteFile.isFile && remoteFile.length() > 0L) {
                ReadingProgressPayload.fromJsonString(remoteFile.readText(Charsets.UTF_8))
            } else {
                ReadingProgressPayload()
            }

            // Step C: Merge by book MD5 & timestamp (newer timestamp wins)
            val mergeResult = mergeReadingProgress(localItems, remotePayload.books)

            // Step D: Persist merged updates into Room & LibraryManager
            var localUpdatedCount = 0
            for (merged in mergeResult.mergedBooks) {
                val localBook = bookByMd5[merged.bookMd5]
                val prevLocal = localEntities.firstOrNull { it.bookMd5 == merged.bookMd5 }
                val bookmarksJson = ReadingProgressPayload.serializeBookmarksJson(merged.bookmarks)

                progressDao.upsert(
                    ReadingProgressEntity(
                        bookMd5 = merged.bookMd5,
                        localBookId = localBook?.id ?: prevLocal?.localBookId.orEmpty(),
                        title = merged.title.ifBlank { localBook?.title ?: prevLocal?.title.orEmpty() },
                        currentPage = merged.currentPage,
                        currentParagraphIndex = merged.currentParagraphIndex,
                        totalPages = merged.totalPages.coerceAtLeast(1),
                        bookmarksJson = bookmarksJson,
                        timestamp = merged.timestamp
                    )
                )

                if (merged.bookMd5 in mergeResult.updatedFromRemoteMd5s) {
                    localUpdatedCount++
                    if (localBook != null) {
                        libraryManager.updateReadingProgress(
                            bookId = localBook.id,
                            chapterIndex = merged.currentPage,
                            paragraphIndex = merged.currentParagraphIndex,
                            nowMillis = merged.timestamp
                        )
                        libraryManager.saveBookBookmarksJson(localBook.id, bookmarksJson)
                    }
                }
            }

            // Step E: Upload merged `reading_progress.json` back to cloud
            val mergedPayload = ReadingProgressPayload(
                version = 1,
                updatedAt = System.currentTimeMillis(),
                books = mergeResult.mergedBooks
            )
            val uploadFile = CloudSyncSecurity.resolveSafeChildFile(
                syncTempDir,
                CloudSyncConstants.PROGRESS_FILE_NAME
            )
            uploadFile.writeText(mergedPayload.toJsonString(), Charsets.UTF_8)

            val uploaded = provider.uploadFile(uploadFile, CloudSyncConstants.PROGRESS_FILE_NAME)
            if (!uploaded) {
                return@withContext SyncProgressSummary(
                    success = false,
                    localUpdatedCount = localUpdatedCount,
                    totalTrackedBooks = mergeResult.mergedBooks.size,
                    message = "Không thể đẩy tệp ${CloudSyncConstants.PROGRESS_FILE_NAME} lên đám mây."
                )
            }

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            SyncProgressSummary(
                success = true,
                localUpdatedCount = localUpdatedCount,
                cloudUploadedCount = mergeResult.mergedBooks.size,
                totalTrackedBooks = mergeResult.mergedBooks.size,
                message = "Đồng bộ tiến độ thành công: cập nhật $localUpdatedCount sách từ đám mây, lưu ${mergeResult.mergedBooks.size} bản ghi lên ${CloudSyncConstants.PROGRESS_FILE_NAME}."
            )
        } catch (t: Throwable) {
            SyncProgressSummary(
                success = false,
                message = "Lỗi đồng bộ tiến độ đọc: ${t.message ?: "Không xác định"}"
            )
        } finally {
            syncTempDir.deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // 2. syncBooks(): Two-way EPUB/PDF file sync inside `MyBookReader_Sync`
    // -------------------------------------------------------------------------

    suspend fun syncBooks(
        providerOverride: CloudSyncProvider? = null
    ): SyncBooksSummary = withContext(Dispatchers.IO) {
        val provider = providerOverride ?: getActiveProvider()
            ?: return@withContext SyncBooksSummary(
                success = false,
                message = "Chưa chọn dịch vụ đồng bộ đám mây nào."
            )

        if (!provider.isConnected()) {
            return@withContext SyncBooksSummary(
                success = false,
                message = "Dịch vụ ${getActiveProviderType().displayName} chưa được kết nối."
            )
        }

        val downloadTempDir = File(appContext.cacheDir, "cloud_sync_books_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val remoteFiles = provider.listFiles()
            val remoteBookFiles = remoteFiles.filter { isSupportedBookFileName(it.name) }
            val remoteByLowerName = remoteBookFiles.associateBy { it.name.lowercase(Locale.ROOT) }

            val (localBooks, _) = libraryManager.loadLibraryIndex()
            val localMd5Set = HashSet<String>(localBooks.size * 2)
            val localRemoteNameSet = HashSet<String>(localBooks.size * 2)

            var uploadedCount = 0
            var downloadedCount = 0
            var skippedCount = 0

            // Phase 1: Upload local EPUB/PDF books that do not exist yet on cloud
            for (book in localBooks) {
                val md5 = libraryManager.computeBookMd5(book)
                if (md5.isNotBlank()) localMd5Set.add(md5)

                val syncFile = libraryManager.getOrBuildSyncableBookFile(book)
                if (syncFile == null || !syncFile.isFile) {
                    skippedCount++
                    continue
                }

                val remoteFileName = buildRemoteBookFileName(book.title, syncFile.extension, md5)
                val lowerRemote = remoteFileName.lowercase(Locale.ROOT)
                localRemoteNameSet.add(lowerRemote)

                // Also consider matching by clean title without suffix if user uploaded manually
                val simpleName = buildSimpleBookFileName(book.title, syncFile.extension).lowercase(Locale.ROOT)
                localRemoteNameSet.add(simpleName)

                val existsOnCloud = lowerRemote in remoteByLowerName || simpleName in remoteByLowerName
                if (!existsOnCloud) {
                    val ok = provider.uploadFile(syncFile, remoteFileName)
                    if (ok) uploadedCount++ else skippedCount++
                } else {
                    skippedCount++
                }
            }

            // Phase 2: Download remote EPUB/PDF books missing locally
            val progressByMd5 = progressDao.getAll().associateBy { it.bookMd5 }
            for (remoteItem in remoteBookFiles) {
                val lowerName = remoteItem.name.lowercase(Locale.ROOT)
                if (lowerName in localRemoteNameSet) continue

                val safeDest = CloudSyncSecurity.resolveSafeChildFile(downloadTempDir, remoteItem.name)
                val ok = provider.downloadFile(remoteItem.name, safeDest)
                if (!ok || !safeDest.isFile || safeDest.length() <= 0L) {
                    skippedCount++
                    continue
                }

                val downloadedMd5 = libraryManager.computeFileMd5(safeDest)
                if (downloadedMd5.isNotBlank() && downloadedMd5 in localMd5Set) {
                    // Already exists locally under a different title/filename
                    skippedCount++
                    continue
                }

                val fallbackTitle = stripMd5SuffixFromFileName(safeDest.nameWithoutExtension)
                val importResult = libraryManager.importBookFromLocalFile(
                    context = appContext,
                    localFile = safeDest,
                    fallbackTitle = fallbackTitle
                )
                val importedBook = importResult.getOrNull()
                if (importedBook != null) {
                    downloadedCount++
                    if (downloadedMd5.isNotBlank()) {
                        localMd5Set.add(downloadedMd5)
                        // Apply previously synced reading progress if available in Room
                        val syncedProgress = progressByMd5[downloadedMd5]
                        if (syncedProgress != null) {
                            libraryManager.updateReadingProgress(
                                bookId = importedBook.id,
                                chapterIndex = syncedProgress.currentPage,
                                paragraphIndex = syncedProgress.currentParagraphIndex,
                                nowMillis = syncedProgress.timestamp
                            )
                            libraryManager.saveBookBookmarksJson(
                                importedBook.id,
                                syncedProgress.bookmarksJson
                            )
                            progressDao.upsert(syncedProgress.copy(localBookId = importedBook.id))
                        }
                    }
                } else {
                    skippedCount++
                }
            }

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            SyncBooksSummary(
                success = true,
                uploadedCount = uploadedCount,
                downloadedCount = downloadedCount,
                skippedCount = skippedCount,
                message = "Đồng bộ sách hoàn tất: đẩy lên $uploadedCount, tải về $downloadedCount (đã có sẵn $skippedCount)."
            )
        } catch (t: Throwable) {
            SyncBooksSummary(
                success = false,
                message = "Lỗi đồng bộ tệp sách: ${t.message ?: "Không xác định"}"
            )
        } finally {
            downloadTempDir.deleteRecursively()
        }
    }

    /**
     * Runs full two-way sync: first merges `reading_progress.json`, then syncs EPUB/PDF files.
     */
    suspend fun syncAll(): FullSyncSummary {
        val progress = syncProgress()
        val books = if (progress.success) {
            syncBooks()
        } else {
            SyncBooksSummary(
                success = false,
                message = "Bỏ qua đồng bộ tệp sách vì đồng bộ tiến độ thất bại."
            )
        }
        return FullSyncSummary(
            success = progress.success && books.success,
            progressSummary = progress,
            booksSummary = books
        )
    }

    /**
     * Unified Google Drive book & data sync inside `BookTiflo`:
     * 1. Merges `reading_progress.json` between device and Google Drive.
     * 2. Two-way syncs `.epub` / `.pdf` book files in `BookTiflo` (upload missing, download missing <= 50 MB).
     * 3. Writes the full consolidated `reading_progress.json` (progress + bookmarks/notes + settings) back to `BookTiflo`.
     */
    suspend fun syncGoogleDriveBooksAndData(): FullSyncSummary {
        if (!googleDriveProvider.isConnected()) {
            val notSignedInMsg = "Vui lòng đăng nhập Google trước khi đồng bộ."
            return FullSyncSummary(
                success = false,
                progressSummary = SyncProgressSummary(success = false, message = notSignedInMsg),
                booksSummary = SyncBooksSummary(success = false, message = notSignedInMsg)
            )
        }
        credentialStore.activeProvider = CloudProviderType.GOOGLE_DRIVE
        val progress = syncProgress(providerOverride = googleDriveProvider)
        val books = if (progress.success) {
            syncBooks(providerOverride = googleDriveProvider)
        } else {
            SyncBooksSummary(
                success = false,
                message = "Bỏ qua đồng bộ tệp sách vì đồng bộ tiến độ thất bại."
            )
        }
        if (progress.success && books.success) {
            // Preserve preferences, bookmarks, notes, and dictionaries inside BookTiflo/reading_progress.json
            runCatching { googleDriveJsonBackupManager.backupToGoogleDrive() }
        }
        return FullSyncSummary(
            success = progress.success && books.success,
            progressSummary = progress,
            booksSummary = books
        )
    }

    /**
     * Quét thư viện máy và thư mục BookTiflo trên Google Drive để lập danh sách chọn đồng bộ
     * kèm dung lượng (bytes/MB) chính xác cho từng tệp sách và gói dữ liệu JSON.
     */
    suspend fun prepareGoogleDriveBooksAndDataPlan(): Pair<GoogleDriveSyncPlan?, String?> =
        withContext(Dispatchers.IO) {
            if (!googleDriveProvider.isConnected()) {
                return@withContext null to "Vui lòng đăng nhập Google trước khi đồng bộ."
            }
            try {
                currentCoroutineContext().ensureActive()
                credentialStore.activeProvider = CloudProviderType.GOOGLE_DRIVE

                val remoteFiles = googleDriveProvider.listFiles()
                currentCoroutineContext().ensureActive()

                val remoteBookFiles = remoteFiles.filter { isSupportedBookFileName(it.name) }
                val remoteByLowerName = remoteBookFiles.associateBy { it.name.lowercase(Locale.ROOT) }
                val remoteJsonFile = remoteFiles.firstOrNull {
                    it.name.equals(CloudSyncConstants.PROGRESS_FILE_NAME, ignoreCase = true)
                }

                val (localBooks, _) = libraryManager.loadLibraryIndex()
                val localRemoteNameSet = HashSet<String>(localBooks.size * 2)
                val localMd5Set = HashSet<String>(localBooks.size * 2)
                val planItems = mutableListOf<GoogleDriveSyncPlanItem>()
                var alreadySyncedBooksCount = 0

                // 1. Sách trên máy chưa có trên Google Drive -> Tải lên Drive
                for (book in localBooks) {
                    currentCoroutineContext().ensureActive()
                    val md5 = libraryManager.computeBookMd5(book)
                    if (md5.isNotBlank()) localMd5Set.add(md5)

                    val syncFile = libraryManager.getOrBuildSyncableBookFile(book)
                    if (syncFile == null || !syncFile.isFile) continue

                    val remoteFileName = buildRemoteBookFileName(book.title, syncFile.extension, md5)
                    val lowerRemote = remoteFileName.lowercase(Locale.ROOT)
                    localRemoteNameSet.add(lowerRemote)

                    val simpleName = buildSimpleBookFileName(book.title, syncFile.extension).lowercase(Locale.ROOT)
                    localRemoteNameSet.add(simpleName)

                    val existsOnCloud = lowerRemote in remoteByLowerName ||
                        simpleName in remoteByLowerName ||
                        (md5.isNotBlank() && remoteBookFiles.any {
                            it.md5Checksum.equals(md5, ignoreCase = true)
                        })

                    if (existsOnCloud) {
                        alreadySyncedBooksCount++
                    } else {
                        val extUpper = syncFile.extension.ifBlank { "epub" }.uppercase(Locale.ROOT)
                        planItems.add(
                            GoogleDriveSyncPlanItem(
                                id = "upload_${book.id}",
                                title = book.title.ifBlank { syncFile.nameWithoutExtension },
                                remoteFileName = remoteFileName,
                                sizeBytes = syncFile.length().coerceAtLeast(0L),
                                direction = GoogleDriveSyncItemDirection.UPLOAD_BOOK,
                                localBookId = book.id,
                                localBookMd5 = md5,
                                detailSubtitle = "Tệp $extUpper trên máy → tải lên thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER}",
                                selectable = true
                            )
                        )
                    }
                }

                // 2. Sách trên Google Drive chưa có trên máy -> Tải về máy
                for (remoteItem in remoteBookFiles) {
                    currentCoroutineContext().ensureActive()
                    val lowerName = remoteItem.name.lowercase(Locale.ROOT)
                    val remoteMd5 = remoteItem.md5Checksum?.trim().orEmpty()
                    val alreadyOnDevice = lowerName in localRemoteNameSet ||
                        (remoteMd5.isNotBlank() && remoteMd5 in localMd5Set)
                    if (alreadyOnDevice) continue

                    val extUpper = remoteItem.name.substringAfterLast('.', "epub").uppercase(Locale.ROOT)
                    val displayTitle = stripMd5SuffixFromFileName(remoteItem.name.substringBeforeLast('.'))
                    val tooLarge = remoteItem.sizeBytes > GoogleDriveProvider.MAX_DOWNLOAD_BYTES
                    planItems.add(
                        GoogleDriveSyncPlanItem(
                            id = "download_${remoteItem.remoteId ?: remoteItem.name}",
                            title = displayTitle.ifBlank { remoteItem.name },
                            remoteFileName = remoteItem.name,
                            sizeBytes = remoteItem.sizeBytes.coerceAtLeast(0L),
                            direction = GoogleDriveSyncItemDirection.DOWNLOAD_BOOK,
                            remoteFileId = remoteItem.remoteId,
                            detailSubtitle = "Tệp $extUpper trên Drive → tải về thư viện máy",
                            selectable = !tooLarge,
                            warningNote = if (tooLarge) "Vượt giới hạn tải về tối đa 50 MB" else null
                        )
                    )
                }

                // 3. Dữ liệu tiến độ đọc, dấu trang & cài đặt (reading_progress.json)
                val estimatedJsonBytes = remoteJsonFile?.sizeBytes?.takeIf { it > 0L }
                    ?: (localBooks.size.coerceAtLeast(1) * 1024L + 16L * 1024L)
                planItems.add(
                    GoogleDriveSyncPlanItem(
                        id = ID_SYNC_DATA_JSON,
                        title = "Dữ liệu tiến độ đọc, dấu trang & cài đặt",
                        remoteFileName = CloudSyncConstants.PROGRESS_FILE_NAME,
                        sizeBytes = estimatedJsonBytes,
                        direction = GoogleDriveSyncItemDirection.SYNC_DATA_JSON,
                        detailSubtitle = "Gộp tiến độ đọc 2 chiều & lưu ${CloudSyncConstants.PROGRESS_FILE_NAME}",
                        selectable = true
                    )
                )

                GoogleDriveSyncPlan(
                    items = planItems,
                    alreadySyncedBooksCount = alreadySyncedBooksCount,
                    totalLocalBooksCount = localBooks.size,
                    totalRemoteBooksCount = remoteBookFiles.size
                ) to null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                null to "Không thể kiểm tra danh sách tệp trên Google Drive: ${t.message ?: "Vui lòng thử lại."}"
            }
        }

    /**
     * Thực thi đồng bộ các mục người dùng đã tích chọn, có báo tiến độ từng tệp + MB
     * và hỗ trợ huỷ giữa chừng an toàn bằng coroutine cancellation.
     */
    suspend fun syncSelectedGoogleDriveBooksAndData(
        plan: GoogleDriveSyncPlan,
        selectedIds: Set<String>,
        onProgress: (GoogleDriveSyncTransferProgress) -> Unit = {}
    ): GoogleDriveSelectiveSyncResult = withContext(Dispatchers.IO) {
        if (!googleDriveProvider.isConnected()) {
            return@withContext GoogleDriveSelectiveSyncResult(
                success = false,
                message = "Vui lòng đăng nhập Google trước khi đồng bộ."
            )
        }
        val selectedItems = plan.items.filter { it.id in selectedIds && it.selectable }
        if (selectedItems.isEmpty()) {
            return@withContext GoogleDriveSelectiveSyncResult(
                success = false,
                message = "Bạn chưa chọn mục nào để đồng bộ."
            )
        }

        // Đặt gói dữ liệu tiến độ lên trước nếu có tải sách về để sách tải về nhận ngay tiến độ mới
        val orderedItems = selectedItems.sortedBy {
            when (it.direction) {
                GoogleDriveSyncItemDirection.SYNC_DATA_JSON -> 0
                GoogleDriveSyncItemDirection.UPLOAD_BOOK -> 1
                GoogleDriveSyncItemDirection.DOWNLOAD_BOOK -> 2
            }
        }
        val includeDataJson = orderedItems.any { it.direction == GoogleDriveSyncItemDirection.SYNC_DATA_JSON }
        val totalItems = orderedItems.size
        val totalBytes = orderedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        var uploadedBooksCount = 0
        var downloadedBooksCount = 0
        var updatedProgressBooksCount = 0
        var processedItemsCount = 0
        var completedBytes = 0L
        val failedItems = mutableListOf<String>()

        val downloadTempDir = File(appContext.cacheDir, "gdrive_selective_sync_${System.currentTimeMillis()}").apply {
            mkdirs()
        }

        try {
            credentialStore.activeProvider = CloudProviderType.GOOGLE_DRIVE
            val (localBooks, _) = libraryManager.loadLibraryIndex()
            val localById = localBooks.associateBy { it.id }
            val localMd5Set = HashSet<String>(localBooks.size * 2)
            for (b in localBooks) {
                val md5 = libraryManager.computeBookMd5(b)
                if (md5.isNotBlank()) localMd5Set.add(md5)
            }

            for ((idx, item) in orderedItems.withIndex()) {
                currentCoroutineContext().ensureActive()

                val dirLabel = when (item.direction) {
                    GoogleDriveSyncItemDirection.UPLOAD_BOOK -> "Đang tải lên Drive"
                    GoogleDriveSyncItemDirection.DOWNLOAD_BOOK -> "Đang tải về máy"
                    GoogleDriveSyncItemDirection.SYNC_DATA_JSON -> "Đang đồng bộ dữ liệu JSON"
                }
                onProgress(
                    GoogleDriveSyncTransferProgress(
                        currentIndex = idx + 1,
                        totalItems = totalItems,
                        currentItemTitle = item.title,
                        currentItemSizeBytes = item.sizeBytes,
                        completedBytes = completedBytes,
                        totalBytes = totalBytes,
                        directionLabel = dirLabel
                    )
                )

                when (item.direction) {
                    GoogleDriveSyncItemDirection.SYNC_DATA_JSON -> {
                        val progressSummary = syncProgress(providerOverride = googleDriveProvider)
                        currentCoroutineContext().ensureActive()
                        if (progressSummary.success) {
                            updatedProgressBooksCount = progressSummary.localUpdatedCount
                            processedItemsCount++
                        } else {
                            failedItems.add("${item.title} (${progressSummary.message})")
                        }
                    }

                    GoogleDriveSyncItemDirection.UPLOAD_BOOK -> {
                        val book = item.localBookId?.let { localById[it] }
                        val syncFile = if (book != null) libraryManager.getOrBuildSyncableBookFile(book) else null
                        if (syncFile == null || !syncFile.isFile) {
                            failedItems.add("${item.title} (không tìm thấy tệp cục bộ)")
                        } else {
                            val ok = googleDriveProvider.uploadFile(syncFile, item.remoteFileName)
                            currentCoroutineContext().ensureActive()
                            if (ok) {
                                uploadedBooksCount++
                                processedItemsCount++
                            } else {
                                failedItems.add("${item.title} (tải lên thất bại)")
                            }
                        }
                    }

                    GoogleDriveSyncItemDirection.DOWNLOAD_BOOK -> {
                        val safeDest = CloudSyncSecurity.resolveSafeChildFile(downloadTempDir, item.remoteFileName)
                        val downloadedOk: Boolean
                        var wasCancelled = false
                        if (!item.remoteFileId.isNullOrBlank()) {
                            val dl = googleDriveProvider.downloadFileByIdWithLimit(
                                fileId = item.remoteFileId,
                                destinationFile = safeDest,
                                maxBytes = GoogleDriveProvider.MAX_DOWNLOAD_BYTES
                            )
                            wasCancelled = dl.cancelled
                            downloadedOk = dl.success
                        } else {
                            downloadedOk = googleDriveProvider.downloadFile(item.remoteFileName, safeDest)
                        }
                        if (wasCancelled) {
                            throw CancellationException("Đã huỷ tải tệp từ Google Drive.")
                        }
                        currentCoroutineContext().ensureActive()

                        if (!downloadedOk || !safeDest.isFile || safeDest.length() <= 0L) {
                            failedItems.add("${item.title} (tải về thất bại)")
                        } else {
                            val downloadedMd5 = libraryManager.computeFileMd5(safeDest)
                            if (downloadedMd5.isNotBlank() && downloadedMd5 in localMd5Set) {
                                processedItemsCount++
                            } else {
                                val fallbackTitle = stripMd5SuffixFromFileName(safeDest.nameWithoutExtension)
                                val importedBook = libraryManager.importBookFromLocalFile(
                                    context = appContext,
                                    localFile = safeDest,
                                    fallbackTitle = fallbackTitle
                                ).getOrNull()
                                if (importedBook != null) {
                                    downloadedBooksCount++
                                    processedItemsCount++
                                    if (downloadedMd5.isNotBlank()) {
                                        localMd5Set.add(downloadedMd5)
                                        val syncedProgress = progressDao.getByMd5(downloadedMd5)
                                        if (syncedProgress != null) {
                                            libraryManager.updateReadingProgress(
                                                bookId = importedBook.id,
                                                chapterIndex = syncedProgress.currentPage,
                                                paragraphIndex = syncedProgress.currentParagraphIndex,
                                                nowMillis = syncedProgress.timestamp
                                            )
                                            libraryManager.saveBookBookmarksJson(
                                                importedBook.id,
                                                syncedProgress.bookmarksJson
                                            )
                                            progressDao.upsert(syncedProgress.copy(localBookId = importedBook.id))
                                        }
                                    }
                                } else {
                                    failedItems.add("${item.title} (không thể nhập vào thư viện)")
                                }
                            }
                        }
                    }
                }
                completedBytes += item.sizeBytes.coerceAtLeast(0L)
            }

            // Bảo toàn toàn bộ cài đặt, ghi chú & từ điển vào BookTiflo/reading_progress.json sau khi đồng bộ xong
            if (includeDataJson) {
                currentCoroutineContext().ensureActive()
                runCatching { googleDriveJsonBackupManager.backupToGoogleDrive() }
            }

            credentialStore.lastSyncAtMillis = System.currentTimeMillis()
            val summaryMsg = buildString {
                append("Đồng bộ Google Drive hoàn tất (${processedItemsCount}/$totalItems mục • ${formatSizeMbText(completedBytes)}):")
                if (uploadedBooksCount > 0) append("\n• Đã tải lên Drive: $uploadedBooksCount tệp sách")
                if (downloadedBooksCount > 0) append("\n• Đã tải về máy: $downloadedBooksCount tệp sách")
                if (includeDataJson) {
                    if (updatedProgressBooksCount > 0) {
                        append("\n• Tiến độ đọc: cập nhật $updatedProgressBooksCount sách mới & lưu reading_progress.json")
                    } else {
                        append("\n• Tiến độ & dữ liệu: đã đối chiếu & lưu reading_progress.json (không có tiến độ mới tải xuống)")
                    }
                }
                if (failedItems.isNotEmpty()) {
                    append("\n• Bỏ qua ${failedItems.size} mục lỗi: ${failedItems.take(3).joinToString(", ")}")
                }
            }

            GoogleDriveSelectiveSyncResult(
                success = failedItems.isEmpty() || processedItemsCount > 0,
                cancelled = false,
                uploadedBooksCount = uploadedBooksCount,
                downloadedBooksCount = downloadedBooksCount,
                updatedProgressBooksCount = updatedProgressBooksCount,
                processedItemsCount = processedItemsCount,
                totalSelectedItemsCount = totalItems,
                processedBytes = completedBytes,
                failedItems = failedItems,
                message = summaryMsg
            )
        } catch (_: CancellationException) {
            val cancelMsg = buildString {
                append("Đã huỷ đồng bộ file sách & dữ liệu (đã hoàn thành $processedItemsCount/$totalItems mục")
                if (completedBytes > 0L) append(" • ${formatSizeMbText(completedBytes)}")
                append(").")
                if (uploadedBooksCount > 0 || downloadedBooksCount > 0) {
                    append("\n• Đã tải lên: $uploadedBooksCount sách • Đã tải về: $downloadedBooksCount sách")
                }
            }
            GoogleDriveSelectiveSyncResult(
                success = false,
                cancelled = true,
                uploadedBooksCount = uploadedBooksCount,
                downloadedBooksCount = downloadedBooksCount,
                updatedProgressBooksCount = updatedProgressBooksCount,
                processedItemsCount = processedItemsCount,
                totalSelectedItemsCount = totalItems,
                processedBytes = completedBytes,
                failedItems = failedItems,
                message = cancelMsg
            )
        } catch (t: Throwable) {
            GoogleDriveSelectiveSyncResult(
                success = false,
                cancelled = false,
                uploadedBooksCount = uploadedBooksCount,
                downloadedBooksCount = downloadedBooksCount,
                updatedProgressBooksCount = updatedProgressBooksCount,
                processedItemsCount = processedItemsCount,
                totalSelectedItemsCount = totalItems,
                processedBytes = completedBytes,
                failedItems = failedItems,
                message = "Lỗi đồng bộ Google Drive: ${t.message ?: "Vui lòng thử lại."}"
            )
        } finally {
            downloadTempDir.deleteRecursively()
        }
    }

    private fun formatSizeMbText(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 0.1) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Local & Cloud Full User-Data Backup / Restore (.zip)
    // -------------------------------------------------------------------------

    private val backupRestoreManager: BackupRestoreManager by lazy {
        BackupRestoreManager(appContext, credentialStore)
    }

    fun buildDefaultBackupFileName(): String = BackupRestoreManager.buildDefaultBackupFileName()

    suspend fun exportBackupToUri(
        destUri: android.net.Uri,
        includeStudioData: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): BackupExportSummary {
        return backupRestoreManager.exportBackupToUri(
            destUri = destUri,
            includeStudioData = includeStudioData,
            onProgress = onProgress
        )
    }

    suspend fun exportBackupToActiveCloud(
        includeStudioData: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): BackupExportSummary {
        val provider = getActiveProvider()
            ?: return BackupExportSummary(
                success = false,
                message = "Chưa kết nối dịch vụ đám mây nào để đẩy bản sao lưu."
            )
        return backupRestoreManager.exportBackupToCloud(
            provider = provider,
            providerDisplayName = getActiveProviderType().displayName,
            includeStudioData = includeStudioData,
            onProgress = onProgress
        )
    }

    suspend fun importBackupFromUri(
        sourceUri: android.net.Uri,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): BackupRestoreSummary {
        return backupRestoreManager.importBackupFromUri(sourceUri, onProgress)
    }

    // -------------------------------------------------------------------------
    // 4. Google Drive JSON App-Data Backup & Latest-File Restore (<= 50 MB)
    // -------------------------------------------------------------------------

    private val googleDriveJsonBackupManager: GoogleDriveJsonBackupManager by lazy {
        GoogleDriveJsonBackupManager(
            context = appContext,
            googleDriveProvider = googleDriveProvider,
            credentialStore = credentialStore,
            libraryManager = libraryManager,
            progressDao = progressDao
        )
    }

    suspend fun backupAppDataJsonToGoogleDrive(): GoogleDriveJsonBackupResult {
        return googleDriveJsonBackupManager.backupToGoogleDrive()
    }

    suspend fun restoreLatestAppDataJsonFromGoogleDrive(): GoogleDriveJsonRestoreResult {
        return googleDriveJsonBackupManager.restoreLatestFromGoogleDrive()
    }

    // -------------------------------------------------------------------------
    // 5. BookTiflo Google Drive Reading Position Sync & Collection Upload/Download
    // -------------------------------------------------------------------------

    private val bookTifloDriveSyncManager: BookTifloDriveSyncManager by lazy {
        BookTifloDriveSyncManager(
            context = appContext,
            googleDriveProvider = googleDriveProvider,
            credentialStore = credentialStore,
            libraryManager = libraryManager,
            progressDao = progressDao
        )
    }

    var autoSyncReadingPositionEnabled: Boolean
        get() = credentialStore.autoSyncReadingPositionEnabled
        set(value) {
            credentialStore.autoSyncReadingPositionEnabled = value
        }

    fun loadLocalCollections(): List<com.example.data.BookCollection> {
        return bookTifloDriveSyncManager.loadLocalCollections()
    }

    suspend fun syncBookTifloReadingPositions(
        autoResolveSilently: Boolean = false
    ): ReadingPositionSyncResult {
        return bookTifloDriveSyncManager.syncReadingPositions(autoResolveSilently)
    }

    suspend fun resolveBookTifloPositionConflicts(
        choices: Map<String, ConflictResolutionChoice>
    ): ReadingPositionSyncResult {
        return bookTifloDriveSyncManager.resolveReadingPositionConflicts(choices)
    }

    fun clearPendingBookTifloPositionConflicts() {
        bookTifloDriveSyncManager.clearPendingPositionConflicts()
    }

    suspend fun uploadBookTifloCollections(
        selectedCollectionIds: Set<String>? = null,
        onProgress: (CollectionTransferProgress) -> Unit = {}
    ): CollectionTransferSummary {
        return bookTifloDriveSyncManager.uploadCollections(selectedCollectionIds, onProgress)
    }

    suspend fun listRemoteBookTifloCollections(): Pair<List<RemoteCollectionPreview>, String?> {
        return bookTifloDriveSyncManager.listRemoteCollections()
    }

    suspend fun downloadBookTifloCollections(
        selectedCollections: List<RemoteCollectionPreview>,
        onProgress: (CollectionTransferProgress) -> Unit = {}
    ): CollectionTransferSummary {
        return bookTifloDriveSyncManager.downloadCollections(selectedCollections, onProgress)
    }

    private fun isSupportedBookFileName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".epub") || lower.endsWith(".pdf")
    }

    private fun buildRemoteBookFileName(title: String, ext: String, md5: String): String {
        val safeExt = if (ext.equals("pdf", ignoreCase = true)) "pdf" else "epub"
        val cleanTitle = CloudSyncSecurity.sanitizeFileName(title.ifBlank { "Sach" }).take(80)
        val shortHash = md5.take(8)
        return if (shortHash.isNotEmpty()) {
            "${cleanTitle}_${shortHash}.$safeExt"
        } else {
            "$cleanTitle.$safeExt"
        }
    }

    private fun buildSimpleBookFileName(title: String, ext: String): String {
        val safeExt = if (ext.equals("pdf", ignoreCase = true)) "pdf" else "epub"
        val cleanTitle = CloudSyncSecurity.sanitizeFileName(title.ifBlank { "Sach" }).take(80)
        return "$cleanTitle.$safeExt"
    }

    private fun stripMd5SuffixFromFileName(nameWithoutExt: String): String {
        return nameWithoutExt.replace(Regex("_[0-9a-fA-F]{8}$"), "").ifBlank { nameWithoutExt }
    }

    companion object {
        const val ID_SYNC_DATA_JSON = "sync_data_reading_progress_json"

        data class ProgressMergeResult(
            val mergedBooks: List<BookReadingProgressItem>,
            val updatedFromRemoteMd5s: Set<String>
        )

        /**
         * Pure deterministic merge algorithm: compares `timestamp` per book MD5 between local
         * and cloud records, keeping whichever side is newer.
         */
        fun mergeReadingProgress(
            localBooks: List<BookReadingProgressItem>,
            remoteBooks: List<BookReadingProgressItem>
        ): ProgressMergeResult {
            val mergedMap = LinkedHashMap<String, BookReadingProgressItem>()
            val updatedFromRemote = LinkedHashSet<String>()

            for (local in localBooks) {
                if (local.bookMd5.isNotBlank()) {
                    mergedMap[local.bookMd5] = local
                }
            }

            for (remote in remoteBooks) {
                if (remote.bookMd5.isBlank()) continue
                val existing = mergedMap[remote.bookMd5]
                if (existing == null || remote.timestamp > existing.timestamp) {
                    mergedMap[remote.bookMd5] = remote
                    updatedFromRemote.add(remote.bookMd5)
                }
            }

            return ProgressMergeResult(
                mergedBooks = mergedMap.values.sortedByDescending { it.timestamp },
                updatedFromRemoteMd5s = updatedFromRemote
            )
        }
    }
}
