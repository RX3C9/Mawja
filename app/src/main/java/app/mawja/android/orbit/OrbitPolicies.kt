/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import java.time.Instant

/** The kinds of message one device leaves for another; each (receiver, slot) holds one document. */
object OrbitSlots {
    const val HANDOFF = "handoff"
    const val CLIP = "clip"
    const val REMOTE = "remote"
    const val DOWNLOAD = "dl"
    const val BYE = "bye"

    val ALL = listOf(HANDOFF, CLIP, REMOTE, DOWNLOAD, BYE)

    /** How old (server write time to server read time) a message may be and still count. */
    fun windowMs(slot: String): Long =
        when (slot) {
            HANDOFF -> OrbitHandoffPolicy.WINDOW_MS
            CLIP -> OrbitClipboardPolicy.WINDOW_MS
            REMOTE -> OrbitRemoteQueue.WINDOW_MS
            DOWNLOAD -> OrbitDownloadPolicy.WINDOW_MS
            BYE -> 30L * 24 * 60 * 60 * 1000
            else -> 0L
        }
}

/**
 * Message age by the server's clocks only: the time the server stamped the write against the time
 * it answered the read, so a phone with a wrong clock neither revives old messages nor drops new ones.
 */
object OrbitFreshness {
    /** Small allowance for the two stamps coming from different Firestore frontends. */
    const val SKEW_MS = 5_000L

    fun ageMs(
        writtenAt: Instant?,
        readAt: Instant?,
    ): Long? {
        if (writtenAt == null || readAt == null) return null
        val delta = readAt.toEpochMilli() - writtenAt.toEpochMilli()
        if (delta < -SKEW_MS) return null
        return delta.coerceAtLeast(0L)
    }

    fun isFresh(
        writtenAt: Instant?,
        readAt: Instant?,
        windowMs: Long,
    ): Boolean {
        val age = ageMs(writtenAt, readAt) ?: return false
        return age <= windowMs
    }
}

/**
 * Drops replayed or reordered messages: per (sender, slot) only a sequence number above the last
 * accepted one passes. The state round-trips through a compact string for preferences.
 */
class OrbitReplayGuard(
    initial: Map<String, Long> = emptyMap(),
) {
    private val last = HashMap(initial)

    fun lastSeq(
        from: String,
        slot: String,
    ): Long = last[key(from, slot)] ?: 0L

    /** True (and remembered) when [seq] is newer than anything accepted from [from] in [slot]. */
    fun accept(
        from: String,
        slot: String,
        seq: Long,
    ): Boolean {
        if (seq <= 0L) return false
        val k = key(from, slot)
        if (seq <= (last[k] ?: 0L)) return false
        last[k] = seq
        return true
    }

    /** Forgets everything from a device (after unpairing). */
    fun forget(from: String) {
        last.keys.removeAll { it.startsWith("$from|") }
    }

    fun snapshot(): Map<String, Long> = HashMap(last)

    fun encode(): String = last.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }

    companion object {
        private fun key(
            from: String,
            slot: String,
        ) = "$from|$slot"

        fun decode(raw: String?): OrbitReplayGuard {
            if (raw.isNullOrBlank()) return OrbitReplayGuard()
            val map =
                raw.split(';').mapNotNull { entry ->
                    val k = entry.substringBeforeLast('=', "")
                    val v = entry.substringAfterLast('=', "").toLongOrNull()
                    if (k.isEmpty() || v == null || '|' !in k) null else k to v
                }.toMap()
            return OrbitReplayGuard(map)
        }
    }
}

/** Sender-side sequence numbers: strictly increasing and wall-clock based, so a data wipe never reuses one. */
object OrbitSeq {
    fun next(
        last: Long,
        nowMs: Long,
    ): Long = maxOf(last + 1, nowMs)
}

/** How many devices may share Orbit: Free links two (this one and one more), paid tiers any number. */
object OrbitDeviceLimit {
    const val FREE_DEVICES = 2

    /** Peers allowed besides this device; null means no limit. */
    fun maxPeers(isFree: Boolean): Int? = if (isFree) FREE_DEVICES - 1 else null

    fun canAddPeer(
        isFree: Boolean,
        peerCount: Int,
    ): Boolean {
        val max = maxPeers(isFree) ?: return true
        return peerCount < max
    }

    /**
     * Which of [peerIdsOldestFirst] stay active. After a downgrade the oldest pairings keep working
     * and the rest pause (they are not deleted, so upgrading again restores them).
     */
    fun activePeers(
        isFree: Boolean,
        peerIdsOldestFirst: List<String>,
    ): List<String> {
        val max = maxPeers(isFree) ?: return peerIdsOldestFirst
        return peerIdsOldestFirst.take(max)
    }
}

/**
 * When to ask Orbit for news: every 3 s while a remote session is live, 15 s while the app is in
 * use, 45 s once it has been idle a while, and never without a paired device or in the background.
 */
object OrbitPollPolicy {
    const val FAST_MS = 3_000L
    const val NORMAL_MS = 15_000L
    const val IDLE_MS = 45_000L
    const val IDLE_AFTER_MS = 5L * 60 * 1000
    const val REMOTE_LINGER_MS = 2L * 60 * 1000

    fun intervalMs(
        peerCount: Int,
        foreground: Boolean,
        remoteActiveUntilMs: Long,
        lastActivityMs: Long,
        nowMs: Long,
    ): Long? {
        if (peerCount <= 0 || !foreground) return null
        if (nowMs < remoteActiveUntilMs) return FAST_MS
        return if (nowMs - lastActivityMs > IDLE_AFTER_MS) IDLE_MS else NORMAL_MS
    }
}
