/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

/** YouTube video ids: 11 characters of base64url. */
object OrbitVideoIds {
    private val pattern = Regex("^[A-Za-z0-9_-]{11}$")

    fun isValid(id: String?): Boolean = id != null && pattern.matches(id)
}

/** When a device offers what it was watching to the others, and when a received one becomes a card. */
object OrbitHandoffPolicy {
    /** A handoff older than this (server time) is not offered. */
    const val WINDOW_MS = 10L * 60 * 1000
    const val MIN_POSITION_MS = 5_000L

    /** Near the end there is nothing left to continue. */
    const val END_MARGIN_MS = 15_000L

    /** «Continue here» starts a little earlier, so the sentence cut on the other device is heard again. */
    const val REWIND_MS = 3_000L

    fun shouldPublish(
        videoId: String?,
        positionMs: Long,
        durationMs: Long,
        isLive: Boolean,
        isLocalMedia: Boolean,
        historyBlocked: Boolean,
    ): Boolean {
        if (historyBlocked || isLive || isLocalMedia || !OrbitVideoIds.isValid(videoId)) return false
        if (positionMs < MIN_POSITION_MS) return false
        if (durationMs > 0 && positionMs > durationMs - END_MARGIN_MS) return false
        return true
    }

    /** Whether a meaningful change happened since the last published state (new video or a 20 s jump). */
    fun changedEnough(
        last: HandoffPayload?,
        next: HandoffPayload,
    ): Boolean {
        if (last == null) return true
        if (last.videoId != next.videoId || last.playing != next.playing) return true
        return kotlin.math.abs(last.positionMs - next.positionMs) >= 20_000L
    }

    fun shouldOffer(
        payload: HandoffPayload,
        ageMs: Long?,
        currentVideoIdHere: String?,
        dismissedVideoId: String?,
    ): Boolean {
        if (ageMs == null || ageMs > WINDOW_MS) return false
        if (!OrbitVideoIds.isValid(payload.videoId)) return false
        if (payload.videoId == currentVideoIdHere) return false
        // Dismissing a card hides that video from that device until it hands off another one.
        if (payload.videoId == dismissedVideoId) return false
        if (payload.positionMs < MIN_POSITION_MS) return false
        return true
    }

    /**
     * Where to start here. A video still playing on the sender kept going while the message waited,
     * so its age is added (capped by the duration); then a short rewind.
     */
    fun resumePositionMs(
        payload: HandoffPayload,
        ageMs: Long,
    ): Long {
        val advanced = if (payload.playing) payload.positionMs + ageMs.coerceAtLeast(0L) else payload.positionMs
        val capped = if (payload.durationMs > 0) minOf(advanced, payload.durationMs - END_MARGIN_MS) else advanced
        return (capped - REWIND_MS).coerceAtLeast(0L)
    }
}

/**
 * The remote control's command list. The sender keeps its last [MAX_KEEP] commands in one message,
 * so a command survives being overwritten by the next one before the receiver polled; the receiver
 * runs, in order and once, only the commands above the last sequence it ran.
 */
object OrbitRemoteQueue {
    const val MAX_KEEP = 12

    /** Commands are for now: an older remote message is ignored. */
    const val WINDOW_MS = 60_000L

    /** Seek offsets and positions are bounded to keep a bad message harmless. */
    const val MAX_SEEK_MS = 12L * 60 * 60 * 1000

    fun push(
        current: List<RemoteCommand>,
        action: RemoteAction,
        arg: Long,
        seq: Long,
    ): List<RemoteCommand> = (current + RemoteCommand(seq, action, arg)).sortedBy { it.seq }.takeLast(MAX_KEEP)

    /** The commands to run now, oldest first, without duplicates or ones already run. */
    fun pending(
        commands: List<RemoteCommand>,
        lastRunSeq: Long,
    ): List<RemoteCommand> =
        commands
            .filter { it.seq > lastRunSeq && isSane(it) }
            .distinctBy { it.seq }
            .sortedBy { it.seq }

