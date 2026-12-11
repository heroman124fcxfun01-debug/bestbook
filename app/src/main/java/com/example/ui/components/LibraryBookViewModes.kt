package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.BookReadingStatus
import com.example.data.LibraryBook
import com.example.ui.screens.computeBookProgressPercent
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.LibraryCoralRed
import com.example.ui.theme.LibraryCoralSoft
import com.example.ui.theme.LibraryCoralText
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/**
 * Available display layouts for the Library Books tab.
 */
enum class LibraryViewMode(
    val storageKey: String,
    val label: String,
    val icon: ImageVector
) {
    LIST("list", "Danh sách", Icons.AutoMirrored.Rounded.ViewList),
    GRID_3_COL("grid_3_col", "Bìa sách (3 cột)", Icons.Rounded.ViewModule),
    GRID_2_COL("grid_2_col", "Bìa lớn (2 cột)", Icons.Rounded.GridView),
    BOOKSHELF_3D("bookshelf_3d", "Kệ sách 3D", Icons.Rounded.ViewCarousel),
    CARD_DECK("card_deck", "Thẻ bài", Icons.Rounded.Style);

    companion object {
        fun fromStorageKey(key: String?): LibraryViewMode =
            entries.firstOrNull { it.storageKey == key } ?: LIST
    }
}

/**
 * Reusable Neo-Brutalist pill dropdown trigger with leading icon, selected value label,
 * animated chevron arrow, and raised [Neo3DDropdownMenu] options list.
 */
@Composable
fun BookCompletedCheckBadge(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(IosGreen)
            .border(1.4.dp, Color.White, CircleShape)
            .testTag("book_completed_badge"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = "Đã hoàn thành",
            tint = Color.White,
            modifier = Modifier.size(size * 0.66f)
        )
    }
}

@Composable
fun <T> LibraryPillDropdownSelector(
    selectedLabel: String,
    options: List<T>,
    selectedOption: T,
    optionLabel: (T) -> String,
    onSelectOption: (T) -> Unit,
    leadingIcon: ImageVector,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    optionIcon: ((T) -> ImageVector)? = null,
    fontScale: Float = 1f
) {
    var expanded by remember { mutableStateOf(false) }
    val filterInk = neoInkBorderColor()
    val filterShadow = neoHardShadowColor()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "${testTagPrefix}_chevron_rotation"
    )

    Box(modifier = modifier) {
        NeoBrutalistPressBox(
            onClick = { expanded = true },
            isPill = true,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.4.dp,
            containerColor = neoPaperSurfaceColor(),
            borderColor = filterInk,
            shadowColor = filterShadow,
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (fontScale < 0.9f) 36.dp else 40.dp)
                .testTag("${testTagPrefix}_pill_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(IosOrange.copy(alpha = 0.22f))
                            .border(1.1.dp, filterInk, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(12.5.dp)
                        )
                    }
                    Text(
                        text = selectedLabel,
                        fontSize = (12.5f * fontScale).sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.1.dp, filterInk, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Mở danh sách chọn",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(15.dp)
                            .rotate(chevronRotation)
                    )
                }
            }
        }

        Neo3DDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = neoPaperSurfaceColor(),
            modifier = Modifier.widthIn(min = 210.dp)
        ) {
            val dividerColor = filterInk.copy(alpha = 0.14f)
            options.forEachIndexed { idx, opt ->
                val isSelected = opt == selectedOption
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (optionIcon != null) {
                                    Icon(
                                        imageVector = optionIcon(opt),
                                        contentDescription = null,
                                        tint = if (isSelected) IosOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size((17f * fontScale).coerceAtLeast(13f).dp)
                                    )
                                }
                                Text(
                                    text = optionLabel(opt),
                                    fontSize = (13f * fontScale).sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(IosOrange)
                                        .border(1.2.dp, filterInk, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Đang chọn",
                                        tint = NeoInkLight,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectOption(opt)
                    },
                    modifier = Modifier
                        .background(if (isSelected) IosOrange.copy(alpha = 0.16f) else Color.Transparent)
                        .testTag("${testTagPrefix}_option_$idx")
                )
                if (idx < options.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        thickness = 1.dp,
                        color = dividerColor
                    )
                }
            }
        }
    }
}

/**
 * Shared overflow menu for book actions across Grid and 3D Bookshelf views.
 */
@Composable
private fun LibraryBookActionMenu(
    book: LibraryBook,
    expanded: Boolean,
    deleteLabel: String,
    onDismiss: () -> Unit,
    onReadClick: () -> Unit,
    onEditClick: () -> Unit,
    onPreTranslateClick: () -> Unit,
    onCleanClick: () -> Unit,
    onExportClick: () -> Unit,
    onAddToCollectionClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Neo3DDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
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
                onDismiss()
                onReadClick()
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
                onDismiss()
                onEditClick()
            }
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
                    onDismiss()
                    onPreTranslateClick()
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
                    onDismiss()
                    onCleanClick()
                }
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
                onDismiss()
                onExportClick()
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
                onDismiss()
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
            menuExpanded = expanded,
            onConfirmedDelete = {
                onDismiss()
                onDeleteClick()
            }
        )
    }
}

/**
 * View Mode 2: Compact 3-column vertical book cover grid with small tidy title directly underneath
 * sized so titles fit cleanly horizontally across each book cover width.
 */
@Composable
fun LibraryBookGrid3ColumnView(
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
    deleteLabel: String,
    onToggleSelect: (String) -> Unit,
    onOpenBook: (LibraryBook, TransformOrigin) -> Unit,
    onEditBook: (LibraryBook) -> Unit,
    onPreTranslateBook: (LibraryBook) -> Unit,
    onCleanBook: (LibraryBook) -> Unit,
    onExportBook: (LibraryBook) -> Unit,
    onAddToCollection: (LibraryBook) -> Unit,
    onDeleteBook: (String) -> Unit,
    highlightedBookId: String? = null,
    matchedBookIds: Set<String> = emptySet(),
    searchJumpNonce: Int = 0
) {
    val gridState = rememberLazyGridState()

    LaunchedEffect(highlightedBookId, searchJumpNonce, books) {
        val targetId = highlightedBookId ?: return@LaunchedEffect
        val targetIndex = books.indexOfFirst { it.id == targetId }
        if (targetIndex >= 0) {
            delay(85L)
            gridState.animateScrollToItem(index = targetIndex, scrollOffset = 0)
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(3),
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_grid_3_col_view"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 112.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(books, key = { it.id }) { book ->
            val isSelected = book.id in selectedBookIds
            val isSearchActive = highlightedBookId != null
            val isActiveMatch = highlightedBookId != null && book.id == highlightedBookId
            val isSecondaryMatch = isSearchActive && !isActiveMatch && book.id in matchedBookIds
            val matchScale by animateFloatAsState(
                targetValue = if (isActiveMatch) 1.045f else 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
                label = "grid3_search_match_scale"
            )
            val itemAlpha by animateFloatAsState(
                targetValue = when {
                    !isSearchActive -> 1f
                    isActiveMatch -> 1f
                    isSecondaryMatch -> 0.92f
                    else -> 0.45f
                },
                animationSpec = tween(durationMillis = 220),
                label = "grid3_search_match_alpha"
            )
            var menuExpanded by remember { mutableStateOf(false) }
            var capturedOrigin by remember { mutableStateOf(TransformOrigin.Center) }
            val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
                computeBookProgressPercent(book)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = matchScale
                        scaleY = matchScale
                        alpha = itemAlpha
                    }
                    .onGloballyPositioned { coords ->
                        val bounds = coords.boundsInRoot()
                        var rootNode = coords
                        while (rootNode.parentLayoutCoordinates != null) {
                            rootNode = rootNode.parentLayoutCoordinates!!
                        }
                        val rootW = rootNode.size.width.toFloat().coerceAtLeast(1f)
                        val rootH = rootNode.size.height.toFloat().coerceAtLeast(1f)
                        capturedOrigin = TransformOrigin(
                            pivotFractionX = (bounds.center.x / rootW).coerceIn(0.08f, 0.92f),
                            pivotFractionY = (bounds.center.y / rootH).coerceIn(0.08f, 0.92f)
                        )
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (isActiveMatch) {
                            Modifier
                                .background(IosOrange.copy(alpha = 0.14f))
                                .border(2.2.dp, IosOrange, RoundedCornerShape(10.dp))
                                .padding(3.dp)
                        } else if (isSecondaryMatch) {
                            Modifier
                                .border(1.2.dp, IosOrange.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .padding(2.dp)
                        } else {
                            Modifier
                        }
                    )
                    .clickable {
                        if (isMultiSelectMode) onToggleSelect(book.id)
                        else onOpenBook(book, capturedOrigin)
                    }
                    .testTag("library_grid3_book_${book.id}"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val coverW = (maxWidth - 2.dp).coerceAtLeast(64.dp)
                    val coverH = coverW * (72f / 50f)

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        LibraryBookCoverThumbnail(
                            title = book.title,
                            coverPath = book.coverPath,
                            width = coverW,
                            height = coverH,
                            cornerRadius = 9.dp
                        )

                        // Progress micro-badge bottom-left when reading started
                        if (progressPercent > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xCC18181B),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 5.dp, bottom = 7.dp)
                            ) {
                                Text(
                                    text = "$progressPercent%",
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                )
                            }
                        }

                        val isCompleted = book.readingStatus == BookReadingStatus.COMPLETED
                        // Multi-select checkbox or compact overflow menu top-right
                        if (isMultiSelectMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { onToggleSelect(book.id) },
                                colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(28.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = if (isCompleted) 26.dp else 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x99121214))
                                        .clickable { menuExpanded = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Tùy chọn sách",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                LibraryBookActionMenu(
                                    book = book,
                                    expanded = menuExpanded,
                                    deleteLabel = deleteLabel,
                                    onDismiss = { menuExpanded = false },
                                    onReadClick = { onOpenBook(book, capturedOrigin) },
                                    onEditClick = { onEditBook(book) },
                                    onPreTranslateClick = { onPreTranslateBook(book) },
                                    onCleanClick = { onCleanBook(book) },
                                    onExportClick = { onExportBook(book) },
                                    onAddToCollectionClick = { onAddToCollection(book) },
                                    onDeleteClick = { onDeleteBook(book.id) }
                                )
                            }
                            if (isCompleted) {
                                BookCompletedCheckBadge(
                                    size = 18.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 5.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                // Compact small typography directly under cover so titles fit neatly horizontally
                Text(
                    text = book.title,
                    fontSize = 10.5.sp,
                    lineHeight = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                )
            }
        }
    }
}

/**
 * View Mode 3: Large 2-column book cover card grid with title, author, and reading progress.
 */
