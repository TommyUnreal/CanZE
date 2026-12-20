package lu.fisch.canze.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeEstimatorTest {

    @Test
    fun returnsRawRangeWhenValid() {
        val res = RangeEstimator.resolveEffectiveRangeKm(
            rawRangeKm = 84.0,
            availEnergyKwh = 12.0,
            soc = 75.0,
            soh = 70.0,
            tripAvgCons = 16.0,
            carAvgCons = 17.0
        )
        assertNotNull(res)
        assertEquals(84.0, res!!.km, 0.01)
        assertFalse(res.isEstimated)
    }

    @Test
    fun estimatesRangeFromEnergyWhenBusReports1023() {
        val res = RangeEstimator.resolveEffectiveRangeKm(
            rawRangeKm = 1023.0,
            availEnergyKwh = 8.0,
            soc = 50.0,
            soh = 70.0,
            tripAvgCons = 16.0,
            carAvgCons = 18.0
        )
        assertNotNull(res)
        assertEquals(50.0, res!!.km, 0.01)
        assertTrue(res.isEstimated)
    }

    @Test
    fun fallsBackToSocAndSohWhenEnergyMissing() {
        val res = RangeEstimator.resolveEffectiveRangeKm(
            rawRangeKm = 1023.0,
            availEnergyKwh = null,
            soc = 50.0,
            soh = 80.0,
            tripAvgCons = null,
            carAvgCons = null
        )
        assertNotNull(res)
        // 50% * 22 kWh * 80% = 8.8 kWh; 8.8 / 16.0 * 100 = 55 km
        assertEquals(55.0, res!!.km, 0.01)
        assertTrue(res.isEstimated)
    }

    @Test
    fun returnsNullWhenNoDataAvailable() {
        assertNull(RangeEstimator.resolveEffectiveRangeKm(1023.0, null, null, null, null, null))
    }
}
