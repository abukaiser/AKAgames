package com.akagames.app.games.racer.city

import com.akagames.app.games.racer.RacerGraphics

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GamePrefsRepository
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
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.random.Random

/** How you steer in City Missions. */
enum class CitySteering(val label: String) { Wheel("WHEEL"), Buttons("BUTTONS"), Tilt("TILT") }

enum class SpeedUnit(val label: String, val factor: Float) { Kmh("KM/H", 3.6f), Mph("MPH", 2.2369f) }

/** City Missions' own options, stored next to Highway Dash's. */
data class CitySettings(
    val sound: SoundPrefs = SoundPrefs(),
    val view: CityView = CityView.Chase,
    val steering: CitySteering = CitySteering.Wheel,
    val tiltSpeed: TiltSpeed = TiltSpeed.Medium,
    val units: SpeedUnit = SpeedUnit.Kmh,
    val minimap: Boolean = true,
    val graphics: RacerGraphics = RacerGraphics.HD,
) {
    companion object {
        const val VIEW = "city_view"
        const val STEERING = "city_steering"
        const val TILT_SPEED = "city_tiltspeed"
        const val UNITS = "city_units"
        const val MINIMAP = "city_minimap"
        const val GRAPHICS = "city_graphics"

        fun from(map: Map<String, String>) = CitySettings(
            sound = SoundPrefs.from(map),
            view = CityView.entries.firstOrNull { it.name == map[VIEW] } ?: CityView.Chase,
            steering = CitySteering.entries.firstOrNull { it.name == map[STEERING] } ?: CitySteering.Wheel,
            tiltSpeed = TiltSpeed.entries.firstOrNull { it.name == map[TILT_SPEED] } ?: TiltSpeed.Medium,
            units = SpeedUnit.entries.firstOrNull { it.name == map[UNITS] } ?: SpeedUnit.Kmh,
            minimap = map[MINIMAP] != "off",
            graphics = RacerGraphics.entries.firstOrNull { it.name == map[GRAPHICS] } ?: RacerGraphics.HD,
        )
    }
}

/** What the HUD shows. Rounded, so it only changes when a number on screen does. */
data class CityHud(
    val status: CityStatus = CityStatus.Ready,
    val mission: Int = 0,
    val speed: Float = 0f,
    val gear: Gear = Gear.Drive,
    val timeLeft: Int = 0,
    val fuel: Int = 100,
    val damage: Int = 0,
    val distance: Int = 0,
    val gate: Int = 0,
    val gates: Int = 0,
    val warning: String? = null,
    val hits: Int = 0,
    val holding: Boolean = false,
    val result: CityResult? = null,
    val coins: Int = 0,
    val firstClear: Boolean = false,
)

/**
 * Runs City Missions: the drive itself and the menu's live backdrop, and keeps your coins, stars,
 * cars and upgrades. The loop is tied to the screen's frames, so every frame shows a fresh step.
 */
