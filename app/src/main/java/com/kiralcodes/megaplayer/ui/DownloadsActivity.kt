package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.databinding.ActivityDownloadsBinding
import java.util.Locale

/**
 * What is downloaded on this phone: each film or episode with where it stands, a way to play it
 * with no network, and a way to take it off the phone again. A download the phone stopped says so
 * here instead of disappearing.
 */
class DownloadsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadsBinding
    private lateinit var store: DownloadStore
    private val adapter = DownloadAdapter()
    private val ticker = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            show()
            if (DownloadService.alive) ticker.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // The same inset source every header uses: without it the title sat in the status bar.
        binding.downloadsRoot.applySystemBarInsets(includeTop = true, includeBottom = true)
        val accountId = AccountStore(this).active()?.id.orEmpty()
        store = DownloadStore(this, accountId)
        binding.downloadRecycler.layoutManager = LinearLayoutManager(this)
        binding.downloadRecycler.adapter = adapter
        binding.backButton.setOnClickListener { finish() }
        show()
    }

    override fun onResume() {
        super.onResume()
        show()
        if (DownloadService.alive) ticker.postDelayed(refresh, 1000L)
    }

    override fun onPause() {
        super.onPause()
        ticker.removeCallbacks(refresh)
    }

    private fun show() {
        val list = store.reconcile(DownloadService.alive)
        adapter.submit(list)
        binding.emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        binding.downloadRecycler.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun play(item: Download) {
        val file = store.file(item)
        if (!file.exists()) {
            // The row said it was there and it is not: say so rather than opening a broken player.
            store.remove(item.key)
            show()
            return
        }
        PlayerActivity.start(
            this,
            PlaybackMedia(
                type = item.kind,
                id = item.id,
                ext = item.ext,
                title = item.title,
                subtitle = item.subtitle,
                image = item.image,
                url = "file://" + file.absolutePath
            )
        )
    }

    private fun askRemove(item: Download) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.download_remove_title)
            .setMessage(R.string.download_remove_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.download_delete) { _, _ ->
                if (item.state == DownloadState.RUNNING || item.state == DownloadState.QUEUED) {
                    DownloadService.cancel(this, item.key)
                }
                store.remove(item.key)
                show()
            }
            .show()
    }

    private inner class DownloadAdapter : RecyclerView.Adapter<DownloadAdapter.Holder>() {

        private val items = ArrayList<Download>()

        fun submit(list: List<Download>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_download, parent, false)
        )

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            private val poster: ImageView = view.findViewById(R.id.poster)
            private val title: TextView = view.findViewById(R.id.title)
            private val subtitle: TextView = view.findViewById(R.id.subtitle)
            private val state: TextView = view.findViewById(R.id.state)
            private val progress: ProgressBar = view.findViewById(R.id.progress)
            private val play: View = view.findViewById(R.id.play)
            private val remove: View = view.findViewById(R.id.remove)

            fun bind(item: Download) {
                title.text = item.title
                subtitle.text = item.subtitle
                subtitle.visibility = if (item.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
                if (item.image.isNullOrBlank()) poster.setImageDrawable(null) else poster.load(item.image)
                state.text = line(item)
                state.setTextColor(
                    getColor(if (item.state == DownloadState.INTERRUPTED ||
                        item.state == DownloadState.FAILED
                    ) R.color.accent else R.color.text_dim)
                )
                val busy = item.state == DownloadState.RUNNING
                progress.visibility = if (busy) View.VISIBLE else View.GONE
                if (busy) progress.progress = (item.progress * 1000).toInt()
                play.visibility = if (item.state == DownloadState.DONE) View.VISIBLE else View.GONE
                play.setOnClickListener { play(item) }
                remove.setOnClickListener { askRemove(item) }
            }

            private fun line(item: Download): String = when (item.state) {
                DownloadState.DONE -> getString(
                    R.string.download_done_size,
                    sizeText(item.bytes)
                )

                DownloadState.RUNNING -> if (item.speedBps > 0L) {
                    getString(
                        R.string.download_progress_speed,
                        (item.progress * 100).toInt(),
                        rate(item.speedBps)
                    )
                } else {
                    getString(R.string.download_progress, (item.progress * 100).toInt())
                }

                DownloadState.QUEUED -> getString(R.string.download_queued)
                DownloadState.INTERRUPTED -> getString(
                    R.string.download_interrupted,
                    item.error ?: getString(R.string.download_closed)
                )

                DownloadState.FAILED -> getString(R.string.download_failed)
            }

            private fun rate(bytesPerSecond: Long): String =
                if (bytesPerSecond >= 1024L * 1024L) {
                    String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024.0 * 1024.0))
                } else {
                    String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
                }

            private fun sizeText(bytes: Long): String {
                if (bytes <= 0L) return ""
                val mb = bytes / (1024.0 * 1024.0)
                return when {
                    mb >= 1024 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
                    // A small file is not "0 MB": a decimal, or kilobytes below one.
                    mb >= 10 -> String.format(Locale.US, "%.0f MB", mb)
                    mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
                    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
                }
            }
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, DownloadsActivity::class.java))
        }
    }
}
