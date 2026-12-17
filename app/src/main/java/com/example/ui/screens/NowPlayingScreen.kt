package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.LyricLine
import com.example.data.model.LyricsAnimationStyle
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsTextSize
import com.example.data.model.RepeatMode
import com.example.data.model.Song
import com.example.player.PlayerState
import com.example.ui.LyricsUiState
import com.example.ui.PlaybackEngine
import com.example.ui.PlayerMode
import com.example.ui.components.TvIconButton
import com.example.ui.components.TvSeekBar
import com.example.ui.components.formatTime
import com.example.ui.theme.AccentRed
import com.example.ui.theme.LyricInactive
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.lyricsFontFamily

@Composable
fun NowPlayingScreen(
    playerState: PlayerState,
    lyricsState: LyricsUiState,
    likedSongIds: Set<String>,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onGoHome: () -> Unit = {},
    onToggleLike: (Song) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onYouTubeStageBoundsChanged: (Rect?) -> Unit = {},
    modifier: Modifier = Modifier,
    playerMode: PlayerMode = PlayerMode.SONG,
    activeEngine: PlaybackEngine = PlaybackEngine.EXO,
    isResolvingVideo: Boolean = false,
    onSelectPlayerMode: (PlayerMode) -> Unit = {},
    isRemoteConnected: Boolean = false,
    onOpenRemote: () -> Unit = {},
    isVideoFullscreen: Boolean = false,
    onToggleVideoFullscreen: () -> Unit = {},
    onVolumeDown: () -> Unit = {},
    onVolumeUp: () -> Unit = {},
    lyricOffsetMs: Long = 0L,
    onAdjustLyricOffset: (Long) -> Unit = {},
    onResetLyricOffset: () -> Unit = {},
    downloadedSongIds: Set<String> = emptySet(),
    downloadingSongIds: Set<String> = emptySet(),
    isShuffleEnabled: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.OFF,
    playbackSpeed: Float = 1.0f,
    sleepTimerRemainingMs: Long = 0L,
    sleepEndOfTrack: Boolean = false,
    lyricsFontStyle: LyricsFontStyle = LyricsFontStyle.OUTFIT,
    lyricsAnimationStyle: LyricsAnimationStyle = LyricsAnimationStyle.GLOW,
    lyricsTextSize: LyricsTextSize = LyricsTextSize.NORMAL,
    onDownloadSong: (Song) -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onOpenQueueAndTools: () -> Unit = {},
) {
    var isLyricsFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(playerState.currentSong?.id) {
        if (playerState.currentSong == null) {
            isLyricsFullscreen = false
        }
    }

    BackHandler {
        when {
            isLyricsFullscreen -> isLyricsFullscreen = false
            isVideoFullscreen && !isRemoteConnected -> onToggleVideoFullscreen()
            else -> onBack()
        }
    }

    val song = playerState.currentSong
    val playPauseFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { playPauseFocusRequester.requestFocus() }
    }

    AnimatedContent(
        targetState = isLyricsFullscreen && song != null,
        transitionSpec = {
            (fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260)))
                .togetherWith(fadeOut(tween(200)) + scaleOut(targetScale = 0.97f, animationSpec = tween(200)))
        },
        label = "lyricsFullscreenTransition",
        modifier = modifier.fillMaxSize(),
    ) { showFullscreenLyrics ->
        if (showFullscreenLyrics && song != null) {
            FullscreenLyricsOverlay(
                song = song,
                imageLoader = imageLoader,
                playerState = playerState,
                lyricsState = lyricsState,
                playerMode = playerMode,
                lyricOffsetMs = lyricOffsetMs,
                lyricsFontStyle = lyricsFontStyle,
                lyricsAnimationStyle = lyricsAnimationStyle,
                lyricsTextSize = lyricsTextSize,
                onAdjustLyricOffset = onAdjustLyricOffset,
                onResetLyricOffset = onResetLyricOffset,
                onSeekTo = onSeekTo,
                onSeekBy = onSeekBy,
                onTogglePlayPause = onTogglePlayPause,
                onClose = { isLyricsFullscreen = false },
            )
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                val isSplitScreen = maxWidth >= 680.dp
                val isShortPhone = !isSplitScreen && maxHeight < 640.dp
                val compactArtworkSize = (maxWidth - 68.dp)
                    .coerceAtMost(maxHeight * (if (isShortPhone) 0.17f else 0.39f))
                    .coerceIn(74.dp, 336.dp)
                val toolsHighlighted = sleepEndOfTrack ||
                    sleepTimerRemainingMs > 0L ||
                    kotlin.math.abs(playbackSpeed - 1.0f) > 0.05f

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!isSplitScreen) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x52FFFFFF)),
                        )
                    }

                    // Minimal Apple Music Top Control Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isSplitScreen) 36.dp else 14.dp,
                                vertical = if (isSplitScreen) 14.dp else 4.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TvIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                            onClick = onBack,
                            size = 48.dp,
                            iconSize = 21.dp,
                            useTranslucentSurface = false,
                            testTag = "now_playing_back_button",
                        )
                        if (isRemoteConnected) {
                            TvIconButton(
                                painter = painterResource(R.drawable.ic_remote),
                                contentDescription = stringResource(R.string.tv_remote_cd),
                                onClick = onOpenRemote,
                                size = 48.dp,
                                iconSize = 20.dp,
                                iconTint = AccentRed,
                                useTranslucentSurface = false,
                                testTag = "now_playing_remote_button",
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (sleepEndOfTrack || sleepTimerRemainingMs > 0L) {
                            val badgeShape = RoundedCornerShape(999.dp)
                            Box(
                                modifier = Modifier
                                    .clip(badgeShape)
                                    .background(Color(0x28FFFFFF))
                                    .testTag("sleep_timer_badge")
                                    .clickable(onClick = onOpenQueueAndTools),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_timer),
                                        contentDescription = stringResource(R.string.timer_cd),
                                        tint = AccentRed,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (sleepEndOfTrack) "End" else formatTime(sleepTimerRemainingMs),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        if (song != null) {
                            if (isSplitScreen) {
                                TvIconButton(
                                    painter = painterResource(R.drawable.ic_queue_music),
                                    contentDescription = stringResource(R.string.queue_cd),
                                    onClick = onOpenQueueAndTools,
                                    size = 48.dp,
                                    iconSize = 20.dp,
                                    iconTint = if (toolsHighlighted) AccentRed else TextPrimary,
                                    useTranslucentSurface = false,
                                    testTag = "queue_tools_button",
                                )
                            }
                            if (playerMode == PlayerMode.VIDEO) {
                                TvIconButton(
                                    painter = painterResource(
                                        if (isVideoFullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                                    ),
                                    contentDescription = stringResource(
                                        if (isVideoFullscreen) R.string.exit_fullscreen_cd else R.string.fullscreen_cd,
                                    ),
                                    onClick = onToggleVideoFullscreen,
                                    size = 48.dp,
                                    iconSize = 22.dp,
                                    iconTint = if (isVideoFullscreen) AccentRed else TextPrimary,
                                    useTranslucentSurface = false,
                                    testTag = "video_fullscreen_button",
                                )
                            }
                            PlayerModeSwitchPill(
                                selectedMode = playerMode,
                                onSelectMode = onSelectPlayerMode,
                            )
                        }
                    }

                    if (song == null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_music_note),
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(56.dp),
                            )
                        }
                    } else if (isSplitScreen) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 42.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(42.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerArtworkAndControls(
                                song = song,
                                isLiked = likedSongIds.contains(song.id),
                                isDownloaded = downloadedSongIds.contains(song.id),
                                isDownloading = downloadingSongIds.contains(song.id),
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                isRemoteConnected = isRemoteConnected,
                                playerMode = playerMode,
                                activeEngine = activeEngine,
                                isResolvingVideo = isResolvingVideo,
                                playerState = playerState,
                                imageLoader = imageLoader,
                                playPauseFocusRequester = playPauseFocusRequester,
                                onToggleLike = { onToggleLike(song) },
                                onDownloadSong = { onDownloadSong(song) },
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onTogglePlayPause = onTogglePlayPause,
                                onNext = onNext,
                                onPrevious = onPrevious,
                                onSeekTo = onSeekTo,
                                onSeekBy = onSeekBy,
                                onVolumeDown = onVolumeDown,
                                onVolumeUp = onVolumeUp,
                                onYouTubeStageBoundsChanged = onYouTubeStageBoundsChanged,
                                isCompact = false,
                                isShortCompact = false,
                                compactArtworkSize = compactArtworkSize,
                                modifier = Modifier
                                    .weight(0.46f)
                                    .fillMaxHeight(),
                            )

                            SyncedLyricsPane(
                                lyricsState = lyricsState,
                                positionMs = playerState.positionMs,
                                playerMode = playerMode,
                                lyricOffsetMs = lyricOffsetMs,
                                lyricsFontStyle = lyricsFontStyle,
                                lyricsAnimationStyle = lyricsAnimationStyle,
                                lyricsTextSize = lyricsTextSize,
                                onAdjustLyricOffset = onAdjustLyricOffset,
                                onResetLyricOffset = onResetLyricOffset,
                                onSeekTo = onSeekTo,
                                isFullscreen = false,
                                onExpandFullscreen = { isLyricsFullscreen = true },
                                modifier = Modifier
                                    .weight(0.54f)
                                    .fillMaxHeight(),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 26.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            PlayerArtworkAndControls(
                                song = song,
                                isLiked = likedSongIds.contains(song.id),
                                isDownloaded = downloadedSongIds.contains(song.id),
                                isDownloading = downloadingSongIds.contains(song.id),
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                isRemoteConnected = isRemoteConnected,
                                playerMode = playerMode,
                                activeEngine = activeEngine,
                                isResolvingVideo = isResolvingVideo,
                                playerState = playerState,
                                imageLoader = imageLoader,
                                playPauseFocusRequester = playPauseFocusRequester,
                                onToggleLike = { onToggleLike(song) },
                                onDownloadSong = { onDownloadSong(song) },
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onTogglePlayPause = onTogglePlayPause,
                                onNext = onNext,
                                onPrevious = onPrevious,
                                onSeekTo = onSeekTo,
                                onSeekBy = onSeekBy,
                                onVolumeDown = onVolumeDown,
                                onVolumeUp = onVolumeUp,
                                onYouTubeStageBoundsChanged = onYouTubeStageBoundsChanged,
                                isCompact = true,
                                isShortCompact = isShortPhone,
                                compactArtworkSize = compactArtworkSize,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            CompactLiveLyricStrip(
                                lyricsState = lyricsState,
                                positionMs = playerState.positionMs,
                                lyricOffsetMs = lyricOffsetMs,
                                lyricsFontStyle = lyricsFontStyle,
                                isCompactHeight = isShortPhone,
                                onExpandFullscreen = { isLyricsFullscreen = true },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            // Apple Music Portrait Bottom Dock: Shuffle · Queue · Repeat
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    TvIconButton(
                                        painter = painterResource(R.drawable.ic_shuffle),
                                        contentDescription = stringResource(R.string.shuffle_cd),
                                        onClick = onToggleShuffle,
                                        size = 48.dp,
                                        iconSize = 20.dp,
                                        iconTint = if (isShuffleEnabled) AccentRed else TextSecondary,
                                        useTranslucentSurface = false,
                                        testTag = "shuffle_button",
                                    )
                                    if (isShuffleEnabled) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(AccentRed),
                                        )
                                    }
                                }

                                TvIconButton(
                                    painter = painterResource(R.drawable.ic_queue_music),
                                    contentDescription = stringResource(R.string.queue_cd),
                                    onClick = onOpenQueueAndTools,
                                    size = 48.dp,
                                    iconSize = 22.dp,
                                    iconTint = if (toolsHighlighted) AccentRed else TextSecondary,
                                    useTranslucentSurface = false,
                                    testTag = "queue_tools_button",
                                )

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    TvIconButton(
                                        painter = painterResource(
                                            if (repeatMode == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                                        ),
                                        contentDescription = stringResource(R.string.repeat_cd),
                                        onClick = onCycleRepeat,
                                        size = 48.dp,
                                        iconSize = 20.dp,
                                        iconTint = if (repeatMode != RepeatMode.OFF) AccentRed else TextSecondary,
                                        useTranslucentSurface = false,
                                        testTag = "repeat_button",
                                    )
                                    if (repeatMode != RepeatMode.OFF) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(AccentRed),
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

@Composable
private fun FullscreenLyricsOverlay(
    song: Song,
    imageLoader: ImageLoader,
    playerState: PlayerState,
    lyricsState: LyricsUiState,
    playerMode: PlayerMode,
    lyricOffsetMs: Long,
    lyricsFontStyle: LyricsFontStyle,
    lyricsAnimationStyle: LyricsAnimationStyle,
    lyricsTextSize: LyricsTextSize,
    onAdjustLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x52000000))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("lyrics_fullscreen_overlay"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = song.artworkUrl.ifBlank { song.highResArtworkUrl },
                    imageLoader = imageLoader,
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianSurface),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TvIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back_cd),
                    onClick = onClose,
                    size = 48.dp,
                    iconSize = 20.dp,
                    useTranslucentSurface = true,
                    testTag = "lyrics_fullscreen_close_button",
                )
            }

            SyncedLyricsPane(
                lyricsState = lyricsState,
                positionMs = playerState.positionMs,
                playerMode = playerMode,
                lyricOffsetMs = lyricOffsetMs,
                lyricsFontStyle = lyricsFontStyle,
                lyricsAnimationStyle = lyricsAnimationStyle,
                lyricsTextSize = lyricsTextSize,
                onAdjustLyricOffset = onAdjustLyricOffset,
                onResetLyricOffset = onResetLyricOffset,
                onSeekTo = onSeekTo,
                isFullscreen = true,
                onExpandFullscreen = {},
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TvSeekBar(
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    onSeekTo = onSeekTo,
                    onSeekBy = onSeekBy,
                    modifier = Modifier.widthIn(max = 520.dp),
                )
                if (playerState.isPlaying) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_pause),
                        contentDescription = stringResource(R.string.pause_cd),
                        onClick = onTogglePlayPause,
                        size = 56.dp,
                        iconSize = 34.dp,
                        useTranslucentSurface = false,
                        testTag = "lyrics_fullscreen_play_pause",
                    )
                } else {
                    TvIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.play_cd),
                        onClick = onTogglePlayPause,
                        size = 56.dp,
                        iconSize = 38.dp,
                        useTranslucentSurface = false,
                        testTag = "lyrics_fullscreen_play_pause",
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerModeSwitchPill(
    selectedMode: PlayerMode,
    onSelectMode: (PlayerMode) -> Unit,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(pillShape)
            .background(Color(0x28FFFFFF))
            .testTag("player_mode_toggle"),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerModeChip(
                label = "Song",
                selected = selectedMode == PlayerMode.SONG,
                onClick = { onSelectMode(PlayerMode.SONG) },
                testTag = "player_mode_song_button",
            )
            PlayerModeChip(
                label = "Video",
                selected = selectedMode == PlayerMode.VIDEO,
                onClick = { onSelectMode(PlayerMode.VIDEO) },
                testTag = "player_mode_video_button",
            )
        }
    }
}

