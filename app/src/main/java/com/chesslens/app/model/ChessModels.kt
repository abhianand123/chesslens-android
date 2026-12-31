package com.chesslens.app.model

import androidx.compose.ui.graphics.Color
import com.github.bhlangonijr.chesslib.Square
import java.util.UUID

enum class AppMode {
    SELF_ANALYSIS,
    GAME_REVIEW,
    PLAY_BOT
}

enum class MoveClassification(
    val label: String,
    val symbol: String,
    val iconFile: String,
    val color: Color,
    val description: String
) {
    BRILLIANT("Brilliant", "!!", "brilliant.png", Color(0xFF1BADA6), "A brilliant sacrifice that maintains or improves your position."),
    GREAT("Great", "!", "great.png", Color(0xFF2AA6D6), "The only strong move in a critical position."),
    BEST("Best", "★", "best.png", Color(0xFF96BC4B), "The engine's top recommended move."),
    EXCELLENT("Excellent", "👍", "excellent.png", Color(0xFF96BC4B), "Nearly as strong as the best move."),
    GOOD("Good", "✓", "good.png", Color(0xFF96AF8B), "A solid move that keeps your position sound."),
    BOOK("Book", "📖", "book.png", Color(0xFFA88865), "A known opening theory move."),
    INACCURACY("Inaccuracy", "?!", "inaccuracy.png", Color(0xFFF7C045), "Slightly weakens the position."),
    MISTAKE("Mistake", "?", "mistake.png", Color(0xFFE58F2A), "A noticeable error giving the opponent an edge."),
    MISS("Miss", "✕", "miss.png", Color(0xFFCA3431), "Missed a chance to punish the opponent's error."),
    BLUNDER("Blunder", "??", "blunder.png", Color(0xFFCA3431), "A serious blunder that dramatically worsens the position.")
}

data class OpeningInfo(
    val eco: String,
    val name: String
)

data class EngineLine(
    val multipv: Int,
    val depth: Int,
    val scoreCp: Int,          // Always normalized to White's perspective; mate -> ±10000
    val mate: Int? = null,     // White's perspective (positive = White mates)
    val pvUci: List<String> = emptyList(),
    val pvSan: String = ""
)

data class PositionEvaluation(
    val fen: String,
    val depth: Int,
    val scoreCp: Int,
    val mate: Int? = null,
    val winPercentWhite: Double,
    val bestMoveUci: String? = null,
    val secondBestWinPercentMover: Double? = null,
    val lines: List<EngineLine> = emptyList()
)

data class MoveNode(
    val id: String = UUID.randomUUID().toString(),
    val fen: String,
    val san: String?,
    val uci: String?,
    val fromSquare: Square?,
    val toSquare: Square?,
    val ply: Int,
    val parent: MoveNode?,
    val children: MutableList<MoveNode> = mutableListOf(),
    val comment: String? = null,
    val evalCp: Int? = null,
    val evalMate: Int? = null,
    val winPercentWhite: Double? = null,
    val classification: MoveClassification? = null,
    val bestMoveUci: String? = null,
    val bestMoveSan: String? = null,
    val accuracy: Double? = null,
    val opening: OpeningInfo? = null,
    val isCapture: Boolean = false,
    val isCheck: Boolean = false,
    val isCheckmate: Boolean = false
) {
    fun isMainLineChild(): Boolean = parent == null || parent.children.firstOrNull() === this

    fun isInMainLine(): Boolean {
        var cur: MoveNode? = this
        while (cur?.parent != null) {
            if (cur.parent.children.firstOrNull() !== cur) return false
            cur = cur.parent
        }
        return true
    }

    fun pathFromRoot(): List<MoveNode> {
        val list = ArrayList<MoveNode>()
        var cur: MoveNode? = this
        while (cur != null) {
            list.add(cur)
            cur = cur.parent
        }
        list.reverse()
        return list
    }
}

data class GameHeaders(
    val event: String = "Offline Analysis",
    val site: String = "ChessLens Android",
    val date: String = "????.??.??",
    val white: String = "White",
    val black: String = "Black",
    val whiteElo: String = "",
    val blackElo: String = "",
    val result: String = "*",
    val termination: String = "",
    val eco: String = "",
    val opening: String = ""
)

data class PlayerStats(
    val accuracy: Double = 100.0,
    val counts: Map<MoveClassification, Int> = MoveClassification.entries.associateWith { 0 }
)

data class ReviewSummary(
    val white: PlayerStats = PlayerStats(),
    val black: PlayerStats = PlayerStats(),
    val opening: OpeningInfo? = null
)

data class GameEndBadges(
    val winnerSquare: Square? = null,
    val loserSquare: Square? = null,
    val loserIconFile: String? = null,
    val drawWhiteSquare: Square? = null,
    val drawBlackSquare: Square? = null
)

data class RemoteGameItem(
    val id: String,
    val source: String,
    val white: String,
    val whiteElo: Int?,
    val black: String,
    val blackElo: Int?,
    val result: String,
    val searchedIsWhite: Boolean,
    val timeControl: String,
    val date: String,
    val openingName: String?,
    val pgn: String
)

data class ThreatArrow(
    val from: Square,
    val to: Square,
    val uci: String
)

data class BotConfig(
    val skillLevel: Int = 10,     // 0..20
    val humanPlaysWhite: Boolean = true,
    val startFen: String = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
) {
    val estimatedElo: Int
        get() = 800 + skillLevel * 120 // roughly 800..3200
}
