package com.kiralcodes.megaplayer.crash

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * What a report may carry, and nothing else: the app's own version, the Android version, the
 * phone's model, the exception's type and a few code locations. Never the exception message, a
 * URL, the provider's host or name, an account, or a log: an IPTV address can carry all of those.
 * The list is an allowlist, so a new field cannot leak by being added somewhere else.
 */
data class CrashReport(
    val whenUtc: String,
    val appVersion: String,
    val androidVersion: String,
    val device: String,
    val exceptionType: String,
    val locations: List<String>
) {

    fun toText(): String = buildString {
        appendLine(HEADING)
        appendLine()
        appendLine("When: $whenUtc")
        appendLine("App: $appVersion")
        appendLine("Android: $androidVersion")
        appendLine("Device: $device")
        appendLine("Error: $exceptionType")
        if (locations.isNotEmpty()) {
            appendLine("Where:")
            locations.forEach { appendLine("  $it") }
        }
    }.trimEnd()

    companion object {
        /** The package whose frames are the point of the report: they say where to look. */
        const val APP_PACKAGE = "com.kiralcodes"

        /** Our own frames are kept first, however deep the stack put them. */
        const val MAX_APP_LOCATIONS = 14

        /** Four frames of framework context around ours, and no more: this is read on a phone. */
        const val MAX_OTHER_LOCATIONS = 4

        private const val HEADING = "Mega Player crash report"

        private val SAFE_NAME = Regex("[A-Za-z0-9_.$]+")
        private val SAFE_FILE = Regex("[A-Za-z0-9_.]+")

        fun now(context: Context, error: Throwable?): CrashReport = CrashReport(
            whenUtc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date()) + " UTC",
            appVersion = versionOf(context),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            device = deviceName(),
            exceptionType = typeOf(error),
            locations = locationsOf(error)
        )

        private fun versionOf(context: Context): String = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
            "${info.versionName} ($code)"
        }.getOrDefault("unknown")

        private fun deviceName(): String = runCatching {
            listOf(Build.MANUFACTURER, Build.MODEL)
                .filter { !it.isNullOrBlank() }
                .joinToString(" ") { it.trim() }
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }.getOrDefault("unknown")

        /** The type alone. The message is where a URL or an account name would travel. */
        private fun typeOf(error: Throwable?): String =
            runCatching { error?.javaClass?.name }.getOrNull() ?: "unknown"

        /**
         * Code locations only, as class, method, file and line. A frame's text never carries the
         * exception message, and anything that is not a plain identifier is dropped rather than
         * printed, so a crafted class or file name cannot smuggle a URL into the report.
         */
        private fun locationsOf(error: Throwable?): List<String> {
            if (error == null) return emptyList()
            val frames = runCatching { error.stackTrace }.getOrNull().orEmpty()
            val usable = ArrayList<Pair<Int, String>>(frames.size)
            frames.forEachIndexed { index, element ->
                val type = element.className
                val method = element.methodName
                val file = element.fileName
                if (type == null || method == null || file == null) return@forEachIndexed
                if (!SAFE_NAME.matches(type) || !SAFE_NAME.matches(method) || !SAFE_FILE.matches(file)) {
                    return@forEachIndexed
                }
                usable.add(index to "$type.$method ($file:${element.lineNumber})")
            }
            // A framework stack can be thirty frames deep before it reaches our code, and eight of
            // those told Kira nothing. Our own frames are kept whole; the rest fill what is left,
            // innermost first, and the report keeps the stack's own order.
            val app = usable.filter { it.second.startsWith(APP_PACKAGE) }.take(MAX_APP_LOCATIONS)
            val other = usable.filterNot { it.second.startsWith(APP_PACKAGE) }
                .take(MAX_OTHER_LOCATIONS)
            return (app + other).sortedBy { it.first }.map { it.second }
        }
    }
}
