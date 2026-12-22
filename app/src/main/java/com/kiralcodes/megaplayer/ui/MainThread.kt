package com.kiralcodes.megaplayer.ui

import android.os.Handler
import android.os.Looper

/**
 * Engine callbacks do not promise a thread: libmpv dispatches its events from its own handler
 * thread, and a view touched from there ends in CalledFromWrongThreadException. Every view change
 * the player makes from a callback goes through here, which runs it now when it is already on the
 * main thread and posts it when it is not.
 */
internal object MainThread {

    private val handler = Handler(Looper.getMainLooper())

    fun post(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }
}
