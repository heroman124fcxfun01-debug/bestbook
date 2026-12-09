package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.example.BuildConfig
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookCollection
import com.example.data.BookReadingStatus
import com.example.data.LibraryBook
import com.example.data.ReaderTranslationMode
import com.example.ui.LibraryBookActionState
import com.example.ui.LibraryImportFlowState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosDarkBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosGreenSoft
import com.example.ui.theme.IosHairline
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reusable minimalist Book Cover thumbnail with asynchronous off-UI-thread decoding
 * and clean gradient typography fallback when a book has no embedded cover artwork.
 */
/**
 * Bộ đệm ảnh bìa độ phân giải cao dùng chung giữa Danh sách, Lưới và Kệ sách 3D.
 * Giải mã ARGB_8888 không thu nhỏ (inScaled = false) kèm khóa theo lastModified để cập nhật ngay khi sửa bìa.
 */
internal object LibraryCoverBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(40) {}

    private fun buildCacheKey(coverPath: String?): String? {
        if (coverPath.isNullOrBlank()) return null
        val file = File(coverPath)
        if (!file.isFile) return null
        return "${file.absolutePath}|${file.lastModified()}|${file.length()}"
    }

    fun getCached(coverPath: String?): ImageBitmap? {
        val key = buildCacheKey(coverPath) ?: return null
        return cache.get(key)
    }

    suspend fun loadHighRes(coverPath: String?): ImageBitmap? {
        if (coverPath.isNullOrBlank()) return null
        val key = buildCacheKey(coverPath) ?: return null
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = File(coverPath)
                if (!file.isFile) return@runCatching null
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()?.also { loaded ->
                    cache.put(key, loaded)
                }
            }.getOrNull()
        }
    }
}

