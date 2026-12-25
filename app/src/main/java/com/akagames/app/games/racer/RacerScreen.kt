package com.akagames.app.games.racer

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.systemGestureExclusion
import com.akagames.app.sound.HornDuck
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.akagames.app.games.hd.Pictures3D
import com.akagames.app.games.tilt.PhoneTilt
import com.akagames.app.sound.SilenceOnPause
import com.akagames.app.theme.hudPanel
import com.akagames.app.theme.darkLook
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import com.akagames.app.games.hd.Filament3D
import com.akagames.app.games.racer.hd.RacerRoad3D
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.collectAsState
import com.akagames.app.games.racer.city.CityViewModel
import com.akagames.app.GameRegistry
import com.akagames.app.games.skypatrol.TiltSpeed
import com.akagames.app.games.skypatrol.rememberHasTiltSensor
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.Inter
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.NumberStyle
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.ImmersiveMode
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.holdToPress
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import java.util.Locale

object HighwayDashGame {
    const val ID = "racer"

    /** How to play City Missions, shown while driving one. */
    val cityRules = listOf(
        "Each mission has a goal: stop in the green circle, drive through the gates in order, or park in the yellow bay. Follow the arrow at the top and the small map.",
        "Turn the steering wheel with your finger; it straightens up when you let go. Hold GAS to drive and BRAKE to slow down. Tap the lever to switch between D (drive) and R (reverse).",
        "Beat the clock. A light touch only bumps; harder knocks cost damage, and at 100% the car is wrecked. The engine uses fuel, more when you press hard, and an empty tank ends the drive.",
        "Some missions have extra rules: stop at red lights, keep to the right-hand lane, or keep under the speed limit. Breaking one fails the mission.",
        "Stars: one for finishing, one for time to spare (or fuel to spare on fuel missions), and one for a clean drive with no knocks and no red lights.",
        "Coins pay for new cars and upgrades in the garage. Replays pay half. Finishing a mission opens the next one.",
        "The camera button switches between the chase view and the cockpit. The gear has more settings: steering by wheel, buttons or tilt, speed units, the map, and sound.",
    )

    val rules = listOf(
        "Highway Dash has three parts. CITY MISSIONS: drive round town to reach places in time, park, save fuel and keep to the rules. HIGHWAY RUN: the endless highway race. GARAGE: buy cars and upgrade them with the coins you win in town.",
        "In town, turn the wheel with your finger, hold GAS and BRAKE, and tap the lever for reverse. Missions open one after another; each gives up to three stars.",
        "On the highway: press Start and drive. The game turns your phone sideways: steer with the arrows on the left (or drag on the road), and use the pedals on the right.",
        "The car speeds up by itself. Hold GAS to go even faster for more points, and hold BRAKE to slow right down when the road gets tight.",
        "Weave through the traffic. You have three lives (the hearts under the score): each knock costs one and slows you down, then the car flashes for a moment while nothing can hit it. Lose the third and the run is over.",
        "You score all the time you drive, and more the faster you go. Pass a vehicle very closely for a close-pass bonus; several in a row build a combo worth up to five times as much.",
        "Your top speed keeps rising, and the traffic gets busier the further you drive. From the second kilometre drivers change lane, blinking first.",
        "On the TWO-WAY road the left lanes are oncoming traffic: driving there and passing oncoming cars scores double.",
        "Tap the camera button to drive from the cockpit or from behind the car. The gear has more settings: road, car, steering by tilt, sound and vibration.",
    )

    /** One-way keeps the plain key; two-way has its own best. */
    fun recordId(mode: RoadMode) = if (mode == RoadMode.OneWay) ID else "${ID}_twoway"

