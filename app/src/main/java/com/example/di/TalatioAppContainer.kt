package com.example.di

import android.content.Context
import android.util.Log
import androidx.room.Room
import com.example.R
import com.example.cast.CastDiscoveryService
import com.example.cast.CastSessionController
import com.example.data.firebase.FirestoreSyncRepository
import com.example.data.local.TalatioDatabase
import com.example.data.local.TalatioHealthPreferences
import com.example.data.playlist.DuplicateResolver
import com.example.data.playlist.M3uPlaylistSyncEngine
import com.example.data.playlist.PlaylistHealthMonitor
import com.example.data.remote.ApiEndpointValidation
import com.example.data.remote.ApiEndpointValidator
import com.example.data.remote.AuthHeaderInterceptor
import com.example.data.remote.TalatioApiService
import com.example.data.remote.TokenRefreshAuthenticator
import com.example.data.repository.TalatioRepository
import com.example.data.security.SecureVault
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

class TalatioAppContainer(context: Context) {

    companion object {
        val BASE_URL: String = NetworkModule.provideBaseUrl()
    }

    private val appContext = context.applicationContext

    val json: Json
        get() = NetworkModule.json

    val endpointValidation: ApiEndpointValidation by lazy {
        ApiEndpointValidator.validate(BASE_URL).also { validation ->
            if (validation is ApiEndpointValidation.Invalid) {
                Log.e("TalatioAppContainer", "Invalid API_REST / TALATIO_API_URL: ${validation.reason}")
            }
        }
    }

    val secureVault: SecureVault by lazy {
        SecureVault(appContext, json)
    }

    val healthPreferences: TalatioHealthPreferences by lazy {
        TalatioHealthPreferences(appContext)
    }

    private val moshi: Moshi
        get() = NetworkModule.moshi

    private val refreshOkHttpClient: OkHttpClient by lazy {
        NetworkModule.provideRefreshOkHttpClient()
    }

    private val refreshApiService: TalatioApiService? by lazy {
        val valid = endpointValidation as? ApiEndpointValidation.Valid ?: return@lazy null
        NetworkModule.provideApiService(
            NetworkModule.provideRetrofit(valid.baseUrl, refreshOkHttpClient, moshi)
        )
    }

    val publicOkHttpClient: OkHttpClient by lazy {
        NetworkModule.providePublicOkHttpClient()
    }

    val okHttpClient: OkHttpClient by lazy {
        NetworkModule.provideAuthenticatedOkHttpClient(
            vault = secureVault,
            allowedApiHostProvider = { endpointValidation.validHostOrNull },
            refreshApiProvider = { refreshApiService ?: error("API URL non configurée") }
        )
    }

    val apiServiceOrNull: TalatioApiService? by lazy {
        val valid = endpointValidation as? ApiEndpointValidation.Valid ?: return@lazy null
        NetworkModule.provideApiService(
            NetworkModule.provideRetrofit(valid.baseUrl, okHttpClient, moshi)
        )
    }

    val database: TalatioDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            TalatioDatabase::class.java,
            "talatio_cinema.db"
        )
            .addMigrations(TalatioDatabase.MIGRATION_3_4)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    val playlistEngine: M3uPlaylistSyncEngine by lazy {
        M3uPlaylistSyncEngine(publicOkHttpClient)
    }

    val duplicateResolver: DuplicateResolver by lazy {
        DuplicateResolver()
    }

    val healthMonitor: PlaylistHealthMonitor by lazy {
        PlaylistHealthMonitor(
            context = appContext,
            okHttpClient = publicOkHttpClient,
            channelDao = database.channelDao(),
            healthPreferences = healthPreferences
        )
    }

    val castDiscoveryService: CastDiscoveryService by lazy {
        CastDiscoveryService(appContext, publicOkHttpClient)
    }

    val castSessionController: CastSessionController by lazy {
        CastSessionController(castDiscoveryService, publicOkHttpClient, healthPreferences)
    }

    val castManager: com.example.cast.CastManager by lazy {
        com.example.cast.CastManager(appContext)
    }

    private fun ensureFirebaseInitialized(): Boolean {
        if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
        return FirebaseApp.initializeApp(appContext) != null
    }

    val firestore: FirebaseFirestore by lazy {
        ensureFirebaseInitialized()
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }

    val firebaseSyncRepository: FirestoreSyncRepository by lazy {
        ensureFirebaseInitialized()
        FirestoreSyncRepository(db = firestore, auth = Firebase.auth)
    }

    private val cloudSyncGatewayOrNull by lazy {
        if (ensureFirebaseInitialized()) firebaseSyncRepository else null
    }

    val repository: TalatioRepository by lazy {
        TalatioRepository(
            apiServiceProvider = { apiServiceOrNull },
            endpointValidationProvider = { endpointValidation },
            videoDao = database.videoDao(),
            playlistDao = database.playlistDao(),
            favoriteDao = database.favoriteDao(),
            watchProgressDao = database.watchProgressDao(),
            vault = secureVault,
            playlistEngine = playlistEngine,
            channelDao = database.channelDao(),
            duplicateLogDao = database.duplicateLogDao(),
            healthPreferences = healthPreferences,
            healthMonitor = healthMonitor,
            duplicateResolver = duplicateResolver,
            networkConnectivityProvider = { NetworkModule.isNetworkConnected(appContext) },
            cloudSyncGatewayProvider = { cloudSyncGatewayOrNull }
        )
    }
}
