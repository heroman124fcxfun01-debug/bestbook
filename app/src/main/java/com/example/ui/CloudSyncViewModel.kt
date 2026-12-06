package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.sync.CloudFileItem
import com.example.sync.CloudProviderType
import com.example.sync.DropboxProvider
import com.example.sync.ProviderNotice
import com.example.sync.SyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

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
    val vieNeuDownloadState: VieNeuModelDownloadState = VieNeuModelDownloadState.NotDownloaded()
)

class CloudSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val syncManager = SyncManager(application.applicationContext)

    private val _uiState = MutableStateFlow(CloudSyncUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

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
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis
                )
            }
        }
    }

    fun selectActiveProvider(type: CloudProviderType) {
        syncManager.setActiveProviderType(type)
        _uiState.update { it.copy(activeProvider = type) }
    }

    // -------------------------------------------------------------------------
    // Google Drive Actions (dedicated window & notice)
    // -------------------------------------------------------------------------

    fun buildGoogleSignInIntent(): Intent = syncManager.buildGoogleSignInIntent()

    fun onGoogleSignInActivityResult(data: Intent?) {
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
                refreshConnectionStates()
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
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = CloudProviderType.GOOGLE_DRIVE) }
            syncManager.disconnectProvider(CloudProviderType.GOOGLE_DRIVE)
            val logoutMsg = "Đã đăng xuất Google và xóa mã truy cập cục bộ."
            _uiState.update {
                it.copy(
                    isTestingProvider = null,
                    googleDriveConnected = false,
                    googleDriveEmail = null,
                    googleDriveNotice = ProviderNotice(
                        message = logoutMsg,
                        isError = false
                    ),
                    syncStatusMessage = logoutMsg,
                    syncStatusIsError = false,
                    remoteFiles = emptyList()
                )
            }
            refreshConnectionStates()
        }
    }

    fun backupAppDataJsonToGoogleDrive() {
        if (_uiState.value.isGoogleDriveJsonBusy || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = true,
                    googleDriveNotice = ProviderNotice(
                        message = "Đang tạo bản sao lưu JSON và tải lên Google Drive...",
                        isError = false
                    ),
                    syncStatusMessage = "Đang sao lưu dữ liệu lên Google Drive...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.backupAppDataJsonToGoogleDrive()
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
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
        if (_uiState.value.isGoogleDriveJsonBusy || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = true,
                    googleDriveNotice = ProviderNotice(
                        message = "Đang tìm và tải bản sao lưu JSON mới nhất từ Google Drive...",
                        isError = false
                    ),
                    syncStatusMessage = "Đang khôi phục dữ liệu từ Google Drive...",
                    syncStatusIsError = false
                )
            }
            val result = syncManager.restoreLatestAppDataJsonFromGoogleDrive()
            _uiState.update {
                it.copy(
                    isGoogleDriveJsonBusy = false,
                    lastSyncAtMillis = syncManager.credentialStore.lastSyncAtMillis,
                    googleDriveNotice = ProviderNotice(
                        message = result.message,
                        isError = !result.success
                    ),
                    syncStatusMessage = result.message,
                    syncStatusIsError = !result.success
                )
            }
            if (result.success) {
                refreshConnectionStates()
                onDataRestored()
            }
        }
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
}
