package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElement

/**
 * A thin vertical bar between two side-by-side panes, dragged left and right to resize them.
 *
 * It resizes nothing itself: [onDrag] gets how far it moved, to change a pane's width, or, divided by
 * [containerWidth], a pane's weight. Animations are off while it's dragged, so the panes follow the pointer.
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

    /** The width of the row holding this handle, in dp. */
    public val containerWidth: Float
}

/** How far either side of its 1dp line a [SplitHandle] can be grabbed, in dp. */
internal const val SPLIT_HANDLE_REACH: Int = 3
