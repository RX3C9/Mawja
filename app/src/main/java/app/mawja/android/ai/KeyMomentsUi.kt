/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.accessibility.MawjaAccessibility
import app.mawja.android.utils.formatDurationMillis

@Composable
fun KeyMomentsToggle(
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(R.string.ai_key_moments)) },
        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer),
    )
}

/** The key moments as cards under a slowly sweeping aurora border; each slides in, tap to jump. */
@Composable
fun KeyMomentsPanel(
    moments: List<VideoInsights.Moment>,
    cues: List<app.mawja.android.data.transcript.TranscriptCue>,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val still = MawjaAccessibility.reduceMotionNow()
    var question by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val answers = remember(question, cues) { if (question.isBlank()) null else VideoInsights.ask(question, cues) }
    val shown = answers ?: moments
    val sweep by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse),
        label = "auroraX",
    )
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary)
    val brush = Brush.linearGradient(colors, start = androidx.compose.ui.geometry.Offset(if (still) 0f else sweep, 0f), end = androidx.compose.ui.geometry.Offset((if (still) 0f else sweep) + 600f, 400f))
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
    ) {
        item {
            androidx.compose.material3.OutlinedTextField(
                value = question,
                onValueChange = { question = it.take(200) },
                modifier = Modifier.fillMaxWidth().border(BorderStroke(1.dp, brush), RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.ai_ask_video_hint)) },
            )
        }
        item {
            Text(
                stringResource(
                    when {
                        answers == null -> R.string.ai_key_moments_note
                        answers.isEmpty() -> R.string.ai_ask_video_none
                        else -> R.string.ai_ask_video_note
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            val title = stringResource(R.string.ai_study_notes_title)
            val empty = stringResource(R.string.ai_study_notes_empty)
            androidx.compose.material3.TextButton(
                onClick = {
                    val notes = StudyNotes.text(cues, title)
                    if (notes.isEmpty()) {
                        android.widget.Toast.makeText(context, empty, android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        val send =
                            android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(android.content.Intent.EXTRA_TEXT, notes)
                        context.startActivity(android.content.Intent.createChooser(send, title))
                    }
                },
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 4.dp))
                Text(stringResource(R.string.ai_study_notes))
            }
        }
        item { StudyNotesPdfButton(cues) }
        item { CloudSummaryCard(cues, brush, question) }
        itemsIndexed(shown, key = { _, m -> "${answers != null}-${m.startMs}" }) { index, m ->
            val enter = remember { Animatable(if (still) 1f else 0f) }
            LaunchedEffect(Unit) { if (!still) enter.animateTo(1f, tween(380, delayMillis = 70 * index)) }
            Surface(
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = enter.value
                            translationY = (1f - enter.value) * 40f
                        }.border(BorderStroke(1.5.dp, brush), RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSeekMs(m.startMs) },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            formatDurationMillis(m.startMs),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(m.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** "AI summary": one tap sends this video's spoken words to Gemini (Plus) and shows the answer under a shimmering border. */
@Composable
private fun CloudSummaryCard(
    cues: List<app.mawja.android.data.transcript.TranscriptCue>,
    brush: Brush,
    question: String,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember(cues) { androidx.compose.runtime.mutableStateOf(false) }
    var outcome by remember(cues) { androidx.compose.runtime.mutableStateOf<CloudAi.Outcome?>(null) }
    var hasKey by remember { androidx.compose.runtime.mutableStateOf(CloudAi.userKey(context).isNotBlank()) }
    var keyText by remember { androidx.compose.runtime.mutableStateOf("") }
    var keyBad by remember { androidx.compose.runtime.mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val shimmer by rememberInfiniteTransition(label = "summaryShimmer").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "summaryShimmerAlpha",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().border(BorderStroke(1.5.dp, brush), RoundedCornerShape(18.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Button(
                enabled = !busy && cues.isNotEmpty() && hasKey,
                onClick = {
                    busy = true
                    scope.launch {
                        outcome = CloudAi.summarize(context, cues, java.util.Locale.getDefault().toLanguageTag())
                        busy = false
                    }
                },
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 4.dp))
                Text(stringResource(R.string.ai_cloud_summary))
            }
            androidx.compose.material3.OutlinedButton(
                enabled = !busy && cues.isNotEmpty() && question.isNotBlank() && hasKey,
                onClick = {
                    busy = true
                    scope.launch {
                        outcome = CloudAi.ask(context, cues, question, java.util.Locale.getDefault().toLanguageTag())
                        busy = false
                    }
                },
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 4.dp))
                Text(stringResource(R.string.ai_cloud_ask))
            }
            val o = outcome
            when {
                busy ->
                    Text(
                        stringResource(R.string.ai_cloud_summary_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.graphicsLayer { alpha = if (MawjaAccessibility.reduceMotionNow()) 1f else shimmer },
                    )
                o is CloudAi.Outcome.Text ->
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(o.text, style = MaterialTheme.typography.bodyMedium)
                    }
                o is CloudAi.Outcome.Locked -> Text(stringResource(R.string.ai_cloud_locked), style = MaterialTheme.typography.bodyMedium)
                o is CloudAi.Outcome.NeedKey || (!hasKey && o == null) -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ai_cloud_need_key), style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.OutlinedTextField(
                            value = keyText,
                            onValueChange = {
                                keyText = it
                                keyBad = false
                            },
                            singleLine = true,
                            isError = keyBad,
                            label = { Text(stringResource(R.string.ai_cloud_key_hint)) },
                            supportingText = { if (keyBad) Text(stringResource(R.string.ai_cloud_key_bad)) },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.TextButton(onClick = { uriHandler.openUri(CloudAi.KEY_PAGE) }) {
                                Text(stringResource(R.string.ai_cloud_key_get))
                            }
                            androidx.compose.material3.FilledTonalButton(
                                enabled = keyText.isNotBlank(),
                                onClick = {
                                    if (CloudAi.saveUserKey(context, keyText)) {
                                        hasKey = true
                                        keyText = ""
                                        outcome = null
                                    } else {
                                        keyBad = true
                                    }
                                },
                            ) { Text(stringResource(R.string.ai_cloud_key_save)) }
                        }
                    }
                }
                o is CloudAi.Outcome.CapReached -> Text(stringResource(R.string.ai_cloud_cap), style = MaterialTheme.typography.bodyMedium)
                o is CloudAi.Outcome.Unavailable -> Text(stringResource(R.string.ai_cloud_unavailable), style = MaterialTheme.typography.bodyMedium)
                else ->
                    Text(
                        stringResource(R.string.ai_cloud_summary_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
            // A pasted key can be replaced (a refused key, or a new one) without digging through settings.
            if (hasKey && !busy && o !is CloudAi.Outcome.Text) {
                androidx.compose.material3.TextButton(onClick = {
                    CloudAi.saveUserKey(context, "")
                    hasKey = false
                    outcome = null
                }) { Text(stringResource(R.string.ai_cloud_key_change)) }
            }
        }
    }
}

/** Saves the study notes as an A4 PDF in the app cache and opens the share sheet for it. */
@Composable
private fun StudyNotesPdfButton(cues: List<app.mawja.android.data.transcript.TranscriptCue>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { androidx.compose.runtime.mutableStateOf(false) }
    val heading = stringResource(R.string.ai_study_notes_title)
    val empty = stringResource(R.string.ai_study_notes_empty)
    val failed = stringResource(R.string.ai_study_notes_pdf_failed)
    val footerFormat = stringResource(R.string.ai_study_notes_pdf_footer)
    androidx.compose.material3.TextButton(
        enabled = !busy,
        onClick = {
            val sections = StudyNotes.sections(cues)
            if (sections.isEmpty()) {
                android.widget.Toast.makeText(context, empty, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                busy = true
                scope.launch {
                    val title = app.mawja.android.player.GlobalPlayerState.currentVideo.value?.title
                    val file =
                        StudyNotesPdfWriter.write(context, heading, title, sections) { page, pages ->
                            String.format(java.util.Locale.getDefault(), footerFormat, page, pages)
                        }
                    busy = false
                    if (file == null) {
                        android.widget.Toast.makeText(context, failed, android.widget.Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    runCatching {
                        val uri = app.mawja.android.utils.sharedFileUri(context, file)
                        val send =
                            android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType("application/pdf")
                                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(android.content.Intent.createChooser(send, heading))
                    }.onFailure {
                        android.widget.Toast.makeText(context, failed, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
    ) {
        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 4.dp))
        Text(stringResource(R.string.ai_study_notes_pdf))
    }
}
