package com.akagames.app.games.skyline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.akagames.app.games.carrom.CarromPanel
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PanelTitle
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.hd.FilamentSurface
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.AkaIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val RunGold = Color(0xFFFFC845)
private val STAGE = 290.dp
internal val RunNight = Color(0xFF1B1E4B)

/** The front page: your character on a turntable, the others to buy, today's missions and PLAY. */
@Composable
internal fun RunHome(
    progress: RunProgress,
    best: Int?,
    hd: Boolean,
    onFailed: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onBuy: (RunnerLook) -> Unit,
    onChoose: (RunnerLook) -> Unit,
    onPlay: () -> Unit,
) {
    // The one being looked at, which may not be yours yet.
    var shown by rememberSaveable(progress.runner) { mutableStateOf(progress.runner) }
    fun turn(by: Int) {
        val all = RunnerLook.entries
        shown = all[(shown.ordinal + by + all.size) % all.size]
        if (shown in progress.owned) onChoose(shown)
    }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(RunNight, Color(0xFF3A2C78), Color(0xFF7A3E7E)))).windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to games", onBack)
            Text(
                "Skyline Sprint", color = RunGold, fontWeight = FontWeight.Black, fontSize = tableSp(26.dp), textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            RoundIconButton(AkaIcons.Help, "How to play", onHelp)
        }
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag("skyline_home"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(STAGE).clip(RoundedCornerShape(22.dp)).background(RunNight)) {
                Turntable(shown, hd, onFailed, Modifier.fillMaxSize().semantics { contentDescription = "${shown.label}, your character" })
                CoinCount(progress.coins, Modifier.align(Alignment.TopEnd).padding(10.dp).testTag("run_purse"))
                if (best != null) Text("Best $best", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), modifier = Modifier.align(Alignment.TopStart).padding(14.dp))
                Box(Modifier.align(Alignment.CenterStart).padding(6.dp)) { RoundIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Character before", { turn(-1) }) }
                Box(Modifier.align(Alignment.CenterEnd).padding(6.dp)) { RoundIconButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next character", { turn(1) }) }
                Text(shown.label, color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(22.dp), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).testTag("run_name"))
            }
            if (shown in progress.owned) {
                GoldButton("PLAY", onPlay, Modifier.fillMaxWidth().testTag("run_play"))
            } else {
                val short = shown.price - progress.coins
                GoldButton(
                    "GET ${shown.label.uppercase()}", { onBuy(shown) }, Modifier.fillMaxWidth().testTag("run_buy"),
                    note = if (short > 0) "${shown.price} coins: $short more to go" else "${shown.price} coins", enabled = short <= 0,
                )
            }
            Journey(progress)
            Missions(progress.missions)
            PlainButton("Settings", onSettings, Modifier.fillMaxWidth().testTag("run_settings"), Icons.Filled.Settings)
        }
    }
}

@Composable
private fun Turntable(look: RunnerLook, hd: Boolean, onFailed: () -> Unit, modifier: Modifier) {
    val now by rememberUpdatedState(look)
    if (hd) {
        FilamentSurface(key = Unit, create = { ctx -> RunnerStage(ctx) { now } }, onFailed = onFailed, modifier = modifier)
    } else {
        val height = with(LocalDensity.current) { STAGE.roundToPx() }
        val picture by produceState<ImageBitmap?>(null, look, height) { value = withContext(Dispatchers.Default) { RunnerPicture.make(look, height, height).asImageBitmap() } }
        Canvas(modifier.clipToBounds()) {
            drawOval(Color(0x55000000), Offset(size.width / 2 - size.height * 0.2f, size.height * 0.8f), Size(size.height * 0.4f, size.height * 0.07f))
            picture?.let { drawImage(it, Offset((size.width - it.width) / 2, 0f)) }
        }
    }
}

/** Today's three missions, and how far along they are. */
@Composable
internal fun Missions(missions: List<Mission>, modifier: Modifier = Modifier) = CarromPanel(modifier.fillMaxWidth().testTag("run_missions")) {
    PanelTitle("Today's missions")
    for (m in missions) MissionRow(m)
    Note("All three: ${RunProgress.ALL_THREE} coins more. New ones every day.")
}

/** The stage of the journey you are on: goals that go on for as long as you play. */
@Composable
internal fun Journey(progress: RunProgress, modifier: Modifier = Modifier) = CarromPanel(modifier.fillMaxWidth().testTag("run_journey")) {
    PanelTitle("Your journey: stage ${progress.stages + 1}")
    MissionRow(progress.stage)
    Note("One goal after another, for as long as you like.")
}

@Composable
private fun MissionRow(m: Mission) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(m.words, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp))
            Canvas(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)) {
                drawRect(Color.White.copy(alpha = 0.16f))
                drawRect(if (m.complete) Color(0xFF4CD787) else RunGold, size = Size(size.width * m.done / m.goal, size.height))
            }
        }
        if (m.complete) Icon(Icons.Filled.CheckCircle, "Done", Modifier.size(28.dp), tint = Color(0xFF4CD787))
        else Column(horizontalAlignment = Alignment.End) {
            CoinCount(m.reward, size = 14.dp)
            Note("${m.done}/${m.goal}")
        }
    }
}

/** A gold coin and a number. */
@Composable
internal fun CoinCount(coins: Int, modifier: Modifier = Modifier, size: Dp = 18.dp) = Row(
    modifier.semantics(mergeDescendants = true) { contentDescription = "$coins coins" },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
) {
    CoinMark(Modifier.size(size))
    Text(coins.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(size))
}

@Composable
internal fun CoinMark(modifier: Modifier) = Canvas(modifier) {
    drawCircle(Color(0xFFC98A12))
    drawCircle(RunGold, size.minDimension * 0.42f)
    drawRect(Color(0xFFFFF0B0), Offset(size.width * 0.43f, size.height * 0.26f), Size(size.width * 0.14f, size.height * 0.48f))
}
