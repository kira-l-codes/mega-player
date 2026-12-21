package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.materialswitch.MaterialSwitch
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.ui.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Playback section: it shows what is stored, and every change is written back. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class PlaybackSettingsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val accounts = AccountStore(context)
        accounts.save(
            Account("acc-1", "http://panel.example:8080", "kira", "secret", "kira", null, 0L)
        )
        accounts.setActive("acc-1")
        PlayerSettings(context).engine = PlayerSettings.ENGINE_AUTO
    }

    @Test
    fun theSectionShowsWhatIsStoredAndWritesChangesBack() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        val engine = activity.findViewById<TextView>(R.id.engineValue)
        assertEquals("Automatic", engine.text.toString())

        val autoPlay = activity.findViewById<MaterialSwitch>(R.id.switchAutoPlayNext)
        assertTrue("auto-play next defaults to on", autoPlay.isChecked)
        autoPlay.isChecked = false
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(PlayerSettings(context).autoPlayNext)

        val passthrough = activity.findViewById<MaterialSwitch>(R.id.switchPassthrough)
        assertFalse("passthrough defaults to off", passthrough.isChecked)
        passthrough.isChecked = true
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(PlayerSettings(context).audioPassthrough)

        // The stored default is 15 s, and the row steps on to 30 s from there.
        val seek = activity.findViewById<TextView>(R.id.seekValue)
        assertEquals("15 s", seek.text.toString())
        activity.findViewById<android.view.View>(R.id.seekRow).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(30, PlayerSettings(context).seekSeconds)
        assertEquals("30 s", seek.text.toString())
    }
}
