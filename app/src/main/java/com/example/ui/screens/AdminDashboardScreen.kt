package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AdminStatsSummary
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.PlatformSong
import com.example.data.model.UserPlaylist
import com.example.data.model.UserProfile
import com.example.data.repository.KishanfyCloudRepository
import com.example.ui.components.TvIconButton
import com.example.ui.components.formatTime
import com.example.ui.components.kishanfyFieldColors
import com.example.ui.components.liquidGlassBorderBrush
import com.example.ui.components.liquidGlassFillBrush
import com.example.ui.theme.AccentRed
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class AdminSectionTab(val label: String) {
    OVERVIEW("Overview"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
    USERS("Users"),
}

@Composable
fun AdminDashboardScreen(
    isAdmin: Boolean,
    currentUserId: String,
    adminEmail: String,
    stats: AdminStatsSummary,
    songs: List<PlatformSong>,
    artists: List<ArtistProfile>,
    albums: List<AlbumModel>,
    playlists: List<UserPlaylist>,
    users: List<UserProfile>,
    imageLoader: ImageLoader,
    onClose: () -> Unit,
    onUpsertSong: (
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
    ) -> Unit,
    onDeleteSong: (String) -> Unit,
    onUpsertArtist: (
        existingId: String?,
        name: String,
        imageUrl: String,
        biography: String,
        genre: String,
        featured: Boolean,
        published: Boolean,
    ) -> Unit,
    onDeleteArtist: (String) -> Unit,
    onUpsertAlbum: (
        existingId: String?,
        title: String,
        artistName: String,
        artworkUrl: String,
        releaseDate: String,
        genre: String,
        featured: Boolean,
        newRelease: Boolean,
        published: Boolean,
    ) -> Unit,
    onDeleteAlbum: (String) -> Unit,
    onTogglePlaylistFeatured: (UserPlaylist) -> Unit,
    onSetUserAdmin: (UserProfile, Boolean) -> Unit,
) {
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1F0409), ObsidianVoid, Color(0xFF050507)),
                ),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("admin_dashboard_screen"),
    ) {
        if (!isAdmin) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(ObsidianSurface.copy(alpha = 0.94f))
                    .border(1.dp, liquidGlassBorderBrush(true), RoundedCornerShape(26.dp))
                    .padding(24.dp)
                    .testTag("admin_access_denied_card"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Restricted",
                    tint = AccentRed,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = "Administrator Access Required",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = "Only authorized Kishanfy administrators can access catalog management.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("admin_denied_back_button"),
                ) {
                    Text("Return to App")
                }
            }
            return
        }

        var selectedTab by remember { mutableStateOf(AdminSectionTab.OVERVIEW) }
        var editingSong by remember { mutableStateOf<PlatformSong?>(null) }
        var showSongEditor by remember { mutableStateOf(false) }
        var editingArtist by remember { mutableStateOf<ArtistProfile?>(null) }
        var showArtistEditor by remember { mutableStateOf(false) }
        var editingAlbum by remember { mutableStateOf<AlbumModel?>(null) }
        var showAlbumEditor by remember { mutableStateOf(false) }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onClose,
                    size = 48.dp,
                    iconSize = 22.dp,
                    testTag = "admin_back_button",
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kishanfy Admin",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    Text(
                        text = adminEmail.ifBlank { "Verified Administrator" },
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Section Tabs
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(AdminSectionTab.entries, key = { it.name }) { tab ->
                    val active = tab == selectedTab
                    val pillShape = RoundedCornerShape(999.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(pillShape)
                            .background(liquidGlassFillBrush(isHighlighted = active, isActiveTint = active))
                            .border(
                                width = if (active) 1.5.dp else 1.dp,
                                brush = liquidGlassBorderBrush(isHighlighted = active),
                                shape = pillShape,
                            )
                            .testTag("admin_tab_${tab.name}")
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (active) TextPrimary else TextSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            when (selectedTab) {
                AdminSectionTab.OVERVIEW -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "stats_row_1") {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                AdminKpiCard("Users", stats.totalUsers.toString(), Modifier.weight(1f))
                                AdminKpiCard("Songs", stats.totalSongs.toString(), Modifier.weight(1f))
                                AdminKpiCard("Plays", stats.totalPlays.toString(), Modifier.weight(1f))
                            }
                        }
                        item(key = "stats_row_2") {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                AdminKpiCard("Artists", stats.totalArtists.toString(), Modifier.weight(1f))
                                AdminKpiCard("Albums", stats.totalAlbums.toString(), Modifier.weight(1f))
                                AdminKpiCard("Playlists", stats.totalPlaylists.toString(), Modifier.weight(1f))
                            }
                        }
                        item(key = "quick_actions_hdr") {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        editingSong = null
                                        showSongEditor = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("admin_quick_upload_song_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Upload Song")
                                }
                                OutlinedButton(
                                    onClick = {
                                        editingArtist = null
                                        showArtistEditor = true
                                    },
                                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                ) {
                                    Text("Add Artist", color = AccentRed)
                                }
                            }
                        }
                        item(key = "top_tracks_hdr") {
                            Text(
                                text = "Top Streamed Tracks",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                        }
                        if (stats.topTracks.isEmpty()) {
                            item(key = "no_top_tracks") {
                                Text(
                                    text = "Listening statistics will appear here as users stream tracks.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                            }
                        } else {
                            items(stats.topTracks, key = { "top_${it.songId}" }) { rec ->
                                val rowShape = RoundedCornerShape(16.dp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(ObsidianElevated.copy(alpha = 0.72f))
                                        .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                        .padding(12.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rec.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(rec.artistName, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = "${rec.playCount} plays",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = AccentRed,
                                    )
                                }
                            }
                        }
                    }
                }

                AdminSectionTab.SONGS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "add_song_cta") {
                            Button(
                                onClick = {
                                    editingSong = null
                                    showSongEditor = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("admin_add_song_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Upload / Add Licensed Song")
                            }
                        }
                        items(songs, key = { "asong_${it.id}" }) { song ->
                            val rowShape = RoundedCornerShape(18.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(ObsidianElevated.copy(alpha = 0.72f))
                                    .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                    .padding(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianSurface),
                                ) {
                                    if (song.artworkUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = song.artworkUrl,
                                            imageLoader = imageLoader,
                                            contentDescription = song.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(painterResource(R.drawable.ic_music_note), contentDescription = null, tint = AccentRed, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(song.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${song.artistName}${if (song.albumName.isNotBlank()) " • ${song.albumName}" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val flags = buildList {
                                        if (song.featured) add("Featured")
                                        if (song.trending) add("Trending")
                                        if (!song.published) add("Draft")
                                    }.joinToString(" • ")
                                    if (flags.isNotBlank()) {
                                        Text(flags, style = MaterialTheme.typography.labelSmall, color = AccentRed)
                                    }
                                }
                                TvIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = "Edit song",
                                    onClick = {
                                        editingSong = song
                                        showSongEditor = true
                                    },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                )
                                TvIconButton(
                                    icon = Icons.Rounded.Delete,
                                    contentDescription = "Delete song",
                                    onClick = { onDeleteSong(song.id) },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                    iconTint = AccentRed,
                                )
                            }
                        }
                    }
                }

                AdminSectionTab.ARTISTS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "add_artist_cta") {
                            Button(
                                onClick = {
                                    editingArtist = null
                                    showArtistEditor = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("admin_add_artist_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Artist Profile")
                            }
                        }
                        items(artists, key = { "aart_${it.id}" }) { artist ->
                            val rowShape = RoundedCornerShape(18.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(ObsidianElevated.copy(alpha = 0.72f))
                                    .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                    .padding(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(ObsidianSurface),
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
                                        Icon(Icons.Rounded.Person, contentDescription = null, tint = AccentRed, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(artist.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = artist.genre.ifBlank { "Artist" } + if (artist.featured) " • Featured" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                TvIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = "Edit artist",
                                    onClick = {
                                        editingArtist = artist
                                        showArtistEditor = true
                                    },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                )
                                TvIconButton(
                                    icon = Icons.Rounded.Delete,
                                    contentDescription = "Delete artist",
                                    onClick = { onDeleteArtist(artist.id) },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                    iconTint = AccentRed,
                                )
                            }
                        }
                    }
                }

                AdminSectionTab.ALBUMS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "add_album_cta") {
                            Button(
                                onClick = {
                                    editingAlbum = null
                                    showAlbumEditor = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("admin_add_album_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Album")
                            }
                        }
                        items(albums, key = { "aalb_${it.id}" }) { album ->
                            val rowShape = RoundedCornerShape(18.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(ObsidianElevated.copy(alpha = 0.72f))
                                    .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                    .padding(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(10.dp))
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
                                        Icon(painterResource(R.drawable.ic_music_note), contentDescription = null, tint = AccentRed, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(album.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${album.artistName}${if (album.releaseDate.isNotBlank()) " • ${album.releaseDate}" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                TvIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = "Edit album",
                                    onClick = {
                                        editingAlbum = album
                                        showAlbumEditor = true
                                    },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                )
                                TvIconButton(
                                    icon = Icons.Rounded.Delete,
                                    contentDescription = "Delete album",
                                    onClick = { onDeleteAlbum(album.id) },
                                    size = 48.dp,
                                    iconSize = 18.dp,
                                    iconTint = AccentRed,
                                )
                            }
                        }
                    }
                }

                AdminSectionTab.PLAYLISTS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(playlists, key = { "apl_${it.id}" }) { playlist ->
                            val rowShape = RoundedCornerShape(18.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(ObsidianElevated.copy(alpha = 0.72f))
                                    .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                    .padding(12.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_queue_music), contentDescription = null, tint = AccentRed, modifier = Modifier.size(24.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(playlist.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${playlist.ownerName.ifBlank { "Listener" }} • ${playlist.songCount} tracks", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                OutlinedButton(
                                    onClick = { onTogglePlaylistFeatured(playlist) },
                                    border = BorderStroke(1.dp, if (playlist.featured) AccentRed else Color(0x40FFFFFF)),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = if (playlist.featured) AccentRed else TextSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (playlist.featured) "Featured" else "Feature", color = if (playlist.featured) AccentRed else TextSecondary)
                                }
                            }
                        }
                    }
                }

                AdminSectionTab.USERS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(users, key = { "ausr_${it.id}" }) { user ->
                            val isUserAdmin = user.role == "admin" ||
                                user.email.equals(KishanfyCloudRepository.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
                            val isProtected = user.id == currentUserId ||
                                user.email.equals(KishanfyCloudRepository.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
                            val rowShape = RoundedCornerShape(18.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(ObsidianElevated.copy(alpha = 0.72f))
                                    .border(1.dp, liquidGlassBorderBrush(), rowShape)
                                    .padding(12.dp),
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = if (isUserAdmin) AccentRed else TextSecondary, modifier = Modifier.size(24.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName.ifBlank { "Listener" }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(user.email, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (isUserAdmin) "ADMIN • ${user.activeStatus}" else "USER • ${user.activeStatus}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUserAdmin) AccentRed else TextMuted,
                                    )
                                }
                                if (!isProtected) {
                                    OutlinedButton(
                                        onClick = { onSetUserAdmin(user, !isUserAdmin) },
                                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.65f)),
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Text(if (isUserAdmin) "Revoke" else "Make Admin", color = AccentRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSongEditor) {
            AdminSongEditorDialog(
                existing = editingSong,
                onDismiss = { showSongEditor = false },
                onSave = { title, artist, album, desc, genre, lang, durMs, audioUrl, artworkUrl, year, feat, trend, pub ->
                    showSongEditor = false
                    onUpsertSong(editingSong?.id, title, artist, album, desc, genre, lang, durMs, audioUrl, artworkUrl, year, feat, trend, pub)
                },
            )
        }

        if (showArtistEditor) {
            AdminArtistEditorDialog(
                existing = editingArtist,
                onDismiss = { showArtistEditor = false },
                onSave = { name, img, bio, genre, feat, pub ->
                    showArtistEditor = false
                    onUpsertArtist(editingArtist?.id, name, img, bio, genre, feat, pub)
                },
            )
        }

        if (showAlbumEditor) {
            AdminAlbumEditorDialog(
                existing = editingAlbum,
                onDismiss = { showAlbumEditor = false },
                onSave = { title, artist, art, date, genre, feat, newRel, pub ->
                    showAlbumEditor = false
                    onUpsertAlbum(editingAlbum?.id, title, artist, art, date, genre, feat, newRel, pub)
                },
            )
        }
    }
}

@Composable
private fun AdminKpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(liquidGlassFillBrush())
            .border(1.dp, liquidGlassBorderBrush(), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AccentRed)
        Text(label, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
    }
}

@Composable
private fun AdminSongEditorDialog(
    existing: PlatformSong?,
    onDismiss: () -> Unit,
    onSave: (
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
    ) -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var artistName by remember { mutableStateOf(existing?.artistName.orEmpty()) }
    var albumName by remember { mutableStateOf(existing?.albumName.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var genre by remember { mutableStateOf(existing?.genre.orEmpty()) }
    var language by remember { mutableStateOf(existing?.language ?: "hindi") }
    var releaseYear by remember { mutableStateOf(existing?.releaseYear ?: "2025") }
    var durationSecondsText by remember {
        mutableStateOf(((existing?.durationMs ?: 180_000L) / 1000L).toString())
    }
    var audioUrl by remember { mutableStateOf(existing?.audioUrl.orEmpty()) }
    var artworkUrl by remember { mutableStateOf(existing?.artworkUrl.orEmpty()) }
    var featured by remember { mutableStateOf(existing?.featured ?: false) }
    var trending by remember { mutableStateOf(existing?.trending ?: true) }
    var published by remember { mutableStateOf(existing?.published ?: true) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            audioUrl = uri.toString()
        }
    }
    val artPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            artworkUrl = uri.toString()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = 650.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(ObsidianSurface.copy(alpha = 0.96f))
                .border(1.dp, liquidGlassBorderBrush(), RoundedCornerShape(26.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Upload Song" else "Edit Song", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                TvIconButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss, size = 48.dp, iconSize = 18.dp)
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Song Title *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = artistName, onValueChange = { artistName = it }, label = { Text("Artist Name *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = albumName, onValueChange = { albumName = it }, label = { Text("Album") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(value = language, onValueChange = { language = it }, label = { Text("Language") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = releaseYear, onValueChange = { releaseYear = it }, label = { Text("Year") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(value = durationSecondsText, onValueChange = { durationSecondsText = it }, label = { Text("Duration (sec)") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = audioUrl, onValueChange = { audioUrl = it }, label = { Text("Licensed Audio URL or File *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp),
                ) { Text("Pick", color = AccentRed) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = artworkUrl, onValueChange = { artworkUrl = it }, label = { Text("Artwork URL or Photo") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { artPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp),
                ) { Text("Pick", color = AccentRed) }
            }
            OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 2, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())

            AdminSwitchRow("Featured on Home", featured) { featured = it }
            AdminSwitchRow("Trending Section", trending) { trending = it }
            AdminSwitchRow("Published to Listeners", published) { published = it }

            val canSave = title.isNotBlank() && artistName.isNotBlank() && audioUrl.isNotBlank()
            Button(
                onClick = {
                    val durMs = (durationSecondsText.toLongOrNull() ?: 180L).coerceAtLeast(0L) * 1000L
                    onSave(title, artistName, albumName, description, genre, language, durMs, audioUrl, artworkUrl, releaseYear, featured, trending, published)
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(if (existing == null) "Publish Song" else "Save Changes")
            }
        }
    }
}

@Composable
private fun AdminArtistEditorDialog(
    existing: ArtistProfile?,
    onDismiss: () -> Unit,
    onSave: (name: String, imageUrl: String, biography: String, genre: String, featured: Boolean, published: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var imageUrl by remember { mutableStateOf(existing?.imageUrl.orEmpty()) }
    var biography by remember { mutableStateOf(existing?.biography.orEmpty()) }
    var genre by remember { mutableStateOf(existing?.genre.orEmpty()) }
    var featured by remember { mutableStateOf(existing?.featured ?: true) }
    var published by remember { mutableStateOf(existing?.published ?: true) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            imageUrl = uri.toString()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(ObsidianSurface.copy(alpha = 0.96f))
                .border(1.dp, liquidGlassBorderBrush(), RoundedCornerShape(26.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Artist" else "Edit Artist", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                TvIconButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss, size = 48.dp, iconSize = 18.dp)
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Artist Name *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it }, label = { Text("Artist Photo URL") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp),
                ) { Text("Pick", color = AccentRed) }
            }
            OutlinedTextField(value = biography, onValueChange = { biography = it }, label = { Text("Biography") }, maxLines = 3, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            AdminSwitchRow("Featured Artist", featured) { featured = it }
            AdminSwitchRow("Published", published) { published = it }
            Button(
                onClick = { onSave(name, imageUrl, biography, genre, featured, published) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(if (existing == null) "Save Artist" else "Update Artist")
            }
        }
    }
}

@Composable
private fun AdminAlbumEditorDialog(
    existing: AlbumModel?,
    onDismiss: () -> Unit,
    onSave: (title: String, artistName: String, artworkUrl: String, releaseDate: String, genre: String, featured: Boolean, newRelease: Boolean, published: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var artistName by remember { mutableStateOf(existing?.artistName.orEmpty()) }
    var artworkUrl by remember { mutableStateOf(existing?.artworkUrl.orEmpty()) }
    var releaseDate by remember { mutableStateOf(existing?.releaseDate ?: "2025") }
    var genre by remember { mutableStateOf(existing?.genre.orEmpty()) }
    var featured by remember { mutableStateOf(existing?.featured ?: true) }
    var newRelease by remember { mutableStateOf(existing?.newRelease ?: true) }
    var published by remember { mutableStateOf(existing?.published ?: true) }

    val artPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            artworkUrl = uri.toString()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(ObsidianSurface.copy(alpha = 0.96f))
                .border(1.dp, liquidGlassBorderBrush(), RoundedCornerShape(26.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Album" else "Edit Album", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                TvIconButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss, size = 48.dp, iconSize = 18.dp)
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Album Title *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = artistName, onValueChange = { artistName = it }, label = { Text("Artist Name *") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = releaseDate, onValueChange = { releaseDate = it }, label = { Text("Release Date") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = artworkUrl, onValueChange = { artworkUrl = it }, label = { Text("Album Artwork URL") }, singleLine = true, colors = kishanfyFieldColors(), modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { artPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp),
                ) { Text("Pick", color = AccentRed) }
            }
            AdminSwitchRow("Featured Album", featured) { featured = it }
            AdminSwitchRow("New Release Badge", newRelease) { newRelease = it }
            AdminSwitchRow("Published", published) { published = it }
            Button(
                onClick = { onSave(title, artistName, artworkUrl, releaseDate, genre, featured, newRelease, published) },
                enabled = title.isNotBlank() && artistName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(if (existing == null) "Save Album" else "Update Album")
            }
        }
    }
}

@Composable
private fun AdminSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextPrimary,
                checkedTrackColor = AccentRed,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianVoid,
            ),
        )
    }
}
