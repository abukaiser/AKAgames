package com.akagames.app.games.spades

import com.akagames.app.theme.stylePanel
import com.akagames.app.theme.darkLook
import com.akagames.app.theme.InterfaceStyle
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.composed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.NumberStyle
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameSave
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
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

object SpadesGame {
    const val ID = "spades"

    /** The rules of the game itself, for both How to play screens. */
    val gameRules = listOf(
        "Each hand, everyone bids how many of the 13 tricks they expect to win. Bid Nil to try to win none.",
        "Follow the suit that was led if you can. Otherwise play any card; spades are trump and beat every other suit.",
        "Spades can't be led until one has been played on another suit, unless you hold only spades (Rule settings can turn this off).",
        "Make your team's bid: 10 points per trick bid, plus 1 per extra trick (a bag). Miss it: lose 10 per trick bid.",
        "Every 10 bags costs 100 points. Nil scores 100 if you win no tricks and loses 100 if you win any.",
        "The first team to reach the target wins; a team at −200 loses.",
    )

    /** The guide to playing with friends: what you need, hosting, joining, playing and what to do when it doesn't connect. */
    val friendsGuide = listOf(
        "# Play with friends: what you need",
        "2 to 4 Android phones, each with AKAgames. Everyone needs the same version: on each phone, tap ⋮ › Updates › Check for updates.",
        "All the phones on the same Wi-Fi. No Wi-Fi? The host turns on their phone's hotspot (in the phone's Settings) and the others connect to it. Mobile data isn't used.",
        "# Host a table",
        "1. On the player selection, tap Play with friends.",
        "2. Check your name under Playing as; tap it to change it. Your friends see this name.",
        "3. Tap HOST A TABLE. Your table's address appears at the top, for example 192.168.1.20.",
        "4. Optional: tap Rule settings to choose the points to play to and the house rules, before you start.",
        "5. As friends join, their names appear under \"Joined, waiting for a seat\".",
        "6. Tap Change on a seat and choose Seat and their name. The seat at the top is your partner, opposite you; the seats left and right are your opponents. Change also moves a seated friend, gives the seat to a computer player, or leaves it empty.",
        "7. Tap START. Empty seats get computer players, so 2 or 3 people can play too.",
        "# Join a table",
        "1. On the player selection, tap Play with friends, and check your name under Playing as.",
        "2. Tap JOIN A TABLE.",
        "3. Tap the host's table under Tables nearby. Not listed? Type the address shown on the host's screen and tap JOIN.",
        "4. Wait while the host seats you and starts the game.",
        "# Playing together",
        "Every phone shows its own player at the bottom, with only its own cards, and its partner at the top. Bid and play when your name is lit in gold.",
        "Your picture: tap Picture on your seat (on the player selection, or YOU at a table) and choose a photo from your phone, one of the drawn faces, or none. It is your picture in Hazari, Carrom and Chess too. Everyone at the table sees it, and it changes for them as soon as you pick another.",
        "The host taps CONTINUE to deal each new hand. At the end of a game, the host chooses Rematch (same seats) or Lobby.",
        "There's no Undo when playing with friends. Speech bubbles only come from computer players.",
        "To stop, open Menu: a friend taps Leave the table; the host taps Close the table, which ends it for everyone.",
        "# If something goes wrong",
        "The table isn't listed: type the address from the host's screen instead. Some routers stop phones from finding each other; the host's hotspot always works.",
        "\"Couldn't reach the table\": check that everyone is on the same Wi-Fi. Guest and public Wi-Fi networks often keep phones apart; use the host's hotspot.",
        "\"Update AKAgames to join\": the phones have different versions. Update them all with Check for updates.",
        "Connection lost: keep AKAgames open. The phone reconnects by itself, and a computer player plays your seat until you're back.",
        "The host's phone runs the table: if the host closes AKAgames, the game ends for everyone. The screen stays on during a game so phones don't drop off the Wi-Fi.",
    )

    /** How to play on the player selection and at the table against the computer. */
    val rules = listOf(
        "# Playing against the computer",
        "Pick your partner (North) and your two opponents (West and East) on the player selection screen. More stars mean a stronger player.",
    ) + gameRules + listOf(
        "Undo takes back your last bid or card. Menu has the settings (table, cards, computer players), stats and a new game.",
    ) + friendsGuide

