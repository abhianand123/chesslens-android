package com.chesslens.app.engine

import com.chesslens.app.model.GameHeaders
import com.chesslens.app.model.MoveNode
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList

/**
 * Full non-linear branching game tree supporting:
 * - Main line (children[0]) + unlimited nested sidelines (children[1..n])
 * - Promote variation to main line
 * - Delete variation / Delete moves from here
 * - Full PGN import & export with nested parentheses (...) sub-variations and headers
 */
class GameTreeManager(private val openingBook: OpeningBook? = null) {

    var headers: GameHeaders = GameHeaders()
        private set

    var root: MoveNode = createRoot(ChessUtils.START_FEN)
        private set

    var currentNode: MoveNode = root
        private set

    private fun createRoot(fen: String): MoveNode = MoveNode(
        fen = fen,
        san = null,
        uci = null,
        fromSquare = null,
        toSquare = null,
        ply = 0,
        parent = null
    )

    fun loadStartPosition(fen: String = ChessUtils.START_FEN, newHeaders: GameHeaders = GameHeaders()) {
        headers = newHeaders
        root = createRoot(fen)
        currentNode = root
    }

    /**
     * Play a legal move from `currentNode`. If it already exists in `currentNode.children`,
     * advance to it; otherwise append a new MoveNode (creating a sideline if children is non-empty).
     */
    fun playMove(from: Square, to: Square, promotion: Piece = Piece.NONE): MoveNode? {
        val board = Board()
        try {
            board.loadFromFen(currentNode.fen)
        } catch (_: Exception) {
            return null
        }

        val move = board.legalMoves().firstOrNull {
            it.from == from && it.to == to && (promotion == Piece.NONE || it.promotion == promotion)
        } ?: return null

        return playResolvedMove(board, move)
    }

    fun playUciMove(uci: String): MoveNode? {
        val board = Board()
        try {
            board.loadFromFen(currentNode.fen)
        } catch (_: Exception) {
            return null
        }
        val move = ChessUtils.uciToMove(board, uci) ?: return null
        return playResolvedMove(board, move)
    }

    private fun playResolvedMove(board: Board, move: Move): MoveNode {
        val uci = ChessUtils.moveToUci(move)
        val existing = currentNode.children.firstOrNull { it.uci == uci }
        if (existing != null) {
            currentNode = existing
            return existing
        }

        val fenBefore = board.fen
        val capturedPiece = board.getPiece(move.to)
        val isEnPassant =
            board.getPiece(move.from).pieceType == com.github.bhlangonijr.chesslib.PieceType.PAWN &&
                move.from.file != move.to.file &&
                capturedPiece == Piece.NONE
        val isCapture = capturedPiece != Piece.NONE || isEnPassant
        val san = ChessUtils.moveToSan(fenBefore, move)

        board.doMove(move)
        val fenAfter = board.fen

        val sanPath = currentNode.pathFromRoot().mapNotNull { it.san } + san
        val opening = if (currentNode.ply < 22) openingBook?.lookup(sanPath, fenAfter) else null

        val newNode = MoveNode(
            fen = fenAfter,
            san = san,
            uci = uci,
            fromSquare = move.from,
            toSquare = move.to,
            ply = currentNode.ply + 1,
            parent = currentNode,
            opening = opening,
            isCapture = isCapture,
            isCheck = board.isKingAttacked,
            isCheckmate = board.isMated
        )
        currentNode.children.add(newNode)
        currentNode = newNode
        return newNode
    }

    fun goToRoot(): MoveNode {
        currentNode = root
        return currentNode
    }

    fun goBack(): MoveNode {
        currentNode.parent?.let { currentNode = it }
        return currentNode
    }

    fun goForward(): MoveNode {
        currentNode.children.firstOrNull()?.let { currentNode = it }
        return currentNode
    }

    fun goToEndOfCurrentLine(): MoveNode {
        while (currentNode.children.isNotEmpty()) {
            currentNode = currentNode.children[0]
        }
        return currentNode
    }

