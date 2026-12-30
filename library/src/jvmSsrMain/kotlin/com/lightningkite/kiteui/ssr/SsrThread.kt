@file:OptIn(InternalReactiveApi::class)

package com.lightningkite.kiteui.ssr

import com.lightningkite.kiteui.locale.LanguageCode
import com.lightningkite.reactive.core.InternalReactiveApi
import com.lightningkite.reactive.core.RenderThread

/** Where one page renders, and what would be global in an app that shows one page at a time. */
internal class SsrThread(val languages: List<LanguageCode>?) : RenderThread() {
    val perPage = HashMap<Lazy<*>, Any?>()

    companion object {
        val current: SsrThread? get() = RenderThread.current as? SsrThread
    }
}
