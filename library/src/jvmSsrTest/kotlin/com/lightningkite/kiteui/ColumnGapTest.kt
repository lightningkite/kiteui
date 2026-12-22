package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ThemeDerivation
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.RowOrCol
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.text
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
}
