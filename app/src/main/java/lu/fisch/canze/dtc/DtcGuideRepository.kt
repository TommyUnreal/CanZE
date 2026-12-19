package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class DtcGuideEntry(
    val ecu: String,
    val code: String,
    val originalTitle: String,
    val titleCs: String,
    val severity: String,      // INFO | WARNING | CRITICAL
    val canDrive: String,      // YES | CAUTIOUS | NO
    val plainExplanation: String,
    val actionSteps: List<String>
) {
    val canDriveLabelCs: String
        get() = when (canDrive.uppercase()) {
            "NO" -> "NO — stop / service"
            "CAUTIOUS" -> "CAUTION — limited driving"
            else -> "YES — safe to continue"
        }

    val severityLabelCs: String
        get() = when (severity.uppercase()) {
            "CRITICAL" -> "CRITICAL"
            "WARNING" -> "WARNING"
            else -> "INFO"
        }
}

/**
 * Complete Czech DTC explanation database for Renault ZOE Ph1 Q210.
 * Covers all 14 ECUs / 753 DTC entries from assets/ZOE DTC CSV files.
 */
class DtcGuideRepository(private val entries: List<DtcGuideEntry>) {

    private val byEcuAndCode: Map<String, DtcGuideEntry> =
        entries.associateBy { key(it.ecu, it.code) }

    private val byCode: Map<String, DtcGuideEntry> =
        entries.groupBy { normalizeCode(it.code) }.mapValues { it.value.first() }

    val allEntries: List<DtcGuideEntry> get() = entries

    val ecus: List<String> get() = entries.map { it.ecu }.distinct().sorted()

    fun lookup(ecu: String, rawCode: String, rawId: String? = null): DtcGuideEntry? {
        val normCode = normalizeCode(rawCode)
        val normRaw = rawId?.let(::normalizeCode)?.takeIf { it.isNotEmpty() }
        val candidates = buildList {
            if (normCode.isNotEmpty()) add(normCode)
            if (normRaw != null && normRaw != normCode) add(normRaw)
            if (normRaw != null && normRaw.length > 4) add(normRaw.take(4))
            if (normCode.length > 4) add(normCode.take(4))
        }.distinct()

        for (candidate in candidates) {
            byEcuAndCode[key(ecu, candidate)]?.let { return it }
        }
        for (candidate in candidates) {
            byCode[candidate]?.let { return it }
        }
        return null
    }

    fun search(query: String, ecuFilter: String? = null): List<DtcGuideEntry> {
        val q = query.trim().lowercase()
        return entries.filter { entry ->
            val ecuOk = ecuFilter.isNullOrBlank() || ecuFilter == "ALL" || entry.ecu.equals(ecuFilter, ignoreCase = true)
            if (!ecuOk) return@filter false
            if (q.isEmpty()) return@filter true
            entry.code.lowercase().contains(q) ||
                entry.titleCs.lowercase().contains(q) ||
                entry.originalTitle.lowercase().contains(q) ||
                entry.ecu.lowercase().contains(q) ||
                entry.plainExplanation.lowercase().contains(q)
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun normalizeCode(raw: String): String =
            raw.trim().uppercase().removePrefix("DTC").removePrefix("0X")

        private fun key(ecu: String, code: String): String =
            "${ecu.trim().uppercase()}::${normalizeCode(code)}"

        fun fromContext(context: Context): DtcGuideRepository {
            return try {
                val raw = context.assets.open("ZOE/dtc_guide_cs.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                fromJson(raw)
            } catch (_: Exception) {
                DtcGuideRepository(emptyList())
            }
        }

        fun fromJson(rawJson: String): DtcGuideRepository {
            val list = json.decodeFromString<List<DtcGuideEntry>>(rawJson)
            return DtcGuideRepository(list)
        }
    }
}
