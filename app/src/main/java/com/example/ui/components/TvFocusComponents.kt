package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.Song
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AmbientPalette
import com.example.ui.theme.FocusRingPrimary
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Clean Apple-style subtle specular rim (visible primarily on focused/highlighted controls).
 */
fun liquidGlassBorderBrush(isHighlighted: Boolean = false): Brush {
    return if (isHighlighted) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.35f),
                AccentRed.copy(alpha = 0.78f),
                Color.White.copy(alpha = 0.16f),
            ),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0x1EFFFFFF),
                Color(0x10FFFFFF),
            ),
        )
    }
}

/**
 * Apple System Dark translucent fill brush without heavy borders or gaudy glow.
 */
fun liquidGlassFillBrush(isHighlighted: Boolean = false, isActiveTint: Boolean = false): Brush {
    return when {
        isActiveTint -> Brush.verticalGradient(
            colors = listOf(
                AccentRed.copy(alpha = 0.20f),
                Color(0xE01C1C1E),
            ),
        )
        isHighlighted -> Brush.verticalGradient(
            colors = listOf(
                Color(0xEE2C2C2E),
                Color(0xF51C1C1E),
            ),
        )
        else -> Brush.verticalGradient(
            colors = listOf(
                Color(0xEB1C1C1E),
                Color(0xF2141416),
            ),
        )
    }
}

/**
 * True OLED black on browse tabs, and dynamic Apple Music mesh artwork gradient on Now Playing.
 */
@Composable
fun AmbientBackground(
    palette: AmbientPalette,
    showMeshGradient: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val primaryColor by animateColorAsState(
        targetValue = palette.primary,
        animationSpec = tween(durationMillis = 1000),
        label = "ambientPrimary",
    )
    val secondaryColor by animateColorAsState(
        targetValue = palette.secondary,
        animationSpec = tween(durationMillis = 1000),
        label = "ambientSecondary",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "ambientDrift")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "driftProgress",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = ObsidianVoid)

        if (!showMeshGradient) return@Canvas

        val orb1Center = Offset(
            x = size.width * (0.24f + 0.16f * drift),
            y = size.height * (0.20f + 0.10f * (1f - drift)),
        )
        val orb1Radius = size.maxDimension * 0.72f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = 0.72f), Color.Transparent),
                center = orb1Center,
                radius = orb1Radius,
            ),
            radius = orb1Radius,
            center = orb1Center,
        )

        val orb2Center = Offset(
            x = size.width * (0.78f - 0.16f * drift),
            y = size.height * (0.74f - 0.10f * drift),
        )
        val orb2Radius = size.maxDimension * 0.68f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.68f), Color.Transparent),
                center = orb2Center,
                radius = orb2Radius,
            ),
            radius = orb2Radius,
            center = orb2Center,
        )

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x28000000),
                    Color(0x54000000),
                    Color(0x96000000),
                ),
            ),
        )
    }
}

/**
 * Animated 3-bar audio equalizer wave shown for active playing tracks (Apple Music style).
 */
@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barColor: Color = AccentRed,
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val bar1Anim by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "eqBar1",
    )
    val bar2Anim by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.32f,
        animationSpec = infiniteRepeatable(tween(540), RepeatMode.Reverse),
        label = "eqBar2",
    )
    val bar3Anim by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
        label = "eqBar3",
    )

    val h1 by animateFloatAsState(
        targetValue = if (isPlaying) bar1Anim else 0.32f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "h1",
    )
    val h2 by animateFloatAsState(
        targetValue = if (isPlaying) bar2Anim else 0.46f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "h2",
    )
    val h3 by animateFloatAsState(
        targetValue = if (isPlaying) bar3Anim else 0.28f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "h3",
    )

    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(h1, h2, h3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((14f * frac).dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor),
            )
        }
    }
}

/**
 * Authentic Apple Music frameless artwork card: rounded 10dp square art, clean title & subtitle,
 * zero heavy bordered box clutter.
 */
