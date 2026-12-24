package com.akagames.app.games.chess

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.Writer
import kotlin.random.Random

/** Whoever plays the computer's moves and gives hints. Calls don't block the caller's thread and can be cancelled. */
interface ChessBrain {
    /** The computer's move at [level], or null if the game is over. [left] is what its clock still has, if there is one. */
    suspend fun choose(game: ChessGame, level: ChessLevel, left: Long? = null): ChessMove?

    /** The best move it can find, whatever the level. */
    suspend fun hint(game: ChessGame): ChessMove?

    /** Ends the engine; the next question starts it again. */
    fun close()

    /** For the "About the engine" page. */
    val name: String
}

/**
 * Stockfish, run as a program of its own and spoken to in UCI, the usual language of chess engines, over
 * its input and output. While nobody asks it anything it waits for input and uses no processor time.
 */
class Stockfish(private val command: List<String>) {
    private class Search(val done: CompletableDeferred<List<ScoredMove>?> = CompletableDeferred()) {
        /** By the engine's own ranking, 1 being best; deeper looks replace earlier ones. */
        val seen = sortedMapOf<Int, ScoredMove>()
    }

    private inner class Running(val process: Process) {
        val out: Writer = process.outputStream.bufferedWriter()
        val searches = ArrayDeque<Search>()
        val ready = CompletableDeferred<Unit>()

        fun write(line: String) = synchronized(out) { out.write(line); out.write("\n"); out.flush() }

        fun readAll() {
            try {
                process.inputStream.bufferedReader().forEachLine(::heard)
            } catch (_: IOException) {
            }
            synchronized(searches) { while (searches.isNotEmpty()) searches.removeFirst().done.complete(null) }
            ready.completeExceptionally(IOException("The engine stopped"))
        }

        private fun heard(line: String) {
            when {
                line == "readyok" -> ready.complete(Unit)
                line.startsWith("info ") -> synchronized(searches) { searches.firstOrNull()?.let { s -> parseInfo(line)?.let { (rank, m) -> s.seen[rank] = m } } }
                line.startsWith("bestmove ") -> synchronized(searches) { searches.removeFirstOrNull() }?.let { s ->
                    val best = ChessMove.of(line.split(' ')[1])
                    // The move the engine settles on comes first: when its strength is limited that isn't the best it saw.
                    val score = s.seen.values.firstOrNull { it.move == best }?.score ?: 0
                    s.done.complete(if (best == null) null else listOf(ScoredMove(best, score)) + s.seen.values.filter { it.move != best })
                }
            }
        }
    }

    private val lock = Mutex()
    @Volatile private var running: Running? = null

    private suspend fun started(): Running {
        running?.takeIf { it.process.isAlive }?.let { return it }
        val r = Running(ProcessBuilder(command).redirectErrorStream(true).start())
        running = r
        Thread({ r.readAll() }, "stockfish").apply { isDaemon = true }.start()
        r.write("setoption name Hash value 16")
        r.write("setoption name Threads value 1")
        r.write("isready")
        withTimeoutOrNull(START_MS) { r.ready.await() } ?: throw IOException("The engine didn't start")
        return r
    }

    /**
     * The moves Stockfish sees from here with their scores, its own choice first. Null if it couldn't answer.
     * [elo] limits its strength; [lines] is how many moves to weigh up.
     */
    suspend fun look(game: ChessGame, millis: Int, depth: Int? = null, elo: Int? = null, lines: Int = 1): List<ScoredMove>? = withContext(Dispatchers.IO) {
        lock.withLock {
            var r: Running? = null
            val search = Search()
            var answered = false
            try {
                r = started()
                r.write("setoption name UCI_LimitStrength value ${elo != null}")
                if (elo != null) r.write("setoption name UCI_Elo value $elo")
                r.write("setoption name MultiPV value $lines")
                r.write("position fen ${game.positions.first().fen()}" + if (game.plies > 0) " moves ${game.uci()}" else "")
                synchronized(r.searches) { r.searches.addLast(search) }
                r.write("go movetime $millis" + if (depth != null) " depth $depth" else "")
                val seen = withTimeoutOrNull(millis + ANSWER_MS) { search.done.await() }
                answered = search.done.isCompleted
                if (!answered) close()
                seen
            } catch (_: IOException) {
                answered = true
                close()
                null
            } finally {
                // Nobody wants the answer any more: it stops at once, and what it then says is thrown away.
                if (!answered) runCatching { r?.write("stop") }
            }
        }
    }

