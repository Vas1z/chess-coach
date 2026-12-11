package studio.vas1z.chesscoach

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import studio.vas1z.chesscoach.core.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

private val shapes = mapOf(
    PieceSet.MATERIAL to listOf(
        "M11 18 A5 5 0 1 1 21 18 Q24 23 25 25 H7 Q8 22 11 18Z M6 26 H26 V29 H6Z",
        "M6 28 V25 L10 23 Q10 18 16 15 L12 16 L9 19 L5 16 L7 10 L14 5 V2 L19 5 Q26 7 26 15 V23 L28 25 V28Z",
        "M16 3 C20 7 24 11 24 15 Q24 20 20 21 L23 24 H9 L12 21 Q8 19 8 15 Q8 10 16 3Z M6 26 H26 V29 H6Z",
        "M6 5 H11 V9 H14 V5 H18 V9 H21 V5 H26 V13 L22 16 V23 L26 25 V29 H6 V25 L10 23 V16 L6 13Z",
        "M4 8 L10 13 L11 5 L16 12 L21 5 L22 13 L28 8 L24 23 H8Z M7 25 H25 V29 H7Z",
        "M14 2 H18 V6 H23 V9 H18 V12 Q26 11 26 19 L22 24 H10 L6 19 Q6 11 14 12 V9 H9 V6 H14Z M7 26 H25 V29 H7Z",
    ),
    PieceSet.MINIMAL to listOf(
        "M16 7 A6 6 0 1 0 16 19 A6 6 0 1 0 16 7Z M9 20 H23 L26 28 H6Z",
        "M6 27 L14 16 H6 L18 4 L25 10 L28 27Z",
        "M16 4 L25 15 L19 24 H13 L7 15Z M8 26 H24 V29 H8Z",
        "M6 6 H12 V10 H20 V6 H26 V13 L22 16 V23 H10 V16 L6 13Z M7 25 H25 V29 H7Z",
        "M4 8 L11 14 L16 5 L21 14 L28 8 L24 25 H8Z M8 27 H24 V29 H8Z",
        "M14 3 H18 V7 H22 V10 H18 V14 H25 V25 H7 V14 H14 V10 H10 V7 H14Z M7 27 H25 V29 H7Z",
    ),
    PieceSet.CLASSIC to listOf(
        "M16 5 C12 5 10 8 11 12 Q9 13 10 16 L13 18 Q12 23 8 24 L7 28 H25 L24 24 Q20 23 19 18 L22 16 Q23 13 21 12 C22 8 20 5 16 5Z",
        "M7 28 L9 25 H12 C10 19 15 16 18 12 L13 15 L9 19 L5 16 L7 11 L9 10 L11 6 L15 5 L15 2 L20 5 C27 7 28 16 25 22 L24 25 H27 L29 28Z",
        "M16 4 A2 2 0 1 1 16 1 A2 2 0 1 1 16 4Z M16 5 C11 8 7 12 8 17 Q9 20 13 21 L12 23 H20 L19 21 Q23 20 24 17 C25 12 21 8 16 5Z M6 26 Q11 23 16 25 Q21 23 26 26 L25 29 H7Z",
        "M5 5 H10 V8 H13 V5 H19 V8 H22 V5 H27 V12 L22 15 H21 V23 L25 24 L27 28 H5 L7 24 L11 23 V15 H10 L5 12Z",
        "M4 6 A2 2 0 1 0 4 10 A2 2 0 1 0 4 6Z M16 2 A2 2 0 1 0 16 6 A2 2 0 1 0 16 2Z M28 6 A2 2 0 1 0 28 10 A2 2 0 1 0 28 6Z M4 11 L10 15 L10 8 L16 14 L22 8 L22 15 L28 11 L23 23 Q16 21 9 23Z M8 25 Q16 22 24 25 L26 29 H6Z",
        "M14 2 H18 V6 H22 V9 H18 V13 C21 11 28 12 27 18 Q26 22 23 24 Q16 22 9 24 Q4 21 5 17 C5 12 11 11 14 13 V9 H10 V6 H14Z M7 26 Q16 23 25 26 L26 29 H6Z",
    ),
)

private val piecePaths by lazy { shapes.mapValues { (_, paths) -> paths.map(PathParser::createPathFromPathData) } }

private class PiecePaints(white: Boolean, set: PieceSet) {
    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = if (white) 0xFFFFFBEC.toInt() else 0xFF25372D.toInt()
    }
    val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = if (set == PieceSet.MINIMAL) 0.8f else 1.15f
        strokeJoin = android.graphics.Paint.Join.ROUND
        color = if (white) 0xFF354D3E.toInt() else 0xFFC6DACE.toInt()
    }
    val detail = android.graphics.Paint(border).apply {
        color = if (white) border.color else 0xFFE1E9D7.toInt()
        style = android.graphics.Paint.Style.FILL
    }
}

