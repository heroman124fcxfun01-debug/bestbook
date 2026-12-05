package com.example.wde

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bộ tải nền tốc độ cao cho PHẦN 7 (WDE):
 * - Dùng chung chính xác `User-Agent` và `Cookie` của `WebView` (cùng `Referer`).
 * - Chỉ lọc bỏ `<script>`, `<style>` và quảng cáo rác DOM, GIỮ NGUYÊN văn bản gốc (tuyệt đối KHÔNG qua CleanBook).
 */
object WdeFastChapterFetcher {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 14_000
    private const val MAX_COVER_BYTES = 4 * 1024 * 1024 // 4MB safety cap

    data class FetchedHtmlResult(
        val finalUrl: String,
        val html: String,
        val statusCode: Int
    )

    /**
     * Tải toàn bộ HTML của một URL bằng đúng Cookie + User-Agent của WebView.
     */
    suspend fun fetchHtmlWithWebViewSession(
        url: String,
        userAgent: String,
        referer: String = ""
    ): Result<FetchedHtmlResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cookieHeader = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
            val conn = Jsoup.connect(url)
                .userAgent(userAgent)
                .timeout(CONNECT_TIMEOUT_MS)
                .followRedirects(true)
                .ignoreHttpErrors(true)
                .maxBodySize(6 * 1024 * 1024)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7")
            if (cookieHeader.isNotBlank()) {
                conn.header("Cookie", cookieHeader)
            }
            if (referer.startsWith("http://") || referer.startsWith("https://")) {
                conn.referrer(referer)
            }
            val resp = conn.execute()
            val code = resp.statusCode()
            if (code >= 400) {
                throw IllegalStateException("HTTP $code")
            }
            val body = resp.body()
            if (isCloudflareOrCaptchaHtml(body)) {
                throw IllegalStateException("CLOUDFLARE_CHALLENGE")
            }
            FetchedHtmlResult(
                finalUrl = resp.url()?.toString().orEmpty().ifBlank { url },
                html = body,
                statusCode = code
            )
        }
    }

    /**
     * Tải và trích xuất nhanh một chương gốc (không qua CleanBook).
     */
    suspend fun fetchRawChapterFast(
        url: String,
        fallbackTitle: String,
        chapterIndex: Int,
        userAgent: String,
        referer: String = ""
    ): Result<CleanedWebChapter> = withContext(Dispatchers.IO) {
        fetchHtmlWithWebViewSession(url = url, userAgent = userAgent, referer = referer).mapCatching { fetched ->
            val extracted = WdeContentCleaner.extractRawChapterFast(
                fullPageHtml = fetched.html,
                baseUrl = fetched.finalUrl,
                fallbackTitle = fallbackTitle,
                chapterIndex = chapterIndex
            )
            if (extracted.paragraphs.isEmpty() || extracted.paragraphs.sumOf { it.length } < 50) {
                throw IllegalStateException("EMPTY_CHAPTER_CONTENT")
            }
            extracted
        }
    }

    /**
     * Tải trang Mục lục gốc để lấy toàn bộ danh sách link chương + tên truyện + tác giả + ảnh bìa.
     */
    suspend fun fetchTocStoryFast(
        tocUrl: String,
        userAgent: String,
        referer: String = ""
    ): Result<WdeDetectedStory> = withContext(Dispatchers.IO) {
        fetchHtmlWithWebViewSession(url = tocUrl, userAgent = userAgent, referer = referer).map { fetched ->
            WdeContentCleaner.extractStoryAndTocFromHtml(
                fullPageHtml = fetched.html,
                baseUrl = fetched.finalUrl
            )
        }
    }

    /**
     * Tải ảnh bìa gốc từ trang web (dùng chung User-Agent, Cookie và Referer của WebView để vượt chặn hotlink).
     */
    suspend fun downloadCoverBytes(
        coverUrl: String,
        userAgent: String,
        referer: String = ""
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (!coverUrl.startsWith("http://") && !coverUrl.startsWith("https://")) return@withContext null
        runCatching {
            val cookieHeader = runCatching { CookieManager.getInstance().getCookie(coverUrl).orEmpty() }.getOrDefault("")
            val conn = (URL(coverUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (cookieHeader.isNotBlank()) {
                    setRequestProperty("Cookie", cookieHeader)
                }
                if (referer.startsWith("http://") || referer.startsWith("https://")) {
                    setRequestProperty("Referer", referer)
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val buf = ByteArray(16 * 1024)
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_COVER_BYTES) return@runCatching null
                        out.write(buf, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                bytes.takeIf { it.size >= 256 }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun isCloudflareOrCaptchaHtml(html: String): Boolean {
        val sample = html.take(3500).lowercase()
        return sample.contains("cf-browser-verification") ||
            sample.contains("challenge-platform") ||
            sample.contains("just a moment...") ||
            sample.contains("verify you are human") ||
            sample.contains("checking your browser")
    }
}
