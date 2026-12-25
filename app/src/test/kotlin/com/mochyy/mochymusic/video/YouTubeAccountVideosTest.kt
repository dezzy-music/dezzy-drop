package com.mochyy.mochymusic.video

import com.mochyy.mochymusic.video.data.local.StreamClient
import com.mochyy.mochymusic.video.innertube.VideoAccountSession
import com.mochyy.mochymusic.video.innertube.WebClients
import com.mochyy.mochymusic.video.innertube.YouTube
import com.mochyy.mochymusic.video.innertube.YouTubeAccountCredentials
import com.mochyy.mochymusic.video.innertube.YouTubeAuthGuardInterceptor
import com.mochyy.mochymusic.video.innertube.YouTubeWebAuth
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import com.mochyy.mochymusic.video.innertube.models.YouTubeLocale
import com.mochyy.mochymusic.video.player.error.PlayerDiagnostics
import com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor
import com.mochyy.mochymusic.video.player.stream.PlayabilityVerdict
import com.mochyy.mochymusic.video.player.stream.PlaybackBlock
import com.mochyy.mochymusic.video.player.stream.RefusalKind
import com.mochyy.mochymusic.video.player.stream.StreamClientChoice
import com.mochyy.mochymusic.video.utils.potoken.WebPoTokenSession
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class YouTubeAccountVideosTest {
    private lateinit var server: HttpServer
    private lateinit var originalWebClients: WebClients
    private var baseUrl: String = ""

    private data class RecordedRequest(
        val path: String,
        val headers: Map<String, List<String>>,
        val body: String,
    )

    private val recordedRequests = CopyOnWriteArrayList<RecordedRequest>()
    private val playerWebResponses = CopyOnWriteArrayList<Pair<Int, String>>()
    private val anonymousPlayerStatus = AtomicInteger(200)
    private var anonymousPlayabilityStatus: String = "OK"
    private var anonymousPlayabilityReason: String = ""
    private var anonymousIncludeFormats: Boolean = true

    @Before
    fun setUp() {
        PlayerDiagnostics.clear()
        recordedRequests.clear()
        playerWebResponses.clear()
        anonymousPlayerStatus.set(200)
        anonymousPlayabilityStatus = "OK"
        anonymousPlayabilityReason = ""
        anonymousIncludeFormats = true

        StreamClientChoice.set(StreamClient.AUTOMATIC)
        VideoAccountSession.setEnabled(true)
        VideoAccountSession.clear()
        InnerTubeVideoStreamExtractor.clearAccountSession()
        originalWebClients = YouTube.webClients
        YouTube.webClients = WebClients { _, _ -> "" }

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/youtubei/v1/player") { ex ->
            val reqBody = ex.requestBody.bufferedReader().readText()
            val hdrs = ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.toList() }
            recordedRequests += RecordedRequest("/youtubei/v1/player", hdrs, reqBody)

            val clientNameHeader = hdrs["x-youtube-client-name"]?.firstOrNull()
            val isWebPlayerCall = hdrs.containsKey("origin") || hdrs.containsKey("cookie") || clientNameHeader == "1" || clientNameHeader == "2"

            val (code, json) =
                if (isWebPlayerCall && playerWebResponses.isNotEmpty()) {
                    playerWebResponses.removeAt(0)
                } else {
                    anonymousPlayerStatus.get() to
                        buildPlayerJson(
                            status = anonymousPlayabilityStatus,
                            reason = anonymousPlayabilityReason,
                            includeFormats = anonymousIncludeFormats,
                            mediaBaseUrl = "$baseUrl/media",
                        )
                }
            val bytes = json.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/trusted-redirect") { ex ->
            val target = "$baseUrl/external-target"
            ex.responseHeaders.add("Location", target)
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/external-target") { ex ->
            val hdrs = ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.toList() }
            recordedRequests += RecordedRequest("/external-target", hdrs, "")
            val bytes = "ok".toByteArray()
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
        YouTube.setPlayerWebTestEndpoint(
            url = "$baseUrl/youtubei/v1/player",
            trustedTarget = { url -> url.host == "127.0.0.1" },
            playerApiBaseUrl = "$baseUrl/youtubei/v1/",
        )
    }

    @After
    fun tearDown() {
        YouTube.resetPlayerWebTestEndpoint()
        YouTube.webClients = originalWebClients
        VideoAccountSession.clear()
        VideoAccountSession.setEnabled(true)
        InnerTubeVideoStreamExtractor.clearAccountSession()
        server.stop(0)
    }

    @Test
    fun `buildAuthHeaders computes SAPISIDHASH and defaults AuthUser to 0`() {
        val creds =
            YouTubeAccountCredentials(
                cookie = "PREF=f6=400; __Secure-3PAPISID=secret3p; SAPISID=sapisid_test_value",
                authUser = null,
                pageId = "108899",
            )
        val headers = YouTubeWebAuth.buildAuthHeaders(creds, nowEpochSeconds = 1_700_000_000L)
        assertTrue(headers["Authorization"].orEmpty().startsWith("SAPISIDHASH 1700000000_"))
        assertEquals(creds.cookie, headers["Cookie"])
        assertEquals("0", headers["X-Goog-AuthUser"])
        assertEquals("108899", headers["X-Goog-PageId"])
    }

    @Test
    fun `trusted auth target requires https and youtube dot com host and strips on redirect`() {
        assertTrue(YouTubeWebAuth.isTrustedYouTubeAuthUrl("https://www.youtube.com/youtubei/v1/player"))
        assertTrue(YouTubeWebAuth.isTrustedYouTubeAuthUrl("https://m.youtube.com/?app=m"))
        assertFalse(YouTubeWebAuth.isTrustedYouTubeAuthUrl("http://www.youtube.com/youtubei/v1/player"))
        assertFalse(YouTubeWebAuth.isTrustedYouTubeAuthUrl("https://youtube.com.evil.com/player"))
        assertFalse(YouTubeWebAuth.isTrustedYouTubeAuthUrl("https://youtubei.googleapis.com/youtubei/v1/player"))

        val client =
            OkHttpClient
                .Builder()
                .addNetworkInterceptor(
                    YouTubeAuthGuardInterceptor {
                        { url -> url.encodedPath.startsWith("/trusted-redirect") }
                    },
                ).build()
        val req =
            Request
                .Builder()
                .url("$baseUrl/trusted-redirect".toHttpUrl())
                .header("Cookie", "SAPISID=should_not_leak")
                .header("Authorization", "SAPISIDHASH 123_abc")
                .header("X-Goog-AuthUser", "1")
                .header("X-Goog-PageId", "999")
                .build()
        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        val externalReq = recordedRequests.single { it.path == "/external-target" }
        assertFalse(externalReq.headers.containsKey("cookie"))
        assertFalse(externalReq.headers.containsKey("authorization"))
        assertFalse(externalReq.headers.containsKey("x-goog-authuser"))
        assertFalse(externalReq.headers.containsKey("x-goog-pageid"))
    }

    @Test
    fun `client loginSupported allows WEB and MWEB only for web player`() {
        assertTrue(YouTubeClient.WEB.loginSupported)
        assertTrue(YouTubeClient.MWEB.loginSupported)
        assertFalse(YouTubeClient.ANDROID.loginSupported)
        assertFalse(YouTubeClient.MOBILE.loginSupported)
        assertFalse(YouTubeClient.VISIONOS.loginSupported)
        assertFalse(YouTubeClient.TV_TIZEN.loginSupported)
    }

    @Test
    fun `playerWeb sends credentials only when account provided and never for non-login client`() =
        runBlocking {
            val creds =
                YouTubeAccountCredentials(
                    cookie = "SAPISID=my_secret_cookie",
                    visitorData = "ACCT_VISITOR",
                    dataSyncId = "12345||67890",
                    authUser = "2",
                    pageId = "12345",
                )
            playerWebResponses += 200 to buildPlayerJson("OK", "", true, "$baseUrl/media")
            playerWebResponses += 200 to buildPlayerJson("OK", "", true, "$baseUrl/media")

            YouTube.playerWeb(
                videoId = "vid_auth_ok",
                signatureTimestamp = null,
                poToken = null,
                visitorData = creds.visitorData,
                locale = YouTubeLocale.EXTRACTION,
                cpn = "cpn1",
                client = YouTubeClient.WEB,
                account = creds,
            )
            YouTube.playerWeb(
                videoId = "vid_no_login_client",
                signatureTimestamp = null,
                poToken = null,
                visitorData = "ANON_VIS",
                locale = YouTubeLocale.EXTRACTION,
                cpn = "cpn2",
                client = YouTubeClient.ANDROID,
                account = creds,
            )

            assertEquals(2, recordedRequests.size)
            val webReq = recordedRequests[0]
            assertTrue(webReq.headers["cookie"]?.firstOrNull()?.contains("SAPISID=my_secret_cookie") == true)
            assertTrue(webReq.headers["authorization"]?.firstOrNull()?.startsWith("SAPISIDHASH ") == true)
            assertEquals("2", webReq.headers["x-goog-authuser"]?.firstOrNull())
            assertEquals("12345", webReq.headers["x-goog-pageid"]?.firstOrNull())
            assertTrue(webReq.body.contains("12345||67890"))

            val androidReq = recordedRequests[1]
            assertFalse(androidReq.headers.containsKey("cookie"))
            assertFalse(androidReq.headers.containsKey("authorization"))
            assertFalse(androidReq.headers.containsKey("x-goog-authuser"))
            assertFalse(androidReq.body.contains("12345||67890"))
        }

    @Test
    fun `normal public video stays anonymous even when account is signed in`() =
        runBlocking {
            VideoAccountSession.updateCredentials(
                cookie = "SAPISID=do_not_send_on_public",
                visitorData = "ACCT_VISITOR_ID",
                dataSyncId = "SYNC_ID",
            )
            anonymousPlayabilityStatus = "OK"
            anonymousIncludeFormats = true

            val result = InnerTubeVideoStreamExtractor.extract("pub_vid_01")
            assertNotNull(result)
            assertFalse(InnerTubeVideoStreamExtractor.attemptedWithAccount("pub_vid_01"))
            assertTrue(recordedRequests.isNotEmpty())
            recordedRequests.forEach { req ->
                assertFalse("Cookie leaked on public video", req.headers.containsKey("cookie"))
                assertFalse("Authorization leaked on public video", req.headers.containsKey("authorization"))
                assertFalse("Account dataSyncId leaked", req.body.contains("SYNC_ID"))
            }
        }

    @Test
    fun `age restricted video falls back to account once and preserves anonymous visitor identity`() =
        runBlocking {
            val anonGenBefore = WebPoTokenSession.identityGeneration
            VideoAccountSession.updateCredentials(
                cookie = "SAPISID=age_cookie_secret",
                visitorData = "ACCOUNT_VISITOR_ONLY",
                dataSyncId = "brand_page_99",
                authUser = "1",
                pageId = "brand_page_99",
            )
            anonymousPlayabilityStatus = "LOGIN_REQUIRED"
            anonymousPlayabilityReason = "Sign in to confirm your age"
            anonymousIncludeFormats = false
            playerWebResponses += 200 to buildPlayerJson("OK", "", true, "$baseUrl/media")

            val result = InnerTubeVideoStreamExtractor.extract("age_vid_01")
            assertNotNull(result)
            assertEquals(YouTubeClient.WEB.clientName, result?.usedClient?.clientName)
            assertTrue(InnerTubeVideoStreamExtractor.attemptedWithAccount("age_vid_01"))
            assertEquals(anonGenBefore, WebPoTokenSession.identityGeneration)

            val authedReqs = recordedRequests.filter { it.headers.containsKey("cookie") }
            assertEquals(1, authedReqs.size)
            assertTrue(authedReqs.single().headers["x-goog-visitor-id"]?.firstOrNull() == "ACCOUNT_VISITOR_ONLY")

            // Diagnostics must not expose secret cookie, auth token, or dataSyncId.
            val reportText = PlayerDiagnostics.logEntriesForTest()
            assertFalse(reportText.contains("age_cookie_secret"))
            assertFalse(reportText.contains("brand_page_99"))
            assertTrue(reportText.contains("cuenta=sí"))
        }

    @Test
    fun `age restricted video without account fails without authenticated request`() =
        runBlocking {
            VideoAccountSession.clear()
            anonymousPlayabilityStatus = "LOGIN_REQUIRED"
            anonymousPlayabilityReason = "Sign in to confirm your age"
            anonymousIncludeFormats = false

            val result = InnerTubeVideoStreamExtractor.extract("no_acct_vid")
            assertNull(result)
            assertFalse(InnerTubeVideoStreamExtractor.attemptedWithAccount("no_acct_vid"))
            assertEquals(PlaybackBlock.LOGIN_REQUIRED, InnerTubeVideoStreamExtractor.blockOf("no_acct_vid"))
            assertEquals(RefusalKind.AGE_RESTRICTED, InnerTubeVideoStreamExtractor.refusalOf("no_acct_vid")?.kind)
            assertTrue(recordedRequests.none { it.headers.containsKey("cookie") })
        }

    @Test
    fun `disabled toggle suppresses account attempt even with saved credentials`() =
        runBlocking {
            VideoAccountSession.updateCredentials(
                cookie = "SAPISID=secret_when_disabled",
                visitorData = "VIS_1",
            )
            VideoAccountSession.setEnabled(false)
            anonymousPlayabilityStatus = "LOGIN_REQUIRED"
            anonymousPlayabilityReason = "Sign in to confirm your age"
            anonymousIncludeFormats = false

            val result = InnerTubeVideoStreamExtractor.extract("toggle_off_vid")
            assertNull(result)
            assertFalse(InnerTubeVideoStreamExtractor.attemptedWithAccount("toggle_off_vid"))
            assertTrue(recordedRequests.none { it.headers.containsKey("cookie") })
        }

    @Test
    fun `members or rejected video with valid account tries once without looping`() =
        runBlocking {
            VideoAccountSession.updateCredentials(
                cookie = "SAPISID=valid_non_member",
                visitorData = "VIS_MEMBER",
            )
            anonymousPlayabilityStatus = "UNPLAYABLE"
            anonymousPlayabilityReason = "Join this channel to get access to members-only content"
            anonymousIncludeFormats = false
            playerWebResponses += 200 to buildPlayerJson("UNPLAYABLE", "Join this channel to get access to members-only content", false, "$baseUrl/media")

            val result = InnerTubeVideoStreamExtractor.extract("member_vid_01")
            assertNull(result)
            assertTrue(InnerTubeVideoStreamExtractor.attemptedWithAccount("member_vid_01"))
            assertTrue(VideoAccountSession.hasCredentials())
            assertEquals(1, recordedRequests.count { it.headers.containsKey("cookie") })
        }

    @Test
    fun `expired cookie HTTP 401 marks SESSION_EXPIRED without deleting saved account or looping`() =
        runBlocking {
            VideoAccountSession.updateCredentials(
                cookie = "SAPISID=expired_cookie_value",
                visitorData = "VIS_EXP",
            )
            anonymousPlayabilityStatus = "LOGIN_REQUIRED"
            anonymousPlayabilityReason = "Sign in to confirm your age"
            anonymousIncludeFormats = false
            playerWebResponses += 401 to """{"error":{"code":401,"message":"Unauthorized"}}"""

            val result = InnerTubeVideoStreamExtractor.extract("expired_vid_01")
            assertNull(result)
            assertEquals(PlaybackBlock.SESSION_EXPIRED, InnerTubeVideoStreamExtractor.blockOf("expired_vid_01"))
            assertFalse(PlayabilityVerdict.isLasting(isGone = false, block = PlaybackBlock.SESSION_EXPIRED))
            assertTrue("Account must remain saved until user re-signs in", VideoAccountSession.hasCredentials())
            assertEquals(1, recordedRequests.count { it.headers.containsKey("cookie") })
        }

    @Test
    fun `account generation change invalidates combined identity and clears account session state`() {
        val gen1 = InnerTubeVideoStreamExtractor.combinedIdentityGeneration()
        VideoAccountSession.updateCredentials(cookie = "SAPISID=acct_a")
        val gen2 = InnerTubeVideoStreamExtractor.combinedIdentityGeneration()
        assertTrue(gen2 != gen1)
        VideoAccountSession.setEnabled(false)
        val gen3 = InnerTubeVideoStreamExtractor.combinedIdentityGeneration()
        assertTrue(gen3 != gen2)
    }

    private fun buildPlayerJson(
        status: String,
        reason: String,
        includeFormats: Boolean,
        mediaBaseUrl: String,
    ): String {
        val streamingSection =
            if (includeFormats) {
                """
                "streamingData": {
                  "expiresInSeconds": "21540",
                  "adaptiveFormats": [
                    {
                      "itag": 137,
                      "url": "$mediaBaseUrl/video.mp4",
                      "mimeType": "video/mp4; codecs=\"avc1.640028\"",
                      "bitrate": 2500000,
                      "width": 1920,
                      "height": 1080,
                      "quality": "hd1080",
                      "fps": 30,
                      "contentLength": "123456"
                    },
                    {
                      "itag": 140,
                      "url": "$mediaBaseUrl/audio.m4a",
                      "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                      "bitrate": 128000,
                      "quality": "tiny",
                      "contentLength": "12345"
                    }
                  ]
                },
                """.trimIndent()
            } else {
                ""
            }
        return """
            {
              "responseContext": { "visitorData": "RESP_VISITOR" },
              "playabilityStatus": {
                "status": "$status",
                "reason": "$reason"
              },
              $streamingSection
              "videoDetails": {
                "videoId": "test_vid",
                "title": "Test Video",
                "lengthSeconds": "120",
                "channelId": "UC_TEST",
                "author": "Test Author"
              }
            }
            """.trimIndent()
    }
}
