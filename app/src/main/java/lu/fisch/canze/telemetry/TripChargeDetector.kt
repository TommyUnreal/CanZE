package lu.fisch.canze.telemetry

import java.util.UUID

data class TelemetryInput(
    val timestampMs: Long,
    val speedKmh: Double?,
    val odometerKm: Double?,
    val soc: Double?,
    val availEnergyKwh: Double?,
    val batteryTempAvg: Double?,
    val chargingStatus: Int?,
    val chargingPowerKw: Double?,
    val lat: Double? = null,
    val lon: Double? = null
)

/**
 * Pure Kotlin state machine that detects trip sessions and charging sessions
 * from live CAN telemetry samples. Easily unit-testable without Android runtime.
 */
class TripChargeDetector {

    private var activeTripStart: TelemetryInput? = null
    private var lastTripSample: TelemetryInput? = null
    private var tripSpeedSum = 0.0
    private var tripTempSum = 0.0
    private var tripSamples = 0
    private var lastMovingMs = 0L

    private var activeChargeStart: TelemetryInput? = null
    private var lastChargeSample: TelemetryInput? = null
    private var chargePowerSum = 0.0
    private var chargeMaxPower = 0.0
    private var chargeMaxTemp = -100.0
    private var chargeSamples = 0

    data class DetectionEvents(
        val finishedTrip: TripSessionEntity? = null,
        val finishedCharge: ChargeSessionEntity? = null
    )

    fun process(input: TelemetryInput): DetectionEvents {
        val finishedTrip = updateTrip(input)
        val finishedCharge = updateCharge(input)
        return DetectionEvents(finishedTrip, finishedCharge)
    }

    /**
     * Immediately finalize any in-progress trip or charge session (e.g. when
     * Bluetooth disconnects or the car powers off).
     */
    fun flushActiveSessions(): DetectionEvents {
        val trip = finalizeActiveTrip()
        val charge = finalizeActiveCharge()
        return DetectionEvents(trip, charge)
    }

    private fun updateTrip(input: TelemetryInput): TripSessionEntity? {
        val speed = input.speedKmh ?: 0.0
        val isCharging = input.chargingStatus == 3
        val isMoving = speed > 2.0 && !isCharging

        if (isMoving) {
            if (activeTripStart == null) {
                activeTripStart = input
                tripSpeedSum = 0.0
                tripTempSum = 0.0
                tripSamples = 0
            }
            lastTripSample = input
            lastMovingMs = input.timestampMs
            tripSpeedSum += speed
            tripTempSum += (input.batteryTempAvg ?: 15.0)
            tripSamples++
            return null
        }

        if (activeTripStart == null) return null
        val idleMs = input.timestampMs - lastMovingMs

        // End trip after 3 minutes stationary or immediately if charging starts
        if (isCharging || idleMs >= TRIP_END_IDLE_MS) {
            return finalizeActiveTrip(fallbackEnd = input)
        }
        return null
    }

    private fun finalizeActiveTrip(fallbackEnd: TelemetryInput? = null): TripSessionEntity? {
        val start = activeTripStart ?: return null
        val end = lastTripSample ?: fallbackEnd ?: start
        activeTripStart = null
        lastTripSample = null
        val samples = tripSamples
        val speedSum = tripSpeedSum
        val tempSum = tripTempSum
        tripSamples = 0
        tripSpeedSum = 0.0
        tripTempSum = 0.0

        return buildFinishedTrip(start, end, speedSum, tempSum, samples)
    }

