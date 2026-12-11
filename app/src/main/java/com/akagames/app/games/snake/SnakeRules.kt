package com.akagames.app.games.snake

import kotlin.random.Random

enum class Direction(val dx: Int, val dy: Int) {
    Up(0, -1), Down(0, 1), Left(-1, 0), Right(1, 0);

    fun isOpposite(other: Direction): Boolean = dx == -other.dx && dy == -other.dy
}

data class Cell(val x: Int, val y: Int) {
    operator fun plus(d: Direction) = Cell(x + d.dx, y + d.dy)
}

enum class SnakeStatus { Ready, Running, Paused, GameOver, Won }

data class SnakeState(
    val width: Int,
    val height: Int,
    /** Head first. */
    val body: List<Cell>,
    /** The direction applied on the most recent tick. */
    val direction: Direction,
    /** Turns entered since the last tick, applied one per tick. */
    val pendingTurns: List<Direction> = emptyList(),
    val food: Cell?,
    val score: Int = 0,
    val status: SnakeStatus = SnakeStatus.Ready,
) {
    val head: Cell get() = body.first()
    val isOver: Boolean get() = status == SnakeStatus.GameOver || status == SnakeStatus.Won
}

object SnakeRules {
    const val GRID = 16
    const val START_LENGTH = 3
    const val MAX_QUEUED_TURNS = 2
    const val START_TICK_MS = 190L
    const val MIN_TICK_MS = 85L
    const val SPEED_UP_PER_FOOD_MS = 5L

    fun newGame(random: Random = Random.Default, width: Int = GRID, height: Int = GRID): SnakeState {
        val y = height / 2
        val headX = width / 2
        val body = (0 until START_LENGTH).map { Cell(headX - it, y) }
        return SnakeState(width, height, body, Direction.Right, food = spawnFood(width, height, body, random))
    }

    /** Milliseconds between moves: faster with each food, capped at a playable maximum speed. */
    fun tickMillis(score: Int): Long = (START_TICK_MS - score * SPEED_UP_PER_FOOD_MS).coerceAtLeast(MIN_TICK_MS)

    /**
     * Queues a turn. A turn is checked against the last queued direction (or the current heading),
     * so two quick inputs inside one tick — e.g. Up then Left while moving Right — can never reverse
     * the snake into itself. Repeats and reversals are ignored.
     */
    fun queueTurn(state: SnakeState, turn: Direction): SnakeState {
        if (state.isOver) return state
        val reference = state.pendingTurns.lastOrNull() ?: state.direction
        if (turn == reference || turn.isOpposite(reference)) return state
        if (state.pendingTurns.size >= MAX_QUEUED_TURNS) return state
        return state.copy(pendingTurns = state.pendingTurns + turn)
    }

    /** Advances one tick. Only has an effect while running. */
    fun step(state: SnakeState, random: Random = Random.Default): SnakeState {
        if (state.status != SnakeStatus.Running) return state
        val direction = state.pendingTurns.firstOrNull() ?: state.direction
        val remainingTurns = state.pendingTurns.drop(1)
        val newHead = state.head + direction
        val moved = state.copy(direction = direction, pendingTurns = remainingTurns)

        if (newHead.x !in 0 until state.width || newHead.y !in 0 until state.height) {
            return moved.copy(status = SnakeStatus.GameOver)
        }
        val eating = newHead == state.food
        // The tail moves out of the way this tick unless the snake is growing.
        val obstacles = if (eating) state.body else state.body.dropLast(1)
        if (newHead in obstacles) return moved.copy(status = SnakeStatus.GameOver)

        val body = listOf(newHead) + obstacles
        if (!eating) return moved.copy(body = body)

        val food = spawnFood(state.width, state.height, body, random)
        return moved.copy(
            body = body,
            food = food,
            score = state.score + 1,
            status = if (food == null) SnakeStatus.Won else SnakeStatus.Running,
        )
    }

    /** A uniformly random empty cell, or null when the snake fills the board. */
    fun spawnFood(width: Int, height: Int, body: List<Cell>, random: Random): Cell? {
        val occupied = body.toHashSet()
        val free = ArrayList<Cell>(width * height - occupied.size)
        for (y in 0 until height) for (x in 0 until width) {
            val c = Cell(x, y)
            if (c !in occupied) free += c
        }
        return if (free.isEmpty()) null else free[random.nextInt(free.size)]
    }
}
