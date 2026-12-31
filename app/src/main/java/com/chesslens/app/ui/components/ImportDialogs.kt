package com.chesslens.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.chesslens.app.model.RemoteGameItem
import com.chesslens.app.ui.theme.BOARD_THEMES
import com.chesslens.app.ui.theme.BoardThemePalette
import com.chesslens.app.ui.theme.ChessAccent
import com.chesslens.app.ui.theme.ChessMuted
import com.chesslens.app.ui.theme.ChessSurface
import com.chesslens.app.ui.theme.ChessText
import com.chesslens.app.ui.theme.PIECE_SETS
import com.chesslens.app.ui.theme.PieceStyleOption

@Composable
fun ImportGameDialog(
    remoteGames: List<RemoteGameItem>,
    loading: Boolean,
    error: String?,
    onFetchChessCom: (String) -> Unit,
    onFetchLichess: (String) -> Unit,
    onPickRemoteGame: (RemoteGameItem) -> Unit,
    onLoadPgn: (String) -> Unit,
    onLoadFen: (String) -> Unit,
    onClearRemote: () -> Unit,
    onDismiss: () -> Unit
) {
    var tabIdx by remember { mutableIntStateOf(0) }
    var username by remember { mutableStateOf("") }
    var textInput by remember { mutableStateOf("") }
    val tabs = listOf("Chess.com", "Lichess", "PGN", "FEN")

    AlertDialog(
        onDismissRequest = {
            onClearRemote()
            onDismiss()
        },
        containerColor = ChessSurface,
        title = { Text("Import Game or Position", fontWeight = FontWeight.Bold, color = ChessText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TabRow(selectedTabIndex = tabIdx, containerColor = Color(0xFF1C1B18), contentColor = ChessAccent) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = tabIdx == idx,
                            onClick = {
                                tabIdx = idx
                                onClearRemote()
                            },
                            text = { Text(title, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }

                when (tabIdx) {
                    0, 1 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                placeholder = { Text(if (tabIdx == 0) "Chess.com user" else "Lichess user", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { if (tabIdx == 0) onFetchChessCom(username) else onFetchLichess(username) },
                                enabled = username.isNotBlank() && !loading,
                                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F))
                            ) {
                                if (loading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Fetch", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (error != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x30CA3431))
                                    .border(1.dp, Color(0x66CA3431), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(error, color = Color(0xFFFFB2AF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(remoteGames, key = { it.id }) { g ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1B1A17))
                                        .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                        .clickable {
                                            onPickRemoteGame(g)
                                            onDismiss()
                                        }
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        "${g.white} (${g.whiteElo ?: "?"}) vs ${g.black} (${g.blackElo ?: "?"})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ChessText,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${g.result} · ${g.timeControl} · ${g.date}${g.openingName?.let { " · $it" } ?: ""}",
                                        fontSize = 10.sp,
                                        color = ChessMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("Paste PGN with optional (...) variations", fontSize = 12.sp) },
                            minLines = 5,
                            maxLines = 7,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onLoadPgn(textInput)
                                onDismiss()
                            },
                            enabled = textInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load PGN", fontWeight = FontWeight.Bold)
                        }
                    }

                    3 -> {
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", fontSize = 11.sp) },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onLoadFen(textInput)
                                onDismiss()
                            },
                            enabled = textInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load FEN", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = {
                onClearRemote()
                onDismiss()
            }) {
                Text("Close", color = ChessMuted)
            }
        }
    )
}

@Composable
fun ExportPgnDialog(
    pgn: String,
    fen: String,
    onCopyPgn: () -> Unit,
    onCopyFen: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChessSurface,
        title = { Text("Export Annotated PGN / FEN", fontWeight = FontWeight.Bold, color = ChessText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PGN (includes nested variations):", fontSize = 11.sp, color = ChessMuted)
                Text(
                    text = pgn,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = ChessText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF181714))
                        .padding(8.dp)
                )
                Text("Current FEN:", fontSize = 11.sp, color = ChessMuted)
                Text(
                    text = fen,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = ChessText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF181714))
                        .padding(8.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onCopyPgn,
                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F))
            ) {
                Text("Copy PGN", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onCopyFen) {
                Text("Copy FEN", color = ChessText)
            }
        }
    )
}

