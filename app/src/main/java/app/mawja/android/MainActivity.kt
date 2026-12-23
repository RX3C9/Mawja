package app.mawja.android

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import app.mawja.android.data.local.AppFontPreferences
import app.mawja.android.data.local.AppUiModePreferences
import app.mawja.android.data.local.LocalDataManager
import app.mawja.android.data.playlist.PlaylistImport
import app.mawja.android.data.playlist.PlaylistTransfer
import app.mawja.android.data.recommendation.MawjaNeuroEngine
import app.mawja.android.data.repository.DeArrowRepository
import app.mawja.android.data.repository.OriginalTitleRepository
import app.mawja.android.discord.DiscordPresenceRuntime
import app.mawja.android.notification.NotificationHelper
import app.mawja.android.platform.AppIconController
import app.mawja.android.platform.AppUiMode
import app.mawja.android.platform.AppUiRoot
import app.mawja.android.platform.DeviceFormFactorDetector
import app.mawja.android.player.BackgroundPlaybackPolicy
import app.mawja.android.player.EnhancedPlayerManager
import app.mawja.android.player.GlobalPlayerState
import app.mawja.android.player.LifecyclePlaybackPreferences
import app.mawja.android.player.MemoryPressurePolicy
import app.mawja.android.player.PictureInPictureHelper
import app.mawja.android.player.PipQueueNavigation
import app.mawja.android.ui.MawjaApp
import app.mawja.android.ui.IncomingLinks
import app.mawja.android.ui.components.library.message
import app.mawja.android.ui.components.shared.ProvideChannelGroupLabels
import app.mawja.android.ui.components.shared.ProvideDateDisplaySettings
import app.mawja.android.ui.components.shared.card.ProvideVideoCardState
import app.mawja.android.ui.linkTextOf
import app.mawja.android.ui.musicCollectionRoute
import app.mawja.android.ui.screens.crash.CrashReportScreen
import app.mawja.android.ui.screens.update.UPDATE_ROUTE
import app.mawja.android.ui.startup.CinematicIntroHost
import app.mawja.android.ui.startup.MawjaTheme
import app.mawja.android.ui.startup.SplashController
import app.mawja.android.ui.startup.ThemeSettings
import app.mawja.android.ui.startup.gatedBy
import app.mawja.android.ui.startup.splashTone
import app.mawja.android.ui.startup.themeSettings
import app.mawja.android.ui.theme.MawjaSansFontFamily
import app.mawja.android.ui.theme.MawjaTheme
import app.mawja.android.ui.tv.MawjaTvApp
import app.mawja.android.ui.utils.ProvideWindowSizeClass
import app.mawja.android.utils.AppLanguageManager
import app.mawja.android.utils.MawjaCrashHandler
import app.mawja.android.utils.PLAYLIST_FILE_MIME_TYPE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val PORTRAIT_REEL_ASPECT_RATIO = 9f / 16f

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val links = IncomingLinks()

    @Inject
    lateinit var originalTitles: OriginalTitleRepository

    @Inject
    lateinit var deArrow: DeArrowRepository

    @Inject
    lateinit var lifecyclePlaybackPreferences: LifecyclePlaybackPreferences

    @Inject
    lateinit var appIconController: AppIconController

    @Inject
    lateinit var appFontPreferences: AppFontPreferences

    @Inject
    lateinit var entitlementsRepository: app.mawja.android.account.EntitlementsRepository

    @Inject
    lateinit var remoteConfig: app.mawja.android.remote.RemoteConfigRepository

    @Inject
    lateinit var appUpdater: app.mawja.android.remote.AppUpdater

    @Inject
    lateinit var accountBackend: app.mawja.android.account.AccountBackend

    /** Cloud sync (#61): created with the activity so it can keep its periodic job scheduled. */
    @Inject
    lateinit var cloudSync: app.mawja.android.cloudsync.CloudSyncRepository

    @Inject
    lateinit var playlistTransfer: dagger.Lazy<PlaylistTransfer>

    /** Orbit «المدار»: handoff, links, remote and downloads between the user's own devices. */
    @Inject
    lateinit var orbit: dagger.Lazy<app.mawja.android.orbit.OrbitRepository>

    @Inject
    lateinit var videoPlayerManager: dagger.Lazy<EnhancedPlayerManager>

    @Inject
    lateinit var widgetContentSync: dagger.Lazy<app.mawja.android.widget.core.refresh.WidgetContentSync>

    @Inject
    lateinit var nowPlayingWidgetPublisher: dagger.Lazy<app.mawja.android.widget.nowplaying.NowPlayingWidgetPublisher>

    // A recreated activity gets its launch intent again; a playlist file in it was already imported.
    private var isRestoringState = false

    private val splashController = SplashController(this)

    private var pipDismissCheckJob: Job? = null
    private var pendingAutoPip = false
    private var cachedAppUiRoot = AppUiRoot.MOBILE

    private fun videoPlaybackStateName(state: Int?): String =
        when (state) {
            androidx.media3.common.Player.STATE_IDLE -> "IDLE"
            androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
            androidx.media3.common.Player.STATE_READY -> "READY"
            androidx.media3.common.Player.STATE_ENDED -> "ENDED"
            null -> "NO_PLAYER"
            else -> "UNKNOWN($state)"
        }

    private fun lifecyclePlaybackSnapshot(): String {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val playerManager =
            app.mawja.android.player.EnhancedPlayerManager
                .getInstance()
        val playerState = playerManager.playerState.value
        val player = playerManager.getPlayer()
        return "interactive=${powerManager?.isInteractive} lifecycle=${lifecycle.currentState} " +
            "pip=$isInPictureInPictureMode pendingAutoPip=$pendingAutoPip " +
            "bgPref=${lifecyclePlaybackPreferences.settings.backgroundPlayEnabled} " +
            "shortsBgPref=${lifecyclePlaybackPreferences.settings.shortsBackgroundPlay} " +
            "explicitBg=${GlobalPlayerState.isExplicitBackgroundPlaybackActive.value} " +
            "video=${playerState.currentVideoId} exo=${videoPlaybackStateName(player?.playbackState)} " +
            "pwr=${player?.playWhenReady} playing=${player?.isPlaying} buffering=${playerState.isBuffering} " +
            "pos=${player?.currentPosition}/${player?.duration} idx=${player?.currentMediaItemIndex} count=${player?.mediaItemCount}"
    }

    private fun videoLifecycleLog(message: String) {
        Log.w("MawjaVideoLifecycle", "$message | ${lifecyclePlaybackSnapshot()}")
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase, AppLanguageManager.resolveLanguageTag(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        splashController.install(installSplashScreen())

        super.onCreate(savedInstanceState)
        DiscordPresenceRuntime.attachActivity(this)

        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)

        enableEdgeToEdge(
            statusBarStyle =
                SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
            navigationBarStyle =
                SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        // Player setup reads DataStore and opens the media cache index, so it runs off the main
        // thread and settles after the first frame instead of blocking onCreate.
        lifecycleScope.launch { GlobalPlayerState.initializeAsync(applicationContext) }

        // Snapshot lives in the process, not the activity: onUserLeaveHint/onStop read it
        // synchronously and must still see it after a recreation they run inside of (#817).
        lifecyclePlaybackPreferences.observeIn(lifecycleScope)

        // Initialize Neuro Engine (Recommendation System)
        lifecycleScope.launch(Dispatchers.IO) {
            MawjaNeuroEngine.initialize(applicationContext)
        }

        val dataManager = LocalDataManager(applicationContext)

        lifecycleScope.launch {
            app.mawja.android.widget.core.MawjaWidgets
                .observeThemeChanges(applicationContext)
        }
        lifecycleScope.launch(Dispatchers.Default) {
            widgetContentSync.get().startIfPlaced()
            nowPlayingWidgetPublisher.get().repairStalePlayback()
        }

        isRestoringState = savedInstanceState != null
        handleIntent(intent)
        isRestoringState = false
        // Instant Resume (#75): a plain launcher start after the process died reopens the last page.
        if (savedInstanceState == null &&
            intent?.action == Intent.ACTION_MAIN &&
            links.route.value == null &&
            links.videoId.value == null &&
            links.musicPlayerRequest.value == 0
        ) {
            app.mawja.android.resume.InstantResume.takeColdStartRoute()?.let(links::openRoute)
        }

        // Read now, alongside the rest of startup, so the theme is usually known by the first composition.
        val storedTheme = MutableStateFlow<ThemeSettings?>(null)
        lifecycleScope.launch {
            dataManager
                .themeSettings(appFontPreferences)
                .combine(entitlementsRepository.entitlements) { settings, entitlements -> settings.gatedBy(entitlements) }
                .combine(app.mawja.android.battery.BatterySaver.active) { settings, saver -> settings to saver }
                .combine(app.mawja.android.battery.BatterySaver.settings) { (settings, saver), saverSettings ->
                    // Battery saver (#62): the black style of the chosen theme while active (render time only).
                    val policy = app.mawja.android.battery.BatterySaverPolicy
                    settings.copy(
                        themeVariant = policy.themeVariant(settings.themeVariant, saverSettings, saver),
                        systemDarkThemeVariant = policy.themeVariant(settings.systemDarkThemeVariant, saverSettings, saver),
                    )
                }.collect { storedTheme.value = it }
        }
        // config/app features.batterySaver (on by default) reaches the saver, and is remembered for cold workers.
        lifecycleScope.launch {
            remoteConfig.settings.collect { settings ->
                app.mawja.android.battery.BatterySaver.setRemoteEnabled(
                    applicationContext,
                    settings.isEnabled(app.mawja.android.battery.BatterySaver.REMOTE_SWITCH),
                )
                // features.customNetwork (#71, on by default): off keeps DNS on the system resolver.
                app.mawja.android.network.AppDns.setRemoteEnabled(
                    applicationContext,
                    settings.isEnabled(app.mawja.android.network.AppDns.REMOTE_SWITCH),
                )
            }
        }

        setContent {
            // Nothing is composed until the theme is known: the splash covers the wait, and the app
            // composes once in the right theme instead of twice.
            val theme = storedTheme.collectAsState().value ?: return@setContent

            val context = LocalContext.current
            val configuration = LocalConfiguration.current
            val uiPreferences = remember { AppUiModePreferences(applicationContext) }
            val appUiMode by uiPreferences.mode.collectAsState(initial = AppUiMode.AUTOMATIC)
            val deviceFormFactor =
                remember(configuration.uiMode, context) {
                    DeviceFormFactorDetector.detect(context)
                }
            val appUiRoot = appUiMode.resolve(deviceFormFactor)
            SideEffect { cachedAppUiRoot = appUiRoot }

            // Check for a crash that happened last session.
            // If found, show the CrashReportScreen instead of the normal UI.
            var pendingCrashLog by remember {
                mutableStateOf(MawjaCrashHandler.getLastCrash(applicationContext))
            }

            if (pendingCrashLog != null) {
                SideEffect { splashController.contentReady = true }
                MawjaTheme(theme.copy(fontFamily = MawjaSansFontFamily)) {
                    CrashReportScreen(
                        report = pendingCrashLog!!,
                        onContinue = {
                            MawjaCrashHandler.clearLastCrash(applicationContext)
                            pendingCrashLog = null
                        },
                    )
                }
                return@setContent
            }

            // Initialize Flow Neuro Engine
            LaunchedEffect(Unit) {
                app.mawja.android.data.recommendation.MawjaNeuroEngine
                    .initialize(applicationContext)
            }

            MawjaTheme(theme) {
                val splashTone = splashTone(MaterialTheme.colorScheme.background)
                LaunchedEffect(splashTone) { splashController.rememberTheme(splashTone, appIconController.activeSuffix()) }

                // Date preferences: five DataStore flows used to be opened per video card,
                // metadata line, info section, description sheet and info dialog.
                ProvideWindowSizeClass {
                    ProvideDateDisplaySettings {
                        // Card preferences and watch progress are collected once here. Cards used to
                        // collect them individually, so a feed of ten opened ten Room observers and
                        // fifty DataStore collectors.
                        ProvideVideoCardState(originalTitles, deArrow) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .semantics { testTagsAsResourceId = true },
                            ) {
                                // 1. MAIN APP (Home/NavHost)
                                // This loads *behind* the splash screen immediately.
                                // By the time splash fades, this is ready.
                                val deeplinkVideoId by links.videoId
                                val isDeeplinkShort by links.isShort
                                val isDeeplinkShared by links.isShared
                                val openMusicPlayerRequest by links.musicPlayerRequest
                                val pendingRoute by links.route

                                ProvideChannelGroupLabels {
                                    if (appUiRoot == AppUiRoot.TV) {
                                        SideEffect { splashController.contentReady = true }
                                        MawjaTvApp(
                                            deeplinkVideoId = deeplinkVideoId,
                                            isShort = isDeeplinkShort,
                                            onDeeplinkConsumed = links::consumeVideo,
                                        )
                                    } else {
                                        MawjaApp(
                                            currentTheme = theme.themeMode,
                                            themeVariant = theme.themeVariant,
                                            systemLightThemeMode = theme.systemLightThemeMode,
                                            systemDarkThemeMode = theme.systemDarkThemeMode,
                                            deeplinkVideoId = deeplinkVideoId,
                                            isShort = isDeeplinkShort,
                                            isSharedLink = isDeeplinkShared,
                                            openMusicPlayerRequest = openMusicPlayerRequest,
                                            onDeeplinkConsumed = links::consumeVideo,
                                            pendingRoute = pendingRoute,
                                            onPendingRouteConsumed = links::consumeRoute,
                                            onStartDestinationKnown = { splashController.contentReady = true },
                                        )
                                    }
                                }
                                app.mawja.android.ui.components.shared.DownloaderInstallPrompt()
                                app.mawja.android.lab.BreakPromptHost()
                                app.mawja.android.lab.SpeechMemoryHost()
                                app.mawja.android.lab.ShakeRewindHost()
                                app.mawja.android.lab.BedtimeOverlay()
                                app.mawja.android.lab.NightLevelHost()
                                app.mawja.android.remote.RemoteControlOverlay(remoteConfig, entitlementsRepository, appUpdater)
                                app.mawja.android.account.ModerationOverlay(accountBackend)
                                app.mawja.android.orbit.OrbitHost(orbit.get(), onOpenVideo = { links.openVideo(it) })
                                // Cinematic wave-M intro, above everything for at most 900 ms (premium FULL budget only).
                                if (appUiRoot != AppUiRoot.TV) {
                                    CinematicIntroHost(isContentReady = { splashController.contentReady })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Teaches Mawja's on-device notification engine when this person usually uses the app.
        lifecycleScope.launch(Dispatchers.IO) {
            app.mawja.android.smartnotify.SmartNotifyStore(applicationContext).recordActivity()
        }
        // Launcher shortcuts (#79): pushed only when they changed (language, last playlist).
        lifecycleScope.launch(Dispatchers.Default) { app.mawja.android.shortcuts.AppShortcuts.refresh(this@MainActivity) }
        DiscordPresenceRuntime.setAppForeground(true)
        orbit.get().start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ lets an app read the clipboard only while it has focus.
        if (hasFocus) runCatching { app.mawja.android.orbit.OrbitClipboard.onWindowFocus(this, orbit.get()) }
    }

    override fun onDestroy() {
        videoLifecycleLog("onDestroy")
        DiscordPresenceRuntime.detachActivity(this)
        val playerManager =
            app.mawja.android.player.EnhancedPlayerManager
                .getInstance()
        val playerState = playerManager.playerState.value
        val hasActiveVideo =
            playerState.currentVideoId != null &&
                (playerState.playWhenReady || playerState.isPlaying || playerState.isBuffering)
        val shouldKeepBackgroundPlayback =
            BackgroundPlaybackPolicy.shouldKeepPlaybackInBackground(
                backgroundPlaybackPreferenceEnabled = lifecyclePlaybackPreferences.settings.backgroundPlayEnabled,
                explicitBackgroundPlaybackActive = GlobalPlayerState.isExplicitBackgroundPlaybackActive.value,
                hasActiveVideo = hasActiveVideo,
            )

        if (shouldKeepBackgroundPlayback) {
            handOffVideoPlaybackToBackground()
        } else if (!isChangingConfigurations) {
            GlobalPlayerState.release()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun playlistFileIn(intent: Intent): Uri? {
        val type = intent.type ?: intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let(contentResolver::getType)
        if (type != PLAYLIST_FILE_MIME_TYPE) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
    }

    private fun importPlaylistFile(file: Uri) {
        lifecycleScope.launch {
            val result = playlistTransfer.get().import(file, getString(R.string.imported_playlist_default_name))
            Toast.makeText(this@MainActivity, result.message(this@MainActivity), Toast.LENGTH_LONG).show()
            if (result is PlaylistImport.Imported) {
                links.openRoute(if (result.isMusic) musicCollectionRoute(result.playlistId) else "playlist/${result.playlistId}")
            }
        }
    }

    private fun routeForMawjaLink(target: app.mawja.android.shortcuts.ShortcutPlan.Target): String =
        when (target) {
            is app.mawja.android.shortcuts.ShortcutPlan.Target.Page -> target.route
            is app.mawja.android.shortcuts.ShortcutPlan.Target.Playlist ->
                if (target.isMusic) {
                    app.mawja.android.ui.musicCollectionRoute(target.id) ?: "library"
                } else {
                    "playlist/${Uri.encode(target.id)}"
                }
            app.mawja.android.shortcuts.ShortcutPlan.Target.SmartDj -> app.mawja.android.ui.ON_REPEAT_SHUFFLE_ROUTE
        }

    private fun handleIntent(intent: Intent) {
        intent.getStringExtra(app.mawja.android.smartnotify.SmartNotifier.EXTRA_SMART_HASH)?.let { hash ->
            intent.removeExtra(app.mawja.android.smartnotify.SmartNotifier.EXTRA_SMART_HASH)
            lifecycleScope.launch(Dispatchers.IO) {
                app.mawja.android.smartnotify.SmartNotifyStore(applicationContext)
                    .recordOutcome(hash, app.mawja.android.smartnotify.SmartOutcome.OPENED)
            }
        }
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_UPDATE, false)) {
            intent.removeExtra(NotificationHelper.EXTRA_OPEN_UPDATE)
            links.openRoute(UPDATE_ROUTE)
            return
        }
        val playlistFile = playlistFileIn(intent)
        if (playlistFile != null) {
            if (!isRestoringState) importPlaylistFile(playlistFile)
            return
        }
        val notificationVideoId = intent.getStringExtra("notification_video_id") ?: intent.getStringExtra("video_id")

        val widgetRoute =
            intent.getStringExtra(
                app.mawja.android.widget.core.action.WidgetDeepLink.EXTRA_WIDGET_ROUTE,
            )
        if (widgetRoute == app.mawja.android.widget.core.action.WidgetDeepLink.ROUTE_CONTINUE_WATCHING) {
            intent.removeExtra(app.mawja.android.widget.core.action.WidgetDeepLink.EXTRA_WIDGET_ROUTE)
            lifecycleScope.launch {
                val pick =
                    runCatching {
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            app.mawja.android.widget.quickactions.ContinueWatchingPick.pick(
                                app.mawja.android.widget.core.widgetEntryPoint(applicationContext).recentlyPlayedSource().entries(),
                            )
                        }
                    }.getOrNull()
                if (pick != null) links.openVideo(pick.videoId) else links.openRoute(app.mawja.android.widget.core.action.WidgetDeepLink.ROUTE_HISTORY)
            }
            return
        }
        if (widgetRoute != null) {
            intent.removeExtra(app.mawja.android.widget.core.action.WidgetDeepLink.EXTRA_WIDGET_ROUTE)
            links.openRoute(widgetRoute)
            return
        }

        intent.getStringExtra(app.mawja.android.shortcuts.AppShortcuts.EXTRA_SHORTCUT_ID)?.let { id ->
            intent.removeExtra(app.mawja.android.shortcuts.AppShortcuts.EXTRA_SHORTCUT_ID)
            app.mawja.android.shortcuts.AppShortcuts.reportUsed(this, id)
        }
        // mawja:// links: launcher shortcuts (#79) and announcement buttons.
        // Widget taps carry a mawja://widget/… Uri only to keep their PendingIntents apart; they are handled below.
        if (intent.data?.scheme.equals(app.mawja.android.shortcuts.ShortcutPlan.SCHEME, ignoreCase = true) &&
            !app.mawja.android.widget.core.action.WidgetDeepLink.isWidgetLink(intent.data)
        ) {
            if (!isRestoringState) {
                val route = app.mawja.android.shortcuts.ShortcutPlan.parse(intent.data?.toString())?.let(::routeForMawjaLink)
                if (route != null) links.openRoute(route) else Toast.makeText(this, R.string.link_not_supported, Toast.LENGTH_LONG).show()
            }
            return
        }

        val linkText = linkTextOf(intent)
        if (linkText != null) {
            val understood = links.openLink(linkText, isShared = intent.action == Intent.ACTION_SEND, isRestoring = isRestoringState)
            if (!understood && !isRestoringState) Toast.makeText(this, R.string.link_not_supported, Toast.LENGTH_LONG).show()
            return
        }

        if (intent.getBooleanExtra("open_music_player", false)) {
            links.openMusicPlayer()
            intent.removeExtra("notification_video_id")
            intent.removeExtra("video_id")
            return
        }

        if (intent.getBooleanExtra("open_video_player", false)) {
            intent.removeExtra("open_video_player")
            val currentVideoId = GlobalPlayerState.currentVideo.value?.id
            if (currentVideoId != null) links.openVideo(currentVideoId)
            return
        }

        val isShort = intent.getBooleanExtra("is_short", false) || intent.getBooleanExtra("is_shorts", false)
        notificationVideoId?.let { links.openVideo(it, isShort = isShort) }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        videoLifecycleLog("onPictureInPictureModeChanged pip=$isInPictureInPictureMode")
        GlobalPlayerState.setPipMode(isInPictureInPictureMode)
        pendingAutoPip = false

        clearWindowBrightnessOverride()
        restoreVideoForPipWindow(isInPictureInPictureMode)

        pipDismissCheckJob?.cancel()
        if (!isInPictureInPictureMode) {
            pipDismissCheckJob =
                lifecycleScope.launch {
                    delay(350L)
                    val stillBackgrounded = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    if (stillBackgrounded && !isInPictureInPictureMode) {
                        GlobalPlayerState.requestDismiss()
                        app.mawja.android.player.EnhancedPlayerManager
                            .getInstance()
                            .stop()
                        app.mawja.android.player.EnhancedPlayerManager
                            .getInstance()
                            .stopBackgroundService()
                        // onStop ran while the window was still in PiP, so it skipped this (#1152).
                        pauseShortsPlayers()
                    }
                }
        }
    }

    private fun pauseShortsPlayers() {
        app.mawja.android.player.shorts.ShortsPlayerPool
            .getInstance()
            .pauseAll()
    }

    private fun restoreVideoForPipWindow(isInPictureInPictureMode: Boolean) {
        val playerManager = videoPlayerManager.get()
        if (
            MemoryPressurePolicy.shouldRestoreVideoOnPipEntry(
                isInPictureInPictureMode = isInPictureInPictureMode,
                isAudioOnly = playerManager.isInAudioOnlyMode(),
                isVideoRestorePending = playerManager.isVideoSurfaceRestorePending(),
                explicitBackgroundPlaybackActive = GlobalPlayerState.isExplicitBackgroundPlaybackActive.value,
            )
        ) {
            videoLifecycleLog("restoreVideoOutput for PiP window")
            playerManager.restoreVideoOutput()
        }
    }

    private fun releaseOrientationLock() {
        if (requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun clearWindowBrightnessOverride() {
        val layoutParams = window.attributes
        if (layoutParams.screenBrightness != android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            layoutParams.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = layoutParams
        }
    }

    override fun onResume() {
        super.onResume()
        MawjaCrashHandler.recordPhase("activity", "onResume pip=$isInPictureInPictureMode")
        videoLifecycleLog("onResume")
        // GlobalPlayerState outlives this Activity, so an instance destroyed straight out of PiP
        // without an onPictureInPictureModeChanged(false) would leave the flag latched true for
        // the rest of the process. Re-reading the real value here is the only reset path.
        GlobalPlayerState.setPipMode(isInPictureInPictureMode)
        pendingAutoPip = false
        pipDismissCheckJob?.cancel()
        PictureInPictureHelper.dismissPopup(this)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            app.mawja.android.player.PlayerHardwareController.fullscreenVideoActive.value
        ) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                val direction =
                    if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                        AudioManager.ADJUST_RAISE
                    } else {
                        AudioManager.ADJUST_LOWER
                    }
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    direction,
                    if (app.mawja.android.player.PlayerHardwareController.inAppVolumeOverlayEnabled.value) {
                        0
                    } else {
                        AudioManager.FLAG_SHOW_UI
                    },
                )
                if (app.mawja.android.player.PlayerHardwareController.inAppVolumeOverlayEnabled.value) {
                    app.mawja.android.player.PlayerHardwareController
                        .notifyVolumeKey()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            app.mawja.android.player.PlayerHardwareController.fullscreenVideoActive.value
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onStop() {
        DiscordPresenceRuntime.setAppForeground(false)
        // Before background handling may pause the player: hand off what is playing now.
        runCatching { orbit.get().stop() }
        super.onStop()
        MawjaCrashHandler.recordPhase(
            "activity",
            "onStop pip=$isInPictureInPictureMode " +
                "backgroundPlay=${lifecyclePlaybackPreferences.settings.backgroundPlayEnabled} " +
                "shortsBackground=${lifecyclePlaybackPreferences.settings.shortsBackgroundPlay}",
        )
        videoLifecycleLog("onStop")
        if (!isInPictureInPictureMode && !PictureInPictureHelper.isPopupActive) {
            if (cachedAppUiRoot == AppUiRoot.MOBILE) {
                releaseOrientationLock()
            }
            if (!lifecyclePlaybackPreferences.settings.shortsBackgroundPlay) {
                pauseShortsPlayers()
            }

            if (pendingAutoPip) {
                lifecycleScope.launch {
                    delay(800L)
                    if (
                        pendingAutoPip &&
                        !isInPictureInPictureMode &&
                        !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    ) {
                        pendingAutoPip = false
                        handleBackgroundPlaybackOnStop()
                    }
                }
            } else {
                handleBackgroundPlaybackOnStop()
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (cachedAppUiRoot == AppUiRoot.TV) return
        val explicitBackgroundPlaybackActive =
            GlobalPlayerState.isExplicitBackgroundPlaybackActive.value
        MawjaCrashHandler.recordPhase(
            "activity",
            "onUserLeaveHint autoPip=${lifecyclePlaybackPreferences.settings.autoPipEnabled} " +
                "explicitBackground=$explicitBackgroundPlaybackActive",
        )
        videoLifecycleLog("onUserLeaveHint")
        // Only enter PiP mode if video is playing and has progressed
        // We use the EnhancedPlayerManager directly to get the immediate state
        val playerManager =
            app.mawja.android.player.EnhancedPlayerManager
                .getInstance()
        val musicManager = app.mawja.android.player.EnhancedMusicPlayerManager

        val isVideoPlaying =
            playerManager.playerState.value.isPlaying &&
                playerManager.playerState.value.currentVideoId != null &&
                playerManager.getCurrentPosition() > 500 // At least 0.5s in
        val isMusicPlaying = musicManager.playerState.value.isPlaying

        // Only enter PiP for video, not for music (which uses background service)
        val shouldEnterAutoPip =
            BackgroundPlaybackPolicy.shouldEnterAutoPip(
                autoPipEnabled = lifecyclePlaybackPreferences.settings.autoPipEnabled,
                isVideoPlaying = isVideoPlaying,
                explicitBackgroundPlaybackActive = explicitBackgroundPlaybackActive,
            )
        if (shouldEnterAutoPip && !isMusicPlaying) {
            enterPlayerPictureInPictureMode(
                aspectRatio = PictureInPictureHelper.currentVideoAspectRatio,
                isPlaying = true,
            )
            return
        }

        if (!lifecyclePlaybackPreferences.settings.shortsPipEnabled || isMusicPlaying) return
        val shortsPool =
            app.mawja.android.player.shorts.ShortsPlayerPool
                .getInstance()
        if (!shortsPool.isPlaying()) return
        enterPlayerPictureInPictureMode(
            aspectRatio = shortsPool.activeVideoAspectRatio() ?: PORTRAIT_REEL_ASPECT_RATIO,
            isPlaying = true,
            navigation = PictureInPictureHelper.shortsNavigation,
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MawjaCrashHandler.recordPhase("memory", "MainActivity.onTrimMemory level=$level")
        videoPlayerManager.get().handleMemoryPressure(
            trimLevel = level,
            videoVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || isInPictureInPictureMode,
        )
    }

    fun enterPlayerPictureInPictureMode(
        aspectRatio: Float = PictureInPictureHelper.currentVideoAspectRatio,
        isPlaying: Boolean = true,
        openSettingsOnDenied: Boolean = false,
        navigation: PipQueueNavigation? = null,
    ): Boolean {
        if (cachedAppUiRoot == AppUiRoot.TV) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!PictureInPictureHelper.isPipAllowed(this)) {
            if (openSettingsOnDenied) {
                PictureInPictureHelper.openPipSettings(this)
            }
            return false
        }

        pendingAutoPip = true
        val entered =
            PictureInPictureHelper.enterPipMode(
                activity = this,
                aspectRatio = aspectRatio,
                isPlaying = isPlaying,
                autoEnterEnabled = false,
                navigation = navigation,
                // The main video player (no Shorts queue) gets −10 s / +10 s buttons (#94).
                seekButtons =
                    navigation == null &&
                        !app.mawja.android.player.EnhancedPlayerManager
                            .getInstance()
                            .isLivePlayback(),
            )
        if (!entered) {
            pendingAutoPip = false
        }
        return entered
    }

    private fun handOffVideoPlaybackToBackground() {
        MawjaCrashHandler.recordPhase("background-handoff", "handOffVideoPlaybackToBackground")
        videoLifecycleLog("handOffVideoPlaybackToBackground")
        val playerManager =
            app.mawja.android.player.EnhancedPlayerManager
                .getInstance()
        val playerState = playerManager.playerState.value
        if (
            playerState.currentVideoId != null &&
            (playerState.playWhenReady || playerState.isPlaying || playerState.isBuffering)
        ) {
            val video = GlobalPlayerState.currentVideo.value
            playerManager.startBackgroundService(
                videoId = video?.id ?: playerState.currentVideoId,
                title = video?.title?.ifEmpty { "Playing..." } ?: "Playing...",
                channel = video?.channelName ?: "",
                thumbnail = video?.thumbnailUrl ?: "",
            )
            playerManager.continueVideoPlaybackInBackground()
        }
    }

    private fun handleBackgroundPlaybackOnStop() {
        MawjaCrashHandler.recordPhase("background-handoff", "handleBackgroundPlaybackOnStop")
        videoLifecycleLog("handleBackgroundPlaybackOnStop")
        val playerManager =
            app.mawja.android.player.EnhancedPlayerManager
                .getInstance()
        val playerState = playerManager.playerState.value
        val hasActiveVideo =
            playerState.currentVideoId != null &&
                (playerState.playWhenReady || playerState.isPlaying || playerState.isBuffering)

        if (!hasActiveVideo) return

        val shouldKeepBackgroundPlayback =
            BackgroundPlaybackPolicy.shouldKeepPlaybackInBackground(
                backgroundPlaybackPreferenceEnabled = lifecyclePlaybackPreferences.settings.backgroundPlayEnabled,
                explicitBackgroundPlaybackActive = GlobalPlayerState.isExplicitBackgroundPlaybackActive.value,
                hasActiveVideo = hasActiveVideo,
            )

        if (shouldKeepBackgroundPlayback) {
            videoLifecycleLog("handleBackgroundPlaybackOnStop handoff")
            handOffVideoPlaybackToBackground()
        } else {
            videoLifecycleLog("handleBackgroundPlaybackOnStop pause")
            playerManager.pause()
            playerManager.parkVideoForBackground()
            playerManager.stopBackgroundService()
        }
    }

    companion object {
        const val EXTRA_BENCHMARK_BYPASS_ONBOARDING = "app.mawja.android.extra.BENCHMARK_BYPASS_ONBOARDING"
    }
}
