package lu.fisch.canze.bridge

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import lu.fisch.canze.activities.MainActivity
import lu.fisch.canze.actors.Field
import lu.fisch.canze.actors.Fields
import lu.fisch.canze.bluetooth.BluetoothManager
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.devices.Device.INTERVAL_ASAP
import lu.fisch.canze.interfaces.FieldListener
import lu.fisch.canze.ui.components.ChartPoint
import lu.fisch.canze.ui.components.ConnectionState
import java.util.Locale

data class FieldSnapshot(
    val sid: String,
    val value: Double = Double.NaN,
    val stringValue: String = "",
    val unit: String = "",
    val name: String = "",
    val lastUpdatedMs: Long = 0L
) {
    val isValid: Boolean
        get() = !value.isNaN() && value.isFinite()

    fun format(decimals: Int = 1, fallback: String = "--"): String {
        if (!isValid) return fallback
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    fun formatInt(fallback: String = "--"): String {
        if (!isValid) return fallback
        return String.format(Locale.US, "%.0f", value)
    }
}

/**
 * Reactive bridge between CanZE's proven Java CAN/Bluetooth core
 * (BluetoothManager, Device, Fields, FieldListener) and Jetpack Compose UI.
 */
object CanzeFieldBridge : FieldListener {

    private val _fields = MutableStateFlow<Map<String, FieldSnapshot>>(emptyMap())
    val fields: StateFlow<Map<String, FieldSnapshot>> = _fields.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _history = MutableStateFlow<Map<String, List<ChartPoint>>>(emptyMap())
    val history: StateFlow<Map<String, List<ChartPoint>>> = _history.asStateFlow()

    private val lastHistoryRecordedMs = mutableMapOf<String, Long>()
    private val activeSubscriptions = mutableMapOf<String, Int>()
    private val subscriptionIntervals = mutableMapOf<String, Int>()
    @Volatile
    private var lastSleepSentinelMs: Long = 0L
    private val trackedHistorySids = setOf(
        Sid.RealSpeed,
        Sid.TractionBatteryVoltage,
        Sid.TractionBatteryCurrent,
        Sid.ChargingPower,
        Sid.DcPowerIn,
        Sid.AvailableChargingPower,
        Sid.AvailableEnergy,
        Sid.RangeEstimate,
        Sid.HvTemp,
        Sid.SoC,
        Sid.RealSoC,
        Sid.AverageConsumption,
        Sid.Aux12V,
        Sid.ACPilotAmps,
        Sid.ACPilot
    )

    private const val MAX_HISTORY_POINTS = 1500
    private const val HISTORY_MIN_INTERVAL_MS = 2_000L

    @Synchronized
    fun subscribe(sid: String, intervalMs: Int = INTERVAL_ASAP) {
        val count = activeSubscriptions.getOrDefault(sid, 0)
        activeSubscriptions[sid] = count + 1
        val prevInterval = subscriptionIntervals[sid]
        val effectiveInterval = if (prevInterval == null) intervalMs else minOf(prevInterval, intervalMs)
        subscriptionIntervals[sid] = effectiveInterval

        try {
            val field = Fields.getInstance().getBySID(sid) ?: return
            field.addListener(this)
            MainActivity.device?.addApplicationField(field, effectiveInterval)
            // Seed with current cached value immediately (preserve last valid value if cached is NaN or implausible)
            val cachedValue = field.value
            val isValid = !cachedValue.isNaN() && cachedValue.isFinite()
            val recentlyAsleep = (System.currentTimeMillis() - lastSleepSentinelMs) <= CanFieldSanitizer.SLEEP_SENTINEL_WINDOW_MS
            val isPlausible = isValid && CanFieldSanitizer.isPlausibleValue(sid, cachedValue, _fields.value, recentlyAsleep)
            val existing = _fields.value[sid]
            if (isPlausible || existing == null) {
                val snap = FieldSnapshot(
                    sid = sid,
                    value = if (isPlausible) cachedValue else Double.NaN,
                    stringValue = if (isPlausible) (field.printValue ?: "") else "",
                    unit = field.unit ?: "",
                    name = field.name ?: sid,
                    lastUpdatedMs = System.currentTimeMillis()
                )
                _fields.update { it + (sid to snap) }
            }
        } catch (_: Exception) {
            // Core may not have loaded CSV definitions yet on cold unit tests
        }
    }

    @Synchronized
    fun unsubscribe(sid: String) {
        val count = activeSubscriptions[sid] ?: return
        if (count <= 1) {
            activeSubscriptions.remove(sid)
            subscriptionIntervals.remove(sid)
            try {
                val field = Fields.getInstance().getBySID(sid) ?: return
                field.removeListener(this)
                MainActivity.device?.removeApplicationField(field)
            } catch (_: Exception) {
            }
        } else {
            activeSubscriptions[sid] = count - 1
        }
    }

    @Synchronized
    fun resubscribeAll() {
        try {
            val fields = Fields.getInstance()
            val device = MainActivity.device
            for (sid in activeSubscriptions.keys) {
                val field = fields.getBySID(sid) ?: continue
                val intervalMs = subscriptionIntervals[sid] ?: INTERVAL_ASAP
                field.addListener(this)
                device?.addApplicationField(field, intervalMs)
            }
        } catch (_: Exception) {
        }
    }

    override fun onFieldUpdateEvent(field: Field) {
        val sid = field.sid ?: return
        val value = field.value
        val now = System.currentTimeMillis()
        val isValid = !value.isNaN() && value.isFinite()

        if (sid == Sid.BcbVersion && isValid) {
            Fields.getInstance().getBySID(Sid.ACPilotDutyCycle)
                ?.setResolution(if (value.toInt() < 0x0800) 1.0 else 0.5)
        }

        // Preserve last valid snapshot on NaN/disconnect glitches or BMS sleep sentinels
        if (!isValid) {
            if (_fields.value[sid]?.isValid == true) return
        } else {
            if (CanFieldSanitizer.isSleepSentinelFrame(sid, value)) {
                lastSleepSentinelMs = now
                return
            }
            val recentlyAsleep = (now - lastSleepSentinelMs) <= CanFieldSanitizer.SLEEP_SENTINEL_WINDOW_MS
            if (!CanFieldSanitizer.isPlausibleValue(sid, value, _fields.value, recentlyAsleep)) {
                return
            }
        }

        val snap = FieldSnapshot(
            sid = sid,
            value = value,
            stringValue = field.printValue ?: "",
            unit = field.unit ?: "",
            name = field.name ?: sid,
            lastUpdatedMs = now
        )
        _fields.update { it + (sid to snap) }

        if (sid in trackedHistorySids && isValid) {
            val prevTs = lastHistoryRecordedMs[sid] ?: 0L
            if (now - prevTs >= HISTORY_MIN_INTERVAL_MS) {
                lastHistoryRecordedMs[sid] = now
                val pt = ChartPoint(timestampMs = now, value = value)
                _history.update { current ->
                    val list = (current[sid] ?: emptyList()) + pt
                    val trimmed = if (list.size > MAX_HISTORY_POINTS) {
                        list.takeLast(MAX_HISTORY_POINTS)
                    } else {
                        list
                    }
                    current + (sid to trimmed)
                }
            }
        }

        // Notify telemetry & driving trip collectors if attached
        telemetryHook?.invoke(snap)
        drivingTripHook?.invoke(snap)
    }

    var telemetryHook: ((FieldSnapshot) -> Unit)? = null
    var drivingTripHook: ((FieldSnapshot) -> Unit)? = null
    var onBluetoothDisconnected: (() -> Unit)? = null

    fun refreshConnectionState() {
        val bt = try {
            BluetoothManager.getInstance()
        } catch (_: Exception) {
            null
        }
        val state = when {
            bt != null && bt.isConnected -> ConnectionState.CONNECTED
            MainActivity.device != null && bt != null -> ConnectionState.DISCONNECTED
            else -> ConnectionState.DISCONNECTED
        }
        setConnectionState(state)
    }

    fun setConnectionState(state: ConnectionState) {
        val previous = _connectionState.value
        _connectionState.value = state
        if (previous == ConnectionState.CONNECTED && state == ConnectionState.DISCONNECTED) {
            onBluetoothDisconnected?.invoke()
        }
    }

    fun reconnectBluetooth() {
        _connectionState.value = ConnectionState.CONNECTING
        val main = MainActivity.getInstance()
        if (main != null) {
            main.reconnectBluetoothAsync()
        } else {
            Thread {
                try {
                    BluetoothManager.getInstance().connect()
                } catch (_: Exception) {
                }
            }.start()
        }
    }

    fun getDouble(sid: String): Double {
        return _fields.value[sid]?.value ?: Double.NaN
    }

    fun getSnapshot(sid: String): FieldSnapshot {
        return _fields.value[sid] ?: FieldSnapshot(sid = sid)
    }

    fun getCellVoltages96(): List<Double> {
        val map = _fields.value
        return (1..96).map { cell ->
            val offset = (cell - 1) * 16 + 16
            val sid = if (cell <= 62) {
                "${Sid.Preamble_CellVoltages1}$offset"
            } else {
                val offset2 = (cell - 63) * 16 + 16
                "${Sid.Preamble_CellVoltages2}$offset2"
            }
            map[sid]?.value ?: Double.NaN
        }
    }

    fun getModuleTemps12(): List<Double> {
        val map = _fields.value
        return (0 until 12).map { idx ->
            val offset = 32 + idx * 24
            map["${Sid.Preamble_CompartmentTemperatures}$offset"]?.value ?: Double.NaN
        }
    }

    fun clearHistory() {
        lastHistoryRecordedMs.clear()
        _history.value = emptyMap()
    }
}

/**
 * Subscribe to a list of CanZE SIDs for the lifetime of the calling Composable.
 * Automatically unsubscribes on navigation away to keep OBD2/Vgate polling fast.
 */
@Composable
fun ObserveCanFields(
    sids: List<String>,
    intervalMs: Int = INTERVAL_ASAP
): Map<String, FieldSnapshot> {
    val allFields by CanzeFieldBridge.fields.collectAsState()
    DisposableEffect(sids, intervalMs) {
        sids.forEach { CanzeFieldBridge.subscribe(it, intervalMs) }
        onDispose {
            sids.forEach { CanzeFieldBridge.unsubscribe(it) }
        }
    }
    return allFields
}
