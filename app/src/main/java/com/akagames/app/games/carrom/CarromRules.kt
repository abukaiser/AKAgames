package com.akagames.app.games.carrom

import kotlin.math.abs

/** The three ways to play. [id] is kept in saves and options: never change it. */
enum class CarromMode(val id: String, val title: String, val blurb: String) {
    Classic("classic", "Classic Carrom", "Clear your colour, but the red Queen must be pocketed and covered first."),
    Freestyle("freestyle", "Freestyle", "Any coin counts: black 10, white 20, red Queen 50. First to the target wins."),
    DiscPool("discpool", "Disc Pool", "Quick and simple: no Queen. The first to clear their own colour wins.");

    val hasQueen get() = this != DiscPool
    val hasColours get() = this != Freestyle

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Classic
    }
}

/** The rules that differ from house to house. The defaults are the ones most phone players know. */
data class CarromRules(
    val mode: CarromMode = CarromMode.Classic,
    /** Points to win in Freestyle. */
    val target: Int = 120,
    /** Coins put back when the striker is pocketed (Classic and Disc Pool). */
    val foulCoins: Int = 1,
    /** The Queen may only be taken once you have pocketed a coin of your own, as in tournament rules. */
    val queenAfterFirstCoin: Boolean = false,
    /** Pocketing only a rival's coin costs one of yours as well as the turn. */
    val strictColours: Boolean = false,
) {
    companion object {
        const val WHITE_POINTS = 20
        const val BLACK_POINTS = 10
        const val QUEEN_POINTS = 50

        /** Points lost in Freestyle for pocketing the striker. */
        const val FOUL_POINTS = 10
        val TARGETS = listOf(80, 120, 160)

        fun points(piece: Int) = when (piece) {
            Pieces.QUEEN -> QUEEN_POINTS
            in Pieces.WHITE -> WHITE_POINTS
            else -> BLACK_POINTS
        }
    }
}

/** Where the Queen stands in a Classic game. */
enum class QueenState {
    /** Still to be won. */
    OnBoard,

    /** Pocketed by the player at the table, who must now cover it. */
    Pending,
    CoveredBy0, CoveredBy1;

    val covered get() = this == CoveredBy0 || this == CoveredBy1
}

/** What the referee says after a shot; the most important comes first. */
enum class CarromCall {
    Win, Draw,
    StrikerFoul, QueenReturned, QueenTooEarly, QueenFirst, WrongCoin, PaidDebt,
    QueenCovered, QueenPending, Pocketed, Missed;

    val foul get() = this in StrikerFoul..WrongCoin
}

/**
 * A match between two players, or two pairs of partners. Seats 0..3 go anticlockwise round the board,
 * the way the turn does; with two players seat 1 is across the board, and with four your partner is.
 * Everything is counted by team: seats 0 and 2 are team 0 (white), seats 1 and 3 team 1 (black).
 */
data class CarromMatch(
    val rules: CarromRules,
    /** Two or four. */
    val players: Int = 2,
    /** The seat whose turn it is. */
    val turn: Int = 0,
    /** Coins of their own colour each team still has on the board (Classic and Disc Pool). */
    val left: List<Int> = listOf(9, 9),
    /** Freestyle points. */
    val points: List<Int> = listOf(0, 0),
    /** Penalty coins still to be put back, when there was nothing to put back at the time. */
    val owed: List<Int> = listOf(0, 0),
    val queen: QueenState = QueenState.OnBoard,
    val shots: Int = 0,
    /** The winning team. */
    val winner: Int? = null,
    val isOver: Boolean = false,
) {
    /** The team at the table. */
    val team get() = teamOf(turn)

    /** The seat after this one. */
    val nextTurn get() = (turn + 1) % players

    /** The side of the board [seat] shoots from (see [CarromBoard.turn]). */
    fun side(seat: Int = turn) = if (players == 2) seat * 2 else seat

    /** What to show as [team]'s score: points, or own coins pocketed. */
    fun score(team: Int) = if (rules.mode == CarromMode.Freestyle) points[team] else 9 - left[team]

    /** Board points for the winner of a coloured game: the loser's coins, and 3 for a Queen they covered. */
    fun boardPoints(): Int {
        val w = winner ?: return 0
        val queenBy = when (queen) { QueenState.CoveredBy0 -> 0; QueenState.CoveredBy1 -> 1; else -> -1 }
        return left[1 - w] + if (queenBy == w) 3 else 0
    }

    companion object {
        fun teamOf(seat: Int) = seat % 2
    }
}

