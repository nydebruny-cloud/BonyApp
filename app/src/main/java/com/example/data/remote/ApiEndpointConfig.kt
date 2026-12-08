package com.example.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class NetworkFailureKind {
    NONE,
    INVALID_CONFIG,
    ENDPOINT_NOT_FOUND,
    UNAUTHORIZED,
    DNS_RESOLUTION,
    TIMEOUT,
    SERVER_UNAVAILABLE,
    NETWORK_IO
}

sealed interface ApiEndpointValidation {
    data class Valid(
        val baseUrl: String,
        val host: String
    ) : ApiEndpointValidation

    data class Invalid(
        val rawUrl: String,
        val reason: String
    ) : ApiEndpointValidation

    val configuredUrl: String
        get() = when (this) {
            is Valid -> baseUrl
            is Invalid -> rawUrl
        }

    val validBaseUrlOrNull: String?
        get() = (this as? Valid)?.baseUrl

    val validHostOrNull: String?
        get() = (this as? Valid)?.host
}

data class BackendConnectionState(
    val isChecking: Boolean = false,
    val isReachable: Boolean = false,
    val isFallbackActive: Boolean = false,
    val hasLocalCatalog: Boolean = false,
    val configuredUrl: String = "",
    val failureKind: NetworkFailureKind = NetworkFailureKind.NONE,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val technicalDetail: String? = null,
    val retryCount: Int = 0,
    val lastCheckedAtEpochMs: Long = 0L
)

data class ClassifiedNetworkError(
    val kind: NetworkFailureKind,
    val title: String,
    val message: String,
    val technicalDetail: String
)

object ApiEndpointValidator {

    fun validate(rawUrl: String?): ApiEndpointValidation {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) {
            return ApiEndpointValidation.Invalid(
                rawUrl = trimmed,
                reason = "API_REST (ou TALATIO_API_URL) absente ou vide dans BuildConfig."
            )
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return ApiEndpointValidation.Invalid(
                rawUrl = trimmed,
                reason = "URL API invalide (« $trimmed ») : schéma http:// ou https:// et hôte valides requis."
            )

        if ((parsed.scheme != "http" && parsed.scheme != "https") || parsed.host.isBlank()) {
            return ApiEndpointValidation.Invalid(
                rawUrl = trimmed,
                reason = "Schéma ou nom d'hôte API invalide (« $trimmed »)."
            )
        }

        val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        return ApiEndpointValidation.Valid(
            baseUrl = normalized,
            host = parsed.host
        )
    }

    /**
     * Resolves relative paths (e.g. "/posters/pd-charade-1963.jpg") against API_BASE_URL
     * before passing URLs to Coil or ExoPlayer. Absolute http(s) URLs are preserved.
     */
    fun resolveMediaUrl(rawUrl: String?, apiBaseUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("data:") ||
            lower.startsWith("file://") ||
            lower.startsWith("android.resource://")
        ) {
            return trimmed
        }

