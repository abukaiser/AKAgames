package com.akagames.app.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Every sound effect in the app. [gain] balances them against each other (the shot is heard often, so it is quiet). */
enum class Sfx(val gain: Float) {
    // Sky Patrol
    Shoot(0.22f),
    EnemyHit(0.35f),
    Explode(0.75f),
    PowerUp(0.7f),
    PlayerHit(0.85f),
    Wave(0.6f),
    GameOver(0.8f),

    // Spades
    Deal(0.55f),
    CardPlay(0.65f),
    Bid(0.5f),
    YourTurn(0.45f),
    TrickWin(0.6f),
    TrickLose(0.5f),
    HandWin(0.7f),
    HandLose(0.6f),
    GameWin(0.8f),

    // Settings
    Click(0.45f),

    // Sky Patrol bosses and levels (added last so the other sounds keep their seeds)
    BossAlarm(0.6f),
    BossDown(0.95f),
    LevelUp(0.75f),
    Missile(0.32f),

    // Highway Dash and Block Escape
    Crash(0.9f),
    CloseCall(0.45f),
    Slide(0.5f),

    // Highway Dash's engine: a seamless one-second loop, played faster for higher revs.
    Engine(0.5f),
}

/**
 * Builds the sound effects from tones and noise, so the app ships no audio files. Pure Kotlin:
 * [render] gives mono samples in -1..1 at [RATE] Hz, [wav] packs them as a 16-bit WAV file.
 */
object SfxSynth {
    const val RATE = 22050

    private enum class Wave { Sine, Square, Triangle }

    private class Buffer(seconds: Float) {
        val data = FloatArray((seconds * RATE).toInt() + 1)

        fun add(at: Float, sound: FloatArray, volume: Float = 1f) {
            val start = (at * RATE).toInt()
            for (i in sound.indices) {
                val j = start + i
                if (j in data.indices) data[j] += sound[i] * volume
            }
        }
    }

