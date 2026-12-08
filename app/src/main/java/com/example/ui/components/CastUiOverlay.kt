package com.example.ui.components

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.CastSessionState
import com.example.domain.model.DlnaDevice
import com.example.domain.model.TalatioConstants
import com.example.ui.theme.TalatioColors

@Composable
fun DlnaCastPickerDialog(
    castState: CastSessionState,
    mediaTitle: String,
    onRequestPermission: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onSelectDevice: (DlnaDevice) -> Unit,
    onDismiss: () -> Unit,
    activeScreenCount: Int = 1
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TalatioColors.SurfaceElevated,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.cast_picker_title),
                    color = TalatioColors.GoldPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onRefreshDiscovery,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cast_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualiser les TV", tint = TalatioColors.GoldPrimary)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Programme : $mediaTitle",
                    color = TalatioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Google Cast / Chromecast",
                                color = TalatioColors.GoldPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Écrans actifs : $activeScreenCount/${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} (Chromecast, TV)",
                                color = TalatioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        CastButtonContainer(
                            iconTint = TalatioColors.GoldPrimary,
                            alwaysVisible = true
                        )
                    }
                }

                when (castState) {
                    is CastSessionState.Disabled -> {
                        Text(stringResource(R.string.cast_disabled_notice), color = TalatioColors.AmberSecondary)
                    }

                    is CastSessionState.PermissionRequired -> {
                        Text(stringResource(R.string.cast_permission_required), color = TalatioColors.TextPrimary)
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TalatioColors.GoldPrimary,
                                contentColor = TalatioColors.Background
                            ),
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.cast_grant_permission), fontWeight = FontWeight.Bold)
                        }
                    }

                    is CastSessionState.WifiUnavailable -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.WifiOff, contentDescription = null, tint = TalatioColors.CrimsonX)
                            Text(stringResource(R.string.cast_wifi_required), color = TalatioColors.TextPrimary)
                        }
                    }

                    is CastSessionState.Discovering, is CastSessionState.Connecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(color = TalatioColors.GoldPrimary, modifier = Modifier.size(22.dp))
                            Text(
                                text = if (castState is CastSessionState.Connecting) {
                                    "Connexion à ${castState.device.friendlyName}…"
                                } else {
                                    stringResource(R.string.cast_discovering)
                                },
                                color = TalatioColors.TextPrimary
                            )
                        }
                    }

                    is CastSessionState.DevicesReady -> {
                        if (castState.devices.isEmpty()) {
                            Text(
                                text = castState.lastMessage ?: "Aucune TV/Box DLNA détectée sur le Wi-Fi.",
                                color = TalatioColors.TextMuted
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ScreenShare, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.cast_screen_mirroring), color = TalatioColors.GoldPrimary)
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.height(220.dp)
                            ) {
                                items(castState.devices, key = { it.udn }) { device ->
                                    Surface(
                                        color = TalatioColors.Surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .clickable { onSelectDevice(device) }
                                            .testTag("cast_device_${device.udn}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Default.Tv, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(device.friendlyName, color = TalatioColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    text = "${device.manufacturer} • ${device.modelName}" +
                                                        if (device.supportsDial) " • DIAL" else " • DLNA",
                                                    color = TalatioColors.TextMuted,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is CastSessionState.DrmOrCodecUnsupported -> {
                        Text(castState.reason, color = TalatioColors.AmberSecondary)
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TalatioColors.GoldPrimary,
                                contentColor = TalatioColors.Background
                            ),
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ScreenShare, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.cast_screen_mirroring), fontWeight = FontWeight.Bold)
                        }
                    }

                    is CastSessionState.ErrorFallback -> {
                        Text(castState.message, color = TalatioColors.CrimsonX)
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Fermer", color = TalatioColors.GoldPrimary)
            }
        }
    )
}

@Composable
fun CastMiniRemoteOverlay(
    castingState: CastSessionState.Casting,
    onTogglePlayPause: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onStopAndReturnLocal: () -> Unit,
    modifier: Modifier = Modifier,
    activeScreenCount: Int = 1
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TalatioColors.Background.copy(alpha = 0.94f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = TalatioColors.Surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cast_mini_remote")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CastConnected,
                    contentDescription = "Diffusion DLNA active",
                    tint = TalatioColors.GoldPrimary,
                    modifier = Modifier.size(44.dp)
                )
                Surface(
                    color = TalatioColors.GoldSubtle,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "Écran actif $activeScreenCount/${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TalatioColors.GoldPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "Diffusion sur ${castingState.device.friendlyName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = TalatioColors.GoldPrimary
                )
                Text(
                    text = castingState.mediaTitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TalatioColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(TalatioColors.GoldPrimary)
                            .testTag("cast_remote_play_pause")
                    ) {
                        Icon(
                            imageVector = if (castingState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (castingState.isPlaying) "Pause sur TV" else "Lecture sur TV",
                            tint = TalatioColors.Background
                        )
                    }
                    IconButton(
                        onClick = onStopAndReturnLocal,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(TalatioColors.CrimsonX)
                            .testTag("cast_remote_stop")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Arrêter la diffusion",
                            tint = Color.White
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Volume TV", tint = TalatioColors.GoldPrimary)
                    Slider(
                        value = castingState.volumePercent / 100f,
                        onValueChange = { frac -> onVolumeChange((frac * 100).toInt()) },
                        colors = SliderDefaults.colors(
                            thumbColor = TalatioColors.GoldPrimary,
                            activeTrackColor = TalatioColors.GoldPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text("${castingState.volumePercent}%", color = TalatioColors.TextMuted, style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onStopAndReturnLocal,
                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                ) {
                    Text(stringResource(R.string.cast_return_local), color = TalatioColors.GoldPrimary)
                }
            }
        }
    }
}