        val validBase = (validate(apiBaseUrl) as? ApiEndpointValidation.Valid)?.baseUrl
        val baseHttpUrl = validBase?.toHttpUrlOrNull()
        if (baseHttpUrl != null) {
            baseHttpUrl.resolve(trimmed)?.toString()?.let { return it }
            val origin = buildString {
                append(baseHttpUrl.scheme)
                append("://")
                append(baseHttpUrl.host)
                val isDefaultPort = (baseHttpUrl.scheme == "https" && baseHttpUrl.port == 443) ||
                    (baseHttpUrl.scheme == "http" && baseHttpUrl.port == 80)
                if (!isDefaultPort) {
                    append(":")
                    append(baseHttpUrl.port)
                }
            }
            return if (trimmed.startsWith("/")) {
                "$origin$trimmed"
            } else {
                "${validBase.trimEnd('/')}/$trimmed"
            }
        }
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    fun classifyThrowable(throwable: Throwable, targetUrl: String): ClassifiedNetworkError {
        val causes = generateSequence(throwable) { it.cause }.toList()
        val httpException = causes.filterIsInstance<HttpException>().firstOrNull()
        if (httpException != null) {
            return classifyHttpStatus(httpException.code(), httpException.message(), targetUrl)
        }
        val unknownHost = causes.filterIsInstance<UnknownHostException>().firstOrNull()
        if (unknownHost != null) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.DNS_RESOLUTION,
                title = "Serveur introuvable (Erreur DNS)",
                message = "La résolution DNS de « $targetUrl » a échoué. Vérifiez l'accès réseau ou utilisez le catalogue local de secours.",
                technicalDetail = "UnknownHostException: ${unknownHost.message ?: targetUrl}"
            )
        }

        val timeout = causes.filterIsInstance<SocketTimeoutException>().firstOrNull()
        if (timeout != null) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.TIMEOUT,
                title = "Délai de connexion dépassé (Timeout)",
                message = "Le serveur « $targetUrl » n'a pas répondu à temps. Vous pouvez réessayer ou continuer en mode hors-ligne.",
                technicalDetail = "SocketTimeoutException: ${timeout.message ?: "timeout"}"
            )
        }

        val connect = causes.filterIsInstance<ConnectException>().firstOrNull()
        if (connect != null) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.SERVER_UNAVAILABLE,
                title = "Serveur API indisponible",
                message = "Connexion refusée ou serveur inaccessible sur « $targetUrl ». Le mode de secours local reste disponible.",
                technicalDetail = "ConnectException: ${connect.message ?: "connection refused"}"
            )
        }

        val ssl = causes.filterIsInstance<SSLException>().firstOrNull()
        if (ssl != null) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.SERVER_UNAVAILABLE,
                title = "Erreur TLS / SSL serveur",
                message = "Impossible d'établir une connexion sécurisée avec « $targetUrl ».",
                technicalDetail = "SSLException: ${ssl.message ?: "handshake failed"}"
            )
        }

        val io = causes.filterIsInstance<IOException>().firstOrNull()
        if (io != null) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.NETWORK_IO,
                title = "Erreur réseau",
                message = "La communication avec « $targetUrl » a été interrompue.",
                technicalDetail = "${io::class.java.simpleName}: ${io.message ?: "I/O failure"}"
            )
        }

        return ClassifiedNetworkError(
            kind = NetworkFailureKind.SERVER_UNAVAILABLE,
            title = "Service temporairement indisponible",
            message = "Une erreur inattendue est survenue lors de l'appel à « $targetUrl ».",
            technicalDetail = "${throwable::class.java.simpleName}: ${throwable.message ?: "unknown"}"
        )
    }

    fun classifyHttpStatus(code: Int, message: String?, targetUrl: String): ClassifiedNetworkError {
        val statusText = message.orEmpty().ifBlank { "HTTP $code" }
        if (code == 401 || code == 403) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.UNAUTHORIZED,
                title = "Authentification API requise (HTTP $code)",
                message = "Le serveur « $targetUrl » a refusé la requête (HTTP $code). Si votre API_REST cible Supabase (/rest/v1), ajoutez SUPABASE_ANON_KEY dans les Secrets AI Studio ou connectez un compte serveur. Le catalogue local Room reste actif.",
                technicalDetail = "HTTP $code Unauthorized/Forbidden ($statusText)"
            )
        }
        if (code == 404) {
            return ClassifiedNetworkError(
                kind = NetworkFailureKind.ENDPOINT_NOT_FOUND,
                title = "Route API introuvable (HTTP 404)",
                message = "La route appelée sur « $targetUrl » n'existe pas côté serveur (HTTP 404). Vérifiez le déploiement de la route /api/catalog. Le catalogue local Room reste actif.",
                technicalDetail = "HTTP 404 Route/Endpoint Not Found ($statusText)"
            )
        }
        return ClassifiedNetworkError(
            kind = NetworkFailureKind.SERVER_UNAVAILABLE,
            title = "Serveur API indisponible (HTTP $code)",
            message = "Le serveur « $targetUrl » a retourné l'erreur HTTP $code. Le catalogue local de secours est utilisé.",
            technicalDetail = "HTTP $code $statusText"
        )
    }
}
