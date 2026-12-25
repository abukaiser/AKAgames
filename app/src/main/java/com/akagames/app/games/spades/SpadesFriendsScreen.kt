package com.akagames.app.games.spades

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.SettingLinkRow

/** How to play while playing with friends: the guide first, then the rules of the game. */
private val friendsRules = SpadesGame.friendsGuide + listOf("# The rules of Spades") + SpadesGame.gameRules

private enum class FriendsSheet { Menu, Settings, Rules, Name, Picture }

/** The size of the page under the header, so the lobbies can fit their seats on it without scrolling. */
private val LocalPageSize = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.ui.unit.DpSize(400.dp, 800.dp) }

/**
 * Spades with friends: choosing to host or join, the lobbies, and the table. Back leaves the table
 * and returns to the player selection.
 */
@Composable
internal fun SpadesFriendsScreen(
    vm: SpadesFriendsViewModel,
    ui: FriendsUi,
    settings: SpadesSettings,
    friendId: String,
    accent: Color,
    onSave: (String, String) -> Unit,
    onSettingsDialog: @Composable (onDismiss: () -> Unit) -> Unit,
) {
    var controlsRef by remember { mutableStateOf<GameControls?>(null) }
    // A phone that goes to sleep drops off the Wi-Fi, so the screen stays on while at a table.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var sheet by rememberSaveable { mutableStateOf<FriendsSheet?>(null) }
    var seatToFill by rememberSaveable { mutableStateOf<Int?>(null) }
    val game = ui.table?.game
    val playing = ui.step == FriendsStep.Playing && game != null

    // Your picture goes with you to the table, and changes there when you pick another.
    LaunchedEffect(settings.avatar) { vm.setAvatar(settings.avatar) }
    // The host's Rule settings apply to the table until the game starts.
    if (ui.isHost) {
        LaunchedEffect(settings.target, settings.house, settings.cpu) { vm.setRules(settings.target, settings.house, settings.cpu) }
    }

    GameScaffold(
        title = "Spades with friends",
        accent = accent,
        howToPlay = friendsRules,
        roundActive = playing && game.phase != SpadesPhase.GameOver || ui.step == FriendsStep.Hosting && ui.seats.any { it is Seat.Friend && it != ui.seats[0] },
        result = null,
        onRestart = { vm.rematch() },
        onExit = { vm.close() },
        fullBleed = true,
        topBar = { controls -> SideEffect { controlsRef = controls } },
    ) { _ ->
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TABLE_FONT_SCALE))) {
            val back = { controlsRef?.requestLeave?.invoke() ?: vm.close() }
            val help = { controlsRef?.showHelp?.invoke() ?: Unit }
            when (ui.step) {
                FriendsStep.Off, FriendsStep.Choose -> ChooseView(
                    you = SpadesPlayers.you(settings.yourName, settings.avatar),
                    background = settings.background,
                    onBack = back,
                    onHelp = help,
                    onPicture = { sheet = FriendsSheet.Picture },
                    onEditName = { sheet = FriendsSheet.Name },
                    onHost = { vm.host(settings.yourName, settings.target, settings.house, settings.cpu) },
                    onJoin = { vm.find() },
                )
                FriendsStep.Hosting -> HostLobbyView(
                    ui = ui,
                    background = settings.background,
                    onBack = back,
                    onHelp = help,
                    onSeat = { seatToFill = it },
                    onPicture = { sheet = FriendsSheet.Picture },
                    onRules = { sheet = FriendsSheet.Rules },
                    onStart = { vm.start() },
                )
                FriendsStep.Finding -> FindView(
                    ui = ui,
                    name = settings.yourName,
                    background = settings.background,
                    onBack = { vm.back() },
                    onHelp = help,
                    onEditName = { sheet = FriendsSheet.Name },
                    onJoin = { vm.join(it, settings.yourName, friendId) },
                    onJoinCode = { vm.join(it, settings.yourName, friendId) },
                )
                FriendsStep.Connecting -> MessageView(settings.background, "Joining the table…", busy = true, button = "Cancel", onButton = { vm.back() })
                FriendsStep.Waiting -> GuestLobbyView(ui, settings.background, onBack = back, onHelp = help, onPicture = { sheet = FriendsSheet.Picture })
                FriendsStep.Playing -> if (ui.table != null) {
                    Box(Modifier.fillMaxSize()) {
                        Table(ui.table, settings, vm, onMenu = { sheet = FriendsSheet.Menu })
                        if (ui.table.game.phase == SpadesPhase.GameOver) GameOverBar(ui, { vm.rematch() }, { vm.toLobby() }, Modifier.align(Alignment.BottomCenter))
                        if (ui.reconnecting) {
                            StatusPill("Connection lost. Reconnecting…", Modifier.align(Alignment.Center).zIndex(10f).testTag("spades_reconnecting"))
                        }
                    }
                }
                FriendsStep.Ended -> MessageView(settings.background, ui.message ?: "The table has closed.", busy = false, button = "OK", onButton = { vm.back() })
            }
        }
    }

    seatToFill?.let { seat ->
        SeatPicker(
            seat = seat,
            ui = ui,
            onFriend = { id -> vm.seatFriend(seat, id); seatToFill = null },
            onCpu = { vm.seatCpu(seat); seatToFill = null },
            onEmpty = { vm.clearSeat(seat); seatToFill = null },
            onDismiss = { seatToFill = null },
        )
    }

    when (sheet) {
        FriendsSheet.Menu -> GameSettingsDialog(onDismiss = { sheet = null }, title = "Menu") {
            SettingLinkRow("Settings", { sheet = FriendsSheet.Settings })
            SettingLinkRow("How to play", { sheet = null; controlsRef?.showHelp?.invoke() })
            if (ui.isHost) SettingLinkRow("Back to the lobby", { sheet = null; controlsRef?.requestEnd?.invoke { vm.toLobby() } })
            SettingLinkRow(if (ui.isHost) "Close the table" else "Leave the table", { sheet = null; controlsRef?.requestLeave?.invoke() ?: vm.close() })
        }
        FriendsSheet.Settings -> onSettingsDialog { sheet = null }
        FriendsSheet.Rules -> RuleSettingsDialog(
            settings = settings,
            inGame = false,
            onSave = onSave,
            onReset = { SpadesSettings.RULE_DEFAULTS.forEach { (k, v) -> onSave(k, v) } },
            onDismiss = { sheet = null },
        )
        FriendsSheet.Picture -> AvatarDialog(
            current = settings.avatar,
            onPick = { onSave(SpadesSettings.AVATAR, it); sheet = null },
            onDismiss = { sheet = null },
        )
        FriendsSheet.Name -> NameDialog(
            current = settings.yourName,
            onSave = { onSave(SpadesSettings.NAME, it.trim().take(SpadesSettings.MAX_NAME)); sheet = null },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

// -------------------------------------------------------------------------------------------------
// Pieces
// -------------------------------------------------------------------------------------------------

/** The backdrop, a header with Back, a title and How to play, and a scrolling column under it. */
@Composable
private fun FriendsPage(
    title: String,
    background: TableBackground,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    tag: String,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag(tag)) {
        TableBackdrop(background, Modifier.fillMaxSize())
        val page = androidx.compose.ui.unit.DpSize(maxWidth, maxHeight)
        CompositionLocalProvider(LocalPageSize provides page) { Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SPADES", color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(30.dp), letterSpacing = 4.sp, modifier = Modifier.semantics { heading() })
                    Text(title, color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), letterSpacing = 2.sp, textAlign = TextAlign.Center)
                }
                RoundIconButton(null, "How to play", onHelp, text = "?")
            }
            Spacer(Modifier.height(10.dp))
            content()
            Spacer(Modifier.height(10.dp))
        } }
    }
}