@Composable
fun LibraryBookGrid2ColumnView(
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
    deleteLabel: String,
    onToggleSelect: (String) -> Unit,
    onOpenBook: (LibraryBook, TransformOrigin) -> Unit,
    onEditBook: (LibraryBook) -> Unit,
    onPreTranslateBook: (LibraryBook) -> Unit,
    onCleanBook: (LibraryBook) -> Unit,
    onExportBook: (LibraryBook) -> Unit,
    onAddToCollection: (LibraryBook) -> Unit,
    onDeleteBook: (String) -> Unit,
    highlightedBookId: String? = null,
    matchedBookIds: Set<String> = emptySet(),
    searchJumpNonce: Int = 0
) {
    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val gridState = rememberLazyGridState()

    LaunchedEffect(highlightedBookId, searchJumpNonce, books) {
        val targetId = highlightedBookId ?: return@LaunchedEffect
        val targetIndex = books.indexOfFirst { it.id == targetId }
        if (targetIndex >= 0) {
            delay(85L)
            gridState.animateScrollToItem(index = targetIndex, scrollOffset = 0)
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_grid_2_col_view"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 112.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(books, key = { it.id }) { book ->
            val isSelected = book.id in selectedBookIds
            val isSearchActive = highlightedBookId != null
            val isActiveMatch = highlightedBookId != null && book.id == highlightedBookId
            val isSecondaryMatch = isSearchActive && !isActiveMatch && book.id in matchedBookIds
            val matchScale by animateFloatAsState(
                targetValue = if (isActiveMatch) 1.035f else 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
                label = "grid2_search_match_scale"
            )
            val itemAlpha by animateFloatAsState(
                targetValue = when {
                    !isSearchActive -> 1f
                    isActiveMatch -> 1f
                    isSecondaryMatch -> 0.92f
                    else -> 0.45f
                },
                animationSpec = tween(durationMillis = 220),
                label = "grid2_search_match_alpha"
            )
            var menuExpanded by remember { mutableStateOf(false) }
            var capturedOrigin by remember { mutableStateOf(TransformOrigin.Center) }
            val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
                computeBookProgressPercent(book)
            }
            val progressFraction = (progressPercent / 100f).coerceIn(0f, 1f)

            NeoBrutalistPressBox(
                onClick = {
                    if (isMultiSelectMode) onToggleSelect(book.id)
                    else onOpenBook(book, capturedOrigin)
                },
                isPill = false,
                cornerRadius = 14.dp,
                shadowOffset = if (isActiveMatch) 4.dp else 3.dp,
                pressDepth = 1.8.dp,
                borderWidth = if (isActiveMatch) 2.5.dp else 1.5.dp,
                containerColor = if (isActiveMatch) {
                    if (isDark) Color(0xFF2B2216) else Color(0xFFFFF8EE)
                } else {
                    neoPaperSurfaceColor()
                },
                borderColor = when {
                    isActiveMatch -> IosOrange
                    isSecondaryMatch -> IosOrange.copy(alpha = 0.65f)
                    else -> ink
                },
                shadowColor = if (isActiveMatch) IosOrange.copy(alpha = 0.72f) else hardShadow,
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = matchScale
                        scaleY = matchScale
                        alpha = itemAlpha
                    }
                    .onGloballyPositioned { coords ->
                        val bounds = coords.boundsInRoot()
                        var rootNode = coords
                        while (rootNode.parentLayoutCoordinates != null) {
                            rootNode = rootNode.parentLayoutCoordinates!!
                        }
                        val rootW = rootNode.size.width.toFloat().coerceAtLeast(1f)
                        val rootH = rootNode.size.height.toFloat().coerceAtLeast(1f)
                        capturedOrigin = TransformOrigin(
                            pivotFractionX = (bounds.center.x / rootW).coerceIn(0.08f, 0.92f),
                            pivotFractionY = (bounds.center.y / rootH).coerceIn(0.08f, 0.92f)
                        )
                    }
                    .testTag("library_grid2_book_${book.id}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val coverW = (maxWidth - 2.dp).coerceAtLeast(96.dp)
                        val coverH = coverW * (72f / 50f)
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LibraryBookCoverThumbnail(
                                title = book.title,
                                coverPath = book.coverPath,
                                width = coverW,
                                height = coverH,
                                cornerRadius = 10.dp
                            )

                            val isCompleted = book.readingStatus == BookReadingStatus.COMPLETED
                            if (isMultiSelectMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { onToggleSelect(book.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(30.dp)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 5.dp, end = if (isCompleted) 28.dp else 7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xA6121214))
                                            .clickable { menuExpanded = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Tùy chọn sách",
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    LibraryBookActionMenu(
                                        book = book,
                                        expanded = menuExpanded,
                                        deleteLabel = deleteLabel,
                                        onDismiss = { menuExpanded = false },
                                        onReadClick = { onOpenBook(book, capturedOrigin) },
                                        onEditClick = { onEditBook(book) },
                                        onPreTranslateClick = { onPreTranslateBook(book) },
                                        onCleanClick = { onCleanBook(book) },
                                        onExportClick = { onExportBook(book) },
                                        onAddToCollectionClick = { onAddToCollection(book) },
                                        onDeleteClick = { onDeleteBook(book.id) }
                                    )
                                }
                                if (isCompleted) {
                                    BookCompletedCheckBadge(
                                        size = 19.dp,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 5.dp, end = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(7.dp))

                    Text(
                        text = book.title,
                        fontSize = 12.sp,
                        lineHeight = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = book.author.ifBlank { "Chưa rõ tác giả" },
                        fontSize = 10.5.sp,
                        lineHeight = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                        .fillMaxWidth(progressFraction.coerceAtLeast(0.06f))
                                        .clip(RoundedCornerShape(50))
                                        .background(LibraryCoralRed)
                                )
                            }
                        }
                        Text(
                            text = "$progressPercent%",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * View Mode 4: Interactive 3D Horizontal Bookshelf Carousel.
 * - Centered book is 1.4x taller vertically (elongated classic hardcover proportions) with subtle
 *   3D stacked-page rim even when facing straight forward.
 * - Framed behind by a full-bleed edge-to-edge wooden bookshelf bay stretching across 100% of the
 *   screen width with recessed wainscoting back wall, top wooden lintel, and thick shelf plank.
 * - Swiping horizontally rotates each book as a true volumetric 3D cuboid: books on the right reveal
 *   their thick 3D hardcover spine (vertical title + archival gold bands), while books on the left
 *   reveal their thick 3D cream stacked-paper page block sandwiched between front & back boards.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryBookshelf3DCarouselView(
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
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
    if (books.isEmpty()) return

    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { books.size })
    val activeIndex = pagerState.currentPage.coerceIn(0, books.lastIndex)
    val activeBook = books[activeIndex]
    var activeMenuExpanded by remember { mutableStateOf(false) }
    var menuTargetBook by remember { mutableStateOf<LibraryBook?>(null) }
    var activeBookOrigin by remember { mutableStateOf(TransformOrigin.Center) }

    // Warm archival wooden bookshelf palette adapting to Light / Dark theme
    val shelfOuterWoodTop = if (isDark) Color(0xFF47372B) else Color(0xFFDFBE96)
    val shelfOuterWoodBottom = if (isDark) Color(0xFF30241C) else Color(0xFFC4996A)
    val shelfInnerBackTop = if (isDark) Color(0xFF18120E) else Color(0xFFE3D2BA)
    val shelfInnerBackMid = if (isDark) Color(0xFF231B15) else Color(0xFFEFE4D3)
    val shelfInnerBackBottom = if (isDark) Color(0xFF2D231B) else Color(0xFFF6EFE2)
    val shelfPlankTop = if (isDark) Color(0xFF534031) else Color(0xFFD9B284)
    val shelfPlankFront = if (isDark) Color(0xFF33261C) else Color(0xFFB58654)
    val shelfPlankHighlight = if (isDark) Color(0xFF6B5341) else Color(0xFFEAD0AC)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = if (showWarmBookshelfLamp) 0.dp else 8.dp, bottom = 112.dp)
            .testTag("library_bookshelf_3d_view"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Đèn kệ sách nằm ngang rọi ánh sáng vàng ấm xuống kệ 3D trong các cửa sổ Tác giả / Bộ sưu tập / Định dạng
        // để giữ chiều cao kệ 3D ngang bằng với màn hình xem Tất cả sách và tạo không gian trưng bày ấm áp.
        if (showWarmBookshelfLamp) {
            BookshelfWarmHorizontalLamp(
                isDark = isDark,
                ink = ink,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(warmLampHeight)
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (showWarmBookshelfLamp) 0.dp else 2.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            // Proportional 1.4x larger hardcover book (150dp -> 210dp wide, 216dp -> 302dp tall, exact 50:72 ratio)
            val coverW: Dp = (210.dp).coerceAtMost((maxWidth * 0.58f).coerceAtLeast(168.dp))
            val coverH: Dp = coverW * (72f / 50f)
            // Full-bleed edge-to-edge wooden shelf bay spanning 100% of screen width
            val shelfHeight: Dp = coverH + 54.dp
            val horizontalPad = ((maxWidth - coverW) / 2f).coerceAtLeast(16.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(shelfHeight + 8.dp),
                contentAlignment = Alignment.Center
            ) {
                // 1) Full-Bleed Edge-to-Edge Wooden Bookshelf Bay (0.dp horizontal margins)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(shelfHeight)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(shelfInnerBackTop, shelfInnerBackMid, shelfInnerBackBottom)
                            )
                        )
                        .drawBehind {
                            val topRailH = 12.dp.toPx()
                            val plankTopH = 14.dp.toPx()
                            val plankFaceH = 13.dp.toPx()
                            val plankY = size.height - plankTopH - plankFaceH

                            // Subtle archival vertical wooden backing grooves across full width
                            val panelCount = 7
                            val panelStep = size.width / panelCount
                            val grooveColor = if (isDark) Color.Black.copy(alpha = 0.22f) else Color(0xFF9C7B56).copy(alpha = 0.14f)
                            for (p in 1 until panelCount) {
                                val gx = p * panelStep
                                drawLine(
                                    color = grooveColor,
                                    start = Offset(gx, topRailH),
                                    end = Offset(gx, plankY),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }

                            // Soft spotlight glow behind the centered hero book
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        (if (showWarmBookshelfLamp) Color(0xFFFFDC73) else if (isDark) Color(0xFFFFD8A8) else Color.White)
                                            .copy(alpha = if (showWarmBookshelfLamp) (if (isDark) 0.24f else 0.34f) else if (isDark) 0.10f else 0.34f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, if (showWarmBookshelfLamp) size.height * 0.30f else size.height * 0.46f),
                                    radius = size.width * (if (showWarmBookshelfLamp) 0.52f else 0.44f)
                                )
                            )
                            if (showWarmBookshelfLamp) {
                                // Ánh đèn vàng ấm đổ nhẹ từ trên thanh gỗ xuống lòng kệ sách
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFFFFD666).copy(alpha = if (isDark) 0.22f else 0.20f),
                                            Color(0xFFFFC23D).copy(alpha = if (isDark) 0.08f else 0.07f),
                                            Color.Transparent
                                        ),
                                        startY = topRailH,
                                        endY = plankY * 0.85f
                                    ),
                                    topLeft = Offset(0f, topRailH),
                                    size = Size(size.width, plankY - topRailH)
                                )
                            }

                            // Recessed inner depth shadows (top overhang + left/right side vignette)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = if (isDark) 0.50f else 0.20f),
                                        Color.Transparent
                                    ),
                                    startY = topRailH,
                                    endY = topRailH + size.height * 0.18f
                                ),
                                topLeft = Offset(0f, topRailH),
                                size = Size(size.width, size.height * 0.18f)
                            )
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = if (isDark) 0.36f else 0.15f),
                                        Color.Transparent,
                                        Color.Transparent,
                                        Color.Black.copy(alpha = if (isDark) 0.36f else 0.15f)
                                    )
                                ),
                                topLeft = Offset(0f, topRailH),
                                size = Size(size.width, plankY - topRailH)
                            )

                            // Top full-width wooden lintel rail
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(shelfOuterWoodTop, shelfOuterWoodBottom),
                                    startY = 0f,
                                    endY = topRailH
                                ),
                                topLeft = Offset.Zero,
                                size = Size(size.width, topRailH)
                            )
                            drawLine(
                                color = ink.copy(alpha = 0.72f),
                                start = Offset(0f, 0.8.dp.toPx()),
                                end = Offset(size.width, 0.8.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx()
                            )
                            drawLine(
                                color = ink.copy(alpha = 0.50f),
                                start = Offset(0f, topRailH),
                                end = Offset(size.width, topRailH),
                                strokeWidth = 1.2.dp.toPx()
                            )

                            // Bottom full-width thick wooden shelf plank (top deck + solid front face)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(shelfPlankTop.copy(alpha = 0.92f), shelfPlankHighlight),
                                    startY = plankY,
                                    endY = plankY + plankTopH
                                ),
                                topLeft = Offset(0f, plankY),
                                size = Size(size.width, plankTopH)
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(shelfPlankFront, shelfOuterWoodBottom),
                                    startY = plankY + plankTopH,
                                    endY = size.height
                                ),
                                topLeft = Offset(0f, plankY + plankTopH),
                                size = Size(size.width, plankFaceH)
                            )
                            // Shelf deck rim & bevel highlights
                            drawLine(
                                color = ink.copy(alpha = 0.38f),
                                start = Offset(0f, plankY),
                                end = Offset(size.width, plankY),
                                strokeWidth = 1.1.dp.toPx()
                            )
                            drawLine(
                                color = shelfPlankHighlight.copy(alpha = 0.85f),
                                start = Offset(0f, plankY + plankTopH),
                                end = Offset(size.width, plankY + plankTopH),
                                strokeWidth = 1.4.dp.toPx()
                            )
                            drawLine(
                                color = ink.copy(alpha = 0.75f),
                                start = Offset(0f, size.height - 0.8.dp.toPx()),
                                end = Offset(size.width, size.height - 0.8.dp.toPx()),
                                strokeWidth = 1.6.dp.toPx()
                            )

                            // Grounded contact shadow resting directly on the wooden deck under the books
                            drawOval(
                                color = Color.Black.copy(alpha = if (isDark) 0.56f else 0.24f),
                                topLeft = Offset(size.width * 0.25f, plankY + 2.dp.toPx()),
                                size = Size(size.width * 0.50f, 9.dp.toPx())
                            )
                            // Soft ambient shelf shadow across left/right standing books
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = if (isDark) 0.30f else 0.11f),
                                        Color.Transparent
                                    ),
                                    startY = plankY,
                                    endY = plankY + plankTopH
                                ),
                                topLeft = Offset(0f, plankY),
                                size = Size(size.width, plankTopH)
                            )
                        }
                )

                // 2) Horizontal 3D Bookshelf Pager:
                // - Lướt chậm trôi chậm từng cuốn, lướt nhanh trôi mượt nhiều cuốn theo vận tốc (PagerSnapDistance.atMost(12))
                // - Sách hai bên đứng dọc thẳng hàng ngay ngắn trên mặt kệ gỗ (gáy quay ra ngoài),
                //   cuốn ở giữa rút nhẹ ra trước và xoay chính diện để nhìn bìa sắc nét, không xoay vòng vòng.
                val shelfFlingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(12),
                    snapPositionalThreshold = 0.25f,
                    snapAnimationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = 280f
                    )
                )
                val shelfPageSpacing = (-64).dp
                val slotPitchPx = with(density) { (coverW + shelfPageSpacing).toPx().coerceAtLeast(1f) }
                val firstStandingOffsetPx = with(density) { (coverW * 0.5f).toPx() + 28.dp.toPx() }
                val standingSpinePitchPx = with(density) { 42.dp.toPx() }

                // Khi tìm kiếm trong kệ sách 3D: các cuốn sách chạy lướt mượt dọc kệ đến đúng vị trí cuốn sách khớp
                LaunchedEffect(highlightedBookId, searchJumpNonce, books) {
                    val targetId = highlightedBookId ?: return@LaunchedEffect
                    val targetIndex = books.indexOfFirst { it.id == targetId }
                    if (targetIndex < 0) return@LaunchedEffect
                    delay(85L)
                    if (targetIndex == pagerState.currentPage && abs(pagerState.currentPageOffsetFraction) < 0.01f) {
                        return@LaunchedEffect
                    }
                    val layoutStepPx = (pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing).toFloat()
                    val stepPx = if (layoutStepPx > 1f) layoutStepPx else slotPitchPx
                    val currentPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    val rawDistance = abs(targetIndex - currentPos)

                    // Nếu khoảng cách quá xa (> 12 cuốn), nhảy đến gần cách 8 cuốn rồi lướt mượt 8 cuốn cuối qua kệ
                    if (rawDistance > 12f) {
                        val stagingPage = if (targetIndex > pagerState.currentPage) {
                            (targetIndex - 8).coerceAtLeast(0)
                        } else {
                            (targetIndex + 8).coerceAtMost(books.lastIndex)
                        }
                        pagerState.scrollToPage(stagingPage)
                    }

                    val adjustedPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    val pageDelta = targetIndex - adjustedPos
                    val glidePages = abs(pageDelta)
                    if (glidePages > 0.01f) {
                        val durationMs = (420 + (glidePages * 90f).toInt()).coerceIn(420, 1120)
                        pagerState.animateScrollBy(
                            value = pageDelta * stepPx,
                            animationSpec = tween(
                                durationMillis = durationMs,
                                easing = FastOutSlowInEasing
                            )
                        )
                    }
                    // Căn chỉnh chính xác tuyệt đối vào tâm sách mục tiêu
                    if (pagerState.currentPage != targetIndex || abs(pagerState.currentPageOffsetFraction) > 0.005f) {
                        pagerState.animateScrollToPage(
                            page = targetIndex,
                            animationSpec = spring(
                                dampingRatio = 0.88f,
                                stiffness = 360f
                            )
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(coverW),
                    contentPadding = PaddingValues(horizontal = horizontalPad),
                    pageSpacing = shelfPageSpacing,
                    flingBehavior = shelfFlingBehavior,
                    beyondViewportPageCount = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(shelfHeight + 6.dp)
                        .testTag("library_bookshelf_3d_pager")
                ) { page ->
                    val book = books[page]
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val absOffset = abs(pageOffset).coerceIn(0f, 6.5f)
                    val clamped01 = absOffset.coerceIn(0f, 1f)
                    // Đường cong chuyển tiếp mượt để sách rời tâm lập tức dựng thẳng dọc vào hàng trên kệ (không xoay vòng tròn)
                    val standProgress = clamped01 * clamped01 * (3f - 2f * clamped01)

                    // Độ dày gáy sách cứng thực tế (30dp–38dp tùy độ dài sách) & chênh nhẹ chiều cao như sách thật trên kệ
                    val bookThickness: Dp = remember(book.chapterCount, book.title) {
                        val chapFactor = (book.chapterCount.coerceIn(0, 400) / 400f)
                        val titleJitter = ((book.title.hashCode().and(0x7fffffff)) % 5) * 0.6f
                        (30f + chapFactor * 6.0f + titleJitter).dp
                    }
                    val shelfHeightVariation: Dp = remember(book.title) {
                        val bucket = (book.title.hashCode().and(0x7fffffff)) % 5
                        ((bucket - 2) * 2.5f).dp
                    }
                    val standingBookH = coverH + (shelfHeightVariation * standProgress)

                    // Khóa góc đứng dọc chuẩn ở 83° khi sách nằm trong hàng hai bên kệ (gáy quay thẳng ra trước)
                    val tiltDeg = standProgress * 83f
                    val isRightSide = pageOffset < 0f
                    val isLeftSide = pageOffset > 0f

                    // Vị trí X chính xác trên kệ: sách tâm ở 0, hai bên xếp thẳng hàng khít gáy sát nhau trên mặt kệ
                    val rawPagerX = -pageOffset * slotPitchPx
                    val extraSlots = (absOffset - 1f).coerceAtLeast(0f)
                    val targetShelfX = when {
                        absOffset < 0.0001f -> 0f
                        else -> {
                            val sideDir = if (isRightSide) 1f else -1f
                            val slot1X = firstStandingOffsetPx * standProgress
                            val extraRowX = extraSlots * standingSpinePitchPx
                            sideDir * (slot1X + extraRowX)
                        }
                    }

                    // Bù tâm hình học khi lật từ bìa trước (0°) sang gáy đứng dọc (83°) để gáy nằm đúng vị trí targetShelfX
                    val hingeCenterShiftPx = with(density) {
                        val halfCover = coverW.toPx() * 0.5f
                        val spineCenterBias = bookThickness.toPx() * 0.42f
                        (halfCover + spineCenterBias) * standProgress
                    }

                    // Sách ở giữa nhích nhẹ ra trước; sách đứng hai bên đặt chân vững chắc sát mặt ván gỗ kệ
                    val scale = 1f - (standProgress * 0.06f) - (extraSlots.coerceAtMost(3f) * 0.008f)
                    val shelfDropPx = with(density) {
                        val baseAlign = (standProgress * 6.dp.toPx()) - 4.dp.toPx()
                        val heightFooter = -(shelfHeightVariation.toPx() * 0.5f * standProgress)
                        baseAlign + heightFooter
                    }
                    val isSelected = book.id in selectedBookIds
                    val camDistPx = 30f * density.density

                    // Bảng màu vải/da gáy sách cổ điển giàu chiều sâu
                    val spinePalette = remember(book.title) {
                        val palettes = listOf(
                            Color(0xFF2B56C5) to Color(0xFF1A378A),
                            Color(0xFFB8543B) to Color(0xFF7D3120),
                            Color(0xFF257157) to Color(0xFF154736),
                            Color(0xFF5C43A4) to Color(0xFF392670),
                            Color(0xFF3C4959) to Color(0xFF222B36),
                            Color(0xFF9C6644) to Color(0xFF663F26)
                        )
                        palettes[(book.title.hashCode().and(0x7fffffff)) % palettes.size]
                    }

                    Box(
                        modifier = Modifier
                            .width(coverW)
                            .height(shelfHeight)
                            .zIndex(30f - absOffset)
                            .onGloballyPositioned { coords ->
                                if (page == activeIndex) {
                                    val bounds = coords.boundsInRoot()
                                    var rootNode = coords
                                    while (rootNode.parentLayoutCoordinates != null) {
                                        rootNode = rootNode.parentLayoutCoordinates!!
                                    }
                                    val rootW = rootNode.size.width.toFloat().coerceAtLeast(1f)
                                    val rootH = rootNode.size.height.toFloat().coerceAtLeast(1f)
                                    activeBookOrigin = TransformOrigin(
                                        pivotFractionX = (bounds.center.x / rootW).coerceIn(0.1f, 0.9f),
                                        pivotFractionY = (bounds.center.y / rootH).coerceIn(0.1f, 0.9f)
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Cụm sách 3D cứng: sách tâm đối diện sắc nét, sách hai bên đứng dọc ngay ngắn cùng quay gáy ra ngoài
                        Box(
                            modifier = Modifier
                                .size(width = coverW, height = standingBookH)
                                .graphicsLayer {
                                    translationX = (targetShelfX - rawPagerX) + hingeCenterShiftPx
                                    translationY = shelfDropPx
                                    scaleX = scale.coerceAtLeast(0.88f)
                                    scaleY = scale.coerceAtLeast(0.88f)
                                    alpha = (1f - ((absOffset - 3.6f).coerceAtLeast(0f) * 0.28f)).coerceIn(0.28f, 1f)
                                }
                                .combinedClickable(
                                    onClick = {
                                        if (page == pagerState.currentPage) {
                                            if (isMultiSelectMode) onToggleSelect(book.id)
                                            else onOpenBook(book, activeBookOrigin)
                                        } else {
                                            scope.launch {
                                                pagerState.animateScrollToPage(
                                                    page = page,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.86f,
                                                        stiffness = 300f
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (page != pagerState.currentPage) {
                                            scope.launch {
                                                pagerState.animateScrollToPage(
                                                    page = page,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.86f,
                                                        stiffness = 300f
                                                    )
                                                )
                                            }
                                        }
                                        menuTargetBook = book
                                        activeMenuExpanded = true
                                    }
                                )
                                .testTag("library_bookshelf_3d_book_${book.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            // A) Viền gáy trang giấy 3D bên phải khi sách ở chính giữa (0°)
                            val restingEdgeAlpha = (1f - (absOffset / 0.28f)).coerceIn(0f, 1f)
                            if (restingEdgeAlpha > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .offset(x = 7.dp)
                                        .size(width = 11.dp, height = standingBookH - 4.dp)
                                        .graphicsLayer { alpha = restingEdgeAlpha }
                                        .drawBehind {
                                            drawRoundRect(
                                                color = spinePalette.second,
                                                topLeft = Offset(size.width - 3.dp.toPx(), 0f),
                                                size = Size(3.dp.toPx(), size.height),
                                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                            )
                                            val pagesW = size.width - 2.5.dp.toPx()
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    colors = listOf(Color(0xFFE7DBC2), Color(0xFFF8F2E4), Color(0xFFDCCEB0))
                                                ),
                                                topLeft = Offset(0f, 2.dp.toPx()),
                                                size = Size(pagesW, size.height - 4.dp.toPx())
                                            )
                                            val lines = 4
                                            for (i in 1..lines) {
                                                val lx = pagesW * (i / (lines + 1f))
                                                drawLine(
                                                    color = Color(0xFF8C7A60).copy(alpha = 0.38f),
                                                    start = Offset(lx, 3.dp.toPx()),
                                                    end = Offset(lx, size.height - 3.dp.toPx()),
                                                    strokeWidth = 0.8.dp.toPx()
                                                )
                                            }
                                        }
                                )
                            }

                            // B) GÁY SÁCH CỨNG ĐỨNG DỌC (Cả hai hàng trái & phải đều đứng thẳng dọc quay gáy ra ngoài trên kệ)
                            if (tiltDeg > 0.6f) {
                                val spineEdgeTilt = if (isLeftSide) {
                                    // Hàng bên trái hơi nghiêng tự nhiên theo phối cảnh nhìn từ chính giữa
                                    -(90f - tiltDeg) * 0.55f
                                } else {
                                    -(90f - tiltDeg)
                                }
                                Bookshelf3DSpineFace(
                                    title = book.title,
                                    spineLight = spinePalette.first,
                                    spineDark = spinePalette.second,
                                    ink = ink,
                                    thickness = bookThickness,
                                    height = standingBookH,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .offset(x = -bookThickness)
                                        .graphicsLayer {
                                            transformOrigin = TransformOrigin(1f, 0.5f)
                                            rotationY = spineEdgeTilt
                                            cameraDistance = camDistPx
                                        }
                                )
                            }

                            // C) MẶT BÌA TRƯỚC SẮC NÉT (Khi sách đứng vào hàng hai bên, bìa khép dọc gọn gàng vào chiều sâu kệ)
                            Box(
                                modifier = Modifier
                                    .size(width = coverW, height = standingBookH)
                                    .graphicsLayer {
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        rotationY = tiltDeg
                                        cameraDistance = camDistPx
                                    }
                            ) {
                                Bookshelf3DCoverFace(
                                    title = book.title,
                                    coverPath = book.coverPath,
                                    fallbackTop = spinePalette.first,
                                    fallbackBottom = spinePalette.second,
                                    ink = ink,
                                    shadeAlpha = (standProgress * 0.28f).coerceIn(0f, 0.34f),
                                    modifier = Modifier.fillMaxSize()
                                )

                                val isActiveSearchMatch = highlightedBookId != null && book.id == highlightedBookId
                                if (isActiveSearchMatch && absOffset < 0.45f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .border(
                                                width = 2.8.dp,
                                                color = IosOrange,
                                                shape = RoundedCornerShape(
                                                    topStart = 2.dp,
                                                    bottomStart = 2.dp,
                                                    topEnd = 10.dp,
                                                    bottomEnd = 10.dp
                                                )
                                            )
                                    )
                                }

                                // Multi-select check indicator or Completed green checkmark top-right
                                if (isMultiSelectMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { onToggleSelect(book.id) },
                                        colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                    )
                                } else if (book.readingStatus == BookReadingStatus.COMPLETED) {
                                    BookCompletedCheckBadge(
                                        size = 22.dp,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 8.dp, end = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                // 3) Menu cài đặt sách mở trực tiếp ngay trên cuốn sách khi người dùng nhấn giữ (thay nút dấu 3 chấm cũ)
                Box(
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    val targetBookForMenu = menuTargetBook ?: activeBook
                    LibraryBookActionMenu(
                        book = targetBookForMenu,
                        expanded = activeMenuExpanded,
                        deleteLabel = deleteLabel,
                        onDismiss = { activeMenuExpanded = false },
                        onReadClick = { onOpenBook(targetBookForMenu, activeBookOrigin) },
                        onEditClick = { onEditBook(targetBookForMenu) },
                        onPreTranslateClick = { onPreTranslateBook(targetBookForMenu) },
                        onCleanClick = { onCleanBook(targetBookForMenu) },
                        onExportClick = { onExportBook(targetBookForMenu) },
                        onAddToCollectionClick = { onAddToCollection(targetBookForMenu) },
                        onDeleteClick = { onDeleteBook(targetBookForMenu.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3) Active Centered Book Metadata & Quick Actions beneath the Square Bookshelf
        AnimatedContent(
            targetState = activeBook,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            label = "bookshelf_active_meta"
        ) { book ->
            val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
                computeBookProgressPercent(book)
            }
            val progressFraction = (progressPercent / 100f).coerceIn(0f, 1f)
            val chapterBadge = remember(book.lastChapterIndex, book.chapterCount, book.sourceType, book.readingMode) {
                val currentIdx = (book.lastChapterIndex + 1).coerceAtMost(book.chapterCount.coerceAtLeast(1))
                val fmt = book.sourceType.uppercase().ifBlank { "EPUB" }
                when {
                    book.isComic -> "Tr. $currentIdx/${book.chapterCount} · $fmt"
                    book.isNativePdf -> "Tr. $currentIdx/${book.chapterCount} · PDF gốc"
                    book.chapterCount > 0 -> "Ch. $currentIdx/${book.chapterCount}"
                    else -> fmt
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Shelf counter badge (e.g. 2 / 14)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = neoSecondaryPaperColor(),
                    border = androidx.compose.foundation.BorderStroke(1.2.dp, ink.copy(alpha = 0.65f))
                ) {
                    Text(
                        text = "${activeIndex + 1} / ${books.size}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.5.dp)
                    )
                }

                Text(
                    text = book.title,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = book.author.ifBlank { "Chưa rõ tác giả" },
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(min = 56.dp, max = 104.dp)
                            .height(5.dp)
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
                    Text(
                        text = "$progressPercent%",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isDark) Color(0xFF3E1820) else LibraryCoralSoft
                    ) {
                        Text(
                            text = chapterBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFFF8096) else LibraryCoralText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Chiếc đèn gắn tường nằm ngang kiểu đèn rọi kệ sách cổ điển, tỏa chùm ánh sáng vàng ấm xuống
 * kệ sách 3D bên dưới (hiển thị trong cửa sổ Tác giả, Bộ sưu tập, Định dạng để bù khoảng trống phía trên
 * và giữ chiều cao kệ 3D ngang bằng với màn hình xem tất cả sách).
 */
@Composable
private fun BookshelfWarmHorizontalLamp(
    isDark: Boolean,
    ink: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.testTag("library_bookshelf_warm_lamp")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val centerX = w * 0.5f
        val barW = (w * 0.58f).coerceIn(170.dp.toPx(), 270.dp.toPx())
        val barH = 11.dp.toPx()
        val barLeft = centerX - barW * 0.5f
        val barRight = centerX + barW * 0.5f
        val barY = (h * 0.23f).coerceIn(18.dp.toPx(), 38.dp.toPx())
        val barBottom = barY + barH

        // 1) Chùm sáng vàng ấm tỏa rộng xuống toàn bộ mặt trên kệ sách 3D
        val outerCone = Path().apply {
            moveTo(barLeft + 6.dp.toPx(), barBottom - 1.dp.toPx())
            lineTo(barRight - 6.dp.toPx(), barBottom - 1.dp.toPx())
            lineTo((centerX + w * 0.49f).coerceAtMost(w), h)
            lineTo((centerX - w * 0.49f).coerceAtLeast(0f), h)
            close()
        }
        drawPath(
            path = outerCone,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFE47A).copy(alpha = if (isDark) 0.58f else 0.54f),
                    0.28f to Color(0xFFFFCC4D).copy(alpha = if (isDark) 0.36f else 0.34f),
                    0.68f to Color(0xFFFFB933).copy(alpha = if (isDark) 0.18f else 0.16f),
                    1.00f to Color(0xFFFFD35C).copy(alpha = if (isDark) 0.08f else 0.07f)
                ),
                startY = barBottom,
                endY = h
            )
        )

        // 2) Lõi ánh sáng vàng rực tập trung ở giữa chùm đèn
        val innerCone = Path().apply {
            moveTo(barLeft + 22.dp.toPx(), barBottom)
            lineTo(barRight - 22.dp.toPx(), barBottom)
            lineTo(centerX + w * 0.31f, h)
            lineTo(centerX - w * 0.31f, h)
            close()
        }
        drawPath(
            path = innerCone,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFF4BD).copy(alpha = if (isDark) 0.62f else 0.56f),
                    0.35f to Color(0xFFFFD863).copy(alpha = if (isDark) 0.26f else 0.24f),
                    1.00f to Color.Transparent
                ),
                startY = barBottom,
                endY = h
            )
        )

        // 3) Quầng sáng tròn dịu tỏa ngay sát dưới bóng đèn
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF6C7).copy(alpha = if (isDark) 0.72f else 0.65f),
                    Color(0xFFFFD354).copy(alpha = if (isDark) 0.32f else 0.26f),
                    Color.Transparent
                ),
                center = Offset(centerX, barBottom + 8.dp.toPx()),
                radius = barW * 0.54f
            ),
            topLeft = Offset(barLeft - 14.dp.toPx(), barBottom - 6.dp.toPx()),
            size = Size(barW + 28.dp.toPx(), (h - barBottom).coerceAtLeast(36.dp.toPx()) * 0.72f)
        )

        // 4) Hai tay đỡ gắn tường phía trên thanh đèn (chất liệu đồng thau tối)
        val mountTopY = (barY - 14.dp.toPx()).coerceAtLeast(4.dp.toPx())
        val leftArmX = centerX - barW * 0.28f
        val rightArmX = centerX + barW * 0.28f
        val brassArmColor = if (isDark) Color(0xFF9C7B46) else Color(0xFF6B512B)
        val armStrokeW = 3.2.dp.toPx()

        listOf(leftArmX, rightArmX).forEach { ax ->
            drawLine(
                color = brassArmColor,
                start = Offset(ax, mountTopY),
                end = Offset(ax, barY + 2.dp.toPx()),
                strokeWidth = armStrokeW,
                cap = StrokeCap.Round
            )
            // Đế ốp tường tròn nhỏ
            drawRoundRect(
                color = if (isDark) Color(0xFFB59254) else Color(0xFF7D5F33),
                topLeft = Offset(ax - 7.dp.toPx(), mountTopY - 2.dp.toPx()),
                size = Size(14.dp.toPx(), 4.5.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            )
        }

        // 5) Thân đèn ống ngang đồng thau cổ điển + dải bóng phát sáng vàng ấm ở cạnh dưới
        val barCorner = CornerRadius(barH * 0.5f, barH * 0.5f)
        // Bóng đổ nhẹ sau thân đèn
        drawRoundRect(
            color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.20f),
            topLeft = Offset(barLeft + 1.dp.toPx(), barY + 2.5.dp.toPx()),
            size = Size(barW, barH),
            cornerRadius = barCorner
        )
        // Thân kim loại đồng thau có ánh phản chiếu mượt
        drawRoundRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFF6A4E24),
                    0.28f to Color(0xFFE7C780),
                    0.56f to Color(0xFFB58A42),
                    1.00f to Color(0xFF4B3517)
                ),
                startY = barY,
                endY = barBottom
            ),
            topLeft = Offset(barLeft, barY),
            size = Size(barW, barH),
            cornerRadius = barCorner
        )
        // Nắp bo kim loại hai đầu đèn
        val capW = 8.dp.toPx()
        drawRoundRect(
            color = Color(0xFF3E2C14),
            topLeft = Offset(barLeft, barY),
            size = Size(capW, barH),
            cornerRadius = barCorner
        )
        drawRoundRect(
            color = Color(0xFF3E2C14),
            topLeft = Offset(barRight - capW, barY),
            size = Size(capW, barH),
            cornerRadius = barCorner
        )
        // Viền mảnh sắc nét quanh thân đèn
        drawRoundRect(
            color = ink.copy(alpha = if (isDark) 0.55f else 0.42f),
            topLeft = Offset(barLeft, barY),
            size = Size(barW, barH),
            cornerRadius = barCorner,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
        )
        // Dải đèn LED/sợi đốt phát sáng vàng rực ngay mặt dưới thân đèn
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFFFD863),
                    Color(0xFFFFFCE0),
                    Color(0xFFFFF8C9),
                    Color(0xFFFFD863)
                ),
                startX = barLeft + capW + 3.dp.toPx(),
                endX = barRight - capW - 3.dp.toPx()
            ),
            topLeft = Offset(barLeft + capW + 3.dp.toPx(), barBottom - 2.6.dp.toPx()),
            size = Size((barW - 2f * capW - 6.dp.toPx()).coerceAtLeast(24.dp.toPx()), 3.4.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
    }
}

