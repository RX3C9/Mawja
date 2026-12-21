/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mawja.android.R
import app.mawja.android.data.model.Video
import app.mawja.android.utils.formatDurationMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Find something you heard": searches the spoken words of watched videos kept on this phone
 * ([SpeechIndexStore]). A tap opens the video at that moment through [MawjaLab.requestPlay].
 */
@Composable
fun SpeechSearchDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<SpeechHit>()) }
    var searched by remember { mutableStateOf(false) }
    var remembered by remember { mutableStateOf(0) }
    var confirmForget by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { remembered = SpeechIndexStore.count(context) }
    LaunchedEffect(query) {
        if (SpeechIndex.tokens(query).isEmpty()) {
            hits = emptyList()
            searched = false
            return@LaunchedEffect
        }
        // Typing restarts this effect, so only a pause in typing reads the files.
        delay(SEARCH_DEBOUNCE_MS)
        hits = SpeechIndexStore.search(context, query)
        searched = true
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.lab_speech_forget_title)) },
            text = { Text(stringResource(R.string.lab_speech_forget_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    scope.launch {
                        SpeechIndexStore.clear(context)
                        remembered = 0
                        hits = emptyList()
                    }
                }) { Text(stringResource(R.string.lab_speech_forget_all)) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Text(
                        stringResource(R.string.lab_speech_search),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { confirmForget = true }, enabled = remembered > 0) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.lab_speech_forget_all))
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(MAX_QUERY_CHARS) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.lab_speech_search_hint)) },
                )
                Text(
                    text =
                        if (remembered == 0) {
                            stringResource(R.string.lab_speech_search_none_yet)
                        } else {
                            stringResource(R.string.lab_speech_search_count, remembered)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                if (searched && hits.isEmpty()) {
                    Text(
                        stringResource(R.string.lab_speech_search_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(20.dp),
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(hits, key = { "${it.doc.videoId}@${it.startMs}" }) { hit ->
                        SpeechHitRow(hit) {
                            MawjaLab.requestPlay(hit.doc.toVideo(), hit.startMs)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeechHitRow(
    hit: SpeechHit,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatDurationMillis(hit.startMs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                hit.doc.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "“${hit.text}”",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (hit.doc.channelName.isNotBlank()) {
            Text(
                hit.doc.channelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** The remembered video as the player opens it. */
internal fun SpeechDoc.toVideo(): Video =
    Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
        duration = durationSeconds,
        viewCount = 0L,
        uploadDate = "",
    )

private const val SEARCH_DEBOUNCE_MS = 300L
private const val MAX_QUERY_CHARS = 120
