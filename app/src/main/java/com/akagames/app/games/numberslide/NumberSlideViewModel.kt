package com.akagames.app.games.numberslide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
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

    /** The puzzle in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val g = _state.value.game
        if (g.moves == 0 || g.isSolved) return null
        return mapOf("tiles" to SavedGame.ints(g.tiles), "moves" to g.moves.toString()) to
            "${g.moves} ${if (g.moves == 1) "move" else "moves"} in"
    }

    /** Carries on with a saved puzzle; false if [v] is not one. */
    fun resume(v: Map<String, String>): Boolean {
        val tiles = SavedGame.ints(v["tiles"]) ?: return false
        val moves = v["moves"]?.toIntOrNull() ?: return false
        if (tiles.sorted() != NumberSlideRules.SOLVED.sorted()) return false
        _state.value = NumberSlideUiState(SlideState(tiles, moves))
        return true
    }

    fun restart() {
        _state.value = NumberSlideUiState(SlideState(NumberSlideRules.shuffledBoard(random)))
    }
}
