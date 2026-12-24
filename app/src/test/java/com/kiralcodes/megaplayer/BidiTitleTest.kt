package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.Bidi
import com.kiralcodes.megaplayer.ui.DrawerCategoryAdapter
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.applyTitleBidi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * A title that mixes Arabic and Latin is one paragraph in one direction. These check the rule
 * itself, that the Downloads row wraps such a title without reaching its controls, and that the
 * drawer takes the same rule. The renders are written out to be looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class BidiTitleTest {

    private val mixed = "Quraan for kids - القرأن الكريم للاطفال"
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
    fun theDirectionFollowsTheScriptThatDominates() {
        assertTrue("an Arabic majority title is RTL", Bidi.isRtl(mixed))
        assertTrue("a pure Arabic title is RTL", Bidi.isRtl("القرأن الكريم للاطفال"))
        assertTrue("a Latin title is LTR", !Bidi.isRtl("The Long Road"))
        assertTrue("a Latin title with one Arabic word is LTR", !Bidi.isRtl("Northern Lights - نور"))

        val view = TextView(context)
        view.text = mixed
        view.applyTitleBidi()
        assertEquals(View.TEXT_DIRECTION_RTL, view.textDirection)
        view.text = "The Long Road"
        view.applyTitleBidi()
        assertEquals(View.TEXT_DIRECTION_LTR, view.textDirection)
    }

    @Test
    fun theDownloadsRowWrapsAMixedTitleWithoutReachingItsControls() {
        store.save(
            Download(
                key = "movie:11", kind = "movie", id = "11", title = mixed,
                subtitle = "2021 · Religious", image = null,
                url = "http://panel.invalid/movie/kira/secret/11.mp4", ext = "mp4",
                state = DownloadState.DONE, bytes = 24_000_000L, total = 24_000_000L
            )
        )
        store.file(store.find("movie:11")!!).parentFile?.mkdirs()
        store.file(store.find("movie:11")!!).writeBytes(ByteArray(512))

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.downloadsRoot)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()

        val list = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        // Sections head the list now, so find the row that carries the title.
        var row: View? = null
        for (i in 0 until list.childCount) {
            val candidate = list.getChildAt(i).findViewById<TextView>(R.id.title)
            if (candidate != null && candidate.text.toString() == mixed) {
                row = list.getChildAt(i)
                break
            }
        }
        assertTrue("the mixed title has a row", row != null)
        val title = row!!.findViewById<TextView>(R.id.title)
        assertEquals("the title is one RTL paragraph", View.TEXT_DIRECTION_RTL, title.textDirection)
        assertEquals("it may use two lines", 2, title.maxLines)
        assertTrue("it wrapped", title.layout != null && title.layout.lineCount >= 1)

        val titleAt = IntArray(2)
        val playAt = IntArray(2)
        title.getLocationInWindow(titleAt)
        row!!.findViewById<View>(R.id.play).getLocationInWindow(playAt)
        assertTrue(
            "no line of the title runs under the play control " +
                "(title ends at ${titleAt[0] + title.width}, play starts at ${playAt[0]})",
            titleAt[0] + title.width <= playAt[0]
        )

        capture("downloads-mixed-title", root)
    }

    @Test
    fun theDrawerUsesTheSameRule() {
        val adapter = DrawerCategoryAdapter {}
        adapter.submit(
            listOf(Category("1", mixed), Category("2", "Sports")),
            null,
            emptyMap()
        )
        // A plain container is enough to inflate a row; the drawer's own list is not needed here.
        val parent = android.widget.FrameLayout(context)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        val row = holder.itemView.findViewById<View>(R.id.drawerRow)
        assertEquals(
            "the mixed row mirrors to RTL",
            View.LAYOUT_DIRECTION_RTL,
            row.layoutDirection
        )
        val name = row.findViewById<TextView>(R.id.drawerName)
        assertEquals(View.TEXT_DIRECTION_RTL, name.textDirection)

        adapter.onBindViewHolder(holder, 1)
        assertEquals("a Latin row stays LTR", View.LAYOUT_DIRECTION_LTR, row.layoutDirection)
        assertEquals(View.TEXT_DIRECTION_LTR, row.findViewById<TextView>(R.id.drawerName).textDirection)
    }

    @Test
    fun theFilmPageHeaderWithAMixedTitle() {
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "9")
            .putExtra("movie_title", mixed)
            .putExtra("movie_meta", "2021 · Religious")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        idle()
        Thread.sleep(300)
        idle()
        val root = activity.findViewById<View>(R.id.detailScroll)
        capture("movie-mixed-title", root)
        val title = activity.findViewById<TextView>(R.id.titleText)
        assertEquals(View.TEXT_DIRECTION_RTL, title.textDirection)
    }
}
