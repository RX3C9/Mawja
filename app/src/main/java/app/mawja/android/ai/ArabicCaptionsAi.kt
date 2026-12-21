/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import android.content.Context
import app.mawja.android.data.transcript.TranscriptCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Translates a foreign caption track into Arabic with the member's own Gemini key, chunk by chunk
 * ([CaptionTranslator]), and keeps the result on the phone (files/ai_captions) so each video is
 * translated once. Nothing goes to a Mawja server; the words go to Google only, with the user's key.
 */
object ArabicCaptionsAi {
    private const val DIR = "ai_captions"
    private const val MAX_CACHED = 60

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR)

    suspend fun cached(
        context: Context,
        videoId: String,
    ): List<TranscriptCue>? =
        withContext(Dispatchers.IO) {
            val file = File(dir(context), CaptionTranslator.cacheName(videoId))
            if (!file.isFile) return@withContext null
            runCatching { CaptionTranslator.decode(file.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
        }

    /**
     * Arabic cues for [source], or null when there is no key, the allowance is used up or Gemini said
     * no to the first chunk. [onProgress] gets the lines translated so far after every chunk, on the
     * caller's dispatcher, so the second subtitle line fills in while the rest is still on its way.
     */
    suspend fun translate(
        context: Context,
        videoId: String,
        source: List<TranscriptCue>,
        onProgress: (List<TranscriptCue>) -> Unit = {},
    ): List<TranscriptCue>? {
        cached(context, videoId)?.let { return it }
        if (source.isEmpty() || CloudAi.userKey(context).isBlank()) return null
        val translations = HashMap<Int, String>()
        var anyGood = false
        var finished = true
        for ((n, range) in CaptionTranslator.chunks(source).withIndex()) {
            val outcome = CloudAi.complete(context, CaptionTranslator.prompt(source, range), CaptionTranslator.MAX_OUTPUT_TOKENS)
            if (outcome !is CloudAi.Outcome.Text) {
                if (n == 0) return null
                finished = false
                break
            }
            val got = CaptionTranslator.parse(outcome.text).filterKeys { it in range }
            translations.putAll(got)
            if (CaptionTranslator.goodChunk(range, got)) anyGood = true
            onProgress(CaptionTranslator.apply(source, translations))
        }
        if (!anyGood) return null
        val result = CaptionTranslator.apply(source, translations)
        // A track cut short (allowance used up, offline) is shown but not kept, so it is finished next time.
        if (finished) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val d = dir(context)
                    d.mkdirs()
                    File(d, CaptionTranslator.cacheName(videoId)).writeText(CaptionTranslator.encode(result))
                    d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_CACHED)?.forEach { it.delete() }
                }
            }
        }
        return result
    }
}
