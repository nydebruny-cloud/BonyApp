package com.example.ui.screens

import android.Manifest
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.TalatioApplication
import com.example.cast.GoogleCastUiState
import com.example.domain.model.CastSessionState
import com.example.domain.model.DlnaDevice
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.VideoItem
import com.example.player.SubtitleOption
import com.example.player.TalatioPlayerFactory
import com.example.player.VideoQualityOption
import com.example.player.WindowSecurityHelper
import com.example.player.findActivity
import com.example.ui.components.CastButtonContainer
import com.example.ui.components.CastMiniRemoteOverlay
import com.example.ui.components.CastRemoteControlView
import com.example.ui.components.DlnaCastPickerDialog
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import com.example.ui.viewmodel.PlayerUiState
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    videoId: String,
    uiState: PlayerUiState,
    selectedQuality: VideoQualityOption,
    selectedSubtitle: SubtitleOption,
    playbackSpeed: Float,
    isLocked: Boolean,
    isInPictureInPicture: Boolean,
    castState: CastSessionState = CastSessionState.Idle,
    googleCastState: GoogleCastUiState = GoogleCastUiState(),
    castingEnabled: Boolean = true,
    activeSessionsCount: Int = 1,
    castQuotaError: String? = null,
    onDismissCastQuotaError: () -> Unit = {},
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onLoadVideo: (String) -> Unit,
    onPersistProgress: (videoId: String, posMs: Long, durMs: Long) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onSelectSubtitle: (SubtitleOption) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleLock: () -> Unit,
    onAttachLocalPlayerForCast: (ExoPlayer, VideoItem, StreamPlaybackInfo) -> Unit = { _, _, _ -> },
    onDetachLocalPlayerForCast: (ExoPlayer) -> Unit = {},
    onToggleGoogleCastPlayPause: () -> Unit = {},
    onSeekGoogleCast: (Long) -> Unit = {},
    onDisconnectGoogleCast: () -> Unit = {},
    onOpenCastPicker: () -> Unit = {},
    onSelectCastDevice: (DlnaDevice, Long) -> Unit = { _, _ -> },
    onToggleCastPlayPause: () -> Unit = {},
    onSetCastVolume: (Int) -> Unit = {},
    onStopCasting: () -> Unit = {},
    onDismissCastDialog: () -> Unit = {},
    onOpenPricing: () -> Unit,
    onOpenLogin: () -> Unit,
    onPlayNextVideo: (VideoItem) -> Unit,
    onPlayerActiveChanged: (Boolean) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    LaunchedEffect(videoId) {
        onLoadVideo(videoId)
    }

    // Enable FLAG_SECURE while player screen is active and notify PiP eligibility
    DisposableEffect(activity) {
        WindowSecurityHelper.setFlagSecure(activity, true)
        onPlayerActiveChanged(true)
        onDispose {
            WindowSecurityHelper.setFlagSecure(activity, false)
            onPlayerActiveChanged(false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        onNavigateBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (uiState) {
            is PlayerUiState.Loading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = TalatioColors.GoldPrimary)
                    Text(
                        text = "Signature HMAC-SHA256 & préparation Media3...",
                        color = TalatioColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            is PlayerUiState.Error -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = uiState.message,
                        color = TalatioColors.CrimsonX,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Button(
                        onClick = onNavigateBack,
                        colors = ButtonDefaults.buttonColors(containerColor = TalatioColors.GoldPrimary)
                    ) {
                        Text("Retour", color = TalatioColors.Background)
                    }
                }
            }

            is PlayerUiState.GateRequired -> {
                SubscriptionGateView(
                    video = uiState.video,
                    isSubscriptionMissing = uiState.isSubscriptionMissing,
                    message = uiState.message,
                    onOpenPricing = onOpenPricing,
                    onOpenLogin = onOpenLogin,
                    onBack = onNavigateBack
                )
            }

            is PlayerUiState.Ready -> {
                ActiveMedia3PlayerContent(
                    readyState = uiState,
                    selectedQuality = selectedQuality,
                    selectedSubtitle = selectedSubtitle,
                    playbackSpeed = playbackSpeed,
                    isLocked = isLocked,
                    isInPictureInPicture = isInPictureInPicture,
                    castState = castState,
                    googleCastState = googleCastState,
                    castingEnabled = castingEnabled,
                    activeSessionsCount = activeSessionsCount,
                    castQuotaError = castQuotaError,
                    onDismissCastQuotaError = onDismissCastQuotaError,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onPersistProgress = onPersistProgress,
                    onSelectQuality = onSelectQuality,
                    onSelectSubtitle = onSelectSubtitle,
                    onSelectSpeed = onSelectSpeed,
                    onToggleLock = onToggleLock,
                    onAttachLocalPlayerForCast = onAttachLocalPlayerForCast,
                    onDetachLocalPlayerForCast = onDetachLocalPlayerForCast,
                    onToggleGoogleCastPlayPause = onToggleGoogleCastPlayPause,
                    onSeekGoogleCast = onSeekGoogleCast,
                    onDisconnectGoogleCast = onDisconnectGoogleCast,
                    onOpenCastPicker = onOpenCastPicker,
                    onSelectCastDevice = onSelectCastDevice,
                    onToggleCastPlayPause = onToggleCastPlayPause,
                    onSetCastVolume = onSetCastVolume,
                    onStopCasting = onStopCasting,
                    onDismissCastDialog = onDismissCastDialog,
                    onPlayNextVideo = onPlayNextVideo,
                    onNavigateBack = onNavigateBack
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ActiveMedia3PlayerContent(
    readyState: PlayerUiState.Ready,
    selectedQuality: VideoQualityOption,
    selectedSubtitle: SubtitleOption,
    playbackSpeed: Float,
    isLocked: Boolean,
    isInPictureInPicture: Boolean,
    castState: CastSessionState,
    googleCastState: GoogleCastUiState,
    castingEnabled: Boolean,
    activeSessionsCount: Int,
    castQuotaError: String?,
    onDismissCastQuotaError: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPersistProgress: (String, Long, Long) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onSelectSubtitle: (SubtitleOption) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleLock: () -> Unit,
    onAttachLocalPlayerForCast: (ExoPlayer, VideoItem, StreamPlaybackInfo) -> Unit,
    onDetachLocalPlayerForCast: (ExoPlayer) -> Unit,
    onToggleGoogleCastPlayPause: () -> Unit,
    onSeekGoogleCast: (Long) -> Unit,
    onDisconnectGoogleCast: () -> Unit,
    onOpenCastPicker: () -> Unit,
    onSelectCastDevice: (DlnaDevice, Long) -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSetCastVolume: (Int) -> Unit,
    onStopCasting: () -> Unit,
    onDismissCastDialog: () -> Unit,
    onPlayNextVideo: (VideoItem) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val streamHttpClient = remember(context) {
        (context.applicationContext as? TalatioApplication)?.container?.publicOkHttpClient
    }
    val exoPlayer = remember {
        if (streamHttpClient != null) {
            TalatioPlayerFactory.createExoPlayer(context, streamHttpClient)
        } else {
            TalatioPlayerFactory.createExoPlayer(context)
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isEnded by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(readyState.initialPositionMs) }
    var durationMs by remember { mutableLongStateOf(readyState.video.durationSec * 1000L) }
    var showControls by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showSubtitleMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    var usedBackupStream by remember(readyState.video.id) { mutableStateOf(false) }
    var playbackErrorText by remember(readyState.video.id) { mutableStateOf<String?>(null) }

    val nearbyWifiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onOpenCastPicker()
        }
    }

    LaunchedEffect(castState) {
        when (castState) {
            is CastSessionState.Casting -> {
                exoPlayer.pause()
                showCastDialog = false
            }
            is CastSessionState.ErrorFallback -> {
                playbackErrorText = castState.message
                exoPlayer.playWhenReady = true
            }
            else -> Unit
        }
    }

    // Prepare media source on initial load or when stream URL base changes
    val baseStreamUrl = remember(readyState.streamInfo.streamUrl) {
        readyState.streamInfo.streamUrl.substringBefore("&token=").substringBefore("?token=")
    }

    LaunchedEffect(readyState.video.id, baseStreamUrl) {
        playbackErrorText = null
        val source = if (streamHttpClient != null) {
            TalatioPlayerFactory.buildMediaSource(readyState.streamInfo, streamHttpClient)
        } else {
            TalatioPlayerFactory.buildMediaSource(readyState.streamInfo)
        }
        exoPlayer.setMediaSource(source)
        if (!readyState.video.isLiveStream && readyState.initialPositionMs > 2000L) {
            exoPlayer.seekTo(readyState.initialPositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = !googleCastState.isCasting
        onAttachLocalPlayerForCast(exoPlayer, readyState.video, readyState.streamInfo)
    }

    LaunchedEffect(selectedQuality) {
        TalatioPlayerFactory.applyQuality(exoPlayer, selectedQuality)
    }

    LaunchedEffect(selectedSubtitle) {
        TalatioPlayerFactory.applySubtitle(exoPlayer, selectedSubtitle)
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isEnded = playbackState == Player.STATE_ENDED
                if (exoPlayer.duration > 0) {
                    durationMs = exoPlayer.duration
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(
                    "TalatioPlayer",
                    "ExoPlayer error (${error.errorCodeName}) on ${readyState.streamInfo.streamUrl}: ${error.message}",
                    error
                )
                if (!usedBackupStream) {
                    usedBackupStream = true
                    playbackErrorText = "Flux principal indisponible (${error.errorCodeName}) — flux de secours actif"
                    val backup = if (streamHttpClient != null) {
                        TalatioPlayerFactory.buildBackupHlsMediaSource(readyState.video.id, streamHttpClient)
                    } else {
                        TalatioPlayerFactory.buildBackupHlsMediaSource(readyState.video.id)
                    }
                    exoPlayer.setMediaSource(backup)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                } else {
                    isBuffering = false
                    playbackErrorText = "Impossible de lire ce flux (${error.errorCodeName}). Vérifiez votre connexion."
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            if (!readyState.video.isLiveStream && pos > 0L) {
                onPersistProgress(readyState.video.id, pos, dur)
            }
            onDetachLocalPlayerForCast(exoPlayer)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Progress ticker + auto-save every 5s
    LaunchedEffect(exoPlayer, readyState.video.id) {
        var tick = 0
        while (true) {
            delay(1000L)
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
            }
            tick++
            if (tick % 5 == 0 && !readyState.video.isLiveStream && currentPosMs > 0L) {
                onPersistProgress(readyState.video.id, currentPosMs, durationMs)
            }
        }
    }

    // Auto-hide controls after 6 seconds once active playback has started
    LaunchedEffect(showControls, isPlaying, isBuffering, isLocked) {
        if (showControls && isPlaying && !isBuffering && !isLocked) {
            delay(6000L)
            showControls = false
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "player_live_pulse")
    val livePulseColor by pulseTransition.animateColor(
        initialValue = TalatioColors.CrimsonX,
        targetValue = Color(0xFFEF4444).copy(alpha = 0.4f),
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "player_live_dot"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (googleCastState.isCasting) {
            CastRemoteControlView(
                castState = googleCastState,
                onTogglePlayPause = onToggleGoogleCastPlayPause,
                onSeekTo = onSeekGoogleCast,
                onDisconnect = onDisconnectGoogleCast,
                activeScreenCount = activeSessionsCount,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("player_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Quitter le lecteur",
                        tint = Color.White
                    )
                }
                CastButtonContainer(iconTint = TalatioColors.GoldPrimary)
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .testTag("player_controls_toggle_surface")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showControls = !showControls
                    }
            )
        }

        if (isBuffering && !googleCastState.isCasting) {
            CircularProgressIndicator(
                color = TalatioColors.GoldPrimary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        playbackErrorText?.let { errMsg ->
            Surface(
                color = TalatioColors.Background.copy(alpha = 0.88f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TalatioColors.CrimsonX.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                    .testTag("player_error_banner")
            ) {
                Text(
                    text = errMsg,
                    color = TalatioColors.TextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Persistent unobtrusive live indicator even when transport controls auto-hide
        if (readyState.video.isLiveStream && !showControls && !isInPictureInPicture) {
            Surface(
                color = livePulseColor,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .safeDrawingPadding()
                    .padding(14.dp)
                    .testTag("player_live_badge")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "EN DIRECT 24/7",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Controls Overlay (hidden automatically in PiP mode or when Google Cast remote is shown)
        AnimatedVisibility(
            visible = showControls && !isInPictureInPicture && !googleCastState.isCasting,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .safeDrawingPadding()
                    .padding(14.dp)
            ) {
                if (isLocked) {
                    Surface(
                        color = TalatioColors.Background.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clickable { onToggleLock() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Déverrouiller l'écran",
                                tint = TalatioColors.GoldPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Verrouillé • Appuyer pour déverrouiller",
                                color = TalatioColors.TextPrimary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                } else {
                    // Top Bar (responsive so title & security status remain unclipped on narrow widths)
                    val titleAndSecurity: @Composable (Modifier) -> Unit = { titleMod ->
                        Column(modifier = titleMod) {
                            Text(
                                text = readyState.video.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = TalatioColors.Success,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (readyState.tokenRenewCount > 0) {
                                        "HMAC-SHA256 renouvelé (${readyState.tokenRenewCount}x)"
                                    } else {
                                        "Flux protégé HMAC • FLAG_SECURE"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TalatioColors.Success
                                )
                            }
                        }
                    }

                    val actionButtons: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onToggleFavorite,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("player_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Default.StarBorder,
                                    contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                                    tint = if (isFavorite) TalatioColors.FavoriteStarYellow else Color.White
                                )
                            }
                            CastButtonContainer(
                                iconTint = if (castingEnabled) Color.White else TalatioColors.TextMuted
                            )
                            IconButton(
                                onClick = {
                                    onOpenCastPicker()
                                    showCastDialog = true
                                },
                                modifier = Modifier.testTag("player_cast_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cast,
                                    contentDescription = "Diffuser (DLNA / UPnP)",
                                    tint = if (castingEnabled) Color.White else TalatioColors.TextMuted
                                )
                            }
                            IconButton(
                                onClick = { WindowSecurityHelper.enterPictureInPicture(activity) },
                                modifier = Modifier.testTag("player_pip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureInPictureAlt,
                                    contentDescription = "Picture-in-Picture",
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = onToggleLock) {
                                Icon(
                                    imageVector = Icons.Default.LockOpen,
                                    contentDescription = "Verrouillage tactile",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                    ) {
                        if (maxWidth >= 480.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    IconButton(
                                        onClick = onNavigateBack,
                                        modifier = Modifier.testTag("player_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Quitter le lecteur",
                                            tint = Color.White
                                        )
                                    }
                                    titleAndSecurity(Modifier.weight(1f, fill = false))
                                }
                                actionButtons()
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    IconButton(
                                        onClick = onNavigateBack,
                                        modifier = Modifier.testTag("player_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Quitter le lecteur",
                                            tint = Color.White
                                        )
                                    }
                                    actionButtons()
                                }
                                titleAndSecurity(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }

                    // Center Transport Controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        if (!readyState.video.isLiveStream) {
                            IconButton(
                                onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .testTag("player_rewind_10s")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Replay10,
                                    contentDescription = "Reculer de 10 secondes",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(TalatioColors.GoldPrimary)
                                .testTag("player_play_pause")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Lecture",
                                tint = TalatioColors.Background,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        if (!readyState.video.isLiveStream) {
                            IconButton(
                                onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .testTag("player_forward_10s")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forward10,
                                    contentDescription = "Avancer de 10 secondes",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    // Bottom Scrubber & Options
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (readyState.video.isLiveStream) {
                            Surface(
                                color = livePulseColor,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("player_live_badge")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "EN DIRECT 24/7",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            val total = durationMs.coerceAtLeast(1L)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatTimeMs(currentPosMs),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Slider(
                                    value = (currentPosMs.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                                    onValueChange = { fraction ->
                                        exoPlayer.seekTo((fraction * total).toLong())
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = TalatioColors.GoldPrimary,
                                        activeTrackColor = TalatioColors.GoldPrimary,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                )
                                Text(
                                    text = formatTimeMs(total),
                                    color = TalatioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                // Quality Menu
                                Box {
                                    OutlinedButton(
                                        onClick = { showQualityMenu = true },
                                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder)
                                    ) {
                                        Icon(
                                            Icons.Default.HighQuality,
                                            contentDescription = "Qualité vidéo",
                                            tint = TalatioColors.GoldPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(selectedQuality.label, color = Color.White)
                                    }
                                    DropdownMenu(
                                        expanded = showQualityMenu,
                                        onDismissRequest = { showQualityMenu = false }
                                    ) {
                                        VideoQualityOption.entries.forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text(option.label) },
                                                onClick = {
                                                    onSelectQuality(option)
                                                    showQualityMenu = false
                                                }
                                            )
                                        }
                                    }
                                }

                                // Subtitles Menu
                                if (!readyState.video.isLiveStream) {
                                    Box {
                                        OutlinedButton(
                                            onClick = { showSubtitleMenu = true },
                                            border = BorderStroke(1.dp, TalatioColors.SurfaceBorder)
                                        ) {
                                            Icon(
                                                Icons.Default.ClosedCaption,
                                                contentDescription = "Sous-titres",
                                                tint = TalatioColors.GoldPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(selectedSubtitle.label, color = Color.White)
                                        }
                                        DropdownMenu(
                                            expanded = showSubtitleMenu,
                                            onDismissRequest = { showSubtitleMenu = false }
                                        ) {
                                            SubtitleOption.entries.forEach { sub ->
                                                DropdownMenuItem(
                                                    text = { Text(sub.label) },
                                                    onClick = {
                                                        onSelectSubtitle(sub)
                                                        showSubtitleMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    // Speed Menu
                                    Box {
                                        OutlinedButton(
                                            onClick = { showSpeedMenu = true },
                                            border = BorderStroke(1.dp, TalatioColors.SurfaceBorder)
                                        ) {
                                            Icon(
                                                Icons.Default.Speed,
                                                contentDescription = "Vitesse de lecture",
                                                tint = TalatioColors.GoldPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("${playbackSpeed}x", color = Color.White)
                                        }
                                        DropdownMenu(
                                            expanded = showSpeedMenu,
                                            onDismissRequest = { showSpeedMenu = false }
                                        ) {
                                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                                DropdownMenuItem(
                                                    text = { Text("${speed}x") },
                                                    onClick = {
                                                        onSelectSpeed(speed)
                                                        showSpeedMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    isLandscape = !isLandscape
                                    activity?.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isLandscape) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = "Basculer plein écran",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Up Next Card at end of film
        if (isEnded && readyState.upNextVideo != null && !isInPictureInPicture) {
            Surface(
                color = TalatioColors.Surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .width(290.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "À SUIVRE (UP NEXT)",
                        color = TalatioColors.GoldPrimary,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        text = readyState.upNextVideo.title,
                        color = TalatioColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Button(
                        onClick = { onPlayNextVideo(readyState.upNextVideo) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TalatioColors.GoldPrimary,
                            contentColor = TalatioColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lancer maintenant", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (castState is CastSessionState.Casting && !isInPictureInPicture) {
            CastMiniRemoteOverlay(
                castingState = castState,
                onTogglePlayPause = onToggleCastPlayPause,
                onVolumeChange = onSetCastVolume,
                onStopAndReturnLocal = {
                    onStopCasting()
                    exoPlayer.playWhenReady = true
                },
                activeScreenCount = activeSessionsCount
            )
        }

        if (showCastDialog && castState !is CastSessionState.Casting) {
            DlnaCastPickerDialog(
                castState = castState,
                mediaTitle = readyState.video.title,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        nearbyWifiLauncher.launch(Manifest.permission.NEARBY_WIFI_DEVICES)
                    } else {
                        onOpenCastPicker()
                    }
                },
                onRefreshDiscovery = onOpenCastPicker,
                onSelectDevice = { device ->
                    onSelectCastDevice(device, exoPlayer.currentPosition.coerceAtLeast(0L))
                },
                onDismiss = {
                    showCastDialog = false
                    onDismissCastDialog()
                },
                activeScreenCount = activeSessionsCount
            )
        }

        if (!castQuotaError.isNullOrBlank()) {
            AlertDialog(
                onDismissRequest = onDismissCastQuotaError,
                containerColor = TalatioColors.SurfaceElevated,
                title = {
                    Text(
                        text = "Écrans simultanés (5/5)",
                        color = TalatioColors.GoldPrimary,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Text(
                        text = castQuotaError,
                        color = TalatioColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismissCastQuotaError) {
                        Text("Compris", color = TalatioColors.GoldPrimary)
                    }
                }
            )
        }
    }
}

@Composable
private fun SubscriptionGateView(
    video: VideoItem,
    isSubscriptionMissing: Boolean,
    message: String,
    onOpenPricing: () -> Unit,
    onOpenLogin: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Subscriptions,
            contentDescription = null,
            tint = TalatioColors.GoldPrimary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = video.title,
            fontFamily = CinzelDisplayFont,
            style = MaterialTheme.typography.headlineLarge,
            color = TalatioColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = TalatioColors.TextMuted
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = if (isSubscriptionMissing) onOpenPricing else onOpenLogin,
            colors = ButtonDefaults.buttonColors(
                containerColor = TalatioColors.GoldPrimary,
                contentColor = TalatioColors.Background
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(
                text = if (isSubscriptionMissing) "Voir les formules d'abonnement" else "Se connecter",
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onBack,
            border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Retour au catalogue", color = TalatioColors.TextPrimary)
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s)
    else "%02d:%02d".format(m, s)
}
