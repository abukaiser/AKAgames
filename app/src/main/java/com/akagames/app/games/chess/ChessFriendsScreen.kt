package com.akagames.app.games.chess

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.CarromGreen
import com.akagames.app.games.carrom.CarromPage
import com.akagames.app.games.carrom.CarromPanel
import com.akagames.app.games.carrom.CarromRed
import com.akagames.app.games.carrom.CarromSettings
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PanelTitle
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.carrom.ProfileRow
import com.akagames.app.games.carrom.Soft
import com.akagames.app.games.spades.FoundTable
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameSound
import kotlinx.coroutines.delay

/**
 * Chess with a friend: open or join a room on the same Wi-Fi, wait in the lobby, then play on both phones.
 * Everything here works over the local network only, like the app's other games.
 */
@Composable
internal fun ChessFriendsScreen(
    vm: ChessFriendsViewModel, ui: ChessFriendsUi, settings: ChessSettings, you: Player, now: () -> Long, sound: GameSound, haptics: GameHaptics,
    onSave: (String, String) -> Unit, onSettings: () -> Unit, onShare: (ChessRecord) -> Unit, onExit: () -> Unit,
) {
    if (ui.step in setOf(ChessFriendsStep.Hosting, ChessFriendsStep.Connecting, ChessFriendsStep.Waiting, ChessFriendsStep.Playing)) {
        val view = LocalView.current
        DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var resigning by rememberSaveable { mutableStateOf(false) }
    val exit = { vm.back(); onExit() }
    val join: (FoundTable) -> Unit = { vm.join(it, settings.name, you.avatar, settings.clientId) }

    when (ui.step) {
        ChessFriendsStep.Menu -> {
            BackHandler(onBack = exit)
            CarromPage("Play with friends", exit, "chess_friends_menu") {
                CarromPanel {
                    Note("Each of you plays on your own phone. Connect both to the same Wi-Fi, or one to the other's hotspot. No internet is needed.", color = Color.White)
                    // The same name and picture row as at the app's other tables.
                    ProfileRow(CarromSettings(name = settings.name, avatar = settings.avatar), you, onSave)
                }
                CarromPanel {
                    PanelTitle("Open a room")
                    TimeChoice(settings.time, onSave)
                    GoldButton("Create room", { vm.host(settings.name, you.avatar, settings.time) }, Modifier.fillMaxWidth().testTag("chess_host"))
                }
                CarromPanel {
                    PanelTitle("Join a room")
                    PlainButton("Find a friend's room", vm::browse, Modifier.fillMaxWidth().testTag("chess_join"), Icons.AutoMirrored.Filled.Login)
                }
            }
        }
        ChessFriendsStep.Hosting -> {
            BackHandler { leaving = true }
            HostLobby(ui, { leaving = true }, vm::start)
        }
        ChessFriendsStep.Joining -> {
            BackHandler(onBack = vm::back)
            JoinPage(ui, vm::back, join) { vm.join(it, settings.name, you.avatar, settings.clientId) }
        }
        ChessFriendsStep.Connecting -> {
            BackHandler(onBack = vm::back)
            Busy("Joining the room…", "Cancel", vm::back)
        }
        ChessFriendsStep.Waiting -> {
            BackHandler { leaving = true }
            CarromPage("${ui.rival?.name ?: "Host"}'s room", { leaving = true }, "chess_guest_lobby") {
                People(ui)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = CarromGold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (ui.reconnecting) "Connection lost. Trying again…" else "Waiting for the host to start", color = Color.White, fontSize = tableSp(14.dp))
                }
            }
        }
        ChessFriendsStep.Playing -> {
            val table = ui.table
            val over = table.game.isOver
            BackHandler { if (over) vm.back() else leaving = true }
            val offeredToMe = ui.drawBy == table.mySide.other
            val away = ui.isHost && ui.rival?.connected == false && !over
            val banner: (@Composable ColumnScope.() -> Unit)? = when {
                away -> { { Away(ui, now, vm::claim) } }
                offeredToMe -> { {
                    Text("${ui.rival?.name} offers a draw", color = CarromGold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlainButton("Accept", { vm.answerDraw(true) }, Modifier.testTag("chess_draw_yes"))
                        PlainButton("Decline", { vm.answerDraw(false) }, Modifier.testTag("chess_draw_no"))
                    }
                } }
                else -> null
            }
            ChessPlay(
                table, settings, ui.me, ui.rival ?: ChessPerson("Friend"), now, sound, haptics,
                ChessActions(
                    onBack = { if (over) vm.back() else leaving = true }, onSettings = onSettings, onMove = { vm.move(it) },
                    onAgain = if (ui.rivalLeft || (!ui.isHost && ui.wantsMore)) null else vm::again,
                    onNew = vm::back, onMenu = exit,
                    onShare = { g -> onShare(ChessRecord(table.startedAt, table.mySide, ui.me.name, ui.rival?.name ?: "Friend", null, table.time, g.end ?: ChessEnd(EndReason.Abandoned, null), g.uci(), 0)) },
                    onDraw = vm::offerDraw, onResign = { resigning = true },
                ),
                subtitle = "With ${ui.rival?.name ?: "a friend"} · ${table.time.full}",
                note = when {
                    ui.drawBy == table.mySide && !over -> "Draw offered. Waiting for an answer"
                    table.myTurn || over -> null
                    else -> "${ui.rival?.name}'s turn" + if (table.game.now.check != null) ", in check" else ""
                },
                againLabel = if (ui.isHost) "Play again" else "Ask for another game",
                againNote = when {
                    ui.rivalLeft -> "${ui.rival?.name} has left the room."
                    ui.isHost && ui.wantsMore -> "${ui.rival?.name} wants to play again!"
                    !ui.isHost && ui.wantsMore -> "Waiting for ${ui.rival?.name} to start the next game…"
                    else -> null
                },
                drawOffered = ui.drawBy == table.mySide, banner = banner,
            )
            if (ui.reconnecting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(enabled = false) {}) {
                Busy("Connection lost. Trying to get back to the game…", "Leave the room", vm::back)
            }
        }
        ChessFriendsStep.Ended -> {
            BackHandler(onBack = vm::back)
            Busy(ui.problem?.text ?: ChessProblem.Closed.text, "OK", vm::back, busy = false)
        }
    }

    val leave = if (ui.isHost) "Close the room" else "Leave the room"
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("$leave?") },
        text = { Text(if (ui.step == ChessFriendsStep.Playing && !ui.table.game.isOver) "You give up this game, and it counts as lost." else "Your friend will see that you have left.") },
        confirmButton = { TextButton(onClick = { leaving = false; vm.back() }) { Text(leave) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Stay") } },
    )
    if (resigning) AlertDialog(
        onDismissRequest = { resigning = false },
        title = { Text("Resign this game?") },
        text = { Text("${ui.rival?.name} wins.") },
        confirmButton = { TextButton(onClick = { resigning = false; vm.resign() }) { Text("Resign") } },
        dismissButton = { TextButton(onClick = { resigning = false }) { Text("Play on") } },
    )
}

