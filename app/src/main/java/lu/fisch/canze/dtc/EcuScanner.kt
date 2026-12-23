package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import lu.fisch.canze.activities.MainActivity
import lu.fisch.canze.actors.Dtcs
import lu.fisch.canze.actors.Ecu
import lu.fisch.canze.actors.Ecus
import lu.fisch.canze.actors.Field
import lu.fisch.canze.actors.Fields
import lu.fisch.canze.actors.Frame
import lu.fisch.canze.actors.Frames
import lu.fisch.canze.bluetooth.BluetoothManager
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.devices.Device
import lu.fisch.canze.telemetry.ActiveDtcDto
import lu.fisch.canze.telemetry.DtcEventEntity
import lu.fisch.canze.telemetry.TelemetryCollector
import java.util.Locale
import kotlin.math.roundToInt

data class ScanProgress(
    val currentIndex: Int,
    val total: Int,
    val currentEcu: String
)

data class EcuClearOutcome(
    val ecu: String,
    val ecuName: String,
    val commandSucceeded: Boolean,
    val errorMessage: String? = null,
    val clearedDtcs: List<ScannedDtcRecord> = emptyList(),
    val persistedDtcs: List<ScannedDtcRecord> = emptyList()
)

data class ClearBatchResult(
    val outcomes: List<EcuClearOutcome>,
    val updatedActiveDtcs: List<ScannedDtcRecord>
)

private data class ExtendedDtcData(
    val mileageKm: Int? = null,
    val firstAppearMileageKm: Int? = null,
    val occurrenceCount: Int? = null,
    val agingCount: Int? = null
)

private data class EcuReadResult(
    val succeeded: Boolean,
    val dtcs: List<ScannedDtcRecord>
)

private data class ExtendedQueryResult(
    val data: String?,
    val abortEcuExtended: Boolean
)

private data class ExtendedReadOutcome(
    val data: ExtendedDtcData?,
    val abortEcuExtended: Boolean
)

object EcuScanner {

    private val busMutex = Mutex()

