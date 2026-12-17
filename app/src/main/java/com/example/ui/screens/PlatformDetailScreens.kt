package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.PlatformDetailView
import com.example.data.model.PlaylistSongItem
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.ui.components.AlbumSquareCard
import com.example.ui.components.CreateOrEditPlaylistDialog
import com.example.ui.components.TvIconButton
import com.example.ui.components.formatTime
import com.example.ui.components.kishanfyFieldColors
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleCardElevated
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PlatformDetailOverlay(
    detailView: PlatformDetailView,
    currentUserId: String,
    catalogSongs: List<Song>,
    allAlbums: List<AlbumModel>,
    allArtists: List<ArtistProfile>,
    selectedPlaylistSongs: List<PlaylistSongItem>,
    isAlbumSaved: Boolean,
    isArtistFollowed: Boolean,
    imageLoader: ImageLoader,
    onClose: () -> Unit,
    onPlaySongs: (Song, List<Song>) -> Unit,
    onToggleSaveAlbum: (AlbumModel) -> Unit,
    onToggleFollowArtist: (ArtistProfile) -> Unit,
    onOpenAlbum: (AlbumModel) -> Unit,
    onOpenArtist: (ArtistProfile) -> Unit,
    onUpdatePlaylist: (UserPlaylist, name: String?, description: String?, coverUrl: String?, isPublic: Boolean?) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddSongToPlaylist: (UserPlaylist, Song) -> Unit,
    onRemoveSongFromPlaylist: (UserPlaylist, String) -> Unit,
    onMarkPlaylistPlayed: (UserPlaylist) -> Unit,
    onSongOptions: (Song) -> Unit,
) {
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        when (detailView) {
            is PlatformDetailView.Artist -> {
                ArtistProfileScreen(
                    artist = detailView.artist,
                    catalogSongs = catalogSongs,
                    allAlbums = allAlbums,
                    isFollowed = isArtistFollowed,
                    imageLoader = imageLoader,
                    onBack = onClose,
                    onToggleFollow = { onToggleFollowArtist(detailView.artist) },
                    onPlaySong = onPlaySongs,
                    onOpenAlbum = onOpenAlbum,
                    onSongOptions = onSongOptions,
                )
            }

            is PlatformDetailView.Album -> {
                AlbumDetailScreen(
                    album = detailView.album,
                    catalogSongs = catalogSongs,
                    allArtists = allArtists,
                    isSaved = isAlbumSaved,
                    imageLoader = imageLoader,
                    onBack = onClose,
                    onToggleSave = { onToggleSaveAlbum(detailView.album) },
                    onPlaySong = onPlaySongs,
                    onOpenArtist = onOpenArtist,
                    onSongOptions = onSongOptions,
                )
            }

            is PlatformDetailView.Playlist -> {
                PlaylistDetailScreen(
                    playlist = detailView.playlist,
                    isOwner = detailView.playlist.ownerId == currentUserId,
                    items = selectedPlaylistSongs,
                    catalogSongs = catalogSongs,
                    imageLoader = imageLoader,
                    onBack = onClose,
                    onPlayPlaylist = { song, list ->
                        onMarkPlaylistPlayed(detailView.playlist)
                        onPlaySongs(song, list)
                    },
                    onEditPlaylist = { name, desc, cover, isPub ->
                        onUpdatePlaylist(detailView.playlist, name, desc, cover, isPub)
                    },
                    onDeletePlaylist = { onDeletePlaylist(detailView.playlist.id) },
                    onAddSong = { song -> onAddSongToPlaylist(detailView.playlist, song) },
                    onRemoveItem = { itemId -> onRemoveSongFromPlaylist(detailView.playlist, itemId) },
                    onSongOptions = onSongOptions,
                )
            }
        }
    }
}

