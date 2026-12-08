package com.example.data.repository

import android.os.Build
import android.util.Log
import com.example.data.firebase.CloudFavorite
import com.example.di.NetworkModule
import com.example.data.firebase.CloudPlaylist
import com.example.data.firebase.CloudSyncGateway
import com.example.data.firebase.CloudWatchProgress
import com.example.data.local.ChannelDao
import com.example.data.local.DuplicateLogDao
import com.example.data.local.FavoriteDao
import com.example.data.local.FavoriteRoomEntity
import com.example.data.local.HealthSettings
import com.example.data.local.PlaylistChannelCrossRef
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistRoomEntity
import com.example.data.local.TalatioHealthPreferences
import com.example.data.local.VideoDao
import com.example.data.local.WatchProgressDao
import com.example.data.local.WatchProgressRoomEntity
import com.example.data.local.toDomain
import com.example.data.local.toRoomEntity
import com.example.data.playlist.DuplicateResolver
import com.example.data.playlist.EmbeddedCatalogSeed
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.playlist.PlaylistFetchOutcome
import com.example.data.playlist.PlaylistHealthMonitor
import com.example.data.playlist.UrlNormalizer
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.ApiEndpointValidator
import com.example.data.remote.BackendConnectionState
import com.example.data.remote.CheckoutRequestDto
import com.example.data.remote.CreateVideoRequestDto
import com.example.data.remote.LoginRequestDto
import com.example.data.remote.NetworkFailureKind
import com.example.data.remote.PublishToggleRequestDto
import com.example.data.remote.RegisterCastSessionRequestDto
import com.example.data.remote.RegisterRequestDto
import com.example.data.remote.TalatioApiService
import com.example.data.remote.TwoFactorCodeRequestDto
import com.example.data.remote.UpdateProfileRequestDto
import com.example.data.remote.UserDto
import com.example.data.remote.VerifyTwoFactorRequestDto
import com.example.data.remote.VideoDto
import com.example.data.security.HmacValidator
import com.example.data.security.PasswordPolicyValidator
import com.example.data.security.SecureVault
import com.example.domain.model.ActiveDeviceSession
import com.example.domain.model.AdminOverview
import com.example.domain.model.AppHealthSnapshot
import com.example.domain.model.AuthSession
import com.example.domain.model.ChannelItem
import com.example.domain.model.DrmInfo
import com.example.domain.model.DuplicateLogEntry
import com.example.domain.model.InvoiceRecord
import com.example.domain.model.LoginOutcome
import com.example.domain.model.PlaylistImportProgress
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.domain.model.StreamAccessLog
import com.example.domain.model.StreamPlaybackInfo
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.SubtitleTrackInfo
import com.example.domain.model.TalatioConstants
import com.example.domain.model.TwoFactorSetupInfo
import com.example.domain.model.UserProfile
import com.example.domain.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface StreamAccessOutcome {
    data class Allowed(val info: StreamPlaybackInfo) : StreamAccessOutcome
    data class SubscriptionRequired(val message: String) : StreamAccessOutcome
    data class AuthRequired(val message: String) : StreamAccessOutcome
    data class Error(val message: String) : StreamAccessOutcome
}

private sealed interface RemoteCallResult<out T> {
    data class HttpSuccess<T>(val response: Response<T>) : RemoteCallResult<T>
    data class TransportFailure(
        val kind: NetworkFailureKind,
        val title: String,
        val message: String
    ) : RemoteCallResult<Nothing>
}