/** A dark panel with text, for notes and instructions. */
@Composable
private fun Note(text: String, modifier: Modifier = Modifier, color: Color = Color.White.copy(alpha = 0.85f)) {
    Box(
        modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .tablePanel(RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, color = color, fontSize = tableSp(14.dp), lineHeight = tableSp(19.dp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun NameRow(name: String, onEditName: () -> Unit) {
    Row(
        Modifier
            .tablePanel(RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onEditName)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp)
            .testTag("spades_friends_name")
            .semantics(mergeDescendants = true) { contentDescription = "Playing as $name. Edit name" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Playing as", color = Color.White.copy(alpha = 0.7f), fontSize = tableSp(14.dp))
        Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
        Text("Edit", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp))
    }
}

/** Host a table or join one. */
@Composable
private fun ChooseView(
    you: Player,
    background: TableBackground,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onPicture: () -> Unit,
    onEditName: () -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
) {
    FriendsPage("PLAY WITH FRIENDS", background, onBack, onHelp, "spades_friends_choose") {
        Note("Play together on the same Wi-Fi. No Wi-Fi? Turn on one phone's hotspot and connect the others to it. Everyone needs the same version of AKAgames.")
        Spacer(Modifier.height(14.dp))
        PictureButton(you, 88.dp, "Change your picture", Modifier.testTag("spades_choose_picture"), onPicture)
        Spacer(Modifier.height(8.dp))
        NameRow(you.name, onEditName)
        Spacer(Modifier.height(16.dp))
        GreenButton("HOST A TABLE", onHost, Modifier.widthIn(min = 240.dp).testTag("spades_host"), big = true)
        Text("You seat everyone and deal", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        GreenButton("JOIN A TABLE", onJoin, Modifier.widthIn(min = 240.dp).testTag("spades_join"), big = true)
        Text("Find a friend's table nearby", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), modifier = Modifier.padding(top = 4.dp))
    }
}

/** What a seat shows in the lobbies. */
private fun seatTitle(seat: Seat): String = when (seat) {
    Seat.Empty -> "Empty"
    is Seat.Cpu -> SpadesPlayers.byId(seat.id)?.name ?: "Computer"
    is Seat.Friend -> seat.name
}

private fun seatNote(seat: Seat): String = when (seat) {
    Seat.Empty -> "Computer if empty"
    is Seat.Cpu -> "Computer player"
    is Seat.Friend -> if (seat.connected) "Friend" else "Away"
}

/** One seat in a lobby: where it is, who sits there, and (for the host) a button to change it. */
@Composable
private fun FriendSeat(label: String, seat: Seat, face: Dp, highlight: Boolean, button: String?, tag: String, buttonTag: String = "${tag}_change", onClick: () -> Unit = {}) {
    val player = SpadesWire.players(listOf(seat, Seat.Empty, Seat.Empty, Seat.Empty))[0]
    Column(
        Modifier
            .width(face + 48.dp)
            .tablePanel(RoundedCornerShape(8.dp), if (highlight) 2.dp else 1.dp, if (highlight) Gold else PanelEdge)
            .clip(RoundedCornerShape(8.dp))
            .padding(8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(10.dp), letterSpacing = 1.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(face).let { if (seat == Seat.Empty) it.background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp)) else it }, contentAlignment = Alignment.Center) {
            if (seat == Seat.Empty) Text("?", color = Color.White.copy(alpha = 0.4f), fontSize = tableSp(30.dp), fontWeight = FontWeight.Bold)
            else Portrait(player, face)
        }
        Text(seatTitle(seat), color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Text(seatNote(seat), color = if (seat is Seat.Friend && !seat.connected) Color(0xFFFFB4A8) else Color.White.copy(alpha = 0.6f), fontSize = tableSp(12.dp), maxLines = 1)
        if (button != null) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))))
                    .clickable(role = Role.Button, onClick = onClick)
                    .testTag(buttonTag)
                    .semantics { contentDescription = "$button: $label" },
                contentAlignment = Alignment.Center,
            ) {
                Text(button, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp), maxLines = 1)
            }
        }
    }
}

