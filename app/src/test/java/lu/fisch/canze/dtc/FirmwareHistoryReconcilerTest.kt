package lu.fisch.canze.dtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirmwareHistoryReconcilerTest {

    private fun fwRec(
        ecu: String = "EVC",
        diag: String = "05",
        supplier: String = "ABC",
        soft: String = "0102",
        version: String = "0304",
        reachable: Boolean = true
    ) = EcuFirmwareRecord(
        ecu = ecu,
        ecuName = "Test $ecu",
        fromIdHex = "0x7EC",
        diagVersion = diag,
        supplier = supplier,
        soft = soft,
        version = version,
        reachable = reachable
    )

    @Test
    fun firstScanRecordsBaselineWithoutChangeEvent() {
        val res = FirmwareHistoryReconciler.reconcile(
            existing = FirmwareHistoryFile(),
            scanned = listOf(fwRec("EVC"), fwRec("LBC", reachable = false)),
            nowMs = 1_000L,
            odometerKm = 80000.0
        )

        assertEquals(1, res.file.baselines.size)
        assertEquals("EVC", res.file.baselines.first().ecu)
        assertEquals(1_000L, res.file.baselines.first().firstSeenMs)
        assertTrue(res.newChanges.isEmpty())
        assertTrue(res.file.changes.isEmpty())
    }

    @Test
    fun unchangedRescanUpdatesLastSeenWithoutChangeEvent() {
        val first = FirmwareHistoryReconciler.reconcile(
            existing = FirmwareHistoryFile(),
            scanned = listOf(fwRec("EVC", version = "0304")),
            nowMs = 1_000L,
            odometerKm = 80000.0
        )
        val second = FirmwareHistoryReconciler.reconcile(
            existing = first.file,
            scanned = listOf(fwRec("EVC", version = "0304")),
            nowMs = 5_000L,
            odometerKm = 81000.0
        )

        assertTrue(second.newChanges.isEmpty())
        assertEquals(1_000L, second.file.baselines.first().firstSeenMs)
        assertEquals(5_000L, second.file.baselines.first().lastSeenMs)
    }

    @Test
    fun changedFirmwareEmitsEventAndUpdatesBaseline() {
        val first = FirmwareHistoryReconciler.reconcile(
            existing = FirmwareHistoryFile(),
            scanned = listOf(fwRec("LBC", soft = "0850", version = "0851")),
            nowMs = 1_000L,
            odometerKm = 80000.0
        )
        val second = FirmwareHistoryReconciler.reconcile(
            existing = first.file,
            scanned = listOf(fwRec("LBC", soft = "0854", version = "0855")),
            nowMs = 9_000L,
            odometerKm = 82500.0
        )

        assertEquals(1, second.newChanges.size)
        val ev = second.newChanges.first()
        assertEquals("LBC", ev.ecu)
        assertEquals("0850", ev.oldSoft)
        assertEquals("0854", ev.newSoft)
        assertEquals("0851", ev.oldVersion)
        assertEquals("0855", ev.newVersion)
        assertEquals(82500.0, ev.odometerKm)
        assertEquals("0854", second.file.baselines.first().soft)
    }

    @Test
    fun unreachableEcuPreservesExistingBaseline() {
        val first = FirmwareHistoryReconciler.reconcile(
            existing = FirmwareHistoryFile(),
            scanned = listOf(fwRec("BCB-OBC", version = "0100")),
            nowMs = 1_000L,
            odometerKm = 80000.0
        )
        val second = FirmwareHistoryReconciler.reconcile(
            existing = first.file,
            scanned = listOf(fwRec("BCB-OBC", version = "", reachable = false)),
            nowMs = 5_000L,
            odometerKm = 80500.0
        )

        assertTrue(second.newChanges.isEmpty())
        assertEquals(1, second.file.baselines.size)
        assertEquals("0100", second.file.baselines.first().version)
        assertEquals(1_000L, second.file.baselines.first().lastSeenMs)
    }
}
