package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.remote.DiscoveredTvDevice
import com.example.ui.RemoteUiState
import com.example.ui.theme.AccentRed
import com.example.ui.theme.AccentRedSoft
import com.example.ui.theme.GlassWhiteLow
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CastDeviceDialog(
    remoteState: RemoteUiState,
    onDismiss: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (DiscoveredTvDevice) -> Unit,
    onConnectByIp: (String) -> Unit,
    onDisconnect: () -> Unit,
    onToggleHosting: (Boolean) -> Unit,
) {
    DisposableEffect(Unit) {
        onStartScan()
        onDispose { onStopScan() }
    }

    var ipInput by remember { mutableStateOf("") }
    val dialogShape = RoundedCornerShape(26.dp)

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clip(dialogShape)
                .background(ObsidianSurface.copy(alpha = 0.94f))
                .background(liquidGlassFillBrush())
                .border(1.dp, liquidGlassBorderBrush(), dialogShape),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                            painter = painterResource(R.drawable.ic_tv_connect),
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "TV Connect",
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
                        testTag = "cast_dialog_close",
                    )
                }

                val connected = remoteState.connectedDevice
                if (connected != null) {
                    val cardShape = RoundedCornerShape(18.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(liquidGlassFillBrush(isActiveTint = true))
                            .border(1.dp, liquidGlassBorderBrush(isHighlighted = true), cardShape),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = connected.serviceName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${connected.host}:${connected.port}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AccentRed,
                                )
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                border = BorderStroke(1.dp, AccentRed),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("disconnect_tv_button"),
                            ) {
                                Text("Disconnect", color = AccentRed)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (remoteState.isScanning) "Scanning Wi-Fi…" else "Nearby TVs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        if (remoteState.isScanning) {
                            CircularProgressIndicator(
                                color = AccentRed,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            TvIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Rescan",
                                onClick = onStartScan,
                                size = 48.dp,
                                iconSize = 18.dp,
                            )
                        }
                    }

                    if (remoteState.discoveredDevices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            remoteState.discoveredDevices.forEach { device ->
                                val itemShape = RoundedCornerShape(16.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(itemShape)
                                        .background(liquidGlassFillBrush())
                                        .border(1.dp, liquidGlassBorderBrush(), itemShape)
                                        .clickable { onConnectDevice(device) },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = device.serviceName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${device.host}:${device.port}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Connect",
                                            tint = AccentRed,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val fieldShape = RoundedCornerShape(14.dp)
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(fieldShape)
                                .background(GlassWhiteLow)
                                .border(1.dp, liquidGlassBorderBrush(), fieldShape)
                                .padding(horizontal = 12.dp),
                        ) {
                            if (ipInput.isEmpty()) {
                                Text(
                                    text = "192.168.x.x",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                            }
                            BasicTextField(
                                value = ipInput,
                                onValueChange = { ipInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                                cursorBrush = SolidColor(AccentRed),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onConnectByIp(ipInput) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manual_tv_ip_input"),
                            )
                        }
                        Button(
                            onClick = { onConnectByIp(ipInput) },
                            enabled = !remoteState.isConnecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentRed,
                                contentColor = TextPrimary,
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("manual_tv_connect_button"),
                        ) {
                            Text(if (remoteState.isConnecting) "…" else "Connect")
                        }
                    }
                }

                if (!remoteState.connectionError.isNullOrBlank()) {
                    Text(
                        text = remoteState.connectionError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AccentRedSoft,
                    )
                }

                if (remoteState.isHosting && remoteState.hostAddressLabel.isNotBlank()) {
                    Text(
                        text = "Receiver: ${remoteState.hostAddressLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                } else if (!remoteState.isTvDevice && connected == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "TV Receiver",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Switch(
                            checked = remoteState.isHosting,
                            onCheckedChange = onToggleHosting,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = AccentRed,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = ObsidianVoid,
                            ),
                        )
                    }
                }
            }
        }
    }
}
