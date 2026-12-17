package com.example.data.repository

import android.content.Context
import com.example.data.model.AppSettingsState
import com.example.data.model.DownloadedSong
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.HomeSection
import com.example.data.model.MusicSource
import com.example.data.model.PlaylistSongItem
import com.example.data.model.SavedAlbumRecord
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.remote.DiscoveredTvDevice
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors

@Serializable
data class CachedHomePayload(
    val sections: List<HomeSection>,
    val savedAtMs: Long,
)

@Serializable
data class GuestPlaylistEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUrl: String = "",
    val visibility: String = "private",
    val songCount: Long = 0L,
    val songs: List<GuestPlaylistSongEntry> = emptyList(),
) {
    fun toUserPlaylist(): UserPlaylist = UserPlaylist(
        id = id,
        ownerId = GUEST_OWNER_ID,
        ownerName = "Guest",
        name = name,
        description = description,
        coverUrl = coverUrl,
        visibility = visibility,
        featured = false,
        songCount = songs.size.toLong().coerceAtLeast(songCount),
    )
}

@Serializable
data class GuestPlaylistSongEntry(
    val itemId: String,
    val songId: String,
    val title: String,
    val artistName: String,
    val albumName: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = MusicSource.JIOSAAVN.name,
    val audioUrl: String = "",
    val position: Long = 0L,
) {
    fun toPlaylistSongItem(playlistId: String, visibility: String): PlaylistSongItem = PlaylistSongItem(
        id = itemId,
        playlistId = playlistId,
        ownerId = GUEST_OWNER_ID,
        visibility = visibility,
        songId = songId,
        title = title,
        artistName = artistName,
        albumName = albumName,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        source = source,
        audioUrl = audioUrl,
        position = position,
    )
}

@Serializable
data class GuestSavedAlbumEntry(
    val albumId: String,
    val albumName: String,
    val artistName: String,
    val artworkUrl: String = "",
    val releaseDate: String = "",
) {
    fun toSavedAlbumRecord(): SavedAlbumRecord = SavedAlbumRecord(
        id = "guest_alb_$albumId",
        userId = GUEST_OWNER_ID,
        albumId = albumId,
        albumName = albumName,
        artistName = artistName,
        artworkUrl = artworkUrl,
        releaseDate = releaseDate,
    )
}

@Serializable
data class GuestFollowedArtistEntry(
    val artistId: String,
    val artistName: String,
    val imageUrl: String = "",
) {
    fun toFollowedArtistRecord(): FollowedArtistRecord = FollowedArtistRecord(
        id = "guest_art_$artistId",
        userId = GUEST_OWNER_ID,
        artistId = artistId,
        artistName = artistName,
        imageUrl = imageUrl,
    )
}

private const val GUEST_OWNER_ID = "guest_local"

class LocalMusicPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("aether_tv_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val diskExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var cachedLiked: List<Song>? = null

    @Volatile
    private var cachedRecent: List<Song>? = null

    @Volatile
    private var cachedHome: CachedHomePayload? = null

    @Volatile
    private var hasLoadedHomeFromDisk = false

    @Volatile
    private var cachedVideoIds: Map<String, List<String>>? = null

    @Volatile
    private var cachedConnectedDevice: DiscoveredTvDevice? = null

    @Volatile
    private var hasLoadedDeviceFromDisk = false

    @Volatile
    private var cachedRotationTick: Int? = null

    @Volatile
    private var cachedDownloads: List<DownloadedSong>? = null

    @Volatile
    private var cachedSettings: AppSettingsState? = null

    @Volatile
    private var cachedGuestMode: Boolean? = null

    @Volatile
    private var cachedGuestPlaylists: List<GuestPlaylistEntry>? = null

    @Volatile
    private var cachedGuestAlbums: List<GuestSavedAlbumEntry>? = null

    @Volatile
    private var cachedGuestArtists: List<GuestFollowedArtistEntry>? = null

    @Volatile
    private var cachedGuestSearchHistory: List<String>? = null

    fun loadGuestMode(): Boolean {
        cachedGuestMode?.let { return it }
        val loaded = prefs.getBoolean(KEY_GUEST_MODE, false)
        cachedGuestMode = loaded
        return loaded
    }

    fun saveGuestMode(enabled: Boolean) {
        cachedGuestMode = enabled
        diskExecutor.execute {
            runCatching {
                prefs.edit().putBoolean(KEY_GUEST_MODE, enabled).apply()
            }
        }
    }

    fun loadGuestPlaylists(): List<GuestPlaylistEntry> {
        cachedGuestPlaylists?.let { return it }
        val raw = prefs.getString(KEY_GUEST_PLAYLISTS, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<GuestPlaylistEntry>>(raw) }.getOrDefault(emptyList())
        cachedGuestPlaylists = parsed
        return parsed
    }

    fun saveGuestPlaylists(items: List<GuestPlaylistEntry>) {
        val snapshot = items.toList()
        cachedGuestPlaylists = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_GUEST_PLAYLISTS, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadGuestSavedAlbums(): List<GuestSavedAlbumEntry> {
        cachedGuestAlbums?.let { return it }
        val raw = prefs.getString(KEY_GUEST_SAVED_ALBUMS, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<GuestSavedAlbumEntry>>(raw) }.getOrDefault(emptyList())
        cachedGuestAlbums = parsed
        return parsed
    }

    fun saveGuestSavedAlbums(items: List<GuestSavedAlbumEntry>) {
        val snapshot = items.toList()
        cachedGuestAlbums = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_GUEST_SAVED_ALBUMS, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadGuestFollowedArtists(): List<GuestFollowedArtistEntry> {
        cachedGuestArtists?.let { return it }
        val raw = prefs.getString(KEY_GUEST_FOLLOWED_ARTISTS, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<GuestFollowedArtistEntry>>(raw) }.getOrDefault(emptyList())
        cachedGuestArtists = parsed
        return parsed
    }

    fun saveGuestFollowedArtists(items: List<GuestFollowedArtistEntry>) {
        val snapshot = items.toList()
        cachedGuestArtists = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_GUEST_FOLLOWED_ARTISTS, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadGuestSearchHistory(): List<String> {
        cachedGuestSearchHistory?.let { return it }
        val raw = prefs.getString(KEY_GUEST_SEARCH_HISTORY, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        cachedGuestSearchHistory = parsed
        return parsed
    }

    fun saveGuestSearchHistory(items: List<String>) {
        val snapshot = items.distinct().take(20)
        cachedGuestSearchHistory = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_GUEST_SEARCH_HISTORY, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadLikedSongs(): List<Song> {
        cachedLiked?.let { return it }
        val raw = prefs.getString(KEY_LIKED, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<Song>>(raw) }
            .getOrDefault(emptyList())
            .distinctBy { it.id }
        cachedLiked = parsed
        return parsed
    }

    fun saveLikedSongs(songs: List<Song>) {
        val snapshot = songs.distinctBy { it.id }.toList()
        cachedLiked = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_LIKED, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadRecentSongs(): List<Song> {
        cachedRecent?.let { return it }
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<Song>>(raw) }
            .getOrDefault(emptyList())
            .distinctBy { it.id }
        cachedRecent = parsed
        return parsed
    }

    fun saveRecentSongs(songs: List<Song>) {
        val snapshot = songs.distinctBy { it.id }.toList()
        cachedRecent = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_RECENT, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadDownloadedSongs(): List<DownloadedSong> {
        cachedDownloads?.let { return it }
        val raw = prefs.getString(KEY_DOWNLOADED_SONGS, null) ?: return emptyList()
        val parsed = runCatching { json.decodeFromString<List<DownloadedSong>>(raw) }
            .getOrDefault(emptyList())
            .distinctBy { it.song.id }
        cachedDownloads = parsed
        return parsed
    }

    fun saveDownloadedSongs(items: List<DownloadedSong>) {
        val snapshot = items.distinctBy { it.song.id }.toList()
        cachedDownloads = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_DOWNLOADED_SONGS, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadAppSettings(): AppSettingsState {
        cachedSettings?.let { return it }
        val raw = prefs.getString(KEY_APP_SETTINGS, null) ?: return AppSettingsState()
        val parsed = runCatching { json.decodeFromString<AppSettingsState>(raw) }.getOrDefault(AppSettingsState())
        cachedSettings = parsed
        return parsed
    }

    fun saveAppSettings(settings: AppSettingsState) {
        cachedSettings = settings
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_APP_SETTINGS, json.encodeToString(settings)).apply()
            }
        }
    }

    fun loadHomeSections(): CachedHomePayload? {
        if (hasLoadedHomeFromDisk) return cachedHome
        val raw = prefs.getString(KEY_HOME_CACHE, null)
        hasLoadedHomeFromDisk = true
        if (raw == null) return null
        val payload = runCatching { json.decodeFromString<CachedHomePayload>(raw) }.getOrNull() ?: return null
        val cleanSections = sanitizeHomeSections(payload.sections)
        val cleaned = payload.copy(sections = cleanSections)
        cachedHome = cleaned
        return cleaned
    }

    fun saveHomeSections(sections: List<HomeSection>, savedAtMs: Long = System.currentTimeMillis()) {
        val cleanSections = sanitizeHomeSections(sections)
        val payload = CachedHomePayload(sections = cleanSections, savedAtMs = savedAtMs)
        cachedHome = payload
        hasLoadedHomeFromDisk = true
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_HOME_CACHE, json.encodeToString(payload)).apply()
            }
        }
    }

    private fun sanitizeHomeSections(sections: List<HomeSection>): List<HomeSection> {
        return sections
            .filterNot { it.id == "yt_trending_in" || it.title.equals("YouTube Music India", ignoreCase = true) }
            .distinctBy { it.id }
            .map { section -> section.copy(songs = section.songs.distinctBy { it.id }.toList()) }
            .filter { it.songs.isNotEmpty() }
    }

    fun loadRotationTick(): Int {
        cachedRotationTick?.let { return it }
        val loaded = prefs.getInt(KEY_ROTATION_TICK, 0)
        cachedRotationTick = loaded
        return loaded
    }

    fun saveRotationTick(tick: Int) {
        cachedRotationTick = tick
        diskExecutor.execute {
            prefs.edit().putInt(KEY_ROTATION_TICK, tick).apply()
        }
    }

    fun loadVideoIdCache(): Map<String, List<String>> {
        cachedVideoIds?.let { return it }
        val raw = prefs.getString(KEY_VIDEO_ID_CACHE, null) ?: return emptyMap()
        val parsed = runCatching { json.decodeFromString<Map<String, List<String>>>(raw) }.getOrDefault(emptyMap())
        cachedVideoIds = parsed
        return parsed
    }

    fun saveVideoIdCache(cache: Map<String, List<String>>) {
        val snapshot = if (cache.size <= 300) {
            cache.mapValues { it.value.toList() }
        } else {
            cache.entries.toList().takeLast(300).associate { it.key to it.value.toList() }
        }
        cachedVideoIds = snapshot
        diskExecutor.execute {
            runCatching {
                prefs.edit().putString(KEY_VIDEO_ID_CACHE, json.encodeToString(snapshot)).apply()
            }
        }
    }

    fun loadConnectedTvDevice(): DiscoveredTvDevice? {
        if (hasLoadedDeviceFromDisk) return cachedConnectedDevice
        val raw = prefs.getString(KEY_CONNECTED_TV, null)
        hasLoadedDeviceFromDisk = true
        if (raw == null) return null
        val parsed = runCatching { json.decodeFromString<DiscoveredTvDevice>(raw) }.getOrNull()
        cachedConnectedDevice = parsed
        return parsed
    }

    fun saveConnectedTvDevice(device: DiscoveredTvDevice?) {
        cachedConnectedDevice = device
        hasLoadedDeviceFromDisk = true
        diskExecutor.execute {
            runCatching {
                if (device == null) {
                    prefs.edit().remove(KEY_CONNECTED_TV).apply()
                } else {
                    prefs.edit().putString(KEY_CONNECTED_TV, json.encodeToString(device)).apply()
                }
            }
        }
    }

    internal fun flushPendingWrites() {
        runCatching { diskExecutor.submit {}.get() }
    }

    companion object {
        private const val KEY_LIKED = "liked_songs"
        private const val KEY_RECENT = "recent_songs"
        private const val KEY_HOME_CACHE = "cached_home_sections"
        private const val KEY_CONNECTED_TV = "connected_tv_device"
        private const val KEY_ROTATION_TICK = "home_rotation_tick"
        private const val KEY_VIDEO_ID_CACHE = "youtube_video_id_cache_v5"
        private const val KEY_DOWNLOADED_SONGS = "downloaded_songs_v1"
        private const val KEY_APP_SETTINGS = "app_settings_v1"
        private const val KEY_GUEST_MODE = "guest_mode_enabled_v1"
        private const val KEY_GUEST_PLAYLISTS = "guest_playlists_v1"
        private const val KEY_GUEST_SAVED_ALBUMS = "guest_saved_albums_v1"
        private const val KEY_GUEST_FOLLOWED_ARTISTS = "guest_followed_artists_v1"
        private const val KEY_GUEST_SEARCH_HISTORY = "guest_search_history_v1"
    }
}