@Composable
private fun PlayerModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val chipScale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "modeChipScale",
    )
    val chipShape = RoundedCornerShape(999.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(34.dp)
            .widthIn(min = 62.dp)
            .graphicsLayer {
                scaleX = chipScale
                scaleY = chipScale
            }
            .clip(chipShape)
            .background(
                when {
                    selected -> Color(0x42FFFFFF)
                    isFocused -> Color(0x24FFFFFF)
                    else -> Color.Transparent
                },
            )
            .testTag(testTag)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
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
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) TextPrimary else TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerArtworkAndControls(
    song: Song,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    isRemoteConnected: Boolean,
    playerMode: PlayerMode,
    activeEngine: PlaybackEngine,
    isResolvingVideo: Boolean,
    playerState: PlayerState,
    imageLoader: ImageLoader,
    playPauseFocusRequester: FocusRequester,
    onToggleLike: () -> Unit,
    onDownloadSong: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    onYouTubeStageBoundsChanged: (Rect?) -> Unit,
    isCompact: Boolean,
    isShortCompact: Boolean,
    compactArtworkSize: Dp,
    modifier: Modifier = Modifier,
) {
    val isLocalYouTubeActive = !isRemoteConnected && activeEngine == PlaybackEngine.YOUTUBE
    val showYouTubeStage = !isRemoteConnected &&
        (isLocalYouTubeActive || (playerMode == PlayerMode.VIDEO && isResolvingVideo))
    var lastStageBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(isLocalYouTubeActive, lastStageBounds) {
        onYouTubeStageBoundsChanged(if (isLocalYouTubeActive) lastStageBounds else null)
    }

    DisposableEffect(Unit) {
        onDispose {
            onYouTubeStageBoundsChanged(null)
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (showYouTubeStage) {
            val videoShape = RoundedCornerShape(14.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .widthIn(max = if (isCompact) 360.dp else 520.dp)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .shadow(elevation = 28.dp, shape = videoShape)
                    .clip(videoShape)
                    .background(Color.Black)
                    .testTag("youtube_player_stage")
                    .onGloballyPositioned { coords ->
                        val measured = if (coords.isAttached) {
                            runCatching { coords.boundsInRoot() }.getOrNull()
                        } else {
                            null
                        }
                        if (measured != lastStageBounds) {
                            lastStageBounds = measured
                            onYouTubeStageBoundsChanged(if (isLocalYouTubeActive) measured else null)
                        }
                    },
            ) {
                if (isResolvingVideo) {
                    CircularProgressIndicator(
                        color = AccentRed,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        } else {
            // Signature Apple Music Hero Artwork: frameless, 14dp corner, deep elevation shadow, responsive scale
            val artworkMaxSize = if (isCompact) compactArtworkSize else 320.dp
            val artScale by animateFloatAsState(
                targetValue = if (playerState.isPlaying) 1.0f else 0.86f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                label = "artworkBreathScale",
            )
            var useFallbackArt by remember(song.id) { mutableStateOf(false) }
            val artworkModel = if (useFallbackArt && song.artworkUrl.isNotBlank()) {
                song.artworkUrl
            } else {
                song.highResArtworkUrl.ifBlank { song.artworkUrl }
            }
            val artShape = RoundedCornerShape(14.dp)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(artworkMaxSize),
            ) {
                Box(
                    modifier = Modifier
                        .size(artworkMaxSize)
                        .graphicsLayer {
                            scaleX = artScale
                            scaleY = artScale
                        }
                        .shadow(elevation = if (playerState.isPlaying) 32.dp else 14.dp, shape = artShape)
                        .clip(artShape)
                        .background(ObsidianSurface),
                ) {
                    AsyncImage(
                        model = artworkModel,
                        imageLoader = imageLoader,
                        contentDescription = stringResource(R.string.album_art_cd),
                        contentScale = ContentScale.Crop,
                        onError = {
                            if (!useFallbackArt && song.artworkUrl.isNotBlank() && song.artworkUrl != artworkModel) {
                                useFallbackArt = true
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (isShortCompact) 6.dp else if (isCompact) 14.dp else 18.dp))

        // Apple Music Track Title + Artist + Circular Action Pills
        Row(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedContent(
                targetState = song.id,
                transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(180))) },
                label = "trackMetaFade",
                modifier = Modifier.weight(1f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = song.title,
                        style = if (isCompact) {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        },
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            TvIconButton(
                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = stringResource(R.string.like_cd),
                onClick = onToggleLike,
                size = 48.dp,
                iconSize = 21.dp,
                iconTint = if (isLiked) AccentRed else TextPrimary,
                useTranslucentSurface = true,
                testTag = "like_song_button",
            )

            if (isDownloading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_download_button"),
                ) {
                    CircularProgressIndicator(
                        color = AccentRed,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp),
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
                    onClick = onDownloadSong,
                    size = 48.dp,
                    iconSize = 20.dp,
                    iconTint = if (isDownloaded) AccentRed else TextPrimary,
                    useTranslucentSurface = true,
                    testTag = "now_playing_download_button",
                )
            }
        }

        if (!playerState.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = playerState.errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = AccentRed,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 460.dp),
            )
        }

        Spacer(modifier = Modifier.height(if (isShortCompact) 4.dp else if (isCompact) 8.dp else 12.dp))

        TvSeekBar(
            positionMs = playerState.positionMs,
            durationMs = playerState.durationMs,
            onSeekTo = onSeekTo,
            onSeekBy = onSeekBy,
            modifier = Modifier.widthIn(max = 460.dp),
        )

        Spacer(modifier = Modifier.height(if (isShortCompact) 4.dp else if (isCompact) 14.dp else 16.dp))

        // Authentic Apple Music Frameless Transport Controls
        Row(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            horizontalArrangement = if (isCompact) Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isCompact) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_shuffle),
                        contentDescription = stringResource(R.string.shuffle_cd),
                        onClick = onToggleShuffle,
                        size = 48.dp,
                        iconSize = 20.dp,
                        iconTint = if (isShuffleEnabled) AccentRed else TextSecondary,
                        useTranslucentSurface = false,
                        testTag = "shuffle_button",
                    )
                    if (isShuffleEnabled) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(AccentRed),
                        )
                    }
                }
            }

            TvIconButton(
                painter = painterResource(R.drawable.ic_skip_previous),
                contentDescription = stringResource(R.string.previous_cd),
                onClick = onPrevious,
                size = if (isShortCompact) 48.dp else 56.dp,
                iconSize = if (isShortCompact) 28.dp else 36.dp,
                iconTint = TextPrimary,
                useTranslucentSurface = false,
                testTag = "previous_button",
            )

            Box(contentAlignment = Alignment.Center) {
                val playTargetSize = if (isShortCompact) 52.dp else 72.dp
                if (playerState.isPlaying) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_pause),
                        contentDescription = stringResource(R.string.pause_cd),
                        onClick = onTogglePlayPause,
                        size = playTargetSize,
                        iconSize = if (isShortCompact) 34.dp else 48.dp,
                        iconTint = TextPrimary,
                        useTranslucentSurface = false,
                        testTag = "play_pause_button",
                        modifier = Modifier.focusRequester(playPauseFocusRequester),
                    )
                } else {
                    TvIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.play_cd),
                        onClick = onTogglePlayPause,
                        size = playTargetSize,
                        iconSize = if (isShortCompact) 38.dp else 52.dp,
                        iconTint = TextPrimary,
                        useTranslucentSurface = false,
                        testTag = "play_pause_button",
                        modifier = Modifier.focusRequester(playPauseFocusRequester),
                    )
                }
                if (playerState.isBuffering) {
                    CircularProgressIndicator(
                        color = TextPrimary.copy(alpha = 0.7f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(if (isShortCompact) 48.dp else 66.dp),
                    )
                }
            }

            TvIconButton(
                painter = painterResource(R.drawable.ic_skip_next),
                contentDescription = stringResource(R.string.next_cd),
                onClick = onNext,
                size = if (isShortCompact) 48.dp else 56.dp,
                iconSize = if (isShortCompact) 28.dp else 36.dp,
                iconTint = TextPrimary,
                useTranslucentSurface = false,
                testTag = "next_button",
            )

            if (!isCompact) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvIconButton(
                        painter = painterResource(
                            if (repeatMode == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        ),
                        contentDescription = stringResource(R.string.repeat_cd),
                        onClick = onCycleRepeat,
                        size = 48.dp,
                        iconSize = 20.dp,
                        iconTint = if (repeatMode != RepeatMode.OFF) AccentRed else TextSecondary,
                        useTranslucentSurface = false,
                        testTag = "repeat_button",
                    )
                    if (repeatMode != RepeatMode.OFF) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(AccentRed),
                        )
                    }
                }
            }
        }

        if (isRemoteConnected) {
            Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 12.dp))
            val volShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .clip(volShape)
                    .background(Color(0x28FFFFFF))
                    .testTag("tv_volume_controls"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_volume_down),
                        contentDescription = stringResource(R.string.volume_down_cd),
                        onClick = onVolumeDown,
                        size = 48.dp,
                        iconSize = 20.dp,
                        useTranslucentSurface = false,
                        testTag = "now_playing_vol_down_button",
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_volume_up),
                        contentDescription = stringResource(R.string.volume_up_cd),
                        onClick = onVolumeUp,
                        size = 48.dp,
                        iconSize = 20.dp,
                        useTranslucentSurface = false,
                        testTag = "now_playing_vol_up_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactLiveLyricStrip(
    lyricsState: LyricsUiState,
    positionMs: Long,
    lyricOffsetMs: Long,
    lyricsFontStyle: LyricsFontStyle,
    isCompactHeight: Boolean,
    onExpandFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = lyricsState.lyrics.syncedLines
    val effectivePosMs = (positionMs + lyricOffsetMs).coerceAtLeast(0L)
    val activeIndex by remember(lines, effectivePosMs) {
        derivedStateOf {
            if (lines.isEmpty()) -1 else findActiveLyricIndex(lines, effectivePosMs)
        }
    }
    val chosenFont = remember(lyricsFontStyle) { lyricsFontFamily(lyricsFontStyle) }
    val activeLine = when {
        lyricsState.isLoading -> "Loading lyrics…"
        activeIndex in lines.indices -> lines[activeIndex].text
        lines.isNotEmpty() -> lines.first().text
        !lyricsState.lyrics.plainLyrics.isNullOrBlank() ->
            lyricsState.lyrics.plainLyrics.orEmpty().lineSequence().firstOrNull { it.isNotBlank() } ?: "View Lyrics"
        else -> stringResource(R.string.no_lyrics_message)
    }

    val stripShape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .height(if (isCompactHeight) 48.dp else 54.dp)
            .clip(stripShape)
            .background(Color(0x22FFFFFF))
            .testTag("lyrics_pane_box")
            .clickable(onClick = onExpandFullscreen)
            .padding(horizontal = 14.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_graphic_eq),
            contentDescription = "Lyrics",
            tint = if (lines.isNotEmpty() || !lyricsState.lyrics.plainLyrics.isNullOrBlank()) AccentRed else TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        AnimatedContent(
            targetState = activeLine,
            transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(160))) },
            label = "compactLyricLine",
            modifier = Modifier.weight(1f),
        ) { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = chosenFont,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TextPrimary.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "Sing",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextSecondary,
        )
    }
}

