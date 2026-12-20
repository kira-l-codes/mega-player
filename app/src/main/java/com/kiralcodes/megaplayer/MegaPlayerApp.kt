package com.kiralcodes.megaplayer

import android.app.Application
import com.kiralcodes.megaplayer.crash.CrashHandler

class MegaPlayerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        runCatching { Thread.setDefaultUncaughtExceptionHandler(CrashHandler(this)) }
    }
}
