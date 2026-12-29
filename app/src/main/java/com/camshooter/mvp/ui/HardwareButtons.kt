package com.camshooter.mvp.ui

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class HardwareButtonEvent {
    FIRE_DOWN,
    FIRE_UP,
    SECONDARY_DOWN
}

class HardwareButtonBus {
    private val _events = MutableSharedFlow<HardwareButtonEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events = _events.asSharedFlow()

    fun emit(event: HardwareButtonEvent) {
        _events.tryEmit(event)
    }
}
