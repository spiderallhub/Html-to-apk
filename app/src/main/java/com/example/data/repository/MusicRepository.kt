package com.example.data.repository

import android.content.Context
import android.util.LruCache
import com.example.data.api.AudiusClient
import com.example.data.api.ItunesArtworkClient
import com.example.data.api.LrclibClient
import com.example.data.api.SaavnClient
import com.example.data.api.StreamCandidate
import com.example.data.api.YouTubeDataApiClient
import com.example.data.api.YouTubeSearchResult
import com.example.data.api.YouTubeTitleCleaner
import com.example.data.model.HomeSection
import com.example.data.model.LyricsResult
import com.example.data.model.MusicSource
import com.example.data.model.Song
import com.example.player.AudioCacheProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

data class SearchOutcome(
    val songs: List<Song> = emptyList(),
    val errorMessage: String? = null,
)

sealed interface YouTubeVideoLookupResult {
    data class Found(val videoIds: List<String>) : YouTubeVideoLookupResult
    data class Unavailable(val message: String) : YouTubeVideoLookupResult
}

class MusicRepository(
    private val youtubeApi: YouTubeDataApiClient = YouTubeDataApiClient(),
    private val saavn: SaavnClient = SaavnClient(),
    private val audius: AudiusClient = AudiusClient(),
    private val lrclib: LrclibClient = LrclibClient(),
    private val itunesArtwork: ItunesArtworkClient = ItunesArtworkClient(),
    private val localPrefs: LocalMusicPrefs? = null,
    private val appContext: Context? = null,
) {
    private data class CachedCandidates(val list: List<StreamCandidate>, val expiresAtMs: Long)
    private data class CategorySpec(
        val id: String,
        val title: String,
        val playlistQueries: List<String>,
        val fallbackSearchQueries: List<String>,
    )

    private val streamCache = LruCache<String, CachedCandidates>(48)
    private val lyricsCache = LruCache<String, LyricsResult>(32)
    private val youtubeVideoCache = LruCache<String, List<String>>(64)
    private val youtubeSearchCache = LruCache<String, List<Song>>(48)
    private val enrichedSongCache = LruCache<String, Song>(64)
    private val videoMapLock = Any()
    private val nonVideoYouTubeIds = HashSet<String>()
    private val persistedVideoMap: MutableMap<String, List<String>> =
        localPrefs?.loadVideoIdCache()?.toMutableMap() ?: mutableMapOf()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val catalogDispatcher = Dispatchers.IO.limitedParallelism(6)

    fun hasYouTubeApiKey(): Boolean = youtubeApi.hasValidApiKey()

    fun hasYouTubeSections(sections: List<HomeSection>): Boolean =
        sections.any { it.id.startsWith("yt_") }

    private val indianLanguages = setOf(
        "hindi", "punjabi", "tamil", "telugu", "malayalam", "kannada",
        "marathi", "bengali", "gujarati", "bhojpuri", "haryanvi", "urdu",
        "rajasthani", "assamese", "odia",
    )

    /**
     * Curated Indian playlists (no Top Charts), guaranteeing diverse non-duplicate songs
     * across each category and hourly/pull-to-refresh rotation.
     */
    private val fixedTopCategories = listOf(
        CategorySpec(
            id = "viral_india",
            title = "Viral 50 India",
            playlistQueries = listOf("Hindi Viral Hits", "Trending India", "Viral Reels Hindi"),
            fallbackSearchQueries = listOf("Trending Hindi 2025", "Viral Hindi", "Arijit Singh Hits"),
        ),
        CategorySpec(
            id = "bollywood_hits",
            title = "Bollywood Hits",
            playlistQueries = listOf("Bollywood Latest Hits", "Top Bollywood", "Hindi Film Hits"),
            fallbackSearchQueries = listOf("Bollywood Hits 2025", "Latest Hindi Songs", "Bollywood Romantic"),
        ),
    )

    private val englishPlaylistQueries = listOf(
        "English Top Hits",
        "International Pop Hits",
        "Today's Top Hits",
        "English Pop Hits",
    )

    private val englishFallbackQueries = listOf(
        "The Weeknd Billie Eilish Dua Lipa",
        "Sabrina Carpenter Bruno Mars Ed Sheeran",
        "Taylor Swift Coldplay Post Malone",
    )

    private val rotatingIndiaPool = listOf(
        CategorySpec(
            id = "punjabi_beats",
            title = "Punjabi & Desi Beats",
            playlistQueries = listOf("Punjabi Viral Hits", "Punjabi Pop", "Desi Hip Hop"),
            fallbackSearchQueries = listOf("Diljit Dosanjh", "Karan Aujla", "AP Dhillon"),
        ),
        CategorySpec(
            id = "romantic_india",
            title = "Romantic Melodies",
            playlistQueries = listOf("Hindi Romantic Hits", "Love Songs Hindi", "Bollywood Love"),
            fallbackSearchQueries = listOf("Arijit Singh Love", "Atif Aslam", "Shreya Ghoshal"),
        ),
        CategorySpec(
            id = "south_hits",
            title = "South Hits",
            playlistQueries = listOf("Tamil Trending", "Telugu Hits", "South Indian Hits"),
            fallbackSearchQueries = listOf("Anirudh Ravichander", "Thaman S", "AR Rahman"),
        ),
        CategorySpec(
            id = "evergreen_india",
            title = "90s & 2000s Evergreen",
            playlistQueries = listOf("90s Bollywood Hits", "2000s Hindi Hits", "Evergreen Hindi"),
            fallbackSearchQueries = listOf("KK Hits", "Sonu Nigam", "Kumar Sanu"),
        ),
        CategorySpec(
            id = "indie_sufi",
            title = "Indie & Sufi",
            playlistQueries = listOf("Hindi Indie", "Sufi Hits", "Coke Studio"),
            fallbackSearchQueries = listOf("Anuv Jain", "Prateek Kuhad", "Mohit Chauhan"),
        ),
        CategorySpec(
            id = "party_india",
            title = "Desi Party & Hip-Hop",
            playlistQueries = listOf("Bollywood Party", "Hindi Dance Hits", "Desi Club"),
            fallbackSearchQueries = listOf("Badshah", "Yo Yo Honey Singh", "Neha Kakkar"),
        ),
    )

    private val youtubeTrendingRegions = listOf(
        Triple("yt_trending_uk", "YouTube Global Pop", "GB"),
        Triple("yt_trending_ca", "YouTube Trending Hits", "CA"),
        Triple("yt_trending_au", "YouTube Top Charts", "AU"),
    )

    suspend fun loadCuratedHomeSections(rotationTick: Int): List<HomeSection> = coroutineScope {
        val offset = rotationTick % rotatingIndiaPool.size
        val rotatedIndia = (rotatingIndiaPool.drop(offset) + rotatingIndiaPool.take(offset)).take(5)

        val ytEnabled = youtubeApi.hasValidApiKey() && !youtubeApi.isQuotaCooldownActive()
        val ytGlobalDeferred = if (ytEnabled) {
            async(catalogDispatcher) {
                runCatching {
                    loadYouTubeTrendingSection("yt_trending_global", "YouTube Global Hits", "US", rotationTick)
                }.getOrNull()
            }
        } else {
            null
        }
        val ytCuratedDeferred = if (ytEnabled) {
            val (ytId, ytTitle, ytRegion) = youtubeTrendingRegions[rotationTick % youtubeTrendingRegions.size]
            async(catalogDispatcher) {
                runCatching {
                    loadYouTubeTrendingSection(ytId, ytTitle, ytRegion, rotationTick)
                }.getOrNull()
            }
        } else {
            null
        }

        val indiaTopDeferred = fixedTopCategories.map { spec ->
            async(catalogDispatcher) {
                runCatching { loadIndianCategory(spec, rotationTick) }.getOrNull()
            }
        }
        val englishDeferred = async(catalogDispatcher) {
            runCatching { loadEnglishCategory(rotationTick) }.getOrNull()
        }
        val indiaRotatedDeferred = rotatedIndia.map { spec ->
            async(catalogDispatcher) {
                runCatching { loadIndianCategory(spec, rotationTick) }.getOrNull()
            }
        }

        val ytGlobalSection = ytGlobalDeferred?.await()?.takeIf { it.songs.isNotEmpty() }
        val ytCuratedSection = ytCuratedDeferred?.await()?.takeIf { it.songs.isNotEmpty() }
        val topSections = indiaTopDeferred.awaitAll().filterNotNull().filter { it.songs.isNotEmpty() }
        val englishSection = englishDeferred.await()?.takeIf { it.songs.isNotEmpty() }
        val remainingSections = indiaRotatedDeferred.awaitAll().filterNotNull().filter { it.songs.isNotEmpty() }

        val assembled = buildList {
            addAll(topSections)
            if (ytCuratedSection != null) add(ytCuratedSection)
            if (englishSection != null) add(englishSection)
            if (ytGlobalSection != null) add(ytGlobalSection)
            addAll(remainingSections)
        }

        if (assembled.size >= 2) {
            assembled.distinctBy { it.id }
        } else {
            // Resilient open-catalog fallback if primary catalog endpoints are geo-blocked or quota-limited
            val fallbackAudius = loadAudiusFallbackSections(rotationTick)
            (assembled + fallbackAudius).distinctBy { it.id }
        }
    }

    private suspend fun loadAudiusFallbackSections(rotationTick: Int): List<HomeSection> = coroutineScope {
        val specs = listOf(
            Triple("audius_trending", "Trending Now", null to ""),
            Triple("audius_pop", "Global Pop Hits", "Pop" to "pop hits"),
            Triple("audius_chill", "Chill & Lo-Fi", "Lo-Fi" to "lofi chill"),
            Triple("audius_desi", "Desi & Indie Vibes", null to "hindi bollywood punjabi"),
            Triple("audius_electronic", "Dance & Electronic", "Electronic" to "dance remix"),
        )
        specs.map { (id, title, genreAndQuery) ->
            async(catalogDispatcher) {
                runCatching {
                    val (genre, searchQuery) = genreAndQuery
                    val tracks = if (searchQuery.isNotBlank() && genre == null) {
                        audius.searchTracks(searchQuery, limit = 16)
                    } else {
                        val byGenre = audius.getTrendingTracks(genre = genre, limit = 16)
                        if (byGenre.isNotEmpty() || searchQuery.isBlank()) {
                            byGenre
                        } else {
                            audius.searchTracks(searchQuery, limit = 16)
                        }
                    }
                    val unique = deduplicateByBaseTitle(tracks, limit = 14)
                    HomeSection(id = id, title = title, songs = rotateList(unique, rotationTick))
                }.getOrNull()
            }
        }.awaitAll().filterNotNull().filter { it.songs.isNotEmpty() }
    }

    private suspend fun loadYouTubeTrendingSection(
        id: String,
        title: String,
        regionCode: String,
        rotationTick: Int,
    ): HomeSection {
        val result = youtubeApi.fetchTrendingMusicVideos(regionCode = regionCode, limit = 18)
        val rawSongs = (result as? YouTubeSearchResult.Success)?.songs.orEmpty()
        if (rawSongs.isEmpty()) return HomeSection(id = id, title = title, songs = emptyList())
        indexYouTubeSongs(rawSongs)
        val unique = deduplicateByBaseTitle(rawSongs, limit = 16)
        val enriched = enrichYouTubeSongs(unique, timeoutMs = 4500L, maxToEnrich = 16)
        return HomeSection(
            id = id,
            title = title,
            songs = rotateList(enriched, rotationTick),
        )
    }

    private suspend fun loadIndianCategory(spec: CategorySpec, rotationTick: Int): HomeSection {
        val playlistQuery = spec.playlistQueries[rotationTick % spec.playlistQueries.size]
        val searchQuery = spec.fallbackSearchQueries[rotationTick % spec.fallbackSearchQueries.size]

        // Primary: diverse curated Indian playlists (prevents repeating clones like 10x Apna Bana Le)
        val playlistSongs = saavn.searchPlaylistSongs(playlistQuery, maxSongs = 18)
            .filter { it.language.isBlank() || it.language in indianLanguages }

        val saavnPool = if (playlistSongs.size >= 8) {
            playlistSongs
        } else {
            val searchSongs = saavn.searchSongs(searchQuery, limit = 18)
                .filter { it.language.isBlank() || it.language in indianLanguages }
            playlistSongs + searchSongs
        }

        val candidatePool = if (saavnPool.isNotEmpty()) {
            saavnPool
        } else {
            audius.searchTracks(searchQuery, limit = 14)
        }

        val uniqueSongs = deduplicateByBaseTitle(candidatePool, limit = 14)

        return HomeSection(
            id = spec.id,
            title = spec.title,
            songs = rotateList(uniqueSongs, rotationTick),
        )
    }

    private suspend fun loadEnglishCategory(rotationTick: Int): HomeSection {
        val playlistQuery = englishPlaylistQueries[rotationTick % englishPlaylistQueries.size]
        val playlistEnglish = saavn.searchPlaylistSongs(playlistQuery, maxSongs = 24)
            .filter { it.language == "english" }

        val saavnPool = if (playlistEnglish.size >= 8) {
            playlistEnglish
        } else {
            val fallbackQuery = englishFallbackQueries[rotationTick % englishFallbackQueries.size]
            val saavnFallback = saavn.searchSongs(fallbackQuery, limit = 16)
                .filter { it.language == "english" }
            playlistEnglish + saavnFallback
        }

        val candidatePool = if (saavnPool.isNotEmpty()) {
            saavnPool
        } else {
            audius.getTrendingTracks(genre = "Pop", limit = 16)
                .ifEmpty { audius.getTrendingTracks(limit = 16) }
        }

        val unique = deduplicateByBaseTitle(candidatePool, limit = 14)
        return HomeSection(
            id = "english_hits",
            title = "English Hits",
            songs = rotateList(unique, rotationTick),
        )
    }

    private fun rotateList(songs: List<Song>, tick: Int): List<Song> {
        if (songs.size <= 3) return songs
        val shift = (tick * 3) % songs.size
        return songs.drop(shift) + songs.take(shift)
    }

    fun getCachedYouTubeSearch(query: String): List<Song>? {
        val key = normalizeSearchText(query)
        if (key.isBlank()) return null
        return youtubeSearchCache.get(key)
    }

    /**
     * Instant zero-quota catalog search returning up to 35 rich tracks while typing.
     */
    suspend fun searchFastCatalog(query: String): List<Song> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val saavnList = saavn.smartSearchSongs(trimmed, limit = 30)
        val openCatalog = if (saavnList.size < 6) {
            audius.searchTracks(trimmed, limit = 16)
        } else {
            emptyList()
        }
        val combined = saavnList + openCatalog
        val cachedYt = getCachedYouTubeSearch(trimmed).orEmpty()
        return if (cachedYt.isNotEmpty()) {
            combineStableSearchResults(trimmed, combined, cachedYt, limit = 40)
        } else {
            deduplicateSearchResults(combined, limit = 35)
        }
    }

    /**
     * Merges instant catalog songs with cached or official YouTube Data API v3 results without
     * shifting already-visible matching catalog results out of view after the initial render.
     */
    suspend fun mergeYouTubeSearch(
        query: String,
        catalogSongs: List<Song>,
    ): SearchOutcome = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@coroutineScope SearchOutcome()

        val cacheKey = normalizeSearchText(trimmed)
        val cachedYt = youtubeSearchCache.get(cacheKey)
        if (cachedYt != null) {
            val enrichedYt = enrichYouTubeSongs(cachedYt, timeoutMs = 2400L, maxToEnrich = 8)
            val merged = combineStableSearchResults(trimmed, catalogSongs, enrichedYt, limit = 40)
            return@coroutineScope SearchOutcome(songs = merged, errorMessage = null)
        }

        val effectiveCatalog = if (catalogSongs.isNotEmpty()) {
            catalogSongs
        } else {
            saavn.smartSearchSongs(trimmed, limit = 30)
        }

        when (val ytResult = youtubeApi.searchMusicWithFallback(trimmed, limit = 18)) {
            is YouTubeSearchResult.Success -> {
                if (ytResult.songs.isNotEmpty()) {
                    indexYouTubeSongs(ytResult.songs)
                    youtubeSearchCache.put(cacheKey, ytResult.songs)
                }
                val enrichedYt = if (ytResult.songs.isNotEmpty()) {
                    enrichYouTubeSongs(ytResult.songs, timeoutMs = 2400L, maxToEnrich = 8)
                } else {
                    emptyList()
                }
                val combined = if (enrichedYt.isNotEmpty()) {
                    combineStableSearchResults(trimmed, effectiveCatalog, enrichedYt, limit = 40)
                } else {
                    deduplicateSearchResults(effectiveCatalog, limit = 35)
                }
                SearchOutcome(songs = combined, errorMessage = null)
            }
            is YouTubeSearchResult.Error -> {
                SearchOutcome(
                    songs = deduplicateSearchResults(effectiveCatalog, limit = 35),
                    errorMessage = if (effectiveCatalog.isNotEmpty()) null else ytResult.message,
                )
            }
        }
    }

    /**
     * Global search powered by YouTube + JioSaavn/Audius catalog.
     */
    suspend fun searchGlobalSongs(query: String): List<Song> = searchWithStatus(query).songs

    suspend fun searchWithStatus(query: String): SearchOutcome = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@coroutineScope SearchOutcome()

        val cacheKey = normalizeSearchText(trimmed)
        val cachedYt = youtubeSearchCache.get(cacheKey)
        val saavnDeferred = async { saavn.smartSearchSongs(trimmed, limit = 30) }
        val audiusDeferred = async { audius.searchTracks(trimmed, limit = 15) }

        if (cachedYt != null) {
            val saavnList = saavnDeferred.await()
            val catalogPool = if (saavnList.size >= 6) saavnList else (saavnList + audiusDeferred.await())
            val enrichedYt = enrichYouTubeSongs(cachedYt, timeoutMs = 2400L, maxToEnrich = 8)
            val combined = combineStableSearchResults(trimmed, catalogPool, enrichedYt, limit = 40)
            return@coroutineScope SearchOutcome(songs = combined, errorMessage = null)
        }

        val ytDeferred = async { youtubeApi.searchMusicWithFallback(trimmed, limit = 18) }
        val ytResult = ytDeferred.await()
        val saavnList = saavnDeferred.await()
        val catalogPool = if (saavnList.size >= 6) saavnList else (saavnList + audiusDeferred.await())

        when (ytResult) {
            is YouTubeSearchResult.Success -> {
                if (ytResult.songs.isNotEmpty()) {
                    indexYouTubeSongs(ytResult.songs)
                    youtubeSearchCache.put(cacheKey, ytResult.songs)
                }
                val enrichedYt = if (ytResult.songs.isNotEmpty()) {
                    enrichYouTubeSongs(ytResult.songs, timeoutMs = 2400L, maxToEnrich = 8)
                } else {
                    emptyList()
                }
                val combined = if (enrichedYt.isNotEmpty()) {
                    combineStableSearchResults(trimmed, catalogPool, enrichedYt, limit = 40)
                } else {
                    deduplicateSearchResults(catalogPool, limit = 35)
                }
                SearchOutcome(songs = combined, errorMessage = null)
            }
            is YouTubeSearchResult.Error -> {
                val safeList = deduplicateSearchResults(catalogPool, limit = 35)
                SearchOutcome(
                    songs = safeList,
                    errorMessage = if (safeList.isNotEmpty()) null else ytResult.message,
                )
            }
        }
    }

    fun hasStrongCatalogMatch(query: String, songs: List<Song>): Boolean {
        return songs.size >= 4 && songs.any { relevanceScore(query, it) >= 65 }
    }

    internal fun combineStableSearchResults(
        query: String,
        catalogSongs: List<Song>,
        youtubeSongs: List<Song>,
        limit: Int = 40,
    ): List<Song> {
        val hasStrongCatalog = catalogSongs.any { relevanceScore(query, it) >= 65 }
        val ordered = if (hasStrongCatalog || catalogSongs.size >= 4) {
            catalogSongs + youtubeSongs
        } else {
            youtubeSongs + catalogSongs
        }
        return deduplicateSearchResults(ordered, limit = limit)
    }

    private fun relevanceScore(query: String, song: Song): Int {
        val q = normalizeSearchText(query)
        if (q.isBlank()) return 0
        val compactQ = q.replace(" ", "")
        val tokens = q.split(" ").filter { it.length >= 2 }
        val title = normalizeSearchText(song.title)
        val compactTitle = title.replace(" ", "")
        val artist = normalizeSearchText(song.artist)
        val combined = "$title $artist"

        return when {
            title == q || (compactQ.length >= 4 && compactTitle == compactQ) -> 120
            title.startsWith(q) || (compactQ.length >= 4 && compactTitle.startsWith(compactQ)) -> 95
            title.contains(q) || (compactQ.length >= 4 && compactTitle.contains(compactQ)) -> 80
            tokens.isNotEmpty() && tokens.all { title.contains(it) } -> 65
            tokens.isNotEmpty() && tokens.all { combined.contains(it) } -> 45
            tokens.any { t -> title.contains(t) || artist.contains(t) } -> 20
            tokens.any { t ->
                t.length >= 4 && (title.contains(t.take(3)) || artist.contains(t.take(3)))
            } -> 8
            else -> 0
        }
    }

    private fun deduplicateByBaseTitle(songs: List<Song>, limit: Int): List<Song> {
        val seen = HashSet<String>()
        val result = ArrayList<Song>(limit)
        for (song in songs) {
            val baseTitle = normalizeBaseTitle(song.title)
            if (baseTitle.isBlank()) continue
            if (seen.add(baseTitle)) {
                result.add(song)
                if (result.size >= limit) break
            }
        }
        return result
    }

    internal fun deduplicateSearchResults(songs: List<Song>, limit: Int = 40): List<Song> {
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        val result = ArrayList<Song>(minOf(songs.size, limit))
        for (song in songs) {
            if (!seenIds.add(song.id)) continue
            val variantTitle = normalizeTitlePreservingVersion(song.title)
            val firstArtist = normalizeSearchText(song.artist).substringBefore(" ")
            val key = "$variantTitle|$firstArtist"
            if (seenKeys.add(key)) {
                result.add(song)
                if (result.size >= limit) break
            }
        }
        return result
    }

    private fun normalizeTitlePreservingVersion(input: String): String {
        return input
            .substringBefore("|")
            .replace(
                Regex(
                    """[\(\[]\s*(?:official\s*(?:video|audio|music\s*video)?|full\s*(?:song|video|audio)|lyrical|lyrics|4k|hd|video\s*song|audio\s*song)\s*[\)\]]""",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .lowercase()
            .replace(Regex("""[^a-z0-9\p{L}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun normalizeBaseTitle(input: String): String {
        return input
            .replace(Regex("""\s*\(.*?\)"""), "")
            .replace(Regex("""\s*\[.*?\]"""), "")
            .replace(Regex("""\s*-\s*(?:from|lofi|slowed|reverb|remix|unplugged|acoustic|version).*$""", RegexOption.IGNORE_CASE), "")
            .lowercase()
            .replace(Regex("""[^a-z0-9\p{L}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun normalizeSearchText(input: String): String {
        return input
            .lowercase()
            .replace(Regex("""[^\p{L}0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun findLocalOfflineCandidate(songId: String): StreamCandidate? {
        val record = localPrefs?.loadDownloadedSongs()?.firstOrNull { it.song.id == songId } ?: return null
        val path = record.localAudioPath
        if (path.isBlank()) return null
        val reachable = appContext?.let { SongDownloader.isPlayableUriReachable(it, path) } ?: true
        if (!reachable) return null
        return StreamCandidate(SongDownloader.toPlayableUriString(path))
    }

    suspend fun resolveDownloadableAudioCandidates(song: Song): List<StreamCandidate> {
        val list = if (song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) {
            findOnlineCoverAudioCandidates(song)
        } else {
            resolveOnlineStreamCandidates(song)
        }
        return list.filter { !it.url.startsWith("file://") && !it.url.startsWith("content://") }
    }

    /**
     * Resolves an ordered list of playable stream candidates for direct audio catalog items.
     * Prioritizes offline downloaded audio files when available.
     */
    suspend fun resolveStreamCandidates(song: Song): List<StreamCandidate> {
        val local = findLocalOfflineCandidate(song.id)
        if (song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) {
            return listOfNotNull(local)
        }
        val online = resolveOnlineStreamCandidates(song)
        return (listOfNotNull(local) + online).distinctBy { it.url }
    }

    private suspend fun resolveOnlineStreamCandidates(song: Song): List<StreamCandidate> {
        val now = System.currentTimeMillis()
        streamCache.get(song.id)?.let { cached ->
            if (cached.expiresAtMs > now && cached.list.isNotEmpty()) {
                cached.list.forEach { AudioCacheProvider.registerStreamUserAgent(it.url, it.userAgent) }
                return cached.list
            }
        }

        val candidates = mutableListOf<StreamCandidate>()
        if (!song.directStreamUrl.isNullOrBlank()) {
            addSaavnQualityFallbacks(candidates, song.directStreamUrl)
        }

        if (candidates.isEmpty()) {
            saavn.findMatchingStreamUrl(song.title, song.artist)?.let {
                addSaavnQualityFallbacks(candidates, it)
            }
        }
        if (candidates.isEmpty()) {
            audius.findMatchingStreamUrl(song.title, song.artist)?.let {
                candidates.add(StreamCandidate(it))
            }
        }

        val unique = candidates
            .mapNotNull { cand ->
                AudioCacheProvider.sanitizePlayableUrl(cand.url)?.let { cand.copy(url = it) }
            }
            .distinctBy { it.url }
        if (unique.isNotEmpty()) {
            unique.forEach { AudioCacheProvider.registerStreamUserAgent(it.url, it.userAgent) }
            streamCache.put(song.id, CachedCandidates(unique, now + 90 * 60 * 1000L))
        }
        return unique
    }

    /**
     * Enriches a single YouTube track with genuine 1:1 square Album Cover Art (via JioSaavn or iTunes)
     * and pre-caches its licensed audio stream when available, keeping the YouTube video ID intact.
     */
    suspend fun enrichYouTubeSong(song: Song): Song {
        if (song.source != MusicSource.YOUTUBE && song.source != MusicSource.YOUTUBE_MUSIC) {
            return song
        }
        enrichedSongCache.get(song.id)?.let { return it }

        val saavnMatch = saavn.findMatchingSong(song.title, song.artist, song.durationMs)
        val upgraded = if (saavnMatch != null) {
            if (!saavnMatch.directStreamUrl.isNullOrBlank()) {
                val list = mutableListOf<StreamCandidate>()
                addSaavnQualityFallbacks(list, saavnMatch.directStreamUrl)
                val unique = list.distinctBy { it.url }
                if (unique.isNotEmpty()) {
                    unique.forEach { AudioCacheProvider.registerStreamUserAgent(it.url, it.userAgent) }
                    streamCache.put(song.id, CachedCandidates(unique, System.currentTimeMillis() + 90 * 60 * 1000L))
                }
            }
            val cleanArtist = if (YouTubeTitleCleaner.isRecordLabelChannel(song.artist)) {
                saavnMatch.artist.ifBlank { song.artist }
            } else {
                song.artist
            }
            song.copy(
                title = saavnMatch.title.ifBlank { song.title },
                artist = cleanArtist,
                artworkUrl = saavnMatch.artworkUrl.ifBlank { song.artworkUrl },
                highResArtworkUrl = saavnMatch.highResArtworkUrl.ifBlank { saavnMatch.artworkUrl }.ifBlank { song.highResArtworkUrl },
                album = saavnMatch.album.ifBlank { song.album },
                durationMs = if (song.durationMs > 0L) song.durationMs else saavnMatch.durationMs,
            )
        } else {
            val itunesArt = itunesArtwork.findAlbumArtwork(song.title, song.artist)
            if (!itunesArt.isNullOrBlank()) {
                song.copy(artworkUrl = itunesArt, highResArtworkUrl = itunesArt)
            } else {
                song
            }
        }
        enrichedSongCache.put(song.id, upgraded)
        return upgraded
    }

    suspend fun enrichYouTubeSongs(
        songs: List<Song>,
        timeoutMs: Long = 2600L,
        maxToEnrich: Int = 10,
    ): List<Song> = coroutineScope {
        if (songs.isEmpty()) return@coroutineScope songs
        val ytTargets = songs
            .filter { (it.source == MusicSource.YOUTUBE || it.source == MusicSource.YOUTUBE_MUSIC) && enrichedSongCache.get(it.id) == null }
            .take(maxToEnrich)
            .map { it.id }
            .toSet()

        if (ytTargets.isEmpty()) {
            return@coroutineScope songs.map { enrichedSongCache.get(it.id) ?: it }
        }

        val resolvedMap = mutableMapOf<String, Song>()
        withTimeoutOrNull(timeoutMs) {
            songs.filter { it.id in ytTargets }.map { target ->
                async(catalogDispatcher) {
                    val enriched = runCatching { enrichYouTubeSong(target) }.getOrDefault(target)
                    target.id to enriched
                }
            }.awaitAll().forEach { (id, updated) ->
                resolvedMap[id] = updated
            }
        }

        songs.map { song ->
            resolvedMap[song.id] ?: enrichedSongCache.get(song.id) ?: song
        }
    }

    /**
     * Resolves Cover Art audio candidates for any track from offline downloads first,
     * then licensed audio catalogs (Saavn/Audius).
     */
    suspend fun findCoverAudioCandidates(song: Song): List<StreamCandidate> {
        val local = findLocalOfflineCandidate(song.id)
        if (song.source != MusicSource.YOUTUBE && song.source != MusicSource.YOUTUBE_MUSIC) {
            return resolveStreamCandidates(song)
        }
        val online = findOnlineCoverAudioCandidates(song)
        return (listOfNotNull(local) + online).distinctBy { it.url }
    }

    private suspend fun findOnlineCoverAudioCandidates(song: Song): List<StreamCandidate> {
        val now = System.currentTimeMillis()
        streamCache.get(song.id)?.let { cached ->
            if (cached.expiresAtMs > now && cached.list.isNotEmpty()) {
                cached.list.forEach { AudioCacheProvider.registerStreamUserAgent(it.url, it.userAgent) }
                return cached.list
            }
        }

        val candidates = mutableListOf<StreamCandidate>()
        saavn.findMatchingSong(song.title, song.artist, song.durationMs)?.let { matched ->
            if (!matched.directStreamUrl.isNullOrBlank()) {
                addSaavnQualityFallbacks(candidates, matched.directStreamUrl)
                val squareArt = matched.highResArtworkUrl.ifBlank { matched.artworkUrl }
                val cleanArtist = if (YouTubeTitleCleaner.isRecordLabelChannel(song.artist)) {
                    matched.artist.ifBlank { song.artist }
                } else {
                    song.artist
                }
                if (squareArt.isNotBlank()) {
                    enrichedSongCache.put(
                        song.id,
                        song.copy(
                            title = matched.title.ifBlank { song.title },
                            artist = cleanArtist,
                            artworkUrl = matched.artworkUrl.ifBlank { squareArt },
                            highResArtworkUrl = squareArt,
                            album = matched.album.ifBlank { song.album },
                        ),
                    )
                }
            }
        }
        if (candidates.isEmpty()) {
            val audiusQueries = buildList {
                add(song.title)
                YouTubeTitleCleaner.extractCandidateTitles(song.title).forEach { add(it) }
            }.distinct().take(3)
            val queryArtist = if (YouTubeTitleCleaner.isRecordLabelChannel(song.artist)) "" else song.artist
            for (q in audiusQueries) {
                val url = audius.findMatchingStreamUrl(q, queryArtist)
                if (!url.isNullOrBlank()) {
                    candidates.add(StreamCandidate(url))
                    break
                }
            }
        }

        val unique = candidates
            .mapNotNull { cand ->
                AudioCacheProvider.sanitizePlayableUrl(cand.url)?.let { cand.copy(url = it) }
            }
            .distinctBy { it.url }
        if (unique.isNotEmpty()) {
            unique.forEach { AudioCacheProvider.registerStreamUserAgent(it.url, it.userAgent) }
            streamCache.put(song.id, CachedCandidates(unique, now + 90 * 60 * 1000L))
        }
        return unique
    }

    fun isYouTubeNonVideoUpload(song: Song): Boolean {
        if (song.source != MusicSource.YOUTUBE && song.source != MusicSource.YOUTUBE_MUSIC) return false
        val trackedAsNonVideo = synchronized(videoMapLock) { song.id in nonVideoYouTubeIds }
        return trackedAsNonVideo ||
            YouTubeTitleCleaner.isTopicChannel(song.artist) ||
            YouTubeDataApiClient.isNonVideoMusicUpload(song.title)
    }

    /**
     * Resolves playable embeddable YouTube video IDs via zero-quota persistent index first,
     * falling back to official YouTube Data API v3 (and public MV fallback) on cache miss.
     */
    suspend fun findYouTubeVideoCandidates(
        song: Song,
        strictOfficialOnly: Boolean = true,
    ): YouTubeVideoLookupResult {
        val isRawAudioOrLyricYt = isYouTubeNonVideoUpload(song)
        if ((song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) && !isRawAudioOrLyricYt) {
            val cachedAlts = getCachedVideoIdsForSong(song)
            return YouTubeVideoLookupResult.Found((listOf(song.id) + cachedAlts).distinct())
        }

        val excludedSelfId = if (isRawAudioOrLyricYt) song.id else null
        getCachedVideoIdsForSong(song, excludeId = excludedSelfId).takeIf { it.isNotEmpty() }?.let { cached ->
            return YouTubeVideoLookupResult.Found(cached)
        }

        val rawPrimaryArtist = song.artist.substringBefore(",").substringBefore("&").trim()
        val cleanArtist = YouTubeTitleCleaner.cleanChannelArtist(rawPrimaryArtist).let { candidate ->
            if (YouTubeTitleCleaner.isRecordLabelChannel(candidate) || YouTubeTitleCleaner.isTopicChannel(candidate)) {
                ""
            } else {
                candidate
            }
        }
        val cleanTitle = YouTubeTitleCleaner.extractPrimaryTitle(song.title)
            .ifBlank { song.title.substringBefore("(").substringBefore("[").trim() }
        val cleanAlbum = extractCleanAlbum(song.album, song.title)
        val queryParts = buildList {
            if (cleanTitle.isNotBlank()) add(cleanTitle)
            if (cleanAlbum.isNotBlank() &&
                !cleanAlbum.equals(cleanTitle, ignoreCase = true) &&
                !cleanTitle.contains(cleanAlbum, ignoreCase = true)
            ) {
                add(cleanAlbum)
            } else if (cleanArtist.isNotBlank()) {
                add(cleanArtist)
            }
            add("official music video")
        }
        val query = queryParts.joinToString(" ").trim()
        val primaryResult = youtubeApi.searchSongs(
            query = query,
            limit = 8,
            isMusicVideoLookup = true,
            targetDurationMs = song.durationMs,
            targetTitle = song.title,
            targetArtist = cleanArtist,
            targetAlbum = cleanAlbum,
            targetYear = song.releaseYear,
        )
        return when (primaryResult) {
            is YouTubeSearchResult.Success -> {
                val primarySongs = primaryResult.songs.filter { it.id.isNotBlank() && it.id != excludedSelfId }
                val topPrimaryScore = primarySongs.maxOfOrNull {
                    YouTubeDataApiClient.scoreMusicVideoCandidate(
                        song = it,
                        targetDurationMs = song.durationMs,
                        targetTitle = song.title,
                        targetArtist = cleanArtist,
                        targetAlbum = cleanAlbum,
                        targetYear = song.releaseYear,
                    )
                } ?: Int.MIN_VALUE

                val fallbackQuery = when {
                    cleanArtist.isNotBlank() && !query.contains(cleanArtist, ignoreCase = true) -> {
                        "$cleanTitle $cleanArtist official video song -lyrics".trim()
                    }
                    cleanAlbum.isNotBlank() && !cleanAlbum.equals(cleanTitle, ignoreCase = true) -> {
                        "$cleanTitle $cleanAlbum full video song -lyrics".trim()
                    }
                    else -> "$cleanTitle full video song -lyrics".trim()
                }
                val needsSecondary = primarySongs.isEmpty() || topPrimaryScore < 110
                val secondarySongs = if (needsSecondary &&
                    fallbackQuery.length >= 3 &&
                    !fallbackQuery.equals(query, ignoreCase = true)
                ) {
                    val sec = youtubeApi.searchSongs(
                        query = fallbackQuery,
                        limit = 8,
                        isMusicVideoLookup = true,
                        targetDurationMs = song.durationMs,
                        targetTitle = song.title,
                        targetArtist = cleanArtist,
                        targetAlbum = cleanAlbum,
                        targetYear = song.releaseYear,
                    )
                    (sec as? YouTubeSearchResult.Success)?.songs
                        ?.filter { it.id.isNotBlank() && it.id != excludedSelfId }
                        .orEmpty()
                } else {
                    emptyList()
                }

                val combined = (primarySongs + secondarySongs).distinctBy { it.id }
                val officialFiltered = if (strictOfficialOnly) {
                    combined.filterNot {
                        YouTubeDataApiClient.isNonVideoMusicUpload(it.title) ||
                            YouTubeTitleCleaner.isTopicChannel(it.artist)
                    }
                } else {
                    combined
                }
                val rankedPool = officialFiltered.ifEmpty {
                    if (strictOfficialOnly) emptyList() else combined
                }
                val mergedSongs = rankedPool
                    .sortedByDescending {
                        YouTubeDataApiClient.scoreMusicVideoCandidate(
                            song = it,
                            targetDurationMs = song.durationMs,
                            targetTitle = song.title,
                            targetArtist = cleanArtist,
                            targetAlbum = cleanAlbum,
                            targetYear = song.releaseYear,
                        )
                    }
                if (mergedSongs.isNotEmpty()) {
                    indexYouTubeSongs(mergedSongs)
                }
                val ids = mergedSongs.map { it.id }.distinct()
                when {
                    ids.isNotEmpty() -> {
                        recordSongVideoIds(song, ids)
                        YouTubeVideoLookupResult.Found(ids)
                    }
                    !strictOfficialOnly && isRawAudioOrLyricYt && song.id.isNotBlank() -> {
                        YouTubeVideoLookupResult.Found(listOf(song.id))
                    }
                    else -> {
                        YouTubeVideoLookupResult.Unavailable("No official music video found for ${song.title}")
                    }
                }
            }
            is YouTubeSearchResult.Error -> {
                if (!strictOfficialOnly && isRawAudioOrLyricYt && song.id.isNotBlank()) {
                    YouTubeVideoLookupResult.Found(listOf(song.id))
                } else {
                    val msg = if (primaryResult.isQuotaExceeded) {
                        "YouTube daily quota limit reached. Playing song audio."
                    } else {
                        primaryResult.message
                    }
                    YouTubeVideoLookupResult.Unavailable(msg)
                }
            }
        }
    }

    suspend fun searchBackupYouTubeVideos(song: Song, excludeVideoId: String): List<String> {
        val cleanTitle = YouTubeTitleCleaner.extractPrimaryTitle(song.title)
            .ifBlank { song.title.substringBefore("(").substringBefore("[").trim() }
        if (cleanTitle.isBlank()) return emptyList()
        val cleanArtist = YouTubeTitleCleaner.cleanChannelArtist(song.artist.substringBefore(",").substringBefore("&")).let {
            if (YouTubeTitleCleaner.isRecordLabelChannel(it) || YouTubeTitleCleaner.isTopicChannel(it)) "" else it
        }
        val cleanAlbum = extractCleanAlbum(song.album, song.title)
        val fallbackQuery = if (cleanAlbum.isNotBlank() && !cleanAlbum.equals(cleanTitle, ignoreCase = true)) {
            "$cleanTitle $cleanAlbum".trim()
        } else {
            cleanTitle
        }
        val res = youtubeApi.searchSongs(
            query = fallbackQuery,
            limit = 8,
            isMusicVideoLookup = true,
            targetDurationMs = song.durationMs,
            targetTitle = song.title,
            targetArtist = cleanArtist,
            targetAlbum = cleanAlbum,
            targetYear = song.releaseYear,
        )
        val ids = (res as? YouTubeSearchResult.Success)?.songs
            ?.map { it.id }
            ?.filter { it.isNotBlank() && it != excludeVideoId }
            ?.distinct()
            .orEmpty()
        if (ids.isNotEmpty()) {
            recordSongVideoIds(song, ids)
        }
        return ids
    }

    fun indexYouTubeSongs(songs: List<Song>) {
        val ytSongs = songs.filter {
            (it.source == MusicSource.YOUTUBE || it.source == MusicSource.YOUTUBE_MUSIC) && it.id.isNotBlank()
        }
        if (ytSongs.isEmpty()) return
        synchronized(videoMapLock) {
            var changed = false
            for (ytSong in ytSongs) {
                val isNonVideo = YouTubeTitleCleaner.isTopicChannel(ytSong.artist) ||
                    YouTubeDataApiClient.isNonVideoMusicUpload(ytSong.title)
                if (isNonVideo) {
                    nonVideoYouTubeIds.add(ytSong.id)
                    continue
                }
                val existing = persistedVideoMap[ytSong.id].orEmpty()
                if (!existing.contains(ytSong.id)) {
                    persistedVideoMap[ytSong.id] = (listOf(ytSong.id) + existing).distinct().take(4)
                    changed = true
                }
                val mvScore = YouTubeDataApiClient.scoreMusicVideoCandidate(ytSong, ytSong.durationMs)
                if (mvScore >= 45) {
                    val cleanAlbum = extractCleanAlbum(ytSong.album, ytSong.title)
                    val seqMarkers = YouTubeDataApiClient.extractSequelMarkers("${ytSong.title} $cleanAlbum")
                    if (cleanAlbum.isBlank() && seqMarkers.isEmpty()) {
                        val genericKey = genericTitleCacheKey(ytSong.title)
                        if (genericKey != null) {
                            val byTitle = persistedVideoMap[genericKey].orEmpty()
                            if (!byTitle.contains(ytSong.id)) {
                                persistedVideoMap[genericKey] = (listOf(ytSong.id) + byTitle).distinct().take(4)
                                changed = true
                            }
                        }
                    }
                    videoTitleCacheKey(ytSong)?.let { specificKey ->
                        val bySpecific = persistedVideoMap[specificKey].orEmpty()
                        if (!bySpecific.contains(ytSong.id)) {
                            persistedVideoMap[specificKey] = (listOf(ytSong.id) + bySpecific).distinct().take(4)
                            changed = true
                        }
                    }
                }
            }
            if (changed) {
                localPrefs?.saveVideoIdCache(persistedVideoMap)
            }
        }
    }

    private fun recordSongVideoIds(song: Song, ids: List<String>) {
        if (ids.isEmpty()) return
        val topIds = ids.distinct().take(4)
        youtubeVideoCache.put(song.id, topIds)
        synchronized(videoMapLock) {
            persistedVideoMap[song.id] = topIds
            videoTitleCacheKey(song)?.let { titleKey ->
                persistedVideoMap[titleKey] = topIds
            }
            localPrefs?.saveVideoIdCache(persistedVideoMap)
        }
    }

    private fun getCachedVideoIdsForSong(song: Song, excludeId: String? = null): List<String> {
        val filterIds: (List<String>) -> List<String> = { raw ->
            if (excludeId.isNullOrBlank()) raw else raw.filter { it != excludeId }
        }
        youtubeVideoCache.get(song.id)?.let(filterIds)?.takeIf { it.isNotEmpty() }?.let { return it }
        synchronized(videoMapLock) {
            persistedVideoMap[song.id]?.let(filterIds)?.takeIf { it.isNotEmpty() }?.let { ids ->
                youtubeVideoCache.put(song.id, ids)
                return ids
            }
            videoTitleCacheKey(song)?.let { specificKey ->
                persistedVideoMap[specificKey]?.let(filterIds)?.takeIf { it.isNotEmpty() }?.let { ids ->
                    youtubeVideoCache.put(song.id, ids)
                    return ids
                }
            }
            val cleanAlbum = extractCleanAlbum(song.album, song.title)
            val hasSequels = YouTubeDataApiClient.extractSequelMarkers("${song.title} $cleanAlbum").isNotEmpty()
            if (cleanAlbum.isBlank() && !hasSequels && song.releaseYear.isBlank()) {
                genericTitleCacheKey(song.title)?.let { genericKey ->
                    persistedVideoMap[genericKey]?.let(filterIds)?.takeIf { it.isNotEmpty() }?.let { ids ->
                        youtubeVideoCache.put(song.id, ids)
                        return ids
                    }
                }
            }
        }
        return emptyList()
    }

    private fun extractCleanAlbum(rawAlbum: String, rawTitle: String): String {
        val fromTitle = Regex("""\(\s*From\s+["']?([^"')]+)["']?\s*\)""", RegexOption.IGNORE_CASE)
            .find(rawTitle)?.groupValues?.getOrNull(1).orEmpty()
        val base = rawAlbum.ifBlank { fromTitle }
        return base
            .replace(Regex("""\(\s*(?:Original\s*Motion\s*Picture\s*Soundtrack|OST|Deluxe|Soundtrack)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\s*(?:Original\s*Motion\s*Picture\s*Soundtrack|OST)[^\]]*\]""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun genericTitleCacheKey(rawTitle: String): String? {
        val primary = YouTubeTitleCleaner.extractPrimaryTitle(rawTitle)
        val norm = YouTubeTitleCleaner.normalizeTitleForComparison(primary)
        return if (norm.length >= 3) "title::$norm" else null
    }

    private fun videoTitleCacheKey(song: Song): String? {
        val primary = YouTubeTitleCleaner.extractPrimaryTitle(song.title)
        val norm = YouTubeTitleCleaner.normalizeTitleForComparison(primary)
        if (norm.length < 3) return null
        val cleanAlbum = extractCleanAlbum(song.album, song.title)
        val albumNorm = YouTubeTitleCleaner.normalizeTitleForComparison(cleanAlbum)
        val seqKey = YouTubeDataApiClient.extractSequelMarkers("${song.title} $cleanAlbum")
            .sorted()
            .joinToString(",")
        return buildString {
            append("title::").append(norm)
            if (albumNorm.length >= 2) append("::alb::").append(albumNorm)
            if (seqKey.isNotEmpty()) append("::seq::").append(seqKey)
            val yr = song.releaseYear.trim()
            if (yr.length == 4) append("::yr::").append(yr)
        }
    }

    private fun addSaavnQualityFallbacks(target: MutableList<StreamCandidate>, url: String) {
        val safeUrl = AudioCacheProvider.sanitizePlayableUrl(url) ?: return
        target.add(StreamCandidate(safeUrl))
        if (safeUrl.contains("_320.mp4")) {
            target.add(StreamCandidate(safeUrl.replace("_320.mp4", "_160.mp4")))
            target.add(StreamCandidate(safeUrl.replace("_320.mp4", "_96.mp4")))
        } else if (safeUrl.contains("_160.mp4")) {
            target.add(StreamCandidate(safeUrl.replace("_160.mp4", "_96.mp4")))
        }
    }

    suspend fun fetchSyncedLyrics(song: Song): LyricsResult {
        localPrefs?.loadDownloadedSongs()
            ?.firstOrNull { it.song.id == song.id }
            ?.toLyricsResult()
            ?.takeIf { it.hasAnyLyrics }
            ?.let { return it }
        lyricsCache.get(song.id)?.let { return it }
        val result = lrclib.fetchLyrics(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
        )
        lyricsCache.put(song.id, result)
        return result
    }

    suspend fun fetchSyncedLyricsForDuration(song: Song, durationMs: Long): LyricsResult {
        if (durationMs <= 0L) return fetchSyncedLyrics(song)
        localPrefs?.loadDownloadedSongs()
            ?.firstOrNull { it.song.id == song.id }
            ?.toLyricsResult()
            ?.takeIf { it.hasSyncedLyrics }
            ?.let { return it }
        val cacheKey = "${song.id}::dur_${durationMs / 1000L}"
        lyricsCache.get(cacheKey)?.let { return it }
        val result = lrclib.fetchLyrics(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = durationMs,
        )
        if (result.hasAnyLyrics) {
            lyricsCache.put(cacheKey, result)
        }
        return result
    }

    suspend fun fetchRelatedQueueTracks(
        seedSong: Song,
        excludeIds: Set<String>,
        limit: Int = 8,
    ): List<Song> {
        val primaryArtist = YouTubeTitleCleaner.cleanChannelArtist(
            seedSong.artist.substringBefore(",").substringBefore("&"),
        ).takeIf { !YouTubeTitleCleaner.isRecordLabelChannel(it) && !YouTubeTitleCleaner.isTopicChannel(it) }.orEmpty()
        val query = primaryArtist.ifBlank {
            extractCleanAlbum(seedSong.album, seedSong.title)
        }.ifBlank { "Bollywood Trending Hits" }
        val pool = runCatching { saavn.smartSearchSongs(query, limit = 18) }.getOrDefault(emptyList())
            .ifEmpty { runCatching { audius.searchTracks(query, limit = 14) }.getOrDefault(emptyList()) }
        return deduplicateSearchResults(pool, limit = limit + excludeIds.size)
            .filterNot { it.id in excludeIds }
            .take(limit)
    }
}
