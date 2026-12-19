package com.lightningkite.mppexampleapp.internal

import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Reactive

// Stands in for example-app's MapViewTestPage, which the desktop build leaves out because library-map has no
// Compose backend.  The generated routes and RootPage still refer to this name.
object MapViewTestPage : Page {
    override val title: Reactive<String> = Constant("Map View Test")

    override fun ElementWriter.CanAddTheme.render() {
        text("Maps aren't available on desktop.")
    }
}