class CityViewModel(
    private val prefs: GamePrefsRepository,
    private val gameId: String,
    private val random: Random,
) : ViewModel() {
    val progress: StateFlow<CityProgress?> = prefs.prefs(gameId)
        .map { CityProgress.from(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var sim: CitySim? = null
        private set
    private var showcaseSim: CitySim? = null

    /** Ticks every frame, for the drawing. */
    val frame = mutableLongStateOf(0L)

    private val _hud = MutableStateFlow(CityHud())
    val hud: StateFlow<CityHud> = _hud.asStateFlow()

    private var loop: Job? = null

    // Controls, set by the screen and applied each frame.
    private var gasHeld = false
    private var brakeHeld = false
    private var wheelHeld = false
    private var wheelTarget = 0f
    /** The wheel is being turned by tilting the phone, which follows a little more gently than a finger. */
    private var tilting = false
    /** -1, 0 or 1 while a steering button is held. */
    private var buttonSteer = 0f

    /** True while the loop runs. For tests. */
    val isLoopRunning get() = loop?.isActive == true

    fun showcase(): CitySim {
        showcaseSim?.let { return it }
        val s = CitySim(CityMissions.get(1).copy(traffic = 22), CarSpec.of(CityCar.Gt), random.nextInt())
        s.teleport(CityMap.width / 2, CityMap.height / 2, 0f)
        showcaseSim = s
        return s
    }

    /** Sets up [mission] in the car you drive, ready to start. */
    fun load(mission: Int) {
        val p = progress.value ?: CityProgress()
        sim = CitySim(CityMissions.get(mission), p.spec(), random.nextInt())
        resetControls()
        publish()
        frame.longValue++
    }

    fun unload() {
        sim = null
        resetControls()
        _hud.value = CityHud()
    }

    fun restart() {
        val s = sim ?: return
        load(s.mission.number)
    }

    fun start() {
        sim?.start()
        publish()
    }

    fun pause() {
        sim?.pause()
        gasHeld = false
        brakeHeld = false
        publish()
    }

    /** The screen is showing (and resumed): run the loop. */
    fun setActive(on: Boolean) {
        if (on) startLoop() else {
            loop?.cancel()
            loop = null
        }
    }

    fun gas(on: Boolean) { gasHeld = on }
    fun brake(on: Boolean) { brakeHeld = on }

    fun toggleGear() {
        val s = sim ?: return
        s.gear = if (s.gear == Gear.Drive) Gear.Reverse else Gear.Drive
        publish()
    }

    fun setGear(g: Gear) {
        sim?.gear = g
        publish()
    }

    /** The wheel being turned by a finger: -1 to 1. */
    fun wheel(amount: Float) {
        wheelHeld = true
        tilting = false
        wheelTarget = amount.coerceIn(-1f, 1f)
        sim?.steer = wheelTarget
    }

    /** Let go of the wheel: it turns back to the middle by itself. */
    fun releaseWheel() { wheelHeld = false }

    fun steerButton(dir: Float) { buttonSteer = dir }

    /** Tilt steering sets the wheel directly. */
    fun tilt(amount: Float) {
        wheelHeld = true
        tilting = true
        wheelTarget = amount.coerceIn(-1f, 1f)
    }

    private fun resetControls() {
        gasHeld = false; brakeHeld = false; wheelHeld = false; tilting = false; wheelTarget = 0f; buttonSteer = 0f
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

    private fun tick(dt: Float) {
        showcaseSim?.let { if (sim == null) it.advance(dt) }
        val s = sim
        if (s != null) {
            applyControls(s, dt)
            val before = s.status
            s.advance(dt)
            if (before == CityStatus.Running && s.status == CityStatus.Won) onWin(s)
            publish()
        }
        frame.longValue++
    }

    private fun applyControls(s: CitySim, dt: Float) {
        if (s.status != CityStatus.Running) {
            s.throttle = 0f
            s.brake = 0f
            return
        }
        // Pedals press in over a moment, so a tap is gentle and a hold is full.
        s.throttle = if (gasHeld) (if (s.throttle < 0.35f) 0.35f else (s.throttle + dt * 1.6f).coerceAtMost(1f)) else 0f
        s.brake = if (brakeHeld) (if (s.brake < 0.4f) 0.4f else (s.brake + dt * 2.5f).coerceAtMost(1f)) else 0f
        when {
            buttonSteer != 0f -> s.steer = s.steer + (buttonSteer - s.steer).coerceIn(-dt * 2.4f, dt * 2.4f)
            // Tilting eases the wheel round, smoothly, and never further than turns the car at a steady
            // rate (see CitySim.tiltReach), so it glides round corners at any speed; a finger turns it directly.
            wheelHeld && tilting -> {
                val target = wheelTarget * CitySim.tiltReach(s.speed, s.spec.handling)
                s.steer += (target - s.steer) * (1f - kotlin.math.exp(-dt * TILT_EASE))
            }
            wheelHeld -> s.steer = s.steer + (wheelTarget - s.steer).coerceIn(-dt * 6f, dt * 6f)
            // The wheel unwinds faster at speed, like a real one.
            else -> {
                val rate = dt * (1.6f + abs(s.speed) * 0.12f)
                s.steer = if (abs(s.steer) <= rate) 0f else s.steer - kotlin.math.sign(s.steer) * rate
            }
        }
    }

    private fun onWin(s: CitySim) {
        val r = s.result ?: return
        val p = progress.value ?: CityProgress()
        val first = p.starsFor(s.mission.number) == 0
        val coins = coinsFor(s.mission, r.stars, first)
        val next = p.finish(s.mission.number, r.stars, coins)
        coinsEarned = coins
        firstClear = first
        save(next)
    }

    private var coinsEarned = 0
    private var firstClear = false

    private fun publish() {
        val s = sim ?: return
        val spot = s.currentSpot
        val gates = s.mission.spots.count { !it.stop }
        _hud.value = CityHud(
            status = s.status,
            mission = s.mission.number,
            speed = (abs(s.speed) * 2f).roundToInt() / 2f,
            gear = s.gear,
            timeLeft = kotlin.math.ceil(s.timeLeft).toInt(),
            fuel = kotlin.math.ceil(s.fuel).toInt(),
            damage = s.damage.toInt(),
            distance = s.distanceToTarget.roundToInt(),
            gate = if (spot != null && !spot.stop) s.spotIndex + 1 else gates,
            gates = gates,
            warning = s.warning,
            hits = s.hits,
            holding = s.holdTime > 0f,
            result = s.result,
            coins = if (s.status == CityStatus.Won) coinsEarned else 0,
            firstClear = firstClear && s.status == CityStatus.Won,
        )
    }

    // ---- Garage ----

    fun buy(car: CityCar) = progress.value?.let { save(it.buy(car)) }
    fun select(car: CityCar) = progress.value?.let { save(it.select(car)) }
    fun upgrade(car: CityCar, u: Upgrade) = progress.value?.let { save(it.upgrade(car, u)) }

    private fun save(p: CityProgress) {
        viewModelScope.launch { prefs.setAll(gameId, p.toPrefs()) }
    }

    override fun onCleared() {
        loop?.cancel()
    }

    companion object {
        /** How quickly the wheel follows the tilt, per second: about a fifth of a second to get most of the way. */
        const val TILT_EASE = 5f

        /** Full reward the first time, half on replays, more for more stars. */
        fun coinsFor(m: Mission, stars: Int, first: Boolean): Int {
            val base = m.reward * (0.5f + 0.25f * stars)
            return ((if (first) base else base / 2f) / 5f).roundToInt() * 5
        }

        /** The bearing from the car to its target, relative to where the car faces: 0 straight ahead, clockwise. */
        fun bearing(s: CitySim): Float {
            val (tx, ty) = s.target
            return CitySim.wrap(atan2(tx - s.x, ty - s.y) - s.heading)
        }

        /** The engine's pitch: a pretend gearbox, revving up through each gear. */
        fun engineRate(speed: Float, throttle: Float): Float {
            val v = abs(speed)
            val tops = floatArrayOf(7f, 14f, 22f, 32f, 60f)
            var lo = 0f
            for (top in tops) {
                if (v <= top) {
                    val rev = (v - lo) / (top - lo)
                    return 0.62f + rev * 0.85f + throttle * 0.12f
                }
                lo = top * 0.72f
            }
            return 1.5f
        }

        /**
         * On a phone the loop runs once per screen frame, so every frame shows a fresh step. Under
         * Robolectric the display sends frames back to back, so a plain 60 Hz clock is used there.
         */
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
