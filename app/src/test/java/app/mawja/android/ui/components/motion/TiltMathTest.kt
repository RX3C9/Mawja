/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.components.motion

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TiltMathTest {
    @Test
    fun centredTouchStaysFlat() {
        assertThat(TiltMath.anglesFor(50f, 30f, 100f, 60f)).isEqualTo(TiltAngles.Flat)
    }

    @Test
    fun touchedEdgeLeansAwayByAtMostTheLimit() {
        val topLeft = TiltMath.anglesFor(0f, 0f, 100f, 60f)
        assertThat(topLeft.rotationX).isWithin(1e-5f).of(TiltMath.MAX_DEGREES)
        assertThat(topLeft.rotationY).isWithin(1e-5f).of(-TiltMath.MAX_DEGREES)
        val bottomRight = TiltMath.anglesFor(100f, 60f, 100f, 60f)
        assertThat(bottomRight.rotationX).isWithin(1e-5f).of(-TiltMath.MAX_DEGREES)
        assertThat(bottomRight.rotationY).isWithin(1e-5f).of(TiltMath.MAX_DEGREES)
        val halfRight = TiltMath.anglesFor(75f, 30f, 100f, 60f)
        assertThat(halfRight.rotationX).isEqualTo(0f)
        assertThat(halfRight.rotationY).isWithin(1e-5f).of(TiltMath.MAX_DEGREES / 2f)
    }

    @Test
    fun touchOutsideTheCardIsClampedToItsEdge() {
        assertThat(TiltMath.anglesFor(-40f, 500f, 100f, 60f)).isEqualTo(TiltMath.anglesFor(0f, 60f, 100f, 60f))
    }

    @Test
    fun customLimitNeverExceedsTheMaximum() {
        val gentle = TiltMath.anglesFor(100f, 30f, 100f, 60f, maxDegrees = 2f)
        assertThat(gentle.rotationY).isWithin(1e-5f).of(2f)
        val steep = TiltMath.anglesFor(100f, 30f, 100f, 60f, maxDegrees = 45f)
        assertThat(steep.rotationY).isWithin(1e-5f).of(TiltMath.MAX_DEGREES)
        assertThat(TiltMath.anglesFor(100f, 30f, 100f, 60f, maxDegrees = -3f)).isEqualTo(TiltAngles.Flat)
    }

    @Test
    fun emptyCardOrBrokenTouchStaysFlat() {
        assertThat(TiltMath.anglesFor(10f, 10f, 0f, 60f)).isEqualTo(TiltAngles.Flat)
        assertThat(TiltMath.anglesFor(10f, 10f, 100f, -1f)).isEqualTo(TiltAngles.Flat)
        assertThat(TiltMath.anglesFor(Float.NaN, 10f, 100f, 60f)).isEqualTo(TiltAngles.Flat)
        assertThat(TiltMath.anglesFor(10f, Float.POSITIVE_INFINITY, 100f, 60f)).isEqualTo(TiltAngles.Flat)
    }

    @Test
    fun movePastTouchSlopIsAScroll() {
        assertThat(TiltMath.isScrollMove(3f, 4f, touchSlop = 8f)).isFalse()
        assertThat(TiltMath.isScrollMove(6f, 6f, touchSlop = 8f)).isTrue()
        assertThat(TiltMath.isScrollMove(0f, -9f, touchSlop = 8f)).isTrue()
    }

    @Test
    fun cameraDistanceScalesWithDensity() {
        assertThat(TiltMath.cameraDistancePx(1f)).isEqualTo(TiltMath.CAMERA_DISTANCE_DP)
        assertThat(TiltMath.cameraDistancePx(3f)).isEqualTo(TiltMath.CAMERA_DISTANCE_DP * 3f)
        assertThat(TiltMath.cameraDistancePx(-2f)).isEqualTo(0f)
    }

    @Test
    fun onlyATiltedCardSinks() {
        assertThat(TiltMath.pressedScale(tilted = true)).isEqualTo(TiltMath.PRESSED_DEPTH_SCALE)
        assertThat(TiltMath.pressedScale(tilted = false)).isEqualTo(1f)
    }

    @Test
    fun tiltWaitsLongerThanATapToStopAFling() {
        assertThat(TiltMath.TILT_DELAY_MS).isAtLeast(80L)
    }
}
