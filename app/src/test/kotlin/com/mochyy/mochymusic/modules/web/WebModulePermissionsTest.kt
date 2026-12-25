package com.mochyy.mochymusic.modules.web

import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.modules.LosslessOutput
import com.mochyy.mochymusic.modules.ModuleAccess
import com.mochyy.mochymusic.modules.ModulePermissions
import com.mochyy.mochymusic.modules.ModuleUpdates
import com.mochyy.mochymusic.modules.launchOrderedLookups
import com.mochyy.mochymusic.modules.permitsSavingAudio
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WebModulePermissionsTest {
    @Test
    fun readsFlagsAndIgnoresInvalidValues() {
        for (value in listOf("1", "true", "\"1\"", "\"true\"")) {
            assertEquals(ModulePermissions(true, true), ModulePermissions.from(manifest("\"allowDownloads\":$value,\"checkValidLossless\":$value")))
        }
        for (value in listOf("0", "false", "\"0\"", "\"false\"")) {
            assertEquals(ModulePermissions(false, false), ModulePermissions.from(manifest("\"allowDownloads\":$value,\"checkValidLossless\":$value")))
        }
        for (value in listOf("23", "0.0", "\"yes\"", "{}", "[]", "null")) {
            assertEquals(ModulePermissions(), ModulePermissions.from(manifest("\"allowDownloads\":$value,\"checkValidLossless\":$value")))
        }
        assertEquals(ModulePermissions(), ModulePermissions.from(manifest()))
    }

    @Test
    fun downloadSkipsBeforeSearchButPlaybackWorks() = runBlocking(Dispatchers.IO) {
        FakeServer().use { first ->
            FakeServer().use { second ->
                val listeningOnly = first.module("\"allowDownloads\":0")
                val fallback = second.module()
                val chosen = listOf(listeningOnly, fallback).filter { it.permitsSavingAudio() }
                    .first { it.resolve(song, emptyMap()) is ResolveResult.Found }
                assertEquals(fallback, chosen)
                assertEquals(0, first.total())
                assertEquals(2, second.total())
                assertTrue(listeningOnly.resolve(song, emptyMap()) is ResolveResult.Found)
                assertEquals(2, first.total())
            }
        }
    }

    @Test
    fun blockedOutputsSendNothingForEveryModuleOperation() = runBlocking(Dispatchers.IO) {
        val blocked = listOf(
            LosslessOutput(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "SBC"),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "LDAC", needsPermission = true),
            LosslessOutput(AudioDeviceInfo.TYPE_USB_HEADSET, casting = true),
        )
        for (output in blocked) {
            FakeServer().use { server ->
                val module = server.module("\"checkValidLossless\":1", output = { output })
                assertEquals(ResolveResult.Unavailable(ModuleAccess.OutputBlocked), module.resolve(song, emptyMap()))
                assertEquals(ResolveResult.Unavailable(ModuleAccess.OutputBlocked), module.diagnose(song, emptyMap()) {})
                assertFalse(module.permitsSavingAudio())
                assertNull(module.lyrics(song))
                assertNull(module.metadata(song))
                assertNull(module.section("radio", "search", emptyMap()))
                assertTrue(module.verifyAccount() is AccountState.Expired)
                val unusedPrefs = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
                    error("Blocked updates should never read preferences (${method.name})")
                } as SharedPreferences
                val client = OkHttpClient()
                ModuleUpdates(unusedPrefs, client) { client }.check(module.info.id, "1", true, false, module)
                assertEquals(0, server.total())
                assertNull(server.storage.get("unreachable"))
                assertTrue(module.accountState() is AccountState.SignedIn)
            }
        }
    }

    @Test
    fun supportedOutputsCanUseTheModuleAndSpeakerDoesNotRecordAMiss() = runBlocking(Dispatchers.IO) {
        val supported = listOf(
            LosslessOutput(AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            LosslessOutput(AudioDeviceInfo.TYPE_USB_DEVICE),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "LDAC"),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "LHDC V5"),
            LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "aptX Lossless"),
            LosslessOutput(AudioDeviceInfo.TYPE_HDMI_EARC),
            LosslessOutput(AudioDeviceInfo.TYPE_DOCK),
        )
        for (output in supported) {
            FakeServer().use { server ->
                var routed = LosslessOutput(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                val module = server.module("\"checkValidLossless\":1", output = { routed })
                assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Unavailable)
                assertEquals(0, server.total())
                routed = output
                assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Found)
                assertTrue(module.permitsSavingAudio())
                assertNotNull(module.lyrics(song))
                assertNotNull(module.metadata(song))
                assertNotNull(module.section("radio", "search", emptyMap()))
                assertTrue(module.verifyAccount() is AccountState.SignedIn)
                assertEquals(6, server.total())
            }
        }
        for (codec in listOf("SBC", "AAC", "aptX", "aptX HD", "aptX Adaptive", "LC3")) {
            assertFalse(codec, LosslessOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, codec).qualifies)
        }
    }

    @Test
    fun distinguishesMissingBrokenAndBitChordOnly() = runBlocking(Dispatchers.IO) {
        for (code in listOf(404, 500, 401)) {
            FakeServer().use { server ->
                server.streamStatus = code
                if (code == 401) server.streamHeaders = mapOf("WWW-Authenticate" to "BitChord")
                val module = server.module()
                val result = module.resolve(song, emptyMap())
                when (code) {
                    404 -> assertTrue(result is ResolveResult.NotFound)
                    500 -> assertTrue(result is ResolveResult.Unavailable)
                    401 -> {
                        assertEquals(ResolveResult.Unavailable("Este módulo solo funciona en BitChord"), result)
                        assertTrue(module.access.onlyBitChord.value)
                        assertNull(module.lyrics(song))
                    }
                }
                assertEquals(2, server.total())
                assertNull(server.storage.get("unreachable"))
            }
        }
    }

    @Test
    fun retryAfterSecondsDateAndMissingHeader() = runBlocking(Dispatchers.IO) {
        val start = 1_800_000_000_000L
        val date = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(
            java.time.Instant.ofEpochMilli(start + 30_000).atZone(java.time.ZoneOffset.UTC),
        )
        for ((header, wait) in listOf("10" to 10_000L, date to 30_000L, null to 60_000L)) {
            FakeServer().use { server ->
                var now = start
                val module = server.module(now = { now })
                server.streamStatus = 429
                server.streamHeaders = header?.let { mapOf("Retry-After" to it) }.orEmpty()
                assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Unavailable)
                assertEquals(2, server.total())
                now += wait - 1
                assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Unavailable)
                assertNull(module.lyrics(song))
                assertNull(module.section("radio", "search", emptyMap()))
                assertTrue(module.verifyAccount() is AccountState.Expired)
                assertEquals(2, server.total())
                now++
                server.streamStatus = 200
                assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Found)
                assertEquals(3, server.total())
            }
        }
    }

    @Test
    fun defaultModuleReusesStreamOnlyForSameQualityAndDiscardsABadUrl() = runBlocking(Dispatchers.IO) {
        FakeServer().use { server ->
            var now = 1_800_000_000_000L
            val module = server.module(now = { now })
            assertTrue(module.permitsSavingAudio())
            val first = module.resolve(song, emptyMap()) as ResolveResult.Found
            assertEquals(first, module.resolve(song, emptyMap()))
            assertEquals(1, server.count("/search"))
            assertEquals(1, server.count("/stream/track"))
            assertTrue(module.resolve(song, mapOf("quality" to "high")) is ResolveResult.Found)
            assertEquals(2, server.count("/stream/track"))
            module.invalidateStream(first.stream.url)
            assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Found)
            assertEquals(3, server.count("/stream/track"))
            now += 300_000
            assertTrue(module.resolve(song, emptyMap()) is ResolveResult.Found)
            assertEquals(4, server.count("/stream/track"))
        }
    }

    @Test
    fun currentParallelLookupsMakeTwoExtraRequestsWhenTheFirstProviderWins() = runBlocking(Dispatchers.IO) {
        val secondStream = CountDownLatch(1)
        FakeServer { path ->
            if (path == "/search") check(secondStream.await(5, TimeUnit.SECONDS))
        }.use { first ->
            FakeServer { path ->
                if (path == "/stream/track") secondStream.countDown()
            }.use { second ->
                val modules = mapOf("first" to first.module(), "second" to second.module())
                val asked = launchOrderedLookups(modules.keys.toList()) { id ->
                    suspend { modules.getValue(id).resolve(song, emptyMap()) }
                }
                try {
                    assertTrue(asked.getValue("first").await() is ResolveResult.Found)
                    assertEquals(1, second.count("/search"))
                    assertEquals(1, second.count("/stream/track"))
                } finally {
                    asked.values.forEach { it.cancel() }
                }
            }
        }
    }

    private class FakeServer(private val onRequest: (String) -> Unit = {}) : AutoCloseable {
        private val hits = ConcurrentHashMap<String, Int>()
        @Volatile var streamStatus = 200
        @Volatile var streamHeaders = emptyMap<String, String>()
        private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply {
            createContext("/") { request ->
                val path = request.requestURI.path
                hits.merge(path, 1, Int::plus)
                onRequest(path)
                val body = when (path) {
                    "/search" -> """{"tracks":[{"id":"track","title":"Midnight","artist":"Example","duration":180}]}"""
                    "/stream/track" -> """{"url":"https://media.example/audio.flac","codec":"FLAC"}"""
                    "/lyrics" -> """{"lyrics":"Example lyrics"}"""
                    "/metadata" -> """{"album":"Example album"}"""
                    else -> """{"id":"test.module"}"""
                }.toByteArray()
                if (path == "/stream/track") streamHeaders.forEach { (name, value) -> request.responseHeaders.add(name, value) }
                request.sendResponseHeaders(if (path == "/stream/track") streamStatus else 200, body.size.toLong())
                request.responseBody.use { it.write(body) }
            }
            start()
        }
        private val values = ConcurrentHashMap<String, String>()
        val storage = object : ModuleStorage {
            override fun get(key: String) = values[key]
            override fun set(key: String, value: String?) {
                if (value == null) values.remove(key) else values[key] = value
            }
        }
        private val host = object : ModuleHost {
            override val storage: ModuleStorage get() = this@FakeServer.storage
            override val folder = File(".")
            override fun log(message: String) = Unit
            override fun http(request: HttpRequest): HttpResponse {
                val connection = URI(request.url).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 5_000
                connection.readTimeout = 6_000
                request.headers.forEach(connection::setRequestProperty)
                return try {
                    val code = connection.responseCode
                    val body = (if (code >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
                    val headers = connection.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.joinToString(", ") }
                    HttpResponse(code, body, headers)
                } finally {
                    connection.disconnect()
                }
            }
        }
        fun module(flags: String = "", output: () -> LosslessOutput = { LosslessOutput() }, now: () -> Long = System::currentTimeMillis) =
            WebModule(
                "http://127.0.0.1:${server.address.port}", manifest(flags),
                { if (it == R.string.module_only_bitchord) "Este módulo solo funciona en BitChord" else it.toString() },
                output = output, now = now,
            ).apply { attach(host) }

        fun count(path: String) = hits[path] ?: 0
        fun total() = hits.values.sum()
        override fun close() = server.stop(0)
    }

    private companion object {
        val song = TrackQuery("Midnight", listOf("Example"), durationMs = 180_000)

        fun manifest(flags: String = "") = requireNotNull(WebModuleManifest.parse(
            """{"id":"test.module","name":"Test","resources":["search","stream","lyrics","metadata","radio"]${if (flags.isEmpty()) "" else ",$flags"}}""",
        ))
    }
}
