/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/** The «مدّ» tools for a finished video or audio file. */
enum class MediaTool { TRIM, AUDIO, COMPRESS_720, COMPRESS_480 }

/** What to run: a tool, and for [MediaTool.TRIM] the clip (end null = to the end of the file). */
data class ToolRequest(
    val tool: MediaTool,
    val startMs: Long = 0,
    val endMs: Long? = null,
)

/** Pure planning of the tools (JVM-tested): times, trim checks, output names and types, encoder targets. */
object ToolPlan {
    /** Shortest clip a trim may produce. */
    const val MIN_CLIP_MS = 1_000L

    const val HEIGHT_720 = 720
    const val HEIGHT_480 = 480

    /** Video bit rates for "compress": 2.5 Mbps at 720p, 1.2 Mbps at 480p (H.264). */
    const val BITRATE_720 = 2_500_000
    const val BITRATE_480 = 1_200_000

    /** Containers Media3 cannot read on the device: no tools for them. */
    private val UNREADABLE = setOf("wmv", "asf", "wma", "rm", "rmvb")

    /** Why a trim cannot run, or [OK]. */
    enum class TrimCheck { OK, BAD_START, BAD_END, START_PAST_END, END_BEFORE_START, TOO_SHORT, NOTHING_TO_TRIM }

    /** A checked trim: [request] is set only when [check] is [TrimCheck.OK]. */
    data class Trim(
        val check: TrimCheck,
        val request: ToolRequest? = null,
    )

    /**
     * A time typed by the user, in ms: "90", "1:30", "01:02:03", "1:30.5" (Arabic-Indic digits and
     * the Arabic decimal comma too). Minutes and seconds after a colon must be below 60. Null otherwise.
     */
    fun parseTime(text: String?): Long? {
        val t = normalizeDigits(text ?: return null).trim().replace(',', '.').replace('٫', '.')
        if (t.isEmpty()) return null
        val parts = t.split(':')
        if (parts.size > 3) return null
        val whole = parts.dropLast(1)
        if (whole.any { p -> p.isEmpty() || p.length > 4 || !p.all { it in '0'..'9' } }) return null
        val last = parts.last()
        if (!Regex("""\d{1,7}(\.\d{1,3})?""").matches(last)) return null
        val secondsWhole = last.substringBefore('.').toLong()
        val fraction = last.substringAfter('.', "").padEnd(3, '0').toLong()
        if (parts.size > 1 && secondsWhole >= 60) return null
        if (parts.size == 3 && whole[1].toLong() >= 60) return null
        val minutes =
            when (parts.size) {
                3 -> whole[0].toLong() * 60 + whole[1].toLong()
                2 -> whole[0].toLong()
                else -> 0L
            }
        return (minutes * 60 + secondsWhole) * 1000 + fraction
    }

    /** "1:02:03", "2:03" or "0:05", with ".5" style tenths when the time has them. */
    fun formatTime(ms: Long): String {
        val v = ms.coerceAtLeast(0)
        val totalSeconds = v / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        val base =
            if (h > 0) {
                String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
            } else {
                String.format(Locale.ROOT, "%d:%02d", m, s)
            }
        val rest = v % 1000
        return if (rest == 0L) base else base + "." + String.format(Locale.ROOT, "%03d", rest).trimEnd('0')
    }

    /**
     * Checks a trim typed as text. A blank start is 0; a blank end (or one at or past the end of the
     * file) means "to the end". [durationMs] ≤ 0 when unknown: then only the order of the two is checked.
     */
    fun trim(
        startText: String?,
        endText: String?,
        durationMs: Long,
    ): Trim {
        val start = if (startText.isNullOrBlank()) 0L else parseTime(startText) ?: return Trim(TrimCheck.BAD_START)
        var end = if (endText.isNullOrBlank()) null else parseTime(endText) ?: return Trim(TrimCheck.BAD_END)
        if (durationMs > 0 && start >= durationMs) return Trim(TrimCheck.START_PAST_END)
        if (end != null && durationMs > 0 && end >= durationMs) end = null
        if (end != null && end <= start) return Trim(TrimCheck.END_BEFORE_START)
        val stop = end ?: durationMs.takeIf { it > 0 }
        if (stop != null && stop - start < MIN_CLIP_MS) return Trim(TrimCheck.TOO_SHORT)
        if (start == 0L && end == null) return Trim(TrimCheck.NOTHING_TO_TRIM)
        return Trim(TrimCheck.OK, ToolRequest(MediaTool.TRIM, start, end))
    }

