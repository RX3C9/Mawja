/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.screens.settings.orbit

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mawja.android.R
import app.mawja.android.orbit.OrbitAvailability
import app.mawja.android.orbit.OrbitDevice
import app.mawja.android.orbit.OrbitPairError
import app.mawja.android.orbit.OrbitPairing
import app.mawja.android.orbit.OrbitRepository
import app.mawja.android.orbit.RemoteAction
import app.mawja.android.orbit.formatPosition
import app.mawja.android.orbit.rememberOrbitRepository
import app.mawja.android.player.GlobalPlayerState
import app.mawja.android.ui.components.settings.SettingsPage
import app.mawja.android.ui.components.settings.info
import app.mawja.android.ui.components.settings.nav
import app.mawja.android.ui.components.settings.notice
import app.mawja.android.ui.components.settings.switch
import app.mawja.android.ui.components.shared.MawjaNavRow
import app.mawja.android.ui.screens.settings.index.OrbitIndex
import app.mawja.android.ui.screens.sync.QrCodeImage
import app.mawja.android.ui.screens.sync.QrScannerView
import kotlinx.coroutines.launch

/** Orbit «المدار»: link devices (QR or code), see and unlink them, remote control and downloads. */
@Composable
internal fun OrbitScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
) {
    val orbit = rememberOrbitRepository()
    val state by orbit.state.collectAsStateWithLifecycle()
    val currentVideo by GlobalPlayerState.currentVideo.collectAsStateWithLifecycle()
    var scanning by rememberSaveable { mutableStateOf(false) }
    var codeDialog by rememberSaveable { mutableStateOf(false) }
    var remoteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var unpairTarget by remember { mutableStateOf<OrbitDevice?>(null) }

    DisposableEffect(Unit) {
        orbit.touch()
        onDispose {
            // Leaving the page withdraws a code nobody answered yet.
            if (orbit.state.value.pairing is OrbitPairing.Offering) orbit.cancelPairing()
        }
    }

    val unsupported = stringResource(R.string.orbit_unsupported)
    val signedOut = stringResource(R.string.orbit_signed_out)
    val privacy = stringResource(R.string.orbit_privacy_note)
    val neverSeen = stringResource(R.string.orbit_never_seen)
    val pausedLimit = stringResource(R.string.orbit_paused_limit)
    val lastSeenFormat = stringResource(R.string.orbit_last_seen)
    val noDevices = stringResource(R.string.orbit_no_devices)
    val devicesTitle = stringResource(R.string.orbit_section_devices)
    val now = System.currentTimeMillis()
    val target = state.devices.firstOrNull { it.id == remoteTarget && it.active }

    SettingsPage(
        title = stringResource(R.string.orbit_title),
        subtitle = stringResource(R.string.orbit_summary),
        onBack = onBack,
        highlight = highlight,
    ) {
        when (state.availability) {
            OrbitAvailability.UNSUPPORTED -> {
                notice("orbit.unsupported", { unsupported })
                return@SettingsPage
            }

            OrbitAvailability.SIGNED_OUT -> {
                notice("orbit.signed_out", { signedOut })
                return@SettingsPage
            }

            else -> Unit
        }
        val ready = state.availability == OrbitAvailability.READY
        group(key = "orbit.device", header = R.string.orbit_section_device) {
            switch(OrbitIndex.enabled, checked = ready, onCheckedChange = { orbit.setEnabled(it) }, icon = Icons.Outlined.SettingsRemote)
            info(OrbitIndex.thisDevice, value = state.deviceName, icon = Icons.Outlined.Smartphone)
        }
        if (!ready) return@SettingsPage

        group(
            key = "orbit.pair",
            header = R.string.orbit_section_pair,
            footer = if (state.isFree) R.string.orbit_free_note else null,
        ) {
            nav(
                OrbitIndex.pairShow,
                onClick = {
                    scanning = false
                    orbit.startOffer()
                },
                enabled = state.canAddDevice,
                icon = Icons.Outlined.QrCode2,
            )
            nav(
                OrbitIndex.pairScan,
                onClick = {
                    orbit.cancelPairing()
                    scanning = true
                },
                enabled = state.canAddDevice,
                icon = Icons.Outlined.QrCodeScanner,
            )
            nav(
                OrbitIndex.pairCode,
                onClick = {
                    scanning = false
                    codeDialog = true
                },
                enabled = state.canAddDevice,
                icon = Icons.Outlined.Pin,
            )
        }

        if (scanning || state.pairing !is OrbitPairing.Idle) {
            item("orbit.pairing") {
                PairingPanel(
                    orbit = orbit,
                    pairing = state.pairing,
                    scanning = scanning,
                    onScanDone = { scanning = false },
                    onClose = {
                        scanning = false
                        orbit.cancelPairing()
                    },
                )
            }
        }

        group(key = "orbit.devices", header = R.string.orbit_section_devices) {
            if (state.devices.isEmpty()) {
                info(key = "orbit.devices.none", title = devicesTitle, value = noDevices)
            }
            state.devices.forEach { device ->
                row("orbit.device.${device.id}") { shape ->
                    val seen =
                        when {
                            !device.active -> pausedLimit
                            device.lastSeenAt <= 0L -> neverSeen
                            else ->
                                lastSeenFormat.format(
                                    DateUtils.getRelativeTimeSpanString(device.lastSeenAt, now, DateUtils.MINUTE_IN_MILLIS).toString(),
                                )
                        }
                    MawjaNavRow(
                        title = device.name,
                        supportingText = seen,
                        onClick = { if (device.active) remoteTarget = device.id },
                        selected = device.id == remoteTarget,
                        enabled = device.active,
                        showChevron = false,
                        leadingIcon = Icons.Outlined.Smartphone,
                        shape = shape,
                        trailingContent = {
                            IconButton(onClick = { unpairTarget = device }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.orbit_unpair))
                            }
                        },
                    )
                }
            }
        }

        if (state.devices.any { it.active }) {
            group(key = "orbit.remote", header = R.string.orbit_section_remote) {
                row("orbit.remote.panel") { shape ->
                    RemotePanel(
                        orbit = orbit,
                        target = target,
                        canSendDownload = currentVideo != null,
                        onSendDownload = { device -> currentVideo?.let { orbit.sendDownload(device.id, it) } },
                        shape = shape,
                    )
                }
            }
        }

        group(key = "orbit.downloads", header = R.string.orbit_section_downloads) {
            switch(
                OrbitIndex.allowDownloads,
                checked = state.allowRemoteDownloads,
                onCheckedChange = { orbit.setAllowRemoteDownloads(it) },
                icon = Icons.Outlined.Download,
            )
        }
        notice("orbit.privacy", { privacy })
    }

    if (codeDialog) {
        CodeDialog(
            onDismiss = { codeDialog = false },
            onConfirm = { code ->
                codeDialog = false
                orbit.joinWithCode(code)
            },
        )
    }

    unpairTarget?.let { device ->
        AlertDialog(
            onDismissRequest = { unpairTarget = null },
            title = { Text(stringResource(R.string.orbit_unpair_confirm_title, device.name)) },
            text = { Text(stringResource(R.string.orbit_unpair_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    orbit.unpair(device.id)
                    if (remoteTarget == device.id) remoteTarget = null
                    unpairTarget = null
                }) { Text(stringResource(R.string.orbit_unpair)) }
            },
            dismissButton = {
                TextButton(onClick = { unpairTarget = null }) { Text(stringResource(R.string.orbit_cancel)) }
            },
        )
    }
}

