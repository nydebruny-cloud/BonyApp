package com.example.data.playlist

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

object UrlNormalizer {

    private val trackingPrefixes = listOf("utm_")
    private val trackingExactKeys = setOf("fbclid", "gclid", "mc_cid", "mc_eid", "yclid", "igsh")
    private val qualitySuffixRegex = Regex("""\b(4k|uhd|fhd|hd|sd|hevc|h264|h265|fr|en|live)\b""", RegexOption.IGNORE_CASE)
    private val nonAlphaNumRegex = Regex("""[^a-z0-9]+""")

    fun normalizePlaylistUrl(rawUrl: String): String = normalizeHttpUrl(rawUrl, preserveTalatioFragment = false)

    fun normalizeStreamUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        // Préserver les fragments synthétiques du catalogue embarqué tout en normalisant les URLs réelles
        if (trimmed.contains("#talatio=")) {
            return trimmed.lowercase(Locale.ROOT)
        }
        return normalizeHttpUrl(trimmed, preserveTalatioFragment = false)
    }

    private fun normalizeHttpUrl(rawUrl: String, preserveTalatioFragment: Boolean): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""

        val noFragment = if (preserveTalatioFragment) trimmed else trimmed.substringBefore("#")
        val parsed = noFragment.toHttpUrlOrNull() ?: return noFragment.trimEnd('/').lowercase(Locale.ROOT)

        val cleanScheme = parsed.scheme.lowercase(Locale.ROOT)
        val rawHost = parsed.host.lowercase(Locale.ROOT)
        val cleanHost = if (rawHost.startsWith("www.") && rawHost.length > 4) {
            rawHost.removePrefix("www.")
        } else {
            rawHost
        }

        val portPart = when {
            cleanScheme == "http" && parsed.port == 80 -> ""
            cleanScheme == "https" && parsed.port == 443 -> ""
            else -> ":${parsed.port}"
        }

        val encodedPath = parsed.encodedPath.let { p ->
            if (p == "/" || p.isEmpty()) "" else p.trimEnd('/')
        }

        val keptParams = mutableListOf<Pair<String, String>>()
        for (i in 0 until parsed.querySize) {
            val key = parsed.queryParameterName(i)
            val keyLower = key.lowercase(Locale.ROOT)
            val isTracking = trackingExactKeys.contains(keyLower) ||
                trackingPrefixes.any { keyLower.startsWith(it) }
            if (!isTracking) {
                keptParams.add(key to (parsed.queryParameterValue(i) ?: ""))
            }
        }
        keptParams.sortWith(compareBy<Pair<String, String>> { it.first.lowercase(Locale.ROOT) }.thenBy { it.second })

        val queryPart = if (keptParams.isEmpty()) {
            ""
        } else {
            keptParams.joinToString("&", prefix = "?") { (k, v) ->
                if (v.isEmpty()) k else "$k=$v"
            }
        }

        return "$cleanScheme://$cleanHost$portPart$encodedPath$queryPart"
    }

    /**
     * Clé de comparaison agnostique au protocole HTTP/HTTPS (utile pour détecter deux miroirs http vs https).
     */
    fun schemeAgnosticKey(normalizedUrl: String): String {
        return normalizedUrl
            .removePrefix("https://")
            .removePrefix("http://")
            .lowercase(Locale.ROOT)
    }

    fun resolveRelativeUrl(baseUrl: String, candidate: String): String {
        val trimmed = candidate.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val base = baseUrl.toHttpUrlOrNull() ?: return trimmed
        return base.resolve(trimmed)?.toString() ?: trimmed
    }

    fun deterministicPlaylistId(normalizedUrl: String): String {
        val digest = sha256Hex(normalizedUrl.ifBlank { "empty" }).take(16)
        return "pl_$digest"
    }

    fun deterministicChannelId(normalizedStreamUrl: String): String {
        val digest = sha256Hex(normalizedStreamUrl.ifBlank { "empty" }).take(16)
        return "ch_$digest"
    }

    fun normalizeChannelName(rawName: String): String {
        val decomposed = Normalizer.normalize(rawName.trim(), Normalizer.Form.NFD)
        val ascii = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val withoutQuality = qualitySuffixRegex.replace(ascii.lowercase(Locale.ROOT), " ")
        return nonAlphaNumRegex.replace(withoutQuality, " ").trim()
    }

    fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
