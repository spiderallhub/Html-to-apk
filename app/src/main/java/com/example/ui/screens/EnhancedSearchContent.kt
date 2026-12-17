package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.SearchFilterCategory
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.ui.SearchUiState
import com.example.ui.components.AlbumSquareCard
import com.example.ui.components.AnimatedEqualizerBars
import com.example.ui.components.ArtistCircleCard
import com.example.ui.components.PlaylistSquareCard
import com.example.ui.components.TvIconButton
import com.example.ui.components.formatTime
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SearchHistoryTray(
    history: List<String>,
    horizontalPadding: Dp,
    onSelectHistory: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
) {
    if (history.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Recent Searches",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = horizontalPadding),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(history, key = { "sh_$it" }) { item ->
                val pillShape = RoundedCornerShape(999.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(pillShape)
                        .background(ObsidianSurface)
                        .clickable { onSelectHistory(item) }
                        .padding(start = 14.dp, end = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = AccentRed,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = item,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                    TvIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Remove search history",
                        onClick = { onDeleteHistory(item) },
                        size = 48.dp,
                        iconSize = 15.dp,
                        iconTint = TextMuted,
                        useTranslucentSurface = false,
                        testTag = "delete_search_history_$item",
                    )
                }
            }
        }
    }
}

@Composable
fun EnhancedSearchResultsView(
    searchState: SearchUiState,
    selectedFilter: SearchFilterCategory,
    suggestions: List<String>,
    matchingArtists: List<ArtistProfile>,
    matchingAlbums: List<AlbumModel>,
    matchingPlaylists: List<UserPlaylist>,
    platformMatchingSongs: List<Song>,
    activeSongId: String?,
    isPlaying: Boolean,
    downloadedSongIds: Set<String>,
    downloadingSongIds: Set<String>,
    imageLoader: ImageLoader,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSelectFilter: (SearchFilterCategory) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onDownloadSong: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onArtistClick: (ArtistProfile) -> Unit,
    onAlbumClick: (AlbumModel) -> Unit,
    onPlaylistClick: (UserPlaylist) -> Unit,
    onRetrySearch: () -> Unit,
) {
    val combinedSongs = remember(platformMatchingSongs, searchState.results) {
        (platformMatchingSongs + searchState.results).distinctBy { it.id }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Apple Music Scope Filter Chips Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(SearchFilterCategory.entries, key = { it.name }) { cat ->
                val active = cat == selectedFilter
                val pillShape = RoundedCornerShape(999.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(pillShape)
                        .background(if (active) AccentRed else ObsidianSurface)
                        .testTag("search_filter_${cat.name}")
                        .clickable { onSelectFilter(cat) }
                        .padding(horizontal = 18.dp),
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (active) TextPrimary else TextSecondary,
                    )
                }
            }
        }

        // Live typing suggestions
        if (suggestions.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(suggestions, key = { "sug_$it" }) { sug ->
                    val pillShape = RoundedCornerShape(999.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(pillShape)
                            .background(ObsidianElevated)
                            .clickable { onSuggestionClick(sug) }
                            .padding(horizontal = 14.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = AccentRed, modifier = Modifier.size(16.dp))
                        Text(sug, style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1)
                    }
                }
            }
        }

        val showEmptySearchError = selectedFilter == SearchFilterCategory.ALL &&
            searchState.isSearching &&
            combinedSongs.isEmpty() &&
            matchingArtists.isEmpty() &&
            matchingAlbums.isEmpty() &&
            matchingPlaylists.isEmpty()

        if (showEmptySearchError) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator(color = AccentRed, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(
                top = 6.dp,
                bottom = bottomPadding,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            if ((selectedFilter == SearchFilterCategory.ALL || selectedFilter == SearchFilterCategory.ARTISTS) &&
                matchingArtists.isNotEmpty()
            ) {
                item(key = "search_artists_sec") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 18.dp),
                    ) {
                        Text(
                            text = "Artists (${matchingArtists.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(matchingArtists, key = { "sart_${it.id}" }) { artist ->
                                ArtistCircleCard(
                                    artist = artist,
                                    imageLoader = imageLoader,
                                    onClick = { onArtistClick(artist) },
                                )
                            }
                        }
                    }
                }
            }

            if ((selectedFilter == SearchFilterCategory.ALL || selectedFilter == SearchFilterCategory.ALBUMS) &&
                matchingAlbums.isNotEmpty()
            ) {
                item(key = "search_albums_sec") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 18.dp),
                    ) {
                        Text(
                            text = "Albums (${matchingAlbums.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(matchingAlbums, key = { "salb_${it.id}" }) { album ->
                                AlbumSquareCard(
                                    album = album,
                                    imageLoader = imageLoader,
                                    onClick = { onAlbumClick(album) },
                                )
                            }
                        }
                    }
                }
            }

            if ((selectedFilter == SearchFilterCategory.ALL || selectedFilter == SearchFilterCategory.PLAYLISTS) &&
                matchingPlaylists.isNotEmpty()
            ) {
                item(key = "search_playlists_sec") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 18.dp),
                    ) {
                        Text(
                            text = "Playlists (${matchingPlaylists.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(matchingPlaylists, key = { "spl_${it.id}" }) { playlist ->
                                PlaylistSquareCard(
                                    playlist = playlist,
                                    imageLoader = imageLoader,
                                    onClick = { onPlaylistClick(playlist) },
                                )
                            }
                        }
                    }
                }
            }

            if (selectedFilter == SearchFilterCategory.ALL || selectedFilter == SearchFilterCategory.SONGS) {
                if (combinedSongs.isEmpty() && searchState.hasSearched && !searchState.isSearching) {
                    item(key = "search_no_songs") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding, vertical = 32.dp),
                        ) {
                            Text(
                                text = searchState.errorMessage ?: "No matching songs found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                            if (!searchState.errorMessage.isNullOrBlank()) {
                                TvIconButton(
                                    icon = Icons.Rounded.Search,
                                    contentDescription = "Retry search",
                                    onClick = onRetrySearch,
                                    isPrimary = true,
                                )
                            }
                        }
                    }
                } else {
                    items(combinedSongs, key = { "esearch_${it.id}" }) { song ->
                        EnhancedSearchSongRow(
                            song = song,
                            isActive = song.id == activeSongId,
                            isPlaying = isPlaying,
                            isDownloaded = song.id in downloadedSongIds,
                            isDownloading = song.id in downloadingSongIds,
                            imageLoader = imageLoader,
                            horizontalPadding = horizontalPadding,
                            onClick = { onSongClick(song, combinedSongs) },
                            onDownloadClick = { onDownloadSong(song) },
                            onOptionsClick = { onSongOptions(song) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EnhancedSearchSongRow(
    song: Song,
    isActive: Boolean,
    isPlaying: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    imageLoader: ImageLoader,
    horizontalPadding: Dp,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onOptionsClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("song_card_${song.id}")
                .clickable(onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isActive) AnimatedEqualizerBars(isPlaying = isPlaying)
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (isActive) AccentRed else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (song.durationMs > 0L) "Song • ${song.artist} • ${formatTime(song.durationMs)}" else "Song • ${song.artist}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isDownloading) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    CircularProgressIndicator(color = AccentRed, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            } else {
                TvIconButton(
                    painter = painterResource(if (isDownloaded) R.drawable.ic_download_done else R.drawable.ic_download),
                    contentDescription = stringResource(if (isDownloaded) R.drawable.ic_download_done else R.drawable.ic_download).let {
                        stringResource(if (isDownloaded) R.string.downloaded_cd else R.string.download_song_cd)
                    },
                    onClick = onDownloadClick,
                    size = 48.dp,
                    iconSize = 20.dp,
                    iconTint = if (isDownloaded) AccentRed else TextSecondary,
                    useTranslucentSurface = false,
                    testTag = "search_download_${song.id}",
                )
            }
            TvIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = "Song options",
                onClick = onOptionsClick,
                size = 48.dp,
                iconSize = 18.dp,
                iconTint = TextSecondary,
                useTranslucentSurface = false,
            )
        }
        HorizontalDivider(
            color = AppleHairlineDivider,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = horizontalPadding + 62.dp, end = horizontalPadding),
        )
    }
}
