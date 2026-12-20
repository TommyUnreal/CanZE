package lu.fisch.canze.telemetry

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.ui.components.ChartPoint

@Serializable
data class DrivingSampleInput(
    val timestampMs: Long,
    val speedKmh: Double? = null,
    val hvVoltage: Double? = null,
    val hvCurrent: Double? = null,
    val availEnergyKwh: Double? = null,
    val soc: Double? = null,
    val rangeKm: Double? = null,
    val carAvgConsumption: Double? = null,
    val bestAvgConsumption: Double? = null,
    val worstAvgConsumption: Double? = null,
    val chargingStatus: Int? = null,
    val plugConnected: Int? = null,
    val chargingPowerKw: Double? = null,
    val soh: Double? = null
)

@Serializable
data class RollingSegment(
    val distKm: Double,
    val energyKwh: Double,
    val timestampMs: Long = 0L
)

@Serializable
data class DrivingTripState(
    val tripActive: Boolean = false,
    val tripStartTimeMs: Long = 0L,
    val tripLastUpdateMs: Long = 0L,
    val tripMovingTimeMs: Long = 0L,
    val tripDistanceKm: Double = 0.0,
    val tripEnergyUsedKwh: Double = 0.0,
    val startAvailEnergyKwh: Double? = null,
    val tripStartRangeKm: Double? = null,
    val tripAvgSpeedKmh: Double? = null,
    val tripAvgConsumptionKwh100: Double? = null,
    val rolling1kmConsumptionKwh100: Double? = null,
    val tripEnergySeries: List<ChartPoint> = emptyList(),
    val tripSocSeries: List<ChartPoint> = emptyList(),
    val tripRangeSeries: List<ChartPoint> = emptyList(),
    val lastCarAvgConsumption: Double? = null,
    val lastBestAvgConsumption: Double? = null,
    val lastWorstAvgConsumption: Double? = null,
    val rollingSegments: List<RollingSegment> = emptyList(),
    val lastMovingMs: Long = 0L,
    val lastSeriesRecordMs: Long = 0L
) {
    /** Alias reflecting the responsive hybrid 150 m / 12 s instantaneous window. */
    val instantConsumptionKwh100: Double?
        get() = rolling1kmConsumptionKwh100
}

/**
 * Pure-Kotlin trip & rolling-1km consumption engine for live driving telemetry.
 * Sign convention on Renault ZOE Q210:
 *   hvVoltage * hvCurrent / 1000.0 is negative when discharging/driving, positive when regenerating.
 *   Therefore drivePowerKw = -(hvVoltage * hvCurrent) / 1000.0 (positive = consumption, negative = regen).
 */
class DrivingTripEngine {

    private var state = DrivingTripState()

    fun getState(): DrivingTripState = state

    fun restore(saved: DrivingTripState) {
        state = saved
    }

    fun resetTrip(): DrivingTripState {
        state = DrivingTripState(
            lastCarAvgConsumption = state.lastCarAvgConsumption,
            lastBestAvgConsumption = state.lastBestAvgConsumption,
            lastWorstAvgConsumption = state.lastWorstAvgConsumption
        )
        return state
    }

    fun exportForPersistence(maxSeriesPoints: Int = MAX_PERSISTED_SERIES_POINTS): DrivingTripState {
        return state.copy(
            tripEnergySeries = downsample(state.tripEnergySeries, maxSeriesPoints),
            tripSocSeries = downsample(state.tripSocSeries, maxSeriesPoints),
            tripRangeSeries = downsample(state.tripRangeSeries, maxSeriesPoints)
        )
    }

