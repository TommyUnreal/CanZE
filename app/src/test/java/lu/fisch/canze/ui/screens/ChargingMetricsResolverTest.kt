package lu.fisch.canze.ui.screens

import lu.fisch.canze.bridge.FieldSnapshot
import lu.fisch.canze.classes.Sid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChargingMetricsResolverTest {

    private fun snap(sid: String, value: Double): Pair<String, FieldSnapshot> =
        sid to FieldSnapshot(sid = sid, value = value)

    @Test
    fun resolveChargingPowerKw_prefersChargingPower() {
        val fields = mapOf(
            snap(Sid.ChargingPower, 10.8),
            snap(Sid.DcPowerIn, 9.5),
            snap(Sid.MainsActivePower, 11200.0)
        )
        assertEquals(10.8, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_fallsBackToDcPowerIn() {
        val fields = mapOf(
            snap(Sid.DcPowerIn, 3.6),
            snap(Sid.TractionBatteryVoltage, 360.0),
            snap(Sid.TractionBatteryCurrent, 20.0)
        )
        assertEquals(3.6, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_fallsBackToHvVoltageAndCurrent() {
        val fields = mapOf(
            snap(Sid.TractionBatteryVoltage, 380.0),
            snap(Sid.TractionBatteryCurrent, 10.0)
        )
        assertEquals(3.8, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_fallsBackToMainsActivePower() {
        val fields = mapOf(
            snap(Sid.MainsActivePower, 7400.0)
        )
        assertEquals(7.4, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_prefersMainsWhenDcIsIdle() {
        val fields = mapOf(
            snap(Sid.DcPowerIn, -0.2),
            snap(Sid.MainsActivePower, 2300.0)
        )
        assertEquals(2.3, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_clampsSmallNegativeAuxDrawToZero() {
        val fields = mapOf(
            snap(Sid.DcPowerIn, -0.3)
        )
        assertEquals(0.0, resolveChargingPowerKw(fields)!!, 0.001)
    }

    @Test
    fun resolveChargingPowerKw_fallsBackToAvailableChargingPowerIgnoringSentinel() {
        val valid = mapOf(snap(Sid.AvailableChargingPower, 11.0))
        assertEquals(11.0, resolveChargingPowerKw(valid)!!, 0.001)

        val sentinel = mapOf(snap(Sid.AvailableChargingPower, 60.0))
        assertNull(resolveChargingPowerKw(sentinel))
    }

    @Test
    fun resolvePilotAmps_prefersACPilotThenACPilotAmps() {
        val both = mapOf(
            snap(Sid.ACPilot, 16.0),
            snap(Sid.ACPilotAmps, 10.0)
        )
        assertEquals(16.0, resolvePilotAmps(both)!!, 0.001)

        val onlyAmps = mapOf(snap(Sid.ACPilotAmps, 13.0))
        assertEquals(13.0, resolvePilotAmps(onlyAmps)!!, 0.001)
    }

    @Test
    fun resolvePilotAmps_convertsJ1772DutyCycle() {
        val lowDuty = mapOf(snap(Sid.ACPilotDutyCycle, 20.0))
        assertEquals(12.0, resolvePilotAmps(lowDuty)!!, 0.001)

        val highDuty = mapOf(snap(Sid.ACPilotDutyCycle, 90.0))
        assertEquals(65.0, resolvePilotAmps(highDuty)!!, 0.001)
    }

    @Test
    fun resolveChargingStatusCode_prefersChargingStatusDisplay() {
        val fields = mapOf(
            snap(Sid.ChargingStatusDisplay, 3.0),
            snap(Sid.SupervisorState, 1.0),
            snap(Sid.PlugConnected, 0.0)
        )
        assertEquals(3, resolveChargingStatusCode(fields, 0.0))
    }

    @Test
    fun resolveChargingStatusCode_mapsSupervisorState() {
        assertEquals(3, resolveChargingStatusCode(mapOf(snap(Sid.SupervisorState, 6.0)), 0.0))
        assertEquals(2, resolveChargingStatusCode(mapOf(snap(Sid.SupervisorState, 8.0)), 0.0))
        assertEquals(4, resolveChargingStatusCode(mapOf(snap(Sid.SupervisorState, 11.0)), 0.0))
        assertEquals(5, resolveChargingStatusCode(mapOf(snap(Sid.SupervisorState, 1.0)), 0.0))
        assertEquals(0, resolveChargingStatusCode(mapOf(snap(Sid.SupervisorState, 0.0)), 0.0))
        assertEquals(
            3,
            resolveChargingStatusCode(
                mapOf(snap(Sid.SupervisorState, 0.0), snap(Sid.PlugConnected, 1.0)),
                2.5
            )
        )
    }

    @Test
    fun resolveChargingStatusCode_fallsBackToEvcAndHvTelemetry() {
        assertEquals(
            3,
            resolveChargingStatusCode(mapOf(snap(Sid.PlugConnected, 1.0)), 3.2)
        )
        assertEquals(
            2,
            resolveChargingStatusCode(mapOf(snap(Sid.PlugConnected, 1.0), snap(Sid.SoC, 99.8)), 0.0)
        )
        assertEquals(
            5,
            resolveChargingStatusCode(mapOf(snap(Sid.PlugConnected, 1.0)), 0.0)
        )
        assertEquals(
            0,
            resolveChargingStatusCode(mapOf(snap(Sid.PlugConnected, 0.0)), 0.0)
        )
        assertEquals(-1, resolveChargingStatusCode(emptyMap(), null))
    }
}
