package com.akagames.app.games.carrom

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
import com.akagames.app.games.spades.Player
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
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
import kotlinx.coroutines.launch
import java.util.UUID

private enum class CarromScreen { Home, Computer, SamePhone, Play, Friends, Designs, Stats, Tutorial }

object CarromGame {
    const val ID = "carrom"

    val rules = CarromLessons.all.map { "${it.title}: ${it.text}" }

    /** Carrom opens on its own front page; everything else is a page of the same screen. */
    @Composable
    fun Screen(onExit: () -> Unit) {
        val container = appContainer()
        val context = LocalContext.current.applicationContext
        val vm = gameViewModel { CarromViewModel(it.records, CarromStatsStore.of(it.gamePrefs), it.random) }
        val friendsVm = gameViewModel { CarromFriendsViewModel(it.records, CarromStatsStore.of(it.gamePrefs), it.random, CarromDiscovery(context)) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val frame = vm.table.frame.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        var page by rememberSaveable { mutableStateOf(CarromScreen.Home) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        /** The tutorial, opened over whatever is going on. */
        var showTutorial by rememberSaveable { mutableStateOf(false) }
        /** Waits for a yes before a new match takes the saved one's place. */
        var replacing by remember { mutableStateOf<Pair<CarromMode, CarromOpponent>?>(null) }
        var asked by remember { mutableStateOf(false) }

        val prefs by rememberGamePrefs(ID)
        val map = prefs ?: emptyMap()
        val settings = CarromSettings.from(map)
        val stats = CarromStats.parse(map[CarromSettings.STATS])
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) { scope.launch { container.gamePrefs.set(ID, key, value) } }
        val you = Player(settings.name.ifEmpty { "You" }, null, 0, "you", settings.avatar)
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        val confirmLeave = LocalAppSettings.current.confirmLeave

        LaunchedEffect(settings.pace) { vm.table.pace = settings.pace; friendsVm.setPace(settings.pace) }
        LaunchedEffect(prefs != null) { if (prefs != null && settings.clientId.isEmpty()) container.gamePrefs.set(ID, CarromSettings.CLIENT, UUID.randomUUID().toString()) }

        // ----- The match on this phone, and keeping it -----

        val playing = page == CarromScreen.Play && ui.phase != CarromPhase.Idle
        fun keep(): Boolean {
            val s = vm.table.snapshot() ?: return false
            container.background.launch { SavedGame.save(container.gamePrefs, ID, CarromCodec.save(s), CarromCodec.about(s)) }
            return true
        }
        fun forget() { container.background.launch { SavedGame.clear(container.gamePrefs, ID) } }

        fun play(mode: CarromMode, opponent: CarromOpponent) {
            scope.launch { container.gamePrefs.setAll(ID, mapOf(CarromSettings.MODE to mode.id, CarromSettings.OPPONENT to opponent.name)) }
            forget()
            sound.play(Sfx.CarromPlace)
            vm.start(settings.rules(mode), opponent, settings.players, settings.level, you)
            page = CarromScreen.Play
        }

        fun ask(mode: CarromMode, opponent: CarromOpponent) {
            if (map[SavedGame.KEY] != null) replacing = mode to opponent else play(mode, opponent)
        }

        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            if (page == CarromScreen.Play) {
                vm.table.pause()
                // In case the system closes the app while it is out of sight.
                keep()
            }
        }
        // The system did close it: the match is waiting on the front page.
        LaunchedEffect(Unit) { if (page == CarromScreen.Play && vm.ui.value.phase == CarromPhase.Idle) page = CarromScreen.Home }
        LaunchedEffect(ui.match.isOver) { if (ui.match.isOver && page == CarromScreen.Play) forget() }

        CarromSounds(vm.table, sound, haptics)
        val friends by friendsVm.friends.collectAsStateWithLifecycle()
        val shared = friendsVm.table
        CarromSounds(shared, sound, haptics)
        ImmersiveMode(playing || friends.step == CarromFriendsStep.Playing)

        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = playing && !ui.match.isOver,
            result = null,
            onRestart = { forget(); vm.table.restart() },
            onExit = {
                when (page) {
                    CarromScreen.Home -> onExit()
                    CarromScreen.Play -> {
                        // Asked whether to save: "Save" has done so already. Not asked: it is always kept.
                        if (!asked) { if (confirmLeave || !keep()) forget() }
                        asked = false
                        vm.table.stop()
                        page = CarromScreen.Home
                    }
                    else -> page = CarromScreen.Home
                }
            },
            onInterrupt = vm.table::pause,
            fullBleed = true,
            edgeToEdge = true,
            save = GameSave(ID) { vm.table.snapshot()?.let { asked = true; CarromCodec.save(it) to CarromCodec.about(it) } },
            topBar = { controls -> SideEffect { controlsRef = controls } },
        ) { _ ->
            // Like the other tables, the game holds very large text to a size at which everything still fits.
            val d = LocalDensity.current
            val most = if (page == CarromScreen.Play || friends.step == CarromFriendsStep.Playing) 1.15f else 1.4f
            CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most))) {
            Box(Modifier.fillMaxSize().carromRoom(settings.board.room).windowInsetsPadding(WindowInsets.safeDrawing)) {
                val home = { page = CarromScreen.Home }
                when (page) {
                    CarromScreen.Home -> CarromHome(
                        title = definition.title,
                        settings = settings,
                        saved = map[SavedGame.ABOUT]?.takeIf { map[SavedGame.KEY] != null },
                        onBack = { controlsRef?.requestLeave?.invoke() },
                        onHelp = { page = CarromScreen.Tutorial },
                        onSettings = { showSettings = true },
                        onContinue = {
                            val s = map[SavedGame.KEY]?.let { CarromCodec.load(SavedGame.read(it), you) }
                            if (s == null) forget() else { vm.table.restore(s); page = CarromScreen.Play }
                        },
                        onPlay = { ask(settings.lastMode, settings.lastOpponent) },
                        onMode = { save(CarromSettings.MODE, it.id) },
                        onComputer = { page = CarromScreen.Computer },
                        onSamePhone = { page = CarromScreen.SamePhone },
                        onFriends = { page = CarromScreen.Friends },
                        onDesigns = { page = CarromScreen.Designs },
                        onStats = { page = CarromScreen.Stats },
                    )
                    CarromScreen.Computer -> CarromSetup(CarromOpponent.Computer, settings, home, ::save) { ask(it, CarromOpponent.Computer) }
                    CarromScreen.SamePhone -> CarromSetup(CarromOpponent.SamePhone, settings, home, ::save) { ask(it, CarromOpponent.SamePhone) }
                    CarromScreen.Designs -> CarromDesigns(settings, stats, home, ::save)
                    CarromScreen.Stats -> CarromStatsPage(stats, home)
                    CarromScreen.Tutorial -> CarromTutorial(settings, home)
                    CarromScreen.Play -> CarromPlay(
                        vm.table, ui, frame, settings,
                        PlayActions(
                            onMenu = vm.table::pause,
                            onResume = vm.table::resume,
                            onRestart = { controlsRef?.requestRestart?.invoke() },
                            onSettings = { showSettings = true },
                            onHelp = { showTutorial = true },
                            onQuit = { controlsRef?.requestLeave?.invoke() },
                            onPlayAgain = vm.table::rematch,
                            onSound = { save("sound", if (settings.sound.on) "off" else "on") },
                        ),
                    )
                    CarromScreen.Friends -> {
                        val table by shared.ui.collectAsStateWithLifecycle()
                        val moving = shared.frame.collectAsStateWithLifecycle()
                        CarromFriendsScreen(
                            friendsVm, friends, table, moving, settings, you, ::save,
                            onSettings = { showSettings = true },
                            onHelp = { showTutorial = true },
                            onSound = { save("sound", if (settings.sound.on) "off" else "on") },
                            onExit = home,
                        )
                    }
                }
                if (showTutorial) {
                    androidx.activity.compose.BackHandler { showTutorial = false }
                    Box(Modifier.fillMaxSize().carromRoom(settings.board.room)) { CarromTutorial(settings) { showTutorial = false } }
                }
            }
            }
        }

        replacing?.let { (mode, opponent) ->
            AlertDialog(
                onDismissRequest = { replacing = null },
                title = { Text("Start a new match?") },
                text = { Text("Your saved match will be lost. To carry on with it, choose Continue your match.") },
                confirmButton = { TextButton(onClick = { replacing = null; play(mode, opponent) }) { Text("New match") } },
                dismissButton = { TextButton(onClick = { replacing = null }) { Text("Cancel") } },
            )
        }

        if (showSettings) SettingsDialog(
            settings, stats, sound,
            onSave = ::save,
            onLevel = { save(CarromSettings.LEVEL, it.name); vm.table.setLevel(it) },
            onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
            onTutorial = { showSettings = false; if (page == CarromScreen.Home) page = CarromScreen.Tutorial else showTutorial = true },
            onReset = {
                showSettings = false
                scope.launch { container.gamePrefs.remove(ID, *CarromSettings.RESETTABLE) }
            },
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun SettingsDialog(
    settings: CarromSettings,
    stats: CarromStats,
    sound: com.akagames.app.ui.GameSound,
    onSave: (String, String) -> Unit,
    onLevel: (CarromLevel) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onTutorial: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    val yesNo = listOf("ON", "OFF")
    GameSettingsDialog(onDismiss = onDismiss, compact = true) {
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); sound.preview(Sfx.CarromHit, volume) },
            haptics = LocalAppSettings.current.haptics,
            onHaptics = onHaptics,
        )
        SettingChoiceRow("Computer's skill", CarromLevel.entries.map { it.label }, settings.level.ordinal, { onLevel(CarromLevel.entries[it]) })
        SettingChoiceRow("Computer's pace", CarromPace.entries.map { it.label }, settings.pace.ordinal, { onSave(CarromSettings.PACE, CarromPace.entries[it].name) })
        SettingChoiceRow("Aiming line", AimGuide.entries.map { it.label }, settings.guide.ordinal, { onSave(CarromSettings.GUIDE, AimGuide.entries[it].name) }, note = "Short doesn't show where the coin goes")
        SettingChoiceRow("Two on one phone", Seating.entries.map { it.label }, settings.seating.ordinal, { onSave(CarromSettings.SEATING, Seating.entries[it].name) }, stacked = true)
        val boards = BoardLook.entries.filter { it.unlock.isOpen(stats) }
        SettingChoiceRow("Board", boards.map { it.label }, boards.indexOf(settings.board), { onSave(CarromSettings.BOARD, boards[it].name) }, note = "More under Designs", stacked = true)
        SettingSection("House rules, from the next match")
        SettingChoiceRow("Freestyle target", CarromRules.TARGETS.map { it.toString() }, CarromRules.TARGETS.indexOf(settings.target), { onSave(CarromSettings.TARGET, CarromRules.TARGETS[it].toString()) })
        SettingChoiceRow("Coins back for a foul", listOf("None", "1", "2"), settings.foulCoins, { onSave(CarromSettings.FOUL_COINS, it.toString()) }, note = "When the striker is pocketed in Classic and Disc Pool")
        SettingChoiceRow("Queen after a coin", yesNo, if (settings.queenAfterFirstCoin) 0 else 1, { onSave(CarromSettings.QUEEN_LATER, if (it == 0) "on" else "off") }, note = "Pocket one of your own before the Queen")
        SettingChoiceRow("Rival's coin is a foul", yesNo, if (settings.strictColours) 0 else 1, { onSave(CarromSettings.STRICT, if (it == 0) "on" else "off") }, note = "One of yours goes back too")
        SettingSection("More")
        SettingLinkRow("How to play", onTutorial)
        SettingLinkRow("Reset Carrom") { resetting = true }
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text("Reset Carrom?") },
        text = { Text("This clears Carrom's statistics, opened designs and options. Your name, any match in progress and the other games stay as they are.") },
        confirmButton = { TextButton(onClick = { resetting = false; onReset() }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
    )
}
