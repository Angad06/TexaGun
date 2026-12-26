package dev.lelonio.square.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import com.adamglin.phosphoricons.regular.ArrowCounterClockwise
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretUp
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.PreferencesStore.HomeSection
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim

/** Settings section for rearranging the order of sections on the Home page. */
@Composable
internal fun HomeLayoutSettingsSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SquareApplication }
    val prefs = app.preferences
    val order by prefs.homeSectionOrder.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_home_layout_hint),
            style = MaterialTheme.typography.bodySmall,
            color = InkDim,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Ink.copy(alpha = 0.06f)),
        ) {
            order.forEachIndexed { index, section ->
                val isFirst = index == 0
                val isLast = index == order.lastIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkDim,
                        modifier = Modifier.width(22.dp),
                    )
                    Text(
                        text = stringResource(labelForSection(section)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (section == HomeSection.PLAY_AGAIN) FontWeight.SemiBold else FontWeight.Normal,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isFirst) { prefs.moveHomeSection(section, -1) },
                    ) {
                        Icon(
                            imageVector = PhosphorIcons.Regular.CaretUp,
                            contentDescription = stringResource(R.string.home_layout_move_up),
                            tint = if (isFirst) InkDim.copy(alpha = 0.25f) else Ink,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isLast) { prefs.moveHomeSection(section, +1) },
                    ) {
                        Icon(
                            imageVector = PhosphorIcons.Regular.CaretDown,
                            contentDescription = stringResource(R.string.home_layout_move_down),
                            tint = if (isLast) InkDim.copy(alpha = 0.25f) else Ink,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (!isLast) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                }
            }
        }

        if (order != HomeSection.DEFAULT_ORDER) {
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Ink.copy(alpha = 0.06f))
                    .clickable { prefs.resetHomeSectionOrder() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = PhosphorIcons.Regular.ArrowCounterClockwise,
                    contentDescription = null,
                    tint = Ink,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.home_layout_reset),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink,
                )
            }
        }
    }
}

private fun labelForSection(section: HomeSection): Int = when (section) {
    HomeSection.PLAY_AGAIN -> R.string.play_again
    HomeSection.SHELVES -> R.string.home_section_shelves
    HomeSection.ON_REPEAT -> R.string.on_repeat
    HomeSection.JUMP_BACK_IN -> R.string.jump_back_in
    HomeSection.YOUR_PLAYLISTS -> R.string.your_playlists
    HomeSection.NEW_RELEASES -> R.string.feed_releases
    HomeSection.FROM_YOUR_ARTISTS -> R.string.new_from_your_artists
    HomeSection.TOP_ARTISTS -> R.string.listening_artists
    HomeSection.ALL_TIME_FAVOURITES -> R.string.all_time_favourites
}
