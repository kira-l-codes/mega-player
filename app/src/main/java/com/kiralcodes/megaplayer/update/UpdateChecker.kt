package com.kiralcodes.megaplayer.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.BuildConfig
import com.kiralcodes.megaplayer.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Reads the latest GitHub release and offers the APK when it is newer than this build.
 * Releases are the update channel: the app itself is not on a store.
 */
object UpdateChecker {

    private const val LATEST_RELEASE =
        "https://api.github.com/repos/kira-l-codes/mega-player/releases/latest"

    data class Release(val version: String, val apkUrl: String, val notes: String? = null)

    private val client = OkHttpClient()

    private suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_RELEASE)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@withContext null
            val json = JSONObject(body)
            val tag = json.optString("tag_name").removePrefix("v").trim()
            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apk: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name").endsWith(".apk")) {
                    apk = asset.optString("browser_download_url")
                    break
                }
            }
            val notes = json.optString("body").takeIf { it.isNotBlank() }
            if (tag.isEmpty() || apk.isNullOrBlank()) null else Release(tag, apk, notes)
        }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val remoteParts = remote.split(".").mapNotNull { it.toIntOrNull() }
        val localParts = local.split(".").mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(remoteParts.size, localParts.size)) {
            val a = remoteParts.getOrElse(i) { 0 }
            val b = localParts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Checks quietly on app open; in Settings it also confirms when you are up to date. */
    fun check(activity: AppCompatActivity, announceWhenCurrent: Boolean) {
        activity.lifecycleScope.launch {
            val release = runCatching { latest() }.getOrNull()
            if (release == null) {
                if (announceWhenCurrent) {
                    Toast.makeText(activity, R.string.update_check_failed, Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            if (isNewer(release.version, BuildConfig.VERSION_NAME)) {
                showCard(activity, release)
            } else if (announceWhenCurrent) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.update_latest, BuildConfig.VERSION_NAME),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** The update card: what is new, one amber button, and Later. */
    private fun showCard(activity: AppCompatActivity, release: Release) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_update, null)
        view.findViewById<android.widget.TextView>(R.id.updateVersion).text =
            activity.getString(R.string.update_message, release.version)
        val notes = release.notes.orEmpty().trim()
        val notesView = view.findViewById<android.widget.TextView>(R.id.updateNotes)
        if (notes.isNotEmpty()) {
            notesView.text = notes.take(400)
            notesView.visibility = android.view.View.VISIBLE
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .create()
        view.findViewById<android.view.View>(R.id.updateDownload).setOnClickListener {
            dialog.dismiss()
            open(activity, release.apkUrl)
        }
        view.findViewById<android.view.View>(R.id.updateLater).setOnClickListener {
            dialog.dismiss()
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    fun open(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}
