package com.akagames.app.games.spades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpadesWireTest {
    private fun roundTrip(msg: SpadesMsg) = assertEquals(msg, SpadesWire.decode(SpadesWire.encode(msg)))

    @Test fun `every message survives the trip`() {
        roundTrip(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Zoë, the \"best\"\t= 100%", "abc-123"))
        roundTrip(SpadesMsg.Bid(0))
        roundTrip(SpadesMsg.Bid(13))
        roundTrip(SpadesMsg.Play(Card(Suit.Hearts, 12)))
        roundTrip(SpadesMsg.Leave)
        roundTrip(SpadesMsg.Ping)
        roundTrip(SpadesMsg.Rejected("This table is full."))
        roundTrip(SpadesMsg.Closed("Abu closed the table."))
        roundTrip(SpadesMsg.Lobby(listOf(Seat.Friend("Abu"), Seat.Cpu("rosa"), Seat.Friend("Sam, Jr.", connected = false), Seat.Empty), 2, listOf("Kim", "Lee,Ann"), 500))
        roundTrip(SpadesMsg.Lobby(listOf(Seat.Friend("Abu"), Seat.Empty, Seat.Empty, Seat.Empty), null, emptyList(), 300))
    }

    @Test fun `a table view survives the trip, mid-trick and between hands`() {
        var s = SpadesRules.newGame(Random(4), 200, SpadesHouseRules(nilBonus = 50, breakSpades = false))
        val seats = listOf(Seat.Friend("Me"), Seat.Cpu("hank"), Seat.Friend("Pat"), Seat.Cpu("priya"))
        var checked = 0
        while (s.phase != SpadesPhase.HandOver) {
            val view = SpadesSeatView.forSeat(s, 2)
            roundTrip(SpadesMsg.Table(view, SpadesSeatView.players(seats, 2), 7, "Me"))
            checked++
            s = when {
                s.trickComplete -> SpadesRules.collectTrick(s)
                s.phase == SpadesPhase.Bidding -> SpadesRules.bid(s, s.turn, SpadesAi.bid(s, s.turn))
                else -> SpadesRules.play(s, s.turn, SpadesAi.choose(s, s.turn))
            }
        }
        roundTrip(SpadesMsg.Table(SpadesSeatView.forSeat(s, 1), seats, 8, "Me"))
        assertTrue(checked > 50)
    }

    @Test fun `junk is ignored`() {
        assertNull(SpadesWire.decode(""))
        assertNull(SpadesWire.decode("HELLO"))
        assertNull(SpadesWire.decode("PLAY\tcard=X99"))
        assertNull(SpadesWire.decode("BID\tbid=lots"))
        assertNull(SpadesWire.decode("LOBBY\tseats=e,e"))
        assertNull(SpadesWire.decode("TABLE\tseats=e,e,e,e"))
        assertNull(SpadesWire.decode("GET / HTTP/1.1"))
        assertNull(SpadesWire.decode("PING" + "x".repeat(SpadesWire.MAX_LINE)))
        assertFalse(SpadesWire.encode(SpadesMsg.Hello(1, "a\nb", "id")).contains('\n'))
    }

    @Test fun `friends show as named silhouettes`() {
        val players = SpadesWire.players(listOf(Seat.Friend("Abu"), Seat.Cpu("rosa"), Seat.Friend("Sam", false), Seat.Empty))
        assertEquals("Abu", players[0].name)
        assertNull(players[0].face)
        assertEquals("Rosa", players[1].name)
        assertTrue(players[1].face != null)
        assertEquals(players.size, players.map { it.id }.toSet().size)
    }

    @Test fun `join codes`() {
        assertEquals("192.168.1.20", SpadesNet.joinCode("192.168.1.20", SpadesNet.PORT))
        assertEquals("192.168.1.20:5000", SpadesNet.joinCode("192.168.1.20", 5000))
        assertEquals("192.168.1.20" to SpadesNet.PORT, SpadesNet.parse(" 192.168.1.20 "))
        assertEquals("10.0.0.5" to 5000, SpadesNet.parse("10.0.0.5:5000"))
        assertNull(SpadesNet.parse("192.168.1"))
        assertNull(SpadesNet.parse("192.168.1.300"))
        assertNull(SpadesNet.parse("abu's table"))
        assertNull(SpadesNet.parse("10.0.0.5:99999"))
    }

    @Test fun `pictures go with the players, and broken ones are dropped`() {
        val photo = SpadesAvatar.photo(ByteArray(3_000) { it.toByte() })
        val seats = listOf(Seat.Friend("Ann~x", avatar = photo), Seat.Friend("Bo", false, "f:rosa"), Seat.Friend("Cy"), Seat.Cpu("dev"))
        val lobby = SpadesWire.decode(SpadesWire.encode(SpadesMsg.Lobby(seats, 1, emptyList(), 300))) as SpadesMsg.Lobby
        assertEquals(seats, lobby.seats)
        assertEquals(photo, SpadesWire.players(lobby.seats)[0].avatar)
        val hello = SpadesWire.decode(SpadesWire.encode(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Bo", "id", "f:rosa"))) as SpadesMsg.Hello
        assertEquals("f:rosa", hello.avatar)
        // Unknown faces, junk and oversized photos fall back to the silhouette.
        assertEquals("", SpadesAvatar.clean("f:nobody"))
        assertEquals("", SpadesAvatar.clean("p:not base64!"))
        assertEquals("", SpadesAvatar.clean("p:" + "A".repeat(SpadesAvatar.MAX + 1)))
        assertEquals(3_000, SpadesAvatar.photoOf(photo)!!.size)
    }
}
