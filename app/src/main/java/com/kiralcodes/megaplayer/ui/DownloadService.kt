package com.kiralcodes.megaplayer.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.Downloader
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Downloads, outside the screens: a foreground service, so the transfer keeps going when he leaves
 * the app. It works through the queue one item at a time, says what it is doing in its
 * notification, and when the phone kills it, the item is marked interrupted the next time anything
 * reads the list, with the reason, instead of pretending it is still running.
 */
class DownloadService : Service() {

    private var worker: Thread? = null
    private val cancelled = CopyOnWriteArraySet<String>()
    private var store: DownloadStore? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        alive = true
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_KEY)?.let { key ->
                cancelled.add(key)
                val s = storeFor()
                s.find(key)?.let { d ->
                    if (d.state != DownloadState.DONE) s.remove(key) else Unit
                }
                stopIfIdle()
            }

            else -> {
                val key = intent?.getStringExtra(EXTRA_KEY)
                val s = storeFor()
                // A restart (or a fresh start) picks up whatever was mid-transfer: the part file is
                // already there, so it continues from what it had instead of starting over.
                s.all().filter { it.state == DownloadState.RUNNING }.forEach {
                    s.save(it.copy(state = DownloadState.QUEUED))
                }
                if (key != null) {
                    s.find(key)?.let { d ->
                        if (d.state != DownloadState.DONE) {
                            s.save(d.copy(state = DownloadState.QUEUED, error = null))
                        }
                    }
                }
                startForegroundSafely(summary())
                pump()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        alive = false
        worker?.interrupt()
        worker = null
        super.onDestroy()
    }

    private fun storeFor(): DownloadStore {
        store?.let { return it }
        val id = AccountStore(this).active()?.id ?: ""
        return DownloadStore(this, id).also { store = it }
    }

    private fun pump() {
        if (worker?.isAlive == true) return
        worker = Thread {
            val s = storeFor()
            while (true) {
                val next = s.all().firstOrNull {
                    it.state == DownloadState.QUEUED && !cancelled.contains(it.key)
                } ?: break
                runOne(s, next)
            }
            stopIfIdle()
        }.also { it.name = "download-worker"; it.start() }
    }

    private fun runOne(store: DownloadStore, item: Download) {
        val part = store.partFile(item)
        var last = 0L
        var lastBytes = 0L
        var lastAt = 0L
        try {
            store.save(item.copy(state = DownloadState.RUNNING, error = null, updatedAt = now()))
            notify(progress(item, 0f, 0L))
            val size = Downloader.fetch(item.url, part) { bytes, total ->
                val elapsed = System.currentTimeMillis()
                if (elapsed - last > 700L) {
                    last = elapsed
                    // Read off the bytes that arrived since the last look, so it follows the
                    // transfer instead of averaging over the whole file.
                    val speed = if (lastAt > 0L && elapsed > lastAt) {
                        (bytes - lastBytes) * 1000L / (elapsed - lastAt)
                    } else {
                        0L
                    }
                    lastBytes = bytes
                    lastAt = elapsed
                    val p = if (total > 0) bytes.toFloat() / total else 0f
                    store.save(
                        item.copy(
                            state = DownloadState.RUNNING,
                            bytes = bytes,
                            total = total,
                            speedBps = speed
                        )
                    )
                    notify(progress(item, p, speed))
                }
            }
            val file = store.file(item)
            if (!part.renameTo(file)) {
                // A rename that fails is still a whole file: copy it and drop the part.
                part.copyTo(file, overwrite = true)
                part.delete()
            }
            store.save(
                item.copy(
                    state = DownloadState.DONE,
                    bytes = size,
                    total = size,
                    speedBps = 0L,
                    error = null,
                    updatedAt = now()
                )
            )
            notify(done(item))
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            if (cancelled.contains(item.key)) {
                part.delete()
                store.remove(item.key)
            } else {
                store.save(
                    item.copy(
                        state = DownloadState.INTERRUPTED,
                        speedBps = 0L,
                        error = reason,
                        updatedAt = now()
                    )
                )
                notify(failed(item, reason))
            }
        }
    }

    private fun stopIfIdle() {
        val s = storeFor()
        val busy = s.all().any {
            it.state == DownloadState.QUEUED || it.state == DownloadState.RUNNING
        }
        if (!busy) {
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun now() = System.currentTimeMillis()

    // region notification

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.downloads),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.description = getString(R.string.downloads_channel)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun base(): NotificationCompat.Builder = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_download)
        .setColor(getColor(R.color.accent))
        .setContentIntent(openDownloads())
        .setOnlyAlertOnce(true)
        .setOngoing(true)

    private fun summary(): Notification = base()
        .setContentTitle(getString(R.string.downloads))
        .setContentText(getString(R.string.download_running))
        .setProgress(0, 0, true)
        .build()

    private fun progress(item: Download, fraction: Float, speed: Long): Notification = base()
        .setContentTitle(item.title)
        .setContentText(
            if (speed > 0L) {
                getString(R.string.download_progress_speed, (fraction * 100).toInt(), rate(speed))
            } else {
                getString(R.string.download_progress, (fraction * 100).toInt())
            }
        )
        .setProgress(1000, (fraction * 1000).toInt(), fraction <= 0f)
        .build()

    private fun done(item: Download): Notification = base()
        .setOngoing(false)
        .setContentTitle(item.title)
        .setContentText(getString(R.string.download_done))
        .setProgress(0, 0, false)
        .build()

    private fun failed(item: Download, reason: String): Notification = base()
        .setOngoing(false)
        .setContentTitle(item.title)
        .setContentText(getString(R.string.download_stopped, reason))
        .setProgress(0, 0, false)
        .build()

    private fun rate(bytesPerSecond: Long): String = if (bytesPerSecond >= 1024L * 1024L) {
        String.format(java.util.Locale.US, "%.1f MB/s", bytesPerSecond / (1024.0 * 1024.0))
    } else {
        String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
    }

    private fun openDownloads(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, DownloadsActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun notify(notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun startForegroundSafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_DETACH)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(false)
        }
    }

    // endregion

    companion object {
        /** True while this service is running, so the list can tell a stop from a kill. */
        @Volatile
        var alive: Boolean = false
            internal set

        const val ACTION_START = "com.kiralcodes.megaplayer.download.START"
        const val ACTION_CANCEL = "com.kiralcodes.megaplayer.download.CANCEL"
        const val EXTRA_KEY = "key"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context, key: String) {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_KEY, key)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context, key: String) {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_KEY, key)
            context.startService(intent)
        }
    }
}
