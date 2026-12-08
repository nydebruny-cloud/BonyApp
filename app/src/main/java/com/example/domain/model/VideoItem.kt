package com.example.domain.model

import kotlinx.serialization.Serializable

object PlaylistStates {
    const val ACTIVE = "active"
    const val INACTIVE = "inactive"
    const val ERROR = "error"
    const val MERGED_PREFIX = "mergedInto:"

    fun mergedInto(targetId: String): String = "$MERGED_PREFIX$targetId"

    fun isMerged(state: String): Boolean = state.startsWith(MERGED_PREFIX)

    fun extractMergedTargetId(state: String): String? =
        state.takeIf { it.startsWith(MERGED_PREFIX) }?.removePrefix(MERGED_PREFIX)?.takeIf { it.isNotBlank() }
}

@Serializable
data class VideoItem(
    val id: String,
    val title: String,
    val description: String,
    val category: String,
    val thumbnailUrl: String,
    val hlsUrl: String,
    val playbackId: String,
    val durationSec: Int,
    val releaseYear: Int,
    val maturityRating: String,
    val director: String,
    val featured: Boolean,
    val trendingScore: Int,
    val published: Boolean,
    val drmPolicy: String,
    val originRegion: String,
    val audioLanguage: String,
    val isLiveStream: Boolean,
    val sourcePlaylist: String = "vod",
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null,
    val playlistUrl: String? = null
) {
    val formattedDuration: String
        get() {
            if (isLiveStream) return "DIRECT 24/7"
            val hours = durationSec / 3600
            val minutes = (durationSec % 3600) / 60
            return if (hours > 0) "${hours}h ${minutes.toString().padStart(2, '0')}m"
            else "${minutes} min"
        }
}

@Serializable
data class PlaylistSource(
    val sourceKey: String,
    val name: String,
    val url: String,
    val defaultRegion: String,
    val defaultLanguage: String,
    val enabled: Boolean = true,
    val channelCount: Int = 0,
    val lastSyncedAtEpochMs: Long = 0L,
    val lastSyncStatus: String = "Prête",
    val id: String = sourceKey,
    val category: String = "Généraliste",
    val sourceUrlNormalized: String = url.trim().lowercase(),
    val addedAtEpochMs: Long = 0L,
    val state: String = if (enabled) PlaylistStates.ACTIVE else PlaylistStates.INACTIVE,
    val etag: String? = null,
    val lastModified: String? = null,
    val entryCount: Int = channelCount,
    val contentHash: String? = null,
    val epgUrl: String? = null,
    val consecutiveFailures: Int = 0,
    val circuitBreakerUntilMs: Long = 0L,
    val lastError: String? = null
)

typealias Playlist = PlaylistSource

@Serializable
data class ChannelItem(
    val id: String,
    val tvgId: String? = null,
    val name: String,
    val normalizedName: String,
    val logoUrl: String = "",
    val groupTitle: String? = null,
    val category: String = "Généraliste",
    val streamUrl: String,
    val streamUrlNormalized: String,
    val isReachable: Boolean = true,
    val lastCheckedAtEpochMs: Long = 0L,
    val sourcePlaylistIds: List<String> = emptyList(),
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null
)

enum class DuplicateLevel {
    PLAYLIST_URL,
    PLAYLIST_CONTENT_HASH,
    CHANNEL_CROSS_PLAYLIST,
    CHANNEL_INTRA_PLAYLIST
}

@Serializable
data class DuplicateLogEntry(
    val id: Long = 0L,
    val playlistId: String,
    val duplicateOf: String,
    val level: String,
    val reason: String,
    val timestampEpochMs: Long,
    val restored: Boolean = false
)

@Serializable
data class PlaylistImportProgress(
    val isRunning: Boolean = false,
    val currentPlaylistName: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentBytesRead: Long = 0L,
    val statusMessage: String = ""
)

@Serializable
data class AppHealthSnapshot(
    val jvmUsedMb: Int = 0,
    val jvmMaxMb: Int = 0,
    val imageDiskCacheMb: Float = 0f,
    val imageMemoryCacheMb: Float = 0f,
    val logoCacheBudgetMb: Int = TalatioConstants.DEFAULT_LOGO_CACHE_BUDGET_MB,
    val totalChannelCount: Int = 0,
    val deadChannelCount: Int = 0,
    val refreshIntervalHours: Int = TalatioConstants.DEFAULT_REFRESH_INTERVAL_HOURS,
    val maxChannelsCap: Int = TalatioConstants.DEFAULT_MAX_CHANNELS_CAP,
    val castingEnabled: Boolean = true,
    val playlists: List<PlaylistSource> = emptyList()
)

@Serializable
data class DlnaDevice(
    val udn: String,
    val friendlyName: String,
    val modelName: String,
    val manufacturer: String,
    val locationUrl: String,
    val avTransportControlUrl: String?,
    val renderingControlUrl: String?,
    val supportsDial: Boolean = false
)

sealed interface CastSessionState {
    data object Idle : CastSessionState
    data object Disabled : CastSessionState
    data object PermissionRequired : CastSessionState
    data object WifiUnavailable : CastSessionState
    data object Discovering : CastSessionState
    data class DevicesReady(
        val devices: List<DlnaDevice>,
        val lastMessage: String? = null
    ) : CastSessionState

    data class Connecting(val device: DlnaDevice) : CastSessionState
    data class Casting(
        val device: DlnaDevice,
        val mediaTitle: String,
        val isLiveStream: Boolean,
        val isPlaying: Boolean,
        val volumePercent: Int,
        val positionMs: Long,
        val durationMs: Long
    ) : CastSessionState

    data class DrmOrCodecUnsupported(val reason: String) : CastSessionState
    data class ErrorFallback(val message: String) : CastSessionState
}

@Serializable
data class SubtitleTrackInfo(
    val language: String,
    val label: String,
    val url: String
)

@Serializable
data class DrmInfo(
    val policy: String,
    val licenseUrl: String? = null,
    val widevineUuid: String = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"
)

@Serializable
data class StreamPlaybackInfo(
    val videoId: String,
    val streamUrl: String,
    val expires: Long,
    val token: String,
    val isLiveStream: Boolean,
    val drm: DrmInfo,
    val subtitles: List<SubtitleTrackInfo> = emptyList(),
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null
)
