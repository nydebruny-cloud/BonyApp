package com.example.data.playlist

import android.util.Log
import com.example.data.remote.ApiEndpointValidator
import com.example.data.remote.NetworkFailureKind
import com.example.domain.model.ChannelItem
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.StringReader
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ParsedM3uEntry(
    val title: String,
    val streamUrl: String,
    val tvgId: String?,
    val tvgLogo: String?,
    val groupTitle: String?,
    val userAgent: String?,
    val referrer: String?
)

data class StreamingM3uParseResult(
    val epgUrl: String?,
    val entries: List<ParsedM3uEntry>,
    val intraDuplicatesPurged: Int,
    val bytesRead: Long
)

sealed interface PlaylistFetchOutcome {
    data class Success(
        val items: List<VideoItem>,
        val channels: List<ChannelItem>,
        val httpCode: Int,
        val resolvedUrl: String = "",
        val etag: String? = null,
        val lastModified: String? = null,
        val contentHash: String = "",
        val epgUrl: String? = null,
        val intraDuplicatesPurged: Int = 0,
        val bytesRead: Long = 0L
    ) : PlaylistFetchOutcome

    data class NotModified(
        val resolvedUrl: String,
        val etag: String?,
        val lastModified: String?
    ) : PlaylistFetchOutcome

    data class HttpFailure(val httpCode: Int, val message: String) : PlaylistFetchOutcome
    data class NetworkFailure(val kind: NetworkFailureKind, val message: String) : PlaylistFetchOutcome
    data class InvalidContent(val message: String) : PlaylistFetchOutcome
}

private class BoundedByteCountingInputStream(
    private val delegate: InputStream,
    private val maxBytes: Long
) : InputStream() {
    var totalBytesRead: Long = 0L
        private set

    override fun read(): Int {
        val b = delegate.read()
        if (b != -1) {
            totalBytesRead += 1L
            if (totalBytesRead > maxBytes) {
                throw PlaylistSizeLimitExceededException(maxBytes)
            }
        }
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = delegate.read(b, off, len)
        if (count > 0) {
            totalBytesRead += count.toLong()
            if (totalBytesRead > maxBytes) {
                throw PlaylistSizeLimitExceededException(maxBytes)
            }
        }
        return count
    }

    override fun close() {
        delegate.close()
    }
}

class PlaylistSizeLimitExceededException(val maxBytes: Long) :
    IOException("Taille de playlist supérieure à la limite configurée (${maxBytes / (1024 * 1024)} Mo).")

