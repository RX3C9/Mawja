/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.startup

import app.mawja.android.ui.theme.EffectLevel

/**
 * Whether the cinematic wave-M intro plays, and its timeline. Pure (IntroPolicyTest); the overlay
 * in [CinematicIntroHost] only gathers the inputs and draws.
 *
 * The intro is a premium flourish, never a wait: it plays only at the full effect budget (premium
 * theme, healthy device, no battery saver, no reduce motion), at most once per process, never when
 * the user turned it off, and never when the cold start already took longer than [COLD_START_BUDGET_MS].
 */
object IntroPolicy {
    /** The whole intro, draw-in to fade-out. */
    const val DURATION_MS = 900

    /** A launch slower than this already made the user wait; the intro is skipped so it adds nothing. */
    const val COLD_START_BUDGET_MS = 1_800L

    /** Timeline fractions of [DURATION_MS]. */
    const val DRAW_END = 0.55f
    const val FILL_START = 0.40f
    const val FADE_START = 0.72f

    fun shouldPlay(
        level: EffectLevel,
        settingOn: Boolean,
        reduceMotion: Boolean,
        alreadyPlayed: Boolean,
        coldStartMs: Long,
    ): Boolean =
        level == EffectLevel.FULL &&
            settingOn &&
            !reduceMotion &&
            !alreadyPlayed &&
            coldStartMs in 0..COLD_START_BUDGET_MS

    /**
     * Milliseconds from process start to now, from `Process.getStartUptimeMillis()` and
     * `SystemClock.uptimeMillis()`; -1 when the clocks disagree (the intro is then skipped).
     */
    fun coldStartMs(
        processStartUptimeMs: Long,
        nowUptimeMs: Long,
    ): Long = if (processStartUptimeMs <= 0L || nowUptimeMs < processStartUptimeMs) -1L else nowUptimeMs - processStartUptimeMs

    /** How much of the glyph's outline is drawn at timeline [t] (0..1). */
    fun strokeFraction(t: Float): Float = segment(t, 0f, DRAW_END)

    /** The glyph's fill opacity at [t], rising after the outline is mostly drawn. */
    fun fillAlpha(t: Float): Float = segment(t, FILL_START, FADE_START)

    /** The whole overlay's opacity at [t]: solid, then fading out over the tail. */
    fun overlayAlpha(t: Float): Float = 1f - segment(t, FADE_START, 1f)

    /** The ripple ring's growth at [t] (0 at the start, 1 at the end). */
    fun rippleFraction(t: Float): Float = segment(t, 0.15f, 1f)

    /** The glyph's slight parallax drift at [t], -1..1 in units of the caller's drift distance. */
    fun parallax(t: Float): Float = segment(t, 0f, 1f) * 2f - 1f

    private fun segment(
        t: Float,
        start: Float,
        end: Float,
    ): Float {
        if (!t.isFinite()) return 0f
        return ((t - start) / (end - start)).coerceIn(0f, 1f)
    }
}
