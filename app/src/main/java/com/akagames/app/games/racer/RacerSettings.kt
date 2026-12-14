package com.akagames.app.games.racer

import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.ui.SoundPrefs

/** The player's car. Looks only; every car drives the same. */
enum class RacerCar(val label: String) {
    Coupe("Coupe"),
    Muscle("Muscle"),
    Rally("Rally"),
}

/** Steering with the arrows (or dragging), or by tilting the phone like a steering wheel. */
enum class RacerControls(val label: String) { Touch("TOUCH"), Tilt("TILT") }

/** Full 3D drawn by Filament, or the lighter classic drawing for older phones. */
enum class RacerGraphics(val label: String) { HD("3D HD"), Classic("CLASSIC") }

/** Highway Dash's own options, kept in the game's settings popup. */
data class RacerSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val mode: RoadMode = RoadMode.OneWay,
    val car: RacerCar = RacerCar.Coupe,
    val controls: RacerControls = RacerControls.Touch,
    val tiltSpeed: TiltSpeed = TiltSpeed.Medium,
    val view: RacerView = RacerView.Cockpit,
    val graphics: RacerGraphics = RacerGraphics.HD,
) {
    companion object {
        const val MODE = "mode"
        const val CAR = "car"
        const val CONTROLS = "controls"
        const val TILT_SPEED = "tiltspeed"
        const val VIEW = "view"
        const val GRAPHICS = "graphics"

        fun from(map: Map<String, String>) = RacerSettings(
            sound = SoundPrefs.from(map),
            mode = RoadMode.entries.firstOrNull { it.name == map[MODE] } ?: RoadMode.OneWay,
            car = RacerCar.entries.firstOrNull { it.name == map[CAR] } ?: RacerCar.Coupe,
            controls = RacerControls.entries.firstOrNull { it.name == map[CONTROLS] } ?: RacerControls.Touch,
            tiltSpeed = TiltSpeed.entries.firstOrNull { it.name == map[TILT_SPEED] } ?: TiltSpeed.Medium,
            view = RacerView.entries.firstOrNull { it.name == map[VIEW] } ?: RacerView.Cockpit,
            graphics = RacerGraphics.entries.firstOrNull { it.name == map[GRAPHICS] } ?: RacerGraphics.HD,
        )
    }
}
