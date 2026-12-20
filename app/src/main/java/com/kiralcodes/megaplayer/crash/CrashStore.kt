package com.kiralcodes.megaplayer.crash

import android.content.Context
import java.io.File

/** The last report, on the phone only: written by the dying process, read by the crash screen. */
class CrashStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "crash")
    private val file = File(dir, "last.txt")

    fun save(text: String) {
        dir.mkdirs()
        val temp = File(dir, "last.tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            file.writeText(text)
            temp.delete()
        }
    }

    fun read(): String? = runCatching { if (file.isFile) file.readText() else null }.getOrNull()

    fun clear() {
        runCatching { file.delete() }
    }
}
