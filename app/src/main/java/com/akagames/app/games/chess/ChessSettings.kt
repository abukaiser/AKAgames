package com.akagames.app.games.chess

import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.ui.SoundPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URLDecoder
import java.net.URLEncoder

enum class PlayAs(val label: String) { White("White"), Random("Random"), Black("Black") }

/** Which side is at the bottom of the screen. */
enum class ChessView(val label: String) { Mine("My side"), White("White"), Black("Black") }

/** Chess's own options, kept with the app's other game options. */
data class ChessSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val board: BoardTheme = BoardTheme.Walnut,
    val pieces: PieceTheme = PieceTheme.Classic,
    val animate: Boolean = true,
    val showMoves: Boolean = true,
    val showLast: Boolean = true,
    val view: ChessView = ChessView.Mine,
    val level: ChessLevel = ChessLevel.Easy,
    val time: ChessTime = ChessTime.None,
    val playAs: PlayAs = PlayAs.White,
    val name: String = "",
    val avatar: String = "",
    /** Kept by the phone so it gets back into a friend's room after losing the connection. */
    val clientId: String = "",
) {
    companion object {
        const val BOARD = "board"
        const val PIECES = "pieces"
        const val ANIMATE = "animate"
        const val SHOW_MOVES = "show_moves"
        const val SHOW_LAST = "show_last"
        const val VIEW = "view"
        const val LEVEL = "level"
        const val TIME = "time"
        const val PLAY_AS = "play_as"
        const val NAME = "name"
        const val AVATAR = "avatar"
        const val CLIENT = "client"
        const val STATS = "stats"
        const val HISTORY = "history"
        const val MAX_NAME = 14

        /** Everything "Reset Chess" clears; the name, picture and phone id stay. */
        val RESETTABLE = arrayOf(BOARD, PIECES, ANIMATE, SHOW_MOVES, SHOW_LAST, VIEW, LEVEL, TIME, PLAY_AS, STATS, HISTORY)

        private inline fun <reified T : Enum<T>> pick(name: String?, default: T): T = enumValues<T>().firstOrNull { it.name == name } ?: default

        fun from(map: Map<String, String>) = ChessSettings(
            sound = SoundPrefs.from(map),
            board = pick(map[BOARD], BoardTheme.Walnut),
            pieces = pick(map[PIECES], PieceTheme.Classic),
            animate = map[ANIMATE] != "off",
            showMoves = map[SHOW_MOVES] != "off",
            showLast = map[SHOW_LAST] != "off",
            view = pick(map[VIEW], ChessView.Mine),
            level = ChessLevel.of(map[LEVEL]),
            time = ChessTime.of(map[TIME]),
            playAs = pick(map[PLAY_AS], PlayAs.White),
            name = map[NAME].orEmpty().take(MAX_NAME),
            avatar = SpadesAvatar.clean(map[AVATAR]),
            clientId = map[CLIENT].orEmpty(),
        )
    }
}

/** A finished game, as kept in the history. */
data class ChessRecord(
    /** When it began, in milliseconds since 1970; also tells games apart. */
    val startedAt: Long,
    val mySide: ChessSide,
    val myName: String,
    val rivalName: String,
    /** The computer's level, or null for a game against a friend. */
    val level: ChessLevel?,
    val time: ChessTime,
    val end: ChessEnd,
    val moves: String,
    val millis: Long,
) {
    val plies get() = if (moves.isEmpty()) 0 else moves.count { it == ' ' } + 1
    val whiteName get() = if (mySide == ChessSide.White) myName else rivalName
    val blackName get() = if (mySide == ChessSide.Black) myName else rivalName

    /** 1 won, 0 drawn, -1 lost. */
    val outcome get() = when (end.winner) { null -> 0; mySide -> 1; else -> -1 }

    fun game(): ChessGame? = ChessGame.replay(moves)?.let { g -> if (g.isOver) g else g.finish(end.reason, end.winner) }

    fun format() = listOf(
        startedAt, mySide.name, enc(myName), enc(rivalName), level?.name ?: "-", time.name, end.reason.name, end.winner?.name ?: "-", millis, moves,
    ).joinToString("|")

    companion object {
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        fun parse(line: String): ChessRecord? = runCatching {
            val p = line.split('|')
            ChessRecord(
                p[0].toLong(), ChessSide.valueOf(p[1]), URLDecoder.decode(p[2], "UTF-8"), URLDecoder.decode(p[3], "UTF-8"),
                if (p[4] == "-") null else ChessLevel.valueOf(p[4]), ChessTime.valueOf(p[5]),
                ChessEnd(EndReason.valueOf(p[6]), if (p[7] == "-") null else ChessSide.valueOf(p[7])), p[9], p[8].toLong(),
            )
        }.getOrNull()

        fun list(text: String?): List<ChessRecord> = text.orEmpty().lineSequence().mapNotNull(::parse).toList()
    }
}

