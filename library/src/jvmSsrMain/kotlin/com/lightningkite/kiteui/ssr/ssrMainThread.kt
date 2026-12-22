package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Where every page renders.  Elements and reactive values aren't thread-safe, and `remember` calculates on
 * `Dispatchers.Main`, so a page rendered on any other thread races with its own calculations.
 */
internal val ssrMainThread: CoroutineDispatcher
    get() = try {
        // A missing main dispatcher only throws once used.
        Dispatchers.Main.immediate.also { it.isDispatchNeeded(EmptyCoroutineContext) }
    } catch (_: IllegalStateException) {
        FallbackMainThread
    }

/** Stands in for `Dispatchers.Main` in apps without one, such as those lacking kotlinx-coroutines-swing. */
private object FallbackMainThread : CoroutineDispatcher() {
    init {
        Log.tag("SSR").warn(
            "Rendering without a main dispatcher: a remember that suspends will resume on other threads, which isn't safe. " +
                "Add kotlinx-coroutines-swing."
        )
    }

    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "KiteUI SSR").apply { isDaemon = true; thread = this }
    }

    @Volatile
    private var thread: Thread? = null

    override fun isDispatchNeeded(context: CoroutineContext): Boolean = Thread.currentThread() !== thread
    override fun dispatch(context: CoroutineContext, block: Runnable) = executor.execute(block)
}
