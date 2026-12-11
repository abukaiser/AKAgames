package com.akagames.app.games.snake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SnakeRulesTest {
    private val rnd = Random(7)

    private fun running(
        body: List<Cell>,
        direction: Direction,
        food: Cell? = null,
        width: Int = 10,
        height: Int = 10,
    ) = SnakeState(width, height, body, direction, food = food, status = SnakeStatus.Running)

    /** Food placed far away so it does not interfere. */
    private val farFood = Cell(9, 9)

    @Test fun `new game starts ready, centred, heading right with food on an empty cell`() {
        val s = SnakeRules.newGame(Random(1))
        assertEquals(SnakeStatus.Ready, s.status)
        assertEquals(SnakeRules.START_LENGTH, s.body.size)
        assertEquals(Direction.Right, s.direction)
        assertTrue(s.food != null && s.food !in s.body)
    }

    @Test fun `step does nothing until the round is started`() {
        val s = SnakeRules.newGame(Random(1))
        assertEquals(s, SnakeRules.step(s, rnd))
    }

    @Test fun `snake moves one cell per tick`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, farFood)
        val n = SnakeRules.step(s, rnd)
        assertEquals(listOf(Cell(6, 5), Cell(5, 5), Cell(4, 5)), n.body)
    }

    @Test fun `direct reversal is ignored`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, farFood)
        assertEquals(s, SnakeRules.queueTurn(s, Direction.Left))
        assertEquals(s, SnakeRules.queueTurn(s, Direction.Right))
    }

    @Test fun `two quick turns inside one tick cannot reverse the snake`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, farFood)
        // Up then Left before the next tick: a naive implementation would end up moving Left into the body.
        val queued = SnakeRules.queueTurn(SnakeRules.queueTurn(s, Direction.Up), Direction.Left)
        assertEquals(listOf(Direction.Up, Direction.Left), queued.pendingTurns)
        val t1 = SnakeRules.step(queued, rnd)
        assertEquals(Cell(5, 4), t1.head)
        assertEquals(Direction.Up, t1.direction)
        val t2 = SnakeRules.step(t1, rnd)
        assertEquals(Cell(4, 4), t2.head)
        assertEquals(SnakeStatus.Running, t2.status)
    }

    @Test fun `a reversal relative to a queued turn is rejected`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, farFood)
        val q = SnakeRules.queueTurn(SnakeRules.queueTurn(s, Direction.Up), Direction.Down)
        assertEquals(listOf(Direction.Up), q.pendingTurns)
    }

    @Test fun `turn queue is capped`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, farFood)
        var q = s
        listOf(Direction.Up, Direction.Left, Direction.Down, Direction.Right).forEach { q = SnakeRules.queueTurn(q, it) }
        assertEquals(SnakeRules.MAX_QUEUED_TURNS, q.pendingTurns.size)
    }

    @Test fun `hitting each wall ends the round`() {
        val cases = listOf(
            Triple(listOf(Cell(9, 5), Cell(8, 5)), Direction.Right, "right"),
            Triple(listOf(Cell(0, 5), Cell(1, 5)), Direction.Left, "left"),
            Triple(listOf(Cell(5, 0), Cell(5, 1)), Direction.Up, "top"),
            Triple(listOf(Cell(5, 9), Cell(5, 8)), Direction.Down, "bottom"),
        )
        for ((body, dir, name) in cases) {
            val n = SnakeRules.step(running(body, dir, Cell(0, 9).takeIf { it !in body } ?: Cell(9, 0)), rnd)
            assertEquals("wall $name", SnakeStatus.GameOver, n.status)
        }
    }

    @Test fun `running into the body ends the round`() {
        // Head at (5,5) moving Down into (5,6) which is part of the body.
        val body = listOf(Cell(5, 5), Cell(6, 5), Cell(6, 6), Cell(5, 6), Cell(4, 6))
        val n = SnakeRules.step(running(body, Direction.Down, farFood), rnd)
        assertEquals(SnakeStatus.GameOver, n.status)
    }

    @Test fun `moving into the cell the tail is leaving is allowed`() {
        // A 4-cell loop: head (5,5) -> (6,5) -> (6,6) -> tail (5,6). Moving Down enters the tail's cell.
        val body = listOf(Cell(5, 5), Cell(6, 5), Cell(6, 6), Cell(5, 6))
        val n = SnakeRules.step(running(body, Direction.Left, farFood).copy(pendingTurns = listOf(Direction.Down)), rnd)
        assertEquals(SnakeStatus.Running, n.status)
        assertEquals(Cell(5, 6), n.head)
    }

    @Test fun `eating grows the snake, scores, and respawns food on an empty cell`() {
        val s = running(listOf(Cell(5, 5), Cell(4, 5), Cell(3, 5)), Direction.Right, food = Cell(6, 5))
        val n = SnakeRules.step(s, rnd)
        assertEquals(4, n.body.size)
        assertEquals(1, n.score)
        assertTrue(n.food != null && n.food !in n.body)
        assertNotEquals(Cell(6, 5), n.food)
    }

    @Test fun `food only ever spawns on empty cells`() {
        val body = (0 until 10).map { Cell(it, 0) } + (0 until 10).map { Cell(9 - it, 1) }
        repeat(500) { seed ->
            val f = SnakeRules.spawnFood(10, 3, body, Random(seed))!!
            assertTrue(f !in body)
            assertEquals(2, f.y)
        }
        assertNull(SnakeRules.spawnFood(2, 1, listOf(Cell(0, 0), Cell(1, 0)), rnd))
    }

    @Test fun `filling the whole board is a win`() {
        // 3x1 board, snake fills two cells, the last free cell holds food.
        val s = running(listOf(Cell(1, 0), Cell(0, 0)), Direction.Right, food = Cell(2, 0), width = 3, height = 1)
        val n = SnakeRules.step(s, rnd)
        assertEquals(SnakeStatus.Won, n.status)
        assertNull(n.food)
        assertEquals(3, n.body.size)
    }

    @Test fun `speed increases with score and is capped`() {
        assertEquals(SnakeRules.START_TICK_MS, SnakeRules.tickMillis(0))
        assertTrue(SnakeRules.tickMillis(5) < SnakeRules.tickMillis(4))
        assertEquals(SnakeRules.MIN_TICK_MS, SnakeRules.tickMillis(1000))
        (0..300).forEach { assertTrue(SnakeRules.tickMillis(it) >= SnakeRules.MIN_TICK_MS) }
    }
}
