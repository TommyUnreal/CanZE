package lu.fisch.canze.bridge

import lu.fisch.canze.classes.Sid
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanFieldSanitizerTest {

    @Test
    fun detectsSleepSentinelFrames() {
        assertTrue(CanFieldSanitizer.isSleepSentinelFrame(Sid.SOH, 126.0))
        assertTrue(CanFieldSanitizer.isSleepSentinelFrame(Sid.HvTemp, 80.0))
        assertTrue(CanFieldSanitizer.isSleepSentinelFrame(Sid.TractionBatteryVoltage, 500.0))

        assertFalse(CanFieldSanitizer.isSleepSentinelFrame(Sid.SOH, 72.0))
        assertFalse(CanFieldSanitizer.isSleepSentinelFrame(Sid.HvTemp, 18.0))
        assertFalse(CanFieldSanitizer.isSleepSentinelFrame(Sid.TractionBatteryVoltage, 365.0))
    }

    @Test
    fun rejectsImplausibleValuesAndRange1023() {
        val current = mapOf(
            Sid.RealSoC to FieldSnapshot(Sid.RealSoC, value = 54.4),
            Sid.SoC to FieldSnapshot(Sid.SoC, value = 52.0)
        )
        assertFalse(CanFieldSanitizer.isPlausibleValue(Sid.RangeEstimate, 1023.0, current, false))
        assertTrue(CanFieldSanitizer.isPlausibleValue(Sid.RangeEstimate, 62.0, current, false))

        assertFalse(CanFieldSanitizer.isPlausibleValue(Sid.SoC, 0.0, current, false))
        assertFalse(CanFieldSanitizer.isPlausibleValue(Sid.AvailableEnergy, 0.0, current, false))
        assertFalse(CanFieldSanitizer.isPlausibleValue(Sid.WorstAverageConsumption, 0.5, current, false))
        assertTrue(CanFieldSanitizer.isPlausibleValue(Sid.WorstAverageConsumption, 22.4, current, false))
        assertFalse(CanFieldSanitizer.isPlausibleValue(Sid.PlugConnected, 1.0, current, recentlyAsleep = true))
        assertTrue(CanFieldSanitizer.isPlausibleValue(Sid.PlugConnected, 1.0, current, recentlyAsleep = false))
    }
}
