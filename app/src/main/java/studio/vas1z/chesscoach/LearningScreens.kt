package studio.vas1z.chesscoach

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.vas1z.chesscoach.core.*
import kotlin.math.roundToInt

@Composable
fun IntroPage(start: () -> Unit, skip: () -> Unit) {
    ScreenColumn {
        Spacer(Modifier.height(20.dp))
        Headline("Шахматы с тренером", "Играй против бота, разбирай свои решения и закрепляй идеи на доске.")
        Panel {
            SectionTitle("С чего начать")
            Text("Сыграй три партии без подсказок. ChessCoach оценит твой уровень и подберёт сложность.")
            Text("Тренировки и уроки работают без интернета.", color = MaterialTheme.colorScheme.primary)
        }
        Button(start, Modifier.fillMaxWidth()) { Text("Определить мой уровень") }
        TextButton(skip, Modifier.fillMaxWidth()) { Text("Отложить калибровку") }
    }
}

@Composable
fun HomePage(profile: Profile, matches: List<Match>, settings: Settings, train: () -> Unit, calibration: () -> Unit,
    lessons: () -> Unit, recommendations: () -> Unit, resume: (String) -> Unit) {
    val active = matches.firstOrNull { it.ending == null }
    ScreenColumn {
        Headline("Шахматный тренер", "Партии с разбором и уроки в своём темпе.")
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Внутренний рейтинг", style = MaterialTheme.typography.labelLarge)
                    Text(profile.rating.toString(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(if (profile.calibration == 3) Level.forRating(profile.rating).title else "Уточняется после калибровки",
                        style = MaterialTheme.typography.bodyMedium)
                }
                PieceIcon(Piece(Color.BLACK, Kind.KNIGHT), settings.pieces, Modifier.size(74.dp))
            }
        }
        Button(onClick = { if (active == null) train() else resume(active.id) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (active != null) "Продолжить партию" else "Начать тренировку")
        }
        if (profile.calibration < 3) Panel {
            SectionTitle("Определение рейтинга")
            Text("Завершено ${profile.calibration} из 3 калибровочных партий")
            LinearProgressIndicator(progress = { profile.calibration / 3f }, modifier = Modifier.fillMaxWidth())
            TextButton(calibration) { Text("К калибровке") }
        }
        Panel {
            SectionTitle("Шахматные фишки")
            Text("Основы, дебюты, тактика, позиционная игра и эндшпили.")
            TextButton(lessons) { Text("Открыть каталог") }
            TextButton(recommendations) { Text("Персональные уроки") }
        }
    }
}

