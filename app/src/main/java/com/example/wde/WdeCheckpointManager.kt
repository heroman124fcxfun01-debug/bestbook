package com.example.wde

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val CHECKPOINT_TAG = "WdeCheckpointManager"
const val WDE_CHECKPOINT_FILE_NAME = "wde_scan_checkpoint.json"

/**
 * PHẦN 7: Bộ lưu & khôi phục điểm dừng quét web (`wde_scan_checkpoint.json`).
 *
 * Tự động ghi nguyên tử (.tmp -> rename) sau mỗi 3 chương/trang quét được và ngay khoảnh khắc
 * Service hẹn giờ hết phút, tạm dừng hoặc khi người dùng vuốt tắt app, đảm bảo không mất dữ liệu đã quét.
 */
object WdeCheckpointManager {

    private val ioLock = Any()

    fun checkpointFile(context: Context): File {
        return File(context.applicationContext.filesDir, WDE_CHECKPOINT_FILE_NAME)
    }

    fun hasCheckpoint(context: Context): Boolean {
        val f = checkpointFile(context)
        return f.exists() && f.length() > 16L
    }

    fun saveCheckpoint(context: Context, checkpoint: WdeScanCheckpoint): Boolean {
        if (checkpoint.chapters.isEmpty()) return false
        return synchronized(ioLock) {
            runCatching {
                val root = JSONObject().apply {
                    put("version", 1)
                    put("bookTitle", checkpoint.bookTitle)
                    put("bookAuthor", checkpoint.bookAuthor)
                    put("bookGenre", checkpoint.bookGenre)
                    put("bookCoverUrl", checkpoint.bookCoverUrl)
                    put("resumeUrl", checkpoint.resumeUrl)
                    put("lastChapterTitle", checkpoint.lastChapterTitle)
                    put("savedAtMillis", checkpoint.savedAtMillis)
                    put("stopReason", checkpoint.stopReason)

                    val cfg = checkpoint.config
                    put(
                        "config",
                        JSONObject().apply {
                            put("engineMode", cfg.engineMode.name)
                            put(
                                "sourceRangeConfig",
                                JSONObject().apply {
                                    put("mode", cfg.sourceRangeConfig.mode.name)
                                    put("fromChapter", cfg.sourceRangeConfig.fromChapter)
                                    put("toChapter", cfg.sourceRangeConfig.toChapter)
                                    put("nextCount", cfg.sourceRangeConfig.nextCount)
                                }
                            )
                            put("turnMode", cfg.turnMode.name)
                            put("unit", cfg.unit.name)
                            put("targetCount", cfg.targetCount)
                            put("runInBackground", cfg.runInBackground)
                            put("maxBackgroundMinutes", cfg.maxBackgroundMinutes)
                            put("minPageDelayMs", cfg.minPageDelayMs)
                            put("turboModeEnabled", cfg.turboModeEnabled)
                            val append = cfg.appendTarget
                            if (append != null) {
                                put(
                                    "appendTarget",
                                    JSONObject().apply {
                                        put("bookId", append.bookId)
                                        put("bookTitle", append.bookTitle)
                                        put("existingChapterCount", append.existingChapterCount)
                                    }
                                )
                            }
                        }
                    )

                    val visitedArr = JSONArray()
                    checkpoint.visitedUrls.forEach { visitedArr.put(it) }
                    put("visitedUrls", visitedArr)

                    val remainingLinksArr = JSONArray()
                    checkpoint.remainingChapterLinks.forEach { link ->
                        remainingLinksArr.put(
                            JSONObject().apply {
                                put("index", link.index)
                                put("title", link.title)
                                put("url", link.url)
                            }
                        )
                    }
                    put("remainingChapterLinks", remainingLinksArr)

                    val chaptersArr = JSONArray()
                    checkpoint.chapters.forEach { ch ->
                        val paraArr = JSONArray()
                        ch.paragraphs.forEach { paraArr.put(it) }
                        val headingsArr = JSONArray()
                        ch.detectedHeadings.forEach { headingsArr.put(it) }
                        chaptersArr.put(
                            JSONObject().apply {
                                put("index", ch.index)
                                put("sourceUrl", ch.sourceUrl)
                                put("title", ch.title)
                                put("scrapedAtMillis", ch.scrapedAtMillis)
                                put("paragraphs", paraArr)
                                if (headingsArr.length() > 0) {
                                    put("detectedHeadings", headingsArr)
                                }
                            }
                        )
                    }
                    put("chapters", chaptersArr)

                    // Tự động đính kèm Mục lục ngay vào bản lưu tạm
                    val effectiveToc = checkpoint.autoTocEntries.ifEmpty {
                        WdeAutoTocBuilder.buildPreviewToc(checkpoint.chapters, checkpoint.bookTitle)
                    }
                    val tocArr = JSONArray()
                    effectiveToc.forEach { entry ->
                        tocArr.put(
                            JSONObject().apply {
                                put("index", entry.index)
                                put("title", entry.title)
                                put("sourceChapterIndex", entry.sourceChapterIndex)
                                put("paragraphIndex", entry.paragraphIndex)
                                put("kind", entry.kind)
                            }
                        )
                    }
                    put("autoTocEntries", tocArr)
                }

                val target = checkpointFile(context)
                val temp = File(target.parentFile, "$WDE_CHECKPOINT_FILE_NAME.tmp")
                temp.writeText(root.toString(), Charsets.UTF_8)
                if (target.exists()) {
                    target.delete()
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                true
            }.onFailure { err ->
                Log.e(CHECKPOINT_TAG, "Failed to save WDE checkpoint", err)
            }.getOrDefault(false)
        }
    }

    fun loadCheckpoint(context: Context): WdeScanCheckpoint? {
        return synchronized(ioLock) {
            val target = checkpointFile(context)
            if (!target.exists() || target.length() <= 16L) return@synchronized null
            runCatching {
                val raw = target.readText(Charsets.UTF_8)
                if (raw.isBlank()) return@runCatching null
                val obj = JSONObject(raw)

                val chaptersArr = obj.optJSONArray("chapters") ?: return@runCatching null
                val chapters = buildList {
                    for (i in 0 until chaptersArr.length()) {
                        val c = chaptersArr.optJSONObject(i) ?: continue
                        val paraArr = c.optJSONArray("paragraphs")
                        val paragraphs = buildList {
                            if (paraArr != null) {
                                for (p in 0 until paraArr.length()) {
                                    val line = paraArr.optString(p)
                                    if (line.isNotBlank()) add(line)
                                }
                            }
                        }
                        val headingsArr = c.optJSONArray("detectedHeadings")
                        val detectedHeadings = buildList {
                            if (headingsArr != null) {
                                for (hIdx in 0 until headingsArr.length()) {
                                    val hTxt = headingsArr.optString(hIdx).trim()
                                    if (hTxt.isNotEmpty()) add(hTxt)
                                }
                            }
                        }
                        if (paragraphs.isNotEmpty()) {
                            add(
                                WdeScrapedChapter(
                                    index = c.optInt("index", size),
                                    sourceUrl = c.optString("sourceUrl"),
                                    title = c.optString("title", "Chương ${size + 1}"),
                                    paragraphs = paragraphs,
                                    scrapedAtMillis = c.optLong("scrapedAtMillis", System.currentTimeMillis()),
                                    detectedHeadings = detectedHeadings
                                )
                            )
                        }
                    }
                }
                if (chapters.isEmpty()) return@runCatching null

                val visitedArr = obj.optJSONArray("visitedUrls")
                val visited = buildList {
                    if (visitedArr != null) {
                        for (i in 0 until visitedArr.length()) {
                            val u = visitedArr.optString(i).trim()
                            if (u.isNotEmpty()) add(u)
                        }
                    }
                }

                val cfgObj = obj.optJSONObject("config")
                val engineMode = runCatching {
                    WdeScanEngineMode.valueOf(cfgObj?.optString("engineMode").orEmpty())
                }.getOrDefault(WdeScanEngineMode.WEBVIEW_DIRECT_TURN)
                val rangeObj = cfgObj?.optJSONObject("sourceRangeConfig")
                val rangeMode = runCatching {
                    WdeCollectRangeMode.valueOf(rangeObj?.optString("mode").orEmpty())
                }.getOrDefault(WdeCollectRangeMode.ALL)
                val sourceRangeConfig = WdeCollectRangeConfig(
                    mode = rangeMode,
                    fromChapter = rangeObj?.optInt("fromChapter", 1)?.coerceAtLeast(1) ?: 1,
                    toChapter = rangeObj?.optInt("toChapter", 50)?.coerceAtLeast(1) ?: 50,
                    nextCount = rangeObj?.optInt("nextCount", 50)?.coerceIn(1, 2000) ?: 50
                )
                val turnMode = runCatching {
                    WdePageTurnMode.valueOf(cfgObj?.optString("turnMode").orEmpty())
                }.getOrDefault(WdePageTurnMode.AUTO)
                val unit = runCatching {
                    WdeScanUnit.valueOf(cfgObj?.optString("unit").orEmpty())
                }.getOrDefault(WdeScanUnit.CHAPTERS)
                val appendObj = cfgObj?.optJSONObject("appendTarget")
                val appendTarget = if (appendObj != null && appendObj.optString("bookId").isNotBlank()) {
                    WdeAppendTarget(
                        bookId = appendObj.optString("bookId"),
                        bookTitle = appendObj.optString("bookTitle"),
                        existingChapterCount = appendObj.optInt("existingChapterCount", 0)
                    )
                } else {
                    null
                }
                val config = WdeScanConfig(
                    engineMode = engineMode,
                    sourceRangeConfig = sourceRangeConfig,
                    turnMode = turnMode,
                    unit = unit,
                    targetCount = cfgObj?.optInt("targetCount", 50)?.coerceIn(1, 2000) ?: 50,
                    runInBackground = cfgObj?.optBoolean("runInBackground", false) ?: false,
                    appendTarget = appendTarget,
                    maxBackgroundMinutes = cfgObj?.optInt("maxBackgroundMinutes", 30)?.coerceAtLeast(0) ?: 30,
                    minPageDelayMs = cfgObj?.optLong("minPageDelayMs", 300L)?.coerceIn(200L, 3000L) ?: 300L,
                    turboModeEnabled = cfgObj?.optBoolean("turboModeEnabled", true) ?: true
                )

                val remainingArr = obj.optJSONArray("remainingChapterLinks")
                val remainingLinks = buildList {
                    if (remainingArr != null) {
                        for (i in 0 until remainingArr.length()) {
                            val l = remainingArr.optJSONObject(i) ?: continue
                            val u = l.optString("url").trim()
                            if (u.startsWith("http://") || u.startsWith("https://")) {
                                add(
                                    WdeChapterLink(
                                        index = l.optInt("index", size + 1),
                                        title = l.optString("title").trim().ifBlank { "Chương ${size + 1}" },
                                        url = u
                                    )
                                )
                            }
                        }
                    }
                }

                val resolvedBookTitle = obj.optString("bookTitle").trim().ifBlank { "Truyện Web EPUB" }
                val tocArr = obj.optJSONArray("autoTocEntries")
                val parsedAutoToc = buildList {
                    if (tocArr != null) {
                        for (tIdx in 0 until tocArr.length()) {
                            val tObj = tocArr.optJSONObject(tIdx) ?: continue
                            val tTitle = tObj.optString("title").trim()
                            if (tTitle.isNotEmpty()) {
                                add(
                                    WdeAutoTocItem(
                                        index = tObj.optInt("index", size),
                                        title = tTitle,
                                        sourceChapterIndex = tObj.optInt("sourceChapterIndex", size),
                                        paragraphIndex = tObj.optInt("paragraphIndex", 0),
                                        kind = tObj.optString("kind", "chapter").ifBlank { "chapter" }
                                    )
                                )
                            }
                        }
                    }
                }.ifEmpty {
                    WdeAutoTocBuilder.buildPreviewToc(chapters, resolvedBookTitle)
                }

                val fallbackResumeUrl = remainingLinks.firstOrNull()?.url
                    ?: chapters.lastOrNull()?.sourceUrl.orEmpty()
                WdeScanCheckpoint(
                    bookTitle = resolvedBookTitle,
                    bookAuthor = obj.optString("bookAuthor").trim().ifBlank { "Sưu tầm Web" },
                    bookGenre = obj.optString("bookGenre").trim(),
                    bookCoverUrl = obj.optString("bookCoverUrl").trim(),
                    resumeUrl = obj.optString("resumeUrl").trim().ifBlank { fallbackResumeUrl },
                    lastChapterTitle = obj.optString("lastChapterTitle").trim()
                        .ifBlank { chapters.lastOrNull()?.title.orEmpty() },
                    chapters = chapters,
                    visitedUrls = visited,
                    config = config,
                    savedAtMillis = obj.optLong("savedAtMillis", target.lastModified()),
                    stopReason = obj.optString("stopReason").trim(),
                    remainingChapterLinks = remainingLinks,
                    autoTocEntries = parsedAutoToc
                )
            }.onFailure { err ->
                Log.e(CHECKPOINT_TAG, "Failed to load WDE checkpoint", err)
            }.getOrNull()
        }
    }

    fun clearCheckpoint(context: Context) {
        synchronized(ioLock) {
            runCatching {
                val target = checkpointFile(context)
                if (target.exists()) target.delete()
                val temp = File(target.parentFile, "$WDE_CHECKPOINT_FILE_NAME.tmp")
                if (temp.exists()) temp.delete()
            }
        }
    }
}
