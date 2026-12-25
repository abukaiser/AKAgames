package com.akagames.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerInputScope

/**
 * For buttons that work while they are held, such as steering arrows and pedals: calls [onHold] with
 * true at the first touch, and with false once every finger has lifted, even if the thumb has rolled
 * off the button's edge meanwhile (or the button goes away under it).
 */
suspend fun PointerInputScope.holdToPress(onHold: (Boolean) -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false).consume()
    onHold(true)
    try {
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
        }
    } finally {
        onHold(false)
    }
}