/**
 * The four seats around the table, turned so [mySeat] is at the bottom: partner at the top,
 * opponents left and right. [onSeat] (the host only) gets the table's real seat number.
 */
@Composable
private fun SeatsLayout(seats: List<Seat>, mySeat: Int, fixed: Dp, onSeat: ((Int) -> Unit)?, onPicture: () -> Unit) {
    val page = LocalPageSize.current
    val face = seatFace(page.width, page.height, fixed)
    fun real(position: Int) = SpadesSeatView.real(position, mySeat)
    @Composable
    fun seatAt(position: Int, label: String) {
        val r = real(position)
        if (position == 0) {
            FriendSeat(label, seats[r], face, highlight = true, button = "Picture", tag = "spades_seat_$r", buttonTag = "spades_friends_picture", onClick = onPicture)
        } else {
            val editable = onSeat != null && r != 0
            FriendSeat(label, seats[r], face, highlight = false, button = if (editable) "Change" else null, tag = "spades_seat_$r") { onSeat?.invoke(r) }
        }
    }
    CrossSeats(
        north = { seatAt(2, "PARTNER") },
        west = { seatAt(1, "OPPONENT") },
        east = { seatAt(3, "OPPONENT") },
        south = { seatAt(0, "YOU") },
    )
}

@Composable
private fun WaitingList(names: List<String>) {
    if (names.isEmpty()) return
    Note("Joined, waiting for a seat: " + names.joinToString(", "), Modifier.testTag("spades_waiting_list"), color = Gold)
}

