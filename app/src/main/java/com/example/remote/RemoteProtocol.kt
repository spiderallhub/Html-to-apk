package com.example.remote

import com.example.data.model.Song
import kotlinx.serialization.Serializable

@Serializable
data class DiscoveredTvDevice(
    val serviceName: String,
    val host: String,
    val port: Int,
)

@Serializable
enum class RemoteAction {
    STATUS,
    PLAY_QUEUE,
    TOGGLE_PLAY_PAUSE,
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    SEEK_TO,
    SEEK_BY,
    TOGGLE_LIKE,
    SET_MODE_SONG,
    SET_MODE_VIDEO,
    DPAD_UP,
    DPAD_DOWN,
    DPAD_LEFT,
    DPAD_RIGHT,
    DPAD_OK,
    NAV_BACK,
    NAV_HOME,
    VOL_UP,
    VOL_DOWN,
    TOGGLE_FULLSCREEN,
    DOWNLOAD_SONG,
    TOGGLE_SHUFFLE,
    CYCLE_REPEAT,
    SET_SPEED,
}

@Serializable
data class RemoteCommand(
    val action: RemoteAction,
    val queue: List<Song> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
    val deltaMs: Long = 0L,
    val song: Song? = null,
    val playbackSpeed: Float = 1.0f,
)

@Serializable
data class RemoteTvState(
    val deviceName: String = "Kishanfy TV",
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null,
    val likedSongIds: Set<String> = emptySet(),
    val downloadedSongIds: Set<String> = emptySet(),
    val downloadingSongIds: Set<String> = emptySet(),
    val playerMode: String = "SONG",
    val isVideoFullscreen: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: String = "OFF",
    val playbackSpeed: Float = 1.0f,
    val lastNotice: String? = null,
)
