package com.chesslens.app.engine

import com.chesslens.app.model.MoveClassification
import com.chesslens.app.model.MoveNode
import com.chesslens.app.model.PlayerStats
import com.chesslens.app.model.PositionEvaluation
import com.chesslens.app.model.ReviewSummary
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

object MoveClassifier {

    fun winPercent(cp: Int): Double =
        50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * cp)) - 1.0)

    fun normalizeScoreCp(cp: Int?, mate: Int?): Int {
        if (mate != null) {
            return when {
                mate > 0 -> 10000
                mate < 0 -> -10000
                else -> 0
            }
        }
        return cp ?: 0
    }

    fun moveAccuracy(winPercentLoss: Double): Double {
        val loss = max(0.0, winPercentLoss)
        return min(100.0, max(0.0, 103.1668 * exp(-0.04354 * loss) - 3.1669))
    }

    data class Result(
        val classification: MoveClassification,
        val expectedPointsLost: Double,
        val winPercentBefore: Double,
        val winPercentAfter: Double,
        val accuracy: Double
    )

    fun classify(
        node: MoveNode,
        evalBefore: PositionEvaluation,
        evalAfter: PositionEvaluation,
        previousEpl: Double?
    ): Result {
        val fenBefore = node.parent?.fen ?: ChessUtils.START_FEN
        val isWhite = fenBefore.split(Regex("\\s+")).getOrNull(1) != "b"
        val winBefore = if (isWhite) evalBefore.winPercentWhite else 100.0 - evalBefore.winPercentWhite
        val winAfter = when {
            node.isCheckmate -> 100.0
            isWhite -> evalAfter.winPercentWhite
            else -> 100.0 - evalAfter.winPercentWhite
        }
        val winLoss = max(0.0, winBefore - winAfter)
        val epl = winLoss / 100.0
        val accuracy = moveAccuracy(winLoss)

        val oppMateNow = if (isWhite) (evalAfter.mate ?: 0) < 0 else (evalAfter.mate ?: 0) > 0
        val oppMateBefore = if (isWhite) (evalBefore.mate ?: 0) < 0 else (evalBefore.mate ?: 0) > 0
        val allowedForcedMate = oppMateNow && !oppMateBefore && winBefore >= 15.0

        val secondMover = evalBefore.secondBestWinPercentMover

        val classification = when {
            // 1. Book (first 20 plies matching ECO database)
            node.ply <= 20 && node.opening != null -> MoveClassification.BOOK

            // 2. Brilliant (material sacrifice verified via chesslib)
            epl <= 0.02 && winBefore < 90.0 && winAfter >= 50.0 && isMaterialSacrifice(fenBefore, node) ->
                MoveClassification.BRILLIANT

            // 3. Great (only strong move, gap >= 15% over MultiPV 2)
            epl <= 0.015 && winBefore < 92.0 && secondMover != null && (winBefore - secondMover) >= 15.0 ->
                MoveClassification.GREAT

            // 4. Best
            (evalBefore.bestMoveUci != null && node.uci == evalBefore.bestMoveUci) || epl <= 0.01 ->
                MoveClassification.BEST

            // 5. Excellent
            epl <= 0.025 -> MoveClassification.EXCELLENT

            // 6. Good
            epl <= 0.05 -> MoveClassification.GOOD

            // 7. Miss (opponent errored previously >= 0.12 and mover failed to punish >= 0.12)
            previousEpl != null && previousEpl >= 0.12 && epl >= 0.12 -> MoveClassification.MISS

            // Allow forced checkmate when not already lost
            allowedForcedMate -> MoveClassification.BLUNDER

            // 8. Inaccuracy
            epl <= 0.10 -> MoveClassification.INACCURACY

            // 9. Mistake
            epl <= 0.20 -> MoveClassification.MISTAKE

            // 10. Blunder
            else -> MoveClassification.BLUNDER
        }

        return Result(classification, epl, winBefore, winAfter, accuracy)
    }

    private fun lowestAttackerValue(board: Board, square: Square, side: Side): Int? {
        val attackers = board.squareAttackedBy(square, side)
        if (attackers == 0L) return null
        var minVal = Int.MAX_VALUE
        for (sq in Square.entries) {
            if (sq == Square.NONE) continue
            if ((attackers and sq.bitboard) != 0L) {
                val p = board.getPiece(sq)
                val v = ChessUtils.pieceValue(p.pieceType)
                if (v in 1 until minVal) minVal = v
            }
        }
        return if (minVal == Int.MAX_VALUE) null else minVal
    }

    private fun isMaterialSacrifice(fenBefore: String, node: MoveNode): Boolean {
        if (node.isCheckmate || node.fromSquare == null || node.toSquare == null) return false
        return try {
            val before = Board().apply { loadFromFen(fenBefore) }
            val after = Board().apply { loadFromFen(node.fen) }
            val moverSide = before.sideToMove
            val oppSide = moverSide.flip()
            val movedPiece = before.getPiece(node.fromSquare)
            val movedVal = ChessUtils.pieceValue(movedPiece.pieceType)
            val capturedVal = ChessUtils.pieceValue(before.getPiece(node.toSquare).pieceType)

            val oppMoves = after.legalMoves()

            // Case 1: Moved non-pawn, non-king piece left en prise or captures lower value piece on defended square
            if (movedVal in 3..9) {
                val capsOnDest = oppMoves.filter { it.to == node.toSquare }
                if (capsOnDest.isNotEmpty()) {
                    val minOpp = capsOnDest.minOf { ChessUtils.pieceValue(after.getPiece(it.from).pieceType) }
                    val defender = lowestAttackerValue(after, node.toSquare, moverSide)
                    if (capturedVal < movedVal && (minOpp < movedVal || defender == null)) {
                        return true
                    }
                    if (capturedVal == 0 && (defender == null || minOpp < movedVal)) {
                        return true
                    }
                }
            }

            // Case 2: Another friendly non-pawn, non-king piece newly left hanging to profitable capture
            for (sq in Square.entries) {
                if (sq == Square.NONE || sq == node.toSquare) continue
                val p = after.getPiece(sq)
                if (p == Piece.NONE || p.pieceSide != moverSide || p.pieceType == PieceType.PAWN || p.pieceType == PieceType.KING) continue
                val v = ChessUtils.pieceValue(p.pieceType)
                val capsNow = oppMoves.filter { it.to == sq }
                if (capsNow.isEmpty()) continue
                val minOppNow = capsNow.minOf { ChessUtils.pieceValue(after.getPiece(it.from).pieceType) }
                val defNow = lowestAttackerValue(after, sq, moverSide)
                if (defNow != null && minOppNow >= v) continue

                val oppBefore = lowestAttackerValue(before, sq, oppSide)
                val defBefore = lowestAttackerValue(before, sq, moverSide)
                val wasProfitableBefore = oppBefore != null && (defBefore == null || oppBefore < v)
                if (!wasProfitableBefore) return true
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun computeSummary(mainLineMoves: List<MoveNode>): ReviewSummary {
        val wCounts = MoveClassification.entries.associateWith { 0 }.toMutableMap()
        val bCounts = MoveClassification.entries.associateWith { 0 }.toMutableMap()
        val wAcc = mutableListOf<Double>()
        val bAcc = mutableListOf<Double>()
        var lastOpening = mainLineMoves.lastOrNull { it.opening != null }?.opening

        for (node in mainLineMoves) {
            val c = node.classification ?: continue
            val isWhite = node.ply % 2 == 1
            if (isWhite) {
                wCounts[c] = (wCounts[c] ?: 0) + 1
                if (c != MoveClassification.BOOK && node.accuracy != null) wAcc.add(node.accuracy)
            } else {
                bCounts[c] = (bCounts[c] ?: 0) + 1
                if (c != MoveClassification.BOOK && node.accuracy != null) bAcc.add(node.accuracy)
            }
            if (node.opening != null) lastOpening = node.opening
        }

        val wAvg = if (wAcc.isEmpty()) 100.0 else wAcc.average()
        val bAvg = if (bAcc.isEmpty()) 100.0 else bAcc.average()
        return ReviewSummary(
            white = PlayerStats(accuracy = (wAvg * 10.0).toInt() / 10.0, counts = wCounts),
            black = PlayerStats(accuracy = (bAvg * 10.0).toInt() / 10.0, counts = bCounts),
            opening = lastOpening
        )
    }
}
