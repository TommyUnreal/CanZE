package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID

@Serializable
enum class DtcLifecycleStatus {
    ACTIVE,
    CLEARED,
    RESOLVED
}

@Serializable
enum class DtcEventType {
    DETECTED,
    CLEARED,
    PERSISTED_AFTER_CLEAR,
    REAPPEARED,
    RESOLVED_BY_CAR
}

@Serializable
data class DtcTimelineEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long,
    val type: DtcEventType,
    val odometerKm: Double? = null,
    val carMileageKm: Int? = null,
    val carOccurrenceCount: Int? = null,
    val flags: String = "",
    val note: String? = null
)

@Serializable
data class DtcHistoryEntry(
    val key: String,
    val ecu: String,
    val code: String,
    val rawId: String,
    val rawDescription: String = "",
    val status: DtcLifecycleStatus,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val firstOdometerKm: Double? = null,
    val lastOdometerKm: Double? = null,
    val lastClearedMs: Long? = null,
    val lastClearedOdometerKm: Double? = null,
    val carMileageKm: Int? = null,
    val carFirstAppearMileageKm: Int? = null,
    val carOccurrenceCount: Int? = null,
    val carAgingCount: Int? = null,
    val flags: String = "",
    val timesDetected: Int = 1,
    val timesCleared: Int = 0,
    val isRecurring: Boolean = false,
    val persistedAfterLastClear: Boolean = false,
    val previousClearedMs: Long? = null,
    val previousClearedOdometerKm: Double? = null,
    val userNote: String? = null,
    val events: List<DtcTimelineEvent> = emptyList()
)

@Serializable
data class DtcHistoryFile(
    val version: Int = 1,
    val entries: List<DtcHistoryEntry> = emptyList()
)

data class EmittedDtcEvent(
    val event: DtcTimelineEvent,
    val entry: DtcHistoryEntry
)

data class ReconcileResult(
    val entries: List<DtcHistoryEntry>,
    val emittedEvents: List<EmittedDtcEvent>
)

object DtcHistoryReconciler {

    private const val MAX_TIMELINE_EVENTS = 50

    fun keyFor(ecu: String, rawId: String): String =
        "${ecu.trim().uppercase(Locale.US)}|${rawId.trim().uppercase(Locale.US)}"

