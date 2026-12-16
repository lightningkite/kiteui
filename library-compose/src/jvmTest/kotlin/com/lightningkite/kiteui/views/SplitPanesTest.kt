@file:OptIn(ExperimentalKiteUi::class)

package com.lightningkite.kiteui.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.core.Signal
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SplitPanesTest {
    // KiteUI animates a change of weight, which would leave the panes trailing the pointer.
    @Test
    fun panesFollowThePointerAtOnce() = runKiteUiTest {
        val share = Signal(0.5)
        showKiteUi { splitPanes(share, first = { col { text("Left") } }, second = { col { text("Right") } }) }
        val before = onNodeWithText("Right").getBoundsInRoot().left
        val handle = onNodeWithContentDescription("Resize")
        mainClock.autoAdvance = false
        handle.performMouseInput { moveTo(center); press(); moveBy(Offset(-100f * density, 0f)) }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        val next = onNodeWithText("Right").getBoundsInRoot().left
        handle.performMouseInput { release() }
        mainClock.advanceTimeBy(2_000)
        val settled = onNodeWithText("Right").getBoundsInRoot().left
        mainClock.autoAdvance = true
        assertEquals(before.value - 100f, settled.value, 1f, "the pane moved as far as the pointer")
        assertEquals(settled.value, next.value, 1f, "the pane is where it ends up a frame after the drag")
        assert(share.value < 0.5) { "dragging left shrinks the first pane, but its share is ${share.value}" }
    }

    @Test
    fun keepsTheShareInRange() = runKiteUiTest {
        val share = Signal(0.5)
        showKiteUi { splitPanes(share, range = 0.3..0.7, first = { col { text("Left") } }, second = { col { text("Right") } }) }
        val handle = onNodeWithContentDescription("Resize")
        handle.performMouseInput { moveTo(center); press(); moveBy(Offset(-2000f * density, 0f)); release() }
        waitForIdle()
        assertEquals(0.3, share.value, 0.0001)
    }
}
