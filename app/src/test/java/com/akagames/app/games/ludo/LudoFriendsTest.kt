package com.akagames.app.games.ludo

import com.akagames.app.FakeRecordStore
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.random.Random

/** Two to four phones at one table, talking over the loopback network. */
@OptIn(ExperimentalCoroutinesApi::class)
class LudoFriendsTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() { Dispatchers.resetMain(); main.close() }

    private class Phone(val vm: LudoFriendsViewModel, val stats: () -> LudoStats) {
        val room get() = vm.friends.value
        val ui get() = vm.table.ui.value
    }

    private suspend fun until(what: String, done: () -> Boolean) = try {
        withTimeout(25_000) { while (!done()) delay(5) }
    } catch (e: TimeoutCancellationException) { throw AssertionError("waited in vain: $what", e) }

    private fun phone(seed: Int): Phone {
        var stored: String? = null
        val vm = LudoFriendsViewModel(FakeRecordStore(), LudoStatsStore({ stored }, { stored = it }), Random(seed), discovery = null) { "192.168.1.30" }
        return Phone(vm) { LudoStats.parse(stored) }
    }

    private suspend fun Phone.join(host: Phone, name: String) {
        assertTrue(vm.join("127.0.0.1:${host.vm.hostPort}", name, "", "phone-$name"))
        until("$name in the room") { room.step == LudoFriendsStep.Waiting || room.step == LudoFriendsStep.Playing }
        until("the host to see $name") { host.room.seats.any { it is Seat.Friend && it.name == name } }
        vm.table.slowness = 0.08f
    }

    private suspend fun Phone.open(players: Int, mode: LudoMode = LudoMode.Quick) {
        vm.host("Abu", "", players, LudoRules(mode), LudoLevel.Easy)
        vm.table.slowness = 0.08f
        until("a code") { room.code != null }
    }

    private suspend fun withPhones(n: Int, block: suspend (List<Phone>) -> Unit) {
        val phones = List(n) { phone(it + 1) }
        try { block(phones) } finally { phones.reversed().forEach { it.vm.back() } }
    }

    /** A person who always taps as soon as they may. */
    private fun CoroutineScope.playing(p: Phone, random: Random = Random(5)): Job = launch {
        while (true) {
            val ui = p.ui
            if (ui.canRoll) p.vm.table.roll() else if (ui.canMove) p.vm.table.move(ui.state.movable().random(random))
            delay(3)
        }
    }

    /** All phones have come to rest on the same game. */
    private suspend fun together(phones: List<Phone>) = until("everyone to see the same: " + phones.map { it.ui.state.step to it.ui.phase }) {
        phones.map { it.ui.state }.toSet().size == 1 && phones.all { it.ui.phase == LudoPhase.Ready || it.ui.phase == LudoPhase.Over }
    }

    @Test fun fourPhonesSeeTheSameGameToTheEnd(): Unit = runBlocking(main) {
        withPhones(4) { phones ->
            val (host, ana, ben, cy) = phones
            host.open(4)
            assertFalse(ana.vm.join("not a code", "Ana", "", "x"))
            assertEquals(LudoProblem.BadCode, ana.room.problem)
            ana.join(host, "Ana"); ben.join(host, "Ben"); cy.join(host, "Cy")
            assertEquals(listOf("Abu", "Ana", "Ben", "Cy"), host.room.seats.map { (it as Seat.Friend).name })
            assertEquals(LudoMode.Quick, cy.room.rules.mode)
            val late = phone(9)
            late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "phone-late")
            until("full") { late.room.problem == LudoProblem.Full }
            host.vm.startGame()
            until("the table") { phones.all { it.ui.phase == LudoPhase.Ready } }
            assertEquals(listOf(0, 1, 2, 3), phones.map { it.ui.mySeat })
            assertFalse("not Ana's turn", ana.vm.table.roll())
            val hands = phones.map { playing(it) }
            until("a good part of the game") { host.ui.state.step > 60 }
            hands.forEach { it.cancelAndJoin() }
            together(phones)
            // Emoji go to everyone once.
            val seen = phones.map { mutableListOf<LudoEmote>() }
            val watching = phones.mapIndexed { i, p -> launch { p.vm.table.emotes.collect { seen[i] += it } } }
            delay(20)
            assertTrue(ben.vm.table.emote(LudoEmote.LAUGH))
            until("all to see it") { seen.all { it.isNotEmpty() } }
            delay(60)
            assertTrue("$seen", seen.all { it == listOf(LudoEmote(2, LudoEmote.LAUGH)) })
            watching.forEach { it.cancelAndJoin() }
        }
    }

    @Test fun theWinnerIsTheSameEverywhereAndTheHostStartsAgain(): Unit = runBlocking(main) {
        withPhones(2) { (host, sam) ->
            host.open(2)
            sam.join(host, "Sam")
            host.vm.startGame()
            until("the table") { sam.ui.phase == LudoPhase.Ready }
            // The host only ever rolls what brings a token on or home; Sam's ones never get out.
            host.vm.table.dice = { val s = host.ui.state; if (s.turn == 1) 1 else s.tokens[0].filter { it in 50..55 }.minOfOrNull { 56 - it } ?: 6 - s.sixes / 2 }
            val hands = listOf(playing(host, Random(1)), playing(sam))
            until("the end") { host.ui.phase == LudoPhase.Over }
            until("Sam to see it") { sam.ui.phase == LudoPhase.Over }
            assertEquals(host.ui.state, sam.ui.state)
            until("both to count it") { host.stats().played == 1 && sam.stats().played == 1 }
            assertEquals(1 to 0, host.stats().won to sam.stats().won)
            host.vm.rematch()
            until("the next game") { sam.ui.phase != LudoPhase.Over && !sam.ui.state.isOver }
            hands.forEach { it.cancelAndJoin() }
            together(listOf(host, sam))
        }
    }

    @Test fun aPhoneThatDropsOutIsPlayedForAndGetsItsSeatBack(): Unit = runBlocking(main) {
        withPhones(3) { phones ->
            val (host, sam, ria) = phones
            host.open(3, LudoMode.Classic)
            sam.join(host, "Sam"); ria.join(host, "Ria")
            host.vm.startGame()
            until("the table") { phones.all { it.ui.phase == LudoPhase.Ready } }
            var hands = listOf(playing(host), playing(ria))
            // Sam's turn comes; the Wi-Fi drops, and the phone finds its own way back.
            until("Sam's turn") { sam.ui.canRoll }
            val old = sam.vm.link!!
            old.cut()
            until("Sam to be back") { sam.vm.link.let { it != null && it !== old } && !sam.room.reconnecting && host.room.seats[1] == Seat.Friend("Sam") }
            assertEquals(1, sam.room.mySeat)
            hands = hands + playing(sam)
            val from = host.ui.state.step
            until("the game to go on") { host.ui.state.step > from + 12 }
            hands.forEach { it.cancelAndJoin() }
            together(phones)
            // Now for good: the computer takes the seat.
            sam.vm.back()
            until("the computer to sit down") { host.room.seats[1] is Seat.Cpu && ria.room.seats[1] is Seat.Cpu }
            assertEquals(LudoBy.Away, ria.ui.seats[1].by)
            val more = listOf(playing(host), playing(ria))
            val then = host.ui.state.step
            until("it to play") { host.ui.state.step > then + 8 }
            more.forEach { it.cancelAndJoin() }
            together(listOf(host, ria))
            assertEquals(LudoFriendsStep.Menu, sam.room.step)
        }
    }

    @Test fun joiningTooLateIsRefusedEmptySeatsArePlayedAndClosingEndsItForAll(): Unit = runBlocking(main) {
        withPhones(3) { (host, sam, late) ->
            host.open(4)
            sam.join(host, "Sam")
            host.vm.seatCpu(2)
            until("the computer in the lobby") { sam.room.seats[2] is Seat.Cpu }
            host.vm.startGame()
            until("the table") { sam.ui.phase == LudoPhase.Ready }
            assertTrue(host.room.seats[3] is Seat.Cpu)
            assertNotEquals(host.room.seats[2], host.room.seats[3])
            late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "phone-late")
            until("too late") { late.room.problem == LudoProblem.Started }
            host.vm.back()
            until("closed") { sam.room.problem == LudoProblem.Closed }
            assertEquals(LudoPhase.Idle, sam.ui.phase)
        }
    }

    @Test fun messagesAreReadBackAndNonsenseIsNot() {
        val state = LudoState.new(LudoRules(LudoMode.Quick, true, true), 3).roll(6).state
        val seats = listOf(Seat.Friend("Abu হাই", avatar = "f:dev"), Seat.Friend("Sam", connected = false), Seat.Cpu("rosa"))
        for (m in listOf(
            LudoMsg.Hello(1, "Ana\tB=c", "id", "f:rosa"), LudoMsg.Leave, LudoMsg.Ask(4, null), LudoMsg.Ask(5, 3), LudoMsg.Emote(1, 2), LudoMsg.Ping,
            LudoMsg.Rejected(LudoMsg.Reason.Full), LudoMsg.Lobby(seats + Seat.Empty, 1, state.rules, "Abu"), LudoMsg.Table(state, seats, 2, "Abu"),
            LudoMsg.Seats(seats), LudoMsg.Roll(9, 6), LudoMsg.Move(10, 0), LudoMsg.Closed,
        )) assertEquals(m, LudoWire.decode(LudoWire.encode(m)))
        for (bad in listOf("", "HI", "ROLL\tn=1\tv=7", "MOVE\tn=1\tt=4", "ASK\tn=x\tt=roll", "ASK\tn=1", "EMOTE\tseat=0\te=99", "TABLE\tgame=x", "SEATS\tseats=e", "LOBBY\tseats=e,e\tyou=5"))
            assertNull(bad, LudoWire.decode(bad))
    }

    @Test fun roomCodes() {
        assertEquals("00276", LudoRooms.roomCode("192.168.1.20"))
        assertEquals("192.168.1.20" to 47_361, LudoRooms.parse("00276", "192.168.1.7"))
        assertEquals("192.168.1.20" to 5000, LudoRooms.parse(LudoRooms.roomCode("192.168.1.20", 5000)!!, "192.168.1.7"))
        assertNull(LudoRooms.parse("00276", null))
        assertNull(LudoRooms.parse("99999", "192.168.1.7"))
    }
}