    fun jumpToNode(node: MoveNode) {
        currentNode = node
    }

    fun backToMainLine(): MoveNode {
        var cur: MoveNode? = currentNode
        while (cur != null && !cur.isInMainLine()) {
            cur = cur.parent
        }
        currentNode = cur ?: root
        return currentNode
    }

    fun mainLineNodes(): List<MoveNode> {
        val list = mutableListOf<MoveNode>()
        var cur = root.children.firstOrNull()
        while (cur != null) {
            list.add(cur)
            cur = cur.children.firstOrNull()
        }
        return list
    }

    /**
     * Promote the variation containing `node` up to index 0 of its branching parent.
     */
    fun promoteVariationToMainLine(node: MoveNode): Boolean {
        var cur: MoveNode = node
        var promoted = false
        while (cur.parent != null) {
            val p = cur.parent ?: break
            val idx = p.children.indexOf(cur)
            if (idx > 0) {
                p.children.removeAt(idx)
                p.children.add(0, cur)
                promoted = true
                break
            }
            cur = p
        }
        return promoted
    }

    /**
     * Delete the entire sideline branch containing `node` (up to the nearest branch point).
     */
    fun deleteVariation(node: MoveNode): Boolean {
        var cur: MoveNode? = node
        while (cur?.parent != null) {
            val p = cur.parent ?: break
            if (p.children.size > 1) {
                p.children.remove(cur)
                if (currentNode.pathFromRoot().contains(cur)) {
                    currentNode = p
                }
                return true
            }
            cur = p
        }
        return false
    }

    /**
     * Delete `node` and all moves following it.
     */
    fun deleteMovesFromHere(node: MoveNode): Boolean {
        val p = node.parent ?: return false
        p.children.remove(node)
        if (currentNode.pathFromRoot().contains(node)) {
            currentNode = p
        }
        return true
    }

    /**
     * Replace a MoveNode inside its parent cleanly (immutable-friendly updates for eval/classification).
     */
    fun updateNodeMetadata(
        target: MoveNode,
        evalCp: Int? = target.evalCp,
        evalMate: Int? = target.evalMate,
        winPercentWhite: Double? = target.winPercentWhite,
        classification: com.chesslens.app.model.MoveClassification? = target.classification,
        bestMoveUci: String? = target.bestMoveUci,
        bestMoveSan: String? = target.bestMoveSan,
        accuracy: Double? = target.accuracy
    ): MoveNode {
        val updated = target.copy(
            evalCp = evalCp,
            evalMate = evalMate,
            winPercentWhite = winPercentWhite,
            classification = classification,
            bestMoveUci = bestMoveUci,
            bestMoveSan = bestMoveSan,
            accuracy = accuracy
        )
        // Re-link children's parent pointers safely via mutation of the original instance isn't needed if we keep node identity?
        // Instead let's update tree pointer cleanly:
        val parent = target.parent
        if (parent != null) {
            val idx = parent.children.indexOf(target)
            if (idx >= 0) parent.children[idx] = updated
        } else if (root === target) {
            root = updated
        }
        val fixedChildren = updated.children.map { child ->
            // Re-point children
            relinkParent(child, updated)
        }
        updated.children.clear()
        updated.children.addAll(fixedChildren)
        if (currentNode.id == updated.id) currentNode = updated
        return updated
    }

    private fun relinkParent(node: MoveNode, newParent: MoveNode): MoveNode {
        val copy = node.copy(parent = newParent, children = mutableListOf())
        for (c in node.children) copy.children.add(relinkParent(c, copy))
        return copy
    }

