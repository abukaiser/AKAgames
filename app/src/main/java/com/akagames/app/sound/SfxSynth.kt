package com.akagames.app.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Every sound effect in the app. [gain] balances them against each other (the shot is heard often, so it is quiet).
 * The [onDemand] ones are loaded only when their own game opens, so they cost the other games nothing.
 */
enum class Sfx(val gain: Float, val onDemand: Boolean = false, val take: Int = 1) {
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

    // Sky Patrol's ground fire and the special bomb
    FlakBurst(0.5f),
    TankShell(0.55f),
    Bomb(1f),

    // Moto Rush: real road sounds
    Horn(1.0f),
    Skid(0.45f),
    Bump(0.8f),
    Clunk(0.55f),
    Chime(0.45f),

    // The horn button: each vehicle sounds its own.
    HornHigh(1.0f),
    HornDeep(1.0f),
    HornBike(1.0f),
    HornScooter(1.0f),

    // The same horns held down: seamless loops that play for as long as the button is held.
    HornHold(1.0f),
    HornHighHold(1.0f),
    HornDeepHold(1.0f),
    HornBikeHold(1.0f),
    HornScooterHold(1.0f),

    // Egg Catcher: the plain beeps of an old handheld
    EggRoll(0.18f),
    EggCatch(0.5f),
    EggBreak(0.7f),
    EggPress(0.22f),
    EggMilestone(0.6f),
    EggOver(0.7f),

    // Carrom: wood, bone and felt-soft pockets
    CarromStrike(0.8f),
    CarromHit(0.75f),
    CarromCushion(0.6f),
    CarromPocket(0.8f),
    CarromQueen(0.6f),
    CarromPlace(0.35f),
    CarromTurn(0.35f),
    CarromFoul(0.55f),
    CarromWin(0.75f),
    CarromLose(0.6f),

    // Chess: felt-bottomed wood on wood, and small bells
    ChessMove(0.55f),
    ChessCapture(0.7f),
    ChessCheck(0.55f),
    ChessMate(0.75f),
    ChessDraw(0.55f),

    // Glow Grid: a soft knock and glass chimes
    GlowPlace(0.5f, onDemand = true),
    GlowBurst(0.6f, onDemand = true),
    GlowBlast(0.75f, onDemand = true),

    // Ludo: a die on a wooden board, and light wooden tokens
    LudoRoll(0.7f, onDemand = true),
    LudoHop(0.4f, onDemand = true),
    LudoCapture(0.7f, onDemand = true),
    LudoHome(0.65f, onDemand = true),

    // Skyline Sprint: feet, air and metal, as they are; a new [take] replaces the old file on phones that have it
    RunCoin(0.3f, onDemand = true, take = 2),
    RunJump(0.4f, onDemand = true, take = 2),
    RunSlide(0.45f, onDemand = true, take = 2),
    RunSwerve(0.22f, onDemand = true, take = 2),
    RunPower(0.6f, onDemand = true, take = 2),
    RunStumble(0.75f, onDemand = true, take = 2),
    RunCrash(0.9f, onDemand = true, take = 2),
    RunFall(0.6f, onDemand = true, take = 2),
    RunStep(0.2f, onDemand = true),
    RunLand(0.45f, onDemand = true),
    RunWind(0.3f, onDemand = true),
    RunFlap(0.5f, onDemand = true),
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

