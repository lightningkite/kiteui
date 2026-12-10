package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.LogLevel
import com.lightningkite.kiteui.reactive.AppState
import kotlin.random.Random

public actual class ElementContext(
    public val basePath: String,
    public val dynamicCss: DynamicCss = DynamicCss(basePath),
    public val kiteUiCss: KiteUiCss = KiteUiCss(dynamicCss),
    parent: ElementContext? = null,
) : ElementContextCommonCode(parent) {

    internal val id: Int = Random.nextInt()

    public actual fun child(): ElementContext = ElementContext(basePath, dynamicCss, kiteUiCss, this)

    public actual val darkMode: Boolean? get() = AppState.systemDarkMode.value

    override fun toString(): String = "RContext@$id"
    public actual var immersiveMode: Boolean = false

    public actual val root: ElementContext = parent?.root ?: this

    public actual companion object : kotlin.coroutines.CoroutineContext.Key<ElementContext>
}