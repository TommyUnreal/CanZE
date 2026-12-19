package lu.fisch.canze.dtc

import android.content.Context
import kotlinx.coroutines.Dispatchers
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
import lu.fisch.canze.telemetry.ActiveDtcDto
import lu.fisch.canze.telemetry.TelemetryCollector
import java.util.Locale

data class ScanProgress(
    val currentIndex: Int,
    val total: Int,
    val currentEcu: String
)

object EcuScanner {

    fun reachableEcus(): List<Ecu> {
        return try {
            Ecus.getInstance().allEcus.filter { ecu ->
                ecu.fromId > 0 &&
                    ecu.fromId != 0x800 &&
                    ecu.fromId != 0x801 &&
                    !ecu.aliases.contains("AIRBAG") &&
                    !ecu.aliases.contains("ESC")
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun scanAllDtcs(
        context: Context,
        dtcRepo: DtcGuideRepository,
        onProgress: (ScanProgress) -> Unit
    ): Result<List<ScannedDtcRecord>> = withContext(Dispatchers.IO) {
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

        val ecus = reachableEcus()
        if (ecus.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No supported ECUs found.")
            )
        }

        val found = mutableListOf<ScannedDtcRecord>()
        try {
            device.stopPollerAndJoin()
            if (!device.initDevice(1)) {
                return@withContext Result.failure(
                    IllegalStateException("OBD2 adapter initialization failed.")
                )
            }

            ecus.forEachIndexed { idx, ecu ->
                onProgress(ScanProgress(idx + 1, ecus.size, ecu.mnemonic ?: "ECU"))
                val loaded = try {
                    Frames.getInstance().load(ecu)
                    Fields.getInstance().load(MainActivity.getAssetPrefix() + ecu.mnemonic + "_Fields.csv")
                    Dtcs.getInstance().load(
                        MainActivity.getAssetPrefix() + ecu.mnemonic + "_Dtcs.csv",
                        MainActivity.getAssetPrefix() + ecu.mnemonic + "_Tests.csv"
                    )
                    true
                } catch (_: Exception) {
                    false
                }
                if (!loaded) return@forEachIndexed

                val filter = Integer.toHexString(ecu.fromId)
                if (ecu.sessionRequired) {
                    val diagField = Fields.getInstance().getBySID("$filter.${ecu.startDiag}.0")
                    if (diagField != null) {
                        val msg = device.requestFrame(diagField.frame)
                        if (msg.isError || !msg.data.lowercase(Locale.US).startsWith(ecu.startDiag.lowercase(Locale.US))) {
                            return@forEachIndexed
                        }
                    } else {
                        return@forEachIndexed
                    }
                }

                val getDtcsRaw = ecu.getDtcs ?: ""
                for (getDtc in getDtcsRaw.split(";").filter { it.isNotBlank() }) {
                    val field = Fields.getInstance().getBySID("$filter.$getDtc.16") ?: continue
                    val message = device.requestFrame(field.frame)
                    if (message.isError) continue
                    val backRes = message.data ?: continue
                    if (!backRes.startsWith("59")) continue

                    var i = 6
                    while (i <= backRes.length - 8) {
                        try {
                            val flags = Integer.parseInt(backRes.substring(i + 6, i + 8), 16)
                            if (flags != 0x50 && flags != 0x10) {
                                val rawId = backRes.substring(i, i + 6)
                                val displayCode = Dtcs.getInstance().getDisplayCodeById(rawId) ?: rawId
                                val desc = Dtcs.getInstance().getDescriptionById(rawId) ?: ""
                                val flagDesc = Dtcs.getInstance().getFlagDescription(flags) ?: ""
                                val record = ScannedDtcRecord(
                                    ecu = ecu.mnemonic ?: "ECU",
                                    code = displayCode,
                                    rawId = rawId,
                                    flags = flagDesc,
                                    rawDescription = desc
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
            }

            DiagnosticsCacheStore(context).saveDtcScan(ecus.size, found)
            val mappedDtcs = found.map { rec ->
                val guide = dtcRepo.lookup(rec.ecu, rec.code, rec.rawId)
                ActiveDtcDto(
                    ecu = rec.ecu,
                    code = rec.code,
                    severity = guide?.severity ?: "WARNING",
                    titleCs = guide?.titleCs ?: rec.rawDescription.ifBlank { "Unknown code ${rec.code}" }
                )
            }
            TelemetryCollector.recordHealthSnapshotNow(context, mappedDtcs)
            Result.success(found)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            restorePolling()
        }
    }

    suspend fun scanAllFirmwares(
        context: Context,
        onProgress: (ScanProgress) -> Unit
    ): Result<List<EcuFirmwareRecord>> = withContext(Dispatchers.IO) {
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

        val ecus = reachableEcus()
        if (ecus.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No supported ECUs found.")
            )
        }

        val results = mutableListOf<EcuFirmwareRecord>()
        try {
            device.stopPollerAndJoin()
            if (!device.initDevice(1)) {
                return@withContext Result.failure(
                    IllegalStateException("OBD2 adapter initialization failed.")
                )
            }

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
            Result.success(results)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            restorePolling()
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
