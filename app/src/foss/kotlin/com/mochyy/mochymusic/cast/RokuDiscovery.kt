// RokuDiscovery.kt
// Borrador para integrar en Mochy-Music (com.mochyy.mochymusic.cast).

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.utils.LanHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class FoundRoku(
    val id: String,
    val name: String,
    val detail: String,
    val host: String,
    val ecpPort: Int,
    val udpPort: Int,
    val ecpAvailable: Boolean,
)

/**
 * Busca reproductores Roku en la red Wi-Fi mediante dos caminos:
 * 1) SSDP (`ST: roku:ecp`) + `GET http://IP:8060/query/device-info`
 * 2) Anuncio UDP en el puerto 47835 cuando el Roku está en modo Limitado y el canal ya está abierto.
 * Se mantiene una única entrada por dirección IP (`host`).
 */
class RokuDiscovery {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Clave por IP del Roku: evita duplicados si el anuncio UDP llega antes que SSDP
    private val rokusByIp = ConcurrentHashMap<String, FoundRoku>()
    private val describing = ConcurrentHashMap.newKeySet<String>()

    private val _found = MutableStateFlow<List<FoundRoku>>(emptyList())
    val found: StateFlow<List<FoundRoku>> = _found.asStateFlow()

    private var ssdpJob: Job? = null
    private var udpJob: Job? = null

    @Synchronized
    fun start() {
        if (ssdpJob?.isActive != true) ssdpJob = scope.launch { searchEcp() }
        if (udpJob?.isActive != true) udpJob = scope.launch { listenUdpBeacons() }
    }

    @Synchronized
    fun stop() {
        ssdpJob?.cancel()
        ssdpJob = null
        udpJob?.cancel()
        udpJob = null
        describing.clear()
    }

    @Synchronized
    fun release() {
        stop()
        scope.cancel()
    }

    private suspend fun searchEcp() {
        val search = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: roku:ecp\r\n\r\n"
            ).toByteArray(Charsets.US_ASCII)
        val socket = runCatching { DatagramSocket().apply { soTimeout = 1000 } }.getOrNull() ?: return
        try {
            val group = InetAddress.getByName("239.255.255.250")
            val buffer = ByteArray(4096)
            while (currentCoroutineContext().isActive) {
                repeat(2) { runCatching { socket.send(DatagramPacket(search, search.size, group, 1900)) } }
                val until = System.currentTimeMillis() + LISTEN_MS
                while (System.currentTimeMillis() < until) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val reply = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val location = header(reply, "LOCATION") ?: continue
                    val senderIp = packet.address?.takeIf { LanHttpClient.isPrivateLanAddress(it) }?.hostAddress ?: continue
                    if (describing.add(location)) scope.launch { describeEcp(location, senderIp) }
                }
                delay(SEARCH_GAP_MS)
            }
        } catch (e: Exception) {
            Timber.d(e, "Roku SSDP search stopped")
        } finally {
            socket.close()
        }
    }

    private fun describeEcp(location: String, senderIp: String) {
        try {
            val root = URL(location)
            val infoUrl = URL(root, "/query/device-info").toString()
            val xml = LanHttpClient.execute(
                method = "GET",
                url = infoUrl,
                connectTimeoutMs = 3000,
                readTimeoutMs = 3000,
                expectedHostIp = senderIp,
            ).use { resp ->
                if (!resp.isSuccessful) throw java.io.IOException("Roku device-info HTTP ${resp.code}")
                resp.body.string(maxBytes = RokuProtocol.MAX_DEVICE_INFO_BYTES)
            }
            val parsed = RokuProtocol.parseDeviceInfoXml(xml) ?: return
            val detail = listOfNotNull(parsed.model, parsed.uiResolution, "Roku OS ${parsed.osVersion}".takeIf { parsed.osVersion.isNotBlank() })
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .ifBlank { "Roku" }
            val port = root.port.takeIf { it in 1..65535 } ?: RokuProtocol.ROKU_ECP_PORT

            val isNew = !rokusByIp.containsKey(senderIp)
            rokusByIp.compute(senderIp) { _, _ ->
                FoundRoku(
                    id = "roku:$senderIp",
                    name = parsed.name,
                    detail = detail,
                    host = senderIp,
                    ecpPort = port,
                    udpPort = RokuProtocol.ROKU_UDP_PORT,
                    ecpAvailable = true,
                )
            }
            if (isNew) Timber.tag("DezzyCast").i("Roku found via ECP")
            publish()
        } catch (e: Exception) {
            Timber.tag("DezzyCast").d(e, "Could not query Roku device-info")
            describing.remove(location)
        }
    }

    private suspend fun listenUdpBeacons() {
        val socket = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(RokuProtocol.ROKU_UDP_PORT))
            }
        }.getOrNull() ?: return
        val probe = RokuProtocol.encodeSearchUdp()
        try {
            val bcast = InetAddress.getByName("255.255.255.255")
            val buf = ByteArray(RokuProtocol.MAX_UDP_BYTES)
            var nextProbeAt = 0L
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now >= nextProbeAt) {
                    runCatching { socket.send(DatagramPacket(probe, probe.size, bcast, RokuProtocol.ROKU_UDP_PORT)) }
                    nextProbeAt = now + SEARCH_GAP_MS
                }
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val senderIp = packet.address?.takeIf { LanHttpClient.isPrivateLanAddress(it) }?.hostAddress ?: continue
                val beacon = RokuProtocol.decodeBeaconUdp(packet.data, packet.length) ?: continue
                val detail = listOfNotNull(beacon.model, beacon.resolution, "Roku OS ${beacon.os}".takeIf { beacon.os.isNotBlank() })
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { "Roku" }

                val isNew = !rokusByIp.containsKey(senderIp)
                rokusByIp.compute(senderIp) { _, existing ->
                    FoundRoku(
                        id = existing?.id ?: "roku:$senderIp",
                        name = beacon.name.ifBlank { existing?.name ?: "Roku" },
                        detail = detail.ifBlank { existing?.detail ?: "Roku" },
                        host = senderIp,
                        ecpPort = existing?.ecpPort ?: RokuProtocol.ROKU_ECP_PORT,
                        udpPort = RokuProtocol.ROKU_UDP_PORT,
                        ecpAvailable = existing?.ecpAvailable ?: false,
                    )
                }
                if (isNew) Timber.tag("DezzyCast").i("Roku found via UDP")
                publish()
            }
        } catch (e: Exception) {
            Timber.d(e, "Roku UDP beacon listener stopped")
        } finally {
            socket.close()
        }
    }

    private fun header(reply: String, name: String): String? =
        reply.lineSequence().firstOrNull { it.startsWith("$name:", ignoreCase = true) }?.substringAfter(':')?.trim()

    private fun publish() {
        _found.value = rokusByIp.values.sortedBy { it.name.lowercase() }
    }

    private companion object {
        const val LISTEN_MS = 3000L
        const val SEARCH_GAP_MS = 7000L
    }
}
