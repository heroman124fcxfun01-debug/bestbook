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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class DriveDownloadResult(
    val success: Boolean,
    val message: String,
    val bytesDownloaded: Long = 0L,
    val cancelled: Boolean = false
)

/**
 * Google Drive Cloud Sync & Backup provider:
 * - Authenticates via Google Sign-In (`play-services-auth`) with ONLY the non-sensitive
 *   `https://www.googleapis.com/auth/drive.file` scope (access limited strictly to files
 *   and folders created by this app; no client secret in code).
 * - Persists the OAuth access token encrypted in [CloudSyncCredentialStore]
 *   (`EncryptedSharedPreferences`) and clears it on sign-out.
 * - Supports nested app folders (e.g. `BookTiflo`, `BookTiflo/Bộ sưu tập/<Tên bộ>`),
 *   MD5/size inspection, cancellation-aware downloads, and Drive quota/network error mapping.
 * - Enforces a strict maximum download size (default 50 MB) on all downloads.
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

    fun buildSignInIntent(): Intent = signInClient.signInIntent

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
                CommonStatusCodes.NETWORK_ERROR -> "Mất kết nối mạng khi đăng nhập Google. Vui lòng kiểm tra Internet."
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Chưa khớp cấu hình OAuth Android (SHA-1 / package name) trên Google Cloud Console (mã lỗi 10)."
                else -> "Đăng nhập Google thất bại (mã lỗi ${e.statusCode})."
            }
            false to reason
        } catch (_: Throwable) {
            false to "Đăng nhập Google thất bại. Vui lòng thử lại."
        }
    }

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

    suspend fun testConnection(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext false to "Chưa đăng nhập Google."
        return@withContext try {
            val folderId = executeWithAuthRetryStrict(account) { token ->
                ensureSyncFolderId(token)
            } ?: return@withContext false to "Không thể tạo hoặc mở thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} trên Google Drive."
            credentialStore.googleSyncFolderId = folderId
            val email = account.email ?: credentialStore.googleAccountEmail ?: "Google Drive"
            true to "Kết nối Google Drive ổn định ($email) • Thư mục sẵn sàng."
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            false to mapDriveThrowableToVietnamese(t, "Kiểm tra kết nối Google Drive thất bại.")
        }
    }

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

    // -------------------------------------------------------------------------
    // Generic Folder-Path & Drive v3 Helpers (used by BookTiflo sync & collections)
    // -------------------------------------------------------------------------

    /**
     * Ensures a nested folder path (e.g. `["BookTiflo", "Bộ sưu tập", "Bộ A"]`) exists on Drive
     * under the app's `drive.file` scope. Returns Pair(leafFolderIdOrNull, vietnameseErrorOrNull).
     */
    suspend fun ensureFolderPath(segments: List<String>): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            val account = getAuthorizedAccount()
                ?: return@withContext null to "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
            val cleanSegments = segments.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanSegments.isEmpty()) {
                return@withContext null to "Đường dẫn thư mục Google Drive không hợp lệ."
            }
            return@withContext try {
                val leafId = executeWithAuthRetryStrict(account) { token ->
                    var parentId: String? = null
                    for (seg in cleanSegments) {
                        val nextId = findOrCreateSubfolder(token, parentId, seg)
                            ?: throw DriveApiException("Không thể tạo thư mục \"$seg\" trên Google Drive.")
                        parentId = nextId
                    }
                    parentId
                }
                leafId to null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                null to mapDriveThrowableToVietnamese(t, "Không thể mở thư mục trên Google Drive.")
            }
        }

    /**
     * Finds a nested folder path without creating missing folders.
     * Returns Pair(folderIdOrNull, vietnameseErrorOrNull). If not found cleanly, returns Pair(null, null).
     */
    suspend fun findFolderPath(segments: List<String>): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            val account = getAuthorizedAccount()
                ?: return@withContext null to "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
            val cleanSegments = segments.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanSegments.isEmpty()) return@withContext null to null
            return@withContext try {
                val leafId = executeWithAuthRetryStrict(account) { token ->
                    var parentId: String? = null
                    for (seg in cleanSegments) {
                        val found = findSubfolderId(token, parentId, seg) ?: return@executeWithAuthRetryStrict null
                        parentId = found
                    }
                    parentId
                }
                leafId to null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                null to mapDriveThrowableToVietnamese(t, "Không thể kiểm tra thư mục trên Google Drive.")
            }
        }

    /**
     * Lists children (files or subfolders) inside [folderId], including `size`, `md5Checksum`,
     * `modifiedTime`, and `isFolder`.
     */
    suspend fun listChildrenInFolder(
        folderId: String,
        foldersOnly: Boolean = false
    ): Pair<List<CloudFileItem>, String?> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext emptyList<CloudFileItem>() to "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
        if (folderId.isBlank()) return@withContext emptyList<CloudFileItem>() to null
        return@withContext try {
            val items = executeWithAuthRetryStrict(account) { token ->
                val mimeClause = if (foldersOnly) {
                    "mimeType = '$MIME_FOLDER'"
                } else {
                    "mimeType != '$MIME_FOLDER'"
                }
                val query = "'$folderId' in parents and trashed = false and $mimeClause"
                val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
                    .addQueryParameter("q", query)
                    .addQueryParameter("fields", "files(id,name,modifiedTime,size,md5Checksum,mimeType)")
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
                    checkDriveResponse(resp, "Không thể liệt kê dữ liệu trên Google Drive.")
                    parseDriveFilesList(resp.body?.string().orEmpty())
                }
            }
            items to null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emptyList<CloudFileItem>() to mapDriveThrowableToVietnamese(t, "Không thể liệt kê dữ liệu trên Google Drive.")
        }
    }

    /**
     * Finds a single non-folder file by exact name inside [folderId].
     */
    suspend fun findFileInFolder(
        folderId: String,
        remoteFileName: String
    ): Pair<CloudFileItem?, String?> = withContext(Dispatchers.IO) {
        val account = getAuthorizedAccount()
            ?: return@withContext null to "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
        val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
        return@withContext try {
            val item = executeWithAuthRetryStrict(account) { token ->
                findFileMetaInFolder(token, folderId, safeName)
            }
            item to null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            null to mapDriveThrowableToVietnamese(t, "Không thể tìm tệp trên Google Drive.")
        }
    }

    /**
     * Uploads [localFile] as [remoteFileName] inside [folderId], updating in-place if a file with
     * the same name already exists inside [folderId], or creating a new app-owned file otherwise.
     */
    suspend fun uploadOrUpdateFileInFolder(
        folderId: String,
        localFile: File,
        remoteFileName: String,
        contentMime: String? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!localFile.isFile || !localFile.canRead()) {
            return@withContext false to "Không thể đọc tệp cục bộ để tải lên."
        }
        val account = getAuthorizedAccount()
            ?: return@withContext false to "Chưa đăng nhập Google. Vui lòng đăng nhập trước."
        val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
        val mime = contentMime ?: guessMimeType(safeName)

        return@withContext try {
            executeWithAuthRetryStrict(account) { token ->
                val existingId = findFileMetaInFolder(token, folderId, safeName)?.remoteId
                if (existingId != null) {
                    val updateUrl = "$DRIVE_UPLOAD_ENDPOINT/$existingId".toHttpUrl().newBuilder()
                        .addQueryParameter("uploadType", "media")
                        .build()
                    val request = Request.Builder()
                        .url(updateUrl)
                        .header("Authorization", "Bearer $token")
                        .patch(localFile.asRequestBody(mime.toMediaType()))
                        .build()
                    httpClient.newCall(request).execute().use { resp ->
                        checkDriveResponse(resp, "Không thể cập nhật tệp $safeName lên Google Drive.")
                    }
                } else {
                    uploadNewFileInFolderStrict(token, folderId, localFile, safeName, mime)
                }
            }
            true to "Đã tải tệp $safeName lên Google Drive."
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            false to mapDriveThrowableToVietnamese(t, "Không thể tải tệp $safeName lên Google Drive.")
        }
    }

    // -------------------------------------------------------------------------
    // CloudSyncProvider Legacy Sync Methods (`MyBookReader_Sync`)
    // -------------------------------------------------------------------------

    override suspend fun listFiles(): List<CloudFileItem> = withContext(Dispatchers.IO) {
        executeWithAuthRetry { token ->
            val folderId = ensureSyncFolderId(token) ?: return@executeWithAuthRetry emptyList()
            val query = "'$folderId' in parents and trashed = false and mimeType != '$MIME_FOLDER'"
            val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name,modifiedTime,size,md5Checksum,mimeType)")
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
            executeWithAuthRetryStrict(account) { token ->
                val folderId = ensureSyncFolderId(token)
                    ?: throw DriveApiException("Không thể tạo thư mục sao lưu trên Google Drive.")
                uploadNewFileInFolderStrict(
                    token = token,
                    folderId = folderId,
                    localFile = localFile,
                    safeName = safeName,
                    contentMime = "application/json"
                )
            }
            true to "Đã tải tệp sao lưu $safeName lên Google Drive."
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            false to mapDriveThrowableToVietnamese(t, "Lỗi khi sao lưu lên Google Drive.")
        }
    }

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
                    .addQueryParameter("fields", "files(id,name,modifiedTime,size,md5Checksum,mimeType)")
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
                    checkDriveResponse(resp, "Không thể tìm tệp sao lưu trên Google Drive.")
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            null to mapDriveThrowableToVietnamese(t, "Không thể tìm tệp sao lưu trên Google Drive.")
        }
    }

    override suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val ctx = currentCoroutineContext()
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
                    maxBytes = MAX_DOWNLOAD_BYTES,
                    isCancelled = { !ctx.isActive }
                )
                result.success
            } ?: false
        }

    /**
     * Downloads a Drive file by its file ID while enforcing a strict maximum size limit
     * (default 50 MB) via metadata size check, Content-Length check, streaming byte cap,
     * and active coroutine cancellation check.
     */
    suspend fun downloadFileByIdWithLimit(
        fileId: String,
        destinationFile: File,
        maxBytes: Long = MAX_DOWNLOAD_BYTES
    ): DriveDownloadResult = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val account = getAuthorizedAccount()
            ?: return@withContext DriveDownloadResult(
                success = false,
                message = "Chưa đăng nhập Google. Vui lòng đăng nhập trước khi tải tệp."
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
                    val limitMb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
                    return@executeWithAuthRetryStrict DriveDownloadResult(
                        success = false,
                        message = "Tệp tải về vượt quá giới hạn dung lượng tối đa $limitMb MB."
                    )
                }
                downloadFileByIdInternal(
                    token = token,
                    fileId = fileId,
                    destinationFile = destinationFile,
                    maxBytes = maxBytes,
                    isCancelled = { !ctx.isActive }
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            DriveDownloadResult(
                success = false,
                message = mapDriveThrowableToVietnamese(t, "Không thể tải tệp từ Google Drive.")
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
        } catch (ce: CancellationException) {
            throw ce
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
            ?: throw DriveApiException("Không lấy được mã truy cập Google Drive. Vui lòng đăng nhập lại.")
        return try {
            block(token)
        } catch (_: UnauthorizedTokenException) {
            invalidateCachedToken(token)
            token = acquireAccessToken(account, forceRefresh = true)
                ?: throw DriveApiException("Phiên Google Drive đã hết hạn. Vui lòng đăng nhập lại.")
            block(token)
        }
    }

    private fun invalidateCachedToken(token: String) {
        runCatching { GoogleAuthUtil.clearToken(appContext, token) }
        credentialStore.googleAccessToken = null
        credentialStore.googleSyncFolderId = null
    }

    private fun findSubfolderId(token: String, parentId: String?, folderName: String): String? {
        val escaped = escapeDriveQueryValue(folderName)
        val parentClause = if (parentId.isNullOrBlank()) {
            "'root' in parents"
        } else {
            "'$parentId' in parents"
        }
        val query = "$parentClause and name = '$escaped' and mimeType = '$MIME_FOLDER' and trashed = false"
        val url = DRIVE_FILES_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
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
            checkDriveResponse(resp, "Không thể tìm thư mục $folderName trên Google Drive.")
            val root = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            root?.optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        }
    }

    private fun findOrCreateSubfolder(token: String, parentId: String?, folderName: String): String? {
        val existing = findSubfolderId(token, parentId, folderName)
        if (!existing.isNullOrBlank()) return existing

        val createPayload = JSONObject().apply {
            put("name", folderName)
            put("mimeType", MIME_FOLDER)
            if (!parentId.isNullOrBlank()) {
                put("parents", JSONArray().put(parentId))
            }
        }.toString()

        val createReq = Request.Builder()
            .url(DRIVE_FILES_ENDPOINT)
            .header("Authorization", "Bearer $token")
            .post(createPayload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()

        return httpClient.newCall(createReq).execute().use { resp ->
            checkDriveResponse(resp, "Không thể tạo thư mục $folderName trên Google Drive.")
            runCatching { JSONObject(resp.body?.string().orEmpty()).optString("id") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }
    }

    private fun uploadNewFileInFolder(
        token: String,
        folderId: String,
        localFile: File,
        safeName: String,
        contentMime: String
    ): Boolean {
        return try {
            uploadNewFileInFolderStrict(token, folderId, localFile, safeName, contentMime)
            true
        } catch (_: DriveApiException) {
            false
        }
    }

    private fun uploadNewFileInFolderStrict(
        token: String,
        folderId: String,
        localFile: File,
        safeName: String,
        contentMime: String
    ) {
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
            checkDriveResponse(resp, "Không thể tải tệp $safeName lên Google Drive.")
        }
    }

    private fun checkDriveResponse(resp: Response, fallbackVietnameseError: String) {
        if (resp.code == 401) throw UnauthorizedTokenException()
        if (resp.isSuccessful) return
        val errorBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
        val lowerBody = errorBody.lowercase(Locale.ROOT)
        if (resp.code == 507 ||
            lowerBody.contains("storagequotaexceeded") ||
            lowerBody.contains("quotaexceeded")
        ) {
            throw DriveQuotaExceededException()
        }
        if (resp.code == 403 && lowerBody.contains("insufficientpermissions")) {
            throw DriveApiException("Thiếu quyền Google Drive (drive.file). Vui lòng đăng xuất và đăng nhập lại.")
        }
        throw DriveApiException("$fallbackVietnameseError (HTTP ${resp.code}).")
    }

    private fun mapDriveThrowableToVietnamese(t: Throwable, fallback: String): String {
        return when (t) {
            is UserRecoverableAuthException ->
                "Google yêu cầu xác nhận lại quyền truy cập Drive. Vui lòng nhấn Đăng nhập Google."
            is DriveQuotaExceededException ->
                "Google Drive đã hết dung lượng lưu trữ. Vui lòng giải phóng dung lượng rồi thử lại."
            is DriveApiException -> t.message ?: fallback
            is UnknownHostException,
            is ConnectException,
            is SocketTimeoutException ->
                "Mất kết nối mạng hoặc kết nối Google Drive quá chậm. Vui lòng kiểm tra Internet."
            is IOException ->
                "Lỗi mạng khi giao tiếp với Google Drive. Vui lòng kiểm tra kết nối Internet."
            else -> fallback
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
        maxBytes: Long,
        isCancelled: () -> Boolean
    ): DriveDownloadResult {
        val downloadUrl = "$DRIVE_FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(downloadUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        val limitMb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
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
                    message = "Tệp tải về vượt quá giới hạn dung lượng tối đa $limitMb MB."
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
                            if (isCancelled()) {
                                throw DownloadCancelledException()
                            }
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
                if (isCancelled()) {
                    throw DownloadCancelledException()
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
            } catch (_: DownloadCancelledException) {
                DriveDownloadResult(
                    success = false,
                    message = "Đã hủy tải tệp từ Google Drive.",
                    cancelled = true
                )
            } catch (_: DownloadSizeLimitExceededException) {
                DriveDownloadResult(
                    success = false,
                    message = "Tệp tải về vượt quá giới hạn dung lượng tối đa $limitMb MB."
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
        val id = findOrCreateSubfolder(token, null, CloudSyncConstants.BOOKTIFLO_ROOT_FOLDER)
        if (!id.isNullOrBlank()) {
            credentialStore.googleSyncFolderId = id
        }
        return id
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
            .addQueryParameter("q", "'$folderId' in parents and name = '$escaped' and trashed = false and mimeType != '$MIME_FOLDER'")
            .addQueryParameter("fields", "files(id,name,modifiedTime,size,md5Checksum,mimeType)")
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
            val mimeType = obj.optString("mimeType").trim()
            result.add(
                CloudFileItem(
                    name = name,
                    modifiedTime = CloudSyncSecurity.parseCloudTimestamp(obj.optString("modifiedTime")),
                    sizeBytes = obj.optString("size").toLongOrNull() ?: 0L,
                    remoteId = obj.optString("id").takeIf { it.isNotBlank() },
                    md5Checksum = obj.optString("md5Checksum").takeIf { it.isNotBlank() },
                    isFolder = mimeType == MIME_FOLDER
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
            "txt" -> "text/plain"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private class UnauthorizedTokenException : RuntimeException()
    private class DownloadSizeLimitExceededException : RuntimeException()
    private class DownloadCancelledException : RuntimeException()
    private class DriveQuotaExceededException : RuntimeException()
    private class DriveApiException(message: String) : RuntimeException(message)

    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val MAX_DOWNLOAD_BYTES: Long = 50L * 1024L * 1024L // 50 MB
        const val MAX_JSON_DOWNLOAD_BYTES: Long = 10L * 1024L * 1024L // 10 MB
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
