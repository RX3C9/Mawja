/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.components.motion

/** A card's 3D tilt in degrees, as `graphicsLayer` reads it. */
data class TiltAngles(
    val rotationX: Float,
    val rotationY: Float,
) {
    companion object {
        val Flat = TiltAngles(0f, 0f)
    }
}

/**
 * The pure maths behind the Nile card tilt (TiltMathTest). A press sinks the card at the touched
 * point: the touched edge leans away from the viewer by at most [MAX_DEGREES].
 *
 * Sign convention (Android `graphicsLayer`): a positive `rotationX` tips the top edge away from the
 * viewer, a positive `rotationY` tips the right edge away.
 */
object TiltMath {
    /** The steepest a card may lean on either axis. Kept small: depth, not a flip. */
    const val MAX_DEGREES = 6f

    /** Camera distance in density-independent units; larger flattens the perspective. */
    const val CAMERA_DISTANCE_DP = 16f

    /** How far a pressed card sinks (scale), on top of the card's own press scale. */
    const val PRESSED_DEPTH_SCALE = 0.985f

    /** A touch must rest this long before the card tilts, so a scroll or a fling-stopping tap never does. */
    const val TILT_DELAY_MS = 90L

    /**
     * The tilt for a touch at ([x], [y]) inside a card of [width] by [height] pixels. A touch
     * outside the card is clamped to its edge; an empty card or a non-finite touch stays flat.
     */
    fun anglesFor(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        maxDegrees: Float = MAX_DEGREES,
    ): TiltAngles {
        if (width <= 0f || height <= 0f || !x.isFinite() || !y.isFinite()) return TiltAngles.Flat
        val limit = maxDegrees.coerceIn(0f, MAX_DEGREES)
        // -1 at the left/top edge, 0 at the centre, +1 at the right/bottom edge.
        val nx = (x / width * 2f - 1f).coerceIn(-1f, 1f)
        val ny = (y / height * 2f - 1f).coerceIn(-1f, 1f)
        // Touching the top (ny = -1) tips the top away: positive rotationX. Right (nx = +1): positive rotationY.
        return TiltAngles(rotationX = clean(-ny * limit), rotationY = clean(nx * limit))
    }

    /** Whether a finger that moved ([dx], [dy]) since touching down is scrolling rather than pressing. */
    fun isScrollMove(
        dx: Float,
        dy: Float,
        touchSlop: Float,
    ): Boolean = dx * dx + dy * dy > touchSlop * touchSlop

    /** The `graphicsLayer.cameraDistance` for [density] (pixels per dp): [CAMERA_DISTANCE_DP] scaled by density. */
    fun cameraDistancePx(density: Float): Float = CAMERA_DISTANCE_DP * density.coerceAtLeast(0f)

    /** The card's scale: it sinks by [PRESSED_DEPTH_SCALE] only while it is [tilted]. */
    fun pressedScale(tilted: Boolean): Float = if (tilted) PRESSED_DEPTH_SCALE else 1f

    // Avoids -0f, so a centred touch compares equal to Flat.
    private fun clean(value: Float): Float = if (value == 0f) 0f else value
}
