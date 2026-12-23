package com.akagames.app.games.hazari

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.AppContainer
import com.akagames.app.data.SavedGame
import com.akagames.app.games.spades.CardBackColor
import com.akagames.app.games.spades.CardStyle
import com.akagames.app.games.spades.Gold
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.SpadesPlayers
import com.akagames.app.games.spades.AvatarDialog
import com.akagames.app.games.spades.AvatarLabels
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.TableBackdrop
import com.akagames.app.games.spades.TableBackground
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SettingSliderRow
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import java.util.UUID

/** Keeps the match in progress with the game's options (see [SavedGame]), from a scope that outlives the screen. */
class HazariPrefsSaver(private val container: AppContainer) : HazariSaver {
    override fun save(values: Map<String, String>, about: String) {
        container.background.launch { SavedGame.save(container.gamePrefs, HazariGame.ID, values, about) }
    }

    override fun clear() {
        container.background.launch { SavedGame.clear(container.gamePrefs, HazariGame.ID) }
    }
}

object HazariGame {
    const val ID = "hazari"

    private enum class Page { Home, Setup }
    private enum class Sheet { Menu, Settings, Scoreboard, HowTo, Rules, Leave, NewGame, Rounds }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val container = appContainer()
        val prefs by rememberGamePrefs(ID)
        val map = prefs ?: emptyMap()
        val settings = HazariSettings.from(map)
        val text = remember(settings.language) { HazariText(settings.language) }
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            container.background.launch { container.gamePrefs.set(ID, key, value) }
        }
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        val haptics = rememberGameHaptics()
        val haptic = LocalAppSettings.current.haptics

        val vm = gameViewModel { c -> HazariViewModel(c.records, c.random, HazariPrefsSaver(c)) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val context = LocalContext.current.applicationContext
        val friends = gameViewModel { c -> HazariFriendsViewModel(c.records, c.random, HazariDiscovery(context)) }
        val friendsUi by friends.friends.collectAsStateWithLifecycle()
        val friendsTable by friends.ui.collectAsStateWithLifecycle()

        LaunchedEffect(settings.speed) {
            vm.setTiming(settings.speed.timing())
            friends.setTiming(settings.speed.timing())
        }
        LaunchedEffect(settings.sort, settings.autoArrange) {
            for (m in listOf<HazariSeatModel>(vm, friends)) {
                m.sortPreference = settings.sort
                m.autoArrangePreference = settings.autoArrange
            }
        }
        LaunchedEffect(settings.autoPlay) {
            vm.autoPlayMine = settings.autoPlay
            vm.refresh()
        }
        val you = SpadesPlayers.you(settings.name.ifBlank { text.you }, settings.avatar)
        LaunchedEffect(you) { vm.updateYou(you) }
        val newFriendId = rememberSaveable { UUID.randomUUID().toString() }
        if (prefs != null && map[HazariSettings.FRIEND_ID] == null) LaunchedEffect(Unit) { save(HazariSettings.FRIEND_ID, newFriendId) }

        var page by rememberSaveable { mutableStateOf(Page.Home) }
        var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
        val savedText = map[SavedGame.KEY]
        val savedAbout = map[SavedGame.ABOUT]

        fun newMatch() {
            vm.start(you, vm.pickOpponents(), settings.level, settings.target, settings.arrangeSeconds, settings.rules)
        }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = text.howTo + text.rules,
            roundActive = false,
            result = null,
            onRestart = {},
            onExit = onExit,
            fullBleed = true,
            topBar = {},
        ) { _ ->
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
                LocalHazariText provides text,
            ) {
                Box(Modifier.fillMaxSize()) {
                    TableBackdrop(settings.background, Modifier.fillMaxSize())
                    when {
                        friendsUi.step != FriendsStep.Off -> {
                            HazariSounds(friendsTable.game, sound, haptics)
                            HazariFriendsScreen(
                                vm = friends,
                                friends = friendsUi,
                                table = friendsTable,
                                settings = settings,
                                text = text,
                                you = you,
                                friendId = map[HazariSettings.FRIEND_ID] ?: newFriendId,
                                onSave = ::save,
                                onSettings = { sheet = Sheet.Settings },
                                onScoreboard = { sheet = Sheet.Scoreboard },
                                onHowTo = { sheet = Sheet.HowTo },
                                onRules = { sheet = Sheet.Rules },
                                onExit = onExit,
                            )
                        }
                        ui.game != null -> {
                            HazariSounds(ui.game, sound, haptics)
                            BackHandler(enabled = sheet == null) { sheet = Sheet.Menu }
                            HazariTableHost(
                                ui = ui,
                                settings = settings,
                                actions = vm,
                                text = text,
                                onMenu = { sheet = Sheet.Menu },
                                onScoreboard = { sheet = Sheet.Scoreboard },
                                onNext = vm::nextDeal,
                                onPlayAgain = ::newMatch,
                                onBack = { vm.leaveMatch(); onExit() },
                            )
                        }
                        page == Page.Setup -> {
                            BackHandler { page = Page.Home }
                            ComputerSetup(
                                settings = settings,
                                text = text,
                                haptics = haptic,
                                onSave = ::save,
                                onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                                onBack = { page = Page.Home },
                                onStart = { newMatch(); page = Page.Home },
                            )
                        }
                        else -> HazariHome(
                            text = text,
                            canResume = savedText != null,
                            resumeAbout = savedAbout,
                            onBack = onExit,
                            onResume = {
                                val ok = savedText != null && vm.resume(SavedGame.read(savedText), you)
                                if (!ok) HazariPrefsSaver(container).clear()
                            },
                            onComputer = { page = Page.Setup },
                            onFriends = { friends.open() },
                            onHowTo = { sheet = Sheet.HowTo },
                            onRules = { sheet = Sheet.Rules },
                            onSettings = { sheet = Sheet.Settings },
                        )
                    }
                }

                when (sheet) {
                    Sheet.Menu -> HazariMenuDialog(
                        text = text,
                        onResume = { sheet = null },
                        onScoreboard = { sheet = Sheet.Scoreboard },
                        onRounds = { sheet = Sheet.Rounds },
                        onSettings = { sheet = Sheet.Settings },
                        onHowTo = { sheet = Sheet.HowTo },
                        onRules = { sheet = Sheet.Rules },
                        onNewGame = { sheet = Sheet.NewGame },
                        onLeave = { sheet = Sheet.Leave },
                        leaveLabel = text.leave,
                    )
                    Sheet.Scoreboard -> ScoreboardDialog(if (friendsUi.step != FriendsStep.Off) friendsTable else ui, text) { sheet = null }
                    Sheet.Settings -> HazariSettingsDialog(
                        settings = settings,
                        text = text,
                        haptics = haptic,
                        onSave = ::save,
                        onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                        onPreview = { v -> sound.preview(Sfx.TrickWin, v) },
                        onDismiss = { sheet = null },
                    )
                    Sheet.Rounds -> ui.game?.let { PlayedRoundsDialog(it, ui, settings, text) { sheet = null } }
                    Sheet.HowTo -> TextSheet(text.howToPlay, text.howTo + text.friendsGuide, text) { sheet = null }
                    Sheet.Rules -> TextSheet(text.gameRules, text.rules, text) { sheet = null }
                    Sheet.Leave -> ConfirmDialog(text.leave, text.leaveConfirm, text, onConfirm = { sheet = null; vm.leaveMatch() }, onDismiss = { sheet = null })
                    Sheet.NewGame -> ConfirmDialog(text.newGame, text.newGameConfirm, text, onConfirm = { sheet = null; newMatch() }, onDismiss = { sheet = null })
                    null -> Unit
                }
            }
        }
    }
}

