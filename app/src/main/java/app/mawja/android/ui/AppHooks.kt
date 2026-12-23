package app.mawja.android.ui

import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.mawja.android.R
import app.mawja.android.data.shorts.queue.ShortsQueueSource
import app.mawja.android.network.OfflineMode
import app.mawja.android.network.OfflineReason
import app.mawja.android.utils.NetworkConnectivityObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Suspends until the NavHost has set its graph. The NavHost is composed only once the onboarding
 * check resolves, so a fresh activity has a window where navigate() throws (#1079, #1102).
 */
suspend fun NavController.awaitGraph() {
    currentBackStackEntryFlow.first()
}

/** Navigates to a route handed in from outside the graph, once the graph has its first entry. */
@Composable
fun HandlePendingRoute(
    pendingRoute: String?,
    navController: NavController,
    startRoute: String,
    onConsumed: () -> Unit,
    onBeforeNavigate: () -> Unit = {},
) {
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            navController.awaitGraph()
            onBeforeNavigate()
            val tab = mawjaTabForRoute(route)
            when {
                tab != null -> navController.navigateToTab(tab, startRoute)
                navController.currentBackStackEntry?.destination?.route != route -> navController.navigate(route)
            }
            onConsumed()
        }
    }
}

/** [asksFirst] turns a video into a question instead: [onAsk] gets it and nothing plays yet. */
@Composable
fun HandleDeepLinks(
    deeplinkVideoId: String?,
    isShort: Boolean,
    navController: NavController,
    onDeeplinkConsumed: () -> Unit,
    asksFirst: suspend () -> Boolean = { false },
    onAsk: (videoId: String) -> Unit = {},
) {
    val currentAsksFirst by rememberUpdatedState(asksFirst)
    LaunchedEffect(deeplinkVideoId, isShort) {
        val videoId = deeplinkVideoId ?: return@LaunchedEffect
        if (!isShort && currentAsksFirst()) {
            onAsk(videoId)
            onDeeplinkConsumed()
            return@LaunchedEffect
        }
        navController.awaitGraph()
        if (isShort) {
            // Every Shorts queue shares one route, so single-top would reuse whichever Shorts screen
            // is on top and keep its old queue instead of opening the linked short.
            navController.openShorts(ShortsQueueSource.SeededFeed(videoId))
        } else {
            navController.navigate("player/$videoId") {
                launchSingleTop = true
            }
        }
        onDeeplinkConsumed()
    }
}

private const val OFFLINE_NOTICE_DELAY_MS = 3_000L

@Composable
fun OfflineMonitor(
    context: Context,
    navController: NavController,
    snackbarHostState: SnackbarHostState,
    currentRoute: State<String>,
) {
    val connectivity = remember(context) { NetworkConnectivityObserver(context) }
    val isConnected by remember(connectivity) { connectivity.observeConnectivity() }
        .collectAsStateWithLifecycle(initialValue = true)
    val route = currentRoute.value

    LaunchedEffect(isConnected, route) {
        if (isConnected) return@LaunchedEffect

        val airplane =
            android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        val reason = OfflineMode.reason(isConnected, airplane)
        if (!OfflineMode.shouldNotify(reason, route)) return@LaunchedEffect

        delay(OFFLINE_NOTICE_DELAY_MS)

        val result =
            snackbarHostState.showSnackbar(
                message =
                    context.getString(
                        if (reason == OfflineReason.AIRPLANE_MODE) R.string.offline_airplane_mode else R.string.error_no_internet_found,
                    ),
                actionLabel = context.getString(R.string.downloads_title),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) {
            navController.navigate("downloads") {
                launchSingleTop = true
            }
        }
    }
}
