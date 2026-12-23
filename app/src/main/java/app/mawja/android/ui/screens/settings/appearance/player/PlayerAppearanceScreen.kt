package app.mawja.android.ui.screens.settings.appearance.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mawja.android.R
import app.mawja.android.data.local.DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP
import app.mawja.android.data.local.DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP
import app.mawja.android.data.local.GestureOverlayStyle
import app.mawja.android.data.local.MAX_FULLSCREEN_SEEKBAR_PADDING_DP
import app.mawja.android.data.local.MAX_PORTRAIT_SEEKBAR_PADDING_DP
import app.mawja.android.data.local.MiniBarSwipeAction
import app.mawja.android.data.local.MusicPlainControlColors
import app.mawja.android.data.local.MusicPlayerBackgroundStyle
import app.mawja.android.data.local.ScrubPreviewStyle
import app.mawja.android.data.local.SeekbarPaddingMode
import app.mawja.android.data.local.ShortsPlayerUiMode
import app.mawja.android.data.local.SliderStyle
import app.mawja.android.data.local.resolveSeekbarHorizontalPaddingDp
import app.mawja.android.ui.components.musicplayer.common.canTurnLight
import app.mawja.android.ui.components.musicplayer.live.LiveBackgroundGate
import app.mawja.android.ui.components.musicplayer.live.LiveBackgroundStyle
import app.mawja.android.ui.components.musicplayer.live.LiveBackgroundUpsellSheet
import app.mawja.android.ui.components.musicplayer.live.LiveBackgroundViewModel
import app.mawja.android.ui.components.musicplayer.live.liveLabelRes
import app.mawja.android.ui.components.settings.SettingEntry
import app.mawja.android.ui.components.settings.SettingsDestination
import app.mawja.android.ui.components.settings.SettingsGroupScope
import app.mawja.android.ui.components.settings.SettingsPage
import app.mawja.android.ui.components.settings.SettingsPreviewSheet
import app.mawja.android.ui.components.settings.SettingsTarget
import app.mawja.android.ui.components.settings.nav
import app.mawja.android.ui.components.settings.slider
import app.mawja.android.ui.components.settings.switch
import app.mawja.android.ui.components.settings.toggleGroup
import app.mawja.android.ui.components.shared.MawjaToggleOption
import app.mawja.android.ui.components.shared.labelRes
import app.mawja.android.ui.screens.settings.index.PlayerAppearanceIndex
import kotlin.math.roundToInt

private const val SEEKBAR_STEP_DP = 4
private val PortraitSeekbarModes = listOf(SeekbarPaddingMode.SPACED, SeekbarPaddingMode.FULL_WIDTH, SeekbarPaddingMode.CUSTOM)
private val FullscreenSeekbarModes = listOf(SeekbarPaddingMode.FULL_WIDTH, SeekbarPaddingMode.DEFAULT, SeekbarPaddingMode.CUSTOM)

private enum class PreviewSheet { SLIDER, BACKGROUND, LIVE_BACKGROUND, GESTURE, SWIPE_LEFT, SWIPE_RIGHT }

/**
 * How the players look: seek bar, music background, video player surfaces, Shorts overlay and the
 * mini player. What the players do — gestures, speeds, autoplay — lives under Player & playback.
 */
