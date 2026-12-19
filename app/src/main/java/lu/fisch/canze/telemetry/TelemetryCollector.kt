package lu.fisch.canze.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.classes.Sid
import java.util.UUID

/**
 * Collects live CAN telemetry snapshots from CanzeFieldBridge at a gentle cadence
 * (~10 s for raw samples, ~5 min for full 96-cell health snapshots) and stores them
 * offline in Room for automatic home Wi-Fi sync.
 */
object TelemetryCollector {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val detector = TripChargeDetector()
    private val json = Json { encodeDefaults = true }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastSampleSavedMs = 0L

    @Volatile
    private var lastSnapshotSavedMs = 0L

    @Volatile
    private var started = false

    private const val SAMPLE_INTERVAL_MS = 10_000L
    private const val SNAPSHOT_INTERVAL_MS = 5 * 60_000L
    private const val CORE_POLL_INTERVAL_MS = 5_000

    private val CORE_TELEMETRY_SIDS = listOf(
        Sid.SoC,
        Sid.RealSoC,
        Sid.SOH,
        Sid.EVC_Odometer,
        Sid.RangeEstimate,
        Sid.RealSpeed,
        Sid.AvailableEnergy,
        Sid.HvTemp,
        Sid.Aux12V,
        Sid.AverageConsumption,
        Sid.ChargingStatusDisplay,
        Sid.PlugConnected,
        Sid.ChargingPower,
        Sid.TractionBatteryVoltage,
        Sid.TractionBatteryCurrent
    )

    fun start(context: Context) {
        appContext = context.applicationContext
        if (!started) {
            started = true
            CORE_TELEMETRY_SIDS.forEach { sid ->
                CanzeFieldBridge.subscribe(sid, CORE_POLL_INTERVAL_MS)
            }
            CanzeFieldBridge.telemetryHook = { onFieldUpdated() }
            CanzeFieldBridge.onBluetoothDisconnected = { flushActiveSessions() }
        }
    }

    fun stop() {
        flushActiveSessions()
        if (started) {
            CORE_TELEMETRY_SIDS.forEach { sid ->
                CanzeFieldBridge.unsubscribe(sid)
            }
            started = false
        }
        CanzeFieldBridge.telemetryHook = null
        CanzeFieldBridge.onBluetoothDisconnected = null
    }

    fun flushActiveSessions() {
        val ctx = appContext ?: return
        val events = detector.flushActiveSessions()
        if (events.finishedTrip != null || events.finishedCharge != null) {
            scope.launch {
                val dao = TelemetryDatabase.getInstance(ctx).telemetryDao()
                events.finishedTrip?.let { dao.insertTrip(it) }
                events.finishedCharge?.let { dao.insertCharge(it) }
            }
        }
    }

