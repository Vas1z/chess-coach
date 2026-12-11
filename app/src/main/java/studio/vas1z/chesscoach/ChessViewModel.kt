package studio.vas1z.chesscoach

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import studio.vas1z.chesscoach.core.*
import java.io.File
import java.util.UUID

data class SessionUi(
    val match: Match? = null,
    // This game snapshot is read-only after publication to the UI.
    val game: Game? = null,
    val busy: Boolean = false,
    val detail: String? = null,
    val hint: Move? = null,
    val comment: AnalysisRow? = null,
    val rows: List<AnalysisRow> = emptyList(),
    val error: String? = null,
    val positionScore: Score? = null,
)

class ChessViewModel(private val application: Application) : AndroidViewModel(application) {
    private val database = ChessDatabase.create(application)
    private val dao = database.dao()
    private val backup = Backup(database)
    private val preferences = SettingsStore(application)
    private val stockfish = Stockfish(
        File(application.applicationInfo.nativeLibraryDir, "libstockfish.so").absolutePath,
        ::prepareNetwork,
    )

    private suspend fun prepareNetwork(): String {
        val name = "nn-1a298aa575a0.nnue"
        val directory = application.noBackupFilesDir
        val target = File(directory, name)
        application.assets.openFd(name).use { asset ->
            if (target.length() != asset.length) {
                directory.listFiles { _, file -> file.startsWith("nnue-") && file.endsWith(".part") }
                    .orEmpty().forEach { it.delete() }
                val temporary = File.createTempFile("nnue-", ".part", directory)
                try {
                    asset.createInputStream().use { input ->
                        temporary.outputStream().use { output ->
                            val source = input.channel
                            val destination = output.channel
                            var remaining = asset.length
                            var offset = asset.startOffset
                            val fallback = java.nio.ByteBuffer.allocateDirect(1024 * 1024)
                            while (remaining > 0) {
                                currentCoroutineContext().ensureActive()
                                val count = minOf(remaining, 8L * 1024 * 1024)
                                var copied = source.transferTo(offset, count, destination)
                                if (copied == 0L) {
                                    fallback.clear()
                                    fallback.limit(minOf(remaining, fallback.capacity().toLong()).toInt())
                                    val read = source.read(fallback, offset)
                                    check(read > 0) { "Архив содержит неполную сеть NNUE" }
                                    fallback.flip()
                                    while (fallback.hasRemaining()) destination.write(fallback)
                                    copied = read.toLong()
                                }
                                offset += copied
                                remaining -= copied
                            }
                        }
                    }
                    check(temporary.length() == asset.length && temporary.renameTo(target))
                } finally { temporary.delete() }
            }
        }
        return target.absolutePath
    }

    private val power = requireNotNull(application.getSystemService(PowerManager::class.java))
    val limitedDevice: Boolean = run {
        val memory = requireNotNull(application.getSystemService(ActivityManager::class.java))
        val info = ActivityManager.MemoryInfo()
        memory.getMemoryInfo(info)
        val model = Build.MODEL.uppercase(java.util.Locale.ROOT)
        val spark20c = "SPARK 20C" in model || ("TECNO".equals(Build.MANUFACTURER, ignoreCase = true) &&
            Regex("""BG7N?""").containsMatchIn(model))
        spark20c || memory.isLowRamDevice || info.totalMem in 1..4L * 1024 * 1024 * 1024
    }

    private val sharing = SharingStarted.Eagerly
    private val whileScreenOpen = SharingStarted.WhileSubscribed(5_000)
    val profile = dao.profileFlow().stateIn(viewModelScope, sharing, null)
    val settings = preferences.data.stateIn(viewModelScope, sharing, Settings())
    val matches = dao.matchesFlow().stateIn(viewModelScope, sharing, emptyList())
    val solved = dao.solvedFlow().stateIn(viewModelScope, sharing, emptyList())
    val analyses = dao.analysesFlow().stateIn(viewModelScope, whileScreenOpen, emptyList())
    val attempts = dao.attemptsFlow().stateIn(viewModelScope, whileScreenOpen, emptyList())
    val hints = dao.hintsFlow().stateIn(viewModelScope, whileScreenOpen, emptyList())
    private val _session = MutableStateFlow(SessionUi())
    val session = _session.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private var gate: Job? = null
    private var search: Job? = null
    private var generation = 0L
    private var foreground = true