@Composable
internal fun PlayerAppearanceScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit = {},
    viewModel: PlayerAppearanceViewModel = hiltViewModel(),
    liveBackgroundViewModel: LiveBackgroundViewModel = hiltViewModel(),
) {
    val sliderStyle by viewModel.sliderStyle.collectAsStateWithLifecycle()
    val portraitMode by viewModel.portraitSeekbarMode.collectAsStateWithLifecycle()
    val portraitCustom by viewModel.portraitSeekbarCustom.collectAsStateWithLifecycle()
    val fullscreenMode by viewModel.fullscreenSeekbarMode.collectAsStateWithLifecycle()
    val fullscreenCustom by viewModel.fullscreenSeekbarCustom.collectAsStateWithLifecycle()
    val scrubPreview by viewModel.scrubPreview.collectAsStateWithLifecycle()
    val frameStep by viewModel.frameStepButtons.collectAsStateWithLifecycle()
    val screenshotButton by viewModel.screenshotButton.collectAsStateWithLifecycle()
    val musicBackground by viewModel.musicBackground.collectAsStateWithLifecycle()
    val hideMusicArtwork by viewModel.hideMusicArtwork.collectAsStateWithLifecycle()
    val followLightTheme by viewModel.followLightTheme.collectAsStateWithLifecycle()
    val artworkControlColors by viewModel.artworkControlColors.collectAsStateWithLifecycle()
    val animatedArtwork by viewModel.animatedArtwork.collectAsStateWithLifecycle()
    val plainControlColors by viewModel.plainControlColors.collectAsStateWithLifecycle()
    val sleepTimerButton by viewModel.sleepTimerButton.collectAsStateWithLifecycle()
    val adaptiveSize by viewModel.adaptivePlayerSize.collectAsStateWithLifecycle()
    val ambientMode by viewModel.ambientMode.collectAsStateWithLifecycle()
    val groupedQuality by viewModel.groupedQualitySelector.collectAsStateWithLifecycle()
    val gestureOverlay by viewModel.gestureOverlay.collectAsStateWithLifecycle()
    val shortsUi by viewModel.shortsUiMode.collectAsStateWithLifecycle()
    val miniPlayerScale by viewModel.miniPlayerScale.collectAsStateWithLifecycle()
    val miniPlayerSkip by viewModel.miniPlayerSkip.collectAsStateWithLifecycle()
    val miniPlayerNextPrev by viewModel.miniPlayerNextPrev.collectAsStateWithLifecycle()
    val miniBarSwipeLeft by viewModel.miniBarSwipeLeft.collectAsStateWithLifecycle()
    val miniBarSwipeRight by viewModel.miniBarSwipeRight.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<PreviewSheet?>(null) }
    val liveBackground by liveBackgroundViewModel.selected.collectAsStateWithLifecycle()
    val liveEntitlements by liveBackgroundViewModel.entitlements.collectAsStateWithLifecycle()
    var liveUpsellFor by rememberSaveable { mutableStateOf<LiveBackgroundStyle?>(null) }

    val portraitPadding =
        resolveSeekbarHorizontalPaddingDp(
            portraitMode,
            portraitCustom,
            DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP,
            MAX_PORTRAIT_SEEKBAR_PADDING_DP,
        )
    val fullscreenPadding =
        resolveSeekbarHorizontalPaddingDp(
            fullscreenMode,
            fullscreenCustom,
            DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP,
            MAX_FULLSCREEN_SEEKBAR_PADDING_DP,
        )
    val portraitOptions = PortraitSeekbarModes.map { MawjaToggleOption(it, stringResource(seekbarModeLabel(it))) }
    val fullscreenOptions = FullscreenSeekbarModes.map { MawjaToggleOption(it, stringResource(seekbarModeLabel(it))) }
    val scrubOptions =
        listOf(
            MawjaToggleOption(ScrubPreviewStyle.STRIP, stringResource(R.string.player_appearance_scrub_preview_strip)),
            MawjaToggleOption(ScrubPreviewStyle.FRAME, stringResource(R.string.player_appearance_scrub_preview_frame)),
        )
    val shortsOptions = ShortsPlayerUiMode.entries.map { MawjaToggleOption(it, stringResource(shortsUiModeLabel(it))) }
    val plainControlOptions =
        listOf(
            MawjaToggleOption(
                MusicPlainControlColors.MONOCHROME,
                stringResource(R.string.player_appearance_plain_control_colors_monochrome),
            ),
            MawjaToggleOption(MusicPlainControlColors.APP_THEME, stringResource(R.string.player_appearance_plain_control_colors_app)),
        )
    val miniPlayerOptions = MiniPlayerSize.entries.map { MawjaToggleOption(it, stringResource(miniPlayerSizeLabel(it))) }
    val portraitSummary = stringResource(R.string.player_fullscreen_seekbar_width_subtitle, portraitPadding)
    val fullscreenSummary = stringResource(R.string.player_fullscreen_seekbar_width_subtitle, fullscreenPadding)
    val sliderLabel = stringResource(sliderStyleLabel(sliderStyle))
    val backgroundLabel = stringResource(musicBackgroundLabel(musicBackground))
    // A stored pick the membership no longer covers shows as Off, which is what the player draws.
    val liveBackgroundLabel = stringResource(LiveBackgroundGate.effective(liveBackground, liveEntitlements).liveLabelRes())
    val gestureLabel = stringResource(gestureOverlayLabel(gestureOverlay))
    val swipeLeftLabel = stringResource(miniBarSwipeLeft.labelRes)
    val swipeRightLabel = stringResource(miniBarSwipeRight.labelRes)

    SettingsPage(
        title = stringResource(R.string.player_appearance_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "player_appearance.seek_bar", header = R.string.settings_section_seek_bar) {
            nav(PlayerAppearanceIndex.sliderStyle, value = sliderLabel, onClick = { sheet = PreviewSheet.SLIDER })
            toggleGroup(
                PlayerAppearanceIndex.portraitWidth,
                portraitOptions,
                portraitMode,
                viewModel::setPortraitSeekbarMode,
                summary = portraitSummary,
                preview = { SeekbarWidthPreview(portraitPadding.dp) },
            )
            if (portraitMode == SeekbarPaddingMode.CUSTOM) {
                seekbarSlider(
                    PlayerAppearanceIndex.portraitCustom,
                    portraitCustom,
                    MAX_PORTRAIT_SEEKBAR_PADDING_DP,
                    viewModel::setPortraitSeekbarCustom,
                )
            }
            toggleGroup(
                PlayerAppearanceIndex.fullscreenWidth,
                fullscreenOptions,
                fullscreenMode,
                viewModel::setFullscreenSeekbarMode,
                summary = fullscreenSummary,
                preview = { SeekbarWidthPreview(fullscreenPadding.dp) },
            )
            if (fullscreenMode == SeekbarPaddingMode.CUSTOM) {
                seekbarSlider(
                    PlayerAppearanceIndex.fullscreenCustom,
                    fullscreenCustom,
                    MAX_FULLSCREEN_SEEKBAR_PADDING_DP,
                    viewModel::setFullscreenSeekbarCustom,
                )
            }
            toggleGroup(PlayerAppearanceIndex.scrubPreview, scrubOptions, scrubPreview, viewModel::setScrubPreview)
            switch(PlayerAppearanceIndex.frameStep, frameStep, viewModel::setFrameStepButtons)
            switch(PlayerAppearanceIndex.screenshot, screenshotButton, viewModel::setScreenshotButton)
        }
        group(key = "player_appearance.music", header = R.string.settings_section_music_player) {
            nav(PlayerAppearanceIndex.musicBackground, value = backgroundLabel, onClick = { sheet = PreviewSheet.BACKGROUND })
            nav(PlayerAppearanceIndex.liveBackground, value = liveBackgroundLabel, onClick = { sheet = PreviewSheet.LIVE_BACKGROUND })
            if (musicBackground.canTurnLight) {
                switch(PlayerAppearanceIndex.followLightTheme, followLightTheme, viewModel::setFollowLightTheme)
            }
            switch(PlayerAppearanceIndex.hideMusicArtwork, hideMusicArtwork, viewModel::setHideMusicArtwork)
            switch(PlayerAppearanceIndex.animatedArtwork, animatedArtwork, viewModel::setAnimatedArtwork)
            if (animatedArtwork) {
                switch(
                    PlayerAppearanceIndex.animatedArtworkWifiOnly,
                    viewModel.animatedArtworkWifiOnly,
                    viewModel::setAnimatedArtworkWifiOnly,
                )
            }
            switch(PlayerAppearanceIndex.artworkControlColors, artworkControlColors, viewModel::setArtworkControlColors)
            if (!artworkControlColors) {
                toggleGroup(
                    PlayerAppearanceIndex.plainControlColors,
                    plainControlOptions,
                    plainControlColors,
                    viewModel::setPlainControlColors,
                )
            }
            switch(PlayerAppearanceIndex.sleepTimerButton, sleepTimerButton, viewModel::setSleepTimerButton)
        }
        group(key = "player_appearance.video", header = R.string.settings_section_video_player) {
            switch(PlayerAppearanceIndex.adaptiveSize, adaptiveSize, viewModel::setAdaptivePlayerSize)
            switch(PlayerAppearanceIndex.ambientMode, ambientMode, viewModel::setAmbientMode)
            switch(PlayerAppearanceIndex.groupedQuality, groupedQuality, viewModel::setGroupedQualitySelector)
            nav(PlayerAppearanceIndex.gestureOverlay, value = gestureLabel, onClick = { sheet = PreviewSheet.GESTURE })
        }
        group(key = "player_appearance.shorts", header = R.string.content_settings_header_shorts) {
            toggleGroup(PlayerAppearanceIndex.shortsUi, shortsOptions, shortsUi, viewModel::setShortsUiMode)
        }
        group(key = "player_appearance.mini_player", header = R.string.settings_section_mini_player) {
            toggleGroup(
                PlayerAppearanceIndex.miniPlayerSize,
                miniPlayerOptions,
                MiniPlayerSize.nearest(miniPlayerScale),
                viewModel::setMiniPlayerSize,
            )
            switch(PlayerAppearanceIndex.miniPlayerSkip, miniPlayerSkip, viewModel::setMiniPlayerSkip)
            switch(PlayerAppearanceIndex.miniPlayerNextPrev, miniPlayerNextPrev, viewModel::setMiniPlayerNextPrev)
            nav(
                PlayerAppearanceIndex.miniBarSwipeLeft,
                value = swipeLeftLabel,
                onClick = { sheet = PreviewSheet.SWIPE_LEFT },
            )
            nav(
                PlayerAppearanceIndex.miniBarSwipeRight,
                value = swipeRightLabel,
                onClick = { sheet = PreviewSheet.SWIPE_RIGHT },
            )
        }
    }

    when (sheet) {
        PreviewSheet.SLIDER -> {
            SettingsPreviewSheet(
                title = stringResource(R.string.player_appearance_style_title),
                subtitle = stringResource(R.string.player_appearance_style_subtitle),
                options = SliderStyle.entries,
                selected = sliderStyle,
                label = { stringResource(sliderStyleLabel(it)) },
                onSelect = viewModel::setSliderStyle,
                onDismiss = { sheet = null },
                preview = { SliderStylePreview(it) },
            )
        }

        PreviewSheet.BACKGROUND -> {
            SettingsPreviewSheet(
                title = stringResource(R.string.player_background_style_title),
                options = MusicPlayerBackgroundStyle.entries,
                selected = musicBackground,
                label = { stringResource(musicBackgroundLabel(it)) },
                onSelect = viewModel::setMusicBackground,
                onDismiss = { sheet = null },
                preview = { MusicBackgroundPreview(it, followLightTheme) },
            )
        }

        PreviewSheet.LIVE_BACKGROUND -> {
            SettingsPreviewSheet(
                title = stringResource(R.string.live_background_title),
                subtitle = stringResource(R.string.live_background_subtitle),
                options = LiveBackgroundStyle.entries,
                selected = LiveBackgroundGate.effective(liveBackground, liveEntitlements),
                label = { stringResource(it.liveLabelRes()) },
                onSelect = { style ->
                    if (LiveBackgroundGate.isLocked(style, liveEntitlements)) {
                        sheet = null
                        liveUpsellFor = style
                    } else {
                        liveBackgroundViewModel.setStyle(style)
                    }
                },
                onDismiss = { sheet = null },
                preview = {
                    LiveBackgroundPreview(
                        style = it,
                        locked = LiveBackgroundGate.isLocked(it, liveEntitlements),
                        backgroundStyle = musicBackground,
                        followLightTheme = followLightTheme,
                    )
                },
            )
        }

        PreviewSheet.GESTURE -> {
            SettingsPreviewSheet(
                title = stringResource(R.string.player_appearance_gesture_overlay_title),
                subtitle = stringResource(R.string.player_appearance_gesture_overlay_subtitle),
                options = GestureOverlayStyle.entries,
                selected = gestureOverlay,
                label = { stringResource(gestureOverlayLabel(it)) },
                onSelect = viewModel::setGestureOverlay,
                onDismiss = { sheet = null },
                preview = { GestureOverlayPreview(it) },
            )
        }

        PreviewSheet.SWIPE_LEFT, PreviewSheet.SWIPE_RIGHT -> {
            val left = sheet == PreviewSheet.SWIPE_LEFT
            SettingsPreviewSheet(
                title = stringResource(if (left) R.string.mini_bar_swipe_left else R.string.mini_bar_swipe_right),
                subtitle = stringResource(R.string.mini_bar_swipe_subtitle),
                options = MiniBarSwipeAction.entries,
                selected = if (left) miniBarSwipeLeft else miniBarSwipeRight,
                label = { stringResource(it.labelRes) },
                onSelect = { action -> if (left) viewModel.setMiniBarSwipeLeft(action) else viewModel.setMiniBarSwipeRight(action) },
                onDismiss = { sheet = null },
                preview = { MiniBarSwipePreview(it, towardsLeft = left) },
            )
        }

        null -> {
            Unit
        }
    }

    liveUpsellFor?.let { style ->
        LiveBackgroundUpsellSheet(
            styleName = stringResource(style.liveLabelRes()),
            onSeePlans = {
                liveUpsellFor = null
                onNavigate(SettingsTarget(SettingsDestination.UPGRADE))
            },
            onDismiss = { liveUpsellFor = null },
        )
    }
}

private fun SettingsGroupScope.seekbarSlider(
    entry: SettingEntry,
    value: Int,
    max: Int,
    onCommit: (Int) -> Unit,
) = slider(
    entry = entry,
    value = value.toFloat(),
    onValueCommitted = { committed ->
        onCommit(((committed / SEEKBAR_STEP_DP).roundToInt() * SEEKBAR_STEP_DP).coerceIn(0, max))
    },
    valueRange = 0f..max.toFloat(),
    steps = max / SEEKBAR_STEP_DP - 1,
    valueLabel = { stringResource(R.string.player_fullscreen_seekbar_width_value, it.roundToInt()) },
)
