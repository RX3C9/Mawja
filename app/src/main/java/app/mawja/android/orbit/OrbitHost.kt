/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mawja.android.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OrbitEntryPoint {
    fun orbit(): OrbitRepository
}

/** The app-wide [OrbitRepository], for composables outside Hilt view models. */
@Composable
fun rememberOrbitRepository(): OrbitRepository {
    val context = LocalContext.current.applicationContext
    return remember(context) { EntryPointAccessors.fromApplication(context, OrbitEntryPoint::class.java).orbit() }
}

/**
 * Orbit's cards over the app: «Continue here» for what another device was playing, a copied link
 * to send (or one received), and a download another device asked for. One card at a time, at the
 * bottom, above the navigation bar; the rest of the screen stays touchable.
 */
@Composable
fun OrbitHost(
    orbit: OrbitRepository,
    onOpenVideo: (String) -> Unit,
) {
    val state by orbit.state.collectAsStateWithLifecycle()
    val handoff = state.handoff
    val download = state.download
    val clip = state.clip
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 88.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = handoff != null || download != null || clip != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            when {
                handoff != null -> {
                    val title = handoff.payload.title.ifBlank { stringResource(R.string.orbit_untitled) }
                    OrbitCard(
                        icon = Icons.Outlined.SettingsRemote,
                        title = stringResource(R.string.orbit_handoff_title),
                        body = stringResource(R.string.orbit_handoff_body, title, formatPosition(handoff.resumeMs), handoff.peerName),
                        confirm = stringResource(R.string.orbit_handoff_action),
                        onConfirm = { orbit.acceptHandoff(onOpenVideo) },
                        onDismiss = orbit::dismissHandoff,
                    )
                }

                download != null -> {
                    OrbitCard(
                        icon = Icons.Outlined.Download,
                        title = stringResource(R.string.orbit_download_ask_title, download.peerName),
                        body = download.payload.title.ifBlank { stringResource(R.string.orbit_untitled) },
                        confirm = stringResource(R.string.orbit_download_ask_action),
                        onConfirm = orbit::acceptDownload,
                        onDismiss = orbit::dismissDownload,
                    )
                }

                clip != null && clip.peerId == null -> {
                    OrbitCard(
                        icon = Icons.Outlined.Link,
                        title = stringResource(R.string.orbit_clip_out_title),
                        body = stringResource(R.string.orbit_clip_out_body),
                        confirm = stringResource(R.string.orbit_clip_send),
                        onConfirm = orbit::sendClip,
                        onDismiss = orbit::dismissClip,
                    )
                }

                clip != null -> {
                    OrbitCard(
                        icon = Icons.Outlined.Link,
                        title = stringResource(R.string.orbit_clip_in_title, clip.peerName.orEmpty()),
                        body = stringResource(R.string.orbit_clip_in_body),
                        confirm = stringResource(R.string.orbit_open),
                        onConfirm = {
                            orbit.dismissClip()
                            onOpenVideo(clip.videoId)
                        },
                        onDismiss = orbit::dismissClip,
                    )
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun OrbitCard(
    icon: ImageVector,
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.orbit_dismiss)) }
                FilledTonalButton(onClick = onConfirm) { Text(confirm) }
            }
        }
    }
}

/** 1:05 or 1:02:05. */
internal fun formatPosition(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * Reads the clipboard for Orbit when the window gets focus (Android 10+ only allows it then). The
 * text is read only when it may be a link, Orbit has a device to send to, and the clip is new, so
 * Android 12+'s "pasted from your clipboard" notice does not show on every return to the app.
 */
object OrbitClipboard {
    private var lastClipTimestamp = 0L

    fun onWindowFocus(
        context: Context,
        orbit: OrbitRepository,
    ) {
        if (!orbit.wantsClipboard()) return
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return
        val description = runCatching { manager.primaryClipDescription }.getOrNull() ?: return
        if (!description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)) return
        val stamp = description.timestamp
        if (stamp != 0L && stamp == lastClipTimestamp) return
        lastClipTimestamp = stamp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
            description.getConfidenceScore(TextClassifier.TYPE_URL) < URL_CONFIDENCE
        ) {
            return
        }
        val text =
            runCatching {
                manager.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
            }.getOrNull()
        orbit.onClipboardText(text)
    }

    private const val URL_CONFIDENCE = 0.5f
}
