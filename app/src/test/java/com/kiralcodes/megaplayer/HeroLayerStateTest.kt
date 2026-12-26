package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.ui.swapHeroLayers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The layer meant to be showing a picture must end visible and fully opaque, whatever the animation
 * does. A fade that never runs used to leave a loaded picture on screen at alpha 0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroLayerStateTest {

    private fun layers(): Triple<FrameLayout, ImageView, ImageView> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = FrameLayout(context)
        val bitmap = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 90, 160))
        val art = ImageView(context).apply { setImageBitmap(bitmap) }
        val next = ImageView(context).apply { setImageBitmap(bitmap) }
        container.addView(art)
        container.addView(next)
        return Triple(container, art, next)
    }

    @Test
    fun theNewLayerIsVisibleAndOpaqueEvenWhenTheFadeIsCancelled() {
        val (container, art, next) = layers()
        art.visibility = View.VISIBLE
        art.alpha = 1f
        swapHeroLayers(container, art, next, animate = true, fadeMs = 300)
        next.animate().cancel()
        assertEquals(View.VISIBLE, next.visibility)
        assertEquals(1f, next.alpha, 0.001f)
    }

    @Test
    fun aSecondPassCannotLeaveBothLayersHidden() {
        val (container, art, next) = layers()
        swapHeroLayers(container, art, next, animate = true, fadeMs = 300)
        swapHeroLayers(container, next, art, animate = true, fadeMs = 300)
        // The newest picture is on screen and fully opaque; the older one is either fading out or
        // already gone. What must never happen is the newest one being left transparent.
        assertEquals(View.VISIBLE, art.visibility)
        assertEquals(1f, art.alpha, 0.001f)
    }

    @Test
    fun withNoAnimationTheNewLayerIsSimplyShown() {
        val (container, art, next) = layers()
        art.visibility = View.VISIBLE
        swapHeroLayers(container, art, next, animate = false, fadeMs = 300)
        assertEquals(View.VISIBLE, next.visibility)
        assertEquals(1f, next.alpha, 0.001f)
        assertEquals(View.GONE, art.visibility)
    }
}
