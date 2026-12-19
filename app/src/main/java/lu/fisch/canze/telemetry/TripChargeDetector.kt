package lu.fisch.canze.telemetry

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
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
    val lon: Double? = null,
    val plugConnected: Int? = null,
    val hvPowerKw: Double? = null,
    val outsideTemp: Double? = null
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
    private var tripOutsideTempSum = 0.0
    private var tripOutsideTempSamples = 0
    private var tripSamples = 0
    private var lastMovingMs = 0L
    private var tripRestoredFromDisk = false

    private var activeChargeStart: TelemetryInput? = null
    private var lastChargeSample: TelemetryInput? = null
    private var chargePowerSum = 0.0
    private var chargeMaxPower = 0.0
    private var chargeMaxTemp = -100.0
    private var chargeSamples = 0
    private var lastChargingMs = 0L
    private var chargeRestoredFromDisk = false

    data class DetectionEvents(
        val finishedTrip: TripSessionEntity? = null,
        val finishedCharge: ChargeSessionEntity? = null
    )

    fun process(input: TelemetryInput): DetectionEvents {
        val finishedTrip = updateTrip(input)
        val finishedCharge = updateCharge(input)
        return DetectionEvents(finishedTrip, finishedCharge)
    }

    @Serializable
    data class ActiveDetectorState(
        val activeTripStart: TelemetryInput? = null,
        val lastTripSample: TelemetryInput? = null,
        val tripSpeedSum: Double = 0.0,
        val tripTempSum: Double = 0.0,
        val tripOutsideTempSum: Double = 0.0,
        val tripOutsideTempSamples: Int = 0,
        val tripSamples: Int = 0,
        val lastMovingMs: Long = 0L,
        val activeChargeStart: TelemetryInput? = null,
        val lastChargeSample: TelemetryInput? = null,
        val chargePowerSum: Double = 0.0,
        val chargeMaxPower: Double = 0.0,
        val chargeMaxTemp: Double = -100.0,
        val chargeSamples: Int = 0,
        val lastChargingMs: Long = 0L
    )

    fun exportState(): ActiveDetectorState = ActiveDetectorState(
        activeTripStart = activeTripStart,
        lastTripSample = lastTripSample,
        tripSpeedSum = tripSpeedSum,
        tripTempSum = tripTempSum,
        tripOutsideTempSum = tripOutsideTempSum,
        tripOutsideTempSamples = tripOutsideTempSamples,
        tripSamples = tripSamples,
        lastMovingMs = lastMovingMs,
        activeChargeStart = activeChargeStart,
        lastChargeSample = lastChargeSample,
        chargePowerSum = chargePowerSum,
        chargeMaxPower = chargeMaxPower,
        chargeMaxTemp = chargeMaxTemp,
        chargeSamples = chargeSamples,
        lastChargingMs = lastChargingMs
    )

    fun restoreState(state: ActiveDetectorState) {
        activeTripStart = state.activeTripStart
        lastTripSample = state.lastTripSample
        tripSpeedSum = state.tripSpeedSum
        tripTempSum = state.tripTempSum
        tripOutsideTempSum = state.tripOutsideTempSum
        tripOutsideTempSamples = state.tripOutsideTempSamples
        tripSamples = state.tripSamples
        lastMovingMs = state.lastMovingMs
        tripRestoredFromDisk = state.activeTripStart != null
        activeChargeStart = state.activeChargeStart
        lastChargeSample = state.lastChargeSample
        chargePowerSum = state.chargePowerSum
        chargeMaxPower = state.chargeMaxPower
        chargeMaxTemp = state.chargeMaxTemp
        chargeSamples = state.chargeSamples
        lastChargingMs = state.lastChargingMs
        chargeRestoredFromDisk = state.activeChargeStart != null
    }

    fun hasActiveCharge(): Boolean = activeChargeStart != null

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
        val acPower = input.chargingPowerKw ?: 0.0
        val dcPower = if (input.plugConnected == 1) (input.hvPowerKw ?: 0.0) else 0.0
        val isCharging = input.chargingStatus == 3 || acPower > 0.4 || dcPower > 0.4
        val isMoving = speed > 2.0 && !isCharging

        if (isMoving) {
            var finished: TripSessionEntity? = null
            if (tripRestoredFromDisk && activeTripStart != null && lastMovingMs > 0L && (input.timestampMs - lastMovingMs) >= TRIP_END_IDLE_MS) {
                finished = finalizeActiveTrip()
            }
            tripRestoredFromDisk = false
            if (activeTripStart == null) {
                activeTripStart = input
                tripSpeedSum = 0.0
                tripTempSum = 0.0
                tripOutsideTempSum = 0.0
                tripOutsideTempSamples = 0
                tripSamples = 0
            } else {
                activeTripStart = activeTripStart?.copy(
                    odometerKm = activeTripStart?.odometerKm ?: input.odometerKm,
                    soc = activeTripStart?.soc ?: input.soc,
                    availEnergyKwh = activeTripStart?.availEnergyKwh ?: input.availEnergyKwh,
                    lat = activeTripStart?.lat ?: input.lat,
                    lon = activeTripStart?.lon ?: input.lon
                )
            }
            val prev = lastTripSample
            lastTripSample = input.copy(
                odometerKm = input.odometerKm ?: prev?.odometerKm,
                soc = input.soc ?: prev?.soc,
                availEnergyKwh = input.availEnergyKwh ?: prev?.availEnergyKwh
            )
            lastMovingMs = input.timestampMs
            tripSpeedSum += speed
            tripTempSum += (input.batteryTempAvg ?: 15.0)
            if (input.outsideTemp != null) {
                tripOutsideTempSum += input.outsideTemp
                tripOutsideTempSamples++
            }
            tripSamples++
            return finished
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
        val rawEnd = lastTripSample ?: fallbackEnd ?: start
        val end = if (rawEnd.lat == null || rawEnd.lon == null) {
            rawEnd.copy(
                lat = rawEnd.lat ?: fallbackEnd?.lat,
                lon = rawEnd.lon ?: fallbackEnd?.lon
            )
        } else {
            rawEnd
        }
        activeTripStart = null
        lastTripSample = null
        val samples = tripSamples
        val speedSum = tripSpeedSum
        val tempSum = tripTempSum
        val outsideTempSum = tripOutsideTempSum
        val outsideTempSamples = tripOutsideTempSamples
        tripSamples = 0
        tripSpeedSum = 0.0
        tripTempSum = 0.0
        tripOutsideTempSum = 0.0
        tripOutsideTempSamples = 0

        return buildFinishedTrip(start, end, speedSum, tempSum, samples, outsideTempSum, outsideTempSamples)
    }

    private fun buildFinishedTrip(
        start: TelemetryInput,
        end: TelemetryInput,
        speedSum: Double,
        tempSum: Double,
        samples: Int,
        outsideTempSum: Double,
        outsideTempSamples: Int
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
            avgOutsideTemp = if (outsideTempSamples > 0) outsideTempSum / outsideTempSamples else null,
            startLat = start.lat,
            startLon = start.lon,
            endLat = end.lat,
            endLon = end.lon,
            synced = false
        )
    }

    private fun updateCharge(input: TelemetryInput): ChargeSessionEntity? {
        val acPower = input.chargingPowerKw ?: 0.0
        val dcPower = if (input.plugConnected == 1) (input.hvPowerKw ?: 0.0) else 0.0
        val power = maxOf(acPower, dcPower)
        val isCharging = input.chargingStatus == 3 || acPower > 0.4 || dcPower > 0.4

        if (isCharging) {
            var finished: ChargeSessionEntity? = null
            val prevOdo = lastChargeSample?.odometerKm ?: activeChargeStart?.odometerKm
            val sameOdo = prevOdo == null || input.odometerKm == null || kotlin.math.abs(input.odometerKm - prevOdo) <= 1.0
            val isContinuousCharge = sameOdo &&
                input.plugConnected == 1 &&
                lastChargingMs > 0L &&
                (input.timestampMs - lastChargingMs) <= CONTINUOUS_CHARGE_MAX_GAP_MS
            if (chargeRestoredFromDisk &&
                activeChargeStart != null &&
                lastChargingMs > 0L &&
                (input.timestampMs - lastChargingMs) >= CHARGE_END_IDLE_MS &&
                !isContinuousCharge
            ) {
                finished = finalizeActiveCharge()
            }
            chargeRestoredFromDisk = false
            if (activeChargeStart == null) {
                activeChargeStart = input
                chargePowerSum = 0.0
                chargeMaxPower = 0.0
                chargeMaxTemp = input.batteryTempAvg ?: -100.0
                chargeSamples = 0
            } else {
                activeChargeStart = activeChargeStart?.copy(
                    availEnergyKwh = activeChargeStart?.availEnergyKwh ?: input.availEnergyKwh,
                    soc = activeChargeStart?.soc ?: input.soc,
                    odometerKm = activeChargeStart?.odometerKm ?: input.odometerKm,
                    lat = activeChargeStart?.lat ?: input.lat,
                    lon = activeChargeStart?.lon ?: input.lon
                )
            }
            val prevCharge = lastChargeSample
            lastChargeSample = input.copy(
                availEnergyKwh = input.availEnergyKwh ?: prevCharge?.availEnergyKwh,
                soc = input.soc ?: prevCharge?.soc,
                odometerKm = input.odometerKm ?: prevCharge?.odometerKm,
                batteryTempAvg = input.batteryTempAvg ?: prevCharge?.batteryTempAvg,
                lat = input.lat ?: prevCharge?.lat,
                lon = input.lon ?: prevCharge?.lon
            )
            lastChargingMs = input.timestampMs
            chargePowerSum += power.coerceAtLeast(0.0)
            if (power > chargeMaxPower) chargeMaxPower = power
            val temp = input.batteryTempAvg
            if (temp != null && temp > chargeMaxTemp) chargeMaxTemp = temp
            chargeSamples++
            return finished
        }

        if (activeChargeStart == null) return null
        val idleMs = input.timestampMs - lastChargingMs
        // Grace period so short BT drops, missed CAN frames, or top-balancing dips
        // do not split or discard an active charging session.
        if (idleMs >= CHARGE_END_IDLE_MS || input.plugConnected == 0) {
            return finalizeActiveCharge(fallbackEnd = input)
        }
        return null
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
        const val CHARGE_END_IDLE_MS = 2 * 60 * 1000L
        const val CONTINUOUS_CHARGE_MAX_GAP_MS = 12 * 60 * 60 * 1000L
    }
}
