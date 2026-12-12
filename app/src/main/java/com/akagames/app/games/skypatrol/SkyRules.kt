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
    /** Its health when it arrived: tougher on later levels and harder difficulties. */
    val maxHp: Int = hp,
)

data class Shot(val pos: Vec, val vel: Vec)

enum class PowerKind { Weapon, Repair, Missile, Wingmen }

/** A homing missile. [trail] holds its recent positions, newest last, for the smoke. */
data class Missile(val pos: Vec, val vel: Vec, val age: Float = 0f, val trail: List<Vec> = emptyList())

/** Points floating up from where a plane went down. */
data class Popup(val pos: Vec, val points: Int, val age: Float = 0f)

/**
 * The boss's airframe, which follows the level's scenery: heavy bombers in the sky, an armoured
 * fortress over land and a battleship at sea. [halfW] and [halfH] are the box that shots must hit.
 */
enum class BossType(val halfW: Float, val halfH: Float, val swaySpeed: Float) {
    Bomber(halfW = 20f, halfH = 8f, swaySpeed = 1f),
    Fortress(halfW = 14f, halfH = 13f, swaySpeed = 0.6f),
    Battleship(halfW = 9f, halfH = 21f, swaySpeed = 0.55f),
    Gunship(halfW = 18f, halfH = 10f, swaySpeed = 0.9f),
    ;

    companion object {
        fun forLevel(level: Int): BossType = when (SkyScene.forLevel(level)) {
            SkyScene.Coast, SkyScene.Space -> Bomber
            SkyScene.Desert, SkyScene.NightCity, SkyScene.Volcano -> Fortress
            SkyScene.Sunset, SkyScene.Arctic -> Battleship
            SkyScene.Islands -> Gunship
        }
    }
}

data class PowerUp(val pos: Vec, val kind: PowerKind)

data class Explosion(val pos: Vec, val size: Float, val age: Float = 0f)

enum class SkyStatus { Ready, Running, Paused, Over }

/**
 * The big plane at the end of each level. It flies in from the top, sweeps from side to side and
 * changes its attack as it is damaged: aimed bursts, then wide spreads, then rings of bullets.
 */
data class Boss(
    val level: Int,
    val pos: Vec,
    val hp: Int,
    val maxHp: Int,
    val age: Float = 0f,
    /** Seconds until it fires next. */
    val fireIn: Float = 1.8f,
    /** Volleys fired, so the attacks can alternate. */
    val volleys: Int = 0,
    /** Seconds the hit flash still shows. */
    val flash: Float = 0f,
) {
    val type: BossType get() = BossType.forLevel(level)

    /** 1 while above two thirds health, 2 down to a third, then 3. */
    val phase: Int get() = when {
        hp * 3 > maxHp * 2 -> 1
        hp * 3 > maxHp -> 2
        else -> 3
    }
    val arrived: Boolean get() = pos.y >= SkyRules.BOSS_Y - 0.5f
}

/** What the banner over the sky announces. */
enum class SkyBanner { Wave, Boss, Level }

/**
 * How hard a round is. Enemies fire more or less often, their shots and planes are slower or faster,
 * and the shield after a hit lasts longer on Easy. Each level keeps its own best score.
 */