    fun reconcileFullScan(
        existing: List<DtcHistoryEntry>,
        scanned: List<ScannedDtcRecord>,
        nowMs: Long,
        odometerKm: Double?,
        scannedEcus: Set<String>? = null
    ): ReconcileResult {
        val map = existing.associateBy { it.key }.toMutableMap()
        val emitted = mutableListOf<EmittedDtcEvent>()
        val seenKeys = mutableSetOf<String>()

        for (rec in scanned) {
            val key = keyFor(rec.ecu, rec.rawId)
            if (!seenKeys.add(key)) continue

            val prev = map[key]
            if (prev == null) {
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.DETECTED,
                    odometerKm = odometerKm,
                    carMileageKm = rec.carMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount,
                    flags = rec.flags
                )
                val entry = DtcHistoryEntry(
                    key = key,
                    ecu = rec.ecu,
                    code = rec.code,
                    rawId = rec.rawId,
                    rawDescription = rec.rawDescription,
                    status = DtcLifecycleStatus.ACTIVE,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs,
                    firstOdometerKm = odometerKm,
                    lastOdometerKm = odometerKm,
                    carMileageKm = rec.carMileageKm,
                    carFirstAppearMileageKm = rec.carFirstAppearMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount,
                    carAgingCount = rec.carAgingCount,
                    flags = rec.flags,
                    timesDetected = 1,
                    timesCleared = 0,
                    isRecurring = false,
                    persistedAfterLastClear = false,
                    events = listOf(ev)
                )
                map[key] = entry
                emitted.add(EmittedDtcEvent(ev, entry))
            } else if (prev.status == DtcLifecycleStatus.ACTIVE) {
                val updated = prev.copy(
                    code = rec.code.ifBlank { prev.code },
                    rawDescription = rec.rawDescription.ifBlank { prev.rawDescription },
                    lastSeenMs = nowMs,
                    lastOdometerKm = odometerKm ?: prev.lastOdometerKm,
                    carMileageKm = rec.carMileageKm ?: prev.carMileageKm,
                    carFirstAppearMileageKm = rec.carFirstAppearMileageKm ?: prev.carFirstAppearMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount ?: prev.carOccurrenceCount,
                    carAgingCount = rec.carAgingCount ?: prev.carAgingCount,
                    flags = rec.flags.ifBlank { prev.flags }
                )
                map[key] = updated
            } else {
                // Previously CLEARED or RESOLVED -> reappeared
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.REAPPEARED,
                    odometerKm = odometerKm,
                    carMileageKm = rec.carMileageKm ?: prev.carMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount ?: prev.carOccurrenceCount,
                    flags = rec.flags
                )
                val updated = prev.copy(
                    code = rec.code.ifBlank { prev.code },
                    rawDescription = rec.rawDescription.ifBlank { prev.rawDescription },
                    status = DtcLifecycleStatus.ACTIVE,
                    lastSeenMs = nowMs,
                    lastOdometerKm = odometerKm ?: prev.lastOdometerKm,
                    carMileageKm = rec.carMileageKm ?: prev.carMileageKm,
                    carFirstAppearMileageKm = rec.carFirstAppearMileageKm ?: prev.carFirstAppearMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount ?: prev.carOccurrenceCount,
                    carAgingCount = rec.carAgingCount ?: prev.carAgingCount,
                    flags = rec.flags.ifBlank { prev.flags },
                    timesDetected = prev.timesDetected + 1,
                    isRecurring = true,
                    persistedAfterLastClear = false,
                    previousClearedMs = prev.lastClearedMs ?: prev.lastSeenMs,
                    previousClearedOdometerKm = prev.lastClearedOdometerKm ?: prev.lastOdometerKm,
                    events = appendEvent(prev.events, ev)
                )
                map[key] = updated
                emitted.add(EmittedDtcEvent(ev, updated))
            }
        }

        // Any previously ACTIVE entry missing from full scan -> RESOLVED_BY_CAR
        // (only for ECUs that were actually scanned successfully, if specified)
        val normalizedScannedEcus = scannedEcus?.map { it.trim().uppercase(Locale.US) }?.toSet()
        for ((key, prev) in map.toMap()) {
            if (prev.status == DtcLifecycleStatus.ACTIVE && key !in seenKeys) {
                if (normalizedScannedEcus != null && prev.ecu.trim().uppercase(Locale.US) !in normalizedScannedEcus) {
                    continue
                }
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.RESOLVED_BY_CAR,
                    odometerKm = odometerKm,
                    carMileageKm = prev.carMileageKm,
                    carOccurrenceCount = prev.carOccurrenceCount,
                    flags = prev.flags
                )
                val updated = prev.copy(
                    status = DtcLifecycleStatus.RESOLVED,
                    isRecurring = false,
                    persistedAfterLastClear = false,
                    events = appendEvent(prev.events, ev)
                )
                map[key] = updated
                emitted.add(EmittedDtcEvent(ev, updated))
            }
        }

        val sorted = sortEntries(map.values)
        return ReconcileResult(sorted, emitted)
    }

    fun reconcileEcuClear(
        existing: List<DtcHistoryEntry>,
        ecu: String,
        remainingAfterClear: List<ScannedDtcRecord>,
        nowMs: Long,
        odometerKm: Double?,
        userNote: String? = null
    ): ReconcileResult {
        val normalizedNote = userNote?.trim()?.takeIf { it.isNotEmpty() }
        val map = existing.associateBy { it.key }.toMutableMap()
        val emitted = mutableListOf<EmittedDtcEvent>()
        val remainingByKey = remainingAfterClear.associateBy { keyFor(it.ecu, it.rawId) }

        for ((key, prev) in map.toMap()) {
            if (!prev.ecu.equals(ecu, ignoreCase = true)) continue
            if (prev.status != DtcLifecycleStatus.ACTIVE) continue

            val rem = remainingByKey[key]
            if (rem == null) {
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.CLEARED,
                    odometerKm = odometerKm,
                    carMileageKm = prev.carMileageKm,
                    carOccurrenceCount = prev.carOccurrenceCount,
                    flags = prev.flags,
                    note = normalizedNote
                )
                val updated = prev.copy(
                    status = DtcLifecycleStatus.CLEARED,
                    lastClearedMs = nowMs,
                    lastClearedOdometerKm = odometerKm ?: prev.lastClearedOdometerKm,
                    timesCleared = prev.timesCleared + 1,
                    isRecurring = false,
                    persistedAfterLastClear = false,
                    userNote = normalizedNote ?: prev.userNote,
                    events = appendEvent(prev.events, ev)
                )
                map[key] = updated
                emitted.add(EmittedDtcEvent(ev, updated))
            } else {
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.PERSISTED_AFTER_CLEAR,
                    odometerKm = odometerKm,
                    carMileageKm = rem.carMileageKm ?: prev.carMileageKm,
                    carOccurrenceCount = rem.carOccurrenceCount ?: prev.carOccurrenceCount,
                    flags = rem.flags.ifBlank { prev.flags },
                    note = normalizedNote
                )
                val updated = prev.copy(
                    status = DtcLifecycleStatus.ACTIVE,
                    lastSeenMs = nowMs,
                    lastOdometerKm = odometerKm ?: prev.lastOdometerKm,
                    carMileageKm = rem.carMileageKm ?: prev.carMileageKm,
                    carFirstAppearMileageKm = rem.carFirstAppearMileageKm ?: prev.carFirstAppearMileageKm,
                    carOccurrenceCount = rem.carOccurrenceCount ?: prev.carOccurrenceCount,
                    carAgingCount = rem.carAgingCount ?: prev.carAgingCount,
                    flags = rem.flags.ifBlank { prev.flags },
                    persistedAfterLastClear = true,
                    userNote = normalizedNote ?: prev.userNote,
                    events = appendEvent(prev.events, ev)
                )
                map[key] = updated
                emitted.add(EmittedDtcEvent(ev, updated))
            }
        }

        // Any newly discovered code in remainingAfterClear not previously tracked
        for ((key, rem) in remainingByKey) {
            val prev = map[key]
            if (prev == null) {
                val ev = DtcTimelineEvent(
                    id = UUID.randomUUID().toString(),
                    timestampMs = nowMs,
                    type = DtcEventType.DETECTED,
                    odometerKm = odometerKm,
                    carMileageKm = rem.carMileageKm,
                    carOccurrenceCount = rem.carOccurrenceCount,
                    flags = rem.flags,
                    note = normalizedNote
                )
                val entry = DtcHistoryEntry(
                    key = key,
                    ecu = rem.ecu,
                    code = rem.code,
                    rawId = rem.rawId,
                    rawDescription = rem.rawDescription,
                    status = DtcLifecycleStatus.ACTIVE,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs,
                    firstOdometerKm = odometerKm,
                    lastOdometerKm = odometerKm,
                    carMileageKm = rem.carMileageKm,
                    carFirstAppearMileageKm = rem.carFirstAppearMileageKm,
                    carOccurrenceCount = rem.carOccurrenceCount,
                    carAgingCount = rem.carAgingCount,
                    flags = rem.flags,
                    timesDetected = 1,
                    timesCleared = 0,
                    isRecurring = false,
                    persistedAfterLastClear = true,
                    userNote = normalizedNote,
                    events = listOf(ev)
                )
                map[key] = entry
                emitted.add(EmittedDtcEvent(ev, entry))
            }
        }

        return ReconcileResult(sortEntries(map.values), emitted)
    }

    fun updateNote(existing: List<DtcHistoryEntry>, key: String, note: String?): List<DtcHistoryEntry> {
        val cleaned = note?.trim()?.takeIf { it.isNotEmpty() }
        return existing.map { entry ->
            if (entry.key == key) entry.copy(userNote = cleaned) else entry
        }
    }

    fun deleteEntry(existing: List<DtcHistoryEntry>, key: String): List<DtcHistoryEntry> {
        return existing.filterNot { it.key == key }
    }

    fun enrichScannedRecords(
        scanned: List<ScannedDtcRecord>,
        history: List<DtcHistoryEntry>
    ): List<ScannedDtcRecord> {
        val byKey = history.associateBy { it.key }
        return scanned.map { rec ->
            val entry = byKey[keyFor(rec.ecu, rec.rawId)]
            if (entry == null) {
                rec
            } else {
                rec.copy(
                    firstSeenMs = entry.firstSeenMs,
                    lastSeenMs = entry.lastSeenMs,
                    firstOdometerKm = entry.firstOdometerKm,
                    lastOdometerKm = entry.lastOdometerKm,
                    carMileageKm = rec.carMileageKm ?: entry.carMileageKm,
                    carFirstAppearMileageKm = rec.carFirstAppearMileageKm ?: entry.carFirstAppearMileageKm,
                    carOccurrenceCount = rec.carOccurrenceCount ?: entry.carOccurrenceCount,
                    carAgingCount = rec.carAgingCount ?: entry.carAgingCount
                )
            }
        }
    }

    private fun appendEvent(existing: List<DtcTimelineEvent>, ev: DtcTimelineEvent): List<DtcTimelineEvent> {
        val combined = existing + ev
        return if (combined.size > MAX_TIMELINE_EVENTS) {
            combined.takeLast(MAX_TIMELINE_EVENTS)
        } else {
            combined
        }
    }

    private fun sortEntries(entries: Collection<DtcHistoryEntry>): List<DtcHistoryEntry> {
        return entries.sortedWith(
            compareBy<DtcHistoryEntry>(
                {
                    when (it.status) {
                        DtcLifecycleStatus.ACTIVE -> if (it.isRecurring || it.persistedAfterLastClear) 0 else 1
                        DtcLifecycleStatus.CLEARED -> 2
                        DtcLifecycleStatus.RESOLVED -> 3
                    }
                },
                { -maxOf(it.lastSeenMs, it.lastClearedMs ?: 0L) }
            )
        )
    }
}

class DtcHistoryStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, HISTORY_FILE_NAME)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun load(): List<DtcHistoryEntry> {
        return try {
            if (!file.exists()) return emptyList()
            val raw = file.readText(Charsets.UTF_8).trimStart('\uFEFF')
            json.decodeFromString<DtcHistoryFile>(raw).entries
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(entries: List<DtcHistoryEntry>) {
        try {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(DtcHistoryFile(entries = entries))
            val tmp = File(file.parentFile, "$HISTORY_FILE_NAME.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun findByKey(ecu: String, rawId: String): DtcHistoryEntry? {
        val key = DtcHistoryReconciler.keyFor(ecu, rawId)
        return load().firstOrNull { it.key == key }
    }

    fun updateNote(key: String, note: String?): List<DtcHistoryEntry> {
        val updated = DtcHistoryReconciler.updateNote(load(), key, note)
        save(updated)
        return updated
    }

    fun deleteEntry(key: String): List<DtcHistoryEntry> {
        val updated = DtcHistoryReconciler.deleteEntry(load(), key)
        save(updated)
        return updated
    }

    fun clearAll() {
        save(emptyList())
    }

    companion object {
        private const val HISTORY_FILE_NAME = "dtc_history.json"
    }
}
