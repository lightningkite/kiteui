package com.lightningkite.kiteui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CyclicBarrier
import kotlin.test.Test

// On Android and iOS a socket waits on a pool thread for a gate that is opened from main.
class WaitGateThreadsTest {
    @Test
    fun aGateOpenedJustAsSomeoneStartsWaitingLetsThemThrough() = runBlocking {
        repeat(50_000) {
            val gate = WaitGate()
            val bothReady = CyclicBarrier(2)
            val waiter = launch(Dispatchers.IO) {
                bothReady.await()
                gate.await()
            }
            launch(Dispatchers.IO) {
                bothReady.await()
                gate.permit = true
            }
            withTimeout(5_000) { waiter.join() }
        }
    }
}
