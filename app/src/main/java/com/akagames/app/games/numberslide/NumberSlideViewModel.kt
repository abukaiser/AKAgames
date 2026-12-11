package com.akagames.app.games.numberslide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class NumberSlideUiState(val game: SlideState, val newBest: Boolean = false)

class NumberSlideViewModel(
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    private val _state = MutableStateFlow(NumberSlideUiState(SlideState(NumberSlideRules.shuffledBoard(random))))
    val state: StateFlow<NumberSlideUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { records.markPlayed(NumberSlideGame.ID) }
    }

    fun onTileTapped(index: Int) {
        val next = NumberSlideRules.move(_state.value.game, index) ?: return
        _state.update { it.copy(game = next) }
        if (next.isSolved) {
            viewModelScope.launch {
                val best = records.submitResult(NumberSlideGame.ID, next.moves, ScoreDirection.LowerIsBetter)
                _state.update { if (it.game === next) it.copy(newBest = best) else it }
            }
        }
    }

    fun restart() {
        _state.value = NumberSlideUiState(SlideState(NumberSlideRules.shuffledBoard(random)))
    }
}
