package lu.fisch.canze.telemetry

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargingCurveEngineTest {

    @Test
    fun binsSamplesByHalfPercentSocAndResetsOnNewSession() {
        val engine = ChargingCurveEngine()
        val t0 = 1_000_000L

        engine.recordSample(soc = 20.1, powerKw = 20.0, tempC = 14.0, timestampMs = t0)
        engine.recordSample(soc = 20.4, powerKw = 22.0, tempC = 16.0, timestampMs = t0 + 10_000L)
        engine.recordSample(soc = 80.2, powerKw = 11.0, tempC = 20.0, timestampMs = t0 + 600_000L)

        val pts = engine.getPoints()
        assertEquals(2, pts.size)
        assertEquals(20.0, pts[0].soc, 0.01)
        assertEquals(21.0, pts[0].powerKw, 0.01)
        assertEquals(15.0, pts[0].tempC!!, 0.01)
        assertEquals(80.0, pts[1].soc, 0.01)

        // Drop > 5% SoC starts a fresh curve
        val resetPts = engine.recordSample(soc = 30.0, powerKw = 19.0, tempC = 12.0, timestampMs = t0 + 700_000L)
        assertEquals(1, resetPts.size)
        assertEquals(30.0, resetPts[0].soc, 0.01)
    }
}