/** The friend's phone has dropped out: wait, or after a while take the win. */
@Composable
private fun Away(ui: ChessFriendsUi, now: () -> Long, onClaim: () -> Unit) {
    val since = ui.awaySince ?: return
    var time by remember(since) { mutableLongStateOf(now()) }
    LaunchedEffect(since) { while (true) { time = now(); delay(500) } }
    val left = ChessRoom.CLAIM_MS - (time - since)
    Note("${ui.rival?.name} has lost the connection. The game is waiting for them.", color = CarromRed, align = TextAlign.Center)
    if (left <= 0) PlainButton("Claim the win", onClaim, Modifier.testTag("chess_claim")) else Note("You can claim the win in ${(left + 999) / 1000} s, or keep waiting.")
}

@Composable
private fun Busy(message: String, action: String, onAction: () -> Unit, busy: Boolean = true) {
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("chess_busy"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        if (busy) CircularProgressIndicator(color = CarromGold)
        Text(message, color = Color.White, fontSize = tableSp(16.dp), lineHeight = tableSp(22.dp), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        PlainButton(action, onAction, Modifier.widthIn(min = 180.dp))
    }
}

@Composable
private fun HostLobby(ui: ChessFriendsUi, onBack: () -> Unit, onStart: () -> Unit) = CarromPage("Your room", onBack, "chess_host_lobby") {
    val context = LocalContext.current
    CarromPanel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val code = ui.code
            when {
                code != null -> {
                    Note("Room code")
                    Text(code, color = CarromGold, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, fontSize = tableSp(38.dp), letterSpacing = 4.sp, modifier = Modifier.testTag("chess_code_shown"))
                    Note("Your friend finds this room under Join, or types the code.", align = TextAlign.Center)
                    ui.address?.let { Note("Address: $it", color = Color.White.copy(alpha = 0.5f)) }
                    PlainButton("Invite a friend", {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                            Intent.EXTRA_TEXT,
                            "Play Chess with me on AKAgames! Join the same Wi-Fi, open Chess, Play with friends, Find a friend's room, and type the code $code",
                        )
                        runCatching { context.startActivity(Intent.createChooser(send, "Invite a friend").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, Modifier.fillMaxWidth(), Icons.Filled.Share)
                }
                ui.problem != null -> Note(ui.problem.text, color = CarromRed, align = TextAlign.Center)
                else -> CircularProgressIndicator(color = CarromGold, modifier = Modifier.size(28.dp))
            }
        }
    }
    People(ui)
    GoldButton("Start game", onStart, Modifier.fillMaxWidth().testTag("chess_friends_start"), enabled = ui.rival?.connected == true)
    Note(if (ui.rival == null) "The game can start when your friend has joined." else "Who plays White is drawn by lot; after that you take turns.", align = TextAlign.Center)
}

/** Who is in the room, and the clock. */
@Composable
private fun People(ui: ChessFriendsUi) = CarromPanel {
    PanelTitle("Chess · ${ui.time.full}")
    for ((person, you) in listOf(ui.me to true, ui.rival to false)) Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (you) CarromGold.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.3f)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (person != null) Portrait(Player(person.name, null, 0, "chess", person.avatar), 44.dp) else Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (person == null) "Empty place" else person.name + if (you) " (you)" else "", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val (text, colour) = if (person == null) "Waiting for a friend" to Soft else if (you == ui.isHost) "Host" to CarromGold else "Connected" to CarromGreen
            Text(text, color = colour, fontSize = tableSp(12.dp))
        }
    }
}

@Composable
private fun JoinPage(ui: ChessFriendsUi, onBack: () -> Unit, onFound: (FoundTable) -> Unit, onCode: (String) -> Unit) = CarromPage("Join a room", onBack, "chess_join_page") {
    var code by rememberSaveable { mutableStateOf("") }
    CarromPanel {
        PanelTitle("Rooms nearby")
        if (ui.found.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = CarromGold, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Note("Looking for rooms on this Wi-Fi…")
        }
        for (room in ui.found) Row(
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
            value = code, onValueChange = { code = it.take(24) }, label = { Text("Room code") }, singleLine = true, isError = ui.problem != null,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = CarromGold, unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
                focusedLabelColor = CarromGold, unfocusedLabelColor = Soft, cursorColor = CarromGold,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { if (code.isNotBlank()) onCode(code) }),
            modifier = Modifier.fillMaxWidth().testTag("chess_code"),
        )
        ui.problem?.let { Note(it.text, color = CarromRed) }
        GoldButton("Join", { onCode(code) }, Modifier.fillMaxWidth().testTag("chess_join_code"), enabled = code.isNotBlank())
    }
}
