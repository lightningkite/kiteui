@file:OptIn(DelicateCoroutinesApi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.views.Element
import com.lightningkite.kiteui.views.animationsEnabled
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.shownWhen
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.driverSnapshot
import com.lightningkite.reactive.core.Signal
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The AI driver skips views whose `shown` is false, so an animated shownWhen must keep `shown` in step with the DOM.
class AnimatedShownWhenDriverTest {
    @Test
    fun driverSeesAnimatedShowAndHide() = GlobalScope.promise {
        assertTrue(animationsEnabled)
        val step = Signal(1)
        lateinit var screen: Element
        root(Theme(id = "unitTest")) {
            col {
                screen = this
                shownWhen(default = true) { step() == 1 }.text("first-step")
                shownWhen(default = false) { step() == 2 }.text("second-step")
            }
        }
        delay(500)
        assertTrue("first-step" in screen.driverSnapshot())
        assertFalse("second-step" in screen.driverSnapshot())

        step.value = 2
        delay(1000)
        assertFalse("first-step" in screen.driverSnapshot(), screen.driverSnapshot())
        assertTrue("second-step" in screen.driverSnapshot(), screen.driverSnapshot())

        step.value = 1
        delay(1000)
        assertTrue("first-step" in screen.driverSnapshot(), screen.driverSnapshot())
        assertFalse("second-step" in screen.driverSnapshot(), screen.driverSnapshot())
    }
}
