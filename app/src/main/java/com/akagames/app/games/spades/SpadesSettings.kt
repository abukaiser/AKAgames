package com.akagames.app.games.spades

import com.akagames.app.ui.SoundPrefs

/** How quickly the computer players move and how long a finished trick stays on the table. */
enum class SpadesSpeed(val label: String, val thinkMillis: Long, val trickMillis: Long) {
    Normal("Normal", SpadesViewModel.THINK_MS, SpadesViewModel.TRICK_MS),
    Quick("Quick", 320L, 700L),
}

/** The picture behind the table and the player-selection screen. */
enum class TableBackground(val label: String) { Night("NIGHT"), Stone("STONE"), Wood("WOOD"), Felt("FELT") }

/** The colour of the card backs (the deal and the deck in the lobby). */
enum class CardBackColor(val label: String) { Blue("BLUE"), Red("RED"), Green("GREEN") }

/** Classic faces with pips and court pictures, or a big rank in the corner for easy reading. */
enum class CardStyle(val label: String) { Classic("CLASSIC"), BigIndex("BIG INDEX") }

/** Spades' own options: the Settings menu, Rule settings and the seats picked in the lobby. */
data class SpadesSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val speed: SpadesSpeed = SpadesSpeed.Normal,
    val target: Int = SpadesRules.DEFAULT_TARGET,
    val bidHint: Boolean = true,
    val background: TableBackground = TableBackground.Night,
    val cardBack: CardBackColor = CardBackColor.Blue,
    val cardStyle: CardStyle = CardStyle.Classic,
    val showWinner: Boolean = true,
    val chatter: Boolean = true,
    val cpu: CpuStyle = CpuStyle(),
    val house: SpadesHouseRules = SpadesHouseRules(),
    val yourName: String = "You",
    /** Your picture (see [SpadesAvatar]). */
    val avatar: String = "",
    val north: String? = null,
    val west: String? = null,
    val east: String? = null,
) {
    /** Seats 0–3 from the picks: you, West, North, East. */
    val players: List<Player> get() = SpadesPlayers.table(yourName, north, west, east, avatar)

    companion object {
        const val SPEED = "speed"
        const val TARGET = "target"
        const val BID_HINT = "bidhint"
        const val BACKGROUND = "background"
        const val CARD_BACK = "cardback"
        const val CARD_STYLE = "cardstyle"
        const val SHOW_WINNER = "winner"
        const val CHATTER = "chatter"
        const val PRO = "pro"
        const val AGGRESSION = "aggression"
        const val NIL = "nil"
        const val BAGS = "bags"
        const val OVERTRICKS = "overtricks"
        const val NIL_BONUS = "nilbonus"
        const val BREAKING = "breaking"
        const val NAME = "name"
        const val AVATAR = "avatar"
        const val STATS = "stats"
        /** This phone's id at tables with friends, so it gets its seat back after a dropped connection. */
        const val FRIEND_ID = "friendid"
        /** The keys for North, West and East, in that order. */
        val SEATS = listOf("north", "west", "east")
        /** The keys Rule settings' "Reset to defaults" clears, with their default values. */
        val RULE_DEFAULTS = mapOf(
            TARGET to SpadesRules.DEFAULT_TARGET.toString(),
            BAGS to "on",
            OVERTRICKS to "on",
            NIL_BONUS to SpadesRules.NIL_POINTS.toString(),
            BREAKING to "on",
        )

        private fun level(v: String?) = v?.toIntOrNull()?.takeIf { it in 1..5 } ?: 3

        fun from(map: Map<String, String>) = SpadesSettings(
            sound = SoundPrefs.from(map),
            speed = SpadesSpeed.entries.firstOrNull { it.name == map[SPEED] } ?: SpadesSpeed.Normal,
            target = map[TARGET]?.toIntOrNull()?.takeIf { it in SpadesRules.TARGETS } ?: SpadesRules.DEFAULT_TARGET,
            bidHint = map[BID_HINT] != "off",
            background = TableBackground.entries.firstOrNull { it.name == map[BACKGROUND] } ?: TableBackground.Night,
            cardBack = CardBackColor.entries.firstOrNull { it.name == map[CARD_BACK] } ?: CardBackColor.Blue,
            cardStyle = CardStyle.entries.firstOrNull { it.name == map[CARD_STYLE] } ?: CardStyle.Classic,
            showWinner = map[SHOW_WINNER] != "off",
            chatter = map[CHATTER] != "off",
            cpu = CpuStyle(aggression = level(map[AGGRESSION]), nil = level(map[NIL]), pro = map[PRO] == "on"),
            house = SpadesHouseRules(
                bagPenalty = map[BAGS] != "off",
                overtricks = map[OVERTRICKS] != "off",
                nilBonus = map[NIL_BONUS]?.toIntOrNull()?.takeIf { it in SpadesRules.NIL_BONUSES } ?: SpadesRules.NIL_POINTS,
                breakSpades = map[BREAKING] != "off",
            ),
            yourName = map[NAME]?.take(MAX_NAME)?.takeIf { it.isNotBlank() } ?: "You",
            avatar = SpadesAvatar.clean(map[AVATAR]),
            north = map[SEATS[0]],
            west = map[SEATS[1]],
            east = map[SEATS[2]],
        )

        const val MAX_NAME = 12
    }
}

/** One computer player's record against you and with you, as in the Stats table. */
data class HeadToHead(val beatYou: Int = 0, val lostToYou: Int = 0, val wonWithYou: Int = 0, val lostWithYou: Int = 0) {
    val games: Int get() = beatYou + lostToYou + wonWithYou + lostWithYou
}

/** The Stats table, saved as text: "id:beat,lost,wonWith,lostWith;id:…". */
object SpadesStats {
    fun parse(text: String?): Map<String, HeadToHead> {
        if (text.isNullOrBlank()) return emptyMap()
        return text.split(';').mapNotNull { entry ->
            val id = entry.substringBefore(':', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val n = entry.substringAfter(':').split(',').map { it.toIntOrNull() ?: return@mapNotNull null }
            if (n.size != 4 || n.any { it < 0 }) null else id to HeadToHead(n[0], n[1], n[2], n[3])
        }.toMap()
    }

    fun format(stats: Map<String, HeadToHead>): String =
        stats.entries.sortedBy { it.key }.joinToString(";") { (id, h) -> "$id:${h.beatYou},${h.lostToYou},${h.wonWithYou},${h.lostWithYou}" }

    /** Adds one finished game: your partner (seat 2) won or lost with you; West and East beat you or lost to you. */
    fun record(stats: Map<String, HeadToHead>, players: List<Player>, youWon: Boolean): Map<String, HeadToHead> {
        val out = stats.toMutableMap()
        fun bump(id: String, change: (HeadToHead) -> HeadToHead) { out[id] = change(out[id] ?: HeadToHead()) }
        bump(players[2].id) { if (youWon) it.copy(wonWithYou = it.wonWithYou + 1) else it.copy(lostWithYou = it.lostWithYou + 1) }
        for (seat in listOf(1, 3)) bump(players[seat].id) { if (youWon) it.copy(lostToYou = it.lostToYou + 1) else it.copy(beatYou = it.beatYou + 1) }
        return out
    }
}
