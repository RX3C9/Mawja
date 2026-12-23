// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.sync.qr

/**
 * WebSocket paths for MAWJA-SYNC/1. Hosts listen on every path in [ALL] and scanners dial [CURRENT]
 * first, then [LEGACY], so a new build pairs with an older build or the desktop app either way.
 */
object SyncPaths {
    const val CURRENT = "/mawja-sync"

    /** The path older builds and the desktop app listen on. Kept for wire compatibility only. */
    const val LEGACY = "/flow-sync"

    val ALL: List<String> = listOf(CURRENT, LEGACY)

    /** True for a request path one of our hosts answers, query string ignored. */
    fun isSyncPath(path: String): Boolean = path.substringBefore('?') in ALL
}
