package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.ui.InitialArt
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.bindPosterCell
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Some titles arrive from the panel with no picture at all. The cell then draws the title's own
 * initial, never an empty rectangle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class PosterPlaceholderTest {

    private fun item(title: String, image: String?) = PosterItem(
        id = "1",
        title = title,
        image = image,
        subtitle = "2024",
        isSeries = false,
        categoryId = "10"
    )

    @Test
    fun theHeroFallsBackToThePosterWhenThereIsNoWidePicture() {
        val activity = org.robolectric.Robolectric
            .buildActivity(com.kiralcodes.megaplayer.ui.MainActivity::class.java).setup().get()
        val poster = item("Die Hard", "https://example.test/p.jpg")
        val featured = com.kiralcodes.megaplayer.ui.MainActivity.Featured(
            title = "Die Hard",
            meta = "1988",
            image = null,
            isLive = false,
            channel = null,
            poster = poster
        )
        org.junit.Assert.assertEquals("https://example.test/p.jpg", activity.heroArtFor(featured))
    }

    @Test
    fun aTitleWithNoPosterShowsItsOwnInitial() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val themed = androidx.appcompat.view.ContextThemeWrapper(context, R.style.Theme_MegaPlayer)
        val view = LayoutInflater.from(themed).inflate(R.layout.item_poster, null)
        bindPosterCell(view, item("Ray Gunn", null), { false }, {}, {})
        val image = view.findViewById<ImageView>(R.id.poster)
        assertTrue("the cell is not empty", image.drawable is InitialArt)

        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(360, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 360, 600)
        val bitmap = Bitmap.createBitmap(360, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        view.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "poster-placeholder.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
