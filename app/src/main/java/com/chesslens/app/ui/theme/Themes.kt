package com.chesslens.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

data class BoardThemePalette(
    val id: String,
    val name: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val coordLight: Color,
    val coordDark: Color
)

data class PieceStyleOption(
    val id: String,
    val name: String
)

val BOARD_THEMES = listOf(
    BoardThemePalette("tournament-green", "Tournament Green", Color(0xFFEEEED2), Color(0xFF769656), Color(0xFF769656), Color(0xFFEEEED2)),
    BoardThemePalette("classic-wood", "Classic Wood", Color(0xFFF0D9B5), Color(0xFFB58863), Color(0xFFB58863), Color(0xFFF0D9B5)),
    BoardThemePalette("icy-blue", "Icy Blue", Color(0xFFEAE9D2), Color(0xFF4B7399), Color(0xFF4B7399), Color(0xFFEAE9D2)),
    BoardThemePalette("slate", "Slate", Color(0xFFDEE3E6), Color(0xFF8CA2AD), Color(0xFF8CA2AD), Color(0xFFDEE3E6)),
    BoardThemePalette("purple", "Purple", Color(0xFFEFEFEF), Color(0xFF8877B7), Color(0xFF8877B7), Color(0xFFEFEFEF)),
    BoardThemePalette("coral", "Coral", Color(0xFFF5DBC3), Color(0xFFBB5746), Color(0xFFBB5746), Color(0xFFF5DBC3)),
    BoardThemePalette("emerald", "Emerald", Color(0xFFE6F0E6), Color(0xFF4A8F63), Color(0xFF4A8F63), Color(0xFFE6F0E6)),
    BoardThemePalette("midnight", "Midnight", Color(0xFFC9C9C9), Color(0xFF444444), Color(0xFF444444), Color(0xFFC9C9C9))
)

val PIECE_SETS = listOf(
    PieceStyleOption("cburnett", "Cburnett"),
    PieceStyleOption("merida", "Merida"),
    PieceStyleOption("alpha", "Alpha"),
    PieceStyleOption("staunty", "Staunty"),
    PieceStyleOption("california", "California"),
    PieceStyleOption("maestro", "Maestro"),
    PieceStyleOption("pixel", "Pixel"),
    PieceStyleOption("gioco", "Gioco")
)

val ChessBg = Color(0xFF1B1A17)
val ChessSurface = Color(0xFF262522)
val ChessSurfaceRaised = Color(0xFF312F2B)
val ChessAccent = Color(0xFF81B64C)
val ChessText = Color(0xFFF2F0EC)
val ChessMuted = Color(0xFF9F9D97)
val ChessBorder = Color(0x1FFFFFFF)

private val DarkPalette = darkColorScheme(
    primary = ChessAccent,
    onPrimary = Color(0xFF14180F),
    secondary = Color(0xFF1BADA6),
    background = ChessBg,
    surface = ChessSurface,
    surfaceVariant = ChessSurfaceRaised,
    onBackground = ChessText,
    onSurface = ChessText,
    onSurfaceVariant = ChessMuted,
    error = Color(0xFFCA3431)
)

@Composable
fun ChessLensTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
