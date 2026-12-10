package com.lightningkite.kiteui.views

import kotlinx.browser.window

internal actual fun systemDarkMode(): Boolean? = when {
    window.matchMedia("(prefers-color-scheme: dark)").matches -> true
    window.matchMedia("(prefers-color-scheme: light)").matches -> false
    else -> null
}
