/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OrbitFeaturePoliciesTest {
    private val vid = "dQw4w9WgXcQ"

    @Test
    fun handoffIsPublishedOnlyForRealProgress() {
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 60_000, 600_000, isLive = false, isLocalMedia = false, historyBlocked = false)).isTrue()
        // Duration unknown (negative from the player) still counts.
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 60_000, -9, isLive = false, isLocalMedia = false, historyBlocked = false)).isTrue()
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 60_000, 600_000, isLive = false, isLocalMedia = false, historyBlocked = true)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 60_000, 600_000, isLive = true, isLocalMedia = false, historyBlocked = false)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 60_000, 600_000, isLive = false, isLocalMedia = true, historyBlocked = false)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 2_000, 600_000, isLive = false, isLocalMedia = false, historyBlocked = false)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldPublish(vid, 595_000, 600_000, isLive = false, isLocalMedia = false, historyBlocked = false)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldPublish("bad", 60_000, 600_000, isLive = false, isLocalMedia = false, historyBlocked = false)).isFalse()
    }

    @Test
    fun handoffCardRespectsTheTenMinuteWindow() {
        val p = HandoffPayload(videoId = vid, positionMs = 90_000, durationMs = 600_000)
        assertThat(OrbitHandoffPolicy.shouldOffer(p, 60_000, null, dismissedVideoId = null)).isTrue()
        assertThat(OrbitHandoffPolicy.shouldOffer(p, 10 * 60_000 + 1, null, null)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldOffer(p, null, null, null)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldOffer(p, 60_000, vid, null)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldOffer(p, 60_000, null, dismissedVideoId = vid)).isFalse()
        assertThat(OrbitHandoffPolicy.shouldOffer(p, 60_000, null, dismissedVideoId = "otherVideo1")).isTrue()
        assertThat(OrbitHandoffPolicy.shouldOffer(p.copy(positionMs = 1_000), 60_000, null, null)).isFalse()
    }

    @Test
    fun resumePositionAdvancesForPlayingAndRewinds() {
        val paused = HandoffPayload(videoId = vid, positionMs = 100_000, durationMs = 600_000, playing = false)
        assertThat(OrbitHandoffPolicy.resumePositionMs(paused, 30_000)).isEqualTo(97_000)
        val playing = paused.copy(playing = true)
        assertThat(OrbitHandoffPolicy.resumePositionMs(playing, 30_000)).isEqualTo(127_000)
        assertThat(OrbitHandoffPolicy.resumePositionMs(playing, 9_000_000)).isEqualTo(600_000 - 15_000 - 3_000)
        assertThat(OrbitHandoffPolicy.resumePositionMs(paused.copy(positionMs = 1_000), 0)).isEqualTo(0)
    }

    @Test
    fun handoffChangeDetection() {
        val a = HandoffPayload(videoId = vid, positionMs = 10_000)
        assertThat(OrbitHandoffPolicy.changedEnough(null, a)).isTrue()
        assertThat(OrbitHandoffPolicy.changedEnough(a, a.copy(positionMs = 25_000))).isFalse()
        assertThat(OrbitHandoffPolicy.changedEnough(a, a.copy(positionMs = 31_000))).isTrue()
        assertThat(OrbitHandoffPolicy.changedEnough(a, a.copy(playing = true))).isTrue()
    }

    @Test
    fun remoteQueueKeepsRecentCommandsAndRunsEachOnce() {
        var list = emptyList<RemoteCommand>()
        for (i in 1..20) list = OrbitRemoteQueue.push(list, RemoteAction.SEEK_BY, 10_000, i.toLong())
        assertThat(list).hasSize(OrbitRemoteQueue.MAX_KEEP)
        assertThat(list.first().seq).isEqualTo(9L)

        val pending = OrbitRemoteQueue.pending(list + list.last(), lastRunSeq = 18)
        assertThat(pending.map { it.seq }).containsExactly(19L, 20L).inOrder()
        assertThat(OrbitRemoteQueue.pending(list, lastRunSeq = 20)).isEmpty()
    }

    @Test
    fun insaneSeeksAreDroppedAndTogglesCollapse() {
        val cmds =
            listOf(
                RemoteCommand(1, RemoteAction.SEEK_TO, -5),
                RemoteCommand(2, RemoteAction.SEEK_BY, Long.MAX_VALUE),
                RemoteCommand(3, RemoteAction.NEXT),
            )
        assertThat(OrbitRemoteQueue.pending(cmds, 0).map { it.seq }).containsExactly(3L)

        val toggles = (1L..3L).map { RemoteCommand(it, RemoteAction.TOGGLE) } + RemoteCommand(4, RemoteAction.NEXT)
        assertThat(OrbitRemoteQueue.collapse(toggles).map { it.seq }).containsExactly(3L, 4L).inOrder()
        assertThat(OrbitRemoteQueue.collapse(toggles.drop(1)).map { it.seq }).containsExactly(4L)
    }

    @Test
    fun clipboardRecognisesOnlyVideoLinks() {
        listOf(
            "https://www.youtube.com/watch?v=$vid",
            "https://m.youtube.com/watch?feature=share&v=$vid&t=30",
            "youtube.com/watch?v=$vid",
            "https://youtu.be/$vid?si=abc",
            "https://www.youtube.com/shorts/$vid",
            "https://music.youtube.com/watch?v=$vid&list=RD",
            "https://www.youtube.com/live/$vid?feature=x",
            "  https://youtu.be/$vid  ",
        ).forEach { assertThat(OrbitClipboardPolicy.videoIdFrom(it)).isEqualTo(vid) }

        listOf(
            null,
            "",
            "watch this https://youtu.be/$vid",
            "https://evil.com/watch?v=$vid",
            "https://youtube.com.evil.com/watch?v=$vid",
            "https://www.youtube.com/channel/UC123",
            "https://youtu.be/short",
            "just some text",
        ).forEach { assertThat(OrbitClipboardPolicy.videoIdFrom(it)).isNull() }
    }

    @Test
    fun clipboardOffersOncePerLinkAndOnlyWithPeers() {
        assertThat(OrbitClipboardPolicy.shouldOffer(vid, null, null, 1)).isTrue()
        assertThat(OrbitClipboardPolicy.shouldOffer(vid, vid, null, 1)).isFalse()
        assertThat(OrbitClipboardPolicy.shouldOffer(vid, null, vid, 1)).isFalse()
        assertThat(OrbitClipboardPolicy.shouldOffer(vid, null, null, 0)).isFalse()
        assertThat(OrbitClipboardPolicy.shouldOffer(null, null, null, 1)).isFalse()
    }

    @Test
    fun downloadDecisions() {
        val ask = DownloadPayload(requestId = "r1", videoId = vid, targetHeight = 720)
        assertThat(OrbitDownloadPolicy.decide(ask, 1_000, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.ENQUEUE)
        assertThat(OrbitDownloadPolicy.decide(ask, 1_000, false, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.DISABLED)
        assertThat(OrbitDownloadPolicy.decide(ask, 1_000, true, listOf("r1"))).isEqualTo(OrbitDownloadPolicy.Decision.DUPLICATE)
        assertThat(OrbitDownloadPolicy.decide(ask, 25L * 3600_000, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.STALE)
        assertThat(OrbitDownloadPolicy.decide(ask, null, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.STALE)
        assertThat(OrbitDownloadPolicy.decide(ask.copy(targetHeight = 999), 1_000, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.INVALID)
        assertThat(OrbitDownloadPolicy.decide(ask.copy(videoId = "x"), 1_000, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.INVALID)
        assertThat(OrbitDownloadPolicy.decide(ask.copy(targetHeight = null), 1_000, true, emptyList())).isEqualTo(OrbitDownloadPolicy.Decision.ENQUEUE)

        var seen = emptyList<String>()
        repeat(60) { seen = OrbitDownloadPolicy.remember(seen, "r$it") }
        assertThat(seen).hasSize(50)
        assertThat(OrbitDownloadPolicy.remember(seen, "r59").last()).isEqualTo("r59")
    }

    @Test
    fun payloadsRoundTripAndIgnoreUnknownFields() {
        val remote = RemotePayload(listOf(RemoteCommand(1, RemoteAction.SEEK_TO, 5_000), RemoteCommand(2, RemoteAction.PAUSE)))
        val bytes = OrbitCodec.encode(RemotePayload.serializer(), remote)
        assertThat(OrbitCodec.decode(RemotePayload.serializer(), bytes)).isEqualTo(remote)

        val withExtra = """{"videoId":"$vid","positionMs":5,"future":true}""".toByteArray()
        assertThat(OrbitCodec.decode(HandoffPayload.serializer(), withExtra)?.positionMs).isEqualTo(5L)
        assertThat(OrbitCodec.decode(HandoffPayload.serializer(), "nope".toByteArray())).isNull()
        assertThat(OrbitCodec.decode(HandoffPayload.serializer(), null)).isNull()
    }
}