/**
 * Flush zero-margin hardcover front face for the 3D Bookshelf cuboid so its left & right edges
 * join the 3D Spine and 3D Stacked Paper Page-Block with zero visual seam.
 */
@Composable
private fun Bookshelf3DCoverFace(
    title: String,
    coverPath: String?,
    fallbackTop: Color,
    fallbackBottom: Color,
    ink: Color,
    shadeAlpha: Float,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(coverPath) {
        mutableStateOf(LibraryCoverBitmapCache.getCached(coverPath))
    }

    LaunchedEffect(coverPath) {
        bitmap = LibraryCoverBitmapCache.loadHighRes(coverPath)
    }

    val coverShape = RoundedCornerShape(
        topStart = 2.dp,
        bottomStart = 2.dp,
        topEnd = 8.dp,
        bottomEnd = 8.dp
    )

    Box(
        modifier = modifier
            .clip(coverShape)
            .background(Brush.verticalGradient(listOf(fallbackTop, fallbackBottom)))
            .border(1.4.dp, ink, coverShape)
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "Bìa sách $title",
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Authentic hardcover left spine groove crease (giữ bìa sắc nét, không phủ lớp sương làm đục ảnh)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val grooveX = 8.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.16f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.18f),
                                Color.White.copy(alpha = 0.10f),
                                Color.Transparent
                            ),
                            startX = 0f,
                            endX = grooveX + 3.dp.toPx()
                        ),
                        topLeft = Offset.Zero,
                        size = Size(grooveX + 3.dp.toPx(), size.height)
                    )
                }
        )

        if (shadeAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = shadeAlpha))
            )
        }
    }
}

