package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.afterTimeout
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.reactive.AppState
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.context.ReactiveContext
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactive
import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Reactive
import com.lightningkite.reactive.core.remember

/**
 * Semantic for a whole [table]: the spacing between its rows and inside its cells.
 * */
public data object TableSemantic : Semantic("table") {
    override fun default(theme: Theme): ThemeAndBack = theme.withoutBack(
        gap = theme.gap / 4,
        padding = theme.padding / 2,
    )
}

/**
 * Semantic for a [table]'s header row, rounded on its top corners
 * */
public data object TableHeaderSemantic : Semantic("table-header") {
    override fun default(theme: Theme): ThemeAndBack = theme[ImportantSemantic].theme.withBack(
        cornerRadii = CornerRadii.PerCorner(theme.fixedCornerRadius(), topLeft = true, topRight = true),
        font = theme.font.copy(allCaps = true, size = theme.font.size * 0.8),
    )
}

/**
 * Semantic for each row of a [table]
 * */
public data object TableRowSemantic : Semantic("table-row") {
    override fun default(theme: Theme): ThemeAndBack = theme[CardSemantic].theme.withBack(
        cornerRadii = CornerRadii.Fixed(0.px),
        cascading = false,
    )
}

/**
 * Semantic for each cell of a [table]
 * */
public data object TableCellSemantic : Semantic("table-cell")

/**
 * Semantic for the footer row of [tableWithSticky], rounded on its bottom corners
 * */
public data object TableFooterSemantic : Semantic("table-footer") {
    override fun default(theme: Theme): ThemeAndBack = theme[ImportantSemantic].theme.withBack(
        cornerRadii = CornerRadii.PerCorner(theme.fixedCornerRadius(), bottomLeft = true, bottomRight = true),
        font = theme.font.copy(allCaps = true, size = theme.font.size * 0.8),
    )
}

// PerCorner takes one fixed size, so the theme's radius is pinned to one, as FieldSemantic does.  A radius relative to
// the element's size has no fixed equivalent; the spacing stands in for it.
private fun Theme.fixedCornerRadius(): Dimension = when (val base = cornerRadii) {
    is CornerRadii.Fixed -> base.value
    is CornerRadii.PerCorner -> base.value
    is CornerRadii.AdaptiveToSpacing -> base.value.coerceAtMost(gap)
    is CornerRadii.RatioOfSpacing -> gap * base.value
    is CornerRadii.RatioOfSize -> gap
}

/**
 * One column of a [table].
 *
 * @param name The header text.  When the table is stacked on a narrow screen it also labels each cell; a column with an
 * empty name (a column of buttons, say) gets no label.
 * @param sizing How much of the row's width the column takes.
 * @param verticalAlign Where cell content sits vertically when the row is taller than it.
 * @param headerAlign Where the header and footer text sit horizontally.
 * @param header Rendered in the header cell instead of the plain [name], for controls like sorting or reordering.
 * @param footer Text under the column.  Only [tableWithSticky] shows footers.
 * @param render Renders one row's cell.
 * */
