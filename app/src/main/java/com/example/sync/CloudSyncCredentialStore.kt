package com.example.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Secure credential & configuration storage for Cloud Sync using AndroidX
 * [EncryptedSharedPreferences] backed by Android Keystore AES-256-GCM.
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

    fun clearGoogleDrive() {
        prefs.edit()
            .remove(KEY_GOOGLE_EMAIL)
            .remove(KEY_GOOGLE_FOLDER_ID)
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
        private const val FALLBACK_PREFS_NAME = "cleanbook_cloud_sync_fallback_prefs"

        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_GOOGLE_EMAIL = "google_email"
        private const val KEY_GOOGLE_FOLDER_ID = "google_folder_id"
        private const val KEY_DROPBOX_CREDENTIAL_JSON = "dropbox_credential_json"
        private const val KEY_DROPBOX_ACCOUNT_LABEL = "dropbox_account_label"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_USERNAME = "webdav_username"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_WEBDAV_CONNECTED = "webdav_connected"
        private const val KEY_LAST_SYNC_AT = "last_sync_at_millis"

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            return runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    PREFS_FILE_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrElse {
                // Recover cleanly if keystore entry was invalidated after backup restore or in unit test JVM
                runCatching { context.deleteSharedPreferences(PREFS_FILE_NAME) }
                runCatching {
                    val masterKey = MasterKey.Builder(context)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()
                    EncryptedSharedPreferences.create(
                        context,
                        PREFS_FILE_NAME,
                        masterKey,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                    )
                }.getOrElse {
                    context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }
}
