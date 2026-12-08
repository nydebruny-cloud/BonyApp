package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.cast.CastManager
import com.example.cast.CastSessionController
import com.example.cast.GoogleCastUiState
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.local.HealthSettings
import com.example.data.remote.BackendConnectionState
import com.example.data.repository.StreamAccessOutcome
import com.example.data.repository.TalatioRepository
import com.example.data.security.PasswordPolicyValidator
import com.example.domain.model.ActiveDeviceSession
import com.example.domain.model.AdminOverview
import com.example.domain.model.AppHealthSnapshot
import com.example.domain.model.AuthSession
import com.example.domain.model.CastSessionState
import com.example.domain.model.CatalogueSortOrder
import com.example.domain.model.DlnaDevice
import com.example.domain.model.DuplicateLogEntry
import com.example.domain.model.InvoiceRecord
import com.example.domain.model.LoginOutcome
import com.example.domain.model.PasswordStrengthResult
import com.example.domain.model.PlaylistImportProgress
import com.example.domain.model.PlaylistSource
import com.example.domain.model.SourcePlaylistFilter
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.TwoFactorSetupInfo
import com.example.domain.model.VideoItem
import com.example.player.SubtitleOption
import com.example.player.VideoQualityOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class HomeRailsUiState(
    val heroVideo: VideoItem? = null,
    val totalCatalogCount: Int = 0,
    val vodCount: Int = 0,
    val liveCount: Int = 0,
    val favoriteChannelsRow: List<VideoItem> = emptyList(),
    val plutoFrRow: List<VideoItem> = emptyList(),
    val iptvMoviesRow: List<VideoItem> = emptyList(),
    val streamsFrRow: List<VideoItem> = emptyList(),
    val freeTvRow: List<VideoItem> = emptyList(),
    val freeTvMoviesRow: List<VideoItem> = emptyList(),
    val openCinemaVodRow: List<VideoItem> = emptyList(),
    val thrillerNoirRow: List<VideoItem> = emptyList(),
    val actionWesternRow: List<VideoItem> = emptyList(),
    val sciFiHorrorRow: List<VideoItem> = emptyList(),
    val animationOpenRow: List<VideoItem> = emptyList()
)

data class CatalogueFilterState(
    val query: String = "",
    val sourceFilter: SourcePlaylistFilter = SourcePlaylistFilter.ALL,
    val selectedRegion: String = "Monde entier",
    val selectedCategory: String = "Toutes",
    val sortOrder: CatalogueSortOrder = CatalogueSortOrder.POPULAR
)

