package com.akagames.app.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * How an engine is built, which sets how it sounds: when its cylinders fire, how fast it idles and
 * revs, and the resonances of its exhaust.
 */
class EngineLayout(
    val name: String,
    /** The crank angles at which the cylinders fire, in degrees through a four-stroke cycle (0..720). */
    val firing: FloatArray,
    val idle: Float,
    val redline: Float,
    /** The exhaust's main resonance and a higher, rasping one, Hz. */
    val pipe: Float,
    val pipe2: Float,
    /** How hard and rough it barks, 0..1. */
    val bark: Float,
    /** An electric motor: a whine that rises with speed, no firing at all. */
    val electric: Boolean = false,
) {
    companion object {
        /** A small single: a quick, buzzy thump. */
        val Single = EngineLayout("single", floatArrayOf(0f), 1500f, 10500f, 105f, 680f, 0.8f)
        /** A big single (trail bike): a deep, loping thump. */
        val Thumper = EngineLayout("thumper", floatArrayOf(0f), 1300f, 9000f, 80f, 520f, 1f)
        /** A scooter's single behind a quiet silencer. */
        val Scooter = EngineLayout("scooter", floatArrayOf(0f), 1700f, 9000f, 140f, 900f, 0.45f)
        /** A V-twin: the uneven potato-potato of a cruiser. */
        val VTwin = EngineLayout("vtwin", floatArrayOf(0f, 405f), 850f, 6200f, 62f, 380f, 1f)
        /** A parallel twin firing together: the classic café racer beat. */
        val Twin360 = EngineLayout("twin360", floatArrayOf(0f, 360f), 1100f, 7800f, 85f, 560f, 0.85f)
        /** A 270-degree twin: the off-beat growl of an adventure bike. */
        val Twin270 = EngineLayout("twin270", floatArrayOf(0f, 270f), 1250f, 9500f, 92f, 620f, 0.85f)
        /** A sports four: a smooth howl that screams at the top. */
        val Four = EngineLayout("four", floatArrayOf(0f, 180f, 360f, 540f), 1400f, 14500f, 230f, 1400f, 0.6f)
        /** A big touring four: lower and calmer. */
        val BigFour = EngineLayout("bigfour", floatArrayOf(0f, 180f, 360f, 540f), 1000f, 9500f, 150f, 950f, 0.45f)
        val Electric = EngineLayout("electric", floatArrayOf(), 0f, 12000f, 0f, 0f, 0f, electric = true)

        // Cars, for Highway Dash and City Missions.
        /** A cross-plane V8: the deep, burbling rumble of a muscle car or a big pickup. The firings come a little unevenly into the one exhaust. */
        val V8 = EngineLayout("v8", floatArrayOf(0f, 82f, 180f, 278f, 360f, 448f, 536f, 630f), 700f, 6600f, 72f, 430f, 1f)
        /** An everyday four-cylinder: a smooth, quiet hum. */
        val CarFour = EngineLayout("carfour", floatArrayOf(0f, 180f, 360f, 540f), 800f, 6800f, 118f, 780f, 0.42f)
        /** A rally car's turbo four: a rough, eager rasp. */
        val TurboFour = EngineLayout("turbofour", floatArrayOf(0f, 180f, 360f, 540f), 950f, 7600f, 108f, 920f, 0.8f)
        /** A sports car's flat six: a hard metallic wail. */
        val FlatSix = EngineLayout("flatsix", floatArrayOf(0f, 120f, 240f, 360f, 480f, 600f), 900f, 8600f, 155f, 1150f, 0.7f)
        /** A van's diesel four: a low, clattering grumble that runs out of revs early. */
        val Diesel = EngineLayout("diesel", floatArrayOf(0f, 180f, 360f, 540f), 750f, 4600f, 64f, 520f, 0.95f)
        /** A racing V10: a high, screaming howl. */
        val V10 = EngineLayout("v10", FloatArray(10) { it * 72f }, 1300f, 12800f, 250f, 1600f, 0.72f)
    }
}

/**
 * Makes the sound of a [layout] engine as it runs, a buffer at a time: each cylinder's firing is a
 * kick of pressure into the exhaust, ringing at the pipe's resonances, harder and rougher under
 * load; closing the throttle at high revs gives crackles and pops; wind rushes past at speed.
 * Set [rpm], [load] (0..1, how hard it is working), [wind] (0..1) and [gain]; they ease towards
 * new values smoothly. Pure Kotlin: drawn into any buffer, so it can be tested without a speaker.
 */
class EngineVoice(private val layout: EngineLayout, private val sampleRate: Int, seed: Int = 1) : LiveVoice {
    @Volatile var rpm = layout.idle
    @Volatile var load = 0f
    @Volatile var wind = 0f
    @Volatile var gain = 0f

    private val random = Random(seed)
    private var nowRpm = layout.idle
    private var nowLoad = 0f
    private var nowWind = 0f
    private var nowGain = 0f
    private var crank = 0f
    private var pulse = 0f
    private var hiss = 0f
    private var pop = 0f
    private var motor = 0.0
    private var dc = 0f
    private var dcIn = 0f
    private var windLow = 0f
    private var windLow2 = 0f
    private var low = 0f
    private var grain = 0f
    private var muffle1 = 0f
    private var muffle2 = 0f
    private var pulseDecay = 0.9f
    private val res1 = Resonator()
    private val res2 = Resonator()

