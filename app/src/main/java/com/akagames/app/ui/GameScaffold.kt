package com.akagames.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.akagames.app.data.SavedGame
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.akagames.app.theme.LocalDarkTheme
import kotlinx.coroutines.launch
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.styleBackdrop
import com.akagames.app.theme.stylePanel
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.Navy950
import com.akagames.app.theme.NumberStyle

enum class ResultKind { Win, Draw, Loss }

/** How a round ended; [again] is the button that starts the next one. */
data class RoundResult(val kind: ResultKind, val title: String, val detail: String? = null, val again: String = "Play again")

private enum class PendingAction { Leave, Restart }

/** What a game's own header buttons and settings can ask the scaffold to do (with the usual confirmations). */
class GameControls internal constructor(
    val requestLeave: () -> Unit,
    val requestRestart: () -> Unit,
    val showHelp: () -> Unit,
    /** Does something that ends the round, first asking if one is in progress. */
    val requestEnd: (() -> Unit) -> Unit,
)

/**
 * Shared layout for every game: header (Back, title, How to play, Restart), stats, an optional
 * one-line hint, a centred square board, and a bottom area that shows either the game's controls
 * or the result panel.
 *
 * Back and Restart ask for confirmation while [roundActive] is true; once a round has ended they act
 * immediately. With [save], Back asks instead whether to save the game to carry on later. [onInterrupt] is called whenever a dialog covers the board, so timed games can pause.
 *
 * With [fullBleed] the board fills everything under the header, edge to edge, and the game draws
 * its own stats and hint; the controls area then only shows the result panel.
 *
 * With [edgeToEdge] as well, the board also runs under the system bars and the camera cutout, to the
 * very edges of the screen; the game then keeps its own buttons clear of them (see [WindowInsets.safeDrawing]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameScaffold(
    title: String,
    accent: Color,
    howToPlay: List<String>,
    roundActive: Boolean,
    result: RoundResult?,
    onRestart: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    fullBleed: Boolean = false,
    edgeToEdge: Boolean = false,
    actions: @Composable RowScope.(GameControls) -> Unit = {},
    topBar: (@Composable (GameControls) -> Unit)? = null,
    onInterrupt: () -> Unit = {},
    /** Lets Back, mid-round, offer to save the game for later; see [GameSave] and [ContinueSavedGame]. */
    save: GameSave? = null,
    stats: @Composable FlowRowScope.() -> Unit = {},
    controls: @Composable ColumnScope.() -> Unit = {},
    board: @Composable (side: Dp) -> Unit,
) {
    var pending by rememberSaveable { mutableStateOf<PendingAction?>(null) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val confirmLeave = LocalAppSettings.current.confirmLeave
    val haptics = rememberGameHaptics()

    // A stronger buzz when a round ends (if vibration is on in Settings).
    val ended = result != null
    LaunchedEffect(ended) { if (ended) haptics.result() }

    val container = appContainer()
    val autoSave = rememberUpdatedState(save?.takeIf { it.auto })
    // Whether this round has been kept by itself, and whether the player has settled what becomes of it.
    var kept by rememberSaveable { mutableStateOf(false) }
    val settled = remember { booleanArrayOf(false) }
    fun keep(): Boolean {
        val s = autoSave.value ?: return false
        val (values, about) = s.snapshot() ?: return false
        container.background.launch { SavedGame.save(container.gamePrefs, s.gameId, values, about) }
        kept = true
        return true
    }
    fun drop() {
        val s = autoSave.value ?: return
        if (kept) container.background.launch { SavedGame.clear(container.gamePrefs, s.gameId) }
        kept = false
    }
    val roundOn = rememberUpdatedState(roundActive)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (roundOn.value && !settled[0]) keep() }
    val wasOn = remember { booleanArrayOf(false) }
    LaunchedEffect(roundActive) {
        if (roundActive) settled[0] = false
        // The round is over: nothing of it to carry on with (but a game may have another one waiting).
        else if (wasOn[0] && !settled[0] && kept && !keep()) drop()
        wasOn[0] = roundActive
    }
    fun leave() { drop(); settled[0] = true; onExit() }
    fun restart() { drop(); onRestart() }

    var ending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun request(action: PendingAction) {
        if (roundActive && confirmLeave) {
            onInterrupt()
            pending = action
        } else when (action) {
            // Not asked: the round is kept, as in the games with a front page of their own.
            PendingAction.Leave -> if (roundActive && keep()) { settled[0] = true; onExit() } else if (roundActive) leave() else onExit()
            PendingAction.Restart -> restart()
        }
    }

    BackHandler { request(PendingAction.Leave) }
    val controls = remember(roundActive, confirmLeave, onExit, onRestart) {
        GameControls(
            requestLeave = { request(PendingAction.Leave) },
            requestRestart = { request(PendingAction.Restart) },
            showHelp = { onInterrupt(); showHelp = true },
            requestEnd = { end -> if (roundActive && confirmLeave) { onInterrupt(); ending = end } else end() },
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .styleBackdrop(currentLook())
            .then(if (edgeToEdge) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing)),
    ) {
        if (topBar != null) {
            topBar(controls)
        } else {
            GameHeader(
                title = title,
                accent = accent,
                onBack = controls.requestLeave,
                onHelp = controls.showHelp,
                onRestart = controls.requestRestart,
                actions = { actions(controls) },
            )
            if (!fullBleed) FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = stats,
            )
        }
        if (fullBleed) {
            // The game shows its own hint on the board.
        } else if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            Spacer(Modifier.size(8.dp))
        }
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(if (fullBleed) PaddingValues(0.dp) else PaddingValues(horizontal = 16.dp, vertical = 4.dp))
                // A light tick on every touch of the board; observed only, never consumed.
                .pointerInput(haptics) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        haptics.tick()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val side = minOf(maxWidth, maxHeight, 520.dp)
            board(side)
        }
        val reduced = LocalReducedMotion.current
        AnimatedContent(
            targetState = result,
            transitionSpec = {
                if (reduced) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 } + scaleIn(tween(260), 0.92f)) togetherWith
                        fadeOut(tween(120))
                }
            },
            label = "result",
            modifier = Modifier.fillMaxWidth(),
        ) { shown ->
            Column(
                if (fullBleed && shown == null) Modifier.fillMaxWidth()
                else Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (shown != null) {
                    ResultPanel(shown, accent, onPlayAgain = onRestart, onBackToGames = onExit)
                } else {
                    controls()
                }
            }
        }
    }

    val saving = pending == PendingAction.Leave && save != null
    if (saving && save != null) {
        AlertDialog(
            modifier = Modifier.testTag("save_game"),
            onDismissRequest = { pending = null },
            title = { Text("Save this game?") },
            text = { Text("Save it to carry on from here next time you open the game, or leave without saving.") },
            // Three choices, one under the other, so they fit on a narrow screen and with large text.
            confirmButton = {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            pending = null
                            val snapshot = save.snapshot()
                            if (snapshot != null) {
                                val (values, about) = snapshot
                                container.background.launch { SavedGame.save(container.gamePrefs, save.gameId, values, about) }
                            }
                            settled[0] = true
                            onExit()
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Save") }
                    TextButton(onClick = {
                        pending = null
                        leave()
                    }) { Text("Don't save") }
                    TextButton(onClick = { pending = null }) { Text("Keep playing") }
                }
            },
        )
    }

    pending?.takeIf { !saving }?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (action == PendingAction.Leave) "Leave this round?" else "Restart this round?") },
            text = { Text("Your current progress will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    if (action == PendingAction.Leave) leave() else restart()
                }) { Text(if (action == PendingAction.Leave) "Leave" else "Restart") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Keep playing") } },
        )
    }

    ending?.let { end ->
        AlertDialog(
            modifier = Modifier.testTag("end_round"),
            onDismissRequest = { ending = null },
            title = { Text("End this round?") },
            text = { Text("Your current progress will be lost.") },
            confirmButton = { TextButton(onClick = { ending = null; end() }) { Text("End") } },
            dismissButton = { TextButton(onClick = { ending = null }) { Text("Keep playing") } },
        )
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("How to play") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    howToPlay.forEach { rule ->
                        val step = HELP_STEP.find(rule)
                        when {
                            // "# Title" starts a section.
                            rule.startsWith("# ") -> Text(
                                rule.removePrefix("# "),
                                color = accent,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                            )
                            // "1. Do this" is a numbered step.
                            step != null -> Row {
                                Text("${step.groupValues[1]}.  ", color = accent, style = MaterialTheme.typography.bodyMedium)
                                Text(rule.substring(step.range.last + 1), style = MaterialTheme.typography.bodyMedium)
                            }
                            else -> Row {
                                Text("•  ", color = accent, style = MaterialTheme.typography.bodyMedium)
                                Text(rule, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHelp = false }) { Text("Got it") } },
        )
    }
}

