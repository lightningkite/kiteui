@file:OptIn(DelicateCoroutinesApi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Size
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.Recycler2
import com.lightningkite.kiteui.views.l2.children
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Signal
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which layout requests a [ProgrammaticLayout] acts on right after it has laid out. */
class ProgrammaticLayoutInvalidationTest {

    /** Lists sometimes stayed blank because their rows arrived in the moment after a layout. */
    @Test
    fun dataSetJustAfterLayoutIsShown() = GlobalScope.promise {
        val rows = Signal(listOf(0))
        lateinit var recycler: Recycler2
        root(Theme(id = "unitTest")) {
            col {
                sizeConstraints(width = 200.px, height = 200.px).recyclerView {
                    recycler = this
                    children(rows, id = { it }) { item -> text { ::content { "row ${item()}" } } }
                }
            }
        }
        delay(500)
        // Claude: runs inside the layout that shows row 1, so the timeout is the first task after that layout.
        val stopListening = recycler.lastIndex.addListener { window.setTimeout({ rows.value = listOf(0, 1, 2) }, 0) }
        rows.value = listOf(0, 1)
        delay(500)
        stopListening()
        assertEquals(2, recycler.lastIndex.state.getOrNull())
    }

    @Test
    fun changesMadeByLayoutDoNotStartAnother() = GlobalScope.promise {
        var layouts = 0
        lateinit var child: TextView
        root(Theme(id = "unitTest")) {
            col {
                sizeConstraints(width = 200.px, height = 200.px).programmatic {
                    text { child = this }
                    delegate = object : ProgrammaticLayoutDelegate {
                        override fun measure(layout: ProgrammaticLayout, inProgress: ProgrammingLayoutInProgress, within: Size): Size = within
                        override fun layout(layout: ProgrammaticLayout, inProgress: ProgrammingLayoutInProgress, within: Size) {
                            layouts++
                            child.content = "layout $layouts"
                        }
                    }
                }
            }
        }
        delay(500)
        layouts = 0
        child.content = "changed from outside"
        delay(500)
        assertEquals(1, layouts)
    }
}