    /** A tone gliding from [f0] to [f1] Hz with a quick attack and an exponential [decay] per second. */
    private fun tone(f0: Float, f1: Float, seconds: Float, wave: Wave = Wave.Sine, decay: Float = 6f, attack: Float = 0.004f): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val f = f0 * (f1 / f0).pow(t / seconds)
            phase += 2 * PI * f / RATE
            val p = (phase / (2 * PI)) % 1.0
            val v = when (wave) {
                Wave.Sine -> sin(phase).toFloat()
                Wave.Square -> if (p < 0.5) 0.6f else -0.6f
                Wave.Triangle -> (4 * abs(p - 0.5) - 1).toFloat()
            }
            val env = (t / attack).coerceAtMost(1f) * exp(-decay * t) * (1f - t / seconds).coerceAtLeast(0f).pow(0.3f)
            out[i] = v * env
        }
        return out
    }

    /** A bell: a sine with a soft octave-and-a-fifth overtone. */
    private fun bell(f: Float, seconds: Float, decay: Float = 7f): FloatArray {
        val a = tone(f, f, seconds, decay = decay)
        val b = tone(f * 3f, f * 3f, seconds, decay = decay * 2.2f)
        return FloatArray(a.size) { a[it] + b[it] * 0.25f }
    }

    /** Low-passed noise: a small [smooth] is dull (an explosion), a large one is bright (a click). */
    private fun noise(seconds: Float, smooth: Float, decay: Float, random: Random): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        var y = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            y += smooth * ((random.nextFloat() * 2f - 1f) - y)
            out[i] = y * exp(-decay * t) * (1f - t / seconds).coerceAtLeast(0f)
        }
        return out
    }

    /** The samples of [sfx], normalised to a peak of 0.9. Seeded, so every build sounds the same. */
    /** The engine's firing rate in the loop, in Hz; whole numbers so the loop joins up seamlessly. */
    const val ENGINE_HZ = 90

    /**
     * A car engine at steady revs: a buzzy stack of harmonics, a lower half-speed lope, a quick
     * flutter and a little grit, all repeating exactly once a second so it loops without a click.
     */
    private fun engine(random: Random): FloatArray {
        val out = FloatArray(RATE)
        val phases = FloatArray(12) { random.nextFloat() * 6.283f }
        val grit = List(24) { (180 + random.nextInt(1400)) to random.nextFloat() * 6.283f }
        for (i in 0 until RATE) {
            val t = i.toFloat() / RATE
            var x = 0f
            for (k in 1..10) x += sin(2 * PI * k * ENGINE_HZ * t + phases[k]).toFloat() / k.toFloat().pow(0.85f)
            x += 0.55f * sin(2 * PI * ENGINE_HZ / 2 * t + phases[11]).toFloat()
            var g = 0f
            for ((f, ph) in grit) g += sin(2 * PI * f * t + ph).toFloat()
            x += g * 0.035f
            x *= 1f + 0.22f * sin(2 * PI * 15 * t).toFloat()
            out[i] = kotlin.math.tanh(x * 0.9f)
        }
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return FloatArray(RATE) { out[it] / peak * 0.9f }
    }

    fun render(sfx: Sfx): FloatArray {
        val random = Random(sfx.ordinal + 7)
        if (sfx == Sfx.Engine) return engine(random)
        val b: Buffer
        when (sfx) {
            Sfx.Shoot -> {
                b = Buffer(0.09f)
                b.add(0f, tone(1500f, 520f, 0.08f, Wave.Square, decay = 30f))
                b.add(0f, noise(0.03f, 0.7f, 60f, random), 0.3f)
            }
            Sfx.EnemyHit -> {
                b = Buffer(0.06f)
                b.add(0f, noise(0.05f, 0.6f, 50f, random))
                b.add(0f, tone(900f, 520f, 0.05f, decay = 40f), 0.5f)
            }
            Sfx.Explode -> {
                b = Buffer(0.55f)
                b.add(0f, noise(0.5f, 0.09f, 6f, random))
                b.add(0f, tone(130f, 40f, 0.4f, decay = 6f), 0.7f)
            }
            Sfx.PowerUp -> {
                b = Buffer(0.4f)
                listOf(523f, 659f, 784f, 1047f).forEachIndexed { i, f -> b.add(i * 0.065f, tone(f, f, 0.14f, Wave.Triangle, decay = 14f)) }
            }
            Sfx.PlayerHit -> {
                b = Buffer(0.4f)
                b.add(0f, tone(320f, 70f, 0.35f, Wave.Square, decay = 6f), 0.7f)
                b.add(0f, noise(0.3f, 0.15f, 9f, random))
            }
            Sfx.Wave -> {
                b = Buffer(0.5f)
                b.add(0f, tone(440f, 440f, 0.16f, Wave.Triangle, decay = 8f))
                b.add(0.15f, tone(660f, 660f, 0.32f, Wave.Triangle, decay = 5f))
                b.add(0.15f, tone(990f, 990f, 0.32f, decay = 7f), 0.35f)
            }
            Sfx.GameOver -> {
                b = Buffer(0.95f)
                listOf(523f, 415f, 330f, 262f).forEachIndexed { i, f -> b.add(i * 0.18f, tone(f, f * 0.98f, 0.3f, Wave.Triangle, decay = 5f)) }
            }
            Sfx.Deal -> {
                b = Buffer(0.32f)
                repeat(5) { i -> b.add(i * 0.06f, noise(0.03f, 0.55f, 80f, random)) }
            }
            Sfx.CardPlay -> {
                b = Buffer(0.16f)
                b.add(0f, noise(0.12f, 0.35f, 22f, random))
                b.add(0.03f, tone(190f, 90f, 0.07f, decay = 35f), 0.6f)
            }
            Sfx.Bid -> {
                b = Buffer(0.12f)
                b.add(0f, tone(820f, 600f, 0.07f, decay = 45f))
                b.add(0f, noise(0.015f, 0.8f, 120f, random), 0.4f)
            }
            Sfx.YourTurn -> {
                b = Buffer(0.5f)
                b.add(0f, bell(880f, 0.45f, decay = 7f))
            }
            Sfx.TrickWin -> {
                b = Buffer(0.45f)
                b.add(0f, bell(784f, 0.2f, decay = 12f))
                b.add(0.11f, bell(1047f, 0.32f, decay = 8f))
            }
            Sfx.TrickLose -> {
                b = Buffer(0.45f)
                b.add(0f, bell(523f, 0.2f, decay = 12f))
                b.add(0.11f, bell(440f, 0.32f, decay = 9f))
            }
            Sfx.HandWin -> {
                b = Buffer(0.9f)
                listOf(523f, 659f, 784f).forEachIndexed { i, f -> b.add(i * 0.09f, tone(f, f, 0.18f, Wave.Triangle, decay = 9f)) }
                listOf(1047f, 784f, 659f).forEach { f -> b.add(0.27f, tone(f, f, 0.6f, Wave.Triangle, decay = 4f), 0.5f) }
            }
            Sfx.HandLose -> {
                b = Buffer(0.75f)
                listOf(392f, 330f, 262f).forEachIndexed { i, f -> b.add(i * 0.16f, tone(f, f * 0.97f, 0.3f, Wave.Triangle, decay = 6f)) }
            }
            Sfx.GameWin -> {
                b = Buffer(1.5f)
                listOf(523f, 523f, 523f, 659f).forEachIndexed { i, f -> b.add(i * 0.12f, tone(f, f, 0.14f, Wave.Square, decay = 12f), 0.6f) }
                listOf(1047f, 784f, 659f, 523f).forEach { f -> b.add(0.5f, tone(f, f, 0.95f, Wave.Triangle, decay = 2.5f), 0.45f) }
            }
            Sfx.Click -> {
                b = Buffer(0.05f)
                b.add(0f, tone(1200f, 1000f, 0.04f, decay = 60f))
            }
            Sfx.BossAlarm -> {
                // A two-tone siren, three times.
                b = Buffer(1.3f)
                repeat(3) { i ->
                    b.add(i * 0.42f, tone(520f, 880f, 0.2f, Wave.Square, decay = 1.5f), 0.55f)
                    b.add(i * 0.42f + 0.2f, tone(880f, 520f, 0.2f, Wave.Square, decay = 1.5f), 0.55f)
                }
            }
            Sfx.BossDown -> {
                // A chain of blasts and a long, deep rumble.
                b = Buffer(1.5f)
                repeat(4) { i -> b.add(i * 0.16f, noise(0.4f, 0.12f, 7f, random), 0.8f) }
                b.add(0.1f, noise(1.35f, 0.05f, 2.2f, random))
                b.add(0f, tone(110f, 30f, 1.2f, decay = 2.5f), 0.8f)
            }
            Sfx.Missile -> {
                // A rising whoosh.
                b = Buffer(0.35f)
                b.add(0f, noise(0.34f, 0.25f, 5f, random), 0.8f)
                b.add(0f, tone(180f, 520f, 0.3f, Wave.Triangle, decay = 6f), 0.35f)
            }
            Sfx.Crash -> {
                // Metal and glass: a heavy thump, a burst of noise and a falling scrape.
                b = Buffer(0.9f)
                b.add(0f, tone(90f, 35f, 0.5f, Wave.Square, decay = 7f), 0.8f)
                b.add(0f, noise(0.8f, 0.05f, 4.5f, random))
                b.add(0.05f, tone(1400f, 600f, 0.4f, Wave.Triangle, decay = 9f), 0.25f)
            }
            Sfx.CloseCall -> {
                // A quick whoosh of a car going past.
                b = Buffer(0.3f)
                b.add(0f, noise(0.28f, 0.35f, 9f, random), 0.7f)
                b.add(0f, tone(700f, 260f, 0.25f, Wave.Triangle, decay = 10f), 0.4f)
            }
            Sfx.Engine -> b = Buffer(0.1f) // Rendered by engine() above.
            Sfx.Slide -> {
                // A wooden block knocking into place.
                b = Buffer(0.12f)
                b.add(0f, tone(420f, 300f, 0.1f, decay = 40f))
                b.add(0f, noise(0.03f, 0.6f, 80f, random), 0.4f)
            }
            Sfx.LevelUp -> {
                // A short fanfare.
                b = Buffer(1.2f)
                listOf(392f, 523f, 659f, 784f).forEachIndexed { i, f -> b.add(i * 0.1f, tone(f, f, 0.16f, Wave.Square, decay = 10f), 0.5f) }
                listOf(1047f, 784f, 523f).forEach { f -> b.add(0.42f, tone(f, f, 0.75f, Wave.Triangle, decay = 3f), 0.5f) }
            }
        }
        val peak = b.data.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return FloatArray(b.data.size) { b.data[it] / peak * 0.9f }
    }

    /** 16-bit mono PCM WAV of [samples] (each in -1..1). */
    fun wav(samples: FloatArray): ByteArray {
        val dataBytes = samples.size * 2
        val out = ByteArray(44 + dataBytes)
        fun str(at: Int, s: String) = s.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
        fun int(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i)).toByte() }
        fun short(at: Int, v: Int) { out[at] = v.toByte(); out[at + 1] = (v shr 8).toByte() }
        str(0, "RIFF"); int(4, 36 + dataBytes); str(8, "WAVE")
        str(12, "fmt "); int(16, 16); short(20, 1); short(22, 1); int(24, RATE); int(28, RATE * 2); short(32, 2); short(34, 16)
        str(36, "data"); int(40, dataBytes)
        samples.forEachIndexed { i, s -> short(44 + i * 2, (s.coerceIn(-1f, 1f) * 32767).toInt()) }
        return out
    }
}
