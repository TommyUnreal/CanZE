package lu.fisch.canze.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BmsChargeHistoryReconcilerTest {

    @Test
    fun detectsOvernightChargeWhenPhoneReconnectsAtFull() {
        val baseline = ChargeBaseline(
            timestampMs = 1_000_000L,
            soc = 31.66,
            availEnergyKwh = 4.85,
            odometerKm = 44088.0,
            totalChargedKwh = 1234.0,
            totalChargeCount = 120,
            lastBmsHistSignature = "44050:99:180"
        )
        val current = ReconcileInput(
            timestampMs = 1_000_000L + 10 * 3600_000L,
            soc = 100.0,
            availEnergyKwh = 15.45,
            odometerKm = 44088.0,
            speedKmh = 0.0,
            batteryTempAvg = 17.0,
            totalChargedKwh = 1244.6,
            totalChargeCount = 121,
            latestBmsSlot = BmsChargeSlot(
                odometerKm = 44088.0,
                endSoc = 100.0,
                tempC = 18.0,
                durationMin = 171
            ),
            lat = 49.578938,
            lon = 13.421938
        )

        val charge = BmsChargeHistoryReconciler.reconcile(baseline, current)
        assertNotNull(charge)
        assertEquals(31.66, charge!!.startSoc, 0.01)
        assertEquals(100.0, charge.endSoc, 0.01)
        assertEquals(10.60, charge.chargedKwh, 0.01)
        assertEquals(18.0, charge.maxBatteryTemp, 0.01)
        assertEquals(44088.0, charge.odometerKm!!, 0.01)
        assertEquals(49.578938, charge.lat!!, 0.0001)
        assertEquals(13.421938, charge.lon!!, 0.0001)
        assertEquals(current.timestampMs - 171 * 60_000L, charge.startTimeMs)
        assertEquals(current.timestampMs, charge.endTimeMs)
    }

    @Test
    fun ignoresSmallGapOrNoEnergyIncrease() {
        val baseline = ChargeBaseline(
            timestampMs = 1_000_000L,
            soc = 80.0,
            availEnergyKwh = 12.0,
            odometerKm = 44088.0
        )
        // Too short gap
        assertNull(
            BmsChargeHistoryReconciler.reconcile(
                baseline,
                ReconcileInput(
                    timestampMs = 1_000_000L + 60_000L,
                    soc = 95.0,
                    availEnergyKwh = 14.5,
                    odometerKm = 44088.0,
                    speedKmh = 0.0,
                    batteryTempAvg = 18.0
                )
            )
        )
        // Car moved without BMS counter increment
        assertNull(
            BmsChargeHistoryReconciler.reconcile(
                baseline,
                ReconcileInput(
                    timestampMs = 1_000_000L + 3600_000L,
                    soc = 85.0,
                    availEnergyKwh = 13.0,
                    odometerKm = 44100.0,
                    speedKmh = 0.0,
                    batteryTempAvg = 18.0
                )
            )
        )
    }

    @Test
    fun detectsChargeChargedAwayFromHomeUsingBmsCounterAndTotalKwh() {
        val baseline = ChargeBaseline(
            timestampMs = 1_000_000L,
            soc = 50.0,
            availEnergyKwh = 7.5,
            odometerKm = 44088.0,
            totalChargedKwh = 1200.0,
            totalChargeCount = 120,
            lastBmsHistSignature = "44080:95:90"
        )
        val current = ReconcileInput(
            timestampMs = 1_000_000L + 5 * 3600_000L,
            soc = 52.0,
            availEnergyKwh = 7.8,
            odometerKm = 44130.0,
            speedKmh = 0.0,
            batteryTempAvg = 19.0,
            totalChargedKwh = 1208.5,
            totalChargeCount = 121,
            latestBmsSlot = BmsChargeSlot(
                odometerKm = 44110.0,
                endSoc = 90.0,
                tempC = 22.0,
                durationMin = 120
            )
        )

        val charge = BmsChargeHistoryReconciler.reconcile(baseline, current)
        assertNotNull(charge)
        assertEquals(8.5, charge!!.chargedKwh, 0.01)
        assertEquals(90.0, charge.endSoc, 0.01)
        assertEquals(22.0, charge.maxBatteryTemp, 0.01)
        assertEquals(44110.0, charge.odometerKm!!, 0.01)
    }

    @Test
    fun rejectsPhantomChargeAfterDrivingWithStaleBmsSlotAndTotalKwhJump() {
        // Reproduces C-27419065: car drove 44252 -> 44279 km, Total_kWh jumped +6.0,
        // slot 0 was still the old 44249 km full charge (100%, 26 min) and count did not increase.
        val baseline = ChargeBaseline(
            timestampMs = 1797923243108L,
            soc = 91.24,
            availEnergyKwh = 13.89,
            odometerKm = 44252.0,
            totalChargedKwh = 1200.0,
            totalChargeCount = 120,
            lastBmsHistSignature = "44249:100:26"
        )
        val current = ReconcileInput(
            timestampMs = 1797927419065L,
            soc = 62.74,
            availEnergyKwh = 9.495,
            odometerKm = 44279.0,
            speedKmh = 0.0,
            batteryTempAvg = 7.0,
            totalChargedKwh = 1206.0,
            totalChargeCount = 120,
            latestBmsSlot = BmsChargeSlot(
                odometerKm = 44249.0,
                endSoc = 100.0,
                tempC = 10.0,
                durationMin = 26
            )
        )
        assertNull(BmsChargeHistoryReconciler.reconcile(baseline, current))
    }

    @Test
    fun rejectsPhantomZeroToSixtyJumpFromSleepSentinelBaseline() {
        val baseline = ChargeBaseline(
            timestampMs = 1_000_000L,
            soc = 0.0,
            availEnergyKwh = 0.0,
            odometerKm = 44182.0,
            totalChargedKwh = 1250.0,
            totalChargeCount = 125
        )
        val current = ReconcileInput(
            timestampMs = 1_000_000L + 30 * 60_000L,
            soc = 59.82,
            availEnergyKwh = 9.19,
            odometerKm = 44182.0,
            speedKmh = 0.0,
            batteryTempAvg = 11.0,
            totalChargedKwh = 1250.0,
            totalChargeCount = 125
        )
        assertNull(BmsChargeHistoryReconciler.reconcile(baseline, current))
    }
}