    private enum class Sheet { Menu, Settings, Stats, Rules, Name, Picture }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { c ->
            SpadesViewModel(c.records, c.random, stats = { players, youWon ->
                val saved = c.gamePrefs.prefs(ID).first()[SpadesSettings.STATS]
                c.gamePrefs.set(ID, SpadesSettings.STATS, SpadesStats.format(SpadesStats.record(SpadesStats.parse(saved), players, youWon)))
            })
        }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        val prefs by rememberGamePrefs(ID)
        val map = prefs ?: emptyMap()
        val settings = SpadesSettings.from(map)
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        LaunchedEffect(settings.speed) { vm.setSpeed(settings.speed.thinkMillis, settings.speed.trickMillis) }
        LaunchedEffect(settings.cpu) { vm.setCpu(settings.cpu) }

        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)

        // Playing with friends on the same Wi-Fi has its own screens and table.
        val context = LocalContext.current.applicationContext
        val friends = gameViewModel { c -> SpadesFriendsViewModel(c.records, c.random, SpadesDiscovery(context)) }
        val friendsUi by friends.state.collectAsStateWithLifecycle()
        LaunchedEffect(settings.speed) { friends.setSpeed(settings.speed.thinkMillis, settings.speed.trickMillis) }
        val newFriendId = rememberSaveable { UUID.randomUUID().toString() }
        if (prefs != null && map[SpadesSettings.FRIEND_ID] == null) {
            LaunchedEffect(Unit) { save(SpadesSettings.FRIEND_ID, newFriendId) }
        }
        if (friendsUi.step != FriendsStep.Off) {
            friendsUi.table?.let { SpadesSoundEffects(it, sound) }
            SpadesFriendsScreen(
                vm = friends,
                ui = friendsUi,
                settings = settings,
                friendId = map[SpadesSettings.FRIEND_ID] ?: newFriendId,
                accent = accent,
                onSave = ::save,
                onSettingsDialog = { dismiss ->
                    SpadesSettingsDialog(
                        settings = settings,
                        haptics = LocalAppSettings.current.haptics,
                        onSave = ::save,
                        onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                        onPreview = { volume -> sound.preview(Sfx.TrickWin, volume) },
                        onDismiss = dismiss,
                    )
                },
            )
            return
        }

        SpadesSoundEffects(ui, sound)
        var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
        var controlsRef by remember { mutableStateOf<GameControls?>(null) }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = !ui.inLobby && game.phase != SpadesPhase.GameOver && (game.handNumber > 1 || game.bids[SpadesRules.YOU] != null),
            result = if (ui.inLobby) null else result(ui),
            onRestart = { vm.restart() },
            onExit = onExit,
            fullBleed = true,
            topBar = { controls -> SideEffect { controlsRef = controls } },
            save = GameSave(ID, auto = true, vm::snapshot),
        ) { _ ->
            val controls = controlsRef
            // Text on the table follows the system font size up to 1.3×, so a large font can't push
            // the panels and cards into each other; the table's description reads it all.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TABLE_FONT_SCALE)),
            ) {
                if (ui.inLobby) {
                    Lobby(
                        settings = settings,
                        onBack = { controls?.requestLeave?.invoke() ?: onExit() },
                        onHelp = { controls?.showHelp?.invoke() },
                        onChange = { i ->
                            val players = settings.players
                            val seated = listOf(players[2], players[1], players[3])
                            val next = SpadesPlayers.next(seated[i].id, seated.map { it.id })
                            save(SpadesSettings.SEATS[i], next.id)
                        },
                        onEditName = { sheet = Sheet.Name },
                        onPicture = { sheet = Sheet.Picture },
                        onPlay = { vm.start(settings.players, settings.target, settings.house) },
                        onRules = { sheet = Sheet.Rules },
                        onStats = { sheet = Sheet.Stats },
                        onSettings = { sheet = Sheet.Settings },
                        onFriends = { friends.open() },
                    )
                } else {
                    Table(ui, settings, vm, onMenu = { sheet = Sheet.Menu })
                }
            }
        }

        // Waits for the options, which hold your name, before offering a saved game.
        if (prefs != null) {
            ContinueSavedGame(ID) { saved ->
                val (game, players) = SpadesSave.read(saved, settings.yourName) ?: return@ContinueSavedGame false
                vm.resume(game, players.mapIndexed { i, p -> if (i == 0) p.copy(avatar = settings.avatar) else p })
                true
            }
        }

        when (sheet) {
            Sheet.Menu -> MenuDialog(
                onSettings = { sheet = Sheet.Settings },
                onStats = { sheet = Sheet.Stats },
                onHelp = { sheet = null; controlsRef?.showHelp?.invoke() },
                onNewGame = { sheet = null; controlsRef?.requestRestart?.invoke() },
                onLobby = { sheet = null; controlsRef?.requestEnd?.invoke { vm.toLobby() } },
                onLeave = { sheet = null; controlsRef?.requestLeave?.invoke() },
                onDismiss = { sheet = null },
            )
            Sheet.Settings -> SpadesSettingsDialog(
                settings = settings,
                haptics = LocalAppSettings.current.haptics,
                onSave = ::save,
                onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                onPreview = { volume -> sound.preview(Sfx.TrickWin, volume) },
                onDismiss = { sheet = null },
            )
            Sheet.Stats -> StatsDialog(SpadesStats.parse(map[SpadesSettings.STATS]), onDismiss = { sheet = null })
            Sheet.Rules -> RuleSettingsDialog(
                settings = settings,
                inGame = !ui.inLobby,
                onSave = ::save,
                onReset = { SpadesSettings.RULE_DEFAULTS.forEach { (k, v) -> save(k, v) } },
                onDismiss = { sheet = null },
            )
            Sheet.Name -> NameDialog(
                current = settings.yourName,
                onSave = { save(SpadesSettings.NAME, it.trim().take(SpadesSettings.MAX_NAME)); sheet = null },
                onDismiss = { sheet = null },
            )
            Sheet.Picture -> AvatarDialog(
                current = settings.avatar,
                onPick = { save(SpadesSettings.AVATAR, it); sheet = null },
                onDismiss = { sheet = null },
            )
            null -> Unit
        }
    }

    private fun result(ui: SpadesUiState): RoundResult? {
        val g = ui.game
        if (g.phase != SpadesPhase.GameOver) return null
        val score = "Final score ${g.scores[0]} to ${g.scores[1]}."
        return if (g.winner == 0) {
            RoundResult(ResultKind.Win, "You and ${ui.name(2)} win!", score + (ui.wins?.let { " Games won: $it." } ?: ""))
        } else {
            RoundResult(ResultKind.Loss, "${ui.name(1)} and ${ui.name(3)} win", score)
        }
    }

    internal fun hint(g: SpadesState, names: List<String> = listOf("You", "West", "North", "East")): String? = when {
        g.phase == SpadesPhase.GameOver -> null
        g.phase == SpadesPhase.HandOver -> "Hand ${g.handNumber} is over."
        g.trickComplete -> "${if (g.trickWinner == SpadesRules.YOU) "You take" else names[g.trickWinner!!] + " takes"} the trick."
        g.phase == SpadesPhase.Bidding && g.turn == SpadesRules.YOU -> "Your bid. Suggested: ${SpadesAi.estimate(g.hands[SpadesRules.YOU]).let { if (it == 0) "Nil" else it }}"
        g.phase == SpadesPhase.Bidding -> "${names[g.turn]} is bidding…"
        g.turn == SpadesRules.YOU -> {
            val led = g.trick.firstOrNull()?.second?.suit
            when {
                led != null && g.hands[0].any { it.suit == led } -> "Your turn: follow ${led.label}."
                led == null && g.house.breakSpades && !g.spadesBroken && g.hands[0].any { it.suit != Suit.Spades } -> "Your lead. Spades aren't broken yet."
                else -> "Your turn: tap a card."
            }
        }
        else -> "${names[g.turn]} is playing…"
    }
}

/** The sounds for what changed on the table. A new deal only shuffles. */
internal fun spadesSounds(before: SpadesUiState, after: SpadesUiState): List<Sfx> = buildList {
    val b = before.game
    val a = after.game
    if (after.inLobby) return@buildList
    if (after.deal != before.deal) {
        add(Sfx.Deal)
        return@buildList
    }
    if (a.bids.count { it != null } > b.bids.count { it != null }) add(Sfx.Bid)
    if (a.trick.size > b.trick.size) add(Sfx.CardPlay)
    if (a.trickComplete && !b.trickComplete) {
        add(if (SpadesRules.team(a.trickWinner ?: 0) == 0) Sfx.TrickWin else Sfx.TrickLose)
    }
    if (a.phase == SpadesPhase.HandOver && b.phase != SpadesPhase.HandOver) {
        val r = a.lastHand
        add(if (r == null || r.points[0] >= r.points[1]) Sfx.HandWin else Sfx.HandLose)
    }
    if (a.phase == SpadesPhase.GameOver && b.phase != SpadesPhase.GameOver) {
        add(if (a.winner == 0) Sfx.GameWin else Sfx.GameOver)
    }
    fun yourTurn(g: SpadesState) = g.turn == SpadesRules.YOU && !g.trickComplete &&
        (g.phase == SpadesPhase.Bidding || g.phase == SpadesPhase.Playing)
    if (yourTurn(a) && !yourTurn(b)) add(Sfx.YourTurn)
}

@Composable
private fun SpadesSoundEffects(ui: SpadesUiState, sound: GameSound) {
    val last = remember { arrayOfNulls<SpadesUiState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = ui
        if (before != null && before !== ui) spadesSounds(before, ui).forEach(sound::play)
    }
}

/** What the computer players say in their speech bubbles. Lines are picked by the state, so they repeat the same way. */
internal object SpadesChatter {
    private val bidLines = listOf("I'll say %d.", "%d, I think.", "Let's call it %d.", "Put me down for %d.")
    private val bigBidLines = listOf("I like these cards. %d!", "Feeling lucky: %d.")
    private val nilLines = listOf("Going Nil. Wish me luck!", "Nil for me this time.")
    private val partnerTrick = listOf("That one's ours!", "Got it, partner.", "One more for the team.")
    private val opponentTrick = listOf("Thank you kindly!", "I'll take that.", "Didn't see that coming?", "Mine, I believe.")

