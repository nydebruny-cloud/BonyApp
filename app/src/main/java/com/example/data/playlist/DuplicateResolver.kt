package com.example.data.playlist

import com.example.domain.model.ChannelItem
import com.example.domain.model.DuplicateLevel
import com.example.domain.model.DuplicateLogEntry
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.domain.model.VideoItem

data class PlaylistDedupResolution(
    val updatedPlaylists: List<PlaylistSource>,
    val mergedReassignments: List<Pair<String, String>>, // loserSourceKey -> winnerSourceKey
    val logs: List<DuplicateLogEntry>
)

data class CrossChannelDedupResult(
    val channels: List<ChannelItem>,
    val duplicateCount: Int,
    val logs: List<DuplicateLogEntry>
)

/**
 * Moteur de déduplication linéaire O(n) à 3 niveaux :
 * 1) Niveau Playlist (URL normalisée + contentHash) avec bascule réversible mergedInto:<id>
 * 2) Niveau Inter-playlists Chaîne (tvgId OU streamUrlNormalized OU (normalizedName + category))
 * 3) Niveau Intra-playlist (streamUrlNormalized conservant la première occurrence)
 */
class DuplicateResolver {

    /**
     * Niveau 1 : Détecte les doublons entre playlists actives (URL normalisée, redirections,
     * équivalents HTTP/HTTPS avec même contenu ou même contentHash).
     * Règle : conserver la playlist ayant le plus d'entrées valides -> plus récemment mise à jour -> première importée.
     */
    fun resolvePlaylistDuplicates(
        playlists: List<PlaylistSource>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PlaylistDedupResolution {
        val candidates = playlists.filter { !PlaylistStates.isMerged(it.state) }
        val byKey = playlists.associateBy { it.sourceKey }.toMutableMap()
        val reassignments = mutableListOf<Pair<String, String>>()
        val logs = mutableListOf<DuplicateLogEntry>()

        // Index O(n) par URL normalisée et par contentHash
        val urlGroups = HashMap<String, MutableList<PlaylistSource>>()
        val hashGroups = HashMap<String, MutableList<PlaylistSource>>()

        candidates.forEach { pl ->
            val normUrl = UrlNormalizer.normalizePlaylistUrl(pl.sourceUrlNormalized.ifBlank { pl.url })
            urlGroups.getOrPut(normUrl) { mutableListOf() }.add(pl)

            val hash = pl.contentHash?.takeIf { it.isNotBlank() }
            if (hash != null) {
                hashGroups.getOrPut(hash) { mutableListOf() }.add(pl)
            }
        }

        val mergedLosers = HashSet<String>()

        fun processGroup(group: List<PlaylistSource>, level: DuplicateLevel, reasonPrefix: String) {
            val activeMembers = group.filter { it.sourceKey !in mergedLosers }
            if (activeMembers.size < 2) return

            val winner = activeMembers.sortedWith(
                compareByDescending<PlaylistSource> { it.entryCount.coerceAtLeast(it.channelCount) }
                    .thenByDescending { it.lastSyncedAtEpochMs }
                    .thenBy { if (it.addedAtEpochMs > 0L) it.addedAtEpochMs else Long.MAX_VALUE }
                    .thenBy { it.sourceKey }
            ).first()

            activeMembers.forEach { member ->
                if (member.sourceKey != winner.sourceKey && mergedLosers.add(member.sourceKey)) {
                    val updatedLoser = member.copy(
                        enabled = false,
                        state = PlaylistStates.mergedInto(winner.id),
                        lastSyncStatus = "Fusionnée vers ${winner.name}"
                    )
                    byKey[member.sourceKey] = updatedLoser
                    reassignments.add(member.sourceKey to winner.sourceKey)
                    logs.add(
                        DuplicateLogEntry(
                            playlistId = member.id,
                            duplicateOf = winner.id,
                            level = level.name,
                            reason = "$reasonPrefix (${member.url} -> ${winner.url})",
                            timestampEpochMs = nowEpochMs,
                            restored = false
                        )
                    )
                }
            }
        }

        urlGroups.values.forEach { group ->
            processGroup(group, DuplicateLevel.PLAYLIST_URL, "URL normalisée identique")
        }

        hashGroups.values.forEach { group ->
            processGroup(group, DuplicateLevel.PLAYLIST_CONTENT_HASH, "Contenu identique (contentHash)")
        }

        return PlaylistDedupResolution(
            updatedPlaylists = playlists.map { byKey[it.sourceKey] ?: it },
            mergedReassignments = reassignments,
            logs = logs
        )
    }

    /**
     * Niveau 2 : Déduplication inter-playlists en O(n) par index HashMap.
     * Une même chaîne correspond par tvg-id OU streamUrlNormalized OU (nom normalisé + catégorie).
     * Jamais par nom seul !
     */
    fun deduplicateChannelsAcrossPlaylists(
        channels: List<ChannelItem>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): CrossChannelDedupResult {
        if (channels.isEmpty()) {
            return CrossChannelDedupResult(emptyList(), 0, emptyList())
        }

        val mergedList = ArrayList<ChannelItem>(channels.size)
        val byTvgId = HashMap<String, Int>(channels.size)
        val byStreamUrl = HashMap<String, Int>(channels.size)
        val byNameAndCategory = HashMap<String, Int>(channels.size)
        val logs = mutableListOf<DuplicateLogEntry>()
        var duplicates = 0

        channels.forEach { candidate ->
            val normUrl = UrlNormalizer.normalizeStreamUrl(
                candidate.streamUrlNormalized.ifBlank { candidate.streamUrl }
            )
            val tvgKey = candidate.tvgId?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            val normName = candidate.normalizedName.ifBlank {
                UrlNormalizer.normalizeChannelName(candidate.name)
            }
            val nameCatKey = if (normName.isNotBlank() && candidate.category.isNotBlank()) {
                "$normName|${candidate.category.trim().lowercase()}"
            } else null

            val existingIdx = (tvgKey?.let { byTvgId[it] })
                ?: byStreamUrl[normUrl]
                ?: (nameCatKey?.let { byNameAndCategory[it] })

            if (existingIdx == null) {
                val newIdx = mergedList.size
                val cleanCandidate = candidate.copy(
                    normalizedName = normName,
                    streamUrlNormalized = normUrl
                )
                mergedList.add(cleanCandidate)
                if (tvgKey != null) byTvgId[tvgKey] = newIdx
                byStreamUrl[normUrl] = newIdx
                if (nameCatKey != null) byNameAndCategory[nameCatKey] = newIdx
            } else {
                duplicates++
                val existing = mergedList[existingIdx]
                val combinedSources = (existing.sourcePlaylistIds + candidate.sourcePlaylistIds).distinct()
                val preferredTvgId = existing.tvgId?.takeIf { it.isNotBlank() }
                    ?: candidate.tvgId?.takeIf { it.isNotBlank() }
                val preferredLogo = if (candidate.logoUrl.isNotBlank() &&
                    (existing.logoUrl.isBlank() || candidate.lastCheckedAtEpochMs >= existing.lastCheckedAtEpochMs)
                ) {
                    candidate.logoUrl
                } else {
                    existing.logoUrl
                }

                val merged = existing.copy(
                    tvgId = preferredTvgId,
                    logoUrl = preferredLogo,
                    sourcePlaylistIds = combinedSources,
                    lastCheckedAtEpochMs = maxOf(existing.lastCheckedAtEpochMs, candidate.lastCheckedAtEpochMs)
                )
                mergedList[existingIdx] = merged

                if (!preferredTvgId.isNullOrBlank()) {
                    byTvgId[preferredTvgId.trim().lowercase()] = existingIdx
                }
                byStreamUrl[normUrl] = existingIdx
                if (nameCatKey != null) byNameAndCategory[nameCatKey] = existingIdx

                val candPlaylist = candidate.sourcePlaylistIds.firstOrNull().orEmpty()
                val hostPlaylist = existing.sourcePlaylistIds.firstOrNull().orEmpty()
                if (candPlaylist.isNotBlank() && candPlaylist != hostPlaylist && logs.size < 250) {
                    logs.add(
                        DuplicateLogEntry(
                            playlistId = candPlaylist,
                            duplicateOf = hostPlaylist.ifBlank { existing.id },
                            level = DuplicateLevel.CHANNEL_CROSS_PLAYLIST.name,
                            reason = "Chaîne fusionnée : « ${candidate.name} » (${candidate.category})",
                            timestampEpochMs = nowEpochMs,
                            restored = false
                        )
                    )
                }
            }
        }

        return CrossChannelDedupResult(
            channels = mergedList,
            duplicateCount = duplicates,
            logs = logs
        )
    }

    /**
     * Niveau 3 + projection catalogue : déduplication O(n) sur les VideoItem affichés dans le guide/catalogue.
     */
    fun deduplicateVideoItems(items: List<VideoItem>): List<VideoItem> {
        if (items.isEmpty()) return emptyList()
        val result = ArrayList<VideoItem>(items.size)
        val byStream = HashMap<String, Int>(items.size)
        val byTvg = HashMap<String, Int>(items.size)
        val byNameCat = HashMap<String, Int>(items.size)

        items.forEach { item ->
            val raw = item.hlsUrl.trim()
            val urlKey = if (raw.contains("#talatio=")) {
                raw.lowercase()
            } else {
                UrlNormalizer.normalizeStreamUrl(raw)
            }
            val tvgKey = item.playbackId
                .takeIf { item.isLiveStream && it.isNotBlank() && it != item.id && !it.contains("_") }
                ?.trim()?.lowercase()
            val nameCatKey = if (item.isLiveStream) {
                "${UrlNormalizer.normalizeChannelName(item.title)}|${item.category.trim().lowercase()}"
            } else null

            val existingIdx = if (!item.isLiveStream || raw.contains("#talatio=")) {
                byStream[urlKey]
            } else {
                (tvgKey?.let { byTvg[it] })
                    ?: byStream[urlKey]
                    ?: (nameCatKey?.let { byNameCat[it] })
            }

            if (existingIdx == null) {
                val idx = result.size
                result.add(item)
                byStream[urlKey] = idx
                if (tvgKey != null) byTvg[tvgKey] = idx
                if (nameCatKey != null) byNameCat[nameCatKey] = idx
            } else {
                val existing = result[existingIdx]
                if (existing.thumbnailUrl.isBlank() && item.thumbnailUrl.isNotBlank()) {
                    result[existingIdx] = existing.copy(thumbnailUrl = item.thumbnailUrl)
                }
            }
        }
        return result
    }
}
