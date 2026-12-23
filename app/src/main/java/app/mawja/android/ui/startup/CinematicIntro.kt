/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.startup

import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import app.mawja.android.ui.screens.home.MAWJA_WAVE_GLYPH_PATH
import app.mawja.android.ui.theme.EffectLevel
import app.mawja.android.ui.theme.LocalEffectLevel
import app.mawja.android.ui.theme.LocalMawjaDepth
import app.mawja.android.ui.theme.LocalReduceMotion

/** The user's Appearance > Style switch for the cinematic intro (on by default; it only ever plays on premium themes). */
object CinematicIntroSettings {
    private const val PREFS = "mawja_intro"
    private const val KEY_ENABLED = "cinematic_intro"

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(
        context: Context,
        on: Boolean,
    ) = prefs(context).edit { putBoolean(KEY_ENABLED, on) }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Once per process: an activity recreated by rotation or a theme change never replays the intro. */
private object IntroOnce {
    @Volatile
    var decided = false
}

/**
 * The cinematic wave-M intro (Nile, premium themes at the full effect budget only): the glyph's
 * outline draws itself in, fills, a ripple ring spreads from it and the mark drifts slightly against
 * it, then the whole overlay fades into the app, all within [IntroPolicy.DURATION_MS].
 *
 * Drawn above the app in MainActivity. While the splash still covers the window the overlay rests
 * as a plain background; once [isContentReady] the cold-start budget decides whether it plays or
 * simply disappears. It never takes input or accessibility focus, so the app is usable at once.
 */
@Composable
fun CinematicIntroHost(isContentReady: () -> Boolean) {
    val context = LocalContext.current
    val level = LocalEffectLevel.current
    val reduceMotion = LocalReduceMotion.current
    // Everything but the cold-start time is known now, so the overlay is up (under the splash) from
    // the first frame instead of popping over content that was already visible.
    var visible by remember {
        val alreadyDecided = IntroOnce.decided
        IntroOnce.decided = true
        mutableStateOf(
            IntroPolicy.shouldPlay(level, CinematicIntroSettings.isEnabled(context), reduceMotion, alreadyDecided, coldStartMs = 0L),
        )
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!visible) return@LaunchedEffect
        val waitStart = SystemClock.uptimeMillis()
        while (!isContentReady() && SystemClock.uptimeMillis() - waitStart < READY_WAIT_MS) withFrameMillis { }
        val coldStart = IntroPolicy.coldStartMs(Process.getStartUptimeMillis(), SystemClock.uptimeMillis())
        if (coldStart in 0..IntroPolicy.COLD_START_BUDGET_MS) {
            progress.animateTo(1f, tween(durationMillis = IntroPolicy.DURATION_MS, easing = LinearEasing))
        }
        visible = false
    }
    if (!visible) return

    val scheme = MaterialTheme.colorScheme
    val rippleAlpha = LocalMawjaDepth.current.shadowTintAlpha
    val glyph = remember { PathParser().parsePathString(MAWJA_WAVE_GLYPH_PATH).toPath() }
    val measure = remember(glyph) { PathMeasure().apply { setPath(glyph, false) } }
    val segment = remember { Path() }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clearAndSetSemantics { }
                .graphicsLayer { alpha = IntroPolicy.overlayAlpha(progress.value) }
                .background(scheme.background),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = progress.value
            val markSize = MARK_SIZE.toPx()
            val ripple = IntroPolicy.rippleFraction(t)
            if (ripple > 0f) {
                drawCircle(
                    color = scheme.primary.copy(alpha = rippleAlpha * (1f - ripple)),
                    radius = markSize * 0.5f + size.minDimension * 0.4f * ripple,
                    center = center,
                    style = Stroke(width = RIPPLE_STROKE.toPx()),
                )
            }
            // Parallax: the mark drifts up a little while the ripple stays centred.
            val drift = IntroPolicy.parallax(t) * PARALLAX_DRIFT.toPx()
            translate(left = center.x - markSize / 2f, top = center.y - markSize / 2f - drift) {
                scale(scale = markSize / GLYPH_VIEWPORT, pivot = Offset.Zero) {
                    segment.reset()
                    measure.getSegment(0f, measure.length * IntroPolicy.strokeFraction(t), segment, true)
                    drawPath(
                        path = segment,
                        color = scheme.primary,
                        style = Stroke(width = GLYPH_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    val fill = IntroPolicy.fillAlpha(t)
                    if (fill > 0f) drawPath(path = glyph, color = scheme.primary.copy(alpha = fill))
                }
            }
        }
    }
}

/** The splash holds at most this long (SplashController); the intro never waits beyond it. */
private const val READY_WAIT_MS = 2_500L
private const val GLYPH_VIEWPORT = 24f

/** Stroke width in the glyph's 24-unit viewport. */
private const val GLYPH_STROKE = 0.5f
private val MARK_SIZE = 112.dp
private val RIPPLE_STROKE = 2.dp
private val PARALLAX_DRIFT = 6.dp
