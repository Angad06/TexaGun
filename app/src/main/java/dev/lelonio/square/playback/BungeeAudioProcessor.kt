package dev.lelonio.square.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/**
 * Speed and pitch for the players that are not the Spotify engine.
 *
 * Spotify's audio goes through the app's own sink, where a phase vocoder does
 * this work; a file on the phone goes through ExoPlayer, which has its own
 * stretcher built for speech. On music that one smears every attack and adds a
 * metallic edge, which is exactly what the same track sounds like on the two
 * paths at the same setting. This puts the same vocoder in ExoPlayer's chain,
 * so a song is altered the same way whatever it was read from.
 *
 * Sixteen-bit PCM only. Everything the decoders here hand over is that, and a
 * format this cannot take is passed through rather than refused: an untouched
 * song is a much better answer than silence.
 */
@OptIn(UnstableApi::class)
class BungeeAudioProcessor : BaseAudioProcessor() {

    private var stretcher: Stretcher? = null
    private var speed = 1f
    private var pitch = 1f

    /** Logged once rather than per packet, which would be several a second. */
    private var failureReported = false

    /**
     * Set from the sink's chain when the listener moves either slider.
     *
     * The stretcher takes them per packet, so nothing has to be rebuilt: what
     * is playing changes on the next few milliseconds of audio.
     */
    fun setSpeedAndPitch(speed: Float, pitch: Float) {
        this.speed = speed
        this.pitch = pitch
    }

    val isAltering: Boolean get() = speed != 1f || pitch != 1f

    /**
     * Pulse automix tempo map, keyed on this deck's own track position (source ms). Each packet
     * runs at its rate × the user's speed, so a mix never changes playbackParameters (every change
     * flushes the sink). Null = off.
     */
    @Volatile
    var schedule: moe.rukamori.archivetune.audiodsp.pulse.TempoMap? = null

    /** Beat-phase hold: a small speed trim (±4 %) on top of the map. */
    @Volatile
    var trim = 1f

    /** Track frame the next input packet starts at. */
    @Volatile
    var sourceFrame = 0L
        private set

