package dev.lelonio.square.playback.soloist

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Soloist's Spotify Connect announcement, made by Android for it.
 *
 * Soloist answers Connect's sign-in on a local HTTP port (ZeroConf) and would
 * announce it over mDNS itself, but in the app sandbox it finds no IPv4
 * address to announce. Android's NsdManager announces the same service, so the
 * Spotify app on the network lists the device and signs Soloist in when it is
 * picked; after that Soloist keeps its credentials.
 */
internal object ZeroConf {
    private const val TAG = "SoloistZeroConf"
    private const val TYPE = "_spotify-connect._tcp"
    private const val MAX_SERVICE_NAME_BYTES = 63

    private var listener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingRetry: Runnable? = null

    @Synchronized
    fun announce(context: Context, port: Int, path: String) {
        val appContext = context.applicationContext
        val nsd = appContext.getSystemService(NsdManager::class.java) ?: return
        withdraw(appContext)
        acquireMulticastLock(appContext)
        register(appContext, nsd, port, path, allowRetry = true)
    }

    private fun register(
        appContext: Context,
        nsd: NsdManager,
        port: Int,
        path: String,
        allowRetry: Boolean,
    ) {
        val name = clampUtf8(
            dev.lelonio.square.playback.ConnectName.forSoloist(appContext),
            MAX_SERVICE_NAME_BYTES,
        )
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = TYPE
            setPort(port)
            setAttribute("CPath", path)
            setAttribute("VERSION", "1.0")
            setAttribute("Stack", "SP")
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.i(TAG, "announced '${info.serviceName}' on port $port path $path")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                Log.w(TAG, "announcement failed (code=$code) for '${info.serviceName}' on port $port")
                // When restarting Soloist (e.g. after entering a key), unregisterService may
                // still be finishing on the system mDNS daemon; retry once after a short delay.
                if (allowRetry && code == NsdManager.FAILURE_ALREADY_ACTIVE) {
                    val retry = Runnable {
                        synchronized(this@ZeroConf) {
                            pendingRetry = null
                            if (listener === this) {
                                listener = null
                                register(appContext, nsd, port, path, allowRetry = false)
                            }
                        }
                    }
                    synchronized(this@ZeroConf) {
                        pendingRetry?.let(mainHandler::removeCallbacks)
                        pendingRetry = retry
                    }
                    mainHandler.postDelayed(retry, 350L)
                }
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                Log.i(TAG, "unregistered '${info.serviceName}'")
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        listener = registration
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
            .onFailure {
                listener = null
                releaseMulticastLock()
                Log.w(TAG, "announcement failed: $it")
            }
    }

    @Synchronized
    fun withdraw(context: Context) {
        pendingRetry?.let(mainHandler::removeCallbacks)
        pendingRetry = null
        val registration = listener
        listener = null
        if (registration != null) {
            val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
            runCatching { nsd?.unregisterService(registration) }
        }
        releaseMulticastLock()
    }

    private fun acquireMulticastLock(context: Context) {
        runCatching {
            val wifi = context.getSystemService(WifiManager::class.java) ?: return
            val lock = multicastLock ?: wifi.createMulticastLock("HexaGunSoloistMdns").apply {
                setReferenceCounted(false)
            }.also { multicastLock = it }
            if (!lock.isHeld) lock.acquire()
        }.onFailure {
            Log.w(TAG, "could not acquire multicast lock: $it")
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            multicastLock?.let { if (it.isHeld) it.release() }
        }
    }

    private fun clampUtf8(value: String, maxBytes: Int): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return value
        val sb = StringBuilder()
        var used = 0
        for (ch in value) {
            val size = ch.toString().toByteArray(Charsets.UTF_8).size
            if (used + size > maxBytes) break
            sb.append(ch)
            used += size
        }
        return sb.toString().trim()
    }
}
