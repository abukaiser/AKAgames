package com.akagames.app.games.carrom

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * How well the computer plays. [aimError] is how far off (in degrees, one standard deviation) its hand
 * is, and [powerError] how far off its strength; [looks] is how many shots it tries out in its head.
 */
enum class CarromLevel(val label: String, val aimError: Double, val powerError: Double, internal val looks: Int, internal val maxPower: Double) {
    Easy("Easy", 3.0, 0.16, 0, 0.6),
    Medium("Medium", 1.9, 0.1, 14, 0.85),
    Hard("Hard", 0.75, 0.04, 44, 1.0),
}

/**
 * The computer player. It looks at the board as its own player sees it, lines up shots at its coins the
 * way a person does (the coin must be hit on the side away from the pocket), and on Medium and Hard
 * tries the best of them out on a copy of the board with the real [CarromWorld] physics and the real
 * [CarromReferee]. All it ever does is choose a [CarromShot]: it moves nothing itself.
 */
object CarromAi {

    private class Idea(val shot: CarromShot, val ease: Double, val target: Int, val bank: Boolean)

    /** Picks a shot for the seat whose turn it is. [cancelled] lets the caller give up early. */
    fun choose(match: CarromMatch, world: CarromWorld, level: CarromLevel, random: Random, cancelled: () -> Boolean = { false }): CarromShot {
        val board = world.seenFrom(match.side())
        // Seen from its own side, so it plays as if from the bottom.
        val targets = targets(match, board, level)
        var ideas = lineUp(board, targets, level, random).sortedByDescending { it.ease }
        val pick: CarromShot = when (level) {
            CarromLevel.Easy -> {
                // Takes one of the easier-looking shots, not always the best one.
                val good = ideas.filter { !it.bank }.take(4)
                (good.getOrNull((random.nextDouble() * random.nextDouble() * good.size).toInt()) ?: ideas.firstOrNull())?.shot
            }
            else -> {
                if (level == CarromLevel.Medium) ideas = ideas.filter { !it.bank }.ifEmpty { ideas }
                val tried = ideas.take(level.looks) + List(if (ideas.size < 6) 10 else 3) { Idea(smash(board, targets, random), 0.0, -1, false) }
                bestOf(match, world, tried, level, cancelled)
            }
        } ?: smash(board, targets, random)
        return shaky(board, pick, level, random)
    }

    /** Pieces worth aiming at, with how much each is wanted. */
    private fun targets(match: CarromMatch, board: CarromWorld, level: CarromLevel): Map<Int, Double> = buildMap {
        val rules = match.rules
        if (rules.mode == CarromMode.Freestyle) {
            for (i in 1 until Pieces.COUNT) if (board.on[i]) put(i, 0.7 + CarromRules.points(i) / 60.0)
            return@buildMap
        }
        val own = Pieces.of(match.team).filter { board.on[it] }
        for (i in own) put(i, 1.0)
        val mayTakeQueen = !rules.queenAfterFirstCoin || own.size < 9
        if (board.on[Pieces.QUEEN] && match.queen == QueenState.OnBoard && mayTakeQueen) {
            // Worth more as the player's own coins run down; Easy only goes for it when it must.
            put(Pieces.QUEEN, if (own.size <= 1) 3.0 else if (level == CarromLevel.Easy) 0.5 else 1.0 + (9 - own.size) * 0.06)
        }
    }

    /** Every reasonable straight, bank and cushion shot at [targets], with how easy each looks. */
    private fun lineUp(board: CarromWorld, targets: Map<Int, Double>, level: CarromLevel, random: Random): List<Idea> {
        val spots = if (level == CarromLevel.Hard) 17 else 9
        val low = CarromBoard.CENTRE - CarromBoard.BASE_REACH
        val shift = random.nextDouble()
        val places = (0 until spots).mapNotNull { k ->
            val x = low + CarromBoard.BASE_REACH * 2 * (k + if (k == 0) 0.0 else if (k == spots - 1) 0.0 else (shift - 0.5) * 0.5) / (spots - 1)
            CarromReferee.nearestPlace(board, 0, x)
        }.distinct()
        val out = mutableListOf<Idea>()
        val touch = CarromBoard.STRIKER_R + CarromBoard.COIN_R
        val y0 = CarromBoard.BASE_Y
        for ((coin, want) in targets) {
            val cx = board.x[coin]
            val cy = board.y[coin]
            for (p in 0..3) for ((aimX, aimY) in pocketAims(p, level)) {
                val bankCoin = aimX < 0 || aimY < 0 || aimX > CarromBoard.SIZE || aimY > CarromBoard.SIZE
                val dx = aimX - cx
                val dy = aimY - cy
                val far = hypot(dx, dy)
                if (far < 1) continue
                val ux = dx / far
                val uy = dy / far
                if (!bankCoin && !clear(board, cx, cy, aimX, aimY, CarromBoard.COIN_R, coin)) continue
                // Where the striker's middle must be when it meets the coin.
                val gx = cx - ux * touch
                val gy = cy - uy * touch
                if (gx < CarromBoard.STRIKER_R || gy < CarromBoard.STRIKER_R || gx > CarromBoard.SIZE - CarromBoard.STRIKER_R || gy > CarromBoard.SIZE - CarromBoard.STRIKER_R) continue
                for (x in places) {
                    // Straight at it, or (Hard) off one cushion.
                    val routes = if (level == CarromLevel.Hard && !bankCoin) mirrored(gx, gy) else listOf(gx to gy)
                    routes.forEachIndexed { r, (tx, ty) ->
                        val sx = tx - x
                        val sy = ty - y0
                        val d = hypot(sx, sy)
                        if (d < 2) return@forEachIndexed
                        // The direction it arrives in: the last leg of a bounce is the mirror image of the first.
                        val ax = if (r == 1 || r == 2) -sx / d else sx / d
                        val ay = if (r == 3 || r == 4) -sy / d else sy / d
                        val full = ax * ux + ay * uy
                        if (full < 0.26) return@forEachIndexed
                        if (r == 0 && !clear(board, x, y0, gx, gy, CarromBoard.STRIKER_R, coin)) return@forEachIndexed
                        val bank = r > 0 || bankCoin
                        val power = powerFor(d, far, full, bank).coerceAtMost(level.maxPower)
                        var ease = want * full * full / (1 + far / 420 + d / 900)
                        if (bank) ease *= 0.45
                        // Heading straight for a pocket itself is asking for a foul.
                        if (r == 0 && risky(gx, gy, ax, ay, full)) ease *= 0.6
                        out += Idea(CarromShot(x, atan2(sy, sx), power), ease, coin, bank)
                    }
                }
            }
        }
        return out
    }

