package com.akagames.app.games.sudoku

import java.util.Locale
import kotlin.random.Random

enum class SudokuDifficulty(val label: String, val clues: Int) {
    Easy("Easy", 40),
    Medium("Medium", 32),
    Hard("Hard", 26),
}

/**
 * One Sudoku round. Cells are indexed 0..80, row by row; 0 means empty.
 *
 * @param givens the puzzle's starting digits, which can't be changed.
 * @param solution the one solution of the puzzle.
 * @param entries the player's digits (givens included).
 * @param notes pencil marks per cell, as a 9-bit mask (bit 0 is digit 1).
 */
data class SudokuState(
    val difficulty: SudokuDifficulty,
    val givens: List<Int>,
    val solution: List<Int>,
    val entries: List<Int> = givens,
    val notes: List<Int> = List(81) { 0 },
    val selected: Int? = null,
    val notesMode: Boolean = false,
    val mistakes: Int = 0,
    val hintsUsed: Int = 0,
    /** Digits typed by the player (not givens or hints), so a fresh board counts as untouched. */
    val inputs: Int = 0,
) {
    val isSolved: Boolean get() = entries == solution
    val isLost: Boolean get() = mistakes >= SudokuRules.MAX_MISTAKES
    val isOver: Boolean get() = isSolved || isLost
    val hintsLeft: Int get() = SudokuRules.MAX_HINTS - hintsUsed

    fun isGiven(index: Int) = givens[index] != 0
    fun isWrong(index: Int) = entries[index] != 0 && entries[index] != solution[index]

    /** How many of [digit] are correctly placed; at 9 the digit is finished. */
    fun placedCount(digit: Int) = entries.indices.count { entries[it] == digit && solution[it] == digit }
}

/** Sudoku rules: generating puzzles with exactly one solution, solving, and the player's moves. */
object SudokuRules {
    const val MAX_MISTAKES = 3
    const val MAX_HINTS = 3

    fun row(i: Int) = i / 9
    fun col(i: Int) = i % 9
    fun box(i: Int) = (row(i) / 3) * 3 + col(i) / 3

    /** True when cells [a] and [b] share a row, column or 3×3 box. */
    fun sees(a: Int, b: Int) = row(a) == row(b) || col(a) == col(b) || box(a) == box(b)

    // ---------------------------------------------------------------- generating

    fun newGame(difficulty: SudokuDifficulty, random: Random): SudokuState {
        val solution = solvedGrid(random)
        val givens = carve(solution, difficulty.clues, random)
        return SudokuState(difficulty, givens.toList(), solution.toList())
    }

    /** A random complete, valid grid. */
    fun solvedGrid(random: Random): IntArray {
        val grid = IntArray(81)
        check(fill(grid, random)) { "An empty grid always has a solution" }
        return grid
    }

    /**
     * Removes digits from [solution] in random order, keeping each removal only if the puzzle still
     * has exactly one solution, until [clues] digits remain (or no more can be removed).
     */
    fun carve(solution: IntArray, clues: Int, random: Random): IntArray {
        val puzzle = solution.copyOf()
        var remaining = 81
        for (i in (0 until 81).shuffled(random)) {
            if (remaining <= clues) break
            val kept = puzzle[i]
            puzzle[i] = 0
            if (countSolutions(puzzle, limit = 2) == 1) remaining-- else puzzle[i] = kept
        }
        return puzzle
    }

    // ---------------------------------------------------------------- solving

    /** The number of solutions of [grid], counting no further than [limit]. */
    fun countSolutions(grid: IntArray, limit: Int = 2): Int {
        val work = grid.copyOf()
        if (!isConsistent(work)) return 0
        return count(work, limit)
    }

    /** The solution of [grid], or null if it has none. */
    fun solve(grid: IntArray): IntArray? {
        val work = grid.copyOf()
        if (!isConsistent(work)) return null
        return if (fill(work, random = null)) work else null
    }

    /** True if no digit repeats in any row, column or box (empty cells allowed). */
    fun isConsistent(grid: IntArray): Boolean {
        for (a in 0 until 81) {
            if (grid[a] == 0) continue
            for (b in a + 1 until 81) if (grid[a] == grid[b] && sees(a, b)) return false
        }
        return true
    }

    /** Bit mask of the digits still allowed in cell [i]. */
    private fun candidates(grid: IntArray, i: Int): Int {
        var used = 0
        val r = row(i)
        val c = col(i)
        for (k in 0 until 9) {
            used = used or bit(grid[r * 9 + k]) or bit(grid[k * 9 + c])
        }
        val br = r / 3 * 3
        val bc = c / 3 * 3
        for (dr in 0 until 3) for (dc in 0 until 3) used = used or bit(grid[(br + dr) * 9 + bc + dc])
        return ALL and used.inv()
    }

