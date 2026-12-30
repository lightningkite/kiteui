package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.WebSocketWrapper
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.flat2
import com.lightningkite.kiteui.models.turns
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.Routes
import com.lightningkite.kiteui.reactive.AppState
import com.lightningkite.kiteui.retryWebSocket
import com.lightningkite.kiteui.views.ContextAddon
import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.card
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.swapping
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.lazyContextAddon
import com.lightningkite.reactive.context.awaitOnce
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactiveSuspending
import com.lightningkite.reactive.core.AppScope
import com.lightningkite.reactive.core.LateInitSignal
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.core.remember
import com.lightningkite.reactive.core.rememberSuspending
import com.lightningkite.reactive.extensions.value
import com.lightningkite.reactive.lensing.lens
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private object FirstUsedByAPage {
    val number = Signal(1)
}

/** An app's session, as it is kept for one person: where a top-level one would be everyone's. */
private class Session {
    val token = Signal<String?>(null)
    val user = rememberSuspending {
        val token = token() ?: return@rememberSuspending null
        delay(1) // asks the server who this is
        "user of $token"
    }
    val greeting = remember { user()?.let { "Hello, $it!" } ?: "Please sign in" }
    val visits = LateInitSignal<Int>()

    init {
        AppScope.reactiveSuspending { if (user() != null) visits.value = 1 }
    }
}

private val ElementContext.session by lazyContextAddon(ContextAddon.Scope.Global) { Session() }

/** Every page has a thread and state of its own. */
class SsrThreadsTest {
    private val router = SsrRouter(Routes(listOf(), mapOf()), Theme.flat2("ssr-threads", hue = 0.6.turns))

    private fun page(content: ElementWriter.CanAddTheme.() -> Unit) = object : Page {
        override fun ElementWriter.CanAddTheme.render() = content()
    }

    @Test
    fun twoPagesAreBuiltAtTheSameTime() {
        val bothAreBuilding = CyclicBarrier(2)
        val threads = ConcurrentHashMap.newKeySet<Thread>()
        val meeting = page {
            col {
                text("top")
                bothAreBuilding.await(5, TimeUnit.SECONDS)
                threads.add(Thread.currentThread())
                text("bottom")
            }
        }
        runBlocking(Dispatchers.IO) {
            List(2) { async { router.renderPageWithPreload(meeting) } }.awaitAll().forEach { assertContains(it, "bottom") }
        }
        assertEquals(2, threads.size)
    }

    @Test
    fun aPageThatBlocksHoldsUpNoOther() {
        val blocked = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        runBlocking(Dispatchers.IO) {
            val blocking = async {
                router.renderPageWithPreload(page {
                    col {
                        blocked.countDown()
                        unblock.await()
                        text("late")
                    }
                })
            }
            try {
                blocked.await()
                val other = async { router.renderPageWithPreload(page { col { text("on time") } }) }
                withTimeout(5_000) { assertContains(other.await(), "on time") }
            } finally {
                unblock.countDown()
            }
            assertContains(blocking.await(), "late")
        }
    }

    private val outside = Signal("everyone's")

    private fun assertFails(page: Page, because: String) = runBlocking {
        val failure = assertFailsWith<IllegalStateException> { withTimeout(5_000) { router.renderPageWithPreload(page) } }
        assertContains(failure.message!!, because)
        assertEquals(0, outside.listenerCount)
    }

    @Test
    fun aPageThatUsesSharedStateFails() {
        assertFails(page { text { ::content { outside() } } }, "outside any page")
        assertFails(page { text(outside.value) }, "outside any page")
        assertFails(page { outside.value = "mine" }, "outside any page")
        assertEquals("everyone's", outside.value)
    }

    /** Whose page would otherwise wait forever, as the waiting coroutine has failed. */
    @Test
    fun aPageThatWaitsForSharedStateFails() {
        assertFails(page {
            col {
                val arrived = CompletableDeferred<String>()
                launch { arrived.complete(outside.awaitOnce()) }
                val data = ssrResource("data") { arrived.await() }
                text { ::content { data().getOrNull() ?: "Loading" } }
            }
        }, "outside any page")
        assertFails(page {
            col {
                val data = ssrResource("data") { try { outside.awaitOnce() } catch (_: Exception) { awaitCancellation() } }
                text { ::content { data().getOrNull() ?: "Loading" } }
            }
        }, "outside any page")
    }

