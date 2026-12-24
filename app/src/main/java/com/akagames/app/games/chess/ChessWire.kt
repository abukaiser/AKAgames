package com.akagames.app.games.chess

import com.akagames.app.games.spades.SpadesAvatar
import java.net.URLDecoder
import java.net.URLEncoder

/** Someone in the room. */
data class ChessPerson(val name: String, val avatar: String = "", val connected: Boolean = true)

/** The whole game as the host has it. Sent after every change, so a phone that missed something is right again at once. */
data class ChessState(
    /** Counts the games played in this room, from 1. */
    val number: Int,
    val game: ChessGame,
    val hostSide: ChessSide,
    val time: ChessTime,
    /** Time left by the host's clock at the moment of sending, and whose is going. */
    val clock: ChessClock?,
    /** Who has offered a draw that is still open. */
    val drawBy: ChessSide?,
    val guestWantsMore: Boolean,
    val startedAt: Long,
    val millis: Long,
)

/** The messages between the two phones, one per line of text. */
sealed interface ChessMsg {
    // From the joining phone to the host.
    data class Hello(val version: Int, val name: String, val clientId: String, val avatar: String = "") : ChessMsg

    /** The move that makes [ply] + 1 moves of game [number]: one that is late or sent twice is told apart by it. */
    data class Move(val number: Int, val ply: Int, val move: ChessMove) : ChessMsg
    data class Resign(val number: Int) : ChessMsg
    data class OfferDraw(val number: Int, val ply: Int) : ChessMsg
    data class AnswerDraw(val number: Int, val yes: Boolean) : ChessMsg
    data class Again(val number: Int) : ChessMsg
    data object Leave : ChessMsg

    // Both ways.
    data object Ping : ChessMsg

    // From the host.
    data class Rejected(val reason: Reason) : ChessMsg

    /** Who is in the room and what is to be played. */
    data class Lobby(val host: ChessPerson, val guest: ChessPerson, val time: ChessTime) : ChessMsg

    /** [refused]: the last message from this phone wasn't allowed. */
    data class State(val state: ChessState, val refused: Boolean = false) : ChessMsg
    data object Closed : ChessMsg

    enum class Reason { Version, Full, Started, Bad }
}

object ChessWire {
    /** Raised when the messages change. */
    const val PROTOCOL = 1
    const val MAX_LINE = 80_000

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun line(type: String, vararg fields: Pair<String, Any?>) =
        (listOf(type) + fields.map { (k, v) -> "$k=${enc(v?.toString() ?: "")}" }).joinToString("\t")

    fun encode(msg: ChessMsg): String = when (msg) {
        is ChessMsg.Hello -> line("HELLO", "v" to msg.version, "name" to msg.name, "id" to msg.clientId, "av" to msg.avatar)
        is ChessMsg.Move -> line("MOVE", "g" to msg.number, "n" to msg.ply, "m" to msg.move.uci)
        is ChessMsg.Resign -> line("RESIGN", "g" to msg.number)
        is ChessMsg.OfferDraw -> line("DRAW", "g" to msg.number, "n" to msg.ply)
        is ChessMsg.AnswerDraw -> line("ANSWER", "g" to msg.number, "yes" to if (msg.yes) 1 else 0)
        is ChessMsg.Again -> line("AGAIN", "g" to msg.number)
        ChessMsg.Leave -> line("LEAVE")
        ChessMsg.Ping -> line("PING")
        is ChessMsg.Rejected -> line("REJECTED", "why" to msg.reason.name)
        is ChessMsg.Lobby -> line(
            "LOBBY", "host" to msg.host.name, "hostav" to msg.host.avatar, "guest" to msg.guest.name, "guestav" to msg.guest.avatar, "time" to msg.time.name,
        )
        is ChessMsg.State -> msg.state.let { s ->
            line(
                "STATE", "g" to s.number, "moves" to s.game.uci(), "end" to s.game.end?.reason?.name, "won" to s.game.end?.winner?.name, "host" to s.hostSide.name,
                "time" to s.time.name, "w" to s.clock?.white, "b" to s.clock?.black, "run" to s.clock?.running?.name, "draw" to s.drawBy?.name,
                "more" to if (s.guestWantsMore) 1 else 0, "at" to s.startedAt, "ms" to s.millis, "no" to if (msg.refused) 1 else 0,
            )
        }
        ChessMsg.Closed -> line("CLOSED")
    }

    /** Null for anything that isn't a well-formed message. */
    fun decode(line: String): ChessMsg? = runCatching {
        val parts = line.split('\t')
        val f = parts.drop(1).associate { it.substringBefore('=') to dec(it.substringAfter('=', "")) }
        fun int(key: String) = f[key]!!.toInt()
        fun side(key: String) = f[key]?.takeIf { it.isNotEmpty() }?.let { ChessSide.valueOf(it) }
        when (parts[0]) {
            "HELLO" -> ChessMsg.Hello(f["v"]?.toIntOrNull() ?: 0, f["name"].orEmpty(), f["id"].orEmpty(), f["av"].orEmpty())
            "MOVE" -> ChessMsg.Move(int("g"), int("n"), ChessMove.of(f["m"])!!)
            "RESIGN" -> ChessMsg.Resign(int("g"))
            "DRAW" -> ChessMsg.OfferDraw(int("g"), int("n"))
            "ANSWER" -> ChessMsg.AnswerDraw(int("g"), int("yes") == 1)
            "AGAIN" -> ChessMsg.Again(int("g"))
            "LEAVE" -> ChessMsg.Leave
            "PING" -> ChessMsg.Ping
            "REJECTED" -> ChessMsg.Rejected(ChessMsg.Reason.entries.firstOrNull { it.name == f["why"] } ?: ChessMsg.Reason.Bad)
            "LOBBY" -> ChessMsg.Lobby(
                ChessPerson(f["host"]!!, SpadesAvatar.clean(f["hostav"])), ChessPerson(f["guest"]!!, SpadesAvatar.clean(f["guestav"])), ChessTime.valueOf(f["time"]!!),
            )
            "STATE" -> {
                val time = ChessTime.valueOf(f["time"]!!)
                var game = ChessGame.replay(f["moves"]!!)!!
                val end = f["end"]?.takeIf { it.isNotEmpty() }?.let { ChessEnd(EndReason.valueOf(it), side("won")) }
                if (end != null) game = game.finish(end.reason, end.winner)
                val clock = if (time == ChessTime.None) null else ChessClock(f["w"]!!.toLong(), f["b"]!!.toLong(), side("run"))
                ChessMsg.State(ChessState(int("g"), game, side("host")!!, time, clock, side("draw"), int("more") == 1, f["at"]!!.toLong(), f["ms"]!!.toLong()), int("no") == 1)
            }
            "CLOSED" -> ChessMsg.Closed
            else -> null
        }
    }.getOrNull()
}
