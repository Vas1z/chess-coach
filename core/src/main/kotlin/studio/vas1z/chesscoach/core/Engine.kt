package studio.vas1z.chesscoach.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.IOException
import kotlin.math.exp
import kotlin.random.Random

data class Budget(val depth: Int, val millis: Int, val nodes: Int, val hash: Int = 16, val threads: Int = 1) {
    init { require(depth in 1..64 && millis in 1..30_000 && nodes > 0 && hash in 1..256 && threads in 1..8) }
}

data class Strength(val elo: Int?, val skill: Int, val budget: Budget, val alternatives: Int)

object Bot {
    fun strength(rating: Int, base: Budget): Strength {
        val fixed = rating.coerceIn(0, 3000)
        val elo = fixed.takeIf { it in 1320..3000 }?.let { 1320 + ((it - 1320) * 0.96).toInt() }
        val skill = if (elo != null) 20 else (fixed / 115).coerceIn(0, 11)
        val depth = minOf(base.depth, 6 + fixed / 220)
        val budget = base.copy(depth = depth, nodes = minOf(base.nodes, 12_000 + fixed * 240))
        return Strength(elo, skill, budget, if (elo == null) 6 else 1)
    }

    fun select(position: Position, rating: Int, result: SearchResult, random: Random = Random.Default): Move? {
        val legal = position.legalMoves().associateBy { it.uci }
        if (rating >= 1320) return legal[result.bestMove]
        val candidates = result.lines.filterNot { it.bounded }.mapNotNull { line ->
            legal[line.pv.firstOrNull()]?.let { it to line.score }
        }.distinctBy { it.first }
        if (candidates.isEmpty()) return legal[result.bestMove]
        val best = candidates.maxOf { it.second.chance() }
        val temperature = 0.055 + (1320 - rating.coerceIn(0, 1320)) / 5000.0
        val weighted = candidates.map { (move, score) ->
            val attacker = requireNotNull(position[move.from])
            val captured = position[move.to]?.kind?.value ?: 0
            val after = position.play(move)
            val forcing = (if (after.inCheck()) 0.24 else 0.0) + (captured / 1100.0).coerceAtMost(0.65)
            val develops = attacker.kind in listOf(Kind.BISHOP, Kind.KNIGHT) &&
                rank(move.from) == if (position.turn == Color.WHITE) 0 else 7
            val familiar = if (develops) 0.2 else 0.0
            move to exp((score.chance() - best) / temperature + forcing + familiar)
        }
        var threshold = random.nextDouble() * weighted.sumOf { it.second }
        for ((move, weight) in weighted) {
            threshold -= weight
            if (threshold <= 0) return move
        }
        return weighted.last().first
    }
}

class Stockfish(
    private val executable: String,
    private val evaluationFile: (suspend () -> String)? = null,
) : Closeable {
    private val lock = Mutex()
    @Volatile private var session: Session? = null
    @Volatile private var closed = false

    suspend fun search(
        position: Position,
        version: Long,
        budget: Budget,
        multiPv: Int = 1,
        only: Move? = null,
        strength: Strength? = null,
        startFen: String? = null,
        history: List<Move> = emptyList(),
    ): SearchResult = lock.withLock {
        require(multiPv in 1..12)
        require(only == null || only in position.legalMoves())
        val positionCommand = if (startFen != null) {
            val root = Position.fromFen(startFen)
            val suffix = history.joinToString(" ") { it.uci }
            "position fen ${root.fen}" + if (suffix.isEmpty()) "" else " moves $suffix"
        } else "position fen ${position.fen}"
        withContext(Dispatchers.IO) {
            check(!closed) { "Движок закрыт" }
            val network = if (session == null) evaluationFile?.invoke() else null
            for (attempt in 0..1) {
                try {
                    val startupAllowance = if (session == null) 25_000L else 6_000L
                    return@withContext withTimeout(budget.millis + startupAllowance) {
                        val active = session ?: start(network ?: evaluationFile?.invoke()).also { session = it }
                        active.option("Threads", budget.threads.toString())
                        active.option("Hash", budget.hash.toString())
                        active.option("MultiPV", multiPv.toString())
                        active.option("UCI_LimitStrength", (strength?.elo != null).toString())
                        if (strength?.elo != null) active.option("UCI_Elo", strength.elo.toString())
                        active.option("Skill Level", (strength?.skill ?: 20).toString())
                        active.send("isready")
                        active.until("readyok")
                        active.send(positionCommand)
                        val restriction = only?.let { " searchmoves ${it.uci}" }.orEmpty()
                        active.send("go depth ${budget.depth} movetime ${budget.millis} nodes ${budget.nodes}$restriction")
                        val lines = mutableMapOf<Int, Line>()
                        while (true) {
                            val message = active.read()
                            if (message.startsWith("bestmove ")) {
                                val legal = position.legalMoves().mapTo(mutableSetOf()) { it.uci }
                                val best = message.split(' ').getOrNull(1)?.takeIf { it in legal }
                                if (best == null && legal.isNotEmpty()) throw IOException("Некорректный ответ Stockfish")
                                return@withTimeout SearchResult(version, position.fen, best,
                                    lines.values.sortedBy { it.rank }.filter { it.pv.firstOrNull() in legal })
                            }
                            Uci.parseInfo(message)?.let { incoming ->
                                val previous = lines[incoming.rank]
                                if (previous == null || incoming.depth >= previous.depth && !incoming.bounded) {
                                    lines[incoming.rank] = incoming
                                }
                            }
                        }
                        @Suppress("UNREACHABLE_CODE")
                        error("Stockfish завершился")
                    }
                } catch (failure: TimeoutCancellationException) {
                    reset()
                    if (attempt == 1) throw IOException("Stockfish не завершил поиск вовремя", failure)
                } catch (failure: CancellationException) {
                    reset()
                    throw failure
                } catch (failure: IOException) {
                    reset()
                    if (attempt == 1) throw failure
                }
            }
            error("Не удалось запустить Stockfish")
        }
    }

    private suspend fun start(network: String?): Session {
        val process = ProcessBuilder(executable).redirectErrorStream(true).start()
        val starting = Session(process)
        try {
            starting.send("uci")
            starting.until("uciok")
            network?.let { starting.send("setoption name EvalFile value $it") }
        } catch (failure: Exception) {
            starting.close()
            throw failure
        }
        return starting
    }

    private fun reset() {
        session?.close()
        session = null
    }

    override fun close() {
        closed = true
        reset()
    }

    private class Session(private val process: Process) : Closeable {
        private val writer = process.outputStream.bufferedWriter()
        private val lines = Channel<String>(256)
        private val options = mutableMapOf<String, String>()
        private val job = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (true) lines.send(reader.readLine() ?: break)
                }
                lines.close()
            } catch (failure: Exception) {
                lines.close(failure)
            }
        }

        fun send(command: String) {
            writer.write(command)
            writer.newLine()
            writer.flush()
        }

        fun option(name: String, value: String) {
            if (options[name] == value) return
            send("setoption name $name value $value")
            options[name] = value
        }

        suspend fun read(): String {
            val result = lines.receiveCatching()
            return result.getOrNull() ?: throw IOException("Процесс Stockfish прекращён", result.exceptionOrNull())
        }

        suspend fun until(expected: String) {
            while (read() != expected) { /* пропускаем служебные строки */ }
        }

        override fun close() {
            process.destroyForcibly()
            job.cancel()
            lines.cancel()
        }
    }
}
