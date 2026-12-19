package lu.fisch.canze.help

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import lu.fisch.canze.ui.components.HelpContent

@Serializable
data class HelpDatabase(
    val screens: Map<String, HelpEntry> = emptyMap(),
    val metrics: Map<String, HelpEntry> = emptyMap()
)

@Serializable
data class HelpEntry(
    val title: String,
    val summary: String,
    val normalRange: String? = null,
    val tip: String? = null
) {
    fun toHelpContent(): HelpContent = HelpContent(
        title = title,
        summary = summary,
        normalRange = normalRange,
        tip = tip
    )
}

/**
 * Provides plain-language English/Czech explanations for every screen
 * and every key EV telemetry metric (with ZOE Ph1 Q210 normal ranges).
 */
class HelpRepository(context: Context? = null, private val language: String = "en") {

    private val json = Json { ignoreUnknownKeys = true }
    private val db: HelpDatabase = if (context != null) {
        val assetPath = if (language == "cs") "help/help_cs.json" else "help/help_en.json"
        val fallbackPath = "help/help_en.json"
        try {
            val raw = runCatching {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            }.getOrElse {
                context.assets.open(fallbackPath).bufferedReader().use { it.readText() }
            }
            json.decodeFromString<HelpDatabase>(raw)
        } catch (_: Exception) {
            HelpDatabase()
        }
    } else {
        HelpDatabase()
    }

    fun getScreenHelp(routeKey: String): HelpContent {
        return db.screens[routeKey]?.toHelpContent() ?: HelpContent(
            title = "Help",
            summary = "This screen shows live diagnostic data from the Renault ZOE Q210 CAN bus via the Vgate iCar BT3.0 adapter.",
            tip = "Tap any metric card to display its plain-language explanation."
        )
    }

    fun getMetricHelp(metricKey: String): HelpContent {
        return db.metrics[metricKey]?.toHelpContent() ?: HelpContent(
            title = metricKey,
            summary = "Diagnostic value read directly from the vehicle ECU.",
            tip = "If the value shows '--', the ECU did not respond or the Vgate iCar BT3.0 adapter is disconnected."
        )
    }

    companion object {
        fun parseFromJson(rawJson: String): HelpDatabase {
            return Json { ignoreUnknownKeys = true }.decodeFromString(rawJson)
        }
    }
}