    private fun pick(lines: List<String>, seed: Int) = lines[Math.floorMod(seed, lines.size)]

    /** New speech bubbles, by seat, for the change from [before] to [after]. */
    fun lines(before: SpadesUiState, after: SpadesUiState): Map<Int, String> {
        if (after.inLobby || after.deal != before.deal) return emptyMap()
        val b = before.game
        val a = after.game
        val out = mutableMapOf<Int, String>()
        val seed = a.handNumber * 131 + a.tricksWon.sum() * 17
        for (seat in 1..3) {
            val bid = a.bids[seat]
            if (b.bids[seat] == null && bid != null) {
                out[seat] = when {
                    bid == 0 -> pick(nilLines, seed + seat)
                    bid >= 5 -> pick(bigBidLines, seed + seat).format(bid)
                    else -> pick(bidLines, seed + seat * 7).format(bid)
                }
            }
        }
        if (b.bids[SpadesRules.YOU] == null && a.bids[SpadesRules.YOU] == 0) out[2] = "Nil? I'll cover you!"
        if (a.trickComplete && !b.trickComplete) {
            val w = a.trickWinner ?: 0
            if (w != SpadesRules.YOU && Math.floorMod(seed + w, 3) == 0) {
                out[w] = pick(if (w == 2) partnerTrick else opponentTrick, seed / 3 + w)
            }
        }
        if (a.phase == SpadesPhase.HandOver && b.phase != SpadesPhase.HandOver) {
            val r = a.lastHand
            if (r != null) {
                out[2] = if (r.points[0] >= 0) "Nice work, partner!" else "Shake it off. Next hand's ours."
                out[if (seed % 2 == 0) 1 else 3] = if (r.points[1] < 0) "We'll get you next hand." else "Not bad, not bad at all."
            }
        }
        return out
    }
}

internal val Gold = Color(0xFFF2C94C)
private val Ink = Color(0xFF111827)
private val PanelBg = Color(0xFF081329).copy(alpha = 0.84f)
internal val PanelEdge = Color.White.copy(alpha = 0.2f)

/**
 * A dark panel on the table. Flat keeps the original look; the other interface styles draw it their
 * own way, and a highlighted edge (the player to act, gold buttons) is kept on top.
 */
internal fun Modifier.tablePanel(shape: Shape, width: Dp = 1.dp, edge: Color = PanelEdge): Modifier = composed {
    val look = darkLook()
    if (look.style == InterfaceStyle.Flat) {
        background(PanelBg, shape).border(width, edge, shape)
    } else {
        stylePanel(look, shape, base = PanelBg).then(if (edge != PanelEdge) Modifier.border(width, edge, shape) else Modifier)
    }
}
private val UsColor = Color(0xFF4F8EF7)
private val ThemColor = Color(0xFFE5484D)
/** Dark blue behind the computer players' portraits, grey behind your silhouette. */
internal val PortraitBg = listOf(Color(0xFF3C64A3), Color(0xFF14264B))
internal val YouBg = listOf(Color(0xFF6B7A93), Color(0xFF2D3748))
private val GreenButtonColors = listOf(Color(0xFF34C46A), Color(0xFF16843F))

internal const val TABLE_FONT_SCALE = 1.3f

/** A size taken from the table's own scale (the table already caps the system font scale). */
@Composable
internal fun tableSp(size: Dp): TextUnit = with(LocalDensity.current) { (size * fontScale).toSp() }

private fun bidLabel(bid: Int) = if (bid == 0) "Nil" else bid.toString()

// ---------------------------------------------------------------------------------------------
// Player selection
// ---------------------------------------------------------------------------------------------

/**
 * The player selection: your partner at the top, your opponents left and right, and you at the
 * bottom, each with a portrait, a name, a star rating and a Change button. Difficulty adds up the
 * opponents' stars. PLAY deals; Rule settings, Stats and Settings sit below it.
 */
@Composable
private fun Lobby(
    settings: SpadesSettings,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onChange: (Int) -> Unit,
    onEditName: () -> Unit,
    onPicture: () -> Unit,
    onPlay: () -> Unit,
    onRules: () -> Unit,
    onStats: () -> Unit,
    onSettings: () -> Unit,
    onFriends: () -> Unit = {},
) {
    val players = settings.players
    val difficulty = players[1].stars + players[3].stars
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("spades_lobby")) {
        TableBackdrop(settings.background, Modifier.fillMaxSize())
        // Sized so the whole page fits on the screen without scrolling.
        val face = seatFace(maxWidth, maxHeight, fixed = 350.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to games", onBack)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SPADES", color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(30.dp), letterSpacing = 4.sp, modifier = Modifier.semantics { heading() })
                    Text("PLAYER SELECTION", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), letterSpacing = 2.sp)
                }
                RoundIconButton(null, "How to play", onHelp, text = "?")
            }
            Spacer(Modifier.height(8.dp))
            CrossSeats(
                north = { LobbySeat("PARTNER · NORTH", players[2], face, listOf(SeatButton("Change", "spades_change_north") { onChange(0) })) },
                west = { LobbySeat("WEST", players[1], face, listOf(SeatButton("Change", "spades_change_west") { onChange(1) })) },
                east = { LobbySeat("EAST", players[3], face, listOf(SeatButton("Change", "spades_change_east") { onChange(2) })) },
                south = {
                    LobbySeat(
                        "SOUTH", players[0], face,
                        listOf(SeatButton("Name", "spades_edit_name", "Edit name", Icons.Filled.Edit, onEditName), SeatButton("Picture", "spades_edit_picture", "Change picture", Icons.Filled.PhotoCamera, onPicture)),
                    )
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .tablePanel(RoundedCornerShape(8.dp), 1.dp, PanelEdge)
                    .clip(RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "Difficulty: $difficulty stars" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Difficulty: ", color = Color.White, fontSize = tableSp(15.dp))
                Text("$difficulty × ", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
                Text("★", color = Gold, fontSize = tableSp(17.dp))
            }
            Spacer(Modifier.height(12.dp))
            GreenButton("PLAY", onPlay, Modifier.widthIn(min = 200.dp).testTag("spades_play"), big = true)
            Spacer(Modifier.height(10.dp))
            DarkButton("Play with friends", onFriends, Modifier.widthIn(min = 200.dp).testTag("spades_friends"))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkButton("Rule settings", onRules, Modifier.testTag("spades_rules"))
                DarkButton("Stats", onStats, Modifier.testTag("spades_stats"))
                RoundIconButton(Icons.Filled.Settings, "Game settings", onSettings)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A button under a seat: its [label], test [tag], what it says to a screen reader, and what it does. */
internal class SeatButton(val label: String, val tag: String, val description: String = label, val icon: ImageVector? = null, val onClick: () -> Unit)

/**
 * The seat portraits' size: as big as three seats side by side allow, and small enough that two rows
 * of seats and the [fixed] height of everything else on the page fit without scrolling.
 */
internal fun seatFace(width: Dp, height: Dp, fixed: Dp): Dp {
    val across = (width - 40.dp) / 3 - 48.dp
    val down = (height - fixed - 8.dp) / 2 - 122.dp
    return minOf(across, down, 112.dp).coerceAtLeast(40.dp)
}

/** The four seats as a cross: [north] above [south], with [west] and [east] to the sides, level with the gap between. */
@Composable
internal fun CrossSeats(north: @Composable () -> Unit, west: @Composable () -> Unit, east: @Composable () -> Unit, south: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            north()
            Spacer(Modifier.height(8.dp))
            south()
        }
        Box(Modifier.align(Alignment.CenterStart)) { west() }
        Box(Modifier.align(Alignment.CenterEnd)) { east() }
    }
}

/** A blue button that fills its share of a seat's width. */
@Composable
internal fun SeatButtonBox(b: SeatButton, name: String, modifier: Modifier, compact: Boolean = false) {
    Box(
        modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))))
            .clickable(role = Role.Button, onClick = b.onClick)
            .testTag(b.tag)
            .semantics { contentDescription = "${b.description}: $name" },
        contentAlignment = Alignment.Center,
    ) {
        // On a narrow seat, two buttons show their icons instead of words that would be cut short.
        if (compact && b.icon != null) Icon(b.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        else Text(b.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(13.dp), maxLines = 1)
    }
}

