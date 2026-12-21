/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.lab

import android.content.Context
import app.mawja.android.ai.CaptionTranslator
import app.mawja.android.data.model.Video
import app.mawja.android.data.transcript.TranscriptCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The phone-only store behind "search inside speech": one small text file per watched video
 * (files/speech_index), the newest [MAX_VIDEOS] kept. Opt-in from the Lab; nothing is uploaded.
 */
object SpeechIndexStore {
    private const val DIR = "speech_index"
    const val MAX_VIDEOS = 200
    private const val MAX_CUES = 4_000

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR)

    private fun file(
        context: Context,
        videoId: String,
    ): File = File(dir(context), CaptionTranslator.cacheName(videoId))

    fun has(
        context: Context,
        videoId: String,
    ): Boolean = file(context, videoId).isFile

    /** Blocking file write; call it off the main thread (the transcript reader already is). */
    fun remember(
        context: Context,
        video: Video,
        cues: List<TranscriptCue>,
    ) {
        val spoken = cues.filter { it.text.isNotBlank() }.take(MAX_CUES)
        if (video.id.isBlank() || spoken.isEmpty()) return
        runCatching {
            val d = dir(context)
            d.mkdirs()
            val doc =
                SpeechDoc(
                    videoId = video.id,
                    title = video.title,
                    channelName = video.channelName,
                    channelId = video.channelId,
                    thumbnailUrl = video.thumbnailUrl,
                    durationSeconds = video.duration,
                    watchedAt = System.currentTimeMillis(),
                    cues = spoken,
                )
            file(context, video.id).writeText(SpeechIndex.encode(doc))
            d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_VIDEOS)?.forEach { it.delete() }
        }
    }

    suspend fun count(context: Context): Int =
        withContext(Dispatchers.IO) { dir(context).listFiles()?.size ?: 0 }

    suspend fun search(
        context: Context,
        query: String,
    ): List<SpeechHit> =
        withContext(Dispatchers.IO) {
            if (SpeechIndex.tokens(query).isEmpty()) return@withContext emptyList()
            val docs =
                dir(context).listFiles().orEmpty().mapNotNull { f ->
                    runCatching { SpeechIndex.decode(f.readText()) }.getOrNull()
                }
            SpeechIndex.search(docs, query)
        }

    suspend fun clear(context: Context) =
        withContext(Dispatchers.IO) {
            dir(context).listFiles()?.forEach { it.delete() }
            Unit
        }
}
