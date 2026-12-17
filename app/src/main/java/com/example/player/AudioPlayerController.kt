package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.data.model.EqualizerPreset
import com.example.data.model.Song
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val errorMessage: String? = null,
)

class AudioPlayerController(
    private val context: Context,
    private val onRequestNextTrack: () -> Unit,
    private val onRequestPreviousTrack: () -> Unit,
    private val onPlaybackError: (Song) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var pendingPlay: Triple<Song, String, Long>? = null
    private var fadeJob: Job? = null
    private var currentSpeed: Float = 1.0f
    private var currentEqPreset: EqualizerPreset = EqualizerPreset.NORMAL
    private var currentBassStrength: Int = 0
    private var currentLoudnessEnabled: Boolean = false

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startProgressPolling() else stopProgressPolling()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val controller = mediaController
            val duration = controller?.duration?.takeIf { it > 0L }
                ?: _state.value.currentSong?.durationMs
                ?: 0L
            _state.update { it.copy(isBuffering = buffering, durationMs = duration) }

            if (playbackState == Player.STATE_ENDED) {
                onRequestNextTrack()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val currentMediaId = mediaController?.currentMediaItem?.mediaId
            val failedSong = _state.value.currentSong
            if (failedSong != null && (currentMediaId == null || currentMediaId == failedSong.id)) {
                onPlaybackError(failedSong)
            } else if (failedSong == null) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Unable to play stream (${error.errorCodeName})",
                    )
                }
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        runCatching {
            val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, sessionToken).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    runCatching {
                        val controller = future.get()
                        mediaController = controller
                        controller.addListener(playerListener)
                        syncControllerState(controller)
                        runCatching { controller.setPlaybackSpeed(currentSpeed) }
                        if (currentEqPreset != EqualizerPreset.NORMAL) {
                            sendEqPresetCommand(controller, currentEqPreset)
                        }
                        if (currentBassStrength > 0 || currentLoudnessEnabled) {
                            sendAudioFxCommand(controller, currentBassStrength, currentLoudnessEnabled)
                        }
                        pendingPlay?.let { (pendingSong, pendingUrl, pendingPosMs) ->
                            pendingPlay = null
                            playResolvedStream(pendingSong, pendingUrl, pendingPosMs)
                        }
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        }
    }

    fun setQueueContext(queue: List<Song>, index: Int, initialPositionMs: Long = 0L) {
        pendingPlay = null
        runCatching {
            mediaController?.let { controller ->
                controller.pause()
                controller.stop()
                controller.clearMediaItems()
            }
        }
        val song = queue.getOrNull(index)
        val currentVol = _state.value.volume
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = index,
                currentSong = song,
                isPlaying = false,
                isBuffering = true,
                positionMs = initialPositionMs.coerceAtLeast(0L),
                durationMs = song?.durationMs ?: 0L,
                volume = currentVol,
                errorMessage = null,
            )
        }
    }

    fun updateQueueContextOnly(queue: List<Song>, index: Int) {
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = index.coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
                currentSong = queue.getOrNull(index) ?: it.currentSong,
            )
        }
    }

    fun playResolvedStream(song: Song, streamUrl: String, startPositionMs: Long = 0L) {
        val safeStreamUrl = AudioCacheProvider.sanitizePlayableUrl(streamUrl)
        if (safeStreamUrl == null) {
            onPlaybackError(song)
            return
        }
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        _state.update {
            it.copy(
                currentSong = song,
                isBuffering = true,
                positionMs = if (safeStartMs > 0L) safeStartMs else it.positionMs,
                errorMessage = null,
            )
        }
        val controller = mediaController ?: run {
            pendingPlay = Triple(song, safeStreamUrl, safeStartMs)
            connect()
            return
        }
        pendingPlay = null
        runCatching {
            controller.volume = _state.value.volume.coerceIn(0f, 1f)

            val artworkUri = song.highResArtworkUrl
                .trim()
                .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }

            val metadata = MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setArtworkUri(artworkUri)
                .build()

            val itemBuilder = MediaItem.Builder()
                .setMediaId(song.id)
                .setUri(safeStreamUrl)
                .setMediaMetadata(metadata)

            if (
                safeStreamUrl.contains(".m3u8", ignoreCase = true) ||
                safeStreamUrl.contains("hls_variant", ignoreCase = true) ||
                safeStreamUrl.contains("hls_playlist", ignoreCase = true)
            ) {
                itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }

            val mediaItem = itemBuilder.build()

            if (safeStartMs > 0L) {
                controller.setMediaItem(mediaItem, safeStartMs)
            } else {
                controller.setMediaItem(mediaItem)
            }
            controller.prepare()
            controller.play()
        }.onFailure {
            pendingPlay = Triple(song, safeStreamUrl, safeStartMs)
            connect()
        }
    }

    fun hasLoadedMedia(): Boolean = runCatching { (mediaController?.mediaItemCount ?: 0) > 0 }.getOrDefault(false)

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        runCatching { mediaController?.volume = clamped }
        _state.update { it.copy(volume = clamped) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        currentSpeed = clamped
        runCatching { mediaController?.setPlaybackSpeed(clamped) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        currentEqPreset = preset
        val controller = mediaController ?: return
        sendEqPresetCommand(controller, preset)
    }

    fun setAudioEffects(bassStrength: Int, loudnessEnabled: Boolean) {
        currentBassStrength = bassStrength.coerceIn(0, 1000)
        currentLoudnessEnabled = loudnessEnabled
        val controller = mediaController ?: return
        sendAudioFxCommand(controller, currentBassStrength, currentLoudnessEnabled)
    }

    fun fadeInOutput(durationMs: Long) {
        fadeJob?.cancel()
        val targetVol = _state.value.volume.coerceIn(0f, 1f)
        if (durationMs <= 0L || targetVol <= 0.05f) {
            runCatching { mediaController?.volume = targetVol }
            return
        }
        fadeJob = scope.launch {
            val steps = 12
            val stepDelay = (durationMs / steps).coerceAtLeast(35L)
            for (i in 1..steps) {
                val frac = i.toFloat() / steps.toFloat()
                runCatching { mediaController?.volume = (targetVol * frac).coerceIn(0f, 1f) }
                delay(stepDelay)
            }
            runCatching { mediaController?.volume = targetVol }
        }
    }

    private fun sendEqPresetCommand(controller: MediaController, preset: EqualizerPreset) {
        runCatching {
            val args = Bundle().apply {
                putString(PlaybackService.EXTRA_EQ_PRESET, preset.name)
            }
            controller.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_EQ_PRESET, Bundle.EMPTY),
                args,
            )
        }
    }

    private fun sendAudioFxCommand(controller: MediaController, bassStrength: Int, loudnessEnabled: Boolean) {
        runCatching {
            val args = Bundle().apply {
                putInt(PlaybackService.EXTRA_BASS_STRENGTH, bassStrength)
                putBoolean(PlaybackService.EXTRA_LOUDNESS_ENABLED, loudnessEnabled)
            }
            controller.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_AUDIO_FX, Bundle.EMPTY),
                args,
            )
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        runCatching {
            if (controller.mediaItemCount == 0) return
            if (controller.isPlaying) {
                controller.pause()
            } else {
                controller.play()
            }
        }
    }

    fun pausePlayback() {
        runCatching { mediaController?.takeIf { it.isPlaying }?.pause() }
    }

    fun resumePlayback() {
        val controller = mediaController ?: return
        runCatching {
            if (controller.mediaItemCount > 0 && !controller.isPlaying) {
                controller.play()
            }
        }
    }

    fun stopAndReset() {
        pendingPlay = null
        stopProgressPolling()
        runCatching {
            mediaController?.let { controller ->
                controller.pause()
                controller.stop()
                controller.clearMediaItems()
            }
        }
        _state.value = PlayerState(volume = _state.value.volume)
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val dur = _state.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        runCatching { controller.seekTo(clamped) }
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val current = mediaController?.currentPosition ?: _state.value.positionMs
        seekTo(current + deltaMs)
    }

    fun skipNext() = onRequestNextTrack()

    fun skipPrevious() {
        val pos = mediaController?.currentPosition ?: 0L
        if (pos > 4000L) {
            seekTo(0L)
        } else {
            onRequestPreviousTrack()
        }
    }

    fun setStreamError(message: String) {
        pendingPlay = null
        runCatching {
            mediaController?.let { controller ->
                controller.pause()
                controller.stop()
                controller.clearMediaItems()
            }
        }
        _state.update { it.copy(isBuffering = false, isPlaying = false, errorMessage = message) }
    }

    private fun syncControllerState(controller: MediaController) {
        _state.update {
            it.copy(
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controller.duration.takeIf { d -> d > 0L } ?: it.durationMs,
            )
        }
        if (controller.isPlaying) startProgressPolling()
    }

    private fun startProgressPolling() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    val prev = _state.value
                    if (pos != prev.positionMs || dur != prev.durationMs) {
                        _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    fun release() {
        fadeJob?.cancel()
        stopProgressPolling()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}