/** Results against one kind of opponent. */
data class ChessTally(val won: Int = 0, val lost: Int = 0, val drawn: Int = 0, val moves: Int = 0, val best: ChessLevel? = null) {
    val played get() = won + lost + drawn
    val winPercent: Int? get() = if (played == 0) null else (won * 100 + played / 2) / played

    fun plus(r: ChessRecord) = copy(
        won = won + if (r.outcome > 0) 1 else 0,
        lost = lost + if (r.outcome < 0) 1 else 0,
        drawn = drawn + if (r.outcome == 0) 1 else 0,
        // Your own moves: every other one, White having the first.
        moves = moves + (r.plies + if (r.mySide == ChessSide.White) 1 else 0) / 2,
        best = if (r.outcome > 0) listOfNotNull(best, r.level).maxOrNull() else best,
    )

    fun format() = listOf(won, lost, drawn, moves, best?.name ?: "-").joinToString(",")

    companion object {
        fun parse(text: String?): ChessTally {
            val p = text.orEmpty().split(',')
            fun n(i: Int) = p.getOrNull(i)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            return ChessTally(n(0), n(1), n(2), n(3), ChessLevel.entries.firstOrNull { it.name == p.getOrNull(4) })
        }
    }
}

/** Games against the computer and against friends are counted apart. */
data class ChessStats(val computer: ChessTally = ChessTally(), val friends: ChessTally = ChessTally()) {
    fun plus(r: ChessRecord) = if (r.level != null) copy(computer = computer.plus(r)) else copy(friends = friends.plus(r))
    fun format() = computer.format() + ";" + friends.format()

    companion object {
        fun parse(text: String?) = text.orEmpty().split(';').let { ChessStats(ChessTally.parse(it[0]), ChessTally.parse(it.getOrNull(1))) }
    }
}

/** Adds finished games to the statistics and the history, each once only. */
class ChessArchive(private val records: GameRecordStore, private val load: suspend () -> Map<String, String>, private val save: suspend (Map<String, String>) -> Unit) {
    private val lock = Mutex()

    suspend fun add(r: ChessRecord) = lock.withLock {
        val now = load()
        val before = ChessRecord.list(now[ChessSettings.HISTORY])
        // A phone that comes back to a room hears about the last game again.
        if (before.any { it.startedAt == r.startedAt && (it.level == null) == (r.level == null) }) return@withLock
        save(mapOf(
            ChessSettings.HISTORY to (listOf(r) + before).take(KEEP).joinToString("\n") { it.format() },
            ChessSettings.STATS to ChessStats.parse(now[ChessSettings.STATS]).plus(r).format(),
        ))
        if (r.outcome > 0) records.increment(ChessClub.ID)
    }

    companion object {
        /** How many games the history remembers; the statistics count them all. */
        const val KEEP = 60

        fun of(records: GameRecordStore, prefs: GamePrefsRepository) =
            ChessArchive(records, { prefs.prefs(ChessClub.ID).first() }, { prefs.setAll(ChessClub.ID, it) })
    }
}

/** An unfinished game against the computer, kept for later. */
data class ChessSave(val game: ChessGame, val mySide: ChessSide, val level: ChessLevel, val time: ChessTime, val clocks: List<ChessClock>, val startedAt: Long, val millis: Long) {
    fun write() = mapOf(
        "moves" to game.uci(), "side" to mySide.name, "level" to level.name, "time" to time.name,
        "clocks" to SavedGame.ints(clocks.flatMap { listOf(it.white.toInt(), it.black.toInt()) }),
        "started" to startedAt.toString(), "millis" to millis.toString(),
    )

    fun about() = "${level.label}, you are ${mySide.label}, " + if (game.plies == 0) "not begun" else "move ${game.plies / 2 + 1}"

    companion object {
        fun read(m: Map<String, String>): ChessSave? {
            val game = ChessGame.replay(m["moves"] ?: return null)?.takeIf { !it.isOver } ?: return null
            val time = ChessTime.of(m["time"])
            val ms = SavedGame.ints(m["clocks"]).orEmpty()
            val clocks = ms.chunked(2).filter { it.size == 2 }.map { ChessClock(it[0].toLong(), it[1].toLong()) }
            if (time != ChessTime.None && clocks.size != game.plies + 1) return null
            return ChessSave(
                game, ChessSide.entries.firstOrNull { it.name == m["side"] } ?: return null, ChessLevel.of(m["level"]), time,
                if (time == ChessTime.None) emptyList() else clocks, m["started"]?.toLongOrNull() ?: return null, m["millis"]?.toLongOrNull() ?: 0,
            )
        }
    }
}
