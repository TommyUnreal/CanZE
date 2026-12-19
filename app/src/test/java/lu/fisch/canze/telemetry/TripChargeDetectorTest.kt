package lu.fisch.canze.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TripChargeDetectorTest {

    @Test
    fun detectsCompleteTripAndComputesConsumption() {
        val detector = TripChargeDetector()
        val t0 = 1_000_000L

        assertNull(detector.process(TelemetryInput(t0, 0.0, 50000.0, 80.0, 17.6, 20.0, 0, 0.0)).finishedTrip)
        assertNull(detector.process(TelemetryInput(t0 + 10_000, 50.0, 50000.0, 80.0, 17.6, 20.0, 0, 0.0)).finishedTrip)
        assertNull(detector.process(TelemetryInput(t0 + 600_000, 45.0, 50010.0, 72.0, 16.0, 21.0, 0, 0.0)).finishedTrip)
        // Stationary for > 3 minutes ends the trip
        val evt = detector.process(TelemetryInput(t0 + 800_000, 0.0, 50010.0, 72.0, 16.0, 21.0, 0, 0.0))

        val trip = evt.finishedTrip
        assertNotNull(trip)
        assertEquals(10.0, trip!!.distanceKm, 0.01)
        assertEquals(1.6, trip.energyUsedKwh, 0.01)
        assertEquals(16.0, trip.avgConsumptionKwh100, 0.1)
    }

    @Test
    fun detectsCompleteChargeSession() {
        val detector = TripChargeDetector()
        val t0 = 2_000_000L

        assertNull(detector.process(TelemetryInput(t0, 0.0, 50010.0, 30.0, 6.6, 18.0, 3, 11.0)).finishedCharge)
        assertNull(detector.process(TelemetryInput(t0 + 300_000, 0.0, 50010.0, 55.0, 12.1, 22.0, 3, 21.0)).finishedCharge)
        assertNull(detector.process(TelemetryInput(t0 + 600_000, 0.0, 50010.0, 80.0, 17.6, 25.0, 3, 18.0)).finishedCharge)
        val evt = detector.process(TelemetryInput(t0 + 620_000, 0.0, 50010.0, 80.0, 17.6, 25.0, 2, 0.0))

        val charge = evt.finishedCharge
        assertNotNull(charge)
        assertEquals(30.0, charge!!.startSoc, 0.01)
        assertEquals(80.0, charge.endSoc, 0.01)
        assertEquals(11.0, charge.chargedKwh, 0.01)
        assertEquals(21.0, charge.maxPowerKw, 0.01)
        assertEquals(25.0, charge.maxBatteryTemp, 0.01)
    }

    @Test
    fun flushActiveSessionsSavesTripAndChargeImmediately() {
        val detector = TripChargeDetector()
        val t0 = 3_000_000L

        assertNull(detector.process(TelemetryInput(t0, 40.0, 50100.0, 70.0, 15.0, 20.0, 0, 0.0)).finishedTrip)
        assertNull(detector.process(TelemetryInput(t0 + 120_000, 55.0, 50105.0, 65.0, 14.1, 20.5, 0, 0.0)).finishedTrip)

        val flushedTrip = detector.flushActiveSessions().finishedTrip
        assertNotNull(flushedTrip)
        assertEquals(5.0, flushedTrip!!.distanceKm, 0.01)
        assertEquals(0.9, flushedTrip.energyUsedKwh, 0.01)

        // Start a charge session and flush before status flips to finished
        assertNull(detector.process(TelemetryInput(t0 + 200_000, 0.0, 50105.0, 40.0, 8.8, 19.0, 3, 11.0)).finishedCharge)
        assertNull(detector.process(TelemetryInput(t0 + 500_000, 0.0, 50105.0, 55.0, 12.1, 21.0, 3, 11.0)).finishedCharge)

        val flushedCharge = detector.flushActiveSessions().finishedCharge
        assertNotNull(flushedCharge)
        assertEquals(3.3, flushedCharge!!.chargedKwh, 0.01)
        assertEquals(11.0, flushedCharge.maxPowerKw, 0.01)
    }

    @Test
    fun flushIgnoresSubThresholdTrip() {
        val detector = TripChargeDetector()
        val t0 = 4_000_000L

        detector.process(TelemetryInput(t0, 10.0, 50200.0, 70.0, 15.0, 20.0, 0, 0.0))
        detector.process(TelemetryInput(t0 + 10_000, 12.0, 50200.1, 70.0, 14.99, 20.0, 0, 0.0))

        val flushed = detector.flushActiveSessions()
        assertNull(flushed.finishedTrip)
        assertNull(flushed.finishedCharge)
    }
}
