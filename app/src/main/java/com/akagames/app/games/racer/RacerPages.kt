package com.akagames.app.games.racer

import com.akagames.app.sound.HornDuck
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.games.racer.city.CityDrive
import com.akagames.app.games.racer.city.CityGarageScreen
import com.akagames.app.games.racer.city.CityHud
import com.akagames.app.games.racer.city.CityMissionList
import com.akagames.app.games.racer.city.CitySettings
import com.akagames.app.games.racer.city.CitySettingsDialog
import com.akagames.app.games.racer.city.CityStatus
import com.akagames.app.games.racer.city.CityView
import com.akagames.app.games.racer.city.CityViewModel
import com.akagames.app.games.racer.city.RacerHub
import com.akagames.app.games.skypatrol.rememberHasTiltSensor
import com.akagames.app.sound.Sfx
import com.akagames.app.sound.SilenceOnPause
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import com.akagames.app.ui.rememberBest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal enum class RacerPage { Hub, Highway, Missions, Garage, Drive }

/** The City Missions side of Highway Dash: the hub, the mission list, the garage and the drive. */
@Composable
internal fun CityPages(city: CityViewModel, page: RacerPage, onPage: (RacerPage) -> Unit, onExit: () -> Unit) {
    val id = HighwayDashGame.ID
    val definition = GameRegistry.find(id)!!
    val accent = definition.accent.resolve(LocalDarkTheme.current)
    val prefs by rememberGamePrefs(id)
    val settings = CitySettings.from(prefs ?: emptyMap())
    val container = appContainer()
    val scope = rememberCoroutineScope()
    fun save(key: String, value: String) {
        scope.launch { container.gamePrefs.set(id, key, value) }
    }
    val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
    val haptics = rememberGameHaptics()
    val tiltAvailable = rememberHasTiltSensor()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var mission by rememberSaveable { mutableIntStateOf(1) }
    val hud by city.hud.collectAsStateWithLifecycle()
    var controlsRef by remember { mutableStateOf<GameControls?>(null) }

    // After the app was closed in the middle of a drive, set the mission up again.
    // First its garage has to load, or the drive would start in a new player's car.
    LaunchedEffect(page) {
        if (page == RacerPage.Drive && city.sim == null) {
            city.progress.first { it != null }
            if (city.sim == null) city.load(mission)
        }
    }

    val driving = page == RacerPage.Drive && (hud.status == CityStatus.Running || hud.status == CityStatus.Paused)
    if (page == RacerPage.Drive) {
        CitySoundEffects(hud, sound, haptics)
        CityEngineSound(city, hud, sound)
    }
    fun leaveDrive() {
        city.unload()
        onPage(RacerPage.Missions)
    }
    val best by rememberBest(HighwayDashGame.recordId(RoadMode.OneWay))
    val bestTwo by rememberBest(HighwayDashGame.recordId(RoadMode.TwoWay))
    val bestLine = HighwayDashGame.bestSummary(listOfNotNull(best?.let { HighwayDashGame.recordId(RoadMode.OneWay) to it }, bestTwo?.let { HighwayDashGame.recordId(RoadMode.TwoWay) to it }).toMap())
        ?: best?.let { "Best: $it" }

    GameScaffold(
        title = definition.title,
        accent = accent,
        howToPlay = if (page == RacerPage.Drive) HighwayDashGame.cityRules else HighwayDashGame.rules,
        roundActive = driving,
        result = null,
        onRestart = { city.restart() },
        onExit = {
            when (page) {
                RacerPage.Drive -> leaveDrive()
                RacerPage.Missions, RacerPage.Garage -> onPage(RacerPage.Hub)
                else -> onExit()
            }
        },
        onInterrupt = city::pause,
        fullBleed = true,
        edgeToEdge = page == RacerPage.Drive,
        topBar = { controls -> SideEffect { controlsRef = controls } },
    ) { _ ->
        val controls = controlsRef
        when (page) {
            RacerPage.Missions -> CityMissionList(
                city, accent,
                onBack = { onPage(RacerPage.Hub) },
                onHelp = { controls?.showHelp?.invoke() },
                onPlay = { n ->
                    sound.play(Sfx.Click)
                    mission = n
                    city.load(n)
                    onPage(RacerPage.Drive)
                },
            )
            RacerPage.Garage -> CityGarageScreen(city, accent, hd = settings.graphics == RacerGraphics.HD, onBack = { onPage(RacerPage.Hub) })
            // The horn button sounds this car's own horn.
            RacerPage.Drive -> CompositionLocalProvider(LocalHorn provides rememberHorn(sound, { city.sim?.spec?.car?.horn() }) { city.sim?.honk() }) {
                CityDrive(
                    vm = city,
                    settings = settings,
                    accent = accent,
                    tiltAvailable = tiltAvailable,
                    dialogOpen = showSettings,
                    onBack = { controls?.requestLeave?.invoke() },
                    onAskRestart = { controls?.requestRestart?.invoke() },
                    onHelp = { controls?.showHelp?.invoke() },
                    onSettings = { city.pause(); showSettings = true },
                    onCamera = { save(CitySettings.VIEW, (if (settings.view == CityView.Cockpit) CityView.Chase else CityView.Cockpit).name) },
                    onMissions = { leaveDrive() },
                    onNext = { n -> mission = n; city.load(n) },
                )
            }
            else -> RacerHub(
                vm = city,
                accent = accent,
                bestLine = bestLine,
                onBack = { controls?.requestLeave?.invoke() },
                onHelp = { controls?.showHelp?.invoke() },
                onSettings = { showSettings = true },
                onCity = { sound.play(Sfx.Click); onPage(RacerPage.Missions) },
                onHighway = { sound.play(Sfx.Click); onPage(RacerPage.Highway) },
                onGarage = { sound.play(Sfx.Click); onPage(RacerPage.Garage) },
                hd = settings.graphics == RacerGraphics.HD,
                settled = prefs != null,
            )
        }
    }
    val controls = controlsRef
    if (showSettings && controls != null) {
        CitySettingsDialog(
            settings = settings,
            tiltAvailable = tiltAvailable,
            haptics = LocalAppSettings.current.haptics,
            onSave = ::save,
            onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
            onPreview = { volume -> sound.preview(Sfx.CloseCall, volume) },
            onHelp = { showSettings = false; controls.showHelp() },
            onDismiss = { showSettings = false },
        )
    }
}

