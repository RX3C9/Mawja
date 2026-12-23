package app.mawja.android.ui.screens.settings.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import app.mawja.android.BuildConfig
import app.mawja.android.data.local.PlayerPreferences
import app.mawja.android.data.recommendation.MawjaNeuroEngine
import app.mawja.android.data.recommendation.MawjaPersona
import app.mawja.android.data.update.AppRelease
import app.mawja.android.data.update.UpdateRepository
import app.mawja.android.player.DeepMawjaManager
import app.mawja.android.ui.components.shared.DeepMawjaState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The update check the settings list runs on request; github builds only. */
sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState

    data object Checking : UpdateCheckState

    data object UpToDate : UpdateCheckState

    data object Failed : UpdateCheckState

    data class Available(
        val release: AppRelease,
    ) : UpdateCheckState
}

@HiltViewModel
class SettingsHomeViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val playerPreferences: PlayerPreferences,
        private val updates: UpdateRepository,
    ) : ViewModel() {
        val deepMawja: StateFlow<DeepMawjaState> =
            combine(
                playerPreferences.deepMawjaActive,
                playerPreferences.deepMawjaActivatedAt,
                playerPreferences.deepMawjaExpireHours,
                playerPreferences.deepMawjaSaveToHistory,
                playerPreferences.deepMawjaScrobble,
            ) { active, activatedAt, expireHours, saveToHistory, scrobble ->
                DeepMawjaState(active, activatedAt, expireHours, saveToHistory, scrobble)
            }.combine(playerPreferences.deepMawjaOnSearch) { state, onSearch ->
                state.copy(showOnSearch = onSearch)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DeepMawjaState())

        private val _persona = MutableStateFlow<MawjaPersona?>(null)
        val persona: StateFlow<MawjaPersona?> = _persona.asStateFlow()

        private val _updateCheck = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
        val updateCheck: StateFlow<UpdateCheckState> = _updateCheck.asStateFlow()

        init {
            refreshPersona()
        }

        /** Re-reads the persona; the engine exposes no stream, so the list refreshes it when shown. */
        fun refreshPersona() {
            viewModelScope.launch {
                _persona.value = runCatching { MawjaNeuroEngine.getPersona(MawjaNeuroEngine.getBrainSnapshot()) }.getOrNull()
            }
        }

        fun setDeepMawjaEnabled(enabled: Boolean) {
            viewModelScope.launch { DeepMawjaManager.setEnabled(context, enabled) }
        }

        fun setDeepMawjaExpireHours(hours: Int) {
            viewModelScope.launch { playerPreferences.setDeepMawjaExpireHours(hours) }
        }

        fun setDeepMawjaSaveToHistory(enabled: Boolean) {
            viewModelScope.launch { playerPreferences.setDeepMawjaSaveToHistory(enabled) }
        }

        fun setDeepMawjaScrobble(enabled: Boolean) {
            viewModelScope.launch { playerPreferences.setDeepMawjaScrobble(enabled) }
        }

        fun setDeepMawjaOnSearch(enabled: Boolean) {
            viewModelScope.launch { playerPreferences.setDeepMawjaOnSearch(enabled) }
        }

        fun checkForUpdates() {
            if (!BuildConfig.UPDATER_ENABLED || _updateCheck.value == UpdateCheckState.Checking) return
            _updateCheck.value = UpdateCheckState.Checking
            viewModelScope.launch {
                val result =
                    runCatching { updates.fetch() }
                        .fold(
                            onSuccess = { info -> info?.let { UpdateCheckState.Available(it) } ?: UpdateCheckState.UpToDate },
                            onFailure = { UpdateCheckState.Failed },
                        )
                _updateCheck.value = result
            }
        }

        fun consumeUpdateCheck() {
            _updateCheck.update { if (it == UpdateCheckState.Checking) it else UpdateCheckState.Idle }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
