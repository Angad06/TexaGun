package com.metrolist.innertube

import com.metrolist.innertube.models.Context
import com.metrolist.innertube.models.MediaInfo
import com.metrolist.innertube.models.ReturnYouTubeDislikeResponse
import com.metrolist.innertube.models.YouTubeClient
import com.metrolist.innertube.models.YouTubeLocale
import com.metrolist.innertube.models.body.*
import com.metrolist.innertube.models.response.NextResponse
import com.metrolist.innertube.utils.parseCookieString
import com.metrolist.innertube.utils.sha1
import io.ktor.client.*
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.compression.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.net.Proxy
import java.io.IOException
import kotlinx.coroutines.delay
import java.util.*
import kotlin.io.encoding.Base64
import timber.log.Timber
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Provide access to InnerTube endpoints.
 * For making HTTP requests, not parsing response.
 */
@OptIn(ExperimentalEncodingApi::class)
class InnerTube {
    private val connectionPool = okhttp3.ConnectionPool(
        10, // maxIdleConnections
        5, // keepAliveDuration
        java.util.concurrent.TimeUnit.MINUTES
    )

    private companion object {
        const val PLAYBACK_TELEMETRY_VER = "2"
        const val CONNECT_TIMEOUT_SECONDS = 12L
        const val IO_TIMEOUT_SECONDS = 25L
    }

