package com.akagames.app.games.ludo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.akagames.app.data.SavedGame
import com.akagames.app.games.lan.LanDiscovery
import com.akagames.app.games.spades.Player
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameSave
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
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import java.util.UUID
import kotlinx.coroutines.launch

/** The pages of Ludo's one screen. */
private enum class LudoScreen { Home, Play, Friends, Stats, Help }

object LudoGame {
    const val ID = "ludo"

    val rules = LudoHelp.all.map { (title, text) -> "$title: $text" }

    /** Its sounds are made ready only when it is opened. */
    val sounds = listOf(Sfx.LudoRoll, Sfx.LudoHop, Sfx.LudoCapture, Sfx.LudoHome)

    /** Ludo opens on its own front page; everything else is a page of the same screen. */
    @Composable
    fun Screen(onExit: () -> Unit) {
        val container = appContainer()
        val context = LocalContext.current.applicationContext
        val vm = gameViewModel { LudoViewModel(it.records, LudoStatsStore.of(it.gamePrefs), it.random) { container.background.launch { SavedGame.clear(container.gamePrefs, ID) } } }
        val friendsVm = gameViewModel { LudoFriendsViewModel(it.records, LudoStatsStore.of(it.gamePrefs), it.random, LanDiscovery(context, LUDO_SERVICE)) }
        val ui by vm.table.ui.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        var page by rememberSaveable { mutableStateOf(LudoScreen.Home) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        /** The rules, opened over a game that is going on. */
        var showHelp by rememberSaveable { mutableStateOf(false) }
        /** Waits for a yes before a new game takes the saved one's place: against the computer, or on this phone. */
        var replacing by remember { mutableStateOf<Boolean?>(null) }
        var asked by remember { mutableStateOf(false) }

        val prefs by rememberGamePrefs(ID)
        val map = prefs ?: emptyMap()
        val settings = remember(map) { LudoSettings.from(map) }
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) { scope.launch { container.gamePrefs.set(ID, key, value) } }
        val you = Player(settings.name.ifEmpty { "You" }, null, 0, "you", settings.avatar)
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        val confirmLeave = LocalAppSettings.current.confirmLeave

        LaunchedEffect(container) { container.sounds.prepare(sounds) }
        // With friends, everyone sees the same thing at the same speed.
        LaunchedEffect(settings.pace, settings.auto) { vm.table.pace = settings.pace; vm.table.auto = settings.auto }
        LaunchedEffect(prefs != null) { if (prefs != null && settings.clientId.isEmpty()) container.gamePrefs.set(ID, LudoSettings.CLIENT, UUID.randomUUID().toString()) }

        // ----- The game on this phone, and keeping it -----

        val playing = page == LudoScreen.Play && ui.phase != LudoPhase.Idle
        fun keep(): Boolean {
            val s = vm.table.snapshot() ?: return false
            container.background.launch { SavedGame.save(container.gamePrefs, ID, s.write(), s.about()) }
            return true
        }
        fun forget() { container.background.launch { SavedGame.clear(container.gamePrefs, ID) } }

        fun play(computer: Boolean) {
            forget()
            if (computer) vm.playComputer(settings, you) else vm.playHere(settings, you)
            page = LudoScreen.Play
        }
        fun ask(computer: Boolean) { if (map[SavedGame.KEY] != null) replacing = computer else play(computer) }

        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            if (page == LudoScreen.Play) {
                vm.table.pause()
                // In case the system closes the app while it is out of sight.
                keep()
            }
        }
        // The system did close it: the game is waiting on the front page.
        LaunchedEffect(Unit) { if (page == LudoScreen.Play && vm.table.ui.value.phase == LudoPhase.Idle) page = LudoScreen.Home }
        LaunchedEffect(ui.state.isOver) { if (ui.state.isOver && page == LudoScreen.Play) forget() }

