package studio.vas1z.chesscoach.core

import org.junit.Assert.*
import org.junit.Test

class CoachTest {
    private val pending = MoveAssessment(null, null, null, 0.0, 0.0, true)

    @Test fun boardMotifsRequireConcreteGeometry() {
        val fixtures = listOf(
            Triple("8/2q3k1/8/8/3N4/8/8/K7 w - - 0 1", "d4e6", Motif.FORK),
            Triple("4k3/4n3/8/8/8/8/3R4/K7 w - - 0 1", "d2e2", Motif.PIN),
            Triple("8/8/5r2/8/3k4/B7/8/7K w - - 0 1", "a3b2", Motif.SKEWER),
            Triple("4q2k/8/8/8/4N3/8/4R3/K7 w - - 0 1", "e4f6", Motif.DISCOVERY),
            Triple("4k3/8/8/8/4B3/8/4R3/6K1 w - - 0 1", "e4b7", Motif.DISCOVERED_CHECK),
            Triple("4k3/8/8/8/4B3/8/4R3/6K1 w - - 0 1", "e4g6", Motif.DOUBLE_CHECK),
            Triple(Position.START, "g1f3", Motif.DEVELOPMENT),
            Triple(Position.START, "e2e4", Motif.CENTER),
            Triple("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", "e1g1", Motif.CASTLE),
            Triple("4k3/8/8/p1p3p1/P1P3P1/8/8/R3K3 w - - 0 1", "a1b1", Motif.OPEN_FILE),
            Triple("4k3/pp3p2/8/8/8/8/8/3RK3 w - - 0 1", "d1d7", Motif.ROOK_ACTIVITY),
            Triple("8/8/7k/4P3/2K5/8/p7/8 w - - 0 1", "e5e6", Motif.PASSED),
            Triple("8/8/4k3/8/8/4K3/7P/8 w - - 0 1", "e3e4", Motif.OPPOSITION),
        )
        for ((fen, uci, expected) in fixtures) {
            val position = Position.fromFen(fen)
            val detected = CoachEngine.detect(position, position.move(uci), emptyList(), pending)
            assertTrue("$expected: $detected", detected.any { it.motif == expected })
        }
        val clean = Position.fromFen()
        val commentary = CoachEngine.comment(clean, clean.move("a2a3"), pending, 1000)
        assertFalse(commentary.motifs.any { it in listOf(Motif.FORK, Motif.PIN, Motif.MATERIAL) })
        assertEquals("Предварительный разбор", commentary.title)
    }

    @Test fun actualCapturesAndLegalExplanation() {
        val before = Position.fromFen("4k3/8/8/8/1b6/8/R7/6K1 w - - 0 1")
        val move = before.move("a2a3")
        val best = Line(1, 13, Score.Centipawns(200), listOf("a2a8"))
        val actual = Line(1, 13, Score.Centipawns(-400), listOf("a2a3", "b4a3", "z9z8"))
        val assessment = MoveAnalyzer.assess(before, move, listOf(best), actual)
        val comment = CoachEngine.comment(before, move, assessment, 900)
        assertEquals(Quality.BLUNDER.label, comment.title)
        assertTrue(Motif.LOOSE in comment.motifs)
        assertTrue(Motif.MATERIAL in comment.motifs)
        assertEquals(listOf("a2a3", "b4a3"), comment.reply)
        assertFalse(comment.body.contains("z9z8"))
    }

