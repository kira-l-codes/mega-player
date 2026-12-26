package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.request.ImageRequest
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Can the image loader deliver a bitmap at all in this environment? */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class CoilSanityTest {

    @Test
    fun aFilePictureReachesAnImageView() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "sanity.png")
        val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 90, 160))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val view = ImageView(context)
        val latch = CountDownLatch(1)
        val request = ImageRequest.Builder(context).data("file://" + file.absolutePath)
            .target(
                onSuccess = { latch.countDown() },
                onError = { latch.countDown() }
            )
            .build()
        Coil.imageLoader(context).enqueue(request)
        latch.await(10, TimeUnit.SECONDS)
        assertNotNull("the loader delivers a bitmap", view.drawable)
    }
}
