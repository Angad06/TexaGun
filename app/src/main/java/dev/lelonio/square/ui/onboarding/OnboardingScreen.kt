package dev.lelonio.square.ui.onboarding

import dev.lelonio.square.ui.glass.pressable
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.Circle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateContentSize
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.ArrowUpRight
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.SpotifyLogo
import com.adamglin.phosphoricons.regular.Code
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.Key
import com.adamglin.phosphoricons.regular.Waveform
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.Devices
import dev.lelonio.square.R
import dev.lelonio.square.data.AppLanguages
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.AppGlyph
import dev.lelonio.square.ui.components.FilterChip
import dev.lelonio.square.ui.components.SquareWordmark
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim

/**
 * What a new install has to be told before it can play anything.
 *
 * Signing in is all Spotify needs: everything Square reads and changes goes
 * through Spotify's own services, as its apps use them, with the session that
 * signing in opens. The application of one's own on Spotify's developer
 * dashboard this guide used to walk through, for the Web API, is now only a
 * fallback, offered in the settings to whoever wants it. Then the player:
 * librespot, ready as it is, or Soloist and its few steps.
 *
 * Shown once, over everything, on the first run. It can be left at any point,
 * and it stays reachable from the settings afterwards. Drawn in ink on the
 * page's ground; see SetupPieces for why.
 */
@Composable
fun OnboardingScreen(
    state: MainViewModel.UiState,
    onLogIn: () -> Unit,
    /** The chosen language tag, empty for the phone's own. */
    language: String,
    onLanguage: (String) -> Unit,
    onFinish: () -> Unit,
    /** Optional personal Spotify Web API state & callbacks for steps 2 & 3. */
    webApi: MainViewModel.WebApiState = MainViewModel.WebApiState(),
    onClientIdChange: (String) -> Unit = {},
    onConnectWebApi: () -> Unit = {},
    /** Opened from the settings: back from its first page closes it, not the app. */
    fromSettings: Boolean = false,
) {
    var step by remember { mutableIntStateOf(0) }
    // Back is a step back, as the arrow at the top is. Left to what is behind,
    // it went back there, unseen, while this stayed where it was.
    androidx.activity.compose.BackHandler(enabled = step > 0 || fromSettings) {
        if (step > 0) step-- else onFinish()
    }
    // The engine page only where Soloist runs (arm64).
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = remember(context) { context.applicationContext as? dev.lelonio.square.SquareApplication }
    val engine = remember { dev.lelonio.square.playback.soloist.SoloistRuntime.isSupported(context) }
    val soloist = dev.lelonio.square.ui.settings.rememberSoloistSetup()
    val hasSpotifySession = remember(state, soloist.signedIn) {
        app?.let { runCatching { it.tokenStore.isLoggedIn }.getOrDefault(false) } == true
    }
    val loggedIn = state is MainViewModel.UiState.Ready || hasSpotifySession || soloist.signedIn
    // Soloist chosen: its three steps follow the choice, one page each.
    val pages = buildList {
        add(Page.WELCOME)
        add(Page.LOG_IN)
        add(Page.CREATE_KEY)
        add(Page.PASTE_KEY)
        if (engine) {
            add(Page.ENGINE)
            if (soloist.chosen) { add(Page.SOLOIST_KEY); add(Page.SOLOIST_DOWNLOAD); add(Page.SOLOIST_SIGN_IN) }
        }
        add(Page.DONE)
    }
    val last = pages.lastIndex
    val current = pages[step.coerceIn(0, last)]
    // A Soloist step moves on once it is done; until then the way on waits.
    val stepDone = soloistStepDone(current, soloist)
    val skipKeySteps: () -> Unit = {
        val afterKey = pages.indexOf(Page.PASTE_KEY).let { if (it >= 0) (it + 1).coerceAtMost(last) else (step + 1).coerceAtMost(last) }
        step = afterKey
    }

    SetupScaffold(
        top = {
            if (step > 0) {
                RoundButton(PhosphorIcons.Regular.ArrowLeft, stringResource(R.string.back)) { step-- }
            }
            Spacer(Modifier.weight(1f))
            QuietButton(
                stringResource(if (step == last) R.string.close else R.string.skip),
                onClick = onFinish,
            )
        },
        primary = {
            PrimaryButton(
                stringResource(if (step == last) R.string.onboarding_start else R.string.next_step),
                enabled = stepDone,
                onClick = { if (step == last) onFinish() else step++ },
            )
        },
        progress = step to pages.size,
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState > initialState
                val width = { w: Int -> if (forward) w / 6 else -w / 6 }
                (slideInHorizontally(tween(280), width) + fadeIn(tween(220, delayMillis = 60)))
                    .togetherWith(slideOutHorizontally(tween(200)) { w -> -width(w) } + fadeOut(tween(120)))
                    .using(androidx.compose.animation.SizeTransform(clip = false))
            },
            label = "onboarding",
            modifier = Modifier.fillMaxWidth(),
        ) { shown ->
            Column(Modifier.fillMaxWidth()) {
                when (pages.getOrElse(shown) { Page.DONE }) {
                    Page.WELCOME -> Welcome(language, onLanguage)
                    Page.LOG_IN -> LogIn(
                        loggedIn = loggedIn,
                        connecting = state is MainViewModel.UiState.Loading || state is MainViewModel.UiState.Connecting,
                        onLogIn = onLogIn,
                    )
                    Page.CREATE_KEY -> CreateKeyStep(
                        redirectUri = webApi.redirectUri,
                        onSkip = skipKeySteps,
                    )
                    Page.PASTE_KEY -> PasteKeyStep(
                        webApi = webApi,
                        onClientIdChange = onClientIdChange,
                        onConnect = onConnectWebApi,
                        onSkip = skipKeySteps,
                    )
                    Page.ENGINE -> Engine(soloist)
                    Page.SOLOIST_KEY -> SoloistKeyStep(soloist)
                    Page.SOLOIST_DOWNLOAD -> SoloistDownloadStep(soloist)
                    Page.SOLOIST_SIGN_IN -> SoloistSignInStep(soloist, onDone = { if (step < last) step++ })
                    Page.DONE -> Done()
                }
            }
        }
    }
}

