package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Dedicated minimalist Image Reader for Comics (`.cbz`, `.cbr`).
 * - Supports horizontal page flip (`HorizontalPager`) and vertical scroll (`LazyColumn`)
 * - Supports pinch-to-zoom (1x–5x), pan while zoomed, and double-tap zoom (1x <-> 2.5x)
 * - Intentionally omits ALL TTS / audio reading buttons and controls.
 */
@Composable
fun ComicImageReaderView(
    bookTitle: String,
    pagePaths: List<String>,
    initialPageIndex: Int,
    onPageChanged: (Int) -> Unit,
    onBackClick: (Int) -> Unit
) {
    val totalPages = pagePaths.size.coerceAtLeast(1)
    val safeInitial = initialPageIndex.coerceIn(0, (pagePaths.size - 1).coerceAtLeast(0))

    var isVerticalScroll by remember { mutableStateOf(false) }
    var showChrome by remember { mutableStateOf(true) }
    var currentPageIndex by remember(pagePaths) { mutableIntStateOf(safeInitial) }
    var activePageZoomScale by remember { mutableFloatStateOf(1f) }
    var zoomModalPageIndex by remember { mutableStateOf<Int?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { pagePaths.size.coerceAtLeast(1) })
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)

    BackHandler {
        if (zoomModalPageIndex != null) {
            zoomModalPageIndex = null
        } else {
            onBackClick(currentPageIndex)
        }
    }

    LaunchedEffect(pagerState, isVerticalScroll) {
        if (!isVerticalScroll) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { page ->
                    currentPageIndex = page
                    activePageZoomScale = 1f
                    onPageChanged(page)
                }
        }
    }

    LaunchedEffect(listState, isVerticalScroll) {
        if (isVerticalScroll) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx ->
                    val safe = idx.coerceIn(0, (pagePaths.size - 1).coerceAtLeast(0))
                    currentPageIndex = safe
                    onPageChanged(safe)
                }
        }
    }

    fun jumpToPage(target: Int) {
        val safe = target.coerceIn(0, (pagePaths.size - 1).coerceAtLeast(0))
        currentPageIndex = safe
        onPageChanged(safe)
        coroutineScope.launch {
            if (isVerticalScroll) {
                listState.scrollToItem(safe)
            } else {
                pagerState.scrollToPage(safe)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101114))
            .testTag("comic_image_reader_root")
    ) {
        if (pagePaths.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Không có trang ảnh để hiển thị.",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else if (!isVerticalScroll) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = activePageZoomScale <= 1.02f,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                val path = pagePaths.getOrNull(pageIdx)
                val bitmap by rememberDecodedComicBitmap(path)
                ZoomablePageSurface(
                    bitmap = bitmap,
                    contentDescription = "Trang truyện ${pageIdx + 1}",
                    onSingleTap = { showChrome = !showChrome },
                    onZoomScaleChanged = { scale ->
                        if (pageIdx == pagerState.currentPage) {
                            activePageZoomScale = scale
                        }
                    }
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 80.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(pagePaths, key = { idx, path -> "$idx:$path" }) { idx, path ->
                    val bitmap by rememberDecodedComicBitmap(path)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(idx) {
                                detectTapGestures(
                                    onTap = { showChrome = !showChrome },
                                    onDoubleTap = { zoomModalPageIndex = idx }
                                )
                            }
                            .background(Color(0xFF181A1F)),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = bitmap
                        if (bmp != null) {
                            val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                .coerceIn(0.25f, 3.0f)
                            Image(
                                bitmap = bmp,
                                contentDescription = "Trang truyện ${idx + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White.copy(alpha = 0.7f),
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auto-hiding top chrome (NO TTS controls!)
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            VisualReaderTopBar(
                title = bookTitle,
                badgeLabel = "Trang ${currentPageIndex + 1}/$totalPages",
                isVerticalScroll = isVerticalScroll,
                onBackClick = { onBackClick(currentPageIndex) },
                onToggleScrollMode = {
                    val nextVertical = !isVerticalScroll
                    isVerticalScroll = nextVertical
                    activePageZoomScale = 1f
                    coroutineScope.launch {
                        if (nextVertical) {
                            listState.scrollToItem(currentPageIndex)
                        } else {
                            pagerState.scrollToPage(currentPageIndex)
                        }
                    }
                },
                onOpenZoomCurrent = { zoomModalPageIndex = currentPageIndex },
                backTestTag = "comic_reader_back_button",
                modeTestTag = "comic_reader_mode_toggle"
            )
        }

        // Auto-hiding bottom scrubber
        AnimatedVisibility(
            visible = showChrome && pagePaths.size > 1,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            VisualReaderBottomScrubber(
                currentPageIndex = currentPageIndex,
                totalPages = totalPages,
                onSelectPage = ::jumpToPage
            )
        }

        // Fullscreen pinch-zoom dialog for vertical scroll double-tap or Zoom icon
        val modalIdx = zoomModalPageIndex
        if (modalIdx != null && modalIdx in pagePaths.indices) {
            val modalBmp by rememberDecodedComicBitmap(pagePaths[modalIdx], highRes = true)
            FullscreenPageZoomDialog(
                title = "Trang ${modalIdx + 1}/$totalPages",
                bitmap = modalBmp,
                onDismiss = { zoomModalPageIndex = null }
            )
        }
    }
}

/**
 * Dedicated Native PDF Reader preserving original PDF page layout, fonts, vector charts & tables
 * via Android's built-in `PdfRenderer` with LRU bitmap caching, vertical/horizontal toggle, and zoom.
 */
@Composable
fun NativePdfReaderView(
    bookTitle: String,
    pdfFilePath: String,
    initialPageIndex: Int,
    onPageChanged: (Int) -> Unit,
    onBackClick: (Int) -> Unit
) {
    val pdfHolder = remember(pdfFilePath) {
        NativePdfDocumentHolder.open(File(pdfFilePath))
    }
    DisposableEffect(pdfHolder) {
        onDispose { pdfHolder?.close() }
    }

    val totalPages = (pdfHolder?.pageCount ?: 0).coerceAtLeast(1)
    val safeInitial = initialPageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))

    var isVerticalScroll by remember { mutableStateOf(true) }
    var showChrome by remember { mutableStateOf(true) }
    var currentPageIndex by remember(pdfFilePath) { mutableIntStateOf(safeInitial) }
    var activePageZoomScale by remember { mutableFloatStateOf(1f) }
    var zoomModalPageIndex by remember { mutableStateOf<Int?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { totalPages })
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)

    BackHandler {
        if (zoomModalPageIndex != null) {
            zoomModalPageIndex = null
        } else {
            onBackClick(currentPageIndex)
        }
    }

    LaunchedEffect(pagerState, isVerticalScroll) {
        if (!isVerticalScroll) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { page ->
                    currentPageIndex = page
                    activePageZoomScale = 1f
                    onPageChanged(page)
                }
        }
    }

    LaunchedEffect(listState, isVerticalScroll) {
        if (isVerticalScroll) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx ->
                    val safe = idx.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
                    currentPageIndex = safe
                    onPageChanged(safe)
                }
        }
    }

    fun jumpToPage(target: Int) {
        val safe = target.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        currentPageIndex = safe
        onPageChanged(safe)
        coroutineScope.launch {
            if (isVerticalScroll) {
                listState.scrollToItem(safe)
            } else {
                pagerState.scrollToPage(safe)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1F2126))
            .testTag("native_pdf_reader_root")
    ) {
        if (pdfHolder == null || pdfHolder.pageCount <= 0) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Không thể mở tệp PDF gốc.",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else if (!isVerticalScroll) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = activePageZoomScale <= 1.02f,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                val bmp by rememberRenderedPdfPage(pdfHolder, pageIdx)
                ZoomablePageSurface(
                    bitmap = bmp,
                    contentDescription = "Trang PDF ${pageIdx + 1}",
                    onSingleTap = { showChrome = !showChrome },
                    onZoomScaleChanged = { scale ->
                        if (pageIdx == pagerState.currentPage) {
                            activePageZoomScale = scale
                        }
                    }
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 80.dp, bottom = 92.dp, start = 8.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(totalPages, key = { it }) { pageIdx ->
                    val bmp by rememberRenderedPdfPage(pdfHolder, pageIdx)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .pointerInput(pageIdx) {
                                detectTapGestures(
                                    onTap = { showChrome = !showChrome },
                                    onDoubleTap = { zoomModalPageIndex = pageIdx }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val rendered = bmp
                        if (rendered != null) {
                            val ratio = (rendered.width.toFloat() / rendered.height.coerceAtLeast(1).toFloat())
                                .coerceIn(0.4f, 2.2f)
                            Image(
                                bitmap = rendered,
                                contentDescription = "Trang PDF ${pageIdx + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(420.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = IosBlue,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            VisualReaderTopBar(
                title = bookTitle,
                badgeLabel = "PDF gốc · ${currentPageIndex + 1}/$totalPages",
                isVerticalScroll = isVerticalScroll,
                onBackClick = { onBackClick(currentPageIndex) },
                onToggleScrollMode = {
                    val nextVertical = !isVerticalScroll
                    isVerticalScroll = nextVertical
                    activePageZoomScale = 1f
                    coroutineScope.launch {
                        if (nextVertical) {
                            listState.scrollToItem(currentPageIndex)
                        } else {
                            pagerState.scrollToPage(currentPageIndex)
                        }
                    }
                },
                onOpenZoomCurrent = { zoomModalPageIndex = currentPageIndex },
                backTestTag = "native_pdf_back_button",
                modeTestTag = "native_pdf_mode_toggle"
            )
        }

        AnimatedVisibility(
            visible = showChrome && totalPages > 1,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            VisualReaderBottomScrubber(
                currentPageIndex = currentPageIndex,
                totalPages = totalPages,
                onSelectPage = ::jumpToPage
            )
        }

        val modalIdx = zoomModalPageIndex
        if (modalIdx != null && pdfHolder != null && modalIdx in 0 until totalPages) {
            val hiResBmp by rememberRenderedPdfPage(pdfHolder, modalIdx, highRes = true)
            FullscreenPageZoomDialog(
                title = "Trang ${modalIdx + 1}/$totalPages",
                bitmap = hiResBmp,
                onDismiss = { zoomModalPageIndex = null }
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Shared Chrome, Zoom Surface & Bitmap Loaders
// -----------------------------------------------------------------------------

@Composable
private fun VisualReaderTopBar(
    title: String,
    badgeLabel: String,
    isVerticalScroll: Boolean,
    onBackClick: () -> Unit,
    onToggleScrollMode: () -> Unit,
    onOpenZoomCurrent: () -> Unit,
    backTestTag: String,
    modeTestTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xE614161A))
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(backTestTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBackIosNew,
                contentDescription = "Quay lại thư viện",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = badgeLabel,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onOpenZoomCurrent,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ZoomIn,
                contentDescription = "Phóng to trang hiện tại",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(IosOrange.copy(alpha = 0.18f))
                .border(1.dp, IosOrange.copy(alpha = 0.75f), RoundedCornerShape(50))
                .clickable(onClick = onToggleScrollMode)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag(modeTestTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isVerticalScroll) Icons.Rounded.ViewAgenda else Icons.Rounded.AutoStories,
                contentDescription = "Đổi kiểu cuộn/lật trang",
                tint = IosOrange,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isVerticalScroll) "Cuộn dọc" else "Lật trang",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VisualReaderBottomScrubber(
    currentPageIndex: Int,
    totalPages: Int,
    onSelectPage: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xE614161A))
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = { onSelectPage((currentPageIndex - 1).coerceAtLeast(0)) },
            enabled = currentPageIndex > 0,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "Trang trước",
                tint = if (currentPageIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
            )
        }

        Slider(
            value = currentPageIndex.toFloat(),
            onValueChange = { value ->
                onSelectPage(value.roundToInt().coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
            },
            valueRange = 0f..(totalPages - 1).coerceAtLeast(1).toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = IosOrange,
                activeTrackColor = IosOrange,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            ),
            modifier = Modifier.weight(1f)
        )

        IconButton(
            onClick = { onSelectPage((currentPageIndex + 1).coerceAtMost(totalPages - 1)) },
            enabled = currentPageIndex < totalPages - 1,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Trang sau",
                tint = if (currentPageIndex < totalPages - 1) Color.White else Color.White.copy(alpha = 0.3f)
            )
        }
    }
}

@Composable
private fun ZoomablePageSurface(
    bitmap: ImageBitmap?,
    contentDescription: String,
    onSingleTap: () -> Unit,
    onZoomScaleChanged: (Float) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.15f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                        onZoomScaleChanged(scale)
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            val maxX = ((boxSize.width * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                            val maxY = ((boxSize.height * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                            val newOffset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            }
                            scale = newScale
                            offset = newOffset
                            onZoomScaleChanged(newScale)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        } else {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.75f),
                strokeWidth = 2.6.dp,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
private fun FullscreenPageZoomDialog(
    title: String,
    bitmap: ImageBitmap?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            ZoomablePageSurface(
                bitmap = bitmap,
                contentDescription = title,
                onSingleTap = {},
                onZoomScaleChanged = {}
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$title · Chụm 2 ngón hoặc chạm đúp để thu phóng",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng phóng to",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberDecodedComicBitmap(
    filePath: String?,
    highRes: Boolean = false
): androidx.compose.runtime.State<ImageBitmap?> {
    val state = remember(filePath, highRes) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(filePath, highRes) {
        if (filePath.isNullOrBlank()) {
            state.value = null
            return@LaunchedEffect
        }
        val maxDim = if (highRes) 2400 else 1600
        val decoded = withContext(Dispatchers.IO) {
            ComicPageBitmapCache.getOrDecode(filePath, maxDim)
        }
        state.value = decoded?.asImageBitmap()
    }
    return state
}

private object ComicPageBitmapCache {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) { // 24 MB cap
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun getOrDecode(filePath: String, maxDim: Int): Bitmap? {
        val key = "$filePath@$maxDim"
        cache.get(key)?.let { if (!it.isRecycled) return it }
        val file = File(filePath)
        if (!file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(filePath, opts)?.also { bmp ->
                cache.put(key, bmp)
            }
        }.getOrNull()
    }
}

private class NativePdfDocumentHolder private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    val pageCount: Int = renderer.pageCount
    private val renderMutex = Mutex()
    private val pageCache = object : LruCache<String, Bitmap>(24 * 1024) { // 24 MB cap
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    @Volatile
    private var closed = false

    suspend fun renderPage(pageIndex: Int, highRes: Boolean = false): Bitmap? {
        if (closed || pageIndex !in 0 until pageCount) return null
        val targetWidth = if (highRes) 2048 else 1320
        val cacheKey = "$pageIndex@$targetWidth"
        pageCache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        return renderMutex.withLock {
            if (closed) return@withLock null
            pageCache.get(cacheKey)?.let { if (!it.isRecycled) return@withLock it }
            runCatching {
                renderer.openPage(pageIndex).use { page ->
                    val w = page.width.coerceAtLeast(1)
                    val h = page.height.coerceAtLeast(1)
                    val scale = (targetWidth.toFloat() / w.toFloat()).coerceIn(0.5f, 3.0f)
                    val outW = (w * scale).roundToInt().coerceIn(320, 2200)
                    val outH = (h * scale).roundToInt().coerceIn(320, 3200)
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageCache.put(cacheKey, bmp)
                    bmp
                }
            }.getOrNull()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        pageCache.evictAll()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        fun open(file: File): NativePdfDocumentHolder? {
            if (!file.isFile || file.length() <= 0L) return null
            return runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                NativePdfDocumentHolder(pfd, renderer)
            }.getOrNull()
        }
    }
}

@Composable
private fun rememberRenderedPdfPage(
    holder: NativePdfDocumentHolder,
    pageIndex: Int,
    highRes: Boolean = false
): androidx.compose.runtime.State<ImageBitmap?> {
    val state = remember(holder, pageIndex, highRes) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(holder, pageIndex, highRes) {
        val bmp = withContext(Dispatchers.IO) {
            holder.renderPage(pageIndex, highRes)
        }
        state.value = bmp?.asImageBitmap()
    }
    return state
}
