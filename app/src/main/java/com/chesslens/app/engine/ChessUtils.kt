package com.chesslens.app.engine

import com.chesslens.app.model.GameEndBadges
import com.chesslens.app.model.GameHeaders
import com.chesslens.app.model.MoveNode
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Rank
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList
import kotlin.math.abs

object ChessUtils {
    const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    fun pieceValue(type: PieceType?): Int = when (type) {
        PieceType.PAWN -> 1
        PieceType.KNIGHT -> 3
        PieceType.BISHOP -> 3
        PieceType.ROOK -> 5
        PieceType.QUEEN -> 9
        PieceType.KING -> 100
        else -> 0
    }

    fun pieceAssetName(piece: Piece): String? {
        if (piece == Piece.NONE) return null
        val color = if (piece.pieceSide == Side.WHITE) "w" else "b"
        val letter = when (piece.pieceType) {
            PieceType.PAWN -> "P"
            PieceType.KNIGHT -> "N"
            PieceType.BISHOP -> "B"
            PieceType.ROOK -> "R"
            PieceType.QUEEN -> "Q"
            PieceType.KING -> "K"
            else -> return null
        }
        return "$color$letter"
    }

    fun uciToMove(board: Board, uci: String): Move? {
        val clean = uci.trim().lowercase()
        if (clean.length < 4) return null
        return try {
            val from = Square.fromValue(clean.substring(0, 2).uppercase())
            val to = Square.fromValue(clean.substring(2, 4).uppercase())
            val promo = if (clean.length >= 5) {
                val side = board.sideToMove
                when (clean[4]) {
                    'q' -> if (side == Side.WHITE) Piece.WHITE_QUEEN else Piece.BLACK_QUEEN
                    'r' -> if (side == Side.WHITE) Piece.WHITE_ROOK else Piece.BLACK_ROOK
                    'b' -> if (side == Side.WHITE) Piece.WHITE_BISHOP else Piece.BLACK_BISHOP
                    'n' -> if (side == Side.WHITE) Piece.WHITE_KNIGHT else Piece.BLACK_KNIGHT
                    else -> Piece.NONE
                }
            } else {
                Piece.NONE
            }
            val legal = board.legalMoves()
            legal.firstOrNull { it.from == from && it.to == to && (promo == Piece.NONE || it.promotion == promo) }
        } catch (_: Exception) {
            null
        }
    }

    fun moveToUci(move: Move): String {
        val promo = when (move.promotion?.pieceType) {
            PieceType.QUEEN -> "q"
            PieceType.ROOK -> "r"
            PieceType.BISHOP -> "b"
            PieceType.KNIGHT -> "n"
            else -> ""
        }
        return "${move.from.value().lowercase()}${move.to.value().lowercase()}$promo"
    }

    fun moveToSan(fenBefore: String, move: Move): String {
        return try {
            val list = MoveList(fenBefore)
            list.add(move)
            val sanStr = list.toSanWithMoveNumbers()
            // Extract just the last token (SAN move without move number)
            val tokens = sanStr.trim().split(Regex("\\s+")).filter { it.isNotBlank() && !it.matches(Regex("\\d+\\.+")) }
            tokens.lastOrNull() ?: moveToUci(move)
        } catch (_: Exception) {
            moveToUci(move)
        }
    }

    /**
     * Format a list of UCI moves starting from `fen` as numbered SAN text (e.g. "1...c5 2. Nf3 d6").
     */
    fun pvUciToFormattedSan(fen: String, pvUci: List<String>, maxMoves: Int = 8): String {
        val board = Board()
        try {
            board.loadFromFen(fen)
        } catch (_: Exception) {
            return ""
        }
        val sb = StringBuilder()
        val limit = minOf(pvUci.size, maxMoves)
        for (i in 0 until limit) {
            val m = uciToMove(board, pvUci[i]) ?: break
            val isWhite = board.sideToMove == Side.WHITE
            val moveNo = board.moveCounter
            val san = moveToSan(board.fen, m)
            if (sb.isNotEmpty()) sb.append(' ')
            if (isWhite) {
                sb.append("$moveNo. $san")
            } else if (i == 0) {
                sb.append("$moveNo...$san")
            } else {
                sb.append(san)
            }
            board.doMove(m)
        }
        return sb.toString()
    }