public class TableColumn<T>(
    public val name: ReactiveContext.() -> String,
    public val sizing: Sizing,
    public val verticalAlign: Align = Align.Center,
    public val headerAlign: Align = Align.Start,
    public val header: (ElementWriter.CanAddTheme.() -> Unit)? = null,
    public val footer: (ReactiveContext.() -> String)? = null,
    public val render: ElementWriter.CanAddTheme.(Reactive<T>) -> Unit,
) {
    /**
     * How wide a [TableColumn] is
     * */
    public sealed interface Sizing {
        /** A share of the width left after the [Fixed] columns, in proportion to the other weights. */
        public data class Weight(val weight: Float) : Sizing

        /** An exact width. */
        public data class Fixed(val width: Dimension) : Sizing
    }

    public companion object {
        /** A column showing the text [path] gives for each row, taking [weight] shares of the width. */
        public fun <T> text(name: ReactiveContext.() -> String, weight: Float = 1f, path: ReactiveContext.(T) -> String): TableColumn<T> =
            TableColumn(name = name, sizing = Sizing.Weight(weight), render = { row ->
                text {
                    // Text still wraps; a word longer than the cell, like an email address, is cut off instead of
                    // spilling into the next cell.
                    ellipsis = true
                    ::content { path(row()) }
                }
            })

        /** A column showing the text [path] gives for each row, [dimension] wide. */
        public fun <T> text(name: ReactiveContext.() -> String, dimension: Dimension, path: ReactiveContext.(T) -> String): TableColumn<T> =
            TableColumn(name = name, sizing = Sizing.Fixed(dimension), render = { row ->
                text {
                    ellipsis = true
                    ::content { path(row()) }
                }
            })

        /** A column whose cells [render] draws, taking [weight] shares of the width. */
        public fun <T> custom(name: ReactiveContext.() -> String, weight: Float = 1f, render: ElementWriter.CanAddTheme.(Reactive<T>) -> Unit): TableColumn<T> =
            TableColumn(name = name, sizing = Sizing.Weight(weight), render = render)

        /** A column whose cells [render] draws, [dimension] wide. */
        public fun <T> custom(name: ReactiveContext.() -> String, dimension: Dimension, render: ElementWriter.CanAddTheme.(Reactive<T>) -> Unit): TableColumn<T> =
            TableColumn(name = name, sizing = Sizing.Fixed(dimension), render = render)
    }
}

/**
 * Wraps each row of a table in an element of your choosing, such as a link or a button.  It receives the row's value
 * and returns the writer the row's cells go into.
 * */
public typealias TableRowContainer<T> = ElementWriter.CanAddTheme.(Reactive<T>) -> ElementWriter.CanAddTheme

/**
 * A [TableRowContainer] that makes the whole row a link to [destination].
 * */
public fun <T> linkTo(destination: (T) -> Page): TableRowContainer<T> = { row ->
    link {
        ::to label@{
            val value = row()
            return@label { destination(value) }
        }
    }
}

/**
 * A table of [data], one row per item and one cell per column.
 *
 * Narrower than [stackedBelow], the header is hidden and each row becomes a column of label/value pairs.
 * Every row is rendered; for long lists use [tableRecycler].
 *
 * @param rowTheme An extra theme for a row, such as [DangerSemantic] for an overdue one.
 * @param emptyText Shown in place of the rows when [data] is empty.
 * @param rowContainer Wraps each row; see [linkTo].
 * */
public fun <T> ElementWriter.CanAddTheme.table(
    data: Reactive<List<T>>,
    columns: Reactive<List<TableColumn<T>>>,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation = { ThemeDerivation.None },
    stackedBelow: Dimension = 40.rem,
    emptyText: ReactiveContext.() -> String = { "No items" },
    rowContainer: TableRowContainer<T> = { this },
) {
    themed(TableSemantic).col {
        shownWhen { AppState.windowInfo().width > stackedBelow }.themed(TableHeaderSemantic).headerRow(columns)
        shownWhen { data().isEmpty() }.emptyRow(emptyText)
        colOf(data) { row -> stackingRow(row, columns, rowTheme, stackedBelow, rowContainer) }
    }
}

/**
 * A table of [data] with a fixed set of [columns]; see the overload taking reactive columns.
 * */
public fun <T> ElementWriter.CanAddTheme.table(
    data: Reactive<List<T>>,
    vararg columns: TableColumn<T>,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation = { ThemeDerivation.None },
    stackedBelow: Dimension = 40.rem,
    emptyText: ReactiveContext.() -> String = { "No items" },
    rowContainer: TableRowContainer<T> = { this },
): Unit = table(data, Constant(columns.toList()), rowTheme, stackedBelow, emptyText, rowContainer)

/**
 * A [table] whose rows are recycled, for long lists.  It needs a bounded height, such as [expanding].
 *
 * When every column is [TableColumn.Sizing.Fixed] and together they are wider than the table, the table scrolls
 * sideways instead of squeezing them.
 *
 * @param id Identifies each item, so a row follows its item when the list changes.
 * @param onLastVisible Called with the index of the last row on screen whenever it changes; raise a query's limit here
 * to page in more rows.
 * */
