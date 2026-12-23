package lu.fisch.canze.ui.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.abs

internal const val LOOPING_PAGER_CYCLES = 1000

/** Returns the total virtual page count for a continuous looping pager with [tabCount] tabs. */
internal fun loopingPageCount(tabCount: Int): Int {
    if (tabCount <= 1) return tabCount.coerceAtLeast(0)
    return tabCount * LOOPING_PAGER_CYCLES
}

/** Maps a virtual pager index back to the real tab index in `[0, tabCount)`. */
internal fun loopingActualTab(virtualPage: Int, tabCount: Int): Int {
    if (tabCount <= 0) return 0
    return ((virtualPage % tabCount) + tabCount) % tabCount
}

/** Computes an initial virtual page near the middle of the pager range aligned to [initialTab]. */
internal fun loopingInitialPage(initialTab: Int, tabCount: Int): Int {
    if (tabCount <= 1) return 0
    val normalized = loopingActualTab(initialTab, tabCount)
    val midCycle = (LOOPING_PAGER_CYCLES / 2) * tabCount
    return midCycle + normalized
}

/**
 * Finds the nearest virtual page index representing [targetTab] relative to [currentVirtualPage],
 * scrolling along the shortest circular path (e.g. last tab -> first tab moves forward by 1).
 */
internal fun loopingNearestTargetPage(
    currentVirtualPage: Int,
    targetTab: Int,
    tabCount: Int
): Int {
    if (tabCount <= 1) return 0
    val currentTab = loopingActualTab(currentVirtualPage, tabCount)
    val target = loopingActualTab(targetTab, tabCount)
    var delta = target - currentTab
    val half = tabCount / 2
    if (delta > half) {
        delta -= tabCount
    } else if (delta < -half) {
        delta += tabCount
    }
    return (currentVirtualPage + delta).coerceIn(0, loopingPageCount(tabCount) - 1)
}

@Composable
internal fun rememberLoopingPagerState(
    initialTab: Int,
    tabCount: Int
): PagerState = rememberPagerState(
    initialPage = loopingInitialPage(initialTab, tabCount),
    pageCount = { loopingPageCount(tabCount) }
)

/**
 * Keeps [pagerState] synchronized with [selectedTab] without competing scroll coroutines
 * and snaps back if an interrupted gesture/animation ever leaves the pager mid-page.
 */
@Composable
internal fun SyncLoopingPager(
    pagerState: PagerState,
    selectedTab: Int,
    tabCount: Int,
    onPageSettled: (Int) -> Unit
) {
    LaunchedEffect(selectedTab) {
        val settledTab = loopingActualTab(pagerState.settledPage, tabCount)
        if (settledTab != selectedTab || abs(pagerState.currentPageOffsetFraction) > 0.01f) {
            pagerState.animateScrollToPage(
                loopingNearestTargetPage(pagerState.settledPage, selectedTab, tabCount)
            )
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        val settledTab = loopingActualTab(pagerState.settledPage, tabCount)
        if (settledTab != selectedTab) {
            onPageSettled(settledTab)
        }
    }
    LaunchedEffect(pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) > 0.01f) {
            pagerState.scrollToPage(pagerState.currentPage)
        }
    }
}