    /** Top-level state is made by whichever page uses it first, so only the next one can tell that it is shared. */
    @Test
    fun theSecondPageToUseTheSameStateFails() {
        val using = page { text { ::content { "number ${FirstUsedByAPage.number()}" } } }
        assertContains(runBlocking { router.renderPageWithPreload(using) }, "number 1")
        assertFails(using, "another page")
    }

    @Test
    fun aPageWithStateRendersByItsUrl() = runBlocking {
        class Searching : Page {
            val query = Signal("nothing")
            override val title = query.lens { "Searching $it" }
            override fun ElementWriter.CanAddTheme.render() { text { ::content { "Found ${query()}" } } }
        }
        val routes = Routes(listOf { path -> if (path.segments == listOf("search")) Searching() else null }, mapOf())
        val byUrl = SsrRouter(routes, router.theme).renderOrFallbackWithPreload("/search")
        assertContains(byUrl, "Found nothing")
        assertContains(byUrl, "Searching nothing")
        assertFails(Searching(), "outside any page")
    }

    @Test
    fun aLoaderRunsOnThePagesThread() = runBlocking {
        val html = router.renderPageWithPreload(page {
            col {
                val number = Signal(1)
                val thread = Thread.currentThread()
                val data = ssrResource("data") {
                    val changed = withContext(Dispatchers.IO) { Thread.currentThread() !== thread }
                    number.value++
                    "changed on another thread: $changed"
                }
                text { ::content { "${data().getOrNull()}, number ${number()}" } }
            }
        })
        assertContains(html, "changed on another thread: true, number 2")
    }

    @Test
    fun webSocketsReportOnThePagesThread() = runBlocking {
        val html = router.renderPageWithPreload(page {
            col {
                val closed = CompletableDeferred<Unit>()
                val socket = retryWebSocket({ WebSocketWrapper("ws://localhost:1").also { it.onClose { closed.complete(Unit) } } }, pingTime = 1000)
                val stop = socket.beginUse()
                val data = ssrResource("data") { closed.await(); stop(); "refused" }
                text { ::content { "${data().getOrNull()}, connected ${socket.connected()}" } }
            }
        })
        assertContains(html, "refused, connected false")
    }

    @Test
    fun languagesAreTheVisitors() = runBlocking {
        val using = page { text { ::content { AppState.systemLanguages().joinToString("|", "accepts <<", ">>") { it.asString } } } }
        suspend fun languages(header: String?) = router.renderPageWithPreload(using, acceptLanguage = header).substringAfter("accepts &lt;&lt;").substringBefore("&gt;&gt;")
        assertEquals("fr-ch|fr|en", languages("en;q=0.5, fr-CH, fr;q=0.9, *;q=0.1"))
        assertEquals("de", languages("de"))
        for (unusable in listOf(null, "", "*", "!!;q=x")) assertEquals(languages(null), languages(unusable))
    }

    /** Signs in, and shows the same things in many ways, some of them only once data has loaded. */
    private class Visit(val visitor: Int, val loadingTime: Long) : Page {
        override fun ElementWriter.CanAddTheme.render() {
            val session = context.session
            val built = CompletableDeferred<Unit>()
            session.token.value = "visitor $visitor"
            col {
                repeat(10) {
                    card.col {
                        text { ::content { session.greeting() } }
                        text { ::content { "square ${visitor * session.visits()}" } }
                    }
                }
                val data = ssrResource("data") {
                    built.await() // Data that arrives mid-build gives the same page, but with its styles in another order
                    delay(loadingTime)
                    session.visits.awaitOnce()
                    "loaded for ${session.user.awaitOnce()}"
                }
                swapping(current = { data().getOrNull() }) { loaded ->
                    if (loaded != null) col { repeat(10) { text { ::content { "$loaded, ${session.greeting()}" } } } }
                }
            }
            built.complete(Unit)
        }
    }

    @Test
    fun everyVisitorSeesOnlyTheirOwnSession() {
        val alone = runBlocking { router.renderPageWithPreload(Visit(777777, loadingTime = 0)) }
        assertEquals(10, alone.split("loaded for user of visitor 777777, Hello, user of visitor 777777!").size - 1, alone)
        runBlocking(Dispatchers.IO) {
            repeat(10) { round ->
                List(200) { async { router.renderPageWithPreload(Visit(100000 + it, loadingTime = (it + round) % 4L)) } }.awaitAll().forEachIndexed { it, html ->
                    assertEquals(alone.replace("777777", "${100000 + it}"), html)
                }
            }
        }
    }
}
