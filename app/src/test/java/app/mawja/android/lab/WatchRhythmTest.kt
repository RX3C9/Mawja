/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import app.mawja.android.data.local.VideoHistoryEntry
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchRhythmTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val hourMs = 60L * 60 * 1000
    private val now = 40L * 24 * hourMs // day 40, 00:00 UTC

    private fun entry(
        id: String,
        hour: Int,
        daysAgo: Int = 1,
        position: Long = 0,
        duration: Long = 100,
        short: Boolean = false,
    ) = VideoHistoryEntry(
        videoId = id,
        position = position,
        duration = duration,
        timestamp = now - daysAgo * 24L * hourMs + hour * hourMs,
        title = id,
        thumbnailUrl = "",
        isShort = short,
    )

    @Test fun peakHourIsTheBusiestHour() {
        val h = listOf(entry("a", 21), entry("b", 21), entry("c", 21), entry("d", 8), entry("e", 13))
        assertEquals(21, WatchRhythms.of(h, now, utc).peakHour)
    }

    @Test fun aTieGoesToTheEarlierHour() {
        val h = listOf(entry("a", 20), entry("b", 9))
        assertEquals(9, WatchRhythms.of(h, now, utc).peakHour)
    }

    @Test fun noHistoryHasNoPeak() {
        val r = WatchRhythms.of(emptyList(), now, utc)
        assertNull(r.peakHour)
        assertEquals(0, r.nightPercent)
        assertFalse(WatchRhythms.enough(r))
    }

    @Test fun nightIsTenPmToFiveAm() {
        val h = listOf(entry("a", 22), entry("b", 4), entry("c", 5), entry("d", 12))
        assertEquals(50, WatchRhythms.of(h, now, utc).nightPercent)
    }

    @Test fun finishAndDropSharesUseTheirThresholds() {
        val h =
            listOf(
                entry("a", 10, position = 80),
                entry("b", 10, position = 100),
                entry("c", 10, position = 19),
                entry("d", 10, position = 50),
            )
        val r = WatchRhythms.of(h, now, utc)
        assertEquals(50, r.finishedPercent)
        assertEquals(25, r.droppedPercent)
        assertEquals(4, r.sample)
    }

    @Test fun shortsAndOldEntriesAreLeftOut() {
        val h = listOf(entry("a", 10, short = true), entry("b", 10, daysAgo = 31), entry("c", 10))
        assertEquals(1, WatchRhythms.of(h, now, utc).hoursSample)
    }

    @Test fun aVideoWithUnknownLengthIsNotCountedForFinishing() {
        val r = WatchRhythms.of(listOf(entry("a", 10, duration = 0)), now, utc)
        assertEquals(0, r.sample)
        assertEquals(0, r.finishedPercent)
        assertEquals(1, r.hoursSample)
    }

    @Test fun enoughNeedsFiveVideos() {
        val five = (1..5).map { entry("v$it", 10) }
        assertTrue(WatchRhythms.enough(WatchRhythms.of(five, now, utc)))
        assertFalse(WatchRhythms.enough(WatchRhythms.of(five.take(4), now, utc)))
    }
}
