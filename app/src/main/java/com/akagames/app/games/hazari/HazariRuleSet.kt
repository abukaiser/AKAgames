package com.akagames.app.games.hazari

/**
 * The house rules a match is played by, chosen in Settings › Custom Game Rules. The defaults are
 * the standard game. A match keeps the rules it started with (they are saved with it, and a host
 * sends them to the friends at the table), so changing them only affects the next new match.
 */
data class HazariRuleSet(
    /** When groups tie, the first of them played wins (standard: the last one played). */
    val firstWinsTie: Boolean = false,
    /** A-2-3 is the lowest run, below 4-3-2 (standard: the second highest, after A-K-Q). */
    val lowAceRun: Boolean = false,
    /** A Pair beats a Colour (standard: a Colour beats a Pair). */
    val pairOverColour: Boolean = false,
    /** Groups may be played in any order (standard: each no stronger than the one before). */
    val freeOrder: Boolean = false,
    /** A random player leads round 1 of each deal (standard: the player after the dealer). */
    val randomLeader: Boolean = false,
    /** Play and dealing go clockwise (standard: counter-clockwise). */
    val clockwise: Boolean = false,
) {
    val standard: Boolean get() = this == STANDARD

    /** The rules as a few letters, one per rule that differs from the standard game ("" for none). */
    fun encode(): String = buildString {
        if (firstWinsTie) append('t')
        if (lowAceRun) append('a')
        if (pairOverColour) append('p')
        if (freeOrder) append('f')
        if (randomLeader) append('r')
        if (clockwise) append('c')
    }

    companion object {
        val STANDARD = HazariRuleSet()

        /** The rules [text] spells (unknown letters are ignored, so an older app reads what it can). */
        fun decode(text: String?): HazariRuleSet {
            val t = text.orEmpty()
            return HazariRuleSet(
                firstWinsTie = 't' in t,
                lowAceRun = 'a' in t,
                pairOverColour = 'p' in t,
                freeOrder = 'f' in t,
                randomLeader = 'r' in t,
                clockwise = 'c' in t,
            )
        }
    }
}
