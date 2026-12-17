package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.model.EqualizerPreset
import com.example.data.model.Song
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AppleCardElevated
import com.example.ui.theme.AppleHairlineDivider
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueAndToolsDialog(
    queue: List<Song>,
    currentIndex: Int,
    playbackSpeed: Float,
    sleepTimerRemainingMs: Long,
    sleepEndOfTrack: Boolean,
    eqPreset: EqualizerPreset,
    onDismiss: () -> Unit,
    onJumpToIndex: (Int) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit,
    onSetSleepEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onSelectEqPreset: (EqualizerPreset) -> Unit,
    onRemoveFromQueue: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearUpcoming: () -> Unit = {},
    onAddCurrentToPlaylist: (Song) -> Unit = {},
) {
    val dialogShape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = 600.dp)
                .clip(dialogShape)
                .background(Color(0xFF0E0E10))
                .border(0.5.dp, Color(0x28FFFFFF), dialogShape)
                .testTag("queue_tools_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_queue_music),
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "Playing Next",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                        )
                    }
                    TvIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close",
                        onClick = onDismiss,
                        size = 48.dp,
                        iconSize = 18.dp,
                        testTag = "queue_tools_close_button",
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "tools_speed") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianSurface)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Speed",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { speed ->
                                    val selected = kotlin.math.abs(playbackSpeed - speed) < 0.05f
                                    val chipShape = RoundedCornerShape(10.dp)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(chipShape)
                                            .background(if (selected) AccentRed else ObsidianElevated)
                                            .testTag("speed_chip_${speed}")
                                            .clickable { onSelectSpeed(speed) },
                                    ) {
                                        Text(
                                            text = "${speed}x",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            ),
                                            color = if (selected) TextPrimary else TextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "tools_timer") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianSurface)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val statusLabel = when {
                                sleepEndOfTrack -> "End"
                                sleepTimerRemainingMs > 0L -> formatTime(sleepTimerRemainingMs)
                                else -> "Off"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Sleep Timer",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextPrimary,
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sleepTimerRemainingMs > 0L || sleepEndOfTrack) AccentRed else TextMuted,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val offSelected = !sleepEndOfTrack && sleepTimerRemainingMs <= 0L
                                ToolPill(
                                    label = "Off",
                                    selected = offSelected,
                                    testTag = "timer_chip_off",
                                    onClick = onCancelSleepTimer,
                                )
                                listOf(15, 30, 45, 60).forEach { mins ->
                                    ToolPill(
                                        label = "${mins}m",
                                        selected = false,
                                        testTag = "timer_chip_${mins}m",
                                        onClick = { onSetSleepTimerMinutes(mins) },
                                    )
                                }
                                ToolPill(
                                    label = "Track End",
                                    selected = sleepEndOfTrack,
                                    testTag = "timer_chip_track_end",
                                    onClick = onSetSleepEndOfTrack,
                                )
                            }
                        }
                    }

                    item(key = "tools_eq") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianSurface)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Equalizer",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EqualizerPreset.entries.forEach { preset ->
                                    ToolPill(
                                        label = preset.label,
                                        selected = eqPreset == preset,
                                        testTag = "queue_eq_${preset.name}",
                                        onClick = { onSelectEqPreset(preset) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "queue_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Queue (${queue.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                queue.getOrNull(currentIndex)?.let { currentSong ->
                                    ToolPill(
                                        label = "+ Playlist",
                                        selected = false,
                                        testTag = "queue_add_to_playlist_button",
                                        onClick = { onAddCurrentToPlaylist(currentSong) },
                                    )
                                }
                                if (currentIndex in queue.indices && currentIndex < queue.lastIndex) {
                                    ToolPill(
                                        label = "Clear",
                                        selected = false,
                                        testTag = "queue_clear_upcoming_button",
                                        onClick = onClearUpcoming,
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(queue, key = { idx, item -> "q_${idx}_${item.id}" }) { idx, item ->
                        val isCurrent = idx == currentIndex
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) AccentRed.copy(alpha = 0.14f) else AppleCardElevated),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("queue_item_$idx")
                                    .clickable {
                                        onJumpToIndex(idx)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isCurrent) {
                                    AnimatedEqualizerBars(isPlaying = true)
                                } else {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = TextMuted,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        color = if (isCurrent) AccentRed else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = item.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!isCurrent) {
                                    if (idx > 0) {
                                        TvIconButton(
                                            painter = painterResource(R.drawable.ic_arrow_up),
                                            contentDescription = "Move up",
                                            onClick = { onMoveQueueItem(idx, idx - 1) },
                                            size = 48.dp,
                                            iconSize = 18.dp,
                                            iconTint = TextSecondary,
                                            useTranslucentSurface = false,
                                            testTag = "queue_move_up_$idx",
                                        )
                                    }
                                    if (idx < queue.lastIndex) {
                                        TvIconButton(
                                            painter = painterResource(R.drawable.ic_arrow_down),
                                            contentDescription = "Move down",
                                            onClick = { onMoveQueueItem(idx, idx + 1) },
                                            size = 48.dp,
                                            iconSize = 18.dp,
                                            iconTint = TextSecondary,
                                            useTranslucentSurface = false,
                                            testTag = "queue_move_down_$idx",
                                        )
                                    }
                                    TvIconButton(
                                        icon = Icons.Rounded.Close,
                                        contentDescription = "Remove from queue",
                                        onClick = { onRemoveFromQueue(idx) },
                                        size = 48.dp,
                                        iconSize = 18.dp,
                                        iconTint = TextMuted,
                                        useTranslucentSurface = false,
                                        testTag = "queue_remove_$idx",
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
}

@Composable
private fun ToolPill(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(48.dp)
            .clip(pillShape)
            .background(if (selected) AccentRed else ObsidianElevated)
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) TextPrimary else TextSecondary,
        )
    }
}
