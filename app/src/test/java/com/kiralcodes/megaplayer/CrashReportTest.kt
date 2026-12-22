package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.crash.CrashReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The acceptance test for the crash report. A failed playback request carrying dummy credentials
 * goes in, and the report has to come out with none of them: not the message, not the URL, not the
 * host, not the port, not the account, not the cause.
 *
 * Two checks, because either alone can be fooled. The first walks the report line by line and
 * fails on any line that is not one of the allowlisted shapes, so a field added later cannot ride
 * along unnoticed. The second looks for the secrets themselves, which is what a reader cares
 * about.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class CrashReportTest {

    private val user = "kiraDummyUser"
    private val pass = "kiraDummyPass"
    private val host = "provider.test"
    private val port = "8080"

    private fun failingPlayback(): Throwable {
        val error = IllegalStateException(
            "HTTP 403 for http://$host:$port/live/$user/$pass/1001.m3u8 " +
                "(account $user, server $host)"
        )
        error.initCause(java.io.IOException("stream failed: http://$host/live/$user/$pass/1001.m3u8"))
        error.stackTrace = arrayOf(
            StackTraceElement(
                "com.kiralcodes.megaplayer.ui.PlayerActivity",
                "startExo",
                "PlayerActivity.kt",
                297
            ),
            StackTraceElement(
                "com.kiralcodes.megaplayer.data.XtreamApi",
                "liveUrl",
                "XtreamApi.kt",
                41
            ),
            StackTraceElement("okhttp3.RealCall", "execute", "RealCall.kt", 150),
            // A frame whose file name is not a plain identifier: it has to be dropped, not printed.
            StackTraceElement("com.example.Evil", "boom", "http://$host/$user", 1)
        )
        return error
    }

    @Test
    fun everyLineOfTheReportIsAnAllowlistedShape() {
        val report = CrashReport.now(RuntimeEnvironment.getApplication(), failingPlayback()).toText()
        println("--- report preview ---\n$report\n--- end ---")

        val prefixes = listOf(
            "Mega Player crash report",
            "When: ",
            "App: ",
            "Android: ",
            "Device: ",
            "Error: ",
            "Where:"
        )
        val unexpected = report.lines().filter { line ->
            line.isNotEmpty() && !line.startsWith("  ") && prefixes.none { line.startsWith(it) }
        }
        assertEquals(
            "unexpected lines in the report:\n$unexpected\n\nfull report:\n$report",
            0,
            unexpected.size
        )
    }

    @Test
    fun noCredentialUrlHostOrPortSurvives() {
        val report = CrashReport.now(RuntimeEnvironment.getApplication(), failingPlayback()).toText()
        // "http" on its own would match the okhttp3 frame, so the check is for a URL and a host.
        listOf(user, pass, host, port, "://", "/live/", ".m3u8", "HTTP 403", "account ").forEach { secret ->
            assertFalse("leaked \"$secret\" in:\n$report", report.contains(secret, ignoreCase = true))
        }
    }

    @Test
    fun theReportStillSaysWhatBrokeAndWhere() {
        val report = CrashReport.now(RuntimeEnvironment.getApplication(), failingPlayback()).toText()
        assertTrue(report.contains("java.lang.IllegalStateException"))
        assertTrue(report.contains("PlayerActivity.startExo"))
        assertTrue(report.contains("App: "))
        assertTrue(report.contains("Android: "))
        assertTrue(report.contains("Device: "))
        // The hostile frame is dropped; the real ones stay.
        assertFalse(report.contains("com.example.Evil"))
    }

    /**
     * Kira's own crash: a framework stack thirty frames deep before it reaches our code. The old
     * cap filled up on ViewRootImpl frames and the report never named a single file of ours.
     */
    @Test
    fun aDeepFrameworkStackStillNamesOurOwnFrames() {
        val error = IllegalStateException("boom")
        val framework = (1..30).map { i ->
            StackTraceElement("android.view.ViewRootImpl", "requestLayout", "ViewRootImpl.java", 2600 + i)
        }
        val ours = listOf(
            StackTraceElement("com.kiralcodes.megaplayer.ui.PlayerActivity", "setupChannelStepping", "PlayerActivity.kt", 1010),
            StackTraceElement("com.kiralcodes.megaplayer.ui.PlayerActivity", "applyLineup", "PlayerActivity.kt", 990),
            StackTraceElement("com.kiralcodes.megaplayer.ui.MpvEngine", "event", "MpvEngine.kt", 40)
        )
        error.stackTrace = (framework + ours).toTypedArray()

        val report = CrashReport.now(RuntimeEnvironment.getApplication(), error).toText()
        println("--- deep stack report ---\n$report\n--- end ---")

        assertTrue(report.contains("PlayerActivity.setupChannelStepping"))
        assertTrue(report.contains("PlayerActivity.applyLineup"))
        assertTrue(report.contains("MpvEngine.event"))
        assertTrue(
            "the report grew past its cap",
            report.lines().count { it.startsWith("  ") } <= CrashReport.MAX_APP_LOCATIONS + CrashReport.MAX_OTHER_LOCATIONS
        )
    }

    @Test
    fun aReportWithNoCrashIsStillAllowlisted() {
        val report = CrashReport.now(RuntimeEnvironment.getApplication(), null).toText()
        assertTrue(report.contains("Error: unknown"))
        assertFalse(report.contains("://"))
    }
}