/**
 * The table for the current phase: arranging, the four rounds, the deal's results over the table,
 * and the match result at the end. Shared by games against the computer and with friends.
 */
@Composable
internal fun HazariTableHost(
    ui: HazariUiState,
    settings: HazariSettings,
    actions: HazariActions,
    text: HazariText,
    onMenu: () -> Unit,
    onScoreboard: () -> Unit,
    onNext: (() -> Unit)?,
    onPlayAgain: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val game = ui.game ?: return
    val animate = settings.speed.animated && !LocalReducedMotion.current
    var reviewing by remember { mutableStateOf(false) }
    val onReview = { reviewing = true }
    if (reviewing) PlayedRoundsDialog(game, ui, settings, text) { reviewing = false }
    Box(Modifier.fillMaxSize()) {
        if (game.phase == HazariPhase.Arranging) {
            ArrangeView(ui, settings, actions, text, onMenu)
        } else {
            PlayView(ui, settings, actions, text, onMenu, onScoreboard, onReview)
        }
        if (game.phase == HazariPhase.DealOver) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).zIndex(6f).blockTouches().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) { DealSummary(ui, text, if (ui.canDeal) onNext else null, onReview) }
        }
        if (game.phase == HazariPhase.MatchOver) {
            MatchResult(ui, text, animate, onPlayAgain, onBack, onReview, Modifier.zIndex(7f))
        }
    }
}

