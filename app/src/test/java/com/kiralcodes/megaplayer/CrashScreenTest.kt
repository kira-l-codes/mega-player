package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.crash.CrashReport
import com.kiralcodes.megaplayer.crash.CrashStore
import com.kiralcodes.megaplayer.ui.CrashActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The screen a crash leaves behind: the report, and the two ways to send it by hand. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class CrashScreenTest {

    @Test
    fun theCrashScreenShowsTheReportAndHowToSendIt() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val error = IllegalStateException("boom")
        CrashStore(context).save(CrashReport.now(context, error).toText())
        val activity = Robolectric.buildActivity(CrashActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val report = activity.findViewById<android.widget.TextView>(R.id.reportText).text.toString()
        assertTrue("the report names the error", report.contains("IllegalStateException"))
        assertTrue("and where it happened", report.contains("com.kiralcodes"))
        assertTrue("with the app version", report.contains("0.14"))
        val root = activity.findViewById<View>(R.id.crashRoot)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player015/172-crash-screen.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
