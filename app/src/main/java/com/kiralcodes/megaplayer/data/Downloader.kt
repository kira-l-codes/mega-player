package com.kiralcodes.megaplayer.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * The bytes themselves: one stream written straight to disk. It resumes from what is already in the
 * part file when the server allows it, and it only ever touches the part file, so a download that
 * stops leaves something that cannot be mistaken for a finished film.
 */
object Downloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Returns the final size in bytes. Throws IOException when the stream could not be had. */
    fun fetch(
        url: String,
        part: File,
        onProgress: (bytes: Long, total: Long) -> Unit
    ): Long {
        part.parentFile?.mkdirs()
        val have = if (part.exists()) part.length() else 0L
        val builder = Request.Builder().url(url)
        if (have > 0L) builder.header("Range", "bytes=$have-")
        val response = client.newCall(builder.build()).execute()
        response.use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            val body = res.body ?: throw IOException("empty body")
            val appending = have > 0L && res.code == 206
            val already = if (appending) have else 0L
            val total = if (body.contentLength() > 0L) body.contentLength() + already else -1L
            RandomAccessFile(part, "rw").use { out ->
                if (!appending) out.setLength(0L)
                out.seek(already)
                var written = already
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                }
                if (total > 0L && written < total) throw IOException("stopped at $written of $total")
                return written
            }
        }
    }
}
