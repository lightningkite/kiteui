package com.lightningkite.kiteui.reactive

import com.lightningkite.kiteui.locale.LanguageCode
import com.lightningkite.kiteui.models.Dimension
import com.lightningkite.kiteui.models.KeyCodeWithModifiers
import com.lightningkite.kiteui.models.WindowStatistics
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.perPage
import com.lightningkite.kiteui.ssr.SsrThread
import com.lightningkite.reactive.context.*
import com.lightningkite.reactive.core.*
import com.lightningkite.reactive.extensions.*
import com.lightningkite.reactive.lensing.*
import com.lightningkite.readable.*
import kotlinx.coroutines.CoroutineScope
import java.util.Locale

public actual object AppState {
    public actual val animationFrame: Listenable get() = Listenable.Never
    internal val _windowInfo by perPage { Signal(WindowStatistics(1920.px, 1080.px, 1f)) }
    public actual val windowInfo: ReactiveValue<WindowStatistics>
        get() = _windowInfo
    public actual val inForeground: ReactiveValue<Boolean> = Constant(true)
    public actual val softInputOpen: ReactiveValue<Boolean> = Constant(false)

    private val serverLanguages = listOf(LanguageCode(Locale.getDefault().toLanguageTag()))

    /** What the browser that asked for the page accepts, or else the server's own language. */
    public actual val systemLanguages: ReactiveValue<List<LanguageCode>>
        get() = Constant(SsrThread.current?.languages ?: serverLanguages)

    public actual val systemDarkMode: ReactiveValue<Boolean?> = Constant(null)

    public actual fun keepScreenOn(scope: CoroutineScope) {
        // Nothing to do; we're server-side
    }
    public actual fun onUniversalKeyboard(handler: (KeyCodeWithModifiers) -> Boolean): ()->Unit = {}
}
