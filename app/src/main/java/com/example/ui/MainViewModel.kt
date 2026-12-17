package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.AudioManager
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.api.NetworkClient
import com.example.data.api.StreamCandidate
import com.example.data.model.AppSettingsState
import com.example.data.model.DownloadStorageType
import com.example.data.model.DownloadedSong
import com.example.data.model.EqualizerPreset
import com.example.data.model.HomeSection
import com.example.data.model.LyricsAnimationStyle
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsResult
import com.example.data.model.LyricsTextSize
import com.example.data.model.MusicSource
import com.example.data.model.RepeatMode
import com.example.data.model.Song
import com.example.data.model.StorageVolumeOption
import com.example.data.repository.LocalMusicPrefs
import com.example.data.repository.MusicRepository
import com.example.data.repository.SongDownloader
import com.example.data.repository.YouTubeVideoLookupResult
import com.example.player.AudioCacheProvider
import com.example.player.AudioPlayerController
import com.example.player.PlayerState
import com.example.player.YouTubePlayerController
import com.example.remote.DiscoveredTvDevice
import com.example.remote.RemoteAction
import com.example.remote.RemoteCommand
import com.example.remote.RemoteTvState
import com.example.remote.TvNsdHelper
import com.example.remote.TvRemoteClient
import com.example.remote.TvRemoteServer
import com.example.remote.VoiceCommandParser
import com.example.remote.VoiceIntent
import com.example.ui.theme.AmbientColorExtractor
import com.example.ui.theme.AmbientPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HomeTab {
    HOME,
    LIKED,
    DOWNLOADS,
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val sections: List<HomeSection> = emptyList(),
    val errorMessage: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<Song> = emptyList(),
    val hasSearched: Boolean = false,
    val errorMessage: String? = null,
)

enum class PlaybackEngine {
    EXO,
    YOUTUBE,
}

enum class PlayerMode {
    SONG,
    VIDEO,
}

data class LyricsUiState(
    val isLoading: Boolean = false,
    val lyrics: LyricsResult = LyricsResult(),
)

data class RemoteUiState(
    val isTvDevice: Boolean = false,
    val isHosting: Boolean = false,
    val hostAddressLabel: String = "",
    val discoveredDevices: List<DiscoveredTvDevice> = emptyList(),
    val connectedDevice: DiscoveredTvDevice? = null,
    val tvState: RemoteTvState? = null,
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val connectionError: String? = null,
)

sealed interface TvNavEvent {
    data object OpenNowPlaying : TvNavEvent
    data object GoHome : TvNavEvent
    data object PressBack : TvNavEvent
    data class DispatchDpadKey(val keyCode: Int) : TvNavEvent
    data class AdjustVolume(val direction: Int) : TvNavEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val localPrefs = LocalMusicPrefs(application)
    private val repository = MusicRepository(localPrefs = localPrefs, appContext = application)
    private val remoteClient = TvRemoteClient()
    private val nsdHelper = TvNsdHelper(application)

    val imageLoader: ImageLoader = ImageLoader.Builder(application)
        .okHttpClient(NetworkClient.okHttp)
        .memoryCache {
            runCatching {
                MemoryCache.Builder(application)
                    .maxSizePercent(0.08)
                    .build()
            }.getOrNull()
        }
        .diskCache {
            runCatching {
                DiskCache.Builder()
                    .directory(application.cacheDir.resolve("aether_image_cache"))
                    .maxSizeBytes(6L * 1024L * 1024L)
                    .build()
            }.getOrNull()
        }
        .allowRgb565(true)
        .crossfade(false)
        .build()

    private val playerController = AudioPlayerController(
        context = application,
        onRequestNextTrack = { handleTrackEnded() },
        onRequestPreviousTrack = { playPrevious() },
        onPlaybackError = { failedSong -> handlePlaybackErrorFallback(failedSong) },
    )

    val youTubeController = YouTubePlayerController(
        onRequestNextTrack = { handleTrackEnded() },
        onPlaybackError = { failedSong, errorCode -> handleYouTubeErrorFallback(failedSong, errorCode) },
    )

    private val _activeEngine = MutableStateFlow(PlaybackEngine.EXO)
    val activeEngine: StateFlow<PlaybackEngine> = _activeEngine.asStateFlow()

    private val _playerMode = MutableStateFlow(PlayerMode.SONG)
    val playerMode: StateFlow<PlayerMode> = _playerMode.asStateFlow()

    private val _isResolvingVideo = MutableStateFlow(false)
    val isResolvingVideo: StateFlow<Boolean> = _isResolvingVideo.asStateFlow()

    private val _isLocalVideoFullscreen = MutableStateFlow(false)
    private val _lyricOffsetMs = MutableStateFlow(0L)
    val lyricOffsetMs: StateFlow<Long> = _lyricOffsetMs.asStateFlow()

    private val _modeNoticeMessage = MutableStateFlow<String?>(null)

    private val _homeTab = MutableStateFlow(HomeTab.HOME)
    val homeTab: StateFlow<HomeTab> = _homeTab.asStateFlow()

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _ambientPalette = MutableStateFlow(AmbientPalette())
    val ambientPalette: StateFlow<AmbientPalette> = _ambientPalette.asStateFlow()

    private val _likedSongs = MutableStateFlow<List<Song>>(
        runCatching { localPrefs.loadLikedSongs() }.getOrDefault(emptyList()),
    )
    val likedSongs: StateFlow<List<Song>> = _likedSongs.asStateFlow()

    private val _recentSongs = MutableStateFlow<List<Song>>(
        runCatching { localPrefs.loadRecentSongs() }.getOrDefault(emptyList()),
    )
    val recentSongs: StateFlow<List<Song>> = _recentSongs.asStateFlow()

    private val _downloadedSongs = MutableStateFlow<List<DownloadedSong>>(
        runCatching { localPrefs.loadDownloadedSongs() }.getOrDefault(emptyList()),
    )
    val downloadedSongs: StateFlow<List<DownloadedSong>> = _downloadedSongs.asStateFlow()

    private val _downloadProgressMap = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgressMap: StateFlow<Map<String, Float>> = _downloadProgressMap.asStateFlow()

    private val _appSettings = MutableStateFlow(
        runCatching { localPrefs.loadAppSettings() }.getOrDefault(AppSettingsState()),
    )
    val appSettings: StateFlow<AppSettingsState> = _appSettings.asStateFlow()

    private val _storageVolumes = MutableStateFlow<List<StorageVolumeOption>>(emptyList())
    val storageVolumes: StateFlow<List<StorageVolumeOption>> = _storageVolumes.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    private val _playbackSpeed = MutableStateFlow(1.0f)
    private val _sleepTimerRemainingMs = MutableStateFlow(0L)
    val sleepTimerRemainingMs: StateFlow<Long> = _sleepTimerRemainingMs.asStateFlow()
    private val _sleepEndOfTrack = MutableStateFlow(false)
    val sleepEndOfTrack: StateFlow<Boolean> = _sleepEndOfTrack.asStateFlow()

    private val _remoteState = MutableStateFlow(
        RemoteUiState(isTvDevice = TvNsdHelper.isAndroidTv(application)),
    )
    val remoteState: StateFlow<RemoteUiState> = _remoteState.asStateFlow()

    private val _tvNavigationEvents = MutableSharedFlow<TvNavEvent>(extraBufferCapacity = 12)
    val tvNavigationEvents: SharedFlow<TvNavEvent> = _tvNavigationEvents.asSharedFlow()

    private val _remoteConnectedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val remoteConnectedEvents: SharedFlow<Unit> = _remoteConnectedEvents.asSharedFlow()

