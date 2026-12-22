package com.kiralcodes.megaplayer

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.databinding.ItemCastBinding
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
class CastDirectionTest {

    @Test
    fun castNameSitsOnTheReadingEdgeInArabic() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val binding = ItemCastBinding.inflate(android.view.LayoutInflater.from(context))
        binding.castName.text = "Zendaya"
        val root = binding.root
        root.measure(
            View.MeasureSpec.makeMeasureSpec(104 * 3, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200 * 3, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        // The card carries the reading direction itself, so the name starts at the right edge
        // whatever container it lands in.
        assertEquals(View.LAYOUT_DIRECTION_RTL, root.layoutDirection)
        assertEquals(View.LAYOUT_DIRECTION_RTL, binding.castName.layoutDirection)
    }
}
