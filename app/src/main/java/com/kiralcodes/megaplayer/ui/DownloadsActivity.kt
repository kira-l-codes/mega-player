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
 * What is on this phone, in the order he needs it: what is moving first, then what is here. A show
 * is one row with its episodes under it, so a half-downloaded season reads as one thing rather than
 * a scatter of files. Each row says its own state and size, and a stopped download says why.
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
        ticker.removeCallbacks(refresh)
        if (DownloadService.alive) ticker.postDelayed(refresh, 1000L)
    }

    override fun onPause() {
        super.onPause()
        ticker.removeCallbacks(refresh)
    }

    private fun show() {
        val list = store.reconcile(DownloadService.alive)
        adapter.submit(rows(list))
        binding.emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        binding.downloadRecycler.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * The order of the screen: everything that is not finished sits at the top, running first, so
     * the only part that can still change is the part he sees without scrolling.
     */
    private fun rows(list: List<Download>): List<Row> {
        val out = ArrayList<Row>()
        val active = list
            .filter {
                it.state == DownloadState.RUNNING ||
                    it.state == DownloadState.QUEUED ||
                    it.state == DownloadState.INTERRUPTED
            }
            .sortedWith(
                compareBy<Download>(
                    {
                        when (it.state) {
                            DownloadState.RUNNING -> 0
                            DownloadState.QUEUED -> 1
                            else -> 2
                        }
                    },
                    { -it.updatedAt }
                )
            )
        if (active.isNotEmpty()) {
            out.add(Row.Section(getString(R.string.downloads_in_progress), active.size.toString()))
            active.forEach { out.add(Row.Entry(it)) }
        }

        val done = list.filter { it.state == DownloadState.DONE }
        if (done.isNotEmpty()) {
            out.add(
                Row.Section(
                    getString(R.string.downloads_downloaded),
                    sizeText(done.sumOf { it.bytes })
                )
            )
            val shows = LinkedHashMap<String, MutableList<Download>>()
            val singles = ArrayList<Download>()
            for (item in done.sortedByDescending { it.updatedAt }) {
                val key = item.seriesId?.takeIf { item.kind == "episode" && it.isNotBlank() }
                if (key != null) shows.getOrPut(key) { ArrayList() }.add(item) else singles.add(item)
            }
            singles.forEach { out.add(Row.Entry(it)) }
            for ((key, episodes) in shows) {
                val open = expanded.contains(key)
                out.add(
                    Row.Entry(
                        item = episodes.first(),
                        groupTitle = episodes.first().title,
                        groupDetail = resources.getQuantityString(
                            R.plurals.download_episode_count,
                            episodes.size,
                            episodes.size,
                            sizeText(episodes.sumOf { it.bytes })
                        ),
                        groupKey = key,
                        expanded = open
                    )
                )
                if (open) {
                    episodes.sortedBy { it.subtitle.orEmpty() }
                        .forEach { out.add(Row.Entry(it, nested = true)) }
                }
            }
        }
        return out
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

    /** The overflow: the one place delete lives, for a film, an episode or a whole show. */
    private fun showMenu(anchor: View, row: Row.Entry) {
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        val seriesId = row.groupKey
        popup.menu.add(
            0,
            1,
            0,
            getString(if (seriesId != null) R.string.download_delete_all else R.string.download_delete)
        )
        popup.setOnMenuItemClickListener {
            if (seriesId != null) askRemoveShow(seriesId) else askRemove(row.item)
            true
        }
        popup.show()
    }

    private fun askRemoveShow(seriesId: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.download_remove_title)
            .setMessage(R.string.download_remove_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.download_delete) { _, _ ->
                store.all()
                    .filter { it.seriesId == seriesId && it.state == DownloadState.DONE }
                    .forEach { store.remove(it.key) }
                show()
            }
            .show()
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

    private fun sizeText(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
            mb >= 10 -> String.format(Locale.US, "%.0f MB", mb)
            mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }

    private fun rate(bytesPerSecond: Long): String =
        if (bytesPerSecond >= 1024L * 1024L) {
            String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024.0 * 1024.0))
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
        }

    private sealed class Row {
        data class Section(val title: String, val detail: String) : Row()

        data class Entry(
            val item: Download,
            val groupTitle: String? = null,
            val groupDetail: String? = null,
            val groupKey: String? = null,
            val expanded: Boolean = false,
            val nested: Boolean = false
        ) : Row()
    }

    private val expanded = HashSet<String>()

    private inner class DownloadAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Row>()

        fun submit(list: List<Row>) {
            rows.clear()
            rows.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is Row.Section) TYPE_SECTION else TYPE_ENTRY

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_SECTION) {
                SectionHolder(inflater.inflate(R.layout.item_download_header, parent, false))
            } else {
                EntryHolder(inflater.inflate(R.layout.item_download, parent, false))
            }
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Section -> (holder as SectionHolder).bind(row)
                is Row.Entry -> (holder as EntryHolder).bind(row)
            }
        }

        inner class SectionHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val title: TextView = view.findViewById(R.id.sectionTitle)
            private val detail: TextView = view.findViewById(R.id.sectionDetail)

            fun bind(row: Row.Section) {
                title.text = row.title
                detail.text = row.detail
            }
        }

        inner class EntryHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val poster: ImageView = view.findViewById(R.id.poster)
            private val title: TextView = view.findViewById(R.id.title)
            private val subtitle: TextView = view.findViewById(R.id.subtitle)
            private val state: TextView = view.findViewById(R.id.state)
            private val progress: ProgressBar = view.findViewById(R.id.progress)
            private val play: View = view.findViewById(R.id.play)
            private val overflow: View = view.findViewById(R.id.overflow)
            private val chevron: ImageView = view.findViewById(R.id.chevron)

            fun bind(row: Row.Entry) {
                val item = row.item
                val group = row.groupKey != null
                itemView.setPaddingRelative(
                    if (row.nested) dp(44) else dp(16),
                    itemView.paddingTop,
                    itemView.paddingEnd,
                    itemView.paddingBottom
                )

                // A row inside an open show is the episode itself: the show's name is above it.
                title.text = when {
                    group -> row.groupTitle
                    row.nested -> item.subtitle ?: item.title
                    else -> item.title
                }
                title.applyTitleBidi()
                subtitle.text = when {
                    group -> row.groupDetail
                    row.nested -> null
                    else -> item.subtitle
                }
                subtitle.visibility =
                    if (subtitle.text.isNullOrBlank()) View.GONE else View.VISIBLE
                subtitle.applyTitleBidi()
                if (item.image.isNullOrBlank()) {
                    poster.setImageDrawable(null)
                } else {
                    poster.load(item.image)
                }

                // A show row carries the total, not a state: what it holds is inside it.
                state.visibility = if (group) View.GONE else View.VISIBLE
                state.text = if (group) "" else line(item)
                state.setTextColor(
                    getColor(
                        if (item.state == DownloadState.INTERRUPTED ||
                            item.state == DownloadState.FAILED
                        ) {
                            R.color.accent
                        } else {
                            R.color.text_dim
                        }
                    )
                )
                val busy = !group && item.state == DownloadState.RUNNING
                progress.visibility = if (busy) View.VISIBLE else View.GONE
                if (busy) progress.progress = (item.progress * 1000).toInt()

                // The same slot holds the row's main action on every row: play here, the chevron
                // on a show. Delete never sits beside it; it lives in the overflow.
                chevron.visibility = if (group) View.VISIBLE else View.GONE
                chevron.rotation = if (row.expanded) 90f else 0f
                play.visibility =
                    if (!group && item.state == DownloadState.DONE) View.VISIBLE else View.GONE

                play.setOnClickListener { play(item) }
                overflow.setOnClickListener { showMenu(it, row) }
                itemView.setOnClickListener {
                    val key = row.groupKey
                    if (key != null) {
                        if (!expanded.remove(key)) expanded.add(key)
                        show()
                    }
                }
                itemView.isClickable = group
            }

            private fun dp(value: Int): Int =
                (value * itemView.resources.displayMetrics.density).toInt()

            private fun line(item: Download): String = when (item.state) {
                DownloadState.DONE -> getString(R.string.download_done_size, sizeText(item.bytes))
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
        }
    }

    companion object {
        private const val TYPE_SECTION = 0
        private const val TYPE_ENTRY = 1

        fun start(context: Context) {
            context.startActivity(Intent(context, DownloadsActivity::class.java))
        }
    }
}
