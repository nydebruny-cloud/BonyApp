package com.example

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.cast.CastManager
import com.example.cast.CastOptionsProvider
import com.example.data.local.TalatioDatabase
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.example.domain.model.SubtitleTrackInfo
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import com.google.android.gms.cast.CastMediaControlIntent
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioGoogleCastTest {

    @Test
    fun castOptionsProvider_usesDefaultMediaReceiverAppId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = CastOptionsProvider()
        val options = provider.getCastOptions(context)
        assertEquals(
            CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
            options.receiverApplicationId
        )
        assertNull(provider.getAdditionalSessionProviders(context))
    }

    @Test
    fun buildCastMediaItem_includesFullMetadataAndExplicitMimeTypes() {
        val hlsChannel = VideoItem(
            id = "ch_arte_fr",
            title = "Arte Direct",
            description = "Chaîne culturelle européenne en direct",
            category = "Culture",
            thumbnailUrl = "https://cdn.talatio.film/posters/arte.jpg",
            hlsUrl = "https://cdn.talatio.film/live/arte.m3u8?token=abc",
            playbackId = "ch_arte_fr",
            durationSec = 0,
            releaseYear = 2026,
            maturityRating = "TP",
            director = "Arte",
            featured = true,
            trendingScore = 95,
            published = true,
            drmPolicy = "SIGNED_HLS",
            originRegion = "France",
            audioLanguage = "FR",
            isLiveStream = true
        )

        val hlsItem = CastManager.buildCastMediaItem(
            video = hlsChannel,
            streamUrl = hlsChannel.hlsUrl,
            posterUrl = hlsChannel.thumbnailUrl
        )
        assertEquals("application/x-mpegURL", hlsItem.localConfiguration?.mimeType)
        assertEquals("Arte Direct", hlsItem.mediaMetadata.title.toString())
        assertEquals("Chaîne culturelle européenne en direct", hlsItem.mediaMetadata.description.toString())
        assertEquals(Uri.parse("https://cdn.talatio.film/posters/arte.jpg"), hlsItem.mediaMetadata.artworkUri)
        assertEquals(MediaMetadata.MEDIA_TYPE_TV_SHOW, hlsItem.mediaMetadata.mediaType)

        val mp4Movie = hlsChannel.copy(
            id = "vod_charade",
            title = "Charade",
            description = "Classique thriller 1963",
            category = "Thriller",
            hlsUrl = "https://cdn.talatio.film/vod/charade.mp4",
            isLiveStream = false
        )
        val mp4Item = CastManager.buildCastMediaItem(
            video = mp4Movie,
            streamUrl = mp4Movie.hlsUrl,
            posterUrl = "https://cdn.talatio.film/posters/charade.jpg",
            subtitles = listOf(
                SubtitleTrackInfo("fr", "Français", "https://cdn.talatio.film/subs/charade_fr.vtt"),
                SubtitleTrackInfo("en", "Anglais", "https://cdn.talatio.film/subs/charade_en.vtt")
            )
        )
        assertEquals("video/mp4", mp4Item.localConfiguration?.mimeType)
        assertEquals("Charade", mp4Item.mediaMetadata.title.toString())
        assertEquals("Classique thriller 1963", mp4Item.mediaMetadata.description.toString())
        assertEquals(MediaMetadata.MEDIA_TYPE_MOVIE, mp4Item.mediaMetadata.mediaType)
        assertEquals(2, mp4Item.localConfiguration?.subtitleConfigurations?.size)
        assertEquals("fr", mp4Item.localConfiguration?.subtitleConfigurations?.first()?.language)
    }

    @Test
    fun repositorySupportsFiveSimultaneousScreensAndChromecastRegistration() = runBlocking {
        assertEquals(5, TalatioConstants.MAX_SIMULTANEOUS_SESSIONS)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val client = OkHttpClient.Builder().build()
            val api = Retrofit.Builder()
                .baseUrl("https://api.talatio.film/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = { ApiEndpointValidation.Valid("https://api.talatio.film/", "api.talatio.film") },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client),
                networkConnectivityProvider = { false }
            )

            assertTrue(repo.getSubscriptionPlans().all { plan ->
                plan.features.any { it.contains("5 écrans simultanés") }
            })

            val initial = repo.getActiveSessions()
            assertEquals(2, initial.size)

            // Expand to 5/5 with Chromecast, Smart TV DLNA, and Tablet screens
            assertTrue(repo.registerCastScreenSession("Chromecast Salon", "Chromecast / Google TV", "Chromecast").isSuccess)
            assertTrue(repo.registerCastScreenSession("Chromecast Chambre", "Chromecast 4K", "Chromecast").isSuccess)
            assertTrue(repo.registerCastScreenSession("TV LG OLED", "Smart TV DLNA", "DLNA / UPnP").isSuccess)
            assertEquals(5, repo.activeSessions.value.size)

            // Re-casting to an already registered screen among 5/5 succeeds
            val recasted = repo.registerCastScreenSession("Chromecast Salon", "Chromecast / Google TV", "Chromecast")
            assertTrue(recasted.isSuccess)
            assertEquals(5, repo.activeSessions.value.size)

            // Connecting a 6th distinct screen is blocked with explicit 5/5 quota message
            val overflow = repo.registerCastScreenSession("Apple TV Bureau", "Media Box", "DLNA / UPnP")
            assertTrue(overflow.isFailure)
            assertTrue(overflow.exceptionOrNull()?.message.orEmpty().contains("5/5"))

            // Revoking one screen frees a slot for a new Cast target
            repo.revokeDeviceSession(repo.activeSessions.value.last().id)
            assertEquals(4, repo.activeSessions.value.size)
            assertTrue(repo.registerCastScreenSession("Chromecast Bureau", "Chromecast HD", "Chromecast").isSuccess)
            assertEquals(5, repo.activeSessions.value.size)
        } finally {
            db.close()
        }
    }
}
