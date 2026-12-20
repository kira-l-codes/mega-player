package com.kiralcodes.megaplayer.crash

import android.content.Context
import android.os.Process
import com.kiralcodes.megaplayer.ui.CrashActivity

/**
 * A crash shows a screen instead of closing silently. The report is written before anything else
 * and the screen is started in its own process, so it does not need this one to survive. Every
 * step is guarded: a handler that throws would take the crash screen down with it.
 */
class CrashHandler(private val context: Context) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, error: Throwable) {
        runCatching {
            val report = CrashReport.now(context, error)
            CrashStore(context).save(report.toText())
        }
        runCatching { CrashActivity.start(context) }
        // The system is about to end this process; give the new task a moment to be handed over.
        runCatching { Thread.sleep(HANDOVER_MS) }
        runCatching { Process.killProcess(Process.myPid()) }
        kotlin.system.exitProcess(10)
    }

    companion object {
        private const val HANDOVER_MS = 250L
    }
}