    init {
        viewModelScope.launch {
            database.withTransaction {
                if (dao.profile() == null) dao.save(Profile())
            }
        }
    }

    private fun mutate(block: suspend () -> Unit) {
        if (gate?.isActive == true) return
        gate = viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _message.value = e.localizedMessage ?: "Действие не выполнено" }
        }
    }

    fun clearMessage() { _message.value = null }
    fun introduce() = mutate { dao.save((dao.profile() ?: Profile()).copy(introduced = true)) }
    fun updateSettings(value: Settings) = mutate { preferences.write(value) }
    fun taskSolved(id: String, lesson: String) = mutate { dao.save(Solved(id, lesson, System.currentTimeMillis())) }

    fun begin(calibration: Boolean, navigate: (String) -> Unit) = mutate {
        val match = database.withTransaction {
            val saved = dao.matches()
            val existing = saved.firstOrNull { it.ending == null }
            if (existing != null) {
                if (existing.calibration != calibration) {
                    _message.value = "Сначала закончи текущую партию."
                    return@withTransaction null
                }
                return@withTransaction existing
            }
            val pending = saved.firstOrNull { !it.rated && it.ending != null }
            if (pending != null) return@withTransaction pending
            val player = dao.profile() ?: Profile()
            if (calibration && player.calibration >= 3) return@withTransaction null
            val color = if ((if (calibration) player.calibration else player.games) % 2 == 0) Color.WHITE else Color.BLACK
            val rating = if (calibration) player.calibrationRating else player.rating
            Match(UUID.randomUUID().toString(), System.currentTimeMillis(), calibration, color.name, rating).also { dao.save(it) }
        }
        if (match != null) navigate(match.id)
    }

    fun open(id: String) {
        stopSearch()
        _session.value = SessionUi()
        startSearch { token ->
            val match = dao.match(id) ?: return@startSearch
            display(match)
            progress(match, token)
        }
    }

    fun leave(id: String) {
        if (_session.value.match?.id != id) return
        stopSearch()
        _session.value = SessionUi()
    }

    fun foreground(active: Boolean) {
        foreground = active
        if (!active) stopSearch()
        else _session.value.match?.let { match -> open(match.id) }
    }

    private fun stopSearch() {
        generation++
        search?.cancel()
        search = null
        _session.update { it.copy(busy = false, detail = null) }
    }

    private fun startSearch(block: suspend (Long) -> Unit) {
        if (!foreground) return
        val token = ++generation
        search?.cancel()
        search = viewModelScope.launch {
            _session.update { it.copy(busy = true, error = null) }
            try { block(token) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) {
                Log.w("ChessCoach", "Ошибка локального анализа", e)
                if (token == generation) _session.update { it.copy(error = "Анализ прерван. Можно повторить вычисление.") }
            } finally {
                if (token == generation) _session.update { it.copy(busy = false, detail = null) }
            }
        }
    }

    fun retry() { _session.value.match?.let { open(it.id) } }

    fun play(move: Move) = mutate {
        val current = _session.value
        val match = current.match ?: return@mutate
        if (current.busy || match.ending != null) return@mutate
        val (ply, fen, updated) = withContext(Dispatchers.Default) {
            val game = match.game()
            if (game.current.turn != match.playerColor || move !in game.current.legalMoves()) return@withContext null
            val ply = game.size
            val fen = game.current.fen
            game.push(move)
            val outcome = game.automaticOutcome()
            Triple(ply, fen, match.copy(records = game.history().joinToString(" ") { it.uci }, ending = outcome?.reason?.name,
                winner = outcome?.winner?.name))
        } ?: return@mutate
        database.withTransaction {
            val assisted = dao.hint(match.id, ply) != null
            dao.remember(Attempt(match.id, ply, fen, move.uci, assisted))
            dao.save(updated)
        }
        display(updated)
        startSearch { progress(updated, it) }
    }

    fun undo() = mutate {
        val current = _session.value
        val match = current.match ?: return@mutate
        val previous = current.game ?: return@mutate
        if (match.calibration || match.ending != null ||
            (0 until previous.size).none { previous.position(it).turn == match.playerColor }) return@mutate
        stopSearch()
        val game = withContext(Dispatchers.Default) {
            match.game().apply { do { undo() } while (size > 0 && this.current.turn != match.playerColor) }
        }
        val revised = match.copy(records = game.history().joinToString(" ") { it.uci })
        dao.save(revised)
        display(revised)
        startSearch { token ->
            val evaluation = analyze(game, game.size, token, budget(quick = true), 1)
            ensureVersion(token)
            _session.update { it.copy(positionScore = evaluation.lines.firstOrNull()?.score) }
        }
    }

    fun end(resigned: Boolean, prospective: Move? = null) = mutate {
        val current = _session.value
        val match = current.match ?: return@mutate
        if (match.ending != null) return@mutate
        val outcome = if (resigned) Outcome(match.playerColor.other, Ending.RESIGNATION)
            else withContext(Dispatchers.Default) { current.game?.claimableDraw(prospective) }
        if (outcome == null) return@mutate
        stopSearch()
        val revised = match.copy(ending = outcome.reason.name, winner = outcome.winner?.name)
        dao.save(revised)
        display(revised)
        startSearch { progress(revised, it) }
    }

    fun hint(level: Int) {
        val ui = _session.value
        val match = ui.match ?: return
        val game = ui.game ?: return
        if (ui.busy || match.calibration || match.ending != null || game.current.turn != match.playerColor || level !in 1..3) return
        startSearch { token ->
            val result = analyze(game, game.size, token, budget(quick = true), 1)
            val move = result.bestMove?.let(game.current::move) ?: return@startSearch
            if (generation != token) return@startSearch
            database.withTransaction {
                val previous = dao.hint(match.id, game.size)
                dao.save(HintRow(match.id, game.size, (previous?.uses ?: 0) + 1, maxOf(previous?.highest ?: 0, level)))
            }
            val piece = requireNotNull(game.current[move.from])
            val direction = when {
                game.current.inCheck() -> "Сначала выведи короля из-под шаха."
                game.current.play(move).inCheck() -> "Поищи шахи и посчитай ответы соперника."
                game.current[move.to] != null -> "Проверь, какое взятие можно сделать и как ответит соперник."
                game.current.fullmove <= 10 -> "Проверь развитие фигур и влияние на центральные поля."
                else -> "Оцени, какие фигуры можно активизировать и сохранить защищёнными."
            }
            _session.update {
                it.copy(hint = move.takeIf { level == 3 }, detail = null, comment = AnalysisRow(
                    match.id, game.size, "", game.current.fen, "Подсказка",
                    when (level) {
                        1 -> direction
                        2 -> "Обрати внимание на фигуру «${CoachEngine.name(piece.kind)}» на поле ${squareName(move.from)}."
                        else -> "Рекомендованный ход — ${game.current.san(move)}."
                    }, "", "", "", "", null, 0.0, 0.0, false))
            }
        }
    }

    private suspend fun display(match: Match) {
        val token = generation
        val rows = dao.analysis(match.id)
        val current = _session.value
        val (game, valid, last) = withContext(Dispatchers.Default) {
            val game = current.game?.takeIf { current.match?.id == match.id && current.match.records == match.records }
                ?: match.game()
            val valid = rows.filter { it.ply in 0 until game.size && game.moveAt(it.ply).uci == it.move && game.position(it.ply).fen == it.fen }
            Triple(game, valid, valid.lastOrNull { game.position(it.ply).turn == match.playerColor })
        }
        ensureVersion(token)
        _session.update {
            it.copy(match = match, game = game, comment = last, hint = null, rows = valid,
                positionScore = if (it.match?.records == match.records) it.positionScore else null)
        }
    }

    private suspend fun progress(match: Match, token: Long) {
        val game = withContext(Dispatchers.Default) { match.game() }
        val rows = dao.analysis(match.id).toMutableList()
        if (match.ending != null) {
            val initial = dao.attempts(match.id)
            for ((index, attempt) in initial.withIndex()) {
                ensureVersion(token)
                if (rows.none { it.matches(attempt.ply, attempt.move, attempt.fen) }) {
                    _session.update { it.copy(detail = "Оценка самостоятельных ходов · ${index + 1} из ${initial.size}") }
                    val before = Position.fromFen(attempt.fen)
                    val historical = game.history()
                    val atPly = attempt.ply in 0..game.size && game.position(attempt.ply).fen == attempt.fen
                    val row = assess(match, before, before.move(attempt.move), attempt.ply,
                        if (atPly) historical.take(attempt.ply) else null, token, rows)
                    dao.save(row)
                    rows.add(row)
                }
            }
            finish(match, rows, initial)
            display(dao.match(match.id) ?: match)
            for ((ply, move) in game.history().withIndex()) {
                ensureVersion(token)
                val before = game.position(ply)
                if (rows.any { it.matches(ply, move.uci, before.fen) }) continue
                _session.update { it.copy(detail = "Разбор партии · ход ${ply + 1} из ${game.size}") }
                val row = assess(match, before, move, ply, game.history().take(ply), token, rows)
                dao.save(row)
                rows.add(row)
                display(dao.match(match.id) ?: match)
            }
            return
        }

        val lastPly = game.size - 1
        if (!match.calibration && lastPly >= 0 && game.current.turn != match.playerColor) {
            val before = game.position(lastPly)
            val move = game.moveAt(lastPly)
            if (rows.none { it.matches(lastPly, move.uci, before.fen) }) {
                _session.update { it.copy(detail = "Тренер рассматривает варианты") }
                val row = assess(match, before, move, lastPly, game.history().take(lastPly), token, rows, interactive = true)
                dao.save(row)
                display(match)
            }
        }
        if (game.current.turn == match.playerColor) return
        _session.update { it.copy(detail = "Бот выбирает ход") }
        val strength = Bot.strength(match.opponent, budget(quick = true))
        val alternatives = if (conserveResources()) minOf(strength.alternatives, 3) else strength.alternatives
        val result = stockfish.search(game.current, token, strength.budget, alternatives, strength = strength,
            startFen = game.position(0).fen, history = game.history())
        val updated = withContext(Dispatchers.Default) {
            val answer = Bot.select(game.current, match.opponent, result, kotlin.random.Random(match.id.hashCode() xor game.size))
                ?: error("Движок не вернул легальный ход")
            game.push(answer)
            val outcome = game.automaticOutcome() ?: game.claimableDraw()
            match.copy(records = game.history().joinToString(" ") { it.uci }, ending = outcome?.reason?.name,
                winner = outcome?.winner?.name)
        }
        ensureVersion(token)
        dao.save(updated)
        display(updated)
        if (updated.ending != null) progress(updated, token)
    }

    private suspend fun finish(match: Match, rows: List<AnalysisRow>, attempts: List<Attempt>) = database.withTransaction {
        val latest = dao.match(match.id) ?: return@withTransaction
        val outcome = latest.outcome() ?: return@withTransaction
        if (latest.rated) return@withTransaction
        val player = dao.profile() ?: Profile()
        val own = attempts.mapNotNull { attempt ->
            rows.firstOrNull { it.matches(attempt.ply, attempt.move, attempt.fen) }?.let {
                Evidence(it.loss, it.complexity, attempt.assisted, it.preliminary)
            }
        }
        val score = when (outcome.winner) { null -> 0.5; latest.playerColor -> 1.0; else -> 0.0 }
        val finalGame = latest.game()
        val finalMoves = finalGame.history()
        val ownTurns = finalMoves.indices.filter { finalGame.position(it).turn == latest.playerColor }
        val byPly = attempts.associateBy { it.ply }
        val compromisedTurns = ownTurns.count { ply ->
            val original = byPly[ply]
            original == null || original.fen != finalGame.position(ply).fen ||
                original.move != finalMoves[ply].uci || dao.hint(latest.id, ply) != null
        }
        val input = RatingInput(if (latest.calibration) player.calibrationRating else player.rating, latest.opponent, player.games,
            score, own, ownTurns.size, latest.calibration, outcome.reason == Ending.RESIGNATION, compromisedTurns)
        val update = RatingModel.update(input)
        val calibrationGames = minOf(3, player.calibration + if (latest.calibration) 1 else 0)
        val rating = if (!latest.calibration || calibrationGames == 3) update.next else player.rating
        val confidence = if (latest.calibration) {
            val count = own.count { !it.preliminary && !it.assisted }
            val observed = (count / 22.0).coerceIn(0.0, 1.0)
            ((player.confidence * (calibrationGames - 1) + update.confidence * observed) / calibrationGames).coerceIn(0.0, 1.0)
        } else update.confidence
        dao.save(latest.copy(rated = true, previousRating = update.previous, nextRating = update.next))
        dao.save(player.copy(rating = rating, peak = maxOf(player.peak, rating), games = player.games + 1,
            calibration = calibrationGames, calibrationRating = if (latest.calibration) update.next else player.calibrationRating,
            confidence = confidence))
    }

    private suspend fun assess(
        match: Match, before: Position, move: Move, ply: Int, prefix: List<Move>?, token: Long, prior: List<AnalysisRow>,
        interactive: Boolean = false,
    ): AnalysisRow = withContext(Dispatchers.Default) {
        val limit = budget(quick = interactive)
        val root = Position.START.takeIf { prefix != null }
        val best = stockfish.search(before, token, limit, if (interactive && conserveResources()) 2 else 3,
            startFen = root, history = prefix.orEmpty())
        val played = reusablePlayedLine(best.lines, move) ?: stockfish.search(before, token, limit, 1, move,
            startFen = root, history = prefix.orEmpty()).let { exact ->
            check(exact.version == token && exact.fen == before.fen)
            exact.lines.firstOrNull()
        }
        check(best.version == token && best.fen == before.fen)
        val assessment = MoveAnalyzer.assess(before, move, best.lines, played)
        val recurring = prior.filter { it.ply < ply }.flatMap { it.motifs.split(' ') }.groupingBy { it }.eachCount()
            .filterValues { it >= 2 }.keys.mapNotNull { value -> Motif.entries.firstOrNull { it.name == value } }.toSet()
        val coach = CoachEngine.comment(before, move, assessment, match.opponent, recurring)
        val playerScore = coach.score?.let { if (before.turn == match.playerColor) it else it.opposite() }
        AnalysisRow(match.id, ply, move.uci, before.fen, coach.title, coach.body, coach.motifs.joinToString(" ") { it.name },
            coach.best.joinToString(" "), coach.reply.joinToString(" "), playerScore?.display().orEmpty(), playerScore?.chance(),
            coach.evidence.probabilityLoss, coach.evidence.complexity, coach.evidence.preliminary)
    }

    private suspend fun analyze(game: Game, ply: Int, token: Long, budget: Budget, lines: Int): SearchResult {
        return stockfish.search(game.position(ply), token, budget, lines, startFen = game.position(0).fen,
            history = game.history().take(ply))
    }

    private fun AnalysisRow.matches(ply: Int, move: String, fen: String) = this.ply == ply && this.move == move && this.fen == fen
    private fun ensureVersion(token: Long) { if (generation != token) throw CancellationException() }

    private fun powerConstrained(): Boolean = power.isPowerSaveMode ||
        (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE)

    private fun conserveResources(): Boolean =
        limitedDevice || settings.value.mode == AnalysisMode.ECO || powerConstrained()

    private fun budget(quick: Boolean = false): Budget {
        val mode = settings.value.mode
        if (mode == AnalysisMode.ECO || powerConstrained() || limitedDevice && (quick || mode != AnalysisMode.DEEP)) {
            return if (quick) Budget(10, 230, 40_000, hash = 8) else Budget(12, 400, 85_000, hash = 8)
        }
        if (limitedDevice) return Budget(16, 1100, 340_000, hash = 8)
        return when (mode) {
            AnalysisMode.ECO -> Budget(10, 230, 40_000, hash = 8)
            AnalysisMode.BALANCED -> Budget(13, 725, 220_000, hash = 16)
            AnalysisMode.DEEP -> Budget(18, 2200, 900_000, hash = 32, threads = 2)
        }
    }

    fun resetCalibration() = mutate {
        database.withTransaction {
            if (dao.matches().any { it.ending == null || !it.rated && it.calibration }) {
                _message.value = "Заверши текущую калибровку или её разбор."
            } else {
                val player = dao.profile() ?: Profile()
                dao.save(player.copy(calibration = 0, calibrationRating = player.rating, confidence = 0.0))
            }
        }
    }

    fun reset() = mutate {
        stopSearch()
        _session.value = SessionUi()
        backup.clear()
        dao.save(Profile(introduced = true))
        _message.value = "Прогресс сброшен."
    }

    fun export(uri: Uri) = mutate {
        val data = backup.export()
        withContext(Dispatchers.IO) {
            requireNotNull(application.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(data) }
        }
        _message.value = "Резервная копия сохранена."
    }

    fun import(uri: Uri) = mutate {
        val data = withContext(Dispatchers.IO) {
            val bytes = requireNotNull(application.contentResolver.openInputStream(uri)).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 16_000_000) { "Архив слишком большой" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        }
        stopSearch()
        backup.replace(data)
        _session.value = SessionUi()
        _message.value = "Прогресс восстановлен."
    }

    override fun onCleared() {
        stopSearch()
        stockfish.close()
        database.close()
    }
}