    private fun bit(d: Int) = if (d == 0) 0 else 1 shl (d - 1)

    /** The empty cell with the fewest candidates (-1 if the grid is full), and its candidate mask. */
    private fun mostConstrained(grid: IntArray): Pair<Int, Int> {
        var best = -1
        var bestMask = 0
        var bestCount = 10
        for (i in 0 until 81) {
            if (grid[i] != 0) continue
            val mask = candidates(grid, i)
            val n = Integer.bitCount(mask)
            if (n < bestCount) {
                best = i; bestMask = mask; bestCount = n
                if (n <= 1) break
            }
        }
        return best to bestMask
    }

    /** Fills [grid] in place by backtracking; digits are tried in random order when [random] is set. */
    private fun fill(grid: IntArray, random: Random?): Boolean {
        val (i, mask) = mostConstrained(grid)
        if (i < 0) return true
        val digits = (1..9).filter { mask and bit(it) != 0 }.let { if (random != null) it.shuffled(random) else it }
        for (d in digits) {
            grid[i] = d
            if (fill(grid, random)) return true
        }
        grid[i] = 0
        return false
    }

    private fun count(grid: IntArray, limit: Int): Int {
        val (i, mask) = mostConstrained(grid)
        if (i < 0) return 1
        var found = 0
        for (d in 1..9) {
            if (mask and bit(d) == 0) continue
            grid[i] = d
            found += count(grid, limit - found)
            if (found >= limit) break
        }
        grid[i] = 0
        return found
    }

    private const val ALL = 0x1FF

    // ---------------------------------------------------------------- moves

    fun select(state: SudokuState, index: Int): SudokuState =
        if (state.isOver || index !in 0 until 81) state else state.copy(selected = index)

    fun toggleNotes(state: SudokuState): SudokuState = state.copy(notesMode = !state.notesMode)

    /**
     * Puts [digit] in the selected cell: a pencil mark in notes mode, otherwise an entry. A wrong
     * entry stays (shown in red) and counts as a mistake. A correct one clears that digit's notes
     * from the cells it sees.
     */
    fun enter(state: SudokuState, digit: Int): SudokuState {
        val i = state.selected ?: return state
        if (state.isOver || digit !in 1..9 || state.isGiven(i)) return state
        if (state.entries[i] == state.solution[i]) return state // already correct; nothing to change
        if (state.notesMode) {
            if (state.entries[i] != 0) return state
            val notes = state.notes.toMutableList().also { it[i] = it[i] xor bit(digit) }
            return state.copy(notes = notes)
        }
        if (state.entries[i] == digit) return state
        val entries = state.entries.toMutableList().also { it[i] = digit }
        val correct = digit == state.solution[i]
        return state.copy(
            entries = entries,
            notes = if (correct) clearNotes(state.notes, i, digit) else state.notes,
            mistakes = state.mistakes + if (correct) 0 else 1,
            inputs = state.inputs + 1,
        )
    }

    /** Clears the selected cell's wrong entry or its notes. Givens and correct digits stay. */
    fun erase(state: SudokuState): SudokuState {
        val i = state.selected ?: return state
        if (state.isOver || state.isGiven(i) || state.entries[i] == state.solution[i]) return state
        val entries = state.entries.toMutableList().also { it[i] = 0 }
        val notes = state.notes.toMutableList().also { it[i] = 0 }
        return state.copy(entries = entries, notes = notes)
    }

    /**
     * Reveals the selected cell, or if it's already right (or nothing is selected), the first empty
     * or wrong cell. Up to [MAX_HINTS] per round.
     */
    fun hint(state: SudokuState): SudokuState {
        if (state.isOver || state.hintsLeft <= 0) return state
        val sel = state.selected
        val i = if (sel != null && state.entries[sel] != state.solution[sel]) sel
        else state.entries.indices.firstOrNull { state.entries[it] != state.solution[it] } ?: return state
        val d = state.solution[i]
        val entries = state.entries.toMutableList().also { it[i] = d }
        return state.copy(
            entries = entries,
            notes = clearNotes(state.notes, i, d),
            selected = i,
            hintsUsed = state.hintsUsed + 1,
        )
    }

    private fun clearNotes(notes: List<Int>, at: Int, digit: Int): List<Int> =
        notes.mapIndexed { j, m -> if (j == at) 0 else if (sees(at, j)) m and bit(digit).inv() else m }

    fun hasNote(state: SudokuState, index: Int, digit: Int) = state.notes[index] and bit(digit) != 0
}

/** "4:07" or "1:02:30". */
fun formatTime(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = s / 60 % 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}
