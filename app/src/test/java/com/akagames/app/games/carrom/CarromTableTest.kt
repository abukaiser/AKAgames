package com.akagames.app.games.carrom

import androidx.lifecycle.ViewModelStore
import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import com.akagames.app.games.eggcatcher.DelayFrames
import com.akagames.app.games.spades.Player
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

/** The table in (virtual) real time: turns, the computer, pausing, saving and the statistics. */
@OptIn(ExperimentalCoroutinesApi::class)
class CarromTableTest {
    @get:Rule val main = MainDispatcherRule()
    private val you = Player("You", null, 0, "you")
    private var stored: String? = null
    private val records = FakeRecordStore()

    private inline fun TestScope.withVm(seed: Int = 1, block: (CarromViewModel) -> Unit) {
        val vm = CarromViewModel(records, CarromStatsStore({ stored }, { stored = it }), Random(seed), DelayFrames { currentTime }, main.dispatcher)
        try { block(vm) } finally { vm.table.stop() }
    }

    private fun TestScope.until(what: String, millis: Long = 60_000, done: () -> Boolean) {
        val end = currentTime + millis
        while (!done()) { check(currentTime < end) { "waited in vain: $what" }; advanceTimeBy(16) }
        runCurrent()
    }

    private fun CarromTable.shoot(angle: Double = -PI / 2, power: Double = 0.8, x: Double = CarromBoard.CENTRE): Boolean { place(x); placed(); aim(angle, power); return release() }

    /** Puts a board of our own on the table. */
    private fun CarromViewModel.setUp(match: CarromMatch, vararg pieces: Triple<Int, Double, Double>, computer: Boolean = false) {
        val w = CarromWorld().also { w -> for ((i, x, y) in pieces) w.put(i, x, y) }
        val seats = if (computer) CarromTable.computerSeats(you, match.players, Random(2)) else CarromTable.phoneSeats(you, match.players)
        table.restore(CarromTable.Snapshot(match, w, seats, 0, CarromLevel.Easy))
    }

