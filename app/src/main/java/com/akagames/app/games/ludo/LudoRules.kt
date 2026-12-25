package com.akagames.app.games.ludo

enum class LudoMode(val id: String, val title: String, val blurb: String, val goal: Int) {
    Classic("classic", "Classic", "Bring all four tokens home. First one to do it wins.", 4),
    Quick("quick", "Quick", "One token starts on the board, and two home wins.", 2);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Classic
    }
}

data class LudoRules(
    val mode: LudoMode = LudoMode.Classic,
    /** A token may also leave its yard with a 1. */
    val leaveOnOne: Boolean = false,
    /** Two tokens of one colour on a square can't be captured. */
    val pairsSafe: Boolean = false,
)

/**
 * A game of Ludo between dice rolls and moves; never changed, only replaced. Seats are 0 until
 * [players], and [colours] is the colour (0 red, 1 green, 2 yellow, 3 blue, clockwise) of each.
 *
 * A token's place is how far it has come: [YARD], then 0 (its own start) to 50 round the board, 51 to
 * 55 up its colour's lane, and [HOME].
 */
data class LudoState(
    val rules: LudoRules,
    val colours: List<Int>,
    val tokens: List<List<Int>>,
    val turn: Int = 0,
    /** What was rolled and is still to be moved, or null when it is time to roll. */
    val die: Int? = null,
    /** Sixes rolled in a row this turn; the third ends it. */
    val sixes: Int = 0,
    /** The seats that have finished, first to last. */
    val finished: List<Int> = emptyList(),
    val isOver: Boolean = false,
    /** Counts rolls and moves, so phones can tell which one a message is about. */
    val step: Int = 0,
) {
    val players get() = colours.size

    fun homeCount(seat: Int) = tokens[seat].count { it == HOME }

    /** The tokens of whoever's turn it is that the die can move. */
    fun movable(): List<Int> {
        val d = die ?: return emptyList()
        return (0 until TOKENS).filter { canMove(turn, it, d) }
    }

    private fun canMove(seat: Int, token: Int, d: Int): Boolean {
        val to = destination(tokens[seat][token], d) ?: return false
        if (!rules.pairsSafe) return true
        val at = square(colours[seat], to) ?: return true
        // Nobody can land on two of another colour standing together, except on a safe square.
        return at in SAFE || others(seat).none { o -> tokens[o].count { square(colours[o], it) == at } >= 2 }
    }

    private fun others(seat: Int) = colours.indices.filter { it != seat }

    /** Where a token at [from] ends up with [d], or null if it can't move. */
    private fun destination(from: Int, d: Int): Int? = when {
        from == YARD -> if (d == 6 || d == 1 && rules.leaveOnOne) 0 else null
        from + d <= HOME && from != HOME -> from + d
        else -> null
    }

    /** What comes of rolling [value]. */
    fun roll(value: Int): LudoRoll {
        require(value in 1..6 && die == null && !isOver)
        val rolled = copy(die = value, sixes = if (value == 6) sixes + 1 else 0, step = step + 1)
        return when {
            rolled.sixes == 3 -> LudoRoll(rolled.passed(), LudoOutcome.ThreeSixes)
            rolled.movable().isNotEmpty() -> LudoRoll(rolled, LudoOutcome.Choose)
            value == 6 -> LudoRoll(rolled.copy(die = null), LudoOutcome.RollAgain)
            else -> LudoRoll(rolled.passed(), LudoOutcome.NoMove)
        }
    }

    /** Moves [token] by the die. */
    fun move(token: Int): LudoMove {
        val d = requireNotNull(die) { "Roll first" }
        require(canMove(turn, token, d)) { "Token $token can't move $d" }
        val from = tokens[turn][token]
        val to = destination(from, d)!!
        val at = square(colours[turn], to)
        val captured = if (at == null || at in SAFE) emptyList()
        else others(turn).flatMap { o -> tokens[o].indices.filter { square(colours[o], tokens[o][it]) == at }.map { LudoToken(o, it, tokens[o][it]) } }
        val after = tokens.mapIndexed { seat, list ->
            list.mapIndexed { i, p ->
                when {
                    seat == turn && i == token -> to
                    captured.any { it.seat == seat && it.token == i } -> YARD
                    else -> p
                }
            }
        }
        val moved = copy(tokens = after, die = null, step = step + 1)
        val done = moved.homeCount(turn) >= rules.mode.goal
        val places = if (done) finished + turn else finished
        val over = places.size >= players - 1
        val again = !done && (d == 6 || captured.isNotEmpty() || to == HOME)
        val next = when {
            over -> moved.copy(finished = places, isOver = true, sixes = 0)
            again -> moved.copy(sixes = if (d == 6) sixes else 0)
            else -> moved.copy(finished = places).passed()
        }
        return LudoMove(next, turn, token, from, to, captured, done, again)
    }

    /** The die goes to the next player still in the game. */
    private fun passed(): LudoState {
        val next = (1..players).map { (turn + it) % players }.first { it !in finished }
        return copy(turn = next, die = null, sixes = 0)
    }

    /** Ends the game where it stands: the rest are placed by how far they have come. */
    fun finishNow(): LudoState = copy(isOver = true, die = null, sixes = 0, step = step + 1)

    /** Everyone, best first. */
    fun ranking(): List<Int> =
        finished + colours.indices.filter { it !in finished }.sortedWith(compareByDescending<Int> { homeCount(it) }.thenByDescending { s -> tokens[s].sum() })

    companion object {
        const val TOKENS = 4
        const val YARD = -1
        /** The last square of the way round, before a colour's own lane. */
        const val LAST = 50
        const val HOME = 56
        const val LOOP = 52

        /** The four starts and the four stars: nobody is captured there. */
        val SAFE = setOf(0, 8, 13, 21, 26, 34, 39, 47)

        /** The square of the loop (counted from red's start) where a [colour] token at [place] stands; null off the loop. */
        fun square(colour: Int, place: Int): Int? = if (place in 0..LAST) (colour * 13 + place) % LOOP else null

        /** The colours of [players] seats: two sit across from each other. [first] is seat 0's. */
        fun colours(players: Int, first: Int = 0): List<Int> = (if (players == 2) listOf(0, 2) else List(players) { it }).map { (it + first) % 4 }

        fun new(rules: LudoRules, players: Int, first: Int = 0, starter: Int = 0): LudoState {
            require(players in 2..4)
            val yard = List(TOKENS) { if (it == 0 && rules.mode == LudoMode.Quick) 0 else YARD }
            return LudoState(rules, colours(players, first), List(players) { yard }, turn = starter)
        }
    }
}

