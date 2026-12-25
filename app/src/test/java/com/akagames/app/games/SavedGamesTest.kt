package com.akagames.app.games

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import com.akagames.app.data.SavedGame
import com.akagames.app.games.arrows.ArrowTap
import com.akagames.app.games.arrows.ArrowsDifficulty
import com.akagames.app.games.arrows.ArrowsRules
import com.akagames.app.games.arrows.ArrowsViewModel
import com.akagames.app.games.blocks.BlocksLevels
import com.akagames.app.games.blocks.BlocksRules
import com.akagames.app.games.blocks.BlocksViewModel
import com.akagames.app.games.memory.MemoryViewModel
import com.akagames.app.games.numberslide.NumberSlideViewModel
import com.akagames.app.games.spades.SpadesAi
import com.akagames.app.games.spades.SpadesPhase
import com.akagames.app.games.spades.SpadesPlayers
import com.akagames.app.games.spades.SpadesRules
import com.akagames.app.games.spades.SpadesSave
import com.akagames.app.games.spades.SpadesState
import com.akagames.app.games.spades.SpadesViewModel
import com.akagames.app.games.tictactoe.Mark
import com.akagames.app.games.tictactoe.TicTacToeMode
import com.akagames.app.games.tictactoe.TicTacToeViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.random.Random

