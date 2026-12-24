package com.akagames.app.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.akagames.app.GameDefinition
import com.akagames.app.GameRegistry
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.PasswordDialog

/**
 * The password for Settings > Games > Active Games. It keeps friends from switching games on by
 * themselves; it is not a real secret, since it ships inside the app.
 */
object ActiveGamesLock {
    const val PASSWORD = "5220"

    fun isPassword(input: String): Boolean = input.trim() == PASSWORD
}

/**
 * Settings > Games > Active Games: after the password, a switch for every game. Nothing changes until
 * Done, which passes the IDs of the games switched on to [onDone]. The unlocked state is deliberately
 * not saved, so closing the dialog or recreating the screen always locks it again.
 */
@Composable
fun ActiveGamesDialog(active: Set<String>, onDone: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var unlocked by remember { mutableStateOf(false) }
    if (!unlocked) {
        PasswordDialog(
            title = "Active Games",
            prompt = "Enter the password to choose which games can be played.",
            tag = "active_games",
            isCorrect = ActiveGamesLock::isPassword,
            onUnlocked = { unlocked = true },
            onDismiss = onDismiss,
        )
        return
    }

    var selected by remember { mutableStateOf(active) }
    AlertDialog(
        onDismissRequest = onDismiss,
        // A stray tap beside the dialog must not throw the choices away.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("Active Games") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("active_games_list")) {
                Text("Games that are on can be played. The others stay locked.", Modifier.padding(bottom = 8.dp))
                GameRegistry.all.forEach { game ->
                    ActiveGameRow(game, game.id in selected) { on ->
                        selected = if (on) selected + game.id else selected - game.id
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(selected) }, modifier = Modifier.testTag("active_games_done")) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ActiveGameRow(game: GameDefinition, on: Boolean, onChange: (Boolean) -> Unit) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .toggleable(value = on, onValueChange = onChange, role = Role.Switch)
            .testTag("active_game_${game.id}")
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(game.artwork),
            contentDescription = null,
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = 0.16f)),
        )
        Text(
            game.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Switch(checked = on, onCheckedChange = null)
    }
}
