package app.mawja.android.ui.components.shorts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.NotInterested
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.data.local.PlayerPreferences
import app.mawja.android.data.model.ShortVideo
import app.mawja.android.data.shorts.ShortVideoQuality
import app.mawja.android.player.shorts.ShortsPlayerPool
import app.mawja.android.player.stream.VideoCodecUtils
import app.mawja.android.ui.components.shared.MawjaBottomSheet
import app.mawja.android.ui.components.shared.MawjaNavRow
import app.mawja.android.ui.components.shared.MawjaRowGroup
import app.mawja.android.ui.components.shared.MawjaSectionHeader
import app.mawja.android.ui.components.shared.MawjaSheetHeader
import app.mawja.android.ui.components.shared.MawjaSwitchRow
import app.mawja.android.ui.components.shared.MediaAudioTrackRow
import app.mawja.android.ui.components.shared.MediaPlaybackSpeedPicker
import app.mawja.android.ui.components.shared.audioTrackBitrateLabel
import app.mawja.android.ui.components.shared.audioTrackFallbackLabel
import app.mawja.android.ui.components.shared.defaultSheetExpandedHeight
import app.mawja.android.ui.components.shared.mawjaRowGroupShape
import app.mawja.android.ui.components.shared.playbackSpeedLabel
import app.mawja.android.ui.components.shared.rememberMawjaBottomSheetState
import app.mawja.android.ui.components.videoplayer.settings.PlayerSettingsQualityPage
import app.mawja.android.ui.screens.shorts.ShortsViewModel
import kotlinx.coroutines.launch

private val SheetContentVerticalPadding = 12.dp
private val HeaderContentPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)
private val LoadingPadding = 32.dp
private val EmptyPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
private const val HEADER_DIVIDER_ALPHA = 0.4f
private const val THIS_SHORT_ROWS = 4

/**
 * The reel's settings: the same paged sheet the video player uses, one instance whose pages swap in
 * place behind a header with a back arrow. Hosted by the screen beside the pager.
 */
