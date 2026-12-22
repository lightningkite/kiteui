package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.models.LoadingSemantic
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.flat2
import com.lightningkite.kiteui.models.turns
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.recyclerView
import com.lightningkite.kiteui.views.direct.swapping
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.expanding
import com.lightningkite.kiteui.views.l2.children
import com.lightningkite.reactive.core.Constant
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/** From a page's first element until everything it started has stopped. */
class SsrLifecycleTest {
    private val router = SsrRouter(Routes(listOf(), mapOf()), Theme.flat2("ssr-lifecycle", hue = 0.6.turns))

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
    }
}