    /** "Best: One-way 1,200 · Two-way 800" once a two-way best exists; otherwise the plain best line. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val two = bests[recordId(RoadMode.TwoWay)] ?: return null
        val one = bests[recordId(RoadMode.OneWay)]
        return "Best: " + listOfNotNull(one?.let { "One-way $it" }, "Two-way $two").joinToString(" · ")
    }

    /** Highway Dash opens on its hub: city missions, the highway run, and the garage. */
    @Composable
    fun Screen(onExit: () -> Unit) {
        LandscapeWhileShown()
        ImmersiveMode(true)
        var page by rememberSaveable { mutableStateOf(RacerPage.Hub) }
        val city = gameViewModel { CityViewModel(it.gamePrefs, ID, it.random) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val lifeState by lifecycle.currentStateFlow.collectAsState()
        val loopOn = page != RacerPage.Highway && lifeState.isAtLeast(Lifecycle.State.RESUMED)
        LaunchedEffect(loopOn) { city.setActive(loopOn) }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { city.pause() }
        if (page == RacerPage.Highway) {
            HighwayRun(onExit = { page = RacerPage.Hub })
        } else {
            CityPages(city, page, onPage = { page = it }, onExit = onExit)
        }
    }

    /** The endless highway: the original game. [onExit] goes back to the hub. */
    @Composable
    internal fun HighwayRun(onExit: () -> Unit) {
        val vm = gameViewModel { RacerViewModel(it.records, it.random) }
        // Changes every frame: only the road, the dials and the sounds may read it.
        val live = vm.state.collectAsStateWithLifecycle()
        val game by remember(live) { derivedStateOf { live.value.game.stand() } }
        val newBest by remember(live) { derivedStateOf { live.value.newBest } }
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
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
        PhoneTilt(active = tilt && game.status == RacerStatus.Running && !showSettings, speed = settings.tiltSpeed, onSteer = vm::steering)
        RacerSoundEffects(live, sound, haptics)
        EngineSound(live, sound, settings.car)

        // Leaving ends the run: left alone it would drive on unseen, or be waiting here the next time.
        val leave = { vm.restart(); onExit() }
        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        val running = game.status == RacerStatus.Running || game.status == RacerStatus.Paused

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = running,
            result = null,
            onRestart = vm::restart,
            onExit = leave,
            onInterrupt = vm::pause,
            fullBleed = true,
            edgeToEdge = true,
            topBar = { controls -> SideEffect { controlsRef = controls } },
        ) { _ ->
            val controls = controlsRef
            // The horn button sounds this car's own horn.
            CompositionLocalProvider(LocalHorn provides rememberHorn(sound, { settings.car.horn() }) { vm.honk() }) {
                Stage(
                    game = game,
                    state = live,
                    live = { vm.state.value.drawn },
                    settings = settings,
                    settled = prefs != null,
                    accent = accent,
                    best = bestShown,
                    newBest = newBest,
                    tilt = tilt,
                    onSteer = vm::steer,
                    onSteering = vm::steering,
                    onGas = vm::gas,
                    onBrake = vm::brake,
                    onStart = vm::start,
                    onPause = vm::pause,
                    onRestart = vm::restart,
                    onBack = { controls?.requestLeave?.invoke() },
                    onAskRestart = { controls?.requestRestart?.invoke() },
                    onHelp = { controls?.showHelp?.invoke() },
                    onSettings = { vm.pause(); showSettings = true },
                    onCamera = { save(RacerSettings.VIEW, (if (settings.view == RacerView.Cockpit) RacerView.Chase else RacerView.Cockpit).name) },
                    onExit = leave,
                )
            }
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
    else if (after.lives < before.lives) add(Sfx.PlayerHit)
}

@Composable
private fun RacerSoundEffects(live: State<RacerUiState>, sound: GameSound, haptics: GameHaptics) {
    val game = live.value.game
    val last = remember { arrayOfNulls<RacerState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = game
        if (before != null && before !== game) {
            racerSounds(before, game).forEach(sound::play)
            if ((game.isOver && !before.isOver) || game.lives < before.lives) haptics.tick()
        }
    }
}

/**
 * The engine while you drive: your car's own engine, made live and changing gear as you speed up
 * (the car drives itself up to speed, so it is always on the throttle unless you brake). Where
 * live sound can't play, a loop whose pitch follows the revs.
 */
@Composable
private fun EngineSound(state: State<RacerUiState>, sound: GameSound, car: RacerCar) {
    val stand by remember(state) { derivedStateOf { state.value.game.stand() } }
    val live = liveCarEngine(
        car.engine(),
        topKmh = RacerRules.BOOST_MAX,
        running = stand.status == RacerStatus.Running,
        idling = stand.status == RacerStatus.Ready,
        sound = sound,
    ) { state.value.game.let { Pedals(it.speed, throttle = !it.braking, brake = it.braking) } }
    if (live) return
    val game = state.value.game
    val stream = remember { intArrayOf(0) }
    SilenceOnPause {
        sound.stopLoop(stream[0])
        stream[0] = 0
    }
    val running = game.status == RacerStatus.Running
    SideEffect {
        if (running) {
            val rate = engineRate(game.speed, game.gas)
            val level = (if (game.gas) 0.9f else 0.55f) * HornDuck.carEngine()
            if (stream[0] == 0) stream[0] = sound.loop(Sfx.Engine, level, rate)
            else sound.adjustLoop(stream[0], Sfx.Engine, level, rate)
        } else if (stream[0] != 0) {
            sound.stopLoop(stream[0])
            stream[0] = 0
        }
    }
    DisposableEffect(sound) {
        onDispose {
            sound.stopLoop(stream[0])
            stream[0] = 0
        }
    }
}

/** Playback rate of the engine loop: from a low hum up to nearly twice as fast at the top of each gear. */
internal fun engineRate(speed: Float, gas: Boolean) = 0.6f + RacerRules.revs(speed, gas) * 1.35f

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Turns the phone sideways while the game is open, and back upright when you leave. */
@Composable
internal fun LandscapeWhileShown() {
    val activity = LocalContext.current.activity()
    DisposableEffect(activity) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = before ?: ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
    }
}

/** Smooths the chase camera between frames. Not state: it changes while drawing. */
private class CameraFollow { var lat = Float.NaN }

@Composable
private fun Stage(
    /** How the run stands: see [RacerState.stand]. */
    game: RacerState,
    /** The run at this frame. Read only while drawing and by the dials. */
    state: State<RacerUiState>,
    /** What to draw: the run a little way back towards the step before (see [RacerRules.between]), read when the 3D view draws a frame, without waiting for the screen to be redrawn. */
    live: () -> RacerState,
    settings: RacerSettings,
    /** The settings have been read: before that, the 3D view would be built for the wrong car. */
    settled: Boolean,
    accent: Color,
    best: Int,
    newBest: Boolean,
    tilt: Boolean,
    onSteer: (Float) -> Unit,
    onSteering: (Float) -> Unit,
    onGas: (Boolean) -> Unit,
    onBrake: (Boolean) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    onAskRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
    onExit: () -> Unit,
) {
    val steer by rememberUpdatedState(onSteer)
    val follow = remember { CameraFollow() }
    // 3D unless it is turned off, cannot start here, or has failed during this drive.
    var hdFailed by remember { mutableStateOf(false) }
    val hd = settings.graphics == RacerGraphics.HD && Filament3D.available(LocalContext.current) && !hdFailed
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val roadModifier = Modifier
            .fillMaxSize()
            .testTag("racer_road")
            .semantics { contentDescription = describe(state.value.game, settings.view) }
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    steer(amount.x / (size.width / RacerRules.WIDTH))
                }
            }
        if (!settled) Box(roadModifier) else if (hd) RacerRoad3D({ state.value.drawn }, live, settings.view, settings.car, onFailed = { hdFailed = true }, modifier = roadModifier) else Canvas(roadModifier) {
            // Read here, while drawing: a new frame draws the road again and nothing else.
            val drawn = state.value.drawn
            val playerLat = (drawn.playerX - RacerRules.CENTER_LINE) * LAT
            if (follow.lat.isNaN() || drawn.status == RacerStatus.Ready) follow.lat = playerLat
            follow.lat += (playerLat * 0.85f - follow.lat) * 0.12f
            val frame = buildFrame(drawn, settings.view, settings.car, size.width, size.height, follow.lat)
            val crash = if (drawn.isOver) (1f - drawn.crashAge / 1.2f).coerceAtLeast(0f) else (0.5f - drawn.hitAge).coerceAtLeast(0f)
            val buzz = if (drawn.status == RacerStatus.Running && settings.view == RacerView.Cockpit) drawn.speed / RacerRules.MAX_SPEED * 1.4f else 0f
            val sx = (crash * 18f + buzz) * kotlin.math.sin(drawn.time * 47f + drawn.crashAge * 61f)
            val sy = (crash * 14f + buzz) * kotlin.math.cos(drawn.time * 53f + drawn.crashAge * 57f)
            translate(sx, sy) {
                drawWorld(frame)
                if (settings.view == RacerView.Cockpit) drawCockpit(frame)
            }
            if (drawn.isOver) drawCrashEffects(frame) else drawKnock(drawn)
        }

        // The road fills the screen to its very edges; the buttons keep clear of the bars and the camera cutout.
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
                Hud(state, settings.view, accent, best, onBack, onPause, onAskRestart, onHelp, onSettings, onCamera)
            }

            if (game.status == RacerStatus.Running || game.status == RacerStatus.Paused) {
                SteerArrows(onSteering, Modifier.align(Alignment.BottomStart).clearOfHomeSwipe().padding(start = 14.dp, bottom = 12.dp))
                HornButton(Modifier.align(Alignment.BottomStart).clearOfHomeSwipe().padding(start = 16.dp, bottom = 92.dp))
                PedalPair(game, onGas, onBrake, Modifier.align(Alignment.BottomEnd).clearOfHomeSwipe().padding(end = 6.dp, bottom = 2.dp))
            } else if (game.status == RacerStatus.Ready) {
                // The pedals are shown, but the round starts with Start.
                PedalPair(game, onGas, onBrake, Modifier.align(Alignment.BottomEnd).clearOfHomeSwipe().padding(end = 6.dp, bottom = 2.dp))
            }

            when (game.status) {
                RacerStatus.Ready, RacerStatus.Paused -> StartPanel(game, tilt, accent, onStart, Modifier.align(Alignment.Center))
                RacerStatus.Crashed -> if (game.crashAge >= RacerState.CRASH_PANEL) CrashPanel(game, newBest, accent, onRestart, onExit, Modifier.align(Alignment.Center))
                else -> Unit
            }
        }
    }
}