/** A numbered step in How to play: "1. " at the start of the line. */
private val HELP_STEP = Regex("""^(\d{1,2})\. """)

@Composable
private fun GameHeader(
    title: String,
    accent: Color,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onRestart: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to games")
        }
        Box(Modifier.size(10.dp).background(accent, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
        IconButton(onClick = onHelp) {
            Icon(AkaIcons.Help, contentDescription = "How to play")
        }
        IconButton(onClick = onRestart) {
            Icon(Icons.Filled.Refresh, contentDescription = "Restart")
        }
    }
}

/** A compact label/value pill used for scores, moves and turns above the board. */
@Composable
fun StatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .stylePanel(currentLook(), MaterialTheme.shapes.medium, accent = accent)
            .semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge.merge(NumberStyle), color = accent)
        }
    }
}

@Composable
private fun ResultPanel(result: RoundResult, accent: Color, onPlayAgain: () -> Unit, onBackToGames: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .stylePanel(currentLook(), MaterialTheme.shapes.large, accent = accent, solid = true)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = result.title,
                style = MaterialTheme.typography.headlineSmall,
                color = if (result.kind == ResultKind.Loss) MaterialTheme.colorScheme.error else accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            result.detail?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.size(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onPlayAgain,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(result.again) }
                OutlinedButton(onClick = onBackToGames, shape = RoundedCornerShape(8.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Back to games")
                }
            }
        }
    }
}

/** Readable content colour on top of a game accent fill. */
@Composable
fun onAccentColor(): Color = if (LocalDarkTheme.current) Navy950 else Color.White
