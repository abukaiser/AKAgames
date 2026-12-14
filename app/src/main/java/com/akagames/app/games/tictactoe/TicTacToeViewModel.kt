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

    /** The round in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val s = _state.value
        if (!s.roundActive) return null
        val values = mapOf(
            "mode" to s.mode.name,
            "cells" to s.board.cells.joinToString("") { it?.name ?: "." },
            "toMove" to s.board.toMove.name,
        )
        val marks = s.board.moveCount
        return values to (if (marks == 1) "1 mark on the board" else "$marks marks on the board")
    }

    /** Carries on with a saved round; false if [v] is not one. */
    fun resume(v: Map<String, String>): Boolean {
        val mode = TicTacToeMode.entries.firstOrNull { it.name == v["mode"] } ?: return false
        val text = v["cells"]?.takeIf { it.length == 9 } ?: return false
        val cells = text.map { c -> if (c == '.') null else Mark.entries.firstOrNull { it.name == c.toString() } ?: return false }
        val toMove = Mark.entries.firstOrNull { it.name == v["toMove"] } ?: return false
        val board = TicTacToeState(cells = cells, toMove = toMove)
        if (TicTacToeRules.findWinner(cells) != null || board.isOver) return false
        computerJob?.cancel()
        _state.value = TicTacToeUiState(mode = mode, board = board)
        val computer = _state.value.computerMark
        if (computer != null && toMove == computer) scheduleComputerMove(computer)
        return true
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
