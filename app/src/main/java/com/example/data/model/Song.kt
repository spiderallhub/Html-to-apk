package com.example.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class MusicSource {
    YOUTUBE,
    YOUTUBE_MUSIC,
    JIOSAAVN,
    AUDIUS,
    PLATFORM,
}

@Serializable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String = "",
    val highResArtworkUrl: String = artworkUrl,
    val source: MusicSource = MusicSource.YOUTUBE_MUSIC,
    val directStreamUrl: String? = null,
    val language: String = "",
    val releaseYear: String = "",
    val genre: String = "",
    val description: String = "",
    val artistId: String = "",
    val albumId: String = "",
)
