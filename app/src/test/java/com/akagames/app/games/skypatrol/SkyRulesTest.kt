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
        assertTrue(SkyRules.spawnInterval(20) >= 0.45f && SkyRules.speedFactor(50) <= 1.75f)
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
        // (No ground fire here: the plane must last the whole half minute.)
        val s = play(running().copy(groundIn = 1e9f), 30f, Random(3), hunter)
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

    /** A running round at the end of [level]'s last wave, with nothing left on the field. */
    private fun lastWaveCleared(level: Int = 1, difficulty: SkyDifficulty = SkyDifficulty.Normal) =
        SkyRules.start(SkyRules.newGame(difficulty)).copy(level = level, wave = level * SkyRules.WAVES_PER_LEVEL, toSpawn = emptyList(), enemies = emptyList(), banner = 0f)

    private fun stepFor(start: SkyState, seconds: Float, random: Random = Random(1), each: (SkyState) -> SkyState = { it }): SkyState {
        var s = start
        repeat((seconds / SkyRules.STEP).toInt()) { s = each(SkyRules.step(s, random)) }
        return s
    }

    @Test fun `a level's last wave brings a warning and then the boss`() {
        val warned = SkyRules.step(lastWaveCleared(), Random(1))
        assertTrue(warned.bossFight)
        assertEquals(SkyBanner.Boss, warned.bannerKind)
        assertEquals(null, warned.boss)
        assertEquals(1, warned.level)
        // No new wave and no boss until the warning ends; then it flies in once.
        val arrived = stepFor(warned, SkyRules.BOSS_WARNING + 0.1f) { it.copy(shielded = 5f) }
        val boss = arrived.boss!!
        assertEquals(1, arrived.bossArrivals)
        assertEquals(SkyRules.bossHp(1, SkyDifficulty.Normal), boss.maxHp)
        assertTrue(arrived.toSpawn.isEmpty())
        assertEquals(4, arrived.wave)
        assertEquals("1-★", levelLabel(arrived))
        // It reaches its place and starts firing.
        val fighting = stepFor(arrived, 5f) { it.copy(shielded = 5f) }
        assertTrue(fighting.boss!!.arrived)
        assertTrue(fighting.boss!!.volleys > 0)
        assertTrue(fighting.enemyShots.isNotEmpty())
    }

    @Test fun `the boss changes its attack as it is damaged`() {
        val b = Boss(level = 2, pos = Vec(50f, SkyRules.BOSS_Y), hp = 100, maxHp = 100)
        val target = Vec(50f, 120f)
        assertEquals(1, b.phase)
        assertEquals(3, SkyRules.bossVolley(b, b.pos, target, 36f).size)
        val two = b.copy(hp = 60)
        assertEquals(2, two.phase)
        assertEquals(5, SkyRules.bossVolley(two, two.pos, target, 36f).size)
        val three = b.copy(hp = 20)
        assertEquals(3, three.phase)
        val ring = SkyRules.bossVolley(three, three.pos, target, 36f)
        assertTrue(ring.size >= 12)
        // The ring goes all the way round.
        assertTrue(ring.any { it.vel.y < 0f } && ring.any { it.vel.y > 0f })
        assertTrue(SkyRules.bossFireInterval(2, 3, SkyDifficulty.Normal) < SkyRules.bossFireInterval(2, 1, SkyDifficulty.Normal))
    }

    @Test fun `bosses get tougher every level and on harder difficulties`() {
        assertTrue(SkyRules.bossHp(2, SkyDifficulty.Normal) > SkyRules.bossHp(1, SkyDifficulty.Normal))
        assertTrue(SkyRules.bossHp(1, SkyDifficulty.Easy) < SkyRules.bossHp(1, SkyDifficulty.Normal))
        assertTrue(SkyRules.bossHp(1, SkyDifficulty.Hard) > SkyRules.bossHp(1, SkyDifficulty.Normal))
        assertTrue(SkyRules.bossPoints(3) > SkyRules.bossPoints(1))
    }

    @Test fun `shooting the boss down scores a bonus and starts the next level`() {
        val boss = Boss(level = 1, pos = Vec(50f, SkyRules.BOSS_Y), hp = 1, maxHp = 110, fireIn = 9f)
        val start = lastWaveCleared().copy(boss = boss, player = Vec(50f, 100f), shots = listOf(Shot(Vec(50f, SkyRules.BOSS_Y + 2f), Vec(0f, -130f))), enemyShots = listOf(Shot(Vec(10f, 60f), Vec(0f, 30f))), fireIn = 1f)
        val after = SkyRules.step(start, Random(1))
        assertEquals(null, after.boss)
        assertEquals(2, after.level)
        assertEquals(5, after.wave)
        assertEquals(1, after.waveInLevel)
        assertEquals(1, after.bossKills)
        assertEquals(SkyRules.bossPoints(1), after.score - start.score)
        assertEquals(SkyBanner.Level, after.bannerKind)
        assertTrue(after.enemyShots.isEmpty())
        assertEquals(setOf(PowerKind.Weapon, PowerKind.Repair, PowerKind.Wingmen), after.powerUps.map { it.kind }.toSet())
        assertTrue(after.popups.any { it.points == SkyRules.bossPoints(1) })
        assertEquals(SkyRules.waveEnemies(5), after.toSpawn)
        assertEquals("2-1", levelLabel(after))
        assertEquals(listOf(com.akagames.app.sound.Sfx.BossDown, com.akagames.app.sound.Sfx.LevelUp), skySounds(start, after))
    }

    @Test fun `hits on the boss count until it falls and ramming it costs a life`() {
        val boss = Boss(level = 1, pos = Vec(50f, SkyRules.BOSS_Y), hp = 50, maxHp = 50, fireIn = 9f)
        val shots = List(3) { Shot(Vec(45f + it * 5f, SkyRules.BOSS_Y), Vec(0f, -130f)) }
        val hit = SkyRules.step(lastWaveCleared().copy(boss = boss, shots = shots, fireIn = 1f), Random(1))
        assertEquals(47, hit.boss!!.hp)
        assertTrue(hit.boss!!.flash > 0f)
        assertEquals(1, hit.level)
        val rammed = SkyRules.step(lastWaveCleared().copy(boss = boss, player = Vec(50f, SkyRules.BOSS_Y + 4f)), Random(1))
        assertEquals(SkyRules.MAX_LIVES - 1, rammed.lives)
    }

    @Test fun `an auto-pilot can beat the first boss on easy`() {
        var s = SkyRules.start(SkyRules.newGame(SkyDifficulty.Easy))
        val random = Random(3)
        // Stay shielded and keep the strongest gun, and track whatever is nearest above.
        s = stepFor(s, 240f, random) { st ->
            if (st.level > 1) return@stepFor st
            val targetX = st.boss?.pos?.x ?: st.enemies.minByOrNull { kotlin.math.abs(it.pos.x - st.player.x) }?.pos?.x ?: 50f
            SkyRules.moveBy(st.copy(shielded = 5f, weapon = SkyRules.MAX_WEAPON, lives = SkyRules.MAX_LIVES), (targetX - st.player.x).coerceIn(-1.5f, 1.5f), 0f)
        }
        assertTrue("level ${s.level} wave ${s.wave}", s.level >= 2)
        assertEquals(s.level - 1, s.bossKills)
    }

    @Test fun `every level has scenery and a boss name, and they come round again`() {
        assertEquals(SkyScene.Valley, SkyScene.forLevel(1))
        assertEquals(SkyScene.Desert, SkyScene.forLevel(2))
        assertEquals(SkyScene.Valley, SkyScene.forLevel(SkyScene.entries.size + 1))
        assertEquals(SkyScene.entries.size, (1..SkyScene.entries.size).map { bossName(it) }.toSet().size)
    }

    @Test fun `the boss warning sounds an alarm`() {
        val before = lastWaveCleared()
        val after = SkyRules.step(before, Random(1))
        assertTrue(com.akagames.app.sound.Sfx.BossAlarm in skySounds(before, after))
    }

    @Test fun `the game goes from easy on level 1 to hard by level 8`() {
        val firstWaves = (1..8).map { (it - 1) * SkyRules.WAVES_PER_LEVEL + 1 }
        // Every level's waves are bigger, faster and come quicker than the last, and so on through level 8.
        firstWaves.zipWithNext().forEach { (a, b) ->
            assertTrue(SkyRules.speedFactor(b) > SkyRules.speedFactor(a))
            assertTrue(SkyRules.spawnInterval(b) < SkyRules.spawnInterval(a))
            assertTrue(SkyRules.waveEnemies(b).size >= SkyRules.waveEnemies(a).size)
            assertTrue(SkyRules.levelOf(b) == SkyRules.levelOf(a) + 1)
        }
        assertTrue(SkyRules.speedFactor(1) < 1f)
        assertEquals(6, SkyRules.waveEnemies(1).size)
        // Tougher kinds take a bigger share later on.
        fun share(wave: Int, kind: EnemyKind) = SkyRules.waveEnemies(wave).count { it == kind }.toFloat() / SkyRules.waveEnemies(wave).size
        assertTrue(share(17, EnemyKind.Fighter) > share(5, EnemyKind.Fighter))
        assertTrue(share(17, EnemyKind.Bomber) > share(5, EnemyKind.Bomber))
        // Bullets speed up, and bosses fire faster and have more health every level.
        (1..7).forEach { l ->
            assertTrue(SkyRules.shotSpeedFactor(l + 1) > SkyRules.shotSpeedFactor(l))
            assertTrue(SkyRules.bossFireInterval(l + 1, 1, SkyDifficulty.Normal) < SkyRules.bossFireInterval(l, 1, SkyDifficulty.Normal))
            assertTrue(SkyRules.bossHp(l + 1, SkyDifficulty.Normal) > SkyRules.bossHp(l, SkyDifficulty.Normal))
        }
    }

    @Test fun `scouts only shoot from level 5 and bombers steer at you from level 7`() {
        fun scoutShots(level: Int): Int {
            val wave = (level - 1) * SkyRules.WAVES_PER_LEVEL + 1
            var s = SkyRules.start(SkyRules.newGame()).copy(level = level, wave = wave, toSpawn = listOf(EnemyKind.Scout), spawnIn = 0f, banner = 0f, shielded = 99f, player = Vec(50f, 130f))
            var shots = 0
            repeat(120) {
                val before = s.enemyShots.size
                s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 1f), Random(2))
                if (s.enemyShots.size > before) shots++
            }
            return shots
        }
        assertEquals(0, scoutShots(4))
        assertEquals(1, scoutShots(5))
        fun bomberDrift(level: Int): Float {
            val bomber = Enemy(1, EnemyKind.Bomber, Vec(20f, 20f), 9, 20f, fireIn = 99f)
            var s = SkyRules.start(SkyRules.newGame()).copy(level = level, wave = (level - 1) * 4 + 1, toSpawn = listOf(EnemyKind.Scout), spawnIn = 99f, enemies = listOf(bomber), shielded = 99f, player = Vec(80f, 120f), banner = 0f)
            repeat(60) { s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 1f), Random(2)) }
            return s.enemies.first().pos.x - 20f
        }
        assertEquals(0f, bomberDrift(6), 0.001f)
        assertTrue(bomberDrift(7) > 5f)
    }

    private fun quiet(level: Int = 1) = SkyRules.start(SkyRules.newGame()).copy(
        level = level, wave = (level - 1) * SkyRules.WAVES_PER_LEVEL + 1, toSpawn = listOf(EnemyKind.Scout), spawnIn = 999f, banner = 0f, shielded = 0f,
    )

    @Test fun `the M power-up gives homing missiles that seek out and hit enemies`() {
        var s = quiet().copy(powerUps = listOf(PowerUp(Vec(50f, 120f), PowerKind.Missile)), player = Vec(50f, 122f))
        s = SkyRules.step(s, Random(1))
        assertEquals(1, s.missileLevel)
        // A bomber off to one side: the missile turns to it. Shots are cleared so only missiles hit.
        val bomber = Enemy(7, EnemyKind.Bomber, Vec(15f, 40f), EnemyKind.Bomber.hp, 15f, fireIn = 99f)
        s = s.copy(enemies = listOf(bomber), missileIn = 0f)
        var hit = false
        repeat(150) {
            s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 1f), Random(1))
            val e = s.enemies.firstOrNull()
            if (e == null || e.hp < EnemyKind.Bomber.hp) hit = true
        }
        assertTrue(hit)
        assertTrue(s.missileLaunches >= 1)
        // Pairs from level 2, and the level is capped.
        assertEquals(1, SkyRules.missileVolley(Vec(50f, 100f), 1, 0).size)
        assertEquals(2, SkyRules.missileVolley(Vec(50f, 100f), 2, 0).size)
        var full = quiet().copy(missileLevel = SkyRules.MAX_MISSILE, powerUps = listOf(PowerUp(Vec(50f, 120f), PowerKind.Missile)), player = Vec(50f, 122f))
        full = SkyRules.step(full, Random(1))
        assertEquals(SkyRules.MAX_MISSILE, full.missileLevel)
    }

    @Test fun `enemy missiles chase the plane, cost a life, and can be shot down`() {
        val m = Missile(Vec(20f, 30f), Vec(0f, 18f))
        var s = quiet().copy(enemyMissiles = listOf(m), player = Vec(70f, 110f), fireIn = 99f)
        var lives = s.lives
        repeat(400) { if (s.lives == lives) s = SkyRules.step(s, Random(1)) }
        assertEquals(lives - 1, s.lives)
        assertTrue(s.enemyMissiles.isEmpty())
        // A shot meets a missile.
        val shotDown = SkyRules.step(quiet().copy(enemyMissiles = listOf(Missile(Vec(50f, 60f), Vec(0f, 0.1f))), shots = listOf(Shot(Vec(50f, 61f), Vec(0f, -130f))), fireIn = 1f), Random(1))
        assertTrue(shotDown.enemyMissiles.isEmpty())
        assertEquals(5, shotDown.score)
        lives = 0
    }

    @Test fun `bombers launch missiles from level 3 and bosses add them once damaged`() {
        fun launches(level: Int): Int {
            var s = quiet(level).copy(enemies = List(4) { Enemy(it, EnemyKind.Bomber, Vec(20f + it * 20f, 20f), 9, 20f + it * 20f, fireIn = 0.1f) }, shielded = 999f)
            repeat(240) { s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 1f, enemies = s.enemies.map { it.copy(pos = Vec(it.pos.x, 20f)) }), Random(it)) }
            return s.enemyMissileLaunches
        }
        assertEquals(0, launches(2))
        assertTrue(launches(3) > 0)
        val hurt = Boss(level = 2, pos = Vec(50f, SkyRules.BOSS_Y), hp = 50, maxHp = 100, age = 1f, fireIn = 0f, volleys = 2)
        val after = SkyRules.step(lastWaveCleared(2).copy(boss = hurt, fireIn = 1f, shielded = 9f), Random(1))
        assertEquals(2, after.enemyMissileLaunches)
    }

    @Test fun `kills show the points they scored`() {
        val scout = Enemy(1, EnemyKind.Scout, Vec(50f, 50f), 1, 50f, fireIn = 99f)
        val s = SkyRules.step(quiet().copy(enemies = listOf(scout), shots = listOf(Shot(Vec(50f, 51f), Vec(0f, -130f))), fireIn = 1f), Random(1))
        assertEquals(listOf(EnemyKind.Scout.points), s.popups.map { it.points })
        // Popups fade away.
        var later = s
        repeat(70) { later = SkyRules.step(later.copy(shots = emptyList(), fireIn = 1f), Random(1)) }
        assertTrue(later.popups.isEmpty())
    }

    @Test fun `each scene has a fitting boss`() {
        assertEquals(BossType.Bomber, BossType.forLevel(1))
        assertEquals(BossType.Fortress, BossType.forLevel(2))
        assertEquals(BossType.Battleship, BossType.forLevel(3))
        assertEquals(BossType.Gunship, BossType.forLevel(4))
        // A battleship is long: a shot well below the middle still hits.
        val ship = Boss(level = 3, pos = Vec(50f, SkyRules.BOSS_Y), hp = 10, maxHp = 10, age = 0f, fireIn = 9f)
        val s = SkyRules.step(lastWaveCleared(3).copy(boss = ship, shots = listOf(Shot(Vec(ship.pos.x, 48f), Vec(0f, -1f))), fireIn = 1f, shielded = 9f), Random(1))
        assertEquals(9, s.boss!!.hp)
    }

    @Test fun `planes can't be shot before they are on screen`() {
        val scout = Enemy(1, EnemyKind.Scout, Vec(50f, 0f), 1, 50f, fireIn = 99f)
        val s = SkyRules.step(quiet().copy(enemies = listOf(scout), shots = listOf(Shot(Vec(50f, 0.5f), Vec(0f, -1f))), fireIn = 1f), Random(1))
        assertEquals(1, s.enemies.single().hp)
        assertEquals(0, s.kills)
        // Once on the field it can be.
        val later = SkyRules.step(quiet().copy(enemies = listOf(scout.copy(pos = Vec(50f, 20f))), shots = listOf(Shot(Vec(50f, 20.5f), Vec(0f, -1f))), fireIn = 1f), Random(1))
        assertEquals(1, later.kills)
    }

    @Test fun `enemies get tougher every level and on hard`() {
        for (kind in EnemyKind.entries) {
            assertTrue(SkyRules.enemyHp(kind, 1, SkyDifficulty.Normal) >= kind.hp)
            assertTrue(SkyRules.enemyHp(kind, 4, SkyDifficulty.Easy) < SkyRules.enemyHp(kind, 4, SkyDifficulty.Normal))
            (1..7).forEach { l -> assertTrue(SkyRules.enemyHp(kind, l + 1, SkyDifficulty.Normal) >= SkyRules.enemyHp(kind, l, SkyDifficulty.Normal)) }
            assertTrue(SkyRules.enemyHp(kind, 8, SkyDifficulty.Normal) >= kind.hp * 3)
            assertTrue(SkyRules.enemyHp(kind, 4, SkyDifficulty.Hard) > SkyRules.enemyHp(kind, 4, SkyDifficulty.Normal))
        }
        // Harder settings send planes in faster, fire more and leave a shorter shield.
        val (e, n, h) = Triple(SkyDifficulty.Easy, SkyDifficulty.Normal, SkyDifficulty.Hard)
        assertTrue(e.spawnFactor > n.spawnFactor && n.spawnFactor > h.spawnFactor)
        assertTrue(e.fireFactor > n.fireFactor && n.fireFactor > h.fireFactor)
        assertTrue(e.shieldSeconds > n.shieldSeconds && n.shieldSeconds > h.shieldSeconds)
        assertTrue(e.bossHpFactor < n.bossHpFactor && n.bossHpFactor < h.bossHpFactor)
        // New planes arrive with their level's health.
        val s = SkyRules.step(quiet(5).copy(toSpawn = listOf(EnemyKind.Fighter), spawnIn = 0f), Random(1))
        assertEquals(SkyRules.enemyHp(EnemyKind.Fighter, 5, SkyDifficulty.Normal), s.enemies.single().maxHp)
        assertEquals(s.enemies.single().maxHp, s.enemies.single().hp)
    }

    @Test fun `there are no wingmen until the blue token brings them`() {
        val start = SkyRules.start(SkyRules.newGame())
        assertTrue(!start.wingmenFlying)
        var s = quiet().copy(powerUps = listOf(PowerUp(Vec(50f, 120f), PowerKind.Wingmen)), player = Vec(50f, 122f), fireIn = 99f)
        s = SkyRules.step(s, Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH, s.wingmen)
        assertEquals(0f, s.wingBoost)
        // They fly in from below, then fire from beside the plane.
        assertTrue(s.wingArrive > 0f)
        repeat(((SkyRules.WINGMEN_FLY_IN + 0.1f) / SkyRules.STEP).toInt()) { s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 99f), Random(1)) }
        s = SkyRules.step(s.copy(shots = emptyList(), fireIn = 99f, wingIn = 0f), Random(1))
        assertEquals(setOf(50f - SkyRules.WINGMAN_DX, 50f + SkyRules.WINGMAN_DX), s.shots.map { it.pos.x }.toSet())
        // Near the edge they stay on the field.
        assertTrue(SkyRules.wingmenAt(Vec(6f, 100f)).all { it.x >= 5f })
    }

    private fun withWingmen() = quiet().copy(player = Vec(50f, 122f), fireIn = 99f, wingmen = SkyRules.WINGMEN_STRENGTH)

    @Test fun `bullets wear the wingmen down until they're shot down`() {
        var s = withWingmen()
        val w = SkyRules.wingmenAt(s.player)
        // A bullet on a wingman takes one point; it costs you no life.
        s = SkyRules.step(s.copy(enemyShots = listOf(Shot(w[0], Vec(0f, 0f)))), Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH - 1, s.wingmen)
        assertEquals(SkyRules.MAX_LIVES, s.lives)
        // Right after a hit they're safe for a moment: a second bullet does nothing.
        assertTrue(s.wingGrace > 0f)
        s = SkyRules.step(s.copy(enemyShots = listOf(Shot(w[1], Vec(0f, 0f)))), Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH - 1, s.wingmen)
        // A bullet on your plane takes two.
        s = SkyRules.step(s.copy(wingGrace = 0f, enemyShots = listOf(Shot(s.player, Vec(0f, 0f)))), Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH - 3, s.wingmen)
        // Enough bullets shoot them down, with an explosion at each.
        s = s.copy(shielded = 0f)
        var bullets = 0
        while (s.wingmen > 0) { s = SkyRules.step(s.copy(wingGrace = 0f, enemyShots = listOf(Shot(w[1], Vec(0f, 0f)))), Random(1)); bullets++ }
        assertEquals(SkyRules.WINGMEN_STRENGTH - 3, bullets)
        assertTrue(!s.wingmenFlying)
        assertTrue(s.explosions.count { e -> w.any { it == e.pos } } >= 2)
        // Without wingmen nothing fires beside the plane.
        val after = SkyRules.step(s.copy(shots = emptyList(), wingIn = 0f), Random(1))
        assertTrue(after.shots.isEmpty())
    }

    @Test fun `a missile wears the wingmen down and crashing into a bomber shoots them down`() {
        val missile = SkyRules.step(withWingmen().copy(enemyMissiles = listOf(Missile(Vec(50f, 122f), Vec(0f, 10f)))), Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH - SkyRules.WINGMEN_MISSILE_DAMAGE, missile.wingmen)
        val bomber = Enemy(1, EnemyKind.Bomber, Vec(50f, 120f), 9, 50f, fireIn = 9f)
        val crash = SkyRules.step(withWingmen().copy(enemies = listOf(bomber)), Random(1))
        assertEquals(0, crash.wingmen)
        // Crashing into a small plane only wears them down.
        val scout = Enemy(1, EnemyKind.Scout, Vec(50f, 121f), 1, 50f, fireIn = 9f)
        assertEquals(SkyRules.WINGMEN_STRENGTH - 2, SkyRules.step(withWingmen().copy(enemies = listOf(scout)), Random(1)).wingmen)
    }

    @Test fun `another blue token repairs the wingmen and doubles their guns`() {
        val token = listOf(PowerUp(Vec(50f, 120f), PowerKind.Wingmen))
        var s = SkyRules.step(withWingmen().copy(wingmen = 2, powerUps = token), Random(1))
        assertEquals(SkyRules.WINGMEN_STRENGTH, s.wingmen)
        assertTrue(s.wingBoost > SkyRules.WINGMEN_SECONDS - 1f)
        assertEquals(4, SkyRules.wingmenVolley(s.player, boosted = true).size)
        assertEquals(2, SkyRules.wingmenVolley(s.player, boosted = false).size)
        assertEquals(4, SkyRules.step(s.copy(shots = emptyList(), wingIn = 0f), Random(1)).shots.size)
        // The boost runs out.
        repeat(((SkyRules.WINGMEN_SECONDS + 0.5f) / SkyRules.STEP).toInt()) { s = SkyRules.step(s.copy(shots = emptyList(), shielded = 9f), Random(1)) }
        assertEquals(0f, s.wingBoost)
        assertTrue(s.wingmenFlying)
    }

    // ---------------------------------------------------------------- the ground and the bomb

    private fun unit(kind: GroundKind, x: Float, y: Float, hp: Int = kind.hp) =
        GroundUnit(id = 999, kind = kind, pos = Vec(x, y), hp = hp, maxHp = hp, heading = kotlin.math.PI.toFloat(), aim = 0f, fireIn = 0f)

    @Test fun `vehicles come over the horizon during the waves and slide down with the ground`() {
        val s = play(running(), 20f, Random(5))
        assertTrue("vehicles ${s.ground.size}", s.ground.isNotEmpty() || s.groundKills > 0)
        // Everything on the ground stands on land (or floats on the sea).
        val start = running().copy(ground = listOf(unit(GroundKind.Flak, 50f, 40f)), groundIn = 99f)
        val later = SkyRules.step(start, Random(1))
        assertEquals(40f + SkyTerrain.SPEED * SkyRules.STEP, later.ground.single().pos.y, 1e-3f)
    }

    @Test fun `only tanks on the first level, then flak guns, then missile launchers`() {
        fun kinds(level: Int): Set<GroundKind> {
            val r = Random(level)
            val s = running().copy(level = level, wave = (level - 1) * SkyRules.WAVES_PER_LEVEL + 1)
            return (0 until 300).mapNotNull { SkyRules.spawnGround(s.copy(time = it * 3f), r, it) }.map { it.kind }.toSet()
        }
        val one = kinds(1)
        assertTrue(one.isNotEmpty() && one.all { it == GroundKind.Tank || it == GroundKind.Boat })
        assertTrue(GroundKind.Flak in kinds(2))
        val three = kinds(3) + kinds(11)
        assertTrue(GroundKind.Sam in three)
        // The harbour has the sea, and boats on it.
        assertTrue(GroundKind.Boat in kinds(3))
        // Nothing stands in space.
        assertTrue(kinds(8).isEmpty())
    }

    @Test fun `a tank turns its gun to you and fires a heavy shell`() {
        var s = running().copy(ground = listOf(unit(GroundKind.Tank, 20f, 30f).copy(aim = 0f, fireIn = 0.5f)), groundIn = 99f, spawnIn = 99f)
        val shellsBefore = s.shellsFired
        repeat(120) { s = SkyRules.step(s, Random(1)) }
        assertTrue(s.shellsFired > shellsBefore)
        assertTrue(s.enemyShots.any { it.heavy })
        val tank = s.ground.single()
        // Its gun points at the player, below it.
        assertEquals(SkyRules.angleTo(tank.pos, s.player), tank.aim, 0.25f)
    }

    @Test fun `a flak shell bursts into a ring of fragments that fade`() {
        val s = running().copy(flak = listOf(FlakShell(Vec(50f, 60f), Vec(0f, 40f), fuse = 0.01f)), groundIn = 99f, spawnIn = 99f)
        val burst = SkyRules.step(s, Random(1))
        assertEquals(s.flakBursts + 1, burst.flakBursts)
        assertEquals(8, burst.enemyShots.size)
        assertTrue(burst.flak.isEmpty())
        val gone = play(burst, 1f, Random(1))
        assertTrue(gone.enemyShots.none { it.life < 1f })
    }

    @Test fun `shots destroy vehicles, which leave wrecks and score`() {
        val s = running().copy(ground = listOf(unit(GroundKind.Tank, 50f, 60f, hp = 1)), shots = listOf(Shot(Vec(50f, 61f), Vec(0f, -1f))), groundIn = 99f, spawnIn = 99f)
        val after = SkyRules.step(s, Random(1))
        val wreck = after.ground.single()
        assertTrue(!wreck.alive)
        assertEquals(s.score + GroundKind.Tank.points, after.score)
        assertEquals(s.groundKills + 1, after.groundKills)
        // A wreck no longer fires or takes hits.
        val later = SkyRules.step(after.copy(shots = listOf(Shot(wreck.pos, Vec(0f, -1f)))), Random(1))
        assertEquals(after.score, later.score)
    }

    @Test fun `the bomb clears the sky, wrecks the ground and dents the boss`() {
        val hp = SkyRules.bossHp(1, SkyDifficulty.Normal)
        val s = running().copy(
            enemies = listOf(Enemy(1, EnemyKind.Bomber, Vec(50f, 40f), 20, baseX = 50f, fireIn = 9f)),
            ground = listOf(unit(GroundKind.Sam, 30f, 80f)),
            enemyShots = listOf(Shot(Vec(40f, 90f), Vec(0f, 30f))),
            enemyMissiles = listOf(Missile(Vec(60f, 90f), Vec(0f, 30f))),
            flak = listOf(FlakShell(Vec(20f, 70f), Vec(0f, -40f), 1f)),
            boss = Boss(1, Vec(50f, SkyRules.BOSS_Y), hp, hp),
        )
        assertEquals(SkyRules.START_BOMBS, s.bombs)
        val b = SkyRules.bomb(s)
        assertEquals(SkyRules.START_BOMBS - 1, b.bombs)
        assertEquals(s.bombsUsed + 1, b.bombsUsed)
        assertTrue(b.enemies.isEmpty() && b.enemyShots.isEmpty() && b.enemyMissiles.isEmpty() && b.flak.isEmpty())
        assertTrue(b.ground.none { it.alive })
        assertEquals(hp - hp / 10, b.boss!!.hp)
        assertTrue(b.shielded > 0f)
        assertEquals(s.score + EnemyKind.Bomber.points + GroundKind.Sam.points, b.score)
        // Not again straight away, and not with none left.
        assertEquals(b, SkyRules.bomb(b))
        val ready = b.copy(bombAge = SkyRules.BOMB_COOLDOWN)
        assertEquals(b.bombs - 1, SkyRules.bomb(ready).bombs)
        val none = ready.copy(bombs = 0)
        assertEquals(none, SkyRules.bomb(none))
    }

    @Test fun `bomb tokens add a bomb, up to five`() {
        val s = running()
        val p = s.player
        val one = SkyRules.step(s.copy(powerUps = listOf(PowerUp(p, PowerKind.Bomb))), Random(1))
        assertEquals(s.bombs + 1, one.bombs)
        val full = SkyRules.step(s.copy(bombs = SkyRules.MAX_BOMBS, powerUps = listOf(PowerUp(p, PowerKind.Bomb))), Random(1))
        assertEquals(SkyRules.MAX_BOMBS, full.bombs)
    }

    @Test fun `the plane banks as it moves sideways and levels out`() {
        val s = running()
        val right = SkyRules.moveBy(s, 6f, 0f)
        assertTrue(right.bank > 0.3f)
        assertTrue(SkyRules.moveBy(s, -6f, 0f).bank < -0.3f)
        val level = play(right, 1.5f, Random(1))
        assertEquals(0f, level.bank, 0.01f)
    }

    @Test fun `every round flies over its own ground`() {
        assertTrue(SkyRules.newGame(seed = 1).terrainSeed != SkyRules.newGame(seed = 2).terrainSeed)
        // The ground is the same wherever it is asked for.
        for (scene in SkyScene.entries) {
            assertEquals(SkyTerrain.landAt(scene, 7, 30f, 500f), SkyTerrain.landAt(scene, 7, 30f, 500f))
        }
        assertTrue(!SkyTerrain.landAt(SkyScene.Valley, 3, SkyTerrain.riverX(3, 120f), 120f))
    }
}
