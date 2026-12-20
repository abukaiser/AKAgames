package com.akagames.app.games.hazari

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.akagames.app.games.spades.Gold
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesPlayers
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp

private enum class FriendsSheet { Menu, Leave }

/**
 * Hazari with friends: create or join a room on the same Wi-Fi, the lobby, and then the shared
 * table. Every control here does something real over the local network; there is no internet play.
 */
@Composable
internal fun HazariFriendsScreen(
    vm: HazariFriendsViewModel,
    friends: FriendsUi,
    table: HazariUiState,
    settings: HazariSettings,
    text: HazariText,
    you: Player,
    friendId: String,
    onSave: (String, String) -> Unit,
    onSettings: () -> Unit,
    onScoreboard: () -> Unit,
    onHowTo: () -> Unit,
    onRules: () -> Unit,
    onExit: () -> Unit,
) {
    val inRoom = friends.step in setOf(FriendsStep.Hosting, FriendsStep.Connecting, FriendsStep.Waiting, FriendsStep.Playing)
    if (inRoom) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    var sheet by rememberSaveable { mutableStateOf<FriendsSheet?>(null) }

    Box(Modifier.fillMaxSize().testTag("hazari_friends")) {
        when (friends.step) {
            FriendsStep.Off -> Unit
            FriendsStep.Menu -> {
                BackHandler { vm.close() }
                FriendsMenu(
                    settings = settings,
                    text = text,
                    onSave = onSave,
                    onBack = vm::close,
                    onHost = { vm.host(you.name, you.avatar, settings.target, settings.level, settings.arrangeSeconds) },
                    onJoin = vm::browse,
                )
            }
            FriendsStep.Hosting -> {
                BackHandler(enabled = sheet == null) { sheet = FriendsSheet.Leave }
                HostLobby(friends, text, onBack = { sheet = FriendsSheet.Leave }, onCpu = vm::seatCpu, onStart = vm::startGame)
            }
            FriendsStep.Joining -> {
                BackHandler { vm.back() }
                JoinPage(
                    friends = friends,
                    text = text,
                    onBack = vm::back,
                    onFound = { vm.join(it, you.name, you.avatar, friendId) },
                    onCode = { code -> vm.join(code, you.name, you.avatar, friendId) },
                )
            }
            FriendsStep.Connecting -> {
                BackHandler { vm.back() }
                Busy(text.connecting, text.cancel, vm::back)
            }
            FriendsStep.Waiting -> {
                BackHandler(enabled = sheet == null) { sheet = FriendsSheet.Leave }
                GuestLobby(friends, text, onLeave = { sheet = FriendsSheet.Leave })
            }
            FriendsStep.Playing -> {
                BackHandler(enabled = sheet == null) { sheet = FriendsSheet.Menu }
                HazariTableHost(
                    ui = table,
                    settings = settings,
                    actions = vm,
                    text = text,
                    onMenu = { sheet = FriendsSheet.Menu },
                    onScoreboard = onScoreboard,
                    onNext = if (friends.isHost) vm::nextDeal else null,
                    onPlayAgain = if (friends.isHost) vm::rematch else null,
                    onBack = { vm.close(); onExit() },
                )
                if (friends.reconnecting) {
                    Box(Modifier.fillMaxSize().zIndex(9f).background(Color.Black.copy(alpha = 0.55f)).blockTouches(), contentAlignment = Alignment.Center) {
                        Busy(text.lostConnection, text.leaveRoom, vm::back)
                    }
                }
            }
            FriendsStep.Ended -> {
                BackHandler { vm.back() }
                Ended(problemText(friends.problem, text), text, vm::back)
            }
        }
    }

    val leaveLabel = if (friends.isHost) text.closeRoom else text.leaveRoom
    when (sheet) {
        FriendsSheet.Menu -> HazariMenuDialog(
            text = text,
            onResume = { sheet = null },
            onScoreboard = { sheet = null; onScoreboard() },
            onSettings = { sheet = null; onSettings() },
            onHowTo = { sheet = null; onHowTo() },
            onRules = { sheet = null; onRules() },
            onNewGame = null,
            onLeave = { sheet = FriendsSheet.Leave },
            leaveLabel = leaveLabel,
        )
        FriendsSheet.Leave -> ConfirmDialog(
            leaveLabel,
            if (friends.isHost) text.closeRoomConfirm else text.leaveRoomConfirm,
            text,
            onConfirm = { sheet = null; vm.back() },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

internal fun problemText(problem: FriendsProblem?, text: HazariText): String = when (problem) {
    FriendsProblem.NoNetwork -> text.noNetwork
    FriendsProblem.CantHost -> text.cantHost
    FriendsProblem.CantReach -> text.cantReach
    FriendsProblem.Lost -> text.connectionGone
    FriendsProblem.Closed -> text.roomClosed
    FriendsProblem.Full -> text.gameFull
    FriendsProblem.Started -> text.gameStarted
    FriendsProblem.Version -> text.updateNeeded
    FriendsProblem.Bad -> text.notAccepted
    FriendsProblem.BadCode -> text.badCode
    null -> text.roomClosed
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun Header(title: String, back: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, back, onBack)
        Spacer(Modifier.width(10.dp))
        Text(title, color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(20.dp), modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun Page(tag: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().testTag(tag).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

/** A page's panel: no wider than a phone held upright, on the table's dark glass. */
private fun Modifier.roomPanel(): Modifier =
    widthIn(max = 480.dp).fillMaxWidth().tablePanel(RoundedCornerShape(14.dp), 1.dp, Gold.copy(alpha = 0.4f)).padding(14.dp)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = Gold,
    unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
    focusedLabelColor = Gold,
    unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
    cursorColor = Gold,
)

@Composable
private fun Note(textValue: String, modifier: Modifier = Modifier, color: Color = Color.White.copy(alpha = 0.75f)) {
    Text(textValue, color = color, fontSize = tableSp(13.dp), textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth())
}

@Composable
private fun Busy(message: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = Gold)
        Spacer(Modifier.height(16.dp))
        Text(message, color = Color.White, fontSize = tableSp(16.dp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onAction) { Text(action, color = Gold, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Ended(message: String, text: HazariText, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("hazari_friends_ended"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(message, color = Color.White, fontSize = tableSp(16.dp), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        Spacer(Modifier.height(20.dp))
        BigButton(text.backToRooms, true, onBack, Modifier.widthIn(min = 200.dp))
    }
}

/** One of the room's four seats. */
@Composable
private fun SeatRow(index: Int, seat: Seat, mine: Boolean, text: HazariText, onCpu: (() -> Unit)?) {
    val player = when (seat) {
        is Seat.Friend -> Player(seat.name, null, 0, "friend$index", seat.avatar)
        is Seat.Cpu -> SpadesPlayers.byId(seat.id) ?: SpadesPlayers.cast[index]
        Seat.Empty -> null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (mine) Gold.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.3f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("hazari_seat_$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (player != null) {
            Portrait(player, 40.dp)
        } else {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val name = when {
                mine && player != null && player.name != text.you -> "${player.name} (${text.yourSeat})"
                mine -> text.yourSeat
                player != null -> player.name
                else -> text.emptySeat
            }
            Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val (status, color) = when (seat) {
                is Seat.Friend -> if (index == 0) text.host to Gold else if (seat.connected) text.connected to HzGreen else text.disconnected to HzRed
                is Seat.Cpu -> text.computer to Color.White.copy(alpha = 0.65f)
                Seat.Empty -> text.waitingFriend to Color.White.copy(alpha = 0.55f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (seat is Seat.Friend) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(5.dp))
                }
                Text(status, color = color, fontSize = tableSp(12.dp))
            }
        }
        if (onCpu != null) {
            TextButton(onClick = onCpu, modifier = Modifier.testTag("hazari_seat_cpu_$index")) {
                Text(if (seat is Seat.Friend) text.removePlayer else text.makeComputer, color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pages
// ---------------------------------------------------------------------------------------------

@Composable
private fun FriendsMenu(
    settings: HazariSettings,
    text: HazariText,
    onSave: (String, String) -> Unit,
    onBack: () -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(settings.name) }
    Page("hazari_friends_menu") {
        Header(text.playFriends, text.back, onBack)
        Column(Modifier.roomPanel(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Note(text.friendsIntro, color = Color.White)
            OutlinedTextField(
                value = name,
                onValueChange = { v ->
                    name = v.take(HazariSettings.MAX_NAME)
                    onSave(HazariSettings.NAME, name.trim())
                },
                label = { Text(text.yourName) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("hazari_friends_name"),
            )
            BigButton(text.hostRoom, true, onHost, Modifier.fillMaxWidth().testTag("hazari_host"), gold = true)
            MenuButton(text.joinRoom, Icons.AutoMirrored.Filled.Login, onJoin, Modifier.fillMaxWidth().testTag("hazari_join"))
            Note(text.internetNote, color = Color.White.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun HostLobby(friends: FriendsUi, text: HazariText, onBack: () -> Unit, onCpu: (Int) -> Unit, onStart: () -> Unit) {
    val context = LocalContext.current
    Page("hazari_host_lobby") {
        Header(text.hostRoom, text.closeRoom, onBack)
        Column(Modifier.roomPanel(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text.roomCode, color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp))
            val code = friends.roomCode
            if (code != null) {
                Text(
                    code,
                    color = Gold,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = tableSp(40.dp),
                    letterSpacing = 4.sp,
                    modifier = Modifier.testTag("hazari_room_code"),
                )
                Note(text.codeHelp)
                friends.address?.let { Note("${text.address}: $it", color = Color.White.copy(alpha = 0.5f)) }
                MenuButton(text.shareInvite, Icons.Filled.Share, {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text.inviteText(code, friends.hostName))
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, text.shareInvite).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, Modifier.fillMaxWidth().testTag("hazari_share"))
            } else if (friends.problem == FriendsProblem.NoNetwork) {
                Note(text.noCodeYet, color = HzRed)
            } else {
                CircularProgressIndicator(color = Gold, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.roomPanel(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text.players, color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
            friends.seats.forEachIndexed { i, seat ->
                SeatRow(i, seat, mine = i == 0, text = text, onCpu = if (i > 0 && seat !is Seat.Cpu) ({ onCpu(i) }) else null)
            }
            Note(text.waitingPlayers, color = Color.White.copy(alpha = 0.6f))
            Note(text.target(friends.target), color = Color.White.copy(alpha = 0.6f))
            BigButton(text.startGame, true, onStart, Modifier.fillMaxWidth().testTag("hazari_friends_start"), gold = true)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun JoinPage(
    friends: FriendsUi,
    text: HazariText,
    onBack: () -> Unit,
    onFound: (com.akagames.app.games.spades.FoundTable) -> Unit,
    onCode: (String) -> Boolean,
) {
    var code by rememberSaveable { mutableStateOf("") }
    Page("hazari_join_page") {
        Header(text.joinRoom, text.back, onBack)
        Column(Modifier.roomPanel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text.roomsNearby, color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
            if (friends.found.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Gold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(text.searching, color = Color.White.copy(alpha = 0.8f), fontSize = tableSp(13.dp))
                }
                Note(text.noRoomsYet, color = Color.White.copy(alpha = 0.55f))
            }
            for (room in friends.found) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.3f))
                        .clickable(role = Role.Button) { onFound(room) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(room.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text.join, color = Gold, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.roomPanel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Note(text.orTypeCode)
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(24) },
                label = { Text(text.enterCode) },
                singleLine = true,
                isError = friends.problem != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (code.isNotBlank()) onCode(code) }),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("hazari_code"),
            )
            friends.problem?.let { Note(problemText(it, text), color = HzRed) }
            BigButton(text.join, code.isNotBlank(), { onCode(code) }, Modifier.fillMaxWidth().testTag("hazari_join_code"))
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun GuestLobby(friends: FriendsUi, text: HazariText, onLeave: () -> Unit) {
    Page("hazari_guest_lobby") {
        Header(friends.hostName, text.leaveRoom, onLeave)
        Column(Modifier.roomPanel(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text.players, color = Gold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
            friends.seats.forEachIndexed { i, seat -> SeatRow(i, seat, mine = i == friends.mySeat, text = text, onCpu = null) }
            Note(text.target(friends.target), color = Color.White.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = Gold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(text.onlyHostStarts, color = Color.White, fontSize = tableSp(14.dp))
            }
            if (friends.reconnecting) Note(text.lostConnection, color = HzRed)
        }
    }
}
