package com.example.data.remote

import com.example.data.security.SecureVault
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class AuthHeaderInterceptor(
    private val vault: SecureVault,
    private val allowedApiHostProvider: () -> String?,
    private val supabaseAnonKeyProvider: () -> String?
) : Interceptor {
    constructor(
        vault: SecureVault,
        allowedApiHostProvider: () -> String?
    ) : this(vault, allowedApiHostProvider, { null })

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val allowedHost = allowedApiHostProvider()
        if (allowedHost.isNullOrBlank() || !original.url.host.equals(allowedHost, ignoreCase = true)) {
            return chain.proceed(original)
        }

        val token = vault.currentAccessTokenOrNull() ?: runBlocking { vault.readSession()?.accessToken }
        val supabaseAnonKey = supabaseAnonKeyProvider()?.takeIf { it.isNotBlank() }
        val isSupabaseHost = original.url.host.endsWith(".supabase.co", ignoreCase = true) ||
            original.url.host.endsWith(".supabase.in", ignoreCase = true)
        val firebaseIdToken = if (isSupabaseHost) {
            null
        } else {
            runCatching {
                val user = Firebase.auth.currentUser
                if (user != null) {
                    runBlocking {
                        withTimeoutOrNull(1500L) {
                            user.getIdToken(false).await()?.token
                        }
                    }
                } else null
            }.getOrNull()
        }

        val builder = original.newBuilder()
            .header("x-client-platform", "mobile")
            .header("Accept", "application/json")

        if (!supabaseAnonKey.isNullOrBlank() && original.header("apikey") == null) {
            builder.header("apikey", supabaseAnonKey)
        }

        val isSupabaseJwtKey = !supabaseAnonKey.isNullOrBlank() &&
            supabaseAnonKey.startsWith("eyJ") &&
            supabaseAnonKey.count { it == '.' } == 2

        val hasAuth = original.header("Authorization") != null
        if (!hasAuth) {
            val isLocalDemoToken = token?.startsWith("jwt_perm_") == true ||
                token?.startsWith("jwt_access_") == true
            val effectiveToken = if (isSupabaseHost) {
                when {
                    !token.isNullOrBlank() && !isLocalDemoToken -> token
                    isSupabaseJwtKey -> supabaseAnonKey
                    else -> null
                }
            } else if (isLocalDemoToken && !supabaseAnonKey.isNullOrBlank()) {
                firebaseIdToken ?: supabaseAnonKey
            } else {
                token?.takeIf { it.isNotBlank() } ?: firebaseIdToken ?: supabaseAnonKey
            }
            if (!effectiveToken.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $effectiveToken")
            }
        }
        if (!firebaseIdToken.isNullOrBlank()) {
            builder.header("X-Firebase-Id-Token", firebaseIdToken)
        }
        return chain.proceed(builder.build())
    }
}

class TokenRefreshAuthenticator(
    private val vault: SecureVault,
    private val refreshApiProvider: () -> TalatioApiService
) : Authenticator {

    private val mutex = Mutex()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null
        val path = response.request.url.encodedPath
        if (path.contains("/api/auth/login") ||
            path.contains("/api/auth/register") ||
            path.contains("/api/auth/refresh")
        ) {
            return null
        }

        return runBlocking {
            mutex.withLock {
                val currentSession = vault.readSession() ?: return@withLock null
                val requestToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
                if (!requestToken.isNullOrBlank() && requestToken != currentSession.accessToken) {
                    return@withLock response.request.newBuilder()
                        .header("Authorization", "Bearer ${currentSession.accessToken}")
                        .build()
                }

                if (currentSession.isStandaloneMode) {
                    return@withLock null
                }

                val refreshResp = runCatching {
                    refreshApiProvider().refreshToken(RefreshTokenRequestDto(currentSession.refreshToken))
                }.getOrNull()

                if (refreshResp != null && refreshResp.isSuccessful) {
                    val body = refreshResp.body()
                    val newAccess = body?.accessToken
                    val newRefresh = body?.refreshToken ?: currentSession.refreshToken
                    if (!newAccess.isNullOrBlank()) {
                        vault.saveSession(
                            currentSession.copy(
                                accessToken = newAccess,
                                refreshToken = newRefresh
                            )
                        )
                        return@withLock response.request.newBuilder()
                            .header("Authorization", "Bearer $newAccess")
                            .build()
                    }
                }
                null
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
