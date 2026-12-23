// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 A-EDev
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.ui.components.shared

import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import app.mawja.android.accessibility.MawjaAccessibility

private const val MARQUEE_PASSES = 1
private const val MARQUEE_START_DELAY_MILLIS = 1200

/**
 * The single marquee every scrolling title uses. One pass after a short pause, then it rests:
 * a lane of long titles animates for a few seconds when it appears, not for as long as it is on
 * screen, and a title that scrolls away during the pause never starts at all.
 */
fun Modifier.titleMarquee(): Modifier =
    if (MawjaAccessibility.reduceMotionNow()) {
        // Reduce motion (#163): the title ellipsizes and stays put.
        this
    } else {
        basicMarquee(
            iterations = MARQUEE_PASSES,
            initialDelayMillis = MARQUEE_START_DELAY_MILLIS,
        )
    }
