package studio.vas1z.chesscoach.core

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Level(val title: String) {
    NOVICE("Новичок"), BEGINNER("Начинающий"), AMATEUR("Любитель"), CLUB("Уверенный игрок"),
    ADVANCED("Продвинутый"), EXPERIENCED("Опытный"), EXPERT("Эксперт"), MASTER("Высший внутренний уровень");
    companion object { fun forRating(rating: Int) = entries[(rating.coerceIn(0, 3000) / 400)] }
}

data class Evidence(
    val probabilityLoss: Double,
    val complexity: Double,
    val assisted: Boolean,
    val preliminary: Boolean,
) {
    val accuracy get() = (1 - 2.5 * probabilityLoss).coerceIn(0.0, 1.0)
}

data class RatingInput(
    val rating: Int,
    val opponent: Int,
    val previousGames: Int,
    val result: Double,
    val initialAttempts: List<Evidence>,
    val playedTurns: Int,
    val calibration: Boolean,
    val resigned: Boolean,
    val compromisedTurns: Int = 0,
)

data class RatingChange(val previous: Int, val next: Int, val confidence: Double) {
    val delta get() = next - previous
}

object RatingModel {
    fun update(input: RatingInput): RatingChange {
        require(input.rating in 0..3000 && input.opponent in 0..3000 && input.result in 0.0..1.0)
        require(input.playedTurns >= 0 && input.compromisedTurns >= 0)
        val expected = 1.0 / (1.0 + 10.0.pow((input.opponent - input.rating) / 500.0))
        val independent = input.initialAttempts.filterNot { it.assisted || it.preliminary }
        val weights = independent.map { 0.4 + it.complexity.coerceIn(0.0, 1.0) * 0.6 }
        val quality = if (weights.isEmpty()) 0.0 else {
            independent.zip(weights).sumOf { (evidence, weight) -> evidence.accuracy * weight } / weights.sum()
        }
        val length = (input.playedTurns / 18.0).coerceIn(0.0, 1.0)
        val independentFraction = independent.size.toDouble() / maxOf(1, input.playedTurns, input.initialAttempts.size)
        val qualityWeight = (weights.sum() / 12).coerceIn(0.0, 1.0) * independentFraction.coerceIn(0.0, 1.0)
        val k = if (input.calibration) 190.0 else 56.0 / sqrt(1 + input.previousGames.coerceAtLeast(0) / 12.0)
        val outcomeWeight = when {
            input.resigned && input.playedTurns < 5 -> 0.0
            input.result > expected -> {
                val unaidedFinish = (input.playedTurns - input.compromisedTurns).coerceIn(0, input.playedTurns)
                val eligibleFraction = unaidedFinish.toDouble() / maxOf(1, input.playedTurns)
                length * minOf(independentFraction, eligibleFraction).coerceIn(0.0, 1.0)
            }
            else -> length
        }
        val signal = (input.result - expected) * outcomeWeight
        val expectedQuality = 0.53 + input.rating / 3000.0 * 0.31
        val qualitySignal = ((quality - expectedQuality) * 0.33 * qualityWeight).let {
            if (input.result == 0.0) minOf(0.0, it) else it
        }
        val cap = if (input.calibration) 170 else 38
        val delta = (k * (signal + qualitySignal)).roundToInt().coerceIn(-cap, cap)
        val confidence = (1 - 1 / sqrt(1 + (input.previousGames + 1) * 0.20 + qualityWeight * length))
        return RatingChange(input.rating, (input.rating + delta).coerceIn(0, 3000), confidence)
    }
}