/** The guide's pages, in order; the Soloist ones only when it is chosen. */
internal enum class Page { WELCOME, LOG_IN, CREATE_KEY, PASTE_KEY, ENGINE, SOLOIST_KEY, SOLOIST_DOWNLOAD, SOLOIST_SIGN_IN, DONE }

/** Whether a Soloist step is done, so the way on opens; any other page always is. */
internal fun soloistStepDone(page: Page, soloist: dev.lelonio.square.ui.settings.SoloistSetupUi): Boolean = when (page) {
    Page.SOLOIST_KEY -> soloist.savedKey.isNotEmpty()
    Page.SOLOIST_DOWNLOAD -> soloist.installed
    Page.SOLOIST_SIGN_IN -> soloist.signedIn
    else -> true
}

@Composable
private fun Welcome(language: String, onLanguage: (String) -> Unit) {
    Spacer(Modifier.height(16.dp))
    AppIcon(size = 76.dp)
    Spacer(Modifier.height(22.dp))
    Text(
        text = "HexaGun",
        style = MaterialTheme.typography.displayLarge,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        color = Ink,
    )
    ProseText(stringResource(R.string.onboarding_welcome_1))
    Note(stringResource(R.string.onboarding_welcome_2))
    LanguageChips(language, LocalSetupBackdrop.current, onLanguage)
}

@Composable
private fun LogIn(
    loggedIn: Boolean,
    connecting: Boolean,
    onLogIn: () -> Unit,
) {
    StepHeader(stringResource(R.string.onboarding_login_title), icon = PhosphorIcons.Fill.SpotifyLogo)
    ProseText(stringResource(R.string.onboarding_login_1))
    Note(stringResource(R.string.onboarding_login_2))

    Spacer(Modifier.height(22.dp))
    if (loggedIn) {
        DoneRow(stringResource(R.string.onboarding_login_done))
    } else {
        SecondaryButton(
            stringResource(R.string.log_in_with_spotify),
            onClick = onLogIn,
            busy = connecting,
        )
    }
}

