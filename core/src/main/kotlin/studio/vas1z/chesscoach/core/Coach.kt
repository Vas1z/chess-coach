package studio.vas1z.chesscoach.core

enum class Skill(val label: String) {
    OPENING("Дебютная подготовка"), TACTICS("Тактика"), POSITIONAL("Позиционная игра"),
    DEFENSE("Защита"), CONVERSION("Реализация преимущества"), ENDGAME("Эндшпили")
}

enum class Motif(val label: String, val skill: Skill, val reminder: String) {
    LOOSE("Незащищённая фигура", Skill.DEFENSE, "Перед ходом проверь, какие фигуры могут взять без ответа."),
    MATERIAL("Потеря материала", Skill.DEFENSE, "Проверь взятия противника и ответные взятия."),
    FORK("Вилка", Skill.TACTICS, "Ищи ходы, после которых одна фигура нападает на две цели."),
    PIN("Связка", Skill.TACTICS, "Проверь, какая ценная фигура стоит за целью атаки."),
    SKEWER("Сквозная атака", Skill.TACTICS, "Ищи ценные фигуры, выстроенные на одной линии."),
    DOUBLE_ATTACK("Двойной удар", Skill.TACTICS, "Оцени, сможет ли соперник отразить обе угрозы одним ходом."),
    DISCOVERY("Вскрытое нападение", Skill.TACTICS, "Проверь линии, которые открываются после ухода фигуры."),
    DISCOVERED_CHECK("Вскрытый шах", Skill.TACTICS, "Используй темп шаха для создания второй угрозы."),
    DOUBLE_CHECK("Двойной шах", Skill.TACTICS, "От двойного шаха спасает только ход короля."),
    OVERLOAD("Перегрузка защитника", Skill.TACTICS, "Посчитай, сколько целей одновременно должна защищать фигура."),
    DEFLECTION("Отвлечение защитника", Skill.TACTICS, "Проверь, что останется без защиты после вынужденного ответа."),
    REMOVAL("Уничтожение защитника", Skill.TACTICS, "Иногда выгоднее взять защитника, прежде чем брать цель."),
    INTERMEZZO("Промежуточный ход", Skill.TACTICS, "Перед ответным взятием проверь более сильные шахи и угрозы."),
    MATE_THREAT("Матовая угроза", Skill.CONVERSION, "Если движок видит мат, проверь все ответы соперника."),
    MISSED_MATE("Упущенный мат", Skill.CONVERSION, "В выигранной позиции сначала проверь форсирующие ходы."),
    SACRIFICE("Жертва", Skill.TACTICS, "Сравни отданный материал с тем, что даёт форсированный вариант."),
    CENTER("Контроль центра", Skill.OPENING, "Фигуры активнее, когда воздействуют на центральные поля."),
    DEVELOPMENT("Развитие", Skill.OPENING, "Выводи лёгкие фигуры на рабочие поля."),
    QUEEN_EARLY("Ранний выход ферзя", Skill.OPENING, "Убедись, что развитие с нападением на ферзя не даст сопернику темпы."),
    KING_SAFETY("Безопасность короля", Skill.DEFENSE, "Проверь открытые линии и поля, доступные для шаха."),
    CASTLE("Рокировка", Skill.OPENING, "Рокировка помогает соединить ладьи и укрыть короля."),
    OPEN_FILE("Открытая вертикаль", Skill.POSITIONAL, "Открытые вертикали помогают тяжёлым фигурам проникать в лагерь соперника."),
    ROOK_ACTIVITY("Активность ладьи", Skill.POSITIONAL, "Активная ладья атакует пешки и ограничивает короля."),
    WEAK_PAWN("Слабая пешка", Skill.POSITIONAL, "Пешку, которую нельзя защитить соседней пешкой, удобнее атаковать."),
    DOUBLED("Сдвоенные пешки", Skill.POSITIONAL, "Проверь, могут ли пешки на одной вертикали продвигаться и защищать друг друга."),
    ISOLATED("Изолированная пешка", Skill.POSITIONAL, "Пешку без соседей приходится защищать фигурами."),
    PASSED("Проходная пешка", Skill.ENDGAME, "Оцени, успевают ли король и фигуры остановить проходную."),
    OPPOSITION("Оппозиция", Skill.ENDGAME, "При прямой оппозиции очередь хода определяет, какой король уступит поле."),
    ENDGAME("Эндшпильная ошибка", Skill.ENDGAME, "Пересчитай гонку пешек и доступные поля королей."),
}

