package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.authStateFlow
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutGoogle
import com.example.data.model.Song
import com.example.data.repository.AdminCatalogRepository
import com.example.data.repository.KishanfyCloudRepository
import com.example.data.repository.LocalMusicPrefs
import com.example.data.repository.RuleBasedRecommendationEngine
import com.example.player.YouTubePlayerController
import com.example.remote.RemoteAction
import com.example.ui.HomeTab
import com.example.ui.MainViewModel
import com.example.ui.PlatformUiState
import com.example.ui.PlatformViewModel
import com.example.ui.PlaybackEngine
import com.example.ui.PlayerMode
import com.example.ui.TvNavEvent
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AmbientBackground
import com.example.ui.components.CastDeviceDialog
import com.example.ui.components.CreateOrEditPlaylistDialog
import com.example.ui.components.QueueAndToolsDialog
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SongQuickActionsDialog
import com.example.ui.components.TvIconButton
import com.example.ui.components.TvRemoteDialog
import com.example.ui.components.liquidGlassBorderBrush
import com.example.ui.components.liquidGlassFillBrush
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.HomeSearchScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AetherTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextPrimary
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data object HomeRoute

@Serializable
data object NowPlayingRoute

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            AetherTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val credentialManager = remember(context) { CredentialManager.create(context) }

                val firebaseAuth = remember {
                    runCatching {
                        if (FirebaseApp.getApps(applicationContext).isEmpty()) {
                            FirebaseApp.initializeApp(applicationContext)
                        }
                        Firebase.auth
                    }.getOrNull()
                }
                val currentUser by (firebaseAuth?.authStateFlow() ?: flowOf(null))
                    .collectAsStateWithLifecycle(initialValue = firebaseAuth?.currentUser)

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> viewModel.onAppForegrounded()
                            Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val localPrefs = remember(applicationContext) { LocalMusicPrefs(applicationContext) }
                val user = currentUser
                val isGuestActive = user == null
                val vmKey = user?.uid ?: "guest"

                key(vmKey) {
                    val platformVm: PlatformViewModel = viewModel(
                        key = vmKey,
                        factory = viewModelFactory {
                            initializer {
                                val cloudRepo = KishanfyCloudRepository(applicationContext)
                                PlatformViewModel(
                                    cloudRepo = cloudRepo,
                                    adminRepo = AdminCatalogRepository(cloudRepo),
                                    recommender = RuleBasedRecommendationEngine(),
                                    currentUserId = user?.uid.orEmpty(),
                                    currentUserEmail = user?.email.orEmpty(),
                                    isEmailVerified = user?.isEmailVerified ?: false,
                                    userDisplayName = user?.displayName
                                        ?.takeIf { it.isNotBlank() }
                                        ?: user?.email?.substringBefore('@')
                                        ?: "Guest",
                                    userPhotoUrl = user?.photoUrl?.toString().orEmpty(),
                                    currentFirebaseUser = user,
                                    isGuest = isGuestActive,
                                    localPrefs = localPrefs,
                                )
                            }
                        },
                    )

                    val navController = rememberNavController()
                    val activeEngine by viewModel.activeEngine.collectAsStateWithLifecycle()
                        val effectivePlayerMode by viewModel.effectivePlayerMode.collectAsStateWithLifecycle()
                        val ambientPalette by viewModel.ambientPalette.collectAsStateWithLifecycle()
                        val isRemoteConnected by viewModel.isRemoteConnected.collectAsStateWithLifecycle()
                        val hasActiveSong by viewModel.hasActiveSong.collectAsStateWithLifecycle()
                        val isVideoFullscreen by viewModel.effectiveIsVideoFullscreen.collectAsStateWithLifecycle()
                        val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
                        val downloadedSongIds by viewModel.effectiveDownloadedSongIds.collectAsStateWithLifecycle()
                        val downloadingSongIds by viewModel.effectiveDownloadingSongIds.collectAsStateWithLifecycle()
                        val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
                        val storageVolumes by viewModel.storageVolumes.collectAsStateWithLifecycle()
                        val isShuffleEnabled by viewModel.effectiveShuffleEnabled.collectAsStateWithLifecycle()
                        val repeatMode by viewModel.effectiveRepeatMode.collectAsStateWithLifecycle()
                        val playbackSpeed by viewModel.effectivePlaybackSpeed.collectAsStateWithLifecycle()
                        val sleepTimerRemainingMs by viewModel.sleepTimerRemainingMs.collectAsStateWithLifecycle()
                        val sleepEndOfTrack by viewModel.sleepEndOfTrack.collectAsStateWithLifecycle()
                        val homeStateGlobal by viewModel.homeState.collectAsStateWithLifecycle()
                        val recentSongsGlobal by viewModel.recentSongs.collectAsStateWithLifecycle()
                        val localLikedSongsGlobal by viewModel.likedSongs.collectAsStateWithLifecycle()
                        val playerStateGlobal by viewModel.playerState.collectAsStateWithLifecycle()

                        val isAdmin by platformVm.isAdmin.collectAsStateWithLifecycle()
                        val platformSongsState by platformVm.platformSongsState.collectAsStateWithLifecycle()
                        val platformSongs by platformVm.platformSongs.collectAsStateWithLifecycle()
                        val publishedArtists by platformVm.publishedArtists.collectAsStateWithLifecycle()
                        val publishedAlbums by platformVm.publishedAlbums.collectAsStateWithLifecycle()
                        val ownedPlaylists by platformVm.ownedPlaylists.collectAsStateWithLifecycle()
                        val publicPlaylists by platformVm.publicPlaylists.collectAsStateWithLifecycle()
                        val cloudLikedSongs by platformVm.cloudLikedSongs.collectAsStateWithLifecycle()
                        val savedAlbums by platformVm.savedAlbums.collectAsStateWithLifecycle()
                        val followedArtists by platformVm.followedArtists.collectAsStateWithLifecycle()
                        val listeningHistory by platformVm.listeningHistory.collectAsStateWithLifecycle()
                        val userPreferences by platformVm.userPreferences.collectAsStateWithLifecycle()
                        val recommendations by platformVm.recommendations.collectAsStateWithLifecycle()
                        val librarySubTab by platformVm.librarySubTab.collectAsStateWithLifecycle()
                        val searchFilter by platformVm.searchFilter.collectAsStateWithLifecycle()
                        val detailView by platformVm.detailView.collectAsStateWithLifecycle()
                        val selectedPlaylistSongs by platformVm.selectedPlaylistSongs.collectAsStateWithLifecycle()
                        val catalogPageSize by platformVm.catalogPageSize.collectAsStateWithLifecycle()
                        val statusMessage by platformVm.statusMessage.collectAsStateWithLifecycle()
                        val adminUsers by platformVm.adminUsers.collectAsStateWithLifecycle()
                        val adminAllSongs by platformVm.adminAllSongs.collectAsStateWithLifecycle()
                        val adminAllArtists by platformVm.adminAllArtists.collectAsStateWithLifecycle()
                        val adminAllAlbums by platformVm.adminAllAlbums.collectAsStateWithLifecycle()
                        val adminStats by platformVm.adminStats.collectAsStateWithLifecycle()

                        var showCastDialog by remember { mutableStateOf(false) }
                        var showRemoteDialog by remember { mutableStateOf(false) }
                        var showSettingsDialog by remember { mutableStateOf(false) }
                        var showQueueToolsDialog by remember { mutableStateOf(false) }
                        var showAdminDashboard by remember { mutableStateOf(false) }
                        var quickActionSong by remember { mutableStateOf<Song?>(null) }
                        var playlistTargetSong by remember { mutableStateOf<Song?>(null) }
                        var createPlaylistSeedSong by remember { mutableStateOf<Song?>(null) }
                        var showCreatePlaylistFromDialog by remember { mutableStateOf(false) }
                        var lastRecordedPlaySongId by remember { mutableStateOf<String?>(null) }

                        var miniSlotBounds by remember { mutableStateOf<Rect?>(null) }
                        var stageSlotBounds by remember { mutableStateOf<Rect?>(null) }
                        var rootSizePx by remember { mutableStateOf(IntSize.Zero) }
                        var hasUsedYouTube by remember { mutableStateOf(false) }

                        LaunchedEffect(homeStateGlobal.sections, recentSongsGlobal, localLikedSongsGlobal) {
                            platformVm.updateCatalogContext(
                                catalogSongs = homeStateGlobal.sections.flatMap { it.songs },
                                recentSongs = recentSongsGlobal,
                                likedSongs = localLikedSongsGlobal,
                            )
                        }

                        LaunchedEffect(playerStateGlobal.currentSong?.id) {
                            val active = playerStateGlobal.currentSong ?: return@LaunchedEffect
                            if (active.id.isNotBlank() && active.id != lastRecordedPlaySongId) {
                                lastRecordedPlaySongId = active.id
                                platformVm.recordPlayEvent(active)
                            }
                        }

                        val folderPickerLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.OpenDocumentTree(),
                        ) { treeUri ->
                            if (treeUri != null) {
                                runCatching {
                                    contentResolver.takePersistableUriPermission(
                                        treeUri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                    )
                                }
                                val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                                val label = docId
                                    ?.substringAfter(':', docId)
                                    ?.ifBlank { treeUri.lastPathSegment ?: "Custom Folder" }
                                    ?: (treeUri.lastPathSegment ?: "Custom Folder")
                                viewModel.setCustomStorageFolder(treeUri.toString(), label)
                            }
                        }

                        val backStackEntry by navController.currentBackStackEntryAsState()
                        val isNowPlayingVisible = backStackEntry?.destination?.hasRoute<NowPlayingRoute>() == true
                        val isYouTubeLocalActive = !isRemoteConnected &&
                            hasActiveSong &&
                            activeEngine == PlaybackEngine.YOUTUBE

                        LaunchedEffect(isYouTubeLocalActive) {
                            if (isYouTubeLocalActive) {
                                hasUsedYouTube = true
                            }
                        }

                        LaunchedEffect(isNowPlayingVisible, effectivePlayerMode, isYouTubeLocalActive, isRemoteConnected) {
                            if (!isRemoteConnected &&
                                (!isNowPlayingVisible || effectivePlayerMode != PlayerMode.VIDEO || !isYouTubeLocalActive)
                            ) {
                                viewModel.setLocalVideoFullscreen(false)
                            }
                        }

                        LaunchedEffect(Unit) {
                            viewModel.remoteConnectedEvents.collect {
                                showCastDialog = false
                                showRemoteDialog = true
                            }
                        }

                        LaunchedEffect(Unit) {
                            viewModel.tvNavigationEvents.collect { event ->
                                when (event) {
                                    TvNavEvent.OpenNowPlaying -> {
                                        navController.navigate(NowPlayingRoute) {
                                            launchSingleTop = true
                                        }
                                    }
                                    TvNavEvent.GoHome -> {
                                        showAdminDashboard = false
                                        platformVm.closeDetailView()
                                        viewModel.setLocalVideoFullscreen(false)
                                        viewModel.selectHomeTab(HomeTab.HOME)
                                        navController.popBackStack(HomeRoute, inclusive = false)
                                    }
                                    TvNavEvent.PressBack -> {
                                        onBackPressedDispatcher.onBackPressed()
                                    }
                                    is TvNavEvent.DispatchDpadKey -> {
                                        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, event.keyCode))
                                        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, event.keyCode))
                                    }
                                    is TvNavEvent.AdjustVolume -> {
                                        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                        audio?.adjustStreamVolume(
                                            AudioManager.STREAM_MUSIC,
                                            event.direction,
                                            AudioManager.FLAG_SHOW_UI,
                                        )
                                    }
                                }
                            }
                        }

                        val isFullscreenActive = isVideoFullscreen &&
                            !showAdminDashboard &&
                            isNowPlayingVisible &&
                            effectivePlayerMode == PlayerMode.VIDEO &&
                            isYouTubeLocalActive &&
                            rootSizePx.width > 0 &&
                            rootSizePx.height > 0

                        BackHandler(enabled = isFullscreenActive) {
                            viewModel.setLocalVideoFullscreen(false)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { rootSizePx = it },
                        ) {
                            AmbientBackground(
                                palette = ambientPalette,
                                showMeshGradient = isNowPlayingVisible,
                            )

                            NavHost(
                                navController = navController,
                                startDestination = HomeRoute,
                                enterTransition = {
                                    slideInVertically(animationSpec = tween(320)) { it / 6 } + fadeIn(tween(280))
                                },
                                exitTransition = {
                                    fadeOut(tween(220))
                                },
                                popEnterTransition = {
                                    fadeIn(tween(260))
                                },
                                popExitTransition = {
                                    slideOutVertically(animationSpec = tween(280)) { it / 6 } + fadeOut(tween(240))
                                },
                            ) {
                                composable<HomeRoute> {
                                    val homeTab by viewModel.homeTab.collectAsStateWithLifecycle()
                                    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                                    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                                    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
                                    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                                    val remoteState by viewModel.remoteState.collectAsStateWithLifecycle()
                                    val mergedLiked = remember(likedSongs, cloudLikedSongs) {
                                        (likedSongs + cloudLikedSongs.map { it.toSong() }).distinctBy { it.id }
                                    }
                                    val searchSuggestions = remember(searchState.query, recommendations, userPreferences) {
                                        platformVm.computeSearchSuggestions(searchState.query)
                                    }

                                    BackHandler(
                                        enabled = !showAdminDashboard &&
                                            detailView == null &&
                                            !remoteState.isTvDevice &&
                                            isRemoteConnected &&
                                            searchState.query.isBlank(),
                                    ) {
                                        moveTaskToBack(true)
                                    }
                                    HomeSearchScreen(
                                        homeTab = homeTab,
                                        homeState = homeState,
                                        searchState = searchState,
                                        likedSongs = mergedLiked,
                                        playerState = playerState,
                                        activeEngine = activeEngine,
                                        remoteState = remoteState,
                                        imageLoader = viewModel.imageLoader,
                                        onSelectHomeTab = viewModel::selectHomeTab,
                                        onSearchQueryChange = viewModel::onSearchQueryChanged,
                                        onSearchSubmit = { q ->
                                            viewModel.submitSearch(q)
                                            platformVm.recordSearchQuery(q)
                                        },
                                        onVoiceInput = { spoken ->
                                            viewModel.handleVoiceInput(spoken)
                                            platformVm.recordSearchQuery(spoken)
                                        },
                                        onClearSearch = viewModel::clearSearch,
                                        onRetryHome = { viewModel.loadHome(silent = false) },
                                        onRefreshHome = viewModel::refreshHome,
                                        onSongClick = { song, queue ->
                                            viewModel.playSongFromList(song, queue)
                                            navController.navigate(NowPlayingRoute) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onTogglePlayPause = viewModel::togglePlayPause,
                                        onNext = viewModel::playNext,
                                        onPrevious = viewModel::playPrevious,
                                        onOpenNowPlaying = {
                                            navController.navigate(NowPlayingRoute) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenCastDialog = {
                                            if (isRemoteConnected) {
                                                showRemoteDialog = true
                                            } else {
                                                showCastDialog = true
                                            }
                                        },
                                        onMiniPlayerVideoBoundsChanged = { bounds ->
                                            miniSlotBounds = bounds
                                        },
                                        downloadedSongs = downloadedSongs,
                                        downloadedSongIds = downloadedSongIds,
                                        downloadingSongIds = downloadingSongIds,
                                        onDownloadSong = viewModel::downloadSong,
                                        onDeleteDownloadedSong = viewModel::deleteDownloadedSong,
                                        onOpenSettings = {
                                            viewModel.refreshStorageVolumes()
                                            showSettingsDialog = true
                                        },
                                        recentLocalSongs = recentSongsGlobal,
                                        recommendations = recommendations,
                                        isPlatformLoading = platformSongsState is PlatformUiState.Loading,
                                        catalogPageSize = catalogPageSize,
                                        librarySubTab = librarySubTab,
                                        ownedPlaylists = ownedPlaylists,
                                        publicPlaylists = publicPlaylists,
                                        savedAlbums = savedAlbums,
                                        followedArtists = followedArtists,
                                        listeningHistory = listeningHistory,
                                        searchFilter = searchFilter,
                                        searchHistory = userPreferences?.searchHistory.orEmpty(),
                                        searchSuggestions = searchSuggestions,
                                        detailView = detailView,
                                        selectedPlaylistSongs = selectedPlaylistSongs,
                                        currentUserId = if (isGuestActive) "guest_local" else user?.uid.orEmpty(),
                                        platformSongs = platformSongs,
                                        publishedArtists = publishedArtists,
                                        publishedAlbums = publishedAlbums,
                                        onSelectLibrarySubTab = platformVm::selectLibrarySubTab,
                                        onSelectSearchFilter = platformVm::selectSearchFilter,
                                        onSelectSearchHistory = { q ->
                                            viewModel.onSearchQueryChanged(q)
                                            viewModel.submitSearch(q)
                                            platformVm.recordSearchQuery(q)
                                        },
                                        onDeleteSearchHistory = platformVm::removeSearchHistoryItem,
                                        onCreatePlaylist = { name, desc, cover, isPub ->
                                            platformVm.createPlaylist(name, desc, cover, isPub)
                                        },
                                        onUpdatePlaylist = platformVm::updatePlaylist,
                                        onDeletePlaylist = platformVm::deletePlaylist,
                                        onAddSongToPlaylist = platformVm::addSongToPlaylist,
                                        onRemoveSongFromPlaylist = platformVm::removeSongFromPlaylist,
                                        onMarkPlaylistPlayed = platformVm::markPlaylistPlayed,
                                        onToggleSaveAlbum = platformVm::toggleSaveAlbum,
                                        onToggleFollowArtist = platformVm::toggleFollowArtist,
                                        onOpenArtist = platformVm::openArtistDetail,
                                        onOpenAlbum = platformVm::openAlbumDetail,
                                        onOpenPlaylist = platformVm::openPlaylistDetail,
                                        onCloseDetailView = platformVm::closeDetailView,
                                        onLoadMoreCatalog = platformVm::loadMoreCatalogItems,
                                        onSongOptions = { song -> quickActionSong = song },
                                        isGuest = isGuestActive,
                                        userDisplayName = platformVm.userDisplayName,
                                        onRequestSignIn = {
                                            onGoogleSignInClicked(
                                                context = context,
                                                credentialManager = credentialManager,
                                                onAuthSuccess = {
                                                    localPrefs.saveGuestMode(false)
                                                },
                                                onAuthError = { msg -> platformVm.notifyStatus(msg) },
                                                scope = scope,
                                            )
                                        },
                                    )
                                }

                                composable<NowPlayingRoute> {
                                    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                                    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
                                    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
                                    val isResolvingVideo by viewModel.isResolvingVideo.collectAsStateWithLifecycle()
                                    val remoteState by viewModel.remoteState.collectAsStateWithLifecycle()
                                    val lyricOffsetMs by viewModel.lyricOffsetMs.collectAsStateWithLifecycle()
                                    val likedSongIds = remember(likedSongs, cloudLikedSongs) {
                                        (likedSongs.map { it.id } + cloudLikedSongs.map { it.songId }).toSet()
                                    }
                                    val effectiveLikedIds = if (isRemoteConnected) {
                                        remoteState.tvState?.likedSongIds.orEmpty()
                                    } else {
                                        likedSongIds
                                    }

                                    NowPlayingScreen(
                                        playerState = playerState,
                                        lyricsState = lyricsState,
                                        likedSongIds = effectiveLikedIds,
                                        imageLoader = viewModel.imageLoader,
                                        onBack = {
                                            if (!isRemoteConnected) {
                                                viewModel.setLocalVideoFullscreen(false)
                                            }
                                            if (navController.currentBackStackEntry?.destination?.hasRoute<NowPlayingRoute>() == true) {
                                                navController.popBackStack()
                                            }
                                        },
                                        onGoHome = {
                                            if (!isRemoteConnected) {
                                                viewModel.setLocalVideoFullscreen(false)
                                            }
                                            viewModel.selectHomeTab(HomeTab.HOME)
                                            if (navController.currentBackStackEntry?.destination?.hasRoute<NowPlayingRoute>() == true) {
                                                navController.popBackStack()
                                            }
                                        },
                                        onToggleLike = { song ->
                                            val wasLiked = likedSongIds.contains(song.id)
                                            viewModel.toggleLike(song)
                                            platformVm.syncLikedSong(song, !wasLiked)
                                        },
                                        onTogglePlayPause = viewModel::togglePlayPause,
                                        onNext = viewModel::playNext,
                                        onPrevious = viewModel::playPrevious,
                                        onSeekTo = viewModel::seekTo,
                                        onSeekBy = viewModel::seekBy,
                                        onYouTubeStageBoundsChanged = { bounds ->
                                            stageSlotBounds = bounds
                                        },
                                        playerMode = effectivePlayerMode,
                                        activeEngine = activeEngine,
                                        isResolvingVideo = isResolvingVideo,
                                        onSelectPlayerMode = viewModel::switchPlayerMode,
                                        isRemoteConnected = isRemoteConnected,
                                        onOpenRemote = { showRemoteDialog = true },
                                        isVideoFullscreen = isVideoFullscreen,
                                        onToggleVideoFullscreen = viewModel::toggleVideoFullscreen,
                                        onVolumeDown = { viewModel.sendTvRemoteAction(RemoteAction.VOL_DOWN) },
                                        onVolumeUp = { viewModel.sendTvRemoteAction(RemoteAction.VOL_UP) },
                                        lyricOffsetMs = lyricOffsetMs,
                                        onAdjustLyricOffset = viewModel::adjustLyricOffset,
                                        onResetLyricOffset = viewModel::resetLyricOffset,
                                        downloadedSongIds = downloadedSongIds,
                                        downloadingSongIds = downloadingSongIds,
                                        isShuffleEnabled = isShuffleEnabled,
                                        repeatMode = repeatMode,
                                        playbackSpeed = playbackSpeed,
                                        sleepTimerRemainingMs = sleepTimerRemainingMs,
                                        sleepEndOfTrack = sleepEndOfTrack,
                                        lyricsFontStyle = appSettings.lyricsFontStyle,
                                        lyricsAnimationStyle = appSettings.lyricsAnimationStyle,
                                        lyricsTextSize = appSettings.lyricsTextSize,
                                        onDownloadSong = viewModel::downloadSong,
                                        onToggleShuffle = viewModel::toggleShuffle,
                                        onCycleRepeat = viewModel::cycleRepeatMode,
                                        onOpenQueueAndTools = { showQueueToolsDialog = true },
                                    )
                                }
                            }

                            if (hasUsedYouTube) {
                                val targetBounds = when {
                                    showAdminDashboard -> null
                                    isFullscreenActive -> Rect(
                                        0f,
                                        0f,
                                        rootSizePx.width.toFloat(),
                                        rootSizePx.height.toFloat(),
                                    )
                                    isYouTubeLocalActive -> if (isNowPlayingVisible) stageSlotBounds else miniSlotBounds
                                    else -> null
                                }
                                val cornerRadiusDp = when {
                                    isFullscreenActive -> 0f
                                    isNowPlayingVisible -> 20f
                                    else -> 10f
                                }
                                YouTubePlayerHostOverlay(
                                    youTubeController = viewModel.youTubeController,
                                    targetBounds = targetBounds,
                                    cornerRadiusDp = cornerRadiusDp,
                                )
                            }

                            if (isFullscreenActive) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .windowInsetsPadding(WindowInsets.safeDrawing)
                                        .padding(16.dp),
                                ) {
                                    TvIconButton(
                                        painter = painterResource(R.drawable.ic_fullscreen_exit),
                                        contentDescription = stringResource(R.string.exit_fullscreen_cd),
                                        onClick = { viewModel.setLocalVideoFullscreen(false) },
                                        size = 48.dp,
                                        iconSize = 22.dp,
                                        testTag = "exit_fullscreen_button",
                                        modifier = Modifier.align(Alignment.TopEnd),
                                    )
                                }
                            }

                            if (showAdminDashboard) {
                                AdminDashboardScreen(
                                    isAdmin = isAdmin,
                                    currentUserId = user?.uid.orEmpty(),
                                    adminEmail = user?.email.orEmpty(),
                                    stats = adminStats,
                                    songs = adminAllSongs,
                                    artists = adminAllArtists,
                                    albums = adminAllAlbums,
                                    playlists = publicPlaylists,
                                    users = adminUsers,
                                    imageLoader = viewModel.imageLoader,
                                    onClose = { showAdminDashboard = false },
                                    onUpsertSong = { existingId, title, artist, album, desc, genre, lang, durMs, audioUrl, artworkUrl, year, feat, trend, pub ->
                                        platformVm.adminUpsertSong(
                                            existingId = existingId,
                                            title = title,
                                            artistName = artist,
                                            albumName = album,
                                            description = desc,
                                            genre = genre,
                                            language = lang,
                                            durationMs = durMs,
                                            audioUrl = audioUrl,
                                            artworkUrl = artworkUrl,
                                            releaseYear = year,
                                            featured = feat,
                                            trending = trend,
                                            published = pub,
                                        )
                                    },
                                    onDeleteSong = platformVm::adminDeleteSong,
                                    onUpsertArtist = { existingId, name, imageUrl, bio, genre, feat, pub ->
                                        platformVm.adminUpsertArtist(
                                            existingId = existingId,
                                            name = name,
                                            imageUrl = imageUrl,
                                            biography = bio,
                                            genre = genre,
                                            featured = feat,
                                            published = pub,
                                        )
                                    },
                                    onDeleteArtist = platformVm::adminDeleteArtist,
                                    onUpsertAlbum = { existingId, title, artistName, artworkUrl, releaseDate, genre, feat, newRel, pub ->
                                        platformVm.adminUpsertAlbum(
                                            existingId = existingId,
                                            title = title,
                                            artistName = artistName,
                                            artworkUrl = artworkUrl,
                                            releaseDate = releaseDate,
                                            genre = genre,
                                            featured = feat,
                                            newRelease = newRel,
                                            published = pub,
                                        )
                                    },
                                    onDeleteAlbum = platformVm::adminDeleteAlbum,
                                    onTogglePlaylistFeatured = platformVm::adminTogglePlaylistFeatured,
                                    onSetUserAdmin = platformVm::adminSetUserAdmin,
                                )
                            }

                            if (showCastDialog) {
                                val remoteState by viewModel.remoteState.collectAsStateWithLifecycle()
                                CastDeviceDialog(
                                    remoteState = remoteState,
                                    onDismiss = { showCastDialog = false },
                                    onStartScan = viewModel::startTvDiscovery,
                                    onStopScan = viewModel::stopTvDiscovery,
                                    onConnectDevice = { device ->
                                        viewModel.connectToDevice(device)
                                    },
                                    onConnectByIp = viewModel::connectByIp,
                                    onDisconnect = {
                                        viewModel.disconnectFromDevice()
                                        showCastDialog = false
                                    },
                                    onToggleHosting = viewModel::setHostingEnabled,
                                )
                            }

                            if (showRemoteDialog && isRemoteConnected) {
                                val remoteState by viewModel.remoteState.collectAsStateWithLifecycle()
                                val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                                val activeSong = playerState.currentSong
                                TvRemoteDialog(
                                    remoteState = remoteState,
                                    playerState = playerState,
                                    onDismiss = { showRemoteDialog = false },
                                    onDisconnect = {
                                        viewModel.disconnectFromDevice()
                                        showRemoteDialog = false
                                    },
                                    onAction = viewModel::sendTvRemoteAction,
                                    onVoiceInput = viewModel::handleVoiceInput,
                                    isCurrentDownloaded = activeSong != null && downloadedSongIds.contains(activeSong.id),
                                    isCurrentDownloading = activeSong != null && downloadingSongIds.contains(activeSong.id),
                                    onDownloadSong = activeSong?.let { song -> { viewModel.downloadSong(song) } },
                                )
                            }

                            if (showSettingsDialog) {
                                val remoteState by viewModel.remoteState.collectAsStateWithLifecycle()
                                val totalDownloadedBytes = remember(downloadedSongs) {
                                    downloadedSongs.sumOf { it.fileSizeBytes }
                                }
                                var cacheBytesSnapshot by remember { mutableStateOf(viewModel.getAppCacheBytes()) }
                                SettingsDialog(
                                    settings = appSettings,
                                    storageVolumes = storageVolumes,
                                    downloadedCount = downloadedSongs.size,
                                    downloadedTotalBytes = totalDownloadedBytes,
                                    remoteState = remoteState,
                                    onDismiss = { showSettingsDialog = false },
                                    onSelectStorageType = viewModel::updateStorageType,
                                    onPickCustomFolder = {
                                        runCatching { folderPickerLauncher.launch(null) }
                                    },
                                    onSelectQuality = viewModel::updateDownloadQuality,
                                    onToggleAutoLyrics = viewModel::toggleAutoDownloadLyrics,
                                    onSelectEqPreset = viewModel::setEqualizerPreset,
                                    onOpenPhoneConnect = {
                                        if (isRemoteConnected) {
                                            showRemoteDialog = true
                                        } else {
                                            showCastDialog = true
                                        }
                                    },
                                    onOpenDownloadsTab = {
                                        viewModel.selectHomeTab(HomeTab.DOWNLOADS)
                                        navController.popBackStack(HomeRoute, inclusive = false)
                                    },
                                    playbackSpeed = playbackSpeed,
                                    cacheBytes = cacheBytesSnapshot,
                                    onSelectPlaybackSpeed = viewModel::setPlaybackSpeed,
                                    onSelectCrossfadeSeconds = viewModel::updateCrossfadeSeconds,
                                    onSelectBassBoost = viewModel::updateBassBoostStrength,
                                    onToggleLoudness = viewModel::toggleLoudnessEnhancer,
                                    onToggleAutoPlayQueue = viewModel::toggleAutoPlayQueue,
                                    onToggleOfficialVideoOnly = viewModel::toggleOfficialVideoOnly,
                                    onSelectLyricsFont = viewModel::updateLyricsFontStyle,
                                    onSelectLyricsAnimation = viewModel::updateLyricsAnimationStyle,
                                    onSelectLyricsTextSize = viewModel::updateLyricsTextSize,
                                    onClearCache = {
                                        viewModel.clearAppCache()
                                        cacheBytesSnapshot = 0L
                                    },
                                    userDisplayName = platformVm.userDisplayName,
                                    userEmail = platformVm.currentUserEmail,
                                    isAdmin = isAdmin,
                                    isGuest = isGuestActive,
                                    onOpenAdminDashboard = {
                                        showAdminDashboard = true
                                    },
                                    onSignIn = {
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            onAuthSuccess = {
                                                localPrefs.saveGuestMode(false)
                                            },
                                            onAuthError = { msg -> platformVm.notifyStatus(msg) },
                                            scope = scope,
                                        )
                                    },
                                    onSignOut = {
                                        showAdminDashboard = false
                                        localPrefs.saveGuestMode(true)
                                        signOutGoogle(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                        )
                                    },
                                )
                            }

                            if (showQueueToolsDialog) {
                                val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                                QueueAndToolsDialog(
                                    queue = playerState.queue,
                                    currentIndex = playerState.currentIndex,
                                    playbackSpeed = playbackSpeed,
                                    sleepTimerRemainingMs = sleepTimerRemainingMs,
                                    sleepEndOfTrack = sleepEndOfTrack,
                                    eqPreset = appSettings.eqPreset,
                                    onDismiss = { showQueueToolsDialog = false },
                                    onJumpToIndex = viewModel::jumpToQueueIndex,
                                    onSelectSpeed = viewModel::setPlaybackSpeed,
                                    onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
                                    onSetSleepEndOfTrack = viewModel::setSleepEndOfTrack,
                                    onCancelSleepTimer = viewModel::cancelSleepTimer,
                                    onSelectEqPreset = viewModel::setEqualizerPreset,
                                    onRemoveFromQueue = viewModel::removeFromQueue,
                                    onMoveQueueItem = viewModel::moveQueueItem,
                                    onClearUpcoming = viewModel::clearUpcomingQueue,
                                    onAddCurrentToPlaylist = { song ->
                                        showQueueToolsDialog = false
                                        playlistTargetSong = song
                                    },
                                )
                            }

                            quickActionSong?.let { target ->
                                SongQuickActionsDialog(
                                    song = target,
                                    onDismiss = { quickActionSong = null },
                                    onPlayNow = {
                                        viewModel.playSongFromList(target, listOf(target))
                                        navController.navigate(NowPlayingRoute) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onQueueNext = {
                                        viewModel.addToQueueNext(target)
                                    },
                                    onAddToPlaylist = {
                                        playlistTargetSong = target
                                    },
                                    onDownload = {
                                        viewModel.downloadSong(target)
                                    },
                                )
                            }

                            playlistTargetSong?.let { songForPlaylist ->
                                AddToPlaylistDialog(
                                    song = songForPlaylist,
                                    playlists = ownedPlaylists,
                                    imageLoader = viewModel.imageLoader,
                                    onDismiss = { playlistTargetSong = null },
                                    onSelectPlaylist = { pl ->
                                        playlistTargetSong = null
                                        platformVm.addSongToPlaylist(pl, songForPlaylist)
                                    },
                                    onCreateNewPlaylist = {
                                        createPlaylistSeedSong = songForPlaylist
                                        playlistTargetSong = null
                                        showCreatePlaylistFromDialog = true
                                    },
                                )
                            }

                            if (showCreatePlaylistFromDialog) {
                                CreateOrEditPlaylistDialog(
                                    onDismiss = {
                                        showCreatePlaylistFromDialog = false
                                        createPlaylistSeedSong = null
                                    },
                                    onConfirm = { name, desc, cover, isPub ->
                                        val seed = createPlaylistSeedSong
                                        showCreatePlaylistFromDialog = false
                                        createPlaylistSeedSong = null
                                        platformVm.createPlaylist(name, desc, cover, isPub, seed)
                                    },
                                )
                            }

                            AnimatedVisibility(
                                visible = !statusMessage.isNullOrBlank(),
                                enter = fadeIn(tween(180)) + slideInVertically { -it },
                                exit = fadeOut(tween(180)) + slideOutVertically { -it },
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .windowInsetsPadding(WindowInsets.safeDrawing)
                                    .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                            ) {
                                val bannerShape = RoundedCornerShape(999.dp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .widthIn(max = 420.dp)
                                        .clip(bannerShape)
                                        .background(androidx.compose.ui.graphics.Color(0xF0242426))
                                        .border(0.5.dp, androidx.compose.ui.graphics.Color(0x28FFFFFF), bannerShape)
                                        .clickable { platformVm.dismissStatus() }
                                        .padding(horizontal = 18.dp, vertical = 10.dp)
                                        .testTag("platform_status_banner"),
                                ) {
                                    Text(
                                        text = statusMessage.orEmpty(),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                viewModel.togglePlayPause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                viewModel.playNext()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                viewModel.playPrevious()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}

@Composable
private fun YouTubePlayerHostOverlay(
    youTubeController: YouTubePlayerController,
    targetBounds: Rect?,
    cornerRadiusDp: Float,
) {
    val density = LocalDensity.current
    val validBounds = targetBounds?.takeIf {
        it.left.isFinite() &&
            it.top.isFinite() &&
            it.width.isFinite() &&
            it.height.isFinite() &&
            it.width > 1f &&
            it.height > 1f
    }
    val playerModifier = if (validBounds != null) {
        val widthDp = with(density) { validBounds.width.toDp() }
        val heightDp = with(density) { validBounds.height.toDp() }
        Modifier
            .offset {
                IntOffset(validBounds.left.roundToInt(), validBounds.top.roundToInt())
            }
            .size(widthDp, heightDp)
    } else {
        Modifier.size(1.dp)
    }
    AndroidView(
        factory = { ctx ->
            youTubeController.getOrCreateHostContainer(
                context = ctx,
                cornerRadiusDp = cornerRadiusDp,
            )
        },
        update = { hostContainer ->
            youTubeController.updateHostContainer(
                container = hostContainer,
                cornerRadiusDp = cornerRadiusDp,
                visible = validBounds != null,
            )
        },
        modifier = playerModifier,
    )
}