/** The referee's decision about one shot. */
data class CarromVerdict(
    val match: CarromMatch,
    /** Never empty. */
    val calls: List<CarromCall>,
    /** The same player shoots again. */
    val again: Boolean,
    /** Pieces put back on the board. */
    val returned: List<Int>,
    /** Coins that count for the shooter from this shot, for the statistics. */
    val scored: Int,
)

/** The rules of play. Shared by people, the computer and the tests: there is no other way to change a match. */
object CarromReferee {

    fun newMatch(rules: CarromRules, players: Int = 2, first: Int = 0): CarromMatch {
        require(players == 2 || players == 4)
        return CarromMatch(rules, players, turn = first)
    }

    /** The striker must stand inside the end circles of [side]'s base line and touch no coin. [x] is as that player sees it. */
    fun canPlace(world: CarromWorld, side: Int, x: Double): Boolean {
        if (abs(x - CarromBoard.CENTRE) > CarromBoard.BASE_REACH + 1e-6) return false
        val (px, py) = CarromBoard.turn(x, CarromBoard.BASE_Y, side)
        return world.isFree(px, py, CarromBoard.STRIKER_R, except = Pieces.STRIKER)
    }

    /** Whether [shot] may be played by the seat whose turn it is. */
    fun isLegal(match: CarromMatch, world: CarromWorld, shot: CarromShot): Boolean =
        !match.isOver && shot.x.isFinite() && shot.angle.isFinite() && shot.power in 0.0..1.0 && canPlace(world, match.side(), shot.x)

    /** The nearest place to [x] on [side]'s base line where the striker may stand, or null if coins cover all of it. */
    fun nearestPlace(world: CarromWorld, side: Int, x: Double): Double? {
        val low = CarromBoard.CENTRE - CarromBoard.BASE_REACH
        val high = CarromBoard.CENTRE + CarromBoard.BASE_REACH
        val from = x.coerceIn(low, high)
        var d = 0.0
        while (d <= high - low) {
            if (from - d >= low && canPlace(world, side, from - d)) return from - d
            if (from + d <= high && canPlace(world, side, from + d)) return from + d
            d += 1.0
        }
        return null
    }

    /**
     * Judges a finished shot. [sunk] are the pieces that fell, in order; [world] is the board at rest,
     * and gets back whatever has to be returned.
     */
    fun judge(match: CarromMatch, world: CarromWorld, sunk: List<Int>): CarromVerdict {
        require(!match.isOver) { "The game is over" }
        world.remove(Pieces.STRIKER)
        val foul = Pieces.STRIKER in sunk
        val coins = sunk.filter { it != Pieces.STRIKER }.distinct()
        return if (match.rules.mode == CarromMode.Freestyle) freestyle(match, world, coins, foul) else colours(match, world, coins, foul)
    }

    private fun freestyle(match: CarromMatch, world: CarromWorld, coins: List<Int>, foul: Boolean): CarromVerdict {
        val me = match.team
        val points = match.points.toMutableList()
        val calls = mutableListOf<CarromCall>()
        if (foul) {
            // Nothing pocketed with the striker counts.
            coins.sortedByDescending { it == Pieces.QUEEN }.forEach(world::putNearCentre)
            points[me] = (points[me] - CarromRules.FOUL_POINTS).coerceAtLeast(0)
            calls += CarromCall.StrikerFoul
        } else {
            points[me] += coins.sumOf(CarromRules::points)
            calls += if (coins.isEmpty()) CarromCall.Missed else CarromCall.Pocketed
        }
        val empty = world.count(1 until Pieces.COUNT) == 0
        val over = points[me] >= match.rules.target || empty
        val winner = when {
            !over -> null
            points[me] >= match.rules.target -> me
            points[0] == points[1] -> null
            else -> if (points[0] > points[1]) 0 else 1
        }
        if (over) calls.add(0, if (winner == null) CarromCall.Draw else CarromCall.Win)
        val again = !foul && coins.isNotEmpty() && !over
        return CarromVerdict(
            match.copy(
                turn = if (again || over) match.turn else match.nextTurn,
                points = points,
                left = listOf(world.count(Pieces.of(0)), world.count(Pieces.of(1))),
                shots = match.shots + 1,
                winner = winner,
                isOver = over,
            ),
            calls, again, if (foul) coins else emptyList(), if (foul) 0 else coins.size,
        )
    }

