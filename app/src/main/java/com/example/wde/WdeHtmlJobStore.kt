package com.example.wde

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class WdeHtmlJobStatus { SCANNING, PAUSED, STOPPED, DONE, ERRORS }

/** Một truyện trong mục "Gần đây" của chế độ quét HTML (chưa lưu vào Thư viện cho đến khi người dùng bấm Lưu). */
data class WdeHtmlJob(
    val id: String,
    val tocUrl: String,
    val title: String,
    val author: String,
    val genre: String,
    val description: String,
    val coverUrl: String,
    /** Các chương được chọn quét, theo đúng thứ tự đọc. */
    val links: List<WdeChapterLink>,
    val firstOrdinal: Int = 1,
    /** true = không có mục lục, lần theo liên kết Chương sau. */
    val chain: Boolean = false,
    val chainEnded: Boolean = false,
    /** Vị trí các link do tự tăng số trên URL (phải kiểm tra nội dung trước khi nhận). */
    val guessed: Set<Int> = emptySet(),
    val maxChapters: Int = 2000,
    val status: WdeHtmlJobStatus = WdeHtmlJobStatus.SCANNING,
    val doneCount: Int = 0,
    val failed: Map<Int, String> = emptyMap(),
    val warnings: List<String> = emptyList(),
    val message: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val savedBookId: String = "",
    val appendBookId: String = "",
    val appendBookTitle: String = "",
    val coverVersion: Int = 0
)

/** Lưu bền các truyện "Gần đây": mỗi truyện một thư mục gồm job.json, cover.jpg và từng tệp chương. */
object WdeHtmlJobStore {

    private val _jobs = MutableStateFlow<List<WdeHtmlJob>>(emptyList())
    val jobs: StateFlow<List<WdeHtmlJob>> = _jobs.asStateFlow()

    private var root: File? = null

    @Synchronized
    fun init(context: Context) {
        if (root != null) return
        val dir = File(context.applicationContext.filesDir, "wde_html_jobs").apply { mkdirs() }
        root = dir
        _jobs.value = dir.listFiles().orEmpty()
            .mapNotNull { runCatching { fromJson(JSONObject(File(it, "job.json").readText())) }.getOrNull() }
            .sortedByDescending { it.createdAtMillis }
    }

    fun get(id: String): WdeHtmlJob? = _jobs.value.firstOrNull { it.id == id }

    @Synchronized
    fun add(job: WdeHtmlJob) {
        write(job)
        _jobs.value = listOf(job) + _jobs.value.filterNot { it.id == job.id }
    }

    /** Luôn sửa trên bản mới nhất để bộ quét không ghi đè tên/bìa người dùng vừa đổi. */
    @Synchronized
    fun update(id: String, change: (WdeHtmlJob) -> WdeHtmlJob): WdeHtmlJob? {
        val current = get(id) ?: return null
        val next = change(current)
        write(next)
        _jobs.value = _jobs.value.map { if (it.id == id) next else it }
        return next
    }

    @Synchronized
    fun delete(id: String) {
        dirOf(id)?.deleteRecursively()
        _jobs.value = _jobs.value.filterNot { it.id == id }
    }

    fun coverFile(id: String): File? = dirOf(id)?.let { File(it, "cover.jpg") }

    fun saveCover(id: String, bytes: ByteArray): Boolean {
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return false
        val file = coverFile(id) ?: return false
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        update(id) { it.copy(coverVersion = it.coverVersion + 1) }
        return true
    }

    fun hasChapter(id: String, position: Int): Boolean = chapterFile(id, position)?.isFile == true

    fun saveChapter(id: String, position: Int, chapter: WdeScrapedChapter) {
        val file = chapterFile(id, position) ?: return
        val json = JSONObject()
            .put("url", chapter.sourceUrl)
            .put("title", chapter.title)
            .put("paragraphs", JSONArray(chapter.paragraphs))
        writeAtomically(file, json.toString())
    }