enum class LudoOutcome { Choose, NoMove, RollAgain, ThreeSixes }

data class LudoRoll(val state: LudoState, val outcome: LudoOutcome)

data class LudoToken(val seat: Int, val token: Int, val place: Int)

/** One token's move, and everything that came of it. */
data class LudoMove(
    val state: LudoState,
    val seat: Int,
    val token: Int,
    val from: Int,
    val to: Int,
    /** Sent back to their yards, with where they stood. */
    val captured: List<LudoToken>,
    /** This was the last token its player needed. */
    val finished: Boolean,
    val again: Boolean,
) {
    val home get() = to == LudoState.HOME

    /** Leaving the yard is one hop; otherwise one for each square. */
    val hops get() = if (from == LudoState.YARD) 1 else to - from

    /** Where the token is after [hop] hops. */
    fun place(hop: Int) = if (hop <= 0) from else if (from == LudoState.YARD) to else (from + hop).coerceAtMost(to)
}

/** A game as one line of text, for saving it and for sending it to a friend's phone. */
object LudoCodec {
    fun write(s: LudoState): String = listOf(
        s.rules.mode.id, if (s.rules.leaveOnOne) 1 else 0, if (s.rules.pairsSafe) 1 else 0, s.colours.joinToString(","),
        s.tokens.flatten().joinToString(","), s.turn, s.die ?: 0, s.sixes, s.finished.joinToString(","), if (s.isOver) 1 else 0, s.step,
    ).joinToString("|")

    /** Null for anything that isn't a possible game. */
    fun read(text: String?): LudoState? = runCatching {
        val p = text!!.split('|')
        fun ints(t: String) = if (t.isEmpty()) emptyList() else t.split(',').map { it.toInt() }
        val colours = ints(p[3])
        val s = LudoState(
            LudoRules(LudoMode.entries.first { it.id == p[0] }, p[1] == "1", p[2] == "1"),
            colours, ints(p[4]).chunked(LudoState.TOKENS), p[5].toInt(), p[6].toInt().takeIf { it > 0 }, p[7].toInt(), ints(p[8]), p[9] == "1", p[10].toInt(),
        )
        val fine = colours.size in 2..4 && colours.toSet().size == colours.size && colours.all { it in 0..3 } &&
            s.tokens.size == colours.size && s.tokens.all { t -> t.size == LudoState.TOKENS && t.all { it in LudoState.YARD..LudoState.HOME } } &&
            s.turn in colours.indices && (s.die == null || s.die in 1..6) && s.sixes in 0..2 && s.step >= 0 &&
            s.finished.toSet().size == s.finished.size && s.finished.all { it in colours.indices } &&
            colours.indices.all { (it in s.finished) == (s.homeCount(it) >= s.rules.mode.goal) } &&
            (s.isOver || s.turn !in s.finished && s.finished.size < colours.size - 1 && (s.die == null || s.movable().isNotEmpty()))
        s.takeIf { fine }
    }.getOrNull()
}