    val playerState: StateFlow<PlayerState> = combine(
        playerController.state,
        youTubeController.state,
        _remoteState,
        _activeEngine,
        _modeNoticeMessage,
    ) { localState, ytState, remote, engine, notice ->
        when {
            remote.connectedDevice != null -> {
                val tv = remote.tvState
                PlayerState(
                    currentSong = tv?.currentSong,
                    queue = tv?.currentSong?.let { listOf(it) } ?: emptyList(),
                    currentIndex = if (tv?.currentSong != null) 0 else -1,
                    isPlaying = tv?.isPlaying ?: false,
                    isBuffering = tv?.isBuffering ?: false,
                    positionMs = tv?.positionMs ?: 0L,
                    durationMs = tv?.durationMs ?: 0L,
                    volume = localState.volume,
                    errorMessage = tv?.errorMessage ?: notice ?: tv?.lastNotice,
                )
            }
            engine == PlaybackEngine.YOUTUBE -> {
                if (ytState.errorMessage.isNullOrBlank() && !notice.isNullOrBlank()) {
                    ytState.copy(errorMessage = notice)
                } else {
                    ytState
                }
            }
            else -> {
                if (localState.errorMessage.isNullOrBlank() && !notice.isNullOrBlank()) {
                    localState.copy(errorMessage = notice)
                } else {
                    localState
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlayerState())

    val isRemoteConnected: StateFlow<Boolean> = _remoteState
        .map { it.connectedDevice != null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val hasActiveSong: StateFlow<Boolean> = playerState
        .map { it.currentSong != null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val effectivePlayerMode: StateFlow<PlayerMode> = combine(_playerMode, _remoteState) { localMode, remote ->
        if (remote.connectedDevice != null) {
            if (remote.tvState?.playerMode == "VIDEO") PlayerMode.VIDEO else PlayerMode.SONG
        } else {
            localMode
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerMode.SONG)

    val effectiveIsVideoFullscreen: StateFlow<Boolean> = combine(_isLocalVideoFullscreen, _remoteState) { localFull, remote ->
        if (remote.connectedDevice != null) {
            remote.tvState?.isVideoFullscreen == true
        } else {
            localFull
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val effectiveDownloadedSongIds: StateFlow<Set<String>> = combine(
        _downloadedSongs,
        _remoteState,
    ) { localDownloads, remote ->
        if (remote.connectedDevice != null) {
            remote.tvState?.downloadedSongIds.orEmpty()
        } else {
            localDownloads.map { it.song.id }.toSet()
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val effectiveDownloadingSongIds: StateFlow<Set<String>> = combine(
        _downloadProgressMap,
        _remoteState,
    ) { localProgress, remote ->
        if (remote.connectedDevice != null) {
            remote.tvState?.downloadingSongIds.orEmpty()
        } else {
            localProgress.keys
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val effectiveShuffleEnabled: StateFlow<Boolean> = combine(_shuffleEnabled, _remoteState) { local, remote ->
        if (remote.connectedDevice != null) remote.tvState?.isShuffleEnabled == true else local
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val effectiveRepeatMode: StateFlow<RepeatMode> = combine(_repeatMode, _remoteState) { local, remote ->
        if (remote.connectedDevice != null) {
            runCatching { RepeatMode.valueOf(remote.tvState?.repeatMode.orEmpty()) }.getOrDefault(RepeatMode.OFF)
        } else {
            local
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, RepeatMode.OFF)

    val effectivePlaybackSpeed: StateFlow<Float> = combine(_playbackSpeed, _remoteState) { local, remote ->
        if (remote.connectedDevice != null) remote.tvState?.playbackSpeed ?: 1.0f else local
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)

    private val remoteServer = TvRemoteServer(
        onStatusRequest = {
            withContext(Dispatchers.Main.immediate) { buildLocalTvState() }
        },
        onCommand = { command ->
            withContext(Dispatchers.Main.immediate) {
                executeIncomingRemoteCommand(command)
                buildLocalTvState()
            }
        },
    )

    private var rawCuratedSections: List<HomeSection> = emptyList()
    private var rotationTick = runCatching { localPrefs.loadRotationTick() }.getOrDefault(0)
    private var lastHomeSyncAtMs = 0L
    private var lastYouTubeSearchedQuery = ""

    private var activeCandidatesSongId: String? = null
    private var activeCandidates: List<StreamCandidate> = emptyList()
    private var activeCandidateIndex = 0
    private var activeVideoSongId: String? = null
    private var activeVideoIds: List<String> = emptyList()
    private var activeVideoIndex = 0
    private var searchedBackupForSongId: String? = null
    private var lastSyncedRemoteSongId: String? = null
    private var lastSyncedVideoLyricsKey: String? = null

    private var searchDebounceJob: Job? = null
    private var activeSearchJob: Job? = null
    private var homeLoadJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var prebufferJob: Job? = null
    private var paletteJob: Job? = null
    private var remotePollJob: Job? = null
    private var sleepTimerJob: Job? = null

    init {
        runCatching { playerController.connect() }
        runCatching { playerController.setEqualizerPreset(_appSettings.value.eqPreset) }
        runCatching {
            playerController.setAudioEffects(
                bassStrength = _appSettings.value.bassBoostStrength,
                loudnessEnabled = _appSettings.value.loudnessEnhancerEnabled,
            )
        }
        runCatching { refreshStorageVolumes() }
        runCatching { observeNsdDiscovery() }
        observeYouTubeDurationForLyrics()
        if (_remoteState.value.isTvDevice) {
            setHostingEnabled(true)
        } else {
            runCatching { localPrefs.loadConnectedTvDevice() }.getOrNull()?.let { savedDevice ->
                connectToDevice(savedDevice, openRemoteOnSuccess = false)
            }
        }

        val cachedHome = runCatching { localPrefs.loadHomeSections() }.getOrNull()
        if (cachedHome != null && cachedHome.sections.isNotEmpty()) {
            val cleanCached = cachedHome.sections
                .filterNot {
                    it.id == "recent_playing" ||
                        it.id == "yt_trending_in" ||
                        it.title.equals("YouTube Music India", ignoreCase = true)
                }
                .distinctBy { it.id }
            rawCuratedSections = cleanCached
            lastHomeSyncAtMs = cachedHome.savedAtMs
            runCatching { repository.indexYouTubeSongs(cleanCached.flatMap { it.songs }) }
            _homeState.value = HomeUiState(
                isLoading = false,
                sections = composeHomeSections(cleanCached, _recentSongs.value),
            )
            val cacheAgeMs = System.currentTimeMillis() - cachedHome.savedAtMs
            val missingYouTubeSections = repository.hasYouTubeApiKey() &&
                !repository.hasYouTubeSections(cleanCached)
            if (cacheAgeMs >= HOME_SYNC_INTERVAL_MS || missingYouTubeSections) {
                if (cacheAgeMs >= HOME_SYNC_INTERVAL_MS) {
                    rotationTick++
                    localPrefs.saveRotationTick(rotationTick)
                }
                loadHome(silent = true)
            }
        } else {
            loadHome(silent = false)
        }
        startHomeSyncLoop()
    }

    private fun observeYouTubeDurationForLyrics() {
        viewModelScope.launch {
            youTubeController.state.collect { ytState ->
                if (_activeEngine.value != PlaybackEngine.YOUTUBE || _remoteState.value.connectedDevice != null) {
                    return@collect
                }
                val song = ytState.currentSong ?: return@collect
                val ytDuration = ytState.durationMs
                if (ytDuration <= 30_000L) return@collect
                val differsSignificantly = song.durationMs <= 0L || kotlin.math.abs(ytDuration - song.durationMs) > 6_000L
                if (!differsSignificantly) return@collect
                val key = "${song.id}::${ytDuration / 1000L}"
                if (key == lastSyncedVideoLyricsKey) return@collect
                lastSyncedVideoLyricsKey = key
                val result = runCatching { repository.fetchSyncedLyricsForDuration(song, ytDuration) }.getOrNull() ?: return@collect
                if (result.syncedLines.isNotEmpty() &&
                    youTubeController.state.value.currentSong?.id == song.id &&
                    _activeEngine.value == PlaybackEngine.YOUTUBE
                ) {
                    _lyricsState.value = LyricsUiState(isLoading = false, lyrics = result)
                }
            }
        }
    }

    private fun observeNsdDiscovery() {
        viewModelScope.launch {
            nsdHelper.discoveredDevices.collect { devices ->
                _remoteState.update { it.copy(discoveredDevices = devices) }
            }
        }
        viewModelScope.launch {
            nsdHelper.isScanning.collect { scanning ->
                _remoteState.update { it.copy(isScanning = scanning) }
            }
        }
    }

    fun setHostingEnabled(enabled: Boolean) {
        if (enabled) {
            runCatching {
                val port = remoteServer.start()
                nsdHelper.startAdvertising(port)
                val ip = TvRemoteServer.getLocalIpv4Address().orEmpty()
                val label = if (ip.isNotBlank()) "$ip:$port" else ":$port"
                _remoteState.update {
                    it.copy(isHosting = true, hostAddressLabel = label, connectionError = null)
                }
            }.onFailure {
                _remoteState.update {
                    it.copy(isHosting = false, connectionError = "Unable to start TV receiver")
                }
            }
        } else {
            nsdHelper.stopAdvertising()
            remoteServer.stop()
            _remoteState.update { it.copy(isHosting = false, hostAddressLabel = "") }
        }
    }

    fun startTvDiscovery() {
        _remoteState.update { it.copy(connectionError = null) }
        nsdHelper.startDiscovery(selfPort = remoteServer.listeningPort)
    }

    fun stopTvDiscovery() {
        nsdHelper.stopDiscovery()
    }

    fun connectToDevice(
        device: DiscoveredTvDevice,
        openRemoteOnSuccess: Boolean = true,
    ) {
        viewModelScope.launch {
            _remoteState.update { it.copy(isConnecting = true, connectionError = null) }
            val initialState = remoteClient.fetchStatus(device.host, device.port)
            if (initialState != null) {
                playJob?.cancel()
                prebufferJob?.cancel()
                playerController.stopAndReset()
                youTubeController.stopAndReset()
                nsdHelper.stopDiscovery()
                localPrefs.saveConnectedTvDevice(device)
                lastSyncedRemoteSongId = null
                _remoteState.update {
                    it.copy(
                        isConnecting = false,
                        connectedDevice = device,
                        tvState = initialState,
                        connectionError = null,
                    )
                }
                syncRemoteSongMetadata(initialState.currentSong)
                if (openRemoteOnSuccess) {
                    _remoteConnectedEvents.tryEmit(Unit)
                }
                startRemoteSyncLoop(device)
            } else {
                _remoteState.update {
                    it.copy(
                        isConnecting = false,
                        connectionError = if (openRemoteOnSuccess) {
                            "Unable to connect to ${device.host}:${device.port}"
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    fun connectByIp(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            _remoteState.update { it.copy(connectionError = "Enter TV IP address") }
            return
        }
        val parts = trimmed.split(":")
        val host = parts[0].trim()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: TvRemoteServer.DEFAULT_PORT
        connectToDevice(
            DiscoveredTvDevice(
                serviceName = "Kishanfy TV ($host)",
                host = host,
                port = port,
            ),
        )
    }

    fun disconnectFromDevice() {
        remotePollJob?.cancel()
        remotePollJob = null
        lastSyncedRemoteSongId = null
        localPrefs.saveConnectedTvDevice(null)
        _remoteState.update {
            it.copy(
                connectedDevice = null,
                tvState = null,
                isConnecting = false,
                connectionError = null,
            )
        }
    }

    fun onAppForegrounded() {
        youTubeController.onHostStart()
        val now = System.currentTimeMillis()
        val missingYt = repository.hasYouTubeApiKey() && !repository.hasYouTubeSections(rawCuratedSections)
        val syncNotRunning = homeLoadJob?.isActive != true && !_homeState.value.isRefreshing
        if (syncNotRunning &&
            (rawCuratedSections.isEmpty() || now - lastHomeSyncAtMs >= HOME_SYNC_INTERVAL_MS || missingYt)
        ) {
            rotationTick++
            localPrefs.saveRotationTick(rotationTick)
            loadHome(silent = rawCuratedSections.isNotEmpty())
        }

        val device = _remoteState.value.connectedDevice
        if (device == null) {
            if (!_remoteState.value.isTvDevice && !_remoteState.value.isConnecting) {
                localPrefs.loadConnectedTvDevice()?.let { saved ->
                    connectToDevice(saved, openRemoteOnSuccess = false)
                }
            }
            return
        }
        viewModelScope.launch {
            val latest = remoteClient.fetchStatus(device.host, device.port)
            if (latest != null) {
                _remoteState.update { it.copy(tvState = latest, connectionError = null) }
                syncRemoteSongMetadata(latest.currentSong)
            }
            if (remotePollJob?.isActive != true) {
                startRemoteSyncLoop(device)
            }
        }
    }

    fun onAppBackgrounded() {
        if (_activeEngine.value == PlaybackEngine.YOUTUBE && _remoteState.value.connectedDevice == null) {
            youTubeController.onHostStop()
        }
    }

    private fun startRemoteSyncLoop(device: DiscoveredTvDevice) {
        remotePollJob?.cancel()
        remotePollJob = viewModelScope.launch {
            var failures = 0
            while (isActive && _remoteState.value.connectedDevice == device) {
                val interval = when {
                    failures > 0 -> 2500L
                    _remoteState.value.tvState?.isPlaying == true -> 550L
                    else -> 1200L
                }
                delay(interval)
                val latest = remoteClient.fetchStatus(device.host, device.port)
                if (latest != null) {
                    failures = 0
                    _remoteState.update { it.copy(tvState = latest, connectionError = null) }
                    syncRemoteSongMetadata(latest.currentSong)
                } else {
                    failures = (failures + 1).coerceAtMost(10)
                }
            }
        }
    }

    private fun syncRemoteSongMetadata(song: Song?) {
        if (song == null || song.id == lastSyncedRemoteSongId) return
        lastSyncedRemoteSongId = song.id
        updateAmbientColors(song.highResArtworkUrl)
        fetchLyricsForSong(song)
    }

    private fun sendRemoteCommandAsync(command: RemoteCommand) {
        val target = _remoteState.value.connectedDevice ?: return
        viewModelScope.launch {
            val updated = remoteClient.sendCommand(target.host, target.port, command)
            if (updated != null) {
                _remoteState.update { it.copy(tvState = updated, connectionError = null) }
                syncRemoteSongMetadata(updated.currentSong)
            }
        }
    }

    private fun buildLocalTvState(): RemoteTvState {
        val local = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.state.value
        } else {
            playerController.state.value
        }
        return RemoteTvState(
            deviceName = TvNsdHelper.defaultTvName(),
            currentSong = local.currentSong,
            isPlaying = local.isPlaying,
            isBuffering = local.isBuffering,
            positionMs = local.positionMs,
            durationMs = local.durationMs,
            errorMessage = local.errorMessage,
            likedSongIds = _likedSongs.value.map { it.id }.toSet(),
            downloadedSongIds = _downloadedSongs.value.map { it.song.id }.toSet(),
            downloadingSongIds = _downloadProgressMap.value.keys.toSet(),
            playerMode = _playerMode.value.name,
            isVideoFullscreen = _isLocalVideoFullscreen.value,
            isShuffleEnabled = _shuffleEnabled.value,
            repeatMode = _repeatMode.value.name,
            playbackSpeed = _playbackSpeed.value,
            lastNotice = _modeNoticeMessage.value,
        )
    }

    fun setLocalVideoFullscreen(fullscreen: Boolean) {
        _isLocalVideoFullscreen.value = fullscreen
    }

    fun toggleVideoFullscreen() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.TOGGLE_FULLSCREEN))
            return
        }
        _isLocalVideoFullscreen.value = !_isLocalVideoFullscreen.value
    }

    fun adjustLyricOffset(deltaMs: Long) {
        _lyricOffsetMs.value = (_lyricOffsetMs.value + deltaMs).coerceIn(-60_000L, 60_000L)
    }

    fun resetLyricOffset() {
        _lyricOffsetMs.value = 0L
    }

    fun sendTvRemoteAction(action: RemoteAction) {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = action))
        }
    }

    private fun executeIncomingRemoteCommand(command: RemoteCommand) {
        when (command.action) {
            RemoteAction.STATUS -> Unit
            RemoteAction.PLAY_QUEUE -> {
                val queue = command.queue
                val idx = command.index.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
                if (queue.isNotEmpty()) {
                    startPlaybackAt(queue, idx)
                    _tvNavigationEvents.tryEmit(TvNavEvent.OpenNowPlaying)
                }
            }
            RemoteAction.TOGGLE_PLAY_PAUSE -> toggleLocalPlayPause()
            RemoteAction.PLAY -> {
                val active = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.state.value
                } else {
                    playerController.state.value
                }
                val hasMedia = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.hasLoadedMedia()
                } else {
                    playerController.hasLoadedMedia()
                }
                if (!hasMedia) {
                    val song = active.currentSong
                    if (song != null) {
                        val queue = active.queue.ifEmpty { listOf(song) }
                        val idx = active.currentIndex.takeIf { it in queue.indices } ?: 0
                        startPlaybackAt(queue, idx)
                        _tvNavigationEvents.tryEmit(TvNavEvent.OpenNowPlaying)
                    }
                } else if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.play()
                } else {
                    playerController.resumePlayback()
                }
            }
            RemoteAction.PAUSE -> {
                if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.pause()
                } else {
                    playerController.pausePlayback()
                }
            }
            RemoteAction.NEXT -> playLocalNext()
            RemoteAction.PREVIOUS -> playLocalPrevious()
            RemoteAction.SEEK_TO -> {
                if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.seekTo(command.positionMs)
                } else {
                    playerController.seekTo(command.positionMs)
                }
            }
            RemoteAction.SEEK_BY -> {
                if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                    youTubeController.seekBy(command.deltaMs)
                } else {
                    playerController.seekBy(command.deltaMs)
                }
            }
            RemoteAction.TOGGLE_LIKE -> {
                val targetSong = command.song ?: playerState.value.currentSong
                if (targetSong != null) {
                    toggleLocalLike(targetSong)
                }
            }
            RemoteAction.SET_MODE_SONG -> {
                _isLocalVideoFullscreen.value = false
                switchPlayerMode(PlayerMode.SONG)
            }
            RemoteAction.SET_MODE_VIDEO -> switchPlayerMode(PlayerMode.VIDEO)
            RemoteAction.TOGGLE_FULLSCREEN -> {
                val enterFullscreen = !_isLocalVideoFullscreen.value
                if (enterFullscreen && _playerMode.value != PlayerMode.VIDEO) {
                    switchPlayerMode(PlayerMode.VIDEO)
                }
                _isLocalVideoFullscreen.value = enterFullscreen
                if (enterFullscreen) {
                    _tvNavigationEvents.tryEmit(TvNavEvent.OpenNowPlaying)
                }
            }
            RemoteAction.DPAD_UP -> _tvNavigationEvents.tryEmit(TvNavEvent.DispatchDpadKey(KeyEvent.KEYCODE_DPAD_UP))
            RemoteAction.DPAD_DOWN -> _tvNavigationEvents.tryEmit(TvNavEvent.DispatchDpadKey(KeyEvent.KEYCODE_DPAD_DOWN))
            RemoteAction.DPAD_LEFT -> _tvNavigationEvents.tryEmit(TvNavEvent.DispatchDpadKey(KeyEvent.KEYCODE_DPAD_LEFT))
            RemoteAction.DPAD_RIGHT -> _tvNavigationEvents.tryEmit(TvNavEvent.DispatchDpadKey(KeyEvent.KEYCODE_DPAD_RIGHT))
            RemoteAction.DPAD_OK -> _tvNavigationEvents.tryEmit(TvNavEvent.DispatchDpadKey(KeyEvent.KEYCODE_DPAD_CENTER))
            RemoteAction.NAV_BACK -> _tvNavigationEvents.tryEmit(TvNavEvent.PressBack)
            RemoteAction.NAV_HOME -> _tvNavigationEvents.tryEmit(TvNavEvent.GoHome)
            RemoteAction.VOL_UP -> _tvNavigationEvents.tryEmit(TvNavEvent.AdjustVolume(AudioManager.ADJUST_RAISE))
            RemoteAction.VOL_DOWN -> _tvNavigationEvents.tryEmit(TvNavEvent.AdjustVolume(AudioManager.ADJUST_LOWER))
            RemoteAction.DOWNLOAD_SONG -> {
                val targetSong = command.song ?: playerState.value.currentSong
                if (targetSong != null) {
                    startLocalDownload(targetSong)
                }
            }
            RemoteAction.TOGGLE_SHUFFLE -> _shuffleEnabled.value = !_shuffleEnabled.value
            RemoteAction.CYCLE_REPEAT -> cycleLocalRepeatMode()
            RemoteAction.SET_SPEED -> applyLocalPlaybackSpeed(command.playbackSpeed)
        }
    }

    private fun startHomeSyncLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(HOME_SYNC_INTERVAL_MS)
                rotationTick++
                localPrefs.saveRotationTick(rotationTick)
                loadHome(silent = true)
            }
        }
    }

    fun refreshHome() {
        if (_homeState.value.isRefreshing) return
        homeLoadJob?.cancel()
        homeLoadJob = viewModelScope.launch {
            _homeState.update { it.copy(isRefreshing = true) }
            rotationTick++
            localPrefs.saveRotationTick(rotationTick)
            val freshSections = runCatching { repository.loadCuratedHomeSections(rotationTick) }
                .getOrDefault(emptyList())
            val sections = mergePreservingCachedYouTubeSections(freshSections, rawCuratedSections)
            if (sections.isNotEmpty()) {
                val now = System.currentTimeMillis()
                lastHomeSyncAtMs = now
                rawCuratedSections = sections
                localPrefs.saveHomeSections(sections, savedAtMs = now)
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        sections = composeHomeSections(sections, _recentSongs.value),
                        errorMessage = null,
                    )
                }
            } else {
                _homeState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun loadHome(silent: Boolean = false) {
        if (homeLoadJob?.isActive == true) return
        homeLoadJob = viewModelScope.launch {
            if (!silent && rawCuratedSections.isEmpty()) {
                _homeState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            val freshSections = runCatching { repository.loadCuratedHomeSections(rotationTick) }
                .getOrDefault(emptyList())
            val sections = mergePreservingCachedYouTubeSections(freshSections, rawCuratedSections)
            if (sections.isNotEmpty()) {
                val now = System.currentTimeMillis()
                lastHomeSyncAtMs = now
                rawCuratedSections = sections
                localPrefs.saveHomeSections(sections, savedAtMs = now)
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        sections = composeHomeSections(sections, _recentSongs.value),
                        errorMessage = null,
                    )
                }
            } else if (rawCuratedSections.isEmpty()) {
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Unable to reach music catalog. Check network connection.",
                    )
                }
            }
        }
    }

