package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import android.content.Context
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import android.net.Uri
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.audio.ExternalAudiobookPlaybackState
import com.example.data.AudiobookCollection
import com.example.data.BookCollection
import com.example.data.BookReadingStatus
import com.example.data.ExternalAudiobookItem
import com.example.data.LibraryBook
import com.example.data.LibraryManager
import com.example.data.ReaderTranslationMode
import com.example.ui.LibraryBookActionState
import com.example.ui.LibraryImportFlowState
import com.example.ui.components.AddBooksToCollectionDialog
import com.example.ui.components.BookCompletedCheckBadge
import com.example.ui.components.BookCoverTemplate
import com.example.ui.components.CollectionColorPickerDialog
import com.example.ui.components.CreateCollectionDialog
import com.example.ui.components.EditLibraryBookDialog
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.IosPrimaryButton
import com.example.ui.components.LibraryAudiobooksSection
import com.example.ui.components.LibraryBookActionDialogs
import com.example.ui.components.LibraryBookCoverThumbnail
import com.example.ui.components.LibraryBookGrid2ColumnView
import com.example.ui.components.LibraryBookGrid3ColumnView
import com.example.ui.components.LibraryBookshelf3DCarouselView
import com.example.ui.components.LibraryImportFlowDialogs
import com.example.ui.components.LibraryInfoStatsDialog
import com.example.ui.components.LibraryPillDropdownSelector
import com.example.ui.components.LibraryStackedCardDeckView
import com.example.ui.components.LibraryViewMode
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.NeoLiquidGlassDropletPill
import com.example.ui.components.NeoPaperStackContainer
import com.example.ui.components.PickCollectionForBookDialog
import com.example.ui.components.RenameCollectionDialog
import com.example.ui.components.TwoTapDeleteMenuItem
import com.example.ui.components.TwoTapDeletePillButton
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosDarkBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.IosSeparator
import com.example.ui.theme.LibraryCloudAccent
import com.example.ui.theme.LibraryCoralRed
import com.example.ui.theme.LibraryCoralSoft
import com.example.ui.theme.LibraryCoralText
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class LibraryFilterMode(val label: String) {
    BOOK_VAULT("Kho sách"),
    BOOKS("Sách"),
    AUTHORS("Tác giả"),
    AUDIOBOOKS("Sách nói"),
    GENRES("Thể loại"),
    FORMATS("Định dạng"),
    COLLECTIONS("Sưu tập")
}

private enum class LibrarySortOption(val label: String) {
    RECENT("Đọc gần đây"),
    NEWEST("Mới thêm gần nhất"),
    TITLE_AZ("Tên sách A–Z"),
    AUTHOR_AZ("Tác giả A–Z"),
    PROGRESS_DESC("Tiến độ đọc cao nhất")
}

private enum class LibraryReadStatusFilter(val label: String) {
    ALL("Tất cả"),
    READING("Đang đọc"),
    UNREAD("Chưa đọc"),
    COMPLETED("Đã đọc xong")
}

private data class LibraryGroupDrillDown(
    val title: String,
    val books: List<LibraryBook>
)

