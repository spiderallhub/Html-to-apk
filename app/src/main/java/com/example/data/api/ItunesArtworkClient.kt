package com.example.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/**
 * Fetches official 1:1 high-resolution square album cover art via the keyless iTunes Search API
 * when a YouTube track is not present in the JioSaavn catalog.
 */
class ItunesArtworkClient {
    private val client = NetworkClient.okHttp

    suspend fun findAlbumArtwork(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val queries = YouTubeTitleCleaner.buildSearchQueries(title, artist)
        val primaryQuery = queries.firstOrNull() ?: return@withContext null

        runCatching {
            val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("term", primaryQuery)
                .addQueryParameter("media", "music")
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", "4")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                parseBestArtworkUrl(body, title, artist)
            }
        }.getOrNull()
    }

    internal fun parseBestArtworkUrl(
        jsonBody: String,
        targetTitle: String,
        targetArtist: String = "",
    ): String? {
        val results = JSONObject(jsonBody).optJSONArray("results") ?: return null
        val cleanArtist = if (YouTubeTitleCleaner.isRecordLabelChannel(targetArtist)) {
            ""
        } else {
            YouTubeTitleCleaner.normalizeTitleForComparison(
                targetArtist.split(",", "&", "feat.", "ft.").firstOrNull().orEmpty(),
            )
        }
        val artistTokens = cleanArtist.split(" ").filter { it.length >= 3 }

        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val trackName = item.optString("trackName")
            val artistName = YouTubeTitleCleaner.normalizeTitleForComparison(item.optString("artistName"))
            val art100 = item.optString("artworkUrl100").replace("http://", "https://")
            if (art100.isBlank()) continue
            val titleMatches = YouTubeTitleCleaner.isTitleMatch(targetTitle, trackName)
            val artistMatches = artistTokens.isEmpty() || artistTokens.any { artistName.contains(it) }
            if (titleMatches && artistMatches) {
                return art100.replace("100x100bb", "600x600bb")
            }
        }
        return null
    }
}
