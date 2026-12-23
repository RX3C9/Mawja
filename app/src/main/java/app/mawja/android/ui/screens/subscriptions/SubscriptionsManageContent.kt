package app.mawja.android.ui.screens.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.data.model.Channel
import app.mawja.android.ui.components.layout.mawjaBottomContentPadding
import app.mawja.android.ui.components.shared.MawjaConnectedToggleGroup
import app.mawja.android.ui.components.shared.MawjaToggleOption

private val ContentHorizontalPadding = 16.dp
private val SelectorVerticalPadding = 8.dp
private val ListItemSpacing = 12.dp
private val SelectorIconSize = 18.dp
private val SelectorIconSpacing = 6.dp
private val SelectorContentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

/**
 * Manage mode: pick video or music subscriptions, then act on each channel. The video/music choice
 * is an M3 Expressive connected button group rather than a segmented row.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SubscriptionsManageContent(
    channels: List<Channel>,
    searchQuery: String,
    notificationStates: Map<String, Boolean>,
    excludedShortsChannelIds: Set<String>,
    onChannelClick: (Channel) -> Unit,
    onNotificationChange: (String, Boolean) -> Unit,
    onShortsExcludeChange: (String, Boolean) -> Unit,
    onUnsubscribe: (Channel) -> Unit,
    modifier: Modifier = Modifier,
    showsMusic: Boolean = false,
    onShowsMusicChange: (Boolean) -> Unit = {},
) {
    val selectedTabIndex = if (showsMusic) 1 else 0

    val activeList =
        remember(channels, selectedTabIndex) {
            if (selectedTabIndex == 0) {
                channels.filterNot { it.isMusic }
            } else {
                channels.filter { it.isMusic }
            }
        }

    val filteredChannels =
        remember(activeList, searchQuery) {
            if (searchQuery.isBlank()) {
                activeList
            } else {
                activeList.filter { it.name.contains(searchQuery, ignoreCase = true) }
            }
        }

    Column(modifier = modifier.fillMaxSize()) {
        MawjaConnectedToggleGroup(
            options =
                listOf(
                    MawjaToggleOption(
                        value = 0,
                        label = stringResource(R.string.subscriptions_video_section_title),
                        icon = Icons.Default.OndemandVideo,
                    ),
                    MawjaToggleOption(
                        value = 1,
                        label = stringResource(R.string.subscriptions_music_section_title),
                        icon = Icons.Default.MusicNote,
                    ),
                ),
            selected = selectedTabIndex,
            onSelected = { onShowsMusicChange(it == 1) },
            modifier =
                Modifier.padding(
                    horizontal = ContentHorizontalPadding,
                    vertical = SelectorVerticalPadding,
                ),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = ContentHorizontalPadding,
                    end = ContentHorizontalPadding,
                    top = 4.dp,
                    bottom = mawjaBottomContentPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(ListItemSpacing),
        ) {
            item {
                MyChannelsHero(
                    shown = filteredChannels,
                    total = channels.size,
                    musicCount = channels.count { it.isMusic },
                )
            }

            items(filteredChannels, key = { it.id }) { channel ->
                SubscriptionManagerItem(
                    channel = channel,
                    onClick = { onChannelClick(channel) },
                    onUnsubscribe = { onUnsubscribe(channel) },
                    isNotificationsEnabled = notificationStates[channel.id] ?: false,
                    areShortsExcluded = channel.id in excludedShortsChannelIds,
                    onNotificationChange = { enabled -> onNotificationChange(channel.id, enabled) },
                    onShortsExcludeChange = { excluded -> onShortsExcludeChange(channel.id, excluded) },
                )
            }

            if (filteredChannels.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_subscriptions_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = ContentHorizontalPadding),
                    )
                }
            }
        }
    }
}