        LudoSounds(vm.table, ui, sound, haptics)
        val friends by friendsVm.friends.collectAsStateWithLifecycle()
        ImmersiveMode(playing || friends.step == LudoFriendsStep.Playing)

        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        GameScaffold(
            title = definition.title,
            accent = definition.accent.resolve(LocalDarkTheme.current),
            howToPlay = rules,
            roundActive = playing && !ui.state.isOver,
            result = null,
            onRestart = { forget(); vm.table.restart() },
            onExit = {
                when (page) {
                    LudoScreen.Home -> onExit()
                    LudoScreen.Play -> {
                        // Asked whether to save: "Save" has done so already. Not asked: it is always kept.
                        if (!asked) { if (confirmLeave || !keep()) forget() }
                        asked = false
                        vm.table.stop()
                        page = LudoScreen.Home
                    }
                    else -> page = LudoScreen.Home
                }
            },
            onInterrupt = vm.table::pause,
            fullBleed = true,
            edgeToEdge = true,
            save = GameSave(ID) { vm.table.snapshot()?.let { asked = true; it.write() to it.about() } },
            topBar = { controls -> SideEffect { controlsRef = controls } },
        ) { _ ->
            // Like the other tables, the game holds very large text to a size at which everything still fits.
            val d = LocalDensity.current
            val most = if (page == LudoScreen.Play || friends.step == LudoFriendsStep.Playing) 1.15f else 1.4f
            CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most))) {
                Box(Modifier.fillMaxSize().ludoRoom().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    val home = { page = LudoScreen.Home }
                    val toggleSound = { save("sound", if (settings.sound.on) "off" else "on") }
                    when (page) {
                        LudoScreen.Home -> LudoHome(
                            title = definition.title,
                            settings = settings,
                            saved = map[SavedGame.ABOUT]?.takeIf { map[SavedGame.KEY] != null },
                            onSave = ::save,
                            onBack = { controlsRef?.requestLeave?.invoke() },
                            onHelp = { page = LudoScreen.Help },
                            onSettings = { showSettings = true },
                            onContinue = {
                                val s = map[SavedGame.KEY]?.let { LudoSave.read(SavedGame.read(it), you) }
                                if (s == null) forget() else { vm.table.restore(s); page = LudoScreen.Play }
                            },
                            onComputer = { ask(true) },
                            onSamePhone = { ask(false) },
                            onFriends = { page = LudoScreen.Friends },
                            onStats = { page = LudoScreen.Stats },
                        )
                        LudoScreen.Stats -> LudoStatsPage(remember(map) { LudoStats.parse(map[LudoSettings.STATS]) }, home)
                        LudoScreen.Help -> LudoHelpPage(home)
                        LudoScreen.Play -> LudoPlay(
                            vm.table, ui, settings.sound.on,
                            LudoActions(
                                onMenu = vm.table::pause,
                                onResume = vm.table::resume,
                                onRestart = { controlsRef?.requestRestart?.invoke() },
                                onSettings = { showSettings = true },
                                onHelp = { showHelp = true },
                                onQuit = { controlsRef?.requestLeave?.invoke() },
                                onPlayAgain = vm.table::rematch,
                                onSound = toggleSound,
                            ),
                        )
                        LudoScreen.Friends -> {
                            val shared = friendsVm.table
                            val table by shared.ui.collectAsStateWithLifecycle()
                            LudoSounds(shared, table, sound, haptics)
                            LudoFriendsScreen(
                                friendsVm, friends, table, settings, you, ::save,
                                onSettings = { showSettings = true },
                                onHelp = { showHelp = true },
                                onSound = toggleSound,
                                onExit = home,
                            )
                        }
                    }
                    if (showHelp) {
                        BackHandler { showHelp = false }
                        Box(Modifier.fillMaxSize().ludoRoom()) { LudoHelpPage { showHelp = false } }
                    }
                }
            }
        }

        replacing?.let { computer ->
            AlertDialog(
                onDismissRequest = { replacing = null },
                title = { Text("Start a new game?") },
                text = { Text("Your saved game will be lost. To carry on with it, choose Continue your game.") },
                confirmButton = { TextButton(onClick = { replacing = null; play(computer) }) { Text("New game") } },
                dismissButton = { TextButton(onClick = { replacing = null }) { Text("Cancel") } },
            )
        }

        if (showSettings) SettingsDialog(
            settings, sound,
            onSave = ::save,
            onLevel = { save(LudoSettings.LEVEL, it.name); vm.table.changeLevel(it) },
            onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
            onHelp = { showSettings = false; if (page == LudoScreen.Home) page = LudoScreen.Help else showHelp = true },
            onReset = {
                showSettings = false
                scope.launch { container.gamePrefs.remove(ID, *LudoSettings.RESETTABLE) }
            },
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun SettingsDialog(
    settings: LudoSettings,
    sound: GameSound,
    onSave: (String, String) -> Unit,
    onLevel: (LudoLevel) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onHelp: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    val yesNo = listOf("ON", "OFF")
    fun onOff(i: Int) = if (i == 0) "on" else "off"
    GameSettingsDialog(onDismiss = onDismiss, compact = true) {
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); sound.preview(Sfx.LudoRoll, volume) },
            haptics = LocalAppSettings.current.haptics,
            onHaptics = onHaptics,
        )
        SettingSection("Play")
        SettingChoiceRow("Computer's skill", LudoLevel.entries.map { it.label }, settings.level.ordinal, { onLevel(LudoLevel.entries[it]) }, note = "How well it chooses. Its dice are as fair as yours")
        SettingChoiceRow("Speed", LudoPace.entries.map { it.label }, settings.pace.ordinal, { onSave(LudoSettings.PACE, LudoPace.entries[it].name) }, note = "Always Normal with friends")
        SettingChoiceRow("Move by itself", yesNo, if (settings.auto) 0 else 1, { onSave(LudoSettings.AUTO, onOff(it)) }, note = "When only one token can move")
        SettingSection("House rules, from the next game")
        SettingChoiceRow("Come out with a 1 too", yesNo, if (settings.leaveOnOne) 0 else 1, { onSave(LudoSettings.LEAVE_ON_ONE, onOff(it)) }, note = "Not only with a 6")
        SettingChoiceRow("Two together are safe", yesNo, if (settings.pairsSafe) 0 else 1, { onSave(LudoSettings.PAIRS_SAFE, onOff(it)) }, note = "A pair of one colour can't be landed on")
        SettingSection("More")
        SettingLinkRow("How to play", onHelp)
        SettingLinkRow("Reset Ludo") { resetting = true }
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text("Reset Ludo?") },
        text = { Text("This clears Ludo's statistics and options. Your name, any game in progress and the other games stay as they are.") },
        confirmButton = { TextButton(onClick = { resetting = false; onReset() }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
    )
}
