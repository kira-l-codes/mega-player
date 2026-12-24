package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.ui.AccountsActivity
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every screen with a header of its own keeps that header below the status bar. The phone draws
 * edge to edge, so a header that never asks for its inset lands under the clock; this walks each
 * one, hands it a 24dp status bar, and checks the header moved down.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeaderInsetsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val url = "http://panel.invalid/"
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun bars(): WindowInsetsCompat = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, dp(24), 0, dp(24)))
        .build()

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private fun assertHeaderClear(name: String, header: View) {
        val before = header.paddingTop
        ViewCompat.dispatchApplyWindowInsets(header, bars())
        idle()
        assertTrue(
            "$name: the header still sits under the status bar (padding ${header.paddingTop})",
            header.paddingTop >= before + dp(24)
        )
    }

    private fun content(activity: android.app.Activity): View =
        activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    @Test
    fun everyHeaderKeepsClearOfTheStatusBar() {
        val downloads = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        assertHeaderClear("Downloads", downloads.findViewById(R.id.downloadsRoot))

        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        idle()
        assertHeaderClear("Settings", content(settings))

        val accounts = Robolectric.buildActivity(AccountsActivity::class.java).setup().get()
        idle()
        assertHeaderClear("Accounts", accounts.findViewById(R.id.accountsRoot))

        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        assertHeaderClear("Drawer", main.findViewById(R.id.drawerPanel))
    }
}