@Composable
private fun SyncedLyricsPane(
    lyricsState: LyricsUiState,
    positionMs: Long,
    playerMode: PlayerMode,
    lyricOffsetMs: Long,
    lyricsFontStyle: LyricsFontStyle,
    lyricsAnimationStyle: LyricsAnimationStyle,
    lyricsTextSize: LyricsTextSize,
    onAdjustLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onSeekTo: (Long) -> Unit,
    isFullscreen: Boolean,
    onExpandFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = lyricsState.lyrics.syncedLines
    val effectivePosMs = (positionMs + lyricOffsetMs).coerceAtLeast(0L)
    val activeIndex by remember(lines, effectivePosMs) {
        derivedStateOf {
            if (lines.isEmpty()) -1 else findActiveLyricIndex(lines, effectivePosMs)
        }
    }
    val chosenFont = remember(lyricsFontStyle) { lyricsFontFamily(lyricsFontStyle) }

    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex, isFullscreen) {
        if (activeIndex >= 0) {
            val viewportHeight = listState.layoutInfo.viewportSize.height
            val offset = if (isFullscreen) -(viewportHeight / 3) else -(viewportHeight / 4)
            runCatching {
                listState.animateScrollToItem(index = activeIndex, scrollOffset = offset)
            }
        }
    }

    val paneShape = RoundedCornerShape(18.dp)
    val paneModifier = if (!isFullscreen) {
        modifier
            .clip(paneShape)
            .background(Color(0x28FFFFFF))
            .testTag("lyrics_pane_box")
            .clickable(onClick = onExpandFullscreen)
    } else {
        modifier
    }

    Box(modifier = paneModifier) {
        when {
            lyricsState.isLoading -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(color = TextPrimary, strokeWidth = 2.5.dp)
                }
            }
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        horizontal = if (isFullscreen) 12.dp else 16.dp,
                        vertical = if (isFullscreen) 64.dp else 18.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 24.dp else 12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(lines, key = { idx, line -> "${idx}_${line.timeMs}" }) { index, line ->
                        SyncedLyricRow(
                            line = line,
                            isActive = index == activeIndex,
                            distanceFromActive = if (activeIndex >= 0) kotlin.math.abs(index - activeIndex) else 1,
                            isFullscreen = isFullscreen,
                            fontFamily = chosenFont,
                            animationStyle = lyricsAnimationStyle,
                            textSize = lyricsTextSize,
                            onClick = {
                                if (isFullscreen) {
                                    onSeekTo(line.timeMs)
                                } else {
                                    onExpandFullscreen()
                                }
                            },
                        )
                    }
                }
            }
            !lyricsState.lyrics.plainLyrics.isNullOrBlank() -> {
                val basePlain = when (lyricsTextSize) {
                    LyricsTextSize.COMPACT -> if (isFullscreen) 22.sp else 17.sp
                    LyricsTextSize.NORMAL -> if (isFullscreen) 26.sp else 19.sp
                    LyricsTextSize.LARGE -> if (isFullscreen) 30.sp else 22.sp
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .then(
                            if (!isFullscreen) {
                                Modifier.clickable(onClick = onExpandFullscreen)
                            } else {
                                Modifier
                            },
                        )
                        .padding(if (isFullscreen) 16.dp else 16.dp),
                ) {
                    Text(
                        text = lyricsState.lyrics.plainLyrics.orEmpty(),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = chosenFont,
                            fontSize = basePlain,
                            fontWeight = FontWeight.Bold,
                            lineHeight = basePlain * 1.45f,
                        ),
                        color = TextPrimary.copy(alpha = 0.92f),
                    )
                }
            }
            else -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = stringResource(R.string.no_lyrics_message),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = chosenFont),
                        color = TextSecondary,
                    )
                }
            }
        }

        if (!isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x40000000), Color.Transparent),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x40000000)),
                        ),
                    ),
            )
        }

        if (playerMode == PlayerMode.VIDEO && lines.isNotEmpty()) {
            val syncShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(syncShape)
                    .background(Color(0xCC1C1C1E))
                    .testTag("video_lyrics_sync_bar"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    LyricSyncChip(
                        label = "-0.5s",
                        onClick = { onAdjustLyricOffset(-500L) },
                        testTag = "lyric_offset_minus_button",
                    )
                    LyricSyncChip(
                        label = formatLyricOffsetLabel(lyricOffsetMs),
                        onClick = onResetLyricOffset,
                        isHighlighted = lyricOffsetMs != 0L,
                        testTag = "lyric_offset_reset_button",
                    )
                    LyricSyncChip(
                        label = "+0.5s",
                        onClick = { onAdjustLyricOffset(500L) },
                        testTag = "lyric_offset_plus_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricSyncChip(
    label: String,
    onClick: () -> Unit,
    isHighlighted: Boolean = false,
    testTag: String,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isHighlighted) AccentRed else TextSecondary,
            maxLines = 1,
        )
    }
}

