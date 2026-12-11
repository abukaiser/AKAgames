package com.akagames.app.games.sudoku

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

data class SudokuUiState(
    val game: SudokuState,
    val seconds: Int = 0,
    val paused: Boolean = false,
    val newBest: Boolean = false,
)

/**
 * A Sudoku round with its clock. The clock's coroutine runs only while the round is in progress
 * and not paused. It stops when the app leaves the foreground or a dialog covers the board, and
 * starts again on the next move (or when the app returns).
 */
class SudokuViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    difficulty: SudokuDifficulty = SudokuDifficulty.Easy,
) : ViewModel() {
    private val _state = MutableStateFlow(SudokuUiState(SudokuRules.newGame(difficulty, random)))
    val state: StateFlow<SudokuUiState> = _state.asStateFlow()

    private var clock: Job? = null

    init {
        viewModelScope.launch { records.markPlayed(SudokuGame.ID) }
        startClock()
    }

    /** True while the clock's coroutine is running (only during an unpaused round in progress). */
    val isClockRunning: Boolean get() = clock?.isActive == true

    private fun startClock() {
        clock?.cancel()
        clock = viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                _state.update { it.copy(seconds = it.seconds + 1) }
            }
        }
    }

    private fun stopClock() {
        clock?.cancel()
        clock = null
    }

    private fun play(change: (SudokuState) -> SudokuState) {
        val before = _state.value.game
        val after = change(before)
        _state.update { it.copy(game = after, paused = false) }
        if (after.isOver) stopClock() else if (!isClockRunning) startClock()
        if (after.isSolved && !before.isSolved) {
            val seconds = _state.value.seconds
            viewModelScope.launch {
                val best = records.submitResult(SudokuGame.recordId(after.difficulty), seconds, ScoreDirection.LowerIsBetter)
                _state.update { if (it.game === after) it.copy(newBest = best) else it }
            }
        }
    }

    fun onCellTapped(index: Int) = play { SudokuRules.select(it, index) }
    fun onDigit(digit: Int) = play { SudokuRules.enter(it, digit) }
    fun onErase() = play(SudokuRules::erase)
    fun onToggleNotes() = play(SudokuRules::toggleNotes)
    fun onHint() = play(SudokuRules::hint)

    fun pause() {
        stopClock()
        _state.update { if (it.game.isOver) it else it.copy(paused = true) }
    }

    fun resume() {
        if (_state.value.game.isOver) return
        _state.update { it.copy(paused = false) }
        if (!isClockRunning) startClock()
    }

    /** A new puzzle; [difficulty] defaults to the current one. */
    fun restart(difficulty: SudokuDifficulty = _state.value.game.difficulty) {
        _state.value = SudokuUiState(SudokuRules.newGame(difficulty, random))
        startClock()
    }
}
