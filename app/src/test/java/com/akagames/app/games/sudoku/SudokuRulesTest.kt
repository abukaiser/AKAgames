package com.akagames.app.games.sudoku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SudokuRulesTest {

    private fun isValidSolution(grid: List<Int>): Boolean {
        val units = (0 until 9).flatMap { k ->
            listOf(
                (0 until 9).map { k * 9 + it },
                (0 until 9).map { it * 9 + k },
                (0 until 9).map { (k / 3 * 3 + it / 3) * 9 + k % 3 * 3 + it % 3 },
            )
        }
        return units.all { unit -> unit.map { grid[it] }.toSet() == (1..9).toSet() }
    }

    @Test fun `generated puzzles have one solution matching the stored one, at the clue count`() {
        for (difficulty in SudokuDifficulty.entries) {
            repeat(8) { seed ->
                val s = SudokuRules.newGame(difficulty, Random(seed * 31 + difficulty.ordinal))
                assertTrue(isValidSolution(s.solution))
                val givens = s.givens.toIntArray()
                assertEquals(1, SudokuRules.countSolutions(givens))
                assertEquals(s.solution, SudokuRules.solve(givens)!!.toList())
                // Givens agree with the solution.
                assertTrue(s.givens.indices.all { s.givens[it] == 0 || s.givens[it] == s.solution[it] })
                val clues = s.givens.count { it != 0 }
                // Carving stops at the target; a few extra clues are allowed when no more can be removed.
                assertTrue("$difficulty clues $clues", clues >= difficulty.clues && clues <= difficulty.clues + 4)
            }
        }
    }

    @Test fun `seeded generation is repeatable`() {
        assertEquals(SudokuRules.newGame(SudokuDifficulty.Medium, Random(7)), SudokuRules.newGame(SudokuDifficulty.Medium, Random(7)))
    }

    @Test fun `solver detects contradictions and multiple solutions`() {
        val bad = IntArray(81).also { it[0] = 5; it[8] = 5 }
        assertFalse(SudokuRules.isConsistent(bad))
        assertNull(SudokuRules.solve(bad))
        assertEquals(0, SudokuRules.countSolutions(bad))
        assertEquals(2, SudokuRules.countSolutions(IntArray(81), limit = 2))
    }

    private fun fresh() = SudokuRules.newGame(SudokuDifficulty.Easy, Random(3))
    private fun SudokuState.firstEmpty() = givens.indexOfFirst { it == 0 }

    @Test fun `correct entry fills the cell and clears that digit from notes it sees`() {
        var s = fresh()
        val i = s.firstEmpty()
        val d = s.solution[i]
        // A note for d in another empty cell of the same row.
        val peer = (0 until 81).first { it != i && s.givens[it] == 0 && SudokuRules.row(it) == SudokuRules.row(i) }
        s = SudokuRules.toggleNotes(SudokuRules.select(s, peer))
        s = SudokuRules.enter(s, d)
        assertTrue(SudokuRules.hasNote(s, peer, d))
        s = SudokuRules.toggleNotes(SudokuRules.select(s, i))
        s = SudokuRules.enter(s, d)
        assertEquals(d, s.entries[i])
        assertEquals(0, s.mistakes)
        assertFalse(SudokuRules.hasNote(s, peer, d))
    }

    @Test fun `wrong entry counts a mistake, can be erased, and three end the round`() {
        var s = SudokuRules.select(fresh(), fresh().firstEmpty())
        val i = s.selected!!
        val wrong = (1..9).filter { it != s.solution[i] }
        s = SudokuRules.enter(s, wrong[0])
        assertTrue(s.isWrong(i))
        assertEquals(1, s.mistakes)
        s = SudokuRules.erase(s)
        assertEquals(0, s.entries[i])
        s = SudokuRules.enter(SudokuRules.enter(s, wrong[1]), wrong[2])
        assertEquals(3, s.mistakes)
        assertTrue(s.isLost)
        // Nothing changes once the round is over.
        assertEquals(s, SudokuRules.enter(s, s.solution[i]))
    }

    @Test fun `givens and correct digits can't be changed`() {
        var s = fresh()
        val given = s.givens.indexOfFirst { it != 0 }
        s = SudokuRules.select(s, given)
        assertEquals(s, SudokuRules.enter(s, (s.solution[given] % 9) + 1))
        assertEquals(s, SudokuRules.erase(s))
        val i = s.firstEmpty()
        s = SudokuRules.enter(SudokuRules.select(s, i), s.solution[i])
        assertEquals(s, SudokuRules.enter(s, (s.solution[i] % 9) + 1))
        assertEquals(s, SudokuRules.erase(s))
    }

    @Test fun `hints reveal cells, three per puzzle`() {
        var s = fresh()
        repeat(3) { s = SudokuRules.hint(s) }
        assertEquals(3, s.hintsUsed)
        assertEquals(0, s.mistakes)
        assertEquals(s, SudokuRules.hint(s))
        val revealed = s.entries.indices.count { s.givens[it] == 0 && s.entries[it] != 0 }
        assertEquals(3, revealed)
    }

    @Test fun `filling every cell solves the puzzle`() {
        var s = fresh()
        for (i in 0 until 81) if (s.givens[i] == 0) s = SudokuRules.enter(SudokuRules.select(s, i), s.solution[i])
        assertTrue(s.isSolved)
        assertTrue((1..9).all { s.placedCount(it) == 9 })
    }

    @Test fun `times are formatted`() {
        assertEquals("0:05", formatTime(5))
        assertEquals("4:07", formatTime(247))
        assertEquals("1:02:30", formatTime(3750))
    }

    @Test fun `best summary lists difficulties with a record`() {
        assertNull(SudokuGame.bestSummary(emptyMap()))
        assertEquals(
            "Best: Easy 4:07 · Hard 12:30",
            SudokuGame.bestSummary(mapOf("sudoku_easy" to 247, "sudoku_hard" to 750, "snake" to 3)),
        )
    }
}
