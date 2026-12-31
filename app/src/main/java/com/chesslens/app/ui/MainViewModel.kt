package com.chesslens.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chesslens.app.audio.SoundManager
import com.chesslens.app.engine.ChessUtils
import com.chesslens.app.engine.EngineService
import com.chesslens.app.engine.GameTreeManager
import com.chesslens.app.engine.MoveClassifier
import com.chesslens.app.engine.OpeningBook
import com.chesslens.app.model.AppMode
import com.chesslens.app.model.BotConfig
import com.chesslens.app.model.GameEndBadges
import com.chesslens.app.model.GameHeaders
import com.chesslens.app.model.MoveClassification
import com.chesslens.app.model.MoveNode
import com.chesslens.app.model.PositionEvaluation
import com.chesslens.app.model.RemoteGameItem
import com.chesslens.app.model.ReviewSummary
import com.chesslens.app.model.ThreatArrow
import com.chesslens.app.network.GameApiClient
import com.chesslens.app.ui.theme.BOARD_THEMES
import com.chesslens.app.ui.theme.BoardThemePalette
import com.chesslens.app.ui.theme.PIECE_SETS
import com.chesslens.app.ui.theme.PieceStyleOption
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChessUiState(
    val mode: AppMode = AppMode.SELF_ANALYSIS,
    val fen: String = ChessUtils.START_FEN,
    val root: MoveNode? = null,
    val currentNode: MoveNode? = null,
    val mainLineNodes: List<MoveNode> = emptyList(),
    val headers: GameHeaders = GameHeaders(),
    val treeVersion: Int = 0, // Bumped whenever MoveNode tree mutates
    val flipped: Boolean = false,
    val boardTheme: BoardThemePalette = BOARD_THEMES[0],
    val pieceSet: PieceStyleOption = PIECE_SETS[0],
    val muted: Boolean = false,
    // Self-Analysis toggles
    val engineEnabled: Boolean = true,
    val showThreat: Boolean = false,
    val showFeedbackBadges: Boolean = true,
    val analysisTargetDepth: Int = 18, // 8..24, or 0 for infinite
    val batterySaverMs: Int? = null,   // null, 5000, 10000
    val reviewDepth: Int = 12,         // 8..24 (default 12 for fast mobile review)
    // Engine outputs
    val liveEval: PositionEvaluation? = null,
    val isSearching: Boolean = false,
    val threatArrow: ThreatArrow? = null,
    val engineError: String? = null,
    // Game Review state
    val isReviewing: Boolean = false,
    val reviewProgress: Float = 0f,
    val reviewSummary: ReviewSummary? = null,
    val evalByPly: Map<Int, PositionEvaluation> = emptyMap(),
    // Game-end badges
    val gameEndBadges: GameEndBadges? = null,
    // Material
    val whiteCaptured: List<Piece> = emptyList(),
    val blackCaptured: List<Piece> = emptyList(),
    val materialAdvantage: Int = 0,
    // Bot Mode
    val botConfig: BotConfig = BotConfig(),
    val botThinking: Boolean = false,
    val botGameActive: Boolean = false,
    // Networking / Import state
    val remoteGames: List<RemoteGameItem> = emptyList(),
    val remoteLoading: Boolean = false,
    val remoteError: String? = null,
    // Screen overlay toggles
    val showEditor: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val openingBook = OpeningBook(application)
    private val tree = GameTreeManager(openingBook)
    private val engine = EngineService(application)
    private val sound = SoundManager(application)
    private val api = GameApiClient(application)

    private var reviewJob: Job? = null
    private var botJob: Job? = null
    private val modeBackStack = ArrayDeque<AppMode>()

    private val _uiState = MutableStateFlow(ChessUiState())
    val uiState: StateFlow<ChessUiState> = _uiState.asStateFlow()

    init {
        // Pre-warm opening book (non-blocking) & Stockfish 19 native process on background threads
        viewModelScope.launch(Dispatchers.IO) {
            openingBook.ensureLoaded()
        }
        engine.prewarm()

        // Observe Engine Service streams
        viewModelScope.launch {
            engine.liveEvaluation.collect { ev ->
                _uiState.update { it.copy(liveEval = ev) }
            }
        }
        viewModelScope.launch {
            engine.isSearching.collect { busy ->
                _uiState.update { it.copy(isSearching = busy) }
            }
        }
        viewModelScope.launch {
            engine.threatArrow.collect { threat ->
                _uiState.update { it.copy(threatArrow = threat) }
            }
        }
        viewModelScope.launch {
            engine.engineError.collect { err ->
                _uiState.update { it.copy(engineError = err) }
            }
        }
        viewModelScope.launch {
            engine.reviewProgress.collect { prog ->
                _uiState.update { it.copy(reviewProgress = prog) }
            }
        }

        // Start cleanly at empty starting board ready for instant moves
        syncFromTree(playEngine = false)
    }

    private fun syncFromTree(playEngine: Boolean = false) {
        val cur = tree.currentNode
        val main = tree.mainLineNodes()
        val (wCap, bCap, matAdv) = ChessUtils.computeMaterialAdvantage(cur.fen)
        val endBadges = ChessUtils.computeGameEndBadges(cur, tree.headers)
        val summary = if (main.any { it.classification != null }) {
            MoveClassifier.computeSummary(main)
        } else {
            null
        }
        _uiState.update {
            it.copy(
                fen = cur.fen,
                root = tree.root,
                currentNode = cur,
                mainLineNodes = main,
                headers = tree.headers,
                treeVersion = it.treeVersion + 1,
                whiteCaptured = wCap,
                blackCaptured = bCap,
                materialAdvantage = matAdv,
                gameEndBadges = endBadges,
                reviewSummary = summary ?: it.reviewSummary
            )
        }
        if (playEngine && _uiState.value.mode == AppMode.SELF_ANALYSIS && _uiState.value.engineEnabled) {
            triggerLiveAnalysis()
        }
    }

    private fun triggerLiveAnalysis() {
        val s = _uiState.value
        if (!s.engineEnabled || s.mode != AppMode.SELF_ANALYSIS) {
            engine.stopAnalysis()
            return
        }
        engine.analyzePositionLive(
            fen = tree.currentNode.fen,
            targetDepth = s.analysisTargetDepth,
            batterySaverMs = s.batterySaverMs,
            showThreat = s.showThreat
        )
    }

    // --- Mode Switching ---
    fun setMode(mode: AppMode, recordBackStack: Boolean = true) {
        val current = _uiState.value.mode
        if (mode == current) return
        if (recordBackStack) {
            modeBackStack.addLast(current)
            if (modeBackStack.size > 10) modeBackStack.removeFirst()
        }
        engine.stopAnalysis()
        reviewJob?.cancel()
        reviewJob = null
        botJob?.cancel()
        _uiState.update { it.copy(mode = mode, isReviewing = false, botThinking = false) }
        when (mode) {
            AppMode.SELF_ANALYSIS -> {
                _uiState.update { it.copy(botGameActive = false) }
                if (_uiState.value.engineEnabled) triggerLiveAnalysis()
            }
            AppMode.GAME_REVIEW -> {
                _uiState.update { it.copy(botGameActive = false) }
                if (tree.mainLineNodes().isNotEmpty() && _uiState.value.reviewSummary == null) {
                    startGameReview()
                }
            }
            AppMode.PLAY_BOT -> {
                engine.clearLiveOutput()
            }
        }
    }

    /**
     * Handle Android system Back button naturally:
     * returns true if consumed (navigated back inside the app), false if at root.
     */
    fun handleSystemBack(): Boolean {
        val s = _uiState.value
        if (s.showEditor) {
            openEditor(false)
            return true
        }
        if (modeBackStack.isNotEmpty()) {
            val prev = modeBackStack.removeLast()
            setMode(prev, recordBackStack = false)
            return true
        }
        if (s.mode != AppMode.SELF_ANALYSIS) {
            setMode(AppMode.SELF_ANALYSIS, recordBackStack = false)
            return true
        }
        val cur = tree.currentNode
        if (!cur.isInMainLine()) {
            backToMainLine()
            return true
        }
        if (cur.parent != null) {
            goBack()
            return true
        }
        return false
    }

    // --- Board Moves & Navigation ---
    fun onSquareMove(from: Square, to: Square, promotion: Piece = Piece.NONE) {
        val s = _uiState.value
        if (s.mode == AppMode.PLAY_BOT && s.botGameActive) {
            val board = Board().apply { loadFromFen(tree.currentNode.fen) }
            val expectedHumanSide = if (s.botConfig.humanPlaysWhite) Side.WHITE else Side.BLACK
            if (board.sideToMove != expectedHumanSide || s.botThinking) return
        }

        // Playing a move during Game Review cleanly stops the background review (preserving completed badges)
        // and switches smoothly to Self-Analysis so the tree & engine never fight or freeze!
        var switchedToAnalysis = false
        if (s.isReviewing || s.mode == AppMode.GAME_REVIEW) {
            reviewJob?.cancel()
            reviewJob = null
            engine.stopAnalysis()
            if (s.mode == AppMode.GAME_REVIEW) {
                modeBackStack.addLast(AppMode.GAME_REVIEW)
                if (modeBackStack.size > 10) modeBackStack.removeFirst()
                _uiState.update { it.copy(mode = AppMode.SELF_ANALYSIS, isReviewing = false) }
                switchedToAnalysis = true
            } else {
                _uiState.update { it.copy(isReviewing = false) }
            }
        }

        val moved = tree.playMove(from, to, promotion) ?: return
        sound.playMove(
            isCapture = moved.isCapture,
            isCheck = moved.isCheck,
            isCheckmate = moved.isCheckmate,
            isGameEnd = moved.isCheckmate
        )
        syncFromTree(playEngine = switchedToAnalysis || s.mode == AppMode.SELF_ANALYSIS)

        if (s.mode == AppMode.PLAY_BOT && s.botGameActive && !moved.isCheckmate) {
            val board = Board().apply { loadFromFen(moved.fen) }
            if (!board.isDraw) {
                requestBotMove()
            }
        }
    }

    fun playPvSequenceUpTo(pvUci: List<String>, inclusiveIndex: Int) {
        val limit = inclusiveIndex.coerceIn(0, pvUci.lastIndex)
        var lastNode: MoveNode? = null
        for (i in 0..limit) {
            lastNode = tree.playUciMove(pvUci[i]) ?: break
        }
        lastNode?.let {
            sound.playMove(isCapture = it.isCapture, isCheck = it.isCheck, isCheckmate = it.isCheckmate)
        }
        syncFromTree(playEngine = true)
    }

    fun goRoot() {
        tree.goToRoot()
        sound.playMove()
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    fun goBack() {
        val prev = tree.currentNode
        val next = tree.goBack()
        if (next !== prev) sound.playMove(isCapture = next.isCapture, isCheck = next.isCheck)
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    fun goForward() {
        val prev = tree.currentNode
        val next = tree.goForward()
        if (next !== prev) sound.playMove(isCapture = next.isCapture, isCheck = next.isCheck, isCheckmate = next.isCheckmate)
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    fun goEnd() {
        val next = tree.goToEndOfCurrentLine()
        sound.playMove(isCapture = next.isCapture, isCheck = next.isCheck, isCheckmate = next.isCheckmate)
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    fun jumpToNode(node: MoveNode) {
        tree.jumpToNode(node)
        sound.playMove(isCapture = node.isCapture, isCheck = node.isCheck, isCheckmate = node.isCheckmate)
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    fun jumpToMainLinePly(ply: Int) {
        if (ply <= 0) {
            goRoot()
            return
        }
        val target = tree.mainLineNodes().firstOrNull { it.ply == ply } ?: return
        jumpToNode(target)
    }

    fun jumpToNextClassification(type: MoveClassification) {
        val main = tree.mainLineNodes().filter { it.classification == type }
        if (main.isEmpty()) return
        val curPly = tree.currentNode.ply
        val next = main.firstOrNull { it.ply > curPly } ?: main.first()
        jumpToNode(next)
    }

    fun backToMainLine() {
        tree.backToMainLine()
        sound.playMove()
        syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
    }

    // --- Variation Tree Context Menu Actions ---
    fun promoteVariation(node: MoveNode) {
        if (tree.promoteVariationToMainLine(node)) {
            sound.playNotify()
            syncFromTree(playEngine = false)
            toast("Variation promoted to main line")
        }
    }

    fun deleteVariation(node: MoveNode) {
        if (tree.deleteVariation(node)) {
            sound.playNotify()
            syncFromTree(playEngine = true)
            toast("Variation deleted")
        }
    }

    fun deleteMovesFromHere(node: MoveNode) {
        if (tree.deleteMovesFromHere(node)) {
            sound.playNotify()
            syncFromTree(playEngine = true)
            toast("Moves deleted")
        }
    }

    // --- Self-Analysis Toggles ---
    fun toggleEngine() {
        val next = !_uiState.value.engineEnabled
        _uiState.update { it.copy(engineEnabled = next) }
        if (next) triggerLiveAnalysis()
        else {
            engine.stopAnalysis()
            engine.clearLiveOutput()
        }
    }

    fun toggleThreat() {
        val next = !_uiState.value.showThreat
        _uiState.update { it.copy(showThreat = next) }
        if (_uiState.value.engineEnabled && _uiState.value.mode == AppMode.SELF_ANALYSIS) {
            triggerLiveAnalysis()
        }
    }

    fun toggleFeedbackBadges() {
        _uiState.update { it.copy(showFeedbackBadges = !it.showFeedbackBadges) }
    }

    fun setAnalysisDepth(depth: Int) {
        _uiState.update { it.copy(analysisTargetDepth = depth, batterySaverMs = null) }
        if (_uiState.value.engineEnabled && _uiState.value.mode == AppMode.SELF_ANALYSIS) {
            triggerLiveAnalysis()
        }
    }

    fun setBatterySaverCap(ms: Int?) {
        _uiState.update { it.copy(batterySaverMs = ms) }
        if (_uiState.value.engineEnabled && _uiState.value.mode == AppMode.SELF_ANALYSIS) {
            triggerLiveAnalysis()
        }
    }

    fun setReviewDepth(depth: Int) {
        _uiState.update { it.copy(reviewDepth = depth.coerceIn(8, 24)) }
    }

    // --- Full Game Review (Sequential MultiPV 2, user-selectable depth d8..d24 with scaled movetime cap) ---
    fun startGameReview(depth: Int = _uiState.value.reviewDepth) {
        val safeDepth = depth.coerceIn(8, 24)
        val moveTimeCapMs = when {
            safeDepth <= 10 -> 1200
            safeDepth <= 12 -> 2200
            safeDepth <= 14 -> 3500
            safeDepth <= 16 -> 5500
            safeDepth <= 18 -> 8000
            safeDepth <= 20 -> 12000
            else -> 20000
        }
        val snapshotMain = tree.mainLineNodes()
        if (snapshotMain.isEmpty()) {
            toast("Load or play a game first to run Game Review")
            return
        }
        reviewJob?.cancel()
        engine.stopAnalysis()
        _uiState.update {
            it.copy(
                mode = AppMode.GAME_REVIEW,
                reviewDepth = safeDepth,
                isReviewing = true,
                reviewProgress = 0f,
                evalByPly = emptyMap()
            )
        }
        engine.updateReviewProgress(0f)

        val rootFen = tree.root.fen
        val reviewRunId = System.nanoTime()
        reviewJob = viewModelScope.launch {
            try {
                val total = snapshotMain.size + 1
                val evalMap = LinkedHashMap<Int, PositionEvaluation>()
                var prevEpl: Double? = null

                val rootEval = engine.evaluatePosition(rootFen, depth = safeDepth, multiPv = 2, maxMoveTimeMs = moveTimeCapMs)
                    ?: return@launch
                evalMap[0] = rootEval
                tree.updateNodeMetadata(
                    tree.root,
                    evalCp = rootEval.scoreCp,
                    evalMate = rootEval.mate,
                    winPercentWhite = rootEval.winPercentWhite,
                    bestMoveUci = rootEval.bestMoveUci
                )
                engine.updateReviewProgress(1f / total)
                _uiState.update { it.copy(evalByPly = evalMap.toMap()) }

                for (idx in snapshotMain.indices) {
                    val curMain = tree.mainLineNodes()
                    val node = curMain.getOrNull(idx) ?: break
                    val evBefore = evalMap[idx] ?: break
                    val evAfter = engine.evaluatePosition(node.fen, depth = safeDepth, multiPv = 2, maxMoveTimeMs = moveTimeCapMs)
                        ?: break
                    evalMap[idx + 1] = evAfter

                    val res = MoveClassifier.classify(node, evBefore, evAfter, prevEpl)
                    prevEpl = res.expectedPointsLost
                    val bestSan = evBefore.bestMoveUci?.let { uci ->
                        val b = Board().apply { loadFromFen(node.parent?.fen ?: ChessUtils.START_FEN) }
                        ChessUtils.uciToMove(b, uci)?.let { ChessUtils.moveToSan(b.fen, it) }
                    }

                    // Re-resolve node by id in case tree mutated safely
                    val liveNode = tree.mainLineNodes().firstOrNull { it.id == node.id } ?: break
                    tree.updateNodeMetadata(
                        liveNode,
                        evalCp = evAfter.scoreCp,
                        evalMate = evAfter.mate,
                        winPercentWhite = evAfter.winPercentWhite,
                        classification = res.classification,
                        bestMoveUci = evBefore.bestMoveUci,
                        bestMoveSan = bestSan,
                        accuracy = res.accuracy
                    )

                    val updatedMain = tree.mainLineNodes()
                    val summary = MoveClassifier.computeSummary(updatedMain)
                    engine.updateReviewProgress((idx + 2).toFloat() / total)
                    _uiState.update {
                        it.copy(
                            evalByPly = evalMap.toMap(),
                            mainLineNodes = updatedMain,
                            currentNode = tree.currentNode,
                            reviewSummary = summary,
                            treeVersion = it.treeVersion + 1
                        )
                    }
                }
                if (evalMap.size == total) {
                    sound.playNotify()
                }
            } finally {
                // Guarantee isReviewing NEVER stays stuck at any percentage!
                if (_uiState.value.isReviewing && reviewRunId != 0L) {
                    _uiState.update { it.copy(isReviewing = false) }
                }
            }
        }
    }

    fun stopGameReview() {
        reviewJob?.cancel()
        reviewJob = null
        engine.stopAnalysis()
        _uiState.update { it.copy(isReviewing = false) }
    }

    // --- Play vs Stockfish Bot ---
    fun startBotGame(skillLevel: Int, humanPlaysWhite: Boolean) {
        val startFen = tree.currentNode.fen
        val cfg = BotConfig(skillLevel = skillLevel, humanPlaysWhite = humanPlaysWhite, startFen = startFen)
        engine.stopAnalysis()
        reviewJob?.cancel()
        botJob?.cancel()

        val newHeaders = GameHeaders(
            event = "Offline Match vs Stockfish 19",
            white = if (humanPlaysWhite) "You" else "Stockfish (Lvl $skillLevel)",
            black = if (humanPlaysWhite) "Stockfish (Lvl $skillLevel)" else "You",
            whiteElo = if (humanPlaysWhite) "" else "${cfg.estimatedElo}",
            blackElo = if (humanPlaysWhite) "${cfg.estimatedElo}" else ""
        )
        tree.loadStartPosition(startFen, newHeaders)
        _uiState.update {
            it.copy(
                mode = AppMode.PLAY_BOT,
                botConfig = cfg,
                botGameActive = true,
                botThinking = false,
                flipped = !humanPlaysWhite,
                evalByPly = emptyMap(),
                reviewSummary = null
            )
        }
        sound.playNotify()
        syncFromTree(playEngine = false)

        val board = Board().apply { loadFromFen(startFen) }
        val botPlaysNow = (board.sideToMove == Side.WHITE) != humanPlaysWhite
        if (botPlaysNow && !board.isMated && !board.isDraw) {
            requestBotMove()
        }
    }

    private fun requestBotMove() {
        botJob?.cancel()
        botJob = viewModelScope.launch {
            _uiState.update { it.copy(botThinking = true) }
            val cfg = _uiState.value.botConfig
            val bestUci = engine.getBotMove(tree.currentNode.fen, skillLevel = cfg.skillLevel)
            _uiState.update { it.copy(botThinking = false) }
            if (bestUci != null) {
                val moved = tree.playUciMove(bestUci)
                if (moved != null) {
                    sound.playMove(
                        isCapture = moved.isCapture,
                        isCheck = moved.isCheck,
                        isCheckmate = moved.isCheckmate,
                        isGameEnd = moved.isCheckmate
                    )
                    syncFromTree(playEngine = false)
                }
            }
        }
    }

    // --- Import / Export PGN, FEN, Board Editor, Remote APIs ---
    fun importPgn(pgn: String, flipToBlack: Boolean = false) {
        try {
            reviewJob?.cancel()
            engine.stopAnalysis()
            tree.importPgn(pgn)
            _uiState.update {
                it.copy(
                    flipped = flipToBlack,
                    reviewSummary = null,
                    evalByPly = emptyMap(),
                    botGameActive = false
                )
            }
            sound.playNotify()
            syncFromTree(playEngine = _uiState.value.mode == AppMode.SELF_ANALYSIS)
            if (_uiState.value.mode == AppMode.GAME_REVIEW) {
                startGameReview()
            }
        } catch (e: Exception) {
            toast("Invalid PGN: ${e.message}")
        }
    }

    fun loadFen(fen: String) {
        val trimmed = fen.trim()
        try {
            Board().loadFromFen(trimmed)
        } catch (_: Exception) {
            toast("Invalid FEN position")
            return
        }
        reviewJob?.cancel()
        engine.stopAnalysis()
        tree.loadStartPosition(
            trimmed,
            GameHeaders(event = "Custom Position", white = "White", black = "Black")
        )
        _uiState.update {
            it.copy(
                mode = AppMode.SELF_ANALYSIS,
                flipped = trimmed.split(Regex("\\s+")).getOrNull(1) == "b",
                reviewSummary = null,
                evalByPly = emptyMap(),
                botGameActive = false,
                showEditor = false
            )
        }
        sound.playNotify()
        syncFromTree(playEngine = true)
    }

    fun copyToClipboard(label: String, text: String) {
        val cb = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText(label, text))
        toast("$label copied to clipboard")
    }

    fun exportPgnText(): String = tree.exportPgn()

    fun fetchChessCom(username: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(remoteLoading = true, remoteError = null, remoteGames = emptyList()) }
            api.fetchChessComGames(username)
                .onSuccess { list -> _uiState.update { it.copy(remoteLoading = false, remoteGames = list) } }
                .onFailure { err ->
                    val msg = err.message ?: "No internet connection."
                    _uiState.update { it.copy(remoteLoading = false, remoteError = msg) }
                    toast(msg)
                }
        }
    }

    fun fetchLichess(username: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(remoteLoading = true, remoteError = null, remoteGames = emptyList()) }
            api.fetchLichessGames(username)
                .onSuccess { list -> _uiState.update { it.copy(remoteLoading = false, remoteGames = list) } }
                .onFailure { err ->
                    val msg = err.message ?: "No internet connection."
                    _uiState.update { it.copy(remoteLoading = false, remoteError = msg) }
                    toast(msg)
                }
        }
    }

    fun clearRemoteState() {
        _uiState.update { it.copy(remoteGames = emptyList(), remoteError = null, remoteLoading = false) }
    }

    // --- UI Preferences ---
    fun flipBoard() {
        _uiState.update { it.copy(flipped = !it.flipped) }
    }

    fun toggleMute() {
        val next = !_uiState.value.muted
        sound.isMuted = next
        _uiState.update { it.copy(muted = next) }
        if (!next) sound.playMove()
    }

    fun setBoardTheme(palette: BoardThemePalette) {
        _uiState.update { it.copy(boardTheme = palette) }
    }

    fun setPieceSet(pieceSet: PieceStyleOption) {
        _uiState.update { it.copy(pieceSet = pieceSet) }
    }

    fun openEditor(open: Boolean) {
        _uiState.update { it.copy(showEditor = open) }
    }

    private fun toast(msg: String) {
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
    }

    override fun onCleared() {
        super.onCleared()
        engine.release()
        sound.release()
    }
}
