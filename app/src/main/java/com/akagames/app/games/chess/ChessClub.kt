package com.akagames.app.games.chess

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.SavedGame
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.carromRoom
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.SpadesAvatar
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private enum class ChessScreen { Home, Setup, Play, Friends, Stats, Replay, Help, Engine }

/** The Chess game as the app knows it: its id, and its screen with all its pages. */
object ChessClub {
    const val ID = "chess"

    val rules = CHESS_HELP.flatMap { (title, lines) -> listOf("# $title") + lines }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val container = appContainer()
        val context = LocalContext.current
        val app = context.applicationContext
        val vm = gameViewModel { ChessViewModel(it.records, ChessArchive.of(it.records, it.gamePrefs), ChessComputer.of(app.applicationInfo.nativeLibraryDir, it.random), it.random) }
        val friendsVm = gameViewModel { c ->
            ChessFriendsViewModel(c.records, ChessArchive.of(c.records, c.gamePrefs), c.random, ChessDiscovery(app)).also { f -> f.keep = { job -> c.background.launch { job() } } }
        }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val friends by friendsVm.ui.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        var page by rememberSaveable { mutableStateOf(ChessScreen.Home) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        /** A page opened from the settings, over whatever is going on. */
        var over by rememberSaveable { mutableStateOf<ChessScreen?>(null) }
        var replacing by remember { mutableStateOf(false) }
        var asked by remember { mutableStateOf(false) }
        var replay by rememberSaveable { mutableStateOf<String?>(null) }

        val prefs by rememberGamePrefs(ID)
        val map = prefs ?: emptyMap()
        val settings = ChessSettings.from(map).let { s ->
            // Someone who has set a name at another table is known here too.
            if (s.name.isNotEmpty() && s.avatar.isNotEmpty()) return@let s
            val carrom by rememberGamePrefs("carrom")
            val hazari by rememberGamePrefs("hazari")
            fun other(key: String) = listOf(carrom, hazari).firstNotNullOfOrNull { it?.get(key)?.takeIf(String::isNotEmpty) }.orEmpty()
            s.copy(name = s.name.ifEmpty { other(ChessSettings.NAME).take(ChessSettings.MAX_NAME) }, avatar = s.avatar.ifEmpty { SpadesAvatar.clean(other(ChessSettings.AVATAR)) })
        }
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) { scope.launch { container.gamePrefs.set(ID, key, value) } }
        val you = Player(settings.name.ifEmpty { "You" }, null, 0, "you", settings.avatar)
        val me = ChessPerson(you.name, you.avatar)
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        val confirmLeave = LocalAppSettings.current.confirmLeave
        val now = remember { { SystemClock.elapsedRealtime() } }
        /** A button's click, then what it does. */
        fun <T> click(action: (T) -> Unit): (T) -> Unit = { sound.play(Sfx.Click); action(it) }
        fun click(action: () -> Unit): () -> Unit = { sound.play(Sfx.Click); action() }

        LaunchedEffect(prefs != null) { if (prefs != null && settings.clientId.isEmpty()) container.gamePrefs.set(ID, ChessSettings.CLIENT, UUID.randomUUID().toString()) }

        // ----- The game against the computer, and keeping it -----

