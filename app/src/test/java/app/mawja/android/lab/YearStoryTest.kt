/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import app.mawja.android.account.Entitlements
import app.mawja.android.account.MawjaFeature
import app.mawja.android.account.MawjaTier
import app.mawja.android.data.local.VideoHistoryEntry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class YearStoryTest {
    private val zone = ZoneOffset.UTC

    private fun at(
        year: Int,
        month: Int,
        day: Int = 10,
        hour: Int = 12,
    ): Long = LocalDateTime.of(year, month, day, hour, 0).toInstant(zone).toEpochMilli()

    private fun e(
        id: String,
        watchedMin: Long,
        lengthMin: Long,
        time: Long,
        channel: String = "c",
        music: Boolean = false,
        short: Boolean = false,
    ) = VideoHistoryEntry(id, watchedMin * 60_000, lengthMin * 60_000, time, id, "", channel, "", music, short)

    @Test
    fun `counts only the chosen year and caps at the video length`() {
        val history =
            listOf(
                e("a", 10, 20, at(2026, 3)),
                e("b", 50, 30, at(2026, 3)),
                e("old", 99, 99, at(2025, 12)),
            )
        val s = YearStory.of(history, 2026, zone)
        assertThat(s.minutes).isEqualTo(40)
        assertThat(s.videos).isEqualTo(2)
        assertThat(s.finished).isEqualTo(1)
        assertThat(s.perMonth[2]).isEqualTo(40)
        assertThat(s.busiestMonth).isEqualTo(3)
    }

    @Test
    fun `top channels by minutes, at most three`() {
        val t = at(2026, 5)
        val history =
            listOf(
                e("1", 5, 10, t, "Small"),
                e("2", 30, 30, t, "Big"),
                e("3", 20, 30, t, "Mid"),
                e("4", 15, 30, t, "Mid"),
                e("5", 1, 30, t, "Tiny"),
                e("6", 3, 30, t, ""),
            )
        val s = YearStory.of(history, 2026, zone)
        assertThat(s.topChannels.map { it.name }).containsExactly("Mid", "Big", "Small").inOrder()
        assertThat(s.topChannels.first().videos).isEqualTo(2)
        assertThat(s.channels).isEqualTo(4)
    }

    @Test
    fun `night share, music and shorts`() {
        val history =
            listOf(
                e("n", 30, 60, at(2026, 1, hour = 23)),
                e("d", 30, 60, at(2026, 1, hour = 14), music = true),
                e("s", 0, 1, at(2026, 1, hour = 14), short = true),
            )
        val s = YearStory.of(history, 2026, zone)
        assertThat(s.nightPercent).isEqualTo(50)
        assertThat(s.musicMinutes).isEqualTo(30)
        assertThat(s.shorts).isEqualTo(1)
    }

    @Test
    fun `an empty year has no busiest month and is not enough`() {
        val s = YearStory.of(emptyList(), 2026, zone)
        assertThat(s.busiestMonth).isNull()
        assertThat(s.enough).isFalse()
        assertThat(s.nightPercent).isEqualTo(0)
    }

    @Test
    fun `early january shows last year while this one is thin`() {
        val last = (1..6).map { e("l$it", 5, 10, at(2025, 6)) }
        val now = at(2026, 1, day = 2)
        assertThat(YearStory.pick(last + e("new", 5, 10, at(2026, 1, day = 1)), now, zone).year).isEqualTo(2025)
        val full = (1..6).map { e("n$it", 5, 10, at(2026, 1, day = 1)) }
        assertThat(YearStory.pick(last + full, now, zone).year).isEqualTo(2026)
    }

    @Test
    fun `year story is a pro feature`() {
        assertThat(Entitlements.minimumTier(MawjaFeature.YEAR_STORY)).isEqualTo(MawjaTier.PRO)
        assertThat(Entitlements.forTier(MawjaTier.PLUS).has(MawjaFeature.YEAR_STORY)).isFalse()
        assertThat(Entitlements.forTier(MawjaTier.FREE).has(MawjaFeature.YEAR_STORY)).isFalse()
        assertThat(Entitlements.forTier(MawjaTier.LIFETIME).has(MawjaFeature.YEAR_STORY)).isTrue()
    }
}
