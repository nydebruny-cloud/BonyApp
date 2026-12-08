package com.example

import com.example.data.playlist.EmbeddedCatalogSeed
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.security.HmacValidator
import com.example.data.security.PasswordPolicyValidator
import com.example.domain.model.TalatioConstants
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalatioCoreTests {

    @Test
    fun embeddedCatalogAndDefaultPlaylistsAreCompleteAndLinked() {
        val engine = M3uPlaylistSyncEngine(OkHttpClient())
        val raw = EmbeddedCatalogSeed.buildInitial517Catalog()
        val deduped = engine.deduplicateVideos(raw)
        assertEquals(535, deduped.size)
        assertTrue(deduped.all { it.category in TalatioConstants.CATEGORIES })
        assertTrue(deduped.all { it.originRegion in TalatioConstants.REGIONS })
        assertEquals(149, deduped.count { it.sourcePlaylist == "plutotv_fr" })
        assertEquals(110, deduped.count { it.sourcePlaylist == "iptv_movies" })
        assertEquals(18, deduped.count { it.sourcePlaylist == "free_tv_movies" })

        val playlists = EmbeddedCatalogSeed.buildDefaultPlaylists()
        val urls = playlists.map { it.url }.toSet()
        assertTrue("https://iptv-org.github.io/iptv/categories/movies.m3u" in urls)
        assertTrue("https://raw.githubusercontent.com/BuddyChewChew/app-m3u-generator/main/playlists/plutotv_fr.m3u" in urls)
        assertTrue("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_zz_movies.m3u8" in urls)
        assertTrue(deduped.filter { it.isLiveStream }.all { !it.playlistUrl.isNullOrBlank() })
    }

    @Test
    fun m3uParserExtractsVlcOptsAndDeduplicatesUrls() {
        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="arte.fr" tvg-logo="https://example.com/arte.png" group-title="TNT France",Arte
            #EXTVLCOPT:http-user-agent=TalatioAgent/1.0
            #EXTVLCOPT:http-referrer=https://arte.tv/
            https://stream.example.com/arte/index.m3u8
            #EXTINF:-1 tvg-id="arte.dup" group-title="TNT France",Arte Duplicate
            https://stream.example.com/arte/index.m3u8
            #EXTINF:-1 tvg-id="rtl9.fr" group-title="Cinéma",RTL9
            http://stream.example.com/rtl9/live.m3u8
        """.trimIndent()

        val parsed = M3uPlaylistSyncEngine(OkHttpClient()).parseM3uContent(sampleM3u)
        assertEquals(2, parsed.size)
        assertEquals("Arte", parsed[0].title)
        assertEquals("TalatioAgent/1.0", parsed[0].userAgent)
        assertEquals("https://arte.tv/", parsed[0].referrer)
        assertEquals("RTL9", parsed[1].title)
    }

    @Test
    fun hmacStreamSigningAndPasswordPolicyWorkCorrectly() {
        val secret = "test_secret_2026"
        val (_, token, expires) = HmacValidator.buildSignedStreamUrl(
            baseUrl = "https://cdn.talatio.film/charade.mp4",
            videoId = "vod_charade",
            ttlSeconds = 600L,
            secret = secret
        )
        assertTrue(HmacValidator.verifySignature("vod_charade", expires, token, secret))
        assertFalse(HmacValidator.verifySignature("vod_other", expires, token, secret))

        assertFalse(PasswordPolicyValidator.evaluate("short123").isValid)
        assertTrue(PasswordPolicyValidator.evaluate(TalatioConstants.DEMO_SUBSCRIBER_PASS).isValid)
    }
}
