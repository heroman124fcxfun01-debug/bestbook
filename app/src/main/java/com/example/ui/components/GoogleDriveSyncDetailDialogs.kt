package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sync.CloudSyncConstants
import com.example.sync.GoogleDriveJsonReport
import com.example.sync.GoogleDriveJsonReportType
import com.example.sync.GoogleDriveSyncItemDirection
import com.example.sync.GoogleDriveSyncPlan
import com.example.sync.GoogleDriveSyncPlanItem
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import java.util.Locale

/**
 * Hộp thoại báo cáo chi tiết sau khi Lưu JSON lên Drive hoặc Tải JSON từ Drive.
 * Hiển thị chính xác danh sách sách đã lưu / đã cập nhật tiến độ mới, hoặc báo rõ nếu không có gì thay đổi.
 */
@Composable
fun GoogleDriveJsonReportDialog(
    report: GoogleDriveJsonReport,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val accentColor = when {
        report.type == GoogleDriveJsonReportType.UPLOAD_JSON -> IosBlue
        report.hasChanges -> IosGreen
        else -> IosOrange
    }
    val headerIcon = when {
        report.type == GoogleDriveJsonReportType.UPLOAD_JSON -> Icons.Rounded.CloudUpload
        report.hasChanges -> Icons.Rounded.CloudDownload
        else -> Icons.Rounded.Info
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("google_drive_json_report_dialog"),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.3.dp, ink, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = report.title,
                        tint = accentColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = report.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (report.fileInfo.isNotBlank()) {
                        Text(
                            text = report.fileInfo,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Thông điệp tóm tắt chính
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (isDark) 0.20f else 0.12f))
                    .border(1.2.dp, ink.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(11.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (report.hasChanges) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(17.dp)
                    )
                    Text(
                        text = report.headline,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Danh sách chi tiết từng mục (có cuộn khi nhiều sách)
            if (report.sections.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    report.sections.forEach { section ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(neoSecondaryPaperColor())
                                .border(1.dp, ink.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = section.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentColor
                            )
                            section.items.forEach { itemLine ->
                                Text(
                                    text = "• $itemLine",
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (!report.footnote.isNullOrBlank()) {
                Text(
                    text = report.footnote,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            IosPrimaryButton(
                text = "Đã hiểu",
                height = 46.dp,
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("google_drive_json_report_close_button")
            )
        }
    }
}

/**
 * Hộp thoại tích chọn các mục cần đồng bộ Google Drive (tệp sách tải lên, tệp sách tải về,
 * và gói dữ liệu tiến độ JSON) kèm dung lượng (MB) chi tiết trước khi bắt đầu.
 */
@Composable
fun GoogleDriveSelectiveSyncDialog(
    plan: GoogleDriveSyncPlan,
    onConfirmSync: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val deepBlue = if (isDark) Color(0xFF1A56DB) else Color(0xFF1246A3)

    val selectableIds = remember(plan) { plan.selectableItems.map { it.id }.toSet() }
    var selectedIds by remember(plan) { mutableStateOf(selectableIds) }

    val selectedItems = remember(plan, selectedIds) {
        plan.items.filter { it.id in selectedIds && it.selectable }
    }
    val selectedTotalBytes = remember(selectedItems) {
        selectedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
    val allSelected = selectableIds.isNotEmpty() && selectedIds.size == selectableIds.size

    val uploadBooks = plan.uploadBookItems
    val downloadBooks = plan.downloadBookItems
    val uploadBytes = remember(uploadBooks) { uploadBooks.sumOf { it.sizeBytes.coerceAtLeast(0L) } }
    val downloadBytes = remember(downloadBooks) { downloadBooks.sumOf { it.sizeBytes.coerceAtLeast(0L) } }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("google_drive_selective_sync_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(deepBlue.copy(alpha = 0.16f))
                        .border(1.3.dp, ink, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = "Chọn mục đồng bộ Google Drive",
                        tint = deepBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chọn mục đồng bộ Drive",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Thư mục ${CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER} • Chọn tệp & xem dung lượng (MB)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Giải thích rõ đồng bộ file sách & dữ liệu gồm những gì
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(neoSecondaryPaperColor())
                    .border(1.dp, ink.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Đồng bộ file sách & dữ liệu bao gồm:",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• Tệp sách (.epub, .pdf) chưa có trên Drive → tải lên Drive\n" +
                            "• Tệp sách trên Drive chưa có trên máy → tải về thư viện máy\n" +
                            "• Dữ liệu tiến độ đọc, dấu trang & cài đặt (${CloudSyncConstants.PROGRESS_FILE_NAME})",
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Tóm tắt nhanh số lượng & MB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SyncPlanSummaryChip(
                    label = "Tải lên: ${uploadBooks.size} (${formatDriveBytesShort(uploadBytes)})",
                    accent = IosBlue,
                    modifier = Modifier.weight(1f)
                )
                SyncPlanSummaryChip(
                    label = "Tải về: ${downloadBooks.size} (${formatDriveBytesShort(downloadBytes)})",
                    accent = IosGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            if (uploadBooks.isEmpty() && downloadBooks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(IosGreen.copy(alpha = if (isDark) 0.18f else 0.12f))
                        .border(1.dp, ink.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Tất cả tệp sách trên máy và Drive đã khớp (${plan.alreadySyncedBooksCount} sách đã có sẵn 2 bên). Chỉ còn mục dữ liệu tiến độ bên dưới.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else if (plan.alreadySyncedBooksCount > 0) {
                Text(
                    text = "Đã khớp sẵn ${plan.alreadySyncedBooksCount} tệp sách (không cần truyền lại).",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // Hàng Chọn tất cả / Bỏ chọn + Tổng MB đã chọn
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(neoSecondaryPaperColor())
                    .border(1.dp, ink.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable(enabled = selectableIds.isNotEmpty()) {
                        selectedIds = if (allSelected) emptySet() else selectableIds
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("google_drive_select_all_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = allSelected,
                    onCheckedChange = { checked ->
                        selectedIds = if (checked) selectableIds else emptySet()
                    },
                    colors = CheckboxDefaults.colors(checkedColor = deepBlue)
                )
                Text(
                    text = if (allSelected) "Bỏ chọn tất cả" else "Chọn tất cả",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${selectedItems.size} mục • ${formatDriveBytesShort(selectedTotalBytes)}",
                    fontSize = 11.5.sp,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    color = deepBlue,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }

            // Danh sách các mục có thể tích chọn
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                plan.items.forEach { item ->
                    val checked = item.id in selectedIds && item.selectable
                    SyncPlanSelectableRow(
                        item = item,
                        checked = checked,
                        accentBlue = deepBlue,
                        onToggle = {
                            if (!item.selectable) return@SyncPlanSelectableRow
                            selectedIds = if (checked) {
                                selectedIds - item.id
                            } else {
                                selectedIds + item.id
                            }
                        }
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = ink.copy(alpha = 0.15f))

            // Nút hành động: Đóng + Bắt đầu đồng bộ
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Ios3DSurfacePillButton(
                    text = "Huỷ",
                    height = 46.dp,
                    recessed = true,
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(0.38f)
                        .testTag("google_drive_plan_cancel_button")
                )
                IosPrimaryButton(
                    text = if (selectedItems.isEmpty()) {
                        "Chọn mục"
                    } else {
                        "Đồng bộ (${selectedItems.size} • ${formatDriveBytesShort(selectedTotalBytes)})"
                    },
                    enabled = selectedItems.isNotEmpty(),
                    height = 46.dp,
                    onClick = { onConfirmSync(selectedIds) },
                    modifier = Modifier
                        .weight(0.62f)
                        .testTag("google_drive_plan_confirm_button")
                )
            }
        }
    }
}

@Composable
private fun SyncPlanSummaryChip(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = if (isDark) 0.20f else 0.12f))
            .border(1.dp, neoInkBorderColor().copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SyncPlanSelectableRow(
    item: GoogleDriveSyncPlanItem,
    checked: Boolean,
    accentBlue: Color,
    onToggle: () -> Unit
) {
    val ink = neoInkBorderColor()
    val (badgeText, badgeColor, dirIcon) = when (item.direction) {
        GoogleDriveSyncItemDirection.UPLOAD_BOOK -> Triple("Tải lên", IosBlue, Icons.Rounded.CloudUpload)
        GoogleDriveSyncItemDirection.DOWNLOAD_BOOK -> Triple("Tải về", IosGreen, Icons.Rounded.CloudDownload)
        GoogleDriveSyncItemDirection.SYNC_DATA_JSON -> Triple("Dữ liệu JSON", IosOrange, Icons.Rounded.Description)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (checked) accentBlue.copy(alpha = 0.08f) else neoPaperSurfaceColor()
            )
            .border(
                width = if (checked) 1.25.dp else 1.dp,
                color = if (checked) accentBlue.copy(alpha = 0.7f) else ink.copy(alpha = 0.35f),
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(enabled = item.selectable, onClick = onToggle)
            .padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
            .testTag("google_drive_plan_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Checkbox(
            checked = checked,
            enabled = item.selectable,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = accentBlue)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (item.selectable) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = dirIcon,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeColor
                )
                Text(
                    text = "•",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatDriveBytesShort(item.sizeBytes),
                    fontSize = 10.5.sp,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!item.warningNote.isNullOrBlank()) {
                Text(
                    text = item.warningNote,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = IosRed
                )
            }
        }
    }
}

fun formatDriveBytesShort(bytes: Long): String {
    if (bytes <= 0L) return "< 1 KB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) {
        String.format(Locale.US, "%.2f MB", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, "%.0f KB", kb)
    }
}