    fun process(input: DrivingSampleInput): DrivingTripState {
        val now = input.timestampMs
        val prev = state

        // Always update last known car consumption metrics when valid
        val carAvg = input.carAvgConsumption.validPositiveOrNull(prev.lastCarAvgConsumption)
        val bestAvg = input.bestAvgConsumption.validPositiveOrNull(prev.lastBestAvgConsumption)
        val worstAvgRaw = input.worstAvgConsumption.takeIf { it.isFiniteNonNull() && it!! >= 5.0 && it <= 99.9 }
        val worstAvg = worstAvgRaw ?: prev.lastWorstAvgConsumption

        val acPower = input.chargingPowerKw ?: 0.0
        val rawHvKw = if (input.hvVoltage.isFiniteNonNull() && input.hvCurrent.isFiniteNonNull()) {
            (input.hvVoltage!! * input.hvCurrent!!) / 1000.0
        } else {
            null
        }
        val drivePowerKw = rawHvKw?.let { -it }
        val dcChargingKw = if (input.plugConnected == 1 && rawHvKw != null) rawHvKw else 0.0
        val isCharging = input.chargingStatus == 3 || acPower > 0.4 || dcChargingKw > 0.4

        val speed = input.speedKmh.takeIfFinite() ?: 0.0
        val isMoving = speed > 2.0 && !isCharging

        // Detect new trip start after idle timeout (>= 3 minutes)
        val idleTooLong = prev.lastMovingMs > 0L && (now - prev.lastMovingMs) >= TRIP_IDLE_RESET_MS
        val startingNewTrip = isMoving && (!prev.tripActive || idleTooLong)

        var working = if (startingNewTrip) {
            DrivingTripState(
                tripActive = true,
                tripStartTimeMs = now,
                tripLastUpdateMs = now,
                startAvailEnergyKwh = input.availEnergyKwh.takeIfFinite(),
                lastCarAvgConsumption = carAvg,
                lastBestAvgConsumption = bestAvg,
                lastWorstAvgConsumption = worstAvg,
                lastMovingMs = now
            )
        } else {
            prev.copy(
                lastCarAvgConsumption = carAvg,
                lastBestAvgConsumption = bestAvg,
                lastWorstAvgConsumption = worstAvg,
                startAvailEnergyKwh = prev.startAvailEnergyKwh ?: input.availEnergyKwh.takeIfFinite()
            )
        }

        // Integrate distance, moving time, and energy
        val dtMs = if (prev.tripLastUpdateMs > 0L && !startingNewTrip) {
            (now - prev.tripLastUpdateMs).coerceIn(0L, MAX_DT_MS)
        } else {
            0L
        }

        if (isMoving && dtMs > 0L) {
            val dtHours = dtMs / 3_600_000.0
            val distDeltaKm = speed * dtHours
            val energyDeltaKwh = if (drivePowerKw != null) drivePowerKw * dtHours else 0.0

            val newMovingMs = working.tripMovingTimeMs + dtMs
            val newDistKm = working.tripDistanceKm + distDeltaKm
            val newEnergyKwh = working.tripEnergyUsedKwh + energyDeltaKwh

            // Hybrid instantaneous consumption rolling window (150 m OR 12 s)
            val segs = if (drivePowerKw != null && distDeltaKm > 0.0) {
                trimRollingSegments(working.rollingSegments + RollingSegment(distDeltaKm, energyDeltaKwh, now), now)
            } else {
                trimRollingSegments(working.rollingSegments, now)
            }

            val rollingDist = segs.sumOf { it.distKm }
            val rollingEnergy = segs.sumOf { it.energyKwh }
            val rollingCons = if (rollingDist >= MIN_INSTANT_DIST_KM) {
                ((rollingEnergy / rollingDist) * 100.0).coerceIn(-50.0, 99.9)
            } else {
                working.rolling1kmConsumptionKwh100
            }

            working = working.copy(
                tripActive = true,
                tripLastUpdateMs = now,
                tripMovingTimeMs = newMovingMs,
                tripDistanceKm = newDistKm,
                tripEnergyUsedKwh = newEnergyKwh,
                rollingSegments = segs,
                rolling1kmConsumptionKwh100 = rollingCons,
                lastMovingMs = now
            )
        } else if (isMoving) {
            working = working.copy(
                tripActive = true,
                tripLastUpdateMs = now,
                lastMovingMs = now
            )
        } else if (working.tripActive && (isCharging || idleTooLong)) {
            working = working.copy(
                tripActive = false,
                tripLastUpdateMs = now
            )
        } else if (working.tripActive) {
            // Keep trip timestamp updated while parked briefly so dtMs stays bounded on resume.
            // Clear instantaneous consumption after > 10 s stationary to avoid showing stale values.
            val stationaryTooLong = working.lastMovingMs > 0L && (now - working.lastMovingMs) > STATIONARY_CLEAR_INSTANT_MS
            working = working.copy(
                tripLastUpdateMs = now,
                rolling1kmConsumptionKwh100 = if (stationaryTooLong) null else working.rolling1kmConsumptionKwh100
            )
        }

        // Derive trip average speed
        val tripAvgSpeed = if (working.tripMovingTimeMs >= MIN_AVG_SPEED_TIME_MS && working.tripDistanceKm >= MIN_AVG_SPEED_DIST_KM) {
            working.tripDistanceKm / (working.tripMovingTimeMs / 3_600_000.0)
        } else {
            working.tripAvgSpeedKmh
        }

        // Derive trip average consumption (prefer AvailEnergy delta once >= 0.3 kWh, else integrated HV energy)
        val tripAvgCons = if (!isCharging && working.tripActive && working.tripDistanceKm >= MIN_AVG_CONS_DIST_KM) {
            val availDelta = if (working.startAvailEnergyKwh != null && input.availEnergyKwh.isFiniteNonNull()) {
                working.startAvailEnergyKwh - input.availEnergyKwh!!
            } else {
                null
            }
            val effectiveEnergyUsed = if (availDelta != null && kotlin.math.abs(availDelta) >= 0.3) {
                availDelta
            } else {
                working.tripEnergyUsedKwh
            }
            ((effectiveEnergyUsed / working.tripDistanceKm) * 100.0).coerceIn(-50.0, 99.9)
        } else {
            working.tripAvgConsumptionKwh100
        }

        // Record full-trip series points (every >= 5s or when value changes noticeably)
        val energyVal = input.availEnergyKwh.takeIfFinite()
        val socVal = input.soc.takeIfFinite()
        val effectiveRange = RangeEstimator.resolveEffectiveRangeKm(
            rawRangeKm = input.rangeKm.takeIfFinite(),
            availEnergyKwh = energyVal,
            soc = socVal,
            soh = input.soh.takeIfFinite(),
            tripAvgCons = tripAvgCons,
            carAvgCons = carAvg
        )
        val rangeVal = effectiveRange?.km

        val startRange = working.tripStartRangeKm ?: rangeVal

        val timeElapsed = now - working.lastSeriesRecordMs >= SERIES_RECORD_INTERVAL_MS
        val energyChanged = energyVal != null && (working.tripEnergySeries.lastOrNull()?.value?.let { kotlin.math.abs(it - energyVal) >= 0.05 } ?: true)
        val socChanged = socVal != null && (working.tripSocSeries.lastOrNull()?.value?.let { kotlin.math.abs(it - socVal) >= 0.1 } ?: true)
        val rangeChanged = rangeVal != null && (working.tripRangeSeries.lastOrNull()?.value?.let { kotlin.math.abs(it - rangeVal) >= 0.5 } ?: true)

        val shouldRecordSeries = !isCharging && (working.tripActive || working.tripEnergySeries.isEmpty()) &&
            (timeElapsed || energyChanged || socChanged || rangeChanged)

        var eSeries = working.tripEnergySeries
        var sSeries = working.tripSocSeries
        var rSeries = working.tripRangeSeries
        var lastSeriesMs = working.lastSeriesRecordMs

        if (shouldRecordSeries && (energyVal != null || socVal != null || rangeVal != null)) {
            lastSeriesMs = now
            if (energyVal != null && (timeElapsed || energyChanged || eSeries.isEmpty())) {
                eSeries = appendCapped(eSeries, ChartPoint(now, energyVal), MAX_MEMORY_SERIES_POINTS)
            }
            if (socVal != null && (timeElapsed || socChanged || sSeries.isEmpty())) {
                sSeries = appendCapped(sSeries, ChartPoint(now, socVal), MAX_MEMORY_SERIES_POINTS)
            }
            if (rangeVal != null && (timeElapsed || rangeChanged || rSeries.isEmpty())) {
                rSeries = appendCapped(rSeries, ChartPoint(now, rangeVal), MAX_MEMORY_SERIES_POINTS)
            }
        }

        working = working.copy(
            tripStartRangeKm = startRange,
            tripAvgSpeedKmh = tripAvgSpeed,
            tripAvgConsumptionKwh100 = tripAvgCons,
            tripEnergySeries = eSeries,
            tripSocSeries = sSeries,
            tripRangeSeries = rSeries,
            lastSeriesRecordMs = lastSeriesMs
        )
        state = working
        return working
    }