    private fun colours(match: CarromMatch, world: CarromWorld, coins: List<Int>, foul: Boolean): CarromVerdict {
        val rules = match.rules
        val me = match.team
        val other = 1 - me
        val mine = coins.filter { it in Pieces.of(me) }
        val theirs = coins.filter { it in Pieces.of(other) }
        val gotQueen = Pieces.QUEEN in coins
        val calls = mutableListOf<CarromCall>()
        val returned = mutableListOf<Int>()
        val owed = match.owed.toMutableList()
        var queen = match.queen
        var again: Boolean

        fun giveBack(piece: Int) {
            world.putNearCentre(piece)
            returned += piece
        }
        fun payDebt() {
            while (owed[me] > 0) {
                val coin = Pieces.of(me).firstOrNull { !world.on[it] } ?: break
                giveBack(coin)
                owed[me]--
            }
        }
        fun loseQueen(call: CarromCall?) {
            giveBack(Pieces.QUEEN)
            queen = QueenState.OnBoard
            if (call != null) calls += call
        }

        if (foul) {
            // The turn ends, what was pocketed with the striker comes back, and a penalty with it.
            calls += CarromCall.StrikerFoul
            if (gotQueen || queen == QueenState.Pending) loseQueen(null)
            mine.forEach(::giveBack)
            owed[me] += rules.foulCoins
            payDebt()
            again = false
        } else {
            val before = Pieces.of(me).count { !world.on[it] } - mine.size
            var waiting = queen == QueenState.Pending
            if (gotQueen) {
                if (rules.queenAfterFirstCoin && before == 0) loseQueen(CarromCall.QueenTooEarly) else waiting = true
            }
            again = mine.isNotEmpty()
            if (waiting) {
                if (mine.isNotEmpty()) {
                    queen = if (me == 0) QueenState.CoveredBy0 else QueenState.CoveredBy1
                    calls += CarromCall.QueenCovered
                } else if (gotQueen) {
                    queen = QueenState.Pending
                    calls += CarromCall.QueenPending
                    again = true
                } else {
                    loseQueen(CarromCall.QueenReturned)
                }
            }
            if (theirs.isNotEmpty() && !again) {
                calls += CarromCall.WrongCoin
                if (rules.strictColours) owed[me]++
            }
            if (owed[me] > 0) {
                val had = returned.size
                payDebt()
                if (returned.size > had && !rules.strictColours) calls += CarromCall.PaidDebt
            }
        }

        // Nobody may clear their colour while the Queen is still to be covered: the last coin comes back.
        if (rules.mode.hasQueen && !queen.covered) {
            if (world.count(Pieces.of(me)) == 0) {
                giveBack(mine.lastOrNull() ?: Pieces.of(me).first)
                calls += CarromCall.QueenFirst
                again = false
            }
            if (world.count(Pieces.of(other)) == 0) giveBack(theirs.lastOrNull() ?: Pieces.of(other).first)
        }
        val left = listOf(world.count(Pieces.of(0)), world.count(Pieces.of(1)))
        val winner = if (left[me] == 0) me else if (left[other] == 0) other else null
        if (winner != null) calls += CarromCall.Win
        else if (calls.isEmpty()) calls += if (mine.isNotEmpty()) CarromCall.Pocketed else CarromCall.Missed
        calls.sortBy { it.ordinal }
        val over = winner != null
        return CarromVerdict(
            match.copy(
                turn = if (again || over) match.turn else match.nextTurn,
                left = left,
                owed = owed,
                queen = queen,
                shots = match.shots + 1,
                winner = winner,
                isOver = over,
            ),
            calls, again && !over, returned, mine.count { world.on[it].not() },
        )
    }
}
