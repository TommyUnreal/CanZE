package lu.fisch.canze.config

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable

@Serializable
data class CanzeAppConfig(
    val serverUrl: String = "",
    val apiKey: String = "",
    val vin: String = "",
    val carModel: String = "ZOE_Q210",
    val btDeviceName: String = "",
    val btDeviceAddress: String = "",
    val wifiOnlySync: Boolean = true,
    val autoSyncEnabled: Boolean = true,
    val language: String = "en",
    val darkMode: Boolean = true
)

/**
 * Stores non-secret settings in standard SharedPreferences and secrets (API key)
 * in EncryptedSharedPreferences backed by Android Keystore.
 * Never logs or exposes secret values to external exports.
 */
class AppConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences? = try {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        null
    }

    fun load(): CanzeAppConfig {
        val apiKey = securePrefs?.getString(KEY_API_KEY, "")
            ?: prefs.getString(KEY_API_KEY_FALLBACK, "")
            ?: ""
        return CanzeAppConfig(
            serverUrl = prefs.getString(KEY_SERVER_URL, "") ?: "",
            apiKey = apiKey,
            vin = prefs.getString(KEY_VIN, "") ?: "",
            carModel = prefs.getString(KEY_CAR_MODEL, "ZOE_Q210") ?: "ZOE_Q210",
            btDeviceName = prefs.getString(KEY_BT_NAME, "") ?: "",
            btDeviceAddress = prefs.getString(KEY_BT_ADDR, "") ?: "",
            wifiOnlySync = prefs.getBoolean(KEY_WIFI_ONLY, true),
            autoSyncEnabled = prefs.getBoolean(KEY_AUTO_SYNC, true),
            language = prefs.getString(KEY_LANGUAGE, "en") ?: "en",
            darkMode = prefs.getBoolean(KEY_DARK_MODE, true)
        )
    }

    fun save(config: CanzeAppConfig) {
        prefs.edit()
            .putString(KEY_SERVER_URL, config.serverUrl.trimEnd('/'))
            .putString(KEY_VIN, config.vin.trim())
            .putString(KEY_CAR_MODEL, config.carModel.trim())
            .putString(KEY_BT_NAME, config.btDeviceName.trim())
            .putString(KEY_BT_ADDR, config.btDeviceAddress.trim())
            .putBoolean(KEY_WIFI_ONLY, config.wifiOnlySync)
            .putBoolean(KEY_AUTO_SYNC, config.autoSyncEnabled)
            .putString(KEY_LANGUAGE, config.language.ifBlank { "en" })
            .putBoolean(KEY_DARK_MODE, config.darkMode)
            .apply()

        if (securePrefs != null) {
            securePrefs.edit().putString(KEY_API_KEY, config.apiKey.trim()).apply()
            prefs.edit().remove(KEY_API_KEY_FALLBACK).apply()
        } else {
            prefs.edit().putString(KEY_API_KEY_FALLBACK, config.apiKey.trim()).apply()
        }
    }

    fun updateDarkMode(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, dark).apply()
    }

    fun updateLanguage(lang: String) {
        prefs.edit().putString(KEY_LANGUAGE, lang).apply()
    }

    fun getLastSyncTimeMs(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

    fun setLastSyncTimeMs(ts: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_MS, ts).apply()
    }

    fun getLastSyncStatus(): String = prefs.getString(KEY_LAST_SYNC_STATUS, "Not synced yet") ?: ""

    fun setLastSyncStatus(status: String) {
        prefs.edit().putString(KEY_LAST_SYNC_STATUS, status).apply()
    }

    fun hasApiKey(): Boolean {
        val key = securePrefs?.getString(KEY_API_KEY, "")
            ?: prefs.getString(KEY_API_KEY_FALLBACK, "")
            ?: ""
        return key.isNotBlank()
    }

    companion object {
        private const val PREFS_NAME = "canze_zoe_config"
        private const val SECURE_PREFS_NAME = "canze_zoe_secrets"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_API_KEY_FALLBACK = "api_key_fallback"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_VIN = "vin"
        private const val KEY_CAR_MODEL = "car_model"
        private const val KEY_BT_NAME = "bt_device_name"
        private const val KEY_BT_ADDR = "bt_device_address"
        private const val KEY_WIFI_ONLY = "wifi_only_sync"
        private const val KEY_AUTO_SYNC = "auto_sync_enabled"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
    }
}