enum class SkyDifficulty(
    val label: String,
    val fireFactor: Float,
    val shotFactor: Float,
    val speedFactor: Float,
    val shieldSeconds: Float,
    val bossHpFactor: Float,
    /** Enemy planes' health. */
    val enemyHpFactor: Float,
    /** Time between enemies arriving; lower is busier. */
    val spawnFactor: Float,
) {
    Easy("Easy", fireFactor = 1.6f, shotFactor = 0.85f, speedFactor = 0.9f, shieldSeconds = 3f, bossHpFactor = 0.75f, enemyHpFactor = 0.75f, spawnFactor = 1.1f),
    Normal("Normal", fireFactor = 0.8f, shotFactor = 1.12f, speedFactor = 1.1f, shieldSeconds = 1.8f, bossHpFactor = 1.3f, enemyHpFactor = 1.35f, spawnFactor = 0.88f),
    Hard("Hard", fireFactor = 0.52f, shotFactor = 1.35f, speedFactor = 1.28f, shieldSeconds = 1.2f, bossHpFactor = 1.9f, enemyHpFactor = 1.9f, spawnFactor = 0.72f),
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
    /** 0..[SkyRules.MAX_MISSILE]: homing missiles from the M power-up. */
    val missileLevel: Int = 0,
    /**
     * The wingmen's strength, 0..[SkyRules.WINGMEN_STRENGTH]. The blue token brings two wingmen;
     * bullets and missiles wear them down and a crash into a big plane shoots them down at once.
     * 0 = no wingmen.
     */
    val wingmen: Int = 0,
    /** Seconds left of the wingmen flying in from below after the token brings them. */
    val wingArrive: Float = 0f,
    /** Seconds of safety left for the wingmen after they're hit. */
    val wingGrace: Float = 0f,
    /** Seconds of double guns for the wingmen, from the blue token. */
    val wingBoost: Float = 0f,
    val wingIn: Float = 0f,
    val missileIn: Float = SkyRules.MISSILE_INTERVAL,
    val missiles: List<Missile> = emptyList(),
    val enemyMissiles: List<Missile> = emptyList(),
    val popups: List<Popup> = emptyList(),
    val enemies: List<Enemy> = emptyList(),
    val enemyShots: List<Shot> = emptyList(),
    val powerUps: List<PowerUp> = emptyList(),
    val explosions: List<Explosion> = emptyList(),
    val score: Int = 0,
    /** The level: [SkyRules.WAVES_PER_LEVEL] waves and then a boss. Each level has its own scenery. */
    val level: Int = 1,
    /** Waves are counted across the whole round; see [waveInLevel]. */
    val wave: Int = 1,
    val boss: Boss? = null,
    /** Seconds of "Warning" before the boss flies in. */
    val bossWarning: Float = 0f,
    /** Enemies of the current wave still to appear. */
    val toSpawn: List<EnemyKind> = SkyRules.waveEnemies(1),
    val spawnIn: Float = SkyRules.WAVE_GAP,
    /** Seconds the "Wave n" banner stays up. */
    val banner: Float = SkyRules.WAVE_GAP,
    val bannerKind: SkyBanner = SkyBanner.Wave,
    val time: Float = 0f,
    val nextId: Int = 0,
    // Running totals of events, so the screen can play a sound when one goes up.
    val volleys: Int = 0,
    val hits: Int = 0,
    val kills: Int = 0,
    val pickups: Int = 0,
    val playerHits: Int = 0,
    val bossArrivals: Int = 0,
    val bossKills: Int = 0,
    val missileLaunches: Int = 0,
    val enemyMissileLaunches: Int = 0,
) {
    val isOver: Boolean get() = status == SkyStatus.Over
    /** True while the wingmen are with the plane. */
    val wingmenFlying: Boolean get() = wingmen > 0
    /** 1..[SkyRules.WAVES_PER_LEVEL] within the current level. */
    val waveInLevel: Int get() = (wave - 1) % SkyRules.WAVES_PER_LEVEL + 1
    /** True from the boss warning until the boss is shot down. */
    val bossFight: Boolean get() = boss != null || bossWarning > 0f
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
    const val WAVES_PER_LEVEL = 4
    /** How long the boss warning and the new level's banner stay up. */
    const val BOSS_WARNING = 2.4f
    const val LEVEL_GAP = 3f
    /** Where the boss hovers. */
    const val BOSS_Y = 27f
    private const val BOSS_ENTRY_SPEED = 16f
    const val MAX_MISSILE = 3
    const val MISSILE_INTERVAL = 1.6f
    const val MISSILE_DAMAGE = 2
    /** Enemies can't be hit until they are this far onto the field, so you see every plane you shoot. */
    const val ENTRY_Y = 6f
    /** How long the blue token doubles the wingmen's guns, and the most it can stack to. */
    const val WINGMEN_SECONDS = 20f
    const val MAX_WINGMEN_SECONDS = 40f
    /** Bullets the wingmen can take (a bullet that hits your plane counts double, a missile six). */
    const val WINGMEN_STRENGTH = 15
    const val WINGMEN_MISSILE_DAMAGE = 6
    /** After a hit the wingmen are safe this long, so one spray can't finish them. */
    const val WINGMEN_GRACE = 0.5f
    /** How long the wingmen take to fly in from below. */
    const val WINGMEN_FLY_IN = 1.2f
    /** How close a bullet must come to a wingman to hit it. */
    const val WINGMAN_RADIUS = 3.2f
    const val WINGMAN_INTERVAL = 0.3f
    /** Where the wingmen fly, beside and a little behind the plane. */
    const val WINGMAN_DX = 16f
    const val WINGMAN_DY = 6f

    /** The wingmen's positions for the plane at [player]. */
    fun wingmenAt(player: Vec): List<Vec> = listOf(-1f, 1f).map { side ->
        Vec((player.x + side * WINGMAN_DX).coerceIn(5f, WIDTH - 5f), player.y + WINGMAN_DY)
    }

    /** One volley from both wingmen: one shot each, or a pair each with double guns. */
    fun wingmenVolley(player: Vec, boosted: Boolean): List<Shot> = wingmenAt(player).flatMap { w ->
        if (boosted) listOf(-1f, 1f).map { side -> Shot(Vec(w.x + side * 1.4f, w.y - 4f), Vec(side * 6f, -SHOT_SPEED)) }
        else listOf(Shot(Vec(w.x, w.y - 4f), Vec(0f, -SHOT_SPEED)))
    }

    /** An enemy's health on [level]: 40% more each level, and more on Hard. */
    fun enemyHp(kind: EnemyKind, level: Int, difficulty: SkyDifficulty): Int =
        kotlin.math.round(kind.hp * (1f + (level - 1) * 0.4f) * difficulty.enemyHpFactor).toInt().coerceAtLeast(1)
    private const val MISSILE_SPEED = 95f
    private const val MISSILE_TURN = 4.5f
    private const val ENEMY_MISSILE_SPEED = 30f
    private const val ENEMY_MISSILE_TURN = 1.5f
    /** Enemy missiles home in for this long, then fly straight. */
    private const val ENEMY_MISSILE_HOMING = 2.2f
    private const val MISSILE_LIFE = 4f
    private const val TRAIL = 12
    private const val POPUP_SECONDS = 0.9f
    /** From this level bombers sometimes launch a missile instead of a spread. */
    const val BOMBER_MISSILE_LEVEL = 3
    /** From this level the boss adds missiles to its attacks once damaged. */
    const val BOSS_MISSILE_LEVEL = 2

    /** Turns [vel] towards [target] by at most [turn] radians per second, speeding up towards [speed]. */
    fun steer(m: Missile, target: Vec?, turn: Float, speed: Float, dt: Float): Missile {
        val current = kotlin.math.atan2(m.vel.x, m.vel.y)
        var angle = current
        if (target != null) {
            val wanted = kotlin.math.atan2(target.x - m.pos.x, target.y - m.pos.y)
            var diff = wanted - current
            while (diff > PI) diff -= (2 * PI).toFloat()
            while (diff < -PI) diff += (2 * PI).toFloat()
            angle = current + diff.coerceIn(-turn * dt, turn * dt)
        }
        val v = (hypot(m.vel.x, m.vel.y) + speed * 1.5f * dt).coerceAtMost(speed)
        val vel = Vec(sin(angle) * v, cos(angle) * v)
        val pos = Vec(m.pos.x + vel.x * dt, m.pos.y + vel.y * dt)
        return Missile(pos, vel, m.age + dt, (m.trail + m.pos).takeLast(TRAIL))
    }

    /** The player's missiles for one launch at [level]: one from alternating wings, then pairs. */
    fun missileVolley(player: Vec, level: Int, launches: Int): List<Missile> {
        fun from(side: Float) = Missile(Vec(player.x + side * 5f, player.y), Vec(side * 14f, -30f))
        return when (level) {
            0 -> emptyList()
            1 -> listOf(from(if (launches % 2 == 0) -1f else 1f))
            else -> listOf(from(-1f), from(1f))
        }
    }
    const val PLAYER_RADIUS = 3.6f
    const val SHIELD_SECONDS = 2.2f
    private const val SHOT_SPEED = 130f
    private const val FIRE_INTERVAL = 0.2f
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
        val count = (4 + wave * 2).coerceAtMost(34)
        val level = levelOf(wave)
        return List(count) { i ->
            when {
                level >= 5 && i % 5 == 4 -> EnemyKind.Bomber
                wave >= 3 && i % 7 == 6 -> EnemyKind.Bomber
                level >= 4 && i % 2 == 1 -> EnemyKind.Fighter
                wave >= 2 && i % 3 == 2 -> EnemyKind.Fighter
                else -> EnemyKind.Scout
            }
        }
    }

    /** The level that [wave] belongs to. */
    fun levelOf(wave: Int) = (wave - 1) / WAVES_PER_LEVEL + 1

    /** From this level scouts fire a shot each as they pass. */
    const val SCOUTS_SHOOT_LEVEL = 5
    /** From this level bombers steer towards you and fire five-way spreads. */
    const val BOMBERS_DIVE_LEVEL = 7

    /** Enemy bullets are a little slower on level 1 and faster each level, up to 1.3×. */
    fun shotSpeedFactor(level: Int) = (0.9f + (level - 1) * 0.05f).coerceAtMost(1.3f)

    /** The boss's health at [level]: more every level, and more on Hard. */
    fun bossHp(level: Int, difficulty: SkyDifficulty) = ((160 + (level - 1) * 110) * difficulty.bossHpFactor).toInt()

    /** Points for shooting down the boss of [level]. */
    fun bossPoints(level: Int) = 500 * level

    /** Seconds between the boss's volleys: quicker in later phases and levels. */
    fun bossFireInterval(level: Int, phase: Int, difficulty: SkyDifficulty): Float {
        val base = when (phase) { 1 -> 1.4f; 2 -> 1.25f; else -> 1.1f }
        return (base - (level - 1) * 0.07f).coerceAtLeast(0.55f) * difficulty.fireFactor
    }

    /** One boss volley, aimed from [from] towards [target]. */
    fun bossVolley(boss: Boss, from: Vec, target: Vec, shotSpeed: Float): List<Shot> {
        val aim = kotlin.math.atan2(target.x - from.x, target.y - from.y)
        fun at(angle: Float, speed: Float = shotSpeed, dx: Float = 0f) = Shot(Vec(from.x + dx, from.y + 6f), Vec(sin(angle) * speed, cos(angle) * speed))
        val deg = PI.toFloat() / 180f
        return when (boss.phase) {
            // Aimed three-shot bursts from the wing guns.
            1 -> listOf(-9f, 0f, 9f).map { at(aim + it * deg, dx = it * 0.6f) }
            // A wide fan, every other volley aimed at you.
            2 -> if (boss.volleys % 2 == 0) (-2..2).map { at(it * 20f * deg, shotSpeed * 0.85f) } else listOf(-6f, 0f, 6f).map { at(aim + it * deg) }
            // A ring of bullets, plus an aimed pair; the ring turns a little each time.
            else -> {
                val count = (8 + boss.level).coerceAtMost(16)
                val turn = boss.volleys * 11f * deg
                List(count) { at(turn + it * 2f * PI.toFloat() / count, shotSpeed * 0.62f) } + listOf(-4f, 4f).map { at(aim + it * deg) }
            }
        }
    }

    /** Seconds between spawns in [wave]. */
    fun spawnInterval(wave: Int) = (1.25f - wave * 0.028f).coerceAtLeast(0.45f)

    /** Enemies start a little slow and speed up a bit every wave, up to 1.75× by level 8. */
    fun speedFactor(wave: Int) = (0.88f + (wave - 1) * 0.032f).coerceAtMost(1.75f)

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

    private fun firstFireDelay(kind: EnemyKind, level: Int, difficulty: SkyDifficulty, random: Random) = when (kind) {
        EnemyKind.Scout -> if (level >= SCOUTS_SHOOT_LEVEL) (0.5f + random.nextFloat() * 0.7f) * difficulty.fireFactor else Float.MAX_VALUE
        EnemyKind.Fighter -> (0.8f + random.nextFloat() * 0.8f) * difficulty.fireFactor
        EnemyKind.Bomber -> (1.0f + random.nextFloat() * 0.6f) * difficulty.fireFactor
    }

    private fun fireInterval(kind: EnemyKind, wave: Int, difficulty: SkyDifficulty, random: Random): Float {
        // Scouts fire once.
        if (kind == EnemyKind.Scout) return Float.MAX_VALUE
        val base = if (kind == EnemyKind.Bomber) 2.9f else 2.6f
        return ((base - wave * 0.055f).coerceAtLeast(0.9f) + random.nextFloat() * 0.5f) * difficulty.fireFactor
    }

    /** Advances a running round by [dt] seconds. Other states are returned unchanged. */
    fun step(state: SkyState, random: Random, dt: Float = STEP): SkyState {
        if (state.status != SkyStatus.Running) return state
        var s = state.copy(time = state.time + dt, shielded = (state.shielded - dt).coerceAtLeast(0f), banner = (state.banner - dt).coerceAtLeast(0f))
        val speed = speedFactor(s.wave) * s.difficulty.speedFactor
        val enemyShotSpeed = ENEMY_SHOT_SPEED * s.difficulty.shotFactor * shotSpeedFactor(s.level)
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
        // Wingmen, once the blue token brings them, fly beside the plane and fire with it.
        var wingmen = s.wingmen
        var wingArrive = (s.wingArrive - dt).coerceAtLeast(0f)
        var wingGrace = (s.wingGrace - dt).coerceAtLeast(0f)
        var wingBoost = (s.wingBoost - dt).coerceAtLeast(0f)
        var wingIn = s.wingIn
        if (wingmen > 0 && wingArrive <= 0f) {
            wingIn -= dt
            if (wingIn <= 0f) {
                shots = shots + wingmenVolley(s.player, boosted = wingBoost > 0f)
                wingIn += WINGMAN_INTERVAL
            }
        } else {
            wingIn = 0f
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
            enemies = enemies + Enemy(nextId++, kind, Vec(x, -10f), enemyHp(kind, s.level, s.difficulty), baseX = x.coerceIn(22f, WIDTH - 22f), fireIn = firstFireDelay(kind, s.level, s.difficulty, random))
            spawnIn += spawnInterval(s.wave) * s.difficulty.spawnFactor
        }

        // The plane's homing missiles, from the M power-up.
        var missileIn = s.missileIn
        var missileLaunches = s.missileLaunches
        var missiles = s.missiles
        if (s.missileLevel > 0) {
            missileIn -= dt
            if (missileIn <= 0f) {
                missiles = missiles + missileVolley(s.player, s.missileLevel, missileLaunches)
                missileIn += if (s.missileLevel >= 3) MISSILE_INTERVAL * 0.6f else MISSILE_INTERVAL
                missileLaunches++
            }
        }
        missiles = missiles.map { m ->
            val target = (s.enemies.filter { it.pos.y > ENTRY_Y }.map { it.pos } + listOfNotNull(s.boss?.takeIf { it.pos.y > -4f }?.pos))
                .minByOrNull { dist(it, m.pos) }
            steer(m, target, MISSILE_TURN, MISSILE_SPEED, dt)
        }.filter { it.age < MISSILE_LIFE && onField(it.pos, h, 10f) }

        // Enemy missiles chase the plane for a while, then fly straight on.
        val newEnemyMissiles = mutableListOf<Missile>()
        val missileSpeed = ENEMY_MISSILE_SPEED * s.difficulty.shotFactor * shotSpeedFactor(s.level)
        var enemyMissiles = s.enemyMissiles.map { m ->
            steer(m, if (m.age < ENEMY_MISSILE_HOMING) s.player else null, ENEMY_MISSILE_TURN, missileSpeed, dt)
        }.filter { it.age < MISSILE_LIFE * 1.5f && onField(it.pos, h, 10f) }

        // Enemies move and fire.
        val enemyShots = s.enemyShots.map { Shot(it.pos.plus(it.vel, dt), it.vel) }.filter { onField(it.pos, h, 4f) }.toMutableList()
        enemies = enemies.map { e ->
            val age = e.age + dt
            val y = e.pos.y + e.kind.speed * speed * dt
            val x = when {
                e.kind == EnemyKind.Fighter -> e.baseX + sin(age * 1.8f) * 16f
                // Later bombers steer towards you.
                e.kind == EnemyKind.Bomber && s.level >= BOMBERS_DIVE_LEVEL && e.pos.y > 0f ->
                    e.pos.x + (s.player.x - e.pos.x).coerceIn(-1f, 1f) * 9f * dt
                else -> e.pos.x
            }
            var fire = e.fireIn - dt
            if (fire <= 0f && y in 0f..h * 0.7f) {
                val toPlayer = Vec(s.player.x - x, s.player.y - y)
                val len = hypot(toPlayer.x, toPlayer.y).coerceAtLeast(1f)
                val aim = Vec(toPlayer.x / len * enemyShotSpeed, toPlayer.y / len * enemyShotSpeed)
                if (e.kind == EnemyKind.Bomber && s.level >= BOMBER_MISSILE_LEVEL && random.nextFloat() < 0.35f) {
                    newEnemyMissiles += Missile(Vec(x, y + 6f), Vec(0f, ENEMY_MISSILE_SPEED * 0.6f))
                } else if (e.kind == EnemyKind.Bomber) {
                    val spread = if (s.level >= BOMBERS_DIVE_LEVEL) listOf(-30f, -15f, 0f, 15f, 30f) else listOf(-18f, 0f, 18f)
                    for (deg in spread) {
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

        // The boss flies in after its warning, then sweeps and fires.
        var bossWarning = s.bossWarning
        var boss = s.boss
        var bossArrivals = s.bossArrivals
        if (bossWarning > 0f) {
            bossWarning = (bossWarning - dt).coerceAtLeast(0f)
            if (bossWarning == 0f) {
                val hp = bossHp(s.level, s.difficulty)
                boss = Boss(s.level, Vec(WIDTH / 2, -BossType.forLevel(s.level).halfH - 10f), hp, hp)
                bossArrivals++
            }
        }
        boss = boss?.let { b ->
            val age = b.age + dt
            if (!b.arrived) {
                b.copy(pos = Vec(b.pos.x, (b.pos.y + BOSS_ENTRY_SPEED * dt).coerceAtMost(BOSS_Y)), age = 0f, flash = (b.flash - dt).coerceAtLeast(0f))
            } else {
                val sway = (0.5f + (b.level - 1).coerceAtMost(5) * 0.05f) * b.type.swaySpeed
                val reach = WIDTH / 2 - b.type.halfW - 3f
                val pos = Vec(WIDTH / 2 + sin(age * sway) * reach, BOSS_Y + sin(age * 1.3f) * 3.5f)
                var fire = b.fireIn - dt
                var volleysFired = b.volleys
                if (fire <= 0f) {
                    enemyShots += bossVolley(b, pos, s.player, enemyShotSpeed)
                    if (b.level >= BOSS_MISSILE_LEVEL && b.phase >= 2 && b.volleys % 3 == 2) {
                        for (side in listOf(-1f, 1f)) newEnemyMissiles += Missile(Vec(pos.x + side * b.type.halfW * 0.7f, pos.y), Vec(side * 10f, ENEMY_MISSILE_SPEED * 0.6f))
                    }
                    volleysFired++
                    fire = bossFireInterval(b.level, b.phase, s.difficulty)
                }
                b.copy(pos = pos, age = age, fireIn = fire, volleys = volleysFired, flash = (b.flash - dt).coerceAtLeast(0f))
            }
        }

        // Shots hit enemies.
        var score = s.score
        val explosions = s.explosions.map { it.copy(age = it.age + dt) }.filter { it.age < EXPLOSION_SECONDS }.toMutableList()
        val powerUps = s.powerUps.map { it.copy(pos = Vec(it.pos.x, it.pos.y + POWER_SPEED * dt)) }.filter { it.pos.y < h + 6f }.toMutableList()
        var hits = s.hits
        var kills = s.kills
        val liveShots = shots.toMutableList()
        val liveMissiles = missiles.toMutableList()
        val popups = s.popups.map { it.copy(age = it.age + dt) }.filter { it.age < POPUP_SECONDS }.toMutableList()
        enemyMissiles += newEnemyMissiles
        var enemyMissileLaunches = s.enemyMissileLaunches + newEnemyMissiles.size
        // Enemy missiles can be shot down.
        enemyMissiles = enemyMissiles.filter { m ->
            val hit = liveShots.firstOrNull { dist(it.pos, m.pos) <= 2.4f }
            if (hit != null) {
                liveShots.remove(hit)
                score += 5
                explosions += Explosion(m.pos, 4f)
                popups += Popup(m.pos, 5)
            }
            hit == null
        }
        enemies = enemies.mapNotNull { e ->
            if (e.pos.y < ENTRY_Y) return@mapNotNull e
            var hp = e.hp
            val it = liveShots.iterator()
            while (it.hasNext() && hp > 0) {
                if (dist(it.next().pos, e.pos) <= e.kind.radius + 1.2f) {
                    it.remove()
                    hp--
                    hits++
                }
            }
            val mi = liveMissiles.iterator()
            while (mi.hasNext() && hp > 0) {
                val m = mi.next()
                if (dist(m.pos, e.pos) <= e.kind.radius + 1.5f) {
                    mi.remove()
                    hp -= MISSILE_DAMAGE
                    hits++
                    explosions += Explosion(m.pos, 4f)
                }
            }
            if (hp > 0) {
                e.copy(hp = hp)
            } else {
                score += e.kind.points
                kills++
                explosions += Explosion(e.pos, e.kind.radius * 1.8f)
                popups += Popup(e.pos, e.kind.points)
                val roll = random.nextFloat()
                val weaponChance = if (e.kind == EnemyKind.Bomber) 0.2f else 0.035f
                val missileChance = if (e.kind == EnemyKind.Bomber) 0.12f else 0.015f
                val wingChance = if (e.kind == EnemyKind.Bomber) 0.08f else 0.01f
                when {
                    roll < weaponChance -> powerUps += PowerUp(e.pos, PowerKind.Weapon)
                    roll < weaponChance + missileChance && s.missileLevel < MAX_MISSILE -> powerUps += PowerUp(e.pos, PowerKind.Missile)
                    roll >= weaponChance + missileChance && roll < weaponChance + missileChance + wingChance -> powerUps += PowerUp(e.pos, PowerKind.Wingmen)
                    roll < weaponChance + missileChance + wingChance + 0.04f && s.lives < MAX_LIVES -> powerUps += PowerUp(e.pos, PowerKind.Repair)
                }
                null
            }
        }
        // Shots hit the boss once it is on the field.
        var bossKills = s.bossKills
        var level = s.level
        var levelUp = false
        boss?.let { b ->
            if (b.pos.y < -4f) return@let
            var hp = b.hp
            fun inBox(p: Vec, margin: Float = 0f) = kotlin.math.abs(p.x - b.pos.x) <= b.type.halfW + margin && kotlin.math.abs(p.y - b.pos.y) <= b.type.halfH + margin
            val it = liveShots.iterator()
            while (it.hasNext() && hp > 0) {
                if (inBox(it.next().pos)) {
                    it.remove()
                    hp--
                    hits++
                }
            }
            val mi = liveMissiles.iterator()
            while (mi.hasNext() && hp > 0) {
                val m = mi.next()
                if (inBox(m.pos, 1f)) {
                    mi.remove()
                    hp -= MISSILE_DAMAGE
                    hits++
                    explosions += Explosion(m.pos, 5f)
                }
            }
            hp = hp.coerceAtLeast(0)
            boss = if (hp > 0) {
                b.copy(hp = hp, flash = if (hp < b.hp) 0.08f else b.flash)
            } else {
                score += bossPoints(b.level)
                kills++
                bossKills++
                for ((dx, dy, size) in listOf(Triple(0f, 0f, 16f), Triple(-10f, 3f, 9f), Triple(10f, -2f, 9f), Triple(-4f, -6f, 7f), Triple(6f, 6f, 7f))) {
                    explosions += Explosion(Vec(b.pos.x + dx, b.pos.y + dy), size)
                }
                popups += Popup(b.pos, bossPoints(b.level))
                powerUps += PowerUp(Vec(b.pos.x - 9f, b.pos.y), PowerKind.Weapon)
                powerUps += PowerUp(Vec(b.pos.x, b.pos.y + 4f), if (b.level % 2 == 1) PowerKind.Wingmen else PowerKind.Missile)
                powerUps += PowerUp(Vec(b.pos.x + 9f, b.pos.y), PowerKind.Repair)
                enemyShots.clear()
                enemyMissiles = emptyList()
                level++
                levelUp = true
                null
            }
        }
        shots = liveShots
        missiles = liveMissiles

        // Power-ups are collected by flying into them.
        var weapon = s.weapon
        var lives = s.lives
        var pickups = s.pickups
        var missileLevel = s.missileLevel
        powerUps.removeAll { p ->
            val hit = dist(p.pos, s.player) <= POWER_RADIUS + PLAYER_RADIUS + 1f
            if (hit) when (p.kind) {
                PowerKind.Weapon -> weapon = (weapon + 1).coerceAtMost(MAX_WEAPON)
                PowerKind.Repair -> lives = (lives + 1).coerceAtMost(MAX_LIVES)
                PowerKind.Missile -> missileLevel = (missileLevel + 1).coerceAtMost(MAX_MISSILE)
                PowerKind.Wingmen -> {
                    // No wingmen yet: two fly in. Already flying: they're repaired and their guns doubled.
                    if (wingmen <= 0) wingArrive = WINGMEN_FLY_IN
                    else wingBoost = (wingBoost + WINGMEN_SECONDS).coerceAtMost(MAX_WINGMEN_SECONDS)
                    wingmen = WINGMEN_STRENGTH
                }
            }
            if (hit) pickups++
            hit
        }

        // Enemy bullets that hit a wingman wear the wingmen down.
        fun loseWingmen() {
            wingmenAt(s.player).forEach { explosions += Explosion(it, 6f) }
            wingmen = 0
            wingBoost = 0f
        }
        if (wingmen > 0 && wingArrive <= 0f) {
            for (w in wingmenAt(s.player)) {
                val bullet = enemyShots.indexOfFirst { dist(it.pos, w) <= WINGMAN_RADIUS }
                if (bullet >= 0 && wingmen > 0) {
                    enemyShots.removeAt(bullet)
                    if (wingGrace <= 0f) {
                        wingmen--
                        wingGrace = WINGMEN_GRACE
                        if (wingmen == 0) loseWingmen()
                    }
                }
            }
        }

        // The plane is hit by enemy fire or by ramming an enemy.
        var shielded = s.shielded
        var playerHits = s.playerHits
        if (shielded <= 0f) {
            val bullet = enemyShots.indexOfFirst { dist(it.pos, s.player) <= PLAYER_RADIUS + 1f }
            val missileHit = enemyMissiles.firstOrNull { dist(it.pos, s.player) <= PLAYER_RADIUS + 1.6f }
            val rammed = enemies.firstOrNull { dist(it.pos, s.player) <= it.kind.radius + PLAYER_RADIUS - 1f }
            val bossRammed = boss?.let { b ->
                kotlin.math.abs(b.pos.x - s.player.x) <= b.type.halfW + PLAYER_RADIUS - 2f && kotlin.math.abs(b.pos.y - s.player.y) <= b.type.halfH + PLAYER_RADIUS - 2f
            } == true
            if (bullet >= 0 || rammed != null || bossRammed || missileHit != null) {
                if (bullet >= 0) enemyShots.removeAt(bullet)
                if (missileHit != null) enemyMissiles = enemyMissiles - missileHit
                if (rammed != null) {
                    enemies = enemies - rammed
                    explosions += Explosion(rammed.pos, rammed.kind.radius * 1.8f)
                }
                lives--
                weapon = (weapon - 1).coerceAtLeast(1)
                // A hit also costs a missile level. A crash into a big plane shoots the wingmen down;
                // bullets and missiles wear them down.
                missileLevel = (missileLevel - 1).coerceAtLeast(0)
                if (wingmen > 0) {
                    val heavy = bossRammed || rammed?.kind == EnemyKind.Bomber
                    wingmen = when {
                        heavy -> 0
                        missileHit != null -> (wingmen - WINGMEN_MISSILE_DAMAGE).coerceAtLeast(0)
                        else -> (wingmen - 2).coerceAtLeast(0)
                    }
                    wingGrace = WINGMEN_GRACE
                    if (wingmen == 0) loseWingmen()
                }
                shielded = s.difficulty.shieldSeconds
                playerHits++
                explosions += Explosion(s.player, 7f)
            }
        }

        // Once a wave is spawned and cleared: the next wave, or after the level's last wave, the boss.
        // Shooting the boss down starts the next level.
        var wave = s.wave
        var banner = s.banner
        var bannerKind = s.bannerKind
        if (levelUp) {
            wave++
            toSpawn = waveEnemies(wave)
            spawnIn = LEVEL_GAP
            banner = LEVEL_GAP
            bannerKind = SkyBanner.Level
        } else if (toSpawn.isEmpty() && enemies.isEmpty() && boss == null && bossWarning == 0f) {
            if (wave % WAVES_PER_LEVEL == 0) {
                bossWarning = BOSS_WARNING
                banner = BOSS_WARNING
                bannerKind = SkyBanner.Boss
            } else {
                wave++
                toSpawn = waveEnemies(wave)
                spawnIn = WAVE_GAP
                banner = WAVE_GAP
                bannerKind = SkyBanner.Wave
            }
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
            missileLevel = missileLevel,
            wingmen = wingmen,
            wingArrive = wingArrive,
            wingGrace = wingGrace,
            wingBoost = wingBoost,
            wingIn = wingIn,
            missileIn = missileIn,
            missiles = missiles,
            enemyMissiles = enemyMissiles,
            popups = popups,
            missileLaunches = missileLaunches,
            enemyMissileLaunches = enemyMissileLaunches,
            level = level,
            wave = wave,
            boss = boss,
            bossWarning = bossWarning,
            bannerKind = bannerKind,
            toSpawn = toSpawn,
            spawnIn = spawnIn,
            banner = banner,
            nextId = nextId,
            volleys = volleys,
            hits = hits,
            kills = kills,
            pickups = pickups,
            playerHits = playerHits,
            bossArrivals = bossArrivals,
            bossKills = bossKills,
        )
        return s
    }
}
