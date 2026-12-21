/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import app.mawja.android.ai.CaptionTranslator
import app.mawja.android.ai.VideoInsights
import app.mawja.android.data.transcript.TranscriptCue
import app.mawja.android.player.subtitle.CaptionCandidate

/** One watched video's spoken words, as kept on the phone for "search inside speech". */
data class SpeechDoc(
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelId: String,
    val thumbnailUrl: String,
    val durationSeconds: Int,
    val watchedAt: Long,
    val cues: List<TranscriptCue>,
)

/** A moment in a watched video where the phrase is said. */
data class SpeechHit(
    val doc: SpeechDoc,
    val startMs: Long,
    val text: String,
    val score: Double,
)

/**
 * "Search inside speech", the pure part: the file format of one remembered video and the search
 * across all of them. Matching folds Arabic spelling (hamza and alef forms, ta marbuta, alef
 * maqsura, tashkeel) and case with [VideoInsights.normalise]; the whole phrase scores above all of
 * its words, which score above most of them. Each cue is read with the next one, so a phrase split
 * across two caption lines is still found.
 */
object SpeechIndex {
    private const val MAGIC = "MAWJA-SPEECH 1"
    private const val BODY = "--"
    const val PER_VIDEO = 3
    private const val NEAR_MS = 10_000L
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    fun encode(doc: SpeechDoc): String =
        buildString {
            append(MAGIC).append('\n')
            field("id", doc.videoId)
            field("title", doc.title)
            field("channel", doc.channelName)
            field("channelId", doc.channelId)
            field("thumb", doc.thumbnailUrl)
            field("dur", doc.durationSeconds.toString())
            field("at", doc.watchedAt.toString())
            append(BODY).append('\n')
            append(CaptionTranslator.encode(doc.cues))
        }

    private fun StringBuilder.field(
        name: String,
        value: String,
    ) {
        append(name).append('\t').append(CaptionTranslator.escape(value)).append('\n')
    }

    fun decode(body: String): SpeechDoc? {
        if (!body.startsWith(MAGIC)) return null
        val split = body.indexOf("\n$BODY\n")
        if (split < 0) return null
        val fields =
            body
                .substring(MAGIC.length, split)
                .lineSequence()
                .mapNotNull { line ->
                    val tab = line.indexOf('\t')
                    if (tab <= 0) null else line.substring(0, tab) to CaptionTranslator.unescape(line.substring(tab + 1))
                }.toMap()
        val id = fields["id"]?.takeIf { it.isNotBlank() } ?: return null
        return SpeechDoc(
            videoId = id,
            title = fields["title"].orEmpty(),
            channelName = fields["channel"].orEmpty(),
            channelId = fields["channelId"].orEmpty(),
            thumbnailUrl = fields["thumb"].orEmpty(),
            durationSeconds = fields["dur"]?.toIntOrNull() ?: 0,
            watchedAt = fields["at"]?.toLongOrNull() ?: 0L,
            cues = CaptionTranslator.decode(body.substring(split + BODY.length + 2)),
        )
    }

    /** Words of [text], spelling folded, for matching. */
    fun tokens(text: String): List<String> = NON_WORD.split(VideoInsights.normalise(text)).filter { it.isNotEmpty() }

    /** How well [window] says [query]: 0 when it does not. */
    fun score(
        window: String,
        queryTokens: List<String>,
    ): Double {
        if (queryTokens.isEmpty()) return 0.0
        val words = tokens(window)
        if (words.isEmpty()) return 0.0
        val joined = " " + words.joinToString(" ") + " "
        if (joined.contains(" " + queryTokens.joinToString(" ") + " ")) return 3.0
        val set = words.toSet()
        // A word counts when it is said whole, or as the start of a longer word (plurals, suffixes).
        val found = queryTokens.count { q -> q in set || (q.length >= 3 && words.any { it.startsWith(q) }) }
        return when {
            found == queryTokens.size -> 2.0
            queryTokens.size >= 3 && found * 10 >= queryTokens.size * 7 -> 1.0 * found / queryTokens.size
            else -> 0.0
        }
    }

    /** The best moments for [query] across [docs], best first; at most [PER_VIDEO] per video and [limit] in all. */
    fun search(
        docs: List<SpeechDoc>,
        query: String,
        limit: Int = 60,
    ): List<SpeechHit> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<SpeechHit>()
        for (doc in docs) {
            val cues = doc.cues
            val local = ArrayList<SpeechHit>()
            for (i in cues.indices) {
                val own = score(cues[i].text, q)
                val joined = if (own > 0.0 || i + 1 > cues.lastIndex) own else score(cues[i].text + " " + cues[i + 1].text, q) * 0.9
                if (joined > 0.0) local += SpeechHit(doc, cues[i].startMs, cues[i].text.trim(), joined)
            }
            val kept = ArrayList<SpeechHit>()
            for (h in local.sortedWith(compareByDescending<SpeechHit> { it.score }.thenBy { it.startMs })) {
                if (kept.size == PER_VIDEO) break
                if (kept.none { kotlin.math.abs(it.startMs - h.startMs) < NEAR_MS }) kept += h
            }
            hits += kept
        }
        return hits
            .sortedWith(compareByDescending<SpeechHit> { it.score }.thenByDescending { it.doc.watchedAt }.thenBy { it.startMs })
            .take(limit)
    }

    /**
     * The track worth remembering for a video: an online track in the spoken language, YouTube's
     * speech-recognition track or an authored one, never a machine translation. Null when none.
     */
    fun pickTrack(candidates: List<CaptionCandidate>): String? =
        candidates
            .filter { it.url.startsWith("https://") && !it.isTranslated }
            .sortedBy { if (it.isAutoGenerated) 0 else 1 }
            .firstOrNull()
            ?.url
}
