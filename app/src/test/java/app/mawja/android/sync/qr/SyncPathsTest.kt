// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) Mawja contributors. See NOTICE.md for original authors.

package app.mawja.android.sync.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPathsTest {
    @Test
    fun the_current_path_is_dialled_before_the_legacy_one() {
        assertEquals(listOf("/mawja-sync", "/flow-sync"), SyncPaths.ALL)
        assertEquals(SyncPaths.CURRENT, QrCodec.WS_PATH)
    }

    @Test
    fun hosts_accept_the_current_and_the_legacy_path() {
        assertTrue(SyncPaths.isSyncPath("/mawja-sync"))
        assertTrue(SyncPaths.isSyncPath("/flow-sync"))
        assertTrue(SyncPaths.isSyncPath("/flow-sync?v=1"))
    }

    @Test
    fun other_paths_are_refused() {
        assertFalse(SyncPaths.isSyncPath("/"))
        assertFalse(SyncPaths.isSyncPath("/mawja-sync/extra"))
        assertFalse(SyncPaths.isSyncPath("/sync"))
    }
}
