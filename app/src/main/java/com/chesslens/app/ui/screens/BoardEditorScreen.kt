package com.chesslens.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chesslens.app.engine.ChessUtils
import com.chesslens.app.ui.components.rememberSvgImageLoader
import com.chesslens.app.ui.theme.BoardThemePalette
import com.chesslens.app.ui.theme.ChessAccent
import com.chesslens.app.ui.theme.ChessBg
import com.chesslens.app.ui.theme.ChessMuted
import com.chesslens.app.ui.theme.ChessSurface
import com.chesslens.app.ui.theme.ChessText
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Square
import kotlin.math.roundToInt

private val WHITE_PALETTE = listOf(
    Piece.WHITE_KING, Piece.WHITE_QUEEN, Piece.WHITE_ROOK,
    Piece.WHITE_BISHOP, Piece.WHITE_KNIGHT, Piece.WHITE_PAWN
)

private val BLACK_PALETTE = listOf(
    Piece.BLACK_KING, Piece.BLACK_QUEEN, Piece.BLACK_ROOK,
    Piece.BLACK_BISHOP, Piece.BLACK_KNIGHT, Piece.BLACK_PAWN
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardEditorScreen(
    initialFen: String,
    theme: BoardThemePalette,
    pieceSetId: String,
    onClose: () -> Unit,
    onLoadFen: (String) -> Unit
) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    val imageLoader = rememberSvgImageLoader()
    val density = LocalDensity.current

    val pieces = remember {
        mutableStateMapOf<Square, Piece>().apply {
            putAll(ChessUtils.parseSquaresFromFen(initialFen))
        }
    }
    var selectedTool by remember { mutableStateOf<Piece?>(Piece.WHITE_QUEEN) } // null = eraser
    var whiteToMove by remember { mutableStateOf(initialFen.split(Regex("\\s+")).getOrNull(1) != "b") }
    val initCastle = initialFen.split(Regex("\\s+")).getOrNull(2) ?: "KQkq"
    var wOO by remember { mutableStateOf(initCastle.contains('K')) }
    var wOOO by remember { mutableStateOf(initCastle.contains('Q')) }
    var bOO by remember { mutableStateOf(initCastle.contains('k')) }
    var bOOO by remember { mutableStateOf(initCastle.contains('q')) }

    var draggingSquare by remember { mutableStateOf<Square?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }

    val validationError = ChessUtils.validateEditorPosition(pieces)
    val builtFen = ChessUtils.buildFenFromEditor(pieces, whiteToMove, wOO, wOOO, bOO, bOOO)

    Scaffold(
        containerColor = ChessBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF21201D)),
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ChessText)
                    }
                },
                title = { Text("Board Editor", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = ChessText) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // White Palette (6 pieces)
            PaletteRow(
                pieces = WHITE_PALETTE,
                selectedTool = selectedTool,
                pieceSetId = pieceSetId,
                onSelect = { selectedTool = it },
                onClearTool = null
            )

            // Interactive Editor Board (tap-to-place + drag-and-drop move/erase)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp))
            ) {
                val boardPx = with(density) { maxWidth.toPx() }
                val sqPx = boardPx / 8f
                val sqDp = maxWidth / 8f

                fun toSquare(offset: Offset): Square? {
                    val col = (offset.x / sqPx).toInt()
                    val row = (offset.y / sqPx).toInt()
                    if (col !in 0..7 || row !in 0..7) return null
                    return Square.squareAt((7 - row) * 8 + col)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(selectedTool) {
                            detectTapGestures { pos ->
                                val sq = toSquare(pos) ?: return@detectTapGestures
                                val tool = selectedTool
                                if (tool == null) {
                                    pieces.remove(sq)
                                } else if (pieces[sq] == tool) {
                                    pieces.remove(sq)
                                } else {
                                    pieces[sq] = tool
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val sq = toSquare(start) ?: return@detectDragGestures
                                    if (pieces.containsKey(sq)) {
                                        draggingSquare = sq
                                        dragPos = start
                                    }
                                },
                                onDrag = { change, _ ->
                                    if (draggingSquare != null) {
                                        change.consume()
                                        dragPos = change.position
                                    }
                                },
                                onDragEnd = {
                                    val from = draggingSquare
                                    val to = toSquare(dragPos)
                                    draggingSquare = null
                                    if (from != null) {
                                        val movedPiece = pieces.remove(from)
                                        if (to != null && movedPiece != null) {
                                            pieces[to] = movedPiece
                                        }
                                    }
                                },
                                onDragCancel = { draggingSquare = null }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (r in 0..7) {
                            for (c in 0..7) {
                                val light = (r + c) % 2 == 0
                                drawRect(
                                    color = if (light) theme.lightSquare else theme.darkSquare,
                                    topLeft = Offset(c * sqPx, r * sqPx),
                                    size = Size(sqPx, sqPx)
                                )
                            }
                        }
                    }

                    for ((sq, piece) in pieces) {
                        if (sq == draggingSquare) continue
                        val code = ChessUtils.pieceAssetName(piece) ?: continue
                        val col = sq.file.ordinal
                        val row = 7 - sq.rank.ordinal
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                                .build(),
                            imageLoader = imageLoader,
                            contentDescription = code,
                            modifier = Modifier
                                .offset(x = sqDp * col, y = sqDp * row)
                                .size(sqDp)
                        )
                    }

                    draggingSquare?.let { from ->
                        val code = pieces[from]?.let { ChessUtils.pieceAssetName(it) }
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
                                            (dragPos.x - sqPx * 0.55f).roundToInt(),
                                            (dragPos.y - sqPx * 0.65f).roundToInt()
                                        )
                                    }
                                    .size(sqDp * 1.15f)
                            )
                        }
                    }
                }
            }

            // Black Palette + Eraser
            PaletteRow(
                pieces = BLACK_PALETTE,
                selectedTool = selectedTool,
                pieceSetId = pieceSetId,
                onSelect = { selectedTool = it },
                onClearTool = { selectedTool = null }
            )

            // Presets
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        pieces.clear()
                        pieces.putAll(ChessUtils.parseSquaresFromFen(ChessUtils.START_FEN))
                        wOO = true; wOOO = true; bOO = true; bOOO = true; whiteToMove = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Pos", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        pieces.clear()
                        wOO = false; wOOO = false; bOO = false; bOOO = false
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Board", fontSize = 12.sp)
                }
            }

            // Side to Move + Castling Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ChessSurface)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("To move:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ChessMuted)
                    Spacer(Modifier.width(8.dp))
                    RadioButton(
                        selected = whiteToMove,
                        onClick = { whiteToMove = true },
                        colors = RadioButtonDefaults.colors(selectedColor = ChessAccent)
                    )
                    Text("White", fontSize = 12.sp, color = ChessText)
                    Spacer(Modifier.width(12.dp))
                    RadioButton(
                        selected = !whiteToMove,
                        onClick = { whiteToMove = false },
                        colors = RadioButtonDefaults.colors(selectedColor = ChessAccent)
                    )
                    Text("Black", fontSize = 12.sp, color = ChessText)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    CastleCheck("W O-O", wOO) { wOO = it }
                    CastleCheck("W O-O-O", wOOO) { wOOO = it }
                    CastleCheck("B O-O", bOO) { bOO = it }
                    CastleCheck("B O-O-O", bOOO) { bOOO = it }
                }
            }

            // Validation Status + FEN Preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (validationError == null) Color(0x2281B64C) else Color(0x26CA3431))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (validationError == null) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = if (validationError == null) ChessAccent else Color(0xFFEF6C6A),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = validationError ?: "Valid position ready to load",
                    color = if (validationError == null) Color(0xFFB5E680) else Color(0xFFF69C99),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = builtFen,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ChessMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF151412))
                    .padding(8.dp)
            )

            // Validation-gated Load Button
            Button(
                onClick = { onLoadFen(builtFen) },
                enabled = validationError == null,
                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Load Position into Analysis", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun PaletteRow(
    pieces: List<Piece>,
    selectedTool: Piece?,
    pieceSetId: String,
    onSelect: (Piece) -> Unit,
    onClearTool: (() -> Unit)?
) {
    val context = LocalContext.current
    val imageLoader = rememberSvgImageLoader()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ChessSurface)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (p in pieces) {
            val code = ChessUtils.pieceAssetName(p) ?: continue
            val active = selectedTool == p
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) Color(0x4081B64C) else Color(0xFF34322D))
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) ChessAccent else Color(0x18FFFFFF),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelect(p) },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data("file:///android_asset/pieces/$pieceSetId/$code.svg")
                        .build(),
                    imageLoader = imageLoader,
                    contentDescription = code,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        if (onClearTool != null) {
            val eraserActive = selectedTool == null
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (eraserActive) Color(0x40CA3431) else Color(0xFF34322D))
                    .border(
                        width = if (eraserActive) 2.dp else 1.dp,
                        color = if (eraserActive) Color(0xFFCA3431) else Color(0x18FFFFFF),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onClearTool() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Backspace, contentDescription = "Eraser", tint = ChessText, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CastleCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onChange(!checked) }) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = ChessAccent, checkmarkColor = Color(0xFF14180F)),
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(2.dp))
        Text(label, fontSize = 10.sp, color = ChessText)
    }
}
