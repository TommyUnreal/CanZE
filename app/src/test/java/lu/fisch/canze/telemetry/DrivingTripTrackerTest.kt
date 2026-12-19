package lu.fisch.canze.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingTripTrackerTest {

    @Test
    fun calculatesTripAvgSpeedAndConsumptionWithZoeSignConvention() {
        val engine = DrivingTripEngine()
        val t0 = 1_000_000L

        // ZOE Q210: negative V*A means discharging/driving.
        // 400 V * -30 A = -12 kW discharging -> drivePowerKw = +12 kW.
        // Driving at 60 km/h: in 1 second = 0.01667 km, energy = 0.003333 kWh -> 20 kWh/100km.
        for (i in 0..20) {
            engine.process(
                DrivingSampleInput(
                    timestampMs = t0 + i * 1_000L,
                    speedKmh = 60.0,
                    hvVoltage = 400.0,
                    hvCurrent = -30.0,
                    availEnergyKwh = 15.0 - i * 0.0033,
                    soc = 70.0,
                    rangeKm = 90.0,
                    carAvgConsumption = 18.5,
                    bestAvgConsumption = 12.1,
                    worstAvgConsumption = 24.3
                )
            )
        }

        val s = engine.getState()
        assertTrue(s.tripActive)
        assertNotNull(s.tripAvgSpeedKmh)
        assertEquals(60.0, s.tripAvgSpeedKmh!!, 0.5)
        assertNotNull(s.tripAvgConsumptionKwh100)
        assertEquals(20.0, s.tripAvgConsumptionKwh100!!, 0.5)
        assertNotNull(s.rolling1kmConsumptionKwh100)
        assertEquals(20.0, s.rolling1kmConsumptionKwh100!!, 0.5)
    }

    @Test
    fun rolling1kmEvictsOldSegmentsAndReflectsRegen() {
        val engine = DrivingTripEngine()
        val t0 = 2_000_000L

        // Phase 1: drive 1.0 km at 72 km/h (20 m/s = 0.02 km/s -> 50 seconds) at +20 kW draw (400V, -50A)
        for (i in 0..50) {
            engine.process(
                DrivingSampleInput(
                    timestampMs = t0 + i * 1_000L,
                    speedKmh = 72.0,
                    hvVoltage = 400.0,
                    hvCurrent = -50.0,
                    availEnergyKwh = 16.0
                )
            )
        }
        val afterHighDraw = engine.getState().rolling1kmConsumptionKwh100!!
        assertTrue("Expected high consumption after phase 1, got $afterHighDraw", afterHighDraw > 25.0)

        // Phase 2: drive another 1.0 km at 72 km/h under regen -10 kW (400V, +25A)
        val t1 = t0 + 51_000L
        for (i in 0..50) {
            engine.process(
                DrivingSampleInput(
                    timestampMs = t1 + i * 1_000L,
                    speedKmh = 72.0,
                    hvVoltage = 400.0,
                    hvCurrent = 25.0,
                    availEnergyKwh = 16.0
                )
            )
        }
        val afterRegen = engine.getState().rolling1kmConsumptionKwh100!!
        assertTrue("Expected negative consumption after 1 km regen, got $afterRegen", afterRegen < 0.0)
    }

    @Test
    fun recordsFullTripSeriesAndRetainsConsumptionOnDisconnect() {
        val engine = DrivingTripEngine()
        val t0 = 3_000_000L

        engine.process(
            DrivingSampleInput(
                timestampMs = t0,
                speedKmh = 50.0,
                hvVoltage = 390.0,
                hvCurrent = -20.0,
                availEnergyKwh = 14.0,
                soc = 65.0,
                rangeKm = 80.0,
                carAvgConsumption = 16.4,
                bestAvgConsumption = 11.2,
                worstAvgConsumption = 22.8
            )
        )
        engine.process(
            DrivingSampleInput(
                timestampMs = t0 + 6_000L,
                speedKmh = 50.0,
                hvVoltage = 390.0,
                hvCurrent = -20.0,
                availEnergyKwh = 13.8,
                soc = 64.0,
                rangeKm = 78.0
            )
        )

        // Simulate disconnect / NaN / zero readings
        val afterDisconnect = engine.process(
            DrivingSampleInput(
                timestampMs = t0 + 12_000L,
                speedKmh = Double.NaN,
                hvVoltage = Double.NaN,
                hvCurrent = Double.NaN,
                availEnergyKwh = Double.NaN,
                soc = Double.NaN,
                rangeKm = Double.NaN,
                carAvgConsumption = 0.0,
                bestAvgConsumption = Double.NaN,
                worstAvgConsumption = 0.0
            )
        )

        assertEquals(2, afterDisconnect.tripEnergySeries.size)
        assertEquals(2, afterDisconnect.tripSocSeries.size)
        assertEquals(2, afterDisconnect.tripRangeSeries.size)
        assertEquals(16.4, afterDisconnect.lastCarAvgConsumption!!, 0.001)
        assertEquals(11.2, afterDisconnect.lastBestAvgConsumption!!, 0.001)
        assertEquals(22.8, afterDisconnect.lastWorstAvgConsumption!!, 0.001)

        // Restore round-trip preserves series and metrics
        val exported = engine.exportForPersistence()
        val restored = DrivingTripEngine()
        restored.restore(exported)
        assertEquals(2, restored.getState().tripEnergySeries.size)
        assertEquals(16.4, restored.getState().lastCarAvgConsumption!!, 0.001)
    }

    @Test
    fun resetsTripAfterThreeMinuteIdleTimeoutWhenMovingAgain() {
        val engine = DrivingTripEngine()
        val t0 = 4_000_000L

        for (i in 0..10) {
            engine.process(
                DrivingSampleInput(
                    timestampMs = t0 + i * 1_000L,
                    speedKmh = 60.0,
                    hvVoltage = 400.0,
                    hvCurrent = -25.0,
                    availEnergyKwh = 15.0,
                    soc = 70.0,
                    rangeKm = 85.0,
                    carAvgConsumption = 17.0
                )
            )
        }
        assertTrue(engine.getState().tripDistanceKm > 0.1)

        // 4 minutes later, start driving again -> new trip starts, carAvgConsumption retained
        val newTrip = engine.process(
            DrivingSampleInput(
                timestampMs = t0 + 4 * 60_000L,
                speedKmh = 30.0,
                hvVoltage = 400.0,
                hvCurrent = -10.0,
                availEnergyKwh = 14.5,
                soc = 68.0,
                rangeKm = 82.0
            )
        )
        assertEquals(0.0, newTrip.tripDistanceKm, 0.0001)
        assertEquals(1, newTrip.tripEnergySeries.size)
        assertEquals(17.0, newTrip.lastCarAvgConsumption!!, 0.001)
    }

    @Test
    fun chargingClearsTripActiveAndDoesNotCorruptConsumptionOrSeries() {
        val engine = DrivingTripEngine()
        val t0 = 5_000_000L

        // Drive ~0.33 km with energy dropping 10.0 -> 9.6 kWh
        for (i in 0..20) {
            val energy = if (i < 10) 10.0 else 9.6
            engine.process(
                DrivingSampleInput(
                    timestampMs = t0 + i * 1_000L,
                    speedKmh = 60.0,
                    hvVoltage = 400.0,
                    hvCurrent = -25.0,
                    availEnergyKwh = energy,
                    soc = 50.0 - i * 0.1,
                    rangeKm = 60.0
                )
            )
        }
        val beforeCharge = engine.getState()
        val seriesSizeBefore = beforeCharge.tripEnergySeries.size
        val consBefore = beforeCharge.tripAvgConsumptionKwh100!!
        assertTrue(beforeCharge.tripActive)
        assertTrue(consBefore > 0.0)

        // Start charging with energy rising well above trip start
        val duringCharge = engine.process(
            DrivingSampleInput(
                timestampMs = t0 + 30_000L,
                speedKmh = 0.0,
                hvVoltage = 400.0,
                hvCurrent = 25.0,
                availEnergyKwh = 15.0,
                soc = 75.0,
                rangeKm = 90.0,
                chargingStatus = 3,
                plugConnected = 1,
                chargingPowerKw = 11.0
            )
        )
        assertTrue(!duringCharge.tripActive)
        assertEquals(consBefore, duringCharge.tripAvgConsumptionKwh100!!, 0.001)
        assertEquals(seriesSizeBefore, duringCharge.tripEnergySeries.size)
    }
}
