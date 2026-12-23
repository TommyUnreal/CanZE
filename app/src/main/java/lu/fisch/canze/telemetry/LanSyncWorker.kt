package lu.fisch.canze.telemetry

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lu.fisch.canze.BuildConfig
import lu.fisch.canze.config.AppConfigStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class SyncOutcome(
    val success: Boolean,
    val shouldRetry: Boolean,
    val sentCount: Int,
    val message: String
)

/**
 * Uploads queued offline telemetry to the local home server (configured serverUrl)
 * ONLY when connected to an unmetered Wi-Fi network (or when manually triggered).
 */
class LanSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val outcome = syncNowDirect(applicationContext)
        return when {
            outcome.success -> Result.success()
            outcome.shouldRetry -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "zoe_lan_wifi_sync"

        private val client = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()

        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        /**
         * Performs an immediate direct LAN sync (used by both WorkManager and the
         * in-app "Synchronizovat" button for instant <1s feedback).
         */
        suspend fun syncNowDirect(context: Context): SyncOutcome = withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val store = AppConfigStore(appContext)
            val config = store.load()
            if (config.serverUrl.isBlank()) {
                val msg = "Missing server URL"
                store.setLastSyncStatus(msg)
                return@withContext SyncOutcome(false, false, 0, msg)
            }
            if (config.apiKey.isBlank()) {
                val msg = "Missing API key — import configuration"
                store.setLastSyncStatus(msg)
                return@withContext SyncOutcome(false, false, 0, msg)
            }

            // Fast reachability probe to home LAN server
            val healthOk = runCatching {
                val req = Request.Builder()
                    .url("${config.serverUrl}/api/health")
                    .get()
                    .build()
                client.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)

            if (!healthOk) {
                val msg = "Home server unreachable (outside home Wi-Fi)"
                store.setLastSyncStatus(msg)
                return@withContext SyncOutcome(false, true, 0, msg)
            }

            val dao = TelemetryDatabase.getInstance(appContext).telemetryDao()
            val samples = dao.getUnsyncedSamples()
            val trips = dao.getUnsyncedTrips()
            val charges = dao.getUnsyncedCharges()
            val snapshots = dao.getUnsyncedSnapshots()
            val dtcEvents = dao.getUnsyncedDtcEvents()
            val bmsHistory = TelemetryCollector.getPendingBmsChargeHistory(appContext)

            if (samples.isEmpty() && trips.isEmpty() && charges.isEmpty() && snapshots.isEmpty() && dtcEvents.isEmpty() && bmsHistory.isEmpty()) {
                val msg = "All synced (0 pending records)"
                store.setLastSyncTimeMs(System.currentTimeMillis())
                store.setLastSyncStatus(msg)
                return@withContext SyncOutcome(true, false, 0, msg)
            }

            val payload = IngestPayload(
                vin = config.vin,
                appVersion = BuildConfig.VERSION_NAME,
                samples = samples.map {
                    SampleDto(
                        id = it.id, timestampMs = it.timestampMs, soc = it.soc,
                        realSoc = it.realSoc, soh = it.soh, odometerKm = it.odometerKm,
                        rangeKm = it.rangeKm, speedKmh = it.speedKmh, powerKw = it.powerKw,
                        availEnergyKwh = it.availEnergyKwh, batteryTempAvg = it.batteryTempAvg,
                        outsideTemp = it.outsideTemp,
                        hvVoltage = it.hvVoltage, hvCurrent = it.hvCurrent, aux12V = it.aux12V,
                        avgConsumptionKwh100 = it.avgConsumptionKwh100,
                        chargingStatus = it.chargingStatus, plugConnected = it.plugConnected,
                        chargingPowerKw = it.chargingPowerKw
                    )
                },
                trips = trips.map {
                    TripDto(
                        id = it.id, startTimeMs = it.startTimeMs, endTimeMs = it.endTimeMs,
                        startOdometerKm = it.startOdometerKm, endOdometerKm = it.endOdometerKm,
                        distanceKm = it.distanceKm, startSoc = it.startSoc, endSoc = it.endSoc,
                        energyUsedKwh = it.energyUsedKwh,
                        avgConsumptionKwh100 = it.avgConsumptionKwh100,
                        avgSpeedKmh = it.avgSpeedKmh, avgBatteryTemp = it.avgBatteryTemp,
                        avgOutsideTemp = it.avgOutsideTemp,
                        startLat = it.startLat, startLon = it.startLon,
                        endLat = it.endLat, endLon = it.endLon
                    )
                },
                charges = charges.map {
                    ChargeDto(
                        id = it.id, startTimeMs = it.startTimeMs, endTimeMs = it.endTimeMs,
                        startSoc = it.startSoc, endSoc = it.endSoc, chargedKwh = it.chargedKwh,
                        maxPowerKw = it.maxPowerKw, avgPowerKw = it.avgPowerKw,
                        maxBatteryTemp = it.maxBatteryTemp, odometerKm = it.odometerKm,
                        lat = it.lat, lon = it.lon
                    )
                },
                snapshots = snapshots.map {
                    val cells = runCatching { json.decodeFromString<List<Double>>(it.cellVoltagesJson) }.getOrDefault(emptyList())
                    val temps = runCatching { json.decodeFromString<List<Double>>(it.moduleTempsJson) }.getOrDefault(emptyList())
                    val dtcs = runCatching { json.decodeFromString<List<ActiveDtcDto>>(it.activeDtcsJson) }.getOrDefault(emptyList())
                    HealthSnapshotDto(
                        id = it.id, timestampMs = it.timestampMs, odometerKm = it.odometerKm,
                        soh = it.soh, availEnergyKwh = it.availEnergyKwh,
                        cellVoltageMin = it.cellVoltageMin, cellVoltageMax = it.cellVoltageMax,
                        cellImbalanceMv = it.cellImbalanceMv, aux12V = it.aux12V,
                        cellVoltages = cells, moduleTemps = temps, activeDtcs = dtcs
                    )
                },
                bmsChargeHistory = bmsHistory,
                dtcEvents = dtcEvents.map {
                    DtcEventDto(
                        id = it.id, timestampMs = it.timestampMs, ecu = it.ecu,
                        code = it.code, rawId = it.rawId, eventType = it.eventType,
                        severity = it.severity, titleCs = it.titleCs, flags = it.flags,
                        odometerKm = it.odometerKm, carMileageKm = it.carMileageKm,
                        carOccurrenceCount = it.carOccurrenceCount,
                        timesDetected = it.timesDetected, timesCleared = it.timesCleared,
                        isRecurring = it.isRecurring, note = it.note
                    )
                }
            )

            val bodyJson = json.encodeToString(payload)
            val req = Request.Builder()
                .url("${config.serverUrl}/api/v1/ingest")
                .header("X-API-Key", config.apiKey)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        if (samples.isNotEmpty()) dao.markSamplesSynced(samples.map { it.id })
                        if (trips.isNotEmpty()) dao.markTripsSynced(trips.map { it.id })
                        if (charges.isNotEmpty()) dao.markChargesSynced(charges.map { it.id })
                        if (snapshots.isNotEmpty()) dao.markSnapshotsSynced(snapshots.map { it.id })
                        if (dtcEvents.isNotEmpty()) dao.markDtcEventsSynced(dtcEvents.map { it.id })
                        if (bmsHistory.isNotEmpty()) TelemetryCollector.markBmsChargeHistorySynced(appContext)

                        dao.pruneSyncedSamples(System.currentTimeMillis() - 14L * 24L * 3600L * 1000L)

                        val total = samples.size + trips.size + charges.size + snapshots.size + dtcEvents.size + bmsHistory.size
                        val msg = "OK: uploaded $total records"
                        store.setLastSyncTimeMs(System.currentTimeMillis())
                        store.setLastSyncStatus(msg)
                        SyncOutcome(true, false, total, msg)
                    } else {
                        val msg = "Chyba serveru HTTP ${resp.code}"
                        store.setLastSyncStatus(msg)
                        val retry = resp.code != 401 && resp.code != 403
                        SyncOutcome(false, retry, 0, msg)
                    }
                }
            } catch (e: Exception) {
                val msg = "Transfer error: ${e.message ?: "unknown"}"
                store.setLastSyncStatus(msg)
                SyncOutcome(false, true, 0, msg)
            }
        }

        fun schedulePeriodic(context: Context, wifiOnly: Boolean = true) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<LanSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun enqueueNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<LanSyncWorker>().build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
