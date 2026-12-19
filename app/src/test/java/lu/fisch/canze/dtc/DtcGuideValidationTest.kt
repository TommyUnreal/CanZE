package lu.fisch.canze.dtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DtcGuideValidationTest {

    @Test
    fun allZoeDtcCsvRowsAreCoveredInCzechGuide() {
        val assetsDir = listOf(
            File("src/main/assets/ZOE"),
            File("app/src/main/assets/ZOE")
        ).firstOrNull { it.exists() } ?: error("Cannot find assets/ZOE directory")

        val guideFile = File(assetsDir, "dtc_guide_cs.json")
        assertTrue("dtc_guide_cs.json must exist", guideFile.exists())

        val repo = DtcGuideRepository.fromJson(guideFile.readText(Charsets.UTF_8))
        assertTrue("Expected at least 750 DTC entries, got ${repo.allEntries.size}", repo.allEntries.size >= 750)

        val validSeverity = setOf("INFO", "WARNING", "CRITICAL")
        val validCanDrive = setOf("YES", "CAUTIOUS", "NO")

        val csvFiles = assetsDir.listFiles { f -> f.name.endsWith("_Dtcs.csv") }?.sortedBy { it.name }
            ?: emptyList()
        assertEquals("Expected 14 ZOE DTC CSV files", 14, csvFiles.size)

        var checked = 0
        csvFiles.forEach { file ->
            val ecu = file.name.removeSuffix("_Dtcs.csv").ifEmpty { "_GENERAL" }
            file.readLines(Charsets.UTF_8).forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line == ",") return@forEach
                val code = line.substringBefore(",").trim().uppercase()
                if (code.isEmpty()) return@forEach

                val entry = repo.lookup(ecu, code)
                assertTrue("Missing DTC guide entry for $ecu/$code", entry != null)
                entry!!
                assertTrue("Empty titleCs for $ecu/$code", entry.titleCs.isNotBlank())
                assertTrue("Empty plainExplanation for $ecu/$code", entry.plainExplanation.isNotBlank())
                assertTrue("Invalid severity '${entry.severity}' for $ecu/$code", entry.severity in validSeverity)
                assertTrue("Invalid canDrive '${entry.canDrive}' for $ecu/$code", entry.canDrive in validCanDrive)
                assertFalse("Empty actionSteps for $ecu/$code", entry.actionSteps.isEmpty())
                checked++
            }
        }
        assertEquals("Every CSV DTC row must be validated", checked, repo.allEntries.size)
    }

    @Test
    fun lookupResolvesRawIdPrefixForObdDisplayCodesAndNotConfigured() {
        val assetsDir = listOf(
            File("src/main/assets/ZOE"),
            File("app/src/main/assets/ZOE")
        ).firstOrNull { it.exists() } ?: error("Cannot find assets/ZOE directory")
        val repo = DtcGuideRepository.fromJson(File(assetsDir, "dtc_guide_cs.json").readText(Charsets.UTF_8))

        val dcm = repo.lookup("DCM", "B20155", "ae0155")
        assertTrue("Expected DCM/B20155 (ae0155) to resolve to AE01", dcm != null && dcm.code == "AE01")
        assertTrue("Expected 'not configured' search to find DCM/AE01", repo.search("not configured").any { it.ecu == "DCM" && it.code == "AE01" })

        val usm = repo.lookup("USM", "B11114", "921114")
        assertTrue("Expected USM/B11114 (921114) to resolve to 9211", usm != null && usm.code == "9211")
    }

    @Test
    fun searchFindsByCodeAndKeywords() {
        val sampleJson = """
            [
              {
                "ecu": "LBC",
                "code": "33E2",
                "originalTitle": "[P33E2]Battery High Temperature Diagnosis",
                "titleCs": "High traction battery temperature",
                "severity": "CRITICAL",
                "canDrive": "CAUTIOUS",
                "plainExplanation": "Battery temperature exceeded the limit.",
                "actionSteps": ["Let the battery cool down."]
              }
            ]
        """.trimIndent()
        val repo = DtcGuideRepository.fromJson(sampleJson)
        assertEquals(1, repo.search("33e2").size)
        assertEquals(1, repo.search("temperature").size)
        assertEquals(0, repo.search("nonexistent").size)
    }
}
