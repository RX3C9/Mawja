/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mawja.android.R
import app.mawja.android.account.EntitlementsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** Reaches the member's entitlements from the Lab screen, which Hilt does not construct. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface YearStoryEntryPoint {
    fun entitlements(): EntitlementsRepository
}

private fun monthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())

/** "Your year on Mawja" (Pro): the year's watching as a few bold cards, with a text to share. */
@Composable
fun YearStoryDialog(
    story: YearStory,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val busiest = story.busiestMonth?.let { monthName(it) }
    val top = story.topChannels.firstOrNull()?.name
    val shareText =
        buildString {
            append(stringResource(R.string.lab_year_share_text, story.year, story.minutes, story.videos, story.channels))
            if (top != null) append(' ').append(stringResource(R.string.lab_year_share_top, top))
        }
    val chooserTitle = stringResource(R.string.lab_year_title)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Text(stringResource(R.string.lab_year_title), style = MaterialTheme.typography.titleLarge)
                }
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HeroCard(story)
                    if (!story.enough) {
                        StoryCard(stringResource(R.string.lab_year_thin_title)) {
                            Text(stringResource(R.string.lab_year_thin, YearStory.MIN_VIDEOS), style = MaterialTheme.typography.bodyLarge)
                        }
                    } else {
                        if (story.topChannels.isNotEmpty()) {
                            StoryCard(stringResource(R.string.lab_year_top_channels)) {
                                story.topChannels.forEachIndexed { i, ch ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${i + 1}",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(end = 12.dp),
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                ch.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                stringResource(R.string.lab_year_channel_value, ch.minutes, ch.videos),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (busiest != null) {
                            StoryCard(stringResource(R.string.lab_year_busiest, busiest)) {
                                MonthBars(story.perMonth, story.busiestMonth)
                            }
                        }
                        StoryCard(stringResource(R.string.lab_year_habits)) {
                            Text(stringResource(R.string.lab_year_finished, story.finished), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.lab_year_night, story.nightPercent), style = MaterialTheme.typography.bodyLarge)
                            if (story.musicMinutes > 0) {
                                Text(stringResource(R.string.lab_year_music, story.musicMinutes), style = MaterialTheme.typography.bodyLarge)
                            }
                            if (story.shorts > 0) {
                                Text(stringResource(R.string.lab_year_shorts, story.shorts), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                                runCatching { context.startActivity(Intent.createChooser(send, chooserTitle)) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text(stringResource(R.string.lab_year_share))
                        }
                    }
                    Text(
                        stringResource(R.string.lab_year_private),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroCard(story: YearStory) {
    val brush = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(brush)
                .padding(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                story.year.toString(),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Text(
                stringResource(R.string.lab_year_minutes, story.minutes),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Text(
                stringResource(R.string.lab_year_videos, story.videos, story.channels),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun StoryCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun MonthBars(
    perMonth: List<Int>,
    busiest: Int?,
) {
    val max = (perMonth.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth().height(110.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        perMonth.forEachIndexed { i, minutes ->
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight((minutes.toFloat() / max * 0.85f).coerceAtLeast(0.02f))
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(
                            if (busiest == i + 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        ),
                )
                Text(
                    monthName(i + 1).take(1),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}
