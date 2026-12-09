package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.ExternalAudiobookPlaybackState
import com.example.data.BookReadingStatus
import com.example.data.ExternalAudiobookItem
import com.example.data.LibraryBook
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.LibraryCoralRed
import com.example.ui.theme.LibraryCoralSoft
import com.example.ui.theme.LibraryCoralText
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * External Audiobooks ("Sách nói") tab inside Book Library.
 * - Renders each audiobook with a real book cover (default styled cover or custom/template cover)
 *   instead of an MP3 icon.
 * - Full 3-dot overflow menu matching books (Play/Pause, Edit Cover/Title/Author/Genre/Status,
 *   Reset to start, Export audio file, Two-tap Delete).
 * - Playing an audiobook uses the shared Floating Vinyl Audio Disc next to the bottom dock
 *   instead of a bulky inline square popup.
 */
@Composable
fun LibraryAudiobooksSection(
    audiobooks: List<ExternalAudiobookItem>,
    searchQuery: String,
    isImporting: Boolean,
    playbackState: ExternalAudiobookPlaybackState,
    pickedEditCoverUri: Uri? = null,
    onPickEditCoverFromGallery: () -> Unit = {},
    onClearPickedEditCoverUri: () -> Unit = {},
    onImportAudiobooksClick: () -> Unit,
    onPlayOrToggle: (ExternalAudiobookItem) -> Unit,
    onSaveAudiobookEdit: (
        id: String,
        title: String,
        author: String,
        genre: String,
        template: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int?,
        readingStatus: BookReadingStatus
    ) -> Unit,
    onResetAudiobookProgress: (String) -> Unit = {},
    onExportAudiobook: (ExternalAudiobookItem) -> Unit = {},
    onDeleteAudiobook: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    var editingAudiobook by remember { mutableStateOf<ExternalAudiobookItem?>(null) }

    val filteredItems = remember(audiobooks, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) audiobooks
        else audiobooks.filter {
            it.title.lowercase(Locale.ROOT).contains(q) ||
                it.author.lowercase(Locale.ROOT).contains(q) ||
                it.genre.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_audiobooks_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top action row: "+ Thêm sách nói" button + count badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NeoBrutalistPressBox(
                onClick = { if (!isImporting) onImportAudiobooksClick() },
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.8.dp,
                containerColor = IosOrange,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier.testTag("import_audiobooks_pill_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = NeoInkLight
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = NeoInkLight,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (isImporting) "Đang thêm..." else "Thêm sách nói",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoInkLight,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Text(
                text = "${audiobooks.size} sách nói",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!playbackState.errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = IosRed.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = playbackState.errorMessage,
                    fontSize = 11.sp,
                    color = IosRed,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 94.dp),
                contentAlignment = Alignment.Center
            ) {
                NeoPaperStackContainer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 14.dp,
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "Không tìm thấy sách nói phù hợp" else "Chưa có sách nói nào",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Nhập các tệp âm thanh sách nói (MP3, M4A, M4B, WAV, OGG...) từ nguồn ngoài để nghe trực tiếp ngoại tuyến ngay trong ứng dụng.",
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        NeoBrutalistPressBox(
                            onClick = onImportAudiobooksClick,
                            isPill = true,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.8.dp,
                            containerColor = IosBlue,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(
                                text = "+ Chọn tệp sách nói",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        } else {
            val cardShape = RoundedCornerShape(14.dp)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("library_audiobooks_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 98.dp)
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    val isCurrent = playbackState.activeId == item.id
                    val isThisPlaying = isCurrent && playbackState.isPlaying
                    val displayPos = if (isCurrent) playbackState.positionMs else item.positionMs
                    val displayDur = (if (isCurrent) playbackState.durationMs else item.durationMs).coerceAtLeast(1L)
                    val pct = if (item.durationMs > 0L || isCurrent) {
                        ((displayPos.toFloat() / displayDur.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                    } else 0
                    val progressFraction = (pct / 100f).coerceIn(0f, 1f)
                    val audioExt = remember(item.filePath) {
                        File(item.filePath).extension.uppercase(Locale.ROOT).ifBlank { "MP3" }
                    }
                    var menuOpen by remember(item.id) { mutableStateOf(false) }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 3.dp, bottom = 3.dp)
                            .neoHardOffsetShadow(
                                shadowColor = hardShadow,
                                offsetX = 2.5.dp,
                                offsetY = 2.5.dp,
                                cornerRadius = 14.dp
                            )
                            .clip(cardShape)
                            .background(
                                if (isCurrent) {
                                    if (isDark) Color(0xFF232732) else Color(0xFFFFF8EC)
                                } else {
                                    neoPaperSurfaceColor()
                                }
                            )
                            .border(
                                width = if (isCurrent) 1.8.dp else 1.4.dp,
                                color = if (isCurrent) LibraryCoralRed else inkBorder,
                                shape = cardShape
                            )
                            .clickable { onPlayOrToggle(item) }
                            .testTag("audiobook_item_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Bìa sách mặc định (hoặc ảnh bìa đã chỉnh) thay vì icon MP3
                            Box(
                                modifier = Modifier.size(width = 50.dp, height = 72.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LibraryBookCoverThumbnail(
                                    title = item.title,
                                    coverPath = item.coverPath,
                                    width = 50.dp,
                                    height = 72.dp,
                                    cornerRadius = 8.dp
                                )
                                if (isThisPlaying) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 3.dp, bottom = 4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xD9121216))
                                            .padding(horizontal = 4.dp, vertical = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AnimatedAudioPlayingBars(
                                            color = IosOrange,
                                            maxHeight = 10.dp,
                                            barWidth = 2.dp
                                        )
                                    }
                                }
                                if (item.readingStatus == BookReadingStatus.COMPLETED) {
                                    BookCompletedCheckBadge(
                                        size = 17.dp,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 3.dp, end = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.5.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(item.author.ifBlank { "Sách nói ngoại tuyến" })
                                        if (displayDur > 1000L) {
                                            append(" • ")
                                            append(formatAudioDurationMs(displayDur))
                                        }
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E7EB))
                                    ) {
                                        if (progressFraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(progressFraction.coerceAtLeast(0.05f))
                                                    .clip(RoundedCornerShape(50))
                                                    .background(LibraryCoralRed)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "$pct%",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = LibraryCoralSoft
                                    ) {
                                        Text(
                                            text = item.genre.ifBlank { "Sách nói" },
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = LibraryCoralText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { menuOpen = true }
                                        .testTag("audiobook_menu_${item.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Tùy chọn sách nói",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Neo3DDropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    containerColor = neoPaperSurfaceColor(),
                                    unfoldVertically = true
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isThisPlaying) "Tạm dừng" else "Phát sách nói",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = LibraryCoralRed,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onPlayOrToggle(item)
                                        }
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 1.dp,
                                        color = inkBorder.copy(alpha = 0.16f)
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Sửa (Bìa, tên, tác giả, loại)",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = null,
                                                tint = IosOrange,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onClearPickedEditCoverUri()
                                            editingAudiobook = item
                                        }
                                    )
                                    if (displayPos > 0L) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            thickness = 1.dp,
                                            color = inkBorder.copy(alpha = 0.16f)
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Nghe lại từ đầu",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Replay,
                                                    contentDescription = null,
                                                    tint = IosBlue,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                onResetAudiobookProgress(item.id)
                                            }
                                        )
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 1.dp,
                                        color = inkBorder.copy(alpha = 0.16f)
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Xuất sách nói ($audioExt)",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.FileUpload,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onExportAudiobook(item)
                                        }
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 1.dp,
                                        color = inkBorder.copy(alpha = 0.16f)
                                    )
                                    TwoTapDeleteMenuItem(
                                        label = "Xóa sách nói",
                                        armedLabel = "Bấm lần nữa để xóa",
                                        menuExpanded = menuOpen,
                                        onConfirmedDelete = {
                                            menuOpen = false
                                            onDeleteAudiobook(item.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Hộp thoại sửa đầy đủ (chỉnh bìa, mẫu bìa 3D, đặt tên, tác giả, thể loại, trạng thái đọc/nghe) giống hệt sách thường
    val targetEdit = editingAudiobook
    if (targetEdit != null) {
        val adapterBook = remember(targetEdit) {
            LibraryBook(
                id = targetEdit.id,
                title = targetEdit.title,
                author = targetEdit.author,
                genre = targetEdit.genre,
                sourceType = File(targetEdit.filePath).extension.uppercase(Locale.ROOT).ifBlank { "MP3" },
                coverPath = targetEdit.coverPath,
                chapterCount = 1,
                addedAtMillis = targetEdit.addedAtMillis,
                lastOpenedAtMillis = targetEdit.addedAtMillis,
                readingStatus = targetEdit.readingStatus
            )
        }
        EditLibraryBookDialog(
            book = adapterBook,
            pickedCoverUri = pickedEditCoverUri,
            onPickCoverFromGallery = onPickEditCoverFromGallery,
            onClearPickedCoverUri = onClearPickedEditCoverUri,
            onSave = { newTitle, newAuthor, newGenre, selectedTemplate, customCoverUri, coverAccentColor, readingStatus ->
                onSaveAudiobookEdit(
                    targetEdit.id,
                    newTitle,
                    newAuthor,
                    newGenre,
                    selectedTemplate,
                    customCoverUri,
                    coverAccentColor,
                    readingStatus
                )
                onClearPickedEditCoverUri()
                editingAudiobook = null
            },
            onDismiss = {
                onClearPickedEditCoverUri()
                editingAudiobook = null
            }
        )
    }
}

/**
 * Bottom sheet điều khiển phát sách nói khi người dùng chạm vào đĩa than đang quay ở góc phải dưới cùng.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalAudiobookVinylControlSheet(
    playbackState: ExternalAudiobookPlaybackState,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onStopAndClose: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val inkBorder = neoInkBorderColor()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dur = playbackState.durationMs.coerceAtLeast(1L)
    val progressFrac = (playbackState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = neoPaperSurfaceColor(),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .testTag("external_audiobook_vinyl_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Đang phát sách nói",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(IosRed.copy(alpha = 0.14f))
                        .border(1.2.dp, IosRed.copy(alpha = 0.7f), CircleShape)
                        .clickable {
                            onStopAndClose()
                            onDismiss()
                        }
                        .testTag("audiobook_sheet_stop_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dừng và tắt sách nói",
                        tint = IosRed,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Đĩa than lớn quay cùng ảnh bìa sách nói
            FloatingVinylAudioDisc(
                isPlaying = playbackState.isPlaying,
                title = playbackState.title.ifBlank { "Sách nói" },
                coverPath = playbackState.coverPath,
                discSize = 108.dp,
                onClick = onTogglePlayPause
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = playbackState.title.ifBlank { "Đang phát sách nói" },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (playbackState.author.isNotBlank()) {
                    Text(
                        text = playbackState.author,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Thanh tiến độ & thời lượng
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isDark) Color(0xFF2D333F) else Color(0xFFE7DFD0))
                        .border(0.8.dp, inkBorder.copy(alpha = 0.35f), RoundedCornerShape(50))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFrac.coerceAtLeast(0.02f))
                            .clip(RoundedCornerShape(50))
                            .background(LibraryCoralRed)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatAudioDurationMs(playbackState.positionMs),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatAudioDurationMs(playbackState.durationMs),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Nút tua -15s / Phát-Tạm dừng / +15s & nút tăng giảm tốc độ
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Ios3DCircleIconButton(
                        onClick = { onSeekBy(-15_000L) },
                        size = 40.dp,
                        modifier = Modifier.testTag("audiobook_sheet_rewind_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Lùi 15 giây",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Ios3DCircleIconButton(
                        onClick = onTogglePlayPause,
                        size = 48.dp,
                        highlighted = true,
                        highlightBg = LibraryCoralRed,
                        modifier = Modifier.testTag("audiobook_sheet_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "Tạm dừng" else "Phát tiếp",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Ios3DCircleIconButton(
                        onClick = { onSeekBy(15_000L) },
                        size = 40.dp,
                        modifier = Modifier.testTag("audiobook_sheet_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Tua tới 15 giây",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Tốc độ phát: 2 nút giảm/tăng 2 bên, số ở giữa
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, inkBorder, RoundedCornerShape(9.dp))
                            .clickable {
                                onSetSpeed(((playbackState.speed - 0.1f) * 10f).roundToInt() / 10f)
                            }
                            .testTag("audiobook_sheet_speed_minus"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("−", fontSize = 15.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        text = String.format(Locale.US, "%.1fx", playbackState.speed),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 3.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, inkBorder, RoundedCornerShape(9.dp))
                            .clickable {
                                onSetSpeed(((playbackState.speed + 0.1f) * 10f).roundToInt() / 10f)
                            }
                            .testTag("audiobook_sheet_speed_plus"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", fontSize = 15.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

private fun formatAudioDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
