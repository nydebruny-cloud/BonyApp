package com.example

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.TalatioDatabase
import com.example.data.local.toRoomEntity
import com.example.data.playlist.EmbeddedCatalogSeed
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.playlist.PlaylistFetchOutcome
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.ApiEndpointValidator
import com.example.data.remote.AuthHeaderInterceptor
import com.example.data.remote.NetworkFailureKind
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.example.domain.model.AuthSession
import com.example.domain.model.UserProfile
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioHardeningTests {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun buildConfigUrlValidationHandlesValidAndMalformedUrlsSafely() {
        assertEquals(
            "https://ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app/",
            BuildConfig.TALATIO_API_URL
        )
        assertEquals(
            BuildConfig.TALATIO_API_URL,
            com.example.di.TalatioAppContainer.BASE_URL
        )
        val buildConfigResult = ApiEndpointValidator.validate(BuildConfig.TALATIO_API_URL)
        assertTrue(buildConfigResult is ApiEndpointValidation.Valid)

        val emptyResult = ApiEndpointValidator.validate("   ")
        assertTrue(emptyResult is ApiEndpointValidation.Invalid)

        val badSchemeResult = ApiEndpointValidator.validate("ftp://invalid-host")
        assertTrue(badSchemeResult is ApiEndpointValidation.Invalid)

        val noHostResult = ApiEndpointValidator.validate("https://")
        assertTrue(noHostResult is ApiEndpointValidation.Invalid)
    }

    @Test
    fun secretApiRestOverridesFallbackAndPostgresUrlIsExcludedFromBuildConfig() {
        val buildConfigFields = BuildConfig::class.java.fields.map { it.name }.toSet()
        assertTrue(buildConfigFields.contains("API_REST"))
        assertFalse(buildConfigFields.contains("URL_PostgreSQL"))

        assertEquals(
            "https://api-talatio-prod.europe-west2.run.app/",
            com.example.di.NetworkModule.resolveBaseUrl(
                apiRest = "https://api-talatio-prod.europe-west2.run.app",
                fallbackUrl = BuildConfig.TALATIO_API_URL
            )
        )
        assertEquals(
            "https://api-talatio-prod.europe-west2.run.app/",
            com.example.di.NetworkModule.resolveBaseUrl(
                apiRest = "  https://api-talatio-prod.europe-west2.run.app/  ",
                fallbackUrl = BuildConfig.TALATIO_API_URL
            )
        )
        assertEquals(
            BuildConfig.TALATIO_API_URL,
            com.example.di.NetworkModule.resolveBaseUrl(
                apiRest = "YOUR_API_REST_URL",
                fallbackUrl = BuildConfig.TALATIO_API_URL
            )
        )
        assertEquals(
            BuildConfig.TALATIO_API_URL,
            com.example.di.NetworkModule.resolveBaseUrl(
                apiRest = "   ",
                fallbackUrl = BuildConfig.TALATIO_API_URL
            )
        )
    }

    @Test
    fun authHeaderInterceptorNeverLeaksBearerTokenToExternalHosts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = SecureVault(context)
        vault.saveSession(
            AuthSession(
                accessToken = "secret_jwt_token",
                refreshToken = "secret_refresh",
                user = UserProfile("u1", "test@talatio.film", "Test"),
                isStandaloneMode = true
            )
        )

        val recordedAuthHeaders = mutableMapOf<String, String?>()
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthHeaderInterceptor(vault) { "api.talatio.film" })
            .addInterceptor { chain ->
                val req = chain.request()
                recordedAuthHeaders[req.url.host] = req.header("Authorization")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()

        client.newCall(Request.Builder().url("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8").build()).execute().close()
        client.newCall(Request.Builder().url("https://iptv-org.github.io/iptv/categories/movies.m3u").build()).execute().close()
        client.newCall(Request.Builder().url("https://api.talatio.film/api/videos").build()).execute().close()

        assertNull(recordedAuthHeaders["raw.githubusercontent.com"])
        assertNull(recordedAuthHeaders["iptv-org.github.io"])
        assertEquals("Bearer secret_jwt_token", recordedAuthHeaders["api.talatio.film"])
    }

    @Test
    fun dnsTimeoutAndHttp404AreClassifiedAndTriggerFallbackWithRetry() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val seed = EmbeddedCatalogSeed.buildInitial517Catalog().take(10)
            db.videoDao().upsertVideos(seed.map { it.toRoomEntity() })

            var nextException: Throwable? = UnknownHostException("Unable to resolve host \"api.talatio.film\"")
            val failingClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val err = nextException
                    if (err != null) throw err
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("{}".toResponseBody())
                        .build()
                }
                .build()

            val api = Retrofit.Builder()
                .baseUrl("https://api.talatio.film/")
                .client(failingClient)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(TalatioApiService::class.java)

            val m3u404Client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("Not Found".toResponseBody())
                        .build()
                }
                .build()

            val m3uEngine = M3uPlaylistSyncEngine(m3u404Client)
            val m3uOutcome = m3uEngine.fetchAndParsePlaylistWithStatus(
                playlistUrl = "https://example.com/missing.m3u",
                sourcePlaylistKey = "missing",
                defaultRegion = "France",
                defaultLanguage = "FR"
            )
            assertTrue(m3uOutcome is PlaylistFetchOutcome.HttpFailure)
            assertEquals(404, (m3uOutcome as PlaylistFetchOutcome.HttpFailure).httpCode)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = { ApiEndpointValidation.Valid("https://api.talatio.film/", "api.talatio.film") },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = m3uEngine
            )

            // 1. DNS failure
            repo.refreshCatalogFromRemote(includeLiveM3u = false)
            assertEquals(NetworkFailureKind.DNS_RESOLUTION, repo.backendState.value.failureKind)
            assertTrue(repo.backendState.value.isFallbackActive)

            // 2. Retry -> Timeout failure
            nextException = SocketTimeoutException("connect timed out")
            val retry1 = repo.retryBackendConnection()
            assertEquals(NetworkFailureKind.TIMEOUT, retry1.failureKind)
            assertEquals(1, retry1.retryCount)
            assertTrue(retry1.isFallbackActive)

            // 3. Retry -> HTTP 503 Unavailable
            nextException = null
            val retry2 = repo.retryBackendConnection()
            assertEquals(NetworkFailureKind.SERVER_UNAVAILABLE, retry2.failureKind)
            assertEquals(2, retry2.retryCount)
            assertTrue(retry2.isFallbackActive)
        } finally {
            db.close()
        }
    }

    @Test
    fun http404SeedsLocal517CatalogTransparentlyWithoutCrash() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var requestedPath: String? = null
            val client404 = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    requestedPath = chain.request().url.encodedPath
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("Not Found".toResponseBody())
                        .build()
                }
                .build()

            val api = Retrofit.Builder()
                .baseUrl("https://ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app/")
                .client(client404)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = {
                    ApiEndpointValidation.Valid(
                        "https://ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app/",
                        "ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app"
                    )
                },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client404)
            )

            // Even on an empty Room database, HTTP 404 falls back transparently to the 517+ embedded catalog
            repo.refreshCatalogFromRemote(includeLiveM3u = false)

            assertEquals("/api/catalog", requestedPath)
            assertEquals(NetworkFailureKind.ENDPOINT_NOT_FOUND, repo.backendState.value.failureKind)
            assertTrue(repo.backendState.value.hasLocalCatalog)
            assertTrue(repo.backendState.value.isFallbackActive)
            assertTrue(repo.catalogVideos.first().size >= 517)
        } finally {
            db.close()
        }
    }

    @Test
    fun offlineConnectivityManagerShortCircuitsHttpAndUsesSingletonJson() = runBlocking {
        assertTrue(com.example.di.NetworkModule.json === com.example.di.NetworkModule.json)
        assertTrue(com.example.di.NetworkModule.json.configuration.ignoreUnknownKeys)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            var httpCalled = false
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    httpCalled = true
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("{}".toResponseBody())
                        .build()
                }
                .build()

            val api = Retrofit.Builder()
                .baseUrl("https://ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = {
                    ApiEndpointValidation.Valid(
                        "https://ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app/",
                        "ais-mob-peck3nw2tmx3334rmx4kdr-23430891304.europe-west2.run.app"
                    )
                },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client),
                networkConnectivityProvider = { false }
            )

            repo.refreshCatalogFromRemote(includeLiveM3u = false)

            assertFalse(httpCalled)
            assertTrue(repo.backendState.value.hasLocalCatalog)
            assertTrue(repo.backendState.value.isFallbackActive)
            assertTrue(repo.catalogVideos.first().size >= 517)
        } finally {
            db.close()
        }
    }

    @Test
    fun http401IsClassifiedAsUnauthorizedAndConcurrentColdStartSyncsCoalesceToSingleCall() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val requestCount = java.util.concurrent.atomic.AtomicInteger(0)
            var lastRequestedPath: String? = null
            val client401 = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    requestCount.incrementAndGet()
                    lastRequestedPath = chain.request().url.encodedPath
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(401)
                        .message("Unauthorized")
                        .body("""{"message":"No API key found in request"}""".toResponseBody())
                        .build()
                }
                .build()

            val api = Retrofit.Builder()
                .baseUrl("https://example.supabase.co/rest/v1/")
                .client(client401)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = {
                    ApiEndpointValidation.Valid(
                        "https://example.supabase.co/rest/v1/",
                        "example.supabase.co"
                    )
                },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client401)
            )

            // Simulate both TalatioApplication.initialize() and HomeScreenViewModel cold-start sync
            coroutineScope {
                launch {
                    repo.refreshCatalogFromRemote(includeLiveM3u = false, skipIfInitialChecked = true)
                }
                launch {
                    repo.refreshCatalogFromRemote(includeLiveM3u = false, skipIfInitialChecked = true)
                }
            }

            assertEquals(1, requestCount.get())
            assertEquals("/rest/v1/api/catalog", lastRequestedPath)
            assertEquals(NetworkFailureKind.UNAUTHORIZED, repo.backendState.value.failureKind)
            assertTrue(repo.backendState.value.hasLocalCatalog)
            assertTrue(repo.backendState.value.isFallbackActive)
            assertTrue(repo.catalogVideos.first().size >= 517)
        } finally {
            db.close()
        }
    }

    @Test
    fun supabaseAnonKeyHeaderAttachesOnlyToAllowedHostAndReplacesLocalDemoToken() = runBlocking {
        assertNull(com.example.di.NetworkModule.resolveSupabaseAnonKey("YOUR_SUPABASE_ANON_KEY"))
        assertNull(com.example.di.NetworkModule.resolveSupabaseAnonKey("   "))
        assertEquals("sb_test_key", com.example.di.NetworkModule.resolveSupabaseAnonKey(" \"Bearer sb_test_key\" "))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = SecureVault(context)
        vault.saveSession(
            AuthSession(
                accessToken = "jwt_perm_local_only",
                refreshToken = "jwt_refresh_perm_local_only",
                user = UserProfile("u1", "demo@talatio.film", "Demo"),
                isStandaloneMode = true
            )
        )

        var activeKey = "eyJhbGciOiJIUzI1NiJ9.eyJyb2xlIjoiYW5vbiJ9.sig"
        val headersByHost = mutableMapOf<String, Pair<String?, String?>>()
        val client = OkHttpClient.Builder()
            .addInterceptor(
                AuthHeaderInterceptor(
                    vault = vault,
                    allowedApiHostProvider = { "example.supabase.co" },
                    supabaseAnonKeyProvider = { activeKey }
                )
            )
            .addInterceptor { chain ->
                val req = chain.request()
                headersByHost[req.url.host] = req.header("apikey") to req.header("Authorization")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()

        // 1. Legacy Supabase anon JWT: sends both apikey and Bearer JWT, never local jwt_perm_
        client.newCall(Request.Builder().url("https://example.supabase.co/rest/v1/api/catalog").build()).execute().close()
        client.newCall(Request.Builder().url("https://iptv-org.github.io/iptv/index.m3u").build()).execute().close()
        assertEquals(activeKey to "Bearer $activeKey", headersByHost["example.supabase.co"])
        assertEquals(null to null, headersByHost["iptv-org.github.io"])

        // 2. Modern Supabase sb_publishable_* key: sends apikey only (no non-JWT Bearer header)
        activeKey = "sb_publishable_demo_key"
        client.newCall(Request.Builder().url("https://example.supabase.co/rest/v1/api/catalog").build()).execute().close()
        assertEquals("sb_publishable_demo_key" to null, headersByHost["example.supabase.co"])
    }

    @Test
    fun coldStartShowsCatalogFallbackAndErrorScreenWithRetryAndNoUnhandledCrash() {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodesWithTag("hero_all_streams_active_badge")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.waitForIdle()

        // Wait for initial API check to classify DNS/network failure & scroll LazyColumn to card
        val app = ApplicationProvider.getApplicationContext<TalatioApplication>()
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            app.container.repository.backendState.value.failureKind != NetworkFailureKind.NONE
        }
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasTestTag("backend_error_card"))
        composeTestRule.onNodeWithTag("backend_error_card").assertIsDisplayed()

        // Open full NetworkErrorScreen, trigger Retry, then return via Fallback button
        composeTestRule.onNodeWithTag("backend_open_error_screen_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("network_error_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("error_retry_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("error_fallback_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasTestTag("hero_launch_film_button"))
        composeTestRule.onNodeWithTag("hero_launch_film_button").assertIsDisplayed()

        // Verify logs were NOT suppressed and no fatal AndroidRuntime exception occurred
        val logs = ShadowLog.getLogs()
        assertFalse(logs.any { it.type == Log.ASSERT || it.tag == "AndroidRuntime" })
        assertTrue(logs.any { it.tag == "TalatioRepository" && it.type == Log.WARN })
    }
}
