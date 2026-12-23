package lu.fisch.canze.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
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
    private val stateLock = Any()
    private val detector = TripChargeDetector()
    private val json = Json { encodeDefaults = true }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastSampleSavedMs = 0L

    @Volatile
    private var lastSnapshotSavedMs = 0L

    @Volatile
    private var lastCellSnapshotSavedMs = 0L

    @Volatile
    private var lastSnapshotSoh: Double? = null

    @Volatile
    private var started = false

    @Volatile
    private var detectorStateRestored = false

    @Volatile
    private var locationUpdatesRegistered = false

    @Volatile
    private var lastFixLat: Double? = null

    @Volatile
    private var lastFixLon: Double? = null

    @Volatile
    private var lastFixMs: Long = 0L

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lastFixLat = location.latitude
            lastFixLon = location.longitude
            lastFixMs = System.currentTimeMillis()
        }

        @Deprecated("Deprecated in Android API")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    private const val SAMPLE_INTERVAL_MS = 10_000L
    private const val LOCATION_UPDATE_INTERVAL_MS = 30_000L
    private const val LOCATION_UPDATE_MIN_DIST_M = 50f
    private const val LOCATION_FRESH_MS = 5 * 60_000L
    private const val SNAPSHOT_INTERVAL_MS = 5 * 60_000L
    private const val CELL_SNAPSHOT_MIN_INTERVAL_MS = 2 * 60_000L
    private const val CORE_POLL_INTERVAL_MS = 5_000
    private const val BMS_HIST_POLL_INTERVAL_MS = 60_000
    private const val BASELINE_PREFS_NAME = "canze_telemetry_baseline"
    private const val BMS_HISTORY_PREFS_NAME = "canze_telemetry_bms_history"
    private const val BMS_HISTORY_JSON_KEY = "slots_json"
    private const val BMS_HISTORY_SIG_KEY = "slots_sig"
    private const val BMS_HISTORY_DIRTY_KEY = "dirty"
    private const val DETECTOR_STATE_PREFS_NAME = "canze_telemetry_detector_state"
    private const val DETECTOR_STATE_KEY = "active_state_json"

    private const val SID_BMS_HIST_KM_0 = "${Sid.Preamble_KM}240"
    private const val SID_BMS_HIST_SOC_0 = "${Sid.Preamble_SOC}168"
    private const val SID_BMS_HIST_TMP_0 = "${Sid.Preamble_TMP}96"
    private const val SID_BMS_HIST_DUR_0 = "${Sid.Preamble_DUR}168"

    @Volatile
    private var lastBaseline: ChargeBaseline? = null

    private val BMS_HIST_SIDS: List<String> = buildList {
        add(Sid.Total_kWh)
        add(Sid.Counter_Full)
        add(Sid.Counter_Partial)
        for (i in 0 until 10) {
            add("${Sid.Preamble_KM}${240 - i * 24}")
            add("${Sid.Preamble_END}${96 - i * 8}")
            add("${Sid.Preamble_TYP}${96 - i * 8}")
            add("${Sid.Preamble_SOC}${168 - i * 16}")
            add("${Sid.Preamble_TMP}${96 - i * 8}")
            add("${Sid.Preamble_DUR}${168 - i * 16}")
        }
    }

    private val CORE_TELEMETRY_SIDS = listOf(
        Sid.SoC,
        Sid.RealSoC,
        Sid.SOH,
        Sid.EVC_Odometer,
        Sid.RangeEstimate,
        Sid.RealSpeed,
        Sid.AvailableEnergy,
        Sid.HvTemp,
        Sid.ExternalTemp,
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
        synchronized(stateLock) {
            if (lastBaseline == null) {
                lastBaseline = loadBaseline(context.applicationContext)
            }
            if (!detectorStateRestored) {
                detectorStateRestored = true
                loadDetectorState(context.applicationContext)?.let { detector.restoreState(it) }
            }
        }
        if (!started) {
            started = true
            CORE_TELEMETRY_SIDS.forEach { sid ->
                CanzeFieldBridge.subscribe(sid, CORE_POLL_INTERVAL_MS)
            }
            BMS_HIST_SIDS.forEach { sid ->
                CanzeFieldBridge.subscribe(sid, BMS_HIST_POLL_INTERVAL_MS)
            }
            CanzeFieldBridge.telemetryHook = { onFieldUpdated() }
            // Keep active charge/trip sessions open across brief Bluetooth blips;
            // they are finalized by idle timeout or on explicit stop().
            CanzeFieldBridge.onBluetoothDisconnected = null
            startLocationUpdates(context.applicationContext)
        } else if (!locationUpdatesRegistered) {
            startLocationUpdates(context.applicationContext)
        }
    }

    fun stop() {
        flushActiveSessions()
        appContext?.let { stopLocationUpdates(it) }
        if (started) {
            CORE_TELEMETRY_SIDS.forEach { sid ->
                CanzeFieldBridge.unsubscribe(sid)
            }
            BMS_HIST_SIDS.forEach { sid ->
                CanzeFieldBridge.unsubscribe(sid)
            }
            started = false
        }
        CanzeFieldBridge.telemetryHook = null
        CanzeFieldBridge.onBluetoothDisconnected = null
    }

    fun flushActiveSessions() {
        val ctx = appContext ?: return
        val (events, stateSnap) = synchronized(stateLock) {
            detector.flushActiveSessions() to detector.exportState()
        }
        saveDetectorState(ctx, stateSnap)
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
        val outsideTemp = num(Sid.ExternalTemp)
        val aux12 = num(Sid.Aux12V)
        val avgCons = num(Sid.AverageConsumption)
        val chaStatus = num(Sid.ChargingStatusDisplay)?.toInt()
        val plug = num(Sid.PlugConnected)?.toInt()
        val chaPower = num(Sid.ChargingPower)

        // Skip empty snapshots or known BMS sleep sentinel frames
        if (soc == null && odo == null && hvV == null && speed == null) return
        if ((soh != null && soh > 105.0) || (hvTemp != null && hvTemp >= 75.0) || (hvV != null && hvV >= 480.0)) return

        val sample = TelemetrySampleEntity(
            id = UUID.randomUUID().toString(),
            timestampMs = now,
            soc = soc, realSoc = realSoc, soh = soh, odometerKm = odo,
            rangeKm = range, speedKmh = speed, powerKw = powerKw,
            availEnergyKwh = availE, batteryTempAvg = hvTemp, outsideTemp = outsideTemp,
            hvVoltage = hvV, hvCurrent = hvA, aux12V = aux12,
            avgConsumptionKwh100 = avgCons,
            chargingStatus = chaStatus, plugConnected = plug,
            chargingPowerKw = chaPower, synced = false
        )

        val loc = getLastKnownLatLon(ctx)
        val totalKwh = num(Sid.Total_kWh)
        val countFull = num(Sid.Counter_Full)?.toInt()
        val countPartial = num(Sid.Counter_Partial)?.toInt()
        val totalCount = if (countFull != null && countPartial != null) countFull + countPartial else null
        val bmsSlot = BmsChargeSlot(
            odometerKm = num(SID_BMS_HIST_KM_0),
            endSoc = num(SID_BMS_HIST_SOC_0),
            tempC = num(SID_BMS_HIST_TMP_0),
            durationMin = num(SID_BMS_HIST_DUR_0)?.toInt()
        ).takeIf { it.isValid }

        val bmsHistorySlots = (0 until 10).mapNotNull { i ->
            val km = num("${Sid.Preamble_KM}${240 - i * 24}")
            val endSoc = num("${Sid.Preamble_SOC}${168 - i * 16}")
            if (km == null || km <= 0.0 || endSoc == null || endSoc !in 0.0..100.0) {
                null
            } else {
                BmsChargeHistoryDto(
                    slotIndex = i,
                    odometerKm = km,
                    endSoc = endSoc,
                    durationMin = num("${Sid.Preamble_DUR}${168 - i * 16}")?.toInt(),
                    tempC = num("${Sid.Preamble_TMP}${96 - i * 8}"),
                    chargeType = num("${Sid.Preamble_TYP}${96 - i * 8}")?.toInt(),
                    endStatus = num("${Sid.Preamble_END}${96 - i * 8}")?.toInt(),
                    observedAtMs = now
                )
            }
        }
        if (bmsHistorySlots.isNotEmpty()) {
            persistBmsChargeHistoryIfChanged(ctx, bmsHistorySlots)
        }

        val offlineCharge: ChargeSessionEntity?
        var updatedBaseline: ChargeBaseline?
        val events: TripChargeDetector.DetectionEvents
        val detectorStateSnap: TripChargeDetector.ActiveDetectorState

        synchronized(stateLock) {
            val prevBaseline = lastBaseline
            val activelyChargingNow = plug == 1 && (
                chaStatus == 3 || (powerKw ?: 0.0) > 0.4 || (chaPower ?: 0.0) > 0.4
            )
            val sameOdoAsBaseline = prevBaseline?.odometerKm == null ||
                odo == null ||
                kotlin.math.abs(odo - prevBaseline.odometerKm) <= BmsChargeHistoryReconciler.MAX_PARKED_ODO_DELTA_KM
            val continuingActiveCharge = detector.hasActiveCharge() && activelyChargingNow && sameOdoAsBaseline

            val waitingForFullReconnectData = prevBaseline != null &&
                (now - prevBaseline.timestampMs) >= BmsChargeHistoryReconciler.MIN_GAP_MS &&
                (soc == null || availE == null)

            offlineCharge = if (!waitingForFullReconnectData && !continuingActiveCharge) {
                BmsChargeHistoryReconciler.reconcile(
                    baseline = prevBaseline,
                    current = ReconcileInput(
                        timestampMs = now,
                        soc = soc,
                        availEnergyKwh = availE,
                        odometerKm = odo,
                        speedKmh = speed,
                        batteryTempAvg = hvTemp,
                        totalChargedKwh = totalKwh,
                        totalChargeCount = totalCount,
                        latestBmsSlot = bmsSlot,
                        lat = loc?.first,
                        lon = loc?.second
                    )
                )
            } else {
                null
            }

            // Update persisted baseline whenever we have valid SoC/energy/odometer data,
            // except while waiting for both SoC and AvailableEnergy after a long disconnect gap.
            updatedBaseline = if (!waitingForFullReconnectData && !continuingActiveCharge && (soc != null || availE != null || totalKwh != null)) {
                ChargeBaseline(
                    timestampMs = now,
                    soc = soc ?: prevBaseline?.soc,
                    availEnergyKwh = availE ?: prevBaseline?.availEnergyKwh,
                    odometerKm = odo ?: prevBaseline?.odometerKm,
                    totalChargedKwh = totalKwh ?: prevBaseline?.totalChargedKwh,
                    totalChargeCount = totalCount ?: prevBaseline?.totalChargeCount,
                    lastBmsHistSignature = bmsSlot?.signature() ?: prevBaseline?.lastBmsHistSignature
                ).also { lastBaseline = it }
            } else {
                null
            }

            events = if (waitingForFullReconnectData) {
                // Defer finalizing an active charge from a previous session until both
                // SoC and AvailableEnergy arrive so reconciliation runs with the pre-gap baseline.
                TripChargeDetector.DetectionEvents()
            } else {
                detector.process(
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
                        lon = loc?.second,
                        plugConnected = plug,
                        hvPowerKw = powerKw,
                        outsideTemp = outsideTemp
                    )
                )
            }
            // Immediately advance persisted baseline when a live charge finishes recently so
            // BmsChargeHistoryReconciler cannot re-emit an overlapping offline charge.
            // If the finished charge was stale (finalized after a long gap), reconciliation
            // has already run above and updatedBaseline reflects the new post-gap state.
            val finishedChg = events.finishedCharge
            val effectiveBaseline = if (
                finishedChg != null &&
                (now - finishedChg.endTimeMs) < BmsChargeHistoryReconciler.MIN_GAP_MS
            ) {
                ChargeBaseline(
                    timestampMs = now,
                    soc = soc ?: finishedChg.endSoc,
                    availEnergyKwh = availE ?: prevBaseline?.availEnergyKwh,
                    odometerKm = odo ?: finishedChg.odometerKm ?: prevBaseline?.odometerKm,
                    totalChargedKwh = totalKwh ?: prevBaseline?.totalChargedKwh,
                    totalChargeCount = totalCount ?: prevBaseline?.totalChargeCount,
                    lastBmsHistSignature = bmsSlot?.signature() ?: prevBaseline?.lastBmsHistSignature
                ).also { lastBaseline = it }
            } else {
                updatedBaseline
            }
            detectorStateSnap = detector.exportState()
            effectiveBaseline?.let { saveBaseline(ctx, it) }
        }

        val effectiveChargeKw = maxOf(
            chaPower ?: 0.0,
            if (plug == 1) (powerKw ?: 0.0) else 0.0
        )
        if (soc != null && effectiveChargeKw > ChargingCurveEngine.MIN_POWER_KW && (chaStatus == 3 || plug == 1)) {
            ChargingCurveTracker.record(soc = soc, powerKw = effectiveChargeKw, tempC = hvTemp, timestampMs = now)
        }

        saveDetectorState(ctx, detectorStateSnap)

        scope.launch {
            val dao = TelemetryDatabase.getInstance(ctx).telemetryDao()
            dao.insertSample(sample)
            offlineCharge?.let { dao.insertCharge(it) }
            events.finishedTrip?.let { dao.insertTrip(it) }
            events.finishedCharge?.let { dao.insertCharge(it) }

            if (now - lastSnapshotSavedMs >= SNAPSHOT_INTERVAL_MS && (soh != null || hvV != null)) {
                val hasCells = CanzeFieldBridge.getCellVoltages96().any { !it.isNaN() && it > 1.0 && it < 5.0 }
                val sohChanged = soh != null && soh != lastSnapshotSoh
                if (hasCells || sohChanged || lastSnapshotSavedMs == 0L) {
                    lastSnapshotSavedMs = now
                    if (soh != null) lastSnapshotSoh = soh
                    saveHealthSnapshot(dao, now, odo, soh, availE, aux12, emptyList())
                }
            }
        }
    }

    /**
     * Save a 96-cell voltage snapshot directly from HeatmapCellvoltageActivity
     * (which polls legacy CanZE fields instead of CanzeFieldBridge).
     */
    fun recordCellSnapshot(context: Context, cellVoltages: DoubleArray) {
        val now = System.currentTimeMillis()
        if (now - lastCellSnapshotSavedMs < CELL_SNAPSHOT_MIN_INTERVAL_MS) return
        val cells = cellVoltages.filter { !it.isNaN() && it.isFinite() && it > 1.0 && it < 5.0 }
        if (cells.size < 96) return

        lastCellSnapshotSavedMs = now
        lastSnapshotSavedMs = now
        val ctx = context.applicationContext
        fun num(sid: String): Double? = CanzeFieldBridge.getDouble(sid).takeIf { !it.isNaN() && it.isFinite() }
        val odo = num(Sid.EVC_Odometer)
        val soh = num(Sid.SOH)
        val availE = num(Sid.AvailableEnergy)
        val aux12 = num(Sid.Aux12V)
        val soc = num(Sid.SoC)
        val realSoc = num(Sid.RealSoC)
        if (soh != null) lastSnapshotSoh = soh

        scope.launch {
            val dao = TelemetryDatabase.getInstance(ctx).telemetryDao()
            if (soc != null) {
                dao.insertSample(
                    TelemetrySampleEntity(
                        id = UUID.randomUUID().toString(),
                        timestampMs = now,
                        soc = soc, realSoc = realSoc, soh = soh, odometerKm = odo,
                        rangeKm = num(Sid.RangeEstimate), speedKmh = num(Sid.RealSpeed),
                        powerKw = null, availEnergyKwh = availE,
                        batteryTempAvg = num(Sid.HvTemp),
                        hvVoltage = num(Sid.TractionBatteryVoltage),
                        hvCurrent = num(Sid.TractionBatteryCurrent),
                        aux12V = aux12,
                        avgConsumptionKwh100 = num(Sid.AverageConsumption),
                        chargingStatus = num(Sid.ChargingStatusDisplay)?.toInt(),
                        plugConnected = num(Sid.PlugConnected)?.toInt(),
                        chargingPowerKw = num(Sid.ChargingPower),
                        synced = false
                    )
                )
            }
            saveHealthSnapshot(
                dao = dao,
                now = now,
                odo = odo,
                soh = soh,
                availE = availE,
                aux12 = aux12,
                activeDtcs = emptyList(),
                explicitCells = cells
            )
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

    fun recordDtcEvents(context: Context, events: List<DtcEventEntity>) {
        if (events.isEmpty()) return
        val ctx = context.applicationContext
        scope.launch {
            try {
                TelemetryDatabase.getInstance(ctx).telemetryDao().insertDtcEvents(events)
            } catch (_: Exception) {
            }
        }
    }

    fun updateDtcEventNote(context: Context, id: String, note: String?) {
        val ctx = context.applicationContext
        scope.launch {
            try {
                TelemetryDatabase.getInstance(ctx).telemetryDao().updateDtcEventNote(id, note)
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(context: Context) {
        if (locationUpdatesRegistered) return
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
            var registeredAny = false
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                runCatching {
                    lm.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        LOCATION_UPDATE_INTERVAL_MS,
                        LOCATION_UPDATE_MIN_DIST_M,
                        locationListener,
                        Looper.getMainLooper()
                    )
                    registeredAny = true
                }
            }
            if (hasFine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                runCatching {
                    lm.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        LOCATION_UPDATE_INTERVAL_MS,
                        LOCATION_UPDATE_MIN_DIST_M,
                        locationListener,
                        Looper.getMainLooper()
                    )
                    registeredAny = true
                }
            }
            locationUpdatesRegistered = registeredAny
        } catch (_: Exception) {
            locationUpdatesRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopLocationUpdates(context: Context) {
        if (!locationUpdatesRegistered) return
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.removeUpdates(locationListener)
        } catch (_: Exception) {
        } finally {
            locationUpdatesRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLatLon(context: Context): Pair<Double, Double>? {
        val now = System.currentTimeMillis()
        val cachedLat = lastFixLat
        val cachedLon = lastFixLon
        if (cachedLat != null && cachedLon != null && (now - lastFixMs) <= LOCATION_FRESH_MS) {
            return cachedLat to cachedLon
        }
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            val best = providers
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
            if (best != null) {
                lastFixLat = best.latitude
                lastFixLon = best.longitude
                lastFixMs = best.time
                best.latitude to best.longitude
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadBaseline(context: Context): ChargeBaseline? {
        val prefs = context.getSharedPreferences(BASELINE_PREFS_NAME, Context.MODE_PRIVATE)
        val ts = prefs.getLong("timestamp_ms", 0L)
        if (ts <= 0L) return null
        fun optDouble(key: String): Double? =
            if (prefs.contains(key)) prefs.getFloat(key, Float.NaN).toDouble().takeIf { it.isFinite() } else null
        fun optInt(key: String): Int? =
            if (prefs.contains(key)) prefs.getInt(key, 0) else null
        return ChargeBaseline(
            timestampMs = ts,
            soc = optDouble("soc"),
            availEnergyKwh = optDouble("avail_energy_kwh"),
            odometerKm = optDouble("odometer_km"),
            totalChargedKwh = optDouble("total_charged_kwh"),
            totalChargeCount = optInt("total_charge_count"),
            lastBmsHistSignature = prefs.getString("last_bms_sig", null)
        )
    }

    private fun saveBaseline(context: Context, baseline: ChargeBaseline) {
        val editor = context.getSharedPreferences(BASELINE_PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.putLong("timestamp_ms", baseline.timestampMs)
        baseline.soc?.let { editor.putFloat("soc", it.toFloat()) }
        baseline.availEnergyKwh?.let { editor.putFloat("avail_energy_kwh", it.toFloat()) }
        baseline.odometerKm?.let { editor.putFloat("odometer_km", it.toFloat()) }
        baseline.totalChargedKwh?.let { editor.putFloat("total_charged_kwh", it.toFloat()) }
        baseline.totalChargeCount?.let { editor.putInt("total_charge_count", it) }
        baseline.lastBmsHistSignature?.let { editor.putString("last_bms_sig", it) }
        editor.apply()
    }

    fun getPendingBmsChargeHistory(context: Context): List<BmsChargeHistoryDto> {
        val prefs = context.applicationContext.getSharedPreferences(BMS_HISTORY_PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(BMS_HISTORY_DIRTY_KEY, false)) return emptyList()
        val raw = prefs.getString(BMS_HISTORY_JSON_KEY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<BmsChargeHistoryDto>>(raw)
        }.getOrDefault(emptyList())
    }

    fun markBmsChargeHistorySynced(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(BMS_HISTORY_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(BMS_HISTORY_DIRTY_KEY, false).apply()
    }

    private fun persistBmsChargeHistoryIfChanged(context: Context, slots: List<BmsChargeHistoryDto>) {
        val sig = slots.joinToString("|") { s ->
            "${s.odometerKm.toInt()}:${s.endSoc.toInt()}:${s.durationMin ?: -1}:${s.chargeType ?: -1}:${s.endStatus ?: -1}"
        }
        val prefs = context.applicationContext.getSharedPreferences(BMS_HISTORY_PREFS_NAME, Context.MODE_PRIVATE)
        val prevSig = prefs.getString(BMS_HISTORY_SIG_KEY, null)
        if (sig == prevSig) return
        val encoded = runCatching { json.encodeToString(slots) }.getOrNull() ?: return
        prefs.edit()
            .putString(BMS_HISTORY_JSON_KEY, encoded)
            .putString(BMS_HISTORY_SIG_KEY, sig)
            .putBoolean(BMS_HISTORY_DIRTY_KEY, true)
            .apply()
    }

    private fun loadDetectorState(context: Context): TripChargeDetector.ActiveDetectorState? {
        val prefs = context.getSharedPreferences(DETECTOR_STATE_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(DETECTOR_STATE_KEY, null) ?: return null
        return runCatching {
            json.decodeFromString<TripChargeDetector.ActiveDetectorState>(raw)
        }.getOrNull()
    }

    private fun saveDetectorState(context: Context, state: TripChargeDetector.ActiveDetectorState) {
        val prefs = context.getSharedPreferences(DETECTOR_STATE_PREFS_NAME, Context.MODE_PRIVATE)
        if (state.activeTripStart == null && state.activeChargeStart == null) {
            prefs.edit().remove(DETECTOR_STATE_KEY).apply()
        } else {
            runCatching { json.encodeToString(state) }.getOrNull()?.let { encoded ->
                prefs.edit().putString(DETECTOR_STATE_KEY, encoded).apply()
            }
        }
    }

    private suspend fun saveHealthSnapshot(
        dao: TelemetryDao,
        now: Long,
        odo: Double?,
        soh: Double?,
        availE: Double?,
        aux12: Double?,
        activeDtcs: List<ActiveDtcDto>,
        explicitCells: List<Double>? = null
    ) {
        val cells = explicitCells ?: CanzeFieldBridge.getCellVoltages96().filter { !it.isNaN() && it > 1.0 && it < 5.0 }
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
