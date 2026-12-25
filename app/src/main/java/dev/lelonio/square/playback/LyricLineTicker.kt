package dev.lelonio.square.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import dev.lelonio.square.data.Lyrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the line being sung where the artist is, in the notification, on the
 * lock screen and in the car; see CarArtworkPlayer.showLine.
 *
 * The service's own, so it carries on with the app closed. The words are asked
 * for as the app asks for them, and the lyrics library answers a song it has
 * already been asked about from what it kept, so the two cost one lookup.
 *
 * Only the line's change is sent on, a few times a minute, and a little before
 * it is sung: the system takes a moment to draw it. The wait is for the next
 * line's own time, cut short a few times a second for a seek to be noticed.
 */
class LyricLineTicker(
    private val app: dev.lelonio.square.SquareApplication,
    private val scope: CoroutineScope,
    private val player: () -> Player?,
    private val out: () -> CarArtworkPlayer?,
    private val wantWidgetLine: () -> Boolean = { false },
    private val onLineChanged: (String?) -> Unit = {},
    private val onLinesChanged: (String?, String?, String?) -> Unit = { _, _, _ -> },
) {
    private var job: Job? = null
    private var lastEmitted: Triple<String?, String?, String?> = Triple(null, null, null)

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { run() }
    }

    private fun emit(prev: String?, current: String?, next: String?) {
        val triplet = Triple(prev, current, next)
        if (triplet != lastEmitted) {
            lastEmitted = triplet
            onLineChanged(current)
            onLinesChanged(prev, current, next)
        }
    }

    private suspend fun CoroutineScope.run() {
        var forUri: String? = null
        var forChoices = 0
        var lyrics: Lyrics? = null
        var fetch: Job? = null
        var shownOn: CarArtworkPlayer? = null
        while (isActive) {
            val session = out()
            if (session !== shownOn) {
                shownOn?.showLine(null)
                shownOn = session
            }
            val p = player()
            val uri = p?.currentMediaItem?.mediaId
            val wantsNotif = app.preferences.lyricsInNotification.value
            val wantsWidget = wantWidgetLine()
            if (p == null || uri == null || (!wantsNotif && !wantsWidget)) {
                session?.showLine(null)
                emit(null, null, null)
                delay(IDLE_MS)
                continue
            }
            val choices = dev.lelonio.square.backend.lyrics.LyricsLibrary.choices
            if (uri != forUri || choices != forChoices) {
                val metadata = p.mediaMetadata
                val title = metadata.title?.toString().orEmpty()
                session?.showLine(null)
                emit(null, null, null)
                lyrics = null
                fetch?.cancel()
                if (title.isBlank()) {
                    delay(IDLE_MS)
                    continue
                }
                forUri = uri
                forChoices = choices
                val artist = metadata.artist?.toString().orEmpty()
                val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                fetch = launch {
                    val found = runCatching {
                        withContext(Dispatchers.IO) { app.activeBackend.lyrics(uri, title, artist, duration) }
                    }.getOrNull()
                    if (forUri == uri && forChoices == choices) lyrics = found?.takeIf { it.synced }
                }
            }
            val words = lyrics
            if (words == null || !p.isPlaying) {
                delay(IDLE_MS)
                continue
            }
            val speed = p.playbackParameters.speed.coerceAtLeast(0.1f)
            val position = p.currentPosition - offsetMs() + (DRAWN_AFTER_MS * speed).toLong()
            val (prev, line, nextLine, nextAt) = lineTripletAt(words.lines, position)
            if (wantsNotif) session?.showLine(line) else session?.showLine(null)
            if (wantsWidget) emit(prev, line, nextLine) else emit(null, null, null)
            delay(nextAt?.let { ((it - position) / speed).toLong().coerceIn(80L, TICK_MS) } ?: TICK_MS)
        }
    }

    private fun offsetMs(): Long {
        val offsets = app.preferences.lyricsOffsets.value
        if (offsets.isEmpty()) return 0
        val audio = app.getSystemService(android.media.AudioManager::class.java) ?: return 0
        return (offsets[dev.lelonio.square.ui.player.currentOutput(audio).key] ?: 0).toLong()
    }

    internal data class Triplet(val prev: String?, val current: String?, val next: String?, val nextAtMs: Long?)

    internal companion object {
        fun lineAt(lines: List<dev.lelonio.square.data.LyricLine>, position: Long): Pair<String?, Long?> {
            val t = lineTripletAt(lines, position)
            return t.current to t.nextAtMs
        }

        fun lineTripletAt(lines: List<dev.lelonio.square.data.LyricLine>, position: Long): Triplet {
            val nonBlank = lines.filter { it.text.isNotBlank() && it.startTimeMs != null }
            val idx = nonBlank.indexOfLast { (it.startTimeMs ?: Long.MAX_VALUE) <= position }
            if (idx < 0) {
                val first = nonBlank.firstOrNull()
                return Triplet(null, null, first?.text?.trim(), first?.startTimeMs)
            }
            val prev = nonBlank.getOrNull(idx - 1)?.text?.trim()
            val current = nonBlank[idx].text.trim()
            val nextEntry = nonBlank.getOrNull(idx + 1)
            return Triplet(prev, current, nextEntry?.text?.trim(), nextEntry?.startTimeMs)
        }

        private const val DRAWN_AFTER_MS = 140L
        private const val TICK_MS = 280L
        private const val IDLE_MS = 1_000L
    }
}