    /** Frames in vs frames out since the sink's last checkpoint, for the chain's media clock. */
    val playout = PlayoutMap()

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        // 16-bit only. With float output off Media3 hands every chain 16-bit, so anything else
        // means a configuration this was never built for: pass it through untouched rather
        // than fail playback over an effect.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        sourceFrame = streamMetadata.positionOffsetUs * inputAudioFormat.sampleRate.coerceAtLeast(1) / 1_000_000L
        playout.reset()
        // Not run out first, so a jump: what was heard before it says nothing about what comes next.
        if (!stretched) {
            held = 0.0
            if (!ranOut) historyFrames = 0
        }
        ranOut = false
        onFlush()
    }

    /** The sink let everything through before the flush: a new speed, or the next song. */
    private var ranOut = false

    override fun onQueueEndOfStream() {
        ranOut = true
        val frames = held.toInt()
        if (stretched || frames == 0) return
        val out = replaceOutputBuffer(frames * frameBytes)
        copyHistory(frames, frames, out)
        out.flip()
        held = 0.0
        playout.add(frames.toLong(), frames.toLong(), 1f)
    }

    override fun onFlush() {
        // Kept, deliberately.
        //
        // The sink flushes its processors whenever the parameters change, and
        // throwing the vocoder away here meant the next packet arrived at a
        // stretcher with an empty window: it has to fill one before it can
        // resynthesise anything, and that silence is the hole heard when the
        // speed slider moves. What it carries over instead is a few tens of
        // milliseconds of the audio before the change, which after a seek is
        // the only cost — and one nobody can hear.
        //
        // The format is a different matter: a stretcher is built for a sample
        // rate and a channel count, and a track with either different needs a
        // new one. That is what [stretcher] checks.
    }

    override fun onReset() {
        stretcher?.release()
        stretcher = null
        stretched = false
        held = 0.0
        historyFrames = 0
        failureReported = false
        sourceFrame = 0L
        playout.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return

        val fb = frameBytes
        val inFrames = size / fb
        val map = schedule
        // The rate of what is about to be heard, which is what the stretcher holds, not what goes in.
        val rate = if (map == null) 1f
        else map.rateAt((sourceFrame - held) * 1000.0 / inputAudioFormat.sampleRate).toFloat()
        val speed = this.speed * rate * (if (map != null) trim else 1f)
        sourceFrame += inFrames
        if (map != null) playout.scheduled = true

        // Nothing to do at rest, and doing nothing is worth the check: this
        // runs on the audio thread for every packet of every track. A mix that
        // passes through 1.0 stays in the stretcher rather than hopping out and in.
        if (speed == 1f && pitch == 1f && !(map != null && stretched)) {
            // Back to speed one: the stretcher still holds what went in and was not
            // heard yet. Dropping it skipped that much of the song, the stumble at the
            // end of a tempo-matched mix; it is played from the history instead.
            stretcher?.release()
            stretcher = null
            stretched = false
            remember(inputBuffer, size)
            val had = minOf(held.toInt(), historyFrames - inFrames).coerceAtLeast(0)
            // With a mix ahead, fall behind the input a little per packet: the stretcher needs
            // that much of the song in hand before it can say anything, and asking the sink to
            // wait for all of it at once is a gap.
            val keep = if (map == null || historyFrames == 0 || inFrames > HISTORY_FRAMES / 2) 0
            else minOf(had + inFrames / 4, (inputAudioFormat.sampleRate * READ_AHEAD_S).toInt(), HISTORY_FRAMES / 2)
            held = keep.toDouble()
            val outFrames = had + inFrames - keep
            val out = replaceOutputBuffer(outFrames * fb)
            if (had == 0 && keep == 0) {
                out.put(inputBuffer)
            } else {
                copyHistory(had + inFrames, outFrames, out)
                inputBuffer.position(inputBuffer.limit())
            }
            out.flip()
            playout.add(outFrames.toLong(), outFrames.toLong(), 1f)
            return
        }

        val stretcher = stretcher(inFrames)
        val comingOn = !stretched
        val unheard = if (comingOn) held else 0.0
        if (comingOn && stretcher != null) prime(stretcher)
        remember(inputBuffer, size)
        val produced = stretcher?.process(inputBuffer, size, speed, pitch)
        if (produced == null) {
            if (!failureReported) {
                failureReported = true
                android.util.Log.w(TAG, "stretcher unavailable, playing untouched")
            }
            // Position is already past what was read on the failed attempt for
            // a partial read; take what is left rather than dropping the packet.
            val remaining = inputBuffer.remaining()
            if (remaining > 0) replaceOutputBuffer(remaining).put(inputBuffer).flip()
            playout.add(inFrames.toLong(), remaining.toLong() / fb, 1f)
            return
        }

        stretched = true
        held = stretcher.latencyFrames().toDouble()
        val made = produced.remaining() / fb
        // Its first output lies before what is due next: the window's silence, or, primed,
        // what was already played. Skipped, so the song goes straight on.
        if (comingOn) skip = held + made * speed - inFrames - unheard
        val drop = Math.round(skip / speed).toInt().coerceIn(0, made)
        skip -= drop * speed
        produced.position(drop * fb)
        val kept = made - drop
        playout.add(if (drop > 0) (kept * speed).toLong() else inFrames.toLong(), kept.toLong(), speed)
        if (kept > 0) replaceOutputBuffer(kept * fb).put(produced).flip()
    }

    /** Song frames taken in and not put out yet: the stretcher's window, or the read-ahead before a mix. */
    private var held = 0.0

    /** Song frames of its output still to drop after it came on. */
    private var skip = 0.0

    /**
     * Gives a stretcher coming on mid-song the audio just played, to fill its window with. At speed
     * one, so its phases are still the song's own where it takes over, and the join has no click.
     */
    private fun prime(stretcher: Stretcher) {
        var left = historyFrames
        while (left > 0) {
            val n = minOf(left, maxFrames)
            val past = ByteBuffer.allocate(n * frameBytes)
            copyHistory(left, n, past)
            past.flip()
            stretcher.process(past, past.remaining(), 1f, pitch)
            left -= n
        }
    }

    /** One stretcher per format, sized for the largest packet seen so far. */
    private fun stretcher(frames: Int): Stretcher? {
        val rate = inputAudioFormat.sampleRate
        val channels = inputAudioFormat.channelCount
        val existing = stretcher
        if (existing != null && frames <= maxFrames && rate == builtForRate &&
            channels == builtForChannels
        ) {
            return existing
        }

        existing?.release()
        stretched = false
        maxFrames = maxOf(frames, maxFrames, MIN_PACKET_FRAMES)
        builtForRate = rate
        builtForChannels = channels
        return Stretcher.create(rate, channels, maxFrames).also { stretcher = it }
    }

    /** The last input that went into the stretcher, interleaved, as a ring. */
    private val history = ByteArray(HISTORY_FRAMES * MAX_CHANNELS * BYTES_PER_SAMPLE)
    private var historyEnd = 0
    private var historyFrames = 0
    private var stretched = false
    private val frameBytes get() = inputAudioFormat.channelCount * BYTES_PER_SAMPLE

    private fun remember(source: ByteBuffer, size: Int) {
        val fb = frameBytes
        if (fb * HISTORY_FRAMES > history.size) return
        val cap = fb * HISTORY_FRAMES
        val view = source.duplicate()
        var left = size
        // Only the newest [cap] bytes matter.
        if (left > cap) { view.position(view.position() + left - cap); left = cap }
        while (left > 0) {
            val n = minOf(left, cap - historyEnd)
            view.get(history, historyEnd, n)
            historyEnd = (historyEnd + n) % cap
            left -= n
        }
        historyFrames = minOf(HISTORY_FRAMES, historyFrames + size / fb)
    }

    /** [frames] of the history, starting [back] frames before its end. */
    private fun copyHistory(back: Int, frames: Int, out: ByteBuffer) {
        val cap = frameBytes * HISTORY_FRAMES
        var start = (historyEnd - back * frameBytes + cap) % cap
        var left = frames * frameBytes
        while (left > 0) {
            val n = minOf(left, cap - start)
            out.put(history, start, n)
            start = (start + n) % cap
            left -= n
        }
    }

    /** For the chain's media clock. */
    val outputSampleRate: Int get() = if (isActive) inputAudioFormat.sampleRate else 0

    private var maxFrames = 0
    private var builtForRate = 0
    private var builtForChannels = 0

    private companion object {
        const val TAG = "SquareStretch"
        const val BYTES_PER_SAMPLE = 2

        /** A decoder's packet, with room to spare, so the first one fits. */
        const val MIN_PACKET_FRAMES = 8192

        /** Far more than Bungee's window holds back, at any rate this plays. */
        const val HISTORY_FRAMES = 32768

        /** Under what Bungee holds back at any sample rate (0.15 s at 32 kHz, 0.22 s at 44.1 kHz). */
        const val READ_AHEAD_S = 0.15
        const val MAX_CHANNELS = 8
    }
}

