package com.akagames.app.games.carrom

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.semantics.contentDescription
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
import com.akagames.app.games.spades.AvatarDialog
import com.akagames.app.games.spades.FoundTable
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesPlayers
import com.akagames.app.games.spades.tableSp

/**
 * Carrom with friends: open or join a room on the same Wi-Fi, the lobby, then the shared table.
 * Everything here works over the local network only; there is no internet play.
 */
@Composable
internal fun CarromFriendsScreen(
    vm: CarromFriendsViewModel,
    friends: CarromFriendsUi,
    ui: CarromUi,
    frame: State<TableFrame>,
    settings: CarromSettings,
    you: Player,
    onSave: (String, String) -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onSound: () -> Unit,
    onExit: () -> Unit,
) {
    if (friends.step in setOf(CarromFriendsStep.Hosting, CarromFriendsStep.Connecting, CarromFriendsStep.Waiting, CarromFriendsStep.Playing)) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    val leaveLabel = if (friends.isHost) "Close the room" else "Leave the room"
    val exit = { vm.back(); onExit() }

    when (friends.step) {
        CarromFriendsStep.Menu -> {
            BackHandler(onBack = exit)
            FriendsMenu(settings, you, onSave, exit, onHost = { vm.host(you.name, you.avatar, settings.players, settings.rules(settings.lastMode), settings.level) }, onJoin = vm::browse)
        }
        CarromFriendsStep.Hosting -> {
            BackHandler { leaving = true }
            HostLobby(friends, onBack = { leaving = true }, vm)
        }
        CarromFriendsStep.Joining -> {
            BackHandler(onBack = vm::back)
            JoinPage(friends, vm::back, { vm.join(it, you.name, you.avatar, settings.clientId) }, { vm.join(it, you.name, you.avatar, settings.clientId) })
        }
        CarromFriendsStep.Connecting -> {
            BackHandler(onBack = vm::back)
            Busy("Joining the room…", "Cancel", vm::back)
        }
        CarromFriendsStep.Waiting -> {
            BackHandler { leaving = true }
            CarromPage("${friends.hostName}'s room", { leaving = true }, "carrom_guest_lobby") {
                Seats(friends, null)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = CarromGold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (friends.reconnecting) "Connection lost. Trying again…" else "Waiting for the host to start", color = Color.White, fontSize = tableSp(14.dp))
                }
            }
        }
        CarromFriendsStep.Playing -> {
            BackHandler { if (ui.phase == CarromPhase.Over) leaving = true else menu = !menu }
            CarromPlay(
                vm.table, ui, frame, settings,
                PlayActions(
                    onMenu = { menu = true }, onResume = { menu = false }, onRestart = null, onSettings = onSettings, onHelp = onHelp,
                    onQuit = { leaving = true }, onPlayAgain = if (friends.isHost) vm::rematch else null, onSound = onSound,
                ),
                menuOpen = menu, quitLabel = leaveLabel,
            )
            if (friends.reconnecting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(enabled = false) {}) {
                Busy("Connection lost. Trying to get back to the table…", "Leave the room", vm::back)
            }
        }
        CarromFriendsStep.Ended -> {
            BackHandler(onBack = vm::back)
            Busy(friends.problem?.text ?: CarromProblem.Closed.text, "OK", vm::back, busy = false)
        }
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("$leaveLabel?") },
        text = { Text(if (friends.isHost) "The match ends for everyone in it." else "The computer plays on in your place.") },
        confirmButton = { TextButton(onClick = { leaving = false; menu = false; vm.back() }) { Text(leaveLabel) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Stay") } },
    )
}

@Composable
private fun Busy(message: String, action: String, onAction: () -> Unit, busy: Boolean = true) {
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("carrom_busy"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        if (busy) CircularProgressIndicator(color = CarromGold)
        Text(message, color = Color.White, fontSize = tableSp(16.dp), lineHeight = tableSp(22.dp), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        PlainButton(action, onAction, Modifier.widthIn(min = 180.dp))
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = CarromGold, unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
    focusedLabelColor = CarromGold, unfocusedLabelColor = Soft, cursorColor = CarromGold,
)

/** Your name and picture, as the others see them. */
@Composable
internal fun ProfileRow(settings: CarromSettings, you: Player, onSave: (String, String) -> Unit) {
    var name by rememberSaveable(settings.name.isEmpty()) { mutableStateOf(settings.name) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { picking = true }.semantics { contentDescription = "Change your picture" }) { Portrait(you, 56.dp, CarromGold) }
        Spacer(Modifier.width(12.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(CarromSettings.MAX_NAME).replace('\n', ' '); onSave(CarromSettings.NAME, name.trim()) },
            label = { Text("Your name") }, singleLine = true, colors = fieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f).testTag("carrom_name"),
        )
    }
    if (picking) AvatarDialog(settings.avatar, { onSave(CarromSettings.AVATAR, it); picking = false }, { picking = false })
}

@Composable
private fun FriendsMenu(settings: CarromSettings, you: Player, onSave: (String, String) -> Unit, onBack: () -> Unit, onHost: () -> Unit, onJoin: () -> Unit) = CarromPage("Play with friends", onBack, "carrom_friends_menu") {
    CarromPanel {
        Note("Everyone plays on their own phone. Connect all the phones to the same Wi-Fi, or to one phone's hotspot. No internet is needed.", color = Color.White)
        ProfileRow(settings, you, onSave)
    }
    CarromPanel {
        PanelTitle("Open a room")
        PlayersChoice(settings.players) { onSave(CarromSettings.PLAYERS, it.toString()) }
        if (settings.players == 4) Note("Partners sit across the board. You choose yours in the room.")
        Choices("Mode", CarromMode.entries.map { it.short }, settings.lastMode.ordinal, { onSave(CarromSettings.MODE, CarromMode.entries[it].id) })
        GoldButton("Create room", onHost, Modifier.fillMaxWidth().testTag("carrom_host"))
    }
    CarromPanel {
        PanelTitle("Join a room")
        PlainButton("Find a friend's room", onJoin, Modifier.fillMaxWidth().testTag("carrom_join"), Icons.AutoMirrored.Filled.Login)
    }
}

