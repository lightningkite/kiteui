package com.lightningkite.kiteui

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal actual fun <T> perPage(make: () -> T): Lazy<T> = lazy(make)

internal actual val pageThread: CoroutineContext get() = EmptyCoroutineContext
