package com.example.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.concurrent.ConcurrentHashMap

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

/**
 * Lưu trữ bảo mật thông tin đồng bộ đám mây (mật khẩu WebDAV, token Google Drive & Dropbox)
 * hoàn toàn bằng AndroidX [EncryptedSharedPreferences] (AES-256-SIV khóa + AES-256-GCM giá trị
 * được bảo vệ bởi Android Keystore).
 *
 * - Tự động di chuyển dữ liệu cũ từ bộ nhớ dự phòng chữ thường (nếu từng tồn tại) sang kho mã hóa
 *   và xóa sạch tệp chữ thường ngay lập tức.
 * - Tuyệt đối không ghi mật khẩu hay token xuống ổ đĩa ở dạng chữ thường; nếu môi trường không có
 *   Android Keystore (ví dụ JVM test), chỉ giữ tạm trong bộ nhớ RAM.
 */
class CloudSyncCredentialStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = createEncryptedPrefs(appContext)

    var activeProvider: CloudProviderType
        get() = CloudProviderType.fromKey(prefs.getString(KEY_ACTIVE_PROVIDER, null))
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_PROVIDER, value.storageKey).apply()
        }

    var googleAccountEmail: String?
        get() = prefs.getString(KEY_GOOGLE_EMAIL, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_GOOGLE_EMAIL, value?.trim()).apply()
        }

    var googleSyncFolderId: String?
        get() = prefs.getString(KEY_GOOGLE_FOLDER_ID, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_GOOGLE_FOLDER_ID, value?.trim()).apply()
        }

    var googleAccessToken: String?
        get() = prefs.getString(KEY_GOOGLE_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_GOOGLE_ACCESS_TOKEN, value?.trim()).apply()
        }

    var dropboxCredentialJson: String?
        get() = prefs.getString(KEY_DROPBOX_CREDENTIAL_JSON, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_DROPBOX_CREDENTIAL_JSON, value).apply()
        }

    var dropboxAccountLabel: String?
        get() = prefs.getString(KEY_DROPBOX_ACCOUNT_LABEL, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_DROPBOX_ACCOUNT_LABEL, value?.trim()).apply()
        }

    var webDavUrl: String
        get() = prefs.getString(KEY_WEBDAV_URL, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_WEBDAV_URL, value.trim()).apply()
        }

    var webDavUsername: String
        get() = prefs.getString(KEY_WEBDAV_USERNAME, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_WEBDAV_USERNAME, value.trim()).apply()
        }

    var webDavPassword: String
        get() = prefs.getString(KEY_WEBDAV_PASSWORD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_WEBDAV_PASSWORD, value).apply()
        }

    var webDavConnected: Boolean
        get() = prefs.getBoolean(KEY_WEBDAV_CONNECTED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_WEBDAV_CONNECTED, value).apply()
        }

    var lastSyncAtMillis: Long
        get() = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_SYNC_AT, value).apply()
        }

    var autoSyncReadingPositionEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC_READING_POSITION, false)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SYNC_READING_POSITION, value).apply()
        }

    fun clearGoogleDrive() {
        prefs.edit()
            .remove(KEY_GOOGLE_EMAIL)
            .remove(KEY_GOOGLE_FOLDER_ID)
            .remove(KEY_GOOGLE_ACCESS_TOKEN)
            .apply()
        if (activeProvider == CloudProviderType.GOOGLE_DRIVE) {
            activeProvider = CloudProviderType.NONE
        }
    }

    fun clearDropbox() {
        prefs.edit()
            .remove(KEY_DROPBOX_CREDENTIAL_JSON)
            .remove(KEY_DROPBOX_ACCOUNT_LABEL)
            .apply()
        if (activeProvider == CloudProviderType.DROPBOX) {
            activeProvider = CloudProviderType.NONE
        }
    }

    fun clearWebDav() {
        prefs.edit()
            .remove(KEY_WEBDAV_URL)
            .remove(KEY_WEBDAV_USERNAME)
            .remove(KEY_WEBDAV_PASSWORD)
            .putBoolean(KEY_WEBDAV_CONNECTED, false)
            .apply()
        if (activeProvider == CloudProviderType.WEBDAV) {
            activeProvider = CloudProviderType.NONE
        }
    }

    companion object {
        private const val PREFS_FILE_NAME = "cleanbook_cloud_sync_secure_prefs"
        private const val LEGACY_FALLBACK_PREFS_NAME = "cleanbook_cloud_sync_fallback_prefs"

        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_GOOGLE_EMAIL = "google_email"
        private const val KEY_GOOGLE_FOLDER_ID = "google_folder_id"
        private const val KEY_GOOGLE_ACCESS_TOKEN = "google_access_token"
        private const val KEY_DROPBOX_CREDENTIAL_JSON = "dropbox_credential_json"
        private const val KEY_DROPBOX_ACCOUNT_LABEL = "dropbox_account_label"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_USERNAME = "webdav_username"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_WEBDAV_CONNECTED = "webdav_connected"
        private const val KEY_LAST_SYNC_AT = "last_sync_at_millis"
        private const val KEY_AUTO_SYNC_READING_POSITION = "auto_sync_reading_position"

        private fun buildEncryptedSharedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            val encrypted = runCatching {
                buildEncryptedSharedPrefs(context)
            }.getOrElse {
                // Khôi phục kho mã hóa nếu khóa Android Keystore cũ bị vô hiệu hóa sau khi khôi phục bản sao lưu
                runCatching { context.deleteSharedPreferences(PREFS_FILE_NAME) }
                runCatching {
                    buildEncryptedSharedPrefs(context)
                }.getOrElse {
                    // Tuyệt đối không ghi mật khẩu/token xuống ổ đĩa ở dạng chữ thường
                    InMemorySharedPreferences()
                }
            }
            migrateAndPurgeLegacyPlaintextPrefs(context, encrypted)
            return encrypted
        }

        private fun migrateAndPurgeLegacyPlaintextPrefs(
            context: Context,
            targetEncrypted: SharedPreferences
        ) {
            runCatching {
                val legacy = context.getSharedPreferences(LEGACY_FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
                val entries = legacy.all
                if (entries.isNotEmpty()) {
                    val editor = targetEncrypted.edit()
                    entries.forEach { (key, value) ->
                        if (!targetEncrypted.contains(key)) {
                            when (value) {
                                is String -> editor.putString(key, value)
                                is Boolean -> editor.putBoolean(key, value)
                                is Long -> editor.putLong(key, value)
                                is Int -> editor.putInt(key, value)
                                is Float -> editor.putFloat(key, value)
                            }
                        }
                    }
                    editor.apply()
                }
                legacy.edit().clear().commit()
                context.deleteSharedPreferences(LEGACY_FALLBACK_PREFS_NAME)
            }
        }
    }

    /**
     * Bộ nhớ tạm trong RAM (không ghi ra tệp chữ thường) chỉ dùng khi môi trường kiểm thử
     * không hỗ trợ Android Keystore.
     */
    private class InMemorySharedPreferences : SharedPreferences {
        private val store = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(store)
        override fun getString(key: String?, defValue: String?): String? =
            (key?.let { store[it] } as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (key?.let { store[it] } as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int =
            (key?.let { store[it] } as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long =
            (key?.let { store[it] } as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float =
            (key?.let { store[it] } as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (key?.let { store[it] } as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = key != null && store.containsKey(key)
        override fun edit(): SharedPreferences.Editor = InMemoryEditor(store)
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private class InMemoryEditor(
            private val backing: ConcurrentHashMap<String, Any>
        ) : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) backing.clear()
                pending.forEach { (k, v) ->
                    if (v == null) backing.remove(k) else backing[k] = v
                }
            }
        }
    }
}
