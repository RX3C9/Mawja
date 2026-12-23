package app.mawja.android.ui.components.musicplayer.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.data.local.PlayerPreferences
import app.mawja.android.player.EnhancedMusicPlayerManager
import app.mawja.android.ui.components.equalizer.EqQuickPanel
import app.mawja.android.ui.components.equalizer.PanelRow
import app.mawja.android.ui.components.layout.navigation.LocalMediaNavigator
import app.mawja.android.ui.components.shared.MawjaModalSheetDefaults
import app.mawja.android.ui.components.shared.MawjaNavRow
import app.mawja.android.ui.components.shared.MawjaRowGroup
import app.mawja.android.ui.components.shared.MawjaSectionHeader
import app.mawja.android.ui.components.shared.MawjaSheetHeader
import app.mawja.android.ui.components.shared.MawjaSwitchRow
import app.mawja.android.ui.components.shared.mawjaRowGroupShape
import app.mawja.android.ui.components.shared.rememberMawjaSheetState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val TEMPO_ROWS = 3
private const val SPEED_STEPS = 34
private const val PITCH_STEPS = 23
private val SliderRowPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/** The music player's audio settings: the equalizer panel, tempo and pitch, and loudness normalisation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSettingsSheet(onDismiss: () -> Unit) {
    val speed by EnhancedMusicPlayerManager.playbackSpeed.collectAsState()
    val pitch by EnhancedMusicPlayerManager.playbackPitch.collectAsState()
    val navigator = LocalMediaNavigator.current
    val context = LocalContext.current
    val preferences = remember { PlayerPreferences(context) }
    val normalizationEnabled by preferences.musicLoudnessNormalizationEnabled.collectAsState(initial = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberMawjaSheetState(),
        modifier = MawjaModalSheetDefaults.modifier,
        contentWindowInsets = MawjaModalSheetDefaults.contentWindowInsets,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
        ) {
            MawjaSheetHeader(title = stringResource(R.string.audio_settings_title), onClose = onDismiss, showDragHandle = false)

            MawjaSectionHeader(stringResource(R.string.equalizer))
            EqQuickPanel(
                onEdit = {
                    onDismiss()
                    navigator.openEqualizer()
                },
            )

            MawjaSectionHeader(stringResource(R.string.label_tempo_pitch))
            MawjaRowGroup {
                PanelRow(shape = mawjaRowGroupShape(0, TEMPO_ROWS)) {
                    SliderRow(
                        label = stringResource(R.string.template_speed, (speed * 100).roundToInt()),
                        value = speed,
                        onValueChange = EnhancedMusicPlayerManager::setPlaybackSpeed,
                        range = 0.25f..2.0f,
                        steps = SPEED_STEPS,
                    )
                }
                PanelRow(shape = mawjaRowGroupShape(1, TEMPO_ROWS)) {
                    SliderRow(
                        label = stringResource(R.string.template_pitch, pitch.roundToInt()),
                        value = pitch,
                        onValueChange = EnhancedMusicPlayerManager::setPlaybackPitch,
                        range = -12f..12f,
                        steps = PITCH_STEPS,
                    )
                }
                MawjaNavRow(
                    title = stringResource(R.string.action_reset),
                    onClick = {
                        EnhancedMusicPlayerManager.setPlaybackSpeed(1f)
                        EnhancedMusicPlayerManager.setPlaybackPitch(0f)
                    },
                    leadingIcon = Icons.Filled.Refresh,
                    showChevron = false,
                    shape = mawjaRowGroupShape(2, TEMPO_ROWS),
                )
            }

            MawjaRowGroup(modifier = Modifier.padding(top = 16.dp)) {
                MawjaSwitchRow(
                    title = stringResource(R.string.music_normalize_volume_title),
                    supportingText = stringResource(R.string.music_normalize_volume_desc),
                    checked = normalizationEnabled,
                    onCheckedChange = { enabled -> scope.launch { preferences.setMusicLoudnessNormalizationEnabled(enabled) } },
                    leadingIcon = Icons.Filled.GraphicEq,
                    shape = mawjaRowGroupShape(0, 1),
                )
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(SliderRowPadding)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Slider(value = value, onValueChange = onValueChange, valueRange = range, steps = steps)
    }
}
