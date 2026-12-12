package com.magin.cut.ui.editor

import org.junit.Test

class TimelineSnapTest {
    @Test
    fun aTrimCannotSnapPastItsLimit() {
        check(nearestSnapTime(1_003L, listOf(1_006L, 1_000L), 6L, 750L..1_003L) == 1_000L)
        check(nearestSnapTime(1_003L, listOf(1_006L, 980L), 6L, 750L..1_003L) == null)
    }

    @Test
    fun aDragChoosesTheNearestEdgeAndKeepsTheExactTime() {
        check(snappedClipStart(1_010_011L, 1_094_001L, listOf(1_010_009L, 2_104_013L), 9L) == 1_010_012L)
        check(snappedClipStart(999_999L, 10L, listOf(1_000_000L, 1_000_010L), 5L) == 1_000_000L)
        check(snappedClipStart(1_100L, 500L, listOf(1_120L, 1_610L), 9L) == null)
    }

    @Test
    fun snappingTheTailDoesNotMoveTheHeadBeforeZero() {
        check(snappedClipStart(4L, 1_000L, listOf(998L), 20L) == null)
        check(snappedClipStart(4L, 1_000L, listOf(1_000L), 20L) == 0L)
    }
}
