package studio.vas1z.chesscoach

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.vas1z.chesscoach.core.*
import kotlin.math.roundToInt

@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun LoadingPage() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

private enum class DrawClaim { NOW, NEXT_MOVE }

@Composable
fun GamePage(match: Match, ui: SessionUi, settings: Settings, profile: Profile, vm: ChessViewModel, result: () -> Unit) {
    val game = requireNotNull(ui.game)
    var flip by rememberSaveable(match.id) { mutableStateOf(match.playerColor == Color.BLACK) }
    var showHints by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var claimNext by rememberSaveable { mutableStateOf(false) }
    var variant by remember { mutableStateOf<Pair<Position, List<String>>?>(null) }
    val complete = match.ending != null
    val isPlayer = game.current.turn == match.playerColor
    val row = ui.comment
    val canUndo = !complete && (0 until game.size).any { game.position(it).turn == match.playerColor }
    val drawClaim by produceState<DrawClaim?>(null, game, isPlayer, complete) {
        value = if (!isPlayer || complete) null else withContext(Dispatchers.Default) {
            when {
                game.claimableDraw() != null -> DrawClaim.NOW
                game.size >= 7 && game.current.legalMoves().any { game.claimableDraw(it) != null } -> DrawClaim.NEXT_MOVE
                else -> null
            }
        }
    }
    ScreenColumn {
        PlayerStrip("Тренировочный бот", match.opponent, match.playerColor.other, settings, !isPlayer && !complete)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!match.calibration) EvaluationMeter(ui.positionScore?.chance() ?: row?.chance, ui.positionScore?.display() ?: row?.score,
                flip == (match.playerColor == Color.WHITE))
            Chessboard(game.current, settings, Modifier.weight(1f), flip, if (game.size > 0) game.moveAt(game.size - 1) else null, ui.hint,
                if (!ui.busy && !complete && isPlayer && ui.error == null) { move ->
                    if (claimNext) vm.end(false, move) else vm.play(move)
                    claimNext = false
                } else null)
        }
        PlayerStrip("Ты", profile.rating, match.playerColor, settings, isPlayer && !complete, hideRating = match.calibration)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val status = when {
                complete -> outcomeText(match)
                ui.busy && match.calibration -> "Бот обдумывает ход"
                ui.busy -> ui.detail ?: "Тренер рассматривает варианты"
                isPlayer -> "Твой ход"
                else -> "Ход бота"
            }
            Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            TextButton(onClick = { flip = !flip }) { Text("Перевернуть") }
        }
        if (ui.busy && settings.animate) LinearProgressIndicator(Modifier.fillMaxWidth())
        ui.error?.let { error ->
            Panel {
                Text(error)
                TextButton(vm::retry) { Text("Повторить") }
            }
        }
        if (!match.calibration) {
            Panel {
                Text("Комментарий тренера", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(row?.title ?: "Подготовь первый ход", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(row?.body ?: "После твоего хода тренер разберёт позицию и покажет проверенный вариант.")
                if (row != null && row.best.isNotBlank()) {
                    TextButton({ variant = Position.fromFen(row.fen) to row.best.split(' ') }) { Text("Посмотреть вариант") }
                }
            }
        }
        if (game.size > 0) Panel {
            Text("История ходов", style = MaterialTheme.typography.titleMedium)
            val historyScroll = rememberLazyListState()
            val numberOfTurns = (game.size + 1) / 2
            LaunchedEffect(game.size) { historyScroll.scrollToItem(numberOfTurns - 1) }
            LazyRow(state = historyScroll, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(numberOfTurns) { turn ->
                    val notation = remember(game, turn) {
                        val from = turn * 2
                        (from until minOf(from + 2, game.size)).joinToString("  ") { game.san(it) }
                    }
                    Text("${turn + 1}. $notation", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (complete) Button(result, Modifier.fillMaxWidth()) { Text("Результат партии") }
        else {
            if (!match.calibration) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ showHints = true }, Modifier.weight(1f), enabled = !ui.busy && isPlayer && ui.error == null) {
                        Text("Подсказка")
                    }
                    OutlinedButton(vm::undo, Modifier.weight(1f), enabled = canUndo) { Text("Отмена хода") }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ confirm = true }) { Text("Сдаться") }
                if (isPlayer && drawClaim == DrawClaim.NOW) TextButton({ vm.end(false) }) { Text("Заявить ничью") }
                else if (isPlayer && drawClaim == DrawClaim.NEXT_MOVE) {
                    TextButton({ claimNext = !claimNext }) { Text(if (claimNext) "Отмена заявления" else "Заявить следующим ходом") }
                }
            }
            if (claimNext) Text("Выбери ход, после которого позиция повторится или вступит в силу правило 50 ходов.")
        }
    }
    if (showHints) AlertDialog(
        onDismissRequest = { showHints = false },
        title = { Text("Уровень подсказки") },
        text = {
            Column {
                listOf("Общее направление", "Указать фигуру", "Показать ход").forEachIndexed { index, label ->
                    TextButton({ showHints = false; vm.hint(index + 1) }) { Text(label) }
                }
            }
        }, confirmButton = {}, dismissButton = { TextButton({ showHints = false }) { Text("Закрыть") } },
    )
    if (confirm) ConfirmDialog("Сдаться?", "Партия завершится победой бота.", { confirm = false }) {
        confirm = false
        vm.end(true)
    }
    variant?.let { (start, notation) -> VariationDialog(start, notation, settings, flip) { variant = null } }
}