@Composable
private fun LobbySeat(label: String, player: Player, face: Dp, buttons: List<SeatButton>) {
    Column(
        Modifier
            .width(face + 48.dp)
            .tablePanel(RoundedCornerShape(8.dp), 1.dp, PanelEdge)
            .clip(RoundedCornerShape(8.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(10.dp), letterSpacing = 1.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Portrait(player, face)
        Text(player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        if (player.face != null) Stars(player.stars, 14.dp) else Text("Your seat", color = Color.White.copy(alpha = 0.6f), fontSize = tableSp(12.dp))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (b in buttons) SeatButtonBox(b, player.name, Modifier.weight(1f), compact = buttons.size > 1 && face < 76.dp)
        }
    }
}

@Composable
internal fun Portrait(player: Player, size: Dp, ring: Color = Color.White.copy(alpha = 0.7f), ringWidth: Dp = 2.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .border(ringWidth, ring, RoundedCornerShape(8.dp)),
    ) {
        PlayerPicture(player, Color(0xFFC9D1DE), Modifier.fillMaxSize())
    }
}

@Composable
internal fun Stars(count: Int, size: Dp) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "$count stars" }) {
        repeat(5) { i ->
            Text("★", color = if (i < count) Gold else Color.White.copy(alpha = 0.22f), fontSize = tableSp(size), lineHeight = tableSp(size * 1.1f))
        }
    }
}

@Composable
internal fun RoundIconButton(icon: ImageVector?, description: String, onClick: () -> Unit, text: String? = null) {
    Box(
        Modifier
            .size(48.dp)
            .tablePanel(CircleShape, 1.dp, PanelEdge)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White)
        else Text(text.orEmpty(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    }
}

@Composable
internal fun DarkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .tablePanel(RoundedCornerShape(8.dp), 1.dp, Gold.copy(alpha = 0.6f))
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(15.dp), maxLines = 1)
    }
}

@Composable
internal fun GreenButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true, big: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.5f),
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .heightIn(min = if (big) 56.dp else 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(if (enabled) GreenButtonColors else listOf(Color(0xFF4B5563), Color(0xFF374151))))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = tableSp(if (big) 22.dp else 17.dp), letterSpacing = if (big) 3.sp else 0.sp, maxLines = 1) }
}

// ---------------------------------------------------------------------------------------------
// The table
// ---------------------------------------------------------------------------------------------

/** Sizes shared by the parts of the table. */
private class TableMetrics(val w: Dp, val h: Dp) {
    val face = (w * 0.16f).coerceIn(46.dp, 84.dp).coerceAtMost(h * 0.095f)
    val seatW = face + 30.dp
    /** A seat panel: the portrait, the name plate and the bid/won box. */
    val seatH = face + 58.dp
    val scoreW = (w * 0.26f).coerceIn(90.dp, 132.dp)
    // Your cards: large, so they are easy to pick.
    val cardW = minOf((w * 0.2f).coerceIn(58.dp, 112.dp), h * 0.135f)
    val cardH = cardW * CARD_RATIO
    val handArea = cardH * 1.16f + 6.dp
    val youBar = 36.dp
    val trickW = minOf((w * 0.22f).coerceIn(56.dp, 112.dp), h * 0.13f)
    /** The top strip: the partner's panel, and the scores with Undo and Menu under them. */
    val topBlock = maxOf(seatH + 6.dp, 148.dp)
    val trickH = trickW * CARD_RATIO
}

/**
 * The card table: the scores and the Undo and Menu buttons in the top corners, your partner's panel
 * at the top, West and East at the sides, the trick in a cross in the middle and your hand along
 * the bottom, under a bar with your bid and tricks.
 */
