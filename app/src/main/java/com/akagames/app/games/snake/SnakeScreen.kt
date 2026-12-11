package com.akagames.app.games.snake

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest
import kotlin.math.abs

object SnakeGame {
    const val ID = "snake"

    val rules = listOf(
        "Press Start, then steer the snake with swipes on the board or the arrow buttons.",
        "Eat the red food to grow and score a point. The snake speeds up as you score.",
        "Hitting a wall or your own body ends the round. Fill the whole board to win.",
        "The snake can't turn straight back on itself. Pause any time; leaving the app pauses too.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SnakeViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val best by rememberBest(ID)
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        // Timed gameplay stops whenever the app leaves the foreground and stays paused on return.
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.status == SnakeStatus.Running || game.status == SnakeStatus.Paused,
            result = when (game.status) {
                SnakeStatus.Won -> RoundResult(ResultKind.Win, "Board cleared!", "You filled every cell. Score ${game.score}.")
                SnakeStatus.GameOver -> RoundResult(
                    ResultKind.Loss,
                    if (ui.newBest) "Game over — new best!" else "Game over",
                    "You scored ${game.score}.",
                )
                else -> null
            },
            onRestart = vm::restart,
            onExit = onExit,
            onInterrupt = vm::pause,
            hint = when (game.status) {
                SnakeStatus.Ready -> "Swipe on the board or use the arrows to steer."
                SnakeStatus.Paused -> "Paused — press Resume when you're ready."
                else -> null
            },
            stats = {
                StatChip("Score", game.score.toString(), accent)
                StatChip("Best", maxOf(best ?: 0, if (game.isOver) game.score else 0).toString(), MaterialTheme.colorScheme.secondary)
            },
            controls = { Controls(game.status, accent, vm::start, vm::pause, vm::turn) },
        ) { side ->
            Board(game, accent, side, vm::turn)
        }
    }
}

@Composable
private fun Board(game: SnakeState, accent: Color, side: Dp, onTurn: (Direction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val grid = if (dark) Color.White.copy(alpha = 0.035f) else Color.Black.copy(alpha = 0.04f)
    val headColor = if (dark) Color(0xFFBBF7D0) else Color(0xFF166534)
    val food = Color(0xFFFB7185)
    val description = "Snake board. Score ${game.score}, length ${game.body.size}, heading ${game.direction.name.lowercase()}." +
        when (game.status) {
            SnakeStatus.Ready -> " Press Start to begin."
            SnakeStatus.Paused -> " Paused."
            else -> ""
        }
    Box(
        Modifier
            .size(side)
            .testTag("snake_board")
            .semantics { contentDescription = description }
            .background(colors.surfaceContainer, MaterialTheme.shapes.medium)
            .pointerInput(onTurn) {
                val threshold = 24.dp.toPx()
                var drag = Offset.Zero
                detectDragGestures(onDragStart = { drag = Offset.Zero }) { change, amount ->
                    change.consume()
                    drag += amount
                    if (abs(drag.x) > threshold || abs(drag.y) > threshold) {
                        onTurn(
                            if (abs(drag.x) > abs(drag.y)) {
                                if (drag.x > 0) Direction.Right else Direction.Left
                            } else {
                                if (drag.y > 0) Direction.Down else Direction.Up
                            },
                        )
                        drag = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val cell = size.width / game.width
            for (y in 0 until game.height) for (x in 0 until game.width) {
                if ((x + y) % 2 == 0) drawRect(grid, Offset(x * cell, y * cell), Size(cell, cell))
            }
            game.food?.let { f ->
                drawCircle(food, radius = cell * 0.38f, center = Offset((f.x + 0.5f) * cell, (f.y + 0.5f) * cell))
            }
            val inset = cell * 0.08f
            game.body.asReversed().forEachIndexed { i, c ->
                val isHead = i == game.body.lastIndex
                val fade = 0.55f + 0.45f * (i + 1) / game.body.size
                drawRoundRect(
                    color = if (isHead) headColor else accent.copy(alpha = fade),
                    topLeft = Offset(c.x * cell + inset, c.y * cell + inset),
                    size = Size(cell - inset * 2, cell - inset * 2),
                    cornerRadius = CornerRadius(cell * 0.3f),
                )
            }
            // Eyes show which way the head points.
            val h = game.head
            val d = game.direction
            val cx = (h.x + 0.5f) * cell
            val cy = (h.y + 0.5f) * cell
            val forward = cell * 0.18f
            val side2 = cell * 0.18f
            val eye = Color(0xFF0B1026)
            listOf(-1, 1).forEach { s ->
                drawCircle(
                    eye, radius = cell * 0.09f,
                    center = Offset(cx + d.dx * forward + (-d.dy) * side2 * s, cy + d.dy * forward + d.dx * side2 * s),
                )
            }
        }
        if (game.status == SnakeStatus.Ready || game.status == SnakeStatus.Paused) {
            // Sits near the bottom edge so it never hides the snake, which starts in the centre.
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerHighest.copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = side / 8),
            ) {
                Text(
                    if (game.status == SnakeStatus.Ready) "Ready?" else "Paused",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun Controls(
    status: SnakeStatus,
    accent: Color,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onTurn: (Direction) -> Unit,
) {
    val running = status == SnakeStatus.Running
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = if (running) onPause else onStart,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 160.dp).testTag("snake_primary"),
        ) {
            Icon(if (running) AkaIcons.Pause else Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(
                when (status) {
                    SnakeStatus.Ready -> "Start"
                    SnakeStatus.Running -> "Pause"
                    else -> "Resume"
                },
            )
        }
        val enabled = running
        DirectionButton(Icons.Filled.KeyboardArrowUp, "Up", enabled) { onTurn(Direction.Up) }
        Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            DirectionButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left", enabled) { onTurn(Direction.Left) }
            DirectionButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right", enabled) { onTurn(Direction.Right) }
        }
        DirectionButton(Icons.Filled.KeyboardArrowDown, "Down", enabled) { onTurn(Direction.Down) }
    }
}

@Composable
private fun DirectionButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) {
        Icon(icon, contentDescription = "Turn ${label.lowercase()}", modifier = Modifier.size(32.dp))
    }
}
