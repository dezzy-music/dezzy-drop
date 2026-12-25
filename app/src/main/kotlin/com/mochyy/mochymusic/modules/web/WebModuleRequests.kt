package com.mochyy.mochymusic.modules.web

import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.modules.ModuleAccess
import java.net.URI
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

internal class WebModuleRequests(
    private val access: ModuleAccess,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun allowed(url: String): Boolean =
        !access.waitingForOutput && !access.onlyBitChord.value && serverAllowed(url, now())

    fun observe(url: String, response: HttpResponse) {
        observeRateLimit(url, response, now())
        if (response.code == 401 && response.header("WWW-Authenticate")?.let(BitChordChallenge::containsMatchIn) == true) {
            access.onlyBitChord.value = true
        }
    }

    companion object {
        private val retryAt = ConcurrentHashMap<String, Long>()
        private val BitChordChallenge = Regex("""(?:^|,)\s*BitChord(?:\s|,|$)""", RegexOption.IGNORE_CASE)

        private fun server(url: String): String? = runCatching { URI(url) }.getOrNull()?.let { address ->
            val host = address.host?.lowercase()?.trimEnd('.') ?: return null
            val port = address.port.takeIf { it != -1 } ?: if (address.scheme.equals("https", true)) 443 else 80
            "$host:$port"
        }

        fun serverAllowed(url: String, now: Long = System.currentTimeMillis()): Boolean {
            val key = server(url) ?: return false
            val until = retryAt[key] ?: return true
            if (until > now) return false
            retryAt.remove(key, until)
            return (retryAt[key] ?: 0L) <= now
        }

        fun observeRateLimit(url: String, response: HttpResponse, now: Long = System.currentTimeMillis()) {
            if (response.code != 429) return
            val key = server(url) ?: return
            val header = response.header("Retry-After")?.trim()
            val waitUntil = header?.toLongOrNull()?.takeIf { it >= 0 }?.let {
                now + it.coerceAtMost((Long.MAX_VALUE - now) / 1000) * 1000
            } ?: header?.let {
                runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
            } ?: (now + 60_000)
            retryAt.merge(key, waitUntil) { old, new -> maxOf(old, new) }
        }
    }
}
