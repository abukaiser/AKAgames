package com.akagames.app.games.spades

import kotlin.random.Random

/**
 * How the computer players bid and play, from the Settings menu. [aggression] and [nil] run 1–5
 * (3 is the middle); [pro] makes every computer player play at full strength, whatever its stars.
 */
data class CpuStyle(val aggression: Int = 3, val nil: Int = 3, val pro: Boolean = false)

/**
 * The computer players. Simple card-room habits: bid the sure tricks, win cheaply, let a winning
 * partner keep the trick, protect a nil partner, and stop taking tricks (bags) once the team's bid is made.
 */
object SpadesAi {

    /** Estimated tricks for [hand]; used for the computer's bids and as a suggestion for yours. */
    fun estimate(hand: List<Card>): Int {
        var tricks = 0.0
        val bySuit = hand.groupBy { it.suit }
        val spades = bySuit[Suit.Spades].orEmpty()
        for (suit in listOf(Suit.Clubs, Suit.Diamonds, Suit.Hearts)) {
            val cards = bySuit[suit].orEmpty()
            val ranks = cards.map { it.rank }.toSet()
            if (14 in ranks) tricks += if (cards.size <= 6) 1.0 else 0.7
            if (13 in ranks) tricks += when { cards.size == 1 -> 0.3; cards.size <= 5 -> 0.85; else -> 0.4 }
            if (12 in ranks && cards.size in 3..4 && (14 in ranks || 13 in ranks)) tricks += 0.4
            // Short suits let spades ruff.
            if (spades.size >= 3) tricks += when (cards.size) { 0 -> 1.0; 1 -> 0.6; 2 -> 0.2; else -> 0.0 }
        }
        val spadeRanks = spades.map { it.rank }.toSet()
        if (14 in spadeRanks) tricks += 1
        if (13 in spadeRanks) tricks += if (spades.size >= 2) 1.0 else 0.5
        if (12 in spadeRanks) tricks += if (spades.size >= 3) 0.8 else 0.3
        tricks += (spades.size - 4).coerceAtLeast(0) * 0.8
        return tricks.toInt().coerceIn(1, 13).let { if (tricks - it >= 0.6) (it + 1).coerceAtMost(13) else it }
    }

    fun bid(state: SpadesState, seat: Int, style: CpuStyle = CpuStyle()): Int {
        val hand = state.hands[seat]
        val est = estimate(hand)
        val partnerBid = state.bids[SpadesRules.partner(seat)]
        if (partnerBid != 0 && nilBid(hand, est, style.nil)) return 0
        val tuned = when (style.aggression) {
            1 -> est - 1
            2 -> if (est >= 4) est - 1 else est
            4 -> if (est <= 4) est + 1 else est
            5 -> est + 1
            else -> est
        }
        // A team can't take more than 13 tricks.
        return tuned.coerceIn(1, (13 - (partnerBid ?: 0)).coerceAtLeast(1))
    }

    /** True if a hand is weak and safe enough to bid Nil at the given inclination (1 = never, 5 = often). */
    fun nilBid(hand: List<Card>, estimate: Int, inclination: Int): Boolean {
        if (inclination <= 1) return false
        val spades = hand.filter { it.suit == Suit.Spades }
        val safeSpades = spades.size <= (if (inclination >= 4) 4 else 3) && spades.none { it.rank >= (if (inclination >= 5) 13 else 12) }
        val highCards = hand.count { it.rank >= 13 }
        val maxEstimate = when (inclination) { 2 -> 1; 3, 4 -> 2; else -> 3 }
        val maxHigh = when (inclination) { 2 -> 0; 3 -> 1; else -> 2 }
        return safeSpades && estimate <= maxEstimate && highCards <= maxHigh && hand.none { it.rank == 14 }
    }

