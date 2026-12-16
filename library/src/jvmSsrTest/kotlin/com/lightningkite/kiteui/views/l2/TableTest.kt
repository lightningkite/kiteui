@file:OptIn(ExperimentalKiteUi::class)

package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.models.Align
import com.lightningkite.kiteui.models.WindowStatistics
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.PageNavigator
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.navigation.pageNavigator
import com.lightningkite.kiteui.reactive.AppState
import com.lightningkite.kiteui.testing.uiTest
import com.lightningkite.kiteui.views.Element
import com.lightningkite.kiteui.views.ElementWithChildren
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.alignSelf
import com.lightningkite.kiteui.views.atTop
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Signal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TableTest {
    private data class Person(val name: String, val city: String, val age: Int)

    private val people = listOf(Person("Ann", "Provo", 31), Person("Bob", "Orem", 45))
    private val name = TableColumn.text<Person>({ "Name" }) { it.name }
    private val city = TableColumn.text<Person>({ "City" }, 10.rem) { it.city }
    private val age = TableColumn.text<Person>({ "Age" }, 4.rem) { it.age.toString() }

    private object PersonPage : Page {
        override fun ElementWriter.CanAddTheme.render() {}
    }

    @Test
    fun headerShowsColumnNamesAndRowsShowCells() = uiTest(content = {
        col {
            debugName = "page"
            table(Constant(people), name, city)
        }
    }) {
        val snapshot = snapshot("page")
        assertTrue(snapshot.indexOf("\"Name\"") < snapshot.indexOf("\"City\""), snapshot)
        assertTrue(snapshot.indexOf("\"City\"") < snapshot.indexOf("\"Ann\""), "the header comes before the rows: $snapshot")
        for (cell in listOf("Ann", "Provo", "Bob", "Orem")) assertTextVisible(cell, "page")
        assertFalse(snapshot.contains("No items"), snapshot)
    }

    @Test
    fun emptyDataShowsEmptyText() = uiTest(content = {
        col {
            debugName = "page"
            table(Constant(emptyList<Person>()), name, city, emptyText = { "Nobody yet" })
        }
    }) {
        assertTextVisible("Nobody yet", "page")
    }

    @Test
    fun windowedTableShowsHeaderAndEmptyText() = uiTest(content = {
        col {
            debugName = "page"
            sizeConstraints(height = 20.rem).tableWindowed(Constant(emptyList<Person>()), id = { it.name }, name, city, emptyText = { "Nobody yet" })
        }
    }) {
        assertTextVisible("Name", "page")
        assertTextVisible("Nobody yet", "page")
    }

    @Test
    fun customColumnRendersItsContent() = uiTest(content = {
        col {
            debugName = "page"
            table(
                Constant(people),
                name,
                TableColumn.custom({ "" }, 6.rem) { row ->
                    button {
                        text { ::content { "Greet ${row().name}" } }
                        onClick {}
                    }
                },
            )
        }
    }) {
        assertEquals("Button", findClickable("Greet Ann").single().type)
        assertTextVisible("Greet Bob", "page")
    }

    @Test
    fun headerReplacesTheName() = uiTest(content = {
        col {
            debugName = "page"
            table(
                Constant(people),
                TableColumn({ "Name" }, TableColumn.Sizing.Weight(1f), header = { button { text("Sort by name"); onClick {} } }) { row ->
                    text { ::content { row().name } }
                },
            )
        }
    }) {
        assertTextVisible("Sort by name", "page")
        assertFalse(snapshot("page").contains("\"Name\""), snapshot("page"))
    }

    @Test
    fun linkToMakesRowsLinks() = uiTest(content = {
        // A link renders its destination's URL, so it needs a navigator to ask.
        context.pageNavigator = PageNavigator { Routes(parsers = emptyList(), renderers = emptyMap()) }
        col {
            debugName = "page"
            table(Constant(people), name, city, rowContainer = linkTo { PersonPage })
        }
    }) {
        assertEquals("Link", findClickable("Ann").single().type)
        assertEquals("Link", findClickable("Orem").single().type)
    }

    @Test
    fun changingColumnsRerendersHeaderAndRows() {
        val columns = Signal(listOf(name, city))
        uiTest(content = {
            col {
                debugName = "page"
                table(Constant(people), columns)
            }
        }) {
            assertTextVisible("Provo", "page")
            columns.value = listOf(name, age)
            val snapshot = snapshot("page")
            assertTrue(snapshot.contains("\"Age\"") && snapshot.contains("\"31\""), snapshot)
            assertFalse(snapshot.contains("\"City\"") || snapshot.contains("\"Provo\""), snapshot)
        }
    }

    @Test
    fun narrowWindowStacksRowsWithLabels() {
        val wide = AppState._windowInfo.value
        AppState._windowInfo.value = WindowStatistics(400.px, 800.px, 1f)
        try {
            uiTest(content = {
                col {
                    debugName = "page"
                    table(Constant(people), name, TableColumn.custom({ "" }, 6.rem) { text("unlabeled") })
                }
            }) {
                val snapshot = snapshot("page")
                // No header row, but each row labels its named cells; the unnamed column gets no label.
                assertEquals(2, Regex("\"Name\"").findAll(snapshot).count(), snapshot)
                assertFalse(snapshot.contains("TextView = \"\u00a0\""), snapshot)
            }
        } finally {
            AppState._windowInfo.value = wide
        }
    }

    @Test
    fun stickyTableShowsBothHalvesAndFooters() = uiTest(content = {
        col {
            debugName = "page"
            tableWithSticky(
                Constant(people),
                stickyColumns = Constant(listOf(name)),
                columns = Constant(
                    listOf(
                        city,
                        TableColumn({ "Age" }, TableColumn.Sizing.Fixed(4.rem), footer = { text("Total 76") }) { row ->
                            text { ::content { row().age.toString() } }
                        },
                    )
                ),
                rowHeight = 3.rem,
            )
        }
    }) {
        for (text in listOf("Name", "City", "Age", "Ann", "Provo", "45", "Total 76")) assertTextVisible(text, "page")
        // The sticky Name column has no footer, so it shows an empty one (a no-break space in a snapshot) to line the halves up.
        assertTrue(snapshot("page").contains("TextView = \"\u00a0\""), snapshot("page"))
    }

    @Test
    fun slotContentIsCenteredUnlessItPlacesItself() {
        lateinit var plain: TextView
        lateinit var top: TextView
        uiTest(content = {
            table(
                Constant(people.take(1)),
                TableColumn.custom({ "Plain" }) { plain = text("plain") },
                TableColumn.custom({ "Top" }) { top = atTop.text("top") },
            )
        }) {
            // Real layout needs a browser (see the JS TableWindowedTest); here, what each cell's frame was asked for.
            assertEquals(Align.Center, plain.underlyingNativeElement.native.desiredVerticalGravity)
            assertEquals("center", plain.underlyingNativeElement.native.style.alignSelf)
            assertEquals(Align.Start, top.underlyingNativeElement.native.desiredVerticalGravity)
            assertEquals("start", top.underlyingNativeElement.native.style.alignSelf)
        }
    }

    @Test
    fun textAlignEndAlignsHeaderCellsAndFooter() {
        lateinit var page: RowOrCol
        uiTest(content = {
            page = col {
                table(Constant(people), TableColumn.text({ "Age" }, 4.rem, align = Align.End, footer = { "Total 76" }) { it.age.toString() })
            }
        }) {
            // The first of each: the header's "Age" comes before the hidden labels of the stacked layout.
            val texts = page.textViews()
            for (text in listOf("Age", "31", "45", "Total 76")) assertEquals(Align.End, texts.first { it.content == text }.align, text)
        }
    }

    @Test
    fun tableShowsFootersAndAnEmptyCellForAColumnWithout() = uiTest(content = {
        col {
            debugName = "page"
            table(Constant(people), name, TableColumn.text({ "Age" }, 4.rem, footer = { "Total 76" }) { it.age.toString() })
        }
    }) {
        val snapshot = snapshot("page")
        assertTrue(snapshot.indexOf("\"Bob\"") < snapshot.indexOf("\"Total 76\""), "the footer comes after the rows: $snapshot")
        // Name has no footer, so its footer cell is an empty text (a no-break space in a snapshot).
        assertTrue(snapshot.contains("TextView = \" \""), snapshot)
    }

    @Test
    fun windowedTableShowsFooters() = uiTest(content = {
        col {
            debugName = "page"
            sizeConstraints(height = 20.rem).tableWindowed(
                Constant(emptyList<Person>()),
                id = { it.name },
                name,
                TableColumn.text({ "Age" }, 4.rem, footer = { "Total 0" }) { it.age.toString() },
            )
        }
    }) {
        assertTextVisible("Total 0", "page")
    }

    @Test
    fun noFooterRowWhenNoColumnHasOne() = uiTest(content = {
        col {
            debugName = "page"
            table(Constant(people), name, city)
            sizeConstraints(height = 20.rem).tableWindowed(Constant(people), id = { it.name }, name, city)
        }
    }) {
        // A footer row would hold an empty text for each column; hidden, it is left out of the snapshot.
        assertFalse(snapshot("page").contains("TextView = \" \""), snapshot("page"))
    }

    @Test
    fun narrowWindowListsFootersBesideTheirNames() {
        val wide = AppState._windowInfo.value
        AppState._windowInfo.value = WindowStatistics(400.px, 800.px, 1f)
        try {
            uiTest(content = {
                col {
                    debugName = "page"
                    table(Constant(people), name, TableColumn.text({ "Age" }, 4.rem, footer = { "Total 76" }) { it.age.toString() })
                }
            }) {
                val snapshot = snapshot("page")
                // Each row labels Name and Age; the footer adds one more Age, and nothing for Name, which has no footer.
                assertEquals(2, Regex("\"Name\"").findAll(snapshot).count(), snapshot)
                assertEquals(3, Regex("\"Age\"").findAll(snapshot).count(), snapshot)
                assertTrue(snapshot.lastIndexOf("\"Age\"") < snapshot.indexOf("\"Total 76\""), snapshot)
                assertFalse(snapshot.contains("TextView = \" \""), snapshot)
            }
        } finally {
            AppState._windowInfo.value = wide
        }
    }

    private fun Element.textViews(): List<TextView> =
        listOfNotNull(this as? TextView) + (this as? ElementWithChildren)?.children.orEmpty().flatMap { it.textViews() }

    @Test
    fun stickyTableHidesFootersWhenNoColumnHasOne() = uiTest(content = {
        col {
            debugName = "page"
            tableWithSticky(Constant(people), Constant(listOf(name)), Constant(listOf(city)), rowHeight = 3.rem)
        }
    }) {
        // An empty footer reads as a no-break space in a snapshot; hidden, the footer row is left out.
        assertFalse(snapshot("page").contains("TextView = \"\u00a0\""), snapshot("page"))
    }
}
