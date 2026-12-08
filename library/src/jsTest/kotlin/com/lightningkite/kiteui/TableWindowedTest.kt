@file:OptIn(DelicateCoroutinesApi::class, ExperimentalKiteUi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.views.direct.RowOrCol
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.expanding
import com.lightningkite.kiteui.views.direct.sizeConstraints
import com.lightningkite.kiteui.views.l2.TableColumn
import com.lightningkite.kiteui.views.l2.tableWindowed
import com.lightningkite.reactive.core.Constant
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import org.w3c.dom.HTMLElement
import org.w3c.dom.asList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [tableWindowed] needs real layout, which the JVM SSR tests don't do. */
class TableWindowedTest {
    private val rows = (0 until 100).toList()

    private fun mount(width: Int, vararg columns: TableColumn<Int>, onLastVisible: (Int) -> Unit = {}): HTMLElement {
        lateinit var container: RowOrCol
        root(Theme(id = "unitTest")) {
            container = sizeConstraints(width = width.px, height = 300.px).col {
                // As documented, the table needs a bounded height: without `expanding` its list renders no rows.
                expanding.tableWindowed(Constant(rows), id = { it }, *columns, stackedBelow = 0.px, onLastVisible = onLastVisible)
            }
        }
        return container.native.element as HTMLElement
    }

    @Test
    fun rendersHeaderAndRowsAndReportsTheLastVisibleRow() = GlobalScope.promise {
        val lastVisible = ArrayList<Int>()
        val table = mount(400, TableColumn.text({ "Number" }) { "row $it" }, onLastVisible = { lastVisible += it })
        delay(500)
        val text = table.textContent ?: ""
        assertTrue("NUMBER" in text.uppercase() && "row 0" in text, text)
        assertTrue("row 99" !in text, "only the rows on screen are rendered: $text")
        val firstLast = lastVisible.lastOrNull()
        assertTrue(firstLast != null && firstLast in 1 until 99, "last visible: $lastVisible")

        val scroller = table.querySelector("[role=list]") as HTMLElement
        scroller.scrollTop = 2000.0
        delay(500)
        assertTrue(lastVisible.last() > firstLast, "scrolling down should report a later row: $lastVisible")
    }

    @Test
    fun fixedColumnsWiderThanTheTableScrollSideways() = GlobalScope.promise {
        val table = mount(
            300,
            TableColumn.text({ "A" }, 200.px) { "a$it" },
            TableColumn.text({ "B" }, 200.px) { "b$it" },
        )
        delay(500)
        val scroller = table.querySelector(".scroll-horizontal") as HTMLElement
        assertEquals(300, scroller.clientWidth)
        assertEquals(400, scroller.scrollWidth, "the content is as wide as the columns")
        val texts = table.querySelectorAll("p").asList().map { it as HTMLElement }
        val cell = texts.first { it.textContent == "b0" }
        assertTrue(cell.getBoundingClientRect().right > table.getBoundingClientRect().right, "the second column is off to the side, not squeezed")

        val header = texts.first { it.textContent == "B" }
        val headerLeft = header.getBoundingClientRect().left
        val cellLeft = cell.getBoundingClientRect().left
        scroller.scrollLeft = 100.0
        delay(100)
        assertEquals(100.0, headerLeft - header.getBoundingClientRect().left, "the header scrolls with the rows")
        assertEquals(100.0, cellLeft - cell.getBoundingClientRect().left, "the rows scroll")
    }

    @Test
    fun weightedColumnsFitTheTable() = GlobalScope.promise {
        val table = mount(
            300,
            TableColumn.text({ "A" }, 200.px) { "a$it" },
            TableColumn.text({ "B" }) { "b$it" },
        )
        delay(500)
        val scroller = table.querySelector(".scroll-horizontal") as HTMLElement
        assertEquals(scroller.clientWidth, scroller.scrollWidth)
    }
}