/** Sounds for what changed on the HUD: the start, knocks, gates and the result. */
@Composable
private fun CitySoundEffects(hud: CityHud, sound: GameSound, haptics: GameHaptics) {
    val last = remember { arrayOfNulls<CityHud>(1) }
    SideEffect {
        val before = last[0]
        last[0] = hud
        if (before == null || before.mission != hud.mission) return@SideEffect
        if (before.status == CityStatus.Ready && hud.status == CityStatus.Running) sound.play(Sfx.Wave)
        if (hud.hits > before.hits) { sound.play(Sfx.Crash); haptics.tick() }
        if (hud.gate > before.gate && hud.gates > 0 && hud.status == CityStatus.Running) sound.play(Sfx.CloseCall)
        if (hud.status == CityStatus.Won && before.status != CityStatus.Won) sound.play(Sfx.LevelUp)
        if (hud.status == CityStatus.Failed && before.status != CityStatus.Failed) sound.play(Sfx.GameOver)
    }
}

/** The engine, revving through a pretend gearbox while you drive. */
@Composable
private fun CityEngineSound(city: CityViewModel, hud: CityHud, sound: GameSound) {
    val sim = city.sim
    if (sim != null) {
        val live = liveCarEngine(
            sim.spec.car.engine(),
            topKmh = sim.spec.topSpeed * 3.6f,
            running = hud.status == CityStatus.Running,
            idling = hud.status == CityStatus.Ready,
            sound = sound,
        ) { Pedals(kotlin.math.abs(sim.speed) * 3.6f, throttle = sim.throttle > 0.1f, brake = sim.brake > 0.1f) }
        if (live) return
    }
    val stream = remember { intArrayOf(0) }
    SilenceOnPause {
        sound.stopLoop(stream[0])
        stream[0] = 0
    }
    val running = hud.status == CityStatus.Running
    SideEffect {
        if (running) {
            val throttle = city.sim?.throttle ?: 0f
            val rate = CityViewModel.engineRate(hud.speed, throttle)
            val level = (0.45f + throttle * 0.45f) * HornDuck.carEngine()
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