@Composable
private fun SkipThisStepPill(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(top = 14.dp)
            .height(42.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Color(0xFF2B2945))
            .pressable(onClick = onClick, pressedScale = 0.96f)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Skip this step",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            color = Ink,
        )
    }
}

@Composable
private fun CreateKeyStep(
    redirectUri: String,
    onSkip: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    StepHeader("2. Create your key")
    ProseText("Optional. Search, Home and playlists work without it.")
    SkipThisStepPill(onClick = onSkip)
    ProseText("With a personal key HexaGun can also import your recent plays and show your profile photo and playlist descriptions. It's free and takes a few minutes.")
    Spacer(Modifier.height(14.dp))
    CardButton(
        title = "Open the developer site",
        detail = DASHBOARD_URL.removePrefix("https://"),
        icon = PhosphorIcons.Regular.ArrowUpRight,
        onClick = { openOrCopy(uriHandler, clipboard, context, DASHBOARD_URL) },
    )
    Spacer(Modifier.height(12.dp))
    ListStep(1, "Sign in with the same Spotify account.")
    ListStep(2, "Top right, press \"Create app\".")
    ListStep(3, "App name and App description: anything you like, for instance HexaGun. Website: leave it empty.")
    ListStep(
        index = 4,
        text = "Redirect URI: paste the line below and press \"Add\". Check that it appears in the list under the field, or it is not saved.",
        extra = {
            Row(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF1A1A22))
                    .border(0.75.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .pressable({
                        clipboard.setText(AnnotatedString(redirectUri))
                        android.widget.Toast.makeText(context, redirectUri, android.widget.Toast.LENGTH_SHORT).show()
                    }, pressedScale = 0.98f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = redirectUri,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = PhosphorIcons.Regular.Copy,
                    contentDescription = "Copy",
                    tint = androidx.compose.ui.graphics.Color(0xFF8A89E2),
                    modifier = Modifier.padding(start = 10.dp).size(16.dp),
                )
                Text(
                    text = "Copy",
                    style = MaterialTheme.typography.labelLarge,
                    color = androidx.compose.ui.graphics.Color(0xFF8A89E2),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        },
    )
}

@Composable
private fun PasteKeyStep(
    webApi: MainViewModel.WebApiState,
    onClientIdChange: (String) -> Unit,
    onConnect: () -> Unit,
    onSkip: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    StepHeader("3. Paste the Client ID")
    ProseText("Optional. Search, Home and playlists work without it.")
    SkipThisStepPill(onClick = onSkip)
    ProseText("Paste the Client ID here and press Connect. The browser opens one last time to confirm.")
    Text(
        text = "Use the same Spotify account you use for playback.",
        style = MaterialTheme.typography.bodySmall,
        color = InkDim,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
    )
    CardButton(
        title = "Open the developer site",
        detail = DASHBOARD_URL.removePrefix("https://"),
        icon = PhosphorIcons.Regular.ArrowUpRight,
        onClick = { openOrCopy(uriHandler, clipboard, context, DASHBOARD_URL) },
    )
    Text(
        text = "Client ID",
        style = MaterialTheme.typography.labelLarge,
        color = InkDim,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
    OutlinedTextField(
        value = webApi.clientId,
        onValueChange = onClientIdChange,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ink,
            unfocusedTextColor = Ink,
            focusedContainerColor = androidx.compose.ui.graphics.Color(0xFF1A1A22),
            unfocusedContainerColor = androidx.compose.ui.graphics.Color(0xFF1A1A22),
            focusedBorderColor = androidx.compose.ui.graphics.Color(0xFF8A89E2),
            unfocusedBorderColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f),
            cursorColor = androidx.compose.ui.graphics.Color(0xFF8A89E2),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = "In the browser, choose email instead of \"Continue in the app\".",
        style = MaterialTheme.typography.bodySmall,
        color = InkDim,
        modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
    )
    if (webApi.connected) {
        DoneRow(stringResource(R.string.connected))
    } else {
        SecondaryButton(
            text = "Connect",
            onClick = onConnect,
        )
    }
    Note("If the browser shows an error, go back one step: nearly always the Redirect URI was not added to the list.")
}

/**
 * Spotify's Soloist engine setup (librespot audio playback was removed in 1.4.5).
 */
@Composable
private fun Engine(soloist: dev.lelonio.square.ui.settings.SoloistSetupUi) {
    StepHeader(stringResource(R.string.engine), stringResource(R.string.onboarding_optional), PhosphorIcons.Regular.Waveform)
    ProseText(stringResource(R.string.soloist_key_note))

    Column(
        Modifier.padding(top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        EngineCard(
            title = stringResource(R.string.engine_soloist),
            detail = stringResource(R.string.onboarding_engine_soloist),
            selected = true,
            onClick = { soloist.choose(true) },
        )
    }
}

/** Soloist's steps, one page each, in the guide and from the settings. */
@Composable
internal fun SoloistKeyStep(soloist: dev.lelonio.square.ui.settings.SoloistSetupUi) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var draft by remember(soloist.savedKey) { mutableStateOf(soloist.savedKey) }

    StepHeader(stringResource(R.string.soloist_step_key), stringResource(R.string.onboarding_step_of, 1, 3), PhosphorIcons.Regular.Key)
    ProseText(stringResource(R.string.soloist_key_note))
    CardButton(
        title = stringResource(R.string.soloist_get_key),
        detail = dev.lelonio.square.ui.settings.SOLOIST_KEY_PAGE.removePrefix("https://"),
        icon = PhosphorIcons.Regular.ArrowUpRight,
        onClick = { openOrCopy(uriHandler, clipboard, context, dev.lelonio.square.ui.settings.SOLOIST_KEY_PAGE) },
        modifier = Modifier.padding(top = 18.dp),
    )
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        label = { Text(stringResource(R.string.soloist_key)) },
        singleLine = true,
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        shape = RoundedCornerShape(20.dp),
        colors = guideFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    )
    if (draft.trim() != soloist.savedKey && draft.isNotBlank()) {
        SecondaryButton(
            stringResource(R.string.save),
            onClick = { soloist.saveKey(draft) },
            modifier = Modifier.padding(top = 12.dp),
        )
    } else if (soloist.savedKey.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        DoneRow(stringResource(R.string.onboarding_engine_key_saved))
    }
}

