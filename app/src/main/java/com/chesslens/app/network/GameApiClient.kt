package com.chesslens.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.chesslens.app.model.RemoteGameItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

@Serializable
private data class ChessComArchivesResponse(val archives: List<String> = emptyList())

@Serializable
private data class ChessComMonthResponse(val games: List<ChessComGame> = emptyList())

@Serializable
private data class ChessComPlayer(val username: String = "", val rating: Int = 0, val result: String = "")

@Serializable
private data class ChessComGame(
    val url: String = "",
    val pgn: String = "",
    @SerialName("time_control") val timeControl: String = "",
    @SerialName("time_class") val timeClass: String = "",
    @SerialName("end_time") val endTime: Long = 0,
    val white: ChessComPlayer = ChessComPlayer(),
    val black: ChessComPlayer = ChessComPlayer()
)

@Serializable
private data class LichessUser(val name: String = "")

@Serializable
private data class LichessPlayerInfo(val user: LichessUser? = null, val rating: Int? = null)

@Serializable
private data class LichessPlayers(val white: LichessPlayerInfo? = null, val black: LichessPlayerInfo? = null)

@Serializable
private data class LichessClock(val initial: Int = 0, val increment: Int = 0)

@Serializable
private data class LichessOpening(val eco: String = "", val name: String = "")

@Serializable
private data class LichessNdjsonGame(
    val id: String = "",
    val createdAt: Long = 0,
    val lastMoveAt: Long = 0,
    val speed: String = "",
    val clock: LichessClock? = null,
    val players: LichessPlayers? = null,
    val winner: String? = null,
    val status: String? = null,
    val opening: LichessOpening? = null,
    val pgn: String = ""
)

@Suppress("unused")
interface ChessApiEndpoints {
    @GET("pub/player/{username}/games/archives")
    suspend fun getChessComArchives(@Path("username") username: String): okhttp3.ResponseBody
}

