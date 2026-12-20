package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card
import com.akagames.app.games.spades.Suit
import kotlin.random.Random

/*
 * Hazari uses the app's standard playing card (the same [Card] and [Suit] Spades draws), so both
 * games share one card model and one set of card pictures. Rank runs 2..14; 14 is the ace.
 * No suit outranks another in Hazari.
 */

/** The 52-card deck and card points. */
object HazariDeck {
    const val SIZE = 52
    const val HAND = 13
    const val PLAYERS = 4

    /** Every card's points added up: 20 cards of 10 (A, K, Q, J, 10) and 32 of 5 (9 to 2). */
    const val TOTAL_POINTS = 360

    fun full(): List<Card> = Suit.entries.flatMap { s -> (2..14).map { Card(s, it) } }

    fun shuffled(random: Random): List<Card> = full().shuffled(random)

    /** A, K, Q, J and 10 are worth 10 points; 9 down to 2 are worth 5. */
    fun points(card: Card): Int = if (card.rank >= 10) 10 else 5

    fun points(cards: Collection<Card>): Int = cards.sumOf { points(it) }

    /** Ranks high to low, then suits: how cards are shown in a group. */
    val byRank: Comparator<Card> = compareByDescending<Card> { it.rank }.thenBy { suitOrder.indexOf(it.suit) }

    /** Suits together (alternating colours), high to low within each. */
    val bySuit: Comparator<Card> = compareBy<Card> { suitOrder.indexOf(it.suit) }.thenByDescending { it.rank }

    private val suitOrder = listOf(Suit.Spades, Suit.Hearts, Suit.Clubs, Suit.Diamonds)

    /** A compact text for a card ("S14" is the ace of spades), for saves and the network. */
    fun code(c: Card) = "${c.suit.name[0]}${c.rank}"

    fun parse(text: String?): Card? {
        if (text.isNullOrEmpty()) return null
        val suit = Suit.entries.firstOrNull { it.name[0] == text[0] } ?: return null
        val rank = text.drop(1).toIntOrNull()?.takeIf { it in 2..14 } ?: return null
        return Card(suit, rank)
    }

    fun codes(cards: Collection<Card>) = cards.joinToString(",") { code(it) }

    fun parseList(text: String?): List<Card>? =
        text?.let { t -> if (t.isEmpty()) emptyList() else t.split(',').map { parse(it) ?: return null } }
}