data class Observation(val motif: Motif, val description: String)
data class Comment(
    val title: String,
    val body: String,
    val motifs: List<Motif>,
    val best: List<String>,
    val reply: List<String>,
    val score: Score?,
    val evidence: Evidence,
)

object CoachEngine {
    fun comment(before: Position, move: Move, assessment: MoveAssessment, rating: Int, recurring: Set<Motif> = emptySet()): Comment {
        val played = Uci.legalVariation(before, assessment.actual?.pv.orEmpty())
        val best = Uci.legalVariation(before, assessment.best?.pv.orEmpty())
        val facts = detect(before, move, played, assessment)
        val order = facts.sortedByDescending { it.motif in recurring }
        val after = before.play(move)
        val brilliancy = assessment.quality == Quality.BEST && assessment.best.scoreIsStrong() &&
            assessment.best?.let { it.depth >= 15 && !it.bounded } == true && played.size >= 4 &&
            assessment.complexity >= 0.62 && facts.any { it.motif == Motif.SACRIFICE } &&
            (assessment.actual?.score?.chance() ?: 0.0) >= 0.88
        val title = if (brilliancy) Quality.BRILLIANT.label else assessment.quality?.label ?: "Предварительный разбор"
        val body = buildString {
            append("Твой ход — ${before.san(move)}.")
            assessment.actual?.score?.let { append(" Оценка с твоей стороны ${it.display()}.") }
            if (!assessment.preliminary) {
                val loss = (assessment.probabilityLoss * 100).toInt()
                if (loss >= 2) append(" Потеря ожидаемого результата — $loss п. п.")
            }
            order.take(if (rating < 1200) 2 else 3).forEach { append("\n\n").append(it.description) }
            played.getOrNull(1)?.let { append("\n\nВ проверенном варианте соперник отвечает ${after.san(it)}.") }
            best.firstOrNull()?.takeUnless { it == move }?.let {
                append(" Движок предлагает ${before.san(it)}.")
            }
            order.firstOrNull()?.let { append("\n\n").append(it.motif.reminder) }
        }
        return Comment(title, body, facts.map { it.motif }.distinct(), best.map { it.uci }, played.map { it.uci },
            assessment.actual?.score, Evidence(assessment.probabilityLoss, assessment.complexity, false, assessment.preliminary))
    }

    private fun Line?.scoreIsStrong() = this?.score?.chance()?.let { it >= 0.87 } == true

