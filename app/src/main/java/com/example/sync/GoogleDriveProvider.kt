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
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class DriveDownloadResult(
    val success: Boolean,
    val message: String,
    val bytesDownloaded: Long = 0L
)

/**
 * Google Drive Cloud Sync & Backup provider:
 * - Authenticates via Google Sign-In (`play-services-auth`) with ONLY the non-sensitive
 *   `https://www.googleapis.com/auth/drive.file` scope (access limited strictly to files
 *   and folders created by this app; no client secret in code).
 * - Persists the OAuth access token encrypted in [CloudSyncCredentialStore]
 *   (`EncryptedSharedPreferences`) and clears it on sign-out.
 * - Enforces a strict 50 MB maximum download size on all downloads from Google Drive.
 * - Never logs OAuth tokens, user emails, or file contents.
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
     * Builds the Google Sign-In Intent requesting only the `drive.file` scope.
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
                false to "Bạn chưa cấp quyền Google Drive (drive.file) cho ứng dụng."
            } else {
                val email = account.email.orEmpty().ifBlank {
                    account.displayName.orEmpty().ifBlank { "Tài khoản Google" }
                }
                credentialStore.googleAccountEmail = email
                credentialStore.googleAccessToken = null
                credentialStore.googleSyncFolderId = null
                credentialStore.activeProvider = CloudProviderType.GOOGLE_DRIVE
                true to "Đăng nhập Google thành công ($email)."
            }
        } catch (e: ApiException) {
            val reason = when (e.statusCode) {
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED -> "Bạn đã hủy đăng nhập Google."
                CommonStatusCodes.NETWORK_ERROR -> "Lỗi mạng khi đăng nhập Google. Vui lòng kiểm tra kết nối Internet."
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Chưa khớp cấu hình OAuth Android (SHA-1 / package name) trên Google Cloud Console (mã lỗi 10)."
                else -> "Đăng nhập Google thất bại (mã lỗi ${e.statusCode})."
            }
            false to reason
        } catch (_: Throwable) {
            false to "Đăng nhập Google thất bại. Vui lòng thử lại."
        }
    }

    /**
     * Fetches a fresh OAuth access token for the signed-in Google account and persists it
     * inside `EncryptedSharedPreferences` via [credentialStore].
     */
    suspend fun cacheAccessTokenAfterSignIn(): Boolean = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount() ?: return@withContext false
        val token = runCatching { acquireAccessToken(account, forceRefresh = true) }.getOrNull()
        !token.isNullOrBlank()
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
     * Verifies Drive API access by using/refreshing the encrypted OAuth token and ensuring
     * the app-owned `MyBookReader_Sync` folder exists on Google Drive.
     */
    suspend fun testConnection(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext false to "Chưa đăng nhập Google."
        return@withContext try {
            val folderId = executeWithAuthRetryStrict(account) { token ->
                ensureSyncFolderId(token)
            } ?: return@withContext false to "Không thể tạo hoặc mở thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} trên Google Drive."
            credentialStore.googleSyncFolderId = folderId
            val email = account.email ?: credentialStore.googleAccountEmail ?: "Google Drive"
            true to "Kết nối Google Drive ổn định ($email) • Thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} sẵn sàng."
        } catch (_: UserRecoverableAuthException) {
            false to "Google yêu cầu xác nhận lại quyền truy cập Drive. Vui lòng nhấn Đăng nhập Google."
        } catch (_: Throwable) {
            false to "Kiểm tra kết nối Google Drive thất bại. Vui lòng kiểm tra mạng và thử lại."
        }
    }

    /**
     * Signs out from Google Sign-In, invalidates any cached local OAuth token,
     * and wipes all Google credentials from `EncryptedSharedPreferences`.
     */
    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        val cachedToken = credentialStore.googleAccessToken
        credentialStore.clearGoogleDrive()
        if (!cachedToken.isNullOrBlank()) {
            runCatching { GoogleAuthUtil.clearToken(appContext, cachedToken) }
        }
        runCatching {
            suspendCancellableCoroutine<Unit> { cont ->
                signInClient.signOut().addOnCompleteListener {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        Unit
    }

    override suspend fun listFiles(): List<CloudFileItem> = withContext(Dispatchers.IO) {
        executeWithAuthRetry { token ->
            val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry emptyList()
            val query = "'$folderId' in parents and trashed = false and mimeType != '$MIME_FOLDER'"
            val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .addQueryParameter("spaces", "drive")
                .addQueryParameter("orderBy", "modifiedTime desc")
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
                    uploadNewFileInFolder(token, folderId, localFile, safeName, contentMime)
                }
            } ?: false
        }

    /**
     * Uploads a newly created JSON backup file into the app-owned `MyBookReader_Sync` folder
     * (`drive.file` scope) and returns Pair(success, Vietnamese message).
     */
    suspend fun uploadJsonBackupFile(
        localFile: File,
        remoteFileName: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!localFile.isFile || !localFile.canRead()) {
            return@withContext false to "Không thể đọc tệp JSON sao lưu cục bộ."
        }
        val account = getAuthorizedAccount()
            ?: return@withContext false to "Vui lòng đăng nhập Google trước khi sao lưu lên Drive."
        val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)

        return@withContext try {
            val uploaded = executeWithAuthRetryStrict(account) { token ->
                val folderId = ensureSyncFolderId(token)
                    ?: throw IllegalStateException("folder_unavailable")
                uploadNewFileInFolder(
                    token = token,
                    folderId = folderId,
                    localFile = localFile,
                    safeName = safeName,
                    contentMime = "application/json"
                )
            }
            if (uploaded) {
                true to "Đã tải tệp sao lưu $safeName lên Google Drive."
            } else {
                false to "Không thể tải tệp sao lưu lên Google Drive. Vui lòng thử lại."
            }
        } catch (_: UserRecoverableAuthException) {
            false to "Phiên Google Drive cần xác nhận lại quyền truy cập. Vui lòng nhấn Đăng nhập Google."
        } catch (_: Throwable) {
            false to "Lỗi kết nối khi sao lưu lên Google Drive. Vui lòng kiểm tra Internet và thử lại."
        }
    }

    /**
     * Finds the newest JSON backup file created by this app inside `MyBookReader_Sync`.
     * Returns Pair(latestFileOrNull, vietnameseErrorOrNull).
     */
    suspend fun findLatestJsonBackupFile(
        namePrefix: String
    ): Pair<CloudFileItem?, String?> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext null to "Vui lòng đăng nhập Google trước khi khôi phục từ Drive."
        return@withContext try {
            val latest = executeWithAuthRetryStrict(account) { token ->
                val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetryStrict null
                val escapedPrefix = escapeDriveQueryValue(namePrefix)
                val query = "'$folderId' in parents and trashed = false and name contains '$escapedPrefix' and mimeType != '$MIME_FOLDER'"
                val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
                    .addQueryParameter("q", query)
                    .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
                    .addQueryParameter("spaces", "drive")
                    .addQueryParameter("orderBy", "modifiedTime desc")
                    .addQueryParameter("pageSize", "10")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    if (resp.code == 401) throw UnauthorizedTokenException()
                    if (!resp.isSuccessful) return@executeWithAuthRetryStrict null
                    val files = parseDriveFilesList(resp.body?.string().orEmpty())
                    files.firstOrNull { item ->
                        item.name.startsWith(namePrefix) &&
                            item.name.lowercase(Locale.ROOT).endsWith(".json")
                    }
                }
            }
            if (latest == null) {
                null to "Không tìm thấy bản sao lưu JSON nào trên Google Drive."
            } else {
                latest to null
            }
        } catch (_: UserRecoverableAuthException) {
            null to "Phiên Google Drive cần xác nhận lại quyền truy cập. Vui lòng nhấn Đăng nhập Google."
        } catch (_: Throwable) {
            null to "Không thể tìm tệp sao lưu trên Google Drive. Vui lòng kiểm tra mạng và thử lại."
        }
    }

    override suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            executeWithAuthRetry { token ->
                val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry false
                val fileMeta = findFileMetaInFolder(token, folderId, safeName)
                    ?: return@executeWithAuthRetry false
                if (fileMeta.sizeBytes > MAX_DOWNLOAD_BYTES) {
                    return@executeWithAuthRetry false
                }
                val result = downloadFileByIdInternal(
                    token = token,
                    fileId = fileMeta.remoteId ?: return@executeWithAuthRetry false,
                    destinationFile = destinationFile,
                    maxBytes = MAX_DOWNLOAD_BYTES
                )
                result.success
            } ?: false
        }

    /**
     * Downloads a Drive file by its file ID while enforcing a strict maximum size limit
     * (default 50 MB) via metadata size check, Content-Length check, and streaming byte cap.
     */
    suspend fun downloadFileByIdWithLimit(
        fileId: String,
        destinationFile: File,
        maxBytes: Long = MAX_DOWNLOAD_BYTES
    ): DriveDownloadResult = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext DriveDownloadResult(
                success = false,
                message = "Vui lòng đăng nhập Google trước khi tải tệp từ Drive."
            )
        if (fileId.isBlank()) {
            return@withContext DriveDownloadResult(
                success = false,
                message = "Mã tệp trên Google Drive không hợp lệ."
            )
        }
        return@withContext try {
            executeWithAuthRetryStrict(account) { token ->
                val declaredSize = fetchFileSizeBytes(token, fileId)
                if (declaredSize != null && declaredSize > maxBytes) {
                    return@executeWithAuthRetryStrict DriveDownloadResult(
                        success = false,
                        message = "Tệp sao lưu vượt quá giới hạn dung lượng tối đa 50 MB."
                    )
                }
                downloadFileByIdInternal(token, fileId, destinationFile, maxBytes)
            }
        } catch (_: UserRecoverableAuthException) {
            DriveDownloadResult(
                success = false,
                message = "Google yêu cầu xác nhận lại quyền truy cập Drive. Vui lòng nhấn Đăng nhập Google."
            )
        } catch (_: Throwable) {
            DriveDownloadResult(
                success = false,
                message = "Lỗi kết nối khi tải tệp từ Google Drive. Vui lòng kiểm tra mạng và thử lại."
            )
        }
    }

    // -------------------------------------------------------------------------
    // Internal Google Drive REST API v3 Helpers
    // -------------------------------------------------------------------------

    private fun getAuthorizedAccount(): GoogleSignInAccount? {
        val account = GoogleSignIn.getLastSignedInAccount(appContext) ?: return null
        return if (GoogleSignIn.hasPermissions(account, Scope(SCOPE_DRIVE_FILE))) account else null
    }

    private fun acquireAccessToken(
        account: GoogleSignInAccount,
        forceRefresh: Boolean = false
    ): String? {
        if (!forceRefresh) {
            val cached = credentialStore.googleAccessToken
            if (!cached.isNullOrBlank()) {
                return cached
            }
        }
        val androidAccount: Account = account.account
            ?: account.email?.takeIf { it.isNotBlank() }?.let { Account(it, "com.google") }
            ?: return null
        val freshToken = GoogleAuthUtil.getToken(appContext, androidAccount, "oauth2:$SCOPE_DRIVE_FILE")
        if (!freshToken.isNullOrBlank()) {
            credentialStore.googleAccessToken = freshToken
        }
        return freshToken
    }

    private inline fun <T> executeWithAuthRetry(block: (token: String) -> T): T? {
        val account = getAuthorizedAccount() ?: return null
        var token = runCatching { acquireAccessToken(account, forceRefresh = false) }.getOrNull() ?: return null
        return try {
            block(token)
        } catch (_: UnauthorizedTokenException) {
            invalidateCachedToken(token)
            token = runCatching { acquireAccessToken(account, forceRefresh = true) }.getOrNull() ?: return null
            runCatching { block(token) }.getOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private inline fun <T> executeWithAuthRetryStrict(
        account: GoogleSignInAccount,
        block: (token: String) -> T
    ): T {
        var token = acquireAccessToken(account, forceRefresh = false)
            ?: throw IllegalStateException("missing_access_token")
        return try {
            block(token)
        } catch (_: UnauthorizedTokenException) {
            invalidateCachedToken(token)
            token = acquireAccessToken(account, forceRefresh = true)
                ?: throw IllegalStateException("missing_access_token")
            block(token)
        }
    }

    private fun invalidateCachedToken(token: String) {
        runCatching { GoogleAuthUtil.clearToken(appContext, token) }
        credentialStore.googleAccessToken = null
        credentialStore.googleSyncFolderId = null
    }

    private fun uploadNewFileInFolder(
        token: String,
        folderId: String,
        localFile: File,
        safeName: String,
        contentMime: String
    ): Boolean {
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

        return httpClient.newCall(request).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            resp.isSuccessful
        }
    }

    private fun fetchFileSizeBytes(token: String, fileId: String): Long? {
        val url = "$DRIVE_FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "size")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (!resp.isSuccessful) return@use null
            val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            obj?.optString("size")?.toLongOrNull()
        }
    }

    private fun downloadFileByIdInternal(
        token: String,
        fileId: String,
        destinationFile: File,
        maxBytes: Long
    ): DriveDownloadResult {
        val downloadUrl = "$DRIVE_FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(downloadUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        return httpClient.newCall(request).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedTokenException()
            if (!resp.isSuccessful) {
                return@use DriveDownloadResult(
                    success = false,
                    message = "Không thể tải tệp từ Google Drive (HTTP ${resp.code})."
                )
            }
            val contentLength = resp.header("Content-Length")?.toLongOrNull()
            if (contentLength != null && contentLength > maxBytes) {
                return@use DriveDownloadResult(
                    success = false,
                    message = "Tệp sao lưu vượt quá giới hạn dung lượng tối đa 50 MB."
                )
            }
            val bodyStream = resp.body?.byteStream() ?: return@use DriveDownloadResult(
                success = false,
                message = "Phản hồi tải tệp từ Google Drive bị rỗng."
            )

            destinationFile.parentFile?.mkdirs()
            val tmpFile = File(destinationFile.parentFile, "${destinationFile.name}.tmp")
            var totalRead = 0L
            try {
                bodyStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalRead += read
                            if (totalRead > maxBytes) {
                                throw DownloadSizeLimitExceededException()
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (destinationFile.exists()) destinationFile.delete()
                val renamed = tmpFile.renameTo(destinationFile)
                if (!renamed) {
                    return@use DriveDownloadResult(
                        success = false,
                        message = "Không thể lưu tệp tải về vào bộ nhớ tạm."
                    )
                }
                DriveDownloadResult(
                    success = true,
                    message = "Tải tệp từ Google Drive thành công.",
                    bytesDownloaded = totalRead
                )
            } catch (_: DownloadSizeLimitExceededException) {
                DriveDownloadResult(
                    success = false,
                    message = "Tệp sao lưu vượt quá giới hạn dung lượng tối đa 50 MB."
                )
            } finally {
                if (tmpFile.exists()) tmpFile.delete()
            }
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
        return findFileMetaInFolder(token, folderId, fileName)?.remoteId
    }

    private fun findFileMetaInFolder(token: String, folderId: String, fileName: String): CloudFileItem? {
        val escaped = escapeDriveQueryValue(fileName)
        val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("q", "'$folderId' in parents and name = '$escaped' and trashed = false")
            .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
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
            parseDriveFilesList(resp.body?.string().orEmpty()).firstOrNull()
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
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private class UnauthorizedTokenException : RuntimeException()
    private class DownloadSizeLimitExceededException : RuntimeException()

    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val MAX_DOWNLOAD_BYTES: Long = 50L * 1024L * 1024L // 50 MB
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