/** The host's lobby: the address to join, the seats and the waiting friends, then START. */
@Composable
private fun HostLobbyView(
    ui: FriendsUi,
    background: TableBackground,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSeat: (Int) -> Unit,
    onPicture: () -> Unit,
    onRules: () -> Unit,
    onStart: () -> Unit,
) {
    FriendsPage("YOUR TABLE", background, onBack, onHelp, "spades_host_lobby") {
        val code = ui.joinCode
        Note(
            if (code != null) "Friends tap Join a table and pick \"${ui.hostName}'s table\", or type this address:"
            else "Looking for this phone's Wi-Fi address… Make sure Wi-Fi or the hotspot is on.",
        )
        if (code != null) {
            Text(code, color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(26.dp), letterSpacing = 1.sp, modifier = Modifier.padding(top = 6.dp).testTag("spades_join_code"))
        }
        Spacer(Modifier.height(10.dp))
        SeatsLayout(ui.seats, 0, fixed = if (ui.waiting.isEmpty()) 330.dp else 400.dp, onSeat, onPicture)
        Spacer(Modifier.height(10.dp))
        WaitingList(ui.waiting.map { it.second })
        if (ui.waiting.isNotEmpty()) {
            Text("Tap Change on a seat to seat them.", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(12.dp))
        GreenButton("START", onStart, Modifier.widthIn(min = 200.dp).testTag("spades_friends_start"), big = true)
        Text("Playing to ${ui.target}. Empty seats get computer players.", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        DarkButton("Rule settings", onRules, Modifier.testTag("spades_friends_rules"))
    }
}

/** A friend's lobby: who sits where, waiting for the host to start. */
@Composable
private fun GuestLobbyView(ui: FriendsUi, background: TableBackground, onBack: () -> Unit, onHelp: () -> Unit, onPicture: () -> Unit) {
    FriendsPage("${ui.hostName.uppercase()}'S TABLE", background, onBack, onHelp, "spades_guest_lobby") {
        Note(
            if (ui.mySeat == null) "You've joined. Waiting for ${ui.hostName} to give you a seat…"
            else "You're seated. Waiting for ${ui.hostName} to start the game…",
            color = Gold,
        )
        Spacer(Modifier.height(10.dp))
        SeatsLayout(ui.seats, ui.mySeat ?: 0, fixed = 260.dp, null, onPicture)
        Spacer(Modifier.height(10.dp))
        WaitingList(ui.waiting.map { it.second })
        if (ui.reconnecting) {
            Spacer(Modifier.height(8.dp))
            Note("Connection lost. Reconnecting…", color = Color(0xFFFFB4A8))
        }
        Spacer(Modifier.height(8.dp))
        Text("Playing to ${ui.target}", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp))
    }
}

/** The tables found on the Wi-Fi, and a box for the host's address. */
@Composable
private fun FindView(
    ui: FriendsUi,
    name: String,
    background: TableBackground,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onEditName: () -> Unit,
    onJoin: (FoundTable) -> Unit,
    onJoinCode: (String) -> Boolean,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    FriendsPage("JOIN A TABLE", background, onBack, onHelp, "spades_find") {
        NameRow(name, onEditName)
        Spacer(Modifier.height(12.dp))
        Text("TABLES NEARBY", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), letterSpacing = 2.sp)
        Spacer(Modifier.height(6.dp))
        if (ui.found.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Gold, strokeWidth = 2.dp)
                Text("Looking on this Wi-Fi…", color = Color.White.copy(alpha = 0.85f), fontSize = tableSp(14.dp))
            }
        }
        for (t in ui.found) {
            Box(
                Modifier
                    .padding(vertical = 4.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .tablePanel(RoundedCornerShape(8.dp), 1.dp, Gold.copy(alpha = 0.6f))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onJoin(t) }
                    .padding(horizontal = 14.dp)
                    .testTag("spades_found_table"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("JOIN", color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("OR TYPE THE HOST'S ADDRESS", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), letterSpacing = 2.sp)
        Spacer(Modifier.height(6.dp))
        val submit = { bad = !onJoinCode(code) }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.take(24); bad = false },
            singleLine = true,
            isError = bad,
            placeholder = { Text("192.168.1.20") },
            supportingText = if (bad) ({ Text("That doesn't look like an address, such as 192.168.1.20") }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Gold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
                focusedContainerColor = Color.Black.copy(alpha = 0.35f),
                unfocusedContainerColor = Color.Black.copy(alpha = 0.35f),
                cursorColor = Gold,
            ),
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().testTag("spades_code_field"),
        )
        Spacer(Modifier.height(8.dp))
        GreenButton("JOIN", submit, Modifier.widthIn(min = 160.dp).testTag("spades_code_join"), enabled = code.isNotBlank())
    }
}

