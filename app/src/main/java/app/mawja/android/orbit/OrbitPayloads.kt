/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What one device was watching, for «Continue here» on another (and for a remote's status line). */
@Serializable
data class HandoffPayload(
    val videoId: String,
    val title: String = "",
    val channelName: String = "",
    val channelId: String = "",
    val thumbnailUrl: String = "",
    val positionMs: Long = 0L,
    /** Zero when unknown (the player reports a negative duration before it knows). */
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val isShort: Boolean = false,
    val isMusic: Boolean = false,
    val deviceName: String = "",
)

/** A video link copied on one device, offered on the others. */
@Serializable
data class ClipPayload(
    val videoId: String,
    val deviceName: String = "",
)

/** One remote control command. [arg] is the position (SEEK_TO) or offset (SEEK_BY) in ms. */
@Serializable
data class RemoteCommand(
    val seq: Long,
    val action: RemoteAction,
    val arg: Long = 0L,
)

@Serializable
enum class RemoteAction { PLAY, PAUSE, TOGGLE, SEEK_TO, SEEK_BY, NEXT, PREVIOUS }

/** The sender's recent commands; the receiver runs only the ones it has not run yet. */
@Serializable
data class RemotePayload(
    val commands: List<RemoteCommand> = emptyList(),
)

/** "Download this there": a video to queue on the receiving device. */
@Serializable
data class DownloadPayload(
    val requestId: String,
    val videoId: String,
    val title: String = "",
    val channelName: String = "",
    val channelId: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0,
    val audioOnly: Boolean = false,
    /** Tallest height wanted; null follows the receiver's default download quality. */
    val targetHeight: Int? = null,
    val isMusic: Boolean = false,
    val isShort: Boolean = false,
    val deviceName: String = "",
)

/** "This device left Orbit": the receiver drops the pairing too. */
@Serializable
data class ByePayload(
    val deviceName: String = "",
)

/** JSON for Orbit payloads; unknown fields are ignored so newer senders stay readable. */
object OrbitCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

    fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
    ): ByteArray = json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)

    fun <T> decode(
        serializer: KSerializer<T>,
        bytes: ByteArray?,
    ): T? = bytes?.let { runCatching { json.decodeFromString(serializer, String(it, Charsets.UTF_8)) }.getOrNull() }
}
