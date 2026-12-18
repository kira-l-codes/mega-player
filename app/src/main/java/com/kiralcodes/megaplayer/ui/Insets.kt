package com.kiralcodes.megaplayer.ui

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Android 15 draws every app edge to edge, so each screen has to keep its own content
 * clear of the status bar (and, where it matters, the navigation bar).
 */
fun View.applySystemBarInsets(includeTop: Boolean = true, includeBottom: Boolean = false) {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.setPadding(
            initialLeft + if (includeTop) bars.left else 0,
            initialTop + if (includeTop) bars.top else 0,
            initialRight + if (includeTop) bars.right else 0,
            initialBottom + if (includeBottom) bars.bottom else 0
        )
        insets
    }
    ViewCompat.requestApplyInsets(this)
}