@Composable
internal fun Table(ui: SpadesUiState, settings: SpadesSettings, vm: SpadesTableActions, onMenu: () -> Unit) {
    val game = ui.game
    val reduced = LocalReducedMotion.current
    val description = buildString {
        append("Card table. Us ${game.scores[0]}, them ${game.scores[1]}, playing to ${game.target}. ")
        for (seat in 0..3) {
            append("${ui.name(seat)}${if (seat == 2) " (your partner)" else ""}: ")
            append(game.bids[seat]?.let { if (it == 0) "bid nil" else "bid $it" } ?: "no bid yet")
            append(", ${game.tricksWon[seat]} tricks. ")
        }
        if (game.trick.isNotEmpty()) {
            append("On the table: ")
            append(game.trick.joinToString { (seat, c) -> "${ui.name(seat)} ${c.spokenName}" })
            append(".")
        }
    }
    // Speech bubbles: each has a number, so a newer line replaces an older one and each fades on its own.
    var bubbles by remember { mutableStateOf(mapOf<Int, Pair<Int, String>>()) }
    var bubbleCount by remember { mutableIntStateOf(0) }
    val lastUi = remember { arrayOfNulls<SpadesUiState>(1) }
    SideEffect {
        val before = lastUi[0]
        lastUi[0] = ui
        if (before != null && before !== ui && settings.chatter) {
            // Only computer players talk; friends speak for themselves.
            val said = SpadesChatter.lines(before, ui).filterKeys { ui.players[it].face != null }
            if (said.isNotEmpty()) {
                var n = bubbleCount
                bubbles = bubbles + said.mapValues { (_, line) -> (++n) to line }
                bubbleCount = n
            }
        }
    }
    fun dismiss(seat: Int, id: Int) {
        if (bubbles[seat]?.first == id) bubbles = bubbles - seat
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("spades_table")
            .semantics { contentDescription = description },
    ) {
        TableBackdrop(settings.background, Modifier.fillMaxSize())
        val m = TableMetrics(maxWidth, maxHeight)
        val bidding = game.phase == SpadesPhase.Bidding && game.turn == SpadesRules.YOU
        val summary = game.lastHand.takeIf { game.phase == SpadesPhase.HandOver || game.phase == SpadesPhase.GameOver }
        val active = if (!game.trickComplete && (game.phase == SpadesPhase.Bidding || game.phase == SpadesPhase.Playing)) game.turn else -1

        // The trick, in a cross in the middle: each card flies in from its player, the winning card
        // glows, then they all slide to the winner.
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = m.topBlock + 30.dp, bottom = m.handArea + m.youBar)) {
            val mw = maxWidth
            val mh = maxHeight
            val seatAt = listOf(
                Offset2(0.dp, mh / 2 + m.youBar + m.handArea * 0.5f),
                Offset2(-mw / 2 + m.seatW / 2, -mh * 0.06f),
                Offset2(0.dp, -mh / 2 - 30.dp - m.topBlock / 2),
                Offset2(mw / 2 - m.seatW / 2, -mh * 0.06f),
            )
            val trickKey = game.trick.firstOrNull()?.second to game.tricksWon.sum()
            var gathering by remember(trickKey) { mutableStateOf(false) }
            LaunchedEffect(trickKey, game.trickComplete) {
                if (game.trickComplete && !reduced) {
                    delay(vm.trickMillis * 60 / 100)
                    gathering = true
                }
            }
            val slot = listOf(
                Offset2(0.dp, m.trickH * 0.34f),
                Offset2(-m.trickW * 0.66f, -m.trickH * 0.04f),
                Offset2(0.dp, -m.trickH * 0.4f),
                Offset2(m.trickW * 0.66f, m.trickH * 0.02f),
            )
            for ((seat, card) in game.trick) {
                key(card) {
                    TrickCard(
                        card = card,
                        style = settings.cardStyle,
                        from = seatAt[seat],
                        slot = slot[seat],
                        to = seatAt[game.trickWinner ?: seat],
                        rotation = listOf(-3f, 5f, 2f, -6f)[seat],
                        width = m.trickW,
                        height = m.trickH,
                        winning = settings.showWinner && game.trickComplete && game.trickWinner == seat,
                        gathering = gathering,
                        gatherMillis = (vm.trickMillis * 35 / 100).toInt(),
                        reduced = reduced,
                    )
                }
            }
        }

        // The partner at the top, West and East at the sides.
        SeatPanel(ui.players[2], game, 2, m, active == 2, bubbles[2], BubbleSide.Right, ::dismiss, Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
        SeatPanel(ui.players[1], game, 1, m, active == 1, bubbles[1], BubbleSide.Right, ::dismiss, Modifier.align(Alignment.CenterStart).offset(y = -m.h * 0.06f).padding(start = 4.dp))
        SeatPanel(ui.players[3], game, 3, m, active == 3, bubbles[3], BubbleSide.Left, ::dismiss, Modifier.align(Alignment.CenterEnd).offset(y = -m.h * 0.06f).padding(end = 4.dp))

        // The scores, with Undo under ours and Menu under theirs.
        Column(Modifier.align(Alignment.TopStart).padding(6.dp).zIndex(3f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ScorePanel("Our score", game, 0, m.scoreW)
            if (!ui.withFriends) TableButton(Icons.AutoMirrored.Filled.Undo, "Undo", ui.canUndo, m.scoreW, vm::undo)
        }
        Column(Modifier.align(Alignment.TopEnd).padding(6.dp).zIndex(3f), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
            ScorePanel("Their score", game, 1, m.scoreW)
            TableButton(Icons.Filled.Menu, "Menu", true, m.scoreW, onMenu)
        }

        // What's happening, just under the partner's panel.
        if (!bidding && summary == null) {
            SpadesGame.hint(game, ui.players.map { it.name })?.let {
                StatusPill(it, Modifier.align(Alignment.TopCenter).padding(top = m.topBlock + 2.dp, start = 12.dp, end = 12.dp).zIndex(2f))
            }
        }

        // Your bar, then your hand.
        YouBar(ui.players[0], game, active == SpadesRules.YOU, Modifier.align(Alignment.BottomCenter).padding(bottom = m.handArea).height(m.youBar).zIndex(3f))
        Hand(game, ui.deal, m.cardW, settings.cardStyle, reduced, vm::play, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(m.handArea).zIndex(3f))

        // Panels over the table: your bid, and the result of each hand.
        val overlay = Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = m.handArea + m.youBar + 2.dp).zIndex(5f)
        when {
            bidding -> Box(overlay, contentAlignment = Alignment.Center) { BidPanel(game, settings.bidHint, vm) }
            summary != null -> Box(overlay, contentAlignment = Alignment.Center) {
                key(game.handNumber, ui.deal) { HandSummary(game, summary, reduced, vm::nextHand, ui.canContinue) }
            }
        }
    }
}

private data class Offset2(val x: Dp, val y: Dp)

private enum class BubbleSide { Left, Right }

/**
 * A computer player's panel: the portrait (gold-edged on their turn), the name plate, and their
 * stars until they bid, then their bid and tricks won. A speech bubble can pop out beside it.
 */
@Composable
private fun SeatPanel(
    player: Player,
    game: SpadesState,
    seat: Int,
    m: TableMetrics,
    active: Boolean,
    bubble: Pair<Int, String>?,
    side: BubbleSide,
    onBubbleDone: (Int, Int) -> Unit,
    modifier: Modifier,
) {
    val reduced = LocalReducedMotion.current
    val pop = remember { Animatable(1f) }
    val won = game.tricksWon[seat]
    LaunchedEffect(active, won) {
        if (active && !reduced) {
            pop.snapTo(1.08f)
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
    }
    val bid = game.bids[seat]
    Box(modifier.zIndex(if (bubble != null) 4f else 2f)) {
        Column(
            Modifier
                .width(m.seatW)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .tablePanel(RoundedCornerShape(8.dp), if (active) 2.dp else 1.dp, if (active) Gold else PanelEdge)
                .clip(RoundedCornerShape(8.dp))
                .padding(5.dp)
                .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Portrait(player, m.face, if (active) Gold else Color.White.copy(alpha = 0.55f), if (active) 2.dp else 1.dp)
            Text(
                player.name,
                color = if (active) Gold else Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = tableSp(13.dp),
                lineHeight = tableSp(15.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) {
                if (bid == null) {
                    if (player.face != null) Stars(player.stars, 11.dp)
                    else Text("Friend", color = Color.White.copy(alpha = 0.7f), fontSize = tableSp(11.dp), maxLines = 1)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Bid: ${bidLabel(bid)}", color = Color.White, fontSize = tableSp(11.dp), lineHeight = tableSp(13.dp), maxLines = 1, style = NumberStyle)
                        Text("Won: $won", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(11.dp), lineHeight = tableSp(13.dp), maxLines = 1, style = NumberStyle)
                    }
                }
            }
        }
        if (bubble != null) {
            key(bubble.first) {
                SpeechBubble(bubble.second, side, Modifier.align(if (side == BubbleSide.Right) Alignment.TopEnd else Alignment.TopStart))
                LaunchedEffect(Unit) {
                    delay(BUBBLE_MS)
                    onBubbleDone(seat, bubble.first)
                }
            }
        }
    }
}

private const val BUBBLE_MS = 2_600L

/** A white speech bubble that pops out beside a seat without changing the seat's size. */
@Composable
private fun SpeechBubble(text: String, side: BubbleSide, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val pop = remember { Animatable(if (reduced) 1f else 0.3f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f)) }
    val maxW = 150.dp
    Box(
        modifier
            .layout { measurable, _ ->
                val p = measurable.measure(Constraints(maxWidth = maxW.roundToPx()))
                val gap = 4.dp.roundToPx()
                layout(0, 0) { p.place(if (side == BubbleSide.Right) gap else -p.width - gap, 6.dp.roundToPx()) }
            }
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
                transformOrigin = TransformOrigin(if (side == BubbleSide.Right) 0f else 1f, 0.3f)
            }
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.White,
            contentColor = Ink,
            border = BorderStroke(1.dp, Color(0xFF94A3B8)),
            shadowElevation = 4.dp,
        ) {
            Text(text, fontSize = tableSp(12.dp), lineHeight = tableSp(15.dp), fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
        }
    }
}

