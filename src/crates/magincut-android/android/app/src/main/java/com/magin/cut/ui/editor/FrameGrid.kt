package com.magin.cut.ui.editor

import java.util.Locale

/** Rational project clock. A rounded frame boundary must not step to the same frame twice. */
internal class FrameGrid(numerator: Long, denominator: Long) {
    private val num = if (numerator in 1L..1_000_000L && denominator in 1L..1_000_000L) numerator else 30L
    private val tick = 1_000_000L * if (numerator in 1L..1_000_000L && denominator in 1L..1_000_000L) denominator else 1L

    fun indexAt(timeUs: Long): Long = (timeUs.coerceAtLeast(0L) * num + num / 2) / tick
    fun timeOf(index: Long): Long = (index.coerceAtLeast(0L) * tick + num / 2) / num
    fun lastFrame(durationUs: Long): Long = timeOf(indexAt((durationUs - 1L).coerceAtLeast(0L)))

    fun nearest(timeUs: Long, durationUs: Long): Long {
        val index = (timeUs.coerceIn(0L, durationUs.coerceAtLeast(0L)) * num + tick / 2L) / tick
        return timeOf(index).coerceAtMost(lastFrame(durationUs))
    }

    fun step(timeUs: Long, forward: Boolean, durationUs: Long): Long {
        val index = indexAt(timeUs)
        val target = if (forward) index + 1L else if (timeOf(index) < timeUs) index else index - 1L
        return timeOf(target).coerceAtMost(lastFrame(durationUs))
    }

    private fun frameInSecond(index: Long, second: Long): Long {
        val boundary = second * 1_000_000L
        val first = indexAt(boundary)
        return index - if (timeOf(first) < boundary) first + 1L else first
    }

    fun frameWithinSecond(timeUs: Long): Long {
        val index = indexAt(timeUs)
        return frameInSecond(index, timeOf(index) / 1_000_000L)
    }

    /** Elapsed minutes:seconds:frames. This is not SMPTE drop-frame timecode. */
    fun display(timeUs: Long): String {
        val index = indexAt(timeUs)
        val seconds = timeOf(index) / 1_000_000L
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 60L, seconds % 60L, frameInSecond(index, seconds))
    }
}

/** The engine cannot keep an edit shorter than 1/60 second. Match its split edge guard. */
private const val MIN_RETAINED_US = 16_667L

internal fun canSplitAt(startUs: Long, durationUs: Long, atUs: Long): Boolean =
    atUs - startUs >= MIN_RETAINED_US && startUs + durationUs - atUs >= MIN_RETAINED_US

/** A shortening edit only; null means it would do nothing or erase the entire clip. */
internal fun trimToFrame(startUs: Long, durationUs: Long, atUs: Long, head: Boolean): Long? {
    val end = startUs + durationUs
    return if (head) {
        (atUs - startUs).takeIf { it > 1L && end - atUs >= MIN_RETAINED_US }
    } else {
        (atUs - end).takeIf { it < -1L && atUs - startUs >= MIN_RETAINED_US }
    }
}
