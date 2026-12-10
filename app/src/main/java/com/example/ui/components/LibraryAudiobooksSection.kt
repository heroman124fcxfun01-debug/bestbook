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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import com.example.audio.ExternalAudiobookPlaybackState
import com.example.data.AudiobookCollection
import com.example.data.BookReadingStatus
import com.example.data.ExternalAudiobookItem
import com.example.data.LibraryBook
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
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
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryAudiobooksSection(
    audiobooks: List<ExternalAudiobookItem>,
    audiobookCollections: List<AudiobookCollection> = emptyList(),
    pendingImportedAudiobookIds: List<String> = emptyList(),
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
    onDeleteAudiobook: (String) -> Unit,
    onDismissPendingImportPrompt: () -> Unit = {},
    onCreateAudiobookCollection: (name: String, initialAudiobookIds: List<String>) -> Unit = { _, _ -> },
    onAddAudiobooksToCollections: (audiobookIds: List<String>, targetCollectionIds: Set<String>) -> Unit = { _, _ -> },
    onSetCollectionsForAudiobook: (audiobookId: String, selectedCollectionIds: Set<String>) -> Unit = { _, _ -> },
    onRenameAudiobookCollection: (collectionId: String, newName: String) -> Unit = { _, _ -> },
    onDeleteAudiobookCollection: (collectionId: String) -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    var editingAudiobook by remember { mutableStateOf<ExternalAudiobookItem?>(null) }
    var selectedCollectionId by remember { mutableStateOf<String?>(null) }
    var assignTargetAudiobook by remember { mutableStateOf<ExternalAudiobookItem?>(null) }
    var showCreateCollectionStandalone by remember { mutableStateOf(false) }
    var managingCollection by remember { mutableStateOf<AudiobookCollection?>(null) }
    var renamingCollection by remember { mutableStateOf<AudiobookCollection?>(null) }

    val activeCollection = remember(audiobookCollections, selectedCollectionId) {
        audiobookCollections.firstOrNull { it.id == selectedCollectionId }
    }

    val filteredItems = remember(audiobooks, activeCollection, searchQuery) {
        val base = if (activeCollection != null) {
            val allowed = activeCollection.audiobookIds.toSet()
            audiobooks.filter { it.id in allowed }
        } else {
            audiobooks
        }
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) base
        else base.filter {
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
                text = if (activeCollection != null) {
                    "${filteredItems.size}/${audiobooks.size} sách nói"
                } else {
                    "${audiobooks.size} sách nói"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Independent Audiobook Collections strip (separate from ebook collections)
        if (audiobookCollections.isNotEmpty() || audiobooks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("audiobook_collections_strip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val allSelected = activeCollection == null
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (allSelected) IosBlue else neoPaperSurfaceColor())
                        .border(1.3.dp, inkBorder, RoundedCornerShape(50))
                        .clickable { selectedCollectionId = null }
                        .padding(horizontal = 11.dp, vertical = 5.5.dp)
                        .testTag("audiobook_collection_chip_all")
                ) {
                    Text(
                        text = "Tất cả (${audiobooks.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (allSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                audiobookCollections.forEach { col ->
                    val isColSelected = activeCollection?.id == col.id
                    val countInCol = remember(col.audiobookIds, audiobooks) {
                        val validIds = audiobooks.map { it.id }.toSet()
                        col.audiobookIds.count { it in validIds }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isColSelected) LibraryCoralRed else neoPaperSurfaceColor())
                            .border(1.3.dp, inkBorder, RoundedCornerShape(50))
                            .combinedClickable(
                                onClick = {
                                    selectedCollectionId = if (isColSelected) null else col.id
                                },
                                onLongClick = { managingCollection = col }
                            )
                            .padding(horizontal = 11.dp, vertical = 5.5.dp)
                            .testTag("audiobook_collection_chip_${col.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CollectionsBookmark,
                                contentDescription = null,
                                tint = if (isColSelected) Color.White else LibraryCoralRed,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${col.name} ($countInCol)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isColSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(neoSecondaryPaperColor())
                        .border(1.3.dp, inkBorder, RoundedCornerShape(50))
                        .clickable { showCreateCollectionStandalone = true }
                        .padding(horizontal = 10.dp, vertical = 5.5.dp)
                        .testTag("audiobook_collection_create_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Tạo bộ sưu tập sách nói",
                            tint = IosBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Tạo bộ sưu tập",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosBlue,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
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
                                                text = "Thêm vào bộ sưu tập",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.CollectionsBookmark,
                                                contentDescription = null,
                                                tint = LibraryCoralRed,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            assignTargetAudiobook = item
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

    // 1. Thông báo sau khi import sách nói: "Thêm vào bộ sưu tập" hoặc "Tạo bộ sưu tập" (bộ sưu tập sách nói riêng biệt)
    if (pendingImportedAudiobookIds.isNotEmpty()) {
        AudiobookPostImportCollectionDialog(
            importedCount = pendingImportedAudiobookIds.size,
            collections = audiobookCollections,
            onAddToExistingCollections = { selectedIds ->
                onAddAudiobooksToCollections(pendingImportedAudiobookIds, selectedIds)
            },
            onCreateNewCollection = { name ->
                onCreateAudiobookCollection(name, pendingImportedAudiobookIds)
            },
            onDismiss = onDismissPendingImportPrompt
        )
    }

    // 2. Chọn bộ sưu tập cho 1 sách nói từ menu 3 chấm
    val targetAssign = assignTargetAudiobook
    if (targetAssign != null) {
        val initialSelected = remember(targetAssign.id, audiobookCollections) {
            audiobookCollections.filter { targetAssign.id in it.audiobookIds }.map { it.id }.toSet()
        }
        AudiobookCollectionChecklistDialog(
            title = "Bộ sưu tập sách nói",
            subtitle = targetAssign.title,
            collections = audiobookCollections,
            initialSelectedIds = initialSelected,
            allowEmptySelection = true,
            onSaveSelection = { selectedIds ->
                onSetCollectionsForAudiobook(targetAssign.id, selectedIds)
                assignTargetAudiobook = null
            },
            onCreateCollectionWithItem = { newName ->
                onCreateAudiobookCollection(newName, listOf(targetAssign.id))
                assignTargetAudiobook = null
            },
            onDismiss = { assignTargetAudiobook = null }
        )
    }

    // 3. Tạo bộ sưu tập sách nói mới trực tiếp từ chip "+ Tạo bộ sưu tập"
    if (showCreateCollectionStandalone) {
        AudiobookCollectionNameDialog(
            title = "Tạo bộ sưu tập sách nói",
            initialName = "",
            confirmLabel = "Tạo",
            onConfirm = { newName ->
                onCreateAudiobookCollection(newName, emptyList())
                showCreateCollectionStandalone = false
            },
            onDismiss = { showCreateCollectionStandalone = false }
        )
    }

    // 4. Nhấn giữ chip bộ sưu tập sách nói để Đổi tên hoặc Xóa
    val targetManage = managingCollection
    if (targetManage != null) {
        AlertDialog(
            onDismissRequest = { managingCollection = null },
            containerColor = neoPaperSurfaceColor(),
            title = {
                Text(
                    text = targetManage.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "Quản lý bộ sưu tập sách nói (riêng biệt với bộ sưu tập sách chữ).",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            renamingCollection = targetManage
                            managingCollection = null
                        }
                    ) {
                        Text("Đổi tên", fontWeight = FontWeight.Bold, color = IosBlue)
                    }
                    TextButton(
                        onClick = {
                            if (selectedCollectionId == targetManage.id) {
                                selectedCollectionId = null
                            }
                            onDeleteAudiobookCollection(targetManage.id)
                            managingCollection = null
                        }
                    ) {
                        Text("Xóa", fontWeight = FontWeight.Bold, color = IosRed)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { managingCollection = null }) {
                    Text("Đóng", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    val targetRename = renamingCollection
    if (targetRename != null) {
        AudiobookCollectionNameDialog(
            title = "Đổi tên bộ sưu tập",
            initialName = targetRename.name,
            confirmLabel = "Lưu",
            onConfirm = { newName ->
                onRenameAudiobookCollection(targetRename.id, newName)
                renamingCollection = null
            },
            onDismiss = { renamingCollection = null }
        )
    }
}

private enum class PostImportStep {
    CHOICE,
    PICK_EXISTING,
    CREATE_NEW
}

@Composable
private fun AudiobookPostImportCollectionDialog(
    importedCount: Int,
    collections: List<AudiobookCollection>,
    onAddToExistingCollections: (Set<String>) -> Unit,
    onCreateNewCollection: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val inkBorder = neoInkBorderColor()
    var step by remember { mutableStateOf(PostImportStep.CHOICE) }
    var checkedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newCollectionName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = neoPaperSurfaceColor(),
        title = {
            Text(
                text = when (step) {
                    PostImportStep.CHOICE -> "Đã thêm $importedCount sách nói"
                    PostImportStep.PICK_EXISTING -> "Thêm vào bộ sưu tập"
                    PostImportStep.CREATE_NEW -> "Tạo bộ sưu tập sách nói"
                },
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            when (step) {
                PostImportStep.CHOICE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Chọn thêm vào bộ sưu tập sách nói đã có hoặc tạo một bộ sưu tập mới.",
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.PICK_EXISTING },
                            isPill = false,
                            cornerRadius = 12.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.4.dp,
                            containerColor = IosBlue,
                            borderColor = inkBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audiobook_post_import_add_existing_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CollectionsBookmark,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Thêm vào bộ sưu tập",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.CREATE_NEW },
                            isPill = false,
                            cornerRadius = 12.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.4.dp,
                            containerColor = IosOrange,
                            borderColor = inkBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audiobook_post_import_create_new_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    tint = NeoInkLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Tạo bộ sưu tập",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoInkLight
                                )
                            }
                        }
                    }
                }

                PostImportStep.PICK_EXISTING -> {
                    if (collections.isEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Chưa có bộ sưu tập sách nói nào. Bạn hãy tạo bộ sưu tập mới trước nhé.",
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            collections.forEach { col ->
                                val isChecked = col.id in checkedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            checkedIds = if (isChecked) checkedIds - col.id else checkedIds + col.id
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                        .testTag("audiobook_post_import_pick_${col.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            checkedIds = if (checked) checkedIds + col.id else checkedIds - col.id
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = IosBlue)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = col.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${col.audiobookIds.size} sách nói",
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PostImportStep.CREATE_NEW -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Đặt tên cho bộ sưu tập sách nói mới:",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = newCollectionName,
                            onValueChange = { newCollectionName = it },
                            singleLine = true,
                            placeholder = { Text("Ví dụ: Tiểu thuyết trinh thám...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audiobook_post_import_name_input")
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                PostImportStep.CHOICE -> {
                    TextButton(onClick = onDismiss) {
                        Text("Để sau", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                PostImportStep.PICK_EXISTING -> {
                    if (collections.isEmpty()) {
                        TextButton(onClick = { step = PostImportStep.CREATE_NEW }) {
                            Text("Tạo bộ sưu tập", fontWeight = FontWeight.ExtraBold, color = IosBlue)
                        }
                    } else {
                        TextButton(
                            enabled = checkedIds.isNotEmpty(),
                            onClick = { onAddToExistingCollections(checkedIds) }
                        ) {
                            Text(
                                text = "Thêm (${checkedIds.size})",
                                fontWeight = FontWeight.ExtraBold,
                                color = if (checkedIds.isNotEmpty()) IosBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                PostImportStep.CREATE_NEW -> {
                    TextButton(
                        enabled = newCollectionName.trim().isNotEmpty(),
                        onClick = { onCreateNewCollection(newCollectionName.trim()) }
                    ) {
                        Text(
                            text = "Tạo & thêm",
                            fontWeight = FontWeight.ExtraBold,
                            color = if (newCollectionName.trim().isNotEmpty()) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            if (step != PostImportStep.CHOICE) {
                TextButton(onClick = { step = PostImportStep.CHOICE }) {
                    Text("Quay lại", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    )
}

@Composable
private fun AudiobookCollectionChecklistDialog(
    title: String,
    subtitle: String,
    collections: List<AudiobookCollection>,
    initialSelectedIds: Set<String>,
    allowEmptySelection: Boolean,
    onSaveSelection: (Set<String>) -> Unit,
    onCreateCollectionWithItem: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var checkedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }
    var creatingNew by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = neoPaperSurfaceColor(),
        title = {
            Text(
                text = if (creatingNew) "Tạo bộ sưu tập sách nói" else title,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            if (creatingNew) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Đặt tên bộ sưu tập mới cho \"$subtitle\":",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        singleLine = true,
                        placeholder = { Text("Tên bộ sưu tập sách nói") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (collections.isEmpty()) {
                        Text(
                            text = "Chưa có bộ sưu tập sách nói nào.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            collections.forEach { col ->
                                val isChecked = col.id in checkedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            checkedIds = if (isChecked) checkedIds - col.id else checkedIds + col.id
                                        }
                                        .padding(horizontal = 4.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            checkedIds = if (checked) checkedIds + col.id else checkedIds - col.id
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = IosBlue)
                                    )
                                    Text(
                                        text = "${col.name} (${col.audiobookIds.size})",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    TextButton(onClick = { creatingNew = true }) {
                        Text("+ Tạo bộ sưu tập", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = IosBlue)
                    }
                }
            }
        },
        confirmButton = {
            if (creatingNew) {
                TextButton(
                    enabled = draftName.trim().isNotEmpty(),
                    onClick = { onCreateCollectionWithItem(draftName.trim()) }
                ) {
                    Text("Tạo", fontWeight = FontWeight.ExtraBold, color = IosBlue)
                }
            } else {
                TextButton(
                    enabled = allowEmptySelection || checkedIds.isNotEmpty(),
                    onClick = { onSaveSelection(checkedIds) }
                ) {
                    Text("Lưu", fontWeight = FontWeight.ExtraBold, color = IosBlue)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (creatingNew) creatingNew = false else onDismiss()
            }) {
                Text(if (creatingNew) "Quay lại" else "Đóng", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun AudiobookCollectionNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var nameText by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = neoPaperSurfaceColor(),
        title = {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                singleLine = true,
                placeholder = { Text("Nhập tên bộ sưu tập...") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = nameText.trim().isNotEmpty(),
                onClick = { onConfirm(nameText.trim()) }
            ) {
                Text(confirmLabel, fontWeight = FontWeight.ExtraBold, color = IosBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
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

                // Tốc độ phát: 2 nút tròn giảm/tăng 2 bên, số nằm trong khung bo tròn ở giữa
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, inkBorder, CircleShape)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                onSetSpeed(((playbackState.speed - 0.1f) * 10f).roundToInt() / 10f)
                            }
                            .testTag("audiobook_sheet_speed_minus"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("−", fontSize = 15.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Box(
                        modifier = Modifier
                            .widthIn(min = 48.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(50))
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, inkBorder, RoundedCornerShape(50))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fx", playbackState.speed),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(neoSecondaryPaperColor())
                            .border(1.2.dp, inkBorder, CircleShape)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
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
