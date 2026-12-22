package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ThemeDerivation
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.RowOrCol
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.text
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

// On the web a column spaces its children with bottom margins, and the last visible child has none.
@OptIn(InternalKiteUi::class, OverrideOnly::class)
class ColumnGapTest {
    private val themeGap = ElementTestTheme.gap.value.toString()

    private val trees = ArrayList<ElementTreeHandle>()

    @AfterTest
    fun shutdown() = trees.forEach { it.shutdown() }

    private fun column(vararg names: String, change: RowOrCol.() -> Unit = {}): RowOrCol {
        lateinit var column: RowOrCol
        trees += elementTree {
            col {
                column = this
                for (name in names) text(name)
            }
            column.change()
        }
        return column
    }

    private fun assertMargins(column: RowOrCol, vararg expected: String) =
        assertEquals(expected.toList(), column.children.filter { it.shown }.map { it.native.style.marginBottom })

    @Test
    fun onlyTheLastChildHasNoGap() {
        assertMargins(column("a", "b", "c"), themeGap, themeGap, "0")
    }

    @Test
    fun addingMovesTheEndOfTheColumn() {
        val column = column("a", "b") { text("c") }
        assertMargins(column, themeGap, themeGap, "0")
    }

    @Test
    fun insertingBeforeTheEndAddsAGap() {
        val column = column("a", "b", "c")
        column.addChild(1, column("new").children.single())
        assertMargins(column, themeGap, themeGap, themeGap, "0")
    }

    @Test
    fun hidingAndShowingChildrenMovesTheEnd() {
        val column = column("a", "b", "c")
        column.children[2].shown = false
        assertMargins(column, themeGap, "0")
        column.children[1].shown = false
        assertMargins(column, "0")
        column.children[2].shown = true
        assertMargins(column, themeGap, "0")
        column.children[1].shown = true
        assertMargins(column, themeGap, themeGap, "0")
    }

    @Test
    fun removingAChild() {
        val column = column("a", "b", "c") {
            removeChild(1)
            text("d")
        }
        assertMargins(column, themeGap, themeGap, "0")
    }

    @Test
    fun removingTheLastChildMovesTheEnd() {
        val column = column("a", "b", "c")
        column.removeChild(2)
        assertMargins(column, themeGap, "0")
    }

    @Test
    fun addingAfterRemovingTheLastChild() {
        val column = column("a", "b", "c") {
            removeChild(2)
            text("d")
        }
        assertMargins(column, themeGap, themeGap, "0")
    }

    @Test
    fun aThemeWithAnotherGapReachesEveryChild() {
        val column = column("a", "b", "c") {
            themeChoice = ThemeDerivation { it.copy(id = "wide", gap = 5.rem).withBack }
        }
        val gap = 5.rem.value.toString()
        assertMargins(column, gap, gap, "0")
    }

    @Test
    fun refillingAClearedColumn() {
        val column = column("a", "b", "c") {
            clearChildren()
            text("d")
            text("e")
        }
        assertMargins(column, themeGap, "0")
    }

    @Test
    fun aNewGapReachesEveryChild() {
        val column = column("a", "b", "c") {
            gap = 3.rem
            text("d")
        }
        val gap = 3.rem.value.toString()
        assertMargins(column, gap, gap, gap, "0")
    }

    @Test
    fun changingOnlyTheGapReachesEveryChild() {
        val column = column("a", "b", "c")
        column.gap = 3.rem
        val gap = 3.rem.value.toString()
        assertMargins(column, gap, gap, "0")
    }

    private class Item(var shown: Boolean, val nested: State?)
    private class State(var gap: Int? = null, var themeGap: Int? = null, val items: ArrayList<Item> = ArrayList())

    private fun RowOrCol.applyGap(gap: Int?) { this.gap = gap?.rem }
    private fun RowOrCol.applyThemeGap(gap: Int?) {
        themeChoice = gap?.let { ThemeDerivation { theme -> theme.copy(id = "gap$gap", gap = gap.rem).withBack } } ?: ThemeDerivation.None
    }

    private fun RowOrCol.insert(index: Int, item: Item) {
        val column = this
        object : ViewWriter by column {
            override fun addChild(element: Element) = column.addChild(index, element)
        }.run {
            if (item.nested == null) text("item") else col { fill(item.nested) }
        }
        children[index].shown = item.shown
    }

    private fun RowOrCol.fill(state: State) {
        applyThemeGap(state.themeGap)
        applyGap(state.gap)
        state.items.forEachIndexed { index, item -> insert(index, item) }
    }

    private fun margins(column: RowOrCol): List<Any?> =
        column.children.map { listOf(it.native.style.marginBottom, (it as? RowOrCol)?.let(::margins)) }

    private fun Random.item(depth: Int): Item {
        val nested = if (depth > 0 && nextInt(3) == 0) State(items = List(nextInt(4)) { item(depth - 1) }.toCollection(ArrayList())) else null
        return Item(shown = nextInt(4) > 0, nested)
    }

    private fun Random.gap() = if (nextInt(3) == 0) null else nextInt(1, 6)

    /** Makes the same random change to [state] and [column], or to a column nested in them.  Returns what it did. */
    private fun Random.change(state: State, column: RowOrCol): String {
        val nested = state.items.indices.filter { state.items[it].nested != null }
        if (nested.isNotEmpty() && nextInt(3) == 0) {
            val index = nested.random(this)
            return "in $index: " + change(state.items[index].nested!!, column.children[index] as RowOrCol)
        }
        val kind = nextInt(100)
        return when {
            kind < 35 || state.items.isEmpty() -> {
                val index = nextInt(state.items.size + 1)
                val item = item(depth = 2)
                state.items.add(index, item)
                column.insert(index, item)
                "insert at $index, shown=${item.shown}"
            }
            kind < 55 -> {
                val index = state.items.indices.random(this)
                state.items.removeAt(index)
                column.removeChild(index)
                "remove $index"
            }
            kind < 85 -> {
                val index = state.items.indices.random(this)
                val item = state.items[index]
                item.shown = !item.shown
                column.children[index].shown = item.shown
                "$index shown=${item.shown}"
            }
            kind < 91 -> {
                state.gap = gap()
                column.applyGap(state.gap)
                "gap ${state.gap}"
            }
            kind < 97 -> {
                state.themeGap = gap()
                column.applyThemeGap(state.themeGap)
                "theme gap ${state.themeGap}"
            }
            else -> {
                state.items.clear()
                column.clearChildren()
                "clear"
            }
        }
    }

    // Margins are updated piece by piece, so compare them with those of a column built in its final state.
    @Test
    fun randomChangesLeaveTheMarginsOfAFreshColumn() {
        trees += elementTree {
            val scratch = col {}
            for (seed in 0 until 150) {
                val random = Random(seed)
                val state = State()
                val column = scratch.col {}
                val done = ArrayList<String>()
                repeat(40) {
                    done += random.change(state, column)
                    val fresh = scratch.col { fill(state) }
                    assertEquals(margins(fresh), margins(column), "Seed $seed, after:\n${done.joinToString("\n")}")
                    scratch.removeChild(fresh)
                }
                scratch.removeChild(column)
            }
        }
    }
}
