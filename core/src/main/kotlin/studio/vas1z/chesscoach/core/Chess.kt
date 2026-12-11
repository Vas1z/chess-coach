package studio.vas1z.chesscoach.core

enum class Color { WHITE, BLACK; val other get() = if (this == WHITE) BLACK else WHITE }
enum class Kind(val symbol: Char, val value: Int) {
    PAWN('P', 100), KNIGHT('N', 320), BISHOP('B', 330), ROOK('R', 500), QUEEN('Q', 900), KING('K', 0)
}
data class Piece(val color: Color, val kind: Kind) {
    val fen get() = if (color == Color.WHITE) kind.symbol else kind.symbol.lowercaseChar()
}
fun file(square: Int) = square % 8
fun rank(square: Int) = square / 8
fun squareName(square: Int): String {
    require(square in 0..63)
    return "${'a' + file(square)}${'1' + rank(square)}"
}
fun square(text: String): Int {
    require(text.length == 2 && text[0] in 'a'..'h' && text[1] in '1'..'8')
    return (text[1] - '1') * 8 + (text[0] - 'a')
}

data class Move(val from: Int, val to: Int, val promotion: Kind? = null) {
    val uci get() = squareName(from) + squareName(to) + (promotion?.symbol?.lowercaseChar()?.toString() ?: "")
}