        val playing = page == ChessScreen.Play && ui.number > 0
        fun keep(): Boolean {
            val s = vm.snapshot() ?: return false
            container.background.launch { SavedGame.save(container.gamePrefs, ID, s.write(), s.about()) }
            return true
        }
        fun forget() { container.background.launch { SavedGame.clear(container.gamePrefs, ID) } }
        fun play() {
            forget()
            vm.start(settings.level, settings.playAs, settings.time, me.name)
            page = ChessScreen.Play
        }

        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            if (page == ChessScreen.Play) {
                vm.pause()
                // In case the system closes the app while it is out of sight.
                keep()
            }
        }
        // Without a clock there is nothing to wait for; with one, you say when to go on.
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (page == ChessScreen.Play && vm.ui.value.clock == null) vm.resume() }
        LaunchedEffect(Unit) { if (page == ChessScreen.Play && vm.ui.value.number == 0) page = ChessScreen.Home }
        LaunchedEffect(ui.game.isOver) { if (ui.game.isOver && page == ChessScreen.Play) forget() }
        ImmersiveMode(playing || friends.step == ChessFriendsStep.Playing)

        fun interrupt() { if (page == ChessScreen.Play && vm.ui.value.clock != null) vm.pause() }
        fun sharePgn(r: ChessRecord) {
            val g = ChessGame.replay(r.moves) ?: return
            val whole = if (r.end.reason == EndReason.Abandoned && r.end.winner == null) g else r.game() ?: g
            share(context, whole.pgn(r.whiteName, r.blackName, r.startedAt, r.time))
        }

        var controlsRef by remember { mutableStateOf<GameControls?>(null) }
        GameScaffold(
            title = definition.title,
            accent = definition.accent.resolve(LocalDarkTheme.current),
            howToPlay = rules,
            roundActive = playing && !ui.game.isOver && ui.game.plies > 0,
            result = null,
            onRestart = { forget(); vm.restart() },
            onExit = {
                when (page) {
                    ChessScreen.Home -> onExit()
                    ChessScreen.Play -> {
                        // Asked whether to save: "Save" has done so already. Not asked: it is always kept.
                        if (!asked) { if (confirmLeave || !keep()) forget() }
                        asked = false
                        vm.stop()
                        page = ChessScreen.Home
                    }
                    ChessScreen.Replay -> page = ChessScreen.Stats
                    else -> page = ChessScreen.Home
                }
            },
            onInterrupt = ::interrupt,
            fullBleed = true,
            edgeToEdge = true,
            save = GameSave(ID) { vm.snapshot()?.let { asked = true; it.write() to it.about() } },
            topBar = { controls -> SideEffect { controlsRef = controls } },
        ) { _ ->
            // Like the other tables, the game holds very large text to a size at which everything still fits.
            val d = LocalDensity.current
            val most = if (page == ChessScreen.Play || friends.step == ChessFriendsStep.Playing) 1.15f else 1.4f
            CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most))) {
            Box(Modifier.fillMaxSize().carromRoom(settings.board.room).windowInsetsPadding(WindowInsets.safeDrawing)) {
                val home = click { page = ChessScreen.Home }
                val openSettings = click { interrupt(); showSettings = true }
                when (page) {
                    ChessScreen.Home -> ChessHome(
                        title = definition.title,
                        saved = map[SavedGame.ABOUT]?.takeIf { map[SavedGame.KEY] != null },
                        onBack = { controlsRef?.requestLeave?.invoke() },
                        onHelp = click { page = ChessScreen.Help },
                        onContinue = click {
                            val s = map[SavedGame.KEY]?.let { ChessSave.read(SavedGame.read(it)) }
                            if (s == null) forget() else { vm.restore(s, me.name); page = ChessScreen.Play }
                        },
                        onComputer = click { page = ChessScreen.Setup },
                        onFriends = click { page = ChessScreen.Friends },
                        onStats = click { page = ChessScreen.Stats },
                        onSettings = openSettings,
                    )
                    ChessScreen.Setup -> ChessSetup(settings, home, ::save, click { if (map[SavedGame.KEY] != null) replacing = true else play() })
                    ChessScreen.Stats -> ChessStatsPage(ChessStats.parse(map[ChessSettings.STATS]), remember(map[ChessSettings.HISTORY]) { ChessRecord.list(map[ChessSettings.HISTORY]) }, home, click<ChessRecord> { replay = it.format(); page = ChessScreen.Replay })
                    ChessScreen.Replay -> replay?.let(ChessRecord::parse).let { r ->
                        if (r == null) LaunchedEffect(Unit) { page = ChessScreen.Stats }
                        else ChessReplay(r, settings, click { page = ChessScreen.Stats }, { sharePgn(r) })
                    }
                    ChessScreen.Help -> ChessHelp(home)
                    ChessScreen.Engine -> EnginePage(vm.engine, home)
                    ChessScreen.Play -> if (ui.number > 0) ChessPlay(
                        ui, settings, me, null, now, sound, haptics,
                        ChessActions(
                            onBack = { controlsRef?.requestLeave?.invoke() }, onSettings = openSettings, onMove = { vm.move(it) },
                            onAgain = click(vm::restart), onNew = click { vm.stop(); page = ChessScreen.Setup }, onMenu = click { vm.stop(); page = ChessScreen.Home },
                            onShare = { g -> sharePgn(ChessRecord(ui.startedAt, ui.mySide, me.name, ChessViewModel.rivalName(ui.level!!), ui.level, ui.time, g.end ?: ChessEnd(EndReason.Abandoned, null), g.uci(), 0)) },
                            onUndo = click(vm::undo), onHint = click(vm::hint), onRestart = { controlsRef?.requestRestart?.invoke() }, onResume = click(vm::resume),
                        ),
                        subtitle = "${ui.level?.label} · ${ui.time.full}",
                    )
                    ChessScreen.Friends -> ChessFriendsScreen(friendsVm, friends, settings, you, now, sound, haptics, ::save, openSettings, ::sharePgn) { page = ChessScreen.Home }
                }
                over?.let { shown ->
                    val back = click { over = null }
                    BackHandler(onBack = back)
                    Box(Modifier.fillMaxSize().carromRoom(settings.board.room)) { if (shown == ChessScreen.Help) ChessHelp(back) else EnginePage(vm.engine, back) }
                }
            }
            }
        }

        if (replacing) AlertDialog(
            onDismissRequest = { replacing = false },
            title = { Text("Start a new game?") },
            text = { Text("Your saved game will be lost. To carry on with it, choose Continue your game on Chess's first page.") },
            confirmButton = { TextButton(onClick = { replacing = false; play() }) { Text("New game") } },
            dismissButton = { TextButton(onClick = { replacing = false }) { Text("Cancel") } },
        )

        if (showSettings) SettingsDialog(
            settings, sound, ::save,
            onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
            onOpen = { showSettings = false; if (page == ChessScreen.Home) page = it else over = it },
            onReset = { showSettings = false; scope.launch { container.gamePrefs.remove(ID, *ChessSettings.RESETTABLE) } },
            onDismiss = { showSettings = false },
        )
    }
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, "Share the game").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private const val LICENCES = "licenses/stockfish"

