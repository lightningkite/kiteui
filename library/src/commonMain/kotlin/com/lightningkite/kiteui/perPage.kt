package com.lightningkite.kiteui

import kotlin.coroutines.CoroutineContext

/** One value for the whole app, made by [make] when first used.  On a server, one for each page it renders. */
internal expect fun <T> perPage(make: () -> T): Lazy<T>

/** The thread of the page that a server renders here, which may use that page's reactive state.  Empty in an app. */
internal expect val pageThread: CoroutineContext
