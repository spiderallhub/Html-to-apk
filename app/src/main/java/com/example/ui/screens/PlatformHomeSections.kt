package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.data.repository.RecommendationSnapshot
import com.example.ui.components.AlbumSquareCard
import com.example.ui.components.AppleEditorialTopPickCard
import com.example.ui.components.ArtistCircleCard
import com.example.ui.components.PlaylistSquareCard
import com.example.ui.components.ShimmerSongSectionSkeleton
import com.example.ui.components.TvSongCard
import com.example.ui.theme.AccentRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

fun LazyListScope.platformDiscoveryHomeItems(
    snapshot: RecommendationSnapshot,
    isLoadingSkeletons: Boolean,
    catalogPageSize: Int,
    imageLoader: ImageLoader,
    cardWidth: Dp,
    horizontalPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
    onArtistClick: (ArtistProfile) -> Unit,
    onAlbumClick: (AlbumModel) -> Unit,
    onPlaylistClick: (UserPlaylist) -> Unit,
    onLoadMore: () -> Unit,
) {
    if (isLoadingSkeletons && snapshot.personalizedSongs.isEmpty()) {
        item(key = "skeleton_personalized") {
            ShimmerSongSectionSkeleton(
                titleWidth = 170.dp,
                horizontalPadding = horizontalPadding,
                cardWidth = cardWidth,
            )
        }
        item(key = "skeleton_artists") {
            ShimmerSongSectionSkeleton(
                titleWidth = 140.dp,
                horizontalPadding = horizontalPadding,
                cardWidth = 126.dp,
            )
        }
        return
    }

    val topPicks = (snapshot.trendingSongs + snapshot.personalizedSongs).distinctBy { it.id }.take(8)
    if (topPicks.isNotEmpty()) {
        item(key = "apple_top_picks") {
            val eyebrowLabels = listOf(
                "Made for You",
                "Trending Now",
                "Essential Listen",
                "Heavy Rotation",
                "New Discovery",
                "Mood Mix",
                "Curator's Pick",
                "Fresh Drop",
            )
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Top Picks for You",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(topPicks, key = { idx, s -> "pick_${idx}_${s.id}" }) { idx, song ->
                        AppleEditorialTopPickCard(
                            eyebrowLabel = eyebrowLabels[idx % eyebrowLabels.size],
                            song = song,
                            imageLoader = imageLoader,
                            onClick = { onSongClick(song, topPicks) },
                        )
                    }
                }
            }
        }
    }

    if (snapshot.continueListening.isNotEmpty()) {
        item(key = "plat_continue_listening") {
            val list = snapshot.continueListening.take(catalogPageSize)
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Recently Played",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(list, key = { "cont_${it.id}" }) { song ->
                        TvSongCard(
                            song = song,
                            imageLoader = imageLoader,
                            cardWidth = cardWidth,
                            onClick = { onSongClick(song, list) },
                        )
                    }
                }
            }
        }
    }

    if (snapshot.personalizedSongs.isNotEmpty()) {
        item(key = "plat_made_for_you") {
            val list = snapshot.personalizedSongs.take(catalogPageSize)
            val hasMore = snapshot.personalizedSongs.size > list.size
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Made for You",
                    horizontalPadding = horizontalPadding,
                    showMore = hasMore,
                    onShowMore = onLoadMore,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(list, key = { "mfy_${it.id}" }) { song ->
                        TvSongCard(
                            song = song,
                            imageLoader = imageLoader,
                            cardWidth = cardWidth,
                            onClick = { onSongClick(song, list) },
                        )
                    }
                }
            }
        }
    }

    if (snapshot.featuredArtists.isNotEmpty()) {
        item(key = "plat_popular_artists") {
            val artists = snapshot.featuredArtists.take(catalogPageSize)
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Popular Artists",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(artists, key = { "art_${it.id}" }) { artist ->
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

    if (snapshot.newReleases.isNotEmpty()) {
        item(key = "plat_new_releases") {
            val albums = snapshot.newReleases.take(catalogPageSize)
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "New Releases",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(albums, key = { "newalb_${it.id}" }) { album ->
                        AlbumSquareCard(
                            album = album,
                            imageLoader = imageLoader,
                            cardWidth = cardWidth,
                            onClick = { onAlbumClick(album) },
                        )
                    }
                }
            }
        }
    }

    if (snapshot.featuredAlbums.isNotEmpty() && snapshot.featuredAlbums != snapshot.newReleases) {
        item(key = "plat_featured_albums") {
            val albums = snapshot.featuredAlbums.take(catalogPageSize)
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Featured Albums",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(albums, key = { "featalb_${it.id}" }) { album ->
                        AlbumSquareCard(
                            album = album,
                            imageLoader = imageLoader,
                            cardWidth = cardWidth,
                            onClick = { onAlbumClick(album) },
                        )
                    }
                }
            }
        }
    }

    if (snapshot.recommendedPlaylists.isNotEmpty()) {
        item(key = "plat_recommended_playlists") {
            val playlists = snapshot.recommendedPlaylists.take(catalogPageSize)
            Column(modifier = Modifier.animateItem()) {
                AppleSectionHeaderRow(
                    title = "Playlists",
                    horizontalPadding = horizontalPadding,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(playlists, key = { "recpl_${it.id}" }) { playlist ->
                        PlaylistSquareCard(
                            playlist = playlist,
                            imageLoader = imageLoader,
                            cardWidth = cardWidth,
                            onClick = { onPlaylistClick(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
fun AppleSectionHeaderRow(
    title: String,
    horizontalPadding: Dp,
    showMore: Boolean = false,
    onShowMore: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Text(
                text = "›",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextSecondary,
            )
        }
        if (showMore) {
            TextButton(
                onClick = onShowMore,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("See All", color = AccentRed, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
