package com.akagames.app.ui.updates

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.update.UpdateLogic

/**
 * Settings > Updates > Send the App: after the password, shares a link to the latest release's APK
 * through Android's share menu (WhatsApp, e-mail or any other app). The link comes from the same
 * lookup as Check for updates.
 */
@Composable
fun SendAppDialog(vm: UpdateViewModel, onDismiss: () -> Unit) {
    val state by vm.sendApp.collectAsStateWithLifecycle()
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val close = { vm.dismissSendApp(); onDismiss() }

    if (!unlocked) {
        PasswordStep(onUnlocked = { unlocked = true }, onDismiss = close)
        return
    }

    // The link is ready: open the share menu once, from this screen.
    val context = LocalContext.current
    LaunchedEffect(state) {
        val s = state as? SendAppState.Ready ?: return@LaunchedEffect
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, UpdateLogic.SEND_APP_SUBJECT)
            .putExtra(Intent.EXTRA_TEXT, s.message)
        val opened = try {
            context.startActivity(Intent.createChooser(send, "Send the App"))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
        vm.sendAppShown(opened)
    }

    val busy = state is SendAppState.Fetching || state is SendAppState.Ready
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Send the App") },
        text = {
            Column {
                when (val s = state) {
                    SendAppState.Idle -> Text("Share a link to the latest version of AKAgames. Choose WhatsApp, e-mail or any other app, then who to send it to.")
                    SendAppState.Fetching, is SendAppState.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Text("Getting the download link…", Modifier.padding(start = 16.dp))
                    }
                    is SendAppState.Shared -> Text(
                        "The link to version ${s.version} is ready in the app you chose. Pick who to send it to and send it there.",
                        modifier = Modifier.testTag("send_app_shared"),
                    )
                    is SendAppState.Failed -> Text(
                        "Couldn't get the download link. ${s.message}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("send_app_error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.prepareSendApp() }, enabled = !busy, modifier = Modifier.testTag("send_app_share")) {
                Text(
                    when (state) {
                        is SendAppState.Shared -> "Share again"
                        is SendAppState.Failed -> "Try again"
                        else -> "Share"
                    },
                )
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(if (state is SendAppState.Shared) "Done" else "Close") } },
    )
}

@Composable
private fun PasswordStep(onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val submit = {
        if (UpdateLogic.isSendAppPassword(password)) onUnlocked() else wrong = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send the App") },
        text = {
            Column {
                Text("Enter the password to share AKAgames.", Modifier.padding(bottom = 12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; wrong = false },
                    modifier = Modifier.fillMaxWidth().testTag("send_app_password"),
                    label = { Text("Password") },
                    singleLine = true,
                    isError = wrong,
                    supportingText = if (wrong) {
                        { Text("Wrong password. Please try again.") }
                    } else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = password.isNotBlank(), modifier = Modifier.testTag("send_app_unlock")) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
