package com.akagames.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.AkaGamesApplication
import com.akagames.app.MainActivity
import com.akagames.app.data.ThemeMode
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.InterfaceStyle
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.hasText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Checks that the home screen and every game fit without overlapping on narrow screens and with
 * large text, in both themes. Also writes screenshots to app/build/screenshots for visual review.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class LayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null

    @After fun close() { scenario?.close() }

    private fun launch(theme: ThemeMode, fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        runBlocking {
            ApplicationProvider.getApplicationContext<AkaGamesApplication>().container.settings.setThemeMode(theme)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForTag("game_library")
    }

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        compose.waitForIdle()
        var bmp: Bitmap? = null
        scenario!!.onActivity { activity ->
            val view = activity.window.decorView
            bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(dir, "$name.png").outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val games = listOf(
        Triple("tictactoe", "ttt_board", "Two Players"),
        Triple("memory", "memory_board", null),
        Triple("racer", "racer_hub", null),
        Triple("moto", "moto_hub", null),
        Triple("eggcatcher", "egg_menu", null),
        Triple("numberslide", "slide_board", null),
        Triple("blocks", "blocks_levels", null),
        Triple("arrows", "arrows_board", "Hint (3)"),
        Triple("glowgrid", "glow_board", "Quest"),
        Triple("skypatrol", "sky_board", "Start"),
        Triple("skyline", "skyline_home", null),
        Triple("spades", "spades_lobby", null),
        Triple("carrom", "carrom_home", null),
        Triple("ludo", "ludo_home", null),
        Triple("chess", "chess_home", null),
    )

    private fun checkAllGames(prefix: String, grid: Boolean) {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        for ((id, boardTag, control) in games) {
            compose.openGameFromLibrary(id, grid)
            compose.onNodeWithContentDescription("Back to games").assertIsDisplayed()
            compose.onNodeWithContentDescription("How to play").assertIsDisplayed()
            // Spades opens on its player selection, which has nothing to restart yet.
            val buttons = if (id in setOf("spades", "racer", "moto", "eggcatcher", "carrom", "chess", "ludo", "skyline")) listOf("Back to games", "How to play") else listOf("Back to games", "How to play", "Restart")
            for (label in buttons) {
                val node = compose.onNodeWithContentDescription(label).fetchSemanticsNode()
                val touch = node.touchBoundsInRoot
                val minPx = 48 * node.layoutInfo.density.density - 0.5f
                assertTrue("$id: '$label' touch target ${touch.size} < 48dp", touch.width >= minPx && touch.height >= minPx)
            }
            // The game's page can take a moment to appear on a busy machine.
            compose.waitForTag(boardTag)
            compose.waitForIdle()
            val board = compose.onNodeWithTag(boardTag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$id board too small: ${board.height}", board.height >= 140.dp)
            assertTrue("$id board inside screen", board.left >= root.left && board.right <= root.right)
            if (control != null) {
                val byDescription = control.startsWith("Turn") || control.startsWith("Number")
                val node = if (byDescription) compose.onNodeWithContentDescription(control) else compose.onNodeWithText(control)
                val c = node.assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("$id: control overlaps board (${c.top} < ${board.bottom})", c.top >= board.bottom)
                assertTrue("$id: control below screen (${c.bottom} > ${root.bottom})", c.bottom <= root.bottom)
            }
            if (id == "blocks") {
                compose.onNodeWithTag("blocks_level_Beginner_1").performClick()
                compose.waitForTag("blocks_board")
                val b = compose.onNodeWithTag("blocks_board").getUnclippedBoundsInRoot()
                assertTrue("blocks board inside screen", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
                shot("${prefix}_blocks_board")
            }
            if (id == "spades") {
                // The player selection: every seat's Change button and PLAY can be reached.
                shot("${prefix}_spades_lobby")
                for (tag in listOf("spades_change_north", "spades_change_west", "spades_change_east", "spades_edit_name", "spades_play")) {
                    val b = compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
                    assertTrue("spades: $tag off screen ($b)", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
                }
                compose.onNodeWithTag("spades_play").performClick()
                compose.waitForTag("spades_table")
                // The bid panel and all 13 cards fit on screen, and the panel stays clear of your hand.
                compose.advance(3_000)
                compose.waitForTag("spades_bid_confirm")
                compose.onNodeWithContentDescription("Menu").assertIsDisplayed()
                compose.onNodeWithContentDescription("Undo").assertIsDisplayed()
                shot("${prefix}_spades_bidding")
                val hand = compose.onAllNodes(hasTestTagPrefix("hand_")).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
                assertEquals("13 cards in hand", 13, hand.size)
                val handTop = hand.minOf { compose.onNodeWithTag(it).getUnclippedBoundsInRoot().top }
                for (tag in (0..13).map { "spades_bid_$it" } + "spades_bid_confirm" + hand) {
                    val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
                    assertTrue("spades: $tag off screen ($b)", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
                    if (tag.startsWith("spades_bid")) assertTrue("spades: $tag overlaps the hand", b.bottom <= handTop)
                }
                // Bid, then look at the table while the others play.
                compose.onNodeWithTag("spades_bid_confirm").performClick()
                compose.advance(2_500)
                shot("${prefix}_spades_playing")
            }
            shot("${prefix}_$id")
            if (id == "spades") {
                // The table has no header: Back to games is in the Menu.
                compose.onNodeWithContentDescription("Menu").performClick()
                compose.waitForTag("game_settings")
                compose.onNodeWithText("Back to games").performScrollTo().performClick()
            } else {
                compose.onNodeWithContentDescription("Back to games").performClick()
            }
            // A round in progress (Spades after bidding) asks first.
            if (compose.onAllNodesWithText("Leave this round?").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText("Leave").performClick()
            }
            if (compose.onAllNodesWithText("Save this game?").fetchSemanticsNodes().isNotEmpty()) {
                shotWithDialogs("${prefix}_${id}_save")
                compose.onNodeWithText("Don't save").performClick()
            }
            compose.waitForTag("game_library")
        }
    }

    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("test tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    private val container get() = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container

    /** A screenshot that includes dialogs: every window drawn in order, dimmed behind the top one. */
    private fun shotWithDialogs(name: String) {
        compose.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val views = android.view.inspector.WindowInspector.getGlobalWindowViews()
        val base = views.first()
        val bmp = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        views.forEachIndexed { i, v ->
            if (i > 0) canvas.drawColor(android.graphics.Color.argb(140, 0, 0, 0))
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            canvas.save()
            canvas.translate(at[0].toFloat(), at[1].toFloat())
            v.draw(canvas)
            canvas.restore()
        }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Sky Patrol in full screen: the scores and buttons share one line at the top and the sky fills the rest. */
    private fun checkSkyFullScreen(prefix: String) {
        runBlocking { container.gamePrefs.set("skypatrol", "fullscreen", "on") }
        compose.openGameFromLibrary("skypatrol", grid = true)
        compose.waitForTag("sky_hud")
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val hud = compose.onNodeWithTag("sky_hud").getUnclippedBoundsInRoot()
        assertTrue("no regular header in full screen", compose.onAllNodesWithContentDescription("How to play").fetchSemanticsNodes().isEmpty())
        val parts = listOf("Back to games", "Start", "Game settings").map { compose.onNodeWithContentDescription(it).getUnclippedBoundsInRoot() } +
            listOf("SCORE", "LEVEL", "LIVES", "BEST").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }
        for (b in parts) {
            assertTrue("$prefix: HUD item $b outside the HUD line $hud", b.top >= hud.top - 0.5.dp && b.bottom <= hud.bottom + 0.5.dp)
            assertTrue("$prefix: HUD item $b off screen", b.left >= root.left && b.right <= root.right + 0.5.dp)
        }
        val board = compose.onNodeWithTag("sky_board").getUnclippedBoundsInRoot()
        assertTrue("$prefix: sky below the HUD", board.top >= hud.bottom - 0.5.dp)
        assertTrue("$prefix: sky fills the screen (${board.height} of ${root.height})", board.height >= (root.height - hud.height) * 0.9f)
        shot("${prefix}_sky_fullscreen")
        compose.onNodeWithTag("sky_primary").performClick()
        compose.advance(2_500)
        shot("${prefix}_sky_fullscreen_play")
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        shotWithDialogs("${prefix}_sky_settings")
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Back to games").performClick()
        if (compose.onAllNodesWithText("Leave this round?").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Leave").performClick()
        }
        compose.waitForTag("game_library")
        runBlocking { container.gamePrefs.set("skypatrol", "fullscreen", "off") }
    }

    /** Moto Rush: the garage and the ride both fit a small landscape screen, in both cameras. */
    private fun checkMotoLandscape(prefix: String) {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        fun onScreen(tag: String) {
            val b = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag off screen ($b)", b.left >= root.left && b.right <= root.right && b.top >= root.top && b.bottom <= root.bottom)
        }
        compose.openGameFromLibrary("moto", grid = true)
        compose.waitForTag("moto_hub")
        shot("${prefix}_moto_garage")
        compose.onNodeWithTag("moto_bike_Comet").performScrollTo().performClick()
        compose.onNodeWithText("Needs 12000 coins").assertExists()
        shot("${prefix}_moto_locked")
        compose.onNodeWithTag("moto_bike_Rookie").performScrollTo().performClick()
        onScreen("moto_ride")
        compose.onNodeWithTag("moto_upgrade_Engine").assertIsDisplayed()
        // The mode and place chips are at the end of the scrolling list, and scroll sideways.
        compose.onNodeWithTag("moto_hub_list").performTouchInput { swipeUp() }
        compose.advance(500)
        for (tag in listOf("moto_mode_2", "moto_scene_3")) {
            compose.onNodeWithTag(tag).performScrollTo()
            compose.advance(200)
            onScreen(tag)
        }
        compose.onNodeWithTag("moto_scene_2").performScrollTo().performClick()
        compose.onNodeWithTag("moto_ride").performClick()
        compose.waitForTag("moto_road")
        onScreen("moto_start")
        shot("${prefix}_moto_ready")
        compose.onNodeWithTag("moto_start").performClick()
        compose.onNodeWithTag("moto_gas").performTouchInput { down(center) }
        compose.advance(2_500)
        for (tag in listOf("moto_brake", "moto_gas", "moto_left", "moto_right")) onScreen(tag)
        for (label in listOf("Back to menu", "Restart", "How to play", "Game settings")) compose.onNodeWithContentDescription(label).assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("moto_road").description().contains("kilometres an hour"))
        shot("${prefix}_moto_ride")
        compose.onNodeWithTag("moto_gas").performTouchInput { up() }
        compose.onNodeWithContentDescription("Switch to the view from behind").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Switch to the view over the bars").fetchSemanticsNodes().isNotEmpty() }
        shot("${prefix}_moto_chase")
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        shot("${prefix}_moto_settings")
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
    }

    /** Highway Dash turns sideways: every control fits on a small landscape screen, in both cameras. */
    private fun checkRacerLandscape(prefix: String) {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        compose.openGameFromLibrary("racer", grid = true)
        compose.waitForTag("racer_hub")
        compose.onNodeWithTag("racer_mode_highway").performClick()
        compose.waitForTag("racer_road")
        fun onScreen(tag: String) {
            val b = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag off screen ($b)", b.left >= root.left && b.right <= root.right && b.top >= root.top && b.bottom <= root.bottom)
        }
        onScreen("racer_primary")
        onScreen("racer_brake")
        onScreen("racer_gas")
        shot("${prefix}_racer_ready")
        compose.onNodeWithText("Start").performClick()
        compose.onNodeWithTag("racer_gas").performTouchInput { down(center) }
        compose.advance(2_500)
        for (tag in listOf("racer_primary", "racer_brake", "racer_gas", "racer_left", "racer_right")) onScreen(tag)
        for (label in listOf("Back to menu", "Restart", "How to play", "Game settings")) compose.onNodeWithContentDescription(label).assertIsDisplayed()
        shot("${prefix}_racer_cockpit")
        compose.onNodeWithTag("racer_gas").performTouchInput { up() }
        compose.onNodeWithContentDescription("Switch to chase camera").performClick()
        // The camera is saved in the background, then the road switches to it.
        compose.waitUntil(5_000) { compose.onNodeWithTag("racer_road").description().contains("chase view") }
        shot("${prefix}_racer_chase")
        // Settings: the camera choice and the cars, then back to the road.
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        compose.onNodeWithContentDescription("Camera: COCKPIT").performClick()
        compose.onNodeWithTag("racer_car_Rally").performScrollTo().performClick()
        shot("${prefix}_racer_settings")
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onNodeWithTag("racer_road").description().contains("cockpit view") }
    }

    /** City Missions: the hub, the missions, the garage and a drive in both cameras, with every control on screen. */
    private fun checkCityLandscape(prefix: String) {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val container = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container
        runBlocking {
            container.gamePrefs.setAll("racer", mapOf("city_coins" to "6000", "city_stars" to (1..10).joinToString(",") { "$it:${1 + it % 3}" }))
        }
        compose.openGameFromLibrary("racer", grid = true)
        compose.waitForTag("racer_hub")
        compose.advance(500)
        fun onScreen(tag: String) {
            val b = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag off screen ($b)", b.left >= root.left - 0.5.dp && b.right <= root.right + 0.5.dp && b.top >= root.top - 0.5.dp && b.bottom <= root.bottom + 0.5.dp)
        }
        for (tag in listOf("racer_mode_city", "racer_mode_highway", "racer_mode_garage")) onScreen(tag)
        shot("${prefix}_city_hub")

        // The garage: buy the saloon and an upgrade.
        compose.onNodeWithTag("racer_mode_garage").performClick()
        compose.waitForTag("city_garage")
        compose.onNodeWithTag("city_car_Volt").performScrollTo().performClick()
        compose.onNodeWithTag("city_buy").performClick()
        compose.waitUntil(5_000) { compose.hasText("You're driving this") }
        compose.onNodeWithTag("city_upgrade_Engine").performScrollTo().performClick()
        compose.advance(300)
        shot("${prefix}_city_garage")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("racer_hub")

        // The missions: the first eleven are open.
        compose.onNodeWithTag("racer_mode_city").performClick()
        compose.waitForTag("city_missions")
        shot("${prefix}_city_missions")
        compose.onNodeWithTag("city_missions").performScrollToNode(hasTestTag("city_mission_11"))
        compose.onNodeWithTag("city_mission_11").performClick()
        compose.waitForTag("city_start")
        shot("${prefix}_city_brief_night")
        compose.onNodeWithTag("city_start").performClick()
        compose.onNodeWithTag("city_gas").performTouchInput { down(center) }
        compose.advance(2_500)
        for (tag in listOf("city_wheel", "city_gear", "city_brake", "city_gas", "city_minimap")) onScreen(tag)
        for (label in listOf("Back to missions", "Restart", "How to play", "Game settings")) compose.onNodeWithContentDescription(label).assertIsDisplayed()
        shot("${prefix}_city_night_chase")
        compose.onNodeWithTag("city_gas").performTouchInput { up() }
        compose.onNodeWithContentDescription("Switch to cockpit camera").performClick()
        compose.waitUntil(5_000) { compose.onNodeWithTag("city_view").description().contains("cockpit view") }
        compose.advance(300)
        shot("${prefix}_city_night_cockpit")
        compose.onNodeWithContentDescription("Game settings").performClick()
        compose.waitForTag("game_settings")
        shot("${prefix}_city_settings")
        compose.onNodeWithContentDescription("Camera: CHASE").performClick()
        compose.onNodeWithTag("settings_done").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onNodeWithTag("city_view").description().contains("chase view") }

        // A day mission in the car park, and the result panel after giving up the time.
        compose.onNodeWithContentDescription("Back to missions").performClick()
        if (compose.onAllNodesWithText("Leave this round?").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Leave").performClick()
        compose.waitForTag("city_missions")
        compose.onNodeWithTag("city_mission_3").performClick()
        compose.waitForTag("city_start")
        compose.onNodeWithTag("city_start").performClick()
        compose.onNodeWithTag("city_gas").performTouchInput { down(center) }
        compose.advance(1_500)
        compose.onNodeWithTag("city_gas").performTouchInput { up() }
        shot("${prefix}_city_day_chase")
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun cityMissionsLandscape() {
        launch(ThemeMode.Dark, 1f)
        checkCityLandscape("land")
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-xhdpi")
    fun cityMissionsLandscapeLargeFont() {
        launch(ThemeMode.Light, 1.5f)
        checkCityLandscape("land_font")
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun highwayDashLandscape() {
        launch(ThemeMode.Dark, 1f)
        checkRacerLandscape("land")
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-xhdpi")
    fun highwayDashLandscapeLargeFont() {
        launch(ThemeMode.Light, 1.5f)
        checkRacerLandscape("land_font")
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun motoRushLandscape() {
        launch(ThemeMode.Dark, 1f)
        checkMotoLandscape("land")
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-xhdpi")
    fun motoRushLandscapeLargeFont() {
        launch(ThemeMode.Light, 1.5f)
        checkMotoLandscape("land_font")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun skyPatrolFullScreenNarrow() {
        launch(ThemeMode.Dark, 1f)
        checkSkyFullScreen("narrow")
    }

    @Test @Config(qualifiers = "w360dp-h720dp-port-xhdpi")
    fun skyPatrolFullScreenLargestFont() {
        launch(ThemeMode.Light, 2f)
        checkSkyFullScreen("font2x")
    }

    private fun cardLefts(): Set<Float> = listOf("tictactoe", "memory", "racer", "numberslide").mapNotNull { id ->
        compose.onAllNodesWithTag("game_card_$id").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.left
    }.toSet()

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun regularPhoneDarkTwoColumnGrid() {
        launch(ThemeMode.Dark, 1f)
        assertEquals("two columns", 2, cardLefts().size)
        shot("dark_home_grid")
        checkAllGames("dark", grid = true)
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("layout_List"))
        compose.onNodeWithTag("layout_List").performClick()
        compose.waitForTag("game_row_tictactoe")
        shot("dark_home_list")
        compose.onNodeWithTag("layout_Banner").performClick()
        compose.waitForTag("game_banner_tictactoe")
        shot("dark_home_banners")
        compose.onNodeWithTag("layout_List").performClick()
        // The layout is saved before it shows, so the banners are still there for a moment.
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("game_banner_tictactoe").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("game_row_tictactoe"))
        compose.onNodeWithTag("game_row_tictactoe").performClick()
        compose.waitForTag("game_details")
        shotWithDialogs("dark_home_details")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("game_details").fetchSemanticsNodes().isEmpty() }
        runBlocking { container.records.submitResult("racer", 1076, com.akagames.app.data.ScoreDirection.HigherIsBetter) }
        compose.onNodeWithTag("nav_stats").performClick()
        compose.waitForTag("stat_racer")
        shot("dark_home_stats")
        compose.onNodeWithTag("nav_home").performClick()
        compose.onNodeWithTag("search_toggle").performClick()
        compose.waitForTag("game_search")
        shot("dark_home_search")
        compose.onNodeWithTag("search_close").performClick()
        compose.openFromMenu("Settings")
        compose.waitForText("Light or dark")
        shot("dark_settings")
        compose.onNodeWithTag("settings_list").performScrollToNode(hasText("Check for updates"))
        shot("dark_settings_2")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.openFromMenu("About")
        compose.waitForText("About the developer")
        shot("dark_about")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun regularPhoneLight() {
        launch(ThemeMode.Light, 1f)
        shot("light_home_grid")
        checkAllGames("light", grid = true)
        compose.openFromMenu("Settings")
        compose.waitForText("Light or dark")
        shot("light_settings")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForTag("game_library")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Game records")
        shot("light_menu")
    }

    /** Every interface style, in dark and light, with a different color theme each: home and Settings. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun everyInterfaceStyle() {
        val store = ApplicationProvider.getApplicationContext<AkaGamesApplication>().container.settings
        runBlocking { store.setFont(AppFont.Inter) }
        launch(ThemeMode.Dark, 1f)
        val themes = listOf(ColorTheme.AkaGames, ColorTheme.Ocean, ColorTheme.Violet, ColorTheme.AkaRed, ColorTheme.Emerald, ColorTheme.Amoled)
        InterfaceStyle.entries.zip(themes).forEach { (style, colors) ->
            for (mode in listOf(ThemeMode.Dark, ThemeMode.Light)) {
                runBlocking {
                    store.setInterfaceStyle(style)
                    store.setColorTheme(colors)
                    store.setThemeMode(mode)
                }
                compose.waitForTag("game_library")
                shot("style_${style.name.lowercase()}_${mode.name.lowercase()}_home")
            }
        }
        runBlocking {
            store.setInterfaceStyle(InterfaceStyle.Aurora)
            store.setColorTheme(ColorTheme.AkaGames)
            store.setThemeMode(ThemeMode.Dark)
        }
        compose.openFromMenu("Settings")
        compose.waitForText("Light or dark")
        shot("style_aurora_settings")
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("text_preview"))
        compose.onNodeWithTag("text_preview").performScrollTo()
        shot("style_aurora_settings_2")
        for (font in AppFont.entries) {
            runBlocking { store.setFont(font); store.setFontSize(if (font == AppFont.Handwriting) 150 else 85) }
            compose.waitForIdle()
            shot("font_${font.name.lowercase()}")
        }
        runBlocking { store.setFont(AppFont.Inter); store.setFontSize(100); store.setInterfaceStyle(InterfaceStyle.Flat) }
    }

    /** Every game, and the in-game settings popup, drawn in the given interface styles. */
    private fun checkGamesInStyles(looks: List<Triple<InterfaceStyle, ColorTheme, ThemeMode>>) {
        val store = container.settings
        launch(looks.first().third, 1f)
        for ((style, colors, mode) in looks) {
            runBlocking {
                store.setInterfaceStyle(style)
                store.setColorTheme(colors)
                store.setThemeMode(mode)
            }
            compose.waitForTag("game_library")
            val prefix = "game_${style.name.lowercase()}_${mode.name.lowercase()}"
            checkAllGames(prefix, grid = true)
            compose.openGameFromLibrary("spades", grid = true)
            compose.onNodeWithContentDescription("Game settings").performScrollTo().performClick()
            compose.waitForTag("game_settings")
            shotWithDialogs("${prefix}_settings_popup")
            compose.onNodeWithTag("settings_done").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Back to games").performScrollTo().performClick()
            compose.waitForTag("game_library")
        }
        runBlocking { store.setInterfaceStyle(InterfaceStyle.Flat); store.setColorTheme(ColorTheme.AkaGames) }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun gamesInAuroraNeonAndGlass() = checkGamesInStyles(
        listOf(
            Triple(InterfaceStyle.Aurora, ColorTheme.AkaGames, ThemeMode.Dark),
            Triple(InterfaceStyle.Neon, ColorTheme.Ocean, ThemeMode.Dark),
            Triple(InterfaceStyle.Glass, ColorTheme.Violet, ThemeMode.Light),
        ),
    )

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun gamesInMetalCarbonAndGlass() = checkGamesInStyles(
        listOf(
            Triple(InterfaceStyle.Metal, ColorTheme.SteelBlue, ThemeMode.Dark),
            Triple(InterfaceStyle.Carbon, ColorTheme.Amber, ThemeMode.Dark),
            Triple(InterfaceStyle.Glass, ColorTheme.Rose, ThemeMode.Dark),
        ),
    )

    /** The Spades table in every interface style, over each painted background. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun spadesTableInEveryStyle() {
        val store = container.settings
        launch(ThemeMode.Dark, 1f)
        val backgrounds = listOf("Night", "Wood", "Felt", "Stone", "Night", "Wood")
        val themes = listOf(ColorTheme.Ocean, ColorTheme.AkaGames, ColorTheme.Emerald, ColorTheme.Violet, ColorTheme.AkaRed, ColorTheme.Amber)
        InterfaceStyle.entries.forEachIndexed { i, style ->
            runBlocking {
                store.setInterfaceStyle(style)
                store.setColorTheme(themes[i])
                container.gamePrefs.set("spades", "background", backgrounds[i])
            }
            compose.openGameFromLibrary("spades", grid = true)
            compose.waitForTag("spades_lobby")
            shot("spades_table_${style.name.lowercase()}_${backgrounds[i].lowercase()}")
            compose.onNodeWithContentDescription("Back to games").performScrollTo().performClick()
            compose.waitForTag("game_library")
        }
        runBlocking {
            store.setInterfaceStyle(InterfaceStyle.Flat)
            store.setColorTheme(ColorTheme.AkaGames)
            container.gamePrefs.set("spades", "background", "Night")
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun narrowPhoneUsesOneColumn() {
        launch(ThemeMode.Dark, 1f)
        assertEquals("one column", 1, cardLefts().size)
        shot("narrow_home")
        checkAllGames("narrow", grid = true)
    }

    @Test @Config(qualifiers = "w360dp-h720dp-port-xhdpi")
    fun largestFontScale() {
        launch(ThemeMode.Light, 2f)
        assertEquals("one column at 2x text", 1, cardLefts().size)
        shot("font2x_home")
        checkAllGames("font2x", grid = true)
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("layout_List"))
        compose.onNodeWithTag("game_library").performScrollToNode(hasTestTag("layout_List"))
        compose.onNodeWithTag("layout_List").performClick()
        compose.waitForTag("game_row_tictactoe")
        shot("font2x_home_list")
        compose.openFromMenu("Settings")
        compose.waitForText("Light or dark")
        shot("font2x_settings")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun resultPanelFits() {
        launch(ThemeMode.Dark, 1.3f)
        compose.openGameFromLibrary("tictactoe", grid = true)
        compose.onNodeWithText("Two Players").performClick()
        listOf(0, 3, 1, 4, 2).forEach { compose.onNodeWithTag("ttt_cell_$it").performClick() }
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val board = compose.onNodeWithTag("ttt_board").getUnclippedBoundsInRoot()
        val again = compose.onNodeWithText("Play again").assertIsDisplayed().getUnclippedBoundsInRoot()
        val back = compose.onNodeWithText("Back to games").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(again.top >= board.bottom && back.bottom <= root.bottom)
        shot("dark_ttt_result")
        compose.onNodeWithContentDescription("How to play").performClick()
        shot("dark_how_to_play")
    }
}
