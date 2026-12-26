package dev.lelonio.square.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.PreferencesStore
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim

/** Settings section for the single-tap HexaGun logo shortcut on the Home screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeLogoSettingsSection(
    backdrop: Backdrop,
    playlists: List<CatalogPlaylist>,
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SquareApplication }
    val prefs = app.preferences

    val selectedAction by prefs.homeLogoTapAction.collectAsStateWithLifecycle()
    val chosenPlaylistUri by prefs.homeLogoPlaylistUri.collectAsStateWithLifecycle()
    val chosenPlaylistName by prefs.homeLogoPlaylistName.collectAsStateWithLifecycle()

    val actions = remember {
        listOf(
            PreferencesStore.HomeLogoTapAction.OFF to R.string.home_logo_action_off,
            PreferencesStore.HomeLogoTapAction.REFRESH to R.string.home_logo_action_refresh,
            PreferencesStore.HomeLogoTapAction.OPEN_PLAYLIST to R.string.home_logo_action_playlist,
            PreferencesStore.HomeLogoTapAction.SHUFFLE_LIKED to R.string.home_logo_action_shuffle_liked,
            PreferencesStore.HomeLogoTapAction.OPEN_LYRICS to R.string.home_logo_action_lyrics,
            PreferencesStore.HomeLogoTapAction.OPEN_SEARCH to R.string.home_logo_action_search,
            PreferencesStore.HomeLogoTapAction.OPEN_SETTINGS to R.string.home_logo_action_settings,
            PreferencesStore.HomeLogoTapAction.TOGGLE_OFFLINE to R.string.home_logo_action_offline,
            PreferencesStore.HomeLogoTapAction.SWITCH_SOURCE to R.string.home_logo_action_backend,
            PreferencesStore.HomeLogoTapAction.SLEEP_TIMER_30 to R.string.home_logo_action_sleep,
            PreferencesStore.HomeLogoTapAction.RESTART_APP to R.string.home_logo_action_restart,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_home_logo_hint),
            style = MaterialTheme.typography.bodySmall,
            color = InkDim,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEach { (action, labelRes) ->
                val active = action == selectedAction
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) Ink.copy(alpha = 0.16f) else Ink.copy(alpha = 0.06f))
                        .border(
                            width = 1.dp,
                            color = if (active) Ink.copy(alpha = 0.45f) else Ink.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(14.dp),
                        )
                        .clickable { prefs.setHomeLogoTapAction(action) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    if (active) {
                        Icon(
                            imageVector = PhosphorIcons.Regular.Check,
                            contentDescription = null,
                            tint = Ink,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) Ink else InkDim,
                    )
                }
            }
        }

        if (selectedAction == PreferencesStore.HomeLogoTapAction.OPEN_PLAYLIST) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.home_logo_pick_playlist),
                style = MaterialTheme.typography.labelLarge,
                color = Ink,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (playlists.isEmpty()) {
                Text(
                    text = chosenPlaylistName?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.home_logo_no_playlist),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkDim,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Ink.copy(alpha = 0.05f)),
                ) {
                    playlists.take(24).forEachIndexed { idx, playlist ->
                        val picked = playlist.uri == chosenPlaylistUri
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { prefs.setHomeLogoPlaylist(playlist.uri, playlist.name) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        ) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (picked) Ink else InkDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (picked) {
                                Icon(
                                    imageVector = PhosphorIcons.Regular.Check,
                                    contentDescription = null,
                                    tint = Ink,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (idx < playlists.take(24).lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        }
                    }
                }
            }
        }
    }
}
