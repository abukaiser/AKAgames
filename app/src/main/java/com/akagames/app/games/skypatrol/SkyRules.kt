package com.akagames.app.games.skypatrol

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** A point or velocity in field units. The field is [SkyRules.WIDTH] wide and [SkyRules.HEIGHT] tall; y grows downwards. */
data class Vec(val x: Float, val y: Float)

enum class EnemyKind(val hp: Int, val speed: Float, val radius: Float, val points: Int) {
    /** Fast and fragile; flies straight. */
    Scout(hp = 1, speed = 34f, radius = 4.5f, points = 10),
    /** Weaves from side to side and fires at the player. */
    Fighter(hp = 3, speed = 20f, radius = 5.5f, points = 25),
    /** Slow and tough; fires three-way spreads. */
    Bomber(hp = 9, speed = 11f, radius = 8.5f, points = 60),
}

data class Enemy(
    val id: Int,
    val kind: EnemyKind,
    val pos: Vec,
    val hp: Int,
    /** Where a weaving fighter's path is centred. */
    val baseX: Float,
    val age: Float = 0f,
    /** Seconds until it fires next. */
    val fireIn: Float,
)

data class Shot(val pos: Vec, val vel: Vec)

enum class PowerKind { Weapon, Repair }

data class PowerUp(val pos: Vec, val kind: PowerKind)

data class Explosion(val pos: Vec, val size: Float, val age: Float = 0f)

enum class SkyStatus { Ready, Running, Paused, Over }

/**
 * How hard a round is. Enemies fire more or less often, their shots and planes are slower or faster,
 * and the shield after a hit lasts longer on Easy. Each level keeps its own best score.
 */
enum class SkyDifficulty(val label: String, val fireFactor: Float, val shotFactor: Float, val speedFactor: Float, val shieldSeconds: Float) {
    Easy("Easy", fireFactor = 1.7f, shotFactor = 0.8f, speedFactor = 0.85f, shieldSeconds = 3f),
    Normal("Normal", fireFactor = 1f, shotFactor = 1f, speedFactor = 1f, shieldSeconds = 2.2f),
    Hard("Hard", fireFactor = 0.7f, shotFactor = 1.2f, speedFactor = 1.15f, shieldSeconds = 1.6f),
}

data class SkyState(
    val status: SkyStatus = SkyStatus.Ready,
    val difficulty: SkyDifficulty = SkyDifficulty.Normal,
    /** The field's height in units; taller than [SkyRules.HEIGHT] when playing full screen on a tall phone. */
    val height: Float = SkyRules.HEIGHT,
    val player: Vec = Vec(SkyRules.WIDTH / 2, height - 18f),
    val lives: Int = SkyRules.MAX_LIVES,
    /** 1..[SkyRules.MAX_WEAPON]; more and wider shots. Losing a life drops one level. */
    val weapon: Int = 1,
    /** Seconds of safety left after being hit. */
    val shielded: Float = 0f,
    val fireIn: Float = 0f,
    val shots: List<Shot> = emptyList(),
    val enemies: List<Enemy> = emptyList(),
    val enemyShots: List<Shot> = emptyList(),
    val powerUps: List<PowerUp> = emptyList(),
    val explosions: List<Explosion> = emptyList(),
    val score: Int = 0,
    val wave: Int = 1,
    /** Enemies of the current wave still to appear. */
    val toSpawn: List<EnemyKind> = SkyRules.waveEnemies(1),
    val spawnIn: Float = SkyRules.WAVE_GAP,
    /** Seconds the "Wave n" banner stays up. */
    val banner: Float = SkyRules.WAVE_GAP,
    val time: Float = 0f,
    val nextId: Int = 0,
    // Running totals of events, so the screen can play a sound when one goes up.
    val volleys: Int = 0,
    val hits: Int = 0,
    val kills: Int = 0,
    val pickups: Int = 0,
    val playerHits: Int = 0,
) {
    val isOver: Boolean get() = status == SkyStatus.Over
}

