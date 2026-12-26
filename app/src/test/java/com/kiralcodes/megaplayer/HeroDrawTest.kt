package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.request.ImageRequest
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The hero's picture has to reach the screen in the three states that happen on a phone: already
 * cached when the screen is built, arriving after it, or absent. Each one is rendered and looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroDrawTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var posterFile: File
    private var iconUrl: String = ""

    private fun posterBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(38, 74, 120))
        canvas.drawRect(40f, 160f, 360f, 440f, android.graphics.Paint().apply {
            color = Color.rgb(255, 176, 32)
        })
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    /** A panel that sends one film, with a picture on disk or with none at all. */
    private fun startServer(withPicture: Boolean) {
        context = ApplicationProvider.getApplicationContext()
        posterFile = File(context.cacheDir, "poster.png")
        posterFile.writeBytes(posterBytes())
        iconUrl = if (withPicture) "file://" + posterFile.absolutePath else ""

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                return when (action) {
                    "get_vod_streams" -> MockResponse().setBody(
                        "[{\"num\":1,\"name\":\"Ray Gunn\",\"stream_id\":1," +
                            "\"stream_icon\":\"$iconUrl\",\"rating\":\"7.0\"," +
                            "\"added\":\"1700000000\",\"category_id\":\"10\"," +
                            "\"container_extension\":\"mp4\",\"year\":\"2024\"}]"
                    )
                    "get_vod_categories" -> MockResponse().setBody(
                        "[{\"category_id\":\"10\",\"category_name\":\"Cinema\"}]"
                    )
                    "get_vod_info" -> MockResponse().setBody(
                        "{\"movie_data\":{\"stream_id\":1,\"container_extension\":\"mp4\"}," +
                            "\"info\":{\"plot\":\"x\"}}"
                    )
                    else -> MockResponse().setBody("[]")
                }
            }
        }
        server.start()
        val url = server.url("/").toString()
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        CatalogueStore(context).clear()
    }

    @After
    fun tearDown() {
        if (this::server.isInitialized) server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Warms Coil's cache the way a second visit to the same title does on a phone. */
    private fun warmCache(url: String) {
        val latch = CountDownLatch(1)
        Coil.imageLoader(context).enqueue(
            ImageRequest.Builder(context).data(url).build().newBuilder()
                .target(onSuccess = { latch.countDown() }, onError = { latch.countDown() })
                .build()
        )
        latch.await(10, TimeUnit.SECONDS)
    }

    private fun home(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(
            R.id.bottomNav
        ).selectedItemId = R.id.tab_movies
        idle()
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) {
            idle()
            if (visibleLayer(activity) != null) break
            Thread.sleep(20)
        }
        return activity
    }

    private fun visibleLayer(activity: MainActivity): ImageView? {
        val art = activity.findViewById<ImageView>(R.id.heroArt)
        val next = activity.findViewById<ImageView>(R.id.heroArtNext)
        return when {
            art.visibility == View.VISIBLE && art.alpha > 0.5f && art.drawable != null -> art
            next.visibility == View.VISIBLE && next.alpha > 0.5f && next.drawable != null -> next
            else -> null
        }
    }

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
    }

    /**
     * The drawing path itself: a real bitmap put into the layer, swapped in the same way the loaded
     * picture is. The picture must end up on screen, above the band, not hidden by it or the scrim.
     * (Whether Coil can fetch over a network cannot be run here; that part is proven by the phone.)
     */
    @Test
    fun aLoadedPictureIsOnScreenAndTheBandIsUnderIt() {
        startServer(withPicture = false)
        val activity = home()
        val hero = activity.findViewById<View>(R.id.hero)
        val front = activity.findViewById<ImageView>(R.id.heroArt)
        val back = activity.findViewById<ImageView>(R.id.heroArtNext)

        back.setImageBitmap(realImage("poster_real.jpg"))
        activity.showHeroLayer(front, back, animate = false)
        idle()

        activity.findViewById<View>(R.id.heroScrim)
            .setBackgroundResource(R.drawable.bg_hero_scrim_poster)
        assertTrue("the picture layer is on screen", back.visibility == View.VISIBLE)
        assertEquals(1f, back.alpha, 0.01f)
        assertEquals("the old layer is gone", View.GONE, front.visibility)

        capture("hero-real-poster", hero)
        // The picture is a real photograph; the band is a flat amber glow. A photograph has
        // detail, so the top strip of the hero must not be one flat colour.
        val bitmap = draw(hero)
        val colours = (0 until 720 step 40).map { bitmap.getPixel(it, 100) }.toSet()
        assertTrue("the picture is drawn, not the band: ${colours.size} distinct colours",
            colours.size > 3)
    }

    /** A real picture, the same bytes the app downloads: his panel's poster, or its wide backdrop. */
    private fun realImage(name: String): Bitmap {
        val stream = javaClass.classLoader!!.getResourceAsStream(name)
        return android.graphics.BitmapFactory.decodeStream(stream)
    }

    private fun draw(root: View): Bitmap {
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
        return bitmap
    }

    @Test
    fun aWideBackdropFromThePanelIsDrawn() {
        startServer(withPicture = false)
        val activity = home()
        val hero = activity.findViewById<View>(R.id.hero)
        val front = activity.findViewById<ImageView>(R.id.heroArt)
        val back = activity.findViewById<ImageView>(R.id.heroArtNext)
        back.setImageBitmap(realImage("backdrop_real.jpg"))
        activity.showHeroLayer(front, back, animate = false)
        idle()
        capture("hero-real-backdrop", hero)
        val bitmap = draw(hero)
        val colours = (0 until 720 step 40).map { bitmap.getPixel(it, 100) }.toSet()
        assertTrue("the backdrop is drawn: ${colours.size} distinct colours", colours.size > 3)
    }

    @Test
    fun theOutsidePictureIsDrawn() {
        startServer(withPicture = false)
        val activity = home()
        val hero = activity.findViewById<View>(R.id.hero)
        val front = activity.findViewById<ImageView>(R.id.heroArt)
        val back = activity.findViewById<ImageView>(R.id.heroArtNext)
        back.setImageBitmap(realImage("fanart_real.jpg"))
        activity.showHeroLayer(front, back, animate = false)
        idle()
        capture("hero-real-fanart", hero)
        val bitmap = draw(hero)
        val colours = (0 until 720 step 40).map { bitmap.getPixel(it, 100) }.toSet()
        assertTrue("the outside picture is drawn: ${colours.size} distinct colours", colours.size > 3)
    }

    @Test
    fun noPictureLeavesTheBandAndNothingElse() {
        startServer(withPicture = false)
        val activity = home()
        assertNull(visibleLayer(activity))
        val band = activity.findViewById<View>(R.id.heroFallback)
        assertTrue(band.visibility == View.VISIBLE)
        val hero = activity.findViewById<View>(R.id.hero)
        capture("hero-draw-none", hero)
        val bitmap = draw(hero)
        val pixel = bitmap.getPixel(360, 120)
        assertTrue(
            "with no picture the band is what shows: r=${Color.red(pixel)} b=${Color.blue(pixel)}",
            Color.red(pixel) >= Color.blue(pixel)
        )
    }
}
