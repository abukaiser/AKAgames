package com.akagames.app.games.eggcatcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.games.racer.LandscapeWhileShown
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
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch

private enum class EggPage { Menu, Help, Play }

object EggCatcherGame {
    const val ID = "eggcatcher"

    val rules = listOf(
        "Four hens lay eggs that roll down four ramps. Move Bruno's basket to the end of the right ramp before each egg drops off it.",
        "Each button moves the basket straight to its own position: upper left, lower left, upper right or lower right. You can also tap that quarter of the screen.",
        "Every egg you catch is a point.",
        "An egg you miss breaks and costs a miss. Three misses end the game. The ramps are cleared for a moment after each one.",
        "When Tilly the kitten waves from her window, a missed egg costs only half a miss, and the last chick beside MISS blinks.",
        "At 200 and 500 points all your misses are cleared.",
        "The eggs come faster and faster, but at every 100 points the game slows down a little before it speeds up again.",
        "Game A uses three coops at a time. The fourth hen sleeps, and which one it is changes with your misses.",
        "Game B uses all four coops, with more eggs, faster, and more of them close together. Each game keeps its own high score.",
        "With a keyboard: Q, A, P and L are the four positions, and Space pauses.",
    )

    /** Game A keeps the plain key; Game B has its own best. */
    fun recordId(mode: EggMode) = if (mode == EggMode.A) ID else "${ID}_${mode.id}"

    /** "Best: Game A 120 · Game B 80", with only the modes that have one; null if neither does. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val parts = EggMode.entries.mapNotNull { m -> bests[recordId(m)]?.let { "${m.label} $it" } }
        return if (parts.isEmpty()) null else "Best: " + parts.joinToString(" · ")
    }

    /** Egg Catcher opens on its menu; the round and How to play are pages of the same screen. */
    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { EggViewModel(it.records, it.random) }
        // Read only where each frame matters, so the buttons and panels aren't rebuilt for every frame.
        val ui = vm.state.collectAsStateWithLifecycle()
        var page by rememberSaveable { mutableStateOf(EggPage.Menu) }
        var mode by rememberSaveable { mutableStateOf(EggMode.A) }
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)

        val prefs by rememberGamePrefs(ID)
        val settings = EggSettings.from(prefs ?: emptyMap())
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        var showSettings by rememberSaveable { mutableStateOf(false) }
        val bestA by rememberBest(recordId(EggMode.A))
        val bestB by rememberBest(recordId(EggMode.B))

        if (settings.hold == EggHold.Sideways) LandscapeWhileShown()
        ImmersiveMode(page == EggPage.Play)
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }
        // If the system closed the app during a round, begin a new one of the same mode.
        LaunchedEffect(page) {
            if (page == EggPage.Play && !vm.isLoopRunning && vm.state.value.game == EggRules.newGame(vm.state.value.game.mode)) vm.play(mode)
        }
        RoundSounds(ui, sound, haptics)

        val hud by rememberEggHud(ui)
        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        val start = { m: EggMode ->
            sound.play(Sfx.EggMilestone)
            mode = m
            vm.play(m)
            page = EggPage.Play
        }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = page == EggPage.Play && hud.status != EggStatus.GameOver,
            result = null,
            onRestart = vm::restart,
            onExit = {
                if (page == EggPage.Menu) onExit()
                else {
                    vm.leave()
                    page = EggPage.Menu
                }
            },
            onInterrupt = vm::pause,
            fullBleed = true,
            topBar = { controls -> SideEffect { controlsRef = controls } },
        ) { _ ->
            val controls = controlsRef
            when (page) {
                EggPage.Menu -> EggMenu(
                    title = definition.title,
                    accent = accent,
                    bests = listOf(bestA ?: 0, bestB ?: 0),
                    onBack = { controls?.requestLeave?.invoke() },
                    onPlay = start,
                    onHelp = { sound.play(Sfx.EggPress); page = EggPage.Help },
                    onSettings = { showSettings = true },
                )
                EggPage.Help -> EggHelp(accent, onBack = { page = EggPage.Menu })
                EggPage.Play -> EggPlay(
                    ui = ui,
                    hud = hud,
                    accent = accent,
                    storedBest = (if (hud.mode == EggMode.A) bestA else bestB) ?: 0,
                    soundOn = settings.sound.on,
                    onMove = vm::move,
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onSound = { save("sound", if (settings.sound.on) "off" else "on") },
                    onRestart = { controls?.requestRestart?.invoke() },
                    onMenu = { controls?.requestLeave?.invoke() },
                )
            }
        }

        if (showSettings) {
            var volume by remember { mutableFloatStateOf(settings.sound.volume) }
            GameSettingsDialog(onDismiss = { showSettings = false }) {
                SoundSettingRows(
                    sound = settings.sound.copy(volume = volume),
                    onSound = { save("sound", if (it) "on" else "off") },
                    onVolume = { volume = it },
                    onPreview = { save("volume", volume.toString()); sound.preview(Sfx.EggCatch, volume) },
                    haptics = LocalAppSettings.current.haptics,
                    onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                )
                SettingChoiceRow(
                    "Hold the phone",
                    EggHold.entries.map { it.label },
                    settings.hold.ordinal,
                    { save(EggSettings.HOLD, EggHold.entries[it].name) },
                    note = "Sideways puts two buttons under each thumb, like the old handhelds",
                    stacked = true,
                )
            }
        }
    }
}

@Composable
private fun RoundSounds(ui: State<EggUiState>, sound: GameSound, haptics: GameHaptics) = EggSoundEffects(ui.value.game, sound, haptics)
