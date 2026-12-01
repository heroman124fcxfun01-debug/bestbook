package com.example.sync

import android.content.Context
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.CreateFolderErrorException
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.ListFolderErrorException
import com.dropbox.core.v2.files.WriteMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Dropbox Cloud Sync provider using `com.dropbox.core:dropbox-core-sdk` + `dropbox-android-sdk`
 * with OAuth2 PKCE flow and App Folder scoped access (`MyBookReader_Sync`).
 *
 * Replace [DROPBOX_APP_KEY] below (and `db-YOUR_DROPBOX_APP_KEY` in `AndroidManifest.xml`)
 * with your Dropbox App Console key.
 */
class DropboxProvider(
    private val credentialStore: CloudSyncCredentialStore
) : CloudSyncProvider {

    private val requestConfig: DbxRequestConfig by lazy {
        DbxRequestConfig.newBuilder(CLIENT_IDENTIFIER).build()
    }

    fun isAppKeyConfigured(): Boolean {
        return DROPBOX_APP_KEY.isNotBlank() && DROPBOX_APP_KEY != PLACEHOLDER_APP_KEY
    }

    fun getAccountLabel(): String? = credentialStore.dropboxAccountLabel

    /**
     * Launches Dropbox OAuth2 PKCE authentication via `com.dropbox.core.android.AuthActivity`.
     * Returns Pair(launchedSuccessfully, Vietnamese status message).
     */
    fun startOAuth2PKCE(context: Context): Pair<Boolean, String> {
        if (!isAppKeyConfigured()) {
            return false to "Chưa điền khóa Dropbox App Key. Hãy thay hằng số DROPBOX_APP_KEY trong DropboxProvider.kt và scheme db-... trong AndroidManifest.xml."
        }
        return try {
            val scopes = listOf(
                "account_info.read",
                "files.metadata.read",
                "files.content.read",
                "files.content.write"
            )
            Auth.startOAuth2PKCE(context, DROPBOX_APP_KEY, requestConfig, scopes)
            true to "Đang mở trang xác thực Dropbox (OAuth2 PKCE)..."
        } catch (t: Throwable) {
            false to "Không thể khởi chạy đăng nhập Dropbox: ${t.message ?: "Lỗi không xác định"}"
        }
    }

    /**
     * Must be called when the host Activity resumes after Dropbox OAuth2 PKCE completes.
     * Persists the returned [DbxCredential] encrypted in [CloudSyncCredentialStore].
     */
    suspend fun consumePendingAuthResult(): Pair<Boolean, String>? = withContext(Dispatchers.IO) {
        val credential = runCatching { Auth.getDbxCredential() }.getOrNull() ?: return@withContext null
        val serialized = runCatching { DbxCredential.Writer.writeToString(credential) }.getOrNull()
        if (serialized.isNullOrBlank()) {
            return@withContext false to "Không thể lưu phiên đăng nhập Dropbox."
        }
        credentialStore.dropboxCredentialJson = serialized
        credentialStore.activeProvider = CloudProviderType.DROPBOX

        val label = runCatching {
            val client = DbxClientV2(requestConfig, credential)
            ensureSyncFolder(client)
            val account = client.users().currentAccount
            account.email?.takeIf { it.isNotBlank() } ?: account.name?.displayName
        }.getOrNull() ?: "Dropbox App Folder"
        credentialStore.dropboxAccountLabel = label
        true to "Đã kết nối Dropbox thành công ($label)."
    }

    override suspend fun isConnected(): Boolean = withContext(Dispatchers.IO) {
        loadClient() != null
    }

    suspend fun testConnection(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isAppKeyConfigured()) {
            return@withContext false to "DROPBOX_APP_KEY đang ở giá trị mẫu ($PLACEHOLDER_APP_KEY). Vui lòng điền App Key thật từ Dropbox Developers."
        }
        val client = loadClient()
            ?: return@withContext false to "Chưa đăng nhập tài khoản Dropbox."
        return@withContext try {
            ensureSyncFolder(client)
            val accountName = runCatching {
                val acc = client.users().currentAccount
                acc.email?.takeIf { it.isNotBlank() } ?: acc.name?.displayName
            }.getOrNull() ?: credentialStore.dropboxAccountLabel ?: "Dropbox App Folder"
            credentialStore.dropboxAccountLabel = accountName
            true to "Kết nối Dropbox ổn định ($accountName) • Thư mục /${CloudSyncConstants.SYNC_FOLDER_NAME} sẵn sàng."
        } catch (t: Throwable) {
            false to "Kiểm tra kết nối Dropbox thất bại: ${t.message ?: "Token hết hạn hoặc lỗi mạng"}"
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        val client = loadClient()
        if (client != null) {
            runCatching { client.auth().tokenRevoke() }
        }
        credentialStore.clearDropbox()
    }

    override suspend fun listFiles(): List<CloudFileItem> = withContext(Dispatchers.IO) {
        val client = loadClient() ?: return@withContext emptyList()
        return@withContext runCatching {
            ensureSyncFolder(client)
            val items = mutableListOf<CloudFileItem>()
            var result = try {
                client.files().listFolder(REMOTE_SYNC_FOLDER_PATH)
            } catch (e: ListFolderErrorException) {
                if (e.errorValue?.isPath == true) return@runCatching emptyList()
                throw e
            }
            while (true) {
                for (entry in result.entries) {
                    if (entry is FileMetadata) {
                        items.add(
                            CloudFileItem(
                                name = entry.name,
                                modifiedTime = entry.serverModified?.time ?: 0L,
                                sizeBytes = entry.size,
                                remoteId = entry.id
                            )
                        )
                    }
                }
                if (!result.hasMore) break
                result = client.files().listFolderContinue(result.cursor)
            }
            items
        }.getOrDefault(emptyList())
    }

    override suspend fun uploadFile(localFile: File, remoteFileName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!localFile.isFile || !localFile.canRead()) return@withContext false
            val client = loadClient() ?: return@withContext false
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            val remotePath = "$REMOTE_SYNC_FOLDER_PATH/$safeName"
            return@withContext runCatching {
                ensureSyncFolder(client)
                FileInputStream(localFile).use { input ->
                    client.files()
                        .uploadBuilder(remotePath)
                        .withMode(WriteMode.OVERWRITE)
                        .uploadAndFinish(input)
                }
                true
            }.getOrDefault(false)
        }

    override suspend fun downloadFile(remoteFileName: String, destinationFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val client = loadClient() ?: return@withContext false
            val safeName = CloudSyncSecurity.sanitizeFileName(remoteFileName)
            val remotePath = "$REMOTE_SYNC_FOLDER_PATH/$safeName"
            return@withContext runCatching {
                destinationFile.parentFile?.mkdirs()
                val tmpFile = File(destinationFile.parentFile, "${destinationFile.name}.tmp")
                try {
                    FileOutputStream(tmpFile).use { output ->
                        client.files().download(remotePath).download(output)
                    }
                    if (destinationFile.exists()) destinationFile.delete()
                    tmpFile.renameTo(destinationFile)
                } finally {
                    if (tmpFile.exists()) tmpFile.delete()
                }
            }.getOrDefault(false)
        }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private fun loadClient(): DbxClientV2? {
        val rawJson = credentialStore.dropboxCredentialJson ?: return null
        val credential = runCatching { DbxCredential.Reader.readFully(rawJson) }.getOrNull()
            ?: return null
        return DbxClientV2(requestConfig, credential)
    }

    private fun ensureSyncFolder(client: DbxClientV2) {
        try {
            client.files().createFolderV2(REMOTE_SYNC_FOLDER_PATH)
        } catch (e: CreateFolderErrorException) {
            // Ignore conflict when `/MyBookReader_Sync` already exists
            if (e.errorValue?.pathValue?.isConflict != true) {
                throw e
            }
        }
    }

    companion object {
        const val DROPBOX_APP_KEY = "YOUR_DROPBOX_APP_KEY"
        private const val PLACEHOLDER_APP_KEY = "YOUR_DROPBOX_APP_KEY"
        private const val CLIENT_IDENTIFIER = "CleanbookReader/2.0"
        private const val REMOTE_SYNC_FOLDER_PATH = "/${CloudSyncConstants.SYNC_FOLDER_NAME}"
    }
}
