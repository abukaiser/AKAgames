package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card
import kotlin.random.Random

enum class HazariPhase { Arranging, Playing, DealOver, MatchOver }

/** One player's group on the table in a round. */
data class HazariPlay(val seat: Int, val cards: List<Card>) {
    val strength: HazariStrength get() = HazariEvaluator.strength(cards)
}

/** A finished round: the four groups in the order they were played, and who took them. */
data class HazariRoundRecord(val round: Int, val plays: List<HazariPlay>, val winner: Int) {
    val cards: List<Card> get() = plays.flatMap { it.cards }
    val points: Int get() = HazariDeck.points(cards)
}

/**
 * The result of one deal. [points] by seat (they add up to 360); for each of the four rounds, its
 * [roundWinners], the [roundPoints] its cards were worth and the [winningCodes] of the winning group
 * (public: every group is shown face up when played).
 */
data class HazariDealResult(
    val deal: Int,
    val points: List<Int>,
    val roundWinners: List<Int>,
    val roundPoints: List<Int>,
    val winningCodes: List<Int>,
) {
    /** Points [seat] took in [round]. */
    fun pointsIn(seat: Int, round: Int) = if (roundWinners[round] == seat) roundPoints[round] else 0
}

/**
 * A match of Hazari. Seats go counter-clockwise from you: 0 = you (bottom), 1 = right, 2 = top,
 * 3 = left, and [HazariRules.next] is the next seat counter-clockwise, which is also the order of
 * dealing and play.
 *
 * [hands] hold the cards each player has not played yet. [arrangements] are the locked groups
 * (null until a player presses UP); [locked] says who has, even in a view that hides the groups.
 * [table] is the current round's groups in play order; [roundWinner] is set once all four are down
 * and the round waits to be collected. [collected] is what each player has taken this deal.
 */
data class HazariState(
    val target: Int,
    val phase: HazariPhase,
    val dealNumber: Int,
    val dealer: Int,
    val hands: List<List<Card>>,
    val arrangements: List<HazariArrangement?> = List(4) { null },
    val locked: List<Boolean> = List(4) { false },
    val round: Int = 0,
    val leader: Int = -1,
    val turn: Int = -1,
    val table: List<HazariPlay> = emptyList(),
    val roundWinner: Int? = null,
    val history: List<HazariRoundRecord> = emptyList(),
    val collected: List<List<Card>> = List(4) { emptyList() },
    val scores: List<Int> = List(4) { 0 },
    val deals: List<HazariDealResult> = emptyList(),
    /** Seconds each player has to arrange (0 = no limit), so every phone shows the same timer. */
    val arrangeSeconds: Int = 0,
    /** Time spent playing this match, for the match summary. */
    val elapsedMs: Long = 0,
) {
    val lastDeal: HazariDealResult? get() = deals.lastOrNull()

    /** Cards [seat] still holds, worked out from what has been played (so it works for hidden hands). */
    fun cardsLeft(seat: Int): Int =
        HazariDeck.HAND - history.sumOf { r -> r.plays.filter { it.seat == seat }.sumOf { it.cards.size } } -
            table.filter { it.seat == seat }.sumOf { it.cards.size }

    /** Points [seat] has taken so far this deal. */
    fun dealPoints(seat: Int) = HazariDeck.points(collected[seat])

    /**
     * The winners of a finished match: the highest score at or over the target. When two or more
     * players share that score, they share the win.
     */
    val winners: List<Int>
        get() {
            if (phase != HazariPhase.MatchOver) return emptyList()
            val top = scores.max()
            return scores.indices.filter { scores[it] == top }
        }
}

/**
 * The rules of Hazari, with no screen code. Every function returns the next state, or the same
 * state object unchanged when the move is not allowed, so callers can detect an illegal move with ===.
 */
object HazariRules {
    const val YOU = 0
    const val DEFAULT_TARGET = 1000
    val TARGETS = listOf(500, 1000)
    const val ROUNDS = 4

    /** The next seat counter-clockwise: the order of dealing and play. */
    fun next(seat: Int) = (seat + 1) % 4

    fun newMatch(random: Random, target: Int = DEFAULT_TARGET, arrangeSeconds: Int = 0, dealer: Int = random.nextInt(4)): HazariState {
        val empty = HazariState(target, HazariPhase.Arranging, 0, dealer, List(4) { emptyList() }, arrangeSeconds = arrangeSeconds)
        return deal(empty, dealer, random)
    }

    /**
     * Shuffles a full deck and deals it one card at a time, counter-clockwise, starting with the
     * player after the dealer: 13 different cards each.
     */
    fun deal(base: HazariState, dealer: Int, random: Random): HazariState {
        val deck = HazariDeck.shuffled(random)
        val hands = List(4) { mutableListOf<Card>() }
        deck.forEachIndexed { i, card -> hands[(dealer + 1 + i) % 4] += card }
        return base.copy(
            phase = HazariPhase.Arranging,
            dealNumber = base.dealNumber + 1,
            dealer = dealer,
            hands = hands,
            arrangements = List(4) { null },
            locked = List(4) { false },
            round = 0,
            leader = -1,
            turn = -1,
            table = emptyList(),
            roundWinner = null,
            history = emptyList(),
            collected = List(4) { emptyList() },
        )
    }