    private val hissDecay = exp(-1f / (0.006f * sampleRate))
    private val popDecay = exp(-1f / (0.012f * sampleRate))
    private val ease = 1f - exp(-14f / sampleRate)
    private val easeLoad = 1f - exp(-30f / sampleRate)
    private val easeSlow = 1f - exp(-4f / sampleRate)
    private val dcPole = 1f - 2f * PI.toFloat() * 20f / sampleRate

    init {
        res1.tune(layout.pipe.coerceAtLeast(20f), 2.2f, sampleRate)
        res2.tune(layout.pipe2.coerceAtLeast(40f), 4f, sampleRate)
    }

    /** Draws the next [n] samples into [out], each -1..1. */
    override fun render(out: FloatArray, n: Int) {
        val firing = layout.firing
        val red = layout.redline
        // Each firing's kick lasts about a third of the time to the next, so it keeps its body at any revs.
        if (firing.isNotEmpty()) {
            val gap = 120f / (nowRpm.coerceAtLeast(300f) * firing.size)
            pulseDecay = exp(-1f / ((gap * 0.32f).coerceIn(0.0007f, 0.008f) * sampleRate))
        }
        for (i in 0 until n) {
            nowRpm += (rpm.coerceIn(0f, red * 1.02f) - nowRpm) * ease
            nowLoad += (load.coerceIn(0f, 1f) - nowLoad) * easeLoad
            nowWind += (wind.coerceIn(0f, 1f) - nowWind) * easeSlow
            nowGain += (gain.coerceIn(0f, 1f) - nowGain) * easeSlow
            val high = (nowRpm / red).coerceIn(0f, 1f)
            var x: Float
            if (layout.electric) {
                // The motor: a rising hum with an inverter's whine over it.
                motor += nowRpm / 60.0 * 2.0 / sampleRate
                if (motor > 1e6) motor -= 1e6
                val p = (2 * PI * motor).toFloat()
                val level = (0.12f + 0.5f * nowLoad) * (0.2f + high)
                x = level * (0.6f * sin(p) + 0.3f * sin(2 * p + 0.4f) + 0.18f * sin(3 * p + 1.1f) + 0.12f * sin(9 * p) + 0.06f * sin(14 * p + 0.3f))
                x += (random.nextFloat() - 0.5f) * 0.02f * high
            } else {
                // Turn the crank, and fire each cylinder as its moment comes round.
                val before = crank
                crank += nowRpm / 60f * 360f / sampleRate
                val wrapped = crank >= 720f
                if (wrapped) crank -= 720f
                for (f in firing) {
                    val fires = if (wrapped) f > before || f <= crank else f > before && f <= crank
                    if (!fires) continue
                    val rough = 1f + (random.nextFloat() - 0.5f) * 0.25f * layout.bark
                    pulse += (0.3f + 0.7f * nowLoad) * rough
                    hiss += 0.25f + 0.5f * nowLoad * layout.bark
                    // Off the throttle at high revs: now and then a crackle in the pipe.
                    if (nowLoad < 0.25f && high > 0.4f && random.nextFloat() < 0.07f * layout.bark) pop += 0.9f + random.nextFloat()
                }
                val noise = random.nextFloat() * 2f - 1f
                // The gas's roughness: noise, darkened.
                grain += (noise - grain) * 0.35f
                val kick = pulse + hiss * grain * 0.8f + pop * grain * 1.6f
                pulse *= pulseDecay
                hiss *= hissDecay
                pop *= popDecay
                low += (kick - low) * 0.12f
                val ring = res1.next(kick) * 0.7f + res2.next(kick) * (0.2f + 0.3f * layout.bark) + (kick - low) * 0.5f
                // Harder and louder under load, with the pipe's bark driven into a growl.
                val drive = 1.2f + 2.4f * nowLoad * (0.4f + 0.6f * layout.bark)
                x = tanh((ring + low * 1.4f) * drive) * (0.32f + 0.3f * nowLoad + 0.12f * high)
                // Through the silencer: brighter when it is working hard and revving.
                val fc = 700f + 1600f * nowLoad * layout.bark + 900f * high
                val k = (2f * PI.toFloat() * fc / sampleRate).coerceAtMost(0.9f)
                muffle1 += (x - muffle1) * k
                muffle2 += (muffle1 - muffle2) * k
                x = muffle2 * 1.15f
                // The engine's own clatter, rising with the revs.
                x += grain * 0.012f * high
            }
            // The wind: a low roar that grows with speed.
            val w = random.nextFloat() * 2f - 1f
            val cut = 0.02f + 0.12f * nowWind
            windLow += (w - windLow) * cut
            windLow2 += (windLow - windLow2) * cut
            x += windLow2 * nowWind * nowWind * 1.6f
            // No offset, and at the volume asked for.
            val y = x - dcIn + dcPole * dc
            dcIn = x
            dc = y
            out[i] = (y * nowGain).coerceIn(-1f, 1f)
        }
    }

    /** A band-pass resonance (constant skirt gain), ringing at the frequency it is tuned to. */
    private class Resonator {
        private var b0 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun tune(hz: Float, q: Float, rate: Int) {
            val w = 2 * PI.toFloat() * hz / rate
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha
            b0 = (sin(w) / 2) / a0
            b2 = -b0
            a1 = -2 * cos(w) / a0
            a2 = (1 - alpha) / a0
        }

        fun next(x: Float): Float {
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = if (abs(y) < 1e-20f) 0f else y
            return y
        }
    }
}
