package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The layer meant to be showing a picture must end up visible and fully opaque, whatever the
 * animation does. A fade that never runs used to leave a loaded picture on screen at alpha 0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroLayerStateTest {

    private fun activity(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java).setup().get()

    private fun picture(): Bitmap {
        val bitmap = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 90, 160))
        return bitmap
    }

    @Test
    fun theNewLayerIsVisibleAndOpaqueWhenTheFadeIsCancelled() {
        val activity = activity()
        val art = activity.findViewById<ImageView>(R.id.heroArt)
        val next = activity.findViewById<ImageView>(R.id.heroArtNext)
        art.setImageBitmap(picture())
        next.setImageBitmap(picture())

        art.visibility = View.VISIBLE
        art.alpha = 1f
        activity.showHeroLayer(art, next, animate = true)
        next.animate().cancel()

        assertEquals(View.VISIBLE, next.visibility)
        assertEquals(1f, next.alpha, 0.001f)
    }

    @Test
    fun aSecondPassCannotLeaveBothLayersHidden() {
        val activity = activity()
        val art = activity.findViewById<ImageView>(R.id.heroArt)
        val next = activity.findViewById<ImageView>(R.id.heroArtNext)
        art.setImageBitmap(picture())
        next.setImageBitmap(picture())

        activity.showHeroLayer(art, next, animate = true)
        activity.showHeroLayer(next, art, animate = true)

        val showing = listOf(art, next).count { it.visibility == View.VISIBLE && it.alpha > 0.5f }
        assertEquals("exactly one layer shows the picture", 1, showing)
    }
}
