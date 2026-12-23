package lu.fisch.canze.telemetry

import kotlinx.serialization.Serializable

@Serializable
data class IngestPayload(
    val vin: String,
    val appVersion: String = "2.0.0-zoe-q210",
    val samples: List<SampleDto> = emptyList(),
    val trips: List<TripDto> = emptyList(),
    val charges: List<ChargeDto> = emptyList(),
    val snapshots: List<HealthSnapshotDto> = emptyList(),
    val bmsChargeHistory: List<BmsChargeHistoryDto> = emptyList(),
    val dtcEvents: List<DtcEventDto> = emptyList()
)

@Serializable
data class DtcEventDto(
    val id: String,
    val timestampMs: Long,
    val ecu: String,
    val code: String,
    val rawId: String,
    val eventType: String,
    val severity: String,
    val titleCs: String,
    val flags: String = "",
    val odometerKm: Double? = null,
    val carMileageKm: Int? = null,
    val carOccurrenceCount: Int? = null,
    val timesDetected: Int = 1,
    val timesCleared: Int = 0,
    val isRecurring: Boolean = false,
    val note: String? = null
)

@Serializable
data class BmsChargeHistoryDto(
    val slotIndex: Int,
    val odometerKm: Double,
    val endSoc: Double,
    val durationMin: Int? = null,
    val tempC: Double? = null,
    val chargeType: Int? = null,
    val endStatus: Int? = null,
    val observedAtMs: Long
)

@Serializable
data class SampleDto(
    val id: String,
    val timestampMs: Long,
    val soc: Double? = null,
    val realSoc: Double? = null,
    val soh: Double? = null,
    val odometerKm: Double? = null,
    val rangeKm: Double? = null,
    val speedKmh: Double? = null,
    val powerKw: Double? = null,
    val availEnergyKwh: Double? = null,
    val batteryTempAvg: Double? = null,
    val outsideTemp: Double? = null,
    val hvVoltage: Double? = null,
    val hvCurrent: Double? = null,
    val aux12V: Double? = null,
    val avgConsumptionKwh100: Double? = null,
    val chargingStatus: Int? = null,
    val plugConnected: Int? = null,
    val chargingPowerKw: Double? = null
)

@Serializable
data class TripDto(
    val id: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startOdometerKm: Double,
    val endOdometerKm: Double,
    val distanceKm: Double,
    val startSoc: Double,
    val endSoc: Double,
    val energyUsedKwh: Double,
    val avgConsumptionKwh100: Double,
    val avgSpeedKmh: Double,
    val avgBatteryTemp: Double,
    val avgOutsideTemp: Double? = null,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val endLat: Double? = null,
    val endLon: Double? = null
)

@Serializable
data class ChargeDto(
    val id: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startSoc: Double,
    val endSoc: Double,
    val chargedKwh: Double,
    val maxPowerKw: Double,
    val avgPowerKw: Double,
    val maxBatteryTemp: Double,
    val odometerKm: Double? = null,
    val lat: Double? = null,
    val lon: Double? = null
)

@Serializable
data class HealthSnapshotDto(
    val id: String,
    val timestampMs: Long,
    val odometerKm: Double? = null,
    val soh: Double? = null,
    val availEnergyKwh: Double? = null,
    val cellVoltageMin: Double? = null,
    val cellVoltageMax: Double? = null,
    val cellImbalanceMv: Double? = null,
    val aux12V: Double? = null,
    val cellVoltages: List<Double> = emptyList(),
    val moduleTemps: List<Double> = emptyList(),
    val activeDtcs: List<ActiveDtcDto> = emptyList()
)

@Serializable
data class ActiveDtcDto(
    val ecu: String,
    val code: String,
    val titleCs: String,
    val severity: String
)
