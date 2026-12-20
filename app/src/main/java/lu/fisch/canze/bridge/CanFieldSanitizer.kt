package lu.fisch.canze.bridge

import lu.fisch.canze.classes.Sid

/**
 * Pure Kotlin validation rules for Renault ZOE Q210 CAN telemetry frames.
 * Rejects known BMS sleep sentinel frames (SOH=126%, HvTemp=80°C, HvVoltage=500V,
 * RangeEstimate=1023 km) and bogus zero/outlier glitches so UI snapshots and
 * history series never display garbage after driving or sleep transitions.
 */
object CanFieldSanitizer {

    const val SLEEP_SENTINEL_WINDOW_MS = 15_000L

    fun isSleepSentinelFrame(sid: String, value: Double): Boolean {
        if (!value.isFinite()) return false
        return when (sid) {
            Sid.SOH -> value > 105.0
            Sid.HvTemp -> value >= 75.0
            Sid.TractionBatteryVoltage -> value >= 480.0
            else -> false
        }
    }

    fun isPlausibleValue(
        sid: String,
        value: Double,
        currentFields: Map<String, FieldSnapshot>,
        recentlyAsleep: Boolean
    ): Boolean {
        if (value.isNaN() || !value.isFinite()) return false

        val realSoc = currentFields[Sid.RealSoC]?.takeIf { it.isValid }?.value
        val soc = currentFields[Sid.SoC]?.takeIf { it.isValid }?.value

        return when (sid) {
            Sid.SOH -> value in 1.0..105.0
            Sid.HvTemp -> value in -35.0..65.0
            Sid.TractionBatteryVoltage -> value in 200.0..450.0
            Sid.RangeEstimate -> value in 0.0..999.0
            Sid.Aux12V -> value in 5.0..18.0
            Sid.SoC -> {
                if (value < 0.0 || value > 105.0) return false
                if (value == 0.0 && (recentlyAsleep || (realSoc != null && realSoc > 5.0))) return false
                true
            }
            Sid.AvailableEnergy -> {
                if (value < 0.0 || value > 60.0) return false
                if (value == 0.0 && (recentlyAsleep || (realSoc != null && realSoc > 5.0) || (soc != null && soc > 2.0))) {
                    return false
                }
                true
            }
            Sid.AverageConsumption,
            Sid.BestAverageConsumption -> value > 0.5 && value <= 99.9
            Sid.WorstAverageConsumption -> value >= 5.0 && value <= 99.9
            Sid.PlugConnected -> !recentlyAsleep
            else -> true
        }
    }
}
