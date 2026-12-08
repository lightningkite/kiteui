package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.models.ScreenTransition

public actual fun SwapView.nativeSwap(
    transition: ScreenTransition,
    writeNewView: () -> Unit
) {
    clearChildren()
    writeNewView()
}
