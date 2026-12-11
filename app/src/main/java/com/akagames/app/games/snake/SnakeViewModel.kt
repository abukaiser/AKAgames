package com.akagames.app.games.snake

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

data class SnakeUiState(val game: SnakeState, val newBest: Boolean = false)

class SnakeViewModel(
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    private val _state = MutableStateFlow(SnakeUiState(SnakeRules.newGame(random)))
    val state: StateFlow<SnakeUiState> = _state.asStateFlow()

    /** The single game loop. Cancelled on pause, restart, game over and when the screen is left. */
    private var loop: Job? = null

    /** Exposed for tests. */
    val isLoopRunning: Boolean get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SnakeGame.ID) }
    }

    fun start() {
        val s = _state.value.game.status
        if (s == SnakeStatus.Ready || s == SnakeStatus.Paused) {
            _state.update { it.copy(game = it.game.copy(status = SnakeStatus.Running)) }
            startLoop()
        }
    }

    fun pause() {
        if (_state.value.game.status != SnakeStatus.Running) return
        loop?.cancel()
        loop = null
        _state.update { it.copy(game = it.game.copy(status = SnakeStatus.Paused)) }
    }

    fun turn(direction: Direction) {
        if (_state.value.game.status != SnakeStatus.Running) return
        _state.update { it.copy(game = SnakeRules.queueTurn(it.game, direction)) }
    }

    fun restart() {
        loop?.cancel()
        loop = null
        _state.value = SnakeUiState(SnakeRules.newGame(random))
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch {
            while (isActive) {
                delay(SnakeRules.tickMillis(_state.value.game.score))
                val next = SnakeRules.step(_state.value.game, random)
                _state.update { it.copy(game = next) }
                if (next.isOver) {
                    onRoundEnded(next)
                    break
                }
            }
        }
    }

    private suspend fun onRoundEnded(final: SnakeState) {
        if (final.score <= 0) return
        val best = records.submitResult(SnakeGame.ID, final.score, ScoreDirection.HigherIsBetter)
        _state.update { if (it.game === final) it.copy(newBest = best) else it }
    }
}
