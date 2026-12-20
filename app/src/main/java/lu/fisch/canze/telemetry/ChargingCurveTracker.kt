package lu.fisch.canze.telemetry

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.floor

@Serializable
data class ChargingCurvePoint(
    val soc: Double,
    val powerKw: Double,
    val tempC: Double? = null,
    val timestampMs: Long = 0L
)

@Serializable
internal data class ChargingCurveBin(
    val binSoc: Double,
    val powerSum: Double,
    val tempSum: Double,
    val tempCount: Int,
    val sampleCount: Int,
    val lastTimestampMs: Long
) {
    fun toPoint(): ChargingCurvePoint = ChargingCurvePoint(
        soc = binSoc,
        powerKw = if (sampleCount > 0) powerSum / sampleCount else 0.0,
        tempC = if (tempCount > 0) tempSum / tempCount else null,
        timestampMs = lastTimestampMs
    )
}

@Serializable
internal data class ChargingCurveState(
    val bins: List<ChargingCurveBin> = emptyList(),
    val lastUpdateMs: Long = 0L,
    val maxSoc: Double = 0.0
)

/**
 * Pure Kotlin engine that records a Tesla-style charging curve (Power kW vs SoC %)
 * grouped into 0.5% SoC bins. Auto-resets on a new lower-SoC session or after 2 hours idle.
 */
class ChargingCurveEngine {

    private var state = ChargingCurveState()

    fun getPoints(): List<ChargingCurvePoint> =
        state.bins.sortedBy { it.binSoc }.map { it.toPoint() }

    internal fun exportState(): ChargingCurveState = state

    internal fun restoreState(saved: ChargingCurveState) {
        state = saved
    }

    fun reset(): List<ChargingCurvePoint> {
        state = ChargingCurveState()
        return emptyList()
    }

    fun recordSample(
        soc: Double,
        powerKw: Double,
        tempC: Double?,
        timestampMs: Long
    ): List<ChargingCurvePoint> {
        if (!soc.isFinite() || soc !in 0.0..100.0) return getPoints()
        if (!powerKw.isFinite() || powerKw <= MIN_POWER_KW) return getPoints()

        val idleReset = state.lastUpdateMs > 0L && (timestampMs - state.lastUpdateMs) > MAX_IDLE_RESET_MS
        val newLowerSession = state.bins.isNotEmpty() && soc < (state.maxSoc - NEW_SESSION_SOC_DROP)
        var bins = if (idleReset || newLowerSession) mutableListOf() else state.bins.toMutableList()
        var maxSoc = if (idleReset || newLowerSession) soc else maxOf(state.maxSoc, soc)

        val binSoc = floor(soc * 2.0) / 2.0
        val validTemp = tempC?.takeIf { it.isFinite() && it in -35.0..65.0 }
        val existingIdx = bins.indexOfFirst { it.binSoc == binSoc }
        if (existingIdx >= 0) {
            val prev = bins[existingIdx]
            bins[existingIdx] = prev.copy(
                powerSum = prev.powerSum + powerKw,
                tempSum = prev.tempSum + (validTemp ?: 0.0),
                tempCount = prev.tempCount + if (validTemp != null) 1 else 0,
                sampleCount = prev.sampleCount + 1,
                lastTimestampMs = timestampMs
            )
        } else {
            bins.add(
                ChargingCurveBin(
                    binSoc = binSoc,
                    powerSum = powerKw,
                    tempSum = validTemp ?: 0.0,
                    tempCount = if (validTemp != null) 1 else 0,
                    sampleCount = 1,
                    lastTimestampMs = timestampMs
                )
            )
        }

        state = ChargingCurveState(
            bins = bins.sortedBy { it.binSoc },
            lastUpdateMs = timestampMs,
            maxSoc = maxSoc
        )
        return getPoints()
    }

    companion object {
        const val MIN_POWER_KW = 0.2
        const val MAX_IDLE_RESET_MS = 2 * 60 * 60 * 1000L
        const val NEW_SESSION_SOC_DROP = 5.0
    }
}

/**
 * Android singleton persisting the active/last charging curve across screen changes and restarts.
 */
object ChargingCurveTracker {

    private const val PREFS_NAME = "canze_charging_curve_state"
    private const val STATE_KEY = "curve_state_json"
    private const val PERSIST_THROTTLE_MS = 10_000L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val engine = ChargingCurveEngine()
    private val lock = Any()

    private val _points = MutableStateFlow<List<ChargingCurvePoint>>(emptyList())
    val points: StateFlow<List<ChargingCurvePoint>> = _points.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var lastPersistedMs = 0L

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!initialized) {
            initialized = true
            val raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(STATE_KEY, null)
            if (raw != null) {
                runCatching { json.decodeFromString<ChargingCurveState>(raw) }.getOrNull()?.let { saved ->
                    val pts = synchronized(lock) {
                        engine.restoreState(saved)
                        engine.getPoints()
                    }
                    _points.value = pts
                }
            }
        }
    }

    fun record(soc: Double, powerKw: Double, tempC: Double?, timestampMs: Long = System.currentTimeMillis()) {
        val (pts, stateToSave) = synchronized(lock) {
            val next = engine.recordSample(soc, powerKw, tempC, timestampMs)
            val save = if (timestampMs - lastPersistedMs >= PERSIST_THROTTLE_MS) engine.exportState() else null
            next to save
        }
        _points.value = pts
        if (stateToSave != null) {
            lastPersistedMs = timestampMs
            appContext?.let { ctx ->
                runCatching { json.encodeToString(stateToSave) }.getOrNull()?.let { encoded ->
                    ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(STATE_KEY, encoded)
                        .apply()
                }
            }
        }
    }

    fun reset() {
        val pts = synchronized(lock) { engine.reset() }
        _points.value = pts
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()?.remove(STATE_KEY)?.apply()
    }
}