/** A message in the middle of the table, with one button. */
@Composable
private fun MessageView(background: TableBackground, text: String, busy: Boolean, button: String, onButton: () -> Unit) {
    Box(Modifier.fillMaxSize().clipToBounds().testTag("spades_friends_message"), contentAlignment = Alignment.Center) {
        TableBackdrop(background, Modifier.fillMaxSize())
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (busy) {
                CircularProgressIndicator(color = Gold)
                Spacer(Modifier.height(16.dp))
            }
            Note(text)
            Spacer(Modifier.height(16.dp))
            GreenButton(button, onButton, Modifier.widthIn(min = 160.dp).testTag("spades_friends_ok"))
        }
    }
}

/** At the end of a game: the host starts a rematch or goes back to the lobby; friends wait. */
@Composable
private fun GameOverBar(ui: FriendsUi, onRematch: () -> Unit, onLobby: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .zIndex(6f)
            .padding(12.dp)
            .tablePanel(RoundedCornerShape(8.dp), 1.5.dp, Gold.copy(alpha = 0.7f))
            .clip(RoundedCornerShape(8.dp))
            .padding(12.dp)
            .testTag("spades_friends_over"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val g = ui.table?.game
        val title = if (g?.winner == 0) "Your team wins!" else "The other team wins"
        Text(title, color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(20.dp))
        Spacer(Modifier.height(8.dp))
        if (ui.isHost) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GreenButton("REMATCH", onRematch, Modifier.testTag("spades_rematch"))
                DarkButton("Lobby", onLobby, Modifier.testTag("spades_back_lobby"))
            }
        } else {
            Text("Waiting for ${ui.hostName} to start a rematch…", color = Color.White.copy(alpha = 0.85f), fontSize = tableSp(14.dp), textAlign = TextAlign.Center)
        }
    }
}

/** The host chooses who sits in [seat]: a waiting friend, a computer player, or nobody. */
@Composable
private fun SeatPicker(seat: Int, ui: FriendsUi, onFriend: (String) -> Unit, onCpu: () -> Unit, onEmpty: () -> Unit, onDismiss: () -> Unit) {
    val where = when (SpadesSeatView.position(seat, 0)) {
        2 -> "Partner seat"
        else -> "Opponent seat"
    }
    GameSettingsDialog(onDismiss = onDismiss, title = where) {
        for ((id, name) in ui.waiting) SettingLinkRow("Seat $name", { onFriend(id) })
        // Friends already seated elsewhere can be moved here.
        for (from in 1..3) {
            val friend = ui.seats[from] as? Seat.Friend ?: continue
            val id = ui.seatIds.getOrNull(from) ?: continue
            if (from != seat) SettingLinkRow("Move ${friend.name} here", { onFriend(id) })
        }
        val current = ui.seats[seat]
        SettingLinkRow(if (current is Seat.Cpu) "Another computer player" else "Computer player", onCpu)
        if (current != Seat.Empty) SettingLinkRow("Leave empty", onEmpty)
    }
}
