package com.example.data.model

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
enum class DownloadStorageType {
    INTERNAL,
    SD_CARD,
    CUSTOM_FOLDER,
}

@Serializable
enum class EqualizerPreset(val label: String) {
    NORMAL("Normal"),
    BASS_BOOST("Bass Boost"),
    VOCAL("Clear Vocal"),
    CONCERT("Concert Hall"),
    NIGHT("Night Soft"),
}

@Serializable
enum class LyricsFontStyle(val label: String) {
    OUTFIT("Outfit"),
    MODERN("Modern"),
    SERIF("Editorial"),
    GROTESK("Grotesk"),
}

@Serializable
enum class LyricsAnimationStyle(val label: String) {
    GLOW("Glow"),
    KARAOKE("Lift"),
    WAVE("Wave"),
}

@Serializable
enum class LyricsTextSize(val label: String) {
    COMPACT("Small"),
    NORMAL("Medium"),
    LARGE("Large"),
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

@Serializable
data class AppSettingsState(
    val storageType: DownloadStorageType = DownloadStorageType.INTERNAL,
    val customTreeUri: String = "",
    val customFolderLabel: String = "",
    val downloadQualityKbps: Int = 320,
    val autoDownloadLyrics: Boolean = true,
    val eqPreset: EqualizerPreset = EqualizerPreset.NORMAL,
    val crossfadeSeconds: Int = 0,
    val bassBoostStrength: Int = 0,
    val loudnessEnhancerEnabled: Boolean = false,
    val autoPlayQueue: Boolean = true,
    val officialVideoOnly: Boolean = true,
    val lyricsFontStyle: LyricsFontStyle = LyricsFontStyle.OUTFIT,
    val lyricsAnimationStyle: LyricsAnimationStyle = LyricsAnimationStyle.GLOW,
    val lyricsTextSize: LyricsTextSize = LyricsTextSize.NORMAL,
)

@Serializable
data class DownloadedSong(
    val song: Song,
    val localAudioPath: String,
    val localLyricsPath: String = "",
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val fileSizeBytes: Long = 0L,
    val storageType: DownloadStorageType = DownloadStorageType.INTERNAL,
    val downloadedAtMs: Long = 0L,
) {
    fun toLyricsResult(): LyricsResult = LyricsResult(
        syncedLines = syncedLines,
        plainLyrics = plainLyrics,
    )
}

data class StorageVolumeOption(
    val type: DownloadStorageType,
    val label: String,
    val pathLabel: String,
    val freeBytes: Long,
    val available: Boolean,
    val rootDir: File? = null,
)
