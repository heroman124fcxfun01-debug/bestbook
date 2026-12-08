package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LibraryChapterMeta
import com.example.data.LibraryManager
import com.example.data.ReaderTranslationMode
import com.example.translation.ReaderTranslationStatus
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.NeoInkLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.Normalizer

data class ReaderSearchMatch(
    val chapterIndex: Int,
    val chapterTitle: String,
    val paragraphIndex: Int,
    val excerpt: String,
    val matchStart: Int,
    val matchEnd: Int
)

/**
 * Cửa sổ kính lỏng mở nhanh ngay dưới icon Dịch ở góc trên bên trái màn hình đọc sách.
 */
@Composable
fun ReaderQuickTranslatePopover(
    currentMode: ReaderTranslationMode,
    translationStatus: ReaderTranslationStatus,
    detectedSourceLanguageName: String?,
    isDarkReaderPaper: Boolean,
    onSelectMode: (ReaderTranslationMode) -> Unit,
    onRetryTranslation: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(16.dp)
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 340.dp)
            .padding(end = 4.dp, bottom = 4.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp,
                shadowColor = hardShadow
            )
            .clip(cardShape)
            .background(cardBg)
            .border(1.5.dp, inkBorder, cardShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("reader_top_translate_popover")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (currentMode.isActive) IosBlue else trayBg)
                        .border(1.3.dp, inkBorder, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = "Dịch sách",
                        tint = if (currentMode.isActive) Color.White else IosBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "Dịch sách ngoại tuyến",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                NeoBrutalistPressBox(
                    onClick = onClose,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.4.dp,
                    borderWidth = 1.3.dp,
                    containerColor = trayBg,
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("reader_top_translate_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng cửa sổ dịch",
                        tint = primaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ReaderTranslationMode.entries.forEach { mode ->
                    val isSelected = currentMode == mode
                    LiquidSquishOptionRow(
                        label = mode.label,
                        selected = isSelected,
                        isDarkSurface = isDarkReaderPaper,
                        primaryInk = primaryInk,
                        testTag = "reader_top_translate_mode_${mode.storageKey}",
                        onClick = { onSelectMode(mode) }
                    )
                }
            }

            val statusText = when (translationStatus) {
                is ReaderTranslationStatus.DetectingLanguage -> "Đang nhận diện ngôn ngữ gốc…"
                is ReaderTranslationStatus.DownloadingModel ->
                    "Đang tải gói dịch (${translationStatus.sourceLanguageName})…"
                is ReaderTranslationStatus.Translating ->
                    "Đang dịch ${translationStatus.sourceLanguageName} → Tiếng Việt…"
                is ReaderTranslationStatus.Ready ->
                    "Đang dịch ngoại tuyến • ${translationStatus.sourceLanguageName} → Tiếng Việt"
                is ReaderTranslationStatus.AlreadyVietnamese ->
                    "Sách hiện tại đã là Tiếng Việt"
                is ReaderTranslationStatus.Error -> translationStatus.message
                is ReaderTranslationStatus.Idle -> {
                    if (currentMode.isActive && !detectedSourceLanguageName.isNullOrBlank()) {
                        "Dịch ngoại tuyến • $detectedSourceLanguageName → Tiếng Việt"
                    } else {
                        "Tự động nhận diện ngôn ngữ và dịch ngay trên máy"
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(trayBg)
                    .border(1.1.dp, inkBorder.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = statusText,
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp,
                    color = if (translationStatus is ReaderTranslationStatus.Error) IosOrange else secondaryInk,
                    softWrap = true,
                    modifier = Modifier.weight(1f)
                )
                if (translationStatus is ReaderTranslationStatus.Error) {
                    NeoBrutalistPressBox(
                        onClick = onRetryTranslation,
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.4.dp,
                        borderWidth = 1.3.dp,
                        containerColor = IosOrange,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("reader_top_translate_retry")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Thử dịch lại",
                            tint = NeoInkLight,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Cửa sổ kính lỏng Tìm kiếm nội dung trong chương hiện tại hoặc toàn bộ sách
 * mở ngay dưới icon Tìm kiếm ở góc trên bên phải màn hình đọc sách.
 */
@Composable
fun ReaderInBookSearchOverlay(
    bookId: String?,
    currentChapterIndex: Int,
    currentChapterTitle: String,
    currentParagraphs: List<String>,
    toc: List<LibraryChapterMeta>,
    isDarkReaderPaper: Boolean,
    onJumpToMatch: (chapterIndex: Int, paragraphIndex: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var searchWholeBook by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<ReaderSearchMatch>>(emptyList()) }

    LaunchedEffect(query, searchWholeBook, bookId, currentChapterIndex, currentParagraphs, toc) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            matches = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(170)

        val found = withContext(Dispatchers.IO) {
            val results = ArrayList<ReaderSearchMatch>(40)
            val maxResults = 100
            val normalizedQuery = normalizeVietnameseSearch(trimmed)
            if (normalizedQuery.isEmpty()) return@withContext emptyList<ReaderSearchMatch>()

            if (!searchWholeBook || bookId.isNullOrBlank() || toc.isEmpty()) {
                val fallbackTitle = currentChapterTitle.ifBlank { "Chương ${currentChapterIndex + 1}" }
                searchParagraphList(
                    chapterIndex = currentChapterIndex,
                    chapterTitle = fallbackTitle,
                    paragraphs = currentParagraphs,
                    normalizedQuery = normalizedQuery,
                    out = results,
                    limit = maxResults
                )
            } else {
                val manager = LibraryManager(context)
                for (chapterMeta in toc) {
                    ensureActive()
                    if (results.size >= maxResults) break
                    val paragraphs = if (chapterMeta.index == currentChapterIndex) {
                        currentParagraphs
                    } else {
                        runCatching {
                            manager.loadChapterContent(bookId, chapterMeta).paragraphs
                        }.getOrDefault(emptyList())
                    }
                    searchParagraphList(
                        chapterIndex = chapterMeta.index,
                        chapterTitle = chapterMeta.title.ifBlank { "Chương ${chapterMeta.index + 1}" },
                        paragraphs = paragraphs,
                        normalizedQuery = normalizedQuery,
                        out = results,
                        limit = maxResults
                    )
                }
            }
            results
        }
        matches = found
        isSearching = false
    }

    val cardShape = RoundedCornerShape(16.dp)
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .padding(end = 4.dp, bottom = 4.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp,
                shadowColor = hardShadow
            )
            .clip(cardShape)
            .background(cardBg)
            .border(1.5.dp, inkBorder, cardShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("reader_in_book_search_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Search Input Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(trayBg)
                        .border(
                            width = 1.4.dp,
                            color = inkBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Tìm kiếm trong sách",
                        tint = IosBlue,
                        modifier = Modifier.size(17.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Tìm từ khóa trong sách…",
                                fontSize = 12.5.sp,
                                color = secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = primaryInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            cursorBrush = SolidColor(IosBlue),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reader_search_input")
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(cardBg)
                                .border(1.dp, inkBorder.copy(alpha = 0.65f), CircleShape)
                                .clickable { query = "" }
                                .testTag("reader_search_clear_input"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Xóa từ khóa",
                                tint = primaryInk,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                NeoBrutalistPressBox(
                    onClick = onClose,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.4.dp,
                    borderWidth = 1.4.dp,
                    containerColor = trayBg,
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("reader_search_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng tìm kiếm",
                        tint = primaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Scope Selector Pills: Chương này | Toàn bộ sách (Neo-Brutalist 3D style matching "+" sheet)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidSquishScopePill(
                    label = "Chương này",
                    selected = !searchWholeBook,
                    isDarkSurface = isDarkReaderPaper,
                    primaryInk = primaryInk,
                    testTag = "reader_search_scope_chapter",
                    onClick = { searchWholeBook = false },
                    modifier = Modifier.weight(1f)
                )
                LiquidSquishScopePill(
                    label = "Toàn bộ sách",
                    selected = searchWholeBook,
                    isDarkSurface = isDarkReaderPaper,
                    primaryInk = primaryInk,
                    testTag = "reader_search_scope_book",
                    onClick = { searchWholeBook = true },
                    modifier = Modifier.weight(1f)
                )
            }

            // Status / Results Count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val statusLabel = when {
                    query.trim().length < 2 -> "Nhập ít nhất 2 ký tự để bắt đầu tìm"
                    isSearching -> if (searchWholeBook) "Đang tìm trên toàn bộ ${toc.size} chương…" else "Đang tìm trong chương hiện tại…"
                    matches.isEmpty() -> "Không tìm thấy kết quả phù hợp"
                    matches.size >= 100 -> "Hiển thị 100 kết quả đầu tiên"
                    else -> "Tìm thấy ${matches.size} vị trí khớp"
                }
                Text(
                    text = statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = secondaryInk,
                    softWrap = true,
                    modifier = Modifier.weight(1f)
                )
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = IosBlue
                    )
                }
            }

            if (matches.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outline
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 268.dp)
                        .testTag("reader_search_results_list"),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(
                        items = matches,
                        key = { idx, item -> "${item.chapterIndex}_${item.paragraphIndex}_$idx" }
                    ) { idx, item ->
                        val itemShape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(itemShape)
                                .background(trayBg)
                                .border(
                                    width = 1.2.dp,
                                    color = inkBorder.copy(alpha = 0.72f),
                                    shape = itemShape
                                )
                                .clickable {
                                    focusManager.clearFocus()
                                    onJumpToMatch(item.chapterIndex, item.paragraphIndex)
                                }
                                .padding(horizontal = 11.dp, vertical = 9.dp)
                                .testTag("reader_search_result_$idx"),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.chapterTitle,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IosBlue,
                                    maxLines = 1,
                                    softWrap = true,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Đoạn ${item.paragraphIndex + 1}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryInk,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = buildHighlightedExcerpt(
                                    excerpt = item.excerpt,
                                    start = item.matchStart,
                                    end = item.matchEnd,
                                    highlightBg = IosOrange.copy(alpha = 0.32f),
                                    highlightColor = primaryInk
                                ),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = primaryInk,
                                maxLines = 3,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidSquishOptionRow(
    label: String,
    selected: Boolean,
    isDarkSurface: Boolean,
    primaryInk: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 11.dp,
        shadowOffset = 2.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.7.dp else 1.3.dp,
        containerColor = if (selected) IosBlue else trayBg,
        borderColor = inkBorder,
        shadowColor = hardShadow,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) Color.White else primaryInk,
                maxLines = 1,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Đang chọn",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun LiquidSquishScopePill(
    label: String,
    selected: Boolean,
    isDarkSurface: Boolean,
    primaryInk: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    NeoBrutalistPressBox(
        onClick = onClick,
        isPill = true,
        shadowOffset = 2.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.6.dp else 1.3.dp,
        containerColor = if (selected) IosBlue else trayBg,
        borderColor = inkBorder,
        shadowColor = hardShadow,
        modifier = modifier
            .height(36.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) Color.White else primaryInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun normalizeVietnameseSearch(text: String): String {
    if (text.isEmpty()) return ""
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    val sb = StringBuilder(decomposed.length)
    for (ch in decomposed) {
        if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
        sb.append(
            when (ch) {
                'đ', 'Đ' -> 'd'
                else -> ch.lowercaseChar()
            }
        )
    }
    return sb.toString()
}

private fun searchParagraphList(
    chapterIndex: Int,
    chapterTitle: String,
    paragraphs: List<String>,
    normalizedQuery: String,
    out: MutableList<ReaderSearchMatch>,
    limit: Int
) {
    for (paraIdx in paragraphs.indices) {
        if (out.size >= limit) return
        val raw = paragraphs[paraIdx]
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("[[")) continue

        // Build normalized string alongside index map back to original characters
        val normSb = StringBuilder(trimmed.length)
        val origIdxMap = IntArray(trimmed.length * 2)
        var normLen = 0
        for (i in trimmed.indices) {
            val decomposed = Normalizer.normalize(trimmed[i].toString(), Normalizer.Form.NFD)
            for (ch in decomposed) {
                if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
                val mapped = when (ch) {
                    'đ', 'Đ' -> 'd'
                    else -> ch.lowercaseChar()
                }
                if (normLen < origIdxMap.size) {
                    origIdxMap[normLen] = i
                }
                normSb.append(mapped)
                normLen++
            }
        }
        val normalizedPara = normSb.toString()
        val foundAt = normalizedPara.indexOf(normalizedQuery)
        if (foundAt >= 0) {
            val origStart = origIdxMap[foundAt.coerceIn(0, (normLen - 1).coerceAtLeast(0))]
            val normEndIdx = (foundAt + normalizedQuery.length - 1).coerceIn(0, (normLen - 1).coerceAtLeast(0))
            val origEnd = (origIdxMap[normEndIdx] + 1).coerceIn(origStart, trimmed.length)

            val snippetStart = (origStart - 40).coerceAtLeast(0)
            val snippetEnd = (origEnd + 70).coerceAtMost(trimmed.length)
            val prefix = if (snippetStart > 0) "…" else ""
            val suffix = if (snippetEnd < trimmed.length) "…" else ""
            val excerpt = prefix + trimmed.substring(snippetStart, snippetEnd) + suffix
            val hlStart = prefix.length + (origStart - snippetStart)
            val hlEnd = (prefix.length + (origEnd - snippetStart)).coerceAtMost(excerpt.length)

            out.add(
                ReaderSearchMatch(
                    chapterIndex = chapterIndex,
                    chapterTitle = chapterTitle,
                    paragraphIndex = paraIdx,
                    excerpt = excerpt,
                    matchStart = hlStart.coerceAtLeast(0),
                    matchEnd = hlEnd.coerceAtLeast(hlStart)
                )
            )
        }
    }
}

private fun buildHighlightedExcerpt(
    excerpt: String,
    start: Int,
    end: Int,
    highlightBg: Color,
    highlightColor: Color
): AnnotatedString = buildAnnotatedString {
    val safeStart = start.coerceIn(0, excerpt.length)
    val safeEnd = end.coerceIn(safeStart, excerpt.length)
    append(excerpt.substring(0, safeStart))
    withStyle(
        SpanStyle(
            background = highlightBg,
            color = highlightColor,
            fontWeight = FontWeight.ExtraBold
        )
    ) {
        append(excerpt.substring(safeStart, safeEnd))
    }
    append(excerpt.substring(safeEnd))
}
