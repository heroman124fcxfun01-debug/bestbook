package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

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
    BOOKSHELF_3D("bookshelf_3d", "Kệ sách 3D", Icons.Rounded.ViewCarousel);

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
fun <T> LibraryPillDropdownSelector(
    selectedLabel: String,
    options: List<T>,
    selectedOption: T,
    optionLabel: (T) -> String,
    onSelectOption: (T) -> Unit,
    leadingIcon: ImageVector,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    optionIcon: ((T) -> ImageVector)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val filterInk = neoInkBorderColor()
    val filterShadow = neoHardShadowColor()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "${testTagPrefix}_chevron_rotation"
    )

    Box(modifier = modifier.fillMaxWidth()) {
        NeoBrutalistPressBox(
            onClick = { expanded = true },
            isPill = true,
            shadowOffset = 2.5.dp,
            pressDepth = 1.6.dp,
            borderWidth = 1.5.dp,
            containerColor = neoPaperSurfaceColor(),
            borderColor = filterInk,
            shadowColor = filterShadow,
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("${testTagPrefix}_pill_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(IosOrange.copy(alpha = 0.22f))
                            .border(1.2.dp, filterInk, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = selectedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.2.dp, filterInk, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Mở danh sách chọn",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }
            }
        }

        Neo3DDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = neoPaperSurfaceColor(),
            modifier = Modifier.widthIn(min = 230.dp)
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
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Text(
                                    text = optionLabel(opt),
                                    fontSize = 13.sp,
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
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(IosOrange)
                                        .border(1.2.dp, filterInk, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Đang chọn",
                                        tint = NeoInkLight,
                                        modifier = Modifier.size(13.dp)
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
    onDeleteBook: (String) -> Unit
) {
    LazyVerticalGrid(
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
            var menuExpanded by remember { mutableStateOf(false) }
            var capturedOrigin by remember { mutableStateOf(TransformOrigin.Center) }
            val progressPercent = remember(book.lastChapterIndex, book.chapterCount, book.lastOpenedAtMillis) {
                computeBookProgressPercent(book)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                                    .padding(top = 4.dp, end = 6.dp)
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
    onDeleteBook: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    LazyVerticalGrid(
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
                shadowOffset = 3.dp,
                pressDepth = 1.8.dp,
                borderWidth = 1.5.dp,
                containerColor = neoPaperSurfaceColor(),
                borderColor = ink,
                shadowColor = hardShadow,
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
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
                                        .padding(top = 5.dp, end = 7.dp)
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
 * - Centered book faces forward at 3x the list cover size (150dp x 216dp, scaled adaptively).
 * - Framed behind by a slightly larger square bookshelf cubby recess (~248dp x 248dp) with warm
 *   wood/archival shelf plank and inner depth shadows.
 * - Swiping horizontally smoothly rotates outgoing books in 3D around the Y axis so they tuck
 *   vertically into the bookshelf showing a realistic 3D book spine, while the incoming book
 *   smoothly glides out to face forward.
 */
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
    onDeleteBook: (String) -> Unit
) {
    if (books.isEmpty()) return

    val isDark = LocalIsDarkTheme.current
    val ink = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { books.size })
    val activeIndex = pagerState.currentPage.coerceIn(0, books.lastIndex)
    val activeBook = books[activeIndex]
    var activeMenuExpanded by remember { mutableStateOf(false) }
    var activeBookOrigin by remember { mutableStateOf(TransformOrigin.Center) }

    // Shelf color palette adapting to Light / Dark theme
    val shelfOuterWood = if (isDark) Color(0xFF3A2D24) else Color(0xFFD5B48C)
    val shelfInnerBackTop = if (isDark) Color(0xFF1A1410) else Color(0xFFE7D8C3)
    val shelfInnerBackBottom = if (isDark) Color(0xFF282019) else Color(0xFFF4ECDF)
    val shelfPlankTop = if (isDark) Color(0xFF4C3B2E) else Color(0xFFCFA779)
    val shelfPlankFront = if (isDark) Color(0xFF33261D) else Color(0xFFB58958)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 112.dp)
            .testTag("library_bookshelf_3d_view"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            // Exact 3x of list cover (50dp x 72dp -> 150dp x 216dp), adaptively capped on narrow viewports
            val coverW: Dp = (150.dp).coerceAtMost((maxWidth * 0.48f).coerceAtLeast(126.dp))
            val coverH: Dp = coverW * (72f / 50f) // 216dp when coverW = 150dp
            // Square bookshelf cubby slightly larger than the 150dp x 216dp cover
            val shelfSquareSize: Dp = (coverH + 34.dp).coerceAtMost(maxWidth - 28.dp)
            val horizontalPad = ((maxWidth - coverW) / 2f).coerceAtLeast(24.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(shelfSquareSize + 24.dp),
                contentAlignment = Alignment.Center
            ) {
                // 1) Square Bookshelf Cubby Frame centered behind the active book
                val shelfShape = RoundedCornerShape(20.dp)
                val innerShelfShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .size(shelfSquareSize)
                        .padding(end = 4.dp, bottom = 4.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 20.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp,
                            shadowColor = hardShadow
                        )
                        .clip(shelfShape)
                        .background(shelfOuterWood)
                        .border(2.dp, ink, shelfShape)
                        .padding(10.dp)
                ) {
                    // Recessed wooden cubby interior + bottom wooden shelf ledge
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(innerShelfShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(shelfInnerBackTop, shelfInnerBackBottom)
                                )
                            )
                            .border(1.2.dp, ink.copy(alpha = 0.55f), innerShelfShape)
                            .drawBehind {
                                // Subtle inner top/side recessed shadow inside the square bookshelf box
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = if (isDark) 0.42f else 0.16f),
                                            Color.Transparent
                                        ),
                                        startY = 0f,
                                        endY = size.height * 0.22f
                                    )
                                )
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = if (isDark) 0.30f else 0.10f),
                                            Color.Transparent,
                                            Color.Transparent,
                                            Color.Black.copy(alpha = if (isDark) 0.30f else 0.10f)
                                        )
                                    )
                                )
                                // Warm horizontal bookshelf plank at the bottom of the square bay
                                val plankTopH = 10.dp.toPx()
                                val plankFaceH = 10.dp.toPx()
                                val plankY = size.height - plankTopH - plankFaceH
                                drawRect(
                                    color = shelfPlankTop,
                                    topLeft = Offset(0f, plankY),
                                    size = Size(size.width, plankTopH)
                                )
                                drawRect(
                                    color = shelfPlankFront,
                                    topLeft = Offset(0f, plankY + plankTopH),
                                    size = Size(size.width, plankFaceH)
                                )
                                drawLine(
                                    color = ink.copy(alpha = 0.4f),
                                    start = Offset(0f, plankY),
                                    end = Offset(size.width, plankY),
                                    strokeWidth = 1.2.dp.toPx()
                                )
                                // Soft contact shadow right on the shelf plank under the centered book
                                drawOval(
                                    color = Color.Black.copy(alpha = if (isDark) 0.48f else 0.20f),
                                    topLeft = Offset(size.width * 0.16f, plankY + 2.dp.toPx()),
                                    size = Size(size.width * 0.68f, 7.dp.toPx())
                                )
                            }
                    )
                }

                // 2) Horizontal 3D Swipe Pager with Real-Time Shelf Rotation Physics
                HorizontalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(coverW),
                    contentPadding = PaddingValues(horizontal = horizontalPad),
                    pageSpacing = (-28).dp,
                    beyondViewportPageCount = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(shelfSquareSize + 18.dp)
                        .testTag("library_bookshelf_3d_pager")
                ) { page ->
                    val book = books[page]
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val absOffset = abs(pageOffset).coerceIn(0f, 3f)
                    val clamped01 = absOffset.coerceIn(0f, 1f)

                    // Smoothly tuck off-center books sideways into the bookshelf like standing spines
                    val rotY = (pageOffset * 70f).coerceIn(-78f, 78f)
                    val scale = 1f - (clamped01 * 0.08f) - ((absOffset - 1f).coerceAtLeast(0f) * 0.03f)
                    val spineReveal = ((absOffset - 0.18f) / 0.82f).coerceIn(0f, 1f)
                    val coverPullPx = with(density) {
                        val pull1 = clamped01 * 18.dp.toPx()
                        val pullExtra = (absOffset - 1f).coerceAtLeast(0f) * 58.dp.toPx()
                        sign(pageOffset) * (pull1 + pullExtra)
                    }
                    val shelfDropPx = with(density) { (clamped01 * 4.dp.toPx()) }
                    val isSelected = book.id in selectedBookIds

                    // Deterministic spine color matching cover gradient aesthetic
                    val spineColor = remember(book.title) {
                        val palettes = listOf(
                            Color(0xFF2B56C5),
                            Color(0xFFB8543B),
                            Color(0xFF257157),
                            Color(0xFF5C43A4),
                            Color(0xFF3C4959),
                            Color(0xFF9C6644)
                        )
                        palettes[(book.title.hashCode().and(0x7fffffff)) % palettes.size]
                    }

                    Box(
                        modifier = Modifier
                            .width(coverW)
                            .height(shelfSquareSize + 12.dp)
                            .zIndex(20f - absOffset)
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
                        // 3D Rotated Book Cover + Attached Spine Edge
                        Box(
                            modifier = Modifier
                                .size(width = coverW, height = coverH)
                                .graphicsLayer {
                                    translationX = coverPullPx
                                    translationY = shelfDropPx - with(density) { 4.dp.toPx() }
                                    rotationY = rotY
                                    scaleX = scale.coerceAtLeast(0.82f)
                                    scaleY = scale.coerceAtLeast(0.84f)
                                    cameraDistance = 26f * density.density
                                    transformOrigin = TransformOrigin(0.5f, 0.52f)
                                    alpha = (1f - ((absOffset - 1.8f).coerceAtLeast(0f) * 0.45f)).coerceIn(0.25f, 1f)
                                }
                                .clickable {
                                    if (page == pagerState.currentPage) {
                                        if (isMultiSelectMode) onToggleSelect(book.id)
                                        else onOpenBook(book, activeBookOrigin)
                                    } else {
                                        scope.launch {
                                            pagerState.animateScrollToPage(
                                                page = page,
                                                animationSpec = spring(
                                                    dampingRatio = 0.85f,
                                                    stiffness = 320f
                                                )
                                            )
                                        }
                                    }
                                }
                                .testTag("library_bookshelf_3d_book_${book.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            LibraryBookCoverThumbnail(
                                title = book.title,
                                coverPath = book.coverPath,
                                width = coverW,
                                height = coverH,
                                cornerRadius = 11.dp
                            )

                            // Realistic lighting depth shading as book turns sideways into the shelf
                            if (clamped01 > 0.02f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(end = 2.dp, bottom = 2.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(Color.Black.copy(alpha = (clamped01 * 0.28f).coerceIn(0f, 0.34f)))
                                )
                            }

                            // Crisp hardcover book-spine rib accent visible as book stands vertically on shelf
                            if (spineReveal > 0.05f) {
                                val spineAlign = if (pageOffset >= 0f) Alignment.CenterEnd else Alignment.CenterStart
                                Box(
                                    modifier = Modifier
                                        .align(spineAlign)
                                        .width(24.dp)
                                        .fillMaxHeight()
                                        .padding(vertical = 2.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(
                                                    spineColor.copy(alpha = 0.96f * spineReveal),
                                                    spineColor.copy(alpha = 0.78f * spineReveal),
                                                    Color.Black.copy(alpha = 0.45f * spineReveal)
                                                )
                                            )
                                        )
                                        .border(
                                            1.dp,
                                            ink.copy(alpha = 0.65f * spineReveal),
                                            RoundedCornerShape(6.dp)
                                        )
                                        .drawBehind {
                                            // Gold/ivory archival book-spine horizontal bands
                                            val bandColor = Color(0xFFFFF4D9).copy(alpha = 0.42f * spineReveal)
                                            drawRoundRect(
                                                color = bandColor,
                                                topLeft = Offset(3.dp.toPx(), 18.dp.toPx()),
                                                size = Size(size.width - 6.dp.toPx(), 2.5.dp.toPx()),
                                                cornerRadius = CornerRadius(2f, 2f)
                                            )
                                            drawRoundRect(
                                                color = bandColor,
                                                topLeft = Offset(3.dp.toPx(), size.height - 22.dp.toPx()),
                                                size = Size(size.width - 6.dp.toPx(), 2.5.dp.toPx()),
                                                cornerRadius = CornerRadius(2f, 2f)
                                            )
                                        }
                                )
                            }

                            // Multi-select check indicator
                            if (isMultiSelectMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { onToggleSelect(book.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = LibraryCoralRed),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                )
                            }
                        }
                    }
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
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(104.dp)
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

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeoBrutalistPressBox(
                        onClick = {
                            if (isMultiSelectMode) onToggleSelect(book.id)
                            else onOpenBook(book, activeBookOrigin)
                        },
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.6.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosOrange,
                        borderColor = ink,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("library_bookshelf_open_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = NeoInkLight,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = if (isMultiSelectMode) {
                                    if (book.id in selectedBookIds) "Bỏ chọn" else "Chọn sách"
                                } else {
                                    "Đọc sách"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoInkLight
                            )
                        }
                    }

                    Box {
                        NeoBrutalistPressBox(
                            onClick = { activeMenuExpanded = true },
                            isPill = true,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.6.dp,
                            borderWidth = 1.5.dp,
                            containerColor = neoPaperSurfaceColor(),
                            borderColor = ink,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("library_bookshelf_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Tùy chọn sách",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        LibraryBookActionMenu(
                            book = book,
                            expanded = activeMenuExpanded,
                            deleteLabel = deleteLabel,
                            onDismiss = { activeMenuExpanded = false },
                            onReadClick = { onOpenBook(book, activeBookOrigin) },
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
        }
    }
}