class GameApiClient(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun friendlyError(err: Throwable): Throwable {
        return when (err) {
            is UnknownHostException, is ConnectException, is SocketTimeoutException, is IOException ->
                IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to fetch online games. Offline analysis, PGN/FEN, Board Editor & Bot still work!")
            else -> err
        }
    }

    // Retrofit instance ready for typed Chess.com PubAPI expansion
    @Suppress("unused")
    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl("https://api.chess.com/")
        .client(client)
        .build()

    private fun formatDate(ms: Long): String =
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms))

    private fun formatTimeControl(raw: String): String {
        if (raw.isBlank()) return "Standard"
        if (raw.contains('/')) return "Daily"
        val parts = raw.split('+')
        val base = parts.getOrNull(0)?.toIntOrNull() ?: return raw
        val inc = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val mins = base / 60
        return if (inc > 0) "$mins+$inc" else "${mins} min"
    }

    private fun chessComResult(w: String, b: String): String = when {
        w == "win" -> "1-0"
        b == "win" -> "0-1"
        w in setOf("agreed", "repetition", "stalemate", "insufficient", "50move", "timevsinsufficient") ||
            b in setOf("agreed", "repetition", "stalemate", "insufficient", "50move", "timevsinsufficient") -> "1/2-1/2"
        else -> "*"
    }

    suspend fun fetchChessComGames(username: String): Result<List<RemoteGameItem>> = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection! Connect to Wi-Fi or mobile data to fetch Chess.com games.")
            )
        }
        runCatching {
            val clean = username.trim().lowercase()
            require(clean.isNotEmpty()) { "Enter a Chess.com username." }

            val archivesReq = Request.Builder()
                .url("https://api.chess.com/pub/player/$clean/games/archives")
                .header("User-Agent", "ChessLensAndroid/1.0")
                .build()
            val archivesBody = client.newCall(archivesReq).execute().use { res ->
                if (res.code == 404) error("Chess.com user \"$username\" not found.")
                if (!res.isSuccessful) error("Chess.com API error (${res.code}).")
                res.body?.string() ?: "{}"
            }
            val archives = json.decodeFromString<ChessComArchivesResponse>(archivesBody).archives
            if (archives.isEmpty()) error("No public games found for \"$username\".")

            val collected = mutableListOf<ChessComGame>()
            for (url in archives.reversed().take(3)) {
                if (collected.size >= 25) break
                val req = Request.Builder().url(url).header("User-Agent", "ChessLensAndroid/1.0").build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val body = res.body?.string() ?: "{}"
                        val games = json.decodeFromString<ChessComMonthResponse>(body).games
                            .filter { it.pgn.isNotBlank() }
                            .reversed()
                        collected.addAll(games)
                    }
                }
            }
            if (collected.isEmpty()) error("No games with PGN found for \"$username\".")

            collected.take(25).map { g ->
                RemoteGameItem(
                    id = g.url.ifBlank { "${g.endTime}-${g.white.username}" },
                    source = "Chess.com",
                    white = g.white.username,
                    whiteElo = g.white.rating.takeIf { it > 0 },
                    black = g.black.username,
                    blackElo = g.black.rating.takeIf { it > 0 },
                    result = chessComResult(g.white.result, g.black.result),
                    searchedIsWhite = g.white.username.lowercase() == clean,
                    timeControl = "${g.timeClass.replaceFirstChar { it.uppercase() }} ${formatTimeControl(g.timeControl)}".trim(),
                    date = formatDate(g.endTime * 1000L),
                    openingName = null,
                    pgn = g.pgn
                )
            }
        }.recoverCatching { throw friendlyError(it) }
    }

    suspend fun fetchLichessGames(username: String): Result<List<RemoteGameItem>> = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection! Connect to Wi-Fi or mobile data to fetch Lichess games.")
            )
        }
        runCatching {
            val clean = username.trim()
            require(clean.isNotEmpty()) { "Enter a Lichess username." }

            val req = Request.Builder()
                .url("https://lichess.org/api/games/user/$clean?max=25&pgnInJson=true&opening=true")
                .header("Accept", "application/x-ndjson")
                .header("User-Agent", "ChessLensAndroid/1.0")
                .build()
            val body = client.newCall(req).execute().use { res ->
                if (res.code == 404) error("Lichess user \"$clean\" not found.")
                if (!res.isSuccessful) error("Lichess API error (${res.code}).")
                res.body?.string() ?: ""
            }
            val lower = clean.lowercase()
            val list = mutableListOf<RemoteGameItem>()
            for (line in body.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val g = runCatching { json.decodeFromString<LichessNdjsonGame>(trimmed) }.getOrNull() ?: continue
                if (g.pgn.isBlank()) continue
                val wName = g.players?.white?.user?.name ?: "Anonymous"
                val bName = g.players?.black?.user?.name ?: "Anonymous"
                val result = when {
                    g.winner == "white" -> "1-0"
                    g.winner == "black" -> "0-1"
                    g.status in setOf("draw", "stalemate") -> "1/2-1/2"
                    else -> "*"
                }
                val tc = g.clock?.let { "${it.initial / 60}+${it.increment}" } ?: g.speed.ifBlank { "Standard" }
                val ts = if (g.lastMoveAt > 0) g.lastMoveAt else g.createdAt
                list.add(
                    RemoteGameItem(
                        id = g.id,
                        source = "Lichess",
                        white = wName,
                        whiteElo = g.players?.white?.rating,
                        black = bName,
                        blackElo = g.players?.black?.rating,
                        result = result,
                        searchedIsWhite = wName.lowercase() == lower,
                        timeControl = tc,
                        date = formatDate(ts),
                        openingName = g.opening?.name,
                        pgn = g.pgn
                    )
                )
            }
            if (list.isEmpty()) error("No public games found for \"$clean\".")
            list
        }.recoverCatching { throw friendlyError(it) }
    }
}
