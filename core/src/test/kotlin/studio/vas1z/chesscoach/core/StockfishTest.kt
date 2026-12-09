package studio.vas1z.chesscoach.core

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StockfishTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun processRestartsAfterCrashAndCancellation() = runBlocking {
        val marker = File(temp.root, "started")
        val fake = temp.newFile("uci.sh")
        fake.writeText("""
            #!/bin/sh
            while IFS= read -r command; do
                case "${'$'}command" in
                    uci)
                        if [ ! -f '$marker' ]; then
                            touch '$marker'
                            exit 1
                        fi
                        echo uciok
                        ;;
                    isready) echo readyok ;;
                    go*"searchmoves a2a3") read -r waiting ;;
                    go*)
                        echo 'info depth 10 multipv 1 score cp 29 nodes 200 pv e2e4 e7e5'
                        echo 'info depth 10 multipv 2 score mate -4 nodes 200 pv d2d4 d7d5'
                        echo 'bestmove e2e4'
                        ;;
                esac
            done
        """.trimIndent())
        check(fake.setExecutable(true))
        val position = Position.fromFen()
        val budget = Budget(12, 300, 30_000)
        Stockfish(fake.absolutePath).use { engine ->
            val first = engine.search(position, 16, budget, 2)
            assertEquals(16L, first.version)
            assertEquals(position.fen, first.fen)
            assertEquals(Score.Mate(-4), first.lines[1].score)
            val cancelled = launch { engine.search(position, 17, budget, only = position.move("a2a3")) }
            delay(150)
            cancelled.cancelAndJoin()
            val recovered = engine.search(position, 18, budget)
            assertEquals("e2e4", recovered.bestMove)
            assertEquals(18L, recovered.version)
        }
    }

    @Test fun realHostEngineWhenConfigured() = runBlocking {
        val executable = System.getenv("CHESSCOACH_STOCKFISH_TEST")
        if (executable != null) {
            val network = requireNotNull(System.getenv("CHESSCOACH_NNUE_TEST"))
            val position = Position.fromFen()
            Stockfish(executable) { network }.use { engine ->
                val budget = Budget(11, 700, 200_000)
                val started = System.nanoTime()
                val initial = engine.search(position, 1, budget, 3)
                val initialMs = (System.nanoTime() - started) / 1_000_000
                assertTrue(initial.lines.size >= 2)
                assertTrue(position.legalMoves().any { it.uci == initial.bestMove })
                val startedWarm = System.nanoTime()
                val actual = engine.search(position, 2, budget, 1, position.move("a2a3"))
                val warmMs = (System.nanoTime() - startedWarm) / 1_000_000
                assertEquals("a2a3", actual.bestMove)
                assertEquals("a2a3", actual.lines.first().pv.first())
                println("Stockfish Linux startup and first search: ${initialMs} ms; warm restricted search: ${warmMs} ms")
            }
        }
    }
}
