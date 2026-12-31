package com.chesslens.app.engine

import android.content.Context
import com.chesslens.app.model.OpeningInfo
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.move.MoveList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Non-blocking Lichess ECO opening book (~3,865 openings).
 * Indexes normalized SAN strings fast on IO thread without blocking the UI thread,
 * and fills the 4-field FEN transposition map asynchronously in the background.
 */
class OpeningBook(private val context: Context) {
    private val bySan = ConcurrentHashMap<String, OpeningInfo>(4096)
    private val byFen4 = ConcurrentHashMap<String, OpeningInfo>(4096)
    private val sanStarted = AtomicBoolean(false)
    private val fenStarted = AtomicBoolean(false)

    @Volatile
    private var sanReady = false

    fun ensureLoaded() {
        if (sanReady) return
        if (!sanStarted.compareAndSet(false, true)) return

        val files = listOf("a.tsv", "b.tsv", "c.tsv", "d.tsv", "e.tsv")
        val pendingFenEntries = ArrayList<Pair<String, OpeningInfo>>(3000)

        for (file in files) {
            try {
                context.assets.open("openings/$file").bufferedReader().useLines { lines ->
                    lines.drop(1).forEach { line ->
                        val parts = line.split('\t')
                        if (parts.size < 3) return@forEach
                        val eco = parts[0].trim()
                        val name = parts[1].trim()
                        val pgn = parts[2].trim()
                        val tokens = tokenizeSan(pgn)
                        if (tokens.isEmpty()) return@forEach
                        val info = OpeningInfo(eco = eco, name = name)
                        bySan.putIfAbsent(normalizeSanKey(tokens), info)
                        if (tokens.size <= 16) {
                            pendingFenEntries.add(pgn to info)
                        }
                    }
                }
            } catch (_: Exception) {
                // Missing asset fallback
            }
        }
        sanReady = true

        // Build FEN transposition map completely off the critical path so move 1 is instant
        if (fenStarted.compareAndSet(false, true)) {
            Thread({
                for ((pgn, info) in pendingFenEntries) {
                    try {
                        val ml = MoveList()
                        ml.loadFromSan(pgn)
                        val b = Board()
                        for (m in ml) b.doMove(m)
                        byFen4.putIfAbsent(ChessUtils.fenFirst4(b.fen), info)
                    } catch (_: Exception) {
                    }
                }
            }, "OpeningBook-FEN").apply { isDaemon = true; start() }
        }
    }

    /**
     * Never blocks the UI thread — returns null cleanly if still warming up.
     */
    fun lookup(sanHistory: List<String>, fen: String? = null): OpeningInfo? {
        if (!sanReady) return null
        if (sanHistory.isNotEmpty()) {
            bySan[normalizeSanKey(sanHistory)]?.let { return it }
        }
        if (fen != null && sanHistory.size <= 20) {
            byFen4[ChessUtils.fenFirst4(fen)]?.let { return it }
        }
        return null
    }

    private fun tokenizeSan(pgnMoves: String): List<String> =
        pgnMoves
            .replace(Regex("\\{[^}]*\\}"), " ")
            .replace(Regex("\\$\\d+"), " ")
            .replace(Regex("\\d+\\.+"), " ")
            .trim()
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[!?]+$"), "").trim() }
            .filter { it.isNotBlank() }

    private fun normalizeSanKey(moves: List<String>): String =
        moves.joinToString(" ") { it.replace(Regex("[!?+#]+$"), "") }
}