    fun close() {
        val r = running ?: return
        running = null
        // Never from the main thread: writing to the engine could wait on it.
        Thread {
            runCatching { r.write("quit") }
            runCatching { r.out.close() }
            if (!runCatching { r.process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrDefault(false)) r.process.destroy()
        }.start()
    }

    companion object {
        private const val START_MS = 5_000L
        private const val ANSWER_MS = 5_000L

        /** One move and its rank from a line like "info depth 5 … multipv 2 score cp 31 … pv e2e4 …". */
        internal fun parseInfo(line: String): Pair<Int, ScoredMove>? {
            val w = line.split(' ')
            fun after(key: String) = w.indexOf(key).takeIf { it >= 0 }?.let { w.getOrNull(it + 1) }
            val move = ChessMove.of(after("pv")) ?: return null
            val at = w.indexOf("score").takeIf { it >= 0 } ?: return null
            val n = w.getOrNull(at + 2)?.toIntOrNull() ?: return null
            val score = if (w[at + 1] == "mate") (if (n > 0) MATE - n else -MATE - n) else n
            return (after("multipv")?.toIntOrNull() ?: 1) to ScoredMove(move, score)
        }

        const val MATE = 10_000
    }
}

/** The computer player: Stockfish, or if this phone won't run it, the small engine written for the app. */
class ChessComputer(private val stockfish: Stockfish?, private val random: Random) : ChessBrain {
    /** Set once Stockfish has failed twice running; then it isn't tried again until the game is reopened. */
    @Volatile private var failures = 0
    private val usable get() = stockfish != null && failures < 2

    override val name get() = if (usable) "Stockfish 11" else "AKAgames mini engine"

    override suspend fun choose(game: ChessGame, level: ChessLevel, left: Long?): ChessMove? {
        val legal = game.now.moves
        if (game.isOver || legal.isEmpty()) return null
        // With little time left it hurries, so it doesn't lose on time.
        val millis = if (left == null) level.millis else minOf(level.millis.toLong(), left / 25).toInt().coerceAtLeast(20)
        val seen = ask { it.look(game, millis, level.depth, level.elo, if (level.picks) minOf(legal.size, 40) else 1) }
        if (seen != null) {
            val move = if (level.picks) ChessLevel.pick(level, seen, legal, random) else seen.firstOrNull()?.move
            if (move != null && move in legal) return move
        }
        return withContext(Dispatchers.Default) { MiniEngine.choose(game, level, millis, random) }
    }

    override suspend fun hint(game: ChessGame): ChessMove? {
        if (game.isOver) return null
        ask { it.look(game, HINT_MS) }?.firstOrNull()?.move?.takeIf { it in game.now.moves }?.let { return it }
        return withContext(Dispatchers.Default) { MiniEngine.choose(game, ChessLevel.Grandmaster, HINT_MS, random) }
    }

    private suspend fun <T : Any> ask(question: suspend (Stockfish) -> T?): T? {
        val s = stockfish?.takeIf { usable } ?: return null
        val answer = question(s)
        if (answer != null) failures = 0 else failures++
        return answer
    }

    override fun close() { stockfish?.close() }

    companion object {
        const val HINT_MS = 700

        /** [folder] is where Android put the app's own programs. */
        fun of(folder: String?, random: Random): ChessComputer {
            val file = folder?.let { File(it, "libstockfish.so") }
            return ChessComputer(if (file != null && file.canExecute()) Stockfish(listOf(file.path)) else null, random)
        }
    }
}