/**
 * Output frames → input (media) frames, piecewise linear, one point per rate change. Lets the
 * chain report the media clock while a tempo map varies the rate inside a single checkpoint.
 */
class PlayoutMap {
    private val outAt = ArrayList<Long>()
    private val inAt = ArrayList<Long>()
    private var outTotal = 0L
    private var inTotal = 0L
    private var lastRate = Float.NaN

    /** Set once a tempo map ran since the last reset; until then the plain speed math holds. */
    @Volatile
    var scheduled = false

    @Synchronized
    fun reset() {
        outAt.clear(); inAt.clear()
        outTotal = 0L; inTotal = 0L
        lastRate = Float.NaN
        scheduled = false
    }

    @Synchronized
    fun add(inFrames: Long, outFrames: Long, rate: Float) {
        if (rate != lastRate) {
            outAt += outTotal; inAt += inTotal
            lastRate = rate
        }
        outTotal += outFrames
        inTotal += inFrames
    }

    /** Media frames behind [outFrames] of playout, or null when no tempo map ran. */
    @Synchronized
    fun mediaFrames(outFrames: Long): Long? {
        if (!scheduled || outAt.isEmpty()) return null
        var i = outAt.size - 1
        while (i > 0 && outAt[i] > outFrames) i--
        val o0 = outAt[i]
        val i0 = inAt[i]
        val o1 = if (i + 1 < outAt.size) outAt[i + 1] else outTotal
        val i1 = if (i + 1 < inAt.size) inAt[i + 1] else inTotal
        val ratio = if (o1 > o0) (i1 - i0).toDouble() / (o1 - o0) else lastRate.toDouble().takeIf { !it.isNaN() } ?: 1.0
        return i0 + ((outFrames - o0) * ratio).toLong()
    }
}

/**
 * The sink's chain, with the vocoder in it instead of the platform's stretcher.
 *
 * ExoPlayer asks the chain to apply speed and pitch, and asks it afterwards how
 * long the audio it has played was in media time. Both answers have to come
 * from whoever is doing the stretching, or the position on screen runs at a
 * different rate from the sound.
 */
