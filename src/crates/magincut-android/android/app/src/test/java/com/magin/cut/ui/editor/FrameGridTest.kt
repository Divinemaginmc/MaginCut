package com.magin.cut.ui.editor

import org.junit.Test

class FrameGridTest {
    @Test
    fun roundedThirtyFpsBoundariesStepInBothDirections() {
        val grid = FrameGrid(30, 1)
        val length = 2_000_000L
        check(grid.step(0L, true, length) == 33_333L)
        check(grid.step(33_333L, true, length) == 66_667L)
        check(grid.step(66_667L, false, length) == 33_333L)
        check(grid.step(33_333L, false, length) == 0L)
        check(grid.step(0L, false, length) == 0L)
        check(grid.step(53_000L, false, length) == 33_333L)
    }

    @Test
    fun stepsDoNotDriftAtFractionalRates() {
        val grid = FrameGrid(30_000, 1001)
        val length = 1_000_000_000L
        var at = 0L
        repeat(10_000) { frame ->
            at = grid.step(at, true, length)
            check(grid.indexAt(at) == frame + 1L)
        }
        check(at == 333_666_667L)
    }

    @Test
    fun steppingAndMarkersCannotLandAfterLastRenderableFrame() {
        val grid = FrameGrid(24, 1)
        check(grid.lastFrame(1_000_000L) == 958_333L)
        check(grid.step(958_333L, true, 1_000_000L) == 958_333L)
        check(grid.step(1_000_000L, false, 1_000_000L) == 958_333L)
        check(grid.step(21_000L, true, 32_000L) == 0L)
        check(grid.nearest(1_000_000L, 1_000_000L) == 958_333L)
        check(grid.nearest(43_200L, 1_000_000L) == 41_667L)
    }

    @Test
    fun trimsShortenTheRequestedEdgeAndRejectEmptyOrOutsideEdits() {
        check(trimToFrame(1_000_000L, 3_000_000L, 2_000_000L, head = true) == 1_000_000L)
        check(trimToFrame(1_000_000L, 3_000_000L, 2_000_000L, head = false) == -2_000_000L)
        check(trimToFrame(1_000_000L, 3_000_000L, 4_000_000L, head = false) == null)
        check(trimToFrame(1_000_000L, 3_000_000L, 3_999_999L, head = false) == null)
        check(trimToFrame(1_000_000L, 3_000_000L, 3_990_000L, head = true) == null)
        check(trimToFrame(1_000_000L, 3_000_000L, 900_000L, head = false) == null)
        check(canSplitAt(1_000_000L, 3_000_000L, 2_000_000L))
        check(!canSplitAt(1_000_000L, 3_000_000L, 1_000_001L))
        check(!canSplitAt(1_000_000L, 3_000_000L, 4_000_000L))
    }

    @Test
    fun timecodeUsesTheProjectRateAndTheFirstFrameIsZero() {
        check(FrameGrid(24, 1).display(958_333L) == "00:00:23")
        check(FrameGrid(30, 1).display(958_333L) == "00:00:28")
        check(FrameGrid(60, 1).display(1_000_000L) == "00:01:00")
        check(FrameGrid(0, 0).display(33_333L) == "00:00:01")
        val fractional = FrameGrid(30_000, 1001)
        check(fractional.display(1_000_000L) == "00:00:29")
        check(fractional.display(1_001_000L) == "00:01:00")
        check(fractional.frameWithinSecond(1_034_367L) == 1L)
    }
}
