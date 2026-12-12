package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosDarkBlue
import com.example.ui.theme.LocalIsDarkTheme
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.wde.WdeHtmlJob
import com.example.wde.WdeHtmlJobStatus
import com.example.wde.WdeHtmlJobStore
import com.example.wde.WdeHtmlPlan
import com.example.wde.WdePureHtmlJsoupScraper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bảng hiện sau khi đọc xong mục lục: sửa tên/mô tả/bìa, chọn khoảng chương, Quét hoặc Chạy ẩn. */
@Composable
fun WdeHtmlPlanHost() {
    val state by WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()
    state.pendingPlan?.let { PlanDialog(it) }
}

@Composable
private fun PlanDialog(plan: WdeHtmlPlan) {
    val context = LocalContext.current
    var title by remember(plan) { mutableStateOf(plan.title) }
    var description by remember(plan) { mutableStateOf(plan.description) }
    var all by remember(plan) {
        mutableStateOf(plan.fromChapter == 1 && (plan.chain || plan.toChapter == plan.links.size))
    }
    var from by remember(plan) { mutableStateOf(plan.fromChapter.toString()) }
    var to by remember(plan) { mutableStateOf(plan.toChapter.toString()) }
    var cover by remember(plan) { mutableStateOf<ByteArray?>(null) }
    val pickCover = rememberCoverPicker { cover = it }
    val preview = remember(cover) { cover?.let { decode(it) } }
    val askNotification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun start(hidden: Boolean) {
        val total = if (plan.chain) 5000 else plan.links.size
        val first = if (all || plan.chain) 1 else from.toIntOrNull() ?: 1
        val last = if (all) total else to.toIntOrNull() ?: total
        if (first > total || last < first) {
            Toast.makeText(context, "Khoảng chương không hợp lệ.", Toast.LENGTH_SHORT).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) askNotification.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        WdePureHtmlJsoupScraper.confirmPlan(context, plan, title, description, first, last, cover)
        if (hidden) {
            Toast.makeText(context, "Đang chạy ẩn — xem tiến độ ở mục Gần đây.", Toast.LENGTH_LONG).show()
        }
    }

    NeoSheet(
        title = if (plan.chain) "Quét theo Chương sau" else "Tìm thấy ${plan.links.size} chương",
        onDismiss = { WdePureHtmlJsoupScraper.dismissPlan() }
    ) {
        if (!plan.chain) {
            SheetNote("Đầu: ${plan.links.first().title}\nCuối: ${plan.links.last().title}")
        }
        TocWarnings(plan)
        val incomplete = plan.missingNumbers.isNotEmpty() || (plan.declaredTotal ?: 0) > plan.links.size
        if (!plan.chain && incomplete) {
            NeoPill("Lần theo Chương sau từ chương đầu", Modifier.fillMaxWidth()) {
                WdePureHtmlJsoupScraper.followNextFromFirst(plan)
            }
        }
        NeoField("Tên sách", title) { title = it }
        NeoField("Mô tả", description, maxLines = 4) { description = it }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            preview?.let { Image(it, "Bìa", modifier = Modifier.size(44.dp, 62.dp)) }
            Box(modifier = Modifier.weight(0.84f)) {
                SheetLabel(if (cover != null) "Bìa từ máy" else if (plan.coverUrl.isNotBlank()) "Bìa lấy từ web" else "Chưa có bìa")
            }
            NeoPill("Chọn bìa", Modifier.weight(1.16f), onClick = pickCover)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeoPill("Quét hết", Modifier.weight(1f), selected = all) { all = true }
            NeoPill(
                if (plan.chain) "Giới hạn số chương" else "Chọn khoảng",
                Modifier.weight(1f),
                selected = !all
            ) { all = false }
        }
        if (!all) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!plan.chain) {
                    NeoField("Từ chương", from, Modifier.weight(1f), number = true) { from = it }
                }
                NeoField(if (plan.chain) "Số chương" else "Đến chương", to, Modifier.weight(1f), number = true) { to = it }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeoPill("Chạy ẩn", Modifier.weight(1f)) { start(true) }
            NeoPill("Quét", Modifier.weight(1f), primary = true) { start(false) }
        }
    }
}

