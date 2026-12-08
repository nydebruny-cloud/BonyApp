package com.example.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.playlist.UrlNormalizer
import com.example.domain.model.ChannelItem
import com.example.domain.model.DuplicateLogEntry
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "videos",
    indices = [Index(value = ["sourcePlaylist"])]
)
data class VideoRoomEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val category: String,
    val thumbnailUrl: String,
    val hlsUrl: String,
    val playbackId: String,
    val durationSec: Int,
    val releaseYear: Int,
    val maturityRating: String,
    val director: String,
    val featured: Boolean,
    val trendingScore: Int,
    val published: Boolean,
    val drmPolicy: String,
    val originRegion: String,
    val audioLanguage: String,
    val isLiveStream: Boolean,
    val sourcePlaylist: String,
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null,
    val playlistUrl: String? = null
)

fun VideoRoomEntity.toDomain(): VideoItem = VideoItem(
    id = id,
    title = title,
    description = description,
    category = category,
    thumbnailUrl = thumbnailUrl,
    hlsUrl = hlsUrl,
    playbackId = playbackId,
    durationSec = durationSec,
    releaseYear = releaseYear,
    maturityRating = maturityRating,
    director = director,
    featured = featured,
    trendingScore = trendingScore,
    published = published,
    drmPolicy = drmPolicy,
    originRegion = originRegion,
    audioLanguage = audioLanguage,
    isLiveStream = isLiveStream,
    sourcePlaylist = sourcePlaylist,
    httpUserAgent = httpUserAgent,
    httpReferrer = httpReferrer,
    playlistUrl = playlistUrl
)

fun VideoItem.toRoomEntity(): VideoRoomEntity = VideoRoomEntity(
    id = id,
    title = title,
    description = description,
    category = category,
    thumbnailUrl = thumbnailUrl,
    hlsUrl = hlsUrl,
    playbackId = playbackId,
    durationSec = durationSec,
    releaseYear = releaseYear,
    maturityRating = maturityRating,
    director = director,
    featured = featured,
    trendingScore = trendingScore,
    published = published,
    drmPolicy = drmPolicy,
    originRegion = originRegion,
    audioLanguage = audioLanguage,
    isLiveStream = isLiveStream,
    sourcePlaylist = sourcePlaylist,
    httpUserAgent = httpUserAgent,
    httpReferrer = httpReferrer,
    playlistUrl = playlistUrl
)

@Entity(tableName = "playlists")
data class PlaylistRoomEntity(
    @PrimaryKey val sourceKey: String,
    val name: String,
    val url: String,
    val defaultRegion: String,
    val defaultLanguage: String,
    val enabled: Boolean = true,
    val channelCount: Int = 0,
    val lastSyncedAtEpochMs: Long = 0L,
    val lastSyncStatus: String = "Prête",
    val id: String = sourceKey,
    val category: String = "Généraliste",
    val sourceUrlNormalized: String = UrlNormalizer.normalizePlaylistUrl(url),
    val addedAtEpochMs: Long = 0L,
    val state: String = if (enabled) PlaylistStates.ACTIVE else PlaylistStates.INACTIVE,
    val etag: String? = null,
    val lastModified: String? = null,
    val entryCount: Int = channelCount,
    val contentHash: String? = null,
    val epgUrl: String? = null,
    val consecutiveFailures: Int = 0,
    val circuitBreakerUntilMs: Long = 0L,
    val lastError: String? = null
)

fun PlaylistRoomEntity.toDomain(): PlaylistSource = PlaylistSource(
    sourceKey = sourceKey,
    name = name,
    url = url,
    defaultRegion = defaultRegion,
    defaultLanguage = defaultLanguage,
    enabled = enabled,
    channelCount = channelCount,
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastSyncStatus = lastSyncStatus,
    id = id.ifBlank { sourceKey },
    category = category,
    sourceUrlNormalized = sourceUrlNormalized.ifBlank { UrlNormalizer.normalizePlaylistUrl(url) },
    addedAtEpochMs = addedAtEpochMs,
    state = state,
    etag = etag,
    lastModified = lastModified,
    entryCount = entryCount,
    contentHash = contentHash,
    epgUrl = epgUrl,
    consecutiveFailures = consecutiveFailures,
    circuitBreakerUntilMs = circuitBreakerUntilMs,
    lastError = lastError
)

