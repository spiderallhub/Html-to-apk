package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleCardElevated
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ShimmerSongSectionSkeleton(
    titleWidth: Dp = 156.dp,
    horizontalPadding: Dp = 18.dp,
    cardWidth: Dp = 152.dp,
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -200f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerShift",
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            ObsidianSurface,
            ObsidianElevated,
            ObsidianSurface,
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 260f, 220f),
    )

    Column {
        Box(
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .width(titleWidth)
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(shimmerBrush),
        )
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = false,
        ) {
            items(4) {
                Column(modifier = Modifier.width(cardWidth)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(shimmerBrush),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmerBrush),
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmerBrush),
                    )
                }
            }
        }
    }
}

/**
 * Signature Apple Music tall editorial card shown in "Top Picks for You".
 */
@Composable
fun AppleEditorialTopPickCard(
    eyebrowLabel: String,
    song: Song,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "editorialScale",
    )
    val cardShape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .width(244.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag("editorial_pick_${song.id}")
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Text(
            text = eyebrowLabel.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            ),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(292.dp)
                .shadow(10.dp, cardShape)
                .clip(cardShape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x1EFFFFFF), cardShape),
        ) {
            val artUrl = song.highResArtworkUrl.ifBlank { song.artworkUrl }
            AsyncImage(
                model = artUrl,
                imageLoader = imageLoader,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xBA000000),
                                Color(0xEB000000),
                            ),
                        ),
                    ),
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x45FFFFFF)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistCircleCard(
    artist: ArtistProfile,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(114.dp)
            .testTag("artist_card_${artist.id}")
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x22FFFFFF), CircleShape),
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
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = artist.name,
                    tint = AccentRed,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (artist.genre.isNotBlank()) {
            Text(
                text = artist.genre,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun AlbumSquareCard(
    album: AlbumModel,
    imageLoader: ImageLoader,
    cardWidth: Dp = 152.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artShape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .width(cardWidth)
            .testTag("album_card_${album.id}")
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(4.dp, artShape)
                .clip(artShape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x1EFFFFFF), artShape),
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
                    contentDescription = album.title,
                    tint = AccentRed,
                    modifier = Modifier.size(34.dp),
                )
            }
            if (album.newRelease) {
                Text(
                    text = "NEW",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AccentRed)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = buildString {
                append(album.artistName)
                if (album.releaseDate.isNotBlank()) {
                    append(" • ")
                    append(album.releaseDate.take(4))
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PlaylistSquareCard(
    playlist: UserPlaylist,
    imageLoader: ImageLoader,
    cardWidth: Dp = 152.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artShape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .width(cardWidth)
            .testTag("playlist_card_${playlist.id}")
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(4.dp, artShape)
                .clip(artShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF330A12), ObsidianSurface),
                    ),
                )
                .border(0.5.dp, Color(0x1EFFFFFF), artShape),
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
                    contentDescription = playlist.name,
                    tint = AccentRed,
                    modifier = Modifier.size(38.dp),
                )
            }
            if (playlist.visibility == "private") {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Private",
                    tint = TextPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .padding(4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${playlist.songCount} tracks • ${playlist.visibility.replaceFirstChar { it.uppercase() }}",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CreateOrEditPlaylistDialog(
    existingPlaylist: UserPlaylist? = null,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, coverUrl: String, isPublic: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(existingPlaylist?.name.orEmpty()) }
    var description by remember { mutableStateOf(existingPlaylist?.description.orEmpty()) }
    var coverUrl by remember { mutableStateOf(existingPlaylist?.coverUrl.orEmpty()) }
    var isPublic by remember { mutableStateOf(existingPlaylist?.visibility == "public") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            coverUrl = uri.toString()
        }
    }

    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 430.dp)
                .clip(shape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x28FFFFFF), shape)
                .padding(20.dp)
                .testTag("playlist_editor_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (existingPlaylist == null) "New Playlist" else "Edit Playlist",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                TvIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    size = 48.dp,
                    iconSize = 18.dp,
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist Name") },
                singleLine = true,
                colors = kishanfyFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist_name_input"),
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description (optional)") },
                maxLines = 2,
                colors = kishanfyFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = coverUrl,
                    onValueChange = { coverUrl = it },
                    label = { Text("Cover URL or Photo") },
                    singleLine = true,
                    colors = kishanfyFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("pick_playlist_cover_button"),
                ) {
                    Text("Pick", color = AccentRed)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppleCardElevated)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Public Playlist", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        text = if (isPublic) "Visible on Home & Search" else "Private to your library",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Switch(
                    checked = isPublic,
                    onCheckedChange = { isPublic = it },
                    modifier = Modifier.testTag("playlist_visibility_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TextPrimary,
                        checkedTrackColor = AccentRed,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = ObsidianElevated,
                    ),
                )
            }

            Button(
                onClick = {
                    if (name.trim().isNotBlank()) {
                        onConfirm(name, description, coverUrl, isPublic)
                    }
                },
                enabled = name.trim().isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_playlist_button"),
            ) {
                Text(if (existingPlaylist == null) "Create Playlist" else "Save Changes")
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    song: Song,
    playlists: List<UserPlaylist>,
    imageLoader: ImageLoader,
    onDismiss: () -> Unit,
    onSelectPlaylist: (UserPlaylist) -> Unit,
    onCreateNewPlaylist: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 430.dp)
                .heightIn(max = 520.dp)
                .clip(shape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x28FFFFFF), shape)
                .padding(20.dp)
                .testTag("add_to_playlist_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add to Playlist",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TvIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    size = 48.dp,
                    iconSize = 18.dp,
                )
            }

            Button(
                onClick = onCreateNewPlaylist,
                colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("dialog_new_playlist_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = AccentRed, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New Playlist…", color = AccentRed)
            }

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one above to save songs!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleCardElevated),
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_playlist_${pl.id}")
                                .clickable { onSelectPlaylist(pl) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianElevated),
                            ) {
                                if (pl.coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = pl.coverUrl,
                                        imageLoader = imageLoader,
                                        contentDescription = pl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_queue_music),
                                        contentDescription = null,
                                        tint = AccentRed,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${pl.songCount} tracks • ${pl.visibility}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun SongQuickActionsDialog(
    song: Song,
    onDismiss: () -> Unit,
    onPlayNow: () -> Unit,
    onQueueNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .clip(shape)
                .background(ObsidianSurface)
                .border(0.5.dp, Color(0x28FFFFFF), shape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianElevated),
            ) {
                QuickActionRow("Play Now", Icons.Rounded.PlayArrow) {
                    onDismiss()
                    onPlayNow()
                }
                HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                QuickActionRow("Play Next", R.drawable.ic_queue_music) {
                    onDismiss()
                    onQueueNext()
                }
                HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                QuickActionRow("Add to a Playlist…", Icons.Rounded.Add) {
                    onDismiss()
                    onAddToPlaylist()
                }
                HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                QuickActionRow("Download", R.drawable.ic_download) {
                    onDismiss()
                    onDownload()
                }
            }
        }
    }
}

@Composable
private fun QuickActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
        Icon(icon, contentDescription = null, tint = AccentRed, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun QuickActionRow(
    label: String,
    iconRes: Int,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
        Icon(painterResource(iconRes), contentDescription = null, tint = AccentRed, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun kishanfyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AccentRed,
    unfocusedBorderColor = Color(0x30FFFFFF),
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = AccentRed,
    unfocusedLabelColor = TextSecondary,
    cursorColor = AccentRed,
)
