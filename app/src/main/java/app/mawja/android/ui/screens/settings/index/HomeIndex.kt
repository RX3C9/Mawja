package app.mawja.android.ui.screens.settings.index

import app.mawja.android.R
import app.mawja.android.ui.components.settings.SettingAvailability
import app.mawja.android.ui.components.settings.SettingEntry
import app.mawja.android.ui.components.settings.SettingsDestination

/** Options that live directly on the settings list rather than on a page of their own. */
internal object HomeIndex {
    private val home = SettingsDestination.HOME

    val persona =
        SettingEntry(
            key = "home.persona",
            title = R.string.taste_title,
            summary = R.string.taste_summary,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val deepMawja =
        SettingEntry(
            key = "home.deep_flow",
            title = R.string.deep_mawja_mode_title,
            summary = R.string.deep_mawja_mode_subtitle,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val deepMawjaDuration =
        SettingEntry(
            key = "home.deep_flow_duration",
            title = R.string.deep_mawja_expire_duration_title,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val deepMawjaHistory =
        SettingEntry(
            key = "home.deep_flow_history",
            title = R.string.deep_mawja_save_history_title,
            summary = R.string.deep_mawja_save_history_subtitle,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val deepMawjaScrobble =
        SettingEntry(
            key = "home.deep_flow_scrobble",
            title = R.string.deep_mawja_scrobble_title,
            summary = R.string.deep_mawja_scrobble_subtitle,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val deepMawjaOnSearch =
        SettingEntry(
            key = "home.deep_flow_on_search",
            title = R.string.deep_mawja_on_search_title,
            summary = R.string.deep_mawja_on_search_subtitle,
            section = R.string.settings_mawja_engine_header,
            destination = home,
        )
    val checkForUpdates =
        SettingEntry(
            key = "home.updates",
            title = R.string.check_for_updates,
            summary = R.string.check_for_updates_subtitle,
            section = R.string.settings_header_about,
            destination = home,
            availability = SettingAvailability.GithubOnly,
        )
    val support =
        SettingEntry(
            key = "home.support",
            title = R.string.settings_item_support,
            summary = R.string.settings_item_support_subtitle,
            section = R.string.settings_header_about,
            destination = home,
        )

    /** The persona card is found through Your taste's own destination entry, not listed twice. */
    val all = listOf(deepMawja, deepMawjaDuration, deepMawjaHistory, deepMawjaScrobble, deepMawjaOnSearch, checkForUpdates, support)
}
