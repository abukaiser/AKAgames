package com.akagames.app.games.skypatrol

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

object SkyPatrolGame {
    const val ID = "skypatrol"

    val rules = listOf(
        "Press Start, then drag anywhere on the sky to fly. Your plane fires by itself.",
        "Shoot down each wave of enemy planes. Scouts are fast, fighters weave and shoot, bombers are tough and fire spreads.",
        "Catch the falling W for stronger guns (up to four levels) and + to repair a life.",
        "Getting hit or ramming a plane costs a life and a gun level, then you're shielded for a moment. Three lives in all.",
        "Waves get bigger and faster. Pause any time; leaving the app pauses too.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SkyViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val best by rememberBest(ID)
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        // Action stops whenever the app leaves the foreground and stays paused on return.
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.status == SkyStatus.Running || game.status == SkyStatus.Paused,
            result = if (game.isOver) {
                RoundResult(
                    ResultKind.Loss,
                    if (ui.newBest) "Shot down — new best!" else "Shot down",
                    "You scored ${game.score} and reached wave ${game.wave}.",
                )
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            onInterrupt = vm::pause,
            hint = when (game.status) {
                SkyStatus.Ready -> "Drag on the sky to fly. Your plane fires by itself."
                SkyStatus.Paused -> "Paused — press Resume when you're ready."
                else -> null
            },
            stats = {
                StatChip("Score", game.score.toString(), accent)
                StatChip("Wave", game.wave.toString(), accent)
                StatChip("Lives", "♥".repeat(game.lives).ifEmpty { "0" }, Color(0xFFF43F5E))
                StatChip("Best", maxOf(best ?: 0, if (game.isOver) game.score else 0).toString(), MaterialTheme.colorScheme.secondary)
            },
            controls = { Controls(game.status, accent, vm::start, vm::pause) },
        ) { _ ->
            Sky(game, accent, vm::moveBy)
        }
    }
}

@Composable
private fun Sky(game: SkyState, accent: Color, onMove: (Float, Float) -> Unit) {
    val dark = LocalDarkTheme.current
    val top = if (dark) Color(0xFF0B1A3A) else Color(0xFF7CC4F5)
    val bottom = if (dark) Color(0xFF1E3A6E) else Color(0xFFD8EEFC)
    val cloud = if (dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.75f)
    val description = "Sky Patrol. Score ${game.score}, wave ${game.wave}, ${game.lives} lives, gun level ${game.weapon}, " +
        "${game.enemies.size} enemy planes." + when (game.status) {
            SkyStatus.Ready -> " Press Start to begin."
            SkyStatus.Paused -> " Paused."
            else -> ""
        }
    Box(
        Modifier
            // As tall as the space allows, unless that would be wider than the screen.
            .aspectRatio(SkyRules.WIDTH / SkyRules.HEIGHT, matchHeightConstraintsFirst = true)
            .clip(MaterialTheme.shapes.medium)
            .testTag("sky_board")
            .semantics { contentDescription = description }
            .pointerInput(onMove) {
                detectDragGestures { change, amount ->
                    change.consume()
                    val scale = SkyRules.WIDTH / size.width
                    onMove(amount.x * scale, amount.y * scale)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / SkyRules.WIDTH
            drawRect(Brush.verticalGradient(listOf(top, bottom)))
            // Clouds drift down to give a sense of flying forward.
            for (i in 0 until 7) {
                val y = ((i * 23f + game.time * (8f + i % 3 * 4f)) % (SkyRules.HEIGHT + 30f)) - 15f
                val x = (i * 37f + 11f) % SkyRules.WIDTH
                val w = 14f + (i * 7) % 12
                drawOval(cloud, Offset((x - w / 2) * k, y * k), Size(w * k, w * 0.45f * k))
                drawOval(cloud, Offset((x - w / 4) * k, (y - w * 0.18f) * k), Size(w * 0.55f * k, w * 0.4f * k))
            }
            game.powerUps.forEach { p -> drawPowerUp(p, k) }
            game.shots.forEach { s ->
                drawRoundRect(
                    Color(0xFFFDE047),
                    topLeft = Offset((s.pos.x - 0.6f) * k, (s.pos.y - 2f) * k),
                    size = Size(1.2f * k, 4f * k),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.6f * k),
                )
            }
            game.enemies.forEach { e -> drawEnemy(e, k) }
            game.enemyShots.forEach { s ->
                drawCircle(Color(0xFFFF6B9A), radius = 1.3f * k, center = Offset(s.pos.x * k, s.pos.y * k))
                drawCircle(Color.White, radius = 0.6f * k, center = Offset(s.pos.x * k, s.pos.y * k))
            }
            val blink = game.shielded > 0f && ((game.time * 10).toInt() % 2 == 0)
            if (!game.isOver) drawPlayer(game.player, k, accent, alpha = if (blink) 0.4f else 1f)
            if (game.shielded > 0f && !game.isOver) {
                drawCircle(Color.White.copy(alpha = 0.5f), radius = 7f * k, center = Offset(game.player.x * k, game.player.y * k), style = Stroke(1.2f * k))
            }
            game.explosions.forEach { x ->
                val t = x.age / 0.5f
                drawCircle(Color(0xFFFBBF24).copy(alpha = (1f - t) * 0.9f), radius = x.size * (0.4f + t) * k, center = Offset(x.pos.x * k, x.pos.y * k))
                drawCircle(Color(0xFFF97316).copy(alpha = (1f - t)), radius = x.size * (0.2f + t * 0.6f) * k, center = Offset(x.pos.x * k, x.pos.y * k))
            }
        }
        val overlay = when {
            game.status == SkyStatus.Ready -> "Ready?"
            game.status == SkyStatus.Paused -> "Paused"
            game.status == SkyStatus.Running && game.banner > 0f -> "Wave ${game.wave}"
            else -> null
        }
        if (overlay != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(overlay, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            }
        }
    }
}