class M3uPlaylistSyncEngine(
    private val okHttpClient: OkHttpClient
) {
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)=("([^"]*)"|'([^']*)'|([^\s,]*))""")

    private val streamingClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun parseM3uContent(
        content: String,
        baseUrl: String = "",
        maxItems: Int = Int.MAX_VALUE
    ): List<ParsedM3uEntry> {
        return BufferedReader(StringReader(content)).use { reader ->
            parseM3uReader(reader, baseUrl = baseUrl, maxItems = maxItems).entries
        }
    }

    fun parseM3uReader(
        reader: BufferedReader,
        baseUrl: String = "",
        maxItems: Int = Int.MAX_VALUE,
        onLineBytesRead: ((Long) -> Unit)? = null
    ): StreamingM3uParseResult {
        val entries = mutableListOf<ParsedM3uEntry>()
        val seenUrls = HashSet<String>()
        var intraDuplicates = 0
        var epgUrl: String? = null
        var approxBytes = 0L

        var currentTitle = ""
        var currentTvgId: String? = null
        var currentLogo: String? = null
        var currentGroup: String? = null
        var currentUserAgent: String? = null
        var currentReferrer: String? = null
        var expectUrl = false
        var lineIndex = 0

        while (true) {
            val rawLine = reader.readLine() ?: break
            approxBytes += rawLine.length + 1L
            if (lineIndex % 200 == 0) {
                onLineBytesRead?.invoke(approxBytes)
            }

            // Suppression transparente du BOM UTF-8 sur la première ligne
            val sanitized = if (lineIndex == 0) rawLine.removePrefix("\uFEFF") else rawLine
            lineIndex++
            val line = sanitized.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = parseAttributes(line)
                    val rawEpg = attrs["x-tvg-url"] ?: attrs["url-tvg"]
                    if (!rawEpg.isNullOrBlank()) {
                        epgUrl = UrlNormalizer.resolveRelativeUrl(baseUrl, rawEpg)
                    }
                }

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    currentUserAgent = null
                    currentReferrer = null
                    val commaIndex = line.lastIndexOf(',')
                    val metaPart = if (commaIndex > 0) line.substring(0, commaIndex) else line
                    currentTitle = if (commaIndex > 0) line.substring(commaIndex + 1).trim() else "Chaîne Direct"

                    val attrs = parseAttributes(metaPart)
                    currentTvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                    currentLogo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }?.let { rawLogo ->
                        UrlNormalizer.resolveRelativeUrl(baseUrl, rawLogo)
                    }
                    currentGroup = attrs["group-title"]?.takeIf { it.isNotBlank() }
                    expectUrl = true
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(":", "").trim()
                    if (grp.isNotBlank()) {
                        currentGroup = grp
                    }
                }

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":", "").trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) -> {
                            currentUserAgent = opt.substringAfter("=").trim()
                        }
                        opt.startsWith("http-referrer=", ignoreCase = true) -> {
                            currentReferrer = opt.substringAfter("=").trim()
                        }
                    }
                }

                line.startsWith("#") -> Unit

                expectUrl -> {
                    val resolvedUrl = UrlNormalizer.resolveRelativeUrl(baseUrl, line)
                    if (resolvedUrl.startsWith("http://", ignoreCase = true) ||
                        resolvedUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        val normalized = UrlNormalizer.normalizeStreamUrl(resolvedUrl)
                        if (seenUrls.add(normalized)) {
                            if (entries.size < maxItems) {
                                entries.add(
                                    ParsedM3uEntry(
                                        title = currentTitle.ifBlank { "Flux Direct" },
                                        streamUrl = resolvedUrl,
                                        tvgId = currentTvgId,
                                        tvgLogo = currentLogo,
                                        groupTitle = currentGroup,
                                        userAgent = currentUserAgent,
                                        referrer = currentReferrer
                                    )
                                )
                            }
                        } else {
                            intraDuplicates++
                        }
                    }
                    expectUrl = false
                }
            }
        }
        onLineBytesRead?.invoke(approxBytes)
        return StreamingM3uParseResult(
            epgUrl = epgUrl,
            entries = entries,
            intraDuplicatesPurged = intraDuplicates,
            bytesRead = approxBytes
        )
    }

    private fun parseAttributes(line: String): Map<String, String> {
        val map = HashMap<String, String>()
        attrRegex.findAll(line).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[3].ifEmpty {
                match.groupValues[4].ifEmpty { match.groupValues[5] }
            }.trim()
            if (value.isNotEmpty()) {
                map[key] = value
            }
        }
        return map
    }

    suspend fun fetchAndParsePlaylistWithStatus(
        playlistUrl: String,
        sourcePlaylistKey: String,
        defaultRegion: String,
        defaultLanguage: String,
        playlistCategory: String = "Généraliste",
        etag: String? = null,
        lastModified: String? = null,
        maxItems: Int = 500,
        maxBytes: Long = TalatioConstants.DEFAULT_MAX_PLAYLIST_BYTES,
        onBytesProgress: ((Long) -> Unit)? = null
    ): PlaylistFetchOutcome = withContext(Dispatchers.IO) {
        var attempt = 0
        var lastOutcome: PlaylistFetchOutcome? = null

        while (attempt <= 2) {
            currentCoroutineContext().ensureActive()
            val attemptOutcome = executeSingleStreamingFetch(
                playlistUrl = playlistUrl,
                sourcePlaylistKey = sourcePlaylistKey,
                defaultRegion = defaultRegion,
                defaultLanguage = defaultLanguage,
                playlistCategory = playlistCategory,
                etag = etag,
                lastModified = lastModified,
                maxItems = maxItems,
                maxBytes = maxBytes,
                onBytesProgress = onBytesProgress
            )
            lastOutcome = attemptOutcome

            val shouldRetry = when (attemptOutcome) {
                is PlaylistFetchOutcome.NetworkFailure -> true
                is PlaylistFetchOutcome.HttpFailure -> attemptOutcome.httpCode in 500..599 || attemptOutcome.httpCode == 429
                else -> false
            }
            if (!shouldRetry || attempt == 2) {
                return@withContext attemptOutcome
            }
            val backoffMs = 1000L shl attempt // 1000ms, 2000ms
            delay(backoffMs)
            attempt++
        }
        lastOutcome ?: PlaylistFetchOutcome.NetworkFailure(NetworkFailureKind.NETWORK_IO, "Échec de téléchargement")
    }

    private suspend fun executeSingleStreamingFetch(
        playlistUrl: String,
        sourcePlaylistKey: String,
        defaultRegion: String,
        defaultLanguage: String,
        playlistCategory: String,
        etag: String?,
        lastModified: String?,
        maxItems: Int,
        maxBytes: Long,
        onBytesProgress: ((Long) -> Unit)?
    ): PlaylistFetchOutcome {
        return try {
            val requestBuilder = Request.Builder()
                .url(playlistUrl)
                .header("User-Agent", "TALATIO-FILM-Android/1.0 (ExoPlayer; Media3)")
                .header("Accept", "*/*")
            if (!etag.isNullOrBlank()) {
                requestBuilder.header("If-None-Match", etag)
            }
            if (!lastModified.isNullOrBlank()) {
                requestBuilder.header("If-Modified-Since", lastModified)
            }

            streamingClient.newCall(requestBuilder.build()).execute().use { response ->
                val resolvedUrl = response.request.url.toString()
                val respEtag = response.header("ETag") ?: etag
                val respLastModified = response.header("Last-Modified") ?: lastModified

                if (response.code == 304) {
                    return PlaylistFetchOutcome.NotModified(
                        resolvedUrl = resolvedUrl,
                        etag = respEtag,
                        lastModified = respLastModified
                    )
                }

                if (!response.isSuccessful) {
                    Log.w(TAG, "Playlist HTTP ${response.code} for $playlistUrl")
                    return PlaylistFetchOutcome.HttpFailure(response.code, "HTTP ${response.code}")
                }

                val body = response.body ?: return PlaylistFetchOutcome.InvalidContent("Réponse vide")
                val declaredLength = body.contentLength()
                if (declaredLength > maxBytes) {
                    return PlaylistFetchOutcome.InvalidContent(
                        "Playlist trop volumineuse (${declaredLength / (1024 * 1024)} Mo > ${maxBytes / (1024 * 1024)} Mo)"
                    )
                }

                val digest = MessageDigest.getInstance("SHA-256")
                val countingStream = BoundedByteCountingInputStream(body.byteStream(), maxBytes)
                val digestStream = DigestInputStream(countingStream, digest)

                val parseResult = BufferedReader(InputStreamReader(digestStream, Charsets.UTF_8)).use { reader ->
                    parseM3uReader(
                        reader = reader,
                        baseUrl = resolvedUrl,
                        maxItems = maxItems,
                        onLineBytesRead = { _ -> onBytesProgress?.invoke(countingStream.totalBytesRead) }
                    )
                }

                if (parseResult.entries.isEmpty()) {
                    return PlaylistFetchOutcome.InvalidContent("Contenu M3U vide ou invalide")
                }

                val contentHash = digest.digest().joinToString("") { "%02x".format(it) }
                val now = System.currentTimeMillis()
                val videos = ArrayList<VideoItem>(parseResult.entries.size)
                val channels = ArrayList<ChannelItem>(parseResult.entries.size)

                parseResult.entries.forEachIndexed { idx, entry ->
                    val normalizedStream = UrlNormalizer.normalizeStreamUrl(entry.streamUrl)
                    val channelId = UrlNormalizer.deterministicChannelId(normalizedStream)
                    val mappedCategory = mapGroupToCategory(entry.groupTitle, entry.title, playlistCategory)
                    val videoId = "${sourcePlaylistKey}_${channelId.removePrefix("ch_")}"

                    videos.add(
                        VideoItem(
                            id = videoId,
                            title = entry.title,
                            description = "Diffusion en direct 24/7 — Bouquet ${entry.groupTitle ?: playlistCategory}. Flux optimisé Media3 HLS.",
                            category = mappedCategory,
                            thumbnailUrl = entry.tvgLogo ?: "",
                            hlsUrl = entry.streamUrl,
                            playbackId = entry.tvgId ?: channelId,
                            durationSec = 0,
                            releaseYear = 2026,
                            maturityRating = "TP",
                            director = entry.groupTitle ?: playlistCategory,
                            featured = idx < 2,
                            trendingScore = (92 - (idx % 40)).coerceAtLeast(45),
                            published = true,
                            drmPolicy = TalatioConstants.DRM_SIGNED_HLS,
                            originRegion = inferRegion(sourcePlaylistKey, entry.groupTitle, defaultRegion),
                            audioLanguage = defaultLanguage,
                            isLiveStream = true,
                            sourcePlaylist = sourcePlaylistKey,
                            httpUserAgent = entry.userAgent,
                            httpReferrer = entry.referrer,
                            playlistUrl = resolvedUrl
                        )
                    )

                    channels.add(
                        ChannelItem(
                            id = channelId,
                            tvgId = entry.tvgId,
                            name = entry.title,
                            normalizedName = UrlNormalizer.normalizeChannelName(entry.title),
                            logoUrl = entry.tvgLogo ?: "",
                            groupTitle = entry.groupTitle,
                            category = mappedCategory,
                            streamUrl = entry.streamUrl,
                            streamUrlNormalized = normalizedStream,
                            isReachable = true,
                            lastCheckedAtEpochMs = now,
                            sourcePlaylistIds = listOf(sourcePlaylistKey),
                            httpUserAgent = entry.userAgent,
                            httpReferrer = entry.referrer
                        )
                    )
                }

                PlaylistFetchOutcome.Success(
                    items = videos,
                    channels = channels,
                    httpCode = response.code,
                    resolvedUrl = resolvedUrl,
                    etag = respEtag,
                    lastModified = respLastModified,
                    contentHash = contentHash,
                    epgUrl = parseResult.epgUrl,
                    intraDuplicatesPurged = parseResult.intraDuplicatesPurged,
                    bytesRead = countingStream.totalBytesRead
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlaylistSizeLimitExceededException) {
            Log.w(TAG, "Playlist exceeded max size for $playlistUrl: ${e.message}")
            PlaylistFetchOutcome.InvalidContent(e.message ?: "Taille maximale dépassée")
        } catch (t: Throwable) {
            Log.w(TAG, "Playlist fetch failed for $playlistUrl", t)
            val classified = ApiEndpointValidator.classifyThrowable(t, playlistUrl)
            PlaylistFetchOutcome.NetworkFailure(classified.kind, classified.technicalDetail)
        }
    }

    suspend fun fetchAndParsePlaylist(
        playlistUrl: String,
        sourcePlaylistKey: String,
        defaultRegion: String,
        defaultLanguage: String,
        maxItems: Int = 500
    ): List<VideoItem> {
        return when (val outcome = fetchAndParsePlaylistWithStatus(
            playlistUrl = playlistUrl,
            sourcePlaylistKey = sourcePlaylistKey,
            defaultRegion = defaultRegion,
            defaultLanguage = defaultLanguage,
            maxItems = maxItems
        )) {
            is PlaylistFetchOutcome.Success -> outcome.items
            else -> emptyList()
        }
    }

    suspend fun deduplicateVideosAsync(videos: List<VideoItem>): List<VideoItem> =
        withContext(Dispatchers.Default) {
            deduplicateVideos(videos)
        }

    fun deduplicateVideos(videos: List<VideoItem>): List<VideoItem> {
        val seenUrls = HashSet<String>(videos.size)
        val seenIds = HashSet<String>(videos.size)
        return videos.filter { item ->
            val raw = item.hlsUrl.trim().lowercase()
            val urlKey = if (raw.contains("#talatio=")) raw else UrlNormalizer.normalizeStreamUrl(raw)
            seenIds.add(item.id) && seenUrls.add(urlKey)
        }
    }

    private fun mapGroupToCategory(group: String?, title: String, playlistCategory: String): String {
        val combined = "${group.orEmpty()} $title $playlistCategory".lowercase()
        return when {
            combined.contains("action") || combined.contains("sport") || combined.contains("ring") ->
                "Action & Arts Martiaux"
            combined.contains("thriller") || combined.contains("crime") || combined.contains("polic") || combined.contains("cobra") ->
                "Thriller & Film Noir"
            combined.contains("sci-fi") || combined.contains("star trek") || combined.contains("sf") ->
                "Science-Fiction"
            combined.contains("horror") || combined.contains("horreur") || combined.contains("fright") ->
                "Horreur & Fantastique"
            combined.contains("com") || combined.contains("aventure") || combined.contains("divertissement") || combined.contains("entertainment") || combined.contains("musi") ->
                "Comédie & Aventure"
            combined.contains("anim") || combined.contains("manga") || combined.contains("kids") || combined.contains("jeunesse") || combined.contains("enfant") || combined.contains("gulli") ->
                "Animation & Open Movies"
            combined.contains("west") ->
                "Western"
            combined.contains("doc") || combined.contains("news") || combined.contains("info") || combined.contains("actualit") ->
                "Documentaires & Monde"
            combined.contains("cin") || combined.contains("film") || combined.contains("movie") || combined.contains("amc") ->
                "Drame & Cinéma d'Auteur"
            else -> "Chaînes TV & Direct"
        }
    }

    private fun inferRegion(sourceKey: String, group: String?, fallback: String): String {
        val text = "${group.orEmpty()} $sourceKey".lowercase()
        return when {
            text.contains("fr") || text.contains("france") -> "France"
            text.contains("bbc") || text.contains("uk") -> "Royaume-Uni"
            text.contains("korea") || text.contains("sbs") || text.contains("ebs") -> "Corée du Sud"
            text.contains("china") || text.contains("cctv") -> "Chine"
            text.contains("canada") || text.contains("ici") -> "Canada"
            text.contains("aus") || text.contains("abc") -> "Australie"
            text.contains("afric") -> "Afrique"
            text.contains("us") || text.contains("amc") -> "États-Unis"
            else -> fallback
        }
    }

    companion object {
        private const val TAG = "M3uPlaylistSyncEngine"
    }
}
