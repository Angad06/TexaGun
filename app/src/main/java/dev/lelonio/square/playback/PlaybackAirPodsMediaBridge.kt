// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.lelonio.square.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.MediaAction
import dev.lelonio.square.airpods.runtime.automation.MediaEvidence
import dev.lelonio.square.airpods.runtime.automation.MediaTarget
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.automation.Playback
import dev.lelonio.square.airpods.runtime.automation.RouteEvidence
import dev.lelonio.square.airpods.runtime.media.LocalAirPodsMediaBridge
import dev.lelonio.square.airpods.runtime.media.MediaCandidate
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable

/**
 * Process-local bridge connecting AirPods automations (auto pause/resume on ear removal,
 * conversational awareness volume drop, stem/head gestures) to HexaGun's active player
 * across all backends (Librespot, Soloist, and YouTube Music).
 */
object PlaybackAirPodsMediaBridge : LocalAirPodsMediaBridge {
    private var provider: LocalAirPodsMediaBridge? = null
    private var subscription: Closeable? = null
    private var generation = 0L
    private var retainedAutomation: MediaTarget? = null
    private var latestReadTarget: MediaTarget? = null
    private val observers = linkedSetOf<() -> Unit>()

    internal val keepsPlaybackAlive: Boolean
        get() = provider != null && retainedAutomation != null

    internal fun attach(value: LocalAirPodsMediaBridge): Closeable {
        val mine = ++generation
        subscription?.close()
        (provider as? Closeable)?.close()
        retainedAutomation = null
        latestReadTarget = null
        provider = value
        subscription = value.observe { if (generation == mine) changed() }
        changed()
        return Closeable {
            if (generation == mine) {
                ++generation
                subscription?.close()
                subscription = null
                provider = null
                retainedAutomation = null
                latestReadTarget = null
                (value as? Closeable)?.close()
                changed()
            }
        }
    }

    internal fun changed() {
        observers.toList().forEach { runCatching { it() } }
    }

    override fun retainAutomation(target: MediaTarget?) {
        if (target == null) retainedAutomation = null
        else if (provider != null && target == latestReadTarget) retainedAutomation = target
    }

    override fun read(pair: PairAddress): MediaCandidate? =
        runCatching { provider?.read(pair) }.getOrNull().also { latestReadTarget = it?.target }

    override fun outputOn(): Boolean =
        runCatching { provider?.outputOn() }.getOrNull() == true

    override fun observe(changed: () -> Unit): Closeable {
        observers.add(changed)
        return Closeable { observers.remove(changed) }
    }

    override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean =
        runCatching { provider?.execute(target, action, value, effectId) ?: false }.getOrDefault(false)

    override fun gesture(target: MediaTarget, action: AirPodsMediaGesture): Boolean =
        runCatching { provider?.gesture(target, action) ?: false }.getOrDefault(false)
}

/** Main-looper adapter between AirPods automation policy and HexaGun's active Media3 [Player]. */
internal class HexaGunAirPodsProvider(
    private val context: Context,
    private val playerProvider: () -> Player?,
    private val accountEpoch: () -> Long,
) : LocalAirPodsMediaBridge, Closeable {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val observers = linkedSetOf<() -> Unit>()
    private var closed = false
    private var retained: MediaTarget? = null
    private var transportRevision = 0L
    private var volumeRevision = 0L
    private var lastPauseEffect: Long? = null
    private var lastVolumeEffect: Long? = null

    private fun routedToPair(pair: PairAddress): Boolean {
        val manager = audio ?: return false
        val outputs = runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return false
        return outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                it.address.equals(pair.value, ignoreCase = true)
        }
    }

    private fun targetFor(player: Player, pair: PairAddress): MediaTarget {
        val sessionId = player.currentMediaItem?.mediaId ?: "hexagun-local"
        return MediaTarget(
            applicationId = context.packageName,
            sessionId = sessionId,
            sessionGeneration = 1L,
            routeId = "a2dp:${pair.value.lowercase()}",
            accountEpoch = accountEpoch().toString(),
        )
    }

    override fun retainAutomation(target: MediaTarget?) {
        retained = target
    }

    override fun read(pair: PairAddress): MediaCandidate? {
        if (closed) return null
        val p = playerProvider() ?: return null
        val routed = routedToPair(pair)
        val playing = runCatching { p.playWhenReady && p.playbackState != Player.STATE_ENDED }.getOrDefault(false)
        val vol = runCatching {
            val cur = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return@runCatching null
            val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: return@runCatching null
            if (max <= 0) null else MediaVolume(cur.coerceIn(0, max), max)
        }.getOrNull()
        return MediaCandidate(
            target = targetFor(p, pair),
            playback = if (playing) Playback.PLAYING else Playback.PAUSED,
            volume = vol,
            local = true,
            permitted = true,
            routedToPair = routed,
            callActive = runCatching { audio?.mode != AudioManager.MODE_NORMAL }.getOrDefault(false),
            foreignDuckActive = false,
            transportRevision = transportRevision,
            volumeRevision = volumeRevision,
            observedPauseEffect = lastPauseEffect,
            observedVolumeEffect = lastVolumeEffect,
            evidence = MediaEvidence.LOCAL_CORROBORATED,
            routeEvidence = if (routed) RouteEvidence.LOCAL_RENDERER else RouteEvidence.UNAVAILABLE,
        )
    }

    override fun outputOn(): Boolean = runCatching {
        val p = playerProvider() ?: return@runCatching false
        p.playWhenReady && p.playbackState == Player.STATE_READY
    }.getOrDefault(false)

    override fun observe(changed: () -> Unit): Closeable {
        observers.add(changed)
        return Closeable { observers.remove(changed) }
    }

    override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean {
        if (closed) return false
        val p = playerProvider() ?: return false
        main.post {
            runCatching {
                when (action) {
                    MediaAction.PAUSE -> {
                        p.pause()
                        transportRevision++
                        lastPauseEffect = effectId
                    }
                    MediaAction.PLAY -> {
                        p.play()
                        transportRevision++
                    }
                    MediaAction.SET_VOLUME -> {
                        val manager = audio
                        if (value != null && manager != null) {
                            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            if (max > 0) {
                                manager.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, max), 0)
                                volumeRevision++
                                lastVolumeEffect = effectId
                            }
                        }
                    }
                }
            }
            observers.toList().forEach { runCatching { it() } }
        }
        return true
    }

    override fun gesture(target: MediaTarget, action: AirPodsMediaGesture): Boolean {
        if (closed) return false
        val p = playerProvider() ?: return false
        main.post {
            runCatching {
                when (action) {
                    AirPodsMediaGesture.TOGGLE_PLAYBACK -> if (p.isPlaying) p.pause() else p.play()
                    AirPodsMediaGesture.PLAY -> p.play()
                    AirPodsMediaGesture.PAUSE -> p.pause()
                    AirPodsMediaGesture.NEXT -> p.seekToNextMediaItem()
                    AirPodsMediaGesture.PREVIOUS -> p.seekToPreviousMediaItem()
                }
                transportRevision++
            }
            observers.toList().forEach { runCatching { it() } }
        }
        return true
    }

    override fun close() {
        closed = true
        retained = null
        observers.clear()
    }
}
