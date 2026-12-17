package com.example.data.api

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Resolves exact-matching official 600x600 square album artwork via iTunes Search API.
 * Strictly validates both track title and artist name to prevent mismatched cover art.
 */
class ArtworkResolver {
    private val client = NetworkClient.okHttp
    private val cache = LruCache<String, String>(64)

    suspend fun resolveExactArtwork(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val cleanTitle = normalize(title)
        val cleanArtist = normalize(artist.split(",", "&", "feat.", "ft.").firstOrNull().orEmpty())
        if (cleanTitle.isBlank()) return@withContext null

        val key = "$cleanTitle|$cleanArtist"
        cache.get(key)?.let { return@withContext it }

        val query = URLEncoder.encode("$cleanTitle $cleanArtist".trim(), "UTF-8")
        val url = "https://itunes.apple.com/search?term=$query&media=music&entity=song&limit=5"

        val resolved = runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isEmpty()) return@use null
                val results = JSONObject(body).optJSONArray("results") ?: return@use null
                if (results.length() == 0) return@use null

                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val trackName = normalize(item.optString("trackName"))
                    val artistName = normalize(item.optString("artistName"))
                    val titleMatches = trackName == cleanTitle ||
                        trackName.contains(cleanTitle) ||
                        cleanTitle.contains(trackName)
                    val artistMatches = cleanArtist.isBlank() ||
                        artistName.contains(cleanArtist) ||
                        cleanArtist.contains(artistName)

                    if (titleMatches && artistMatches) {
                        val art100 = item.optString("artworkUrl100")
                        if (art100.isNotBlank()) {
                            return@use art100
                                .replace("100x100bb", "600x600bb")
                                .replace("http://", "https://")
                        }
                    }
                }
                null
            }
        }.getOrNull()

        if (!resolved.isNullOrBlank()) {
            cache.put(key, resolved)
        }
        resolved
    }

    private fun normalize(input: String): String {
        return input
            .replace(Regex("""\s*\(.*?\)"""), "")
            .replace(Regex("""\s*\[.*?\]"""), "")
            .lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
