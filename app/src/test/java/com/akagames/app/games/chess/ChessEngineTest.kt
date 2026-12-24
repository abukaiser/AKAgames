package com.akagames.app.games.chess

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Stockfish built for this computer from the very source the app ships, or null where there is no C++ compiler. */
internal object HostStockfish {
    val path: String? by lazy {
        runCatching {
            val out = File("build/stockfish-host/stockfish").absoluteFile
            if (!out.canExecute()) {
                val dir = out.parentFile.apply { mkdirs() }
                val src = File("src/main/assets/licenses/stockfish/stockfish-11-source.tgz").absolutePath
                val work = File(dir, "src-${System.nanoTime()}").apply { mkdirs() }
                val sh = "tar xzf '$src' -C '$work' && cd '$work/Stockfish-sf_11/src' && g++ -std=c++11 -O2 -DNDEBUG -DIS_64BIT -DUSE_PTHREADS -DNO_PREFETCH *.cpp syzygy/tbprobe.cpp -lpthread -o '$out.tmp${work.name}' && mv '$out.tmp${work.name}' '$out'"
                val p = ProcessBuilder("sh", "-c", sh).redirectErrorStream(true).redirectOutput(File(dir, "build-${work.name}.log")).start()
                check(p.waitFor(5, TimeUnit.MINUTES) && p.exitValue() == 0)
            }
            out.path
        }.getOrNull()
    }
}

/** The computer player: the real Stockfish answering, every level playing, each stronger than the one below. */
class ChessEngineTest {
    private fun stockfish(): Stockfish { assumeTrue("no C++ compiler", HostStockfish.path != null); return Stockfish(listOf(HostStockfish.path!!)) }
    private fun game(fen: String) = ChessGame.from(ChessPosition.parse(fen)!!)

    private val mateInOne = "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"
    private val freeQueen = "4k3/8/8/3q4/8/2N5/8/4K3 w - - 0 1"

    @Test fun `stockfish answers with legal moves at every level`() = runBlocking {
        val brain = ChessComputer(stockfish(), Random(1))
        for (level in ChessLevel.entries) {
            var g = ChessGame.from()
            repeat(4) { g = g.play(brain.choose(g, level, left = 2_000)!!)!! }
        }
        assertEquals("Stockfish 11", brain.name)
        assertEquals("a1a8", brain.hint(game(mateInOne))!!.uci)
        assertEquals("c3d5", brain.hint(game(freeQueen))!!.uci)
        for (level in listOf(ChessLevel.Hard, ChessLevel.Grandmaster)) assertEquals("a1a8", brain.choose(game(mateInOne), level)!!.uci)
        assertNull(brain.choose(ChessGame.replay("f2f3 e7e5 g2g4 d8h4")!!, ChessLevel.Easy))
        brain.close()
    }

    @Test fun `a cancelled search stops at once and spoils nothing`() = runBlocking {
        val s = stockfish()
        assertNotNull(s.look(ChessGame.from(), 20))
        val long = launch(Dispatchers.Default) { s.look(ChessGame.from(), 60_000) }
        delay(200)
        long.cancelAndJoin()
        val began = System.nanoTime()
        assertEquals("a1a8", s.look(game(mateInOne), 100)!!.first().move.uci)
        assertTrue((System.nanoTime() - began) / 1_000_000 < 3_000)
        // Closed (the app went out of sight), the next question starts it again.
        s.close()
        assertEquals("c3d5", s.look(game(freeQueen), 100)!!.first().move.uci)
        s.close()
    }

    @Test fun `without Stockfish the small engine plays`() = runBlocking {
        for (missing in listOf(null, Stockfish(listOf("/nowhere/stockfish")), Stockfish(listOf("/bin/true")))) {
            val brain = ChessComputer(missing, Random(1))
            assertEquals("a1a8", brain.hint(game(mateInOne))!!.uci)
            assertEquals("c3d5", brain.choose(game(freeQueen), ChessLevel.Hard)!!.uci)
            for (level in ChessLevel.entries) assertTrue(brain.choose(ChessGame.from(), level, 1_000)!! in ChessPosition.START.moves)
            assertEquals("AKAgames mini engine", brain.name)
        }
    }

    @Test fun `reads what the engine says`() {
        assertEquals(2 to ScoredMove(ChessMove.of("e2e4")!!, -31), Stockfish.parseInfo("info depth 5 seldepth 7 multipv 2 score cp -31 nodes 1 nps 2 pv e2e4 e7e5"))
        assertEquals(1 to ScoredMove(ChessMove.of("e7e8q")!!, 9_997), Stockfish.parseInfo("info depth 5 score mate 3 lowerbound pv e7e8q"))
        assertNull(Stockfish.parseInfo("info depth 5 currmove e2e4 currmovenumber 1"))
        assertNull(Stockfish.parseInfo("info string hello"))
    }

    /** Points out of [games] for [strong] against [weak], colours changing, from varied openings, others in each [round]. Hopeless games are cut short. */
    private suspend fun match(strong: ChessLevel, weak: ChessLevel, games: Int, round: Int): Double = withContext(Dispatchers.Default) {
        (0 until 2).map { worker ->
            async {
                val brain = ChessComputer(stockfish(), Random(round * 1_000 + worker * 100 + strong.ordinal))
                val judge = stockfish()
                var points = 0.0
                for (i in 0 until games / 2) {
                    val side = if (i % 2 == 0) ChessSide.White else ChessSide.Black
                    var g = ChessGame.from()
                    val r = Random(round * 1_000 + i * 7 + worker)
                    repeat(4) { g = g.play(g.now.moves.random(r))!! }
                    // The strong levels hurry, to keep the test short. The ones that look a few moves deep get their usual
                    // time: they are done long before, and cut short on a busy computer they wouldn't be themselves.
                    while (!g.isOver && g.plies < 120) {
                        val level = if (g.turn == side) strong else weak
                        g = g.play(brain.choose(g, level, left = if (level.picks) null else 1_000)!!)!!
                    }
                    val winner = if (g.isOver) g.end!!.winner else judge.look(g, 50)!!.first().score.let { if (it > 250) g.turn else if (it < -250) g.turn.other else null }
                    points += if (winner == side) 1.0 else if (winner == null) 0.5 else 0.0
                }
                brain.close(); judge.close()
                points
            }
        }.awaitAll().sum()
    }

    @Test fun `each level beats the one below`() = runBlocking {
        val said = StringBuilder()
        val low = ChessLevel.entries.zipWithNext().map { (weak, strong) ->
            // Twelve games settle it when they are clear. A close match goes on, so that luck doesn't decide it.
            var games = 0
            var points = 0.0
            do { points += match(strong, weak, 12, games / 12); games += 12 } while (points / games < 0.75 && games < 48)
            said.append("${strong.label} $points/$games ${weak.label}; ")
            points / games
        }
        println("LEVELS $said")
        assertTrue("$said", low.all { it > 0.6 })
    }
}