    /** The tools that fit a file: video gets all four (compress only to a smaller picture), audio only trim. */
    fun toolsFor(
        fileName: String,
        mimeType: String?,
        videoHeight: Int = 0,
    ): List<MediaTool> {
        if (SmartNaming.extension(fileName) in UNREADABLE) return emptyList()
        return when (SmartNaming.category(fileName, mimeType)) {
            FileCategory.VIDEO ->
                buildList {
                    add(MediaTool.TRIM)
                    add(MediaTool.AUDIO)
                    if (videoHeight <= 0 || videoHeight > HEIGHT_720) add(MediaTool.COMPRESS_720)
                    if (videoHeight <= 0 || videoHeight > HEIGHT_480) add(MediaTool.COMPRESS_480)
                }
            FileCategory.MUSIC -> listOf(MediaTool.TRIM)
            else -> emptyList()
        }
    }

    /** True when the output has no picture (audio extraction, or trimming an audio file). */
    fun audioOnly(
        tool: MediaTool,
        sourceName: String,
        sourceMime: String?,
    ): Boolean = tool == MediaTool.AUDIO || SmartNaming.category(sourceName, sourceMime) == FileCategory.MUSIC

    /** The output's extension: M4A (AAC in MP4) for sound only, MP4 (H.264 + AAC) otherwise. */
    fun extension(
        tool: MediaTool,
        sourceName: String,
        sourceMime: String?,
    ): String = if (audioOnly(tool, sourceName, sourceMime)) "m4a" else "mp4"

    fun mimeType(
        tool: MediaTool,
        sourceName: String,
        sourceMime: String?,
    ): String = if (audioOnly(tool, sourceName, sourceMime)) "audio/mp4" else "video/mp4"

    /** Height to scale the picture to, or 0 to keep it. */
    fun targetHeight(tool: MediaTool): Int =
        when (tool) {
            MediaTool.COMPRESS_720 -> HEIGHT_720
            MediaTool.COMPRESS_480 -> HEIGHT_480
            else -> 0
        }

    /** Video bit rate to ask the encoder for, or 0 for the encoder's own choice. */
    fun bitrate(tool: MediaTool): Int =
        when (tool) {
            MediaTool.COMPRESS_720 -> BITRATE_720
            MediaTool.COMPRESS_480 -> BITRATE_480
            else -> 0
        }

    /** "Film (10s-1m30s).mp4", "Film.m4a", "Film (720p).mp4": clean, no characters a file system refuses. */
    fun outputName(
        sourceName: String,
        sourceMime: String?,
        request: ToolRequest,
    ): String {
        val ext = extension(request.tool, sourceName, sourceMime)
        val base = (if (SmartNaming.extension(sourceName).isNotEmpty()) sourceName.substringBeforeLast('.') else sourceName).trim()
        val stem = base.ifBlank { "clip" }
        val suffix =
            when (request.tool) {
                MediaTool.TRIM -> " (${label(request.startMs)}-${request.endMs?.let(::label) ?: "end"})"
                MediaTool.AUDIO -> ""
                MediaTool.COMPRESS_720 -> " (720p)"
                MediaTool.COMPRESS_480 -> " (480p)"
            }
        return SmartNaming.clean("$stem$suffix.$ext", fallback = "clip.$ext")
    }

    /** A time for a file name: "45s", "1m30s", "1h02m03s", "0s". */
    fun label(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            h > 0 -> String.format(Locale.ROOT, "%dh%02dm%02ds", h, m, sec)
            m > 0 -> String.format(Locale.ROOT, "%dm%02ds", m, sec)
            else -> "${sec}s"
        }
    }

    /** Short tag stored on the new item's link ("tool://<source>/<tag>"). */
    fun tag(tool: MediaTool): String = tool.name.lowercase(Locale.ROOT)

    private fun normalizeDigits(text: String): String =
        buildString(text.length) {
            text.forEach { c ->
                append(
                    when (c) {
                        in '٠'..'٩' -> '0' + (c - '٠')
                        in '۰'..'۹' -> '0' + (c - '۰')
                        else -> c
                    },
                )
            }
        }
}

/**
 * Runs the tools with Media3 Transformer on the main looper, one export at a time. The output is
 * written to the app's cache, then added as a finished download ([DownloadEngine.addToolOutput]).
 * [DownloadService] watches [running] to stay in the foreground with a progress notification.
 */