@Composable
fun Headline(title: String, description: String) {
    Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
    Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun CalibrationPage(profile: Profile, start: () -> Unit, result: () -> Unit) {
    ScreenColumn {
        Headline("Определение рейтинга", "Три партии помогут подобрать соперника и первые уроки.")
        Panel {
            Text("${profile.calibration} из 3 партий", style = MaterialTheme.typography.headlineSmall)
            LinearProgressIndicator(progress = { profile.calibration / 3f }, modifier = Modifier.fillMaxWidth())
            Text("Ходы без подсказок и отмены. Тренер разберёт их после партии. На обдумывание можно тратить сколько угодно времени.")
            if (profile.calibration < 3) Text("Следующая партия ${if (profile.calibration % 2 == 0) "белыми" else "чёрными"}")
        }
        Button(if (profile.calibration < 3) start else result, Modifier.fillMaxWidth()) {
            Text(if (profile.calibration < 3) "Играть" else "Посмотреть оценку")
        }
    }
}

@Composable
fun CalibrationResultPage(profile: Profile, matches: List<Match>, rows: List<AnalysisRow>, recommendations: () -> Unit) {
    val scored = matches.filter { it.calibration && it.rated }.take(3)
    val selections = validAnalyses(scored, rows)
    val weak = motifCounts(selections.filter { it.loss >= 0.14 })
    val strong = motifCounts(selections.filter { !it.preliminary && it.loss < 0.05 })
    val confidence = when {
        profile.confidence >= 0.5 -> "Повышенная"
        profile.confidence >= 0.23 -> "Средняя"
        else -> "Низкая"
    }
    ScreenColumn {
        Headline("Калибровка завершена", "Это предварительный внутренний рейтинг ChessCoach.")
        Panel {
            Text(profile.rating.toString(), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
            Text(Level.forRating(profile.rating).title)
            Text("Уверенность оценки · $confidence")
        }
        Panel {
            SectionTitle("Что получается")
            Text(strong.entries.take(3).joinToString(", ") { it.key.label }.ifEmpty { "Недостаточно данных" })
            SectionTitle("Что потренировать")
            Text(weak.entries.take(3).joinToString(", ") { it.key.label }.ifEmpty { "Недостаточно данных" })
            Text("Рейтинг не является официальным рейтингом FIDE или игровых платформ.")
        }
        Button(recommendations, Modifier.fillMaxWidth()) { Text("Персональные уроки") }
    }
}

@Composable
fun LessonsPage(solved: List<Solved>, open: (String) -> Unit) {
    var category by rememberSaveable { mutableStateOf(Category.BASICS) }
    val lessons = Curriculum.lessons
    ScreenColumn {
        Headline("Шахматные фишки", "Выбери тему, посмотри пример и реши задачи на доске.")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Category.entries.chunked(2).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { option ->
                        FilterChip(selected = category == option, onClick = { category = option }, label = { Text(option.label) })
                    }
                }
            }
        }
        lessons.filter { it.category == category }.forEach { lesson ->
            val count = solved.count { it.lesson == lesson.id }
            ElevatedCard(onClick = { open(lesson.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(lesson.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Решено $count из ${lesson.tasks.size}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun LessonPage(lesson: Lesson, settings: Settings, solved: List<Solved>, complete: (String, String) -> Unit) {
    val start = remember(lesson) { Position.fromFen(lesson.demoFen) }
    val demonstration = remember(lesson) { Uci.legalVariation(start, lesson.demo) }
    var practice by rememberSaveable(lesson.id) { mutableStateOf(false) }
    var demoIndex by rememberSaveable(lesson.id) { mutableIntStateOf(0) }
    var taskIndex by rememberSaveable(lesson.id) { mutableIntStateOf(0) }
    var solvedMove by rememberSaveable(lesson.id, taskIndex) { mutableStateOf<String?>(null) }
    var feedback by rememberSaveable(lesson.id, taskIndex) { mutableStateOf<String?>(null) }
    val task = lesson.tasks[taskIndex]
    val initial = remember(task) { Position.fromFen(task.fen) }
    val motion = solvedMove?.let(initial::move)
    val correct = motion != null
    ScreenColumn {
        Headline(lesson.title, lesson.category.label)
        if (!practice) {
            Panel { Text(lesson.theory) }
            val position = remember(demoIndex, lesson) {
                demonstration.take(demoIndex).fold(start) { board, move -> board.play(move) }
            }
            Chessboard(position, settings, Modifier.fillMaxWidth(), start.turn == Color.BLACK, demonstration.getOrNull(demoIndex - 1),
                demonstration.getOrNull(demoIndex))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ demoIndex-- }, enabled = demoIndex > 0) { Text("Назад") }
                Text("Пример · $demoIndex из ${demonstration.size}", Modifier.align(Alignment.CenterVertically))
                TextButton({ demoIndex++ }, enabled = demoIndex < demonstration.size) { Text("Далее") }
            }
            Button({ practice = true }, Modifier.fillMaxWidth()) { Text("Перейти к практике") }
        } else {
            Text("Задание ${taskIndex + 1} из ${lesson.tasks.size} · ${if (initial.turn == Color.WHITE) "ход белых" else "ход чёрных"}")
            Panel { Text(task.prompt, style = MaterialTheme.typography.titleMedium) }
            val shown = remember(initial, motion) { motion?.let(initial::play) ?: initial }
            Chessboard(shown, settings, Modifier.fillMaxWidth(), initial.turn == Color.BLACK, motion,
                onMove = if (correct) null else { move ->
                    if (task.accepts(move)) {
                        solvedMove = move.uci
                        feedback = task.explanation
                        complete(task.id, lesson.id)
                    } else {
                        val san = initial.san(move)
                        feedback = "Ход $san легален. Для этой задачи проверь условие ещё раз. ${lesson.theory}"
                    }
                })
            feedback?.let { Panel { Text(if (correct) "Верно" else "Попробуй ещё", style = MaterialTheme.typography.titleMedium); Text(it) } }
            if (correct) Button({
                if (taskIndex < lesson.tasks.lastIndex) taskIndex++ else {
                    taskIndex = 0
                    solvedMove = null
                    feedback = null
                    practice = false
                }
            }, Modifier.fillMaxWidth()) { Text(if (taskIndex < lesson.tasks.lastIndex) "Следующее задание" else "Завершить практику") }
            TextButton({ practice = false }) { Text("К объяснению") }
        }
        Text("Прогресс · ${solved.count { it.lesson == lesson.id }} из ${lesson.tasks.size}")
    }
}

fun validAnalyses(matches: List<Match>, rows: List<AnalysisRow>, own: Boolean = true): List<AnalysisRow> {
    val games = matches.associate { it.id to (it to it.game()) }
    return rows.filter { row ->
        val (match, game) = games[row.matchId] ?: return@filter false
        row.ply in 0 until game.size && game.history()[row.ply].uci == row.move && game.position(row.ply).fen == row.fen &&
            (!own || game.position(row.ply).turn == match.playerColor)
    }
}

fun motifCounts(rows: List<AnalysisRow>): Map<Motif, Int> =
    rows.flatMap { it.motifs.split(' ').mapNotNull { name -> Motif.entries.firstOrNull { motif -> motif.name == name } } }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.associate { it.toPair() }

@Composable
fun RecommendationsPage(matches: List<Match>, rows: List<AnalysisRow>, attempts: List<Attempt>, solved: List<Solved>, open: (String) -> Unit) {
    val recent = matches.take(16).mapTo(mutableSetOf()) { it.id }
    val errors = remember(recent, rows, attempts) {
        val attemptsByKey = attempts.filter { it.matchId in recent }.associateBy { Triple(it.matchId, it.ply, it.fen) }
        motifCounts(rows.filter {
            val attempt = attemptsByKey[Triple(it.matchId, it.ply, it.fen)]
            attempt?.move == it.move && !it.preliminary && it.loss >= 0.14
        })
    }
    val custom = Curriculum.lessons.filter { lesson -> lesson.motifs.any { (errors[it] ?: 0) >= 2 } }
        .sortedByDescending { lesson -> lesson.motifs.sumOf { errors[it] ?: 0 } }
    val introductory = Curriculum.lessons.filter { it.id in setOf("center", "mate", "fork", "passed") }
    ScreenColumn {
        Headline("Персональные уроки", if (custom.isEmpty()) "Недостаточно данных о повторяющихся ошибках. Можно начать с этих уроков."
            else "Подборка по повторяющимся ошибкам в твоих самостоятельных попытках.")
        custom.ifEmpty { introductory }.forEach { lesson ->
            val topics = lesson.motifs.filter { (errors[it] ?: 0) >= 2 }
            ElevatedCard(onClick = { open(lesson.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(lesson.title, style = MaterialTheme.typography.titleMedium)
                    Text(topics.joinToString { "${it.label} · ${errors[it]}" }.ifEmpty { lesson.category.label })
                    Text("Решено ${solved.count { it.lesson == lesson.id }} из ${lesson.tasks.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun ProgressPage(profile: Profile, matches: List<Match>, rows: List<AnalysisRow>, attempts: List<Attempt>, hints: List<HintRow>,
    solved: List<Solved>, history: () -> Unit, recommendations: () -> Unit) {
    val finished = matches.filter { it.ending != null }
    val own = remember(finished, rows) { validAnalyses(finished, rows).filterNot { it.preliminary } }
    val original = remember(rows, attempts) {
        val independent = attempts.filterNot { it.assisted }.associateBy { Triple(it.matchId, it.ply, it.fen) }
        rows.filter { !it.preliminary && independent[Triple(it.matchId, it.ply, it.fen)]?.move == it.move }
    }
    val errors = own.filter { it.loss >= 0.14 }
    val peaks = finished.asReversed().mapNotNull { it.nextRating }.map { it.toDouble() }
    ScreenColumn {
        Panel {
            SectionTitle("Внутренний рейтинг")
            Text(profile.rating.toString(), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
            Text("Лучший рейтинг · ${profile.peak}")
            if (peaks.isNotEmpty()) Trend(peaks, Modifier.fillMaxWidth().height(64.dp),
                ((peaks.minOrNull() ?: 0.0) - 25.0).coerceAtLeast(0.0), ((peaks.maxOrNull() ?: 0.0) + 25.0).coerceAtMost(3000.0),
                "История внутреннего рейтинга")
        }
        Panel {
            SectionTitle("Партии · ${finished.size}")
            Text("Победы ${finished.count { it.winner == it.player }} · ничьи ${finished.count { it.winner == null }} · поражения ${finished.count { it.winner != null && it.winner != it.player }}")
            Text("Средняя точность · ${accuracy(own)}")
            Text("Самостоятельные ходы · ${accuracy(original)}")
            Text("Ошибки · ${errors.size} · грубые ошибки · ${own.count { it.title == Quality.BLUNDER.label }}")
            Text("Подсказки · ${hints.sumOf { it.uses }}")
            TextButton(history) { Text("История партий") }
        }
        Panel {
            SectionTitle("Профиль навыков")
            val byMotif = motifCounts(errors).entries.take(3)
            if (byMotif.isNotEmpty()) Text("Частые ошибки · ${byMotif.joinToString { it.key.label }}")
            Skill.entries.forEach { skill ->
                val tagged = original.filter { row -> Motif.entries.any { it.skill == skill && it.name in row.motifs.split(' ') } }
                val status = when {
                    tagged.size < 12 -> "Недостаточно данных"
                    tagged.count { it.loss >= 0.14 } >= tagged.size / 3 -> "Стоит потренировать"
                    else -> "Уверенно в проверенных позициях"
                }
                Text("${skill.label} · $status")
            }
            TextButton(recommendations) { Text("Персональные уроки") }
        }
        Panel {
            SectionTitle("Обучение")
            val completed = Curriculum.lessons.count { lesson -> lesson.tasks.all { task -> solved.any { it.task == task.id } } }
            Text("Пройдено уроков · $completed из ${Curriculum.lessons.size}")
            Text("Решено заданий · ${solved.size}")
        }
    }
}

@Composable
fun HistoryPage(matches: List<Match>, open: (String, Boolean) -> Unit) {
    ScreenColumn {
        if (matches.isEmpty()) Text("Здесь будут сохранённые партии.")
        matches.forEach { match ->
            ElevatedCard(onClick = { open(match.id, match.ending != null) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(outcomeText(match), style = MaterialTheme.typography.titleMedium)
                    Text("${if (match.calibration) "Калибровка" else "Тренировка"} · бот ${match.opponent} · ${(match.game().size + 1) / 2} ходов")
                    Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT,
                        java.util.Locale.forLanguageTag("ru")).format(java.util.Date(match.created)), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