/** Leaving a game mid-round can save it; opening the game again carries on exactly where it was. */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedGamesTest {
    @get:Rule val main = MainDispatcherRule()

    /** Saves the way the app does: to text and back. */
    private fun throughText(values: Map<String, String>) = SavedGame.read(SavedGame.write(values))

    @Test fun `save text keeps every value`() {
        val values = mapOf("a" to "1,2,3", "b" to "", "c" to "x=y:z")
        assertEquals(values, throughText(values))
        assertEquals(listOf(1, -2, 3), SavedGame.ints("1,-2,3"))
        assertEquals(emptyList<Int>(), SavedGame.ints(""))
        assertNull(SavedGame.ints("1,x"))
    }

    /** A Spades hand part played: everyone has bid and a few tricks are down, one part way. */
    private fun midHand(): SpadesState {
        var s = SpadesRules.newGame(Random(5))
        while (s.phase == SpadesPhase.Bidding) s = SpadesRules.bid(s, s.turn, SpadesAi.bid(s, s.turn))
        repeat(14) {
            if (s.trickComplete) s = SpadesRules.collectTrick(s)
            s = SpadesRules.play(s, s.turn, SpadesRules.legalCards(s, s.turn).first())
        }
        return s.copy(scores = listOf(120, -40), bags = listOf(3, 7), handNumber = 4)
    }

    @Test fun `a spades game comes back card for card`() {
        val s = midHand()
        assertTrue(s.trick.isNotEmpty() && s.played.isNotEmpty())
        val players = SpadesPlayers.table("Ana", "priya", "hank", "otis")
        val (back, seated) = SpadesSave.read(throughText(SpadesSave.write(s, players)), "Ana")!!
        assertEquals(s, back)
        assertEquals(players, seated)
        // Last hand's result comes back too.
        val scored = SpadesRules.nextHand(s.copy(phase = SpadesPhase.HandOver), Random(2))
        val withLast = scored.copy(lastHand = com.akagames.app.games.spades.HandResult(listOf(4, 5), listOf(6, 7), listOf(42, -50), listOf(false, true)))
        assertEquals(withLast, SpadesSave.read(throughText(SpadesSave.write(withLast, players)), "Ana")!!.first)
        // Something that isn't a Spades game is refused.
        assertNull(SpadesSave.read(mapOf("target" to "300"), "Ana"))
        assertNull(SpadesSave.read(SpadesSave.write(s, players) + ("hand1" to "S14,S14"), "Ana"))
    }

    @Test fun `spades carries on from a saved game and the others keep playing`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(3), thinkMillis = 10, trickMillis = 10)
        assertNull("nothing to save in the lobby", vm.snapshot())
        val players = SpadesPlayers.table("Ana", "priya", "hank", "otis")
        vm.start(players)
        advanceUntilIdle()
        val (values, about) = vm.snapshot()!!
        assertTrue(about, about.startsWith("hand 1"))
        val (game, seated) = SpadesSave.read(throughText(values), "Ana")!!

        val again = SpadesViewModel(FakeRecordStore(), Random(4), thinkMillis = 10, trickMillis = 10)
        again.resume(game, seated)
        advanceUntilIdle()
        assertFalse(again.state.value.inLobby)
        assertEquals(game, again.state.value.game)
        assertEquals(players, again.state.value.players)
        // It's your bid, and the game goes on from there.
        assertEquals(SpadesRules.YOU, again.state.value.game.turn)
        again.bid(3)
        advanceUntilIdle()
        assertEquals(3, again.state.value.game.bids[SpadesRules.YOU])
        assertEquals(SpadesPhase.Playing, again.state.value.game.phase)
    }

    @Test fun `tic tac toe carries on, with the computer moving if it was its turn`() = runTest(main.dispatcher) {
        val vm = TicTacToeViewModel(FakeRecordStore(), Random(1), computerDelayMillis = 10)
        assertNull(vm.snapshot())
        vm.onCellTapped(4)
        advanceUntilIdle()
        val (values, about) = vm.snapshot()!!
        assertEquals("2 marks on the board", about)
        val again = TicTacToeViewModel(FakeRecordStore(), Random(2), computerDelayMillis = 10)
        assertTrue(again.resume(throughText(values)))
        assertEquals(vm.state.value.board, again.state.value.board)
        assertEquals(TicTacToeMode.VsComputer, again.state.value.mode)

        // Saved just as you moved: the computer answers when you come back.
        val waiting = values + ("cells" to "....X....") + ("toMove" to "O")
        val third = TicTacToeViewModel(FakeRecordStore(), Random(2), computerDelayMillis = 10)
        assertTrue(third.resume(waiting))
        advanceUntilIdle()
        assertEquals(1, third.state.value.board.cells.count { it == Mark.O })

        assertFalse(again.resume(values + ("cells" to "XXX......")))
        assertFalse(again.resume(mapOf("mode" to "VsComputer")))
    }

    @Test fun `memory match keeps the pairs found and the moves`() = runTest(main.dispatcher) {
        val vm = MemoryViewModel(FakeRecordStore(), Random(1), mismatchDelayMillis = 10)
        val cards = vm.state.value.game.cards
        val pair = cards.indices.filter { cards[it].symbol == cards[0].symbol }
        vm.onCardTapped(pair[0])
        vm.onCardTapped(pair[1])
        // One more card turned up: it goes back face down in the save.
        val other = cards.indices.first { !cards[it].matched && it !in pair }
        vm.onCardTapped(other)
        val (values, about) = vm.snapshot()!!
        assertEquals("1 of 8 pairs found in 1 move", about)
        val again = MemoryViewModel(FakeRecordStore(), Random(9))
        assertTrue(again.resume(throughText(values)))
        val g = again.state.value.game
        assertEquals(cards.map { it.symbol }, g.cards.map { it.symbol })
        assertEquals(1, g.pairsFound)
        assertEquals(1, g.moves)
        assertTrue(g.cards[pair[0]].faceUp && g.cards[pair[1]].matched)
        assertFalse(g.cards[other].faceUp)
        assertFalse(again.resume(values + ("symbols" to "1,1,1")))
    }

    @Test fun `number slide keeps the tiles where they were`() = runTest(main.dispatcher) {
        val vm = NumberSlideViewModel(FakeRecordStore(), Random(1))
        val g = vm.state.value.game
        val next = (0 until 9).first { com.akagames.app.games.numberslide.NumberSlideRules.move(g, it) != null }
        vm.onTileTapped(next)
        val (values, about) = vm.snapshot()!!
        assertEquals("1 move in", about)
        val again = NumberSlideViewModel(FakeRecordStore(), Random(7))
        assertTrue(again.resume(throughText(values)))
        assertEquals(vm.state.value.game, again.state.value.game)
        assertFalse(again.resume(values + ("tiles" to "1,2,3")))
    }

    @Test fun `block escape keeps the level, the blocks and Undo`() = runTest(main.dispatcher) {
        val vm = BlocksViewModel(FakeRecordStore())
        assertNull(vm.snapshot())
        val level = BlocksLevels.all[5]
        vm.play(level)
        var g = vm.state.value.game!!
        repeat(2) {
            val (id, to) = BlocksRules.hint(g)!!
            vm.move(id, to)
            g = vm.state.value.game!!
        }
        val (values, about) = vm.snapshot()!!
        assertEquals("${level.pack.label} level ${level.number}, 2 moves in", about)
        val again = BlocksViewModel(FakeRecordStore())
        assertTrue(again.resume(throughText(values)))
        assertEquals(g, again.state.value.game)
        assertEquals(level.pack, again.state.value.pack)
        again.undo()
        assertEquals(1, again.state.value.game!!.moves)
        assertFalse(again.resume(values + ("level" to "99999")))
        assertNotNull(vm.snapshot())
    }

    @Test fun `arrow out keeps the arrows gone, the hearts and the hints`() = runTest(main.dispatcher) {
        val vm = ArrowsViewModel(FakeRecordStore(), EmptyCoroutineContext)
        assertNull(vm.snapshot())
        vm.open(ArrowsDifficulty.Hard, 4)
        runCurrent()
        // Opening again keeps the level that is open.
        vm.open(ArrowsDifficulty.Easy, 1)
        runCurrent()
        assertNull(vm.snapshot())
        var g = vm.state.value.game!!
        assertEquals(ArrowsDifficulty.Hard, g.level.difficulty)
        val free = ArrowsRules.free(g)!!
        vm.tap(free.head)
        assertTrue(vm.state.value.last is ArrowTap.Out)
        g = vm.state.value.game!!
        val grid = ArrowsRules.occupancy(g)
        val blocked = g.arrows.first { !ArrowsRules.canLeave(g, it, grid) }
        vm.tap(blocked.head)
        assertTrue(vm.state.value.last is ArrowTap.Bumped)
        vm.hint()
        assertNotNull(vm.state.value.hint)
        g = vm.state.value.game!!
        assertEquals(1, g.hearts)
        assertEquals(0, g.hintsLeft)
        val (values, about) = vm.snapshot()!!
        assertEquals("Hard level 4, ${g.left} arrows left", about)
        val again = ArrowsViewModel(FakeRecordStore(), EmptyCoroutineContext)
        assertTrue(again.resume(throughText(values)))
        runCurrent()
        assertEquals(g, again.state.value.game)
        assertFalse(again.resume(values + ("hearts" to "0")))
        runCurrent()
        assertFalse(again.resume(values + ("difficulty" to "Silly")))
        runCurrent()
        // An arrow the level doesn't have: the level, afresh.
        assertTrue(again.resume(values + ("gone" to "9999")))
        runCurrent()
        assertEquals(ArrowsRules.start(ArrowsDifficulty.Hard, 4), again.state.value.game)
        // A save from before the levels were made harder starts that level afresh.
        val old = ArrowsViewModel(FakeRecordStore(), EmptyCoroutineContext)
        assertTrue(old.resume(values - "maker"))
        runCurrent()
        assertEquals(ArrowsRules.start(ArrowsDifficulty.Hard, 4), old.state.value.game)
        advanceUntilIdle()
    }
}