    fun isSane(command: RemoteCommand): Boolean =
        when (command.action) {
            RemoteAction.SEEK_TO -> command.arg in 0..MAX_SEEK_MS
            RemoteAction.SEEK_BY -> command.arg in -MAX_SEEK_MS..MAX_SEEK_MS
            else -> true
        }

    /**
     * Several toggles in one batch collapse to their net effect: an even count does nothing. Other
     * commands keep their order.
     */
    fun collapse(commands: List<RemoteCommand>): List<RemoteCommand> {
        val toggles = commands.filter { it.action == RemoteAction.TOGGLE }
        if (toggles.size < 2) return commands
        val keep = if (toggles.size % 2 == 1) toggles.last() else null
        return commands.filter { it.action != RemoteAction.TOGGLE || it == keep }
    }
}

/** Copied video links: which clipboard text counts, and when it is worth offering. */
object OrbitClipboardPolicy {
    /** A received link older than this is not shown. */
    const val WINDOW_MS = 2L * 60 * 1000
    private const val MAX_TEXT = 400

    private val hosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be", "www.youtu.be")

    /** The video id when the whole clipboard text is one YouTube video link; null otherwise. */
    fun videoIdFrom(text: String?): String? {
        val raw = text?.trim() ?: return null
        if (raw.isEmpty() || raw.length > MAX_TEXT || raw.any { it.isWhitespace() }) return null
        val withScheme = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val afterScheme = withScheme.substringAfter("://")
        val hostPart = afterScheme.substringBefore('/')
        val host = hostPart.substringBefore('?').substringBefore('#').substringBefore(':').lowercase()
        if (host !in hosts) return null
        val pathAndQuery = afterScheme.removePrefix(hostPart)
        val path = pathAndQuery.substringBefore('?').substringBefore('#')
        val query = pathAndQuery.substringAfter('?', "").substringBefore('#')
        val candidate =
            when {
                host.endsWith("youtu.be") -> path.trim('/').substringBefore('/')
                path == "/watch" || path == "/watch/" ->
                    query.split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
                path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
                path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
                else -> null
            }
        return candidate?.takeIf { OrbitVideoIds.isValid(it) }
    }

    /** Offer to send a copied link only once per link, only with somewhere to send it, never for what plays here. */
    fun shouldOffer(
        videoId: String?,
        lastOfferedId: String?,
        currentVideoIdHere: String?,
        peerCount: Int,
    ): Boolean = videoId != null && peerCount > 0 && videoId != lastOfferedId && videoId != currentVideoIdHere
}

/** What a device does with a download another device asked it to make. */
object OrbitDownloadPolicy {
    /** A request waits up to a day for the device to come online. */
    const val WINDOW_MS = 24L * 60 * 60 * 1000
    private const val MAX_SEEN = 50
    val ALLOWED_HEIGHTS = setOf(0, 144, 240, 360, 480, 720, 1080, 1440, 2160)

    enum class Decision { ENQUEUE, DISABLED, INVALID, STALE, DUPLICATE }

    fun decide(
        payload: DownloadPayload,
        ageMs: Long?,
        allowRemoteDownloads: Boolean,
        seenRequestIds: Collection<String>,
    ): Decision {
        if (!OrbitVideoIds.isValid(payload.videoId) || payload.requestId.isBlank() || payload.requestId.length > 64) return Decision.INVALID
        val height = payload.targetHeight
        if (height != null && height !in ALLOWED_HEIGHTS) return Decision.INVALID
        if (payload.requestId in seenRequestIds) return Decision.DUPLICATE
        if (ageMs == null || ageMs > WINDOW_MS) return Decision.STALE
        if (!allowRemoteDownloads) return Decision.DISABLED
        return Decision.ENQUEUE
    }

    /** The seen-request list after [requestId], newest last, bounded. */
    fun remember(
        seen: List<String>,
        requestId: String,
    ): List<String> = (seen.filter { it != requestId } + requestId).takeLast(MAX_SEEN)
}
