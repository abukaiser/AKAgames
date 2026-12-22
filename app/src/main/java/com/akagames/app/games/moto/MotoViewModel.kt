package com.akagames.app.games.moto

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GamePrefsRepository
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection
import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.ui.SoundPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.random.Random

/** Steer by tilting the phone, or with buttons. */
enum class MotoControls(val label: String) { Tilt("TILT"), Buttons("BUTTONS") }

/** Drawn in 3D by Filament, or by the lighter classic renderer. */
enum class MotoGraphics(val label: String) { HD("3D HD"), Classic("CLASSIC") }

/** Moto Rush's own options. */
data class MotoSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val view: MotoView = MotoView.Rider,
    val controls: MotoControls = MotoControls.Buttons,
    val tiltSpeed: TiltSpeed = TiltSpeed.Medium,
    val mode: MotoMode = MotoMode.Endless,
    val scene: MotoScene = MotoScene.Countryside,
    val graphics: MotoGraphics = MotoGraphics.HD,
) {
    companion object {
        const val VIEW = "view"
        const val CONTROLS = "controls"
        const val TILT_SPEED = "tiltspeed"
        const val MODE = "mode"
        const val SCENE = "scene"
        const val GRAPHICS = "graphics"

        fun from(map: Map<String, String>) = MotoSettings(
            sound = SoundPrefs.from(map),
            view = MotoView.entries.firstOrNull { it.name == map[VIEW] } ?: MotoView.Rider,
            controls = MotoControls.entries.firstOrNull { it.name == map[CONTROLS] } ?: MotoControls.Buttons,
            tiltSpeed = TiltSpeed.entries.firstOrNull { it.name == map[TILT_SPEED] } ?: TiltSpeed.Medium,
            mode = MotoMode.entries.firstOrNull { it.name == map[MODE] } ?: MotoMode.Endless,
            scene = MotoScene.entries.firstOrNull { it.name == map[SCENE] } ?: MotoScene.Countryside,
            graphics = MotoGraphics.entries.firstOrNull { it.name == map[GRAPHICS] } ?: MotoGraphics.HD,
        )
    }
}

/** What the HUD shows, rounded so it only changes when a number on screen does. */
data class MotoHud(
    val status: MotoStatus = MotoStatus.Ready,
    val score: Int = 0,
    val kmh: Int = 0,
    val metres: Int = 0,
    val timeLeft: Int = 0,
    val checkpoints: Int = 0,
    val combo: Int = 0,
    val nearMisses: Int = 0,
    val wrongWay: Boolean = false,
    val highSpeed: Boolean = false,
    val popup: String? = null,
    val popupId: Int = 0,
    val topSpeed: Int = 0,
    val coins: Int = 0,
    val newBest: Boolean = false,
    val overFor: Float = 0f,
    val lives: Int = MotoSim.LIVES,
    val knocks: Int = 0,
    /** Seconds since the last knock, in tenths. */
    val hitAge: Float = 99f,
)

/**
 * Runs Moto Rush: the ride, and your coins, bikes and upgrades. The loop is tied to the screen's
 * frames, so every frame shows a fresh step.
 */
