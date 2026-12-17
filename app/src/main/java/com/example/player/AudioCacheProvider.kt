package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.example.data.api.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@OptIn(UnstableApi::class)
object AudioCacheProvider {
    private const val MAX_AUDIO_CACHE_BYTES = 10L * 1024L * 1024L
    private const val PREBUFFER_BYTES = 96L * 1024L
    const val DEFAULT_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val streamUserAgents = ConcurrentHashMap<String, String>()

    @Volatile
    private var activeFallbackUa: String = DEFAULT_UA

    @Volatile
    private var cache: SimpleCache? = null

    fun sanitizePlayableUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val normalized = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        val lower = normalized.lowercase()
        if (lower.startsWith("file://") || lower.startsWith("content://")) {
            return normalized
        }
        return normalized.toHttpUrlOrNull()?.toString()
    }

    fun registerStreamUserAgent(streamUrl: String, userAgent: String) {
        if (streamUrl.isNotBlank() && userAgent.isNotBlank()) {
            streamUserAgents[streamUrl] = userAgent
        }
    }

    fun setActiveFallbackUserAgent(userAgent: String) {
        if (userAgent.isNotBlank()) {
            activeFallbackUa = userAgent
        }
    }

    fun getCache(context: Context): SimpleCache? {
        cache?.let { return it }
        return synchronized(this) {
            cache?.let { return it }
            val cacheDir = File(context.applicationContext.cacheDir, "aether_audio_cache")
            runCatching {
                SimpleCache(
                    cacheDir,
                    LeastRecentlyUsedCacheEvictor(MAX_AUDIO_CACHE_BYTES),
                    StandaloneDatabaseProvider(context.applicationContext),
                ).also { cache = it }
            }.getOrNull()
        }
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val okHttpFactory = OkHttpDataSource.Factory(NetworkClient.okHttp)
            .setUserAgent(DEFAULT_UA)

        val resolvingHttpUpstream = ResolvingDataSource.Factory(okHttpFactory) { dataSpec ->
            val rawUri = dataSpec.uri.toString().trim()
            val normalizedStr = if (rawUri.startsWith("//")) "https:$rawUri" else rawUri
            val parsedHttp = normalizedStr.toHttpUrlOrNull()
            val finalUri = if (parsedHttp != null) Uri.parse(parsedHttp.toString()) else dataSpec.uri
            val ua = streamUserAgents[finalUri.toString()]
                ?: streamUserAgents[rawUri]
                ?: if (normalizedStr.contains("googlevideo.com", ignoreCase = true)) activeFallbackUa else DEFAULT_UA
            dataSpec.buildUpon()
                .setUri(finalUri)
                .setHttpRequestHeaders(
                    dataSpec.httpRequestHeaders + mapOf("User-Agent" to ua),
                )
                .build()
        }

        // DefaultDataSource natively handles file://, content://, and asset:// without hitting OkHttpDataSource,
        // and delegates http:// / https:// to resolvingHttpUpstream.
        val defaultFactory = DefaultDataSource.Factory(appContext, resolvingHttpUpstream)
        val activeCache = getCache(appContext) ?: return defaultFactory
        val cacheFactory = CacheDataSource.Factory()
            .setCache(activeCache)
            .setUpstreamDataSourceFactory(defaultFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        return DataSource.Factory {
            val cacheDs = cacheFactory.createDataSource()
            val localDs = defaultFactory.createDataSource()
            object : DataSource {
                private var delegate: DataSource? = null

                override fun addTransferListener(transferListener: TransferListener) {
                    cacheDs.addTransferListener(transferListener)
                    localDs.addTransferListener(transferListener)
                }

                override fun open(dataSpec: DataSpec): Long {
                    val scheme = dataSpec.uri.scheme?.lowercase().orEmpty()
                    val selected = if (scheme == "http" || scheme == "https") cacheDs else localDs
                    delegate = selected
                    return selected.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

                override fun getUri(): Uri? = delegate?.uri

                override fun getResponseHeaders(): Map<String, List<String>> =
                    delegate?.responseHeaders.orEmpty()

                override fun close() {
                    try {
                        delegate?.close()
                    } finally {
                        delegate = null
                    }
                }
            }
        }
    }

    suspend fun prebufferHead(context: Context, streamUrl: String) = withContext(Dispatchers.IO) {
        val safeUrl = sanitizePlayableUrl(streamUrl) ?: return@withContext
        val parsedHttp = safeUrl.toHttpUrlOrNull() ?: return@withContext
        runCatching {
            val dataSource = createDataSourceFactory(context).createDataSource()
            val spec = DataSpec.Builder()
                .setUri(Uri.parse(parsedHttp.toString()))
                .setPosition(0L)
                .setLength(PREBUFFER_BYTES)
                .build()
            try {
                dataSource.open(spec)
                val buffer = ByteArray(16 * 1024)
                var totalRead = 0L
                while (totalRead < PREBUFFER_BYTES) {
                    val read = dataSource.read(buffer, 0, buffer.size)
                    if (read <= 0) break
                    totalRead += read
                }
            } finally {
                runCatching { dataSource.close() }
            }
        }
    }

    fun getCacheSizeBytes(context: Context): Long {
        val activeCache = cache
        if (activeCache != null) {
            val activeBytes = runCatching { activeCache.cacheSpace }.getOrDefault(0L)
            if (activeBytes > 0L) return activeBytes
        }
        val audioDir = File(context.applicationContext.cacheDir, "aether_audio_cache")
        return directorySizeBytes(audioDir)
    }

    fun clearAudioCache(context: Context) {
        streamUserAgents.clear()
        val activeCache = cache
        if (activeCache != null) {
            runCatching {
                val keys = activeCache.keys.toList()
                for (key in keys) {
                    runCatching { activeCache.removeResource(key) }
                }
            }
        } else {
            val audioDir = File(context.applicationContext.cacheDir, "aether_audio_cache")
            runCatching { audioDir.deleteRecursively() }
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        val children = dir.listFiles() ?: return 0L
        var sum = 0L
        for (child in children) {
            sum += directorySizeBytes(child)
        }
        return sum
    }
}
