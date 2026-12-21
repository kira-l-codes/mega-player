package com.kiralcodes.megaplayer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Reads one provider's trending list. Every row is its own request, so one provider being slow or
 * refusing the call costs that row and nothing else: the rest of the section still draws.
 */
object TrendingReader {

    /** Where the call goes. Only a test changes it, to serve a list from its own server. */
    var endpoint: String = JustWatch.ENDPOINT

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val json = "application/json; charset=utf-8".toMediaType()

    suspend fun read(provider: TrendProvider, language: String): Result<List<WatchTitle>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JustWatch.body(provider.packages, provider.country, language)
                val request = Request.Builder()
                    .url(endpoint)
                    .post(body.toRequestBody(json))
                    .header("Accept", "application/json")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) MegaPlayer")
                    .build()
                client.newCall(request).execute().use { answer ->
                    val text = answer.body?.string().orEmpty()
                    if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                    val titles = JustWatch.parse(text)
                    if (titles.isEmpty()) throw IOException("empty")
                    titles
                }
            }
        }
}
