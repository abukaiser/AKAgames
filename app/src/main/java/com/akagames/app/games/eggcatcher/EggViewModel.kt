package com.akagames.app.games.eggcatcher

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

data class EggUiState(val game: EggState, val newBest: Boolean = false)

class EggViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    /** Where the loop runs and what wakes it for each frame; tests pass their own clock. */
    private val frames: CoroutineContext = screenFrames(),
) : ViewModel() {
    private val _state = MutableStateFlow(EggUiState(EggRules.newGame(EggMode.A)))
    val state: StateFlow<EggUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, on leaving for the menu, after game over and with the screen. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(EggCatcherGame.ID) }
    }

    /** Starts a new round of [mode] with its countdown. */
    fun play(mode: EggMode) {
        _state.value = EggUiState(EggRules.newGame(mode))
        startLoop()
    }

    fun restart() = play(_state.value.game.mode)

    fun pause() {
        val paused = EggRules.pause(_state.value.game)
        // A round that is over keeps running until its last egg has broken, unless the app is left.
        stopLoop()
        _state.update { it.copy(game = if (paused.isOver) paused.copy(overAge = EggRules.OVER_SECONDS) else paused) }
    }

    fun resume() {
        if (_state.value.game.status != EggStatus.Paused) return
        _state.update { it.copy(game = EggRules.resume(it.game)) }
        startLoop()
    }

    /** Back to the menu: the round is dropped and nothing is left running. */
    fun leave() {
        stopLoop()
        _state.update { EggUiState(EggRules.newGame(it.game.mode)) }
    }

    fun move(lane: Lane) {
        _state.update { it.copy(game = EggRules.move(it.game, lane)) }
    }

    private fun stopLoop() {
        loop?.cancel()
        loop = null
    }

    private fun startLoop() {
        stopLoop()
        loop = viewModelScope.launch(frames) {
            var last = withFrameNanos { it }
            var owed = 0f
            while (isActive) {
                val now = withFrameNanos { it }
                // Follows the clock, not the frames, so a slow frame doesn't slow the game down. After a
                // real stall (a tenth of a second) it carries on from where it was instead of jumping.
                owed = (owed + (now - last) / 1e9f).coerceAtMost(MAX_CATCH_UP)
                last = now
                val before = _state.value.game
                var game = before
                while (owed >= EggRules.STEP) {
                    game = EggRules.step(game, random)
                    owed -= EggRules.STEP
                }
                if (game === before) continue
                _state.update { it.copy(game = game) }
                if (game.isOver && !before.isOver) save(game)
                if (game.isOver && game.overAge >= EggRules.OVER_SECONDS) break
            }
        }
    }

    /** Outside the loop, so that leaving at once can't lose the record. */
    private fun save(final: EggState) {
        if (final.score <= 0) return
        viewModelScope.launch {
            val best = records.submitResult(EggCatcherGame.recordId(final.mode), final.score, ScoreDirection.HigherIsBetter)
            _state.update { if (it.game.isOver) it.copy(newBest = best) else it }
        }
    }

    companion object {
        private const val MAX_CATCH_UP = 0.1f

        /** Once per screen frame on a phone; Robolectric's display sends frames back to back, so a 60 Hz clock there. */
        private fun screenFrames(): CoroutineContext =
            if (Build.FINGERPRINT == "robolectric") Dispatchers.Main + DelayFrames { SystemClock.uptimeMillis() }
            else AndroidUiDispatcher.Main
    }
}

/** A frame clock that ticks every 16 ms of [now]. */
internal class DelayFrames(private val now: () -> Long) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        delay(16)
        return onFrame(now() * 1_000_000L)
    }
}
