package com.magin.cut.ui.editor

import org.junit.Test

class WorkspaceLayoutTest {
    @Test
    fun trackFocusTakesMoreSpaceButKeepsThePreviewAvailable() {
        for (available in listOf(150f, 320f, 580f, 900f)) {
            val normal = timelinePaneHeight(available, tracksFocused = false)
            val focused = timelinePaneHeight(available, tracksFocused = true)
            check(normal > 0f && normal < focused)
            check(available - focused >= available * .40f)
        }
    }

    @Test
    fun insetsCannotProduceANegativePaneHeight() {
        check(timelinePaneHeight(0f, tracksFocused = false) == 0f)
        check(timelinePaneHeight(-150f, tracksFocused = true) == 0f)
    }
}
