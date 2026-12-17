package com.example.data.repository

import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.HomeSection
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.PlatformSong
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.data.model.UserPreferencesRecord

data class RecommendationSnapshot(
    val personalizedSongs: List<Song> = emptyList(),
    val continueListening: List<Song> = emptyList(),
    val trendingSongs: List<Song> = emptyList(),
    val featuredArtists: List<ArtistProfile> = emptyList(),
    val featuredAlbums: List<AlbumModel> = emptyList(),
    val newReleases: List<AlbumModel> = emptyList(),
    val recommendedPlaylists: List<UserPlaylist> = emptyList(),
)

/**
 * Pluggable recommendation engine contract so a future ML / Gemini AI recommender
 * can be swapped in cleanly without touching UI or ViewModels.
 */
interface RecommendationProvider {
    fun buildRecommendations(
        candidateSongs: List<Song>,
        platformSongs: List<PlatformSong>,
        artists: List<ArtistProfile>,
        albums: List<AlbumModel>,
        publicPlaylists: List<UserPlaylist>,
        likedSongs: List<Song>,
        history: List<ListeningHistoryRecord>,
        followedArtists: List<FollowedArtistRecord>,
        preferences: UserPreferencesRecord?,
        recentLocalSongs: List<Song>,
    ): RecommendationSnapshot
}

