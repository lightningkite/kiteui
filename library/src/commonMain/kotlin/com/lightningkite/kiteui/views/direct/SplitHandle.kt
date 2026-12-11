package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElement

/**
 * A thin vertical bar between two side-by-side panes, dragged left and right to resize them.
 *
 * It resizes nothing itself: [onDrag] gets how far it moved, to change a pane's width. Animations are off while
 * it's dragged, so the panes follow the pointer.
 *
 * For panes split by weight, turn the distance into a share of the panes' combined width from
 * [NativeElement.screenRectangle]. That is in view units, not dp, so convert first: `it.toDouble().dp.viewUnits`.
 *
 * ```kotlin
 * row {
 *     sizeConstraints(width = sidebarWidth).sidebar()
 *     splitHandle { onDrag = { sidebarWidth.value = (sidebarWidth.value + it).coerceIn(160.0, 800.0) } }
 *     expanding.content()
 * }
 * ```
 */
public expect class SplitHandle(context: ElementContext) : NativeElement {
    /** Receives how far the pointer moved to the right, in dp; negative is to the left. */
    public var onDrag: (Float) -> Unit
}

/** How far either side of its 1dp line a [SplitHandle] can be grabbed, in dp. */
internal const val SPLIT_HANDLE_REACH: Int = 3