    /**
     * The card a computer player picks. A player with fewer than 5 [stars] sometimes slips and plays
     * any legal card (6% per missing star) unless [random] is null.
     */
    fun choose(state: SpadesState, seat: Int, stars: Int, random: Random?): Card {
        val legal = SpadesRules.legalCards(state, seat)
        if (random != null && stars < 5 && legal.size > 1 && random.nextFloat() < (5 - stars) * 0.06f) return legal.random(random)
        return choose(state, seat)
    }

    /** Low cards first, saving spades: the card to throw away. */
    private val cheapest = compareBy<Card> { if (it.suit == Suit.Spades) 1 else 0 }.thenBy { it.rank }

    /** True if no unplayed card outside [hand] is higher in the same suit. */
    private fun isBoss(state: SpadesState, hand: List<Card>, card: Card): Boolean =
        (card.rank + 1..14).all { r -> Card(card.suit, r).let { it in state.played || it in hand } }

    private fun teamMadeBid(state: SpadesState, seat: Int): Boolean {
        val seats = listOf(SpadesRules.team(seat), SpadesRules.team(seat) + 2)
        val bid = seats.sumOf { state.bids[it]?.takeIf { b -> b > 0 } ?: 0 }
        val taken = seats.filter { (state.bids[it] ?: 0) > 0 }.sumOf { state.tricksWon[it] }
        return bid > 0 && taken >= bid
    }

    fun choose(state: SpadesState, seat: Int): Card {
        val legal = SpadesRules.legalCards(state, seat)
        require(legal.isNotEmpty()) { "Seat $seat has no card to play" }
        if (legal.size == 1) return legal.first()
        val hand = state.hands[seat]
        val myNil = state.bids[seat] == 0
        val partner = SpadesRules.partner(seat)
        val partnerNil = state.bids[partner] == 0
        val avoidTricks = myNil || (teamMadeBid(state, seat) && !partnerNil)
        val trick = state.trick

        if (trick.isEmpty()) {
            if (avoidTricks) return legal.minWith(cheapest)
            // Cash a sure winner outside spades, then a boss spade; otherwise lead low from the longest side suit.
            legal.filter { it.suit != Suit.Spades && isBoss(state, hand, it) }.maxByOrNull { it.rank }?.let { return it }
            legal.filter { it.suit == Suit.Spades && isBoss(state, hand, it) }.maxByOrNull { it.rank }?.let { return it }
            val sideSuits = legal.filter { it.suit != Suit.Spades }.groupBy { it.suit }
            val longest = sideSuits.maxByOrNull { it.value.size }?.value
            return longest?.minBy { it.rank } ?: legal.minBy { it.rank }
        }

        val winners = legal.filter { SpadesRules.beats(trick, it) }
        val losers = legal - winners.toSet()
        val currentWinner = SpadesRules.currentWinner(trick)
        val last = trick.size == 3

        if (myNil) {
            // Play the highest card that still loses; if every card wins, get rid of the highest.
            return losers.maxWithOrNull(compareBy<Card> { if (it.suit == Suit.Spades) 0 else 1 }.thenBy { it.rank })
                ?: legal.maxWith(compareBy { it.rank })
        }
        if (currentWinner == partner && !partnerNil) {
            // Partner has it: stay low, unless a later opponent can still beat partner and we can secure the trick.
            return losers.minWithOrNull(cheapest) ?: legal.minWith(cheapest)
        }
        if (currentWinner == partner && partnerNil) {
            // Cover a nil partner who is winning: take the trick as cheaply as possible.
            return winners.minWithOrNull(cheapest) ?: legal.minWith(cheapest)
        }
        if (avoidTricks) return losers.maxWithOrNull(compareBy { it.rank }) ?: legal.minWith(cheapest)
        if (winners.isEmpty()) return legal.minWith(cheapest)
        // Win as cheaply as possible; in second or third seat, prefer a card that can't be beaten later.
        if (!last) winners.filter { it.suit != Suit.Spades && isBoss(state, hand, it) }.minByOrNull { it.rank }?.let { return it }
        return winners.minWith(cheapest)
    }
}