/**
 * True 3D Hardcover Spine face rendered perpendicular to the front cover's left edge,
 * featuring cylindrical binding curvature, archival gold head/tail bands, and rotated vertical title.
 */
@Composable
private fun Bookshelf3DSpineFace(
    title: String,
    spineLight: Color,
    spineDark: Color,
    ink: Color,
    thickness: Dp,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val spineShape = RoundedCornerShape(
        topStart = 4.dp,
        bottomStart = 4.dp,
        topEnd = 1.dp,
        bottomEnd = 1.dp
    )
    Box(
        modifier = modifier
            .size(width = thickness, height = height)
            .clip(spineShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        spineDark,
                        spineLight,
                        spineLight.copy(alpha = 0.94f),
                        spineDark
                    )
                )
            )
            .border(1.3.dp, ink, spineShape)
            .drawBehind {
                // Cylindrical spine specular ridge + embossed gold archival bands
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.26f),
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.30f)
                        )
                    )
                )
                val bandColor = Color(0xFFFFF1CE).copy(alpha = 0.56f)
                val bandPad = 4.dp.toPx()
                val bandW = (size.width - bandPad * 2f).coerceAtLeast(4f)
                drawRoundRect(
                    color = bandColor,
                    topLeft = Offset(bandPad, 16.dp.toPx()),
                    size = Size(bandW, 2.6.dp.toPx()),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRoundRect(
                    color = bandColor,
                    topLeft = Offset(bandPad, 22.dp.toPx()),
                    size = Size(bandW, 1.4.dp.toPx()),
                    cornerRadius = CornerRadius(1f, 1f)
                )
                drawRoundRect(
                    color = bandColor,
                    topLeft = Offset(bandPad, size.height - 24.dp.toPx()),
                    size = Size(bandW, 1.4.dp.toPx()),
                    cornerRadius = CornerRadius(1f, 1f)
                )
                drawRoundRect(
                    color = bandColor,
                    topLeft = Offset(bandPad, size.height - 18.dp.toPx()),
                    size = Size(bandW, 2.6.dp.toPx()),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Vertical rotated spine title readable along the standing book spine
        Box(
            modifier = Modifier
                .requiredWidth(height - 64.dp)
                .requiredHeight(thickness - 6.dp)
                .graphicsLayer { rotationZ = -90f },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                color = Color(0xFFFFF8E8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * True 3D Stacked Cream Paper Page-Block face rendered perpendicular to the front cover's right edge,
 * framed by front/back hardcover board overhangs, crisp vertical paper leaf striations, and ribbon tail.
 */
@Composable
private fun Bookshelf3DPageBlockFace(
    boardColor: Color,
    ink: Color,
    thickness: Dp,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val blockShape = RoundedCornerShape(
        topStart = 1.dp,
        bottomStart = 1.dp,
        topEnd = 4.dp,
        bottomEnd = 4.dp
    )
    Box(
        modifier = modifier
            .size(width = thickness, height = height)
            .clip(blockShape)
            .background(boardColor)
            .border(1.3.dp, ink, blockShape)
            .drawBehind {
                val boardLip = 3.2.dp.toPx()
                val insetV = 4.dp.toPx()
                val pagesLeft = 1.5.dp.toPx()
                val pagesW = (size.width - pagesLeft - boardLip).coerceAtLeast(6f)
                val pagesH = (size.height - insetV * 2f).coerceAtLeast(10f)

                // Warm stacked archival paper block recessed inside front & back hardcover boards
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFFDED1B7),
                            Color(0xFFF8F1E2),
                            Color(0xFFF3E8D2),
                            Color(0xFFD5C5A7)
                        ),
                        startX = pagesLeft,
                        endX = pagesLeft + pagesW
                    ),
                    topLeft = Offset(pagesLeft, insetV),
                    size = Size(pagesW, pagesH)
                )

                // Top & bottom recessed inner cover shadow on the paper edges
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.24f), Color.Transparent),
                        startY = insetV,
                        endY = insetV + 12.dp.toPx()
                    ),
                    topLeft = Offset(pagesLeft, insetV),
                    size = Size(pagesW, 12.dp.toPx())
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)),
                        startY = insetV + pagesH - 12.dp.toPx(),
                        endY = insetV + pagesH
                    ),
                    topLeft = Offset(pagesLeft, insetV + pagesH - 12.dp.toPx()),
                    size = Size(pagesW, 12.dp.toPx())
                )

                // Fine vertical paper-sheet striations so the book looks genuinely thick & multi-paged
                val sheetCount = 11
                for (i in 1..sheetCount) {
                    val sx = pagesLeft + pagesW * (i / (sheetCount + 1f))
                    val alpha = if (i % 3 == 0) 0.34f else 0.17f
                    drawLine(
                        color = Color(0xFF7D6B52).copy(alpha = alpha),
                        start = Offset(sx, insetV + 1.dp.toPx()),
                        end = Offset(sx, insetV + pagesH - 1.dp.toPx()),
                        strokeWidth = 0.85.dp.toPx()
                    )
                }

                // Back hardcover board vertical bevel highlight on far right edge
                drawLine(
                    color = Color.White.copy(alpha = 0.18f),
                    start = Offset(pagesLeft + pagesW + 0.8.dp.toPx(), 2.dp.toPx()),
                    end = Offset(pagesLeft + pagesW + 0.8.dp.toPx(), size.height - 2.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
            }
    )
}

