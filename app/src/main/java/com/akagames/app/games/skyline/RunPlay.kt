package com.akagames.app.games.skyline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.hd.FilamentSurface
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tableSp
import com.akagames.app.theme.NumberStyle
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A run: the rooftops, with the score over them, and the panels for waiting, pausing and the end. */
@Composable
internal fun RunPlay(
    vm: RunViewModel,
    hud: RunHud,
    look: RunnerLook,
    settings: RunSettings,
    hd: Boolean,
    best: Int,
    onFailed: () -> Unit,
    onAgain: () -> Unit,
    onMenu: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(RunNight).testTag("run_field").swipes(vm)) {
        Roofs(vm, look, hd, onFailed)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Top(vm, hud, best)
            if (hud.status == RunStatus.Running) Milestones(vm, hud.run)
            if (settings.buttons && hud.status != RunStatus.Over && hud.status != RunStatus.Paused) Pads(vm)
            when (hud.status) {
                RunStatus.Ready -> Waiting(settings.buttons)
                RunStatus.Paused -> Panel("Paused", "run_paused") {
                    GoldButton("CARRY ON", vm::start, Modifier.fillMaxWidth().testTag("run_resume"))
                    PlainButton("Settings", onSettings, Modifier.fillMaxWidth())
                    PlainButton("How to play", onHelp, Modifier.fillMaxWidth())
                    PlainButton("End this run", onMenu, Modifier.fillMaxWidth())
                }
                RunStatus.Over -> Ended(vm, hud, best, onAgain, onMenu)
                RunStatus.Running -> Unit
            }
        }
    }
}

/**
 * Swipes move the runner the moment they are far enough, without waiting for the finger to lift. One
 * long swipe is one move; turning the finger another way without lifting it is the next.
 */
private fun Modifier.swipes(vm: RunViewModel) = pointerInput(vm) {
    val far = 18.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (vm.sim?.status == RunStatus.Ready) vm.start()
        var from = down.position
        var last = 0
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            val d = change.position - from
            val way = when {
                abs(d.x) > abs(d.y) -> if (d.x > 0) 1 else 2
                else -> if (d.y > 0) 3 else 4
            }
            if (way == last) {
                // Still the same swipe: the next one is measured from as far as it gets.
                from = change.position
            } else if (d.getDistance() > far) {
                move(vm, way)
                last = way
                from = change.position
            }
        }
    }
}

private fun move(vm: RunViewModel, way: Int) = when (way) { 1 -> vm.swerve(1); 2 -> vm.swerve(-1); 3 -> vm.slide(); else -> vm.jump() }

/** The picture: full 3D, or the light drawing. */
@Composable
private fun Roofs(vm: RunViewModel, look: RunnerLook, hd: Boolean, onFailed: () -> Unit) {
    if (hd) {
        // Kept from run to run, so that running again starts at once.
        FilamentSurface(key = look, create = { ctx -> RunStage(ctx, { vm.sim }, look) }, onFailed = onFailed, modifier = Modifier.fillMaxSize())
    } else {
        val drawing = remember(look) { RunCanvas(look) }
        val last = remember { floatArrayOf(0f) }
        Canvas(Modifier.fillMaxSize()) {
            vm.frame.longValue
            val sim = vm.sim ?: return@Canvas
            val dt = (sim.atClock - last[0]).coerceIn(0f, 0.1f)
            last[0] = sim.atClock
            drawIntoCanvas { drawing.draw(it.nativeCanvas, size.width, size.height, sim, dt) }
        }
    }
}

private val Glass = Color(0x99141836)
private val Lifted = TextStyle(shadow = Shadow(Color(0x99000000), Offset(0f, 3f), 8f))

@Composable
private fun BoxScope.Top(vm: RunViewModel, hud: RunHud, best: Int) {
    Row(Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Box(Modifier.size(52.dp)) { if (hud.status == RunStatus.Running) RoundIconButton(Icons.Filled.Pause, "Pause", vm::pause) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Score(vm)
            if (best > 0) Text("Best $best", color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(13.dp), style = Lifted)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Purse(vm)
            for (p in Power.entries) PowerRing(vm, p)
        }
    }
}

