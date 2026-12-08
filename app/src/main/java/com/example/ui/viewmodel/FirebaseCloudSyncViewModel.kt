package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CloudFavorite
import com.example.data.firebase.CloudPlaylist
import com.example.data.firebase.CloudUserProfile
import com.example.data.firebase.CloudWatchProgress
import com.example.data.firebase.FirestoreSyncRepository
import com.example.data.repository.TalatioRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class CloudSyncSummary(
    val userId: String,
    val profile: CloudUserProfile?,
    val favoritesCount: Int,
    val watchProgressCount: Int,
    val playlistsCount: Int
)

class FirebaseCloudSyncViewModel(
    private val cloudRepository: FirestoreSyncRepository,
    private val localRepository: TalatioRepository,
    private val currentUserId: String
) : ViewModel() {

    init {
        viewModelScope.launch {
            val currentUser = Firebase.auth.currentUser
            if (currentUser != null && currentUser.uid == currentUserId) {
                cloudRepository.ensureUserProfile(currentUser)
                localRepository.connectActiveUserToBackend()
            }
        }
    }

    private val profileFlow = cloudRepository.observeUserProfile(currentUserId)

    private val favoritesFlow = cloudRepository.observeFavorites(currentUserId)
        .onEach { cloudFavorites ->
            localRepository.mergeCloudFavorites(cloudFavorites)
        }

    private val watchProgressFlow = cloudRepository.observeWatchProgress(currentUserId)
        .onEach { cloudProgress ->
            localRepository.mergeCloudWatchProgress(cloudProgress)
        }

    private val playlistsFlow = cloudRepository.observePlaylists(currentUserId)
        .onEach { cloudPlaylists ->
            localRepository.mergeCloudPlaylists(cloudPlaylists)
        }

    val syncState: StateFlow<CloudUiState<CloudSyncSummary>> = combine(
        profileFlow,
        favoritesFlow,
        watchProgressFlow,
        playlistsFlow
    ) { profile: CloudUserProfile?,
        favorites: List<CloudFavorite>,
        progress: List<CloudWatchProgress>,
        playlists: List<CloudPlaylist> ->
        CloudUiState.Success(
            CloudSyncSummary(
                userId = currentUserId,
                profile = profile,
                favoritesCount = favorites.size,
                watchProgressCount = progress.size,
                playlistsCount = playlists.size
            )
        ) as CloudUiState<CloudSyncSummary>
    }.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing cloud sync for $currentUserId", rootError)
        emit(CloudUiState.Error(rootError.message ?: "Erreur de synchronisation Cloud"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = CloudUiState.Loading
    )

    private companion object {
        const val TAG = "FirebaseCloudSyncVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
