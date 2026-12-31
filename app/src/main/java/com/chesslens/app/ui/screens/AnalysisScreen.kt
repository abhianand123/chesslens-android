package com.chesslens.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chesslens.app.engine.ChessUtils
import com.chesslens.app.model.AppMode
import com.chesslens.app.model.EngineLine
import com.chesslens.app.model.MoveClassification
import com.chesslens.app.model.MoveNode
import com.chesslens.app.ui.ChessUiState
import com.chesslens.app.ui.MainViewModel
import com.chesslens.app.ui.components.BoardArrow
import com.chesslens.app.ui.components.BotSetupDialog
import com.chesslens.app.ui.components.ChessBoardView
import com.chesslens.app.ui.components.DeveloperCreditsDialog
import com.chesslens.app.ui.components.EvalBar
import com.chesslens.app.ui.components.EvalGraph
import com.chesslens.app.ui.components.ExportPgnDialog
import com.chesslens.app.ui.components.ImportGameDialog
import com.chesslens.app.ui.components.ThemePickerDialog
import com.chesslens.app.ui.components.rememberSvgImageLoader
import com.chesslens.app.ui.theme.ChessAccent
import com.chesslens.app.ui.theme.ChessBg
import com.chesslens.app.ui.theme.ChessMuted
import com.chesslens.app.ui.theme.ChessSurface
import com.chesslens.app.ui.theme.ChessSurfaceRaised
import com.chesslens.app.ui.theme.ChessText
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(vm: MainViewModel) {
    val state by vm.uiState.collectAsState()

    var menuOpen by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showThemes by remember { mutableStateOf(false) }
    var showBotSetup by remember { mutableStateOf(false) }
    var showCredits by remember { mutableStateOf(false) }
    var contextNode by remember { mutableStateOf<MoveNode?>(null) }

    // Native Android Back button navigation: close open overlays first, then walk back through screens/modes/moves
    BackHandler(
        enabled = showCredits || showBotSetup || showThemes || showExport || showImport ||
            contextNode != null || menuOpen || state.showEditor ||
            state.mode != AppMode.SELF_ANALYSIS ||
            (curNodeForBack(state.currentNode))
    ) {
        when {
            showCredits -> showCredits = false
            showBotSetup -> showBotSetup = false
            showThemes -> showThemes = false
            showExport -> showExport = false
            showImport -> showImport = false
            contextNode != null -> contextNode = null
            menuOpen -> menuOpen = false
            else -> vm.handleSystemBack()
        }
    }

    if (state.showEditor) {
        BoardEditorScreen(
            initialFen = state.fen,
            theme = state.boardTheme,
            pieceSetId = state.pieceSet.id,
            onClose = { vm.openEditor(false) },
            onLoadFen = { vm.loadFen(it) }
        )
        return
    }

    val curNode = state.currentNode
    val inSideline = curNode != null && !curNode.isInMainLine()

    // Strict FEN guard: never show stale arrows/lines/eval from a previous position
    val currentLiveEval = state.liveEval?.takeIf { it.fen == state.fen }

    // Evaluation feeding EvalBar
    val barEval = when (state.mode) {
        AppMode.SELF_ANALYSIS -> currentLiveEval
        AppMode.GAME_REVIEW -> curNode?.let { state.evalByPly[it.ply] }
        AppMode.PLAY_BOT -> null
    }
    val barScoreCp = barEval?.scoreCp ?: curNode?.evalCp ?: 0
    val barMate = barEval?.mate ?: curNode?.evalMate
    val barWinPct = barEval?.winPercentWhite ?: curNode?.winPercentWhite ?: 50.0

    // Best move arrows: MultiPV 1/2/3 in Self-Analysis, single best move in Game Review
    val bestArrows = remember(state.mode, state.engineEnabled, currentLiveEval, curNode?.bestMoveUci, state.treeVersion, state.fen) {
        when (state.mode) {
            AppMode.SELF_ANALYSIS -> {
                if (!state.engineEnabled) emptyList()
                else currentLiveEval?.lines.orEmpty().take(3).mapIndexedNotNull { idx, line ->
                    val uci = line.pvUci.firstOrNull() ?: return@mapIndexedNotNull null
                    if (uci.length < 4) return@mapIndexedNotNull null
                    val from = runCatching { Square.fromValue(uci.substring(0, 2).uppercase()) }.getOrNull() ?: return@mapIndexedNotNull null
                    val to = runCatching { Square.fromValue(uci.substring(2, 4).uppercase()) }.getOrNull() ?: return@mapIndexedNotNull null
                    val (color, stroke) = when (idx) {
                        0 -> Color(0xDA81B64C) to 0.14f
                        1 -> Color(0x8881B64C) to 0.095f
                        else -> Color(0x6081B64C) to 0.075f
                    }
                    BoardArrow(from, to, color, stroke)
                }
            }
            AppMode.GAME_REVIEW -> {
                val uci = curNode?.bestMoveUci
                if (uci != null && uci.length >= 4) {
                    val from = runCatching { Square.fromValue(uci.substring(0, 2).uppercase()) }.getOrNull()
                    val to = runCatching { Square.fromValue(uci.substring(2, 4).uppercase()) }.getOrNull()
                    if (from != null && to != null && from != to) listOf(BoardArrow(from, to, Color(0xDA81B64C), 0.14f))
                    else emptyList()
                } else emptyList()
            }
            AppMode.PLAY_BOT -> emptyList()
        }
    }

    val moveBadgePair = if (curNode?.toSquare != null && curNode.classification != null) {
        curNode.toSquare to curNode.classification.iconFile
    } else null

    Scaffold(
        containerColor = ChessBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF21201D)),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.clickable { showCredits = true }
                    ) {
                        AsyncImage(
                            model = "file:///android_asset/icons/brilliant.png",
                            contentDescription = "ChessLens",
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text("ChessLens", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = ChessText)
                            Text("by Abhi Anand", fontSize = 9.sp, color = ChessAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.flipBoard() }) {
                        Icon(Icons.Default.FlipCameraAndroid, contentDescription = "Flip board", tint = ChessText)
                    }
                    IconButton(onClick = { vm.toggleMute() }) {
                        Icon(
                            if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute",
                            tint = if (state.muted) Color(0xFFEF7D7A) else ChessText
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = ChessText)
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = ChessSurface
                        ) {
                            DropdownMenuItem(
                                text = { Text("Import (Chess.com / Lichess / PGN / FEN)", color = ChessText, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.FileUpload, null, tint = ChessAccent) },
                                onClick = { menuOpen = false; showImport = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Export Annotated PGN / Copy FEN", color = ChessText, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.FileDownload, null, tint = ChessText) },
                                onClick = { menuOpen = false; showExport = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Board Editor", color = ChessText, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.Edit, null, tint = ChessText) },
                                onClick = { menuOpen = false; vm.openEditor(true) }
                            )
                            DropdownMenuItem(
                                text = { Text("Themes & Piece Sets (8×8)", color = ChessText, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.Palette, null, tint = ChessText) },
                                onClick = { menuOpen = false; showThemes = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Developer · Abhi Anand (IG & GitHub)", color = ChessAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                onClick = { menuOpen = false; showCredits = true }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Segmented Mode Switcher: [Self-Analysis] | [Game Review] | [Play vs Bot]
            val modes = listOf(
                AppMode.SELF_ANALYSIS to "Analysis",
                AppMode.GAME_REVIEW to "Review",
                AppMode.PLAY_BOT to "Play Bot"
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                modes.forEachIndexed { idx, (mode, label) ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = {
                            if (mode == AppMode.PLAY_BOT && !state.botGameActive) showBotSetup = true
                            vm.setMode(mode)
                        },
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = Color(0xFF334721),
                            activeContentColor = Color(0xFFB5E680),
                            inactiveContainerColor = ChessSurface,
                            inactiveContentColor = ChessMuted
                        )
                    ) {
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            // Floating "← Back to Main Line" pill when inside a sideline
            if (inSideline) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF1BADA6))
                        .clickable { vm.backToMainLine() }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text("Back to Main Line", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Top Player Bar
            val topIsWhite = state.flipped
            PlayerRow(
                name = if (topIsWhite) state.headers.white else state.headers.black,
                elo = if (topIsWhite) state.headers.whiteElo else state.headers.blackElo,
                captured = if (topIsWhite) state.whiteCaptured else state.blackCaptured,
                advantage = if (topIsWhite) state.materialAdvantage else -state.materialAdvantage,
                pieceSetId = state.pieceSet.id,
                accuracy = if (state.mode == AppMode.GAME_REVIEW) {
                    if (topIsWhite) state.reviewSummary?.white?.accuracy else state.reviewSummary?.black?.accuracy
                } else null
            )

            // Eval Bar + Interactive Chessboard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.09f)) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EvalBar(
                            scoreCp = barScoreCp,
                            mate = barMate,
                            winPercentWhite = barWinPct,
                            flipped = state.flipped,
                            modifier = Modifier.fillMaxHeight()
                        )
                        ChessBoardView(
                            fen = state.fen,
                            flipped = state.flipped,
                            theme = state.boardTheme,
                            pieceSetId = state.pieceSet.id,
                            lastFrom = curNode?.fromSquare,
                            lastTo = curNode?.toSquare,
                            moveBadge = moveBadgePair,
                            showBadges = if (state.mode == AppMode.SELF_ANALYSIS) state.showFeedbackBadges else true,
                            gameEndBadges = if (state.mode == AppMode.GAME_REVIEW) state.gameEndBadges else null,
                            bestMoveArrows = bestArrows,
                            threatArrow = if (state.mode == AppMode.SELF_ANALYSIS && state.showThreat) state.threatArrow else null,
                            onMove = { from, to, promo -> vm.onSquareMove(from, to, promo) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Bottom Player Bar
            val botIsWhite = !state.flipped
            PlayerRow(
                name = if (botIsWhite) state.headers.white else state.headers.black,
                elo = if (botIsWhite) state.headers.whiteElo else state.headers.blackElo,
                captured = if (botIsWhite) state.whiteCaptured else state.blackCaptured,
                advantage = if (botIsWhite) state.materialAdvantage else -state.materialAdvantage,
                pieceSetId = state.pieceSet.id,
                accuracy = if (state.mode == AppMode.GAME_REVIEW) {
                    if (botIsWhite) state.reviewSummary?.white?.accuracy else state.reviewSummary?.black?.accuracy
                } else null
            )

            // Playback Navigation Row: |<  <  >  >|
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ChessSurface)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = { vm.goRoot() }, enabled = curNode?.parent != null) {
                    Icon(Icons.Default.FirstPage, "Start", tint = ChessText)
                }
                IconButton(onClick = { vm.goBack() }, enabled = curNode?.parent != null) {
                    Icon(Icons.Default.ChevronLeft, "Previous", tint = ChessText)
                }
                IconButton(onClick = { vm.goForward() }, enabled = curNode?.children?.isNotEmpty() == true) {
                    Icon(Icons.Default.ChevronRight, "Next", tint = ChessText)
                }
                IconButton(onClick = { vm.goEnd() }, enabled = curNode?.children?.isNotEmpty() == true) {
                    Icon(Icons.Default.LastPage, "End", tint = ChessText)
                }
                IconButton(onClick = { vm.openEditor(true) }) {
                    Icon(Icons.Default.Edit, "Board Editor", tint = ChessAccent)
                }
            }

            // Mode-Specific Bottom Panel (scrollable)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ChessSurface)
                    .border(1.dp, Color(0x16FFFFFF), RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.engineError != null) {
                    Text(
                        text = state.engineError!!,
                        color = Color(0xFFEF7D7A),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x28CA3431))
                            .padding(8.dp)
                    )
                }

                when (state.mode) {
                    AppMode.SELF_ANALYSIS -> SelfAnalysisPanel(
                        state = state,
                        vm = vm,
                        onLongPressNode = { contextNode = it }
                    )
                    AppMode.GAME_REVIEW -> GameReviewPanel(state = state, vm = vm)
                    AppMode.PLAY_BOT -> BotPanel(
                        state = state,
                        onConfigure = { showBotSetup = true },
                        onSwitchToAnalysis = { vm.setMode(AppMode.SELF_ANALYSIS) }
                    )
                }
            }

            // Always-visible compact Developer Credit Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1F1E1B))
                    .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                    .clickable { showCredits = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Built by Abhi Anand  ·  IG: @sabra.wav18 · @begusaraikebhatar · @abhiiihuuuuuu",
                    fontSize = 9.sp,
                    color = ChessMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Long-Press Variation Context Menu
    contextNode?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { contextNode = null },
            containerColor = ChessSurface,
            title = { Text("Move: ${target.san ?: "Start"}", color = ChessText, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!target.isInMainLine()) {
                        OutlinedButton(
                            onClick = { vm.promoteVariation(target); contextNode = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Promote Variation to Main Line", color = ChessAccent) }
                        OutlinedButton(
                            onClick = { vm.deleteVariation(target); contextNode = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Delete Variation", color = Color(0xFFEF7D7A)) }
                    }
                    if (target.parent != null) {
                        OutlinedButton(
                            onClick = { vm.deleteMovesFromHere(target); contextNode = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Delete Moves From Here", color = Color(0xFFEF7D7A)) }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { contextNode = null }) {
                    Text("Close", color = ChessMuted)
                }
            }
        )
    }

    if (showImport) {
        ImportGameDialog(
            remoteGames = state.remoteGames,
            loading = state.remoteLoading,
            error = state.remoteError,
            onFetchChessCom = { vm.fetchChessCom(it) },
            onFetchLichess = { vm.fetchLichess(it) },
            onPickRemoteGame = { vm.importPgn(it.pgn, flipToBlack = !it.searchedIsWhite) },
            onLoadPgn = { vm.importPgn(it) },
            onLoadFen = { vm.loadFen(it) },
            onClearRemote = { vm.clearRemoteState() },
            onDismiss = { showImport = false }
        )
    }

    if (showExport) {
        ExportPgnDialog(
            pgn = vm.exportPgnText(),
            fen = state.fen,
            onCopyPgn = { vm.copyToClipboard("PGN", vm.exportPgnText()) },
            onCopyFen = { vm.copyToClipboard("FEN", state.fen) },
            onDismiss = { showExport = false }
        )
    }

    if (showThemes) {
        ThemePickerDialog(
            selectedBoard = state.boardTheme,
            selectedPiece = state.pieceSet,
            onSelectBoard = { vm.setBoardTheme(it) },
            onSelectPiece = { vm.setPieceSet(it) },
            onDismiss = { showThemes = false }
        )
    }

    if (showBotSetup) {
        BotSetupDialog(
            initialSkill = state.botConfig.skillLevel,
            initialHumanWhite = state.botConfig.humanPlaysWhite,
            onStart = { skill, humanWhite -> vm.startBotGame(skill, humanWhite) },
            onDismiss = { showBotSetup = false }
        )
    }

    if (showCredits) {
        DeveloperCreditsDialog(onDismiss = { showCredits = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelfAnalysisPanel(
    state: ChessUiState,
    vm: MainViewModel,
    onLongPressNode: (MoveNode) -> Unit
) {
    val matchingLiveEval = state.liveEval?.takeIf { it.fen == state.fen }
    var depthMenuOpen by remember { mutableStateOf(false) }

    // Live Depth & Engine Toggle Bar
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val depthLabel = when {
            state.batterySaverMs != null -> "${state.batterySaverMs / 1000}s cap ▾"
            state.analysisTargetDepth == 0 -> "Depth: ∞ ▾"
            else -> "d${matchingLiveEval?.depth ?: 0}/${state.analysisTargetDepth} ▾"
        }
        Box {
            FilterChip(
                selected = true,
                onClick = { depthMenuOpen = true },
                label = { Text(depthLabel, fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ChessSurfaceRaised, selectedLabelColor = ChessText)
            )
            DropdownMenu(
                expanded = depthMenuOpen,
                onDismissRequest = { depthMenuOpen = false },
                containerColor = ChessSurface
            ) {
                ANALYSIS_DEPTH_OPTIONS.forEach { (depth, label) ->
                    val isSelected = state.batterySaverMs == null && state.analysisTargetDepth == depth
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isSelected) "✓ $label" else "   $label",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) ChessAccent else ChessText
                            )
                        },
                        onClick = {
                            depthMenuOpen = false
                            vm.setAnalysisDepth(depth)
                        }
                    )
                }
                HorizontalDivider(color = Color(0x22FFFFFF))
                listOf(5000 to "5s cap · Battery Saver", 10000 to "10s cap · Balanced").forEach { (ms, label) ->
                    val isSelected = state.batterySaverMs == ms
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isSelected) "✓ $label" else "   $label",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) ChessAccent else ChessText
                            )
                        },
                        onClick = {
                            depthMenuOpen = false
                            vm.setBatterySaverCap(ms)
                        }
                    )
                }
            }
        }
        FilterChip(
            selected = state.engineEnabled,
            onClick = { vm.toggleEngine() },
            label = { Text("Engine: ${if (state.engineEnabled) "ON" else "OFF"}", fontSize = 10.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF334721), selectedLabelColor = Color(0xFFB5E680))
        )
        FilterChip(
            selected = state.showThreat,
            onClick = { vm.toggleThreat() },
            label = { Text("Threat: ${if (state.showThreat) "ON" else "OFF"}", fontSize = 10.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF532423), selectedLabelColor = Color(0xFFF69C99))
        )
        FilterChip(
            selected = state.showFeedbackBadges,
            onClick = { vm.toggleFeedbackBadges() },
            label = { Text("Badges: ${if (state.showFeedbackBadges) "ON" else "OFF"}", fontSize = 10.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ChessSurfaceRaised, selectedLabelColor = ChessText)
        )
    }

    // Top 3 Multi-PV Lines Panel (tap any move in line to play up to that move!)
    if (state.engineEnabled) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1916))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Top 3 Engine Lines (Stockfish 19)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ChessMuted)
                if (state.isSearching) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp, color = ChessAccent)
                }
            }
            val lines = matchingLiveEval?.lines.orEmpty()
            if (lines.isEmpty()) {
                Text("Calculating iterative MultiPV lines...", fontSize = 11.sp, color = ChessMuted)
            } else {
                lines.forEach { line ->
                    MultiPvLineRow(line = line, onPlayUpTo = { idx -> vm.playPvSequenceUpTo(line.pvUci, idx) })
                }
            }
        }
    }

    // Branching Variation Tree
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1916))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Variation Tree (tap to jump · long-press to edit)", fontSize = 10.sp, color = ChessMuted)
        val root = state.root
        if (root == null || root.children.isEmpty()) {
            Text("Move pieces on the board or import a PGN/FEN to build variations.", fontSize = 11.sp, color = ChessMuted)
        } else {
            MoveTreeBranch(
                parent = root,
                currentNodeId = state.currentNode?.id,
                indent = 0,
                onTapNode = { vm.jumpToNode(it) },
                onLongPressNode = onLongPressNode
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiPvLineRow(line: EngineLine, onPlayUpTo: (Int) -> Unit) {
    val scoreStr = ChessUtils.formatEvalScore(line.scoreCp, line.mate)
    val whiteAhead = line.scoreCp >= 0
    val tokens = line.pvSan.split(Regex("\\s+")).filter { it.isNotBlank() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (whiteAhead) Color(0xFFF2F0EC) else Color(0xFF11100E))
                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(4.dp))
                .padding(vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = scoreStr,
                color = if (whiteAhead) Color(0xFF1A1916) else Color(0xFFF2F0EC),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            var moveIdx = -1
            tokens.forEach { tok ->
                val isMoveNum = tok.matches(Regex("\\d+\\."))
                if (!isMoveNum) moveIdx++
                val capturedIdx = moveIdx
                Text(
                    text = tok,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (isMoveNum) ChessMuted else ChessText,
                    modifier = if (!isMoveNum && capturedIdx in line.pvUci.indices) {
                        Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .clickable { onPlayUpTo(capturedIdx) }
                            .padding(horizontal = 2.dp, vertical = 1.dp)
                    } else Modifier
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MoveTreeBranch(
    parent: MoveNode,
    currentNodeId: String?,
    indent: Int,
    onTapNode: (MoveNode) -> Unit,
    onLongPressNode: (MoveNode) -> Unit
) {
    if (parent.children.isEmpty()) return

    val mainSeq = mutableListOf<MoveNode>()
    var cur: MoveNode? = parent.children.firstOrNull()
    while (cur != null) {
        mainSeq.add(cur)
        if (cur.children.size > 1) break
        cur = cur.children.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (indent * 12).dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            mainSeq.forEach { node ->
                val selected = node.id == currentNodeId
                val isWhite = node.ply % 2 == 1
                val moveNo = (node.ply + 1) / 2
                val prefix = if (isWhite) "$moveNo." else if (node === mainSeq.first()) "$moveNo..." else ""
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (selected) Color(0x4581B64C) else Color.Transparent)
                        .combinedClickable(
                            onClick = { onTapNode(node) },
                            onLongClick = { onLongPressNode(node) }
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (prefix.isNotEmpty()) {
                        Text(prefix, fontSize = 10.sp, color = ChessMuted, fontFamily = FontFamily.Monospace)
                    }
                    node.classification?.let { cls ->
                        AsyncImage(
                            model = "file:///android_asset/icons/${cls.iconFile}",
                            contentDescription = cls.label,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = node.san ?: "",
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        color = if (selected) Color.White else ChessText
                    )
                }
            }
        }

        // Render sideline variations inside indented parentheses
        val branchPoint = mainSeq.lastOrNull()
        if (parent.children.size > 1) {
            for (i in 1 until parent.children.size) {
                val side = parent.children[i]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp)
                ) {
                    Text("( ", fontSize = 11.sp, color = Color(0xFF1BADA6), fontWeight = FontWeight.Bold)
                    Column {
                        val sMoveNo = (side.ply + 1) / 2
                        val sIsWhite = side.ply % 2 == 1
                        val sPrefix = if (sIsWhite) "$sMoveNo." else "$sMoveNo..."
                        val selected = side.id == currentNodeId
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (selected) Color(0x4581B64C) else Color.Transparent)
                                .combinedClickable(
                                    onClick = { onTapNode(side) },
                                    onLongClick = { onLongPressNode(side) }
                                )
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("$sPrefix${side.san ?: ""}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFFB7D6D4))
                        }
                        MoveTreeBranch(side, currentNodeId, indent + 1, onTapNode, onLongPressNode)
                    }
                    Text(" )", fontSize = 11.sp, color = Color(0xFF1BADA6), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (branchPoint != null && branchPoint.children.isNotEmpty()) {
            MoveTreeBranch(branchPoint, currentNodeId, indent, onTapNode, onLongPressNode)
        }
    }
}

@Composable
private fun GameReviewPanel(state: ChessUiState, vm: MainViewModel) {
    val opening = state.currentNode?.opening ?: state.reviewSummary?.opening
    var reviewDepthMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AsyncImage(model = "file:///android_asset/icons/book.png", contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = opening?.let { "${it.eco} · ${it.name}" } ?: state.headers.event,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = ChessText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Box {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (state.isReviewing) Color(0xFF24231F) else ChessSurfaceRaised)
                    .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(8.dp))
                    .clickable(enabled = !state.isReviewing) { reviewDepthMenuOpen = true }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "d${state.reviewDepth} ▾",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (state.isReviewing) ChessMuted else ChessText
                )
            }
            DropdownMenu(
                expanded = reviewDepthMenuOpen,
                onDismissRequest = { reviewDepthMenuOpen = false },
                containerColor = ChessSurface
            ) {
                REVIEW_DEPTH_OPTIONS.forEach { (depth, label) ->
                    val isSelected = state.reviewDepth == depth
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isSelected) "✓ $label" else "   $label",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) ChessAccent else ChessText
                            )
                        },
                        onClick = {
                            reviewDepthMenuOpen = false
                            vm.setReviewDepth(depth)
                        }
                    )
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        if (state.isReviewing) {
            OutlinedButton(onClick = { vm.stopGameReview() }) {
                Icon(Icons.Default.Stop, null, modifier = Modifier.size(14.dp), tint = Color(0xFFEF7D7A))
                Spacer(Modifier.width(4.dp))
                Text("${(state.reviewProgress * 100).toInt()}%", fontSize = 11.sp, color = Color(0xFFEF7D7A))
            }
        } else {
            Button(
                onClick = { vm.startGameReview(state.reviewDepth) },
                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F))
            ) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.reviewSummary == null) "Review" else "Re-Review", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (state.isReviewing) {
        LinearProgressIndicator(
            progress = { state.reviewProgress },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
            color = ChessAccent,
            trackColor = Color(0xFF141310)
        )
    }

    // White vs Black Accuracy Cards
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccuracyBox(state.headers.white, state.reviewSummary?.white?.accuracy, isWhite = true, modifier = Modifier.weight(1f))
        AccuracyBox(state.headers.black, state.reviewSummary?.black?.accuracy, isWhite = false, modifier = Modifier.weight(1f))
    }

    // Touch-scrubbable Evaluation Advantage Graph
    if (state.mainLineNodes.isNotEmpty()) {
        EvalGraph(
            totalPlies = state.mainLineNodes.size,
            evalByPly = state.evalByPly,
            mainLineNodes = state.mainLineNodes,
            currentPly = state.currentNode?.ply ?: 0,
            onSelectPly = { vm.jumpToMainLinePly(it) }
        )
    }

    // 10-Row Move Classification Breakdown Table
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1916))
            .padding(vertical = 4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text("Classification", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ChessMuted, modifier = Modifier.weight(1f))
            Text("W", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ChessMuted, modifier = Modifier.width(34.dp))
            Text("B", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ChessMuted, modifier = Modifier.width(34.dp))
        }
        MoveClassification.entries.forEach { cls ->
            val wCount = state.reviewSummary?.white?.counts?.get(cls) ?: 0
            val bCount = state.reviewSummary?.black?.counts?.get(cls) ?: 0
            val hasAny = wCount + bCount > 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hasAny) { vm.jumpToNextClassification(cls) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AsyncImage(
                        model = "file:///android_asset/icons/${cls.iconFile}",
                        contentDescription = cls.label,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = cls.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasAny) cls.color else Color(0xFF6B6964)
                    )
                }
                Text(
                    text = "$wCount",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (hasAny) ChessText else Color(0xFF6B6964),
                    modifier = Modifier.width(34.dp)
                )
                Text(
                    text = "$bCount",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (hasAny) ChessText else Color(0xFF6B6964),
                    modifier = Modifier.width(34.dp)
                )
            }
        }
    }
}