class Position private constructor(
    private val board: Array<Piece?>,
    val turn: Color,
    private val castling: Int,
    val enPassant: Int?,
    val halfmove: Int,
    val fullmove: Int,
) {
    operator fun get(square: Int): Piece? = board[square]

    val fen: String get() = "${placement()} ${if (turn == Color.WHITE) "w" else "b"} ${rights()} ${enPassant?.let(::squareName) ?: "-"} $halfmove $fullmove"
    @Volatile private var repetitionCache: String? = null
    val repetitionKey: String get() {
        repetitionCache?.let { return it }
        val ep = enPassant?.takeIf { target ->
            legalMoves().any { it.to == target && this[it.from]?.kind == Kind.PAWN && file(it.from) != file(target) }
        }
        return "${placement()} $turn ${rights()} ${ep?.let(::squareName) ?: "-"}".also { repetitionCache = it }
    }

    private fun placement(): String = (7 downTo 0).joinToString("/") { row ->
        buildString {
            var empty = 0
            for (column in 0..7) {
                val piece = this@Position[row * 8 + column]
                if (piece == null) empty++ else {
                    if (empty > 0) append(empty)
                    empty = 0
                    append(piece.fen)
                }
            }
            if (empty > 0) append(empty)
        }
    }

    private fun rights(): String = "KQkq".filterIndexed { index, _ ->
        castling and (1 shl index) != 0
    }.ifEmpty { "-" }

    fun king(color: Color): Int = board.indexOf(Piece(color, Kind.KING))
    fun inCheck(color: Color = turn): Boolean = attacked(king(color), color.other)

    fun attacksFrom(from: Int, target: Int): Boolean {
        if (from == target) return false
        val piece = this[from] ?: return false
        val dx = file(target) - file(from)
        val dy = rank(target) - rank(from)
        val ax = kotlin.math.abs(dx)
        val ay = kotlin.math.abs(dy)
        when (piece.kind) {
            Kind.PAWN -> return ax == 1 && dy == if (piece.color == Color.WHITE) 1 else -1
            Kind.KNIGHT -> return ax * ay == 2
            Kind.KING -> return maxOf(ax, ay) == 1
            Kind.BISHOP -> if (ax != ay) return false
            Kind.ROOK -> if (dx != 0 && dy != 0) return false
            Kind.QUEEN -> if (dx != 0 && dy != 0 && ax != ay) return false
        }
        val step = dx.compareTo(0) + dy.compareTo(0) * 8
        var position = from + step
        while (position != target) {
            if (this[position] != null) return false
            position += step
        }
        return true
    }

    fun attackers(target: Int, by: Color): List<Int> =
        board.indices.filter { this[it]?.color == by && attacksFrom(it, target) }

    fun attacked(target: Int, by: Color): Boolean =
        board.indices.any { this[it]?.color == by && attacksFrom(it, target) }

    @Volatile private var legalCache: List<Move>? = null

    fun legalMoves(): List<Move> = legalCache ?: java.util.Collections.unmodifiableList(generateLegalMoves())
        .also { legalCache = it }

    private fun generateLegalMoves() = pseudoMoves().filter { move -> !applyUnchecked(move).inCheck(turn) }

    private fun pseudoMoves(): List<Move> = buildList {
        for (from in board.indices) {
            val piece = this@Position[from] ?: continue
            if (piece.color != turn) continue
            val x = file(from)
            val y = rank(from)
            fun target(dx: Int, dy: Int): Int? {
                val column = x + dx
                val row = y + dy
                return if (column in 0..7 && row in 0..7) row * 8 + column else null
            }
            fun addPawn(to: Int) {
                if (rank(to) in listOf(0, 7)) promotions.forEach { add(Move(from, to, it)) }
                else add(Move(from, to))
            }
            fun ray(directions: List<Pair<Int, Int>>, distance: Int) {
                for ((dx, dy) in directions) {
                    for (step in 1..distance) {
                        val to = target(dx * step, dy * step) ?: break
                        val occupied = this@Position[to]
                        if (occupied?.color != turn && occupied?.kind != Kind.KING) add(Move(from, to))
                        if (occupied != null) break
                    }
                }
            }
            when (piece.kind) {
                Kind.PAWN -> {
                    val dy = if (turn == Color.WHITE) 1 else -1
                    target(0, dy)?.takeIf { this@Position[it] == null }?.let {
                        addPawn(it)
                        if (y == if (turn == Color.WHITE) 1 else 6) {
                            target(0, 2 * dy)?.takeIf { to -> this@Position[to] == null }?.let { to -> add(Move(from, to)) }
                        }
                    }
                    for (dx in listOf(-1, 1)) {
                        val to = target(dx, dy) ?: continue
                        val victim = this@Position[to]
                        if (victim?.color == turn.other && victim.kind != Kind.KING ||
                            to == enPassant && victim == null && this@Position[to - 8 * dy] == Piece(turn.other, Kind.PAWN)
                        ) addPawn(to)
                    }
                }
                Kind.KNIGHT -> ray(knight, 1)
                Kind.BISHOP -> ray(diagonal, 7)
                Kind.ROOK -> ray(orthogonal, 7)
                Kind.QUEEN -> ray(orthogonal + diagonal, 7)
                Kind.KING -> {
                    ray(orthogonal + diagonal, 1)
                    val home = if (turn == Color.WHITE) 4 else 60
                    val shift = if (turn == Color.WHITE) 0 else 2
                    if (from == home && !inCheck()) {
                        for (direction in listOf(1, -1)) {
                            val mask = 1 shl (shift + if (direction == 1) 0 else 1)
                            val rook = home + if (direction == 1) 3 else -4
                            val clear = if (direction == 1) 1..2 else 1..3
                            val through = home + direction
                            if (castling and mask != 0 && this@Position[rook] == Piece(turn, Kind.ROOK) &&
                                clear.all { this@Position[home + direction * it] == null } &&
                                !applyUnchecked(Move(from, through)).inCheck(turn)
                            ) add(Move(from, home + 2 * direction))
                        }
                    }
                }
            }
        }
    }

    fun move(uci: String): Move = legalMoves().singleOrNull { it.uci == uci }
        ?: throw IllegalArgumentException("Нелегальный ход: $uci")

    fun play(move: Move): Position {
        require(move in legalMoves()) { "Нелегальный ход: ${move.uci}" }
        return applyUnchecked(move)
    }

    private fun applyUnchecked(move: Move): Position {
        val next = board.copyOf()
        val piece = requireNotNull(next[move.from])
        val victim = next[move.to]
        val pawn = piece.kind == Kind.PAWN
        next[move.from] = null
        next[move.to] = if (move.promotion == null) piece else Piece(turn, move.promotion)
        if (pawn && move.to == enPassant && victim == null && file(move.from) != file(move.to)) {
            next[rank(move.from) * 8 + file(move.to)] = null
        }
        var flags = castling
        if (piece.kind == Kind.KING) {
            flags = flags and (if (turn == Color.WHITE) 12 else 3)
            if (kotlin.math.abs(move.to - move.from) == 2) {
                val short = move.to > move.from
                val rook = move.from + if (short) 3 else -4
                next[move.from + if (short) 1 else -1] = next[rook]
                next[rook] = null
            }
        }
        for (changed in listOf(move.from, move.to)) {
            val mask = when (changed) { 7 -> 1; 0 -> 2; 63 -> 4; 56 -> 8; else -> 0 }
            flags = flags and mask.inv()
        }
        val ep = if (pawn && kotlin.math.abs(move.to - move.from) == 16) (move.to + move.from) / 2 else null
        return Position(next, turn.other, flags, ep, if (pawn || victim != null) 0 else halfmove + 1,
            fullmove + if (turn == Color.BLACK) 1 else 0)
    }

    fun san(move: Move): String {
        val legal = legalMoves()
        require(move in legal)
        val piece = requireNotNull(this[move.from])
        val next = applyUnchecked(move)
        val suffix = if (!next.inCheck()) "" else if (next.legalMoves().isEmpty()) "#" else "+"
        if (piece.kind == Kind.KING && kotlin.math.abs(move.to - move.from) == 2) {
            return (if (move.to > move.from) "O-O" else "O-O-O") + suffix
        }
        val pawn = piece.kind == Kind.PAWN
        val takes = this[move.to] != null || pawn && file(move.from) != file(move.to)
        return buildString {
            if (pawn) {
                if (takes) append('a' + file(move.from))
            } else {
                append(piece.kind.symbol)
                val contenders = legal.filter { it.to == move.to && it.from != move.from && this@Position[it.from] == piece }
                if (contenders.isNotEmpty()) {
                    when {
                        contenders.none { file(it.from) == file(move.from) } -> append('a' + file(move.from))
                        contenders.none { rank(it.from) == rank(move.from) } -> append('1' + rank(move.from))
                        else -> append(squareName(move.from))
                    }
                }
            }
            if (takes) append('x')
            append(squareName(move.to))
            move.promotion?.let { append('=').append(it.symbol) }
            append(suffix)
        }
    }

    fun deadByMaterial(): Boolean {
        val nonKings = board.indices.filter { this[it] != null && this[it]?.kind != Kind.KING }
        if (nonKings.isEmpty()) return true
        if (nonKings.size == 1) return this[nonKings.single()]?.kind in listOf(Kind.BISHOP, Kind.KNIGHT)
        return nonKings.all { this[it]?.kind == Kind.BISHOP } &&
            nonKings.map { (file(it) + rank(it)) % 2 }.distinct().size == 1
    }

    fun perft(depth: Int): Long {
        require(depth >= 0)
        if (depth == 0) return 1
        val moves = generateLegalMoves()
        if (depth == 1) return moves.size.toLong()
        return moves.sumOf { applyUnchecked(it).perft(depth - 1) }
    }

    companion object {
        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val promotions = listOf(Kind.QUEEN, Kind.ROOK, Kind.BISHOP, Kind.KNIGHT)
        private val diagonal = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
        private val orthogonal = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        private val knight = listOf(1 to 2, 1 to -2, -1 to 2, -1 to -2, 2 to 1, -2 to 1, 2 to -1, -2 to -1)

        fun fromFen(fen: String = START): Position {
            val fields = fen.trim().split(Regex("\\s+"))
            require(fields.size == 6)
            val rows = fields[0].split('/')
            require(rows.size == 8)
            val board = arrayOfNulls<Piece>(64)
            for ((row, text) in rows.withIndex()) {
                var column = 0
                for (symbol in text) {
                    if (symbol in '1'..'8') {
                        column += symbol.digitToInt()
                    } else {
                        require(column < 8)
                        val kind = Kind.entries.singleOrNull { it.symbol == symbol.uppercaseChar() }
                            ?: throw IllegalArgumentException("Некорректная фигура: $symbol")
                        require(kind != Kind.PAWN || row in 1..6)
                        board[(7 - row) * 8 + column++] = Piece(if (symbol.isUpperCase()) Color.WHITE else Color.BLACK, kind)
                    }
                    require(column <= 8)
                }
                require(column == 8)
            }
            require(Color.entries.all { color -> board.count { it == Piece(color, Kind.KING) } == 1 })
            val turn = when (fields[1]) { "w" -> Color.WHITE; "b" -> Color.BLACK; else -> error("Некорректная очередь хода") }
            require(fields[2] == "-" || fields[2].matches(Regex("K?Q?k?q?")) && fields[2].isNotEmpty())
            val rights = "KQkq".mapIndexed { index, c -> if (c in fields[2]) 1 shl index else 0 }.sum()
            val ep = fields[3].takeUnless { it == "-" }?.let(::square)
            if (ep != null) {
                val dy = if (turn == Color.WHITE) 8 else -8
                require(rank(ep) == (if (turn == Color.WHITE) 5 else 2) && board[ep] == null &&
                    board[ep - dy] == Piece(turn.other, Kind.PAWN) && board[ep + dy] == null)
            }
            val halfmove = fields[4].toInt()
            val fullmove = fields[5].toInt()
            require(halfmove >= 0 && fullmove > 0)
            return Position(board, turn, rights, ep, halfmove, fullmove)
        }
    }
}

