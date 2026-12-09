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
