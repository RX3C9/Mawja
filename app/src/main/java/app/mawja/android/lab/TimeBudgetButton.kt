/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.data.model.Video

/** Home's "I have N minutes" action: picks the feed videos that fit the time and plays them as a mix. */
@Composable
fun TimeBudgetButton(
    feed: () -> List<Video>,
    onPlay: (videos: List<Video>, title: String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    IconButton(onClick = { open = true }) {
        Icon(Icons.Outlined.Timer, contentDescription = stringResource(R.string.lab_budget_title))
    }
    if (!open) return
    // Watch Later is read only while the dialog is open.
    val watchLater by remember(context) {
        app.mawja.android.data.local
            .PlaylistRepository(context.applicationContext)
            .getVideoOnlyWatchLaterFlow()
    }.collectAsState(initial = emptyList())
    var source by remember { mutableStateOf(TimeBudgetFeed.Source.FEED) }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.lab_budget_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.lab_budget_message))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = source == TimeBudgetFeed.Source.FEED,
                        onClick = { source = TimeBudgetFeed.Source.FEED },
                        label = { Text(stringResource(R.string.lab_budget_source_feed)) },
                    )
                    FilterChip(
                        selected = source == TimeBudgetFeed.Source.WATCH_LATER,
                        onClick = { source = TimeBudgetFeed.Source.WATCH_LATER },
                        enabled = watchLater.isNotEmpty(),
                        label = { Text(stringResource(R.string.lab_budget_source_later)) },
                    )
                }
                TimeBudgetFeed.MINUTE_CHOICES.forEach { minutes ->
                    OutlinedButton(
                        onClick = {
                            open = false
                            val later = source == TimeBudgetFeed.Source.WATCH_LATER
                            val picked = TimeBudgetFeed.plan(TimeBudgetFeed.pool(source, feed(), watchLater), minutes)
                            if (picked.isEmpty()) {
                                val empty = if (later) R.string.lab_budget_later_empty else R.string.lab_budget_empty
                                Toast.makeText(context, empty, Toast.LENGTH_SHORT).show()
                            } else {
                                val title = if (later) R.string.lab_budget_later_mix_title else R.string.lab_budget_mix_title
                                onPlay(picked, context.getString(title, minutes))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.lab_budget_minutes, minutes)) }
                }
                TextButton(
                    onClick = {
                        open = false
                        val picked = TimeBudgetFeed.surprise(feed())
                        if (picked.isEmpty()) {
                            Toast.makeText(context, R.string.lab_budget_empty, Toast.LENGTH_SHORT).show()
                        } else {
                            onPlay(picked, context.getString(R.string.lab_surprise_title))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.lab_surprise_title)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}