/**
 * View Mode 5: Vertical Stacked Card Deck ("Thẻ bài") — xếp chồng thẻ bài theo chiều sâu 3D,
 * vuốt dọc lên / xuống để di chuyển mượt giữa các cuốn sách (tương tự Kệ sách 3D nhưng theo chiều dọc).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryStackedCardDeckView(
    books: List<LibraryBook>,
    isMultiSelectMode: Boolean,
    selectedBookIds: Set<String>,
    deleteLabel: String,
    onToggleSelect: (String) -> Unit,
    onOpenBook: (LibraryBook, TransformOrigin) -> Unit,
    onEditBook: (LibraryBook) -> Unit,
    onPreTranslateBook: (LibraryBook) -> Unit,
    onCleanBook: (LibraryBook) -> Unit,
    onExportBook: (LibraryBook) -> Unit,
    onAddToCollection: (LibraryBook) -> Unit,
    onDeleteBook: (String) -> Unit,
    highlightedBookId: String? = null,
    matchedBookIds: Set<String> = emptySet(),
    searchJumpNonce: Int = 0
) {
    if (books.isEmpty()) return

    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { books.size })
    val activeIndex = pagerState.currentPage.coerceIn(0, books.lastIndex)
    val activeBook = books[activeIndex]
    var activeBookOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    var activeMenuExpanded by remember { mutableStateOf(false) }
    var menuTargetBook by remember { mutableStateOf<LibraryBook?>(null) }

    val deckFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(2),
        snapPositionalThreshold = 0.28f,
        snapAnimationSpec = spring(
            dampingRatio = 0.92f,
            stiffness = 125f
        )
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_card_deck_view")
    ) {
        // Sắp xếp toàn màn hình: vùng chồng sách 3D nghiêng ~45° nhìn từ trên xuống + thông tin sách gọn ở dưới
        // Chừa khoảng không phía trên đủ rộng để cuốn sách vuốt lên bay vượt hẳn qua cuốn tiếp theo rồi mới vòng ra sau
        val metaReserveH = 166.dp
        val stageH = (maxHeight - metaReserveH).coerceAtLeast(372.dp)
        // Tỉ lệ bìa sách dọc chuẩn 2:3, cân đối để nhìn thấy rõ chồng sách nghiêng 45° & chừa đủ khoảng không phía trên
        val rawBookH = (stageH * 0.52f).coerceIn(216.dp, 276.dp)
        val bookW = (rawBookH * (2f / 3f)).coerceIn(146.dp, (maxWidth - 104.dp).coerceAtLeast(146.dp))
        val bookH = bookW * 1.50f

        val topStackPad = ((stageH - bookH) * 0.62f).coerceIn(92.dp, 152.dp)
        val bottomPagerPad = (stageH - bookH - topStackPad).coerceAtLeast(44.dp)
        // Khoảng bước vuốt lớn (~84% chiều cao sách) giúp tốc độ lướt tay chậm rãi, đằm và chính xác
        val deckPageSpacing = (-bookH * 0.16f)
        val slotPitchPx = with(density) { (bookH + deckPageSpacing).toPx().coerceAtLeast(1f) }
        val bookHPx = with(density) { bookH.toPx().coerceAtLeast(1f) }
        // Khoảng lộ bậc của các cuốn sách phía sau trong chồng sách dọc nhìn nghiêng ~45° từ trên xuống
        val upperStackFirstStepPx = with(density) { 30.dp.toPx() }
        val upperStackNextStepPx = with(density) { 22.dp.toPx() }
        val lowerStackStepPx = with(density) { 28.dp.toPx() }
        val lowerStackCurvePx = with(density) { 1.6.dp.toPx() }
        // Độ nâng vượt đỉnh khi vuốt qua: vượt trọn chiều cao chiếu nghiêng của cuốn kế tiếp mà vẫn nằm gọn trong khung hình
        val clearPassApexPx = bookHPx * 0.70f
        val camDistPx = 19f * density.density

        // Tự động lướt dọc chậm mượt qua chồng sách 3D đến cuốn sách khớp từ khóa tìm kiếm
        LaunchedEffect(highlightedBookId, searchJumpNonce, books) {
            val targetId = highlightedBookId ?: return@LaunchedEffect
            val targetIndex = books.indexOfFirst { it.id == targetId }
            if (targetIndex < 0) return@LaunchedEffect
            delay(85L)
            if (targetIndex == pagerState.currentPage && abs(pagerState.currentPageOffsetFraction) < 0.01f) {
                return@LaunchedEffect
            }
            val layoutStepPx = (pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing).toFloat()
            val stepPx = if (layoutStepPx > 1f) layoutStepPx else slotPitchPx
            val currentPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
            val rawDistance = abs(targetIndex - currentPos)

            if (rawDistance > 8f) {
                val stagingPage = if (targetIndex > pagerState.currentPage) {
                    (targetIndex - 5).coerceAtLeast(0)
                } else {
                    (targetIndex + 5).coerceAtMost(books.lastIndex)
                }
                pagerState.scrollToPage(stagingPage)
            }

            val adjustedPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
            val pageDelta = targetIndex - adjustedPos
            val glidePages = abs(pageDelta)
            if (glidePages > 0.01f) {
                val durationMs = (560 + (glidePages * 150f).toInt()).coerceIn(560, 1450)
                pagerState.animateScrollBy(
                    value = pageDelta * stepPx,
                    animationSpec = tween(
                        durationMillis = durationMs,
                        easing = FastOutSlowInEasing
                    )
                )
            }
            if (pagerState.currentPage != targetIndex || abs(pagerState.currentPageOffsetFraction) > 0.005f) {
                pagerState.animateScrollToPage(
                    page = targetIndex,
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = 130f
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 86.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1) Vùng Xếp Chồng Bìa Sách 3D Vuốt Dọc + Hai đèn dọc hắt ánh sáng vàng ấm từ 2 bên
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(stageH),
                contentAlignment = Alignment.TopCenter
            ) {
                // Cặp đèn tường dọc bên trái & phải hắt chùm sáng vàng ấm vào chồng sách 3D
                CardDeckDualVerticalWarmLamps(
                    isDark = isDark,
                    ink = ink,
                    modifier = Modifier.fillMaxSize()
                )

                VerticalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(bookH),
                    contentPadding = PaddingValues(top = topStackPad, bottom = bottomPagerPad),
                    pageSpacing = deckPageSpacing,
                    flingBehavior = deckFlingBehavior,
                    beyondViewportPageCount = 4,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { clip = false }
                        .testTag("library_card_deck_pager")
                ) { page ->
                    val book = books[page]
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val rawPagerY = -pageOffset * slotPitchPx

                    // Chồng sách dọc nhìn nghiêng ~45° từ trên xuống + chuyển động vượt qua trọn vẹn 2 pha:
                    // - Pha 1 (upDepth: 0 -> 0.58): Cuốn đang vuốt giữ ở TRƯỚC (zIndex cao nhất), trượt lên cao vượt qua
                    //   trọn đỉnh cuốn sách kế tiếp (không bị nhảy hình / mất nửa cuốn).
                    // - Pha 2 (upDepth: 0.58 -> 1.0): Sau khi đã vượt qua đỉnh, cuốn sách mới hạ zIndex ra phía SAU
                    //   và trượt êm vào bậc trên cùng của chồng sách phía sau.
                    val isAboveSlot = pageOffset > 0f
                    val upDepth = pageOffset.coerceAtLeast(0f)
                    val downDepth = (-pageOffset).coerceAtLeast(0f)
                    val passApex = 0.58f

                    val targetDeckY = if (isAboveSlot) {
                        when {
                            upDepth <= passApex -> {
                                val t1 = (upDepth / passApex).coerceIn(0f, 1f)
                                val easeOut = sin(t1 * PI * 0.5).toFloat()
                                -(easeOut * clearPassApexPx)
                            }
                            upDepth <= 1f -> {
                                val t2 = ((upDepth - passApex) / (1f - passApex)).coerceIn(0f, 1f)
                                val smoothStep = (1f - kotlin.math.cos(t2 * PI).toFloat()) * 0.5f
                                -(clearPassApexPx + (upperStackFirstStepPx - clearPassApexPx) * smoothStep)
                            }
                            else -> {
                                val extra = (upDepth - 1f).coerceAtMost(3.2f)
                                -(upperStackFirstStepPx + extra * upperStackNextStepPx)
                            }
                        }
                    } else {
                        val clampedDown = downDepth.coerceAtMost(3.8f)
                        clampedDown * lowerStackStepPx - (clampedDown * clampedDown * lowerStackCurvePx)
                    }

                    val bookScale = if (isAboveSlot) {
                        when {
                            upDepth <= passApex -> {
                                val t1 = (upDepth / passApex).coerceIn(0f, 1f)
                                // Hơi nổi nhẹ lúc bắt đầu nhấc rồi thu gọn dần khi vượt đỉnh
                                val liftBump = sin(t1 * PI).toFloat() * 0.03f
                                (1f + liftBump - t1 * 0.09f).coerceIn(0.88f, 1.04f)
                            }
                            upDepth <= 1f -> {
                                val t2 = ((upDepth - passApex) / (1f - passApex)).coerceIn(0f, 1f)
                                (0.91f - t2 * 0.02f).coerceIn(0.86f, 0.94f)
                            }
                            else -> {
                                val extra = (upDepth - 1f).coerceAtMost(3.2f)
                                (0.89f - extra * 0.055f).coerceIn(0.70f, 0.90f)
                            }
                        }
                    } else {
                        (1f - downDepth.coerceAtMost(3.8f) * 0.058f).coerceIn(0.74f, 1f)
                    }

                    val bookAlpha = if (isAboveSlot) {
                        (1f - (upDepth - 2.85f).coerceAtLeast(0f) * 0.9f).coerceIn(0f, 1f)
                    } else {
                        (1f - (downDepth - 2.95f).coerceAtLeast(0f) * 0.9f).coerceIn(0f, 1f)
                    }

                    // Góc nghiêng ~45° nhìn từ trên xuống cho toàn bộ chồng sách (đầu sách ngả về sau, chân sách hướng về người đọc)
                    val baseTiltDeg = 36f
                    val bookRotX = if (isAboveSlot) {
                        when {
                            upDepth <= passApex -> {
                                val t1 = (upDepth / passApex).coerceIn(0f, 1f)
                                // Khi bay vượt lên trên, sách ngả thêm nhẹ tạo cảm giác lướt qua đỉnh mượt mà
                                baseTiltDeg + sin(t1 * PI * 0.5).toFloat() * 12f
                            }
                            upDepth <= 1f -> {
                                val t2 = ((upDepth - passApex) / (1f - passApex)).coerceIn(0f, 1f)
                                val smoothStep = (1f - kotlin.math.cos(t2 * PI).toFloat()) * 0.5f
                                (baseTiltDeg + 12f) - smoothStep * 9f
                            }
                            else -> {
                                val extra = (upDepth - 1f).coerceAtMost(3.2f)
                                (baseTiltDeg + 3f + extra * 2.4f).coerceAtMost(47f)
                            }
                        }
                    } else {
                        (baseTiltDeg + downDepth.coerceAtMost(3.8f) * 2.4f).coerceAtMost(46f)
                    }

                    // Nghiêng nhẹ trục Y (-6°) để lộ rõ đồng thời gáy cong trái & độ dày khối trang giấy 3D bên phải
                    val bookRotY = if (abs(pageOffset) < 1f) {
                        -6.0f * (1f - abs(pageOffset) * 0.25f)
                    } else {
                        -4.5f
                    }

                    // Z-index chỉ đổi ra phía sau ĐÚNG TẠI ĐỈNH (passApex = 0.58) sau khi đã bay vượt qua cuốn kế tiếp
                    val bookZIndex = when {
                        !isAboveSlot -> 50f - downDepth
                        upDepth < passApex -> 60f - upDepth
                        else -> 46f - upDepth
                    }

                    val shadeAlpha = when {
                        !isAboveSlot -> (downDepth * (if (isDark) 0.14f else 0.085f)).coerceIn(0f, 0.34f)
                        upDepth < passApex -> 0f
                        else -> ((((upDepth - passApex) / (1f - passApex)).coerceIn(0f, 1f) * 0.7f +
                            (upDepth - 1f).coerceAtLeast(0f) * 0.4f) *
                            (if (isDark) 0.18f else 0.11f)).coerceIn(0f, 0.36f)
                    }

                    val isSelected = book.id in selectedBookIds
                    val isActiveSearchMatch = highlightedBookId != null && book.id == highlightedBookId

                    // Độ dày gáy & khối trang giấy 3D thực tế thay đổi theo số chương sách (11dp..16dp)
                    val pageBlockThickness: Dp = remember(book.chapterCount, book.title) {
                        val chapFactor = (book.chapterCount.coerceIn(0, 400) / 400f)
                        val titleJitter = ((book.title.hashCode().and(0x7fffffff)) % 4) * 0.65f
                        (11.5f + chapFactor * 3.5f + titleJitter).dp
                    }
                    val bottomBlockThickness: Dp = (pageBlockThickness * 0.76f).coerceIn(8.5.dp, 12.dp)

                    val spinePalette = remember(book.title) {
                        val palettes = listOf(
                            Color(0xFF2B56C5) to Color(0xFF1A378A),
                            Color(0xFFB8543B) to Color(0xFF7D3120),
                            Color(0xFF257157) to Color(0xFF154736),
                            Color(0xFF5C43A4) to Color(0xFF392670),
                            Color(0xFF3C4959) to Color(0xFF222B36),
                            Color(0xFF9C6644) to Color(0xFF663F26)
                        )
                        palettes[(book.title.hashCode().and(0x7fffffff)) % palettes.size]
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bookH)
                            .zIndex(bookZIndex)
                            .onGloballyPositioned { coords ->
                                if (page == activeIndex) {
                                    val bounds = coords.boundsInRoot()
                                    var rootNode = coords
                                    while (rootNode.parentLayoutCoordinates != null) {
                                        rootNode = rootNode.parentLayoutCoordinates!!
                                    }
                                    val rootW = rootNode.size.width.toFloat().coerceAtLeast(1f)
                                    val rootH = rootNode.size.height.toFloat().coerceAtLeast(1f)
                                    activeBookOrigin = TransformOrigin(
                                        pivotFractionX = (bounds.center.x / rootW).coerceIn(0.1f, 0.9f),
                                        pivotFractionY = (bounds.center.y / rootH).coerceIn(0.1f, 0.9f)
                                    )
                                }
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        if (bookAlpha > 0.01f) {
                            CardDeck3DHardcoverBook(
                                book = book,
                                coverW = bookW,
                                coverH = bookH,
                                rightThickness = pageBlockThickness,
                                bottomThickness = bottomBlockThickness,
                                spineLight = spinePalette.first,
                                spineDark = spinePalette.second,
                                ink = ink,
                                isDark = isDark,
                                shadeAlpha = shadeAlpha,
                                shadowIntensity = (1f - abs(pageOffset).coerceAtMost(2.5f) * 0.22f).coerceIn(0.24f, 1f),
                                isSelected = isSelected,
                                isMultiSelectMode = isMultiSelectMode,
                                isActiveSearchMatch = isActiveSearchMatch && abs(pageOffset) < 0.45f,
                                onToggleSelect = { onToggleSelect(book.id) },
                                modifier = Modifier
                                    .graphicsLayer {
                                        translationY = targetDeckY - rawPagerY
                                        scaleX = bookScale
                                        scaleY = bookScale
                                        alpha = bookAlpha
                                        rotationX = bookRotX
                                        rotationY = bookRotY
                                        cameraDistance = camDistPx
                                        transformOrigin = TransformOrigin(0.5f, 0.52f)
                                    }
                                    .combinedClickable(
                                        onClick = {
                                            if (page == pagerState.currentPage) {
                                                if (isMultiSelectMode) onToggleSelect(book.id)
                                                else onOpenBook(book, activeBookOrigin)
                                            } else {
                                                scope.launch {
                                                    pagerState.animateScrollToPage(
                                                        page = page,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.92f,
                                                            stiffness = 130f
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (page != pagerState.currentPage) {
                                                scope.launch {
                                                    pagerState.animateScrollToPage(
                                                        page = page,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.92f,
                                                            stiffness = 130f
                                                        )
                                                    )
                                                }
                                            }
                                            menuTargetBook = book
                                            activeMenuExpanded = true
                                        }
                                    )
                                    .testTag("library_card_deck_book_${book.id}")
                            )
                        }
                    }
                }

                // Menu 3 chấm chia sẻ chung trên cuốn sách 3D đang chọn
                Box(modifier = Modifier.align(Alignment.Center)) {
                    val targetBookForMenu = menuTargetBook ?: activeBook
                    LibraryBookActionMenu(
                        book = targetBookForMenu,
                        expanded = activeMenuExpanded,
                        deleteLabel = deleteLabel,
                        onDismiss = { activeMenuExpanded = false },
                        onReadClick = { onOpenBook(targetBookForMenu, activeBookOrigin) },
                        onEditClick = { onEditBook(targetBookForMenu) },
                        onPreTranslateClick = { onPreTranslateBook(targetBookForMenu) },
                        onCleanClick = { onCleanBook(targetBookForMenu) },
                        onExportClick = { onExportBook(targetBookForMenu) },
                        onAddToCollectionClick = { onAddToCollection(targetBookForMenu) },
                        onDeleteClick = { onDeleteBook(targetBookForMenu.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 2) Thông tin cuốn sách đang chọn gọn đẹp bên dưới chồng sách 3D (để ảnh bìa sách hiển thị trọn vẹn)
            AnimatedContent(
                targetState = activeBook,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                },
                label = "card_deck_active_meta"
            ) { book ->
                val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
                    computeBookProgressPercent(book)
                }
                val progressFraction = (progressPercent / 100f).coerceIn(0f, 1f)
                val chapterBadge = remember(book.lastChapterIndex, book.chapterCount, book.sourceType, book.readingMode) {
                    val currentIdx = (book.lastChapterIndex + 1).coerceAtMost(book.chapterCount.coerceAtLeast(1))
                    val fmt = book.sourceType.uppercase().ifBlank { "EPUB" }
                    when {
                        book.isComic -> "Tr. $currentIdx/${book.chapterCount} · $fmt"
                        book.isNativePdf -> "Tr. $currentIdx/${book.chapterCount} · PDF gốc"
                        book.chapterCount > 0 -> "Ch. $currentIdx/${book.chapterCount}"
                        else -> fmt
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 340.dp)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = neoSecondaryPaperColor(),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, ink.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = "${activeIndex + 1} / ${books.size}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.5.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LibraryCoralSoft
                        ) {
                            Text(
                                text = chapterBadge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = LibraryCoralText,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(neoSecondaryPaperColor())
                                .border(1.1.dp, ink.copy(alpha = 0.65f), CircleShape)
                                .clickable {
                                    menuTargetBook = book
                                    activeMenuExpanded = true
                                }
                                .testTag("library_card_deck_menu_${book.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Tùy chọn sách",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Text(
                        text = book.title,
                        fontSize = 15.5.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = book.author.ifBlank { "Chưa rõ tác giả" },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 1.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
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
                        Text(
                            text = "$progressPercent%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Cặp đèn tường nằm dọc 2 bên trái & phải dành cho chế độ xem Thẻ bài 3D:
 * - Gồm 2 thân đèn ống đồng thau dựng dọc bám 2 mép màn hình với tay đỡ gắn tường và dải bóng phát sáng mặt trong.
 * - Hắt chùm ánh sáng vàng ấm giao thoa dịu nhẹ vào trung tâm chồng sách 3D (hiển thị cả trong Tất cả & Bộ sưu tập).
 */
