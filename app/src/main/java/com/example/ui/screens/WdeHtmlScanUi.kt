package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

    AlertDialog(
        onDismissRequest = { WdePureHtmlJsoupScraper.dismissPlan() },
        title = { Text(if (plan.chain) "Quét theo Chương sau" else "Tìm thấy ${plan.links.size} chương") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!plan.chain) {
                    Text("Đầu: ${plan.links.first().title}\nCuối: ${plan.links.last().title}", fontSize = 12.sp)
                }
                TocWarnings(plan)
                val incomplete = plan.missingNumbers.isNotEmpty() ||
                    (plan.declaredTotal ?: 0) > plan.links.size
                if (!plan.chain && incomplete) {
                    TextButton(onClick = { WdePureHtmlJsoupScraper.followNextFromFirst(plan) }) {
                        Text("Lần theo Chương sau từ chương đầu")
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Tên sách") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    description,
                    { description = it },
                    label = { Text("Mô tả") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    preview?.let { Image(it, "Bìa", modifier = Modifier.size(48.dp, 68.dp)) }
                    Text(
                        if (cover != null) "  Bìa từ máy" else if (plan.coverUrl.isNotBlank()) "Bìa: tự lấy từ web" else "Chưa có bìa",
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = pickCover) { Text("Chọn bìa") }
                }
                RangeOption("Quét hết", all) { all = true }
                RangeOption(if (plan.chain) "Giới hạn số chương" else "Từ chương … đến …", !all) { all = false }
                if (!all) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!plan.chain) NumberField("Từ", from, Modifier.weight(1f)) { from = it }
                        NumberField(if (plan.chain) "Số chương" else "Đến", to, Modifier.weight(1f)) { to = it }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { start(false) }) { Text("Quét") } },
        dismissButton = {
            Row {
                TextButton(onClick = { WdePureHtmlJsoupScraper.dismissPlan() }) { Text("Đóng") }
                TextButton(onClick = { start(true) }) { Text("Chạy ẩn") }
            }
        }
    )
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
        if (plan.chain) add("Không tìm thấy mục lục nên chưa biết tổng số chương.")
    }
    lines.forEach { Text("⚠ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun RangeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, fontSize = 13.sp)
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter { it.isDigit() }.take(5)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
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
            Card(modifier = Modifier.fillMaxWidth().clickable { openedId = job.id }) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    JobCover(job)
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(job.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(job.createdAtMillis))
                        Text("${job.doneCount} chương • $date", fontSize = 11.sp)
                        Text(statusLabel(job, state.activeJobId), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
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
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Xóa khỏi Gần đây?") },
            text = { Text("Các chương đã tải của \"${job.title}\" sẽ bị xóa. Sách đã lưu vào Thư viện vẫn giữ nguyên.") },
            confirmButton = {
                TextButton(onClick = {
                    WdeHtmlJobStore.delete(job.id)
                    onClose()
                }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Giữ lại") } }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(statusLabel(job, activeId)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JobCover(job)
                    TextButton(onClick = pickCover) { Text("Đổi bìa") }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Tên sách") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    description,
                    { description = it },
                    label = { Text("Mô tả") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                if (job.message.isNotBlank()) Text(job.message, fontSize = 12.sp)
                (job.failed.values + job.warnings).take(30).forEach {
                    Text("⚠ $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                if (running) {
                    Row {
                        TextButton(onClick = {
                            if (paused) WdePureHtmlJsoupScraper.resumeScraping() else WdePureHtmlJsoupScraper.pauseScraping()
                        }) { Text(if (paused) "Tiếp tục" else "Tạm dừng") }
                        TextButton(onClick = { WdePureHtmlJsoupScraper.cancelScraping() }) { Text("Hủy") }
                    }
                } else if (job.status != WdeHtmlJobStatus.DONE) {
                    TextButton(onClick = {
                        if (!WdePureHtmlJsoupScraper.startJob(context, job.id)) {
                            Toast.makeText(context, "Đang quét truyện khác.", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text(if (job.failed.isNotEmpty()) "Tải lại chương lỗi" else "Tiếp tục quét") }
                }
                Text("Mục lục đã tải (${job.doneCount})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                val titles = remember(job.id, job.doneCount) {
                    job.links.indices.mapNotNull { WdeHtmlJobStore.loadChapter(job.id, it)?.title }
                }
                Text(
                    titles.take(100).joinToString("\n") + if (titles.size > 100) "\n… và ${titles.size - 100} chương nữa" else "",
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            if (job.savedBookId.isNotBlank()) {
                TextButton(onClick = {
                    onClose()
                    onOpenBook(job.savedBookId)
                }) { Text("Đọc") }
            } else {
                TextButton(
                    enabled = !saving && !running && job.doneCount > 0,
                    onClick = {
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
                ) { Text(if (saving) "Đang lưu..." else "Lưu") }
            }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !running, onClick = { confirmDelete = true }) { Text("Xóa") }
                TextButton(onClick = onClose) { Text("Đóng") }
            }
        }
    )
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