    /**
     * IPv4-first DNS resolver with lightweight DoH fallback (1.1.1.1 / 8.8.8.8).
     *
     * Fixes the common Wi-Fi failure where dual-stack routers advertise broken or
     * firewalled IPv6 routes (causing hangs/timeouts on `music.youtube.com` while
     * mobile data works) or where ISP DNS fails to resolve the host.
     */
    private val resilientDns = object : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
            val system = try {
                okhttp3.Dns.SYSTEM.lookup(hostname)
            } catch (e: java.net.UnknownHostException) {
                val doh = lookupDoh(hostname)
                if (doh.isNotEmpty()) return doh
                throw e
            }
            if (system.size <= 1) return system
            val v4 = system.filterIsInstance<java.net.Inet4Address>()
            val v6 = system.filter { it !is java.net.Inet4Address }
            return if (v4.isNotEmpty()) v4 + v6 else system
        }

        private fun lookupDoh(hostname: String): List<java.net.InetAddress> {
            val encoded = java.net.URLEncoder.encode(hostname, "UTF-8")
            val endpoints = listOf(
                "https://1.1.1.1/dns-query?name=$encoded&type=A",
                "https://8.8.8.8/resolve?name=$encoded&type=A",
            )
            val ipRegex = Regex("\"data\"\\s*:\\s*\"(\\d{1,3}(?:\\.\\d{1,3}){3})\"")
            for (url in endpoints) {
                val found = runCatching {
                    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 4_000
                        readTimeout = 4_000
                        setRequestProperty("Accept", "application/dns-json")
                    }
                    try {
                        if (conn.responseCode !in 200..299) return@runCatching emptyList()
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        ipRegex.findAll(body).mapNotNull { match ->
                            runCatching { java.net.InetAddress.getByName(match.groupValues[1]) }.getOrNull()
                        }.toList()
                    } finally {
                        conn.disconnect()
                    }
                }.getOrDefault(emptyList())
                if (found.isNotEmpty()) return found
            }
            return emptyList()
        }
    }

    var locale = YouTubeLocale(
        gl = Locale.getDefault().country,
        hl = Locale.getDefault().toLanguageTag()
    )

    private var httpClient = createClient(http1Only = false)
    private var http1Client: HttpClient? = null
    var visitorData: String? = null
    var dataSyncId: String? = null
    /**
     * Vendored addition: which channel of the account is being asked about.
     *
     * A brand channel is reached by sending its page id alongside the same
     * cookie; without it every call answers as the personal channel, whatever
     * the listener picked.
     */
    var pageId: String? = null

    var cookie: String? = null
        set(value) {
            field = value
            cookieMap = if (value == null) emptyMap() else parseCookieString(value)
        }
    private var cookieMap = emptyMap<String, String>()

    var proxy: Proxy? = null
        set(value) {
            field = value
            httpClient.close()
            http1Client?.close()
            http1Client = null
            httpClient = createClient(http1Only = false)
        }
    
    var proxyAuth: String? = null

    var useLoginForBrowse: Boolean = false

    /**
     * Persistent HTTP cache directory.
     *
     * Set this to [android.content.Context.getCacheDir] (or a subdirectory of
     * it) before the first request is made. The default — [java.io.tmpdir] —
     * maps to the system's temporary directory, which Android is free to clear
     * under memory pressure. Pointing it at the app's own cache directory keeps
     * the cached responses between runs without risking a memory leak.
     *
     * Changing this after the client has been built has no effect until the
     * client is next recreated (e.g. on a proxy change).
     */
    var cacheDir: java.io.File? = null

    /** Drops pooled sockets after a Wi-Fi / mobile data transition or repeated stream errors. */
    fun resetNetwork() {
        runCatching { connectionPool.evictAll() }
    }

    private fun fallbackHttp1Client(): HttpClient = synchronized(this) {
        http1Client ?: createClient(http1Only = true).also { http1Client = it }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun createClient(http1Only: Boolean) = HttpClient(OkHttp) {
        expectSuccess = true

        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }

        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }

        // Enhanced network configuration for better performance & Wi-Fi reliability
        engine {
            config {
                dns(resilientDns)

                // Connection pool shared so resetNetwork() evicts stale sockets after handoffs
                connectionPool(connectionPool)

                // Shorter timeouts fail dead IPv6/Wi-Fi sockets fast so retry/fallback kicks in
                connectTimeout(CONNECT_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                readTimeout(IO_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                writeTimeout(IO_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)

                // HTTP/1.1 fallback avoids broken HTTP/2 middleboxes on some home Wi-Fi routers
                protocols(
                    if (http1Only) listOf(okhttp3.Protocol.HTTP_1_1)
                    else listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1)
                )

                // Retry on connection failure
                retryOnConnectionFailure(true)
                // but for what would then have been done twice.
                addInterceptor(SendOnce())

                // Cache configuration for better performance
                cache(
                    okhttp3.Cache(
                        // Use the injected Android cache directory when available;
                        // fall back to java.io.tmpdir only as a last resort so the
                        // module still compiles and runs in unit-test environments
                        // that have no Android context.
                        directory = this@InnerTube.cacheDir
                            ?.let { java.io.File(it, "innertube_http_cache") }
                            ?: java.io.File(System.getProperty("java.io.tmpdir"), "http_cache"),
                        maxSize = 50L * 1024L * 1024L // 50 MB
                    )
                )

                // Apply proxy configuration
                this@InnerTube.proxy?.let { proxyConfig ->
                    proxy(proxyConfig)
                }

                // Apply proxy authentication
                this@InnerTube.proxyAuth?.let { auth ->
                    proxyAuthenticator { _, response ->
                        response.request.newBuilder()
                            .header("Proxy-Authorization", auth)
                            .build()
                    }
                }
            }
        }

        // Request timeout configuration
        install(HttpTimeout) {
            requestTimeoutMillis = IO_TIMEOUT_SECONDS * 1000L
            connectTimeoutMillis = CONNECT_TIMEOUT_SECONDS * 1000L
            socketTimeoutMillis = IO_TIMEOUT_SECONDS * 1000L
        }

        defaultRequest {
            url(YouTubeClient.API_URL_YOUTUBE_MUSIC)
            header("Accept", "application/json")
            val hl = locale.hl.takeIf { it.isNotBlank() } ?: "en-US"
            val lang = hl.substringBefore('-').ifBlank { "en" }
            header(
                "Accept-Language",
                if (lang.equals("en", ignoreCase = true)) "$hl,en;q=0.9"
                else "$hl,$lang;q=0.9,en-US;q=0.8,en;q=0.7"
            )
            // Cache-Control is intentionally omitted: OkHttp and the server
            // negotiate caching through ETag / Cache-Control response headers.
        }
    }

    private fun HttpRequestBuilder.ytClient(
        client: YouTubeClient,
        setLogin: Boolean = false,
        includeVisitor: Boolean = true,
    ) {
        contentType(ContentType.Application.Json)
        headers {
            append("X-Goog-Api-Format-Version", "1")
            append("X-YouTube-Client-Name", client.clientId /* Not a typo. The Client-Name header does contain the client id. */)
            append("X-YouTube-Client-Version", client.clientVersion)
            append("X-Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
            append("Referer", YouTubeClient.REFERER_YOUTUBE_MUSIC)
            if (includeVisitor) {
                visitorData?.let { append("X-Goog-Visitor-Id", it) }
            }
            if (setLogin && client.loginSupported) {
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} ${YouTubeClient.ORIGIN_YOUTUBE_MUSIC}")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash}")
                    // Vendored: the channel within that account, where one was
                    // chosen. Absent for the personal channel, which is what
                    // the account answers as by default.
                    //
                    // The two travel together. `X-Goog-PageId` says which
                    // channel to act as, and `X-Goog-AuthUser` says which of
                    // the signed-in accounts that channel belongs to — sent on
                    // its own, the first was answered with 401 and the words
                    // "missing required authentication credential", which reads
                    // as a dead session and is really an incomplete request.
                    pageId?.takeIf { it.isNotBlank() }?.let {
                        append("X-Goog-PageId", it)
                        append("X-Goog-AuthUser", "0")
                    }
                }
            }
        }
        userAgent(client.userAgent)
        parameter("prettyPrint", false)
    }

    /**
     * Simple retry wrapper for transient IO errors (socket aborts, timeouts).
     * Retries the given block up to [maxAttempts] times with exponential backoff.
     * Cancellation is respected since [delay] will throw if the coroutine is cancelled.
     */
    private suspend fun <T> withRetry(
        maxAttempts: Int = 3,
        initialDelay: Long = 500L,
        factor: Double = 2.0,
        block: suspend () -> T,
    ): T {
        var currentDelay = initialDelay
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                attempt++
                if (attempt >= maxAttempts) throw e
                resetNetwork()
                delay(currentDelay)
                currentDelay = (currentDelay * factor).toLong()
            }
        }
    }

    /**
     * As [withRetry], for what must not happen twice: only tried again when
     * the request cannot have arrived. One whose answer was lost on the way
     * back had been done, and asked for once more it was done twice.
     */
    private suspend fun <T> withRetryUnsent(maxAttempts: Int = 3, block: suspend () -> T): T {
        var currentDelay = 500L
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                val unsent = e is java.net.ConnectException || e is java.net.UnknownHostException ||
                    e is java.net.NoRouteToHostException
                attempt++
                if (!unsent || attempt >= maxAttempts) throw e
                delay(currentDelay)
                currentDelay *= 2
            }
        }
    }

    @Volatile
    private var anonymousBlockedUntilMs: Long = 0L

    fun noteAnonymousSoftBlocked() {
        anonymousBlockedUntilMs = System.currentTimeMillis() + 3 * 60_000L
    }

    val isAnonymousSearchBlocked: Boolean
        get() = System.currentTimeMillis() < anonymousBlockedUntilMs

    val hasLoginCookie: Boolean
        get() = !cookie.isNullOrBlank()

    suspend fun search(
        client: YouTubeClient,
        query: String? = null,
        params: String? = null,
        continuation: String? = null,
        forceLogin: Boolean = false,
    ): HttpResponse {
        val useLoginFirst = forceLogin || (hasLoginCookie && isAnonymousSearchBlocked)

        suspend fun runOnce(http: HttpClient, useVisitor: Boolean, useLogin: Boolean): HttpResponse =
            http.post("search") {
                ytClient(client, setLogin = useLogin, includeVisitor = useVisitor)
                setBody(
                    SearchBody(
                        context = client.toContext(
                            locale,
                            if (useVisitor) visitorData else null,
                            if (useLogin) dataSyncId else null
                        ),
                        query = query,
                        params = params
                    )
                )
                parameter("continuation", continuation)
                parameter("ctoken", continuation)
            }

        return try {
            runOnce(httpClient, useVisitor = true, useLogin = useLoginFirst)
        } catch (e: ClientRequestException) {
            val code = e.response.status.value
            if (code == 429 || code == 403 || code == 400) {
                if (!useLoginFirst && hasLoginCookie) {
                    noteAnonymousSoftBlocked()
                    runOnce(httpClient, useVisitor = false, useLogin = true)
                } else if (!visitorData.isNullOrBlank()) {
                    runOnce(fallbackHttp1Client(), useVisitor = false, useLogin = useLoginFirst)
                } else {
                    throw e
                }
            } else {
                throw e
            }
        } catch (_: IOException) {
            resetNetwork()
            delay(350L)
            try {
                runOnce(fallbackHttp1Client(), useVisitor = false, useLogin = useLoginFirst || hasLoginCookie)
            } catch (_: IOException) {
                resetNetwork()
                delay(700L)
                runOnce(fallbackHttp1Client(), useVisitor = false, useLogin = useLoginFirst || hasLoginCookie)
            }
        }
    }

    suspend fun player(
        client: YouTubeClient,
        videoId: String,
        playlistId: String?,
        signatureTimestamp: Int?,
        poToken: String? = null,
    ) = withRetry {
        httpClient.post("player") {
            ytClient(client, setLogin = true)
            setBody(
                PlayerBody(
                    context = client.toContext(locale, visitorData, dataSyncId).let {
                        if (client.isEmbedded) {
                            it.copy(
                                thirdParty = Context.ThirdParty(
                                    embedUrl = "https://www.youtube.com/watch?v=${videoId}"
                                )
                            )
                        } else it
                    },
                    videoId = videoId,
                    playlistId = playlistId,
                    playbackContext = if (client.useSignatureTimestamp && signatureTimestamp != null) {
                        PlayerBody.PlaybackContext(
                            PlayerBody.PlaybackContext.ContentPlaybackContext(
                                signatureTimestamp
                            )
                        )
                    } else null,
                    serviceIntegrityDimensions = if (client.useWebPoTokens && poToken != null) {
                        PlayerBody.ServiceIntegrityDimensions(poToken)
                    } else null,
                )
            )
        }
    }

    suspend fun registerPlayback(
        url: String,
        cpn: String,
        playlistId: String?,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
    ) = withRetry {
        httpClient.get(url) {
            ytClient(client, true)
            parameter("c", client.clientName)
            parameter("cpn", cpn)
            parameter("ver", PLAYBACK_TELEMETRY_VER)

            if (playlistId != null) {
                parameter("list", playlistId)
                parameter("referrer", "https://music.youtube.com/playlist?list=$playlistId")
            }
        }
    }

    /**
     * Vendored addition: told when a page asked as the account was refused
     * (401/403) and had to be asked anonymously instead. The session is dead or
     * no longer accepted, and the app should say so and offer a new sign-in.
     */
    var onBrowseLoginRefused: (() -> Unit)? = null

    /**
     * A page of the catalogue.
     *
     * Vendored change: when the account was only added because
     * [useLoginForBrowse] is on, and the account is refused, the same page is
     * asked again without it. Home, artists, albums and playlists are public;
     * a dead session used to take every one of them down with a 401 ("missing
     * required authentication credential") where the anonymous page was there
     * all along. Browsing stays anonymous from then on, until a sign-in turns
     * it back on. A page that needs the account ([setLogin]) still fails, since
     * an anonymous answer to it would be someone else's library.
     */
    suspend fun browse(
        client: YouTubeClient,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
        setLogin: Boolean = false,
    ): HttpResponse {
        val signed = setLogin || useLoginForBrowse
        return try {
            browseOnce(client, browseId, params, continuation, signed)
        } catch (e: ClientRequestException) {
            val refused = e.response.status.value == 401 || e.response.status.value == 403
            if (!refused || setLogin || !signed) throw e
            Timber.w("browse refused as the account (${e.response.status.value}); asking anonymously")
            useLoginForBrowse = false
            onBrowseLoginRefused?.invoke()
            browseOnce(client, browseId, params, continuation, signed = false)
        }
    }

    private suspend fun browseOnce(
        client: YouTubeClient,
        browseId: String?,
        params: String?,
        continuation: String?,
        signed: Boolean,
    ) = withRetry {
        httpClient.post("browse") {
            ytClient(client, setLogin = signed)
            setBody(
                BrowseBody(
                    context = client.toContext(
                        locale,
                        visitorData,
                        if (signed) dataSyncId else null
                    ),
                    browseId = browseId,
                    params = params,
                    continuation = continuation
                )
            )
        }
    }

    suspend fun next(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String? = null,
    ) = withRetry {
        httpClient.post("next") {
            ytClient(client, setLogin = true)
            setBody(
                NextBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    videoId = videoId,
                    playlistId = playlistId,
                    playlistSetVideoId = playlistSetVideoId,
                    index = index,
                    params = params,
                    continuation = continuation
                )
            )
        }
    }

    suspend fun feedback(
        client: YouTubeClient,
        tokens: List<String>
    ) = withRetry {
        httpClient.post("feedback") {
            ytClient(client, setLogin = true)
            setBody(
                FeedbackBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    feedbackTokens = tokens
                )
            )
        }
    }

    suspend fun getSearchSuggestions(
        client: YouTubeClient,
        input: String,
    ) = withRetry {
        httpClient.post("music/get_search_suggestions") {
            ytClient(client)
            setBody(
                GetSearchSuggestionsBody(
                    context = client.toContext(locale, visitorData, null),
                    input = input
                )
            )
        }
    }

    suspend fun getQueue(
        client: YouTubeClient,
        videoIds: List<String>?,
        playlistId: String?,
    ) = withRetry {
        httpClient.post("music/get_queue") {
            ytClient(client)
            setBody(
                GetQueueBody(
                    context = client.toContext(locale, visitorData, null),
                    videoIds = videoIds,
                    playlistId = playlistId
                )
            )
        }
    }

    suspend fun getTranscript(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("https://music.youtube.com/youtubei/v1/get_transcript") {
            parameter("key", "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX3")
            headers {
                append("Content-Type", "application/json")
            }
            setBody(
                GetTranscriptBody(
                    context = client.toContext(locale, null, null),
                    params = Base64.Default.encode(
                        "\n${11.toChar()}$videoId".encodeToByteArray()
                    )
                )
            )
        }
    }

    suspend fun getSwJsData() = withRetry { httpClient.get("https://music.youtube.com/sw.js_data") }

    suspend fun accountMenu(client: YouTubeClient) = withRetry {
        httpClient.post("account/account_menu") {
            ytClient(client, setLogin = true)
            setBody(AccountMenuBody(client.toContext(locale, visitorData, dataSyncId)))
        }
    }

    /** Vendored: the channels this account can act as; see AccountsListResponse. */
    suspend fun accountsList(client: YouTubeClient) = withRetry {
        httpClient.post("account/accounts_list") {
            ytClient(client, setLogin = true)
            setBody(AccountMenuBody(client.toContext(locale, visitorData, dataSyncId)))
        }
    }

    suspend fun likeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("like/like") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.video(videoId)
                )
            )
        }
    }

    suspend fun unlikeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("like/removelike") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.video(videoId)
                )
            )
        }
    }

    suspend fun subscribeChannel(
        client: YouTubeClient,
        channelId: String,
        params: String? = null,
    ) = withRetry {
        httpClient.post("subscription/subscribe") {
            ytClient(client, setLogin = true)
            setBody(
                SubscribeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    channelIds = listOf(channelId),
                    params = params
                )
            )
        }
    }

    suspend fun unsubscribeChannel(
        client: YouTubeClient,
        channelId: String,
        params: String? = null,
    ) = withRetry {
        httpClient.post("subscription/unsubscribe") {
            ytClient(client, setLogin = true)
            setBody(
                SubscribeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    channelIds = listOf(channelId),
                    params = params
                )
            )
        }
    }

    suspend fun likePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("like/like") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.playlist(playlistId)
                )
            )
        }
    }

    suspend fun unlikePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("like/removelike") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.playlist(playlistId)
                )
            )
        }
    }

    suspend fun addToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
    ) = withRetryUnsent {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.AddVideoAction(addedVideoId = videoId)
                    )
                )
            )
        }
    }

    suspend fun addPlaylistToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        addPlaylistId: String,
    ) = withRetryUnsent {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.AddPlaylistAction(addedFullListId = addPlaylistId)
                    )
                )
            )
        }
    }

    suspend fun removeFromPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
        setVideoId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.RemoveVideoAction(
                            removedVideoId = videoId,
                            setVideoId = setVideoId,
                        )
                    )
                )
            )
        }
    }

    suspend fun moveSongPlaylist(
        client: YouTubeClient,
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String?,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.MoveVideoAction(
                            movedSetVideoIdSuccessor = successorSetVideoId,
                            setVideoId = setVideoId,
                        )
                    )
                )
            )
        }
    }

    suspend fun createPlaylist(
        client: YouTubeClient,
        title: String,
    ) = withRetryUnsent {
        httpClient.post("playlist/create") {
            ytClient(client, true)
            setBody(
                CreatePlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    title = title
                )
            )
        }
    }

    suspend fun renamePlaylist(
        client: YouTubeClient,
        playlistId: String,
        name: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.RenamePlaylistAction(
                            playlistName = name
                        )
                    )
                )
            )
        }
    }
    
    suspend fun getUploadCustomThumbnailLink(
        client: YouTubeClient,
        contentLength: Int
    ) = withRetry {
        httpClient.post("https://music.youtube.com/playlist_image_upload/playlist_custom_thumbnail") {
            ytClient(client, setLogin = true)
            headers {
                append("X-Goog-Upload-Command", "start")
                append("X-Goog-Upload-Protocol", "resumable")
                append("X-Goog-Upload-Header-Content-Length", contentLength.toString())
            }
        }
    }

    suspend fun uploadCustomThumbnail(
        client: YouTubeClient,
        uploadId: String,
        image: ByteArray,
    ) = withRetry {
        httpClient.post("https://music.youtube.com/playlist_image_upload/playlist_custom_thumbnail") {
            ytClient(client, setLogin = true)
            parameter("upload_id", uploadId)
            parameter("upload_protocol", "resumable")
            headers {
                append("X-Goog-Upload-Command", "upload, finalize")
                append("X-Goog-Upload-Offset", "0")
            }
            setBody(image)
        }
    }

    suspend fun setThumbnailPlaylist(
        client: YouTubeClient,
        playlistId: String,
        blobId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.SetCustomThumbnailAction(
                            addedCustomThumbnail = Action.SetCustomThumbnailAction.AddedCustomThumbnail(
                                playlistScottyEncryptedBlobId = blobId
                            )
                        )
                    )
                )
            )
        }
    }

    suspend fun removeThumbnailPlaylist(
        client: YouTubeClient,
        playlistId: String
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.RemoveCustomThumbnailAction()
                    )
                )
            )
        }
    }

    suspend fun deletePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("playlist/delete") {
            println("deleting $playlistId")
            ytClient(client, setLogin = true)
            setBody(
                PlaylistDeleteBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId
                )
            )
        }
    }

    private suspend fun returnYouTubeDislike(videoId: String) = withRetry {
        httpClient.get("https://returnyoutubedislikeapi.com/Votes?videoId=$videoId") {
            contentType(ContentType.Application.Json)
        }
    }


    /**
     * Initialize a song upload to YouTube Music.
     * Returns the upload URL in the X-Goog-Upload-URL header.
     */
    suspend fun initSongUpload(
        filename: String,
        contentLength: Long
    ) = withRetry {
        val authUser = "0"
        httpClient.post("https://upload.youtube.com/upload/usermusic/http?authuser=$authUser") {
            headers {
                append("X-Goog-Upload-Command", "start")
                append("X-Goog-Upload-Protocol", "resumable")
                append("X-Goog-Upload-Header-Content-Length", contentLength.toString())
                append("X-Goog-AuthUser", authUser)
                append("Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} ${YouTubeClient.ORIGIN_YOUTUBE_MUSIC}")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash}")
                }
            }
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("filename=$filename")
        }
    }

    /**
     * Upload song data to the provided upload URL.
     */
    suspend fun uploadSongData(
        uploadUrl: String,
        data: ByteArray,
        onProgress: ((Float) -> Unit)? = null
    ) = withRetry {
        httpClient.post(uploadUrl) {
            headers {
                append("X-Goog-Upload-Command", "upload, finalize")
                append("X-Goog-Upload-Offset", "0")
                append("X-Goog-AuthUser", "0")
                append("Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} ${YouTubeClient.ORIGIN_YOUTUBE_MUSIC}")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash}")
                }
            }
            contentType(ContentType.Application.OctetStream)
            setBody(data)
            onUpload { bytesSentTotal, contentLength ->
                contentLength?.let {
                    onProgress?.invoke(bytesSentTotal.toFloat() / it.toFloat())
                }
            }
        }
    }

    /**
     * Delete a privately owned (uploaded) song from YouTube Music.
     */
    suspend fun deletePrivatelyOwnedEntity(entityId: String) = withRetry {
        val context = YouTubeClient.WEB_REMIX.toContext(locale, visitorData, null)
        val requestBody = """{"context":${Json.encodeToString(context)},"entityId":"$entityId"}"""
        httpClient.post("https://music.youtube.com/youtubei/v1/music/delete_privately_owned_entity") {
            contentType(ContentType.Application.Json)
            headers {
                append("Referer", YouTubeClient.REFERER_YOUTUBE_MUSIC)
                append("Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} ${YouTubeClient.ORIGIN_YOUTUBE_MUSIC}")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash}")
                }
            }
            parameter("key", "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX3")
            parameter("prettyPrint", false)
            setBody(requestBody)
        }
    }

    suspend fun getMediaInfo(videoId: String): Result<MediaInfo> =
        runCatching {
            val response = next(client = YouTubeClient.WEB, videoId, null, null, null, null, null).body<NextResponse>()

            val baseForInfo =
                response.contents.twoColumnWatchNextResults
                    ?.results
                    ?.results
                    ?.content
                    ?.find {
                        it?.videoSecondaryInfoRenderer != null
                    }?.videoSecondaryInfoRenderer

            val baseForTitle =
                response.contents.twoColumnWatchNextResults
                    ?.results
                    ?.results
                    ?.content
                    ?.find {
                        it?.videoPrimaryInfoRenderer != null
                    }?.videoPrimaryInfoRenderer

            val returnYouTubeDislikeResponse =
                returnYouTubeDislike(videoId).body<ReturnYouTubeDislikeResponse>()

            return@runCatching MediaInfo(
                videoId = videoId,
                title = baseForTitle
                    ?.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text,
                author = baseForInfo
                    ?.owner
                    ?.videoOwnerRenderer
                    ?.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text,
                authorId =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.navigationEndpoint
                        ?.browseEndpoint
                        ?.browseId,
                authorThumbnail =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.thumbnail
                        ?.thumbnails
                        ?.find {
                            it.height == 48
                        }?.url
                        ?.replace("s48", "s960"),
                description = baseForInfo?.attributedDescription?.content,
                subscribers =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.subscriberCountText
                        ?.simpleText?.split(" ")?.firstOrNull(),
                uploadDate = baseForTitle?.dateText?.simpleText,
                viewCount = returnYouTubeDislikeResponse.viewCount,
                like = returnYouTubeDislikeResponse.likes,
                dislike = returnYouTubeDislikeResponse.dislikes,
            )

        }


}
