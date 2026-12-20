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
        /** Enough to find the place, few enough to stay readable. */
        const val MAX_LOCATIONS = 8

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
            val out = ArrayList<String>()
            val frames = runCatching { error.stackTrace }.getOrNull().orEmpty()
            for (element in frames) {
                if (out.size >= MAX_LOCATIONS) break
                val type = element.className
                val method = element.methodName
                val file = element.fileName
                if (type == null || method == null || file == null) continue
                if (!SAFE_NAME.matches(type) || !SAFE_NAME.matches(method) || !SAFE_FILE.matches(file)) continue
                out.add("$type.$method ($file:${element.lineNumber})")
            }
            return out
        }
    }
}