    private fun trimRollingSegments(segments: List<RollingSegment>, nowMs: Long): List<RollingSegment> {
        val mutable = segments.toMutableList()
        // Drop segments older than the max time window (when timestamp is available)
        mutable.removeAll { it.timestampMs > 0L && (nowMs - it.timestampMs) > INSTANT_ROLLING_WINDOW_MS }
        var totalDist = mutable.sumOf { it.distKm }
        if (totalDist <= INSTANT_ROLLING_WINDOW_KM) return mutable
        while (mutable.isNotEmpty() && totalDist > INSTANT_ROLLING_WINDOW_KM) {
            val first = mutable[0]
            val excess = totalDist - INSTANT_ROLLING_WINDOW_KM
            if (first.distKm <= excess) {
                mutable.removeAt(0)
                totalDist -= first.distKm
            } else {
                val keepFrac = (first.distKm - excess) / first.distKm
                mutable[0] = first.copy(
                    distKm = first.distKm * keepFrac,
                    energyKwh = first.energyKwh * keepFrac
                )
                totalDist = INSTANT_ROLLING_WINDOW_KM
            }
        }
        return mutable
    }

    private fun appendCapped(list: List<ChartPoint>, pt: ChartPoint, cap: Int): List<ChartPoint> {
        val next = list + pt
        return if (next.size <= cap) next else downsample(next, cap)
    }