private fun formatLyricOffsetLabel(offsetMs: Long): String {
    if (offsetMs == 0L) return "Sync"
    val sec = offsetMs / 1000.0
    val sign = if (offsetMs > 0L) "+" else ""
    return String.format(java.util.Locale.US, "%s%.1fs", sign, sec)
}

@Composable
private fun SyncedLyricRow(
    line: LyricLine,
    isActive: Boolean,
    distanceFromActive: Int,
    isFullscreen: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    animationStyle: LyricsAnimationStyle,
    textSize: LyricsTextSize,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = when {
            isActive && animationStyle == LyricsAnimationStyle.KARAOKE -> 1.05f
            isActive && animationStyle == LyricsAnimationStyle.GLOW -> 1.03f
            isActive -> 1.02f
            isFocused -> 1.02f
            distanceFromActive == 1 -> 0.99f
            else -> 0.96f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "lyricScale",
    )
    val shiftX by animateFloatAsState(
        targetValue = when {
            isActive && animationStyle == LyricsAnimationStyle.WAVE -> 8f
            distanceFromActive == 1 && animationStyle == LyricsAnimationStyle.WAVE -> 3f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "lyricWaveX",
    )
    val shiftY by animateFloatAsState(
        targetValue = if (isActive && animationStyle == LyricsAnimationStyle.KARAOKE) -4f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "lyricLiftY",
    )
    val rowAlpha by animateFloatAsState(
        targetValue = when {
            isActive -> 1f
            distanceFromActive == 1 -> 0.48f
            else -> 0.26f
        },
        animationSpec = tween(260),
        label = "lyricAlpha",
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isActive -> TextPrimary
            isFocused -> AccentRed
            else -> LyricInactive
        },
        animationSpec = tween(240),
        label = "lyricColor",
    )

    val sizeDelta = when (textSize) {
        LyricsTextSize.COMPACT -> -3f
        LyricsTextSize.NORMAL -> 0f
        LyricsTextSize.LARGE -> 4f
    }
    val activeSize = ((if (isFullscreen) 30f else 22f) + sizeDelta).sp
    val inactiveSize = ((if (isFullscreen) 24f else 18f) + sizeDelta).sp
    val lineH = ((if (isFullscreen) 38f else 28f) + sizeDelta * 1.2f).sp

    Text(
        text = line.text,
        style = MaterialTheme.typography.headlineMedium.copy(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = if (isActive) activeSize else inactiveSize,
            lineHeight = lineH,
        ),
        color = textColor,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = shiftX
                translationY = shiftY
                alpha = rowAlpha
            }
            .padding(vertical = 2.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onClick),
    )
}

private fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.lastIndex
    var best = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= positionMs + 140L) {
            best = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}
