package com.akagames.app.games.blocks

/**
 * Block Escape: wooden blocks on a 6×6 board slide along their length only. Slide them out of the
 * way so the red key block can leave through the gap in the right-hand side of its row.
 *
 * A level is written as 36 characters, row by row: `o` for an empty square, `A` for the red key
 * block, and another letter for each other block. A move is one block sliding any distance.
 */
data class Block(val id: Char, val row: Int, val col: Int, val length: Int, val horizontal: Boolean) {
    /** The squares it covers, as row * 6 + col. */
    val cells: List<Int> get() = List(length) { i -> if (horizontal) row * N + col + i else (row + i) * N + col }
    /** Its position along the direction it slides. */
    val position: Int get() = if (horizontal) col else row
    fun movedTo(position: Int) = if (horizontal) copy(col = position) else copy(row = position)

    companion object { const val N = 6 }
}

/** A puzzle in a pack, with the fewest moves that solve it. */
data class BlocksLevel(val pack: BlocksPack, val number: Int, val layout: String, val minMoves: Int) {
    /** Levels are counted 1.. across all packs, for saving progress. */
    val index: Int get() = BlocksLevels.all.indexOf(this)
}

enum class BlocksPack(val label: String) { Beginner("Beginner"), Easy("Easy"), Medium("Medium"), Hard("Hard"), Expert("Expert") }

data class BlocksState(
    val level: BlocksLevel,
    val blocks: List<Block>,
    val moves: Int = 0,
    /** Earlier positions, for Undo. */
    val history: List<List<Block>> = emptyList(),
) {
    val key: Block get() = blocks.first { it.id == BlocksRules.KEY }
    /** The key block has reached the exit. */
    val isSolved: Boolean get() = key.col == Block.N - key.length
}

object BlocksRules {
    const val N = Block.N
    const val KEY = 'A'
    /** The key block's row, where the exit is. */
    const val EXIT_ROW = 2

    fun parse(layout: String): List<Block> {
        require(layout.length == N * N) { "A layout has 36 squares" }
        return layout.withIndex().filter { it.value != 'o' && it.value != '.' }.groupBy({ it.value }, { it.index })
            .map { (id, cells) ->
                val rows = cells.map { it / N }.distinct()
                val horizontal = rows.size == 1
                val first = cells.min()
                Block(id, first / N, first % N, cells.size, horizontal)
            }
            .sortedBy { it.id }
    }

    fun encode(blocks: List<Block>): String {
        val grid = CharArray(N * N) { 'o' }
        for (b in blocks) for (c in b.cells) grid[c] = b.id
        return String(grid)
    }

    fun start(level: BlocksLevel) = BlocksState(level, parse(level.layout))

    private fun occupied(blocks: List<Block>, except: Char? = null): BooleanArray {
        val grid = BooleanArray(N * N)
        for (b in blocks) if (b.id != except) for (c in b.cells) grid[c] = true
        return grid
    }

    /** The positions [id] can slide to, from as far back to as far forward as it can go. */
    fun range(blocks: List<Block>, id: Char): IntRange {
        val b = blocks.first { it.id == id }
        val grid = occupied(blocks, except = id)
        fun free(p: Int) = b.movedTo(p).cells.none { grid[it] }
        var lo = b.position
        while (lo - 1 >= 0 && free(lo - 1)) lo--
        var hi = b.position
        while (hi + 1 + b.length <= N && free(hi + 1)) hi++
        return lo..hi
    }

    /** Slides block [id] to [position]; null if it can't get there or doesn't move. */
    fun move(s: BlocksState, id: Char, position: Int): BlocksState? {
        if (s.isSolved) return null
        val b = s.blocks.firstOrNull { it.id == id } ?: return null
        if (position == b.position || position !in range(s.blocks, id)) return null
        return s.copy(
            blocks = s.blocks.map { if (it.id == id) it.movedTo(position) else it },
            moves = s.moves + 1,
            history = s.history + listOf(s.blocks),
        )
    }

    fun undo(s: BlocksState): BlocksState? {
        if (s.history.isEmpty() || s.isSolved) return null
        return s.copy(blocks = s.history.last(), moves = (s.moves - 1).coerceAtLeast(0), history = s.history.dropLast(1))
    }

    fun reset(s: BlocksState) = start(s.level)

    /**
     * The shortest solution from [blocks], as (block, position) moves, or null if there is none.
     * A breadth-first search over every reachable layout; boards are small, so it's quick.
     */
    fun solve(blocks: List<Block>): List<Pair<Char, Int>>? {
        val ids = blocks.map { it.id }
        fun key(bs: List<Block>) = bs.joinToString("") { it.position.toString() }
        val startKey = key(blocks)
        val previous = HashMap<String, Triple<String, Char, Int>?>()
        val layouts = HashMap<String, List<Block>>()
        previous[startKey] = null
        layouts[startKey] = blocks
        val queue = ArrayDeque<String>()
        queue.add(startKey)
        while (queue.isNotEmpty()) {
            val k = queue.removeFirst()
            val bs = layouts.getValue(k)
            val key = bs.first { it.id == KEY }
            if (key.col == N - key.length) {
                val path = ArrayList<Pair<Char, Int>>()
                var at = k
                while (true) {
                    val p = previous[at] ?: break
                    path += p.second to p.third
                    at = p.first
                }
                return path.reversed()
            }
            for (id in ids) {
                val r = range(bs, id)
                val current = bs.first { it.id == id }.position
                for (p in r) {
                    if (p == current) continue
                    val next = bs.map { if (it.id == id) it.movedTo(p) else it }
                    val nk = key(next)
                    if (nk !in previous) {
                        previous[nk] = Triple(k, id, p)
                        layouts[nk] = next
                        queue.add(nk)
                    }
                }
            }
        }
        return null
    }

    /** The next move of a shortest solution, or null when solved or stuck. */
    fun hint(s: BlocksState): Pair<Char, Int>? = if (s.isSolved) null else solve(s.blocks)?.firstOrNull()

    /** 3 stars for the fewest moves, 2 for a few more, 1 for any solution. */
    fun stars(moves: Int, minMoves: Int): Int = when {
        moves <= minMoves -> 3
        moves <= minMoves + maxOf(3, minMoves / 2) -> 2
        else -> 1
    }
}
