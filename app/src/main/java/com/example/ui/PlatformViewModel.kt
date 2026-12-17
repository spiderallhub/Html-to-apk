package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AdminStatsSummary
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.LibrarySubTab
import com.example.data.model.LikedSongRecord
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.PlatformDetailView
import com.example.data.model.PlatformSong
import com.example.data.model.PlaylistSongItem
import com.example.data.model.SavedAlbumRecord
import com.example.data.model.SearchFilterCategory
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.data.model.UserPreferencesRecord
import com.example.data.model.UserProfile
import com.example.data.repository.AdminCatalogRepository
import com.example.data.repository.GuestFollowedArtistEntry
import com.example.data.repository.GuestPlaylistEntry
import com.example.data.repository.GuestPlaylistSongEntry
import com.example.data.repository.GuestSavedAlbumEntry
import com.example.data.repository.KishanfyCloudRepository
import com.example.data.repository.LocalMusicPrefs
import com.example.data.repository.RecommendationProvider
import com.example.data.repository.RecommendationSnapshot
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface PlatformUiState<out T> {
    data object Loading : PlatformUiState<Nothing>
    data class Success<T>(val data: T) : PlatformUiState<T>
    data class Error(val message: String) : PlatformUiState<Nothing>
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlatformViewModel(
    private val cloudRepo: KishanfyCloudRepository,
    private val adminRepo: AdminCatalogRepository,
    private val recommender: RecommendationProvider,
    val currentUserId: String,
    val currentUserEmail: String,
    val isEmailVerified: Boolean,
    val userDisplayName: String,
    val userPhotoUrl: String,
    currentFirebaseUser: FirebaseUser? = null,
    val isGuest: Boolean = false,
    private val localPrefs: LocalMusicPrefs? = null,
) : ViewModel() {

    private val isCloudAuthenticated: Boolean
        get() = !isGuest && currentUserId.isNotBlank()

    private val _catalogSeedSongs = MutableStateFlow<List<Song>>(emptyList())
    private val _recentLocalSongs = MutableStateFlow<List<Song>>(emptyList())
    private val _localLikedSongs = MutableStateFlow<List<Song>>(emptyList())

    private val _librarySubTab = MutableStateFlow(LibrarySubTab.LIKED)
    val librarySubTab: StateFlow<LibrarySubTab> = _librarySubTab.asStateFlow()

    private val _searchFilter = MutableStateFlow(SearchFilterCategory.ALL)
    val searchFilter: StateFlow<SearchFilterCategory> = _searchFilter.asStateFlow()

    private val _detailView = MutableStateFlow<PlatformDetailView?>(null)
    val detailView: StateFlow<PlatformDetailView?> = _detailView.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _catalogPageSize = MutableStateFlow(12)
    val catalogPageSize: StateFlow<Int> = _catalogPageSize.asStateFlow()

    // Guest-mode local persistence backing flows (zero Firestore dependency when unauthenticated)
    private val _guestPlaylistsRaw = MutableStateFlow(
        if (isGuest) localPrefs?.loadGuestPlaylists().orEmpty() else emptyList(),
    )
    private val _guestSavedAlbumsRaw = MutableStateFlow(
        if (isGuest) localPrefs?.loadGuestSavedAlbums().orEmpty() else emptyList(),
    )
    private val _guestFollowedArtistsRaw = MutableStateFlow(
        if (isGuest) localPrefs?.loadGuestFollowedArtists().orEmpty() else emptyList(),
    )
    private val _guestSearchHistory = MutableStateFlow(
        if (isGuest) localPrefs?.loadGuestSearchHistory().orEmpty() else emptyList(),
    )

    val isAdmin: StateFlow<Boolean> = if (!isCloudAuthenticated) {
        MutableStateFlow(false)
    } else {
        cloudRepo.observeAdminAccess(currentUserId)
            .map { it || cloudRepo.isBootstrapAdminEmail(currentUserEmail, isEmailVerified) }
            .catch { err ->
                rethrowPureCancellation(err)
                emit(cloudRepo.isBootstrapAdminEmail(currentUserEmail, isEmailVerified))
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000L),
                cloudRepo.isBootstrapAdminEmail(currentUserEmail, isEmailVerified),
            )
    }

    val userProfile: StateFlow<UserProfile?> = if (!isCloudAuthenticated) {
        MutableStateFlow(null)
    } else {
        cloudRepo.observeUserProfile(currentUserId)
            .safeFallback(null)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    }

    val platformSongsState: StateFlow<PlatformUiState<List<PlatformSong>>> = if (!isCloudAuthenticated) {
        MutableStateFlow(PlatformUiState.Success(emptyList()))
    } else {
        cloudRepo.observePublishedSongs()
            .map<List<PlatformSong>, PlatformUiState<List<PlatformSong>>> { PlatformUiState.Success(it) }
            .catch { err ->
                rethrowPureCancellation(err)
                emit(PlatformUiState.Error(err.localizedMessage ?: "Unable to load catalog"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), PlatformUiState.Loading)
    }

    val platformSongs: StateFlow<List<PlatformSong>> = platformSongsState
        .map { (it as? PlatformUiState.Success)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val publishedArtists: StateFlow<List<ArtistProfile>> = if (!isCloudAuthenticated) {
        MutableStateFlow(emptyList())
    } else {
        cloudRepo.observePublishedArtists()
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val publishedAlbums: StateFlow<List<AlbumModel>> = if (!isCloudAuthenticated) {
        MutableStateFlow(emptyList())
    } else {
        cloudRepo.observePublishedAlbums()
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val ownedPlaylists: StateFlow<List<UserPlaylist>> = if (!isCloudAuthenticated) {
        _guestPlaylistsRaw
            .map { list -> list.map { it.toUserPlaylist() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    } else {
        cloudRepo.observeOwnedPlaylists(currentUserId)
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val publicPlaylists: StateFlow<List<UserPlaylist>> = if (!isCloudAuthenticated) {
        MutableStateFlow(emptyList())
    } else {
        cloudRepo.observePublicPlaylists()
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val cloudLikedSongs: StateFlow<List<LikedSongRecord>> = if (!isCloudAuthenticated) {
        MutableStateFlow(emptyList())
    } else {
        cloudRepo.observeLikedSongs(currentUserId)
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val savedAlbums: StateFlow<List<SavedAlbumRecord>> = if (!isCloudAuthenticated) {
        _guestSavedAlbumsRaw
            .map { list -> list.map { it.toSavedAlbumRecord() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    } else {
        cloudRepo.observeSavedAlbums(currentUserId)
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val followedArtists: StateFlow<List<FollowedArtistRecord>> = if (!isCloudAuthenticated) {
        _guestFollowedArtistsRaw
            .map { list -> list.map { it.toFollowedArtistRecord() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    } else {
        cloudRepo.observeFollowedArtists(currentUserId)
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val listeningHistory: StateFlow<List<ListeningHistoryRecord>> = if (!isCloudAuthenticated) {
        MutableStateFlow(emptyList())
    } else {
        cloudRepo.observeListeningHistory(currentUserId)
            .safeFallback(emptyList())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    val userPreferences: StateFlow<UserPreferencesRecord?> = if (!isCloudAuthenticated) {
        _guestSearchHistory
            .map { hist ->
                UserPreferencesRecord(
                    id = "guest_prefs",
                    userId = currentUserId,
                    favoriteLanguages = listOf("hindi", "english"),
                    searchHistory = hist,
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    } else {
        cloudRepo.observeUserPreferences(currentUserId)
            .safeFallback(null)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    }

    val selectedPlaylistSongs: StateFlow<List<PlaylistSongItem>> = if (!isCloudAuthenticated) {
        combine(_detailView, _guestPlaylistsRaw) { detail, playlists ->
            if (detail is PlatformDetailView.Playlist) {
                val entry = playlists.firstOrNull { it.id == detail.playlist.id }
                entry?.songs?.map { it.toPlaylistSongItem(entry.id, entry.visibility) }.orEmpty()
            } else {
                emptyList()
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    } else {
        _detailView
            .flatMapLatest { detail ->
                if (detail is PlatformDetailView.Playlist) {
                    cloudRepo.observePlaylistSongs(detail.playlist, currentUserId).safeFallback(emptyList())
                } else {
                    flowOf(emptyList())
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    private val catalogInputs = combine(
        _catalogSeedSongs,
        platformSongs,
        publishedArtists,
        publishedAlbums,
        publicPlaylists,
    ) { seeds, pSongs, artists, albums, playlists ->
        CatalogBundle(seeds, pSongs, artists, albums, playlists)
    }

    private val userAffinityInputs = combine(
        _localLikedSongs,
        cloudLikedSongs,
        listeningHistory,
        followedArtists,
        userPreferences,
        _recentLocalSongs,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        UserAffinityBundle(
            localLiked = values[0] as List<Song>,
            cloudLiked = values[1] as List<LikedSongRecord>,
            history = values[2] as List<ListeningHistoryRecord>,
            followed = values[3] as List<FollowedArtistRecord>,
            prefs = values[4] as UserPreferencesRecord?,
            recentLocal = values[5] as List<Song>,
        )
    }

    val recommendations: StateFlow<RecommendationSnapshot> = combine(
        catalogInputs,
        userAffinityInputs,
    ) { cat, aff ->
        val mergedLiked = (aff.cloudLiked.map { it.toSong() } + aff.localLiked).distinctBy { it.id }
        recommender.buildRecommendations(
            candidateSongs = cat.seedSongs,
            platformSongs = cat.platformSongs,
            artists = cat.artists,
            albums = cat.albums,
            publicPlaylists = cat.publicPlaylists,
            likedSongs = mergedLiked,
            history = aff.history,
            followedArtists = aff.followed,
            preferences = aff.prefs,
            recentLocalSongs = aff.recentLocal,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), RecommendationSnapshot())

    val adminUsers: StateFlow<List<UserProfile>> = isAdmin
        .flatMapLatest { allowed ->
            if (allowed && isCloudAuthenticated) adminRepo.observeAllUsersForAdmin().safeFallback(emptyList()) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val adminAllSongs: StateFlow<List<PlatformSong>> = isAdmin
        .flatMapLatest { allowed ->
            if (allowed && isCloudAuthenticated) adminRepo.observeAllSongsForAdmin().safeFallback(emptyList()) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val adminAllArtists: StateFlow<List<ArtistProfile>> = isAdmin
        .flatMapLatest { allowed ->
            if (allowed && isCloudAuthenticated) adminRepo.observeAllArtistsForAdmin().safeFallback(emptyList()) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val adminAllAlbums: StateFlow<List<AlbumModel>> = isAdmin
        .flatMapLatest { allowed ->
            if (allowed && isCloudAuthenticated) adminRepo.observeAllAlbumsForAdmin().safeFallback(emptyList()) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val adminAllHistory: StateFlow<List<ListeningHistoryRecord>> = isAdmin
        .flatMapLatest { allowed ->
            if (allowed && isCloudAuthenticated) adminRepo.observeAllHistoryForAdmin().safeFallback(emptyList()) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val adminStats: StateFlow<AdminStatsSummary> = combine(
        adminUsers,
        adminAllSongs,
        adminAllArtists,
        adminAllAlbums,
        publicPlaylists,
        adminAllHistory,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val users = values[0] as List<UserProfile>
        @Suppress("UNCHECKED_CAST")
        val songs = values[1] as List<PlatformSong>
        @Suppress("UNCHECKED_CAST")
        val artists = values[2] as List<ArtistProfile>
        @Suppress("UNCHECKED_CAST")
        val albums = values[3] as List<AlbumModel>
        @Suppress("UNCHECKED_CAST")
        val playlists = values[4] as List<UserPlaylist>
        @Suppress("UNCHECKED_CAST")
        val history = values[5] as List<ListeningHistoryRecord>

        AdminStatsSummary(
            totalUsers = users.size,
            totalSongs = songs.size,
            totalArtists = artists.size,
            totalAlbums = albums.size,
            totalPlaylists = playlists.size,
            totalPlays = history.sumOf { it.playCount.coerceAtLeast(0L) },
            topTracks = history
                .groupBy { it.songId }
                .values
                .mapNotNull { group ->
                    val first = group.firstOrNull() ?: return@mapNotNull null
                    first.copy(playCount = group.sumOf { it.playCount.coerceAtLeast(1L) })
                }
                .sortedByDescending { it.playCount }
                .take(8),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AdminStatsSummary())

    init {
        if (isCloudAuthenticated && currentFirebaseUser != null) {
            viewModelScope.launch {
                cloudRepo.ensureUserProfileAndPrefs(currentFirebaseUser)
            }
        }
    }

    fun updateCatalogContext(
        catalogSongs: List<Song>,
        recentSongs: List<Song>,
        likedSongs: List<Song>,
    ) {
        _catalogSeedSongs.value = catalogSongs
        _recentLocalSongs.value = recentSongs
        _localLikedSongs.value = likedSongs
    }

    fun selectLibrarySubTab(tab: LibrarySubTab) {
        _librarySubTab.value = tab
    }

    fun selectSearchFilter(filter: SearchFilterCategory) {
        _searchFilter.value = filter
    }

    fun loadMoreCatalogItems() {
        _catalogPageSize.value = (_catalogPageSize.value + 12).coerceAtMost(120)
    }

    fun openArtistDetail(artist: ArtistProfile) {
        _detailView.value = PlatformDetailView.Artist(artist)
    }

    fun openAlbumDetail(album: AlbumModel) {
        _detailView.value = PlatformDetailView.Album(album)
    }

    fun openPlaylistDetail(playlist: UserPlaylist) {
        _detailView.value = PlatformDetailView.Playlist(playlist)
    }

    fun closeDetailView() {
        _detailView.value = null
    }

    fun syncLikedSong(song: Song, isNowLiked: Boolean) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            cloudRepo.syncLikedSong(song, isNowLiked)
        }
    }

    fun recordPlayEvent(song: Song) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            cloudRepo.recordListeningEvent(song)
        }
    }

    fun recordSearchQuery(query: String) {
        val clean = query.trim().take(80)
        if (clean.length < 2) return
        if (!isCloudAuthenticated) {
            val updated = (listOf(clean) + _guestSearchHistory.value.filterNot { it.equals(clean, ignoreCase = true) }).take(20)
            _guestSearchHistory.value = updated
            localPrefs?.saveGuestSearchHistory(updated)
            return
        }
        viewModelScope.launch {
            val prefs = userPreferences.value
            val current = prefs?.searchHistory.orEmpty()
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(20)
            cloudRepo.saveSearchQueryHistory(
                updatedHistory = updated,
                favoriteGenres = prefs?.favoriteGenres.orEmpty(),
                favoriteLanguages = prefs?.favoriteLanguages ?: listOf("hindi", "english"),
                qualityKbps = (prefs?.audioQualityKbps ?: 320L).toInt(),
            )
        }
    }

    fun removeSearchHistoryItem(item: String) {
        if (!isCloudAuthenticated) {
            val updated = _guestSearchHistory.value.filterNot { it == item }
            _guestSearchHistory.value = updated
            localPrefs?.saveGuestSearchHistory(updated)
            return
        }
        viewModelScope.launch {
            val prefs = userPreferences.value
            val updated = prefs?.searchHistory.orEmpty().filterNot { it == item }
            cloudRepo.saveSearchQueryHistory(
                updatedHistory = updated,
                favoriteGenres = prefs?.favoriteGenres.orEmpty(),
                favoriteLanguages = prefs?.favoriteLanguages ?: listOf("hindi", "english"),
                qualityKbps = (prefs?.audioQualityKbps ?: 320L).toInt(),
            )
        }
    }

    fun createPlaylist(
        name: String,
        description: String,
        coverUrl: String,
        isPublic: Boolean,
        initialSong: Song? = null,
    ) {
        val cleanName = name.trim().take(100)
        if (cleanName.isBlank()) return
        if (!isCloudAuthenticated) {
            val newId = "guest_pl_${UUID.randomUUID().toString().take(8)}"
            val initialEntries = if (initialSong != null) {
                listOf(
                    GuestPlaylistSongEntry(
                        itemId = "${newId}_${initialSong.id}",
                        songId = initialSong.id,
                        title = initialSong.title,
                        artistName = initialSong.artist,
                        albumName = initialSong.album,
                        artworkUrl = initialSong.highResArtworkUrl.ifBlank { initialSong.artworkUrl },
                        durationMs = initialSong.durationMs,
                        source = initialSong.source.name,
                        audioUrl = initialSong.directStreamUrl.orEmpty(),
                        position = 0L,
                    ),
                )
            } else {
                emptyList()
            }
            val entry = GuestPlaylistEntry(
                id = newId,
                name = cleanName,
                description = description.trim().take(400),
                coverUrl = coverUrl.trim().take(800),
                visibility = "private",
                songCount = initialEntries.size.toLong(),
                songs = initialEntries,
            )
            val updated = listOf(entry) + _guestPlaylistsRaw.value
            _guestPlaylistsRaw.value = updated
            localPrefs?.saveGuestPlaylists(updated)
            showStatus("Created playlist \"$cleanName\"")
            return
        }
        viewModelScope.launch {
            val visibility = if (isPublic) "public" else "private"
            val res = cloudRepo.createPlaylist(name, description, coverUrl, visibility)
            res.onSuccess { newId ->
                if (initialSong != null) {
                    val stub = UserPlaylist(
                        id = newId,
                        ownerId = currentUserId,
                        name = cleanName,
                        visibility = visibility,
                        songCount = 0L,
                    )
                    cloudRepo.addSongToPlaylist(stub, initialSong, 0)
                }
                showStatus("Created playlist \"$cleanName\"")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Unable to create playlist")
            }
        }
    }

    fun updatePlaylist(
        playlist: UserPlaylist,
        name: String? = null,
        description: String? = null,
        coverUrl: String? = null,
        isPublic: Boolean? = null,
    ) {
        if (!isCloudAuthenticated) {
            val updatedList = _guestPlaylistsRaw.value.map { entry ->
                if (entry.id != playlist.id) {
                    entry
                } else {
                    entry.copy(
                        name = name?.trim()?.takeIf { it.isNotBlank() } ?: entry.name,
                        description = description?.trim() ?: entry.description,
                        coverUrl = coverUrl?.trim() ?: entry.coverUrl,
                    )
                }
            }
            _guestPlaylistsRaw.value = updatedList
            localPrefs?.saveGuestPlaylists(updatedList)
            updatedList.firstOrNull { it.id == playlist.id }?.let { modified ->
                if ((_detailView.value as? PlatformDetailView.Playlist)?.playlist?.id == playlist.id) {
                    _detailView.value = PlatformDetailView.Playlist(modified.toUserPlaylist())
                }
            }
            showStatus("Playlist updated")
            return
        }
        viewModelScope.launch {
            val vis = isPublic?.let { if (it) "public" else "private" }
            cloudRepo.updatePlaylist(
                playlistId = playlist.id,
                name = name,
                description = description,
                coverUrl = coverUrl,
                visibility = vis,
            ).onSuccess {
                val updated = playlist.copy(
                    name = name?.trim() ?: playlist.name,
                    description = description?.trim() ?: playlist.description,
                    coverUrl = coverUrl?.trim() ?: playlist.coverUrl,
                    visibility = vis ?: playlist.visibility,
                )
                if ((_detailView.value as? PlatformDetailView.Playlist)?.playlist?.id == playlist.id) {
                    _detailView.value = PlatformDetailView.Playlist(updated)
                }
                showStatus("Playlist updated")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Update failed")
            }
        }
    }

    fun markPlaylistPlayed(playlist: UserPlaylist) {
        if (!isCloudAuthenticated || playlist.ownerId != currentUserId) return
        viewModelScope.launch {
            cloudRepo.updatePlaylist(playlistId = playlist.id, markPlayed = true)
        }
    }

    fun deletePlaylist(playlistId: String) {
        if (!isCloudAuthenticated) {
            val updated = _guestPlaylistsRaw.value.filterNot { it.id == playlistId }
            _guestPlaylistsRaw.value = updated
            localPrefs?.saveGuestPlaylists(updated)
            if ((_detailView.value as? PlatformDetailView.Playlist)?.playlist?.id == playlistId) {
                _detailView.value = null
            }
            showStatus("Playlist deleted")
            return
        }
        viewModelScope.launch {
            cloudRepo.deletePlaylist(playlistId).onSuccess {
                if ((_detailView.value as? PlatformDetailView.Playlist)?.playlist?.id == playlistId) {
                    _detailView.value = null
                }
                showStatus("Playlist deleted")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Delete failed")
            }
        }
    }

    fun addSongToPlaylist(playlist: UserPlaylist, song: Song) {
        if (!isCloudAuthenticated) {
            val updated = _guestPlaylistsRaw.value.map { entry ->
                if (entry.id != playlist.id) {
                    entry
                } else {
                    val already = entry.songs.any { it.songId == song.id }
                    if (already) {
                        entry
                    } else {
                        val nextSongs = entry.songs + GuestPlaylistSongEntry(
                            itemId = "${entry.id}_${song.id}",
                            songId = song.id,
                            title = song.title,
                            artistName = song.artist,
                            albumName = song.album,
                            artworkUrl = song.highResArtworkUrl.ifBlank { song.artworkUrl },
                            durationMs = song.durationMs,
                            source = song.source.name,
                            audioUrl = song.directStreamUrl.orEmpty(),
                            position = entry.songs.size.toLong(),
                        )
                        entry.copy(songs = nextSongs, songCount = nextSongs.size.toLong())
                    }
                }
            }
            _guestPlaylistsRaw.value = updated
            localPrefs?.saveGuestPlaylists(updated)
            showStatus("Added \"${song.title}\" to ${playlist.name}")
            return
        }
        viewModelScope.launch {
            val nextPos = playlist.songCount.toInt().coerceAtLeast(0)
            cloudRepo.addSongToPlaylist(playlist, song, nextPos).onSuccess {
                showStatus("Added \"${song.title}\" to ${playlist.name}")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Could not add song")
            }
        }
    }

    fun removeSongFromPlaylist(playlist: UserPlaylist, itemId: String) {
        if (!isCloudAuthenticated) {
            val updated = _guestPlaylistsRaw.value.map { entry ->
                if (entry.id != playlist.id) {
                    entry
                } else {
                    val nextSongs = entry.songs.filterNot { it.itemId == itemId }
                    entry.copy(songs = nextSongs, songCount = nextSongs.size.toLong())
                }
            }
            _guestPlaylistsRaw.value = updated
            localPrefs?.saveGuestPlaylists(updated)
            showStatus("Removed from ${playlist.name}")
            return
        }
        viewModelScope.launch {
            cloudRepo.removeSongFromPlaylist(playlist, itemId).onSuccess {
                showStatus("Removed from ${playlist.name}")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Could not remove song")
            }
        }
    }

    fun toggleSaveAlbum(album: AlbumModel) {
        val currentlySaved = savedAlbums.value.any { it.albumId == album.id }
        if (!isCloudAuthenticated) {
            val updated = if (currentlySaved) {
                _guestSavedAlbumsRaw.value.filterNot { it.albumId == album.id }
            } else {
                listOf(
                    GuestSavedAlbumEntry(
                        albumId = album.id,
                        albumName = album.title,
                        artistName = album.artistName,
                        artworkUrl = album.artworkUrl,
                        releaseDate = album.releaseDate,
                    ),
                ) + _guestSavedAlbumsRaw.value
            }
            _guestSavedAlbumsRaw.value = updated
            localPrefs?.saveGuestSavedAlbums(updated)
            showStatus(if (!currentlySaved) "Saved \"${album.title}\"" else "Removed from Saved Albums")
            return
        }
        viewModelScope.launch {
            cloudRepo.setAlbumSaved(album, !currentlySaved).onSuccess {
                showStatus(if (!currentlySaved) "Saved \"${album.title}\"" else "Removed from Saved Albums")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Action failed")
            }
        }
    }

    fun toggleFollowArtist(artist: ArtistProfile) {
        val currentlyFollowed = followedArtists.value.any { it.artistId == artist.id }
        if (!isCloudAuthenticated) {
            val updated = if (currentlyFollowed) {
                _guestFollowedArtistsRaw.value.filterNot { it.artistId == artist.id }
            } else {
                listOf(
                    GuestFollowedArtistEntry(
                        artistId = artist.id,
                        artistName = artist.name,
                        imageUrl = artist.imageUrl,
                    ),
                ) + _guestFollowedArtistsRaw.value
            }
            _guestFollowedArtistsRaw.value = updated
            localPrefs?.saveGuestFollowedArtists(updated)
            showStatus(if (!currentlyFollowed) "Following ${artist.name}" else "Unfollowed ${artist.name}")
            return
        }
        viewModelScope.launch {
            cloudRepo.setArtistFollowed(artist, !currentlyFollowed).onSuccess {
                showStatus(if (!currentlyFollowed) "Following ${artist.name}" else "Unfollowed ${artist.name}")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Action failed")
            }
        }
    }

    fun computeSearchSuggestions(query: String): List<String> {
        val q = query.trim().lowercase()
        val history = userPreferences.value?.searchHistory.orEmpty()
        if (q.isBlank()) return history.take(8)
        val snap = recommendations.value
        val candidates = buildList {
            history.forEach { add(it) }
            snap.personalizedSongs.forEach {
                add(it.title)
                add(it.artist.substringBefore(",").trim())
            }
            snap.trendingSongs.forEach { add(it.title) }
            snap.featuredArtists.forEach { add(it.name) }
            snap.featuredAlbums.forEach { add(it.title) }
            snap.recommendedPlaylists.forEach { add(it.name) }
        }
        return candidates
            .map { it.trim() }
            .filter { it.length >= 2 && it.lowercase().contains(q) && !it.equals(query.trim(), ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(6)
    }

    // --- Admin Actions (enforced server-side via firestore.rules) ---

    fun adminUpsertSong(
        existingId: String?,
        title: String,
        artistName: String,
        albumName: String,
        description: String,
        genre: String,
        language: String,
        durationMs: Long,
        audioUrl: String,
        artworkUrl: String,
        releaseYear: String,
        featured: Boolean,
        trending: Boolean,
        published: Boolean,
        onComplete: (Boolean) -> Unit = {},
    ) {
        if (!isCloudAuthenticated) {
            onComplete(false)
            return
        }
        viewModelScope.launch {
            val matchedArtistId = adminAllArtists.value.firstOrNull {
                it.name.equals(artistName.trim(), ignoreCase = true)
            }?.id.orEmpty()
            val matchedAlbumId = adminAllAlbums.value.firstOrNull {
                it.title.equals(albumName.trim(), ignoreCase = true)
            }?.id.orEmpty()
            val res = adminRepo.upsertSong(
                existingId = existingId,
                title = title,
                artistName = artistName,
                artistId = matchedArtistId,
                albumName = albumName,
                albumId = matchedAlbumId,
                description = description,
                genre = genre,
                language = language,
                durationMs = durationMs,
                audioUrl = audioUrl,
                artworkUrl = artworkUrl,
                releaseYear = releaseYear,
                featured = featured,
                trending = trending,
                published = published,
            )
            res.onSuccess {
                showStatus(if (existingId.isNullOrBlank()) "Song published" else "Song updated")
                onComplete(true)
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Failed to save song")
                onComplete(false)
            }
        }
    }

    fun adminDeleteSong(songId: String) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            adminRepo.deleteSong(songId).onSuccess {
                showStatus("Song deleted")
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Failed to delete song")
            }
        }
    }

    fun adminUpsertArtist(
        existingId: String?,
        name: String,
        imageUrl: String,
        biography: String,
        genre: String,
        featured: Boolean,
        published: Boolean,
        onComplete: (Boolean) -> Unit = {},
    ) {
        if (!isCloudAuthenticated) {
            onComplete(false)
            return
        }
        viewModelScope.launch {
            adminRepo.upsertArtist(existingId, name, imageUrl, biography, genre, featured, published)
                .onSuccess {
                    showStatus(if (existingId.isNullOrBlank()) "Artist added" else "Artist updated")
                    onComplete(true)
                }
                .onFailure { err ->
                    showStatus(err.localizedMessage ?: "Failed to save artist")
                    onComplete(false)
                }
        }
    }

    fun adminDeleteArtist(artistId: String) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            adminRepo.deleteArtist(artistId).onSuccess { showStatus("Artist deleted") }
                .onFailure { showStatus(it.localizedMessage ?: "Delete failed") }
        }
    }

    fun adminUpsertAlbum(
        existingId: String?,
        title: String,
        artistName: String,
        artworkUrl: String,
        releaseDate: String,
        genre: String,
        featured: Boolean,
        newRelease: Boolean,
        published: Boolean,
        onComplete: (Boolean) -> Unit = {},
    ) {
        if (!isCloudAuthenticated) {
            onComplete(false)
            return
        }
        viewModelScope.launch {
            val matchedArtistId = adminAllArtists.value.firstOrNull {
                it.name.equals(artistName.trim(), ignoreCase = true)
            }?.id.orEmpty()
            adminRepo.upsertAlbum(
                existingId = existingId,
                title = title,
                artistName = artistName,
                artistId = matchedArtistId,
                artworkUrl = artworkUrl,
                releaseDate = releaseDate,
                genre = genre,
                featured = featured,
                newRelease = newRelease,
                published = published,
            ).onSuccess {
                showStatus(if (existingId.isNullOrBlank()) "Album added" else "Album updated")
                onComplete(true)
            }.onFailure { err ->
                showStatus(err.localizedMessage ?: "Failed to save album")
                onComplete(false)
            }
        }
    }

    fun adminDeleteAlbum(albumId: String) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            adminRepo.deleteAlbum(albumId).onSuccess { showStatus("Album deleted") }
                .onFailure { showStatus(it.localizedMessage ?: "Delete failed") }
        }
    }

    fun adminTogglePlaylistFeatured(playlist: UserPlaylist) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            adminRepo.togglePlaylistFeatured(playlist, !playlist.featured).onSuccess {
                showStatus(if (!playlist.featured) "Playlist featured on Home" else "Removed from Featured")
            }.onFailure {
                showStatus(it.localizedMessage ?: "Failed to update playlist")
            }
        }
    }

    fun adminSetUserAdmin(targetUser: UserProfile, makeAdmin: Boolean) {
        if (!isCloudAuthenticated) return
        viewModelScope.launch {
            adminRepo.setUserAdminRole(targetUser, makeAdmin).onSuccess {
                showStatus(if (makeAdmin) "${targetUser.displayName} is now Admin" else "Admin removed")
            }.onFailure {
                showStatus(it.localizedMessage ?: "Failed to update role")
            }
        }
    }

    fun notifyStatus(message: String) {
        showStatus(message)
    }

    fun dismissStatus() {
        _statusMessage.value = null
    }

    private fun showStatus(msg: String) {
        _statusMessage.value = msg
        viewModelScope.launch {
            delay(3_000L)
            if (_statusMessage.value == msg) _statusMessage.value = null
        }
    }

    private fun <T> Flow<T>.safeFallback(defaultValue: T): Flow<T> = this.catch { err ->
        rethrowPureCancellation(err)
        emit(defaultValue)
    }

    private fun rethrowPureCancellation(error: Throwable) {
        val isFsError = generateSequence(error) { it.cause }
            .any { it is com.google.firebase.firestore.FirebaseFirestoreException }
        if (!isFsError && error is CancellationException) throw error
    }

    private data class CatalogBundle(
        val seedSongs: List<Song>,
        val platformSongs: List<PlatformSong>,
        val artists: List<ArtistProfile>,
        val albums: List<AlbumModel>,
        val publicPlaylists: List<UserPlaylist>,
    )

    private data class UserAffinityBundle(
        val localLiked: List<Song>,
        val cloudLiked: List<LikedSongRecord>,
        val history: List<ListeningHistoryRecord>,
        val followed: List<FollowedArtistRecord>,
        val prefs: UserPreferencesRecord?,
        val recentLocal: List<Song>,
    )
}
