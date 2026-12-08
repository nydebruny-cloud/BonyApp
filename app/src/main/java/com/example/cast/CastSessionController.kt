package com.example.cast

import android.util.Log
import com.example.data.local.TalatioHealthPreferences
import com.example.domain.model.CastSessionState
import com.example.domain.model.DlnaDevice
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class CastSessionController(
    private val discoveryService: CastDiscoveryService,
    private val okHttpClient: OkHttpClient,
    private val healthPreferences: TalatioHealthPreferences?
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val soapClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow<CastSessionState>(CastSessionState.Idle)
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    private var discoveryJob: Job? = null
    private var monitorJob: Job? = null

    suspend fun openCastPickerAndDiscover() {
        val prefs = healthPreferences?.getCurrent()
        if (prefs != null && !prefs.castingEnabled) {
            _state.value = CastSessionState.Disabled
            return
        }
        if (!discoveryService.hasNearbyWifiPermission()) {
            _state.value = CastSessionState.PermissionRequired
            return
        }
        if (!discoveryService.isLocalWifiActive()) {
            _state.value = CastSessionState.WifiUnavailable
            return
        }

        discoveryJob?.cancel()
        _state.value = CastSessionState.Discovering
        discoveryJob = scope.launch {
            val devices = discoveryService.discoverMediaRenderers()
            _state.value = if (!discoveryService.isLocalWifiActive()) {
                CastSessionState.WifiUnavailable
            } else {
                CastSessionState.DevicesReady(
                    devices = devices,
                    lastMessage = if (devices.isEmpty()) {
                        "Aucun appareil DLNA/UPnP détecté sur ce Wi-Fi."
                    } else null
                )
            }
        }
    }

    fun startCasting(
        device: DlnaDevice,
        video: VideoItem,
        streamUrl: String,
        resumePositionMs: Long
    ) {
        if (video.drmPolicy == TalatioConstants.DRM_WIDEVINE_FAIRPLAY) {
            _state.value = CastSessionState.DrmOrCodecUnsupported(
                "Ce flux protégé DRM Widevine ne peut pas être envoyé en direct par DLNA. Utilisez la recopie d'écran système."
            )
            return
        }
        val avUrl = device.avTransportControlUrl
        if (avUrl.isNullOrBlank()) {
            _state.value = CastSessionState.DrmOrCodecUnsupported(
                "Cet appareil (${device.friendlyName}) ne expose pas AVTransport DLNA pour la lecture directe."
            )
            return
        }
        if (!discoveryService.isLocalWifiActive()) {
            _state.value = CastSessionState.WifiUnavailable
            return
        }

        monitorJob?.cancel()
        _state.value = CastSessionState.Connecting(device)

        scope.launch {
            val setUriSoap = buildSetAvTransportUriSoap(streamUrl, video.title, video.isLiveStream)
            val setResult = sendSoapAction(
                controlUrl = avUrl,
                serviceType = SERVICE_AV_TRANSPORT,
                action = "SetAVTransportURI",
                bodyXml = setUriSoap
            )
            if (setResult.isFailure) {
                val upnpCode = parseUpnpErrorCode(setResult.exceptionOrNull()?.message.orEmpty())
                if (upnpCode == 714) {
                    _state.value = CastSessionState.DrmOrCodecUnsupported(
                        "Format vidéo non supporté par ${device.friendlyName} (DLNA 714). Utilisez la recopie d'écran système."
                    )
                } else {
                    _state.value = CastSessionState.ErrorFallback(
                        "Appareil ${device.friendlyName} injoignable. Reprise sur l'appareil local."
                    )
                }
                return@launch
            }

            val playResult = sendSoapAction(
                controlUrl = avUrl,
                serviceType = SERVICE_AV_TRANSPORT,
                action = "Play",
                bodyXml = buildPlaySoap()
            )
            if (playResult.isFailure) {
                _state.value = CastSessionState.ErrorFallback(
                    "Impossible de démarrer la lecture sur ${device.friendlyName}. Retour au lecteur local."
                )
                return@launch
            }

            if (!video.isLiveStream && resumePositionMs > 2_000L) {
                runCatching {
                    sendSoapAction(
                        controlUrl = avUrl,
                        serviceType = SERVICE_AV_TRANSPORT,
                        action = "Seek",
                        bodyXml = buildSeekSoap(resumePositionMs)
                    )
                }
            }

            val initialVol = device.renderingControlUrl?.let { fetchVolume(it) } ?: 60
            _state.value = CastSessionState.Casting(
                device = device,
                mediaTitle = video.title,
                isLiveStream = video.isLiveStream,
                isPlaying = true,
                volumePercent = initialVol,
                positionMs = resumePositionMs,
                durationMs = video.durationSec * 1000L
            )
            startSessionPolling(device)
        }
    }

    private fun startSessionPolling(device: DlnaDevice) {
        monitorJob?.cancel()
        val avUrl = device.avTransportControlUrl ?: return
        monitorJob = scope.launch {
            var consecutiveErrors = 0
            while (isActive) {
                delay(2_500L)
                if (!discoveryService.isLocalWifiActive()) {
                    _state.value = CastSessionState.ErrorFallback(
                        "Connexion Wi-Fi perdue. Retour à la lecture locale."
                    )
                    break
                }
                val posResp = sendSoapAction(
                    controlUrl = avUrl,
                    serviceType = SERVICE_AV_TRANSPORT,
                    action = "GetPositionInfo",
                    bodyXml = buildGetPositionInfoSoap()
                )
                if (posResp.isSuccess) {
                    consecutiveErrors = 0
                    val parsed = parsePositionInfoResponse(posResp.getOrNull().orEmpty())
                    val current = _state.value
                    if (current is CastSessionState.Casting) {
                        _state.value = current.copy(
                            positionMs = parsed.first.takeIf { it > 0L } ?: current.positionMs,
                            durationMs = parsed.second.takeIf { it > 0L } ?: current.durationMs
                        )
                    }
                } else {
                    consecutiveErrors++
                    if (consecutiveErrors >= 3) {
                        _state.value = CastSessionState.ErrorFallback(
                            "Le téléviseur ${device.friendlyName} ne répond plus. Retour à la lecture locale."
                        )
                        break
                    }
                }
            }
        }
    }

    fun togglePlayPause() {
        val current = _state.value as? CastSessionState.Casting ?: return
        val avUrl = current.device.avTransportControlUrl ?: return
        val targetPlaying = !current.isPlaying
        _state.value = current.copy(isPlaying = targetPlaying)

        scope.launch {
            val action = if (targetPlaying) "Play" else "Pause"
            val soap = if (targetPlaying) buildPlaySoap() else buildPauseSoap()
            val res = sendSoapAction(avUrl, SERVICE_AV_TRANSPORT, action, soap)
            if (res.isFailure) {
                _state.value = CastSessionState.ErrorFallback(
                    "Commande impossible sur ${current.device.friendlyName}. Reprise locale."
                )
                monitorJob?.cancel()
            }
        }
    }

    fun setVolume(percent: Int) {
        val current = _state.value as? CastSessionState.Casting ?: return
        val renderUrl = current.device.renderingControlUrl ?: return
        val clamped = percent.coerceIn(0, 100)
        _state.value = current.copy(volumePercent = clamped)

        scope.launch {
            sendSoapAction(
                controlUrl = renderUrl,
                serviceType = SERVICE_RENDERING_CONTROL,
                action = "SetVolume",
                bodyXml = buildSetVolumeSoap(clamped)
            )
        }
    }

    fun stopCastingAndReturnLocal() {
        val current = _state.value as? CastSessionState.Casting
        monitorJob?.cancel()
        discoveryJob?.cancel()
        _state.value = CastSessionState.Idle
        val avUrl = current?.device?.avTransportControlUrl ?: return
        scope.launch {
            runCatching {
                sendSoapAction(avUrl, SERVICE_AV_TRANSPORT, "Stop", buildStopSoap())
            }
        }
    }

    fun dismissDialog() {
        discoveryJob?.cancel()
        if (_state.value !is CastSessionState.Casting) {
            _state.value = CastSessionState.Idle
        }
    }

    private suspend fun fetchVolume(renderUrl: String): Int {
        val resp = sendSoapAction(
            controlUrl = renderUrl,
            serviceType = SERVICE_RENDERING_CONTROL,
            action = "GetVolume",
            bodyXml = buildGetVolumeSoap()
        ).getOrNull() ?: return 60
        val match = Regex("<CurrentVolume>(\\d+)</CurrentVolume>", RegexOption.IGNORE_CASE).find(resp)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100) ?: 60
    }

    private suspend fun sendSoapAction(
        controlUrl: String,
        serviceType: String,
        action: String,
        bodyXml: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(controlUrl)
                .header("SOAPACTION", "\"$serviceType#$action\"")
                .header("Content-Type", "text/xml; charset=\"utf-8\"")
                .post(bodyXml.toRequestBody("text/xml; charset=utf-8".toMediaType()))
                .build()

            soapClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    Result.success(text)
                } else {
                    Result.failure(IllegalStateException("SOAP HTTP ${resp.code}: $text"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "UPnP SOAP call $action failed (${t.javaClass.simpleName})")
            Result.failure(t)
        }
    }

    companion object {
        private const val TAG = "CastSessionController"
        const val SERVICE_AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
        const val SERVICE_RENDERING_CONTROL = "urn:schemas-upnp-org:service:RenderingControl:1"

        fun escapeXml(input: String): String {
            return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
        }

        fun formatUpnpDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return "%02d:%02d:%02d".format(h, m, s)
        }

        fun parseUpnpDurationMs(hms: String): Long {
            val parts = hms.trim().split(":")
            if (parts.size != 3) return 0L
            val h = parts[0].toLongOrNull() ?: 0L
            val m = parts[1].toLongOrNull() ?: 0L
            val s = parts[2].substringBefore('.').toLongOrNull() ?: 0L
            return ((h * 3600L) + (m * 60L) + s) * 1000L
        }

        fun buildSetAvTransportUriSoap(streamUrl: String, title: String, isLive: Boolean): String {
            val mime = if (streamUrl.contains(".mp4", ignoreCase = true)) "video/mp4" else "application/vnd.apple.mpegurl"
            val didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
                "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
                "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
                "<dc:title>${escapeXml(title)}</dc:title>" +
                "<upnp:class>object.item.videoItem.${if (isLive) "videoBroadcast" else "movie"}</upnp:class>" +
                "<res protocolInfo=\"http-get:*:$mime:*\">${escapeXml(streamUrl)}</res>" +
                "</item></DIDL-Lite>"

            return """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    <u:SetAVTransportURI xmlns:u="$SERVICE_AV_TRANSPORT">
                      <InstanceID>0</InstanceID>
                      <CurrentURI>${escapeXml(streamUrl)}</CurrentURI>
                      <CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>
                    </u:SetAVTransportURI>
                  </s:Body>
                </s:Envelope>
            """.trimIndent()
        }

        fun buildPlaySoap(): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Play xmlns:u="$SERVICE_AV_TRANSPORT">
                  <InstanceID>0</InstanceID>
                  <Speed>1</Speed>
                </u:Play>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildPauseSoap(): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Pause xmlns:u="$SERVICE_AV_TRANSPORT">
                  <InstanceID>0</InstanceID>
                </u:Pause>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildStopSoap(): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Stop xmlns:u="$SERVICE_AV_TRANSPORT">
                  <InstanceID>0</InstanceID>
                </u:Stop>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildSeekSoap(positionMs: Long): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Seek xmlns:u="$SERVICE_AV_TRANSPORT">
                  <InstanceID>0</InstanceID>
                  <Unit>REL_TIME</Unit>
                  <Target>${formatUpnpDuration(positionMs)}</Target>
                </u:Seek>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildGetPositionInfoSoap(): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetPositionInfo xmlns:u="$SERVICE_AV_TRANSPORT">
                  <InstanceID>0</InstanceID>
                </u:GetPositionInfo>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildSetVolumeSoap(volumePercent: Int): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:SetVolume xmlns:u="$SERVICE_RENDERING_CONTROL">
                  <InstanceID>0</InstanceID>
                  <Channel>Master</Channel>
                  <DesiredVolume>${volumePercent.coerceIn(0, 100)}</DesiredVolume>
                </u:SetVolume>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun buildGetVolumeSoap(): String = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetVolume xmlns:u="$SERVICE_RENDERING_CONTROL">
                  <InstanceID>0</InstanceID>
                  <Channel>Master</Channel>
                </u:GetVolume>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun parsePositionInfoResponse(xml: String): Pair<Long, Long> {
            val relMatch = Regex("<RelTime>([^<]+)</RelTime>", RegexOption.IGNORE_CASE).find(xml)
            val durMatch = Regex("<TrackDuration>([^<]+)</TrackDuration>", RegexOption.IGNORE_CASE).find(xml)
            val posMs = relMatch?.groupValues?.getOrNull(1)?.let { parseUpnpDurationMs(it) } ?: 0L
            val durMs = durMatch?.groupValues?.getOrNull(1)?.let { parseUpnpDurationMs(it) } ?: 0L
            return posMs to durMs
        }

        fun parseUpnpErrorCode(text: String): Int? {
            val match = Regex("<errorCode>(\\d+)</errorCode>", RegexOption.IGNORE_CASE).find(text)
            return match?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
    }
}
