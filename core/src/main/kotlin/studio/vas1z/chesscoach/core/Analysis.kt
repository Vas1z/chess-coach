package studio.vas1z.chesscoach.core

import kotlin.math.exp

sealed interface Score {
    data class Centipawns(val value: Int) : Score
    data class Mate(val moves: Int) : Score

    fun opposite(): Score = when (this) {
        is Centipawns -> Centipawns(-value)
        is Mate -> Mate(-moves)
    }

    fun chance(): Double = when (this) {
        is Centipawns -> 1.0 / (1.0 + exp(-value / 260.0))
        is Mate -> if (moves > 0) 1.0 else 0.0
    }

    fun display(): String = when (this) {
        is Centipawns -> java.lang.String.format(java.util.Locale.forLanguageTag("ru"), "%+.2f", value / 100.0)
        is Mate -> if (moves == 0) "Мат" else "Мат ${if (moves > 0) "+" else "−"}${kotlin.math.abs(moves)}"
    }
}

data class Line(val rank: Int, val depth: Int, val score: Score, val pv: List<String>, val bounded: Boolean = false)
data class SearchResult(val version: Long, val fen: String, val bestMove: String?, val lines: List<Line>)

object Uci {
    fun parseInfo(message: String): Line? {
        val tokens = message.trim().split(Regex("\\s+"))
        if (tokens.firstOrNull() != "info" || tokens.getOrNull(1) == "string") return null
        fun after(key: String) = tokens.indexOf(key).takeIf { it >= 0 }?.let { tokens.getOrNull(it + 1) }
        val depth = after("depth")?.toIntOrNull() ?: return null
        val scoreIndex = tokens.indexOf("score")
        if (scoreIndex < 0) return null
        val amount = tokens.getOrNull(scoreIndex + 2)?.toIntOrNull() ?: return null
        val score = when (tokens.getOrNull(scoreIndex + 1)) {
            "cp" -> Score.Centipawns(amount)
            "mate" -> Score.Mate(amount)
            else -> return null
        }
        val index = tokens.indexOf("pv")
        if (index < 0) return null
        val pv = tokens.drop(index + 1).takeWhile { it.matches(movePattern) }
        if (pv.isEmpty()) return null
        val rank = after("multipv")?.toIntOrNull() ?: 1
        if (rank < 1 || depth < 1) return null
        return Line(rank, depth, score, pv, "lowerbound" in tokens || "upperbound" in tokens)
    }

    fun legalVariation(start: Position, pv: List<String>): List<Move> = buildList {
        var current = start
        for (uci in pv) {
            val move = current.legalMoves().firstOrNull { it.uci == uci } ?: break
            add(move)
            current = current.play(move)
        }
    }

    private val movePattern = Regex("[a-h][1-8][a-h][1-8][qrbn]?")
}

enum class Quality(val label: String) {
    BRILLIANT("Блестящий ход"), BEST("Лучший ход"), EXCELLENT("Отличный ход"), GOOD("Хороший ход"),
    INACCURACY("Неточность"), MISTAKE("Ошибка"), BLUNDER("Грубая ошибка"), MISSED_WIN("Упущенная победа");
    val error get() = this in listOf(MISTAKE, BLUNDER, MISSED_WIN)
}

data class MoveAssessment(
    val quality: Quality?,
    val best: Line?,
    val actual: Line?,
    val probabilityLoss: Double,
    val complexity: Double,
    val preliminary: Boolean,
)

fun reusablePlayedLine(lines: List<Line>, move: Move): Line? {
    val best = lines.minByOrNull { it.rank } ?: return null
    if (best.bounded || best.depth < 8) return null
    return lines.firstOrNull {
        !it.bounded && it.depth >= 8 && kotlin.math.abs(best.depth - it.depth) <= 4 && it.pv.firstOrNull() == move.uci
    }
}

object MoveAnalyzer {
    fun assess(before: Position, move: Move, candidates: List<Line>, played: Line?): MoveAssessment {
        val legal = before.legalMoves()
        val best = candidates.sortedBy { it.rank }.firstOrNull { line -> legal.any { it.uci == line.pv.firstOrNull() } }
        val actual = played?.takeIf { it.pv.firstOrNull() == move.uci }
        val preliminary = best == null || actual == null || best.depth < 8 || actual.depth < 8 ||
            best.bounded || actual.bounded || kotlin.math.abs(best.depth - actual.depth) > 4
        val loss = if (best == null || actual == null) 0.0 else (best.score.chance() - actual.score.chance()).coerceAtLeast(0.0)
        val spread = candidates.getOrNull(1)?.let { second ->
            ((best?.score?.chance() ?: 0.5) - second.score.chance()).coerceIn(0.0, 1.0)
        } ?: 0.0
        val complexity = ((legal.size / 60.0).coerceAtMost(0.65) + spread).coerceAtMost(1.0)
        val quality = if (preliminary) null else when {
            best.pv.first() == move.uci -> Quality.BEST
            best.score is Score.Mate && best.score.moves > 0 && (actual.score !is Score.Mate || actual.score.moves <= 0) &&
                actual.score.chance() < 0.94 -> Quality.MISSED_WIN
            best.score.chance() > 0.93 && actual.score.chance() < 0.58 -> Quality.MISSED_WIN
            loss < 0.025 -> Quality.EXCELLENT
            loss < 0.07 -> Quality.GOOD
            loss < 0.14 -> Quality.INACCURACY
            loss < 0.27 -> Quality.MISTAKE
            else -> Quality.BLUNDER
        }
        return MoveAssessment(quality, best, actual, loss, complexity, preliminary)
    }
}
