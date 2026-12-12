package com.akagames.app.games.racer

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

data class RacerUiState(val game: RacerState, val newBest: Boolean = false)

class RacerViewModel(
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    private var mode = RoadMode.OneWay

    private val _state = MutableStateFlow(RacerUiState(RacerRules.newGame(height = VIEW_FIELD_HEIGHT)))
    val state: StateFlow<RacerUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, restart, crash and when the screen is left. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(HighwayDashGame.ID) }
    }

    fun start() {
        val before = _state.value.game.status
        if (before != RacerStatus.Ready && before != RacerStatus.Paused) return
        _state.update { it.copy(game = RacerRules.start(it.game)) }
        startLoop()
    }

    fun pause() {
        if (_state.value.game.status != RacerStatus.Running) return
        loop?.cancel()
        loop = null
        _state.update { it.copy(game = RacerRules.pause(it.game)) }
    }

    fun steer(dx: Float) {
        _state.update { it.copy(game = RacerRules.steer(it.game, dx)) }
    }

    fun brake(on: Boolean) {
        _state.update { it.copy(game = RacerRules.brake(it.game, on)) }
    }

    fun gas(on: Boolean) {
        _state.update { it.copy(game = RacerRules.gas(it.game, on)) }
    }

    /** Held steering from the arrows: -1 left, 1 right, 0 to let go. */
    fun steering(amount: Float) {
        _state.update { it.copy(game = RacerRules.steering(it.game, amount)) }
    }

    fun restart() {
        loop?.cancel()
        loop = null
        _state.value = RacerUiState(RacerRules.newGame(mode, VIEW_FIELD_HEIGHT))
    }

    /** The road for new rounds. A round that hasn't started yet changes at once. */
    fun configure(mode: RoadMode) {
        this.mode = mode
        if (_state.value.game.status == RacerStatus.Ready && _state.value.game.mode != mode) {
            _state.value = RacerUiState(RacerRules.newGame(mode, VIEW_FIELD_HEIGHT))
        }
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch {
            // Steps follow the clock, not the frames: a slow frame runs extra steps so the game
            // never drops into slow motion on a busy phone.
            var last = SystemClock.uptimeMillis()
            var owed = 0f
            while (isActive) {
                delay(FRAME_MS)
                val now = SystemClock.uptimeMillis()
                owed = (owed + (now - last) / 1000f).coerceAtMost(MAX_STEPS * RacerRules.STEP)
                last = now
                var next = _state.value.game
                var steps = 0
                while (owed >= RacerRules.STEP * 0.5f && steps < MAX_STEPS && !next.isOver) {
                    next = RacerRules.step(next, random)
                    owed -= RacerRules.STEP
                    steps++
                }
                _state.update { it.copy(game = next) }
                if (next.isOver) {
                    onCrash(next)
                    // Let the crash play out, then stop.
                    while (isActive && _state.value.game.crashAge < 3f) {
                        delay(FRAME_MS)
                        _state.update { it.copy(game = RacerRules.step(it.game, random)) }
                    }
                    break
                }
            }
        }
    }

    private suspend fun onCrash(final: RacerState) {
        if (final.score <= 0) return
        val best = records.submitResult(HighwayDashGame.recordId(final.mode), final.score, ScoreDirection.HigherIsBetter)
        _state.update { if (it.game.isOver) it.copy(newBest = best) else it }
    }

    companion object {
        const val FRAME_MS = 16L
        /** At most this many steps catch up in one frame. */
        const val MAX_STEPS = 6
    }
}
