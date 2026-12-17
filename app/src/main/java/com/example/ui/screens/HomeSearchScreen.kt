package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.DownloadedSong
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.LibrarySubTab
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.PlatformDetailView
import com.example.data.model.PlatformSong
import com.example.data.model.PlaylistSongItem
import com.example.data.model.SavedAlbumRecord
import com.example.data.model.SearchFilterCategory
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.data.repository.RecommendationSnapshot
import com.example.data.repository.SongDownloader
import com.example.player.PlayerState
import com.example.ui.HomeTab
import com.example.ui.HomeUiState
import com.example.ui.PlaybackEngine
import com.example.ui.RemoteUiState
import com.example.ui.SearchUiState
import com.example.ui.components.AnimatedEqualizerBars
import com.example.ui.components.TvIconButton
import com.example.ui.components.TvSongCard
import com.example.ui.components.formatTime
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSearchScreen(
    homeTab: HomeTab,
    homeState: HomeUiState,
    searchState: SearchUiState,
    likedSongs: List<Song>,
    playerState: PlayerState,
    activeEngine: PlaybackEngine = PlaybackEngine.EXO,
    remoteState: RemoteUiState,
    imageLoader: ImageLoader,
    onSelectHomeTab: (HomeTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onVoiceInput: (String) -> Unit,
    onClearSearch: () -> Unit,
    onRetryHome: () -> Unit,
    onRefreshHome: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenCastDialog: () -> Unit,
    onMiniPlayerVideoBoundsChanged: (Rect?) -> Unit = {},
    downloadedSongs: List<DownloadedSong> = emptyList(),
    downloadedSongIds: Set<String> = emptySet(),
    downloadingSongIds: Set<String> = emptySet(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadedSong: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    recentLocalSongs: List<Song> = emptyList(),
    recommendations: RecommendationSnapshot? = null,
    isPlatformLoading: Boolean = false,
    catalogPageSize: Int = 12,
    librarySubTab: LibrarySubTab = LibrarySubTab.LIKED,
    ownedPlaylists: List<UserPlaylist> = emptyList(),
    publicPlaylists: List<UserPlaylist> = emptyList(),
    savedAlbums: List<SavedAlbumRecord> = emptyList(),
    followedArtists: List<FollowedArtistRecord> = emptyList(),
    listeningHistory: List<ListeningHistoryRecord> = emptyList(),
    searchFilter: SearchFilterCategory = SearchFilterCategory.ALL,
    searchHistory: List<String> = emptyList(),
    searchSuggestions: List<String> = emptyList(),
    detailView: PlatformDetailView? = null,
    selectedPlaylistSongs: List<PlaylistSongItem> = emptyList(),
    currentUserId: String = "",
    platformSongs: List<PlatformSong> = emptyList(),
    publishedArtists: List<ArtistProfile> = emptyList(),
    publishedAlbums: List<AlbumModel> = emptyList(),
    onSelectLibrarySubTab: (LibrarySubTab) -> Unit = {},
    onSelectSearchFilter: (SearchFilterCategory) -> Unit = {},
    onSelectSearchHistory: (String) -> Unit = {},
    onDeleteSearchHistory: (String) -> Unit = {},
    onCreatePlaylist: (name: String, description: String, coverUrl: String, isPublic: Boolean) -> Unit = { _, _, _, _ -> },
    onUpdatePlaylist: (UserPlaylist, name: String?, description: String?, coverUrl: String?, isPublic: Boolean?) -> Unit = { _, _, _, _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onAddSongToPlaylist: (UserPlaylist, Song) -> Unit = { _, _ -> },
    onRemoveSongFromPlaylist: (UserPlaylist, String) -> Unit = { _, _ -> },
    onMarkPlaylistPlayed: (UserPlaylist) -> Unit = {},
    onToggleSaveAlbum: (AlbumModel) -> Unit = {},
    onToggleFollowArtist: (ArtistProfile) -> Unit = {},
    onOpenArtist: (ArtistProfile) -> Unit = {},
    onOpenAlbum: (AlbumModel) -> Unit = {},
    onOpenPlaylist: (UserPlaylist) -> Unit = {},
    onCloseDetailView: () -> Unit = {},
    onLoadMoreCatalog: () -> Unit = {},
    onSongOptions: (Song) -> Unit = {},
    isGuest: Boolean = false,
    userDisplayName: String = "",
    onRequestSignIn: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                onVoiceInput(spoken)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
    ) {
        val isTvWide = maxWidth >= 680.dp
        val horizontalPadding = if (isTvWide) 36.dp else 18.dp
        val cardWidth = if (isTvWide) 186.dp else 152.dp
        val showMiniPlayer = playerState.currentSong != null
        val listBottomPadding = when {
            !isTvWide && showMiniPlayer -> 158.dp
            !isTvWide -> 88.dp
            showMiniPlayer -> 96.dp
            else -> 32.dp
        }

        Column(modifier = Modifier.fillMaxSize()) {
            TopSearchHeader(
                homeTab = homeTab,
                query = searchState.query,
                isTvWide = isTvWide,
                isGuest = isGuest,
                userDisplayName = userDisplayName,
                onSelectHomeTab = onSelectHomeTab,
                onQueryChange = onSearchQueryChange,
                onSubmit = { onSearchSubmit(searchState.query) },
                onClear = onClearSearch,
                onVoiceClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak song")
                    }
                    runCatching { voiceLauncher.launch(intent) }
                },
                onOpenSettings = onOpenSettings,
                onProfileClick = onOpenSettings,
                onRequestSignIn = onRequestSignIn,
                modifier = Modifier.padding(
                    horizontal = horizontalPadding,
                    vertical = if (isTvWide) 12.dp else 8.dp,
                ),
            )

            if (searchState.query.isBlank() && searchHistory.isNotEmpty() && homeTab == HomeTab.HOME) {
                SearchHistoryTray(
                    history = searchHistory,
                    horizontalPadding = horizontalPadding,
                    onSelectHistory = onSelectSearchHistory,
                    onDeleteHistory = onDeleteSearchHistory,
                )
            }

            val allKnownArtists = remember(publishedArtists, recommendations) {
                (publishedArtists + recommendations?.featuredArtists.orEmpty())
                    .distinctBy { it.name.trim().lowercase() }
            }
            val allKnownAlbums = remember(publishedAlbums, recommendations) {
                (publishedAlbums + recommendations?.featuredAlbums.orEmpty() + recommendations?.newReleases.orEmpty())
                    .distinctBy { "${it.title.trim().lowercase()}::${it.artistName.trim().lowercase()}" }
            }

            val contentViewKey = when {
                searchState.query.isNotBlank() -> "search"
                homeTab == HomeTab.LIKED -> "liked"
                homeTab == HomeTab.DOWNLOADS -> "downloads"
                else -> "home"
            }

            AnimatedContent(
                targetState = contentViewKey,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.99f, animationSpec = tween(220)))
                        .togetherWith(fadeOut(tween(160)) + scaleOut(targetScale = 0.99f, animationSpec = tween(160)))
                },
                label = "homeTabTransition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { activeKey ->
                when (activeKey) {
                    "search" -> {
                        if (recommendations != null) {
                            val qLower = searchState.query.trim().lowercase()
                            val matchingArtists = remember(qLower, allKnownArtists) {
                                allKnownArtists.filter {
                                    it.name.lowercase().contains(qLower) || it.genre.lowercase().contains(qLower)
                                }.take(12)
                            }
                            val matchingAlbums = remember(qLower, allKnownAlbums) {
                                allKnownAlbums.filter {
                                    it.title.lowercase().contains(qLower) || it.artistName.lowercase().contains(qLower)
                                }.take(12)
                            }
                            val matchingPlaylists = remember(qLower, ownedPlaylists, publicPlaylists) {
                                (ownedPlaylists + publicPlaylists)
                                    .distinctBy { it.id }
                                    .filter {
                                        it.name.lowercase().contains(qLower) ||
                                            it.description.lowercase().contains(qLower) ||
                                            it.ownerName.lowercase().contains(qLower)
                                    }
                                    .take(12)
                            }
                            val platformMatches = remember(qLower, platformSongs) {
                                platformSongs.filter {
                                    it.published && (
                                        it.title.lowercase().contains(qLower) ||
                                            it.artistName.lowercase().contains(qLower) ||
                                            it.albumName.lowercase().contains(qLower) ||
                                            it.genre.lowercase().contains(qLower)
                                        )
                                }.map { it.toSong() }
                            }
                            EnhancedSearchResultsView(
                                searchState = searchState,
                                selectedFilter = searchFilter,
                                suggestions = searchSuggestions,
                                matchingArtists = matchingArtists,
                                matchingAlbums = matchingAlbums,
                                matchingPlaylists = matchingPlaylists,
                                platformMatchingSongs = platformMatches,
                                activeSongId = playerState.currentSong?.id,
                                isPlaying = playerState.isPlaying,
                                downloadedSongIds = downloadedSongIds,
                                downloadingSongIds = downloadingSongIds,
                                imageLoader = imageLoader,
                                horizontalPadding = horizontalPadding,
                                bottomPadding = listBottomPadding,
                                onSelectFilter = onSelectSearchFilter,
                                onSuggestionClick = onSelectSearchHistory,
                                onSongClick = onSongClick,
                                onDownloadSong = onDownloadSong,
                                onSongOptions = onSongOptions,
                                onArtistClick = onOpenArtist,
                                onAlbumClick = onOpenAlbum,
                                onPlaylistClick = onOpenPlaylist,
                                onRetrySearch = { onSearchSubmit(searchState.query) },
                            )
                        } else {
                            SearchResultsContent(
                                searchState = searchState,
                                activeSongId = playerState.currentSong?.id,
                                isPlaying = playerState.isPlaying,
                                downloadedSongIds = downloadedSongIds,
                                downloadingSongIds = downloadingSongIds,
                                imageLoader = imageLoader,
                                isTvWide = isTvWide,
                                horizontalPadding = horizontalPadding,
                                bottomPadding = listBottomPadding,
                                onSongClick = onSongClick,
                                onDownloadSong = onDownloadSong,
                                onRetrySearch = { onSearchSubmit(searchState.query) },
                            )
                        }
                    }
                    "liked" -> {
                        if (recommendations != null) {
                            LibraryHubScreen(
                                selectedSubTab = librarySubTab,
                                onSelectSubTab = onSelectLibrarySubTab,
                                likedSongs = likedSongs,
                                ownedPlaylists = ownedPlaylists,
                                publicPlaylists = publicPlaylists,
                                savedAlbums = savedAlbums,
                                followedArtists = followedArtists,
                                listeningHistory = listeningHistory,
                                recentLocalSongs = recentLocalSongs,
                                allKnownArtists = allKnownArtists,
                                allKnownAlbums = allKnownAlbums,
                                imageLoader = imageLoader,
                                cardWidth = cardWidth,
                                horizontalPadding = horizontalPadding,
                                bottomPadding = listBottomPadding,
                                onSongClick = onSongClick,
                                onOpenPlaylist = onOpenPlaylist,
                                onCreatePlaylist = onCreatePlaylist,
                                onOpenAlbum = onOpenAlbum,
                                onOpenArtist = onOpenArtist,
                                onSongOptions = onSongOptions,
                            )
                        } else {
                            LikedSongsGrid(
                                likedSongs = likedSongs,
                                imageLoader = imageLoader,
                                cardWidth = cardWidth,
                                horizontalPadding = horizontalPadding,
                                bottomPadding = listBottomPadding,
                                onSongClick = onSongClick,
                            )
                        }
                    }
                    "downloads" -> {
                        DownloadedSongsContent(
                            downloadedSongs = downloadedSongs,
                            activeSongId = playerState.currentSong?.id,
                            isPlaying = playerState.isPlaying,
                            imageLoader = imageLoader,
                            horizontalPadding = horizontalPadding,
                            bottomPadding = listBottomPadding,
                            onSongClick = onSongClick,
                            onDeleteDownload = onDeleteDownloadedSong,
                        )
                    }
                    else -> {
                        val hasDiscoveryContent = recommendations != null && (
                            recommendations.personalizedSongs.isNotEmpty() ||
                                recommendations.continueListening.isNotEmpty() ||
                                recommendations.featuredArtists.isNotEmpty() ||
                                recommendations.newReleases.isNotEmpty() ||
                                recommendations.recommendedPlaylists.isNotEmpty()
                            )
                        when {
                            homeState.isLoading && !hasDiscoveryContent -> LoadingCenterState()
                            homeState.errorMessage != null && homeState.sections.isEmpty() && !hasDiscoveryContent -> {
                                ErrorRetryState(
                                    message = homeState.errorMessage,
                                    onRetry = onRetryHome,
                                )
                            }
                            else -> {
                                val pullState = rememberPullToRefreshState()
                                PullToRefreshBox(
                                    isRefreshing = homeState.isRefreshing,
                                    onRefresh = onRefreshHome,
                                    state = pullState,
                                    indicator = {
                                        PullToRefreshDefaults.Indicator(
                                            state = pullState,
                                            isRefreshing = homeState.isRefreshing,
                                            color = AccentRed,
                                            modifier = Modifier.align(Alignment.TopCenter),
                                        )
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    val uniqueSections = remember(homeState.sections) {
                                        homeState.sections.distinctBy { it.id }
                                    }
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPadding),
                                        verticalArrangement = Arrangement.spacedBy(26.dp),
                                    ) {
                                        if (recommendations != null) {
                                            platformDiscoveryHomeItems(
                                                snapshot = recommendations,
                                                isLoadingSkeletons = isPlatformLoading,
                                                catalogPageSize = catalogPageSize,
                                                imageLoader = imageLoader,
                                                cardWidth = cardWidth,
                                                horizontalPadding = horizontalPadding,
                                                onSongClick = onSongClick,
                                                onArtistClick = onOpenArtist,
                                                onAlbumClick = onOpenAlbum,
                                                onPlaylistClick = onOpenPlaylist,
                                                onLoadMore = onLoadMoreCatalog,
                                            )
                                        }
                                        items(uniqueSections, key = { it.id }) { section ->
                                            val uniqueSongs = remember(section.id, section.songs) {
                                                section.songs.distinctBy { it.id }
                                            }
                                            Column(modifier = Modifier.animateItem()) {
                                                AppleSectionHeaderRow(
                                                    title = section.title,
                                                    horizontalPadding = horizontalPadding,
                                                )
                                                Spacer(modifier = Modifier.height(10.dp))
                                                LazyRow(
                                                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                                ) {
                                                    items(uniqueSongs, key = { "${section.id}_${it.id}" }) { song ->
                                                        TvSongCard(
                                                            song = song,
                                                            imageLoader = imageLoader,
                                                            cardWidth = cardWidth,
                                                            onClick = { onSongClick(song, uniqueSongs) },
                                                            modifier = Modifier.animateItem(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (detailView != null) {
            val allKnownArtists = remember(publishedArtists, recommendations) {
                (publishedArtists + recommendations?.featuredArtists.orEmpty())
                    .distinctBy { it.name.trim().lowercase() }
            }
            val allKnownAlbums = remember(publishedAlbums, recommendations) {
                (publishedAlbums + recommendations?.featuredAlbums.orEmpty() + recommendations?.newReleases.orEmpty())
                    .distinctBy { "${it.title.trim().lowercase()}::${it.artistName.trim().lowercase()}" }
            }
            val allCatalogSongs = remember(platformSongs, homeState.sections, recommendations) {
                (platformSongs.filter { it.published }.map { it.toSong() } +
                    homeState.sections.flatMap { it.songs } +
                    recommendations?.personalizedSongs.orEmpty())
                    .distinctBy { it.id }
            }
            val isAlbumSaved = detailView is PlatformDetailView.Album &&
                savedAlbums.any { it.albumId == detailView.album.id }
            val isArtistFollowed = detailView is PlatformDetailView.Artist &&
                followedArtists.any { it.artistId == detailView.artist.id }
            PlatformDetailOverlay(
                detailView = detailView,
                currentUserId = currentUserId,
                catalogSongs = allCatalogSongs,
                allAlbums = allKnownAlbums,
                allArtists = allKnownArtists,
                selectedPlaylistSongs = selectedPlaylistSongs,
                isAlbumSaved = isAlbumSaved,
                isArtistFollowed = isArtistFollowed,
                imageLoader = imageLoader,
                onClose = onCloseDetailView,
                onPlaySongs = onSongClick,
                onToggleSaveAlbum = onToggleSaveAlbum,
                onToggleFollowArtist = onToggleFollowArtist,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onUpdatePlaylist = onUpdatePlaylist,
                onDeletePlaylist = onDeletePlaylist,
                onAddSongToPlaylist = onAddSongToPlaylist,
                onRemoveSongFromPlaylist = onRemoveSongFromPlaylist,
                onMarkPlaylistPlayed = onMarkPlaylistPlayed,
                onSongOptions = onSongOptions,
            )
        }

        // Apple Music Floating Mini-Player + Docked Frosted Bottom Tab Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val currentSong = playerState.currentSong
            if (currentSong != null) {
                MinimizedBottomPlayer(
                    song = currentSong,
                    playerState = playerState,
                    activeEngine = activeEngine,
                    isRemoteConnected = remoteState.connectedDevice != null,
                    isWide = isTvWide,
                    imageLoader = imageLoader,
                    onOpenNowPlaying = onOpenNowPlaying,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onVideoSlotBoundsChanged = onMiniPlayerVideoBoundsChanged,
                    modifier = Modifier
                        .padding(
                            horizontal = if (isTvWide) horizontalPadding else 10.dp,
                            vertical = if (isTvWide) 12.dp else 8.dp,
                        )
                        .then(if (isTvWide) Modifier.navigationBarsPadding() else Modifier),
                )
            }

            if (!isTvWide) {
                PhoneLiquidGlassBottomNav(
                    homeTab = homeTab,
                    hasSearchQuery = searchState.query.isNotBlank(),
                    onSelectTab = { tab ->
                        if (searchState.query.isNotBlank()) {
                            onClearSearch()
                        }
                        onSelectHomeTab(tab)
                    },
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun TopSearchHeader(
    homeTab: HomeTab,
    query: String,
    isTvWide: Boolean,
    isGuest: Boolean,
    userDisplayName: String,
    onSelectHomeTab: (HomeTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onVoiceClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onProfileClick: () -> Unit,
    onRequestSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isTvWide) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
            )

            TvTopGlassNavBar(
                homeTab = homeTab,
                query = query,
                onSelectHomeTab = onSelectHomeTab,
                onOpenSettings = onOpenSettings,
            )

            SearchInputPill(
                query = query,
                onQueryChange = onQueryChange,
                onSubmit = onSubmit,
                onClear = onClear,
                onVoiceClick = onVoiceClick,
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        val largeTitle = when {
            query.isNotBlank() -> "Search"
            homeTab == HomeTab.LIKED -> "Library"
            homeTab == HomeTab.DOWNLOADS -> "Downloaded"
            else -> "Home"
        }
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = largeTitle,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isGuest) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("home_sign_in_button")
                                .clickable(onClick = onRequestSignIn)
                                .padding(horizontal = 6.dp),
                        ) {
                            Text(
                                text = "Sign In",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = AccentRed,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(ObsidianSurface)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("home_profile_button")
                            .clickable(onClick = onProfileClick),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (isGuest) ObsidianElevated else AccentRed),
                        ) {
                            val initial = userDisplayName.trim().firstOrNull()?.uppercase()
                            if (!isGuest && initial != null) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "Account",
                                    tint = if (isGuest) TextSecondary else TextPrimary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
            SearchInputPill(
                query = query,
                onQueryChange = onQueryChange,
                onSubmit = onSubmit,
                onClear = onClear,
                onVoiceClick = onVoiceClick,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TvTopGlassNavBar(
    homeTab: HomeTab,
    query: String,
    onSelectHomeTab: (HomeTab) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(pillShape)
            .background(ObsidianSurface)
            .border(0.5.dp, Color(0x24FFFFFF), pillShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TvIconButton(
            icon = Icons.Rounded.Home,
            contentDescription = stringResource(R.string.home_cd),
            onClick = { onSelectHomeTab(HomeTab.HOME) },
            size = 48.dp,
            iconSize = 21.dp,
            iconTint = if (homeTab == HomeTab.HOME && query.isBlank()) AccentRed else TextSecondary,
            useTranslucentSurface = false,
            testTag = "nav_home_button",
        )

        TvIconButton(
            icon = if (homeTab == HomeTab.LIKED) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(R.string.liked_songs_cd),
            onClick = { onSelectHomeTab(HomeTab.LIKED) },
            size = 48.dp,
            iconSize = 21.dp,
            iconTint = if (homeTab == HomeTab.LIKED && query.isBlank()) AccentRed else TextSecondary,
            useTranslucentSurface = false,
            testTag = "nav_liked_button",
        )

        TvIconButton(
            painter = painterResource(R.drawable.ic_download_done),
            contentDescription = stringResource(R.string.downloads_cd),
            onClick = { onSelectHomeTab(HomeTab.DOWNLOADS) },
            size = 48.dp,
            iconSize = 21.dp,
            iconTint = if (homeTab == HomeTab.DOWNLOADS && query.isBlank()) AccentRed else TextSecondary,
            useTranslucentSurface = false,
            testTag = "nav_downloads_button",
        )

        TvIconButton(
            painter = painterResource(R.drawable.ic_settings),
            contentDescription = stringResource(R.string.settings_cd),
            onClick = onOpenSettings,
            size = 48.dp,
            iconSize = 21.dp,
            iconTint = TextSecondary,
            useTranslucentSurface = false,
            testTag = "nav_settings_button",
        )
    }
}

@Composable
private fun PhoneLiquidGlassBottomNav(
    homeTab: HomeTab,
    hasSearchQuery: Boolean,
    onSelectTab: (HomeTab) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val selectedIndex = when {
        hasSearchQuery -> -1
        homeTab == HomeTab.HOME -> 0
        homeTab == HomeTab.LIKED -> 1
        homeTab == HomeTab.DOWNLOADS -> 2
        else -> 0
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xEE101012))
            .navigationBarsPadding()
            .testTag("phone_bottom_nav_bar"),
    ) {
        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhoneBottomNavItem(
                label = stringResource(R.string.home_cd),
                selected = selectedIndex == 0,
                testTag = "nav_home_button",
                onClick = { onSelectTab(HomeTab.HOME) },
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = stringResource(R.string.home_cd),
                    tint = tint,
                    modifier = Modifier.size(23.dp),
                )
            }

            PhoneBottomNavItem(
                label = "Library",
                selected = selectedIndex == 1,
                testTag = "nav_liked_button",
                onClick = { onSelectTab(HomeTab.LIKED) },
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    imageVector = if (selectedIndex == 1) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(R.string.liked_songs_cd),
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }

            PhoneBottomNavItem(
                label = "Offline",
                selected = selectedIndex == 2,
                testTag = "nav_downloads_button",
                onClick = { onSelectTab(HomeTab.DOWNLOADS) },
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    painter = painterResource(R.drawable.ic_download_done),
                    contentDescription = stringResource(R.string.downloads_cd),
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }

            PhoneBottomNavItem(
                label = "Settings",
                selected = false,
                testTag = "nav_settings_button",
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings_cd),
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun PhoneBottomNavItem(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMedium),
        label = "navItemScale",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) AccentRed else TextSecondary,
        animationSpec = tween(180),
        label = "navItemTint",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag(testTag)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        icon(tint)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun MinimizedBottomPlayer(
    song: Song,
    playerState: PlayerState,
    activeEngine: PlaybackEngine,
    isRemoteConnected: Boolean,
    isWide: Boolean,
    imageLoader: ImageLoader,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVideoSlotBoundsChanged: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLocalYouTube = !isRemoteConnected && activeEngine == PlaybackEngine.YOUTUBE
    var lastMiniBounds by remember { mutableStateOf<Rect?>(null) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pillScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "miniPlayerScale",
    )

    LaunchedEffect(isLocalYouTube, lastMiniBounds) {
        onVideoSlotBoundsChanged(if (isLocalYouTube) lastMiniBounds else null)
    }

    DisposableEffect(Unit) {
        onDispose {
            onVideoSlotBoundsChanged(null)
        }
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pillScale
                scaleY = pillScale
            }
            .shadow(elevation = 16.dp, shape = shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xF4252528), Color(0xF61B1B1E)),
                ),
            )
            .border(0.5.dp, Color(0x24FFFFFF), shape)
            .testTag("mini_now_playing_pill")
            .clickable(interactionSource = interactionSource, indication = null, onClick = onOpenNowPlaying),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(if (isLocalYouTube) 64.dp else 42.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(ObsidianSurface)
                        .onGloballyPositioned { coords ->
                            val measured = if (coords.isAttached) {
                                runCatching { coords.boundsInRoot() }.getOrNull()
                            } else {
                                null
                            }
                            if (measured != lastMiniBounds) {
                                lastMiniBounds = measured
                            }
                            onVideoSlotBoundsChanged(if (isLocalYouTube) measured else null)
                        },
                ) {
                    if (!isLocalYouTube) {
                        AsyncImage(
                            model = song.artworkUrl,
                            imageLoader = imageLoader,
                            contentDescription = stringResource(R.string.now_playing_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (playerState.isPlaying) {
                            AnimatedEqualizerBars(isPlaying = true)
                        }
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .basicMarquee(iterations = Int.MAX_VALUE),
                        )
                    }
                    Text(
                        text = playerState.errorMessage?.takeIf { it.isNotBlank() }
                            ?: if (playerState.isBuffering) "Loading…" else song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!playerState.errorMessage.isNullOrBlank()) AccentRed else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (isWide) {
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_skip_previous),
                            contentDescription = stringResource(R.string.previous_cd),
                            onClick = onPrevious,
                            size = 48.dp,
                            iconSize = 22.dp,
                            useTranslucentSurface = false,
                            testTag = "mini_previous_button",
                        )
                    }
                    if (playerState.isPlaying) {
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_pause),
                            contentDescription = stringResource(R.string.pause_cd),
                            onClick = onTogglePlayPause,
                            size = 48.dp,
                            iconSize = 26.dp,
                            useTranslucentSurface = false,
                            testTag = "mini_play_pause_button",
                        )
                    } else {
                        TvIconButton(
                            icon = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.play_cd),
                            onClick = onTogglePlayPause,
                            size = 48.dp,
                            iconSize = 28.dp,
                            useTranslucentSurface = false,
                            testTag = "mini_play_pause_button",
                        )
                    }
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_skip_next),
                        contentDescription = stringResource(R.string.next_cd),
                        onClick = onNext,
                        size = 48.dp,
                        iconSize = 22.dp,
                        useTranslucentSurface = false,
                        testTag = "mini_next_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun LikedSongsGrid(
    likedSongs: List<Song>,
    imageLoader: ImageLoader,
    cardWidth: Dp,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
) {
    if (likedSongs.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Icon(
                imageVector = Icons.Rounded.FavoriteBorder,
                contentDescription = stringResource(R.string.liked_songs_cd),
                tint = TextMuted,
                modifier = Modifier.size(48.dp),
            )
        }
    } else {
        val uniqueLiked = remember(likedSongs) { likedSongs.distinctBy { it.id } }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = cardWidth),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 6.dp,
                bottom = bottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(uniqueLiked, key = { "liked_${it.id}" }) { song ->
                TvSongCard(
                    song = song,
                    imageLoader = imageLoader,
                    cardWidth = cardWidth,
                    onClick = { onSongClick(song, uniqueLiked) },
                )
            }
        }
    }
}

@Composable
private fun SearchInputPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onVoiceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val textFieldFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(ObsidianSurface)
            .then(
                if (isFocused) {
                    Modifier.border(1.dp, AccentRed.copy(alpha = 0.7f), shape)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (isFocused) AccentRed else TextSecondary,
                modifier = Modifier.size(20.dp),
            )

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .clickable { textFieldFocusRequester.requestFocus() },
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                    cursorBrush = SolidColor(AccentRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            onSubmit()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input")
                        .focusRequester(textFieldFocusRequester)
                        .onFocusChanged { isFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter || event.key == Key.Enter)
                            ) {
                                keyboardController?.show()
                                false
                            } else {
                                false
                            }
                        },
                )
            }

            if (query.isNotEmpty()) {
                TvIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.clear_search_cd),
                    onClick = onClear,
                    size = 48.dp,
                    iconSize = 18.dp,
                    useTranslucentSurface = false,
                    testTag = "clear_search_button",
                )
            } else {
                TvIconButton(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = stringResource(R.string.voice_search_cd),
                    onClick = onVoiceClick,
                    size = 48.dp,
                    iconSize = 18.dp,
                    iconTint = TextSecondary,
                    useTranslucentSurface = false,
                    testTag = "voice_search_button",
                )
            }
        }
    }
}

