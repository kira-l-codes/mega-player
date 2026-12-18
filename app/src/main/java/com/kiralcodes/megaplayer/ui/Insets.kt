package com.kiralcodes.megaplayer.ui

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Android 15 draws every app edge to edge, and phones with a notch report that cutout
 * separately from the status bar. Each screen keeps its content clear of both.
 */
fun View.applySystemBarInsets(includeTop: Boolean = true, includeBottom: Boolean = false) {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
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
