package com.akagames.app.games.racer

import com.akagames.app.theme.Inter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.games.skypatrol.TiltSteering
import com.akagames.app.games.skypatrol.rememberHasTiltSensor
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import java.util.Locale

object HighwayDashGame {
    const val ID = "racer"

    val rules = listOf(
        "Press Start and your car speeds off down the highway by itself. Drag left or right anywhere on the road to change lanes.",
        "Weave through the traffic. Touching any vehicle ends the run.",
        "You score all the time you drive, and more the faster you go. Hold BRAKE to slow down when the road gets tight.",
        "Pass a vehicle very closely for a close-pass bonus. Several close passes in a row build a combo worth up to five times as much.",
        "Your top speed keeps rising, and the traffic gets busier the further you drive. From the second kilometre drivers change lane, blinking first.",
        "On the TWO-WAY road the left lanes are oncoming traffic: driving there and passing oncoming cars scores double.",
        "Tap the gear for settings: one-way or two-way road (each keeps its own best), your car, touch or tilt steering, sound and vibration.",
    )

    /** One-way keeps the plain key; two-way has its own best. */
    fun recordId(mode: RoadMode) = if (mode == RoadMode.OneWay) ID else "${ID}_twoway"

    /** "Best: One-way 1,200 · Two-way 800" once a two-way best exists; otherwise the plain best line. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val two = bests[recordId(RoadMode.TwoWay)] ?: return null
        val one = bests[recordId(RoadMode.OneWay)]
        return "Best: " + listOfNotNull(one?.let { "One-way $it" }, "Two-way $two").joinToString(" · ")
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { RacerViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game
        val best by rememberBest(recordId(game.mode))
        val bestShown = maxOf(best ?: 0, if (game.isOver) game.score else 0)

        val prefs by rememberGamePrefs(ID)
        val settings = RacerSettings.from(prefs ?: emptyMap())
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        var showSettings by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(prefs != null, settings.mode) { if (prefs != null) vm.configure(settings.mode) }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }
        val tiltAvailable = rememberHasTiltSensor()
        val tilt = settings.controls == RacerControls.Tilt && tiltAvailable
        TiltSteering(active = tilt && game.status == RacerStatus.Running && !showSettings, speed = settings.tiltSpeed) { dx, _ -> vm.steer(dx) }
        RacerSoundEffects(game, sound, haptics)

        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        val running = game.status == RacerStatus.Running || game.status == RacerStatus.Paused

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = running,
            result = if (game.isOver && game.crashAge >= 0.8f) {
                RoundResult(
                    ResultKind.Loss,
                    if (ui.newBest) "Crashed — new best!" else "Crashed",
                    "You scored ${game.score} in ${formatKm(game.kilometres)} on the ${if (game.mode == RoadMode.TwoWay) "two-way" else "one-way"} road, with ${plural(game.closePasses, "close pass", "close passes")}.",
                )
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            onInterrupt = vm::pause,
            hint = when (game.status) {
                RacerStatus.Ready -> if (tilt) "Hold the phone comfortably, press Start, then tilt to steer." else "Press Start, then drag left and right to steer."
                RacerStatus.Paused -> "Paused — press Resume when you're ready."
                else -> null
            },
            stats = {
                StatChip("Score", game.score.toString(), accent)
                StatChip("Speed", "${game.speed.toInt()} km/h", accent)
                StatChip("Distance", formatKm(game.kilometres), accent)
                StatChip("Best", bestShown.toString(), MaterialTheme.colorScheme.secondary)
            },
            actions = { controls ->
                IconButton(onClick = { vm.pause(); showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "Game settings") }
                SideEffect { controlsRef = controls }
            },
            controls = { Pedals(game.status, accent, vm::start, vm::pause, vm::brake) },
        ) { _ ->
            Road(game, settings.car, onSteer = vm::steer)
        }
        val controls = controlsRef
        if (showSettings && controls != null) {
            RacerSettingsDialog(
                settings = settings,
                accent = accent,
                tiltAvailable = tiltAvailable,
                roundActive = running,
                haptics = LocalAppSettings.current.haptics,
                onSave = ::save,
                onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                onPreview = { volume -> sound.preview(Sfx.CloseCall, volume) },
                onHelp = { showSettings = false; controls.showHelp() },
                onNewGame = { showSettings = false; controls.requestRestart() },
                onDismiss = { showSettings = false },
            )
        }
    }
}

internal fun formatKm(km: Float) = String.format(Locale.US, "%.1f km", km)
private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** The sounds for what happened between two frames. A new round (time went back) is silent. */
internal fun racerSounds(before: RacerState, after: RacerState): List<Sfx> = buildList {
    if (after.time < before.time) return@buildList
    if (before.status == RacerStatus.Ready && after.status == RacerStatus.Running) add(Sfx.Wave)
    if (after.closePasses > before.closePasses) add(Sfx.CloseCall)
    if (after.milestones > before.milestones) add(Sfx.PowerUp)
    if (after.isOver && !before.isOver) add(Sfx.Crash)
}

@Composable
private fun RacerSoundEffects(game: RacerState, sound: GameSound, haptics: GameHaptics) {
    val last = remember { arrayOfNulls<RacerState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = game
        if (before != null && before !== game) {
            racerSounds(before, game).forEach(sound::play)
            if (game.isOver && !before.isOver) haptics.tick()
        }
    }
}

@Composable
private fun Road(game: RacerState, car: RacerCar, onSteer: (Float) -> Unit) {
    val measurer = rememberTextMeasurer()
    val description = "Highway Dash. Score ${game.score}, ${game.speed.toInt()} kilometres an hour, ${formatKm(game.kilometres)}, " +
        "lane ${RacerRules.laneOf(game.playerX) + 1} of ${RacerRules.LANES}, ${game.vehicles.size} vehicles nearby." + when (game.status) {
            RacerStatus.Ready -> " Press Start to begin."
            RacerStatus.Paused -> " Paused."
            RacerStatus.Crashed -> " Crashed."
            else -> ""
        }
    val steer by rememberUpdatedState(onSteer)
    Box(
        Modifier
            .aspectRatio(RacerRules.WIDTH / game.height, matchHeightConstraintsFirst = true)
            .clip(MaterialTheme.shapes.medium)
            .testTag("racer_road")
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    steer(amount.x / (size.width / RacerRules.WIDTH))
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val k = size.width / RacerRules.WIDTH
            drawRoad(game, k)
            game.vehicles.forEach { drawVehicle(it, k, game.time) }
            val spin = if (game.isOver) (game.crashAge * 220f).coerceAtMost(160f) else 0f
            drawPlayerCar(car, game.playerX, game.playerY, k, braking = game.braking, spin = spin)
            if (game.isOver) drawCrash(game.playerX, game.playerY, game.crashAge, k)
            for (p in game.popups) {
                val alpha = (1f - p.age / 1.1f).coerceIn(0f, 1f)
                val text = measurer.measure("+${p.points}", TextStyle(fontFamily = Inter, color = Color(0xFFFDE047).copy(alpha = alpha), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold))
                translate(p.x * k - text.size.width / 2, p.y * k - text.size.height / 2) { drawText(text) }
            }
            if (game.combo >= 2 && game.status == RacerStatus.Running) {
                val text = measurer.measure("CLOSE PASS ×${game.combo.coerceAtMost(5)}", TextStyle(fontFamily = Inter, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(size.width / 2 - text.size.width / 2 - 8f, 10f), androidx.compose.ui.geometry.Size(text.size.width + 16f, text.size.height + 6f), androidx.compose.ui.geometry.CornerRadius(12f))
                translate(size.width / 2 - text.size.width / 2, 13f) { drawText(text) }
            }
            if (game.inOncoming && game.status == RacerStatus.Running) {
                val text = measurer.measure("ONCOMING ×2", TextStyle(fontFamily = Inter, color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold))
                translate(8f, size.height - text.size.height - 8f) { drawText(text) }
            }
        }
        // A speedometer in the corner.
        Text(
            "${game.speed.toInt()}",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 22.dp),
        )
        Text("KM/H", color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 10.dp))
        if (game.status == RacerStatus.Ready) {
            Text(
                RoadScene.at(0f).title.uppercase() + " · " + game.mode.label,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** Start/Pause, and a BRAKE pedal that works while it is held down. */
@Composable
private fun Pedals(status: RacerStatus, accent: Color, onStart: () -> Unit, onPause: () -> Unit, onBrake: (Boolean) -> Unit) {
    val running = status == RacerStatus.Running
    val brake by rememberUpdatedState(onBrake)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = if (running) onPause else onStart,
            enabled = status != RacerStatus.Crashed,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 140.dp).testTag("racer_primary"),
        ) {
            Icon(if (running) AkaIcons.Pause else Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(when (status) { RacerStatus.Running -> "Pause"; RacerStatus.Paused -> "Resume"; else -> "Start" })
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (running) Color(0xFFB91C1C) else MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = Color.White,
            modifier = Modifier
                .heightIn(min = 52.dp)
                .widthIn(min = 110.dp)
                .testTag("racer_brake")
                .semantics { contentDescription = "Brake, hold to slow down" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        brake(true)
                        waitForUpOrCancellation()
                        brake(false)
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text("BRAKE", fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            }
        }
    }
}

@Composable
private fun RacerSettingsDialog(
    settings: RacerSettings,
    accent: Color,
    roundActive: Boolean,
    haptics: Boolean,
    tiltAvailable: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onHelp: () -> Unit,
    onNewGame: () -> Unit,
    onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    GameSettingsDialog(onDismiss = onDismiss) {
        SettingChoiceRow(
            "Road",
            RoadMode.entries.map { it.label },
            settings.mode.ordinal,
            { onSave(RacerSettings.MODE, RoadMode.entries[it].name) },
            note = if (roundActive) "Applies from your next drive" else "Two-way: the left lanes are oncoming, for double points. Each road keeps its own best",
        )
        CarChoice(settings.car) { onSave(RacerSettings.CAR, it.name) }
        SettingChoiceRow(
            "Steering",
            RacerControls.entries.map { it.label },
            settings.controls.ordinal,
            { onSave(RacerSettings.CONTROLS, RacerControls.entries[it].name) },
            note = when {
                !tiltAvailable -> "This phone has no motion sensor, so tilt can't be used"
                settings.controls == RacerControls.Tilt -> "Tilt the phone left and right to steer. Dragging still works."
                else -> "Drag left and right on the road to steer, or switch to TILT"
            },
        )
        if (settings.controls == RacerControls.Tilt && tiltAvailable) {
            SettingChoiceRow(
                "Tilt speed",
                TiltSpeed.entries.map { it.label },
                settings.tiltSpeed.ordinal,
                { onSave(RacerSettings.TILT_SPEED, TiltSpeed.entries[it].name) },
            )
        }
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); onPreview(volume) },
            haptics = haptics,
            onHaptics = onHaptics,
        )
        SettingSection("How to play")
        SettingLinkRow("Rules", onHelp)
        SettingLinkRow("New game", onNewGame)
    }
}

/** The three cars side by side, drawn as they look on the road. */
@Composable
private fun CarChoice(selected: RacerCar, onSelect: (RacerCar) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Car", fontSize = 18.sp, color = Color.White.copy(alpha = 0.92f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RacerCar.entries.forEach { car ->
                val on = car == selected
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF3A3F47),
                    border = BorderStroke(if (on) 3.dp else 1.dp, if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(car) }
                        .testTag("racer_car_${car.name}"),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(width = 40.dp, height = 60.dp)) {
                            val k = size.height / 22f
                            drawPlayerCar(car, size.width / 2 / k, 11f, k)
                        }
                        Text(car.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}
