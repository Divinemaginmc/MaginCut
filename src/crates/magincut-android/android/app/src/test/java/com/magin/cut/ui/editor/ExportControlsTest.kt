package com.magin.cut.ui.editor

import kotlin.math.abs
import org.junit.Test

class ExportControlsTest {
    @Test
    fun preservesEverySupportedFrameRateAndFallsBackOnlyForUnknownRates() {
        for (rate in listOf(24, 25, 30, 50, 60)) check(supportedExportFps(rate) == rate)
        check(supportedExportFps(0) == 30)
        check(supportedExportFps(120) == 30)
    }

    @Test
    fun defaultsToTheClosestSupportedRateForFractionalProjects() {
        check(projectExportFps(24_000, 1_001) == 24)
        check(projectExportFps(25, 1) == 25)
        check(projectExportFps(30_000, 1_001) == 30)
        check(projectExportFps(60_000, 1_001) == 60)
        check(projectExportFps(25, 0) == 30)
    }

    @Test
    fun bitrateSliderRoundTripsAndClampsToItsRange() {
        for (mbps in 5..100) check(positionToMbps(mbpsToPosition(mbps)) == mbps)
        check(positionToMbps(-1f) == 5)
        check(positionToMbps(5f) == 100)
        check(mbpsToPosition(0) == 0f)
        check(mbpsToPosition(120) == BitrateStops.lastIndex.toFloat())
    }

    @Test
    fun fileEstimateIncludesAnAudioAllowanceAndUsesDecimalMegabytes() {
        check(abs(estimatedVideoMb(8_000, 10_000_000L) - 10.16) < 1e-9)
        check(estimatedVideoMb(8_000, 0L) == 0.0)
    }
}
