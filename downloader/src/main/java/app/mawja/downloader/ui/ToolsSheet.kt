/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mawja.downloader.DownloadItem
import app.mawja.downloader.DownloadService
import app.mawja.downloader.MediaTool
import app.mawja.downloader.MediaToolRunner
import app.mawja.downloader.R
import app.mawja.downloader.ToolPlan
import app.mawja.downloader.ToolRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Length and picture size of a finished file, read once from its bytes (0 when unknown). */
private data class MediaFacts(
    val durationMs: Long = 0,
    /** The picture's short side (720 for 1280×720 and for 720×1280). */
    val shortSide: Int = 0,
)

/** «مدّ» tools for a finished file: trim, extract audio (M4A), compress to 720p / 480p. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolsSheet(
    item: DownloadItem,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val running by MediaToolRunner.running.collectAsStateWithLifecycle()
    var facts by remember(item.id) { mutableStateOf<MediaFacts?>(null) }
    var start by remember(item.id) { mutableStateOf("") }
    var end by remember(item.id) { mutableStateOf("") }
    LaunchedEffect(item.id) {
        facts = withContext(Dispatchers.IO) { readFacts(context, item) }
    }
    val known = facts ?: MediaFacts()
    val tools = ToolPlan.toolsFor(item.fileName, item.mimeType, known.shortSide)
    val mine = running?.takeIf { it.sourceId == item.id }
    val otherBusy = running != null && mine == null

    fun launch(request: ToolRequest) {
        val app = context.applicationContext
        val started =
            MediaToolRunner.start(app, item, request) { result ->
                result
                    .onSuccess { Toast.makeText(app, app.getString(R.string.tool_done, it.fileName), Toast.LENGTH_SHORT).show() }
                    .onFailure { if (it !is CancellationException) Toast.makeText(app, R.string.tool_failed, Toast.LENGTH_LONG).show() }
            }
        if (started) DownloadService.kick(app) else Toast.makeText(app, R.string.tool_busy, Toast.LENGTH_SHORT).show()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.tools_title), style = MaterialTheme.typography.titleLarge)
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (known.durationMs > 0) {
                Text(
                    stringResource(R.string.tool_length, ToolPlan.formatTime(known.durationMs)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            when {
                mine != null -> RunningTool(mine)
                facts == null -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                tools.isEmpty() -> Text(stringResource(R.string.tool_none), style = MaterialTheme.typography.bodyMedium)
                else -> {
                    if (otherBusy) {
                        Text(
                            stringResource(R.string.tool_busy),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (MediaTool.TRIM in tools) {
                        val trim = ToolPlan.trim(start, end, known.durationMs)
                        val showError = (start.isNotBlank() || end.isNotBlank()) && trim.check != ToolPlan.TrimCheck.OK
                        Text(stringResource(R.string.tool_trim), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = start,
                                onValueChange = { start = it },
                                label = { Text(stringResource(R.string.tool_trim_start)) },
                                placeholder = { Text("0:00") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = end,
                                onValueChange = { end = it },
                                label = { Text(stringResource(R.string.tool_trim_end)) },
                                placeholder = { if (known.durationMs > 0) Text(ToolPlan.formatTime(known.durationMs)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            if (showError) stringResource(trimMessage(trim.check)) else stringResource(R.string.tool_trim_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (showError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            enabled = !otherBusy && trim.request != null,
                            onClick = { trim.request?.let(::launch) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.tool_trim_action)) }
                    }
                    val others = tools.filter { it != MediaTool.TRIM }
                    if (others.isNotEmpty()) {
                        HorizontalDivider()
                        others.forEach { tool ->
                            OutlinedButton(
                                enabled = !otherBusy,
                                onClick = { launch(ToolRequest(tool)) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(toolAction(tool))) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Progress of the tool working on this file, with Cancel. */
@Composable
private fun RunningTool(tool: MediaToolRunner.Running) {
    Text(stringResource(DownloadService.toolLabel(tool.tool)), style = MaterialTheme.typography.titleSmall)
    if (tool.percent >= 0) {
        LinearProgressIndicator(progress = { tool.percent / 100f }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.tool_percent, tool.percent), style = MaterialTheme.typography.labelMedium)
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    OutlinedButton(onClick = { MediaToolRunner.cancel() }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.action_cancel))
    }
}

private fun toolAction(tool: MediaTool): Int =
    when (tool) {
        MediaTool.TRIM -> R.string.tool_trim_action
        MediaTool.AUDIO -> R.string.tool_audio
        MediaTool.COMPRESS_720 -> R.string.tool_compress_720
        MediaTool.COMPRESS_480 -> R.string.tool_compress_480
    }

private fun trimMessage(check: ToolPlan.TrimCheck): Int =
    when (check) {
        ToolPlan.TrimCheck.OK -> R.string.tool_trim_hint
        ToolPlan.TrimCheck.BAD_START -> R.string.trim_bad_start
        ToolPlan.TrimCheck.BAD_END -> R.string.trim_bad_end
        ToolPlan.TrimCheck.START_PAST_END -> R.string.trim_past_end
        ToolPlan.TrimCheck.END_BEFORE_START -> R.string.trim_end_before_start
        ToolPlan.TrimCheck.TOO_SHORT -> R.string.trim_too_short
        ToolPlan.TrimCheck.NOTHING_TO_TRIM -> R.string.trim_nothing
    }

/** Duration and picture size through the platform's MediaMetadataRetriever; zeros when it can't tell. */
private fun readFacts(
    context: Context,
    item: DownloadItem,
): MediaFacts {
    val uri = item.contentUri ?: return MediaFacts()
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, Uri.parse(uri))
        fun number(key: Int) = retriever.extractMetadata(key)?.trim()?.toLongOrNull() ?: 0L
        val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
        val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
        val shortSide = if (width > 0 && height > 0) minOf(width, height) else 0
        MediaFacts(number(MediaMetadataRetriever.METADATA_KEY_DURATION), shortSide)
    } catch (e: Exception) {
        MediaFacts()
    } finally {
        runCatching { retriever.release() }
    }
}