    /**
     * Export complete PGN with headers, comments, and nested parentheses for variations.
     */
    fun exportPgn(): String {
        val sb = StringBuilder()
        sb.appendLine("[Event \"${headers.event}\"]")
        sb.appendLine("[Site \"${headers.site}\"]")
        sb.appendLine("[Date \"${headers.date}\"]")
        sb.appendLine("[White \"${headers.white}\"]")
        sb.appendLine("[Black \"${headers.black}\"]")
        if (headers.whiteElo.isNotBlank()) sb.appendLine("[WhiteElo \"${headers.whiteElo}\"]")
        if (headers.blackElo.isNotBlank()) sb.appendLine("[BlackElo \"${headers.blackElo}\"]")
        sb.appendLine("[Result \"${headers.result}\"]")
        if (headers.eco.isNotBlank()) sb.appendLine("[ECO \"${headers.eco}\"]")
        if (headers.opening.isNotBlank()) sb.appendLine("[Opening \"${headers.opening}\"]")
        if (root.fen != ChessUtils.START_FEN) {
            sb.appendLine("[SetUp \"1\"]")
            sb.appendLine("[FEN \"${root.fen}\"]")
        }
        sb.appendLine()

        val movetext = StringBuilder()
        appendPgnChildren(root, movetext, forceMoveNumber = true)
        if (movetext.isNotEmpty()) movetext.append(' ')
        movetext.append(headers.result)
        sb.append(movetext.toString().trim())
        return sb.toString()
    }

    private fun appendPgnChildren(parent: MoveNode, sb: StringBuilder, forceMoveNumber: Boolean) {
        if (parent.children.isEmpty()) return
        val main = parent.children[0]
        val isWhiteMove = parent.fen.split(Regex("\\s+")).getOrNull(1) != "b"
        val moveNum = (parent.fen.split(Regex("\\s+")).getOrNull(5)?.toIntOrNull()) ?: ((parent.ply / 2) + 1)

        if (sb.isNotEmpty() && sb.last() != '(') sb.append(' ')
        if (isWhiteMove) {
            sb.append("$moveNum. ")
        } else if (forceMoveNumber) {
            sb.append("$moveNum... ")
        }
        sb.append(main.san ?: "")
        if (!main.comment.isNullOrBlank()) {
            sb.append(" {${main.comment}}")
        }

        // Emit sidelines right after the main move in nested parentheses
        val hasSidelines = parent.children.size > 1
        for (i in 1 until parent.children.size) {
            val side = parent.children[i]
            sb.append(" (")
            if (isWhiteMove) sb.append("$moveNum. ") else sb.append("$moveNum... ")
            sb.append(side.san ?: "")
            if (!side.comment.isNullOrBlank()) sb.append(" {${side.comment}}")
            appendPgnChildren(side, sb, forceMoveNumber = false)
            sb.append(')')
        }

        appendPgnChildren(main, sb, forceMoveNumber = hasSidelines)
    }

    /**
     * Parse full PGN including headers, comments, and arbitrarily nested (...) sub-variations.
     */
    fun importPgn(rawPgn: String) {
        val headerMap = HashMap<String, String>()
        val headerRegex = Regex("""\[(\w+)\s+"([^"]*)"\]""")
        for (m in headerRegex.findAll(rawPgn)) {
            headerMap[m.groupValues[1]] = m.groupValues[2]
        }

        val startFen = headerMap["FEN"]?.takeIf {
            try {
                Board().loadFromFen(it)
                true
            } catch (_: Exception) {
                false
            }
        } ?: ChessUtils.START_FEN

        val parsedHeaders = GameHeaders(
            event = headerMap["Event"] ?: "Imported Game",
            site = headerMap["Site"] ?: "ChessLens",
            date = headerMap["Date"] ?: "????.??.??",
            white = headerMap["White"] ?: "White",
            black = headerMap["Black"] ?: "Black",
            whiteElo = headerMap["WhiteElo"]?.takeIf { it != "?" } ?: "",
            blackElo = headerMap["BlackElo"]?.takeIf { it != "?" } ?: "",
            result = headerMap["Result"] ?: "*",
            termination = headerMap["Termination"] ?: "",
            eco = headerMap["ECO"] ?: "",
            opening = headerMap["Opening"] ?: ""
        )

        loadStartPosition(startFen, parsedHeaders)

        // Strip headers to get movetext
        val body = headerRegex.replace(rawPgn, " ").trim()
        val tokens = tokenizePgn(body)
        parseTokens(tokens, 0, root)
        currentNode = root

        // Infer result if missing
        val endMain = mainLineNodes().lastOrNull()
        if (headers.result == "*" && endMain != null && endMain.isCheckmate) {
            val board = Board().apply { loadFromFen(endMain.fen) }
            headers = headers.copy(result = if (board.sideToMove == Side.WHITE) "0-1" else "1-0")
        }
    }

