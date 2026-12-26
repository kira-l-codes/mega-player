package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * The hero band in the two states that actually happen: the panel sends a poster, or it sends
 * nothing usable. Neither may leave the band empty.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroArtTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer

    private fun posterBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(300, 450, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(38, 74, 120))
        canvas.drawRect(40f, 120f, 260f, 330f, android.graphics.Paint().apply {
            color = Color.rgb(255, 176, 32)
        })
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun startServer(posterPath: String?) {
        val png = posterBytes()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (posterPath != null && path.startsWith(posterPath)) {
                    return MockResponse().setBody(Buffer().write(png))
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val poster = posterPath?.let { server.url(it).toString() } ?: ""
                return when (action) {
                    "get_vod_streams" -> MockResponse().setBody(
                        "[{\"num\":1,\"name\":\"Beast Games\",\"stream_id\":1," +
                            "\"stream_icon\":\"$poster\",\"rating\":\"7.0\"," +
                            "\"added\":\"1700000000\",\"category_id\":\"10\"," +
                            "\"container_extension\":\"mp4\",\"year\":\"2024\"}]"
                    )

                    "get_vod_categories" -> MockResponse().setBody(
                        "[{\"category_id\":\"10\",\"category_name\":\"Cinema\"}]"
                    )

                    else -> MockResponse().setBody("[]")
                }
            }
        }
        server.start()
        context = ApplicationProvider.getApplicationContext()
        val url = server.url("/").toString()
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        CatalogueStore(context).clear()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun capture(name: String, root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(560, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 560)
        idle()
        val bitmap = Bitmap.createBitmap(720, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    private fun home(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(
            R.id.bottomNav
        ).selectedItemId = R.id.tab_movies
        idle()
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            idle()
            if (activity.findViewById<View>(R.id.heroArt)?.visibility == View.VISIBLE ||
                activity.findViewById<View>(R.id.heroArtNext)?.visibility == View.VISIBLE
            ) {
                break
            }
            Thread.sleep(20)
        }
        return activity
    }

    @Test
    fun aHeroWithNoArtworkStillHasABand() {
        startServer(null)
        val activity = home()
        val band = activity.findViewById<View>(R.id.heroFallback)
        assertTrue("the band has a designed backdrop", band != null && band.visibility == View.VISIBLE)
        capture("hero-no-art", activity.findViewById(R.id.hero))
    }

    /**
     * A panel poster is portrait. Stretched across the hero it looked like a mistake, so the band
     * holds the screen while the outside source is asked for a wide picture; with that source off,
     * which is how the test runs, the band is what the screen shows.
     */
    @Test
    fun aHeroWithOnlyAPosterUsesIt() {
        startServer("/images/poster.png")
        val activity = home()
        val art = activity.findViewById<View>(R.id.heroArt)
        val artNext = activity.findViewById<View>(R.id.heroArtNext)
        assertTrue(
            "the poster is drawn as the backdrop",
            (art != null && art.visibility == View.VISIBLE) ||
                (artNext != null && artNext.visibility == View.VISIBLE)
        )
        capture("hero-poster", activity.findViewById(R.id.hero))
    }
}