fun PlaylistSource.toRoomEntity(): PlaylistRoomEntity = PlaylistRoomEntity(
    sourceKey = sourceKey,
    name = name,
    url = url,
    defaultRegion = defaultRegion,
    defaultLanguage = defaultLanguage,
    enabled = enabled,
    channelCount = channelCount,
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastSyncStatus = lastSyncStatus,
    id = id.ifBlank { sourceKey },
    category = category,
    sourceUrlNormalized = sourceUrlNormalized.ifBlank { UrlNormalizer.normalizePlaylistUrl(url) },
    addedAtEpochMs = addedAtEpochMs,
    state = state,
    etag = etag,
    lastModified = lastModified,
    entryCount = entryCount,
    contentHash = contentHash,
    epgUrl = epgUrl,
    consecutiveFailures = consecutiveFailures,
    circuitBreakerUntilMs = circuitBreakerUntilMs,
    lastError = lastError
)

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["streamUrlNormalized"]),
        Index(value = ["tvgId"]),
        Index(value = ["normalizedName", "category"])
    ]
)
data class ChannelRoomEntity(
    @PrimaryKey val id: String,
    val tvgId: String? = null,
    val name: String,
    val normalizedName: String,
    val logoUrl: String = "",
    val groupTitle: String? = null,
    val category: String = "Généraliste",
    val streamUrl: String,
    val streamUrlNormalized: String,
    val isReachable: Boolean = true,
    val lastCheckedAtEpochMs: Long = 0L,
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null
)

fun ChannelRoomEntity.toDomain(playlistIds: List<String> = emptyList()): ChannelItem = ChannelItem(
    id = id,
    tvgId = tvgId,
    name = name,
    normalizedName = normalizedName,
    logoUrl = logoUrl,
    groupTitle = groupTitle,
    category = category,
    streamUrl = streamUrl,
    streamUrlNormalized = streamUrlNormalized,
    isReachable = isReachable,
    lastCheckedAtEpochMs = lastCheckedAtEpochMs,
    sourcePlaylistIds = playlistIds,
    httpUserAgent = httpUserAgent,
    httpReferrer = httpReferrer
)

fun ChannelItem.toRoomEntity(): ChannelRoomEntity = ChannelRoomEntity(
    id = id,
    tvgId = tvgId,
    name = name,
    normalizedName = normalizedName,
    logoUrl = logoUrl,
    groupTitle = groupTitle,
    category = category,
    streamUrl = streamUrl,
    streamUrlNormalized = streamUrlNormalized,
    isReachable = isReachable,
    lastCheckedAtEpochMs = lastCheckedAtEpochMs,
    httpUserAgent = httpUserAgent,
    httpReferrer = httpReferrer
)

@Entity(
    tableName = "playlist_channel_refs",
    primaryKeys = ["playlistKey", "channelId"],
    indices = [
        Index(value = ["playlistKey"]),
        Index(value = ["channelId"])
    ]
)
data class PlaylistChannelCrossRef(
    val playlistKey: String,
    val channelId: String,
    val positionIndex: Int = 0,
    val originalPlaylistKey: String = playlistKey
)

@Entity(
    tableName = "duplicate_logs",
    indices = [Index(value = ["playlistId"]), Index(value = ["timestampEpochMs"])]
)
data class DuplicateLogRoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playlistId: String,
    val duplicateOf: String,
    val level: String,
    val reason: String,
    val timestampEpochMs: Long,
    val restored: Boolean = false
)

fun DuplicateLogRoomEntity.toDomain(): DuplicateLogEntry = DuplicateLogEntry(
    id = id,
    playlistId = playlistId,
    duplicateOf = duplicateOf,
    level = level,
    reason = reason,
    timestampEpochMs = timestampEpochMs,
    restored = restored
)

