/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class OrbitPoliciesTest {
    private val t0 = Instant.parse("2026-12-20T12:00:00Z")

    @Test
    fun freshnessUsesServerTimesOnly() {
        assertThat(OrbitFreshness.ageMs(t0, t0.plusSeconds(30))).isEqualTo(30_000L)
        assertThat(OrbitFreshness.ageMs(t0.plusSeconds(2), t0)).isEqualTo(0L)
        assertThat(OrbitFreshness.ageMs(t0.plusSeconds(60), t0)).isNull()
        assertThat(OrbitFreshness.ageMs(null, t0)).isNull()
        assertThat(OrbitFreshness.isFresh(t0, t0.plusSeconds(599), OrbitHandoffPolicy.WINDOW_MS)).isTrue()
        assertThat(OrbitFreshness.isFresh(t0, t0.plusSeconds(601), OrbitHandoffPolicy.WINDOW_MS)).isFalse()
        assertThat(OrbitFreshness.isFresh(null, t0, OrbitHandoffPolicy.WINDOW_MS)).isFalse()
    }

    @Test
    fun replayGuardAcceptsOnlyNewerSequencesPerSenderAndSlot() {
        val guard = OrbitReplayGuard()
        assertThat(guard.accept("a", OrbitSlots.REMOTE, 5)).isTrue()
        assertThat(guard.accept("a", OrbitSlots.REMOTE, 5)).isFalse()
        assertThat(guard.accept("a", OrbitSlots.REMOTE, 4)).isFalse()
        assertThat(guard.accept("a", OrbitSlots.CLIP, 1)).isTrue()
        assertThat(guard.accept("b", OrbitSlots.REMOTE, 1)).isTrue()
        assertThat(guard.accept("a", OrbitSlots.REMOTE, 0)).isFalse()
        assertThat(guard.accept("a", OrbitSlots.REMOTE, 6)).isTrue()

        val restored = OrbitReplayGuard.decode(guard.encode())
        assertThat(restored.snapshot()).isEqualTo(guard.snapshot())
        assertThat(restored.accept("a", OrbitSlots.REMOTE, 6)).isFalse()

        restored.forget("a")
        assertThat(restored.lastSeq("a", OrbitSlots.REMOTE)).isEqualTo(0L)
        assertThat(restored.lastSeq("b", OrbitSlots.REMOTE)).isEqualTo(1L)
        assertThat(OrbitReplayGuard.decode("garbage;x=1;a|b=zz").snapshot()).isEmpty()
    }

    @Test
    fun senderSequenceAlwaysIncreases() {
        assertThat(OrbitSeq.next(0, 1_000)).isEqualTo(1_000)
        assertThat(OrbitSeq.next(1_000, 1_000)).isEqualTo(1_001)
        assertThat(OrbitSeq.next(5_000, 1_000)).isEqualTo(5_001)
    }

    @Test
    fun freeLinksTwoDevicesPaidIsUnlimited() {
        assertThat(OrbitDeviceLimit.canAddPeer(isFree = true, peerCount = 0)).isTrue()
        assertThat(OrbitDeviceLimit.canAddPeer(isFree = true, peerCount = 1)).isFalse()
        assertThat(OrbitDeviceLimit.canAddPeer(isFree = false, peerCount = 40)).isTrue()
        assertThat(OrbitDeviceLimit.activePeers(true, listOf("old", "new"))).containsExactly("old")
        assertThat(OrbitDeviceLimit.activePeers(false, listOf("old", "new"))).containsExactly("old", "new").inOrder()
    }

    @Test
    fun pollIntervalFollowsActivity() {
        val now = 10_000_000L
        assertThat(OrbitPollPolicy.intervalMs(0, true, now + 1, now, now)).isNull()
        assertThat(OrbitPollPolicy.intervalMs(1, false, now + 1, now, now)).isNull()
        assertThat(OrbitPollPolicy.intervalMs(1, true, now + 1, now, now)).isEqualTo(3_000L)
        assertThat(OrbitPollPolicy.intervalMs(1, true, 0, now - 1_000, now)).isEqualTo(15_000L)
        assertThat(OrbitPollPolicy.intervalMs(1, true, 0, now - 6 * 60_000, now)).isEqualTo(45_000L)
    }

    @Test
    fun everySlotHasAWindow() {
        OrbitSlots.ALL.forEach { assertThat(OrbitSlots.windowMs(it)).isGreaterThan(0L) }
        assertThat(OrbitSlots.windowMs("other")).isEqualTo(0L)
    }
}
