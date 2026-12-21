/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ui.screens.settings.index

import app.mawja.android.R
import app.mawja.android.ui.components.settings.SettingEntry
import app.mawja.android.ui.components.settings.SettingsDestination

/** Orbit: linking the user's own devices, the remote control and downloads from another device. */
internal object OrbitIndex {
    private val page = SettingsDestination.ORBIT

    private fun entry(
        key: String,
        title: Int,
        section: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "orbit.$key",
        title = title,
        summary = summary,
        section = section,
        keywords = R.string.orbit_keywords,
        destination = page,
    )

    val enabled = entry("enabled", R.string.orbit_enabled, R.string.orbit_section_device, R.string.orbit_enabled_summary)
    val thisDevice = entry("this_device", R.string.orbit_this_device, R.string.orbit_section_device)
    val pairShow = entry("pair_show", R.string.orbit_pair_show, R.string.orbit_section_pair, R.string.orbit_pair_show_summary)
    val pairScan = entry("pair_scan", R.string.orbit_pair_scan, R.string.orbit_section_pair, R.string.orbit_pair_scan_summary)
    val pairCode = entry("pair_code", R.string.orbit_pair_code, R.string.orbit_section_pair, R.string.orbit_pair_code_summary)
    val allowDownloads =
        entry("allow_downloads", R.string.orbit_allow_downloads, R.string.orbit_section_downloads, R.string.orbit_allow_downloads_summary)

    val all = listOf(enabled, thisDevice, pairShow, pairScan, pairCode, allowDownloads)
}