    fun loadChapter(id: String, position: Int): WdeScrapedChapter? = runCatching {
        val json = JSONObject(chapterFile(id, position)!!.readText())
        val paragraphs = json.getJSONArray("paragraphs")
        WdeScrapedChapter(
            index = position + 1,
            sourceUrl = json.optString("url"),
            title = json.optString("title"),
            paragraphs = (0 until paragraphs.length()).map { paragraphs.getString(it) }
        )
    }.getOrNull()

    private fun dirOf(id: String): File? = root?.let { File(it, id) }

    private fun chapterFile(id: String, position: Int): File? =
        dirOf(id)?.let { File(it, "ch_%05d.json".format(position)) }

    private fun write(job: WdeHtmlJob) {
        val dir = dirOf(job.id) ?: return
        dir.mkdirs()
        writeAtomically(File(dir, "job.json"), toJson(job).toString())
    }

    private fun writeAtomically(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private fun toJson(job: WdeHtmlJob): JSONObject = JSONObject()
        .put("id", job.id)
        .put("tocUrl", job.tocUrl)
        .put("title", job.title)
        .put("author", job.author)
        .put("genre", job.genre)
        .put("description", job.description)
        .put("coverUrl", job.coverUrl)
        .put("links", JSONArray(job.links.map { JSONObject().put("t", it.title).put("u", it.url) }))
        .put("firstOrdinal", job.firstOrdinal)
        .put("chain", job.chain)
        .put("chainEnded", job.chainEnded)
        .put("guessed", JSONArray(job.guessed.toList()))
        .put("maxChapters", job.maxChapters)
        .put("status", job.status.name)
        .put("doneCount", job.doneCount)
        .put("failed", JSONObject(job.failed.mapKeys { it.key.toString() }))
        .put("warnings", JSONArray(job.warnings))
        .put("message", job.message)
        .put("createdAt", job.createdAtMillis)
        .put("savedBookId", job.savedBookId)
        .put("appendBookId", job.appendBookId)
        .put("appendBookTitle", job.appendBookTitle)
        .put("coverVersion", job.coverVersion)

    private fun fromJson(json: JSONObject): WdeHtmlJob {
        val links = json.getJSONArray("links")
        val guessed = json.optJSONArray("guessed") ?: JSONArray()
        val warnings = json.optJSONArray("warnings") ?: JSONArray()
        val failed = json.optJSONObject("failed") ?: JSONObject()
        return WdeHtmlJob(
            id = json.getString("id"),
            tocUrl = json.getString("tocUrl"),
            title = json.optString("title"),
            author = json.optString("author"),
            genre = json.optString("genre"),
            description = json.optString("description"),
            coverUrl = json.optString("coverUrl"),
            links = (0 until links.length()).map {
                val item = links.getJSONObject(it)
                WdeChapterLink(index = it + 1, title = item.optString("t"), url = item.getString("u"))
            },
            firstOrdinal = json.optInt("firstOrdinal", 1),
            chain = json.optBoolean("chain"),
            chainEnded = json.optBoolean("chainEnded"),
            guessed = (0 until guessed.length()).map { guessed.getInt(it) }.toSet(),
            maxChapters = json.optInt("maxChapters", 2000),
            status = runCatching { WdeHtmlJobStatus.valueOf(json.optString("status")) }
                .getOrDefault(WdeHtmlJobStatus.STOPPED),
            doneCount = json.optInt("doneCount"),
            failed = failed.keys().asSequence().associate { it.toInt() to failed.optString(it) },
            warnings = (0 until warnings.length()).map { warnings.getString(it) },
            message = json.optString("message"),
            createdAtMillis = json.optLong("createdAt"),
            savedBookId = json.optString("savedBookId"),
            appendBookId = json.optString("appendBookId"),
            appendBookTitle = json.optString("appendBookTitle"),
            coverVersion = json.optInt("coverVersion")
        )
    }
}
