package com.akagames.app.games.skypatrol

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.data.ThemeMode
import com.akagames.app.theme.AkaGamesTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws every level's scenery with its boss, checks the boss bar and banners, and saves screenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xhdpi")
class SkySceneryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun window(): Bitmap {
        val view = compose.activity.window.decorView
        return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
    }

    @Test fun everyLevelDrawsItsSceneryAndBoss() {
        var game by mutableStateOf(SkyRules.newGame(height = 200f))
        var plane by mutableStateOf(SkyPlane.Falcon)
        compose.setContent {
            AkaGamesTheme(themeMode = ThemeMode.Light) {
                Box(Modifier.fillMaxSize()) {
                    Sky(androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(SkyUiState(game)) }, game.steady(), Color(0xFF3B82F6), plane, fullScreen = true, onMove = { _, _ -> }, onFieldHeight = {}, onPrimary = {})
                }
            }
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        val colors = mutableSetOf<Int>()
        for (level in 1..SkyScene.entries.size) {
            val hp = SkyRules.bossHp(level, SkyDifficulty.Normal)
            val boss = Boss(level, Vec(50f, SkyRules.BOSS_Y), hp * (level % 3 + 1) / 3, hp, age = 1f)
            val state = SkyRules.start(SkyRules.newGame(height = 200f)).copy(
                level = level,
                wave = level * SkyRules.WAVES_PER_LEVEL,
                time = 3f + level,
                boss = boss,
                banner = 0f,
                enemyShots = SkyRules.bossVolley(boss.copy(hp = hp / 4), boss.pos, Vec(50f, 180f), 36f).map { Shot(Vec(it.pos.x + it.vel.x * 0.4f, it.pos.y + it.vel.y * 0.4f), it.vel) },
                enemies = listOf(Enemy(1, EnemyKind.Scout, Vec(18f, 72f), 1, 18f, fireIn = 9f), Enemy(2, EnemyKind.Fighter, Vec(40f, 75f), 3, 40f, fireIn = 9f), Enemy(3, EnemyKind.Bomber, Vec(68f, 78f), 9, 68f, fireIn = 9f)),
            )
            plane = SkyPlane.entries[(level - 1) % SkyPlane.entries.size]
            val p = Vec(50f, 170f)
            game = state.copy(
                player = p,
                weapon = 3,
                wingmen = SkyRules.WINGMEN_STRENGTH,
                wingBoost = if (level % 2 == 0) 10f else 0f,
                shots = (0..3).flatMap { i -> SkyRules.volley(Vec(p.x, p.y - i * 22f), 3) },
                missiles = listOf(
                    Missile(Vec(30f, 120f), Vec(-20f, -80f), trail = List(12) { Vec(36f - it * 0.0f + (12 - it) * 0.5f, 132f - (12 - it) * -1.5f + -it * 0f) }.reversed()),
                    Missile(Vec(72f, 130f), Vec(25f, -80f), trail = List(12) { Vec(68f - (12 - it) * 0.3f, 130f + (12 - it) * 1.4f) }),
                ),
                enemyMissiles = listOf(Missile(Vec(80f, 95f), Vec(-8f, 30f), age = 1f, trail = List(12) { Vec(82f + (12 - it) * 0.25f, 95f - (12 - it) * 1.1f) })),
                explosions = listOf(Explosion(Vec(25f, 95f), 9f, age = 0.12f), Explosion(Vec(62f, 60f), 6f, age = 0.25f)),
                popups = listOf(Popup(Vec(25f, 95f), 60), Popup(Vec(55f, 45f), 500, age = 0.2f)),
                powerUps = listOf(PowerUp(Vec(15f, 150f), PowerKind.Missile), PowerUp(Vec(88f, 150f), PowerKind.Weapon), PowerUp(Vec(50f, 135f), PowerKind.Bomb)),
                ground = listOf(
                    GroundUnit(10, GroundKind.Tank, Vec(16f, 118f), 6, 6, heading = 3.4f, aim = SkyRules.angleTo(Vec(16f, 118f), p), fireIn = 1f, speed = 2f),
                    GroundUnit(11, if (level == 3 || level == 4) GroundKind.Boat else GroundKind.Flak, Vec(84f, 104f), 5, 5, heading = 3f, aim = SkyRules.angleTo(Vec(84f, 104f), p), fireIn = 1f),
                    GroundUnit(12, GroundKind.Sam, Vec(30f, 150f), 3, 5, heading = 3.14f, aim = SkyRules.angleTo(Vec(30f, 150f), p), fireIn = 1f),
                    GroundUnit(13, GroundKind.Tank, Vec(72f, 146f), 0, 6, heading = 2.8f, aim = 0f, fireIn = 1f, wreck = 1f),
                ),
                flak = listOf(FlakShell(Vec(80f, 120f), Vec(-10f, 40f), 0.5f)),
                bank = (level - 4) / 4f,
            ).let { it.copy(enemyShots = it.enemyShots + Shot(Vec(24f, 132f), Vec(10f, 30f), heavy = true)) }
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            compose.onNodeWithTag("sky_boss_bar").assertIsDisplayed()
            compose.onNodeWithText(bossName(level).uppercase()).assertIsDisplayed()
            val bmp = window()
            // The sky colour at the bottom left differs from level to level.
            colors += bmp.getPixel(4, bmp.height - 4)
            File(dir, "sky_level_$level.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue("distinct skies: ${colors.size}", colors.size >= SkyScene.entries.size - 1)
        // Banners: the warning before a boss and the new level's title.
        game = SkyRules.start(SkyRules.newGame()).copy(level = 3, wave = 12, bossWarning = 1f, banner = 1f, bannerKind = SkyBanner.Boss)
        compose.onNodeWithText("WARNING").assertIsDisplayed()
        compose.onNodeWithText("Boss ahead: ${bossName(3)}").assertIsDisplayed()
        compose.waitForIdle()
        window().let { b -> File(dir, "sky_warning.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        game = SkyRules.start(SkyRules.newGame()).copy(level = 4, wave = 13, banner = 2f, bannerKind = SkyBanner.Level)
        compose.onNodeWithText("Level 4").assertIsDisplayed()
        compose.onNodeWithText(SkyScene.Islands.title).assertIsDisplayed()
    }
}