@Composable
private fun EnginePage(engine: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var licence by remember { mutableStateOf<String?>(null) }
    ChessEngineInfo(
        engine, onBack, licence = licence,
        onSource = {
            scope.launch {
                runCatching {
                    val file = withContext(Dispatchers.IO) {
                        // The folder the app may already share files from.
                        File(context.cacheDir, "updates").apply { mkdirs() }.resolve("stockfish-11-source.tar.gz").also { f -> context.assets.open("$LICENCES/stockfish-11-source.tgz").use { i -> f.outputStream().use(i::copyTo) } }
                    }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
                    val send = Intent(Intent.ACTION_SEND).setType("application/gzip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Stockfish's source code").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
        },
        onLicence = {
            if (licence != null) licence = null
            else scope.launch { licence = withContext(Dispatchers.IO) { context.assets.open("$LICENCES/GPL-3.0.txt").bufferedReader().use { it.readText() } } }
        },
    )
}

@Composable
private fun SettingsDialog(
    settings: ChessSettings, sound: GameSound, onSave: (String, String) -> Unit, onHaptics: (Boolean) -> Unit, onOpen: (ChessScreen) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    val yesNo = listOf("ON", "OFF")
    @Composable
    fun switch(label: String, key: String, on: Boolean, note: String? = null) = SettingChoiceRow(label, yesNo, if (on) 0 else 1, { onSave(key, if (it == 0) "on" else "off") }, note = note)
    GameSettingsDialog(onDismiss = onDismiss, compact = true) {
        SettingSection("Look")
        Strip("Board", BoardTheme.entries, settings.board, { it.label }, { onSave(ChessSettings.BOARD, it.name) }) { t ->
            Column(Modifier.clip(RoundedCornerShape(6.dp)).border(2.dp, t.frame, RoundedCornerShape(6.dp))) {
                for (r in 0..1) Row { for (c in 0..1) Box(Modifier.size(24.dp).background(if ((r + c) % 2 == 0) t.light else t.dark)) }
            }
        }
        Strip("Pieces", PieceTheme.entries, settings.pieces, { it.label }, { onSave(ChessSettings.PIECES, it.name) }) { t ->
            Row(Modifier.clip(RoundedCornerShape(6.dp)).background(settings.board.light)) {
                Image(painterResource(t.picture(PieceKind.Knight, ChessSide.White)), null, Modifier.background(settings.board.dark).size(42.dp))
                Image(painterResource(t.picture(PieceKind.Queen, ChessSide.Black)), null, Modifier.size(42.dp))
            }
        }
        SettingChoiceRow("At the bottom of the board", ChessView.entries.map { it.label }, settings.view.ordinal, { onSave(ChessSettings.VIEW, ChessView.entries[it].name) }, note = "With friends it is always your own side")
        switch("Moving pieces slide", ChessSettings.ANIMATE, settings.animate)
        switch("Show legal moves", ChessSettings.SHOW_MOVES, settings.showMoves)
        switch("Show the last move", ChessSettings.SHOW_LAST, settings.showLast)
        SettingSection("Sound")
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume), onSound = { onSave("sound", if (it) "on" else "off") }, onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); sound.preview(Sfx.ChessMove, volume) }, haptics = LocalAppSettings.current.haptics, onHaptics = onHaptics,
        )
        SettingSection("New games start with")
        Strip("Default difficulty", ChessLevel.entries, settings.level, { it.label }, { onSave(ChessSettings.LEVEL, it.name) })
        Strip("Default timer", ChessTime.entries, settings.time, { it.label }, { onSave(ChessSettings.TIME, it.name) })
        SettingSection("More")
        SettingLinkRow("How to play") { onOpen(ChessScreen.Help) }
        SettingLinkRow("About the engine and its licence") { onOpen(ChessScreen.Engine) }
        SettingLinkRow("Reset Chess") { resetting = true }
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text("Reset Chess?") },
        text = { Text("This clears Chess's statistics, past games and options. Your name, any game in progress and the other games stay as they are.") },
        confirmButton = { TextButton(onClick = { resetting = false; onReset() }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
    )
}

/** A setting with many choices, as a row to swipe through. */
@Composable
private fun <T> Strip(title: String, all: List<T>, chosen: T, label: (T) -> String, onPick: (T) -> Unit, picture: (@Composable (T) -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(title, color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(label(chosen), color = CarromGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in all) {
                val on = item == chosen
                Column(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) CarromGold.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.3f)).border(if (on) 2.dp else 1.dp, if (on) CarromGold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                        .selectable(selected = on, role = Role.RadioButton) { onPick(item) }.semantics { contentDescription = "$title: ${label(item)}" }.padding(horizontal = 12.dp, vertical = if (picture == null) 11.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    picture?.invoke(item)
                    Text(label(item), color = if (on) CarromGold else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}
