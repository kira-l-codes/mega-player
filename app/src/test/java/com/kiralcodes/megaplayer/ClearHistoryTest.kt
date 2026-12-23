package com.kiralcodes.megaplayer

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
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

/**
 * Clearing the watch history from Settings: it asks first, it empties what feeds Recently watched
 * and Continue watching, it leaves favourites alone, and it stays empty after a restart and after
 * the catalogue is read again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ClearHistoryTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private lateinit var account: Account

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val accounts = AccountStore(context)
        account = Account(
            id = AccountStore.idFor("http://panel.invalid/", "kira"),
            server = "http://panel.invalid/",
            username = "kira",
            password = "secret",
            label = "kira",
            expiresAt = null,
            addedAt = System.currentTimeMillis()
        )
        accounts.save(account)
        accounts.setActive(account.id)
        val catalogue = CatalogueStore(context)
        val key = catalogue.accountKey(account.server, account.username)
        catalogue.save(
            key, "LIVE",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Channels")),
            (1..12).map { i ->
                CatalogueStore.Item(
                    id = "c$i", name = "Channel $i", image = "", extra = null, categoryId = "1",
                    added = 1600000000L, container = "m3u8", rating = null, year = null,
                    genre = null, plot = null
                )
            }
        )
        val user = UserDataStore(context, account.id)
        for (i in 1..3) {
            user.touch(
                Recent(
                    key = "live:c$i", type = "live", id = "c$i", title = "Channel $i",
                    subtitle = null, image = null, ext = "m3u8", positionMs = 120_000L,
                    durationMs = 3_600_000L, updatedAt = 1_700_000_000_000L + i
                )
            )
        }
        user.toggleFavourite("live:c1")
    }

    private fun settings(): SettingsActivity =
        Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

    @Test
    fun clearingTheHistoryEmptiesTheRowAndLeavesTheRest() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val user = UserDataStore(context, account.id)

        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        repeat(20) { idle(); Thread.sleep(10) }
        val before = items(home)
        val watchedHeader = before.filterIsInstance<HomeItem.Header>()
            .any { it.title == home.getString(R.string.pin_watched) }
        println("CLEAR before header=" + watchedHeader + " recents=" + user.recents().size)
        assertTrue("the watched row is on Home", watchedHeader)
        assertTrue("and it has cards", before.any { it is HomeItem.Resumes })

        val settings = settings()
        idle()
        // The section on its own, laid out at phone width, so it can be looked at directly.
        val card = settings.findViewById<android.view.View>(R.id.clearHistoryRow).parent as android.view.View
        capture(card, "197-settings-history.png")
        assertEquals("3 titles",
            settings.getString(R.string.settings_history_count, 3),
            settings.findViewById<android.widget.TextView>(R.id.historyValue).text.toString())

        settings.findViewById<android.view.View>(R.id.clearHistoryRow).performClick()
        idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("it asks before it clears", dialog != null && dialog.isShowing)
        println("CLEAR dialog=" + dialog?.javaClass?.simpleName)
        val positive = (dialog as? androidx.appcompat.app.AlertDialog)
            ?.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
        assertTrue("and it offers a way to go ahead", positive != null)
        positive!!.performClick()
        idle()

        assertEquals("the history is empty", 0, user.recents().size)
        assertTrue("favourites are untouched", user.isFavourite("live:c1"))
        assertEquals("and the row says so",
            settings.getString(R.string.settings_history_empty),
            settings.findViewById<android.widget.TextView>(R.id.historyValue).text.toString())

        val again = settings()
        idle()
        assertEquals("0 recents after reopening", 0, UserDataStore(context, account.id).recents().size)
        assertEquals("the screen still says empty",
            again.getString(R.string.settings_history_empty),
            again.findViewById<android.widget.TextView>(R.id.historyValue).text.toString())

        val homeAgain = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        repeat(20) { idle(); Thread.sleep(10) }
        homeAgain.findViewById<android.view.View>(R.id.refreshButton)?.performClick()
        repeat(20) { idle(); Thread.sleep(10) }
        val after = items(homeAgain)
        println("CLEAR after header=" + after.filterIsInstance<HomeItem.Header>()
            .any { it.title == homeAgain.getString(R.string.pin_watched) } +
            " recents=" + UserDataStore(context, account.id).recents().size)
        assertFalse("the watched row is gone",
            after.filterIsInstance<HomeItem.Header>()
                .any { it.title == homeAgain.getString(R.string.pin_watched) })
        assertTrue("the catalogue rows are still there", after.any { it is HomeItem.Resumes })
        assertEquals("the store stays empty", 0, UserDataStore(context, account.id).recents().size)
    }

    private fun capture(root: android.view.View, name: String) {
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/nav/" + name)).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun items(activity: MainActivity): List<HomeItem> {
        val adapter = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.contentRecycler)
            .adapter as HomeAdapter
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }
}
