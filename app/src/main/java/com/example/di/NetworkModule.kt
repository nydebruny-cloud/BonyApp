package com.example.di

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.BuildConfig
import com.example.data.remote.AuthHeaderInterceptor
import com.example.data.remote.TalatioApiService
import com.example.data.remote.TokenRefreshAuthenticator
import com.example.data.security.SecureVault
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.serialization.json.Json
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Module réseau & sérialisation centralisé (Singletons).
 * - Partage une instance unique de [Json] (kotlinx.serialization) pour éviter les vérifications répétées au démarrage.
 * - Vérifie la connectivité système via [ConnectivityManager] sans jamais effectuer de requête HTTP vers la racine `/`.
 */
object NetworkModule {

    val json: Json by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }
    }

    val moshi: Moshi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val supportedConnectionSpecs = listOf(
        ConnectionSpec.MODERN_TLS,
        ConnectionSpec.COMPATIBLE_TLS,
        ConnectionSpec.CLEARTEXT
    )

    private const val API_REST_PLACEHOLDER = "YOUR_API_REST_URL"
    private const val SUPABASE_ANON_KEY_PLACEHOLDER = "YOUR_SUPABASE_ANON_KEY"

    internal fun resolveBaseUrl(apiRest: String?, fallbackUrl: String): String {
        val candidate = apiRest?.trim().orEmpty()
        val selected = if (
            candidate.isNotEmpty() &&
            !candidate.equals("null", ignoreCase = true) &&
            !candidate.equals(API_REST_PLACEHOLDER, ignoreCase = true)
        ) {
            candidate
        } else {
            fallbackUrl.trim()
        }
        return if (selected.isEmpty()) "" else if (selected.endsWith("/")) selected else "$selected/"
    }

    internal fun resolveSupabaseAnonKey(rawKey: String?): String? {
        val candidate = rawKey?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")
            ?.trim()
            ?.removePrefix("Bearer ")
            ?.removePrefix("bearer ")
            ?.trim()
            .orEmpty()
        return if (
            candidate.isNotEmpty() &&
            !candidate.equals("null", ignoreCase = true) &&
            !candidate.equals(SUPABASE_ANON_KEY_PLACEHOLDER, ignoreCase = true)
        ) {
            candidate
        } else {
            null
        }
    }

    fun provideBaseUrl(): String = resolveBaseUrl(
        apiRest = BuildConfig.API_REST,
        fallbackUrl = BuildConfig.TALATIO_API_URL
    )

    fun provideSupabaseAnonKey(): String? = resolveSupabaseAnonKey(BuildConfig.SUPABASE_ANON_KEY)

    @Suppress("DEPRECATION")
    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val activeNetwork = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    fun provideRefreshOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectionSpecs(supportedConnectionSpecs)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

    fun providePublicOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .connectionSpecs(supportedConnectionSpecs)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(logging)
            .build()
    }

    fun provideAuthenticatedOkHttpClient(
        vault: SecureVault,
        allowedApiHostProvider: () -> String?,
        refreshApiProvider: () -> TalatioApiService
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .connectionSpecs(supportedConnectionSpecs)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .addInterceptor(
                AuthHeaderInterceptor(
                    vault = vault,
                    allowedApiHostProvider = allowedApiHostProvider,
                    supabaseAnonKeyProvider = { provideSupabaseAnonKey() }
                )
            )
            .authenticator(
                TokenRefreshAuthenticator(vault) {
                    refreshApiProvider()
                }
            )
            .addInterceptor(logging)
            .build()
    }

    fun provideRetrofit(
        baseUrl: String,
        client: OkHttpClient,
        moshiInstance: Moshi = moshi
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshiInstance))
        .build()

    fun provideApiService(retrofit: Retrofit): TalatioApiService =
        retrofit.create(TalatioApiService::class.java)
}
