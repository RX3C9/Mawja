/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.components.motion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity

/**
 * The Nile card tilt: a finger resting on a card for [TiltMath.TILT_DELAY_MS] leans it toward the
 * touched point and sinks it slightly; lifting, cancelling or starting to scroll lets it spring back.
 *
 * The gesture is only observed, never consumed, so the card's own click, long press and the list's
 * scroll behave exactly as without it. Callers pass [enabled] only at `EffectLevel.FULL` (premium
 * theme, full budget, no reduce motion); disabled, this returns the modifier unchanged.
 */
@Composable
fun Modifier.mawjaCardTilt(enabled: Boolean): Modifier {
    if (!enabled) return this
    var target by remember { mutableStateOf(TiltAngles.Flat) }
    var tilted by remember { mutableStateOf(false) }
    val tiltX by animateFloatAsState(target.rotationX, TiltSpring, label = "cardTiltX")
    val tiltY by animateFloatAsState(target.rotationY, TiltSpring, label = "cardTiltY")
    val scale by animateFloatAsState(TiltMath.pressedScale(tilted), TiltSpring, label = "cardTiltScale")
    val density = LocalDensity.current.density
    return this
        .pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = down.position
                // Non-null when the gesture ended or turned into a scroll before the delay ran out.
                val endedEarly = withTimeoutOrNull(TiltMath.TILT_DELAY_MS) { awaitPressEnd(down.id, start, slop) }
                if (endedEarly == null) {
                    target = TiltMath.anglesFor(start.x, start.y, size.width.toFloat(), size.height.toFloat())
                    tilted = true
                    awaitPressEnd(down.id, start, slop)
                }
                target = TiltAngles.Flat
                tilted = false
            }
        }.graphicsLayer {
            rotationX = tiltX
            rotationY = tiltY
            cameraDistance = TiltMath.cameraDistancePx(density)
            scaleX = scale
            scaleY = scale
        }
}

/** Waits, without consuming anything, until pointer [id] lifts, is cancelled or moves past [slop]. */
private suspend fun AwaitPointerEventScope.awaitPressEnd(
    id: PointerId,
    start: Offset,
    slop: Float,
) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        if (!change.pressed) return
        val moved = change.position - start
        if (TiltMath.isScrollMove(moved.x, moved.y, slop)) return
    }
}

private val TiltSpring = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
