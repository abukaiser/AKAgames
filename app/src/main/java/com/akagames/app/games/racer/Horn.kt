package com.akagames.app.games.racer

import androidx.compose.foundation.systemGestureExclusion
import com.akagames.app.sound.HornDuck
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.unit.dp
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.sound.Sfx
import com.akagames.app.ui.GameSound
import kotlinx.coroutines.Job
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The horn button's two ends: pressed down and let go. */
interface HornControl {
    fun press()
    fun release()
}

private object NoHorn : HornControl {
    override fun press() = Unit
    override fun release() = Unit
}

/** What the horn button does: set round each driving game's controls, so the button sounds that vehicle's horn. */
internal val LocalHorn = staticCompositionLocalOf<HornControl> { NoHorn }

/** The held version of each tapped horn: a seamless loop of the same notes. */
fun Sfx.held(): Sfx = when (this) {
    Sfx.HornHigh -> Sfx.HornHighHold
    Sfx.HornDeep -> Sfx.HornDeepHold
    Sfx.HornBike -> Sfx.HornBikeHold
    Sfx.HornScooter -> Sfx.HornScooterHold
    else -> Sfx.HornHold
}

/**
 * A horn that sounds for as long as it is held: it swells in on [HornControl.press], keeps going,
 * and dies away on [HornControl.release], never shorter than a quick toot. [horn] is the vehicle's
 * horn, or null with no vehicle. [honk] tells the traffic: once on the press, then about once a
 * second while it is held, so a long blast clears car after car.
 */
@Composable
internal fun rememberHorn(sound: GameSound, horn: () -> Sfx?, honk: () -> Unit): HornControl {
    val scope = rememberCoroutineScope()
    val currentHorn by rememberUpdatedState(horn)
    val currentHonk by rememberUpdatedState(honk)
    val control = remember(sound) {
        object : HornControl {
            var held = false
            var job: Job? = null

            override fun press() {
                if (held) return
                held = true
                job?.cancel()
                job = scope.launch {
                    val sfx = currentHorn()?.held() ?: return@launch
                    currentHonk()
                    HornDuck.sounding = true
                    val stream = sound.loop(sfx, 0f, 1f)
                    try {
                        val start = System.nanoTime()
                        var lastHonk = start
                        // A quick swell, so it starts without a click.
                        for (k in 1..FADE_STEPS) { sound.adjustLoop(stream, sfx, k.toFloat() / FADE_STEPS, 1f); delay(FADE_STEP_MS) }
                        while (held || System.nanoTime() - start < MIN_NANOS) {
                            delay(20)
                            if (held && System.nanoTime() - lastHonk > REHONK_NANOS) { currentHonk(); lastHonk = System.nanoTime() }
                        }
                        for (k in FADE_STEPS - 1 downTo 0) { sound.adjustLoop(stream, sfx, k.toFloat() / FADE_STEPS, 1f); delay(FADE_STEP_MS) }
                    } finally {
                        sound.stopLoop(stream)
                        // Only the latest blast lets the engine back up (a new press may have taken over).
                        if (job === coroutineContext[Job]) HornDuck.sounding = false
                    }
                }
            }

            override fun release() {
                held = false
            }
        }
    }
    DisposableEffect(control) { onDispose { control.release() } }
    return control
}

private const val FADE_STEPS = 4
private const val FADE_STEP_MS = 8L
/** A tap still gives a short toot this long. */
private const val MIN_NANOS = 280_000_000L
private const val REHONK_NANOS = 1_000_000_000L

/** Each of Highway Dash's cars has its own horn. */
fun RacerCar.horn(): Sfx = when (this) {
    RacerCar.Coupe -> Sfx.HornHigh
    RacerCar.Muscle -> Sfx.HornDeep
    RacerCar.Rally -> Sfx.Horn
}

fun CityCar.horn(): Sfx = when (this) {
    CityCar.Gt, CityCar.Coupe, CityCar.Formula -> Sfx.HornHigh
    CityCar.Courier, CityCar.Ranger, CityCar.Phantom -> Sfx.HornDeep
    else -> Sfx.Horn
}

/** And each of Moto Rush's bikes: a scooter meeps, a big tourer has a car's horn, the rest beep. */
fun Bike.horn(): Sfx = when (this) {
    Bike.Breeze -> Sfx.HornScooter
    Bike.Voyager -> Sfx.Horn
    else -> Sfx.HornBike
}

/**
 * A round glass button with a horn on it: the horn sounds for as long as it is held. The round is
 * [HORN_SIZE] across, and it answers a touch anywhere in a square [HORN_TOUCH] across round it, so
 * a thumb that lands a little off still sounds it.
 */
@Composable
internal fun HornButton(modifier: Modifier = Modifier) {
    val horn by rememberUpdatedState(LocalHorn.current)
    var down by remember { mutableStateOf(false) }
    // If the button goes away while held (a pause, a crash), the horn stops.
    DisposableEffect(Unit) { onDispose { horn.release() } }
    Box(
        modifier
            .size(HORN_TOUCH)
            .systemGestureExclusion()
            .testTag("horn")
            .semantics {
                contentDescription = "Horn"
                role = Role.Button
                onClick { horn.press(); horn.release(); true }
            }
            .pointerInput(Unit) {
                // Sounds until every finger on the button lifts, even if the thumb rolls off its edge.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    down = true
                    horn.press()
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        down = false
                        horn.release()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(HORN_SIZE)
                .clip(CircleShape)
                .background(if (down) Color(0xCC2A3446) else Color(0x99101722))
                .border(2.dp, Color.White.copy(alpha = if (down) 0.9f else 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(42.dp)) {
                val w = size.width
                val white = Color.White.copy(alpha = 0.92f)
                // A trumpet horn: a narrow tube flaring to a bell, with sound waves coming out.
                val p = Path().apply {
                    moveTo(w * 0.08f, w * 0.44f)
                    lineTo(w * 0.36f, w * 0.44f)
                    lineTo(w * 0.62f, w * 0.2f)
                    lineTo(w * 0.62f, w * 0.8f)
                    lineTo(w * 0.36f, w * 0.56f)
                    lineTo(w * 0.08f, w * 0.56f)
                    close()
                }
                drawPath(p, white)
                for (k in 0..1) {
                    val r = w * (0.14f + k * 0.12f)
                    drawArc(white, -40f, 80f, false, Offset(w * 0.66f - r, w * 0.5f - r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(w * 0.06f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

/** The horn button's round, and the square round it that a touch sounds it in. */
internal val HORN_SIZE = 72.dp
internal val HORN_TOUCH = 88.dp
