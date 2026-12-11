package com.lightningkite.kiteui.views

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import com.lightningkite.kiteui.KiteUiActivity
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.PageNavigator
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.views.direct.button
import com.lightningkite.kiteui.views.direct.row
import com.lightningkite.kiteui.views.direct.sizeConstraints
import com.lightningkite.kiteui.views.direct.splitHandle
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.reactive.context.ReactiveContext
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/** A split handle takes 1dp of layout, like a separator, but can be grabbed a few dp either side of it. */
@RunWith(RobolectricTestRunner::class)
class SplitHandleTest {

    class TestActivity : KiteUiActivity() {
        override val mainNavigator: PageNavigator = PageNavigator { Routes(listOf(), mapOf(), Page.Empty) }
        override val theme: ReactiveContext.() -> Theme = { Theme(id = "unitTest") }
        var dragged = 0.0
        lateinit var left: Element
        lateinit var right: Element

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            with(viewWriter) {
                row {
                    gap = 0.px
                    left = sizeConstraints(width = 100.px).button { text("L") }
                    splitHandle { onDrag = { dragged += it } }
                    right = expanding.button { text("R") }
                }
            }
        }
    }

    @Test
    fun takesOneDpAndIsGrabbedEitherSide() {
        Robolectric.buildActivity(TestActivity::class.java).use { controller ->
            controller.setup()
            val activity = controller.get()
            val density = activity.resources.displayMetrics.density
            val leftView = activity.left.underlyingNativeElement.native
            val rightView = activity.right.underlyingNativeElement.native
            val leftEnd = IntArray(2).also(leftView::getLocationOnScreen)[0] + leftView.width
            val rightStart = IntArray(2).also(rightView::getLocationOnScreen)[0]
            val y = IntArray(2).also(leftView::getLocationOnScreen)[1] + leftView.height / 2f

            // Claude: offsets in dp from the line's 1dp slot, which starts at leftEnd; the grab area is 3dp either side of it.
            val grabbed = listOf(-6f, -2.5f, -0.5f, 0.5f, 2.5f, 3.5f, 7f).associateWith { dx ->
                activity.dragged = 0.0
                val x = leftEnd + dx * density
                val down = SystemClock.uptimeMillis()
                activity.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0))
                for (i in 1..4) activity.dispatchTouchEvent(MotionEvent.obtain(down, down + i, MotionEvent.ACTION_MOVE, x + i * 10 * density, y, 0))
                activity.dispatchTouchEvent(MotionEvent.obtain(down, down + 5, MotionEvent.ACTION_UP, x + 40 * density, y, 0))
                activity.dragged != 0.0
            }
            assertEquals(1f, (rightStart - leftEnd) / density, 0.5f, "the handle takes 1dp of layout")
            assertEquals(listOf(false, true, true, true, true, true, false), grabbed.values.toList(), "grabbed at $grabbed")
        }
    }
}
