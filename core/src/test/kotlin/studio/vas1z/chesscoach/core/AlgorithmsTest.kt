package studio.vas1z.chesscoach.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow
import kotlin.random.Random

class AlgorithmsTest {
    @Test fun parsesMultiPvAndMate() {
        val line = Uci.parseInfo("info depth 14 seldepth 16 multipv 2 score mate -4 nodes 300 pv e2e4 g8f6")!!
        assertEquals(2, line.rank)
        assertEquals(Score.Mate(-4), line.score)
        assertEquals(Score.Mate(4), line.score.opposite())
        assertEquals(2, Uci.legalVariation(Position.fromFen(), line.pv + "a8a6").size)
        assertNull(Uci.parseInfo("info string pv e2e4 score cp 10"))
    }

    @Test fun clampAndAssistanceRules() {
        val evidence = List(25) { Evidence(0.01, 0.8, false, false) }
        val winning = RatingInput(1300, 1300, 0, 1.0, evidence, 25, false, false)
        val full = RatingModel.update(winning)
        assertTrue(full.delta in 1..38)
        val replayed = RatingModel.update(winning.copy(compromisedTurns = winning.playedTurns))
        assertTrue(replayed.delta < full.delta)
        assertEquals(0, RatingModel.update(winning.copy(initialAttempts = evidence.map { it.copy(assisted = true) })).delta)
        assertTrue(RatingModel.update(winning.copy(result = 0.0)).delta < 0)
        assertEquals(3000, RatingModel.update(winning.copy(rating = 3000)).next)
        assertEquals(0, RatingModel.update(winning.copy(rating = 0, result = 0.0)).next)
        assertTrue(RatingModel.update(winning.copy(calibration = true)).delta > full.delta)
        assertEquals(0, RatingModel.update(winning.copy(playedTurns = 2, initialAttempts = emptyList(), result = 0.0, resigned = true)).delta)
    }

    @Test fun simulatedPlayersSeparateByStrength() {
        val players = listOf(350, 1050, 1800, 2550)
        val estimates = players.map { strength ->
            val random = Random(31 + strength)
            var estimate = 1000
            repeat(400) { match ->
                val expected = 1 / (1 + 10.0.pow((estimate - strength) / 500.0))
                val score = if (random.nextDouble() < expected) 1.0 else 0.0
                val loss = (1 - (0.53 + strength / 3000.0 * 0.31)) / 2.5
                val evidence = List(24) { Evidence(loss, 0.75, false, false) }
                estimate = RatingModel.update(RatingInput(estimate, estimate, match, score, evidence, 24, match < 3, false)).next
            }
            estimate
        }
        println("ChessCoach rating simulation: ${players.zip(estimates)}")
        assertTrue(estimates.zipWithNext().all { (lower, higher) -> higher - lower >= 230 })
        assertTrue(players.zip(estimates).all { (actual, estimated) -> kotlin.math.abs(actual - estimated) < 280 })
    }
}
