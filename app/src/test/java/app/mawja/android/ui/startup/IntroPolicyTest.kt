/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.startup

import app.mawja.android.ui.theme.EffectLevel
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IntroPolicyTest {
    private fun play(
        level: EffectLevel = EffectLevel.FULL,
        settingOn: Boolean = true,
        reduceMotion: Boolean = false,
        alreadyPlayed: Boolean = false,
        coldStartMs: Long = 600L,
    ) = IntroPolicy.shouldPlay(level, settingOn, reduceMotion, alreadyPlayed, coldStartMs)

    @Test
    fun playsOnAFastPremiumColdStart() {
        assertThat(play()).isTrue()
        assertThat(play(coldStartMs = IntroPolicy.COLD_START_BUDGET_MS)).isTrue()
    }

    @Test
    fun onlyTheFullBudgetPlays() {
        assertThat(play(level = EffectLevel.REDUCED)).isFalse()
        assertThat(play(level = EffectLevel.OFF)).isFalse()
    }

    @Test
    fun settingReduceMotionAndOncePerProcessEachStopIt() {
        assertThat(play(settingOn = false)).isFalse()
        assertThat(play(reduceMotion = true)).isFalse()
        assertThat(play(alreadyPlayed = true)).isFalse()
    }

    @Test
    fun aSlowOrUnknownColdStartSkips() {
        assertThat(play(coldStartMs = IntroPolicy.COLD_START_BUDGET_MS + 1)).isFalse()
        assertThat(play(coldStartMs = -1L)).isFalse()
    }

    @Test
    fun coldStartIsMeasuredFromProcessStart() {
        assertThat(IntroPolicy.coldStartMs(processStartUptimeMs = 1_000L, nowUptimeMs = 1_750L)).isEqualTo(750L)
        assertThat(IntroPolicy.coldStartMs(processStartUptimeMs = 2_000L, nowUptimeMs = 1_000L)).isEqualTo(-1L)
        assertThat(IntroPolicy.coldStartMs(processStartUptimeMs = 0L, nowUptimeMs = 1_000L)).isEqualTo(-1L)
    }

    @Test
    fun introStaysWithinItsBudget() {
        assertThat(IntroPolicy.DURATION_MS).isAtMost(900)
    }

    @Test
    fun timelineStartsDrawnOutAndEndsInvisible() {
        assertThat(IntroPolicy.strokeFraction(0f)).isEqualTo(0f)
        assertThat(IntroPolicy.strokeFraction(IntroPolicy.DRAW_END)).isEqualTo(1f)
        assertThat(IntroPolicy.fillAlpha(0f)).isEqualTo(0f)
        assertThat(IntroPolicy.fillAlpha(IntroPolicy.FADE_START)).isEqualTo(1f)
        assertThat(IntroPolicy.overlayAlpha(0f)).isEqualTo(1f)
        assertThat(IntroPolicy.overlayAlpha(IntroPolicy.FADE_START)).isEqualTo(1f)
        assertThat(IntroPolicy.overlayAlpha(1f)).isEqualTo(0f)
        assertThat(IntroPolicy.rippleFraction(1f)).isEqualTo(1f)
        assertThat(IntroPolicy.parallax(0f)).isEqualTo(-1f)
        assertThat(IntroPolicy.parallax(1f)).isEqualTo(1f)
    }

    @Test
    fun timelineClampsOutOfRangeAndBrokenInput() {
        assertThat(IntroPolicy.strokeFraction(-2f)).isEqualTo(0f)
        assertThat(IntroPolicy.strokeFraction(3f)).isEqualTo(1f)
        assertThat(IntroPolicy.overlayAlpha(Float.NaN)).isEqualTo(1f)
    }
}
