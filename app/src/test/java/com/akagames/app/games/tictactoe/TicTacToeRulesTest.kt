package com.akagames.app.games.tictactoe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TicTacToeRulesTest {
    private val X = Mark.X
    private val O = Mark.O

    private fun board(vararg s: String): List<Mark?> =
        s.joinToString("").map { when (it) { 'X' -> X; 'O' -> O; else -> null } }

    private fun playAll(vararg moves: Int): TicTacToeState =
        moves.fold(TicTacToeState()) { s, m -> TicTacToeRules.play(s, m) ?: error("illegal move $m") }

    @Test fun `every one of the eight lines wins for X and for O`() {
        assertEquals(8, TicTacToeRules.LINES.size)
        for (line in TicTacToeRules.LINES) for (mark in Mark.entries) {
            val cells = MutableList<Mark?>(9) { null }
            line.forEach { cells[it] = mark }
            val (winner, winLine) = TicTacToeRules.findWinner(cells)!!
            assertEquals(mark, winner)
            assertEquals(line, winLine)
        }
    }

    @Test fun `X wins across the top row and the round ends with the line highlighted`() {
        // X: 0,1,2  O: 3,4
        val s = playAll(0, 3, 1, 4, 2)
        assertEquals(X, s.winner)
        assertEquals(listOf(0, 1, 2), s.winningLine)
        assertTrue(s.isOver)
        assertFalse(s.isDraw)
        assertNull("no moves after the round ends", TicTacToeRules.play(s, 5))
    }

    @Test fun `O wins on a diagonal`() {
        // X: 0,1,5  O: 2,4,6
        val s = playAll(0, 2, 1, 4, 5, 6)
        assertEquals(O, s.winner)
        assertEquals(listOf(2, 4, 6), s.winningLine)
    }

    @Test fun `full board with no line is a draw`() {
        // X O X / X O O / O X X
        val s = playAll(0, 1, 2, 4, 3, 5, 7, 6, 8)
        assertNull(s.winner)
        assertTrue(s.isDraw)
        assertTrue(s.isOver)
    }

    @Test fun `win on the ninth move is a win, not a draw`() {
        // X O X / X O O / O X X? -> construct: X wins with last move on the diagonal 0,4,8
        // X: 0,2,5,7,8? Use known sequence: X0 O1 X2 O3 X4 O5 X7 O6 X8  -> X has 0,4,8
        val s = playAll(0, 1, 2, 3, 4, 5, 7, 6, 8)
        assertEquals(X, s.winner)
        assertFalse(s.isDraw)
    }

    @Test fun `occupied and out-of-range cells are illegal`() {
        val s = playAll(4)
        assertNull(TicTacToeRules.play(s, 4))
        assertNull(TicTacToeRules.play(s, -1))
        assertNull(TicTacToeRules.play(s, 9))
    }

    @Test fun `turns alternate starting with X`() {
        val s0 = TicTacToeState()
        assertEquals(X, s0.toMove)
        val s1 = TicTacToeRules.play(s0, 0)!!
        assertEquals(O, s1.toMove)
        assertEquals(X, s1.cells[0])
    }

    @Test fun `computer takes an immediate win over a block`() {
        // O can win at 5 (3,4,5); X threatens 2 (0,1,2).
        val cells = board("XX.", "OO.", "X..")
        assertEquals(5, TicTacToeRules.computerMove(cells, O, Random(1)))
    }

    @Test fun `computer blocks an immediate loss`() {
        val cells = board("XX.", ".O.", "...")
        repeat(20) { seed -> assertEquals(2, TicTacToeRules.computerMove(cells, O, Random(seed))) }
    }

    @Test fun `computer otherwise picks a legal empty cell`() {
        val cells = board("X..", "...", "...")
        repeat(50) { seed ->
            val move = TicTacToeRules.computerMove(cells, O, Random(seed))!!
            assertNull(cells[move])
        }
        assertNull(TicTacToeRules.computerMove(board("XOX", "XOO", "OXX"), O))
    }
}
