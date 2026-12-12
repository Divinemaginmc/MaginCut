package com.magin.cut.ui.editor

/** Keep both panes useful when moving space to the tracks, without touching timeline zoom. */
internal fun timelinePaneHeight(available: Float, tracksFocused: Boolean): Float {
    val free = available.coerceAtLeast(0f)
    return if (tracksFocused) free * .59f else maxOf(minOf(216f, free * .48f), free * .40f)
}
