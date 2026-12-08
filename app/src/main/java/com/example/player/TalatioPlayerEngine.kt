package com.example.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.example.TalatioApplication
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.TalatioConstants
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

enum class VideoQualityOption(val label: String, val maxWidth: Int, val maxHeight: Int) {
    AUTO("Auto", Int.MAX_VALUE, Int.MAX_VALUE),
    FHD_1080("1080p", 1920, 1080),
    HD_720("720p", 1280, 720),
    SD_480("480p", 854, 480)
}

enum class SubtitleOption(val label: String, val langCode: String?) {
    OFF("Désactivés", null),
    FR("Français", "fr"),
    EN("Anglais", "en")
}

object TalatioPlayerFactory {

    private val defaultStreamOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionSpecs(
                listOf(
                    ConnectionSpec.MODERN_TLS,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
                )
            )
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun resolveClient(context: Context?): OkHttpClient {
        val app = context?.applicationContext as? TalatioApplication
        return app?.container?.publicOkHttpClient ?: defaultStreamOkHttpClient
    }

    @OptIn(UnstableApi::class)
    fun createExoPlayer(
        context: Context,
        okHttpClient: OkHttpClient = resolveClient(context)
    ): ExoPlayer {
        val dataSourceFactory = buildHttpDataSourceFactory(
            customUserAgent = null,
            customReferrer = null,
            okHttpClient = okHttpClient
        )
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun buildHttpDataSourceFactory(
        customUserAgent: String?,
        customReferrer: String?,
        okHttpClient: OkHttpClient = defaultStreamOkHttpClient
    ): HttpDataSource.Factory {
        val headers = mutableMapOf(
            "x-client-platform" to "mobile"
        )
        if (!customReferrer.isNullOrBlank()) {
            headers["Referer"] = customReferrer
        }
        return OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(
                customUserAgent?.takeIf { it.isNotBlank() }
                    ?: "TALATIO-FILM-Android/1.0 (Linux; Android; Media3-ExoPlayer)"
            )
            .setDefaultRequestProperties(headers)
    }

    @OptIn(UnstableApi::class)
    fun buildMediaSource(
        info: StreamPlaybackInfo,
        okHttpClient: OkHttpClient = defaultStreamOkHttpClient
    ): MediaSource {
        val dataSourceFactory = buildHttpDataSourceFactory(
            customUserAgent = info.httpUserAgent,
            customReferrer = info.httpReferrer,
            okHttpClient = okHttpClient
        )

        val itemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(info.streamUrl))
            .setMediaId(info.videoId)

        if (info.drm.policy == TalatioConstants.DRM_WIDEVINE_FAIRPLAY && !info.drm.licenseUrl.isNullOrBlank()) {
            itemBuilder.setDrmConfiguration(
                MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                    .setLicenseUri(info.drm.licenseUrl)
                    .setLicenseRequestHeaders(mapOf("x-client-platform" to "mobile"))
                    .build()
            )
        }

        if (info.subtitles.isNotEmpty()) {
            val subtitleConfigs = info.subtitles.mapIndexed { idx, sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setLanguage(sub.language)
                    .setLabel(sub.label)
                    .setSelectionFlags(if (idx == 0) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            itemBuilder.setSubtitleConfigurations(subtitleConfigs)
        }

        val cleanUrl = info.streamUrl.substringBefore("?").substringBefore("#")
        val isHls = cleanUrl.contains(".m3u8", ignoreCase = true) ||
            cleanUrl.contains("/hls/", ignoreCase = true) ||
            cleanUrl.endsWith(".m3u", ignoreCase = true)
        if (isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = itemBuilder.build()
        return if (isHls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
    }

    @OptIn(UnstableApi::class)
    fun buildBackupHlsMediaSource(
        videoId: String,
        okHttpClient: OkHttpClient = defaultStreamOkHttpClient
    ): MediaSource {
        val dataSourceFactory = buildHttpDataSourceFactory(null, null, okHttpClient)
        val backupItem = MediaItem.Builder()
            .setUri(Uri.parse("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"))
            .setMediaId("${videoId}_backup")
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        return HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(true)
            .createMediaSource(backupItem)
    }

    fun applyQuality(player: Player, quality: VideoQualityOption) {
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
        if (quality == VideoQualityOption.AUTO) {
            paramsBuilder.clearVideoSizeConstraints()
        } else {
            paramsBuilder.setMaxVideoSize(quality.maxWidth, quality.maxHeight)
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }

    fun applySubtitle(player: Player, subtitle: SubtitleOption) {
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
        if (subtitle.langCode == null) {
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            paramsBuilder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage(subtitle.langCode)
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }
}

object WindowSecurityHelper {
    fun setFlagSecure(activity: Activity?, enabled: Boolean) {
        activity ?: return
        if (enabled) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun enterPictureInPicture(activity: Activity?): Boolean {
        activity ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            return runCatching { activity.enterPictureInPictureMode(params) }.getOrDefault(false)
        }
        return false
    }
}

fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
