package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small UI choices that should survive the screen being left.
 *
 * Kept as strings rather than as an enum so this module does not have to know
 * about the screens that use it, and so a value written by an older version that
 * no longer exists reads back as "not set" instead of crashing.
 */
class PreferencesStore(context: Context) {

    private val appContext: Context = context.applicationContext

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    data class TrackOrder(val sort: String? = null, val descending: Boolean = false)

    private val _trackOrders = MutableStateFlow(
        prefs.all.keys.filter { it.startsWith("track_order:") }.associate { key ->
            val uri = key.removePrefix("track_order:")
            uri to TrackOrder(prefs.getString(key, null), prefs.getBoolean("track_direction:$uri", false))
        },
    )
    val trackOrders = _trackOrders.asStateFlow()

    /**
     * The one order every playlist shared before each kept its own, for the
     * playlists that have not been given one yet: without it an update put
     * every list back in playlist order.
     */
    val defaultTrackOrder = TrackOrder(prefs.getString(KEY_TRACK_SORT, null), prefs.getBoolean(KEY_TRACK_DESC, false))

    fun setTrackSort(uri: String, value: String) {
        val previous = _trackOrders.value[uri] ?: defaultTrackOrder
        _trackOrders.value = _trackOrders.value + (uri to previous.copy(sort = value))
        // Both, as below: the direction may be the shared order's until now.
        prefs.edit().putString("track_order:$uri", value)
            .putBoolean("track_direction:$uri", previous.descending).apply()
    }

    fun setTrackSortDescending(uri: String, value: Boolean) {
        val previous = _trackOrders.value[uri] ?: defaultTrackOrder
        _trackOrders.value = _trackOrders.value + (uri to previous.copy(descending = value))
        // Persist a sort key even when only the direction was changed.
        prefs.edit().putString("track_order:$uri", previous.sort ?: "ORIGINAL")
            .putBoolean("track_direction:$uri", value).apply()
    }

    private val _pagesFromCover = MutableStateFlow(prefs.getBoolean("pages_from_cover", true))

    /** Whether a record's page grows out of the cover tapped; see PageMorph. */
    val pagesFromCover = _pagesFromCover.asStateFlow()

    fun setPagesFromCover(value: Boolean) {
        _pagesFromCover.value = value
        prefs.edit().putBoolean("pages_from_cover", value).apply()
    }

    private val _tabPieces = MutableStateFlow(prefs.getBoolean("tab_pieces", true))

    /** Whether a tab's titles and covers glide in one by one; on from the start. */
    val tabPieces = _tabPieces.asStateFlow()

    fun setTabPieces(value: Boolean) {
        _tabPieces.value = value
        prefs.edit().putBoolean("tab_pieces", value).apply()
    }

    private val _showConnectedDevice = MutableStateFlow(prefs.getBoolean("show_connected_device", true))
    val showConnectedDevice = _showConnectedDevice.asStateFlow()

    fun setShowConnectedDevice(value: Boolean) {
        _showConnectedDevice.value = value
        prefs.edit().putBoolean("show_connected_device", value).apply()
    }

    /**
     * This phone's Connect id, made once and kept for good.
     *
     * A uuid rather than anything drawn from the hardware: it identifies an
     * install to one account's device list and nothing else, and there is no
     * reason for it to survive the app being removed.
     */
    fun deviceId(): String = prefs.getString(KEY_DEVICE_ID, null) ?: run {
        val id = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        id
    }

