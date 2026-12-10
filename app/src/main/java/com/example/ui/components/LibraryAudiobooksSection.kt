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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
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

    var activeSubTab by remember { mutableStateOf(AudiobookSubTab.ALL) }
    var editingAudiobook by remember { mutableStateOf<ExternalAudiobookItem?>(null) }
    var selectedCollectionId by remember { mutableStateOf<String?>(null) }
    var assignTargetAudiobook by remember { mutableStateOf<ExternalAudiobookItem?>(null) }
    var pickerTargetCollection by remember { mutableStateOf<AudiobookCollection?>(null) }
    var showCreateCollectionStandalone by remember { mutableStateOf(false) }
    var renamingCollection by remember { mutableStateOf<AudiobookCollection?>(null) }

    val activeCollection = remember(audiobookCollections, selectedCollectionId) {
        audiobookCollections.firstOrNull { it.id == selectedCollectionId }
    }
    val audiobooksById = remember(audiobooks) { audiobooks.associateBy { it.id } }

    BackHandler(enabled = activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null) {
        selectedCollectionId = null
    }

    val filteredItems = remember(audiobooks, activeSubTab, activeCollection, searchQuery) {
        val base = if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null) {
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

    val filteredCollections = remember(audiobookCollections, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) audiobookCollections
        else audiobookCollections.filter { it.name.lowercase(Locale.ROOT).contains(q) }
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
                text = when {
                    activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null ->
                        "${filteredItems.size}/${audiobooks.size} sách nói"
                    activeSubTab == AudiobookSubTab.COLLECTIONS ->
                        "${audiobookCollections.size} bộ sưu tập"
                    else ->
                        "${audiobooks.size} sách nói"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2 nút nổi khối 3D duy nhất: "Tất cả" và "Bộ sưu tập"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("audiobook_mode_switcher_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isAllTab = activeSubTab == AudiobookSubTab.ALL
            val isColTab = activeSubTab == AudiobookSubTab.COLLECTIONS

            NeoBrutalistPressBox(
                onClick = {
                    activeSubTab = AudiobookSubTab.ALL
                    selectedCollectionId = null
                },
                isPill = false,
                cornerRadius = 12.dp,
                shadowOffset = 3.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = if (isAllTab) IosBlue else neoPaperSurfaceColor(),
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .weight(1f)
                    .testTag("audiobook_collection_chip_all")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = if (isAllTab) Color.White else IosBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Tất cả (${audiobooks.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isAllTab) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            NeoBrutalistPressBox(
                onClick = {
                    activeSubTab = AudiobookSubTab.COLLECTIONS
                    selectedCollectionId = null
                },
                isPill = false,
                cornerRadius = 12.dp,
                shadowOffset = 3.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = if (isColTab) LibraryCoralRed else neoPaperSurfaceColor(),
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .weight(1f)
                    .testTag("audiobook_tab_collections_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CollectionsBookmark,
                        contentDescription = null,
                        tint = if (isColTab) Color.White else LibraryCoralRed,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Bộ sưu tập (${audiobookCollections.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isColTab) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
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

        if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection == null) {
            // Danh sách bộ sưu tập sách nói xếp dọc giống bộ sưu tập sách
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                NeoBrutalistPressBox(
                    onClick = { showCreateCollectionStandalone = true },
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    containerColor = neoPaperSurfaceColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.testTag("audiobook_collection_create_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Tạo bộ sưu tập sách nói",
                            tint = LibraryCoralRed,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Tạo bộ sưu tập",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (filteredCollections.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 94.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NeoPaperStackContainer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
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
                                imageVector = Icons.Rounded.CollectionsBookmark,
                                contentDescription = null,
                                tint = LibraryCoralRed,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "Không tìm thấy bộ sưu tập phù hợp" else "Chưa có bộ sưu tập sách nói",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Tạo bộ sưu tập riêng để phân loại các cuốn sách nói yêu thích theo chủ đề hoặc bộ truyện.",
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                val colCardShape = RoundedCornerShape(12.dp)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("audiobook_collections_vertical_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 98.dp)
                ) {
                    items(filteredCollections, key = { it.id }) { col ->
                        var colMenuOpen by remember(col.id) { mutableStateOf(false) }
                        val colItems = remember(col.audiobookIds, audiobooksById) {
                            col.audiobookIds.mapNotNull { audiobooksById[it] }
                        }
                        val representativeItem = remember(colItems) {
                            colItems.firstOrNull { !it.coverPath.isNullOrBlank() } ?: colItems.firstOrNull()
                        }
                        val subtitleLine = remember(colItems.size, representativeItem) {
                            when {
                                colItems.isEmpty() -> "0 sách nói • Chưa có tệp"
                                representativeItem != null -> "${colItems.size} sách nói • ${representativeItem.title}"
                                else -> "${colItems.size} sách nói"
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentHeight()
                                .padding(end = 2.dp, bottom = 2.dp)
                                .neoHardOffsetShadow(
                                    shadowColor = hardShadow,
                                    offsetX = 2.dp,
                                    offsetY = 2.dp,
                                    cornerRadius = 12.dp
                                )
                                .clip(colCardShape)
                                .background(neoPaperSurfaceColor())
                                .border(1.5.dp, inkBorder, colCardShape)
                                .clickable { selectedCollectionId = col.id }
                                .testTag("audiobook_collection_row_${col.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wrapContentHeight()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (representativeItem != null) {
                                    LibraryBookCoverThumbnail(
                                        title = representativeItem.title.ifBlank { col.name },
                                        coverPath = representativeItem.coverPath,
                                        width = 40.dp,
                                        height = 54.dp,
                                        cornerRadius = 7.dp
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 40.dp, height = 54.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(neoSecondaryPaperColor())
                                            .border(1.2.dp, inkBorder, RoundedCornerShape(7.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = LibraryCoralRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .wrapContentHeight(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = col.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitleLine,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable { colMenuOpen = true }
                                            .testTag("audiobook_collection_menu_${col.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Tùy chọn bộ sưu tập sách nói",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Neo3DDropdownMenu(
                                        expanded = colMenuOpen,
                                        onDismissRequest = { colMenuOpen = false },
                                        containerColor = neoPaperSurfaceColor(),
                                        unfoldVertically = true
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Thêm sách nói",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    tint = IosBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            onClick = {
                                                colMenuOpen = false
                                                pickerTargetCollection = col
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
                                                    text = "Đổi tên",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = null,
                                                    tint = IosOrange,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            onClick = {
                                                colMenuOpen = false
                                                renamingCollection = col
                                            }
                                        )
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            thickness = 1.dp,
                                            color = inkBorder.copy(alpha = 0.16f)
                                        )
                                        TwoTapDeleteMenuItem(
                                            label = "Xóa bộ sưu tập",
                                            armedLabel = "Bấm lần nữa để xóa",
                                            menuExpanded = colMenuOpen,
                                            onConfirmedDelete = {
                                                colMenuOpen = false
                                                if (selectedCollectionId == col.id) {
                                                    selectedCollectionId = null
                                                }
                                                onDeleteAudiobookCollection(col.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Header thanh quay lại khi đang mở chi tiết một bộ sưu tập sách nói
            if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null) {
                val detailBarShape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 2.dp, bottom = 2.dp)
                        .neoHardOffsetShadow(
                            shadowColor = hardShadow,
                            offsetX = 2.dp,
                            offsetY = 2.dp,
                            cornerRadius = 12.dp
                        )
                        .clip(detailBarShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.4.dp, inkBorder, detailBarShape)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("audiobook_collection_detail_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(neoPaperSurfaceColor())
                            .border(1.2.dp, inkBorder, CircleShape)
                            .clickable { selectedCollectionId = null }
                            .testTag("audiobook_collection_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Quay lại danh sách bộ sưu tập sách nói",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeCollection.name,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${filteredItems.size} sách nói trong bộ sưu tập",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    NeoBrutalistPressBox(
                        onClick = { pickerTargetCollection = activeCollection },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.4.dp,
                        containerColor = IosBlue,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier.testTag("audiobook_collection_add_items_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Thêm sách nói vào bộ sưu tập",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Thêm",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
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
                                text = when {
                                    searchQuery.isNotBlank() -> "Không tìm thấy sách nói phù hợp"
                                    activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null ->
                                        "Bộ sưu tập chưa có sách nói"
                                    else -> "Chưa có sách nói nào"
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null) {
                                    "Bấm \"+ Thêm\" để chọn các tệp sách nói từ thư viện đưa vào bộ sưu tập này."
                                } else {
                                    "Nhập các tệp âm thanh sách nói (MP3, M4A, M4B, WAV, OGG...) từ nguồn ngoài để nghe trực tiếp ngoại tuyến ngay trong ứng dụng."
                                },
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            NeoBrutalistPressBox(
                                onClick = {
                                    if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null && audiobooks.isNotEmpty()) {
                                        pickerTargetCollection = activeCollection
                                    } else {
                                        onImportAudiobooksClick()
                                    }
                                },
                                isPill = true,
                                shadowOffset = 2.5.dp,
                                pressDepth = 1.8.dp,
                                containerColor = IosBlue,
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(
                                    text = if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null && audiobooks.isNotEmpty()) {
                                        "+ Chọn sách nói có sẵn"
                                    } else {
                                        "+ Chọn tệp sách nói"
                                    },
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
                                    if (activeSubTab == AudiobookSubTab.COLLECTIONS && activeCollection != null) {
                                        TwoTapDeleteMenuItem(
                                            label = "Gỡ khỏi bộ sưu tập",
                                            armedLabel = "Bấm lần nữa để gỡ",
                                            menuExpanded = menuOpen,
                                            onConfirmedDelete = {
                                                menuOpen = false
                                                val updatedCols = audiobookCollections
                                                    .filter { item.id in it.audiobookIds && it.id != activeCollection.id }
                                                    .map { it.id }
                                                    .toSet()
                                                onSetCollectionsForAudiobook(item.id, updatedCols)
                                            }
                                        )
                                    } else {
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

    // 5. Chọn nhiều sách nói từ thư viện để thêm vào 1 bộ sưu tập cụ thể
    val targetPickCol = pickerTargetCollection
    if (targetPickCol != null) {
        AudiobookPickItemsForCollectionDialog(
            collection = targetPickCol,
            allAudiobooks = audiobooks,
            onConfirmAdd = { selectedAudiobookIds ->
                if (selectedAudiobookIds.isNotEmpty()) {
                    onAddAudiobooksToCollections(selectedAudiobookIds, setOf(targetPickCol.id))
                }
                pickerTargetCollection = null
            },
            onImportNewClick = {
                pickerTargetCollection = null
                onImportAudiobooksClick()
            },
            onDismiss = { pickerTargetCollection = null }
        )
    }
}

private enum class AudiobookSubTab {
    ALL,
    COLLECTIONS
}

@Composable
private fun AudiobookPickItemsForCollectionDialog(
    collection: AudiobookCollection,
    allAudiobooks: List<ExternalAudiobookItem>,
    onConfirmAdd: (List<String>) -> Unit,
    onImportNewClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val existingIds = remember(collection.audiobookIds) { collection.audiobookIds.toSet() }
    val candidates = remember(allAudiobooks, existingIds) {
        allAudiobooks.filter { it.id !in existingIds }
    }
    var checkedIds by remember(collection.id) { mutableStateOf<Set<String>>(emptySet()) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Thêm sách nói",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Vào bộ sưu tập: ${collection.name}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (candidates.isEmpty()) {
                Text(
                    text = if (allAudiobooks.isEmpty()) {
                        "Thư viện sách nói đang trống. Hãy nhập tệp sách nói trước."
                    } else {
                        "Tất cả sách nói trong thư viện đã nằm trong bộ sưu tập này."
                    },
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 270.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    candidates.forEach { item ->
                        val isChecked = item.id in checkedIds
                        val rowShape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(if (isChecked) IosBlue.copy(alpha = 0.10f) else neoSecondaryPaperColor())
                                .border(
                                    width = if (isChecked) 1.4.dp else 1.dp,
                                    color = if (isChecked) IosBlue else inkBorder.copy(alpha = 0.35f),
                                    shape = rowShape
                                )
                                .clickable {
                                    checkedIds = if (isChecked) checkedIds - item.id else checkedIds + item.id
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("audiobook_pick_item_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    checkedIds = if (checked) checkedIds + item.id else checkedIds - item.id
                                },
                                colors = CheckboxDefaults.colors(checkedColor = IosBlue)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.author.ifBlank { "Sách nói ngoại tuyến" },
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onDismiss,
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Đóng",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                val canAdd = candidates.isEmpty() || checkedIds.isNotEmpty()
                NeoBrutalistPressBox(
                    onClick = {
                        if (candidates.isEmpty()) onImportNewClick()
                        else if (checkedIds.isNotEmpty()) onConfirmAdd(checkedIds.toList())
                    },
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = if (canAdd) IosBlue else neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when {
                                candidates.isEmpty() -> "+ Nhập tệp mới"
                                checkedIds.isEmpty() -> "Thêm"
                                else -> "Thêm (${checkedIds.size})"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canAdd) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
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
    val hardShadow = neoHardShadowColor()
    var step by remember { mutableStateOf(PostImportStep.CHOICE) }
    var checkedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newCollectionName by remember { mutableStateOf("") }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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

            when (step) {
                PostImportStep.CHOICE -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            text = "Chọn thêm vào bộ sưu tập sách nói đã có hoặc tạo một bộ sưu tập mới.",
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // 2 nút/icon thu nhỏ còn 2/3 kích thước, nổi khối 3D rõ nét
                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.PICK_EXISTING },
                            isPill = false,
                            cornerRadius = 10.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = IosBlue,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .fillMaxWidth(0.70f)
                                .testTag("audiobook_post_import_add_existing_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CollectionsBookmark,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Thêm vào bộ sưu tập",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.CREATE_NEW },
                            isPill = false,
                            cornerRadius = 10.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = IosOrange,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .fillMaxWidth(0.70f)
                                .testTag("audiobook_post_import_create_new_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    tint = NeoInkLight,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Tạo bộ sưu tập",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoInkLight,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        NeoBrutalistPressBox(
                            onClick = onDismiss,
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.4.dp,
                            borderWidth = 1.3.dp,
                            containerColor = neoSecondaryPaperColor(),
                            borderColor = inkBorder,
                            shadowColor = hardShadow
                        ) {
                            Text(
                                text = "Để sau",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                PostImportStep.PICK_EXISTING -> {
                    if (collections.isEmpty()) {
                        Text(
                            text = "Chưa có bộ sưu tập sách nói nào. Bạn hãy tạo bộ sưu tập mới trước nhé.",
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            collections.forEach { col ->
                                val isChecked = col.id in checkedIds
                                val rowShape = RoundedCornerShape(10.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(if (isChecked) IosBlue.copy(alpha = 0.10f) else neoSecondaryPaperColor())
                                        .border(
                                            width = if (isChecked) 1.4.dp else 1.dp,
                                            color = if (isChecked) IosBlue else inkBorder.copy(alpha = 0.35f),
                                            shape = rowShape
                                        )
                                        .clickable {
                                            checkedIds = if (isChecked) checkedIds - col.id else checkedIds + col.id
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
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
                                            fontSize = 12.5.sp,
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.CHOICE },
                            isPill = false,
                            cornerRadius = 11.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = neoSecondaryPaperColor(),
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Quay lại",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val canConfirmPick = collections.isEmpty() || checkedIds.isNotEmpty()
                        NeoBrutalistPressBox(
                            onClick = {
                                if (collections.isEmpty()) step = PostImportStep.CREATE_NEW
                                else if (checkedIds.isNotEmpty()) onAddToExistingCollections(checkedIds)
                            },
                            isPill = false,
                            cornerRadius = 11.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = if (canConfirmPick) IosBlue else neoSecondaryPaperColor(),
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (collections.isEmpty()) "Tạo bộ sưu tập" else "Thêm (${checkedIds.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (canConfirmPick) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                PostImportStep.CREATE_NEW -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Đặt tên cho bộ sưu tập sách nói mới:",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = newCollectionName,
                            onValueChange = { newCollectionName = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("Ví dụ: Tiểu thuyết trinh thám...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audiobook_post_import_name_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NeoBrutalistPressBox(
                            onClick = { step = PostImportStep.CHOICE },
                            isPill = false,
                            cornerRadius = 11.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = neoSecondaryPaperColor(),
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Quay lại",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val canCreate = newCollectionName.trim().isNotEmpty()
                        NeoBrutalistPressBox(
                            onClick = {
                                if (canCreate) onCreateNewCollection(newCollectionName.trim())
                            },
                            isPill = false,
                            cornerRadius = 11.dp,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.4.dp,
                            containerColor = if (canCreate) IosGreen else neoSecondaryPaperColor(),
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tạo & thêm",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (canCreate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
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
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    var checkedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }
    var creatingNew by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (creatingNew) "Tạo bộ sưu tập sách nói" else title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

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
                        shape = RoundedCornerShape(12.dp),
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
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            collections.forEach { col ->
                                val isChecked = col.id in checkedIds
                                val rowShape = RoundedCornerShape(10.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(if (isChecked) IosBlue.copy(alpha = 0.10f) else neoSecondaryPaperColor())
                                        .border(
                                            width = if (isChecked) 1.4.dp else 1.dp,
                                            color = if (isChecked) IosBlue else inkBorder.copy(alpha = 0.35f),
                                            shape = rowShape
                                        )
                                        .clickable {
                                            checkedIds = if (isChecked) checkedIds - col.id else checkedIds + col.id
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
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
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    NeoBrutalistPressBox(
                        onClick = { creatingNew = true },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.4.dp,
                        borderWidth = 1.3.dp,
                        containerColor = neoSecondaryPaperColor(),
                        borderColor = inkBorder,
                        shadowColor = hardShadow
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Tạo bộ sưu tập",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = IosBlue
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = { if (creatingNew) creatingNew = false else onDismiss() },
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (creatingNew) "Quay lại" else "Đóng",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                val canConfirm = if (creatingNew) draftName.trim().isNotEmpty() else (allowEmptySelection || checkedIds.isNotEmpty())
                NeoBrutalistPressBox(
                    onClick = {
                        if (creatingNew) {
                            if (draftName.trim().isNotEmpty()) onCreateCollectionWithItem(draftName.trim())
                        } else if (canConfirm) {
                            onSaveSelection(checkedIds)
                        }
                    },
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = if (canConfirm) IosBlue else neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (creatingNew) "Tạo" else "Lưu",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canConfirm) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookCollectionNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    var nameText by remember(initialName) { mutableStateOf(initialName) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("Nhập tên bộ sưu tập...") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onDismiss,
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                val canConfirm = nameText.trim().isNotEmpty()
                NeoBrutalistPressBox(
                    onClick = { if (canConfirm) onConfirm(nameText.trim()) },
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.6.dp,
                    borderWidth = 1.4.dp,
                    containerColor = if (canConfirm) IosBlue else neoSecondaryPaperColor(),
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canConfirm) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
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
