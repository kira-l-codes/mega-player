package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Where a download stands. RUNNING is only true while the service is actually writing; if the app
 * is killed the next start turns it into INTERRUPTED, so a half file never passes for a finished
 * one.
 */
enum class DownloadState { QUEUED, RUNNING, DONE, FAILED, INTERRUPTED }

/** One film or episode on its way to, or already in, the app's own storage. */
data class Download(
    val key: String,
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val url: String,
    val ext: String,
    val seriesId: String? = null,
    val bytes: Long = 0L,
    val total: Long = -1L,
    /** How fast it is going right now, in bytes a second. Zero whenever it is not running. */
    val speedBps: Long = 0L,
    val state: DownloadState = DownloadState.QUEUED,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progress: Float
        get() = if (total <= 0L) 0f else (bytes.toFloat() / total).coerceIn(0f, 1f)

    val done: Boolean get() = state == DownloadState.DONE
}

/**
 * The downloads of one account, and the files they point at. Everything lives under the app's own
 * external files directory, so no runtime permission is needed and uninstalling takes it away.
 */
class DownloadStore(context: Context, val accountId: String) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mega_downloads_$accountId", Context.MODE_PRIVATE)
    private val root: File = File(
        app.getExternalFilesDir(null) ?: app.filesDir,
        "downloads/$accountId"
    )

    fun folder(): File = root

    /** The file a download is writing to while it is on its way. */
    fun partFile(d: Download): File = File(root, "${name(d)}.part")

    /** The file it becomes once it is whole. */
    fun file(d: Download): File = File(root, name(d))

    private fun name(d: Download): String {
        val base = d.key.replace(':', '-').replace('/', '-')
        val ext = d.ext.ifBlank { "mp4" }
        return "$base.$ext"
    }

    fun all(): List<Download> {
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching { read(array.getJSONObject(i)) }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun find(key: String): Download? = all().firstOrNull { it.key == key }

    fun save(d: Download) {
        val list = all().toMutableList()
        val at = list.indexOfFirst { it.key == d.key }
        if (at >= 0) list[at] = d else list.add(d)
        write(list)
    }

    fun remove(key: String) {
        val d = find(key)
        if (d != null) {
            partFile(d).delete()
            file(d).delete()
        }
        write(all().filterNot { it.key == key })
    }

    /**
     * Anything still marked RUNNING that no service is writing is a download the phone stopped:
     * it is reported as interrupted, with its reason, instead of sitting there looking live.
     */
    fun reconcile(serviceAlive: Boolean): List<Download> {
        val list = all()
        if (serviceAlive) return list
        var changed = false
        val fixed = list.map { d ->
            if (d.state == DownloadState.RUNNING || d.state == DownloadState.QUEUED) {
                changed = true
                d.copy(state = DownloadState.INTERRUPTED, updatedAt = System.currentTimeMillis())
            } else {
                d
            }
        }
        if (changed) write(fixed)
        return fixed.sortedByDescending { it.updatedAt }
    }

    private fun write(list: List<Download>) {
        val array = JSONArray()
        list.forEach { d -> array.put(json(d)) }
        prefs.edit().putString(KEY_LIST, array.toString()).apply()
    }

    private fun json(d: Download): JSONObject = JSONObject().apply {
        put("key", d.key)
        put("kind", d.kind)
        put("id", d.id)
        put("title", d.title)
        put("subtitle", d.subtitle ?: "")
        put("image", d.image ?: "")
        put("url", d.url)
        put("ext", d.ext)
        put("seriesId", d.seriesId ?: "")
        put("bytes", d.bytes)
        put("total", d.total)
        put("speed", d.speedBps)
        put("state", d.state.name)
        put("error", d.error ?: "")
        put("updatedAt", d.updatedAt)
    }

    private fun read(o: JSONObject): Download = Download(
        key = o.getString("key"),
        kind = o.getString("kind"),
        id = o.getString("id"),
        title = o.getString("title"),
        subtitle = o.optString("subtitle").ifBlank { null },
        image = o.optString("image").ifBlank { null },
        url = o.getString("url"),
        ext = o.optString("ext").ifBlank { "mp4" },
        seriesId = o.optString("seriesId").ifBlank { null },
        bytes = o.optLong("bytes"),
        total = o.optLong("total", -1L),
        speedBps = o.optLong("speed"),
        state = runCatching { DownloadState.valueOf(o.optString("state")) }
            .getOrDefault(DownloadState.QUEUED),
        error = o.optString("error").ifBlank { null },
        updatedAt = o.optLong("updatedAt")
    )

    private companion object {
        const val KEY_LIST = "list"
    }
}
