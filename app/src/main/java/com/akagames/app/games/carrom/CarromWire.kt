package com.akagames.app.games.carrom

import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The messages between phones at a Carrom table, one per line of text. A shot is only where the striker
 * stands, its direction and its power: every phone works out the same motion from that, and the host's
 * [Table] afterwards settles where everything really is.
 */
sealed interface CarromMsg {
    // From a joining phone to the host.
    data class Hello(val version: Int, val name: String, val clientId: String, val avatar: String = "") : CarromMsg
    data object Leave : CarromMsg

    // Both ways.
    /** [seat] plays shot [number] of the match. The host takes a phone's own seat as read. */
    data class Shot(val seat: Int, val number: Int, val shot: CarromShot) : CarromMsg

    /** [seat] is lining up shot [number]. */
    data class Aim(val seat: Int, val number: Int, val aim: CarromAim) : CarromMsg
    data object Ping : CarromMsg

    // From the host.
    data class Rejected(val reason: Reason) : CarromMsg

    /** The room before the match. [seats] are its two or four seats; the host's is 0. */
    data class Lobby(val seats: List<Seat>, val yourSeat: Int?, val rules: CarromRules, val hostName: String) : CarromMsg

    /** The match and the board at rest; [calls] and [returned] say what the last shot led to, if this follows one. */
    data class Table(
        val match: CarromMatch,
        val world: CarromWorld,
        val calls: List<CarromCall>,
        val returned: List<Int>,
        val seats: List<Seat>,
        val yourSeat: Int,
        val hostName: String,
    ) : CarromMsg
    data object Closed : CarromMsg

    enum class Reason { Version, Full, Started, Bad }
}

object CarromWire {
    /** Raised when the messages, the physics or the rules change: every phone must work out the same shot. */
    const val PROTOCOL = 2
    const val MAX_LINE = 80_000

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun seat(s: Seat) = when (s) {
        Seat.Empty -> "e"
        is Seat.Cpu -> "c" + s.id
        is Seat.Friend -> (if (s.connected) "h" else "a") + enc(s.name) + (if (s.avatar.isNotEmpty()) "~" + s.avatar else "")
    }

    private fun seat(text: String): Seat? = when (text.firstOrNull()) {
        'e' -> Seat.Empty
        'c' -> SpadesPlayers.byId(text.drop(1))?.let { Seat.Cpu(it.id) }
        'h', 'a' -> text.drop(1).let { Seat.Friend(dec(it.substringBefore('~')), text[0] == 'h', SpadesAvatar.clean(it.substringAfter('~', ""))) }
        else -> null
    }

    private fun seats(list: List<Seat>) = list.joinToString(",") { seat(it) }
    private fun seats(text: String?): List<Seat>? = text?.split(',')?.map { seat(it) ?: return null }?.takeIf { it.size == 2 || it.size == 4 }

    private fun line(type: String, vararg fields: Pair<String, Any>) =
        (listOf(type) + fields.map { (k, v) -> "$k=${enc(v.toString())}" }).joinToString("\t")

    fun encode(msg: CarromMsg): String = when (msg) {
        is CarromMsg.Hello -> line("HELLO", "v" to msg.version, "name" to msg.name, "id" to msg.clientId, "av" to msg.avatar)
        CarromMsg.Leave -> line("LEAVE")
        is CarromMsg.Shot -> line("SHOT", "seat" to msg.seat, "n" to msg.number, "shot" to CarromCodec.write(msg.shot))
        is CarromMsg.Aim -> line(
            "AIM", "seat" to msg.seat, "n" to msg.number,
            "aim" to CarromCodec.write(CarromShot(msg.aim.x, msg.aim.angle, msg.aim.power)), "pull" to if (msg.aim.pulling) 1 else 0,
        )
        CarromMsg.Ping -> line("PING")
        is CarromMsg.Rejected -> line("REJECTED", "why" to msg.reason.name)
        is CarromMsg.Lobby -> line(
            "LOBBY", "seats" to seats(msg.seats), "you" to (msg.yourSeat ?: ""), "host" to msg.hostName,
            "rules" to CarromCodec.write(CarromMatch(msg.rules, msg.seats.size)),
        )
        is CarromMsg.Table -> line(
            "TABLE", "match" to CarromCodec.write(msg.match), "world" to CarromCodec.write(msg.world),
            "calls" to msg.calls.joinToString(",") { it.name }, "back" to msg.returned.joinToString(","),
            "seats" to seats(msg.seats), "you" to msg.yourSeat, "host" to msg.hostName,
        )
        CarromMsg.Closed -> line("CLOSED")
    }