/** Sounds and a buzz for what changed at the table. */
@Composable
internal fun HazariSounds(game: HazariState?, sound: GameSound, haptics: GameHaptics) {
    val last = remember { arrayOfNulls<HazariState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = game
        if (before == null || game == null || before === game) return@SideEffect
        hazariSounds(before, game).forEach(sound::play)
        if (game.phase == HazariPhase.MatchOver && before.phase != HazariPhase.MatchOver) haptics.result()
        if (game.roundWinner == 0 && before.roundWinner == null) haptics.tick()
    }
}

/** The sounds for the change from [b] to [a]. */
internal fun hazariSounds(b: HazariState, a: HazariState): List<Sfx> = buildList {
    if (a.dealNumber != b.dealNumber) { add(Sfx.Deal); return@buildList }
    if (!b.locked[0] && a.locked[0]) add(Sfx.Bid)
    if (a.table.size > b.table.size) add(Sfx.CardPlay)
    if (a.roundWinner != null && b.roundWinner == null) add(if (a.roundWinner == 0) Sfx.TrickWin else Sfx.TrickLose)
    if (a.phase == HazariPhase.DealOver && b.phase != HazariPhase.DealOver) {
        val pts = a.lastDeal?.points
        add(if (pts != null && pts[0] == pts.max()) Sfx.HandWin else Sfx.HandLose)
    }
    if (a.phase == HazariPhase.MatchOver && b.phase != HazariPhase.MatchOver) add(if (0 in a.winners) Sfx.GameWin else Sfx.GameOver)
    if (HazariRules.canPlay(a, 0) && !HazariRules.canPlay(b, 0)) add(Sfx.YourTurn)
}

// ---------------------------------------------------------------------------------------------
// Hazari's home page
// ---------------------------------------------------------------------------------------------