enum class Ending { MATE, STALEMATE, DEAD_POSITION, FIVEFOLD, SEVENTY_FIVE, THREEFOLD, FIFTY, RESIGNATION }
data class Outcome(val winner: Color?, val reason: Ending) {
    val pgn get() = when (winner) { Color.WHITE -> "1-0"; Color.BLACK -> "0-1"; null -> "1/2-1/2" }
}

class Game(start: Position = Position.fromFen(), records: List<String> = emptyList()) {
    private val positions = mutableListOf(start)
    private val moves = mutableListOf<Move>()
    val current get() = positions.last()
    val size get() = moves.size
    fun position(ply: Int) = positions[ply]
    fun history(): List<Move> = moves.toList()
    fun moveAt(ply: Int): Move = moves[ply]
    fun san(ply: Int) = positions[ply].san(moves[ply])
    init { records.forEach { push(current.move(it)) } }

    fun push(move: Move) {
        val next = current.play(move)
        moves.add(move)
        positions.add(next)
    }

    fun undo() {
        if (moves.isEmpty()) return
        moves.removeAt(moves.lastIndex)
        positions.removeAt(positions.lastIndex)
    }

    fun automaticOutcome(): Outcome? {
        if (current.legalMoves().isEmpty()) {
            return if (current.inCheck()) Outcome(current.turn.other, Ending.MATE) else Outcome(null, Ending.STALEMATE)
        }
        if (current.deadByMaterial()) return Outcome(null, Ending.DEAD_POSITION)
        if (current.halfmove >= 150) return Outcome(null, Ending.SEVENTY_FIVE)
        if (repetitions() >= 5) return Outcome(null, Ending.FIVEFOLD)
        return null
    }

