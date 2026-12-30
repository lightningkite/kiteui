package com.lightningkite.kiteui.gamepad

import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Listenable
import com.lightningkite.reactive.core.ReactiveValue

/**
 * Server-side rendering stub - no gamepad support on server.
 */
public actual object Gamepads {
    public actual val maxGamepads: Int = 0
    
    private val emptyState = Constant(GamepadState.DISCONNECTED)
    private val emptyList = Constant(emptyList<Int>())
    
    public actual fun gamepad(index: Int): ReactiveValue<GamepadState> = emptyState
    public actual val connectedGamepads: ReactiveValue<List<Int>> get() = emptyList
    public actual val onConnectionChange: Listenable get() = Listenable.Never
    
    public actual fun poll() {}
    public actual fun startPolling() {}
    public actual fun stopPolling() {}
}