// The score and the coins are read only by their own small texts, so that nothing else is worked out again as they change.
@Composable
private fun Score(vm: RunViewModel) = Text(
    vm.score.intValue.toString(), color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(38.dp), style = NumberStyle.merge(Lifted), modifier = Modifier.testTag("run_score"),
)

@Composable
private fun Purse(vm: RunViewModel) = CoinCount(vm.coins.intValue, Modifier.clip(CircleShape).background(Glass).padding(horizontal = 12.dp, vertical = 7.dp).testTag("run_coins"))

/** A power-up at work, in a ring that runs down. Only the ring is redrawn as it does. */
@Composable
private fun PowerRing(vm: RunViewModel, power: Power) {
    fun left(): Float {
        val s = vm.sim ?: return 0f
        return when (power) {
            Power.Magnet -> s.magnet / power.seconds
            Power.Double -> s.double / power.seconds
            Power.Shield -> if (s.shield) 1f else 0f
            Power.Wings -> s.wings / power.seconds
        }
    }
    val on by remember(vm, power) { derivedStateOf { vm.frame.longValue; left() > 0f } }
    if (!on) return
    Canvas(Modifier.size(44.dp).semantics { contentDescription = power.label }) {
        vm.frame.longValue
        drawCircle(Glass)
        val w = 4.dp.toPx()
        val c = when (power) { Power.Magnet -> Color(0xFFFF5468); Power.Double -> Color(0xFF36DCCB); Power.Shield -> Color(0xFF62A6FF); Power.Wings -> Color(0xFFFFE39A) }
        drawArc(c, -90f, 360f * left(), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        mark(power, c)
    }
}

private fun DrawScope.mark(power: Power, c: Color) {
    val m = center
    val u = size.width / 44f
    when (power) {
        Power.Magnet -> {
            drawArc(c, 180f, 180f, false, Offset(m.x - 7 * u, m.y - 9 * u), Size(14 * u, 14 * u), style = Stroke(5 * u))
            for (x in listOf(-7f, 7f)) { drawLine(c, Offset(m.x + x * u, m.y - 2.5f * u), Offset(m.x + x * u, m.y + 4 * u), 5 * u); drawLine(Color.White, Offset(m.x + x * u, m.y + 4 * u), Offset(m.x + x * u, m.y + 8 * u), 5 * u) }
        }
        Power.Double -> drawPath(Path().apply {
            for (k in 0..9) { val a = k * 0.62832f - 1.5708f; val r = (if (k % 2 == 0) 11 else 5) * u; val x = m.x + cos(a) * r; val y = m.y + sin(a) * r; if (k == 0) moveTo(x, y) else lineTo(x, y) }
            close()
        }, c)
        Power.Shield -> drawPath(Path().apply {
            moveTo(m.x, m.y - 10 * u); lineTo(m.x + 9 * u, m.y - 6 * u); quadraticTo(m.x + 9 * u, m.y + 5 * u, m.x, m.y + 11 * u); quadraticTo(m.x - 9 * u, m.y + 5 * u, m.x - 9 * u, m.y - 6 * u); close()
        }, c)
        Power.Wings -> for (d in listOf(-1, 1)) drawPath(Path().apply {
            moveTo(m.x + d * u, m.y + 6 * u); quadraticTo(m.x + d * 11 * u, m.y + 5 * u, m.x + d * 13 * u, m.y - 9 * u); quadraticTo(m.x + d * 4 * u, m.y - 7 * u, m.x + d * u, m.y); close()
        }, c)
    }
}

/** "500 m" and so on, for a moment. */
@Composable
private fun BoxScope.Milestones(vm: RunViewModel, run: Int) {
    val passed by remember(vm, run) { derivedStateOf { vm.frame.longValue; (vm.sim?.s ?: 0f).toInt() / RunSim.MILESTONE } }
    var shown by remember(run) { mutableIntStateOf(0) }
    LaunchedEffect(passed) { if (passed > 0) { shown = passed; delay(1_400); shown = 0 } }
    if (shown > 0) Text(
        "${shown * RunSim.MILESTONE} m!", color = RunGold, fontWeight = FontWeight.Black, fontSize = tableSp(40.dp), style = Lifted,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp),
    )
}