    /** Noise through two low-pass poles at [cutoff] Hz (a darker, rounder rumble), shaped by [envelope] of time. */
    private fun rumble(seconds: Float, cutoff: (Float) -> Float, random: Random, envelope: (Float) -> Float): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        var a = 0f
        var b = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val c = (2f * PI.toFloat() * cutoff(t) / RATE).coerceAtMost(0.95f)
            a += c * ((random.nextFloat() * 2f - 1f) - a)
            b += c * (a - b)
            out[i] = b * envelope(t)
        }
        // Two poles take the level down a lot: bring it back up to about 1.
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return FloatArray(n) { out[it] / peak }
    }

    /**
     * Noise through a resonant band-pass at [center] Hz (changing with time) of quality [q]: a
     * tyre's hiss, a scrape's screech, the rush of a car going by. Shaped by [envelope] of time.
     */
    private fun band(seconds: Float, center: (Float) -> Float, q: Float, random: Random, envelope: (Float) -> Float): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        var y1 = 0f
        var y2 = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val w = 2f * PI.toFloat() * center(t) / RATE
            val r = (1f - w / (2f * q)).coerceIn(0.5f, 0.9995f)
            val a1 = 2f * r * kotlin.math.cos(w)
            val a2 = -r * r
            val x = random.nextFloat() * 2f - 1f
            val y = (1f - r) * x + a1 * y1 + a2 * y2
            y2 = y1
            y1 = y
            out[i] = y * envelope(t)
        }
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return FloatArray(n) { out[it] / peak }
    }

    /**
     * A horn: each of [notes] a buzzing reed (a stack of harmonics, the upper ones softer by
     * [bright]), sounding together from [at] for [seconds], with a quick swell and release.
     */
    private fun horn(b: Buffer, at: Float, notes: List<Float>, seconds: Float, bright: Float, volume: Float = 1f, drive: Float = 0.5f) {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        for (f in notes) {
            for (k in 1..9) {
                val amp = 1f / k.toFloat().pow(bright)
                for (i in 0 until n) {
                    val t = i.toFloat() / RATE
                    out[i] += sin(2 * PI * f * k * t + k * 0.7f).toFloat() * amp
                }
            }
        }
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val env = (t / 0.015f).coerceAtMost(1f) * ((seconds - t) / 0.04f).coerceIn(0f, 1f)
            out[i] = kotlin.math.tanh(out[i] * drive) * env
        }
        b.add(at, out, volume)
    }

    /**
     * The notes and brightness of each held horn, matching its tapped horn. Every frequency is a
     * whole multiple of 5 Hz, so each harmonic fits [HORN_LOOP] exactly and the loop joins up without a click.
     */
    private fun hornLoopNotes(sfx: Sfx): HornVoice? = when (sfx) {
        Sfx.HornHold -> CAR_HORN.copy(notes = listOf(415f, 525f))
        Sfx.HornHighHold -> SPORTS_HORN.copy(notes = listOf(555f, 700f))
        Sfx.HornDeepHold -> DEEP_HORN.copy(notes = listOf(275f, 350f, 415f))
        Sfx.HornBikeHold -> HornVoice(listOf(440f), 0.8f)
        Sfx.HornScooterHold -> HornVoice(listOf(740f), 1.4f)
        else -> null
    }

    /**
     * A horn's notes, how fast its harmonics fade ([bright]: lower is buzzier) and how hard it is
     * driven. The cars' horns are buzzy and driven hard: a phone's small speaker hardly plays their
     * low notes, so it is the bright upper harmonics that carry them over the engine.
     */
    private data class HornVoice(val notes: List<Float>, val bright: Float, val drive: Float = 0.5f)

    private val CAR_HORN = HornVoice(listOf(415f, 523f), 0.7f, 1.0f)
    private val SPORTS_HORN = HornVoice(listOf(554f, 698f), 0.6f, 1.0f)
    private val DEEP_HORN = HornVoice(listOf(277f, 349f, 415f), 0.55f, 1.1f)

    /** Seconds in a held horn's loop. */
    private const val HORN_LOOP = 0.2f

    /** A held horn: the same buzzing reeds as [horn], steady, one seamless [HORN_LOOP] long. */
    private fun hornLoop(notes: List<Float>, bright: Float, drive: Float): FloatArray {
        val n = (HORN_LOOP * RATE).toInt()
        val out = FloatArray(n)
        for (f in notes) for (k in 1..9) {
            val amp = 1f / k.toFloat().pow(bright)
            for (i in 0 until n) out[i] += sin(2 * PI * f * k * i / RATE + k * 0.7f).toFloat() * amp
        }
        for (i in 0 until n) out[i] = kotlin.math.tanh(out[i] * drive)
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return FloatArray(n) { out[it] / peak * 0.9f }
    }

    /** Broken glass: a shower of tiny bright pings, thinning out. */
    private fun glass(seconds: Float, random: Random): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        repeat(70) {
            val at = (random.nextFloat().pow(2.2f) * seconds * 0.8f * RATE).toInt()
            val f = 2600f + random.nextFloat() * 4200f
            val amp = (0.3f + random.nextFloat() * 0.7f) * (1f - at.toFloat() / n)
            val len = (0.03f + random.nextFloat() * 0.09f) * RATE
            for (j in 0 until len.toInt()) {
                if (at + j >= n) break
                out[at + j] += sin(2 * PI * f * j / RATE).toFloat() * amp * exp(-j / (len * 0.25f))
            }
        }
        return out
    }

    /** A struck piece of metal: inharmonic partials [freqs], each dying away at its own rate. */
    private fun clang(freqs: List<Float>, seconds: Float, decay: Float): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        freqs.forEachIndexed { k, f ->
            val d = decay * (1f + k * 0.45f)
            val amp = 1f / (1f + k * 0.6f)
            for (i in 0 until n) {
                val t = i.toFloat() / RATE
                out[i] += sin(2 * PI * f * t).toFloat() * amp * exp(-d * t)
            }
        }
        return out
    }

    /** Burning debris: sparse sharp clicks over [seconds], thinning out. */
    private fun crackle(seconds: Float, perSecond: Float, random: Random): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        var i = 0
        while (i < n) {
            val t = i.toFloat() / RATE
            i += (RATE / perSecond * (0.3f + random.nextFloat() * 1.4f) * (1f + t * 2f)).toInt().coerceAtLeast(1)
            val amp = (0.4f + random.nextFloat() * 0.6f) * (1f - t / seconds).coerceAtLeast(0f)
            val len = 40 + random.nextInt(80)
            for (j in 0 until len) if (i + j < n) out[i + j] += (random.nextFloat() * 2f - 1f) * amp * exp(-j / 14f)
        }
        return out
    }

    /**
     * An explosion: a sharp crack, a body of roaring noise that darkens as it dies, a deep thump
     * felt more than heard, and debris crackling after. [size] (about 0.5..2) scales it all.
     */
    private fun explosion(b: Buffer, at: Float, size: Float, random: Random, volume: Float = 1f) {
        val len = 0.5f + 0.6f * size
        b.add(at, noise(0.04f, 0.85f, 60f, random), 0.7f * volume)
        // Most of it between 150 Hz and 2 kHz, where a phone's speaker can play it.
        b.add(at, rumble(len, { t -> 2400f * exp(-t * 5f / size) + 420f }, random) { t -> (t / 0.006f).coerceAtMost(1f) * exp(-t * 4.2f / size) }, 1f * volume)
        b.add(at, rumble(len * 1.3f, { 220f }, random) { t -> (t / 0.01f).coerceAtMost(1f) * exp(-t * 2.6f / size) }, 0.55f * volume)
        b.add(at, tone(110f * (1.3f - size * 0.15f), 55f, len * 0.8f, decay = 5f / size), 0.3f * volume)
        b.add(at + 0.08f, crackle(len, 24f, random), 0.25f * volume)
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
        hornLoopNotes(sfx)?.let { return hornLoop(it.notes, it.bright, it.drive) }
        val b: Buffer
        when (sfx) {
            Sfx.Shoot -> {
                // A short burst from a rotary cannon: four rounds a few milliseconds apart, each a
                // crack of bright noise over a low punch.
                b = Buffer(0.11f)
                repeat(4) { i ->
                    val at = i * 0.021f
                    b.add(at, noise(0.02f, 0.75f, 140f, random), 0.8f)
                    b.add(at, rumble(0.05f, { 900f }, random) { t -> exp(-t * 70f) }, 0.7f)
                    b.add(at, tone(180f, 100f, 0.04f, decay = 60f), 0.45f)
                }
            }
            Sfx.EnemyHit -> {
                // Rounds striking an airframe: a tick and a short metallic ring.
                b = Buffer(0.1f)
                b.add(0f, noise(0.012f, 0.9f, 200f, random), 0.8f)
                b.add(0f, clang(listOf(1840f, 2710f, 3530f, 4380f), 0.09f, 45f), 0.35f)
                b.add(0f, rumble(0.06f, { 1400f }, random) { t -> exp(-t * 60f) }, 0.4f)
            }
            Sfx.Explode -> {
                b = Buffer(1.0f)
                explosion(b, 0f, 0.8f, random)
            }
            Sfx.PowerUp -> {
                // A weapon being loaded: two clacks of metal, then a short confirming tone.
                b = Buffer(0.42f)
                for (at in listOf(0f, 0.09f)) {
                    b.add(at, noise(0.008f, 0.95f, 300f, random), 0.9f)
                    b.add(at, clang(listOf(2200f, 3150f, 4900f), 0.05f, 90f), 0.4f)
                    b.add(at, tone(240f, 160f, 0.03f, decay = 90f), 0.5f)
                }
                b.add(0.19f, tone(1320f, 1320f, 0.07f, decay = 20f), 0.35f)
                b.add(0.27f, tone(1760f, 1760f, 0.12f, decay = 18f), 0.35f)
            }
            Sfx.PlayerHit -> {
                // Your own plane hit: a heavy thud through the airframe, tearing metal and a warning tone.
                b = Buffer(0.75f)
                b.add(0f, noise(0.03f, 0.9f, 80f, random), 0.6f)
                b.add(0f, rumble(0.4f, { t -> 1600f * exp(-t * 9f) + 120f }, random) { t -> exp(-t * 8f) }, 0.9f)
                b.add(0f, tone(140f, 60f, 0.35f, decay = 8f), 0.45f)
                b.add(0.01f, clang(listOf(410f, 633f, 892f, 1270f), 0.4f, 9f), 0.35f)
                repeat(2) { i -> b.add(0.32f + i * 0.17f, tone(980f, 980f, 0.11f, Wave.Square, decay = 4f), 0.12f) }
            }
            Sfx.Wave -> {
                // A radio call: a burst of squelch, then the two beeps of a transmission.
                b = Buffer(0.45f)
                b.add(0f, rumble(0.12f, { 2600f }, random) { t -> (1f - t / 0.12f) }, 0.35f)
                b.add(0f, noise(0.12f, 0.95f, 10f, random), 0.12f)
                b.add(0.14f, tone(1150f, 1150f, 0.09f, decay = 6f), 0.4f)
                b.add(0.26f, tone(1150f, 1150f, 0.12f, decay = 6f), 0.4f)
            }
            Sfx.GameOver -> {
                // Shot down: a blast, the engine winding down and a last rumble.
                b = Buffer(2.2f)
                explosion(b, 0f, 1.4f, random)
                b.add(0.1f, tone(3200f, 260f, 1.9f, decay = 1.4f), 0.12f)
                b.add(0.1f, tone(4700f, 380f, 1.9f, decay = 1.8f), 0.05f)
                explosion(b, 0.55f, 0.9f, random, 0.5f)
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
                // A warning klaxon: a harsh, buzzing two-note horn, three times.
                b = Buffer(1.5f)
                repeat(3) { i ->
                    val at = i * 0.48f
                    for (f in listOf(370f, 466f)) {
                        b.add(at, tone(f, f, 0.34f, Wave.Square, decay = 0.6f, attack = 0.01f), 0.4f)
                        b.add(at, tone(f * 2f, f * 2f, 0.34f, Wave.Triangle, decay = 0.6f, attack = 0.01f), 0.2f)
                    }
                }
            }
            Sfx.BossDown -> {
                // A chain of blasts tearing through it, then a long, deep rumble.
                b = Buffer(2.6f)
                listOf(0f to 1f, 0.22f to 0.8f, 0.4f to 1.2f, 0.75f to 1.8f).forEach { (at, size) -> explosion(b, at, size, random, 0.8f) }
                b.add(0.7f, rumble(1.9f, { 180f }, random) { t -> (t / 0.1f).coerceAtMost(1f) * exp(-t * 1.6f) }, 0.6f)
            }
            Sfx.Missile -> {
                // A missile launch: the ignition's crack and a rocket's rough roar rushing away.
                b = Buffer(0.8f)
                b.add(0f, noise(0.03f, 0.9f, 90f, random), 0.6f)
                b.add(0f, rumble(0.8f, { t -> 1800f * exp(-t * 2.5f) + 300f }, random) { t -> (t / 0.02f).coerceAtMost(1f) * exp(-t * 4f) * (0.8f + 0.2f * sin(t * 190f)) }, 1f)
                b.add(0f, noise(0.6f, 0.5f, 6f, random), 0.18f)
            }
            Sfx.Crash -> {
                // A real smash: the heavy hit, bent metal ringing, glass going everywhere, then the
                // long scrape of metal down the tarmac.
                b = Buffer(1.8f)
                b.add(0f, noise(0.03f, 0.9f, 80f, random), 0.8f)
                b.add(0f, rumble(0.45f, { t -> 900f * exp(-t * 9f) + 120f }, random) { t -> (t / 0.003f).coerceAtMost(1f) * exp(-t * 9f) }, 1f)
                b.add(0f, tone(85f, 40f, 0.35f, decay = 9f), 0.45f)
                b.add(0.01f, clang(listOf(410f, 1033f, 1679f, 2417f, 3290f), 0.9f, 5f), 0.32f)
                b.add(0.03f, glass(1.0f, random), 0.35f)
                b.add(0.18f, band(1.5f, { t -> 2300f - 900f * t + 260f * sin(t * 37f) }, 6f, random) { t -> (t / 0.08f).coerceAtMost(1f) * exp(-t * 1.9f) * (0.75f + 0.25f * sin(t * 61f)) }, 0.5f)
                b.add(0.18f, rumble(1.4f, { 380f }, random) { t -> (t / 0.1f).coerceAtMost(1f) * exp(-t * 2.2f) }, 0.4f)
            }
            Sfx.CloseCall -> {
                // A car flashing past: its tyres' roar and wind swelling and falling away, the
                // engine note dropping as it goes (the Doppler effect).
                b = Buffer(0.75f)
                b.add(0f, band(0.75f, { t -> 1500f - 900f * (t / 0.75f) }, 2.2f, random) { t -> exp(-((t - 0.22f) * (t - 0.22f)) * 60f) }, 0.9f)
                b.add(0f, rumble(0.75f, { t -> 700f - 400f * (t / 0.75f) }, random) { t -> exp(-((t - 0.24f) * (t - 0.24f)) * 45f) }, 0.6f)
                b.add(0.04f, tone(210f, 150f, 0.5f, Wave.Triangle, decay = 3f, attack = 0.12f), 0.22f)
            }
            Sfx.Engine -> b = Buffer(0.1f) // Rendered by engine() above.
            Sfx.HornHold, Sfx.HornHighHold, Sfx.HornDeepHold, Sfx.HornBikeHold, Sfx.HornScooterHold -> b = Buffer(0.1f) // By hornLoop() above.
            Sfx.FlakBurst -> {
                // An anti-aircraft shell bursting nearby: a hard crack and a short, dark boom.
                b = Buffer(0.6f)
                b.add(0f, noise(0.025f, 0.95f, 120f, random), 0.9f)
                b.add(0f, rumble(0.5f, { t -> 1200f * exp(-t * 10f) + 140f }, random) { t -> (t / 0.004f).coerceAtMost(1f) * exp(-t * 9f) }, 0.8f)
                b.add(0.05f, crackle(0.3f, 40f, random), 0.2f)
            }
            Sfx.TankShell -> {
                // A tank's gun far below: a deep boom with a sharp edge.
                b = Buffer(0.9f)
                b.add(0f, noise(0.015f, 0.7f, 150f, random), 0.4f)
                b.add(0f, rumble(0.85f, { t -> 900f * exp(-t * 6f) + 200f }, random) { t -> (t / 0.005f).coerceAtMost(1f) * exp(-t * 5f) }, 1f)
                b.add(0f, tone(95f, 50f, 0.5f, decay = 6f), 0.35f)
            }
            Sfx.Bomb -> {
                // The air strike: jets screaming in, then the bombs walking across the ground.
                b = Buffer(3.0f)
                b.add(0f, rumble(1.1f, { t -> 600f + 3000f * t }, random) { t -> (t / 0.5f).coerceAtMost(1f) * exp(-(t - 0.4f).coerceAtLeast(0f) * 4f) }, 0.5f)
                b.add(0f, tone(1800f, 3200f, 0.6f, decay = 2f, attack = 0.3f), 0.05f)
                listOf(0.3f to 1.4f, 0.48f to 1.1f, 0.62f to 1.8f, 0.85f to 1.3f, 1.05f to 2f).forEach { (at, size) -> explosion(b, at, size, random, 0.75f) }
                b.add(0.9f, rumble(2f, { 170f }, random) { t -> (t / 0.15f).coerceAtMost(1f) * exp(-t * 1.5f) }, 0.6f)
            }
            Sfx.Slide -> {
                // A wooden block knocking into place.
                b = Buffer(0.12f)
                b.add(0f, tone(420f, 300f, 0.1f, decay = 40f))
                b.add(0f, noise(0.03f, 0.6f, 80f, random), 0.4f)
            }
            Sfx.Horn -> {
                // An everyday car's horn: two notes a third apart.
                b = Buffer(0.55f)
                horn(b, 0f, CAR_HORN.notes, 0.5f, CAR_HORN.bright, drive = CAR_HORN.drive)
            }
            Sfx.HornHigh -> {
                // A sports car's bright, high pair.
                b = Buffer(0.5f)
                horn(b, 0f, SPORTS_HORN.notes, 0.45f, SPORTS_HORN.bright, drive = SPORTS_HORN.drive)
            }
            Sfx.HornDeep -> {
                // A big car's or van's deep, brassy blast.
                b = Buffer(0.65f)
                horn(b, 0f, DEEP_HORN.notes, 0.6f, DEEP_HORN.bright, drive = DEEP_HORN.drive)
            }
            Sfx.HornBike -> {
                // A motorbike's single buzzy horn, beeped twice.
                b = Buffer(0.5f)
                horn(b, 0f, listOf(440f), 0.17f, 0.8f)
                horn(b, 0.24f, listOf(440f), 0.22f, 0.8f)
            }
            Sfx.HornScooter -> {
                // A scooter's thin, high meep-meep.
                b = Buffer(0.45f)
                horn(b, 0f, listOf(740f), 0.14f, 1.4f)
                horn(b, 0.2f, listOf(740f), 0.2f, 1.4f)
            }
            Sfx.Skid -> {
                // Tyres squealing under hard braking: a narrow screech that wavers, over a hiss.
                b = Buffer(0.8f)
                b.add(0f, band(0.8f, { t -> 1350f + 120f * sin(t * 40f) - 250f * t }, 40f, random) { t -> (t / 0.05f).coerceAtMost(1f) * (1f - t / 0.8f) }, 0.8f)
                b.add(0f, band(0.8f, { 3200f }, 3f, random) { t -> (t / 0.05f).coerceAtMost(1f) * (1f - t / 0.8f) }, 0.25f)
            }
            Sfx.Bump -> {
                // Clipping a car: a dull body-panel thud, plastic cracking and a short scrape.
                b = Buffer(0.6f)
                b.add(0f, rumble(0.3f, { t -> 600f * exp(-t * 15f) + 90f }, random) { t -> (t / 0.002f).coerceAtMost(1f) * exp(-t * 16f) }, 1f)
                b.add(0f, tone(110f, 60f, 0.2f, decay = 18f), 0.5f)
                b.add(0.005f, crackle(0.12f, 120f, random), 0.35f)
                b.add(0.02f, clang(listOf(640f, 1510f, 2390f), 0.3f, 14f), 0.18f)
                b.add(0.06f, band(0.45f, { t -> 2000f - 1200f * t }, 5f, random) { t -> (t / 0.03f).coerceAtMost(1f) * exp(-t * 7f) }, 0.35f)
            }
            Sfx.Clunk -> {
                // Knocking it into first: the gearbox's solid clunk.
                b = Buffer(0.2f)
                b.add(0f, rumble(0.15f, { t -> 500f * exp(-t * 30f) + 120f }, random) { t -> (t / 0.002f).coerceAtMost(1f) * exp(-t * 35f) }, 1f)
                b.add(0f, clang(listOf(880f, 1960f), 0.12f, 40f), 0.25f)
            }
            Sfx.Chime -> {
                // The dashboard's chime: two clean notes.
                b = Buffer(0.7f)
                b.add(0f, bell(988f, 0.4f, decay = 9f), 0.7f)
                b.add(0.14f, bell(1319f, 0.55f, decay = 7f), 0.7f)
            }
            Sfx.LevelUp -> {
                // Jets roaring overhead: noise swelling and darkening as they pass, with a falling whine.
                b = Buffer(1.8f)
                b.add(0f, rumble(1.8f, { t -> 300f + 2600f * exp(-((t - 0.6f) * (t - 0.6f)) * 6f) }, random) { t -> exp(-((t - 0.6f) * (t - 0.6f)) * 5f) }, 0.9f)
                b.add(0f, rumble(1.8f, { 200f }, random) { t -> exp(-((t - 0.7f) * (t - 0.7f)) * 4f) }, 0.45f)
                b.add(0.2f, tone(2400f, 900f, 1.2f, decay = 1.5f, attack = 0.3f), 0.06f)
            }
            Sfx.EggRoll -> {
                // One dry tick of a piezo beeper as an egg rolls on a step.
                b = Buffer(0.04f)
                b.add(0f, tone(1480f, 1480f, 0.03f, Wave.Square, decay = 40f))
            }
            Sfx.EggCatch -> {
                // Two quick rising beeps.
                b = Buffer(0.16f)
                b.add(0f, tone(1319f, 1319f, 0.05f, Wave.Square, decay = 14f), 0.8f)
                b.add(0.05f, tone(1976f, 1976f, 0.1f, Wave.Square, decay = 18f), 0.8f)
            }
            Sfx.EggBreak -> {
                // The shell's crack, a wet splat and a falling beep.
                b = Buffer(0.5f)
                b.add(0.02f, crackle(0.09f, 160f, random), 0.7f)
                b.add(0.03f, rumble(0.2f, { t -> 1500f * exp(-t * 14f) + 200f }, random) { t -> exp(-t * 18f) }, 0.8f)
                b.add(0.1f, tone(720f, 240f, 0.36f, Wave.Square, decay = 6f), 0.4f)
            }
            Sfx.EggPress -> {
                b = Buffer(0.04f)
                b.add(0f, tone(880f, 760f, 0.03f, Wave.Triangle, decay = 50f))
            }
            Sfx.EggMilestone -> {
                // A little fanfare.
                b = Buffer(0.6f)
                listOf(1047f, 1319f, 1568f, 2093f).forEachIndexed { i, f -> b.add(i * 0.08f, tone(f, f, if (i == 3) 0.3f else 0.08f, Wave.Square, decay = 7f), 0.6f) }
            }
            Sfx.EggOver -> {
                // Four sinking beeps, after the last egg has broken.
                b = Buffer(1.35f)
                listOf(784f, 659f, 523f, 392f).forEachIndexed { i, f -> b.add(0.35f + i * 0.2f, tone(f, f * 0.97f, if (i == 3) 0.38f else 0.17f, Wave.Square, decay = 4f), 0.6f) }
            }
            Sfx.CarromStrike -> {
                // A fingernail's flick on the heavy striker: a dull thump with a click on top.
                b = Buffer(0.16f)
                b.add(0f, tone(420f, 210f, 0.12f, decay = 26f, attack = 0.001f), 0.8f)
                b.add(0f, tone(2350f, 1900f, 0.03f, decay = 90f, attack = 0.0005f), 0.45f)
                b.add(0f, noise(0.02f, 0.4f, 160f, random), 0.35f)
            }
            Sfx.CarromHit -> {
                // Two polished discs: a hard, bright clack that dies at once.
                b = Buffer(0.1f)
                b.add(0f, clang(listOf(2780f, 4130f, 5900f), 0.06f, 70f), 0.8f)
                b.add(0f, tone(1180f, 1050f, 0.05f, decay = 60f, attack = 0.0005f), 0.5f)
                b.add(0f, noise(0.012f, 0.7f, 260f, random), 0.3f)
            }
            Sfx.CarromCushion -> {
                // A disc against the wooden frame.
                b = Buffer(0.16f)
                b.add(0f, tone(310f, 250f, 0.13f, decay = 30f, attack = 0.001f), 0.8f)
                b.add(0f, tone(860f, 780f, 0.06f, decay = 50f, attack = 0.001f), 0.4f)
                b.add(0f, noise(0.02f, 0.3f, 140f, random), 0.3f)
            }
            Sfx.CarromPocket -> {
                // Over the edge, then into the net and against the coins already there.
                b = Buffer(0.42f)
                b.add(0f, tone(620f, 170f, 0.14f, decay = 16f, attack = 0.002f), 0.8f)
                b.add(0.1f, clang(listOf(1900f, 2950f), 0.05f, 60f), 0.4f)
                b.add(0.17f, clang(listOf(1650f, 2600f), 0.05f, 60f), 0.22f)
                b.add(0.08f, rumble(0.2f, { 500f }, random) { t -> exp(-t * 22f) }, 0.4f)
            }
            Sfx.CarromQueen -> {
                b = Buffer(1.0f)
                listOf(880f, 1109f, 1319f, 1760f).forEachIndexed { i, f -> b.add(i * 0.07f, bell(f, 0.7f, decay = 6f), 0.5f) }
            }
            Sfx.CarromPlace -> {
                // The striker set down on the board.
                b = Buffer(0.08f)
                b.add(0f, tone(540f, 420f, 0.06f, decay = 50f, attack = 0.001f), 0.7f)
                b.add(0f, noise(0.015f, 0.35f, 180f, random), 0.3f)
            }
            Sfx.CarromTurn -> {
                b = Buffer(0.4f)
                b.add(0f, bell(784f, 0.25f, decay = 12f), 0.6f)
                b.add(0.09f, bell(1175f, 0.3f, decay = 11f), 0.6f)
            }
            Sfx.CarromFoul -> {
                b = Buffer(0.5f)
                b.add(0f, tone(330f, 311f, 0.18f, Wave.Triangle, decay = 7f), 0.7f)
                b.add(0.17f, tone(247f, 220f, 0.32f, Wave.Triangle, decay = 6f), 0.8f)
            }
            Sfx.CarromWin -> {
                // Up the scale to a ringing chord.
                b = Buffer(1.9f)
                listOf(523f, 659f, 784f, 1047f).forEachIndexed { i, f -> b.add(i * 0.12f, bell(f, 0.6f, decay = 6f), 0.6f) }
                for (f in listOf(1047f, 1319f, 1568f)) b.add(0.5f, bell(f, 1.3f, decay = 3f), 0.45f)
            }
            Sfx.ChessMove -> {
                // A weighted piece set down on a wooden board.
                b = Buffer(0.13f)
                b.add(0f, tone(265f, 190f, 0.1f, decay = 34f, attack = 0.001f), 0.8f)
                b.add(0f, tone(910f, 780f, 0.035f, decay = 75f, attack = 0.0005f), 0.4f)
                b.add(0f, noise(0.018f, 0.3f, 170f, random), 0.35f)
            }
            Sfx.ChessCapture -> {
                // Piece against piece, then down on the square.
                b = Buffer(0.24f)
                b.add(0f, clang(listOf(1450f, 2230f, 3300f), 0.05f, 65f), 0.6f)
                b.add(0f, noise(0.012f, 0.6f, 230f, random), 0.3f)
                b.add(0.065f, tone(230f, 160f, 0.13f, decay = 27f, attack = 0.001f), 0.9f)
                b.add(0.065f, noise(0.025f, 0.28f, 130f, random), 0.4f)
            }
            Sfx.ChessCheck -> {
                b = Buffer(0.5f)
                b.add(0f, tone(265f, 190f, 0.1f, decay = 34f, attack = 0.001f), 0.7f)
                b.add(0.05f, bell(740f, 0.3f, decay = 11f), 0.6f)
                b.add(0.15f, bell(988f, 0.34f, decay = 10f), 0.65f)
            }
            Sfx.ChessMate -> {
                // The king goes over, under a low chord.
                b = Buffer(1.3f)
                b.add(0f, tone(230f, 130f, 0.2f, decay = 18f, attack = 0.001f), 0.8f)
                b.add(0.12f, clang(listOf(1300f, 2050f), 0.05f, 60f), 0.3f)
                for (f in listOf(196f, 294f, 392f, 587f)) b.add(0.1f, bell(f, 1.1f, decay = 4f), 0.45f)
            }
            Sfx.ChessDraw -> {
                b = Buffer(1.1f)
                listOf(523f, 587f, 523f).forEachIndexed { i, f -> b.add(i * 0.18f, bell(f, 0.6f, decay = 6f), 0.6f) }
            }
            Sfx.GlowPlace -> {
                // A smooth stone set down in its place.
                b = Buffer(0.14f)
                b.add(0f, tone(340f, 210f, 0.12f, decay = 34f, attack = 0.001f))
                b.add(0f, noise(0.02f, 0.45f, 150f, random), 0.35f)
                b.add(0.004f, tone(1320f, 1320f, 0.07f, decay = 55f), 0.12f)
            }
            Sfx.GlowBurst -> {
                // A run of glass chimes with a breath of sparkle.
                b = Buffer(0.7f)
                listOf(784f, 988f, 1175f, 1568f).forEachIndexed { i, f -> b.add(i * 0.045f, bell(f, 0.5f, decay = 8f), 0.55f) }
                b.add(0.02f, band(0.4f, { t -> 3200f + 5000f * t }, 3f, random) { t -> (t / 0.03f).coerceAtMost(1f) * exp(-t * 9f) }, 0.3f)
            }
            Sfx.GlowBlast -> {
                // The same with a thump under it and a chord on top.
                b = Buffer(1.0f)
                b.add(0f, tone(150f, 48f, 0.3f, decay = 11f, attack = 0.002f), 0.9f)
                listOf(784f, 988f, 1175f, 1568f, 1976f).forEachIndexed { i, f -> b.add(i * 0.035f, bell(f, 0.75f, decay = 5.5f), 0.5f) }
                b.add(0f, band(0.6f, { t -> 2200f + 6000f * t }, 2.5f, random) { t -> (t / 0.02f).coerceAtMost(1f) * exp(-t * 6f) }, 0.4f)
            }
            Sfx.LudoRoll -> {
                // The die knocks on the wood, closer and closer together and softer, until it lies still.
                b = Buffer(0.75f)
                var at = 0f
                var gap = 0.13f
                var loud = 1f
                while (at < 0.6f) {
                    val f = 620f + random.nextFloat() * 420f
                    b.add(at, tone(f, f * 0.7f, 0.05f, decay = 75f, attack = 0.0007f), 0.8f * loud)
                    b.add(at, tone(230f, 150f, 0.07f, decay = 48f, attack = 0.001f), 0.6f * loud)
                    b.add(at, noise(0.02f, 0.25f, 190f, random), 0.45f * loud)
                    at += gap
                    gap = (gap * 0.84f).coerceAtLeast(0.035f)
                    loud *= 0.87f
                }
            }
            Sfx.LudoHop -> {
                b = Buffer(0.1f)
                b.add(0f, tone(520f, 400f, 0.08f, decay = 45f, attack = 0.001f))
                b.add(0f, tone(1240f, 1100f, 0.03f, decay = 95f), 0.25f)
                b.add(0f, noise(0.01f, 0.35f, 260f, random), 0.25f)
            }
            Sfx.LudoCapture -> {
                // A knock, and the token sent sliding back.
                b = Buffer(0.55f)
                b.add(0f, tone(300f, 120f, 0.12f, decay = 24f, attack = 0.001f))
                b.add(0f, noise(0.03f, 0.4f, 110f, random), 0.6f)
                b.add(0.07f, tone(980f, 240f, 0.38f, decay = 5f, attack = 0.01f), 0.5f)
            }
            Sfx.LudoHome -> {
                b = Buffer(0.8f)
                listOf(523f, 659f, 784f, 1047f).forEachIndexed { i, f -> b.add(i * 0.075f, bell(f, 0.55f, decay = 6.5f), 0.6f) }
            }
            Sfx.RunCoin -> {
                // Two coins touching: a tick, and metal that rings high and short.
                b = Buffer(0.24f)
                b.add(0f, noise(0.006f, 0.9f, 300f, random), 0.35f)
                b.add(0f, clang(listOf(3150f, 4620f, 6480f, 8210f), 0.22f, 24f), 0.8f)
                b.add(0.022f, clang(listOf(3420f, 5010f, 7050f), 0.18f, 30f), 0.35f)
            }
            Sfx.RunJump -> {
                // A push off the roof and the air that follows.
                b = Buffer(0.36f)
                b.add(0f, rumble(0.07f, { 520f }, random) { t -> (t / 0.003f).coerceAtMost(1f) * exp(-t * 55f) }, 0.55f)
                b.add(0.015f, rumble(0.33f, { t -> 700f + 1900f * exp(-(t - 0.1f) * (t - 0.1f) * 130f) }, random) { t -> (t / 0.07f).coerceAtMost(1f) * exp(-t * 9f) }, 0.75f)
            }
            Sfx.RunSlide -> {
                // Cloth and shoes over rough concrete.
                b = Buffer(0.62f)
                b.add(0f, rumble(0.6f, { t -> 2300f - 1700f * t }, random) { t -> (t / 0.025f).coerceAtMost(1f) * exp(-t * 4.5f) }, 0.8f)
                b.add(0f, crackle(0.5f, 90f, random), 0.3f)
                b.add(0f, rumble(0.09f, { 380f }, random) { t -> exp(-t * 40f) }, 0.5f)
            }
            Sfx.RunSwerve -> {
                b = Buffer(0.22f)
                b.add(0f, rumble(0.21f, { t -> 600f + 1700f * exp(-(t - 0.07f) * (t - 0.07f) * 300f) }, random) { t -> (t / 0.05f).coerceAtMost(1f) * exp(-t * 14f) })
            }
            Sfx.RunPower -> {
                // One deep, open chord that swells, with a breath of air over it.
                b = Buffer(1.1f)
                listOf(220f to 0.4f, 330f to 0.4f, 440f to 0.4f, 659f to 0.28f, 988f to 0.14f).forEach { (f, v) ->
                    b.add(0f, tone(f, f, 1.05f, Wave.Triangle, decay = 3.4f, attack = 0.05f), v)
                    b.add(0f, tone(f * 1.004f, f * 1.004f, 1.05f, decay = 3.4f, attack = 0.07f), v * 0.7f)
                }
                b.add(0f, rumble(0.7f, { t -> 900f + 3200f * t }, random) { t -> (t / 0.18f).coerceAtMost(1f) * exp(-t * 4.5f) }, 0.45f)
            }
            Sfx.RunStumble -> {
                b = Buffer(0.4f)
                b.add(0f, rumble(0.16f, { t -> 1700f * exp(-t * 12f) + 420f }, random) { t -> (t / 0.002f).coerceAtMost(1f) * exp(-t * 22f) })
                b.add(0f, tone(190f, 95f, 0.14f, decay = 20f, attack = 0.002f), 0.3f)
                b.add(0.11f, rumble(0.2f, { 1500f }, random) { t -> (t / 0.02f).coerceAtMost(1f) * exp(-t * 18f) }, 0.4f)
            }
            Sfx.RunCrash -> {
                // The knock, the weight behind it, and bits that fall after.
                b = Buffer(1.1f)
                b.add(0f, noise(0.02f, 0.7f, 120f, random), 0.6f)
                b.add(0f, rumble(0.5f, { t -> 2600f * exp(-t * 10f) + 420f }, random) { t -> (t / 0.002f).coerceAtMost(1f) * exp(-t * 9f) })
                b.add(0f, tone(170f, 70f, 0.35f, decay = 10f, attack = 0.002f), 0.3f)
                b.add(0.02f, clang(listOf(410f, 655f, 1130f), 0.4f, 12f), 0.18f)
                b.add(0.1f, crackle(0.8f, 26f, random), 0.3f)
            }
            Sfx.RunFall -> {
                // Only the wind, louder and higher.
                b = Buffer(1.2f)
                b.add(0f, rumble(1.18f, { t -> 420f + 1500f * t }, random) { t -> (t / 0.55f).coerceAtMost(1f) * ((1.18f - t) / 0.35f).coerceIn(0f, 1f) })
            }
            Sfx.RunStep -> {
                b = Buffer(0.09f)
                b.add(0f, rumble(0.085f, { t -> 1100f * exp(-t * 60f) + 260f }, random) { t -> (t / 0.0015f).coerceAtMost(1f) * exp(-t * 52f) })
                b.add(0.004f, noise(0.02f, 0.4f, 160f, random), 0.18f)
            }
            Sfx.RunLand -> {
                b = Buffer(0.2f)
                b.add(0f, rumble(0.18f, { t -> 900f * exp(-t * 30f) + 190f }, random) { t -> (t / 0.002f).coerceAtMost(1f) * exp(-t * 26f) })
                b.add(0.035f, rumble(0.1f, { 700f }, random) { t -> exp(-t * 45f) }, 0.4f)
            }
            Sfx.RunWind -> {
                // Three seconds whose end runs into its beginning, so that it can go round and round.
                val more = RATE / 2
                val raw = rumble(3.5f, { t -> 720f + 180f * sin(2f * PI.toFloat() * t / 3f) }, random) { 1f }
                b = Buffer(3f)
                for (i in b.data.indices) {
                    val k = (i.toFloat() / more).coerceAtMost(1f)
                    // As loud in the middle of the change as on either side.
                    b.data[i] = raw[i] * kotlin.math.sqrt(k) + (if (i < more) raw.getOrElse(i + 3 * RATE) { 0f } * kotlin.math.sqrt(1f - k) else 0f)
                }
            }
            Sfx.RunFlap -> {
                // Big wings: four soft beats of air, each a push and a lighter lift.
                b = Buffer(0.62f)
                for (k in 0..3) {
                    b.add(k * 0.13f, rumble(0.12f, { t -> 300f + 900f * exp(-(t - 0.04f) * (t - 0.04f) * 900f) }, random) { t -> (t / 0.025f).coerceAtMost(1f) * exp(-t * 26f) }, 0.6f + 0.13f * k)
                    b.add(k * 0.13f + 0.065f, rumble(0.06f, { 1900f }, random) { t -> (t / 0.02f).coerceAtMost(1f) * exp(-t * 45f) }, 0.16f)
                }
            }
            Sfx.CarromLose -> {
                b = Buffer(1.3f)
                listOf(440f, 392f, 330f, 262f).forEachIndexed { i, f -> b.add(i * 0.2f, bell(f, 0.6f, decay = 5f), 0.6f) }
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
