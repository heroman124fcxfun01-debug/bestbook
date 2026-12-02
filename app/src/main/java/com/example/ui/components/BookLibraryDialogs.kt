package com.example.ui.components

import android.graphics.BitmapFactory
import com.example.BuildConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookCollection
import com.example.data.LibraryBook
import com.example.ui.LibraryImportFlowState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosDarkBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosGreenSoft
import com.example.ui.theme.IosHairline
import com.example.ui.theme.IosRed
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reusable minimalist Book Cover thumbnail with asynchronous off-UI-thread decoding
 * and clean gradient typography fallback when a book has no embedded cover artwork.
 */
@Composable
fun LibraryBookCoverThumbnail(
    title: String,
    coverPath: String?,
    width: Dp = 50.dp,
    height: Dp = 72.dp,
    cornerRadius: Dp = 8.dp
) {
    var bitmap by remember(coverPath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(coverPath) {
        bitmap = if (!coverPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(coverPath)
                    if (file.exists()) {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    } else {
                        null
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    val coverShape = RoundedCornerShape(cornerRadius)
    val initial = remember(title) {
        title.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "S"
    }
    val gradientColors = remember(title) {
        val palettes = listOf(
            listOf(Color(0xFF4F7DF3), Color(0xFF2B56C5)),
            listOf(Color(0xFFE07A5F), Color(0xFFB8543B)),
            listOf(Color(0xFF3E9C7B), Color(0xFF257157)),
            listOf(Color(0xFF8368CC), Color(0xFF5C43A4)),
            listOf(Color(0xFF5E6E82), Color(0xFF3C4959))
        )
        palettes[(title.hashCode().and(0x7fffffff)) % palettes.size]
    }

    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    Box(
        modifier = Modifier
            .padding(end = 2.dp, bottom = 2.dp)
            .size(width = width, height = height)
            .neoHardOffsetShadow(
                cornerRadius = cornerRadius,
                offsetX = 2.dp,
                offsetY = 2.dp,
                shadowColor = hardShadow
            )
            .clip(coverShape)
            .background(Brush.verticalGradient(gradientColors))
            .border(1.5.dp, inkBorder, coverShape),
        contentAlignment = Alignment.Center
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "Bìa sách $title",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initial,
                fontSize = if (width >= 40.dp) 18.sp else 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LibraryInfoStatsDialog(
    books: List<LibraryBook>,
    collectionsCount: Int,
    onOpenReaderSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accentBlue = if (isDark) IosDarkBlue else IosBlue
    val epubCount = remember(books) { books.count { it.sourceType.equals("EPUB", ignoreCase = true) } }
    val pdfCount = remember(books) { books.count { it.sourceType.equals("PDF", ignoreCase = true) } }
    val totalChapters = remember(books) { books.sumOf { it.chapterCount } }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accentBlue.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = "Thông tin Thư viện sách",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "BookTiflo — Phiên bản ${BuildConfig.VERSION_NAME} · Ngoại tuyến 100%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val statsShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
                    .clip(statsShape)
                    .background(neoSecondaryPaperColor())
                    .border(1.5.dp, neoInkBorderColor(), statsShape)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val comicCount = books.count { it.isComic }
                    val otherTextCount = (books.size - epubCount - pdfCount - comicCount).coerceAtLeast(0)
                    LibraryStatRow("Tổng số sách", "${books.size} cuốn")
                    LibraryStatRow(
                        "Định dạng sách chữ",
                        buildString {
                            append("$epubCount EPUB · $pdfCount PDF")
                            if (otherTextCount > 0) append(" · $otherTextCount khác")
                        }
                    )
                    if (comicCount > 0) {
                        LibraryStatRow("Truyện tranh (CBZ/CBR)", "$comicCount bộ")
                    }
                    LibraryStatRow("Tổng số chương / trang", "$totalChapters mục")
                    LibraryStatRow("Bộ sưu tập", "$collectionsCount bộ")
                }
            }

            Ios3DSurfacePillButton(
                text = "Cài đặt chung trình đọc & nghe",
                height = 42.dp,
                onClick = {
                    onDismiss()
                    onOpenReaderSettings()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            IosPrimaryButton(
                text = "Đóng",
                height = 40.dp,
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun LibraryStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun CreateCollectionDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    val isDark = LocalIsDarkTheme.current

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tạo bộ sưu tập mới",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(neoSecondaryPaperColor())
                    .border(
                        width = 1.5.dp,
                        color = neoInkBorderColor(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (name.isEmpty()) {
                    Text(
                        text = "Ví dụ: Tiểu thuyết yêu thích, Kinh tế…",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection_name_input")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Hủy", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.width(104.dp)) {
                    IosPrimaryButton(
                        text = "Tạo",
                        height = 36.dp,
                        enabled = name.trim().isNotEmpty(),
                        onClick = { onConfirm(name.trim()) },
                        modifier = Modifier.testTag("confirm_create_collection_button")
                    )
                }
            }
        }
    }
}

@Composable
fun AddBooksToCollectionDialog(
    collection: BookCollection,
    allBooks: List<LibraryBook>,
    onSaveSelection: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember(collection.id) { mutableStateOf(collection.bookIds.toSet()) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Thêm sách vào \"${collection.name}\"",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (allBooks.isEmpty()) {
                Text(
                    text = "Chưa có sách nào trong thư viện để thêm.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                ) {
                    itemsIndexed(allBooks, key = { _, b -> b.id }) { idx, book ->
                        val checked = book.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - book.id
                                    } else {
                                        selectedIds + book.id
                                    }
                                }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds = if (isChecked) {
                                        selectedIds + book.id
                                    } else {
                                        selectedIds - book.id
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                            )
                            LibraryBookCoverThumbnail(
                                title = book.title,
                                coverPath = book.coverPath,
                                width = 22.dp,
                                height = 32.dp,
                                cornerRadius = 4.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = book.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (idx < allBooks.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.width(104.dp)) {
                    IosPrimaryButton(
                        text = "Xong",
                        height = 36.dp,
                        onClick = { onSaveSelection(selectedIds) }
                    )
                }
            }
        }
    }
}

@Composable
fun PickCollectionForBookDialog(
    titleLabel: String,
    existingBookIds: Set<String>,
    collections: List<BookCollection>,
    onSelectCollection: (BookCollection) -> Unit,
    onCreateNewClick: () -> Unit,
    onDismiss: () -> Unit
) {
    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Thêm vào bộ sưu tập",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = titleLabel,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (collections.isEmpty()) {
                Text(
                    text = "Bạn chưa có bộ sưu tập nào.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    itemsIndexed(collections, key = { _, c -> c.id }) { idx, col ->
                        val allAlreadyIn = existingBookIds.isNotEmpty() && existingBookIds.all { it in col.bookIds }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clickable { onSelectCollection(col) }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = col.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (allAlreadyIn) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Đã có",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        if (idx < collections.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onCreateNewClick) {
                    Text("+ Bộ sưu tập mới", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Neo-3D Floating Dialog sequence for Unified 1-Layer Book Library Import:
 * 1. ScanningInProgress: Live auto-scan progress bar (0%..100%) + "Hủy quét"
 * 2. ScanCompletedChoice / BatchCompletedChoice: Green checkmark + "Lưu lại" | "Xong"
 * 3. SaveModeSelection / BatchSaveModeSelection: "Lưu in đè tệp cũ" | "Lưu mới" + "Quay lại"
 * 4. SavingAndImporting: Spinning progress while writing SAF storage & syncing 100% into Library
 * 5. Error: Friendly message + "Lưu mới" recovery option when original file is read-only
 */
@Composable
fun LibraryImportFlowDialogs(
    flowState: LibraryImportFlowState,
    onChooseScanClean: () -> Unit = {},
    onChooseSkipScan: () -> Unit = {},
    onChooseKeepOriginal: () -> Unit = {},
    onChooseConvertToEpub: () -> Unit = {},
    onCancelScan: () -> Unit,
    onFinishScanDone: () -> Unit,
    onOpenSaveMode: () -> Unit,
    onBackToCompleted: () -> Unit,
    onSaveOverwriteOriginal: () -> Unit,
    onSaveNewCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accentBlue = if (isDark) IosDarkBlue else IosBlue

    when (flowState) {
        is LibraryImportFlowState.Idle -> Unit

        is LibraryImportFlowState.TextBookScanChoice -> {
            val items = flowState.items
            val titleLabel = if (items.size == 1) {
                items.first().source.displayName
            } else {
                "${items.size} tệp sách chữ đã chọn"
            }
            val formatsBadge = items
                .map { it.source.fileType.label }
                .distinct()
                .joinToString(" · ")

            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(accentBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Chọn cách nhập sách",
                            tint = accentBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Text(
                        text = "Nhập sách vào Thư viện",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "$titleLabel ($formatsBadge)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    if (flowState.importedComicCount > 0) {
                        Text(
                            text = "Đã nạp thẳng ${flowState.importedComicCount} truyện tranh vào trình đọc ảnh.",
                            fontSize = 11.5.sp,
                            color = IosGreen,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    Text(
                        text = "Chọn \"Quét làm sạch\" để sửa lỗi tách chữ, chính tả và dọn rác, hoặc \"Không quét\" để nhập nhanh.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    IosPrimaryButton(
                        text = "Quét làm sạch",
                        height = 48.dp,
                        onClick = onChooseScanClean,
                        modifier = Modifier.testTag("library_import_scan_clean_button")
                    )

                    Ios3DSurfacePillButton(
                        text = "Không quét",
                        height = 48.dp,
                        onClick = onChooseSkipScan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_import_skip_scan_button")
                    )

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_import_choice_cancel_button")
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is LibraryImportFlowState.NonEpubFormatChoice -> {
            val items = flowState.items
            val nonEpubLabels = items
                .filter { !it.source.fileType.isNativeEpub }
                .map { it.source.fileType.label }
                .distinct()
                .joinToString(", ")
            val hasPdf = items.any { it.source.fileType == com.example.pipeline.InputFileType.PDF }
            val titleLabel = if (items.size == 1) {
                items.first().source.displayName
            } else {
                "${items.size} tệp ($nonEpubLabels)"
            }

            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Chọn định dạng khi nhập",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = titleLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = if (hasPdf) {
                            "Giữ nguyên định dạng gốc (giữ nguyên trang gốc đối với PDF) hoặc chuyển sang EPUB tiêu chuẩn không qua bộ lọc sửa chữ."
                        } else {
                            "Giữ nguyên định dạng gốc ($nonEpubLabels) để đọc trực tiếp hoặc chuyển sang EPUB tiêu chuẩn không qua bộ lọc sửa chữ."
                        },
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    IosPrimaryButton(
                        text = "Giữ nguyên file đọc",
                        height = 48.dp,
                        onClick = onChooseKeepOriginal,
                        modifier = Modifier.testTag("library_import_keep_original_button")
                    )

                    Ios3DSurfacePillButton(
                        text = "Chuyển thành EPUB",
                        height = 48.dp,
                        onClick = onChooseConvertToEpub,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_import_convert_epub_button")
                    )

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_import_format_cancel_button")
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is LibraryImportFlowState.ScanningInProgress -> {
            val isBatch = flowState.totalCount > 1
            val overallProgress = if (isBatch) {
                ((flowState.currentIndex.toFloat() + flowState.progressFraction) /
                    flowState.totalCount.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            } else {
                flowState.progressFraction.coerceIn(0f, 1f)
            }
            val displayPercent = (overallProgress * 100f).toInt().coerceIn(0, 100)
            val headerTitle = when {
                flowState.isFormatConversionOnly && isBatch ->
                    "Đang chuyển sang EPUB ${flowState.currentIndex + 1}/${flowState.totalCount}"
                flowState.isFormatConversionOnly ->
                    "Đang chuyển đổi sang EPUB…"
                isBatch ->
                    "Đang tự động quét sách ${flowState.currentIndex + 1}/${flowState.totalCount}"
                else ->
                    "Đang tự động quét & làm sạch…"
            }

            IosFloatingDialog(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("library_auto_clean_spinner"),
                        strokeWidth = 3.2.dp,
                        color = accentBlue
                    )

                    Text(
                        text = headerTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = flowState.bookName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    LinearProgressIndicator(
                        progress = { overallProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = accentBlue,
                        trackColor = accentBlue.copy(alpha = 0.16f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = flowState.statusDetail,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$displayPercent%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentBlue
                        )
                    }

                    TextButton(
                        onClick = onCancelScan,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_cancel_auto_clean_button")
                    ) {
                        Text(
                            text = if (flowState.isFormatConversionOnly) "Hủy" else "Hủy quét",
                            fontSize = 13.sp,
                            color = IosRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        is LibraryImportFlowState.ScanCompletedChoice -> {
            val item = flowState.stagedItem
            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (isDark) IosGreen.copy(alpha = 0.18f) else IosGreenSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Quét hoàn tất",
                            tint = IosGreen,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Text(
                        text = "Quét & làm sạch hoàn tất!",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = item.workspace.bookTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = item.statsSummary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Chọn \"Xong\" để thêm thẳng vào Thư viện, hoặc \"Lưu lại\" để xuất tệp sạch ra bộ nhớ máy rồi đồng bộ.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Ios3DSurfacePillButton(
                            text = "Lưu lại",
                            height = 48.dp,
                            onClick = onOpenSaveMode,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("library_scan_save_button")
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            IosPrimaryButton(
                                text = "Xong",
                                height = 48.dp,
                                onClick = onFinishScanDone,
                                modifier = Modifier.testTag("library_scan_done_button")
                            )
                        }
                    }
                }
            }
        }

        is LibraryImportFlowState.BatchCompletedChoice -> {
            val cleanedCount = flowState.stagedItems.size
            val summaryText = buildString {
                append("Đã quét sạch $cleanedCount/${flowState.totalCount} cuốn sách")
                if (flowState.totalFixes > 0) {
                    append(" · Tự động sửa ${flowState.totalFixes} lỗi")
                }
                if (flowState.failedCount > 0) {
                    append(" · ${flowState.failedCount} tệp lỗi")
                }
            }

            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (isDark) IosGreen.copy(alpha = 0.18f) else IosGreenSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Quét hoàn tất",
                            tint = IosGreen,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Text(
                        text = if (flowState.wasCancelled) {
                            "Đã dừng quét hàng loạt"
                        } else {
                            "Quét & làm sạch hoàn tất!"
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = summaryText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Chọn \"Xong\" để thêm thẳng vào Thư viện, hoặc \"Lưu lại\" để lưu tệp sạch ra bộ nhớ điện thoại rồi đồng bộ.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Ios3DSurfacePillButton(
                            text = "Lưu lại",
                            height = 48.dp,
                            onClick = onOpenSaveMode,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("library_scan_save_button")
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            IosPrimaryButton(
                                text = "Xong",
                                height = 48.dp,
                                onClick = onFinishScanDone,
                                modifier = Modifier.testTag("library_scan_done_button")
                            )
                        }
                    }
                }
            }
        }

        is LibraryImportFlowState.SaveModeSelection,
        is LibraryImportFlowState.BatchSaveModeSelection -> {
            val subtitleText = if (flowState is LibraryImportFlowState.SaveModeSelection) {
                flowState.stagedItem.source.displayName
            } else {
                "${(flowState as LibraryImportFlowState.BatchSaveModeSelection).stagedItems.size} cuốn sách đã làm sạch"
            }

            IosFloatingDialog(onDismissRequest = onBackToCompleted) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(accentBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Chọn cách lưu tệp",
                            tint = accentBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Text(
                        text = "Chọn cách lưu tệp sạch",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = subtitleText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Sau khi lưu ra bộ nhớ điện thoại, ứng dụng sẽ tự động nhập chính tệp vừa lưu vào Thư viện để đồng bộ 100%.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    IosPrimaryButton(
                        text = "Lưu in đè tệp cũ",
                        height = 48.dp,
                        onClick = onSaveOverwriteOriginal,
                        modifier = Modifier.testTag("library_save_overwrite_button")
                    )

                    Ios3DSurfacePillButton(
                        text = "Lưu mới",
                        height = 48.dp,
                        onClick = onSaveNewCopy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_save_new_button")
                    )

                    TextButton(
                        onClick = onBackToCompleted,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_save_mode_back_button")
                    ) {
                        Text(
                            text = "Quay lại",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is LibraryImportFlowState.SavingAndImporting -> {
            IosFloatingDialog(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("library_saving_spinner"),
                        strokeWidth = 3.2.dp,
                        color = accentBlue
                    )
                    Text(
                        text = flowState.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = flowState.statusDetail,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        is LibraryImportFlowState.Error -> {
            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (flowState.canFallbackToSaveNew) {
                            "Không thể ghi đè tệp gốc"
                        } else {
                            "Không thể xử lý tệp"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = IosRed,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = flowState.message,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (flowState.canFallbackToSaveNew) {
                        Spacer(modifier = Modifier.height(2.dp))
                        IosPrimaryButton(
                            text = "Lưu mới",
                            height = 48.dp,
                            onClick = onSaveNewCopy,
                            modifier = Modifier.testTag("library_error_fallback_save_new_button")
                        )
                        Ios3DSurfacePillButton(
                            text = "Đóng",
                            height = 48.dp,
                            recessed = true,
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_error_dismiss_button")
                        )
                    } else {
                        IosPrimaryButton(
                            text = "Đóng",
                            height = 48.dp,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("library_error_dismiss_button")
                        )
                    }
                }
            }
        }
    }
}
