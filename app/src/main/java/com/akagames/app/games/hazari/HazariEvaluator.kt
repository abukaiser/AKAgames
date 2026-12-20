package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card

/** The six Hazari combinations, weakest first, so [ordinal] compares them. */
enum class HazariCombo { Indi, Pair, Colour, Run, ColourRun, Troy }

/**
 * How strong a group is, as one number: a higher [code] beats a lower one and equal codes are an
 * exact tie. The combination is in the high part and the tie-break (ranks, or the run's place) in
 * the low part, so every group of every kind compares with a plain number comparison.
 */
@JvmInline
value class HazariStrength(val code: Int) : Comparable<HazariStrength> {
    val combo: HazariCombo get() = HazariCombo.entries[code / COMBO_STEP]

    override fun compareTo(other: HazariStrength) = code.compareTo(other.code)

    companion object {
        /** Larger than any tie-break (at most 14·225 + 14·15 + 14 = 3374). */
        const val COMBO_STEP = 4096
        val NONE = HazariStrength(-1)
    }
}

/**
 * The one place Hazari groups are ranked. A three-card group is, from strongest to weakest:
 * Troy (three of a kind), Colour Run (three in sequence, one suit), Run (three in sequence),
 * Colour (one suit), Pair, then Indi (anything else).
 *
 * Sequences: A-K-Q is the highest, A-2-3 the second highest, then K-Q-J down to 4-3-2. The ace is
 * high or low but never both, so K-A-2 is not a sequence. Suits never break ties.
 *
 * A four-card group counts as the best three-card group inside it.
 */
object HazariEvaluator {
    /** The place of a sequence among sequences: A-K-Q 15, A-2-3 14, K-Q-J 13 … 4-3-2 4. */
    fun sequenceValue(ranksHighToLow: IntArray): Int? {
        val (a, b, c) = Triple(ranksHighToLow[0], ranksHighToLow[1], ranksHighToLow[2])
        return when {
            a == 14 && b == 13 && c == 12 -> 15
            a == 14 && b == 3 && c == 2 -> 14
            a != b && b != c && a - c == 2 && a <= 13 -> a
            else -> null
        }
    }

    fun strength(a: Card, b: Card, c: Card): HazariStrength {
        // Sort the three ranks high to low without allocating a list.
        var r0 = a.rank
        var r1 = b.rank
        var r2 = c.rank
        if (r0 < r1) { val t = r0; r0 = r1; r1 = t }
        if (r1 < r2) { val t = r1; r1 = r2; r2 = t }
        if (r0 < r1) { val t = r0; r0 = r1; r1 = t }
        val sameSuit = a.suit == b.suit && b.suit == c.suit
        val step = HazariStrength.COMBO_STEP
        if (r0 == r2) return HazariStrength(HazariCombo.Troy.ordinal * step + r0)
        val seq = sequenceValue(intArrayOf(r0, r1, r2))
        if (seq != null) return HazariStrength((if (sameSuit) HazariCombo.ColourRun else HazariCombo.Run).ordinal * step + seq)
        val highCards = r0 * 225 + r1 * 15 + r2
        if (sameSuit) return HazariStrength(HazariCombo.Colour.ordinal * step + highCards)
        if (r0 == r1) return HazariStrength(HazariCombo.Pair.ordinal * step + r0 * 15 + r2)
        if (r1 == r2) return HazariStrength(HazariCombo.Pair.ordinal * step + r1 * 15 + r0)
        return HazariStrength(HazariCombo.Indi.ordinal * step + highCards)
    }

    /** A group of three or four cards; four count as their best three. */
    fun strength(cards: List<Card>): HazariStrength = when (cards.size) {
        3 -> strength(cards[0], cards[1], cards[2])
        4 -> bestThree(cards).second
        else -> throw IllegalArgumentException("A Hazari group has 3 or 4 cards, not ${cards.size}")
    }

    /** The strongest three cards of a four-card group, and their strength. */
    fun bestThree(cards: List<Card>): Pair<List<Card>, HazariStrength> {
        require(cards.size == 4) { "bestThree needs 4 cards" }
        var best = HazariStrength.NONE
        var skip = 0
        for (leave in 0..3) {
            val rest = cards.filterIndexed { i, _ -> i != leave }
            val s = strength(rest[0], rest[1], rest[2])
            if (s > best) { best = s; skip = leave }
        }
        return cards.filterIndexed { i, _ -> i != skip } to best
    }
}
