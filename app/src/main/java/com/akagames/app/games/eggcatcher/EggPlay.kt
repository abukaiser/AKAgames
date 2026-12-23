package com.akagames.app.games.eggcatcher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.theme.Inter
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.NumberStyle
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GamePanelColors

/** The parts of a round that change now and then rather than every frame: what the buttons and panels need. */
internal data class EggHud(
    val mode: EggMode,
    val status: EggStatus,
    val score: Int,
    val halfMisses: Int,
    val basket: Lane,
    val liveEggs: List<Lane>,
    val friendOut: Boolean,
    val notice: EggNotice?,
    /** The last egg has broken and the result can be shown. */
    val finished: Boolean,
    val newBest: Boolean,
)

@Composable
internal fun rememberEggHud(ui: State<EggUiState>): State<EggHud> = remember(ui) {
    derivedStateOf {
        val g = ui.value.game
        EggHud(
            g.mode, g.status, g.score, g.halfMisses, g.basket, g.eggs.filter { it.live }.map { it.lane },
            g.friendOut, g.notice, g.isOver && g.overAge >= EggRules.OVER_SECONDS, ui.value.newBest,
        )
    }
}

/** A round: the handheld's screen and its four buttons, below it on an upright phone and beside it on a sideways one. */
@Composable
internal fun EggPlay(
    ui: State<EggUiState>,
    hud: EggHud,
    accent: Color,
    storedBest: Int,
    soundOn: Boolean,
    onMove: (Lane) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSound: () -> Unit,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
) = CappedFont {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val button = @Composable { lane: Lane, m: Modifier -> LaneButton(lane, hud.basket == lane, accent, onMove, m) }
    val bar = @Composable { TopLine(hud, accent, storedBest, soundOn, onMenu, onSound, onPause) }
    val screen = @Composable { m: Modifier -> GameScreen(ui, hud, onMove, m) }
    Box(
        Modifier
            .fillMaxSize()
            .testTag("egg_play")
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val lane = laneFor(event.key)
                when {
                    lane != null -> { if (event.type == KeyEventType.KeyDown) onMove(lane); true }
                    event.key == Key.Spacebar && (hud.status == EggStatus.Paused || hud.status == EggStatus.Playing || hud.status == EggStatus.Ready) -> {
                        if (event.type == KeyEventType.KeyDown) if (hud.status == EggStatus.Paused) onResume() else onPause()
                        true
                    }
                    else -> false
                }
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                val side = (maxWidth * 0.2f).coerceIn(96.dp, 170.dp)
                Row(Modifier.fillMaxSize()) {
                    ButtonColumn(side) { button(Lane.UpperLeft, it); button(Lane.LowerLeft, it) }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        bar()
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                            screen(Modifier.width(minOf(maxWidth, maxHeight * FIELD_RATIO)))
                        }
                    }
                    ButtonColumn(side) { button(Lane.UpperRight, it); button(Lane.LowerRight, it) }
                }
            } else {
                // The screen is as wide as the phone, unless that would squeeze the buttons.
                val tablet = maxWidth >= 600.dp
                val w = minOf(maxWidth - 12.dp, (maxHeight - 60.dp) * 0.56f * FIELD_RATIO)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    bar()
                    screen(Modifier.width(w))
                    Column(Modifier.weight(1f).widthIn(max = if (tablet) 760.dp else 520.dp).fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                        for (row in listOf(Lane.UpperLeft to Lane.UpperRight, Lane.LowerLeft to Lane.LowerRight)) {
                            Row(Modifier.weight(1f, fill = false).heightIn(max = if (tablet) 230.dp else 176.dp)) {
                                button(row.first, Modifier.weight(1f).fillMaxHeight())
                                button(row.second, Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }
            }
        }
        Panel(hud.status == EggStatus.Paused, accent, "egg_paused") {
            PanelTitle("Paused", MaterialTheme.colorScheme.onSurface)
            Text("${hud.mode.label} · ${points(hud.score)}", style = MaterialTheme.typography.bodyLarge)
            EggButton("Resume", accent, "egg_resume", Modifier.fillMaxWidth(), onResume)
            EggOutlinedButton("Restart", "egg_restart", Modifier.fillMaxWidth(), onRestart)
            EggOutlinedButton("Main menu", "egg_main_menu", Modifier.fillMaxWidth(), onMenu)
        }
        Panel(hud.finished, accent, "egg_game_over") {
            PanelTitle("Game over", MaterialTheme.colorScheme.error)
            if (hud.newBest) {
                Text(
                    "★ NEW HIGH SCORE ★",
                    color = Color(0xFF1B1D25),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    modifier = Modifier.background(GamePanelColors.Gold, EggShape).padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                PanelScore("Score", hud.score, accent, "egg_final_score")
                PanelScore("Highest", maxOf(storedBest, hud.score), MaterialTheme.colorScheme.secondary, "egg_final_best")
            }
            EggButton("Play again", accent, "egg_again", Modifier.fillMaxWidth(), onRestart)
            EggOutlinedButton("Main menu", "egg_main_menu", Modifier.fillMaxWidth(), onMenu)
        }
    }
}

/** The keys: Q, A, P and L sit like the four buttons; so do 7, 1, 9 and 3 on a number pad. */
internal fun laneFor(key: Key): Lane? = when (key) {
    Key.Q, Key.NumPad7 -> Lane.UpperLeft
    Key.A, Key.NumPad1 -> Lane.LowerLeft
    Key.P, Key.NumPad9 -> Lane.UpperRight
    Key.L, Key.NumPad3 -> Lane.LowerRight
    else -> null
}

private fun points(n: Int) = if (n == 1) "1 point" else "$n points"

@Composable
private fun ButtonColumn(width: androidx.compose.ui.unit.Dp, content: @Composable ColumnScope.(Modifier) -> Unit) {
    Column(Modifier.width(width).fillMaxHeight().padding(vertical = 4.dp)) { content(Modifier.weight(1f).fillMaxWidth()) }
}

@Composable
private fun TopLine(hud: EggHud, accent: Color, storedBest: Int, soundOn: Boolean, onMenu: () -> Unit, onSound: () -> Unit, onPause: () -> Unit) {
    val beaten = storedBest in 1 until hud.score
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMenu) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to menu") }
        BasicText(
            hud.mode.label.uppercase(),
            style = TextStyle(color = MaterialTheme.colorScheme.onBackground, fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        Text(
            "HIGH ${maxOf(storedBest, hud.score)}",
            style = NumberStyle.copy(fontFamily = Inter, fontSize = 17.sp),
            color = if (beaten) GamePanelColors.Gold else accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp).testTag("egg_high"),
        )
        IconButton(onClick = onSound) {
            Icon(if (soundOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, contentDescription = if (soundOn) "Turn sound off" else "Turn sound on")
        }
        IconButton(onClick = onPause, enabled = hud.status == EggStatus.Playing || hud.status == EggStatus.Ready) {
            Icon(AkaIcons.Pause, contentDescription = "Pause")
        }
    }
}

@Composable
private fun GameScreen(ui: State<EggUiState>, hud: EggHud, onMove: (Lane) -> Unit, modifier: Modifier) {
    val calm = LocalReducedMotion.current
    val measurer = rememberTextMeasurer()
    val description = "Egg Catcher, ${hud.mode.label}. Score ${hud.score}, ${EggScoring.missText(hud.halfMisses)} of 3 misses, basket ${hud.basket.label.lowercase()}. " +
        (if (hud.liveEggs.isEmpty()) "No eggs rolling" else "Eggs: " + hud.liveEggs.joinToString { it.label.lowercase() }) + "." +
        (if (hud.friendOut) " Tilly is at the window." else "") + when (hud.status) {
            EggStatus.Ready -> " Get ready."
            EggStatus.Paused -> " Paused."
            EggStatus.GameOver -> " Game over."
            EggStatus.Playing -> ""
        }
    EggScreenFrame(
        modifier
            .testTag("egg_screen")
            .semantics { contentDescription = description }
            // A tap on a quarter of the screen moves the basket there too, for playing with one thumb.
            .pointerInput(onMove) {
                awaitEachGesture {
                    val at = awaitFirstDown().position
                    val left = at.x < size.width / 2
                    val upper = at.y < size.height * 0.6f
                    onMove(Lane.entries.first { it.left == left && it.upper == upper })
                    waitForUpOrCancellation()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawRound(ui.value.game, calm, measurer) }
        Box(Modifier.fillMaxSize()) {
            if (hud.status == EggStatus.Ready) {
                Pill("${hud.mode.label.uppercase()}  ·  GET READY!", "egg_ready", Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
            } else if (hud.notice != null) {
                Pill(hud.notice.text, "egg_notice", Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
            }
        }
    }
}

/** Seconds the basket takes to glide to a new position. The catch itself counts from the tap. */
private const val GLIDE_SECONDS = 0.07f

private fun DrawScope.drawRound(g: EggState, calm: Boolean, measurer: TextMeasurer) {
    val resting = EggSpawner.restingLane(g.mode, g.halfMisses)
    val bump = if (calm) 0f else (1f - g.catchAge / 0.16f).coerceIn(0f, 1f)
    inField {
        drawFriend(if (calm) (if (g.friendOut) 1f else 0f) else g.friendShown, if (calm) 0f else g.time)
        for (lane in Lane.entries) {
            val laying = g.eggs.firstOrNull { it.lane == lane && it.phase == EggPhase.Spawning }
            // A coop with an egg still on its ramp doesn't look asleep yet.
            val asleep = lane == resting && g.eggs.none { it.lane == lane && it.live }
            drawHen(lane, laying?.let { it.age / EggMovement.SPAWN_SECONDS } ?: 0f, asleep, if (calm) 0.4f else g.time)
        }
        drawLcdNumber(g.score, 134f, 7f - bump, 13f + bump * 2f, 3)
        drawMisses(g.halfMisses, Offset(121f, 31f), g.time + g.overAge, steady = calm || g.status != EggStatus.Playing)
        for (egg in g.eggs) if (egg.phase == EggPhase.Broken) drawEggState(egg, calm)
        val glide = if (calm) 1f else (g.basketAge / GLIDE_SECONDS).coerceIn(0f, 1f)
        val pose = BasketPose.between(BasketPose.at(g.basketFrom), BasketPose.at(g.basket), glide)
        drawBear(pose, bump, eggsInside = minOf(g.score, 3), sad = g.isOver || g.breather > 0f, time = if (calm) 0f else g.time)
        for (egg in g.eggs) if (egg.phase != EggPhase.Broken) drawEggState(egg, calm)
    }
    val k = size.width / EggField.WIDTH
    fun label(text: String, at: Offset, units: Float, color: Color = Color(0xFF2B2A33), alpha: Float = 1f) {
        val t = measurer.measure(text, TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = (units * k).toSp()))
        drawText(t, color, Offset(at.x * k - t.size.width / 2f, at.y * k - t.size.height / 2f), alpha)
    }
    label("MISS", Offset(98f, 31f), 5.4f)
    if (!calm && g.catchAge < 0.5f && !g.isOver) {
        val t = g.catchAge / 0.5f
        label("+1", EggField.basket(g.basket) + Offset(0f, -13f - 7f * t), 7f, alpha = 1f - t * t)
    }
}

@Composable
private fun Pill(text: String, tag: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        maxLines = 1,
        modifier = modifier
            .background(Color(0xE62B2A33), EggShape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag(tag)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** A panel over the dimmed game, for the pause menu and the result. It scrolls on a very short screen. */
@Composable
private fun Panel(visible: Boolean, accent: Color, tag: String, content: @Composable ColumnScope.() -> Unit) {
    val calm = LocalReducedMotion.current
    AnimatedVisibility(
        visible,
        enter = if (calm) fadeIn(snap()) else fadeIn(tween(160)) + scaleIn(tween(220), 0.9f),
        exit = fadeOut(if (calm) snap() else tween(90)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99070B1C))
                // Touches don't reach the game underneath.
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(16.dp)
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .stylePanel(currentLook(), MaterialTheme.shapes.large, accent = accent, solid = true)
                    .testTag(tag)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun PanelTitle(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.headlineSmall, color = color, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive })
}

@Composable
private fun PanelScore(label: String, value: Int, color: Color, tag: String) {
    Column(Modifier.testTag(tag).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium.merge(NumberStyle), color = color)
    }
}
