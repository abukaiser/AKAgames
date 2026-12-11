package com.akagames.app.games.numberslide

import kotlin.random.Random

/** Tiles are stored row by row; 0 is the empty space. */
data class SlideState(val tiles: List<Int>, val moves: Int = 0) {
    val blankIndex: Int get() = tiles.indexOf(BLANK)
    val isSolved: Boolean get() = NumberSlideRules.isSolved(tiles)
}

const val BLANK = 0

object NumberSlideRules {
    const val SIZE = 3
    val SOLVED: List<Int> = (1 until SIZE * SIZE).toList() + BLANK
    const val SHUFFLE_MOVES = 80

    fun isSolved(tiles: List<Int>): Boolean = tiles == SOLVED

    /** Board positions orthogonally adjacent to [index]. */
    fun neighbors(index: Int): List<Int> {
        val row = index / SIZE
        val col = index % SIZE
        return buildList {
            if (row > 0) add(index - SIZE)
            if (row < SIZE - 1) add(index + SIZE)
            if (col > 0) add(index - 1)
            if (col < SIZE - 1) add(index + 1)
        }
    }

    /** A tile can move only if it sits directly next to the empty space. */
    fun canMove(tiles: List<Int>, index: Int): Boolean =
        index in tiles.indices && tiles[index] != BLANK && index in neighbors(tiles.indexOf(BLANK))

    /** Slides the tile at [index] into the gap. Returns null for an illegal move or a solved board. */
    fun move(state: SlideState, index: Int): SlideState? {
        if (state.isSolved || !canMove(state.tiles, index)) return null
        val blank = state.blankIndex
        val tiles = state.tiles.toMutableList()
        tiles[blank] = tiles[index]
        tiles[index] = BLANK
        return SlideState(tiles, state.moves + 1)
    }

    /**
     * Builds a starting board by making random legal moves from the solved state, so every board is
     * solvable by construction. Immediate back-and-forth moves are skipped, and the result is never
     * already solved.
     */
    fun shuffledBoard(random: Random = Random.Default, steps: Int = SHUFFLE_MOVES): List<Int> {
        while (true) {
            val tiles = SOLVED.toMutableList()
            var blank = tiles.indexOf(BLANK)
            var previousBlank = -1
            repeat(steps) {
                val options = neighbors(blank).filter { it != previousBlank }
                val pick = options[random.nextInt(options.size)]
                tiles[blank] = tiles[pick]
                tiles[pick] = BLANK
                previousBlank = blank
                blank = pick
            }
            if (!isSolved(tiles)) return tiles
        }
    }

    /**
     * Parity check used by tests: on a 3×3 board a layout is solvable iff the number of inversions
     * among tiles 1..8 is even.
     */
    fun isSolvable(tiles: List<Int>): Boolean {
        val values = tiles.filter { it != BLANK }
        var inversions = 0
        for (i in values.indices) for (j in i + 1 until values.size) if (values[i] > values[j]) inversions++
        return inversions % 2 == 0
    }
}
