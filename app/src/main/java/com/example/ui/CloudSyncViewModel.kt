package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.data.BookCollection
import com.example.sync.CloudFileItem
import com.example.sync.CloudProviderType
import com.example.sync.CollectionTransferProgress
import com.example.sync.ConflictResolutionChoice
import com.example.sync.DropboxProvider
import com.example.sync.GoogleDriveJsonReport
import com.example.sync.GoogleDriveSyncPlan
import com.example.sync.GoogleDriveSyncTransferProgress
import com.example.sync.ProviderNotice
import com.example.sync.ReadingPositionConflict
import com.example.sync.RemoteCollectionPreview
import com.example.sync.SyncManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

enum class PendingGoogleDriveAction {
    SYNC_BOOKS_AND_DATA,
    SAVE_JSON_TO_DRIVE,
    LOAD_JSON_FROM_DRIVE
}

enum class GoogleDriveJsonAction {
    SAVING,
    LOADING
}

data class CloudSyncUiState(
    val activeProvider: CloudProviderType = CloudProviderType.NONE,
    val googleDriveConnected: Boolean = false,
    val googleDriveEmail: String? = null,
    val dropboxConnected: Boolean = false,
    val dropboxAccountLabel: String? = null,
    val dropboxAppKeyConfigured: Boolean = false,
    val webDavConnected: Boolean = false,
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val lastSyncAtMillis: Long = 0L,
    val isBusy: Boolean = false,
    val isGoogleDriveJsonBusy: Boolean = false,
    val googleDriveJsonAction: GoogleDriveJsonAction? = null,
    val isTestingProvider: CloudProviderType? = null,
    val syncStatusMessage: String? = null,
    val syncStatusIsError: Boolean = false,
    val googleDriveNotice: ProviderNotice? = null,
    val dropboxNotice: ProviderNotice? = null,
    val webDavNotice: ProviderNotice? = null,
    val remoteFiles: List<CloudFileItem> = emptyList(),
    val isLoadingRemoteFiles: Boolean = false,
    val isBackupRestoreBusy: Boolean = false,
    val backupRestoreProgress: Float = 0f,
    val backupRestoreStatusLabel: String? = null,
    val backupRestoreResultMessage: String? = null,
    val backupRestoreResultIsError: Boolean = false,
    val autoRedownloadingVieNeu: Boolean = false,
    val vieNeuDownloadState: VieNeuModelDownloadState = VieNeuModelDownloadState.NotDownloaded(),
    val autoSyncReadingPosition: Boolean = false,
    val isPositionSyncBusy: Boolean = false,
    val pendingPositionConflicts: List<ReadingPositionConflict> = emptyList(),
    val localCollections: List<BookCollection> = emptyList(),
    val remoteCollections: List<RemoteCollectionPreview> = emptyList(),
    val isLoadingRemoteCollections: Boolean = false,
    val collectionTransferProgress: CollectionTransferProgress? = null,
    val bookTifloNotice: ProviderNotice? = null,
    val googleDriveJsonReport: GoogleDriveJsonReport? = null,
    val isPreparingGoogleDrivePlan: Boolean = false,
    val pendingGoogleDriveSyncPlan: GoogleDriveSyncPlan? = null,
    val googleDriveSyncProgress: GoogleDriveSyncTransferProgress? = null
)

class CloudSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val syncManager = SyncManager(application.applicationContext)

    private val _uiState = MutableStateFlow(CloudSyncUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

    private var autoSyncDebounceJob: Job? = null
    private var collectionTransferJob: Job? = null
    private var googleDriveBooksSyncJob: Job? = null

    init {
        refreshConnectionStates()
        viewModelScope.launch {
            VieNeuTurboModelManager.state.collect { dlState ->
                _uiState.update { cur ->
                    cur.copy(
                        vieNeuDownloadState = dlState,
                        autoRedownloadingVieNeu = cur.autoRedownloadingVieNeu &&
                            dlState is VieNeuModelDownloadState.Downloading
                    )
                }
            }
        }
    }

    fun refreshConnectionStates() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshConnectionStatesInternal()
        }
    }

    private suspend fun refreshConnectionStatesInternal() {
        val gConnected = syncManager.googleDriveProvider.isConnected()
        val dConnected = syncManager.dropboxProvider.isConnected()
        val wConnected = syncManager.webDavProvider.isConnected()
        val wConfig = syncManager.webDavProvider.loadSavedConfig()
        val storedActive = syncManager.getActiveProviderType()

        // Keep active provider valid if one is connected
        val resolvedActive = when {
            storedActive == CloudProviderType.GOOGLE_DRIVE && gConnected -> CloudProviderType.GOOGLE_DRIVE
            storedActive == CloudProviderType.DROPBOX && dConnected -> CloudProviderType.DROPBOX
            storedActive == CloudProviderType.WEBDAV && wConnected -> CloudProviderType.WEBDAV
            gConnected -> CloudProviderType.GOOGLE_DRIVE
            dConnected -> CloudProviderType.DROPBOX
            wConnected -> CloudProviderType.WEBDAV
            else -> CloudProviderType.NONE
        }
        if (resolvedActive != storedActive) {
            syncManager.setActiveProviderType(resolvedActive)
        }

        _uiState.update { cur ->
            cur.copy(
                activeProvider = resolvedActive,
                googleDriveConnected = gConnected,
                googleDriveEmail = syncManager.googleDriveProvider.getSignedInEmail(),
                dropboxConnected = dConnected,
                dropboxAccountLabel = syncManager.dropboxProvider.getAccountLabel(),
                dropboxAppKeyConfigured = syncManager.dropboxProvider.isAppKeyConfigured(),
                webDavConnected = wConnected,
                webDavUrl = cur.webDavUrl.ifBlank { wConfig.serverUrl },
                webDavUsername = cur.webDavUsername.ifBlank { wConfig.username },
                webDavPassword = cur.webDavPassword.ifEmpty { wConfig.password },
                lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                autoSyncReadingPosition = syncManager.autoSyncReadingPositionEnabled,
                localCollections = syncManager.loadLocalCollections()
            )
        }
    }

    fun selectActiveProvider(type: CloudProviderType) {
        syncManager.setActiveProviderType(type)
        _uiState.update { it.copy(activeProvider = type) }
    }

    // -------------------------------------------------------------------------
    // Google Drive Actions (unified account session & notice)
    // -------------------------------------------------------------------------

    fun buildGoogleSignInIntent(): Intent = syncManager.buildGoogleSignInIntent()

    fun onGoogleSignInActivityResult(
        data: Intent?,
        onSignInSucceeded: () -> Unit = {}
    ) {
        val (ok, msg) = syncManager.handleGoogleSignInResult(data)
        _uiState.update {
            it.copy(
                googleDriveNotice = ProviderNotice(message = msg, isError = !ok),
                syncStatusMessage = msg,
                syncStatusIsError = !ok
            )
        }
        if (ok) {
            viewModelScope.launch(Dispatchers.IO) {
                syncManager.cacheGoogleAccessTokenAfterSignIn()
                refreshConnectionStatesInternal()
                withContext(Dispatchers.Main) {
                    onSignInSucceeded()
                }
            }
        } else {
            refreshConnectionStates()
        }
    }

    fun testGoogleDriveConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.GOOGLE_DRIVE) }
            val (ok, msg) = syncManager.googleDriveProvider.testConnection()
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    googleDriveNotice = ProviderNotice(message = msg, isError = !ok)
                )
            }
            refreshConnectionStates()
        }
    }

    fun disconnectGoogleDrive() {
        autoSyncDebounceJob?.cancel()
        collectionTransferJob?.cancel()
        googleDriveBooksSyncJob?.cancel()
        googleDriveBooksSyncJob = null
        syncManager.clearPendingBookTifloPositionConflicts()
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.GOOGLE_DRIVE) }
            syncManager.disconnectProvider(CloudProviderType.GOOGLE_DRIVE)
            val logoutMsg = "Đã đăng xuất Google và xóa mã truy cập cục bộ."
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    isBusy = false,
                    isPreparingGoogleDrivePlan = false,
                    pendingGoogleDriveSyncPlan = null,
                    googleDriveSyncProgress = null,
                    googleDriveJsonReport = null,
                    googleDriveConnected = false,
                    googleDriveEmail = null,
                    googleDriveNotice = ProviderNotice(
                        message = logoutMsg,
                        isError = false
                    ),
                    bookTifloNotice = ProviderNotice(
                        message = logoutMsg,
                        isError = false
                    ),
                    syncStatusMessage = logoutMsg,
                    syncStatusIsError = false,
                    remoteFiles = emptyList(),
                    remoteCollections = emptyList(),
                    pendingPositionConflicts = emptyList(),
                    collectionTransferProgress = null
                )
            }
            refreshConnectionStates()
        }
    }

    // -------------------------------------------------------------------------
    // BookTiflo Google Drive: Reading Positions & Collections (Upload / Download)
    // -------------------------------------------------------------------------

    fun refreshLocalCollections() {
        viewModelScope.launch(Dispatchers.IO) {
            val cols = syncManager.loadLocalCollections()
            _uiState.update { it.copy(localCollections = cols) }
        }
    }

    fun setAutoSyncReadingPosition(enabled: Boolean) {
        syncManager.autoSyncReadingPositionEnabled = enabled
        if (!enabled) {
            autoSyncDebounceJob?.cancel()
        }
        _uiState.update {
            it.copy(
                autoSyncReadingPosition = enabled,
                bookTifloNotice = ProviderNotice(
                    message = if (enabled) {
                        "Đã bật tự động đồng bộ vị trí đọc (gom theo phiên khi lật trang & khi thoát sách)."
                    } else {
                        "Đã tắt tự động đồng bộ vị trí đọc."
                    },
                    isError = false
                )
            )
        }
    }

    /**
     * Đồng bộ thủ công vị trí đọc lên `BookTiflo/reading_positions.json`.
     * Nếu phát hiện xung đột chưa chắc chắn giữa 2 máy, mở hộp thoại hỏi người dùng.
     */
    fun syncReadingPositionsManual(onLibraryChanged: () -> Unit = {}) {
        if (_uiState.value.isPositionSyncBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPositionSyncBusy = true,
                    bookTifloNotice = ProviderNotice(
                        message = "Đang đồng bộ vị trí đọc với Google Drive (BookTiflo)...",
                        isError = false
                    )
                )
            }
            val result = syncManager.syncBookTifloReadingPositions(autoResolveSilently = false)
            _uiState.update {
                it.copy(
                    isPositionSyncBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    pendingPositionConflicts = result.pendingConflicts,
                    bookTifloNotice = ProviderNotice(
                        message = result.message,
                        isError = !result.success
                    ),
                    syncStatusMessage = result.message,
                    syncStatusIsError = !result.success
                )
            }
            if (result.success && result.pendingConflicts.isEmpty() && result.updatedLocalCount > 0) {
                onLibraryChanged()
            }
        }
    }

    fun resolveReadingPositionConflicts(
        choices: Map<String, ConflictResolutionChoice>,
        onLibraryChanged: () -> Unit = {}
    ) {
        if (_uiState.value.isPositionSyncBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPositionSyncBusy = true,
                    pendingPositionConflicts = emptyList(),
                    bookTifloNotice = ProviderNotice(
                        message = "Đang lưu lựa chọn vị trí đọc và cập nhật Google Drive...",
                        isError = false
                    )
                )
            }
            val result = syncManager.resolveBookTifloPositionConflicts(choices)
            _uiState.update {
                it.copy(
                    isPositionSyncBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    bookTifloNotice = ProviderNotice(
                        message = result.message,
                        isError = !result.success
                    ),
                    syncStatusMessage = result.message,
                    syncStatusIsError = !result.success
                )
            }
            if (result.success && result.updatedLocalCount > 0) {
                onLibraryChanged()
            }
        }
    }

    fun dismissReadingPositionConflicts() {
        syncManager.clearPendingBookTifloPositionConflicts()
        _uiState.update { it.copy(pendingPositionConflicts = emptyList()) }
    }

    /**
     * Gọi khi người dùng lật trang / đổi chương trong màn hình đọc sách.
     * Nếu bật "Tự động đồng bộ vị trí đọc", gom các thay đổi trong 15 giây thành 1 lần gọi mạng.
     */
    fun onReadingPositionChanged(onLibraryChanged: () -> Unit = {}) {
        if (!syncManager.autoSyncReadingPositionEnabled) return
        autoSyncDebounceJob?.cancel()
        autoSyncDebounceJob = viewModelScope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            runAutoSyncReadingPosition(onLibraryChanged)
        }
    }

    /**
     * Gọi khi người dùng thoát khỏi sách đang đọc.
     * Hủy hàng đợi gom và đồng bộ vị trí đọc 1 lần ngay sau khi lưu cục bộ xong.
     */
    fun onReaderExitedBook(onLibraryChanged: () -> Unit = {}) {
        if (!syncManager.autoSyncReadingPositionEnabled) return
        autoSyncDebounceJob?.cancel()
        autoSyncDebounceJob = viewModelScope.launch {
            delay(AUTO_SYNC_EXIT_FLUSH_DELAY_MS)
            runAutoSyncReadingPosition(onLibraryChanged)
        }
    }

    private suspend fun runAutoSyncReadingPosition(onLibraryChanged: () -> Unit) {
        if (_uiState.value.isPositionSyncBusy) return
        if (!syncManager.googleDriveProvider.isConnected()) return
        val result = syncManager.syncBookTifloReadingPositions(autoResolveSilently = true)
        if (result.success) {
            _uiState.update {
                it.copy(lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis)
            }
            if (result.updatedLocalCount > 0) {
                onLibraryChanged()
            }
        }
    }

    fun uploadCollectionsToDrive(selectedCollectionIds: Set<String>?) {
        if (collectionTransferJob?.isActive == true) return
        collectionTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    bookTifloNotice = ProviderNotice(
                        message = "Đang chuẩn bị tải lên bộ sưu tập vào BookTiflo/Bộ sưu tập...",
                        isError = false
                    )
                )
            }
            val summary = syncManager.uploadBookTifloCollections(
                selectedCollectionIds = selectedCollectionIds,
                onProgress = { progress ->
                    _uiState.update { it.copy(collectionTransferProgress = progress) }
                }
            )
            _uiState.update {
                it.copy(
                    collectionTransferProgress = null,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    bookTifloNotice = ProviderNotice(
                        message = summary.message,
                        isError = !summary.success && !summary.cancelled
                    ),
                    syncStatusMessage = summary.message,
                    syncStatusIsError = !summary.success && !summary.cancelled
                )
            }
        }
    }

    fun loadRemoteCollectionsFromDrive() {
        if (_uiState.value.isLoadingRemoteCollections) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingRemoteCollections = true,
                    remoteCollections = emptyList()
                )
            }
            val (list, err) = syncManager.listRemoteBookTifloCollections()
            _uiState.update {
                it.copy(
                    isLoadingRemoteCollections = false,
                    remoteCollections = list,
                    bookTifloNotice = if (err != null) {
                        ProviderNotice(message = err, isError = list.isEmpty())
                    } else {
                        it.bookTifloNotice
                    }
                )
            }
        }
    }

    fun downloadCollectionsFromDrive(
        selectedCollections: List<RemoteCollectionPreview>,
        onLibraryChanged: () -> Unit = {}
    ) {
        if (collectionTransferJob?.isActive == true) return
        collectionTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    bookTifloNotice = ProviderNotice(
                        message = "Đang tải về ${selectedCollections.size} bộ sưu tập từ Google Drive...",
                        isError = false
                    )
                )
            }
            val summary = syncManager.downloadBookTifloCollections(
                selectedCollections = selectedCollections,
                onProgress = { progress ->
                    _uiState.update { it.copy(collectionTransferProgress = progress) }
                }
            )
            val updatedCollections = syncManager.loadLocalCollections()
            _uiState.update {
                it.copy(
                    collectionTransferProgress = null,
                    localCollections = updatedCollections,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    bookTifloNotice = ProviderNotice(
                        message = summary.message,
                        isError = !summary.success && !summary.cancelled
                    ),
                    syncStatusMessage = summary.message,
                    syncStatusIsError = !summary.success && !summary.cancelled
                )
            }
            if (summary.transferredBooks > 0 || summary.processedCollections > 0) {
                onLibraryChanged()
            }
        }
    }

    fun cancelActiveCollectionTransfer() {
        collectionTransferJob?.cancel()
        collectionTransferJob = null
        _uiState.update {
            it.copy(
                collectionTransferProgress = null,
                bookTifloNotice = ProviderNotice(
                    message = "Đang hủy tiến trình tải bộ sưu tập...",
                    isError = false
                )
            )
        }
    }

    fun dismissGoogleDriveJsonReport() {
        _uiState.update { it.copy(googleDriveJsonReport = null) }
    }

    fun backupAppDataJsonToGoogleDrive() {
        if (_uiState.value.isGoogleDriveJsonBusy || _uiState.value.isBusy || _uiState.value.isPreparingGoogleDrivePlan) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = true,
                    googleDriveJsonAction = GoogleDriveJsonAction.SAVING,
                    googleDriveJsonReport = null,
                    googleDriveNotice = ProviderNotice(
                        message = "Đang lưu tiến độ đọc, dấu trang, cài đặt & từ điển lên reading_progress.json...",
                        isError = false
                    ),
                    syncStatusMessage = "Đang lưu reading_progress.json lên Google Drive...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.backupAppDataJsonToGoogleDrive()
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = false,
                    googleDriveJsonAction = null,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    googleDriveJsonReport = result.report,
                    googleDriveNotice = ProviderNotice(
                        message = result.message,
                        isError = !result.success
                    ),
                    syncStatusMessage = result.message,
                    syncStatusIsError = !result.success
                )
            }
            if (result.success) {
                refreshRemoteFiles()
            }
        }
    }

    fun restoreLatestAppDataJsonFromGoogleDrive(onDataRestored: () -> Unit = {}) {
        if (_uiState.value.isGoogleDriveJsonBusy || _uiState.value.isBusy || _uiState.value.isPreparingGoogleDrivePlan) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = true,
                    googleDriveJsonAction = GoogleDriveJsonAction.LOADING,
                    googleDriveJsonReport = null,
                    googleDriveNotice = ProviderNotice(
                        message = "Đang đối chiếu tiến độ đọc trong reading_progress.json trên Google Drive...",
                        isError = false
                    ),
                    syncStatusMessage = "Đang tải reading_progress.json từ Google Drive...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.restoreLatestAppDataJsonFromGoogleDrive()
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = false,
                    googleDriveJsonAction = null,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    googleDriveJsonReport = result.report,
                    googleDriveNotice = ProviderNotice(
                        message = result.message,
                        isError = !result.success
                    ),
                    syncStatusMessage = result.message,
                    syncStatusIsError = !result.success
                )
            }
            if (result.success && (result.updatedLocalBooksCount > 0 || result.restoredPrefsGroups > 0)) {
                refreshConnectionStates()
                onDataRestored()
            }
        }
    }

    /**
     * Quét danh sách tệp sách trên máy và Google Drive cùng dung lượng (MB)
     * để người dùng tích chọn trước khi đồng bộ.
     */
    fun prepareGoogleDriveBooksAndDataSync() {
        if (_uiState.value.isBusy || _uiState.value.isGoogleDriveJsonBusy || _uiState.value.isPreparingGoogleDrivePlan) return
        googleDriveBooksSyncJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPreparingGoogleDrivePlan = true,
                    pendingGoogleDriveSyncPlan = null,
                    googleDriveNotice = ProviderNotice(
                        message = "Đang kiểm tra tệp sách (.epub, .pdf) & dung lượng trên Google Drive...",
                        isError = false
                    )
                )
            }
            try {
                val (plan, err) = syncManager.prepareGoogleDriveBooksAndDataPlan()
                if (plan == null) {
                    val msg = err ?: "Không thể kiểm tra danh sách đồng bộ trên Google Drive."
                    _uiState.update {
                        it.copy(
                            isPreparingGoogleDrivePlan = false,
                            pendingGoogleDriveSyncPlan = null,
                            googleDriveNotice = ProviderNotice(message = msg, isError = true),
                            syncStatusMessage = msg,
                            syncStatusIsError = true
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isPreparingGoogleDrivePlan = false,
                            pendingGoogleDriveSyncPlan = plan,
                            googleDriveNotice = null
                        )
                    }
                }
            } catch (_: CancellationException) {
                val cancelMsg = "Đã huỷ kiểm tra danh sách đồng bộ Google Drive."
                _uiState.update {
                    it.copy(
                        isPreparingGoogleDrivePlan = false,
                        pendingGoogleDriveSyncPlan = null,
                        googleDriveNotice = ProviderNotice(message = cancelMsg, isError = false),
                        syncStatusMessage = cancelMsg,
                        syncStatusIsError = false
                    )
                }
            }
        }
    }

    fun dismissGoogleDriveSyncPlan() {
        _uiState.update { it.copy(pendingGoogleDriveSyncPlan = null) }
    }

    fun startSelectedGoogleDriveBooksAndDataSync(
        selectedIds: Set<String>,
        onLibraryChanged: () -> Unit = {}
    ) {
        val plan = _uiState.value.pendingGoogleDriveSyncPlan ?: return
        if (_uiState.value.isBusy || _uiState.value.isGoogleDriveJsonBusy) return
        googleDriveBooksSyncJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingGoogleDriveSyncPlan = null,
                    isBusy = true,
                    googleDriveSyncProgress = GoogleDriveSyncTransferProgress(
                        currentIndex = 0,
                        totalItems = selectedIds.size,
                        currentItemTitle = "Đang khởi tạo đồng bộ...",
                        currentItemSizeBytes = 0L,
                        completedBytes = 0L,
                        totalBytes = plan.items.filter { it.id in selectedIds }.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                        directionLabel = "Đang chuẩn bị"
                    ),
                    googleDriveNotice = ProviderNotice(
                        message = "Đang đồng bộ ${selectedIds.size} mục đã chọn với Google Drive...",
                        isError = false
                    ),
                    syncStatusMessage = "Đang đồng bộ file sách & dữ liệu với Google Drive...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.syncSelectedGoogleDriveBooksAndData(
                plan = plan,
                selectedIds = selectedIds,
                onProgress = { progress ->
                    _uiState.update { it.copy(googleDriveSyncProgress = progress) }
                }
            )
            val isErr = !result.success && !result.cancelled
            val notice = ProviderNotice(message = result.message, isError = isErr)
            _uiState.update { cur ->
                cur.copy(
                    isBusy = false,
                    googleDriveSyncProgress = null,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    syncStatusMessage = result.message,
                    syncStatusIsError = isErr,
                    googleDriveNotice = notice
                )
            }
            if (result.updatedProgressBooksCount > 0 || result.downloadedBooksCount > 0) {
                onLibraryChanged()
            }
            if (!result.cancelled) {
                refreshRemoteFiles()
            }
        }
    }

    fun cancelGoogleDriveBooksAndDataSync() {
        val job = googleDriveBooksSyncJob
        googleDriveBooksSyncJob = null
        job?.cancel()
        _uiState.update {
            it.copy(
                isPreparingGoogleDrivePlan = false,
                isBusy = false,
                googleDriveSyncProgress = null,
                googleDriveNotice = ProviderNotice(
                    message = "Đang dừng và huỷ đồng bộ Google Drive...",
                    isError = false
                ),
                syncStatusMessage = "Đã huỷ đồng bộ file sách & dữ liệu.",
                syncStatusIsError = false
            )
        }
    }

    fun syncGoogleDriveBooksAndData(onLibraryChanged: () -> Unit = {}) {
        prepareGoogleDriveBooksAndDataSync()
    }

    // -------------------------------------------------------------------------
    // Dropbox Actions (dedicated window & notice)
    // -------------------------------------------------------------------------

    fun startDropboxSignIn(activityContext: Context) {
        val (ok, msg) = syncManager.startDropboxOAuth2PKCE(activityContext)
        _uiState.update {
            it.copy(
                dropboxNotice = ProviderNotice(message = msg, isError = !ok)
            )
        }
    }

    fun onActivityResumed() {
        viewModelScope.launch {
            val result = syncManager.consumeDropboxAuthOnResume()
            if (result != null) {
                val (ok, msg) = result
                _uiState.update {
                    it.copy(
                        dropboxNotice = ProviderNotice(message = msg, isError = !ok),
                        syncStatusMessage = msg,
                        syncStatusIsError = !ok
                    )
                }
                refreshConnectionStates()
            }
        }
    }

    fun testDropboxConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.DROPBOX) }
            val (ok, msg) = syncManager.dropboxProvider.testConnection()
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    dropboxNotice = ProviderNotice(message = msg, isError = !ok)
                )
            }
            refreshConnectionStates()
        }
    }

    fun disconnectDropbox() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.DROPBOX) }
            syncManager.disconnectProvider(CloudProviderType.DROPBOX)
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    dropboxNotice = ProviderNotice(
                        message = "Đã ngắt kết nối Dropbox và thu hồi phiên truy cập.",
                        isError = false
                    ),
                    remoteFiles = emptyList()
                )
            }
            refreshConnectionStates()
        }
    }

    // -------------------------------------------------------------------------
    // WebDAV Actions (dedicated window & notice)
    // -------------------------------------------------------------------------

    fun updateWebDavDraft(url: String, username: String, password: String) {
        _uiState.update {
            it.copy(
                webDavUrl = url,
                webDavUsername = username,
                webDavPassword = password
            )
        }
    }

    fun testWebDavConnection(persistOnSuccess: Boolean = true) {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.WEBDAV) }
            val (ok, msg) = syncManager.testWebDavConnection(
                serverUrl = state.webDavUrl,
                username = state.webDavUsername,
                password = state.webDavPassword,
                persistOnSuccess = persistOnSuccess
            )
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    webDavNotice = ProviderNotice(message = msg, isError = !ok)
                )
            }
            refreshConnectionStates()
        }
    }

    fun disconnectWebDav() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.WEBDAV) }
            syncManager.disconnectProvider(CloudProviderType.WEBDAV)
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    webDavUrl = "",
                    webDavUsername = "",
                    webDavPassword = "",
                    webDavNotice = ProviderNotice(
                        message = "Đã xóa cấu hình và ngắt kết nối máy chủ WebDAV.",
                        isError = false
                    ),
                    remoteFiles = emptyList()
                )
            }
            refreshConnectionStates()
        }
    }

    // -------------------------------------------------------------------------
    // Sync Execution & Remote File Inspection
    // -------------------------------------------------------------------------

    fun syncNow(onLibraryChanged: () -> Unit = {}) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    syncStatusMessage = "Đang đồng bộ tiến độ đọc và kho sách lên ${it.activeProvider.displayName}...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.syncAll()
            val combinedMsg = buildString {
                append(result.progressSummary.message)
                append("\n")
                append(result.booksSummary.message)
            }
            val active = _uiState.value.activeProvider
            val notice = ProviderNotice(message = combinedMsg, isError = !result.success)
            _uiState.update { cur ->
                cur.copy(
                    isBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    syncStatusMessage = combinedMsg,
                    syncStatusIsError = !result.success,
                    googleDriveNotice = if (active == CloudProviderType.GOOGLE_DRIVE) notice else cur.googleDriveNotice,
                    dropboxNotice = if (active == CloudProviderType.DROPBOX) notice else cur.dropboxNotice,
                    webDavNotice = if (active == CloudProviderType.WEBDAV) notice else cur.webDavNotice
                )
            }
            if (result.progressSummary.localUpdatedCount > 0 || result.booksSummary.downloadedCount > 0) {
                onLibraryChanged()
            }
            refreshRemoteFiles()
        }
    }

    fun syncProgressOnly(onLibraryChanged: () -> Unit = {}) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    syncStatusMessage = "Đang đối chiếu tiến độ đọc (reading_progress.json)...",
                    syncStatusIsError = false
                )
            }
            val summary = syncManager.syncProgress()
            _uiState.update {
                it.copy(
                    isBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    syncStatusMessage = summary.message,
                    syncStatusIsError = !summary.success
                )
            }
            if (summary.localUpdatedCount > 0) {
                onLibraryChanged()
            }
        }
    }

    fun refreshRemoteFiles() {
        val active = _uiState.value.activeProvider
        if (active == CloudProviderType.NONE) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRemoteFiles = true) }
            val files = syncManager.listRemoteFiles(active)
            _uiState.update {
                it.copy(
                    remoteFiles = files,
                    isLoadingRemoteFiles = false
                )
            }
        }
    }

    fun getDropboxPlaceholderKeyHint(): String = DropboxProvider.DROPBOX_APP_KEY

    // -------------------------------------------------------------------------
    // Backup (Export .zip) & Restore (Import .zip)
    // -------------------------------------------------------------------------

    fun defaultBackupFileName(): String = syncManager.buildDefaultBackupFileName()

    fun exportBackupToUri(destUri: Uri, includeStudioData: Boolean = false) {
        if (_uiState.value.isBackupRestoreBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = true,
                    backupRestoreProgress = 0.02f,
                    backupRestoreStatusLabel = if (includeStudioData) {
                        "Đang đóng gói trọn bộ dữ liệu & Studio (.zip)..."
                    } else {
                        "Đang đóng gói cài đặt & tiến độ (.zip)..."
                    },
                    backupRestoreResultMessage = null,
                    backupRestoreResultIsError = false
                )
            }
            val summary = syncManager.exportBackupToUri(
                destUri = destUri,
                includeStudioData = includeStudioData
            ) { progress, label ->
                _uiState.update {
                    it.copy(
                        backupRestoreProgress = progress.coerceIn(0f, 1f),
                        backupRestoreStatusLabel = label
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = false,
                    backupRestoreProgress = if (summary.success) 1f else 0f,
                    backupRestoreStatusLabel = null,
                    backupRestoreResultMessage = summary.message,
                    backupRestoreResultIsError = !summary.success
                )
            }
        }
    }

    fun exportBackupToActiveCloud(includeStudioData: Boolean = false) {
        if (_uiState.value.isBackupRestoreBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = true,
                    backupRestoreProgress = 0.02f,
                    backupRestoreStatusLabel = if (includeStudioData) {
                        "Đang nén trọn gói kèm Studio để đẩy lên ${it.activeProvider.displayName}..."
                    } else {
                        "Đang nén cài đặt & tiến độ để đẩy lên ${it.activeProvider.displayName}..."
                    },
                    backupRestoreResultMessage = null,
                    backupRestoreResultIsError = false
                )
            }
            val summary = syncManager.exportBackupToActiveCloud(
                includeStudioData = includeStudioData
            ) { progress, label ->
                _uiState.update {
                    it.copy(
                        backupRestoreProgress = progress.coerceIn(0f, 1f),
                        backupRestoreStatusLabel = label
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = false,
                    backupRestoreProgress = if (summary.success) 1f else 0f,
                    backupRestoreStatusLabel = null,
                    backupRestoreResultMessage = summary.message,
                    backupRestoreResultIsError = !summary.success
                )
            }
            if (summary.success) {
                refreshRemoteFiles()
            }
        }
    }

    fun importBackupFromUri(
        sourceUri: Uri,
        onDataRestored: () -> Unit = {}
    ) {
        if (_uiState.value.isBackupRestoreBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = true,
                    backupRestoreProgress = 0.02f,
                    backupRestoreStatusLabel = "Đang đọc và giải nén tệp sao lưu (.zip)...",
                    backupRestoreResultMessage = null,
                    backupRestoreResultIsError = false,
                    autoRedownloadingVieNeu = false
                )
            }
            val summary = syncManager.importBackupFromUri(sourceUri) { progress, label ->
                _uiState.update {
                    it.copy(
                        backupRestoreProgress = progress.coerceIn(0f, 1f),
                        backupRestoreStatusLabel = label
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isBackupRestoreBusy = false,
                    backupRestoreProgress = if (summary.success) 1f else 0f,
                    backupRestoreStatusLabel = null,
                    backupRestoreResultMessage = summary.message,
                    backupRestoreResultIsError = !summary.success,
                    autoRedownloadingVieNeu = summary.triggeredVieNeuAutoDownload
                )
            }
            if (summary.success) {
                refreshConnectionStates()
                onDataRestored()
            }
        }
    }

    companion object {
        private const val AUTO_SYNC_DEBOUNCE_MS = 15_000L
        private const val AUTO_SYNC_EXIT_FLUSH_DELAY_MS = 500L
    }
}