    private fun onFieldUpdated() {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        if (now - lastSampleSavedMs < SAMPLE_INTERVAL_MS) return
        lastSampleSavedMs = now

        fun num(sid: String): Double? = CanzeFieldBridge.getDouble(sid).takeIf { !it.isNaN() && it.isFinite() }

        val soc = num(Sid.SoC)
        val realSoc = num(Sid.RealSoC)
        val soh = num(Sid.SOH)
        val odo = num(Sid.EVC_Odometer)
        val range = num(Sid.RangeEstimate)
        val speed = num(Sid.RealSpeed)
        val hvV = num(Sid.TractionBatteryVoltage)
        val hvA = num(Sid.TractionBatteryCurrent)
        val powerKw = if (hvV != null && hvA != null) (hvV * hvA) / 1000.0 else null
        val availE = num(Sid.AvailableEnergy)
        val hvTemp = num(Sid.HvTemp)
        val aux12 = num(Sid.Aux12V)
        val avgCons = num(Sid.AverageConsumption)
        val chaStatus = num(Sid.ChargingStatusDisplay)?.toInt()
        val plug = num(Sid.PlugConnected)?.toInt()
        val chaPower = num(Sid.ChargingPower)

        // Skip empty snapshots when car is disconnected/asleep
        if (soc == null && odo == null && hvV == null && speed == null) return

        val sample = TelemetrySampleEntity(
            id = UUID.randomUUID().toString(),
            timestampMs = now,
            soc = soc, realSoc = realSoc, soh = soh, odometerKm = odo,
            rangeKm = range, speedKmh = speed, powerKw = powerKw,
            availEnergyKwh = availE, batteryTempAvg = hvTemp,
            hvVoltage = hvV, hvCurrent = hvA, aux12V = aux12,
            avgConsumptionKwh100 = avgCons,
            chargingStatus = chaStatus, plugConnected = plug,
            chargingPowerKw = chaPower, synced = false
        )

        val loc = getLastKnownLatLon(ctx)
        val events = detector.process(
            TelemetryInput(
                timestampMs = now,
                speedKmh = speed,
                odometerKm = odo,
                soc = soc,
                availEnergyKwh = availE,
                batteryTempAvg = hvTemp,
                chargingStatus = chaStatus,
                chargingPowerKw = chaPower,
                lat = loc?.first,
                lon = loc?.second
            )
        )

        scope.launch {
            val dao = TelemetryDatabase.getInstance(ctx).telemetryDao()
            dao.insertSample(sample)
            events.finishedTrip?.let { dao.insertTrip(it) }
            events.finishedCharge?.let { dao.insertCharge(it) }

            if (now - lastSnapshotSavedMs >= SNAPSHOT_INTERVAL_MS && (soh != null || hvV != null)) {
                lastSnapshotSavedMs = now
                saveHealthSnapshot(dao, now, odo, soh, availE, aux12, emptyList())
            }
        }
    }

    fun recordHealthSnapshotNow(context: Context, activeDtcs: List<ActiveDtcDto> = emptyList()) {
        val ctx = context.applicationContext
        fun num(sid: String): Double? = CanzeFieldBridge.getDouble(sid).takeIf { !it.isNaN() && it.isFinite() }
        val now = System.currentTimeMillis()
        scope.launch {
            val dao = TelemetryDatabase.getInstance(ctx).telemetryDao()
            saveHealthSnapshot(
                dao = dao,
                now = now,
                odo = num(Sid.EVC_Odometer),
                soh = num(Sid.SOH),
                availE = num(Sid.AvailableEnergy),
                aux12 = num(Sid.Aux12V),
                activeDtcs = activeDtcs
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLatLon(context: Context): Pair<Double, Double>? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            val best = providers
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
            if (best != null) best.latitude to best.longitude else null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun saveHealthSnapshot(
        dao: TelemetryDao,
        now: Long,
        odo: Double?,
        soh: Double?,
        availE: Double?,
        aux12: Double?,
        activeDtcs: List<ActiveDtcDto>
    ) {
        val cells = CanzeFieldBridge.getCellVoltages96().filter { !it.isNaN() && it > 1.0 && it < 5.0 }
        val temps = CanzeFieldBridge.getModuleTemps12().filter { !it.isNaN() && it > -40.0 && it < 90.0 }
        val minV = cells.minOrNull()
        val maxV = cells.maxOrNull()
        val imbalanceMv = if (minV != null && maxV != null) (maxV - minV) * 1000.0 else null

        dao.insertSnapshot(
            BatteryHealthSnapshotEntity(
                id = UUID.randomUUID().toString(),
                timestampMs = now,
                odometerKm = odo,
                soh = soh,
                availEnergyKwh = availE,
                cellVoltageMin = minV,
                cellVoltageMax = maxV,
                cellImbalanceMv = imbalanceMv,
                aux12V = aux12,
                cellVoltagesJson = json.encodeToString(cells),
                moduleTempsJson = json.encodeToString(temps),
                activeDtcsJson = json.encodeToString(activeDtcs),
                synced = false
            )
        )
    }
}
