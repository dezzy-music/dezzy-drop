// VoiceFiles.kt: where voice notes live on the phone, in cacheDir/social/voice/ (the system may clear it; a played note is just downloaded again).
// A received note is downloaded, checked against its hash, decrypted and kept as <message id>.m4a. Call these on IO.

package com.mochyy.mochymusic.social

import android.content.Context
import java.io.File

internal object VoiceFiles {
    /** 2 minutes of 32 kbps audio is about 480 KB; this is a generous ceiling, so a hostile link cannot fill the phone. */
    private const val MAX_CIPHER_BYTES = 2_000_000
    private val safeId = Regex("[A-Za-z0-9-]{1,80}")

    private fun dir(context: Context) = File(context.cacheDir, "social/voice").also { it.mkdirs() }

    /** The decrypted audio of message [id] (may not exist yet). */
    fun audio(context: Context, id: String): File? = id.takeIf { safeId.matches(it) }?.let { File(dir(context), "$it.m4a") }

    /** The encrypted copy of a note that is waiting to be uploaded. */
    fun pending(context: Context, id: String): File? = id.takeIf { safeId.matches(it) }?.let { File(dir(context), "$it.enc") }

    /** A new empty file for a recording. */
    fun newRecording(context: Context): File = File(dir(context), "rec-${System.currentTimeMillis()}.m4a")

    /** The audio of a received (or my own) note: the saved copy, or downloaded, checked and decrypted. Null when anything fails. */
    fun ensure(context: Context, id: String, voice: ChatVoice): File? {
        val file = audio(context, id) ?: return null
        if (file.isFile && file.length() > 0) return file
        val cipher = SocialMedia.download(voice.url, MAX_CIPHER_BYTES) ?: return null
        val plain = VoiceCrypto.open(cipher, voice.key, voice.nonce, voice.hash) ?: return null
        return runCatching { file.also { it.writeBytes(plain) } }.getOrNull()
    }

    /** Gives a file its final name (the id of the message, which is only known once the note is uploaded). */
    fun rename(context: Context, fromId: String, toId: String) {
        val from = audio(context, fromId) ?: return
        val to = audio(context, toId) ?: return
        if (from.isFile && !from.renameTo(to)) runCatching { from.copyTo(to, overwrite = true); from.delete() }
    }

    fun delete(context: Context, id: String) {
        audio(context, id)?.delete()
        pending(context, id)?.delete()
    }
}
