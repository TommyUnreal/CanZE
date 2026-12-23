package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ScannedDtcRecord(
    val ecu: String,
    val code: String,
    val rawId: String,
    val flags: String,
    val rawDescription: String,
    val firstSeenMs: Long = 0L,
    val lastSeenMs: Long = 0L,
    val firstOdometerKm: Double? = null,
    val lastOdometerKm: Double? = null,
    val carMileageKm: Int? = null,
    val carFirstAppearMileageKm: Int? = null,
    val carOccurrenceCount: Int? = null,
    val carAgingCount: Int? = null
)

@Serializable
data class EcuFirmwareRecord(
    val ecu: String,
    val ecuName: String,
    val fromIdHex: String,
    val diagVersion: String = "",
    val supplier: String = "",
    val soft: String = "",
    val version: String = "",
    val reachable: Boolean = false
)

@Serializable
data class DiagnosticsCache(
    val lastDtcScanMs: Long = 0L,
    val scannedEcusCount: Int = 0,
    val respondedEcusCount: Int = 0,
    val activeDtcs: List<ScannedDtcRecord> = emptyList(),
    val lastFirmwareScanMs: Long = 0L,
    val firmwares: List<EcuFirmwareRecord> = emptyList()
)

class DiagnosticsCacheStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun load(): DiagnosticsCache {
        return try {
            if (!file.exists()) return DiagnosticsCache()
            val raw = file.readText(Charsets.UTF_8).trimStart('\uFEFF')
            json.decodeFromString<DiagnosticsCache>(raw)
        } catch (_: Exception) {
            DiagnosticsCache()
        }
    }

    fun saveDtcScan(
        scannedEcusCount: Int,
        dtcs: List<ScannedDtcRecord>,
        respondedEcusCount: Int = scannedEcusCount
    ): DiagnosticsCache {
        val updated = load().copy(
            lastDtcScanMs = System.currentTimeMillis(),
            scannedEcusCount = scannedEcusCount,
            respondedEcusCount = respondedEcusCount,
            activeDtcs = dtcs
        )
        persist(updated)
        return updated
    }

    fun updateActiveDtcs(dtcs: List<ScannedDtcRecord>): DiagnosticsCache {
        val updated = load().copy(activeDtcs = dtcs)
        persist(updated)
        return updated
    }

    fun saveFirmwareScan(firmwares: List<EcuFirmwareRecord>): DiagnosticsCache {
        val updated = load().copy(
            lastFirmwareScanMs = System.currentTimeMillis(),
            firmwares = firmwares
        )
        persist(updated)
        return updated
    }

    private fun persist(cache: DiagnosticsCache) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(cache), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "diagnostics_cache.json"
    }
}