@Composable
private fun ArtistProfileScreen(
    artist: ArtistProfile,
    catalogSongs: List<Song>,
    allAlbums: List<AlbumModel>,
    isFollowed: Boolean,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onToggleFollow: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenAlbum: (AlbumModel) -> Unit,
    onSongOptions: (Song) -> Unit,
) {
    val artistNameLower = artist.name.trim().lowercase()
    val artistSongs = remember(artist.id, catalogSongs) {
        catalogSongs.filter { song ->
            (artist.id.isNotBlank() && song.artistId == artist.id) ||
                song.artist.lowercase().contains(artistNameLower)
        }.distinctBy { it.id }
    }
    val artistAlbums = remember(artist.id, allAlbums) {
        allAlbums.filter { alb ->
            (artist.id.isNotBlank() && alb.artistId == artist.id) ||
                alb.artistName.lowercase().contains(artistNameLower)
        }.distinctBy { it.id }
    }
    val singles = remember(artistSongs, artistAlbums) {
        val albumNames = artistAlbums.map { it.title.lowercase() }.toSet()
        artistSongs.filter { it.album.isBlank() || it.album.lowercase() !in albumNames }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 110.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("artist_profile_screen"),
    ) {
        item(key = "artist_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            ) {
                if (artist.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = artist.imageUrl,
                        imageLoader = imageLoader,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianSurface),
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(72.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x66000000),
                                    Color(0x33000000),
                                    Color(0xDC000000),
                                    ObsidianVoid,
                                ),
                            ),
                        ),
                )
                TvIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    useTranslucentSurface = true,
                    testTag = "detail_back_button",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (artist.genre.isNotBlank()) {
                        Text(
                            text = artist.genre.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = AccentRed,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (artistSongs.isNotEmpty()) {
                            TvIconButton(
                                icon = Icons.Rounded.PlayArrow,
                                contentDescription = "Play Popular",
                                onClick = { onPlaySong(artistSongs.first(), artistSongs) },
                                isPrimary = true,
                                size = 48.dp,
                                iconSize = 26.dp,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onToggleFollow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFollowed) ObsidianElevated else AccentRed,
                            contentColor = if (isFollowed) AccentRed else TextPrimary,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("follow_artist_button"),
                    ) {
                        Icon(
                            imageVector = if (isFollowed) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isFollowed) "Following" else "Follow")
                    }
                    if (artistSongs.isNotEmpty()) {
                        Button(
                            onClick = { onPlaySong(artistSongs.first(), artistSongs) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianElevated,
                                contentColor = AccentRed,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Top Songs")
                        }
                    }
                }

                if (artist.biography.isNotBlank()) {
                    Text(
                        text = artist.biography,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppleCardElevated)
                            .padding(14.dp),
                    )
                }
            }
        }

        if (artistSongs.isNotEmpty()) {
            item(key = "artist_popular_hdr") {
                AppleSectionHeaderRow(
                    title = "Top Songs",
                    horizontalPadding = 20.dp,
                )
            }
            itemsIndexed(artistSongs.take(15), key = { idx, s -> "art_s_${idx}_${s.id}" }) { idx, song ->
                DetailTrackRow(
                    index = idx + 1,
                    song = song,
                    imageLoader = imageLoader,
                    onClick = { onPlaySong(song, artistSongs) },
                    onMore = { onSongOptions(song) },
                )
            }
        }

        if (artistAlbums.isNotEmpty()) {
            item(key = "artist_albums_sec") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 18.dp),
                ) {
                    AppleSectionHeaderRow(
                        title = "Albums",
                        horizontalPadding = 20.dp,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(artistAlbums, key = { "art_alb_${it.id}" }) { alb ->
                            AlbumSquareCard(
                                album = alb,
                                imageLoader = imageLoader,
                                onClick = { onOpenAlbum(alb) },
                            )
                        }
                    }
                }
            }
        }

        if (singles.isNotEmpty()) {
            item(key = "artist_singles_hdr") {
                Spacer(modifier = Modifier.height(16.dp))
                AppleSectionHeaderRow(
                    title = "Singles & More",
                    horizontalPadding = 20.dp,
                )
            }
            itemsIndexed(singles.take(10), key = { idx, s -> "art_sing_${idx}_${s.id}" }) { idx, song ->
                DetailTrackRow(
                    index = idx + 1,
                    song = song,
                    imageLoader = imageLoader,
                    onClick = { onPlaySong(song, singles) },
                    onMore = { onSongOptions(song) },
                )
            }
        }
    }
}

