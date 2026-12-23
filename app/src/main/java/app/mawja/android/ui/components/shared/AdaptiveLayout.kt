// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 A-EDev
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mawja.android.ui.theme.Dimensions
import app.mawja.android.ui.utils.LocalWindowSizeClass
import app.mawja.android.ui.utils.isExpandedWidth
import app.mawja.android.ui.utils.isMediumWidth

/** Widest a single column of rows grows, so it stays readable on a tablet or an unfolded foldable. */
val MawjaMaxContentWidth: Dp = 720.dp

private val MinLaneItemWidth = 240.dp
private val MinHeroArtworkSize = 180.dp
private val MaxHeroArtworkSize = 240.dp
private const val HERO_ARTWORK_FRACTION = 0.55f

/**
 * Width available to an adaptive section, measured from the window rather than the display so
 * split-screen and freeform windows lay out like the narrow devices they behave as.
 */
@Composable
fun mawjaWindowWidth(): Dp {
    val density = LocalDensity.current
    val width = LocalWindowInfo.current.containerSize.width
    return with(density) { width.toDp() }
}

/**
 * Width of one card in a horizontally scrolling lane of wide items: fills a phone with [peek] of
 * the next card showing, and stops growing at [maxWidth] on wider windows.
 */
@Composable
fun mawjaLaneItemWidth(
    maxWidth: Dp,
    peek: Dp = 40.dp,
): Dp = mawjaLaneItemWidthFor(mawjaWindowWidth(), maxWidth, peek)

fun mawjaLaneItemWidthFor(
    windowWidth: Dp,
    maxWidth: Dp,
    peek: Dp,
): Dp = (windowWidth - Dimensions.ContentPaddingHorizontal * 2 - peek).coerceIn(MinLaneItemWidth, maxWidth)

@Composable
fun mawjaGridColumns(
    compact: Int,
    medium: Int,
    expanded: Int,
): Int {
    val windowSizeClass = LocalWindowSizeClass.current
    return when {
        windowSizeClass.isExpandedWidth -> expanded
        windowSizeClass.isMediumWidth -> medium
        else -> compact
    }
}

@Composable
fun mawjaGridCellWidth(
    columns: Int,
    gap: Dp = Dimensions.ItemSpacing,
): Dp = mawjaGridCellWidthFor(mawjaWindowWidth(), columns, gap)

fun mawjaGridCellWidthFor(
    windowWidth: Dp,
    columns: Int,
    gap: Dp,
): Dp = (windowWidth - Dimensions.ContentPaddingHorizontal * 2 - gap * (columns - 1)) / columns

/**
 * Artwork size for a collection or artist header: over half a phone, capped on wider windows so a
 * tablet header stays a header rather than a poster.
 */
@Composable
fun mawjaHeroArtworkSize(): Dp = mawjaHeroArtworkSizeFor(mawjaWindowWidth())

fun mawjaHeroArtworkSizeFor(windowWidth: Dp): Dp = (windowWidth * HERO_ARTWORK_FRACTION).coerceIn(MinHeroArtworkSize, MaxHeroArtworkSize)
