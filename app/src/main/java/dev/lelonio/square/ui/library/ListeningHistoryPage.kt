package dev.lelonio.square.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.ClockCounterClockwise
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.ListeningEvent
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.ListSearchField
import dev.lelonio.square.ui.glass.LiquidButton
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.ui.glass.pressable
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Fluidify-style frosted glass entry row for Library (matching screenshot 2).
 */
@Composable
fun FluidLibraryEntryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val rim = Brush.verticalGradient(
        listOf(Ink.copy(alpha = 0.22f), Ink.copy(alpha = 0.06f)),
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, shape = shape, pressedScale = 0.98f)
            .clip(shape)
            .background(Ink.copy(alpha = 0.08f))
            .border(0.75.dp, rim, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Ink.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = Ink.copy(alpha = 0.92f),
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            PhosphorIcons.Regular.CaretRight,
            contentDescription = null,
            tint = InkDim.copy(alpha = 0.72f),
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Fluidify-inspired searchable Listening History page powered by TexaGun's
 * existing [ListeningEvent] archive.
 */
@Composable
fun ListeningHistoryPage(
    events: List<ListeningEvent>,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onPlayTrack: ((CatalogTrack) -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    var query by rememberSaveable { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val formatter = remember(locale, zone) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(zone)
    }
    val ordered = remember(events, query) {
        val sorted = events.sortedByDescending { it.spotifyAt ?: it.startedAt }
        val q = query.trim().lowercase()
        if (q.isEmpty()) sorted
        else sorted.filter {
            it.track.name.lowercase().contains(q) ||
                it.track.artist.lowercase().contains(q)
        }
    }
    val cardShape = RoundedCornerShape(26.dp)
    val cardRim = Brush.verticalGradient(
        listOf(Ink.copy(alpha = 0.20f), Ink.copy(alpha = 0.06f)),
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 28.dp,
        ),
    ) {
        item("header") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LiquidButton(
                    onClick = onBack,
                    backdrop = backdrop,
                    contentHeight = 42.dp,
                    contentPadding = 12.dp,
                ) {
                    Icon(
                        PhosphorIcons.Regular.ArrowLeft,
                        contentDescription = stringResource(R.string.back),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "Listening history",
                    style = MaterialTheme.typography.displayLarge,
                    color = Ink,
                )
                ListSearchField(
                    query = query,
                    onQuery = { query = it },
                    placeholder = "Search history",
                    backdrop = backdrop,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        if (ordered.isEmpty()) {
            item("empty") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                        .clip(cardShape)
                        .background(Ink.copy(alpha = 0.08f))
                        .border(0.75.dp, cardRim, cardShape)
                        .padding(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            PhosphorIcons.Regular.ClockCounterClockwise,
                            contentDescription = null,
                            tint = InkDim,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            text = if (query.isBlank()) "No listening history yet" else "No matching songs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (query.isBlank()) {
                                "Songs you play will appear here with timestamps."
                            } else {
                                "Try searching for another track or artist."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDim,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = ordered,
                key = { idx, ev -> "${ev.id}_$idx" },
            ) { index, event ->
                val track = event.track
                val timestamp = remember(formatter, event.spotifyAt, event.startedAt) {
                    formatter.format(Instant.ofEpochMilli(event.spotifyAt ?: event.startedAt))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 3.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Ink.copy(alpha = 0.06f))
                        .then(
                            if (onPlayTrack != null) {
                                Modifier.clickable { onPlayTrack(track) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        url = track.artworkUrl,
                        title = track.name,
                        modifier = Modifier.size(48.dp),
                        corner = 10.dp,
                        decodeSize = 48.dp,
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${track.artist} · $timestamp",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = InkDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
