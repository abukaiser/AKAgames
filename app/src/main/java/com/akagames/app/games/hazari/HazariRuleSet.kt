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
    /** The six combinations from strongest to weakest (standard: [STANDARD_ORDER]). */
    val order: List<HazariCombo> = STANDARD_ORDER,
    /** Groups may be played in any order (standard: each no stronger than the one before). */
    val freeOrder: Boolean = false,
    /** A random player leads round 1 of each deal (standard: the player after the dealer). */
    val randomLeader: Boolean = false,
    /** Play and dealing go clockwise (standard: counter-clockwise). */
    val clockwise: Boolean = false,
) {
    init {
        require(order.size == HazariCombo.entries.size && order.toSet().size == order.size) { "Each combination ranks exactly once: $order" }
    }

    /** Each combination's place by its ordinal, 0 for the weakest. */
    private val levels = IntArray(order.size).also { for ((i, combo) in order.withIndex()) it[combo.ordinal] = order.size - 1 - i }

    val standard: Boolean get() = this == STANDARD

    /** Where [combo] ranks: 0 is the weakest, 5 the strongest. */
    fun level(combo: HazariCombo): Int = levels[combo.ordinal]

    /** These rules with [combo] moved [by] places down the order (negative moves it up), as far as it can go. */
    fun moved(combo: HazariCombo, by: Int): HazariRuleSet {
        val from = order.indexOf(combo)
        val to = (from + by).coerceIn(order.indices)
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    /**
     * The rules as a few letters, one per rule that differs from the standard game ("" for none).
     * A changed order is "o" and the combinations' ordinals, strongest first.
     */
    fun encode(): String = buildString {
        if (firstWinsTie) append('t')
        if (lowAceRun) append('a')
        if (freeOrder) append('f')
        if (randomLeader) append('r')
        if (clockwise) append('c')
        if (order != STANDARD_ORDER) { append('o'); for (combo in order) append(combo.ordinal) }
    }

    companion object {
        /** Comes before [STANDARD], which uses it. */
        val STANDARD_ORDER = listOf(HazariCombo.Troy, HazariCombo.ColourRun, HazariCombo.Run, HazariCombo.Colour, HazariCombo.Pair, HazariCombo.Indi)
        val STANDARD = HazariRuleSet()
        private val ORDER = Regex("o([0-9]+)")

        /** The rules [text] spells (unknown letters are ignored, so an older app reads what it can). */
        fun decode(text: String?): HazariRuleSet {
            val t = text.orEmpty()
            return HazariRuleSet(
                firstWinsTie = 't' in t,
                lowAceRun = 'a' in t,
                order = order(t),
                freeOrder = 'f' in t,
                randomLeader = 'r' in t,
                clockwise = 'c' in t,
            )
        }

        /** The order in [text]; the standard one if it has none or it isn't a full order. */
        private fun order(text: String): List<HazariCombo> {
            val spelled = ORDER.find(text)?.groupValues?.get(1)?.map { HazariCombo.entries.getOrNull(it - '0') }
            if (spelled != null) {
                val combos = spelled.filterNotNull()
                return if (spelled.size == HazariCombo.entries.size && combos.toSet().size == spelled.size) combos else STANDARD_ORDER
            }
            // "p" is the Pair-beats-Colour rule of apps from before the whole order could be changed.
            return if ('p' in text) PAIR_OVER_COLOUR else STANDARD_ORDER
        }

        private val PAIR_OVER_COLOUR = listOf(HazariCombo.Troy, HazariCombo.ColourRun, HazariCombo.Run, HazariCombo.Pair, HazariCombo.Colour, HazariCombo.Indi)
    }
}
