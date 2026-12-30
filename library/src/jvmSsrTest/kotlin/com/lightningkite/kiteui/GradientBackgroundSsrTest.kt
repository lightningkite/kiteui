package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNotNull

/** A gradient's `background-color` is drawn beneath it, so it shows wherever the gradient is translucent. */
class GradientBackgroundSsrTest {
    private val clearing = listOf(GradientStop(0f, Color.black), GradientStop(1f, Color.transparent))
    private val opaque = listOf(GradientStop(0f, Color.black), GradientStop(1f, Color.black))

    private fun cssFor(paint: Paint): String {
        val tree = elementTree { themed(ThemeDerivation { it.copy(id = "gradient", background = paint).withBack }).col { } }
        try {
            tree.context.dynamicCss.flush()
            val css = tree.context.dynamicCss.emit()
            val rule = Regex("""\{([^{}]*background-image:(?:linear|radial)-gradient[^{}]*)\}""").find(css)
            return assertNotNull(rule, "No gradient was written").groupValues[1]
        } finally {
            tree.shutdown()
        }
    }

    @Test
    fun nothingShowsThroughATranslucentGradient() {
        val clear = "background-color:" + Color.transparent.toWeb()
        assertContains(cssFor(LinearGradient(clearing)), clear)
        assertContains(cssFor(RadialGradient(clearing)), clear)
    }

    @Test
    fun anOpaqueGradientKeepsItsFallbackColor() {
        val black = "background-color:" + Color.black.toWeb()
        assertContains(cssFor(LinearGradient(opaque)), black)
        assertContains(cssFor(RadialGradient(opaque)), black)
    }
}
