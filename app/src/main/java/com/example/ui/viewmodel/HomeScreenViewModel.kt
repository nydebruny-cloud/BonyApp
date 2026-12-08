package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.remote.BackendConnectionState
import com.example.data.repository.TalatioRepository
import com.example.domain.model.AuthSession
import com.example.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun buildHomeRailsUiState(
    videos: List<VideoItem>,
    favIds: Set<String>
): HomeRailsUiState {
    val published = videos.filter { it.published }
    val vod = published.filter { !it.isLiveStream }
    val live = published.filter { it.isLiveStream }
    val hero = vod.firstOrNull { it.featured } ?: vod.firstOrNull() ?: published.firstOrNull()
    val favRank = favIds.withIndex().associate { it.value to it.index }
    val favoriteItems = if (favIds.isEmpty()) {
        emptyList()
    } else {
        published.filter { it.id in favIds }.sortedBy { favRank[it.id] ?: Int.MAX_VALUE }
    }
    return HomeRailsUiState(
        heroVideo = hero,
        totalCatalogCount = published.size,
        vodCount = vod.size,
        liveCount = live.size,
        favoriteChannelsRow = favoriteItems,
        plutoFrRow = live.filter { it.sourcePlaylist == "plutotv_fr" }.take(24),
        iptvMoviesRow = live.filter { it.sourcePlaylist == "iptv_movies" }.take(24),
        streamsFrRow = live.filter { it.sourcePlaylist == "streams_fr" }.take(24),
        freeTvRow = live.filter { it.sourcePlaylist == "free_tv" }.take(24),
        freeTvMoviesRow = live.filter { it.sourcePlaylist == "free_tv_movies" }.take(24),
        openCinemaVodRow = vod.take(24),
        thrillerNoirRow = published.filter { it.category == "Thriller & Film Noir" }.take(24),
        actionWesternRow = published.filter {
            it.category == "Action & Arts Martiaux" || it.category == "Western"
        }.take(24),
        sciFiHorrorRow = published.filter {
            it.category == "Science-Fiction" || it.category == "Horreur & Fantastique"
        }.take(24),
        animationOpenRow = published.filter { it.category == "Animation & Open Movies" }.take(24)
    )
}

/**
 * ViewModel dédié à l'écran d'accueil TALATIO FILM :
 * 1. Charge instantanément le catalogue local depuis Room au démarrage sans attendre le réseau.
 * 2. Vérifie la connectivité via Android ConnectivityManager (zéro appel HTTP vers la racine `/`).
 * 3. Lance la synchronisation asynchrone vers `/api/catalog` uniquement en tâche de fond si le réseau est disponible.
 */
class HomeScreenViewModel(
    private val repository: TalatioRepository
) : ViewModel() {

    val session: StateFlow<AuthSession?> = repository.session
    val backendState: StateFlow<BackendConnectionState> = repository.backendState
    val isRefreshing: StateFlow<Boolean> = repository.isRefreshing
    val favoriteIds: StateFlow<Set<String>> = repository.favoriteIds
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val watchProgressMap: StateFlow<Map<String, Long>> = repository.watchProgressMap
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _immediateLocalCatalog = MutableStateFlow<List<VideoItem>>(emptyList())

    private val _oneClickActivating = MutableStateFlow(false)
    val oneClickActivating: StateFlow<Boolean> = _oneClickActivating.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val homeRailsState: StateFlow<HomeRailsUiState> = combine(
        repository.catalogVideos,
        _immediateLocalCatalog,
        favoriteIds
    ) { roomFlowVideos, immediateSnapshot, favIds ->
        val activeVideos = if (roomFlowVideos.isNotEmpty()) roomFlowVideos else immediateSnapshot
        buildHomeRailsUiState(activeVideos, favIds)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeRailsUiState())

    init {
        loadLocalCatalogThenSyncInBackground()
    }

    fun loadLocalCatalogThenSyncInBackground() {
        viewModelScope.launch {
            // Étape 1 : Chargement prioritaire du catalogue local Room dès l'ouverture
            val localSnapshot = repository.getLocalCatalogImmediate()
            if (localSnapshot.isNotEmpty()) {
                _immediateLocalCatalog.value = localSnapshot
            }

            // Étape 2 : Synchronisation asynchrone vers /api/catalog en tâche de fond si en ligne
            // skipIfInitialChecked = true évite un double appel avec TalatioApplication.initialize()
            if (repository.isNetworkConnected()) {
                repository.refreshCatalogFromRemote(
                    includeLiveM3u = false,
                    skipIfInitialChecked = true
                )
            }
        }
    }

    fun activateAllStreamsInOneClick() {
        if (_oneClickActivating.value) return
        viewModelScope.launch {
            _oneClickActivating.value = true
            val result = repository.activateAllStreamsInOneClick()
            _oneClickActivating.value = false
            result.onSuccess {
                _bannerMessage.value = "Tous les flux VOD & IPTV (517 programmes) sont activés !"
            }.onFailure { err ->
                _bannerMessage.value = err.message ?: "Activation impossible"
            }
        }
    }

    fun retryBackendConnection() {
        viewModelScope.launch {
            val state = repository.retryBackendConnection()
            _bannerMessage.value = if (state.isReachable) {
                "Connexion au serveur TALATIO rétablie."
            } else {
                state.errorTitle ?: "Serveur API indisponible — fallback local actif."
            }
        }
    }

    fun toggleFavorite(videoId: String) {
        viewModelScope.launch {
            repository.toggleFavorite(videoId)
        }
    }

    fun clearBannerMessage() {
        _bannerMessage.value = null
    }
}
