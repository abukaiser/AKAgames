package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.SavedGame
import com.akagames.app.data.ThemeMode
import com.akagames.app.games.chess.ChessEnd
import com.akagames.app.games.chess.ChessGame
import com.akagames.app.games.chess.ChessLevel
import com.akagames.app.games.chess.ChessRecord
import com.akagames.app.games.chess.ChessSave
import com.akagames.app.games.chess.ChessSide
import com.akagames.app.games.chess.ChessStats
import com.akagames.app.games.chess.ChessTime
import com.akagames.app.games.chess.EndReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** Chess through its screens, by touch: every page, games against the computer, and small, large and turned screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class ChessFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container
    @After fun close() { scenario?.close() }

    private fun open(prefs: Map<String, String> = emptyMap(), fontScale: Float = 1f) {
        RuntimeEnvironment.setFontScale(fontScale)
        container.random = Random(4)
        runBlocking {
            container.settings.setThemeMode(ThemeMode.Dark)
            if (prefs.isNotEmpty()) container.gamePrefs.setAll("chess", prefs)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
        compose.openGameFromLibrary("chess", grid = true)
        compose.waitForTag("chess_home")
    }

    private fun save(moves: String, side: ChessSide = ChessSide.White, time: ChessTime = ChessTime.None, level: ChessLevel = ChessLevel.Easy) =
        ChessSave(ChessGame.replay(moves)!!, side, level, time, emptyList(), 1_000, 61_000).let { mapOf(SavedGame.KEY to SavedGame.write(it.write()), SavedGame.ABOUT to it.about()) }

    /** Every window, so dialogs show too. */
    private fun shot(name: String) {
        compose.waitForIdle()
        val views = android.view.inspector.WindowInspector.getGlobalWindowViews()
        val bmp = Bitmap.createBitmap(views[0].width, views[0].height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        for (v in views) { val at = IntArray(2).also(v::getLocationOnScreen); canvas.save(); canvas.translate(at[0].toFloat(), at[1].toFloat()); v.draw(canvas); canvas.restore() }
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun prefs() = runBlocking { container.gamePrefs.prefs("chess").first() }
    private fun line() = compose.onNodeWithTag("chess_turn").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString()
    private fun square(s: String) = compose.onNodeWithTag("chess_$s").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.joinToString()
    private fun tap(tag: String) { compose.waitForTag(tag); compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }
    private fun touch(tag: String) { compose.onNodeWithTag(tag).performClick(); compose.waitForIdle() }
    private fun play(from: String, to: String) { touch("chess_$from"); touch("chess_$to") }
    private fun until(what: String, done: () -> Boolean) {
        repeat(300) { if (done()) return; compose.advance(100, 50); Thread.sleep(5) }
        throw AssertionError("waited in vain: $what; ${if (shown("chess_turn")) line() else ""}")
    }

    @Test fun everyPageOpensAndCloses() {
        open()
        shot("chess_home")
        tap("chess_computer"); compose.waitForTag("chess_setup")
        for (l in ChessLevel.entries) { compose.onNodeWithContentDescription("Difficulty: ${l.label}").performScrollTo().assertHasClickAction() }
        compose.onNodeWithContentDescription("Difficulty: Expert").performClick()
        compose.onNodeWithContentDescription("Play as: Random").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Time for each player: 5 min").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs().let { it["level"] == "Expert" && it["play_as"] == "Random" && it["time"] == "Five" } }
        shot("chess_setup")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("chess_friends"); compose.waitForTag("chess_friends_menu"); shot("chess_friends")
        tap("chess_join"); compose.waitForTag("chess_join_page")
        compose.onNodeWithTag("chess_code").performScrollTo().performTextInput("hello"); tap("chess_join_code")
        compose.waitForText("That isn't a room code", substring = true); shot("chess_join")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("chess_host"); compose.waitForTag("chess_host_lobby")
        compose.onNodeWithTag("chess_friends_start").performScrollTo().assertIsNotEnabled()
        until("a code or the reason there is none") { shown("chess_code_shown") || compose.hasText("isn't on a Wi-Fi", substring = true) }
        shot("chess_lobby")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Close the room").performClick()
        compose.waitForTag("chess_friends_menu")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("chess_stats"); compose.waitForTag("chess_stats_page"); shot("chess_stats_empty")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("How to play").performClick(); compose.waitForTag("chess_help"); shot("chess_help")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("chess_settings"); compose.waitForTag("game_settings"); shot("chess_settings")
        compose.onNodeWithContentDescription("Board: Ocean").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Pieces: Flat").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show legal moves: OFF").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Default difficulty: Hard").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { prefs().let { it["board"] == "Ocean" && it["pieces"] == "Flat" && it["show_moves"] == "off" && it["level"] == "Hard" } }
        compose.onNodeWithText("About the engine and its licence").performScrollTo().performClick()
        compose.waitForTag("chess_engine")
        tap("chess_licence"); compose.waitForText("GNU GENERAL PUBLIC LICENSE", substring = true)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("chess_home"); shot("chess_home_ocean")
        compose.onNodeWithContentDescription("Back to games").performClick(); compose.waitForTag("game_library")
    }

    @Test fun aGameByTouchWithHintUndoAndRestart() {
        open()
        tap("chess_computer"); compose.waitForTag("chess_setup"); tap("chess_start"); compose.waitForTag("chess_board")
        assertEquals("Your turn", line()); assertEquals("e2, white pawn", square("e2")); assertEquals("e4", square("e4"))
        compose.onNodeWithTag("chess_tool_Undo").assertIsNotEnabled()
        shot("chess_start")
        touch("chess_g1"); shot("chess_selected")
        touch("chess_g3"); compose.advance(50, 50)
        assertEquals("The knight can't go there", line())
        compose.advance(2_000)
        play("e2", "e4")
        assertEquals("e4, white pawn", square("e4"))
        until("an answer") { line() == "Your turn" }
        compose.advance(400); shot("chess_answered")
        // The same with a drag.
        val board = compose.onNodeWithTag("chess_board")
        val from = compose.onNodeWithTag("chess_g1").getUnclippedBoundsInRoot(); val to = compose.onNodeWithTag("chess_f3").getUnclippedBoundsInRoot(); val at = board.getUnclippedBoundsInRoot()
        fun mid(b: androidx.compose.ui.unit.DpRect) = with(compose.density) { Offset(((b.left + b.right) / 2 - at.left).toPx(), ((b.top + b.bottom) / 2 - at.top).toPx()) }
        board.performTouchInput { down(mid(from)); moveTo((mid(from) + mid(to)) / 2f) }
        compose.waitForIdle(); shot("chess_dragging")
        board.performTouchInput { moveTo(mid(to)); up() }
        compose.waitForIdle()
        assertEquals("f3, white knight", square("f3"))
        until("an answer") { line() == "Your turn" }
        touch("chess_tool_Hint"); until("a hint") { line().startsWith("Hint: ") }; shot("chess_hint")
        touch("chess_tool_Undo"); assertEquals("g1, white knight", square("g1")); assertEquals("e4, white pawn", square("e4"))
        touch("chess_tool_Undo"); assertEquals("e2, white pawn", square("e2"))
        play("d2", "d4"); until("an answer") { line() == "Your turn" }
        touch("chess_tool_Moves"); compose.waitForTag("chess_moves"); shot("chess_moves")
        touch("chess_ply_1"); assertTrue(line(), line().startsWith("Looking back: 1. d4"))
        assertFalse("nothing can be played while looking back", square("e4").let { play("e2", "e4"); it != square("e4") })
        touch("chess_tool_Back to now"); assertEquals("Your turn", line())
        touch("chess_tool_Flip"); shot("chess_flipped")
        assertTrue(compose.onNodeWithTag("chess_e1").getUnclippedBoundsInRoot().top < compose.onNodeWithTag("chess_e8").getUnclippedBoundsInRoot().top)
        touch("chess_tool_Restart"); compose.onNodeWithText("Restart this round?").assertIsDisplayed()
        // The dialog's button; the tool has the same word.
        compose.onNode(androidx.compose.ui.test.hasText("Restart") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick(); compose.waitForIdle()
        assertEquals("d2, white pawn", square("d2")); assertEquals("Your turn", line())
        // Leaving a game that has moves in it offers to save it.
        play("e2", "e4"); until("an answer") { line() == "Your turn" }
        compose.onNodeWithContentDescription("Back").performClick(); compose.waitForTag("save_game"); compose.onNodeWithText("Save").performClick()
        compose.waitForTag("chess_continue"); shot("chess_continue")
        tap("chess_continue"); compose.waitForTag("chess_board"); assertEquals("e4, white pawn", square("e4"))
    }

    @Test fun mateShowsTheResultAndIsCounted() {
        open(save("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6") + mapOf("name" to "Abu"))
        tap("chess_continue"); compose.waitForTag("chess_board")
        play("h5", "f7"); compose.advance(1_500); compose.waitForTag("chess_result"); compose.advance(500); shot("chess_result")
        for (text in listOf("White wins", "Checkmate · you won!", "Abu (White)", "Computer (Black)", "4", "Easy", "Against the computer")) compose.onNodeWithText(text).assertExists()
        touch("chess_see_board"); assertEquals("White wins: checkmate", line()); shot("chess_after")
        touch("chess_tool_Result"); compose.advance(1_500); compose.waitForTag("chess_result")
        compose.waitUntil(WAIT_MS) { ChessStats.parse(prefs()["stats"]).computer.won == 1 }
        assertNull(prefs()[SavedGame.KEY]); assertEquals(1, runBlocking { container.records.bests.first()["chess"] })
        tap("chess_menu"); tap("chess_stats"); compose.waitForTag("chess_stats_page"); shot("chess_stats")
        tap("chess_game_1000"); compose.waitForTag("chess_replay"); shot("chess_replay")
        tap("chess_tool_Earlier"); compose.onNodeWithTag("chess_replay_at").assertExists(); assertEquals("h5, white queen", square("h5"))
        compose.onNodeWithContentDescription("Back").performClick(); compose.waitForTag("chess_stats_page")
    }

    /** The whole way with a friend: this app hosts, and another phone's half joins it over a real connection. */
    @Test fun aGameWithAFriend() {
        open(mapOf("name" to "Abu"))
        tap("chess_friends"); compose.waitForTag("chess_friends_menu"); tap("chess_host"); compose.waitForTag("chess_host_lobby")
        val records = com.akagames.app.FakeRecordStore(); var theirs = mapOf<String, String>()
        val sam = com.akagames.app.games.chess.ChessFriendsViewModel(records, com.akagames.app.games.chess.ChessArchive(records, { theirs }, { theirs = theirs + it }), Random(1), null, { System.nanoTime() / 1_000_000 }, System::currentTimeMillis) { "192.168.1.9" }
        val port = com.akagames.app.games.chess.ChessNet.PORT
        repeat(5) { if (sam.ui.value.rival == null) { sam.join("127.0.0.1:$port", "Sam", "", "sam"); repeat(20) { if (sam.ui.value.rival == null) { compose.advance(50, 50); Thread.sleep(5) } } } }
        compose.waitForText("Sam"); shot("chess_lobby_full")
        compose.onNodeWithTag("chess_friends_start").performScrollTo().assertIsEnabled().performClick(); compose.waitForTag("chess_board")
        until("Sam's board") { sam.ui.value.table.number == 1 }
        val white = sam.ui.value.table.mySide == ChessSide.Black
        fun theirs(uci: String) { until("Sam's turn") { sam.ui.value.table.canMove }; assertTrue(sam.move(com.akagames.app.games.chess.ChessMove.of(uci)!!)); until("$uci here") { square(uci.takeLast(2)) != uci.takeLast(2) } }
        fun mine(a: String, b: String) { until("my turn") { line() == "Your turn" }; play(a, b); assertTrue(square(b), square(b) != b) }
        if (white) { mine("e2", "e4"); theirs("e7e5"); mine("g1", "f3") } else { theirs("e2e4"); mine("e7", "e5"); theirs("g1f3") }
        assertTrue(line(), line().isNotEmpty())
        for (absent in listOf("Undo", "Hint", "Restart")) assertFalse(shown("chess_tool_$absent"))
        sam.offerDraw(); compose.waitForText("Sam offers a draw"); shot("chess_draw_offer"); touch("chess_draw_no")
        until("the answer") { sam.ui.value.drawBy == null }
        // Sam's phone drops out, and comes back by itself.
        val old = sam.link!!; old.cut()
        until("Sam to be back") { sam.link.let { it != null && it !== old } && sam.ui.value.rival?.connected == true && !shown("chess_claim") && compose.hasText(" · Connected") }
        touch("chess_tool_Resign"); compose.onNodeWithText("Resign this game?").assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasText("Resign") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        compose.advance(1_500); compose.waitForTag("chess_result"); compose.advance(400); shot("chess_friend_result")
        until("Sam's result") { sam.ui.value.table.game.end == ChessEnd(EndReason.Resignation, sam.ui.value.table.mySide) }
        sam.again(); compose.waitForText("Sam wants to play again!"); touch("chess_again")
        until("another game") { sam.ui.value.table.number == 2 }
        assertEquals("sides change over", white, sam.ui.value.table.mySide == ChessSide.White)
        sam.back(); compose.waitForText("Left the game · you won!")
        compose.advance(1_500); touch("chess_menu"); compose.waitForTag("chess_home")
        compose.waitUntil(WAIT_MS) { ChessStats.parse(prefs()["stats"]).friends.let { it.lost == 1 && it.won == 1 } }
    }

    /** A photo picked at the Spades table is yours in Hazari, Carrom and Chess, and goes to the friend's phone. */
    @Test fun yourPhotoShowsInEveryGameWithFriends() {
        val face = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        Canvas(face).apply {
            drawColor(0xFF7FB3D5.toInt()); paint.color = 0xFFC68642.toInt(); drawCircle(96f, 84f, 46f, paint)
            paint.color = 0xFF2E7D32.toInt(); drawOval(24f, 136f, 168f, 260f, paint)
        }
        val photo = java.io.ByteArrayOutputStream().also { face.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray().let(com.akagames.app.games.spades.SpadesAvatar::photo)
        runBlocking { container.gamePrefs.set("spades", "avatar", photo) }
        fun start(game: String) {
            scenario?.close()
            scenario = ActivityScenario.launch(MainActivity::class.java)
            compose.waitForTag("game_library"); compose.openGameFromLibrary(game, grid = true)
        }
        start("spades"); compose.waitForTag("spades_lobby"); tap("spades_friends"); compose.waitForTag("spades_choose_picture"); shot("picture_spades")
        touch("spades_choose_picture"); compose.waitForTag("spades_avatar_photo"); shot("picture_dialog")
        start("hazari"); compose.waitForTag("hazari_play_friends"); tap("hazari_play_friends"); compose.waitForTag("hazari_picture"); shot("picture_hazari")
        start("carrom"); compose.waitForTag("carrom_friends"); tap("carrom_friends"); compose.waitForTag("carrom_picture"); shot("picture_carrom")
        start("chess"); compose.waitForTag("chess_home"); tap("chess_friends"); compose.waitForTag("carrom_picture"); shot("picture_chess")
        tap("chess_host"); compose.waitForTag("chess_host_lobby")
        val records = com.akagames.app.FakeRecordStore()
        val sam = com.akagames.app.games.chess.ChessFriendsViewModel(records, com.akagames.app.games.chess.ChessArchive(records, { emptyMap() }, { }), Random(1), null, { System.nanoTime() / 1_000_000 }, System::currentTimeMillis) { "192.168.1.9" }
        val port = com.akagames.app.games.chess.ChessNet.PORT
        repeat(5) { if (sam.ui.value.rival == null) { sam.join("127.0.0.1:$port", "Sam", photo, "sam"); repeat(20) { if (sam.ui.value.rival == null) { compose.advance(50, 50); Thread.sleep(5) } } } }
        compose.waitForText("Sam"); shot("picture_chess_lobby")
        assertEquals(photo, sam.ui.value.rival!!.avatar)
        compose.onNodeWithTag("chess_friends_start").performScrollTo().performClick(); compose.waitForTag("chess_board"); shot("picture_chess_board")
        sam.back()
    }

    private fun picked(s: String) = compose.onNodeWithTag("chess_$s").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true

    /** Not only on the first move: the board is touched again and again as the game goes on. */
    @Test fun everyMoveShowsThePickedPieceAndHints() {
        open(mapOf("level" to "Beginner"))
        tap("chess_computer"); tap("chess_start"); compose.waitForTag("chess_board")
        for ((i, m) in listOf("a2" to "a3", "h2" to "h3", "b2" to "b3").withIndex()) {
            until("my turn") { line() == "Your turn" || line().startsWith("Check") }
            touch("chess_tool_Hint"); until("hint ${i + 1}") { line().startsWith("Hint: ") }; compose.advance(300); shot("chess_again_hint_$i")
            touch("chess_${m.first}"); compose.advance(500)
            assertTrue("move ${i + 1}: picked", picked(m.first)); shot("chess_again_$i")
            touch("chess_${m.first}"); assertFalse("move ${i + 1}: let go", picked(m.first))
            if (i == 2) {
                // By hand this time: the piece hangs from the finger on the way.
                val board = compose.onNodeWithTag("chess_board"); val at = board.getUnclippedBoundsInRoot()
                fun mid(s: String) = compose.onNodeWithTag("chess_$s").getUnclippedBoundsInRoot().let { b -> with(compose.density) { Offset(((b.left + b.right) / 2 - at.left).toPx(), ((b.top + b.bottom) / 2 - at.top).toPx()) } }
                board.performTouchInput { down(mid(m.first)); moveTo(mid(m.second)) }
                compose.waitForIdle(); assertTrue("carried", picked(m.first)); shot("chess_again_drag")
                board.performTouchInput { up() }; compose.waitForIdle()
            } else { touch("chess_${m.first}"); touch("chess_${m.second}") }
            assertFalse("move ${i + 1}: nothing left picked", picked(m.second))
            assertTrue("move ${i + 1}", square(m.second).endsWith("white pawn"))
        }
    }

    @Test fun promotionAsksAlsoLaterInTheGame() {
        open(save("a2a4 b7b5 a4b5 a7a6 b5a6 c7c6 a6a7 d7d6"))
        tap("chess_continue"); compose.waitForTag("chess_board")
        play("h2", "h3"); until("an answer") { line() == "Your turn" }
        // Whatever the computer did, one of these takes or steps to the last rank.
        for (to in listOf("b8", "a8")) if (!shown("chess_promotion")) { play("a7", to); compose.advance(100) }
        if (square("a7") == "a7, white pawn") compose.waitForTag("chess_promotion")
    }

    @Test fun promotionAsksWhichPiece() {
        open(save("a2a4 b7b5 a4b5 a7a6 b5a6 c7c6 a6a7 d7d6"))
        tap("chess_continue"); compose.waitForTag("chess_board")
        play("a7", "b8"); compose.waitForTag("chess_promotion"); shot("chess_promotion")
        assertEquals("nothing yet", "a7, white pawn", square("a7"))
        touch("chess_promote_N"); assertEquals("b8, white knight", square("b8"))
    }

    /** The picked piece comes up, its lines are drawn, and it is carried across; in the two looks most unlike each other. */
    private fun looks(name: String, look: Map<String, String>) {
        open(save("e2e4 e7e5 g1f3 b8c6 d2d4 e5d4 d1d4 g8f6 c1f4 d7d6") + look)
        tap("chess_continue"); compose.waitForTag("chess_board"); compose.advance(400); shot("chess_look_$name")
        touch("chess_d4"); compose.advance(700); shot("chess_look_${name}_queen")
        touch("chess_f3"); compose.advance(700); shot("chess_look_${name}_knight")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("chess_e5").performClick(); compose.mainClock.advanceTimeBy(180)
        Thread.sleep(50); compose.mainClock.advanceTimeByFrame(); shot("chess_look_${name}_moving")
        compose.mainClock.autoAdvance = true
        compose.advance(500); assertEquals("e5, white knight", square("e5"))
    }
    @Test fun looksLikeAWoodenSet() = looks("walnut", emptyMap())
    @Test fun looksLikeSilverOnEbony() = looks("ebony", mapOf("board" to "Ebony", "pieces" to "Silver"))
    @Test fun looksFlat() = looks("flat", mapOf("board" to "Slate", "pieces" to "Flat"))

    /** The head of a tall piece reaches over the next square; touching it there picks that piece. */
    @Test fun aTallPieceIsPickedByItsHead() {
        open(save("e2e4 e7e5 f1c4 b8c6"))
        tap("chess_continue"); compose.waitForTag("chess_board")
        val board = compose.onNodeWithTag("chess_board"); val at = board.getUnclippedBoundsInRoot(); val e2 = compose.onNodeWithTag("chess_e2").getUnclippedBoundsInRoot()
        fun touchAt(share: Float) { board.performTouchInput { val p = with(compose.density) { Offset(((e2.left + e2.right) / 2 - at.left).toPx(), (e2.top + (e2.bottom - e2.top) * share - at.top).toPx()) }; down(p); up() }; compose.waitForIdle() }
        fun picked(s: String) = compose.onNodeWithTag("chess_$s").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
        touchAt(0.2f); assertFalse(picked("e1"))
        touchAt(0.85f); assertTrue(picked("e1"))
        touchAt(0.85f); compose.advance(400); assertEquals("and moves to the square that is touched next", "e2, white king", square("e2"))
    }

    @Test fun checkIsShownAndMustBeAnswered() {
        open(save("e2e4 f7f6 d2d4 g7g5 a2a3 e7e6 b2b3 f8b4"))
        tap("chess_continue"); compose.waitForTag("chess_board")
        assertEquals("Check! Your king is attacked", line()); shot("chess_check")
        play("h2", "h3"); assertEquals("Your king is in check", line())
        play("a3", "b4"); assertEquals("b4, white pawn", square("b4"))
    }

    @Test fun aTimedGamePausesWhenOutOfSight() {
        open(mapOf("time" to "Five", "play_as" to "Black", "level" to "Beginner"))
        tap("chess_computer"); tap("chess_start"); compose.waitForTag("chess_board")
        until("the computer to open") { line() == "Your turn" }
        assertTrue("Black sits at the bottom", compose.onNodeWithTag("chess_e8").getUnclippedBoundsInRoot().top > compose.onNodeWithTag("chess_e1").getUnclippedBoundsInRoot().top)
        shot("chess_black_timed")
        compose.onNodeWithTag("chess_clock_Black").assertIsDisplayed()
        scenario!!.moveToState(Lifecycle.State.STARTED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitForTag("chess_paused"); shot("chess_paused")
        touch("chess_resume"); assertFalse(shown("chess_paused")); assertEquals("Your turn", line())
        scenario!!.recreate(); compose.waitForTag("chess_board")
    }

    private fun fits(name: String, fontScale: Float, least: Int) {
        open(save("e2e4 d7d5 e4d5 d8d5 b1c3 d5a2 a1a2 b8c6 f1a6 b7a6 c3b5 a6b5 d2d4 c6d4 d1d4 e7e6 d4d8 e8d8 a2a7 a8a7") + mapOf("name" to "Shahabuddin MM", "pieces" to "Marble", "board" to "Slate"), fontScale)
        tap("chess_continue"); compose.waitForTag("chess_board"); compose.advance(400); shot(name)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        for (tag in listOf("chess_board", "chess_tool_Undo", "chess_tool_Hint", "chess_tool_Restart", "chess_tool_Moves", "chess_tool_Flip", "chess_player_White", "chess_player_Black")) {
            val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag off screen: $b of $root", b.left >= root.left && b.right <= root.right + 1.dp && b.top >= root.top && b.bottom <= root.bottom + 1.dp)
        }
        val board = compose.onNodeWithTag("chess_board").getUnclippedBoundsInRoot()
        assertTrue("board only ${board.right - board.left}", board.right - board.left >= least.dp)
        assertEquals((board.right - board.left).value, (board.bottom - board.top).value, 1f)
        play("g1", "f3"); assertEquals("f3, white knight", square("f3"))
    }
    @Test fun fitsAPhone() = fits("chess_phone", 1f, 385)
    @Test @Config(qualifiers = "w320dp-h533dp-port-hdpi") fun fitsASmallPhoneWithLargeText() = fits("chess_small", 1.5f, 220)
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun fitsSideways() = fits("chess_land", 1f, 320)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi") fun fitsATablet() = fits("chess_tablet", 1f, 600)
}