public fun <T> ElementWriter.CanAddTheme.tableRecycler(
    data: Reactive<List<T>>,
    id: (T) -> Any?,
    columns: Reactive<List<TableColumn<T>>>,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation = { ThemeDerivation.None },
    stackedBelow: Dimension = 40.rem,
    emptyText: ReactiveContext.() -> String = { "No items" },
    rowContainer: TableRowContainer<T> = { this },
    onLastVisible: (index: Int) -> Unit = {},
) {
    themed(TableSemantic).scrollingHorizontally.frame {
        dynamicSizeConstraints {
            val fixedWidths = columns().map { (it.sizing as? TableColumn.Sizing.Fixed)?.width }
            val scrollsSideways = AppState.windowInfo().width > stackedBelow && fixedWidths.all { it != null }
            SizeConstraints(minWidth = if (scrollsSideways) fixedWidths.filterNotNull().fold(0.px) { a, b -> a + b } else null)
        }.col {
            shownWhen { AppState.windowInfo().width > stackedBelow }.themed(TableHeaderSemantic).headerRow(columns)
            shownWhen { data().isEmpty() }.emptyRow(emptyText)
            expanding.unpadded.recyclerView {
                children(data, id) { row -> stackingRow(row, columns, rowTheme, stackedBelow, rowContainer) }
                reactive { onLastVisible(lastIndex()) }
                // On web, ProgrammaticLayout drops invalidateLayout() calls made during a layout pass and for 1 ms
                // after it, so rows that arrive then are never laid out until a resize.  Re-setting data asks again.
                reactive {
                    data()
                    afterTimeout(50) { this@recyclerView.data = this@recyclerView.data }
                }
            }
        }
    }
}

/**
 * A [tableRecycler] with a fixed set of [columns]; see the overload taking reactive columns.
 * */
public fun <T> ElementWriter.CanAddTheme.tableRecycler(
    data: Reactive<List<T>>,
    id: (T) -> Any?,
    vararg columns: TableColumn<T>,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation = { ThemeDerivation.None },
    stackedBelow: Dimension = 40.rem,
    emptyText: ReactiveContext.() -> String = { "No items" },
    rowContainer: TableRowContainer<T> = { this },
    onLastVisible: (index: Int) -> Unit = {},
): Unit = tableRecycler(data, id, Constant(columns.toList()), rowTheme, stackedBelow, emptyText, rowContainer, onLastVisible)

/**
 * A table whose [stickyColumns] stay pinned at the start while the other [columns] scroll sideways.
 *
 * Rows are [rowHeight] tall so the two halves line up, and the table never stacks.  Shows a footer row if any column
 * has a [TableColumn.footer].
 * */
public fun <T> ElementWriter.CanAddTheme.tableWithSticky(
    data: Reactive<List<T>>,
    stickyColumns: Reactive<List<TableColumn<T>>>,
    columns: Reactive<List<TableColumn<T>>>,
    rowHeight: Dimension,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation = { ThemeDerivation.None },
    emptyText: ReactiveContext.() -> String = { "No items" },
    rowContainer: TableRowContainer<T> = { this },
) {
    themed(TableSemantic).row {
        gap = 0.px
        // Both halves must show the footer or neither, or their rows stop lining up.
        val hasFooter = remember { (stickyColumns() + columns()).any { it.footer != null } }

        fun ElementWriter.CanAddTheme.half(halfColumns: Reactive<List<TableColumn<T>>>, corners: ThemeDerivation) = col {
            themed(TableHeaderSemantic).themed(corners).headerRow(halfColumns)
            shownWhen { data().isEmpty() }.emptyRow(emptyText)
            colOf(data) { row ->
                sizeConstraints(height = rowHeight).themed(TableRowSemantic).dynamicThemed { rowTheme(row()) }
                    .unpadded.rowContainer(row).row {
                        gap = 0.px
                        reactive {
                            clearChildren()
                            for (column in halfColumns()) column.render(cell(column, stackedBelow = null), row)
                        }
                    }
            }
            shownWhen { hasFooter() }.themed(TableFooterSemantic).themed(corners).unpadded.row {
                gap = 0.px
                reactive {
                    clearChildren()
                    for (column in halfColumns()) {
                        cell(column, stackedBelow = null).text {
                            align = column.headerAlign
                            wraps = false
                            ellipsis = true
                            ::content { column.footer?.invoke(this) ?: "" }
                        }
                    }
                }
            }
        }

        half(stickyColumns, stickyHalfCorners)
        expanding.scrollingHorizontally.frame { atStart.half(columns, scrollingHalfCorners) }
    }
}

