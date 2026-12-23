package com.akagames.app.games.carrom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Plays whole games with the computer in every seat, and checks that each level really is stronger than the one below. */
class CarromAiTest {
    private class Tally(val winner: Int?, val shots: Int, val fouls: Int, val scoring: Int)

    /** One game; [levels] by seat. Everything goes through the same physics and referee as a real match. */
    private fun play(rules: CarromRules, levels: List<CarromLevel>, seed: Int, first: Int = 0): Tally {
        val random = Random(seed)
        var match = CarromReferee.newMatch(rules, players = levels.size, first = first)
        val world = CarromWorld.rack(rules.mode.hasQueen, random)
        var fouls = 0
        var scoring = 0
        while (!match.isOver) {
            check(match.shots < 700) { "no end in sight: $match" }
            val before = world.x.toList() to world.on.toList()
            val shot = CarromAi.choose(match, world, levels[match.turn], random)
            assertEquals("thinking moves nothing", before, world.x.toList() to world.on.toList())
            assertTrue("$shot", CarromReferee.isLegal(match, world, shot))
            world.shoot(match.side(), shot)
            val verdict = CarromReferee.judge(match, world, world.settle().filterIsInstance<PhysicsEvent.Sunk>().map { it.piece })
            if (CarromCall.StrikerFoul in verdict.calls) fouls++
            if (verdict.scored > 0) scoring++
            match = verdict.match
        }
        return Tally(match.winner, match.shots, fouls, scoring)
    }

    /** How many of [games] the [strong] level takes from the [weak] one, breaking every other game. */
    private fun wins(strong: CarromLevel, weak: CarromLevel, mode: CarromMode, games: Int): Int {
        var won = 0
        var shots = 0; var fouls = 0; var scoring = 0
        for (g in 0 until games) {
            val seat = g % 2
            val t = play(CarromRules(mode), if (seat == 0) listOf(strong, weak) else listOf(weak, strong), seed = 100 + g)
            if (t.winner == seat) won++
            shots += t.shots; fouls += t.fouls; scoring += t.scoring
        }
        println("$mode $strong beat $weak $won/$games; ${shots / games} shots a game, ${scoring * 100 / shots}% scored, ${fouls * 100 / shots}% fouls")
        return won
    }

    @Test fun `medium beats easy`() = CarromMode.entries.forEach { assertTrue("$it", wins(CarromLevel.Medium, CarromLevel.Easy, it, 12) >= 9) }

    @Test fun `hard beats medium`() = CarromMode.entries.forEach { assertTrue("$it", wins(CarromLevel.Hard, CarromLevel.Medium, it, 12) >= 8) }

    @Test fun `four players finish games in pairs in every mode`() {
        for (mode in CarromMode.entries) {
            val t = play(CarromRules(mode), listOf(CarromLevel.Hard, CarromLevel.Easy, CarromLevel.Hard, CarromLevel.Easy), seed = 5)
            assertEquals("$mode", 0, t.winner)
        }
    }

    @Test fun `each level pockets about as often as it should`() {
        val rates = CarromLevel.entries.map { level ->
            val games = (0 until 8).map { play(CarromRules(CarromMode.Classic), listOf(level, level), seed = 40 + it) }
            (games.sumOf { it.scoring } * 100 / games.sumOf { it.shots }).also { println("$level beat nobody: $it% scored, ${games.sumOf { g -> g.fouls }} fouls") }
        }
        assertTrue("$rates", rates[0] in 12..38 && rates[1] in 30..58 && rates[2] in 50..80)
    }

    @Test fun `house rules finish too`() {
        val rules = CarromRules(CarromMode.Classic, foulCoins = 2, queenAfterFirstCoin = true, strictColours = true)
        repeat(3) { play(rules, listOf(CarromLevel.Medium, CarromLevel.Medium), seed = it) }
    }

    @Test fun `it covers the queen when it can`() {
        // The Queen is gone, waiting for cover, and a white coin sits in front of a pocket.
        val world = CarromWorld()
        world.put(1, 100.0, 90.0)
        world.put(2, 370.0, 300.0)
        world.put(10, 600.0, 300.0)
        val match = CarromMatch(CarromRules(), left = listOf(2, 1), queen = QueenState.Pending)
        var covered = 0
        repeat(10) { seed ->
            val w = world.copy()
            w.shoot(0, CarromAi.choose(match, w, CarromLevel.Hard, Random(seed)))
            val verdict = CarromReferee.judge(match, w, w.settle().filterIsInstance<PhysicsEvent.Sunk>().map { it.piece })
            if (verdict.match.queen == QueenState.CoveredBy0) covered++
        }
        assertTrue("covered $covered of 10", covered >= 6)
    }

    @Test fun `thinking is quick`() {
        val random = Random(3)
        val match = CarromReferee.newMatch(CarromRules())
        val world = CarromWorld.rack(true, random)
        world.shoot(0, CarromShot(370.0, -Math.PI / 2 + 0.03, 1.0))
        world.settle()
        world.remove(Pieces.STRIKER)
        repeat(5) { CarromAi.choose(match, world, CarromLevel.Hard, random) }
        val start = System.nanoTime()
        repeat(5) { CarromAi.choose(match, world, CarromLevel.Hard, random) }
        val ms = (System.nanoTime() - start) / 5_000_000
        println("Hard thinks for $ms ms")
        assertTrue("$ms ms", ms < 600)
    }
}