private data class LibraryTabViewKey(
    val filter: LibraryFilterMode,
    val collectionId: String?,
    val drillTitle: String?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookLibraryScreen(
    books: List<LibraryBook>,
    bookSizesBytes: Map<String, Long> = emptyMap(),
    collections: List<BookCollection>,
    isImporting: Boolean,
    importFlowState: LibraryImportFlowState = LibraryImportFlowState.Idle,
    onImportBookClick: () -> Unit,
    onImportCollectionClick: () -> Unit = {},
    onConfirmCollectionImportName: (String) -> Unit = {},
    isCloudSyncConnected: Boolean = false,
    isDarkMode: Boolean = LocalIsDarkTheme.current,
    onToggleDarkMode: (Boolean) -> Unit = {},
    onOpenCloudSyncClick: () -> Unit = {},
    onOpenReaderGeneralSettingsClick: () -> Unit = {},
    onChooseScanClean: () -> Unit = {},
    onChooseSkipScan: () -> Unit = {},
    onChooseKeepOriginal: () -> Unit = {},
    onChooseConvertToEpub: () -> Unit = {},
    onCancelImportScan: () -> Unit = {},
    onFinishScanDone: () -> Unit = {},
    onOpenSaveModeChoice: () -> Unit = {},
    onBackToScanCompleted: () -> Unit = {},
    onSaveOverwriteOriginal: () -> Unit = {},
    onSaveNewCopyClick: () -> Unit = {},
    onDismissImportFlow: () -> Unit = {},
    onOpenBook: (LibraryBook) -> Unit,
    onBookCardOriginCaptured: (TransformOrigin) -> Unit = {},
    onDeleteBook: (String) -> Unit,
    onDeleteBooks: (Set<String>) -> Unit = { ids -> ids.forEach(onDeleteBook) },
    onCreateCollection: (String) -> Unit,
    onRenameCollection: (collectionId: String, newName: String) -> Unit = { _, _ -> },
    onUpdateCollectionColor: (collectionId: String, colorArgb: Long?) -> Unit = { _, _ -> },
    onSetCollectionBooks: (collectionId: String, selectedBookIds: Set<String>) -> Unit,
    onAddBookToCollection: (collectionId: String, bookId: String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    audiobooks: List<ExternalAudiobookItem> = emptyList(),
    audiobookCollections: List<AudiobookCollection> = emptyList(),
    pendingImportedAudiobookIds: List<String> = emptyList(),
    isImportingAudiobook: Boolean = false,
    externalAudiobookState: ExternalAudiobookPlaybackState = ExternalAudiobookPlaybackState(),
    onImportAudiobooksClick: () -> Unit = {},
    onDismissPendingAudiobookImportPrompt: () -> Unit = {},
    onCreateAudiobookCollection: (name: String, initialAudiobookIds: List<String>) -> Unit = { _, _ -> },
    onAddAudiobooksToCollections: (audiobookIds: List<String>, targetCollectionIds: Set<String>) -> Unit = { _, _ -> },
    onSetCollectionsForAudiobook: (audiobookId: String, selectedCollectionIds: Set<String>) -> Unit = { _, _ -> },
    onRenameAudiobookCollection: (collectionId: String, newName: String) -> Unit = { _, _ -> },
    onDeleteAudiobookCollection: (collectionId: String) -> Unit = {},
    onPlayOrToggleAudiobook: (ExternalAudiobookItem) -> Unit = {},
    onStopAudiobook: () -> Unit = {},
    onSeekAudiobookBy: (Long) -> Unit = {},
    onSetAudiobookSpeed: (Float) -> Unit = {},
    onRenameAudiobook: (id: String, newTitle: String) -> Unit = { _, _ -> },
    onSaveAudiobookEdit: (
        id: String,
        title: String,
        author: String,
        genre: String,
        template: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int?,
        readingStatus: BookReadingStatus
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onResetAudiobookProgress: (String) -> Unit = {},
    onExportAudiobook: (ExternalAudiobookItem) -> Unit = {},
    onDeleteAudiobook: (String) -> Unit = {},
    bookActionState: LibraryBookActionState = LibraryBookActionState.Idle,
    pickedEditCoverUri: Uri? = null,
    onPickEditCoverFromGallery: () -> Unit = {},
    onClearPickedEditCoverUri: () -> Unit = {},
    onSaveBookEdit: (
        bookId: String,
        title: String,
        author: String,
        genre: String,
        template: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int?,
        readingStatus: BookReadingStatus
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onRequestPreTranslateBook: (LibraryBook) -> Unit = {},
    onStartPreTranslateBook: (LibraryBook, ReaderTranslationMode) -> Unit = { _, _ -> },
    onCleanBookInPlace: (LibraryBook) -> Unit = {},
    onExportBook: (LibraryBook) -> Unit = {},
    onCancelBookAction: () -> Unit = {},
    onDismissBookAction: () -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    var rootSizePx by remember { mutableStateOf(IntSize.Zero) }
    val accentBlue = if (isDark) IosDarkBlue else IosBlue
    val surfaceColor = MaterialTheme.colorScheme.surface
    val subtleBorder = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E7EB)
    val dividerColor = if (isDark) Color(0xFF262629) else Color(0xFFF3F4F6)

    val context = LocalContext.current
    val libraryUiPrefs = remember(context) {
        context.getSharedPreferences("library_ui_prefs", Context.MODE_PRIVATE)
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(LibraryFilterMode.BOOKS) }
    var sortOption by remember { mutableStateOf(LibrarySortOption.RECENT) }
    var statusFilter by remember { mutableStateOf(LibraryReadStatusFilter.ALL) }
    var viewMode by remember {
        mutableStateOf(
            LibraryViewMode.fromStorageKey(libraryUiPrefs.getString("library_view_mode", null))
        )
    }

    val isGlideSearchMode = viewMode == LibraryViewMode.GRID_3_COL ||
        viewMode == LibraryViewMode.GRID_2_COL ||
        viewMode == LibraryViewMode.BOOKSHELF_3D ||
        viewMode == LibraryViewMode.CARD_DECK
    var mainSearchMatchIndex by remember { mutableIntStateOf(0) }
    var mainSearchJumpNonce by remember { mutableIntStateOf(0) }
    var collectionSearchMatchIndex by remember { mutableIntStateOf(0) }
    var collectionSearchJumpNonce by remember { mutableIntStateOf(0) }

    var openedCollectionId by remember { mutableStateOf<String?>(null) }
    var drillDownGroup by remember { mutableStateOf<LibraryGroupDrillDown?>(null) }
    var isCollectionSearchOpen by remember { mutableStateOf(false) }
    var collectionSearchQuery by remember { mutableStateOf("") }

    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dismissedDuplicateGroupKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedDuplicateDeleteIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showInfoDialog by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showQuickLinkMenu by remember { mutableStateOf(false) }
    var showCreateCollectionDialog by remember { mutableStateOf(false) }
    var renamingCollection by remember { mutableStateOf<BookCollection?>(null) }
    var coloringCollection by remember { mutableStateOf<BookCollection?>(null) }
    var pickerTargetCollection by remember { mutableStateOf<BookCollection?>(null) }
    var assignCollectionBooks by remember { mutableStateOf<List<LibraryBook>?>(null) }
    var movingFromCollectionId by remember { mutableStateOf<String?>(null) }
    var editingBook by remember { mutableStateOf<LibraryBook?>(null) }

    val activeCollection = remember(collections, openedCollectionId) {
        collections.firstOrNull { it.id == openedCollectionId }
    }

    val allDuplicateGroups = remember(books) {
        detectMultiVersionBookGroups(books)
    }
    val visibleDuplicateGroups = remember(allDuplicateGroups, dismissedDuplicateGroupKeys) {
        allDuplicateGroups.filterNot { it.groupKey in dismissedDuplicateGroupKeys }
    }
    val duplicateReviewBookCount = remember(visibleDuplicateGroups) {
        visibleDuplicateGroups.sumOf { it.books.size }
    }

    // Back gesture exits multi-select, collection search, Kho sách duplicate review, or sub-views cleanly
    BackHandler(
        enabled = isMultiSelectMode ||
            isCollectionSearchOpen ||
            openedCollectionId != null ||
            drillDownGroup != null ||
            activeFilter == LibraryFilterMode.BOOK_VAULT
    ) {
        when {
            isMultiSelectMode -> {
                isMultiSelectMode = false
                selectedBookIds = emptySet()
            }
            isCollectionSearchOpen -> {
                isCollectionSearchOpen = false
                collectionSearchQuery = ""
            }
            openedCollectionId != null -> {
                openedCollectionId = null
                isCollectionSearchOpen = false
                collectionSearchQuery = ""
                isMultiSelectMode = false
                selectedBookIds = emptySet()
            }
            drillDownGroup != null -> drillDownGroup = null
            activeFilter == LibraryFilterMode.BOOK_VAULT -> {
                selectedDuplicateDeleteIds = emptySet()
                activeFilter = LibraryFilterMode.BOOKS
            }
        }
    }

    // Status-filtered + Sorted full book list (giữ nguyên toàn bộ sách trên lưới bìa & kệ 3D để lướt mượt tới sách tìm kiếm)
    val sortedStatusBooks = remember(books, sortOption, statusFilter) {
        val statusFiltered = books.filter { book ->
            val pct = computeBookProgressPercent(book)
            when (statusFilter) {
                LibraryReadStatusFilter.ALL -> true
                LibraryReadStatusFilter.READING -> book.readingStatus == BookReadingStatus.READING && pct in 1..99
                LibraryReadStatusFilter.UNREAD -> book.readingStatus != BookReadingStatus.COMPLETED && pct == 0
                LibraryReadStatusFilter.COMPLETED -> book.readingStatus == BookReadingStatus.COMPLETED || pct >= 100
            }
        }

        when (sortOption) {
            LibrarySortOption.RECENT -> statusFiltered.sortedWith(
                compareByDescending<LibraryBook> { it.lastOpenedAtMillis }
                    .thenByDescending { it.addedAtMillis }
            )
            LibrarySortOption.NEWEST -> LibraryManager.sortAllBooks(statusFiltered)
            LibrarySortOption.TITLE_AZ -> statusFiltered.sortedBy { it.title.lowercase() }
            LibrarySortOption.AUTHOR_AZ -> statusFiltered.sortedBy {
                it.author.ifBlank { "zzz" }.lowercase()
            }
            LibrarySortOption.PROGRESS_DESC -> statusFiltered.sortedByDescending { computeBookProgressPercent(it) }
        }
    }

    val normalizedMainQuery = remember(searchQuery) {
        normalizeCollectionSearchQuery(searchQuery)
    }
    val mainSearchMatches = remember(sortedStatusBooks, normalizedMainQuery) {
        if (normalizedMainQuery.isEmpty()) {
            emptyList()
        } else {
            sortedStatusBooks.filter { matchesLibraryBookSearch(it, normalizedMainQuery) }
        }
    }
    LaunchedEffect(normalizedMainQuery, mainSearchMatches) {
        mainSearchMatchIndex = 0
        if (normalizedMainQuery.isNotEmpty() && mainSearchMatches.isNotEmpty()) {
            mainSearchJumpNonce++
        }
    }
    val activeMainMatchBookId = if (normalizedMainQuery.isNotEmpty() && mainSearchMatches.isNotEmpty()) {
        mainSearchMatches[mainSearchMatchIndex.coerceIn(0, mainSearchMatches.lastIndex)].id
    } else {
        null
    }
    val mainMatchedBookIds = remember(mainSearchMatches) {
        mainSearchMatches.map { it.id }.toSet()
    }

    // Filtered + Sorted list of books (dùng cho chế độ Danh sách, Tác giả, Định dạng)
    val processedBooks = remember(sortedStatusBooks, normalizedMainQuery) {
        if (normalizedMainQuery.isEmpty()) {
            sortedStatusBooks
        } else {
            sortedStatusBooks.filter { matchesLibraryBookSearch(it, normalizedMainQuery) }
        }
    }

    // Search match tracking cho Bộ sưu tập đang mở (hỗ trợ lướt tới sách trên lưới bìa & kệ 3D)
    val activeCollectionBooks = remember(books, activeCollection?.bookIds) {
        val ids = activeCollection?.bookIds ?: return@remember emptyList()
        val map = books.associateBy { it.id }
        ids.mapNotNull { map[it] }
    }
    val normalizedCollectionQuery = remember(collectionSearchQuery) {
        normalizeCollectionSearchQuery(collectionSearchQuery)
    }
    val collectionSearchMatches = remember(activeCollectionBooks, normalizedCollectionQuery) {
        if (normalizedCollectionQuery.isEmpty()) {
            emptyList()
        } else {
            activeCollectionBooks.filter { matchesLibraryBookSearch(it, normalizedCollectionQuery) }
        }
    }
    LaunchedEffect(activeCollection?.id, normalizedCollectionQuery, collectionSearchMatches) {
        collectionSearchMatchIndex = 0
        if (normalizedCollectionQuery.isNotEmpty() && collectionSearchMatches.isNotEmpty()) {
            collectionSearchJumpNonce++
        }
    }
    val activeCollectionMatchBookId = if (normalizedCollectionQuery.isNotEmpty() && collectionSearchMatches.isNotEmpty()) {
        collectionSearchMatches[collectionSearchMatchIndex.coerceIn(0, collectionSearchMatches.lastIndex)].id
    } else {
        null
    }
    val collectionMatchedBookIds = remember(collectionSearchMatches) {
        collectionSearchMatches.map { it.id }.toSet()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("book_library_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
        ) {
            // 1. Header: Either "Cần xử lý" (Kho sách duplicate resolver), sub-collection, or main library header
            if (activeFilter == LibraryFilterMode.BOOK_VAULT && activeCollection == null && drillDownGroup == null) {
                LibraryVaultCleanupHeader(
                    totalReviewBooks = duplicateReviewBookCount,
                    onBackClick = {
                        selectedDuplicateDeleteIds = emptySet()
                        activeFilter = LibraryFilterMode.BOOKS
                    }
                )
            } else if (activeCollection != null || drillDownGroup != null) {
                val subTitle = activeCollection?.name ?: drillDownGroup?.title.orEmpty()
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    openedCollectionId = null
                                    drillDownGroup = null
                                    isCollectionSearchOpen = false
                                    collectionSearchQuery = ""
                                    isMultiSelectMode = false
                                    selectedBookIds = emptySet()
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = "Quay lại",
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = subTitle,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (activeCollection != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Nút Tìm kiếm sách trong bộ sưu tập
                                Ios3DCircleIconButton(
                                    onClick = {
                                        isCollectionSearchOpen = !isCollectionSearchOpen
                                        if (!isCollectionSearchOpen) {
                                            collectionSearchQuery = ""
                                        }
                                    },
                                    size = 34.dp,
                                    highlighted = isCollectionSearchOpen || collectionSearchQuery.isNotBlank(),
                                    highlightBg = IosOrange,
                                    modifier = Modifier.testTag("collection_detail_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "Tìm kiếm trong bộ sưu tập",
                                        tint = if (isCollectionSearchOpen || collectionSearchQuery.isNotBlank()) {
                                            NeoInkLight
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                // Nút Chọn hàng loạt để xóa hoặc chuyển đi
                                Ios3DCircleIconButton(
                                    onClick = {
                                        isMultiSelectMode = !isMultiSelectMode
                                        if (!isMultiSelectMode) {
                                            selectedBookIds = emptySet()
                                        }
                                    },
                                    size = 34.dp,
                                    highlighted = isMultiSelectMode,
                                    highlightBg = LibraryCoralRed,
                                    modifier = Modifier.testTag("collection_detail_select_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Checklist,
                                        contentDescription = "Chọn hàng loạt sách trong bộ sưu tập",
                                        tint = if (isMultiSelectMode) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                // Nút Thêm sách vào bộ sưu tập
                                NeoBrutalistPressBox(
                                    onClick = { pickerTargetCollection = activeCollection },
                                    isPill = true,
                                    shadowOffset = 2.5.dp,
                                    pressDepth = 1.8.dp,
                                    containerColor = IosOrange,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("collection_detail_add_books_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Thêm sách",
                                            tint = NeoInkLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Thêm sách",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = NeoInkLight,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Thanh tìm kiếm inline trong Bộ sưu tập đang mở
                    AnimatedVisibility(visible = activeCollection != null && isCollectionSearchOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp, end = 3.dp)
                                .height(38.dp)
                                .neoHardOffsetShadow(cornerRadius = 999.dp, offsetX = 2.5.dp, offsetY = 2.5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(neoPaperSurfaceColor())
                                .border(1.4.dp, neoInkBorderColor(), RoundedCornerShape(50))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (collectionSearchQuery.isEmpty()) {
                                        Text(
                                            text = "Tìm sách trong \"${activeCollection?.name.orEmpty()}\"...",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = collectionSearchQuery,
                                        onValueChange = { collectionSearchQuery = it },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                keyboardController?.hide()
                                                if (collectionSearchMatches.isNotEmpty()) {
                                                    collectionSearchJumpNonce++
                                                }
                                            }
                                        ),
                                        textStyle = TextStyle(
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(IosBlue),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("collection_detail_search_input")
                                    )
                                }
                                if (isGlideSearchMode && collectionSearchQuery.isNotBlank()) {
                                    LibrarySearchMatchNavigator(
                                        matchCount = collectionSearchMatches.size,
                                        currentMatchIndex = collectionSearchMatchIndex,
                                        onPrev = {
                                            if (collectionSearchMatches.isNotEmpty()) {
                                                collectionSearchMatchIndex =
                                                    (collectionSearchMatchIndex - 1 + collectionSearchMatches.size) % collectionSearchMatches.size
                                                collectionSearchJumpNonce++
                                            }
                                        },
                                        onNext = {
                                            if (collectionSearchMatches.isNotEmpty()) {
                                                collectionSearchMatchIndex =
                                                    (collectionSearchMatchIndex + 1) % collectionSearchMatches.size
                                                collectionSearchJumpNonce++
                                            }
                                        }
                                    )
                                }
                                if (collectionSearchQuery.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { collectionSearchQuery = "" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Xóa tìm kiếm trong bộ sưu tập",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Thư viện sách",
                            fontSize = 21.sp,
                            lineHeight = 25.sp,
                            letterSpacing = (-0.4).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("library_header_title")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Ios3DCircleIconButton(
                            onClick = { showInfoDialog = true },
                            size = 28.dp,
                            highlighted = showInfoDialog,
                            highlightBg = IosOrange,
                            modifier = Modifier.testTag("library_info_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PriorityHigh,
                                contentDescription = "Hướng dẫn Thư viện sách & CleanBook",
                                tint = if (showInfoDialog) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Top-right Swiss Neo-Brutalist 3D Inked Pill with 4 quick action icons
                    Box {
                        Box(
                            modifier = Modifier
                                .padding(end = 3.dp, bottom = 3.dp)
                                .neoHardOffsetShadow(
                                    cornerRadius = 999.dp,
                                    offsetX = 3.dp,
                                    offsetY = 3.dp
                                )
                                .clip(RoundedCornerShape(50))
                                .background(neoPaperSurfaceColor())
                                .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(50))
                                .testTag("library_quick_action_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                LibraryHeaderPillActionIcon(
                                    icon = Icons.Rounded.Checklist,
                                    contentDescription = "Chọn nhiều sách",
                                    tint = if (isMultiSelectMode) LibraryCoralRed else MaterialTheme.colorScheme.onSurface,
                                    highlighted = isMultiSelectMode,
                                    testTagName = "library_select_mode_button",
                                    onClick = {
                                        isMultiSelectMode = !isMultiSelectMode
                                        if (!isMultiSelectMode) selectedBookIds = emptySet()
                                    }
                                )
                                LibraryHeaderPillActionIcon(
                                    icon = if (isCloudSyncConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudSync,
                                    contentDescription = "Đồng bộ đám mây (Google Drive, Dropbox, WebDAV)",
                                    tint = if (isCloudSyncConnected) LibraryCloudAccent else MaterialTheme.colorScheme.onSurface,
                                    highlighted = isCloudSyncConnected,
                                    testTagName = "library_cloud_sync_button",
                                    onClick = onOpenCloudSyncClick
                                )
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = !isImporting, onClick = onImportBookClick)
                                        .testTag("library_import_book_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isImporting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = accentBlue
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Quét 1 hoặc nhiều sách EPUB / PDF",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                LibraryHeaderPillActionIcon(
                                    icon = Icons.Rounded.Link,
                                    contentDescription = "Gắn liên kết & quét nhiều sách",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    highlighted = false,
                                    testTagName = "library_link_menu_button",
                                    onClick = { showQuickLinkMenu = true }
                                )
                            }
                        }

                        Neo3DDropdownMenu(
                            expanded = showQuickLinkMenu,
                            onDismissRequest = { showQuickLinkMenu = false },
                            containerColor = neoPaperSurfaceColor()
                        ) {
                            val itemDividerColor = neoInkBorderColor().copy(alpha = 0.16f)
                            val badgeBg = neoSecondaryPaperColor()
                            val badgeBorder = neoInkBorderColor()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Cài đặt đọc sách",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(badgeBg)
                                            .border(1.2.dp, badgeBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = null,
                                            tint = accentBlue,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    showQuickLinkMenu = false
                                    onOpenReaderGeneralSettingsClick()
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                thickness = 1.dp,
                                color = itemDividerColor
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Tạo bộ sưu tập",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(badgeBg)
                                            .border(1.2.dp, badgeBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CollectionsBookmark,
                                            contentDescription = null,
                                            tint = LibraryCoralRed,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    showQuickLinkMenu = false
                                    showCreateCollectionDialog = true
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                thickness = 1.dp,
                                color = itemDividerColor
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Nhập nhiều sách",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = accentBlue
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(accentBlue.copy(alpha = 0.14f))
                                            .border(1.2.dp, badgeBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = accentBlue,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("menu_import_multiple_books"),
                                onClick = {
                                    showQuickLinkMenu = false
                                    onImportBookClick()
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                thickness = 1.dp,
                                color = itemDividerColor
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Nhập bộ sưu tập",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = LibraryCoralRed
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(LibraryCoralRed.copy(alpha = 0.14f))
                                            .border(1.2.dp, badgeBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CollectionsBookmark,
                                            contentDescription = null,
                                            tint = LibraryCoralRed,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("menu_import_collection"),
                                onClick = {
                                    showQuickLinkMenu = false
                                    onImportCollectionClick()
                                }
                            )
                        }
                    }
                }

                // 2. Small Stats Subtitle right beneath Header Title (chỉ hiện số lượng sách)
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "${books.size} cuốn sách",
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("library_stats_subtitle")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 3. Neo-Brutalist 3D Inked Search Pill + Circular Filter Stamp Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 3.dp, bottom = 3.dp)
                            .height(38.dp)
                            .neoHardOffsetShadow(cornerRadius = 999.dp, offsetX = 3.dp, offsetY = 3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(neoPaperSurfaceColor())
                            .border(1.5.dp, neoInkBorderColor(), RoundedCornerShape(50))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Tên sách, tác giả, sách nói...",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            keyboardController?.hide()
                                            if (mainSearchMatches.isNotEmpty()) {
                                                mainSearchJumpNonce++
                                            }
                                        }
                                    ),
                                    textStyle = TextStyle(
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(IosBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("library_search_input")
                                )
                            }
                            if (isGlideSearchMode && activeFilter == LibraryFilterMode.BOOKS && searchQuery.isNotBlank()) {
                                LibrarySearchMatchNavigator(
                                    matchCount = mainSearchMatches.size,
                                    currentMatchIndex = mainSearchMatchIndex,
                                    onPrev = {
                                        if (mainSearchMatches.isNotEmpty()) {
                                            mainSearchMatchIndex =
                                                (mainSearchMatchIndex - 1 + mainSearchMatches.size) % mainSearchMatches.size
                                            mainSearchJumpNonce++
                                        }
                                    },
                                    onNext = {
                                        if (mainSearchMatches.isNotEmpty()) {
                                            mainSearchMatchIndex =
                                                (mainSearchMatchIndex + 1) % mainSearchMatches.size
                                            mainSearchJumpNonce++
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            if (searchQuery.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { searchQuery = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Xóa tìm kiếm",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    val hasActiveSortOrStatus = sortOption != LibrarySortOption.RECENT ||
                        statusFilter != LibraryReadStatusFilter.ALL
                    Ios3DCircleIconButton(
                        onClick = { showFilterSheet = true },
                        size = 38.dp,
                        highlighted = hasActiveSortOrStatus,
                        highlightBg = IosOrange,
                        modifier = Modifier.testTag("library_filter_sliders_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Bộ lọc & sắp xếp",
                            tint = if (hasActiveSortOrStatus) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(9.dp))

                // 4. Two Rows of Swiss Neo-Brutalist Inked Pill Filter Chips (Unified 3-Layer Sliding Droplet)
                LibraryTwoRowFilterBar(
                    selected = activeFilter,
                    duplicateGroupCount = visibleDuplicateGroups.size,
                    onSelect = { activeFilter = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Multi-select batch toolbar when active (hỗ trợ cả Thư viện chính lẫn Bộ sưu tập: Chuyển đi / Xóa)
            AnimatedVisibility(visible = isMultiSelectMode) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF3F4F6),
                    border = BorderStroke(0.8.dp, subtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Đã chọn ${selectedBookIds.size} sách",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selectedBookIds.isNotEmpty()) {
                                val currentCol = activeCollection
                                if (currentCol != null) {
                                    TextButton(
                                        onClick = {
                                            val selectedBooks = books.filter { it.id in selectedBookIds }
                                            movingFromCollectionId = currentCol.id
                                            assignCollectionBooks = selectedBooks
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("collection_multi_move_button")
                                    ) {
                                        Text(
                                            text = "Chuyển đi",
                                            fontSize = 12.sp,
                                            color = accentBlue,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    TwoTapDeletePillButton(
                                        label = "Xóa",
                                        armedLabel = "Bấm lại xóa",
                                        key = selectedBookIds.size,
                                        onConfirmedDelete = {
                                            val remaining = currentCol.bookIds.filterNot { it in selectedBookIds }.toSet()
                                            onSetCollectionBooks(currentCol.id, remaining)
                                            selectedBookIds = emptySet()
                                            isMultiSelectMode = false
                                        },
                                        modifier = Modifier.testTag("collection_multi_delete_button")
                                    )
                                } else {
                                    TextButton(
                                        onClick = {
                                            val selectedBooks = books.filter { it.id in selectedBookIds }
                                            movingFromCollectionId = null
                                            assignCollectionBooks = selectedBooks
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Sưu tập", fontSize = 12.sp, color = accentBlue, fontWeight = FontWeight.SemiBold)
                                    }
                                    TwoTapDeletePillButton(
                                        label = "Xóa",
                                        armedLabel = "Bấm lại xóa",
                                        key = selectedBookIds.size,
                                        onConfirmedDelete = {
                                            selectedBookIds.forEach { onDeleteBook(it) }
                                            selectedBookIds = emptySet()
                                            isMultiSelectMode = false
                                        },
                                        modifier = Modifier.testTag("library_multi_delete_button")
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    isMultiSelectMode = false
                                    selectedBookIds = emptySet()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Xong", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 5. Main Scrollable Content Area (with bottom padding 96.dp for Floating Bottom Nav Bar)
            val tabViewKey = LibraryTabViewKey(
                filter = activeFilter,
                collectionId = activeCollection?.id,
                drillTitle = drillDownGroup?.title
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { if (it.width > 0 && it.height > 0) rootSizePx = it }
            ) {
                AnimatedContent(
                    targetState = tabViewKey,
                    transitionSpec = {
                        val enteringSubView = (targetState.collectionId != null || targetState.drillTitle != null) &&
                            (initialState.collectionId == null && initialState.drillTitle == null)
                        val leavingSubView = (targetState.collectionId == null && targetState.drillTitle == null) &&
                            (initialState.collectionId != null || initialState.drillTitle != null)
                        val movingForward = when {
                            enteringSubView -> true
                            leavingSubView -> false
                            else -> targetState.filter.ordinal >= initialState.filter.ordinal
                        }
                        val enter = slideInHorizontally(
                            initialOffsetX = { w ->
                                if (movingForward) (w * 0.16f).toInt() else -(w * 0.16f).toInt()
                            },
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                        ) + fadeIn(animationSpec = tween(durationMillis = 190))
                        val exit = slideOutHorizontally(
                            targetOffsetX = { w ->
                                if (movingForward) -(w * 0.12f).toInt() else (w * 0.12f).toInt()
                            },
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                        ) + fadeOut(animationSpec = tween(durationMillis = 150))
                        enter togetherWith exit
                    },
                    label = "library_sub_tab_spring_transition",
                    modifier = Modifier.fillMaxSize()
                ) { viewKey ->
                    val currentActiveCollection = viewKey.collectionId?.let { id ->
                        collections.firstOrNull { it.id == id }
                    }
                    val currentDrillDown = if (viewKey.drillTitle != null && drillDownGroup?.title == viewKey.drillTitle) {
                        drillDownGroup
                    } else {
                        null
                    }
                    when {
                        currentActiveCollection != null -> {
                            val booksInCollection = remember(books, currentActiveCollection.bookIds) {
                                val map = books.associateBy { it.id }
                                currentActiveCollection.bookIds.mapNotNull { map[it] }
                            }
                            val filteredCollectionBooks = remember(booksInCollection, collectionSearchQuery) {
                                val q = normalizeCollectionSearchQuery(collectionSearchQuery)
                                if (q.isEmpty()) {
                                    booksInCollection
                                } else {
                                    booksInCollection.filter { book ->
                                        normalizeCollectionSearchQuery(book.title).contains(q) ||
                                            normalizeCollectionSearchQuery(book.author).contains(q)
                                    }
                                }
                            }
                            if (booksInCollection.isEmpty()) {
                                LibraryEmptyStateCard(
                                    icon = Icons.Rounded.CollectionsBookmark,
                                    title = "Bộ sưu tập chưa có sách",
                                    subtitle = "Bấm \"+ Thêm sách\" ở góc trên để thêm sách vào bộ sưu tập này.",
                                    actionLabel = "+ Thêm sách",
                                    onActionClick = { pickerTargetCollection = currentActiveCollection }
                                )
                            } else if (!isGlideSearchMode && filteredCollectionBooks.isEmpty()) {
                                LibraryEmptyStateCard(
                                    icon = Icons.Rounded.Search,
                                    title = "Không tìm thấy sách phù hợp",
                                    subtitle = "Không có cuốn nào khớp \"$collectionSearchQuery\" trong bộ sưu tập này.",
                                    actionLabel = "Xóa tìm kiếm",
                                    onActionClick = { collectionSearchQuery = "" }
                                )
                            } else {
                                val displayedCollectionBooks = if (isGlideSearchMode) booksInCollection else filteredCollectionBooks
                                LibraryBooksDisplaySwitch(
                                    viewMode = viewMode,
                                    books = displayedCollectionBooks,
                                    isMultiSelectMode = isMultiSelectMode,
                                    selectedBookIds = selectedBookIds,
                                    dividerColor = dividerColor,
                                    deleteLabel = "Gỡ khỏi bộ sưu tập",
                                    onToggleSelect = { id ->
                                        selectedBookIds = if (id in selectedBookIds) selectedBookIds - id else selectedBookIds + id
                                    },
                                    onOpenBook = { book, origin ->
                                        onBookCardOriginCaptured(origin)
                                        onOpenBook(book)
                                    },
                                    onEditBook = {
                                        onClearPickedEditCoverUri()
                                        editingBook = it
                                    },
                                    onPreTranslateBook = onRequestPreTranslateBook,
                                    onCleanBook = onCleanBookInPlace,
                                    onExportBook = onExportBook,
                                    onAddToCollection = {
                                        movingFromCollectionId = null
                                        assignCollectionBooks = listOf(it)
                                    },
                                    onDeleteBook = { bookId ->
                                        val remaining = currentActiveCollection.bookIds.filterNot { it == bookId }.toSet()
                                        onSetCollectionBooks(currentActiveCollection.id, remaining)
                                    },
                                    showWarmBookshelfLamp = true,
                                    warmLampHeight = if (isCollectionSearchOpen) 106.dp else 152.dp,
                                    highlightedBookId = if (isGlideSearchMode) activeCollectionMatchBookId else null,
                                    matchedBookIds = if (isGlideSearchMode) collectionMatchedBookIds else emptySet(),
                                    searchJumpNonce = collectionSearchJumpNonce
                                )
                            }
                        }

                        currentDrillDown != null -> {
                            val groupBooks = currentDrillDown.books
                            LibraryBooksDisplaySwitch(
                                viewMode = viewMode,
                                books = groupBooks,
                                isMultiSelectMode = isMultiSelectMode,
                                selectedBookIds = selectedBookIds,
                                dividerColor = dividerColor,
                                deleteLabel = "Xóa khỏi thư viện",
                                onToggleSelect = { id ->
                                    selectedBookIds = if (id in selectedBookIds) selectedBookIds - id else selectedBookIds + id
                                },
                                onOpenBook = { book, origin ->
                                    onBookCardOriginCaptured(origin)
                                    onOpenBook(book)
                                },
                                onEditBook = {
                                    onClearPickedEditCoverUri()
                                    editingBook = it
                                },
                                onPreTranslateBook = onRequestPreTranslateBook,
                                onCleanBook = onCleanBookInPlace,
                                onExportBook = onExportBook,
                                onAddToCollection = { assignCollectionBooks = listOf(it) },
                                onDeleteBook = onDeleteBook,
                                showWarmBookshelfLamp = true,
                                warmLampHeight = 152.dp
                            )
                        }

                        viewKey.filter == LibraryFilterMode.BOOK_VAULT -> {
                            LibraryMultiVersionCleanupContent(
                                groups = visibleDuplicateGroups,
                                dismissedGroupCount = dismissedDuplicateGroupKeys.size,
                                bookSizesBytes = bookSizesBytes,
                                selectedDeleteIds = selectedDuplicateDeleteIds,
                                onToggleSelectBook = { bookId ->
                                    selectedDuplicateDeleteIds = if (bookId in selectedDuplicateDeleteIds) {
                                        selectedDuplicateDeleteIds - bookId
                                    } else {
                                        selectedDuplicateDeleteIds + bookId
                                    }
                                },
                                onOpenBook = { book ->
                                    onBookCardOriginCaptured(TransformOrigin.Center)
                                    onOpenBook(book)
                                },
                                onDeleteSingleBook = { bookId ->
                                    selectedDuplicateDeleteIds = selectedDuplicateDeleteIds - bookId
                                    onDeleteBook(bookId)
                                },
                                onDeleteSelectedBooks = { idsToDelete ->
                                    selectedDuplicateDeleteIds = selectedDuplicateDeleteIds - idsToDelete
                                    onDeleteBooks(idsToDelete)
                                },
                                onKeepGroup = { groupKey, groupBookIds ->
                                    selectedDuplicateDeleteIds = selectedDuplicateDeleteIds - groupBookIds
                                    dismissedDuplicateGroupKeys = dismissedDuplicateGroupKeys + groupKey
                                },
                                onRestoreDismissedGroups = {
                                    dismissedDuplicateGroupKeys = emptySet()
                                }
                            )
                        }

                        viewKey.filter == LibraryFilterMode.BOOKS -> {
                            val displayedMainBooks = if (isGlideSearchMode) sortedStatusBooks else processedBooks
                            if (displayedMainBooks.isEmpty()) {
                                LibraryEmptyStateCard(
                                    icon = Icons.Rounded.AutoStories,
                                    title = if (!isGlideSearchMode && searchQuery.isNotBlank()) "Không tìm thấy sách phù hợp" else "Thư viện sách trống",
                                    subtitle = if (!isGlideSearchMode && searchQuery.isNotBlank()) {
                                        "Thử nhập từ khóa khác hoặc xóa bộ lọc tìm kiếm."
                                    } else {
                                        "Bấm dấu + ở góc trên bên phải để thêm sách EPUB hoặc PDF đọc hoàn toàn ngoại tuyến."
                                    },
                                    actionLabel = if (!isGlideSearchMode && searchQuery.isNotBlank()) "Xóa tìm kiếm" else "+ Nhập sách",
                                    onActionClick = {
                                        if (!isGlideSearchMode && searchQuery.isNotBlank()) {
                                            searchQuery = ""
                                        } else {
                                            onImportBookClick()
                                        }
                                    }
                                )
                            } else {
                                LibraryBooksDisplaySwitch(
                                    viewMode = viewMode,
                                    books = displayedMainBooks,
                                    isMultiSelectMode = isMultiSelectMode,
                                    selectedBookIds = selectedBookIds,
                                    dividerColor = dividerColor,
                                    deleteLabel = "Xóa khỏi thư viện",
                                    onToggleSelect = { id ->
                                        selectedBookIds = if (id in selectedBookIds) selectedBookIds - id else selectedBookIds + id
                                    },
                                    onOpenBook = { book, origin ->
                                        onBookCardOriginCaptured(origin)
                                        onOpenBook(book)
                                    },
                                    onEditBook = {
                                        onClearPickedEditCoverUri()
                                        editingBook = it
                                    },
                                    onPreTranslateBook = onRequestPreTranslateBook,
                                    onCleanBook = onCleanBookInPlace,
                                    onExportBook = onExportBook,
                                    onAddToCollection = { assignCollectionBooks = listOf(it) },
                                    onDeleteBook = onDeleteBook,
                                    highlightedBookId = if (isGlideSearchMode) activeMainMatchBookId else null,
                                    matchedBookIds = if (isGlideSearchMode) mainMatchedBookIds else emptySet(),
                                    searchJumpNonce = mainSearchJumpNonce
                                )
                            }
                        }

                        viewKey.filter == LibraryFilterMode.AUTHORS -> {
                            val authorGroups = remember(processedBooks) {
                                processedBooks
                                    .groupBy { it.author.ifBlank { "Chưa rõ tác giả" } }
                                    .entries
                                    .sortedByDescending { it.value.size }
                            }
                            LibraryCategoryGroupList(
                                icon = Icons.Rounded.Person,
                                emptyTitle = "Chưa có dữ liệu tác giả",
                                emptySubtitle = "Thêm sách EPUB hoặc PDF vào thư viện để tự động phân nhóm theo tác giả.",
                                groups = authorGroups.map { it.key to it.value },
                                subtleBorder = subtleBorder,
                                dividerColor = dividerColor,
                                onOpenGroup = { title, items ->
                                    drillDownGroup = LibraryGroupDrillDown(title, items)
                                }
                            )
                        }

                        viewKey.filter == LibraryFilterMode.FORMATS -> {
                            val formatGroups = remember(processedBooks) {
                                processedBooks
                                    .groupBy { it.sourceType.uppercase().ifBlank { "EPUB" } }
                                    .entries
                                    .sortedByDescending { it.value.size }
                            }
                            LibraryCategoryGroupList(
                                icon = Icons.Rounded.Description,
                                emptyTitle = "Chưa có định dạng sách nào",
                                emptySubtitle = "Thư viện hỗ trợ đọc ngoại tuyến sách định dạng EPUB và PDF.",
                                groups = formatGroups.map { "Định dạng ${it.key}" to it.value },
                                subtleBorder = subtleBorder,
                                dividerColor = dividerColor,
                                onOpenGroup = { title, items ->
                                    drillDownGroup = LibraryGroupDrillDown(title, items)
                                }
                            )
                        }

                        viewKey.filter == LibraryFilterMode.GENRES -> {
                            val genreGroups = remember(processedBooks) {
                                val hasCustomGenre = processedBooks.any { it.genre.isNotBlank() }
                                if (hasCustomGenre) {
                                    processedBooks
                                        .groupBy { it.genre.ifBlank { "Chưa phân loại thể loại" } }
                                        .entries
                                        .sortedByDescending { it.value.size }
                                        .map { it.key to it.value }
                                } else {
                                    buildList {
                                        val reading = processedBooks.filter { computeBookProgressPercent(it) in 1..99 }
                                        val unread = processedBooks.filter { computeBookProgressPercent(it) == 0 }
                                        val done = processedBooks.filter { computeBookProgressPercent(it) >= 100 }
                                        if (reading.isNotEmpty()) add("Đang đọc dở" to reading)
                                        if (unread.isNotEmpty()) add("Sách mới chưa đọc" to unread)
                                        if (done.isNotEmpty()) add("Đã đọc hoàn tất" to done)
                                    }
                                }
                            }
                            LibraryCategoryGroupList(
                                icon = Icons.Rounded.Category,
                                emptyTitle = "Chưa có phân loại sách",
                                emptySubtitle = "Bấm ⋮ → Sửa trên mỗi cuốn sách để gắn thể loại, hoặc xem theo trạng thái đọc.",
                                groups = genreGroups,
                                subtleBorder = subtleBorder,
                                dividerColor = dividerColor,
                                onOpenGroup = { title, items ->
                                    drillDownGroup = LibraryGroupDrillDown(title, items)
                                }
                            )
                        }

                        viewKey.filter == LibraryFilterMode.AUDIOBOOKS -> {
                            LibraryAudiobooksSection(
                                audiobooks = audiobooks,
                                audiobookCollections = audiobookCollections,
                                pendingImportedAudiobookIds = pendingImportedAudiobookIds,
                                searchQuery = searchQuery,
                                isImporting = isImportingAudiobook,
                                playbackState = externalAudiobookState,
                                pickedEditCoverUri = pickedEditCoverUri,
                                onPickEditCoverFromGallery = onPickEditCoverFromGallery,
                                onClearPickedEditCoverUri = onClearPickedEditCoverUri,
                                onImportAudiobooksClick = onImportAudiobooksClick,
                                onPlayOrToggle = onPlayOrToggleAudiobook,
                                onSaveAudiobookEdit = onSaveAudiobookEdit,
                                onResetAudiobookProgress = onResetAudiobookProgress,
                                onExportAudiobook = onExportAudiobook,
                                onDeleteAudiobook = onDeleteAudiobook,
                                onDismissPendingImportPrompt = onDismissPendingAudiobookImportPrompt,
                                onCreateAudiobookCollection = onCreateAudiobookCollection,
                                onAddAudiobooksToCollections = onAddAudiobooksToCollections,
                                onSetCollectionsForAudiobook = onSetCollectionsForAudiobook,
                                onRenameAudiobookCollection = onRenameAudiobookCollection,
                                onDeleteAudiobookCollection = onDeleteAudiobookCollection
                            )
                        }

                        viewKey.filter == LibraryFilterMode.COLLECTIONS -> {
                            CollectionsTabContent(
                                collections = collections,
                                allBooks = books,
                                subtleBorder = subtleBorder,
                                dividerColor = dividerColor,
                                accentBlue = accentBlue,
                                onCreateCollectionClick = { showCreateCollectionDialog = true },
                                onOpenCollection = { openedCollectionId = it.id },
                                onAddBooksToCollectionClick = { pickerTargetCollection = it },
                                onRenameCollectionClick = { renamingCollection = it },
                                onChangeCollectionColorClick = { coloringCollection = it },
                                onDeleteCollection = onDeleteCollection
                            )
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheet: Neo-Brutalist Raised-Block Sort, Read Status Filter & Reader General Settings
    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val filterInk = neoInkBorderColor()
        val filterShadow = neoHardShadowColor()
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.background,
            scrimColor = Color(0x66000000),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 40.dp, height = 5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(filterInk.copy(alpha = 0.35f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .testTag("library_sort_filter_sheet"),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Text(
                    text = "Sắp xếp & Bộ lọc",
                    fontSize = 9.6.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("library_sort_filter_title")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Trạng thái đọc",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.84f)
                    )
                    LibraryPillDropdownSelector(
                        selectedLabel = statusFilter.label,
                        options = LibraryReadStatusFilter.entries,
                        selectedOption = statusFilter,
                        optionLabel = { it.label },
                        onSelectOption = { statusFilter = it },
                        leadingIcon = Icons.Rounded.FilterList,
                        testTagPrefix = "library_status_dropdown",
                        fontScale = 0.8f,
                        modifier = Modifier.weight(1.16f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Sắp xếp",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.84f)
                    )
                    LibraryPillDropdownSelector(
                        selectedLabel = sortOption.label,
                        options = LibrarySortOption.entries,
                        selectedOption = sortOption,
                        optionLabel = { it.label },
                        onSelectOption = { sortOption = it },
                        leadingIcon = Icons.AutoMirrored.Rounded.Sort,
                        testTagPrefix = "library_sort_dropdown",
                        fontScale = 0.8f,
                        modifier = Modifier.weight(1.16f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Chế độ xem",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.84f)
                    )
                    LibraryPillDropdownSelector(
                        selectedLabel = viewMode.label,
                        options = LibraryViewMode.entries,
                        selectedOption = viewMode,
                        optionLabel = { it.label },
                        optionIcon = { it.icon },
                        onSelectOption = { selected ->
                            viewMode = selected
                            libraryUiPrefs.edit().putString("library_view_mode", selected.storageKey).apply()
                        },
                        leadingIcon = viewMode.icon,
                        testTagPrefix = "library_view_mode_dropdown",
                        fontScale = 0.8f,
                        modifier = Modifier.weight(1.16f)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                NeoBrutalistPressBox(
                    onClick = {
                        showFilterSheet = false
                        onOpenReaderGeneralSettingsClick()
                    },
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    containerColor = accentBlue,
                    borderColor = filterInk,
                    shadowColor = filterShadow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Cài đặt đọc sách",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    // Dialog: Library Info Stats
    if (showInfoDialog) {
        LibraryInfoStatsDialog(
            books = books,
            collectionsCount = collections.size,
            isDarkMode = isDarkMode,
            onToggleDarkMode = onToggleDarkMode,
            onOpenReaderSettings = onOpenReaderGeneralSettingsClick,
            onDismiss = { showInfoDialog = false }
        )
    }

    // Dialog 1: Create new Collection
    if (showCreateCollectionDialog) {
        CreateCollectionDialog(
            onConfirm = { name ->
                onCreateCollection(name)
                showCreateCollectionDialog = false
            },
            onDismiss = { showCreateCollectionDialog = false }
        )
    }

    // Dialog 1b: Rename Collection
    val colBeingRenamed = renamingCollection
    if (colBeingRenamed != null) {
        RenameCollectionDialog(
            currentName = colBeingRenamed.name,
            onConfirm = { newName ->
                onRenameCollection(colBeingRenamed.id, newName)
                renamingCollection = null
            },
            onDismiss = { renamingCollection = null }
        )
    }

    // Dialog 1c: Change Collection Background Color
    val colBeingColored = coloringCollection
    if (colBeingColored != null) {
        CollectionColorPickerDialog(
            collectionName = colBeingColored.name,
            currentColorArgb = colBeingColored.colorArgb,
            onSelectColor = { argb ->
                onUpdateCollectionColor(colBeingColored.id, argb)
                coloringCollection = null
            },
            onDismiss = { coloringCollection = null }
        )
    }

    // Dialog 2: Multi-select books to add to a Collection
    val targetCol = pickerTargetCollection
    if (targetCol != null) {
        AddBooksToCollectionDialog(
            collection = targetCol,
            allBooks = LibraryManager.sortAllBooks(books),
            onSaveSelection = { selectedIds ->
                onSetCollectionBooks(targetCol.id, selectedIds)
                pickerTargetCollection = null
            },
            onDismiss = { pickerTargetCollection = null }
        )
    }

    // Dialog 3: Quick add or move 1 or multiple books to an existing Collection
    val booksToAssign = assignCollectionBooks
    if (!booksToAssign.isNullOrEmpty()) {
        val sourceColId = movingFromCollectionId
        val label = if (booksToAssign.size == 1) {
            booksToAssign.first().title
        } else {
            "${booksToAssign.size} cuốn sách đã chọn"
        }
        PickCollectionForBookDialog(
            titleLabel = label,
            existingBookIds = booksToAssign.map { it.id }.toSet(),
            collections = collections,
            dialogTitle = if (sourceColId != null) "Chuyển đến bộ sưu tập" else "Thêm vào bộ sưu tập",
            onSelectCollection = { col ->
                val movedIds = booksToAssign.map { it.id }.toSet()
                booksToAssign.forEach { b -> onAddBookToCollection(col.id, b.id) }
                if (sourceColId != null && sourceColId != col.id) {
                    val sourceCol = collections.firstOrNull { it.id == sourceColId }
                    if (sourceCol != null) {
                        val remaining = sourceCol.bookIds.filterNot { it in movedIds }.toSet()
                        onSetCollectionBooks(sourceCol.id, remaining)
                    }
                }
                assignCollectionBooks = null
                movingFromCollectionId = null
                if (isMultiSelectMode) {
                    isMultiSelectMode = false
                    selectedBookIds = emptySet()
                }
            },
            onCreateNewClick = {
                assignCollectionBooks = null
                movingFromCollectionId = null
                showCreateCollectionDialog = true
            },
            onDismiss = {
                assignCollectionBooks = null
                movingFromCollectionId = null
            }
        )
    }

    // Dialog 4: Streamlined Multi-Format Import & Unified 2-Layer Deep-Clean Workflow
    LibraryImportFlowDialogs(
        flowState = importFlowState,
        existingCollections = collections,
        onConfirmCollectionImportName = onConfirmCollectionImportName,
        onChooseScanClean = onChooseScanClean,
        onChooseSkipScan = onChooseSkipScan,
        onChooseKeepOriginal = onChooseKeepOriginal,
        onChooseConvertToEpub = onChooseConvertToEpub,
        onCancelScan = onCancelImportScan,
        onFinishScanDone = onFinishScanDone,
        onOpenSaveMode = onOpenSaveModeChoice,
        onBackToCompleted = onBackToScanCompleted,
        onSaveOverwriteOriginal = onSaveOverwriteOriginal,
        onSaveNewCopy = onSaveNewCopyClick,
        onDismiss = onDismissImportFlow
    )

    // Dialog 5: Sửa thông tin sách (Tên, Tác giả, Thể loại, Trạng thái đọc & tạo ảnh bìa / chọn ảnh)
    val bookBeingEdited = editingBook
    if (bookBeingEdited != null) {
        EditLibraryBookDialog(
            book = bookBeingEdited,
            pickedCoverUri = pickedEditCoverUri,
            onPickCoverFromGallery = onPickEditCoverFromGallery,
            onClearPickedCoverUri = onClearPickedEditCoverUri,
            onSave = { title, author, genre, template, customUri, accentColor, readingStatus ->
                onSaveBookEdit(bookBeingEdited.id, title, author, genre, template, customUri, accentColor, readingStatus)
                onClearPickedEditCoverUri()
                editingBook = null
            },
            onDismiss = {
                onClearPickedEditCoverUri()
                editingBook = null
            }
        )
    }

    // Dialog 6: Dịch toàn bộ sách & Làm sạch tại chỗ từ menu ⋮
    LibraryBookActionDialogs(
        actionState = bookActionState,
        onStartTranslate = onStartPreTranslateBook,
        onOpenBook = onOpenBook,
        onCancel = onCancelBookAction,
        onDismiss = onDismissBookAction
    )
}

@Composable
private fun LibraryHeaderPillActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    highlighted: Boolean,
    testTagName: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (highlighted) LibraryCoralSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun LibraryTwoRowFilterBar(
    selected: LibraryFilterMode,
    duplicateGroupCount: Int,
    onSelect: (LibraryFilterMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val ink = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val vaultShellColor = neoPaperSurfaceColor()
    val trackShellColor = neoSecondaryPaperColor()

    val row1GroupItems = remember {
        listOf(
            LibraryFilterMode.BOOKS,
            LibraryFilterMode.AUTHORS,
            LibraryFilterMode.AUDIOBOOKS
        )
    }
    val row2GroupItems = remember {
        listOf(
            LibraryFilterMode.GENRES,
            LibraryFilterMode.FORMATS,
            LibraryFilterMode.COLLECTIONS
        )
    }

    var parentCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val tabCoords = remember { mutableMapOf<LibraryFilterMode, LayoutCoordinates>() }
    val shellCoords = remember { mutableMapOf<Int, LayoutCoordinates>() }
    val tabBounds = remember { mutableStateMapOf<LibraryFilterMode, Rect>() }
    val shellBounds = remember { mutableStateMapOf<Int, Rect>() }

    fun updateTabRect(mode: LibraryFilterMode, coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        tabCoords[mode] = coords
        val parent = parentCoords
        val rect = if (parent != null && parent.isAttached) {
            parent.localBoundingBoxOf(coords, clipBounds = false)
        } else {
            return
        }
        if (rect.width <= 0f || rect.height <= 0f) return
        val prev = tabBounds[mode]
        if (prev == null ||
            abs(prev.left - rect.left) > 0.5f ||
            abs(prev.top - rect.top) > 0.5f ||
            abs(prev.width - rect.width) > 0.5f ||
            abs(prev.height - rect.height) > 0.5f
        ) {
            tabBounds[mode] = rect
        }
    }

    fun updateShellRect(shellIndex: Int, coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        shellCoords[shellIndex] = coords
        val parent = parentCoords
        val rect = if (parent != null && parent.isAttached) {
            parent.localBoundingBoxOf(coords, clipBounds = false)
        } else {
            return
        }
        if (rect.width <= 0f || rect.height <= 0f) return
        val prev = shellBounds[shellIndex]
        if (prev == null ||
            abs(prev.left - rect.left) > 0.5f ||
            abs(prev.top - rect.top) > 0.5f ||
            abs(prev.width - rect.width) > 0.5f ||
            abs(prev.height - rect.height) > 0.5f
        ) {
            shellBounds[shellIndex] = rect
        }
    }

    Box(
        modifier = modifier.onGloballyPositioned { containerCoords ->
            if (!containerCoords.isAttached) return@onGloballyPositioned
            parentCoords = containerCoords
            tabCoords.forEach { (mode, childCoords) ->
                if (childCoords.isAttached) {
                    val rect = containerCoords.localBoundingBoxOf(childCoords, clipBounds = false)
                    if (rect.width > 0f && rect.height > 0f) {
                        val prev = tabBounds[mode]
                        if (prev == null ||
                            abs(prev.left - rect.left) > 0.5f ||
                            abs(prev.top - rect.top) > 0.5f ||
                            abs(prev.width - rect.width) > 0.5f ||
                            abs(prev.height - rect.height) > 0.5f
                        ) {
                            tabBounds[mode] = rect
                        }
                    }
                }
            }
            shellCoords.forEach { (idx, childCoords) ->
                if (childCoords.isAttached) {
                    val rect = containerCoords.localBoundingBoxOf(childCoords, clipBounds = false)
                    if (rect.width > 0f && rect.height > 0f) {
                        val prev = shellBounds[idx]
                        if (prev == null ||
                            abs(prev.left - rect.left) > 0.5f ||
                            abs(prev.top - rect.top) > 0.5f ||
                            abs(prev.width - rect.width) > 0.5f ||
                            abs(prev.height - rect.height) > 0.5f
                        ) {
                            shellBounds[idx] = rect
                        }
                    }
                }
            }
        }
    ) {
        // LỚP 1 (Dưới cùng): Khung vỏ viên thuốc, viền đen và bóng đổ khối nổi của cả 2 hàng tab
        Box(
            modifier = Modifier
                .matchParentSize()
                .zIndex(0f)
        ) {
            for (shellIdx in 0..2) {
                val rect = shellBounds[shellIdx] ?: continue
                val shellFill = if (shellIdx == 0) vaultShellColor else trackShellColor
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(rect.left.roundToInt(), rect.top.roundToInt())
                        }
                        .size(
                            width = with(density) { rect.width.coerceAtLeast(1f).toDp() },
                            height = with(density) { rect.height.coerceAtLeast(1f).toDp() }
                        )
                        .neoHardOffsetShadow(
                            cornerRadius = 999.dp,
                            offsetX = 2.5.dp,
                            offsetY = 2.5.dp,
                            shadowColor = hardShadow
                        )
                        .clip(RoundedCornerShape(50))
                        .background(shellFill)
                        .border(width = 1.5.dp, color = ink, shape = RoundedCornerShape(50))
                )
            }
        }

        var anyChipPressed by remember { mutableStateOf(false) }

        // LỚP 2 (Ở giữa): Duy nhất 1 viên giọt nước màu trắng sữa đục trong suốt nội suy đồng thời (X, Y, Rộng, Cao) + hiệu ứng bè ra vật lý
        Box(
            modifier = Modifier
                .matchParentSize()
                .zIndex(1f)
        ) {
            val targetRect = tabBounds[selected]
            if (targetRect != null) {
                val dropletSpring = remember {
                    spring<Float>(
                        dampingRatio = 0.64f,
                        stiffness = 380f
                    )
                }
                val animLeft by animateFloatAsState(
                    targetValue = targetRect.left,
                    animationSpec = dropletSpring,
                    label = "library_filter_droplet_left"
                )
                val animTop by animateFloatAsState(
                    targetValue = targetRect.top,
                    animationSpec = dropletSpring,
                    label = "library_filter_droplet_top"
                )
                val animWidth by animateFloatAsState(
                    targetValue = targetRect.width,
                    animationSpec = dropletSpring,
                    label = "library_filter_droplet_width"
                )
                val animHeight by animateFloatAsState(
                    targetValue = targetRect.height,
                    animationSpec = dropletSpring,
                    label = "library_filter_droplet_height"
                )

                val dxPx = kotlin.math.abs(animLeft - targetRect.left)
                val dyPx = kotlin.math.abs(animTop - targetRect.top)
                val normTravel = ((dxPx + dyPx) / targetRect.width.coerceAtLeast(48f)).coerceIn(0f, 1.4f)
                val dropletStretchX by animateFloatAsState(
                    targetValue = (1f + normTravel * 0.20f + if (anyChipPressed) 0.14f else 0f).coerceAtMost(1.30f),
                    animationSpec = spring(dampingRatio = 0.44f, stiffness = 460f),
                    label = "library_filter_droplet_stretch_x"
                )
                val dropletSquishY by animateFloatAsState(
                    targetValue = (1f - normTravel * 0.12f - if (anyChipPressed) 0.12f else 0f).coerceAtLeast(0.80f),
                    animationSpec = spring(dampingRatio = 0.44f, stiffness = 460f),
                    label = "library_filter_droplet_squish_y"
                )

                NeoLiquidGlassDropletPill(
                    borderColor = if (isDark) Color.White else ink,
                    shadowColor = hardShadow,
                    borderWidth = 1.15.dp,
                    shadowOffset = 1.1.dp,
                    stretchX = dropletStretchX,
                    squishY = dropletSquishY,
                    modifier = Modifier
                        .offset {
                            IntOffset(animLeft.roundToInt(), animTop.roundToInt())
                        }
                        .size(
                            width = with(density) { animWidth.coerceAtLeast(1f).toDp() },
                            height = with(density) { animHeight.coerceAtLeast(1f).toDp() }
                        )
                )
            }
        }

        // LỚP 3 (Trên cùng): Lớp chữ, biểu tượng và vùng nhận sự kiện bấm của cả 2 hàng tab
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
        ) {
            // Row 1: ["Kho sách"] + ["Sách", "Tác giả", "Bộ sách"]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isVaultSelected = selected == LibraryFilterMode.BOOK_VAULT
                val vaultInteraction = remember { MutableInteractionSource() }
                val vaultPressed by vaultInteraction.collectIsPressedAsState()
                LaunchedEffect(vaultPressed) {
                    anyChipPressed = vaultPressed
                }
                val vaultScaleX by animateFloatAsState(
                    targetValue = if (vaultPressed) 1.10f else 1f,
                    animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
                    label = "vault_chip_scale_x"
                )
                val vaultScaleY by animateFloatAsState(
                    targetValue = if (vaultPressed) 0.90f else 1f,
                    animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
                    label = "vault_chip_scale_y"
                )
                val selectedInk = if (isDark) Color.White else NeoInkLight
                val vaultIconTint by animateColorAsState(
                    targetValue = if (isVaultSelected) selectedInk else LibraryCloudAccent,
                    animationSpec = tween(150),
                    label = "vault_icon_tint"
                )
                val vaultTextColor by animateColorAsState(
                    targetValue = if (isVaultSelected) {
                        selectedInk
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    animationSpec = tween(150),
                    label = "vault_text_color"
                )
                val vaultBadgeColor by animateColorAsState(
                    targetValue = if (isVaultSelected) Color(0xFFC82834) else Color(0xFFC82834),
                    animationSpec = tween(150),
                    label = "vault_badge_color"
                )

                Box(
                    modifier = Modifier
                        .padding(end = 2.5.dp, bottom = 2.5.dp)
                        .height(34.dp)
                        .onGloballyPositioned { coords -> updateShellRect(0, coords) }
                        .padding(2.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                updateTabRect(LibraryFilterMode.BOOK_VAULT, coords)
                            }
                            .clip(RoundedCornerShape(50))
                            .clickable(
                                interactionSource = vaultInteraction,
                                indication = null,
                                onClick = { onSelect(LibraryFilterMode.BOOK_VAULT) }
                            )
                            .testTag("library_chip_book_vault"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = vaultScaleX
                                    scaleY = vaultScaleY
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cloud,
                                contentDescription = null,
                                tint = vaultIconTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = LibraryFilterMode.BOOK_VAULT.label,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (isVaultSelected) FontWeight.ExtraBold else FontWeight.Bold,
                                color = vaultTextColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (duplicateGroupCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(vaultBadgeColor)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$duplicateGroupCount",
                                        fontSize = 10.sp,
                                        lineHeight = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Connected group slots: ["Sách", "Tác giả", "Bộ sách"]
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 2.5.dp, bottom = 2.5.dp)
                        .height(34.dp)
                        .onGloballyPositioned { coords -> updateShellRect(1, coords) }
                        .padding(2.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row1GroupItems.forEach { mode ->
                        LibraryFilterTabSlot(
                            mode = mode,
                            isSelected = mode == selected,
                            onSelect = onSelect,
                            onPressedChanged = { pressed -> anyChipPressed = pressed },
                            onMeasured = { coords -> updateTabRect(mode, coords) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(7.dp))

            // Row 2: Connected group slots ["Thể loại", "Định dạng", "Sưu tập"]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 2.5.dp, bottom = 2.5.dp)
                    .height(34.dp)
                    .onGloballyPositioned { coords -> updateShellRect(2, coords) }
                    .padding(2.5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row2GroupItems.forEach { mode ->
                    LibraryFilterTabSlot(
                        mode = mode,
                        isSelected = mode == selected,
                        onSelect = onSelect,
                        onPressedChanged = { pressed -> anyChipPressed = pressed },
                        onMeasured = { coords -> updateTabRect(mode, coords) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterTabSlot(
    mode: LibraryFilterMode,
    isSelected: Boolean,
    onSelect: (LibraryFilterMode) -> Unit,
    onPressedChanged: (Boolean) -> Unit = {},
    onMeasured: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val textColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (isDark) Color.White else NeoInkLight
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(150),
        label = "filter_text_${mode.name}"
    )
    val segInteraction = remember { MutableInteractionSource() }
    val segPressed by segInteraction.collectIsPressedAsState()
    LaunchedEffect(segPressed) {
        onPressedChanged(segPressed)
    }
    val segScaleX by animateFloatAsState(
        targetValue = if (segPressed) 1.10f else 1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
        label = "filter_scale_x_${mode.name}"
    )
    val segScaleY by animateFloatAsState(
        targetValue = if (segPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
        label = "filter_scale_y_${mode.name}"
    )

    Box(
        modifier = modifier
            .onGloballyPositioned(onMeasured)
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = segInteraction,
                indication = null,
                onClick = { onSelect(mode) }
            )
            .testTag("library_chip_${mode.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = mode.label,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                scaleX = segScaleX
                scaleY = segScaleY
            }
        )
    }
}

/**
 * Modern iOS vertical book list matching reference design:
 * - Rounded book cover thumbnail on left (`50.dp x 72.dp`)
 * - Bold black title (`15.sp`), gray author subtitle (`13.sp`)
 * - Coral-red linear reading progress bar + percentage + soft pink pill tag with red text
 * - Three-dot overflow menu (`•••`) on far right
 * - Generous bottom content padding (`96.dp`) to clear the Floating Bottom Navigation Pill
 */
@Composable
private fun LibraryBooksDisplaySwitch(
    viewMode: LibraryViewMode,
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
    dividerColor: Color,
    deleteLabel: String,
    onToggleSelect: (String) -> Unit,
    onOpenBook: (LibraryBook, TransformOrigin) -> Unit,
    onEditBook: (LibraryBook) -> Unit,
    onPreTranslateBook: (LibraryBook) -> Unit,
    onCleanBook: (LibraryBook) -> Unit,
    onExportBook: (LibraryBook) -> Unit,
    onAddToCollection: (LibraryBook) -> Unit,
    onDeleteBook: (String) -> Unit,
    showWarmBookshelfLamp: Boolean = false,
    warmLampHeight: Dp = 152.dp,
    highlightedBookId: String? = null,
    matchedBookIds: Set<String> = emptySet(),
    searchJumpNonce: Int = 0
) {
    AnimatedContent(
        targetState = viewMode,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
        },
        label = "library_view_mode_transition",
        modifier = Modifier.fillMaxSize()
    ) { mode ->
        when (mode) {
            LibraryViewMode.LIST -> ModernBookVerticalList(
                books = books,
                isMultiSelectMode = isMultiSelectMode,
                selectedBookIds = selectedBookIds,
                dividerColor = dividerColor,
                deleteLabel = deleteLabel,
                onToggleSelect = onToggleSelect,
                onOpenBook = onOpenBook,
                onEditBook = onEditBook,
                onPreTranslateBook = onPreTranslateBook,
                onCleanBook = onCleanBook,
                onExportBook = onExportBook,
                onAddToCollection = onAddToCollection,
                onDeleteBook = onDeleteBook
            )

            LibraryViewMode.GRID_3_COL -> LibraryBookGrid3ColumnView(
                books = books,
                isMultiSelectMode = isMultiSelectMode,
                selectedBookIds = selectedBookIds,
                deleteLabel = deleteLabel,
                onToggleSelect = onToggleSelect,
                onOpenBook = onOpenBook,
                onEditBook = onEditBook,
                onPreTranslateBook = onPreTranslateBook,
                onCleanBook = onCleanBook,
                onExportBook = onExportBook,
                onAddToCollection = onAddToCollection,
                onDeleteBook = onDeleteBook,
                highlightedBookId = highlightedBookId,
                matchedBookIds = matchedBookIds,
                searchJumpNonce = searchJumpNonce
            )

            LibraryViewMode.GRID_2_COL -> LibraryBookGrid2ColumnView(
                books = books,
                isMultiSelectMode = isMultiSelectMode,
                selectedBookIds = selectedBookIds,
                deleteLabel = deleteLabel,
                onToggleSelect = onToggleSelect,
                onOpenBook = onOpenBook,
                onEditBook = onEditBook,
                onPreTranslateBook = onPreTranslateBook,
                onCleanBook = onCleanBook,
                onExportBook = onExportBook,
                onAddToCollection = onAddToCollection,
                onDeleteBook = onDeleteBook,
                highlightedBookId = highlightedBookId,
                matchedBookIds = matchedBookIds,
                searchJumpNonce = searchJumpNonce
            )

            LibraryViewMode.BOOKSHELF_3D -> LibraryBookshelf3DCarouselView(
                books = books,
                isMultiSelectMode = isMultiSelectMode,
                selectedBookIds = selectedBookIds,
                deleteLabel = deleteLabel,
                onToggleSelect = onToggleSelect,
                onOpenBook = onOpenBook,
                onEditBook = onEditBook,
                onPreTranslateBook = onPreTranslateBook,
                onCleanBook = onCleanBook,
                onExportBook = onExportBook,
                onAddToCollection = onAddToCollection,
                onDeleteBook = onDeleteBook,
                showWarmBookshelfLamp = showWarmBookshelfLamp,
                warmLampHeight = warmLampHeight,
                highlightedBookId = highlightedBookId,
                matchedBookIds = matchedBookIds,
                searchJumpNonce = searchJumpNonce
            )

            LibraryViewMode.CARD_DECK -> LibraryStackedCardDeckView(
                books = books,
                isMultiSelectMode = isMultiSelectMode,
                selectedBookIds = selectedBookIds,
                deleteLabel = deleteLabel,
                onToggleSelect = onToggleSelect,
                onOpenBook = onOpenBook,
                onEditBook = onEditBook,
                onPreTranslateBook = onPreTranslateBook,
                onCleanBook = onCleanBook,
                onExportBook = onExportBook,
                onAddToCollection = onAddToCollection,
                onDeleteBook = onDeleteBook,
                highlightedBookId = highlightedBookId,
                matchedBookIds = matchedBookIds,
                searchJumpNonce = searchJumpNonce
            )
        }
    }
}

@Composable
private fun ModernBookVerticalList(
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
    dividerColor: Color,
    deleteLabel: String,
    onToggleSelect: (String) -> Unit,
    onOpenBook: (LibraryBook, TransformOrigin) -> Unit,
    onEditBook: (LibraryBook) -> Unit,
    onPreTranslateBook: (LibraryBook) -> Unit,
    onCleanBook: (LibraryBook) -> Unit,
    onExportBook: (LibraryBook) -> Unit,
    onAddToCollection: (LibraryBook) -> Unit,
    onDeleteBook: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_books_list"),
        contentPadding = PaddingValues(top = 4.dp, bottom = 98.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(
            items = books,
            key = { _, item -> item.id }
        ) { _, book ->
            ModernBookRowItem(
                book = book,
                isMultiSelectMode = isMultiSelectMode,
                isSelected = book.id in selectedBookIds,
                deleteLabel = deleteLabel,
                modifier = Modifier.animateItem(),
                onClick = { origin ->
                    if (isMultiSelectMode) {
                        onToggleSelect(book.id)
                    } else {
                        onOpenBook(book, origin)
                    }
                },
                onEditClick = { onEditBook(book) },
                onPreTranslateClick = { onPreTranslateBook(book) },
                onCleanClick = { onCleanBook(book) },
                onExportClick = { onExportBook(book) },
                onAddToCollectionClick = { onAddToCollection(book) },
                onDeleteClick = { onDeleteBook(book.id) }
            )
        }
    }
}

@Composable
private fun ModernBookRowItem(
    book: LibraryBook,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    deleteLabel: String,
    modifier: Modifier = Modifier,
    onClick: (TransformOrigin) -> Unit,
    onEditClick: () -> Unit,
    onPreTranslateClick: () -> Unit,
    onCleanClick: () -> Unit,
    onExportClick: () -> Unit,
    onAddToCollectionClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    var capturedOrigin by remember { mutableStateOf(TransformOrigin.Center) }

    val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
        computeBookProgressPercent(book)
    }
    val progressFraction = (progressPercent / 100f).coerceIn(0f, 1f)
    val chapterBadgeText = remember(book.lastChapterIndex, book.chapterCount, book.sourceType, book.readingMode) {
        val currentIdx = (book.lastChapterIndex + 1).coerceAtMost(book.chapterCount.coerceAtLeast(1))
        val fmt = book.sourceType.uppercase().ifBlank { "EPUB" }
        when {
            book.isComic -> "Tr. $currentIdx/${book.chapterCount} · $fmt"
            book.isNativePdf -> "Tr. $currentIdx/${book.chapterCount} · PDF gốc"
            book.chapterCount > 0 -> "Ch. $currentIdx/${book.chapterCount}"
            else -> fmt
        }
    }

    val ink = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    NeoBrutalistPressBox(
        onClick = { onClick(capturedOrigin) },
        isPill = false,
        cornerRadius = 14.dp,
        shadowOffset = 3.dp,
        pressDepth = 2.dp,
        borderWidth = 1.5.dp,
        containerColor = neoPaperSurfaceColor(),
        borderColor = ink,
        shadowColor = hardShadow,
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(94.dp)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                var rootNode = coords
                while (rootNode.parentLayoutCoordinates != null) {
                    rootNode = rootNode.parentLayoutCoordinates!!
                }
                val rootW = rootNode.size.width.toFloat().coerceAtLeast(1f)
                val rootH = rootNode.size.height.toFloat().coerceAtLeast(1f)
                val px = ((bounds.left + bounds.width * 0.28f) / rootW).coerceIn(0.08f, 0.92f)
                val py = (bounds.center.y / rootH).coerceIn(0.08f, 0.92f)
                capturedOrigin = TransformOrigin(px, py)
            }
            .testTag("library_book_row_${book.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        if (book.readingStatus == BookReadingStatus.COMPLETED) {
            BookCompletedCheckBadge(
                size = 17.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .zIndex(2f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 9.dp, horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        if (isMultiSelectMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick(capturedOrigin) },
                colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                modifier = Modifier.padding(end = 4.dp)
            )
        }

        // Left: Rounded Book Cover Thumbnail
        LibraryBookCoverThumbnail(
            title = book.title,
            coverPath = book.coverPath,
            width = 50.dp,
            height = 72.dp,
            cornerRadius = 8.dp
        )

        Spacer(modifier = Modifier.width(13.dp))

        // Center: Bold Title, Gray Author, Coral-Red Progress Bar + % + Soft Pink Pill Tag
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = book.title,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = book.author.ifBlank { "Chưa rõ tác giả" },
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Coral-red progress bar
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = 44.dp, max = 86.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E7EB))
                ) {
                    if (progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressFraction.coerceAtLeast(0.06f))
                                .clip(RoundedCornerShape(50))
                                .background(LibraryCoralRed)
                        )
                    }
                }

                // Percentage label
                Text(
                    text = "$progressPercent%",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = true
                )

                // Soft pink pill badge with red text (e.g., Ch. 3/20)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isDark) Color(0xFF3E1820) else LibraryCoralSoft
                ) {
                    Text(
                        text = chapterBadgeText,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFFF8096) else LibraryCoralText,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Far right: Three-dot button (⋮)
        Box {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { menuExpanded = true }
                    .testTag("library_book_menu_${book.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Tùy chọn sách",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Neo3DDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = neoPaperSurfaceColor()
            ) {
                val itemDividerColor = neoInkBorderColor().copy(alpha = 0.16f)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Đọc sách",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onClick(capturedOrigin)
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    thickness = 1.dp,
                    color = itemDividerColor
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Sửa",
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
                        menuExpanded = false
                        onEditClick()
                    },
                    modifier = Modifier.testTag("library_book_edit_menu_item")
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    thickness = 1.dp,
                    color = itemDividerColor
                )
                if (!book.isComic && !book.isNativePdf) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Dịch sách",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onPreTranslateClick()
                        },
                        modifier = Modifier.testTag("library_book_translate_menu_item")
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        thickness = 1.dp,
                        color = itemDividerColor
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Làm sạch",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = IosGreen,
                                modifier = Modifier.size(17.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onCleanClick()
                        },
                        modifier = Modifier.testTag("library_book_clean_menu_item")
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        thickness = 1.dp,
                        color = itemDividerColor
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Xuất sách (${book.sourceType.uppercase().ifBlank { "EPUB" }})",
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
                        menuExpanded = false
                        onExportClick()
                    },
                    modifier = Modifier.testTag("library_book_export_menu_item")
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    thickness = 1.dp,
                    color = itemDividerColor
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
                        menuExpanded = false
                        onAddToCollectionClick()
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    thickness = 1.dp,
                    color = itemDividerColor
                )
                TwoTapDeleteMenuItem(
                    label = deleteLabel,
                    armedLabel = "Bấm lần nữa để xóa",
                    menuExpanded = menuExpanded,
                    onConfirmedDelete = {
                        menuExpanded = false
                        onDeleteClick()
                    },
                    modifier = Modifier.testTag("library_book_delete_menu_item")
                )
            }
        }
        }
        }
    }
}

@Composable
private fun LibraryCategoryGroupList(
    icon: ImageVector,
    emptyTitle: String,
    emptySubtitle: String,
    groups: List<Pair<String, List<LibraryBook>>>,
    subtleBorder: Color,
    dividerColor: Color,
    onOpenGroup: (String, List<LibraryBook>) -> Unit
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    if (groups.isEmpty()) {
        LibraryEmptyStateCard(
            icon = icon,
            title = emptyTitle,
            subtitle = emptySubtitle
        )
    } else {
        val cardShape = RoundedCornerShape(12.dp)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("library_category_group_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 92.dp)
        ) {
            itemsIndexed(
                items = groups,
                key = { idx, item -> "group_${idx}_${item.first}" }
            ) { _, (label, groupBooks) ->
                val representativeBook = remember(groupBooks) {
                    groupBooks.firstOrNull { !it.coverPath.isNullOrBlank() } ?: groupBooks.firstOrNull()
                }
                val descriptionLine = remember(groupBooks, representativeBook) {
                    val countLabel = "${groupBooks.size} cuốn"
                    val sampleTitle = representativeBook?.title?.trim().orEmpty()
                    if (sampleTitle.isNotEmpty()) "$countLabel • $sampleTitle" else "$countLabel sách"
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
                        .clip(cardShape)
                        .background(neoPaperSurfaceColor())
                        .border(1.5.dp, inkBorder, cardShape)
                        .clickable { onOpenGroup(label, groupBooks) }
                        .testTag("library_category_card_$label")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (representativeBook != null) {
                            LibraryBookCoverThumbnail(
                                title = representativeBook.title.ifBlank { label },
                                coverPath = representativeBook.coverPath,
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
                                    imageVector = icon,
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
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = descriptionLine,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionsTabContent(
    collections: List<BookCollection>,
    allBooks: List<LibraryBook>,
    subtleBorder: Color,
    dividerColor: Color,
    accentBlue: Color,
    onCreateCollectionClick: () -> Unit,
    onOpenCollection: (BookCollection) -> Unit,
    onAddBooksToCollectionClick: (BookCollection) -> Unit,
    onRenameCollectionClick: (BookCollection) -> Unit,
    onChangeCollectionColorClick: (BookCollection) -> Unit,
    onDeleteCollection: (String) -> Unit
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val booksById = remember(allBooks) { allBooks.associateBy { it.id } }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            NeoBrutalistPressBox(
                onClick = onCreateCollectionClick,
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.8.dp,
                containerColor = neoPaperSurfaceColor(),
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier.testTag("create_collection_pill_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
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

        if (collections.isEmpty()) {
            LibraryEmptyStateCard(
                icon = Icons.Rounded.CollectionsBookmark,
                title = "Chưa có bộ sưu tập nào",
                subtitle = "Tạo bộ sưu tập để nhóm các tác phẩm yêu thích theo chủ đề."
            )
        } else {
            val cardShape = RoundedCornerShape(12.dp)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collections_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 92.dp)
            ) {
                itemsIndexed(
                    items = collections,
                    key = { _, item -> item.id }
                ) { _, col ->
                    var colMenuOpen by remember { mutableStateOf(false) }
                    val colBooks = remember(col.bookIds, booksById) {
                        col.bookIds.mapNotNull { booksById[it] }
                    }
                    val representativeBook = remember(colBooks) {
                        colBooks.firstOrNull { !it.coverPath.isNullOrBlank() } ?: colBooks.firstOrNull()
                    }
                    val subtitleLine = remember(col.bookIds.size, representativeBook) {
                        when {
                            col.bookIds.isEmpty() -> "0 cuốn • Chưa có sách"
                            representativeBook != null -> "${col.bookIds.size} cuốn • ${representativeBook.title}"
                            else -> "${col.bookIds.size} cuốn sách"
                        }
                    }

                    val cardBgColor = col.colorArgb?.let { Color(it) } ?: neoPaperSurfaceColor()
                    val isCustomDarkBg = col.colorArgb != null && (
                        (((col.colorArgb shr 16) and 0xFF) * 299 +
                            ((col.colorArgb shr 8) and 0xFF) * 587 +
                            (col.colorArgb and 0xFF) * 114) / 1000 < 140
                    )
                    val titleColor = when {
                        isCustomDarkBg -> Color.White
                        col.colorArgb != null -> NeoInkLight
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val subtitleColor = when {
                        isCustomDarkBg -> Color.White.copy(alpha = 0.78f)
                        col.colorArgb != null -> NeoInkLight.copy(alpha = 0.72f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                            .clip(cardShape)
                            .background(cardBgColor)
                            .border(1.5.dp, inkBorder, cardShape)
                            .clickable { onOpenCollection(col) }
                            .testTag("collection_row_${col.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentHeight()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (representativeBook != null) {
                                LibraryBookCoverThumbnail(
                                    title = representativeBook.title.ifBlank { col.name },
                                    coverPath = representativeBook.coverPath,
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
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleLine,
                                    fontSize = 12.sp,
                                    color = subtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            // Menu 3 chấm xổ dọc mượt mà với cỡ chữ 2/3 hiện tại (Thêm, Sửa tên, Sửa màu, Xóa)
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { colMenuOpen = true }
                                        .testTag("collection_menu_${col.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Tùy chọn bộ sưu tập",
                                        tint = subtitleColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Neo3DDropdownMenu(
                                    expanded = colMenuOpen,
                                    onDismissRequest = { colMenuOpen = false },
                                    containerColor = neoPaperSurfaceColor(),
                                    unfoldVertically = true
                                ) {
                                    val menuFontSize = 8.5.sp
                                    val menuIconSize = 13.dp
                                    val menuDividerColor = inkBorder.copy(alpha = 0.14f)

                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Thêm sách",
                                                fontSize = menuFontSize,
                                                fontWeight = FontWeight.Bold,
                                                color = accentBlue
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = accentBlue,
                                                modifier = Modifier.size(menuIconSize)
                                            )
                                        },
                                        onClick = {
                                            colMenuOpen = false
                                            onAddBooksToCollectionClick(col)
                                        },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("collection_add_books_${col.id}")
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.8.dp,
                                        color = menuDividerColor
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Sửa tên",
                                                fontSize = menuFontSize,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = null,
                                                tint = IosOrange,
                                                modifier = Modifier.size(menuIconSize)
                                            )
                                        },
                                        onClick = {
                                            colMenuOpen = false
                                            onRenameCollectionClick(col)
                                        },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("collection_rename_${col.id}")
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.8.dp,
                                        color = menuDividerColor
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Sửa màu",
                                                fontSize = menuFontSize,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Palette,
                                                contentDescription = null,
                                                tint = LibraryCoralRed,
                                                modifier = Modifier.size(menuIconSize)
                                            )
                                        },
                                        onClick = {
                                            colMenuOpen = false
                                            onChangeCollectionColorClick(col)
                                        },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("collection_color_${col.id}")
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.8.dp,
                                        color = menuDividerColor
                                    )
                                    TwoTapDeleteMenuItem(
                                        label = "Xóa bộ sưu tập",
                                        armedLabel = "Bấm lần nữa để xóa",
                                        menuExpanded = colMenuOpen,
                                        fontSize = menuFontSize,
                                        iconSize = menuIconSize,
                                        onConfirmedDelete = {
                                            colMenuOpen = false
                                            onDeleteCollection(col.id)
                                        },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("library_collection_delete_menu_item")
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = subtitleColor.copy(alpha = 0.65f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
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
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (actionLabel != null && onActionClick != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    NeoBrutalistPressBox(
                        onClick = onActionClick,
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.8.dp,
                        containerColor = IosBlue,
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun computeBookProgressPercent(book: LibraryBook): Int {
    if (book.chapterCount <= 0) return 0
    if (book.lastOpenedAtMillis <= 0L && book.lastChapterIndex == 0 && book.lastParagraphIndex == 0) {
        return 0
    }
    val raw = if (book.chapterCount == 1) {
        if (book.lastParagraphIndex > 0) 25 else 5
    } else {
        (((book.lastChapterIndex + 1).toFloat() / book.chapterCount.toFloat()) * 100f).roundToInt()
    }
    return raw.coerceIn(1, 100)
}

// =========================================================================
// Kho sách — Lọc & xử lý sách có nhiều phiên bản / trùng lặp ("Cần xử lý")
// =========================================================================

private data class MultiVersionBookGroup(
    val groupKey: String,
    val displayTitle: String,
    val books: List<LibraryBook>
)

private fun normalizeDuplicateTitleKey(rawTitle: String): String {
    var cleaned = rawTitle.trim().lowercase(java.util.Locale.ROOT)
    // Strip common clean/copy/format tags so original + cleaned versions match cleanly
    cleaned = cleaned.replace(
        Regex(
            """\s*[\(\[\-_]\s*(đã làm sạch|da lam sach|đã xử lý|da xu ly|bản sạch|ban sach|bản gốc|ban goc|clean|cleaned|fixed|copy|bản sao|\d+)\s*[\)\]]?\s*$""",
            RegexOption.IGNORE_CASE
        ),
        ""
    )
    cleaned = cleaned.replace(Regex("""\.(epub|pdf|txt|mobi|azw3|fb2|cbz|cbr)$""", RegexOption.IGNORE_CASE), "")
    cleaned = cleaned.replace(Regex("""[_\-]+"""), " ")
    cleaned = cleaned.replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
    cleaned = cleaned.replace(Regex("""\s+"""), " ").trim()
    return cleaned
}

private fun detectMultiVersionBookGroups(books: List<LibraryBook>): List<MultiVersionBookGroup> {
    if (books.size < 2) return emptyList()
    return books
        .groupBy { normalizeDuplicateTitleKey(it.title) }
        .filter { (key, list) -> key.isNotBlank() && list.size >= 2 }
        .map { (key, list) ->
            val sortedVersions = list.sortedWith(
                compareByDescending<LibraryBook> { it.sourceType.equals("EPUB", ignoreCase = true) }
                    .thenByDescending { it.addedAtMillis }
            )
            MultiVersionBookGroup(
                groupKey = key,
                displayTitle = sortedVersions.first().title,
                books = sortedVersions
            )
        }
        .sortedByDescending { it.books.size }
}

private fun formatBookStorageSizeVi(bytes: Long): String {
    if (bytes <= 0L) return "—"
    return when {
        bytes >= 1024L * 1024L -> {
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            String.format(java.util.Locale("vi", "VN"), "%.1f MB", mb)
        }
        bytes >= 1024L -> {
            val kb = (bytes / 1024L).coerceAtLeast(1L)
            "$kb KB"
        }
        else -> "$bytes B"
    }
}

private fun formatShortDateVi(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        val fmt = java.text.SimpleDateFormat("d/M/yyyy", java.util.Locale("vi", "VN"))
        fmt.format(java.util.Date(millis))
    }.getOrDefault("")
}

@Composable
private fun LibraryVaultCleanupHeader(
    totalReviewBooks: Int,
    onBackClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .testTag("library_vault_cleanup_header")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                onClick = onBackClick,
                shape = CircleShape,
                color = if (isDark) Color(0xFF1F1F22) else Color.White,
                shadowElevation = 3.dp,
                border = BorderStroke(
                    width = 0.8.dp,
                    color = if (isDark) Color(0xFF333338) else Color(0xFFEAECEF)
                ),
                modifier = Modifier
                    .size(40.dp)
                    .testTag("library_vault_back_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "Quay lại thư viện",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = "Cần xử lý",
                fontSize = 26.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (totalReviewBooks > 0) {
                "$totalReviewBooks cuốn cần xem"
            } else {
                "Không có sách trùng lặp cần xử lý"
            },
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}

@Composable
private fun LibraryMultiVersionCleanupContent(
    groups: List<MultiVersionBookGroup>,
    dismissedGroupCount: Int,
    bookSizesBytes: Map<String, Long>,
    selectedDeleteIds: Set<String>,
    onToggleSelectBook: (String) -> Unit,
    onOpenBook: (LibraryBook) -> Unit,
    onDeleteSingleBook: (String) -> Unit,
    onDeleteSelectedBooks: (Set<String>) -> Unit,
    onKeepGroup: (groupKey: String, groupBookIds: Set<String>) -> Unit,
    onRestoreDismissedGroups: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val cardBg = if (isDark) Color(0xFF1A1A1D) else Color.White
    val cardBorder = if (isDark) Color(0xFF2D2D32) else Color(0xFFECEEF1)
    val dividerColor = if (isDark) Color(0xFF2A2A2E) else Color(0xFFF1F2F4)
    val trashTint = Color(0xFFB7242E)

    if (groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LibraryEmptyStateCard(
                icon = Icons.Rounded.AutoStories,
                title = "Thư viện không có sách trùng lặp",
                subtitle = "Mỗi đầu sách hiện chỉ có một phiên bản duy nhất. Khi bạn nhập nhiều định dạng (EPUB / PDF) hoặc giữ cả bản gốc và bản đã làm sạch, chúng sẽ xuất hiện tại đây để bạn dọn gọn.",
                actionLabel = if (dismissedGroupCount > 0) "Hiện lại $dismissedGroupCount nhóm đã giữ" else null,
                onActionClick = if (dismissedGroupCount > 0) onRestoreDismissedGroups else null
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_vault_duplicate_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "multi_version_section_intro") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Nhiều phiên bản · ${groups.size}",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = "Cùng tên, cùng tác giả nhưng khác tệp (EPUB / PDF, bản gốc / bản đã xử lý, nhập hai lần). Giữ bản tốt nhất, xoá bản thừa.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        itemsIndexed(
            items = groups,
            key = { _, group -> group.groupKey }
        ) { _, group ->
            val groupIds = remember(group.books) { group.books.map { it.id }.toSet() }
            val selectedInGroup = remember(selectedDeleteIds, groupIds) {
                selectedDeleteIds.intersect(groupIds)
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder),
                shadowElevation = if (isDark) 0.dp else 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("duplicate_group_card_${group.groupKey}")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    group.books.forEachIndexed { idx, book ->
                        val isChecked = book.id in selectedDeleteIds
                        val sizeText = formatBookStorageSizeVi(bookSizesBytes[book.id] ?: 0L)
                        val addedText = formatShortDateVi(book.addedAtMillis)
                        val progressPct = computeBookProgressPercent(book)
                        val metaLine = buildString {
                            append(book.sourceType.uppercase())
                            if (sizeText != "—") append(" · $sizeText")
                            if (addedText.isNotBlank()) append(" · thêm $addedText")
                            if (progressPct > 0) append(" · đọc $progressPct%")
                        }

                        var armedDelete by remember(book.id) { mutableStateOf(false) }
                        androidx.compose.runtime.LaunchedEffect(armedDelete) {
                            if (armedDelete) {
                                kotlinx.coroutines.delay(3500L)
                                armedDelete = false
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenBook(book) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { onToggleSelectBook(book.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = trashTint,
                                    uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("duplicate_checkbox_${book.id}")
                            )

                            LibraryBookCoverThumbnail(
                                title = book.title,
                                coverPath = book.coverPath,
                                width = 42.dp,
                                height = 58.dp,
                                cornerRadius = 7.dp
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = book.title,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (armedDelete) {
                                Surface(
                                    onClick = {
                                        armedDelete = false
                                        onDeleteSingleBook(book.id)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = trashTint,
                                    modifier = Modifier.testTag("duplicate_confirm_delete_${book.id}")
                                ) {
                                    Text(
                                        text = "Xóa?",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable { armedDelete = true }
                                        .testTag("duplicate_trash_button_${book.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Xóa phiên bản này",
                                        tint = trashTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        if (idx < group.books.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.8.dp,
                                color = dividerColor
                            )
                        }
                    }

                    HorizontalDivider(thickness = 0.8.dp, color = dividerColor)

                    // Group action row: "Không / Giữ lại" and "Xóa" (for checked versions)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { onKeepGroup(group.groupKey, groupIds) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isDark) Color(0xFF26262A) else Color(0xFFF3F4F6),
                            modifier = Modifier.testTag("duplicate_keep_button_${group.groupKey}")
                        ) {
                            Text(
                                text = "Không / Giữ lại",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }

                        if (selectedInGroup.isNotEmpty()) {
                            TwoTapDeletePillButton(
                                label = "Xóa (${selectedInGroup.size})",
                                armedLabel = "Bấm lại xóa",
                                key = selectedInGroup.size,
                                onConfirmedDelete = { onDeleteSelectedBooks(selectedInGroup) },
                                modifier = Modifier.testTag("duplicate_batch_delete_${group.groupKey}")
                            )
                        } else {
                            Text(
                                text = "Chọn phiên bản thừa để xóa",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (dismissedGroupCount > 0) {
            item(key = "restore_dismissed_groups") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(onClick = onRestoreDismissedGroups) {
                        Text(
                            text = "Hiện lại $dismissedGroupCount nhóm đã chọn giữ lại",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IosBlue
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearchMatchNavigator(
    matchCount: Int,
    currentMatchIndex: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.testTag("library_search_match_navigator")
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (matchCount > 0) IosOrange.copy(alpha = 0.22f) else LibraryCoralSoft
        ) {
            Text(
                text = if (matchCount > 0) "${(currentMatchIndex + 1).coerceAtMost(matchCount)}/$matchCount" else "0",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (matchCount > 0) MaterialTheme.colorScheme.onSurface else LibraryCoralText,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (matchCount > 1) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPrev)
                    .testTag("library_search_match_prev"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Kết quả trước",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onNext)
                    .testTag("library_search_match_next"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Kết quả tiếp",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

private fun matchesLibraryBookSearch(book: LibraryBook, normalizedQuery: String): Boolean {
    if (normalizedQuery.isEmpty()) return true
    return normalizeCollectionSearchQuery(book.title).contains(normalizedQuery) ||
        normalizeCollectionSearchQuery(book.author).contains(normalizedQuery) ||
        normalizeCollectionSearchQuery(book.genre).contains(normalizedQuery) ||
        normalizeCollectionSearchQuery(book.sourceType).contains(normalizedQuery)
}

private fun normalizeCollectionSearchQuery(raw: String): String {
    val trimmed = raw.trim().lowercase()
    if (trimmed.isEmpty()) return ""
    val decomposed = java.text.Normalizer.normalize(trimmed, java.text.Normalizer.Form.NFD)
    return buildString(decomposed.length) {
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                append(if (ch == 'đ') 'd' else ch)
            }
        }
    }
}

