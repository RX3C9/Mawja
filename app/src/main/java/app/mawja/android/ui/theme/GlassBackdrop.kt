/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.theme

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/*
 * "Nile Glass" real backdrop blur (AGENTS.md, depth and glass exception), built on Haze
 * (dev.chrisbanes.haze 2.2.0): the page content is captured once as a source, and each floating
 * chrome surface (navigation capsule, collapsed music mini bar) draws that capture blurred behind
 * its own translucent tint.
 *
 * The state is non-null only where [EffectBudget.allowsBlur] holds: a premium theme at the full
 * budget (not low-RAM, not battery saver, not reduce motion, not high contrast) on Android 12+.
 * Everywhere else every helper here is a no-op, so the non-premium look is untouched and API 26-30
 * keeps the near-solid scrim tint from [MawjaDepth.scrimAlpha].
 */

/** The shared Haze state between the page (source) and the glass chrome (blur); null while glass is off. */
val LocalGlassBackdrop = staticCompositionLocalOf<HazeState?> { null }

/** The backdrop state for [level]: one remembered [HazeState], handed out only while a blur is allowed. */
@Composable
internal fun rememberGlassBackdrop(
    level: EffectLevel,
    sdkInt: Int = Build.VERSION.SDK_INT,
): HazeState? {
    val state = rememberHazeState()
    return if (EffectBudget.allowsBlur(level, sdkInt)) state else null
}

/** Marks this node's content as what the glass chrome blurs. A no-op while [state] is null. */
fun Modifier.glassBackdropSource(state: HazeState?): Modifier = if (state == null) this else this.hazeSource(state)

/**
 * Clips to [shape] and draws the blurred backdrop behind this node's own content (Haze draws the
 * effect first, then the content, so the surface's translucent container tints the blur). Apply it
 * before the surface's background. A no-op while [state] is null.
 */
@Composable
fun Modifier.glassBackdrop(
    state: HazeState?,
    shape: Shape,
): Modifier {
    val radius = LocalMawjaDepth.current.blurRadius
    // HazeBlurStyle compares by identity (Haze docs), so it is remembered, keyed on the token.
    val style = remember(radius) { HazeBlurStyle { blurRadius(radius) } }
    if (state == null) return this
    return this.clip(shape).hazeBlur(input = HazeInput.Sources(state), style = style)
}
