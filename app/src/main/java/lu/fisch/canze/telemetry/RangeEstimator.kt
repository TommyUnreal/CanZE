package lu.fisch.canze.telemetry

/**
 * Result of resolving the vehicle's remaining range.
 * When the CAN bus stops reporting a valid estimate (e.g. sends 1023 km),
 * [isEstimated] is true and [km] is computed from available energy/SoC and consumption.
 */
data class EffectiveRange(
    val km: Double,
    val isEstimated: Boolean
)

/**
 * Pure Kotlin range fallback calculator for Renault ZOE Q210.
 */
object RangeEstimator {

    const val DEFAULT_CAPACITY_KWH = 22.0
    const val DEFAULT_SOH_PCT = 75.0
    const val DEFAULT_CONSUMPTION_KWH100 = 16.0
    const val MAX_VALID_RAW_RANGE_KM = 999.0

    fun resolveEffectiveRangeKm(
        rawRangeKm: Double?,
        availEnergyKwh: Double?,
        soc: Double?,
        soh: Double?,
        tripAvgCons: Double?,
        carAvgCons: Double?
    ): EffectiveRange? {
        if (rawRangeKm != null && rawRangeKm.isFinite() && rawRangeKm in 0.0..MAX_VALID_RAW_RANGE_KM) {
            return EffectiveRange(km = rawRangeKm, isEstimated = false)
        }

        val energy = availEnergyKwh?.takeIf { it.isFinite() && it >= 0.0 }
            ?: if (soc != null && soc.isFinite() && soc >= 0.0) {
                val effSoh = soh?.takeIf { it.isFinite() && it in 1.0..105.0 } ?: DEFAULT_SOH_PCT
                (soc / 100.0) * DEFAULT_CAPACITY_KWH * (effSoh / 100.0)
            } else {
                null
            }
            ?: return null

        val consumption = tripAvgCons?.takeIf { it.isFinite() && it in 8.0..50.0 }
            ?: carAvgCons?.takeIf { it.isFinite() && it in 8.0..50.0 }
            ?: DEFAULT_CONSUMPTION_KWH100

        val estimated = ((energy / consumption) * 100.0).coerceIn(0.0, 300.0)
        return EffectiveRange(km = estimated, isEstimated = true)
    }
}
