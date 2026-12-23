package com.akagames.app.games.carrom

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.akagames.app.games.spades.tableSp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** What a demonstration points at while nothing is being shot. */
internal enum class Spot { None, Board, Coins, Queen, Slider, Aim }

/** A small board that shows something happening: some coins, and the shots played on them one after another. */
internal class Demo(val pieces: List<Triple<Int, Double, Double>>, val shots: List<CarromShot> = emptyList(), val spot: Spot = Spot.None) {
    fun world(): CarromWorld = CarromWorld().also { w -> for ((i, x, y) in pieces) w.put(i, x, y) }
}

internal class Lesson(val title: String, val text: String, val demo: Demo)

internal object CarromLessons {
    private const val C = CarromBoard.CENTRE
    private const val B = CarromBoard.BASE_Y

    /** The shot from [x] that sends a coin at ([cx], [cy]) into [pocket]. */
    private fun potting(x: Double, cx: Double, cy: Double, pocket: Int, power: Double): CarromShot {
        val dx = CarromBoard.pocketX[pocket] - cx
        val dy = CarromBoard.pocketY[pocket] - cy
        val d = hypot(dx, dy)
        // Where the striker has to be when it touches the coin: right behind it, seen from the pocket.
        val gap = CarromBoard.COIN_R + CarromBoard.STRIKER_R
        return CarromShot(x, atan2(cy - dy / d * gap - B, cx - dx / d * gap - x), power)
    }

    private fun rack(): List<Triple<Int, Double, Double>> {
        val w = CarromWorld.rack(true, Random(4))
        return (1 until Pieces.COUNT).map { Triple(it, w.x[it], w.y[it]) }
    }

    val all: List<Lesson> = listOf(
        Lesson("The board", "Four pockets, one in each corner. You always shoot from the long base line on your own side.", Demo(rack(), spot = Spot.Board)),
        Lesson("White and black coins", "Nine white, nine black. Whoever starts plays white, the other side black. Pocket all of your own colour to win.", Demo(rack(), spot = Spot.Coins)),
        Lesson("The red Queen", "One red coin starts in the middle. In Classic it is worth 3 points, and someone has to take it before the match can be won. In Freestyle it is worth 50.", Demo(rack(), spot = Spot.Queen)),
        Lesson("Place the striker", "The big disc is your striker. Drag the slider under the board to put it anywhere on your base line where no coin is in the way.", Demo(rack(), spot = Spot.Slider)),
        Lesson("Aim", "Touch the board and pull back, like a slingshot: the striker goes the opposite way. The dotted line shows its path, the gold line where the coin will go.", Demo(listOf(Triple(1, 300.0, 330.0), Triple(10, 470.0, 280.0)), spot = Spot.Aim)),
        Lesson("Power", "The further you pull, the harder the shot. Watch the power bar. To cancel, push back to where you began and let go.", Demo(listOf(Triple(1, C, 330.0), Triple(10, 330.0, 260.0), Triple(2, 420.0, 250.0)), listOf(CarromShot(C, -PI / 2, 0.12), CarromShot(C + 20, -PI / 2 - 0.05, 0.85)))),
        Lesson("Pocket a coin", "Hit the coin on the side away from the pocket. Pocket one of your own and you shoot again; miss and the turn passes.", Demo(listOf(Triple(1, 190.0, 210.0), Triple(10, 500.0, 330.0)), listOf(potting(430.0, 190.0, 210.0, 0, 0.42)))),
        Lesson("Cover the Queen", "After the Queen, pocket one of your own coins with the same or the very next shot. That covers it. If you don't, the Queen goes back to the middle.", Demo(listOf(Triple(Pieces.QUEEN, 560.0, 200.0), Triple(1, 185.0, 190.0)), listOf(potting(310.0, 560.0, 200.0, 1, 0.42), potting(430.0, 185.0, 190.0, 0, 0.42)))),
        Lesson("Fouls", "Pocketing the striker is a foul: you lose the turn and a coin of yours goes back (10 points in Freestyle). So is taking the Queen or your last coin too early.", Demo(listOf(Triple(10, 330.0, 330.0), Triple(1, 450.0, 280.0)), listOf(CarromShot(300.0, atan2(CarromBoard.pocketY[1] - B, CarromBoard.pocketX[1] - 300.0), 0.45)))),
        Lesson("How to win", "Classic: clear your colour, with the Queen covered. Disc Pool: just clear your colour. Freestyle: be first to the target with any coins.", Demo(listOf(Triple(1, 555.0, 190.0), Triple(11, 300.0, 300.0), Triple(12, 250.0, 420.0)), listOf(potting(300.0, 555.0, 190.0, 1, 0.42)))),
    )
}

