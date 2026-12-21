/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import android.content.Context
import androidx.core.content.edit
import app.mawja.android.data.local.KeystoreSecretBox
import app.mawja.android.sync.crypto.SyncBytes
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** A device this one is paired with. [sealedKey] is the pairing key, sealed by the Android Keystore. */
@Serializable
data class OrbitPeer(
    val id: String,
    val name: String,
    val pairedAt: Long,
    val sealedKey: String,
    val lastSeenAt: Long = 0L,
)

/**
 * Orbit's local state: the paired devices with their Keystore-sealed keys, the replay guard, this
 * device's last sequence number and a few per-device marks (dismissed handoffs, remote commands
 * already run, download requests already handled). Nothing here leaves the device.
 */
internal class OrbitStore(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val peerList = ListSerializer(OrbitPeer.serializer())
    private val longMap = MapSerializer(String.serializer(), Long.serializer())
    private val stringMap = MapSerializer(String.serializer(), String.serializer())
    private val stringList = ListSerializer(String.serializer())

    @Synchronized
    fun peers(): List<OrbitPeer> = decode(prefs.getString(KEY_PEERS, null), peerList).orEmpty().sortedBy { it.pairedAt }

    @Synchronized
    fun savePeer(
        peer: OrbitPeer,
    ) {
        val next = peers().filter { it.id != peer.id } + peer
        prefs.edit { putString(KEY_PEERS, json.encodeToString(peerList, next)) }
    }

    @Synchronized
    fun removePeer(id: String) {
        prefs.edit { putString(KEY_PEERS, json.encodeToString(peerList, peers().filter { it.id != id })) }
        val guard = replayGuard().apply { forget(id) }
        saveReplayGuard(guard)
        putInMap(KEY_REMOTE_RUN, longMap, id, null)
        putInMap(KEY_DISMISSED, stringMap, id, null)
    }

    @Synchronized
    fun markSeen(
        ids: Collection<String>,
        at: Long,
    ) {
        if (ids.isEmpty()) return
        val next = peers().map { if (it.id in ids) it.copy(lastSeenAt = at) else it }
        prefs.edit { putString(KEY_PEERS, json.encodeToString(peerList, next)) }
    }

    @Synchronized
    fun clearAll() {
        prefs.edit { clear() }
    }

    /** Seals a fresh pairing key for storage. */
    fun sealKey(key: ByteArray): String = KeystoreSecretBox.seal(SyncBytes.b64urlEncode(key))

    /** The pairing key of [peer], or null when it no longer opens (the Keystore key was wiped). */
    fun openKey(peer: OrbitPeer): ByteArray? =
        KeystoreSecretBox
            .open(peer.sealedKey)
            .takeIf { it.isNotEmpty() }
            ?.let { runCatching { SyncBytes.b64urlDecode(it) }.getOrNull() }
            ?.takeIf { it.size == OrbitCrypto.PAIR_KEY_LEN }

    @Synchronized
    fun replayGuard(): OrbitReplayGuard = OrbitReplayGuard.decode(prefs.getString(KEY_GUARD, null))

    @Synchronized
    fun saveReplayGuard(guard: OrbitReplayGuard) {
        prefs.edit { putString(KEY_GUARD, guard.encode()) }
    }

    /** The next sequence number this device sends with. */
    @Synchronized
    fun nextSeq(nowMs: Long): Long {
        val next = OrbitSeq.next(prefs.getLong(KEY_SEQ, 0L), nowMs)
        prefs.edit { putLong(KEY_SEQ, next) }
        return next
    }

    fun remoteRunSeq(peerId: String): Long = decode(prefs.getString(KEY_REMOTE_RUN, null), longMap)?.get(peerId) ?: 0L

    fun setRemoteRunSeq(
        peerId: String,
        seq: Long,
    ) = putInMap(KEY_REMOTE_RUN, longMap, peerId, seq)

    fun dismissedHandoff(peerId: String): String? = decode(prefs.getString(KEY_DISMISSED, null), stringMap)?.get(peerId)

    fun setDismissedHandoff(
        peerId: String,
        videoId: String,
    ) = putInMap(KEY_DISMISSED, stringMap, peerId, videoId)

    fun seenDownloads(): List<String> = decode(prefs.getString(KEY_SEEN_DL, null), stringList).orEmpty()

    fun setSeenDownloads(ids: List<String>) {
        prefs.edit { putString(KEY_SEEN_DL, json.encodeToString(stringList, ids)) }
    }

    var lastOfferedClip: String?
        get() = prefs.getString(KEY_LAST_CLIP, null)
        set(value) = prefs.edit { putString(KEY_LAST_CLIP, value) }

    var allowRemoteDownloads: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_DL, false)
        set(value) = prefs.edit { putBoolean(KEY_ALLOW_DL, value) }

    /** The account the pairings belong to. */
    var ownerUid: String?
        get() = prefs.getString(KEY_OWNER, null)
        set(value) = prefs.edit { putString(KEY_OWNER, value) }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_ENABLED, value) }

    @Synchronized
    private fun <V> putInMap(
        key: String,
        serializer: kotlinx.serialization.KSerializer<Map<String, V>>,
        mapKey: String,
        value: V?,
    ) {
        val current = decode(prefs.getString(key, null), serializer).orEmpty().toMutableMap()
        if (value == null) current.remove(mapKey) else current[mapKey] = value
        prefs.edit { putString(key, json.encodeToString(serializer, current)) }
    }

    private fun <T> decode(
        raw: String?,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): T? = raw?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private companion object {
        const val PREFS = "mawja_orbit"
        const val KEY_PEERS = "peers"
        const val KEY_GUARD = "replay_guard"
        const val KEY_SEQ = "seq"
        const val KEY_REMOTE_RUN = "remote_run"
        const val KEY_DISMISSED = "dismissed_handoff"
        const val KEY_SEEN_DL = "seen_downloads"
        const val KEY_LAST_CLIP = "last_clip"
        const val KEY_ALLOW_DL = "allow_remote_downloads"
        const val KEY_ENABLED = "enabled"
        const val KEY_OWNER = "owner_uid"
    }
}
