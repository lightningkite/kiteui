@file:OptIn(DelicateCoroutinesApi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.views.direct.SwapView
import com.lightningkite.kiteui.views.direct.swapView
import com.lightningkite.kiteui.views.direct.swapping
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Signal
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwapViewEmptyTest {
    @Test
    fun aViewSwappedInWhileHidingStaysShown() = GlobalScope.promise {
        val message = Signal<String?>("first")
        lateinit var swap: SwapView
        root(Theme(id = "unitTest")) {
            swap = swapView { swapping(current = { message() }) { if (it != null) text(it) } }
        }
        delay(500)

        message.value = null
        delay(20)
        message.value = "second"
        delay(1000)
        assertTrue(swap.shown)

        message.value = null
        delay(1000)
        assertFalse(swap.shown)
    }
}
