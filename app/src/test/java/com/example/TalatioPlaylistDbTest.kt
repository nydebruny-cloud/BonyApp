package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlaylistRoomEntity
import com.example.data.local.TalatioDatabase
import com.example.data.local.toRoomEntity
import com.example.data.playlist.EmbeddedCatalogSeed
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.example.domain.model.TalatioConstants
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioPlaylistDbTest {

    private lateinit var db: TalatioDatabase
    private lateinit var repository: TalatioRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val okHttp = OkHttpClient()
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val api = Retrofit.Builder()
            .baseUrl("http://127.0.0.1:1/")
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TalatioApiService::class.java)

        repository = TalatioRepository(
            apiService = api,
            videoDao = db.videoDao(),
            playlistDao = db.playlistDao(),
            favoriteDao = db.favoriteDao(),
            watchProgressDao = db.watchProgressDao(),
            vault = SecureVault(context),
            playlistEngine = M3uPlaylistSyncEngine(okHttp)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun updatesExistingPlaylistsPersistsAllThreeAndLinksStreamsInRoom() = runBlocking {
        // Pre-seed legacy Pluto TV FR URL to verify in-place update
        db.playlistDao().upsertPlaylist(
            PlaylistRoomEntity(
                sourceKey = "plutotv_fr",
                name = "Legacy Pluto",
                url = "https://i.mjh.nz/PlutoTV/fr.m3u8",
                defaultRegion = "France",
                defaultLanguage = "FR"
            )
        )
        // Seed initial videos
        val seed = EmbeddedCatalogSeed.buildInitial517Catalog()
        db.videoDao().upsertVideos(seed.map { it.toRoomEntity() })

        repository.ensurePlaylistsRegisteredAndUpdated()
        repository.executeSavedPlaylists()

        val savedPlaylists = repository.playlists.first()
        val byKey = savedPlaylists.associateBy { it.sourceKey }

        assertEquals(TalatioConstants.PLAYLIST_IPTV_MOVIES_URL, byKey["iptv_movies"]?.url)
        assertEquals(TalatioConstants.PLAYLIST_PLUTO_FR_URL, byKey["plutotv_fr"]?.url)
        assertEquals(TalatioConstants.PLAYLIST_FREE_TV_MOVIES_URL, byKey["free_tv_movies"]?.url)

        assertTrue((byKey["iptv_movies"]?.channelCount ?: 0) >= 110)
        assertTrue((byKey["plutotv_fr"]?.channelCount ?: 0) >= 149)
        assertTrue((byKey["free_tv_movies"]?.channelCount ?: 0) >= 18)

        val linkedWithVideos = db.playlistDao().observePlaylistsWithVideos().first()
        val plutoRelation = linkedWithVideos.first { it.playlist.sourceKey == "plutotv_fr" }
        assertTrue(plutoRelation.videos.isNotEmpty())
        assertTrue(plutoRelation.videos.all { it.playlistUrl == TalatioConstants.PLAYLIST_PLUTO_FR_URL })

        val freeMoviesRelation = linkedWithVideos.first { it.playlist.sourceKey == "free_tv_movies" }
        assertTrue(freeMoviesRelation.videos.isNotEmpty())
        assertTrue(freeMoviesRelation.videos.all { it.playlistUrl == TalatioConstants.PLAYLIST_FREE_TV_MOVIES_URL })
    }
}
