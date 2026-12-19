package lu.fisch.canze.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigImportManagerTest {

    @Test
    fun parsesValidLocalConfigJson() {
        val raw = """
            {
              "serverUrl": "http://192.0.2.10:8124/",
              "apiKey": "test-key-123",
              "vin": "VF1AG000000000000",
              "carModel": "ZOE_Q210",
              "btDeviceName": "V-LINK",
              "wifiOnlySync": true,
              "language": "cs",
              "darkMode": true
            }
        """.trimIndent()
        val parsed = ConfigImportManager.parseJson(raw).getOrThrow()
        assertEquals("http://192.0.2.10:8124", parsed.serverUrl)
        assertEquals("VF1AG000000000000", parsed.vin)
        assertEquals("cs", parsed.language)
        assertTrue(parsed.wifiOnlySync)
    }

    @Test
    fun rejectsInvalidServerUrl() {
        val raw = """{ "serverUrl": "ftp://192.0.2.10", "language": "cs" }"""
        assertTrue(ConfigImportManager.parseJson(raw).isFailure)
    }
}
