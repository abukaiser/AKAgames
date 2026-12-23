package com.akagames.app.games.carrom

import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.SpadesPlayers

/** Matches and boards as short text, for saved games and for the messages between phones. */
object CarromCodec {
    private fun Boolean.bit() = if (this) 1 else 0

    fun write(m: CarromMatch): String = listOf(
        m.rules.mode.ordinal, m.rules.target, m.rules.foulCoins, m.rules.queenAfterFirstCoin.bit(), m.rules.strictColours.bit(),
        m.players, m.turn, m.left[0], m.left[1], m.points[0], m.points[1], m.owed[0], m.owed[1],
        m.queen.ordinal, m.shots, m.winner ?: -1, m.isOver.bit(),
    ).joinToString(",")

    fun match(text: String?): CarromMatch? {
        val n = text?.split(',')?.map { it.toIntOrNull() ?: return null } ?: return null
        if (n.size != 17) return null
        val players = n[5]
        if (n[0] !in CarromMode.entries.indices || players !in listOf(2, 4) || n[6] !in 0 until players) return null
        if (n[7] !in 0..9 || n[8] !in 0..9 || n.subList(9, 13).any { it < 0 } || n[13] !in QueenState.entries.indices || n[15] !in -1..1) return null
        return CarromMatch(
            CarromRules(CarromMode.entries[n[0]], n[1].coerceIn(10, 320), n[2].coerceIn(0, 9), n[3] == 1, n[4] == 1),
            players, n[6], listOf(n[7], n[8]), listOf(n[9], n[10]), listOf(n[11], n[12]),
            QueenState.entries[n[13]], n[14], n[15].takeIf { it >= 0 }, n[16] == 1,
        )
    }

    /** The coins at rest, in full precision so both phones start the next shot from exactly the same place. */
    fun write(w: CarromWorld): String = (1 until Pieces.COUNT).filter { w.on[it] }.joinToString(";") { "$it:${w.x[it]}:${w.y[it]}" }

    fun world(text: String?): CarromWorld? {
        if (text == null) return null
        val w = CarromWorld()
        if (text.isEmpty()) return w
        for (part in text.split(';')) {
            val f = part.split(':')
            val i = f.getOrNull(0)?.toIntOrNull()?.takeIf { it in 1 until Pieces.COUNT } ?: return null
            val x = f.getOrNull(1)?.toDoubleOrNull() ?: return null
            val y = f.getOrNull(2)?.toDoubleOrNull() ?: return null
            if (x !in 0.0..CarromBoard.SIZE || y !in 0.0..CarromBoard.SIZE) return null
            w.put(i, x, y)
        }
        return w
    }

    fun write(s: CarromShot) = "${s.x}:${s.angle}:${s.power}"

    fun shot(text: String?): CarromShot? {
        val f = text?.split(':')?.map { it.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null } ?: return null
        return if (f.size == 3) CarromShot(f[0], f[1], f[2]) else null
    }

    /** A game against the computer or on one phone, as a save. */
    fun save(table: CarromTable.Snapshot): Map<String, String> = mapOf(
        "match" to write(table.match),
        "world" to write(table.world),
        "seats" to table.seats.joinToString(",") { (if (it.kind == SeatKind.Computer) "c" else "h") + it.player.id },
        "first" to table.first.toString(),
        "level" to table.level.name,
    )

    fun load(values: Map<String, String>, you: Player): CarromTable.Snapshot? {
        val match = match(values["match"])?.takeIf { !it.isOver } ?: return null
        val world = world(values["world"])?.apply { makeRoom() } ?: return null
        // What the match says must be on the board has to be there.
        if (match.rules.mode.hasColours && (world.count(Pieces.of(0)) != match.left[0] || world.count(Pieces.of(1)) != match.left[1])) return null
        val seats = values["seats"]?.split(',')?.mapIndexed { i, s ->
            when {
                s == "hyou" -> CarromSeat(you, SeatKind.Here)
                s.startsWith("h") -> CarromSeat(CarromSeat.guest(i), SeatKind.Here)
                else -> CarromSeat(SpadesPlayers.byId(s.drop(1)) ?: return null, SeatKind.Computer)
            }
        }?.takeIf { it.size == match.players } ?: return null
        return CarromTable.Snapshot(match, world, seats, values["first"]?.toIntOrNull() ?: 0, CarromLevel.entries.firstOrNull { it.name == values["level"] } ?: CarromLevel.Easy)
    }

    /** One line for the Continue card. */
    fun about(s: CarromTable.Snapshot): String {
        val who = if (s.seats.any { it.kind == SeatKind.Computer }) "vs computer (${s.level.label})" else "on one phone"
        return "${s.match.rules.mode.title} $who, ${s.match.score(0)}–${s.match.score(1)}"
    }
}
