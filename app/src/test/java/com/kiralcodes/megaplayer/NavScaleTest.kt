package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The bar and the top row on a phone that is not the harness: a larger font scale and a real status
 * bar and gesture area. Nothing may overlap, and the capsule has to be wholly on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class NavScaleTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun px(dp: Int) = (dp * 2f).toInt()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val accounts = AccountStore(context)
        val account = Account(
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
        val store = CatalogueStore(context)
        val key = store.accountKey(account.server, account.username)
        for ((name, prefix) in listOf("MOVIES" to "m", "SERIES" to "s", "LIVE" to "c")) {
            store.save(
                key, name,
                listOf(com.kiralcodes.megaplayer.data.Category("1", "All")),
                (1..12).map { i ->
                    CatalogueStore.Item(
                        id = "$prefix$i", name = "Title $i", image = "", extra = null,
                        categoryId = "1", added = 1600000000L,
                        container = if (name == "LIVE") "m3u8" else "mp4",
                        rating = null, year = "2023", genre = "Drama", plot = "Plot."
                    )
                }
            )
        }
    }

    private fun capture(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/nav/$name")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** The first icon and the label of a destination, so their boxes can be compared. */
    private fun iconAndLabel(item: View): Pair<View?, View?> {
        var icon: View? = null
        var label: View? = null
        fun walk(view: View) {
            if (view is ImageView && icon == null) icon = view
            if (view is TextView && view.text?.isNotEmpty() == true) label = view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(item)
        return icon to label
    }

    /** The label of the Live destination, the one the bar actually draws. */
    private fun liveLabel(nav: BottomNavigationView): TextView? {
        var found: TextView? = null
        fun walk(view: View) {
            if (view is TextView && view.text?.toString() == "Live") found = view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(nav.findViewById(R.id.tab_live))
        return found
    }

    private fun relayout(root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
    }

    private fun check(scale: Float) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.rootView)
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        val host = activity.findViewById<View>(R.id.navHost)
        val topRow = activity.findViewById<View>(R.id.heroTopRow)

        val sb = px(24)
        val gesture = px(24)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, sb, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, gesture))
            .setInsets(WindowInsetsCompat.Type.systemGestures(), Insets.of(0, 0, 0, gesture))
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, insets)
        idle()
        relayout(root)

        // A larger font scale makes the label taller; the bar has to grow with it, not squeeze.
        val label = liveLabel(nav)
        assertTrue("the destination has its label", label != null)
        label!!.textSize = 11f * scale
        nav.requestLayout()
        relayout(root)
        // A bright poster behind the bar, so any light thread along its edge shows up in the render.
        val list = activity.findViewById<View>(R.id.contentRecycler)
        list.setBackgroundColor(0xFFD9B36A.toInt())
        capture(root, "196-nav-font-" + scale + ".png")

        val item = nav.findViewById<View>(R.id.tab_live)
        val (icon, _) = iconAndLabel(item)
        val labelTop = label.top + (label.parent as View).top
        val labelBottom = label.bottom + (label.parent as View).top
        val loc = IntArray(2)
        nav.getLocationInWindow(loc)

        println("SCALE " + scale + " barH=" + nav.height + " itemH=" + item.height +
            " label=" + labelTop + ".." + labelBottom + " iconBottom=" + (icon?.bottom ?: 0) +
            " navTopInWindow=" + loc[1] + " navBottomInWindow=" + (loc[1] + nav.height) +
            " topRowPadTop=" + topRow.paddingTop + " hostPadBottom=" + host.paddingBottom)

        assertTrue("at " + scale + " the top row clears the status bar", topRow.paddingTop >= sb)
        assertTrue("at " + scale + " the bar clears the gesture area", host.paddingBottom >= gesture)
        assertTrue("at " + scale + " the capsule is wholly on the screen",
            loc[1] + nav.height <= root.height)
        assertTrue("at " + scale + " the label sits under the icon, not on it",
            labelTop >= (icon?.bottom ?: 0))
        assertTrue("at " + scale + " the label stays inside the capsule",
            labelBottom <= nav.height)
        assertTrue("at " + scale + " the destination is still a real target", item.height >= px(48))

        // The ends have to be semicircles: the radius is half the height at whatever height the
        // text makes, and the two ends are inset by the same amount.
        // The pill wraps the icon and stops short of the label: a real gap, not a touch.
        val itemView = nav.findViewById<View>(R.id.tab_live)
        var pill: View? = null
        fun findPill(v: View) {
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                val c = v.getChildAt(i)
                if (c !is ViewGroup && c !is ImageView && c !is TextView && c.height > 0) pill = c
                findPill(c)
            }
        }
        findPill(itemView)
        val pillBottom = pill?.let { it.bottom + (it.parent as View).top } ?: -1
        println("SCALE " + scale + " pillBottom=" + pillBottom + " labelTop=" + labelTop +
            " pillH=" + (pill?.height ?: -1))
        assertTrue("at " + scale + " the pill stops short of the label",
            pillBottom > 0 && pillBottom + px(4) <= labelTop)

        val layered = nav.background as? android.graphics.drawable.LayerDrawable
        assertTrue("the bar is drawn by a layered shape", layered != null)
        val shape = layered!!.getDrawable(layered.numberOfLayers - 1) as? android.graphics.drawable.GradientDrawable
        assertTrue("the fill is a rounded shape", shape != null)
        println("SCALE " + scale + " radius=" + shape!!.cornerRadius + " halfHeight=" + (nav.height / 2f) +
            " leftInset=" + (nav.left - root.left) + " rightInset=" + (root.right - nav.right))
        assertTrue("at " + scale + " the ends are semicircles",
            Math.abs(shape.cornerRadius - nav.height / 2f) <= 1f)
        assertTrue("at " + scale + " both ends are inset the same",
            Math.abs((nav.left - root.left) - (root.right - nav.right)) <= 1)

        // And the radius follows the height rather than being a number that happens to fit: make the
        // bar taller and the ends stay semicircles.
        val taller = nav.layoutParams
        taller.height = px(96)
        nav.layoutParams = taller
        nav.requestLayout()
        relayout(root)
        val grownLayer = nav.background as android.graphics.drawable.LayerDrawable
        val grown = grownLayer.getDrawable(grownLayer.numberOfLayers - 1)
            as android.graphics.drawable.GradientDrawable
        println("SCALE " + scale + " grownHeight=" + nav.height + " grownRadius=" + grown.cornerRadius)
        assertTrue("at " + scale + " a taller bar still has semicircular ends",
            Math.abs(grown.cornerRadius - nav.height / 2f) <= 1f)
    }

    @Test
    fun theBarAndTheTopRowHoldWhenTheTextGrows() {
        for (scale in listOf(1.0f, 1.3f, 1.5f)) check(scale)
    }
}