@Composable
private fun DownloadedSongsContent(
    downloadedSongs: List<DownloadedSong>,
    activeSongId: String?,
    isPlaying: Boolean,
    imageLoader: ImageLoader,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
    onDeleteDownload: (String) -> Unit,
) {
    if (downloadedSongs.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = stringResource(R.string.downloads_cd),
                    tint = TextMuted,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "No Downloaded Music",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val songsList = remember(downloadedSongs) { downloadedSongs.map { it.song } }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${downloadedSongs.size} Downloaded",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Button(
                onClick = { onSongClick(songsList.first(), songsList) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianElevated,
                    contentColor = AccentRed,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("downloads_play_all_button"),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Play All", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(
                top = 6.dp,
                bottom = bottomPadding,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(downloadedSongs, key = { "dl_${it.song.id}" }) { record ->
                val isActive = record.song.id == activeSongId
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("downloaded_row_${record.song.id}")
                            .clickable { onSongClick(record.song, songsList) }
                            .padding(horizontal = horizontalPadding, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = record.song.artworkUrl.ifBlank { record.song.highResArtworkUrl },
                            imageLoader = imageLoader,
                            contentDescription = record.song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianSurface),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isActive) {
                                    AnimatedEqualizerBars(isPlaying = isPlaying)
                                }
                                Text(
                                    text = record.song.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (isActive) AccentRed else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Text(
                                text = record.song.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                if (record.fileSizeBytes > 0L) {
                                    append(SongDownloader.formatBytes(record.fileSizeBytes))
                                } else {
                                    append("Offline")
                                }
                                if (record.syncedLines.isNotEmpty() || !record.plainLyrics.isNullOrBlank()) {
                                    append(" • Synced Lyrics")
                                }
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentRed,
                                maxLines = 1,
                            )
                        }
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.delete_download_cd),
                            onClick = { onDeleteDownload(record.song.id) },
                            size = 48.dp,
                            iconSize = 20.dp,
                            iconTint = TextSecondary,
                            useTranslucentSurface = false,
                            testTag = "delete_download_${record.song.id}",
                        )
                    }
                    HorizontalDivider(
                        color = AppleHairlineDivider,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = horizontalPadding + 64.dp, end = horizontalPadding),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultsContent(
    searchState: SearchUiState,
    activeSongId: String?,
    isPlaying: Boolean,
    downloadedSongIds: Set<String>,
    downloadingSongIds: Set<String>,
    imageLoader: ImageLoader,
    isTvWide: Boolean,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
    onDownloadSong: (Song) -> Unit,
    onRetrySearch: () -> Unit,
) {
    when {
        searchState.isSearching && searchState.results.isEmpty() -> LoadingCenterState()
        !searchState.isSearching && searchState.results.isEmpty() && searchState.hasSearched -> {
            if (!searchState.errorMessage.isNullOrBlank()) {
                ErrorRetryState(
                    message = searchState.errorMessage,
                    onRetry = onRetrySearch,
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_music_note),
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }
        }
        else -> {
            val uniqueResults = remember(searchState.results) { searchState.results.distinctBy { it.id } }
            if (isTvWide) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        bottom = bottomPadding,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uniqueResults, key = { "search_${it.id}" }) { song ->
                        SearchSongListRow(
                            song = song,
                            isActive = song.id == activeSongId,
                            isPlaying = isPlaying,
                            isDownloaded = song.id in downloadedSongIds,
                            isDownloading = song.id in downloadingSongIds,
                            imageLoader = imageLoader,
                            horizontalPadding = 0.dp,
                            onClick = { onSongClick(song, uniqueResults) },
                            onDownloadClick = { onDownloadSong(song) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = bottomPadding),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uniqueResults, key = { "search_${it.id}" }) { song ->
                        SearchSongListRow(
                            song = song,
                            isActive = song.id == activeSongId,
                            isPlaying = isPlaying,
                            isDownloaded = song.id in downloadedSongIds,
                            isDownloading = song.id in downloadingSongIds,
                            imageLoader = imageLoader,
                            horizontalPadding = horizontalPadding,
                            onClick = { onSongClick(song, uniqueResults) },
                            onDownloadClick = { onDownloadSong(song) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSongListRow(
    song: Song,
    isActive: Boolean,
    isPlaying: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    imageLoader: ImageLoader,
    horizontalPadding: Dp,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.98f
            isFocused -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "searchRowScale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isFocused) Modifier.background(ObsidianSurface) else Modifier)
                .testTag("song_card_${song.id}")
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                        onClick()
                        true
                    } else {
                        false
                    }
                }
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = song.artworkUrl.ifBlank { song.highResArtworkUrl },
                imageLoader = imageLoader,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurface),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isActive) {
                        AnimatedEqualizerBars(isPlaying = isPlaying)
                    }
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (isActive) AccentRed else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (song.durationMs > 0L) {
                Text(
                    text = formatTime(song.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }

            if (isDownloading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp),
                ) {
                    CircularProgressIndicator(
                        color = AccentRed,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                TvIconButton(
                    painter = painterResource(
                        if (isDownloaded) R.drawable.ic_download_done else R.drawable.ic_download,
                    ),
                    contentDescription = stringResource(
                        if (isDownloaded) R.string.downloaded_cd else R.string.download_song_cd,
                    ),
                    onClick = onDownloadClick,
                    size = 48.dp,
                    iconSize = 20.dp,
                    iconTint = if (isDownloaded) AccentRed else TextSecondary,
                    useTranslucentSurface = false,
                    testTag = "search_download_${song.id}",
                )
            }
        }
        HorizontalDivider(
            color = AppleHairlineDivider,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = horizontalPadding + 62.dp, end = horizontalPadding),
        )
    }
}

@Composable
private fun LoadingCenterState() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        CircularProgressIndicator(
            color = AccentRed,
            strokeWidth = 3.dp,
            modifier = Modifier.size(38.dp),
        )
    }
}

@Composable
private fun ErrorRetryState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            TvIconButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = "Retry",
                onClick = onRetry,
                isPrimary = true,
                testTag = "retry_home_button",
            )
        }
    }
}