    fun claimableDraw(after: Move? = null): Outcome? {
        val position = after?.let(current::play) ?: current
        if (repetitions(position) + (if (after == null) 0 else 1) >= 3) return Outcome(null, Ending.THREEFOLD)
        if (position.halfmove >= 100) return Outcome(null, Ending.FIFTY)
        return null
    }

    private fun repetitions(position: Position = current): Int {
        val key = position.repetitionKey
        return positions.takeLast(position.halfmove + 1).count { it.repetitionKey == key }
    }

    fun pgn(outcome: Outcome? = automaticOutcome()): String {
        val result = outcome?.pgn ?: "*"
        val start = positions.first()
        return buildString {
            append("[Event \"ChessCoach\"]\n[Site \"?\"]\n[Date \"????.??.??\"]\n[Round \"?\"]\n")
            append("[White \"Белые\"]\n[Black \"Чёрные\"]\n[Result \"$result\"]\n")
            if (start.fen != Position.START) append("[SetUp \"1\"]\n[FEN \"${start.fen}\"]\n")
            append('\n')
            for (index in moves.indices) {
                val before = positions[index]
                if (before.turn == Color.WHITE) append("${before.fullmove}. ")
                else if (index == 0) append("${before.fullmove}... ")
                append(san(index)).append(' ')
            }
            append(result).append('\n')
        }
    }
}
