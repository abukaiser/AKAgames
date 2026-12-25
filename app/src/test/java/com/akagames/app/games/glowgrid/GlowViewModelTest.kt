package com.akagames.app.games.glowgrid

import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class GlowViewModelTest {
    private class Store : GameRecordStore {
        val bests = mutableMapOf<String, Int>()
        override suspend fun submitResult(gameId: String, value: Int, direction: ScoreDirection): Boolean {
            if (!direction.isBetter(value, bests[gameId])) return false
            bests[gameId] = value
            return true
        }
        override suspend fun markPlayed(gameId: String) = Unit
        override suspend fun increment(gameId: String) = 0
    }

    private val store = Store()
    private fun model(seed: Int = 1) = GlowViewModel(store, Random(seed))

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun GlowViewModel.playAny(): GlowMove {
        val g = state.value.game
        for (slot in 0..2) for (sq in 0 until 64) play(slot, sq % 8, sq / 8)?.let { return it }
        error("nothing fits: $g")
    }

    private fun GlowViewModel.playToTheEnd() {
        while (!state.value.game.over) playAny()
    }

    @Test fun `undo takes back a piece, three times a round`() {
        val vm = model()
        val seen = mutableListOf(vm.state.value.game)
        repeat(5) { vm.playAny(); seen += vm.state.value.game }
        repeat(3) { i ->
            assertTrue(vm.state.value.canUndo)
            vm.undo()
            assertEquals(seen[4 - i], vm.state.value.game)
        }
        assertFalse(vm.state.value.canUndo)
        vm.undo()
        assertEquals(seen[2], vm.state.value.game)
        vm.playAny()
        assertFalse("none left for the new piece either", vm.state.value.canUndo)
        vm.restart()
        assertEquals(GlowViewModel.UNDOS, vm.state.value.undosLeft)
    }

    @Test fun `the best score is kept at the end, on starting again and on leaving`() {
        val vm = model()
        vm.playToTheEnd()
        val first = vm.state.value.game.score
        assertEquals(first, store.bests["glowgrid"])
        assertTrue(vm.state.value.newBest)
        store.bests["glowgrid"] = 2
        vm.restart()
        vm.playAny()
        val early = vm.playAny().state.score
        vm.restart()
        assertEquals(maxOf(2, early), store.bests["glowgrid"])
        store.bests["glowgrid"] = 100_000
        vm.playToTheEnd()
        assertFalse(vm.state.value.newBest)
        assertEquals(100_000, store.bests["glowgrid"])
    }

    @Test fun `each mode keeps its round while the other is played`() {
        val vm = model()
        vm.playAny()
        val classic = vm.state.value.game
        vm.choose(GlowMode.Quest, 4)
        assertEquals(4, vm.state.value.game.level)
        val quest = vm.playAny().state
        assertTrue(vm.anyActive)
        vm.choose(GlowMode.Classic, 1)
        assertEquals(classic, vm.state.value.game)
        assertTrue("its undo too", vm.state.value.canUndo)
        vm.choose(GlowMode.Quest, 9)
        assertEquals(quest, vm.state.value.game)
    }

    @Test fun `a cleared quest level leads to the next, a lost one starts again`() {
        for (seed in 1..60) {
            val vm = model(seed)
            vm.choose(GlowMode.Quest, 1)
            vm.playToTheEnd()
            val won = vm.state.value.game.won
            assertEquals(if (won) 1 else null, store.bests["glowgrid_quest"])
            vm.restart()
            assertEquals(if (won) 2 else 1, vm.state.value.game.level)
            if (won) return
        }
        error("never won")
    }

    @Test fun `both rounds are saved and carried on`() {
        val vm = model()
        assertNull("nothing to save yet", vm.snapshot())
        repeat(4) { vm.playAny() }
        vm.undo()
        val classic = vm.state.value.game
        vm.choose(GlowMode.Quest, 3)
        vm.playAny()
        val quest = vm.state.value.game
        val (values, about) = vm.snapshot()!!
        assertEquals("Quest level 3, and Classic with ${classic.score} points", about)

        val again = model(2)
        assertTrue(again.resume(SavedGame.read(SavedGame.write(values))))
        assertEquals(quest, again.state.value.game)
        again.choose(GlowMode.Classic, 1)
        assertEquals(classic, again.state.value.game)
        assertEquals(2, again.state.value.undosLeft)
    }

    @Test fun `a damaged save is refused`() {
        val vm = model()
        vm.playAny()
        val good = vm.snapshot()!!.first
        val bad = listOf(
            "classic.colors" to "12", "classic.colors" to "9".repeat(64), "classic.tray" to "99,1,-1,0,-1,0", "classic.tray" to "1,0,-1,0,-1,0",
            "classic.numbers" to "0,-5,0,0,1,3", "classic.gems" to "-1", "classic.seed" to "x", "mode" to "quest",
        )
        for (b in bad) assertFalse("$b", model().resume(good + b))
        assertFalse(model().resume(emptyMap()))
        assertTrue(model().resume(good))
    }
}