    /**
     * [seat] presses UP with [arrangement]. It must use exactly the seat's 13 cards in groups of
     * 3, 3, 3 and 4, each no stronger than the one before. Once all four have locked, round 1
     * starts with the player after the dealer.
     */
    fun lock(state: HazariState, seat: Int, arrangement: HazariArrangement): HazariState {
        if (state.phase != HazariPhase.Arranging || seat !in 0..3 || state.locked[seat]) return state
        if (!HazariArrangements.isValid(state.hands[seat], arrangement)) return state
        val arrangements = state.arrangements.toMutableList().also { it[seat] = arrangement }
        val locked = state.locked.toMutableList().also { it[seat] = true }
        val all = locked.all { it }
        val leader = next(state.dealer)
        return state.copy(
            arrangements = arrangements,
            locked = locked,
            phase = if (all) HazariPhase.Playing else HazariPhase.Arranging,
            leader = if (all) leader else -1,
            turn = if (all) leader else -1,
        )
    }

    /** The group [seat] plays this round. */
    fun groupFor(state: HazariState, seat: Int): List<Card>? = state.arrangements[seat]?.groups?.getOrNull(state.round)

    /** True if [seat] is the one to play now. */
    fun canPlay(state: HazariState, seat: Int) =
        state.phase == HazariPhase.Playing && state.roundWinner == null && state.turn == seat && groupFor(state, seat) != null

    /**
     * [seat] plays its group for this round. Each player plays once per round, in turn; after the
     * fourth group the round's winner is decided and the round waits for [collect].
     */
    fun play(state: HazariState, seat: Int): HazariState {
        if (!canPlay(state, seat)) return state
        if (state.table.any { it.seat == seat }) return state
        val group = groupFor(state, seat)!!
        val hands = state.hands.toMutableList().also { it[seat] = it[seat] - group.toSet() }
        val table = state.table + HazariPlay(seat, group)
        val complete = table.size == 4
        return state.copy(
            hands = hands,
            table = table,
            turn = if (complete) -1 else next(seat),
            roundWinner = if (complete) roundWinner(table) else null,
        )
    }

    /**
     * The strongest group wins. When groups tie, the one played last of them wins.
     */
    fun roundWinner(plays: List<HazariPlay>): Int {
        require(plays.isNotEmpty())
        var best = HazariStrength.NONE
        var winner = -1
        for (p in plays) {
            val s = p.strength
            if (s >= best) { best = s; winner = p.seat }
        }
        return winner
    }

    /** Which play is currently winning (for highlighting); the same tie rule as [roundWinner]. */
    fun leadingPlay(plays: List<HazariPlay>): HazariPlay? = if (plays.isEmpty()) null else plays.last { it.seat == roundWinner(plays) }

    /**
     * Gives the round's cards to its winner, who leads the next round. After round 4, the deal is scored.
     */
    fun collect(state: HazariState): HazariState {
        val winner = state.roundWinner ?: return state
        if (state.table.size != 4) return state
        val collected = state.collected.toMutableList().also { it[winner] = it[winner] + state.table.flatMap { p -> p.cards } }
        val record = HazariRoundRecord(state.round, state.table, winner)
        val s = state.copy(
            collected = collected,
            history = state.history + record,
            table = emptyList(),
            roundWinner = null,
        )
        return if (state.round < ROUNDS - 1) {
            s.copy(round = state.round + 1, leader = winner, turn = winner)
        } else {
            scoreDeal(s.copy(turn = -1))
        }
    }

    /** Adds each player's points for the deal (always 360 in all) and ends the match once someone reaches the target. */
    fun scoreDeal(state: HazariState): HazariState {
        val points = List(4) { HazariDeck.points(state.collected[it]) }
        check(points.sum() == HazariDeck.TOTAL_POINTS) { "A deal must hand out ${HazariDeck.TOTAL_POINTS} points, not ${points.sum()}" }
        check(state.collected.flatten().toSet().size == HazariDeck.SIZE) { "Every card must be collected exactly once" }
        val scores = List(4) { state.scores[it] + points[it] }
        val result = HazariDealResult(
            deal = state.dealNumber,
            points = points,
            roundWinners = state.history.map { it.winner },
            roundPoints = state.history.map { it.points },
            winningCodes = state.history.map { r -> r.plays.first { it.seat == r.winner }.strength.code },
        )
        val over = scores.any { it >= state.target }
        return state.copy(
            scores = scores,
            deals = state.deals + result,
            phase = if (over) HazariPhase.MatchOver else HazariPhase.DealOver,
            turn = -1,
        )
    }

    /** The next deal; the deal passes to the next player counter-clockwise. */
    fun nextDeal(state: HazariState, random: Random): HazariState {
        if (state.phase != HazariPhase.DealOver) return state
        return deal(state, next(state.dealer), random)
    }
}
