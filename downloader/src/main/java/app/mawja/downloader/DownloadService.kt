/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteCallbackList
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.mawja.downloader.api.IDownloadCallback
import app.mawja.downloader.api.IMawjaDownloader
import app.mawja.downloader.api.IRangeProgress
import app.mawja.downloader.api.MawjaDownloaderContract
import app.mawja.downloader.api.MawjaDownloaderContract.Item
import app.mawja.downloader.api.MawjaDownloaderContract.Request
import app.mawja.downloader.api.MawjaDownloaderContract.State
import app.mawja.downloader.api.MawjaDownloaderContract.Range
import app.mawja.downloader.api.MawjaDownloaderContract.RangeResult
import app.mawja.downloader.remote.DownloaderRemoteConfig
import app.mawja.downloader.ui.MainActivity
import app.mawja.remote.DownloadBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.Locale

/**
 * Bound service other Mawja apps talk to. Access is limited by the signature permission
 * declared in the manifest, so a foreign app cannot queue downloads here.
 */
class DownloadService :
    Service(),
    DownloadListener {
    private val callbacks = RemoteCallbackList<IDownloadCallback>()
    private var foreground = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val binder =
        object : IMawjaDownloader.Stub() {
            override fun apiVersion(): Int = MawjaDownloaderContract.API_VERSION

            override fun enqueue(request: Bundle?): String {
                val req = requireNotNull(request) { "request is null" }
                // New work is refused while config/downloader blocks it; running items still finish.
                val block = DownloaderRemoteConfig.admit(null)
                if (block.blocks) throw IllegalStateException(MawjaDownloaderContract.blockedMessage(block.code, blockDetail(block)))
                val url = requireNotNull(req.getString(Request.URL)) { "url is required" }
                val lower = url.trim().lowercase(Locale.ROOT)
                require(lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("ftp://")) { "unsupported url" }
                val kind = LinkResolvers.kind(url)
                require(LinkResolvers.supported(kind)) { "unsupported link: ${kind.name.lowercase(Locale.ROOT)}" }
                val headersBundle = req.getBundle(Request.HEADERS)
                val headers =
                    headersBundle?.keySet()?.associateWith { headersBundle.getString(it).orEmpty() }.orEmpty()
                val title = req.getString(Request.TITLE).orEmpty().ifBlank { url.substringAfterLast('/') }
                return DownloadEngine.enqueue(
                    this@DownloadService,
                    DownloadItem(
                        id = "",
                        title = title,
                        url = url,
                        fileName = req.getString(Request.FILE_NAME).orEmpty().ifBlank { title },
                        mimeType = req.getString(Request.MIME_TYPE) ?: "application/octet-stream",
                        subfolder = req.getString(Request.SUBFOLDER).orEmpty(),
                        headers = headers,
                        sourceId = req.getString(Request.SOURCE_ID),
                    ),
                )
            }

            override fun cancel(id: String?) {
                id?.let(DownloadEngine::cancel)
            }

            override fun list(): MutableList<Bundle> = DownloadEngine.items.value.map { it.toBundle() }.toMutableList()

            override fun registerCallback(callback: IDownloadCallback?) {
                callback?.let { callbacks.register(it) }
            }

            override fun unregisterCallback(callback: IDownloadCallback?) {
                callback?.let { callbacks.unregister(it) }
            }

            override fun fetchRange(
                request: Bundle?,
                target: ParcelFileDescriptor?,
                offset: Long,
                maxBytes: Long,
                token: String?,
                progress: IRangeProgress?,
            ): Bundle {
                val req = requireNotNull(request) { "request is null" }
                DownloaderRemoteConfig.refreshIfStale(this@DownloadService)
                val block = DownloaderRemoteConfig.admit(req.getString(Range.JOB_ID))
                if (block.blocks) return blockedResult(block)
                val id = token?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString()
                updateForeground(extra = 1)
                try {
                    return RangeFetcher.fetch(req, target, offset, maxBytes, id, progress)
                } finally {
                    updateForeground()
                }
            }

            override fun cancelRange(token: String?) {
                token?.let(RangeFetcher::cancel)
            }
        }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        DownloadEngine.init(this)
        DownloadEngine.addListener(this)
        DownloaderRemoteConfig.refreshIfStale(this)
        // A running tool (trim, audio, compress) keeps the service in the foreground like a download.
        MediaToolRunner.running.onEach { updateForeground() }.launchIn(scope)
    }

    /** A fetchRange answer that wrote nothing: no HTTP code, plus why (older clients just see an error). */
    private fun blockedResult(block: DownloadBlock): Bundle =
        Bundle().apply {
            putInt(RangeResult.CODE, 0)
            putLong(RangeResult.WRITTEN, 0L)
            putInt(RangeResult.BLOCKED, block.code)
            putString(RangeResult.ERROR, blockDetail(block))
            DownloaderRemoteConfig.maintenanceMessage(Locale.getDefault().language).takeIf { it.isNotBlank() }?.let {
                putString(RangeResult.BLOCK_MESSAGE, it)
            }
        }

    private fun blockDetail(block: DownloadBlock): String = "Mawja Downloader refused new downloads: ${block.name.lowercase()}"

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> DownloadEngine.pauseAll()
            ACTION_RESUME_ALL -> DownloadEngine.resumeAll()
            ACTION_CANCEL_TOOL -> MediaToolRunner.cancel()
        }
        updateForeground()
        // Nothing to carry: do not linger as a started service (a bound client still keeps it).
        if (!foreground) stopSelf(startId)
        return START_NOT_STICKY
    }

    /**
     * Android 15+ caps dataSync foreground services (6 h a day). When the cap is hit the system
     * calls this and the service must leave the foreground within seconds, or the app is crashed
     * with ForegroundServiceDidNotStopInTimeException. Running transfers carry on while a client
     * stays bound; the next transfer tries to go foreground again (and is refused until the cap resets).
     */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        leaveForeground()
    }

    @Synchronized
    private fun leaveForeground() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        DownloadEngine.removeListener(this)
        scope.cancel()
        callbacks.kill()
        super.onDestroy()
    }

    override fun onChanged(item: DownloadItem) {
        broadcast(item)
        updateForeground()
    }

    @Synchronized
    private fun broadcast(item: DownloadItem) {
        val n = callbacks.beginBroadcast()
        try {
            for (i in 0 until n) {
                val cb = callbacks.getBroadcastItem(i)
                runCatching {
                    when (item.state) {
                        State.QUEUED -> cb.onQueued(item.id, item.title)
                        State.RUNNING -> cb.onProgress(item.id, item.downloaded, item.total)
                        State.COMPLETED -> cb.onCompleted(item.id, item.contentUri, item.mimeType)
                        State.FAILED -> cb.onFailed(item.id, item.error)
                        State.CANCELLED -> cb.onCancelled(item.id)
                    }
                }
            }
        } finally {
            callbacks.finishBroadcast()
        }
    }

    @Synchronized
    private fun updateForeground(extra: Int = 0) {
        val tool = if (MediaToolRunner.running.value != null) 1 else 0
        val active = DownloadEngine.activeCount() + RangeFetcher.active.value + extra + tool
        if (active > 0) {
            val notification = buildNotification(active)
            if (!foreground) {
                // Android 12+ may refuse a background foreground-service start; downloads keep running
                // while a client stays bound, so a refusal is not fatal.
                var started = false
                foreground =
                    runCatching {
                        startService(Intent(this, DownloadService::class.java))
                        started = true
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
                        )
                    }.isSuccess
                // A started service that could not go foreground would otherwise stay started (and
                // keep the process) after the last transfer; the binding alone keeps it alive meanwhile.
                if (!foreground && started) stopSelf()
            } else {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
            }
        } else if (foreground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foreground = false
            stopSelf()
        }
    }

    private fun buildNotification(active: Int): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        MediaToolRunner.running.value?.let { tool -> return toolNotification(tool, open) }
        val items = DownloadEngine.items.value
        val running = items.filter { it.state == State.RUNNING }
        val totalBytes = running.sumOf { it.total.coerceAtLeast(0) }
        val doneBytes = running.sumOf { it.downloaded }
        val speed = running.sumOf { it.speedBps }
        val first = running.firstOrNull()
        val text =
            if (first != null) {
                getString(R.string.notification_speed, first.title, android.text.format.Formatter.formatShortFileSize(this, speed))
            } else {
                getString(R.string.notification_mawja_transfers)
            }
        val builder =
            NotificationCompat
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(getString(R.string.notification_running, active))
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(open)
                .setProgress(100, if (totalBytes > 0) ((doneBytes * 100) / totalBytes).toInt() else 0, totalBytes <= 0)
        if (running.isNotEmpty()) {
            builder.addAction(0, getString(R.string.action_pause_all), serviceIntent(ACTION_PAUSE_ALL))
        } else if (items.any { it.isActive && it.paused }) {
            builder.addAction(0, getString(R.string.action_resume_all), serviceIntent(ACTION_RESUME_ALL))
        }
        return builder.build()
    }

    /** A tool export in progress: its name, the file, a progress bar and Cancel. */
    private fun toolNotification(
        tool: MediaToolRunner.Running,
        open: PendingIntent,
    ): Notification =
        NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(getString(toolLabel(tool.tool)))
            .setContentText(tool.title)
            .setSubText(if (tool.percent >= 0) getString(R.string.tool_percent, tool.percent) else null)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .setProgress(100, tool.percent.coerceIn(0, 100), tool.percent < 0)
            .addAction(0, getString(R.string.action_cancel), serviceIntent(ACTION_CANCEL_TOOL))
            .build()

    private fun serviceIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, DownloadService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun DownloadItem.toBundle(): Bundle =
        Bundle().apply {
            putString(Item.ID, id)
            putString(Item.TITLE, title)
            putString(Item.STATE, state.name)
            putLong(Item.DOWNLOADED, downloaded)
            putLong(Item.TOTAL, total)
            putString(Item.CONTENT_URI, contentUri)
            putString(Item.ERROR, error)
            putString(Item.SOURCE_ID, sourceId)
        }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_PAUSE_ALL = "app.mawja.downloader.action.PAUSE_ALL"
        private const val ACTION_RESUME_ALL = "app.mawja.downloader.action.RESUME_ALL"
        private const val ACTION_CANCEL_TOOL = "app.mawja.downloader.action.CANCEL_TOOL"

        /** The running title of a tool ("Trimming", "Extracting audio", "Compressing to 720p" …). */
        fun toolLabel(tool: MediaTool): Int =
            when (tool) {
                MediaTool.TRIM -> R.string.tool_running_trim
                MediaTool.AUDIO -> R.string.tool_running_audio
                MediaTool.COMPRESS_720 -> R.string.tool_running_720
                MediaTool.COMPRESS_480 -> R.string.tool_running_480
            }

        /** Starts the service from the Downloader's own screen so its downloads get the foreground notification. */
        fun kick(context: android.content.Context) {
            runCatching { context.startService(android.content.Intent(context, DownloadService::class.java)) }
        }
    }
}
