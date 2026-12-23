package com.akagames.app.games.carrom

import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.ui.SoundPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How long the computer takes over a shot, thinking and aiming. */
enum class CarromPace(val label: String, val thinkMillis: Long) { Quick("Quick", 350), Normal("Normal", 900), Slow("Slow", 1_800) }

/** How much of the shot the aiming line shows. */
enum class AimGuide(val label: String) { Full("Full"), Short("Short") }

/** Two people on one phone: hand it over, or lay it between you and have everything turn round. */
enum class Seating(val label: String) { Pass("Pass the phone"), Facing("Face to face") }

enum class CarromOpponent { Computer, SamePhone }

/** Carrom's own options, kept with the app's other game options. */
data class CarromSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val level: CarromLevel = CarromLevel.Easy,
    val pace: CarromPace = CarromPace.Normal,
    val guide: AimGuide = AimGuide.Full,
    val seating: Seating = Seating.Pass,
    val board: BoardLook = BoardLook.Classic,
    val coins: CoinLook = CoinLook.Classic,
    val striker: StrikerLook = StrikerLook.Ivory,
    val target: Int = 120,
    val foulCoins: Int = 1,
    val queenAfterFirstCoin: Boolean = false,
    val strictColours: Boolean = false,
    val lastMode: CarromMode = CarromMode.Classic,
    val lastOpponent: CarromOpponent = CarromOpponent.Computer,
    val players: Int = 2,
    val name: String = "",
    val avatar: String = "",
    /** Kept by the phone so it gets its seat back when it rejoins a friend's room. */
    val clientId: String = "",
) {
    fun rules(mode: CarromMode) = CarromRules(mode, target, foulCoins, queenAfterFirstCoin, strictColours)

    companion object {
        const val LEVEL = "level"
        const val PACE = "pace"
        const val GUIDE = "guide"
        const val SEATING = "seating"
        const val BOARD = "board"
        const val COINS = "coins"
        const val STRIKER = "striker"
        const val TARGET = "target"
        const val FOUL_COINS = "foul_coins"
        const val QUEEN_LATER = "queen_later"
        const val STRICT = "strict"
        const val MODE = "last_mode"
        const val OPPONENT = "last_opponent"
        const val PLAYERS = "players"
        const val NAME = "name"
        const val AVATAR = "avatar"
        const val CLIENT = "client"
        const val STATS = "stats"
        const val MAX_NAME = 14

        /** Everything "Reset Carrom" puts back; the name, picture and phone id stay. */
        val RESETTABLE = arrayOf(LEVEL, PACE, GUIDE, SEATING, BOARD, COINS, STRIKER, TARGET, FOUL_COINS, QUEEN_LATER, STRICT, MODE, OPPONENT, PLAYERS, STATS)

        private inline fun <reified T : Enum<T>> pick(name: String?, default: T): T = enumValues<T>().firstOrNull { it.name == name } ?: default

        fun from(map: Map<String, String>): CarromSettings {
            val stats = CarromStats.parse(map[STATS])
            // A design that isn't open (after a reset, say) falls back to the first one.
            fun <T : CarromDesign> T.orFirst(first: T) = if (unlock.isOpen(stats)) this else first
            return CarromSettings(
                sound = SoundPrefs.from(map),
                level = pick(map[LEVEL], CarromLevel.Easy),
                pace = pick(map[PACE], CarromPace.Normal),
                guide = pick(map[GUIDE], AimGuide.Full),
                seating = pick(map[SEATING], Seating.Pass),
                board = pick(map[BOARD], BoardLook.Classic).orFirst(BoardLook.Classic),
                coins = pick(map[COINS], CoinLook.Classic).orFirst(CoinLook.Classic),
                striker = pick(map[STRIKER], StrikerLook.Ivory).orFirst(StrikerLook.Ivory),
                target = map[TARGET]?.toIntOrNull()?.takeIf { it in CarromRules.TARGETS } ?: 120,
                foulCoins = map[FOUL_COINS]?.toIntOrNull()?.takeIf { it in 0..2 } ?: 1,
                queenAfterFirstCoin = map[QUEEN_LATER] == "on",
                strictColours = map[STRICT] == "on",
                lastMode = CarromMode.of(map[MODE]),
                lastOpponent = pick(map[OPPONENT], CarromOpponent.Computer),
                players = if (map[PLAYERS] == "4") 4 else 2,
                name = map[NAME].orEmpty().take(MAX_NAME),
                avatar = SpadesAvatar.clean(map[AVATAR]),
                clientId = map[CLIENT].orEmpty(),
            )
        }
    }
}

/** Your results so far. Matches between people on one phone only count as played: they have no "you". */
data class CarromStats(
    val played: Int = 0,
    val won: Int = 0,
    val lost: Int = 0,
    val coins: Int = 0,
    /** Classic: times you pocketed the Queen, and times you covered it. */
    val queens: Int = 0,
    val queensCovered: Int = 0,
    /** Best Freestyle score. */
    val best: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
) {
    /** Of the matches with a winner, how many in a hundred were yours; null before the first. */
    val winPercent: Int? get() = if (won + lost == 0) null else (won * 100 + (won + lost) / 2) / (won + lost)

    /** After one of your own shots. */
    fun afterShot(before: CarromMatch, sunk: List<Int>, verdict: CarromVerdict): CarromStats = copy(
        coins = coins + verdict.scored,
        queens = queens + if (before.rules.mode == CarromMode.Classic && Pieces.QUEEN in sunk) 1 else 0,
        queensCovered = queensCovered + if (CarromCall.QueenCovered in verdict.calls) 1 else 0,
    )

    /** After a match; [team] is yours, or null when two people shared the phone. */
    fun afterMatch(match: CarromMatch, team: Int?): CarromStats {
        val one = copy(played = played + 1)
        if (team == null) return one
        val scored = if (match.rules.mode == CarromMode.Freestyle) one.copy(best = maxOf(best, match.points[team])) else one
        return when (match.winner) {
            null -> scored
            team -> scored.copy(won = won + 1, streak = streak + 1, bestStreak = maxOf(bestStreak, streak + 1))
            else -> scored.copy(lost = lost + 1, streak = 0)
        }
    }

    fun format() = listOf(played, won, lost, coins, queens, queensCovered, best, streak, bestStreak).joinToString(",")

    companion object {
        fun parse(text: String?): CarromStats {
            val n = text?.split(',')?.map { it.toIntOrNull()?.coerceAtLeast(0) ?: return CarromStats() } ?: return CarromStats()
            fun at(i: Int) = n.getOrElse(i) { 0 }
            return CarromStats(at(0), at(1), at(2), at(3), at(4), at(5), at(6), at(7), at(8))
        }
    }
}

/** Keeps the statistics up to date in the game's options, one change at a time. */
class CarromStatsStore(private val load: suspend () -> String?, private val save: suspend (String) -> Unit) {
    private val lock = Mutex()

    suspend fun update(change: (CarromStats) -> CarromStats) = lock.withLock {
        val now = CarromStats.parse(load())
        val next = change(now)
        if (next != now) save(next.format())
    }

    companion object {
        fun of(prefs: GamePrefsRepository) = CarromStatsStore(
            load = { prefs.prefs(CarromGame.ID).first()[CarromSettings.STATS] },
            save = { prefs.set(CarromGame.ID, CarromSettings.STATS, it) },
        )
    }
}