@Composable
private fun CardDeckDualVerticalWarmLamps(
    isDark: Boolean,
    ink: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.testTag("library_card_deck_dual_warm_lamps")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val barW = 9.5.dp.toPx()
        val barH = (h * 0.56f).coerceIn(156.dp.toPx(), 236.dp.toPx())
        val barTop = ((h - barH) * 0.48f).coerceAtLeast(18.dp.toPx())
        val barBottom = barTop + barH
        val centerY = (barTop + barBottom) * 0.5f
        val edgeInset = 6.dp.toPx()

        val leftBarX = edgeInset
        val leftEmitX = leftBarX + barW
        val rightBarX = w - edgeInset - barW
        val rightEmitX = rightBarX

        val outerReachX = w * 0.56f
        val innerReachX = w * 0.35f
        val beamSpreadTop = (barTop - h * 0.22f).coerceAtLeast(0f)
        val beamSpreadBottom = (barBottom + h * 0.22f).coerceAtMost(h)

        // 1) Chùm sáng vàng ấm từ đèn dọc TRÁI hắt vào giữa
        val leftOuterCone = Path().apply {
            moveTo(leftEmitX - 1.dp.toPx(), barTop + 6.dp.toPx())
            lineTo(outerReachX, beamSpreadTop)
            lineTo(outerReachX, beamSpreadBottom)
            lineTo(leftEmitX - 1.dp.toPx(), barBottom - 6.dp.toPx())
            close()
        }
        drawPath(
            path = leftOuterCone,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFE47A).copy(alpha = if (isDark) 0.54f else 0.48f),
                    0.30f to Color(0xFFFFCC4D).copy(alpha = if (isDark) 0.32f else 0.28f),
                    0.68f to Color(0xFFFFB933).copy(alpha = if (isDark) 0.14f else 0.12f),
                    1.00f to Color.Transparent
                ),
                startX = leftEmitX,
                endX = outerReachX
            )
        )

        val leftInnerCone = Path().apply {
            moveTo(leftEmitX, barTop + 18.dp.toPx())
            lineTo(innerReachX, (barTop - h * 0.08f).coerceAtLeast(0f))
            lineTo(innerReachX, (barBottom + h * 0.08f).coerceAtMost(h))
            lineTo(leftEmitX, barBottom - 18.dp.toPx())
            close()
        }
        drawPath(
            path = leftInnerCone,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFF5C2).copy(alpha = if (isDark) 0.58f else 0.50f),
                    0.42f to Color(0xFFFFD863).copy(alpha = if (isDark) 0.24f else 0.20f),
                    1.00f to Color.Transparent
                ),
                startX = leftEmitX,
                endX = innerReachX
            )
        )

        // 2) Chùm sáng vàng ấm từ đèn dọc PHẢI hắt vào giữa (đối xứng)
        val rightOuterEndX = w - outerReachX
        val rightInnerEndX = w - innerReachX

        val rightOuterCone = Path().apply {
            moveTo(rightEmitX + 1.dp.toPx(), barTop + 6.dp.toPx())
            lineTo(rightOuterEndX, beamSpreadTop)
            lineTo(rightOuterEndX, beamSpreadBottom)
            lineTo(rightEmitX + 1.dp.toPx(), barBottom - 6.dp.toPx())
            close()
        }
        drawPath(
            path = rightOuterCone,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.32f to Color(0xFFFFB933).copy(alpha = if (isDark) 0.14f else 0.12f),
                    0.70f to Color(0xFFFFCC4D).copy(alpha = if (isDark) 0.32f else 0.28f),
                    1.00f to Color(0xFFFFE47A).copy(alpha = if (isDark) 0.54f else 0.48f)
                ),
                startX = rightOuterEndX,
                endX = rightEmitX
            )
        )

        val rightInnerCone = Path().apply {
            moveTo(rightEmitX, barTop + 18.dp.toPx())
            lineTo(rightInnerEndX, (barTop - h * 0.08f).coerceAtLeast(0f))
            lineTo(rightInnerEndX, (barBottom + h * 0.08f).coerceAtMost(h))
            lineTo(rightEmitX, barBottom - 18.dp.toPx())
            close()
        }
        drawPath(
            path = rightInnerCone,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.58f to Color(0xFFFFD863).copy(alpha = if (isDark) 0.24f else 0.20f),
                    1.00f to Color(0xFFFFF5C2).copy(alpha = if (isDark) 0.58f else 0.50f)
                ),
                startX = rightInnerEndX,
                endX = rightEmitX
            )
        )

        // 3) Quầng sáng tròn dịu gần hai bóng đèn & điểm giao thoa ấm ở trung tâm sau chồng sách
        val haloW = (w * 0.24f).coerceAtLeast(56.dp.toPx())
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF6C7).copy(alpha = if (isDark) 0.65f else 0.56f),
                    Color(0xFFFFD354).copy(alpha = if (isDark) 0.26f else 0.20f),
                    Color.Transparent
                ),
                center = Offset(leftEmitX + 6.dp.toPx(), centerY),
                radius = barH * 0.56f
            ),
            topLeft = Offset(leftEmitX - 6.dp.toPx(), barTop - 16.dp.toPx()),
            size = Size(haloW, barH + 32.dp.toPx())
        )
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF6C7).copy(alpha = if (isDark) 0.65f else 0.56f),
                    Color(0xFFFFD354).copy(alpha = if (isDark) 0.26f else 0.20f),
                    Color.Transparent
                ),
                center = Offset(rightEmitX - 6.dp.toPx(), centerY),
                radius = barH * 0.56f
            ),
            topLeft = Offset(rightEmitX - haloW + 6.dp.toPx(), barTop - 16.dp.toPx()),
            size = Size(haloW, barH + 32.dp.toPx())
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFDC73).copy(alpha = if (isDark) 0.16f else 0.15f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, centerY),
                radius = w * 0.44f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, centerY)
        )

        // 4) Vẽ thân 2 chiếc đèn ống đồng thau cổ điển dựng dọc bên trái & phải
        val brassArmColor = if (isDark) Color(0xFF9C7B46) else Color(0xFF6B512B)
        val wallPlateColor = if (isDark) Color(0xFFB59254) else Color(0xFF7D5F33)
        val armStrokeW = 2.8.dp.toPx()
        val topArmY = barTop + barH * 0.22f
        val bottomArmY = barBottom - barH * 0.22f
        val barCorner = CornerRadius(barW * 0.5f, barW * 0.5f)
        val capH = 7.dp.toPx()
        val glowStripW = 2.6.dp.toPx()

        fun drawVerticalLampBody(barX: Float, isLeftSide: Boolean) {
            val wallX = if (isLeftSide) 0f else w
            val mountPlateX = if (isLeftSide) 0f else w - 3.5.dp.toPx()

            // Hai tay đỡ gắn tường ngang
            listOf(topArmY, bottomArmY).forEach { ay ->
                drawLine(
                    color = brassArmColor,
                    start = Offset(wallX, ay),
                    end = Offset(barX + barW * 0.5f, ay),
                    strokeWidth = armStrokeW,
                    cap = StrokeCap.Round
                )
                drawRoundRect(
                    color = wallPlateColor,
                    topLeft = Offset(mountPlateX, ay - 6.dp.toPx()),
                    size = Size(3.5.dp.toPx(), 12.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }

            // Bóng đổ nhẹ sau thân đèn dọc
            drawRoundRect(
                color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.20f),
                topLeft = Offset(barX + (if (isLeftSide) 1.5.dp.toPx() else -1.5.dp.toPx()), barTop + 2.dp.toPx()),
                size = Size(barW, barH),
                cornerRadius = barCorner
            )

            // Thân kim loại đồng thau có ánh kim loại theo chiều ngang ống
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colorStops = if (isLeftSide) {
                        arrayOf(
                            0.00f to Color(0xFF4B3517),
                            0.36f to Color(0xFFB58A42),
                            0.68f to Color(0xFFE7C780),
                            1.00f to Color(0xFF6A4E24)
                        )
                    } else {
                        arrayOf(
                            0.00f to Color(0xFF6A4E24),
                            0.32f to Color(0xFFE7C780),
                            0.64f to Color(0xFFB58A42),
                            1.00f to Color(0xFF4B3517)
                        )
                    },
                    startX = barX,
                    endX = barX + barW
                ),
                topLeft = Offset(barX, barTop),
                size = Size(barW, barH),
                cornerRadius = barCorner
            )

            // Dải bóng phát sáng vàng kem dọc theo mép trong của thanh đèn
            val stripX = if (isLeftSide) (barX + barW - glowStripW - 0.6.dp.toPx()) else (barX + 0.6.dp.toPx())
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFFFFD86B),
                        0.20f to Color(0xFFFFF8DC),
                        0.80f to Color(0xFFFFF8DC),
                        1.00f to Color(0xFFFFD86B)
                    ),
                    startY = barTop + capH,
                    endY = barBottom - capH
                ),
                topLeft = Offset(stripX, barTop + capH + 1.dp.toPx()),
                size = Size(glowStripW, (barH - capH * 2f - 2.dp.toPx()).coerceAtLeast(10.dp.toPx())),
                cornerRadius = CornerRadius(glowStripW * 0.5f, glowStripW * 0.5f)
            )

            // Nắp bo kim loại 2 đầu trên & dưới
            drawRoundRect(
                color = Color(0xFF3E2C14),
                topLeft = Offset(barX, barTop),
                size = Size(barW, capH),
                cornerRadius = barCorner
            )
            drawRoundRect(
                color = Color(0xFF3E2C14),
                topLeft = Offset(barX, barBottom - capH),
                size = Size(barW, capH),
                cornerRadius = barCorner
            )

            // Viền mảnh sắc nét quanh thân đèn
            drawRoundRect(
                color = ink.copy(alpha = if (isDark) 0.55f else 0.42f),
                topLeft = Offset(barX, barTop),
                size = Size(barW, barH),
                cornerRadius = barCorner,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }

        drawVerticalLampBody(barX = leftBarX, isLeftSide = true)
        drawVerticalLampBody(barX = rightBarX, isLeftSide = false)
    }
}