    private fun mergePreservingCachedYouTubeSections(
        fresh: List<HomeSection>,
        previous: List<HomeSection>,
    ): List<HomeSection> {
        val cleanFresh = fresh
            .filterNot {
                it.id == "recent_playing" ||
                    it.id == "yt_trending_in" ||
                    it.title.equals("YouTube Music India", ignoreCase = true)
            }
            .distinctBy { it.id }
            .map { s -> s.copy(songs = s.songs.distinctBy { it.id }) }
        if (cleanFresh.isEmpty()) {
            return previous
                .filterNot { it.id == "yt_trending_in" || it.title.equals("YouTube Music India", ignoreCase = true) }
                .distinctBy { it.id }
        }
        if (repository.hasYouTubeSections(cleanFresh)) return cleanFresh
        val cachedYt = previous
            .filter { it.id.startsWith("yt_") && it.id != "yt_trending_in" && it.songs.isNotEmpty() }
            .distinctBy { it.id }
        if (cachedYt.isEmpty()) return cleanFresh
        val merged = cleanFresh.toMutableList()
        merged.add(0, cachedYt.first())
        if (cachedYt.size > 1) {
            merged.add(minOf(3, merged.size), cachedYt[1])
        }
        if (cachedYt.size > 2) {
            merged.add(minOf(5, merged.size), cachedYt[2])
        }
        return merged.distinctBy { it.id }
    }

