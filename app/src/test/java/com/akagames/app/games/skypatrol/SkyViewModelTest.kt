package com.akagames.app.games.skypatrol

import androidx.compose.runtime.MonotonicFrameClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class SkyViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private inline fun TestScope.withVm(records: FakeRecordStore, frameMs: Long = 16, block: (SkyViewModel, ViewModelStore) -> Unit) {
        val store = ViewModelStore()
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(frameMs)
                return onFrame(currentTime * 1_000_000L)
            }
        }
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { SkyViewModel(records, Random(1), clock) } })[SkyViewModel::class]
        try {
            block(vm, store)
        } finally {
            store.clear()
        }
    }

    @Test fun `start, pause, resume and restart control the loop`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore()) { vm, _ ->
            advanceTimeBy(1_000)
            assertFalse(vm.isLoopRunning)
            assertEquals(0f, vm.state.value.game.time)
            vm.start()
            advanceTimeBy(1_000)
            assertTrue(vm.isLoopRunning)
            val t = vm.state.value.game.time
            assertTrue(t > 0.5f)
            vm.pause()
            assertFalse(vm.isLoopRunning)
            advanceTimeBy(1_000)
            assertEquals(t, vm.state.value.game.time)
            vm.moveBy(10f, 0f) // ignored while paused
            assertEquals(SkyRules.WIDTH / 2, vm.state.value.game.player.x)
            vm.start()
            vm.moveBy(10f, 0f)
            assertEquals(SkyRules.WIDTH / 2 + 10f, vm.state.value.game.player.x)
            vm.restart()
            assertFalse(vm.isLoopRunning)
            assertEquals(SkyStatus.Ready, vm.state.value.game.status)
        }
    }

    @Test fun `leaving the screen cancels the loop`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore()) { vm, store ->
            vm.start()
            advanceTimeBy(500)
            store.clear()
            runCurrent()
            val t = vm.state.value.game.time
            advanceTimeBy(2_000)
            assertEquals(t, vm.state.value.game.time)
            assertFalse(vm.isLoopRunning)
        }
    }

    @Test fun `game over stops the loop and saves the score`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        withVm(records) { vm, _ ->
            vm.start()
            // Sitting still, the plane is shot down well within ten minutes of play.
            advanceTimeBy(10 * 60 * 1_000L)
            runCurrent()
            val game = vm.state.value.game
            assertTrue(game.isOver)
            assertFalse(vm.isLoopRunning)
            if (game.score > 0) {
                assertEquals(listOf("skypatrol" to game.score), records.submissions)
                assertTrue(vm.state.value.newBest)
            }
            assertEquals("skypatrol", records.lastPlayed)
        }
    }

    @Test fun `difficulty and field height set up a waiting round at once, a running one keeps its own`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        withVm(records) { vm, _ ->
            vm.configure(SkyDifficulty.Hard, 200f)
            assertEquals(SkyDifficulty.Hard, vm.state.value.game.difficulty)
            assertEquals(200f, vm.state.value.game.height)
            vm.start()
            vm.configure(SkyDifficulty.Easy, SkyRules.HEIGHT)
            assertEquals(SkyDifficulty.Hard, vm.state.value.game.difficulty)
            // Game over on Hard saves under Hard's own best.
            advanceTimeBy(10 * 60 * 1_000L)
            runCurrent()
            val game = vm.state.value.game
            assertTrue(game.isOver)
            if (game.score > 0) assertEquals(listOf("skypatrol_hard" to game.score), records.submissions)
            // The next round uses the new settings.
            vm.restart()
            assertEquals(SkyDifficulty.Easy, vm.state.value.game.difficulty)
            assertEquals(SkyRules.HEIGHT, vm.state.value.game.height)
        }
    }

    @Test fun `the game runs at the same speed on slow, ordinary and fast screens`() = runTest(main.dispatcher) {
        for (frameMs in listOf(8L, 11L, 16L, 33L, 50L)) withVm(FakeRecordStore(), frameMs) { vm, _ ->
            vm.start()
            advanceTimeBy(3_000)
            assertEquals("a frame every $frameMs ms", 3f, vm.state.value.game.time, 0.03f + 2 * frameMs / 1000f)
        }
    }

    @Test fun `after a long stall the game carries on instead of jumping`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore(), 2_000) { vm, _ ->
            vm.start()
            advanceTimeBy(4_001)
            assertEquals(6 * SkyRules.STEP, vm.state.value.game.time, 0.001f)
        }
    }

    @Test fun `on a 120 frame screen the sky moves a little at every frame`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore(), 8) { vm, _ ->
            vm.start()
            advanceTimeBy(6_000)
            val seen = ArrayList<Float>()
            repeat(40) {
                advanceTimeBy(8)
                runCurrent()
                seen += vm.state.value.drawn().time
            }
            val moves = seen.zipWithNext { a, b -> b - a }
            assertTrue("$moves", moves.all { it in 0.007f..0.009f })
        }
    }

    @Test fun `what the screen around the sky shows stays the same while nothing on it changes`() = runTest(main.dispatcher) {
        withVm(FakeRecordStore()) { vm, _ ->
            vm.start()
            var changes = 0
            var last = vm.state.value.game.steady()
            repeat(300) {
                advanceTimeBy(16)
                runCurrent()
                val now = vm.state.value.game.steady()
                if (now != last) changes++
                last = now
            }
            // Five seconds: the banner goes, and a plane or two is shot down.
            assertTrue("$changes changes", changes in 1..25)
        }
    }
}
