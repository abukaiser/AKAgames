package com.akagames.app.games.carrom

import androidx.compose.runtime.MonotonicFrameClock
import com.akagames.app.FakeRecordStore
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.math.PI
import kotlin.random.Random

/** Two and four phones at one table, talking over the loopback network. */
@OptIn(ExperimentalCoroutinesApi::class)
class CarromFriendsTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    /** Shots run faster than life: every frame is worth 16 ms but takes about one. */
    private class FastFrames : MonotonicFrameClock {
        private var now = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R { delay(1); now += 16_000_000; return onFrame(now) }
    }

    private class Phone(val vm: CarromFriendsViewModel, val stats: () -> CarromStats) {
        val room get() = vm.friends.value
        val ui get() = vm.table.ui.value
        fun board() = vm.table.frame.value.let { f -> (1 until Pieces.COUNT).filter { f.on[it] }.map { Triple(it, f.x[it], f.y[it]) } }
        fun shoot(angle: Double = -PI / 2, power: Double = 0.7): Boolean { vm.table.aim(angle, power); return vm.table.release() }
    }

    private suspend fun until(what: String, done: () -> Boolean) = try {
        withTimeout(25_000) { while (!done()) delay(5) }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) { throw AssertionError("waited in vain: $what", e) }

    private fun phone(seed: Int, address: String? = "192.168.1.30"): Phone {
        var stored: String? = null
        val vm = CarromFriendsViewModel(FakeRecordStore(), CarromStatsStore({ stored }, { stored = it }), Random(seed), discovery = null, frames = main + FastFrames(), localAddress = { address })
        vm.setPace(CarromPace.Quick)
        return Phone(vm) { CarromStats.parse(stored) }
    }

    private suspend fun Phone.join(host: Phone, name: String, id: String = "phone-$name") {
        assertTrue(vm.join("127.0.0.1:${host.vm.hostPort}", name, "", id))
        until("$name in the room") { room.step == CarromFriendsStep.Waiting || room.step == CarromFriendsStep.Playing }
    }

    private suspend fun withPhones(n: Int, block: suspend (List<Phone>) -> Unit) {
        val phones = List(n) { phone(it + 1) }
        try { block(phones) } finally { phones.reversed().forEach { it.vm.back() } }
    }

    /** Whoever's turn it is shoots, and everyone ends with the same board and the same match. */
    private suspend fun round(phones: List<Phone>, power: Double = 0.6) {
        val before = phones[0].ui.match.shots
        until("someone may shoot") { phones.count { it.ui.canAim } == 1 }
        val shooter = phones.single { it.ui.canAim }
        assertEquals("the right phone", shooter.ui.match.turn, shooter.room.mySeat)
        assertTrue(shooter.shoot(-PI / 2 + 0.03 * before, power))
        until("everyone to see the shot out") { phones.all { it.ui.match.shots == before + 1 && it.ui.phase == CarromPhase.Aiming || it.ui.phase == CarromPhase.Over } }
        val seen = phones.map { it.ui.match to it.board() }
        assertEquals("all phones agree after shot $before", 1, seen.toSet().size)
    }

    @Test fun twoPhonesPlayTheSameMatch(): Unit = runBlocking(main) {
        withPhones(2) { (host, sam) ->
            host.vm.host("Abu", "", 2, CarromRules(CarromMode.Freestyle, target = 80), CarromLevel.Easy)
            until("a code") { host.room.code != null }
            assertEquals(1, host.room.seats.count { it == Seat.Empty })
            assertFalse(sam.vm.join("not a code", "Sam", "", "phone-sam"))
            assertEquals(CarromProblem.BadCode, sam.room.problem)
            sam.join(host, "Sam")
            assertEquals("Abu", sam.room.hostName)
            assertEquals(80, sam.room.rules.target)
            assertEquals(1, sam.room.mySeat)
            assertEquals(Seat.Friend("Sam"), host.room.seats[1])
            host.vm.startMatch()
            until("the table") { sam.ui.phase == CarromPhase.Aiming }
            assertEquals(1, sam.ui.mySeat)
            assertFalse("not Sam's turn", sam.shoot())
            repeat(6) { if (!host.ui.match.isOver) round(listOf(host, sam)) }
        }
    }

    @Test fun fourPhonesPlayAsTwoTeams(): Unit = runBlocking(main) {
        withPhones(4) { phones ->
            val (host, ana, ben, cy) = phones
            host.vm.host("Host", "", 4, CarromRules(CarromMode.DiscPool), CarromLevel.Easy)
            until("a code") { host.room.code != null }
            ana.join(host, "Ana"); ben.join(host, "Ben"); cy.join(host, "Cy")
            assertEquals(listOf("Host", "Ana", "Ben", "Cy"), host.room.seats.map { (it as Seat.Friend).name })
            // The host picks Ana as partner: she moves across the board.
            host.vm.makePartner(1)
            until("the seats to change") { ana.room.mySeat == 2 && ben.room.mySeat == 1 }
            // A fifth phone finds it full.
            val late = phone(9)
            late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "phone-late")
            until("full") { late.room.problem == CarromProblem.Full }
            host.vm.startMatch()
            until("the table") { phones.all { it.ui.phase == CarromPhase.Aiming } }
            assertEquals(CarromMatch.teamOf(host.room.mySeat!!), CarromMatch.teamOf(ana.room.mySeat!!))
            repeat(8) { round(phones, power = 0.35) }
            assertEquals("everyone has had a turn", 8, host.ui.match.shots)
        }
    }

    @Test fun aPhoneThatDropsOutIsPlayedForAndGetsItsSeatBack(): Unit = runBlocking(main) {
        withPhones(2) { (host, sam) ->
            host.vm.host("Abu", "", 2, CarromRules(CarromMode.DiscPool), CarromLevel.Easy)
            until("a code") { host.room.code != null }
            sam.join(host, "Sam")
            host.vm.startMatch()
            until("the table") { sam.ui.phase == CarromPhase.Aiming }
            // The Wi-Fi drops in the middle of the match. Sam's phone finds its own way back to its seat.
            round(listOf(host, sam), power = 0.3)
            val old = sam.vm.link!!
            old.cut()
            until("Sam to be back") { sam.vm.link.let { it != null && it !== old } && !sam.room.reconnecting && sam.room.step == CarromFriendsStep.Playing && host.room.seats[1] == Seat.Friend("Sam") }
            assertEquals(1, sam.room.mySeat)
            until("both to be at the same shot") { sam.ui.match == host.ui.match && sam.ui.phase == CarromPhase.Aiming }
            round(listOf(host, sam), power = 0.3)
            // Now Sam leaves for good: the computer takes the seat and the match goes on.
            sam.vm.back()
            until("the computer to sit down") { host.room.seats[1] is Seat.Cpu }
            val shots = host.ui.match.shots
            until("the match to go on") {
                if (host.ui.canAim) host.shoot(power = 0.3)
                host.ui.match.shots >= shots + 3
            }
            assertEquals(CarromFriendsStep.Menu, sam.room.step)
        }
    }

    @Test fun joiningAfterTheStartIsRefusedAndClosingEndsItForAll(): Unit = runBlocking(main) {
        withPhones(3) { (host, sam, late) ->
            host.vm.host("Abu", "", 2, CarromRules(), CarromLevel.Easy)
            until("a code") { host.room.code != null }
            sam.join(host, "Sam")
            host.vm.startMatch()
            until("the table") { sam.ui.phase == CarromPhase.Aiming }
            late.vm.join("127.0.0.1:${host.vm.hostPort}", "Late", "", "phone-late")
            until("refused") { late.room.problem == CarromProblem.Started }
            host.vm.back()
            until("closed") { sam.room.problem == CarromProblem.Closed }
        }
        val alone = phone(5, address = null)
        assertFalse(alone.vm.join("00276", "Sam", "", "x"))
        assertEquals(CarromProblem.NoNetwork, alone.room.problem)
        val lost = phone(6)
        lost.vm.join("127.0.0.1:1", "Sam", "", "x")
        until("no such room") { lost.room.problem == CarromProblem.CantReach }
    }

    @Test fun messagesSurviveTheTripAndNonsenseIsIgnored() {
        val match = CarromMatch(CarromRules(CarromMode.Classic, foulCoins = 2), 4, turn = 3, left = listOf(4, 6), queen = QueenState.Pending, shots = 17)
        val world = CarromWorld.rack(true, Random(3))
        val seats = listOf(Seat.Friend("A, b~\t=ü"), Seat.Cpu("nora").takeIf { com.akagames.app.games.spades.SpadesPlayers.byId("nora") != null } ?: Seat.Empty, Seat.Friend("Off", connected = false), Seat.Empty)
        for (m in listOf(
            CarromMsg.Hello(1, "Zoë", "id-1"), CarromMsg.Leave, CarromMsg.Ping, CarromMsg.Closed, CarromMsg.Rejected(CarromMsg.Reason.Full),
            CarromMsg.Shot(2, 17, CarromShot(301.123456789, -1.2345678901, 0.7)), CarromMsg.Aim(1, 3, CarromAim(200.0, -1.0, 0.4, pulling = true)),
            CarromMsg.Lobby(seats, null, CarromRules(CarromMode.Freestyle, 160), "Host"),
        )) assertEquals(m, CarromWire.decode(CarromWire.encode(m)))
        val table = CarromWire.decode(CarromWire.encode(CarromMsg.Table(match, world, listOf(CarromCall.QueenPending), listOf(3), seats, 2, "Host"))) as CarromMsg.Table
        assertEquals(match, table.match)
        assertEquals(seats, table.seats)
        assertTrue((1 until Pieces.COUNT).all { table.world.x[it] == world.x[it] && table.world.y[it] == world.y[it] })
        for (bad in listOf("", "HACK", "SHOT\tseat=1", "SHOT\tseat=1\tn=1\tshot=NaN:1:1", "TABLE\tmatch=1", "AIM\tseat=0\tn=0\taim=99999:0:1", "LOBBY\tseats=e", "TABLE\t%%%")) assertNull(bad, CarromWire.decode(bad))
    }

    @Test fun aPhoneCannotPlayAnIllegalShotOrSomeoneElsesTurn(): Unit = runBlocking(main) {
        val sent = mutableListOf<Pair<Int, CarromMsg>>()
        val room = CarromRoom("Host", "", 2, CarromRules(CarromMode.DiscPool), CarromLevel.Easy, { k, m -> sent += k to m })
        val scope = kotlinx.coroutines.CoroutineScope(main + kotlinx.coroutines.Job())
        room.table = CarromTable(scope, Random(1), main + FastFrames(), main, room)
        room.onMessage(7, CarromMsg.Hello(CarromWire.PROTOCOL, "Sam", "sam"))
        room.start()
        // Sam's phone tries to play the host's shot: it is told where things stand instead.
        sent.clear()
        room.onMessage(7, CarromMsg.Shot(0, 0, CarromShot(370.0, -PI / 2, 1.0)))
        assertEquals(CarromPhase.Aiming, room.table.ui.value.phase)
        assertTrue(sent.single().second is CarromMsg.Table)
        room.table.aim(-PI / 2, 0.05)
        assertTrue(room.table.release())
        until("Sam's turn") { room.table.ui.value.match.turn == 1 }
        for (bad in listOf(CarromShot(-50.0, -PI / 2, 1.0), CarromShot(370.0, -PI / 2, 40.0), CarromShot(740.0, 0.0, 0.5))) {
            sent.clear()
            room.onMessage(7, CarromMsg.Shot(1, 1, bad))
            assertEquals("$bad", CarromPhase.Aiming, room.table.ui.value.phase)
            assertTrue(sent.any { it.second is CarromMsg.Table })
        }
        room.onMessage(7, CarromMsg.Shot(1, 1, CarromShot(370.0, -PI / 2, 0.3)))
        assertEquals(CarromPhase.Moving, room.table.ui.value.phase)
        until("the host's turn") { room.table.ui.value.match.turn == 0 && room.table.ui.value.phase == CarromPhase.Aiming }
        room.table.aim(-PI / 2, 0.05)
        assertTrue(room.table.release())
        until("Sam's turn again") { room.table.ui.value.match.turn == 1 && room.table.ui.value.phase == CarromPhase.Aiming }
        // Sam's phone drops out: the seat is kept, and the computer plays the turn meanwhile.
        room.onGone(7)
        assertEquals(Seat.Friend("Sam", connected = false), room.view.value.seats[1])
        until("the computer to play for Sam") { room.table.ui.value.match.shots >= 4 }
        // A phone with another version is turned away.
        sent.clear()
        room.onMessage(8, CarromMsg.Hello(99, "Old", "old"))
        assertEquals(CarromMsg.Rejected(CarromMsg.Reason.Version), sent.single().second)
        room.table.stop()
    }
}
