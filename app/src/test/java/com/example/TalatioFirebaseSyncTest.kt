package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.CloudFavorite
import com.example.data.firebase.CloudPlaylist
import com.example.data.firebase.CloudSyncGateway
import com.example.data.firebase.CloudUserProfile
import com.example.data.firebase.CloudWatchProgress
import com.example.data.firebase.sanitizeFirestoreDocId
import com.example.data.local.TalatioDatabase
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.google.firebase.firestore.FieldValue
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioFirebaseSyncTest {

    @Test
    fun firebaseConfigResources_areGeneratedAndNonEmpty() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        val webClientId = context.getString(R.string.default_web_client_id)
        assertTrue(dbId.startsWith("ai-studio-android-"))
        assertTrue(webClientId.endsWith(".apps.googleusercontent.com"))
    }

    @Test
    fun firestoreModels_mapsAlignWithRulesAndExcludeDocumentId() {
        val profile = CloudUserProfile(
            id = "alice_1",
            userId = "alice_1",
            displayName = "Alice",
            email = null,
            photoUrl = null
        )
        val profileMap = profile.toCreateMap()
        assertFalse("id" in profileMap)
        assertFalse("email" in profileMap)
        assertFalse("photoUrl" in profileMap)
        assertEquals(FieldValue.serverTimestamp(), profileMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), profileMap["updatedAt"])

        val fav = CloudFavorite(
            id = "ch_arte_fr",
            userId = "alice_1",
            videoId = "ch_arte_fr",
            title = "Arte",
            liveStream = true,
            addedAtEpochMs = 1700000000000L
        )
        val favMap = fav.toCreateMap()
        assertFalse("id" in favMap)
        assertTrue("liveStream" in favMap)
        assertEquals(FieldValue.serverTimestamp(), favMap["createdAt"])

        val progressMap = CloudWatchProgress(
            id = "vod_charade",
            userId = "alice_1",
            videoId = "vod_charade",
            positionMs = 45000L,
            durationMs = 6780000L,
            updatedAtEpochMs = 1700000005000L
        ).toCreateMap()
        assertFalse("id" in progressMap)
        assertEquals(FieldValue.serverTimestamp(), progressMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), progressMap["updatedAt"])

        assertTrue(Regex("^[a-zA-Z0-9_\\-]+$").matches(sanitizeFirestoreDocId("ch.arte:fr/live")))
        assertEquals("ch_arte_fr", sanitizeFirestoreDocId("ch_arte_fr"))
    }

    @Test
    fun repository_mirrorsFavoritesAndMergesCloudData() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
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

            val fakeGateway = FakeCloudSyncGateway(uid = "alice_uid")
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
                duplicateLogDao = db.duplicateLogDao(),
                cloudSyncGateway = fakeGateway
            )

            repo.toggleFavorite("ch_arte_fr")
            assertTrue("ch_arte_fr" in fakeGateway.upsertedFavorites)

            repo.saveWatchProgress("vod_charade", 120_000L, 6_000_000L)
            assertEquals(120_000L, fakeGateway.upsertedProgress["vod_charade"])

            repo.mergeCloudFavorites(
                listOf(
                    CloudFavorite(
                        id = "ch_france24_fr",
                        userId = "alice_uid",
                        videoId = "ch_france24_fr",
                        title = "France 24",
                        liveStream = true,
                        addedAtEpochMs = 1700000099999L
                    )
                )
            )
            val favoritesAfterMerge = repo.favoriteIds.first()
            assertTrue("ch_france24_fr" in favoritesAfterMerge)
            assertTrue("ch_arte_fr" in favoritesAfterMerge)

            repo.mergeCloudPlaylists(
                listOf(
                    CloudPlaylist(
                        id = "pl_cloud_1",
                        userId = "alice_uid",
                        sourceKey = "pl_cloud_1",
                        name = "Cloud Sport",
                        url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
                        category = "Sport",
                        enabled = true
                    )
                )
            )
            assertTrue(repo.playlists.first().any { it.sourceKey == "pl_cloud_1" })
        } finally {
            db.close()
        }
    }

    private class FakeCloudSyncGateway(private val uid: String?) : CloudSyncGateway {
        val upsertedFavorites = mutableMapOf<String, Long>()
        val removedFavorites = mutableSetOf<String>()
        val upsertedProgress = mutableMapOf<String, Long>()

        override fun currentFirebaseUid(): String? = uid

        override suspend fun upsertFavorite(
            videoId: String,
            title: String?,
            isLiveStream: Boolean,
            addedAtEpochMs: Long
        ): Result<Unit> {
            upsertedFavorites[videoId] = addedAtEpochMs
            return Result.success(Unit)
        }

        override suspend fun removeFavorite(videoId: String): Result<Unit> {
            removedFavorites.add(videoId)
            upsertedFavorites.remove(videoId)
            return Result.success(Unit)
        }

        override suspend fun upsertWatchProgress(
            videoId: String,
            positionMs: Long,
            durationMs: Long,
            updatedAtEpochMs: Long
        ): Result<Unit> {
            upsertedProgress[videoId] = positionMs
            return Result.success(Unit)
        }

        override suspend fun upsertPlaylist(
            sourceKey: String,
            name: String,
            url: String,
            category: String,
            enabled: Boolean
        ): Result<Unit> = Result.success(Unit)

        override suspend fun deletePlaylist(sourceKey: String): Result<Unit> = Result.success(Unit)
    }
}