/** A team's score as "points/bags", with the team's bid and tricks under it. */
@Composable
private fun ScorePanel(title: String, game: SpadesState, team: Int, width: Dp) {
    val score by animateIntAsState(game.scores[team], tween(700), label = "score")
    val color = if (team == 0) UsColor else ThemColor
    Column(
        Modifier
            .width(width)
            .tablePanel(RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .drawBehind { drawRect(color, size = Size(size.width, 3.dp.toPx())) }
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$title $score, ${game.bags[team]} bags" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Color.White.copy(alpha = 0.75f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(11.dp), maxLines = 1)
        Text("$score/${game.bags[team]}", color = Color.White, style = NumberStyle, fontWeight = FontWeight.Bold, fontSize = tableSp(20.dp), lineHeight = tableSp(24.dp), maxLines = 1)
        Text(teamStatus(game, team), color = color.copy(alpha = 0.95f), fontWeight = FontWeight.Medium, fontSize = tableSp(10.dp), maxLines = 1)
    }
}

private fun teamStatus(game: SpadesState, team: Int): String {
    val seats = listOf(team, team + 2)
    val bids = seats.map { game.bids[it] }
    return when (game.phase) {
        SpadesPhase.Bidding -> if (bids.all { it != null }) "Bid ${bids.sumOf { it!! }}" else "Bidding"
        SpadesPhase.GameOver -> if (game.winner == team) "Winner" else "Final"
        else -> "Won ${seats.sumOf { game.tricksWon[it] }} of ${bids.sumOf { it ?: 0 }}"
    }
}

@Composable
private fun TableButton(icon: ImageVector, label: String, enabled: Boolean, width: Dp, onClick: () -> Unit) {
    Row(
        Modifier
            .width(width)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2B4A80), Color(0xFF13274D))))
            .border(1.dp, PanelEdge, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp), maxLines = 1)
    }
}

/** Your bar over your cards: your name, then your bid and tricks won. */
@Composable
private fun YouBar(you: Player, game: SpadesState, active: Boolean, modifier: Modifier) {
    val bid = game.bids[SpadesRules.YOU]
    Row(
        modifier
            .padding(bottom = 4.dp)
            .tablePanel(RoundedCornerShape(8.dp), if (active) 2.dp else 1.dp, if (active) Gold else PanelEdge)
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(you.name, color = if (active) Gold else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), maxLines = 1)
        Text("Bid: ${bid?.let { bidLabel(it) } ?: "–"}", color = Color.White, fontSize = tableSp(14.dp), maxLines = 1, style = NumberStyle)
        Text("Won: ${game.tricksWon[SpadesRules.YOU]}", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp), maxLines = 1, style = NumberStyle)
    }
}

@Composable
private fun BoxScope.TrickCard(
    card: Card,
    style: CardStyle,
    from: Offset2,
    slot: Offset2,
    to: Offset2,
    rotation: Float,
    width: Dp,
    height: Dp,
    winning: Boolean,
    gathering: Boolean,
    gatherMillis: Int,
    reduced: Boolean,
) {
    val fly = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { fly.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
    val gather = remember { Animatable(0f) }
    LaunchedEffect(gathering) {
        if (gathering) gather.animateTo(1f, tween(gatherMillis.coerceAtLeast(120), easing = FastOutLinearInEasing))
    }
    val pulse by animateFloatAsState(if (winning && !reduced) 1.08f else 1f, spring(dampingRatio = 0.5f, stiffness = 300f), label = "win")
    val f = fly.value
    val g = gather.value
    val x = lerp(lerp(from.x, slot.x, f), to.x, g)
    val y = lerp(lerp(from.y, slot.y, f), to.y, g)
    CardFace(
        card,
        Modifier
            .align(Alignment.Center)
            .offset(x, y)
            .size(width, height)
            .zIndex(if (winning) 1f else 0f)
            .graphicsLayer {
                rotationZ = rotation + (1f - f) * 25f
                val s = pulse * (0.75f + 0.25f * f) * (1f - 0.5f * g)
                scaleX = s
                scaleY = s
                alpha = 1f - 0.9f * g
            },
        style = style,
        highlight = winning,
    )
}

@Composable
internal fun StatusPill(text: String, modifier: Modifier) {
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        val size = tableSp(13.dp)
        Text(text, color = Color.White, fontSize = size, lineHeight = size * 1.25f, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** A dark panel with a gold edge and a gold title, used for the bid grid and the hand results. */
@Composable
private fun Panel(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    val look = darkLook()
    val flat = look.style == InterfaceStyle.Flat
    Surface(
        modifier = if (flat) modifier else modifier.stylePanel(look, RoundedCornerShape(8.dp), base = Color(0xFF12244A), solid = true),
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        contentColor = Color.White,
        border = BorderStroke(1.5.dp, Gold.copy(alpha = 0.7f)),
        shadowElevation = 10.dp,
    ) {
        Column(
            if (flat) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF1B3462), Color(0xFF0A1630)))) else Modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(21.dp), maxLines = 1, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp).semantics { heading() })
            Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = 0.4f)))
            content()
        }
    }
}

