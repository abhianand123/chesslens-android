package com.chesslens.app.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.chesslens.app.engine.ChessUtils
import com.chesslens.app.model.GameEndBadges
import com.chesslens.app.model.ThreatArrow
import com.chesslens.app.ui.theme.BoardThemePalette
import com.chesslens.app.ui.theme.ChessSurface
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Rank
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class BoardArrow(
    val from: Square,
    val to: Square,
    val color: Color,
    val strokeFraction: Float // relative to square size
)

@Composable
fun rememberSvgImageLoader(): ImageLoader {
    val context = LocalContext.current
    return remember(context) { createSvgImageLoader(context) }
}

private var cachedImageLoader: ImageLoader? = null

fun createSvgImageLoader(context: Context): ImageLoader {
    cachedImageLoader?.let { return it }
    return ImageLoader.Builder(context.applicationContext)
        .components { add(SvgDecoder.Factory()) }
        .crossfade(false)
        .build()
        .also { cachedImageLoader = it }
}

@Composable
fun ChessBoardView(
    fen: String,
    flipped: Boolean,
    theme: BoardThemePalette,
    pieceSetId: String,
    lastFrom: Square?,
    lastTo: Square?,
    moveBadge: Pair<Square, String>? = null, // square to icon filename in assets/icons/
    showBadges: Boolean = true,
    gameEndBadges: GameEndBadges? = null,
    bestMoveArrows: List<BoardArrow> = emptyList(),
    threatArrow: ThreatArrow? = null,
    interactive: Boolean = true,
    onMove: (from: Square, to: Square, promotion: Piece) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = rememberSvgImageLoader()
    val density = LocalDensity.current

    val board = remember(fen) {
        Board().apply {
            try {
                loadFromFen(fen)
            } catch (_: Exception) {
                loadFromFen(ChessUtils.START_FEN)
            }
        }
    }

    val legalMoves = remember(fen) { board.legalMoves() }
    val inCheckSquare = remember(fen) {
        if (board.isKingAttacked) board.getKingSquare(board.sideToMove) else Square.NONE
    }

    var selectedSquare by remember(fen) { mutableStateOf<Square?>(null) }
    var dragFrom by remember { mutableStateOf<Square?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var pendingPromo by remember { mutableStateOf<Pair<Square, Square>?>(null) }

    val legalTargetsForSelected = remember(selectedSquare, legalMoves) {
        val sel = selectedSquare ?: return@remember emptySet()
        legalMoves.filter { it.from == sel }.map { it.to }.toSet()
    }

    fun tryAttemptMove(from: Square, to: Square) {
        val matching = legalMoves.filter { it.from == from && it.to == to }
        if (matching.isEmpty()) {
            selectedSquare = if (board.getPiece(to).pieceSide == board.sideToMove && board.getPiece(to) != Piece.NONE) to else null
            return
        }
        val isPromo = matching.any { it.promotion != Piece.NONE }
        if (isPromo) {
            pendingPromo = from to to
        } else {
            selectedSquare = null
            onMove(from, to, Piece.NONE)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
    ) {
        val boardSizePx = with(density) { maxWidth.toPx() }
        val sqPx = boardSizePx / 8f
        val sqDp = maxWidth / 8f

        fun offsetToSquare(offset: Offset): Square? {
            val col = (offset.x / sqPx).toInt()
            val row = (offset.y / sqPx).toInt()
            if (col !in 0..7 || row !in 0..7) return null
            val fileIdx = if (!flipped) col else 7 - col
            val rankIdx = if (!flipped) 7 - row else row
            return Square.squareAt(rankIdx * 8 + fileIdx)
        }

        fun squareToColRow(sq: Square): Pair<Int, Int> {
            val fileIdx = sq.file.ordinal
            val rankIdx = sq.rank.ordinal
            val col = if (!flipped) fileIdx else 7 - fileIdx
            val row = if (!flipped) 7 - rankIdx else rankIdx
            return col to row
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(fen, flipped, interactive) {
                    if (!interactive) return@pointerInput
                    detectTapGestures { offset ->
                        val sq = offsetToSquare(offset) ?: return@detectTapGestures
                        val sel = selectedSquare
                        if (sel == null) {
                            val p = board.getPiece(sq)
                            if (p != Piece.NONE && p.pieceSide == board.sideToMove) {
                                selectedSquare = sq
                            }
                        } else if (sel == sq) {
                            selectedSquare = null
                        } else {
                            tryAttemptMove(sel, sq)
                        }
                    }
                }
                .pointerInput(fen, flipped, interactive) {
                    if (!interactive) return@pointerInput
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val sq = offsetToSquare(startOffset) ?: return@detectDragGestures
                            val p = board.getPiece(sq)
                            if (p != Piece.NONE && p.pieceSide == board.sideToMove) {
                                dragFrom = sq
                                selectedSquare = sq
                                dragPosition = startOffset
                            }
                        },
                        onDrag = { change, _ ->
                            if (dragFrom != null) {
                                change.consume()
                                dragPosition = change.position
                            }
                        },
                        onDragEnd = {
                            val from = dragFrom
                            val to = offsetToSquare(dragPosition)
                            dragFrom = null
                            if (from != null && to != null && from != to) {
                                tryAttemptMove(from, to)
                            }
                        },
                        onDragCancel = { dragFrom = null }
                    )
                }
        ) {
            // 1. Squares, highlights, coordinates, and legal move dots
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (row in 0..7) {
                    for (col in 0..7) {
                        val isLight = (row + col) % 2 == 0
                        val fileIdx = if (!flipped) col else 7 - col
                        val rankIdx = if (!flipped) 7 - row else row
                        val sq = Square.squareAt(rankIdx * 8 + fileIdx)

                        val baseColor = if (isLight) theme.lightSquare else theme.darkSquare
                        val topLeft = Offset(col * sqPx, row * sqPx)
                        drawRect(color = baseColor, topLeft = topLeft, size = androidx.compose.ui.geometry.Size(sqPx, sqPx))

                        if (sq == lastFrom || sq == lastTo) {
                            drawRect(
                                color = Color(0x70FFFF33),
                                topLeft = topLeft,
                                size = androidx.compose.ui.geometry.Size(sqPx, sqPx)
                            )
                        }
                        if (sq == selectedSquare) {
                            drawRect(
                                color = Color(0x88FFFF33),
                                topLeft = topLeft,
                                size = androidx.compose.ui.geometry.Size(sqPx, sqPx)
                            )
                        }
                        if (sq == inCheckSquare) {
                            drawCircle(
                                color = Color(0xCCFF1E1E),
                                radius = sqPx * 0.48f,
                                center = Offset(topLeft.x + sqPx / 2f, topLeft.y + sqPx / 2f)
                            )
                        }
                        if (sq in legalTargetsForSelected) {
                            val occupied = board.getPiece(sq) != Piece.NONE
                            val center = Offset(topLeft.x + sqPx / 2f, topLeft.y + sqPx / 2f)
                            if (occupied) {
                                drawCircle(
                                    color = Color(0x48000000),
                                    radius = sqPx * 0.42f,
                                    center = center,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = sqPx * 0.09f)
                                )
                            } else {
                                drawCircle(
                                    color = Color(0x42000000),
                                    radius = sqPx * 0.16f,
                                    center = center
                                )
                            }
                        }
                    }
                }
            }

            // 2. Rank & file coordinates along edges
            for (i in 0..7) {
                val rankLabel = if (!flipped) (8 - i).toString() else (i + 1).toString()
                val fileLabel = if (!flipped) ('a' + i).toString() else ('h' - i).toString()
                val rankCoordColor = if (i % 2 == 0) theme.coordLight else theme.coordDark
                val fileCoordColor = if (i % 2 == 0) theme.coordDark else theme.coordLight

                Text(
                    text = rankLabel,
                    color = rankCoordColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.offset(x = 2.dp, y = sqDp * i + 1.dp)
                )
                Text(
                    text = fileLabel,
                    color = fileCoordColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.offset(x = sqDp * (i + 1) - 8.dp, y = sqDp * 8 - 12.dp)
                )
            }

            // 3. SVG Pieces (from file:///android_asset/pieces/{set}/{piece}.svg)
            for (sq in Square.entries) {
                if (sq == Square.NONE || sq == dragFrom) continue
                val piece = board.getPiece(sq)
                val code = ChessUtils.pieceAssetName(piece) ?: continue
                val (col, row) = squareToColRow(sq)
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                        .build(),
                    imageLoader = imageLoader,
                    contentDescription = code,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .offset(x = sqDp * col, y = sqDp * row)
                        .size(sqDp)
                        .padding(1.dp)
                )
            }

            // 4. Arrows Overlay (Best Move MultiPV 1/2/3 Green + Threat Red)
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (arrow in bestMoveArrows) {
                    val (fc, fr) = squareToColRow(arrow.from)
                    val (tc, tr) = squareToColRow(arrow.to)
                    drawBoardArrow(
                        start = Offset((fc + 0.5f) * sqPx, (fr + 0.5f) * sqPx),
                        end = Offset((tc + 0.5f) * sqPx, (tr + 0.5f) * sqPx),
                        color = arrow.color,
                        strokeWidth = sqPx * arrow.strokeFraction,
                        headSize = sqPx * (arrow.strokeFraction * 2.2f).coerceAtLeast(0.28f)
                    )
                }
                if (threatArrow != null) {
                    val (fc, fr) = squareToColRow(threatArrow.from)
                    val (tc, tr) = squareToColRow(threatArrow.to)
                    drawBoardArrow(
                        start = Offset((fc + 0.5f) * sqPx, (fr + 0.5f) * sqPx),
                        end = Offset((tc + 0.5f) * sqPx, (tr + 0.5f) * sqPx),
                        color = Color(0xD2CA3431),
                        strokeWidth = sqPx * 0.14f,
                        headSize = sqPx * 0.34f
                    )
                }
            }

            // 5. Move Quality & Game-End King Badges (file:///android_asset/icons/*.png)
            val badgeSize = sqDp * 0.38f
            if (showBadges && moveBadge != null) {
                val (col, row) = squareToColRow(moveBadge.first)
                AsyncImage(
                    model = "file:///android_asset/icons/${moveBadge.second}",
                    contentDescription = moveBadge.second,
                    modifier = Modifier
                        .offset(x = sqDp * (col + 1) - badgeSize * 0.92f, y = sqDp * row - badgeSize * 0.08f)
                        .size(badgeSize)
                )
            }
            if (gameEndBadges != null) {
                gameEndBadges.winnerSquare?.let { sq ->
                    val (col, row) = squareToColRow(sq)
                    AsyncImage(
                        model = "file:///android_asset/icons/winner.png",
                        contentDescription = "Winner",
                        modifier = Modifier
                            .offset(x = sqDp * (col + 1) - badgeSize * 0.92f, y = sqDp * row - badgeSize * 0.08f)
                            .size(badgeSize)
                    )
                }
                if (gameEndBadges.loserSquare != null && gameEndBadges.loserIconFile != null) {
                    val (col, row) = squareToColRow(gameEndBadges.loserSquare)
                    AsyncImage(
                        model = "file:///android_asset/icons/${gameEndBadges.loserIconFile}",
                        contentDescription = "Result",
                        modifier = Modifier
                            .offset(x = sqDp * (col + 1) - badgeSize * 0.92f, y = sqDp * row - badgeSize * 0.08f)
                            .size(badgeSize)
                    )
                }
                gameEndBadges.drawWhiteSquare?.let { sq ->
                    val (col, row) = squareToColRow(sq)
                    AsyncImage(
                        model = "file:///android_asset/icons/draw_white.png",
                        contentDescription = "Draw",
                        modifier = Modifier
                            .offset(x = sqDp * (col + 1) - badgeSize * 0.92f, y = sqDp * row - badgeSize * 0.08f)
                            .size(badgeSize)
                    )
                }
                gameEndBadges.drawBlackSquare?.let { sq ->
                    val (col, row) = squareToColRow(sq)
                    AsyncImage(
                        model = "file:///android_asset/icons/draw_black.png",
                        contentDescription = "Draw",
                        modifier = Modifier
                            .offset(x = sqDp * (col + 1) - badgeSize * 0.92f, y = sqDp * row - badgeSize * 0.08f)
                            .size(badgeSize)
                    )
                }
            }

            // 6. Floating dragged piece directly under pointer
            val activeDragSq = dragFrom
            if (activeDragSq != null) {
                val code = ChessUtils.pieceAssetName(board.getPiece(activeDragSq))
                if (code != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = code,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (dragPosition.x - sqPx * 0.55f).roundToInt(),
                                    (dragPosition.y - sqPx * 0.65f).roundToInt()
                                )
                            }
                            .size(sqDp * 1.15f)
                    )
                }
            }
        }
    }

    // Promotion Picker Dialog
    pendingPromo?.let { (from, to) ->
        val side = board.sideToMove
        val roles = listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)
        Dialog(onDismissRequest = { pendingPromo = null }) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(ChessSurface)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (role in roles) {
                    val piece = Piece.make(side, role)
                    val code = ChessUtils.pieceAssetName(piece) ?: continue
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF33312C))
                            .clickable {
                                pendingPromo = null
                                selectedSquare = null
                                onMove(from, to, piece)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                                .build(),
                            imageLoader = imageLoader,
                            contentDescription = code,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBoardArrow(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float,
    headSize: Float
) {
    if (start == end) return
    val dx = end.x - start.x
    val dy = end.y - start.y
    val angle = atan2(dy, dx)
    val shaftEnd = Offset(
        end.x - cos(angle) * headSize * 0.72f,
        end.y - sin(angle) * headSize * 0.72f
    )
    drawLine(
        color = color,
        start = start,
        end = shaftEnd,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
    val p1 = Offset(
        end.x - cos(angle - 0.52f) * headSize,
        end.y - sin(angle - 0.52f) * headSize
    )
    val p2 = Offset(
        end.x - cos(angle + 0.52f) * headSize,
        end.y - sin(angle + 0.52f) * headSize
    )
    val path = Path().apply {
        moveTo(end.x, end.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(path, color = color)
}