    private sealed class PgnToken {
        data class MoveSan(val san: String) : PgnToken()
        data class Comment(val text: String) : PgnToken()
        data object OpenParen : PgnToken()
        data object CloseParen : PgnToken()
    }

    private fun tokenizePgn(body: String): List<PgnToken> {
        val out = mutableListOf<PgnToken>()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                c.isWhitespace() -> i++
                c == '(' -> {
                    out.add(PgnToken.OpenParen)
                    i++
                }
                c == ')' -> {
                    out.add(PgnToken.CloseParen)
                    i++
                }
                c == '{' -> {
                    val end = body.indexOf('}', i + 1).takeIf { it >= 0 } ?: body.length
                    out.add(PgnToken.Comment(body.substring(i + 1, end).trim()))
                    i = end + 1
                }
                c == ';' -> {
                    val end = body.indexOf('\n', i + 1).takeIf { it >= 0 } ?: body.length
                    i = end + 1
                }
                else -> {
                    val start = i
                    while (i < body.length && !body[i].isWhitespace() && body[i] !in "(){};") i++
                    val raw = body.substring(start, i)
                    val cleaned = raw
                        .replace(Regex("^\\d+\\.+"), "")
                        .replace(Regex("[!?]+$"), "")
                        .trim()
                    if (
                        cleaned.isNotEmpty() &&
                        !cleaned.startsWith("$") &&
                        cleaned != "1-0" &&
                        cleaned != "0-1" &&
                        cleaned != "1/2-1/2" &&
                        cleaned != "*" &&
                        !cleaned.matches(Regex("^\\d+\\.*$"))
                    ) {
                        out.add(PgnToken.MoveSan(cleaned))
                    }
                }
            }
        }
        return out
    }

    private fun parseTokens(tokens: List<PgnToken>, startIdx: Int, anchor: MoveNode): Int {
        var i = startIdx
        var cursor = anchor
        var prevParent = anchor

        while (i < tokens.size) {
            when (val tok = tokens[i]) {
                is PgnToken.OpenParen -> {
                    // Branch from prevParent (the position before the last move played)
                    i = parseTokens(tokens, i + 1, prevParent)
                }
                is PgnToken.CloseParen -> return i + 1
                is PgnToken.Comment -> {
                    if (cursor.parent != null) {
                        val updated = cursor.copy(comment = tok.text)
                        val p = cursor.parent ?: break
                        val idx = p.children.indexOf(cursor)
                        if (idx >= 0) p.children[idx] = updated
                        cursor = updated
                    }
                    i++
                }
                is PgnToken.MoveSan -> {
                    val board = Board()
                    try {
                        board.loadFromFen(cursor.fen)
                        val move = resolveSan(board, tok.san)
                        if (move != null) {
                            prevParent = cursor
                            currentNode = cursor
                            cursor = playResolvedMove(board, move)
                        }
                    } catch (_: Exception) {
                        // Skip malformed move token safely
                    }
                    i++
                }
            }
        }
        return i
    }

    private fun resolveSan(board: Board, san: String): Move? {
        return try {
            val ml = MoveList(board.fen)
            ml.loadFromSan(san)
            val m = ml.firstOrNull() ?: return null
            board.legalMoves().firstOrNull {
                it.from == m.from && it.to == m.to &&
                    (m.promotion == Piece.NONE || it.promotion == m.promotion)
            }
        } catch (_: Exception) {
            // Handle castling with zeroes (0-0 / 0-0-0)
            val normalized = san.replace('0', 'O')
            if (normalized != san) resolveSan(board, normalized) else null
        }
    }
}
