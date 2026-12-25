package com.akagames.app.games.ludo

import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.ui.SoundPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Ludo's own options, kept with the app's other game options. */
data class LudoSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val level: LudoLevel = LudoLevel.Medium,
    val pace: LudoPace = LudoPace.Normal,
    val mode: LudoMode = LudoMode.Classic,
    val players: Int = 4,
    /** Against the computer, this is you: 0 red, 1 green, 2 yellow, 3 blue. */
    val colour: Int = 0,
    val auto: Boolean = true,
    val leaveOnOne: Boolean = false,
    val pairsSafe: Boolean = false,
    val name: String = "",
    val avatar: String = "",
    /** Kept by the phone so it gets its seat back when it rejoins a friend's room. */
    val clientId: String = "",
) {
    val rules get() = LudoRules(mode, leaveOnOne, pairsSafe)

    companion object {
        const val LEVEL = "level"
        const val PACE = "pace"
        const val MODE = "last_mode"
        const val PLAYERS = "players"
        const val COLOUR = "colour"
        const val AUTO = "auto"
        const val LEAVE_ON_ONE = "leave_on_one"
        const val PAIRS_SAFE = "pairs_safe"
        const val NAME = "name"
        const val AVATAR = "avatar"
        const val CLIENT = "client"
        const val STATS = "stats"
        const val MAX_NAME = 14

        /** Everything "Reset Ludo" puts back; the name, picture and phone id stay. */
        val RESETTABLE = arrayOf(LEVEL, PACE, MODE, PLAYERS, COLOUR, AUTO, LEAVE_ON_ONE, PAIRS_SAFE, STATS)

        private inline fun <reified T : Enum<T>> pick(name: String?, default: T): T = enumValues<T>().firstOrNull { it.name == name } ?: default

        fun from(map: Map<String, String>) = LudoSettings(
            sound = SoundPrefs.from(map),
            level = pick(map[LEVEL], LudoLevel.Medium),
            pace = pick(map[PACE], LudoPace.Normal),
            mode = LudoMode.of(map[MODE]),
            players = map[PLAYERS]?.toIntOrNull()?.takeIf { it in 2..4 } ?: 4,
            colour = map[COLOUR]?.toIntOrNull()?.takeIf { it in 0..3 } ?: 0,
            auto = map[AUTO] != "off",
            leaveOnOne = map[LEAVE_ON_ONE] == "on",
            pairsSafe = map[PAIRS_SAFE] == "on",
            name = map[NAME].orEmpty().take(MAX_NAME),
            avatar = SpadesAvatar.clean(map[AVATAR]),
            clientId = map[CLIENT].orEmpty(),
        )
    }
}

/** This phone's player, over every game with a seat of their own. */
data class LudoStats(
    val played: Int = 0,
    val won: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val captures: Int = 0,
    val captured: Int = 0,
    val home: Int = 0,
) {
    val winPercent get() = if (played == 0) null else (won * 100 + played / 2) / played

    fun afterMove(seat: Int, move: LudoMove) = if (move.seat == seat) copy(captures = captures + move.captured.size, home = home + if (move.home) 1 else 0)
    else copy(captured = captured + move.captured.count { it.seat == seat })

    fun afterGame(won: Boolean): LudoStats {
        val s = if (won) streak + 1 else 0
        return copy(played = played + 1, won = this.won + if (won) 1 else 0, streak = s, bestStreak = maxOf(bestStreak, s))
    }

    fun format() = listOf(played, won, streak, bestStreak, captures, captured, home).joinToString(",")

    companion object {
        fun parse(text: String?): LudoStats {
            val n = text?.split(',')?.map { it.toIntOrNull()?.takeIf { v -> v >= 0 } ?: return LudoStats() }?.takeIf { it.size == 7 } ?: return LudoStats()
            return LudoStats(n[0], n[1], n[2], n[3], n[4], n[5], n[6])
        }
    }
}

/** Reads and writes the statistics one change at a time. */
class LudoStatsStore(private val load: suspend () -> String?, private val save: suspend (String) -> Unit) {
    private val lock = Mutex()

    suspend fun update(change: (LudoStats) -> LudoStats) = lock.withLock {
        val now = LudoStats.parse(load())
        val next = change(now)
        if (next != now) save(next.format())
    }

    companion object {
        fun of(prefs: GamePrefsRepository) = LudoStatsStore(
            load = { prefs.prefs(LudoGame.ID).first()[LudoSettings.STATS] },
            save = { prefs.set(LudoGame.ID, LudoSettings.STATS, it) },
        )
    }
}