/**
 * The same vocal removal, for the players that are not the Spotify engine.
 *
 * In the chain before the stretcher, because vocal separation reads what the
 * two channels have in common and a resynthesised pair no longer has the same
 * phase relationship. Applies [EightD] afterwards.
 */
@OptIn(UnstableApi::class)
class VocalAudioProcessor : BaseAudioProcessor() {

    private val eightD = EightD()
    private var stems: dev.lelonio.square.playback.stems.StemSeparator? = null
    private var pcm = ShortArray(0)

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        // 16-bit only. With float output off Media3 hands every chain 16-bit, so anything else
        // means a configuration this was never built for: pass it through untouched rather
        // than fail playback over an effect.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val channels = inputAudioFormat.channelCount
        val amount = AudioEffects.vocalAmount()
        val separator = separatorFor(amount, channels)
        if (separator == null) {
            val out = replaceOutputBuffer(size)
            val start = out.position()
            out.put(inputBuffer)
            finish(out, start, size)
            return
        }
        val frames = size / 4
        if (pcm.size < frames * 4) pcm = ShortArray(frames * 4)
        inputBuffer.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm, 0, frames * 2)
        inputBuffer.position(inputBuffer.position() + frames * 4)
        separator.push(pcm, frames)
        // Held at its latency: a little more out than in while it is over, and
        // everything left as it came in once the effect is off.
        val over = separator.latencyFrames() - separator.targetLatencyFrames
        val atMost = if (amount == 0f) frames * 2 else frames + over.coerceIn(0L, frames.toLong()).toInt()
        val got = if (amount == 0f) separator.drainDry(pcm, atMost) else separator.pull(pcm, atMost, amount)
        if (got <= 0) return
        val out = replaceOutputBuffer(got * 4)
        val start = out.position()
        out.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, 0, got * 2)
        finish(out, start, got * 4)
    }

    /** After the vocals, which read the two channels as recorded: the 8D. */
    private fun finish(out: ByteBuffer, start: Int, size: Int) {
        out.position(start)
        eightD.apply(out, size, inputAudioFormat.channelCount, inputAudioFormat.sampleRate, AudioEffects.eightD.value)
        out.position(start)
        out.limit(start + size)
    }

    /**
     * The separator while the karaoke or the a cappella is on and the model
     * is here; also while it still holds music after they are turned off.
     */
    private fun separatorFor(amount: Float, channels: Int): dev.lelonio.square.playback.stems.StemSeparator? {
        val held = stems
        if (amount == 0f || channels != 2) {
            if (held != null && held.latencyFrames() > 0 && channels == 2) return held
            held?.close()
            stems = null
            return null
        }
        if (held != null && held.model === dev.lelonio.square.playback.stems.Stems.current()) return held
        held?.close()
        stems = null
        dev.lelonio.square.playback.stems.Stems.want()
        return dev.lelonio.square.playback.stems.Stems.separator()?.also { stems = it }
    }

    override fun onQueueEndOfStream() {
        // What the separator still holds, as it came in: the last seconds are
        // not worth waiting on the model for.
        val separator = stems ?: return
        val left = separator.latencyFrames().toInt()
        if (left <= 0) return
        if (pcm.size < left * 2) pcm = ShortArray(left * 2)
        val got = separator.drainDry(pcm, left)
        if (got <= 0) return
        val out = replaceOutputBuffer(got * 4)
        val start = out.position()
        out.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, 0, got * 2)
        finish(out, start, got * 4)
    }

    override fun onFlush() {
        stems?.reset()
    }

    override fun onReset() {
        stems?.close()
        stems = null
    }
}

/**
 * The equaliser, for the players that are not the Spotify engine.
 *
 * After the stretcher, so the bands sit where they were set whatever the speed
 * and pitch: before it, a pitch shift would carry the bass boost up with the
 * bass. See [Equalizer].
 */
/**
 * Software bass-shelf + output gain + soft-limiter filter matching [AudioOutput].
 * Runs inside [EqualizerAudioProcessor] so Bass Boost and Volume Boost work
 * identically on YouTube Music, local files, Spotify Web Playback, and Yuma
 * Dual Deck regardless of hardware effect support.
 */
private class SoftwareBoostFilter {
    private var lastStrength = -1
    private var lastSampleRate = -1
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val x1 = DoubleArray(8)
    private val x2 = DoubleArray(8)
    private val y1 = DoubleArray(8)
    private val y2 = DoubleArray(8)

