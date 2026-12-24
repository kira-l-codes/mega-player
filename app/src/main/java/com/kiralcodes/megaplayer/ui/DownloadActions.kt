package com.kiralcodes.megaplayer.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore

/**
 * Starting a download, in one place, so the film page and an episode row behave the same: nothing
 * is queued twice, a finished one is not fetched again, and the screen says what happened.
 */
internal object DownloadActions {

    private const val REQUEST_NOTIFICATIONS = 4201

    fun start(context: Context, store: DownloadStore, download: Download) {
        val existing = store.find(download.key)
        if (existing != null && existing.state == DownloadState.DONE && store.file(existing).exists()) {
            Toast.makeText(context, R.string.download_already, Toast.LENGTH_SHORT).show()
            return
        }
        if (existing != null && (existing.state == DownloadState.RUNNING ||
                existing.state == DownloadState.QUEUED)
        ) {
            Toast.makeText(context, R.string.download_running, Toast.LENGTH_SHORT).show()
            return
        }
        // On Android 13 and later the progress notification needs his yes once; the download runs
        // either way, but the notification is how he sees it working while he is elsewhere.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context as? Activity
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted && activity != null) {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQUEST_NOTIFICATIONS
                )
            }
        }
        store.save(download.copy(state = DownloadState.QUEUED, error = null))
        DownloadService.start(context, download.key)
        Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
    }
}