@Composable
private fun PairingPanel(
    orbit: OrbitRepository,
    pairing: OrbitPairing,
    scanning: Boolean,
    onScanDone: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                scanning -> ScanContent(orbit = orbit, onScanDone = onScanDone)
                pairing is OrbitPairing.Offering -> {
                    Text(stringResource(R.string.orbit_pair_offering_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    QrCodeImage(text = pairing.qr, modifier = Modifier.size(220.dp))
                    Text(
                        pairing.code.chunked(3).joinToString(" "),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.orbit_pair_offering_body),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }

                pairing is OrbitPairing.Joining -> Text(stringResource(R.string.orbit_pair_joining))
                pairing is OrbitPairing.Paired ->
                    Text(stringResource(R.string.orbit_pair_done, pairing.name), style = MaterialTheme.typography.titleMedium)
                pairing is OrbitPairing.Failed ->
                    Text(
                        stringResource(pairErrorText(pairing.error)),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                else -> Unit
            }
            TextButton(onClick = onClose) {
                Text(stringResource(if (pairing is OrbitPairing.Paired || pairing is OrbitPairing.Failed) R.string.orbit_close else R.string.orbit_cancel))
            }
        }
    }
}

private fun pairErrorText(error: OrbitPairError): Int =
    when (error) {
        OrbitPairError.LIMIT -> R.string.orbit_pair_error_limit
        OrbitPairError.EXPIRED -> R.string.orbit_pair_error_expired
        OrbitPairError.WRONG_CODE -> R.string.orbit_pair_error_wrong
        OrbitPairError.NOT_FOUND -> R.string.orbit_pair_error_not_found
        OrbitPairError.NETWORK -> R.string.orbit_pair_error_network
        OrbitPairError.SIGNED_OUT -> R.string.orbit_signed_out
    }