    private fun updateCoefficients(strength: Int, sampleRate: Int) {
        if (strength == lastStrength && sampleRate == lastSampleRate) return
        lastStrength = strength
        lastSampleRate = sampleRate
        if (strength <= 0 || sampleRate <= 0) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            reset()
            return
        }
        val gainDb = (strength / 1000.0) * 12.0
        val a = Math.pow(10.0, gainDb / 40.0)
        val w0 = 2.0 * Math.PI * 95.0 / sampleRate.toDouble()
        val cosW0 = Math.cos(w0)
        val sinW0 = Math.sin(w0)
        val slope = 0.85
        val alpha = sinW0 / 2.0 * Math.sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * Math.sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
        b2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
        a2 = ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
    }

    fun apply(data: ByteBuffer, sizeInBytes: Int, channels: Int, sampleRate: Int) {
        val bass = AudioEffects.bassBoost.value.coerceIn(0, 1000)
        val gainMb = AudioEffects.outputGainMb.value.coerceIn(-1500, 1500)
        if (bass == 0 && gainMb == 0) return

        val ch = channels.coerceIn(1, x1.size)
        updateCoefficients(bass, sampleRate)
        val linearGain = if (gainMb == 0) 1.0 else Math.pow(10.0, (gainMb / 100.0) / 20.0)
        val buf = data.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val start = buf.position()
        val samples = sizeInBytes / 2
        var i = 0
        while (i < samples) {
            val c = i % ch
            val offset = start + i * 2
            var x = buf.getShort(offset) / 32768.0
            if (bass > 0) {
                val y = b0 * x + b1 * x1[c] + b2 * x2[c] - a1 * y1[c] - a2 * y2[c]
                x2[c] = x1[c]
                x1[c] = x
                y2[c] = y1[c]
                y1[c] = y
                x = y
            }
            if (gainMb != 0) {
                x *= linearGain
            }
            val out = when {
                x > 0.85 -> 0.85 + 0.15 * Math.tanh((x - 0.85) / 0.15)
                x < -0.85 -> -0.85 + 0.15 * Math.tanh((x + 0.85) / 0.15)
                else -> x
            }
            buf.putShort(offset, (out * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort())
            i++
        }
    }

    fun reset() {
        x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0)
    }
}

@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    private val filter = EqualizerFilter()
    private val boost = SoftwareBoostFilter()

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        // 16-bit only. With float output off Media3 hands every chain 16-bit, so anything else
        // means a configuration this was never built for: pass it through untouched rather
        // than fail playback over an effect.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val start = out.position()
        out.put(inputBuffer)
        out.position(start)
        filter.apply(out, size, inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
        out.position(start)
        boost.apply(out, size, inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
        out.position(start)
        out.limit(start + size)
    }

    override fun onFlush() {
        boost.reset()
    }

    override fun onReset() {
        boost.reset()
    }
}

@OptIn(UnstableApi::class)
class BungeeProcessorChain(
    private val bungee: BungeeAudioProcessor = BungeeAudioProcessor(),
    /** Run after the vocoder, at speed one: YouTube Music's resampling to its mixer. */
    private val after: Array<AudioProcessor> = emptyArray(),
    /** Run first, on the song's own frames: the automix loop. */
    private val before: Array<AudioProcessor> = emptyArray(),
) : DefaultAudioSink.AudioProcessorChain {

    private var parameters = PlaybackParameters.DEFAULT

    private val vocals = VocalAudioProcessor()

    private val equalizer = EqualizerAudioProcessor()

    override fun getAudioProcessors(): Array<AudioProcessor> = arrayOf(*before, vocals, bungee, equalizer, *after)

    override fun applyPlaybackParameters(
        playbackParameters: PlaybackParameters,
    ): PlaybackParameters {
        parameters = playbackParameters
        bungee.playout.reset()
        bungee.setSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    /** How much media a stretch of playing covers, which is the speed itself. */
    override fun getMediaDuration(playoutDuration: Long): Long {
        // Under a tempo map the rate varied inside this checkpoint: read it off the frame counts.
        // ponytail: assumes the stretcher keeps the sample rate (it does; pitch is separate).
        val rate = bungee.outputSampleRate
        if (rate > 0) bungee.playout.mediaFrames(playoutDuration * rate / 1_000_000L)?.let { return it * 1_000_000L / rate }
        return Util.getMediaDurationForPlayoutDuration(playoutDuration, parameters.speed)
    }

    /** Nothing is dropped here; silence is skipped by nobody in this chain. */
    override fun getSkippedOutputFrameCount(): Long = 0
}
