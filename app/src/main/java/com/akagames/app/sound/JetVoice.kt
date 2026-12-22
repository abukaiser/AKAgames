package com.akagames.app.sound

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * A jet engine heard from the cockpit, made live: the deep roar of the exhaust, the rush of air,
 * the high whine of the turbine and, at full power, the crackle of the afterburner. [thrust]
 * (0..1) sets how hard it runs and [gain] (0..1) how loud; both change smoothly.
 * Pure Kotlin, so it can be tested without a speaker.
 */
class JetVoice(private val sampleRate: Int, seed: Int = 3) : LiveVoice {
    @Volatile var thrust = 0.6f
    @Volatile var gain = 0f

    private val random = Random(seed)
    private var nowThrust = 0.6f
    private var nowGain = 0f
    private var whine = 0.0
    private var whine2 = 0.0
    private var wobble = 0.0
    // Filters on the noise: two poles for the roar, one for the rumble, one for the air.
    private var roar1 = 0f
    private var roar2 = 0f
    private var rumble1 = 0f
    private var rumble2 = 0f
    private var air = 0f
    private var airHigh = 0f
    private var crackle = 0f
    private var flutter = 0f
    private var flutterTo = 0f
    private var flutterIn = 0
    private val ease = 1f - exp(-3f / sampleRate)

    override fun render(out: FloatArray, n: Int) {
        val dt = 1f / sampleRate
        for (i in 0 until n) {
            nowThrust += (thrust.coerceIn(0f, 1f) - nowThrust) * ease
            nowGain += (gain.coerceIn(0f, 1f) - nowGain) * ease
            val t = nowThrust
            val white = random.nextFloat() * 2f - 1f
            // The roar: noise low-passed at 350 to 900 Hz with the thrust.
            val cRoar = (2f * PI.toFloat() * (350f + 550f * t) * dt).coerceAtMost(0.9f)
            roar1 += cRoar * (white - roar1)
            roar2 += cRoar * (roar1 - roar2)
            // The rumble, down where you feel it, slowly surging.
            val cRumble = 2f * PI.toFloat() * 140f * dt
            rumble1 += cRumble * (white - rumble1)
            rumble2 += cRumble * (rumble1 - rumble2)
            if (--flutterIn <= 0) {
                flutterTo = random.nextFloat()
                flutterIn = sampleRate / 9
            }
            flutter += (flutterTo - flutter) * 0.0006f
            // The rush of air past the canopy: brighter noise, a band from about 1 to 4 kHz.
            air += 0.55f * (white - air)
            airHigh += 0.12f * (air - airHigh)
            val hiss = air - airHigh
            // The turbine's whine and a fainter partner, wavering a little.
            wobble += 2 * PI * 0.7 * dt
            val f = (2300f + 1500f * t) * (1f + 0.004f * sin(wobble).toFloat())
            whine += 2 * PI * f * dt
            whine2 += 2 * PI * f * 1.47 * dt
            val tone = sin(whine).toFloat() * 0.05f + sin(whine2).toFloat() * 0.02f
            // The afterburner's crackle: sparse sharp pops above 80% thrust.
            val burner = ((t - 0.8f) * 5f).coerceIn(0f, 1f)
            if (burner > 0f && random.nextFloat() < 0.0016f * burner) crackle = 0.5f + random.nextFloat() * 0.5f
            crackle *= 0.985f
            val pop = crackle * (random.nextFloat() * 2f - 1f)
            var x = roar2 * (2.6f + 1.4f * t) +
                rumble2 * (2.4f + 1.4f * t) * (0.75f + 0.5f * flutter) +
                hiss * (0.12f + 0.12f * t) +
                tone * (0.6f + 0.6f * t) +
                pop * 0.3f
            x = kotlin.math.tanh(x * 0.9f)
            out[i] = x * nowGain
        }
    }
}
