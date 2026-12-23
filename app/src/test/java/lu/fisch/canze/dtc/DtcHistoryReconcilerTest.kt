package lu.fisch.canze.dtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcHistoryReconcilerTest {

    private fun sampleRec(
        ecu: String = "BCB-OBC",
        code: String = "DTC33E2",
        rawId: String = "33E292",
        flags: String = "active",
        desc: String = "Charger error",
        carKm: Int? = null,
        carOcc: Int? = null
    ) = ScannedDtcRecord(
        ecu = ecu,
        code = code,
        rawId = rawId,
        flags = flags,
        rawDescription = desc,
        carMileageKm = carKm,
        carOccurrenceCount = carOcc
    )

    @Test
    fun fullScanDetectsNewCodeAndStoresCarMemory() {
        val rec = sampleRec(carKm = 82450, carOcc = 3)
        val res = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec), nowMs = 1_000L, odometerKm = 82500.0)

        assertEquals(1, res.entries.size)
        val entry = res.entries.first()
        assertEquals(DtcLifecycleStatus.ACTIVE, entry.status)
        assertEquals(1, entry.timesDetected)
        assertEquals(82450, entry.carMileageKm)
        assertEquals(3, entry.carOccurrenceCount)
        assertEquals(82500.0, entry.firstOdometerKm)
        assertEquals(1, res.emittedEvents.size)
        assertEquals(DtcEventType.DETECTED, res.emittedEvents.first().event.type)
    }

    @Test
    fun repeatedScanWhileActiveDoesNotEmitDuplicateEvent() {
        val rec = sampleRec()
        val first = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec), nowMs = 1_000L, odometerKm = 80000.0)
        val second = DtcHistoryReconciler.reconcileFullScan(first.entries, listOf(rec), nowMs = 5_000L, odometerKm = 80100.0)

        assertEquals(0, second.emittedEvents.size)
        val entry = second.entries.first()
        assertEquals(1_000L, entry.firstSeenMs)
        assertEquals(5_000L, entry.lastSeenMs)
        assertEquals(80000.0, entry.firstOdometerKm)
        assertEquals(80100.0, entry.lastOdometerKm)
        assertEquals(1, entry.timesDetected)
    }

    @Test
    fun clearAndVerifyMarksAbsentAsClearedAndRemainingAsPersisted() {
        val rec1 = sampleRec(rawId = "33E292", code = "DTC33E2")
        val rec2 = sampleRec(rawId = "33F111", code = "DTC33F1")
        val scan = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec1, rec2), nowMs = 1_000L, odometerKm = 80000.0)

        val cleared = DtcHistoryReconciler.reconcileEcuClear(
            existing = scan.entries,
            ecu = "BCB-OBC",
            remainingAfterClear = listOf(rec2),
            nowMs = 2_000L,
            odometerKm = 80010.0,
            userNote = "After AC charger error"
        )

        val e1 = cleared.entries.first { it.rawId == "33E292" }
        val e2 = cleared.entries.first { it.rawId == "33F111" }

        assertEquals(DtcLifecycleStatus.CLEARED, e1.status)
        assertEquals(1, e1.timesCleared)
        assertEquals(2_000L, e1.lastClearedMs)
        assertEquals("After AC charger error", e1.userNote)
        assertFalse(e1.persistedAfterLastClear)

        assertEquals(DtcLifecycleStatus.ACTIVE, e2.status)
        assertTrue(e2.persistedAfterLastClear)
        assertEquals(0, e2.timesCleared)

        assertEquals(2, cleared.emittedEvents.size)
        assertTrue(cleared.emittedEvents.any { it.event.type == DtcEventType.CLEARED })
        assertTrue(cleared.emittedEvents.any { it.event.type == DtcEventType.PERSISTED_AFTER_CLEAR })
    }

    @Test
    fun reappearingClearedCodeFlagsRecurringWithPreviousClearData() {
        val rec = sampleRec()
        val scan1 = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec), nowMs = 1_000L, odometerKm = 80000.0)
        val clear1 = DtcHistoryReconciler.reconcileEcuClear(scan1.entries, "BCB-OBC", emptyList(), nowMs = 2_000L, odometerKm = 80010.0)
        val scan2 = DtcHistoryReconciler.reconcileFullScan(clear1.entries, listOf(rec), nowMs = 10_000L, odometerKm = 80350.0)

        val entry = scan2.entries.first()
        assertEquals(DtcLifecycleStatus.ACTIVE, entry.status)
        assertTrue(entry.isRecurring)
        assertEquals(2, entry.timesDetected)
        assertEquals(2_000L, entry.previousClearedMs)
        assertEquals(80010.0, entry.previousClearedOdometerKm)
        assertEquals(1, scan2.emittedEvents.size)
        assertEquals(DtcEventType.REAPPEARED, scan2.emittedEvents.first().event.type)
    }

    @Test
    fun missingCodeOnFullScanMarksResolvedByCar() {
        val rec = sampleRec()
        val scan1 = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec), nowMs = 1_000L, odometerKm = 80000.0)
        val scan2 = DtcHistoryReconciler.reconcileFullScan(scan1.entries, emptyList(), nowMs = 5_000L, odometerKm = 80200.0)

        val entry = scan2.entries.first()
        assertEquals(DtcLifecycleStatus.RESOLVED, entry.status)
        assertEquals(1, scan2.emittedEvents.size)
        assertEquals(DtcEventType.RESOLVED_BY_CAR, scan2.emittedEvents.first().event.type)
    }

    @Test
    fun updateNoteAndDeleteEntryWorkCorrectly() {
        val rec = sampleRec()
        val scan = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec), nowMs = 1_000L, odometerKm = 80000.0)
        val key = scan.entries.first().key

        val noted = DtcHistoryReconciler.updateNote(scan.entries, key, "  Checked 12V battery  ")
        assertEquals("Checked 12V battery", noted.first().userNote)

        val clearedNote = DtcHistoryReconciler.updateNote(noted, key, "   ")
        assertNull(clearedNote.first().userNote)

        val deleted = DtcHistoryReconciler.deleteEntry(noted, key)
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun reportFormatterIncludesActiveRecurringAndClearedSections() {
        val rec = sampleRec(carKm = 80000, carOcc = 2)
        val clearedRec = sampleRec(ecu = "DCM", code = "AE01", rawId = "AE0155", desc = "Not configured")
        val s1 = DtcHistoryReconciler.reconcileFullScan(emptyList(), listOf(rec, clearedRec), nowMs = 1_700_000_000_000L, odometerKm = 80000.0)
        val c1 = DtcHistoryReconciler.reconcileEcuClear(s1.entries, "DCM", emptyList(), nowMs = 1_700_000_060_000L, odometerKm = 80010.0, userNote = "Done")
        val repo = DtcGuideRepository(emptyList())

        val report = DtcReportFormatter.formatReport(
            activeEntries = c1.entries.filter { it.status == DtcLifecycleStatus.ACTIVE },
            historyEntries = c1.entries,
            dtcRepo = repo,
            odometerKm = 80010.0,
            generatedAtMs = 1_700_000_120_000L,
            isCzech = true
        )

        assertNotNull(report)
        assertTrue(report.contains("DTC33E2"))
        assertTrue(report.contains("AE01"))
        assertTrue(report.contains("SMAZÁNO"))
        assertTrue(report.contains("Done"))
    }

    @Test
    fun unreachableEcuIsNotMarkedResolvedByCar() {
        val evcRec = sampleRec(ecu = "EVC", code = "DTC0100", rawId = "010011")
        val bcbRec = sampleRec(ecu = "BCB-OBC", code = "DTC33E2", rawId = "33E292")
        val initial = DtcHistoryReconciler.reconcileFullScan(
            emptyList(), listOf(evcRec, bcbRec), nowMs = 1_000L, odometerKm = 80000.0
        )

        // Only EVC was successfully scanned; BCB-OBC failed/timed out
        val rescan = DtcHistoryReconciler.reconcileFullScan(
            existing = initial.entries,
            scanned = emptyList(),
            nowMs = 2_000L,
            odometerKm = 80050.0,
            scannedEcus = setOf("EVC")
        )

        val evcEntry = rescan.entries.first { it.ecu == "EVC" }
        val bcbEntry = rescan.entries.first { it.ecu == "BCB-OBC" }
        assertEquals(DtcLifecycleStatus.RESOLVED, evcEntry.status)
        assertEquals(DtcLifecycleStatus.ACTIVE, bcbEntry.status)
        assertEquals(1, rescan.emittedEvents.size)
        assertEquals("EVC", rescan.emittedEvents.first().entry.ecu)
        assertEquals(DtcEventType.RESOLVED_BY_CAR, rescan.emittedEvents.first().event.type)
    }

    @Test
    fun extendedDataParsersValidateRecordIdAndRanges() {
        // 5906 <rawId 6> <status 2> <recId 2> <mileage 6>
        // 0x014212 = 82450 km
        assertEquals(82450, EcuScanner.parseExtendedMileage("590633e2922f80014212", "80"))
        assertEquals(82450, EcuScanner.parseExtendedMileage("590633E2922F87014212", "87"))
        // Mismatched record ID must return null
        assertNull(EcuScanner.parseExtendedMileage("590633e2922f81014212", "80"))
        // Too short or wrong header
        assertNull(EcuScanner.parseExtendedMileage("590633e2922f800142", "80"))
        assertNull(EcuScanner.parseExtendedMileage("7f1931", "80"))
        // Out of range (0 or > 999999)
        assertNull(EcuScanner.parseExtendedMileage("590633e2922f80000000", "80"))
        assertNull(EcuScanner.parseExtendedMileage("590633e2922f80ffffff", "80"))

        // 1-byte records (aging/occurrence)
        assertEquals(5, EcuScanner.parseExtendedByte("590633e2922f8205", "82"))
        assertEquals(0, EcuScanner.parseExtendedByte("590633e2922f8100", "81"))
        assertNull(EcuScanner.parseExtendedByte("590633e2922f8105", "82"))
        assertNull(EcuScanner.parseExtendedByte("590633e2922f82ff", "82"))
        assertNull(EcuScanner.parseExtendedByte("590633e2922f82", "82"))
    }
}