@Composable
private fun TocWarnings(plan: WdeHtmlPlan) {
    val lines = buildList {
        if (plan.missingNumbers.isNotEmpty()) add("Thiếu chương: ${plan.missingNumbers.take(20).joinToString()}")
        if (plan.duplicateNumbers.isNotEmpty()) add("Trùng số chương: ${plan.duplicateNumbers.take(20).joinToString()}")
        val declared = plan.declaredTotal
        if (!plan.chain && declared != null && declared != plan.links.size) {
            add("Trang ghi $declared chương nhưng tìm được ${plan.links.size}.")
        }
        if (plan.chain) add("Không dùng mục lục nên chưa biết tổng số chương.")
    }
    lines.forEach { SheetNote("⚠ $it", warning = true) }
}

/** Mục "Gần đây": truyện đang quét / đã quét, chưa tự lưu vào Thư viện. */
@Composable
fun WdeHtmlRecentSection(onBookSaved: (String) -> Unit, onOpenBook: (String) -> Unit) {
    val context = LocalContext.current
    remember { WdeHtmlJobStore.init(context) }
    val jobs by WdeHtmlJobStore.jobs.collectAsStateWithLifecycle()
    val state by WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()
    var openedId by remember { mutableStateOf<String?>(null) }
    if (jobs.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Gần đây — quét HTML (${jobs.size})", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
        jobs.forEach { job ->
            NeoBrutalistPressBox(
                onClick = { openedId = job.id },
                cornerRadius = 16.dp,
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    JobCover(job)
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(
                            job.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(job.createdAtMillis))
                        SheetNote("${job.doneCount} chương • $date")
                        Text(
                            statusLabel(job, state.activeJobId),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent()
                        )
                    }
                }
            }
        }
    }

    jobs.firstOrNull { it.id == openedId }?.let { job ->
        JobDialog(job, state.activeJobId, state.isPaused, onBookSaved, onOpenBook) { openedId = null }
    }
}

private fun statusLabel(job: WdeHtmlJob, activeId: String?): String {
    val running = job.id == activeId
    return when {
        job.savedBookId.isNotBlank() -> "Đã lưu vào Thư viện"
        job.status == WdeHtmlJobStatus.DONE -> "Hoàn thành"
        job.status == WdeHtmlJobStatus.ERRORS -> "Có lỗi"
        job.status == WdeHtmlJobStatus.PAUSED && running -> "Tạm dừng"
        job.status == WdeHtmlJobStatus.SCANNING && running -> "Đang quét"
        job.status == WdeHtmlJobStatus.STOPPED -> "Đã dừng"
        else -> "Bị ngắt giữa chừng"
    }
}

@Composable
private fun JobCover(job: WdeHtmlJob) {
    val image = remember(job.id, job.coverVersion) {
        WdeHtmlJobStore.coverFile(job.id)?.takeIf { it.isFile }?.let { decode(it.readBytes()) }
    }
    image?.let { Image(it, "Bìa", modifier = Modifier.size(44.dp, 62.dp)) }
}

