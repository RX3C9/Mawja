package app.mawja.android.ui.screens.settings.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import app.mawja.android.BuildConfig
import app.mawja.android.R
import app.mawja.android.data.recommendation.MawjaPersona
import app.mawja.android.ui.components.settings.SettingsDestination
import app.mawja.android.ui.components.settings.SettingsGroupScope
import app.mawja.android.ui.components.settings.SettingsListScope
import app.mawja.android.ui.components.settings.SettingsTarget
import app.mawja.android.ui.components.settings.nav
import app.mawja.android.ui.components.settings.switch
import app.mawja.android.ui.components.shared.DeepMawjaState
import app.mawja.android.ui.components.shared.MawjaNavRow
import app.mawja.android.ui.components.shared.MawjaSwitchRow
import app.mawja.android.ui.components.shared.deepMawjaStatus
import app.mawja.android.ui.screens.settings.index.DestinationIndex
import app.mawja.android.ui.screens.settings.index.HomeIndex
import app.mawja.android.ui.screens.settings.account.AccountEntryCard

@Immutable
internal data class SettingsHomeState(
    val selected: SettingsDestination?,
    val persona: MawjaPersona?,
    val deepMawja: DeepMawjaState,
    /** Shown on the update row while a check the user started is running; null when idle. */
    val updateCheckingLabel: String?,
    /** Attached to the [selected] page's row, so a host can return focus to it. */
    val selectedRowFocus: FocusRequester? = null,
)

internal class SettingsHomeActions(
    val onOpen: (SettingsTarget) -> Unit,
    val onOpenDonations: () -> Unit,
    val onDeepMawjaChange: (Boolean) -> Unit,
    val onDurationClick: () -> Unit,
    val onSaveHistoryChange: (Boolean) -> Unit,
    val onScrobbleChange: (Boolean) -> Unit,
    val onShowOnSearchChange: (Boolean) -> Unit,
    val onCheckForUpdates: () -> Unit,
)

/** The settings list when no search is running. */
internal fun SettingsListScope.homeContent(
    state: SettingsHomeState,
    actions: SettingsHomeActions,
) {
    // Mawja: the account card comes first; a guest sees guest mode and the way to sign in.
    item("home.mawja_account") {
        AccountEntryCard(
            selected = state.selected == SettingsDestination.ACCOUNT,
            onOpen = { actions.onOpen(SettingsTarget(SettingsDestination.ACCOUNT)) },
            modifier = state.selectedFocusModifier(SettingsDestination.ACCOUNT),
        )
    }
    item(HomeIndex.persona.key) {
        PersonaEntryCard(
            persona = state.persona,
            selected = state.selected == SettingsDestination.TASTE,
            onOpen = { actions.onOpen(SettingsTarget(SettingsDestination.TASTE)) },
            modifier = state.selectedFocusModifier(SettingsDestination.TASTE),
        )
    }

    fun SettingsGroupScope.page(destination: SettingsDestination) =
        nav(
            entry = DestinationIndex.entry(destination),
            onClick = { actions.onOpen(SettingsTarget(destination)) },
            icon = destinationIcon(destination),
            selected = state.selected == destination,
            showChevron = state.selected == null,
            modifier = state.selectedFocusModifier(destination),
        )

    group(key = "home.engine", header = R.string.settings_mawja_engine_header) {
        row(HomeIndex.deepMawja.key) { shape ->
            MawjaSwitchRow(
                title = stringResource(HomeIndex.deepMawja.title),
                supportingText = deepMawjaStatus(state.deepMawja) ?: stringResource(R.string.deep_mawja_mode_subtitle),
                checked = state.deepMawja.active,
                onCheckedChange = actions.onDeepMawjaChange,
                leadingIcon = HomeRowIcons.DeepMawja,
                shape = shape,
            )
        }
        row(HomeIndex.deepMawjaDuration.key) { shape ->
            MawjaNavRow(
                title = stringResource(HomeIndex.deepMawjaDuration.title),
                supportingText = deepMawjaDurationLabel(state.deepMawja.expireHours),
                onClick = actions.onDurationClick,
                leadingIcon = HomeRowIcons.DeepMawjaDuration,
                shape = shape,
            )
        }
        switch(
            HomeIndex.deepMawjaHistory,
            checked = state.deepMawja.saveToHistory,
            onCheckedChange = actions.onSaveHistoryChange,
            icon = HomeRowIcons.DeepMawjaHistory,
        )
        switch(
            HomeIndex.deepMawjaScrobble,
            checked = state.deepMawja.scrobble,
            onCheckedChange = actions.onScrobbleChange,
            icon = HomeRowIcons.DeepMawjaScrobble,
        )
        switch(
            HomeIndex.deepMawjaOnSearch,
            checked = state.deepMawja.showOnSearch,
            onCheckedChange = actions.onShowOnSearchChange,
            icon = HomeRowIcons.DeepMawjaOnSearch,
        )
        page(SettingsDestination.TOPICS)
    }
    group(key = "home.look", header = R.string.settings_group_look) {
        page(SettingsDestination.APPEARANCE)
        page(SettingsDestination.ACCESSIBILITY)
        page(SettingsDestination.LANGUAGE_REGION)
        page(SettingsDestination.WIDGETS)
    }
    group(key = "home.watching", header = R.string.settings_group_watching) {
        page(SettingsDestination.PLAYBACK)
        page(SettingsDestination.QUALITY)
        page(SettingsDestination.CONTENT)
        page(SettingsDestination.INTEGRATIONS)
    }
    group(key = "home.data", header = R.string.settings_group_data) {
        page(SettingsDestination.BACKUP)
        page(SettingsDestination.SYNC)
        page(SettingsDestination.ORBIT)
        page(SettingsDestination.HISTORY)
        page(SettingsDestination.DOWNLOADS)
    }
    group(key = "home.system", header = R.string.settings_group_system) {
        page(SettingsDestination.NOTIFICATIONS)
        page(SettingsDestination.NETWORK)
        page(SettingsDestination.WELLBEING)
        page(SettingsDestination.ISLAMIC)
        page(SettingsDestination.LAB)
    }
    group(key = "home.about", header = R.string.settings_header_about) {
        page(SettingsDestination.ABOUT)
        page(SettingsDestination.DIAGNOSTICS)
        if (BuildConfig.UPDATER_ENABLED) {
            nav(
                HomeIndex.checkForUpdates,
                onClick = actions.onCheckForUpdates,
                value = state.updateCheckingLabel,
                enabled = state.updateCheckingLabel == null,
                showChevron = false,
                icon = HomeRowIcons.Updates,
            )
        }
        nav(HomeIndex.support, onClick = actions.onOpenDonations, icon = HomeRowIcons.Support)
    }
}

private fun SettingsHomeState.selectedFocusModifier(destination: SettingsDestination): Modifier =
    selectedRowFocus?.takeIf { selected == destination }?.let { Modifier.focusRequester(it) } ?: Modifier
