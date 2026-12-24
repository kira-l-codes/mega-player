package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.MainActivity
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/** The Downloads screen as drawn, with one finished, one on its way and one the phone stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadsCaptureTest {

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

    private fun capture(name: String, root: View, height: Int = 1600) {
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

    @Test
    fun theDownloadsScreenAsDrawn() {
        val done = Download(
            key = "movie:11", kind = "movie", id = "11", title = "The Long Road",
            subtitle = "2021 · Drama", image = null,
            url = "http://panel.invalid/movie/kira/secret/11.mp4", ext = "mp4",
            state = DownloadState.DONE, bytes = 1_402_000_000L, total = 1_402_000_000L
        )
        val running = Download(
            key = "episode:31", kind = "episode", id = "31", title = "Northern Lights",
            subtitle = "S2 E4 · The Crossing", image = null,
            url = "http://panel.invalid/series/kira/secret/31.mp4", ext = "mp4",
            state = DownloadState.RUNNING, bytes = 320_000_000L, total = 900_000_000L
        )
        val stopped = Download(
            key = "episode:32", kind = "episode", id = "32", title = "Northern Lights",
            subtitle = "S2 E5 · White Water", image = null,
            url = "http://panel.invalid/series/kira/secret/32.mp4", ext = "mp4",
            state = DownloadState.INTERRUPTED, error = "the app was closed"
        )
        store.save(done)
        store.save(running)
        store.save(stopped)
        store.file(done).parentFile?.mkdirs()
        store.file(done).writeBytes(ByteArray(2048))

        // A service is running in this scene, so the row on its way keeps its bar.
        com.kiralcodes.megaplayer.ui.DownloadService.alive = true
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        capture("downloads", activity.findViewById(android.R.id.content))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = false
    }

    @Test
    fun theDrawerEntryAsDrawn() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.rootView)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        activity.findViewById<View>(R.id.menuButton)?.performClick()
        idle()
        Thread.sleep(300)
        idle()
        // The drawer itself, drawn on its own: the panel is a child view that slides in.
        val panel = activity.findViewById<View>(R.id.drawerPanel)
        capture("downloads-drawer", panel, 1400)
    }
}
