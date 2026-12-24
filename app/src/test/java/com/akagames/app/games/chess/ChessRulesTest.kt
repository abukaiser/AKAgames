package com.akagames.app.games.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.time.ZoneOffset

/** The rules of chess: every kind of move, everything that is not allowed, and every way a game ends. */
class ChessRulesTest {
    private fun at(fen: String) = ChessPosition.parse(fen)!!
    private fun m(uci: String) = ChessMove.of(uci)!!
    private fun ChessPosition.targets(square: String) = movesFrom(squareOf(square)!!).map { squareName(it.to) }.toSortedSet().joinToString(" ")
    private fun ChessPosition.can(uci: String) = m(uci) in moves
    private fun from(fen: String, vararg uci: String) = uci.fold(ChessGame.from(at(fen))) { g, u -> g.play(m(u)) ?: throw AssertionError("$u isn't legal in ${g.now}") }
    private fun game(vararg uci: String) = from(ChessPosition.START_FEN, *uci)

    private fun perft(p: ChessPosition, depth: Int): Long = if (depth == 1) p.moves.size.toLong() else p.moves.sumOf { perft(p.after(it), depth - 1) }

    /** The published numbers of move sequences from six positions chosen to catch mistakes in move generators. */
    @Test fun `counts every sequence of moves`() {
        listOf(
            Triple(ChessPosition.START_FEN, 4, 197_281L),
            Triple("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 3, 97_862L),
            Triple("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 4, 43_238L),
            Triple("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 3, 9_467L),
            Triple("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 3, 62_379L),
            Triple("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10", 3, 89_890L),
        ).forEach { (fen, depth, count) -> assertEquals(fen, count, perft(at(fen), depth)) }
    }

    /** Random games recorded with another program (python-chess): the legal moves, notation, FEN and endings must all match. */
    @Test fun `agrees with an independent chess library`() {
        var p = ChessPosition.START
        var checked = 0
        for (line in javaClass.getResourceAsStream("/chess_positions.txt")!!.bufferedReader().lineSequence()) {
            if (line.isEmpty()) continue
            if (line.startsWith("# ")) { p = at(line.drop(2)); continue }
            val (count, hash, uci, san, fen, status) = line.split('|').let { l -> Row(l[0].toInt(), l[1], l[2], l[3], l[4], l[5]) }
            val sans = p.moves.map(p::san).sorted()
            assertEquals("$p", count, sans.size)
            val md5 = MessageDigest.getInstance("MD5").digest(sans.joinToString(" ").toByteArray()).joinToString("") { "%02x".format(it) }.take(10)
            assertEquals("notation in $p: $sans", hash, md5)
            assertEquals(san, p.san(m(uci)))
            p = p.after(m(uci))
            assertEquals(fen, p.fen())
            assertEquals(p, at(fen))
            assertEquals("$p", status, if (p.moves.isEmpty()) (if (p.check != null) "mate" else "stale") else if (p.isDead) "dead" else "-")
            checked++
        }
        assertTrue("$checked", checked > 900)
    }
    private data class Row(val count: Int, val hash: String, val uci: String, val san: String, val fen: String, val status: String)

    @Test fun `each piece moves as it should`() {
        assertEquals("e3 e4", ChessPosition.START.targets("e2"))
        assertEquals("a3 c3", ChessPosition.START.targets("b1"))
        assertEquals("", ChessPosition.START.targets("a1"))
        val open = "4k3/8/8/8/3%s4/8/8/K7 w - - 0 1"
        assertEquals("b3 b5 c2 c6 e2 e6 f3 f5", at(open.format("N")).targets("d4"))
        assertEquals("a7 b2 b6 c3 c5 e3 e5 f2 f6 g1 g7 h8", at(open.format("B")).targets("d4"))
        assertEquals("a4 b4 c4 d1 d2 d3 d5 d6 d7 d8 e4 f4 g4 h4", at(open.format("R")).targets("d4"))
        assertEquals(26, at(open.format("Q")).targets("d4").split(' ').size)
        assertEquals("a2 b1 b2", at(open.format("N")).targets("a1"))
        // A pawn can't jump over a piece, nor take straight ahead, and takes diagonally.
        assertEquals("", at("4k3/8/8/8/8/4p3/4P3/4K3 w - - 0 1").targets("e2"))
        assertEquals("e3", at("4k3/8/8/8/4p3/8/4P3/4K3 w - - 0 1").targets("e2"))
        assertEquals("d3 e3 e4 f3", at("4k3/8/8/8/8/3p1p2/4P3/4K3 w - - 0 1").targets("e2"))
        assertEquals("e4", at("4k3/8/8/8/8/4P3/8/4K3 w - - 0 1").targets("e3"))
    }

    @Test fun `a king is never left in check`() {
        // Pinned to the king: the knight may not move at all, the rook only along the pin.
        assertEquals("", at("4r1k1/8/8/8/8/8/4N3/4K3 w - - 0 1").targets("e2"))
        assertEquals("e3 e4 e5 e6 e7 e8", at("4r1k1/8/8/8/8/8/4R3/4K3 w - - 0 1").targets("e2"))
        // In check only moves that end it are allowed: step away, take, or stand between.
        val check = at("4r1k1/8/8/8/8/8/3B4/3QK2R w K - 0 1")
        assertEquals(squareOf("e1"), check.check)
        assertEquals("e3", check.targets("d2"))
        assertEquals("e2", check.targets("d1"))
        assertEquals("", check.targets("h1"))
        assertNull(ChessGame.from(check).play(m("h1h8")))
        // Kings keep apart, and double check means the king must move.
        assertFalse(at("8/8/8/3k4/8/3K4/8/8 w - - 0 1").can("d3d4"))
        assertTrue(at("4k3/8/5N2/8/8/8/8/K3R3 b - - 0 1").moves.all { it.from == squareOf("e8") })
        // The en passant capture that would open the row to the king.
        val pinned = from("8/8/8/8/k2p3R/8/4P3/4K3 w - - 0 1", "e2e4").now
        assertFalse(pinned.can("d4e3"))
        assertEquals(-1, pinned.enPassant)
    }

    @Test fun `castling and everything that prevents it`() {
        val both = "r3k2r/8/8/8/8/8/8/R3K2R"
        for ((side, home) in listOf("w" to "e1", "b" to "e8")) assertTrue(at("$both $side KQkq - 0 1").let { it.can("${home}g${home[1]}") && it.can("${home}c${home[1]}") })
        val short = from("$both w KQkq - 0 1", "e1g1")
        assertEquals("O-O", short.sans.last())
        assertEquals("r3k2r/8/8/8/8/8/8/R4RK1 b kq - 1 1", short.now.fen())
        assertEquals("2kr3r/8/8/8/8/8/8/R4RK1 w - - 2 2", short.play(m("e8c8"))!!.now.fen())
        // Not in check, not through it, not into it, not over pieces.
        fun castles(fen: String) = listOf("e1g1", "e1c1").filter { at(fen).can(it) }.joinToString(" ")
        assertEquals("", castles("4k3/8/8/4r3/8/8/8/R3K2R w KQ - 0 1"))
        assertEquals("e1c1", castles("4k3/8/8/5r2/8/8/8/R3K2R w KQ - 0 1"))
        assertEquals("e1c1", castles("4k3/8/8/6r1/8/8/8/R3K2R w KQ - 0 1"))
        assertEquals("e1g1", castles("4k3/8/8/3r4/8/8/8/R3K2R w KQ - 0 1"))
        assertEquals("the rook may pass an attacked square", "e1g1 e1c1", castles("4k3/8/8/1r6/8/8/8/R3K2R w KQ - 0 1"))
        assertEquals("e1g1", castles("4k3/8/8/8/8/8/8/RN2K2R w KQ - 0 1"))
        // Once the king or a rook has moved, or a rook was taken, never again on that side.
        assertFalse(from("$both w KQkq - 0 1", "e1e2", "a8b8", "e2e1", "b8a8").now.can("e1g1"))
        val rook = from("$both w KQkq - 0 1", "h1h2", "e8e7", "h2h1", "e7e8").now
        assertFalse(rook.can("e1g1")); assertTrue(rook.can("e1c1"))
        assertEquals("Q", from("$both w KQkq - 0 1", "h1h8").now.fen().split(' ')[2].filter { it.isUpperCase() })
    }

    @Test fun `en passant only at once`() {
        val open = game("e2e4", "a7a6", "e4e5", "d7d5")
        assertEquals("d6", open.now.fen().split(' ')[3])
        assertEquals("exd6", open.now.san(m("e5d6")))
        val taken = open.play(m("e5d6"))!!
        assertEquals("the pawn beside is gone", 0, taken.now.at(squareOf("d5")!!))
        assertEquals(listOf(PieceKind.Pawn), taken.taken(ChessSide.White))
        assertFalse(open.play(m("h2h3"))!!.play(m("h7h6"))!!.now.can("e5d6"))
        assertFalse("a single step can't be taken so", game("e2e4", "d7d6", "e4e5", "a7a6", "h2h3", "d6d5").now.can("e5d6"))
        assertEquals("nobody could take it", "-", game("e2e4").now.fen().split(' ')[3])
    }

    @Test fun `promotion to all four pieces`() {
        val fen = "3r3k/4P3/8/8/8/8/8/4K3 w - - 0 1"
        assertEquals("a choice of piece on both squares", 8, at(fen).movesFrom(squareOf("e7")!!).size)
        assertFalse("it can't stay a pawn", at(fen).can("e7e8"))
        for (kind in PieceKind.PROMOTIONS) {
            val g = ChessGame.from(at(fen)).play(m("e7d8" + kind.letter.lowercase()))!!
            assertEquals(kind, g.now.kind(squareOf("d8")!!))
            assertTrue(g.sans.last(), g.sans.last().startsWith("exd8=${kind.letter}"))
        }
        // Taken later, a promoted piece counts as the pawn it was.
        val g = from(fen, "e7e8q", "d8e8")
        assertEquals(listOf(PieceKind.Pawn), g.taken(ChessSide.Black))
        assertNull(ChessMove.of("e7e8k"))
    }

    @Test fun `checkmate and stalemate`() {
        val fool = game("f2f3", "e7e5", "g2g4", "d8h4")
        assertEquals(ChessEnd(EndReason.Checkmate, ChessSide.Black), fool.end)
        assertEquals("Qh4#", fool.sans.last())
        assertNull("nothing moves after the end", fool.play(m("a2a3")))
        val scholar = game("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7")
        assertEquals(ChessSide.White, scholar.end!!.winner)
        assertEquals("1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7#", scholar.movetext())
        val stale = from("7k/8/8/6Q1/8/8/8/K7 w - - 0 1", "g5g6")
        assertEquals(ChessEnd(EndReason.Stalemate, null), stale.end)
        assertEquals("1/2-1/2", stale.end!!.score)
    }

    @Test fun `draws by material`() {
        for ((fen, dead) in listOf(
            "8/8/4k3/8/8/4K3/8/8 w - - 0 1" to true, "8/8/4k3/8/8/4KN2/8/8 w - - 0 1" to true, "8/8/4k3/8/8/4Kb2/8/8 w - - 0 1" to true,
            "8/8/4k1b1/8/8/4KB2/8/8 w - - 0 1" to true, "8/8/4k2b/8/8/4KB2/8/8 w - - 0 1" to false,
            "8/8/4kn2/8/8/4KN2/8/8 w - - 0 1" to false, "8/8/4k3/8/8/4KNN1/8/8 w - - 0 1" to false,
            "8/8/4k3/8/8/4KP2/8/8 w - - 0 1" to false, "8/8/4k3/8/8/4KR2/8/8 w - - 0 1" to false,
        )) assertEquals(fen, dead, ChessGame.from(at(fen)).end?.reason == EndReason.Material)
        assertEquals(EndReason.Material, from("8/8/8/8/8/4k3/4p3/4K1B1 b - - 0 1", "e3d3", "e1f2", "d3d2", "f2f3", "e2e1n", "f3e4", "e1c2", "e4d5").end?.reason ?: EndReason.Material)
        assertEquals(EndReason.Material, from("8/8/8/8/3k4/4p3/4K3/8 w - - 0 1", "e2e1", "e3e2", "e1e2").end!!.reason)
    }

    @Test fun `threefold repetition and the fifty moves`() {
        val round = arrayOf("g1f3", "g8f6", "f3g1", "f6g8")
        val twice = game(*round)
        assertNull(twice.end)
        assertNull(game(*round, "g1f3", "g8f6", "f3g1").end)
        assertEquals(EndReason.Repetition, game(*round, *round).end!!.reason)
        // The same pieces with castling lost in between is a different position.
        val rooks = arrayOf("h1h2", "h8h7", "h2h1", "h7h8")
        assertNull(from("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", *rooks, *rooks).end)
        assertEquals(EndReason.Repetition, from("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", *rooks, *rooks, *rooks.take(2).toTypedArray()).end!!.reason)
        assertNull(from("4k3/8/8/8/8/8/R7/4K3 w - - 98 80", "a2a3").end)
        assertEquals(EndReason.FiftyMoves, from("4k3/8/8/8/8/8/R7/4K3 w - - 99 80", "a2a3").end!!.reason)
        assertEquals("mate comes first", EndReason.Checkmate, from("4k3/R7/8/8/8/8/1R6/4K3 w - - 99 80", "b2b8").end!!.reason)
        assertNull("a pawn move starts the count again", from("4k3/8/8/8/8/8/P7/4K3 w - - 99 80", "a2a3").end)
    }

    @Test fun `running out of time`() {
        fun flag(fen: String, side: ChessSide) = ChessGame.from(at(fen)).flag(side).end!!
        assertEquals(ChessEnd(EndReason.Timeout, ChessSide.Black), flag(ChessPosition.START_FEN, ChessSide.White))
        assertEquals("a bare king can't win", EndReason.TimeoutDraw, flag("4k3/8/8/8/8/8/8/Q3K3 w - - 0 1", ChessSide.White).reason)
        assertEquals("a knight can mate a king shut in by its own pawn", EndReason.Timeout, flag("4k3/7p/8/8/8/8/8/N3K3 b - - 0 1", ChessSide.Black).reason)
        assertEquals("but not one with only a queen", EndReason.TimeoutDraw, flag("4k2q/8/8/8/8/8/8/1N2K3 b - - 0 1", ChessSide.Black).reason)
    }

    @Test fun `clocks run one at a time`() {
        val c = ChessClock.of(ChessTime.Three)!!.run(ChessSide.White, 1_000)
        assertEquals(170_000, c.left(ChessSide.White, 11_000))
        assertEquals(180_000, c.left(ChessSide.Black, 11_000))
        val next = c.run(ChessSide.Black, 11_000)
        assertEquals(170_000, next.left(ChessSide.White, 99_000))
        assertEquals(92_000, next.left(ChessSide.Black, 99_000))
        assertEquals(0, next.left(ChessSide.Black, 9_999_000))
        assertEquals(92_000, next.stop(99_000).left(ChessSide.Black, 500_000))
        assertNull(ChessClock.of(ChessTime.None))
        assertEquals(listOf("3:00", "1:05", "0:10", "0:09.9", "0:00"), listOf(180_000L, 64_001, 10_000, 9_999, 0).map(::clockText))
    }

    @Test fun `FEN PGN and going back`() {
        for (bad in listOf("", "8/8/8/8/8/8/8/8 w - - 0 1", "9/8/8/8/8/8/8/8 w - - 0 1", "kk6/8/8/8/8/8/8/K7 w - - 0 1", "P3k3/8/8/8/8/8/8/K7 w - - 0 1", "4k3/8/8/8/8/8/8/K3R3 w - - 0 1", "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1"))
            assertNull(bad, ChessPosition.parse(bad))
        assertEquals(ChessPosition.START_FEN, ChessPosition.START.fen())
        val g = game("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5")
        assertEquals("1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5", g.movetext())
        assertEquals(g.now, ChessGame.replay(g.uci())!!.now)
        assertNull(ChessGame.replay("e2e4 e2e4")); assertNull(ChessGame.replay("nonsense")); assertNotNull(ChessGame.replay(""))
        assertEquals("1. e4 e5 2. Nf3 Nc6", g.back(4).movetext())
        assertNotNull(g.back(4).play(m("d2d4")))
        val pgn = g.finish(EndReason.Resignation, ChessSide.White).pgn("A \"B\"", "Computer", 0, ChessTime.Five, zone = ZoneOffset.UTC)
        assertTrue(pgn, pgn.startsWith("[Event \"AKAgames\"]") && "[Date \"1970.01.01\"]" in pgn && "[White \"A \\\"B\\\"\"]" in pgn && "[TimeControl \"300\"]" in pgn)
        assertTrue(pgn, pgn.endsWith("\n\n1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 1-0\n"))
    }

    @Test fun `what has been taken and who is ahead`() {
        val g = game("e2e4", "d7d5", "e4d5", "d8d5", "b1c3", "d5g2", "f1g2")
        assertEquals(listOf(PieceKind.Queen, PieceKind.Pawn), g.taken(ChessSide.White))
        assertEquals(listOf(PieceKind.Pawn, PieceKind.Pawn), g.taken(ChessSide.Black))
        assertEquals(8, g.lead(ChessSide.White)); assertEquals(-8, g.lead(ChessSide.Black))
        assertEquals(emptyList<PieceKind>(), g.taken(ChessSide.White, 2))
    }
}