class TalatioRepository(
    private val apiServiceProvider: () -> TalatioApiService?,
    private val endpointValidationProvider: () -> ApiEndpointValidation,
    private val videoDao: VideoDao,
    private val playlistDao: PlaylistDao,
    private val favoriteDao: FavoriteDao,
    private val watchProgressDao: WatchProgressDao,
    private val vault: SecureVault,
    private val playlistEngine: M3uPlaylistSyncEngine,
    private val channelDao: ChannelDao? = null,
    private val duplicateLogDao: DuplicateLogDao? = null,
    private val healthPreferences: TalatioHealthPreferences? = null,
    private val healthMonitor: PlaylistHealthMonitor? = null,
    private val duplicateResolver: DuplicateResolver = DuplicateResolver(),
    private val cloudSyncGateway: CloudSyncGateway? = null,
    private val networkConnectivityProvider: () -> Boolean = { true },
    private val cloudSyncGatewayProvider: (() -> CloudSyncGateway?)? = null
) {
    constructor(
        apiService: TalatioApiService,
        videoDao: VideoDao,
        playlistDao: PlaylistDao,
        favoriteDao: FavoriteDao,
        watchProgressDao: WatchProgressDao,
        vault: SecureVault,
        playlistEngine: M3uPlaylistSyncEngine,
        channelDao: ChannelDao? = null,
        duplicateLogDao: DuplicateLogDao? = null
    ) : this(
        apiServiceProvider = { apiService },
        endpointValidationProvider = { ApiEndpointValidator.validate(NetworkModule.provideBaseUrl()) },
        videoDao = videoDao,
        playlistDao = playlistDao,
        favoriteDao = favoriteDao,
        watchProgressDao = watchProgressDao,
        vault = vault,
        playlistEngine = playlistEngine,
        channelDao = channelDao,
        duplicateLogDao = duplicateLogDao
    )

    companion object {
        private const val TAG = "TalatioRepository"
    }

    private val localHmacSecret = "talatio_film_android_hmac_2026_villeurbanne"

    private val _session = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _importProgress = MutableStateFlow(PlaylistImportProgress())
    val importProgress: StateFlow<PlaylistImportProgress> = _importProgress.asStateFlow()

    private val _inMemoryDuplicateLogs = MutableStateFlow<List<DuplicateLogEntry>>(emptyList())

    private val seedMutex = Mutex()
    private val catalogRefreshMutex = Mutex()

    @Volatile
    private var initialRemoteSyncCompleted = false

    @Volatile
    private var initialLiveM3uSynced = false

    private val resolvedCloudGateway: CloudSyncGateway? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        cloudSyncGateway ?: cloudSyncGatewayProvider?.invoke()
    }

    private var activePlaylistImportJob: Job? = null

    private val _backendState = MutableStateFlow(
        BackendConnectionState(
            configuredUrl = endpointValidationProvider().configuredUrl
        )
    )
    val backendState: StateFlow<BackendConnectionState> = _backendState.asStateFlow()



    private val _standaloneLogs = MutableStateFlow(
        listOf(
            StreamAccessLog(
                id = "log_1",
                userEmail = TalatioConstants.DEMO_SUBSCRIBER_EMAIL,
                videoTitle = "Charade",
                platform = "mobile",
                ipAddress = "10.0.2.15",
                status = "200 OK (HMAC Signed)",
                timestamp = "À l'instant"
            ),
            StreamAccessLog(
                id = "log_2",
                userEmail = TalatioConstants.DEMO_ADMIN_EMAIL,
                videoTitle = "Arte",
                platform = "android-tv",
                ipAddress = "192.168.1.24",
                status = "200 OK (HLS Renewed)",
                timestamp = "Il y a 4 min"
            ),
            StreamAccessLog(
                id = "log_3",
                userEmail = TalatioConstants.DEMO_DISCOVERY_EMAIL,
                videoTitle = "Tears of Steel",
                platform = "mobile",
                ipAddress = "10.0.2.16",
                status = "403 SUBSCRIPTION_REQUIRED",
                timestamp = "Il y a 12 min"
            )
        )
    )

    private val _standaloneSessions = MutableStateFlow<List<ActiveDeviceSession>>(emptyList())
    val activeSessions: StateFlow<List<ActiveDeviceSession>> = _standaloneSessions.asStateFlow()
    private val _standaloneInvoices = MutableStateFlow<List<InvoiceRecord>>(emptyList())
    private var pendingStandaloneTwoFactorSecret: String? = null
    private var pendingStandaloneBackupCodes: List<String> = emptyList()
    private val standaloneRegisteredUsers = mutableMapOf(
        TalatioConstants.DEMO_SUBSCRIBER_EMAIL to Triple(
            TalatioConstants.DEMO_SUBSCRIBER_PASS,
            UserProfile(
                id = "usr_abonne",
                email = TalatioConstants.DEMO_SUBSCRIBER_EMAIL,
                displayName = "Cinéphile Abonné",
                role = "subscriber",
                subscriptionActive = true,
                subscriptionPlan = "Première Annuel",
                subscriptionExpiresAt = "2027-12-01",
                twoFactorEnabled = false
            ),
            false
        ),
        TalatioConstants.DEMO_DISCOVERY_EMAIL to Triple(
            TalatioConstants.DEMO_DISCOVERY_PASS,
            UserProfile(
                id = "usr_decouverte",
                email = TalatioConstants.DEMO_DISCOVERY_EMAIL,
                displayName = "Compte Découverte",
                role = "user",
                subscriptionActive = false,
                subscriptionPlan = "Découverte",
                subscriptionExpiresAt = null,
                twoFactorEnabled = false
            ),
            false
        ),
        TalatioConstants.DEMO_ADMIN_EMAIL to Triple(
            TalatioConstants.DEMO_ADMIN_PASS,
            UserProfile(
                id = "usr_admin",
                email = TalatioConstants.DEMO_ADMIN_EMAIL,
                displayName = "Boniface-Gildas TEMBE",
                role = "admin",
                subscriptionActive = true,
                subscriptionPlan = "Studio Admin",
                subscriptionExpiresAt = "2099-12-31",
                twoFactorEnabled = false
            ),
            false
        )
    )

    val catalogVideos: Flow<List<VideoItem>> =
        videoDao.observeAllVideos().map { entities -> entities.map { it.toDomain() } }

    val playlists: Flow<List<PlaylistSource>> =
        playlistDao.observeAllPlaylists().map { entities -> entities.map { it.toDomain() } }

    val duplicateLogs: Flow<List<DuplicateLogEntry>> =
        duplicateLogDao?.observeAllLogs()?.map { list -> list.map { it.toDomain() } }
            ?: _inMemoryDuplicateLogs.asStateFlow()

    val healthSettings: Flow<HealthSettings> =
        healthPreferences?.settingsFlow ?: flowOf(HealthSettings())

    val channelReachability: StateFlow<Map<String, Boolean>> =
        healthMonitor?.channelReachability ?: MutableStateFlow(emptyMap())

    val favoriteIds: Flow<Set<String>> =
        favoriteDao.observeFavoriteIds().map { it.toSet() }

    val watchProgressMap: Flow<Map<String, Long>> =
        watchProgressDao.observeAllProgress().map { list ->
            list.associate { it.videoId to it.positionMs }
        }

    fun isNetworkConnected(): Boolean = runCatching { networkConnectivityProvider() }.getOrDefault(false)

    suspend fun getLocalCatalogImmediate(): List<VideoItem> = withContext(Dispatchers.IO) {
        ensureLocalCatalogSeeded()
        videoDao.observeAllVideos().first().map { it.toDomain() }
    }

    private suspend fun ensureLocalCatalogSeeded(): Int = seedMutex.withLock {
        val currentCount = videoDao.countVideos()
        if (currentCount == 0) {
            val seedEntities = withContext(Dispatchers.Default) {
                playlistEngine.deduplicateVideos(EmbeddedCatalogSeed.buildInitial517Catalog())
                    .map { it.toRoomEntity() }
            }
            videoDao.upsertVideosInBatches(seedEntities)
        } else if (videoDao.countByPlaylist("free_tv_movies") == 0) {
            val extraMovieEntities = withContext(Dispatchers.Default) {
                EmbeddedCatalogSeed.buildInitial517Catalog()
                    .filter { it.sourcePlaylist == "free_tv_movies" }
                    .map { it.toRoomEntity() }
            }
            if (extraMovieEntities.isNotEmpty()) {
                videoDao.upsertVideosInBatches(extraMovieEntities)
            }
        }
        return@withLock videoDao.countVideos()
    }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        val localCount = ensureLocalCatalogSeeded()
        ensurePlaylistsRegisteredAndUpdated()

        val existingSession = vault.readSession()
        if (existingSession != null) {
            _session.value = existingSession
        } else if (!vault.hasExplicitlyLoggedOut()) {
            val permanentProfile = standaloneRegisteredUsers[TalatioConstants.DEMO_SUBSCRIBER_EMAIL]!!.second.copy(
                subscriptionActive = true,
                subscriptionPlan = "Accès Permanent 24/7",
                subscriptionExpiresAt = "Permanent"
            )
            val permanentSession = AuthSession(
                accessToken = "jwt_perm_${UUID.randomUUID()}",
                refreshToken = "jwt_refresh_perm_${UUID.randomUUID()}",
                user = permanentProfile,
                isStandaloneMode = true
            )
            persistActiveSession(permanentSession)
        }
        ensureDeviceSessionsInitialized()

        _backendState.value = _backendState.value.copy(
            hasLocalCatalog = localCount > 0,
            isFallbackActive = localCount > 0
        )

        yield()
        refreshCatalogFromRemote(includeLiveM3u = true, skipIfInitialChecked = true)
    }

    suspend fun retryBackendConnection(): BackendConnectionState = withContext(Dispatchers.IO) {
        _backendState.value = _backendState.value.copy(
            retryCount = _backendState.value.retryCount + 1
        )
        refreshCatalogFromRemote(includeLiveM3u = true, skipIfInitialChecked = false)
        _backendState.value
    }

    suspend fun connectActiveUserToBackend() = withContext(Dispatchers.IO) {
        val hasActiveAccount = _session.value != null || resolvedCloudGateway?.currentFirebaseUid() != null
        if (hasActiveAccount) {
            refreshCatalogFromRemote(includeLiveM3u = false, skipIfInitialChecked = true)
        }
    }

    suspend fun ensurePlaylistsRegisteredAndUpdated() = withContext(Dispatchers.IO) {
        val defaults = EmbeddedCatalogSeed.buildDefaultPlaylists()
        val now = System.currentTimeMillis()
        defaults.forEach { spec ->
            val existing = playlistDao.getPlaylistByKey(spec.sourceKey)
                ?: playlistDao.getPlaylistByUrlOrNormalized(spec.url, spec.sourceUrlNormalized)
            videoDao.linkPlaylistUrlToVideos(spec.sourceKey, spec.url)
            val linkedCount = videoDao.countByPlaylist(spec.sourceKey)
            val updated = if (existing != null) {
                val keepMerged = PlaylistStates.isMerged(existing.state)
                val keepDisabled = !existing.enabled && !keepMerged && existing.url == spec.url
                val effectiveState = when {
                    keepMerged -> existing.state
                    keepDisabled -> PlaylistStates.INACTIVE
                    else -> PlaylistStates.ACTIVE
                }
                existing.copy(
                    sourceKey = spec.sourceKey,
                    id = existing.id.ifBlank { spec.id },
                    name = spec.name,
                    category = spec.category,
                    url = spec.url,
                    sourceUrlNormalized = spec.sourceUrlNormalized,
                    defaultRegion = spec.defaultRegion,
                    defaultLanguage = spec.defaultLanguage,
                    addedAtEpochMs = if (existing.addedAtEpochMs > 0L) existing.addedAtEpochMs else now,
                    enabled = effectiveState == PlaylistStates.ACTIVE,
                    state = effectiveState,
                    channelCount = maxOf(existing.channelCount, linkedCount),
                    entryCount = maxOf(existing.entryCount, linkedCount),
                    lastSyncedAtEpochMs = existing.lastSyncedAtEpochMs,
                    lastSyncStatus = if (existing.lastSyncStatus.isNotBlank() && existing.lastSyncStatus != "Prête") {
                        existing.lastSyncStatus
                    } else if (linkedCount > 0) {
                        "Active • $linkedCount flux liés"
                    } else {
                        "Active • En attente de sync"
                    }
                )
            } else {
                spec.copy(
                    channelCount = linkedCount,
                    entryCount = linkedCount,
                    addedAtEpochMs = now,
                    lastSyncedAtEpochMs = 0L,
                    state = PlaylistStates.ACTIVE,
                    lastSyncStatus = if (linkedCount > 0) "Active • $linkedCount flux liés" else "Active • Prête"
                ).toRoomEntity()
            }
            playlistDao.upsertPlaylist(updated)
        }
    }

    suspend fun refreshCatalogFromRemote(
        includeLiveM3u: Boolean = false,
        skipIfInitialChecked: Boolean = false
    ) = withContext(Dispatchers.IO) {
        catalogRefreshMutex.withLock {
            if (skipIfInitialChecked && initialRemoteSyncCompleted) {
                if (includeLiveM3u && !initialLiveM3uSynced && isNetworkConnected()) {
                    initialLiveM3uSynced = true
                    _isRefreshing.value = true
                    try {
                        executeSavedPlaylistsInternal(
                            targetKeys = null,
                            respectInterval = true,
                            bypassCircuitBreaker = false
                        )
                    } finally {
                        _isRefreshing.value = false
                    }
                }
                return@withLock
            }

            _isRefreshing.value = true
            val initialLocal = videoDao.countVideos() > 0
            val configuredUrl = endpointValidationProvider().configuredUrl
            _backendState.value = _backendState.value.copy(
                isChecking = true,
                hasLocalCatalog = initialLocal,
                configuredUrl = configuredUrl
            )
            try {
                if (!isNetworkConnected()) {
                    Log.w(
                        TAG,
                        "Aucune connexion Internet détectée via ConnectivityManager ; aucun appel HTTP envoyé, utilisation directe du catalogue local Room."
                    )
                    ensureLocalCatalogSeeded()
                    val localReady = videoDao.countVideos() > 0
                    initialRemoteSyncCompleted = true
                    _backendState.value = _backendState.value.copy(
                        isChecking = false,
                        isReachable = false,
                        hasLocalCatalog = localReady,
                        isFallbackActive = localReady,
                        configuredUrl = configuredUrl,
                        failureKind = NetworkFailureKind.NETWORK_IO,
                        errorTitle = "Mode hors-ligne actif",
                        errorMessage = "Aucune connexion réseau détectée par Android. Le catalogue local Room reste disponible.",
                        technicalDetail = "ConnectivityManager: no active internet network",
                        lastCheckedAtEpochMs = System.currentTimeMillis()
                    )
                    return@withLock
                }

                var shouldFallbackToEmbeddedCatalog = false
                try {
                    initialRemoteSyncCompleted = true
                    when (val remoteResult = executeRemoteCall { api -> api.getCatalog() }) {
                        is RemoteCallResult.HttpSuccess -> {
                            val resp = remoteResult.response
                            if (resp.isSuccessful) {
                                val rawDtos = resp.body()?.extractVideos().orEmpty()
                                if (rawDtos.isNotEmpty()) {
                                    val baseUrl = endpointValidationProvider().validBaseUrlOrNull
                                        ?: configuredUrl
                                    val existing = videoDao.observeAllVideos().first()
                                    val roomEntitiesToSave = withContext(Dispatchers.Default) {
                                        val remoteItems = rawDtos.mapNotNull { dto ->
                                            val domain = dto.toDomain(baseUrl)
                                            domain.takeIf { it.hlsUrl.isNotBlank() }
                                        }
                                        if (remoteItems.isEmpty()) {
                                            emptyList()
                                        } else {
                                            val existingDomain = existing.map { it.toDomain() }
                                            duplicateResolver.deduplicateVideoItems(remoteItems + existingDomain)
                                                .map { it.toRoomEntity() }
                                        }
                                    }
                                    if (roomEntitiesToSave.isNotEmpty()) {
                                        videoDao.upsertVideosInBatches(roomEntitiesToSave)
                                    }
                                } else {
                                    Log.w(TAG, "Catalogue distant vide sur ${configuredUrl}api/catalog ; maintien du fallback local Room.")
                                    shouldFallbackToEmbeddedCatalog = true
                                }
                            } else {
                                val errorBodySnippet = runCatching {
                                    resp.errorBody()?.string()?.trim()?.take(220)
                                }.getOrNull()?.takeIf { it.isNotBlank() }
                                val statusReason = errorBodySnippet ?: resp.message()
                                val classified = ApiEndpointValidator.classifyHttpStatus(
                                    code = resp.code(),
                                    message = statusReason,
                                    targetUrl = configuredUrl
                                )
                                Log.w(
                                    TAG,
                                    "Erreur HTTP ${resp.code()} lors de la récupération de api/catalog (${classified.technicalDetail}) ; bascule transparente sur le catalogue local Room (517+ titres)."
                                )
                                _backendState.value = _backendState.value.copy(
                                    isChecking = false,
                                    isReachable = false,
                                    hasLocalCatalog = true,
                                    isFallbackActive = true,
                                    configuredUrl = configuredUrl,
                                    failureKind = classified.kind,
                                    errorTitle = classified.title,
                                    errorMessage = classified.message,
                                    technicalDetail = classified.technicalDetail,
                                    lastCheckedAtEpochMs = System.currentTimeMillis()
                                )
                                shouldFallbackToEmbeddedCatalog = true
                            }
                        }
                        is RemoteCallResult.TransportFailure -> {
                            val reasonLabel = when (remoteResult.kind) {
                                NetworkFailureKind.ENDPOINT_NOT_FOUND ->
                                    "Erreur config API HTTP 404 sur ${configuredUrl}api/catalog (route absente côté serveur)"
                                NetworkFailureKind.UNAUTHORIZED ->
                                    "Authentification API requise (HTTP 401/403) sur ${configuredUrl}api/catalog"
                                NetworkFailureKind.TIMEOUT ->
                                    "Timeout réseau hors-ligne sur ${configuredUrl}api/catalog"
                                NetworkFailureKind.DNS_RESOLUTION ->
                                    "Résolution DNS impossible sur ${configuredUrl}api/catalog"
                                else ->
                                    "API distante inaccessible (${remoteResult.kind}) sur api/catalog"
                            }
                            Log.w(TAG, "$reasonLabel ; bascule transparente sur le catalogue local Room.")
                            shouldFallbackToEmbeddedCatalog = true
                        }
                    }
                } catch (e: HttpException) {
                    val classified = ApiEndpointValidator.classifyHttpStatus(e.code(), e.message(), configuredUrl)
                    Log.w(
                        TAG,
                        "HttpException HTTP ${e.code()} interceptée sur api/catalog (${e.message()}) ; bascule sur la base locale Room.",
                        e
                    )
                    _backendState.value = _backendState.value.copy(
                        isChecking = false,
                        isReachable = false,
                        hasLocalCatalog = true,
                        isFallbackActive = true,
                        configuredUrl = configuredUrl,
                        failureKind = classified.kind,
                        errorTitle = classified.title,
                        errorMessage = classified.message,
                        technicalDetail = classified.technicalDetail,
                        lastCheckedAtEpochMs = System.currentTimeMillis()
                    )
                    shouldFallbackToEmbeddedCatalog = true
                } catch (e: IOException) {
                    Log.w(
                        TAG,
                        "Erreur réseau IOException interceptée sur api/catalog (${e.message}) ; bascule sur la base locale Room.",
                        e
                    )
                    shouldFallbackToEmbeddedCatalog = true
                }

                if (shouldFallbackToEmbeddedCatalog) {
                    ensureLocalCatalogSeeded()
                }

                if (includeLiveM3u) {
                    initialLiveM3uSynced = true
                    executeSavedPlaylistsInternal(
                        targetKeys = null,
                        respectInterval = true,
                        bypassCircuitBreaker = false
                    )
                }
            } finally {
                _isRefreshing.value = false
                val finalLocal = videoDao.countVideos() > 0
                _backendState.value = _backendState.value.copy(
                    isChecking = false,
                    hasLocalCatalog = finalLocal,
                    isFallbackActive = !_backendState.value.isReachable && finalLocal
                )
            }
        }
    }

    private suspend inline fun <T> executeRemoteCall(
        crossinline call: suspend (TalatioApiService) -> Response<T>
    ): RemoteCallResult<T> {
        val validation = endpointValidationProvider()
        val now = System.currentTimeMillis()
        val hasLocal = videoDao.countVideos() > 0
        if (validation is ApiEndpointValidation.Invalid) {
            Log.e(TAG, "Invalid API_REST / TALATIO_API_URL: ${validation.reason}")
            _backendState.value = _backendState.value.copy(
                isChecking = false,
                isReachable = false,
                hasLocalCatalog = hasLocal,
                isFallbackActive = hasLocal,
                configuredUrl = validation.rawUrl,
                failureKind = NetworkFailureKind.INVALID_CONFIG,
                errorTitle = "URL API invalide",
                errorMessage = validation.reason,
                technicalDetail = "API_REST='${validation.rawUrl}'",
                lastCheckedAtEpochMs = now
            )
            return RemoteCallResult.TransportFailure(
                kind = NetworkFailureKind.INVALID_CONFIG,
                title = "URL API invalide",
                message = validation.reason
            )
        }

        val api = apiServiceProvider()
        if (api == null) {
            val msg = "Service API non initialisé pour ${validation.configuredUrl}"
            Log.e(TAG, msg)
            _backendState.value = _backendState.value.copy(
                isChecking = false,
                isReachable = false,
                hasLocalCatalog = hasLocal,
                isFallbackActive = hasLocal,
                configuredUrl = validation.configuredUrl,
                failureKind = NetworkFailureKind.INVALID_CONFIG,
                errorTitle = "Configuration API invalide",
                errorMessage = msg,
                technicalDetail = msg,
                lastCheckedAtEpochMs = now
            )
            return RemoteCallResult.TransportFailure(NetworkFailureKind.INVALID_CONFIG, "Configuration API invalide", msg)
        }

        return try {
            val response = call(api)
            if (response.isSuccessful) {
                _backendState.value = _backendState.value.copy(
                    isChecking = false,
                    isReachable = true,
                    hasLocalCatalog = hasLocal,
                    isFallbackActive = false,
                    configuredUrl = validation.configuredUrl,
                    failureKind = NetworkFailureKind.NONE,
                    errorTitle = null,
                    errorMessage = null,
                    technicalDetail = null,
                    lastCheckedAtEpochMs = now
                )
            } else if (response.code() == 404 || response.code() >= 500) {
                val classified = ApiEndpointValidator.classifyHttpStatus(
                    code = response.code(),
                    message = response.message(),
                    targetUrl = validation.configuredUrl
                )
                val logPrefix = if (response.code() == 404) {
                    "API config/route mismatch HTTP 404 on ${validation.configuredUrl}"
                } else {
                    "API HTTP ${response.code()} on ${validation.configuredUrl}"
                }
                Log.w(
                    TAG,
                    "$logPrefix (local Room fallback active): ${classified.technicalDetail}"
                )
                _backendState.value = _backendState.value.copy(
                    isChecking = false,
                    isReachable = false,
                    hasLocalCatalog = hasLocal,
                    isFallbackActive = hasLocal,
                    configuredUrl = validation.configuredUrl,
                    failureKind = classified.kind,
                    errorTitle = classified.title,
                    errorMessage = classified.message,
                    technicalDetail = classified.technicalDetail,
                    lastCheckedAtEpochMs = now
                )
                return RemoteCallResult.TransportFailure(
                    kind = classified.kind,
                    title = classified.title,
                    message = classified.message
                )
            }
            RemoteCallResult.HttpSuccess(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            val classified = ApiEndpointValidator.classifyHttpStatus(
                code = e.code(),
                message = e.message(),
                targetUrl = validation.configuredUrl
            )
            Log.w(
                TAG,
                "HttpException ${e.code()} on ${validation.configuredUrl} (local Room fallback active): ${classified.technicalDetail}"
            )
            _backendState.value = _backendState.value.copy(
                isChecking = false,
                isReachable = false,
                hasLocalCatalog = hasLocal,
                isFallbackActive = hasLocal,
                configuredUrl = validation.configuredUrl,
                failureKind = classified.kind,
                errorTitle = classified.title,
                errorMessage = classified.message,
                technicalDetail = classified.technicalDetail,
                lastCheckedAtEpochMs = now
            )
            RemoteCallResult.TransportFailure(classified.kind, classified.title, classified.message)
        } catch (t: Throwable) {
            val classified = ApiEndpointValidator.classifyThrowable(t, validation.configuredUrl)
            Log.w(
                TAG,
                "API transport failure on ${validation.configuredUrl} (local Room fallback active): ${classified.technicalDetail}"
            )
            _backendState.value = _backendState.value.copy(
                isChecking = false,
                isReachable = false,
                hasLocalCatalog = hasLocal,
                isFallbackActive = hasLocal,
                configuredUrl = validation.configuredUrl,
                failureKind = classified.kind,
                errorTitle = classified.title,
                errorMessage = classified.message,
                technicalDetail = classified.technicalDetail,
                lastCheckedAtEpochMs = now
            )
            RemoteCallResult.TransportFailure(classified.kind, classified.title, classified.message)
        }
    }

    fun cancelPlaylistImport() {
        activePlaylistImportJob?.cancel()
        activePlaylistImportJob = null
        _importProgress.value = PlaylistImportProgress(
            isRunning = false,
            statusMessage = "Synchronisation annulée"
        )
        _isRefreshing.value = false
    }

    suspend fun executeSavedPlaylists(
        targetKeys: Set<String>? = null,
        respectInterval: Boolean = false,
        bypassCircuitBreaker: Boolean = true
    ): List<PlaylistSource> = withContext(Dispatchers.IO) {
        _isRefreshing.value = true
        try {
            executeSavedPlaylistsInternal(
                targetKeys = targetKeys,
                respectInterval = respectInterval,
                bypassCircuitBreaker = bypassCircuitBreaker
            )
            playlistDao.getAllPlaylists().map { it.toDomain() }
        } finally {
            _isRefreshing.value = false
        }
    }

    suspend fun upsertAndExecutePlaylist(
        name: String,
        url: String,
        sourceKey: String? = null,
        category: String = "Personnalisée",
        region: String = "Monde entier",
        language: String = "MULTI"
    ): Result<PlaylistSource> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL M3U/M3U8 HTTP(S) valide requise."))
        }
        val normalizedUrl = UrlNormalizer.normalizePlaylistUrl(cleanUrl)
        val deterministicId = UrlNormalizer.deterministicPlaylistId(normalizedUrl)

        val existingByUrl = playlistDao.getPlaylistByUrlOrNormalized(cleanUrl, normalizedUrl)
        val existingByKey = sourceKey?.let { playlistDao.getPlaylistByKey(it) }
        val resolvedKey = existingByKey?.sourceKey
            ?: existingByUrl?.sourceKey
            ?: sourceKey?.takeIf { it.isNotBlank() }
            ?: deterministicId

        val resolvedId = existingByKey?.id?.ifBlank { deterministicId }
            ?: existingByUrl?.id?.ifBlank { deterministicId }
            ?: deterministicId

        val now = System.currentTimeMillis()
        val entry = PlaylistRoomEntity(
            sourceKey = resolvedKey,
            id = resolvedId,
            name = name.trim().ifBlank { existingByKey?.name ?: existingByUrl?.name ?: "Playlist M3U" },
            category = category.trim().ifBlank { existingByKey?.category ?: "Personnalisée" },
            url = cleanUrl,
            sourceUrlNormalized = normalizedUrl,
            defaultRegion = region,
            defaultLanguage = language,
            enabled = true,
            state = PlaylistStates.ACTIVE,
            addedAtEpochMs = existingByKey?.addedAtEpochMs?.takeIf { it > 0L }
                ?: existingByUrl?.addedAtEpochMs?.takeIf { it > 0L }
                ?: now,
            channelCount = videoDao.countByPlaylist(resolvedKey),
            entryCount = existingByKey?.entryCount ?: 0,
            lastSyncedAtEpochMs = existingByKey?.lastSyncedAtEpochMs ?: 0L,
            lastSyncStatus = "Exécution en cours..."
        )
        playlistDao.upsertPlaylist(entry)
        videoDao.linkPlaylistUrlToVideos(resolvedKey, cleanUrl)
        executeSavedPlaylists(setOf(resolvedKey), respectInterval = false, bypassCircuitBreaker = true)
        val updated = playlistDao.getPlaylistByKey(resolvedKey)?.toDomain() ?: entry.toDomain()
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                gateway.upsertPlaylist(
                    sourceKey = updated.sourceKey,
                    name = updated.name,
                    url = updated.url,
                    category = updated.category,
                    enabled = updated.enabled
                )
            }
        }
        Result.success(updated)
    }

    suspend fun setPlaylistEnabled(sourceKey: String, enabled: Boolean): PlaylistSource? = withContext(Dispatchers.IO) {
        val current = playlistDao.getPlaylistByKey(sourceKey) ?: return@withContext null
        val newState = if (enabled) PlaylistStates.ACTIVE else PlaylistStates.INACTIVE
        val updated = current.copy(
            enabled = enabled,
            state = newState,
            consecutiveFailures = if (enabled) 0 else current.consecutiveFailures,
            circuitBreakerUntilMs = if (enabled) 0L else current.circuitBreakerUntilMs,
            lastSyncStatus = if (enabled) "Active • ${current.channelCount} flux liés" else "Désactivée manuellement"
        )
        playlistDao.upsertPlaylist(updated)
        videoDao.setPlaylistVideosPublished(sourceKey, enabled)
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                gateway.upsertPlaylist(
                    sourceKey = updated.sourceKey,
                    name = updated.name,
                    url = updated.url,
                    category = updated.category,
                    enabled = updated.enabled
                )
            }
        }
        updated.toDomain()
    }

    suspend fun deletePlaylist(sourceKey: String) = withContext(Dispatchers.IO) {
        channelDao?.deleteRefsForPlaylist(sourceKey)
        videoDao.deleteLiveVideosByPlaylist(sourceKey)
        playlistDao.deletePlaylistByKey(sourceKey)
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                gateway.deletePlaylist(sourceKey)
            }
        }
    }

    suspend fun restoreMergedPlaylist(playlistIdOrKey: String): Result<PlaylistSource> = withContext(Dispatchers.IO) {
        val target = playlistDao.getPlaylistById(playlistIdOrKey)
            ?: playlistDao.getPlaylistByKey(playlistIdOrKey)
            ?: return@withContext Result.failure(IllegalArgumentException("Playlist introuvable ($playlistIdOrKey)"))

        val restored = target.copy(
            enabled = true,
            state = PlaylistStates.ACTIVE,
            consecutiveFailures = 0,
            circuitBreakerUntilMs = 0L,
            lastError = null,
            lastSyncStatus = "Restaurée • Synchronisation prête"
        )
        playlistDao.upsertPlaylist(restored)
        channelDao?.restoreRefsForOriginalPlaylist(target.sourceKey)
        videoDao.setPlaylistVideosPublished(target.sourceKey, true)
        duplicateLogDao?.markRestoredForPlaylist(target.id)
        _inMemoryDuplicateLogs.value = _inMemoryDuplicateLogs.value.map { log ->
            if (log.playlistId == target.id) log.copy(restored = true) else log
        }
        Result.success(restored.toDomain())
    }

    private suspend fun executeSavedPlaylistsInternal(
        targetKeys: Set<String>? = null,
        respectInterval: Boolean = false,
        bypassCircuitBreaker: Boolean = true
    ) = coroutineScope {
        activePlaylistImportJob = coroutineContext[Job]
        val settings = healthPreferences?.getCurrent() ?: HealthSettings()
        val now = System.currentTimeMillis()
        val allStored = playlistDao.getAllPlaylists()

        val eligiblePlaylists = allStored.filter { pl ->
            if (!pl.enabled || PlaylistStates.isMerged(pl.state)) return@filter false
            if (targetKeys != null && pl.sourceKey !in targetKeys) return@filter false
            if (!bypassCircuitBreaker && healthMonitor?.isCircuitOpen(pl, now) == true) {
                return@filter false
            }
            if (respectInterval && targetKeys == null) {
                val ageMs = now - pl.lastSyncedAtEpochMs
                val minIntervalMs = settings.refreshIntervalHours * 3600L * 1000L
                if (pl.lastSyncedAtEpochMs > 0L && ageMs < minIntervalMs) return@filter false
            }
            true
        }

        if (eligiblePlaylists.isEmpty()) {
            _importProgress.value = PlaylistImportProgress()
            return@coroutineScope
        }

        val total = eligiblePlaylists.size
        var completed = 0
        val semaphore = Semaphore(TalatioConstants.MAX_CONCURRENT_PLAYLIST_SYNCS)
        val perPlaylistCap = (settings.maxChannelsCap / total.coerceAtLeast(1)).coerceIn(250, 2500)

        _importProgress.value = PlaylistImportProgress(
            isRunning = true,
            currentPlaylistName = eligiblePlaylists.first().name,
            completedCount = 0,
            totalCount = total,
            statusMessage = "Synchronisation de $total playlists..."
        )

        val results = try {
            eligiblePlaylists.map { pl ->
                async {
                    semaphore.withPermit {
                        _importProgress.value = _importProgress.value.copy(
                            isRunning = true,
                            currentPlaylistName = pl.name,
                            completedCount = completed,
                            totalCount = total
                        )
                        val outcome = playlistEngine.fetchAndParsePlaylistWithStatus(
                            playlistUrl = pl.url,
                            sourcePlaylistKey = pl.sourceKey,
                            defaultRegion = pl.defaultRegion,
                            defaultLanguage = pl.defaultLanguage,
                            playlistCategory = pl.category,
                            etag = if (targetKeys == null) pl.etag else null,
                            lastModified = if (targetKeys == null) pl.lastModified else null,
                            maxItems = perPlaylistCap,
                            maxBytes = TalatioConstants.DEFAULT_MAX_PLAYLIST_BYTES,
                            onBytesProgress = { bytes ->
                                _importProgress.value = _importProgress.value.copy(
                                    currentPlaylistName = pl.name,
                                    currentBytesRead = bytes
                                )
                            }
                        )
                        completed++
                        _importProgress.value = _importProgress.value.copy(
                            completedCount = completed,
                            totalCount = total
                        )
                        pl to outcome
                    }
                }
            }.awaitAll()
        } catch (e: CancellationException) {
            _importProgress.value = PlaylistImportProgress(isRunning = false, statusMessage = "Import annulé")
            throw e
        }

        val generatedLogs = mutableListOf<DuplicateLogEntry>()
        val succeededPairs = results.mapNotNull { (pl, outcome) ->
            if (outcome is PlaylistFetchOutcome.Success) pl to outcome else null
        }

        // Niveau 2 (Inter-playlists) : Déduplication O(n) sur les chaînes récupérées
        val fetchedChannelsRaw = succeededPairs.flatMap { it.second.channels }
        val crossDedupResult = withContext(Dispatchers.Default) {
            duplicateResolver.deduplicateChannelsAcrossPlaylists(fetchedChannelsRaw, now)
        }
        generatedLogs.addAll(crossDedupResult.logs)

        // Logs Niveau 3 (Intra-playlist)
        succeededPairs.forEach { (pl, outcome) ->
            if (outcome.intraDuplicatesPurged > 0) {
                generatedLogs.add(
                    DuplicateLogEntry(
                        playlistId = pl.id.ifBlank { pl.sourceKey },
                        duplicateOf = pl.id.ifBlank { pl.sourceKey },
                        level = "CHANNEL_INTRA_PLAYLIST",
                        reason = "${outcome.intraDuplicatesPurged} doublon(s) interne(s) supprimé(s) à l'import",
                        timestampEpochMs = now,
                        restored = false
                    )
                )
            }
        }

        // Persistance transactionnelle par lots des chaînes & relations Many-to-Many
        if (crossDedupResult.channels.isNotEmpty() && channelDao != null) {
            val channelEntities = crossDedupResult.channels
                .take(settings.maxChannelsCap)
                .map { it.toRoomEntity() }
            val crossRefs = crossDedupResult.channels
                .take(settings.maxChannelsCap)
                .flatMapIndexed { idx, ch ->
                    ch.sourcePlaylistIds.map { plKey ->
                        PlaylistChannelCrossRef(
                            playlistKey = plKey,
                            channelId = ch.id,
                            positionIndex = idx,
                            originalPlaylistKey = plKey
                        )
                    }
                }
            channelDao.upsertChannelsInBatches(channelEntities)
            succeededPairs.forEach { (pl, _) ->
                channelDao.deleteRefsForPlaylist(pl.sourceKey)
            }
            channelDao.upsertRefsInBatches(crossRefs)
        }

        // Mise à jour du catalogue VideoItem avec plafond global 10 000 chaînes
        val succeededKeys = succeededPairs.map { it.first.sourceKey }.toSet()
        val fetchedVideos = succeededPairs.flatMap { it.second.items }
        if (fetchedVideos.isNotEmpty()) {
            val currentAll = videoDao.observeAllVideos().first()
            val mergedEntities = withContext(Dispatchers.Default) {
                val preserved = currentAll
                    .map { it.toDomain() }
                    .filter { video ->
                        !video.isLiveStream ||
                            video.sourcePlaylist !in succeededKeys ||
                            !video.hlsUrl.contains("#talatio=")
                    }
                val combined = duplicateResolver.deduplicateVideoItems(fetchedVideos + preserved)
                val vodList = combined.filter { !it.isLiveStream }
                val liveList = combined.filter { it.isLiveStream }.take(settings.maxChannelsCap)
                (vodList + liveList).map { it.toRoomEntity() }
            }
            videoDao.upsertVideosInBatches(mergedEntities)
        }

        val syncTime = System.currentTimeMillis()
        results.forEach { (pl, outcome) ->
            videoDao.linkPlaylistUrlToVideos(pl.sourceKey, pl.url)
            val linkedCount = videoDao.countByPlaylist(pl.sourceKey)
            when (outcome) {
                is PlaylistFetchOutcome.Success -> {
                    val normResolved = UrlNormalizer.normalizePlaylistUrl(
                        outcome.resolvedUrl.ifBlank { pl.url }
                    )
                    playlistDao.upsertPlaylist(
                        pl.copy(
                            sourceUrlNormalized = normResolved,
                            channelCount = linkedCount,
                            entryCount = outcome.items.size,
                            lastSyncedAtEpochMs = syncTime,
                            lastSyncStatus = "HTTP ${outcome.httpCode} • ${outcome.items.size} flux ($linkedCount liés)",
                            state = PlaylistStates.ACTIVE,
                            etag = outcome.etag,
                            lastModified = outcome.lastModified,
                            contentHash = outcome.contentHash,
                            epgUrl = outcome.epgUrl ?: pl.epgUrl,
                            consecutiveFailures = 0,
                            circuitBreakerUntilMs = 0L,
                            lastError = null
                        )
                    )
                }
                is PlaylistFetchOutcome.NotModified -> {
                    playlistDao.updatePlaylistHealthAndSync(
                        sourceKey = pl.sourceKey,
                        channelCount = linkedCount,
                        entryCount = pl.entryCount.coerceAtLeast(linkedCount),
                        syncedAtMs = syncTime,
                        status = "HTTP 304 Non modifiée • Cache à jour ($linkedCount flux)",
                        state = PlaylistStates.ACTIVE,
                        etag = outcome.etag,
                        lastModified = outcome.lastModified,
                        contentHash = pl.contentHash,
                        epgUrl = pl.epgUrl,
                        consecutiveFailures = 0,
                        circuitBreakerUntilMs = 0L,
                        lastError = null
                    )
                }
                is PlaylistFetchOutcome.HttpFailure -> {
                    val failures = pl.consecutiveFailures + 1
                    val breakerUntil = if (failures >= TalatioConstants.CIRCUIT_BREAKER_THRESHOLD) {
                        syncTime + TalatioConstants.CIRCUIT_BREAKER_COOLDOWN_MS
                    } else 0L
                    val stateStr = if (breakerUntil > 0L) PlaylistStates.ERROR else pl.state
                    val statusMsg = if (breakerUntil > 0L) {
                        "Coupe-circuit 6h (HTTP ${outcome.httpCode} ×$failures)"
                    } else {
                        "HTTP ${outcome.httpCode} • Cache local ($linkedCount flux)"
                    }
                    playlistDao.updatePlaylistHealthAndSync(
                        sourceKey = pl.sourceKey,
                        channelCount = linkedCount,
                        entryCount = pl.entryCount,
                        syncedAtMs = syncTime,
                        status = statusMsg,
                        state = stateStr,
                        etag = pl.etag,
                        lastModified = pl.lastModified,
                        contentHash = pl.contentHash,
                        epgUrl = pl.epgUrl,
                        consecutiveFailures = failures,
                        circuitBreakerUntilMs = breakerUntil,
                        lastError = outcome.message
                    )
                }
                is PlaylistFetchOutcome.NetworkFailure -> {
                    val failures = pl.consecutiveFailures + 1
                    val breakerUntil = if (failures >= TalatioConstants.CIRCUIT_BREAKER_THRESHOLD) {
                        syncTime + TalatioConstants.CIRCUIT_BREAKER_COOLDOWN_MS
                    } else 0L
                    playlistDao.updatePlaylistHealthAndSync(
                        sourceKey = pl.sourceKey,
                        channelCount = linkedCount,
                        entryCount = pl.entryCount,
                        syncedAtMs = syncTime,
                        status = "Hors-ligne (${outcome.kind.name}) • Cache ($linkedCount flux)",
                        state = if (breakerUntil > 0L) PlaylistStates.ERROR else pl.state,
                        etag = pl.etag,
                        lastModified = pl.lastModified,
                        contentHash = pl.contentHash,
                        epgUrl = pl.epgUrl,
                        consecutiveFailures = failures,
                        circuitBreakerUntilMs = breakerUntil,
                        lastError = outcome.message
                    )
                }
                is PlaylistFetchOutcome.InvalidContent -> {
                    val failures = pl.consecutiveFailures + 1
                    val breakerUntil = if (failures >= TalatioConstants.CIRCUIT_BREAKER_THRESHOLD) {
                        syncTime + TalatioConstants.CIRCUIT_BREAKER_COOLDOWN_MS
                    } else 0L
                    playlistDao.updatePlaylistHealthAndSync(
                        sourceKey = pl.sourceKey,
                        channelCount = linkedCount,
                        entryCount = pl.entryCount,
                        syncedAtMs = syncTime,
                        status = "M3U invalide • ${outcome.message}",
                        state = if (breakerUntil > 0L) PlaylistStates.ERROR else pl.state,
                        etag = pl.etag,
                        lastModified = pl.lastModified,
                        contentHash = pl.contentHash,
                        epgUrl = pl.epgUrl,
                        consecutiveFailures = failures,
                        circuitBreakerUntilMs = breakerUntil,
                        lastError = outcome.message
                    )
                }
            }
        }

        // Niveau 1 (Playlist) : Détection et bascule réversible mergedInto:<id> si URL normalisée ou contentHash identiques
        val latestDomainPlaylists = playlistDao.getAllPlaylists().map { it.toDomain() }
        val playlistDedup = withContext(Dispatchers.Default) {
            duplicateResolver.resolvePlaylistDuplicates(latestDomainPlaylists, syncTime)
        }
        if (playlistDedup.mergedReassignments.isNotEmpty()) {
            playlistDao.upsertPlaylists(playlistDedup.updatedPlaylists.map { it.toRoomEntity() })
            playlistDedup.mergedReassignments.forEach { (loserKey, winnerKey) ->
                channelDao?.reassignRefsToPlaylist(loserKey, winnerKey)
                videoDao.reassignLiveVideosToPlaylist(loserKey, winnerKey)
                videoDao.setPlaylistVideosPublished(loserKey, false)
            }
            generatedLogs.addAll(playlistDedup.logs)
        }

        if (generatedLogs.isNotEmpty()) {
            duplicateLogDao?.insertLogs(generatedLogs.map { it.toRoomEntity() })
            _inMemoryDuplicateLogs.value = (generatedLogs + _inMemoryDuplicateLogs.value).take(200)
        }

        healthPreferences?.setLastAutoRefreshEpochMs(syncTime)
        _importProgress.value = PlaylistImportProgress(
            isRunning = false,
            completedCount = total,
            totalCount = total,
            statusMessage = "Synchronisation terminée"
        )
    }

    suspend fun probeVisibleChannels(visibleItems: List<VideoItem>) {
        healthMonitor?.probeVisibleChannels(visibleItems)
    }

    suspend fun getAppHealthSnapshot(): AppHealthSnapshot {
        val playlists = playlistDao.getAllPlaylists().map { it.toDomain() }
        val total = videoDao.countVideos()
        return healthMonitor?.captureHealthSnapshot(playlists, total)
            ?: AppHealthSnapshot(playlists = playlists, totalChannelCount = total)
    }

    suspend fun updateRefreshIntervalHours(hours: Int) {
        healthPreferences?.setRefreshIntervalHours(hours)
    }

    suspend fun updateMaxChannelsCap(cap: Int) {
        healthPreferences?.setMaxChannelsCap(cap)
    }

    suspend fun setCastingEnabled(enabled: Boolean) {
        healthPreferences?.setCastingEnabled(enabled)
    }

    suspend fun clearLogoCache() {
        healthMonitor?.clearLogoCache()
    }

    suspend fun getVideoById(videoId: String): VideoItem? = withContext(Dispatchers.IO) {
        videoDao.getVideoById(videoId)?.toDomain()
    }

    suspend fun toggleFavorite(videoId: String) = withContext(Dispatchers.IO) {
        val current = favoriteDao.getAllFavoritesOrdered()
        if (current.any { it.videoId == videoId }) {
            favoriteDao.removeFavorite(videoId)
            resolvedCloudGateway?.let { gateway ->
                if (gateway.currentFirebaseUid() != null) {
                    gateway.removeFavorite(videoId)
                }
            }
        } else {
            val maxTimestamp = current.maxOfOrNull { it.addedAtEpochMs } ?: 0L
            val nextTimestamp = maxOf(System.currentTimeMillis(), maxTimestamp + 1L)
            favoriteDao.addFavorite(FavoriteRoomEntity(videoId = videoId, addedAtEpochMs = nextTimestamp))
            resolvedCloudGateway?.let { gateway ->
                if (gateway.currentFirebaseUid() != null) {
                    val video = videoDao.getVideoById(videoId)
                    gateway.upsertFavorite(
                        videoId = videoId,
                        title = video?.title,
                        isLiveStream = video?.isLiveStream ?: false,
                        addedAtEpochMs = nextTimestamp
                    )
                }
            }
        }
    }

    suspend fun moveFavoriteUp(videoId: String) = withContext(Dispatchers.IO) {
        val ordered = favoriteDao.getAllFavoritesOrdered()
        val index = ordered.indexOfFirst { it.videoId == videoId }
        if (index <= 0) return@withContext
        val above = ordered[index - 1]
        val current = ordered[index]
        val aboveTs = above.addedAtEpochMs
        val currentTs = if (current.addedAtEpochMs >= aboveTs) aboveTs - 1L else current.addedAtEpochMs
        val updatedAbove = above.copy(addedAtEpochMs = currentTs)
        val updatedCurrent = current.copy(addedAtEpochMs = aboveTs)
        favoriteDao.upsertAll(listOf(updatedAbove, updatedCurrent))
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                val aboveVideo = videoDao.getVideoById(updatedAbove.videoId)
                val currentVideo = videoDao.getVideoById(updatedCurrent.videoId)
                gateway.upsertFavorite(
                    videoId = updatedAbove.videoId,
                    title = aboveVideo?.title,
                    isLiveStream = aboveVideo?.isLiveStream ?: false,
                    addedAtEpochMs = updatedAbove.addedAtEpochMs
                )
                gateway.upsertFavorite(
                    videoId = updatedCurrent.videoId,
                    title = currentVideo?.title,
                    isLiveStream = currentVideo?.isLiveStream ?: false,
                    addedAtEpochMs = updatedCurrent.addedAtEpochMs
                )
            }
        }
    }

    suspend fun saveWatchProgress(videoId: String, positionMs: Long, durationMs: Long) = withContext(Dispatchers.IO) {
        vault.savePlaybackProgress(videoId, positionMs)
        val now = System.currentTimeMillis()
        watchProgressDao.upsertProgress(
            WatchProgressRoomEntity(
                videoId = videoId,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtEpochMs = now
            )
        )
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                gateway.upsertWatchProgress(
                    videoId = videoId,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    updatedAtEpochMs = now
                )
            }
        }
    }

    suspend fun mergeCloudFavorites(cloudFavorites: List<CloudFavorite>) = withContext(Dispatchers.IO) {
        if (cloudFavorites.isNotEmpty()) {
            val existing = favoriteDao.getAllFavoritesOrdered().associateBy { it.videoId }
            val toUpsert = cloudFavorites.mapNotNull { remote ->
                val vid = remote.videoId.ifBlank { remote.id }
                if (vid.isBlank()) return@mapNotNull null
                val local = existing[vid]
                if (local == null || remote.addedAtEpochMs > local.addedAtEpochMs) {
                    FavoriteRoomEntity(
                        videoId = vid,
                        addedAtEpochMs = remote.addedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                } else {
                    null
                }
            }
            if (toUpsert.isNotEmpty()) {
                favoriteDao.upsertAll(toUpsert)
            }
        }
        resolvedCloudGateway?.let { gateway ->
            if (gateway.currentFirebaseUid() != null) {
                val remoteIds = cloudFavorites.map { it.videoId.ifBlank { it.id } }.toSet()
                val localOnly = favoriteDao.getAllFavoritesOrdered().filter { it.videoId !in remoteIds }
                localOnly.forEach { localFav ->
                    val video = videoDao.getVideoById(localFav.videoId)
                    gateway.upsertFavorite(
                        videoId = localFav.videoId,
                        title = video?.title,
                        isLiveStream = video?.isLiveStream ?: false,
                        addedAtEpochMs = localFav.addedAtEpochMs
                    )
                }
            }
        }
    }

    suspend fun mergeCloudWatchProgress(cloudProgress: List<CloudWatchProgress>) = withContext(Dispatchers.IO) {
        cloudProgress.forEach { remote ->
            val vid = remote.videoId.ifBlank { remote.id }
            if (vid.isBlank()) return@forEach
            val local = watchProgressDao.getProgress(vid)
            if (local == null || remote.updatedAtEpochMs > local.updatedAtEpochMs) {
                vault.savePlaybackProgress(vid, remote.positionMs)
                watchProgressDao.upsertProgress(
                    WatchProgressRoomEntity(
                        videoId = vid,
                        positionMs = remote.positionMs,
                        durationMs = remote.durationMs,
                        updatedAtEpochMs = remote.updatedAtEpochMs
                    )
                )
            }
        }
    }

    suspend fun mergeCloudPlaylists(cloudPlaylists: List<CloudPlaylist>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cloudPlaylists.forEach { remote ->
            val key = remote.sourceKey.ifBlank { remote.id }
            if (key.isBlank() || remote.url.isBlank()) return@forEach
            val existing = playlistDao.getPlaylistByKey(key)
            if (existing == null) {
                val normalized = UrlNormalizer.normalizePlaylistUrl(remote.url)
                playlistDao.upsertPlaylist(
                    PlaylistRoomEntity(
                        sourceKey = key,
                        id = UrlNormalizer.deterministicPlaylistId(normalized),
                        name = remote.name.ifBlank { "Playlist Cloud" },
                        category = remote.category.ifBlank { "Personnalisée" },
                        url = remote.url,
                        sourceUrlNormalized = normalized,
                        defaultRegion = "Monde entier",
                        defaultLanguage = "MULTI",
                        enabled = remote.enabled,
                        state = if (remote.enabled) PlaylistStates.ACTIVE else PlaylistStates.INACTIVE,
                        addedAtEpochMs = now,
                        lastSyncStatus = "Synchronisée depuis Cloud"
                    )
                )
            }
        }
    }

    suspend fun readWatchProgress(videoId: String): Long = withContext(Dispatchers.IO) {
        val fromRoom = watchProgressDao.getProgress(videoId)?.positionMs ?: 0L
        if (fromRoom > 0L) fromRoom else vault.readPlaybackProgress(videoId)
    }

    suspend fun login(email: String, password: String): LoginOutcome = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val remoteResult = executeRemoteCall { api ->
            api.login(
                LoginRequestDto(
                    email = cleanEmail,
                    password = password,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
                )
            )
        }
        val remoteResp = (remoteResult as? RemoteCallResult.HttpSuccess)?.response

        if (remoteResp != null) {
            if (remoteResp.isSuccessful) {
                val body = remoteResp.body()
                if (body?.requiresTwoFactor == true && !body.tempToken.isNullOrBlank()) {
                    return@withContext LoginOutcome.TwoFactorRequired(body.tempToken, cleanEmail)
                }
                if (body != null && !body.accessToken.isNullOrBlank() && body.user != null) {
                    val session = AuthSession(
                        accessToken = body.accessToken,
                        refreshToken = body.refreshToken.orEmpty(),
                        user = body.user.toDomain(),
                        isStandaloneMode = false
                    )
                    persistActiveSession(session)
                    return@withContext LoginOutcome.Authenticated(session)
                }
            } else if (remoteResp.code() in listOf(400, 401, 403)) {
                return@withContext LoginOutcome.Error("Identifiants incorrects ou accès refusé (${remoteResp.code()}).")
            }
        }

        // Standalone Fallback authentication
        val entry = standaloneRegisteredUsers[cleanEmail]
            ?: return@withContext LoginOutcome.Error("Aucun compte trouvé pour $cleanEmail.")
        if (entry.first != password) {
            return@withContext LoginOutcome.Error("Mot de passe incorrect.")
        }
        val profile = entry.second
        if (profile.twoFactorEnabled) {
            val tempToken = "2fa_tmp_${UUID.randomUUID()}"
            return@withContext LoginOutcome.TwoFactorRequired(tempToken, cleanEmail)
        }
        val session = AuthSession(
            accessToken = "jwt_access_${UUID.randomUUID()}",
            refreshToken = "jwt_refresh_${UUID.randomUUID()}",
            user = profile,
            isStandaloneMode = true
        )
        persistActiveSession(session)
        LoginOutcome.Authenticated(session)
    }

    suspend fun register(email: String, password: String, displayName: String): LoginOutcome = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val strength = PasswordPolicyValidator.evaluate(password)
        if (!strength.isValid) {
            return@withContext LoginOutcome.Error(
                "Mot de passe non conforme : min. 12 caractères, majuscule, minuscule, chiffre et caractère spécial."
            )
        }
        val remoteResp = (executeRemoteCall { api ->
            api.register(RegisterRequestDto(cleanEmail, password, displayName.trim()))
        } as? RemoteCallResult.HttpSuccess)?.response

        if (remoteResp != null && remoteResp.isSuccessful) {
            val body = remoteResp.body()
            if (body != null && !body.accessToken.isNullOrBlank() && body.user != null) {
                val session = AuthSession(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken.orEmpty(),
                    user = body.user.toDomain(),
                    isStandaloneMode = false
                )
                persistActiveSession(session)
                return@withContext LoginOutcome.Authenticated(session)
            }
        }

        if (standaloneRegisteredUsers.containsKey(cleanEmail)) {
            return@withContext LoginOutcome.Error("Un compte existe déjà avec cet e-mail.")
        }
        val newUser = UserProfile(
            id = "usr_${UUID.randomUUID().toString().take(8)}",
            email = cleanEmail,
            displayName = displayName.trim().ifBlank { cleanEmail.substringBefore("@") },
            role = "user",
            subscriptionActive = false,
            subscriptionPlan = "Découverte"
        )
        standaloneRegisteredUsers[cleanEmail] = Triple(password, newUser, false)
        val session = AuthSession(
            accessToken = "jwt_access_${UUID.randomUUID()}",
            refreshToken = "jwt_refresh_${UUID.randomUUID()}",
            user = newUser,
            isStandaloneMode = true
        )
        persistActiveSession(session)
        LoginOutcome.Authenticated(session)
    }

    suspend fun verifyTwoFactor(tempToken: String, email: String, code: String): LoginOutcome = withContext(Dispatchers.IO) {
        val remoteResp = (executeRemoteCall { api ->
            api.verifyTwoFactor(VerifyTwoFactorRequestDto(tempToken, code.trim()))
        } as? RemoteCallResult.HttpSuccess)?.response

        if (remoteResp != null && remoteResp.isSuccessful) {
            val body = remoteResp.body()
            if (body != null && !body.accessToken.isNullOrBlank() && body.user != null) {
                val session = AuthSession(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken.orEmpty(),
                    user = body.user.toDomain(),
                    isStandaloneMode = false
                )
                persistActiveSession(session)
                return@withContext LoginOutcome.Authenticated(session)
            }
        }

        val secret = pendingStandaloneTwoFactorSecret ?: "JBSWY3DPEHPK3PXP"
        val cleanCode = code.trim().uppercase()
        val isBackupMatch = pendingStandaloneBackupCodes.contains(cleanCode)
        val isTotpMatch = HmacValidator.verifyTotpCode(secret, cleanCode)
        if (!isBackupMatch && !isTotpMatch) {
            return@withContext LoginOutcome.Error("Code TOTP à 6 chiffres ou code de secours invalide.")
        }
        if (isBackupMatch) {
            pendingStandaloneBackupCodes = pendingStandaloneBackupCodes.filterNot { it == cleanCode }
        }
        val existing = standaloneRegisteredUsers[email.lowercase()]?.second ?: UserProfile(
            id = "usr_2fa",
            email = email,
            displayName = email.substringBefore("@"),
            role = "subscriber",
            subscriptionActive = true,
            subscriptionPlan = "Première Annuel",
            twoFactorEnabled = true
        )
        val session = AuthSession(
            accessToken = "jwt_access_${UUID.randomUUID()}",
            refreshToken = "jwt_refresh_${UUID.randomUUID()}",
            user = existing.copy(twoFactorEnabled = true),
            isStandaloneMode = true
        )
        persistActiveSession(session)
        LoginOutcome.Authenticated(session)
    }

    suspend fun activateAllStreamsInOneClick(): Result<AuthSession> = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current == null) {
            val loginOutcome = login(
                TalatioConstants.DEMO_SUBSCRIBER_EMAIL,
                TalatioConstants.DEMO_SUBSCRIBER_PASS
            )
            when (loginOutcome) {
                is LoginOutcome.Authenticated -> {
                    val upgraded = activatePlan("yearly", loginOutcome.session)
                    return@withContext Result.success(upgraded)
                }
                is LoginOutcome.TwoFactorRequired -> {
                    return@withContext Result.failure(IllegalStateException("Vérification 2FA requise"))
                }
                is LoginOutcome.Error -> {
                    return@withContext Result.failure(IllegalStateException(loginOutcome.message))
                }
            }
        } else {
            val upgraded = activatePlan("yearly", current)
            Result.success(upgraded)
        }
    }

    suspend fun activatePlan(planId: String, baseSession: AuthSession? = _session.value): AuthSession = withContext(Dispatchers.IO) {
        val activeSession = baseSession ?: run {
            val demo = standaloneRegisteredUsers[TalatioConstants.DEMO_SUBSCRIBER_EMAIL]!!.second
            AuthSession("jwt_demo", "refresh_demo", demo, isStandaloneMode = true)
        }

        val remoteCheckout = if (!activeSession.isStandaloneMode) {
            (executeRemoteCall { api -> api.checkout(CheckoutRequestDto(planId)) } as? RemoteCallResult.HttpSuccess)?.response
        } else null

        val remoteUser = remoteCheckout?.body()?.user?.toDomain()
        val planLabel = when (planId) {
            "monthly" -> "Mensuel 9,99 €"
            "lifetime" -> "Mécène Lifetime"
            else -> "Première Annuel"
        }
        val amountLabel = when (planId) {
            "monthly" -> "9,99 €"
            "lifetime" -> "289,00 €"
            else -> "107,99 €"
        }
        val updatedUser = remoteUser ?: activeSession.user.copy(
            subscriptionActive = true,
            subscriptionPlan = planLabel,
            subscriptionExpiresAt = if (planId == "lifetime") "Illimité" else "2027-12-02"
        )
        val updatedSession = activeSession.copy(user = updatedUser)
        standaloneRegisteredUsers[updatedUser.email.lowercase()]?.let { triple ->
            standaloneRegisteredUsers[updatedUser.email.lowercase()] = triple.copy(second = updatedUser)
        }
        persistActiveSession(updatedSession)

        val today = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date())
        _standaloneInvoices.value = listOf(
            InvoiceRecord(
                id = "INV-${UUID.randomUUID().toString().take(6).uppercase()}",
                date = today,
                planName = planLabel,
                amountLabel = amountLabel,
                status = "Payée"
            )
        ) + _standaloneInvoices.value
        updatedSession
    }

    suspend fun checkoutStripeOrDemo(planId: String): Pair<String?, AuthSession> = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val resp = (executeRemoteCall { api -> api.checkout(CheckoutRequestDto(planId)) } as? RemoteCallResult.HttpSuccess)?.response
            val body = resp?.body()
            if (resp != null && resp.isSuccessful && body != null && !body.checkoutUrl.isNullOrBlank()) {
                return@withContext body.checkoutUrl to current
            }
        }
        val upgraded = activatePlan(planId, current)
        null to upgraded
    }

    suspend fun requestStreamAccess(video: VideoItem, renew: Boolean = false): StreamAccessOutcome = withContext(Dispatchers.IO) {
        val activeSession = _session.value
        if (!video.isLiveStream) {
            if (activeSession == null) {
                return@withContext StreamAccessOutcome.AuthRequired(
                    "Connectez-vous ou activez l'accès en 1 clic sur l'accueil pour lire ce film VOD."
                )
            }
            if (!activeSession.user.subscriptionActive && !activeSession.user.isAdmin) {
                appendLog(activeSession.user.email, video.title, "403 SUBSCRIPTION_REQUIRED")
                return@withContext StreamAccessOutcome.SubscriptionRequired(
                    "Un abonnement TALATIO actif est requis pour déverrouiller ce film VOD."
                )
            }
        }

        val hasActiveFirebaseUser = resolvedCloudGateway?.currentFirebaseUid() != null
        val shouldUseRemoteStreamEndpoint = (activeSession != null && !activeSession.isStandaloneMode) ||
            (_backendState.value.isReachable && (activeSession != null || hasActiveFirebaseUser))
        if (shouldUseRemoteStreamEndpoint) {
            try {
                val remoteStreamResult = executeRemoteCall { api -> api.requestStream(video.id, renew = renew) }
                val resp = (remoteStreamResult as? RemoteCallResult.HttpSuccess)?.response
                if (resp != null) {
                    if (resp.isSuccessful) {
                        val body = resp.body()
                        if (body != null) {
                            val callerEmail = activeSession?.user?.email ?: "firebase-auth@talatio.film"
                            appendLog(callerEmail, video.title, if (renew) "200 OK (Renewed)" else "200 OK")
                            return@withContext StreamAccessOutcome.Allowed(
                                StreamPlaybackInfo(
                                    videoId = body.videoId,
                                    streamUrl = body.streamUrl,
                                    expires = body.expires,
                                    token = body.token,
                                    isLiveStream = body.isLiveStream,
                                    drm = DrmInfo(body.drm.policy, body.drm.licenseUrl),
                                    subtitles = body.subtitles.map { SubtitleTrackInfo(it.language, it.label, it.url) },
                                    httpUserAgent = video.httpUserAgent,
                                    httpReferrer = video.httpReferrer
                                )
                            )
                        }
                    } else if (resp.code() == 403 && !video.isLiveStream) {
                        return@withContext StreamAccessOutcome.SubscriptionRequired("Abonnement requis pour ce flux.")
                    } else {
                        Log.w(TAG, "Stream API HTTP ${resp.code()} pour ${video.id} ; repli local Room/HMAC activé.")
                    }
                }
            } catch (e: HttpException) {
                Log.w(TAG, "HttpException ${e.code()} sur api/stream/${video.id} ; repli local activé.", e)
            } catch (e: IOException) {
                Log.w(TAG, "IOException sur api/stream/${video.id} ; repli local activé.", e)
            }
        }

        val (signedUrl, token, expires) = HmacValidator.buildSignedStreamUrl(
            baseUrl = video.hlsUrl,
            videoId = video.id,
            ttlSeconds = 600L,
            secret = localHmacSecret
        )
        // Preserve clean external CDN URLs so third-party IPTV/HLS servers never reject unexpected query strings
        val isTalatioOrigin = video.hlsUrl.contains("talatio.film", ignoreCase = true) ||
            video.hlsUrl.contains("10.0.2.2") ||
            video.hlsUrl.contains("localhost")
        val playbackUrl = if (isTalatioOrigin) signedUrl else video.hlsUrl
        val callerEmail = activeSession?.user?.email ?: "tv-direct@talatio.film"

        appendLog(
            callerEmail,
            video.title,
            if (renew) "200 OK (HMAC Renewed)" else if (video.isLiveStream) "200 OK (Live TV Permanent)" else "200 OK (HMAC Signed)"
        )
        StreamAccessOutcome.Allowed(
            StreamPlaybackInfo(
                videoId = video.id,
                streamUrl = playbackUrl,
                expires = expires,
                token = token,
                isLiveStream = video.isLiveStream,
                drm = DrmInfo(
                    policy = video.drmPolicy,
                    licenseUrl = if (video.drmPolicy == TalatioConstants.DRM_WIDEVINE_FAIRPLAY) {
                        endpointValidationProvider().validBaseUrlOrNull?.let { "${it}api/drm/license" }
                    } else null
                ),
                subtitles = if (video.isLiveStream) emptyList() else listOf(
                    SubtitleTrackInfo("fr", "Français", "https://bitdash-a.akamaihd.net/content/sintel/subtitles/subtitles_fr.vtt"),
                    SubtitleTrackInfo("en", "Anglais", "https://bitdash-a.akamaihd.net/content/sintel/subtitles/subtitles_en.vtt")
                ),
                httpUserAgent = video.httpUserAgent,
                httpReferrer = video.httpReferrer
            )
        )
    }

    suspend fun updateDisplayName(newName: String): Result<UserProfile> = withContext(Dispatchers.IO) {
        val current = _session.value ?: return@withContext Result.failure(IllegalStateException("Non connecté"))
        val clean = newName.trim()
        if (clean.length < 2) return@withContext Result.failure(IllegalArgumentException("Nom trop court"))
        if (!current.isStandaloneMode) {
            executeRemoteCall { api -> api.updateProfile(UpdateProfileRequestDto(clean)) }
        }
        val updatedUser = current.user.copy(displayName = clean)
        val updatedSession = current.copy(user = updatedUser)
        persistActiveSession(updatedSession)
        Result.success(updatedUser)
    }

    suspend fun setupTwoFactor(): TwoFactorSetupInfo = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val remote = (executeRemoteCall { api -> api.setupTwoFactor() } as? RemoteCallResult.HttpSuccess)
                ?.response?.body()
            if (remote != null) {
                return@withContext TwoFactorSetupInfo(remote.secret, remote.otpAuthUri, remote.backupCodes)
            }
        }
        val secret = HmacValidator.generateTotpSecret()
        val codes = HmacValidator.generateBackupCodes(8)
        pendingStandaloneTwoFactorSecret = secret
        pendingStandaloneBackupCodes = codes
        val email = current?.user?.email ?: "utilisateur@talatio.film"
        val uri = "otpauth://totp/TALATIO%20FILM:$email?secret=$secret&issuer=TALATIO%20FILM"
        TwoFactorSetupInfo(secret = secret, otpAuthUri = uri, backupCodes = codes)
    }

    suspend fun enableTwoFactor(code: String): Result<UserProfile> = withContext(Dispatchers.IO) {
        val current = _session.value ?: return@withContext Result.failure(IllegalStateException("Non connecté"))
        if (!current.isStandaloneMode) {
            val resp = (executeRemoteCall { api -> api.enableTwoFactor(TwoFactorCodeRequestDto(code)) } as? RemoteCallResult.HttpSuccess)?.response
            if (resp != null && !resp.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("Code TOTP invalide"))
            }
        } else {
            val secret = pendingStandaloneTwoFactorSecret ?: return@withContext Result.failure(IllegalStateException("Setup requis"))
            if (!HmacValidator.verifyTotpCode(secret, code)) {
                return@withContext Result.failure(IllegalStateException("Code TOTP à 6 chiffres incorrect (astuce démo: ${HmacValidator.currentTotpCode(secret)})"))
            }
        }
        val updatedUser = current.user.copy(twoFactorEnabled = true)
        standaloneRegisteredUsers[updatedUser.email.lowercase()]?.let {
            standaloneRegisteredUsers[updatedUser.email.lowercase()] = it.copy(second = updatedUser)
        }
        persistActiveSession(current.copy(user = updatedUser))
        Result.success(updatedUser)
    }

    suspend fun disableTwoFactor(code: String): Result<UserProfile> = withContext(Dispatchers.IO) {
        val current = _session.value ?: return@withContext Result.failure(IllegalStateException("Non connecté"))
        if (!current.isStandaloneMode) {
            executeRemoteCall { api -> api.disableTwoFactor(TwoFactorCodeRequestDto(code)) }
        }
        val updatedUser = current.user.copy(twoFactorEnabled = false)
        standaloneRegisteredUsers[updatedUser.email.lowercase()]?.let {
            standaloneRegisteredUsers[updatedUser.email.lowercase()] = it.copy(second = updatedUser)
        }
        persistActiveSession(current.copy(user = updatedUser))
        Result.success(updatedUser)
    }

    suspend fun getActiveSessions(): List<ActiveDeviceSession> = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val resp = (executeRemoteCall { api -> api.getSessions() } as? RemoteCallResult.HttpSuccess)?.response
            val body = resp?.body()
            if (resp != null && resp.isSuccessful && body != null) {
                val mapped = body.map {
                    ActiveDeviceSession(
                        id = it.id,
                        deviceName = it.deviceName,
                        platform = it.platform,
                        ipAddress = it.ipAddress,
                        lastActiveAt = it.lastActiveAt,
                        isCurrent = it.isCurrent,
                        isCastTarget = it.isCastTarget,
                        mediaProtocol = it.mediaProtocol
                    )
                }.take(TalatioConstants.MAX_SIMULTANEOUS_SESSIONS)
                _standaloneSessions.value = mapped
                return@withContext mapped
            }
        }
        ensureDeviceSessionsInitialized()
        _standaloneSessions.value
    }

    suspend fun registerCastScreenSession(
        deviceName: String,
        platform: String = "Chromecast / Google TV",
        mediaProtocol: String = "Chromecast"
    ): Result<ActiveDeviceSession> = withContext(Dispatchers.IO) {
        val cleanName = deviceName.trim().ifBlank { "Chromecast / TV" }
        ensureDeviceSessionsInitialized()

        val normalizedSlug = cleanName.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "cast_tv" }
        val sessionId = "cast_$normalizedSlug"
        val currentList = _standaloneSessions.value.toMutableList()

        val existingIndex = currentList.indexOfFirst {
            it.id == sessionId || it.deviceName.equals(cleanName, ignoreCase = true)
        }
        if (existingIndex >= 0) {
            val updated = currentList[existingIndex].copy(
                platform = platform,
                lastActiveAt = "Cast actif",
                isCastTarget = true,
                mediaProtocol = mediaProtocol
            )
            currentList[existingIndex] = updated
            _standaloneSessions.value = currentList
            syncCastSessionWithBackend(cleanName, platform, mediaProtocol)
            return@withContext Result.success(updated)
        }

        if (currentList.size >= TalatioConstants.MAX_SIMULTANEOUS_SESSIONS) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Limite de ${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS}/${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} écrans actifs atteinte. Révoquez un appareil dans Mon Espace pour diffuser sur « $cleanName »."
                )
            )
        }

        val remoteSession = syncCastSessionWithBackend(cleanName, platform, mediaProtocol)
        val newSession = remoteSession ?: ActiveDeviceSession(
            id = sessionId,
            deviceName = cleanName,
            platform = platform,
            ipAddress = "Réseau local Wi-Fi",
            lastActiveAt = "Cast actif",
            isCurrent = false,
            isCastTarget = true,
            mediaProtocol = mediaProtocol
        )
        currentList.add(newSession)
        _standaloneSessions.value = currentList.take(TalatioConstants.MAX_SIMULTANEOUS_SESSIONS)
        Result.success(newSession)
    }

    suspend fun markCastScreenInactive(deviceName: String) = withContext(Dispatchers.IO) {
        val cleanName = deviceName.trim()
        if (cleanName.isBlank()) return@withContext
        _standaloneSessions.value = _standaloneSessions.value.map { session ->
            if (session.isCastTarget && session.deviceName.equals(cleanName, ignoreCase = true)) {
                session.copy(lastActiveAt = "Connecté (Cast en veille)")
            } else {
                session
            }
        }
    }

    private suspend fun syncCastSessionWithBackend(
        deviceName: String,
        platform: String,
        mediaProtocol: String
    ): ActiveDeviceSession? {
        val current = _session.value ?: return null
        if (current.isStandaloneMode) return null
        val resp = (executeRemoteCall { api ->
            api.registerCastSession(
                RegisterCastSessionRequestDto(
                    deviceName = deviceName,
                    platform = platform,
                    mediaProtocol = mediaProtocol
                )
            )
        } as? RemoteCallResult.HttpSuccess)?.response
        val dto = resp?.body()
        return if (resp != null && resp.isSuccessful && dto != null) {
            ActiveDeviceSession(
                id = dto.id,
                deviceName = dto.deviceName,
                platform = dto.platform,
                ipAddress = dto.ipAddress,
                lastActiveAt = dto.lastActiveAt,
                isCurrent = dto.isCurrent,
                isCastTarget = true,
                mediaProtocol = dto.mediaProtocol
            )
        } else {
            null
        }
    }

    suspend fun revokeDeviceSession(sessionId: String) = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            executeRemoteCall { api -> api.revokeSession(sessionId) }
        }
        _standaloneSessions.value = _standaloneSessions.value.filterNot { it.id == sessionId && !it.isCurrent }
    }

    suspend fun getInvoices(): List<InvoiceRecord> = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val resp = (executeRemoteCall { api -> api.getInvoices() } as? RemoteCallResult.HttpSuccess)?.response
            val body = resp?.body()
            if (resp != null && resp.isSuccessful && body != null) {
                return@withContext body.map { InvoiceRecord(it.id, it.date, it.planName, it.amountLabel, it.status) }
            }
        }
        if (_standaloneInvoices.value.isEmpty() && current?.user?.subscriptionActive == true) {
            _standaloneInvoices.value = listOf(
                InvoiceRecord(
                    id = "INV-2026-001",
                    date = "02/12/2026",
                    planName = current.user.subscriptionPlan,
                    amountLabel = "107,99 €",
                    status = "Payée"
                )
            )
        }
        _standaloneInvoices.value
    }

    suspend fun getAdminOverview(): AdminOverview = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val resp = (executeRemoteCall { api -> api.getAdminOverview() } as? RemoteCallResult.HttpSuccess)?.response
            val body = resp?.body()
            if (resp != null && resp.isSuccessful && body != null) {
                return@withContext AdminOverview(
                    totalVideos = body.totalVideos,
                    liveChannels = body.liveChannels,
                    vodFilms = body.vodFilms,
                    activeSubscribers = body.activeSubscribers,
                    streamsLast24h = body.streamsLast24h,
                    blockedRequests = body.blockedRequests,
                    recentLogs = body.recentLogs.map {
                        StreamAccessLog(it.id, it.userEmail, it.videoTitle, it.platform, it.ipAddress, it.status, it.timestamp)
                    }
                )
            }
        }
        val all = videoDao.observeAllVideos().first()
        val liveCount = all.count { it.isLiveStream }
        val vodCount = all.size - liveCount
        AdminOverview(
            totalVideos = all.size,
            liveChannels = liveCount,
            vodFilms = vodCount,
            activeSubscribers = 1482,
            streamsLast24h = 8940,
            blockedRequests = _standaloneLogs.value.count { it.status.startsWith("403") },
            recentLogs = _standaloneLogs.value
        )
    }

    suspend fun addAdminVideo(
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
        drmPolicy: String
    ): Result<VideoItem> = withContext(Dispatchers.IO) {
        if (title.isBlank() || (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://"))) {
            return@withContext Result.failure(IllegalArgumentException("Titre et URL HTTP(S) M3U8/MP4 valides requis."))
        }
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            val resp = (executeRemoteCall { api ->
                api.createVideo(
                    CreateVideoRequestDto(
                        title = title.trim(),
                        description = description.trim(),
                        category = category,
                        thumbnailUrl = thumbnailUrl.trim(),
                        hlsUrl = streamUrl.trim(),
                        durationSec = durationSec,
                        releaseYear = releaseYear,
                        maturityRating = "TP",
                        director = director.trim().ifBlank { "Studio TALATIO" },
                        originRegion = region,
                        audioLanguage = "FR",
                        isLiveStream = isLiveStream,
                        drmPolicy = drmPolicy
                    )
                )
            } as? RemoteCallResult.HttpSuccess)?.response
            if (resp != null && resp.isSuccessful && resp.body() != null) {
                val baseUrl = endpointValidationProvider().validBaseUrlOrNull
                    ?: endpointValidationProvider().configuredUrl
                val created = resp.body()!!.toDomain(baseUrl)
                videoDao.upsertVideo(created.toRoomEntity())
                return@withContext Result.success(created)
            }
        }

        val id = "custom_${UUID.randomUUID().toString().take(8)}"
        val item = VideoItem(
            id = id,
            title = title.trim(),
            description = description.trim().ifBlank { "Programme ajouté depuis le Studio Admin TALATIO FILM." },
            category = category,
            thumbnailUrl = thumbnailUrl.trim().ifBlank { "https://picsum.photos/seed/$id/640/360" },
            hlsUrl = streamUrl.trim(),
            playbackId = id,
            durationSec = if (isLiveStream) 0 else durationSec,
            releaseYear = releaseYear,
            maturityRating = "TP",
            director = director.trim().ifBlank { "Studio TALATIO" },
            featured = true,
            trendingScore = 99,
            published = true,
            drmPolicy = drmPolicy,
            originRegion = region,
            audioLanguage = "FR",
            isLiveStream = isLiveStream,
            sourcePlaylist = if (isLiveStream) "streams_fr" else "vod"
        )
        videoDao.upsertVideo(item.toRoomEntity())
        Result.success(item)
    }

    suspend fun toggleVideoPublished(videoId: String, published: Boolean) = withContext(Dispatchers.IO) {
        val current = _session.value
        if (current != null && !current.isStandaloneMode) {
            executeRemoteCall { api -> api.setVideoPublished(videoId, PublishToggleRequestDto(published)) }
        }
        videoDao.setPublished(videoId, published)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        vault.clearSession()
        _session.value = null
        _standaloneSessions.value = emptyList()
    }

    fun getSubscriptionPlans(): List<SubscriptionPlan> = listOf(
        SubscriptionPlan(
            id = "monthly",
            name = "Mensuel",
            priceLabel = "9,99 €",
            periodLabel = "/ mois",
            badge = "SANS ENGAGEMENT",
            description = "Accès complet aux 517 films VOD et bouquets IPTV 24/7.",
            features = listOf(
                "${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} écrans simultanés (Mobile, Tablette, Android TV, Chromecast)",
                "Qualité adaptative jusqu'à 1080p HLS & HTTP 206",
                "Mode Picture-in-Picture & reprise multi-sessions"
            )
        ),
        SubscriptionPlan(
            id = "yearly",
            name = "Première Annuel",
            priceLabel = "107,99 €",
            periodLabel = "/ an",
            badge = "RECOMMANDÉ • -10%",
            description = "L'expérience cinéma intégrale avec protection DRM Widevine & flux prioritaires.",
            features = listOf(
                "Tout le catalogue VOD + 4 bouquets IPTV (Pluto, TNT FR, Movies, Free-TV)",
                "Renouvellement HMAC-SHA256 automatique sans coupure",
                "${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} écrans simultanés + Chromecast/DLNA + sous-titres WebVTT FR/EN"
            ),
            highlighted = true
        ),
        SubscriptionPlan(
            id = "lifetime",
            name = "Mécène Lifetime",
            priceLabel = "289,00 €",
            periodLabel = "paiement unique",
            badge = "ACCÈS À VIE",
            description = "Soutenez la cinémathèque indépendante TALATIO FILM à perpétuité.",
            features = listOf(
                "Accès illimité à vie sans renouvellement",
                "${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} écrans simultanés (Chromecast, Google TV, DLNA)",
                "Support prioritaire & Studio d'archive"
            )
        )
    )

    private suspend fun persistActiveSession(session: AuthSession) {
        vault.saveSession(session)
        _session.value = session
        ensureDeviceSessionsInitialized()
    }

    private suspend fun ensureDeviceSessionsInitialized() {
        if (_standaloneSessions.value.isNotEmpty()) return
        val deviceId = vault.getOrCreateDeviceId()
        _standaloneSessions.value = listOf(
            ActiveDeviceSession(
                id = deviceId,
                deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
                platform = "Android Mobile",
                ipAddress = "10.0.2.15",
                lastActiveAt = "Session active",
                isCurrent = true,
                isCastTarget = false,
                mediaProtocol = "Local"
            ),
            ActiveDeviceSession(
                id = "tv-salon-02",
                deviceName = "Android TV Salon (4K)",
                platform = "Android TV",
                ipAddress = "192.168.1.48",
                lastActiveAt = "Il y a 2 heures",
                isCurrent = false,
                isCastTarget = true,
                mediaProtocol = "Google TV"
            )
        )
    }

    private fun appendLog(email: String, title: String, status: String) {
        val log = StreamAccessLog(
            id = "log_${UUID.randomUUID().toString().take(6)}",
            userEmail = email,
            videoTitle = title,
            platform = "mobile",
            ipAddress = "10.0.2.15",
            status = status,
            timestamp = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date())
        )
        _standaloneLogs.value = (listOf(log) + _standaloneLogs.value).take(20)
    }

    private fun UserDto.toDomain(): UserProfile = UserProfile(
        id = id,
        email = email,
        displayName = displayName,
        role = role,
        subscriptionActive = subscriptionActive,
        subscriptionPlan = subscriptionPlan,
        subscriptionExpiresAt = subscriptionExpiresAt,
        twoFactorEnabled = twoFactorEnabled
    )

    private fun VideoDto.toDomain(apiBaseUrl: String?): VideoItem {
        val resolvedThumbnail = ApiEndpointValidator.resolveMediaUrl(thumbnailUrl, apiBaseUrl)
        val resolvedHls = ApiEndpointValidator.resolveMediaUrl(hlsUrl, apiBaseUrl)
        val resolvedPlaylistUrl = playlistUrl?.let { ApiEndpointValidator.resolveMediaUrl(it, apiBaseUrl) }
        val live = isLiveStream ?: false
        return VideoItem(
            id = id,
            title = title.ifBlank { "Programme TALATIO" },
            description = description.orEmpty(),
            category = category?.takeIf { it.isNotBlank() }
                ?: if (live) "Chaînes TV & Direct" else "Drame & Cinéma d'Auteur",
            thumbnailUrl = resolvedThumbnail,
            hlsUrl = resolvedHls,
            playbackId = playbackId?.takeIf { it.isNotBlank() } ?: id,
            durationSec = durationSec ?: 0,
            releaseYear = releaseYear ?: 2024,
            maturityRating = maturityRating?.takeIf { it.isNotBlank() } ?: "TP",
            director = director?.takeIf { it.isNotBlank() } ?: "Talatio",
            featured = featured ?: false,
            trendingScore = trendingScore ?: 50,
            published = published ?: true,
            drmPolicy = drmPolicy?.takeIf { it.isNotBlank() } ?: TalatioConstants.DRM_SIGNED_HLS,
            originRegion = originRegion?.takeIf { it.isNotBlank() } ?: "France",
            audioLanguage = audioLanguage?.takeIf { it.isNotBlank() } ?: "FR",
            isLiveStream = live,
            sourcePlaylist = sourcePlaylist?.takeIf { it.isNotBlank() }
                ?: if (live) "streams_fr" else "vod",
            httpUserAgent = httpUserAgent,
            httpReferrer = httpReferrer,
            playlistUrl = resolvedPlaylistUrl
        )
    }
}