    /** The middle of pocket [p] and, for Hard, its reflections in the cushions, for coins sent in off a cushion. */
    private fun pocketAims(p: Int, level: CarromLevel): List<Pair<Double, Double>> {
        val x = CarromBoard.pocketX[p]
        val y = CarromBoard.pocketY[p]
        if (level != CarromLevel.Hard) return listOf(x to y)
        val r = CarromBoard.COIN_R
        val far = CarromBoard.SIZE - r
        // A cushion gives back only part of the speed, so the mirror image is nearer than in a looking glass.
        val e = CarromWorld.CUSHION
        return listOf(
            x to y,
            (if (x < CarromBoard.CENTRE) far + (far - x) / e else r - (x - r) / e) to y,
            x to (if (y < CarromBoard.CENTRE) far + (far - y) / e else r - (y - r) / e),
        )
    }

    /** The point the striker must reach, and its images in the left, right, top and bottom cushions. */
    private fun mirrored(x: Double, y: Double): List<Pair<Double, Double>> {
        val r = CarromBoard.STRIKER_R
        val far = CarromBoard.SIZE - r
        val e = CarromWorld.CUSHION
        return listOf(x to y, r - (x - r) / e to y, far + (far - x) / e to y, x to r - (y - r) / e, x to far + (far - y) / e)
    }

    /** Whether a piece of radius [r] can go from one point to another without touching a piece other than [but]. */
    private fun clear(board: CarromWorld, x0: Double, y0: Double, x1: Double, y1: Double, r: Double, but: Int): Boolean {
        val dx = x1 - x0
        val dy = y1 - y0
        val len2 = dx * dx + dy * dy
        for (i in 1 until Pieces.COUNT) {
            if (i == but || !board.on[i]) continue
            val t = (((board.x[i] - x0) * dx + (board.y[i] - y0) * dy) / len2).coerceIn(0.0, 1.0)
            if (hypot(board.x[i] - x0 - dx * t, board.y[i] - y0 - dy * t) < r + CarromBoard.COIN_R - 0.5) return false
        }
        return true
    }

    private fun risky(gx: Double, gy: Double, ax: Double, ay: Double, full: Double): Boolean {
        if (full < 0.9) return false
        return (0..3).any { p ->
            val dx = CarromBoard.pocketX[p] - gx
            val dy = CarromBoard.pocketY[p] - gy
            val along = dx * ax + dy * ay
            along > 0 && kotlin.math.abs(dx * ay - dy * ax) < CarromBoard.POCKET_R
        }
    }

    /** The speed something needs now to still have [end] after [distance]. */
    private fun speedBefore(distance: Double, end: Double): Double {
        // Friction plus a little drag; worked out in short stretches.
        var v = end
        var left = distance
        while (left > 0) {
            val s = minOf(40.0, left)
            v = sqrt(v * v + 2 * (CarromWorld.FRICTION + CarromWorld.DRAG * v) * s)
            left -= s
        }
        return v
    }

    /** Enough power for the coin to reach its pocket with something in hand. */
    private fun powerFor(strikerRun: Double, coinRun: Double, full: Double, bank: Boolean): Double {
        val coin = speedBefore(coinRun, 330.0) * if (bank) 1.35 else 1.0
        val m = Pieces.mass(Pieces.STRIKER)
        val hit = coin * (m + 1) / ((1 + CarromWorld.COIN_BOUNCE) * m * full)
        return CarromWorld.powerOf(speedBefore(strikerRun, hit))
    }

