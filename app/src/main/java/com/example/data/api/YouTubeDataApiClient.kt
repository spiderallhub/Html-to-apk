package com.example.data.api

import com.example.BuildConfig
import com.example.data.model.MusicSource
import com.example.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

sealed interface YouTubeSearchResult {
    data class Success(val songs: List<Song>) : YouTubeSearchResult
    data class Error(
        val message: String,
        val isKeyMissing: Boolean = false,
        val isQuotaExceeded: Boolean = false,
    ) : YouTubeSearchResult
}

class YouTubeDataApiClient(
    private val apiKeyProvider: () -> String = { BuildConfig.YOUTUBE_API_KEY },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val client = NetworkClient.okHttp

    @Volatile
    private var quotaCooldownUntilMs: Long = 0L

    fun isQuotaCooldownActive(): Boolean = clockMs() < quotaCooldownUntilMs

    fun hasValidApiKey(): Boolean {
        val key = apiKeyProvider().trim()
        return key.isNotBlank() &&
            !key.equals("MY_YOUTUBE_API_KEY", ignoreCase = true) &&
            !key.contains("YOUR_API_KEY", ignoreCase = true)
    }

    suspend fun searchSongs(
        query: String,
        limit: Int = 25,
        isMusicVideoLookup: Boolean = false,
        targetDurationMs: Long = 0L,
        targetTitle: String = "",
        targetArtist: String = "",
        targetAlbum: String = "",
        targetYear: String = "",
    ): YouTubeSearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext YouTubeSearchResult.Success(emptyList())

            val searchQuery = if (isMusicVideoLookup) {
                val base = if (trimmed.contains("full video", ignoreCase = true) ||
                    trimmed.contains("official video", ignoreCase = true) ||
                    trimmed.contains("music video", ignoreCase = true) ||
                    trimmed.contains("video song", ignoreCase = true)
                ) {
                    trimmed
                } else {
                    "$trimmed official music video"
                }
                if (base.contains("-lyrics", ignoreCase = true)) base else "$base -lyrics -lyrical"
            } else {
                "$trimmed song"
            }

            val apiKey = apiKeyProvider().trim()
            var apiFailure: YouTubeSearchResult.Error? = null

            if (!hasValidApiKey()) {
                apiFailure = YouTubeSearchResult.Error(
                    message = "YouTube API key not configured",
                    isKeyMissing = true,
                )
            } else if (isQuotaCooldownActive()) {
                apiFailure = YouTubeSearchResult.Error(
                    message = QUOTA_EXCEEDED_MESSAGE,
                    isQuotaExceeded = true,
                )
            } else {
                val apiResult = runCatching {
                    val fetchCount = minOf(limit.coerceIn(1, 25) + 8, 25)
                    val searchUrlBuilder = "https://www.googleapis.com/youtube/v3/search".toHttpUrl().newBuilder()
                        .addQueryParameter("part", "snippet")
                        .addQueryParameter("type", "video")
                        .apply {
                            if (!isMusicVideoLookup) {
                                addQueryParameter("videoCategoryId", "10")
                            }
                        }
                        .addQueryParameter("videoEmbeddable", "true")
                        .addQueryParameter("maxResults", fetchCount.toString())
                        .addQueryParameter("q", searchQuery)
                        .addQueryParameter("key", apiKey)

                    val searchReq = Request.Builder()
                        .url(searchUrlBuilder.build())
                        .get()
                        .build()

                    val initialItems = client.newCall(searchReq).execute().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            return@runCatching recordApiError(bodyStr, response.code)
                        }
                        parseSearchSnippetItems(bodyStr)
                    }

                    if (initialItems.isEmpty()) {
                        return@runCatching YouTubeSearchResult.Success(emptyList())
                    }

                    // Enrich durations and verify embeddable status via official videos endpoint
                    val idsParam = initialItems.joinToString(",") { it.id }
                    val detailsMap = fetchVideoDetails(idsParam, apiKey)

                    val filtered = initialItems.mapNotNull { song ->
                        val detail = detailsMap[song.id]
                        val durMs = detail?.durationMs ?: song.durationMs
                        when {
                            detail != null && !detail.embeddable -> null
                            isShortOrClip(song.title, durMs) -> null
                            else -> song.copy(durationMs = durMs)
                        }
                    }

                    val finalSongs = if (isMusicVideoLookup) {
                        val wantsLyricVariant = STRICT_LYRIC_OR_AUDIO_REGEX.containsMatchIn(targetTitle)
                        val strictFiltered = if (!wantsLyricVariant) {
                            filtered.filterNot { isNonVideoMusicUpload(it.title) || YouTubeTitleCleaner.isTopicChannel(it.artist) }
                        } else {
                            emptyList()
                        }
                        val pool = strictFiltered.ifEmpty { filtered }
                        pool
                            .sortedByDescending {
                                scoreMusicVideoCandidate(
                                    song = it,
                                    targetDurationMs = targetDurationMs,
                                    targetTitle = targetTitle,
                                    targetArtist = targetArtist,
                                    targetAlbum = targetAlbum,
                                    targetYear = targetYear,
                                )
                            }
                            .filter { song ->
                                if (targetTitle.isBlank()) {
                                    true
                                } else {
                                    scoreMusicVideoCandidate(
                                        song = song,
                                        targetDurationMs = targetDurationMs,
                                        targetTitle = targetTitle,
                                        targetArtist = targetArtist,
                                        targetAlbum = targetAlbum,
                                        targetYear = targetYear,
                                    ) > 0
                                }
                            }
                    } else {
                        filtered
                    }.take(limit.coerceIn(1, 25))

                    YouTubeSearchResult.Success(finalSongs)
                }.getOrElse { err ->
                    YouTubeSearchResult.Error(err.localizedMessage ?: "YouTube search failed")
                }

                when (apiResult) {
                    is YouTubeSearchResult.Success -> {
                        val bestApiScore = if (isMusicVideoLookup) {
                            apiResult.songs.maxOfOrNull {
                                scoreMusicVideoCandidate(
                                    song = it,
                                    targetDurationMs = targetDurationMs,
                                    targetTitle = targetTitle,
                                    targetArtist = targetArtist,
                                    targetAlbum = targetAlbum,
                                    targetYear = targetYear,
                                )
                            } ?: Int.MIN_VALUE
                        } else {
                            Int.MAX_VALUE
                        }
                        if (!isMusicVideoLookup || (apiResult.songs.isNotEmpty() && bestApiScore >= 85)) {
                            return@withContext apiResult
                        }
                    }
                    is YouTubeSearchResult.Error -> {
                        if (!isMusicVideoLookup) {
                            return@withContext apiResult
                        }
                        apiFailure = apiResult
                    }
                }
            }

            if (!isMusicVideoLookup) {
                return@withContext apiFailure ?: YouTubeSearchResult.Success(emptyList())
            }

            val fallbackSongs = searchYouTubeWebFallback(
                searchQuery = searchQuery,
                limit = limit,
                targetDurationMs = targetDurationMs,
                targetTitle = targetTitle,
                targetArtist = targetArtist,
                targetAlbum = targetAlbum,
                targetYear = targetYear,
                verifyEmbeddable = true,
            )
            if (fallbackSongs.isNotEmpty()) {
                return@withContext YouTubeSearchResult.Success(fallbackSongs)
            }
            if (apiResultSongsOrNull(apiFailure) == null) {
                val secondaryQuery = if (targetTitle.isNotBlank()) {
                    "${YouTubeTitleCleaner.extractPrimaryTitle(targetTitle)} $targetAlbum video song".trim()
                } else {
                    "$trimmed video song"
                }
                if (!secondaryQuery.equals(searchQuery, ignoreCase = true)) {
                    val secondarySongs = searchYouTubeWebFallback(
                        searchQuery = secondaryQuery,
                        limit = limit,
                        targetDurationMs = targetDurationMs,
                        targetTitle = targetTitle,
                        targetArtist = targetArtist,
                        targetAlbum = targetAlbum,
                        targetYear = targetYear,
                        verifyEmbeddable = true,
                    )
                    if (secondarySongs.isNotEmpty()) {
                        return@withContext YouTubeSearchResult.Success(secondarySongs)
                    }
                }
            }

            apiFailure ?: YouTubeSearchResult.Success(emptyList())
    }

    /**
     * General YouTube search for the Search tab: uses Data API v3 when key/quota are healthy,
     * and falls back to public YouTube web search so users always see YouTube search results.
     */
    suspend fun searchMusicWithFallback(
        query: String,
        limit: Int = 18,
    ): YouTubeSearchResult {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return YouTubeSearchResult.Success(emptyList())

        val apiResult = searchSongs(
            query = trimmed,
            limit = limit,
            isMusicVideoLookup = false,
        )
        if (apiResult is YouTubeSearchResult.Success && apiResult.songs.isNotEmpty()) {
            return apiResult
        }

        val webSongs = searchYouTubeWebFallback(
            searchQuery = "$trimmed song",
            limit = limit,
            targetDurationMs = 0L,
            targetTitle = "",
            targetArtist = "",
            verifyEmbeddable = false,
        )
        return if (webSongs.isNotEmpty()) {
            YouTubeSearchResult.Success(webSongs)
        } else {
            apiResult
        }
    }

    private suspend fun searchYouTubeWebFallback(
        searchQuery: String,
        limit: Int,
        targetDurationMs: Long,
        targetTitle: String,
        targetArtist: String,
        targetAlbum: String = "",
        targetYear: String = "",
        verifyEmbeddable: Boolean = true,
    ): List<Song> = coroutineScope {
        val rawParsed = runCatching {
            val url = "https://www.youtube.com/results".toHttpUrl().newBuilder()
                .addQueryParameter("search_query", searchQuery)
                .addQueryParameter("sp", "EgIQAQ==")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_CHROME_UA)
                .header("Accept-Language", "en-IN,en;q=0.9")
                .get()
                .build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val html = response.body?.string().orEmpty()
                val jsonStr = extractYtInitialDataJson(html) ?: return@use emptyList()
                parseWebSearchInitialData(jsonStr)
            }
        }.getOrDefault(emptyList())

        if (rawParsed.isEmpty()) return@coroutineScope emptyList()

        val filtered = rawParsed.filterNot { isShortOrClip(it.title, it.durationMs) }
        if (!verifyEmbeddable) {
            return@coroutineScope filtered.take(limit.coerceIn(1, 25))
        }

        val wantsLyricVariant = STRICT_LYRIC_OR_AUDIO_REGEX.containsMatchIn(targetTitle)
        val nonLyricPool = if (!wantsLyricVariant) {
            filtered.filterNot { isNonVideoMusicUpload(it.title) || YouTubeTitleCleaner.isTopicChannel(it.artist) }
        } else {
            emptyList()
        }
        val activePool = nonLyricPool.ifEmpty { filtered }
        val scored = activePool
            .sortedByDescending {
                scoreMusicVideoCandidate(
                    song = it,
                    targetDurationMs = targetDurationMs,
                    targetTitle = targetTitle,
                    targetArtist = targetArtist,
                    targetAlbum = targetAlbum,
                    targetYear = targetYear,
                )
            }
            .filter { song ->
                targetTitle.isBlank() ||
                    scoreMusicVideoCandidate(
                        song = song,
                        targetDurationMs = targetDurationMs,
                        targetTitle = targetTitle,
                        targetArtist = targetArtist,
                        targetAlbum = targetAlbum,
                        targetYear = targetYear,
                    ) > 0
            }
            .take(minOf(limit.coerceIn(1, 25), 12))

        if (scored.isEmpty()) return@coroutineScope emptyList()

        val topToVerify = scored.take(5)
        val remaining = scored.drop(5)
        val oembedResults = topToVerify.map { candidate ->
            async(Dispatchers.IO) {
                candidate to isVideoEmbeddableViaOembed(candidate.id)
            }
        }.awaitAll()

        val verified = oembedResults.mapNotNull { (song, embeddable) ->
            if (embeddable != false) song else null
        }
        (verified + remaining).take(limit.coerceIn(1, 25))
    }

    /**
     * Checks public YouTube oEmbed endpoint (0 API quota cost).
     * Returns true for HTTP 200, false for 401/403/404 (disabled embedding / unavailable),
     * and null on transient network errors.
     */
    private fun isVideoEmbeddableViaOembed(videoId: String): Boolean? {
        return runCatching {
            val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
                .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
                .addQueryParameter("format", "json")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_CHROME_UA)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    200 -> true
                    401, 403, 404 -> false
                    else -> null
                }
            }
        }.getOrNull()
    }

    internal fun parseWebSearchInitialData(jsonBody: String): List<Song> {
        if (jsonBody.isBlank()) return emptyList()
        val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
        val collected = ArrayList<Song>(20)
        collectVideoRenderers(root, collected)
        return collected.distinctBy { it.id }
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<Song>) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                if (renderer != null) {
                    parseVideoRenderer(renderer)?.let { out.add(it) }
                }
                val keys = renderer?.let { emptyList<String>() } ?: run {
                    val list = ArrayList<String>(node.length())
                    val iter = node.keys()
                    while (iter.hasNext()) list.add(iter.next())
                    list
                }
                for (key in keys) {
                    collectVideoRenderers(node.opt(key), out)
                }
            }
            is org.json.JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun parseVideoRenderer(renderer: JSONObject): Song? {
        val videoId = renderer.optString("videoId").trim()
        if (videoId.isBlank()) return null

        val rawTitle = extractRunsText(renderer.optJSONObject("title")).trim()
        if (rawTitle.isBlank()) return null
        val title = decodeHtmlEntities(rawTitle)

        val channel = extractRunsText(renderer.optJSONObject("ownerText"))
            .ifBlank { extractRunsText(renderer.optJSONObject("longBylineText")) }
            .ifBlank { extractRunsText(renderer.optJSONObject("shortBylineText")) }
            .ifBlank { "YouTube" }
            .let(::decodeHtmlEntities)

        val lengthText = renderer.optJSONObject("lengthText")?.optString("simpleText").orEmpty().trim()
        val durationMs = parseLengthTextMs(lengthText)
        if (durationMs == 0L && isLiveStreamRenderer(renderer)) return null
        if (isShortOrClip(title, durationMs)) return null

        val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        var mediumThumb = ""
        var highThumb = ""
        if (thumbs != null && thumbs.length() > 0) {
            mediumThumb = thumbs.optJSONObject(0)?.optString("url").orEmpty()
            highThumb = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        }
        val stdThumb = mediumThumb.ifBlank { "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" }
        val hqThumb = highThumb.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

        return Song(
            id = videoId,
            title = title,
            artist = channel,
            album = "",
            durationMs = durationMs,
            artworkUrl = stdThumb,
            highResArtworkUrl = hqThumb,
            source = MusicSource.YOUTUBE,
        )
    }

    private fun isLiveStreamRenderer(renderer: JSONObject): Boolean {
        val badges = renderer.optJSONArray("badges") ?: return false
        for (i in 0 until badges.length()) {
            val label = badges.optJSONObject(i)
                ?.optJSONObject("metadataBadgeRenderer")
                ?.optString("label")
                .orEmpty()
            if (label.equals("LIVE", ignoreCase = true)) return true
        }
        return false
    }

    private fun extractRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText").trim()
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    /**
     * Fetches official Trending Music Videos (videoCategoryId=10) via videos?chart=mostPopular.
     * Costs 1 quota unit per call instead of 100 units for search.
     */
    suspend fun fetchTrendingMusicVideos(
        regionCode: String = "IN",
        limit: Int = 18,
    ): YouTubeSearchResult = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (!hasValidApiKey()) {
            return@withContext YouTubeSearchResult.Error(
                message = "YouTube API key not configured",
                isKeyMissing = true,
            )
        }
        if (isQuotaCooldownActive()) {
            return@withContext YouTubeSearchResult.Error(
                message = QUOTA_EXCEEDED_MESSAGE,
                isQuotaExceeded = true,
            )
        }

        runCatching {
            val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                .addQueryParameter("part", "snippet,contentDetails,status")
                .addQueryParameter("chart", "mostPopular")
                .addQueryParameter("videoCategoryId", "10")
                .addQueryParameter("regionCode", regionCode)
                .addQueryParameter("maxResults", limit.coerceIn(1, 25).toString())
                .addQueryParameter("key", apiKey)
                .build()

            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext recordApiError(body, response.code)
                }
                YouTubeSearchResult.Success(parseTrendingVideosResponse(body))
            }
        }.getOrElse { err ->
            YouTubeSearchResult.Error(err.localizedMessage ?: "Unable to load YouTube Music trending")
        }
    }

    private fun fetchVideoDetails(idsParam: String, apiKey: String): Map<String, VideoDetails> {
        if (idsParam.isBlank()) return emptyMap()
        return runCatching {
            val detailsUrl = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                .addQueryParameter("part", "contentDetails,status")
                .addQueryParameter("id", idsParam)
                .addQueryParameter("key", apiKey)
                .build()

            val request = Request.Builder()
                .url(detailsUrl)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyMap()
                val body = response.body?.string().orEmpty()
                parseVideoDetails(body)
            }
        }.getOrDefault(emptyMap())
    }

    internal fun parseSearchSnippetItems(jsonBody: String): List<Song> {
        if (jsonBody.isBlank()) return emptyList()
        val root = JSONObject(jsonBody)
        val items = root.optJSONArray("items") ?: return emptyList()
        val results = ArrayList<Song>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val videoId = item.optJSONObject("id")?.optString("videoId").orEmpty().trim()
            if (videoId.isBlank()) continue
            val snippet = item.optJSONObject("snippet") ?: continue

            val rawTitle = snippet.optString("title").trim()
            if (rawTitle.isBlank()) continue
            val title = decodeHtmlEntities(rawTitle)
            val artist = decodeHtmlEntities(snippet.optString("channelTitle").trim().ifBlank { "YouTube" })

            val thumbnails = snippet.optJSONObject("thumbnails")
            val thumbMedium = thumbnails?.optJSONObject("medium")?.optString("url").orEmpty()
            val thumbHigh = thumbnails?.optJSONObject("high")?.optString("url").orEmpty()
            val thumbDefault = thumbnails?.optJSONObject("default")?.optString("url").orEmpty()
            val standardThumb = thumbMedium.ifBlank { thumbHigh }.ifBlank { thumbDefault }
                .ifBlank { "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" }
            val highResThumb = thumbHigh.ifBlank { thumbMedium }.ifBlank { standardThumb }
                .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

            results.add(
                Song(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = "",
                    durationMs = 0L,
                    artworkUrl = standardThumb,
                    highResArtworkUrl = highResThumb,
                    source = MusicSource.YOUTUBE,
                ),
            )
        }
        return results.distinctBy { it.id }
    }

    internal fun parseTrendingVideosResponse(jsonBody: String): List<Song> {
        if (jsonBody.isBlank()) return emptyList()
        val root = JSONObject(jsonBody)
        val items = root.optJSONArray("items") ?: return emptyList()
        val results = ArrayList<Song>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val videoId = item.optString("id").trim()
            if (videoId.isBlank()) continue

            val status = item.optJSONObject("status")
            val embeddable = status?.optBoolean("embeddable", true) ?: true
            if (!embeddable) continue

            val isoDuration = item.optJSONObject("contentDetails")?.optString("duration").orEmpty()
            val durationMs = parseIso8601DurationMs(isoDuration)
            val snippet = item.optJSONObject("snippet") ?: continue
            val rawTitle = snippet.optString("title").trim()
            if (rawTitle.isBlank()) continue
            val title = decodeHtmlEntities(rawTitle)
            if (isShortOrClip(title, durationMs)) continue
            val artist = decodeHtmlEntities(snippet.optString("channelTitle").trim().ifBlank { "YouTube Music" })

            val thumbnails = snippet.optJSONObject("thumbnails")
            val thumbMedium = thumbnails?.optJSONObject("medium")?.optString("url").orEmpty()
            val thumbHigh = thumbnails?.optJSONObject("high")?.optString("url").orEmpty()
            val thumbDefault = thumbnails?.optJSONObject("default")?.optString("url").orEmpty()
            val standardThumb = thumbMedium.ifBlank { thumbHigh }.ifBlank { thumbDefault }
                .ifBlank { "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" }
            val highResThumb = thumbHigh.ifBlank { thumbMedium }.ifBlank { standardThumb }
                .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

            results.add(
                Song(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = "",
                    durationMs = durationMs,
                    artworkUrl = standardThumb,
                    highResArtworkUrl = highResThumb,
                    source = MusicSource.YOUTUBE,
                ),
            )
        }
        return results.distinctBy { it.id }
    }

    internal fun parseVideoDetails(jsonBody: String): Map<String, VideoDetails> {
        if (jsonBody.isBlank()) return emptyMap()
        val root = JSONObject(jsonBody)
        val items = root.optJSONArray("items") ?: return emptyMap()
        val map = HashMap<String, VideoDetails>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isBlank()) continue
            val isoDuration = item.optJSONObject("contentDetails")?.optString("duration").orEmpty()
            val durationMs = parseIso8601DurationMs(isoDuration)
            val status = item.optJSONObject("status")
            val embeddable = status?.optBoolean("embeddable", true) ?: true
            map[id] = VideoDetails(durationMs = durationMs, embeddable = embeddable)
        }
        return map
    }

    internal fun recordApiError(body: String, httpCode: Int): YouTubeSearchResult.Error {
        val parsed = runCatching {
            val errObj = JSONObject(body).optJSONObject("error")
            val msg = errObj?.optString("message").orEmpty()
            val reasons = errObj?.optJSONArray("errors")
            val reasonText = buildString {
                if (reasons != null) {
                    for (i in 0 until reasons.length()) {
                        append(reasons.optJSONObject(i)?.optString("reason").orEmpty())
                        append(' ')
                    }
                }
            }
            msg to reasonText
        }.getOrDefault("" to "")

        val isQuota = parsed.first.contains("quota", ignoreCase = true) ||
            parsed.second.contains("quotaExceeded", ignoreCase = true) ||
            parsed.second.contains("dailyLimitExceeded", ignoreCase = true)

        if (isQuota) {
            quotaCooldownUntilMs = clockMs() + QUOTA_COOLDOWN_MS
            return YouTubeSearchResult.Error(
                message = QUOTA_EXCEEDED_MESSAGE,
                isQuotaExceeded = true,
            )
        }

        val message = when {
            parsed.first.contains("API key", ignoreCase = true) -> "Invalid YouTube API key"
            parsed.first.isNotBlank() -> parsed.first
            else -> "YouTube search error ($httpCode)"
        }
        return YouTubeSearchResult.Error(message = message)
    }

    data class VideoDetails(
        val durationMs: Long,
        val embeddable: Boolean,
    )

    companion object {
        private const val QUOTA_COOLDOWN_MS = 10 * 60 * 1000L
        private const val QUOTA_EXCEEDED_MESSAGE = "YouTube API quota exceeded"
        private const val MIN_FULL_SONG_DURATION_MS = 75_000L
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val ISO_DURATION_REGEX = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""")
        private val SHORT_TITLE_REGEX = Regex(
            """(#shorts?\b|\bshorts\b|\byoutube\s*shorts?\b|\bwhatsapp\s*status\b|\bstatus\s*video\b|\breels?\b|\bteaser\b|\bpromo\b)""",
            RegexOption.IGNORE_CASE,
        )
        private val OFFICIAL_VIDEO_REGEX = Regex(
            """\b(official\s*(?:music\s*)?video|full\s*video(?:\s*song)?|video\s*song|music\s*video)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val STRICT_LYRIC_OR_AUDIO_REGEX = Regex(
            """(\blyrics?\b|\blyrical\b|\bwith\s*lyrics\b|\blyric\s*video\b|\blyrics\s*video\b|\btext\s*video\b|\bofficial\s*(?:lyric|lyrical|audio)\b|\bfull\s*audio\b|\baudio\s*(?:only|song|track|version)\b|\bjukebox\b|\bkaraoke\b|\bringtone\b|\b8d\s*audio\b)""",
            RegexOption.IGNORE_CASE,
        )
        private val NON_VIDEO_MUSIC_REGEX = Regex(
            """\b(official\s*audio|full\s*audio|audio\s*song|audio\s*only|lyrical|lyrics?|lyric\s*video|with\s*lyrics|jukebox|full\s*album|karaoke|instrumental|8d\s*audio|bass\s*boosted|ringtone|fan\s*made|whatsapp\s*status)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val SEQUEL_MARKER_REGEX = Regex(
            """(?<!\d)(?:\b(?:part|pt|vol|chapter|season)\s*([2-9])\b|\b(ii|iii|iv)\b|\b([2-9])\.0\b|\b([2-9])\b(?!(?:k|d|p|s)\b))""",
            RegexOption.IGNORE_CASE,
        )
        private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
        private val VINTAGE_ERA_REGEX = Regex(
            """\b(old\s*(?:is\s*gold|song|version|hindi)|classic|retro|90s|80s|70s|2000s|evergreen)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val MODERN_REMAKE_REGEX = Regex(
            """\b(recreated|remake|returns|reloaded|reprise|new\s*version)\b""",
            RegexOption.IGNORE_CASE,
        )

        internal fun isShortOrClip(title: String, durationMs: Long): Boolean {
            if (durationMs in 1L..MIN_FULL_SONG_DURATION_MS) return true
            return SHORT_TITLE_REGEX.containsMatchIn(title)
        }

        internal fun isNonVideoMusicUpload(title: String): Boolean {
            if (STRICT_LYRIC_OR_AUDIO_REGEX.containsMatchIn(title)) return true
            if (OFFICIAL_VIDEO_REGEX.containsMatchIn(title)) return false
            return NON_VIDEO_MUSIC_REGEX.containsMatchIn(title)
        }

        internal fun extractSequelMarkers(text: String): Set<String> {
            if (text.isBlank()) return emptySet()
            val cleaned = YEAR_REGEX.replace(text.lowercase(), " ")
            return SEQUEL_MARKER_REGEX.findAll(cleaned).mapNotNull { match ->
                val raw = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.lowercase() ?: return@mapNotNull null
                when (raw) {
                    "ii" -> "2"
                    "iii" -> "3"
                    "iv" -> "4"
                    else -> raw
                }
            }.toSet()
        }

        internal fun scoreMusicVideoCandidate(
            song: Song,
            targetDurationMs: Long,
            targetTitle: String = "",
            targetArtist: String = "",
            targetAlbum: String = "",
            targetYear: String = "",
        ): Int {
            var score = 0
            val title = song.title.lowercase()
            val artist = song.artist.lowercase()
            val targetCombinedLower = "$targetTitle $targetAlbum".lowercase()

            if (targetTitle.isNotBlank()) {
                val candPrimary = YouTubeTitleCleaner.normalizePhonetic(YouTubeTitleCleaner.extractPrimaryTitle(song.title))
                val targetPrimary = YouTubeTitleCleaner.normalizePhonetic(YouTubeTitleCleaner.extractPrimaryTitle(targetTitle))
                score += when {
                    targetPrimary.isNotBlank() && candPrimary == targetPrimary -> 110
                    YouTubeTitleCleaner.isTitleMatch(song.title, targetTitle) -> 85
                    else -> -140
                }
            }

            if (targetArtist.isNotBlank()) {
                val primaryArtistNorm = YouTubeTitleCleaner.normalizePhonetic(
                    YouTubeTitleCleaner.cleanChannelArtist(targetArtist).substringBefore(",").substringBefore("&"),
                )
                if (primaryArtistNorm.length >= 3) {
                    val candCombined = "${YouTubeTitleCleaner.normalizePhonetic(song.title)} ${YouTubeTitleCleaner.normalizePhonetic(song.artist)}"
                    if (candCombined.contains(primaryArtistNorm)) {
                        score += 25
                    }
                }
            }

            // Movie / Album match & Sequel / Remake separation (e.g., Bhool Bhulaiyaa vs Bhool Bhulaiyaa 3)
            val cleanAlbum = targetAlbum
                .replace(Regex("""\(\s*(?:Original\s*Motion\s*Picture\s*Soundtrack|OST|Deluxe|Soundtrack)[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .trim()
            val targetSequels = if (targetTitle.isNotBlank() || cleanAlbum.isNotBlank()) {
                extractSequelMarkers("$targetTitle $cleanAlbum")
            } else {
                emptySet()
            }
            val candSequelSource = if (cleanAlbum.isNotBlank()) {
                song.title
            } else {
                YouTubeTitleCleaner.extractPrimaryTitle(song.title)
            }
            val candSequels = extractSequelMarkers(candSequelSource)
            val extraInCand = candSequels - targetSequels
            val missingInCand = targetSequels - candSequels
            val hasSequelMismatch = (targetTitle.isNotBlank() || cleanAlbum.isNotBlank()) &&
                (extraInCand.isNotEmpty() || missingInCand.isNotEmpty())

            if (cleanAlbum.length >= 3 && !hasSequelMismatch) {
                val albumTokens = YouTubeTitleCleaner.normalizeTitleForComparison(cleanAlbum)
                    .split(" ")
                    .filter { it.length >= 3 }
                val candTitleNorm = YouTubeTitleCleaner.normalizeTitleForComparison(song.title)
                if (albumTokens.isNotEmpty() && albumTokens.all { candTitleNorm.contains(it) }) {
                    score += 75
                }
            }

            if (targetTitle.isNotBlank() || cleanAlbum.isNotBlank()) {
                if (extraInCand.isNotEmpty()) {
                    score -= 260
                } else if (missingInCand.isNotEmpty()) {
                    score -= 220
                }

                if (MODERN_REMAKE_REGEX.containsMatchIn(song.title) && !MODERN_REMAKE_REGEX.containsMatchIn(targetCombinedLower)) {
                    score -= 90
                }
            }

            // Release year & New-vs-Old edition guard
            val targetYearInt = targetYear.trim().toIntOrNull()?.takeIf { it in 1950..2035 }
            if (targetYearInt != null) {
                val candYears = YEAR_REGEX.findAll(song.title)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .filter { it in 1950..2035 }
                    .toList()
                when {
                    candYears.any { kotlin.math.abs(it - targetYearInt) <= 1 } -> score += 45
                    candYears.isNotEmpty() && candYears.none { kotlin.math.abs(it - targetYearInt) <= 2 } -> score -= 115
                }
                if (targetYearInt >= 2018 && VINTAGE_ERA_REGEX.containsMatchIn(song.title)) {
                    score -= 115
                }
            } else if (targetTitle.isNotBlank() && VINTAGE_ERA_REGEX.containsMatchIn(song.title) && !VINTAGE_ERA_REGEX.containsMatchIn(targetCombinedLower)) {
                score -= 70
            }

            val isTopic = YouTubeTitleCleaner.isTopicChannel(song.artist)
            val isNonVideo = isNonVideoMusicUpload(song.title)
            val wantsLyricsTarget = STRICT_LYRIC_OR_AUDIO_REGEX.containsMatchIn(targetCombinedLower)

            if (isTopic) {
                score -= 360
            } else if (YouTubeTitleCleaner.isRecordLabelChannel(song.artist) ||
                artist.contains("vevo") ||
                artist.contains("official")
            ) {
                score += 45
            }

            val hasFullVideo = title.contains("full video") || title.contains("full song video")
            val hasOfficialVideo = title.contains("official music video") || title.contains("official video")
            when {
                isNonVideo && !wantsLyricsTarget -> score -= 450
                hasFullVideo && hasOfficialVideo -> score += 95
                hasFullVideo -> score += 80
                hasOfficialVideo -> score += 70
                title.contains("video song") || title.contains("music video") -> score += 50
            }

            val wantsVariant = { token: String -> targetCombinedLower.contains(token) }
            if (title.contains("karaoke") || title.contains("instrumental") || title.contains("reaction") ||
                title.contains("8d") || title.contains("jukebox") || title.contains("full album") ||
                title.contains("mashup") || title.contains("making of") || title.contains("behind the scenes") ||
                title.contains("teaser") || title.contains("promo") || title.contains("dance cover") ||
                title.contains("choreography") || title.contains("ringtone") || title.contains("dialogue promo")
            ) {
                score -= 220
            }
            if ((title.contains("live") && !wantsVariant("live")) ||
                (title.contains("concert") && !wantsVariant("concert")) ||
                (title.contains("stage performance") && !wantsVariant("stage"))
            ) {
                score -= 120
            }
            if ((title.contains("cover") && !wantsVariant("cover")) ||
                (title.contains("slowed") && !wantsVariant("slowed")) ||
                (title.contains("reverb") && !wantsVariant("reverb")) ||
                ((title.contains("lofi") || title.contains("lo-fi")) && !wantsVariant("lofi") && !wantsVariant("lo-fi")) ||
                (title.contains("remix") && !wantsVariant("remix")) ||
                (title.contains("unplugged") && !wantsVariant("unplugged")) ||
                title.contains("status")
            ) {
                score -= 140
            }

            // Full-length official music videos strongly preferred over shortened promo cuts
            if (song.durationMs > 660_000L) {
                score -= 120
            } else if (!isTopic && !isNonVideo && targetDurationMs > 0L && song.durationMs > 0L) {
                val diffSec = kotlin.math.abs(song.durationMs - targetDurationMs) / 1000L
                when {
                    diffSec <= 20L -> score += 70
                    diffSec <= 45L -> score += 35
                    song.durationMs < (targetDurationMs * 0.72).toLong() -> {
                        score -= if (hasOfficialVideo || hasFullVideo) 65 else 150
                    }
                }
            }
            return score
        }

        internal fun extractYtInitialDataJson(html: String): String? {
            if (html.isBlank()) return null
            val markerIdx = html.indexOf("ytInitialData").takeIf { it >= 0 } ?: return null
            val startBrace = html.indexOf('{', startIndex = markerIdx).takeIf { it >= 0 } ?: return null
            var depth = 0
            var inString = false
            var escaped = false
            for (i in startBrace until html.length) {
                val c = html[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (inString) {
                    when (c) {
                        '\\' -> escaped = true
                        '"' -> inString = false
                    }
                    continue
                }
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(startBrace, i + 1)
                        }
                    }
                }
            }
            return null
        }

        internal fun parseLengthTextMs(lengthText: String): Long {
            val parts = lengthText.trim().split(":").mapNotNull { it.toLongOrNull() }
            return when (parts.size) {
                2 -> ((parts[0] * 60L) + parts[1]) * 1000L
                3 -> ((parts[0] * 3600L) + (parts[1] * 60L) + parts[2]) * 1000L
                else -> 0L
            }
        }

        fun parseIso8601DurationMs(iso: String): Long {
            val match = ISO_DURATION_REGEX.matchEntire(iso.trim()) ?: return 0L
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val minutes = match.groupValues[2].toLongOrNull() ?: 0L
            val seconds = match.groupValues[3].toLongOrNull() ?: 0L
            return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
        }

        fun decodeHtmlEntities(input: String): String {
            return input
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }

        private fun apiResultSongsOrNull(err: YouTubeSearchResult.Error?): List<Song>? =
            if (err == null) emptyList() else null
    }
}
