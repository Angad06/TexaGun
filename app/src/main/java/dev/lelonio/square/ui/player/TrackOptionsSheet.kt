package dev.lelonio.square.ui.player

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Broadcast
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.Moon
import com.adamglin.phosphoricons.regular.Playlist
import com.adamglin.phosphoricons.regular.QrCode
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.ShareNetwork
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.VinylRecord
import com.adamglin.phosphoricons.regular.X
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.lelonio.square.R
import dev.lelonio.square.playback.SleepTimer
import dev.lelonio.square.ui.glass.pressable
import dev.lelonio.square.ui.player.sharecard.CodeArt
import dev.lelonio.square.ui.player.sharecard.CodeView
import dev.lelonio.square.ui.player.sharecard.ShareCardExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private val SheetSurfaceTop = Color(0xEC181822)
private val SheetSurfaceBottom = Color(0xF5101016)
private val SheetBorder = Color.White.copy(alpha = 0.14f)
private val SheetDivider = Color.White.copy(alpha = 0.08f)
private val ActiveAccent = Color(0xFF7DD3FC)
private val BlockedAccent = Color(0xFFFF6B6B)

@Composable
fun TrackOptionsSheet(
    visible: Boolean,
    state: PlaybackState,
    shareLink: String?,
    playlistEditAvailable: Boolean,
    isBlocked: Boolean,
    isTasteExcluded: Boolean,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAddToQueue: (() -> Unit)?,
    onGoToQueue: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
    onToggleBlocked: () -> Unit,
    onToggleExcludeTaste: () -> Unit,
    onGoToRadio: (() -> Unit)?,
    onViewCredits: () -> Unit,
) {
    val context = LocalContext.current
    var sleepExpanded by remember(visible) { mutableStateOf(false) }
    var codeOpen by remember { mutableStateOf(false) }

    val sleepMinutes by SleepTimer.minutes.collectAsStateWithLifecycle()
    val sleepAtEnd by SleepTimer.atTrackEnd.collectAsStateWithLifecycle()
    val sleepSubtitle = when {
        sleepAtEnd -> stringResource(R.string.track_opt_sleep_end_of_track)
        sleepMinutes != null -> stringResource(R.string.track_opt_sleep_minutes, sleepMinutes ?: 0)
        else -> null
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(stiffness = Spring.StiffnessMedium)),
        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.88f),
                ) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 680.dp)
                        .shadow(28.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Brush.verticalGradient(listOf(SheetSurfaceTop, SheetSurfaceBottom)))
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(SheetBorder, Color.White.copy(alpha = 0.04f)),
                            ),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .navigationBarsPadding()
                        .padding(top = 10.dp, bottom = 14.dp),
                ) {
                    // Liquid Glass grab handle
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.28f)),
                    )
                    Spacer(Modifier.height(14.dp))

                    // Track header
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = state.artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                state.title.ifBlank { stringResource(R.string.now_playing) },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = buildString {
                                append(state.artist)
                                if (state.album.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(state.album)
                                }
                            }
                            if (subtitle.isNotBlank()) {
                                Text(
                                    subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .pressable(onDismiss, pressedScale = 0.90f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                PhosphorIcons.Regular.X,
                                contentDescription = stringResource(R.string.close),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = SheetDivider, thickness = 1.dp)

                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                    ) {
                        if (playlistEditAvailable) {
                            OptionRow(
                                icon = PhosphorIcons.Regular.Playlist,
                                label = stringResource(R.string.add_to_playlist),
                                onClick = {
                                    onDismiss()
                                    onAddToPlaylist()
                                },
                            )
                        }
                        if (onAddToQueue != null) {
                            val addedMsg = stringResource(R.string.track_opt_added_to_queue)
                            OptionRow(
                                icon = PhosphorIcons.Regular.Queue,
                                label = stringResource(R.string.track_opt_add_to_queue),
                                onClick = {
                                    onAddToQueue()
                                    Toast.makeText(context, addedMsg, Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                },
                            )
                        }
                        OptionRow(
                            icon = PhosphorIcons.Regular.Queue,
                            label = stringResource(R.string.track_opt_go_to_queue),
                            onClick = {
                                onDismiss()
                                onGoToQueue()
                            },
                        )
                        if (onGoToAlbum != null) {
                            OptionRow(
                                icon = PhosphorIcons.Regular.VinylRecord,
                                label = stringResource(R.string.track_opt_go_to_album),
                                onClick = {
                                    onDismiss()
                                    onGoToAlbum()
                                },
                            )
                        }
                        if (onGoToArtist != null) {
                            OptionRow(
                                icon = PhosphorIcons.Regular.User,
                                label = stringResource(R.string.track_opt_go_to_artist),
                                onClick = {
                                    onDismiss()
                                    onGoToArtist()
                                },
                            )
                        }

                        HorizontalDivider(
                            color = SheetDivider,
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )

                        OptionPainterRow(
                            painter = painterResource(R.drawable.ic_block),
                            label = stringResource(R.string.track_opt_dont_show),
                            subtitle = if (isBlocked) stringResource(R.string.track_opt_dont_show_active) else null,
                            tint = if (isBlocked) BlockedAccent else Color.White,
                            trailingCheck = isBlocked,
                            onClick = {
                                onToggleBlocked()
                                onDismiss()
                            },
                        )
                        OptionPainterRow(
                            painter = painterResource(R.drawable.ic_exclude_taste),
                            label = stringResource(R.string.track_opt_exclude_taste),
                            subtitle = if (isTasteExcluded) stringResource(R.string.track_opt_exclude_taste_active) else null,
                            tint = if (isTasteExcluded) ActiveAccent else Color.White,
                            trailingCheck = isTasteExcluded,
                            onClick = {
                                onToggleExcludeTaste()
                            },
                        )

                        OptionRow(
                            icon = PhosphorIcons.Regular.Moon,
                            label = stringResource(R.string.track_opt_sleep_timer),
                            subtitle = sleepSubtitle,
                            tint = if (sleepSubtitle != null) ActiveAccent else Color.White,
                            trailingChevron = true,
                            onClick = { sleepExpanded = !sleepExpanded },
                        )
                        AnimatedVisibility(
                            visible = sleepExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                                    .padding(vertical = 4.dp),
                            ) {
                                val activeOff = sleepMinutes == null && !sleepAtEnd
                                SleepOptionRow(stringResource(R.string.track_opt_sleep_off), activeOff) {
                                    SleepTimer.cancel()
                                    sleepExpanded = false
                                }
                                listOf(15, 30, 45, 60).forEach { mins ->
                                    SleepOptionRow(
                                        stringResource(R.string.track_opt_sleep_minutes, mins),
                                        !sleepAtEnd && sleepMinutes == mins,
                                    ) {
                                        SleepTimer.inMinutes(mins)
                                        sleepExpanded = false
                                    }
                                }
                                SleepOptionRow(stringResource(R.string.track_opt_sleep_end_of_track), sleepAtEnd) {
                                    SleepTimer.atEndOfTrack()
                                    sleepExpanded = false
                                }
                            }
                        }

                        if (onGoToRadio != null) {
                            OptionRow(
                                icon = PhosphorIcons.Regular.Broadcast,
                                label = stringResource(R.string.track_opt_song_radio),
                                onClick = {
                                    onDismiss()
                                    onGoToRadio()
                                },
                            )
                        }
                        OptionRow(
                            icon = PhosphorIcons.Regular.Info,
                            label = stringResource(R.string.track_opt_credits),
                            onClick = {
                                onDismiss()
                                onViewCredits()
                            },
                        )
                        OptionRow(
                            icon = PhosphorIcons.Regular.QrCode,
                            label = stringResource(R.string.track_opt_spotify_code),
                            onClick = { codeOpen = true },
                        )
                    }
                }
            }
        }
    }

    if (codeOpen) {
        SpotifyCodeDialog(
            state = state,
            shareLink = shareLink,
            onDismiss = { codeOpen = false },
        )
    }
}

