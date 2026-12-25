package com.akagames.app.games.skypatrol

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import com.akagames.app.games.eggcatcher.DelayFrames
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

data class SkyUiState(
    val game: SkyState,
    val newBest: Boolean = false,
    /** The step before [game], and how much of a step this frame is after it (before it, below 0). */
    val before: SkyState? = null,
    val part: Float = 0f,
) {
    /** The sky as it is at this very frame, between the game's steps. */
    fun drawn(): SkyState = SkyRules.drift(before, game, part)
}

class SkyViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    /** Where the loop runs and what wakes it for each frame; tests pass their own clock. */
    private val frames: CoroutineContext = screenFrames(),
) : ViewModel() {
    private var difficulty = SkyDifficulty.Normal
    private var height = SkyRules.HEIGHT

    private val _state = MutableStateFlow(SkyUiState(SkyRules.newGame()))
    val state: StateFlow<SkyUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, restart, game over and when the screen is left. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SkyPatrolGame.ID) }
    }

    fun start() {
        val before = _state.value.game.status
        if (before != SkyStatus.Ready && before != SkyStatus.Paused) return
        _state.update { it.copy(game = SkyRules.start(it.game)) }
        startLoop()
    }

    fun pause() {
        if (_state.value.game.status != SkyStatus.Running) return
        loop?.cancel()
        loop = null
        _state.update { it.copy(game = SkyRules.pause(it.game)) }
    }

    /** A drag on the sky, already converted to field units. */
    fun moveBy(dx: Float, dy: Float) {
        _state.update { it.copy(game = SkyRules.moveBy(it.game, dx, dy)) }
    }

    /** Sets off a special bomb, if one is left. */
    fun bomb() {
        _state.update { it.copy(game = SkyRules.bomb(it.game)) }
    }

    fun restart() {
        loop?.cancel()
        loop = null
        _state.value = SkyUiState(SkyRules.newGame(difficulty, height, random.nextInt()))
    }

    /**
     * Sets the difficulty and field height for new rounds. A round that hasn't started yet is set up
     * again at once; a round in progress keeps its own until the next one.
     */
    fun configure(difficulty: SkyDifficulty, height: Float) {
        this.difficulty = difficulty
        this.height = height
        val game = _state.value.game
        if (game.status == SkyStatus.Ready && (game.difficulty != difficulty || game.height != height.coerceIn(SkyRules.HEIGHT, SkyRules.MAX_HEIGHT))) {
            _state.value = SkyUiState(SkyRules.newGame(difficulty, height, game.terrainSeed))
        }
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch(frames) {
            var last = withFrameNanos { it }
            // Time not yet played, in steps of the game.
            var owed = 0f
            while (isActive) {
                val now = withFrameNanos { it }
                // Follows the clock, not the frames, so the game runs at the same speed on every phone:
                // a slow frame plays extra steps, and a fast screen waits for the next one. After a real
                // stall it carries on from where it was instead of jumping.
                owed = (owed + (now - last) / 1e9f / SkyRules.STEP).coerceAtMost(MAX_STEPS)
                last = now
                // To the nearest step, so frames a hair early or late still get exactly one each.
                val steps = owed.roundToInt()
                owed -= steps
                var next = _state.value.game
                var before = _state.value.before
                for (i in 0 until steps) {
                    before = next
                    next = SkyRules.step(next, random)
                    if (next.isOver) break
                }
                _state.update { it.copy(game = next, before = before, part = owed) }
                if (next.isOver) {
                    onRoundEnded(next)
                    break
                }
            }
        }
    }

    private suspend fun onRoundEnded(final: SkyState) {
        if (final.score <= 0) return
        val best = records.submitResult(SkyPatrolGame.recordId(final.difficulty), final.score, ScoreDirection.HigherIsBetter)
        _state.update { if (it.game === final) it.copy(newBest = best) else it }
    }

    companion object {
        /** At most this many steps of [SkyRules.STEP] catch up in one frame. */
        private const val MAX_STEPS = 6f

        /** Once per screen frame on a phone; Robolectric's display sends frames back to back, so a 60 Hz clock there. */
        private fun screenFrames(): CoroutineContext =
            if (Build.FINGERPRINT == "robolectric") Dispatchers.Main + DelayFrames { SystemClock.uptimeMillis() }
            else AndroidUiDispatcher.Main
    }
}
