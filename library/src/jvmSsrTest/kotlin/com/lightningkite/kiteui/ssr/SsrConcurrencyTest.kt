package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.flat2
import com.lightningkite.kiteui.models.turns
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.card
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.core.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** A server renders for many requests at once, on whichever threads they arrive. */
@OptIn(ExperimentalCoroutinesApi::class)
class SsrConcurrencyTest {
    private val sharedByEveryRender = Signal("shared")

    private inner class ManyBindings(val name: String) : Page {
        override fun ElementWriter.CanAddTheme.render() {
            val greeting = remember { "${sharedByEveryRender()} with $name" }
            col {
                repeat(30) { index ->
                    card.col {
                        text { ::content { "$index: ${greeting()}" } }
                        text { ::content { sharedByEveryRender() } }
                    }
                }
            }
        }
    }

    private fun simultaneousRendersMatchRendersAlone() {
        // Its own theme, so that no other test has already derived this one's variants.
        val router = SsrRouter(Routes(listOf(), mapOf()), Theme.flat2("ssr-concurrency", hue = 0.6.turns))
        val pages = List(200) { "page $it" }
        runBlocking(Dispatchers.IO) {
            val together = pages.map { async { router.renderPageWithPreload(ManyBindings(it)) } }.awaitAll()
            pages.zip(together).forEach { (name, html) ->
                assertEquals(30, html.split(": shared with $name<").size - 1, "bindings of $name in:\n$html")
                assertEquals(router.renderPageWithPreload(ManyBindings(name)), html)
            }
        }
        assertEquals(0, sharedByEveryRender.listenerCount)
    }

    @Test
    fun rendersTogetherWithAMainDispatcher() {
        lateinit var thread: Thread
        val executor = Executors.newSingleThreadExecutor { task -> Thread(task).also { thread = it } }
        // Like Swing's and Android's: runs in place when already on its thread.
        Dispatchers.setMain(object : MainCoroutineDispatcher() {
            override val immediate get() = this
            override fun isDispatchNeeded(context: CoroutineContext) = Thread.currentThread() !== thread
            override fun dispatch(context: CoroutineContext, block: Runnable) = executor.execute(block)
        })
        try {
            executor.submit { }.get() // starts the thread
            simultaneousRendersMatchRendersAlone()
        } finally {
            Dispatchers.resetMain()
            executor.shutdown()
        }
    }

    @Test
    fun rendersTogetherWithoutAMainDispatcher() {
        Dispatchers.resetMain() // uiTest leaves its own in place
        simultaneousRendersMatchRendersAlone()
    }
}
