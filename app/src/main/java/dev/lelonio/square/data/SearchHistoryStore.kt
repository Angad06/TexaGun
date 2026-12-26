package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Local search history covering BOTH:
 * - typed search queries (YouTube Music / Spotify style), and
 * - tapped tracks, artists, albums, playlists, and shows (with artwork & subtitle).
 *
 * Writes are synchronized so rapid consecutive saves/removals never race.
 */
class SearchHistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SearchHistoryEntry.serializer())
    private val legacy = ListSerializer(CatalogTrack.serializer())
    private val lock = Any()

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<SearchHistoryEntry>> = _entries.asStateFlow()

    /** The songs among them, for the places that can only use songs. */
    val tracks: StateFlow<List<CatalogTrack>> = MutableStateFlow(
        _entries.value.mapNotNull { it.track },
    ).also { flow ->
        _tracksMirror = flow
    }.asStateFlow()

    /** Records a play, moving a repeat to the front rather than adding it twice. */
    suspend fun record(track: CatalogTrack) = withContext(Dispatchers.IO) {
        record(
            SearchHistoryEntry(
                uri = track.uri,
                title = track.name,
                subtitle = track.artist,
                artworkUrl = track.artworkUrl,
                track = track,
                timestampMs = System.currentTimeMillis(),
            ),
        )
    }

    /** Records a typed search query for [backendId], collapsing quick prefix refinements. */
    suspend fun recordQuery(query: String, backendId: String) = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("spotify:")) {
            return@withContext
        }
        val uri = "$QUERY_URI_PREFIX$backendId:$lower"
        val now = System.currentTimeMillis()
        val entry = SearchHistoryEntry(
            uri = uri,
            title = trimmed,
            subtitle = "",
            artworkUrl = null,
            track = null,
            query = trimmed,
            backend = backendId,
            timestampMs = now,
        )
        synchronized(lock) {
            val current = _entries.value
            val filtered = current.filterIndexed { idx, existing ->
                if (existing.uri == uri) return@filterIndexed false
                // Collapse rapid typing refinements (e.g. "jo", "joj", "joji") into one row.
                if (idx == 0 && existing.isQuery && existing.backend == backendId &&
                    now - existing.timestampMs < PREFIX_COLLAPSE_MS
                ) {
                    val prev = existing.query?.lowercase().orEmpty()
                    if (lower.startsWith(prev) || prev.startsWith(lower)) return@filterIndexed false
                }
                true
            }
            save((listOf(entry) + filtered).take(LIMIT))
        }
    }

    /** Records a track or context item opened from search results. */
    suspend fun record(entry: SearchHistoryEntry) = withContext(Dispatchers.IO) {
        val stamped = if (entry.timestampMs == 0L) entry.copy(timestampMs = System.currentTimeMillis()) else entry
        synchronized(lock) {
            save((listOf(stamped) + _entries.value.filterNot { it.uri == stamped.uri }).take(LIMIT))
        }
    }

    /** Takes one row out of the history. */
    suspend fun remove(uri: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            save(_entries.value.filterNot { it.uri == uri })
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            save(emptyList())
        }
    }

    private fun save(entries: List<SearchHistoryEntry>) {
        _entries.value = entries
        _tracksMirror?.value = entries.mapNotNull { it.track }
        prefs.edit().putString(KEY_ENTRIES, json.encodeToString(serializer, entries)).apply()
    }

    private fun load(): List<SearchHistoryEntry> {
        prefs.getString(KEY_ENTRIES, null)?.let { raw ->
            return runCatching { json.decodeFromString(serializer, raw) }
                .getOrDefault(emptyList())
                .take(LIMIT)
        }
        // What earlier versions kept, which was songs and nothing else.
        val raw = prefs.getString(KEY_TRACKS, null) ?: return emptyList()
        return runCatching { json.decodeFromString(legacy, raw) }
            .getOrDefault(emptyList())
            .take(LIMIT)
            .map {
                SearchHistoryEntry(
                    uri = it.uri,
                    title = it.name,
                    subtitle = it.artist,
                    artworkUrl = it.artworkUrl,
                    track = it,
                )
            }
    }

    private var _tracksMirror: MutableStateFlow<List<CatalogTrack>>? = null

    private companion object {
        const val FILE_NAME = "square_search_history"
        const val KEY_TRACKS = "tracks"
        const val KEY_ENTRIES = "entries"
        const val QUERY_URI_PREFIX = "search:"
        const val PREFIX_COLLAPSE_MS = 12_000L
        const val LIMIT = 40
    }
}

/**
 * One item in search history: a song, a context page (artist/album/playlist/show),
 * or a typed search query.
 */
@Serializable
data class SearchHistoryEntry(
    val uri: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val track: CatalogTrack? = null,
    val query: String? = null,
    val backend: String? = null,
    val timestampMs: Long = 0L,
) {
    /** Whether this row represents a raw search query rather than a track or page. */
    val isQuery: Boolean get() = query != null

    /** Whether opening this means opening a page rather than playing a song or re-running a query. */
    val isContext: Boolean get() = track == null && query == null
}
