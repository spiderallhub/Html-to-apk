package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val role: String = "user",
    val activeStatus: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val role: String = "admin",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ArtistProfile(
    @DocumentId val id: String = "",
    val name: String = "",
    val imageUrl: String = "",
    val biography: String = "",
    val genre: String = "",
    val featured: Boolean = false,
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AlbumModel(
    @DocumentId val id: String = "",
    val title: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val artworkUrl: String = "",
    val releaseDate: String = "",
    val genre: String = "",
    val featured: Boolean = false,
    val newRelease: Boolean = false,
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlatformSong(
    @DocumentId val id: String = "",
    val title: String = "",
    val artistName: String = "",
    val artistId: String = "",
    val albumName: String = "",
    val albumId: String = "",
    val description: String = "",
    val genre: String = "",
    val language: String = "",
    val durationMs: Long = 0L,
    val audioUrl: String = "",
    val artworkUrl: String = "",
    val releaseYear: String = "",
    val featured: Boolean = false,
    val trending: Boolean = false,
    val published: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toSong(): Song = Song(
        id = "kf_$id",
        title = title,
        artist = artistName,
        album = albumName,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        highResArtworkUrl = artworkUrl,
        source = MusicSource.PLATFORM,
        directStreamUrl = audioUrl.takeIf { it.isNotBlank() },
        language = language,
        releaseYear = releaseYear,
        genre = genre,
        description = description,
        artistId = artistId,
        albumId = albumId,
    )
}

@Keep
@IgnoreExtraProperties
data class UserPlaylist(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val name: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val visibility: String = "private",
    val featured: Boolean = false,
    val songCount: Long = 0L,
    val lastPlayedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlaylistSongItem(
    @DocumentId val id: String = "",
    val playlistId: String = "",
    val ownerId: String = "",
    val visibility: String = "private",
    val songId: String = "",
    val title: String = "",
    val artistName: String = "",
    val albumName: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = MusicSource.JIOSAAVN.name,
    val audioUrl: String = "",
    val position: Long = 0L,
    @ServerTimestamp val addedAt: Timestamp? = null,
) {
    fun toSong(): Song = Song(
        id = songId,
        title = title,
        artist = artistName,
        album = albumName,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        highResArtworkUrl = artworkUrl,
        source = MusicSource.entries.firstOrNull { it.name == source } ?: MusicSource.JIOSAAVN,
        directStreamUrl = audioUrl.takeIf { it.isNotBlank() },
    )
}

@Keep
@IgnoreExtraProperties
data class LikedSongRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val songId: String = "",
    val title: String = "",
    val artistName: String = "",
    val albumName: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = MusicSource.JIOSAAVN.name,
    val audioUrl: String = "",
    @ServerTimestamp val likedAt: Timestamp? = null,
) {
    fun toSong(): Song = Song(
        id = songId,
        title = title,
        artist = artistName,
        album = albumName,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        highResArtworkUrl = artworkUrl,
        source = MusicSource.entries.firstOrNull { it.name == source } ?: MusicSource.JIOSAAVN,
        directStreamUrl = audioUrl.takeIf { it.isNotBlank() },
    )
}

@Keep
@IgnoreExtraProperties
data class SavedAlbumRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val albumId: String = "",
    val albumName: String = "",
    val artistName: String = "",
    val artworkUrl: String = "",
    val releaseDate: String = "",
    @ServerTimestamp val savedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FollowedArtistRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val imageUrl: String = "",
    @ServerTimestamp val followedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ListeningHistoryRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val songId: String = "",
    val title: String = "",
    val artistName: String = "",
    val albumName: String = "",
    val genre: String = "",
    val language: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = MusicSource.JIOSAAVN.name,
    val audioUrl: String = "",
    val playCount: Long = 1L,
    @ServerTimestamp val playedAt: Timestamp? = null,
) {
    fun toSong(): Song = Song(
        id = songId,
        title = title,
        artist = artistName,
        album = albumName,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        highResArtworkUrl = artworkUrl,
        source = MusicSource.entries.firstOrNull { it.name == source } ?: MusicSource.JIOSAAVN,
        directStreamUrl = audioUrl.takeIf { it.isNotBlank() },
        language = language,
        genre = genre,
    )
}

@Keep
@IgnoreExtraProperties
data class UserPreferencesRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val favoriteGenres: List<String> = emptyList(),
    val favoriteLanguages: List<String> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val audioQualityKbps: Long = 320L,
    val explicitAllowed: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class AdminStatsSummary(
    val totalUsers: Int = 0,
    val totalSongs: Int = 0,
    val totalArtists: Int = 0,
    val totalAlbums: Int = 0,
    val totalPlaylists: Int = 0,
    val totalPlays: Long = 0L,
    val topTracks: List<ListeningHistoryRecord> = emptyList(),
)

enum class SearchFilterCategory(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
}

enum class LibrarySubTab(val label: String) {
    LIKED("Liked"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    HISTORY("Recent"),
}

sealed interface PlatformDetailView {
    data class Artist(val artist: ArtistProfile) : PlatformDetailView
    data class Album(val album: AlbumModel) : PlatformDetailView
    data class Playlist(val playlist: UserPlaylist) : PlatformDetailView
}
