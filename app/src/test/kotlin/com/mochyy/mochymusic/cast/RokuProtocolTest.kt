// RokuProtocolTest.kt
// Pruebas unitarias en Kotlin puro para RokuProtocol y RokuSessionTracker.

package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RokuProtocolTest {

    @Test
    fun parsesGoodDeviceInfoXmlAndRejectsOversizedOrNonDeviceXml() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8" ?>
            <device-info>
                <udn>12345678-90ab-cdef-1234-567890abcdef</udn>
                <friendly-device-name>Roku TV Sala &amp; Comedor</friendly-device-name>
                <model-name>Roku TV</model-name>
                <model-number>K504X</model-number>
                <software-version>16.0.0</software-version>
                <ui-resolution>720p</ui-resolution>
            </device-info>
        """.trimIndent()

        val parsed = RokuProtocol.parseDeviceInfoXml(xml)
        assertNotNull(parsed)
        assertEquals("Roku TV Sala & Comedor", parsed!!.name)
        assertEquals("K504X", parsed.modelNumber)
        assertEquals("16.0.0", parsed.osVersion)
        assertEquals("720p", parsed.uiResolution)

        assertNull(RokuProtocol.parseDeviceInfoXml("<root><hello/></root>"))
        val huge = "<device-info>" + "a".repeat(RokuProtocol.MAX_DEVICE_INFO_BYTES + 10) + "</device-info>"
        assertNull(RokuProtocol.parseDeviceInfoXml(huge))
    }

    @Test
    fun validatesPrivateIpsTokensAndLanUrls() {
        assertTrue(RokuProtocol.isPrivateIpv4("192.168.1.50"))
        assertTrue(RokuProtocol.isPrivateIpv4("10.0.0.2"))
        assertTrue(RokuProtocol.isPrivateIpv4("172.16.5.9"))
        assertFalse(RokuProtocol.isPrivateIpv4("127.0.0.1"))
        assertFalse(RokuProtocol.isPrivateIpv4("8.8.8.8"))
        assertFalse(RokuProtocol.isPrivateIpv4("169.254.1.1"))
        assertFalse(RokuProtocol.isPrivateIpv4("172.32.0.1"))

        val tok = RokuProtocol.generateToken()
        assertTrue(RokuProtocol.isValidToken(tok))
        assertFalse(RokuProtocol.isValidToken("short"))
        assertFalse(RokuProtocol.isValidToken("z".repeat(32)))

        assertTrue(RokuProtocol.isSafeLanHttpUrl("http://192.168.1.42:49152/media/a.mp4", "192.168.1.42"))
        assertFalse(RokuProtocol.isSafeLanHttpUrl("https://example.com/a.mp4", "192.168.1.42"))
        assertFalse(RokuProtocol.isSafeLanHttpUrl("http://192.168.1.99:49152/media/a.mp4", "192.168.1.42"))
    }

    @Test
    fun parsesGoodBrokenAndOversizedStateReports() {
        val good = """
            {
              "v": 1,
              "hola": true,
              "loadId": 5,
              "state": "playing",
              "positionMs": 12500,
              "durationMs": 200000,
              "finished": false,
              "error": null,
              "device": {
                "name": "Roku TV",
                "model": "K504X",
                "os": "16.0.0",
                "uiRes": { "width": 1280, "height": 720 },
                "video": { "h264Main31": true, "h264High41": true, "hevcMain40": false, "vp9": false },
                "audio": { "aac": true, "mp3": true, "ac3": false, "eac3": false, "flac": true }
              }
            }
        """.trimIndent()

        val report = RokuProtocol.parseStateReport(good)
        assertNotNull(report)
        assertTrue(report!!.hola)
        assertEquals(5L, report.loadId)
        assertEquals("playing", report.state)
        assertEquals(12500L, report.positionMs)
        assertEquals("K504X", report.device!!.model)
        assertFalse(report.device!!.ac3)

        assertNull(RokuProtocol.parseStateReport("{not json"))
        assertNull(RokuProtocol.parseStateReport("{\"v\":2,\"state\":\"playing\"}"))
        assertNull(RokuProtocol.parseStateReport("{\"v\":1,\"state\":\"unknown\"}"))
        // Claves obligatorias en camelCase exacto y valores no negativos
        assertNull(RokuProtocol.parseStateReport("{\"v\":1,\"state\":\"playing\",\"loadid\":5,\"positionMs\":0,\"durationMs\":0}"))
        assertNull(RokuProtocol.parseStateReport("{\"v\":1,\"state\":\"playing\",\"loadId\":5,\"positionms\":10,\"durationMs\":0}"))
        assertNull(RokuProtocol.parseStateReport("{\"v\":1,\"state\":\"playing\",\"loadId\":5,\"positionMs\":10,\"durationms\":0}"))
        assertNull(RokuProtocol.parseStateReport("{\"v\":1,\"state\":\"playing\",\"loadId\":5,\"positionMs\":-1,\"durationMs\":0}"))
        assertNull(
            RokuProtocol.parseStateReport(
                """
                {
                  "v": 1,
                  "hola": true,
                  "loadId": 0,
                  "state": "idle",
                  "positionMs": 0,
                  "durationMs": 0,
                  "device": {
                    "name": "Roku",
                    "model": "K504X",
                    "os": "16.0.0",
                    "uires": { "name": "HD", "width": 1280, "height": 720 },
                    "video": { "h264Main31": true, "h264High41": true, "hevcMain40": false, "vp9": false },
                    "audio": { "aac": true, "mp3": true, "ac3": false, "eac3": false, "flac": true }
                  }
                }
                """.trimIndent()
            )
        )

        val hugeState = "{\"v\":1,\"state\":\"playing\",\"loadId\":1,\"positionMs\":0,\"durationMs\":0,\"remoteAction\":\"${"x".repeat(RokuProtocol.MAX_STATE_BYTES)}\"}"
        assertNull(RokuProtocol.parseStateReport(hugeState))
    }

    @Test
    fun ignoresOldLoadIdsAndConfirmsProgress() {
        val tracker = RokuSessionTracker()
        tracker.beginLoad(loadId = 10L, positionMs = 0L)

        val staleFinished = RokuProtocol.parseStateReport("""{"v":1,"loadId":9,"state":"finished","finished":true,"positionMs":180000,"durationMs":180000}""")!!
        assertFalse(tracker.acceptReport(staleFinished))
        val staleError = RokuProtocol.parseStateReport("""{"v":1,"loadId":9,"state":"error","positionMs":0,"durationMs":180000,"error":{"code":-1,"message":"old"}}""")!!
        assertFalse(tracker.acceptReport(staleError))
        val staleStopped = RokuProtocol.parseStateReport("""{"v":1,"loadId":9,"state":"stopped","positionMs":0,"durationMs":180000}""")!!
        assertFalse(tracker.acceptReport(staleStopped))

        val newLoadingBuffering = RokuProtocol.parseStateReport("""{"v":1,"loadId":10,"state":"buffering","finished":false,"positionMs":0,"durationMs":180000}""")!!
        assertTrue(tracker.acceptReport(newLoadingBuffering))
        assertFalse(tracker.isConfirmed())

        val currentStart = RokuProtocol.parseStateReport("""{"v":1,"loadId":10,"state":"playing","positionMs":500,"durationMs":180000}""")!!
        assertTrue(tracker.acceptReport(currentStart))
        assertFalse(tracker.isConfirmed())

        val currentAdvanced = RokuProtocol.parseStateReport("""{"v":1,"loadId":10,"state":"playing","positionMs":2500,"durationMs":180000}""")!!
        assertTrue(tracker.acceptReport(currentAdvanced))
        assertTrue(tracker.isConfirmed())
    }

    @Test
    fun encodesUdpAndNextBatchSafelyIncludingOversizedLyricsTrimming() {
        val udp = RokuProtocol.encodeConnectUdp("192.168.1.42", 49152, "0123456789abcdef0123456789abcdef")
        assertTrue(String(udp).contains("\"tipo\":\"conecta\""))

        val hugeLyrics = (1..800).map { i ->
            RokuProtocol.LyricLine(i * 1000L, i * 1000L + 900L, "Línea de prueba número $i " + "x".repeat(220))
        }
        val cmd = RokuProtocol.Command.Load(
            seq = 1L, loadId = 1L, url = "http://192.168.1.42:49152/media/a.mp4",
            streamFormat = "mp4", mimeType = "audio/mp4", kind = "cancion",
            live = false, autoplay = true, startMs = 0L, durationMs = 200_000L,
            title = "Canción", artist = "Artista",
            coverUrl = "http://192.168.1.42:49152/media/c.jpg",
            tinyCoverUrl = "http://192.168.1.42:49152/media/t.jpg",
            colors = listOf("#112233"), style = 1, sub = true,
            subtitles = emptyList(), lyrics = hugeLyrics,
        )
        val encoded = RokuProtocol.encodeNextResponse(1L, listOf(cmd))
        assertTrue(encoded.toByteArray(Charsets.UTF_8).size <= RokuProtocol.MAX_NEXT_BYTES)
        assertTrue(encoded.contains("\"type\":\"load\""))
    }
}