@Composable
private fun BotPanel(state: ChessUiState, onConfigure: () -> Unit, onSwitchToAnalysis: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1916))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.SmartToy, null, tint = ChessAccent, modifier = Modifier.size(28.dp))
            Column {
                Text(
                    "Stockfish 19 · Skill ${state.botConfig.skillLevel} (~${state.botConfig.estimatedElo} Elo)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = ChessText
                )
                Text(
                    if (state.botThinking) "Stockfish is thinking..." else "Offline match active — tap or drag your move",
                    fontSize = 11.sp,
                    color = ChessMuted
                )
            }
        }
        if (state.botThinking) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ChessAccent)
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onConfigure,
            colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F)),
            modifier = Modifier.weight(1f)
        ) { Text("New Bot Match", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        OutlinedButton(onClick = onSwitchToAnalysis, modifier = Modifier.weight(1f)) {
            Text("Analyze Position", color = ChessText, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AccuracyBox(label: String, accuracy: Double?, isWhite: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isWhite) Color(0xFFECE9E1) else Color(0xFF161512))
            .border(1.dp, if (isWhite) Color(0x40FFFFFF) else Color(0x20FFFFFF), RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isWhite) "White Accuracy" else "Black Accuracy",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (isWhite) Color(0x991A1916) else Color(0x99F2F0EC)
        )
        Text(
            text = accuracy?.let { "%.1f".format(it) } ?: "—",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            color = if (isWhite) Color(0xFF1A1916) else Color(0xFFF2F0EC)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isWhite) Color(0xCC1A1916) else Color(0xCCF2F0EC)
        )
    }
}

