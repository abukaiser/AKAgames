package com.akagames.app.games.tictactoe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class TicTacToeUiState(
    val mode: TicTacToeMode = TicTacToeMode.VsComputer,
    val board: TicTacToeState = TicTacToeState(),
    val computerThinking: Boolean = false,
) {
    /** The human player in "Vs Computer" mode is always X. */
    val computerMark: Mark? get() = if (mode == TicTacToeMode.VsComputer) Mark.O else null
    val roundActive: Boolean get() = board.moveCount > 0 && !board.isOver
    val canChangeMode: Boolean get() = board.moveCount == 0 || board.isOver
    val acceptsInput: Boolean get() = !board.isOver && !computerThinking
}

class TicTacToeViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    private val computerDelayMillis: Long = COMPUTER_DELAY_MS,
) : ViewModel() {
    private val _state = MutableStateFlow(TicTacToeUiState())
    val state: StateFlow<TicTacToeUiState> = _state.asStateFlow()

    private var computerJob: Job? = null

    init {
        viewModelScope.launch { records.markPlayed(TicTacToeGame.ID) }
    }

    fun setMode(mode: TicTacToeMode) {
        if (!_state.value.canChangeMode || mode == _state.value.mode) return
        computerJob?.cancel()
        _state.value = TicTacToeUiState(mode = mode)
    }

    fun onCellTapped(index: Int) {
        val current = _state.value
        if (!current.acceptsInput) return
        if (current.board.toMove == current.computerMark) return
        val next = TicTacToeRules.play(current.board, index) ?: return
        _state.value = current.copy(board = next)
        val computer = current.computerMark
        if (computer != null && !next.isOver && next.toMove == computer) scheduleComputerMove(computer)
    }

    private fun scheduleComputerMove(computer: Mark) {
        _state.update { it.copy(computerThinking = true) }
        computerJob = viewModelScope.launch {
            delay(computerDelayMillis)
            val board = _state.value.board
            val move = TicTacToeRules.computerMove(board.cells, computer, random)
            val next = move?.let { TicTacToeRules.play(board, it) } ?: board
            _state.update { it.copy(board = next, computerThinking = false) }
        }
    }

    fun restart() {
        computerJob?.cancel()
        computerJob = null
        _state.update { TicTacToeUiState(mode = it.mode) }
    }

    companion object {
        const val COMPUTER_DELAY_MS = 450L
    }
}