@Composable
private fun OptionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    badge: String? = null,
    tint: Color = Color.White,
    trailingChevron: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick, pressedScale = 0.985f)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint.copy(alpha = 0.92f),
            modifier = Modifier.size(23.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .border(0.75.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tint.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingChevron) {
            Icon(
                PhosphorIcons.Regular.CaretRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun OptionPainterRow(
    painter: Painter,
    label: String,
    subtitle: String? = null,
    tint: Color = Color.White,
    trailingCheck: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick, pressedScale = 0.985f)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = tint.copy(alpha = 0.92f),
            modifier = Modifier.size(23.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = tint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tint.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingCheck) {
            Icon(
                PhosphorIcons.Regular.Check,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SleepOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick, pressedScale = 0.98f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ActiveAccent else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                PhosphorIcons.Regular.Check,
                contentDescription = null,
                tint = ActiveAccent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SpotifyCodeDialog(
    state: PlaybackState,
    shareLink: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val mediaId = state.mediaId
    val isSpotifyTrack = mediaId != null && mediaId.startsWith("spotify:")
    val scannableUrl = remember(mediaId) {
        if (isSpotifyTrack) {
            "https://scannables.scdn.co/uri/plain/png/000000/white/640/$mediaId"
        } else {
            null
        }
    }
    var codeArt by remember(scannableUrl) { mutableStateOf<CodeArt?>(null) }
    val httpClient = remember { OkHttpClient() }
    LaunchedEffect(scannableUrl) {
        val url = scannableUrl ?: return@LaunchedEffect
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                    val stream = resp.body?.byteStream() ?: return@use null
                    val bmp = BitmapFactory.decodeStream(stream) ?: return@use null
                    ShareCardExporter.codeArt(bmp, false)
                }
            }.getOrNull()
        }
        if (parsed != null) codeArt = parsed
    }
    val qrPayload = shareLink ?: mediaId.orEmpty()
    val qrBitmap = remember(qrPayload, isSpotifyTrack) {
        if (!isSpotifyTrack && qrPayload.isNotBlank()) generateQrBitmap(qrPayload, 512) else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .shadow(24.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(SheetSurfaceTop, SheetSurfaceBottom)))
                .border(1.dp, SheetBorder, RoundedCornerShape(28.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                model = state.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(160.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                state.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.artist.isNotBlank()) {
                Text(
                    state.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))

            if (scannableUrl != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0A0A0F))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { ctx ->
                            CodeView(ctx, null, false).apply {
                                play(60L)
                                setOnClickListener { play(0L) }
                            }
                        },
                        update = { view ->
                            codeArt?.let { art ->
                                if (view.tag !== art) {
                                    view.tag = art
                                    view.setArt(art)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.track_opt_spotify_code),
                    modifier = Modifier
                        .size(168.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(10.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (shareLink != null) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                            .pressable(
                                onClick = {
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND)
                                                .setType("text/plain")
                                                .putExtra(Intent.EXTRA_TEXT, shareLink),
                                            null,
                                        ),
                                    )
                                },
                                pressedScale = 0.96f,
                            )
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            PhosphorIcons.Regular.ShareNetwork,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            stringResource(R.string.track_opt_share_link),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .pressable(onDismiss, pressedScale = 0.96f)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.close),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    bitmap
}.getOrNull()