    /** A hard shot into the thick of the wanted coins, for the break and for when nothing is on. */
    private fun smash(board: CarromWorld, targets: Map<Int, Double>, random: Random): CarromShot {
        val x = CarromReferee.nearestPlace(board, 0, CarromBoard.CENTRE + (random.nextDouble() * 2 - 1) * CarromBoard.BASE_REACH) ?: CarromBoard.CENTRE
        val coin = targets.keys.randomOrNull(random) ?: (1 until Pieces.COUNT).filter { board.on[it] }.randomOrNull(random)
        val tx = coin?.let { board.x[it] } ?: CarromBoard.CENTRE
        val ty = coin?.let { board.y[it] } ?: CarromBoard.CENTRE
        val off = (random.nextDouble() - 0.5) * CarromBoard.COIN_R * 1.4
        val a = atan2(ty - CarromBoard.BASE_Y, tx - x)
        return CarromShot(x, atan2(ty + off * cos(a) - CarromBoard.BASE_Y, tx - off * sin(a) - x), 0.6 + random.nextDouble() * 0.4)
    }

    private fun bestOf(match: CarromMatch, world: CarromWorld, ideas: List<Idea>, level: CarromLevel, cancelled: () -> Boolean): CarromShot? {
        val scored = ArrayList<Pair<Idea, Double>>(ideas.size)
        for (idea in ideas) {
            if (cancelled()) break
            scored += idea to worth(match, world, idea.shot, level) + idea.ease * 6
        }
        scored.sortByDescending { it.second }
        if (level != CarromLevel.Hard) return scored.firstOrNull()?.first?.shot
        // A shot that only works by a hair is no good: see how the best few do slightly off line.
        return scored.take(6).maxByOrNull { (idea, value) ->
            if (cancelled()) return@maxByOrNull value
            val slip = 0.0045
            value * 0.4 + 0.3 * worth(match, world, idea.shot.copy(angle = idea.shot.angle + slip), level) +
                0.3 * worth(match, world, idea.shot.copy(angle = idea.shot.angle - slip), level)
        }?.first?.shot
    }

    /** What a shot is worth: it is played on a copy of the board and judged by the rules. */
    private fun worth(match: CarromMatch, world: CarromWorld, shot: CarromShot, level: CarromLevel): Double {
        val w = world.copy()
        w.shoot(match.side(), shot)
        val sunk = w.settle().filterIsInstance<PhysicsEvent.Sunk>().map { it.piece }
        val verdict = CarromReferee.judge(match, w, sunk)
        val after = verdict.match
        val me = match.team
        val other = 1 - me
        var v = 0.0
        if (after.isOver) v += if (after.winner == me) 5_000.0 else if (after.winner == other) -5_000.0 else 0.0
        if (CarromCall.StrikerFoul in verdict.calls) v -= 130
        if (match.rules.mode == CarromMode.Freestyle) {
            v += (after.points[me] - match.points[me]) * 5.0
        } else {
            v += (match.left[me] - after.left[me]) * 100.0 - (match.left[other] - after.left[other]) * 95.0
            if (after.queen != match.queen) v += when (after.queen) {
                QueenState.Pending -> 70.0
                QueenState.OnBoard -> -70.0
                else -> 190.0
            }
        }
        if (verdict.again) v += 45
        if (level == CarromLevel.Hard && !after.isOver) {
            // Leaves itself something easy, or the other side nothing.
            val next = after.team
            v += (if (next == me) 14 else -14) * openCoins(after, w, next)
        }
        return v
    }

    /** How many of [team]'s coins have a clear way to a pocket. */
    private fun openCoins(match: CarromMatch, w: CarromWorld, team: Int): Double {
        val coins = if (match.rules.mode == CarromMode.Freestyle) (1 until Pieces.COUNT) else Pieces.of(team)
        return coins.count { i ->
            w.on[i] && (0..3).any { p ->
                hypot(CarromBoard.pocketX[p] - w.x[i], CarromBoard.pocketY[p] - w.y[i]) < 330 &&
                    clear(w, w.x[i], w.y[i], CarromBoard.pocketX[p], CarromBoard.pocketY[p], CarromBoard.COIN_R, i)
            }
        }.coerceAtMost(4).toDouble()
    }

    /** The chosen shot as the player's hand really makes it. */
    private fun shaky(board: CarromWorld, shot: CarromShot, level: CarromLevel, random: Random): CarromShot {
        fun gauss(): Double = sqrt(-2 * kotlin.math.ln(1 - random.nextDouble())) * cos(2 * PI * random.nextDouble())
        val x = if (CarromReferee.canPlace(board, 0, shot.x)) shot.x else CarromReferee.nearestPlace(board, 0, shot.x) ?: shot.x
        return CarromShot(
            x,
            shot.angle + Math.toRadians(level.aimError) * gauss().coerceIn(-2.5, 2.5),
            (shot.power * (1 + level.powerError * gauss())).coerceIn(0.05, level.maxPower),
        )
    }
}
