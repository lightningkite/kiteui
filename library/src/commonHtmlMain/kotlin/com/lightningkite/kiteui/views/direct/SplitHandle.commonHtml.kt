package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElement

public actual class SplitHandle actual constructor(context: ElementContext) : NativeElement(context) {
    public actual var onDrag: (Float) -> Unit = {}
    public actual val containerWidth: Float get() = rowWidth()

    init {
        native.tag = "div"
        native.setAttribute("aria-label", "Resize")
        // Takes 1px of layout, like a separator; the negative margins spread the grab area over both
        // neighbors. max-width is lifted because a shownWhen wrapper is only that 1px wide, and z-index must beat
        // the small z-indexes KiteUI puts on the later neighbor's children (1 wasn't enough).
        native.setStyleProperty("width", "${1 + 2 * SPLIT_HANDLE_REACH}px")
        native.setStyleProperty("max-width", "none")
        native.setStyleProperty("margin", "0 -${SPLIT_HANDLE_REACH}px")
        native.setStyleProperty("position", "relative")
        native.setStyleProperty("z-index", "10")
        native.setStyleProperty("align-self", "stretch")
        native.setStyleProperty("flex-shrink", "0")
        native.setStyleProperty("cursor", "ew-resize")
        native.setStyleProperty("touch-action", "none")
        native.setStyleProperty("background", "linear-gradient(var(--separator-color, currentcolor), var(--separator-color, currentcolor)) center / 1px 100% no-repeat")
        followDrags()
    }
}

/** Calls [SplitHandle.onDrag] as the pointer drags this handle. */
internal expect fun SplitHandle.followDrags()

/** Returns the width of the row holding this handle, or `0` if it isn't laid out. */
internal expect fun SplitHandle.rowWidth(): Float