/** "Enter your bid!": Nil and 1–13 in a grid with ACCEPT in the last place, and the game's target under it. */
@Composable
private fun BidPanel(game: SpadesState, showHint: Boolean, vm: SpadesTableActions) {
    val hand = game.hands[SpadesRules.YOU]
    val suggested = remember(hand) { SpadesAi.estimate(hand) }
    var selected by remember(hand, showHint) { mutableIntStateOf(if (showHint) suggested else -1) }
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val panelW = minOf(maxWidth, 360.dp)
        val gap = 6.dp
        val tileW = (panelW - 24.dp - gap * 4) / 5
        val fixed = 46.dp + 24.dp + 40.dp + gap * 2
        val tileH = minOf(tileW * 0.78f, (maxHeight - fixed) / 3).coerceAtLeast(36.dp)
        Panel("Enter your bid!", Modifier.width(panelW)) {
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
                listOf(listOf(0, 1, 2, 3, 4), listOf(5, 6, 7, 8, 9), listOf(10, 11, 12, 13, -1)).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { b ->
                            if (b >= 0) {
                                BidTile(b, selected == b, tileW, tileH) { selected = b }
                            } else {
                                AcceptTile(selected >= 0, tileW, tileH) { if (selected >= 0) vm.bid(selected) }
                            }
                        }
                    }
                }
                val note = (if (showHint) "Suggested: ${bidLabel(suggested)}   " else "") + "(First to ${game.target} pts)"
                Text(note, color = Color.White.copy(alpha = 0.8f), fontSize = tableSp(13.dp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun BidTile(bid: Int, selected: Boolean, width: Dp, height: Dp, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val scale by animateFloatAsState(if (selected) 1.06f else 1f, spring(dampingRatio = 0.6f), label = "tile")
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (selected) Brush.verticalGradient(listOf(Color(0xFFFFE08A), Gold)) else Brush.verticalGradient(listOf(Color(0xFF2E4D85), Color(0xFF1A3260))))
            .border(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .testTag("spades_bid_$bid"),
        contentAlignment = Alignment.Center,
    ) {
        Text(bidLabel(bid), color = if (selected) Ink else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(minOf(height * 0.4f, 22.dp)), maxLines = 1)
    }
}

@Composable
private fun AcceptTile(enabled: Boolean, width: Dp, height: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(width, height)
            .clip(shape)
            .background(Brush.verticalGradient(if (enabled) GreenButtonColors else listOf(Color(0xFF4B5563), Color(0xFF374151))))
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag("spades_bid_confirm"),
        contentAlignment = Alignment.Center,
    ) {
        // Sized to the tile, not the font scale, so the word always fits.
        val size = with(LocalDensity.current) { minOf(height * 0.26f, width * 0.19f, 15.dp).toSp() }
        Text("ACCEPT", color = Color.White.copy(alpha = if (enabled) 1f else 0.5f), fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false)
    }
}

/**
 * The hand's result, like a score sheet: each team's bid and tricks, the points for this hand and
 * the new total, counting up. The leading team's row is gold.
 */
@Composable
private fun HandSummary(game: SpadesState, r: HandResult, reduced: Boolean, onNext: () -> Unit, canContinue: Boolean = true) {
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    val count = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
        count.animateTo(1f, tween(900, easing = LinearEasing))
    }
    val leader = if (game.scores[0] >= game.scores[1]) 0 else 1
    Panel(
        "Hand ${game.handNumber}",
        Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val s = 0.85f + 0.15f * enter.value
                scaleX = s
                scaleY = s
                alpha = enter.value.coerceIn(0f, 1f)
            },
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                listOf("Team" to 1.2f, "Won/Bid" to 1f, "Hand" to 1f, "Total" to 1.1f).forEach { (label, weight) ->
                    Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(12.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(weight), maxLines = 1)
                }
            }
            for (t in 0..1) {
                val points = r.points[t]
                val before = game.scores[t] - points
                val shownPoints = (points * count.value).toInt()
                val shownTotal = before + shownPoints
                val gold = t == leader
                val textColor = if (gold) Ink else Color.White
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (gold) Brush.horizontalGradient(listOf(Color(0xFFF5C84C), Color(0xFFE09A1B)))
                            else Brush.horizontalGradient(listOf(Color(0xFF233B66), Color(0xFF14264A))),
                        )
                        .border(1.dp, Gold.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("spades_result_$t"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (t == 0) "Us" else "Them", fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), color = textColor, textAlign = TextAlign.Center, modifier = Modifier.weight(1.2f), maxLines = 1)
                    Text("${r.tricks[t]}/${r.bids[t]}", color = textColor, fontSize = tableSp(15.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
                    Text((if (shownPoints >= 0) "+" else "") + shownPoints, color = textColor, fontWeight = FontWeight.Bold, fontSize = tableSp(17.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(shownTotal.toString(), color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(19.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(1.1f), maxLines = 1)
                }
            }
            val bagNote = buildList {
                for (t in 0..1) if (r.bagPenalty[t]) add(if (t == 0) "Us: 10 bags, −100" else "Them: 10 bags, −100")
            }.joinToString(" · ")
            Text(
                "Bags: us ${game.bags[0]} · them ${game.bags[1]}" + if (bagNote.isNotEmpty()) "\n$bagNote" else "",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = tableSp(13.dp),
                textAlign = TextAlign.Center,
            )
            Text("The first team to ${game.target} points wins", color = Color.White, fontSize = tableSp(14.dp), textAlign = TextAlign.Center)
            if (game.phase == SpadesPhase.HandOver) {
                if (canContinue) {
                    GreenButton("CONTINUE", onNext, Modifier.padding(top = 2.dp).widthIn(min = 180.dp).testTag("spades_next"))
                } else {
                    Text("Waiting for the host to deal the next hand…", color = Gold, fontSize = tableSp(14.dp), textAlign = TextAlign.Center, modifier = Modifier.testTag("spades_wait_host"))
                }
            }
        }
    }
}

/**
 * Your 13 cards, large and overlapping along the bottom. Each deal flies them in one by one; on your
 * turn the cards you can play rise and the rest are greyed, and the row closes up as cards are played.
 */