/**
 * Sky Patrol, a vertical air shooter. Everything is pure Kotlin and advanced in fixed steps by
 * [step], so rounds are reproducible with a seeded [Random].
 */
object SkyRules {
    const val WIDTH = 100f
    const val HEIGHT = 140f
    /** The tallest field a full-screen round may use. */
    const val MAX_HEIGHT = 240f
    const val STEP = 1f / 60f
    const val MAX_LIVES = 3
    const val MAX_WEAPON = 4
    const val WAVE_GAP = 1.6f
    const val PLAYER_RADIUS = 3.6f
    const val SHIELD_SECONDS = 2.2f
    private const val SHOT_SPEED = 130f
    private const val FIRE_INTERVAL = 0.17f
    private const val ENEMY_SHOT_SPEED = 36f
    private const val POWER_SPEED = 18f
    private const val POWER_RADIUS = 4f
    private const val EXPLOSION_SECONDS = 0.5f

    fun newGame(difficulty: SkyDifficulty = SkyDifficulty.Normal, height: Float = HEIGHT): SkyState {
        val h = height.coerceIn(HEIGHT, MAX_HEIGHT)
        return SkyState(difficulty = difficulty, height = h, player = Vec(WIDTH / 2, h - 18f))
    }

    /** The enemies of [wave], in spawn order: more of them, and tougher kinds, as waves go on. */
    fun waveEnemies(wave: Int): List<EnemyKind> {
        val count = 6 + wave * 2
        return List(count) { i ->
            when {
                wave >= 3 && i % 7 == 6 -> EnemyKind.Bomber
                wave >= 2 && i % 3 == 2 -> EnemyKind.Fighter
                else -> EnemyKind.Scout
            }
        }
    }

    /** Seconds between spawns in [wave]. */
    fun spawnInterval(wave: Int) = (1.1f - wave * 0.07f).coerceAtLeast(0.45f)

    /** Enemy speeds rise by 6% per wave, up to 1.6×. */
    fun speedFactor(wave: Int) = (1f + (wave - 1) * 0.06f).coerceAtMost(1.6f)

    fun start(state: SkyState) = if (state.status == SkyStatus.Ready || state.status == SkyStatus.Paused) state.copy(status = SkyStatus.Running) else state
    fun pause(state: SkyState) = if (state.status == SkyStatus.Running) state.copy(status = SkyStatus.Paused) else state

    /** Moves the plane by a drag of ([dx], [dy]) field units, keeping it in the lower part of the field. */
    fun moveBy(state: SkyState, dx: Float, dy: Float): SkyState {
        if (state.status != SkyStatus.Running) return state
        val p = state.player
        return state.copy(
            player = Vec(
                (p.x + dx).coerceIn(6f, WIDTH - 6f),
                (p.y + dy).coerceIn(state.height * 0.35f, state.height - 8f),
            ),
        )
    }

    /** The plane's shots for one volley at [weapon] level. */
    fun volley(player: Vec, weapon: Int): List<Shot> {
        val y = player.y - 6f
        fun up(x: Float, angleDeg: Float = 0f): Shot {
            val a = angleDeg * PI.toFloat() / 180f
            return Shot(Vec(player.x + x, y), Vec(SHOT_SPEED * sin(a), -SHOT_SPEED * cos(a)))
        }
        return when (weapon.coerceIn(1, MAX_WEAPON)) {
            1 -> listOf(up(0f))
            2 -> listOf(up(-2.2f), up(2.2f))
            3 -> listOf(up(0f), up(-3f, -9f), up(3f, 9f))
            else -> listOf(up(-2.2f), up(2.2f), up(-3.5f, -12f), up(3.5f, 12f))
        }
    }

    private fun Vec.plus(v: Vec, dt: Float) = Vec(x + v.x * dt, y + v.y * dt)
    private fun dist(a: Vec, b: Vec) = hypot(a.x - b.x, a.y - b.y)
    private fun onField(p: Vec, height: Float, margin: Float = 12f) = p.x in -margin..WIDTH + margin && p.y in -margin * 2..height + margin

