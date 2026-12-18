package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.reactive.AppState

public actual class ElementContext(parent: ElementContext? = null) : ElementContextCommonCode(parent) {
    public actual fun child(): ElementContext = ElementContext(this)

    public actual val darkMode: Boolean? get() = AppState.systemDarkMode.value
    public actual var immersiveMode: Boolean = false

    public actual val root: ElementContext = parent?.root ?: this

    public actual companion object : kotlin.coroutines.CoroutineContext.Key<ElementContext>
}
