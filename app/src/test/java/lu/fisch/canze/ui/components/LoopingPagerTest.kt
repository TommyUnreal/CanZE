package lu.fisch.canze.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class LoopingPagerTest {

    @Test
    fun loopingActualTab_wrapsPositiveAndNegativeIndices() {
        assertEquals(0, loopingActualTab(0, 5))
        assertEquals(4, loopingActualTab(4, 5))
        assertEquals(0, loopingActualTab(5, 5))
        assertEquals(4, loopingActualTab(-1, 5))
        assertEquals(2, loopingActualTab(12, 5))
        assertEquals(0, loopingActualTab(0, 0))
    }

    @Test
    fun loopingInitialPage_startsCenteredAndAlignedToTab() {
        for (tabCount in listOf(4, 5, 6)) {
            for (tab in 0 until tabCount) {
                val initial = loopingInitialPage(tab, tabCount)
                assertEquals(tab, loopingActualTab(initial, tabCount))
                assertEquals((LOOPING_PAGER_CYCLES / 2) * tabCount + tab, initial)
            }
        }
    }

    @Test
    fun loopingNearestTargetPage_wrapsAcrossEdgesViaShortestPath() {
        // 5 tabs: from last (4) to first (0) should move +1
        val startFiveLast = loopingInitialPage(4, 5)
        assertEquals(startFiveLast + 1, loopingNearestTargetPage(startFiveLast, 0, 5))

        // 5 tabs: from first (0) to last (4) should move -1
        val startFiveFirst = loopingInitialPage(0, 5)
        assertEquals(startFiveFirst - 1, loopingNearestTargetPage(startFiveFirst, 4, 5))

        // 6 tabs: from 5 to 0 should move +1, from 0 to 5 should move -1
        val startSixLast = loopingInitialPage(5, 6)
        assertEquals(startSixLast + 1, loopingNearestTargetPage(startSixLast, 0, 6))
        val startSixFirst = loopingInitialPage(0, 6)
        assertEquals(startSixFirst - 1, loopingNearestTargetPage(startSixFirst, 5, 6))

        // 4 tabs: normal adjacent step
        val startFourOne = loopingInitialPage(1, 4)
        assertEquals(startFourOne + 1, loopingNearestTargetPage(startFourOne, 2, 4))
        assertEquals(startFourOne - 1, loopingNearestTargetPage(startFourOne, 0, 4))
    }

    @Test
    fun loopingPager_handlesSingleOrEmptyTabCount() {
        assertEquals(0, loopingPageCount(0))
        assertEquals(1, loopingPageCount(1))
        assertEquals(0, loopingInitialPage(0, 1))
        assertEquals(0, loopingNearestTargetPage(0, 0, 1))
    }
}