/** The lessons one by one, each with a moving example. */
@Composable
internal fun CarromTutorial(settings: CarromSettings, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val lessons = CarromLessons.all
    val lesson = lessons[step]
    CarromPage("How to play", onDone, "carrom_tutorial") {
        DemoBoard(lesson, step, settings, Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { contentDescription = "Step ${step + 1} of ${lessons.size}" }) {
            for (i in lessons.indices) Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == step) CarromGold else Color.White.copy(alpha = 0.3f)))
        }
        CarromPanel {
            PanelTitle("${step + 1}. ${lesson.title}")
            Text(lesson.text, color = Color.White, fontSize = tableSp(15.dp), lineHeight = tableSp(21.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlainButton(if (step == 0) "Skip" else "Back", { if (step == 0) onDone() else step-- }, Modifier.weight(1f))
            GoldButton(if (step == lessons.lastIndex) "Done" else "Next", { if (step == lessons.lastIndex) onDone() else step++ }, Modifier.weight(1f).testTag("carrom_lesson_next"))
        }
        Note("The strict details, like penalty coins and when the Queen may be taken, can be changed in Settings.", align = TextAlign.Center)
    }
}

@Composable
private fun DemoBoard(lesson: Lesson, step: Int, settings: CarromSettings, modifier: Modifier) {
    val player = remember(step) { DemoPlayer(lesson.demo) }
    var time by remember(step) { mutableFloatStateOf(0f) }
    LaunchedEffect(step) {
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            time += ((now - last) / 1e9f).coerceIn(0f, 0.1f)
            last = now
        }
    }
    BoardBox(settings.board, { 0f }, modifier.semantics { contentDescription = "Example: ${lesson.title}" }) { side ->
        val pictures = rememberPieces(settings.coins, settings.striker, side)
        Canvas(Modifier.fillMaxSize()) { player.draw(this, time, pictures, BoardSpace(size.minDimension, 0f)) }
    }
}

/** Plays a [Demo] over and over: slide, pull, shoot, watch, next. The shots run on the game's own physics. */
internal class DemoPlayer(private val demo: Demo) {
    private class Take(val shot: CarromShot, val before: TableFrame, val run: List<TableFrame>, val after: TableFrame, val x: Double) {
        val seconds get() = LINE_UP + run.size / FPS + HOLD
    }

    private val takes: List<Take>
    private val still: TableFrame

    /** What fell in each shot. */
    val sunk = mutableListOf<List<Int>>()

    init {
        val w = demo.world()
        still = frame(w)
        var x = CarromBoard.CENTRE
        takes = demo.shots.map { shot ->
            val before = frame(w)
            w.shoot(0, shot)
            val run = mutableListOf<TableFrame>()
            val events = mutableListOf<PhysicsEvent>()
            val fell = mutableListOf<Int>()
            var sinking = emptyList<Sinking>()
            while ((w.moving || sinking.isNotEmpty()) && run.size < FPS * 12) {
                repeat((1 / CarromWorld.DT / FPS).toInt()) { if (w.moving) w.step(events) }
                sinking = sinking.map { it.copy(age = it.age + 1 / FPS) }.filter { it.age < CarromTable.SINK_SECONDS } +
                    events.filterIsInstance<PhysicsEvent.Sunk>().map { fell += it.piece; Sinking(it.piece, it.pocket, it.x, it.y, 0f) }
                events.clear()
                run += frame(w, sinking)
            }
            sunk += fell
            w.on[Pieces.STRIKER] = false
            Take(shot, before, run, frame(w), x).also { x = shot.x }
        }
    }

    private fun frame(w: CarromWorld, sinking: List<Sinking> = emptyList()) =
        TableFrame(FloatArray(Pieces.COUNT) { w.x[it].toFloat() }, FloatArray(Pieces.COUNT) { w.y[it].toFloat() }, w.on.copyOf(), sinking)

    fun draw(scope: DrawScope, time: Float, pictures: PiecePictures, space: BoardSpace) = with(scope) {
        if (takes.isEmpty()) return@with drawStill(time, pictures, space)
        var t = time % takes.fold(0f) { sum, it -> sum + it.seconds }
        val take = takes.first { k -> if (t < k.seconds) true else { t -= k.seconds; false } }
        val watch = t - LINE_UP
        when {
            watch < 0 -> {
                drawPieces(take.before, pictures, space)
                val slide = smooth(t / 0.8f)
                val pull = smooth((t - 0.9f) / 0.9f)
                val x = take.x + (take.shot.x - take.x) * slide
                aimWithHand(CarromAim(x, take.shot.angle, take.shot.power * pull, pulling = t > 0.9f), take.before, pictures, space)
            }
            else -> drawPieces(take.run.getOrNull((watch * FPS).toInt()) ?: take.after, pictures, space)
        }
    }

