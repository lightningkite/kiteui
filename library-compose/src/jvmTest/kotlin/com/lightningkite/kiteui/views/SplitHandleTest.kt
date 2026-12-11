package com.lightningkite.kiteui.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.direct.*
import kotlin.test.Test
import kotlin.test.assertEquals

/** A split handle takes 1px of layout, like a separator, but can be grabbed a few pixels either side of it. */
@OptIn(ExperimentalTestApi::class)
class SplitHandleTest {
    @Test fun bare() = check(wrapped = false)
    @Test fun inShownWhen() = check(wrapped = true)

    private fun check(wrapped: Boolean) = runKiteUiTest {
        var dragged = 0.0
        lateinit var left: NativeElement
        lateinit var right: NativeElement
        showKiteUi {
            row {
                gap = 0.px
                left = sizeConstraints(width = 100.px).button { text("L") }
                (if (wrapped) shownWhen { true } else this).splitHandle { onDrag = { dragged += it } }
                right = expanding.button { text("R") }
            }
        }
        val leftEnd = runOnUiThread { left.screenRectangle()!!.right }
        val rightStart = runOnUiThread { right.screenRectangle()!!.left }
        // Claude: offsets from the line's 1px slot, which starts at leftEnd; the grab area is 3px either side of it.
        val grabbed = listOf(-6f, -2.5f, -0.5f, 0.5f, 2.5f, 3.5f, 7f).associateWith { dx ->
            val x = leftEnd + dx
            dragged = 0.0
            onRoot().performMouseInput {
                val d = density
                moveTo(Offset(x.toFloat() * d, 20f * d)); press()
                for (i in 1..4) moveTo(Offset((x.toFloat() + i * 10) * d, 20f * d))
                release()
            }
            waitForIdle()
            dragged != 0.0
        }
        assertEquals(1.0, (rightStart - leftEnd).toDouble(), 0.01, "the handle takes 1px of layout")
        assertEquals(listOf(false, true, true, true, true, true, false), grabbed.values.toList(), "grabbed at $grabbed")
    }
}
