package app.mawja.android.data.local

import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What Deep Flow and paused watch history allow to be recorded. Writers ask here instead of reading
 * the preferences themselves, so every one of them follows the same rules.
 */
@Singleton
class PrivacyGate internal constructor(
    private val deepMawjaActive: suspend () -> Boolean,
    private val watchHistoryPaused: suspend () -> Boolean,
    private val scrobbleDuringDeepMawja: suspend () -> Boolean,
) {
    @Inject
    constructor(preferences: PlayerPreferences) : this(
        deepMawjaActive = preferences::isDeepMawjaCurrentlyActive,
        watchHistoryPaused = { preferences.watchHistoryPaused.first() },
        scrobbleDuringDeepMawja = { preferences.deepMawjaScrobble.first() },
    )

    /** Deep Flow is on and its timer has not run out. */
    suspend fun isDeepMawjaActive(): Boolean = deepMawjaActive()

    suspend fun isWatchHistoryPaused(): Boolean = watchHistoryPaused()

    /** Listens go to scrobbling services unless Deep Flow is on and the user kept them private. */
    suspend fun allowsScrobbling(): Boolean = !deepMawjaActive() || scrobbleDuringDeepMawja()
}
