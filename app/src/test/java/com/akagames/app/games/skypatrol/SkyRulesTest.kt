package com.akagames.app.games.skypatrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SkyRulesTest {
    private fun running() = SkyRules.start(SkyRules.newGame())

    /** Advances [seconds] of play, optionally steering the plane each step. */
    private fun play(start: SkyState, seconds: Float, random: Random, pilot: (SkyState) -> SkyState = { it }): SkyState {
        var s = start
        repeat((seconds / SkyRules.STEP).toInt()) {
            if (s.isOver) return s
            s = SkyRules.step(pilot(s), random)
        }
        return s
    }

    /** Keeps the plane under the nearest enemy, low on the field. */
    private val hunter: (SkyState) -> SkyState = { s ->
        val target = s.enemies.minByOrNull { kotlin.math.abs(it.pos.x - s.player.x) }
        val dx = ((target?.pos?.x ?: (SkyRules.WIDTH / 2)) - s.player.x).coerceIn(-1.5f, 1.5f)
        SkyRules.moveBy(s, dx, 1f)
    }

    @Test fun `nothing happens before Start or while paused`() {
        val ready = SkyRules.newGame()
        assertEquals(ready, SkyRules.step(ready, Random(1)))
        val paused = SkyRules.pause(play(running(), 3f, Random(1)))
        assertEquals(SkyStatus.Paused, paused.status)
        assertEquals(paused, SkyRules.step(paused, Random(1)))
        assertEquals(paused, SkyRules.moveBy(paused, 10f, 0f))
    }

    @Test fun `the plane stays in the lower field`() {
        var s = running()
        s = SkyRules.moveBy(s, -500f, -500f)
        assertEquals(6f, s.player.x)
        assertEquals(SkyRules.HEIGHT * 0.35f, s.player.y)
        s = SkyRules.moveBy(s, 500f, 500f)
        assertEquals(SkyRules.WIDTH - 6f, s.player.x)
        assertEquals(SkyRules.HEIGHT - 8f, s.player.y)
    }

    @Test fun `the plane fires by itself, more shots at higher gun levels`() {
        val s = play(running(), 0.05f, Random(1))
        assertEquals(1, s.shots.size)
        assertTrue(s.shots.all { it.vel.y < 0 })
        assertEquals(listOf(1, 2, 3, 4), (1..4).map { SkyRules.volley(Vec(50f, 100f), it).size })
        assertEquals(4, SkyRules.volley(Vec(50f, 100f), 9).size)
    }

    @Test fun `waves grow and bring tougher planes`() {
        assertTrue(SkyRules.waveEnemies(1).all { it == EnemyKind.Scout })
        assertTrue(EnemyKind.Fighter in SkyRules.waveEnemies(2))
        assertTrue(EnemyKind.Bomber in SkyRules.waveEnemies(3))
        assertTrue(SkyRules.waveEnemies(5).size > SkyRules.waveEnemies(1).size)
        assertTrue(SkyRules.spawnInterval(20) >= 0.45f && SkyRules.speedFactor(50) <= 1.6f)
    }

    @Test fun `shooting enemies scores and clearing a wave starts the next`() {
        val s = play(running(), 40f, Random(3), hunter)
        assertTrue("score ${s.score}", s.score > 0)
        assertTrue("wave ${s.wave}", s.wave >= 2)
    }

    @Test fun `rounds are reproducible with the same seed`() {
        assertEquals(play(running(), 20f, Random(9), hunter), play(running(), 20f, Random(9), hunter))
    }

    @Test fun `an enemy bullet costs a life and a gun level, then shields the plane`() {
        val p = Vec(50f, 120f)
        var s = running().copy(player = p, weapon = 3, enemyShots = listOf(Shot(p, Vec(0f, 0f))))
        s = SkyRules.step(s, Random(1))
        assertEquals(2, s.lives)
        assertEquals(2, s.weapon)
        assertTrue(s.shielded > 0f)
        // While shielded, another bullet does nothing.
        s = SkyRules.step(s.copy(enemyShots = listOf(Shot(s.player, Vec(0f, 0f)))), Random(1))
        assertEquals(2, s.lives)
    }

    @Test fun `losing the last life ends the round`() {
        val p = Vec(50f, 120f)
        val s = SkyRules.step(running().copy(player = p, lives = 1, enemyShots = listOf(Shot(p, Vec(0f, 0f)))), Random(1))
        assertEquals(0, s.lives)
        assertTrue(s.isOver)
        assertEquals(s, SkyRules.step(s, Random(1)))
    }

    @Test fun `power-ups upgrade the guns and repair, up to their limits`() {
        val p = Vec(50f, 120f)
        var s = running().copy(player = p, lives = 2, powerUps = listOf(PowerUp(p, PowerKind.Weapon), PowerUp(p, PowerKind.Repair)))
        s = SkyRules.step(s, Random(1))
        assertEquals(2, s.weapon)
        assertEquals(3, s.lives)
        assertTrue(s.powerUps.isEmpty())
        s = SkyRules.step(s.copy(weapon = SkyRules.MAX_WEAPON, powerUps = listOf(PowerUp(p, PowerKind.Weapon), PowerUp(p, PowerKind.Repair))), Random(1))
        assertEquals(SkyRules.MAX_WEAPON, s.weapon)
        assertEquals(SkyRules.MAX_LIVES, s.lives)
    }

    @Test fun `a sitting plane is eventually shot down`() {
        val s = play(running(), 600f, Random(5))
        assertTrue(s.isOver)
    }

    @Test fun `a full-screen field is taller, within limits, and the plane starts near its bottom`() {
        val tall = SkyRules.newGame(height = 200f)
        assertEquals(200f, tall.height)
        assertEquals(182f, tall.player.y)
        assertEquals(SkyRules.HEIGHT, SkyRules.newGame(height = 90f).height)
        assertEquals(SkyRules.MAX_HEIGHT, SkyRules.newGame(height = 900f).height)
        // The plane may fly lower on the taller field, but not off it.
        val moved = SkyRules.moveBy(SkyRules.start(tall), 0f, 500f)
        assertEquals(192f, moved.player.y)
        // Waves are still cleared on a tall field.
        val s = play(SkyRules.start(tall), 40f, Random(3), hunter)
        assertTrue("wave ${s.wave}", s.wave >= 2)
    }

    @Test fun `harder levels shoot down a sitting plane sooner`() {
        fun timeToLose(d: SkyDifficulty) = (1..6).map { seed -> play(SkyRules.start(SkyRules.newGame(d)), 900f, Random(seed)).time }.average()
        val easy = timeToLose(SkyDifficulty.Easy)
        val normal = timeToLose(SkyDifficulty.Normal)
        val hard = timeToLose(SkyDifficulty.Hard)
        assertTrue("easy $easy > normal $normal > hard $hard", easy > normal && normal > hard)
    }

    @Test fun `event totals count shots, hits, kills, pick-ups and hits taken`() {
        val s = play(running(), 30f, Random(3), hunter)
        assertTrue("volleys ${s.volleys}", s.volleys >= 150)
        assertTrue(s.kills > 0 && s.hits >= s.kills)
        val p = s.player
        val picked = SkyRules.step(s.copy(powerUps = listOf(PowerUp(p, PowerKind.Weapon))), Random(1))
        assertEquals(s.pickups + 1, picked.pickups)
        val hit = SkyRules.step(s.copy(shielded = 0f, enemyShots = listOf(Shot(p, Vec(0f, 0f)))), Random(1))
        assertEquals(s.playerHits + 1, hit.playerHits)
    }

    @Test fun `sounds follow what happened between frames`() {
        val ready = SkyRules.newGame()
        val started = SkyRules.start(ready)
        assertEquals(listOf(com.akagames.app.sound.Sfx.Wave), skySounds(ready, started))
        val a = play(running(), 5f, Random(3), hunter)
        val b = a.copy(time = a.time + 0.1f, volleys = a.volleys + 1, kills = a.kills + 1, hits = a.hits + 1, pickups = a.pickups + 1, playerHits = a.playerHits + 1)
        assertEquals(
            listOf(com.akagames.app.sound.Sfx.Shoot, com.akagames.app.sound.Sfx.Explode, com.akagames.app.sound.Sfx.PowerUp, com.akagames.app.sound.Sfx.PlayerHit),
            skySounds(a, b),
        )
        assertEquals(listOf(com.akagames.app.sound.Sfx.EnemyHit), skySounds(a, a.copy(time = a.time + 0.1f, hits = a.hits + 1)))
        assertEquals(listOf(com.akagames.app.sound.Sfx.GameOver), skySounds(a, a.copy(time = a.time + 0.1f, status = SkyStatus.Over)))
        // A restart is silent.
        assertTrue(skySounds(a, SkyRules.newGame()).isEmpty())
    }

    @Test fun `each difficulty keeps its own best`() {
        assertEquals("skypatrol", SkyPatrolGame.recordId(SkyDifficulty.Normal))
        assertEquals("skypatrol_hard", SkyPatrolGame.recordId(SkyDifficulty.Hard))
        assertEquals(null, SkyPatrolGame.bestSummary(mapOf("skypatrol" to 1200)))
        assertEquals("Best: Easy 300 · Normal 1200", SkyPatrolGame.bestSummary(mapOf("skypatrol" to 1200, "skypatrol_easy" to 300)))
    }

    @Test fun `settings fall back to defaults`() {
        assertEquals(SkySettings(), SkySettings.from(emptyMap()))
        val s = SkySettings.from(mapOf("difficulty" to "Hard", "plane" to "Arrow", "fullscreen" to "on", "sound" to "off", "volume" to "0.3"))
        assertEquals(SkyDifficulty.Hard, s.difficulty)
        assertEquals(SkyPlane.Arrow, s.plane)
        assertTrue(s.fullScreen)
        assertEquals(false, s.sound.on)
        assertEquals(0.3f, s.sound.volume)
        assertEquals(SkyDifficulty.Normal, SkySettings.from(mapOf("difficulty" to "Impossible")).difficulty)
    }
}
