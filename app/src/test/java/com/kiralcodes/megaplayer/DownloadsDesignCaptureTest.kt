package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/** The rebuilt Downloads screen as drawn: moving first, then what is here, shows grouped. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadsDesignCaptureTest {

    private lateinit var context: Context
    private lateinit var store: DownloadStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val url = "http://panel.invalid/"
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        store = DownloadStore(context, id)
        store.all().forEach { store.remove(it.key) }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun capture(name: String, root: View, height: Int = 1700) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, height)
        idle()
        val bitmap = Bitmap.createBitmap(720, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    private fun statusBar(view: View) {
        val density = context.resources.displayMetrics.density
        ViewCompat.dispatchApplyWindowInsets(
            view,
            WindowInsetsCompat.Builder()
                .setInsets(
                    WindowInsetsCompat.Type.systemBars(),
                    Insets.of(0, (24 * density).toInt(), 0, (24 * density).toInt())
                )
                .build()
        )
        idle()
    }

    private fun episode(id: String, subtitle: String, state: DownloadState, bytes: Long = 740_000_000L) =
        Download(
            key = "episode:$id", kind = "episode", id = id, title = "Northern Lights",
            subtitle = subtitle, image = null,
            url = "http://panel.invalid/series/kira/secret/$id.mp4", ext = "mp4",
            seriesId = "77", bytes = bytes, total = bytes, state = state
        )

    private fun film(id: String, title: String, subtitle: String, bytes: Long) = Download(
        key = "movie:$id", kind = "movie", id = id, title = title, subtitle = subtitle,
        image = null, url = "http://panel.invalid/movie/kira/secret/$id.mp4", ext = "mp4",
        bytes = bytes, total = bytes, state = DownloadState.DONE
    )

    @Test
    fun theScreenWithATransferAndAFinishedFilm() {
        store.save(
            film("11", "Quraan for kids - القرأن الكريم للاطفال", "2021 · Religious", 24_000_000L)
        )
        store.save(
            episode("31", "S2 E4 · The Crossing", DownloadState.RUNNING, bytes = 830_000_000L)
                .copy(total = 1_000_000_000L, speedBps = 1_572_864L)
        )
        store.save(
            episode("32", "S2 E5 · White Water", DownloadState.INTERRUPTED).copy(
                error = "the app was closed"
            )
        )
        store.file(store.find("movie:11")!!).parentFile?.mkdirs()
        store.file(store.find("movie:11")!!).writeBytes(ByteArray(512))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = true

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.downloadsRoot)
        statusBar(root)
        capture("downloads-design-mixed", root)
        com.kiralcodes.megaplayer.ui.DownloadService.alive = false
    }

    @Test
    fun theScreenWithAShowPartlyDownloaded() {
        store.save(film("11", "The Long Road", "2021 · Drama", 1_402_000_000L))
        store.save(episode("501", "S1 E1 · First Light", DownloadState.DONE))
        store.save(episode("502", "S1 E2 · The Crossing", DownloadState.DONE))
        store.file(store.find("episode:501")!!).parentFile?.mkdirs()
        store.file(store.find("episode:501")!!).writeBytes(ByteArray(512))
        store.file(store.find("episode:502")!!).writeBytes(ByteArray(512))

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.downloadsRoot)
        statusBar(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1700)
        idle()
        val list = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        // Open the show, so the capture shows a season that is partly on the phone.
        for (i in 0 until list.childCount) {
            val title = list.getChildAt(i).findViewById<TextView>(R.id.title) ?: continue
            if (title.text.toString() == "Northern Lights") {
                list.getChildAt(i).performClick()
                break
            }
        }
        idle()
        capture("downloads-design-show", root, 1700)
    }
}