/** The road in words, for a screen reader. */
private fun describe(game: RacerState, view: RacerView): String =
    "Highway Dash. Score ${game.score}, ${game.speed.toInt()} kilometres an hour, ${formatKm(game.kilometres)}, " +
        "lane ${RacerRules.laneOf(game.playerX) + 1} of ${RacerRules.LANES}, ${game.vehicles.size} vehicles ahead, " +
        "${plural(game.lives.coerceAtLeast(0), "life", "lives")} left, " +
        "${view.label.lowercase()} view." + when (game.status) {
            RacerStatus.Ready -> " Press Start to begin."
            RacerStatus.Paused -> " Paused."
            RacerStatus.Crashed -> " Crashed."
            else -> ""
        }

internal val Glass = Color(0xB3101620)
internal val GlassEdge = Color.White.copy(alpha = 0.14f)

@Composable
internal fun GlassIcon(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val look = darkLook()
    val accent = look.colors.primary
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { contentDescription = description }) {
        Box(
            Modifier.size(40.dp).hudPanel(look, CircleShape, Glass, GlassEdge, accent).clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun BoxScope.Hud(
    state: State<RacerUiState>,
    view: RacerView,
    accent: Color,
    best: Int,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onRestart: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onCamera: () -> Unit,
) {
    val game by remember(state) { derivedStateOf { state.value.game.dials() } }
    val look = darkLook()
    // Left: back, pause, restart, help, and the score under them.
    Column(Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIcon("Back to menu", onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            if (game.status == RacerStatus.Running) {
                Surface(
                    onClick = onPause,
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .heightIn(min = 40.dp)
                        .hudPanel(look, RoundedCornerShape(8.dp), Glass, GlassEdge, accent)
                        .testTag("racer_primary"),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(AkaIcons.Pause, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pause", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            GlassIcon("Restart", onRestart) { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            GlassIcon("How to play", onHelp) { Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        Row(
            Modifier.padding(start = 6.dp, top = 4.dp).hudPanel(look, RoundedCornerShape(8.dp), Glass, GlassEdge, accent).clip(RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudValue("SCORE", game.score.toString(), Color.White)
            HudValue("DIST", formatKm(game.kilometres), Color.White)
            HudValue("BEST", best.toString(), GamePanelColors.Gold)
        }
        Lives(game, Modifier.padding(start = 6.dp, top = 4.dp).hudPanel(look, RoundedCornerShape(8.dp), Glass, GlassEdge, accent).clip(RoundedCornerShape(8.dp)))
    }

    // Middle: close-pass combos and the oncoming bonus, up between the buttons, never over the road ahead.
    Column(Modifier.align(Alignment.TopCenter).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val popup = game.popups.lastOrNull()
        if (game.combo >= 2 && game.status == RacerStatus.Running) {
            Text(
                "CLOSE PASS ×${game.combo.coerceAtMost(5)}" + (popup?.let { "  +${it.points}" } ?: ""),
                color = Color(0xFFFDE047), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(Glass).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        } else if (popup != null) {
            Text(
                "+${popup.points}", color = Color(0xFFFDE047).copy(alpha = (1f - popup.age / 1.1f).coerceIn(0f, 1f)),
                fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (game.status == RacerStatus.Running && game.hitAge < 1.4f) {
            val left = game.lives
            Text(
                if (left == 1) "KNOCK! LAST LIFE" else "KNOCK! $left LIVES LEFT",
                color = Color(0xFFFF6B6B), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(8.dp)).background(Glass).padding(horizontal = 9.dp, vertical = 2.dp)
                    .testTag("racer_knock"),
            )
        }
        if (game.inOncoming && game.status == RacerStatus.Running) {
            Text("ONCOMING ×2", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        }
    }

    // Right: the speed, big, then camera and settings.
    Row(Modifier.align(Alignment.TopEnd).padding(end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.hudPanel(look, RoundedCornerShape(8.dp), Glass, GlassEdge, accent).clip(RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                game.speed.toInt().toString(),
                style = NumberStyle.copy(fontFamily = Inter, fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, color = Color.White),
            )
            Text("KM/H", color = accent.copy(alpha = 0.95f), fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
        GlassIcon(if (view == RacerView.Cockpit) "Switch to chase camera" else "Switch to cockpit camera", onCamera) {
            Canvas(Modifier.size(20.dp)) {
                val w = size.width
                drawRoundRect(Color.White, Offset(0f, w * 0.28f), Size(w * 0.7f, w * 0.5f), CornerRadius(w * 0.1f))
                drawPath(Path().apply { moveTo(w * 0.72f, w * 0.53f); lineTo(w, w * 0.3f); lineTo(w, w * 0.76f); close() }, Color.White)
            }
        }
        GlassIcon("Game settings", onSettings) { Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
    }
}

/** The lives left, as hearts: full for each one left, hollow for each lost. The newest loss pulses. */
@Composable
private fun Lives(game: RacerState, modifier: Modifier) {
    val left = game.lives.coerceAtLeast(0)
    Row(
        modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("racer_lives")
            .semantics { contentDescription = "Lives: $left of ${RacerRules.LIVES}" },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (k in 0 until RacerRules.LIVES) {
            val full = k < left
            val justLost = k == left && game.hitAge < 0.8f && !game.isOver
            val size = if (justLost) (16f + 8f * (1f - game.hitAge / 0.8f)).dp else 16.dp
            Icon(
                if (full) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                tint = if (full) Color(0xFFFF4D5E) else Color.White.copy(alpha = if (justLost) 0.9f else 0.45f),
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
internal fun HudValue(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Text(value, style = NumberStyle.copy(fontFamily = Inter, fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = color))
    }
}

/** The steering arrows held down now: with one let go, the other still steers. */
internal class HeldArrows {
    private var left = false
    private var right = false

    /** The arrow on side [dir] is pressed or let go; returns where to steer, -1 left to 1 right. */
    fun press(dir: Float, on: Boolean): Float {
        if (dir < 0f) left = on else right = on
        return (if (right) 1f else 0f) - (if (left) 1f else 0f)
    }
}

/** Two round buttons on the left: hold one to steer that way. */
@Composable
private fun SteerArrows(onSteering: (Float) -> Unit, modifier: Modifier) {
    val steering by rememberUpdatedState(onSteering)
    val arrows = remember { HeldArrows() }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (dir in listOf(-1f, 1f)) {
            var down by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(76.dp)
                    .systemGestureExclusion()
                    .clip(CircleShape)
                    .background(if (down) Color(0xCC2B3445) else Color(0x80101620))
                    .border(2.dp, Color.White.copy(alpha = if (down) 0.5f else 0.22f), CircleShape)
                    .testTag(if (dir < 0) "racer_left" else "racer_right")
                    .semantics { contentDescription = if (dir < 0) "Steer left, hold" else "Steer right, hold"; role = Role.Button }
                    .pointerInput(dir) {
                        holdToPress { held ->
                            down = held
                            steering(arrows.press(dir, held))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(30.dp)) {
                    val w = size.width
                    val p = Path().apply {
                        if (dir < 0) { moveTo(w * 0.15f, w * 0.5f); lineTo(w * 0.8f, w * 0.08f); lineTo(w * 0.8f, w * 0.92f) }
                        else { moveTo(w * 0.85f, w * 0.5f); lineTo(w * 0.2f, w * 0.08f); lineTo(w * 0.2f, w * 0.92f) }
                        close()
                    }
                    drawPath(p, Color.White.copy(alpha = 0.92f))
                }
            }
        }
    }
}

/** The brake and gas pedals, each working while held down. */
@Composable
private fun PedalPair(game: RacerState, onGas: (Boolean) -> Unit, onBrake: (Boolean) -> Unit, modifier: Modifier) {
    // Their touch areas meet in the middle, so a thumb between them still finds one.
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Pedal("BRAKE", "racer_brake", "Brake, hold to slow down", 92, 78, game.braking, Color(0xFFE5484D), onBrake)
        Pedal("GAS", "racer_gas", "Gas, hold to speed up", 84, 116, game.gas, Color(0xFF34D399), onGas)
    }
}

@Composable
internal fun Pedal(label: String, tag: String, description: String, w: Int, h: Int, on: Boolean, glow: Color, onPress: (Boolean) -> Unit) {
    val press by rememberUpdatedState(onPress)
    // The pedal answers a touch [PEDAL_REACH] beyond its drawn edge all round, so a thumb that lands
    // a little off still works, and Android is told not to read a touch on it as its swipe-back
    // gesture (which otherwise holds the first touch near the screen's edge until it's sure).
    Box(
        Modifier
            .size(w.dp + PEDAL_REACH * 2, h.dp + PEDAL_REACH * 2)
            .systemGestureExclusion()
            .testTag(tag)
            .semantics { contentDescription = description; role = Role.Button }
            .pointerInput(Unit) { holdToPress { press(it) } },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(w.dp, h.dp), contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.matchParentSize()) {
                val inset = if (on) 3f else 0f
                val r = CornerRadius(size.width * 0.18f)
                drawRoundRect(Color(0x99000000), Offset(0f, 4f), Size(size.width, size.height - 4f), r)
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color(0xFF6B717C), Color(0xFF2F333A))),
                    Offset(inset, inset), Size(size.width - inset * 2, size.height - 6f - inset * 2), r,
                )
                // Rubber ridges.
                val rows = (size.height / 14f).toInt().coerceAtLeast(3)
                for (i in 1 until rows - 1) {
                    val y = inset + (size.height - 6f) * i / rows
                    drawRoundRect(Color(0xFF1B1E23), Offset(size.width * 0.16f, y), Size(size.width * 0.68f, 5f), CornerRadius(2.5f))
                }
                drawRoundRect(if (on) glow else Color.White.copy(alpha = 0.18f), Offset(inset, inset), Size(size.width - inset * 2, size.height - 6f - inset * 2), r, style = androidx.compose.ui.graphics.drawscope.Stroke(if (on) 5f else 2f))
            }
            Text(
                label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun StartPanel(game: RacerState, tilt: Boolean, accent: Color, onStart: () -> Unit, modifier: Modifier) {
    val look = darkLook()
    Column(
        modifier
            .widthIn(max = 360.dp)
            .hudPanel(look, RoundedCornerShape(8.dp), Color(0xD90E141E), GlassEdge, accent)
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val paused = game.status == RacerStatus.Paused
        if (!paused) Text("Highway Dash", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 2.dp))
        Text(
            if (paused) "PAUSED" else RoadScene.at(game.kilometres).title.uppercase() + " · " + game.mode.label,
            color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        )
        Text(
            if (paused) "Take a breath." else if (tilt) "Tilt the phone like a wheel to steer." else "Steer with the arrows, drive with the pedals.",
            color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        Button(
            onClick = onStart,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 170.dp).testTag("racer_primary"),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(if (paused) "Resume" else "Start", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CrashPanel(game: RacerState, newBest: Boolean, accent: Color, onRestart: () -> Unit, onExit: () -> Unit, modifier: Modifier) {
    val look = darkLook()
    Column(
        modifier
            .widthIn(max = 420.dp)
            .padding(16.dp)
            .hudPanel(look, RoundedCornerShape(8.dp), Color(0xE60E141E), GlassEdge, accent)
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (newBest) "Crashed — new best!" else "Crashed",
            color = if (newBest) GamePanelColors.Gold else Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
        )
        Text(
            "You scored ${game.score} in ${formatKm(game.kilometres)} on the ${if (game.mode == RoadMode.TwoWay) "two-way" else "one-way"} road, with ${plural(game.closePasses, "close pass", "close passes")}.",
            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onExit, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)), modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Menu", color = Color.White)
            }
            Button(
                onClick = onRestart,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Play again", fontWeight = FontWeight.Bold) }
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
            "Camera",
            RacerView.entries.map { it.label },
            settings.view.ordinal,
            { onSave(RacerSettings.VIEW, RacerView.entries[it].name) },
            note = if (settings.view == RacerView.Cockpit) "From the driver's seat" else "From just behind your car",
        )
        SettingChoiceRow(
            "Road",
            RoadMode.entries.map { it.label },
            settings.mode.ordinal,
            { onSave(RacerSettings.MODE, RoadMode.entries[it].name) },
            note = if (roundActive) "Applies from your next drive" else "Two-way: the left lanes are oncoming, for double points. Each road keeps its own best",
        )
        CarChoice(settings.car) { onSave(RacerSettings.CAR, it.name) }
        if (Filament3D.available(LocalContext.current)) {
            SettingChoiceRow(
                "Graphics",
                RacerGraphics.entries.map { it.label },
                settings.graphics.ordinal,
                { onSave(RacerSettings.GRAPHICS, RacerGraphics.entries[it].name) },
                note = Filament3D.graphicsNote(settings.graphics == RacerGraphics.HD),
            )
        }
        SettingChoiceRow(
            "Steering",
            RacerControls.entries.map { it.label },
            settings.controls.ordinal,
            { onSave(RacerSettings.CONTROLS, RacerControls.entries[it].name) },
            note = when {
                !tiltAvailable -> "This phone has no motion sensor, so tilt can't be used"
                settings.controls == RacerControls.Tilt -> "Turn the phone like a steering wheel. The arrows still work."
                else -> "Hold the arrows to steer, or drag on the road. Or switch to TILT"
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

/** The three cars side by side, seen from behind. */
@Composable
private fun CarChoice(selected: RacerCar, onSelect: (RacerCar) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Car", fontSize = 18.sp, color = Color.White.copy(alpha = 0.92f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RacerCar.entries.forEach { car ->
                val on = car == selected
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF3A3F47),
                    border = BorderStroke(if (on) 3.dp else 1.dp, if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(car) }
                        .testTag("racer_car_${car.name}"),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(Pictures3D.of(car)), contentDescription = null, modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp))
                        Text(car.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) GamePanelColors.Gold else Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}

/** How far beyond its drawn edge a pedal answers a touch. */
internal val PEDAL_REACH = 8.dp

/**
 * Keeps a control above the strip at the bottom of the screen where Android watches for its swipe
 * home: a touch that starts there can be held back while the phone decides if it is a swipe.
 */
@Composable
internal fun Modifier.clearOfHomeSwipe(): Modifier = windowInsetsPadding(WindowInsets.mandatorySystemGestures.only(WindowInsetsSides.Bottom))