@Composable
fun LibraryBookCoverThumbnail(
    title: String,
    coverPath: String?,
    width: Dp = 50.dp,
    height: Dp = 72.dp,
    cornerRadius: Dp = 8.dp
) {
    var bitmap by remember(coverPath) {
        mutableStateOf(LibraryCoverBitmapCache.getCached(coverPath))
    }

    LaunchedEffect(coverPath) {
        bitmap = LibraryCoverBitmapCache.loadHighRes(coverPath)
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
                filterQuality = FilterQuality.High,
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

private data class BookFluxLegalSection(
    val id: String,
    val title: String,
    val content: String
)

private val BOOKFLUX_MERGED_LEGAL_SECTIONS = listOf(
    BookFluxLegalSection(
        id = "privacy_policy",
        title = "Chính sách quyền riêng tư (Privacy Policy)",
        content = "BookFlux vận hành 100% ngoại tuyến (Offline) ngay trên thiết bị của bạn. " +
            "Ứng dụng không thu thập, lưu trữ trên máy chủ hay chia sẻ bất kỳ dữ liệu cá nhân, " +
            "lịch sử đọc sách hoặc tệp tin nào cho bên thứ ba. Mọi tệp sách, từ điển sửa lỗi và " +
            "thiết lập cá nhân chỉ lưu cục bộ trong bộ nhớ máy."
    ),
    BookFluxLegalSection(
        id = "terms_of_use",
        title = "Điều khoản sử dụng (Terms of Use)",
        content = "BookFlux là công cụ hỗ trợ làm sạch định dạng, biên tập, đọc sách và chuyển văn bản " +
            "thành giọng nói (TTS) phục vụ mục đích cá nhân. Người dùng tự chịu trách nhiệm pháp lý " +
            "đối với nguồn gốc và quyền sở hữu các tệp sách tự nhập vào ứng dụng."
    ),
    BookFluxLegalSection(
        id = "dmca_copyright",
        title = "Tuyên bố bản quyền nội dung & Khiếu nại (DMCA)",
        content = "Mọi tệp tài liệu được xử lý trong BookFlux đều do người dùng chủ động nạp từ bộ nhớ " +
            "thiết bị cá nhân. Nếu có thắc mắc hoặc yêu cầu hỗ trợ liên quan đến bản quyền và kỹ thuật, " +
            "vui lòng liên hệ qua email: support@booktiflo.app."
    ),
    BookFluxLegalSection(
        id = "open_source_licenses",
        title = "Phần mềm & Thư viện mã nguồn mở",
        content = "• ONNX Runtime (Microsoft Corporation — MIT License): Engine chạy mô hình AI ngoại tuyến.\n" +
            "• VieNeu-TTS v3 Turbo (Phạm Nguyễn Ngọc Bảo / pnnbao97 — Apache 2.0): Tổng hợp giọng nói tiếng Việt 48 kHz Offline.\n" +
            "• Jetpack Compose & AndroidX (Google / AOSP — Apache 2.0): Khung giao diện & quản lý tệp Android.\n" +
            "• Google ML Kit On-Device Translation: Dịch thuật tại chỗ ngoại tuyến.\n" +
            "• Jsoup & Bộ phân tích EPUB/PDF cục bộ (MIT License)."
    )
)

@Composable
fun LibraryInfoStatsDialog(
    books: List<LibraryBook>,
    collectionsCount: Int,
    isDarkMode: Boolean = LocalIsDarkTheme.current,
    onToggleDarkMode: (Boolean) -> Unit = {},
    onOpenReaderSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accentBlue = if (isDark) IosDarkBlue else IosBlue
    val inkBorder = neoInkBorderColor()
    val epubCount = remember(books) { books.count { it.sourceType.equals("EPUB", ignoreCase = true) } }
    val pdfCount = remember(books) { books.count { it.sourceType.equals("PDF", ignoreCase = true) } }
    val totalChapters = remember(books) { books.sumOf { it.chapterCount } }
    var expandedLegalId by remember { mutableStateOf<String?>(null) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .neoHardOffsetShadow(cornerRadius = 999.dp, offsetX = 2.dp, offsetY = 2.dp, isCircle = true)
                        .clip(CircleShape)
                        .background(IosOrange)
                        .border(1.5.dp, inkBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PriorityHigh,
                        contentDescription = null,
                        tint = NeoInkLight,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hướng dẫn & Thông tin BookFlux",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Phiên bản ${BuildConfig.VERSION_NAME} · Ngoại tuyến 100%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Giao diện Sáng / Tối (chuyển từ Cài đặt CleanBook sang đây)
            val themeToggleShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
                    .clip(themeToggleShape)
                    .background(neoSecondaryPaperColor())
                    .border(1.5.dp, inkBorder, themeToggleShape)
                    .clickable { onToggleDarkMode(!isDarkMode) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("library_info_dark_mode_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(1.2.dp, inkBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isDarkMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            contentDescription = "Chế độ Sáng/Tối",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Giao diện Sáng/Tối",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isDarkMode) "Đang bật Chế độ Tối" else "Đang bật Chế độ Sáng",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidDropletSwitch(
                        checked = isDarkMode,
                        onCheckedChange = onToggleDarkMode,
                        accentColor = accentBlue,
                        modifier = Modifier.testTag("library_info_dark_mode_switch")
                    )
                }
            }

            // Scrollable 2-Section Merged Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ============================================================
                // MỤC 1: HƯỚNG DẪN THƯ VIỆN SÁCH
                // ============================================================
                val cardShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 3.dp, bottom = 3.dp)
                        .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
                        .clip(cardShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.5.dp, inkBorder, cardShape)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = null,
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "1. Hướng dẫn Thư viện sách",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = inkBorder.copy(alpha = 0.14f))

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

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 2.dp),
                            thickness = 1.dp,
                            color = inkBorder.copy(alpha = 0.14f)
                        )

                        LibraryGuideBullet("Nhập nhanh đa định dạng (EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR) bằng nút + góc trên phải.")
                        LibraryGuideBullet("Bấm menu 3 chấm (⋮) bên cạnh từng cuốn sách để Sửa tên/tác giả/thể loại & tạo bìa mới, Dịch trước toàn bộ sách (Song ngữ / Dịch đè), Làm sạch văn bản tại chỗ hoặc Xuất đúng định dạng gốc.")
                        LibraryGuideBullet("Hỗ trợ đọc cuộn dọc/lật trang 3D, nghe sách nói AI VieNeu v3 Turbo 48 kHz, sửa cách đọc & đánh dấu ghi chú đồng bộ.")
                    }
                }

                // ============================================================
                // MỤC 2: HƯỚNG DẪN BỘ LỌC LÀM SẠCH CLEANBOOK & THÔNG TIN PHÁP LÝ
                // ============================================================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 3.dp, bottom = 3.dp)
                        .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
                        .clip(cardShape)
                        .background(neoSecondaryPaperColor())
                        .border(1.5.dp, inkBorder, cardShape)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = IosOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "2. Hướng dẫn bộ lọc làm sạch CleanBook",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = inkBorder.copy(alpha = 0.14f))

                        LibraryGuideBullet("Lớp 1 — Cấu trúc âm tiết: Chuẩn hóa khoảng trắng, ghép mảnh vỡ thiếu nguyên âm (n ày → này), sửa trượt ranh giới 3 tiếng (khó co à → khóc òa) và tự chạy Thư viện thay thế / Ghi nhớ lỗi của riêng bạn.")
                        LibraryGuideBullet("Lớp 2 — Ngữ cảnh cả câu (Viterbi): Đánh giá ngữ nghĩa toàn câu bằng từ điển hơn 45.000 từ ghép tiếng Việt để nối chính xác lỗi tách chữ theo ngữ cảnh (thờ i gian → thời gian) mà vẫn bảo vệ tên riêng & từ ngoại ngữ.")
                        LibraryGuideBullet("Chỉnh sửa thủ công & Làm sạch hàng loạt: Chọn 1 tệp để rà soát từng lỗi trước khi lưu, hoặc chọn nhiều tệp để tự động dọn sạch hàng loạt.")

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 3.dp),
                            thickness = 1.dp,
                            color = inkBorder.copy(alpha = 0.14f)
                        )

                        Text(
                            text = "Pháp lý, Quyền riêng tư & Mã nguồn mở",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        BOOKFLUX_MERGED_LEGAL_SECTIONS.forEachIndexed { index, section ->
                            val isExpanded = expandedLegalId == section.id
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (isExpanded) 180f else 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "merged_legal_chevron_${section.id}"
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(neoPaperSurfaceColor())
                                    .border(1.2.dp, inkBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        expandedLegalId = if (isExpanded) null else section.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("merged_legal_section_${section.id}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = section.title,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = if (isExpanded) "Thu gọn" else "Mở rộng",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .rotate(chevronRotation)
                                    )
                                }
                                AnimatedVisibility(
                                    visible = isExpanded,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Text(
                                        text = section.content,
                                        fontSize = 11.sp,
                                        lineHeight = 15.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                            if (index < BOOKFLUX_MERGED_LEGAL_SECTIONS.lastIndex) {
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                        }
                    }
                }
            }

            IosPrimaryButton(
                text = "Đóng",
                height = 42.dp,
                onClick = onDismiss,
                modifier = Modifier.testTag("library_info_close_button")
            )
        }
    }
}