@Composable
private fun JobDialog(
    job: WdeHtmlJob,
    activeId: String?,
    paused: Boolean,
    onBookSaved: (String) -> Unit,
    onOpenBook: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running = job.id == activeId
    var title by remember(job.id) { mutableStateOf(job.title) }
    var description by remember(job.id) { mutableStateOf(job.description) }
    var saving by remember(job.id) { mutableStateOf(false) }
    var confirmDelete by remember(job.id) { mutableStateOf(false) }
    val pickCover = rememberCoverPicker { WdeHtmlJobStore.saveCover(job.id, it) }

    LaunchedEffect(title, description) {
        if (title.isNotBlank() && (title != job.title || description != job.description)) {
            WdeHtmlJobStore.update(job.id) { it.copy(title = title, description = description) }
        }
    }

    if (confirmDelete) {
        NeoSheet(title = "Xóa khỏi Gần đây?", onDismiss = { confirmDelete = false }) {
            SheetNote("Các chương đã tải của \"${job.title}\" sẽ bị xóa. Sách đã lưu vào Thư viện vẫn giữ nguyên.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoPill("Giữ lại", Modifier.weight(1f)) { confirmDelete = false }
                NeoPill("Xóa", Modifier.weight(1f), primary = true) {
                    WdeHtmlJobStore.delete(job.id)
                    onClose()
                }
            }
        }
        return
    }

    NeoSheet(title = statusLabel(job, activeId), onDismiss = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            JobCover(job)
            NeoPill("Đổi bìa", Modifier.weight(1f), onClick = pickCover)
        }
        NeoField("Tên sách", title) { title = it }
        NeoField("Mô tả", description, maxLines = 4) { description = it }
        if (job.message.isNotBlank()) SheetNote(job.message)
        (job.failed.values + job.warnings).take(30).forEach { SheetNote("⚠ $it", warning = true) }
        if (running) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoPill(if (paused) "Tiếp tục" else "Tạm dừng", Modifier.weight(1f)) {
                    if (paused) WdePureHtmlJsoupScraper.resumeScraping() else WdePureHtmlJsoupScraper.pauseScraping()
                }
                NeoPill("Hủy quét", Modifier.weight(1f)) { WdePureHtmlJsoupScraper.cancelScraping() }
            }
        } else if (job.status != WdeHtmlJobStatus.DONE) {
            NeoPill(if (job.failed.isNotEmpty()) "Tải lại chương lỗi" else "Tiếp tục quét", Modifier.fillMaxWidth()) {
                if (!WdePureHtmlJsoupScraper.startJob(context, job.id)) {
                    Toast.makeText(context, "Đang quét truyện khác.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        SheetLabel("Mục lục đã tải (${job.doneCount})")
        val titles = remember(job.id, job.doneCount) {
            job.links.indices.mapNotNull { WdeHtmlJobStore.loadChapter(job.id, it)?.title }
        }
        SheetNote(titles.take(100).joinToString("\n") + if (titles.size > 100) "\n… và ${titles.size - 100} chương nữa" else "")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeoPill("Xóa", Modifier.weight(1f), enabled = !running) { confirmDelete = true }
            if (job.savedBookId.isNotBlank()) {
                NeoPill("Đọc", Modifier.weight(1f), primary = true) {
                    onClose()
                    onOpenBook(job.savedBookId)
                }
            } else {
                NeoPill(
                    if (saving) "Đang lưu..." else "Lưu vào Thư viện",
                    Modifier.weight(1f),
                    primary = true,
                    enabled = !saving && !running && job.doneCount > 0
                ) {
                    saving = true
                    scope.launch {
                        WdePureHtmlJsoupScraper.saveJobToLibrary(context, job.id)
                            .onSuccess {
                                Toast.makeText(context, "Đã lưu vào máy và Thư viện.", Toast.LENGTH_SHORT).show()
                                onBookSaved(it)
                            }
                            .onFailure {
                                Toast.makeText(context, it.message ?: "Lưu không thành công.", Toast.LENGTH_LONG).show()
                            }
                        saving = false
                    }
                }
            }
        }
    }
}

// ---- Thành phần giao diện cùng kiểu với bảng "Sắp xếp & Bộ lọc" của Thư viện ----

@Composable
private fun accent() = if (LocalIsDarkTheme.current) IosDarkBlue else IosBlue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NeoSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val ink = neoInkBorderColor()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.background,
        scrimColor = Color(0x66000000),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.35f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            SheetLabel(title)
            content()
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun SheetNote(text: String, warning: Boolean = false) {
    Text(
        text,
        fontSize = 11.sp,
        color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun NeoPill(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val filled = primary || selected
    NeoBrutalistPressBox(
        onClick = onClick,
        enabled = enabled,
        isPill = true,
        shadowOffset = 2.dp,
        pressDepth = 1.5.dp,
        borderWidth = 1.4.dp,
        containerColor = if (filled) accent() else neoPaperSurfaceColor(),
        modifier = modifier.height(40.dp).alpha(if (enabled) 1f else 0.45f)
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (filled) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
    }
}

@Composable
private fun NeoField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    number: Boolean = false,
    onChange: (String) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(neoPaperSurfaceColor())
            .border(1.4.dp, neoInkBorderColor(), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = { raw -> onChange(if (number) raw.filter { it.isDigit() }.take(5) else raw) },
            singleLine = maxLines == 1,
            maxLines = maxLines,
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
            textStyle = TextStyle(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(accent()),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun rememberCoverPicker(onPicked: (ByteArray) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val bytes = uri?.let {
            runCatching { context.contentResolver.openInputStream(it)?.use { input -> input.readBytes() } }.getOrNull()
        }
        if (bytes != null) onPicked(bytes)
    }
    return { launcher.launch("image/*") }
}

/** Giải mã ảnh bìa thu nhỏ để tránh tốn bộ nhớ. */
private fun decode(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 160) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