/** Camera permission, then the scanner (the same flow as the Sync page). */
@Composable
private fun ScanContent(
    orbit: OrbitRepository,
    onScanDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> hasPermission = granted }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }
    if (hasPermission) {
        Text(stringResource(R.string.orbit_pair_scan_prompt), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        androidx.compose.runtime.key(attempt) {
            QrScannerView(
                onQrScanned = { text ->
                    // Called on the camera's analysis thread.
                    scope.launch {
                        if (orbit.joinWithQr(text)) {
                            onScanDone()
                        } else {
                            Toast.makeText(context, R.string.orbit_not_orbit_code, Toast.LENGTH_SHORT).show()
                            attempt++
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.extraLarge),
            )
        }
    } else {
        Text(stringResource(R.string.sync_camera_permission_rationale), textAlign = TextAlign.Center)
        FilledTonalButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
            Text(stringResource(R.string.sync_grant_camera))
        }
    }
}

@Composable
private fun CodeDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.orbit_pair_code)) },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { typed -> code = typed.filter { it.isDigit() }.take(6) },
                label = { Text(stringResource(R.string.orbit_pair_code_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(code) }, enabled = code.length == 6) { Text(stringResource(R.string.orbit_connect)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.orbit_cancel)) }
        },
    )
}

@Composable
private fun RemotePanel(
    orbit: OrbitRepository,
    target: OrbitDevice?,
    canSendDownload: Boolean,
    onSendDownload: (OrbitDevice) -> Unit,
    shape: Shape,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (target == null) {
                Text(stringResource(R.string.orbit_remote_choose), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            Text(stringResource(R.string.orbit_remote_target, target.name), style = MaterialTheme.typography.titleSmall)
            val status = target.status
            Text(
                when {
                    status == null -> stringResource(R.string.orbit_remote_status_unknown)
                    else -> {
                        val title = status.title.ifBlank { stringResource(R.string.orbit_untitled) }
                        val line = "$title · ${formatPosition(status.positionMs)}"
                        stringResource(if (status.playing) R.string.orbit_remote_status_playing else R.string.orbit_remote_status_paused, line)
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RemoteButton(Icons.Rounded.SkipPrevious, R.string.orbit_remote_previous) { orbit.sendRemote(target.id, RemoteAction.PREVIOUS) }
                RemoteButton(Icons.Rounded.Replay10, R.string.orbit_remote_back) { orbit.sendRemote(target.id, RemoteAction.SEEK_BY, -SEEK_STEP_MS) }
                RemoteButton(
                    if (status?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    R.string.orbit_remote_toggle,
                ) { orbit.sendRemote(target.id, RemoteAction.TOGGLE) }
                RemoteButton(Icons.Rounded.Forward10, R.string.orbit_remote_forward) { orbit.sendRemote(target.id, RemoteAction.SEEK_BY, SEEK_STEP_MS) }
                RemoteButton(Icons.Rounded.SkipNext, R.string.orbit_remote_next) { orbit.sendRemote(target.id, RemoteAction.NEXT) }
            }
            FilledTonalButton(
                onClick = { onSendDownload(target) },
                enabled = canSendDownload,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(if (canSendDownload) R.string.orbit_send_download else R.string.orbit_send_download_none))
            }
        }
    }
}

@Composable
private fun RemoteButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick) {
        Icon(icon, contentDescription = stringResource(label))
    }
}

private const val SEEK_STEP_MS = 10_000L
