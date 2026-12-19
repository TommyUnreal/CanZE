package lu.fisch.canze.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import lu.fisch.canze.config.AppConfigStore

/**
 * Tiny Kotlin bridge called from MainActivity.java so all existing Java
 * Bluetooth / ELM327 / CAN initialization remains untouched.
 */
object CanzeComposeHost {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        val cfg = AppConfigStore(activity).load()
        if (cfg.language.isNotBlank()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(cfg.language))
        }
        activity.setContent {
            CanzeApp()
        }
    }
}