    private fun downsample(list: List<ChartPoint>, maxPoints: Int): List<ChartPoint> {
        if (list.size <= maxPoints || maxPoints < 2) return list
        val result = ArrayList<ChartPoint>(maxPoints)
        val step = (list.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints) {
            val idx = (i * step).toInt().coerceIn(0, list.lastIndex)
            result.add(list[idx])
        }
        return result
    }

    private fun Double?.isFiniteNonNull(): Boolean = this != null && !this.isNaN() && this.isFinite()
    private fun Double?.takeIfFinite(): Double? = if (this.isFiniteNonNull()) this else null
    private fun Double?.validPositiveOrNull(fallback: Double?): Double? =
        if (this.isFiniteNonNull() && this!! > 0.0) this else fallback

    companion object {
        const val TRIP_IDLE_RESET_MS = 3 * 60 * 1000L
        const val INSTANT_ROLLING_WINDOW_KM = 0.15
        const val INSTANT_ROLLING_WINDOW_MS = 12_000L
        const val MIN_INSTANT_DIST_KM = 0.02
        const val STATIONARY_CLEAR_INSTANT_MS = 10_000L
        const val ROLLING_WINDOW_KM = INSTANT_ROLLING_WINDOW_KM
        const val MIN_ROLLING_DIST_KM = MIN_INSTANT_DIST_KM
        const val MIN_AVG_SPEED_TIME_MS = 5_000L
        const val MIN_AVG_SPEED_DIST_KM = 0.05
        const val MIN_AVG_CONS_DIST_KM = 0.10
        const val MAX_DT_MS = 10_000L
        const val SERIES_RECORD_INTERVAL_MS = 5_000L
        const val MAX_MEMORY_SERIES_POINTS = 2000
        const val MAX_PERSISTED_SERIES_POINTS = 240
    }
}

