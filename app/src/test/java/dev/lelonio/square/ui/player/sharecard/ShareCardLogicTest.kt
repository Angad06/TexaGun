package dev.lelonio.square.ui.player.sharecard

import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.data.LyricsCredit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareCardLogicTest {
    @Test
    fun trackUrlsSupportSpotifyAndYouTubeMusic() {
        assertEquals(
            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
            ShareCardPolicy.trackWebUrl("spotify:track:4uLU6hMCjMI75M1A2tKUQC"),
        )
        assertEquals(
            "https://open.spotify.com/episode/abc123",
            ShareCardPolicy.trackWebUrl("spotify:episode:abc123"),
        )
        assertEquals(
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            ShareCardPolicy.trackWebUrl("ytmusic:dQw4w9WgXcQ"),
        )
        assertEquals("", ShareCardPolicy.trackWebUrl("local:file.mp3"))
        assertTrue(ShareCardPolicy.isSpotifyTrackUri("spotify:track:123"))
        assertFalse(ShareCardPolicy.isSpotifyTrackUri("ytmusic:123"))
    }

    @Test
    fun displayTranslationSuppressesDuplicatesAndBlanks() {
        assertEquals("", ShareCardPolicy.displayTranslation("Hello", "   "))
        assertEquals("", ShareCardPolicy.displayTranslation("Hello, world!", "hello world"))
        assertEquals("Hola mundo", ShareCardPolicy.displayTranslation("Hello world", "Hola mundo"))
    }

    @Test
    fun creditTextFormatsProviderAndContributors() {
        val lyrics = Lyrics(
            lines = listOf(LyricLine(0L, "Hello")),
            synced = true,
            credit = LyricsCredit(
                provider = "Lyrics from Spicy Lyrics",
                uploader = "spikerko",
                uploaderUrl = "https://example.com/u",
                maker = "gc",
                makerUrl = "https://example.com/m",
            ),
        )
        assertEquals(
            "Lyrics from Spicy Lyrics\nuploaded by spikerko, made by gc",
            ShareCardPolicy.creditText(lyrics, false),
        )
        assertEquals(
            "Lyrics from Spicy Lyrics\nuploaded by spikerko\nhttps://example.com/u\nmade by gc\nhttps://example.com/m",
            ShareCardPolicy.creditText(lyrics, true),
        )
    }

    @Test
    fun creditSpaceSplitsRowsAndFindsNameSpans() {
        assertArrayEquals(
            arrayOf("Lyrics from Spicy Lyrics", "uploaded by A, made by B"),
            CreditSpace.rows("Lyrics from Spicy Lyrics\nuploaded by A, made by B"),
        )
        val both = "uploaded by spikerko, made by gc"
        val spans = CreditSpace.nameSpans(both)
        assertEquals(2, spans.size)
        assertArrayEquals(intArrayOf(both.indexOf("spikerko"), both.indexOf(",")), spans[0])
        assertArrayEquals(intArrayOf(both.indexOf("gc"), both.length), spans[1])
        assertEquals(0, CreditSpace.nameSpans("something else").size)
    }

    @Test
    fun creditSpaceLiftAndLyricHeightMatchTemplateGeometry() {
        assertEquals(128f, CreditSpace.lift(100f, 28f, 1287f, 1287f), 0f)
        assertEquals(139f, CreditSpace.lift(100f, 28f, 1241f, 1230f), 0f)
        val room = CreditSpace.maxBlockHeight(802f, 1092f, 28f, 120f)
        assertEquals(142f, room, 0f)
        assertEquals(120f, CreditSpace.lyricHeight(802f, 288f, 1092f, room, 28f, 120f), 0f)
        assertTrue(CreditSpace.fits(room, room))
        assertFalse(CreditSpace.fits(room + 1f, room))
    }
}
