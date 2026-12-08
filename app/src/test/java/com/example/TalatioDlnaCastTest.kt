package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.example.cast.CastDiscoveryService
import com.example.cast.CastSessionController
import com.example.domain.model.CastSessionState
import com.example.domain.model.DlnaDevice
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalatioDlnaCastTest {

    @Test
    fun ssdpSearchAndResponseParserExtractLocationAndServiceTarget() {
        val mSearch = CastDiscoveryService.buildMSearchQuery(CastDiscoveryService.ST_MEDIA_RENDERER)
        assertTrue(mSearch.contains("M-SEARCH * HTTP/1.1"))
        assertTrue(mSearch.contains("239.255.255.250:1900"))
        assertTrue(mSearch.contains("ST: ${CastDiscoveryService.ST_MEDIA_RENDERER}"))

        val rawResponse = """
            HTTP/1.1 200 OK
            CACHE-CONTROL: max-age=1800
            LOCATION: http://192.168.1.42:8060/upnp/desc.xml
            SERVER: Linux/5.10 UPnP/1.0 TalatioTV/2.0
            ST: urn:schemas-upnp-org:device:MediaRenderer:1
            USN: uuid:tv-salon-1234::urn:schemas-upnp-org:device:MediaRenderer:1
        """.trimIndent()

        val parsed = CastDiscoveryService.parseSsdpResponse(rawResponse)
        assertNotNull(parsed)
        assertEquals("http://192.168.1.42:8060/upnp/desc.xml", parsed!!.location)
        assertEquals("urn:schemas-upnp-org:device:MediaRenderer:1", parsed.st)
        assertNull(CastDiscoveryService.parseSsdpResponse("HTTP/1.1 200 OK\r\nUSN: empty"))
    }

    @Test
    fun upnpDeviceXmlParserResolvesRelativeAvTransportAndRenderingControlUrls() {
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <URLBase>http://192.168.1.42:8060/</URLBase>
              <device>
                <friendlyName>TV Salon OLED</friendlyName>
                <manufacturer>LG Electronics</manufacturer>
                <modelName>webOS MediaRenderer</modelName>
                <UDN>uuid:lg-salon-999</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/AVTransport1</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>/upnp/control/RenderingControl1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        val device = CastDiscoveryService.parseUpnpDeviceDescription(
            xmlContent = xml,
            locationUrl = "http://192.168.1.42:8060/desc.xml"
        )
        assertNotNull(device)
        assertEquals("TV Salon OLED", device!!.friendlyName)
        assertEquals("LG Electronics", device.manufacturer)
        assertEquals("http://192.168.1.42:8060/upnp/control/AVTransport1", device.avTransportControlUrl)
        assertEquals("http://192.168.1.42:8060/upnp/control/RenderingControl1", device.renderingControlUrl)

        val nonMediaXml = "<root><device><friendlyName>Router</friendlyName></device></root>"
        assertNull(CastDiscoveryService.parseUpnpDeviceDescription(nonMediaXml, "http://192.168.1.1/desc.xml"))
    }

    @Test
    fun castControllerBuildsSoapEnvelopesAndHandlesDrmWifiAndDeviceErrorsGracefully() = runBlocking {
        val soapXml = CastSessionController.buildSetAvTransportUriSoap(
            streamUrl = "https://cdn.talatio.film/live/arte.m3u8?token=a&b=1",
            title = "Arte <Direct>",
            isLive = true
        )
        assertTrue(soapXml.contains("SetAVTransportURI"))
        assertTrue(soapXml.contains("Arte &amp;lt;Direct&amp;gt;"))
        assertTrue(soapXml.contains("object.item.videoItem.videoBroadcast"))

        val pos = CastSessionController.parsePositionInfoResponse(
            "<TrackDuration>01:30:00</TrackDuration><RelTime>00:12:05</RelTime>"
        )
        assertEquals(725_000L, pos.first)
        assertEquals(5_400_000L, pos.second)
        assertEquals(714, CastSessionController.parseUpnpErrorCode("<errorCode>714</errorCode>"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)

        var forceError714 = false
        val soapMockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val action = req.header("SOAPACTION").orEmpty()
                if (forceError714) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("UPnP Error")
                        .body("<errorCode>714</errorCode>".toResponseBody())
                        .build()
                } else {
                    val replyBody = when {
                        action.contains("GetVolume") -> "<CurrentVolume>45</CurrentVolume>"
                        action.contains("GetPositionInfo") -> "<TrackDuration>00:10:00</TrackDuration><RelTime>00:01:00</RelTime>"
                        else -> "<OK/>"
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(replyBody.toResponseBody())
                        .build()
                }
            }
            .build()

        val discovery = CastDiscoveryService(context, soapMockClient)
        val controller = CastSessionController(discovery, soapMockClient, null)

        val device = DlnaDevice(
            udn = "uuid:box-1",
            friendlyName = "Box Salon",
            modelName = "Freebox/AndroidTV",
            manufacturer = "Box",
            locationUrl = "http://192.168.1.30:49152/desc.xml",
            avTransportControlUrl = "http://192.168.1.30:49152/AVTransport/control",
            renderingControlUrl = "http://192.168.1.30:49152/RenderingControl/control"
        )

        val drmVideo = VideoItem(
            id = "v_drm",
            title = "Film DRM",
            description = "",
            category = "Cinéma",
            thumbnailUrl = "",
            hlsUrl = "https://cdn.talatio.film/drm.mpd",
            playbackId = "v_drm",
            durationSec = 3600,
            releaseYear = 2026,
            maturityRating = "TP",
            director = "Studio",
            featured = false,
            trendingScore = 80,
            published = true,
            drmPolicy = TalatioConstants.DRM_WIDEVINE_FAIRPLAY,
            originRegion = "France",
            audioLanguage = "FR",
            isLiveStream = false
        )

        // 1. Flux DRM -> notification explicite de recopie d'écran
        controller.startCasting(device, drmVideo, drmVideo.hlsUrl, 0L)
        assertTrue(controller.state.value is CastSessionState.DrmOrCodecUnsupported)

        // 2. Flux clair -> session Casting active puis arrêt propre
        val clearVideo = drmVideo.copy(id = "v_clear", title = "Arte Direct", drmPolicy = TalatioConstants.DRM_SIGNED_HLS, isLiveStream = true)
        controller.startCasting(device, clearVideo, "https://cdn.talatio.film/arte.m3u8", 0L)
        repeat(20) {
            if (controller.state.value is CastSessionState.Casting) return@repeat
            delay(50)
        }
        val activeState = controller.state.value as CastSessionState.Casting
        assertEquals(45, activeState.volumePercent)
        controller.togglePlayPause()
        assertEquals(false, (controller.state.value as CastSessionState.Casting).isPlaying)
        controller.stopCastingAndReturnLocal()
        assertEquals(CastSessionState.Idle, controller.state.value)

        // 3. Erreur DLNA 714 (codec non supporté) -> bascule DrmOrCodecUnsupported
        forceError714 = true
        controller.startCasting(device, clearVideo, "https://cdn.talatio.film/arte.m3u8", 0L)
        repeat(20) {
            if (controller.state.value is CastSessionState.DrmOrCodecUnsupported) return@repeat
            delay(50)
        }
        assertTrue(controller.state.value is CastSessionState.DrmOrCodecUnsupported)

        // 4. Permission NEARBY_WIFI_DEVICES manquante -> PermissionRequired, puis Wi-Fi coupé -> WifiUnavailable
        controller.openCastPickerAndDiscover()
        assertEquals(CastSessionState.PermissionRequired, controller.state.value)

        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        Shadows.shadowOf(caps).removeTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        controller.openCastPickerAndDiscover()
        assertEquals(CastSessionState.WifiUnavailable, controller.state.value)
    }
}
