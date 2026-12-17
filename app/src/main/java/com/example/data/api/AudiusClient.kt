package com.example.data.api

import com.example.data.model.MusicSource
import com.example.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Open, keyless Audius streaming API providing full-length tracks, trending catalogs,
 * search results, and audio fallback across all regions.
 */
class AudiusClient {
    private val client = NetworkClient.okHttp
    private val defaultHosts = listOf(
        "https://discoveryprovider.audius.co",
        "https://discoveryprovider2.audius.co",
        "https://discoveryprovider3.audius.co",
    )

    @Volatile
    private var dynamicHosts: List<String> = emptyList()

    @Volatile
    private var dynamicHostsFetchedAtMs: Long = 0L

    private val failedHostUntilMs = ConcurrentHashMap<String, Long>()

    private fun resolveCandidateHosts(): List<String> {
        val now = System.currentTimeMillis()
        if (dynamicHosts.isEmpty() && now - dynamicHostsFetchedAtMs > HOST_DISCOVERY_REFRESH_MS) {
            dynamicHostsFetchedAtMs = now
            val discovered = runCatching {
                val request = Request.Builder()
                    .url("https://api.audius.co")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    val body = response.body?.string().orEmpty()
                    val data = JSONObject(body).optJSONArray("data") ?: return@use emptyList()
                    buildList {
                        for (i in 0 until minOf(data.length(), 4)) {
                            val h = data.optString(i).trim().trimEnd('/')
                            if (h.startsWith("https://")) add(h)
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (discovered.isNotEmpty()) {
                dynamicHosts = discovered
            }
        }
        val all = (defaultHosts + dynamicHosts).distinct()
        val healthy = all.filter { (failedHostUntilMs[it] ?: 0L) <= now }
        return healthy.ifEmpty { all }
    }

    suspend fun getTrendingTracks(
        genre: String? = null,
        limit: Int = 18,
    ): List<Song> = withContext(Dispatchers.IO) {
        val hosts = resolveCandidateHosts()
        for (host in hosts) {
            val tracks = runCatching {
                val urlBuilder = "$host/v1/tracks/trending".toHttpUrl().newBuilder()
                    .addQueryParameter("app_name", "Kishanfy")
                    .addQueryParameter("limit", limit.coerceIn(1, 30).toString())
                if (!genre.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("genre", genre)
                }
                val request = Request.Builder()
                    .url(urlBuilder.build())
                    .header("Accept", "application/json")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        failedHostUntilMs[host] = System.currentTimeMillis() + HOST_COOLDOWN_MS
                        return@use emptyList()
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@use emptyList()
                    val data = JSONObject(body).optJSONArray("data") ?: return@use emptyList()
                    parseTrackArray(data, host)
                }
            }.onFailure {
                failedHostUntilMs[host] = System.currentTimeMillis() + HOST_COOLDOWN_MS
            }.getOrDefault(emptyList())

            if (tracks.isNotEmpty()) return@withContext tracks
        }
        emptyList()
    }

    suspend fun searchTracks(
        query: String,
        limit: Int = 20,
    ): List<Song> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val hosts = resolveCandidateHosts()

        for (host in hosts) {
            val tracks = runCatching {
                val request = Request.Builder()
                    .url("$host/v1/tracks/search?query=$encoded&app_name=Kishanfy&limit=${limit.coerceIn(1, 30)}")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        failedHostUntilMs[host] = System.currentTimeMillis() + HOST_COOLDOWN_MS
                        return@use emptyList()
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@use emptyList()
                    val data = JSONObject(body).optJSONArray("data") ?: return@use emptyList()
                    parseTrackArray(data, host)
                }
            }.onFailure {
                failedHostUntilMs[host] = System.currentTimeMillis() + HOST_COOLDOWN_MS
            }.getOrDefault(emptyList())

            if (tracks.isNotEmpty()) return@withContext tracks
        }
        emptyList()
    }

    internal fun parseTrackArray(data: JSONArray, host: String): List<Song> {
        val songs = ArrayList<Song>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val trackId = item.optString("id").trim()
            val title = item.optString("title").trim()
            if (trackId.isBlank() || title.isBlank()) continue
            val durationSec = item.optLong("duration", 0L)
            if (durationSec in 1L..35L) continue
            if (!item.optBoolean("is_streamable", true)) continue

            val artist = item.optJSONObject("user")?.optString("name")?.trim()
                ?.ifBlank { "Independent Artist" } ?: "Independent Artist"
            val artworkObj = item.optJSONObject("artwork")
            val art150 = artworkObj?.optString("150x150").orEmpty().replace("http://", "https://")
            val art480 = artworkObj?.optString("480x480").orEmpty().replace("http://", "https://")
            val art1000 = artworkObj?.optString("1000x1000").orEmpty().replace("http://", "https://")
            val thumb = art150.ifBlank { art480 }.ifBlank { art1000 }
            val highRes = art480.ifBlank { art1000 }.ifBlank { thumb }

            songs.add(
                Song(
                    id = "audius_$trackId",
                    title = title,
                    artist = artist,
                    album = item.optString("genre").trim(),
                    durationMs = durationSec * 1000L,
                    artworkUrl = thumb,
                    highResArtworkUrl = highRes,
                    source = MusicSource.AUDIUS,
                    directStreamUrl = "$host/v1/tracks/$trackId/stream?app_name=Kishanfy",
                ),
            )
        }
        return songs.distinctBy { it.id }
    }

    suspend fun findMatchingStreamUrl(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val queries = YouTubeTitleCleaner.buildSearchQueries(title, artist).take(3)
        if (queries.isEmpty()) return@withContext null

        val isLabel = YouTubeTitleCleaner.isRecordLabelChannel(artist)
        val cleanArtist = YouTubeTitleCleaner.normalizeTitleForComparison(
            artist.split(",", "&", "feat.", "ft.").firstOrNull().orEmpty(),
        )

        for (query in queries) {
            val candidates = searchTracks(query, limit = 10)
            val matched = candidates.firstOrNull { song ->
                val candArtist = YouTubeTitleCleaner.normalizeTitleForComparison(song.artist)
                val titleMatch = YouTubeTitleCleaner.isTitleMatch(title, song.title)
                val artistMatch = isLabel ||
                    cleanArtist.isBlank() ||
                    candArtist.contains(cleanArtist) ||
                    cleanArtist.contains(candArtist)
                titleMatch && artistMatch && !song.directStreamUrl.isNullOrBlank()
            }
            if (matched != null) return@withContext matched.directStreamUrl
        }
        null
    }

    companion object {
        private const val HOST_COOLDOWN_MS = 45_000L
        private const val HOST_DISCOVERY_REFRESH_MS = 10 * 60 * 1000L
    }
}
