package com.kiralcodes.megaplayer.ui

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * The player hides the bars, so its overlay keeps clear of what is still there: the cutout and the
 * gesture area. Every side, because the phone can be held either way round in landscape.
 */
fun View.applySafeInsets() {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val safe = insets.getInsets(
            WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.systemGestures() or
                WindowInsetsCompat.Type.systemBars()
        )
        view.setPadding(
            initialLeft + safe.left,
            initialTop + safe.top,
            initialRight + safe.right,
            initialBottom + safe.bottom
        )
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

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