@Composable
private fun AlbumDetailScreen(
    album: AlbumModel,
    catalogSongs: List<Song>,
    allArtists: List<ArtistProfile>,
    isSaved: Boolean,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onToggleSave: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenArtist: (ArtistProfile) -> Unit,
    onSongOptions: (Song) -> Unit,
) {
    val tracks = remember(album.id, catalogSongs) {
        val albTitle = album.title.trim().lowercase()
        catalogSongs.filter { song ->
            (album.id.isNotBlank() && song.albumId == album.id) ||
                song.album.trim().lowercase() == albTitle
        }.distinctBy { it.id }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 110.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("album_detail_screen"),
    ) {
        item(key = "album_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    TvIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        useTranslucentSurface = false,
                        testTag = "detail_back_button",
                    )
                }

                val artShape = RoundedCornerShape(12.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(214.dp)
                        .shadow(24.dp, artShape)
                        .clip(artShape)
                        .background(ObsidianSurface),
                ) {
                    if (album.artworkUrl.isNotBlank()) {
                        AsyncImage(
                            model = album.artworkUrl,
                            imageLoader = imageLoader,
                            contentDescription = album.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_music_note),
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = buildString {
                        append(album.artistName)
                        if (album.releaseDate.isNotBlank()) append(" • ${album.releaseDate}")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = AccentRed,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val artist = allArtists.firstOrNull {
                                it.id == album.artistId || it.name.equals(album.artistName, ignoreCase = true)
                            } ?: ArtistProfile(
                                id = album.artistId.ifBlank { "auto_${album.artistName.lowercase().replace(" ", "_")}" },
                                name = album.artistName,
                                imageUrl = album.artworkUrl,
                            )
                            onOpenArtist(artist)
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = { if (tracks.isNotEmpty()) onPlaySong(tracks.first(), tracks) },
                        enabled = tracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianElevated,
                            contentColor = AccentRed,
                            disabledContainerColor = ObsidianSurface,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("play_album_button"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onToggleSave,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSaved) AccentRed else ObsidianElevated,
                            contentColor = if (isSaved) TextPrimary else AccentRed,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("save_album_button"),
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isSaved) "In Library" else "Add", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "album_empty") {
                Text(
                    text = "No tracks linked to this album yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        } else {
            itemsIndexed(tracks, key = { idx, s -> "alb_t_${idx}_${s.id}" }) { idx, song ->
                DetailTrackRow(
                    index = idx + 1,
                    song = song,
                    imageLoader = imageLoader,
                    onClick = { onPlaySong(song, tracks) },
                    onMore = { onSongOptions(song) },
                )
            }
        }
    }
}

@Composable
private fun PlaylistDetailScreen(
    playlist: UserPlaylist,
    isOwner: Boolean,
    items: List<PlaylistSongItem>,
    catalogSongs: List<Song>,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onPlayPlaylist: (Song, List<Song>) -> Unit,
    onEditPlaylist: (name: String, description: String, coverUrl: String, isPublic: Boolean) -> Unit,
    onDeletePlaylist: () -> Unit,
    onAddSong: (Song) -> Unit,
    onRemoveItem: (String) -> Unit,
    onSongOptions: (Song) -> Unit,
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showAddSongDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val playableSongs = remember(items) { items.map { it.toSong() } }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 110.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("playlist_detail_screen"),
    ) {
        item(key = "pl_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        useTranslucentSurface = false,
                        testTag = "detail_back_button",
                    )
                    if (isOwner) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TvIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "Edit playlist",
                                onClick = { showEditDialog = true },
                                size = 48.dp,
                                iconSize = 18.dp,
                                iconTint = AccentRed,
                                useTranslucentSurface = false,
                                testTag = "edit_playlist_button",
                            )
                            TvIconButton(
                                icon = Icons.Rounded.Delete,
                                contentDescription = "Delete playlist",
                                onClick = { confirmDelete = true },
                                size = 48.dp,
                                iconSize = 18.dp,
                                iconTint = AccentRed,
                                useTranslucentSurface = false,
                                testTag = "delete_playlist_button",
                            )
                        }
                    }
                }

                val artShape = RoundedCornerShape(12.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(200.dp)
                        .shadow(22.dp, artShape)
                        .clip(artShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF360A13), ObsidianSurface),
                            ),
                        ),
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
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }

                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (playlist.visibility == "private") {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = "${playlist.ownerName.ifBlank { "Listener" }} • ${items.size} tracks • ${playlist.visibility.replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                if (playlist.description.isNotBlank()) {
                    Text(
                        text = playlist.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = { if (playableSongs.isNotEmpty()) onPlayPlaylist(playableSongs.first(), playableSongs) },
                        enabled = playableSongs.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianElevated,
                            contentColor = AccentRed,
                            disabledContainerColor = ObsidianSurface,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("play_playlist_button"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play", fontWeight = FontWeight.SemiBold)
                    }
                    if (isOwner) {
                        Button(
                            onClick = { showAddSongDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianElevated,
                                contentColor = AccentRed,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("playlist_add_songs_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = AccentRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Songs", color = AccentRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item(key = "pl_empty") {
                Text(
                    text = "This playlist is empty. Tap Add Songs or use + on any track.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        } else {
            itemsIndexed(items, key = { _, item -> item.id }) { idx, item ->
                val song = item.toSong()
                DetailTrackRow(
                    index = idx + 1,
                    song = song,
                    imageLoader = imageLoader,
                    onClick = { onPlayPlaylist(song, playableSongs) },
                    onMore = { onSongOptions(song) },
                    onRemove = if (isOwner) { { onRemoveItem(item.id) } } else null,
                    removeTag = "remove_playlist_song_${item.id}",
                )
            }
        }
    }

    if (showEditDialog) {
        CreateOrEditPlaylistDialog(
            existingPlaylist = playlist,
            onDismiss = { showEditDialog = false },
            onConfirm = { name, desc, cover, isPub ->
                showEditDialog = false
                onEditPlaylist(name, desc, cover, isPub)
            },
        )
    }

    if (showAddSongDialog) {
        QuickPickSongForPlaylistDialog(
            catalogSongs = catalogSongs,
            imageLoader = imageLoader,
            onDismiss = { showAddSongDialog = false },
            onPick = { song -> onAddSong(song) },
        )
    }

    if (confirmDelete) {
        Dialog(onDismissRequest = { confirmDelete = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ObsidianSurface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Delete \"${playlist.name}\"?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = "This removes the playlist from your library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { confirmDelete = false },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            confirmDelete = false
                            onDeletePlaylist()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Delete")
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailTrackRow(
    index: Int,
    song: Song,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onRemove: (() -> Unit)? = null,
    removeTag: String = "",
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = "$index",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = TextMuted,
                modifier = Modifier.width(22.dp),
            )
            AsyncImage(
                model = song.artworkUrl.ifBlank { song.highResArtworkUrl },
                imageLoader = imageLoader,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurface),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (song.durationMs > 0L) {
                Text(formatTime(song.durationMs), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            if (onRemove != null) {
                TvIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Remove",
                    onClick = onRemove,
                    size = 48.dp,
                    iconSize = 18.dp,
                    iconTint = AccentRed,
                    useTranslucentSurface = false,
                    testTag = removeTag,
                )
            }
            TvIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = "Options",
                onClick = onMore,
                size = 48.dp,
                iconSize = 18.dp,
                iconTint = TextSecondary,
                useTranslucentSurface = false,
            )
        }
        HorizontalDivider(
            color = AppleHairlineDivider,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = 78.dp, end = 20.dp),
        )
    }
}

@Composable
private fun QuickPickSongForPlaylistDialog(
    catalogSongs: List<Song>,
    imageLoader: ImageLoader,
    onDismiss: () -> Unit,
    onPick: (Song) -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val filtered = remember(filter, catalogSongs) {
        val q = filter.trim().lowercase()
        if (q.isBlank()) catalogSongs.take(25)
        else catalogSongs.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }.take(25)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 430.dp)
                .heightIn(max = 540.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(ObsidianSurface)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Add Songs", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                TvIconButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss, size = 48.dp, iconSize = 18.dp)
            }
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                label = { Text("Filter catalog tracks") },
                singleLine = true,
                colors = kishanfyFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppleCardElevated),
            ) {
                items(filtered, key = { "pick_${it.id}" }) { song ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(song) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkUrl.ifBlank { song.highResArtworkUrl },
                            imageLoader = imageLoader,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(7.dp)).background(ObsidianElevated),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.Add, contentDescription = "Add", tint = AccentRed, modifier = Modifier.size(20.dp))
                    }
                    HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                }
            }
        }
    }
}
