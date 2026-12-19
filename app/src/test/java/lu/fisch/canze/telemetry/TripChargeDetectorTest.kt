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
        // Brief dip does not finalize immediately
        assertNull(detector.process(TelemetryInput(t0 + 620_000, 0.0, 50010.0, 80.0, 17.6, 25.0, 2, 0.0)).finishedCharge)
        // Finalizes after 2-minute grace period
        val evt = detector.process(TelemetryInput(t0 + 730_000, 0.0, 50010.0, 80.0, 17.6, 25.0, 2, 0.0))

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

    @Test
    fun detectsChargeFromPlugConnectedAndHvPowerWhenStatusIsNull() {
        val detector = TripChargeDetector()
        val t0 = 5_000_000L

        assertNull(
            detector.process(
                TelemetryInput(
                    t0, 0.0, 44088.0, 91.94, 13.955, 19.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 3.96
                )
            ).finishedCharge
        )
        assertNull(
            detector.process(
                TelemetryInput(
                    t0 + 600_000, 0.0, 44088.0, 99.64, 15.20, 20.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 2.74
                )
            ).finishedCharge
        )
        // Unplugging finalizes immediately
        val evt = detector.process(
            TelemetryInput(
                t0 + 620_000, 0.0, 44088.0, 99.64, 15.20, 20.0,
                chargingStatus = null, chargingPowerKw = null,
                plugConnected = 0, hvPowerKw = 0.0
            )
        )

        val charge = evt.finishedCharge
        assertNotNull(charge)
        assertEquals(91.94, charge!!.startSoc, 0.01)
        assertEquals(99.64, charge.endSoc, 0.01)
        assertEquals(1.245, charge.chargedKwh, 0.01)
        assertEquals(3.96, charge.maxPowerKw, 0.01)
    }

    @Test
    fun restoredActiveTripFinalizesInsteadOfMergingOnLaterMovingSample() {
        val t0 = 10_000_000L
        val first = TripChargeDetector()
        assertNull(first.process(TelemetryInput(t0, 60.0, 44088.0, 99.0, 15.4, 16.0, null, null)).finishedTrip)
        assertNull(first.process(TelemetryInput(t0 + 1_800_000, 30.0, 44115.0, 63.0, 9.65, 18.0, null, null)).finishedTrip)

        val savedState = first.exportState()

        // Simulate process restart hours later, starting directly with a moving sample
        val restored = TripChargeDetector()
        restored.restoreState(savedState)
        val returnStart = t0 + 12_600_000L
        val evt = restored.process(TelemetryInput(returnStart, 45.0, 44115.0, 62.5, 9.6, 14.0, null, null))

        val outbound = evt.finishedTrip
        assertNotNull(outbound)
        assertEquals(27.0, outbound!!.distanceKm, 0.01)
        assertEquals(5.75, outbound.energyUsedKwh, 0.01)

        // And the new return trip tracks separately
        restored.process(TelemetryInput(returnStart + 1_200_000, 70.0, 44144.0, 21.2, 3.3, 16.0, null, null))
        val returned = restored.flushActiveSessions().finishedTrip
        assertNotNull(returned)
        assertEquals(29.0, returned!!.distanceKm, 0.01)
    }

    @Test
    fun preservesLastKnownOdometerAndEnergyAcrossPartialNullMovingSamples() {
        val detector = TripChargeDetector()
        val t0 = 20_000_000L

        detector.process(TelemetryInput(t0, 50.0, 44100.0, 80.0, 12.0, 15.0, null, null))
        detector.process(TelemetryInput(t0 + 300_000, 60.0, 44112.0, 65.0, 9.8, 16.0, null, null))
        // Partial sample with null odometer/energy/soc should not erase previous values
        detector.process(TelemetryInput(t0 + 310_000, 55.0, null, null, null, 16.0, null, null))

        val trip = detector.flushActiveSessions().finishedTrip
        assertNotNull(trip)
        assertEquals(12.0, trip!!.distanceKm, 0.01)
        assertEquals(2.2, trip.energyUsedKwh, 0.01)
        assertEquals(65.0, trip.endSoc, 0.01)
    }

    @Test
    fun fillsMissingEndCoordinatesFromFallbackEndOnFinalize() {
        val detector = TripChargeDetector()
        val t0 = 30_000_000L

        detector.process(TelemetryInput(t0, 50.0, 44120.0, 53.0, 8.1, 16.0, null, null, lat = 49.73, lon = 13.36))
        detector.process(TelemetryInput(t0 + 60_000, 40.0, 44144.0, 21.2, 3.3, 16.0, null, null, lat = null, lon = null))
        // Stationary sample 3+ min later provides GPS fix at destination
        val trip = detector.process(
            TelemetryInput(t0 + 250_000, 0.0, 44144.0, 21.2, 3.3, 16.0, null, null, lat = 49.5789, lon = 13.4219)
        ).finishedTrip

        assertNotNull(trip)
        assertEquals(49.73, trip!!.startLat!!, 0.0001)
        assertEquals(13.36, trip.startLon!!, 0.0001)
        assertEquals(49.5789, trip.endLat!!, 0.0001)
        assertEquals(13.4219, trip.endLon!!, 0.0001)
    }

    @Test
    fun preservesChargeStartAndEndAcrossPartialNullSamples() {
        val detector = TripChargeDetector()
        val t0 = 50_000_000L

        // First charging sample missing soc & odometer
        detector.process(TelemetryInput(t0, 0.0, null, null, 5.0, 16.0, 3, 10.0, plugConnected = 1))
        detector.process(TelemetryInput(t0 + 60_000, 0.0, 44210.0, 30.0, 6.0, 17.0, 3, 10.0, plugConnected = 1))
        detector.process(TelemetryInput(t0 + 180_000, 0.0, 44210.0, 55.0, 10.0, 18.0, 3, 10.0, plugConnected = 1))
        // Final charging sample with null soc/availEnergy
        detector.process(TelemetryInput(t0 + 190_000, 0.0, null, null, null, 18.0, 3, 8.0, plugConnected = 1))

        val charge = detector.flushActiveSessions().finishedCharge
        assertNotNull(charge)
        assertEquals(30.0, charge!!.startSoc, 0.01)
        assertEquals(55.0, charge.endSoc, 0.01)
        assertEquals(5.0, charge.chargedKwh, 0.01)
    }

    @Test
    fun restoredActiveChargeContinuesAcrossReconnectsAtSameOdometer() {
        val t0 = 60_000_000L
        val first = TripChargeDetector()
        assertNull(
            first.process(
                TelemetryInput(
                    t0, 0.0, 44144.0, 23.06, 3.51, 18.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 3.5
                )
            ).finishedCharge
        )
        assertNull(
            first.process(
                TelemetryInput(
                    t0 + 60_000L, 0.0, 44144.0, 23.5, 3.6, 18.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 3.9
                )
            ).finishedCharge
        )
        val saved = first.exportState()

        // Reconnect 45 minutes later while STILL plugged in and charging at same odometer
        val second = TripChargeDetector()
        second.restoreState(saved)
        val t1 = t0 + 45 * 60_000L
        assertNull(
            second.process(
                TelemetryInput(
                    t1, 0.0, 44144.0, 57.6, 8.77, 16.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 4.05
                )
            ).finishedCharge
        )
        val saved2 = second.exportState()

        // Reconnect 34 minutes later while STILL charging at same odometer
        val third = TripChargeDetector()
        third.restoreState(saved2)
        val t2 = t1 + 34 * 60_000L
        assertNull(
            third.process(
                TelemetryInput(
                    t2, 0.0, 44144.0, 73.04, 11.19, 16.0,
                    chargingStatus = null, chargingPowerKw = null,
                    plugConnected = 1, hvPowerKw = 4.02
                )
            ).finishedCharge
        )
        val finalCharge = third.flushActiveSessions().finishedCharge
        assertNotNull(finalCharge)
        assertEquals(t0, finalCharge!!.startTimeMs)
        assertEquals(t2, finalCharge.endTimeMs)
        assertEquals(23.06, finalCharge.startSoc, 0.01)
        assertEquals(73.04, finalCharge.endSoc, 0.01)
        assertEquals(7.68, finalCharge.chargedKwh, 0.02)
    }
}