    fun reachableEcus(): List<Ecu> {
        return try {
            Ecus.getInstance().allEcus.filter { ecu ->
                ecu.fromId > 0 && ecu.fromId != 0x800 && ecu.fromId != 0x801
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Dynamically discovers DTC-capable ECUs for the user's active car model
     * by checking each ECU's `getDtcs` command and bundled `*_Fields.csv` asset.
     */
    fun dtcSupportedEcus(): List<Ecu> {
        val assetDir = MainActivity.getAssetPrefix().trimEnd('/')
        val availableAssets = try {
            if (assetDir.isNotEmpty()) {
                MainActivity.getInstance()?.assets?.list(assetDir)?.toSet()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        return reachableEcus().filter { ecu ->
            val mnemonic = ecu.mnemonic ?: return@filter false
            !ecu.getDtcs.isNullOrBlank() &&
                (availableAssets == null || "${mnemonic}_Fields.csv" in availableAssets)
        }
    }

    fun currentOdometerKm(): Double? {
        val evc = CanzeFieldBridge.getDouble(Sid.EVC_Odometer)
        if (!evc.isNaN() && evc.isFinite() && evc > 0.0) return evc
        return null
    }

    private suspend fun <T> withExclusiveDevice(
        preCheck: (() -> String?)? = null,
        block: suspend (Device) -> Result<T>
    ): Result<T> = withContext(Dispatchers.IO) {
        if (!busMutex.tryLock()) {
            return@withContext Result.failure(
                IllegalStateException("Another diagnostic operation is already in progress.")
            )
        }
        try {
            val device = MainActivity.device
            val btConnected = try {
                BluetoothManager.getInstance().isConnected
            } catch (_: Exception) {
                false
            }
            if (device == null || !btConnected) {
                CanzeFieldBridge.refreshConnectionState()
                return@withContext Result.failure(
                    IllegalStateException("Vgate OBD2 adapter is not connected.")
                )
            }

            preCheck?.invoke()?.let { err ->
                return@withContext Result.failure(IllegalStateException(err))
            }

            try {
                device.stopPollerAndJoin()
                if (!device.initDevice(1)) {
                    return@withContext Result.failure(
                        IllegalStateException("OBD2 adapter initialization failed.")
                    )
                }
                block(device)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                restorePolling()
            }
        } finally {
            busMutex.unlock()
        }
    }

    private fun toActiveDtcDtos(
        records: List<ScannedDtcRecord>,
        dtcRepo: DtcGuideRepository
    ): List<ActiveDtcDto> = records.map { rec ->
        val guide = dtcRepo.lookup(rec.ecu, rec.code, rec.rawId)
        ActiveDtcDto(
            ecu = rec.ecu,
            code = rec.code,
            severity = guide?.severity ?: "WARNING",
            titleCs = guide?.titleCs ?: rec.rawDescription.ifBlank { "Unknown code ${rec.code}" }
        )
    }

    private fun failedClearOutcome(ecu: Ecu, errorMessage: String): EcuClearOutcome {
        val mnemonic = ecu.mnemonic ?: "ECU"
        return EcuClearOutcome(
            ecu = mnemonic,
            ecuName = ecu.name ?: mnemonic,
            commandSucceeded = false,
            errorMessage = errorMessage
        )
    }

    suspend fun scanAllDtcs(
        context: Context,
        dtcRepo: DtcGuideRepository,
        onProgress: (ScanProgress) -> Unit
    ): Result<List<ScannedDtcRecord>> {
        val ecus = dtcSupportedEcus()
        return withExclusiveDevice(
            preCheck = { if (ecus.isEmpty()) "No DTC-capable ECUs are defined for this vehicle model." else null }
        ) { device ->
            val odometerKm = currentOdometerKm()
            val found = mutableListOf<ScannedDtcRecord>()
            val scannedEcusOk = mutableSetOf<String>()

            ecus.forEachIndexed { idx, ecu ->
                val mnemonic = ecu.mnemonic ?: "ECU"
                onProgress(ScanProgress(idx + 1, ecus.size, mnemonic))
                val readRes = readEcuDtcs(device, ecu, readExtendedData = true)
                if (readRes.succeeded) {
                    scannedEcusOk.add(mnemonic)
                }
                for (rec in readRes.dtcs) {
                    if (found.none { it.ecu == rec.ecu && it.rawId == rec.rawId && it.flags == rec.flags }) {
                        found.add(rec)
                    }
                }
            }

            val nowMs = System.currentTimeMillis()
            val historyStore = DtcHistoryStore(context)
            val reconcile = DtcHistoryReconciler.reconcileFullScan(
                existing = historyStore.load(),
                scanned = found,
                nowMs = nowMs,
                odometerKm = odometerKm,
                scannedEcus = scannedEcusOk
            )
            historyStore.save(reconcile.entries)

            val enrichedFound = DtcHistoryReconciler.enrichScannedRecords(found, reconcile.entries)
            DiagnosticsCacheStore(context).saveDtcScan(
                scannedEcusCount = ecus.size,
                dtcs = enrichedFound,
                respondedEcusCount = scannedEcusOk.size
            )

            val eventEntities = reconcile.emittedEvents.map { toEventEntity(it, dtcRepo) }
            TelemetryCollector.recordDtcEvents(context, eventEntities)
            TelemetryCollector.recordHealthSnapshotNow(context, toActiveDtcDtos(enrichedFound, dtcRepo))
            Result.success(enrichedFound)
        }
    }

    suspend fun clearEcusDtcs(
        context: Context,
        dtcRepo: DtcGuideRepository,
        ecuMnemonics: List<String>,
        userNote: String? = null,
        onProgress: (ScanProgress) -> Unit
    ): Result<ClearBatchResult> {
        val targetSet = ecuMnemonics.map { it.uppercase(Locale.US) }.toSet()
        val targets = dtcSupportedEcus().filter { (it.mnemonic ?: "").uppercase(Locale.US) in targetSet }
        return withExclusiveDevice(
            preCheck = {
                val speed = CanzeFieldBridge.getDouble(Sid.RealSpeed)
                when {
                    !speed.isNaN() && speed.isFinite() && speed > 1.0 ->
                        "Cannot clear DTCs while vehicle is moving (${speed.roundToInt()} km/h)."
                    targets.isEmpty() ->
                        "No matching ECUs selected for clearing."
                    else -> null
                }
            }
        ) { device ->
            val odometerKm = currentOdometerKm()
            val cacheStore = DiagnosticsCacheStore(context)
            val historyStore = DtcHistoryStore(context)
            var currentActive = cacheStore.load().activeDtcs.toMutableList()
            var currentHistory = historyStore.load()
            val allEmitted = mutableListOf<EmittedDtcEvent>()
            val outcomes = mutableListOf<EcuClearOutcome>()

            targets.forEachIndexed { idx, ecu ->
                val mnemonic = ecu.mnemonic ?: "ECU"
                onProgress(ScanProgress(idx + 1, targets.size, mnemonic))

                val previousForEcu = currentActive.filter { it.ecu.equals(mnemonic, ignoreCase = true) }
                if (!loadEcuDefinitions(ecu)) {
                    outcomes.add(failedClearOutcome(ecu, "ECU definition missing"))
                    return@forEachIndexed
                }

                if (!ensureDiagSession(device, ecu)) {
                    outcomes.add(failedClearOutcome(ecu, "Diagnostic session rejected"))
                    return@forEachIndexed
                }

                val filter = Integer.toHexString(ecu.fromId)
                val clearField = Fields.getInstance().getBySID("$filter.54ffffff.0")
                if (clearField == null) {
                    outcomes.add(failedClearOutcome(ecu, "Clear command not supported"))
                    return@forEachIndexed
                }

                val clearMsg = try {
                    device.requestFrame(clearField.frame)
                } catch (e: Exception) {
                    outcomes.add(failedClearOutcome(ecu, e.message ?: "Clear request failed"))
                    return@forEachIndexed
                }

                val respData = clearMsg.data ?: ""
                if (clearMsg.isError || !respData.startsWith("54")) {
                    outcomes.add(
                        failedClearOutcome(
                            ecu,
                            clearMsg.error?.takeIf { it.isNotBlank() } ?: "Unexpected response [$respData]"
                        )
                    )
                    return@forEachIndexed
                }

                // Allow ECU a moment to update fault memory before re-reading
                delay(300L)
                val remainingForEcu = readEcuDtcs(device, ecu, readExtendedData = false).dtcs
                val remainingKeys = remainingForEcu.map { DtcHistoryReconciler.keyFor(it.ecu, it.rawId) }.toSet()
                val clearedForEcu = previousForEcu.filter {
                    DtcHistoryReconciler.keyFor(it.ecu, it.rawId) !in remainingKeys
                }

                val nowMs = System.currentTimeMillis()
                val reconcile = DtcHistoryReconciler.reconcileEcuClear(
                    existing = currentHistory,
                    ecu = mnemonic,
                    remainingAfterClear = remainingForEcu,
                    nowMs = nowMs,
                    odometerKm = odometerKm,
                    userNote = userNote
                )
                currentHistory = reconcile.entries
                allEmitted.addAll(reconcile.emittedEvents)

                currentActive = currentActive
                    .filterNot { it.ecu.equals(mnemonic, ignoreCase = true) }
                    .toMutableList()
                val enrichedRemaining = DtcHistoryReconciler.enrichScannedRecords(remainingForEcu, currentHistory)
                currentActive.addAll(enrichedRemaining)

                outcomes.add(
                    EcuClearOutcome(
                        ecu = mnemonic,
                        ecuName = ecu.name ?: mnemonic,
                        commandSucceeded = true,
                        clearedDtcs = clearedForEcu,
                        persistedDtcs = enrichedRemaining
                    )
                )
            }

            historyStore.save(currentHistory)
            cacheStore.updateActiveDtcs(currentActive)
            TelemetryCollector.recordDtcEvents(context, allEmitted.map { toEventEntity(it, dtcRepo) })
            TelemetryCollector.recordHealthSnapshotNow(context, toActiveDtcDtos(currentActive, dtcRepo))
            Result.success(ClearBatchResult(outcomes, currentActive))
        }
    }

    private fun loadEcuDefinitions(ecu: Ecu): Boolean {
        return try {
            val prefix = MainActivity.getAssetPrefix()
            val mnemonic = ecu.mnemonic ?: return false
            val fieldsAsset = "${prefix}${mnemonic}_Fields.csv"
            val assetManager = MainActivity.getInstance()?.assets
            if (assetManager != null) {
                try {
                    assetManager.open(fieldsAsset).use { }
                } catch (_: Exception) {
                    return false
                }
            }
            Frames.getInstance().load(ecu)
            Fields.getInstance().load(fieldsAsset)
            Dtcs.getInstance().load(
                "${prefix}${mnemonic}_Dtcs.csv",
                "${prefix}${mnemonic}_Tests.csv"
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureDiagSession(device: Device, ecu: Ecu): Boolean {
        if (MainActivity.isPh2() && MainActivity.pokeSecureGateway) {
            try {
                Frames.getInstance().getById(0x18daf1d2, "5003")?.let { device.requestFrame(it) }
            } catch (_: Exception) {
            }
        }
        if (!ecu.sessionRequired) return true
        val filter = Integer.toHexString(ecu.fromId)
        val diagField = Fields.getInstance().getBySID("$filter.${ecu.startDiag}.0") ?: return false
        val msg = device.requestFrame(diagField.frame)
        return !msg.isError && (msg.data ?: "").lowercase(Locale.US).startsWith(ecu.startDiag.lowercase(Locale.US))
    }

    private fun readEcuDtcs(
        device: Device,
        ecu: Ecu,
        readExtendedData: Boolean
    ): EcuReadResult {
        if (!loadEcuDefinitions(ecu)) return EcuReadResult(succeeded = false, dtcs = emptyList())
        if (!ensureDiagSession(device, ecu)) return EcuReadResult(succeeded = false, dtcs = emptyList())

        val filter = Integer.toHexString(ecu.fromId)
        val getDtcsRaw = ecu.getDtcs ?: ""
        val found = mutableListOf<ScannedDtcRecord>()
        var anySuccess = false
        var extendedSupported = readExtendedData

        for (getDtc in getDtcsRaw.split(";").filter { it.isNotBlank() }) {
            val field = Fields.getInstance().getBySID("$filter.$getDtc.16") ?: continue
            val message = device.requestFrame(field.frame)
            if (message.isError) continue
            val backRes = message.data ?: continue
            if (!backRes.startsWith("59")) continue
            anySuccess = true

            var i = 6
            while (i <= backRes.length - 8) {
                try {
                    val flags = Integer.parseInt(backRes.substring(i + 6, i + 8), 16)
                    if (flags != 0x50 && flags != 0x10) {
                        val rawId = backRes.substring(i, i + 6).uppercase(Locale.US)
                        val displayCode = Dtcs.getInstance().getDisplayCodeById(rawId) ?: rawId
                        val desc = Dtcs.getInstance().getDescriptionById(rawId) ?: ""
                        val flagDesc = Dtcs.getInstance().getFlagDescription(flags) ?: ""

                        val ext = if (extendedSupported && rawId.length == 6) {
                            val outcome = readDtcExtendedData(device, ecu, rawId)
                            if (outcome.abortEcuExtended) {
                                extendedSupported = false
                            }
                            outcome.data
                        } else {
                            null
                        }

                        val record = ScannedDtcRecord(
                            ecu = ecu.mnemonic ?: "ECU",
                            code = displayCode,
                            rawId = rawId,
                            flags = flagDesc,
                            rawDescription = desc,
                            carMileageKm = ext?.mileageKm,
                            carFirstAppearMileageKm = ext?.firstAppearMileageKm,
                            carOccurrenceCount = ext?.occurrenceCount,
                            carAgingCount = ext?.agingCount
                        )
                        if (found.none { it.ecu == record.ecu && it.rawId == record.rawId && it.flags == record.flags }) {
                            found.add(record)
                        }
                    }
                } catch (_: Exception) {
                }
                i += 8
            }
        }
        return EcuReadResult(succeeded = anySuccess, dtcs = found)
    }

    /**
     * Best-effort UDS 19 06 extended data read (mileage, occurrence counter, aging counter).
     * Unsupported ECUs silently abort further 19 06 probes on that ECU to avoid timeout hangs.
     */
    private fun readDtcExtendedData(device: Device, ecu: Ecu, rawIdHex: String): ExtendedReadOutcome {
        val cleanId = rawIdHex.lowercase(Locale.US)
        if (cleanId.length != 6) return ExtendedReadOutcome(null, abortEcuExtended = false)

        var aborted = false
        fun probe(rec: String): String? {
            if (aborted) return null
            val res = requestExtendedRecord(device, ecu, cleanId, rec)
            if (res.abortEcuExtended) aborted = true
            return res.data
        }

        val mileageKm = probe("80")?.let { parseExtendedMileage(it, "80") }
        val agingCount = probe("81")?.let { parseExtendedByte(it, "81") }
        val occurrenceCount = probe("82")?.let { parseExtendedByte(it, "82") }
        val firstAppearKm = probe("87")?.let { parseExtendedMileage(it, "87") }

        val data = if (mileageKm != null || agingCount != null || occurrenceCount != null || firstAppearKm != null) {
            ExtendedDtcData(
                mileageKm = mileageKm,
                firstAppearMileageKm = firstAppearKm,
                occurrenceCount = occurrenceCount,
                agingCount = agingCount
            )
        } else {
            null
        }
        return ExtendedReadOutcome(data, abortEcuExtended = aborted)
    }

    internal fun parseExtendedMileage(dataHex: String, recHex: String): Int? {
        return try {
            val data = dataHex.lowercase(Locale.US)
            val rec = recHex.lowercase(Locale.US)
            // Expected response: 5906 <6-hex rawId> <2-hex status> <2-hex recId> <6-hex km>
            if (!data.startsWith("5906") || data.length < 20) return null
            if (data.substring(12, 14) != rec) return null
            val km = Integer.parseInt(data.substring(14, 20), 16)
            if (km in 1..999_999) km else null
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseExtendedByte(dataHex: String, recHex: String): Int? {
        return try {
            val data = dataHex.lowercase(Locale.US)
            val rec = recHex.lowercase(Locale.US)
            // Expected response: 5906 <6-hex rawId> <2-hex status> <2-hex recId> <2-hex val>
            if (!data.startsWith("5906") || data.length < 16) return null
            if (data.substring(12, 14) != rec) return null
            val value = Integer.parseInt(data.substring(14, 16), 16)
            if (value in 0..254) value else null
        } catch (_: Exception) {
            null
        }
    }

    private fun requestExtendedRecord(
        device: Device,
        ecu: Ecu,
        rawIdLower: String,
        recHex: String
    ): ExtendedQueryResult {
        val respPrefix = "5906$rawIdLower$recHex"
        val frame = Frame(ecu.fromId, 0, ecu, respPrefix, null)
        // Frame.getRequestId() converts response prefix 5906... -> request 1906...
        val msg = device.requestFrame(frame)
        if (msg.isError) return ExtendedQueryResult(data = null, abortEcuExtended = true)
        val data = (msg.data ?: "").lowercase(Locale.US)
        if (data.startsWith("7f1911") || data.startsWith("7f1912")) {
            return ExtendedQueryResult(data = null, abortEcuExtended = true)
        }
        if (data.startsWith("7f") || !data.startsWith("5906$rawIdLower")) {
            return ExtendedQueryResult(data = null, abortEcuExtended = false)
        }
        return ExtendedQueryResult(data = data, abortEcuExtended = false)
    }

    private fun toEventEntity(emitted: EmittedDtcEvent, dtcRepo: DtcGuideRepository): DtcEventEntity {
        val entry = emitted.entry
        val ev = emitted.event
        val guide = dtcRepo.lookup(entry.ecu, entry.code, entry.rawId)
        return DtcEventEntity(
            id = ev.id,
            timestampMs = ev.timestampMs,
            ecu = entry.ecu,
            code = entry.code,
            rawId = entry.rawId,
            eventType = ev.type.name,
            severity = guide?.severity ?: "WARNING",
            titleCs = guide?.titleCs ?: entry.rawDescription.ifBlank { entry.code },
            flags = ev.flags,
            odometerKm = ev.odometerKm,
            carMileageKm = ev.carMileageKm,
            carOccurrenceCount = ev.carOccurrenceCount,
            timesDetected = entry.timesDetected,
            timesCleared = entry.timesCleared,
            isRecurring = entry.isRecurring,
            note = ev.note ?: entry.userNote,
            synced = false
        )
    }

    suspend fun scanAllFirmwares(
        context: Context,
        onProgress: (ScanProgress) -> Unit
    ): Result<List<EcuFirmwareRecord>> {
        val ecus = reachableEcus()
        return withExclusiveDevice(
            preCheck = { if (ecus.isEmpty()) "No supported ECUs found." else null }
        ) {
            val results = mutableListOf<EcuFirmwareRecord>()
            Frames.getInstance().load()
            Fields.getInstance().load()

            if (MainActivity.isPh2() && MainActivity.pokeSecureGateway) {
                queryFrame(Frames.getInstance().getById(0x18daf1d2, "5003"))
            }

            ecus.forEachIndexed { idx, ecu ->
                val mnemonic = ecu.mnemonic ?: "ECU"
                onProgress(ScanProgress(idx + 1, ecus.size, mnemonic))

                if (ecu.sessionRequired) {
                    val startFrame = Frames.getInstance().getById(ecu.fromId, ecu.startDiag)
                    queryFrame(startFrame)
                }

                var diagVersion = ""
                var supplier = ""
                var soft = ""
                var version = ""

                val frame6180 = queryFrame(Frames.getInstance().getById(ecu.fromId, "6180"))
                if (frame6180 != null) {
                    for (field in frame6180.allFields) {
                        when (field.from) {
                            56 -> diagVersion = formatFirmwareField(field)
                            64 -> supplier = formatFirmwareField(field)
                            128 -> soft = formatFirmwareField(field)
                            144 -> version = formatFirmwareField(field)
                        }
                    }
                } else {
                    queryFrame(Frames.getInstance().getById(ecu.fromId, "62f1a0"))?.allFields?.firstOrNull()?.let {
                        diagVersion = formatFirmwareField(it)
                    }
                    queryFrame(Frames.getInstance().getById(ecu.fromId, "62f18a"))?.allFields?.firstOrNull()?.let {
                        supplier = formatFirmwareField(it)
                    }
                    queryFrame(Frames.getInstance().getById(ecu.fromId, "62f194"))?.allFields?.firstOrNull()?.let {
                        soft = formatFirmwareField(it)
                    }
                    queryFrame(Frames.getInstance().getById(ecu.fromId, "62f195"))?.allFields?.firstOrNull()?.let {
                        version = formatFirmwareField(it)
                    }
                }

                val reachable = diagVersion.isNotEmpty() || supplier.isNotEmpty() || soft.isNotEmpty() || version.isNotEmpty()
                results.add(
                    EcuFirmwareRecord(
                        ecu = mnemonic,
                        ecuName = ecu.name ?: "",
                        fromIdHex = String.format(Locale.US, "0x%X", ecu.fromId),
                        diagVersion = diagVersion,
                        supplier = supplier,
                        soft = soft,
                        version = version,
                        reachable = reachable
                    )
                )
            }

            DiagnosticsCacheStore(context).saveFirmwareScan(results)

            val fwHistoryStore = FirmwareHistoryStore(context)
            val fwReconcile = FirmwareHistoryReconciler.reconcile(
                existing = fwHistoryStore.load(),
                scanned = results,
                nowMs = System.currentTimeMillis(),
                odometerKm = currentOdometerKm()
            )
            fwHistoryStore.save(fwReconcile.file)
            if (fwReconcile.newChanges.isNotEmpty()) {
                FirmwareNotificationHelper.notifyFirmwareChanges(context, fwReconcile.newChanges)
            }

            Result.success(results)
        }
    }

    private fun queryFrame(frame: Frame?): Frame? {
        if (frame == null) return null
        val device = MainActivity.device ?: return null
        return try {
            val message = device.requestFrame(frame)
            if (message.isError) return null
            message.onMessageCompleteEvent()
            frame
        } catch (_: Exception) {
            null
        }
    }

    private fun formatFirmwareField(field: Field): String {
        return try {
            when {
                field.isString -> field.stringValue?.trim() ?: ""
                (field.to - field.from) < 8 -> String.format(Locale.US, "%02X", field.value.toInt())
                else -> String.format(Locale.US, "%04X", field.value.toInt())
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun restorePolling() {
        try {
            Frames.getInstance().load()
            Fields.getInstance().load()
            MainActivity.device?.clearAllFields()
            MainActivity.getInstance()?.registerApplicationFields()
            CanzeFieldBridge.resubscribeAll()
            MainActivity.device?.initConnection()
        } catch (_: Exception) {
        }
    }
}
