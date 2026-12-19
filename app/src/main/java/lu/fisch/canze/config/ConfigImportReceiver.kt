package lu.fisch.canze.config

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import java.io.File

/**
 * Allows one-command provisioning via `.\configure-app.ps1` using ADB:
 *   adb shell am broadcast -a lu.fisch.canze.IMPORT_CONFIG -n lu.fisch.canze/.config.ConfigImportReceiver
 * Reads the private file `files/pending_config.json`, imports it securely into
 * EncryptedSharedPreferences, and immediately deletes the staging file.
 * Never logs any secret value.
 */
class ConfigImportReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_IMPORT_CONFIG) return

        val stagingFile = File(context.filesDir, STAGING_FILE_NAME)
        val result = if (stagingFile.exists()) {
            ConfigImportManager.importAndDeleteFile(context, stagingFile)
        } else {
            val inlineJson = intent.getStringExtra(EXTRA_CONFIG_JSON)
            if (inlineJson.isNullOrBlank()) {
                ConfigImportResult.Error("Missing pending_config.json and payload.")
            } else {
                ConfigImportManager.importFromJson(context, inlineJson)
            }
        }

        when (result) {
            is ConfigImportResult.Success -> {
                Log.i(TAG, result.summary)
                Toast.makeText(context, "CanZE: Configuration imported successfully", Toast.LENGTH_LONG).show()
            }
            is ConfigImportResult.Error -> {
                Log.w(TAG, result.message)
                Toast.makeText(context, "CanZE import chyba: ${result.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val TAG = "CanzeConfigImport"
        const val ACTION_IMPORT_CONFIG = "lu.fisch.canze.IMPORT_CONFIG"
        const val STAGING_FILE_NAME = "pending_config.json"
        const val EXTRA_CONFIG_JSON = "config_json"
    }
}
