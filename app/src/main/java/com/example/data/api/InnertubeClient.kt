package com.example.data.api

import com.example.data.model.MusicSource
import com.example.data.model.Song
import com.example.player.AudioCacheProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class StreamCandidate(
    val url: String,
    val userAgent: String = AudioCacheProvider.DEFAULT_UA,
)

class InnertubeClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = NetworkClient.okHttp

    @Volatile
    private var cachedVisitorData: String? = null

    private val pipedInstances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.yt",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.leptons.xyz",
        "https://api.piped.private.coffee",
        "https://pipedapi.nosebs.ru",
        "https://pipedapi.ducks.party",
    )

    private val invidiousInstances = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://yt.artemislena.eu",
        "https://invidious.privacyredirect.com",
        "https://yewtu.be",
    )

    private val cobaltInstances = listOf(
        "https://api.cobalt.tools",
        "https://cobalt-api.kwiatekmiki.com",
        "https://cobalt.api.timelessnesses.me",
    )

    suspend fun searchSongs(query: String, limit: Int = 18, region: String = "IN"): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val filtered = executeSearch(query = query, limit = limit, region = region, songsOnly = true)
        if (filtered.size >= 6) return@withContext filtered
        val unfiltered = executeSearch(query = query, limit = limit, region = region, songsOnly = false)
        (filtered + unfiltered).distinctBy { it.id }.take(limit)
    }

    suspend fun searchYoutubeVideos(query: String, limit: Int = 10, region: String = "IN"): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val visitorId = getOrFetchVisitorData()
            val payload = JSONObject().apply {
                put("context", webContext(visitorId, region))
                put("query", query.trim())
            }
            val requestBuilder = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", "2.20241120.01.00")
            if (!visitorId.isNullOrBlank()) {
                requestBuilder.header("X-Goog-Visitor-Id", visitorId)
            }

            client.newCall(requestBuilder.post(payload.toString().toRequestBody(jsonMediaType)).build())
                .execute()
                .use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    val body = response.body?.string().orEmpty()
                    if (body.isEmpty()) return@use emptyList()
                    parseWebVideoSearchResults(JSONObject(body), limit)
                }
        }.getOrDefault(emptyList())
    }

    private fun executeSearch(
        query: String,
        limit: Int,
        region: String,
        songsOnly: Boolean,
    ): List<Song> = runCatching {
        val visitorId = getOrFetchVisitorData()
        val payload = JSONObject().apply {
            put("context", webRemixContext(visitorId, region))
            put("query", query.trim())
            if (songsOnly) {
                put("params", "EgWKAQIIAWoKEAoQBRAKEAMQBA%3D%3D")
            }
        }
        val requestBuilder = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
            .header("User-Agent", WEB_USER_AGENT)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20241120.01.00")
        if (!visitorId.isNullOrBlank()) {
            requestBuilder.header("X-Goog-Visitor-Id", visitorId)
        }

        client.newCall(requestBuilder.post(payload.toString().toRequestBody(jsonMediaType)).build())
            .execute()
            .use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isEmpty()) return@use emptyList()
                parseSearchResults(JSONObject(body), limit)
            }
    }.getOrDefault(emptyList())

    /**
     * Collects ordered, playable full-length stream candidates in parallel across Innertube
     * mobile/VR clients, Piped, Invidious (direct + local proxy), and Cobalt audio APIs.
     */
    suspend fun resolveAudioStreamCandidates(videoId: String): List<StreamCandidate> = coroutineScope {
        val visitorId = withContext(Dispatchers.IO) { getOrFetchVisitorData() }

        // Run direct Innertube clients in parallel for minimal latency
        val innertubeDeferred = listOf(
            async(Dispatchers.IO) {
                fetchInnertubePlayerStream(
                    videoId = videoId,
                    clientContext = androidVrContext(visitorId),
                    userAgent = ANDROID_VR_USER_AGENT,
                    clientNameId = "28",
                    clientVersion = "1.61.48",
                    visitorId = visitorId,
                )?.let { StreamCandidate(it, ANDROID_VR_USER_AGENT) }
            },
            async(Dispatchers.IO) {
                fetchInnertubePlayerStream(
                    videoId = videoId,
                    clientContext = androidTestsuiteContext(visitorId),
                    userAgent = ANDROID_TESTSUITE_USER_AGENT,
                    clientNameId = "30",
                    clientVersion = "1.9",
                    visitorId = visitorId,
                )?.let { StreamCandidate(it, ANDROID_TESTSUITE_USER_AGENT) }
            },
            async(Dispatchers.IO) {
                fetchInnertubePlayerStream(
                    videoId = videoId,
                    clientContext = iosContext(visitorId),
                    userAgent = IOS_USER_AGENT,
                    clientNameId = "5",
                    clientVersion = "20.03.02",
                    visitorId = visitorId,
                )?.let { StreamCandidate(it, IOS_USER_AGENT) }
            },
            async(Dispatchers.IO) {
                fetchInnertubePlayerStream(
                    videoId = videoId,
                    clientContext = tvEmbeddedContext(visitorId),
                    userAgent = WEB_USER_AGENT,
                    clientNameId = "85",
                    clientVersion = "2.0",
                    visitorId = visitorId,
                )?.let { StreamCandidate(it, WEB_USER_AGENT) }
            },
        )

        val directResults = innertubeDeferred.awaitAll().filterNotNull()
        if (directResults.isNotEmpty()) {
            return@coroutineScope directResults.distinctBy { it.url }
        }

        // Only query community proxy backends when direct YouTube clients fail
        val proxyResults = withTimeoutOrNull(3500L) {
            resolveProxyCandidates(videoId)
        }.orEmpty()

        proxyResults.distinctBy { it.url }
    }

    private suspend fun resolveProxyCandidates(videoId: String): List<StreamCandidate> = coroutineScope {
        val pipedJobs = pipedInstances.take(3).map { base ->
            async(Dispatchers.IO) {
                fetchPipedAudioStream(base, videoId)?.let { StreamCandidate(it, WEB_USER_AGENT) }
            }
        }
        val invidiousJobs = invidiousInstances.take(3).map { base ->
            async(Dispatchers.IO) {
                fetchInvidiousAudioStreams(base, videoId).map { StreamCandidate(it, WEB_USER_AGENT) }
            }
        }
        val cobaltJobs = cobaltInstances.take(2).map { base ->
            async(Dispatchers.IO) {
                fetchCobaltAudioStream(base, videoId)?.let { StreamCandidate(it, WEB_USER_AGENT) }
            }
        }

        val all = buildList {
            addAll(pipedJobs.awaitAll().filterNotNull())
            addAll(invidiousJobs.awaitAll().flatten())
            addAll(cobaltJobs.awaitAll().filterNotNull())
        }
        all.distinctBy { it.url }
    }

    private fun getOrFetchVisitorData(): String? {
        cachedVisitorData?.let { return it }
        return runCatching {
            val payload = JSONObject().apply {
                put("context", webRemixContext(null, "IN"))
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optJSONObject("responseContext")
                    ?.optString("visitorData")
                    ?.takeIf { it.isNotBlank() }
                    ?.also { cachedVisitorData = it }
            }
        }.getOrNull()
    }

    private fun fetchInnertubePlayerStream(
        videoId: String,
        clientContext: JSONObject,
        userAgent: String,
        clientNameId: String,
        clientVersion: String,
        visitorId: String?,
    ): String? = runCatching {
        val payload = JSONObject().apply {
            put("context", clientContext)
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put(
                "playbackContext",
                JSONObject().apply {
                    put(
                        "contentPlaybackContext",
                        JSONObject().apply {
                            put("html5Preference", "HTML5_PREF_WANTS")
                        },
                    )
                },
            )
        }
        val reqBuilder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", userAgent)
            .header("Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com/")
            .header("X-Goog-Api-Format-Version", "2")
            .header("X-YouTube-Client-Name", clientNameId)
            .header("X-YouTube-Client-Version", clientVersion)
        if (!visitorId.isNullOrBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorId)
        }

        client.newCall(reqBuilder.post(payload.toString().toRequestBody(jsonMediaType)).build())
            .execute()
            .use { response ->
                if (!response.isSuccessful) return@use null
                val root = JSONObject(response.body?.string().orEmpty())
                val streamingData = root.optJSONObject("streamingData") ?: return@use null

                val adaptive = streamingData.optJSONArray("adaptiveFormats")
                var bestUrl: String? = null
                var bestBitrate = -1

                if (adaptive != null) {
                    for (i in 0 until adaptive.length()) {
                        val fmt = adaptive.optJSONObject(i) ?: continue
                        val mime = fmt.optString("mimeType")
                        if (!mime.startsWith("audio/")) continue
                        val directUrl = fmt.optString("url")
                        if (directUrl.isBlank()) continue
                        val bitrate = fmt.optInt("bitrate", 0)
                        val codecBonus = if (mime.contains("audio/mp4")) 500_000 else 0
                        val score = bitrate + codecBonus
                        if (score > bestBitrate) {
                            bestBitrate = score
                            bestUrl = directUrl
                        }
                    }
                }
                if (bestUrl != null) return@use bestUrl

                // Fallback to muxed formats if adaptive audio URL is absent
                val formats = streamingData.optJSONArray("formats")
                if (formats != null) {
                    for (i in 0 until formats.length()) {
                        val fmt = formats.optJSONObject(i) ?: continue
                        val directUrl = fmt.optString("url")
                        if (directUrl.isNotBlank()) return@use directUrl
                    }
                }

                streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() }
            }
    }.getOrNull()

    private fun fetchPipedAudioStream(baseUrl: String, videoId: String): String? = runCatching {
        val request = Request.Builder()
            .url("$baseUrl/streams/$videoId")
            .header("User-Agent", WEB_USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val root = JSONObject(response.body?.string().orEmpty())
            val streams = root.optJSONArray("audioStreams") ?: return@use null
            var bestUrl: String? = null
            var bestScore = -1
            for (i in 0 until streams.length()) {
                val stream = streams.optJSONObject(i) ?: continue
                val url = stream.optString("url")
                if (url.isBlank()) continue
                val mime = stream.optString("mimeType")
                val bitrate = stream.optInt("bitrate", 0)
                val codecBonus = if (mime.contains("mp4") || mime.contains("m4a")) 500_000 else 0
                if (bitrate + codecBonus > bestScore) {
                    bestScore = bitrate + codecBonus
                    bestUrl = url
                }
            }
            bestUrl
        }
    }.getOrNull()

    private fun fetchInvidiousAudioStreams(baseUrl: String, videoId: String): List<String> = runCatching {
        val request = Request.Builder()
            .url("$baseUrl/api/v1/videos/$videoId?fields=adaptiveFormats")
            .header("User-Agent", WEB_USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val root = JSONObject(response.body?.string().orEmpty())
            val formats = root.optJSONArray("adaptiveFormats") ?: return@use emptyList()
            var bestItag: String? = null
            var bestDirectUrl: String? = null
            var bestScore = -1
            for (i in 0 until formats.length()) {
                val fmt = formats.optJSONObject(i) ?: continue
                val type = fmt.optString("type")
                if (!type.startsWith("audio/")) continue
                val itag = fmt.optString("itag")
                val directUrl = fmt.optString("url")
                val bitrate = fmt.optString("bitrate").toIntOrNull() ?: 0
                val codecBonus = if (type.contains("mp4")) 500_000 else 0
                if (bitrate + codecBonus > bestScore) {
                    bestScore = bitrate + codecBonus
                    if (itag.isNotBlank()) bestItag = itag
                    if (directUrl.isNotBlank()) bestDirectUrl = directUrl
                }
            }
            buildList {
                bestItag?.let { add("$baseUrl/latest_version?id=$videoId&itag=$it&local=true") }
                bestDirectUrl?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

    private fun fetchCobaltAudioStream(baseUrl: String, videoId: String): String? = runCatching {
        val payload = JSONObject().apply {
            put("url", "https://www.youtube.com/watch?v=$videoId")
            put("downloadMode", "audio")
            put("audioFormat", "mp3")
            put("audioBitrate", "128")
        }
        val request = Request.Builder()
            .url(baseUrl)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("User-Agent", WEB_USER_AGENT)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val json = JSONObject(response.body?.string().orEmpty())
            val status = json.optString("status")
            if (status == "tunnel" || status == "redirect") {
                json.optString("url").takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
    }.getOrNull()

    private fun parseSearchResults(root: JSONObject, limit: Int): List<Song> {
        val songs = mutableListOf<Song>()
        val items = mutableListOf<Pair<String, JSONObject>>()
        collectMusicItems(root, items)

        for ((type, renderer) in items) {
            if (songs.size >= limit) break
            val parsed = when (type) {
                "card" -> parseCardShelfRenderer(renderer)
                else -> parseSongRenderer(renderer)
            }
            parsed?.let { songs.add(it) }
        }
        return songs.distinctBy { it.id }
    }

    private fun collectMusicItems(node: Any?, out: MutableList<Pair<String, JSONObject>>) {
        when (node) {
            is JSONObject -> {
                if (node.has("musicCardShelfRenderer")) {
                    node.optJSONObject("musicCardShelfRenderer")?.let { card ->
                        out.add("card" to card)
                        collectMusicItems(card.optJSONArray("contents"), out)
                    }
                    return
                }
                if (node.has("musicResponsiveListItemRenderer")) {
                    node.optJSONObject("musicResponsiveListItemRenderer")?.let { out.add("row" to it) }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectMusicItems(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectMusicItems(node.opt(i), out)
                }
            }
        }
    }

    private fun parseCardShelfRenderer(renderer: JSONObject): Song? {
        val videoId = renderer.optJSONObject("title")
            ?.optJSONArray("runs")
            ?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("onTap")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONArray("buttons")
                ?.optJSONObject(0)
                ?.optJSONObject("buttonRenderer")
                ?.optJSONObject("command")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val titleRuns = renderer.optJSONObject("title")?.optJSONArray("runs") ?: return null
        val title = buildString {
            for (i in 0 until titleRuns.length()) {
                append(titleRuns.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
        if (title.isBlank()) return null

        val subtitleRuns = renderer.optJSONObject("subtitle")?.optJSONArray("runs")
        val nonSeparatorRuns = buildList {
            if (subtitleRuns != null) {
                for (i in 0 until subtitleRuns.length()) {
                    val t = subtitleRuns.optJSONObject(i)?.optString("text").orEmpty().trim()
                    if (
                        t.isNotBlank() &&
                        t != "•" &&
                        t != "&" &&
                        t != "," &&
                        !t.equals("Song", ignoreCase = true) &&
                        !t.equals("Video", ignoreCase = true) &&
                        !t.equals("Single", ignoreCase = true) &&
                        !t.equals("EP", ignoreCase = true) &&
                        !t.equals("Album", ignoreCase = true)
                    ) {
                        add(t)
                    }
                }
            }
        }

        val artist = nonSeparatorRuns.firstOrNull().orEmpty().ifBlank { "Unknown Artist" }
        var durationMs = 0L
        var album = ""
        for (part in nonSeparatorRuns.drop(1)) {
            val parsedDuration = parseDurationToMs(part)
            if (parsedDuration > 0L) {
                durationMs = parsedDuration
            } else if (album.isBlank() && !part.contains("views", ignoreCase = true) && !part.contains("plays", ignoreCase = true)) {
                album = part
            }
        }

        val thumbnails = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
        val rawThumb = thumbnails?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty() else ""
        }.orEmpty()
        val highResThumb = upgradeArtworkResolution(rawThumb, videoId)

        return Song(
            id = videoId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = rawThumb.ifBlank { highResThumb },
            highResArtworkUrl = highResThumb,
            source = MusicSource.YOUTUBE_MUSIC,
        )
    }

    private fun parseWebVideoSearchResults(root: JSONObject, limit: Int): List<Song> {
        val videoRenderers = mutableListOf<JSONObject>()
        collectVideoRenderers(root, videoRenderers)
        val songs = mutableListOf<Song>()
        for (renderer in videoRenderers) {
            if (songs.size >= limit) break
            val videoId = renderer.optString("videoId").takeIf { it.isNotBlank() } ?: continue
            val titleRuns = renderer.optJSONObject("title")?.optJSONArray("runs")
            val title = buildString {
                if (titleRuns != null) {
                    for (i in 0 until titleRuns.length()) {
                        append(titleRuns.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
            }.trim()
            if (title.isBlank()) continue

            val durationText = renderer.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
            val durationMs = parseDurationToMs(durationText)
            if (durationMs in 1L..35_000L) continue

            val artist = renderer.optJSONObject("ownerText")
                ?.optJSONArray("runs")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()
                ?.ifBlank { "YouTube" }
                ?: "YouTube"

            val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            val rawThumb = thumbs?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty() else ""
            }.orEmpty()
            val highRes = upgradeArtworkResolution(rawThumb, videoId)

            songs.add(
                Song(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = "",
                    durationMs = durationMs,
                    artworkUrl = rawThumb.ifBlank { highRes },
                    highResArtworkUrl = highRes,
                    source = MusicSource.YOUTUBE_MUSIC,
                ),
            )
        }
        return songs.distinctBy { it.id }
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    node.optJSONObject("videoRenderer")?.let { out.add(it) }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectVideoRenderers(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun parseSongRenderer(renderer: JSONObject): Song? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val flexColumns = renderer.optJSONArray("flexColumns") ?: return null
        val title = extractColumnText(flexColumns.optJSONObject(0))
        if (title.isBlank()) return null

        val subtitleRuns = extractColumnRuns(flexColumns.optJSONObject(1))
        val nonSeparatorRuns = subtitleRuns.filter { raw ->
            val t = raw.trim()
            t.isNotBlank() &&
                t != "•" &&
                t != "&" &&
                t != "," &&
                !t.equals("Song", ignoreCase = true) &&
                !t.equals("Video", ignoreCase = true) &&
                !t.equals("Single", ignoreCase = true) &&
                !t.equals("EP", ignoreCase = true) &&
                !t.equals("Album", ignoreCase = true)
        }

        val artist = nonSeparatorRuns.firstOrNull().orEmpty().ifBlank { "Unknown Artist" }
        var album = ""
        var durationMs = 0L

        for (part in nonSeparatorRuns.drop(1)) {
            val parsedDuration = parseDurationToMs(part)
            if (parsedDuration > 0L) {
                durationMs = parsedDuration
            } else if (album.isBlank() && !part.contains("views", ignoreCase = true) && !part.contains("plays", ignoreCase = true)) {
                album = part
            }
        }

        val thumbnails = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")

        val rawThumb = thumbnails?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty() else ""
        }.orEmpty()

        val highResThumb = upgradeArtworkResolution(rawThumb, videoId)

        return Song(
            id = videoId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = rawThumb.ifBlank { highResThumb },
            highResArtworkUrl = highResThumb,
            source = MusicSource.YOUTUBE_MUSIC,
        )
    }

    private fun extractColumnText(columnObj: JSONObject?): String {
        val runs = columnObj?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractColumnRuns(columnObj: JSONObject?): List<String> {
        val runs = columnObj?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs") ?: return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            list.add(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return list
    }

    private fun parseDurationToMs(text: String): Long {
        val trimmed = text.trim()
        val parts = trimmed.split(":")
        if (parts.size !in 2..3) return 0L
        val numbers = parts.mapNotNull { it.toLongOrNull() }
        if (numbers.size != parts.size) return 0L
        val seconds = when (numbers.size) {
            2 -> numbers[0] * 60 + numbers[1]
            3 -> numbers[0] * 3600 + numbers[1] * 60 + numbers[2]
            else -> 0L
        }
        return seconds * 1000L
    }

    private fun upgradeArtworkResolution(rawUrl: String, videoId: String): String {
        if (rawUrl.contains("lh3.googleusercontent.com") || rawUrl.contains("yt3.ggpht.com")) {
            val base = rawUrl.substringBefore("=")
            return "$base=w544-h544-l90-rj"
        }
        if (rawUrl.contains("i.ytimg.com")) {
            return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }
        return rawUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
    }

    private fun webContext(visitorData: String?, region: String = "IN"): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB")
            put("clientVersion", "2.20241120.01.00")
            put("hl", "en")
            put("gl", region)
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
    }

    private fun webRemixContext(visitorData: String?, region: String = "IN"): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20241120.01.00")
            put("hl", "en")
            put("gl", region)
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
    }

    private fun androidVrContext(visitorData: String?): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "ANDROID_VR")
            put("clientVersion", "1.61.48")
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
    }

    private fun androidTestsuiteContext(visitorData: String?): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "ANDROID_TESTSUITE")
            put("clientVersion", "1.9")
            put("osName", "Android")
            put("osVersion", "14")
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
    }

    private fun iosContext(visitorData: String?): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "IOS")
            put("clientVersion", "20.03.02")
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iOS")
            put("osVersion", "18.2.1.22C161")
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
    }

    private fun tvEmbeddedContext(visitorData: String?): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
            put("clientVersion", "2.0")
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
        put("thirdParty", JSONObject().apply {
            put("embedUrl", "https://www.youtube.com/")
        })
    }

    companion object {
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_TESTSUITE_USER_AGENT =
            "com.google.android.youtube/1.9 (Linux; U; Android 14) gzip"
        private const val IOS_USER_AGENT =
            "com.google.ios.youtube/20.03.02 (iPhone16,2; U; CPU iOS 18_2_1 like Mac OS X;)"
    }
}
