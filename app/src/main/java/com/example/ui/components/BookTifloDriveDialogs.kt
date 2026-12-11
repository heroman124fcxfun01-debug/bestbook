package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookCollection
import com.example.sync.CloudProviderType
import com.example.sync.CloudSyncConstants
import com.example.sync.ConflictResolutionChoice
import com.example.sync.ReadingPositionConflict
import com.example.sync.RemoteCollectionPreview
import com.example.ui.CloudSyncUiState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thẻ điều khiển chính cho đồng bộ đám mây BookTiflo qua Google Drive (`drive.file`):
 * - Đăng nhập Google / hiển thị email / Đăng xuất (xóa token cục bộ)
 * - Chức năng 1: Nút "Đồng bộ vị trí đọc" + công tắc "Tự động đồng bộ vị trí đọc"
 * - Chức năng 2: Nút "Tải lên bộ sưu tập"
 * - Chức năng 3: Nút "Tải về bộ sưu tập"
 * - Thanh tiến trình từng sách + nút Hủy giữa chừng
 */
@Composable
fun BookTifloDriveCloudCard(
    uiState: CloudSyncUiState,
    onSignInGoogle: () -> Unit,
    onLogoutGoogle: () -> Unit,
    onSyncReadingPositions: () -> Unit,
    onToggleAutoSyncPosition: (Boolean) -> Unit,
    onOpenUploadCollections: () -> Unit,
    onOpenDownloadCollections: () -> Unit,
    onCancelCollectionTransfer: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val isTestingGoogle = uiState.isTestingProvider == CloudProviderType.GOOGLE_DRIVE
    val isTransferring = uiState.collectionTransferProgress != null
    val isAnyDriveBusy = isTestingGoogle || uiState.isPositionSyncBusy || isTransferring

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(neoPaperSurfaceColor())
            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(15.dp))
            .padding(14.dp)
            .testTag("booktiflo_google_drive_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header + Email + Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A73E8).copy(alpha = 0.16f))
                        .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cloud,
                        contentDescription = "Google Drive BOOK TIFLO",
                        tint = Color(0xFF1A73E8),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Đồng bộ Google Drive (BOOK TIFLO)",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (uiState.googleDriveConnected) {
                            uiState.googleDriveEmail ?: "Đã đăng nhập Google"
                        } else {
                            "Thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} • Quyền drive.file"
                        },
                        fontSize = 11.5.sp,
                        color = if (uiState.googleDriveConnected) IosBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("booktiflo_drive_email")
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
                            text = "Đã kết nối",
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
                    enabled = !isAnyDriveBusy,
                    height = 48.dp,
                    onClick = onSignInGoogle,
                    modifier = Modifier.testTag("booktiflo_drive_signin_button"),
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
                // CHỨC NĂNG 1: Đồng bộ vị trí đọc + Công tắc tự động đồng bộ
                IosPrimaryButton(
                    text = if (uiState.isPositionSyncBusy) "Đang đồng bộ vị trí đọc..." else "Đồng bộ vị trí đọc",
                    enabled = !isAnyDriveBusy,
                    height = 48.dp,
                    onClick = onSyncReadingPositions,
                    modifier = Modifier.testTag("booktiflo_sync_positions_button"),
                    leadingIcon = {
                        if (uiState.isPositionSyncBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Đồng bộ vị trí đọc",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(neoSecondaryPaperColor())
                        .border(1.dp, neoInkBorderColor().copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Tự động đồng bộ vị trí đọc",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Gom thay đổi khi lật trang & tự đồng bộ khi thoát sách",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LiquidDropletSwitch(
                        checked = uiState.autoSyncReadingPosition,
                        onCheckedChange = onToggleAutoSyncPosition,
                        accentColor = IosBlue,
                        modifier = Modifier.testTag("booktiflo_auto_sync_position_switch")
                    )
                }

                // CHỨC NĂNG 2 & 3: Tải lên bộ sưu tập / Tải về bộ sưu tập
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Ios3DSurfacePillButton(
                        text = "Tải lên bộ sưu tập",
                        enabled = !isAnyDriveBusy,
                        height = 48.dp,
                        recessed = true,
                        onClick = onOpenUploadCollections,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("booktiflo_upload_collections_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = "Tải lên bộ sưu tập",
                                tint = IosBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    )

                    Ios3DSurfacePillButton(
                        text = "Tải về bộ sưu tập",
                        enabled = !isAnyDriveBusy,
                        height = 48.dp,
                        recessed = true,
                        onClick = onOpenDownloadCollections,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("booktiflo_download_collections_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = "Tải về bộ sưu tập",
                                tint = IosGreen,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    )
                }

                // Tiến trình từng sách + Nút Hủy giữa chừng
                val progress = uiState.collectionTransferProgress
                AnimatedVisibility(visible = progress != null) {
                    if (progress != null) {
                        val fraction = (progress.currentBookIndex.toFloat() / progress.totalBooks.coerceAtLeast(1).toFloat())
                            .coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(IosBlue.copy(alpha = if (isDark) 0.20f else 0.10f))
                                .border(1.2.dp, IosBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                                .testTag("booktiflo_collection_transfer_progress"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (progress.isUpload) {
                                        "Đang tải lên [${progress.collectionName}] (${progress.currentBookIndex}/${progress.totalBooks})"
                                    } else {
                                        "Đang tải về [${progress.collectionName}] (${progress.currentBookIndex}/${progress.totalBooks})"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${(fraction * 100f).toInt()}%",
                                    fontSize = 11.sp,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IosBlue
                                )
                            }

                            Text(
                                text = progress.currentBookTitle,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = IosBlue,
                                trackColor = IosBlue.copy(alpha = 0.20f)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (progress.isUpload) {
                                        "Đã đẩy: ${progress.transferredCount} • Bỏ qua: ${progress.skippedCount}"
                                    } else {
                                        "Đã tải: ${progress.transferredCount} • Đã có: ${progress.skippedCount}"
                                    },
                                    fontSize = 10.5.sp,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    softWrap = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancelCollectionTransfer,
                                    modifier = Modifier.testTag("booktiflo_cancel_transfer_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cancel,
                                        contentDescription = "Hủy tiến trình",
                                        tint = IosRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.size(4.dp))
                                    Text("Hủy", color = IosRed, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // Nút Đăng xuất (xóa token cục bộ)
                Ios3DSurfacePillButton(
                    text = "Đăng xuất",
                    enabled = !isAnyDriveBusy,
                    height = 48.dp,
                    onClick = onLogoutGoogle,
                    modifier = Modifier.testTag("booktiflo_drive_logout_button"),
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

            // Thông báo tiếng Việt cho kết quả / lỗi
            val notice = uiState.bookTifloNotice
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
                            .testTag("booktiflo_drive_notice")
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
                                    .size(16.dp)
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

/**
 * Hộp thoại hỏi người dùng khi phát hiện xung đột vị trí đọc không chắc chắn giữa máy này và Google Drive.
 */
@Composable
fun ReadingPositionConflictDialog(
    conflicts: List<ReadingPositionConflict>,
    onConfirmChoices: (Map<String, ConflictResolutionChoice>) -> Unit,
    onDismiss: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    val selectedChoices = remember(conflicts) {
        mutableStateMapOf<String, ConflictResolutionChoice>().apply {
            conflicts.forEach { c ->
                put(
                    c.bookCode,
                    if (c.remoteUpdatedAtMillis > c.localUpdatedAtMillis) {
                        ConflictResolutionChoice.USE_REMOTE
                    } else {
                        ConflictResolutionChoice.KEEP_LOCAL
                    }
                )
            }
        }
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("reading_position_conflict_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = null,
                    tint = IosOrange,
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Xác nhận vị trí đọc",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Chọn vị trí muốn giữ cho các sách có tiến độ khác nhau giữa thiết bị này và Google Drive.",
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            conflicts.forEachIndexed { index, conflict ->
                if (index > 0) {
                    HorizontalDivider(color = neoInkBorderColor().copy(alpha = 0.2f))
                }
                val currentChoice = selectedChoices[conflict.bookCode] ?: ConflictResolutionChoice.KEEP_LOCAL
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = conflict.bookTitle,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val localTime = if (conflict.localUpdatedAtMillis > 0L) {
                        dateFmt.format(Date(conflict.localUpdatedAtMillis))
                    } else "Không rõ giờ"
                    val remoteTime = if (conflict.remoteUpdatedAtMillis > 0L) {
                        dateFmt.format(Date(conflict.remoteUpdatedAtMillis))
                    } else "Không rõ giờ"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ConflictChoiceChip(
                            title = "Trên máy",
                            subtitle = "Chương ${conflict.localChapterIndex + 1} • $localTime",
                            selected = currentChoice == ConflictResolutionChoice.KEEP_LOCAL,
                            onClick = { selectedChoices[conflict.bookCode] = ConflictResolutionChoice.KEEP_LOCAL },
                            modifier = Modifier.weight(1f)
                        )
                        ConflictChoiceChip(
                            title = "Trên Drive",
                            subtitle = "Chương ${conflict.remoteChapterIndex + 1} • $remoteTime",
                            selected = currentChoice == ConflictResolutionChoice.USE_REMOTE,
                            onClick = { selectedChoices[conflict.bookCode] = ConflictResolutionChoice.USE_REMOTE },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            IosPrimaryButton(
                text = "Áp dụng & đồng bộ ngay",
                height = 48.dp,
                onClick = { onConfirmChoices(selectedChoices.toMap()) },
                modifier = Modifier.testTag("confirm_position_conflicts_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdded,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Để sau", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConflictChoiceChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) IosBlue.copy(alpha = 0.16f) else neoSecondaryPaperColor())
            .border(
                width = if (selected) 1.6.dp else 1.dp,
                color = if (selected) IosBlue else neoInkBorderColor().copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) IosBlue else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            fontSize = 10.5.sp,
            fontFamily = JetBrainsMonoFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

/**
 * Hộp thoại chọn 1 bộ sưu tập hoặc tải lên toàn bộ các bộ sưu tập lên `BookTiflo/Bộ sưu tập`.
 */
@Composable
fun UploadCollectionsPickerDialog(
    collections: List<BookCollection>,
    onUploadSelected: (Set<String>) -> Unit,
    onUploadAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val selectedIds = remember(collections) {
        mutableStateMapOf<String, Boolean>().apply {
            collections.forEach { put(it.id, true) }
        }
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("upload_collections_picker_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CollectionsBookmark,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tải lên bộ sưu tập",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Đích: ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER}/${CloudSyncConstants.BOOKTIFLO_COLLECTIONS_FOLDER} (bỏ qua sách không đổi)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (collections.isEmpty()) {
                Text(
                    text = "Bạn chưa tạo bộ sưu tập nào trong Thư viện. Hãy tạo bộ sưu tập và thêm sách vào trước khi tải lên Drive.",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                collections.forEach { col ->
                    val checked = selectedIds[col.id] == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.dp, neoInkBorderColor().copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { selectedIds[col.id] = !checked }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selectedIds[col.id] = it }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = col.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${col.bookIds.size} quyển sách",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val chosenSet = selectedIds.filterValues { it }.keys
                IosPrimaryButton(
                    text = "Tải lên đã chọn (${chosenSet.size})",
                    enabled = chosenSet.isNotEmpty(),
                    height = 48.dp,
                    onClick = { onUploadSelected(chosenSet) },
                    modifier = Modifier.testTag("confirm_upload_selected_collections_button")
                )

                Ios3DSurfacePillButton(
                    text = "Tải lên tất cả bộ sưu tập (${collections.size})",
                    height = 48.dp,
                    recessed = true,
                    onClick = onUploadAll,
                    modifier = Modifier.testTag("confirm_upload_all_collections_button")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Hộp thoại liệt kê các bộ sưu tập trên `BookTiflo/Bộ sưu tập` của Google Drive để người dùng chủ động chọn tải về.
 */
@Composable
fun DownloadCollectionsPickerDialog(
    remoteCollections: List<RemoteCollectionPreview>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDownloadSelected: (List<RemoteCollectionPreview>) -> Unit,
    onDismiss: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    val selectedFolderIds = remember(remoteCollections) {
        mutableStateMapOf<String, Boolean>().apply {
            remoteCollections.forEach { put(it.folderId, false) }
        }
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("download_collections_picker_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    tint = IosGreen,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tải về bộ sưu tập từ Drive",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Chỉ tải .epub/.pdf/.txt ≤ 50 MB • Bỏ qua sách đã có trên máy",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.size(10.dp))
                    Text(
                        text = "Đang đọc danh sách bộ sưu tập trên Drive...",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (remoteCollections.isEmpty()) {
                Text(
                    text = "Chưa tìm thấy bộ sưu tập nào trong thư mục BookTiflo/Bộ sưu tập trên Google Drive.",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                remoteCollections.forEach { item ->
                    val checked = selectedFolderIds[item.folderId] == true
                    val timeLabel = if (item.updatedAtMillis > 0L) {
                        " • ${dateFmt.format(Date(item.updatedAtMillis))}"
                    } else ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.dp, neoInkBorderColor().copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { selectedFolderIds[item.folderId] = !checked }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selectedFolderIds[item.folderId] = it }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.bookCount} sách$timeLabel",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val selectedList = remoteCollections.filter { selectedFolderIds[it.folderId] == true }
                IosPrimaryButton(
                    text = "Tải về bộ sưu tập đã chọn (${selectedList.size})",
                    enabled = selectedList.isNotEmpty(),
                    height = 48.dp,
                    onClick = { onDownloadSelected(selectedList) },
                    modifier = Modifier.testTag("confirm_download_selected_collections_button")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onRefresh, enabled = !isLoading) {
                    Text("Làm mới", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
