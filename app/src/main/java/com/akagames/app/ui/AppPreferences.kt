package com.akagames.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.akagames.app.data.AppSettings

/** The current settings, provided once at the root so any screen can read them. */
val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

/** Short vibrations for game events, silent when the player turned them off in Settings. */
class GameHaptics internal constructor(private val enabled: Boolean, private val perform: (HapticFeedbackType) -> Unit) {
    /** A light tick for a move, a flip or a turn. */
    fun tick() {
        if (enabled) perform(HapticFeedbackType.TextHandleMove)
    }

    /** A stronger buzz for the end of a round. */
    fun result() {
        if (enabled) perform(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberGameHaptics(): GameHaptics {
    val enabled = LocalAppSettings.current.haptics
    val feedback = LocalHapticFeedback.current
    return remember(enabled, feedback) { GameHaptics(enabled) { feedback.performHapticFeedback(it) } }
}
