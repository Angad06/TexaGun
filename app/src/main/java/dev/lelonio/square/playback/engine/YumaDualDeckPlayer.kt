package dev.lelonio.square.playback.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dev.lelonio.square.backend.PlaybackHost
import dev.lelonio.square.data.LocalLibrary
import dev.lelonio.square.playback.AudioEffects
import dev.lelonio.square.playback.AutomixStateHolder
import dev.lelonio.square.playback.BungeeAudioProcessor
import dev.lelonio.square.playback.BungeeProcessorChain
import dev.lelonio.square.playback.ExoShuffleController
import dev.lelonio.square.playback.KeepsShuffle
import dev.lelonio.square.playback.ShuffleOrders
import dev.lelonio.square.playback.ShuffleOrders.queueInsertAt
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.audiodsp.AutomixPlan
import moe.rukamori.archivetune.audiodsp.DjFilterAudioProcessor
import moe.rukamori.archivetune.audiodsp.DualForwardingPlayer
import moe.rukamori.archivetune.audiodsp.MixFeatures
import moe.rukamori.archivetune.audiodsp.MixStyle
import moe.rukamori.archivetune.audiodsp.pulse.MixAutomation
import moe.rukamori.archivetune.audiodsp.pulse.PulseFeatures
import moe.rukamori.archivetune.audiodsp.pulse.PulsePlan
import moe.rukamori.archivetune.audiodsp.pulse.PulsePlanner
import moe.rukamori.archivetune.audiodsp.pulse.StemMix
import moe.rukamori.archivetune.playback.smart.ReportStore
import moe.rukamori.archivetune.audiodsp.PairPlanner
import moe.rukamori.archivetune.audiodsp.TrackAnalysisResult
import moe.rukamori.archivetune.audiodsp.TransitionPlanner
import moe.rukamori.archivetune.audiodsp.TransitionRules
import moe.rukamori.archivetune.audiodsp.TransitionTier
import moe.rukamori.archivetune.audiodsp.requiredStartBufferMs
import moe.rukamori.archivetune.playback.engine.ExoDeck
import moe.rukamori.archivetune.playback.smart.TrackAnalyzer
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(UnstableApi::class)
class YumaDualDeckPlayer private constructor(
    val host: PlaybackHost,
    val playerA: ExoPlayer,
    val playerB: ExoPlayer,
    val filterA: DjFilterAudioProcessor,
    val filterB: DjFilterAudioProcessor,
    val bungeeA: BungeeAudioProcessor,
    val bungeeB: BungeeAudioProcessor,
    val forwardingPlayer: DualForwardingPlayer,
) : Player by forwardingPlayer, KeepsShuffle {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val hardwareEffectsManager = HardwareAudioEffectsManager(host.context, scope)

    private var deckA = ExoDeck(playerA, filterA)
    private var deckB = ExoDeck(playerB, filterB)

    private var activeDeck: ExoDeck = deckA
    private var standbyDeck: ExoDeck = deckB

    private var crossfadeJob: Job? = null
    private var isCrossfading = false
    // The user's play/pause intent during a fade. Not outgoing.playWhenReady: ExoPlayer clears
    // that itself when pauseAtEndOfMediaItems parks the outgoing deck, which read as a user
    // pause and froze the incoming deck for good.
    private var crossfadePlayRequested = false
    // Only the active deck may own audio focus. With both handling it, the incoming deck's focus
    // request at fade start made Android take focus from the outgoing deck, and ExoPlayer paused
    // it: the "song 1 cuts out, song 2 fades in" bug, and the freeze when the ramp read that pause.
    private var focusHandled = true
    private var userVolume = 1f
    private var schedulerJob: Job? = null

    private var preparedStandbyIndex: Int = C.INDEX_UNSET
    private var preparedStandbyMediaId: String? = null
    private var preparedCueMs: Long = 0L
    private var preparedOpening: StemMix? = null
    private var isStandbyPrimed: Boolean = false

    private var lastTriggeredIndex: Int = C.INDEX_UNSET
    private var lastTriggeredMediaId: String? = null
    private var lastSeekTimestamp: Long = 0L

    private val shuffleController = ExoShuffleController()
    private val externalListeners = CopyOnWriteArraySet<Player.Listener>()

    override fun addListener(listener: Player.Listener) {
        externalListeners += listener
        forwardingPlayer.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        externalListeners -= listener
        forwardingPlayer.removeListener(listener)
    }

    // The listener's own speed/pitch. A beat-matched handoff leaves the new song at the old one's
    // tempo and eases it back here, so the decks' live parameters are not always this.
    private var userParams = PlaybackParameters(AudioEffects.speed.value, AudioEffects.pitch.value)

    private class PairCache(
        val out: TrackAnalysisResult, val inc: TrackAnalysisResult,
        val durationMs: Long, val fadeMs: Long, val bassSwap: Boolean, val plan: AutomixPlan?,
    )
    private var pairCache: PairCache? = null

    /** The two songs' own meeting point, or null to fall back to the one-sided planner. */
    private fun pairPlan(
        out: TrackAnalysisResult, inc: TrackAnalysisResult, durationMs: Long, fadeMs: Long,
    ): AutomixPlan? {
        val bass = AudioEffects.automixBassSwap.value
        pairCache?.let {
            if (it.out === out && it.inc === inc && it.durationMs == durationMs && it.fadeMs == fadeMs &&
                it.bassSwap == bass
            ) return it.plan
        }
        val plan = runCatching {
            val o = MixFeatures.parse(out.rawJson, out.tailRawJson, out.tailOffset, out.modelJson) ?: return@runCatching null
            val i = MixFeatures.parse(inc.rawJson, modelJson = inc.modelJson) ?: return@runCatching null
            PairPlanner.plan(o, i, durationMs, fadeMs, bass)
        }.getOrNull()
        pairCache = PairCache(out, inc, durationMs, fadeMs, bass, plan)
        return plan
    }

    private fun qualityLabel(f: androidx.media3.common.Format): String? {
        val mime = f.sampleMimeType ?: return null
        val rateKhz = f.sampleRate.takeIf { it > 0 }?.let {
            val k = it / 1000.0
            if (k % 1.0 == 0.0) k.toInt().toString() else "%.1f".format(java.util.Locale.US, k)
        }
        val bits = when (f.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
            else -> null
        }
        val lossless = mime == androidx.media3.common.MimeTypes.AUDIO_FLAC ||
            mime == androidx.media3.common.MimeTypes.AUDIO_ALAC ||
            mime == androidx.media3.common.MimeTypes.AUDIO_RAW ||
            mime == androidx.media3.common.MimeTypes.AUDIO_WAV
        if (lossless) {
            // Apple's split: above 48 kHz is Hi-Res Lossless.
            val name = if (f.sampleRate > 48_000) "Hi-Res Lossless" else "Lossless"
            val detail = listOfNotNull(bits?.toString(), rateKhz).joinToString("/")
            return if (detail.isEmpty()) name else "$name · $detail"
        }
        val codec = when (mime) {
            androidx.media3.common.MimeTypes.AUDIO_AAC -> "AAC"
            androidx.media3.common.MimeTypes.AUDIO_MPEG -> "MP3"
            androidx.media3.common.MimeTypes.AUDIO_OPUS -> "Opus"
            androidx.media3.common.MimeTypes.AUDIO_VORBIS -> "Vorbis"
            else -> mime.substringAfter('/').uppercase()
        }
        val kbps = f.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" }
        return listOfNotNull(codec, kbps).joinToString(" · ")
    }

    companion object {
        private const val READY_TIMEOUT_MS = 5_000L
        private const val FRAME_MS = 32L
        // -16 LUFS: the common streaming reference; tracks louder than this are pulled down to it.
        private const val TARGET_LUFS = -16.0
        private const val MIN_NORM_GAIN = 0.25f // never more than -12 dB

        // Beat-phase hold during a matched overlap: every half second, trim the incoming speed so
        // the drift is gone in about two seconds, never by more than 4% (inaudible on Bungee).
        private const val NUDGE_EVERY_MS = 500L
        private const val NUDGE_HORIZON_MS = 2000.0
        private const val MAX_NUDGE = 0.04f
        private const val PHASE_TOLERANCE_MS = 12.0
        // Further off than this is a stall or a bad grid, not drift: leave it a plain crossfade.
        private const val PHASE_GIVE_UP_MS = 400.0
        // ponytail: calibration knob. Bungee's window delays a stretched deck against one at
        // rest; if matched kicks flam on a device, set this to that delay.
        private const val STRETCH_LATENCY_MS = 0.0

        // The matched tempo returns to the listener's own over the last 35% of the mix, where the
        // old song is already below -6 dB, so it is home by the handoff. Knob: lower starts sooner.
        private const val TEMPO_RETURN_FROM = 0.65f
        private const val TEMPO_STEP = 0.004f

        // Pulse engine.
        private const val PULSE_PREPARE_MS = 8000L
        private const val START_LEAD_MS = 300.0
        private const val TAIL_MAX_MS = 40_000L
        private const val TAIL_END_GUARD_MS = 80L
        private const val DEFAULT_TRACK_SEC = 240.0
        private const val ANALYSIS_VERSION = 5
        private const val PULSE_VERSION = 2

        operator fun invoke(host: PlaybackHost): YumaDualDeckPlayer {
            val filterA = DjFilterAudioProcessor()
            val filterB = DjFilterAudioProcessor()
            val bungeeA = BungeeAudioProcessor()
            val bungeeB = BungeeAudioProcessor()
            val playerA = buildDeckPlayer(host, filterA, bungeeA, handleAudioFocus = true)
            val playerB = buildDeckPlayer(host, filterB, bungeeB, handleAudioFocus = false)
            // One audio session for both decks: the session effects (bass boost, virtualizer,
            // loudness, the system EQ) are attached once and cover whichever deck is audible.
            // Attaching them to the incoming deck's own session at handoff made Android rebuild
            // its live AudioTrack, dropping what it had buffered: the next song jumped ahead.
            playerB.audioSessionId = playerA.audioSessionId
            val forwarding = DualForwardingPlayer(playerA)
            return YumaDualDeckPlayer(
                host = host,
                playerA = playerA,
                playerB = playerB,
                filterA = filterA,
                filterB = filterB,
                bungeeA = bungeeA,
                bungeeB = bungeeB,
                forwardingPlayer = forwarding,
            )
        }

        private fun buildDeckPlayer(
            host: PlaybackHost,
            djFilter: DjFilterAudioProcessor,
            bungee: BungeeAudioProcessor,
            handleAudioFocus: Boolean,
        ): ExoPlayer {
            val renderers = object : DefaultRenderersFactory(host.context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean,
                ) = DefaultAudioSink.Builder(context)
                    // Float output makes DefaultAudioSink skip the whole AudioProcessorChain: no Bungee
                    // (speed/pitch sprang back to 1.0) and no DjFilter (automix lost its filter sweep).
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessorChain(BungeeProcessorChain(bungee, arrayOf(djFilter)))
                    .build()
            }

            val mediaSourceFactory = DefaultMediaSourceFactory(
                ResolvingDataSource.Factory(
                    DefaultDataSource.Factory(host.context),
                    ResolvingDataSource.Resolver { spec ->
                        val uri = spec.uri.toString()
                        if (LocalLibrary.isLocal(uri)) {
                            spec.buildUpon().setUri(LocalLibrary.contentUri(uri)).build()
                        } else if (uri.startsWith("subsonic:track:")) {
                            val app = host.context.applicationContext as? dev.lelonio.square.SquareApplication
                            val offlineUri = app?.offlineTrackStore?.getLocalUri(uri)
                            if (offlineUri != null) {
                                spec.buildUpon().setUri(offlineUri).build()
                            } else {
                                val songId = uri.removePrefix("subsonic:track:")
                                val streamUrl = app?.subsonicClient?.buildStreamUrl(songId).orEmpty()
                                if (streamUrl.isNotBlank()) {
                                    spec.buildUpon().setUri(android.net.Uri.parse(streamUrl)).build()
                                } else {
                                    spec
                                }
                            }
                        } else {
                            spec
                        }
                    },
                ),
            )

            return ExoPlayer.Builder(host.context, renderers)
                .setMediaSourceFactory(mediaSourceFactory)
                .setHandleAudioBecomingNoisy(true)
                .setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    handleAudioFocus,
                )
                .setLooper(host.looper)
                .build()
        }
    }

    init {
        TrackAnalyzer.init(host.context)
        hardwareEffectsManager.attachSession(playerA.audioSessionId)

        forwardPlayerEvents(playerA)
        forwardPlayerEvents(playerB)

        // Offload hands decoding to the DSP chip, which bypasses every AudioProcessor (DJ filter,
        // Bungee speed/pitch) and cannot overlap two decks. Toggling it mid-playback re-selects
        // tracks and rebuilds the AudioTrack: that rebuild was the cut on the outgoing song at
        // crossfade start and the blip at handoff. So it is decided from settings only, never per fade.
        merge(
            AudioEffects.audioOffload,
            AudioEffects.smartAutomix,
            AudioEffects.crossfadeSeconds,
            AudioEffects.speed,
            AudioEffects.pitch,
            AudioEffects.reverb,
            AudioEffects.karaoke,
            AudioEffects.acapella,
            AudioEffects.eightD,
            dev.lelonio.square.playback.Equalizer.curves,
            dev.lelonio.square.playback.AudioRoute.current,
        ).onEach {
            // Karaoke, acapella, 8D, and the app's EQ are AudioProcessors too: offloaded, they were silently skipped.
            val needsDsp = AudioEffects.smartAutomix.value || AudioEffects.crossfadeSeconds.value > 0 ||
                AudioEffects.speed.value != 1f || AudioEffects.pitch.value != 1f || AudioEffects.reverb.value > 0f ||
                AudioEffects.karaoke.value > 0f || AudioEffects.acapella.value > 0f || AudioEffects.eightD.value > 0f ||
                dev.lelonio.square.playback.Equalizer.tuning != null
            val enabled = AudioEffects.audioOffload.value && !needsDsp
            applyOffload(playerA, enabled)
            applyOffload(playerB, enabled)
        }.launchIn(scope)

        // When new track analysis is available, wake up scheduler immediately
        TrackAnalyzer.analysisEvents.onEach { (trackId, analysis) ->
            val activeItem = activeDeck.player.currentMediaItem
            if (activeItem?.mediaId == trackId) {
                updateAutomixStateForCurrentTrack(analysis)
            }
        }.launchIn(scope)

        startScheduler()
    }

    private fun applyOffload(player: ExoPlayer, enabled: Boolean) {
        runCatching {
            val offloadMode = if (enabled) {
                TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
            } else {
                TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            }
            val prefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(offloadMode)
                .setIsGaplessSupportRequired(true)
                .build()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setAudioOffloadPreferences(prefs)
                .build()
        }
    }

    private fun forwardPlayerEvents(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                if (player === activeDeck.player && !isCrossfading) {
                    AudioEffects.rememberSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (player === activeDeck.player && !isCrossfading) {
                    lastTriggeredIndex = C.INDEX_UNSET
                    lastTriggeredMediaId = null
                    releaseStandby()
                    applyRestingVolume()
                    triggerAnalysisForCurrentAndNext()
                }
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (player === activeDeck.player) publishQuality()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player === activeDeck.player && playbackState == Player.STATE_READY) {
                    triggerAnalysisForCurrentAndNext()
                }
            }
        })
    }

    private fun triggerAnalysisForCurrentAndNext() {
        val active = activeDeck.player
        val currentItem = active.currentMediaItem
        val nextIndex = nextIndexOf(active)
        val nextItem = if (nextIndex != C.INDEX_UNSET) runCatching { active.getMediaItemAt(nextIndex) }.getOrNull() else null

        kickOffAnalysis(currentItem)
        kickOffAnalysis(nextItem)

        currentItem?.mediaId?.let { id ->
            val cached = TrackAnalyzer.getCached(id)
            updateAutomixStateForCurrentTrack(cached)
        }
    }

    // Media3's own next index honours shuffle order and REPEAT_ALL; currentIndex + 1 mixed into
    // the wrong song whenever shuffle was on. REPEAT_ONE is mapped to OFF for navigation, so guard it.
    private fun nextIndexOf(player: Player): Int =
        if (player.repeatMode == Player.REPEAT_MODE_ONE) C.INDEX_UNSET else player.nextMediaItemIndex

    private fun kickOffAnalysis(mediaItem: MediaItem?) {
        if (mediaItem == null) return
        val mediaId = mediaItem.mediaId.ifBlank { mediaItem.localConfiguration?.uri?.toString().orEmpty() }
        if (mediaId.isBlank()) return
        val upgrade = TrackAnalyzer.needsModelUpgrade(mediaId)
        if ((TrackAnalyzer.hasCached(mediaId) && !upgrade) || TrackAnalyzer.shouldThrottleKickOff(mediaId)) return

        scope.launch(Dispatchers.IO) {
            val cached = TrackAnalyzer.getOrFetchCached(mediaId)
            if (cached != null && !TrackAnalyzer.needsModelUpgrade(mediaId)) {
                applyAnalysisIfCurrent(mediaId, cached)
                return@launch
            }

            val app = host.context.applicationContext as? dev.lelonio.square.SquareApplication
            val isSubsonic = mediaId.startsWith("subsonic:track:")
            val offlineUri = if (isSubsonic) app?.offlineTrackStore?.getLocalUri(mediaId) else null
            if (isSubsonic && offlineUri == null) {
                // Streamed: decode the head and tail over HTTP so the outro (fade to silence) is
                // found, instead of mixing blind at duration - fade into a quiet tail.
                val durationSec = mediaItem.mediaMetadata.durationMs?.takeIf { it > 0 }?.div(1000.0)
                    ?: return@launch
                val url = app?.subsonicClient?.buildStreamUrl(mediaId.removePrefix("subsonic:track:"))
                    ?.takeIf { it.isNotBlank() } ?: return@launch
                val result = TrackAnalyzer.analyzeUrl(mediaId, url, durationSec)
                if (result != null) applyAnalysisIfCurrent(mediaId, result)
                return@launch
            }
            val uri = if (offlineUri != null) {
                offlineUri
            } else {
                // A phone file's item URI is its `local:track:` id, which no
                // resolver opens: the analysis failed for every one of them.
                (if (LocalLibrary.isLocal(mediaId)) LocalLibrary.contentUri(mediaId) else null)
                    ?: mediaItem.localConfiguration?.uri
                    ?: runCatching { android.net.Uri.parse(mediaId) }.getOrNull()
                    ?: return@launch
            }

            val durationSec = mediaItem.mediaMetadata.durationMs?.takeIf { it > 0 }?.toDouble()?.div(1000.0)

            val result = TrackAnalyzer.analyze(
                trackId = mediaId,
                context = host.context,
                uri = uri,
                durationSeconds = durationSec,
            )
            if (result != null) applyAnalysisIfCurrent(mediaId, result)
        }
    }

    /** The badge under the seek bar: the active deck's real audio format, Apple Music style. */
    private fun publishQuality() {
        val format = activeDeck.player.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
        val label = format?.let(::qualityLabel)
        AutomixStateHolder.update { it.copy(quality = label) }
    }

    // ExoPlayer is single-threaded: analysis finishes on IO, the deck is read back on Main.
    private suspend fun applyAnalysisIfCurrent(mediaId: String, analysis: TrackAnalysisResult) =
        withContext(Dispatchers.Main) {
            if (mediaId == activeDeck.player.currentMediaItem?.mediaId) {
                updateAutomixStateForCurrentTrack(analysis)
            }
        }

    private fun updateAutomixStateForCurrentTrack(analysis: TrackAnalysisResult? = null) {
        val active = activeDeck.player
        val currentItem = active.currentMediaItem ?: return
        val currentTrackId = currentItem.mediaId
        val outgoingAnalysis = analysis ?: TrackAnalyzer.getCached(currentTrackId)
        val duration = active.duration.coerceAtLeast(0L)
        val crossfadeSec = AudioEffects.crossfadeSeconds.value
        val automixEnabled = AudioEffects.smartAutomix.value

        val defaultFadeMs = (crossfadeSec * 1000L).coerceAtLeast(3000L)
        val plan = if (automixEnabled && outgoingAnalysis != null) {
            TransitionPlanner.planSmartTransition(
                outgoingAnalysis = outgoingAnalysis,
                incomingAnalysis = null,
                currentDurationMs = duration,
                preferredDurationMs = defaultFadeMs,
                currentPositionMs = active.currentPosition,
            )
        } else null

        val triggerAtMs = plan?.triggerAtMs
            ?: outgoingAnalysis?.mixOutTime?.takeIf { it > 0.0 }?.let { (it * 1000.0).roundToLong() }
            ?: (if (duration > defaultFadeMs) duration - defaultFadeMs else null)

        AutomixStateHolder.update {
            it.copy(
                isEnabled = automixEnabled || crossfadeSec > 0,
                currentTrackAnalysis = outgoingAnalysis,
                triggerAtMs = triggerAtMs,
                durationMs = plan?.durationMs ?: defaultFadeMs,
                tier = plan?.tier ?: TransitionTier.PLAIN_CROSSFADE,
                isBassSwapped = plan?.enableBassSwap ?: AudioEffects.automixBassSwap.value,
            )
        }
    }

    /**
     * [opening] is the mix the song comes in with. A paused deck fills its sink all the same, half
     * a second of it, through the filter: set only as the mix starts, that much was heard at full.
     */
    private fun prepareStandby(targetIndex: Int, cueInMs: Long, opening: StemMix? = null) {
        val active = activeDeck.player
        val count = active.mediaItemCount
        if (targetIndex !in 0 until count) return
        val targetItem = runCatching { active.getMediaItemAt(targetIndex) }.getOrNull() ?: return
        if (preparedStandbyIndex == targetIndex && preparedStandbyMediaId == targetItem.mediaId) {
            if (cueInMs == preparedCueMs && opening == preparedOpening) return
            // Seeked past the mix, or analysed since: the same song, from another point. A seek to
            // where it already is does nothing, so for another opening alone it is set up afresh.
            if (cueInMs != preparedCueMs) {
                standbyDeck.djFilter.applyStems(opening)
                standbyDeck.player.seekTo(targetIndex, cueInMs)
                preparedCueMs = cueInMs
                preparedOpening = opening
                return
            }
        }

        val queueItems = mutableListOf<MediaItem>()
        for (i in 0 until count) {
            runCatching { active.getMediaItemAt(i) }.getOrNull()?.let { queueItems.add(it) }
        }
        if (queueItems.isEmpty()) return

        val standby = standbyDeck.player
        standby.playWhenReady = false
        standby.volume = 0f
        // The standby becomes the active deck after handoff, so it must carry the user's repeat mode.
        // Shuffle is stored physically in the timeline order itself.
        standby.repeatMode = active.repeatMode
        standby.shuffleModeEnabled = false
        standbyDeck.djFilter.applyStems(opening)
        standby.setMediaItems(queueItems, targetIndex, cueInMs)
        standby.pauseAtEndOfMediaItems = true
        standby.playbackParameters = userParams
        standby.prepare()

        preparedStandbyIndex = targetIndex
        preparedStandbyMediaId = targetItem.mediaId
        preparedCueMs = cueInMs
        preparedOpening = opening
        isStandbyPrimed = false
    }

    private fun primeStandby(cueInMs: Long) {
        isStandbyPrimed = true
    }

    /** Takes back a tempo map handed over for a mix that is not going to happen. */
    private fun disarmTempo() {
        if (isCrossfading || pulseTail) return
        for (b in listOf(bungeeA, bungeeB)) { b.schedule = null; b.trim = 1f }
    }

    private fun releaseStandby() {
        endPulseTail()
        disarmTempo()
        preparedStandbyIndex = C.INDEX_UNSET
        preparedStandbyMediaId = null
        isStandbyPrimed = false
        val standby = standbyDeck.player
        standby.playWhenReady = false
        standby.volume = 0f
        standby.stop()
        standby.clearMediaItems()
        standbyDeck.clearAutomation()
    }

    private fun startScheduler() {
        schedulerJob?.cancel()
        schedulerJob = scope.launch {
            while (isActive) {
                delay(100)
                // The Pulse tail still owns the standby deck (the outgoing song's fill).
                if (isCrossfading || pulseTail) continue
                val active = activeDeck.player
                if (!active.playWhenReady || !active.isPlaying) continue

                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastSeekTimestamp < 1500L) continue

                val currentPos = active.currentPosition
                val duration = active.duration
                if (duration <= 0L || currentPos < 0L) continue

                val currentIndex = active.currentMediaItemIndex
                val currentMediaItem: MediaItem = active.currentMediaItem ?: continue
                if (currentIndex == lastTriggeredIndex && currentMediaItem.mediaId == lastTriggeredMediaId) {
                    continue
                }

                val nextIndex = nextIndexOf(active)

                if (nextIndex == C.INDEX_UNSET) {
                    if (preparedStandbyIndex != C.INDEX_UNSET) releaseStandby()
                    continue
                }

                val nextMediaItem: MediaItem = runCatching { active.getMediaItemAt(nextIndex) }.getOrNull() ?: continue

                val crossfadeSec = AudioEffects.crossfadeSeconds.value
                val automixEnabled = AudioEffects.smartAutomix.value
                // An album played through, or live / spoken material, is left to Media3's gapless
                // advance: mixing it would be an edit the record didn't ask for.
                if (automixEnabled && leaveAlone(currentMediaItem, nextMediaItem)) {
                    if (preparedStandbyIndex != C.INDEX_UNSET) releaseStandby()
                    continue
                }
                // Asked to stop when this song ends: nothing may start the next one early.
                if (dev.lelonio.square.playback.SleepTimer.atTrackEnd.value) {
                    if (preparedStandbyIndex != C.INDEX_UNSET) releaseStandby()
                    continue
                }
                if (!automixEnabled && crossfadeSec <= 0) {
                    if (preparedStandbyIndex != C.INDEX_UNSET) releaseStandby()
                    continue
                }

                val currentTrackId = currentMediaItem.mediaId
                val nextTrackId = nextMediaItem.mediaId

                val outgoingAnalysis: TrackAnalysisResult? = TrackAnalyzer.getCached(currentTrackId)
                val incomingAnalysis: TrackAnalysisResult? = TrackAnalyzer.getCached(nextTrackId)

                if (automixEnabled) {
                    if (outgoingAnalysis == null) kickOffAnalysis(currentMediaItem)
                    if (incomingAnalysis == null) kickOffAnalysis(nextMediaItem)
                }

                val defaultFadeMs = (crossfadeSec * 1000L).coerceAtLeast(3000L)
                val planned = if (automixEnabled && !AudioEffects.automixLegacy.value && outgoingAnalysis != null) {
                    pulsePlan(outgoingAnalysis, incomingAnalysis, currentTrackId, nextTrackId, duration, nextMediaItem)
                } else null
                val pulse = planned?.mix?.takeIf { currentPos <= it.outTempo!!.sourceMs.first() + 1000.0 }
                if (pulse != null) {
                    schedulePulse(pulse, nextIndex, nextMediaItem, outgoingAnalysis!!, incomingAnalysis!!, currentPos, currentTrackId)
                    continue
                }
                disarmTempo()
                // Nothing to beat-match, or seeked past it: the song plays to its own end.
                val pair = if (planned != null) planned.playOut else if (automixEnabled && outgoingAnalysis != null && incomingAnalysis != null) {
                    // Seeked past its exit: the one-sided planner re-anchors to where we are.
                    pairPlan(outgoingAnalysis, incomingAnalysis, duration, defaultFadeMs)
                        ?.takeIf { currentPos <= (it.triggerAtMs ?: 0L) + 1000L }
                } else null
                val automixPlan = if (pair != null) {
                    pair
                } else if (automixEnabled && outgoingAnalysis != null) {
                    TransitionPlanner.planSmartTransition(
                        outgoingAnalysis = outgoingAnalysis,
                        incomingAnalysis = incomingAnalysis,
                        currentDurationMs = duration,
                        preferredDurationMs = defaultFadeMs,
                        currentPositionMs = currentPos,
                    )
                } else if (automixEnabled) {
                    TransitionPlanner.planTransition(
                        currentDurationMs = duration,
                        preferredDurationMs = defaultFadeMs,
                        aggressiveness = "standard",
                    )
                } else {
                    AutomixPlan(
                        triggerOffsetMs = defaultFadeMs,
                        durationMs = defaultFadeMs,
                        incomingStartMs = 0L,
                        enableBassSwap = AudioEffects.automixBassSwap.value,
                        tier = TransitionTier.PLAIN_CROSSFADE,
                    )
                }

                val endGuardMs = if (automixPlan.style == MixStyle.PLAY_OUT) 0L else 500L
                val minRemainingForFade = (automixPlan.durationMs + endGuardMs).coerceAtMost(duration)
                val planTriggerAt = automixPlan.triggerAtMs
                val triggerAtMs = if (planTriggerAt != null && planTriggerAt > 0L) {
                    planTriggerAt
                } else if (outgoingAnalysis != null && outgoingAnalysis.mixOutTime > 0.0) {
                    (outgoingAnalysis.mixOutTime * 1000.0).roundToLong()
                } else {
                    duration - defaultFadeMs
                }.coerceIn(1000L, (duration - minRemainingForFade).coerceAtLeast(1000L))

                val remainingToTrigger = triggerAtMs - currentPos
                val cueInMs = automixPlan.incomingStartMs.coerceAtLeast(0L)
                val prepareAheadMs = (automixPlan.prepareAheadMs ?: 6000L).coerceAtLeast(automixPlan.durationMs + 2000L)

                val nextTitle = nextMediaItem.mediaMetadata.title?.toString()
                val nextArtist = nextMediaItem.mediaMetadata.artist?.toString()
                val nextArt = nextMediaItem.mediaMetadata.artworkUri?.toString()

                AutomixStateHolder.update {
                    it.copy(
                        isEnabled = true,
                        isCrossfading = false,
                        currentTrackAnalysis = outgoingAnalysis,
                        nextTrackAnalysis = incomingAnalysis,
                        nextTrackTitle = nextTitle,
                        nextTrackArtist = nextArtist,
                        nextTrackArtworkUrl = nextArt,
                        triggerAtMs = triggerAtMs,
                        durationMs = automixPlan.durationMs,
                        tier = automixPlan.tier,
                        isBassSwapped = automixPlan.enableBassSwap,
                    )
                }

                // Stage 1: Prepare Standby Ahead of time
                if (remainingToTrigger <= prepareAheadMs) {
                    prepareStandby(nextIndex, cueInMs)
                }

                // Stage 2: Prime standby close to trigger point
                if (remainingToTrigger <= 300L) {
                    primeStandby(cueInMs)
                }

                // Stage 3: Launch Crossfade Ramp. A beat-matched start lands on the downbeat, not
                // on the next 100 ms tick after it.
                if (remainingToTrigger <= 0L) {
                    startCrossfade(nextIndex, automixPlan)
                } else if (automixPlan.tier == TransitionTier.SMART_BEATMATCH && remainingToTrigger <= 120L &&
                    preparedStandbyIndex == nextIndex
                ) {
                    delay(remainingToTrigger)
                    val stillHere = active === activeDeck.player && !isCrossfading &&
                        active.currentMediaItem?.mediaId == currentTrackId &&
                        android.os.SystemClock.elapsedRealtime() - lastSeekTimestamp >= 1500L
                    if (stillHere) startCrossfade(nextIndex, automixPlan)
                }
            }
        }
    }

    // ---- Pulse engine (docs/automix-pulse-rfc.md §6) ----

    // After the 32-pulse lock the incoming deck is active; the outgoing one (standby) keeps
    // playing as fill until the release and the vocal reveal are done.
    private var pulseTail = false

    // From play to sound on this phone's output, measured off each mix for the next: the incoming
    // starts that much early, so the trim is not left to pull it in audibly. 60 ms is a first guess.
    private var startLagMs = 60.0

    /** [mix] is the beat-match when the pair passed for one, [playOut] what happens otherwise. */
    private class PulseCache(
        val out: TrackAnalysisResult, val inc: TrackAnalysisResult?, val durationMs: Long, val mix: PulsePlan?, val playOut: AutomixPlan,
    )
    private var pulseCache: PulseCache? = null
    private val reports by lazy { ReportStore.at(host.context.filesDir) }

    private fun bungeeOf(deck: ExoDeck) = if (deck.player === playerA) bungeeA else bungeeB

    // ponytail: in-memory per pair; planning is pure math in milliseconds, so PairCache on disk
    // is not used yet. Wire it in if planning ever shows up in a profile.
    private fun pulsePlan(
        out: TrackAnalysisResult, inc: TrackAnalysisResult?, outId: String, incId: String, durationMs: Long, next: MediaItem,
    ): PulseCache {
        pulseCache?.let { if (it.out === out && it.inc === inc && it.durationMs == durationMs) return it }
        val op = PulseFeatures.parse(out.rawJson, out.tailRawJson, out.tailOffset, out.modelJson)
        val ip = inc?.let { PulseFeatures.parse(it.rawJson, modelJson = it.modelJson) }
        val pairId = moe.rukamori.archivetune.playback.smart.PairCache.id(outId, incId, ANALYSIS_VERSION, PULSE_VERSION)
        val plan = runCatching {
            if (inc == null || op == null || ip == null) return@runCatching null
            val om = MixFeatures.parse(out.rawJson, out.tailRawJson, out.tailOffset, out.modelJson) ?: return@runCatching null
            val im = MixFeatures.parse(inc.rawJson, modelJson = inc.modelJson) ?: return@runCatching null
            val incSec = next.mediaMetadata.durationMs?.takeIf { it > 0 }?.div(1000.0) ?: DEFAULT_TRACK_SEC
            PulsePlanner.plan(PulsePlanner.Side(om, op, durationMs / 1000.0), PulsePlanner.Side(im, ip, incSec), pairId)
        }.onFailure { android.util.Log.w("Automix", "pulse plan failed", it) }.getOrNull()
        val playOut = PulsePlanner.playOut(op, durationMs / 1000.0, ip)
        if (inc != null) {
            val json = (plan?.let { PulsePlanner.report(it, outId, incId) }
                ?: org.json.JSONObject().put("pairId", pairId).put("out", outId).put("in", incId).put("beatmatched", false))
                .put("playOut", org.json.JSONObject().put("atMs", playOut.triggerAtMs).put("overlapMs", playOut.durationMs).put("entryMs", playOut.incomingStartMs))
                .toString()
            scope.launch(Dispatchers.IO) { reports.write("${System.currentTimeMillis()}-$pairId.json", json) }
        }
        return PulseCache(out, inc, durationMs, plan?.takeIf { it.beatmatched }, playOut).also { pulseCache = it }
    }

    private suspend fun schedulePulse(
        plan: PulsePlan, nextIndex: Int, next: MediaItem,
        outA: TrackAnalysisResult, inA: TrackAnalysisResult, pos: Long, currentId: String,
    ) {
        // The mix starts as the outgoing starts bending to the incoming's tempo, up to the cue.
        val tempo = plan.outTempo ?: return
        val trigger = (tempo.sourceMs.first() - START_LEAD_MS).roundToLong()
        val lockMs = (plan.outBeats.last() - trigger).roundToLong()
        val cueIn = tempo.targetMs.first().coerceAtLeast(0.0).roundToLong()
        AutomixStateHolder.update {
            it.copy(
                isEnabled = true,
                isCrossfading = false,
                currentTrackAnalysis = outA,
                nextTrackAnalysis = inA,
                nextTrackTitle = next.mediaMetadata.title?.toString(),
                nextTrackArtist = next.mediaMetadata.artist?.toString(),
                nextTrackArtworkUrl = next.mediaMetadata.artworkUri?.toString(),
                triggerAtMs = trigger,
                durationMs = lockMs,
                tier = TransitionTier.SMART_BEATMATCH,
                isBassSwapped = true,
            )
        }
        val remaining = trigger - pos
        if (remaining <= lockMs + PULSE_PREPARE_MS) prepareStandby(nextIndex, cueIn, openingMix(plan, cueIn))
        // Handed over ahead of time: the stretcher works a sink's buffer ahead of what is heard,
        // so a map set at the trigger came in part way up its own ramp, as a jump.
        if (preparedStandbyIndex == nextIndex) bungeeOf(activeDeck).schedule = tempo
        if (remaining <= 0L) {
            startPulse(nextIndex, plan, cueIn)
        } else if (remaining <= 120L && preparedStandbyIndex == nextIndex) {
            delay(remaining)
            val stillHere = !isCrossfading && activeDeck.player.currentMediaItem?.mediaId == currentId &&
                android.os.SystemClock.elapsedRealtime() - lastSeekTimestamp >= 1500L
            if (stillHere) startPulse(nextIndex, plan, cueIn)
        }
    }

    /** Outgoing track ms → bars of the lock (0..8), along the analysed beats. */
    private fun barsAt(plan: PulsePlan, outMs: Double): Double {
        val b = plan.outBeats
        if (outMs <= b.first()) return 0.0
        if (outMs >= b.last()) return MixAutomation.LOCK_BARS
        var i = b.binarySearch(outMs)
        if (i < 0) i = -i - 2
        val frac = (outMs - b[i]) / (b[i + 1] - b[i])
        return (i + frac) / PulsePlanner.PULSES_PER_BAR
    }

    /** What the incoming song sounds like at its first moment, [cueIn] on its own clock. */
    private fun openingMix(plan: PulsePlan, cueIn: Long): StemMix {
        val at = plan.outTempo?.sourceAt(cueIn.toDouble()) ?: plan.outBeats.first()
        return MixAutomation.incoming(plan, barsAt(plan, at), cueIn.toDouble())
    }

    private fun loudnessGain(plan: PulsePlan, bars: Double): Float {
        val x = plan.loudnessBars
        if (x.size < 2) return 1f
        val i = (bars * PulsePlanner.PULSES_PER_BAR).toInt().coerceIn(0, x.size - 2)
        val f = ((bars - x[i]) / (x[i + 1] - x[i])).coerceIn(0.0, 1.0)
        val db = plan.loudnessDb[i] + (plan.loudnessDb[i + 1] - plan.loudnessDb[i]) * f
        return Math.pow(10.0, db / 20.0).toFloat()
    }

    private fun startPulse(nextIndex: Int, plan: PulsePlan, cueIn: Long) {
        if (isCrossfading) return
        val outgoing = activeDeck
        val incoming = standbyDeck
        lastTriggeredIndex = outgoing.player.currentMediaItemIndex
        lastTriggeredMediaId = outgoing.player.currentMediaItem?.mediaId
        android.util.Log.i(
            "Automix",
            "pulse pair=${plan.pairId} cuePulse=${plan.cuePulse} vocal=${plan.inVocal.mode} fill=${plan.fill?.level}",
        )
        prepareStandby(nextIndex, cueIn, openingMix(plan, cueIn))

        crossfadePlayRequested = outgoing.player.playWhenReady
        isCrossfading = true
        outgoing.isIncoming = false
        incoming.isIncoming = true
        outgoing.baseVolume = outgoing.player.volume.takeIf { it > 0f } ?: restingVolumeFor(outgoing.player.currentMediaItem?.mediaId)
        incoming.baseVolume = restingVolumeFor(incoming.player.currentMediaItem?.mediaId)
        outgoing.player.playbackParameters = userParams
        incoming.player.playbackParameters = userParams
        val outB = bungeeOf(outgoing)
        val inB = bungeeOf(incoming)
        // Only the outgoing song changes tempo; the incoming plays at its own.
        val outMap = plan.outTempo ?: return cancelCrossfade()
        inB.trim = 1f
        inB.schedule = null
        outB.trim = 1f
        outB.schedule = outMap
        outgoing.player.pauseAtEndOfMediaItems = true
        incoming.player.volume = incoming.baseVolume
        val startAt = outMap.sourceAt(cueIn.toDouble())
        val pulseMs = (plan.inBeats.last() - plan.inBeats.first()) / PulsePlanner.TRANSITION_PULSES

        crossfadeJob?.cancel()
        val job = scope.launch {
            val readyDeadline = android.os.SystemClock.elapsedRealtime() + READY_TIMEOUT_MS
            while (true) {
                val p = incoming.player
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                if (p.playbackState == Player.STATE_READY) break
                if (android.os.SystemClock.elapsedRealtime() > readyDeadline) {
                    cancelCrossfade()
                    return@launch
                }
                delay(25)
            }
            AutomixStateHolder.update {
                it.copy(isCrossfading = true, crossfadeProgress = 0f, tier = TransitionTier.SMART_BEATMATCH, isBassSwapped = true)
            }
            val outId = outgoing.player.currentMediaItem?.mediaId
            var started = false
            var lastNudge = 0L
            var stallStart: Long? = null
            var maxDrift = 0.0
            var lagLearned = false
            // LOCK: progress is the outgoing song's own position on its beats, never wall time.
            while (isActive) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (outgoing.player.currentMediaItem?.mediaId != outId) return@launch cancelCrossfade()
                if (!crossfadePlayRequested) {
                    incoming.player.playWhenReady = false
                    stallStart = null
                    delay(FRAME_MS)
                    continue
                }
                val outPos = outgoing.player.currentPosition.toDouble()
                if (!started) {
                    if (outPos >= startAt - startLagMs) {
                        incoming.player.playWhenReady = true
                        started = true
                        lastNudge = now
                    }
                } else {
                    incoming.player.playWhenReady = true
                    val p = incoming.player
                    if (p.playerError != null || p.playbackState == Player.STATE_ENDED) return@launch cancelCrossfade()
                    if (p.playbackState == Player.STATE_READY && p.isPlaying) stallStart = null
                    else if (now - (stallStart ?: now.also { stallStart = it }) >= READY_TIMEOUT_MS) return@launch cancelCrossfade()
                }
                val bars = barsAt(plan, outPos)
                val inPos = if (started) incoming.player.currentPosition.toDouble() else cueIn.toDouble()
                outgoing.djFilter.applyStems(MixAutomation.outgoing(plan, bars, outPos))
                if (started) incoming.djFilter.applyStems(MixAutomation.incoming(plan, bars, inPos))
                val gain = loudnessGain(plan, bars)
                outgoing.player.volume = (outgoing.baseVolume * gain).coerceIn(0f, 1f)
                incoming.player.volume = (incoming.baseVolume * gain).coerceIn(0f, 1f)
                AutomixStateHolder.update { it.copy(crossfadeProgress = (bars / MixAutomation.LOCK_BARS).toFloat()) }
                // Drift: trimmed inside the stretcher, never through playbackParameters.
                if (started && incoming.player.isPlaying && now - lastNudge >= NUDGE_EVERY_MS) {
                    lastNudge = now
                    // Incoming ahead: the outgoing catches up.
                    val err = inPos - outMap.targetAt(outPos)
                    maxDrift = maxOf(maxDrift, abs(err))
                    if (!lagLearned && abs(err) <= PHASE_GIVE_UP_MS) startLagMs = (startLagMs - err).coerceIn(0.0, START_LEAD_MS)
                    lagLearned = true
                    outB.trim = if (abs(err) < PHASE_TOLERANCE_MS || abs(err) > PHASE_GIVE_UP_MS) 1f
                    else (1.0 + err / NUDGE_HORIZON_MS).toFloat().coerceIn(1f - MAX_NUDGE, 1f + MAX_NUDGE)
                }
                if (started && outPos >= plan.outBeats.last()) break
                delay(FRAME_MS)
            }
            if (!isActive) return@launch

            pulseHandoff(incoming, outgoing)
            outB.trim = 1f
            if (plan.fill == null) outB.schedule = null
            // TAIL: vocal reveal, outgoing as fill at the incoming's tempo.
            val deadline = android.os.SystemClock.elapsedRealtime() + TAIL_MAX_MS
            while (isActive && pulseTail) {
                val inPos = incoming.player.currentPosition.toDouble()
                val outPos = outgoing.player.currentPosition.toDouble()
                val bars = MixAutomation.LOCK_BARS + (inPos - plan.inBeats.last()) / (PulsePlanner.PULSES_PER_BAR * pulseMs)
                val inMix = MixAutomation.incoming(plan, bars, inPos)
                incoming.djFilter.applyStems(inMix)
                val fill = plan.fill
                // Parked at its end by pauseAtEndOfMediaItems counts as over too.
                val outEnd = outgoing.player.duration.takeIf { it > 0 }?.minus(TAIL_END_GUARD_MS)?.toDouble() ?: Double.MAX_VALUE
                val fillOn = fill != null && outPos < minOf(fill.endMs, outEnd) && outgoing.player.playbackState == Player.STATE_READY
                if (fillOn) {
                    outgoing.djFilter.applyStems(MixAutomation.outgoing(plan, bars, outPos))
                } else if (outgoing.player.mediaItemCount > 0) {
                    outgoing.player.volume = 0f
                    outgoing.player.stop()
                    outgoing.player.clearMediaItems()
                }
                val open = inMix.low >= 0.999f && inMix.mid >= 0.999f && inMix.high >= 0.999f && inMix.vocal >= 0.999f
                if ((inPos >= plan.tailEndMs && !fillOn && open) ||
                    android.os.SystemClock.elapsedRealtime() > deadline
                ) break
                delay(FRAME_MS)
            }
            if (!isActive) return@launch
            val drift = org.json.JSONObject().put("pairId", plan.pairId).put("maxDriftMs", maxDrift).toString()
            scope.launch(Dispatchers.IO) { reports.write("${System.currentTimeMillis()}-${plan.pairId}-run.json", drift) }
            finishPulseTail()
        }
        crossfadeJob = job
        job.invokeOnCompletion {
            scope.launch {
                if (crossfadeJob !== job) return@launch
                if (isCrossfading) cancelCrossfade() else if (pulseTail) finishPulseTail()
            }
        }
    }

    /** End of the lock: UI, session and queue follow the incoming deck; the outgoing keeps playing. */
    private fun pulseHandoff(incoming: ExoDeck, outgoing: ExoDeck) {
        incoming.player.pauseAtEndOfMediaItems = false
        val attrs = outgoing.player.audioAttributes
        outgoing.player.setAudioAttributes(attrs, false)
        incoming.player.setAudioAttributes(attrs, focusHandled)
        forwardingPlayer.attachPlayer(incoming.player)
        activeDeck = incoming
        standbyDeck = outgoing
        preparedStandbyIndex = C.INDEX_UNSET
        preparedStandbyMediaId = null
        isStandbyPrimed = false
        isCrossfading = false
        pulseTail = true
        lastTriggeredIndex = C.INDEX_UNSET
        lastTriggeredMediaId = null
        incoming.player.volume = incoming.baseVolume
        AutomixStateHolder.update {
            it.copy(isCrossfading = false, crossfadeProgress = 0f, nextTrackTitle = null, nextTrackArtist = null, nextTrackArtworkUrl = null)
        }
        host.onActivePlayerChanged(this)
        publishQuality()
        triggerAnalysisForCurrentAndNext()
    }

    private fun finishPulseTail() {
        if (!pulseTail) return
        pulseTail = false
        for (b in listOf(bungeeA, bungeeB)) { b.schedule = null; b.trim = 1f }
        activeDeck.clearAutomation()
        val tail = standbyDeck.player
        tail.playWhenReady = false
        tail.volume = 0f
        tail.pauseAtEndOfMediaItems = false
        tail.stop()
        tail.clearMediaItems()
        standbyDeck.clearAutomation()
    }

    /** Seek, skip, queue edit, stop: the tail goes with it. */
    private fun endPulseTail() {
        if (!pulseTail) return
        crossfadeJob?.cancel()
        crossfadeJob = null
        finishPulseTail()
    }

    private fun leaveAlone(cur: MediaItem, next: MediaItem): Boolean {
        val a = cur.mediaMetadata
        val b = next.mediaMetadata
        fun live(m: androidx.media3.common.MediaMetadata) = TransitionRules.isSpokenOrLive(
            m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.albumTitle?.toString().orEmpty(),
        )
        if (live(a) || live(b)) return true
        val active = activeDeck.player
        val key = active.mediaItemCount to shuffleController.enabled
        if (albumQueueKey != key) {
            albumQueueKey = key
            albumQueue = TransitionRules.isAlbumPlaythrough(
                (0 until active.mediaItemCount).map { i ->
                    active.getMediaItemAt(i).mediaMetadata.let { m ->
                        m.albumTitle?.toString() to (m.albumArtist ?: m.artist)?.toString()
                    }
                },
                shuffleController.enabled,
            )
        }
        // Mixed only when asked for in settings.
        return albumQueue && !AudioEffects.automixAlbums.value
    }

    // ponytail: keyed on queue size + shuffle only; a same-size queue swap re-reads on the next change.
    private var albumQueueKey: Pair<Int, Boolean>? = null
    private var albumQueue = false

    private fun startCrossfade(nextIndex: Int, plan: AutomixPlan) {
        if (isCrossfading) return
        val outgoing = activeDeck
        val incoming = standbyDeck

        lastTriggeredIndex = outgoing.player.currentMediaItemIndex
        lastTriggeredMediaId = outgoing.player.currentMediaItem?.mediaId
        // One line per mix: which plan won, so "it only fades" can be told apart on a device.
        android.util.Log.i(
            "Automix",
            "mix style=${plan.style} tier=${plan.tier} fade=${plan.durationMs}ms tempo=${plan.incomingTempoRatio} " +
                "bassSwap=${plan.enableBassSwap} clash=${plan.vocalClash}",
        )

        val cueInMs = plan.incomingStartMs.coerceAtLeast(0L)
        prepareStandby(nextIndex, cueInMs)

        crossfadePlayRequested = outgoing.player.playWhenReady
        isCrossfading = true

        outgoing.partner = incoming
        incoming.partner = outgoing
        outgoing.isIncoming = false
        incoming.isIncoming = true
        // Each deck rides at its own loudness-matched level, so the overlap and the handoff
        // land at the same perceived volume instead of jumping by the tracks' LUFS gap.
        outgoing.baseVolume = outgoing.player.volume.takeIf { it > 0f } ?: restingVolumeFor(outgoing.player.currentMediaItem?.mediaId)
        incoming.baseVolume = restingVolumeFor(incoming.player.currentMediaItem?.mediaId)
        outgoing.maxGainFactor = 1f
        incoming.maxGainFactor = 1f

        outgoing.player.playbackParameters = userParams
        val matchedParams = if (plan.tier == TransitionTier.SMART_BEATMATCH && plan.incomingTempoRatio != 1f) {
            PlaybackParameters(userParams.speed * plan.incomingTempoRatio, userParams.pitch)
        } else {
            userParams
        }
        incoming.player.playbackParameters = matchedParams

        outgoing.applyAutomation(0f, plan)
        incoming.applyAutomation(0f, plan)

        // Hold at the end instead of auto-advancing; the incoming deck owns the next song.
        outgoing.player.pauseAtEndOfMediaItems = true

        crossfadeJob?.cancel()
        val job = scope.launch {
            // Mirrors YumaPlayer's CrossfadeRampEngine: the incoming deck must be READY with real
            // audio buffered before anything fades, or the outgoing dives while nothing replaces it.
            val requiredBufferMs = requiredStartBufferMs(plan.durationMs)
            val readyDeadline = android.os.SystemClock.elapsedRealtime() + READY_TIMEOUT_MS
            while (true) {
                val p = incoming.player
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                if (p.playbackState == Player.STATE_READY &&
                    (p.bufferedPosition - p.currentPosition >= requiredBufferMs || p.isLoading.not())
                ) break
                if (android.os.SystemClock.elapsedRealtime() > readyDeadline) {
                    // Not ready: skip the fade, outgoing plays out and Media3 advances gaplessly.
                    cancelCrossfade()
                    return@launch
                }
                delay(25)
            }

            AutomixStateHolder.update {
                it.copy(
                    isCrossfading = true,
                    crossfadeProgress = 0f,
                    tier = plan.tier,
                    isBassSwapped = plan.enableBassSwap,
                )
            }

            val outgoingMediaId = outgoing.player.currentMediaItem?.mediaId
            val exitMs = plan.triggerAtMs
            var lastNudge = 0L
            var elapsed = 0L
            var lastTick = android.os.SystemClock.elapsedRealtime()
            var stallStart: Long? = null
            while (isActive && elapsed < plan.durationMs) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (outgoing.player.currentMediaItem?.mediaId != outgoingMediaId) {
                    cancelCrossfade()
                    return@launch
                }
                if (crossfadePlayRequested) {
                    incoming.player.playWhenReady = true
                    if (incoming.player.playerError != null || incoming.player.playbackState == Player.STATE_ENDED) {
                        cancelCrossfade()
                        return@launch
                    }
                    // Progress advances only while the incoming deck is actually producing audio:
                    // a stall holds the mix where it is rather than fading into silence.
                    if (incoming.player.playbackState == Player.STATE_READY && incoming.player.isPlaying) {
                        stallStart = null
                        elapsed = (elapsed + (now - lastTick)).coerceAtMost(plan.durationMs)
                        val progress = elapsed.toFloat() / plan.durationMs.toFloat()
                        outgoing.applyAutomation(progress, plan)
                        incoming.applyAutomation(progress, plan)
                        AutomixStateHolder.update { it.copy(crossfadeProgress = progress) }
                        if (matchedParams != userParams && progress >= TEMPO_RETURN_FROM) {
                            // The new song is back at its own tempo by the handoff, not seconds
                            // after it: brought home while the old one is on its way out.
                            val f = ((progress - TEMPO_RETURN_FROM) / (1f - TEMPO_RETURN_FROM)).coerceIn(0f, 1f)
                            val eased = f * f * (3f - 2f * f)
                            val speed = matchedParams.speed + (userParams.speed - matchedParams.speed) * eased
                            // Each change drains the sink's processors; a few dozen steps, not one per frame.
                            if (abs(speed - incoming.player.playbackParameters.speed) >= TEMPO_STEP || f >= 1f) {
                                incoming.player.playbackParameters = PlaybackParameters(speed, userParams.pitch)
                            }
                        } else if (plan.tier == TransitionTier.SMART_BEATMATCH && exitMs != null && now - lastNudge >= NUDGE_EVERY_MS) {
                            lastNudge = now
                            holdBeatPhase(outgoing, incoming, plan, exitMs, matchedParams)
                        }
                    } else if (now - (stallStart ?: now.also { stallStart = it }) >= READY_TIMEOUT_MS) {
                        cancelCrossfade()
                        return@launch
                    }
                } else {
                    // User paused: both decks hold, the ramp does not move.
                    incoming.player.playWhenReady = false
                    stallStart = null
                }
                lastTick = now
                delay(FRAME_MS)
            }
            if (!isActive) return@launch

            completeHandoff(incoming, outgoing, plan)
        }
        crossfadeJob = job
        // Ended any other way than handoff or cancelCrossfade (an exception in the ramp), the
        // flag would stay up and the scheduler would skip every tick from then on.
        job.invokeOnCompletion {
            scope.launch { if (crossfadeJob === job && isCrossfading) cancelCrossfade() }
        }
    }

    private fun holdBeatPhase(
        outgoing: ExoDeck, incoming: ExoDeck, plan: AutomixPlan, exitMs: Long, matched: PlaybackParameters,
    ) {
        val out = outgoing.player
        val inc = incoming.player
        if (!out.isPlaying || !inc.isPlaying) return
        val expected = plan.incomingStartMs + (out.currentPosition - exitMs) * plan.incomingTempoRatio + STRETCH_LATENCY_MS
        val errorMs = inc.currentPosition - expected
        // Ahead slows it a touch, behind speeds it up.
        val trim = if (abs(errorMs) < PHASE_TOLERANCE_MS || abs(errorMs) > PHASE_GIVE_UP_MS) {
            1f
        } else {
            (1.0 - errorMs / NUDGE_HORIZON_MS).toFloat().coerceIn(1f - MAX_NUDGE, 1f + MAX_NUDGE)
        }
        val wanted = PlaybackParameters(matched.speed * trim, matched.pitch)
        if (inc.playbackParameters != wanted) inc.playbackParameters = wanted
    }

    private fun completeHandoff(incoming: ExoDeck, outgoing: ExoDeck, plan: AutomixPlan) {
        outgoing.player.pauseAtEndOfMediaItems = false
        incoming.player.pauseAtEndOfMediaItems = false

        if (incoming.player.playbackParameters != userParams) incoming.player.playbackParameters = userParams

        // Hand audio focus over: release on the outgoing first, then claim on the incoming.
        val attrs = outgoing.player.audioAttributes
        outgoing.player.setAudioAttributes(attrs, false)
        incoming.player.setAudioAttributes(attrs, focusHandled)

        forwardingPlayer.attachPlayer(incoming.player)

        activeDeck = incoming
        standbyDeck = outgoing

        outgoing.player.playWhenReady = false
        outgoing.player.volume = 0f
        outgoing.player.stop()
        outgoing.player.clearMediaItems()
        outgoing.clearAutomation()
        incoming.clearAutomation()

        preparedStandbyIndex = C.INDEX_UNSET
        preparedStandbyMediaId = null
        isStandbyPrimed = false
        isCrossfading = false

        lastTriggeredIndex = C.INDEX_UNSET
        lastTriggeredMediaId = null

        AutomixStateHolder.update {
            it.copy(
                isCrossfading = false,
                crossfadeProgress = 0f,
                nextTrackTitle = null,
                nextTrackArtist = null,
                nextTrackArtworkUrl = null,
            )
        }

        host.onActivePlayerChanged(this)
        publishQuality()
        triggerAnalysisForCurrentAndNext()
    }

    private fun cancelCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        val wasCrossfading = isCrossfading
        isCrossfading = false
        for (b in listOf(bungeeA, bungeeB)) { b.schedule = null; b.trim = 1f }

        activeDeck.player.pauseAtEndOfMediaItems = false
        // Parked at its end by that flag, which clears playWhenReady: played again, it moves on to
        // the next song instead of the music stopping there.
        val parked = activeDeck.player.run { !playWhenReady && duration > 0L && currentPosition >= duration - 300L }
        if (wasCrossfading && crossfadePlayRequested && parked) activeDeck.player.playWhenReady = true
        applyRestingVolume()
        activeDeck.clearAutomation()

        standbyDeck.player.pauseAtEndOfMediaItems = false
        standbyDeck.player.playWhenReady = false
        standbyDeck.player.volume = 0f
        standbyDeck.player.stop()
        standbyDeck.player.clearMediaItems()
        standbyDeck.clearAutomation()

        preparedStandbyIndex = C.INDEX_UNSET
        preparedStandbyMediaId = null
        isStandbyPrimed = false

        forwardingPlayer.attachPlayer(activeDeck.player)

        AutomixStateHolder.update {
            it.copy(
                isCrossfading = false,
                crossfadeProgress = 0f,
                nextTrackTitle = null,
                nextTrackArtist = null,
                nextTrackArtworkUrl = null,
            )
        }
    }

    override fun play() = setPlayWhenReady(true)

    override fun pause() = setPlayWhenReady(false)

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (!isCrossfading) {
            activeDeck.player.playWhenReady = playWhenReady
            // The outgoing fill pauses and resumes with the song it sits under.
            if (pulseTail) standbyDeck.player.playWhenReady = playWhenReady
            return
        }
        // Mid-fade the ramp loop owns the incoming deck; it follows this flag.
        crossfadePlayRequested = playWhenReady
        val outgoing = activeDeck.player
        // An outgoing deck held at its end by pauseAtEndOfMediaItems would jump to the next
        // queue item if played, which cancels the fade. Leave it parked there.
        val outgoingAtEnd = outgoing.duration > 0L && outgoing.currentPosition >= outgoing.duration - 300L
        if (!playWhenReady || !outgoingAtEnd) outgoing.playWhenReady = playWhenReady
        standbyDeck.player.playWhenReady = playWhenReady
    }

    // Every position jump goes through here so the scheduler never acts on a stale position.
    private fun beforeSeek() {
        endPulseTail()
        lastSeekTimestamp = android.os.SystemClock.elapsedRealtime()
        lastTriggeredIndex = C.INDEX_UNSET
        lastTriggeredMediaId = null
        if (isCrossfading) cancelCrossfade()
        disarmTempo()
        activeDeck.player.pauseAtEndOfMediaItems = false
    }

    override fun seekBack() {
        beforeSeek()
        forwardingPlayer.seekBack()
    }

    override fun seekForward() {
        beforeSeek()
        forwardingPlayer.seekForward()
    }

    override fun seekTo(positionMs: Long) {
        beforeSeek()
        forwardingPlayer.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        beforeSeek()
        forwardingPlayer.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekToDefaultPosition() {
        beforeSeek()
        forwardingPlayer.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        beforeSeek()
        forwardingPlayer.seekToDefaultPosition(mediaItemIndex)
    }

    override fun seekToNext() {
        beforeSeek()
        forwardingPlayer.seekToNext()
    }

    override fun seekToNextMediaItem() {
        beforeSeek()
        forwardingPlayer.seekToNextMediaItem()
    }

    override fun seekToPrevious() {
        beforeSeek()
        forwardingPlayer.seekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        beforeSeek()
        forwardingPlayer.seekToPreviousMediaItem()
    }

    override fun setMediaItem(mediaItem: MediaItem) {
        albumQueueKey = null
        beforeSeek()
        shuffleController.onSingleItemSet()
        forwardingPlayer.setMediaItem(mediaItem)
        triggerAnalysisForCurrentAndNext()
    }

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
        albumQueueKey = null
        beforeSeek()
        shuffleController.onSingleItemSet()
        forwardingPlayer.setMediaItem(mediaItem, startPositionMs)
        triggerAnalysisForCurrentAndNext()
    }

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
        albumQueueKey = null
        beforeSeek()
        shuffleController.onSingleItemSet()
        forwardingPlayer.setMediaItem(mediaItem, resetPosition)
        triggerAnalysisForCurrentAndNext()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>) {
        albumQueueKey = null
        beforeSeek()
        val (items, start) = shuffleController.prepareSetMediaItems(mediaItems, 0)
        if (shuffleController.enabled && items.size >= 2) {
            forwardingPlayer.setMediaItems(items, start, C.TIME_UNSET)
        } else {
            forwardingPlayer.setMediaItems(items)
        }
        triggerAnalysisForCurrentAndNext()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        albumQueueKey = null
        beforeSeek()
        val baseIndex = if (resetPosition) 0 else activeDeck.player.currentMediaItemIndex.coerceIn(0, maxOf(0, mediaItems.lastIndex))
        val basePos = if (resetPosition) C.TIME_UNSET else activeDeck.player.currentPosition
        val (items, start) = shuffleController.prepareSetMediaItems(mediaItems, baseIndex)
        if (shuffleController.enabled && items.size >= 2) {
            forwardingPlayer.setMediaItems(items, start, basePos)
        } else {
            forwardingPlayer.setMediaItems(items, resetPosition)
        }
        triggerAnalysisForCurrentAndNext()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        albumQueueKey = null
        beforeSeek()
        val (items, start) = if (shuffleController.holds(activeDeck.player, mediaItems)) mediaItems to startIndex
        else shuffleController.prepareSetMediaItems(mediaItems, startIndex)
        forwardingPlayer.setMediaItems(items, start, startPositionMs)
        triggerAnalysisForCurrentAndNext()
    }

    override fun addMediaItem(mediaItem: MediaItem) = addMediaItems(mediaItemCount, listOf(mediaItem))

    override fun addMediaItem(index: Int, mediaItem: MediaItem) = addMediaItems(index, listOf(mediaItem))

    override fun addMediaItems(mediaItems: List<MediaItem>) = addMediaItems(mediaItemCount, mediaItems)

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
        // Hand-queued songs after the song playing, not at the end of the playlist.
        val at = activeDeck.player.queueInsertAt(mediaItems, index.coerceIn(0, mediaItemCount))
        if (isCrossfading && shuffleController.enabled && !mediaItems.all(ShuffleOrders::isQueued)) {
            cancelCrossfade()
        }
        forwardingPlayer.addMediaItems(at, mediaItems)
        shuffleController.onItemsAdded(activeDeck.player, at, mediaItems)
        afterQueueEdit { it.addMediaItems(at, mediaItems) }
    }

    override fun removeMediaItem(index: Int) = removeMediaItems(index, index + 1)

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        forwardingPlayer.removeMediaItems(fromIndex, toIndex)
        shuffleController.onItemsRemoved(fromIndex, toIndex)
        afterQueueEdit { it.removeMediaItems(fromIndex, toIndex) }
    }

    override fun moveMediaItem(currentIndex: Int, newIndex: Int) = moveMediaItems(currentIndex, currentIndex + 1, newIndex)

    override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
        forwardingPlayer.moveMediaItems(fromIndex, toIndex, newIndex)
        shuffleController.onItemsMoved(fromIndex, toIndex, newIndex)
        afterQueueEdit { it.moveMediaItems(fromIndex, toIndex, newIndex) }
    }

    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) = replaceMediaItems(index, index + 1, listOf(mediaItem))

    override fun replaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>) {
        forwardingPlayer.replaceMediaItems(fromIndex, toIndex, mediaItems)
        shuffleController.onItemsReplaced(fromIndex, toIndex, mediaItems.size)
        afterQueueEdit { it.replaceMediaItems(fromIndex, toIndex, mediaItems) }
    }

    override fun clearMediaItems() {
        beforeSeek()
        forwardingPlayer.clearMediaItems()
        shuffleController.onCleared()
        releaseStandby()
        albumQueueKey = null
    }

    /**
     * The standby holds a copy of the queue. Mid-mix it is the song coming in, so it gets the
     * same edit; otherwise it is dropped and the scheduler cues it again from the new queue.
     */
    private fun afterQueueEdit(sameOnStandby: (Player) -> Unit) {
        albumQueueKey = null
        if (isCrossfading) runCatching { sameOnStandby(standbyDeck.player) } else releaseStandby()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        userParams = playbackParameters
        playerA.playbackParameters = playbackParameters
        playerB.playbackParameters = playbackParameters
    }

    override fun setRepeatMode(repeatMode: Int) {
        standbyDeck.player.repeatMode = repeatMode
        forwardingPlayer.repeatMode = repeatMode
    }

    override fun getShuffleModeEnabled(): Boolean = shuffleController.enabled

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled == shuffleController.enabled) return
        if (isCrossfading) cancelCrossfade() else releaseStandby()
        if (!shuffleController.setEnabled(activeDeck.player, shuffleModeEnabled)) return
        shuffleChanged()
    }

    override val unshuffledOrder: List<Int>? get() = shuffleController.unshuffled()

    override fun restoreShuffle(order: List<Int>) {
        shuffleController.restore(order)
        shuffleChanged()
    }

    private fun shuffleChanged() {
        albumQueueKey = null
        val events = FlagSet.Builder().add(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED).build()
        externalListeners.forEach {
            it.onShuffleModeEnabledChanged(shuffleController.enabled)
            it.onEvents(this, Player.Events(events))
        }
    }

    override fun stop() {
        endPulseTail()
        cancelCrossfade()
        playerA.stop()
        playerB.stop()
    }

    override fun release() {
        AutomixStateHolder.update { it.copy(quality = null) }
        schedulerJob?.cancel()
        endPulseTail()
        cancelCrossfade()
        hardwareEffectsManager.detachSession()
        playerA.release()
        playerB.release()
    }

    override fun setVolume(volume: Float) {
        userVolume = volume.coerceIn(0f, 1f)
        applyRestingVolume()
    }

    override fun getVolume(): Float = userVolume

    // Loudness matching. No ReplayGain tags on the server, so the analyzer's LUFS (head + tail
    // windows) drives it. Attenuate-only: ExoPlayer volume cannot exceed 1 and boosting a quiet
    // master would need a limiter, so a quiet track stays as loud as it is.
    // ponytail: applied at track boundaries only (start, handoff, cancel), never mid-song, so the
    // first play of an unanalysed track runs at full level. Add a short ramp if that matters.
    private fun restingVolumeFor(mediaId: String?): Float {
        val lufs = mediaId?.let { TrackAnalyzer.getCached(it)?.loudnessLufs }?.takeIf { it < 0.0 && it.isFinite() }
            ?: return userVolume
        val gain = Math.pow(10.0, (TARGET_LUFS - lufs) / 20.0).toFloat().coerceIn(MIN_NORM_GAIN, 1f)
        return userVolume * gain
    }

    private fun applyRestingVolume() {
        if (isCrossfading) return
        activeDeck.player.volume = restingVolumeFor(activeDeck.player.currentMediaItem?.mediaId)
    }

    override fun setAudioAttributes(audioAttributes: androidx.media3.common.AudioAttributes, handleAudioFocus: Boolean) {
        focusHandled = handleAudioFocus
        standbyDeck.player.setAudioAttributes(audioAttributes, false)
        activeDeck.player.setAudioAttributes(audioAttributes, handleAudioFocus)
    }

    override fun setTrackSelectionParameters(parameters: TrackSelectionParameters) {
        playerA.trackSelectionParameters = parameters
        playerB.trackSelectionParameters = parameters
    }
}