@Composable
fun ThemePickerDialog(
    selectedBoard: BoardThemePalette,
    selectedPiece: PieceStyleOption,
    onSelectBoard: (BoardThemePalette) -> Unit,
    onSelectPiece: (PieceStyleOption) -> Unit,
    onDismiss: () -> Unit
) {
    val imageLoader = rememberSvgImageLoader()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChessSurface,
        title = { Text("Board & Piece Themes", fontWeight = FontWeight.Bold, color = ChessText) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("Board Theme (8)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ChessMuted) }
                items(BOARD_THEMES.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (t in pair) {
                            val active = t.id == selectedBoard.id
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) Color(0xFF3A3832) else Color(0xFF1C1B18))
                                    .border(1.dp, if (active) ChessAccent else Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                    .clickable { onSelectBoard(t) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(16.dp).background(t.lightSquare))
                                Box(Modifier.size(16.dp).background(t.darkSquare))
                                Text(t.name, fontSize = 10.sp, color = ChessText, maxLines = 1)
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("Piece Style (8 SVG Sets)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ChessMuted)
                }
                items(PIECE_SETS.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (ps in pair) {
                            val active = ps.id == selectedPiece.id
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) Color(0xFF3A3832) else Color(0xFF1C1B18))
                                    .border(1.dp, if (active) ChessAccent else Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                    .clickable { onSelectPiece(ps) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AsyncImage(
                                    model = "file:///android_asset/pieces/${ps.id}/wN.svg",
                                    imageLoader = imageLoader,
                                    contentDescription = ps.name,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(ps.name, fontSize = 11.sp, color = ChessText, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F))
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun BotSetupDialog(
    initialSkill: Int,
    initialHumanWhite: Boolean,
    onStart: (skill: Int, humanWhite: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var skill by remember { mutableIntStateOf(initialSkill) }
    var humanWhite by remember { mutableStateOf(initialHumanWhite) }
    val elo = 800 + skill * 120

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChessSurface,
        title = { Text("Play vs Stockfish 19 Bot", fontWeight = FontWeight.Bold, color = ChessText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Skill Level $skill (est. ~$elo Elo)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = ChessAccent
                )
                Slider(
                    value = skill.toFloat(),
                    onValueChange = { skill = it.toInt() },
                    valueRange = 0f..20f,
                    steps = 19,
                    colors = SliderDefaults.colors(thumbColor = ChessAccent, activeTrackColor = ChessAccent)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { humanWhite = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (humanWhite) Color(0x3081B64C) else Color.Transparent
                        )
                    ) { Text("Play White", color = ChessText, fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { humanWhite = false },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (!humanWhite) Color(0x3081B64C) else Color.Transparent
                        )
                    ) { Text("Play Black", color = ChessText, fontSize = 12.sp) }
                }
                Text("Starts directly from the current board position.", fontSize = 11.sp, color = ChessMuted)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onStart(skill, humanWhite)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ChessAccent, contentColor = Color(0xFF14180F))
            ) {
                Text("Start Match", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ChessMuted) }
        }
    )
}

@Composable
fun DeveloperCreditsDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun openUrl(url: String) {
        runCatching {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url)
            )
            context.startActivity(intent)
        }
    }

    val instas = listOf(
        "@sabra.wav18" to "https://www.instagram.com/sabra.wav18/",
        "@begusaraikebhatar" to "https://www.instagram.com/begusaraikebhatar/",
        "@abhiiihuuuuuu" to "https://www.instagram.com/abhiiihuuuuuu/"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChessSurface,
        title = {
            Column {
                Text("Developer · Abhi Anand", fontWeight = FontWeight.ExtraBold, color = ChessText, fontSize = 18.sp)
                Text("Creator of ChessLens", fontSize = 12.sp, color = ChessAccent)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Follow & connect with Abhi Anand:", fontSize = 12.sp, color = ChessMuted)

                Button(
                    onClick = { openUrl("https://github.com/abhianand123") },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF33312C), contentColor = ChessText),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("GitHub · github.com/abhianand123", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Text("Instagram Accounts", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ChessMuted, modifier = Modifier.padding(top = 4.dp))
                instas.forEach { (handle, url) ->
                    Button(
                        onClick = { openUrl(url) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3306A), contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Instagram · $handle", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ChessAccent, fontWeight = FontWeight.Bold) }
        }
    )
}
