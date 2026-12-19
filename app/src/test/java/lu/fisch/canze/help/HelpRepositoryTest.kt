package lu.fisch.canze.help

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HelpRepositoryTest {

    @Test
    fun helpCsJsonParsesAndCoversCoreScreensAndMetrics() {
        val file = listOf(
            File("src/main/assets/help/help_cs.json"),
            File("app/src/main/assets/help/help_cs.json")
        ).firstOrNull { it.exists() } ?: error("help_cs.json not found")

        val db = HelpRepository.parseFromJson(file.readText(Charsets.UTF_8))
        val requiredScreens = listOf(
            "driving", "cockpit", "consumption", "range", "braking", "speedcontrol",
            "charging", "charging_prediction", "charging_graph", "charging_history", "charging_tech",
            "battery", "cells", "temps", "aux12v", "leak",
            "dtc", "tires", "climate", "firmware",
            "alldata", "cansee", "elmtest", "fieldtest", "logging", "research", "widgets", "settings"
        )
        requiredScreens.forEach { key ->
            val entry = db.screens[key]
            assertTrue("Missing screen help for '$key'", entry != null && entry.title.isNotBlank() && entry.summary.isNotBlank())
        }

        val requiredMetrics = listOf(
            "soc", "real_soc", "soh", "range", "power", "consumption",
            "hv_temp", "hv_voltage", "hv_current", "avail_energy",
            "aux_12v", "cell_delta", "charging_power", "pilot_amps", "ground_res"
        )
        requiredMetrics.forEach { key ->
            val entry = db.metrics[key]
            assertTrue("Missing metric help for '$key'", entry != null && entry.title.isNotBlank() && entry.summary.isNotBlank())
        }
    }
}
