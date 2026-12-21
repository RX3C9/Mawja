/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import app.mawja.android.data.local.VideoHistoryEntry
import java.time.Instant
import java.time.ZoneId

/** One channel's share of the year. */
data class YearChannel(
    val name: String,
    val minutes: Int,
    val videos: Int,
)

/**
 * "Your year on Mawja" (Pro), computed on the phone from watch history; nothing leaves the device.
 * History keeps the last position per video, so minutes are a close lower estimate.
 */
data class YearStory(
    val year: Int,
    val minutes: Int,
    val videos: Int,
    val channels: Int,
    val topChannels: List<YearChannel>,
    /** Minutes per month, January first. */
    val perMonth: List<Int>,
    /** 1..12, or null with no watching. */
    val busiestMonth: Int?,
    /** Videos watched to at least nine tenths. */
    val finished: Int,
    val shorts: Int,
    val musicMinutes: Int,
    /** Share of minutes started between 22:00 and 05:00. */
    val nightPercent: Int,
) {
    /** Enough of the year to tell a story about. */
    val enough: Boolean get() = videos >= MIN_VIDEOS

    companion object {
        const val MIN_VIDEOS = 5
        const val TOP = 3
        private const val MONTHS = 12
        private const val FINISHED_PERCENT = 90

        /** This year's story, or last year's while this one is still too thin (early January). */
        fun pick(
            history: List<VideoHistoryEntry>,
            nowMs: Long,
            zone: ZoneId,
        ): YearStory {
            val year = Instant.ofEpochMilli(nowMs).atZone(zone).year
            val current = of(history, year, zone)
            if (current.enough) return current
            val last = of(history, year - 1, zone)
            return if (last.enough) last else current
        }

        fun of(
            history: List<VideoHistoryEntry>,
            year: Int,
            zone: ZoneId,
        ): YearStory {
            val rows =
                history
                    .filter { !it.isLocal && Instant.ofEpochMilli(it.timestamp).atZone(zone).year == year }
                    .distinctBy { it.videoId }
            val watched = rows.map { e -> if (e.duration > 0) e.position.coerceIn(0, e.duration) else e.position.coerceAtLeast(0) }
            val pairs = rows.zip(watched)
            val totalMs = watched.sum()
            val perMonthMs = LongArray(MONTHS)
            var nightMs = 0L
            for ((e, ms) in pairs) {
                val at = Instant.ofEpochMilli(e.timestamp).atZone(zone)
                perMonthMs[at.monthValue - 1] += ms
                if (at.hour >= 22 || at.hour < 5) nightMs += ms
            }
            val byChannel =
                pairs
                    .filter { it.first.channelName.isNotBlank() }
                    .groupBy { it.first.channelId.ifBlank { it.first.channelName } }
            val top =
                byChannel.values
                    .map { list -> YearChannel(list.first().first.channelName, (list.sumOf { it.second } / 60_000L).toInt(), list.size) }
                    .filter { it.minutes > 0 || it.videos > 0 }
                    .sortedWith(compareByDescending<YearChannel> { it.minutes }.thenByDescending { it.videos }.thenBy { it.name })
                    .take(TOP)
            val busiest = perMonthMs.indices.maxByOrNull { perMonthMs[it] }?.takeIf { perMonthMs[it] > 0 }?.plus(1)
            return YearStory(
                year = year,
                minutes = (totalMs / 60_000L).toInt(),
                videos = rows.size,
                channels = byChannel.size,
                topChannels = top,
                perMonth = perMonthMs.map { (it / 60_000L).toInt() },
                busiestMonth = busiest,
                finished = rows.count { it.duration > 0 && it.position * 100 >= it.duration * FINISHED_PERCENT },
                shorts = rows.count { it.isShort },
                musicMinutes = (pairs.filter { it.first.isMusic }.sumOf { it.second } / 60_000L).toInt(),
                nightPercent = if (totalMs > 0) ((nightMs * 100) / totalMs).toInt() else 0,
            )
        }
    }
}
