package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.TrendProvider
import com.kiralcodes.megaplayer.data.TrendingReader
import com.kiralcodes.megaplayer.data.TrendingStore
import com.kiralcodes.megaplayer.data.WatchTitle

/**
 * One provider's list, as the screen should show it today: what is stored when it is fresh, the
 * network when it is not, and yesterday's answer when the network cannot be reached. A row is never
 * left blank because a request failed.
 */
object TrendingFeed {

    /** The language the list is asked for in: the phone's own, and English when that is neither. */
    fun language(context: Context): String {
        val tag = context.resources.configuration.locales[0]?.language.orEmpty()
        return if (tag.equals("ar", ignoreCase = true)) "ar" else "en"
    }

    suspend fun row(
        store: TrendingStore,
        provider: TrendProvider,
        language: String
    ): List<WatchTitle> {
        val saved = store.entries(provider.key, language)
        if (saved.isNotEmpty() && !store.isStale(provider.key, language)) return saved
        val read = TrendingReader.read(provider, language)
        read.onSuccess { store.save(provider.key, language, it) }
        return read.getOrNull() ?: saved
    }

    /** His own catalogue, films and shows together: the only titles a card may open. */
    fun catalogue(context: Context, accountId: String): List<PosterItem> {
        val store = CatalogueStore(context)
        val movies = runCatching { store.load(accountId, "MOVIES") }.getOrNull()?.items.orEmpty()
            .map { it.asPoster(series = false) }
        val series = runCatching { store.load(accountId, "SERIES") }.getOrNull()?.items.orEmpty()
            .map { it.asPoster(series = true) }
        return movies + series
    }

    private fun CatalogueStore.Item.asPoster(series: Boolean) = PosterItem(
        id = id,
        title = name,
        image = image,
        subtitle = listOfNotNull(year, genre).joinToString(" · ").ifBlank { null },
        isSeries = series,
        categoryId = categoryId,
        added = added,
        rating = rating,
        ext = container ?: if (series) "mp4" else "mp4",
        year = year,
        genre = genre,
        plot = plot
    )
}