@Composable
internal fun ShortsSettingsSheet(
    short: ShortVideo,
    settings: ShortsReelSettings,
    state: ShortsSettingsSheetState,
    playerPool: ShortsPlayerPool,
    viewModel: ShortsViewModel,
    playerPreferences: PlayerPreferences,
    onWantMore: () -> Unit,
    onNotInterested: () -> Unit,
    onBlockChannel: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    expandedHeight: Dp? = null,
    onSheetProgressChange: (Float) -> Unit = {},
    bottomContentPadding: Dp = 0.dp,
) {
    val sheetState = rememberMawjaBottomSheetState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val pageIndex = state.targetIndex
    val title =
        when (state.page) {
            ShortsSettingsPage.Main -> stringResource(R.string.cd_more_options)
            ShortsSettingsPage.Quality -> stringResource(R.string.shorts_quality)
            ShortsSettingsPage.Speed -> stringResource(R.string.shorts_playback_speed)
            ShortsSettingsPage.Audio -> stringResource(R.string.shorts_audio_track)
        }
    val backPage = ShortsSettingsPage.Main.takeIf { state.page != ShortsSettingsPage.Main }

    fun withStreams(block: suspend () -> Unit) {
        if (state.isLoadingStreams) return
        state.isLoadingStreams = true
        scope.launch {
            try {
                block()
            } finally {
                state.isLoadingStreams = false
            }
        }
    }

    fun openQuality() {
        state.page = ShortsSettingsPage.Quality
        if (state.availableQualities.isNotEmpty()) return
        withStreams {
            state.availableQualities = viewModel.availableQualities(short.id)
            val activeFormat = playerPool.ownedPlayer(pageIndex, short.id)?.videoFormat
            val active =
                findActiveShortQuality(
                    qualities = state.availableQualities,
                    currentVideoUrl = playerPool.getVideoUrlForIndex(pageIndex, short.id),
                    activeVideoWidth = activeFormat?.width ?: 0,
                    activeVideoHeight = activeFormat?.height ?: 0,
                    activeCodecKey = activeFormat?.let { VideoCodecUtils.codecKeyFromMimeType(it.fullMimeType()) },
                )
            state.selectedQualityHeight = active?.heightClass ?: -1
            state.selectedQualityUrl = active?.videoUrl
        }
    }

    fun openAudio() {
        state.page = ShortsSettingsPage.Audio
        if (state.availableAudioTracks.isNotEmpty()) return
        withStreams { state.availableAudioTracks = viewModel.availableAudioTracks(short.id) }
    }

    MawjaBottomSheet(
        onDismiss = onDismiss,
        state = sheetState,
        expandedHeight = expandedHeight ?: defaultSheetExpandedHeight(),
        dismissOnOutsideTap = true,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.surface,
        onBack = backPage?.let { page -> { state.page = page } },
        onProgressChange = onSheetProgressChange,
        header = { dragModifier ->
            MawjaSheetHeader(
                title = title,
                onClose = { sheetState.dismiss() },
                modifier = dragModifier,
                onBack = backPage?.let { page -> { state.page = page } },
                contentPadding = HeaderContentPadding,
                closeButtonSize = null,
                dividerAlpha = HEADER_DIVIDER_ALPHA,
            )
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = SheetContentVerticalPadding, bottom = SheetContentVerticalPadding + bottomContentPadding),
        ) {
            when (state.page) {
                ShortsSettingsPage.Main -> {
                    ShortsSettingsMainPage(
                        settings = settings,
                        onWantMore = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            sheetState.dismiss(onWantMore)
                        },
                        onNotInterested = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            sheetState.dismiss(onNotInterested)
                        },
                        onBlockChannel = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            sheetState.dismiss(onBlockChannel)
                        },
                        onDownload = { sheetState.dismiss(onDownload) },
                        onQuality = ::openQuality,
                        onSpeed = { state.page = ShortsSettingsPage.Speed },
                        onAudio = ::openAudio,
                        onAmbientModeToggle = { enabled -> scope.launch { playerPreferences.setVideoAmbientModeEnabled(enabled) } },
                    )
                }

                ShortsSettingsPage.Quality -> {
                    ShortsQualityPage(
                        state = state,
                        groupedByResolution = settings.groupedQualitySelectorEnabled,
                        onQualitySelected = { quality ->
                            playerPool.reloadWithVideoUrl(pageIndex, short.id, quality.videoUrl, quality.dashManifest)
                            state.selectedQualityHeight = quality.heightClass
                            state.selectedQualityUrl = quality.videoUrl
                            sheetState.dismiss()
                        },
                    )
                }

                ShortsSettingsPage.Speed -> {
                    MediaPlaybackSpeedPicker(
                        currentSpeed = settings.playbackSpeed,
                        sliderEnabled = settings.speedSliderEnabled,
                        customSpeedsEnabled = settings.customSpeedsEnabled,
                        customSpeedPresetsRaw = settings.customSpeedPresetsRaw,
                        onSpeedSelected = playerPool::setBasePlaybackSpeed,
                        onSliderSelectionFinished = { speed -> scope.launch { playerPreferences.setShortsPlaybackSpeed(speed) } },
                        onSpeedRowSelected = { speed ->
                            scope.launch { playerPreferences.setShortsPlaybackSpeed(speed) }
                            sheetState.dismiss()
                        },
                    )
                }

                ShortsSettingsPage.Audio -> {
                    ShortsAudioPage(
                        state = state,
                        onTrackSelected = { index ->
                            val track = state.availableAudioTracks[index]
                            playerPool.reloadWithAudioUrl(pageIndex, short.id, track.url, track.dashManifest)
                            state.selectedAudioIndex = index
                            sheetState.dismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortsSettingsMainPage(
    settings: ShortsReelSettings,
    onWantMore: () -> Unit,
    onNotInterested: () -> Unit,
    onBlockChannel: () -> Unit,
    onDownload: () -> Unit,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onAudio: () -> Unit,
    onAmbientModeToggle: (Boolean) -> Unit,
) {
    MawjaSectionHeader(stringResource(R.string.shorts_settings_this_short))
    MawjaRowGroup {
        MawjaNavRow(
            leadingIcon = Icons.Rounded.ThumbUp,
            title = stringResource(R.string.action_want_more),
            shape = mawjaRowGroupShape(0, THIS_SHORT_ROWS),
            onClick = onWantMore,
        )
        MawjaNavRow(
            leadingIcon = Icons.Rounded.NotInterested,
            title = stringResource(R.string.action_not_interested),
            shape = mawjaRowGroupShape(1, THIS_SHORT_ROWS),
            onClick = onNotInterested,
        )
        MawjaNavRow(
            leadingIcon = Icons.Rounded.Block,
            title = stringResource(R.string.dont_show_channel),
            supportingText = stringResource(R.string.dont_show_channel_desc),
            shape = mawjaRowGroupShape(2, THIS_SHORT_ROWS),
            onClick = onBlockChannel,
        )
        MawjaNavRow(
            leadingIcon = Icons.Filled.Download,
            title = stringResource(R.string.download_video),
            shape = mawjaRowGroupShape(3, THIS_SHORT_ROWS),
            onClick = onDownload,
        )
    }

    MawjaSectionHeader(stringResource(R.string.video))
    MawjaRowGroup {
        MawjaNavRow(
            leadingIcon = Icons.Filled.HighQuality,
            title = stringResource(R.string.shorts_quality),
            shape = mawjaRowGroupShape(0, 1),
            onClick = onQuality,
        )
    }

    MawjaSectionHeader(stringResource(R.string.playback_header))
    MawjaRowGroup {
        MawjaNavRow(
            leadingIcon = Icons.Filled.Speed,
            title = stringResource(R.string.shorts_playback_speed),
            trailingText = playbackSpeedLabel(settings.playbackSpeed),
            shape = mawjaRowGroupShape(0, 1),
            onClick = onSpeed,
        )
    }

    MawjaSectionHeader(stringResource(R.string.audio_settings_title))
    MawjaRowGroup {
        MawjaNavRow(
            leadingIcon = Icons.Filled.AudioFile,
            title = stringResource(R.string.shorts_audio_track),
            shape = mawjaRowGroupShape(0, 1),
            onClick = onAudio,
        )
    }

    MawjaSectionHeader(stringResource(R.string.player_settings_display))
    MawjaRowGroup {
        MawjaSwitchRow(
            leadingIcon = ImageVector.vectorResource(R.drawable.ic_ambient_mode),
            title = stringResource(R.string.player_settings_ambient_mode),
            checked = settings.ambientModeEnabled,
            shape = mawjaRowGroupShape(0, 1),
            onCheckedChange = onAmbientModeToggle,
        )
    }
}

@Composable
private fun ShortsQualityPage(
    state: ShortsSettingsSheetState,
    groupedByResolution: Boolean,
    onQualitySelected: (ShortVideoQuality) -> Unit,
) {
    if (state.isLoadingStreams) {
        SheetLoading()
        return
    }
    val qualities = state.availableQualities
    val options = remember(qualities) { qualities.map(ShortVideoQuality::toQualityOption) }
    val selectedKey = state.selectedQualityUrl ?: qualities.firstOrNull { it.heightClass == state.selectedQualityHeight }?.videoUrl
    PlayerSettingsQualityPage(
        availableQualities = options,
        currentQuality = -1,
        currentQualityKey = selectedKey,
        useGroupedQualitySelector = groupedByResolution,
        onQualitySelected = { option -> qualities.firstOrNull { it.videoUrl == option.streamKey }?.let(onQualitySelected) },
    )
}

@Composable
private fun ShortsAudioPage(
    state: ShortsSettingsSheetState,
    onTrackSelected: (Int) -> Unit,
) {
    if (state.isLoadingStreams) {
        SheetLoading()
        return
    }
    val tracks = state.availableAudioTracks
    if (tracks.isEmpty()) {
        Text(
            text = stringResource(R.string.shorts_no_audio_tracks),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(EmptyPadding),
        )
        return
    }
    MawjaRowGroup {
        tracks.forEachIndexed { index, track ->
            MediaAudioTrackRow(
                label = track.label.ifBlank { audioTrackFallbackLabel(index) },
                supportingText = audioTrackBitrateLabel(track.bitrate),
                selected = index == state.selectedAudioIndex,
                shape = mawjaRowGroupShape(index, tracks.size),
                onClick = { onTrackSelected(index) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SheetLoading() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(LoadingPadding),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator()
    }
}

/** The MIME string the codec helpers expect, rebuilt from the halves Media3 keeps apart. */
private fun androidx.media3.common.Format.fullMimeType(): String =
    buildString {
        append(sampleMimeType.orEmpty())
        codecs?.takeIf { it.isNotBlank() }?.let { codecs ->
            append("; codecs=\"")
            append(codecs)
            append('"')
        }
    }