@Composable
internal fun SoloistDownloadStep(soloist: dev.lelonio.square.ui.settings.SoloistSetupUi) {
    // Started on arriving here: the page is the download.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!soloist.installed && soloist.download !is dev.lelonio.square.playback.soloist.SoloistDownload.Progress.Running) {
            soloist.fetch()
        }
    }
    StepHeader(stringResource(R.string.soloist_step_download), stringResource(R.string.onboarding_step_of, 2, 3), PhosphorIcons.Regular.DownloadSimple)
    ProseText(stringResource(R.string.soloist_download_note))
    Column(
        Modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .setupCard()
            .padding(18.dp),
    ) {
        Text(
            dev.lelonio.square.ui.settings.soloistDownloadStatus(soloist),
            style = MaterialTheme.typography.bodyMedium,
            color = if (soloist.download is dev.lelonio.square.playback.soloist.SoloistDownload.Progress.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                Prose
            },
        )
        dev.lelonio.square.ui.settings.SoloistDownloadBar(
            soloist.download,
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
        when {
            soloist.download is dev.lelonio.square.playback.soloist.SoloistDownload.Progress.Running -> Unit
            soloist.installed -> {
                Spacer(Modifier.height(14.dp))
                DoneRow(stringResource(R.string.soloist_downloaded))
            }
            else -> SecondaryButton(
                stringResource(R.string.soloist_download),
                onClick = soloist.fetch,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
internal fun SoloistSignInStep(soloist: dev.lelonio.square.ui.settings.SoloistSetupUi, onDone: () -> Unit) {
    // Signed in from the Spotify app, wherever the listener is: on by itself.
    androidx.compose.runtime.LaunchedEffect(soloist.signedIn) {
        if (soloist.signedIn) {
            kotlinx.coroutines.delay(900)
            onDone()
        }
    }
    StepHeader(stringResource(R.string.soloist_step_account), stringResource(R.string.onboarding_step_of, 3, 3), PhosphorIcons.Regular.Devices)
    if (!soloist.signedIn && soloist.launchFailed) {
        ProseText(stringResource(R.string.soloist_launch_failed))
        Spacer(Modifier.height(18.dp))
        QuietButton(stringResource(R.string.soloist_retry), onClick = soloist.retryLaunch)
        return
    }
    ProseText(dev.lelonio.square.ui.settings.soloistAccountStatus(soloist))
    Row(
        Modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .setupCard()
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (soloist.signedIn) {
            DoneRow(stringResource(R.string.onboarding_engine_ready))
        } else {
            androidx.compose.material3.CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = Ink,
                modifier = Modifier.size(20.dp),
            )
            Text(
                stringResource(R.string.engine_soloist),
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                modifier = Modifier.padding(start = 14.dp),
            )
        }
    }
    soloist.error?.takeIf { !soloist.signedIn }?.let {
        Text(
            stringResource(R.string.soloist_error, it),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** One of the two engines, as a card that is picked by tapping it. */
@Composable
private fun EngineCard(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick, pressedScale = 0.98f)
            .fillMaxWidth()
            .setupCard()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        androidx.compose.material3.Icon(
            if (selected) PhosphorIcons.Regular.CheckCircle else PhosphorIcons.Regular.Circle,
            contentDescription = null,
            tint = if (selected) Ink else InkDim,
            modifier = Modifier
                .padding(start = 12.dp)
                .size(24.dp),
        )
    }
}

@Composable
private fun guideFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
    focusedBorderColor = Ink,
    unfocusedBorderColor = Ink.copy(alpha = 0.22f),
    focusedLabelColor = Ink,
    unfocusedLabelColor = InkDim,
    cursorColor = Ink,
)

@Composable
private fun Done() {
    StepHeader(stringResource(R.string.onboarding_done_title), icon = PhosphorIcons.Regular.CheckCircle)
    ProseText(stringResource(R.string.onboarding_done_1))
    Note(stringResource(R.string.onboarding_done_3))
}

/**
 * The languages, as a row of the app's own chips.
 *
 * Chips rather than the list the settings screen uses: this is one line of a
 * page that is mostly prose, and a seven-row list here would read as the first
 * task rather than as a choice already made for most people.
 */
/**
 * The language, as a settings group: every one the app speaks, the chosen one
 * ticked, all in view. A row of chips scrolling off the side was a filter
 * bar, not a question asked once.
 */
@Composable
private fun LanguageChips(language: String, backdrop: dev.lelonio.square.ui.glass.backdrop.Backdrop, onLanguage: (String) -> Unit) {
    val systemName = stringResource(R.string.system_language)
    val iris = androidx.compose.ui.graphics.Color(0xFF8A89E2)
    Row(
        modifier = Modifier
            .padding(top = 22.dp)
            .fillMaxWidth()
            .then(androidx.compose.foundation.horizontalScroll(androidx.compose.foundation.rememberScrollState())),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLanguages.forEach { (tag, name) ->
            val selected = tag == language
            val shape = androidx.compose.foundation.shape.CircleShape
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(shape)
                    .background(if (selected) iris else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))
                    .then(
                        if (selected) Modifier
                        else Modifier.border(0.75.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f), shape),
                    )
                    .pressable({ onLanguage(tag) }, pressedScale = 0.95f)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.ifEmpty { systemName },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = if (selected) androidx.compose.ui.graphics.Color(0xFF0A0A0E) else Ink,
                    maxLines = 1,
                )
            }
        }
    }
}

internal const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"

/**
 * Opens [url] in the browser, or copies it and says so when nothing will open
 * it. A phone with no browser set to answer, or one whose launcher refuses a
 * link from an app, left the button doing nothing at all, with no way to the
 * page the setup depends on.
 */
internal fun openOrCopy(
    uriHandler: androidx.compose.ui.platform.UriHandler,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    context: android.content.Context,
    url: String,
) {
    val opened = runCatching { uriHandler.openUri(url) }.isSuccess
    if (opened) return
    clipboard.setText(androidx.compose.ui.text.AnnotatedString(url))
    android.widget.Toast.makeText(
        context,
        context.getString(dev.lelonio.square.R.string.link_copied_open_browser),
        android.widget.Toast.LENGTH_LONG,
    ).show()
}
