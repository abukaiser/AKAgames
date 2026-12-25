package com.akagames.app.games.glowgrid

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.data.SavedGame
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundPrefs
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberBest
import com.akagames.app.ui.rememberGameHaptics
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.launch
import kotlin.math.pow

object GlowGridGame {
    const val ID = "glowgrid"
    /** Quest levels cleared, kept beside the Classic best score (which is under [ID]). */
    const val QUEST_RECORD = "${ID}_quest"
    const val STYLE = "style"

    /** This game's own sounds, loaded when it is opened so that no other game waits for them. */
    val sounds = listOf(Sfx.GlowPlace, Sfx.GlowBurst, Sfx.GlowBlast)

    val rules = listOf(
        "Drag a piece from the tray onto the board. It floats above your finger, and a shadow shows where it will land.",
        "Fill a whole row or column and it bursts, making room for more. The squares about to burst light up before you let go.",
        "Pieces can't be turned. When all three are played, you get three more. Every deal can be played in some order, so look before you drop.",
        "Bursting several lines with one piece scores far more: 10 for one, 30 for two, 60 for three.",
        "Keep a streak going by bursting a line at least once in every three pieces: each burst in a row multiplies your points.",
        "Clear the whole board for ${GlowRules.BOARD_CLEAR} extra points.",
        "The round ends when none of the pieces left fits. A faded piece has no room right now.",
        "Undo takes back a piece, three times a round.",
        "Classic goes on for as long as you can. In Quest, each level starts with blocks on the board: burst every line that holds a star to clear it.",
        "You can switch between Classic and Quest at any time. Each keeps its place.",
        "If dragging is hard, tap a piece and then tap the board.",
    )

    /** "Best: 1200 · Quest level 5", for what has been played. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val parts = listOfNotNull(bests[ID]?.let { "Best: $it" }, bests[QUEST_RECORD]?.let { "Quest level $it" })
        return parts.joinToString(" · ").ifEmpty { null }
    }

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { GlowViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val game = ui.game
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val prefs by rememberGamePrefs(ID)
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        val soundPrefs = SoundPrefs.from(prefs ?: emptyMap())
        val sound = rememberGameSound(soundPrefs.on, soundPrefs.volume)
        val haptics = rememberGameHaptics()
        val best by rememberBest(ID)
        val questBest by rememberBest(QUEST_RECORD)
        var showSettings by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(container) { container.sounds.prepare(sounds) }

        ContinueSavedGame(ID) { vm.resume(it) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = !game.over && vm.anyActive,
            result = resultFor(ui),
            onRestart = vm::restart,
            onExit = {
                container.background.launch { vm.bank() }
                // This round is finished, but the other mode's may not be: it is kept without asking.
                if (game.over) vm.snapshot()?.let { (values, about) ->
                    container.background.launch { SavedGame.save(container.gamePrefs, ID, values, about) }
                }
                onExit()
            },
            save = GameSave(ID, auto = true, vm::snapshot),
            actions = {
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "Game settings") }
            },
            stats = {
                if (game.mode == GlowMode.Quest) {
                    StatChip("Level", game.level.toString(), accent)
                    StatChip("Stars left", game.gemsLeft.toString(), accent)
                    ScoreChip(game.score, ui.round, accent)
                } else {
                    ScoreChip(game.score, ui.round, accent)
                    StatChip("Best", maxOf(best ?: 0, game.score).toString(), accent)
                    StatChip("Streak", "×${game.streak}", accent)
                }
            },
            controls = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = vm::undo,
                        enabled = ui.canUndo,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("glow_undo"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(ui.undosLeft.toString(), Modifier.clearAndSetSemantics { contentDescription = "Undo, ${ui.undosLeft} left" })
                    }
                    ModePicker(game.mode, Modifier.weight(1f)) { vm.choose(it, (questBest ?: 0) + 1) }
                }
            },
        ) {
            GlowStage(
                ui, GlowStyle.byKey(prefs?.get(STYLE)), accent,
                onPick = { sound.play(Sfx.Click) },
                onPlay = { slot, col, row -> vm.play(slot, col, row)?.also { heard(it, sound); if (it.lines > 0) haptics.result() } },
            )
        }

        if (showSettings) {
            var volume by remember { mutableFloatStateOf(soundPrefs.volume) }
            val style = GlowStyle.byKey(prefs?.get(STYLE))
            GameSettingsDialog(onDismiss = { showSettings = false }) {
                SettingSection("Look")
                SettingChoiceRow("Blocks", GlowStyle.entries.map { it.label }, style.ordinal, { save(STYLE, GlowStyle.entries[it].key) })
                SettingSection("Sound")
                SoundSettingRows(
                    sound = soundPrefs.copy(volume = volume),
                    onSound = { on -> save("sound", if (on) "on" else "off") },
                    onVolume = { volume = it },
                    onPreview = { save("volume", volume.toString()); sound.preview(Sfx.GlowBurst, volume) },
                    haptics = LocalAppSettings.current.haptics,
                    onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                )
            }
        }
    }

    /** A soft knock for a piece; for a burst a chime that climbs the scale as the streak grows. */
    private fun heard(move: GlowMove, sound: GameSound) {
        if (move.lines > 0) {
            val note = SCALE[(move.state.streak - 1).coerceIn(0, SCALE.lastIndex)]
            sound.play(if (move.lines > 1) Sfx.GlowBlast else Sfx.GlowBurst, 2f.pow(note / 12f))
        } else {
            sound.play(Sfx.GlowPlace)
        }
        if (move.state.won) sound.play(Sfx.GameWin) else if (move.state.over) sound.play(Sfx.HandLose)
    }

    private val SCALE = intArrayOf(0, 2, 4, 7, 9, 12)

    private fun resultFor(ui: GlowUi): RoundResult? {
        val g = ui.game
        return when {
            g.won -> RoundResult(ResultKind.Win, "Level ${g.level} cleared!", "Every star is yours, with ${g.score} points.", again = "Next level")
            !g.over -> null
            g.mode == GlowMode.Quest -> RoundResult(ResultKind.Loss, "No room left", "${g.gemsLeft} ${if (g.gemsLeft == 1) "star" else "stars"} to go on level ${g.level}. The pieces will be different next time.", again = "Try again")
            ui.newBest -> RoundResult(ResultKind.Win, "New best: ${g.score}!", "No piece fits any more.")
            else -> RoundResult(ResultKind.Draw, "${g.score} points", "No piece fits any more.")
        }
    }
}

/** The score, counting up to its new value; a new round starts straight from nothing. */
@Composable
private fun ScoreChip(score: Int, round: Int, accent: Color) {
    val reduced = LocalReducedMotion.current
    androidx.compose.runtime.key(round) {
        val shown by animateIntAsState(score, if (reduced) snap() else tween(350), label = "score")
        Box(Modifier.testTag("glow_score")) { StatChip("Score", shown.toString(), accent) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModePicker(mode: GlowMode, modifier: Modifier, onMode: (GlowMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier) {
        GlowMode.entries.forEachIndexed { i, m ->
            SegmentedButton(
                selected = mode == m,
                onClick = { onMode(m) },
                shape = SegmentedButtonDefaults.itemShape(i, GlowMode.entries.size, RoundedCornerShape(8.dp)),
                icon = {},
                modifier = Modifier.heightIn(min = 48.dp).testTag("glow_mode_${m.key}"),
            ) {
                // Very large text would not fit two to a row on a small phone.
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.4f))) {
                    Text(m.name, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
