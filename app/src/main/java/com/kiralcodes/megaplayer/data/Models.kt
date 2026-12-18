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
    val epgChannelId: String?
)

data class Movie(
    val id: String,
    val name: String,
    val poster: String?,
    val rating: String?,
    val year: String?,
    val containerExtension: String,
    val categoryId: String?
)

data class Series(
    val id: String,
    val name: String,
    val cover: String?,
    val rating: String?,
    val year: String?,
    val genre: String?,
    val plot: String?,
    val categoryId: String?
)

data class Episode(
    val id: String,
    val title: String,
    val season: Int,
    val number: Int,
    val containerExtension: String,
    val plot: String?
)

data class SeriesDetail(
    val plot: String?,
    val cover: String?,
    val genre: String?,
    val year: String?,
    val rating: String?,
    val episodes: List<Episode>
)
