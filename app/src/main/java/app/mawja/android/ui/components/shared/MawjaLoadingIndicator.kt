// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 A-EDev
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.ui.components.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Full-surface loading state. Only ever composed while a surface has nothing else to show, so the
 * indicator morph runs while it is on screen and leaves the tree with it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MawjaLoadingIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        // Mawja: first loads show the wave loader instead of the expressive morph.
        WaveLoadingIndicator()
    }
}

/**
 * Inline loading row for a feed continuation or a paged list tail.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MawjaFeedProgress(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator()
    }
}
