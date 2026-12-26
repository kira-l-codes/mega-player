package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.FanartKeyStore
import com.kiralcodes.megaplayer.data.OmdbKeyStore
import com.kiralcodes.megaplayer.ui.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * The outside keys are the owner's: two fields, one per source, each saved as it is typed and read
 * back when the screen opens again. Nothing is compiled in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class OutsideDataSettingsTest {

    @Test
    fun bothKeysAreFieldsAndAreKept() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        OmdbKeyStore(context).key = ""
        FanartKeyStore(context).key = ""

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val omdb = activity.findViewById<EditText>(R.id.omdbKeyField)
        val fanart = activity.findViewById<EditText>(R.id.fanartKeyField)
        assertTrue("the fanart key has its own field", fanart != null)

        omdb.setText("1111")
        fanart.setText("abcdef0123456789abcdef0123456789")
        // Typing alone stores nothing: the section has one Save, and it is the only way in.
        assertEquals("", OmdbKeyStore(context).key)
        assertEquals("", FanartKeyStore(context).key)

        activity.findViewById<View>(R.id.saveKeysButton).performClick()
        assertEquals("1111", OmdbKeyStore(context).key)
        assertEquals("abcdef0123456789abcdef0123456789", FanartKeyStore(context).key)
        assertEquals(
            "Saved",
            activity.findViewById<android.widget.TextView>(R.id.keysSavedText).text.toString()
        )
        assertTrue(
            "the confirmation is on the screen",
            activity.findViewById<View>(R.id.keysSavedText).visibility == View.VISIBLE
        )

        val again = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        assertEquals("1111", again.findViewById<EditText>(R.id.omdbKeyField).text.toString())
        assertEquals(
            "abcdef0123456789abcdef0123456789",
            again.findViewById<EditText>(R.id.fanartKeyField).text.toString()
        )

        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(3600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 3600)
        val bitmap = Bitmap.createBitmap(720, 3600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "settings-outside-data.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        // The two key fields sit further down the page: capture the region they are drawn in.
        val label = findText(root, "fanart.tv API key")
        assertTrue("the fanart field is labelled", label != null && label.visibility == View.VISIBLE)
        val where = IntArray(2)
        fanart.getLocationInWindow(where)
        val second = Bitmap.createBitmap(720, 760, Bitmap.Config.ARGB_8888)
        val c2 = Canvas(second)
        c2.drawColor(0xFF0B0D12.toInt())
        c2.translate(0f, -(where[1] - 330).toFloat())
        root.draw(c2)
        FileOutputStream(File(dir, "settings-keys.png")).use {
            second.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** The first visible view whose text is exactly this, anywhere under the root. */
    private fun findText(view: View, text: String): View? {
        if (view is android.widget.TextView && view.text.toString() == text) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findText(view.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }
}
