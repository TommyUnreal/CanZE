package lu.fisch.canze.config

import android.content.Context
import kotlinx.serialization.json.Json
import lu.fisch.canze.activities.MainActivity
import lu.fisch.canze.activities.SettingsActivity
import java.io.File

sealed class ConfigImportResult {
    data class Success(val summary: String, val config: CanzeAppConfig) : ConfigImportResult()
    data class Error(val message: String) : ConfigImportResult()
}

/**
 * Parses and validates JSON configuration files produced by deploy-zoe-telemetry.ps1
 * or filled in manually by the user from canze-config.example.json.
 */
object ConfigImportManager {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseJson(rawJson: String): Result<CanzeAppConfig> = runCatching {
        val parsed = json.decodeFromString<CanzeAppConfig>(rawJson.trimStart('\uFEFF').trim())
        require(parsed.serverUrl.startsWith("http://") || parsed.serverUrl.startsWith("https://")) {
            "serverUrl must start with http:// or https://"
        }
        require(parsed.language in setOf("cs", "en")) {
            "language must be 'cs' or 'en'"
        }
        parsed.copy(serverUrl = parsed.serverUrl.trimEnd('/'))
    }

    fun importFromJson(context: Context, rawJson: String): ConfigImportResult {
        val parsed = parseJson(rawJson).getOrElse { err ->
            return ConfigImportResult.Error("Invalid JSON: ${err.message}")
        }

        val store = AppConfigStore(context)
        store.save(parsed)

        // Also mirror non-secret fields into legacy CanZE SharedPreferences
        val legacyPrefs = context.getSharedPreferences(MainActivity.PREFERENCES_FILE, Context.MODE_PRIVATE)
        val editor = legacyPrefs.edit()
        if (parsed.btDeviceAddress.isNotBlank()) {
            editor.putString(SettingsActivity.SETTING_DEVICE_ADDRESS, parsed.btDeviceAddress)
        }
        if (parsed.btDeviceName.isNotBlank()) {
            editor.putString(SettingsActivity.SETTING_DEVICE_NAME, parsed.btDeviceName)
        }
        if (parsed.carModel.equals("ZOE_Q210", ignoreCase = true)) {
            editor.putInt(SettingsActivity.SETTING_CAR_MODEL, MainActivity.CAR_ZOE_Q210.toInt())
        }
        editor.apply()

        val keyHint = if (parsed.apiKey.isNotBlank()) "API key configured (encrypted)" else "API key empty"
        val summary = "Imported: ${parsed.serverUrl} • VIN ${parsed.vin} • $keyHint"
        return ConfigImportResult.Success(summary, parsed)
    }

    fun importAndDeleteFile(context: Context, file: File): ConfigImportResult {
        if (!file.exists()) {
            return ConfigImportResult.Error("Soubor konfigurace nebyl nalezen.")
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            importFromJson(context, raw)
        } finally {
            // Always clean up secret config staging file
            runCatching { file.delete() }
        }
    }
}