    /** Null for anything that isn't a well-formed message. */
    fun decode(line: String): CarromMsg? = runCatching {
        val parts = line.split('\t')
        val f = parts.drop(1).associate { it.substringBefore('=') to dec(it.substringAfter('=', "")) }
        fun int(key: String) = f[key]?.toIntOrNull()
        when (parts[0]) {
            "HELLO" -> CarromMsg.Hello(int("v") ?: 0, f["name"].orEmpty(), f["id"].orEmpty(), f["av"].orEmpty())
            "LEAVE" -> CarromMsg.Leave
            "SHOT" -> CarromMsg.Shot(int("seat") ?: return null, int("n") ?: return null, CarromCodec.shot(f["shot"]) ?: return null)
            "AIM" -> {
                val s = CarromCodec.shot(f["aim"]) ?: return null
                if (s.x !in 0.0..CarromBoard.SIZE || s.power !in 0.0..1.0) return null
                CarromMsg.Aim(int("seat") ?: return null, int("n") ?: return null, CarromAim(s.x, s.angle, s.power, int("pull") == 1))
            }
            "PING" -> CarromMsg.Ping
            "REJECTED" -> CarromMsg.Rejected(CarromMsg.Reason.entries.firstOrNull { it.name == f["why"] } ?: CarromMsg.Reason.Bad)
            "LOBBY" -> {
                val seats = seats(f["seats"]) ?: return null
                CarromMsg.Lobby(seats, int("you")?.takeIf { it in seats.indices }, CarromCodec.match(f["rules"])?.rules ?: return null, f["host"].orEmpty())
            }
            "TABLE" -> {
                val match = CarromCodec.match(f["match"]) ?: return null
                CarromMsg.Table(
                    match,
                    CarromCodec.world(f["world"]) ?: return null,
                    f["calls"].orEmpty().split(',').mapNotNull { n -> CarromCall.entries.firstOrNull { it.name == n } },
                    f["back"].orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in 1 until Pieces.COUNT },
                    seats(f["seats"])?.takeIf { it.size == match.players } ?: return null,
                    int("you")?.takeIf { it in 0 until match.players } ?: return null,
                    f["host"].orEmpty(),
                )
            }
            "CLOSED" -> CarromMsg.Closed
            else -> null
        }
    }.getOrNull()

    /** The room's seats as [me] sees them at the table. Computers are played by the host's phone. */
    fun tableSeats(seats: List<Seat>, me: Int): List<CarromSeat> = seats.mapIndexed { i, s ->
        when (s) {
            is Seat.Cpu -> CarromSeat(SpadesPlayers.byId(s.id) ?: SpadesPlayers.cast[i], if (me == 0) SeatKind.Computer else SeatKind.Away)
            is Seat.Friend -> CarromSeat(
                Player(s.name, null, 0, "friend$i", s.avatar),
                // The computer plays for a friend whose phone has dropped out, until it is back.
                if (i == me) SeatKind.Here else if (me == 0 && !s.connected) SeatKind.Computer else SeatKind.Away,
                s.connected,
            )
            Seat.Empty -> CarromSeat(SpadesPlayers.cast[i], if (me == 0) SeatKind.Computer else SeatKind.Away)
        }
    }
}
