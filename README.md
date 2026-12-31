# ♟️ ChessLens Android — Native Offline Chess Review & Analysis

100% pure native Android app built with **Kotlin + Jetpack Compose + Material 3 + MVVM + Coroutines/StateFlow** (zero WebView/Capacitor) powered by the official **Stockfish 19 ARM64 (`libstockfish19.so`)** binary and `chesslib:1.3.4`.

## Features
- **Offline Self-Analysis:** Real-time iterative deepening `MultiPV=3`, green best-move arrows (`1/2/3`), optional red opponent threat arrow (`350ms`), clickable PV lines, battery-saver caps (`5s`/`10s`) & depth presets (`14/18/22/∞`), and Engine/Threat/Badge toggles.
- **Chess.com-Style Game Review:** ECO opening lookup (~3,865 openings), White & Black Accuracy %, touch-scrubbable Evaluation Advantage Graph, and all 10 classification badges + game-end king badges.
- **Non-Linear Branching Variation Tree:** `MoveNode` tree with sidelines in `( ... )`, floating **Back to Main Line** pill, long-press Promote/Delete Variation/Delete From Here, and full PGN import/export + Copy/Load FEN.
- **Custom Board Editor:** 12-piece palette + eraser, tap/drag placement, presets, turn + 4 castling flags, and strict king/pawn validation gate.
- **Play vs. Stockfish 19 Bot:** Offline match from any position (`Skill Level 0–20`).
- **Online Import + Offline Warning:** Fetch recent games via Chess.com & Lichess APIs with instant **No internet connection** warning when offline.
- **Themes & Audio:** 8 Board Themes, 8 Lichess SVG Piece Sets, and `SoundPool` audio with mute toggle.

## Build
Requires JDK 17+, Android SDK (`compileSdk 37.2`), and Gradle 9.x:
```bash
gradle assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Credits

Built by **[Abhi Anand](https://github.com/abhianand123)** (`https://github.com/abhianand123`).

### Follow on Instagram
- [@sabra.wav18](https://www.instagram.com/sabra.wav18/)
- [@begusaraikebhatar](https://www.instagram.com/begusaraikebhatar/)
- [@abhiiihuuuuuu](https://www.instagram.com/abhiiihuuuuuu/)