@Composable
private fun PlayerStrip(label: String, rating: Int, side: Color, settings: Settings, active: Boolean, hideRating: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            PieceIcon(Piece(side, if (label == "Ты") Kind.KING else Kind.KNIGHT), settings.pieces, Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(if (side == Color.WHITE) "Белые" else "Чёрные", style = MaterialTheme.typography.bodySmall)
        }
        if (!hideRating) Text(rating.toString(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        if (active) Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun EvaluationMeter(chance: Double?, score: String?, reverse: Boolean) {
    val portion = (chance ?: 0.5).coerceIn(0.015, 0.985).toFloat()
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(26.dp).semantics { contentDescription = "Оценка позиции ${score.orEmpty()}" }) {
        Canvas(Modifier.width(14.dp).heightIn(min = 40.dp).height(150.dp)) {
            drawRoundRect(UiColor(0xFF25372D), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
            val white = if (reverse) 1 - portion else portion
            drawRoundRect(UiColor(0xFFF4F6EE), topLeft = Offset(0f, size.height * (1 - white)),
                size = androidx.compose.ui.geometry.Size(size.width, size.height * white),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        }
        Text(score?.take(5) ?: "·", style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

fun outcomeText(match: Match): String = when (match.outcome()?.winner) {
    match.playerColor -> "Победа"
    null -> if (match.ending == null) "Партия продолжается" else "Ничья"
    else -> "Поражение"
}

fun endingText(reason: Ending?): String = when (reason) {
    Ending.MATE -> "Мат"; Ending.STALEMATE -> "Пат"; Ending.DEAD_POSITION -> "Мёртвая позиция"
    Ending.FIVEFOLD -> "Пятикратное повторение"; Ending.SEVENTY_FIVE -> "Правило 75 ходов"
    Ending.THREEFOLD -> "Троекратное повторение"; Ending.FIFTY -> "Правило 50 ходов"
    Ending.RESIGNATION -> "Сдача партии"; null -> "Партия продолжается"
}

@Composable
fun ResultPage(match: Match, ui: SessionUi, retry: () -> Unit, review: () -> Unit, next: () -> Unit) {
    val game = requireNotNull(ui.game)
    val own = ui.rows.filter { game.position(it.ply).turn == match.playerColor && !it.preliminary }
    val delta = if (match.nextRating != null && match.previousRating != null) match.nextRating - match.previousRating else null
    ScreenColumn {
        Panel {
            Text(outcomeText(match), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(endingText(match.outcome()?.reason))
            Text(if (delta == null) "Рейтинг появится после оценки самостоятельных ходов"
                else "Изменение рейтинга ${if (delta >= 0) "+" else ""}$delta")
            Text(if (own.isEmpty()) "Точность — недостаточно данных" else "Точность ${accuracy(own)}")
        }
        val errors = own.filter { entry -> Quality.entries.any { it.error && it.label == entry.title } }
        if (errors.isNotEmpty()) Panel {
            SectionTitle("Что разобрать")
            errors.sortedByDescending { it.loss }.take(3).forEach {
                Text("${it.ply / 2 + 1}. ${game.san(it.ply)} · ${it.title}")
            }
            Curriculum.lessons.filter { lesson -> lesson.motifs.any { motif -> errors.any { motif.name in it.motifs.split(' ') } } }
                .take(3).forEach { Text("Урок «${it.title}»", color = MaterialTheme.colorScheme.primary) }
        }
        if (ui.busy) {
            Text(ui.detail ?: "Подготовка разбора")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ui.error?.let { Text(it); TextButton(retry) { Text("Продолжить анализ") } }
        Button(review, Modifier.fillMaxWidth()) { Text("Разобрать партию") }
        OutlinedButton(next, Modifier.fillMaxWidth(), enabled = !match.calibration || match.rated) {
            Text(if (match.calibration) "К калибровке" else "На главную")
        }
    }
}

fun accuracy(rows: List<AnalysisRow>): String = if (rows.isEmpty()) "Недостаточно данных" else
    "${(rows.map { (1.0 - 2.5 * it.loss).coerceIn(0.0, 1.0) }.average() * 100).roundToInt()}%"

@Composable
fun ReviewPage(match: Match, ui: SessionUi, settings: Settings, retry: () -> Unit) {
    val game = requireNotNull(ui.game)
    var cursor by rememberSaveable(match.id) { mutableIntStateOf(0) }
    var flipped by rememberSaveable(match.id) { mutableStateOf(match.playerColor == Color.BLACK) }
    var variation by remember { mutableStateOf<Pair<Position, List<String>>?>(null) }
    val step = cursor.coerceIn(0, game.size)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    val pgn = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-chess-pgn")) { uri ->
        if (uri != null) scope.launch {
            notice = runCatching {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use {
                        it.write(game.pgn(match.outcome()))
                    }
                }
            }.fold({ "Партия сохранена в PGN." }, { "Не удалось записать файл PGN." })
        }
    }
    val row = ui.rows.firstOrNull { it.ply == step - 1 }
    val errors = ui.rows.filter { row -> Quality.entries.any { quality -> quality.error && quality.label == row.title } }.map { it.ply + 1 }
    ScreenColumn {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (step > 0) "Ход $step из ${game.size} · ${game.san(step - 1)}" else "Начальная позиция")
            TextButton({ flipped = !flipped }) { Text("Перевернуть") }
        }
        Chessboard(game.position(step), settings, Modifier.fillMaxWidth(), flipped, if (step > 0) game.moveAt(step - 1) else null)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ cursor = 0 }, enabled = step > 0) { Text("Начало") }
            TextButton({ cursor = step - 1 }, enabled = step > 0) { Text("Назад") }
            TextButton({ cursor = step + 1 }, enabled = step < game.size) { Text("Вперёд") }
            TextButton({ cursor = game.size }, enabled = step < game.size) { Text("Конец") }
        }
        if (game.size > 0) {
            Slider(step.toFloat(), { cursor = it.roundToInt() }, valueRange = 0f..game.size.toFloat())
            TextButton({ cursor = errors.firstOrNull { it > step } ?: errors.first() }, enabled = errors.isNotEmpty()) {
                Text("Следующая ошибка")
            }
        }
        if (ui.rows.any { it.chance != null }) Panel {
            Text("Оценка с твоей стороны")
            Trend(ui.rows.mapNotNull { it.chance }, Modifier.fillMaxWidth().height(64.dp), 0.0, 1.0, "График оценки позиции")
        }
        if (row != null) Panel {
            SectionTitle(row.title)
            Text(row.body)
            if (row.best.isNotBlank()) TextButton({
                variation = Position.fromFen(row.fen) to row.best.split(' ')
            }) { Text("Сильнейший вариант") }
            if (row.reply.isNotBlank()) TextButton({
                variation = Position.fromFen(row.fen) to row.reply.split(' ')
            }) { Text("Ответ на ход партии") }
        }
        if (ui.busy) { Text(ui.detail ?: "Разбираем партию"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!ui.busy && ui.rows.size < game.size) TextButton(retry) { Text("Продолжить разбор") }
        OutlinedButton({ pgn.launch("ChessCoach-${match.id.take(8)}.pgn") }, Modifier.fillMaxWidth()) { Text("Экспортировать PGN") }
        notice?.let { Text(it) }
    }
    variation?.let { (start, moves) -> VariationDialog(start, moves, settings, flipped) { variation = null } }
}

@Composable
fun VariationDialog(start: Position, notation: List<String>, settings: Settings, flipped: Boolean, dismiss: () -> Unit) {
    val moves = remember(start, notation) { Uci.legalVariation(start, notation) }
    var ply by remember { mutableIntStateOf(0) }
    val position = remember(ply, start, moves) { moves.take(ply).fold(start) { board, move -> board.play(move) } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Вариант Stockfish") },
        text = {
            Column {
                Chessboard(position, settings, Modifier.fillMaxWidth(), flipped, moves.getOrNull(ply - 1), moves.getOrNull(ply))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ ply-- }, enabled = ply > 0) { Text("Назад") }
                    TextButton({ ply++ }, enabled = ply < moves.size) { Text("Вперёд") }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Готово") } },
    )
}

@Composable
fun Trend(values: List<Double>, modifier: Modifier, min: Double, max: Double, description: String) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.semantics { contentDescription = description }) {
        drawLine(muted, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        if (values.isEmpty()) return@Canvas
        fun point(index: Int): Offset {
            val x = size.width * index / maxOf(1, values.lastIndex)
            val y = size.height * (1 - ((values[index] - min) / maxOf(0.01, max - min)).coerceIn(0.0, 1.0))
            return Offset(x, y.toFloat().coerceIn(3.dp.toPx(), size.height - 3.dp.toPx()))
        }
        if (values.size == 1) drawCircle(primary, 3.dp.toPx(), point(0))
        else for (index in 1 until values.size) drawLine(primary, point(index - 1), point(index), 2.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, dismiss: () -> Unit, action: () -> Unit) {
    AlertDialog(dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(action) { Text("Подтвердить") } },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}
