package com.akagames.app.games.racer

import com.akagames.app.sound.HornDuck
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.akagames.app.games.moto.MotoGearbox
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.sound.EngineAudio
import com.akagames.app.sound.EngineLayout
import com.akagames.app.sound.SilenceOnPause
import com.akagames.app.ui.GameSound

/** The engine under each Highway Dash car, for its sound. */
fun RacerCar.engine(): EngineLayout = when (this) {
    RacerCar.Coupe -> EngineLayout.FlatSix
    RacerCar.Muscle -> EngineLayout.V8
    RacerCar.Rally -> EngineLayout.TurboFour
}

/** The engine under each City Missions car. */
fun CityCar.engine(): EngineLayout = when (this) {
    CityCar.Gt, CityCar.Coupe -> EngineLayout.FlatSix
    CityCar.Compact, CityCar.Sedan, CityCar.Taxi -> EngineLayout.CarFour
    CityCar.Courier -> EngineLayout.Diesel
    CityCar.Ranger, CityCar.Phantom -> EngineLayout.V8
    CityCar.Volt -> EngineLayout.Electric
    CityCar.Formula -> EngineLayout.V10
}

/** What the car is doing for its engine sound: speed in km/h (either way), and the pedals. */
class Pedals(val kmh: Float, val throttle: Boolean, val brake: Boolean)

/**
 * The car's engine, made live as you drive ([layout]) through a six-speed gearbox topping out at
 * [topKmh]: it changes up as you speed up and blips down as you brake, with the wind at speed. It
 * plays while [running] (idling while [idling]) and the app is in front, reading [pedals] every
 * frame. Returns false where live sound can't play (or under test), so the caller can fall back
 * to the plain engine loop.
 */
@Composable
fun liveCarEngine(layout: EngineLayout, topKmh: Float, running: Boolean, idling: Boolean, sound: GameSound, pedals: () -> Pedals): Boolean {
    val live = remember(layout, sound.on) { if (sound.on) EngineAudio.start(layout) else null }
    DisposableEffect(live) { onDispose { live?.release() } }
    if (live == null) return false
    SilenceOnPause { live.active = false }
    val shown = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val on = running && shown
    val idle = idling && shown
    val read by rememberUpdatedState(pedals)
    LaunchedEffect(live, layout, topKmh, on, idle) {
        live.active = on || idle
        if (!on && !idle) return@LaunchedEffect
        val box = MotoGearbox(layout, topKmh)
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            live.active = true
            val p = if (on) read() else Pedals(0f, false, false)
            box.update(dt, p.kmh, p.throttle, p.brake)
            val wind = (p.kmh / 260f).coerceIn(0f, 1f)
            live.set(box.rpm, box.load, wind, sound.level * (if (on) 0.9f else 0.6f) * HornDuck.carEngine())
        }
    }
    return true
}
