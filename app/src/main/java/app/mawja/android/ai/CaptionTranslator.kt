/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import app.mawja.android.data.transcript.TranscriptCue
import app.mawja.android.player.subtitle.CaptionCandidate
import app.mawja.android.player.subtitle.DualSubtitles

/**
 * Instant Arabic captions, the pure part: a foreign caption track is cut into numbered chunks, each
 * chunk is translated by Gemini with the member's own key (one request per chunk), and the numbered
 * reply is put back on the original timings. The result is cached per video as plain text lines, so
 * a video is translated once. Without a key the player keeps YouTube's own machine translation.
 */
object CaptionTranslator {
    const val TARGET = "ar"
    const val CHUNK_LINES = 120
    const val CHUNK_CHARS = 6_000
    const val MAX_LINES = 1_200
    const val MAX_OUTPUT_TOKENS = 4_096

    private val REPLY_LINE = Regex("""^\s*(\d{1,5})\s*[|:)\-.]\s*(.*\S)\s*$""")
    private val SPACES = Regex("\\s+")

    /**
     * The caption track to translate with Gemini, or null to leave it to YouTube: the second line is
     * Arabic, captions are on, and the primary is an online track in another language.
     */
    fun aiSourceUrl(
        candidates: List<CaptionCandidate>,
        primaryUrl: String?,
        secondaryLanguage: String?,
    ): String? {
        if (primaryUrl == null || !primaryUrl.startsWith("https://")) return null
        if (!DualSubtitles.sameLanguage(secondaryLanguage, TARGET)) return null
        val primary = candidates.firstOrNull { it.url == primaryUrl } ?: return null
        if (DualSubtitles.sameLanguage(primary.languageTag, TARGET)) return null
        return primaryUrl
    }

    /** One line of text per cue: line breaks inside a caption become spaces. */
    fun flatten(text: String): String = SPACES.replace(text, " ").trim()

    /** Index ranges of [cues] (capped at [maxLines]) of at most [maxLinesPerChunk] lines and about [maxChars] characters. */
    fun chunks(
        cues: List<TranscriptCue>,
        maxLinesPerChunk: Int = CHUNK_LINES,
        maxChars: Int = CHUNK_CHARS,
        maxLines: Int = MAX_LINES,
    ): List<IntRange> {
        val n = minOf(cues.size, maxLines)
        if (n <= 0) return emptyList()
        val out = ArrayList<IntRange>()
        var start = 0
        var chars = 0
        for (i in 0 until n) {
            val len = flatten(cues[i].text).length + 8
            val full = i - start >= maxLinesPerChunk || (i > start && chars + len > maxChars)
            if (full) {
                out += start until i
                start = i
                chars = 0
            }
            chars += len
        }
        out += start until n
        return out
    }

    fun prompt(
        cues: List<TranscriptCue>,
        range: IntRange,
    ): String =
        buildString {
            append(
                "Translate each numbered subtitle line into natural, short Arabic (Egyptian Arabic is fine). " +
                    "Keep the meaning, names and numbers. Reply with exactly one line per input line, in the form " +
                    "N|translation, using the same N. No other text.\n\n",
            )
            for (i in range) append(i).append('|').append(flatten(cues[i].text)).append('\n')
        }

    /** "N|text" lines of a reply; other separators a model sometimes uses (N: N) N- N.) are read too. */
    fun parse(reply: String): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        reply.lineSequence().forEach { line ->
            val m = REPLY_LINE.find(line) ?: return@forEach
            val index = m.groupValues[1].toIntOrNull() ?: return@forEach
            val text = m.groupValues[2].trim()
            if (text.isNotEmpty() && index !in out) out[index] = text
        }
        return out
    }

    /** The cues with their translated text, in their own timings; an untranslated cue is left out. */
    fun apply(
        cues: List<TranscriptCue>,
        translations: Map<Int, String>,
    ): List<TranscriptCue> = cues.mapIndexedNotNull { i, cue -> translations[i]?.let { cue.copy(text = it) } }

    /** True when enough of [range] came back to keep the chunk (a model may merge or drop a line or two). */
    fun goodChunk(
        range: IntRange,
        translations: Map<Int, String>,
    ): Boolean {
        val size = range.last - range.first + 1
        if (size <= 0) return false
        val got = range.count { it in translations }
        return got * 10 >= size * 7
    }

    /** A cache file name for a video: letters, digits, '-' and '_' only. */
    fun cacheName(videoId: String): String {
        val safe = videoId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64)
        return (if (safe.isEmpty()) "v${videoId.hashCode().toUInt()}" else safe) + ".txt"
    }

    /** "startMs\tdurationMs\ttext" per line, tabs, newlines and backslashes escaped. */
    fun encode(cues: List<TranscriptCue>): String =
        cues.joinToString("\n") { "${it.startMs}\t${it.durationMs}\t${escape(it.text)}" }

    fun decode(body: String): List<TranscriptCue> =
        body.lineSequence().mapNotNull { line ->
            val a = line.indexOf('\t')
            val b = if (a < 0) -1 else line.indexOf('\t', a + 1)
            if (a <= 0 || b < 0) return@mapNotNull null
            val start = line.substring(0, a).toLongOrNull() ?: return@mapNotNull null
            val duration = line.substring(a + 1, b).toLongOrNull() ?: return@mapNotNull null
            TranscriptCue(start, unescape(line.substring(b + 1)), duration)
        }.toList()

    internal fun escape(text: String): String =
        buildString(text.length) {
            text.forEach { c ->
                when (c) {
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\t' -> append("\\t")
                    '\r' -> {}
                    else -> append(c)
                }
            }
        }

    internal fun unescape(text: String): String =
        buildString(text.length) {
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c == '\\' && i + 1 < text.length) {
                    when (text[i + 1]) {
                        'n' -> append('\n')
                        't' -> append('\t')
                        '\\' -> append('\\')
                        else -> append(text[i + 1])
                    }
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }
}
