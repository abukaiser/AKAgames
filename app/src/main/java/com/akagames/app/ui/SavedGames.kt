package com.akagames.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.akagames.app.data.SavedGame
import kotlinx.coroutines.launch

/**
 * What a game gives [GameScaffold] so that leaving a round in progress offers to save it:
 * [snapshot] returns the game as [SavedGame] values with a one-line description of where you are,
 * or null if there is nothing worth saving.
 */
class GameSave(val gameId: String, val snapshot: () -> Pair<Map<String, String>, String>?)

/**
 * When the game was left with a saved game, asks on opening whether to carry on with it or start a
 * new one. [onContinue] gets the saved values and returns false if it could not use them. Either
 * way the save is then removed: it is used once, and leaving again offers to save afresh.
 */
@Composable
fun ContinueSavedGame(gameId: String, onContinue: (Map<String, String>) -> Boolean) {
    val prefs by rememberGamePrefs(gameId)
    val container = appContainer()
    var answered by rememberSaveable(gameId) { mutableStateOf(false) }
    val text = prefs?.get(SavedGame.KEY)
    if (answered || text == null) return
    val about = prefs?.get(SavedGame.ABOUT)
    fun done(carryOn: Boolean) {
        answered = true
        if (carryOn) onContinue(SavedGame.read(text))
        container.background.launch { SavedGame.clear(container.gamePrefs, gameId) }
    }
    AlertDialog(
        modifier = Modifier.testTag("continue_saved_game"),
        // Tapping outside starts afresh this time, but keeps the save for next time.
        onDismissRequest = { answered = true },
        title = { Text("Continue your game?") },
        text = {
            Text(
                "You saved a game when you last left" + (about?.takeIf { it.isNotBlank() }?.let { ": $it." } ?: ".") +
                    " Carry on where you left off, or start a new game?",
            )
        },
        confirmButton = { TextButton(onClick = { done(true) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = { done(false) }) { Text("New game") } },
    )
}
