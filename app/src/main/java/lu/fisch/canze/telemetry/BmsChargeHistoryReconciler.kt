package lu.fisch.canze.telemetry

import kotlin.math.abs

/**
 * Persisted baseline of the vehicle's battery/charge counters from the last
 * live Bluetooth session so offline charging (e.g. overnight while the phone
 * is disconnected) can be reconstructed when the phone reconnects.
 */
data class ChargeBaseline(
    val timestampMs: Long,
    val soc: Double?,
    val availEnergyKwh: Double?,
    val odometerKm: Double?,
    val totalChargedKwh: Double? = null,
    val totalChargeCount: Int? = null,
    val lastBmsHistSignature: String? = null
)

/**
 * Latest entry (slot 0) from the Renault ZOE Q210 BMS charging history
 * registers (7ec.6233d4..d9).
 */
data class BmsChargeSlot(
    val odometerKm: Double? = null,
    val endSoc: Double? = null,
    val tempC: Double? = null,
    val durationMin: Int? = null
) {
    fun signature(): String {
        val km = odometerKm?.toInt() ?: -1
        val soc = endSoc?.toInt() ?: -1
        val dur = durationMin ?: -1
        return "$km:$soc:$dur"
    }

    val isValid: Boolean
        get() = odometerKm != null && endSoc != null && odometerKm > 0.0
}

data class ReconcileInput(
    val timestampMs: Long,
    val soc: Double?,
    val availEnergyKwh: Double?,
    val odometerKm: Double?,
    val speedKmh: Double?,
    val batteryTempAvg: Double?,
    val totalChargedKwh: Double? = null,
    val totalChargeCount: Int? = null,
    val latestBmsSlot: BmsChargeSlot? = null,
    val lat: Double? = null,
    val lon: Double? = null
)

/**
 * Pure Kotlin reconciler that detects charging sessions which completed
 * entirely while the phone was disconnected from the car (using persisted
 * SoC / energy / Total_kWh baselines and the BMS last-charge register).
 */
object BmsChargeHistoryReconciler {

    const val MIN_GAP_MS = 5 * 60_000L
    const val MIN_DELTA_KWH = 0.8
    const val MIN_DELTA_SOC = 3.0
    const val MAX_PARKED_ODO_DELTA_KM = 1.0

    fun reconcile(baseline: ChargeBaseline?, current: ReconcileInput): ChargeSessionEntity? {
        if (baseline == null) return null
        if (current.timestampMs - baseline.timestampMs < MIN_GAP_MS) return null
        if ((current.speedKmh ?: 0.0) > 2.0) return null

        val bOdo = baseline.odometerKm
        val cOdo = current.odometerKm
        val parked = bOdo == null || cOdo == null || abs(cOdo - bOdo) <= MAX_PARKED_ODO_DELTA_KM

        val bEnergy = baseline.availEnergyKwh
        val cEnergy = current.availEnergyKwh
        val deltaEnergy = if (bEnergy != null && cEnergy != null) cEnergy - bEnergy else 0.0

        val bTotal = baseline.totalChargedKwh
        val cTotal = current.totalChargedKwh
        val deltaTotal = if (bTotal != null && cTotal != null && cTotal >= bTotal) cTotal - bTotal else 0.0

        val bSoc = baseline.soc
        val cSoc = current.soc
        val deltaSoc = if (bSoc != null && cSoc != null) cSoc - bSoc else 0.0

        val countIncreased = baseline.totalChargeCount != null &&
            current.totalChargeCount != null &&
            current.totalChargeCount > baseline.totalChargeCount

        // Reject bogus 0% -> >5% jumps caused by a sleep-sentinel zero baseline
        if (bSoc == 0.0 && (bEnergy ?: 0.0) == 0.0 && deltaSoc > 5.0 && !countIncreased && deltaTotal < MIN_DELTA_KWH) {
            return null
        }

        val energyJumped = deltaEnergy >= MIN_DELTA_KWH ||
            deltaTotal >= MIN_DELTA_KWH ||
            (deltaSoc >= MIN_DELTA_SOC && bEnergy == null && cEnergy == null) ||
            (deltaSoc >= MIN_DELTA_SOC && deltaEnergy >= 0.5)

        val bmsSlot = current.latestBmsSlot?.takeIf { it.isValid }
        val bmsOdoInRange = bmsSlot?.odometerKm != null &&
            (bOdo == null || bmsSlot.odometerKm >= bOdo - MAX_PARKED_ODO_DELTA_KM) &&
            (cOdo == null || bmsSlot.odometerKm <= cOdo + MAX_PARKED_ODO_DELTA_KM)
        val newBmsSlot = bmsSlot != null &&
            bmsOdoInRange &&
            bmsSlot.signature() != baseline.lastBmsHistSignature &&
            (countIncreased || (bOdo != null && bmsSlot.odometerKm != null && bmsSlot.odometerKm > bOdo + MAX_PARKED_ODO_DELTA_KM))

        // If the car moved significantly, require explicit confirmation from a NEW BMS charge history slot in range.
        // Do not accept Total_kWh delta alone when !parked (prevents phantom offline charges after driving).
        if (!parked && !newBmsSlot) return null
        if (parked && !newBmsSlot && cSoc != null && bSoc != null && cSoc < bSoc - 1.0) return null
        if (!energyJumped && !newBmsSlot) return null

        val validSlotForThisCharge = bmsSlot?.takeIf { newBmsSlot || (parked && bmsOdoInRange) }

        val chargedKwh = when {
            deltaEnergy >= 0.5 -> deltaEnergy
            deltaTotal >= 0.5 -> deltaTotal
            else -> 0.0
        }

        val endSoc = validSlotForThisCharge?.endSoc ?: cSoc ?: bSoc ?: 0.0
        val startSoc = bSoc ?: endSoc
        val durationMs = if (validSlotForThisCharge?.durationMin != null && validSlotForThisCharge.durationMin > 0) {
            validSlotForThisCharge.durationMin * 60_000L
        } else {
            (current.timestampMs - baseline.timestampMs).coerceAtLeast(60_000L)
        }
        val inferredStartMs = (current.timestampMs - durationMs).coerceAtLeast(baseline.timestampMs)
        val durationHours = durationMs / 3_600_000.0
        val avgPowerKw = if (durationHours > 0.01 && chargedKwh > 0.0) {
            (chargedKwh / durationHours).coerceIn(0.0, 43.0)
        } else {
            0.0
        }
        val maxTemp = listOfNotNull(validSlotForThisCharge?.tempC, current.batteryTempAvg).maxOrNull() ?: 0.0
        val odo = if (validSlotForThisCharge?.odometerKm != null && !parked) {
            validSlotForThisCharge.odometerKm
        } else {
            cOdo ?: validSlotForThisCharge?.odometerKm ?: bOdo
        }

        return ChargeSessionEntity(
            id = "offline-${baseline.timestampMs}-${current.timestampMs}",
            startTimeMs = inferredStartMs,
            endTimeMs = current.timestampMs,
            startSoc = startSoc,
            endSoc = endSoc,
            chargedKwh = chargedKwh,
            maxPowerKw = avgPowerKw,
            avgPowerKw = avgPowerKw,
            maxBatteryTemp = maxTemp,
            odometerKm = odo,
            lat = current.lat,
            lon = current.lon,
            synced = false
        )
    }
}
