package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.EpgProgramme
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityChannelInfoBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One live channel: its logo, what is on now with how far through it is, and the rest of the
 * day's schedule. The EPG is asked for when the screen opens, never for the whole list at once.
 */
class ChannelInfoActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChannelInfoBinding
    private lateinit var api: XtreamApi

    private var channelId = ""
    private var channelName = ""
    private var channelIcon: String? = null
    private var channelCategory: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        binding = ActivityChannelInfoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.channelRoot.applySystemBarInsets(includeTop = true, includeBottom = true)

        channelId = intent.getStringExtra(EXTRA_ID).orEmpty()
        channelName = intent.getStringExtra(EXTRA_NAME).orEmpty()
        channelIcon = intent.getStringExtra(EXTRA_ICON)
        channelCategory = intent.getStringExtra(EXTRA_CATEGORY)

        val account = AccountStore(this).active()
        if (account == null) {
            finish()
            return
        }
        api = XtreamApi(account.server, account.username, account.password)

        binding.backButton.setOnClickListener { finish() }
        binding.channelTitle.text = channelName
        binding.channelCategory.text = channelCategory.orEmpty()
        binding.channelCategory.visibility =
            if (channelCategory.isNullOrBlank()) View.GONE else View.VISIBLE
        if (channelIcon.isNullOrBlank()) {
            binding.channelLogo.setImageResource(R.drawable.ic_channel)
            binding.channelBackdrop.setImageResource(R.drawable.bg_hero_slate)
        } else {
            binding.channelLogo.load(channelIcon) {
                crossfade(true)
                placeholder(R.drawable.ic_channel)
                error(R.drawable.ic_channel)
            }
            // The provider gives us a small square logo and no programme artwork, so the backdrop
            // is that same logo asked for at a tiny size and scaled up: soft, and never invented.
            binding.channelBackdrop.load(channelIcon) {
                size(48)
                crossfade(true)
            }
        }
        binding.playButton.setOnClickListener {
            PlayerActivity.start(
                this,
                PlaybackMedia(
                    type = "live",
                    id = channelId,
                    ext = "m3u8",
                    title = channelName,
                    subtitle = null,
                    image = channelIcon,
                    url = api.liveUrl(channelId)
                )
            )
        }

        loadSchedule()
    }

    private fun loadSchedule() {
        lifecycleScope.launch {
            val today = withContext(Dispatchers.IO) {
                runCatching { api.daySchedule(channelId) }.getOrDefault(emptyList())
            }
            val now = withContext(Dispatchers.IO) {
                runCatching { api.shortEpg(channelId, 4) }.getOrDefault(emptyList())
            }
            binding.progress.visibility = View.GONE
            showNow(now.ifEmpty { today })
            showSchedule(today.ifEmpty { now })
        }
    }

    private fun showNow(programmes: List<EpgProgramme>) {
        val at = System.currentTimeMillis() / 1000L
        val current = programmes.firstOrNull { it.nowPlaying }
            ?: programmes.firstOrNull { at in it.start until it.end }
        if (current == null) {
            binding.nowTitle.text = getString(R.string.channel_info_no_schedule)
            binding.nowTime.visibility = View.GONE
            binding.nowProgress.visibility = View.GONE
            return
        }
        binding.nowTitle.text = current.title
        binding.nowTime.visibility = View.VISIBLE
        binding.nowTime.text = timeRange(current)
        val span = (current.end - current.start).coerceAtLeast(1L)
        val done = (at - current.start).coerceIn(0L, span)
        binding.nowProgress.visibility = View.VISIBLE
        binding.nowProgress.progress = ((done * 1000) / span).toInt()
    }

    private fun showSchedule(programmes: List<EpgProgramme>) {
        binding.scheduleList.removeAllViews()
        if (programmes.isEmpty()) {
            binding.emptyText.visibility = View.VISIBLE
            binding.scheduleTitle.visibility = View.GONE
            return
        }
        binding.emptyText.visibility = View.GONE
        binding.scheduleTitle.visibility = View.VISIBLE
        val at = System.currentTimeMillis() / 1000L
        val inflater = LayoutInflater.from(this)
        programmes.forEach { programme ->
            val row = inflater.inflate(R.layout.item_epg_programme, binding.scheduleList, false)
            row.findViewById<TextView>(R.id.programmeTime).text = clock(programme.start)
            row.findViewById<TextView>(R.id.programmeTitle).text = programme.title
            val isNow = at in programme.start until programme.end
            row.findViewById<View>(R.id.programmeNow).visibility =
                if (isNow) View.VISIBLE else View.GONE
            if (isNow) {
                row.findViewById<TextView>(R.id.programmeTitle)
                    .setTextColor(getColor(R.color.accent))
            }
            binding.scheduleList.addView(row)
        }
    }

    private fun clock(seconds: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(seconds * 1000L))

    private fun timeRange(programme: EpgProgramme): String =
        clock(programme.start) + " - " + clock(programme.end)

    companion object {
        private const val EXTRA_ID = "channel_id"
        private const val EXTRA_NAME = "channel_name"
        private const val EXTRA_ICON = "channel_icon"
        private const val EXTRA_CATEGORY = "channel_category"

        fun start(
            context: Context,
            channelId: String,
            name: String,
            icon: String?,
            category: String?
        ) {
            context.startActivity(
                Intent(context, ChannelInfoActivity::class.java)
                    .putExtra(EXTRA_ID, channelId)
                    .putExtra(EXTRA_NAME, name)
                    .putExtra(EXTRA_ICON, icon)
                    .putExtra(EXTRA_CATEGORY, category)
            )
        }
    }
}
