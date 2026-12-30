package com.lightningkite.kiteui

import com.lightningkite.kiteui.ssr.SsrThread
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal actual fun <T> perPage(make: () -> T): Lazy<T> = PerPage(make)

private class PerPage<T>(val make: () -> T) : Lazy<T> {
    private val withoutPage = lazy(make)

    @Suppress("UNCHECKED_CAST")
    override val value: T
        get() = when (val page = SsrThread.current) {
            null -> withoutPage.value
            else -> page.perPage.getOrPut(this, make) as T
        }

    override fun isInitialized(): Boolean = SsrThread.current?.perPage?.containsKey(this) ?: withoutPage.isInitialized()
}

internal actual val pageThread: CoroutineContext get() = SsrThread.current ?: EmptyCoroutineContext