    fun detect(before: Position, move: Move, pv: List<Move>, assessment: MoveAssessment): List<Observation> = buildList {
        val us = before.turn
        val enemy = us.other
        val mover = requireNotNull(before[move.from])
        val after = before.play(move)
        val opponentReply = pv.takeIf { it.firstOrNull() == move }?.getOrNull(1)
        val movingName = name(mover.kind)
        fun add(motif: Motif, fact: String) { add(Observation(motif, fact)) }
        val checkers = after.attackers(after.king(enemy), us)
        if (checkers.size >= 2) add(Motif.DOUBLE_CHECK, "Короля одновременно атакуют две фигуры.")
        if (checkers.any { it != move.to && !before.attacksFrom(it, before.king(enemy)) }) {
            add(Motif.DISCOVERED_CHECK, "Твой ход открыл шах с поля ${squareName(checkers.first { it != move.to })}.")
        }
        val threats = (0..63).filter { target ->
            val victim = after[target] ?: return@filter false
            victim.color == enemy && victim.kind != Kind.PAWN && after.attacksFrom(move.to, target) &&
                !before.attacksFrom(move.from, target) &&
                (victim.kind == Kind.KING || victim.kind.value > mover.kind.value || !after.attacked(target, enemy))
        }
        if (threats.size >= 2) {
            val motif = if (mover.kind in listOf(Kind.PAWN, Kind.KNIGHT)) Motif.FORK else Motif.DOUBLE_ATTACK
            add(motif, "Фигура на ${squareName(move.to)} нападает сразу на ${threats.take(3).joinToString { squareName(it) }}.")
        }
        for (target in 0..63) {
            val victim = after[target] ?: continue
            if (victim.color != enemy || victim.kind == Kind.KING) continue
            val uncovered = after.attackers(target, us).any { source ->
                source != move.to && !before.attacksFrom(source, target) && before.attacksFrom(source, move.from)
            }
            if (uncovered) {
                add(Motif.DISCOVERY, "Уход с ${squareName(move.from)} открыл линию нападения на ${squareName(target)}.")
                break
            }
        }
        for ((target, rear) in linedPieces(after, move.to, enemy)) {
            val frontPiece = requireNotNull(after[target])
            val rearPiece = requireNotNull(after[rear])
            if (frontPiece.kind == Kind.KING || rearPiece.kind != Kind.KING && frontPiece.kind.value > rearPiece.kind.value) {
                add(Motif.SKEWER, "За фигурой на ${squareName(target)} по той же линии находится цель на ${squareName(rear)}.")
            } else if (rearPiece.kind == Kind.KING || rearPiece.kind.value > frontPiece.kind.value) {
                add(Motif.PIN, "Фигура на ${squareName(target)} прикрывает ${squareName(rear)} по линии атаки.")
            }
        }

        if (opponentReply != null) {
            val victim = after[opponentReply.to]
            if (victim?.color == us) {
                val answer = after.play(opponentReply)
                val canRecapture = answer.legalMoves().any { it.to == opponentReply.to }
                val taker = requireNotNull(after[opponentReply.from])
                val name = squareName(opponentReply.to)
                if (!after.attacked(opponentReply.to, us)) add(Motif.LOOSE, "Фигура на $name осталась без защиты и доступна для взятия.")
                if (!canRecapture || victim.kind.value > taker.kind.value + 100) {
                    add(Motif.MATERIAL, "После ${after.san(opponentReply)} соперник выигрывает материал в показанном варианте взятий.")
                }
                val ownRecapture = pv.getOrNull(2)?.takeIf { it.to == opponentReply.to }
                if (!canRecapture && victim.kind.value >= 300 && assessment.quality == Quality.BEST &&
                    assessment.actual?.score?.chance()?.let { it >= 0.8 } == true && pv.size >= 4
                ) add(Motif.SACRIFICE, "В сильнейшем варианте соперник может взять фигуру на $name. После взятия сохраняется преимущество.")
                if (ownRecapture == null && pv.getOrNull(2)?.let { answer.play(it).inCheck() } == true &&
                    pv.getOrNull(4)?.to == opponentReply.to && answer.legalMoves().any { it.to == opponentReply.to }) {
                    add(Motif.INTERMEZZO, "В варианте перед ответным взятием следует шах ${answer.san(pv[2])}.")
                }
            }
        }

        val captured = before[move.to]
        if (captured != null && opponentReply != null) {
            val third = pv.getOrNull(2)
            val reply = after.play(opponentReply)
            if (third != null && reply[third.to]?.color == enemy && before.attacksFrom(move.to, third.to) &&
                before.attackers(third.to, enemy) == listOf(move.to) && !reply.attacked(third.to, enemy)) {
                add(Motif.REMOVAL, "Взятие на ${squareName(move.to)} устраняет единственного защитника цели на ${squareName(third.to)}.")
            }
        }
        if (opponentReply != null && after[opponentReply.to]?.color == us) {
            val targets = (0..63).filter { after[it]?.color == enemy && it != opponentReply.from &&
                after.attacksFrom(opponentReply.from, it) && after.attackers(it, enemy) == listOf(opponentReply.from) }
            val third = pv.getOrNull(2)
            if (third != null && third.to in targets && !after.play(opponentReply).attacked(third.to, enemy)) {
                add(Motif.DEFLECTION, "Взятие ${after.san(opponentReply)} отводит защитника от ${squareName(third.to)}.")
                if (targets.size >= 2) add(Motif.OVERLOAD, "Одна фигура защищала несколько целей, включая ${squareName(third.to)}.")
            }
        }

        val bestScore = assessment.best?.score
        val playedScore = assessment.actual?.score
        if (!assessment.preliminary && bestScore is Score.Mate && bestScore.moves > 0) {
            if (playedScore !is Score.Mate || playedScore.moves < 0) add(Motif.MISSED_MATE, "До хода движок нашёл форсированный мат.")
            else add(Motif.MATE_THREAT, "В этой линии движок видит форсированный мат.")
        }
        if (mover.kind == Kind.KING && kotlin.math.abs(move.to - move.from) == 2) {
            add(Motif.CASTLE, "Рокировка переместила короля и ладью за один ход.")
        }
        if (before.fullmove <= 12) {
            val home = if (us == Color.WHITE) 0 else 7
            if (mover.kind in listOf(Kind.BISHOP, Kind.KNIGHT) && rank(move.from) == home) {
                add(Motif.DEVELOPMENT, "Ты вывел ${if (mover.kind == Kind.BISHOP) "слона" else "коня"} с первой для тебя горизонтали.")
            }
            if (mover.kind == Kind.QUEEN && before.fullmove <= 5 && rank(move.from) == home &&
                after.attacked(move.to, enemy)) add(Motif.QUEEN_EARLY, "Ферзь рано вышел на поле под нападением.")
            val center = listOf("d4", "e4", "d5", "e5").map(::square)
            val gained = center.filter { after.attacksFrom(move.to, it) && !before.attacksFrom(move.from, it) }
            if (gained.isNotEmpty()) add(Motif.CENTER, "Теперь $movingName воздействует на ${gained.joinToString { squareName(it) }} в центре.")
        }
        val king = after.king(us)
        if (opponentReply != null && after.play(opponentReply).inCheck(us)) {
            val cover = after.attackers(king, us).size
            if (cover <= 1) add(Motif.KING_SAFETY, "В этом варианте соперник получает шах ${after.san(opponentReply)}.")
        }
        if (mover.kind == Kind.ROOK && file(move.from) != file(move.to)) {
            val open = (0..7).none { after[it * 8 + file(move.to)]?.kind == Kind.PAWN }
            if (open) add(Motif.OPEN_FILE, "Ладья заняла вертикаль ${'a' + file(move.to)}, свободную от пешек.")
        }
        if (mover.kind == Kind.ROOK && rank(move.to) == if (us == Color.WHITE) 6 else 1) {
            add(Motif.ROOK_ACTIVITY, "Ладья достигла предпоследней горизонтали противника.")
        }
        if (mover.kind == Kind.PAWN && move.promotion == null) {
            val friendly = (0..63).filter { it != move.to && after[it] == Piece(us, Kind.PAWN) }
            val column = file(move.to)
            val isolated = friendly.none { kotlin.math.abs(file(it) - column) == 1 }
            if (friendly.any { file(it) == column }) add(Motif.DOUBLED, "На вертикали ${'a' + column} теперь две твои пешки.")
            if (isolated && file(move.from) != column) add(Motif.ISOLATED, "У пешки на ${squareName(move.to)} нет своих пешек на соседних вертикалях.")
            if (isolated && after.attacked(move.to, enemy) && !after.attacked(move.to, us)) {
                add(Motif.WEAK_PAWN, "Изолированную пешку на ${squareName(move.to)} можно взять без защиты.")
            }
            val passed = (0..63).none {
                after[it] == Piece(enemy, Kind.PAWN) && kotlin.math.abs(file(it) - column) <= 1 &&
                    (if (us == Color.WHITE) rank(it) > rank(move.to) else rank(it) < rank(move.to))
            }
            if (passed) add(Motif.PASSED, "На пути пешки ${squareName(move.to)} нет встречных или соседних пешек соперника.")
        }
        val pawnEnding = (0..63).all { after[it]?.kind in listOf(null, Kind.KING, Kind.PAWN) }
        if (pawnEnding) {
            val otherKing = after.king(enemy)
            val distance = kotlin.math.abs(file(king) - file(otherKing)) + kotlin.math.abs(rank(king) - rank(otherKing))
            if (mover.kind == Kind.KING && distance == 2 && (file(king) == file(otherKing) || rank(king) == rank(otherKing))) {
                add(Motif.OPPOSITION, "Короли стоят через одно поле по одной линии, ход у соперника.")
            }
            if (assessment.quality?.error == true) add(Motif.ENDGAME, "В пешечном окончании ход ухудшил оценку по проверенному варианту.")
        }
    }

    private fun linedPieces(position: Position, from: Int, enemy: Color): List<Pair<Int, Int>> {
        val kind = position[from]?.kind ?: return emptyList()
        if (kind !in listOf(Kind.BISHOP, Kind.ROOK, Kind.QUEEN)) return emptyList()
        return buildList {
            for (dx in -1..1) for (dy in -1..1) {
                if (dx == 0 && dy == 0 || kind == Kind.BISHOP && dx * dy == 0 ||
                    kind == Kind.ROOK && dx * dy != 0) continue
                var x = file(from) + dx
                var y = rank(from) + dy
                var first: Int? = null
                while (x in 0..7 && y in 0..7) {
                    val target = y * 8 + x
                    val piece = position[target]
                    if (piece != null) {
                        if (piece.color != enemy) break
                        if (first != null) { add(first to target); break }
                        first = target
                    }
                    x += dx
                    y += dy
                }
            }
        }
    }

    fun name(kind: Kind) = when (kind) {
        Kind.PAWN -> "пешка"; Kind.KNIGHT -> "конь"; Kind.BISHOP -> "слон"
        Kind.ROOK -> "ладья"; Kind.QUEEN -> "ферзь"; Kind.KING -> "король"
    }
}
