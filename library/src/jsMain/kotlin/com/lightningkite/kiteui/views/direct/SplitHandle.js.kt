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
            if (event.button.toInt() != 0) return@addEventListener
            lastX = event.clientX.toDouble()
            // captured, so the drag goes on when the pointer moves off the narrow bar faster than it follows.
            handle.setPointerCapture(event.pointerId)
            animationsEnabled = false
        })
        handle.addEventListener("pointermove", { event ->
            event as PointerEvent
            val from = lastX ?: return@addEventListener
            lastX = event.clientX.toDouble()
            onDrag(event.clientX - from)
        })
        handle.addEventListener("pointerup", { lastX = null; animationsEnabled = true })
        handle.addEventListener("pointercancel", { lastX = null; animationsEnabled = true })
    }
}
