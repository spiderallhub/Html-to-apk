package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.player.PlayerState
import com.example.remote.RemoteAction
import com.example.ui.RemoteUiState
import com.example.ui.theme.AccentRed
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TvRemoteDialog(
    remoteState: RemoteUiState,
    playerState: PlayerState,
    onDismiss: () -> Unit,
    onDisconnect: () -> Unit,
    onAction: (RemoteAction) -> Unit,
    onVoiceInput: (String) -> Unit,
    isCurrentDownloaded: Boolean = false,
    isCurrentDownloading: Boolean = false,
    onDownloadSong: (() -> Unit)? = null,
) {
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                onVoiceInput(spoken)
            }
        }
    }

    val dialogShape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 390.dp)
                .clip(dialogShape)
                .background(ObsidianSurface.copy(alpha = 0.94f))
                .background(liquidGlassFillBrush())
                .border(1.dp, liquidGlassBorderBrush(), dialogShape),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = remoteState.connectedDevice?.serviceName ?: "Kishanfy TV",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val trackTitle = playerState.currentSong?.title
                        if (!trackTitle.isNullOrBlank()) {
                            Text(
                                text = trackTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AccentRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("remote_disconnect_button"),
                        ) {
                            Text("Disconnect", color = AccentRed)
                        }
                        TvIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Close",
                            onClick = onDismiss,
                            size = 48.dp,
                            iconSize = 18.dp,
                            testTag = "remote_close_button",
                        )
                    }
                }

                // Liquid Glass Circular D-Pad
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(204.dp)
                        .clip(CircleShape)
                        .background(liquidGlassFillBrush())
                        .border(1.dp, liquidGlassBorderBrush(), CircleShape),
                ) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_arrow_up),
                        contentDescription = "Up",
                        onClick = { onAction(RemoteAction.DPAD_UP) },
                        size = 52.dp,
                        iconSize = 26.dp,
                        testTag = "remote_dpad_up",
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_arrow_down),
                        contentDescription = "Down",
                        onClick = { onAction(RemoteAction.DPAD_DOWN) },
                        size = 52.dp,
                        iconSize = 26.dp,
                        testTag = "remote_dpad_down",
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp),
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_arrow_left),
                        contentDescription = "Left",
                        onClick = { onAction(RemoteAction.DPAD_LEFT) },
                        size = 52.dp,
                        iconSize = 26.dp,
                        testTag = "remote_dpad_left",
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp),
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_arrow_right),
                        contentDescription = "Right",
                        onClick = { onAction(RemoteAction.DPAD_RIGHT) },
                        size = 52.dp,
                        iconSize = 26.dp,
                        testTag = "remote_dpad_right",
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp),
                    )

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(AccentRed, Color(0xFFD11630))),
                            )
                            .border(
                                1.dp,
                                Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.6f), AccentRed.copy(alpha = 0.5f)),
                                ),
                                CircleShape,
                            )
                            .testTag("remote_dpad_ok")
                            .clickable { onAction(RemoteAction.DPAD_OK) },
                    ) {
                        Text(
                            text = "OK",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                        )
                    }
                }

                // Navigation + Volume Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_cd),
                        onClick = { onAction(RemoteAction.NAV_BACK) },
                        size = 48.dp,
                        iconSize = 20.dp,
                        testTag = "remote_back_button",
                    )
                    TvIconButton(
                        icon = Icons.Rounded.Home,
                        contentDescription = stringResource(R.string.home_cd),
                        onClick = { onAction(RemoteAction.NAV_HOME) },
                        size = 48.dp,
                        iconSize = 20.dp,
                        testTag = "remote_home_button",
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_volume_down),
                        contentDescription = "Volume down",
                        onClick = { onAction(RemoteAction.VOL_DOWN) },
                        size = 48.dp,
                        iconSize = 20.dp,
                        testTag = "remote_vol_down",
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_volume_up),
                        contentDescription = "Volume up",
                        onClick = { onAction(RemoteAction.VOL_UP) },
                        size = 48.dp,
                        iconSize = 20.dp,
                        testTag = "remote_vol_up",
                    )
                }

                // Media Controls + Remote Mic + TV Download Row
                val dockShape = RoundedCornerShape(22.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(dockShape)
                        .background(liquidGlassFillBrush())
                        .border(1.dp, liquidGlassBorderBrush(), dockShape)
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_skip_previous),
                        contentDescription = stringResource(R.string.previous_cd),
                        onClick = { onAction(RemoteAction.PREVIOUS) },
                        size = 48.dp,
                        iconSize = 22.dp,
                        testTag = "remote_prev_button",
                    )
                    if (playerState.isPlaying) {
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_pause),
                            contentDescription = stringResource(R.string.pause_cd),
                            onClick = { onAction(RemoteAction.TOGGLE_PLAY_PAUSE) },
                            size = 56.dp,
                            iconSize = 26.dp,
                            isPrimary = true,
                            testTag = "remote_play_pause_button",
                        )
                    } else {
                        TvIconButton(
                            icon = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.play_cd),
                            onClick = { onAction(RemoteAction.TOGGLE_PLAY_PAUSE) },
                            size = 56.dp,
                            iconSize = 26.dp,
                            isPrimary = true,
                            testTag = "remote_play_pause_button",
                        )
                    }
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_skip_next),
                        contentDescription = stringResource(R.string.next_cd),
                        onClick = { onAction(RemoteAction.NEXT) },
                        size = 48.dp,
                        iconSize = 22.dp,
                        testTag = "remote_next_button",
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_mic),
                        contentDescription = stringResource(R.string.voice_search_cd),
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak song")
                            }
                            runCatching { voiceLauncher.launch(intent) }
                        },
                        size = 48.dp,
                        iconSize = 22.dp,
                        iconTint = AccentRed,
                        testTag = "remote_mic_button",
                    )
                    if (playerState.currentSong != null && onDownloadSong != null) {
                        if (isCurrentDownloading) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("remote_download_button"),
                            ) {
                                CircularProgressIndicator(
                                    color = AccentRed,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            TvIconButton(
                                painter = painterResource(
                                    if (isCurrentDownloaded) R.drawable.ic_download_done else R.drawable.ic_download,
                                ),
                                contentDescription = stringResource(
                                    if (isCurrentDownloaded) R.string.downloaded_cd else R.string.download_song_cd,
                                ),
                                onClick = onDownloadSong,
                                size = 48.dp,
                                iconSize = 22.dp,
                                iconTint = if (isCurrentDownloaded) AccentRed else TextPrimary,
                                testTag = "remote_download_button",
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }
}
