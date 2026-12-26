package com.akagames.app.games.skyline

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.random.Random

/** What the screen shows round the run. It changes only at turning points; the score and coins are beside it. */
data class RunHud(
    val status: RunStatus = RunStatus.Ready,
    /** Counts the runs, so that each new one is drawn afresh. */
    val run: Int = 0,
    val result: RunResult? = null,
    val tally: RunTally = RunTally(),
    val newBest: Boolean = false,
    /** What carrying on would cost now; 0 when it can't be done. */
    val carryOn: Int = 0,
)

/**
 * Runs Skyline Sprint: the run itself, tied to the screen's frames, and your coins, characters and
 * missions. [saving] is where the results are written, so that they are kept even if you leave at once.
 */
class RunViewModel(
    private val prefs: GamePrefsRepository,
    private val records: GameRecordStore,
    private val random: Random,
    private val saving: CoroutineScope,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
) : ViewModel() {
    val progress: StateFlow<RunProgress?> = prefs.prefs(SkylineGame.ID)
        .map { RunProgress.from(it).on(today()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var sim: RunSim? = null
        private set

    /** Ticks with every frame of a run, for the light drawing and the power-ups' rings. */
    val frame = mutableLongStateOf(0L)
    val score = mutableIntStateOf(0)
    val coins = mutableIntStateOf(0)

    private val _hud = MutableStateFlow(RunHud())
    val hud: StateFlow<RunHud> = _hud.asStateFlow()

    /** Called for each thing that happens in the run, for sounds and buzzes. */
    var onEvent: (RunEvent) -> Unit = {}

    private var loop: Job? = null
    /** Your coins and missions as they were before this run: its results are worked out from these. */
    private var before = RunProgress()
    /** The run's results are written once, unless it was carried on after that. */
    private var settled = false

    val isLoopRunning get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SkylineGame.ID) }
    }

    /** A new run, standing ready. */
    fun load() {
        settle()
        // The last run's frames may still be playing out: a run standing ready needs none.
        stopLoop()
        before = (progress.value ?: RunProgress()).on(today())
        // Straight after a run, its result may not have been read back yet.
        _hud.value.result?.let { before = it.progress.on(today()) }
        settled = false
        sim = RunSim(random.nextInt()).also { it.onEvent = ::happened }
        score.intValue = 0
        coins.intValue = 0
        _hud.update { RunHud(run = it.run + 1) }
        frame.longValue++
    }

    /** Leaves the run. What was collected in it is kept. */
    fun unload() {
        settle()
        stopLoop()
        sim = null
        _hud.update { RunHud(run = it.run) }
    }

    fun start() {
        sim?.start() ?: return
        status()
        startLoop()
    }

    fun pause() {
        sim?.pause()
        status()
    }

    /** Starts or stops the frames as the screen comes and goes. */
    fun setActive(on: Boolean) { if (on) startLoop() else stopLoop() }

    fun swerve(dir: Int) { sim?.swerve(dir) }
    fun jump() { sim?.jump() }
    fun slide() { sim?.slide() }

    /** Goes on from where the run ended, for coins: dearer each time. */
    fun carryOn() {
        val s = sim ?: return
        val price = _hud.value.carryOn
        if (price == 0 || !s.carryOn()) return
        // Paid for now; the whole run, both halves of it, is counted again when it ends.
        val paid = _hud.value.result!!.progress.let { it.copy(coins = it.coins - price) }
        write(paid)
        before = before.copy(coins = before.coins - price)
        settled = false
        _hud.update { it.copy(result = null, newBest = false, carryOn = 0) }
        status()
        startLoop()
    }

    private fun happened(e: RunEvent) = onEvent(e)

    private fun status() {
        val s = sim ?: return
        if (_hud.value.status != s.status) _hud.update { it.copy(status = s.status) }
    }

    private fun startLoop() {
        if (loop?.isActive == true || sim == null) return
        loop = viewModelScope.launch(frameContext()) {
            var last = -1L
            while (isActive) {
                val now = withFrameNanos { it }
                if (last >= 0L) tick((now - last) / 1e9f)
                last = now
                // A paused run stands still: nothing to do until it goes on.
                if (sim?.status == RunStatus.Paused || (sim?.overAge ?: 0f) > SETTLED) break
            }
        }
    }

    private fun stopLoop() {
        loop?.cancel()
        loop = null
    }

    /** One frame: for tests too. */
    internal fun tick(dt: Float) {
        val s = sim ?: return
        s.advance(dt.coerceIn(0f, 0.1f))
        score.intValue = s.score
        coins.intValue = s.coins
        if (s.status == RunStatus.Over) settle()
        status()
        frame.longValue++
    }

    /** Counts the run once it is over (or left): coins, missions and the best score. */
    private fun settle() {
        val s = sim ?: return
        if (settled || s.status == RunStatus.Ready) return
        settled = true
        val t = s.tally
        val r = before.after(t)
        write(r.progress)
        _hud.update { it.copy(result = r, tally = t, carryOn = priceOf(s.carried).takeIf { p -> s.carried < RunSim.CARRIES && r.progress.coins >= p } ?: 0) }
        val run = _hud.value.run
        saving.launch {
            if (t.score > 0 && records.submitResult(SkylineGame.ID, t.score, ScoreDirection.HigherIsBetter)) {
                _hud.update { if (it.run == run && it.result != null) it.copy(newBest = true) else it }
            }
        }
    }

    // ---- Characters ----

    fun buy(r: RunnerLook) = change { it.buy(r) }
    fun choose(r: RunnerLook) = change { it.choose(r) }

    private fun change(f: (RunProgress) -> RunProgress) {
        val p = progress.value ?: return
        val q = f(p)
        if (q != p) write(q)
    }

    private fun write(p: RunProgress) { saving.launch { prefs.setAll(SkylineGame.ID, p.toPrefs()) } }

    override fun onCleared() {
        settle()
        stopLoop()
    }

    companion object {
        const val CARRY_ON = 100
        /** Coins to carry on after having done so [times] times already: 100, 200, 400. */
        fun priceOf(times: Int) = CARRY_ON shl times
        /** Seconds after the end when everything has come to rest. */
        internal const val SETTLED = 2.2f

        private fun frameContext() =
            if (android.os.Build.FINGERPRINT == "robolectric") kotlinx.coroutines.Dispatchers.Main + TestClock
            else AndroidUiDispatcher.Main

        private object TestClock : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                kotlinx.coroutines.delay(16)
                return onFrame(android.os.SystemClock.uptimeMillis() * 1_000_000L)
            }
        }
    }
}
