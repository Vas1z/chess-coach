package studio.vas1z.chesscoach.core

import org.junit.Assert.*
import org.junit.Test

class ChessTest {
    @Test fun perftReferencePositions() {
        val positions = listOf(
            Position.START to listOf(20L, 400L, 8902L, 197281L),
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1" to listOf(48L, 2039L, 97862L),
            "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1" to listOf(14L, 191L, 2812L),
            "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1" to listOf(6L, 264L, 9467L),
            "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8" to listOf(44L, 1486L, 62379L),
        )
        for ((fen, expected) in positions) {
            val board = Position.fromFen(fen)
            expected.forEachIndexed { index, count -> assertEquals("$fen, depth ${index + 1}", count, board.perft(index + 1)) }
        }
    }

    @Test fun castlingAndUndoRestoreAllFields() {
        val start = Position.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 17 42")
        val game = Game(start)
        val move = start.move("e1c1")
        assertEquals("O-O-O", start.san(move))
        game.push(move)
        assertEquals(Piece(Color.WHITE, Kind.ROOK), game.current[square("d1")])
        assertEquals("r3k2r/8/8/8/8/8/8/2KR3R b kq - 18 42", game.current.fen)
        game.undo()
        assertEquals(start.fen, game.current.fen)
        val attacked = Position.fromFen("r3kr1r/8/8/8/8/8/8/R3K2R w KQ - 0 1")
        assertFalse(attacked.legalMoves().any { it.uci == "e1g1" })
    }

    @Test fun promotionAndEnPassant() {
        val start = Position.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")
        assertEquals(Position.promotions.toSet(), start.legalMoves().filter { it.from == square("a7") }.mapNotNull { it.promotion }.toSet())
        val game = Game(records = listOf("e2e4", "a7a5", "e4e5", "d7d5"))
        val before = game.current.fen
        game.push(game.current.move("e5d6"))
        assertNull(game.current[square("d5")])
        assertEquals("exd6", game.san(4))
        game.undo()
        assertEquals(before, game.current.fen)
        val pinned = Position.fromFen("k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 1")
        assertFalse(pinned.legalMoves().any { it.uci == "e5d6" })
        assertTrue(pinned.repetitionKey.endsWith("-"))
    }

    @Test fun mateStalemateAndPgn() {
        val game = Game(records = listOf("f2f3", "e7e5", "g2g4", "d8h4"))
        assertTrue(game.current.inCheck())
        assertEquals(Outcome(Color.BLACK, Ending.MATE), game.automaticOutcome())
        assertTrue(game.pgn().contains("1. f3 e5 2. g4 Qh4# 0-1"))
        assertEquals(Ending.STALEMATE, Game(Position.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")).automaticOutcome()?.reason)
        assertEquals(Ending.DEAD_POSITION, Game(Position.fromFen("7k/8/8/8/8/8/8/1BK5 w - - 0 1")).automaticOutcome()?.reason)
    }

    @Test fun drawClaimsAndAutomaticDraws() {
        val cycle = listOf("g1f3", "g8f6", "f3g1", "f6g8")
        val twice = Game(records = cycle + cycle)
        assertEquals(Ending.THREEFOLD, twice.claimableDraw()?.reason)
        assertNull(twice.automaticOutcome())
        assertEquals(Ending.FIVEFOLD, Game(records = List(4) { cycle }.flatten()).automaticOutcome()?.reason)
        val fifty = Game(Position.fromFen("7k/8/8/8/8/8/R7/2K5 w - - 99 51"))
        assertEquals(Ending.FIFTY, fifty.claimableDraw(fifty.current.move("a2a3"))?.reason)
        assertEquals(Ending.SEVENTY_FIVE, Game(Position.fromFen("7k/8/8/8/8/8/R7/2K5 w - - 150 76")).automaticOutcome()?.reason)
    }

    @Test fun pgnRoundTripAndMainLine() {
        val text = "[Result \"1-0\"]\n\n1.e4 {центр} e5 (1... c5 (1...c6)) 2.Nf3 Nc6 \$1 3.Bb5 1-0"
        val parsed = Pgn.read(text)
        assertEquals("1-0", parsed.result)
        assertEquals(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5"), parsed.game.history().map { it.uci })
        assertEquals(parsed.game.current.fen, Pgn.read(parsed.game.pgn()).game.current.fen)
    }

    @Test fun ambiguousSanAndIllegalMoves() {
        val board = Position.fromFen("7k/8/8/8/8/2N1N3/8/4K3 w - - 0 1")
        assertEquals("Ncd5", board.san(board.move("c3d5")))
        assertThrows(IllegalArgumentException::class.java) { Position.fromFen().move("e2e5") }
        assertEquals(Position.START, Position.fromFen().fen)
    }
}