@Composable
private fun HostLobby(friends: CarromFriendsUi, onBack: () -> Unit, vm: CarromFriendsViewModel) = CarromPage("Your room", onBack, "carrom_host_lobby") {
    val context = LocalContext.current
    CarromPanel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val code = friends.code
            when {
                code != null -> {
                    Note("Room code")
                    Text(code, color = CarromGold, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, fontSize = tableSp(38.dp), letterSpacing = 4.sp, modifier = Modifier.testTag("carrom_code_shown"))
                    Note("Friends find this room under Join, or type the code.", align = TextAlign.Center)
                    friends.address?.let { Note("Address: $it", color = Color.White.copy(alpha = 0.5f)) }
                    PlainButton("Share invitation", {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                            Intent.EXTRA_TEXT,
                            "Play Carrom with me on AKAgames! Join the same Wi-Fi, open Carrom, Play with friends, Find a friend's room, and type the code $code",
                        )
                        runCatching { context.startActivity(Intent.createChooser(send, "Share invitation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, Modifier.fillMaxWidth(), Icons.Filled.Share)
                }
                friends.problem != null -> Note(friends.problem.text, color = CarromRed, align = TextAlign.Center)
                else -> CircularProgressIndicator(color = CarromGold, modifier = Modifier.size(28.dp))
            }
        }
    }
    Seats(friends, vm)
    GoldButton("Start match", vm::startMatch, Modifier.fillMaxWidth().testTag("carrom_friends_start"))
    Note("The computer plays for any empty seat.", align = TextAlign.Center)
}

/** Who sits where; the host ([vm] given) can move them. */
@Composable
private fun Seats(friends: CarromFriendsUi, vm: CarromFriendsViewModel?) = CarromPanel {
    PanelTitle("${friends.rules.mode.title} · ${friends.seats.size} players")
    if (friends.rules.mode == CarromMode.Freestyle) Note("First to ${friends.rules.target} points")
    if (friends.seats.size == 4) {
        for (team in 0..1) {
            Note(if (team == 0) "Team white" else "Team black", color = CarromGold)
            for (i in friends.seats.indices) if (CarromMatch.teamOf(i) == team) SeatRow(i, friends, vm)
        }
    } else {
        for (i in friends.seats.indices) SeatRow(i, friends, vm)
    }
}

@Composable
private fun SeatRow(i: Int, friends: CarromFriendsUi, vm: CarromFriendsViewModel?) {
    val seat = friends.seats[i]
    val player = when (seat) {
        is Seat.Friend -> Player(seat.name, null, 0, "friend$i", seat.avatar)
        is Seat.Cpu -> SpadesPlayers.byId(seat.id)
        Seat.Empty -> null
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (i == friends.mySeat) CarromGold.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.3f)).padding(8.dp).testTag("carrom_seat_$i")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (player != null) Portrait(player, 40.dp) else Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text((player?.name ?: "Empty seat") + if (i == friends.mySeat) " (you)" else "", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val (status, color) = when (seat) {
                    is Seat.Friend -> if (i == 0) "Host" to CarromGold else if (seat.connected) "Connected" to CarromGreen else "Disconnected" to CarromRed
                    is Seat.Cpu -> "Computer" to Soft
                    Seat.Empty -> "Waiting for a friend" to Soft
                }
                Text(status, color = color, fontSize = tableSp(12.dp))
            }
        }
        if (vm != null && i > 0 && (seat !is Seat.Cpu || friends.seats.size == 4 && i != 2)) Row(Modifier.align(Alignment.End)) {
            if (friends.seats.size == 4 && i != 2) TextButton(onClick = { vm.makePartner(i) }, modifier = Modifier.testTag("carrom_partner_$i")) { Text("Make partner", color = CarromGold, fontWeight = FontWeight.Bold) }
            if (seat !is Seat.Cpu) TextButton(onClick = { vm.seatCpu(i) }) { Text(if (seat is Seat.Friend) "Remove" else "Use computer", color = CarromGold, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun JoinPage(friends: CarromFriendsUi, onBack: () -> Unit, onFound: (FoundTable) -> Unit, onCode: (String) -> Boolean) = CarromPage("Join a room", onBack, "carrom_join_page") {
    var code by rememberSaveable { mutableStateOf("") }
    CarromPanel {
        PanelTitle("Rooms nearby")
        if (friends.found.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = CarromGold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Note("Looking for rooms on this Wi-Fi…")
        }
        for (room in friends.found) Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.3f)).clickable(role = Role.Button) { onFound(room) }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(room.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Join", color = CarromGold, fontWeight = FontWeight.Bold)
        }
    }
    CarromPanel {
        Note("Or type the code on the host's screen")
        OutlinedTextField(
            value = code, onValueChange = { code = it.take(24) }, label = { Text("Room code") }, singleLine = true, isError = friends.problem != null, colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { if (code.isNotBlank()) onCode(code) }),
            modifier = Modifier.fillMaxWidth().testTag("carrom_code"),
        )
        friends.problem?.let { Note(it.text, color = CarromRed) }
        GoldButton("Join", { onCode(code) }, Modifier.fillMaxWidth().testTag("carrom_join_code"), enabled = code.isNotBlank())
    }
}
