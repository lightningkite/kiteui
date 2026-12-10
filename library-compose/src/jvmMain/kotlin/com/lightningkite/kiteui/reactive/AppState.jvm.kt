package com.lightningkite.kiteui.reactive

import com.lightningkite.kiteui.locale.LanguageCode
import com.lightningkite.kiteui.models.KeyCodeWithModifiers
import com.lightningkite.kiteui.models.WindowStatistics
import com.lightningkite.kiteui.models.px
import com.lightningkite.reactive.core.*
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.skiko.SystemTheme
import org.jetbrains.skiko.currentSystemTheme
import java.util.Locale
import javax.swing.Timer

// The window root (KiteUiRoot) keeps these up to date.
public actual object AppState {
    // Android drives this from a ValueAnimator; here a timer ticks while anything listens, so an idle app does no work.
    public actual val animationFrame: Listenable = object : BaseListenable() {
        private val timer = Timer(16) { invokeAllListeners() }
        override fun activate() = timer.start()
        override fun deactivate() = timer.stop()
    }
    internal val _windowInfo = Signal(WindowStatistics(1024.px, 768.px, 1f))
    public actual val windowInfo: ReactiveValue<WindowStatistics> get() = _windowInfo
    internal val _inForeground = Signal(true)
    public actual val inForeground: ReactiveValue<Boolean> get() = _inForeground
    // Desktop keyboards are physical.
    public actual val softInputOpen: ReactiveValue<Boolean> = Constant(false)
    public actual val systemLanguages: ReactiveValue<List<LanguageCode>> =
        Constant(listOf(LanguageCode(Locale.getDefault().toLanguageTag())))
    internal val _systemDarkMode = Signal(currentSystemDarkMode())
    public actual val systemDarkMode: ReactiveValue<Boolean?> get() = _systemDarkMode

    // Claude: skiko has no event for a change of theme, so the window root reads this again on focus.
    internal fun currentSystemDarkMode(): Boolean? = when (currentSystemTheme) {
        SystemTheme.DARK -> true
        SystemTheme.LIGHT -> false
        SystemTheme.UNKNOWN -> null
    }

    // TODO: keep the display awake (e.g. during video); needs an OS power assertion, which the JDK has no API for.
    public actual fun keepScreenOn(scope: CoroutineScope) {}

    internal val keyboardHandlers = ArrayList<(KeyCodeWithModifiers) -> Boolean>()
    public actual fun onUniversalKeyboard(handler: (KeyCodeWithModifiers) -> Boolean): () -> Unit {
        keyboardHandlers.add(handler)
        return { keyboardHandlers.remove(handler) }
    }
}