    @Test fun tacticalContinuationAndPawnStructureFixtures() {
        data class Fixture(val fen: String, val notation: String, val expected: Set<Motif>,
            val assessment: MoveAssessment = pending)

        val fool = Game(records = listOf("f2f3", "e7e5")).current
        val mateFen = "7k/8/5KQ1/8/8/8/8/8 w - - 0 1"
        val forcedMate = Line(1, 16, Score.Mate(1), listOf("g6g7"))
        val greekGift = "rnbq1rk1/ppp2ppp/4pn2/3pP3/3P4/3B1N2/PPP2PPP/RNBQ1RK1 w - - 0 8"
        val giftLine = listOf("d3h7", "g8h7", "f3g5", "h7g8", "d1h5")
        val assessmentLine = Line(1, 18, Score.Centipawns(600), giftLine)
        val cases = listOf(
            Fixture("7k/8/8/4r3/8/8/3q4/K2Q4 w - - 0 1", "d1h5", setOf(Motif.DOUBLE_ATTACK)),
            Fixture("6k1/4n3/8/4rn2/1B6/4p3/8/5RK1 w - - 0 1", "f1f5 e5f5 b4e7",
                setOf(Motif.DEFLECTION, Motif.OVERLOAD)),
            Fixture("7k/8/3r4/5q2/3n4/2B5/8/5RK1 w - - 0 1", "c3d4 d6d4 f1f5", setOf(Motif.REMOVAL)),
            Fixture("6k1/8/8/8/1b6/8/RP6/4R1K1 w - - 0 1", "a2a3 b4a3 e1e8 g8h7 b2a3",
                setOf(Motif.INTERMEZZO)),
            Fixture(mateFen, "g6g7", setOf(Motif.MATE_THREAT),
                MoveAssessment(Quality.BEST, forcedMate, forcedMate, 0.0, 0.5, false)),
            Fixture(mateFen, "g6g5", setOf(Motif.MISSED_MATE),
                MoveAssessment(Quality.MISSED_WIN, forcedMate, Line(1, 15, Score.Centipawns(230), listOf("g6g5")), 0.2, 0.5, false)),
            Fixture(greekGift, giftLine.joinToString(" "), setOf(Motif.SACRIFICE),
                MoveAssessment(Quality.BEST, assessmentLine, assessmentLine, 0.0, 0.7, false)),
            Fixture("4k3/8/8/8/4p3/8/8/3Q2K1 w - - 0 3", "d1d3", setOf(Motif.QUEEN_EARLY)),
            Fixture(fool.fen, "g2g4 d8h4", setOf(Motif.KING_SAFETY)),
            Fixture("4k3/8/2p5/3n4/4P3/8/3P4/4K3 w - - 0 1", "e4d5",
                setOf(Motif.WEAK_PAWN, Motif.DOUBLED, Motif.ISOLATED)),
            Fixture("8/8/4k3/8/8/4K3/7P/8 w - - 0 1", "e3d3", setOf(Motif.ENDGAME),
                pending.copy(quality = Quality.MISTAKE)),
        )
        for (case in cases) {
            val position = Position.fromFen(case.fen)
            val uci = case.notation.split(' ')
            val line = Uci.legalVariation(position, uci)
            assertEquals(case.notation, uci.size, line.size)
            val found = CoachEngine.detect(position, line.first(), line, case.assessment).map { it.motif }.toSet()
            assertTrue("${case.notation}: missing ${case.expected - found}", found.containsAll(case.expected))
        }
    }

    @Test fun reusesOnlyComparableUnboundedPlayedLine() {
        val start = Position.fromFen()
        val move = start.move("d2d4")
        val best = Line(1, 13, Score.Centipawns(29), listOf("e2e4"))
        val played = Line(2, 12, Score.Centipawns(22), listOf("d2d4", "d7d5"))
        assertEquals(played, reusablePlayedLine(listOf(best, played), move))
        assertNull(reusablePlayedLine(listOf(best), move))
        assertNull(reusablePlayedLine(listOf(best, played.copy(bounded = true)), move))
        assertNull(reusablePlayedLine(listOf(best, played.copy(depth = 8)), move))
        assertNull(reusablePlayedLine(listOf(best.copy(bounded = true), played), move))
    }

    @Test fun searchQualityThresholdsAndMateScores() {
        val start = Position.fromFen()
        val move = start.move("a2a3")
        val best = Line(1, 14, Score.Mate(4), listOf("e2e4"))
        val actual = Line(1, 13, Score.Centipawns(15), listOf("a2a3"))
        assertEquals(Quality.MISSED_WIN, MoveAnalyzer.assess(start, move, listOf(best), actual).quality)
        assertNull(MoveAnalyzer.assess(start, move, listOf(best), actual.copy(depth = 4)).quality)
        val winning = best.copy(score = Score.Centipawns(1600))
        val stillWinning = actual.copy(score = Score.Centipawns(1500))
        assertEquals(Quality.EXCELLENT, MoveAnalyzer.assess(start, move, listOf(winning), stillWinning).quality)
    }
}
