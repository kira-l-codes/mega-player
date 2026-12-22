package com.kiralcodes.megaplayer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Reads one chart and says plainly what happened. The read is outside the panel and outside the
 * account: it asks the same public feed for everyone and answers with the entries it got, or with
 * a short reason the row can put on the screen. A failure is never silent.
 */
object TrendReader {

    const val OFFLINE = "offline"
    const val TIMEOUT = "timeout"
    const val SECURE = "secure"
    const val EMPTY = "empty"
    const val DATA = "data"

    suspend fun read(api: XtreamApi, isSeries: Boolean): Result<List<TrendEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = api.chart(TrendSource.url(isSeries))
                val entries = TrendSource.parse(body, isSeries)
                if (entries.isEmpty()) throw IOException(EMPTY)
                entries
            }
        }

    /** A code, not a stack trace: the row and Settings turn it into words in his language. */
    fun reason(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            error is SocketTimeoutException -> TIMEOUT
            error is SSLException -> SECURE
            message == EMPTY -> EMPTY
            message.startsWith("HTTP ") -> "http " + message.removePrefix("HTTP ").trim()
            // Anything else the network threw - refused, reset, no route, no address - is the
            // connection, not the chart. Saying "unreadable answer" there would point him at the
            // wrong thing.
            error is IOException -> OFFLINE
            error is UnknownHostException || error is ConnectException -> OFFLINE
            else -> DATA
        }
    }
}
