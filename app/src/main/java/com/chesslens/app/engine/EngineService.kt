package com.chesslens.app.engine

import android.content.Context
import com.chesslens.app.model.EngineLine
import com.chesslens.app.model.PositionEvaluation
import com.chesslens.app.model.ThreatArrow
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Native ARM64 Stockfish 19 UCI engine controller running libstockfish19.so via ProcessBuilder.
 * Supports:
 * - Real-time iterative deepening MultiPV=3 streaming (Self-Analysis)
 * - Optional battery-saver movetime cap or fixed depth cap
 * - Opponent Threat Arrow query (flipped side-to-move, MultiPV=1, movetime=350ms)
 * - Sequential full Game Review (MultiPV=2, depth=15) with live progress StateFlow
 * - Play vs. Stockfish Bot (Skill Level 0..20)
 */
class EngineService(private val context: Context) {
    private val engineDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Stockfish19-UCI").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    // Dedicated stop thread so "stop" reaches Stockfish in <1ms even while readLine() blocks engineDispatcher
    private val stopExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Stockfish19-Control").apply { isDaemon = true }
    }
    private val scope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val mutex = Mutex()
    private val writerLock = Any()
    private val searchGeneration = AtomicLong(0L)

    @Volatile
    private var isGoActive = false

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var currentMultiPv = 3
    private var currentSkill = 20
    private var searchJob: Job? = null

    private val _engineReady = MutableStateFlow(false)
    val engineReady: StateFlow<Boolean> = _engineReady.asStateFlow()

    private val _engineError = MutableStateFlow<String?>(null)
    val engineError: StateFlow<String?> = _engineError.asStateFlow()

    private val _liveEvaluation = MutableStateFlow<PositionEvaluation?>(null)
    val liveEvaluation: StateFlow<PositionEvaluation?> = _liveEvaluation.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _threatArrow = MutableStateFlow<ThreatArrow?>(null)
    val threatArrow: StateFlow<ThreatArrow?> = _threatArrow.asStateFlow()

    private val _reviewProgress = MutableStateFlow(0f)
    val reviewProgress: StateFlow<Float> = _reviewProgress.asStateFlow()

    private val evalCache = object : LinkedHashMap<String, PositionEvaluation>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PositionEvaluation>?): Boolean =
            size > 500
    }

    private fun resolveBinary(): File {
        val libDir = File(context.applicationInfo.nativeLibraryDir)
        return File(libDir, "libstockfish19.so")
    }

    private suspend fun ensureStartedLocked(): Boolean = withContext(engineDispatcher) {
        if (process?.isAlive == true && writer != null && reader != null) {
            return@withContext true
        }
        val bin = resolveBinary()
        if (!bin.exists()) {
            _engineError.value = "Stockfish 19 native binary missing (${bin.absolutePath})."
            _engineReady.value = false
            return@withContext false
        }
        try {
            if (!bin.canExecute()) bin.setExecutable(true)
            val pb = ProcessBuilder(bin.absolutePath)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val w = BufferedWriter(OutputStreamWriter(proc.outputStream))
            val r = BufferedReader(InputStreamReader(proc.inputStream))
            process = proc
            writer = w
            reader = r

            sendLocked("uci")
            waitForTokenLocked("uciok")

            // Cap threads to half cores (1..3) so mobile UI stays buttery smooth at 60/120fps
            val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
            sendLocked("setoption name Threads value $threads")
            sendLocked("setoption name Hash value 32")
            sendLocked("setoption name MultiPV value 3")
            sendLocked("isready")
            waitForTokenLocked("readyok")

            currentMultiPv = 3
            currentSkill = 20
            _engineError.value = null
            _engineReady.value = true
            true
        } catch (e: Exception) {
            _engineError.value = "Failed to launch Stockfish 19: ${e.message}"
            _engineReady.value = false
            false
        }
    }

    private fun sendLocked(cmd: String) {
        synchronized(writerLock) {
            val w = writer ?: return
            try {
                w.write(cmd)
                w.newLine()
                w.flush()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Thread-safe immediate "stop" that bypasses engineDispatcher and mutex so Stockfish
     * aborts an in-flight search in <1ms instead of deadlocking behind readLine().
     */
    private fun sendStopImmediate() {
        stopExecutor.execute {
            try {
                if (process?.isAlive == true) {
                    sendLocked("stop")
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun waitForTokenLocked(token: String) {
        val r = reader ?: return
        while (true) {
            val line = r.readLine() ?: break
            if (line.trim() == token) break
        }
    }

    private fun terminalEval(fen: String): PositionEvaluation? {
        return try {
            val b = Board().apply { loadFromFen(fen) }
            when {
                b.isMated -> {
                    val whiteMated = b.sideToMove == Side.WHITE
                    PositionEvaluation(
                        fen = fen,
                        depth = 0,
                        scoreCp = if (whiteMated) -10000 else 10000,
                        mate = 0,
                        winPercentWhite = if (whiteMated) 0.0 else 100.0
                    )
                }
                b.isDraw -> PositionEvaluation(fen, 0, 0, null, 50.0)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun prewarm() {
        scope.launch {
            mutex.withLock {
                ensureStartedLocked()
            }
        }
    }

    fun stopAnalysis() {
        searchGeneration.incrementAndGet()
        searchJob?.cancel()
        searchJob = null
        _isSearching.value = false
        if (isGoActive) {
            sendStopImmediate()
        }
    }

    fun clearLiveOutput() {
        _liveEvaluation.value = null
        _threatArrow.value = null
    }

    /**
     * Lichess/Chess.com-style real-time iterative deepening MultiPV=3 search:
     * - Monotonic generation token skips intermediate stale FENs when playing rapidly
     * - Immediate off-dispatcher "stop" wakes Stockfish in <1ms (never deadlocks behind readLine)
     * - Immediately clears previous FEN's eval/arrows/threat so stale graphics never linger
     */
    fun analyzePositionLive(
        fen: String,
        targetDepth: Int = 22,
        batterySaverMs: Int? = null,
        showThreat: Boolean = false
    ) {
        val myGen = searchGeneration.incrementAndGet()
        searchJob?.cancel()
        searchJob = null

        // Immediately clear stale arrows, threat arrow, and 3 lines for the old position
        _liveEvaluation.value = null
        _threatArrow.value = null
        _isSearching.value = false

        if (isGoActive) {
            sendStopImmediate()
        }

        val term = terminalEval(fen)
        if (term != null) {
            _liveEvaluation.value = term
            return
        }

        searchJob = scope.launch {
            mutex.withLock {
                // Skip instantly if a newer move was already played while waiting for the lock
                if (myGen != searchGeneration.get()) return@withLock
                if (!ensureStartedLocked()) return@withLock
                if (myGen != searchGeneration.get()) return@withLock

                if (currentSkill != 20) {
                    sendLocked("setoption name Skill Level value 20")
                    currentSkill = 20
                }
                if (currentMultiPv != 3) {
                    sendLocked("setoption name MultiPV value 3")
                    currentMultiPv = 3
                }
                // Synchronize stream cleanly after any interrupted previous search
                sendLocked("isready")
                waitForTokenLocked("readyok")
                if (myGen != searchGeneration.get()) return@withLock

                // Optional quick opponent threat query (aborts cleanly if user moves again)
                if (showThreat) {
                    val flipped = ChessUtils.flipSideToMoveFen(fen)
                    if (flipped != null && myGen == searchGeneration.get()) {
                        val threatMove = runQuickBestMoveLocked(flipped, moveTimeMs = 350, multiPv = 1, gen = myGen)
                        if (threatMove != null && threatMove.length >= 4 && myGen == searchGeneration.get()) {
                            try {
                                val from = Square.fromValue(threatMove.substring(0, 2).uppercase())
                                val to = Square.fromValue(threatMove.substring(2, 4).uppercase())
                                _threatArrow.value = ThreatArrow(from, to, threatMove)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    if (myGen != searchGeneration.get()) return@withLock
                    if (currentMultiPv != 3) {
                        sendLocked("setoption name MultiPV value 3")
                        currentMultiPv = 3
                    }
                    sendLocked("isready")
                    waitForTokenLocked("readyok")
                    if (myGen != searchGeneration.get()) return@withLock
                }

                val goCmd = when {
                    batterySaverMs != null && batterySaverMs > 0 -> "go movetime $batterySaverMs"
                    targetDepth <= 0 -> "go infinite"
                    else -> "go depth $targetDepth"
                }

                val turnIsWhite = fen.split(Regex("\\s+")).getOrNull(1) != "b"
                val linesMap = LinkedHashMap<Int, EngineLine>()
                var lastEmitMs = 0L

                _isSearching.value = true
                sendLocked("position fen $fen")
                isGoActive = true
                sendLocked(goCmd)

                try {
                    val r = reader ?: return@withLock
                    var sentStop = false
                    while (true) {
                        val line = r.readLine() ?: break
                        if (myGen != searchGeneration.get()) {
                            if (!sentStop) {
                                sentStop = true
                                sendLocked("stop")
                            }
                            if (line.startsWith("bestmove ")) {
                                break
                            }
                            continue
                        }
                        if (line.startsWith("info ") && line.contains(" pv ") && !line.contains("upperbound") && !line.contains("lowerbound")) {
                            val parsed = parseInfoLine(line, fen, turnIsWhite)
                            if (parsed != null && parsed.multipv in 1..3 && myGen == searchGeneration.get()) {
                                val existing = linesMap[parsed.multipv]
                                if (existing == null || parsed.depth >= existing.depth) {
                                    linesMap[parsed.multipv] = parsed
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 70L || (targetDepth > 0 && parsed.depth >= targetDepth)) {
                                    lastEmitMs = now
                                    if (myGen == searchGeneration.get()) {
                                        _liveEvaluation.value = buildPositionEval(fen, linesMap, null, turnIsWhite)
                                    }
                                }
                            }
                        } else if (line.startsWith("bestmove ")) {
                            if (myGen == searchGeneration.get()) {
                                val best = line.split(Regex("\\s+")).getOrNull(1)?.takeIf { it != "(none)" }
                                _liveEvaluation.value = buildPositionEval(fen, linesMap, best, turnIsWhite)
                            }
                            break
                        }
                    }
                } catch (_: CancellationException) {
                    if (isGoActive) {
                        sendLocked("stop")
                        reader?.let { drainUntilBestMoveLocked(it) }
                    }
                } finally {
                    isGoActive = false
                    if (myGen == searchGeneration.get()) {
                        _isSearching.value = false
                    }
                }
            }
        }
    }

    private fun runQuickBestMoveLocked(fen: String, moveTimeMs: Int, multiPv: Int, gen: Long): String? {
        if (currentMultiPv != multiPv) {
            sendLocked("setoption name MultiPV value $multiPv")
            currentMultiPv = multiPv
        }
        sendLocked("isready")
        waitForTokenLocked("readyok")
        if (gen != searchGeneration.get()) return null
        sendLocked("position fen $fen")
        isGoActive = true
        sendLocked("go movetime $moveTimeMs")
        val r = reader ?: run {
            isGoActive = false
            return null
        }
        var sentStop = false
        while (true) {
            val line = r.readLine() ?: break
            if (gen != searchGeneration.get() && !sentStop) {
                sentStop = true
                sendLocked("stop")
            }
            if (line.startsWith("bestmove ")) {
                isGoActive = false
                if (gen != searchGeneration.get()) return null
                return line.split(Regex("\\s+")).getOrNull(1)?.takeIf { it != "(none)" }
            }
        }
        isGoActive = false
        return null
    }

    private fun drainUntilBestMoveLocked(r: BufferedReader) {
        while (true) {
            val line = r.readLine() ?: break
            if (line.startsWith("bestmove ")) break
        }
    }

    /**
     * Evaluate a single position (used by full Game Review).
     * Includes a per-position movetime cap (like Lichess/Chess.com) so complex positions never stall the progress bar.
     */
    suspend fun evaluatePosition(
        fen: String,
        depth: Int = 12,
        multiPv: Int = 2,
        maxMoveTimeMs: Int = 2200
    ): PositionEvaluation? {
        val term = terminalEval(fen)
        if (term != null) return term

        val key = "${ChessUtils.fenFirst4(fen)}|d$depth|m$multiPv"
        evalCache[key]?.let { return it.copy(fen = fen) }

        return withContext(engineDispatcher) {
            mutex.withLock {
                if (!ensureStartedLocked()) return@withLock null
                if (currentSkill != 20) {
                    sendLocked("setoption name Skill Level value 20")
                    currentSkill = 20
                }
                if (currentMultiPv != multiPv) {
                    sendLocked("setoption name MultiPV value $multiPv")
                    currentMultiPv = multiPv
                }
                sendLocked("isready")
                waitForTokenLocked("readyok")

                val turnIsWhite = fen.split(Regex("\\s+")).getOrNull(1) != "b"
                val linesMap = LinkedHashMap<Int, EngineLine>()
                val reviewGen = searchGeneration.get()
                sendLocked("position fen $fen")
                isGoActive = true
                sendLocked("go depth $depth movetime $maxMoveTimeMs")

                val r = reader ?: run {
                    isGoActive = false
                    return@withLock null
                }
                var bestMove: String? = null
                var aborted = false
                try {
                    while (true) {
                        val line = r.readLine() ?: break
                        if (reviewGen != searchGeneration.get() && !aborted) {
                            aborted = true
                            sendLocked("stop")
                        }
                        if (line.startsWith("info ") && line.contains(" pv ") && !line.contains("upperbound") && !line.contains("lowerbound")) {
                            val parsed = parseInfoLine(line, fen, turnIsWhite)
                            if (parsed != null && parsed.multipv in 1..multiPv) {
                                val existing = linesMap[parsed.multipv]
                                if (existing == null || parsed.depth >= existing.depth) {
                                    linesMap[parsed.multipv] = parsed
                                }
                            }
                        } else if (line.startsWith("bestmove ")) {
                            bestMove = line.split(Regex("\\s+")).getOrNull(1)?.takeIf { it != "(none)" }
                            break
                        }
                    }
                } finally {
                    isGoActive = false
                }
                if (aborted) return@withLock null
                val ev = buildPositionEval(fen, linesMap, bestMove, turnIsWhite)
                evalCache[key] = ev
                ev
            }
        }
    }

    /**
     * Play vs Stockfish Bot move selection with Skill Level 0..20.
     */
    suspend fun getBotMove(fen: String, skillLevel: Int, moveTimeMs: Int = 750): String? {
        val clamped = skillLevel.coerceIn(0, 20)
        return withContext(engineDispatcher) {
            mutex.withLock {
                if (!ensureStartedLocked()) return@withLock null
                if (currentMultiPv != 1) {
                    sendLocked("setoption name MultiPV value 1")
                    currentMultiPv = 1
                }
                if (currentSkill != clamped) {
                    sendLocked("setoption name Skill Level value $clamped")
                    currentSkill = clamped
                }
                sendLocked("isready")
                waitForTokenLocked("readyok")
                sendLocked("position fen $fen")
                val depthCap = (2 + clamped).coerceAtMost(20)
                sendLocked("go depth $depthCap movetime $moveTimeMs")
                val r = reader ?: return@withLock null
                while (true) {
                    val line = r.readLine() ?: return@withLock null
                    if (line.startsWith("bestmove ")) {
                        return@withLock line.split(Regex("\\s+")).getOrNull(1)?.takeIf { it != "(none)" }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        }
    }

    fun updateReviewProgress(progress: Float) {
        _reviewProgress.value = progress.coerceIn(0f, 1f)
    }

    private fun parseInfoLine(line: String, fen: String, turnIsWhite: Boolean): EngineLine? {
        val depth = Regex("""\bdepth (\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val multipv = Regex("""\bmultipv (\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val rawMate = Regex("""\bscore mate (-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
        val rawCp = Regex("""\bscore cp (-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
        if (rawMate == null && rawCp == null) return null

        val mateWhite = rawMate?.let { if (turnIsWhite) it else -it }
        val rawNorm = MoveClassifier.normalizeScoreCp(rawCp, rawMate)
        val cpWhite = if (turnIsWhite) rawNorm else -rawNorm

        val pvIdx = line.indexOf(" pv ")
        if (pvIdx == -1) return null
        val pvUci = line.substring(pvIdx + 4).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (pvUci.isEmpty()) return null

        return EngineLine(
            multipv = multipv,
            depth = depth,
            scoreCp = cpWhite,
            mate = mateWhite,
            pvUci = pvUci,
            pvSan = ChessUtils.pvUciToFormattedSan(fen, pvUci, maxMoves = 8)
        )
    }

    private fun buildPositionEval(
        fen: String,
        linesMap: Map<Int, EngineLine>,
        bestMoveOverride: String?,
        turnIsWhite: Boolean
    ): PositionEvaluation {
        val sorted = linesMap.values.sortedBy { it.multipv }
        val top = sorted.firstOrNull()
        val second = sorted.getOrNull(1)
        val scoreCp = top?.scoreCp ?: 0
        val mate = top?.mate
        val bestUci = bestMoveOverride ?: top?.pvUci?.firstOrNull()
        val secondWinMover = second?.let {
            val cpMover = if (turnIsWhite) it.scoreCp else -it.scoreCp
            MoveClassifier.winPercent(cpMover)
        }
        return PositionEvaluation(
            fen = fen,
            depth = top?.depth ?: 0,
            scoreCp = scoreCp,
            mate = mate,
            winPercentWhite = MoveClassifier.winPercent(scoreCp),
            bestMoveUci = bestUci,
            secondBestWinPercentMover = secondWinMover,
            lines = sorted
        )
    }

    private fun kotlin.coroutines.CoroutineContext.isActiveSafe(): Boolean {
        val job = this[Job]
        return job == null || job.isActive
    }

    fun release() {
        searchGeneration.incrementAndGet()
        searchJob?.cancel()
        try {
            if (process?.isAlive == true) {
                synchronized(writerLock) {
                    writer?.write("quit\n")
                    writer?.flush()
                }
            }
            process?.destroy()
        } catch (_: Exception) {
        }
        scope.cancel()
        stopExecutor.shutdownNow()
        engineDispatcher.close()
    }
}
