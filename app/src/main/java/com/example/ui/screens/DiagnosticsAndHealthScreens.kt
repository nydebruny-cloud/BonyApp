package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppHealthSnapshot
import com.example.domain.model.DuplicateLevel
import com.example.domain.model.DuplicateLogEntry
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    logs: List<DuplicateLogEntry>,
    playlists: List<PlaylistSource>,
    statusMessage: String?,
    onRestorePlaylist: (String) -> Unit,
    onBack: () -> Unit
) {
    var selectedLevel by remember { mutableStateOf("ALL") }
    val mergedPlaylists = remember(playlists) {
        playlists.filter { PlaylistStates.isMerged(it.state) }
    }
    val filteredLogs = remember(logs, selectedLevel) {
        if (selectedLevel == "ALL") logs else logs.filter { it.level == selectedLevel }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = TalatioColors.TextPrimary
                )
            }
            Icon(Icons.Default.History, contentDescription = null, tint = TalatioColors.GoldPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.diagnostics_title),
                fontFamily = CinzelDisplayFont,
                style = MaterialTheme.typography.titleLarge,
                color = TalatioColors.GoldPrimary
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("diagnostics_list")
        ) {
            if (!statusMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = TalatioColors.SuccessSubtle,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TalatioColors.Success)
                    ) {
                        Text(statusMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagnosticFilterChip("Tout (${logs.size})", selectedLevel == "ALL") { selectedLevel = "ALL" }
                    DiagnosticFilterChip("Playlists URL", selectedLevel == DuplicateLevel.PLAYLIST_URL.name) {
                        selectedLevel = DuplicateLevel.PLAYLIST_URL.name
                    }
                    DiagnosticFilterChip("Hash Miroir", selectedLevel == DuplicateLevel.PLAYLIST_CONTENT_HASH.name) {
                        selectedLevel = DuplicateLevel.PLAYLIST_CONTENT_HASH.name
                    }
                    DiagnosticFilterChip("Inter-playlists", selectedLevel == DuplicateLevel.CHANNEL_CROSS_PLAYLIST.name) {
                        selectedLevel = DuplicateLevel.CHANNEL_CROSS_PLAYLIST.name
                    }
                    DiagnosticFilterChip("Intra-playlist", selectedLevel == DuplicateLevel.CHANNEL_INTRA_PLAYLIST.name) {
                        selectedLevel = DuplicateLevel.CHANNEL_INTRA_PLAYLIST.name
                    }
                }
            }

            if (mergedPlaylists.isNotEmpty()) {
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TalatioColors.AmberSecondary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Playlists fusionnées réversibles (${mergedPlaylists.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = TalatioColors.AmberSecondary
                            )
                            mergedPlaylists.forEach { pl ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, color = TalatioColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                        Text(pl.state, color = TalatioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = { onRestorePlaylist(pl.id) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TalatioColors.GoldPrimary,
                                            contentColor = TalatioColors.Background
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("restore_playlist_${pl.id}")
                                    ) {
                                        Icon(Icons.Default.Restore, contentDescription = stringResource(R.string.playlist_action_restore))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.playlist_action_restore))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.diagnostics_empty),
                            color = TalatioColors.TextMuted,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filteredLogs, key = { "${it.id}_${it.playlistId}_${it.timestampEpochMs}_${it.reason.hashCode()}" }) { log ->
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${log.level} • ${log.playlistId} → ${log.duplicateOf}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TalatioColors.GoldPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatTimestamp(log.timestampEpochMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TalatioColors.TextMuted
                                )
                            }
                            Text(log.reason, style = MaterialTheme.typography.bodyMedium, color = TalatioColors.TextPrimary)
                            if (log.restored) {
                                Text("Restaurée", style = MaterialTheme.typography.labelSmall, color = TalatioColors.Success)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppHealthScreen(
    snapshot: AppHealthSnapshot,
    onRefreshSnapshot: () -> Unit,
    onClearLogoCache: () -> Unit,
    onUpdateRefreshInterval: (Int) -> Unit,
    onUpdateMaxChannelsCap: (Int) -> Unit,
    onToggleCasting: (Boolean) -> Unit,
    onRefreshPlaylist: (String) -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { onRefreshSnapshot() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = TalatioColors.TextPrimary
                    )
                }
                Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = TalatioColors.GoldPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.health_title),
                    fontFamily = CinzelDisplayFont,
                    style = MaterialTheme.typography.titleLarge,
                    color = TalatioColors.GoldPrimary
                )
            }
            IconButton(
                onClick = onRefreshSnapshot,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Actualiser les mesures", tint = TalatioColors.GoldPrimary)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("health_screen_list")
        ) {
            // Mémoire & Cache Logos
            item {
                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = TalatioColors.GoldPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.health_memory_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = TalatioColors.TextPrimary
                            )
                        }
                        val memRatio = if (snapshot.jvmMaxMb > 0) {
                            (snapshot.jvmUsedMb.toFloat() / snapshot.jvmMaxMb.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { memRatio },
                            color = TalatioColors.GoldPrimary,
                            trackColor = TalatioColors.SurfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${snapshot.jvmUsedMb} Mo / ${snapshot.jvmMaxMb} Mo RAM • Chaînes actives : ${snapshot.totalChannelCount}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TalatioColors.TextMuted
                        )
                        Text(
                            text = "${stringResource(R.string.health_cache_label)} : %.1f Mo disque / %.1f Mo RAM (budget %d Mo)".format(
                                snapshot.imageDiskCacheMb,
                                snapshot.imageMemoryCacheMb,
                                snapshot.logoCacheBudgetMb
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TalatioColors.TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${stringResource(R.string.health_dead_channels)} : ${snapshot.deadChannelCount}",
                                color = if (snapshot.deadChannelCount > 0) TalatioColors.AmberSecondary else TalatioColors.Success,
                                style = MaterialTheme.typography.labelLarge
                            )
                            OutlinedButton(
                                onClick = onClearLogoCache,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("health_clear_cache_button")
                            ) {
                                Icon(Icons.Default.CleaningServices, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.health_clear_cache), color = TalatioColors.GoldPrimary)
                            }
                        }
                    }
                }
            }

            // Paramètres Casting, Cadence 6h et Plafond 10 000 chaînes
            item {
                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Cast, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(stringResource(R.string.health_cast_toggle), color = TalatioColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (snapshot.castingEnabled) "DLNA / UPnP actif sur Wi-Fi" else "Désactivé",
                                        color = if (snapshot.castingEnabled) TalatioColors.Success else TalatioColors.TextMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            Switch(
                                checked = snapshot.castingEnabled,
                                onCheckedChange = onToggleCasting,
                                colors = SwitchDefaults.colors(checkedThumbColor = TalatioColors.GoldPrimary),
                                modifier = Modifier.testTag("health_cast_toggle")
                            )
                        }

                        Text(stringResource(R.string.health_refresh_cadence), style = MaterialTheme.typography.labelLarge, color = TalatioColors.GoldPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 6, 12, 24).forEach { hrs ->
                                DiagnosticFilterChip("${hrs}h", snapshot.refreshIntervalHours == hrs) {
                                    onUpdateRefreshInterval(hrs)
                                }
                            }
                        }

                        Text(stringResource(R.string.health_channel_cap), style = MaterialTheme.typography.labelLarge, color = TalatioColors.GoldPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2000, 5000, 10000, 20000).forEach { cap ->
                                DiagnosticFilterChip("$cap", snapshot.maxChannelsCap == cap) {
                                    onUpdateMaxChannelsCap(cap)
                                }
                            }
                        }
                    }
                }
            }

            // État détaillé & dernière erreur par playlist
            items(snapshot.playlists, key = { it.sourceKey }) { pl ->
                val isBreakerOpen = pl.consecutiveFailures >= 3 && pl.circuitBreakerUntilMs > System.currentTimeMillis()
                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isBreakerOpen || !pl.lastError.isNullOrBlank()) TalatioColors.CrimsonX.copy(alpha = 0.5f)
                        else TalatioColors.SurfaceBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${pl.name} (${pl.category})", color = TalatioColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "État : ${pl.state} • ${pl.channelCount} flux • Échecs : ${pl.consecutiveFailures}",
                                color = TalatioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                            if (!pl.lastError.isNullOrBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = TalatioColors.CrimsonX, modifier = Modifier.height(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(pl.lastError, color = TalatioColors.CrimsonX, style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                Text(pl.lastSyncStatus, color = TalatioColors.Success, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        IconButton(
                            onClick = { onRefreshPlaylist(pl.sourceKey) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Relancer ${pl.name}", tint = TalatioColors.GoldPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) }
    )
}

private fun formatTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(epochMs))
}
