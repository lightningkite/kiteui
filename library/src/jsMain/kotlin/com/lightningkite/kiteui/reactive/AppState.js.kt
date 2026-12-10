package com.lightningkite.kiteui.reactive

import com.lightningkite.kiteui.LogRoot
import com.lightningkite.kiteui.dom.KeyboardEvent
import com.lightningkite.kiteui.locale.LanguageCode
import com.lightningkite.kiteui.models.KeyCodeWithModifiers
import com.lightningkite.kiteui.models.WindowStatistics
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.reactive.*
import com.lightningkite.reactive.context.*
import com.lightningkite.reactive.core.*
import com.lightningkite.reactive.extensions.*
import com.lightningkite.reactive.lensing.*
import com.lightningkite.readable.*
import kotlin.js.Promise
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.w3c.dom.events.Event

public actual object AppState {
    public actual val animationFrame: Listenable
        get() = _AnimationFrame
    internal val _windowInfo = Signal(
        WindowStatistics(
            width = window.innerWidth.px,
            height = window.innerHeight.px,
            density = window.devicePixelRatio.toFloat()
        )
    ).also {
        window.addEventListener("resize", { ev ->
            val newwidth = window.innerWidth.px
            val newheight = window.innerHeight.px
            if (it.value.width != newwidth || it.value.height != newheight) {
                it.value = WindowStatistics(
                    width = newwidth,
                    height = newheight,
                    density = window.devicePixelRatio.toFloat()
                )
            }
        })
    }
    public actual val windowInfo: ReactiveValue<WindowStatistics>
        get() = _windowInfo
    public actual val inForeground: ReactiveValue<Boolean>
        get() = _InForeground
    internal val _softInputOpen = Signal(false)
    public actual val softInputOpen: ReactiveValue<Boolean>
        get() = _softInputOpen

    internal val _systemLanguages = Signal(currentSystemLanguages()).also { signal ->
        window.addEventListener("languagechange", { _: Event -> signal.value = currentSystemLanguages() })
    }
    public actual val systemLanguages: ReactiveValue<List<LanguageCode>>
        get() = _systemLanguages

    private val _systemDarkMode = Signal(currentSystemDarkMode()).also { signal ->
        window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", { _: Event -> signal.value = currentSystemDarkMode() })
        window.matchMedia("(prefers-color-scheme: light)").addEventListener("change", { _: Event -> signal.value = currentSystemDarkMode() })
    }
    public actual val systemDarkMode: ReactiveValue<Boolean?>
        get() = _systemDarkMode

    private var currentLock: WakeLockSentinel? = null
    private var currentLockCount = 0
    public actual fun keepScreenOn(scope: CoroutineScope) {
        if (currentLockCount++ == 0) {
            AppScope.launch {
                try {
                    currentLock =
                        (window.navigator.asDynamic().wakeLock.request("screen") as Promise<WakeLockSentinel>).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LogRoot.warn("Could not acquire screen lock - probably unsupported", e)
                }
            }
        }
        scope.onRemove {
            if (--currentLockCount == 0) {
                currentLock?.release()
                currentLock = null
            }
        }
    }

    public val _lastUniversalKeyboardInput: Reactive<KeyCodeWithModifiers> = reactiveProcess<KeyCodeWithModifiers> {
        val l = { ev: Event ->
            ev as KeyboardEvent
            emit(
                KeyCodeWithModifiers(
                    code = ev.code,
                    alt = ev.altKey,
                    ctrl = ev.ctrlKey,
                    shift = ev.shiftKey,
                    meta = ev.metaKey
                )
            )
        }
        window.addEventListener("keydown", l)
        try {
            suspendCancellableCoroutine { }
        } finally {
            window.removeEventListener("keydown", l)
        }
    }
    public actual fun onUniversalKeyboard(handler: (KeyCodeWithModifiers) -> Boolean): () -> Unit {
        val l = { ev: Event ->
            ev as KeyboardEvent
            if (handler(
                    KeyCodeWithModifiers(
                        code = ev.code,
                        alt = ev.altKey,
                        ctrl = ev.ctrlKey,
                        shift = ev.shiftKey,
                        meta = ev.metaKey
                    )
                )
            ) {
                ev.preventDefault()
                ev.stopImmediatePropagation()
            }
            Unit
        }
        window.addEventListener("keydown", l)
        return { window.removeEventListener("keydown", l) }
    }
}

/** [navigator.languages](https://developer.mozilla.org/en-US/docs/Web/API/Navigator/languages), ordered by preference; falls back to the singular `navigator.language` when the browser doesn't support it. */
private fun currentSystemLanguages(): List<LanguageCode> {
    val languages = window.navigator.languages
    return if (languages.isNotEmpty()) languages.map { LanguageCode(it) }
    else listOf(LanguageCode(window.navigator.language))
}

private fun currentSystemDarkMode(): Boolean? = when {
    window.matchMedia("(prefers-color-scheme: dark)").matches -> true
    window.matchMedia("(prefers-color-scheme: light)").matches -> false
    else -> null
}

public external interface WakeLockSentinel {
    public val released: Boolean
    public fun release(): Promise<Unit>
}

private object _AnimationFrame : Listenable {
    override fun addListener(listener: () -> Unit): () -> Unit {
        var end = false
        var sub: (Double) -> Unit = {}
        var pendingId = 0
        sub = label@{
            if (end) return@label
            listener()
            pendingId = window.requestAnimationFrame(sub)
        }
        pendingId = window.requestAnimationFrame(sub)
        return {
            end = true
            // Cancel the already-scheduled frame so the listener isn't invoked one more time after unsubscribing.
            window.cancelAnimationFrame(pendingId)
        }
    }
}

private object _InForeground : ReactiveValue<Boolean> {
    override val value: Boolean
        get() = (document.asDynamic().visibilityState as? String) != "hidden"

    override fun addListener(listener: () -> Unit): () -> Unit {
        val l = { _: Event -> listener(); Unit }
        document.addEventListener("visibilitychange", l)
        return { document.removeEventListener("visibilitychange", l) }
    }
}