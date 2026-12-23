package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID

@Serializable
data class EcuFirmwareBaseline(
    val ecu: String,
    val ecuName: String = "",
    val fromIdHex: String = "",
    val diagVersion: String = "",
    val supplier: String = "",
    val soft: String = "",
    val version: String = "",
    val firstSeenMs: Long = 0L,
    val lastSeenMs: Long = 0L
)

@Serializable
data class FirmwareChangeEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long,
    val odometerKm: Double? = null,
    val ecu: String,
    val ecuName: String = "",
    val oldDiagVersion: String = "",
    val newDiagVersion: String = "",
    val oldSupplier: String = "",
    val newSupplier: String = "",
    val oldSoft: String = "",
    val newSoft: String = "",
    val oldVersion: String = "",
    val newVersion: String = ""
) {
    fun diffParts(): List<Triple<String, String, String>> {
        val parts = mutableListOf<Triple<String, String, String>>()
        if (oldDiagVersion != newDiagVersion) parts.add(Triple("Diag", oldDiagVersion, newDiagVersion))
        if (oldSupplier != newSupplier) parts.add(Triple("Supplier", oldSupplier, newSupplier))
        if (oldSoft != newSoft) parts.add(Triple("SW", oldSoft, newSoft))
        if (oldVersion != newVersion) parts.add(Triple("Version", oldVersion, newVersion))
        return parts
    }
}

@Serializable
data class FirmwareHistoryFile(
    val version: Int = 1,
    val baselines: List<EcuFirmwareBaseline> = emptyList(),
    val changes: List<FirmwareChangeEvent> = emptyList()
)

data class FirmwareReconcileResult(
    val file: FirmwareHistoryFile,
    val newChanges: List<FirmwareChangeEvent>
)

object FirmwareHistoryReconciler {

    private const val MAX_CHANGE_EVENTS = 100

    private fun keyFor(ecu: String): String = ecu.trim().uppercase(Locale.US)

    fun reconcile(
        existing: FirmwareHistoryFile,
        scanned: List<EcuFirmwareRecord>,
        nowMs: Long,
        odometerKm: Double?
    ): FirmwareReconcileResult {
        val baselineMap = existing.baselines.associateBy { keyFor(it.ecu) }.toMutableMap()
        val newChanges = mutableListOf<FirmwareChangeEvent>()

        for (rec in scanned) {
            if (!rec.reachable) continue
            val key = keyFor(rec.ecu)
            val prev = baselineMap[key]
            if (prev == null) {
                baselineMap[key] = EcuFirmwareBaseline(
                    ecu = rec.ecu,
                    ecuName = rec.ecuName,
                    fromIdHex = rec.fromIdHex,
                    diagVersion = rec.diagVersion,
                    supplier = rec.supplier,
                    soft = rec.soft,
                    version = rec.version,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs
                )
            } else {
                val changed = prev.diagVersion != rec.diagVersion ||
                    prev.supplier != rec.supplier ||
                    prev.soft != rec.soft ||
                    prev.version != rec.version
                if (changed) {
                    newChanges.add(
                        FirmwareChangeEvent(
                            timestampMs = nowMs,
                            odometerKm = odometerKm,
                            ecu = rec.ecu,
                            ecuName = rec.ecuName.ifBlank { prev.ecuName },
                            oldDiagVersion = prev.diagVersion,
                            newDiagVersion = rec.diagVersion,
                            oldSupplier = prev.supplier,
                            newSupplier = rec.supplier,
                            oldSoft = prev.soft,
                            newSoft = rec.soft,
                            oldVersion = prev.version,
                            newVersion = rec.version
                        )
                    )
                }
                baselineMap[key] = prev.copy(
                    ecuName = rec.ecuName.ifBlank { prev.ecuName },
                    fromIdHex = rec.fromIdHex.ifBlank { prev.fromIdHex },
                    diagVersion = rec.diagVersion,
                    supplier = rec.supplier,
                    soft = rec.soft,
                    version = rec.version,
                    lastSeenMs = nowMs
                )
            }
        }

        val combinedChanges = (newChanges + existing.changes).take(MAX_CHANGE_EVENTS)
        val sortedBaselines = baselineMap.values.sortedBy { it.ecu.uppercase(Locale.US) }
        return FirmwareReconcileResult(
            file = FirmwareHistoryFile(
                version = 1,
                baselines = sortedBaselines,
                changes = combinedChanges
            ),
            newChanges = newChanges
        )
    }
}

class FirmwareHistoryStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, HISTORY_FILE_NAME)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun load(): FirmwareHistoryFile {
        return try {
            if (!file.exists()) return FirmwareHistoryFile()
            val raw = file.readText(Charsets.UTF_8).trimStart('\uFEFF')
            json.decodeFromString<FirmwareHistoryFile>(raw)
        } catch (_: Exception) {
            FirmwareHistoryFile()
        }
    }

    fun save(history: FirmwareHistoryFile) {
        try {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(history)
            val tmp = File(file.parentFile, "$HISTORY_FILE_NAME.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun clearChanges() {
        val current = load()
        save(current.copy(changes = emptyList()))
    }

    companion object {
        private const val HISTORY_FILE_NAME = "firmware_history.json"
    }
}