    fun fenFirst4(fen: String): String =
        fen.trim().split(Regex("\\s+")).take(4).joinToString(" ")

    /**
     * Returns the FEN with active side flipped and en-passant cleared, for opponent threat query.
     */
    fun flipSideToMoveFen(fen: String): String? {
        val parts = fen.trim().split(Regex("\\s+")).toMutableList()
        if (parts.size < 4) return null
        // Don't query threat if the moving side's king is currently in check (illegal flipped position)
        try {
            val b = Board()
            b.loadFromFen(fen)
            if (b.isKingAttacked) return null
        } catch (_: Exception) {
            return null
        }
        parts[1] = if (parts[1] == "w") "b" else "w"
        parts[3] = "-"
        val flipped = parts.joinToString(" ")
        return try {
            val check = Board()
            check.loadFromFen(flipped)
            if (check.isKingAttacked) null else flipped
        } catch (_: Exception) {
            null
        }
    }

    fun computeMaterialAdvantage(fen: String): Triple<List<Piece>, List<Piece>, Int> {
        val board = Board()
        try {
            board.loadFromFen(fen)
        } catch (_: Exception) {
            return Triple(emptyList(), emptyList(), 0)
        }

        val startCounts = mapOf(
            PieceType.QUEEN to 1,
            PieceType.ROOK to 2,
            PieceType.BISHOP to 2,
            PieceType.KNIGHT to 2,
            PieceType.PAWN to 8
        )
        val presentW = mutableMapOf<PieceType, Int>().withDefault { 0 }
        val presentB = mutableMapOf<PieceType, Int>().withDefault { 0 }

        for (sq in Square.entries) {
            if (sq == Square.NONE) continue
            val p = board.getPiece(sq)
            if (p == Piece.NONE || p.pieceType == PieceType.KING) continue
            if (p.pieceSide == Side.WHITE) presentW[p.pieceType] = presentW.getValue(p.pieceType) + 1
            else presentB[p.pieceType] = presentB.getValue(p.pieceType) + 1
        }

        val order = listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT, PieceType.PAWN)
        var wPts = 0
        var bPts = 0
        val whiteCaptured = mutableListOf<Piece>()
        val blackCaptured = mutableListOf<Piece>()