    @Test fun `a shot runs in real time and the turn passes to the other player`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.start(CarromRules(CarromMode.DiscPool), CarromOpponent.SamePhone, 2, CarromLevel.Easy, you)
            assertTrue(vm.ui.value.canAim)
            assertNull(vm.ui.value.mySeat)
            assertTrue(vm.table.shoot(power = 0.05))
            assertEquals(CarromPhase.Moving, vm.ui.value.phase)
            assertFalse("only one shot at a time", vm.table.shoot())
            val from = currentTime
            until("the shot to end") { vm.ui.value.phase == CarromPhase.Aiming }
            assertTrue("took ${currentTime - from} ms", currentTime - from in 400..6_000)
            assertEquals(1, vm.ui.value.match.turn)
            assertEquals(1, vm.ui.value.match.shots)
        }
    }

    @Test fun `the same shot ends the same at any frame rate`() = runTest(main.dispatcher) {
        val ends = listOf(4L, 16L, 33L, 90L).map { frame ->
            val clock = object : androidx.compose.runtime.MonotonicFrameClock {
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R { kotlinx.coroutines.delay(frame); return onFrame(currentTime * 1_000_000) }
            }
            val table = CarromTable(this, Random(5), main.dispatcher + clock, main.dispatcher)
            table.start(CarromRules(CarromMode.DiscPool), CarromTable.phoneSeats(you, 2), CarromLevel.Easy)
            table.shoot(power = 1.0)
            until("the break") { table.ui.value.phase == CarromPhase.Aiming }
            table.frame.value.let { it.x.toList() + it.y.toList() }.also { table.stop() }
        }
        assertEquals(1, ends.toSet().size)
    }

    @Test fun `the slider keeps the striker on the base line and off the coins`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.setUp(CarromMatch(CarromRules(CarromMode.DiscPool), left = listOf(1, 1)), Triple(1, 370.0, CarromBoard.BASE_Y), Triple(10, 200.0, 200.0))
            vm.table.place(-500.0)
            assertEquals(CarromBoard.CENTRE - CarromBoard.BASE_REACH, vm.ui.value.aim.x, 1e-9)
            vm.table.place(9999.0)
            assertEquals(CarromBoard.CENTRE + CarromBoard.BASE_REACH, vm.ui.value.aim.x, 1e-9)
            vm.table.place(375.0)
            assertTrue(vm.ui.value.aim.blocked)
            vm.table.aim(-PI / 2, 1.0)
            assertFalse("no shot from on top of a coin", vm.table.release())
            vm.table.placed()
            assertFalse(vm.ui.value.aim.blocked)
            assertTrue(kotlin.math.abs(vm.ui.value.aim.x - 370) >= CarromBoard.COIN_R + CarromBoard.STRIKER_R)
        }
    }

    @Test fun `letting go in the middle cancels the shot`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.start(CarromRules(), CarromOpponent.SamePhone, 2, CarromLevel.Easy, you)
            vm.table.aim(-1.2, 0.7)
            assertTrue(vm.ui.value.aim.pulling)
            vm.table.cancelAim()
            assertFalse(vm.table.release())
            assertEquals(0, vm.ui.value.match.shots)
        }
    }

    @Test fun `pocketing your coin keeps the turn, and the last one wins and is counted`() = runTest(main.dispatcher) {
        withVm { vm ->
            // Two whites on easy lines into the top corners.
            vm.setUp(CarromMatch(CarromRules(CarromMode.DiscPool), left = listOf(1, 9)), Triple(1, 555.0, 190.0), *Pieces.BLACK.map { Triple(it, 60.0, 120.0 + (it - 10) * 42) }.toTypedArray(), computer = true)
            val shot = CarromLessons.all.last().demo.shots.single()
            assertTrue(vm.table.shoot(shot.angle, shot.power, shot.x))
            until("the win") { vm.ui.value.phase == CarromPhase.Over }
            assertEquals(0, vm.ui.value.match.winner)
            advanceTimeBy(100)
            val s = CarromStats.parse(stored)
            assertEquals(CarromStats(played = 1, won = 1, coins = 1, streak = 1, bestStreak = 1), s)
            assertEquals(1, records.bests["carrom"])
            assertNull("a finished match isn't saved", vm.table.snapshot())
            vm.table.rematch()
            assertEquals("the other side breaks", 1, vm.ui.value.match.turn)
        }
    }

    @Test fun `pocketing the striker loses the turn and puts a coin back`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.setUp(CarromMatch(CarromRules(CarromMode.DiscPool), left = listOf(5, 9)), Triple(1, 60.0, 400.0), Triple(2, 60.0, 450.0), Triple(3, 60.0, 500.0), Triple(4, 60.0, 350.0), Triple(5, 60.0, 300.0), *Pieces.BLACK.map { Triple(it, 100.0 + (it - 10) * 40, 40.0) }.toTypedArray())
            val shot = CarromLessons.all.first { it.title == "Fouls" }.demo.shots.single()
            // Straight into the top right corner, past everything.
            vm.setUp(vm.ui.value.match, Triple(1, 60.0, 400.0), Triple(2, 60.0, 450.0), Triple(3, 60.0, 500.0), Triple(4, 60.0, 350.0), Triple(5, 60.0, 300.0), *Pieces.BLACK.map { Triple(it, 100.0 + (it - 10) * 40, 330.0) }.take(3).toTypedArray(), *(13..18).map { Triple(it, 60.0 + (it - 13) * 45, 250.0) }.toTypedArray())
            assertTrue(vm.table.shoot(shot.angle, shot.power, shot.x))
            until("the foul") { vm.ui.value.phase == CarromPhase.Aiming }
            assertEquals(CarromCall.StrikerFoul, vm.ui.value.news!!.calls.first())
            assertEquals(1, vm.ui.value.match.turn)
            assertEquals(listOf(6, 9), vm.ui.value.match.left)
            assertTrue("back on the board", vm.table.frame.value.on.count { it } == 15)
        }
    }

    @Test fun `pausing in mid-shot freezes it, and resuming finishes it as if nothing had happened`() = runTest(main.dispatcher) {
        fun run(pause: Boolean): List<Float> {
            var end = emptyList<Float>()
            withVm(seed = 3) { vm ->
                vm.start(CarromRules(CarromMode.DiscPool), CarromOpponent.SamePhone, 2, CarromLevel.Easy, you)
                vm.table.shoot(power = 1.0)
                advanceTimeBy(300)
                if (pause) {
                    vm.table.pause()
                    val frozen = vm.table.frame.value
                    advanceTimeBy(60_000)
                    assertTrue(frozen === vm.table.frame.value)
                    assertTrue(vm.ui.value.paused)
                    vm.table.resume()
                }
                until("the break") { vm.ui.value.phase == CarromPhase.Aiming }
                end = vm.table.frame.value.let { it.x.toList() + it.y.toList() }
            }
            return end
        }
        assertEquals(run(false), run(true))
    }

    @Test fun `the computer waits while paused and plays after`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.start(CarromRules(CarromMode.DiscPool), CarromOpponent.Computer, 2, CarromLevel.Medium, you)
            assertEquals(0, vm.ui.value.mySeat)
            vm.table.shoot(power = 0.02)
            until("the computer's turn") { vm.ui.value.match.turn == 1 }
            vm.table.pause()
            advanceTimeBy(30_000)
            assertEquals(1, vm.ui.value.match.shots)
            assertFalse("not your turn", vm.ui.value.canAim)
            vm.table.resume()
            until("the computer's shot") { vm.ui.value.match.shots >= 2 }
        }
    }

    @Test fun `whole matches against each level play out in every mode, for two and for four`() = runTest(main.dispatcher) {
        for ((i, mode) in CarromMode.entries.withIndex()) for (players in listOf(2, 4)) withVm(seed = 10 + i) { vm ->
            val level = CarromLevel.entries[(i + players / 2) % 3]
            // The computer plays every seat, so nobody has to.
            vm.table.pace = CarromPace.Quick
            vm.table.start(CarromRules(mode), CarromTable.computerSeats(you, players, Random(1)).map { it.copy(kind = SeatKind.Computer) }, level)
            var last = vm.ui.value.match
            until("$mode with $players on $level to end", 60 * 60_000L) {
                val m = vm.ui.value.match
                if (m.shots != last.shots) {
                    assertTrue("the turn stays or goes to the next seat", m.turn == last.turn || m.turn == last.nextTurn)
                    if (mode.hasColours) assertEquals(m.left, listOf(vm.table.frame.value.on.slice(Pieces.WHITE).count { it }, vm.table.frame.value.on.slice(Pieces.BLACK).count { it }))
                    last = m
                }
                vm.ui.value.phase == CarromPhase.Over
            }
            assertTrue(vm.ui.value.match.isOver)
        }
    }

    @Test fun `a saved match comes back as it was`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.start(CarromRules(CarromMode.Freestyle, target = 160), CarromOpponent.Computer, 4, CarromLevel.Hard, you)
            vm.table.shoot(power = 1.0)
            advanceTimeBy(200)
            // In the middle of the break: the save has the board after it.
            val s = vm.table.snapshot()!!
            until("the break") { vm.ui.value.phase == CarromPhase.Aiming }
            assertEquals(vm.ui.value.match, s.match)
            val back = CarromCodec.load(CarromCodec.save(s), you)!!
            assertEquals(s.match, back.match)
            assertEquals(s.seats, back.seats)
            assertEquals(s.level, back.level)
            for (i in 1 until Pieces.COUNT) { assertEquals(s.world.on[i], back.world.on[i]); if (s.world.on[i]) assertEquals(s.world.x[i], back.world.x[i], 0.0) }
            assertEquals("Freestyle vs computer (Hard), ${s.match.score(0)}–${s.match.score(1)}", CarromCodec.about(s))
            vm.table.restore(back)
            assertEquals(back.match, vm.ui.value.match)
        }
    }

    @Test fun `a broken save is refused`() {
        val good = CarromCodec.save(CarromTable.Snapshot(CarromMatch(CarromRules(CarromMode.DiscPool)), CarromWorld.rack(false, Random(1)), CarromTable.phoneSeats(you, 2), 0, CarromLevel.Easy))
        assertNotNull(CarromCodec.load(good, you))
        assertNull(CarromCodec.load(emptyMap(), you))
        for (key in listOf("match", "world", "seats")) assertNull(key, CarromCodec.load(good + (key to "nonsense"), you))
        assertNull("a coin missing", CarromCodec.load(good + ("world" to good.getValue("world").substringBeforeLast(";")), you))
    }

    @Test fun `with friends, a player who takes too long has the shot played for them`() = runTest(main.dispatcher) {
        withVm { vm ->
            vm.table.turnMillis = 5_000
            vm.start(CarromRules(CarromMode.DiscPool), CarromOpponent.SamePhone, 2, CarromLevel.Easy, you)
            advanceTimeBy(4_000)
            assertTrue(vm.ui.value.canAim)
            until("the shot", 10_000) { vm.ui.value.phase == CarromPhase.Moving }
        }
    }

    @Test fun `statistics count, survive as text and tell wins from losses`() {
        val classic = CarromMatch(CarromRules(), winner = 0, isOver = true)
        var s = CarromStats().afterMatch(classic, 0).afterMatch(classic, 0).afterMatch(classic, 1)
        assertEquals(CarromStats(played = 3, won = 2, lost = 1, streak = 0, bestStreak = 2), s)
        assertEquals(67, s.winPercent)
        s = s.afterMatch(CarromMatch(CarromRules(CarromMode.Freestyle), points = listOf(130, 60), winner = 0, isOver = true), 0)
        assertEquals(130, s.best)
        assertEquals(s, CarromStats.parse(s.format()))
        assertEquals("people sharing a phone", s.copy(played = s.played + 1), s.afterMatch(classic, null))
        assertEquals("a draw", s.copy(played = s.played + 1), s.afterMatch(classic.copy(winner = null), 0))
        assertEquals(CarromStats(), CarromStats.parse("rubbish"))
        assertNull(CarromStats().winPercent)
        val pending = CarromVerdict(classic, listOf(CarromCall.QueenPending), true, emptyList(), 1)
        assertEquals(1, CarromStats().afterShot(CarromMatch(CarromRules()), listOf(Pieces.QUEEN), pending).queens)
    }

    @Test fun `settings fall back when they make no sense, and locked designs stay locked`() {
        val s = CarromSettings.from(mapOf("level" to "Impossible", "target" to "7", "players" to "3", "striker" to "Mandala", "board" to "Walnut", "foul_coins" to "2"))
        assertEquals(CarromLevel.Easy, s.level)
        assertEquals(120, s.target)
        assertEquals(2, s.players)
        assertEquals(StrikerLook.Ivory, s.striker)
        assertEquals(BoardLook.Walnut, s.board)
        assertEquals(2, s.rules(CarromMode.Classic).foulCoins)
        assertEquals(StrikerLook.Mandala, CarromSettings.from(mapOf("striker" to "Mandala", "stats" to CarromStats(won = 12).format())).striker)
    }

    @Test fun `a match saved when the pieces were smaller opens with room for the bigger ones`() {
        // Nineteen coins packed as tightly as the old size allowed, and one against the cushion.
        val w = CarromWorld.rack(true, Random(1))
        for (i in 1 until Pieces.COUNT) w.put(i, 370 + (w.x[i] - 370) * 19 / 21.5, 370 + (w.y[i] - 370) * 19 / 21.5)
        w.put(1, 19.0, 370.0)
        val you = CarromSeat.guest(0)
        val seats = listOf(CarromSeat(you, SeatKind.Here), CarromSeat(CarromSeat.guest(1), SeatKind.Here))
        val saved = CarromCodec.save(CarromTable.Snapshot(CarromMatch(CarromRules()), w, seats, 0, CarromLevel.Easy))
        val back = CarromCodec.load(saved, you)!!.world
        for (i in 1 until Pieces.COUNT) {
            assertTrue("$i has room", back.on[i] && back.isFree(back.x[i], back.y[i], CarromBoard.COIN_R, except = i))
            assertTrue("$i is on the board", back.x[i] >= CarromBoard.COIN_R && back.x[i] <= CarromBoard.SIZE - CarromBoard.COIN_R)
        }
    }

    @Test fun `the tutorial's examples do what they say`() {
        fun fell(title: String) = DemoPlayer(CarromLessons.all.first { it.title == title }.demo).sunk
        assertEquals(10, CarromLessons.all.size)
        assertEquals(listOf(listOf(1)), fell("Pocket a coin"))
        assertEquals(listOf(listOf(Pieces.QUEEN), listOf(1)), fell("Cover the Queen"))
        assertEquals(listOf(listOf(Pieces.STRIKER)), fell("Fouls"))
        assertEquals(listOf(listOf(1)), fell("How to win"))
        assertTrue("no foul while showing power", fell("Power").none { Pieces.STRIKER in it })
    }
}