fun DuplicateLogEntry.toRoomEntity(): DuplicateLogRoomEntity = DuplicateLogRoomEntity(
    id = id,
    playlistId = playlistId,
    duplicateOf = duplicateOf,
    level = level,
    reason = reason,
    timestampEpochMs = timestampEpochMs,
    restored = restored
)

data class PlaylistWithVideos(
    @Embedded val playlist: PlaylistRoomEntity,
    @Relation(
        parentColumn = "sourceKey",
        entityColumn = "sourcePlaylist"
    )
    val videos: List<VideoRoomEntity>
)

@Entity(tableName = "favorites")
data class FavoriteRoomEntity(
    @PrimaryKey val videoId: String,
    val addedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_progress")
data class WatchProgressRoomEntity(
    @PrimaryKey val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos ORDER BY featured DESC, trendingScore DESC")
    fun observeAllVideos(): Flow<List<VideoRoomEntity>>

    @Query("SELECT * FROM videos WHERE id = :videoId LIMIT 1")
    suspend fun getVideoById(videoId: String): VideoRoomEntity?

    @Query("SELECT COUNT(*) FROM videos")
    suspend fun countVideos(): Int

    @Query("SELECT COUNT(*) FROM videos WHERE sourcePlaylist = :sourceKey")
    suspend fun countByPlaylist(sourceKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideos(items: List<VideoRoomEntity>)

    @Transaction
    suspend fun upsertVideosInBatches(items: List<VideoRoomEntity>, batchSize: Int = 250) {
        if (items.isEmpty()) return
        items.chunked(batchSize).forEach { chunk ->
            upsertVideos(chunk)
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideo(item: VideoRoomEntity)

    @Query("UPDATE videos SET published = :published WHERE id = :videoId")
    suspend fun setPublished(videoId: String, published: Boolean)

    @Query("UPDATE videos SET playlistUrl = :playlistUrl WHERE sourcePlaylist = :sourceKey")
    suspend fun linkPlaylistUrlToVideos(sourceKey: String, playlistUrl: String)

    @Query("DELETE FROM videos WHERE sourcePlaylist = :sourceKey AND isLiveStream = 1")
    suspend fun deleteLiveVideosByPlaylist(sourceKey: String)

    @Query("DELETE FROM videos WHERE sourcePlaylist = :sourceKey AND isLiveStream = 1 AND hlsUrl NOT LIKE '%#talatio=%'")
    suspend fun deleteDynamicLiveVideosByPlaylist(sourceKey: String)

    @Query("UPDATE videos SET published = :published WHERE sourcePlaylist = :sourceKey AND isLiveStream = 1")
    suspend fun setPlaylistVideosPublished(sourceKey: String, published: Boolean)

    @Query("UPDATE videos SET sourcePlaylist = :targetKey WHERE sourcePlaylist = :sourceKey AND isLiveStream = 1")
    suspend fun reassignLiveVideosToPlaylist(sourceKey: String, targetKey: String)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name ASC")
    fun observeAllPlaylists(): Flow<List<PlaylistRoomEntity>>

    @Transaction
    @Query("SELECT * FROM playlists ORDER BY name ASC")
    fun observePlaylistsWithVideos(): Flow<List<PlaylistWithVideos>>

    @Query("SELECT * FROM playlists ORDER BY name ASC")
    suspend fun getAllPlaylists(): List<PlaylistRoomEntity>

    @Query("SELECT * FROM playlists WHERE sourceKey = :sourceKey LIMIT 1")
    suspend fun getPlaylistByKey(sourceKey: String): PlaylistRoomEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: String): PlaylistRoomEntity?

    @Query("SELECT * FROM playlists WHERE url = :url OR sourceUrlNormalized = :normalizedUrl LIMIT 1")
    suspend fun getPlaylistByUrlOrNormalized(url: String, normalizedUrl: String): PlaylistRoomEntity?

    @Query("SELECT * FROM playlists WHERE url = :url LIMIT 1")
    suspend fun getPlaylistByUrl(url: String): PlaylistRoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(items: List<PlaylistRoomEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(item: PlaylistRoomEntity)

    @Query("DELETE FROM playlists WHERE sourceKey = :sourceKey")
    suspend fun deletePlaylistByKey(sourceKey: String)

    @Query(
        "UPDATE playlists SET channelCount = :channelCount, entryCount = :entryCount, " +
            "lastSyncedAtEpochMs = :syncedAtMs, lastSyncStatus = :status, state = :state, " +
            "etag = :etag, lastModified = :lastModified, contentHash = :contentHash, " +
            "epgUrl = :epgUrl, consecutiveFailures = :consecutiveFailures, " +
            "circuitBreakerUntilMs = :circuitBreakerUntilMs, lastError = :lastError " +
            "WHERE sourceKey = :sourceKey"
    )
    suspend fun updatePlaylistHealthAndSync(
        sourceKey: String,
        channelCount: Int,
        entryCount: Int,
        syncedAtMs: Long,
        status: String,
        state: String,
        etag: String?,
        lastModified: String?,
        contentHash: String?,
        epgUrl: String?,
        consecutiveFailures: Int,
        circuitBreakerUntilMs: Long,
        lastError: String?
    )

    @Query("UPDATE playlists SET channelCount = :channelCount, lastSyncedAtEpochMs = :syncedAtMs, lastSyncStatus = :status WHERE sourceKey = :sourceKey")
    suspend fun updateSyncStats(sourceKey: String, channelCount: Int, syncedAtMs: Long, status: String)
}

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels")
    fun observeAllChannels(): Flow<List<ChannelRoomEntity>>

    @Query("SELECT * FROM channels")
    suspend fun getAllChannels(): List<ChannelRoomEntity>

    @Query("SELECT * FROM playlist_channel_refs")
    suspend fun getAllRefs(): List<PlaylistChannelCrossRef>

    @Query("SELECT COUNT(*) FROM channels WHERE isReachable = 0")
    suspend fun countDeadChannels(): Int

    @Query("SELECT COUNT(*) FROM channels WHERE isReachable = 0")
    fun observeDeadChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun countChannels(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(items: List<ChannelRoomEntity>)

    @Transaction
    suspend fun upsertChannelsInBatches(items: List<ChannelRoomEntity>, batchSize: Int = 250) {
        if (items.isEmpty()) return
        items.chunked(batchSize).forEach { upsertChannels(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRefs(refs: List<PlaylistChannelCrossRef>)

    @Transaction
    suspend fun upsertRefsInBatches(refs: List<PlaylistChannelCrossRef>, batchSize: Int = 250) {
        if (refs.isEmpty()) return
        refs.chunked(batchSize).forEach { upsertRefs(it) }
    }

    @Query("DELETE FROM playlist_channel_refs WHERE playlistKey = :playlistKey")
    suspend fun deleteRefsForPlaylist(playlistKey: String)

    @Query("UPDATE OR IGNORE playlist_channel_refs SET playlistKey = :targetKey WHERE playlistKey = :sourceKey")
    suspend fun updateRefsIgnoreConflicts(sourceKey: String, targetKey: String)

    @Transaction
    suspend fun reassignRefsToPlaylist(sourceKey: String, targetKey: String) {
        updateRefsIgnoreConflicts(sourceKey, targetKey)
        deleteRefsForPlaylist(sourceKey)
    }

    @Query("UPDATE OR IGNORE playlist_channel_refs SET playlistKey = originalPlaylistKey WHERE originalPlaylistKey = :playlistKey")
    suspend fun restoreRefsForOriginalPlaylist(playlistKey: String)

    @Query("UPDATE channels SET isReachable = :reachable, lastCheckedAtEpochMs = :checkedAtMs WHERE id = :channelId")
    suspend fun updateChannelReachability(channelId: String, reachable: Boolean, checkedAtMs: Long)
}

@Dao
interface DuplicateLogDao {
    @Query("SELECT * FROM duplicate_logs ORDER BY timestampEpochMs DESC")
    fun observeAllLogs(): Flow<List<DuplicateLogRoomEntity>>

    @Query("SELECT * FROM duplicate_logs ORDER BY timestampEpochMs DESC")
    suspend fun getAllLogs(): List<DuplicateLogRoomEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLogs(items: List<DuplicateLogRoomEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(item: DuplicateLogRoomEntity)

    @Query("UPDATE duplicate_logs SET restored = 1 WHERE playlistId = :playlistId")
    suspend fun markRestoredForPlaylist(playlistId: String)

    @Query("DELETE FROM duplicate_logs WHERE playlistId = :playlistId AND restored = 1")
    suspend fun clearRestoredLogs(playlistId: String)
}

@Dao
interface FavoriteDao {
    @Query("SELECT videoId FROM favorites ORDER BY addedAtEpochMs DESC")
    fun observeFavoriteIds(): Flow<List<String>>

    @Query("SELECT * FROM favorites ORDER BY addedAtEpochMs DESC")
    suspend fun getAllFavoritesOrdered(): List<FavoriteRoomEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(item: FavoriteRoomEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FavoriteRoomEntity>)

    @Query("DELETE FROM favorites WHERE videoId = :videoId")
    suspend fun removeFavorite(videoId: String)
}

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress ORDER BY updatedAtEpochMs DESC")
    fun observeAllProgress(): Flow<List<WatchProgressRoomEntity>>

    @Query("SELECT * FROM watch_progress WHERE videoId = :videoId LIMIT 1")
    suspend fun getProgress(videoId: String): WatchProgressRoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(entry: WatchProgressRoomEntity)
}

@Database(
    entities = [
        VideoRoomEntity::class,
        PlaylistRoomEntity::class,
        ChannelRoomEntity::class,
        PlaylistChannelCrossRef::class,
        DuplicateLogRoomEntity::class,
        FavoriteRoomEntity::class,
        WatchProgressRoomEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class TalatioDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun duplicateLogDao(): DuplicateLogDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun watchProgressDao(): WatchProgressDao

    companion object {
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN id TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN category TEXT NOT NULL DEFAULT 'Généraliste'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN sourceUrlNormalized TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN addedAtEpochMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN state TEXT NOT NULL DEFAULT 'active'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN etag TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastModified TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN entryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN contentHash TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN epgUrl TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN consecutiveFailures INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN circuitBreakerUntilMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastError TEXT")

                db.execSQL("UPDATE playlists SET id = sourceKey WHERE id = ''")
                db.execSQL("UPDATE playlists SET sourceUrlNormalized = LOWER(TRIM(url)) WHERE sourceUrlNormalized = ''")
                db.execSQL("UPDATE playlists SET entryCount = channelCount")
                db.execSQL("UPDATE playlists SET state = CASE WHEN enabled = 1 THEN 'active' ELSE 'inactive' END")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS channels (
                        id TEXT NOT NULL PRIMARY KEY,
                        tvgId TEXT,
                        name TEXT NOT NULL,
                        normalizedName TEXT NOT NULL,
                        logoUrl TEXT NOT NULL,
                        groupTitle TEXT,
                        category TEXT NOT NULL,
                        streamUrl TEXT NOT NULL,
                        streamUrlNormalized TEXT NOT NULL,
                        isReachable INTEGER NOT NULL,
                        lastCheckedAtEpochMs INTEGER NOT NULL,
                        httpUserAgent TEXT,
                        httpReferrer TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_streamUrlNormalized ON channels(streamUrlNormalized)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_tvgId ON channels(tvgId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_normalizedName_category ON channels(normalizedName, category)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_channel_refs (
                        playlistKey TEXT NOT NULL,
                        channelId TEXT NOT NULL,
                        positionIndex INTEGER NOT NULL,
                        originalPlaylistKey TEXT NOT NULL,
                        PRIMARY KEY(playlistKey, channelId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_channel_refs_playlistKey ON playlist_channel_refs(playlistKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_channel_refs_channelId ON playlist_channel_refs(channelId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS duplicate_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        playlistId TEXT NOT NULL,
                        duplicateOf TEXT NOT NULL,
                        level TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        timestampEpochMs INTEGER NOT NULL,
                        restored INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_duplicate_logs_playlistId ON duplicate_logs(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_duplicate_logs_timestampEpochMs ON duplicate_logs(timestampEpochMs)")
            }
        }
    }
}
