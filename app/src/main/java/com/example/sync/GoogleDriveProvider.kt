package com.example.sync

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Google Drive Cloud Sync provider:
 * - Authenticates via `play-services-auth` requesting ONLY the non-sensitive
 *   `https://www.googleapis.com/auth/drive.file` scope (access restricted exclusively
 *   to files & folders created or opened by this app).
 * - Communicates directly with Google Drive REST API v3 via OkHttp to manage the
 *   `MyBookReader_Sync` folder, upload, download, and list synced files.
 */
@Suppress("DEPRECATION")
class GoogleDriveProvider(
    private val context: Context,
    private val credentialStore: CloudSyncCredentialStore,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : CloudSyncProvider {

    private val appContext = context.applicationContext

    private val signInClient: GoogleSignInClient by lazy {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(SCOPE_DRIVE_FILE))
            .build()
        GoogleSignIn.getClient(appContext, gso)
    }

    /**
     * Builds the Google Sign-In Intent requesting only the lightweight `drive.file` scope.
     */
    fun buildSignInIntent(): Intent = signInClient.signInIntent

    /**
     * Handles the ActivityResult returned by [buildSignInIntent].
     * Returns Pair(success, Vietnamese status message).
     */
    fun handleSignInResult(data: Intent?): Pair<Boolean, String> {
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        return try {
            val account = task.getResult(ApiException::class.java)
            if (account == null) {
                false to "Không nhận được thông tin tài khoản Google."
            } else if (!GoogleSignIn.hasPermissions(account, Scope(SCOPE_DRIVE_FILE))) {
                false to "Bạn chưa cấp quyền tạo thư mục MyBookReader_Sync (drive.file) trên Google Drive."
            } else {
                val email = account.email.orEmpty().ifBlank { account.displayName.orEmpty().ifBlank { "Tài khoản Google" } }
                credentialStore.googleAccountEmail = email
                credentialStore.googleSyncFolderId = null
                credentialStore.activeProvider = CloudProviderType.GOOGLE_DRIVE
                true to "Đã kết nối Google Drive thành công ($email)."
            }
        } catch (e: ApiException) {
            val reason = when (e.statusCode) {
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED -> "Bạn đã hủy đăng nhập Google Drive."
                CommonStatusCodes.NETWORK_ERROR -> "Lỗi mạng khi đăng nhập Google Drive. Vui lòng kiểm tra kết nối Internet."
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Chưa cấu hình OAuth Android (SHA-1 / package name) trên Google Cloud Console cho ứng dụng này (mã lỗi 10)."
                else -> "Đăng nhập Google Drive thất bại (mã lỗi ${e.statusCode})."
            }
            false to reason
        } catch (t: Throwable) {
            false to "Lỗi đăng nhập Google Drive: ${t.message ?: "Không xác định"}"
        }
    }

    fun getSignedInEmail(): String? {
        val account = getAuthorizedAccount()
        return account?.email?.takeIf { it.isNotBlank() } ?: credentialStore.googleAccountEmail
    }

    override suspend fun isConnected(): Boolean = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount() ?: return@withContext false
        if (credentialStore.googleAccountEmail.isNullOrBlank() && !account.email.isNullOrBlank()) {
            credentialStore.googleAccountEmail = account.email
        }
        true
    }

    /**
     * Verifies real Drive API access by obtaining an OAuth access token and ensuring
     * the `MyBookReader_Sync` folder exists on Google Drive.
     */
    suspend fun testConnection(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext false to "Chưa đăng nhập Google Drive."
        return@withContext try {
            val token = acquireAccessToken(account)
                ?: return@withContext false to "Không lấy được mã truy cập Google Drive. Hãy đăng nhập lại."
            val folderId = ensureSyncFolderId(token)
                ?: return@withContext false to "Không thể tạo hoặc mở thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} trên Google Drive."
            credentialStore.googleSyncFolderId = folderId
            val email = account.email ?: credentialStore.googleAccountEmail ?: "Google Drive"
            true to "Kết nối Google Drive ổn định ($email) • Thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} sẵn sàng."
        } catch (e: UserRecoverableAuthException) {
            false to "Google yêu cầu xác nhận lại quyền truy cập Drive. Vui lòng nhấn Đăng nhập Google Drive."
        } catch (t: Throwable) {
            false to "Kiểm tra Google Drive thất bại: ${t.message ?: "Lỗi kết nối"}"
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        val account = GoogleSignIn.getLastSignedInAccount(appContext)
        if (account != null) {
            runCatching {
                val token = acquireAccessToken(account)
                if (!token.isNullOrBlank()) {
                    GoogleAuthUtil.clearToken(appContext, token)
                }
            }
        }
        runCatching {
            suspendCancellableCoroutine<Unit> { cont ->
                signInClient.signOut().addOnCompleteListener {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        credentialStore.clearGoogleDrive()
    }

    override suspend fun listFiles(): List<CloudFileItem> = withContext(Dispatchers.IO) {
        executeWithAuthRetry { token ->
            val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry emptyList()
            val query = "'$folderId' in parents and trashed = false and mimeType != '$MIME_FOLDER'"
            val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .addQueryParameter("spaces", "drive")
                .addQueryParameter("pageSize", "1000")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) throw UnauthorizedTokenException()
                if (!resp.isSuccessful) return@executeWithAuthRetry emptyList()
                val body = resp.body?.string().orEmpty()
                parseDriveFilesList(body)
            }
        } ?: emptyList()
    }

    override suspend fun uploadFile(localFile: File, remoteFileName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!localFile.isFile || !localFile.canRead()) return@withContext false
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)

            executeWithAuthRetry { token ->
                val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry false
                val existingId = findFileIdInFolder(token, folderId, safeName)
                val contentMime = guessMimeType(safeName)

                if (existingId != null) {
                    // Update existing file content in-place (preserves file ID & history)
                    val updateUrl = "$DRIVE_UPLOAD_ENDPOINT/$existingId".toHttpUrl().newBuilder()
                        .addQueryParameter("uploadType", "media")
                        .build()
                    val request = Request.Builder()
                        .url(updateUrl)
                        .header("Authorization", "Bearer $token")
                        .patch(localFile.asRequestBody(contentMime.toMediaType()))
                        .build()
                    httpClient.newCall(request).execute().use { resp ->
                        if (resp.code == 401) throw UnauthorizedTokenException()
                        resp.isSuccessful
                    }
                } else {
                    // Create new file inside `MyBookReader_Sync` via multipart/related
                    val metadataJson = JSONObject().apply {
                        put("name", safeName)
                        put("parents", JSONArray().put(folderId))
                    }.toString()

                    val multipartBody = MultipartBody.Builder()
                        .setType("multipart/related".toMediaType())
                        .addPart(metadataJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                        .addPart(localFile.asRequestBody(contentMime.toMediaType()))
                        .build()

                    val createUrl = DRIVE_UPLOAD_ENDPOINT.toHttpUrl().newBuilder()
                        .addQueryParameter("uploadType", "multipart")
                        .build()
                    val request = Request.Builder()
                        .url(createUrl)
                        .header("Authorization", "Bearer $token")
                        .post(multipartBody)
                        .build()

                    httpClient.newCall(request).execute().use { resp ->
                        if (resp.code == 401) throw UnauthorizedTokenException()
                        resp.isSuccessful
                    }
                }
            } ?: false
        }

    override suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            executeWithAuthRetry { token ->
                val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry false
                val fileId = findFileIdInFolder(token, folderId, safeName)
                    ?: return@executeWithAuthRetry false

                val downloadUrl = "$DRIVE_FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
                    .addQueryParameter("alt", "media")
                    .build()
                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    if (resp.code == 401) throw UnauthorizedTokenException()
                    if (!resp.isSuccessful) return@executeWithAuthRetry false
                    val bodyStream = resp.body?.byteStream() ?: return@executeWithAuthRetry false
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
            } ?: false
        }

    // -------------------------------------------------------------------------
    // Internal Google Drive REST API v3 Helpers
    // -------------------------------------------------------------------------

    private fun getAuthorizedAccount(): GoogleSignInAccount? {
        val account = GoogleSignIn.getLastSignedInAccount(appContext) ?: return null
        return if (GoogleSignIn.hasPermissions(account, Scope(SCOPE_DRIVE_FILE))) account else null
    }

    private fun acquireAccessToken(account: GoogleSignInAccount): String? {
        val androidAccount: Account = account.account
            ?: account.email?.takeIf { it.isNotBlank() }?.let { Account(it, "com.google") }
            ?: return null
        return GoogleAuthUtil.getToken(appContext, androidAccount, "oauth2:$SCOPE_DRIVE_FILE")
    }

    private inline fun <T> executeWithAuthRetry(block: (token: String) -> T): T? {
        val account = getAuthorizedAccount() ?: return null
        var token = runCatching { acquireAccessToken(account) }.getOrNull() ?: return null
        return try {
            block(token)
        } catch (_: UnauthorizedTokenException) {
            runCatching { GoogleAuthUtil.clearToken(appContext, token) }
            credentialStore.googleSyncFolderId = null
            token = runCatching { acquireAccessToken(account) }.getOrNull() ?: return null
            runCatching { block(token) }.getOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureSyncFolderId(token: String): String? {
        val cached = credentialStore.googleSyncFolderId
        if (!cached.isNullOrBlank() && verifyFolderStillActive(token, cached)) {
            return cached
        }

        val escapedName = escapeDriveQueryValue(CloudSyncConstants.SYNC_FOLDER_NAME)
        val searchUrl = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter(
                "q",
                "name = '$escapedName' and mimeType = '$MIME_FOLDER' and trashed = false"
            )
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("pageSize", "1")
            .build()

        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        httpClient.newCall(searchReq).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (resp.isSuccessful) {
                val root = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
                val files = root?.optJSONArray("files")
                if (files != null && files.length() > 0) {
                    val foundId = files.optJSONObject(0)?.optString("id").orEmpty()
                    if (foundId.isNotBlank()) {
                        credentialStore.googleSyncFolderId = foundId
                        return foundId
                    }
                }
            }
        }

        // Create `MyBookReader_Sync` folder
        val createPayload = JSONObject().apply {
            put("name", CloudSyncConstants.SYNC_FOLDER_NAME)
            put("mimeType", MIME_FOLDER)
        }.toString()

        val createReq = Request.Builder()
            .url(DRIVE_FILES_ENDPOINT)
            .header("Authorization", "Bearer $token")
            .post(createPayload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()

        httpClient.newCall(createReq).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (!resp.isSuccessful) return null
            val createdId = runCatching { JSONObject(resp.body?.string().orEmpty()).optString("id") }
                .getOrNull()
                .orEmpty()
            if (createdId.isNotBlank()) {
                credentialStore.googleSyncFolderId = createdId
                return createdId
            }
        }
        return null
    }

    private fun verifyFolderStillActive(token: String, folderId: String): Boolean {
        val url = "$DRIVE_FILES_ENDPOINT/$folderId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id,trashed")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (!resp.isSuccessful) return@use false
            val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            obj != null && !obj.optBoolean("trashed", false)
        }
    }

    private fun findFileIdInFolder(token: String, folderId: String, fileName: String): String? {
        val escaped = escapeDriveQueryValue(fileName)
        val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("q", "'$folderId' in parents and name = '$escaped' and trashed = false")
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("pageSize", "1")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (!resp.isSuccessful) return@use null
            val arr = runCatching { JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") }
                .getOrNull()
            arr?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        }
    }

    private fun parseDriveFilesList(jsonBody: String): List<CloudFileItem> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
        val files = root.optJSONArray("files") ?: return emptyList()
        val result = ArrayList<CloudFileItem>(files.length())
        for (i in 0 until files.length()) {
            val obj = files.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue
            result.add(
                CloudFileItem(
                    name = name,
                    modifiedTime = CloudSyncSecurity.parseCloudTimestamp(obj.optString("modifiedTime")),
                    sizeBytes = obj.optString("size").toLongOrNull() ?: 0L,
                    remoteId = obj.optString("id").takeIf { it.isNotBlank() }
                )
            )
        }
        return result
    }

    private fun escapeDriveQueryValue(value: String): String {
        return value.replace("\\", "\\\\").replace("'", "\\'")
    }

    private fun guessMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private class UnauthorizedTokenException : RuntimeException()

    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        private const val DRIVE_FILES_ENDPOINT = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files"
        private const val MIME_FOLDER = "application/vnd.google-apps.folder"

        private fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(90, TimeUnit.SECONDS)
                .build()
        }
    }
}