// tableWithSticky splits its header and footer in two, so each half keeps only the rounded corners on its outer side.
private val stickyHalfCorners: ThemeDerivation = ThemeDerivation { theme ->
    val radii = theme.cornerRadii
    theme.copy(
        id = "sticky",
        cornerRadii = if (radii is CornerRadii.PerCorner) radii.copy(topRight = false, bottomRight = false) else radii,
    ).withoutBack
}
private val scrollingHalfCorners: ThemeDerivation = ThemeDerivation { theme ->
    val radii = theme.cornerRadii
    theme.copy(
        id = "scrolling",
        cornerRadii = if (radii is CornerRadii.PerCorner) radii.copy(topLeft = false, bottomLeft = false) else radii,
    ).withoutBack
}

// Cells sit edge to edge, spaced only by their own padding, so a row of fixed columns is exactly as wide as the sum of
// their widths.  Stacked (narrower than [stackedBelow]), a cell spans the row instead, or its label would crowd out its
// value.
private fun ElementWriter.CanAddAlignment.cell(column: TableColumn<*>, stackedBelow: Dimension?): ElementWriter.CanAddTheme {
    val sized = when (val sizing = column.sizing) {
        is TableColumn.Sizing.Weight -> weight(sizing.weight)
        is TableColumn.Sizing.Fixed -> dynamicSizeConstraints {
            val stacked = stackedBelow != null && AppState.windowInfo().width <= stackedBelow
            SizeConstraints(width = if (stacked) null else sizing.width)
        }
    }
    return sized.themed(TableCellSemantic).unpadded.frame {}.align(Align.Stretch, column.verticalAlign).padded
}

private fun <T> ElementWriter.CanAddTheme.headerRow(columns: Reactive<List<TableColumn<T>>>) = unpadded.row {
    gap = 0.px
    reactive {
        clearChildren()
        for (column in columns()) {
            val header = column.header
            if (header != null) cell(column, stackedBelow = null).header()
            else cell(column, stackedBelow = null).text {
                align = column.headerAlign
                wraps = false
                ellipsis = true
                ::content { column.name(this) }
            }
        }
    }
}

private fun ElementWriter.CanAddTheme.emptyRow(emptyText: ReactiveContext.() -> String) = themed(TableRowSemantic).text {
    align = Align.Center
    ::content { emptyText() }
}

private fun <T> ElementWriter.CanAddTheme.stackingRow(
    row: Reactive<T>,
    columns: Reactive<List<TableColumn<T>>>,
    rowTheme: ReactiveContext.(T) -> ThemeDerivation,
    stackedBelow: Dimension,
    rowContainer: TableRowContainer<T>,
) = themed(TableRowSemantic).dynamicThemed { rowTheme(row()) }.unpadded.rowContainer(row).rowCollapsingToColumn(stackedBelow) {
    gap = 0.px
    reactive {
        clearChildren()
        for (column in columns()) {
            cell(column, stackedBelow).row {
                // rowCollapsingToColumn switches by CSS max-width, so this tests `<=` to switch with it.
                shownWhen { AppState.windowInfo().width <= stackedBelow && column.name(this).isNotEmpty() }
                    .sizeConstraints(width = 8.rem).subtext { ::content { column.name(this) } }
                column.render(expanding, row)
            }
        }
    }
}
