package com.akagames.app.games.tictactoe

import kotlin.random.Random

enum class Mark {
    X, O;

    val other: Mark get() = if (this == X) O else X
}

enum class TicTacToeMode { VsComputer, TwoPlayers }

/** Immutable board state. Cells are indexed 0..8, row by row. */
data class TicTacToeState(
    val cells: List<Mark?> = List(9) { null },
    val toMove: Mark = Mark.X,
    val winner: Mark? = null,
    val winningLine: List<Int> = emptyList(),
) {
    val isDraw: Boolean get() = winner == null && cells.all { it != null }
    val isOver: Boolean get() = winner != null || isDraw
    val moveCount: Int get() = cells.count { it != null }
}

/** Pure game rules: no Android or coroutine dependencies so they can be unit tested directly. */
object TicTacToeRules {
    val LINES: List<List<Int>> = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8), // rows
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8), // columns
        listOf(0, 4, 8), listOf(2, 4, 6), // diagonals
    )

    /** Returns the winning mark and its line, or null. */
    fun findWinner(cells: List<Mark?>): Pair<Mark, List<Int>>? {
        for (line in LINES) {
            val first = cells[line[0]] ?: continue
            if (cells[line[1]] == first && cells[line[2]] == first) return first to line
        }
        return null
    }

    fun isLegal(state: TicTacToeState, index: Int): Boolean =
        !state.isOver && index in 0..8 && state.cells[index] == null

    /** Places the current player's mark. Returns null for an illegal move. */
    fun play(state: TicTacToeState, index: Int): TicTacToeState? {
        if (!isLegal(state, index)) return null
        val cells = state.cells.toMutableList().also { it[index] = state.toMove }
        val win = findWinner(cells)
        return TicTacToeState(
            cells = cells,
            toMove = state.toMove.other,
            winner = win?.first,
            winningLine = win?.second.orEmpty(),
        )
    }

    /**
     * Basic opponent: take an immediate win, otherwise block the opponent's immediate win,
     * otherwise pick a random legal cell. Returns null when no move is available.
     */
    fun computerMove(cells: List<Mark?>, me: Mark, random: Random = Random.Default): Int? {
        val empty = cells.indices.filter { cells[it] == null }
        if (empty.isEmpty()) return null
        completingMove(cells, me)?.let { return it }
        completingMove(cells, me.other)?.let { return it }
        return empty.random(random)
    }

    /** A cell that would complete a line for [mark], if one exists. */
    private fun completingMove(cells: List<Mark?>, mark: Mark): Int? {
        for (line in LINES) {
            val marks = line.map { cells[it] }
            if (marks.count { it == mark } == 2 && marks.count { it == null } == 1) {
                return line[marks.indexOf(null)]
            }
        }
        return null
    }
}
