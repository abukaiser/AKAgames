package com.akagames.app.games.skyline

import kotlin.math.min
import kotlin.random.Random

/** Who runs. They differ only in looks. */
enum class RunnerLook(val label: String, val price: Int) {
    Rafi("Rafi", 0),
    Tara("Tara", 300),
    Bolt("Bolt", 800),
    Nova("Nova", 1500),
    Shade("Shade", 2500),
    Bao("Bao", 4000),
}

/** The kinds of daily mission. [single] ones count the best run of the day, the others add the day's runs up. */
enum class MissionKind(val single: Boolean, val goals: List<Int>, private val text: String) {
    Coins(false, listOf(120, 200, 300), "Collect %d coins"),
    Distance(true, listOf(600, 900, 1300), "Run %d metres in one go"),
    Jumps(false, listOf(25, 40, 60), "Jump %d times"),
    Slides(false, listOf(12, 20, 30), "Slide %d times"),
    Powers(false, listOf(2, 4, 6), "Pick up %d power-ups"),
    Score(true, listOf(900, 1500, 2300), "Score %d in one run"),
    Total(false, listOf(1500, 2500, 4000), "Run %d metres in all"),
    ;

    fun words(goal: Int) = text.replace("%d", goal.toString())

    fun of(t: RunTally) = when (this) {
        Coins -> t.coins
        Distance, Total -> t.metres
        Jumps -> t.jumps
        Slides -> t.slides
        Powers -> t.powers
        Score -> t.score
    }
}

data class Mission(val kind: MissionKind, val goal: Int, val reward: Int, val done: Int = 0) {
    val complete get() = done >= goal
    val words get() = kind.words(goal)

    fun after(t: RunTally): Mission {
        val now = kind.of(t)
        return copy(done = (if (kind.single) maxOf(done, now) else done + now).coerceIn(done, goal))
    }

    companion object {
        /** The three missions of [day] (days since 1970): an easy, a middling and a hard one. */
        fun of(day: Long): List<Mission> {
            val kinds = MissionKind.entries.shuffled(Random(day * 7919 + 17)).take(3)
            return kinds.mapIndexed { i, k -> Mission(k, k.goals[i], REWARDS[i]) }
        }

        /** Stage [n] (from 0) of the journey: each kind of goal in turn, asking a little more every round. */
        fun stage(n: Int): Mission {
            val round = n / STAGE_KINDS.size
            val kind = STAGE_KINDS[n % STAGE_KINDS.size]
            val goal = when (kind) {
                MissionKind.Distance -> min(400 + 250 * round, 3000)
                MissionKind.Coins -> 80 + 60 * round
                MissionKind.Jumps -> 20 + 15 * round
                // In one run, so never more than a good run can reach.
                MissionKind.Score -> min(700 + 450 * round, 6000)
                MissionKind.Slides -> 10 + 8 * round
                MissionKind.Total -> 1500 + 1000 * round
                MissionKind.Powers -> 3 + 2 * round
            }
            return Mission(kind, goal, min(50 + 10 * n, 300))
        }

        private val STAGE_KINDS = listOf(MissionKind.Distance, MissionKind.Coins, MissionKind.Jumps, MissionKind.Score, MissionKind.Slides, MissionKind.Total, MissionKind.Powers)

        private val REWARDS = listOf(40, 70, 120)
    }
}

/** Coins, characters and today's missions, kept with the game's preferences. */
data class RunProgress(
    val coins: Int = 0,
    val owned: Set<RunnerLook> = setOf(RunnerLook.Rafi),
    val runner: RunnerLook = RunnerLook.Rafi,
    val day: Long = 0,
    val missions: List<Mission> = Mission.of(0),
    /** How many stages of the journey are behind you, and how far along the next one is. */
    val stages: Int = 0,
    val stageDone: Int = 0,
) {
    /** The next stage of the journey: it never ends, and never resets. */
    val stage get() = Mission.stage(stages).copy(done = stageDone)

    /** The same, with [today]'s missions if the day has changed. A clock set back brings no new ones. */
    fun on(today: Long) = if (today > day) copy(day = today, missions = Mission.of(today)) else this

    fun canBuy(r: RunnerLook) = r !in owned && coins >= r.price
    fun buy(r: RunnerLook) = if (canBuy(r)) copy(coins = coins - r.price, owned = owned + r, runner = r) else this
    fun choose(r: RunnerLook) = if (r in owned) copy(runner = r) else this
    fun spend(n: Int) = if (coins >= n) copy(coins = coins - n) else null

    /** After a run: its coins, and the rewards of the missions it finished. */
    fun after(t: RunTally): RunResult {
        val now = missions.map { it.after(t) }
        val finished = now.filterIndexed { i, m -> m.complete && !missions[i].complete }
        val all = finished.isNotEmpty() && now.all { it.complete }
        val reward = finished.sumOf { it.reward } + if (all) ALL_THREE else 0
        val s = stage.after(t)
        val next = if (s.complete) copy(stages = stages + 1, stageDone = 0) else copy(stageDone = s.done)
        return RunResult(next.copy(coins = coins + t.coins + reward + (if (s.complete) s.reward else 0), missions = now), finished, reward, all, s.takeIf { it.complete })
    }

    fun toPrefs() = mapOf(
        COINS to coins.toString(),
        OWNED to owned.sorted().joinToString(",") { it.name },
        RUNNER to runner.name,
        DAY to day.toString(),
        DONE to missions.joinToString(",") { it.done.toString() },
        STAGES to stages.toString(),
        STAGE_DONE to stageDone.toString(),
    )

    companion object {
        const val ALL_THREE = 100
        const val COINS = "coins"
        const val OWNED = "owned"
        const val RUNNER = "runner"
        const val DAY = "day"
        const val DONE = "done"
        const val STAGES = "stages"
        const val STAGE_DONE = "stageDone"

        private fun look(name: String?) = RunnerLook.entries.firstOrNull { it.name == name }

        fun from(map: Map<String, String>): RunProgress {
            val owned = map[OWNED]?.split(",")?.mapNotNull(::look)?.toSet().orEmpty() + RunnerLook.Rafi
            val day = (map[DAY]?.toLongOrNull() ?: 0L).coerceAtLeast(0)
            val done = map[DONE]?.split(",")?.map { it.toIntOrNull() ?: 0 }.orEmpty()
            val stages = (map[STAGES]?.toIntOrNull() ?: 0).coerceIn(0, 9_999)
            return RunProgress(
                coins = (map[COINS]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                owned = owned,
                runner = look(map[RUNNER])?.takeIf { it in owned } ?: RunnerLook.Rafi,
                day = day,
                missions = Mission.of(day).mapIndexed { i, m -> m.copy(done = (done.getOrNull(i) ?: 0).coerceIn(0, m.goal)) },
                stages = stages,
                stageDone = (map[STAGE_DONE]?.toIntOrNull() ?: 0).coerceIn(0, Mission.stage(stages).goal - 1),
            )
        }
    }
}

data class RunResult(val progress: RunProgress, val finished: List<Mission>, val reward: Int, val allThree: Boolean, /** The stage of the journey it finished, if it did. */ val stage: Mission? = null)
