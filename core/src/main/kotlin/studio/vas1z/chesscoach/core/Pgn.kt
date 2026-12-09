package studio.vas1z.chesscoach.core

data class ParsedPgn(val tags: Map<String, String>, val game: Game, val result: String)

object Pgn {
    private val tag = Regex("""(?m)^\s*\[([A-Za-z0-9_]+)\s+"((?:[^"\\]|\\.)*)"\]\s*$""")
    private val token = Regex("""\d+\.{1,3}|1-0|0-1|1/2-1/2|\*|\$\d+|[^\s]+""")
    private val results = setOf("1-0", "0-1", "1/2-1/2", "*")

    fun read(text: String): ParsedPgn {
        val headers = tag.findAll(text).associate { it.groupValues[1] to unescape(it.groupValues[2]) }
        if (headers["SetUp"] == "1") require("FEN" in headers)
        val start = Position.fromFen(headers["FEN"] ?: Position.START)
        val game = Game(start)
        var result: String? = null
        val body = stripAnnotations(tag.replace(text, "\n")).replace(Regex("""(?<=\.)\s*(?=[a-zA-Z0-9])"""), " ")
        for (match in token.findAll(body)) {
            val value = match.value
            if (value.isBlank() || value.startsWith('$') || value.matches(Regex("""\d+\.{1,3}""")) || value == "e.p.") continue
            require(result == null) { "Лишние данные после результата PGN" }
            if (value in results) {
                result = value
                continue
            }
            val san = normal(value)
            val position = game.current
            val selected = position.legalMoves().singleOrNull { normal(position.san(it)) == san }
                ?: throw IllegalArgumentException("Некорректный ход PGN: $value")
            game.push(selected)
        }
        val reported = result ?: headers["Result"] ?: "*"
        require(reported in results && (headers["Result"] == null || headers["Result"] == reported))
        return ParsedPgn(headers, game, reported)
    }

    private fun normal(value: String) = value.replace('0', 'O').trimEnd('!', '?', '+', '#')

    private fun unescape(value: String) = Regex("""\\(["\\])""").replace(value) { it.groupValues[1] }

    private fun stripAnnotations(value: String): String = buildString {
        var comment = false
        var line = false
        var variation = 0
        for (char in value) {
            when {
                line -> if (char == '\n') { line = false; append(' ') }
                comment -> if (char == '}') { comment = false; append(' ') }
                char == ';' -> line = true
                char == '{' -> comment = true
                char == '(' -> variation++
                char == ')' -> {
                    require(variation > 0) { "Незакрытый вариант PGN" }
                    variation--
                    if (variation == 0) append(' ')
                }
                variation == 0 -> append(char)
            }
        }
        require(!comment && variation == 0) { "Незакрытая аннотация PGN" }
    }
}
