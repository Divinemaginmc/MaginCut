package com.magin.cut.ui.editor

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

internal const val DefaultVideoExportFps = 30
internal val VideoExportFrameRates = listOf(24, 25, DefaultVideoExportFps, 50, 60)

/** Keep valid values, including 24 and 25, and agree with the renderer on the fallback. */
internal fun supportedExportFps(fps: Int): Int = if (fps in VideoExportFrameRates) fps else DefaultVideoExportFps

internal fun projectExportFps(numerator: Long, denominator: Long): Int {
    if (numerator <= 0 || denominator <= 0) return DefaultVideoExportFps
    val rate = numerator.toDouble() / denominator
    return VideoExportFrameRates.minBy { abs(it - rate) }
}

internal val BitrateStops = listOf(5, 10, 20, 50, 100)

/** The wider steps at the high end stay useful without making the low bitrates hard to select. */
internal fun mbpsToPosition(mbps: Int): Float {
    val v = mbps.coerceIn(BitrateStops.first(), BitrateStops.last()).toDouble()
    val i = BitrateStops.indexOfLast { it <= v }.coerceIn(0, BitrateStops.size - 2)
    val a = BitrateStops[i].toDouble()
    val b = BitrateStops[i + 1].toDouble()
    return (i + (ln(v) - ln(a)) / (ln(b) - ln(a))).toFloat()
}

internal fun positionToMbps(position: Float): Int {
    val p = position.coerceIn(0f, (BitrateStops.size - 1).toFloat())
    val i = p.toInt().coerceIn(0, BitrateStops.size - 2)
    val f = p - i
    return exp(ln(BitrateStops[i].toDouble()) + f * (ln(BitrateStops[i + 1].toDouble()) - ln(BitrateStops[i].toDouble()))).roundToInt()
}

/** Decimal megabytes at the chosen video bitrate plus the usual MP4 audio allowance. */
internal fun estimatedVideoMb(kbps: Int, durationUs: Long): Double =
    (kbps.coerceAtLeast(0) + 128.0) / 8_000.0 * (durationUs.coerceAtLeast(0L) / 1_000_000.0)
