package com.akagames.app.games.skyline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.games.hd.Filament3D
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.ImmersiveMode
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundPrefs
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.pow

/** Skyline Sprint's own options, kept with its progress. */
data class RunSettings(val sound: SoundPrefs = SoundPrefs(), val hd: Boolean = true, val buttons: Boolean = false) {
    companion object {
        const val GRAPHICS = "graphics"
        const val CONTROLS = "controls"

        fun from(map: Map<String, String>) = RunSettings(SoundPrefs.from(map), map[GRAPHICS] != "light", map[CONTROLS] == "buttons")
    }
}

object SkylineGame {
    const val ID = "skyline"

    /** This game's own sounds, loaded when it is opened so that no other game waits for them. */
    val sounds = listOf(Sfx.RunCoin, Sfx.RunJump, Sfx.RunSlide, Sfx.RunSwerve, Sfx.RunPower, Sfx.RunStumble, Sfx.RunCrash, Sfx.RunFall)

    val rules = listOf(
        "Run over the rooftops for as long as you can. It gets quicker and quicker.",
        "Swipe left or right to change lane. Swipe up to jump, and down to slide. Swipe down in the air to drop at once.",
        "Jump vents, pipes and the gaps between roofs. Slide under washing lines and drones. Go round water tanks and stair houses.",
        "Bumping the side of something makes you stumble. Do it again within six seconds and the run is over.",
        "You score a point for every metre and 5 for every coin.",
        "Power-ups: the magnet draws coins to you, the star doubles your points, and the shield saves you once, even from a fall.",
        "After a crash you can carry on once in each run for ${RunViewModel.CARRY_ON} coins.",
        "There are three new missions every day. Each pays coins, and finishing all three pays ${RunProgress.ALL_THREE} more.",
        "Spend coins on new characters. They differ only in looks.",
        "If swiping is hard, choose Buttons under Controls in the settings.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { RunViewModel(it.gamePrefs, it.records, it.random, it.background) }
        val definition = GameRegistry.find(ID)!!
        val container = appContainer()
        val scope = rememberCoroutineScope()
        val prefs by rememberGamePrefs(ID)
        val settings = remember(prefs) { RunSettings.from(prefs ?: emptyMap()) }
        fun save(key: String, value: String) { scope.launch { container.gamePrefs.set(ID, key, value) } }
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        val hud by vm.hud.collectAsStateWithLifecycle()
        val progress by vm.progress.collectAsStateWithLifecycle()
        val best by rememberBest(ID)
        var running by rememberSaveable { mutableStateOf(false) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var controls by remember { mutableStateOf<GameControls?>(null) }
        var failed by remember { mutableStateOf(false) }
        val can3D = Filament3D.available(LocalContext.current)
        val hd = settings.hd && can3D && !failed

        LaunchedEffect(container) {
            container.sounds.prepare(sounds)
            // The models are made here while you look at the menu, so that a run starts at once.
            withContext(Dispatchers.Default) { Thing.entries.forEach { it.shape } }
        }
        // The system closed the app in the middle of a run: back to the menu.
        LaunchedEffect(Unit) { if (running && vm.sim == null) running = false }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause(); vm.setActive(false) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (hd) vm.setActive(true) }
        ImmersiveMode(running)
        RunSounds(vm, sound, haptics)

        val play = {
            vm.load()
            running = true
            // In 3D the runner breathes and the coins turn while they wait for you.
            if (hd) vm.setActive(true)
        }
        GameScaffold(
            title = definition.title,
            accent = definition.accent.resolve(LocalDarkTheme.current),
            howToPlay = rules,
            roundActive = running && (hud.status == RunStatus.Running || hud.status == RunStatus.Paused),
            result = null,
            onRestart = play,
            onExit = { if (running) { vm.unload(); running = false } else onExit() },
            onInterrupt = vm::pause,
            fullBleed = true,
            edgeToEdge = true,
            topBar = { c -> SideEffect { controls = c } },
        ) { _ ->
            // Very large text is held to a size at which everything still fits.
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(if (running) 1.15f else 1.35f))) {
                Box(Modifier.fillMaxSize()) {
                    val look = progress?.runner ?: RunnerLook.Rafi
                    if (running) {
                        RunPlay(
                            vm, hud, look, settings, hd, best ?: 0,
                            onFailed = { failed = true },
                            onAgain = play,
                            onMenu = { controls?.requestLeave?.invoke() },
                            onHelp = { controls?.showHelp?.invoke() },
                            onSettings = { vm.pause(); showSettings = true },
                        )
                    } else {
                        RunHome(
                            progress ?: RunProgress(), best, hd,
                            onFailed = { failed = true },
                            onBack = { controls?.requestLeave?.invoke() },
                            onHelp = { controls?.showHelp?.invoke() },
                            onSettings = { showSettings = true },
                            onBuy = { vm.buy(it); sound.play(Sfx.RunPower) },
                            onChoose = { vm.choose(it); sound.play(Sfx.Click) },
                            onPlay = play,
                        )
                    }
                }
            }
        }

        if (showSettings) {
            var volume by remember { mutableFloatStateOf(settings.sound.volume) }
            GameSettingsDialog(onDismiss = { showSettings = false }) {
                SoundSettingRows(
                    sound = settings.sound.copy(volume = volume),
                    onSound = { save("sound", if (it) "on" else "off") },
                    onVolume = { volume = it },
                    onPreview = { save("volume", volume.toString()); sound.preview(Sfx.RunCoin, volume) },
                    haptics = LocalAppSettings.current.haptics,
                    onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                )
                SettingSection("Play")
                SettingChoiceRow("Controls", listOf("SWIPE", "BUTTONS"), if (settings.buttons) 1 else 0, { save(RunSettings.CONTROLS, if (it == 1) "buttons" else "swipe") }, note = if (settings.buttons) "Four buttons at the bottom. Swiping works too" else "Swipe anywhere on the screen")
                if (can3D) SettingChoiceRow("Graphics", listOf("3D HD", "LIGHT"), if (settings.hd) 0 else 1, { save(RunSettings.GRAPHICS, if (it == 1) "light" else "hd") }, note = Filament3D.graphicsNote(settings.hd))
                SettingSection("More")
                SettingLinkRow("How to play") { showSettings = false; controls?.showHelp?.invoke() }
            }
        }
    }

    /** Coins caught one after another climb the scale. */
    @Composable
    private fun RunSounds(vm: RunViewModel, sound: GameSound, haptics: GameHaptics) {
        DisposableEffect(vm, sound, haptics) {
            var note = 0
            var lastCoin = 0f
            vm.onEvent = { e ->
                when (e) {
                    RunEvent.Coin -> {
                        val now = vm.sim?.clock ?: 0f
                        note = if (now - lastCoin in 0f..0.7f) (note + 1).coerceAtMost(SCALE.lastIndex) else 0
                        lastCoin = now
                        sound.play(Sfx.RunCoin, 2f.pow(SCALE[note] / 12f))
                    }
                    RunEvent.Jump -> sound.play(Sfx.RunJump)
                    RunEvent.Slide -> sound.play(Sfx.RunSlide)
                    RunEvent.Swerve -> sound.play(Sfx.RunSwerve)
                    RunEvent.Power, RunEvent.Saved -> sound.play(Sfx.RunPower, if (e == RunEvent.Saved) 0.75f else 1f)
                    RunEvent.Stumble -> { sound.play(Sfx.RunStumble); haptics.result() }
                    RunEvent.Crash -> { sound.play(Sfx.RunCrash); haptics.result() }
                    RunEvent.Fall -> { sound.play(Sfx.RunFall); haptics.result() }
                    RunEvent.Land, RunEvent.Milestone -> Unit
                }
            }
            onDispose { vm.onEvent = {} }
        }
    }

    private val SCALE = intArrayOf(0, 2, 4, 5, 7, 9, 11, 12)
}