    private fun buildFinishedTrip(
        start: TelemetryInput,
        end: TelemetryInput,
        speedSum: Double,
        tempSum: Double,
        samples: Int
    ): TripSessionEntity? {
        val startOdo = start.odometerKm ?: 0.0
        val endOdo = end.odometerKm ?: startOdo
        val dist = (endOdo - startOdo).coerceAtLeast(0.0)
        if (dist < 0.2) return null

        val startE = start.availEnergyKwh ?: 0.0
        val endE = end.availEnergyKwh ?: startE
        val energyUsed = (startE - endE).coerceAtLeast(0.0)
        val avgCons = if (dist > 0.2 && energyUsed >= 0.0) {
            (energyUsed / dist) * 100.0
        } else {
            0.0
        }

        return TripSessionEntity(
            id = UUID.randomUUID().toString(),
            startTimeMs = start.timestampMs,
            endTimeMs = end.timestampMs,
            startOdometerKm = startOdo,
            endOdometerKm = endOdo,
            distanceKm = dist,
            startSoc = start.soc ?: 0.0,
            endSoc = end.soc ?: 0.0,
            energyUsedKwh = energyUsed,
            avgConsumptionKwh100 = avgCons.coerceIn(0.0, 99.0),
            avgSpeedKmh = if (samples > 0) speedSum / samples else 0.0,
            avgBatteryTemp = if (samples > 0) tempSum / samples else 0.0,
            startLat = start.lat,
            startLon = start.lon,
            endLat = end.lat,
            endLon = end.lon,
            synced = false
        )
    }

    private fun updateCharge(input: TelemetryInput): ChargeSessionEntity? {
        val power = input.chargingPowerKw ?: 0.0
        val isCharging = input.chargingStatus == 3 || power > 0.4

        if (isCharging) {
            if (activeChargeStart == null) {
                activeChargeStart = input
                chargePowerSum = 0.0
                chargeMaxPower = 0.0
                chargeMaxTemp = input.batteryTempAvg ?: -100.0
                chargeSamples = 0
            }
            lastChargeSample = input
            chargePowerSum += power.coerceAtLeast(0.0)
            if (power > chargeMaxPower) chargeMaxPower = power
            val temp = input.batteryTempAvg
            if (temp != null && temp > chargeMaxTemp) chargeMaxTemp = temp
            chargeSamples++
            return null
        }

        if (activeChargeStart == null) return null
        return finalizeActiveCharge(fallbackEnd = input)
    }

    private fun finalizeActiveCharge(fallbackEnd: TelemetryInput? = null): ChargeSessionEntity? {
        val start = activeChargeStart ?: return null
        val end = lastChargeSample ?: fallbackEnd ?: start
        activeChargeStart = null
        lastChargeSample = null
        val samples = chargeSamples
        val powerSum = chargePowerSum
        val maxPower = chargeMaxPower
        val maxTemp = chargeMaxTemp
        chargeSamples = 0
        chargePowerSum = 0.0
        chargeMaxPower = 0.0
        chargeMaxTemp = -100.0

        return buildFinishedCharge(start, end, powerSum, maxPower, maxTemp, samples)
    }

    private fun buildFinishedCharge(
        start: TelemetryInput,
        end: TelemetryInput,
        powerSum: Double,
        maxPower: Double,
        maxTemp: Double,
        samples: Int
    ): ChargeSessionEntity? {
        val startE = start.availEnergyKwh ?: 0.0
        val endE = end.availEnergyKwh ?: startE
        val chargedKwh = (endE - startE).coerceAtLeast(0.0)
        val startSoc = start.soc ?: 0.0
        val endSoc = end.soc ?: startSoc

        // Ignore tiny glitches under 0.1 kWh and under 1% SoC
        if (chargedKwh < 0.1 && (endSoc - startSoc) < 1.0) return null

        return ChargeSessionEntity(
            id = UUID.randomUUID().toString(),
            startTimeMs = start.timestampMs,
            endTimeMs = end.timestampMs,
            startSoc = startSoc,
            endSoc = endSoc,
            chargedKwh = chargedKwh,
            maxPowerKw = maxPower,
            avgPowerKw = if (samples > 0) powerSum / samples else 0.0,
            maxBatteryTemp = if (maxTemp > -50.0) maxTemp else 0.0,
            odometerKm = end.odometerKm,
            lat = start.lat ?: end.lat,
            lon = start.lon ?: end.lon,
            synced = false
        )
    }

    companion object {
        const val TRIP_END_IDLE_MS = 3 * 60 * 1000L
    }
}
