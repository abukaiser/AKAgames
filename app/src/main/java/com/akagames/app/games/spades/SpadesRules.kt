package com.akagames.app.games.spades

import kotlin.random.Random

enum class Suit(val symbol: String, val label: String, val red: Boolean) {
    Clubs("♣", "clubs", false),
    Diamonds("♦", "diamonds", true),
    Hearts("♥", "hearts", true),
    Spades("♠", "spades", false),
}

/** A playing card; [rank] runs 2..14, where 11..14 are jack, queen, king and ace. */
data class Card(val suit: Suit, val rank: Int) {
    val rankLabel: String get() = when (rank) { 11 -> "J"; 12 -> "Q"; 13 -> "K"; 14 -> "A"; else -> rank.toString() }
    val spokenName: String get() = when (rank) { 11 -> "jack"; 12 -> "queen"; 13 -> "king"; 14 -> "ace"; else -> rank.toString() } + " of ${suit.label}"
    override fun toString() = "$rankLabel${suit.symbol}"
}

enum class SpadesPhase { Bidding, Playing, HandOver, GameOver }

/**
 * House rules, chosen in Rule settings before a game. [overtricks]: each extra trick (a bag) scores a
 * point. [bagPenalty]: every 10 bags costs 100 points. [breakSpades]: spades can't be led until broken.
 */
data class SpadesHouseRules(
    val bagPenalty: Boolean = true,
    val overtricks: Boolean = true,
    val nilBonus: Int = SpadesRules.NIL_POINTS,
    val breakSpades: Boolean = true,
)

/** The scoring of one finished hand, for each team (0 = you and North, 1 = West and East). */
data class HandResult(val bids: List<Int>, val tricks: List<Int>, val points: List<Int>, val bagPenalty: List<Boolean>)

/**
 * A game of Spades. Seats: 0 = you (South), 1 = West, 2 = North (your partner), 3 = East; play goes
 * 0 → 1 → 2 → 3. Seats 0 and 2 are team 0; seats 1 and 3 are team 1.
 */
data class SpadesState(
    val target: Int,
    val phase: SpadesPhase,
    val hands: List<List<Card>>,
    val dealer: Int,
    val turn: Int,
    /** null until the seat has bid; 0 is Nil. */
    val bids: List<Int?> = List(4) { null },
    val tricksWon: List<Int> = List(4) { 0 },
    /** The current trick in play order: who played what. */
    val trick: List<Pair<Int, Card>> = emptyList(),
    val spadesBroken: Boolean = false,
    /** Every card played this hand, for the computer players' card counting. */
    val played: Set<Card> = emptySet(),
    val scores: List<Int> = listOf(0, 0),
    val bags: List<Int> = listOf(0, 0),
    val handNumber: Int = 1,
    val lastHand: HandResult? = null,
    /** The last completed trick's winner, shown briefly before the trick is cleared. */
    val trickWinner: Int? = null,
    val house: SpadesHouseRules = SpadesHouseRules(),
) {
    /** True when four cards are down and the trick waits to be collected. */
    val trickComplete: Boolean get() = trick.size == 4
    val winner: Int? get() = if (phase != SpadesPhase.GameOver) null else if (scores[0] > scores[1]) 0 else 1
}

object SpadesRules {
    const val YOU = 0
    val TARGETS = listOf(200, 300, 500)
    const val DEFAULT_TARGET = 300
    /** A team at or below this score loses at once. */
    const val LOSING_SCORE = -200
    const val NIL_POINTS = 100
    val NIL_BONUSES = listOf(50, 100, 200)
    const val BAG_LIMIT = 10
    const val BAG_PENALTY = 100

    fun team(seat: Int) = seat % 2
    fun partner(seat: Int) = (seat + 2) % 4
    fun next(seat: Int) = (seat + 1) % 4

    fun deck(): List<Card> = Suit.entries.flatMap { s -> (2..14).map { Card(s, it) } }

    /** Display order: spades, hearts, clubs, diamonds (alternating colours), high to low. */
    private val displayOrder = listOf(Suit.Spades, Suit.Hearts, Suit.Clubs, Suit.Diamonds)
    fun sortHand(hand: List<Card>) = hand.sortedWith(compareBy<Card> { displayOrder.indexOf(it.suit) }.thenByDescending { it.rank })

    /** A new game; the dealer is random and bidding starts on the dealer's left. */
    fun newGame(random: Random, target: Int = DEFAULT_TARGET, house: SpadesHouseRules = SpadesHouseRules()): SpadesState {
        val dealer = random.nextInt(4)
        return deal(SpadesState(target, SpadesPhase.Bidding, List(4) { emptyList() }, dealer, next(dealer), house = house), dealer, random)
    }

    private fun deal(base: SpadesState, dealer: Int, random: Random): SpadesState {
        val cards = deck().shuffled(random)
        return base.copy(
            phase = SpadesPhase.Bidding,
            hands = List(4) { seat -> sortHand(cards.subList(seat * 13, seat * 13 + 13)) },
            dealer = dealer,
            turn = next(dealer),
            bids = List(4) { null },
            tricksWon = List(4) { 0 },
            trick = emptyList(),
            spadesBroken = false,
            played = emptySet(),
            trickWinner = null,
        )
    }