/**
 * Quyển sách bìa cứng 3D chân thực dành riêng cho chế độ Thẻ bài:
 * - Tỉ lệ dọc chuẩn sách in (2:3), hiển thị trọn vẹn ảnh bìa không cắt vuông.
 * - Có gáy cong nổi bên trái, khối trang giấy dày màu kem bên phải & cạnh đáy với các đường vân trang giấy,
 *   mép bìa sau nhô ra và đổ bóng chiều sâu mềm nổi khối 3D.
 */
@Composable
private fun CardDeck3DHardcoverBook(
    book: LibraryBook,
    coverW: Dp,
    coverH: Dp,
    rightThickness: Dp,
    bottomThickness: Dp,
    spineLight: Color,
    spineDark: Color,
    ink: Color,
    isDark: Boolean,
    shadeAlpha: Float,
    shadowIntensity: Float,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    isActiveSearchMatch: Boolean,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalW = coverW + rightThickness
    val totalH = coverH + bottomThickness

    Box(
        modifier = modifier
            .size(width = totalW, height = totalH)
            .drawBehind {
                val cw = coverW.toPx()
                val ch = coverH.toPx()
                val rw = rightThickness.toPx()
                val bh = bottomThickness.toPx()
                val bevelShiftX = rw * 0.72f
                val bevelShiftY = bh * 0.76f
                val backRim = 3.2.dp.toPx()

                // 1) Đổ bóng 3D chiều sâu mềm nhiều lớp ngay dưới & sau cuốn sách (giống cảm giác nổi khối trong ảnh mẫu)
                val baseShadowAlpha = (if (isDark) 0.52f else 0.24f) * shadowIntensity
                drawRoundRect(
                    color = Color.Black.copy(alpha = baseShadowAlpha * 0.36f),
                    topLeft = Offset(-6.dp.toPx(), 10.dp.toPx()),
                    size = Size(cw + rw + 12.dp.toPx(), ch + bh + 6.dp.toPx()),
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                )
                drawRoundRect(
                    color = Color.Black.copy(alpha = baseShadowAlpha * 0.62f),
                    topLeft = Offset(-2.dp.toPx(), 7.dp.toPx()),
                    size = Size(cw + rw + 5.dp.toPx(), ch + bh + 2.dp.toPx()),
                    cornerRadius = CornerRadius(13.dp.toPx(), 13.dp.toPx())
                )
                drawOval(
                    color = Color.Black.copy(alpha = baseShadowAlpha * 0.78f),
                    topLeft = Offset(cw * 0.04f, ch + bh - 3.dp.toPx()),
                    size = Size(cw + rw * 0.85f, 11.dp.toPx())
                )

                // 2) Tấm bìa cứng phía sau (nhô nhẹ ở cạnh phải & đáy tạo độ dày khối sách thật)
                val backCoverPath = Path().apply {
                    moveTo(bevelShiftX, bevelShiftY)
                    lineTo(cw + rw, bevelShiftY)
                    lineTo(cw + rw, ch + bh)
                    lineTo(bevelShiftX, ch + bh)
                    close()
                }
                drawPath(path = backCoverPath, color = spineDark)
                drawRoundRect(
                    color = spineDark,
                    topLeft = Offset(cw + rw - backRim, bevelShiftY),
                    size = Size(backRim, ch + bh - bevelShiftY),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = spineDark,
                    topLeft = Offset(bevelShiftX, ch + bh - backRim),
                    size = Size(cw + rw - bevelShiftX, backRim),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )

                // 3) Khối trang giấy 3D bên phải (màu giấy kem ngà + vân sọc từng lớp trang giấy)
                val rightPagesPath = Path().apply {
                    moveTo(cw - 1.dp.toPx(), 2.dp.toPx())
                    lineTo(cw + rw - backRim * 0.75f, bevelShiftY + 1.5.dp.toPx())
                    lineTo(cw + rw - backRim * 0.75f, ch + bh - backRim * 0.75f)
                    lineTo(cw - 1.dp.toPx(), ch - 1.dp.toPx())
                    close()
                }
                drawPath(
                    path = rightPagesPath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFFD5C6A8),
                            Color(0xFFFBF5E8),
                            Color(0xFFE7DBC2),
                            Color(0xFFCBB897)
                        ),
                        startX = cw - 1.dp.toPx(),
                        endX = cw + rw
                    )
                )
                val rightLines = 5
                for (i in 1..rightLines) {
                    val t = i / (rightLines + 1f)
                    val lx = (cw - 0.5.dp.toPx()) + (rw - backRim * 0.85f) * t
                    val topY = 2.5.dp.toPx() + bevelShiftY * t
                    val botY = (ch - 1.5.dp.toPx()) + (bh - backRim * 0.7f) * t
                    drawLine(
                        color = Color(0xFF8C7A60).copy(alpha = 0.42f),
                        start = Offset(lx, topY),
                        end = Offset(lx, botY),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                // 4) Khối trang giấy 3D cạnh đáy (lộ rõ độ dày cuốn sách khi nhìn chính diện)
                val bottomPagesPath = Path().apply {
                    moveTo(3.dp.toPx(), ch - 1.dp.toPx())
                    lineTo(cw - 0.5.dp.toPx(), ch - 1.dp.toPx())
                    lineTo(cw + rw - backRim * 0.75f, ch + bh - backRim * 0.75f)
                    lineTo(bevelShiftX + 2.dp.toPx(), ch + bh - backRim * 0.75f)
                    close()
                }
                drawPath(
                    path = bottomPagesPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFCAB898),
                            Color(0xFFF4ECDC),
                            Color(0xFFE2D4B8),
                            Color(0xFFC1AF8F)
                        ),
                        startY = ch - 1.dp.toPx(),
                        endY = ch + bh
                    )
                )
                val bottomLines = 4
                for (i in 1..bottomLines) {
                    val t = i / (bottomLines + 1f)
                    val ly = (ch - 0.5.dp.toPx()) + (bh - backRim * 0.8f) * t
                    val startX = 3.dp.toPx() + bevelShiftX * t
                    val endX = (cw - 0.5.dp.toPx()) + (rw - backRim * 0.8f) * t
                    drawLine(
                        color = Color(0xFF8C7A60).copy(alpha = 0.40f),
                        start = Offset(startX, ly),
                        end = Offset(endX, ly),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                // 5) Đường viền mực mảnh sắc nét bao ngoài khối 3D cho khớp phong cách Kệ sách 3D
                val outlinePath = Path().apply {
                    moveTo(cw, 2.dp.toPx())
                    lineTo(cw + rw, bevelShiftY)
                    lineTo(cw + rw, ch + bh)
                    lineTo(bevelShiftX, ch + bh)
                    lineTo(2.dp.toPx(), ch)
                }
                drawPath(
                    path = outlinePath,
                    color = ink.copy(alpha = 0.78f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.3.dp.toPx())
                )
            }
    ) {
        // 6) Bìa trước sắc nét (đặt lệch trên-trái để lộ trọn khối trang giấy 3D bên phải & dưới đáy)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(width = coverW, height = coverH)
        ) {
            Bookshelf3DCoverFace(
                title = book.title,
                coverPath = book.coverPath,
                fallbackTop = spineLight,
                fallbackBottom = spineDark,
                ink = ink,
                shadeAlpha = shadeAlpha,
                modifier = Modifier.fillMaxSize()
            )

            // Gáy cong nổi nhẹ bên mép trái & ánh bóng bìa cứng
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val spineW = 10.dp.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    spineDark.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = 0.24f),
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Transparent
                                ),
                                startX = 0f,
                                endX = spineW + 4.dp.toPx()
                            ),
                            topLeft = Offset.Zero,
                            size = Size(spineW + 4.dp.toPx(), size.height)
                        )
                    }
            )

            if (isActiveSearchMatch) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = 2.8.dp,
                            color = IosOrange,
                            shape = RoundedCornerShape(
                                topStart = 2.dp,
                                bottomStart = 2.dp,
                                topEnd = 8.dp,
                                bottomEnd = 8.dp
                            )
                        )
                )
            }

            if (isMultiSelectMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            } else if (book.readingStatus == BookReadingStatus.COMPLETED) {
                BookCompletedCheckBadge(
                    size = 22.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                )
            }
        }
    }
}

