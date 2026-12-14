package com.akagames.app.games.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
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

    /** The game in progress, to save when you leave; null if there is none. Cards turned up but not yet matched go back face down. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val g = _state.value.game
        if (!g.hasStarted || g.isComplete) return null
        val values = mapOf(
            "symbols" to SavedGame.ints(g.cards.map { it.symbol }),
            "matched" to g.cards.joinToString("") { if (it.matched) "1" else "0" },
            "moves" to g.moves.toString(),
        )
        return values to "${g.pairsFound} of ${g.totalPairs} pairs found in ${g.moves} ${if (g.moves == 1) "move" else "moves"}"
    }

    /** Carries on with a saved game; false if [v] is not one. */
    fun resume(v: Map<String, String>): Boolean {
        val symbols = SavedGame.ints(v["symbols"]) ?: return false
        val matched = v["matched"]?.takeIf { it.length == symbols.size } ?: return false
        val moves = v["moves"]?.toIntOrNull() ?: return false
        // Every symbol in exactly one pair, and both of a pair matched or neither.
        val pairs = symbols.groupBy { it }
        if (symbols.isEmpty() || pairs.values.any { it.size != 2 }) return false
        val cards = symbols.mapIndexed { i, s -> MemoryCard(id = i, symbol = s, faceUp = matched[i] == '1', matched = matched[i] == '1') }
        if (pairs.keys.any { s -> cards.filter { it.symbol == s }.map { it.matched }.distinct().size != 1 }) return false
        hideJob?.cancel()
        _state.value = MemoryUiState(MemoryState(cards = cards, moves = moves))
        return true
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
