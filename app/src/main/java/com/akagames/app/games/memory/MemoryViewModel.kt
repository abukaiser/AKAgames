package com.akagames.app.games.memory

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
import kotlinx.coroutines.launch
import kotlin.random.Random

data class MemoryUiState(val game: MemoryState, val newBest: Boolean = false)

class MemoryViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    private val mismatchDelayMillis: Long = MISMATCH_DELAY_MS,
) : ViewModel() {
    private val _state = MutableStateFlow(MemoryUiState(MemoryRules.newGame(random)))
    val state: StateFlow<MemoryUiState> = _state.asStateFlow()

    private var hideJob: Job? = null

    init {
        viewModelScope.launch { records.markPlayed(MemoryMatchGame.ID) }
    }

    fun onCardTapped(index: Int) {
        val result = MemoryRules.flip(_state.value.game, index)
        if (result.outcome == FlipOutcome.Ignored) return
        _state.update { it.copy(game = result.state) }
        when (result.outcome) {
            FlipOutcome.Mismatch -> hideJob = viewModelScope.launch {
                delay(mismatchDelayMillis)
                _state.update { it.copy(game = MemoryRules.hideMismatch(it.game)) }
            }
            FlipOutcome.Match -> if (result.state.isComplete) {
                val moves = result.state.moves
                viewModelScope.launch {
                    val best = records.submitResult(MemoryMatchGame.ID, moves, ScoreDirection.LowerIsBetter)
                    _state.update { if (it.game.isComplete && it.game.moves == moves) it.copy(newBest = best) else it }
                }
            }
            else -> Unit
        }
    }

    fun restart() {
        hideJob?.cancel()
        hideJob = null
        _state.value = MemoryUiState(MemoryRules.newGame(random))
    }

    companion object {
        const val MISMATCH_DELAY_MS = 850L
    }
}