    private fun firstFireDelay(kind: EnemyKind, difficulty: SkyDifficulty, random: Random) = when (kind) {
        EnemyKind.Scout -> Float.MAX_VALUE
        EnemyKind.Fighter -> (0.8f + random.nextFloat() * 0.8f) * difficulty.fireFactor
        EnemyKind.Bomber -> (1.0f + random.nextFloat() * 0.6f) * difficulty.fireFactor
    }

    private fun fireInterval(kind: EnemyKind, wave: Int, difficulty: SkyDifficulty, random: Random): Float {
        val base = if (kind == EnemyKind.Bomber) 2.4f else 2.1f
        return ((base - wave * 0.07f).coerceAtLeast(1.0f) + random.nextFloat() * 0.5f) * difficulty.fireFactor
    }

    /** Advances a running round by [dt] seconds. Other states are returned unchanged. */
    fun step(state: SkyState, random: Random, dt: Float = STEP): SkyState {
        if (state.status != SkyStatus.Running) return state
        var s = state.copy(time = state.time + dt, shielded = (state.shielded - dt).coerceAtLeast(0f), banner = (state.banner - dt).coerceAtLeast(0f))
        val speed = speedFactor(s.wave) * s.difficulty.speedFactor
        val enemyShotSpeed = ENEMY_SHOT_SPEED * s.difficulty.shotFactor
        val h = s.height
        var volleys = s.volleys

        // The plane fires by itself.
        var fireIn = s.fireIn - dt
        var shots = s.shots.map { Shot(it.pos.plus(it.vel, dt), it.vel) }.filter { onField(it.pos, h, 4f) }
        if (fireIn <= 0f) {
            shots = shots + volley(s.player, s.weapon)
            fireIn += FIRE_INTERVAL
            volleys++
        }

        // Spawning.
        var toSpawn = s.toSpawn
        var spawnIn = s.spawnIn - dt
        var nextId = s.nextId
        var enemies = s.enemies
        if (toSpawn.isNotEmpty() && spawnIn <= 0f) {
            val kind = toSpawn.first()
            toSpawn = toSpawn.drop(1)
            val x = 10f + random.nextFloat() * (WIDTH - 20f)
            enemies = enemies + Enemy(nextId++, kind, Vec(x, -10f), kind.hp, baseX = x.coerceIn(22f, WIDTH - 22f), fireIn = firstFireDelay(kind, s.difficulty, random))
            spawnIn += spawnInterval(s.wave)
        }

        // Enemies move and fire.
        val enemyShots = s.enemyShots.map { Shot(it.pos.plus(it.vel, dt), it.vel) }.filter { onField(it.pos, h, 4f) }.toMutableList()
        enemies = enemies.map { e ->
            val age = e.age + dt
            val y = e.pos.y + e.kind.speed * speed * dt
            val x = when (e.kind) {
                EnemyKind.Fighter -> e.baseX + sin(age * 1.8f) * 16f
                else -> e.pos.x
            }
            var fire = e.fireIn - dt
            if (fire <= 0f && y in 0f..h * 0.7f) {
                val toPlayer = Vec(s.player.x - x, s.player.y - y)
                val len = hypot(toPlayer.x, toPlayer.y).coerceAtLeast(1f)
                val aim = Vec(toPlayer.x / len * enemyShotSpeed, toPlayer.y / len * enemyShotSpeed)
                if (e.kind == EnemyKind.Bomber) {
                    for (deg in listOf(-18f, 0f, 18f)) {
                        val a = deg * PI.toFloat() / 180f
                        enemyShots += Shot(Vec(x, y + 6f), Vec(sin(a) * enemyShotSpeed * 0.9f, cos(a) * enemyShotSpeed * 0.9f))
                    }
                } else {
                    enemyShots += Shot(Vec(x, y + 4f), aim)
                }
                fire = fireInterval(e.kind, s.wave, s.difficulty, random)
            }
            e.copy(pos = Vec(x, y), age = age, fireIn = fire)
        }.filter { it.pos.y < h + 12f }

        // Shots hit enemies.
        var score = s.score
        val explosions = s.explosions.map { it.copy(age = it.age + dt) }.filter { it.age < EXPLOSION_SECONDS }.toMutableList()
        val powerUps = s.powerUps.map { it.copy(pos = Vec(it.pos.x, it.pos.y + POWER_SPEED * dt)) }.filter { it.pos.y < h + 6f }.toMutableList()
        var hits = s.hits
        var kills = s.kills
        val liveShots = shots.toMutableList()
        enemies = enemies.mapNotNull { e ->
            var hp = e.hp
            val it = liveShots.iterator()
            while (it.hasNext() && hp > 0) {
                if (dist(it.next().pos, e.pos) <= e.kind.radius + 1.2f) {
                    it.remove()
                    hp--
                    hits++
                }
            }
            if (hp > 0) {
                e.copy(hp = hp)
            } else {
                score += e.kind.points
                kills++
                explosions += Explosion(e.pos, e.kind.radius * 1.8f)
                val roll = random.nextFloat()
                val weaponChance = if (e.kind == EnemyKind.Bomber) 0.5f else 0.07f
                when {
                    roll < weaponChance -> powerUps += PowerUp(e.pos, PowerKind.Weapon)
                    roll < weaponChance + 0.05f && s.lives < MAX_LIVES -> powerUps += PowerUp(e.pos, PowerKind.Repair)
                }
                null
            }
        }
        shots = liveShots

        // Power-ups are collected by flying into them.
        var weapon = s.weapon
        var lives = s.lives
        var pickups = s.pickups
        powerUps.removeAll { p ->
            val hit = dist(p.pos, s.player) <= POWER_RADIUS + PLAYER_RADIUS + 1f
            if (hit) when (p.kind) {
                PowerKind.Weapon -> weapon = (weapon + 1).coerceAtMost(MAX_WEAPON)
                PowerKind.Repair -> lives = (lives + 1).coerceAtMost(MAX_LIVES)
            }
            if (hit) pickups++
            hit
        }

        // The plane is hit by enemy fire or by ramming an enemy.
        var shielded = s.shielded
        var playerHits = s.playerHits
        if (shielded <= 0f) {
            val bullet = enemyShots.indexOfFirst { dist(it.pos, s.player) <= PLAYER_RADIUS + 1f }
            val rammed = enemies.firstOrNull { dist(it.pos, s.player) <= it.kind.radius + PLAYER_RADIUS - 1f }
            if (bullet >= 0 || rammed != null) {
                if (bullet >= 0) enemyShots.removeAt(bullet)
                if (rammed != null) {
                    enemies = enemies - rammed
                    explosions += Explosion(rammed.pos, rammed.kind.radius * 1.8f)
                }
                lives--
                weapon = (weapon - 1).coerceAtLeast(1)
                shielded = s.difficulty.shieldSeconds
                playerHits++
                explosions += Explosion(s.player, 7f)
            }
        }

        // Next wave once this one is spawned and cleared.
        var wave = s.wave
        var banner = s.banner
        if (toSpawn.isEmpty() && enemies.isEmpty()) {
            wave++
            toSpawn = waveEnemies(wave)
            spawnIn = WAVE_GAP
            banner = WAVE_GAP
        }

        s = s.copy(
            status = if (lives <= 0) SkyStatus.Over else s.status,
            lives = lives.coerceAtLeast(0),
            weapon = weapon,
            shielded = shielded,
            fireIn = fireIn,
            shots = shots,
            enemies = enemies,
            enemyShots = enemyShots,
            powerUps = powerUps,
            explosions = explosions,
            score = score,
            wave = wave,
            toSpawn = toSpawn,
            spawnIn = spawnIn,
            banner = banner,
            nextId = nextId,
            volleys = volleys,
            hits = hits,
            kills = kills,
            pickups = pickups,
            playerHits = playerHits,
        )
        return s
    }
}