class RuleBasedRecommendationEngine : RecommendationProvider {
    override fun buildRecommendations(
        candidateSongs: List<Song>,
        platformSongs: List<PlatformSong>,
        artists: List<ArtistProfile>,
        albums: List<AlbumModel>,
        publicPlaylists: List<UserPlaylist>,
        likedSongs: List<Song>,
        history: List<ListeningHistoryRecord>,
        followedArtists: List<FollowedArtistRecord>,
        preferences: UserPreferencesRecord?,
        recentLocalSongs: List<Song>,
    ): RecommendationSnapshot {
        val mergedCatalog = (platformSongs.filter { it.published }.map { it.toSong() } + candidateSongs)
            .distinctBy { it.id }

        val likedArtistTokens = likedSongs
            .flatMap { it.artist.split(",", "&") }
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .groupingBy { it }
            .eachCount()

        val followedNames = followedArtists.map { it.artistName.trim().lowercase() }.toSet()
        val historyWeights = history.associateBy { it.songId }
        val topHistoryArtists = history
            .flatMap { rec ->
                rec.artistName.split(",", "&").map { it.trim().lowercase() to rec.playCount.coerceAtLeast(1L) }
            }
            .filter { it.first.length >= 3 }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, counts) -> counts.sum().toInt() }

        val preferredLanguages = preferences?.favoriteLanguages
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()

        val preferredGenres = (preferences?.favoriteGenres.orEmpty() +
            history.mapNotNull { it.genre.takeIf(String::isNotBlank) })
            .map { it.trim().lowercase() }
            .toSet()

        val scored = mergedCatalog.map { song ->
            var score = 0.0
            val artistLower = song.artist.lowercase()
            val langLower = song.language.lowercase()
            val genreLower = song.genre.lowercase()

            if (followedNames.any { artistLower.contains(it) }) score += 55.0
            topHistoryArtists.forEach { (art, plays) ->
                if (artistLower.contains(art)) score += (plays * 10.0).coerceAtMost(60.0)
            }
            likedArtistTokens.forEach { (art, count) ->
                if (artistLower.contains(art)) score += (count * 12.0).coerceAtMost(48.0)
            }
            if (langLower.isNotBlank() && langLower in preferredLanguages) score += 22.0
            if (genreLower.isNotBlank() && genreLower in preferredGenres) score += 24.0
            val hist = historyWeights[song.id]
            if (hist != null) {
                score += (hist.playCount * 5.0).coerceAtMost(30.0)
            } else if (score > 0.0) {
                // Boost fresh discovery tracks matching user affinity
                score += 18.0
            }
            if (platformSongs.any { "kf_${it.id}" == song.id && it.featured }) score += 20.0
            song to score
        }

        val personalized = scored
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { "${it.title.lowercase().substringBefore("(").trim()}::${it.artist.lowercase().substringBefore(",").trim()}" }
            .take(18)

        val continueListening = (history.sortedByDescending { it.playedAt?.seconds ?: 0L }.map { it.toSong() } + recentLocalSongs)
            .distinctBy { it.id }
            .take(14)

        val trendingFromPlatform = platformSongs.filter { it.published && it.trending }.map { it.toSong() }
        val trending = (trendingFromPlatform + candidateSongs)
            .distinctBy { it.id }
            .take(16)

        // Merge curated Admin Artists + live derived artists from catalog/history/liked so Artist cards are always rich
        val derivedArtistNames = LinkedHashMap<String, ArtistProfile>()
        artists.filter { it.published }.forEach { artist ->
            derivedArtistNames[artist.name.trim().lowercase()] = artist
        }
        mergedCatalog.forEach { song ->
            val primaryArtist = song.artist.substringBefore(",").substringBefore("&").trim()
            val key = primaryArtist.lowercase()
            if (primaryArtist.length >= 2 && key !in derivedArtistNames && !key.contains("unknown")) {
                derivedArtistNames[key] = ArtistProfile(
                    id = "auto_${key.replace(Regex("[^a-z0-9]+"), "_")}",
                    name = primaryArtist,
                    imageUrl = song.highResArtworkUrl.ifBlank { song.artworkUrl },
                    biography = if (song.genre.isNotBlank()) "${song.genre} artist on Kishanfy" else "Featured artist on Kishanfy",
                    genre = song.genre,
                    featured = likedArtistTokens.containsKey(key) || key in followedNames,
                    published = true,
                )
            }
        }
        val featuredArtists = derivedArtistNames.values
            .sortedByDescending { artist ->
                val k = artist.name.trim().lowercase()
                (if (artist.featured) 50 else 0) +
                    (if (k in followedNames) 30 else 0) +
                    (topHistoryArtists[k] ?: 0)
            }
            .take(18)

        // Merge curated Admin Albums + derived albums from catalog
        val derivedAlbums = LinkedHashMap<String, AlbumModel>()
        albums.filter { it.published }.forEach { alb ->
            derivedAlbums["${alb.title.lowercase()}::${alb.artistName.lowercase()}"] = alb
        }
        mergedCatalog.forEach { song ->
            val albumTitle = song.album.trim()
            if (albumTitle.length >= 2) {
                val primaryArtist = song.artist.substringBefore(",").trim()
                val key = "${albumTitle.lowercase()}::${primaryArtist.lowercase()}"
                if (key !in derivedAlbums) {
                    derivedAlbums[key] = AlbumModel(
                        id = "alb_${key.hashCode().toUInt()}",
                        title = albumTitle,
                        artistId = song.artistId,
                        artistName = primaryArtist.ifBlank { "Various Artists" },
                        artworkUrl = song.highResArtworkUrl.ifBlank { song.artworkUrl },
                        releaseDate = song.releaseYear,
                        genre = song.genre,
                        featured = false,
                        newRelease = song.releaseYear >= "2024",
                        published = true,
                    )
                }
            }
        }
        val allAlbums = derivedAlbums.values.toList()
        val featuredAlbums = allAlbums.sortedByDescending { if (it.featured) 1 else 0 }.take(16)
        val newReleases = allAlbums.sortedByDescending {
            (if (it.newRelease) 20 else 0) + (it.releaseDate.take(4).toIntOrNull() ?: 0)
        }.take(16)

        val recommendedPlaylists = publicPlaylists
            .sortedByDescending { (if (it.featured) 100L else 0L) + it.songCount }
            .take(16)

        return RecommendationSnapshot(
            personalizedSongs = personalized,
            continueListening = continueListening,
            trendingSongs = trending,
            featuredArtists = featuredArtists,
            featuredAlbums = featuredAlbums,
            newReleases = newReleases,
            recommendedPlaylists = recommendedPlaylists,
        )
    }

    fun flattenCatalogSongs(sections: List<HomeSection>): List<Song> =
        sections.flatMap { it.songs }.distinctBy { it.id }
}