        for (t in order) {
            val wc = presentW.getValue(t)
            val bc = presentB.getValue(t)
            wPts += wc * pieceValue(t)
            bPts += bc * pieceValue(t)
            val missingB = (startCounts.getValue(t) - bc).coerceAtLeast(0)
            val missingW = (startCounts.getValue(t) - wc).coerceAtLeast(0)
            repeat(missingB) { whiteCaptured.add(Piece.make(Side.BLACK, t)) }
            repeat(missingW) { blackCaptured.add(Piece.make(Side.WHITE, t)) }
        }
        return Triple(whiteCaptured, blackCaptured, wPts - bPts)
    }

    fun findKingSquare(fen: String, side: Side): Square? {
        return try {
            val board = Board()
            board.loadFromFen(fen)
            val king = board.getKingSquare(side)
            if (king == Square.NONE) null else king
        } catch (_: Exception) {
            null
        }
    }

    fun computeGameEndBadges(node: MoveNode, headers: GameHeaders): GameEndBadges? {
        if (node.children.isNotEmpty() || node.ply == 0) return null
        val result = headers.result
        if (result == "*") return null

        val wk = findKingSquare(node.fen, Side.WHITE) ?: return null
        val bk = findKingSquare(node.fen, Side.BLACK) ?: return null

        if (result == "1/2-1/2") {
            return GameEndBadges(drawWhiteSquare = wk, drawBlackSquare = bk)
        }
        val whiteWon = result == "1-0"
        val winnerSq = if (whiteWon) wk else bk
        val loserSq = if (whiteWon) bk else wk
        val loserColor = if (whiteWon) "black" else "white"
        val term = headers.termination.lowercase()
        val loserIcon = when {
            node.isCheckmate || term.contains("checkmate") || term.contains("mate") -> "checkmate_$loserColor.png"
            term.contains("time") || term.contains("flag") -> "timeout_$loserColor.png"
            else -> "resign_$loserColor.png"
        }
        return GameEndBadges(winnerSquare = winnerSq, loserSquare = loserSq, loserIconFile = loserIcon)
    }

    /**
     * Strict validation gate for Custom Board Editor:
     * - Strictly 1 White King and 1 Black King
     * - Kings are NOT adjacent
     * - Zero pawns on Ranks 1 & 8
     */
    fun validateEditorPosition(pieces: Map<Square, Piece>): String? {
        var wk: Square? = null
        var bk: Square? = null
        var wkCount = 0
        var bkCount = 0

        for ((sq, piece) in pieces) {
            if (piece == Piece.WHITE_KING) {
                wkCount++
                wk = sq
            } else if (piece == Piece.BLACK_KING) {
                bkCount++
                bk = sq
            } else if (piece.pieceType == PieceType.PAWN) {
                if (sq.rank == Rank.RANK_1 || sq.rank == Rank.RANK_8) {
                    return "Pawns cannot be placed on Rank 1 or Rank 8."
                }
            }
        }
        if (wkCount != 1) return "Board must have strictly 1 White King (found $wkCount)."
        if (bkCount != 1) return "Board must have strictly 1 Black King (found $bkCount)."
        if (wk != null && bk != null) {
            val df = abs(wk.file.ordinal - bk.file.ordinal)
            val dr = abs(wk.rank.ordinal - bk.rank.ordinal)
            if (df <= 1 && dr <= 1) {
                return "Kings cannot be adjacent to each other."
            }
        }
        return null
    }

    fun buildFenFromEditor(
        pieces: Map<Square, Piece>,
        whiteToMove: Boolean,
        whiteCastleK: Boolean,
        whiteCastleQ: Boolean,
        blackCastleK: Boolean,
        blackCastleQ: Boolean
    ): String {
        val sb = StringBuilder()
        for (rankIdx in 7 downTo 0) {
            var empty = 0
            for (fileIdx in 0..7) {
                val sq = Square.squareAt(rankIdx * 8 + fileIdx)
                val p = pieces[sq] ?: Piece.NONE
                if (p == Piece.NONE) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(p.fenSymbol)
                }
            }
            if (empty > 0) sb.append(empty)
            if (rankIdx > 0) sb.append('/')
        }
        sb.append(if (whiteToMove) " w " else " b ")
        val castling = buildString {
            if (whiteCastleK) append('K')
            if (whiteCastleQ) append('Q')
            if (blackCastleK) append('k')
            if (blackCastleQ) append('q')
        }
        sb.append(if (castling.isEmpty()) "-" else castling)
        sb.append(" - 0 1")
        return sb.toString()
    }

    fun formatEvalScore(scoreCp: Int, mate: Int?): String {
        if (mate != null) {
            if (mate == 0) return "#"
            return if (mate > 0) "M$mate" else "-M${abs(mate)}"
        }
        if (abs(scoreCp) >= 9900) {
            return if (scoreCp > 0) "M" else "-M"
        }
        val pawns = scoreCp / 100.0
        return if (abs(pawns) < 0.05) "0.0"
        else if (pawns > 0) "+%.1f".format(pawns)
        else "%.1f".format(pawns)
    }

    fun parseSquaresFromFen(fen: String): Map<Square, Piece> {
        val map = HashMap<Square, Piece>()
        val board = Board()
        try {
            board.loadFromFen(fen)
        } catch (_: Exception) {
            board.loadFromFen(START_FEN)
        }
        for (sq in Square.entries) {
            if (sq == Square.NONE) continue
            val p = board.getPiece(sq)
            if (p != Piece.NONE) map[sq] = p
        }
        return map
    }
}
