package com.akagames.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.sound.Sfx
import com.akagames.app.sound.SoundPlayer

/** Sound for one game screen, silent when the player turned it off in the game's settings. */
class GameSound internal constructor(private val player: SoundPlayer?, private val enabled: Boolean, private val volume: Float) {
    /** True when sounds are on and can play. */
    val on: Boolean get() = enabled && player != null

    /** The volume sounds play at, 0..1. */
    val level: Float get() = volume

    /** Plays [sfx], higher or lower by [rate] (0.5..2). */
    fun play(sfx: Sfx, rate: Float = 1f) {
        if (enabled) player?.play(sfx, volume, rate)
    }

    /** Starts a looping sound at [level] (0..1 of the volume) and playback [rate]; 0 if sound is off or not ready. */
    fun loop(sfx: Sfx, level: Float, rate: Float): Int = if (enabled) player?.loop(sfx, volume * level, rate) ?: 0 else 0

    fun adjustLoop(stream: Int, sfx: Sfx, level: Float, rate: Float) {
        player?.adjust(stream, sfx, volume * level, rate)
    }

    fun stopLoop(stream: Int) {
        player?.stop(stream)
    }

    /** Plays [sfx] even while sound is off, e.g. to preview the volume. */
    fun preview(sfx: Sfx, volume: Float = this.volume) {
        player?.play(sfx, volume)
    }
}

@Composable
fun rememberGameSound(enabled: Boolean, volume: Float): GameSound {
    val container = appContainer()
    return remember(container, enabled, volume) { GameSound(container.sounds, enabled, volume) }
}

/** The game's stored options; null until they have loaded. */
@Composable
fun rememberGamePrefs(gameId: String): State<Map<String, String>?> {
    val prefs = appContainer().gamePrefs
    val flow = remember(prefs, gameId) { prefs.prefs(gameId) }
    return flow.collectAsStateWithLifecycle(initialValue = null)
}

/** Common sound options shared by every game's settings. */
data class SoundPrefs(val on: Boolean = true, val volume: Float = 0.8f) {
    companion object {
        fun from(map: Map<String, String>) = SoundPrefs(
            on = map["sound"] != "off",
            volume = map["volume"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.8f,
        )
    }
}

/** Hides the status and navigation bars while [enabled]; a swipe from the edge shows them briefly. */
@Composable
fun ImmersiveMode(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled, view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (enabled && controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (enabled) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
