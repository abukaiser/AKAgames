package com.akagames.app.games.skyline

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import com.akagames.app.sound.Sfx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RunViewModelTest {
    private class Memory : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = transform(data.value).also { data.value = it }
    }

    private class Records : GameRecordStore {
        var best: Int? = null
        override suspend fun submitResult(gameId: String, value: Int, direction: ScoreDirection): Boolean {
            if (!direction.isBetter(value, best)) return false
            best = value
            return true
        }
        override suspend fun markPlayed(gameId: String) = Unit
        override suspend fun increment(gameId: String) = 0
    }

    private val prefs = GamePrefsRepository(Memory())
    private val records = Records()
    private val now = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(now)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun model(coins: Int = 0): RunViewModel {
        runBlocking { prefs.set("skyline", "coins", coins.toString()) }
        return RunViewModel(prefs, records, Random(3), CoroutineScope(now)) { 100L }
    }

    /** Plays carefully to [metres], and then not at all until the run is over. */
    private fun RunViewModel.playOut(metres: Float = 0f) {
        val s = sim!!
        val player = AutoRunner(s)
        while (s.status == RunStatus.Running) { if (s.s < metres) player.think(); tick(1 / 60f) }
    }

    private fun stored() = runBlocking { prefs.prefs("skyline").first() }

    @Test fun `a run's coins and score are kept, once`() {
        val vm = model(20)
        vm.load(); vm.start(); vm.playOut(600f)
        val hud = vm.hud.value
        assertEquals(RunStatus.Over, hud.status)
        assertTrue(hud.tally.coins > 0)
        assertEquals(hud.tally.score, records.best)
        assertTrue(hud.newBest)
        val coins = hud.result!!.progress.coins
        assertTrue(coins >= 20 + hud.tally.coins)
        assertEquals(coins.toString(), stored()["coins"])
        repeat(60) { vm.tick(1 / 60f) }
        vm.unload()
        assertEquals("not counted again", coins.toString(), stored()["coins"])
    }

    @Test fun `carrying on costs more each time and the run is counted once`() {
        val vm = model(500)
        vm.load(); vm.start(); vm.playOut(400f)
        val first = vm.hud.value
        assertEquals(100, first.carryOn)
        vm.carryOn()
        assertEquals(RunStatus.Running, vm.hud.value.status)
        assertNull(vm.hud.value.result)
        vm.playOut(900f)
        val second = vm.hud.value
        assertEquals("dearer now", 200, second.carryOn)
        val won = second.result!!.finished.sumOf { it.reward } + (if (second.result!!.allThree) RunProgress.ALL_THREE else 0) + (second.result!!.stage?.reward ?: 0)
        assertEquals(500 - 100 + second.tally.coins + won, second.result!!.progress.coins)
        assertEquals(second.result!!.progress.coins.toString(), stored()["coins"])
    }

    @Test fun `leaving a run half way keeps its coins, and running again adds to them`() {
        val vm = model()
        vm.load(); vm.start()
        val player = AutoRunner(vm.sim!!)
        while (vm.sim!!.s < 500f) { player.think(); vm.tick(1 / 60f) }
        val got = vm.sim!!.coins
        assertTrue(got > 0)
        vm.load()
        val after = vm.progress.value!!.coins
        assertTrue(after >= got)
        vm.start(); vm.playOut(300f)
        assertTrue(vm.progress.value!!.coins >= after + vm.hud.value.tally.coins)
        vm.unload()
        assertNull(vm.sim)
    }

    @Test fun `without enough coins there is no carrying on, and no buying`() {
        val vm = model(0)
        vm.load(); vm.start(); vm.playOut()
        assertEquals(0, vm.hud.value.carryOn)
        vm.carryOn()
        assertEquals(RunStatus.Over, vm.hud.value.status)
        vm.buy(RunnerLook.Tara)
        assertFalse(RunnerLook.Tara in vm.progress.value!!.owned)
        assertNotNull(vm.hud.value.result)
    }

    @Test fun `the light drawing stays light all the way`() {
        val sim = RunSim(5)
        val player = AutoRunner(sim)
        sim.start()
        val drawing = RunCanvas(RunnerLook.Bao)
        val picture = Bitmap.createBitmap(412, 892, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        var most = 0
        var nanos = 0L
        var frames = 0
        while (sim.s < 2_500f && sim.status == RunStatus.Running) {
            repeat(12) { player.think(); sim.advance(1 / 60f) }
            val t = System.nanoTime()
            drawing.draw(canvas, 412f, 892f, sim, 1 / 60f)
            if (frames++ > 60) nanos += System.nanoTime() - t
            most = maxOf(most, drawing.drawn)
        }
        println("Skyline light drawing: at most $most triangles, ${nanos / (frames - 61) / 1000} microseconds a frame")
        assertTrue("$most triangles", most in 1_000..14_000)
    }

    @Test fun `its sounds are loaded only when it is opened`() =
        assertEquals(Sfx.entries.filter { it.onDemand && it.name.startsWith("Run") }, SkylineGame.sounds)
}
