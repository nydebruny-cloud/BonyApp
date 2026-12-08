package com.example.cast

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.playlist.UrlNormalizer
import com.example.domain.model.DlnaDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class SsdpDiscoveryResponse(
    val location: String,
    val usn: String,
    val st: String,
    val server: String
)

class CastDiscoveryService(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val descriptionClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    fun hasNearbyWifiPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isLocalWifiActive(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return isWifi || (notMetered && !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
    }

    suspend fun discoverMediaRenderers(timeoutMs: Long = 3_200L): List<DlnaDevice> =
        withContext(Dispatchers.IO) {
            if (!isLocalWifiActive()) return@withContext emptyList()

            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = wifiManager?.createMulticastLock("talatio_dlna_ssdp")?.apply {
                setReferenceCounted(false)
            }

            val locations = LinkedHashMap<String, SsdpDiscoveryResponse>()
            var socket: DatagramSocket? = null

            try {
                runCatching { multicastLock?.acquire() }
                socket = DatagramSocket().apply {
                    soTimeout = 750
                    broadcast = true
                }

                val multicastAddress = InetAddress.getByName(SSDP_MULTICAST_ADDR)
                val queries = listOf(
                    buildMSearchQuery(ST_MEDIA_RENDERER),
                    buildMSearchQuery(ST_AV_TRANSPORT),
                    buildMSearchQuery(ST_DIAL)
                )
                queries.forEach { payload ->
                    val bytes = payload.toByteArray(Charsets.UTF_8)
                    val packet = DatagramPacket(bytes, bytes.size, multicastAddress, SSDP_PORT)
                    runCatching { socket.send(packet) }
                }

                val deadline = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    currentCoroutineContext().ensureActive()
                    try {
                        val incoming = DatagramPacket(buffer, buffer.size)
                        socket.receive(incoming)
                        val raw = String(incoming.data, 0, incoming.length, Charsets.UTF_8)
                        val parsed = parseSsdpResponse(raw)
                        if (parsed != null && parsed.location.startsWith("http", ignoreCase = true)) {
                            locations.putIfAbsent(parsed.location, parsed)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue until overall discovery window closes
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "SSDP discovery interrupted (${t.javaClass.simpleName})")
            } finally {
                runCatching { socket?.close() }
                // Libérer immédiatement le MulticastLock dès la fin du scan
                runCatching {
                    if (multicastLock?.isHeld == true) {
                        multicastLock.release()
                    }
                }
            }

            val devices = locations.values.mapNotNull { resp ->
                fetchAndParseDeviceDescription(resp.location, resp.st.contains("dial", ignoreCase = true))
            }.distinctBy { it.udn.ifBlank { it.locationUrl } }

            Log.i(TAG, "DLNA/UPnP discovery completed: ${devices.size} renderer(s) ready")
            devices
        }

    private fun fetchAndParseDeviceDescription(locationUrl: String, isDialHint: Boolean): DlnaDevice? {
        return try {
            val req = Request.Builder().url(locationUrl).get().build()
            descriptionClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val xml = resp.body?.string() ?: return null
                parseUpnpDeviceDescription(xml, locationUrl, isDialHint)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val TAG = "CastDiscoveryService"
        private const val SSDP_MULTICAST_ADDR = "239.255.255.250"
        private const val SSDP_PORT = 1900
        const val ST_MEDIA_RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
        const val ST_AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
        const val ST_DIAL = "urn:dial-multiscreen-org:service:dial:1"

        fun buildMSearchQuery(searchTarget: String): String {
            return "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: $SSDP_MULTICAST_ADDR:$SSDP_PORT\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: $searchTarget\r\n\r\n"
        }

        fun parseSsdpResponse(rawPacket: String): SsdpDiscoveryResponse? {
            if (rawPacket.isBlank()) return null
            var location = ""
            var usn = ""
            var st = ""
            var server = ""

            rawPacket.lineSequence().forEach { line ->
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    when (key) {
                        "location" -> location = value
                        "usn" -> usn = value
                        "st" -> st = value
                        "server" -> server = value
                    }
                }
            }
            if (location.isBlank()) return null
            return SsdpDiscoveryResponse(location = location, usn = usn, st = st, server = server)
        }

        fun parseUpnpDeviceDescription(
            xmlContent: String,
            locationUrl: String,
            isDialHint: Boolean = false
        ): DlnaDevice? {
            if (xmlContent.isBlank()) return null
            return try {
                val factory = XmlPullParserFactory.newInstance()
                factory.isNamespaceAware = false
                val parser = factory.newPullParser()
                parser.setInput(StringReader(xmlContent))

                var friendlyName = ""
                var modelName = ""
                var manufacturer = ""
                var udn = ""
                var urlBase = locationUrl
                var inService = false
                var currentServiceType = ""
                var currentControlUrl = ""
                var avTransportControlUrl: String? = null
                var renderingControlUrl: String? = null
                var supportsDial = isDialHint
                var currentTag = ""

                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            currentTag = parser.name.orEmpty()
                            if (currentTag.equals("service", ignoreCase = true)) {
                                inService = true
                                currentServiceType = ""
                                currentControlUrl = ""
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val text = parser.text?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                when (currentTag.lowercase()) {
                                    "urlbase" -> urlBase = text
                                    "friendlyname" -> if (friendlyName.isBlank()) friendlyName = text
                                    "modelname" -> if (modelName.isBlank()) modelName = text
                                    "manufacturer" -> if (manufacturer.isBlank()) manufacturer = text
                                    "udn" -> if (udn.isBlank()) udn = text
                                    "servicetype" -> if (inService) currentServiceType = text
                                    "controlurl" -> if (inService) currentControlUrl = text
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val endName = parser.name.orEmpty()
                            if (endName.equals("service", ignoreCase = true)) {
                                val resolvedCtrl = if (currentControlUrl.isNotBlank()) {
                                    UrlNormalizer.resolveRelativeUrl(urlBase, currentControlUrl)
                                } else null

                                when {
                                    currentServiceType.contains("AVTransport", ignoreCase = true) && resolvedCtrl != null -> {
                                        avTransportControlUrl = resolvedCtrl
                                    }
                                    currentServiceType.contains("RenderingControl", ignoreCase = true) && resolvedCtrl != null -> {
                                        renderingControlUrl = resolvedCtrl
                                    }
                                    currentServiceType.contains("dial", ignoreCase = true) -> {
                                        supportsDial = true
                                    }
                                }
                                inService = false
                            }
                            currentTag = ""
                        }
                    }
                    eventType = parser.next()
                }

                if (avTransportControlUrl == null && !supportsDial) {
                    return null
                }

                DlnaDevice(
                    udn = udn.ifBlank { UrlNormalizer.sha256Hex(locationUrl).take(16) },
                    friendlyName = friendlyName.ifBlank { modelName.ifBlank { "TV / Box DLNA" } },
                    modelName = modelName.ifBlank { "UPnP MediaRenderer" },
                    manufacturer = manufacturer.ifBlank { "DLNA" },
                    locationUrl = locationUrl,
                    avTransportControlUrl = avTransportControlUrl,
                    renderingControlUrl = renderingControlUrl,
                    supportsDial = supportsDial
                )
            } catch (_: Throwable) {
                null
            }
        }
    }
}
