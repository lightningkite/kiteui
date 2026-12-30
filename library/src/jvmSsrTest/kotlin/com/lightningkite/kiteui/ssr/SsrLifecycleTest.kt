package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.models.LoadingSemantic
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.flat2
import com.lightningkite.kiteui.models.turns
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.colOf
import com.lightningkite.kiteui.views.direct.recyclerView
import com.lightningkite.kiteui.views.direct.swapping
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.expanding
import com.lightningkite.kiteui.views.l2.children
import com.lightningkite.kiteui.views.l2.navigatorView
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Signal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** From a page's first element until everything it started has stopped. */
class SsrLifecycleTest {
    private val router = SsrRouter(Routes(listOf(), mapOf()), Theme.flat2("ssr-lifecycle", hue = 0.6.turns))
    private lateinit var ofThePage: Signal<String>

    private fun page(content: ElementWriter.CanAddTheme.() -> Unit) = object : Page {
        override fun ElementWriter.CanAddTheme.render() = content()
    }

    @Test
    fun waitsForAResourceThatOnlyLoadedDataReveals() = runBlocking {
        val html = router.renderPageWithPreload(page {
            col {
                val user = ssrResource("user") { "Ada" }
                swapping(current = { user().getOrNull() }) { name ->
                    if (name != null) col {
                        val orders = ssrResource("orders") { delay(50); "3 orders for $name" }
                        text { ::content { orders().getOrNull() ?: "Loading" } }
                    }
                }
            }
        })
        assertContains(html, ">3 orders for Ada<")
    }

    @Test
    fun aRevealedResourceThatFailsReportsWhy() = runBlocking {
        val failure = assertFailsWith<IllegalStateException> {
            router.renderPageWithPreload(page {
                col {
                    val user = ssrResource("user") { "Ada" }
                    swapping(current = { user().getOrNull() }) { name ->
                        if (name != null) ssrResource<String>("orders") { error("No orders for $name") }
                    }
                }
            })
        }
        assertEquals("No orders for Ada", failure.message)
    }

    private val broken = page {
        col {
            ofThePage = Signal("shown")
            text { ::content { ofThePage() } }
            error("This page is broken")
        }
    }

    @Test
    fun aPageThatFailsToRenderStopsListening() = runBlocking {
        assertFailsWith<IllegalStateException> { router.renderPageWithPreload(broken) }
        assertEquals(0, ofThePage.listenerCount)
    }

    /** An app's navigator reports a broken page and renders the rest of the app. */
    @Test
    fun aPageThatFailsToRenderInsideAnAppStopsListening() = runBlocking {
        val app = SsrRouter(router.routes, router.theme, appWrapper = { navigator -> col { navigatorView(navigator) } })
        app.renderPageWithPreload(broken)
        assertEquals(0, ofThePage.listenerCount)
    }

    @Test
    fun givingUpOnDataThatNeverArrivesStopsThePageAndItsLoader() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val loaderStopped = CompletableDeferred<Unit>()
        val render = launch {
            router.renderPageWithPreload(page {
                col {
                    ofThePage = Signal("shown")
                    text { ::content { ofThePage() } }
                    val never = ssrResource<String>("never") {
                        try {
                            loading.complete(Unit)
                            awaitCancellation()
                        } finally { loaderStopped.complete(Unit) }
                    }
                    text { ::content { never().getOrNull() ?: "Loading" } }
                }
            })
        }
        loading.await()
        render.cancelAndJoin()
        withTimeout(5_000) { loaderStopped.await() }
        assertEquals(0, ofThePage.listenerCount)
    }

    @Test
    fun coroutinesStartWhereThePageLaunchesThem() = runBlocking {
        val html = router.renderPageWithPreload(page {
            col {
                var step = "before"
                launch { step = "launched" }
                text(step)
            }
        })
        assertContains(html, ">launched<")
    }

    @Test
    fun rowsThatWouldAnimateInAreShown() = runBlocking {
        val html = router.renderPageWithPreload(page {
            colOf(items = Constant(listOf("a", "b")), id = { it }) { text { ::content { "row ${it()}" } } }
        })
        val body = html.substringAfter("<body>")
        assertContains(body, "row b")
        assertFalse("hidden" in body, body)
    }

    /** The server's scrollers have no viewport, so nothing may wait for one. */
    @Test
    fun aRecyclerViewWithItsDataIsNotLoading() = runBlocking {
        val html = router.renderPageWithPreload(page {
            col {
                expanding.recyclerView {
                    children(Constant(listOf("a", "b")), id = { it }) { text { ::content { it() } } }
                }
            }
        })
        val body = html.substringAfter("<body>")
        assertFalse("ssr-lifecycle-${LoadingSemantic.key}" in body, body)
        // Hydrating keeps this class, which would stop the user from dragging the list's scrollbar.
        assertFalse("noInteraction" in body, body)
    }
}