class MotoViewModel(
    private val prefs: GamePrefsRepository,
    private val records: GameRecordStore,
    private val random: Random,
) : ViewModel() {
    val progress: StateFlow<MotoProgress?> = prefs.prefs(MotoRushGame.ID)
        .map { MotoProgress.from(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var sim: MotoSim? = null
        private set

    /** Ticks every frame, for the drawing. */
    val frame = mutableLongStateOf(0L)

    private val _hud = MutableStateFlow(MotoHud())
    val hud: StateFlow<MotoHud> = _hud.asStateFlow()

    private var loop: Job? = null
    private var gasHeld = false
    private var brakeHeld = false
    private var buttonSteer = 0f
    private var tiltSteer = Float.NaN
    private var coinsEarned = 0
    private var newBest = false
    private var popupCount = 0
    private var lastPopup: MotoPopup? = null

    val isLoopRunning get() = loop?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(MotoRushGame.ID) }
    }

    /** Sets up a ride on the bike you have chosen, ready to start. */
    fun load(mode: MotoMode, scene: MotoScene) {
        val p = progress.value ?: MotoProgress()
        sim = MotoSim(mode, scene, p.spec(), random.nextInt())
        resetControls()
        coinsEarned = 0
        newBest = false
        lastPopup = null
        publish()
        frame.longValue++
    }

    fun unload() {
        sim = null
        resetControls()
        _hud.value = MotoHud()
    }

    fun restart() {
        val s = sim ?: return
        load(s.mode, s.scene)
    }

    fun start() {
        sim?.start()
        publish()
    }

    fun pause() {
        sim?.pause()
        resetControls()
        publish()
    }

    fun setActive(on: Boolean) {
        if (on) startLoop() else {
            loop?.cancel()
            loop = null
        }
    }

    fun gas(on: Boolean) { gasHeld = on }
    fun brake(on: Boolean) { brakeHeld = on }
    /** -1, 0 or 1 while a steering button is held. */
    fun steerButton(dir: Float) { buttonSteer = dir }
    /** Tilt steering sets the bars directly, -1 to 1. */
    fun tilt(amount: Float) { tiltSteer = amount.coerceIn(-1f, 1f) }

    private fun resetControls() {
        gasHeld = false; brakeHeld = false; buttonSteer = 0f; tiltSteer = Float.NaN
    }

    private fun startLoop() {
        if (loop?.isActive == true) return
        loop = viewModelScope.launch(frameContext()) {
            var last = -1L
            while (isActive) {
                val now = withFrameNanos { it }
                if (last >= 0L) tick(((now - last) / 1e9f).coerceIn(0f, 0.1f))
                last = now
            }
        }
    }

    /** One frame: for tests too. */
    internal fun tick(dt: Float) {
        val s = sim
        if (s != null) {
            if (s.status == MotoStatus.Running) {
                s.throttle = gasHeld
                s.brake = brakeHeld
                if (buttonSteer != 0f || tiltSteer.isNaN()) {
                    s.steer += (buttonSteer - s.steer).coerceIn(-dt * 5f, dt * 5f)
                } else {
                    // Tilting eases the bars round, smoothly.
                    s.steer += (tiltSteer - s.steer) * (1f - kotlin.math.exp(-dt * 8f))
                }
            }
            val wasOver = s.isOver
            s.advance(dt)
            if (!wasOver && s.isOver) onOver(s)
            publish()
        }
        frame.longValue++
    }

    private fun onOver(s: MotoSim) {
        val coins = MotoSim.coinsFor(s.score)
        coinsEarned = coins
        val p = progress.value ?: MotoProgress()
        viewModelScope.launch {
            prefs.setAll(MotoRushGame.ID, p.earn(coins).toPrefs())
            if (s.score > 0) {
                newBest = records.submitResult(MotoRushGame.recordId(s.mode), s.score, ScoreDirection.HigherIsBetter)
                publish()
            }
        }
    }

    private fun publish() {
        val s = sim ?: return
        val p = s.popups.lastOrNull()
        if (p != null && p !== lastPopup) { lastPopup = p; popupCount++ }
        _hud.value = MotoHud(
            status = s.status,
            score = s.score,
            kmh = s.kmh.toInt(),
            metres = s.s.toInt(),
            timeLeft = ceil(s.timeLeft).toInt(),
            checkpoints = s.checkpoints,
            combo = s.combo,
            nearMisses = s.nearMisses,
            wrongWay = s.wrongWay && s.status == MotoStatus.Running,
            highSpeed = s.highSpeed && s.status == MotoStatus.Running,
            popup = p?.takeIf { it.age < 1.1f }?.text,
            popupId = popupCount,
            topSpeed = s.topSpeedReached.toInt(),
            coins = if (s.isOver) coinsEarned else 0,
            newBest = newBest,
            overFor = if (s.isOver) (s.crashAge * 4f).toInt() / 4f else 0f,
            lives = s.lives,
            knocks = s.knocks,
            hitAge = if (s.hitAge < 3f) (s.hitAge * 10f).toInt() / 10f else 99f,
        )
    }

    // ---- Garage ----

    fun buy(b: Bike) = progress.value?.let { save(it.buy(b)) }
    fun select(b: Bike) = progress.value?.let { save(it.select(b)) }
    fun upgrade(b: Bike, u: BikeUpgrade) = progress.value?.let { save(it.upgrade(b, u)) }

    private fun save(p: MotoProgress) {
        viewModelScope.launch { prefs.setAll(MotoRushGame.ID, p.toPrefs()) }
    }

    override fun onCleared() {
        loop?.cancel()
    }

    companion object {
        /** The engine's pitch: revving up through six gears. */
        fun engineRate(kmh: Float, top: Float, throttle: Boolean): Float {
            val gear = top / 6f
            val inGear = (abs(kmh) % gear) / gear
            return 0.7f + inGear * 0.9f + (if (throttle) 0.12f else 0f) + kmh / 900f
        }

        private fun frameContext() =
            if (android.os.Build.FINGERPRINT == "robolectric") kotlinx.coroutines.Dispatchers.Main + FallbackClock
            else AndroidUiDispatcher.Main

        private object FallbackClock : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                kotlinx.coroutines.delay(16)
                return onFrame(android.os.SystemClock.uptimeMillis() * 1_000_000L)
            }
        }
    }
}
