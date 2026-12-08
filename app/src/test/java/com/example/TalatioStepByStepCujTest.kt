package com.example

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.domain.model.TalatioConstants
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioStepByStepCujTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun stepByStepEndToEndUserJourney() {
        // ETAPE 1 : Demarrage avec flux actifs en permanence, mention fixe & catalogue Room (>= 535 programmes)
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodesWithTag("hero_all_streams_active_badge")
                .fetchSemanticsNodes()
                .isNotEmpty() &&
                composeTestRule
                    .onAllNodesWithText("68 VOD + ", substring = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("TALATIO").assertIsDisplayed()
        composeTestRule.onNodeWithText("68 VOD + ", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Conception & Développement : Boniface-Gildas TEMBÉ, Villeurbanne 2026").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_all_streams_active_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("ABONNÉ").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_launch_film_button").assertIsDisplayed()

        // ETAPE 2 : Catalogue, filtres sources & recherche sans bouton 1-clic duplique
        composeTestRule.onNodeWithText("Catalogue").performClick()
        composeTestRule.waitForIdle()
        assertTrue(
            composeTestRule
                .onAllNodesWithTag("hero_activate_all_streams_button")
                .fetchSemanticsNodes()
                .isEmpty()
        )
        composeTestRule.onNodeWithTag("filter_source_plutotv_fr").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("programmes disponibles", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("catalogue_source_row")
            .performScrollToNode(hasTestTag("filter_source_free_tv_movies"))
        composeTestRule.onNodeWithTag("filter_source_free_tv_movies").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("programmes disponibles", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("catalogue_source_row")
            .performScrollToNode(hasTestTag("filter_source_all"))
        composeTestRule.onNodeWithTag("filter_source_all").performClick()
        composeTestRule.onNodeWithTag("catalogue_search_input").performTextInput("Charade")
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("video_card_vod_charade")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        // ETAPE 3 : Guide Direct TV (Zapping Bouquets) & lancement direct de chaine TV sans blocage
        composeTestRule.onNodeWithText("Direct TV").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Guide TV & Zapping Direct").assertIsDisplayed()
        composeTestRule.onNodeWithText("EN DIRECT 24/7").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_bouquet_row")
            .performScrollToNode(hasTestTag("live_bouquet_free_tv_movies"))
        composeTestRule.onNodeWithTag("live_bouquet_free_tv_movies").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_bouquet_row")
            .performScrollToNode(hasTestTag("live_bouquet_plutotv_fr"))
        composeTestRule.onNodeWithTag("live_bouquet_plutotv_fr").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_preview_play_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule
                .onAllNodesWithTag("player_live_badge")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        ensurePlayerControlsVisible()
        composeTestRule.onNodeWithTag("player_back_button").performClick()
        composeTestRule.waitForIdle()

        // ETAPE 4 : Lecture VOD Media3, signature HMAC-SHA256 & FLAG_SECURE
        composeTestRule.onNodeWithText("Accueil").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("hero_launch_film_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule
                .onAllNodesWithTag("player_controls_toggle_surface")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        ensurePlayerControlsVisible()
        val windowFlags = composeTestRule.activity.window.attributes.flags
        assertTrue((windowFlags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
        composeTestRule.onNodeWithText("Flux protégé HMAC • FLAG_SECURE").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_back_button").performClick()
        composeTestRule.waitForIdle()

        // ETAPE 5 : Deconnexion puis verification que les flux TV restent debloques en permanence
        composeTestRule.onNodeWithText("Mon Espace").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Déconnexion").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("profile_login_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeTestRule.onNodeWithText("Direct TV").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_preview_play_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule
                .onAllNodesWithTag("player_live_badge")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        ensurePlayerControlsVisible()
        composeTestRule.onNodeWithTag("player_back_button").performClick()
        composeTestRule.waitForIdle()

        // ETAPE 6 : Connexion Studio Admin & Verification KPIs
        composeTestRule.onNodeWithText("Mon Espace").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("profile_login_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("login_email_input").performTextInput(TalatioConstants.DEMO_ADMIN_EMAIL)
        composeTestRule.onNodeWithTag("login_password_input").performTextInput(TalatioConstants.DEMO_ADMIN_PASS)
        composeTestRule.onNodeWithTag("login_submit_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule
                .onAllNodesWithTag("open_admin_dashboard_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("open_admin_dashboard_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            composeTestRule
                .onAllNodesWithText("Programmes")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithText("Programmes").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_dashboard_list")
            .performScrollToNode(hasTestTag("admin_playlists_card"))
        composeTestRule.onNodeWithTag("admin_playlists_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Playlists M3U/M3U8 (11)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_execute_playlists_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("admin_dashboard_list")
            .performScrollToNode(hasTestTag("admin_playlists_card"))
    }

    private fun ensurePlayerControlsVisible() {
        if (composeTestRule.onAllNodesWithTag("player_back_button").fetchSemanticsNodes().isEmpty()) {
            composeTestRule.onNodeWithTag("player_controls_toggle_surface").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule
                    .onAllNodesWithTag("player_back_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }
    }
}
