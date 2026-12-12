package com.magin.cut.ui.editor

import kotlin.math.abs

/** Only offer a snap that can actually be made, including when a trim reaches its limits. */
internal fun nearestSnapTime(
    time: Long,
    targets: List<Long>,
    thresholdUs: Long,
    allowed: LongRange = 0L..Long.MAX_VALUE,
): Long? {
    var closest: Long? = null
    var distance = thresholdUs
    for (target in targets) {
        if (target !in allowed) continue
        val delta = abs(target - time)
        if (delta < distance || (closest == null && delta == distance)) {
            closest = target
            distance = delta
        }
    }
    return closest
}

/** Try both edges and preserve the exact snapped timestamp instead of rounding through pixels. */
internal fun snappedClipStart(start: Long, length: Long, targets: List<Long>, thresholdUs: Long): Long? {
    val head = nearestSnapTime(start, targets, thresholdUs)
    val tail = nearestSnapTime(start + length, targets, thresholdUs, length..Long.MAX_VALUE)?.minus(length)
    return when {
        head == null -> tail
        tail == null || abs(head - start) <= abs(tail - start) -> head
        else -> tail
    }
}
