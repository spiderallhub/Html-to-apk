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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.LibrarySubTab
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.SavedAlbumRecord
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.ui.components.AlbumSquareCard
import com.example.ui.components.ArtistCircleCard
import com.example.ui.components.CreateOrEditPlaylistDialog
import com.example.ui.components.PlaylistSquareCard
import com.example.ui.components.TvIconButton
import com.example.ui.components.TvSongCard
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LibraryHubScreen(
    selectedSubTab: LibrarySubTab,
    onSelectSubTab: (LibrarySubTab) -> Unit,
    likedSongs: List<Song>,
    ownedPlaylists: List<UserPlaylist>,
    publicPlaylists: List<UserPlaylist>,
    savedAlbums: List<SavedAlbumRecord>,
    followedArtists: List<FollowedArtistRecord>,
    listeningHistory: List<ListeningHistoryRecord>,
    recentLocalSongs: List<Song>,
    allKnownArtists: List<ArtistProfile>,
    allKnownAlbums: List<AlbumModel>,
    imageLoader: ImageLoader,
    cardWidth: Dp,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
    onOpenPlaylist: (UserPlaylist) -> Unit,
    onCreatePlaylist: (name: String, description: String, coverUrl: String, isPublic: Boolean) -> Unit,
    onOpenAlbum: (AlbumModel) -> Unit,
    onOpenArtist: (ArtistProfile) -> Unit,
    onSongOptions: (Song) -> Unit,
) {
    var showCreatePlaylist by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(LibrarySubTab.entries, key = { it.name }) { tab ->
                val active = tab == selectedSubTab
                val pillShape = RoundedCornerShape(999.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(pillShape)
                        .background(if (active) AccentRed else ObsidianSurface)
                        .testTag("library_tab_${tab.name}")
                        .clickable { onSelectSubTab(tab) }
                        .padding(horizontal = 18.dp),
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (active) TextPrimary else TextSecondary,
                    )
                }
            }
        }

        when (selectedSubTab) {
            LibrarySubTab.LIKED -> {
                if (likedSongs.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Rounded.FavoriteBorder,
                        title = "No Favorite Songs",
                        subtitle = "Tap the heart on any song to save it to your Library",
                    )
                } else {
                    val uniqueLiked = remember(likedSongs) { likedSongs.distinctBy { it.id } }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${uniqueLiked.size} Songs",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                            Button(
                                onClick = { onSongClick(uniqueLiked.first(), uniqueLiked) },
                                colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play", style = MaterialTheme.typography.labelLarge)
                            }
                        }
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
                                Box {
                                    TvSongCard(
                                        song = song,
                                        imageLoader = imageLoader,
                                        cardWidth = cardWidth,
                                        onClick = { onSongClick(song, uniqueLiked) },
                                    )
                                    TvIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = "Song options",
                                        onClick = { onSongOptions(song) },
                                        size = 48.dp,
                                        iconSize = 18.dp,
                                        useTranslucentSurface = false,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibrarySubTab.PLAYLISTS -> {
                val recentlyPlayedPlaylists = remember(ownedPlaylists) {
                    ownedPlaylists.filter { it.lastPlayedAt != null }
                        .sortedByDescending { it.lastPlayedAt?.seconds ?: 0L }
                }
                LazyColumn(
                    contentPadding = PaddingValues(
                        top = 6.dp,
                        bottom = bottomPadding,
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "create_playlist_cta") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Playlists (${ownedPlaylists.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                            Button(
                                onClick = { showCreatePlaylist = true },
                                colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("create_playlist_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Playlist")
                            }
                        }
                    }

                    if (recentlyPlayedPlaylists.isNotEmpty()) {
                        item(key = "recent_playlists_row") {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = "Recently Played",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = horizontalPadding),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(recentlyPlayedPlaylists, key = { "recpl_${it.id}" }) { pl ->
                                        PlaylistSquareCard(
                                            playlist = pl,
                                            imageLoader = imageLoader,
                                            cardWidth = cardWidth,
                                            onClick = { onOpenPlaylist(pl) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (ownedPlaylists.isEmpty()) {
                        item(key = "empty_owned_playlists") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding, vertical = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianSurface)
                                    .clickable { showCreatePlaylist = true }
                                    .padding(horizontal = 16.dp, vertical = 16.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ObsidianElevated),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = AccentRed)
                                }
                                Text(
                                    text = "Create your first playlist",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AccentRed,
                                )
                            }
                        }
                    } else {
                        items(ownedPlaylists, key = { "owned_pl_${it.id}" }) { pl ->
                            PlaylistListRow(
                                playlist = pl,
                                imageLoader = imageLoader,
                                horizontalPadding = horizontalPadding,
                                onClick = { onOpenPlaylist(pl) },
                            )
                        }
                    }

                    val otherPublic = publicPlaylists.filter { pub -> ownedPlaylists.none { it.id == pub.id } }
                    if (otherPublic.isNotEmpty()) {
                        item(key = "community_playlists_header") {
                            Text(
                                text = "Featured Playlists",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 12.dp),
                            )
                        }
                        items(otherPublic, key = { "pub_pl_${it.id}" }) { pl ->
                            PlaylistListRow(
                                playlist = pl,
                                imageLoader = imageLoader,
                                horizontalPadding = horizontalPadding,
                                onClick = { onOpenPlaylist(pl) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.ALBUMS -> {
                if (savedAlbums.isEmpty()) {
                    EmptyLibraryState(
                        title = "No Saved Albums",
                        subtitle = "Open any album from Home or Search and tap Add to Library",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = cardWidth),
                        contentPadding = PaddingValues(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = 8.dp,
                            bottom = bottomPadding,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(savedAlbums, key = { "salb_${it.id}" }) { saved ->
                            val album = allKnownAlbums.firstOrNull { it.id == saved.albumId }
                                ?: AlbumModel(
                                    id = saved.albumId,
                                    title = saved.albumName,
                                    artistName = saved.artistName,
                                    artworkUrl = saved.artworkUrl,
                                    releaseDate = saved.releaseDate,
                                )
                            AlbumSquareCard(
                                album = album,
                                imageLoader = imageLoader,
                                cardWidth = cardWidth,
                                onClick = { onOpenAlbum(album) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.ARTISTS -> {
                if (followedArtists.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Rounded.Person,
                        title = "No Followed Artists",
                        subtitle = "Follow artists from Home or Search to see them here",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 120.dp),
                        contentPadding = PaddingValues(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = 8.dp,
                            bottom = bottomPadding,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(followedArtists, key = { "fart_${it.id}" }) { followed ->
                            val artist = allKnownArtists.firstOrNull {
                                it.id == followed.artistId || it.name.equals(followed.artistName, ignoreCase = true)
                            } ?: ArtistProfile(
                                id = followed.artistId,
                                name = followed.artistName,
                                imageUrl = followed.imageUrl,
                            )
                            ArtistCircleCard(
                                artist = artist,
                                imageLoader = imageLoader,
                                onClick = { onOpenArtist(artist) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.HISTORY -> {
                val mergedRecent = remember(listeningHistory, recentLocalSongs) {
                    (listeningHistory.map { it.toSong() } + recentLocalSongs).distinctBy { it.id }
                }
                if (mergedRecent.isEmpty()) {
                    EmptyLibraryState(
                        title = "No Listening History",
                        subtitle = "Songs you play appear here automatically",
                    )
                } else {
                    val countById = remember(listeningHistory) {
                        listeningHistory.associate { it.songId to it.playCount }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(
                            top = 6.dp,
                            bottom = bottomPadding,
                        ),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(mergedRecent, key = { "hist_${it.id}" }) { song ->
                            val plays = countById[song.id]
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSongClick(song, mergedRecent) }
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (plays != null && plays > 0L) "${song.artist} • $plays plays" else song.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    TvIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = "Song options",
                                        onClick = { onSongOptions(song) },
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
                    }
                }
            }
        }
    }

    if (showCreatePlaylist) {
        CreateOrEditPlaylistDialog(
            onDismiss = { showCreatePlaylist = false },
            onConfirm = { name, desc, cover, isPub ->
                showCreatePlaylist = false
                onCreatePlaylist(name, desc, cover, isPub)
            },
        )
    }
}

@Composable
private fun PlaylistListRow(
    playlist: UserPlaylist,
    imageLoader: ImageLoader,
    horizontalPadding: Dp,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("playlist_row_${playlist.id}")
                .clickable(onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 9.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurface),
            ) {
                if (playlist.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = playlist.coverUrl,
                        imageLoader = imageLoader,
                        contentDescription = playlist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_queue_music),
                        contentDescription = null,
                        tint = AccentRed,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.songCount} tracks • ${playlist.visibility.replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.titleLarge,
                color = TextMuted,
            )
        }
        HorizontalDivider(
            color = AppleHairlineDivider,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = horizontalPadding + 66.dp, end = horizontalPadding),
        )
    }
}

@Composable
private fun EmptyLibraryState(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    title: String,
    subtitle: String,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = TextMuted, modifier = Modifier.size(46.dp))
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_music_note),
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(46.dp),
                )
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}
