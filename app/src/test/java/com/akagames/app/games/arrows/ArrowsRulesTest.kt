package com.akagames.app.games.arrows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ArrowsRulesTest {
    /** Clears a level by always taking the first arrow that can leave; the taps it took. */
    private fun clear(start: ArrowsState): ArrowsState {
        var s = start
        while (!s.won) {
            val a = ArrowsRules.free(s) ?: return s
            s = (ArrowsRules.tap(s, a.head) as ArrowTap.Out).state
        }
        return s
    }

    @Test fun everyLevelIsSoundAndCanBeCleared() {
        val started = System.nanoTime()
        for (d in ArrowsDifficulty.entries) for (n in 1..60) {
            val level = ArrowsRules.level(d, n)
            val name = "${d.label} $n"
            val w = level.width
            val seen = HashSet<Int>()
            for (a in level.arrows) {
                assertTrue(name, a.length >= 2)
                for (c in a.cells) {
                    assertTrue("$name: open square", level.open[c])
                    assertTrue("$name: overlap", seen.add(c))
                }
                // Each square of an arrow is next to the one before.
                a.cells.zipWithNext { p, q -> assertEquals(name, 1, abs(p % w - q % w) + abs(p / w - q / w)) }
            }
            val open = level.open.count { it }
            assertTrue("$name: well filled (${seen.size} of $open)", seen.size >= open * 0.6f)
            val s = ArrowsState(level)
            // A puzzle: most arrows are blocked at the start.
            val grid = ArrowsRules.occupancy(s)
            val freeAtStart = level.arrows.count { ArrowsRules.canLeave(s, it, grid) }
            assertTrue("$name: $freeAtStart of ${level.arrows.size} free at the start", freeAtStart < level.arrows.size)
            assertTrue("$name can be cleared", clear(s).won)
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("making levels took $ms ms", ms < 20_000)
    }

    @Test fun levelsAreTheSameEveryTimeAndGrow() {
        assertEquals(ArrowsRules.level(ArrowsDifficulty.Normal, 7), ArrowsRules.level(ArrowsDifficulty.Normal, 7))
        val first = ArrowsRules.level(ArrowsDifficulty.Hard, 1)
        val later = ArrowsRules.level(ArrowsDifficulty.Hard, 40)
        assertTrue(later.width * later.height > first.width * first.height)
        assertEquals(ArrowsShape.Heart, ArrowsRules.level(ArrowsDifficulty.Normal, 3).shape)
        assertEquals(ArrowsShape.Square, ArrowsRules.level(ArrowsDifficulty.Normal, 4).shape)
        assertEquals(ArrowsShape.Star, ArrowsRules.level(ArrowsDifficulty.Normal, 6).shape)
        assertEquals(ArrowsShape.Cat, ArrowsRules.level(ArrowsDifficulty.Normal, 9).shape)
        assertEquals(ArrowsShape.Fish, ArrowsRules.level(ArrowsDifficulty.Normal, 15).shape)
    }

    @Test fun everyShapeComesRoundAndHangsTogether() {
        val shapes = ArrowsShape.entries.filter { it != ArrowsShape.Square }
        assertEquals(shapes.toSet(), ArrowsRules.shapeCycle.toSet())
        for (d in ArrowsDifficulty.entries) {
            val seen = (1..d.shapeEvery * shapes.size).map { ArrowsRules.shapeOf(d, it) }.toSet()
            assertEquals("$d", ArrowsShape.entries.toSet(), seen)
        }
        for (shape in shapes) for (d in ArrowsDifficulty.entries) {
            val (w, h, open) = ArrowsRules.board(d, 1, shape)
            if (shape.aspect != null) {
                // Pictures keep their proportions and are big enough to see.
                val (bw, bh) = ArrowsRules.boardSize(d, 1, shape)
                assertTrue("$shape $d $bw", bw >= ArrowsRules.PICTURE_WIDTH && bw % 2 == 1 && bh <= ArrowsRules.PICTURE_HEIGHT)
                assertTrue("$shape $d ${bw}x$bh", abs(bw.toFloat() / bh - shape.aspect!!) < 0.15f)
                assertTrue("$shape $d cut to ${w}x$h", w <= bw && h <= bh && w * 3 >= bw * 2)
            }
            val cells = open.indices.filter { open[it] }
            assertTrue("$shape $d: ${cells.size} squares", cells.size >= w * h / 3)
            // One piece: every open square can be reached from the first.
            val seen = hashSetOf(cells.first())
            val todo = ArrayDeque(listOf(cells.first()))
            while (todo.isNotEmpty()) {
                val c = todo.removeFirst()
                val x = c % w
                val y = c / w
                for ((nx, ny) in listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                    val n = ny * w + nx
                    if (nx in 0 until w && ny in 0 until h && open[n] && seen.add(n)) todo.add(n)
                }
            }
            assertEquals("$shape $d is in pieces", cells.size, seen.size)
            // Every row and column is used, so the picture fills its board.
            if (shape.aspect != null) {
                assertTrue("$shape $d", (0 until h).all { y -> (0 until w).any { open[y * w + it] } })
                assertTrue("$shape $d", (0 until w).all { x -> (0 until h).any { open[it * w + x] } })
            }
        }
    }

    @Test fun levelsAreHardAndHarderUpTheDifficulties() {
        // Over the first 30 levels: few arrows free at the start, and long chains of arrows waiting on each other
        // (rounds to clear if every free arrow left at once), longer from Easy to Hard.
        val rounds = ArrowsDifficulty.entries.associateWith { d ->
            var free = 0.0
            var total = 0.0
            for (n in 1..30) {
                val level = ArrowsRules.level(d, n)
                val (r, f) = ArrowsRules.rounds(level.arrows.map { it.cells }, level.width, level.height, level.walls, level.locks, level.ice)!!
                free += f.toDouble() / level.arrows.size
                total += r
            }
            assertTrue("$d ${free / 30}", free / 30 < 0.25)
            total / 30
        }
        assertTrue("$rounds", rounds.getValue(ArrowsDifficulty.Easy) >= 11)
        assertTrue("$rounds", rounds.getValue(ArrowsDifficulty.Normal) >= 17)
        assertTrue("$rounds", rounds.getValue(ArrowsDifficulty.Hard) >= 26)
        assertTrue("$rounds", rounds.getValue(ArrowsDifficulty.Easy) < rounds.getValue(ArrowsDifficulty.Normal))
        assertTrue("$rounds", rounds.getValue(ArrowsDifficulty.Normal) < rounds.getValue(ArrowsDifficulty.Hard))
    }

    @Test fun picturesLookLikeWhatTheyAre() {
        fun board(shape: ArrowsShape) = ArrowsRules.board(ArrowsDifficulty.Easy, 1, shape)
        fun row(shape: ArrowsShape, y: Int) = board(shape).let { (w, _, open) -> (0 until w).count { open[y * w + it] } }
        // A star: one point on top, its arms the widest row.
        val (sw, sh, _) = board(ArrowsShape.Star)
        assertEquals(1, row(ArrowsShape.Star, 0))
        assertEquals(sw, (0 until sh).maxOf { row(ArrowsShape.Star, it) })
        // A house: a door in the middle of the bottom row, with wall on both sides.
        val (hw, hh, house) = board(ArrowsShape.House)
        assertFalse(house[(hh - 1) * hw + hw / 2])
        assertTrue(house[(hh - 1) * hw + hw / 2 - 2] && house[(hh - 1) * hw + hw / 2 + 2])
        // The eaves stick out past the walls.
        assertTrue((0 until hh).maxOf { row(ArrowsShape.House, it) } > row(ArrowsShape.House, hh - 1) + 1)
        // A tree: a narrow trunk under wide branches.
        val (tw, th, _) = board(ArrowsShape.Tree)
        assertTrue(row(ArrowsShape.Tree, th - 1) <= 2 && (0 until th).maxOf { row(ArrowsShape.Tree, it) } == tw)
        // A ring has a hole in the middle.
        val (rw, rh, ring) = board(ArrowsShape.Ring)
        assertFalse(ring[rh / 2 * rw + rw / 2])
        // Eyes and windows are holes inside the picture.
        assertEquals(2, holes(ArrowsShape.Cat))
        assertEquals(1, holes(ArrowsShape.Fish))
        assertEquals(1, holes(ArrowsShape.Rocket))
        assertEquals(1, holes(ArrowsShape.Ring))
        assertEquals(0, holes(ArrowsShape.House))
        assertEquals(2, holes(ArrowsShape.Rabbit))
        assertEquals(2, holes(ArrowsShape.Owl))
        assertEquals(1, holes(ArrowsShape.Bird))
        assertEquals(0, holes(ArrowsShape.Turtle))
        assertEquals(0, holes(ArrowsShape.Bangladesh))
        // A cat has two ears on top, apart.
        val (cw, _, cat) = board(ArrowsShape.Cat)
        val top = (0 until cw).map { cat[it] }
        assertEquals(2, top.indices.count { top[it] && (it == 0 || !top[it - 1]) })
        // A fish is longer than it is tall, and so is a crown; a snowman is tall.
        for (wide in listOf(ArrowsShape.Fish, ArrowsShape.Crown)) board(wide).let { (w, h, _) -> assertTrue("$wide", w > h) }
        board(ArrowsShape.Snowman).let { (w, h, _) -> assertTrue(h > w * 3 / 2) }
        for (wide in listOf(ArrowsShape.Dog, ArrowsShape.Bird, ArrowsShape.Turtle)) board(wide).let { (w, h, _) -> assertTrue("$wide", w > h) }
        // A rabbit has two long ears on top, apart; so does an owl, with its tufts.
        for (eared in listOf(ArrowsShape.Rabbit, ArrowsShape.Owl)) {
            val (ew, _, ears) = board(eared)
            val row0 = (0 until ew).map { ears[it] }
            assertEquals("$eared", 2, row0.indices.count { row0[it] && (it == 0 || !row0[it - 1]) })
        }
        // A dog's ear is at the front (left) and its tail at the back (right), both sticking up.
        val (dw, _, dog) = board(ArrowsShape.Dog)
        assertTrue(dog.take(dw / 2).any { it } && dog.subList(dw / 2, dw).any { it })
        // Bangladesh: taller than wide, its northern tip at the top left and Teknaf at the bottom right.
        val (gw, gh, bd) = board(ArrowsShape.Bangladesh)
        assertTrue(gh > gw)
        assertTrue(bd[0] || bd[1])
        assertTrue((0 until gw).filter { bd[(gh - 1) * gw + it] }.all { it > gw / 2 })
        // A butterfly's wings are apart above and below its body.
        val (bw, bh, butterfly) = board(ArrowsShape.Butterfly)
        assertTrue(butterfly[bw / 2] || butterfly[bw + bw / 2])
        assertFalse(butterfly[(bh - 1) * bw + bw / 2 - 1])
    }

    /** How many closed areas a picture has inside it, not open to the edge (eyes, windows, the middle of a ring). */
    private fun holes(shape: ArrowsShape): Int {
        val (w, h, open) = ArrowsRules.board(ArrowsDifficulty.Easy, 1, shape)
        val seen = BooleanArray(w * h)
        var count = 0
        for (start in 0 until w * h) {
            if (open[start] || seen[start]) continue
            var edge = false
            val todo = ArrayDeque(listOf(start))
            seen[start] = true
            while (todo.isNotEmpty()) {
                val c = todo.removeFirst()
                val x = c % w
                val y = c / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) edge = true
                for ((nx, ny) in listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                    val n = ny * w + nx
                    if (nx in 0 until w && ny in 0 until h && !open[n] && !seen[n]) { seen[n] = true; todo.add(n) }
                }
            }
            if (!edge) count++
        }
        return count
    }

    @Test fun aClearArrowLeavesAndABlockedOneCostsAHeart() {
        val s = ArrowsRules.start(ArrowsDifficulty.Normal, 2)
        val grid = ArrowsRules.occupancy(s)
        val free = s.arrows.first { ArrowsRules.canLeave(s, it, grid) }
        val blocked = s.arrows.first { !ArrowsRules.canLeave(s, it, grid) }

        // Any square of the arrow will do.
        val out = ArrowsRules.tap(s, free.cells.first()) as ArrowTap.Out
        assertTrue(free.id in out.state.gone)
        assertEquals(s.left - 1, out.state.left)
        assertEquals(ArrowsRules.HEARTS, s.hearts)
        assertEquals(s.hearts, out.state.hearts)

        val bump = ArrowsRules.tap(s, blocked.head) as ArrowTap.Bumped
        assertEquals(s.hearts - 1, bump.state.hearts)
        assertEquals(s.gone, bump.state.gone)
        val (by, run) = ArrowsRules.inTheWay(s, blocked)!!
        assertEquals(by, bump.by)
        assertEquals(run, bump.run)

        // An empty square does nothing.
        val empty = (0 until s.level.width * s.level.height).firstOrNull { grid[it] < 0 }
        if (empty != null) assertTrue(ArrowsRules.tap(s, empty) is ArrowTap.Missed)
    }

    @Test fun losingEveryHeartLosesTheLevel() {
        var s = ArrowsRules.start(ArrowsDifficulty.Hard, 5)
        assertEquals(2, s.hearts)
        val grid = ArrowsRules.occupancy(s)
        val blocked = s.arrows.first { !ArrowsRules.canLeave(s, it, grid) }
        repeat(2) { s = ArrowsRules.tap(s, blocked.head).state }
        assertTrue(s.lost)
        assertTrue(s.over)
        val free = s.arrows.first { ArrowsRules.canLeave(s, it, grid) }
        assertTrue("nothing moves once it's over", ArrowsRules.tap(s, free.head) is ArrowTap.Missed)
    }

    @Test fun hintsShowAnArrowThatCanLeave() {
        assertEquals(1, ArrowsRules.start(ArrowsDifficulty.Hard, 1).hintsLeft)
        var s = ArrowsRules.start(ArrowsDifficulty.Easy, 1)
        repeat(3) {
            val (a, next) = ArrowsRules.hint(s)!!
            assertTrue(ArrowsRules.canLeave(s, a))
            assertEquals(s.hintsLeft - 1, next.hintsLeft)
            s = next
        }
        assertNull(ArrowsRules.hint(s))
        assertFalse(s.won)
        assertTrue(clear(s).won)
    }

    @Test fun arrowsSideBySideNeverShareAColour() {
        for (d in ArrowsDifficulty.entries) for (n in 1..40) {
            val level = ArrowsRules.level(d, n)
            val colour = ArrowsLook.colours(level)
            val owner = IntArray(level.width * level.height) { -1 }
            level.arrows.forEach { a -> a.cells.forEach { owner[it] = a.id } }
            for (a in level.arrows) {
                assertTrue(colour[a.id] in ArrowsLook.Dark.indices)
                for (c in a.cells) {
                    val x = c % level.width
                    val y = c / level.width
                    for ((nx, ny) in listOf(x + 1 to y, x to y + 1)) {
                        if (nx >= level.width || ny >= level.height) continue
                        val o = owner[ny * level.width + nx]
                        if (o >= 0 && o != a.id) assertTrue("$d $n: arrows ${a.id} and $o touch in one colour", colour[o] != colour[a.id])
                    }
                }
            }
            // Plenty of colours are used, not just two.
            assertTrue("$d $n", colour.toSet().size >= minOf(5, level.arrows.size))
        }
    }

    @Test fun everyHeartLeftIsAStar() {
        assertEquals(3, ArrowOutGame.starsFor(3, ArrowsDifficulty.Normal))
        assertEquals(2, ArrowOutGame.starsFor(2, ArrowsDifficulty.Normal))
        assertEquals(1, ArrowOutGame.starsFor(1, ArrowsDifficulty.Normal))
        assertEquals(3, ArrowOutGame.starsFor(2, ArrowsDifficulty.Hard))
        assertEquals(2, ArrowOutGame.starsFor(1, ArrowsDifficulty.Hard))
        val prefs = mapOf(
            ArrowOutGame.levelKey(ArrowsDifficulty.Easy) to "4",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 1) to "3",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 2) to "1",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 3) to "2",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 9) to "3",
        )
        assertEquals(6, ArrowOutGame.totalStars(prefs, ArrowsDifficulty.Easy))
        assertEquals(0, ArrowOutGame.totalStars(prefs, ArrowsDifficulty.Hard))
        assertEquals(3, ArrowOutGame.cleared(prefs))
    }

    @Test fun easyAndNormalKeepTheOldNormalAndHardProgress() {
        // Easy and Normal are the old Normal and Hard: their progress, stars and levels carry over.
        val prefs = mapOf("level_Normal" to "5", "stars_Normal_1" to "3", "level_Hard" to "8", "difficulty" to "Hard")
        assertEquals(5, ArrowOutGame.nextLevel(prefs, ArrowsDifficulty.Easy))
        assertEquals(3, ArrowOutGame.stars(prefs, ArrowsDifficulty.Easy, 1))
        assertEquals(8, ArrowOutGame.nextLevel(prefs, ArrowsDifficulty.Normal))
        assertEquals(1, ArrowOutGame.nextLevel(prefs, ArrowsDifficulty.Hard))
        assertEquals(ArrowsDifficulty.Normal, ArrowOutGame.difficulty(prefs))
    }

    @Test fun hardHasWallsLocksAndIceAndAlwaysClears() {
        var walls = 0; var locks = 0; var ice = 0
        for (n in 1..40) {
            val level = ArrowsRules.level(ArrowsDifficulty.Hard, n)
            walls += level.walls.size; locks += level.locks.size; ice += level.ice.size
            // No arrow sits on a wall.
            assertTrue(level.arrows.none { a -> a.cells.any { it in level.walls } })
            // Playing only arrows that can go, one at a time, clears the board without a bump.
            var s = ArrowsState(level)
            while (!s.won) {
                val a = ArrowsRules.free(s)
                assertNotNull("Hard $n stuck with ${s.left} left", a)
                val t = ArrowsRules.tap(s, a!!.head)
                assertTrue(t is ArrowTap.Out)
                s = t.state
            }
            assertEquals(2, s.hearts)
        }
        assertTrue("walls $walls", walls >= 40)
        assertTrue("locks $locks", locks >= 40)
        assertTrue("ice $ice", ice >= 40)
        // Easy and Normal stay as they were.
        val normal = ArrowsRules.level(ArrowsDifficulty.Normal, 9)
        assertTrue(normal.walls.isEmpty() && normal.locks.isEmpty() && normal.ice.isEmpty())
    }

    @Test fun aLockedOrFrozenArrowStaysAndCostsNoHeart() {
        val level = (1..40).map { ArrowsRules.level(ArrowsDifficulty.Hard, it) }.first { it.locks.isNotEmpty() && it.ice.isNotEmpty() }
        val s = ArrowsState(level)
        val (lockedId, keyId) = level.locks.entries.first()
        val locked = level.arrows.first { it.id == lockedId }
        assertTrue(s.locked(locked))
        val t = ArrowsRules.tap(s, locked.head)
        assertTrue(t is ArrowTap.Held)
        assertEquals(s, t.state)
        // Once the key has gone it is no longer locked.
        assertFalse(s.copy(gone = setOf(keyId)).locked(locked))
        val (frozenId, count) = level.ice.entries.first()
        val frozen = level.arrows.first { it.id == frozenId }
        assertEquals(count, s.iceLeft(frozen))
        assertTrue(ArrowsRules.tap(s, frozen.head) is ArrowTap.Held)
        val others = level.arrows.map { it.id }.filter { it != frozenId }.take(count).toSet()
        assertEquals(0, s.copy(gone = others).iceLeft(frozen))
    }
}
