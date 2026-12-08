package com.example.data.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface CloudSyncGateway {
    fun currentFirebaseUid(): String?
    suspend fun upsertFavorite(
        videoId: String,
        title: String?,
        isLiveStream: Boolean,
        addedAtEpochMs: Long
    ): Result<Unit>

    suspend fun removeFavorite(videoId: String): Result<Unit>

    suspend fun upsertWatchProgress(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        updatedAtEpochMs: Long
    ): Result<Unit>

    suspend fun upsertPlaylist(
        sourceKey: String,
        name: String,
        url: String,
        category: String,
        enabled: Boolean
    ): Result<Unit>

    suspend fun deletePlaylist(sourceKey: String): Result<Unit>
}

class FirestoreSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : CloudSyncGateway {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    override fun currentFirebaseUid(): String? = auth.currentUser?.uid

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<CloudUserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(CloudUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error -> handleListenerError(error, OperationType.GET, path, uid) }
        )
    }

    fun observeFavorites(userId: String): Flow<List<CloudFavorite>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/favorites"
        emitAll(
            db.collection("users").document(uid).collection("favorites")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudFavorite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleListenerError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeWatchProgress(userId: String): Flow<List<CloudWatchProgress>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/watchProgress"
        emitAll(
            db.collection("users").document(uid).collection("watchProgress")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudWatchProgress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleListenerError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observePlaylists(userId: String): Flow<List<CloudPlaylist>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/playlists"
        emitAll(
            db.collection("users").document(uid).collection("playlists")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudPlaylist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleListenerError(error, OperationType.LIST, path, uid) }
        )
    }

    private fun handleListenerError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        var docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            val model = CloudUserProfile(
                userId = uid,
                displayName = user.displayName?.take(80)?.ifBlank { null }
                    ?: user.email?.substringBefore("@")?.take(80)
                    ?: "Cinéphile TALATIO",
                email = user.email,
                photoUrl = user.photoUrl?.toString()
            )
            if (existing.exists()) {
                docRef.update(model.toUpdateMap()).await()
            } else {
                docRef.set(model.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfileDisplayName(displayName: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val clean = displayName.trim().take(80)
            require(clean.isNotEmpty()) { "Le nom d'affichage ne peut pas être vide." }
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to clean,
                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val model = CloudUserProfile(
                    userId = uid,
                    displayName = clean,
                    email = auth.currentUser?.email,
                    photoUrl = auth.currentUser?.photoUrl?.toString()
                )
                docRef.set(model.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun upsertFavorite(
        videoId: String,
        title: String?,
        isLiveStream: Boolean,
        addedAtEpochMs: Long
    ): Result<Unit> {
        val docId = sanitizeFirestoreDocId(videoId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$docId"
        return try {
            val uid = requireUserId()
            require(videoId.isNotBlank() && videoId.length <= 128) { "Invalid videoId for favorite" }
            val docRef = db.collection("users").document(uid)
                .collection("favorites").document(docId)
            docPath = docRef.path
            val model = CloudFavorite(
                userId = uid,
                videoId = videoId.trim().take(128),
                title = title,
                liveStream = isLiveStream,
                addedAtEpochMs = addedAtEpochMs.coerceAtLeast(0L)
            )
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(model.toUpdateMap()).await()
            } else {
                docRef.set(model.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun removeFavorite(videoId: String): Result<Unit> {
        val docId = sanitizeFirestoreDocId(videoId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("favorites").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun upsertWatchProgress(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        updatedAtEpochMs: Long
    ): Result<Unit> {
        val docId = sanitizeFirestoreDocId(videoId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/watchProgress/$docId"
        return try {
            val uid = requireUserId()
            require(videoId.isNotBlank() && videoId.length <= 128) { "Invalid videoId for watchProgress" }
            val docRef = db.collection("users").document(uid)
                .collection("watchProgress").document(docId)
            docPath = docRef.path
            val model = CloudWatchProgress(
                userId = uid,
                videoId = videoId.trim().take(128),
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                updatedAtEpochMs = updatedAtEpochMs.coerceAtLeast(0L)
            )
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(model.toUpdateMap()).await()
            } else {
                docRef.set(model.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun upsertPlaylist(
        sourceKey: String,
        name: String,
        url: String,
        category: String,
        enabled: Boolean
    ): Result<Unit> {
        val docId = sanitizeFirestoreDocId(sourceKey)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$docId"
        return try {
            val uid = requireUserId()
            require(sourceKey.isNotBlank() && sourceKey.length <= 128) { "Invalid sourceKey" }
            require(url.isNotBlank() && url.length <= 1024) { "Invalid playlist URL" }
            val docRef = db.collection("users").document(uid)
                .collection("playlists").document(docId)
            docPath = docRef.path
            val model = CloudPlaylist(
                userId = uid,
                sourceKey = sourceKey.trim().take(128),
                name = name.trim().take(120).ifBlank { "Playlist M3U" },
                url = url.trim().take(1024),
                category = category.trim().take(80).ifBlank { "Personnalisée" },
                enabled = enabled
            )
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(model.toUpdateMap()).await()
            } else {
                docRef.set(model.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deletePlaylist(sourceKey: String): Result<Unit> {
        val docId = sanitizeFirestoreDocId(sourceKey)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("playlists").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
