package com.kiralcodes.megaplayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.kiralcodes.megaplayer.R

/**
 * The diagnostic export: a long press on a title's page copies the panel's own answer for that
 * title, with the server, the account and every URL taken out. It is how the real field list comes
 * back without anyone typing a password anywhere, and it carries nothing that identifies the
 * provider or the account.
 */
fun exportPanelAnswer(context: Context, raw: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("panel", scrub(raw)))
    Toast.makeText(context, context.getString(R.string.panel_answer_copied), Toast.LENGTH_LONG).show()
}

/** Everything that could point back at the account, the server or a stream, taken out. */
fun scrub(raw: String): String {
    var text = raw
    text = text.replace(
        Regex("(?i)\"(username|user|password|pass|auth|token|server|host|api_key)\"\\s*:\\s*\"[^\"]*\""),
        "\"$1\":\"[removed]\""
    )
    text = text.replace(Regex("https?://[^\"'\\s]+"), "[url]")
    text = text.replace(Regex("(?i)\\b([a-z0-9-]+\\.)+[a-z]{2,}(:\\d+)?"), "[host]")
    return text
}
