package com.akagames.app.games.numberslide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NumberSlideRulesTest {

    @Test fun `solved layout is 1 to 8 with the blank bottom right`() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 0), NumberSlideRules.SOLVED)
        assertTrue(NumberSlideRules.isSolved(NumberSlideRules.SOLVED))
        assertFalse(NumberSlideRules.isSolved(listOf(1, 2, 3, 4, 5, 6, 7, 0, 8)))
        assertFalse(NumberSlideRules.isSolved(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8)))
    }

    @Test fun `neighbours are orthogonal only`() {
        assertEquals(setOf(1, 3), NumberSlideRules.neighbors(0).toSet())
        assertEquals(setOf(1, 3, 5, 7), NumberSlideRules.neighbors(4).toSet())
        assertEquals(setOf(5, 7), NumberSlideRules.neighbors(8).toSet())
        assertEquals(setOf(0, 2, 4), NumberSlideRules.neighbors(1).toSet())
    }

    @Test fun `only tiles adjacent to the blank can move`() {
        // 1 2 3 / 4 _ 5 / 6 7 8
        val tiles = listOf(1, 2, 3, 4, 0, 5, 6, 7, 8)
        val legal = tiles.indices.filter { NumberSlideRules.canMove(tiles, it) }
        assertEquals(listOf(1, 3, 5, 7), legal)
        val state = SlideState(tiles)
        for (i in listOf(0, 2, 4, 6, 8)) assertNull("index $i", NumberSlideRules.move(state, i))
        assertNull(NumberSlideRules.move(state, -1))
        assertNull(NumberSlideRules.move(state, 9))
    }

    @Test fun `a legal move swaps with the blank and counts one move`() {
        val state = SlideState(listOf(1, 2, 3, 4, 5, 6, 7, 0, 8))
        val next = NumberSlideRules.move(state, 8)!!
        assertEquals(NumberSlideRules.SOLVED, next.tiles)
        assertEquals(1, next.moves)
        assertTrue(next.isSolved)
        assertNull("no moves after solving", NumberSlideRules.move(next, 7))
    }

    @Test fun `shuffled boards are valid, unsolved and solvable`() {
        repeat(2000) { seed ->
            val tiles = NumberSlideRules.shuffledBoard(Random(seed))
            assertEquals((0..8).toList(), tiles.sorted())
            assertFalse(NumberSlideRules.isSolved(tiles))
            assertTrue("seed $seed", NumberSlideRules.isSolvable(tiles))
        }
    }

    @Test fun `even short shuffles are never solved`() {
        repeat(500) { seed -> assertFalse(NumberSlideRules.isSolved(NumberSlideRules.shuffledBoard(Random(seed), steps = 2))) }
    }

    @Test fun `parity check rejects an unsolvable board`() {
        assertFalse(NumberSlideRules.isSolvable(listOf(2, 1, 3, 4, 5, 6, 7, 8, 0)))
    }

    @Test fun `shuffled boards can be solved with legal moves`() {
        repeat(20) { seed ->
            val start = SlideState(NumberSlideRules.shuffledBoard(Random(seed)))
            val path = SlideSolver.solve(start.tiles)
            assertNotNull(path)
            val end = path!!.fold(start) { s, idx -> NumberSlideRules.move(s, idx)!! }
            assertTrue(end.isSolved)
            assertEquals(path.size, end.moves)
        }
    }
}

/** Breadth-first search over board states; returns the tile indices to tap. Used by tests only. */
object SlideSolver {
    fun solve(start: List<Int>): List<Int>? {
        val parent = HashMap<List<Int>, Pair<List<Int>, Int>?>()
        parent[start] = null
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (NumberSlideRules.isSolved(cur)) {
                val taps = ArrayList<Int>()
                var node = cur
                while (true) {
                    val p = parent[node] ?: break
                    taps += p.second
                    node = p.first
                }
                return taps.reversed()
            }
            val blank = cur.indexOf(BLANK)
            for (n in NumberSlideRules.neighbors(blank)) {
                val next = cur.toMutableList().also { it[blank] = it[n]; it[n] = BLANK }
                if (next !in parent) {
                    parent[next] = cur to n
                    queue.addLast(next)
                }
            }
        }
        return null
    }
}
