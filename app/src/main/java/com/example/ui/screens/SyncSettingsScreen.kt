package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.sync.CloudFileItem
import com.example.sync.CloudProviderType
import com.example.sync.CloudSyncConstants
import com.example.ui.CloudSyncUiState
import com.example.ui.components.DropboxProviderDialog
import com.example.ui.components.GoogleDriveProviderDialog
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.Ios3DSurfacePillButton
import com.example.ui.components.IosFloatingDialog
import com.example.ui.components.IosPrimaryButton
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.WebDavProviderDialog
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cloud Sync Settings Screen (`SyncSettingsScreen`) supporting 3 independent services:
 * 1. Google Drive (`drive.file` non-sensitive scope + Drive REST API v3)
 * 2. Dropbox (`dropbox-core-sdk` OAuth2 PKCE + App Folder)
 * 3. WebDAV (`OkHttp` Basic Auth + MKCOL / PUT / GET / PROPFIND)
 *
 * Tapping any of the 3 service cards opens its own dedicated configuration dialog
 * with per-service status & notification feedback.
 */
// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

@Composable
fun SyncSettingsScreen(
    uiState: CloudSyncUiState,
    onBack: () -> Unit,
    onSignInGoogleDrive: () -> Unit,
    onTestGoogleDrive: () -> Unit,
    onDisconnectGoogleDrive: () -> Unit,
    onSignInDropbox: () -> Unit,
    onTestDropbox: () -> Unit,
    onDisconnectDropbox: () -> Unit,
    onUpdateWebDavDraft: (url: String, username: String, password: String) -> Unit,
    onTestWebDavConnection: (persistOnSuccess: Boolean) -> Unit,
    onDisconnectWebDav: () -> Unit,
    onSelectActiveProvider: (CloudProviderType) -> Unit,
    onSyncNow: () -> Unit,
    onSyncProgressOnly: () -> Unit,
    onRefreshRemoteFiles: () -> Unit,
    onExportBackupToDevice: (includeStudioData: Boolean) -> Unit = {},
    onExportBackupToCloud: (includeStudioData: Boolean) -> Unit = {},
    onImportBackupFromDevice: () -> Unit = {},
    onBackupJsonToGoogleDrive: () -> Unit = {},
    onRestoreJsonFromGoogleDrive: () -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    var openedDialogProvider by remember { mutableStateOf<CloudProviderType?>(null) }
    // null = ẩn; "device" = xuất ra bộ nhớ máy; "cloud" = đẩy lên đám mây đang kết nối
    var pendingBackupExportTarget by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.activeProvider) {
        if (uiState.activeProvider != CloudProviderType.NONE) {
            onRefreshRemoteFiles()
        }
    }

    BackHandler {
        if (pendingBackupExportTarget != null) {
            pendingBackupExportTarget = null
        } else if (openedDialogProvider != null) {
            openedDialogProvider = null
        } else {
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("cloud_sync_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // 1. Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Ios3DCircleIconButton(
                    onClick = onBack,
                    size = 38.dp,
                    modifier = Modifier.testTag("cloud_sync_back_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "Quay lại thư viện",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Đồng bộ đám mây",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Thư mục: ${CloudSyncConstants.SYNC_FOLDER_NAME} • Tiến độ & Sách",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Active Connection Pill
                val isAnyConnected = uiState.activeProvider != CloudProviderType.NONE
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isAnyConnected) IosGreen.copy(alpha = 0.16f) else neoSecondaryPaperColor())
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isAnyConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                            contentDescription = null,
                            tint = if (isAnyConnected) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isAnyConnected) uiState.activeProvider.displayName else "Ngoại tuyến",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isAnyConnected) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 2. Overview & Sync Action Card
                CloudSyncOverviewCard(
                    uiState = uiState,
                    onSyncNow = onSyncNow,
                    onSyncProgressOnly = onSyncProgressOnly
                )

                // 2a. Google Drive Sign-In + JSON Backup & Restore Card
                GoogleDriveBackupQuickCard(
                    uiState = uiState,
                    onSignInGoogle = onSignInGoogleDrive,
                    onLogoutGoogle = onDisconnectGoogleDrive,
                    onBackupToDrive = onBackupJsonToGoogleDrive,
                    onRestoreFromDrive = onRestoreJsonFromGoogleDrive
                )

                // 2b. Full User-Data Backup & Restore (.zip) Card — Minimalist iPhone Pill Style
                BackupAndRestoreZipCard(
                    uiState = uiState,
                    onExportToDevice = { pendingBackupExportTarget = "device" },
                    onExportToCloud = { pendingBackupExportTarget = "cloud" },
                    onImportFromDevice = onImportBackupFromDevice
                )

                // 3. Global Sync Result Banner (when present)
                AnimatedVisibility(visible = !uiState.syncStatusMessage.isNullOrBlank()) {
                    val isErr = uiState.syncStatusIsError
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isErr) MaterialTheme.colorScheme.errorContainer
                                else IosGreen.copy(alpha = if (isDark) 0.22f else 0.14f)
                            )
                            .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                            .testTag("cloud_sync_status_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isErr) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isErr) MaterialTheme.colorScheme.error else IosGreen,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = uiState.syncStatusMessage.orEmpty(),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 4. Section Title: 3 Cloud Services
                Text(
                    text = "CHỌN DỊCH VỤ LƯU TRỮ ĐÁM MÂY (3 MỤC)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                )

                // Service 1: Google Drive
                CloudProviderServiceCard(
                    title = "Google Drive",
                    subtitle = if (uiState.googleDriveConnected) {
                        uiState.googleDriveEmail ?: "Đã đăng nhập (scope drive.file)"
                    } else {
                        "Đăng nhập Google • Chỉ dùng quyền nhẹ drive.file"
                    },
                    badgeText = when {
                        uiState.activeProvider == CloudProviderType.GOOGLE_DRIVE && uiState.googleDriveConnected -> "Đang dùng"
                        uiState.googleDriveConnected -> "Đã kết nối"
                        else -> "Chưa kết nối"
                    },
                    isConnected = uiState.googleDriveConnected,
                    isActive = uiState.activeProvider == CloudProviderType.GOOGLE_DRIVE && uiState.googleDriveConnected,
                    accentColor = Color(0xFF1A73E8),
                    icon = Icons.Rounded.Cloud,
                    noticePreview = uiState.googleDriveNotice?.message,
                    noticeIsError = uiState.googleDriveNotice?.isError == true,
                    testTagName = "cloud_provider_google_drive_card",
                    onClick = { openedDialogProvider = CloudProviderType.GOOGLE_DRIVE }
                )

                // Service 2: Dropbox
                CloudProviderServiceCard(
                    title = "Dropbox",
                    subtitle = if (uiState.dropboxConnected) {
                        uiState.dropboxAccountLabel ?: "Đã kết nối App Folder"
                    } else {
                        "OAuth2 PKCE bảo mật • Thư mục riêng App Folder"
                    },
                    badgeText = when {
                        uiState.activeProvider == CloudProviderType.DROPBOX && uiState.dropboxConnected -> "Đang dùng"
                        uiState.dropboxConnected -> "Đã kết nối"
                        else -> "Chưa kết nối"
                    },
                    isConnected = uiState.dropboxConnected,
                    isActive = uiState.activeProvider == CloudProviderType.DROPBOX && uiState.dropboxConnected,
                    accentColor = Color(0xFF0061FF),
                    icon = Icons.Rounded.Inventory2,
                    noticePreview = uiState.dropboxNotice?.message,
                    noticeIsError = uiState.dropboxNotice?.isError == true,
                    testTagName = "cloud_provider_dropbox_card",
                    onClick = { openedDialogProvider = CloudProviderType.DROPBOX }
                )

                // Service 3: WebDAV
                CloudProviderServiceCard(
                    title = "WebDAV",
                    subtitle = if (uiState.webDavConnected && uiState.webDavUrl.isNotBlank()) {
                        uiState.webDavUrl
                    } else {
                        "Nextcloud, OwnCloud, NAS, Koofr • Basic Auth (MKCOL/PUT/GET)"
                    },
                    badgeText = when {
                        uiState.activeProvider == CloudProviderType.WEBDAV && uiState.webDavConnected -> "Đang dùng"
                        uiState.webDavConnected -> "Đã kết nối"
                        else -> "Chưa kết nối"
                    },
                    isConnected = uiState.webDavConnected,
                    isActive = uiState.activeProvider == CloudProviderType.WEBDAV && uiState.webDavConnected,
                    accentColor = IosOrange,
                    icon = Icons.Rounded.Dns,
                    noticePreview = uiState.webDavNotice?.message,
                    noticeIsError = uiState.webDavNotice?.isError == true,
                    testTagName = "cloud_provider_webdav_card",
                    onClick = { openedDialogProvider = CloudProviderType.WEBDAV }
                )

                // 5. Remote Cloud Files Preview inside MyBookReader_Sync
                if (uiState.activeProvider != CloudProviderType.NONE) {
                    RemoteCloudFilesCard(
                        providerName = uiState.activeProvider.displayName,
                        files = uiState.remoteFiles,
                        isLoading = uiState.isLoadingRemoteFiles,
                        onRefresh = onRefreshRemoteFiles
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Dedicated Window & Dedicated Notice for each of the 3 services
    when (openedDialogProvider) {
        CloudProviderType.GOOGLE_DRIVE -> {
            GoogleDriveProviderDialog(
                uiState = uiState,
                onSignIn = onSignInGoogleDrive,
                onTestConnection = onTestGoogleDrive,
                onSetActive = { onSelectActiveProvider(CloudProviderType.GOOGLE_DRIVE) },
                onDisconnect = onDisconnectGoogleDrive,
                onBackupJsonToDrive = onBackupJsonToGoogleDrive,
                onRestoreJsonFromDrive = onRestoreJsonFromGoogleDrive,
                onDismiss = { openedDialogProvider = null }
            )
        }

        CloudProviderType.DROPBOX -> {
            DropboxProviderDialog(
                uiState = uiState,
                onSignIn = onSignInDropbox,
                onTestConnection = onTestDropbox,
                onSetActive = { onSelectActiveProvider(CloudProviderType.DROPBOX) },
                onDisconnect = onDisconnectDropbox,
                onDismiss = { openedDialogProvider = null }
            )
        }

        CloudProviderType.WEBDAV -> {
            WebDavProviderDialog(
                uiState = uiState,
                onUpdateDraft = onUpdateWebDavDraft,
                onTestConnection = { onTestWebDavConnection(false) },
                onSaveAndConnect = { onTestWebDavConnection(true) },
                onSetActive = { onSelectActiveProvider(CloudProviderType.WEBDAV) },
                onDisconnect = onDisconnectWebDav,
                onDismiss = { openedDialogProvider = null }
            )
        }

        else -> Unit
    }

    // Hộp thoại xác nhận xuất bản sao lưu (.zip): tùy chọn có xuất kèm dữ liệu Studio hay không
    val exportTarget = pendingBackupExportTarget
    if (exportTarget != null) {
        BackupExportStudioConfirmDialog(
            isCloudTarget = exportTarget == "cloud",
            cloudProviderName = uiState.activeProvider.displayName,
            onExportSettingsOnly = {
                pendingBackupExportTarget = null
                if (exportTarget == "cloud") {
                    onExportBackupToCloud(false)
                } else {
                    onExportBackupToDevice(false)
                }
            },
            onExportFullWithStudio = {
                pendingBackupExportTarget = null
                if (exportTarget == "cloud") {
                    onExportBackupToCloud(true)
                } else {
                    onExportBackupToDevice(true)
                }
            },
            onDismiss = { pendingBackupExportTarget = null }
        )
    }
}

@Composable
private fun BackupExportStudioConfirmDialog(
    isCloudTarget: Boolean,
    cloudProviderName: String,
    onExportSettingsOnly: () -> Unit,
    onExportFullWithStudio: () -> Unit,
    onDismiss: () -> Unit
) {
    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("backup_export_studio_confirm_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(IosGreen.copy(alpha = 0.16f))
                        .border(1.3.dp, neoInkBorderColor(), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = IosGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCloudTarget) {
                            "Xuất sao lưu lên $cloudProviderName"
                        } else {
                            "Tùy chọn xuất sao lưu (.zip)"
                        },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Chọn gói dữ liệu bạn muốn đóng gói",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(neoSecondaryPaperColor())
                    .border(1.2.dp, neoInkBorderColor().copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "Bạn có muốn xuất kèm dữ liệu Studio (model VieNeu-TTS đã tải và các giọng tự tạo) không?",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Lựa chọn 1: Chỉ xuất cài đặt & tiến độ (tệp gọn nhẹ)
            Ios3DSurfacePillButton(
                text = "Chỉ xuất cài đặt & tiến độ",
                height = 46.dp,
                onClick = onExportSettingsOnly,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_export_settings_only_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(17.dp)
                    )
                }
            )
            Text(
                text = "Gọn nhẹ: gồm sách, toàn bộ cài đặt đọc/nghe, ảnh nền, từ điển & tiến độ. Không nén model và giọng Studio.",
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // Lựa chọn 2: Xuất trọn gói cả dữ liệu Studio
            IosPrimaryButton(
                text = "Xuất trọn gói cả dữ liệu Studio",
                height = 46.dp,
                onClick = onExportFullWithStudio,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_export_full_studio_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            )
            Text(
                text = "Đầy đủ 100%: gồm thêm toàn bộ tệp model VieNeu-TTS đã tải, cấu hình & các giọng tự tạo để dùng ngay khi nhập sang máy khác.",
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Ios3DSurfacePillButton(
                text = "Hủy",
                height = 40.dp,
                recessed = true,
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_export_cancel_button")
            )
        }
    }
}

@Composable
private fun CloudSyncOverviewCard(
    uiState: CloudSyncUiState,
    onSyncNow: () -> Unit,
    onSyncProgressOnly: () -> Unit
) {
    val hasActiveConnection = uiState.activeProvider != CloudProviderType.NONE
    val lastSyncLabel = remember(uiState.lastSyncAtMillis) {
        if (uiState.lastSyncAtMillis <= 0L) {
            "Chưa đồng bộ lần nào"
        } else {
            val fmt = SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault())
            "Lần cuối: ${fmt.format(Date(uiState.lastSyncAtMillis))}"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.5.dp, bottom = 3.5.dp)
            .neoHardOffsetShadow(cornerRadius = 16.dp, offsetX = 3.5.dp, offsetY = 3.5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (hasActiveConnection) IosBlue else neoSecondaryPaperColor())
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudSync,
                        contentDescription = null,
                        tint = if (hasActiveConnection) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasActiveConnection) {
                            "Sẵn sàng đồng bộ qua ${uiState.activeProvider.displayName}"
                        } else {
                            "Chọn 1 trong 3 dịch vụ bên dưới để kết nối"
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = lastSyncLabel,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Data synced chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SyncMetaChip(
                    icon = Icons.Rounded.FolderOpen,
                    text = CloudSyncConstants.SYNC_FOLDER_NAME,
                    modifier = Modifier.weight(1f)
                )
                SyncMetaChip(
                    icon = Icons.Rounded.Description,
                    text = CloudSyncConstants.PROGRESS_FILE_NAME,
                    modifier = Modifier.weight(1f)
                )
            }

            // Primary "Đồng bộ ngay" button
            IosPrimaryButton(
                text = if (uiState.isBusy) "Đang đồng bộ dữ liệu..." else "Đồng bộ ngay",
                enabled = hasActiveConnection && !uiState.isBusy,
                height = 46.dp,
                onClick = onSyncNow,
                modifier = Modifier.testTag("cloud_sync_now_button"),
                leadingIcon = {
                    if (uiState.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )

            // Secondary "Chỉ đồng bộ tiến độ" button
            Ios3DSurfacePillButton(
                text = "Chỉ đồng bộ tiến độ đọc & ghi chú (JSON)",
                enabled = hasActiveConnection && !uiState.isBusy,
                height = 40.dp,
                recessed = true,
                onClick = onSyncProgressOnly,
                modifier = Modifier.testTag("cloud_sync_progress_only_button")
            )
        }
    }
}

@Composable
private fun BackupAndRestoreZipCard(
    uiState: CloudSyncUiState,
    onExportToDevice: () -> Unit,
    onExportToCloud: () -> Unit,
    onImportFromDevice: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val hasActiveCloud = uiState.activeProvider != CloudProviderType.NONE
    val busy = uiState.isBackupRestoreBusy

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.5.dp, bottom = 3.5.dp)
            .neoHardOffsetShadow(cornerRadius = 16.dp, offsetX = 3.5.dp, offsetY = 3.5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("sync_backup_restore_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IosGreen.copy(alpha = 0.16f))
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = IosGreen,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sao lưu & Khôi phục (.zip)",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Sao lưu 100% cài đặt đọc/nghe, sách, tiến độ, từ điển & tùy chọn kèm trọn bộ dữ liệu Studio",
                        fontSize = 11.sp,
                        lineHeight = 14.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2 nút viên thuốc tối giản kiểu iPhone: Xuất bản sao lưu (.zip) & Nhập bản sao lưu (.zip)
            IosPrimaryButton(
                text = "Xuất bản sao lưu (.zip)",
                enabled = !busy,
                height = 48.dp,
                onClick = onExportToDevice,
                modifier = Modifier.testTag("sync_export_backup_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Upload,
                        contentDescription = "Xuất bản sao lưu (.zip)",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            Ios3DSurfacePillButton(
                text = "Nhập bản sao lưu (.zip)",
                enabled = !busy,
                height = 48.dp,
                recessed = true,
                onClick = onImportFromDevice,
                modifier = Modifier.testTag("sync_import_backup_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Nhập bản sao lưu (.zip)",
                        tint = IosGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            // Tùy chọn đẩy thẳng tệp BookFlux_Backup_yyyyMMdd.zip lên dịch vụ đám mây đang kết nối
            if (hasActiveCloud) {
                Ios3DSurfacePillButton(
                    text = "Đẩy bản sao lưu (.zip) lên ${uiState.activeProvider.displayName}",
                    enabled = !busy,
                    height = 42.dp,
                    recessed = true,
                    onClick = onExportToCloud,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_export_backup_cloud_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = "Đẩy bản sao lưu lên đám mây",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            // Thanh tiến trình nén / giải nén theo thời gian thực
            AnimatedVisibility(visible = busy) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(neoSecondaryPaperColor())
                        .border(1.dp, neoInkBorderColor().copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                        .testTag("sync_backup_progress_box"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = uiState.backupRestoreStatusLabel ?: "Đang xử lý...",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${(uiState.backupRestoreProgress * 100f).toInt()}%",
                            fontSize = 11.sp,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue
                        )
                    }
                    LinearProgressIndicator(
                        progress = { uiState.backupRestoreProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = IosBlue,
                        trackColor = neoInkBorderColor().copy(alpha = 0.14f)
                    )
                }
            }

            // Thông báo kết quả xuất / khôi phục
            AnimatedVisibility(visible = !uiState.backupRestoreResultMessage.isNullOrBlank()) {
                val isErr = uiState.backupRestoreResultIsError
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isErr) MaterialTheme.colorScheme.errorContainer
                            else IosGreen.copy(alpha = if (isDark) 0.22f else 0.12f)
                        )
                        .border(1.dp, neoInkBorderColor().copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                        .testTag("sync_backup_result_banner"),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isErr) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (isErr) MaterialTheme.colorScheme.error else IosGreen,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp)
                    )
                    Text(
                        text = uiState.backupRestoreResultMessage.orEmpty(),
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Tiến trình tự động tải lại bộ model gốc VieNeu-TTS sau khi khôi phục trên máy mới
            val dlState = uiState.vieNeuDownloadState
            AnimatedVisibility(visible = uiState.autoRedownloadingVieNeu && dlState is VieNeuModelDownloadState.Downloading) {
                if (dlState is VieNeuModelDownloadState.Downloading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(IosBlue.copy(alpha = if (isDark) 0.20f else 0.10f))
                            .border(1.dp, IosBlue.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tự tải lại mô hình VieNeu-TTS (${dlState.fileIndex}/${dlState.totalFiles}): ${dlState.currentFileName}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(dlState.overallProgress * 100f).toInt()}%",
                                fontSize = 10.5.sp,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                color = IosBlue
                            )
                        }
                        LinearProgressIndicator(
                            progress = { dlState.overallProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50)),
                            color = IosBlue,
                            trackColor = IosBlue.copy(alpha = 0.18f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncMetaChip(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(neoSecondaryPaperColor())
            .border(1.dp, neoInkBorderColor().copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CloudProviderServiceCard(
    title: String,
    subtitle: String,
    badgeText: String,
    isConnected: Boolean,
    isActive: Boolean,
    accentColor: Color,
    icon: ImageVector,
    noticePreview: String?,
    noticeIsError: Boolean,
    testTagName: String,
    onClick: () -> Unit
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 15.dp,
        shadowOffset = 3.dp,
        pressDepth = 2.dp,
        containerColor = neoPaperSurfaceColor(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTagName)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when {
                                        isActive -> IosGreen
                                        isConnected -> IosBlue.copy(alpha = 0.18f)
                                        else -> neoSecondaryPaperColor()
                                    }
                                )
                                .border(1.dp, neoInkBorderColor(), RoundedCornerShape(50))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = when {
                                    isActive -> Color.White
                                    isConnected -> IosBlue
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Mở cài đặt $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (!noticePreview.isNullOrBlank()) {
                Text(
                    text = noticePreview,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = if (noticeIsError) MaterialTheme.colorScheme.error else IosGreen,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (noticeIsError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            else IosGreen.copy(alpha = 0.10f)
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun RemoteCloudFilesCard(
    providerName: String,
    files: List<CloudFileItem>,
    isLoading: Boolean,
    onRefresh: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(15.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tệp trong ${CloudSyncConstants.SYNC_FOLDER_NAME}",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$providerName • ${files.size} tệp trên đám mây",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.dp, neoInkBorderColor(), CircleShape)
                        .clickable(enabled = !isLoading, onClick = onRefresh)
                        .testTag("cloud_sync_refresh_files_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Làm mới danh sách tệp đám mây",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            if (files.isEmpty() && !isLoading) {
                Text(
                    text = "Chưa có tệp nào trong thư mục đám mây. Nhấn \"Đồng bộ ngay\" để tải sách và tiến độ đọc lên.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                files.take(25).forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = neoInkBorderColor().copy(alpha = 0.14f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val timeText = if (item.modifiedTime > 0L) {
                            dateFmt.format(Date(item.modifiedTime))
                        } else {
                            "—"
                        }
                        Text(
                            text = timeText,
                            fontSize = 10.5.sp,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GoogleDriveBackupQuickCard(
    uiState: CloudSyncUiState,
    onSignInGoogle: () -> Unit,
    onLogoutGoogle: () -> Unit,
    onBackupToDrive: () -> Unit,
    onRestoreFromDrive: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val isTestingGoogle = uiState.isTestingProvider == CloudProviderType.GOOGLE_DRIVE
    val isDriveBusy = uiState.isGoogleDriveJsonBusy || isTestingGoogle || uiState.isBusy

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(15.dp))
            .padding(14.dp)
            .testTag("google_drive_json_backup_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A73E8).copy(alpha = 0.16f))
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cloud,
                        contentDescription = "Google Drive",
                        tint = Color(0xFF1A73E8),
                        modifier = Modifier.size(21.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sao lưu Google Drive (JSON)",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (uiState.googleDriveConnected) {
                            uiState.googleDriveEmail ?: "Đã đăng nhập Google"
                        } else {
                            "Chưa đăng nhập • Chỉ dùng quyền drive.file"
                        },
                        fontSize = 11.5.sp,
                        color = if (uiState.googleDriveConnected) IosBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("google_drive_signed_in_email")
                    )
                }

                if (uiState.googleDriveConnected) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosGreen.copy(alpha = 0.18f))
                            .border(1.dp, neoInkBorderColor(), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Đã đăng nhập",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosGreen
                        )
                    }
                }
            }

            if (!uiState.googleDriveConnected) {
                IosPrimaryButton(
                    text = "Đăng nhập Google",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onSignInGoogle,
                    modifier = Modifier.testTag("google_drive_card_signin_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Login,
                            contentDescription = "Đăng nhập Google",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IosPrimaryButton(
                        text = if (uiState.isGoogleDriveJsonBusy) "Đang xử lý..." else "Sao lưu lên Drive",
                        enabled = !isDriveBusy,
                        height = 48.dp,
                        onClick = onBackupToDrive,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("google_drive_backup_json_button"),
                        leadingIcon = {
                            if (uiState.isGoogleDriveJsonBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = "Sao lưu lên Drive",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    )

                    Ios3DSurfacePillButton(
                        text = "Khôi phục từ Drive",
                        enabled = !isDriveBusy,
                        height = 48.dp,
                        recessed = true,
                        onClick = onRestoreFromDrive,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("google_drive_restore_json_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = "Khôi phục từ Drive",
                                tint = IosGreen,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    )
                }

                Ios3DSurfacePillButton(
                    text = "Đăng xuất",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onLogoutGoogle,
                    modifier = Modifier.testTag("google_drive_card_logout_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = "Đăng xuất Google",
                            tint = IosRed,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
            }

            val notice = uiState.googleDriveNotice
            AnimatedVisibility(visible = notice != null && notice.message.isNotBlank()) {
                if (notice != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (notice.isError) MaterialTheme.colorScheme.errorContainer
                                else IosGreen.copy(alpha = if (isDark) 0.22f else 0.14f)
                            )
                            .border(1.dp, neoInkBorderColor().copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("google_drive_card_notice")
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (notice.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (notice.isError) MaterialTheme.colorScheme.error else IosGreen,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(15.dp)
                            )
                            Text(
                                text = notice.message,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = if (notice.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
