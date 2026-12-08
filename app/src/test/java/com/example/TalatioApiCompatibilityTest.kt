package com.example

import android.content.Context
import android.security.NetworkSecurityPolicy
import androidx.annotation.OptIn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.TalatioDatabase
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.ApiEndpointValidator
import com.example.data.remote.TalatioApiService
import com.example.data.security.SecureVault
import com.example.data.repository.TalatioRepository
import com.example.domain.model.DrmInfo
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.VideoItem
import com.example.player.TalatioPlayerFactory
import com.example.ui.screens.CatalogueScreen
import com.example.ui.theme.TalatioTheme
import com.example.ui.viewmodel.CatalogueFilterState
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioApiCompatibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun wrappedDataVideosPayloadAndRelativePostersParseAndPersistInRoom() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val apiBase = "http://10.0.2.2:3000/"
            val videosJsonArray = (1..350).joinToString(",") { idx ->
                val scheme = if (idx % 2 == 0) "http" else "https"
                """
                {
                  "id": "api_vid_$idx",
                  "title": "Film Archive #$idx",
                  "description": null,
                  "category": "Thriller & Film Noir",
                  "thumbnailUrl": "/posters/pd-charade-$idx.jpg",
                  "hlsUrl": "$scheme://10.0.2.2:3000/streams/film_$idx/master.m3u8",
                  "durationSec": 5400,
                  "releaseYear": 1963,
                  "maturityRating": "TP",
                  "director": "Stanley Donen",
                  "featured": ${idx == 1},
                  "trendingScore": ${100 - (idx % 50)},
                  "published": true,
                  "isLiveStream": false
                }
                """.trimIndent()
            }
            val payloadJson = """{"data":{"videos":[$videosJsonArray]}}"""

            val client = OkHttpClient.Builder()
                .connectionSpecs(
                    listOf(
                        ConnectionSpec.MODERN_TLS,
                        ConnectionSpec.COMPATIBLE_TLS,
                        ConnectionSpec.CLEARTEXT
                    )
                )
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(payloadJson.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()

            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val api = Retrofit.Builder()
                .baseUrl(apiBase)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = { ApiEndpointValidation.Valid(apiBase, "10.0.2.2") },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client)
            )

            repo.refreshCatalogFromRemote(includeLiveM3u = false)

            val stored = repo.catalogVideos.first()
            assertEquals(350, stored.size)
            val firstVideo = stored.first { it.id == "api_vid_1" }
            assertEquals(
                "http://10.0.2.2:3000/posters/pd-charade-1.jpg",
                firstVideo.thumbnailUrl
            )
            assertEquals(
                "https://10.0.2.2:3000/streams/film_1/master.m3u8",
                firstVideo.hlsUrl
            )
            val secondVideo = stored.first { it.id == "api_vid_2" }
            assertEquals(
                "http://10.0.2.2:3000/streams/film_2/master.m3u8",
                secondVideo.hlsUrl
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun relativeThumbnailUrlsResolveWithBuildConfigAndCustomBaseUrl() {
        val expectedWithBuildConfig = "${BuildConfig.TALATIO_API_URL.trimEnd('/')}/posters/pd-charade-1963.jpg"
        assertEquals(
            expectedWithBuildConfig,
            ApiEndpointValidator.resolveMediaUrl("/posters/pd-charade-1963.jpg", BuildConfig.TALATIO_API_URL)
        )
        assertEquals(
            "http://localhost:3000/posters/pd-charade-1963.jpg",
            ApiEndpointValidator.resolveMediaUrl("/posters/pd-charade-1963.jpg", "http://localhost:3000")
        )
        assertEquals(
            "https://cdn.example.org/poster.jpg",
            ApiEndpointValidator.resolveMediaUrl("https://cdn.example.org/poster.jpg", "http://localhost:3000/")
        )
    }

    @OptIn(UnstableApi::class)
    @Test
    fun cleartextHttpHlsStreamsArePermittedAndBuiltByExoPlayerFactory() {
        assertTrue(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as TalatioApplication
        assertTrue(
            app.container.publicOkHttpClient.connectionSpecs.any { !it.isTls }
        )

        val playbackInfo = StreamPlaybackInfo(
            videoId = "vod_http_test",
            streamUrl = "http://10.0.2.2:3000/streams/charade/master.m3u8",
            expires = 9999999999L,
            token = "tok",
            isLiveStream = false,
            drm = DrmInfo("signed_hls", null),
            subtitles = emptyList()
        )
        val mediaSource = TalatioPlayerFactory.buildMediaSource(
            playbackInfo,
            app.container.publicOkHttpClient
        )
        assertTrue(mediaSource is HlsMediaSource)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun catalogueLazyColumnPaginatesLargeListsProgressively() {
        val sampleVideos = (1..95).map { idx ->
            VideoItem(
                id = "pag_$idx",
                title = "Film Paginé #$idx",
                description = "Description #$idx",
                category = "Thriller & Film Noir",
                thumbnailUrl = "/posters/film_$idx.jpg",
                hlsUrl = "http://10.0.2.2:3000/hls/$idx.m3u8",
                playbackId = "pb_$idx",
                durationSec = 5400,
                releaseYear = 1963,
                maturityRating = "TP",
                director = "Talatio",
                featured = idx == 1,
                trendingScore = 100 - idx,
                published = true,
                drmPolicy = "signed_hls",
                originRegion = "France",
                audioLanguage = "FR",
                isLiveStream = false,
                sourcePlaylist = "vod"
            )
        }

        composeRule.setContent {
            TalatioTheme {
                CatalogueScreen(
                    videos = sampleVideos,
                    filterState = CatalogueFilterState(),
                    session = null,
                    favoriteIds = emptySet(),
                    watchProgressMap = emptyMap(),
                    isSyncingPlaylists = false,
                    onQueryChange = {},
                    onSourceSelect = {},
                    onRegionSelect = {},
                    onCategorySelect = {},
                    onSortSelect = {},
                    onSyncLiveM3u = {},
                    onVideoClick = {},
                    onToggleFavorite = {},
                    onOpenProfile = {}
                )
            }
        }

        composeRule.onNodeWithTag("catalogue_lazy_column").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithTag("video_card_pag_1").fetchSemanticsNodes().isNotEmpty()
        )
        // Item 95 is beyond the initial 40-item page before scrolling/loading more
        assertTrue(
            composeRule.onAllNodesWithTag("video_card_pag_95").fetchSemanticsNodes().isEmpty()
        )

        // Scrolling toward the bottom triggers progressive page increments (40 -> 80 -> 95)
        composeRule.onNodeWithTag("catalogue_lazy_column")
            .performScrollToNode(hasTestTag("video_card_pag_40"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalogue_lazy_column")
            .performScrollToNode(hasTestTag("video_card_pag_80"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalogue_lazy_column")
            .performScrollToNode(hasTestTag("video_card_pag_95"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_card_pag_95").assertIsDisplayed()
    }
}