@Composable
private fun Hand(game: SpadesState, deal: Int, cardW: Dp, style: CardStyle, reduced: Boolean, onPlay: (Card) -> Unit, modifier: Modifier) {
    val hand = game.hands[SpadesRules.YOU]
    val dealing = remember(deal) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(deal) { dealing.animateTo(1f, tween(900, easing = LinearEasing)) }
    if (hand.isEmpty()) return
    val legal = SpadesRules.legalCards(game, SpadesRules.YOU).toSet()
    val myTurn = legal.isNotEmpty()
    BoxWithConstraints(modifier) {
        val n = hand.size
        val cardH = cardW * CARD_RATIO
        // Room at the edges for the outer cards' slight tilt.
        val margin = cardH * 0.06f + 6.dp
        val step = if (n > 1) minOf(cardW * 0.7f, (maxWidth - margin * 2 - cardW) / (n - 1)) else 0.dp
        val start = (maxWidth - (cardW + step * (n - 1))) / 2
        val lift = cardH * 0.13f
        val center = (maxWidth - cardW) / 2
        hand.forEachIndexed { i, card ->
            key(card) {
                val t = if (n > 1) (i - (n - 1) / 2f) / ((n - 1) / 2f) else 0f
                val playable = card in legal
                val x by animateDpAsState(start + step * i, tween(250), label = "x")
                val raise by animateDpAsState(if (playable) lift else 0.dp, tween(180), label = "lift")
                // This card's share of the deal: they arrive one after another.
                val d = ((dealing.value - i * 0.045f) / 0.35f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .offset(
                            x = lerp(center, x, d),
                            y = lerp(-cardH * 2.2f, lift + cardH * 0.03f * t * t - raise, d),
                        )
                        .size(cardW, cardH)
                        .graphicsLayer {
                            rotationZ = 3f * t * d
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            alpha = d
                        }
                        .testTag("hand_${card.suit.name}_${card.rank}")
                        .semantics {
                            contentDescription = card.spokenName + when {
                                playable -> ", playable"
                                myTurn -> ", can't be played now"
                                else -> ""
                            }
                        }
                        .clickable(enabled = playable, role = Role.Button) { onPlay(card) },
                ) {
                    CardFace(card, Modifier.fillMaxSize(), style = style, dimmed = myTurn && !playable)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Menus
// ---------------------------------------------------------------------------------------------

@Composable
private fun MenuDialog(
    onSettings: () -> Unit,
    onStats: () -> Unit,
    onHelp: () -> Unit,
    onNewGame: () -> Unit,
    onLobby: () -> Unit,
    onLeave: () -> Unit,
    onDismiss: () -> Unit,
) {
    GameSettingsDialog(onDismiss = onDismiss, title = "Menu") {
        SettingLinkRow("Settings", onSettings)
        SettingLinkRow("Stats", onStats)
        SettingLinkRow("How to play", onHelp)
        SettingLinkRow("New game", onNewGame)
        SettingLinkRow("Player selection", onLobby)
        SettingLinkRow("Back to games", onLeave)
    }
}

private val onOff = listOf("ON", "OFF")
private val showHide = listOf("SHOW", "HIDE")
private val levels = (1..5).map { it.toString() }

@Composable
internal fun SpadesSettingsDialog(
    settings: SpadesSettings,
    haptics: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    // The slider moves freely and is saved when released.
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    fun flag(key: String, on: Boolean) = onSave(key, if (on) "on" else "off")
    GameSettingsDialog(onDismiss = onDismiss) {
        SettingSection("Table")
        SettingChoiceRow("Background", TableBackground.entries.map { it.label }, settings.background.ordinal, { onSave(SpadesSettings.BACKGROUND, TableBackground.entries[it].name) })
        BackdropPreview(settings)
        SettingChoiceRow("Card style", CardStyle.entries.map { it.label }, settings.cardStyle.ordinal, { onSave(SpadesSettings.CARD_STYLE, CardStyle.entries[it].name) })
        SettingChoiceRow("Card back", CardBackColor.entries.map { it.label }, settings.cardBack.ordinal, { onSave(SpadesSettings.CARD_BACK, CardBackColor.entries[it].name) })

        SettingSection("Computer players")
        SettingChoiceRow("Pro mode", onOff, if (settings.cpu.pro) 0 else 1, { flag(SpadesSettings.PRO, it == 0) }, note = "Every player at full strength, whatever their stars")
        SettingChoiceRow("Bid aggression", levels, settings.cpu.aggression - 1, { onSave(SpadesSettings.AGGRESSION, (it + 1).toString()) }, note = "1 bids carefully, 5 bids high")
        SettingChoiceRow("Nil inclination", levels, settings.cpu.nil - 1, { onSave(SpadesSettings.NIL, (it + 1).toString()) }, note = "1 never bids Nil, 5 often does")

        SettingSection("Gameplay")
        SettingChoiceRow("Game speed", SpadesSpeed.entries.map { it.label }, settings.speed.ordinal, { onSave(SpadesSettings.SPEED, SpadesSpeed.entries[it].name) })
        SettingChoiceRow("Winning card", showHide, if (settings.showWinner) 0 else 1, { flag(SpadesSettings.SHOW_WINNER, it == 0) }, note = "Glows when the trick is complete")
        SettingChoiceRow("Suggested bid", showHide, if (settings.bidHint) 0 else 1, { flag(SpadesSettings.BID_HINT, it == 0) })
        SettingChoiceRow("Speech bubbles", onOff, if (settings.chatter) 0 else 1, { flag(SpadesSettings.CHATTER, it == 0) })
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); onPreview(volume) },
            haptics = haptics,
            onHaptics = onHaptics,
        )
    }
}

/** A small look at the chosen background, card face and card back. */
@Composable
private fun BackdropPreview(settings: SpadesSettings) {
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(8.dp))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        TableBackdrop(settings.background, Modifier.fillMaxSize())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CardFace(Card(Suit.Spades, 14), Modifier.size(52.dp, 52.dp * CARD_RATIO), style = settings.cardStyle)
            CardFace(Card(Suit.Hearts, 13), Modifier.size(52.dp, 52.dp * CARD_RATIO), style = settings.cardStyle)
            CardBack(settings.cardBack, Modifier.size(52.dp, 52.dp * CARD_RATIO))
        }
    }
}

@Composable
internal fun RuleSettingsDialog(settings: SpadesSettings, inGame: Boolean, onSave: (String, String) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit) {
    val h = settings.house
    fun flag(key: String, on: Boolean) = onSave(key, if (on) "on" else "off")
    val note = if (inGame) "Applies from your next game" else null
    GameSettingsDialog(onDismiss = onDismiss, title = "Rule settings") {
        SettingChoiceRow("Play to", SpadesRules.TARGETS.map { "$it" }, SpadesRules.TARGETS.indexOf(settings.target).coerceAtLeast(0), { onSave(SpadesSettings.TARGET, SpadesRules.TARGETS[it].toString()) }, note = note ?: "Points needed to win")
        SettingChoiceRow("10 bag penalty", onOff, if (h.bagPenalty) 0 else 1, { flag(SpadesSettings.BAGS, it == 0) }, note = "Every 10 extra tricks cost 100 points")
        SettingChoiceRow("Overtrick points", onOff, if (h.overtricks) 0 else 1, { flag(SpadesSettings.OVERTRICKS, it == 0) }, note = "1 point for each extra trick")
        SettingChoiceRow("Nil bonus", SpadesRules.NIL_BONUSES.map { "$it" }, SpadesRules.NIL_BONUSES.indexOf(h.nilBonus).coerceAtLeast(0), { onSave(SpadesSettings.NIL_BONUS, SpadesRules.NIL_BONUSES[it].toString()) })
        SettingChoiceRow("Break spades", onOff, if (h.breakSpades) 0 else 1, { flag(SpadesSettings.BREAKING, it == 0) }, note = "Spades can't be led until one is played")
        SettingLinkRow("Reset to defaults", onReset)
    }
}

/** Each computer player's record with and against you. */
@Composable
private fun StatsDialog(stats: Map<String, HeadToHead>, onDismiss: () -> Unit) {
    GameSettingsDialog(onDismiss = onDismiss, title = "Stats") {
        Column(Modifier.fillMaxWidth().padding(8.dp).testTag("spades_stats_table")) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text("Player", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1.7f))
                for (label in listOf("Beat you", "Lost to you", "Won with you", "Lost with you")) {
                    Text(label, color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            val rows = SpadesPlayers.cast.sortedWith(compareByDescending<Player> { stats[it.id]?.games ?: 0 }.thenBy { it.name })
            for (p in rows) {
                val s = stats[p.id] ?: HeadToHead()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "${p.name}: beat you ${s.beatYou}, lost to you ${s.lostToYou}, won with you ${s.wonWithYou}, lost with you ${s.lostWithYou}"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1.7f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))) { PlayerPortrait(p.face, PortraitBg, Color.White, Modifier.fillMaxSize()) }
                        Text(p.name, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                    }
                    for (v in listOf(s.beatYou, s.lostToYou, s.wonWithYou, s.lostWithYou)) {
                        Text("$v", color = Color.White.copy(alpha = if (v == 0) 0.45f else 1f), fontSize = 15.sp, style = NumberStyle, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun NameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(if (current == "You") "" else current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your name") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(SpadesSettings.MAX_NAME) },
                singleLine = true,
                placeholder = { Text("You") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.testTag("spades_name_field"),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, modifier = Modifier.testTag("spades_name_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
