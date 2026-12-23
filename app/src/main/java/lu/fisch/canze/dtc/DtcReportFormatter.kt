package lu.fisch.canze.dtc

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object DtcReportFormatter {

    fun formatDateTime(ms: Long): String {
        if (ms <= 0L) return "--"
        return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ms))
    }

    fun formatReport(
        activeEntries: List<DtcHistoryEntry>,
        historyEntries: List<DtcHistoryEntry>,
        dtcRepo: DtcGuideRepository,
        odometerKm: Double?,
        generatedAtMs: Long = System.currentTimeMillis(),
        isCzech: Boolean = true
    ): String {
        val sb = StringBuilder()
        if (isCzech) {
            sb.appendLine("=== Diagnostická zpráva Renault ZOE (DTC) ===")
            sb.appendLine("Vygenerováno: ${formatDateTime(generatedAtMs)}")
            if (odometerKm != null && odometerKm > 0) {
                sb.appendLine("Stav tachometru: ${odometerKm.roundToInt()} km")
            }
            sb.appendLine("Aktivní chyby: ${activeEntries.size} | Opakované: ${activeEntries.count { it.isRecurring }}")
        } else {
            sb.appendLine("=== Renault ZOE Diagnostic Report (DTC) ===")
            sb.appendLine("Generated: ${formatDateTime(generatedAtMs)}")
            if (odometerKm != null && odometerKm > 0) {
                sb.appendLine("Odometer: ${odometerKm.roundToInt()} km")
            }
            sb.appendLine("Active faults: ${activeEntries.size} | Recurring: ${activeEntries.count { it.isRecurring }}")
        }

        sb.appendLine()
        sb.appendLine(if (isCzech) "--- AKTIVNÍ CHYBY (${activeEntries.size}) ---" else "--- ACTIVE FAULTS (${activeEntries.size}) ---")
        if (activeEntries.isEmpty()) {
            sb.appendLine(if (isCzech) "Žádné aktivní chyby." else "No active faults.")
        } else {
            for (entry in activeEntries) {
                val guide = dtcRepo.lookup(entry.ecu, entry.code, entry.rawId)
                val title = guide?.titleCs ?: entry.rawDescription.ifBlank { entry.rawId }
                val sev = guide?.severity ?: "WARNING"
                sb.appendLine("• [${entry.ecu}] ${entry.code} ($sev) — $title")
                if (isCzech) {
                    sb.appendLine("  Poprvé: ${formatDateTime(entry.firstSeenMs)}${formatOdoSuffix(entry.firstOdometerKm)} | Naposledy: ${formatDateTime(entry.lastSeenMs)}${formatOdoSuffix(entry.lastOdometerKm)}")
                } else {
                    sb.appendLine("  First seen: ${formatDateTime(entry.firstSeenMs)}${formatOdoSuffix(entry.firstOdometerKm)} | Last seen: ${formatDateTime(entry.lastSeenMs)}${formatOdoSuffix(entry.lastOdometerKm)}")
                }
                formatCarMemorySummary(entry.carMileageKm, entry.carOccurrenceCount)?.let {
                    val parts = mutableListOf<String>()
                    entry.carMileageKm?.let { km -> parts.add(if (isCzech) "ECU km: $km km" else "ECU mileage: $km km") }
                    entry.carOccurrenceCount?.let { occ -> parts.add(if (isCzech) "Výskytů v ECU: ${occ}×" else "ECU occurrences: ${occ}×") }
                    sb.appendLine("  ${parts.joinToString(" | ")}")
                }
                if (entry.isRecurring) {
                    val prevMs = entry.previousClearedMs
                    val deltaKm = formatDeltaKmSuffix(entry.previousClearedOdometerKm, entry.lastOdometerKm)
                    if (isCzech) {
                        sb.appendLine("  [OPAKOVANÁ ${entry.timesDetected}×] Naposledy smazána/zmizela: ${prevMs?.let(::formatDateTime) ?: "--"}$deltaKm")
                    } else {
                        sb.appendLine("  [RECURRING ${entry.timesDetected}×] Previously cleared/resolved: ${prevMs?.let(::formatDateTime) ?: "--"}$deltaKm")
                    }
                }
                if (entry.persistedAfterLastClear) {
                    sb.appendLine(
                        if (isCzech) "  [PŘETRVÁVÁ] Chyba zůstala aktivní i bezprostředně po smazání."
                        else "  [PERSISTED] Fault remained active immediately after clear."
                    )
                }
                if (entry.flags.isNotBlank()) {
                    sb.appendLine(if (isCzech) "  Stav: ${entry.flags}" else "  Flags: ${entry.flags}")
                }
                if (!entry.userNote.isNullOrBlank()) {
                    sb.appendLine(if (isCzech) "  Poznámka: ${entry.userNote}" else "  Note: ${entry.userNote}")
                }
            }
        }

        val inactive = historyEntries.filter { it.status != DtcLifecycleStatus.ACTIVE }
        if (inactive.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(if (isCzech) "--- HISTORIE SMAZANÝCH / VYŘEŠENÝCH (${inactive.size}) ---" else "--- CLEARED / RESOLVED HISTORY (${inactive.size}) ---")
            for (entry in inactive.take(30)) {
                val guide = dtcRepo.lookup(entry.ecu, entry.code, entry.rawId)
                val title = guide?.titleCs ?: entry.rawDescription.ifBlank { entry.rawId }
                val statusLabel = when (entry.status) {
                    DtcLifecycleStatus.CLEARED -> if (isCzech) "SMAZÁNO" else "CLEARED"
                    DtcLifecycleStatus.RESOLVED -> if (isCzech) "ZMIZELO" else "RESOLVED"
                    DtcLifecycleStatus.ACTIVE -> if (isCzech) "AKTIVNÍ" else "ACTIVE"
                }
                sb.appendLine("• [${entry.ecu}] ${entry.code} [$statusLabel] — $title")
                val clearInfo = entry.lastClearedMs?.let {
                    if (isCzech) "Smazáno: ${formatDateTime(it)}${formatOdoSuffix(entry.lastClearedOdometerKm)}"
                    else "Cleared: ${formatDateTime(it)}${formatOdoSuffix(entry.lastClearedOdometerKm)}"
                } ?: (if (isCzech) "Naposledy: ${formatDateTime(entry.lastSeenMs)}" else "Last seen: ${formatDateTime(entry.lastSeenMs)}")
                sb.appendLine("  $clearInfo | ${if (isCzech) "Detekováno" else "Detected"}: ${entry.timesDetected}×")
                if (!entry.userNote.isNullOrBlank()) {
                    sb.appendLine(if (isCzech) "  Poznámka: ${entry.userNote}" else "  Note: ${entry.userNote}")
                }
            }
        }
        return sb.toString().trimEnd()
    }

    fun formatOdoSuffix(km: Double?): String {
        if (km == null || km <= 0.0) return ""
        return " (${km.roundToInt()} km)"
    }

    fun formatDeltaKmSuffix(previousOdoKm: Double?, currentOdoKm: Double?): String {
        if (previousOdoKm == null || currentOdoKm == null || currentOdoKm < previousOdoKm) return ""
        return " (+${(currentOdoKm - previousOdoKm).roundToInt()} km)"
    }

    fun formatCarMemorySummary(mileageKm: Int?, occurrenceCount: Int?): String? {
        val parts = mutableListOf<String>()
        mileageKm?.let { parts.add("$it km") }
        occurrenceCount?.let { parts.add("${it}×") }
        return if (parts.isEmpty()) null else parts.joinToString(" • ")
    }
}
