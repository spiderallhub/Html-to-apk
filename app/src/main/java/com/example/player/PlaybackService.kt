package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.data.model.EqualizerPreset
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentPreset: EqualizerPreset = EqualizerPreset.NORMAL
    private var currentBassStrength: Int = 0
    private var currentLoudnessEnabled: Boolean = false
    private var lastAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    override fun onCreate() {
        super.onCreate()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 8_000,
                /* maxBufferMs = */ 20_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .setTargetBufferBytes(5 * 1024 * 1024) // 5 MB memory cap for low-RAM TV hardware
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(AudioCacheProvider.createDataSourceFactory(this))

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }
        })

        val eqCommand = SessionCommand(ACTION_SET_EQ_PRESET, Bundle.EMPTY)
        val fxCommand = SessionCommand(ACTION_SET_AUDIO_FX, Bundle.EMPTY)
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(eqCommand)
                        .add(fxCommand)
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    val sessionId = (session.player as? ExoPlayer)?.audioSessionId ?: lastAudioSessionId
                    when (customCommand.customAction) {
                        ACTION_SET_EQ_PRESET -> {
                            val presetName = args.getString(EXTRA_EQ_PRESET).orEmpty()
                            currentPreset = runCatching { EqualizerPreset.valueOf(presetName) }
                                .getOrDefault(EqualizerPreset.NORMAL)
                            attachAudioEffects(sessionId)
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_SET_AUDIO_FX -> {
                            currentBassStrength = args.getInt(EXTRA_BASS_STRENGTH, 0).coerceIn(0, 1000)
                            currentLoudnessEnabled = args.getBoolean(EXTRA_LOUDNESS_ENABLED, false)
                            attachAudioEffects(sessionId)
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        lastAudioSessionId = audioSessionId

        // Equalizer
        if (currentPreset == EqualizerPreset.NORMAL) {
            runCatching { equalizer?.enabled = false }
        } else {
            runCatching {
                if (equalizer == null) {
                    equalizer = Equalizer(0, audioSessionId)
                }
                val eq = equalizer ?: return@runCatching
                val bands = eq.numberOfBands.toInt()
                if (bands > 0) {
                    val minLevel = eq.bandLevelRange[0].toInt()
                    val maxLevel = eq.bandLevelRange[1].toInt()
                    for (band in 0 until bands) {
                        val ratio = band.toFloat() / (bands - 1).coerceAtLeast(1).toFloat()
                        val targetNormalized = when (currentPreset) {
                            EqualizerPreset.NORMAL -> 0f
                            EqualizerPreset.BASS_BOOST -> if (ratio < 0.35f) 0.78f else if (ratio < 0.65f) 0.15f else 0.05f
                            EqualizerPreset.VOCAL -> if (ratio in 0.25f..0.75f) 0.65f else -0.15f
                            EqualizerPreset.CONCERT -> if (ratio < 0.25f || ratio > 0.75f) 0.6f else -0.1f
                            EqualizerPreset.NIGHT -> if (ratio > 0.7f) -0.45f else 0.2f
                        }
                        val level = if (targetNormalized >= 0f) {
                            (targetNormalized * maxLevel).toInt()
                        } else {
                            (-targetNormalized * minLevel).toInt()
                        }.coerceIn(minLevel, maxLevel).toShort()
                        eq.setBandLevel(band.toShort(), level)
                    }
                    eq.enabled = true
                }
            }
        }

        // Bass Boost
        runCatching {
            if (currentBassStrength <= 0) {
                bassBoost?.enabled = false
            } else {
                if (bassBoost == null) {
                    bassBoost = BassBoost(0, audioSessionId)
                }
                bassBoost?.let { bb ->
                    if (bb.strengthSupported) {
                        bb.setStrength(currentBassStrength.coerceIn(0, 1000).toShort())
                    }
                    bb.enabled = true
                }
            }
        }

        // Loudness Enhancer
        runCatching {
            if (!currentLoudnessEnabled) {
                loudnessEnhancer?.enabled = false
            } else {
                if (loudnessEnhancer == null) {
                    loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                }
                loudnessEnhancer?.let { le ->
                    le.setTargetGain(450)
                    le.enabled = true
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_SET_EQ_PRESET = "com.example.ACTION_SET_EQ_PRESET"
        const val EXTRA_EQ_PRESET = "eq_preset"
        const val ACTION_SET_AUDIO_FX = "com.example.ACTION_SET_AUDIO_FX"
        const val EXTRA_BASS_STRENGTH = "bass_strength"
        const val EXTRA_LOUDNESS_ENABLED = "loudness_enabled"
    }
}