/**
 * Android singleton wiring DrivingTripEngine to CanzeFieldBridge and SharedPreferences.
 */
object DrivingTripTracker {

    private const val PREFS_NAME = "canze_driving_trip_state"
    private const val STATE_KEY = "trip_state_json"
    private const val PROCESS_THROTTLE_MS = 1_000L
    private const val PERSIST_THROTTLE_MS = 10_000L
    private const val CONSUMPTION_POLL_INTERVAL_MS = 10_000

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val engine = DrivingTripEngine()

    private val _state = MutableStateFlow(DrivingTripState())
    val state: StateFlow<DrivingTripState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var started = false

    @Volatile
    private var lastProcessedMs = 0L

    @Volatile
    private var lastPersistedMs = 0L

    private val engineLock = Any()

    private val extraSids = listOf(
        Sid.BestAverageConsumption,
        Sid.WorstAverageConsumption
    )

    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!started) {
            started = true
            loadFromPrefs(ctx)?.let {
                synchronized(engineLock) {
                    engine.restore(it)
                }
                _state.value = it
            }
            extraSids.forEach { sid ->
                CanzeFieldBridge.subscribe(sid, CONSUMPTION_POLL_INTERVAL_MS)
            }
            CanzeFieldBridge.drivingTripHook = { onFieldUpdated() }
        }
    }

    fun resetTrip() {
        val (next, persisted) = synchronized(engineLock) {
            val reset = engine.resetTrip()
            reset to engine.exportForPersistence()
        }
        _state.value = next
        appContext?.let { saveToPrefs(it, persisted) }
    }

    private fun onFieldUpdated() {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < PROCESS_THROTTLE_MS) return
        lastProcessedMs = now

        fun num(sid: String): Double? = CanzeFieldBridge.getDouble(sid).takeIf { !it.isNaN() && it.isFinite() }

        val input = DrivingSampleInput(
            timestampMs = now,
            speedKmh = num(Sid.RealSpeed),
            hvVoltage = num(Sid.TractionBatteryVoltage),
            hvCurrent = num(Sid.TractionBatteryCurrent),
            availEnergyKwh = num(Sid.AvailableEnergy),
            soc = num(Sid.SoC),
            rangeKm = num(Sid.RangeEstimate),
            carAvgConsumption = num(Sid.AverageConsumption),
            bestAvgConsumption = num(Sid.BestAverageConsumption),
            worstAvgConsumption = num(Sid.WorstAverageConsumption),
            chargingStatus = num(Sid.ChargingStatusDisplay)?.toInt(),
            plugConnected = num(Sid.PlugConnected)?.toInt(),
            chargingPowerKw = num(Sid.ChargingPower),
            soh = num(Sid.SOH)
        )
        val shouldPersist = now - lastPersistedMs >= PERSIST_THROTTLE_MS
        val (updated, persisted) = synchronized(engineLock) {
            val next = engine.process(input)
            val snap = if (shouldPersist) engine.exportForPersistence() else null
            next to snap
        }
        _state.value = updated

        if (persisted != null) {
            lastPersistedMs = now
            saveToPrefs(ctx, persisted)
        }
    }

    private fun loadFromPrefs(context: Context): DrivingTripState? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(STATE_KEY, null) ?: return null
        return runCatching { json.decodeFromString<DrivingTripState>(raw) }.getOrNull()
    }

    private fun saveToPrefs(context: Context, state: DrivingTripState) {
        runCatching { json.encodeToString(state) }.getOrNull()?.let { encoded ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(STATE_KEY, encoded)
                .apply()
        }
    }
}
