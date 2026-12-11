package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.models.dp
import com.lightningkite.kiteui.models.viewUnits
import com.lightningkite.kiteui.views.Element
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.NativeElement
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.MutableReactiveValue

/**
 * Writes a row of two panes split by weight, with a [splitHandle] between them that resizes them.
 *
 * [share] is the first pane's share of the panes' width, kept within [range] as the handle is dragged; the second
 * pane gets the rest. Pass a `PersistentProperty` to keep the split between visits, or a `Signal` to start from a
 * ratio. [first] and [second] each write one element, which gets its pane's weight.
 *
 * ```kotlin
 * splitPanes(share = Signal(0.3), first = { navigation() }, second = { content() })
 * ```
 */
@ExperimentalKiteUi
public fun ElementWriter.splitPanes(
    share: MutableReactiveValue<Double>,
    range: ClosedFloatingPointRange<Double> = 0.2..0.8,
    first: ElementWriter.CanAddListElementModifier.() -> Unit,
    second: ElementWriter.CanAddListElementModifier.() -> Unit,
): RowOrCol = row {
    val row = this
    dynamicWeight { share().toFloat() }.first()
    splitHandle {
        onDrag = {
            // The weights split what the handle and gaps leave, so a drag is a share of the panes' widths.
            // Those are in view units (pixels on Android), and the drag is in dp.
            val panes = row.children.first().width() + row.children.last().width()
            share.value = (share.value + it.dp.viewUnits / panes).coerceIn(range)
        }
    }
    dynamicWeight { (1 - share()).toFloat() }.second()
}

// The row's own child, which on the web is the wrapper dynamicWeight adds, as that is what the weight sizes.
private fun Element.width(): Double = ((this as? NativeElement ?: underlyingNativeElement).screenRectangle()?.width ?: 0.0)