@Composable
private fun PlayerRow(
    name: String,
    elo: String,
    captured: List<Piece>,
    advantage: Int,
    pieceSetId: String,
    accuracy: Double?
) {
    val context = LocalContext.current
    val imageLoader = rememberSvgImageLoader()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ChessText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (elo.isNotBlank()) {
                    Text("($elo)", fontSize = 11.sp, color = ChessMuted, fontFamily = FontFamily.Monospace)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                captured.take(10).forEach { p ->
                    val code = ChessUtils.pieceAssetName(p) ?: return@forEach
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = code,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (advantage > 0) {
                    Text("+$advantage", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ChessMuted, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        if (accuracy != null) {
            Text(
                text = "%.1f%%".format(accuracy),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFB5E680),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x2881B64C))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

private fun curNodeForBack(node: MoveNode?): Boolean =
    node != null && (node.parent != null || !node.isInMainLine())

private val REVIEW_DEPTH_OPTIONS = listOf(
    8 to "d8  · Blitz",
    10 to "d10 · Quick",
    12 to "d12 · Fast",
    14 to "d14 · Standard",
    16 to "d16 · Strong",
    18 to "d18 · Deep",
    20 to "d20 · Very Deep",
    22 to "d22 · Master",
    24 to "d24 · Max"
)

private val ANALYSIS_DEPTH_OPTIONS = REVIEW_DEPTH_OPTIONS + (0 to "∞   · Infinite")
