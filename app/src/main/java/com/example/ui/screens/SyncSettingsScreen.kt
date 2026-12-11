package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.material.icons.rounded.Close
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.sync.CloudProviderType
import com.example.sync.CloudSyncConstants
import com.example.sync.ConflictResolutionChoice
import com.example.sync.RemoteCollectionPreview
import com.example.ui.CloudSyncUiState
import com.example.ui.GoogleDriveJsonAction
import com.example.ui.components.GoogleDriveJsonReportDialog
import com.example.ui.components.GoogleDriveSelectiveSyncDialog
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.Ios3DSurfacePillButton
import com.example.ui.components.IosFloatingDialog
import com.example.ui.components.IosPrimaryButton
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.ReadingPositionConflictDialog
import com.example.ui.components.formatDriveBytesShort
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Màn hình "Đồng bộ đám mây" (`PHẦN 7`) tối giản theo phong cách nổi khối (viền nét đậm, đổ bóng):
 * - Khung 1 (duy nhất ở trên): "Đồng bộ Google Drive" (Đăng nhập/Tài khoản + Đồng bộ file sách & dữ liệu + 2 nút JSON).
 * - Khung 2 (duy nhất ở dưới): "Sao lưu & Khôi phục (.zip)".
 */
// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

@Composable
fun SyncSettingsScreen(
    uiState: CloudSyncUiState,
    onBack: () -> Unit,
    onSignInGoogleDrive: () -> Unit,
    onTestGoogleDrive: () -> Unit = {},
    onDisconnectGoogleDrive: () -> Unit,
    onSignInDropbox: () -> Unit = {},
    onTestDropbox: () -> Unit = {},
    onDisconnectDropbox: () -> Unit = {},
    onUpdateWebDavDraft: (url: String, username: String, password: String) -> Unit = { _, _, _ -> },
    onTestWebDavConnection: (persistOnSuccess: Boolean) -> Unit = {},
    onDisconnectWebDav: () -> Unit = {},
    onSelectActiveProvider: (CloudProviderType) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSyncProgressOnly: () -> Unit = {},
    onRefreshRemoteFiles: () -> Unit = {},
    onExportBackupToDevice: (includeStudioData: Boolean) -> Unit = {},
    onExportBackupToCloud: (includeStudioData: Boolean) -> Unit = {},
    onImportBackupFromDevice: () -> Unit = {},
    onSyncGoogleDriveBooksAndData: () -> Unit = {},
    onConfirmGoogleDriveSyncPlan: (Set<String>) -> Unit = {},
    onDismissGoogleDriveSyncPlan: () -> Unit = {},
    onCancelGoogleDriveBooksSync: () -> Unit = {},
    onDismissGoogleDriveJsonReport: () -> Unit = {},
    onBackupJsonToGoogleDrive: () -> Unit = {},
    onRestoreJsonFromGoogleDrive: () -> Unit = {},
    onSyncBookTifloPositions: () -> Unit = {},
    onToggleAutoSyncPosition: (Boolean) -> Unit = {},
    onResolvePositionConflicts: (Map<String, ConflictResolutionChoice>) -> Unit = {},
    onDismissPositionConflicts: () -> Unit = {},
    onRefreshLocalCollections: () -> Unit = {},
    onUploadCollections: (Set<String>?) -> Unit = {},
    onLoadRemoteCollections: () -> Unit = {},
    onDownloadCollections: (List<RemoteCollectionPreview>) -> Unit = {},
    onCancelCollectionTransfer: () -> Unit = {}
) {
    // null = ẩn; "device" = xuất ra bộ nhớ máy; "cloud" = đẩy lên đám mây đang kết nối
    var pendingBackupExportTarget by remember { mutableStateOf<String?>(null) }

    BackHandler {
        when {
            uiState.googleDriveJsonReport != null -> onDismissGoogleDriveJsonReport()
            uiState.pendingGoogleDriveSyncPlan != null -> onDismissGoogleDriveSyncPlan()
            uiState.pendingPositionConflicts.isNotEmpty() -> onDismissPositionConflicts()
            pendingBackupExportTarget != null -> pendingBackupExportTarget = null
            else -> onBack()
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
                        text = "Thư mục: ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} • ${CloudSyncConstants.PROGRESS_FILE_NAME}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Active Connection Pill
                val isGoogleConnected = uiState.googleDriveConnected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isGoogleConnected) IosGreen.copy(alpha = 0.16f) else neoSecondaryPaperColor())
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isGoogleConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                            contentDescription = null,
                            tint = if (isGoogleConnected) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isGoogleConnected) "Google Drive" else "Chưa kết nối",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isGoogleConnected) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // KHUNG 1 (duy nhất ở phía trên): Đồng bộ Google Drive
                UnifiedGoogleDriveSyncCard(
                    uiState = uiState,
                    onSignInGoogle = onSignInGoogleDrive,
                    onLogoutGoogle = onDisconnectGoogleDrive,
                    onSyncBooksAndData = onSyncGoogleDriveBooksAndData,
                    onCancelSyncBooksAndData = onCancelGoogleDriveBooksSync,
                    onSaveJsonToDrive = onBackupJsonToGoogleDrive,
                    onLoadJsonFromDrive = onRestoreJsonFromGoogleDrive
                )

                // KHUNG 2 (duy nhất ở phía dưới): Sao lưu & Khôi phục (.zip)
                BackupAndRestoreZipCard(
                    uiState = uiState,
                    onExportToDevice = { pendingBackupExportTarget = "device" },
                    onExportToCloud = { pendingBackupExportTarget = "cloud" },
                    onImportFromDevice = onImportBackupFromDevice
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Hộp thoại báo cáo chi tiết sau khi Lưu JSON lên Drive / Tải JSON từ Drive
    val jsonReport = uiState.googleDriveJsonReport
    if (jsonReport != null) {
        GoogleDriveJsonReportDialog(
            report = jsonReport,
            onDismiss = onDismissGoogleDriveJsonReport
        )
    }

    // Hộp thoại tích chọn tệp sách & dữ liệu cần đồng bộ kèm dung lượng (MB)
    val syncPlan = uiState.pendingGoogleDriveSyncPlan
    if (syncPlan != null) {
        GoogleDriveSelectiveSyncDialog(
            plan = syncPlan,
            onConfirmSync = onConfirmGoogleDriveSyncPlan,
            onDismiss = onDismissGoogleDriveSyncPlan
        )
    }

    // Hộp thoại hỏi người dùng khi có xung đột vị trí đọc giữa máy và Google Drive
    if (uiState.pendingPositionConflicts.isNotEmpty()) {
        ReadingPositionConflictDialog(
            conflicts = uiState.pendingPositionConflicts,
            onConfirmChoices = onResolvePositionConflicts,
            onDismiss = onDismissPositionConflicts
        )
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

/**
 * Khung "Đồng bộ Google Drive" duy nhất gộp gọn:
 * - Phần trên: Khu vực kết nối tài khoản (Nút Đăng nhập Google hoặc Email + trạng thái BookTiflo / reading_progress.json + thời gian đồng bộ + nút nhỏ Đăng xuất).
 * - Phần dưới: 1 nút chính màu xanh đậm "Đồng bộ file sách & dữ liệu" + hàng 2 nút viền nổi "Lưu JSON lên Drive" và "Tải JSON từ Drive".
 */
@Composable
private fun UnifiedGoogleDriveSyncCard(
    uiState: CloudSyncUiState,
    onSignInGoogle: () -> Unit,
    onLogoutGoogle: () -> Unit,
    onSyncBooksAndData: () -> Unit,
    onCancelSyncBooksAndData: () -> Unit,
    onSaveJsonToDrive: () -> Unit,
    onLoadJsonFromDrive: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val deepBlue = if (isDark) Color(0xFF1A56DB) else Color(0xFF1246A3)
    val isTestingGoogle = uiState.isTestingProvider == CloudProviderType.GOOGLE_DRIVE
    val isPreparingPlan = uiState.isPreparingGoogleDrivePlan
    val isSyncingFiles = uiState.isBusy
    val isSavingJson = uiState.isGoogleDriveJsonBusy && uiState.googleDriveJsonAction == GoogleDriveJsonAction.SAVING
    val isLoadingJson = uiState.isGoogleDriveJsonBusy && uiState.googleDriveJsonAction == GoogleDriveJsonAction.LOADING
    val isAnyDriveBusy = isTestingGoogle || isPreparingPlan || isSyncingFiles || uiState.isGoogleDriveJsonBusy || uiState.isPositionSyncBusy

    val lastSyncLabel = remember(uiState.lastSyncAtMillis) {
        if (uiState.lastSyncAtMillis <= 0L) {
            "Chưa đồng bộ lần nào"
        } else {
            val fmt = SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault())
            "Đồng bộ gần nhất: ${fmt.format(Date(uiState.lastSyncAtMillis))}"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.5.dp, bottom = 3.5.dp)
            .neoHardOffsetShadow(cornerRadius = 16.dp, offsetX = 3.5.dp, offsetY = 3.5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, ink, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("unified_google_drive_sync_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header khung Đồng bộ Google Drive
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(deepBlue.copy(alpha = 0.14f))
                        .border(1.3.dp, ink, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cloud,
                        contentDescription = "Đồng bộ Google Drive",
                        tint = deepBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Đồng bộ Google Drive",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (uiState.googleDriveConnected) {
                            "Quyền nhẹ drive.file • Sẵn sàng đồng bộ"
                        } else {
                            "Chỉ truy cập tệp do ứng dụng tạo (drive.file)"
                        },
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (uiState.googleDriveConnected) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosGreen.copy(alpha = 0.18f))
                            .border(1.dp, ink, RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Đã kết nối",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosGreen
                        )
                    }
                }
            }

            // PHẦN TRÊN: Khu vực kết nối tài khoản Google
            if (!uiState.googleDriveConnected) {
                NeoBrutalistPressBox(
                    onClick = onSignInGoogle,
                    enabled = !isAnyDriveBusy,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = neoSecondaryPaperColor(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("google_drive_signin_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Login,
                            contentDescription = "Đăng nhập Google",
                            tint = deepBlue,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = "Đăng nhập Google",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(neoSecondaryPaperColor())
                        .border(1.2.dp, ink.copy(alpha = 0.75f), RoundedCornerShape(13.dp))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.googleDriveEmail ?: "Đã đăng nhập Google",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = deepBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("google_drive_signed_in_email")
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = lastSyncLabel,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Nút nhỏ Đăng xuất (vùng chạm chuẩn và gọn gàng)
                        NeoBrutalistPressBox(
                            onClick = onLogoutGoogle,
                            enabled = !isAnyDriveBusy,
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.4.dp,
                            borderWidth = 1.25.dp,
                            containerColor = neoPaperSurfaceColor(),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("google_drive_logout_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Logout,
                                    contentDescription = "Đăng xuất Google",
                                    tint = IosRed,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Đăng xuất",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IosRed,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Trạng thái thư mục đồng bộ BookTiflo / reading_progress.json
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SyncMetaChip(
                            icon = Icons.Rounded.FolderOpen,
                            text = CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER,
                            modifier = Modifier.weight(0.9f)
                        )
                        SyncMetaChip(
                            icon = Icons.Rounded.Description,
                            text = CloudSyncConstants.PROGRESS_FILE_NAME,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = ink.copy(alpha = 0.16f)
            )

            // PHẦN DƯỚI: 1 nút đồng bộ file (xanh đậm) + nút Huỷ bên cạnh khi đang kiểm tra/đồng bộ
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onSyncBooksAndData,
                    enabled = !isAnyDriveBusy,
                    isPill = true,
                    shadowOffset = 3.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = deepBlue,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("google_drive_sync_books_data_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        if (isSyncingFiles || isPreparingPlan) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                strokeWidth = 2.2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Đồng bộ file sách & dữ liệu",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Text(
                            text = when {
                                isPreparingPlan -> "Đang quét file & dung lượng..."
                                isSyncingFiles -> "Đang đồng bộ file sách..."
                                else -> "Đồng bộ file sách & dữ liệu"
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Nút Huỷ đặt ngay bên cạnh khi đang quét danh sách hoặc đang đồng bộ mục lớn
                if (isSyncingFiles || isPreparingPlan) {
                    NeoBrutalistPressBox(
                        onClick = onCancelSyncBooksAndData,
                        enabled = true,
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.8.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosRed,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("google_drive_cancel_sync_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Huỷ đồng bộ",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Huỷ",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Giải thích rõ đồng bộ file sách & dữ liệu đồng bộ cái gì
            if (!isSyncingFiles && !isPreparingPlan) {
                Text(
                    text = "Gồm tệp sách (.epub, .pdf) thiếu giữa máy & Drive + dữ liệu tiến độ, dấu trang, cài đặt. Khi nhấn sẽ hiện bảng tích chọn từng mục kèm dung lượng (MB).",
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // Thanh tiến trình chi tiết theo từng tệp & dung lượng (MB) khi đang đồng bộ
            val activeSyncProgress = uiState.googleDriveSyncProgress
            AnimatedVisibility(visible = isSyncingFiles && activeSyncProgress != null) {
                if (activeSyncProgress != null) {
                    val progressFraction = if (activeSyncProgress.totalBytes > 0L) {
                        (activeSyncProgress.completedBytes.toFloat() / activeSyncProgress.totalBytes.toFloat())
                            .coerceIn(0.03f, 1f)
                    } else if (activeSyncProgress.totalItems > 0) {
                        (activeSyncProgress.currentIndex.toFloat() / activeSyncProgress.totalItems.toFloat())
                            .coerceIn(0.05f, 1f)
                    } else {
                        0.05f
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, ink.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .testTag("google_drive_active_sync_progress"),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${activeSyncProgress.directionLabel} (${activeSyncProgress.currentIndex}/${activeSyncProgress.totalItems})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = deepBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${formatDriveBytesShort(activeSyncProgress.completedBytes)} / ${formatDriveBytesShort(activeSyncProgress.totalBytes)}",
                                fontSize = 10.5.sp,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "${activeSyncProgress.currentItemTitle} (${formatDriveBytesShort(activeSyncProgress.currentItemSizeBytes)})",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = deepBlue,
                            trackColor = ink.copy(alpha = 0.14f)
                        )
                    }
                }
            }

            // 2. Hàng 2 nút bấm JSON viền nổi nằm ngay dưới nút đồng bộ file
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Nút JSON 1: Lưu JSON lên Drive
                NeoBrutalistPressBox(
                    onClick = onSaveJsonToDrive,
                    enabled = !isAnyDriveBusy,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = neoPaperSurfaceColor(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("google_drive_save_json_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        if (isSavingJson) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = deepBlue
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = "Lưu JSON lên Drive",
                                tint = deepBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (isSavingJson) "Đang lưu..." else "Lưu JSON lên Drive",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Nút JSON 2: Tải JSON từ Drive
                NeoBrutalistPressBox(
                    onClick = onLoadJsonFromDrive,
                    enabled = !isAnyDriveBusy,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = neoPaperSurfaceColor(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("google_drive_load_json_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        if (isLoadingJson) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = IosGreen
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = "Tải JSON từ Drive",
                                tint = IosGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (isLoadingJson) "Đang tải..." else "Tải JSON từ Drive",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Thông báo kết quả / lỗi hợp nhất cho Google Drive
            val noticeMessage = uiState.googleDriveNotice?.message?.takeIf { it.isNotBlank() }
                ?: uiState.syncStatusMessage?.takeIf { it.isNotBlank() }
            val noticeIsError = if (uiState.googleDriveNotice != null) {
                uiState.googleDriveNotice.isError
            } else {
                uiState.syncStatusIsError
            }
            AnimatedVisibility(visible = !noticeMessage.isNullOrBlank()) {
                if (!noticeMessage.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (noticeIsError) MaterialTheme.colorScheme.errorContainer
                                else IosGreen.copy(alpha = if (isDark) 0.22f else 0.14f)
                            )
                            .border(1.dp, ink.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("google_drive_sync_notice")
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (noticeIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (noticeIsError) MaterialTheme.colorScheme.error else IosGreen,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = noticeMessage,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = if (noticeIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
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
            .background(neoPaperSurfaceColor())
            .border(1.dp, neoInkBorderColor().copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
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
