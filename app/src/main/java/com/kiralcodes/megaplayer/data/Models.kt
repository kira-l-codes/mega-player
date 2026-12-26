package com.kiralcodes.megaplayer.data

data class Category(val id: String, val name: String)

data class AccountInfo(
    val username: String,
    val status: String?,
    val expiresAt: Long?,
    val maxConnections: String?,
    val activeConnections: String?
)

data class LiveChannel(
    val id: String,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val epgChannelId: String?,
    val added: Long? = null,
    /** The number the panel gives this channel in the lineup, when it sends one. */
    val num: Int? = null
)

data class Movie(
    val id: String,
    val name: String,
    val poster: String?,
    val rating: String?,
    val ratingValue: Double?,
    val year: String?,
    val added: Long?,
    val containerExtension: String,
    val categoryId: String?
)

data class Series(
    val id: String,
    val name: String,
    val cover: String?,
    val rating: String?,
    val ratingValue: Double?,
    val year: String?,
    val added: Long?,
    val genre: String?,
    val plot: String?,
    val categoryId: String?,
    /** The panel's own wide picture for a show, when it sends one. */
    val backdrop: String? = null
)

/** What the panel says about one movie when asked directly. */
data class VodInfo(
    val containerExtension: String?,
    val directSource: String?,
    val plot: String? = null,
    val cast: String? = null,
    val genre: String? = null,
    val duration: String? = null,
    val releaseDate: String? = null,
    val rating: String? = null,
    /** The panel's own TMDB id, when it sends one: an exact key instead of a name guess. */
    val tmdbId: String? = null,
    /** The panel's own YouTube id for the trailer, when it sends one: exact, never a search. */
    val youtubeTrailer: String? = null,
    val director: String? = null,
    /** The wide picture the detail endpoint sometimes sends for a film. */
    val backdrop: String? = null
)

data class Episode(
    val id: String,
    val title: String,
    val season: Int,
    val number: Int,
    val containerExtension: String,
    val plot: String?,
    /** The panel's own running time, when it sends one: "00:48:00", "48:00" or "48". */
    val duration: String? = null,
    /** The episode's own still, when the panel sends one. */
    val image: String? = null,
    /** When it first aired, in the panel's own words. */
    val airDate: String? = null
)

data class SeriesDetail(
    val plot: String?,
    val cover: String?,
    val genre: String?,
    val year: String?,
    val rating: String?,
    val episodes: List<Episode>,
    val tmdbId: String? = null,
    val cast: String? = null,
    val director: String? = null,
    /** The panel's own YouTube id for the trailer, when it sends one. */
    val youtubeTrailer: String? = null,
    /** The wide picture the panel sometimes sends for a show. */
    val backdrop: String? = null
)

/** One programme in a channel's EPG. Titles and descriptions arrive base64 encoded. */
data class EpgProgramme(
    val title: String,
    val description: String?,
    val start: Long,
    val end: Long,
    val nowPlaying: Boolean = false
)