    private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun DrawScope.aimWithHand(aim: CarromAim, on: TableFrame, pictures: PiecePictures, space: BoardSpace) {
        val w = CarromWorld().also { w -> for (i in 1 until Pieces.COUNT) if (on.on[i]) w.put(i, on.x[i].toDouble(), on.y[i].toDouble()) }
        val preview = if (aim.pulling) aimPreview(w, aim.x, CarromBoard.BASE_Y, aim.angle) else null
        drawAim(aim, preview, AimGuide.Full, 0, own = !aim.pulling, pictures = pictures, space = space, beat = 0f)
        if (aim.pulling) {
            val pull = 40 + aim.power * 118
            finger(space.seen(aim.x - cos(aim.angle) * pull, CarromBoard.BASE_Y - sin(aim.angle) * pull, 0), space)
        }
    }

    /** A fingertip on the glass. */
    private fun DrawScope.finger(at: Offset, space: BoardSpace) {
        val r = 21 * space.scale
        drawCircle(Color.White.copy(alpha = 0.35f), r * 1.5f, at)
        drawCircle(Color.White.copy(alpha = 0.9f), r, at)
        drawCircle(Color(0xFF3B1D08).copy(alpha = 0.6f), r, at, style = Stroke(2.5f * space.scale))
    }

    private fun DrawScope.drawStill(time: Float, pictures: PiecePictures, space: BoardSpace) {
        val u = space.scale
        val beat = (time % 1.2f) / 1.2f
        val pulse = (sin(time * 2 * PI / 1.2).toFloat() + 1) / 2
        drawPieces(still, pictures, space)
        fun ring(at: Offset, r: Float, color: Color = CarromGold) = drawCircle(color.copy(alpha = 1f - beat), r * u * (1f + 0.45f * beat), at, style = Stroke(5f * u))
        when (demo.spot) {
            Spot.Board -> {
                for (p in 0..3) ring(space.at(CarromBoard.pocketX[p].toFloat(), CarromBoard.pocketY[p].toFloat()), CarromBoard.POCKET_R.toFloat())
                val a = space.seen(CarromBoard.CENTRE - CarromBoard.BASE_REACH - 28, CarromBoard.BASE_Y - 30, 0)
                val b = space.seen(CarromBoard.CENTRE + CarromBoard.BASE_REACH + 28, CarromBoard.BASE_Y + 30, 0)
                drawRoundRect(CarromGold.copy(alpha = 0.18f + 0.22f * pulse), a, Size(b.x - a.x, b.y - a.y), CornerRadius(27 * u))
                drawRoundRect(CarromGold, a, Size(b.x - a.x, b.y - a.y), CornerRadius(27 * u), style = Stroke(3f * u))
            }
            Spot.Coins -> {
                val white = time % 3f < 1.5f
                for (i in if (white) Pieces.WHITE else Pieces.BLACK) drawCircle(if (white) CarromGold else Color(0xFF7DD3FC), (CarromBoard.COIN_R + 2 + 2 * pulse).toFloat() * u, space.at(still.x[i], still.y[i]), style = Stroke(4f * u))
            }
            Spot.Queen -> ring(space.at(still.x[Pieces.QUEEN], still.y[Pieces.QUEEN]), CarromBoard.COIN_R.toFloat() + 6, Color(0xFFFF5D73))
            Spot.Slider -> {
                val x = CarromBoard.CENTRE + sin(time * 1.3).toFloat() * CarromBoard.BASE_REACH
                aimWithHand(CarromAim(x), still, pictures, space)
                // The slider under the board, brought onto it so the two can be seen together.
                val y = CarromBoard.BASE_Y + 78
                val a = space.seen(CarromBoard.CENTRE - CarromBoard.BASE_REACH, y - 9, 0)
                val b = space.seen(CarromBoard.CENTRE + CarromBoard.BASE_REACH, y + 9, 0)
                drawRoundRect(Color(0xCC2B1408), a, Size(b.x - a.x, b.y - a.y), CornerRadius(9 * u))
                drawRoundRect(CarromGold, a, Size(b.x - a.x, b.y - a.y), CornerRadius(9 * u), style = Stroke(2f * u))
                finger(space.seen(x, y, 0), space)
            }
            Spot.Aim -> aimWithHand(CarromAim(CarromBoard.CENTRE, -PI / 2 - 0.2 + 0.42 * sin(time * 0.9), 0.5, pulling = true), still, pictures, space)
            Spot.None -> Unit
        }
    }

    private companion object {
        const val FPS = 60f
        const val LINE_UP = 2.1f
        const val HOLD = 0.9f
    }
}
