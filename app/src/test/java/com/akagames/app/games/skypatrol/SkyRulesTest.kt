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
}
