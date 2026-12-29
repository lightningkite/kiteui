package com.lightningkite.kiteui

import com.lightningkite.reactive.core.AppJob
import com.lightningkite.reactive.core.AppScope
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * [retryWebSocket]'s keepalive runs on main, so a socket nobody uses any more must stop waking it.
 *
 * That loop is an [AppScope] coroutine, so once the socket is closed or released, [AppJob] may have no more
 * active children than before the test.  Real time rather than virtual, because the ping loop judges silence
 * by [clockMillis].
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class RetryWebSocketPingTest {

    private lateinit var startedElsewhere: Set<Job>
    private fun aliveOnMain() = AppJob.children.filter { it.isActive && it !in startedElsewhere }.toList()

    @BeforeTest fun replaceMain() {
        Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
        // Loading AppJob also creates AppScope, which on Android fails for good if main is not replaced yet.
        startedElsewhere = AppJob.children.toSet()
    }
    @AfterTest fun restoreMain() { Dispatchers.resetMain() }

    /**
     * Opens only when told, answers every ping as a live server does, and never reports a close, like
     * a socket stuck in its closing handshake.
     */
    private class FakeSocket : WebSocket {
        val pings = AtomicInt(0)
        @Volatile var closed = false
        val openListeners = Channel<() -> Unit>(Channel.UNLIMITED)
        private val messages = ArrayList<(String) -> Unit>()
        override fun close(code: Short, reason: String) { closed = true }
        override fun send(data: String) {
            if (data == " ") pings.incrementAndFetch()
            messages.toList().forEach { it(" ") }
        }
        override fun send(data: Blob) {}
        override fun onOpen(action: () -> Unit) { openListeners.trySend(action) }
        override fun onMessage(action: (String) -> Unit) { messages.add(action) }
        override fun onBinaryMessage(action: (Blob) -> Unit) {}
        override fun onClose(action: (Short) -> Unit) {}
    }

    private val pingTime = 50L
    private val sockets = Channel<FakeSocket>(Channel.UNLIMITED)
    private fun retrying() = retryWebSocket(
        underlyingSocket = { FakeSocket().also { sockets.send(it) } },
        pingTime = pingTime,
        gate = ConnectivityGate(),
    )

    /** Opens the next socket [retryWebSocket] dials, and returns once it has been pinged. */
    private suspend fun openAndAwaitPings(socket: RetryWebSocket): FakeSocket = withContext(Dispatchers.Default) {
        withTimeout(5_000) {
            val fake = sockets.receive()
            // Two listen for the open: retryWebSocket's own, and the attempt waiting for it to connect.
            val listeners = listOf(fake.openListeners.receive(), fake.openListeners.receive())
            withContext(Dispatchers.Main) { listeners.forEach { it() } }
            assertEquals(true, socket.connected.state.getOrNull())
            while (fake.pings.load() < 2) delay(1)
            assertTrue(aliveOnMain().isNotEmpty(), "the ping loop should be running on main")
            fake
        }
    }

    @Test fun releasingTheLastUseStopsThePings() = runTest {
        val socket = retrying()
        val release = socket.beginUse()
        val fake = openAndAwaitPings(socket)

        release()
        // Releasing is acted on off main, after release() returns.
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (!fake.closed) delay(1) } }
        assertEquals(listOf(), aliveOnMain(), "still running on main after the last use was released")
    }

    @Test fun closingStopsThePings() = runTest {
        val socket = retrying()
        val release = socket.beginUse()
        openAndAwaitPings(socket)

        release()
        socket.close(1000, "done")
        assertEquals(listOf(), aliveOnMain(), "still running on main after close")
    }

    /** Still in use, a close only drops this connection: the next one is dialed and pinged like the first. */
    @Test fun closingWhileInUseRedialsAndPingsTheNewSocket() = runTest {
        val socket = retrying()
        val release = socket.beginUse()
        val first = openAndAwaitPings(socket)

        socket.close(1000, "drop")
        assertEquals(listOf(), aliveOnMain(), "the dropped socket's ping loop is still running")
        val pingsOnFirst = first.pings.load()
        openAndAwaitPings(socket)
        assertEquals(pingsOnFirst, first.pings.load(), "the dropped socket was pinged")

        release()
        socket.close(1000, "done")
        assertEquals(listOf(), aliveOnMain(), "still running on main after close")
    }
}