@Composable
fun TvSongCard(
    song: Song,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 152.dp,
    testTag: String = "song_card_${song.id}",
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.96f
            isFocused -> 1.04f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "cardScale",
    )
    val artShape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier
            .width(cardWidth)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag(testTag)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(interactionSource = interactionSource)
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
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        var useFallbackArt by remember(song.id, song.highResArtworkUrl) { mutableStateOf(false) }
        val modelUrl = if (useFallbackArt && song.artworkUrl.isNotBlank()) {
            song.artworkUrl
        } else {
            song.highResArtworkUrl.ifBlank { song.artworkUrl }
        }
        val context = LocalContext.current
        val imageRequest = remember(modelUrl) {
            ImageRequest.Builder(context)
                .data(modelUrl)
                .size(280)
                .crossfade(false)
                .build()
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(elevation = if (isFocused) 12.dp else 4.dp, shape = artShape)
                .clip(artShape)
                .background(ObsidianSurface)
                .then(
                    if (isFocused) {
                        Modifier.border(2.dp, AccentRed, artShape)
                    } else {
                        Modifier.border(0.5.dp, Color(0x18FFFFFF), artShape)
                    },
                ),
        ) {
            AsyncImage(
                model = imageRequest,
                imageLoader = imageLoader,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                onError = {
                    if (!useFallbackArt && song.artworkUrl.isNotBlank() && song.artworkUrl != modelUrl) {
                        useFallbackArt = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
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
            color = if (isFocused) AccentRed else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TvIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    isPrimary: Boolean = false,
    iconTint: Color? = null,
    useTranslucentSurface: Boolean = true,
    testTag: String = "",
) {
    TvIconButtonShell(
        onClick = onClick,
        modifier = modifier,
        size = size,
        isPrimary = isPrimary,
        iconTint = iconTint,
        useTranslucentSurface = useTranslucentSurface,
        testTag = testTag,
    ) { tint ->
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun TvIconButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    isPrimary: Boolean = false,
    iconTint: Color? = null,
    useTranslucentSurface: Boolean = true,
    testTag: String = "",
) {
    TvIconButtonShell(
        onClick = onClick,
        modifier = modifier,
        size = size,
        isPrimary = isPrimary,
        iconTint = iconTint,
        useTranslucentSurface = useTranslucentSurface,
        testTag = testTag,
    ) { tint ->
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun TvIconButtonShell(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    isPrimary: Boolean = false,
    iconTint: Color? = null,
    useTranslucentSurface: Boolean = true,
    testTag: String = "",
    iconContent: @Composable (Color) -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.86f
            isFocused -> 1.10f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMedium),
        label = "btnScale",
    )

    val bgColor = when {
        isPrimary -> AccentRed
        isFocused -> Color(0x36FFFFFF)
        useTranslucentSurface -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }
    val contentTint = iconTint ?: TextPrimary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier)
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (isFocused) {
                    Modifier.border(1.5.dp, AccentRed, CircleShape)
                } else {
                    Modifier
                },
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(interactionSource = interactionSource)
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
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        iconContent(contentTint)
    }
}

@Composable
fun TvGlassPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(999.dp),
    isActive: Boolean = false,
    testTag: String = "",
    content: @Composable () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.95f
            isFocused -> 1.03f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "pillScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier)
            .clip(shape)
            .background(
                when {
                    isActive -> AccentRed.copy(alpha = 0.18f)
                    isFocused -> ObsidianElevated
                    else -> ObsidianSurface
                },
            )
            .border(
                width = if (isFocused || isActive) 1.dp else 0.5.dp,
                color = if (isFocused || isActive) AccentRed.copy(alpha = 0.7f) else Color(0x26FFFFFF),
                shape = shape,
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(interactionSource = interactionSource)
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
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        content()
    }
}

/**
 * Authentic Apple Music Scrubber Bar: thickens dynamically when dragged/focused, translucent track,
 * crisp white active fill (no bulky knob unless interacting).
 */
@Composable
fun TvSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (durationMs <= 0L) 0f else (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val interactionSource = remember { MutableInteractionSource() }
    val trackHeight by animateDpAsState(
        targetValue = if (isFocused || isDragging) 8.dp else 4.5.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "seekTrackHeight",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .testTag("seekbar_track")
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (isFocused) {
                        Modifier.border(1.dp, FocusRingPrimary, RoundedCornerShape(14.dp))
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 2.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .focusable(interactionSource = interactionSource)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionRight -> {
                                onSeekBy(5_000L)
                                true
                            }
                            Key.DirectionLeft -> {
                                onSeekBy(-5_000L)
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        if (size.width > 0) {
                            val newFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onSeekTo((newFrac * safeDuration).toLong())
                        }
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            if (size.width > 0) {
                                val newFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeekTo((newFrac * safeDuration).toLong())
                            }
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x38FFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isFocused || isDragging) Color.White else Color(0xCCFFFFFF)),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTime(positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = if (isDragging) TextPrimary else TextSecondary,
            )
            Text(
                text = "Lossless",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextSecondary.copy(alpha = 0.72f),
            )
            Text(
                text = if (durationMs > 0L) "-${formatTime((durationMs - positionMs).coerceAtLeast(0L))}" else "0:00",
                style = MaterialTheme.typography.labelMedium,
                color = if (isDragging) TextPrimary else TextSecondary,
            )
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
