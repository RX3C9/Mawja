/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import app.mawja.android.data.local.VideoHistoryEntry
import java.util.Calendar
import java.util.TimeZone

/** What the last month of watching says about when you watch and whether you finish what you open. */
data class WatchRhythm(
    /** Hour of day (0..23) most videos were last watched in, or null with no history. */
    val peakHour: Int?,
    /** Share (0..100) of watching that falls late at night, 22:00 to 05:00. */
    val nightPercent: Int,
    /** Share (0..100) of videos watched to at least 80%. */
    val finishedPercent: Int,
    /** Share (0..100) of videos dropped within the first 20%. */
    val droppedPercent: Int,
    /** How many videos the finish and drop shares are based on. */
    val sample: Int,
    /** How many videos the hours are based on. */
    val hoursSample: Int,
)

/** Computed on the phone from watch history; nothing leaves the device. */
object RhythmRules {
    const val WINDOW_DAYS = 30
    const val NIGHT_FROM_HOUR = 22
    const val NIGHT_UNTIL_HOUR = 5
    const val FINISHED_AT = 0.8f
    const val DROPPED_BELOW = 0.2f
}

object WatchRhythms {
    fun of(
        history: List<VideoHistoryEntry>,
        nowMs: Long,
        zone: TimeZone = TimeZone.getDefault(),
    ): WatchRhythm {
        val since = nowMs - RhythmRules.WINDOW_DAYS * 24L * 60 * 60 * 1000
        val recent = history.filter { it.timestamp in since..nowMs && !it.isShort && !it.isLocal }.distinctBy { it.videoId }
        val cal = Calendar.getInstance(zone)
        val hours =
            recent.map { e ->
                cal.timeInMillis = e.timestamp
                cal.get(Calendar.HOUR_OF_DAY)
            }
        val perHour = IntArray(24)
        hours.forEach { perHour[it]++ }
        val best = perHour.maxOrNull() ?: 0
        val peak = if (hours.isEmpty() || best <= 0) null else perHour.indexOfFirst { it == best }
        val night = hours.count { it >= RhythmRules.NIGHT_FROM_HOUR || it < RhythmRules.NIGHT_UNTIL_HOUR }
        val measured = recent.filter { it.duration > 0 }
        val finished = measured.count { it.position.toFloat() / it.duration.toFloat() >= RhythmRules.FINISHED_AT }
        val dropped = measured.count { it.position.toFloat() / it.duration.toFloat() < RhythmRules.DROPPED_BELOW }
        return WatchRhythm(
            peakHour = peak,
            nightPercent = if (hours.isEmpty()) 0 else night * 100 / hours.size,
            finishedPercent = if (measured.isEmpty()) 0 else finished * 100 / measured.size,
            droppedPercent = if (measured.isEmpty()) 0 else dropped * 100 / measured.size,
            sample = measured.size,
            hoursSample = hours.size,
        )
    }

    /** True when there is enough history for the numbers to mean something. */
    fun enough(rhythm: WatchRhythm): Boolean = rhythm.hoursSample >= 5
}
