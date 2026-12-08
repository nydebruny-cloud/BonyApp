package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.TalatioDatabase
import com.example.data.local.TalatioHealthPreferences
import com.example.data.playlist.DuplicateResolver
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.playlist.PlaylistFetchOutcome
import com.example.data.playlist.PlaylistHealthMonitor
import com.example.data.playlist.UrlNormalizer
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.TalatioApiService
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.example.domain.model.ChannelItem
import com.example.domain.model.DuplicateLevel
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.domain.model.TalatioConstants
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.BufferedReader
import java.io.File
import java.io.StringReader
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioIptvDedupAndHealthTest {

    @Test
    fun streamingM3uParserHandlesBomCrlfExtgrpRelativeUrlsAndIntraDuplicates() {
        val m3u = "\uFEFF#EXTM3U x-tvg-url=\"/epg/guide.xml\"\r\n" +
            "\r\n" +
            "# Commentaire libre\r\n" +
            "#EXTINF:-1 tvg-id=\"fr24.fr\" tvg-logo=\"logos/f24.png\" group-title=\"Information\",France 24\r\n" +
            "#EXTVLCOPT:http-user-agent=TalatioUA/1.0\r\n" +
            "streams/france24.m3u8\r\n" +
            "#EXTINF:-1,Chaîne Sans Attributs\r\n" +
            "#EXTGRP:Documentaires\r\n" +
            "https://cdn.example.org/doc.m3u8?utm_source=promo\r\n" +
            "#EXTINF:-1,Doublon Exact Flux\r\n" +
            "https://cdn.example.org/doc.m3u8?utm_source=other\r\n"

        val engine = M3uPlaylistSyncEngine(OkHttpClient())
        val parsed = engine.parseM3uReader(
            reader = BufferedReader(StringReader(m3u)),
            baseUrl = "https://iptv.example.com/lists/fr.m3u"
        )

        assertEquals("https://iptv.example.com/epg/guide.xml", parsed.epgUrl)
        assertEquals(2, parsed.entries.size)
        assertEquals(1, parsed.intraDuplicatesPurged)

        val first = parsed.entries[0]
        assertEquals("France 24", first.title)
        assertEquals("fr24.fr", first.tvgId)
        assertEquals("https://iptv.example.com/lists/logos/f24.png", first.tvgLogo)
        assertEquals("https://iptv.example.com/lists/streams/france24.m3u8", first.streamUrl)
        assertEquals("TalatioUA/1.0", first.userAgent)

        val second = parsed.entries[1]
        assertEquals("Documentaires", second.groupTitle)
        assertEquals("Chaîne Sans Attributs", second.title)
    }

    @Test
    fun streamingHttpSupportsEtag304RetriesAndMaxSizeLimit() = runBlocking {
        val callCounter = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/etag.m3u") -> {
                        if (req.header("If-None-Match") == "\"v2\"") {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(304)
                                .message("Not Modified")
                                .body("".toResponseBody())
                                .build()
                        } else {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("ETag", "\"v2\"")
                                .body("#EXTM3U\n#EXTINF:-1,Info\nhttps://stream.example.com/live.m3u8\n".toResponseBody())
                                .build()
                        }
                    }
                    path.endsWith("/flaky.m3u") -> {
                        val n = callCounter.incrementAndGet()
                        if (n <= 2) {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(503)
                                .message("Busy")
                                .body("retry".toResponseBody())
                                .build()
                        } else {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body("#EXTM3U\n#EXTINF:-1,Recovered\nhttps://stream.example.com/ok.m3u8\n".toResponseBody())
                                .build()
                        }
                    }
                    else -> {
                        val bigBody = "#EXTM3U\n" + "#EXTINF:-1,Big\nhttps://stream.example.com/big.m3u8\n".repeat(20)
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(bigBody.toResponseBody())
                            .build()
                    }
                }
            }
            .build()

        val engine = M3uPlaylistSyncEngine(client)

        val firstFetch = engine.fetchAndParsePlaylistWithStatus(
            playlistUrl = "https://mock.local/etag.m3u",
            sourcePlaylistKey = "etag_pl",
            defaultRegion = "France",
            defaultLanguage = "FR"
        )
        assertTrue(firstFetch is PlaylistFetchOutcome.Success)
        assertEquals("\"v2\"", (firstFetch as PlaylistFetchOutcome.Success).etag)

        val secondFetch = engine.fetchAndParsePlaylistWithStatus(
            playlistUrl = "https://mock.local/etag.m3u",
            sourcePlaylistKey = "etag_pl",
            defaultRegion = "France",
            defaultLanguage = "FR",
            etag = "\"v2\""
        )
        assertTrue(secondFetch is PlaylistFetchOutcome.NotModified)

        val retryFetch = engine.fetchAndParsePlaylistWithStatus(
            playlistUrl = "https://mock.local/flaky.m3u",
            sourcePlaylistKey = "flaky_pl",
            defaultRegion = "France",
            defaultLanguage = "FR"
        )
        assertTrue(retryFetch is PlaylistFetchOutcome.Success)
        assertEquals(3, callCounter.get())

        val oversized = engine.fetchAndParsePlaylistWithStatus(
            playlistUrl = "https://mock.local/huge.m3u",
            sourcePlaylistKey = "huge_pl",
            defaultRegion = "France",
            defaultLanguage = "FR",
            maxBytes = 128L
        )
        assertTrue(oversized is PlaylistFetchOutcome.InvalidContent)
    }

    @Test
    fun deduplicationCoversIdenticalEquivalentMirrorContentCrossCategoryAndPerformance() {
        val resolver = DuplicateResolver()

        // 1. Deux URLs identiques
        val url1 = "https://iptv-org.github.io/iptv/categories/news.m3u"
        val p1 = PlaylistSource("pl_a", "News A", url1, "Monde", "MULTI", id = UrlNormalizer.deterministicPlaylistId(UrlNormalizer.normalizePlaylistUrl(url1)), entryCount = 40, lastSyncedAtEpochMs = 200L, addedAtEpochMs = 100L)
        val p2 = PlaylistSource("pl_b", "News B", url1, "Monde", "MULTI", id = UrlNormalizer.deterministicPlaylistId(UrlNormalizer.normalizePlaylistUrl(url1)), entryCount = 10, lastSyncedAtEpochMs = 300L, addedAtEpochMs = 150L)

        val identicalRes = resolver.resolvePlaylistDuplicates(listOf(p1, p2), nowEpochMs = 5000L)
        assertEquals(1, identicalRes.mergedReassignments.size)
        val updatedB = identicalRes.updatedPlaylists.first { it.sourceKey == "pl_b" }
        assertEquals(PlaylistStates.mergedInto(p1.id), updatedB.state)
        assertTrue(identicalRes.logs.any { it.level == DuplicateLevel.PLAYLIST_URL.name && it.playlistId == p2.id })

        // 2. URLs équivalentes (?utm_source=x, www., slash final, ordre params, http/https)
        val eqA = UrlNormalizer.normalizePlaylistUrl("https://WWW.Example.com/list.m3u/?b=2&utm_source=x&fbclid=y&a=1")
        val eqB = UrlNormalizer.normalizePlaylistUrl("https://example.com/list.m3u?a=1&b=2")
        assertEquals(eqA, eqB)
        assertEquals(
            UrlNormalizer.schemeAgnosticKey(UrlNormalizer.normalizePlaylistUrl("http://mirror.org/tv.m3u/")),
            UrlNormalizer.schemeAgnosticKey(UrlNormalizer.normalizePlaylistUrl("https://www.mirror.org/tv.m3u?gclid=123"))
        )

        // 3. Deux playlists au contenu identique (contentHash) sous URLs différentes (http vs https miroir)
        val mirror1 = PlaylistSource("m1", "Miroir HTTPS", "https://cdn1.org/news.m3u", "Monde", "FR", id = "id_m1", entryCount = 85, contentHash = "hash_abc123", addedAtEpochMs = 100L)
        val mirror2 = PlaylistSource("m2", "Miroir HTTP", "http://cdn2.org/backup.m3u", "Monde", "FR", id = "id_m2", entryCount = 50, contentHash = "hash_abc123", addedAtEpochMs = 10L)
        val hashRes = resolver.resolvePlaylistDuplicates(listOf(mirror1, mirror2), nowEpochMs = 999L)
        assertEquals(1, hashRes.mergedReassignments.size)
        assertEquals(PlaylistStates.mergedInto("id_m1"), hashRes.updatedPlaylists.first { it.sourceKey == "m2" }.state)
        assertEquals(DuplicateLevel.PLAYLIST_CONTENT_HASH.name, hashRes.logs.first().level)

        // 4. Chaîne présente dans 2 catégories :
        //    - Même nom mais catégories et flux différents -> NE DOIT PAS fusionner par nom seul !
        //    - Même tvg-id OU même streamUrlNormalized -> DOIT fusionner et tracer les 2 sources
        val diffCat1 = ChannelItem("c1", null, "Arte HD", UrlNormalizer.normalizeChannelName("Arte HD"), "https://logo1.png", "Culture", "Documentaire", "https://cdn.org/arte_doc.m3u8", "https://cdn.org/arte_doc.m3u8", true, 100L, listOf("iptv_docs"))
        val diffCat2 = ChannelItem("c2", null, "Arte HD", UrlNormalizer.normalizeChannelName("Arte HD"), "https://logo2.png", "Info", "Information", "https://cdn.org/arte_news.m3u8", "https://cdn.org/arte_news.m3u8", true, 200L, listOf("iptv_news"))
        val sharedTvg = ChannelItem("c3", "france24.fr", "France 24", "france 24", "https://old.png", "Info", "Information", "https://cdn.org/f24_a.m3u8", "https://cdn.org/f24_a.m3u8", true, 100L, listOf("iptv_news"))
        val sharedTvgOtherCat = ChannelItem("c4", "france24.fr", "France 24 Monde", "france 24 monde", "https://fresh.png", "Général", "Généraliste", "https://cdn.org/f24_b.m3u8", "https://cdn.org/f24_b.m3u8", true, 500L, listOf("iptv_general"))

        val crossRes = resolver.deduplicateChannelsAcrossPlaylists(listOf(diffCat1, diffCat2, sharedTvg, sharedTvgOtherCat))
        assertEquals(3, crossRes.channels.size)
        val mergedF24 = crossRes.channels.first { it.tvgId == "france24.fr" }
        assertEquals("https://fresh.png", mergedF24.logoUrl)
        assertEquals(listOf("iptv_news", "iptv_general"), mergedF24.sourcePlaylistIds)

        // 5. Passage à l'échelle O(n) > 5 000 entrées
        val largeList = (0 until 6_000).map { i ->
            val mod = i % 3_000
            ChannelItem(
                id = "ch_$i",
                tvgId = "tvg_$mod",
                name = "Chaîne $mod",
                normalizedName = "chaine $mod",
                streamUrl = "https://stream.example.org/$mod.m3u8",
                streamUrlNormalized = "https://stream.example.org/$mod.m3u8",
                sourcePlaylistIds = listOf(if (i < 3000) "pl_1" else "pl_2")
            )
        }
        val t0 = System.nanoTime()
        val largeDedup = resolver.deduplicateChannelsAcrossPlaylists(largeList)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertEquals(3_000, largeDedup.channels.size)
        assertEquals(3_000, largeDedup.duplicateCount)
        assertTrue("Expected linear O(n) dedup under 1500ms, took ${elapsedMs}ms", elapsedMs < 1500L)
    }

    @Test
    fun repositoryImportTwiceIsIdempotentAndMergedPlaylistIsReversible() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TalatioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val mockM3uClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val body = "#EXTM3U x-tvg-url=\"https://epg.talatio.film/guide.xml\"\n" +
                        "#EXTINF:-1 tvg-id=\"ch1\" group-title=\"News\",Channel One\n" +
                        "https://cdn.talatio.film/ch1.m3u8\n" +
                        "#EXTINF:-1 tvg-id=\"ch2\" group-title=\"Music\",Channel Two\n" +
                        "https://cdn.talatio.film/ch2.m3u8\n"
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody())
                        .build()
                }
                .build()

            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val api = Retrofit.Builder()
                .baseUrl("http://127.0.0.1:1/")
                .client(mockM3uClient)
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
                playlistEngine = M3uPlaylistSyncEngine(mockM3uClient),
                channelDao = db.channelDao(),
                duplicateLogDao = db.duplicateLogDao()
            )

            // Seed idempotent des 11 playlists exécuté deux fois
            repo.ensurePlaylistsRegisteredAndUpdated()
            repo.ensurePlaylistsRegisteredAndUpdated()
            assertEquals(11, db.playlistDao().getAllPlaylists().size)

            // Import d'une même playlist deux fois de suite
            val res1 = repo.upsertAndExecutePlaylist("Custom Info", "https://custom.org/news.m3u", category = "Information")
            val res2 = repo.upsertAndExecutePlaylist("Custom Info", "https://www.custom.org/news.m3u/?utm_source=test", category = "Information")
            assertTrue(res1.isSuccess && res2.isSuccess)
            assertEquals(res1.getOrThrow().id, res2.getOrThrow().id)
            assertEquals(12, db.playlistDao().getAllPlaylists().size)

            // Création d'un miroir au contenu identique -> déclenche mergedInto:<id>, puis restauration réversible
            val mirrorRes = repo.upsertAndExecutePlaylist("Miroir Info", "https://mirror-custom.org/copy.m3u", category = "Information")
            assertTrue(mirrorRes.isSuccess)
            val allAfterMirror = db.playlistDao().getAllPlaylists()
            val mergedPl = allAfterMirror.firstOrNull { PlaylistStates.isMerged(it.state) }
            assertNotNull(mergedPl)

            val logsBeforeRestore = repo.duplicateLogs.first()
            assertTrue(logsBeforeRestore.any { it.playlistId == mergedPl!!.id && !it.restored })

            val restored = repo.restoreMergedPlaylist(mergedPl!!.id)
            assertTrue(restored.isSuccess)
            assertEquals(PlaylistStates.ACTIVE, restored.getOrThrow().state)
            assertTrue(restored.getOrThrow().enabled)

            val logsAfterRestore = repo.duplicateLogs.first()
            assertTrue(logsAfterRestore.any { it.playlistId == mergedPl.id && it.restored })
        } finally {
            db.close()
        }
    }

    @Test
    fun roomMigration3To4PreservesDataAndCircuitBreakerTripsAfterThreeFailures() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v3_v4_${System.nanoTime()}.db"
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Créer manuellement le schéma Room v3 avec données utilisateur existantes
        val v3Helper = object : SQLiteOpenHelper(context, dbName, null, 3) {
            override fun onCreate(sqLite: SQLiteDatabase) {
                sqLite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS videos (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        category TEXT NOT NULL,
                        thumbnailUrl TEXT NOT NULL,
                        hlsUrl TEXT NOT NULL,
                        playbackId TEXT NOT NULL,
                        durationSec INTEGER NOT NULL,
                        releaseYear INTEGER NOT NULL,
                        maturityRating TEXT NOT NULL,
                        director TEXT NOT NULL,
                        featured INTEGER NOT NULL,
                        trendingScore INTEGER NOT NULL,
                        published INTEGER NOT NULL,
                        drmPolicy TEXT NOT NULL,
                        originRegion TEXT NOT NULL,
                        audioLanguage TEXT NOT NULL,
                        isLiveStream INTEGER NOT NULL,
                        sourcePlaylist TEXT NOT NULL,
                        httpUserAgent TEXT,
                        httpReferrer TEXT,
                        playlistUrl TEXT
                    )
                    """.trimIndent()
                )
                sqLite.execSQL("CREATE INDEX IF NOT EXISTS index_videos_sourcePlaylist ON videos(sourcePlaylist)")
                sqLite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlists (
                        sourceKey TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        url TEXT NOT NULL,
                        defaultRegion TEXT NOT NULL,
                        defaultLanguage TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        channelCount INTEGER NOT NULL,
                        lastSyncedAtEpochMs INTEGER NOT NULL,
                        lastSyncStatus TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                sqLite.execSQL("CREATE TABLE IF NOT EXISTS favorites (videoId TEXT NOT NULL PRIMARY KEY, addedAtEpochMs INTEGER NOT NULL)")
                sqLite.execSQL("CREATE TABLE IF NOT EXISTS watch_progress (videoId TEXT NOT NULL PRIMARY KEY, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, updatedAtEpochMs INTEGER NOT NULL)")

                sqLite.execSQL(
                    "INSERT INTO playlists VALUES ('plutotv_fr', 'Pluto TV FR', '${TalatioConstants.PLAYLIST_PLUTO_FR_URL}', 'France', 'FR', 1, 149, 1000, 'OK')"
                )
                sqLite.execSQL("INSERT INTO favorites VALUES ('vod_charade', 123456)")
                sqLite.execSQL("INSERT INTO watch_progress VALUES ('vod_charade', 42000, 6800000, 123456)")
            }

            override fun onUpgrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int) = Unit
        }
        v3Helper.writableDatabase.close()

        val db = Room.databaseBuilder(context, TalatioDatabase::class.java, dbName)
            .addMigrations(TalatioDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val favs = db.favoriteDao().observeFavoriteIds().first()
            assertEquals(listOf("vod_charade"), favs)
            val progress = db.watchProgressDao().getProgress("vod_charade")
            assertEquals(42000L, progress?.positionMs)

            val failingHttp = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Internal Server Error")
                        .body("fail".toResponseBody())
                        .build()
                }
                .build()

            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val api = Retrofit.Builder()
                .baseUrl("http://127.0.0.1:1/")
                .client(failingHttp)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(TalatioApiService::class.java)

            val prefs = TalatioHealthPreferences(context)
            val monitor = PlaylistHealthMonitor(context, failingHttp, db.channelDao(), prefs)
            val repo = TalatioRepository(
                apiServiceProvider = { api },
                endpointValidationProvider = { ApiEndpointValidation.Valid("http://127.0.0.1:1/", "127.0.0.1") },
                videoDao = db.videoDao(),
                playlistDao = db.playlistDao(),
                favoriteDao = db.favoriteDao(),
                watchProgressDao = db.watchProgressDao(),
                vault = SecureVault(context),
                playlistEngine = M3uPlaylistSyncEngine(failingHttp),
                channelDao = db.channelDao(),
                duplicateLogDao = db.duplicateLogDao(),
                healthPreferences = prefs,
                healthMonitor = monitor
            )

            repo.ensurePlaylistsRegisteredAndUpdated()
            assertEquals(11, db.playlistDao().getAllPlaylists().size)

            // 3 échecs consécutifs déclenchent le coupe-circuit 6h
            repeat(3) {
                repo.executeSavedPlaylists(targetKeys = setOf("iptv_news"), bypassCircuitBreaker = true)
            }
            val newsEntity = db.playlistDao().getPlaylistByKey("iptv_news")!!
            assertEquals(3, newsEntity.consecutiveFailures)
            assertEquals(PlaylistStates.ERROR, newsEntity.state)
            assertTrue(monitor.isCircuitOpen(newsEntity))
            assertFalse(monitor.shouldAutoRefreshPlaylist(newsEntity, intervalHours = 6))
        } finally {
            db.close()
            dbFile.delete()
        }
    }
}
