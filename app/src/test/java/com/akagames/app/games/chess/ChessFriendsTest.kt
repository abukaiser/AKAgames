package com.akagames.app.games.chess

import com.akagames.app.FakeRecordStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.random.Random

/** Two phones playing each other: the referee's decisions, and whole games over real sockets on the loopback network. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChessFriendsTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() { Dispatchers.resetMain(); main.close() }

    private var clock = 1_000L
    private fun m(uci: String) = ChessMove.of(uci)!!

    // ----- The referee by itself -----

    /** A room with the host as White and Sam (connection 7) as Black, just started. */
    private class Room(time: ChessTime, now: () -> Long) {
        val sent = mutableListOf<Pair<Int, ChessMsg>>()
        val dropped = mutableListOf<Int>()
        val room = ChessRoom("Abu", "", time, Random(0), now, { 5_000 }, { k, m -> sent += k to m }, { dropped += it })
        val state get() = room.view.value.state!!
        fun hello(key: Int, id: String = "sam", version: Int = ChessWire.PROTOCOL) = room.onMessage(key, ChessMsg.Hello(version, "Sam", id))
        fun last() = sent.last().second as ChessMsg.State
        fun sam(uci: String, ply: Int = state.game.plies, number: Int = state.number) { sent.clear(); room.onMessage(7, ChessMsg.Move(number, ply, ChessMove.of(uci)!!)) }
        fun abu(uci: String) = room.move(true, ChessMove.of(uci)!!)
        fun begin(): Room {
            hello(7); room.start()
            // The colours are drawn by lot, and changed over from game to game.
            if (state.hostSide != ChessSide.White) { room.resign(true); room.start() }
            assertEquals(ChessSide.White, state.hostSide); sent.clear()
            return this
        }
    }
    private fun room(time: ChessTime = ChessTime.None) = Room(time) { clock }.begin()

    @Test fun `the referee refuses whatever isn't allowed`() {
        val r = room()
        r.sam("e7e5"); assertTrue("not Sam's turn", r.last().refused); assertEquals(0, r.state.game.plies)
        r.sam("e2e4"); assertTrue("not Sam's piece", r.last().refused)
        assertFalse(r.abu("e2e5")); assertTrue(r.abu("e2e4")); assertFalse("the host moves once", r.abu("d2d4"))
        r.sam("e7e4"); assertTrue("illegal", r.last().refused)
        r.sam("e7e5"); assertFalse(r.last().refused); assertEquals(2, r.state.game.plies)
        r.sam("d7d5", ply = 1); assertTrue("sent twice, or late", r.last().refused); assertEquals(2, r.state.game.plies)
        r.abu("g1f3"); r.sam("b8c6", number = 99); assertTrue("another game's move", r.last().refused)
        r.room.onMessage(8, ChessMsg.Move(r.state.number, 3, m("b8c6"))); assertEquals("a stranger", 3, r.state.game.plies)
        assertTrue(r.room.resign(true))
        assertEquals(ChessEnd(EndReason.Resignation, ChessSide.Black), r.state.game.end)
        r.sam("b8c6"); assertTrue("nothing after the end", r.last().refused); assertFalse(r.abu("b1c3")); assertFalse(r.room.resign(true)); assertFalse(r.room.offerDraw(true))
    }

    @Test fun `who may come in`() {
        val r = Room(ChessTime.None) { clock }
        assertFalse("nobody to play", r.room.start())
        r.hello(1, version = 99); assertEquals(ChessMsg.Rejected(ChessMsg.Reason.Version), r.sent.last().second); assertEquals(listOf(1), r.dropped)
        r.hello(2, id = " "); assertEquals(ChessMsg.Rejected(ChessMsg.Reason.Bad), r.sent.last().second)
        r.hello(7); assertTrue(r.sent.last().second is ChessMsg.Lobby)
        r.hello(8, id = "late"); assertEquals(ChessMsg.Rejected(ChessMsg.Reason.Full), r.sent.last().second)
        r.room.start()
        r.hello(9, id = "late"); assertEquals(ChessMsg.Rejected(ChessMsg.Reason.Started), r.sent.last().second)
        assertEquals("Sam", r.room.view.value.guest!!.name)
    }

    @Test fun `colours come by lot and then change over`() {
        val first = (0..20).map { i -> ChessRoom("A", "", ChessTime.None, Random(i), { 0 }, { 0 }, { _, _ -> }).run { onMessage(1, ChessMsg.Hello(ChessWire.PROTOCOL, "S", "s")); start(); view.value.state!!.hostSide } }
        assertEquals(2, first.toSet().size)
        val r = room(); r.room.resign(true); assertTrue(r.room.start()); assertEquals(ChessSide.Black, r.state.hostSide)
    }

    @Test fun `draw offers`() {
        val r = room()
        assertTrue(r.room.offerDraw(true)); assertFalse("once is enough", r.room.offerDraw(true)); assertFalse("not your own", r.room.answerDraw(true, true))
        assertEquals(ChessSide.White, r.last().state.drawBy)
        r.room.onMessage(7, ChessMsg.AnswerDraw(r.state.number, false)); assertNull(r.state.drawBy); assertFalse("not again on this move", r.room.offerDraw(true))
        r.abu("e2e4"); r.room.onMessage(7, ChessMsg.OfferDraw(r.state.number, 1)); assertEquals(ChessSide.Black, r.state.drawBy)
        r.sam("e7e5"); assertEquals("still open for the answer", ChessSide.Black, r.state.drawBy)
        r.abu("g1f3"); assertNull("moving on turns it down", r.state.drawBy)
        assertFalse(r.room.answerDraw(true, true))
        r.room.offerDraw(true); r.room.onMessage(7, ChessMsg.OfferDraw(r.state.number, 3))
        assertEquals("both want it", ChessEnd(EndReason.Agreement, null), r.state.game.end)
    }

    @Test fun `the host's clock decides, and stands still while a phone is away`() {
        val r = room(ChessTime.One)
        clock += 10_000; r.abu("e2e4"); assertEquals(50_000, r.state.clock!!.left(ChessSide.White, clock))
        assertEquals("what Sam hears", 50_000L to 60_000L, r.last().state.clock!!.let { it.white to it.black })
        clock += 20_000; r.room.onGone(7); assertFalse(r.room.view.value.guest!!.connected)
        clock += 59_000; r.room.tick(); assertFalse(r.state.game.isOver); assertFalse("too soon", r.room.claim()); assertFalse(r.abu("d2d4"))
        r.sent.clear(); r.hello(12)
        assertTrue("the whole game again", r.sent[0].second is ChessMsg.Lobby && r.last().state.game.plies == 1)
        assertEquals(40_000, r.last().state.clock!!.black)
        clock += 39_999; r.room.tick(); assertFalse(r.state.game.isOver)
        clock += 1; r.room.onMessage(12, ChessMsg.Move(r.state.number, 1, m("e7e5")))
        assertEquals("a moment too late", ChessEnd(EndReason.Timeout, ChessSide.White), r.state.game.end); assertEquals(1, r.state.game.plies)
        val gone = room(); gone.room.onGone(7); clock += ChessRoom.CLAIM_MS
        assertTrue(gone.room.claim()); assertEquals(ChessEnd(EndReason.Abandoned, ChessSide.White), gone.state.game.end)
        val left = room(); left.room.onMessage(7, ChessMsg.Leave); assertEquals(ChessSide.White, left.state.game.end!!.winner)
        assertTrue("left for good", left.room.view.value.guestLeft); assertFalse("only the connection lost", gone.room.view.value.guestLeft)
        val after = room(); after.room.resign(true); assertFalse(after.room.view.value.guestLeft); after.room.onMessage(7, ChessMsg.Leave)
        assertTrue("left after the game was over", after.room.view.value.guestLeft); assertFalse("no one to play", after.room.start())
        val closed = room(); closed.room.close(); assertEquals(ChessSide.Black, closed.state.game.end!!.winner); assertEquals(ChessMsg.Closed, closed.sent.last().second)
    }

    @Test fun `messages survive the trip and nonsense is ignored`() {
        val state = ChessState(3, ChessGame.replay("e2e4 e7e5")!!, ChessSide.Black, ChessTime.Five, ChessClock(1, 2, ChessSide.White), ChessSide.Black, true, 123, 9)
        for (msg in listOf(
            ChessMsg.Hello(1, "Zoë\t=", "id"), ChessMsg.Move(1, 5, m("e7e8q")), ChessMsg.Resign(2), ChessMsg.OfferDraw(1, 4), ChessMsg.AnswerDraw(1, true), ChessMsg.Again(1), ChessMsg.Leave, ChessMsg.Ping, ChessMsg.Closed,
            ChessMsg.Rejected(ChessMsg.Reason.Full), ChessMsg.Lobby(ChessPerson("A, b"), ChessPerson("ü"), ChessTime.Three),
        )) assertEquals(msg, ChessWire.decode(ChessWire.encode(msg)))
        fun trip(s: ChessState) = (ChessWire.decode(ChessWire.encode(ChessMsg.State(s, true))) as ChessMsg.State).also { assertTrue(it.refused) }.state
        val back = trip(state)
        assertEquals(state.game.now, back.game.now); assertEquals(state, back.copy(game = state.game))
        for (end in listOf(ChessEnd(EndReason.Resignation, ChessSide.White), ChessEnd(EndReason.Agreement, null))) assertEquals(end, trip(state.copy(game = state.game.finish(end.reason, end.winner))).game.end)
        for (bad in listOf("", "HACK", "MOVE\tg=1\tn=1\tm=e2e9", "MOVE\tm=e2e4", "STATE\tg=1", "STATE\tg=1\tmoves=e2e5\thost=White\ttime=None\tmore=0\tat=1\tms=1", "LOBBY\thost=x", "DRAW\tg=x", "HELLO%%\t%")) assertNull(bad, ChessWire.decode(bad))
        assertTrue(ChessWire.decode("HELLO\tv=x") is ChessMsg.Hello)
    }

    // ----- Two phones over the network -----

    private inner class Phone(seed: Int, address: String? = "192.168.1.30") {
        var stored = mapOf<String, String>()
        val vm = FakeRecordStore().let { r -> ChessFriendsViewModel(r, ChessArchive(r, { stored }, { stored = stored + it }), Random(seed), null, { System.nanoTime() / 1_000_000 }, System::currentTimeMillis) { address } }
        val ui get() = vm.ui.value
        val game get() = ui.table.game
        val tally get() = ChessStats.parse(stored["stats"]).friends
        fun play(uci: String) = vm.move(m(uci))
        suspend fun join(host: Phone, id: String = "sam") {
            assertTrue(vm.join("127.0.0.1:${host.vm.hostPort}", "Sam", "", id))
            until("in the room") { ui.step == ChessFriendsStep.Waiting || ui.step == ChessFriendsStep.Playing }
        }
    }
    private suspend fun until(what: String, done: () -> Boolean) = try { withTimeout(20_000) { while (!done()) delay(5) } } catch (e: TimeoutCancellationException) { throw AssertionError("waited in vain: $what", e) }

    private fun phones(time: ChessTime = ChessTime.None, block: suspend (host: Phone, sam: Phone) -> Unit) = runBlocking(main) {
        val host = Phone(1); val sam = Phone(2)
        try {
            host.vm.host("Abu", "", time)
            until("a code") { host.ui.code != null }
            sam.join(host)
            until("the host to see Sam") { host.ui.rival != null }
            block(host, sam)
        } finally { sam.vm.back(); host.vm.back() }
    }
    private suspend fun both(host: Phone, sam: Phone, vararg moves: String) {
        for (u in moves) {
            val plies = host.game.plies
            val mover = listOf(host, sam).single { it.ui.table.canMove }
            val other = if (mover === host) sam else host
            assertFalse("out of turn", other.play(u))
            assertTrue(u, mover.play(u))
            until("both to have $u") { host.game.plies == plies + 1 && sam.game.plies == plies + 1 }
            assertEquals(host.game.now, sam.game.now)
        }
    }

    @Test fun `a whole game on two phones, and another`() = phones { host, sam ->
        assertEquals("Abu", sam.ui.rival!!.name); assertEquals("Sam", host.ui.rival!!.name)
        host.vm.start()
        until("the game") { sam.ui.step == ChessFriendsStep.Playing && host.ui.step == ChessFriendsStep.Playing }
        assertEquals(host.ui.table.mySide.other, sam.ui.table.mySide)
        both(host, sam, "f2f3", "e7e5", "g2g4", "d8h4")
        until("the end on both") { host.game.end != null && sam.game.end != null }
        assertEquals(ChessEnd(EndReason.Checkmate, ChessSide.Black), sam.game.end); assertEquals(host.game.end, sam.game.end)
        until("both to have counted it") { host.tally.played == 1 && sam.tally.played == 1 }
        assertEquals(1, host.tally.won + sam.tally.won); assertEquals(1, host.tally.lost + sam.tally.lost)
        val side = host.ui.table.mySide
        sam.vm.again(); until("the wish to arrive") { host.ui.wantsMore }
        host.vm.again(); until("game two") { sam.ui.table.number == 2 && host.ui.table.number == 2 }
        assertEquals("sides changed over", side.other, host.ui.table.mySide)
        both(host, sam, "e2e4")
        // A draw, asked for by one and agreed by the other.
        sam.vm.offerDraw(); until("the offer") { host.ui.drawBy == sam.ui.table.mySide }
        host.vm.answerDraw(false); until("no") { sam.ui.drawBy == null }
        host.vm.offerDraw(); until("the other offer") { sam.ui.drawBy == host.ui.table.mySide }
        sam.vm.answerDraw(true); until("a draw") { sam.game.end?.reason == EndReason.Agreement && host.game.isOver }
        host.vm.again(); until("game three") { sam.ui.table.number == 3 }
        sam.vm.resign(); until("resigned") { host.game.end?.reason == EndReason.Resignation }
        assertEquals(host.ui.table.mySide, host.game.end!!.winner)
        until("three games counted") { host.tally.played == 3 && sam.tally.played == 3 }
    }

    @Test fun `a lost connection comes back to the same position`() = phones(ChessTime.Five) { host, sam ->
        host.vm.start(); until("the game") { sam.ui.step == ChessFriendsStep.Playing }
        both(host, sam, "e2e4", "e7e5", "g1f3")
        val old = sam.vm.link!!
        // The move is made as the Wi-Fi goes: whether or not it got out, it is played exactly once.
        val mine = sam.ui.table.canMove
        if (mine) assertTrue(sam.play("b8c6"))
        old.cut()
        until("Sam to be back") { sam.vm.link.let { it != null && it !== old } && !sam.ui.reconnecting && host.ui.rival!!.connected }
        if (!mine) both(host, sam, "b8c6")
        until("the move on both") { host.game.sans == listOf("e4", "e5", "Nf3", "Nc6") && sam.game.sans == host.game.sans }
        both(host, sam, "f1b5", "a7a6")
        // Both count down from the host's time.
        val now = System.nanoTime() / 1_000_000
        for (side in ChessSide.entries) assertEquals(host.ui.table.clock!!.left(side, now).toDouble(), sam.ui.table.clock!!.left(side, now).toDouble(), 400.0)
        // The app was closed: with the same phone id, the code leads back into the game.
        sam.vm.link!!.close()
        val again = Phone(5)
        until("the host to notice") { !host.ui.rival!!.connected }
        again.join(host); until("the game again") { again.game.sans == host.game.sans && host.ui.rival!!.connected }
        until("the first phone turned away or still out") { again.ui.table.mySide == host.ui.table.mySide.other }
        again.vm.back()
        until("left for good") { host.game.end?.reason == EndReason.Abandoned && host.ui.rivalLeft }
        assertEquals(1, again.tally.lost)
    }

    @Test fun `closing, refusing and wrong codes`() = phones { host, sam ->
        val late = Phone(3)
        late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "late"); until("full") { late.ui.problem == ChessProblem.Full }
        host.vm.start(); until("the game") { sam.ui.step == ChessFriendsStep.Playing }
        late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "late"); until("started") { late.ui.problem == ChessProblem.Started }
        host.vm.back()
        until("the win for Sam") { sam.game.end?.reason == EndReason.Abandoned && sam.ui.rivalLeft }
        assertEquals(sam.ui.table.mySide, sam.game.end!!.winner); assertEquals("the result stays", ChessFriendsStep.Playing, sam.ui.step)
        until("counted on both") { host.tally.lost == 1 && sam.tally.won == 1 }
        assertFalse(late.vm.join("not a code", "L", "", "x")); assertEquals(ChessProblem.BadCode, late.ui.problem)
        late.vm.join("127.0.0.1:1", "L", "", "x"); until("no such room") { late.ui.problem == ChessProblem.CantReach }
        val alone = Phone(4, address = null)
        assertFalse(alone.vm.join("00276", "L", "", "x")); assertEquals(ChessProblem.NoNetwork, alone.ui.problem)
        assertEquals("00276", ChessNet.roomCode("192.168.1.20", ChessNet.PORT)); assertEquals("192.168.1.20" to ChessNet.PORT, ChessNet.parse("00276", "192.168.7.7"))
    }
}
