package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.views.animationsEnabled
import org.w3c.dom.HTMLElement
import org.w3c.dom.pointerevents.PointerEvent

internal actual fun SplitHandle.followDrags() {
    native.onElement { dom ->
        val handle = dom.unsafeCast<HTMLElement>()
        var lastX: Double? = null
        handle.addEventListener("pointerdown", { event ->
            event as PointerEvent
            lastX = event.clientX.toDouble()
            // captured, so the drag goes on when the pointer moves off the narrow bar faster than it follows.
            handle.setPointerCapture(event.pointerId)
            animationsEnabled = false
        })
        handle.addEventListener("pointermove", { event ->
            event as PointerEvent
            val from = lastX ?: return@addEventListener
            lastX = event.clientX.toDouble()
            onDrag((event.clientX - from).toFloat())
        })
        handle.addEventListener("pointerup", { lastX = null; animationsEnabled = true })
        handle.addEventListener("pointercancel", { lastX = null; animationsEnabled = true })
    }
}

// The row, not the parent element, which is a wrapper when the handle has a modifier like shownWhen.
internal actual fun SplitHandle.rowWidth(): Float =
    (native.element as? HTMLElement)?.closest(".kiteui-row")?.clientWidth?.toFloat() ?: 0f