@Composable
private fun LibraryGuideBullet(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "•",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = IosOrange
        )
        Text(
            text = text,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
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
                Box(modifier = Modifier.weight(1f, fill = false).widthIn(min = 96.dp, max = 128.dp)) {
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
fun RenameCollectionDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Sửa tên bộ sưu tập",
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
                        text = "Nhập tên mới…",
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
                        .testTag("rename_collection_input")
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
                Box(modifier = Modifier.weight(1f, fill = false).widthIn(min = 96.dp, max = 128.dp)) {
                    IosPrimaryButton(
                        text = "Lưu",
                        height = 36.dp,
                        enabled = name.trim().isNotEmpty(),
                        onClick = { onConfirm(name.trim()) },
                        modifier = Modifier.testTag("confirm_rename_collection_button")
                    )
                }
            }
        }
    }
}

private val COLLECTION_CARD_COLOR_PRESETS: List<Pair<String, Long?>> = listOf(
    "Mặc định" to null,
    "Kem ấm" to 0xFFFFF4DC,
    "Hồng phấn" to 0xFFFFE4E6,
    "Xanh bạc hà" to 0xFFDDF5EB,
    "Xanh trời" to 0xFFDFEEFF,
    "Tím oải hương" to 0xFFEDE4FF,
    "Vàng bơ" to 0xFFFFF2C2,
    "Cam đào" to 0xFFFFE5D0,
    "Xanh ô liu" to 0xFFE6F0D8,
    "Xám khói" to 0xFFE5E7EB,
    "Xanh navy" to 0xFF23395B,
    "Đỏ rượu" to 0xFF6B2737,
    "Rừng thông" to 0xFF1F4E3D,
    "Than chì" to 0xFF2C2C30
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionColorPickerDialog(
    collectionName: String,
    currentColorArgb: Long?,
    onSelectColor: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val inkBorder = neoInkBorderColor()
    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Đổi màu \"$collectionName\"",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Chọn màu nền cho khung hiển thị bộ sưu tập:",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LiquidDropletSelectionContainer(
                selectedKey = currentColorArgb ?: -1L,
                accentColor = IosOrange,
                cornerRadius = 12.dp
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    COLLECTION_CARD_COLOR_PRESETS.forEach { (label, argb) ->
                        val isSelected = currentColorArgb == argb
                        val swatchColor = argb?.let { Color(it) } ?: neoPaperSurfaceColor()
                        val isDarkSwatch = argb != null && (
                            (((argb shr 16) and 0xFF) * 299 +
                                ((argb shr 8) and 0xFF) * 587 +
                                (argb and 0xFF) * 114) / 1000 < 140
                        )
                        Row(
                            modifier = Modifier
                                .liquidDropletOption(argb ?: -1L)
                                .clip(RoundedCornerShape(12.dp))
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 2.dp else 1.2.dp,
                                    color = if (isSelected) IosOrange else inkBorder.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectColor(argb) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("collection_color_${argb ?: "default"}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (isDarkSwatch) Color.White else NeoInkLight,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (isDarkSwatch) Color.White else if (argb != null) NeoInkLight else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    var isSearchExpanded by remember(collection.id) { mutableStateOf(false) }
    var searchQuery by remember(collection.id) { mutableStateOf("") }

    val filteredBooks = remember(allBooks, searchQuery) {
        val normalizedQuery = normalizeLibrarySearchText(searchQuery)
        if (normalizedQuery.isEmpty()) {
            allBooks
        } else {
            allBooks.filter { book ->
                normalizeLibrarySearchText(book.title).contains(normalizedQuery) ||
                    normalizeLibrarySearchText(book.author).contains(normalizedQuery)
            }
        }
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Thêm sách vào \"${collection.name}\"",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Ios3DCircleIconButton(
                    onClick = {
                        isSearchExpanded = !isSearchExpanded
                        if (!isSearchExpanded) {
                            searchQuery = ""
                        }
                    },
                    size = 32.dp,
                    highlighted = isSearchExpanded || searchQuery.isNotBlank(),
                    highlightBg = IosOrange,
                    modifier = Modifier.testTag("add_books_collection_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Tìm sách để thêm vào bộ sưu tập",
                        tint = if (isSearchExpanded || searchQuery.isNotBlank()) {
                            NeoInkLight
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isSearchExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(50))
                        .background(neoSecondaryPaperColor())
                        .border(1.3.dp, neoInkBorderColor().copy(alpha = 0.7f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Tìm tên sách hoặc tác giả...",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(IosBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_books_collection_search_input")
                        )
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
                                contentDescription = "Xóa từ khóa tìm kiếm",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            if (allBooks.isEmpty()) {
                Text(
                    text = "Chưa có sách nào trong thư viện để thêm.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (filteredBooks.isEmpty()) {
                Text(
                    text = "Không tìm thấy sách nào khớp với \"$searchQuery\".",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                ) {
                    itemsIndexed(filteredBooks, key = { _, b -> b.id }) { idx, book ->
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
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (idx < filteredBooks.lastIndex) {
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
                Box(modifier = Modifier.weight(1f, fill = false).widthIn(min = 96.dp, max = 128.dp)) {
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

private fun normalizeLibrarySearchText(raw: String): String {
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

@Composable
fun PickCollectionForBookDialog(
    titleLabel: String,
    existingBookIds: Set<String>,
    collections: List<BookCollection>,
    onSelectCollection: (BookCollection) -> Unit,
    onCreateNewClick: () -> Unit,
    onDismiss: () -> Unit,
    dialogTitle: String = "Thêm vào bộ sưu tập"
) {
    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = dialogTitle,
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
    existingCollections: List<BookCollection> = emptyList(),
    onConfirmCollectionImportName: (String) -> Unit = {},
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

        is LibraryImportFlowState.CollectionNamePrompt -> {
            var collectionName by remember(flowState) { mutableStateOf("") }
            val trimmed = collectionName.trim()
            val matchedExisting = remember(trimmed, existingCollections) {
                if (trimmed.isEmpty()) null
                else existingCollections.firstOrNull { it.name.trim().equals(trimmed, ignoreCase = true) }
            }

            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Đặt tên bộ sưu tập",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Đã chọn ${flowState.items.size} file EPUB · Toàn bộ sách sẽ được thêm vào Tất cả sách và bộ sưu tập này.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        if (collectionName.isEmpty()) {
                            Text(
                                text = "Nhập tên bộ sưu tập mới hoặc đã có…",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )
                        }
                        BasicTextField(
                            value = collectionName,
                            onValueChange = { collectionName = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_collection_name_input")
                        )
                    }

                    if (matchedExisting != null) {
                        Text(
                            text = "Bộ sưu tập \"${matchedExisting.name}\" đã tồn tại — nhấn OK để thêm toàn bộ sách vào bộ sưu tập này.",
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = accentBlue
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
                        Box(modifier = Modifier.weight(1f, fill = false).widthIn(min = 96.dp, max = 128.dp)) {
                            IosPrimaryButton(
                                text = "OK",
                                height = 36.dp,
                                enabled = trimmed.isNotEmpty(),
                                onClick = { onConfirmCollectionImportName(trimmed) },
                                modifier = Modifier.testTag("confirm_import_collection_button")
                            )
                        }
                    }
                }
            }
        }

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

/**
 * Hộp thoại "Sửa" sách trong Thư viện (Menu ⋮):
 * - Phía trên: Khung xem trước ảnh bìa bên trái (cập nhật trực tiếp theo Tên sách & Tác giả);
 *   bên phải là mục "Đổi ảnh bìa" gồm 5 mẫu bìa vẽ bằng Canvas + nút phụ "Chọn ảnh từ máy".
 * - Phía dưới: 3 ô nhập liệu nổi khối cho Tên sách, Tên tác giả, Thể loại + nút Hủy & Lưu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditLibraryBookDialog(
    book: LibraryBook,
    pickedCoverUri: Uri?,
    onPickCoverFromGallery: () -> Unit,
    onClearPickedCoverUri: () -> Unit,
    onSave: (
        newTitle: String,
        newAuthor: String,
        newGenre: String,
        selectedTemplate: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int?,
        readingStatus: BookReadingStatus
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    var titleText by remember(book.id) { mutableStateOf(book.title) }
    var authorText by remember(book.id) { mutableStateOf(book.author) }
    var genreText by remember(book.id) { mutableStateOf(book.genre) }
    var selectedReadingStatus by remember(book.id) { mutableStateOf(book.readingStatus) }
    var selectedTemplate by remember(book.id) { mutableStateOf<BookCoverTemplate?>(null) }
    var selectedAccentColor by remember(book.id) { mutableStateOf<Int?>(null) }
    var showColorPickerPalette by remember(book.id) { mutableStateOf(false) }

    val photoPreservingTemplates = remember { BookCoverTemplate.entries.filter { it.preservesBaseCover } }
    val solidArtTemplates = remember { BookCoverTemplate.entries.filterNot { it.preservesBaseCover } }

    // Giải mã ảnh bìa gốc hiện có trên máy để các mẫu giữ ảnh dùng làm nền trực tiếp
    var existingCoverRawBitmap by remember(book.id, book.coverPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(book.id, book.coverPath) {
        existingCoverRawBitmap = if (!book.coverPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(book.coverPath)
                    if (file.isFile) {
                        val opts = BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                            inScaled = false
                        }
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                    } else null
                }.getOrNull()
            }
        } else null
    }

    // Giải mã ảnh vừa chọn từ thư viện máy (vừa dùng xem trước, vừa dùng làm nền cho các mẫu giữ ảnh!)
    var galleryRawBitmap by remember(pickedCoverUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pickedCoverUri) {
        galleryRawBitmap = if (pickedCoverUri != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(pickedCoverUri)?.use { input ->
                        val bytes = input.readBytes()
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        var sample = 1
                        while (opts.outWidth / (sample * 2) >= 720 && opts.outHeight / (sample * 2) >= 1020) {
                            sample *= 2
                        }
                        BitmapFactory.decodeByteArray(
                            bytes,
                            0,
                            bytes.size,
                            BitmapFactory.Options().apply {
                                inSampleSize = sample
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                                inScaled = false
                            }
                        )
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    // Khi vừa chọn ảnh mới từ máy, nếu đang chọn mẫu vẽ đè cũ thì bỏ chọn để lộ ngay ảnh mới
    LaunchedEffect(pickedCoverUri) {
        if (pickedCoverUri != null && selectedTemplate?.preservesBaseCover == false) {
            selectedTemplate = null
        }
    }

    val effectiveBaseBitmap = galleryRawBitmap ?: existingCoverRawBitmap

    // Tạo bitmap xem trước sắc nét theo thời gian thực khi chọn mẫu bìa hoặc đổi màu nhấn
    var templatePreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(
        selectedTemplate,
        selectedAccentColor,
        titleText,
        authorText,
        genreText,
        effectiveBaseBitmap
    ) {
        val tmpl = selectedTemplate
        templatePreviewBitmap = if (tmpl != null) {
            withContext(Dispatchers.Default) {
                BookCoverGenerator.renderCoverBitmap(
                    template = tmpl,
                    title = titleText,
                    author = authorText,
                    genre = genreText,
                    widthPx = 420,
                    heightPx = 610,
                    baseCoverBitmap = if (tmpl.preservesBaseCover) effectiveBaseBitmap else null,
                    customAccentColor = selectedAccentColor
                ).asImageBitmap()
            }
        } else {
            null
        }
    }

    val galleryPreviewImageBitmap = remember(galleryRawBitmap) {
        galleryRawBitmap?.asImageBitmap()
    }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Sửa thông tin & Bìa sách",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Phía trên: Xem trước bìa sắc nét (trái) + Đổi ảnh bìa & Nút chỉnh màu (phải)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Trái: Khung ảnh bìa xem trước
                val coverShape = RoundedCornerShape(10.dp)
                val liveBmp = templatePreviewBitmap ?: galleryPreviewImageBitmap
                if (liveBmp != null) {
                    Box(
                        modifier = Modifier
                            .padding(end = 3.dp, bottom = 3.dp)
                            .size(width = 104.dp, height = 152.dp)
                            .neoHardOffsetShadow(
                                cornerRadius = 10.dp,
                                offsetX = 3.dp,
                                offsetY = 3.dp,
                                shadowColor = hardShadow
                            )
                            .clip(coverShape)
                            .border(1.5.dp, inkBorder, coverShape)
                            .testTag("edit_book_live_cover_preview")
                    ) {
                        Image(
                            bitmap = liveBmp,
                            contentDescription = "Xem trước bìa sách",
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    LibraryBookCoverThumbnail(
                        title = titleText.ifBlank { book.title },
                        coverPath = book.coverPath,
                        width = 104.dp,
                        height = 152.dp,
                        cornerRadius = 10.dp
                    )
                }

                // Phải: Tiêu đề + Icon chỉnh màu bìa + 2 nhóm mẫu bìa (Giữ ảnh cũ & Vẽ mới) + Chọn ảnh máy
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Đổi ảnh bìa",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
                        )
                        // Icon chỉnh màu cho các mẫu bìa
                        NeoBrutalistPressBox(
                            onClick = { showColorPickerPalette = !showColorPickerPalette },
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.3.dp,
                            borderWidth = 1.3.dp,
                            containerColor = if (showColorPickerPalette || selectedAccentColor != null) {
                                IosOrange.copy(alpha = 0.25f)
                            } else {
                                neoSecondaryPaperColor()
                            },
                            modifier = Modifier
                                .height(30.dp)
                                .testTag("edit_book_cover_color_picker_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "Chỉnh màu bìa",
                                    tint = selectedAccentColor?.let { Color(it) }
                                        ?: MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Màu",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Bảng màu xổ ra khi bấm icon chỉnh màu
                    AnimatedVisibility(visible = showColorPickerPalette) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(neoSecondaryPaperColor())
                                .border(1.2.dp, inkBorder.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .padding(7.dp)
                                .testTag("edit_book_cover_color_palette")
                        ) {
                            BookCoverGenerator.COLOR_PALETTE_OPTIONS.forEach { colorOpt ->
                                val isColorSel = selectedAccentColor == colorOpt.argbInt
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (colorOpt.argbInt != null) Color(colorOpt.argbInt)
                                            else neoPaperSurfaceColor()
                                        )
                                        .border(
                                            width = if (isColorSel) 2.2.dp else 1.2.dp,
                                            color = if (isColorSel) IosBlue else inkBorder,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            selectedAccentColor = colorOpt.argbInt
                                            // Nếu người dùng chọn màu mà chưa chọn mẫu nào, tự kích hoạt mẫu Khung giữ ảnh
                                            if (selectedTemplate == null && colorOpt.argbInt != null) {
                                                selectedTemplate = BookCoverTemplate.PHOTO_CLASSIC_FRAME
                                            }
                                        }
                                        .testTag("cover_color_swatch_${colorOpt.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (colorOpt.argbInt == null) {
                                        Text(
                                            text = "×",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else if (isColorSel) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = colorOpt.label,
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Nhóm 1: 4 mẫu giữ nguyên ảnh bìa cũ
                    Text(
                        text = "Mẫu giữ nguyên ảnh bìa cũ:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        photoPreservingTemplates.forEach { tmpl ->
                            val isSelected = selectedTemplate == tmpl
                            val dotColor = selectedAccentColor?.let { Color(it) } ?: Color(tmpl.accentHex)
                            NeoBrutalistPressBox(
                                onClick = {
                                    selectedTemplate = if (isSelected) null else tmpl
                                },
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.4.dp,
                                borderWidth = 1.3.dp,
                                containerColor = if (isSelected) IosOrange else neoSecondaryPaperColor(),
                                modifier = Modifier
                                    .height(28.dp)
                                    .testTag("cover_template_${tmpl.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                            .border(1.dp, inkBorder, CircleShape)
                                    )
                                    Text(
                                        text = tmpl.shortLabel,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSelected) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    // Nhóm 2: 5 mẫu vẽ bìa mới hoàn toàn
                    Text(
                        text = "Mẫu vẽ bìa mới (thay ảnh cũ):",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        solidArtTemplates.forEach { tmpl ->
                            val isSelected = selectedTemplate == tmpl
                            val dotColor = selectedAccentColor?.let { Color(it) } ?: Color(tmpl.swatchHex)
                            NeoBrutalistPressBox(
                                onClick = {
                                    onClearPickedCoverUri()
                                    selectedTemplate = if (isSelected) null else tmpl
                                },
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.4.dp,
                                borderWidth = 1.3.dp,
                                containerColor = if (isSelected) IosOrange else neoSecondaryPaperColor(),
                                modifier = Modifier
                                    .height(28.dp)
                                    .testTag("cover_template_${tmpl.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                            .border(1.dp, inkBorder, CircleShape)
                                    )
                                    Text(
                                        text = tmpl.shortLabel,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSelected) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    // Nút phụ: Chọn ảnh từ máy (Photo Picker không cần quyền bộ nhớ)
                    NeoBrutalistPressBox(
                        onClick = onPickCoverFromGallery,
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = if (pickedCoverUri != null && selectedTemplate == null) {
                            IosOrange.copy(alpha = 0.25f)
                        } else {
                            neoPaperSurfaceColor()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .testTag("edit_book_pick_gallery_cover_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Chọn ảnh từ máy",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = inkBorder.copy(alpha = 0.16f))

            // Phía dưới: 3 ô nhập liệu nổi khối (Tên sách, Tên tác giả, Thể loại)
            EditBookNeoInputField(
                label = "Tên sách",
                value = titleText,
                placeholder = "Nhập tên cuốn sách…",
                testTagName = "edit_book_title_input",
                onValueChange = { titleText = it }
            )

            EditBookNeoInputField(
                label = "Tên tác giả",
                value = authorText,
                placeholder = "Nhập tên tác giả…",
                testTagName = "edit_book_author_input",
                onValueChange = { authorText = it }
            )

            EditBookNeoInputField(
                label = "Thể loại",
                value = genreText,
                placeholder = "Ví dụ: Tiểu thuyết, Huyền huyễn, Lịch sử, Kỹ năng…",
                testTagName = "edit_book_genre_input",
                onValueChange = { genreText = it }
            )

            // Trạng thái đọc (Đang đọc / Hoàn thành / Để sau) kèm hiệu ứng giọt nước trượt ngang
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "Trạng thái đọc",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LiquidDropletSelectionContainer(
                    selectedKey = selectedReadingStatus,
                    accentColor = if (selectedReadingStatus == BookReadingStatus.COMPLETED) {
                        IosGreen
                    } else {
                        IosOrange
                    },
                    cornerRadius = 12.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(neoSecondaryPaperColor())
                            .border(1.4.dp, inkBorder, RoundedCornerShape(12.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BookReadingStatus.entries.forEach { statusOpt ->
                            val isSel = selectedReadingStatus == statusOpt
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .liquidDropletOption(statusOpt)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { selectedReadingStatus = statusOpt }
                                    .testTag("edit_book_status_${statusOpt.storageKey}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (statusOpt == BookReadingStatus.COMPLETED && isSel) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = IosGreen,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .padding(end = 2.dp)
                                    )
                                }
                                Text(
                                    text = statusOpt.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isSel && statusOpt == BookReadingStatus.COMPLETED) {
                                        IosGreen
                                    } else if (isSel) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Ios3DSurfacePillButton(
                    text = "Hủy",
                    height = 44.dp,
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_book_cancel_button")
                )
                Box(modifier = Modifier.weight(1f)) {
                    IosPrimaryButton(
                        text = "Lưu",
                        height = 44.dp,
                        enabled = titleText.trim().isNotEmpty(),
                        onClick = {
                            onSave(
                                titleText.trim(),
                                authorText.trim(),
                                genreText.trim(),
                                selectedTemplate,
                                pickedCoverUri,
                                selectedAccentColor,
                                selectedReadingStatus
                            )
                        },
                        modifier = Modifier.testTag("edit_book_save_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun EditBookNeoInputField(
    label: String,
    value: String,
    placeholder: String,
    testTagName: String,
    onValueChange: (String) -> Unit
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val inputShape = RoundedCornerShape(12.dp)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 2.dp, bottom = 2.dp)
                .neoHardOffsetShadow(
                    cornerRadius = 12.dp,
                    offsetX = 2.dp,
                    offsetY = 2.dp,
                    shadowColor = hardShadow
                )
                .clip(inputShape)
                .background(neoSecondaryPaperColor())
                .border(1.5.dp, inkBorder, inputShape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTagName)
            )
        }
    }
}

/**
 * Hộp thoại tiến trình & lựa chọn cho 2 tác vụ menu ⋮:
 * - "Dịch sách" (Dịch trước toàn bộ sách ở chế độ Song ngữ hoặc Dịch đè)
 * - "Làm sạch" (Chạy bộ lọc CleanBook 2 lớp & ghi đè tại chỗ, giữ nguyên tiến độ đọc)
 */
@Composable
fun LibraryBookActionDialogs(
    actionState: LibraryBookActionState,
    onStartTranslate: (LibraryBook, ReaderTranslationMode) -> Unit,
    onOpenBook: (LibraryBook) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accentBlue = if (isDark) IosDarkBlue else IosBlue
    val inkBorder = neoInkBorderColor()

    when (actionState) {
        is LibraryBookActionState.Idle -> Unit

        is LibraryBookActionState.TranslateModeChoice -> {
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
                            .neoHardOffsetShadow(cornerRadius = 999.dp, offsetX = 2.dp, offsetY = 2.dp, isCircle = true)
                            .clip(CircleShape)
                            .background(IosOrange)
                            .border(1.5.dp, inkBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = "Dịch toàn bộ sách",
                            tint = NeoInkLight,
                            modifier = Modifier.size(23.dp)
                        )
                    }

                    Text(
                        text = "Dịch toàn bộ cuốn sách",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = actionState.book.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Hệ thống sẽ dịch trước toàn bộ ${actionState.book.chapterCount} chương sang Tiếng Việt và lưu sẵn vào bộ nhớ sách để khi đọc hoặc nghe VieNeu-TTS chạy mượt tức thì.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    IosPrimaryButton(
                        text = "Dịch song ngữ (Gốc + Tiếng Việt)",
                        height = 46.dp,
                        onClick = { onStartTranslate(actionState.book, ReaderTranslationMode.BILINGUAL) },
                        modifier = Modifier.testTag("library_pretranslate_bilingual_button")
                    )

                    Ios3DSurfacePillButton(
                        text = "Dịch đè (Chỉ hiện Tiếng Việt)",
                        height = 46.dp,
                        onClick = { onStartTranslate(actionState.book, ReaderTranslationMode.REPLACE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_pretranslate_replace_button")
                    )

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Hủy", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        is LibraryBookActionState.Translating -> {
            val pct = (actionState.progressFraction.coerceIn(0f, 1f) * 100f).toInt()
            IosFloatingDialog(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.2.dp,
                        color = accentBlue
                    )
                    Text(
                        text = "Đang dịch toàn bộ sách…",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = actionState.bookTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { actionState.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, inkBorder, RoundedCornerShape(50)),
                        color = IosOrange,
                        trackColor = neoSecondaryPaperColor()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = actionState.statusDetail,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$pct%",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentBlue
                        )
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Dừng dịch", fontSize = 13.sp, color = IosRed, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        is LibraryBookActionState.Cleaning -> {
            val pct = (actionState.progressFraction.coerceIn(0f, 1f) * 100f).toInt()
            IosFloatingDialog(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.2.dp,
                        color = IosOrange
                    )
                    Text(
                        text = "Đang làm sạch bằng CleanBook 2 lớp…",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = actionState.bookTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { actionState.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, inkBorder, RoundedCornerShape(50)),
                        color = IosOrange,
                        trackColor = neoSecondaryPaperColor()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = actionState.statusDetail,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$pct%",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentBlue
                        )
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Hủy", fontSize = 13.sp, color = IosRed, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        is LibraryBookActionState.TranslateCompleted -> {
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
                            .background(if (isDark) IosGreen.copy(alpha = 0.20f) else IosGreenSoft)
                            .border(1.5.dp, inkBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Dịch hoàn tất",
                            tint = IosGreen,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Đã dịch xong toàn bộ sách!",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = actionState.summary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Ios3DSurfacePillButton(
                            text = "Đóng",
                            height = 44.dp,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            IosPrimaryButton(
                                text = "Đọc ngay",
                                height = 44.dp,
                                onClick = {
                                    onDismiss()
                                    onOpenBook(actionState.book)
                                }
                            )
                        }
                    }
                }
            }
        }

        is LibraryBookActionState.CleanCompleted -> {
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
                            .background(if (isDark) IosGreen.copy(alpha = 0.20f) else IosGreenSoft)
                            .border(1.5.dp, inkBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Làm sạch hoàn tất",
                            tint = IosGreen,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Làm sạch tại chỗ hoàn tất!",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = actionState.summary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Ios3DSurfacePillButton(
                            text = "Đóng",
                            height = 44.dp,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            IosPrimaryButton(
                                text = "Đọc ngay",
                                height = 44.dp,
                                onClick = {
                                    onDismiss()
                                    onOpenBook(actionState.book)
                                }
                            )
                        }
                    }
                }
            }
        }

        is LibraryBookActionState.Error -> {
            IosFloatingDialog(onDismissRequest = onDismiss) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = actionState.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = IosRed,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = actionState.message,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    IosPrimaryButton(
                        text = "Đóng",
                        height = 44.dp,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}
