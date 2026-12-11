package com.akagames.app.ui.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.BuildConfig
import com.akagames.app.update.UpdateLogic
import com.akagames.app.update.VersionNotes
import kotlin.math.roundToInt

/** The second line of the "Check for updates" row. */
@Composable
fun updateRowText(state: UpdateState): String = when (state) {
    is UpdateState.Downloading -> "Downloading version ${state.release.version}: ${(state.fraction * 100).roundToInt()}%"
    is UpdateState.ReadyToInstall -> "Version ${state.release.version} is ready to install"
    is UpdateState.Available -> "Version ${state.release.version} is available"
    else -> "You have version ${BuildConfig.VERSION_NAME}"
}

/** Settings > Updates > Check for updates: check, download with progress, then Android's installer. */
@Composable
fun UpdateDialog(vm: UpdateViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val close = { vm.dismiss(); onDismiss() }

    // Back from Android's "Install unknown apps" switch.
    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }

    when (val s = state) {
        UpdateState.Idle, UpdateState.Checking -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Check for updates") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text("Looking for a new version…", Modifier.padding(start = 16.dp))
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("Close") } },
        )
        is UpdateState.UpToDate -> AlertDialog(
            onDismissRequest = close,
            title = { Text("You're up to date") },
            text = { Text("AKAgames ${BuildConfig.VERSION_NAME} is the newest version.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        is UpdateState.Available -> {
            val apk = s.release.apk
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Version ${s.release.version} is available") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("You have version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (s.release.notes.isNotEmpty()) {
                            Text("What's new", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                            NoteItems(s.release.notes)
                        }
                        Text(
                            if (apk != null) "Download size: ${UpdateLogic.formatSize(apk.sizeBytes)}. Your scores and settings are kept." else "This version has no download here. It opens on GitHub instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.download(s.release) }) {
                        Text(if (apk != null) "Update to ${s.release.version}" else "Open GitHub")
                    }
                },
                dismissButton = { TextButton(onClick = close) { Text("Later") } },
            )
        }
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = onDismiss, // keeps downloading; reopening shows the progress
            title = { Text("Downloading ${s.release.version}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth())
                    Text("${(s.fraction * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Hide") } },
            dismissButton = { TextButton(onClick = { vm.cancelDownload() }) { Text("Cancel") } },
        )
        is UpdateState.ReadyToInstall -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Ready to install ${s.release.version}") },
            text = { Text(if (s.needsPermission) "Android needs your permission once: turn on \"Allow from this source\" for AKAgames, then come back and tap Install." else "Android will ask \"Do you want to update this app?\". Tap Update. AKAgames closes for a moment while it is updated.") },
            confirmButton = {
                TextButton(onClick = { vm.install() }) {
                    Text(if (s.needsPermission) "Allow installing" else "Install")
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Later") } },
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Update not possible") },
            text = { Text(s.message) },
            confirmButton = {
                TextButton(onClick = { if (s.release != null) vm.download(s.release) else vm.check() }) {
                    Text("Try again")
                }
            },
            dismissButton = { TextButton(onClick = close) { Text("Close") } },
        )
    }
}

/** Settings > Updates > Version history: what changed in each version, newest first. */
@Composable
fun VersionHistoryDialog(vm: UpdateViewModel, onDismiss: () -> Unit) {
    val history = remember { vm.versionHistory() }
    val current = UpdateLogic.baseVersion(BuildConfig.VERSION_NAME)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Version history") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(history, key = { it.version }) { notes ->
                    Column {
                        val isCurrent = notes.version == current
                        Text(
                            if (isCurrent) "Version ${notes.version} (this version)" else "Version ${notes.version}",
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        NoteItems(notes.items)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Shown once after the app was updated: "AKAgames was updated" with what is new. */
@Composable
fun UpdatedNoticeDialog(notes: VersionNotes, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AKAgames was updated") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("You now have version ${notes.version}.")
                if (notes.items.isNotEmpty()) {
                    Text("What's new", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    NoteItems(notes.items)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun NoteItems(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            Row {
                Text("•", Modifier.padding(end = 8.dp))
                Text(item, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