@Composable
private fun HazariHome(
    text: HazariText,
    canResume: Boolean,
    resumeAbout: String?,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onComputer: () -> Unit,
    onFriends: () -> Unit,
    onHowTo: () -> Unit,
    onRules: () -> Unit,
    onSettings: () -> Unit,
) {
    Box(Modifier.fillMaxSize().testTag("hazari_home")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            HeroCards()
            Spacer(Modifier.height(14.dp))
            Text(
                if (text.bangla) "হাজারী" else "Hazari",
                color = Gold,
                fontWeight = FontWeight.ExtraBold,
                fontSize = tableSp(40.dp),
                modifier = Modifier.semantics { heading() },
            )
            Text(if (text.bangla) "Hazari" else text.subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = tableSp(20.dp), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(text.tagline, color = Color.White.copy(alpha = 0.8f), fontSize = tableSp(14.dp), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
            Spacer(Modifier.height(22.dp))
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (canResume) {
                    BigButton(text.resumeGame, true, onResume, Modifier.fillMaxWidth().testTag("hazari_resume"))
                    resumeAbout?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = tableSp(12.dp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
                BigButton(text.playComputer, true, onComputer, Modifier.fillMaxWidth().testTag("hazari_play_computer"), gold = true)
                MenuButton(text.playFriends, Icons.Filled.Groups, onFriends, Modifier.fillMaxWidth().testTag("hazari_play_friends"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolButton(text.gameRules, Icons.AutoMirrored.Filled.MenuBook, true, onRules, Modifier.weight(1f).heightIn(min = 56.dp), tag = "hazari_rules")
                    ToolButton(text.settings, Icons.Filled.Settings, true, onSettings, Modifier.weight(1f).heightIn(min = 56.dp), tag = "hazari_settings")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, text.backToGames, onBack)
            Spacer(Modifier.weight(1f))
            Box(Modifier.testTag("hazari_how_to")) { RoundIconButton(null, text.howToPlay, onHowTo, text = "?") }
        }
    }
}

/** Three aces fanned out, the picture at the top of Hazari's home page. */
@Composable
private fun HeroCards() {
    val cards = listOf("H14", "S14", "D14").map { HazariDeck.parse(it)!! }
    Box(Modifier.size(200.dp, 120.dp), contentAlignment = Alignment.BottomCenter) {
        cards.forEachIndexed { i, card ->
            HzCard(
                card,
                72.dp,
                CardStyle.Classic,
                Modifier.offset(x = (i - 1) * 44.dp, y = if (i == 1) (-6).dp else 4.dp).graphicsLayer {
                    rotationZ = (i - 1) * 14f
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                },
                highlight = i == 1,
            )
        }
    }
}

@Composable
internal fun MenuButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .heightIn(min = 52.dp)
            .tablePanel(RoundedCornerShape(12.dp), 1.dp, Gold.copy(alpha = 0.6f))
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Gold)
        Spacer(Modifier.width(10.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(17.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Setting up a game against the computer
// ---------------------------------------------------------------------------------------------

/**
 * Your picture and name, as the other players see them. Tapping the picture picks a photo from
 * the phone, one of the drawn faces, or none (the same choices as in Spades).
 */
@Composable
internal fun YourProfile(settings: HazariSettings, text: HazariText, onSave: (String, String) -> Unit, nameTag: String, modifier: Modifier = Modifier) {
    var name by rememberSaveable { mutableStateOf(settings.name) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = text.changePicture) { picking = true }
                .semantics { contentDescription = text.changePicture }
                .testTag("hazari_picture"),
        ) {
            Portrait(SpadesPlayers.you(settings.name.ifBlank { text.you }, settings.avatar), 64.dp, Gold, 2.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(2.dp).size(22.dp).clip(RoundedCornerShape(50)).background(Gold),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color(0xFF1B1B1B), modifier = Modifier.size(14.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { v ->
                name = v.take(HazariSettings.MAX_NAME)
                onSave(HazariSettings.NAME, name.trim())
            },
            label = { Text(text.yourName) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Gold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
                focusedLabelColor = Gold,
                unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
                cursorColor = Gold,
            ),
            modifier = Modifier.weight(1f).testTag(nameTag),
        )
    }
    if (picking) {
        AvatarDialog(
            current = settings.avatar,
            onPick = { avatar -> onSave(HazariSettings.AVATAR, avatar); picking = false },
            onDismiss = { picking = false },
            labels = AvatarLabels(text.yourPicture, text.choosePhoto, text.cancel, text.noPicture, text::faceOf),
        )
    }
}

@Composable
private fun ComputerSetup(
    settings: HazariSettings,
    text: HazariText,
    haptics: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    Box(Modifier.fillMaxSize().testTag("hazari_setup")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, text.back, onBack)
                Spacer(Modifier.width(10.dp))
                Text(text.playComputer, color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(20.dp), modifier = Modifier.semantics { heading() })
            }
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().tablePanel(RoundedCornerShape(14.dp), 1.dp, Gold.copy(alpha = 0.4f)).padding(vertical = 8.dp),
            ) {
                YourProfile(settings, text, onSave, nameTag = "hazari_name", Modifier.padding(horizontal = 16.dp))
                SettingSection(text.difficulty)
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (l in HazariLevel.entries) {
                        val on = settings.level == l
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Gold.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.3f))
                                .border(if (on) 2.dp else 1.dp, if (on) Gold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                                .selectable(selected = on, role = Role.RadioButton) { onSave(HazariSettings.LEVEL, l.name) }
                                .testTag("hazari_level_${l.name}")
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("★".repeat(l.ordinal + 1), color = Gold, fontSize = 16.sp, modifier = Modifier.width(48.dp))
                            Column {
                                Text(text.level(l), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(text.levelNote(l), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                SettingChoiceRow(text.winningScore, HazariRules.TARGETS.map { text.n(it) }, HazariRules.TARGETS.indexOf(settings.target), {
                    onSave(HazariSettings.TARGET, HazariRules.TARGETS[it].toString())
                })
                SettingChoiceRow(text.arrangeTime, HazariSettings.ARRANGE_CHOICES.map { text.seconds(it) }, HazariSettings.ARRANGE_CHOICES.indexOf(settings.arrangeSeconds), {
                    onSave(HazariSettings.ARRANGE, HazariSettings.ARRANGE_CHOICES[it].toString())
                })
                SettingChoiceRow(text.soundEffects, listOf(text.on, text.off), if (settings.sound.on) 0 else 1, { onSave("sound", if (it == 0) "on" else "off") })
                SettingChoiceRow(text.vibration, listOf(text.on, text.off), if (haptics) 0 else 1, { onHaptics(it == 0) })
                SettingChoiceRow(text.animationSpeed, HazariSpeed.entries.map { text.speed(it) }, settings.speed.ordinal, { onSave(HazariSettings.SPEED, HazariSpeed.entries[it].name) })
                Spacer(Modifier.height(10.dp))
                BigButton(text.startGame, true, onStart, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("hazari_start"), gold = true)
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Settings, rules and confirmations
// ---------------------------------------------------------------------------------------------

@Composable
internal fun HazariSettingsDialog(
    settings: HazariSettings,
    text: HazariText,
    haptics: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    fun flag(key: String, on: Boolean) = onSave(key, if (on) "on" else "off")
    val onOff = listOf(text.on, text.off)
    GameSettingsDialog(onDismiss = onDismiss, title = text.settings, compact = true) {
        SettingSection(text.gameplay)
        SettingChoiceRow(text.language, listOf("English", "বাংলা"), settings.language.ordinal, { onSave(HazariSettings.LANGUAGE, HazariLanguage.entries[it].name) })
        SettingChoiceRow(text.difficulty, HazariLevel.entries.map { text.level(it) }, settings.level.ordinal, { onSave(HazariSettings.LEVEL, HazariLevel.entries[it].name) })
        SettingChoiceRow(text.animationSpeed, HazariSpeed.entries.map { text.speed(it) }, settings.speed.ordinal, { onSave(HazariSettings.SPEED, HazariSpeed.entries[it].name) })
        SettingChoiceRow(text.arrangeTime, HazariSettings.ARRANGE_CHOICES.map { text.seconds(it) }, HazariSettings.ARRANGE_CHOICES.indexOf(settings.arrangeSeconds), {
            onSave(HazariSettings.ARRANGE, HazariSettings.ARRANGE_CHOICES[it].toString())
        })
        SettingChoiceRow(text.cardSorting, HazariSort.entries.map { text.sortLabel(it) }, settings.sort.ordinal, { onSave(HazariSettings.SORT, HazariSort.entries[it].name) })
        SettingChoiceRow(text.autoArrangeHelp, onOff, if (settings.autoArrange) 0 else 1, { flag(HazariSettings.AUTO_ARRANGE, it == 0) }, note = text.autoArrangeNote)
        SettingChoiceRow(text.hints, onOff, if (settings.hints) 0 else 1, { flag(HazariSettings.HINTS, it == 0) })
        SettingChoiceRow(text.autoPlay, onOff, if (settings.autoPlay) 0 else 1, { flag(HazariSettings.AUTO_PLAY, it == 0) })

        SettingSection(text.customRules)
        val r = settings.rules
        fun rule(change: HazariRuleSet) = onSave(HazariSettings.RULES, change.encode())
        Text(
            text.customRulesNote,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("hazari_custom_rules"),
        )
        SettingChoiceRow(text.winningScore, HazariRules.TARGETS.map { text.n(it) }, HazariRules.TARGETS.indexOf(settings.target), {
            onSave(HazariSettings.TARGET, HazariRules.TARGETS[it].toString())
        })
        SettingChoiceRow(text.tieRule, listOf(text.tieLast, text.tieFirst), if (r.firstWinsTie) 1 else 0, { rule(r.copy(firstWinsTie = it == 1)) }, stacked = true)
        SettingChoiceRow(text.aceRun, listOf(text.aceHigh, text.aceLow), if (r.lowAceRun) 1 else 0, { rule(r.copy(lowAceRun = it == 1)) }, stacked = true)
        SettingChoiceRow(text.groupOrder, listOf(text.strongestFirst, text.anyOrder), if (r.freeOrder) 1 else 0, { rule(r.copy(freeOrder = it == 1)) }, stacked = true)
        SettingChoiceRow(text.firstLeader, listOf(text.afterDealer, text.randomPlayer), if (r.randomLeader) 1 else 0, { rule(r.copy(randomLeader = it == 1)) }, stacked = true)
        SettingChoiceRow(text.direction, listOf(text.counterClockwise, text.clockwise), if (r.clockwise) 1 else 0, { rule(r.copy(clockwise = it == 1)) }, stacked = true)
        if (!r.standard) SettingLinkRow(text.standardRules, { rule(HazariRuleSet.STANDARD) })

        SettingSection(text.groupPriority)
        GroupPriorityRows(r, text, ::rule)

        SettingSection(text.look)
        SettingChoiceRow(text.tableTheme, TableBackground.entries.map { it.label }, settings.background.ordinal, { onSave(HazariSettings.BACKGROUND, TableBackground.entries[it].name) })
        SettingChoiceRow(text.cardBack, CardBackColor.entries.map { it.label }, settings.cardBack.ordinal, { onSave(HazariSettings.CARD_BACK, CardBackColor.entries[it].name) })
        SettingChoiceRow(text.cardStyle, CardStyle.entries.map { it.label }, settings.cardStyle.ordinal, { onSave(HazariSettings.CARD_STYLE, CardStyle.entries[it].name) })

        SettingSection(text.sound)
        SettingChoiceRow(text.soundEffects, onOff, if (settings.sound.on) 0 else 1, { onSave("sound", if (it == 0) "on" else "off") })
        SettingSliderRow(text.volume, volume, enabled = settings.sound.on, onChange = { volume = it }, onChangeFinished = { onSave("volume", volume.toString()); onPreview(volume) })
        SettingChoiceRow(text.vibration, onOff, if (haptics) 0 else 1, { onHaptics(it == 0) })
    }
}

/** The six combinations from strongest to weakest, each with arrows to move it up or down the order. */
@Composable
private fun GroupPriorityRows(rules: HazariRuleSet, text: HazariText, onChange: (HazariRuleSet) -> Unit) {
    Text(
        text.groupPriorityNote,
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("hazari_priority"),
    )
    rules.order.forEachIndexed { i, combo ->
        val label = comboLabel(combo)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) {}.testTag("hazari_priority_${i + 1}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text.n(i + 1), color = Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.width(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    ComboChip(combo, size = 10.dp)
                    Text(text.comboNote(combo), color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                }
            }
            IconButton(onClick = { onChange(rules.moved(combo, -1)) }, enabled = i > 0, colors = priorityArrows(), modifier = Modifier.testTag("hazari_up_${combo.name}")) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = text.moveUp(label))
            }
            IconButton(onClick = { onChange(rules.moved(combo, 1)) }, enabled = i < rules.order.lastIndex, colors = priorityArrows(), modifier = Modifier.testTag("hazari_down_${combo.name}")) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = text.moveDown(label))
            }
        }
    }
    if (rules.order != HazariRuleSet.STANDARD_ORDER) {
        SettingLinkRow(text.standardOrder, { onChange(rules.copy(order = HazariRuleSet.STANDARD_ORDER)) })
    }
}

@Composable
private fun priorityArrows() = IconButtonDefaults.iconButtonColors(contentColor = Gold, disabledContentColor = Color.White.copy(alpha = 0.2f))

/** A scrollable sheet of rules: "# " lines are headings, "1. " lines numbered steps. */
@Composable
internal fun TextSheet(title: String, lines: List<String>, text: HazariText, onDismiss: () -> Unit) {
    GameSettingsDialog(onDismiss = onDismiss, title = title) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("hazari_text_sheet"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (line in lines) {
                when {
                    line.startsWith("# ") -> Text(
                        line.removePrefix("# "),
                        color = Gold,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    Regex("""^\d\. """).containsMatchIn(line) -> Row {
                        Text(text.n(line.substringBefore('.').toInt()) + ".  ", color = Gold, fontSize = 14.sp)
                        Text(line.substringAfter(". "), color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, lineHeight = 19.sp)
                    }
                    else -> Row {
                        Text("•  ", color = Gold, fontSize = 14.sp)
                        Text(line, color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(title: String, message: String, text: HazariText, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("hazari_confirm")) { Text(title) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(text.cancel) } },
    )
}