class MainAppViewModel(
    private val repository: TalatioRepository
) : ViewModel() {

    val session: StateFlow<AuthSession?> = repository.session
    val isRefreshing: StateFlow<Boolean> = repository.isRefreshing
    val backendState: StateFlow<BackendConnectionState> = repository.backendState
    val healthSettings: StateFlow<HealthSettings> = repository.healthSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthSettings())
    val channelReachability: StateFlow<Map<String, Boolean>> = repository.channelReachability
    val favoriteIds: StateFlow<Set<String>> = repository.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val watchProgressMap: StateFlow<Map<String, Long>> = repository.watchProgressMap
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val allVideos: StateFlow<List<VideoItem>> = repository.catalogVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedPlaylists: StateFlow<List<PlaylistSource>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _filterState = MutableStateFlow(CatalogueFilterState())
    val filterState: StateFlow<CatalogueFilterState> = _filterState.asStateFlow()

    private val _oneClickActivating = MutableStateFlow(false)
    val oneClickActivating: StateFlow<Boolean> = _oneClickActivating.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val homeRailsState: StateFlow<HomeRailsUiState> = combine(allVideos, session, favoriteIds) { videos, _, favIds ->
        buildHomeRailsUiState(videos, favIds)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeRailsUiState())

    val filteredCatalogue: StateFlow<List<VideoItem>> = combine(allVideos, _filterState, favoriteIds) { videos, filter, favIds ->
        val base = videos.filter { it.published }
        val bySource = when (filter.sourceFilter) {
            SourcePlaylistFilter.ALL -> base
            SourcePlaylistFilter.VOD_FILMS -> base.filter { !it.isLiveStream }
            SourcePlaylistFilter.LIVE_ALL -> base.filter { it.isLiveStream }
            SourcePlaylistFilter.PLUTO_TV_FR -> base.filter { it.sourcePlaylist == "plutotv_fr" }
            SourcePlaylistFilter.FAVORITES -> base.filter { it.id in favIds }
            SourcePlaylistFilter.IPTV_ORG_MOVIES -> base.filter { it.sourcePlaylist == "iptv_movies" }
            SourcePlaylistFilter.FREE_TV_MOVIES -> base.filter { it.sourcePlaylist == "free_tv_movies" }
            SourcePlaylistFilter.STREAMS_FR -> base.filter { it.sourcePlaylist == "streams_fr" }
            SourcePlaylistFilter.FREE_TV_IPTV -> base.filter { it.sourcePlaylist == "free_tv" }
            SourcePlaylistFilter.IPTV_NEWS -> base.filter { it.sourcePlaylist == "iptv_news" }
            SourcePlaylistFilter.IPTV_MUSIC -> base.filter { it.sourcePlaylist == "iptv_music" }
            SourcePlaylistFilter.IPTV_KIDS -> base.filter { it.sourcePlaylist == "iptv_kids" }
            SourcePlaylistFilter.IPTV_DOCS -> base.filter { it.sourcePlaylist == "iptv_docs" }
            SourcePlaylistFilter.IPTV_ENTERTAINMENT -> base.filter { it.sourcePlaylist == "iptv_entertainment" }
            SourcePlaylistFilter.IPTV_GENERAL -> base.filter { it.sourcePlaylist == "iptv_general" }
        }
        val byRegion = if (filter.selectedRegion == "Monde entier") {
            bySource
        } else {
            bySource.filter { it.originRegion.equals(filter.selectedRegion, ignoreCase = true) }
        }
        val byCategory = if (filter.selectedCategory == "Toutes") {
            byRegion
        } else {
            byRegion.filter { it.category.equals(filter.selectedCategory, ignoreCase = true) }
        }
        val q = filter.query.trim().lowercase()
        val byQuery = if (q.isEmpty()) {
            byCategory
        } else {
            byCategory.filter {
                it.title.lowercase().contains(q) ||
                    it.director.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.originRegion.lowercase().contains(q)
            }
        }
        val favRank = favIds.withIndex().associate { it.value to it.index }
        when (filter.sortOrder) {
            CatalogueSortOrder.POPULAR -> if (filter.sourceFilter == SourcePlaylistFilter.FAVORITES) {
                byQuery.sortedBy { favRank[it.id] ?: Int.MAX_VALUE }
            } else {
                byQuery.sortedByDescending { it.trendingScore }
            }
            CatalogueSortOrder.RECENT -> byQuery.sortedByDescending { it.releaseYear }
            CatalogueSortOrder.DURATION -> byQuery.sortedByDescending { it.durationSec }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    fun syncLiveM3uPlaylists() {
        viewModelScope.launch {
            repository.refreshCatalogFromRemote(includeLiveM3u = true)
            val state = repository.backendState.value
            _bannerMessage.value = if (state.isReachable) {
                "Playlists M3U/M3U8 et API synchronisées."
            } else {
                "Playlists M3U synchronisées (mode hors-ligne API : ${state.errorTitle ?: "fallback actif"})."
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

    fun moveFavoriteUp(videoId: String) {
        viewModelScope.launch {
            repository.moveFavoriteUp(videoId)
        }
    }

    fun updateSearchQuery(query: String) {
        _filterState.value = _filterState.value.copy(query = query)
    }

    fun selectSourceFilter(source: SourcePlaylistFilter) {
        _filterState.value = _filterState.value.copy(sourceFilter = source)
    }

    fun applySourceKey(sourceKey: String) {
        val matched = SourcePlaylistFilter.entries.firstOrNull { it.key == sourceKey }
            ?: SourcePlaylistFilter.ALL
        _filterState.value = _filterState.value.copy(sourceFilter = matched)
    }

    fun selectRegion(region: String) {
        _filterState.value = _filterState.value.copy(selectedRegion = region)
    }

    fun selectCategory(category: String) {
        _filterState.value = _filterState.value.copy(selectedCategory = category)
    }

    fun selectSortOrder(order: CatalogueSortOrder) {
        _filterState.value = _filterState.value.copy(sortOrder = order)
    }

    fun probeVisibleChannels(visibleItems: List<VideoItem>) {
        viewModelScope.launch {
            repository.probeVisibleChannels(visibleItems)
        }
    }

    fun clearBannerMessage() {
        _bannerMessage.value = null
    }
}

sealed interface PlayerUiState {
    data object Loading : PlayerUiState
    data class Ready(
        val video: VideoItem,
        val streamInfo: StreamPlaybackInfo,
        val initialPositionMs: Long,
        val upNextVideo: VideoItem?,
        val tokenRenewCount: Int = 0
    ) : PlayerUiState

    data class GateRequired(
        val video: VideoItem,
        val isSubscriptionMissing: Boolean,
        val message: String
    ) : PlayerUiState

    data class Error(val message: String) : PlayerUiState
}

class PlayerViewModel(
    private val repository: TalatioRepository,
    private val castSessionController: CastSessionController? = null,
    private val castManager: CastManager? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Loading)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val castState: StateFlow<CastSessionState> =
        castSessionController?.state ?: MutableStateFlow<CastSessionState>(CastSessionState.Idle).asStateFlow()

    val googleCastState: StateFlow<GoogleCastUiState> =
        castManager?.uiState ?: MutableStateFlow(GoogleCastUiState()).asStateFlow()

    val activeSessions: StateFlow<List<ActiveDeviceSession>> = repository.activeSessions

    private val _castQuotaError = MutableStateFlow<String?>(null)
    val castQuotaError: StateFlow<String?> = _castQuotaError.asStateFlow()

    private var lastGoogleCastDeviceName: String? = null
    private var lastDlnaDeviceName: String? = null

    init {
        if (castManager != null) {
            viewModelScope.launch {
                var wasCasting = false
                castManager.uiState.collect { state ->
                    if (state.isCasting && !wasCasting) {
                        wasCasting = true
                        val targetName = state.deviceName.ifBlank { "Chromecast / TV" }
                        repository.registerCastScreenSession(
                            deviceName = targetName,
                            platform = "Chromecast / Google TV",
                            mediaProtocol = "Chromecast"
                        ).onSuccess {
                            lastGoogleCastDeviceName = targetName
                            _castQuotaError.value = null
                        }.onFailure { err ->
                            lastGoogleCastDeviceName = null
                            _castQuotaError.value = err.message
                            castManager.disconnectCast()
                        }
                    } else if (!state.isCasting && wasCasting) {
                        wasCasting = false
                        lastGoogleCastDeviceName?.let { previous ->
                            repository.markCastScreenInactive(previous)
                        }
                        lastGoogleCastDeviceName = null
                    }
                }
            }
        }
    }

    val favoriteIds: StateFlow<Set<String>> = repository.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val castingEnabled: StateFlow<Boolean> = MutableStateFlow(true).also { flow ->
        viewModelScope.launch {
            repository.healthSettings.collect { settings ->
                flow.value = settings.castingEnabled
            }
        }
    }.asStateFlow()

    fun toggleFavorite(videoId: String) {
        viewModelScope.launch {
            repository.toggleFavorite(videoId)
        }
    }

    private val _selectedQuality = MutableStateFlow(VideoQualityOption.AUTO)
    val selectedQuality: StateFlow<VideoQualityOption> = _selectedQuality.asStateFlow()

    private val _selectedSubtitle = MutableStateFlow(SubtitleOption.FR)
    val selectedSubtitle: StateFlow<SubtitleOption> = _selectedSubtitle.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var renewalJob: Job? = null

    fun loadVideo(videoId: String) {
        renewalJob?.cancel()
        viewModelScope.launch {
            _uiState.value = PlayerUiState.Loading
            val video = repository.getVideoById(videoId)
            if (video == null) {
                _uiState.value = PlayerUiState.Error("Programme introuvable ($videoId).")
                return@launch
            }
            when (val outcome = repository.requestStreamAccess(video, renew = false)) {
                is StreamAccessOutcome.Allowed -> {
                    val savedPos = if (video.isLiveStream) 0L else repository.readWatchProgress(video.id)
                    val upNext = findUpNext(video)
                    _uiState.value = PlayerUiState.Ready(
                        video = video,
                        streamInfo = outcome.info,
                        initialPositionMs = savedPos,
                        upNextVideo = upNext
                    )
                    scheduleHmacAutoRenewal(video, outcome.info.expires)
                }
                is StreamAccessOutcome.SubscriptionRequired -> {
                    _uiState.value = PlayerUiState.GateRequired(video, true, outcome.message)
                }
                is StreamAccessOutcome.AuthRequired -> {
                    _uiState.value = PlayerUiState.GateRequired(video, false, outcome.message)
                }
                is StreamAccessOutcome.Error -> {
                    _uiState.value = PlayerUiState.Error(outcome.message)
                }
            }
        }
    }

    private fun scheduleHmacAutoRenewal(video: VideoItem, expiresEpochSec: Long) {
        renewalJob?.cancel()
        renewalJob = viewModelScope.launch {
            var currentExpires = expiresEpochSec
            while (isActive) {
                val nowSec = System.currentTimeMillis() / 1000L
                val delaySec = (currentExpires - nowSec - 90L).coerceAtLeast(15L)
                delay(delaySec * 1000L)
                val outcome = repository.requestStreamAccess(video, renew = true)
                if (outcome is StreamAccessOutcome.Allowed) {
                    currentExpires = outcome.info.expires
                    val state = _uiState.value
                    if (state is PlayerUiState.Ready) {
                        _uiState.value = state.copy(
                            streamInfo = outcome.info,
                            tokenRenewCount = state.tokenRenewCount + 1
                        )
                    }
                }
            }
        }
    }

    fun persistProgress(videoId: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.saveWatchProgress(videoId, positionMs, durationMs)
        }
    }

    fun setQuality(quality: VideoQualityOption) {
        _selectedQuality.value = quality
    }

    fun setSubtitle(subtitle: SubtitleOption) {
        _selectedSubtitle.value = subtitle
    }

    fun setSpeed(speed: Float) {
        _playbackSpeed.value = speed
    }

    fun toggleLock() {
        _isLocked.value = !_isLocked.value
    }

    fun openCastDiscovery() {
        viewModelScope.launch {
            castSessionController?.openCastPickerAndDiscover()
        }
    }

    fun startCastingToDevice(device: DlnaDevice, resumePositionMs: Long) {
        val ready = _uiState.value as? PlayerUiState.Ready ?: return
        viewModelScope.launch {
            val protocol = if (device.supportsDial) "DIAL / DLNA" else "DLNA / UPnP"
            val platform = if (device.supportsDial) "Smart TV DIAL" else "TV / Box DLNA"
            repository.registerCastScreenSession(
                deviceName = device.friendlyName,
                platform = platform,
                mediaProtocol = protocol
            ).onSuccess {
                lastDlnaDeviceName = device.friendlyName
                _castQuotaError.value = null
                castSessionController?.startCasting(
                    device = device,
                    video = ready.video,
                    streamUrl = ready.streamInfo.streamUrl,
                    resumePositionMs = resumePositionMs
                )
            }.onFailure { err ->
                _castQuotaError.value = err.message
                castSessionController?.dismissDialog()
            }
        }
    }

    fun toggleCastPlayPause() {
        castSessionController?.togglePlayPause()
    }

    fun setCastVolume(percent: Int) {
        castSessionController?.setVolume(percent)
    }

    fun stopCastingAndReturnLocal() {
        castSessionController?.stopCastingAndReturnLocal()
        val previous = lastDlnaDeviceName
        lastDlnaDeviceName = null
        if (!previous.isNullOrBlank()) {
            viewModelScope.launch {
                repository.markCastScreenInactive(previous)
            }
        }
    }

    fun dismissCastDialog() {
        castSessionController?.dismissDialog()
    }

    fun dismissCastQuotaError() {
        _castQuotaError.value = null
    }

    fun attachLocalPlayerForCast(exoPlayer: ExoPlayer, video: VideoItem, streamInfo: StreamPlaybackInfo) {
        castManager?.attachLocalPlayer(exoPlayer, video, streamInfo)
    }

    fun detachLocalPlayerForCast(exoPlayer: ExoPlayer) {
        castManager?.detachLocalPlayer(exoPlayer)
    }

    fun toggleGoogleCastPlayPause() {
        castManager?.togglePlayPause()
    }

    fun seekGoogleCast(positionMs: Long) {
        castManager?.seekTo(positionMs)
    }

    fun disconnectGoogleCast() {
        castManager?.disconnectCast()
    }

    private suspend fun findUpNext(current: VideoItem): VideoItem? {
        if (current.isLiveStream) return null
        val list = repository.catalogVideos.first()
        return list.firstOrNull {
            it.id != current.id && !it.isLiveStream && it.category == current.category
        } ?: list.firstOrNull { it.id != current.id && !it.isLiveStream }
    }

    override fun onCleared() {
        renewalJob?.cancel()
        super.onCleared()
    }
}

class AuthViewModel(
    private val repository: TalatioRepository
) : ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _passwordStrength = MutableStateFlow(PasswordPolicyValidator.evaluate(""))
    val passwordStrength: StateFlow<PasswordStrengthResult> = _passwordStrength.asStateFlow()

    fun onRegisterPasswordChanged(password: String) {
        _passwordStrength.value = PasswordPolicyValidator.evaluate(password)
    }

    fun login(
        email: String,
        password: String,
        onAuthenticated: () -> Unit,
        onRequireTwoFactor: (tempToken: String, email: String) -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            when (val res = repository.login(email, password)) {
                is LoginOutcome.Authenticated -> onAuthenticated()
                is LoginOutcome.TwoFactorRequired -> onRequireTwoFactor(res.tempToken, res.email)
                is LoginOutcome.Error -> _errorMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun register(
        email: String,
        password: String,
        displayName: String,
        onAuthenticated: () -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            when (val res = repository.register(email, password, displayName)) {
                is LoginOutcome.Authenticated -> onAuthenticated()
                is LoginOutcome.TwoFactorRequired -> Unit
                is LoginOutcome.Error -> _errorMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun verifyTwoFactor(
        tempToken: String,
        email: String,
        code: String,
        onAuthenticated: () -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            when (val res = repository.verifyTwoFactor(tempToken, email, code)) {
                is LoginOutcome.Authenticated -> onAuthenticated()
                is LoginOutcome.TwoFactorRequired -> Unit
                is LoginOutcome.Error -> _errorMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }
}

class ProfileAdminViewModel(
    private val repository: TalatioRepository
) : ViewModel() {

    val session: StateFlow<AuthSession?> = repository.session
    val allVideos: StateFlow<List<VideoItem>> = repository.catalogVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedPlaylists: StateFlow<List<PlaylistSource>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val duplicateLogs: StateFlow<List<DuplicateLogEntry>> = repository.duplicateLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val importProgress: StateFlow<PlaylistImportProgress> = repository.importProgress
    val healthSettings: StateFlow<HealthSettings> = repository.healthSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthSettings())
    val plans: List<SubscriptionPlan> = repository.getSubscriptionPlans()

    val activeSessions: StateFlow<List<ActiveDeviceSession>> = repository.activeSessions

    private val _invoices = MutableStateFlow<List<InvoiceRecord>>(emptyList())
    val invoices: StateFlow<List<InvoiceRecord>> = _invoices.asStateFlow()

    private val _twoFactorSetup = MutableStateFlow<TwoFactorSetupInfo?>(null)
    val twoFactorSetup: StateFlow<TwoFactorSetupInfo?> = _twoFactorSetup.asStateFlow()

    private val _adminOverview = MutableStateFlow<AdminOverview?>(null)
    val adminOverview: StateFlow<AdminOverview?> = _adminOverview.asStateFlow()

    private val _healthSnapshot = MutableStateFlow(AppHealthSnapshot())
    val healthSnapshot: StateFlow<AppHealthSnapshot> = _healthSnapshot.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun loadProfileData() {
        viewModelScope.launch {
            repository.getActiveSessions()
            _invoices.value = repository.getInvoices()
        }
    }

    fun loadAdminOverview() {
        viewModelScope.launch {
            _adminOverview.value = repository.getAdminOverview()
        }
    }

    fun updateDisplayName(name: String) {
        viewModelScope.launch {
            repository.updateDisplayName(name)
                .onSuccess { _statusMessage.value = "Nom d'affichage mis à jour." }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun initTwoFactorSetup() {
        viewModelScope.launch {
            _twoFactorSetup.value = repository.setupTwoFactor()
        }
    }

    fun confirmEnableTwoFactor(code: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            repository.enableTwoFactor(code)
                .onSuccess {
                    _statusMessage.value = "Double authentification 2FA activée."
                    onSuccess()
                }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun disableTwoFactor(code: String) {
        viewModelScope.launch {
            repository.disableTwoFactor(code)
                .onSuccess { _statusMessage.value = "2FA désactivée." }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            repository.revokeDeviceSession(sessionId)
            _statusMessage.value = "Appareil révoqué."
        }
    }

    fun registerCastScreen(
        deviceName: String,
        platform: String = "Chromecast / Google TV",
        mediaProtocol: String = "Chromecast"
    ) {
        viewModelScope.launch {
            repository.registerCastScreenSession(
                deviceName = deviceName,
                platform = platform,
                mediaProtocol = mediaProtocol
            ).onSuccess { added ->
                _statusMessage.value = "Écran « ${added.deviceName} » connecté (${repository.activeSessions.value.size}/5)."
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Impossible d'ajouter cet écran."
            }
        }
    }

    fun checkoutPlan(planId: String, onOpenStripeUrl: (String) -> Unit, onActivated: () -> Unit) {
        viewModelScope.launch {
            val (stripeUrl, _) = repository.checkoutStripeOrDemo(planId)
            if (!stripeUrl.isNullOrBlank()) {
                onOpenStripeUrl(stripeUrl)
            } else {
                _invoices.value = repository.getInvoices()
                _statusMessage.value = "Formule activée en mode Démo Instantanée !"
                onActivated()
            }
        }
    }

    fun addAdminVideo(
        title: String,
        description: String,
        category: String,
        streamUrl: String,
        thumbnailUrl: String,
        director: String,
        region: String,
        releaseYear: Int,
        durationSec: Int,
        isLiveStream: Boolean,
        drmPolicy: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            repository.addAdminVideo(
                title = title,
                description = description,
                category = category,
                streamUrl = streamUrl,
                thumbnailUrl = thumbnailUrl,
                director = director,
                region = region,
                releaseYear = releaseYear,
                durationSec = durationSec,
                isLiveStream = isLiveStream,
                drmPolicy = drmPolicy
            ).onSuccess {
                _adminOverview.value = repository.getAdminOverview()
                _statusMessage.value = "Programme ajouté : ${it.title}"
                onSuccess()
            }.onFailure {
                _statusMessage.value = it.message
            }
        }
    }

    fun toggleVideoPublished(videoId: String, published: Boolean) {
        viewModelScope.launch {
            repository.toggleVideoPublished(videoId, published)
            _adminOverview.value = repository.getAdminOverview()
        }
    }

    fun executeAllPlaylists() {
        viewModelScope.launch {
            val updated = repository.executeSavedPlaylists(respectInterval = false, bypassCircuitBreaker = true)
            _adminOverview.value = repository.getAdminOverview()
            _healthSnapshot.value = repository.getAppHealthSnapshot()
            _statusMessage.value = "${updated.size} playlists synchronisées."
        }
    }

    fun refreshSinglePlaylist(sourceKey: String) {
        viewModelScope.launch {
            repository.executeSavedPlaylists(
                targetKeys = setOf(sourceKey),
                respectInterval = false,
                bypassCircuitBreaker = true
            )
            _adminOverview.value = repository.getAdminOverview()
            _healthSnapshot.value = repository.getAppHealthSnapshot()
            _statusMessage.value = "Playlist rafraîchie."
        }
    }

    fun cancelPlaylistImport() {
        repository.cancelPlaylistImport()
        _statusMessage.value = "Synchronisation annulée."
    }

    fun togglePlaylistEnabled(sourceKey: String, enabled: Boolean) {
        viewModelScope.launch {
            val res = repository.setPlaylistEnabled(sourceKey, enabled)
            _adminOverview.value = repository.getAdminOverview()
            _healthSnapshot.value = repository.getAppHealthSnapshot()
            if (res != null) {
                _statusMessage.value = if (enabled) {
                    "Playlist « ${res.name} » réactivée."
                } else {
                    "Playlist « ${res.name} » désactivée."
                }
            }
        }
    }

    fun deletePlaylist(sourceKey: String) {
        viewModelScope.launch {
            repository.deletePlaylist(sourceKey)
            _adminOverview.value = repository.getAdminOverview()
            _healthSnapshot.value = repository.getAppHealthSnapshot()
            _statusMessage.value = "Playlist supprimée."
        }
    }

    fun restoreMergedPlaylist(playlistIdOrKey: String) {
        viewModelScope.launch {
            repository.restoreMergedPlaylist(playlistIdOrKey)
                .onSuccess { pl ->
                    _adminOverview.value = repository.getAdminOverview()
                    _healthSnapshot.value = repository.getAppHealthSnapshot()
                    _statusMessage.value = "Playlist « ${pl.name} » restaurée."
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Impossible de restaurer cette playlist."
                }
        }
    }

    fun upsertAndExecutePlaylist(name: String, url: String, category: String = "Personnalisée") {
        viewModelScope.launch {
            repository.upsertAndExecutePlaylist(name = name, url = url, category = category)
                .onSuccess { pl ->
                    _adminOverview.value = repository.getAdminOverview()
                    _healthSnapshot.value = repository.getAppHealthSnapshot()
                    _statusMessage.value = "Playlist « ${pl.name} » enregistrée et exécutée (${pl.channelCount} flux liés)."
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Erreur lors de l'exécution de la playlist."
                }
        }
    }

    fun loadHealthSnapshot() {
        viewModelScope.launch {
            _healthSnapshot.value = repository.getAppHealthSnapshot()
        }
    }

    fun clearLogoCache() {
        viewModelScope.launch {
            repository.clearLogoCache()
            _healthSnapshot.value = repository.getAppHealthSnapshot()
            _statusMessage.value = "Cache logos vidé."
        }
    }

    fun updateRefreshInterval(hours: Int) {
        viewModelScope.launch {
            repository.updateRefreshIntervalHours(hours)
            _healthSnapshot.value = repository.getAppHealthSnapshot()
        }
    }

    fun updateMaxChannelsCap(cap: Int) {
        viewModelScope.launch {
            repository.updateMaxChannelsCap(cap)
            _healthSnapshot.value = repository.getAppHealthSnapshot()
        }
    }

    fun setCastingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setCastingEnabled(enabled)
            _healthSnapshot.value = repository.getAppHealthSnapshot()
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}

class TalatioViewModelFactory(
    private val repository: TalatioRepository,
    private val castSessionController: CastSessionController? = null,
    private val castManager: CastManager? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(HomeScreenViewModel::class.java) -> HomeScreenViewModel(repository) as T
            modelClass.isAssignableFrom(MainAppViewModel::class.java) -> MainAppViewModel(repository) as T
            modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(repository, castSessionController, castManager) as T
            modelClass.isAssignableFrom(AuthViewModel::class.java) -> AuthViewModel(repository) as T
            modelClass.isAssignableFrom(ProfileAdminViewModel::class.java) -> ProfileAdminViewModel(repository) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
