package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElement

public actual class SplitHandle actual constructor(context: ElementContext) : NativeElement(context) {
    public actual var onDrag: (Float) -> Unit = {}
    public actual val containerWidth: Float get() = parentWidth()

    init {
        native.tag = "div"
        native.setAttribute("aria-label", "Resize")
        native.setStyleProperty("width", "6px")
        native.setStyleProperty("align-self", "stretch")
        native.setStyleProperty("flex-shrink", "0")
        native.setStyleProperty("cursor", "ew-resize")
        native.setStyleProperty("touch-action", "none")
        // Claude: a 1px line down the middle of a 6px bar, so it's easy to grab but looks like a separator.
        native.setStyleProperty("background", "linear-gradient(var(--separator-color, currentcolor), var(--separator-color, currentcolor)) center / 1px 100% no-repeat")
        followDrags()
    }
}

/** Calls [SplitHandle.onDrag] as the pointer drags this handle. */
internal expect fun SplitHandle.followDrags()

/** Returns the width of the element holding this handle, or `0` if it isn't laid out. */
internal expect fun SplitHandle.parentWidth(): Float
