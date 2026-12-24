package com.akagames.app.games.chess

import com.akagames.app.FakeRecordStore
import com.akagames.app.data.SavedGame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

/** A game against the computer from start to result: turns, clocks, undo, hints, pausing, saving and the statistics. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChessTableTest {
    private val main = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    /** Plays the moves it is given, in order; waits for ever when there are none left. */
    private class Script(vararg moves: String) : ChessBrain {
        val left = ArrayDeque(moves.toList())
        var asked = 0
        var closed = 0
        override suspend fun choose(game: ChessGame, level: ChessLevel, left: Long?): ChessMove? {
            asked++
            return ChessMove.of(this.left.removeFirstOrNull() ?: CompletableDeferred<String>().await())
        }
        override suspend fun hint(game: ChessGame) = game.now.moves.first { it.uci == "g1f3" }
        override fun close() { closed++ }
        override val name = "Script"
    }

    private class Table(scope: TestScope, val brain: Script) {
        var stored = mapOf<String, String>()
        val records = FakeRecordStore()
        val vm = ChessViewModel(records, ChessArchive(records, { stored }, { stored = stored + it }), brain, Random(1), { scope.currentTime }, { 1_000 + scope.currentTime }, pause = 100)
        val ui get() = vm.ui.value
        val stats get() = ChessStats.parse(stored["stats"])
        val history get() = ChessRecord.list(stored["history"])
        fun play(uci: String) = vm.move(ChessMove.of(uci)!!)
    }
    private fun test(vararg replies: String, block: TestScope.(Table) -> Unit) = runTest(main) { val t = Table(this, Script(*replies)); block(t); t.vm.stop() }

    @Test fun `a game won, counted once`() = test("e7e5", "b8c6", "g8f6") { t ->
        t.vm.start(ChessLevel.Medium, PlayAs.White, ChessTime.None, "Abu")
        assertFalse("not legal", t.play("e2e5"))
        assertTrue(t.play("e2e4"))
        assertTrue(t.ui.thinking)
        assertFalse("not my turn", t.play("d2d4"))
        advanceTimeBy(101); assertEquals(listOf("e4", "e5"), t.ui.game.sans)
        t.play("f1c4"); advanceTimeBy(101)
        t.play("d1h5"); advanceTimeBy(101)
        t.play("h5f7"); runCurrent()
        assertEquals(EndReason.Checkmate, t.ui.game.end!!.reason)
        assertFalse(t.play("a2a3"))
        assertEquals(303, t.ui.millis)
        assertEquals(ChessTally(won = 1, moves = 4, best = ChessLevel.Medium), t.stats.computer)
        assertEquals(ChessTally(), t.stats.friends)
        val r = t.history.single()
        assertEquals("Abu", r.whiteName); assertEquals("Computer (Medium)", r.blackName); assertEquals(7, r.plies)
        assertEquals(t.ui.game.now, r.game()!!.now)
        assertTrue("the engine sleeps", t.brain.closed > 0)
        assertFalse(t.ui.canUndo); assertNull(t.vm.snapshot())
    }

    @Test fun `playing Black the computer begins`() = test("e2e4", "d2d4") { t ->
        t.vm.start(ChessLevel.Easy, PlayAs.Black, ChessTime.None, "Abu")
        assertFalse(t.ui.canUndo)
        advanceTimeBy(101)
        assertEquals(listOf("e4"), t.ui.game.sans)
        assertFalse("its first move can't be taken back", t.ui.canUndo)
        t.play("e7e5"); advanceTimeBy(101)
        assertTrue(t.ui.canUndo)
        t.vm.undo()
        assertEquals(listOf("e4"), t.ui.game.sans); assertTrue(t.ui.myTurn)
    }

    @Test fun `random sides come up both ways`() = test { t ->
        val sides = (1..30).map { t.vm.start(ChessLevel.Easy, PlayAs.Random, ChessTime.None, "A"); t.ui.mySide }
        assertEquals(2, sides.toSet().size)
    }

    @Test fun `undo takes back your move and the answer, and stops a search`() = test("e7e5", "b8c6") { t ->
        t.vm.start(ChessLevel.Easy, PlayAs.White, ChessTime.Five, "A")
        advanceTimeBy(5_000); t.play("e2e4"); advanceTimeBy(101)
        assertEquals(294_999, t.ui.clock!!.left(ChessSide.White, currentTime))
        advanceTimeBy(7_000); t.play("g1f3"); advanceTimeBy(101)
        assertEquals(4, t.ui.game.plies)
        t.vm.undo()
        assertEquals(listOf("e4", "e5"), t.ui.game.sans)
        assertEquals("the time comes back too", 295_000, t.ui.clock!!.left(ChessSide.White, currentTime))
        t.play("d2d4"); runCurrent()
        assertTrue(t.ui.thinking)
        t.vm.undo()
        assertEquals("only your own move was there to take back", listOf("e4", "e5"), t.ui.game.sans)
        assertTrue(t.ui.myTurn && !t.ui.thinking)
        t.vm.undo(); assertEquals(0, t.ui.game.plies); assertFalse(t.ui.canUndo); t.vm.undo()
        advanceTimeBy(1_000); assertEquals(0, t.ui.game.plies)
    }

    @Test fun `a hint is shown, not played`() = test("e7e5") { t ->
        t.vm.start(ChessLevel.Easy, PlayAs.White, ChessTime.None, "A")
        t.vm.hint(); assertTrue(t.ui.hinting); runCurrent()
        assertEquals("g1f3", t.ui.hint!!.uci); assertEquals(1, t.ui.hintNo); t.vm.hint(); assertEquals("pointed out again", 2, t.ui.hintNo); assertEquals("g1f3", t.ui.hint!!.uci); assertEquals(0, t.ui.game.plies)
        t.play("e2e4"); assertNull(t.ui.hint)
        t.vm.hint(); assertFalse("not on the computer's turn", t.ui.hinting)
    }

    @Test fun `running out of time loses, for either side`() = test("e7e5") { t ->
        t.vm.start(ChessLevel.Easy, PlayAs.White, ChessTime.One, "A")
        advanceTimeBy(59_999); assertFalse(t.ui.game.isOver)
        advanceTimeBy(2)
        assertEquals(ChessEnd(EndReason.Timeout, ChessSide.Black), t.ui.game.end)
        assertEquals(1, t.stats.computer.lost)
        t.vm.restart(); t.play("e2e4"); advanceTimeBy(101); t.play("d2d4")
        advanceTimeBy(60_001)
        assertEquals(ChessEnd(EndReason.Timeout, ChessSide.White), t.ui.game.end)
        assertEquals(1, t.stats.computer.won)
    }

    @Test fun `pausing stops the clocks and the computer`() = test("e7e5", "b8c6") { t ->
        t.vm.start(ChessLevel.Easy, PlayAs.White, ChessTime.One, "A")
        t.play("e2e4"); advanceTimeBy(40)
        t.vm.pause(); advanceTimeBy(500_000)
        assertEquals("nothing happened", 1, t.ui.game.plies); assertFalse(t.play("d2d4"))
        assertEquals(59_960, t.ui.clock!!.left(ChessSide.Black, currentTime))
        t.vm.resume(); advanceTimeBy(101)
        assertEquals("it thinks again", 2, t.ui.game.plies)
        assertEquals(2, t.brain.asked)
    }

    @Test fun `saving and carrying on`() = test("e7e5", "b8c6") { t ->
        t.vm.start(ChessLevel.Hard, PlayAs.White, ChessTime.Ten, "A")
        assertNull("nothing to save yet", t.vm.snapshot())
        advanceTimeBy(3_000); t.play("e2e4"); advanceTimeBy(101); advanceTimeBy(2_000)
        val text = SavedGame.write(t.vm.snapshot()!!.write())
        assertEquals("Hard, you are White, move 2", t.vm.snapshot()!!.about())
        t.vm.stop(); advanceTimeBy(100_000)
        t.vm.restore(ChessSave.read(SavedGame.read(text))!!, "A")
        assertEquals(listOf("e4", "e5"), t.ui.game.sans); assertEquals(ChessLevel.Hard, t.ui.level)
        assertEquals(594_999, t.ui.clock!!.left(ChessSide.White, currentTime))
        t.play("g1f3"); advanceTimeBy(101); t.vm.undo()
        assertEquals(2, t.ui.game.plies)
        for (bad in listOf("", "moves=e2e5\nside=White", "moves=e2e4\nside=White\ntime=Ten\nclocks=1,2\nstarted=1", "moves=f2f3 e7e5 g2g4 d8h4\nside=White\nstarted=1")) assertNull(bad, ChessSave.read(SavedGame.read(bad)))
    }

    @Test fun `statistics and history survive the trip`() {
        fun r(at: Long, winner: ChessSide?, level: ChessLevel?, why: EndReason = EndReason.Resignation) = ChessRecord(at, ChessSide.White, "A|b\n", "Zoë = x", level, ChessTime.Five, ChessEnd(why, winner), "e2e4 e7e5 g1f3", 5_000)
        val all = listOf(r(1, ChessSide.White, ChessLevel.Hard), r(2, ChessSide.White, ChessLevel.Easy), r(3, ChessSide.Black, ChessLevel.Master), r(4, null, null, EndReason.Agreement))
        val s = all.fold(ChessStats(), ChessStats::plus)
        assertEquals(ChessTally(2, 1, 0, 6, ChessLevel.Hard), s.computer); assertEquals(67, s.computer.winPercent)
        assertEquals(ChessTally(drawn = 1, moves = 2), s.friends)
        assertEquals(s, ChessStats.parse(s.format())); assertEquals(ChessStats(), ChessStats.parse(null)); assertEquals(ChessStats(), ChessStats.parse("x;;;"))
        assertEquals(all, ChessRecord.list(all.joinToString("\n") { it.format() } + "\nbroken|line"))
        assertEquals(EndReason.Agreement, all[3].game()!!.end!!.reason)
        assertNotNull(ChessSettings.from(emptyMap()))
        val on = ChessSettings.from(mapOf("board" to "Ocean", "pieces" to "Flat", "animate" to "off", "show_moves" to "off", "show_last" to "off", "view" to "White", "level" to "Master", "time" to "Three", "play_as" to "Black"))
        assertEquals(ChessSettings(board = BoardTheme.Ocean, pieces = PieceTheme.Flat, animate = false, showMoves = false, showLast = false, view = ChessView.White, level = ChessLevel.Master, time = ChessTime.Three, playAs = PlayAs.Black), on)
        assertEquals(ChessSettings(), ChessSettings.from(mapOf("board" to "Nope", "level" to "?", "time" to "")))
    }

    @Test fun `pieces slide from where they were`() {
        val g = ChessGame.replay("e2e4 d7d5 e4d5 g8f6 g1f3 g7g6 f1b5")!!
        fun s(a: Int, b: Int) = slides(g.positions[a], g.positions[b]).map { Triple(it.code, it.from?.let(::squareName), it.to?.let(::squareName)) }
        assertEquals(listOf(Triple(1, "e2", "e4")), s(0, 1))
        assertEquals("the taken pawn goes", listOf(Triple(-1, "d5", null), Triple(1, "e4", "d5")), s(2, 3))
        assertEquals("two moves back", setOf(Triple(3, "b5", "f1"), Triple(-1, "g6", "g7")), s(7, 5).toSet())
        val castle = ChessPosition.parse("4k3/8/8/8/8/8/8/4K2R w K - 0 1")!!
        assertEquals(setOf("e1g1", "h1f1"), slides(castle, castle.after(ChessMove.of("e1g1")!!)).map { squareName(it.from!!) + squareName(it.to!!) }.toSet())
        val queen = ChessPosition.parse("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")!!
        assertEquals(listOf(Slide(5, 48, 56)), slides(queen, queen.after(ChessMove.of("a7a8q")!!)))
    }

    @Test fun `lines show where a piece can go`() {
        fun ends(fen: String, from: String): Set<String> {
            val p = ChessPosition.parse(fen)!!; val s = (0..63).first { squareName(it) == from }
            return lineEnds(s, p.movesFrom(s).map { it.to }.distinct(), p.kind(s) == PieceKind.Knight).map(::squareName).toSet()
        }
        assertEquals("one line each way, to the last square", setOf("a4", "h4", "d1", "d7"), ends("4k3/3p4/8/8/3R4/8/8/4K3 w - - 0 1", "d4"))
        assertEquals(setOf("e4", "d3"), ends("4k3/8/8/8/8/3p4/4P3/4K3 w - - 0 1", "e2"))
        assertEquals("every jump by itself", setOf("f3", "h3", "e2"), ends("4k3/8/8/8/8/8/8/4K1N1 w - - 0 1", "g1"))
        fun way(a: String, b: String) = wayPoints((0..63).first { squareName(it) == a }, (0..63).first { squareName(it) == b }, true).map(::squareName)
        assertEquals(listOf("g1", "g3", "f3"), way("g1", "f3")); assertEquals(listOf("g1", "e1", "e2"), way("g1", "e2")); assertEquals(listOf("b8", "b6", "a6"), way("b8", "a6"))
    }
}
