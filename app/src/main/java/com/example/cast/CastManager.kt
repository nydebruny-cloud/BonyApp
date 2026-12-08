package com.example.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.remote.ApiEndpointValidator
import com.example.di.NetworkModule
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.SubtitleTrackInfo
import com.example.domain.model.VideoItem
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class GoogleCastUiState(
    val isCastAvailable: Boolean = false,
    val isConnecting: Boolean = false,
    val isCasting: Boolean = false,
    val deviceName: String = "",
    val mediaTitle: String = "",
    val mediaDescription: String = "",
    val posterUrl: String = "",
    val isLiveStream: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null
)

data class CastMediaSpec(
    val video: VideoItem,
    val streamUrl: String,
    val resolvedPosterUrl: String,
    val subtitles: List<SubtitleTrackInfo> = emptyList()
)

@OptIn(UnstableApi::class)
class CastManager(
    context: Context
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(GoogleCastUiState())
    val uiState: StateFlow<GoogleCastUiState> = _uiState.asStateFlow()

    private var castContext: CastContext? = null
    private var sessionManager: SessionManager? = null
    private var castPlayer: CastPlayer? = null
    private var localExoPlayer: ExoPlayer? = null
    private var activeMediaSpec: CastMediaSpec? = null
    private var positionTickerJob: Job? = null
    private var initialized = false

    private val castPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (_uiState.value.isCasting) {
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val cp = castPlayer ?: return
            if (_uiState.value.isCasting) {
                val dur = cp.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
                val pos = cp.currentPosition.coerceAtLeast(0L)
                _uiState.value = _uiState.value.copy(
                    isPlaying = cp.isPlaying,
                    positionMs = pos,
                    durationMs = dur
                )
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Log.w(TAG, "CastPlayer error: ${error.errorCodeName}", error)
            _uiState.value = _uiState.value.copy(
                errorMessage = "Erreur de lecture Cast (${error.errorCodeName})"
            )
        }
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _uiState.value = _uiState.value.copy(
                isConnecting = true,
                deviceName = session.castDevice?.friendlyName.orEmpty(),
                errorMessage = null
            )
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            transferToCastPlayer(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _uiState.value = _uiState.value.copy(
                isConnecting = false,
                isCasting = false,
                errorMessage = "Impossible d'ouvrir la session Cast (code $error)."
            )
        }

        override fun onSessionEnding(session: CastSession) {
            // Capture final remote position before receiver disconnects
            val pos = castPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
            _uiState.value = _uiState.value.copy(positionMs = pos)
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            transferBackToLocalPlayer()
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _uiState.value = _uiState.value.copy(
                isConnecting = true,
                deviceName = session.castDevice?.friendlyName.orEmpty()
            )
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            transferToCastPlayer(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            transferBackToLocalPlayer()
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            transferBackToLocalPlayer()
        }
    }

    fun initialize() {
        if (initialized) return
        initialized = true
        runCatching {
            val executor = ContextCompat.getMainExecutor(appContext)
            CastContext.getSharedInstance(appContext, executor)
                .addOnSuccessListener { ctx ->
                    onCastContextReady(ctx)
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "CastContext unavailable on this device: ${err.message}")
                    _uiState.value = _uiState.value.copy(isCastAvailable = false)
                }
        }.onFailure { err ->
            Log.w(TAG, "CastContext initialization skipped: ${err.message}")
        }
    }

    private fun onCastContextReady(ctx: CastContext) {
        castContext = ctx
        val manager = ctx.sessionManager
        sessionManager = manager
        val cp = CastPlayer(ctx).apply {
            addListener(castPlayerListener)
            setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    manager.currentCastSession?.let { transferToCastPlayer(it) }
                }

                override fun onCastSessionUnavailable() {
                    transferBackToLocalPlayer()
                }
            })
        }
        castPlayer = cp
        manager.addSessionManagerListener(sessionManagerListener, CastSession::class.java)
        _uiState.value = _uiState.value.copy(isCastAvailable = true)

        manager.currentCastSession?.let { activeSession ->
            if (activeSession.isConnected && activeMediaSpec != null) {
                transferToCastPlayer(activeSession)
            }
        }
    }

    fun attachLocalPlayer(
        exoPlayer: ExoPlayer,
        video: VideoItem,
        streamInfo: StreamPlaybackInfo
    ) {
        initialize()
        localExoPlayer = exoPlayer
        val resolvedPoster = ApiEndpointValidator.resolveMediaUrl(
            rawUrl = video.thumbnailUrl,
            apiBaseUrl = NetworkModule.provideBaseUrl()
        )
        activeMediaSpec = CastMediaSpec(
            video = video,
            streamUrl = streamInfo.streamUrl,
            resolvedPosterUrl = resolvedPoster,
            subtitles = streamInfo.subtitles
        )

        val currentSession = sessionManager?.currentCastSession
        if (currentSession != null && currentSession.isConnected) {
            transferToCastPlayer(currentSession)
        }
    }

    fun detachLocalPlayer(exoPlayer: ExoPlayer) {
        if (localExoPlayer === exoPlayer) {
            localExoPlayer = null
        }
    }

    fun transferToCastPlayer(session: CastSession? = sessionManager?.currentCastSession) {
        val cp = castPlayer ?: return
        val spec = activeMediaSpec ?: return
        val exo = localExoPlayer

        val resumePositionMs = if (spec.video.isLiveStream) {
            C.TIME_UNSET
        } else {
            (exo?.currentPosition ?: _uiState.value.positionMs).coerceAtLeast(0L)
        }

        // Pause local ExoPlayer before transferring stream to TV
        exo?.let {
            it.playWhenReady = false
            it.pause()
        }

        val mediaItem = buildCastMediaItem(
            video = spec.video,
            streamUrl = spec.streamUrl,
            posterUrl = spec.resolvedPosterUrl,
            subtitles = spec.subtitles
        )

        cp.setMediaItem(mediaItem, resumePositionMs)
        cp.prepare()
        cp.playWhenReady = true

        val durationMs = if (spec.video.isLiveStream) {
            0L
        } else {
            (exo?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
                ?: (spec.video.durationSec * 1000L)).coerceAtLeast(0L)
        }

        _uiState.value = _uiState.value.copy(
            isCastAvailable = true,
            isConnecting = false,
            isCasting = true,
            deviceName = session?.castDevice?.friendlyName?.ifBlank { null } ?: "Chromecast / TV",
            mediaTitle = spec.video.title,
            mediaDescription = spec.video.description.ifBlank { "${spec.video.category} • ${spec.video.originRegion}" },
            posterUrl = spec.resolvedPosterUrl,
            isLiveStream = spec.video.isLiveStream,
            isPlaying = true,
            positionMs = if (resumePositionMs == C.TIME_UNSET) 0L else resumePositionMs,
            durationMs = durationMs,
            errorMessage = null
        )
        startPositionTicker()
    }

    fun transferBackToLocalPlayer() {
        positionTickerJob?.cancel()
        val cp = castPlayer
        val spec = activeMediaSpec
        val remotePositionMs = (cp?.currentPosition?.takeIf { it >= 0L && it != C.TIME_UNSET }
            ?: _uiState.value.positionMs).coerceAtLeast(0L)

        cp?.let {
            runCatching {
                it.stop()
                it.clearMediaItems()
            }
        }

        _uiState.value = _uiState.value.copy(
            isConnecting = false,
            isCasting = false,
            isPlaying = false,
            errorMessage = null
        )

        val exo = localExoPlayer ?: return
        if (spec != null && !spec.video.isLiveStream && remotePositionMs > 0L) {
            exo.seekTo(remotePositionMs)
        }
        exo.playWhenReady = true
        exo.play()
    }

    fun togglePlayPause() {
        val cp = castPlayer ?: return
        if (cp.isPlaying) {
            cp.pause()
            _uiState.value = _uiState.value.copy(isPlaying = false)
        } else {
            cp.play()
            _uiState.value = _uiState.value.copy(isPlaying = true)
        }
    }

    fun seekTo(positionMs: Long) {
        val cp = castPlayer ?: return
        if (_uiState.value.isLiveStream) return
        val clamped = positionMs.coerceAtLeast(0L)
        cp.seekTo(clamped)
        _uiState.value = _uiState.value.copy(positionMs = clamped)
    }

    fun disconnectCast() {
        val manager = sessionManager
        val hadSession = manager?.currentCastSession != null
        if (hadSession) {
            runCatching { manager.endCurrentSession(true) }
                .onFailure { transferBackToLocalPlayer() }
        } else {
            transferBackToLocalPlayer()
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive && _uiState.value.isCasting) {
                val cp = castPlayer
                if (cp != null) {
                    val pos = cp.currentPosition.takeIf { it >= 0L && it != C.TIME_UNSET }
                        ?: _uiState.value.positionMs
                    val dur = cp.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                        ?: _uiState.value.durationMs
                    _uiState.value = _uiState.value.copy(
                        isPlaying = cp.isPlaying,
                        positionMs = pos,
                        durationMs = dur
                    )
                }
                delay(1000L)
            }
        }
    }

    fun release() {
        positionTickerJob?.cancel()
        sessionManager?.removeSessionManagerListener(sessionManagerListener, CastSession::class.java)
        castPlayer?.removeListener(castPlayerListener)
        castPlayer?.release()
        castPlayer = null
        localExoPlayer = null
    }

    companion object {
        private const val TAG = "TalatioCastManager"
        const val MIME_HLS = MimeTypes.APPLICATION_M3U8 // "application/x-mpegURL"
        const val MIME_MP4 = MimeTypes.VIDEO_MP4        // "video/mp4"

        fun resolveCastMimeType(streamUrl: String, isLiveStream: Boolean): String {
            val cleanUrl = streamUrl.substringBefore("?").substringBefore("#").lowercase()
            return when {
                cleanUrl.endsWith(".mp4") -> MIME_MP4
                cleanUrl.contains(".m3u8") ||
                    cleanUrl.endsWith(".m3u") ||
                    cleanUrl.contains("/hls/") ||
                    isLiveStream -> MIME_HLS
                else -> MIME_MP4
            }
        }

        fun buildCastMediaItem(
            video: VideoItem,
            streamUrl: String,
            posterUrl: String,
            subtitles: List<SubtitleTrackInfo> = emptyList()
        ): MediaItem {
            val description = video.description.ifBlank {
                "${video.category} • ${video.originRegion}"
            }
            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(video.title)
                .setSubtitle(video.category)
                .setDescription(description)
                .setMediaType(
                    if (video.isLiveStream) MediaMetadata.MEDIA_TYPE_TV_SHOW
                    else MediaMetadata.MEDIA_TYPE_MOVIE
                )

            val trimmedPoster = posterUrl.trim()
            if (trimmedPoster.startsWith("http://", ignoreCase = true) ||
                trimmedPoster.startsWith("https://", ignoreCase = true)
            ) {
                metadataBuilder.setArtworkUri(Uri.parse(trimmedPoster))
            }

            val mimeType = resolveCastMimeType(streamUrl, video.isLiveStream)
            val subtitleConfigs = if (video.isLiveStream) {
                emptyList()
            } else {
                subtitles.mapNotNull { track ->
                    val cleanSub = track.url.trim()
                    if (cleanSub.startsWith("http://", ignoreCase = true) ||
                        cleanSub.startsWith("https://", ignoreCase = true)
                    ) {
                        MediaItem.SubtitleConfiguration.Builder(Uri.parse(cleanSub))
                            .setMimeType(MimeTypes.TEXT_VTT)
                            .setLanguage(track.language)
                            .setLabel(track.label)
                            .build()
                    } else null
                }
            }

            return MediaItem.Builder()
                .setUri(Uri.parse(streamUrl))
                .setMediaId(video.id)
                .setMimeType(mimeType)
                .setSubtitleConfigurations(subtitleConfigs)
                .setMediaMetadata(metadataBuilder.build())
                .build()
        }
    }
}
