package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.TalatioDatabase
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioFavoritesTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun repository_toggleAndMoveFavoriteUp_persistsAndRanksChannels() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val client = OkHttpClient.Builder().build()
            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val api = Retrofit.Builder()
                .baseUrl("http://127.0.0.1:1/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(TalatioApiService::class.java)

            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = { ApiEndpointValidation.Valid("http://127.0.0.1:1/", "127.0.0.1") },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(client),
                channelDao = db.channelDao(),
                duplicateLogDao = db.duplicateLogDao()
            )

            repo.toggleFavorite("ch_arte_fr")
            repo.toggleFavorite("ch_france24_fr")

            val orderedAfterAdd = repo.favoriteIds.first().toList()
            assertEquals(listOf("ch_france24_fr", "ch_arte_fr"), orderedAfterAdd)

            // Promote the second favorite to rank #1
            repo.moveFavoriteUp("ch_arte_fr")
            val orderedAfterMove = repo.favoriteIds.first().toList()
            assertEquals(listOf("ch_arte_fr", "ch_france24_fr"), orderedAfterMove)

            // Toggle removes favorite cleanly
            repo.toggleFavorite("ch_france24_fr")
            val remaining = repo.favoriteIds.first()
            assertTrue("ch_arte_fr" in remaining)
            assertFalse("ch_france24_fr" in remaining)
        } finally {
            db.close()
        }
    }

    @Test
    fun ui_starChannelInLiveTv_displaysFavoritesTabHomeRailAndEmptyState() {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodesWithTag("hero_launch_film_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.waitForIdle()

        // Go to Direct TV
        composeTestRule.onNodeWithText("Direct TV").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("live_preview_favorite_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        // Open Favoris tab first -> should show empty state
        composeTestRule.onNodeWithTag("live_bouquet_favorites").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("live_favorites_empty_state")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("live_favorites_empty_state").assertIsDisplayed()

        val favHomeRailTitle = composeTestRule.activity.getString(R.string.favorites_home_rail_title)

        // Return to TNT France and star the preview channel
        composeTestRule.onNodeWithTag("live_favorites_browse_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("live_preview_favorite_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("live_preview_favorite_button").performClick()
        composeTestRule.waitForIdle()

        // Switch to Favoris tab and confirm 1 favorite channel is displayed
        composeTestRule.onNodeWithTag("live_bouquet_favorites").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Favoris (1)")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("live_channels_lazy_column")
            .performScrollToNode(hasText("#1"))
        composeTestRule.onNodeWithText("#1").assertIsDisplayed()

        // Check Home screen shows the Favorites horizontal rail
        composeTestRule.onNodeWithText("Accueil").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasText(favHomeRailTitle))
        composeTestRule.onNodeWithText(favHomeRailTitle).assertIsDisplayed()

        // Check Catalogue screen Favoris filter
        composeTestRule.onNodeWithText("Catalogue").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("filter_source_favorites").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("1 programmes disponibles")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        // Unstar from Direct TV Favoris tab and confirm empty state returns
        composeTestRule.onNodeWithText("Direct TV").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_bouquet_favorites").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_channels_lazy_column")
            .performScrollToNode(hasTestTag("live_preview_favorite_button"))
        composeTestRule.onNodeWithTag("live_preview_favorite_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("live_favorites_empty_state")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("live_favorites_empty_state").assertIsDisplayed()
    }
}
