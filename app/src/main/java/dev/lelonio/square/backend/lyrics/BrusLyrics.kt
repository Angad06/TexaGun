package dev.lelonio.square.backend.lyrics

import dev.lelonio.square.backend.youtube.YouTubeBackend
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.nativecore.NativeBridge
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Bru's Lyrics TTML archive (`https://github.com/heysoybruno099/brus-lyrics`).
 *
 * Syllable-level, word-synced TTML lyrics addressed directly by Spotify ID
 * (with relinked edition fallback) and indexed in `database/catalog.json` for
 * YouTube Music ID and normalized title/artist/duration matching.
 */
object BrusLyrics {

    private data class CatalogEntry(
        val spotifyId: String?,
        val ytmId: String?,
        val titleNorm: String,
        val artistNorm: String,
        val durationMs: Long,
        val filePath: String,
    )

    private val http = OkHttpClient.Builder()
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedCatalog: List<CatalogEntry> = emptyList()

    @Volatile
    private var catalogLoadedAtMs: Long = 0L

    suspend fun lyrics(trackUri: String, title: String, artist: String, durationMs: Long): Lyrics? =
        withContext(Dispatchers.IO) {
            if (trackUri.startsWith("spotify:track:")) {
                val id = trackUri.substringAfterLast(':')
                fetchTtml("$TTML_BASE/$id.ttml", id)?.let { return@withContext it }

                for (other in alternatives(trackUri).take(2)) {
                    val alt = other.takeIf { it.startsWith("spotify:track:") }
                        ?.substringAfterLast(':')
                        ?: continue
                    if (alt == id) continue
                    fetchTtml("$TTML_BASE/$alt.ttml", alt)?.let { return@withContext it }
                }
            }

            // Fallback through indexed catalog.json (handles YouTube Music IDs & fuzzy title/artist).
            val catalog = loadCatalog()
            if (catalog.isEmpty()) return@withContext null

            val ytmId = trackUri.takeIf { it.startsWith(YouTubeBackend.TRACK_PREFIX) }
                ?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() }

            val byYtm = ytmId?.let { id -> catalog.firstOrNull { it.ytmId == id } }
            if (byYtm != null) {
                fetchTtml("$RAW_ROOT/${byYtm.filePath}", byYtm.spotifyId ?: ytmId)?.let { return@withContext it }
            }

            val normTitle = normalize(title)
            val normArtist = normalize(artist)
            if (normTitle.isBlank()) return@withContext null

            val match = catalog.firstOrNull { entry ->
                entry.titleNorm == normTitle &&
                    (normArtist.isBlank() || entry.artistNorm == normArtist ||
                        entry.artistNorm.contains(normArtist) || normArtist.contains(entry.artistNorm)) &&
                    (durationMs <= 0L || entry.durationMs <= 0L || abs(entry.durationMs - durationMs) <= 2_500L)
            } ?: return@withContext null

            fetchTtml("$RAW_ROOT/${match.filePath}", match.spotifyId ?: match.titleNorm)
        }

    private fun fetchTtml(url: String, key: String): Lyrics? {
        val raw = runCatching {
            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            }
        }.getOrNull() ?: return null

        return Ttml.parse(raw)?.also {
            android.util.Log.i(
                TAG,
                "$key: ${it.lines.size} lines, ${it.lines.count { line -> line.words.isNotEmpty() }} timed by word",
            )
        }
    }

    private fun loadCatalog(): List<CatalogEntry> {
        val now = System.currentTimeMillis()
        if (cachedCatalog.isNotEmpty() && now - catalogLoadedAtMs < CATALOG_TTL_MS) {
            return cachedCatalog
        }
        val parsed = runCatching {
            val req = Request.Builder().url(CATALOG_URL).build()
            val body = http.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            } ?: return@runCatching emptyList()

            val songs = JSONObject(body).optJSONArray("songs") ?: return@runCatching emptyList()
            buildList(songs.length()) {
                for (i in 0 until songs.length()) {
                    val obj = songs.optJSONObject(i) ?: continue
                    val filePath = obj.optString("file_path").takeIf { it.isNotBlank() } ?: continue
                    val title = obj.optString("title_norm").ifBlank { normalize(obj.optString("title")) }
                    val artist = obj.optString("artist_norm").ifBlank { normalize(obj.optString("artist")) }
                    add(
                        CatalogEntry(
                            spotifyId = obj.optString("spotify_id").takeIf { it.isNotBlank() },
                            ytmId = obj.optString("ytm_id").takeIf { it.isNotBlank() },
                            titleNorm = title,
                            artistNorm = artist,
                            durationMs = obj.optLong("duration_ms", 0L),
                            filePath = filePath.trimStart('/'),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (parsed.isNotEmpty()) {
            cachedCatalog = parsed
            catalogLoadedAtMs = now
        }
        return cachedCatalog
    }

    private fun alternatives(trackUri: String): List<String> = runCatching {
        val answer = NativeBridge.trackRelatives(trackUri) ?: return emptyList()
        val array = JSONObject(answer).optJSONArray("alternatives") ?: return emptyList()
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) }
    }.getOrDefault(emptyList())

    internal fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(DIACRITICS, "")
            .replace(NON_ALNUM, " ")
            .replace(SPACES, " ")
            .trim()
    }

    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM = Regex("[^a-z0-9\\s]+")
    private val SPACES = Regex("\\s+")

    private const val RAW_ROOT = "https://raw.githubusercontent.com/heysoybruno099/brus-lyrics/main"
    private const val TTML_BASE = "$RAW_ROOT/database/ttml"
    private const val CATALOG_URL = "$RAW_ROOT/database/catalog.json"
    private const val CATALOG_TTL_MS = 60 * 60 * 1_000L
    private const val TAG = "SquareBrusLyrics"
}
