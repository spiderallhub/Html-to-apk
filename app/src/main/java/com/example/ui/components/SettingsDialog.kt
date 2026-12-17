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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.data.model.AppSettingsState
import com.example.data.model.DownloadStorageType
import com.example.data.model.EqualizerPreset
import com.example.data.model.LyricsAnimationStyle
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsTextSize
import com.example.data.model.StorageVolumeOption
import com.example.data.repository.SongDownloader
import com.example.ui.RemoteUiState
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
fun SettingsDialog(
    settings: AppSettingsState,
    storageVolumes: List<StorageVolumeOption>,
    downloadedCount: Int,
    downloadedTotalBytes: Long,
    remoteState: RemoteUiState,
    onDismiss: () -> Unit,
    onSelectStorageType: (DownloadStorageType) -> Unit,
    onPickCustomFolder: () -> Unit,
    onSelectQuality: (Int) -> Unit,
    onToggleAutoLyrics: (Boolean) -> Unit,
    onSelectEqPreset: (EqualizerPreset) -> Unit,
    onOpenPhoneConnect: () -> Unit,
    onOpenDownloadsTab: () -> Unit,
    playbackSpeed: Float = 1.0f,
    cacheBytes: Long = 0L,
    onSelectPlaybackSpeed: (Float) -> Unit = {},
    onSelectCrossfadeSeconds: (Int) -> Unit = {},
    onSelectBassBoost: (Int) -> Unit = {},
    onToggleLoudness: (Boolean) -> Unit = {},
    onToggleAutoPlayQueue: (Boolean) -> Unit = {},
    onToggleOfficialVideoOnly: (Boolean) -> Unit = {},
    onSelectLyricsFont: (LyricsFontStyle) -> Unit = {},
    onSelectLyricsAnimation: (LyricsAnimationStyle) -> Unit = {},
    onSelectLyricsTextSize: (LyricsTextSize) -> Unit = {},
    onClearCache: () -> Unit = {},
    userDisplayName: String = "",
    userEmail: String = "",
    isAdmin: Boolean = false,
    isGuest: Boolean = false,
    onOpenAdminDashboard: () -> Unit = {},
    onSignIn: () -> Unit = {},
    onSignOut: () -> Unit = {},
) {
    val dialogShape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = 660.dp)
                .clip(dialogShape)
                .background(Color(0xFF0E0E10))
                .border(0.5.dp, Color(0x28FFFFFF), dialogShape)
                .testTag("settings_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    TvIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close",
                        onClick = onDismiss,
                        size = 48.dp,
                        iconSize = 18.dp,
                        testTag = "settings_close_button",
                    )
                }

                // Account Group (Apple Inset Grouped Style — supports Guest & Signed-in Google users)
                if (isGuest || userDisplayName.isNotBlank() || userEmail.isNotBlank()) {
                    AppleInsetGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (isGuest) ObsidianElevated else AccentRed.copy(alpha = 0.2f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "Account",
                                    tint = if (isGuest) TextSecondary else AccentRed,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isGuest) "Guest Listener" else userDisplayName.ifBlank { "Kishanfy Listener" },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isGuest) "Sign in for cloud library & sync" else userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isGuest) {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onSignIn()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = TextPrimary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_guest_sign_in_button"),
                                ) {
                                    Text("Sign In", fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onSignOut()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_sign_out_button"),
                                ) {
                                    Text("Sign Out", color = AccentRed, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Admin + TV Connect Group
                val isConnected = remoteState.connectedDevice != null
                AppleInsetGroup {
                    if (isAdmin) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_admin_dashboard_button")
                                .clickable {
                                    onDismiss()
                                    onOpenAdminDashboard()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentRed),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Admin Dashboard",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Admin Dashboard",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Catalog, artists, albums & stats",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("›", style = MaterialTheme.typography.titleLarge, color = TextMuted)
                        }
                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp, modifier = Modifier.padding(start = 60.dp))
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_tv_connect_button")
                            .clickable {
                                onDismiss()
                                onOpenPhoneConnect()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isConnected) AccentRed else ObsidianElevated),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isConnected) R.drawable.ic_remote else R.drawable.ic_tv_connect,
                                ),
                                contentDescription = "TV Connect",
                                tint = if (isConnected) TextPrimary else AccentRed,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isConnected -> remoteState.connectedDevice?.serviceName ?: "Connected TV"
                                    remoteState.isHosting -> "TV Active (${remoteState.hostAddressLabel})"
                                    else -> "TV Connect"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isConnected) "Remote Active" else "Cast & remote over Wi-Fi",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (isConnected) "Open" else "Connect",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = AccentRed,
                        )
                    }
                }

                // Playback Section
                AppleSectionLabel("PLAYBACK")
                AppleInsetGroup(paddingValues = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Speed", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0.75f to "0.75x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x").forEach { (speedVal, label) ->
                                val selected = kotlin.math.abs(playbackSpeed - speedVal) < 0.05f
                                SettingsChip(
                                    label = label,
                                    selected = selected,
                                    testTag = "settings_speed_${label}",
                                    onClick = { onSelectPlaybackSpeed(speedVal) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        Text("Crossfade", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0 to "Off", 3 to "3s", 6 to "6s", 10 to "10s").forEach { (sec, label) ->
                                SettingsChip(
                                    label = label,
                                    selected = settings.crossfadeSeconds == sec,
                                    testTag = "settings_crossfade_$sec",
                                    onClick = { onSelectCrossfadeSeconds(sec) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                        SettingsToggleRow(
                            label = "Auto-Play",
                            checked = settings.autoPlayQueue,
                            testTag = "settings_autoplay_switch",
                            onCheckedChange = onToggleAutoPlayQueue,
                        )
                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                        SettingsToggleRow(
                            label = "Official Music Videos Only",
                            checked = settings.officialVideoOnly,
                            testTag = "settings_official_video_switch",
                            onCheckedChange = onToggleOfficialVideoOnly,
                        )
                    }
                }

                // Audio & EQ Section
                AppleSectionLabel("AUDIO & EQUALIZER")
                AppleInsetGroup(paddingValues = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("EQ Preset", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EqualizerPreset.entries.forEach { preset ->
                                SettingsPill(
                                    label = preset.label,
                                    selected = settings.eqPreset == preset,
                                    testTag = "eq_preset_${preset.name}",
                                    onClick = { onSelectEqPreset(preset) },
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        Text("Bass Boost", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0 to "Off", 350 to "Low", 650 to "Med", 950 to "Max").forEach { (strength, label) ->
                                SettingsChip(
                                    label = label,
                                    selected = settings.bassBoostStrength == strength,
                                    testTag = "settings_bass_$strength",
                                    onClick = { onSelectBassBoost(strength) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)
                        SettingsToggleRow(
                            label = "Sound Check (Loudness)",
                            checked = settings.loudnessEnhancerEnabled,
                            testTag = "settings_loudness_switch",
                            onCheckedChange = onToggleLoudness,
                        )
                    }
                }

                // Sing Lyrics Styling Section
                AppleSectionLabel("LYRICS DISPLAY")
                AppleInsetGroup(paddingValues = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Font", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LyricsFontStyle.entries.forEach { font ->
                                SettingsPill(
                                    label = font.label,
                                    selected = settings.lyricsFontStyle == font,
                                    testTag = "lyrics_font_${font.name}",
                                    onClick = { onSelectLyricsFont(font) },
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        Text("Animation", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LyricsAnimationStyle.entries.forEach { anim ->
                                SettingsChip(
                                    label = anim.label,
                                    selected = settings.lyricsAnimationStyle == anim,
                                    testTag = "lyrics_anim_${anim.name}",
                                    onClick = { onSelectLyricsAnimation(anim) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        Text("Text Size", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LyricsTextSize.entries.forEach { sz ->
                                SettingsChip(
                                    label = sz.label,
                                    selected = settings.lyricsTextSize == sz,
                                    testTag = "lyrics_size_${sz.name}",
                                    onClick = { onSelectLyricsTextSize(sz) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Downloads & Storage Section
                AppleSectionLabel("DOWNLOADS & STORAGE")
                AppleInsetGroup(paddingValues = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Audio Quality", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(320 to "320 kbps", 160 to "160 kbps", 96 to "96 kbps").forEach { (kbps, label) ->
                                SettingsChip(
                                    label = label,
                                    selected = settings.downloadQualityKbps == kbps,
                                    testTag = "quality_$kbps",
                                    onClick = { onSelectQuality(kbps) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        SettingsToggleRow(
                            label = "Auto-Save Lyrics Offline",
                            checked = settings.autoDownloadLyrics,
                            testTag = "auto_download_lyrics_switch",
                            onCheckedChange = onToggleAutoLyrics,
                        )

                        HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp)

                        Text("Download Location", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        storageVolumes.forEach { option ->
                            val isSelected = settings.storageType == option.type
                            val iconRes = when (option.type) {
                                DownloadStorageType.INTERNAL -> R.drawable.ic_storage
                                DownloadStorageType.SD_CARD -> R.drawable.ic_sd_card
                                DownloadStorageType.CUSTOM_FOLDER -> R.drawable.ic_folder
                            }
                            val testTag = when (option.type) {
                                DownloadStorageType.INTERNAL -> "storage_option_internal"
                                DownloadStorageType.SD_CARD -> "storage_option_sd_card"
                                DownloadStorageType.CUSTOM_FOLDER -> "storage_option_custom_folder"
                            }
                            val canSelectDirectly = option.available || option.type == DownloadStorageType.CUSTOM_FOLDER
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) AccentRed.copy(alpha = 0.14f) else ObsidianElevated)
                                    .testTag(testTag)
                                    .clickable(enabled = canSelectDirectly) {
                                        if (option.type == DownloadStorageType.CUSTOM_FOLDER && !option.available) {
                                            onPickCustomFolder()
                                        } else {
                                            onSelectStorageType(option.type)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = option.label,
                                    tint = if (isSelected) AccentRed else if (canSelectDirectly) TextSecondary else TextMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (canSelectDirectly) TextPrimary else TextMuted,
                                    )
                                    val sub = buildString {
                                        append(option.pathLabel)
                                        if (option.freeBytes > 0L) {
                                            append(" • ")
                                            append(SongDownloader.formatBytes(option.freeBytes))
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = AccentRed,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onPickCustomFolder,
                            colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_custom_folder_button"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = null,
                                tint = AccentRed,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Choose Custom Folder", color = AccentRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Cache & Offline Library Group
                AppleInsetGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Audio Cache", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                text = SongDownloader.formatBytes(cacheBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Button(
                            onClick = onClearCache,
                            colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated, contentColor = AccentRed),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_clear_cache_button"),
                        ) {
                            Text("Clear", color = AccentRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    HorizontalDivider(color = AppleHairlineDivider, thickness = 0.5.dp, modifier = Modifier.padding(start = 14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$downloadedCount Downloaded Songs",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = SongDownloader.formatBytes(downloadedTotalBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenDownloadsTab()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentRed,
                                contentColor = TextPrimary,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_open_downloads_button"),
                        ) {
                            Text("View", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = TextSecondary,
        modifier = Modifier.padding(start = 6.dp),
    )
}

@Composable
private fun AppleInsetGroup(
    paddingValues: androidx.compose.ui.unit.Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianSurface)
            .padding(paddingValues),
    ) {
        content()
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextPrimary,
                checkedTrackColor = AccentRed,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianElevated,
            ),
        )
    }
}

@Composable
private fun SettingsChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chipShape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clip(chipShape)
            .background(if (selected) AccentRed else ObsidianElevated)
            .testTag(testTag)
            .clickable(onClick = onClick),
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
private fun SettingsPill(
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
            maxLines = 1,
        )
    }
}
