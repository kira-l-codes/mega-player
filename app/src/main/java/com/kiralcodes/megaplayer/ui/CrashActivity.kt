package com.kiralcodes.megaplayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.crash.CrashReport
import com.kiralcodes.megaplayer.crash.CrashScreen
import com.kiralcodes.megaplayer.crash.CrashStore
import com.kiralcodes.megaplayer.databinding.ActivityCrashBinding

/**
 * The crash screen, and the same screen from Settings. It shows the report before anything else
 * happens with it: nothing is uploaded, and the report leaves the phone only when it is shared.
 * It runs in its own process, so the process that just died is not needed to explain the crash.
 */
class CrashActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCrashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCrashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val stored = if (intent.getBooleanExtra(EXTRA_DIAGNOSTIC, false)) null
        else CrashStore(this).read()
        val report = stored ?: CrashReport.now(this, null).toText()

        binding.crashTitle.setText(
            if (stored == null) R.string.crash_diagnostic_title else R.string.crash_title
        )
        val indent = (14 * resources.displayMetrics.density).toInt()
        binding.reportText.text = CrashScreen.withHangingIndent(report, indent)
        binding.reportScroll.post {
            CrashScreen.fit(
                binding.reportScroll,
                binding.reportText,
                (resources.displayMetrics.heightPixels * CrashScreen.MAX_HEIGHT_FRACTION).toInt()
            )
        }
        binding.crashNote.visibility = if (stored == null) View.VISIBLE else View.GONE

        binding.copyButton.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(getString(R.string.crash_preview), report))
            announce(getString(R.string.crash_copied))
        }
        binding.shareButton.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_preview))
                putExtra(Intent.EXTRA_TEXT, report)
            }
            runCatching { startActivity(Intent.createChooser(send, getString(R.string.crash_share))) }
        }
        binding.closeButton.setOnClickListener { finish() }
    }

    private fun announce(text: String) {
        binding.crashBody.text = text
    }

    companion object {
        private const val EXTRA_DIAGNOSTIC = "diagnostic"

        /** From the crash handler: the report is already on disk, this only opens the screen. */
        fun start(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, CrashActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }
        }

        /** From Settings: the same screen, without waiting for a crash. */
        fun startDiagnostics(context: Context) {
            context.startActivity(
                Intent(context, CrashActivity::class.java).putExtra(EXTRA_DIAGNOSTIC, true)
            )
        }
    }
}