@Composable
private fun BoxScope.Waiting(buttons: Boolean) = Column(
    Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = if (buttons) 160.dp else 48.dp).clip(RoundedCornerShape(20.dp)).background(Glass).padding(horizontal = 22.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text("Tap to run", color = RunGold, fontWeight = FontWeight.Black, fontSize = tableSp(26.dp))
    Text(
        if (buttons) "The buttons move you: left, right, jump and slide" else "Swipe left and right to change lane, up to jump, down to slide",
        color = Color.White, fontSize = tableSp(14.dp), textAlign = TextAlign.Center,
    )
}

/** Four buttons for those who would rather not swipe. They work as soon as they are touched. */
@Composable
private fun BoxScope.Pads(vm: RunViewModel) = Row(
    Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom,
) {
    Pad(vm, Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left", 2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Pad(vm, Icons.Filled.KeyboardArrowUp, "Jump", 4); Pad(vm, Icons.Filled.KeyboardArrowDown, "Slide", 3) }
    Pad(vm, Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right", 1)
}

@Composable
private fun Pad(vm: RunViewModel, icon: ImageVector, label: String, way: Int) {
    val now by rememberUpdatedState(way)
    fun press() { if (vm.sim?.status == RunStatus.Ready) vm.start(); move(vm, now) }
    Box(
        Modifier.size(64.dp).clip(CircleShape).background(Glass)
            .semantics { contentDescription = label; role = Role.Button; onClick { press(); true } }
            .pointerInput(vm) { awaitEachGesture { awaitFirstDown().consume(); press() } },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(40.dp), tint = Color.White) }
}

@Composable
private fun BoxScope.Panel(title: String, tag: String, content: @Composable () -> Unit) = Column(
    Modifier.align(Alignment.Center).padding(20.dp).widthIn(max = 380.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xF21F2154))
        // Touches on the panel are not swipes.
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
        .verticalScroll(rememberScrollState()).padding(20.dp).testTag(tag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Text(title, color = RunGold, fontWeight = FontWeight.Black, fontSize = tableSp(26.dp), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive })
    content()
}

@Composable
private fun BoxScope.Ended(vm: RunViewModel, hud: RunHud, best: Int, onAgain: () -> Unit, onMenu: () -> Unit) {
    val r = hud.result ?: return
    // A moment to see what happened, before the panel covers it; and a last swipe doesn't press anything.
    var open by remember(hud.tally, hud.run) { mutableStateOf(false) }
    LaunchedEffect(hud.tally, hud.run) { delay(900); open = true }
    if (!open) return
    Panel(if (hud.newBest) "New best!" else "Run over", "run_over") {
        Text(hud.tally.score.toString(), color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(46.dp), style = NumberStyle, modifier = Modifier.testTag("run_final"))
        if (!hud.newBest && best > 0) Note("Best $best")
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${hud.tally.metres} m", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(18.dp))
            CoinCount(hud.tally.coins)
        }
        for (m in r.finished) Text("✓ ${m.words}  +${m.reward}", color = Color(0xFF6BE39B), fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp), textAlign = TextAlign.Center)
        if (r.allThree) Text("All three missions!  +${RunProgress.ALL_THREE}", color = RunGold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), textAlign = TextAlign.Center)
        r.stage?.let { Text("✓ Stage ${r.progress.stages}: ${it.words}  +${it.reward}", color = RunGold, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), textAlign = TextAlign.Center) }
        if (hud.carryOn > 0) PlainButton("Carry on for ${hud.carryOn} coins", vm::carryOn, Modifier.fillMaxWidth().testTag("run_carry_on"))
        GoldButton("RUN AGAIN", onAgain, Modifier.fillMaxWidth().testTag("run_again"))
        PlainButton("Menu", onMenu, Modifier.fillMaxWidth().testTag("run_menu"))
        Note("You have ${r.progress.coins} coins")
    }
}
