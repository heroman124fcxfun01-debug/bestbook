package com.example.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * WebDAV Cloud Sync provider using OkHttp with Basic Auth:
 * - Creates the `MyBookReader_Sync` directory via `MKCOL`
 * - Uploads files via `PUT`
 * - Downloads files via `GET`
 * - Lists files via `PROPFIND` (Depth: 1) parsed safely with [XmlPullParser] (XXE-safe)
 */
class WebDavProvider(
    private val credentialStore: CloudSyncCredentialStore,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : CloudSyncProvider {

    data class WebDavConfig(
        val serverUrl: String,
        val username: String,
        val password: String
    )

    fun loadSavedConfig(): WebDavConfig {
        return WebDavConfig(
            serverUrl = credentialStore.webDavUrl,
            username = credentialStore.webDavUsername,
            password = credentialStore.webDavPassword
        )
    }

    /**
     * Validates and saves WebDAV credentials into [CloudSyncCredentialStore], then verifies
     * connectivity via `PROPFIND` + `MKCOL`.
     */
    suspend fun testAndSaveConnection(
        rawServerUrl: String,
        username: String,
        password: String,
        persistOnSuccess: Boolean = true
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (normalizedUrl, securityWarning) = try {
            CloudSyncSecurity.validateAndNormalizeWebDavUrl(rawServerUrl)
        } catch (e: IllegalArgumentException) {
            return@withContext false to (e.message ?: "URL WebDAV không hợp lệ.")
        }

        val trimmedUser = username.trim()
        if (trimmedUser.isEmpty() || password.isEmpty()) {
            return@withContext false to "Vui lòng nhập đầy đủ Tên đăng nhập và Mật khẩu WebDAV."
        }

        val config = WebDavConfig(normalizedUrl, trimmedUser, password)
        val probeResult = probeServer(config)
        if (!probeResult.first) {
            return@withContext probeResult
        }

        val folderOk = ensureSyncFolder(config)
        if (!folderOk) {
            return@withContext false to "Đăng nhập WebDAV thành công nhưng không thể tạo thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} (kiểm tra quyền ghi MKCOL)."
        }

        if (persistOnSuccess) {
            credentialStore.webDavUrl = normalizedUrl
            credentialStore.webDavUsername = trimmedUser
            credentialStore.webDavPassword = password
            credentialStore.webDavConnected = true
            credentialStore.activeProvider = CloudProviderType.WEBDAV
        }

        val successMsg = buildString {
            append("Kết nối WebDAV thành công! Thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} đã sẵn sàng.")
            if (!securityWarning.isNullOrBlank()) {
                append("\n")
                append(securityWarning)
            }
        }
        true to successMsg
    }

    override suspend fun isConnected(): Boolean = withContext(Dispatchers.IO) {
        val cfg = getActiveConfigOrNull() ?: return@withContext false
        credentialStore.webDavConnected && cfg.serverUrl.isNotBlank()
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        credentialStore.clearWebDav()
    }

    override suspend fun listFiles(): List<CloudFileItem> = withContext(Dispatchers.IO) {
        val cfg = getActiveConfigOrNull() ?: return@withContext emptyList()
        ensureSyncFolder(cfg)
        val folderUrl = buildSyncFolderUrl(cfg.serverUrl)

        val request = Request.Builder()
            .url(folderUrl)
            .header("Authorization", buildBasicAuthHeader(cfg))
            .header("Depth", "1")
            .method(
                "PROPFIND",
                PROPFIND_XML_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType())
            )
            .build()

        return@withContext runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code !in listOf(200, 207)) return@use emptyList()
                val xml = resp.body?.string().orEmpty()
                parsePropfindXml(xml)
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun uploadFile(localFile: File, remoteFileName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!localFile.isFile || !localFile.canRead()) return@withContext false
            val cfg = getActiveConfigOrNull() ?: return@withContext false
            if (!ensureSyncFolder(cfg)) return@withContext false

            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            val targetUrl = buildSyncFolderUrl(cfg.serverUrl) + encodePathSegment(safeName)
            val contentMime = when (safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                "epub" -> "application/epub+zip"
                "pdf" -> "application/pdf"
                "json" -> "application/json; charset=utf-8"
                else -> "application/octet-stream"
            }

            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", buildBasicAuthHeader(cfg))
                .put(localFile.asRequestBody(contentMime.toMediaType()))
                .build()

            return@withContext runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    resp.isSuccessful || resp.code == 201 || resp.code == 204
                }
            }.getOrDefault(false)
        }

    override suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val cfg = getActiveConfigOrNull() ?: return@withContext false
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            val targetUrl = buildSyncFolderUrl(cfg.serverUrl) + encodePathSegment(safeName)

            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", buildBasicAuthHeader(cfg))
                .get()
                .build()

            return@withContext runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val bodyStream = resp.body?.byteStream() ?: return@use false
                    destinationFile.parentFile?.mkdirs()
                    val tmpFile = File(destinationFile.parentFile, "${destinationFile.name}.tmp")
                    try {
                        bodyStream.use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                input.copyTo(output, bufferSize = 16 * 1024)
                            }
                        }
                        if (destinationFile.exists()) destinationFile.delete()
                        tmpFile.renameTo(destinationFile)
                    } finally {
                        if (tmpFile.exists()) tmpFile.delete()
                    }
                }
            }.getOrDefault(false)
        }

    // -------------------------------------------------------------------------
    // Internal WebDAV Protocol Helpers (MKCOL / PROPFIND / XML Parsing)
    // -------------------------------------------------------------------------

    private fun getActiveConfigOrNull(): WebDavConfig? {
        val url = credentialStore.webDavUrl
        val user = credentialStore.webDavUsername
        val pass = credentialStore.webDavPassword
        if (url.isBlank() || user.isBlank() || pass.isEmpty()) return null
        return WebDavConfig(url, user, pass)
    }

    private fun buildBasicAuthHeader(cfg: WebDavConfig): String {
        return Credentials.basic(cfg.username, cfg.password, Charsets.UTF_8)
    }

    private fun buildSyncFolderUrl(normalizedBaseUrl: String): String {
        val base = normalizedBaseUrl.trimEnd('/')
        return if (base.endsWith("/${CloudSyncConstants.SYNC_FOLDER_NAME}", ignoreCase = true)) {
            "$base/"
        } else {
            "$base/${CloudSyncConstants.SYNC_FOLDER_NAME}/"
        }
    }

    private fun probeServer(cfg: WebDavConfig): Pair<Boolean, String> {
        val request = Request.Builder()
            .url(cfg.serverUrl)
            .header("Authorization", buildBasicAuthHeader(cfg))
            .header("Depth", "0")
            .method(
                "PROPFIND",
                PROPFIND_XML_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType())
            )
            .build()

        return try {
            httpClient.newCall(request).execute().use { resp ->
                when (resp.code) {
                    200, 207 -> true to "OK"
                    401 -> false to "Sai Tên đăng nhập hoặc Mật khẩu WebDAV (HTTP 401)."
                    403 -> false to "Tài khoản không có quyền truy cập thư mục WebDAV này (HTTP 403)."
                    404 -> false to "Không tìm thấy đường dẫn WebDAV trên máy chủ (HTTP 404). Hãy kiểm tra lại URL."
                    405 -> false to "Máy chủ không hỗ trợ giao thức WebDAV PROPFIND tại URL này (HTTP 405)."
                    else -> false to "Máy chủ WebDAV phản hồi lỗi HTTP ${resp.code}."
                }
            }
        } catch (t: Throwable) {
            false to "Không thể kết nối tới máy chủ WebDAV: ${t.message ?: "Kiểm tra URL và mạng"}"
        }
    }

    private fun ensureSyncFolder(cfg: WebDavConfig): Boolean {
        val folderUrl = buildSyncFolderUrl(cfg.serverUrl)
        val mkcolReq = Request.Builder()
            .url(folderUrl)
            .header("Authorization", buildBasicAuthHeader(cfg))
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .build()

        return runCatching {
            httpClient.newCall(mkcolReq).execute().use { resp ->
                // 201 Created, 405 Already Exists (standard RFC 4918), 200/204/301
                resp.code in listOf(200, 201, 204, 301, 302, 405)
            }
        }.getOrDefault(false)
    }

    private fun encodePathSegment(fileName: String): String {
        return URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
    }

    /**
     * Parses WebDAV `PROPFIND` multistatus XML using [XmlPullParser] with DOCDECL disabled
     * (prevents XXE attacks from untrusted WebDAV servers).
     */
    internal fun parsePropfindXml(xml: String): List<CloudFileItem> {
        if (xml.isBlank()) return emptyList()
        val results = mutableListOf<CloudFileItem>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var inResponse = false
            var inResourceType = false
            var isCollection = false
            var href = ""
            var displayName = ""
            var lastModified = ""
            var contentLength = 0L
            var currentTag = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val local = parser.name?.lowercase(Locale.ROOT).orEmpty()
                        currentTag = local
                        when (local) {
                            "response" -> {
                                inResponse = true
                                inResourceType = false
                                isCollection = false
                                href = ""
                                displayName = ""
                                lastModified = ""
                                contentLength = 0L
                            }
                            "resourcetype" -> if (inResponse) inResourceType = true
                            "collection" -> if (inResourceType) isCollection = true
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inResponse) {
                            val text = parser.text?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                when (currentTag) {
                                    "href" -> href += text
                                    "displayname" -> displayName += text
                                    "getlastmodified" -> lastModified += text
                                    "getcontentlength" -> contentLength = text.toLongOrNull() ?: contentLength
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val local = parser.name?.lowercase(Locale.ROOT).orEmpty()
                        if (local == "resourcetype") {
                            inResourceType = false
                        } else if (local == "response" && inResponse) {
                            inResponse = false
                            if (!isCollection) {
                                val resolvedName = extractFileNameFromWebDavEntry(href, displayName)
                                if (resolvedName.isNotEmpty() &&
                                    !resolvedName.equals(CloudSyncConstants.SYNC_FOLDER_NAME, ignoreCase = true)
                                ) {
                                    results.add(
                                        CloudFileItem(
                                            name = resolvedName,
                                            modifiedTime = CloudSyncSecurity.parseCloudTimestamp(lastModified),
                                            sizeBytes = contentLength,
                                            remoteId = href.takeIf { it.isNotBlank() }
                                        )
                                    )
                                }
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        }
        return results
    }

    private fun extractFileNameFromWebDavEntry(href: String, displayName: String): String {
        val cleanDisplay = displayName.trim()
        if (cleanDisplay.isNotEmpty() && !cleanDisplay.contains('/')) {
            return cleanDisplay
        }
        val trimmedHref = href.trim().trimEnd('/')
        val segment = trimmedHref.substringAfterLast('/')
        if (segment.isBlank()) return ""
        return runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
    }

    companion object {
        private val PROPFIND_XML_BODY = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:getlastmodified/>
                <d:getcontentlength/>
                <d:resourcetype/>
              </d:prop>
            </d:propfind>
        """.trimIndent()

        private fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(90, TimeUnit.SECONDS)
                .build()
        }
    }
}