private fun DrawScope.drawPiece(
    piece: Piece, set: PieceSet, paints: PiecePaints, x: Float, y: Float, width: Float, height: Float,
) {
    val path = piecePaths.getValue(set)[piece.kind.ordinal]
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.save()
        native.translate(x, y)
        native.scale(width / 32f, height / 32f)
        native.drawPath(path, paints.fill)
        native.drawPath(path, paints.border)
        when (piece.kind) {
            Kind.KNIGHT -> native.drawCircle(13f, 10.5f, 1.05f, paints.detail)
            Kind.BISHOP -> native.drawLine(18f, 8.5f, 14f, 15f, paints.detail)
            else -> Unit
        }
        native.restore()
    }
}

@Composable
fun PieceIcon(piece: Piece, set: PieceSet, modifier: Modifier = Modifier) {
    val paints = remember(piece.color, set) { PiecePaints(piece.color == Color.WHITE, set) }
    Canvas(modifier) { drawPiece(piece, set, paints, 0f, 0f, size.width, size.height) }
}

@Composable
fun Chessboard(
    position: Position,
    settings: Settings,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    last: Move? = null,
    arrow: Move? = null,
    onMove: ((Move) -> Unit)? = null,
) {
    var selected by remember(position, flipped) { mutableStateOf<Int?>(null) }
    var requested by remember(position) { mutableStateOf<List<Move>>(emptyList()) }
    var dragFrom by remember(position) { mutableStateOf<Int?>(null) }
    var dragPoint by remember(position) { mutableStateOf<Offset?>(null) }
    val haptic = LocalHapticFeedback.current
    val moves = remember(position, onMove != null) { if (onMove != null) position.legalMoves() else emptyList() }
    val checked = remember(position) { position.king(position.turn).takeIf { position.inCheck() } }
    val targetSquares = remember(moves, selected) { moves.filter { it.from == selected }.mapTo(mutableSetOf()) { it.to } }
    val light = MaterialTheme.colorScheme.secondaryContainer
    val dark = MaterialTheme.colorScheme.primary
    val lastColor = MaterialTheme.colorScheme.tertiaryContainer
    val selectedColor = MaterialTheme.colorScheme.tertiary
    val checkedColor = MaterialTheme.colorScheme.errorContainer
    val coordinateLight = MaterialTheme.colorScheme.onSecondaryContainer
    val coordinateDark = MaterialTheme.colorScheme.onPrimary

    fun index(row: Int, column: Int): Int = if (flipped) row * 8 + (7 - column) else (7 - row) * 8 + column
    fun offsetIndex(point: Offset, width: Float): Int? {
        val cell = width / 8
        if (point.x !in 0f..<width || point.y !in 0f..<width) return null
        return index((point.y / cell).toInt(), (point.x / cell).toInt())
    }
    fun complete(from: Int, to: Int): Boolean {
        val options = moves.filter { it.from == from && it.to == to }
        if (options.isEmpty()) return false
        if (options.size == 1) {
            if (settings.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onMove?.invoke(options.single())
        } else requested = options
        selected = null
        return true
    }

    val moveCallback by rememberUpdatedState(::complete)
    val drag = if (onMove != null) Modifier.pointerInput(position, flipped) {
        detectDragGestures(
            onDragStart = { point ->
                val from = offsetIndex(point, size.width.toFloat())
                dragFrom = from?.takeIf { position[it]?.color == position.turn }
                if (dragFrom != null) { selected = dragFrom; dragPoint = point }
            },
            onDragEnd = {
                val from = dragFrom
                val to = dragPoint?.let { offsetIndex(it, size.width.toFloat()) }
                if (from != null && to != null) moveCallback(from, to)
                dragFrom = null
                dragPoint = null
            },
            onDragCancel = { dragFrom = null; dragPoint = null },
            onDrag = { change, _ ->
                if (dragFrom != null) {
                    change.consume()
                    dragPoint = change.position
                }
            },
        )
    } else Modifier
    BoxWithConstraints(modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).then(drag)) {
        val cell = maxWidth / 8
        Column(Modifier.fillMaxSize()) {
            for (row in 0..7) {
                Row(Modifier.weight(1f)) {
                    for (column in 0..7) {
                        val square = index(row, column)
                        val piece = position[square]
                        val pale = (row + column) % 2 == 0
                        val base = if (pale) light else dark
                        val background = when {
                            square == checked -> checkedColor
                            square == selected -> selectedColor
                            square == last?.from || square == last?.to -> lastColor
                            else -> base
                        }
                        val coord = if (background == dark || background == selectedColor) coordinateDark else coordinateLight
                        val touch = if (onMove == null) Modifier else Modifier.clickable(role = Role.Button) {
                            val from = selected
                            if (from == null || !complete(from, square)) selected = square.takeIf { piece?.color == position.turn && it != from }
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().background(background).semantics {
                            contentDescription = squareName(square) + (piece?.let {
                                ", ${CoachEngine.name(it.kind)}, ${if (it.color == Color.WHITE) "белые" else "чёрные"}"
                            } ?: ", пусто")
                        }.then(touch)) {
                            if (column == 0) Text(squareName(square).last().toString(), Modifier.align(Alignment.TopStart).padding(start = 2.dp),
                                color = coord, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1)
                            if (row == 7) Text(squareName(square).first().toString(), Modifier.align(Alignment.BottomEnd).padding(end = 2.dp),
                                color = coord, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1)
                            if (square in targetSquares) {
                                if (piece == null) Box(Modifier.align(Alignment.Center).size(cell * 0.24f)
                                    .background(selectedColor.copy(alpha = 0.65f), RoundedCornerShape(50)))
                                else Box(Modifier.fillMaxSize().padding(2.dp).border(2.dp, selectedColor, RoundedCornerShape(8.dp)))
                            }
                        }
                    }
                }
            }
        }
        fun columnOf(square: Int) = if (flipped) 7 - file(square) else file(square)
        fun rowOf(square: Int) = if (flipped) rank(square) else 7 - rank(square)
        val animated = last?.takeIf { settings.animate && position[it.to] != null }
        val pieceSet = settings.pieces
        val whitePaint = remember(pieceSet) { PiecePaints(true, pieceSet) }
        val blackPaint = remember(pieceSet) { PiecePaints(false, pieceSet) }
        val hidden = dragFrom
        Canvas(Modifier.matchParentSize()) {
            val tile = size.width / 8f
            val icon = tile * 0.84f
            for (square in 0..63) {
                val piece = position[square] ?: continue
                if (square == hidden || square == animated?.to) continue
                val paints = if (piece.color == Color.WHITE) whitePaint else blackPaint
                drawPiece(piece, pieceSet, paints, (columnOf(square) + 0.08f) * tile,
                    (rowOf(square) + 0.08f) * tile, icon, icon)
            }
        }
        if (animated != null && hidden != animated.to) {
            val piece = requireNotNull(position[animated.to])
            val progress = remember(animated, position) { Animatable(0f) }
            LaunchedEffect(progress) { progress.animateTo(1f, tween(180)) }
            PieceIcon(piece, pieceSet, Modifier.offset {
                val t = progress.value
                val x = columnOf(animated.from) + (columnOf(animated.to) - columnOf(animated.from)) * t
                val y = rowOf(animated.from) + (rowOf(animated.to) - rowOf(animated.from)) * t
                IntOffset((cell.toPx() * (x + 0.08f)).roundToInt(), (cell.toPx() * (y + 0.08f)).roundToInt())
            }.size(cell * 0.84f))
        }
        hidden?.let { position[it] }?.let { dragged ->
            PieceIcon(dragged, pieceSet, Modifier.offset {
                val point = dragPoint ?: Offset.Zero
                val center = (cell * 0.47f).toPx()
                IntOffset((point.x - center).roundToInt(), (point.y - center).roundToInt())
            }.size(cell * 0.94f))
        }
        if (arrow != null) {
            Canvas(Modifier.matchParentSize()) {
                val unit = size.width / 8
                fun center(square: Int) = Offset((columnOf(square) + 0.5f) * unit, (rowOf(square) + 0.5f) * unit)
                val from = center(arrow.from)
                val to = center(arrow.to)
                val vector = to - from
                val radians = atan2(vector.y, vector.x)
                val wing = unit * 0.23f
                val color = selectedColor.copy(alpha = 0.85f)
                drawLine(color, from, to, unit * 0.11f, StrokeCap.Round)
                for (direction in listOf(-0.65f, 0.65f)) {
                    drawLine(color, to, Offset(to.x - wing * cos(radians + direction), to.y - wing * sin(radians + direction)),
                        unit * 0.11f, StrokeCap.Round)
                }
            }
        }
    }
    if (requested.isNotEmpty()) AlertDialog(
        onDismissRequest = { requested = emptyList() },
        title = { Text("Превращение пешки") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                requested.forEach { option ->
                    val kind = requireNotNull(option.promotion)
                    Box(Modifier.weight(1f).sizeIn(minHeight = 48.dp).clickable(role = Role.Button) {
                        requested = emptyList()
                        onMove?.invoke(option)
                    }.semantics { contentDescription = CoachEngine.name(kind) }, contentAlignment = Alignment.Center) {
                        PieceIcon(Piece(position.turn, kind), settings.pieces, Modifier.size(36.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ requested = emptyList() }) { Text("Отмена") } },
    )
}
