/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.components.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.mawja.android.ui.theme.EffectLevel
import app.mawja.android.ui.theme.LocalEffectLevel

/*
 * Nile shared-element hero (AGENTS.md, motion depth): a playlist's artwork on a Library shelf grows
 * into the playlist page's header artwork. MawjaApp wraps its NavHost in a SharedTransitionLayout
 * and provides the scope here; each destination that takes part provides its own animated scope with
 * [ProvideNavAnimatedScope]. Outside FULL, or wherever either scope is missing, [mawjaSharedHero]
 * returns the modifier unchanged, so the default look and navigation are untouched.
 */

/** The SharedTransitionLayout around the app's NavHost; null outside it. */
val LocalMawjaSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The current navigation destination's enter/exit scope; null outside a participating destination. */
val LocalMawjaNavAnimatedScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** Keys both ends of one hero use; anything else never matches. */
object SharedHeroKeys {
    fun playlistArtwork(playlistId: String): String = "playlist-artwork:$playlistId"
}

/** Lets [content] (one navigation destination) take part in shared hero transitions. */
@Composable
fun ProvideNavAnimatedScope(
    scope: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalMawjaNavAnimatedScope provides scope, content = content)
}

/** Marks this node as the hero for [key] at the full effect budget; a no-op everywhere else. */
@Composable
fun Modifier.mawjaSharedHero(key: Any): Modifier {
    val transitionScope = LocalMawjaSharedTransitionScope.current ?: return this
    val animatedScope = LocalMawjaNavAnimatedScope.current ?: return this
    if (LocalEffectLevel.current != EffectLevel.FULL) return this
    return with(transitionScope) {
        this@mawjaSharedHero.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = animatedScope,
        )
    }
}
