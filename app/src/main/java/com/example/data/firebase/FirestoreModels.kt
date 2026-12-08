package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("userId", userId)
        put("displayName", displayName.take(80).ifBlank { "Utilisateur TALATIO" })
        email?.trim()?.take(160)?.takeIf { it.isNotBlank() }?.let { put("email", it) }
        photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }?.let { put("photoUrl", it) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("displayName", displayName.take(80).ifBlank { "Utilisateur TALATIO" })
        email?.trim()?.take(160)?.takeIf { it.isNotBlank() }?.let { put("email", it) }
        photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }?.let { put("photoUrl", it) }
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class CloudFavorite(
    @DocumentId val id: String = "",
    val userId: String = "",
    val videoId: String = "",
    val title: String? = null,
    val liveStream: Boolean = false,
    val addedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("userId", userId)
        put("videoId", videoId.take(128))
        title?.trim()?.take(160)?.takeIf { it.isNotBlank() }?.let { put("title", it) }
        put("liveStream", liveStream)
        put("addedAtEpochMs", addedAtEpochMs.coerceAtLeast(0L))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        title?.trim()?.take(160)?.takeIf { it.isNotBlank() }?.let { put("title", it) }
        put("liveStream", liveStream)
        put("addedAtEpochMs", addedAtEpochMs.coerceAtLeast(0L))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class CloudWatchProgress(
    @DocumentId val id: String = "",
    val userId: String = "",
    val videoId: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "videoId" to videoId.take(128),
        "positionMs" to positionMs.coerceAtLeast(0L),
        "durationMs" to durationMs.coerceAtLeast(0L),
        "updatedAtEpochMs" to updatedAtEpochMs.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "positionMs" to positionMs.coerceAtLeast(0L),
        "durationMs" to durationMs.coerceAtLeast(0L),
        "updatedAtEpochMs" to updatedAtEpochMs.coerceAtLeast(0L),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class CloudPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceKey: String = "",
    val name: String = "",
    val url: String = "",
    val category: String = "Personnalisée",
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "sourceKey" to sourceKey.take(128),
        "name" to name.take(120).ifBlank { "Playlist M3U" },
        "url" to url.take(1024),
        "category" to category.take(80).ifBlank { "Personnalisée" },
        "enabled" to enabled,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.take(120).ifBlank { "Playlist M3U" },
        "url" to url.take(1024),
        "category" to category.take(80).ifBlank { "Personnalisée" },
        "enabled" to enabled,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
