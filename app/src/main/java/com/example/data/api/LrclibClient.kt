package com.example.data.api

import com.example.data.model.LyricLine
import com.example.data.model.LyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

class LrclibClient {
    private val client = NetworkClient.okHttp
    private val lrcTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\]""")

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): LyricsResult = withContext(Dispatchers.IO) {
        val cleanTitle = cleanMetadata(title)
        val rawArtist = cleanArtistName(artist)
        val cleanArtist = if (YouTubeTitleCleaner.isRecordLabelChannel(rawArtist)) "" else rawArtist

        // 1. Exact lookup via /api/get when artist is a real singer
        val exact = if (cleanArtist.isNotBlank()) {
            fetchExact(cleanTitle, cleanArtist, album, durationMs)
        } else {
            null
        }
        if (exact != null && exact.hasSyncedLyrics) return@withContext exact

        // 2. Fuzzy search via /api/search with artist, then title-only fallback
        val searched = searchBestMatch(cleanTitle, cleanArtist, durationMs)
            ?: if (cleanArtist.isNotBlank()) searchBestMatch(cleanTitle, "", durationMs) else null
        if (searched != null && searched.hasAnyLyrics) return@withContext searched

        exact ?: LyricsResult()
    }

    private fun fetchExact(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): LyricsResult? = runCatching {
        val urlBuilder = StringBuilder("https://lrclib.net/api/get?")
            .append("track_name=").append(encode(title))
            .append("&artist_name=").append(encode(artist))
        if (album.isNotBlank()) {
            urlBuilder.append("&album_name=").append(encode(album))
        }
        if (durationMs > 0L) {
            urlBuilder.append("&duration=").append(durationMs / 1000L)
        }

        val request = Request.Builder()
            .url(urlBuilder.toString())
            .header("User-Agent", "Kishanfy/1.0")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string().orEmpty()
            if (body.isEmpty()) return@use null
            parseLyricsObject(JSONObject(body))
        }
    }.getOrNull()

    private fun searchBestMatch(
        title: String,
        artist: String,
        durationMs: Long,
    ): LyricsResult? = runCatching {
        val query = encode("$title $artist".trim())
        val request = Request.Builder()
            .url("https://lrclib.net/api/search?q=$query")
            .header("User-Agent", "Kishanfy/1.0")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string().orEmpty()
            if (body.isEmpty()) return@use null
            val array = JSONArray(body)
            if (array.length() == 0) return@use null

            val targetDurationSec = durationMs / 1000.0
            var bestObj: JSONObject? = null
            var bestScore = Double.NEGATIVE_INFINITY

            for (i in 0 until minOf(array.length(), 10)) {
                val obj = array.optJSONObject(i) ?: continue
                val hasSynced = !obj.optString("syncedLyrics").isNullOrBlank() &&
                    obj.optString("syncedLyrics") != "null"
                val hasPlain = !obj.optString("plainLyrics").isNullOrBlank() &&
                    obj.optString("plainLyrics") != "null"
                if (!hasSynced && !hasPlain) continue

                var score = if (hasSynced) 100.0 else 20.0
                if (targetDurationSec > 0) {
                    val dur = obj.optDouble("duration", 0.0)
                    val diff = abs(dur - targetDurationSec)
                    score -= diff
                }
                if (score > bestScore) {
                    bestScore = score
                    bestObj = obj
                }
            }
            bestObj?.let { parseLyricsObject(it) }
        }
    }.getOrNull()

    private fun parseLyricsObject(obj: JSONObject): LyricsResult {
        val instrumental = obj.optBoolean("instrumental", false)
        val rawSynced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val rawPlain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val parsedLines = if (rawSynced != null) parseLrc(rawSynced) else emptyList()
        return LyricsResult(
            syncedLines = parsedLines,
            plainLyrics = rawPlain,
            isInstrumental = instrumental,
        )
    }

    fun parseLrc(rawLrc: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        for (rawLine in rawLrc.lineSequence()) {
            val matches = lrcTagRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val lyricText = lrcTagRegex.replace(rawLine, "").trim()
            if (lyricText.isBlank()) continue

            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100L
                    2 -> fracRaw.toLong() * 10L
                    else -> fracRaw.take(3).toLong()
                }
                val totalMs = (min * 60_000L) + (sec * 1000L) + ms
                lines.add(LyricLine(timeMs = totalMs, text = lyricText))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun cleanMetadata(input: String): String {
        val primary = YouTubeTitleCleaner.extractPrimaryTitle(input)
        if (primary.length >= 3) return primary
        return input
            .replace(Regex("""\s*\(.*?\)"""), "")
            .replace(Regex("""\s*\[.*?\]"""), "")
            .replace(Regex("""\s+-\s+(?:from|slowed|lofi|remix|reverb|version).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\|.*$"""), "")
            .trim()
    }

    private fun cleanArtistName(input: String): String {
        return input.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