/** The player's plane: a swept-wing jet pointing up, in the game's accent colour. */
private fun DrawScope.drawPlayer(p: Vec, k: Float, accent: Color, alpha: Float) {
    translate(p.x * k, p.y * k) {
        val body = Path().apply {
            moveTo(0f, -6.5f * k)
            lineTo(1.4f * k, -3f * k)
            lineTo(6.5f * k, 1.8f * k)
            lineTo(6.5f * k, 3f * k)
            lineTo(1.5f * k, 1.6f * k)
            lineTo(1.2f * k, 4f * k)
            lineTo(3.2f * k, 5.6f * k)
            lineTo(3.2f * k, 6.4f * k)
            lineTo(0f, 5.6f * k)
            lineTo(-3.2f * k, 6.4f * k)
            lineTo(-3.2f * k, 5.6f * k)
            lineTo(-1.2f * k, 4f * k)
            lineTo(-1.5f * k, 1.6f * k)
            lineTo(-6.5f * k, 3f * k)
            lineTo(-6.5f * k, 1.8f * k)
            lineTo(-1.4f * k, -3f * k)
            close()
        }
        drawPath(body, accent, alpha = alpha)
        drawPath(body, Color.White, alpha = alpha * 0.6f, style = Stroke(0.35f * k))
        drawOval(Color.White, Offset(-0.8f * k, -3.6f * k), Size(1.6f * k, 3f * k), alpha = alpha * 0.9f)
        drawCircle(Color(0xFFFDBA74), radius = 0.9f * k, center = Offset(0f, 6.6f * k), alpha = alpha)
    }
}