@OptIn(UnstableApi::class)
object MediaToolRunner {
    /** The export in progress: what it works on and how far it is (percent, -1 while unknown). */
    data class Running(
        val sourceId: String,
        val title: String,
        val tool: MediaTool,
        val percent: Int,
    )

    private val _running = MutableStateFlow<Running?>(null)
    val running: StateFlow<Running?> = _running.asStateFlow()

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var current: Job? = null

    fun busy(): Boolean = mutex.isLocked

    /**
     * Starts [request] on the finished [item]. Returns false (and runs nothing) while another export
     * runs. [onDone] is called on the main thread with the new item, or the failure (a cancel included).
     */
    fun start(
        context: Context,
        item: DownloadItem,
        request: ToolRequest,
        onDone: (Result<DownloadItem>) -> Unit = {},
    ): Boolean {
        val source = item.contentUri ?: return false
        if (!mutex.tryLock()) return false
        val app = context.applicationContext
        _running.value = Running(item.id, item.title, request.tool, -1)
        current =
            scope.launch {
                val result =
                    try {
                        val file = export(app, item, Uri.parse(source), request) { p -> _running.value = _running.value?.copy(percent = p) }
                        try {
                            val name = ToolPlan.outputName(item.fileName, item.mimeType, request)
                            val mime = ToolPlan.mimeType(request.tool, item.fileName, item.mimeType)
                            val added =
                                withContext(Dispatchers.IO) {
                                    DownloadEngine.addToolOutput(app, item, file, name, mime, ToolPlan.tag(request.tool))
                                }
                            Result.success(added)
                        } finally {
                            file.delete()
                        }
                    } catch (c: CancellationException) {
                        Result.failure(c)
                    } catch (t: Throwable) {
                        Result.failure(t)
                    } finally {
                        _running.value = null
                        current = null
                        mutex.unlock()
                    }
                runCatching { onDone(result) }
            }
        return true
    }

    /** Stops the export in progress (its partial output is deleted). */
    fun cancel() {
        current?.cancel()
    }

    private suspend fun export(
        context: Context,
        item: DownloadItem,
        source: Uri,
        request: ToolRequest,
        onProgress: (Int) -> Unit,
    ): File =
        withContext(Dispatchers.Main) {
            val audioOnly = ToolPlan.audioOnly(request.tool, item.fileName, item.mimeType)
            val dir = File(context.cacheDir, "tools").apply { mkdirs() }
            val out = File(dir, "${UUID.randomUUID()}.${ToolPlan.extension(request.tool, item.fileName, item.mimeType)}")
            val mediaItem =
                MediaItem
                    .Builder()
                    .setUri(source)
                    .apply {
                        if (request.tool == MediaTool.TRIM) {
                            val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(request.startMs)
                            request.endMs?.let { clip.setEndPositionMs(it) }
                            setClippingConfiguration(clip.build())
                        }
                    }.build()
            val edited =
                EditedMediaItem
                    .Builder(mediaItem)
                    .apply {
                        if (audioOnly) setRemoveVideo(true)
                        val height = ToolPlan.targetHeight(request.tool)
                        if (height > 0) setEffects(Effects(listOf(), listOf(Presentation.createForHeight(height))))
                    }.build()
            val builder =
                Transformer
                    .Builder(context)
                    .setLooper(Looper.getMainLooper())
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
            if (!audioOnly) builder.setVideoMimeType(MimeTypes.VIDEO_H264)
            val bitrate = ToolPlan.bitrate(request.tool)
            if (bitrate > 0) {
                val settings = VideoEncoderSettings.Builder().setBitrate(bitrate).build()
                builder.setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(settings).build())
            }
            val finished = CompletableDeferred<Unit>()
            builder.addListener(
                object : Transformer.Listener {
                    override fun onCompleted(
                        composition: Composition,
                        exportResult: ExportResult,
                    ) {
                        finished.complete(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        finished.completeExceptionally(exportException)
                    }
                },
            )
            val transformer = builder.build()
            coroutineScope {
                transformer.start(edited, out.absolutePath)
                val holder = ProgressHolder()
                val poll =
                    launch {
                        while (isActive) {
                            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                            delay(PROGRESS_TICK_MS)
                        }
                    }
                try {
                    finished.await()
                } catch (t: Throwable) {
                    // Cancelled (the user, or the scope) or failed: stop the codecs, drop the half-written file.
                    runCatching { transformer.cancel() }
                    out.delete()
                    throw t
                } finally {
                    poll.cancel()
                }
            }
            out
        }

    private const val PROGRESS_TICK_MS = 500L
}