    private val _onboarded = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDED, false))

    /**
     * Whether the welcome tutorial has been finished at least once.
     *
     * Kept apart from "is the app configured": the setup can be undone later —
     * logging out, unlinking the Web API application — and re-running the whole
     * tutorial at that point would be answering a question nobody asked. The
     * tutorial stays reachable from the settings instead.
     */
    val onboarded: StateFlow<Boolean> = _onboarded.asStateFlow()

    fun setOnboarded(value: Boolean) {
        _onboarded.value = value
        prefs.edit().putBoolean(KEY_ONBOARDED, value).apply()
    }

    private val _canvasEnabled = MutableStateFlow(prefs.getBoolean(KEY_CANVAS, true))

    /**
     * Whether covers move at all, from either source; see [animatedCoverSource].
     *
     * On by default: it is the thing the player is built around. Off is for the
     * listener who wants the artwork and nothing moving, and it is not only a
     * drawing decision, since with this off no clip is asked for and the data
     * is not spent either. Kept under its old key: whoever had Canvas off has
     * every moving cover off now, which is what they were asking for.
     */
    val canvasEnabled: StateFlow<Boolean> = _canvasEnabled.asStateFlow()

    fun setCanvasEnabled(value: Boolean) {
        _canvasEnabled.value = value
        prefs.edit().putBoolean(KEY_CANVAS, value).apply()
    }

    private val _spicyLyricsKey = MutableStateFlow(prefs.getString(KEY_SPICY_LYRICS, null).orEmpty())

    /** The listener's own Spicy Lyrics key; blank leaves that source out. */
    val spicyLyricsKey: StateFlow<String> = _spicyLyricsKey.asStateFlow()

    fun setSpicyLyricsKey(value: String) {
        _spicyLyricsKey.value = value.trim()
        prefs.edit().putString(KEY_SPICY_LYRICS, value.trim()).apply()
    }

    private val _preferredLyricsSource = MutableStateFlow(prefs.getString(KEY_PREFERRED_LYRICS, null).orEmpty())

    /**
     * The lyrics source to show whenever it has words for the song, by its
     * LyricsSource name; blank for the best of them, which is the default.
     */
    val preferredLyricsSource: StateFlow<String> = _preferredLyricsSource.asStateFlow()

    fun setPreferredLyricsSource(value: String) {
        _preferredLyricsSource.value = value
        prefs.edit().putString(KEY_PREFERRED_LYRICS, value).apply()
    }

    /** How the lyrics are drawn: animated word by word, or as plain lines. */
    enum class LyricsStyle { ANIMATED, CLASSIC }

    private val _lyricsStyle = MutableStateFlow(
        LyricsStyle.entries.firstOrNull { it.name == prefs.getString(KEY_LYRICS_STYLE, null) } ?: LyricsStyle.ANIMATED,
    )
    val lyricsStyle: StateFlow<LyricsStyle> = _lyricsStyle.asStateFlow()

    fun setLyricsStyle(value: LyricsStyle) {
        _lyricsStyle.value = value
        prefs.edit().putString(KEY_LYRICS_STYLE, value.name).apply()
    }

    /** How animated lyrics synchronize: per-syllable letters, per-word, or whole-line. */
    enum class LyricsSyncMode { SYLLABLE, WORD, LINE }

    private val _lyricsSyncMode = MutableStateFlow(
        LyricsSyncMode.entries.firstOrNull { it.name == prefs.getString(KEY_LYRICS_SYNC_MODE, null) }
            ?: LyricsSyncMode.SYLLABLE,
    )
    val lyricsSyncMode: StateFlow<LyricsSyncMode> = _lyricsSyncMode.asStateFlow()

    fun setLyricsSyncMode(value: LyricsSyncMode) {
        _lyricsSyncMode.value = value
        prefs.edit().putString(KEY_LYRICS_SYNC_MODE, value.name).apply()
    }

    private val _lyricsMultiActive = MutableStateFlow(prefs.getBoolean(KEY_LYRICS_MULTI_ACTIVE, true))
    val lyricsMultiActive: StateFlow<Boolean> = _lyricsMultiActive.asStateFlow()

    fun setLyricsMultiActive(value: Boolean) {
        _lyricsMultiActive.value = value
        prefs.edit().putBoolean(KEY_LYRICS_MULTI_ACTIVE, value).apply()
    }

    /** The line being sung shown under the title in the notification and lock screen. */
    private val _lyricsInNotification = MutableStateFlow(prefs.getBoolean(KEY_LYRICS_IN_NOTIFICATION, true))
    val lyricsInNotification: StateFlow<Boolean> = _lyricsInNotification.asStateFlow()

    fun setLyricsInNotification(value: Boolean) {
        _lyricsInNotification.value = value
        prefs.edit().putBoolean(KEY_LYRICS_IN_NOTIFICATION, value).apply()
    }

    /** Pause media when media volume hits 0 and resume automatically when raised again. */
    private val _adaptivePlayback = MutableStateFlow(prefs.getBoolean(KEY_ADAPTIVE_PLAYBACK, false))
    val adaptivePlayback: StateFlow<Boolean> = _adaptivePlayback.asStateFlow()

    fun setAdaptivePlayback(value: Boolean) {
        _adaptivePlayback.value = value
        prefs.edit().putBoolean(KEY_ADAPTIVE_PLAYBACK, value).apply()
    }

    private val _lyricsInactiveBlur = MutableStateFlow(prefs.getFloat(KEY_LYRICS_INACTIVE_BLUR, 6.0f))
    val lyricsInactiveBlur: StateFlow<Float> = _lyricsInactiveBlur.asStateFlow()

    private val _lyricsGlowIntensity = MutableStateFlow(prefs.getFloat(KEY_LYRICS_GLOW_INTENSITY, 1.0f))
    val lyricsGlowIntensity: StateFlow<Float> = _lyricsGlowIntensity.asStateFlow()

    private val _lyricsGlowRadius = MutableStateFlow(prefs.getFloat(KEY_LYRICS_GLOW_RADIUS, 1.0f))
    val lyricsGlowRadius: StateFlow<Float> = _lyricsGlowRadius.asStateFlow()

    private val _lyricsJumpStrength = MutableStateFlow(prefs.getFloat(KEY_LYRICS_JUMP_STRENGTH, 1.0f))
    val lyricsJumpStrength: StateFlow<Float> = _lyricsJumpStrength.asStateFlow()

    private val _lyricsSize = MutableStateFlow(prefs.getFloat(KEY_LYRICS_SIZE, 1.0f))
    val lyricsSize: StateFlow<Float> = _lyricsSize.asStateFlow()

    fun setLyricsVisuals(
        inactiveBlur: Float = _lyricsInactiveBlur.value,
        glowIntensity: Float = _lyricsGlowIntensity.value,
        glowRadius: Float = _lyricsGlowRadius.value,
        jumpStrength: Float = _lyricsJumpStrength.value,
        lyricsSize: Float = _lyricsSize.value,
    ) {
        val blur = inactiveBlur.coerceIn(0f, 16f)
        val glow = glowIntensity.coerceIn(0f, 2.5f)
        val radius = glowRadius.coerceIn(0f, 3.0f)
        val jump = jumpStrength.coerceIn(0f, 2.5f)
        val size = lyricsSize.coerceIn(0.5f, 1.5f)
        _lyricsInactiveBlur.value = blur
        _lyricsGlowIntensity.value = glow
        _lyricsGlowRadius.value = radius
        _lyricsJumpStrength.value = jump
        _lyricsSize.value = size
        prefs.edit()
            .putFloat(KEY_LYRICS_INACTIVE_BLUR, blur)
            .putFloat(KEY_LYRICS_GLOW_INTENSITY, glow)
            .putFloat(KEY_LYRICS_GLOW_RADIUS, radius)
            .putFloat(KEY_LYRICS_JUMP_STRENGTH, jump)
            .putFloat(KEY_LYRICS_SIZE, size)
            .apply()
    }

    /** How the lyrics ink and glow are coloured: default white, matched to the artwork, or custom. */
    enum class LyricsColorMode { WHITE, DYNAMIC, CUSTOM }

    private val _lyricsColorMode = MutableStateFlow(
        LyricsColorMode.entries.firstOrNull { it.name == prefs.getString(KEY_LYRICS_COLOR_MODE, null) }
            ?: LyricsColorMode.WHITE,
    )
    val lyricsColorMode: StateFlow<LyricsColorMode> = _lyricsColorMode.asStateFlow()

    fun setLyricsColorMode(value: LyricsColorMode) {
        _lyricsColorMode.value = value
        prefs.edit().putString(KEY_LYRICS_COLOR_MODE, value.name).apply()
    }

    private val _lyricsCustomColor = MutableStateFlow(
        prefs.getInt(KEY_LYRICS_CUSTOM_COLOR, DEFAULT_LYRICS_CUSTOM_COLOR),
    )
    val lyricsCustomColor: StateFlow<Int> = _lyricsCustomColor.asStateFlow()

    fun setLyricsCustomColor(argb: Int) {
        val opaque = argb or 0xFF000000.toInt()
        _lyricsCustomColor.value = opaque
        prefs.edit().putInt(KEY_LYRICS_CUSTOM_COLOR, opaque).apply()
    }

    /** Lyric ink & glow color mode for the Liquid Glass home-screen widgets. */
    enum class WidgetLyricColorMode { APP, WHITE, DYNAMIC, CUSTOM }

    /** Placement preset for the control buttons on Liquid Glass player widgets. */
    enum class WidgetButtonPlacement { ROW, SPLIT, RIGHT_CLUSTER }

    /** Action triggered when the user taps the round HexaGun logo icon on Home. */
    enum class HomeLogoTapAction {
        OFF,
        REFRESH,
        OPEN_PLAYLIST,
        SHUFFLE_LIKED,
        OPEN_LYRICS,
        OPEN_SEARCH,
        OPEN_SETTINGS,
        TOGGLE_OFFLINE,
        SWITCH_SOURCE,
        SLEEP_TIMER_30,
        RESTART_APP,
    }

    private val _widgetTintOpacity = MutableStateFlow(prefs.getFloat(KEY_WIDGET_TINT_OPACITY, 0.22f))
    val widgetTintOpacity: StateFlow<Float> = _widgetTintOpacity.asStateFlow()
    fun setWidgetTintOpacity(value: Float) {
        val v = value.coerceIn(0.05f, 0.65f)
        _widgetTintOpacity.value = v
        prefs.edit().putFloat(KEY_WIDGET_TINT_OPACITY, v).apply()
    }

    private val _widgetRimIntensity = MutableStateFlow(prefs.getFloat(KEY_WIDGET_RIM_INTENSITY, 1.15f))
    val widgetRimIntensity: StateFlow<Float> = _widgetRimIntensity.asStateFlow()
    fun setWidgetRimIntensity(value: Float) {
        val v = value.coerceIn(0f, 1.6f)
        _widgetRimIntensity.value = v
        prefs.edit().putFloat(KEY_WIDGET_RIM_INTENSITY, v).apply()
    }

    private val _widgetDispersion = MutableStateFlow(prefs.getFloat(KEY_WIDGET_DISPERSION, 1.2f))
    val widgetDispersion: StateFlow<Float> = _widgetDispersion.asStateFlow()
    fun setWidgetDispersion(value: Float) {
        val v = value.coerceIn(0f, 2.0f)
        _widgetDispersion.value = v
        prefs.edit().putFloat(KEY_WIDGET_DISPERSION, v).apply()
    }

    private val _widgetCornerRadiusDp = MutableStateFlow(prefs.getFloat(KEY_WIDGET_CORNER_DP, 28f))
    val widgetCornerRadiusDp: StateFlow<Float> = _widgetCornerRadiusDp.asStateFlow()
    fun setWidgetCornerRadiusDp(value: Float) {
        val v = value.coerceIn(14f, 36f)
        _widgetCornerRadiusDp.value = v
        prefs.edit().putFloat(KEY_WIDGET_CORNER_DP, v).apply()
    }

    private val _widgetTextScale = MutableStateFlow(prefs.getFloat(KEY_WIDGET_TEXT_SCALE, 1.0f))
    val widgetTextScale: StateFlow<Float> = _widgetTextScale.asStateFlow()
    fun setWidgetTextScale(value: Float) {
        val v = value.coerceIn(0.65f, 1.45f)
        _widgetTextScale.value = v
        prefs.edit().putFloat(KEY_WIDGET_TEXT_SCALE, v).apply()
    }

    private val _widgetShowLyrics = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_LYRICS, true))
    val widgetShowLyrics: StateFlow<Boolean> = _widgetShowLyrics.asStateFlow()
    fun setWidgetShowLyrics(value: Boolean) {
        _widgetShowLyrics.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_LYRICS, value).apply()
    }

    private val _widgetLyricGlow = MutableStateFlow(prefs.getFloat(KEY_WIDGET_LYRIC_GLOW, 1.15f))
    val widgetLyricGlow: StateFlow<Float> = _widgetLyricGlow.asStateFlow()
    fun setWidgetLyricGlow(value: Float) {
        val v = value.coerceIn(0f, 2.0f)
        _widgetLyricGlow.value = v
        prefs.edit().putFloat(KEY_WIDGET_LYRIC_GLOW, v).apply()
    }

    private val _widgetLyricAnimate = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_LYRIC_ANIMATE, true))
    val widgetLyricAnimate: StateFlow<Boolean> = _widgetLyricAnimate.asStateFlow()
    fun setWidgetLyricAnimate(value: Boolean) {
        _widgetLyricAnimate.value = value
        prefs.edit().putBoolean(KEY_WIDGET_LYRIC_ANIMATE, value).apply()
    }

    private val _widgetLyricColorMode = MutableStateFlow(
        WidgetLyricColorMode.entries.firstOrNull { it.name == prefs.getString(KEY_WIDGET_LYRIC_COLOR_MODE, null) }
            ?: WidgetLyricColorMode.APP,
    )
    val widgetLyricColorMode: StateFlow<WidgetLyricColorMode> = _widgetLyricColorMode.asStateFlow()
    fun setWidgetLyricColorMode(value: WidgetLyricColorMode) {
        _widgetLyricColorMode.value = value
        prefs.edit().putString(KEY_WIDGET_LYRIC_COLOR_MODE, value.name).apply()
    }

    private val _widgetLyricCustomColor = MutableStateFlow(
        prefs.getInt(KEY_WIDGET_LYRIC_CUSTOM_COLOR, DEFAULT_LYRICS_CUSTOM_COLOR),
    )
    val widgetLyricCustomColor: StateFlow<Int> = _widgetLyricCustomColor.asStateFlow()
    fun setWidgetLyricCustomColor(argb: Int) {
        val opaque = argb or 0xFF000000.toInt()
        _widgetLyricCustomColor.value = opaque
        prefs.edit().putInt(KEY_WIDGET_LYRIC_CUSTOM_COLOR, opaque).apply()
    }

    private val _widgetShowProgress = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_PROGRESS, true))
    val widgetShowProgress: StateFlow<Boolean> = _widgetShowProgress.asStateFlow()
    fun setWidgetShowProgress(value: Boolean) {
        _widgetShowProgress.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_PROGRESS, value).apply()
    }

    private val _widgetShowCover = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_COVER, true))
    val widgetShowCover: StateFlow<Boolean> = _widgetShowCover.asStateFlow()
    fun setWidgetShowCover(value: Boolean) {
        _widgetShowCover.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_COVER, value).apply()
    }

    private val _widgetButtonCircles = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_BUTTON_CIRCLES, true))
    val widgetButtonCircles: StateFlow<Boolean> = _widgetButtonCircles.asStateFlow()
    fun setWidgetButtonCircles(value: Boolean) {
        _widgetButtonCircles.value = value
        prefs.edit().putBoolean(KEY_WIDGET_BUTTON_CIRCLES, value).apply()
    }

    private val _widgetShowShuffle = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_SHUFFLE, true))
    val widgetShowShuffle: StateFlow<Boolean> = _widgetShowShuffle.asStateFlow()
    fun setWidgetShowShuffle(value: Boolean) {
        _widgetShowShuffle.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_SHUFFLE, value).apply()
    }

    private val _widgetShowSkip = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_SKIP, true))
    val widgetShowSkip: StateFlow<Boolean> = _widgetShowSkip.asStateFlow()
    fun setWidgetShowSkip(value: Boolean) {
        _widgetShowSkip.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_SKIP, value).apply()
    }

    private val _widgetShowOpenLyrics = MutableStateFlow(prefs.getBoolean(KEY_WIDGET_SHOW_OPEN_LYRICS, true))
    val widgetShowOpenLyrics: StateFlow<Boolean> = _widgetShowOpenLyrics.asStateFlow()
    fun setWidgetShowOpenLyrics(value: Boolean) {
        _widgetShowOpenLyrics.value = value
        prefs.edit().putBoolean(KEY_WIDGET_SHOW_OPEN_LYRICS, value).apply()
    }

    private val _widgetButtonPlacement = MutableStateFlow(
        WidgetButtonPlacement.entries.firstOrNull { it.name == prefs.getString(KEY_WIDGET_BUTTON_PLACEMENT, null) }
            ?: WidgetButtonPlacement.ROW,
    )
    val widgetButtonPlacement: StateFlow<WidgetButtonPlacement> = _widgetButtonPlacement.asStateFlow()
    fun setWidgetButtonPlacement(value: WidgetButtonPlacement) {
        _widgetButtonPlacement.value = value
        prefs.edit().putString(KEY_WIDGET_BUTTON_PLACEMENT, value.name).apply()
    }

    fun resetWidgetSettings() {
        setWidgetTintOpacity(0.22f)
        setWidgetRimIntensity(1.15f)
        setWidgetDispersion(1.2f)
        setWidgetCornerRadiusDp(28f)
        setWidgetTextScale(1.0f)
        setWidgetShowLyrics(true)
        setWidgetLyricGlow(1.15f)
        setWidgetLyricAnimate(true)
        setWidgetLyricColorMode(WidgetLyricColorMode.APP)
        setWidgetLyricCustomColor(DEFAULT_LYRICS_CUSTOM_COLOR)
        setWidgetShowProgress(true)
        setWidgetShowCover(true)
        setWidgetButtonCircles(true)
        setWidgetShowShuffle(true)
        setWidgetShowSkip(true)
        setWidgetShowOpenLyrics(true)
        setWidgetButtonPlacement(WidgetButtonPlacement.ROW)
    }

    private val _homeLogoTapAction = MutableStateFlow(
        HomeLogoTapAction.entries.firstOrNull { it.name == prefs.getString(KEY_HOME_LOGO_ACTION, null) }
            ?: HomeLogoTapAction.REFRESH,
    )
    val homeLogoTapAction: StateFlow<HomeLogoTapAction> = _homeLogoTapAction.asStateFlow()
    fun setHomeLogoTapAction(value: HomeLogoTapAction) {
        _homeLogoTapAction.value = value
        prefs.edit().putString(KEY_HOME_LOGO_ACTION, value.name).apply()
    }

    private val _homeLogoPlaylistUri = MutableStateFlow(prefs.getString(KEY_HOME_LOGO_PLAYLIST_URI, null))
    val homeLogoPlaylistUri: StateFlow<String?> = _homeLogoPlaylistUri.asStateFlow()

    private val _homeLogoPlaylistName = MutableStateFlow(prefs.getString(KEY_HOME_LOGO_PLAYLIST_NAME, null))
    val homeLogoPlaylistName: StateFlow<String?> = _homeLogoPlaylistName.asStateFlow()

    fun setHomeLogoPlaylist(uri: String, name: String) {
        _homeLogoPlaylistUri.value = uri
        _homeLogoPlaylistName.value = name
        prefs.edit()
            .putString(KEY_HOME_LOGO_PLAYLIST_URI, uri)
            .putString(KEY_HOME_LOGO_PLAYLIST_NAME, name)
            .apply()
    }

    /** Reorderable sections shown on the Home screen. */
    enum class HomeSection {
        PLAY_AGAIN,
        SHELVES,
        ON_REPEAT,
        JUMP_BACK_IN,
        YOUR_PLAYLISTS,
        NEW_RELEASES,
        FROM_YOUR_ARTISTS,
        TOP_ARTISTS,
        ALL_TIME_FAVOURITES;

        companion object {
            val DEFAULT_ORDER: List<HomeSection> = listOf(
                PLAY_AGAIN,
                SHELVES,
                ON_REPEAT,
                JUMP_BACK_IN,
                YOUR_PLAYLISTS,
                NEW_RELEASES,
                FROM_YOUR_ARTISTS,
                TOP_ARTISTS,
                ALL_TIME_FAVOURITES,
            )

            fun parse(raw: String?): List<HomeSection> {
                if (raw.isNullOrBlank()) return DEFAULT_ORDER
                val parsed = raw.split(',')
                    .mapNotNull { token -> entries.firstOrNull { it.name == token.trim() } }
                    .distinct()
                val missing = DEFAULT_ORDER.filter { it !in parsed }
                return parsed + missing
            }
        }
    }

    private val _homeSectionOrder = MutableStateFlow(
        HomeSection.parse(prefs.getString(KEY_HOME_SECTION_ORDER, null)),
    )
    val homeSectionOrder: StateFlow<List<HomeSection>> = _homeSectionOrder.asStateFlow()

    fun setHomeSectionOrder(order: List<HomeSection>) {
        val normalized = (order.distinct() + HomeSection.DEFAULT_ORDER.filter { it !in order })
        _homeSectionOrder.value = normalized
        prefs.edit().putString(KEY_HOME_SECTION_ORDER, normalized.joinToString(",") { it.name }).apply()
    }

    fun moveHomeSection(section: HomeSection, delta: Int) {
        val current = _homeSectionOrder.value.toMutableList()
        val from = current.indexOf(section)
        if (from == -1) return
        val to = (from + delta).coerceIn(0, current.lastIndex)
        if (to == from) return
        current.removeAt(from)
        current.add(to, section)
        setHomeSectionOrder(current)
    }

    fun resetHomeSectionOrder() = setHomeSectionOrder(HomeSection.DEFAULT_ORDER)

    private val _blockedTrackUris = MutableStateFlow(
        prefs.getStringSet(KEY_BLOCKED_TRACKS, emptySet()).orEmpty().toSet(),
    )
    val blockedTrackUris: StateFlow<Set<String>> = _blockedTrackUris.asStateFlow()

    fun isTrackBlocked(uri: String?): Boolean = uri != null && uri in _blockedTrackUris.value

    /** Adds or removes a track from the "Don't show this song again" blocklist; returns true if now blocked. */
    fun toggleBlockedTrack(uri: String): Boolean {
        val next = _blockedTrackUris.value.toMutableSet()
        val added = if (uri in next) {
            next.remove(uri)
            false
        } else {
            next.add(uri)
            true
        }
        val frozen = next.toSet()
        _blockedTrackUris.value = frozen
        prefs.edit().putStringSet(KEY_BLOCKED_TRACKS, frozen).apply()
        return added
    }

    private val _excludedTasteUris = MutableStateFlow(
        prefs.getStringSet(KEY_EXCLUDED_TASTE_TRACKS, emptySet()).orEmpty().toSet(),
    )
    val excludedTasteUris: StateFlow<Set<String>> = _excludedTasteUris.asStateFlow()

    fun isTasteExcluded(uri: String?): Boolean = uri != null && uri in _excludedTasteUris.value

    /** Adds or removes a track from the taste profile exclusion list; returns true if now excluded. */
    fun toggleExcludedTaste(uri: String): Boolean {
        val next = _excludedTasteUris.value.toMutableSet()
        val added = if (uri in next) {
            next.remove(uri)
            false
        } else {
            next.add(uri)
            true
        }
        val frozen = next.toSet()
        _excludedTasteUris.value = frozen
        prefs.edit().putStringSet(KEY_EXCLUDED_TASTE_TRACKS, frozen).apply()
        return added
    }

    /** How YouTube Music's sound is chosen; see [youtubeQuality]. */
    enum class YouTubeQuality { AUTO, HIGH, LOW }

    private val _youtubeQuality = MutableStateFlow(
        YouTubeQuality.entries.firstOrNull { it.name == prefs.getString(KEY_YOUTUBE_QUALITY, null) } ?: YouTubeQuality.AUTO,
    )

    /**
     * The stream YouTube Music plays from: the highest rate, the lowest, or
     * the highest on Wi-Fi and the lowest on a metered connection. Read when a
     * track is resolved, so a change applies from the next one.
     */
    val youtubeQuality: StateFlow<YouTubeQuality> = _youtubeQuality.asStateFlow()

    fun setYoutubeQuality(value: YouTubeQuality) {
        _youtubeQuality.value = value
        prefs.edit().putString(KEY_YOUTUBE_QUALITY, value.name).apply()
    }

    private val _systemFont = MutableStateFlow(prefs.getBoolean(KEY_SYSTEM_FONT, false))

    /**
     * The phone's own typeface instead of Inter.
     *
     * Asked for by listeners whose phones set a face of their own (HyperOS,
     * One UI), next to which the app's thinner type read as out of place.
     */
    val systemFont: StateFlow<Boolean> = _systemFont.asStateFlow()

    fun setSystemFont(value: Boolean) {
        _systemFont.value = value
        prefs.edit().putBoolean(KEY_SYSTEM_FONT, value).apply()
    }

    /** Light, dark, or whichever the phone is set to; see [themeMode]. */
    enum class ThemeMode { SYSTEM, LIGHT, DARK }

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME_MODE, null) } ?: ThemeMode.SYSTEM,
    )

    /**
     * The app's own light or dark, independent of the phone's.
     *
     * Asked for by listeners who keep the phone light and want the app dark,
     * and the other way round. The phone's setting is the default, as it was
     * before this existed.
     */
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(value: ThemeMode) {
        _themeMode.value = value
        prefs.edit().putString(KEY_THEME_MODE, value.name).apply()
    }

    private val _pureBlack = MutableStateFlow(prefs.getBoolean(KEY_PURE_BLACK, false))

    /**
     * Pages on true black in the dark theme, rather than the near-black they
     * are otherwise (#139): on an OLED screen black is the pixel switched off.
     */
    val pureBlack: StateFlow<Boolean> = _pureBlack.asStateFlow()

    fun setPureBlack(value: Boolean) {
        _pureBlack.value = value
        prefs.edit().putBoolean(KEY_PURE_BLACK, value).apply()
    }

    private val _serifArtistNames = MutableStateFlow(prefs.getBoolean(KEY_SERIF_ARTIST_NAMES, true))

    /**
     * An artist page without a drawn logo sets the name in Instrument Serif.
     * Off, it takes the app's own face: the serif does not suit every artist.
     */
    val serifArtistNames: StateFlow<Boolean> = _serifArtistNames.asStateFlow()

    fun setSerifArtistNames(value: Boolean) {
        _serifArtistNames.value = value
        prefs.edit().putBoolean(KEY_SERIF_ARTIST_NAMES, value).apply()
    }

    private val _lyricsFolder = MutableStateFlow(prefs.getString(KEY_LYRICS_FOLDER, null).orEmpty())

    /**
     * The music folder the listener gave access to, as a tree URI, or blank:
     * how `.lrc` files beside their songs are read from Android 13 on, where
     * the audio permission no longer reaches them. See LocalLyrics.
     */
    val lyricsFolder: StateFlow<String> = _lyricsFolder.asStateFlow()

    fun setLyricsFolder(value: String) {
        _lyricsFolder.value = value
        prefs.edit().putString(KEY_LYRICS_FOLDER, value).apply()
    }

    private val _lyricsOffsets = MutableStateFlow(
        prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith(KEY_LYRICS_OFFSET_PREFIX) && value is Int) {
                key.removePrefix(KEY_LYRICS_OFFSET_PREFIX) to value
            } else {
                null
            }
        }.toMap(),
    )

    /**
     * How late the words are shown, in milliseconds, by the output the sound
     * goes to (#143). Headphones over Bluetooth play the sound a moment after
     * the player has it, and how long a moment depends on the headphones; the
     * phone's speaker needs nothing. Absent means none.
     */
    val lyricsOffsets: StateFlow<Map<String, Int>> = _lyricsOffsets.asStateFlow()

    fun setLyricsOffset(output: String, ms: Int) {
        _lyricsOffsets.value = if (ms == 0) _lyricsOffsets.value - output else _lyricsOffsets.value + (output to ms)
        prefs.edit().apply {
            if (ms == 0) remove(KEY_LYRICS_OFFSET_PREFIX + output) else putInt(KEY_LYRICS_OFFSET_PREFIX + output, ms)
        }.apply()
    }

    /** Where the moving covers come from; see [animatedCoverSource]. */
    enum class CoverSource { SPOTIFY, APPLE_MUSIC }

    private val _animatedCoverSource = MutableStateFlow(
        CoverSource.entries.firstOrNull { it.name == prefs.getString(KEY_COVER_SOURCE, null) } ?: CoverSource.SPOTIFY,
    )

    /**
     * Which catalogue's moving covers are shown: Spotify's Canvas clips or
     * Apple Music's animated artwork. One or the other, so turning Canvas
     * off no longer left some records moving anyway, as Apple's motion did
     * whenever there was no clip.
     */
    val animatedCoverSource: StateFlow<CoverSource> = _animatedCoverSource.asStateFlow()

    fun setAnimatedCoverSource(value: CoverSource) {
        _animatedCoverSource.value = value
        prefs.edit().putString(KEY_COVER_SOURCE, value.name).apply()
    }

    private val _keepPlayingOnClose = MutableStateFlow(prefs.getBoolean(KEY_KEEP_PLAYING, false))

    /**
     * Whether the music survives the app being swiped out of the recents.
     *
     * Off by default, and deliberately: a player that goes on after the app has
     * been dismissed is a player the gesture did not reach, and the shade is
     * then the only way to stop it. But the same gesture is easy to make by
     * accident, and losing the song for it is worse for the people who asked
     * (#27) — so it is a choice rather than a rule.
     */
    val keepPlayingOnClose: StateFlow<Boolean> = _keepPlayingOnClose.asStateFlow()

    fun setKeepPlayingOnClose(value: Boolean) {
        _keepPlayingOnClose.value = value
        prefs.edit().putBoolean(KEY_KEEP_PLAYING, value).apply()
    }

    private val _normalisationDb = MutableStateFlow(prefs.getInt(KEY_NORMALISATION_DB, Normalisation.DEFAULT_DB))

    /**
     * How loud songs are brought to: decibels over Spotify's own target
     * (-14 LUFS), the same on both engines, or [Normalisation.OFF] for each
     * song as it was mastered, one loud and the next quiet.
     */
    val normalisationDb: StateFlow<Int> = _normalisationDb.asStateFlow()

    fun setNormalisationDb(value: Int) {
        _normalisationDb.value = value
        prefs.edit().putInt(KEY_NORMALISATION_DB, value).apply()
    }

    private val _pauseForOtherApps = MutableStateFlow(prefs.getBoolean(KEY_PAUSE_FOR_OTHER_APPS, true))

    /**
     * Whether Spotify's music stops when another app takes over the sound.
     *
     * On by default: that is what Android asks of a player, and what a video
     * or a voice message started on top of the music expects. But on some
     * phones something takes the sound for a moment and gives no sign of it,
     * and the music pauses several times an hour for no reason the listener
     * can see (#121). Off, the music goes on.
     */
    val pauseForOtherApps: StateFlow<Boolean> = _pauseForOtherApps.asStateFlow()

    fun setPauseForOtherApps(value: Boolean) {
        _pauseForOtherApps.value = value
        prefs.edit().putBoolean(KEY_PAUSE_FOR_OTHER_APPS, value).apply()
    }

    private val _sponsorBlock = MutableStateFlow(prefs.getBoolean(KEY_SPONSOR_BLOCK, true))

    /**
     * Whether the non-music parts of a YouTube track are skipped; see
     * SponsorBlock. On to begin with: nobody opens a music app for the sketch
     * at the start of a music video.
     */
    val sponsorBlock: StateFlow<Boolean> = _sponsorBlock.asStateFlow()

    fun setSponsorBlock(value: Boolean) {
        _sponsorBlock.value = value
        prefs.edit().putBoolean(KEY_SPONSOR_BLOCK, value).apply()
    }

    private val _autoplayInfinite = MutableStateFlow(prefs.getBoolean(KEY_AUTOPLAY_INFINITE, false))

    /** Whether playback automatically appends similar tracks when reaching queue end. */
    val autoplayInfinite: StateFlow<Boolean> = _autoplayInfinite.asStateFlow()

    fun setAutoplayInfinite(value: Boolean) {
        _autoplayInfinite.value = value
        prefs.edit().putBoolean(KEY_AUTOPLAY_INFINITE, value).apply()
    }

    private val _spotifyDj = MutableStateFlow(prefs.getBoolean(KEY_SPOTIFY_DJ, true))

    /**
     * Whether Spotify's DJ is offered: shown among the playlists, and played
     * with its lines when opened. Off, it is kept out of sight as before.
     */
    val spotifyDj: StateFlow<Boolean> = _spotifyDj.asStateFlow()

    fun setSpotifyDj(value: Boolean) {
        _spotifyDj.value = value
        prefs.edit().putBoolean(KEY_SPOTIFY_DJ, value).apply()
    }

    private val _skipFade = MutableStateFlow(prefs.getBoolean(KEY_SKIP_FADE, true))

    /**
     * Whether a track the listener changes away from is dissolved into the one
     * they asked for, rather than cut off.
     *
     * On by default, and short: see SKIP_FADE_MS. Apart from the crossfade,
     * which is what the end of a track sounds like when it runs out on its own.
     */
    val skipFade: StateFlow<Boolean> = _skipFade.asStateFlow()

    fun setSkipFade(value: Boolean) {
        _skipFade.value = value
        prefs.edit().putBoolean(KEY_SKIP_FADE, value).apply()
        runCatching {
            dev.lelonio.square.nativecore.NativeBridge.setSkipFade(skipFadeMs())
        }
        runCatching { dev.lelonio.square.playback.soloist.SoloistEngine.writeDissolves(appContext) }
    }

    /** What the engine and the other source are told, in milliseconds. */
    fun skipFadeMs(): Int = if (_skipFade.value) SKIP_FADE_MS else 0

    private val _trimSilence = MutableStateFlow(prefs.getBoolean(KEY_TRIM_SILENCE, true))

    /** Whether trailing silence triggers early crossfade. */
    val trimSilence: StateFlow<Boolean> = _trimSilence.asStateFlow()

    fun setTrimSilence(value: Boolean) {
        _trimSilence.value = value
        prefs.edit().putBoolean(KEY_TRIM_SILENCE, value).apply()
        runCatching {
            dev.lelonio.square.nativecore.NativeBridge.setTrimSilence(value)
        }
    }

    /**
     * Whether the player was open when the app was last left.
     *
     * Read straight rather than as a flow: the answer decides what the *first*
     * composed frame is, so it has to be available before anything is drawn. A
     * value that arrives a moment later is what produced the flash of the home
     * page this replaced.
     */
    fun playerWasOpen(): Boolean = prefs.getBoolean(KEY_PLAYER_OPEN, false)

    fun setPlayerOpen(value: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER_OPEN, value).apply()
    }

    private val _backend = MutableStateFlow(
        runCatching { dev.lelonio.square.backend.BackendId.valueOf(prefs.getString(KEY_BACKEND, null) ?: "") }
            .getOrDefault(dev.lelonio.square.backend.BackendId.SPOTIFY),
    )

    /** Which [dev.lelonio.square.backend.MusicBackend] the app plays through. */
    val backend: StateFlow<dev.lelonio.square.backend.BackendId> = _backend.asStateFlow()

    fun setBackend(value: dev.lelonio.square.backend.BackendId) {
        _backend.value = value
        _backendChosen.value = true
        prefs.edit().putString(KEY_BACKEND, value.name).apply()
    }

    private val _backendChosen = MutableStateFlow(prefs.contains(KEY_BACKEND))

    /**
     * Whether the user has ever picked a source.
     *
     * Separate from [backend] having a value: that one defaults to Spotify so
     * the rest of the app never has to handle "none", while this stays false
     * until the choice was actually made. It is what puts the picker in front
     * of a fresh install — and only once.
     */
    val backendChosen: StateFlow<Boolean> = _backendChosen.asStateFlow()

    /** When GitHub was last asked about a newer release. See [UpdateChecker]. */
    /**
     * The account's name and picture, as they were last read.
     *
     * Kept because they are the one part of the library that has nothing to do
     * with the network and was being fetched anyway: offline the header used to
     * go blank, which reads as being signed out of an app that is doing exactly
     * what it was asked to. The picture is a URL, and the copy of it saved
     * beside the downloads is what Artwork actually draws; see DownloadExtras.
     */
    fun profile(): Pair<String, String?> =
        prefs.getString(KEY_PROFILE_NAME, null).orEmpty() to prefs.getString(KEY_PROFILE_ART, null)

    fun setProfile(name: String, artworkUrl: String?) {
        prefs.edit()
            .putString(KEY_PROFILE_NAME, name)
            .putString(KEY_PROFILE_ART, artworkUrl)
            .apply()
    }

    fun lastUpdateCheck(): Long = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun setLastUpdateCheck(value: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()
    }

    /**
     * The version the user has already been told about and dismissed.
     *
     * One version rather than a set: releases only move forward, so a newer one
     * than the dismissed one is news again, and an older one cannot appear.
     */
    fun skippedUpdate(): String? = prefs.getString(KEY_SKIPPED_UPDATE, null)

    fun setSkippedUpdate(value: String) {
        prefs.edit().putString(KEY_SKIPPED_UPDATE, value).apply()
    }

    /** The account's country code, saved from the Spotify profile. */
    val userCountry: String?
        get() = prefs.getString(KEY_USER_COUNTRY, null)

    fun setUserCountry(value: String?) {
        if (value.isNullOrBlank()) {
            prefs.edit().remove(KEY_USER_COUNTRY).apply()
        } else {
            prefs.edit().putString(KEY_USER_COUNTRY, value).apply()
        }
    }

    private companion object {
        const val FILE_NAME = "square_preferences"
        const val KEY_TRACK_SORT = "track_sort"
        const val KEY_TRACK_DESC = "track_sort_descending"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_ONBOARDED = "onboarded"
        const val KEY_CANVAS = "canvas_enabled"
        const val KEY_COVER_SOURCE = "animated_cover_source"
        const val KEY_SYSTEM_FONT = "system_font"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_YOUTUBE_QUALITY = "youtube_quality"
        const val KEY_LYRICS_STYLE = "lyrics_style"
        const val KEY_LYRICS_SYNC_MODE = "lyrics_sync_mode"
        const val KEY_LYRICS_MULTI_ACTIVE = "lyrics_multi_active"
        const val KEY_LYRICS_IN_NOTIFICATION = "lyrics_in_notification"
        const val KEY_ADAPTIVE_PLAYBACK = "adaptive_playback"
        const val KEY_LYRICS_INACTIVE_BLUR = "lyrics_inactive_blur"
        const val KEY_LYRICS_GLOW_INTENSITY = "lyrics_glow_intensity"
        const val KEY_LYRICS_GLOW_RADIUS = "lyrics_glow_radius"
        const val KEY_LYRICS_JUMP_STRENGTH = "lyrics_jump_strength"
        const val KEY_LYRICS_SIZE = "lyrics_size_v2"
        const val KEY_LYRICS_COLOR_MODE = "lyrics_color_mode"
        const val KEY_LYRICS_CUSTOM_COLOR = "lyrics_custom_color"
        const val DEFAULT_LYRICS_CUSTOM_COLOR = 0xFF7DD3FC.toInt()
        const val KEY_WIDGET_TINT_OPACITY = "widget_lg_tint_opacity"
        const val KEY_WIDGET_RIM_INTENSITY = "widget_lg_rim_intensity"
        const val KEY_WIDGET_DISPERSION = "widget_lg_dispersion"
        const val KEY_WIDGET_CORNER_DP = "widget_lg_corner_dp"
        const val KEY_WIDGET_TEXT_SCALE = "widget_lg_text_scale"
        const val KEY_WIDGET_SHOW_LYRICS = "widget_lg_show_lyrics"
        const val KEY_WIDGET_LYRIC_GLOW = "widget_lg_lyric_glow"
        const val KEY_WIDGET_LYRIC_ANIMATE = "widget_lg_lyric_animate"
        const val KEY_WIDGET_LYRIC_COLOR_MODE = "widget_lg_lyric_color_mode"
        const val KEY_WIDGET_LYRIC_CUSTOM_COLOR = "widget_lg_lyric_custom_color"
        const val KEY_WIDGET_SHOW_PROGRESS = "widget_lg_show_progress"
        const val KEY_WIDGET_SHOW_COVER = "widget_lg_show_cover"
        const val KEY_WIDGET_BUTTON_CIRCLES = "widget_lg_button_circles"
        const val KEY_WIDGET_SHOW_SHUFFLE = "widget_lg_show_shuffle"
        const val KEY_WIDGET_SHOW_SKIP = "widget_lg_show_skip"
        const val KEY_WIDGET_SHOW_OPEN_LYRICS = "widget_lg_show_open_lyrics"
        const val KEY_WIDGET_BUTTON_PLACEMENT = "widget_lg_button_placement"
        const val KEY_HOME_LOGO_ACTION = "home_logo_tap6_action"
        const val KEY_HOME_LOGO_PLAYLIST_URI = "home_logo_tap6_playlist_uri"
        const val KEY_HOME_LOGO_PLAYLIST_NAME = "home_logo_tap6_playlist_name"
        const val KEY_HOME_SECTION_ORDER = "home_section_order"
        const val KEY_BLOCKED_TRACKS = "blocked_track_uris"
        const val KEY_EXCLUDED_TASTE_TRACKS = "excluded_taste_track_uris"
        const val KEY_PURE_BLACK = "pure_black"
        const val KEY_SERIF_ARTIST_NAMES = "serif_artist_names"
        const val KEY_LYRICS_FOLDER = "lyrics_folder"
        const val KEY_LYRICS_OFFSET_PREFIX = "lyrics_offset:"
        const val KEY_SPICY_LYRICS = "spicy_lyrics_key"
        const val KEY_PREFERRED_LYRICS = "preferred_lyrics_source"
        const val KEY_KEEP_PLAYING = "keep_playing_on_close"
        const val KEY_PAUSE_FOR_OTHER_APPS = "pause_for_other_apps"
        const val KEY_NORMALISATION_DB = "normalisation_db"
        const val KEY_SPONSOR_BLOCK = "sponsor_block"
        const val KEY_AUTOPLAY_INFINITE = "autoplay_infinite"
        const val KEY_SPOTIFY_DJ = "spotify_dj"
        const val KEY_TRIM_SILENCE = "trim_silence"
        const val KEY_SKIP_FADE = "skip_fade"
        const val KEY_PLAYER_OPEN = "player_open"
        const val KEY_BACKEND = "backend"
        const val KEY_PROFILE_NAME = "profile_name"
        const val KEY_PROFILE_ART = "profile_art"
        const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        const val KEY_SKIPPED_UPDATE = "skipped_update"
        const val KEY_USER_COUNTRY = "user_country"
    }
}

/**
 * How long a track the listener changes away from takes to go, and the one
 * they asked for to arrive, in milliseconds.
 *
 * A second: long enough to be a dissolve rather than a cut, short enough that
 * the song somebody just chose is not kept waiting for it.
 */
const val SKIP_FADE_MS = 1_000

/** The normalisation amounts; see PreferencesStore.normalisationDb. */
object Normalisation {
    /** No normalisation. */
    const val OFF = -100

    /** Five over Spotify's target: what librespot always played at. */
    const val DEFAULT_DB = 5

    /** The amounts offered: off, quiet, Spotify's normal, loud, louder. */
    val STEPS = listOf(OFF, -5, 0, 3, 5)
}
