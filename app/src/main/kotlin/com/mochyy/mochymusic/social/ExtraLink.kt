// ExtraLink.kt: the link that goes in a normal (encrypted) chat message when someone sends a time capsule or a hidden dedication.
// The capsule itself is encrypted on the phone (AES-256-GCM, VoiceCrypto) and uploaded to the same Blossom servers voice notes use;
// the chat message only carries where it is and the key, so it stays tiny and the chat's own encryption (NIP-17) protects the key.

package com.mochyy.mochymusic.social

import android.net.Uri

class ExtraLink(val url: String, val key: String, val nonce: String, val hash: String, val kind: String, val openAt: Long) {
    fun text(): String =
        "dezzy://extra?k=$kind&t=$openAt&u=${Uri.encode(url)}&x=$key&n=$nonce&h=$hash"

    companion object {
        const val MAX_CIPHER_BYTES = 2_000_000
        const val KIND_CAPSULE = "c"
        const val KIND_DEDICATION = "d"
        private val pattern = Regex("dezzy://extra\\?\\S+")
        private val hex64 = Regex("[0-9a-f]{64}")
        private val hex24 = Regex("[0-9a-f]{24}")

        /** The link inside a chat message text, or null when there is none or it looks wrong. */
        fun find(text: String): ExtraLink? {
            val raw = pattern.find(text)?.value ?: return null
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
            val url = uri.getQueryParameter("u") ?: return null
            val key = uri.getQueryParameter("x") ?: return null
            val nonce = uri.getQueryParameter("n") ?: return null
            val hash = uri.getQueryParameter("h") ?: return null
            val kind = uri.getQueryParameter("k") ?: return null
            if (!url.startsWith("https://") || url.length > 500) return null
            if (!hex64.matches(key) || !hex64.matches(hash) || !hex24.matches(nonce)) return null
            if (kind != KIND_CAPSULE && kind != KIND_DEDICATION) return null
            return ExtraLink(url, key, nonce, hash, kind, uri.getQueryParameter("t")?.toLongOrNull() ?: 0L)
        }
    }
}
