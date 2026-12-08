package com.example.ui.components

import android.content.res.ColorStateList
import android.view.ContextThemeWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.DrawableCompat
import androidx.mediarouter.app.MediaRouteButton
import coil.compose.AsyncImage
import com.example.cast.GoogleCastUiState
import com.example.domain.model.TalatioConstants
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import com.google.android.gms.cast.framework.CastButtonFactory

@Composable
fun CastButtonContainer(
    modifier: Modifier = Modifier,
    iconTint: Color = Color.White,
    alwaysVisible: Boolean = true
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .minimumInteractiveComponentSize()
            .testTag("google_cast_route_button"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                val themedContext = ContextThemeWrapper(
                    ctx,
                    androidx.appcompat.R.style.Theme_AppCompat_NoActionBar
                )
                MediaRouteButton(themedContext).apply {
                    contentDescription = "Diffuser vers Chromecast ou Google TV"
                    setAlwaysVisible(alwaysVisible)
                    runCatching {
                        CastButtonFactory.setUpMediaRouteButton(themedContext, this)
                    }
                    runCatching {
                        val indicator = androidx.core.content.ContextCompat.getDrawable(
                            themedContext,
                            androidx.mediarouter.R.drawable.mr_button_dark
                        )?.mutate()
                        if (indicator != null) {
                            DrawableCompat.setTintList(
                                indicator,
                                ColorStateList.valueOf(iconTint.toArgb())
                            )
                            setRemoteIndicatorDrawable(indicator)
                        }
                    }
                }
            },
            update = { button ->
                button.setAlwaysVisible(alwaysVisible)
            },
            modifier = Modifier.size(40.dp)
        )
    }
}

@Composable
fun CastRemoteControlView(
    castState: GoogleCastUiState,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    activeScreenCount: Int = 1
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        TalatioColors.Background,
                        TalatioColors.Surface,
                        TalatioColors.Background
                    )
                )
            )
            .safeDrawingPadding()
            .padding(20.dp)
            .testTag("google_cast_remote_view"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = TalatioColors.SurfaceElevated,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    color = TalatioColors.GoldSubtle,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Écran actif $activeScreenCount/${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} • Chromecast / Google TV",
                        color = TalatioColors.GoldPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CastConnected,
                        contentDescription = null,
                        tint = TalatioColors.GoldPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (castState.isConnecting) {
                            "Connexion à ${castState.deviceName.ifBlank { "l'écran TV" }}…"
                        } else {
                            "Diffusion active sur ${castState.deviceName.ifBlank { "TV / Chromecast" }}"
                        },
                        color = TalatioColors.GoldPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!castState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = castState.errorMessage,
                        color = TalatioColors.CrimsonX,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (castState.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = castState.posterUrl,
                        contentDescription = castState.mediaTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }

                Text(
                    text = castState.mediaTitle.ifBlank { "TALATIO FILM" },
                    fontFamily = CinzelDisplayFont,
                    style = MaterialTheme.typography.titleLarge,
                    color = TalatioColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (castState.mediaDescription.isNotBlank()) {
                    Text(
                        text = castState.mediaDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = TalatioColors.TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (castState.isLiveStream) {
                    Surface(
                        color = TalatioColors.CrimsonX,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "EN DIRECT 24/7 • TV",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    val total = castState.durationMs.coerceAtLeast(1L)
                    val current = castState.positionMs.coerceIn(0L, total)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = current.toFloat() / total.toFloat(),
                            onValueChange = { fraction ->
                                onSeekTo((fraction * total).toLong())
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = TalatioColors.GoldPrimary,
                                activeTrackColor = TalatioColors.GoldPrimary,
                                inactiveTrackColor = TalatioColors.SurfaceBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_cast_position_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatCastDuration(current),
                                color = TalatioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = formatCastDuration(total),
                                color = TalatioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(TalatioColors.GoldPrimary)
                        .testTag("google_cast_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (castState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (castState.isPlaying) "Mettre en pause sur TV" else "Reprendre sur TV",
                        tint = TalatioColors.Background,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Button(
                    onClick = onDisconnect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TalatioColors.CrimsonX,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("google_cast_disconnect_button")
                ) {
                    Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Déconnecter et reprendre ici", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun formatCastDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s)
    else "%02d:%02d".format(m, s)
}