    private fun composeHomeSections(
        curated: List<HomeSection>,
        recents: List<Song>,
    ): List<HomeSection> {
        val base = curated
            .filterNot {
                it.id == "recent_playing" ||
                    it.id == "yt_trending_in" ||
                    it.title.equals("YouTube Music India", ignoreCase = true)
            }
            .distinctBy { it.id }
            .map { section -> section.copy(songs = section.songs.distinctBy { it.id }) }
        val uniqueRecents = recents.distinctBy { it.id }
        if (uniqueRecents.isEmpty()) return base
        val recentSection = HomeSection(
            id = "recent_playing",
            title = "Recently Played",
            songs = uniqueRecents,
        )
        val combined = base.toMutableList()
        val insertIndex = minOf(2, combined.size)
        combined.add(insertIndex, recentSection)
        return combined.distinctBy { it.id }
    }

    fun selectHomeTab(tab: HomeTab) {
        val alreadyOnHome = _homeTab.value == HomeTab.HOME && tab == HomeTab.HOME && _searchState.value.query.isBlank()
        _homeTab.value = tab
        if (_searchState.value.query.isNotBlank()) {
            clearSearch()
        } else if (alreadyOnHome) {
            refreshHome()
        }
    }

    fun toggleLike(song: Song) {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.TOGGLE_LIKE, song = song))
            return
        }
        toggleLocalLike(song)
    }

    private fun toggleLocalLike(song: Song) {
        val current = _likedSongs.value
        val exists = current.any { it.id == song.id }
        val updated = if (exists) {
            current.filterNot { it.id == song.id }
        } else {
            listOf(song) + current
        }
        _likedSongs.value = updated
        localPrefs.saveLikedSongs(updated)
    }

    private fun recordRecentSong(song: Song) {
        val updated = (listOf(song) + _recentSongs.value.filterNot { it.id == song.id }).take(16)
        _recentSongs.value = updated
        localPrefs.saveRecentSongs(updated)
        if (rawCuratedSections.isNotEmpty()) {
            _homeState.update {
                it.copy(sections = composeHomeSections(rawCuratedSections, updated))
            }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchState.update { it.copy(query = newQuery) }
        searchDebounceJob?.cancel()
        activeSearchJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.isBlank()) {
            _searchState.update { it.copy(isSearching = false, results = emptyList(), hasSearched = false) }
            return
        }
        searchDebounceJob = viewModelScope.launch {
            delay(260L)
            _searchState.update { it.copy(isSearching = it.results.isEmpty(), hasSearched = true, errorMessage = null) }
            val fastResults = repository.searchFastCatalog(trimmed)
            if (_searchState.value.query.trim() == trimmed) {
                _searchState.update {
                    it.copy(
                        isSearching = false,
                        results = fastResults.ifEmpty { it.results },
                        hasSearched = true,
                        errorMessage = null,
                    )
                }
            }

            if (trimmed.length >= 3 &&
                !trimmed.equals(lastYouTubeSearchedQuery, ignoreCase = true) &&
                repository.getCachedYouTubeSearch(trimmed) == null
            ) {
                delay(650L)
                lastYouTubeSearchedQuery = trimmed
                val merged = repository.mergeYouTubeSearch(trimmed, fastResults)
                if (_searchState.value.query.trim() == trimmed) {
                    _searchState.update {
                        it.copy(
                            isSearching = false,
                            results = merged.songs.ifEmpty { it.results },
                            errorMessage = merged.errorMessage,
                        )
                    }
                }
            }
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        searchDebounceJob?.cancel()
        activeSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        lastYouTubeSearchedQuery = trimmed
        activeSearchJob = viewModelScope.launch { executeSearch(trimmed) }
    }

    fun handleVoiceInput(spokenText: String) {
        val connected = _remoteState.value.connectedDevice
        if (connected == null) {
            onSearchQueryChanged(spokenText)
            submitSearch(spokenText)
            return
        }

        when (val intent = VoiceCommandParser.parse(spokenText)) {
            is VoiceIntent.Command -> {
                sendRemoteCommandAsync(RemoteCommand(action = intent.action))
            }
            is VoiceIntent.PlayQuery -> {
                searchDebounceJob?.cancel()
                activeSearchJob?.cancel()
                _searchState.update {
                    it.copy(query = intent.query, isSearching = true, hasSearched = true)
                }
                activeSearchJob = viewModelScope.launch {
                    val results = repository.searchGlobalSongs(intent.query)
                    if (_searchState.value.query.trim() == intent.query.trim()) {
                        _searchState.update { it.copy(isSearching = false, results = results) }
                    }
                    val topTrack = results.firstOrNull()
                    if (topTrack != null) {
                        playSongFromList(topTrack, results)
                    }
                }
            }
            is VoiceIntent.SearchQuery -> {
                onSearchQueryChanged(intent.query)
                submitSearch(intent.query)
            }
        }
    }

    private suspend fun executeSearch(query: String) {
        _searchState.update { it.copy(isSearching = true, hasSearched = true, errorMessage = null) }
        val outcome = repository.searchWithStatus(query)
        if (_searchState.value.query.trim() == query.trim()) {
            _searchState.update {
                it.copy(
                    isSearching = false,
                    results = outcome.songs,
                    errorMessage = outcome.errorMessage,
                )
            }
        }
    }

    fun clearSearch() {
        searchDebounceJob?.cancel()
        activeSearchJob?.cancel()
        _searchState.value = SearchUiState()
    }

    fun playSongFromList(song: Song, queue: List<Song>) {
        val safeQueue = queue.ifEmpty { listOf(song) }
        val index = safeQueue.indexOfFirst { it.id == song.id }.takeIf { it >= 0 } ?: 0

        if (_remoteState.value.connectedDevice != null) {
            playJob?.cancel()
            prebufferJob?.cancel()
            playerController.stopAndReset()
            youTubeController.stopAndReset()
            recordRecentSong(song)
            updateAmbientColors(song.highResArtworkUrl)
            fetchLyricsForSong(song)
            lastSyncedRemoteSongId = song.id
            _lyricOffsetMs.value = 0L
            sendRemoteCommandAsync(
                RemoteCommand(
                    action = RemoteAction.PLAY_QUEUE,
                    queue = safeQueue,
                    index = index,
                ),
            )
            return
        }
        startPlaybackAt(safeQueue, index, preferredMode = PlayerMode.SONG)
    }

    private fun fetchLyricsForSong(song: Song) {
        lyricsJob?.cancel()
        lastSyncedVideoLyricsKey = null
        _lyricOffsetMs.value = 0L
        lyricsJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState(isLoading = true)
            val result = repository.fetchSyncedLyrics(song)
            _lyricsState.value = LyricsUiState(isLoading = false, lyrics = result)
        }
    }

    private fun showTemporaryNotice(message: String) {
        _modeNoticeMessage.value = message
        viewModelScope.launch {
            delay(2800L)
            if (_modeNoticeMessage.value == message) {
                _modeNoticeMessage.value = null
            }
        }
    }

    fun switchPlayerMode(targetMode: PlayerMode) {
        if (_remoteState.value.connectedDevice != null) {
            val remoteAction = if (targetMode == PlayerMode.VIDEO) {
                RemoteAction.SET_MODE_VIDEO
            } else {
                RemoteAction.SET_MODE_SONG
            }
            sendRemoteCommandAsync(RemoteCommand(action = remoteAction))
            return
        }
        val currentState = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.state.value
        } else {
            playerController.state.value
        }
        val song = currentState.currentSong ?: return
        val queue = currentState.queue.ifEmpty { listOf(song) }
        val index = currentState.currentIndex.takeIf { it in queue.indices } ?: 0
        val currentPosMs = currentState.positionMs.coerceAtLeast(0L)

        if (targetMode == PlayerMode.VIDEO && _playerMode.value == PlayerMode.VIDEO &&
            _activeEngine.value == PlaybackEngine.YOUTUBE
        ) {
            return
        }
        if (targetMode == PlayerMode.SONG && _playerMode.value == PlayerMode.SONG &&
            _activeEngine.value == PlaybackEngine.EXO
        ) {
            return
        }

        playJob?.cancel()
        _modeNoticeMessage.value = null

        if (targetMode == PlayerMode.VIDEO) {
            _playerMode.value = PlayerMode.VIDEO
            _isResolvingVideo.value = true
            playJob = viewModelScope.launch {
                try {
                    when (
                        val lookup = repository.findYouTubeVideoCandidates(
                            song = song,
                            strictOfficialOnly = _appSettings.value.officialVideoOnly,
                        )
                    ) {
                        is YouTubeVideoLookupResult.Found -> {
                            val resumePosMs = if (_activeEngine.value == PlaybackEngine.EXO) {
                                playerController.state.value.positionMs.coerceAtLeast(currentPosMs)
                            } else {
                                currentPosMs
                            }
                            _isResolvingVideo.value = false
                            playerController.stopAndReset()
                            activeVideoSongId = song.id
                            activeVideoIds = lookup.videoIds
                            activeVideoIndex = 0
                            _activeEngine.value = PlaybackEngine.YOUTUBE
                            youTubeController.playSong(
                                displaySong = song,
                                videoId = lookup.videoIds.first(),
                                queue = queue,
                                index = index,
                                startPositionMs = resumePosMs,
                            )
                        }
                        is YouTubeVideoLookupResult.Unavailable -> {
                            _isResolvingVideo.value = false
                            _playerMode.value = PlayerMode.SONG
                            showTemporaryNotice(lookup.message)
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    _isResolvingVideo.value = false
                    _playerMode.value = PlayerMode.SONG
                    showTemporaryNotice("Unable to open video right now")
                }
            }
        } else {
            _isLocalVideoFullscreen.value = false
            _isResolvingVideo.value = false
            _lyricOffsetMs.value = 0L
            playJob = viewModelScope.launch {
                try {
                    val enriched = if (song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) {
                        runCatching { repository.enrichYouTubeSong(song) }.getOrDefault(song)
                    } else {
                        song
                    }
                    val candidates = repository.findCoverAudioCandidates(enriched)
                    if (candidates.isEmpty()) {
                        _playerMode.value = PlayerMode.VIDEO
                        showTemporaryNotice("Video only track")
                        return@launch
                    }
                    if (enriched.title != song.title || enriched.artist != song.artist || enriched.album != song.album) {
                        fetchLyricsForSong(enriched)
                    }
                    if (enriched.highResArtworkUrl != song.highResArtworkUrl) {
                        updateAmbientColors(enriched.highResArtworkUrl)
                    }
                    val resumePosMs = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                        youTubeController.state.value.positionMs.coerceAtLeast(currentPosMs)
                    } else {
                        currentPosMs
                    }
                    youTubeController.stopAndReset()
                    activeVideoSongId = null
                    activeVideoIds = emptyList()
                    activeVideoIndex = 0
                    _playerMode.value = PlayerMode.SONG
                    _activeEngine.value = PlaybackEngine.EXO
                    playerController.setQueueContext(queue, index, initialPositionMs = resumePosMs)
                    val firstCandidate = candidates.first()
                    activeCandidatesSongId = enriched.id
                    activeCandidates = candidates
                    activeCandidateIndex = 0
                    AudioCacheProvider.registerStreamUserAgent(firstCandidate.url, firstCandidate.userAgent)
                    AudioCacheProvider.setActiveFallbackUserAgent(firstCandidate.userAgent)
                    playerController.playResolvedStream(enriched, firstCandidate.url, startPositionMs = resumePosMs)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    showTemporaryNotice("Unable to switch playback mode")
                }
            }
        }
    }

    private fun startPlaybackAt(
        queue: List<Song>,
        index: Int,
        preferredMode: PlayerMode = _playerMode.value,
        startPositionMs: Long = 0L,
    ) {
        val song = queue.getOrNull(index) ?: return
        activeCandidatesSongId = song.id
        activeCandidates = emptyList()
        activeCandidateIndex = 0
        activeVideoSongId = song.id
        activeVideoIds = emptyList()
        activeVideoIndex = 0
        searchedBackupForSongId = null
        _modeNoticeMessage.value = null
        _isResolvingVideo.value = false
        if (preferredMode != PlayerMode.VIDEO) {
            _isLocalVideoFullscreen.value = false
        }

        playJob?.cancel()
        prebufferJob?.cancel()
        recordRecentSong(song)
        updateAmbientColors(song.highResArtworkUrl)
        fetchLyricsForSong(song)

        _playerMode.value = preferredMode

        if (preferredMode == PlayerMode.VIDEO) {
            playerController.stopAndReset()
            _activeEngine.value = PlaybackEngine.YOUTUBE
            if ((song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) &&
                !repository.isYouTubeNonVideoUpload(song)
            ) {
                activeVideoIds = listOf(song.id)
                activeVideoIndex = 0
                youTubeController.playSong(song, song.id, queue, index, startPositionMs)
            } else {
                _isResolvingVideo.value = true
                playJob = viewModelScope.launch {
                    try {
                        when (
                            val lookup = repository.findYouTubeVideoCandidates(
                                song = song,
                                strictOfficialOnly = _appSettings.value.officialVideoOnly,
                            )
                        ) {
                            is YouTubeVideoLookupResult.Found -> {
                                _isResolvingVideo.value = false
                                activeVideoSongId = song.id
                                activeVideoIds = lookup.videoIds
                                activeVideoIndex = 0
                                youTubeController.playSong(
                                    displaySong = song,
                                    videoId = lookup.videoIds.first(),
                                    queue = queue,
                                    index = index,
                                    startPositionMs = startPositionMs,
                                )
                            }
                            is YouTubeVideoLookupResult.Unavailable -> {
                                _isResolvingVideo.value = false
                                startAudioPlayback(song, queue, index, startPositionMs, autoFallbackToVideo = false)
                            }
                        }
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        _isResolvingVideo.value = false
                        startAudioPlayback(song, queue, index, startPositionMs, autoFallbackToVideo = false)
                    }
                }
            }
            return
        }

        startAudioPlayback(song, queue, index, startPositionMs, autoFallbackToVideo = true)
    }

    private fun startAudioPlayback(
        song: Song,
        queue: List<Song>,
        index: Int,
        startPositionMs: Long,
        autoFallbackToVideo: Boolean,
    ) {
        youTubeController.stopAndReset()
        _playerMode.value = PlayerMode.SONG
        _activeEngine.value = PlaybackEngine.EXO
        playerController.setQueueContext(queue, index, initialPositionMs = startPositionMs)

        playJob = viewModelScope.launch {
            try {
                val displaySong = if (song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) {
                    runCatching { repository.enrichYouTubeSong(song) }.getOrDefault(song)
                } else {
                    song
                }
                if (displaySong.title != song.title || displaySong.artist != song.artist || displaySong.album != song.album) {
                    fetchLyricsForSong(displaySong)
                }
                if (displaySong.highResArtworkUrl != song.highResArtworkUrl) {
                    updateAmbientColors(displaySong.highResArtworkUrl)
                    recordRecentSong(displaySong)
                }

                val candidates = repository.findCoverAudioCandidates(displaySong)
                if (candidates.isEmpty()) {
                    if (autoFallbackToVideo &&
                        (displaySong.source == MusicSource.YOUTUBE || displaySong.source == MusicSource.YOUTUBE_MUSIC)
                    ) {
                        playerController.stopAndReset()
                        _playerMode.value = PlayerMode.VIDEO
                        _activeEngine.value = PlaybackEngine.YOUTUBE
                        activeVideoSongId = displaySong.id
                        activeVideoIds = listOf(displaySong.id)
                        activeVideoIndex = 0
                        youTubeController.playSong(displaySong, displaySong.id, queue, index, startPositionMs)
                    } else {
                        playerController.setStreamError("Unable to load ${displaySong.title}")
                    }
                    return@launch
                }

                val firstCandidate = candidates.first()
                activeCandidatesSongId = displaySong.id
                activeCandidates = candidates
                activeCandidateIndex = 0
                AudioCacheProvider.registerStreamUserAgent(firstCandidate.url, firstCandidate.userAgent)
                AudioCacheProvider.setActiveFallbackUserAgent(firstCandidate.userAgent)
                playerController.playResolvedStream(displaySong, firstCandidate.url, startPositionMs = startPositionMs)
                val crossfadeSec = _appSettings.value.crossfadeSeconds
                if (crossfadeSec > 0 && startPositionMs == 0L) {
                    playerController.fadeInOutput(crossfadeSec * 1000L)
                }

                val nextSong = queue.getOrNull(index + 1)
                if (nextSong != null && nextSong.source == MusicSource.JIOSAAVN) {
                    prebufferJob = launch {
                        delay(4000L)
                        val nextCandidates = runCatching { repository.resolveStreamCandidates(nextSong) }
                            .getOrDefault(emptyList())
                        val nextFirst = nextCandidates.firstOrNull()
                        if (nextFirst != null && nextFirst.url.isNotBlank()) {
                            AudioCacheProvider.registerStreamUserAgent(nextFirst.url, nextFirst.userAgent)
                            runCatching { AudioCacheProvider.prebufferHead(getApplication(), nextFirst.url) }
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                playerController.setStreamError("Unable to load ${song.title}")
            }
        }
    }

    private fun handlePlaybackErrorFallback(failedSong: Song) {
        if (activeCandidatesSongId != failedSong.id) return
        if (activeCandidateIndex + 1 < activeCandidates.size) {
            activeCandidateIndex++
            val nextCandidate = activeCandidates[activeCandidateIndex]
            AudioCacheProvider.registerStreamUserAgent(nextCandidate.url, nextCandidate.userAgent)
            AudioCacheProvider.setActiveFallbackUserAgent(nextCandidate.userAgent)
            playerController.playResolvedStream(failedSong, nextCandidate.url)
        } else {
            playerController.setStreamError("Unable to play ${failedSong.title}")
        }
    }

    private fun handleYouTubeErrorFallback(failedSong: Song?, errorCode: Int) {
        val song = failedSong ?: return
        if (activeVideoSongId != song.id) return
        val ytState = youTubeController.state.value
        val queue = ytState.queue.ifEmpty { listOf(song) }
        val index = ytState.currentIndex.takeIf { it in queue.indices } ?: 0
        val resumePosMs = ytState.positionMs.coerceAtLeast(0L)

        if (activeVideoIndex + 1 < activeVideoIds.size) {
            activeVideoIndex++
            val nextVideoId = activeVideoIds[activeVideoIndex]
            youTubeController.playSong(
                displaySong = song,
                videoId = nextVideoId,
                queue = queue,
                index = index,
                startPositionMs = resumePosMs,
            )
            return
        }

        val currentFailedId = activeVideoIds.getOrNull(activeVideoIndex) ?: song.id
        val isRestrictedOrUnavailable = errorCode in setOf(2, 5, 100, 101, 150, 152, 153)
        if (isRestrictedOrUnavailable && searchedBackupForSongId != song.id) {
            searchedBackupForSongId = song.id
            playJob?.cancel()
            playJob = viewModelScope.launch {
                val backupIds = runCatching {
                    repository.searchBackupYouTubeVideos(song, excludeVideoId = currentFailedId)
                }.getOrDefault(emptyList())
                if (activeVideoSongId != song.id) return@launch
                if (backupIds.isNotEmpty()) {
                    activeVideoIds = activeVideoIds + backupIds
                    activeVideoIndex = activeVideoIds.indexOf(backupIds.first()).coerceAtLeast(0)
                    youTubeController.playSong(
                        displaySong = song,
                        videoId = backupIds.first(),
                        queue = queue,
                        index = index,
                        startPositionMs = resumePosMs,
                    )
                    return@launch
                }
                fallbackFromRestrictedVideoToAudio(song, queue, index, resumePosMs)
            }
        } else if (isRestrictedOrUnavailable) {
            fallbackFromRestrictedVideoToAudio(song, queue, index, resumePosMs)
        }
    }

    private fun fallbackFromRestrictedVideoToAudio(
        song: Song,
        queue: List<Song>,
        index: Int,
        resumePosMs: Long,
    ) {
        if (song.source == MusicSource.JIOSAAVN || song.source == MusicSource.AUDIUS) {
            startAudioPlayback(song, queue, index, resumePosMs, autoFallbackToVideo = false)
            showTemporaryNotice("Video unavailable — playing song audio")
            return
        }
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val coverCandidates = runCatching { repository.findCoverAudioCandidates(song) }
                .getOrDefault(emptyList())
            if (coverCandidates.isNotEmpty() && activeVideoSongId == song.id) {
                youTubeController.stopAndReset()
                _playerMode.value = PlayerMode.SONG
                _activeEngine.value = PlaybackEngine.EXO
                playerController.setQueueContext(queue, index, initialPositionMs = resumePosMs)
                val first = coverCandidates.first()
                activeCandidatesSongId = song.id
                activeCandidates = coverCandidates
                activeCandidateIndex = 0
                AudioCacheProvider.registerStreamUserAgent(first.url, first.userAgent)
                AudioCacheProvider.setActiveFallbackUserAgent(first.userAgent)
                playerController.playResolvedStream(song, first.url, startPositionMs = resumePosMs)
                showTemporaryNotice("Video restricted — playing song audio")
            }
        }
    }

    private fun updateAmbientColors(artworkUrl: String) {
        if (artworkUrl.isBlank()) return
        paletteJob?.cancel()
        paletteJob = viewModelScope.launch {
            val request = ImageRequest.Builder(getApplication())
                .data(artworkUrl)
                .size(64)
                .allowHardware(false)
                .build()
            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                val bitmap: Bitmap? = (result.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null) {
                    _ambientPalette.value = AmbientColorExtractor.extract(bitmap)
                }
            }
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        playerController.setVolume(clamped)
        youTubeController.setVolume(clamped)
    }

    fun togglePlayPause() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.TOGGLE_PLAY_PAUSE))
            return
        }
        toggleLocalPlayPause()
    }

    private fun toggleLocalPlayPause() {
        if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            if (!youTubeController.hasLoadedMedia()) return
            youTubeController.togglePlayPause()
            return
        }
        if (!playerController.hasLoadedMedia()) {
            val current = playerController.state.value
            val song = current.currentSong ?: return
            val queue = current.queue.ifEmpty { listOf(song) }
            val index = current.currentIndex.takeIf { it in queue.indices } ?: 0
            startPlaybackAt(queue, index)
            return
        }
        playerController.togglePlayPause()
    }

    fun seekTo(positionMs: Long) {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.SEEK_TO, positionMs = positionMs))
            return
        }
        if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.seekTo(positionMs)
        } else {
            playerController.seekTo(positionMs)
        }
    }

    fun seekBy(deltaMs: Long) {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.SEEK_BY, deltaMs = deltaMs))
            return
        }
        if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.seekBy(deltaMs)
        } else {
            playerController.seekBy(deltaMs)
        }
    }

    fun playNext() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.NEXT))
            return
        }
        playLocalNext()
    }

    private fun handleTrackEnded() {
        if (_sleepEndOfTrack.value) {
            _sleepEndOfTrack.value = false
            _sleepTimerRemainingMs.value = 0L
            playerController.pausePlayback()
            youTubeController.pause()
            showTemporaryNotice("Sleep timer finished")
            return
        }
        val current = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.state.value
        } else {
            playerController.state.value
        }
        if (current.queue.isEmpty()) return
        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                val idx = current.currentIndex.coerceIn(0, current.queue.lastIndex)
                startPlaybackAt(current.queue, idx)
            }
            RepeatMode.OFF -> {
                if (_shuffleEnabled.value) {
                    playLocalNext()
                } else if (current.currentIndex < current.queue.lastIndex) {
                    startPlaybackAt(current.queue, current.currentIndex + 1)
                } else if (_appSettings.value.autoPlayQueue && current.currentSong != null) {
                    val seed = current.currentSong
                    viewModelScope.launch {
                        val existingIds = current.queue.map { it.id }.toSet()
                        val related = runCatching {
                            repository.fetchRelatedQueueTracks(seed, existingIds, limit = 8)
                        }.getOrDefault(emptyList())
                        if (related.isNotEmpty()) {
                            val extendedQueue = current.queue + related
                            startPlaybackAt(extendedQueue, current.queue.size, preferredMode = _playerMode.value)
                        } else {
                            playerController.pausePlayback()
                            youTubeController.pause()
                        }
                    }
                } else {
                    playerController.pausePlayback()
                    youTubeController.pause()
                }
            }
            RepeatMode.ALL -> playLocalNext()
        }
    }

    private fun playLocalNext() {
        val current = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.state.value
        } else {
            playerController.state.value
        }
        if (current.queue.isEmpty()) return
        val nextIndex = if (_shuffleEnabled.value && current.queue.size > 1) {
            val candidates = current.queue.indices.filter { it != current.currentIndex }
            candidates.random()
        } else {
            (current.currentIndex + 1) % current.queue.size
        }
        startPlaybackAt(current.queue, nextIndex)
    }

    fun playPrevious() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.PREVIOUS))
            return
        }
        playLocalPrevious()
    }

    private fun playLocalPrevious() {
        val current = if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.state.value
        } else {
            playerController.state.value
        }
        if (current.queue.isEmpty()) return
        if (current.positionMs > 4000L) {
            if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
                youTubeController.seekTo(0L)
            } else {
                playerController.seekTo(0L)
            }
            return
        }
        val prevIndex = if (current.currentIndex > 0) current.currentIndex - 1 else current.queue.lastIndex
        startPlaybackAt(current.queue, prevIndex)
    }

    fun jumpToQueueIndex(index: Int) {
        val current = playerState.value
        if (index !in current.queue.indices) return
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(
                RemoteCommand(
                    action = RemoteAction.PLAY_QUEUE,
                    queue = current.queue,
                    index = index,
                ),
            )
            return
        }
        startPlaybackAt(current.queue, index, preferredMode = _playerMode.value)
    }

    fun addToQueueNext(song: Song) {
        val current = playerState.value
        val curSong = current.currentSong
        if (curSong == null) {
            playSongFromList(song, listOf(song))
            return
        }
        val mutable = current.queue.toMutableList()
        val insertIdx = (current.currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertIdx, song)
        applyUpdatedQueue(mutable, current.currentIndex.coerceAtLeast(0))
        showTemporaryNotice("Added \"${song.title}\" Up Next")
    }

    fun removeFromQueue(index: Int) {
        val current = playerState.value
        if (index !in current.queue.indices || index == current.currentIndex) return
        val mutable = current.queue.toMutableList()
        mutable.removeAt(index)
        val newIndex = if (index < current.currentIndex) current.currentIndex - 1 else current.currentIndex
        applyUpdatedQueue(mutable, newIndex)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val current = playerState.value
        if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) return
        val mutable = current.queue.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        val newIndex = when (current.currentIndex) {
            fromIndex -> toIndex
            in (minOf(fromIndex, toIndex)..maxOf(fromIndex, toIndex)) -> {
                if (fromIndex < toIndex) current.currentIndex - 1 else current.currentIndex + 1
            }
            else -> current.currentIndex
        }
        applyUpdatedQueue(mutable, newIndex)
    }

    fun clearUpcomingQueue() {
        val current = playerState.value
        val curIdx = current.currentIndex
        if (curIdx !in current.queue.indices) return
        val kept = current.queue.subList(0, curIdx + 1).toList()
        applyUpdatedQueue(kept, curIdx)
        showTemporaryNotice("Cleared upcoming queue")
    }

    private fun applyUpdatedQueue(newQueue: List<Song>, newIndex: Int) {
        if (_activeEngine.value == PlaybackEngine.YOUTUBE) {
            youTubeController.updateQueueContextOnly(newQueue, newIndex)
        } else {
            playerController.updateQueueContextOnly(newQueue, newIndex)
        }
    }

    fun toggleShuffle() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.TOGGLE_SHUFFLE))
            return
        }
        _shuffleEnabled.value = !_shuffleEnabled.value
        showTemporaryNotice(if (_shuffleEnabled.value) "Shuffle On" else "Shuffle Off")
    }

    fun cycleRepeatMode() {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.CYCLE_REPEAT))
            return
        }
        val next = cycleLocalRepeatMode()
        val label = when (next) {
            RepeatMode.OFF -> "Repeat Off"
            RepeatMode.ALL -> "Repeat All"
            RepeatMode.ONE -> "Repeat One"
        }
        showTemporaryNotice(label)
    }

    private fun cycleLocalRepeatMode(): RepeatMode {
        val next = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _repeatMode.value = next
        return next
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.SET_SPEED, playbackSpeed = clamped))
            return
        }
        applyLocalPlaybackSpeed(clamped)
        showTemporaryNotice("Speed ${clamped}x")
    }

    private fun applyLocalPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        playerController.setPlaybackSpeed(clamped)
        youTubeController.setPlaybackSpeed(clamped)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        _sleepEndOfTrack.value = false
        if (minutes <= 0) {
            _sleepTimerRemainingMs.value = 0L
            return
        }
        var remaining = minutes * 60_000L
        _sleepTimerRemainingMs.value = remaining
        showTemporaryNotice("Sleep timer: ${minutes}m")
        sleepTimerJob = viewModelScope.launch {
            while (remaining > 0L && isActive) {
                delay(1_000L)
                remaining = (remaining - 1_000L).coerceAtLeast(0L)
                _sleepTimerRemainingMs.value = remaining
            }
            if (isActive) {
                if (_remoteState.value.connectedDevice != null) {
                    sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.PAUSE))
                } else {
                    playerController.pausePlayback()
                    youTubeController.pause()
                }
                showTemporaryNotice("Sleep timer finished")
            }
        }
    }

    fun setSleepEndOfTrack() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingMs.value = 0L
        _sleepEndOfTrack.value = true
        showTemporaryNotice("Will pause after this track")
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingMs.value = 0L
        _sleepEndOfTrack.value = false
    }

    fun downloadSong(song: Song) {
        if (_remoteState.value.connectedDevice != null) {
            sendRemoteCommandAsync(RemoteCommand(action = RemoteAction.DOWNLOAD_SONG, song = song))
            showTemporaryNotice("Downloading to TV...")
            return
        }
        startLocalDownload(song)
    }

    private fun startLocalDownload(song: Song) {
        if (_downloadProgressMap.value.containsKey(song.id)) return
        val existing = _downloadedSongs.value.firstOrNull { it.song.id == song.id }
        if (existing != null && SongDownloader.isPlayableUriReachable(getApplication(), existing.localAudioPath)) {
            showTemporaryNotice("Already downloaded")
            return
        }

        _downloadProgressMap.update { it + (song.id to 0.05f) }
        viewModelScope.launch {
            try {
                val displaySong = if (song.source == MusicSource.YOUTUBE || song.source == MusicSource.YOUTUBE_MUSIC) {
                    runCatching { repository.enrichYouTubeSong(song) }.getOrDefault(song)
                } else {
                    song
                }
                val (candidates, lyrics) = coroutineScope {
                    val cDef = async { repository.resolveDownloadableAudioCandidates(displaySong) }
                    val lDef = async {
                        if (_appSettings.value.autoDownloadLyrics) {
                            runCatching { repository.fetchSyncedLyrics(displaySong) }.getOrDefault(LyricsResult())
                        } else {
                            LyricsResult()
                        }
                    }
                    cDef.await() to lDef.await()
                }
                if (candidates.isEmpty()) {
                    showTemporaryNotice("Audio download unavailable for ${displaySong.title}")
                    return@launch
                }
                val result = SongDownloader.downloadSongWithLyrics(
                    context = getApplication(),
                    song = displaySong,
                    candidates = candidates,
                    lyrics = lyrics,
                    settings = _appSettings.value,
                    onProgress = { progress ->
                        _downloadProgressMap.update { it + (song.id to progress) }
                    },
                )
                result.onSuccess { record ->
                    val updated = listOf(record) + _downloadedSongs.value.filterNot { it.song.id == song.id }
                    _downloadedSongs.value = updated
                    localPrefs.saveDownloadedSongs(updated)
                    refreshStorageVolumes()
                    val lyricTag = if (record.localLyricsPath.isNotBlank()) " + Lyrics" else ""
                    showTemporaryNotice("Downloaded ${displaySong.title}$lyricTag")
                }.onFailure { err ->
                    showTemporaryNotice(err.localizedMessage ?: "Download failed")
                }
            } finally {
                _downloadProgressMap.update { it - song.id }
            }
        }
    }

    fun deleteDownloadedSong(songId: String) {
        val target = _downloadedSongs.value.firstOrNull { it.song.id == songId } ?: return
        val updated = _downloadedSongs.value.filterNot { it.song.id == songId }
        _downloadedSongs.value = updated
        localPrefs.saveDownloadedSongs(updated)
        viewModelScope.launch(Dispatchers.IO) {
            SongDownloader.deleteDownloadedSong(getApplication(), target)
            withContext(Dispatchers.Main) { refreshStorageVolumes() }
        }
    }

    fun refreshStorageVolumes() {
        _storageVolumes.value = SongDownloader.inspectAvailableStorages(getApplication(), _appSettings.value)
    }

    fun updateStorageType(type: DownloadStorageType) {
        updateSettings { it.copy(storageType = type) }
        refreshStorageVolumes()
    }

    fun setCustomStorageFolder(treeUri: String, label: String) {
        updateSettings {
            it.copy(
                storageType = DownloadStorageType.CUSTOM_FOLDER,
                customTreeUri = treeUri,
                customFolderLabel = label,
            )
        }
        refreshStorageVolumes()
    }

    fun updateDownloadQuality(kbps: Int) {
        updateSettings { it.copy(downloadQualityKbps = kbps) }
    }

    fun toggleAutoDownloadLyrics(enabled: Boolean) {
        updateSettings { it.copy(autoDownloadLyrics = enabled) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        updateSettings { it.copy(eqPreset = preset) }
        playerController.setEqualizerPreset(preset)
        showTemporaryNotice("Sound: ${preset.label}")
    }

    fun updateCrossfadeSeconds(seconds: Int) {
        val clean = seconds.coerceIn(0, 12)
        updateSettings { it.copy(crossfadeSeconds = clean) }
    }

    fun updateBassBoostStrength(strength: Int) {
        val clean = strength.coerceIn(0, 1000)
        updateSettings { it.copy(bassBoostStrength = clean) }
        playerController.setAudioEffects(clean, _appSettings.value.loudnessEnhancerEnabled)
    }

    fun toggleLoudnessEnhancer(enabled: Boolean) {
        updateSettings { it.copy(loudnessEnhancerEnabled = enabled) }
        playerController.setAudioEffects(_appSettings.value.bassBoostStrength, enabled)
    }

    fun toggleAutoPlayQueue(enabled: Boolean) {
        updateSettings { it.copy(autoPlayQueue = enabled) }
    }

    fun toggleOfficialVideoOnly(enabled: Boolean) {
        updateSettings { it.copy(officialVideoOnly = enabled) }
    }

    fun updateLyricsFontStyle(style: LyricsFontStyle) {
        updateSettings { it.copy(lyricsFontStyle = style) }
    }

    fun updateLyricsAnimationStyle(style: LyricsAnimationStyle) {
        updateSettings { it.copy(lyricsAnimationStyle = style) }
    }

    fun updateLyricsTextSize(size: LyricsTextSize) {
        updateSettings { it.copy(lyricsTextSize = size) }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun getAppCacheBytes(): Long {
        val audioBytes = AudioCacheProvider.getCacheSizeBytes(getApplication())
        val imgBytes = runCatching { imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L)
        return audioBytes + imgBytes
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAppCache() {
        viewModelScope.launch(Dispatchers.IO) {
            AudioCacheProvider.clearAudioCache(getApplication())
            runCatching { imageLoader.diskCache?.clear() }
            runCatching { imageLoader.memoryCache?.clear() }
            withContext(Dispatchers.Main) {
                showTemporaryNotice("Cache cleared")
            }
        }
    }

    private fun updateSettings(transform: (AppSettingsState) -> AppSettingsState) {
        val updated = transform(_appSettings.value)
        _appSettings.value = updated
        localPrefs.saveAppSettings(updated)
    }

    override fun onCleared() {
        sleepTimerJob?.cancel()
        remotePollJob?.cancel()
        nsdHelper.release()
        remoteServer.release()
        playerController.release()
        youTubeController.release()
        imageLoader.shutdown()
        super.onCleared()
    }

    companion object {
        private const val HOME_SYNC_INTERVAL_MS = 180_000L
    }
}
