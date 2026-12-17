package com.example.data.api

import android.util.Base64
import com.example.data.model.MusicSource
import com.example.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import java.util.concurrent.ConcurrentHashMap

/**
 * Direct JioSaavn official API + DES stream decryption + autocomplete + playlist expansion.
 * Handles partial song names (prefix autocomplete) and mood/genre queries ("dance song", "sad song").
 */
class SaavnClient {
    private val client = NetworkClient.okHttp
    private val mirrors = listOf(
        "https://saavn.sumit.co",
        "https://saavn.dev",
        "https://jiosaavn-api-privatecvc2.vercel.app",
    )
    private val failedHostUntilMs = ConcurrentHashMap<String, Long>()

    private fun isHostOnCooldown(host: String): Boolean =
        (failedHostUntilMs[host] ?: 0L) > System.currentTimeMillis()

    private fun markHostFailed(host: String) {
        failedHostUntilMs[host] = System.currentTimeMillis() + HOST_COOLDOWN_MS
    }

    suspend fun searchSongs(query: String, limit: Int = 15): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val trimmed = query.trim()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")

        // 1. Primary: Official JioSaavn search.getResults
        val official = fetchOfficialSaavn(encoded, limit)
        if (official.isNotEmpty()) return@withContext official

        // 2. Secondary: Community Saavn JSON mirrors
        for (base in mirrors) {
            if (isHostOnCooldown(base)) continue
            val result = runCatching {
                val request = Request.Builder()
                    .url("$base/api/search/songs?query=$encoded&limit=$limit")
                    .header("Accept", "application/json")
                    .header("User-Agent", CHROME_UA)
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        markHostFailed(base)
                        return@use emptyList()
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isEmpty()) return@use emptyList()
                    parseMirrorResponse(JSONObject(body))
                }
            }.onFailure {
                markHostFailed(base)
            }.getOrDefault(emptyList())

            if (result.isNotEmpty()) return@withContext result
        }
        emptyList()
    }

    /**
     * Rich search combining:
     * - Direct song search (search.getResults)
     * - Prefix/partial autocomplete (autocomplete.get -> song.getDetails)
     * - Mood/genre playlist expansion (search.getPlaylistResults -> playlist.getDetails)
     */
    suspend fun smartSearchSongs(query: String, limit: Int = 30): List<Song> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@coroutineScope emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")

        val directDeferred = async(Dispatchers.IO) { fetchOfficialSaavn(encoded, limit.coerceAtLeast(30), page = 1) }
        val page2Deferred = async(Dispatchers.IO) { fetchOfficialSaavn(encoded, 25, page = 2) }
        val autoDeferred = async(Dispatchers.IO) { fetchAutocompleteSongs(encoded) }
        val playlistDeferred = async(Dispatchers.IO) {
            fetchPlaylistSongs(encoded, maxSongs = 24)
        }

        val direct = directDeferred.await()
        val page2 = page2Deferred.await()
        val auto = autoDeferred.await()
        val playlist = playlistDeferred.await()

        if (direct.isNotEmpty() || auto.isNotEmpty() || playlist.isNotEmpty()) {
            val combined = buildList {
                // If query looks like a mood/genre ("sad song", "dance song"), prioritize curated playlist songs too
                if (isMoodOrPartialQuery(trimmed) && playlist.isNotEmpty()) {
                    addAll(auto)
                    addAll(direct)
                    addAll(playlist)
                    addAll(page2)
                } else {
                    addAll(direct)
                    addAll(auto)
                    addAll(page2)
                    addAll(playlist)
                }
            }.distinctBy { it.id }

            if (combined.size >= 12) {
                return@coroutineScope combined.take(limit)
            }
            val stripped = stripGenericMusicWords(trimmed)
            val fallbackExtra = if (stripped.isNotBlank() && stripped != trimmed) {
                val encStripped = URLEncoder.encode(stripped, "UTF-8")
                fetchOfficialSaavn(encStripped, 25, page = 1) + fetchPlaylistSongs(encStripped, maxSongs = 18)
            } else {
                emptyList()
            }
            return@coroutineScope (combined + fallbackExtra).distinctBy { it.id }.take(limit)
        }

        // Official JioSaavn returned nothing (e.g. blocked/rate-limited); fall back to mirrors fast
        searchSongs(trimmed, limit)
    }

    private fun isMoodOrPartialQuery(query: String): Boolean {
        val lower = query.lowercase()
        val moodKeywords = listOf(
            "song", "songs", "music", "hits", "gaana", "gana",
            "sad", "dance", "party", "romantic", "love", "lofi", "lo-fi",
            "chill", "workout", "gym", "bhajan", "sufi", "punjabi",
            "bollywood", "dj", "remix", "wedding", "drive", "travel", "90s", "old",
        )
        return moodKeywords.any { lower.contains(it) } || query.length <= 6
    }

    private fun stripGenericMusicWords(query: String): String {
        return query
            .replace(Regex("""\b(songs?|music|tracks?|gaane|gaana|gana|video|audio)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun fetchAutocompleteSongs(encodedQuery: String): List<Song> = runCatching {
        val url = "https://www.jiosaavn.com/api.php" +
            "?__call=autocomplete.get&_format=json&_marker=0&cc=in&includeMetaTags=1&query=$encodedQuery"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", CHROME_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://www.jiosaavn.com/")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val body = response.body?.string().orEmpty()
            if (body.isEmpty()) return@use emptyList()
            val root = JSONObject(body)

            val songIds = mutableListOf<String>()
            val songsData = root.optJSONObject("songs")?.optJSONArray("data")
            if (songsData != null) {
                for (i in 0 until songsData.length()) {
                    songsData.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let {
                        songIds.add(it)
                    }
                }
            }
            val topData = root.optJSONObject("topquery")?.optJSONArray("data")
            if (topData != null) {
                for (i in 0 until topData.length()) {
                    val item = topData.optJSONObject(i) ?: continue
                    if (item.optString("type").equals("song", ignoreCase = true)) {
                        item.optString("id").takeIf { it.isNotBlank() }?.let { songIds.add(it) }
                    }
                }
            }

            val resolvedSongs = if (songIds.isNotEmpty()) {
                fetchSongDetailsByIds(songIds.distinct().take(12))
            } else {
                emptyList()
            }

            // If autocomplete returned playlist matches (common for "sad", "dance", etc.), expand top playlist
            if (resolvedSongs.size < 4) {
                val playlistId = root.optJSONObject("playlists")?.optJSONArray("data")
                    ?.optJSONObject(0)?.optString("id")
                if (!playlistId.isNullOrBlank()) {
                    return@use (resolvedSongs + fetchPlaylistDetails(playlistId, 14)).distinctBy { it.id }
                }
            }
            resolvedSongs
        }
    }.getOrDefault(emptyList())

    private fun fetchSongDetailsByIds(ids: List<String>): List<Song> = runCatching {
        if (ids.isEmpty()) return@runCatching emptyList()
        val pids = URLEncoder.encode(ids.joinToString(","), "UTF-8")
        val url = "https://www.jiosaavn.com/api.php" +
            "?__call=song.getDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&pids=$pids"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", CHROME_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://www.jiosaavn.com/")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val body = response.body?.string().orEmpty()
            if (body.isEmpty()) return@use emptyList()
            val root = JSONObject(body)
            val songsArray = root.optJSONArray("songs")
            if (songsArray != null) {
                parseSongArray(songsArray)
            } else {
                // Fallback if JioSaavn returns map keyed by song id
                val collected = JSONArray()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    root.optJSONObject(key)?.let { collected.put(it) }
                }
                parseSongArray(collected)
            }
        }
    }.getOrDefault(emptyList())

    suspend fun searchPlaylistSongs(query: String, maxSongs: Int = 18): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        fetchPlaylistSongs(encoded, maxSongs)
    }

    private fun fetchPlaylistSongs(encodedQuery: String, maxSongs: Int): List<Song> {
        if (isHostOnCooldown(OFFICIAL_HOST)) return emptyList()
        return runCatching {
            val url = "https://www.jiosaavn.com/api.php" +
                "?__call=search.getPlaylistResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=4&p=1&q=$encodedQuery"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", CHROME_UA)
                .header("Accept", "application/json, text/plain, */*")
                .header("Referer", "https://www.jiosaavn.com/")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    markHostFailed(OFFICIAL_HOST)
                    return@use emptyList()
                }
                val body = response.body?.string().orEmpty()
                if (body.isEmpty()) return@use emptyList()
                val results = JSONObject(body).optJSONArray("results") ?: return@use emptyList()
                val collected = mutableListOf<Song>()
                for (i in 0 until minOf(results.length(), 2)) {
                    val listId = results.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() } ?: continue
                    collected.addAll(fetchPlaylistDetails(listId, maxSongs))
                    if (collected.size >= maxSongs) break
                }
                collected.distinctBy { it.id }.take(maxSongs)
            }
        }.onFailure {
            markHostFailed(OFFICIAL_HOST)
        }.getOrDefault(emptyList())
    }

    private fun fetchPlaylistDetails(listId: String, maxSongs: Int): List<Song> = runCatching {
        val url = "https://www.jiosaavn.com/api.php" +
            "?__call=playlist.getDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&listid=$listId"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", CHROME_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://www.jiosaavn.com/")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val body = response.body?.string().orEmpty()
            if (body.isEmpty()) return@use emptyList()
            val listArray = JSONObject(body).optJSONArray("list") ?: return@use emptyList()
            parseSongArray(listArray).take(maxSongs)
        }
    }.getOrDefault(emptyList())

    /**
     * Strictly verifies title + artist (and duration proximity when known) using cleaned YouTube
     * metadata and returns the matched JioSaavn Song (500x500 cover art + decrypted stream).
     */
    suspend fun findMatchingSong(
        title: String,
        artist: String,
        targetDurationMs: Long = 0L,
    ): Song? = withContext(Dispatchers.IO) {
        val queries = YouTubeTitleCleaner.buildSearchQueries(title, artist).take(4)
        if (queries.isEmpty()) return@withContext null

        val isLabel = YouTubeTitleCleaner.isRecordLabelChannel(artist)
        val cleanArtist = YouTubeTitleCleaner.normalizeTitleForComparison(
            artist.split(",", "&", "feat.", "ft.").firstOrNull().orEmpty(),
        )
        val candidateTitles = YouTubeTitleCleaner.extractCandidateTitles(title)
        val primaryTitle = YouTubeTitleCleaner.extractPrimaryTitle(title)
            .ifBlank { candidateTitles.firstOrNull().orEmpty() }

        for (query in queries) {
            val candidates = searchSongs(query, limit = 12)
            pickBestMatchingSong(
                candidates = candidates,
                rawTitle = title,
                candidateTitles = candidateTitles,
                cleanArtist = cleanArtist,
                isLabel = isLabel,
                targetDurationMs = targetDurationMs,
            )?.let { return@withContext it }
        }

        // Fallback to JioSaavn autocomplete + multi-page smart search for noisy YouTube titles
        val fallbackQuery = candidateTitles.firstOrNull { it.length >= 3 }
            ?: primaryTitle.takeIf { it.length >= 3 }
            ?: queries.first()
        val smartCandidates = smartSearchSongs(fallbackQuery, limit = 16)
        pickBestMatchingSong(
            candidates = smartCandidates,
            rawTitle = title,
            candidateTitles = candidateTitles,
            cleanArtist = cleanArtist,
            isLabel = isLabel,
            targetDurationMs = targetDurationMs,
        )
    }

    private fun pickBestMatchingSong(
        candidates: List<Song>,
        rawTitle: String,
        candidateTitles: List<String>,
        cleanArtist: String,
        isLabel: Boolean,
        targetDurationMs: Long,
    ): Song? {
        val playable = candidates.filter { !it.directStreamUrl.isNullOrBlank() }
        if (playable.isEmpty()) return null

        val rawLower = rawTitle.lowercase()
        val variantMarkers = listOf("lofi", "slowed", "reverb", "instrumental", "karaoke", "ringtone", "remix", "8d", "cover")
        val targetSegmentsPhonetic = candidateTitles.map { YouTubeTitleCleaner.normalizePhonetic(it) }
            .filter { it.isNotBlank() }

        val scored = playable.mapNotNull { song ->
            if (!YouTubeTitleCleaner.isTitleMatch(rawTitle, song.title)) return@mapNotNull null

            val songTitlePhonetic = YouTubeTitleCleaner.normalizePhonetic(song.title)
            val songArtistNorm = YouTubeTitleCleaner.normalizeTitleForComparison(song.artist)
            // Guard against matching an artist-name-only segment to a random compilation track
            val matchedOnlyArtistAsTitle = cleanArtist.length >= 4 &&
                songTitlePhonetic == YouTubeTitleCleaner.normalizePhonetic(cleanArtist) &&
                !songArtistNorm.contains(cleanArtist)
            if (matchedOnlyArtistAsTitle) return@mapNotNull null

            var score = 10
            if (targetSegmentsPhonetic.any { it == songTitlePhonetic }) score += 50
            if (!isLabel && hasArtistOverlap(cleanArtist, song.artist)) score += 45
            if (isLabel && rawLower.contains(songArtistNorm.substringBefore(" ").takeIf { it.length >= 3 } ?: "---")) {
                score += 25
            }

            if (targetDurationMs > 0L && song.durationMs > 0L) {
                val diffMs = kotlin.math.abs(targetDurationMs - song.durationMs)
                score += when {
                    diffMs <= 25_000L -> 40
                    diffMs <= 60_000L -> 20
                    diffMs > 120_000L -> -15
                    else -> 0
                }
            }

            val songLower = song.title.lowercase()
            for (marker in variantMarkers) {
                if (songLower.contains(marker) && !rawLower.contains(marker)) {
                    score -= 40
                }
            }
            song to score
        }

        return scored.maxByOrNull { it.second }?.first
    }

    suspend fun findMatchingStreamUrl(
        title: String,
        artist: String,
        targetDurationMs: Long = 0L,
    ): String? = findMatchingSong(title, artist, targetDurationMs)?.directStreamUrl

    private fun hasArtistOverlap(targetArtist: String, candidateArtist: String): Boolean {
        if (targetArtist.isBlank()) return true
        val candNorm = YouTubeTitleCleaner.normalizeTitleForComparison(candidateArtist)
        val tokens = targetArtist.split(" ").filter { it.length >= 3 }
        if (tokens.isEmpty()) return true
        return tokens.any { candNorm.contains(it) }
    }

    private fun fetchOfficialSaavn(encodedQuery: String, limit: Int, page: Int = 1): List<Song> {
        if (isHostOnCooldown(OFFICIAL_HOST)) return emptyList()
        return runCatching {
            val url = "https://www.jiosaavn.com/api.php" +
                "?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0" +
                "&n=$limit&p=$page&q=$encodedQuery"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", CHROME_UA)
                .header("Accept", "application/json, text/plain, */*")
                .header("Referer", "https://www.jiosaavn.com/")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    markHostFailed(OFFICIAL_HOST)
                    return@use emptyList()
                }
                val body = response.body?.string().orEmpty()
                if (body.isEmpty()) return@use emptyList()
                val results = JSONObject(body).optJSONArray("results") ?: return@use emptyList()
                parseSongArray(results)
            }
        }.onFailure {
            markHostFailed(OFFICIAL_HOST)
        }.getOrDefault(emptyList())
    }

    private fun parseSongArray(results: JSONArray): List<Song> {
        val songs = mutableListOf<Song>()

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = decodeHtml(obj.optString("title")).takeIf { it.isNotBlank() } ?: continue
            val moreInfo = obj.optJSONObject("more_info") ?: continue
            val durationSec = moreInfo.optString("duration").toLongOrNull() ?: 0L
            if (durationSec in 1L..35L) continue

            val encryptedUrl = moreInfo.optString("encrypted_media_url")
            if (encryptedUrl.isBlank()) continue
            val is320 = moreInfo.optString("320kbps").equals("true", ignoreCase = true)
            val streamUrl = decryptMediaUrl(encryptedUrl, is320) ?: continue

            val language = obj.optString("language")
                .ifBlank { moreInfo.optString("language") }
                .lowercase()
                .trim()
            val releaseYear = obj.optString("year")
                .ifBlank { moreInfo.optString("year") }
                .trim()

            val primaryArtists = moreInfo.optJSONObject("artistMap")?.optJSONArray("primary_artists")
            val artistNames = buildList {
                if (primaryArtists != null) {
                    for (a in 0 until primaryArtists.length()) {
                        primaryArtists.optJSONObject(a)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                            add(decodeHtml(it))
                        }
                    }
                }
            }
            val artist = artistNames.distinct().joinToString(", ")
                .ifBlank { decodeHtml(obj.optString("subtitle")).ifBlank { "Unknown Artist" } }
            val album = decodeHtml(moreInfo.optString("album"))

            val rawImage = obj.optString("image").replace("http://", "https://")
            val fallbackArt = rawImage.ifBlank { "" }
            val highResArt = rawImage
                .replace("-150x150", "-500x500")
                .replace("_150x150", "_500x500")
                .replace("150x150", "500x500")
                .replace("-50x50", "-500x500")
                .replace("_50x50", "_500x500")
                .replace("50x50", "500x500")

            songs.add(
                Song(
                    id = "saavn_$id",
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationSec * 1000L,
                    artworkUrl = fallbackArt.ifBlank { highResArt },
                    highResArtworkUrl = highResArt,
                    source = MusicSource.JIOSAAVN,
                    directStreamUrl = streamUrl,
                    language = language,
                    releaseYear = releaseYear,
                ),
            )
        }
        return songs
    }

    private fun parseMirrorResponse(root: JSONObject): List<Song> {
        val results = root.optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
        val songs = mutableListOf<Song>()

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val name = decodeHtml(obj.optString("name")).takeIf { it.isNotBlank() } ?: continue
            val durationSec = obj.optLong("duration", 0L)
            if (durationSec in 1L..35L) continue

            val language = obj.optString("language").lowercase().trim()
            val releaseYear = obj.optString("year").trim()
            val artistsObj = obj.optJSONObject("artists")?.optJSONArray("primary")
            val artistNames = buildList {
                if (artistsObj != null) {
                    for (a in 0 until artistsObj.length()) {
                        artistsObj.optJSONObject(a)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                            add(decodeHtml(it))
                        }
                    }
                }
            }
            val artist = artistNames.joinToString(", ").ifBlank { "Unknown Artist" }
            val album = decodeHtml(obj.optJSONObject("album")?.optString("name").orEmpty())

            val images = obj.optJSONArray("image")
            val fallbackArt = images?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(0)?.optString("url").orEmpty() else ""
            }.orEmpty().replace("http://", "https://")
            val artUrl = images?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty() else ""
            }.orEmpty().replace("150x150", "500x500").replace("http://", "https://")

            val downloads = obj.optJSONArray("downloadUrl")
            val streamUrl = downloads?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty() else ""
            }.orEmpty()

            if (streamUrl.isBlank()) continue

            songs.add(
                Song(
                    id = "saavn_$id",
                    title = name,
                    artist = artist,
                    album = album,
                    durationMs = durationSec * 1000L,
                    artworkUrl = fallbackArt.ifBlank { artUrl },
                    highResArtworkUrl = artUrl.ifBlank { fallbackArt },
                    source = MusicSource.JIOSAAVN,
                    directStreamUrl = streamUrl,
                    language = language,
                    releaseYear = releaseYear,
                ),
            )
        }
        return songs
    }

    fun decryptMediaUrl(encrypted: String, prefer320kbps: Boolean = true): String? = runCatching {
        val keySpec = SecretKeySpec("38346591".toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec)
        val encryptedBytes = Base64.decode(encrypted.trim(), Base64.DEFAULT)
        val decrypted = String(cipher.doFinal(encryptedBytes), Charsets.UTF_8).trim()
        val secure = decrypted.replace("http://", "https://")
        val upgraded = if (prefer320kbps) {
            secure.replace("_96.mp4", "_320.mp4")
        } else {
            secure.replace("_96.mp4", "_160.mp4")
        }
        upgraded.toHttpUrlOrNull()?.toString()
    }.getOrNull()

    private fun normalize(input: String): String {
        return input
            .substringBefore("|")
            .replace(Regex("""\s*\(.*?\)"""), "")
            .replace(Regex("""\s*\[.*?\]"""), "")
            .replace(
                Regex(
                    """\b(official\s*(video|audio|music\s*video)?|lyrical|lyrics|full\s*(song|video|audio)|4k|hd|video\s*song|audio\s*song)\b""",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun decodeHtml(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    companion object {
        private const val OFFICIAL_HOST = "https://www.jiosaavn.com"
        private const val HOST_COOLDOWN_MS = 60_000L
        private const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