    /** Records [seat]'s bid (0 = Nil). After the fourth bid, the player left of the dealer leads. */
    fun bid(state: SpadesState, seat: Int, bid: Int): SpadesState {
        if (state.phase != SpadesPhase.Bidding || state.turn != seat || bid !in 0..13) return state
        val bids = state.bids.toMutableList().also { it[seat] = bid }
        val done = bids.all { it != null }
        return state.copy(
            bids = bids,
            turn = if (done) next(state.dealer) else next(seat),
            phase = if (done) SpadesPhase.Playing else SpadesPhase.Bidding,
        )
    }

    /**
     * The cards [seat] may play now: follow the led suit if possible. When leading, spades are only
     * allowed once broken, unless the hand holds nothing else.
     */
    fun legalCards(state: SpadesState, seat: Int): List<Card> {
        if (state.phase != SpadesPhase.Playing || state.turn != seat || state.trickComplete) return emptyList()
        val hand = state.hands[seat]
        val led = state.trick.firstOrNull()?.second?.suit
        if (led != null) {
            val following = hand.filter { it.suit == led }
            return following.ifEmpty { hand }
        }
        if (state.spadesBroken || !state.house.breakSpades) return hand
        return hand.filter { it.suit != Suit.Spades }.ifEmpty { hand }
    }

    /** The seat currently winning [trick]: the highest spade, otherwise the highest card of the led suit. */
    fun currentWinner(trick: List<Pair<Int, Card>>): Int? {
        if (trick.isEmpty()) return null
        val led = trick.first().second.suit
        return trick.maxWith(compareBy<Pair<Int, Card>> { (_, c) -> if (c.suit == Suit.Spades) 2 else if (c.suit == led) 1 else 0 }.thenBy { it.second.rank }).first
    }

    /** Whether [card] would beat the cards already in [trick]. */
    fun beats(trick: List<Pair<Int, Card>>, card: Card): Boolean {
        if (trick.isEmpty()) return true
        return currentWinner(trick + (-1 to card)) == -1
    }

    /** [seat] plays [card]. When it is the fourth card, the trick waits for [collectTrick]. */
    fun play(state: SpadesState, seat: Int, card: Card): SpadesState {
        if (card !in legalCards(state, seat)) return state
        val hands = state.hands.toMutableList().also { it[seat] = it[seat] - card }
        val trick = state.trick + (seat to card)
        return state.copy(
            hands = hands,
            trick = trick,
            played = state.played + card,
            spadesBroken = state.spadesBroken || card.suit == Suit.Spades,
            turn = if (trick.size == 4) -1 else next(seat),
            trickWinner = if (trick.size == 4) currentWinner(trick) else null,
        )
    }

    /** Gives the complete trick to its winner, who leads next; the last trick of a hand scores it. */
    fun collectTrick(state: SpadesState): SpadesState {
        if (!state.trickComplete) return state
        val winner = currentWinner(state.trick)!!
        val tricks = state.tricksWon.toMutableList().also { it[winner]++ }
        val s = state.copy(trick = emptyList(), tricksWon = tricks, turn = winner, trickWinner = null)
        return if (s.hands.all { it.isEmpty() }) scoreHand(s) else s
    }

    /** Scores a finished hand and ends the game if a team reached the target or fell to [LOSING_SCORE]. */
    fun scoreHand(state: SpadesState): SpadesState {
        val bids = state.bids.map { it ?: 0 }
        val scores = state.scores.toMutableList()
        val bags = state.bags.toMutableList()
        val teamBids = MutableList(2) { 0 }
        val teamTricks = MutableList(2) { 0 }
        val points = MutableList(2) { 0 }
        val penalty = MutableList(2) { false }
        for (t in 0..1) {
            val seats = listOf(t, t + 2)
            var newBags = 0
            for (seat in seats) if (bids[seat] == 0) {
                // Nil: all or nothing; tricks taken by a nil bidder count as bags, not towards the partner's bid.
                points[t] += if (state.tricksWon[seat] == 0) state.house.nilBonus else -state.house.nilBonus
                newBags += state.tricksWon[seat]
            }
            val contractSeats = seats.filter { bids[it] > 0 }
            val bid = contractSeats.sumOf { bids[it] }
            val taken = contractSeats.sumOf { state.tricksWon[it] }
            teamBids[t] = bid
            teamTricks[t] = seats.sumOf { state.tricksWon[it] }
            if (bid > 0) {
                if (taken >= bid) {
                    points[t] += bid * 10 + if (state.house.overtricks) taken - bid else 0
                    newBags += taken - bid
                } else {
                    points[t] -= bid * 10
                }
            } else {
                if (state.house.overtricks) points[t] += newBags // overtricks of nil bidders still score a point each
            }
            bags[t] += newBags
            if (bags[t] >= BAG_LIMIT && state.house.bagPenalty) {
                bags[t] -= BAG_LIMIT
                points[t] -= BAG_PENALTY
                penalty[t] = true
            }
            scores[t] += points[t]
        }
        val result = HandResult(teamBids, teamTricks, points, penalty)
        val someoneOut = scores.any { it <= LOSING_SCORE }
        val reached = scores.any { it >= state.target }
        // A tie at the top plays another hand.
        val over = (someoneOut || reached) && scores[0] != scores[1]
        return state.copy(
            phase = if (over) SpadesPhase.GameOver else SpadesPhase.HandOver,
            scores = scores,
            bags = bags,
            lastHand = result,
            turn = -1,
        )
    }

    /** Deals the next hand; the deal passes to the left. */
    fun nextHand(state: SpadesState, random: Random): SpadesState {
        if (state.phase != SpadesPhase.HandOver) return state
        val dealer = next(state.dealer)
        return deal(state.copy(handNumber = state.handNumber + 1, lastHand = state.lastHand), dealer, random)
    }
}
