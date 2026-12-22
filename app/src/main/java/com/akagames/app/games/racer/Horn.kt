package com.akagames.app.games.racer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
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

/** What the horn button does: set round each driving game's controls, so the button sounds that vehicle's horn. */
internal val LocalHorn = staticCompositionLocalOf<() -> Unit> { {} }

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

/** A round glass button with a horn on it: tap to sound the horn. */
@Composable
internal fun HornButton(modifier: Modifier = Modifier) {
    val horn by rememberUpdatedState(LocalHorn.current)
    Box(
        modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(Color(0x99101722))
            .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
            .testTag("horn")
            .semantics {
                contentDescription = "Horn"
                role = Role.Button
                onClick { horn(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    horn()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(30.dp)) {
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