/** Enemy planes point down: an orange scout dart, a red straight-wing fighter, a wide green bomber. */
private fun DrawScope.drawEnemy(e: Enemy, k: Float) {
    translate(e.pos.x * k, e.pos.y * k) {
        when (e.kind) {
            EnemyKind.Scout -> {
                val dart = Path().apply {
                    moveTo(0f, 4.5f * k); lineTo(4f * k, -3f * k); lineTo(0f, -1.5f * k); lineTo(-4f * k, -3f * k); close()
                }
                drawPath(dart, Color(0xFFF97316))
                drawCircle(Color(0xFF7C2D12), radius = 0.8f * k, center = Offset(0f, 0.5f * k))
            }
            EnemyKind.Fighter -> {
                drawRoundRect(Color(0xFFDC2626), Offset(-1.3f * k, -5f * k), Size(2.6f * k, 10f * k), androidx.compose.ui.geometry.CornerRadius(1.3f * k))
                drawRoundRect(Color(0xFFB91C1C), Offset(-5.5f * k, -0.5f * k), Size(11f * k, 2.4f * k), androidx.compose.ui.geometry.CornerRadius(1f * k))
                drawRoundRect(Color(0xFFB91C1C), Offset(-2.6f * k, -4.6f * k), Size(5.2f * k, 1.3f * k), androidx.compose.ui.geometry.CornerRadius(0.6f * k))
                drawCircle(Color(0xFFFECACA), radius = 0.8f * k, center = Offset(0f, 2.6f * k))
            }
            EnemyKind.Bomber -> {
                drawRoundRect(Color(0xFF4D7C0F), Offset(-9f * k, -1.5f * k), Size(18f * k, 3.6f * k), androidx.compose.ui.geometry.CornerRadius(1.6f * k))
                drawRoundRect(Color(0xFF3F6212), Offset(-2.2f * k, -8f * k), Size(4.4f * k, 15f * k), androidx.compose.ui.geometry.CornerRadius(2.2f * k))
                drawRoundRect(Color(0xFF3F6212), Offset(-4f * k, -7.5f * k), Size(8f * k, 1.6f * k), androidx.compose.ui.geometry.CornerRadius(0.8f * k))
                for (x in listOf(-5.2f, 5.2f)) drawCircle(Color(0xFF365314), radius = 1.5f * k, center = Offset(x * k, 1.8f * k))
                drawCircle(Color(0xFFD9F99D), radius = 1f * k, center = Offset(0f, 5f * k))
                // Health bar while damaged.
                if (e.hp < e.kind.hp) {
                    val w = 12f * k
                    drawRect(Color.Black.copy(alpha = 0.35f), Offset(-w / 2, -11f * k), Size(w, 1.2f * k))
                    drawRect(Color(0xFF4ADE80), Offset(-w / 2, -11f * k), Size(w * e.hp / e.kind.hp, 1.2f * k))
                }
            }
        }
    }
}

private fun DrawScope.drawPowerUp(p: PowerUp, k: Float) {
    val c = Offset(p.pos.x * k, p.pos.y * k)
    val color = if (p.kind == PowerKind.Weapon) Color(0xFFFACC15) else Color(0xFF34D399)
    drawCircle(color, radius = 3.6f * k, center = c)
    drawCircle(Color.White, radius = 3.6f * k, center = c, style = Stroke(0.5f * k))
    val ink = Color(0xFF0B1026)
    val w = 0.7f * k
    if (p.kind == PowerKind.Repair) {
        drawLine(ink, c + Offset(-1.8f * k, 0f), c + Offset(1.8f * k, 0f), w)
        drawLine(ink, c + Offset(0f, -1.8f * k), c + Offset(0f, 1.8f * k), w)
    } else {
        // A "W".
        val pts = listOf(-2f to -1.6f, -1f to 1.6f, 0f to -0.6f, 1f to 1.6f, 2f to -1.6f)
        pts.zipWithNext().forEach { (a, b) -> drawLine(ink, c + Offset(a.first * k, a.second * k), c + Offset(b.first * k, b.second * k), w) }
    }
}

@Composable
private fun Controls(status: SkyStatus, accent: Color, onStart: () -> Unit, onPause: () -> Unit) {
    val running = status == SkyStatus.Running
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = if (running) onPause else onStart,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 160.dp).testTag("sky_primary"),
        ) {
            Icon(if (running) AkaIcons.Pause else Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(
                when (status) {
                    SkyStatus.Ready -> "Start"
                    SkyStatus.Running -> "Pause"
                    else -> "Resume"
                },
            )
        }
    }
}
