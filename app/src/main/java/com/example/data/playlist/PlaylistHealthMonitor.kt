package com.example.data.playlist

import android.content.Context
import android.util.Log
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.example.data.local.ChannelDao
import com.example.data.local.HealthSettings
import com.example.data.local.PlaylistRoomEntity
import com.example.data.local.TalatioHealthPreferences
import com.example.domain.model.AppHealthSnapshot
import com.example.domain.model.PlaylistSource
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class PlaylistHealthMonitor(
    private val context: Context?,
    private val okHttpClient: OkHttpClient,
    private val channelDao: ChannelDao?,
    private val healthPreferences: TalatioHealthPreferences?
) {
    private val probeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val probeSemaphore = Semaphore(2)
    private val recentProbeCache = ConcurrentHashMap<String, Pair<Boolean, Long>>()

    private val _channelReachability = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val channelReachability: StateFlow<Map<String, Boolean>> = _channelReachability.asStateFlow()

    fun isCircuitOpen(playlist: PlaylistRoomEntity, nowMs: Long = System.currentTimeMillis()): Boolean {
        return playlist.consecutiveFailures >= TalatioConstants.CIRCUIT_BREAKER_THRESHOLD &&
            playlist.circuitBreakerUntilMs > nowMs
    }

    fun shouldAutoRefreshPlaylist(
        playlist: PlaylistRoomEntity,
        intervalHours: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!playlist.enabled) return false
        if (isCircuitOpen(playlist, nowMs)) return false
        if (playlist.lastSyncedAtEpochMs <= 0L) return true
        val intervalMs = intervalHours.coerceAtLeast(1) * 3600L * 1000L
        return (nowMs - playlist.lastSyncedAtEpochMs) >= intervalMs
    }

    /**
     * Sonde légère hors thread principal limitée aux chaînes visibles à l'écran.
     */
    suspend fun probeVisibleChannels(visibleItems: List<VideoItem>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val ttlMs = 10L * 60L * 1000L
        val candidates = visibleItems
            .asSequence()
            .filter { it.isLiveStream && !it.hlsUrl.contains("#talatio=") }
            .filter { item ->
                val cached = recentProbeCache[item.id]
                cached == null || (now - cached.second) > ttlMs
            }
            .take(6)
            .toList()

        if (candidates.isEmpty()) return@withContext

        candidates.forEach { item ->
            probeSemaphore.withPermit {
                val reachable = checkStreamReachable(item.hlsUrl)
                val checkTime = System.currentTimeMillis()
                recentProbeCache[item.id] = reachable to checkTime
                _channelReachability.value = _channelReachability.value + (item.id to reachable)
                val channelId = UrlNormalizer.deterministicChannelId(
                    UrlNormalizer.normalizeStreamUrl(item.hlsUrl)
                )
                runCatching {
                    channelDao?.updateChannelReachability(channelId, reachable, checkTime)
                }
            }
        }
    }

    private fun checkStreamReachable(url: String): Boolean {
        return try {
            val headReq = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "TALATIO-FILM-Android/1.0")
                .build()
            probeClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful || resp.code in 300..399) return true
                if (resp.code == 405 || resp.code == 403) {
                    val getReq = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=0-1")
                        .header("User-Agent", "TALATIO-FILM-Android/1.0")
                        .build()
                    probeClient.newCall(getReq).execute().use { getResp ->
                        return getResp.isSuccessful || getResp.code == 206
                    }
                }
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.d(TAG, "Stream reachability probe failed silently on IO", t)
            false
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun captureHealthSnapshot(
        playlists: List<PlaylistSource>,
        totalCatalogChannels: Int
    ): AppHealthSnapshot = withContext(Dispatchers.IO) {
        val runtime = Runtime.getRuntime()
        val jvmUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt()
        val jvmMaxMb = (runtime.maxMemory() / (1024L * 1024L)).toInt()

        var diskCacheMb = 0f
        var memCacheMb = 0f
        if (context != null) {
            val cacheDir = File(context.cacheDir, "talatio_image_cache")
            val bytes = if (cacheDir.exists()) {
                cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } else 0L
            diskCacheMb = bytes / (1024f * 1024f)

            val loader = runCatching { Coil.imageLoader(context) }.getOrNull()
            memCacheMb = (loader?.memoryCache?.size ?: 0).toFloat() / (1024f * 1024f)
        }

        val settings = healthPreferences?.getCurrent() ?: HealthSettings()
        val deadFromDb = runCatching { channelDao?.countDeadChannels() ?: 0 }.getOrDefault(0)
        val deadFromProbes = _channelReachability.value.values.count { !it }
        val deadCount = maxOf(deadFromDb, deadFromProbes)

        AppHealthSnapshot(
            jvmUsedMb = jvmUsedMb,
            jvmMaxMb = jvmMaxMb,
            imageDiskCacheMb = diskCacheMb,
            imageMemoryCacheMb = memCacheMb,
            logoCacheBudgetMb = settings.logoCacheBudgetMb,
            totalChannelCount = totalCatalogChannels,
            deadChannelCount = deadCount,
            refreshIntervalHours = settings.refreshIntervalHours,
            maxChannelsCap = settings.maxChannelsCap,
            castingEnabled = settings.castingEnabled,
            playlists = playlists
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearLogoCache() {
        val ctx = context ?: return
        withContext(Dispatchers.Main) {
            runCatching { Coil.imageLoader(ctx).memoryCache?.clear() }
        }
        withContext(Dispatchers.IO) {
            runCatching { Coil.imageLoader(ctx).diskCache?.clear() }
        }
    }

    companion object {
        private const val TAG = "PlaylistHealthMonitor"
    }
}
