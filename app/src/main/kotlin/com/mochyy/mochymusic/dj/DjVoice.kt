// Ported from OpenTune (DJ)
/*
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.dj

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.constants.DjGeminiKeyKey
import com.mochyy.mochymusic.constants.DjStyleKey
import com.mochyy.mochymusic.constants.DjTtsApiKeyKey
import com.mochyy.mochymusic.constants.DjTtsProviderKey
import com.mochyy.mochymusic.constants.DjVoiceKey
import com.mochyy.mochymusic.constants.DjVoiceNameKey
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

/**
 * Voz del DJ con la clave de cada usuario (Ajustes › DJ). Mochy no lleva ninguna clave de pago
 * dentro: sin clave, el DJ no habla (sin voz).
 *
 * La clave se guarda cifrada (SecretPreferences) y sólo
 * se envía al proveedor elegido.
 */
object DjVoice {
    const val FREE = "free"
    const val ELEVENLABS = "elevenlabs"
    const val OPENAI = "openai"

    /** Sarah: cálida y multilingüe, la que usaba el DJ hasta ahora. */
    const val ELEVENLABS_DEFAULT = "EXAVITQu4vr4xnSDxMaL"
    const val OPENAI_DEFAULT = "nova"

    data class Voice(val id: String, val name: String, val description: String, val previewUrl: String? = null)

    /** Resultado de comprobar una clave. `remaining`: caracteres que le quedan este mes, si se sabe. */
    data class KeyCheck(
        val ok: Boolean,
        val message: String,
        val voices: List<Voice> = emptyList(),
        val remaining: Int? = null,
    )

    val OPENAI_VOICES: List<Voice> get() = listOf(
        Voice("nova", "Nova", appText(R.string.txt_warm_and_clear)),
        Voice("coral", "Coral", appText(R.string.txt_cheerful)),
        Voice("shimmer", "Shimmer", appText(R.string.stage_walls_soft)),
        Voice("sage", "Sage", appText(R.string.dj_dial_calm)),
        Voice("alloy", "Alloy", appText(R.string.firma_theme_seed_neutral)),
        Voice("ash", "Ash", appText(R.string.txt_friendly)),
        Voice("echo", "Echo", appText(R.string.eqx_preset_deep)),
        Voice("onyx", "Onyx", appText(R.string.txt_deep_announcer)),
        Voice("fable", "Fable", appText(R.string.txt_storyteller)),
    )

    /** Dónde se saca la clave de cada proveedor. */
    fun keyUrl(provider: String): String = when (provider) {
        OPENAI -> "https://platform.openai.com/api-keys"
        else -> "https://elevenlabs.io/app/settings/api-keys"
    }

    fun providerName(provider: String): String = when (provider) {
        ELEVENLABS -> "ElevenLabs"
        OPENAI -> "OpenAI"
        else -> appText(R.string.txt_no_voice_2)
    }

    fun defaultVoice(provider: String): String = when (provider) {
        OPENAI -> OPENAI_DEFAULT
        else -> ELEVENLABS_DEFAULT
    }

    /** La voz guardada, si vale para el proveedor; si no, la predeterminada de ese proveedor. */
    fun voiceFor(provider: String, saved: String?): String {
        val v = saved?.trim().orEmpty()
        return when (provider) {
            OPENAI -> v.takeIf { id -> OPENAI_VOICES.any { it.id == id } } ?: OPENAI_DEFAULT
            ELEVENLABS -> v.takeIf { Regex("^[A-Za-z0-9]{16,40}$").matches(it) && OPENAI_VOICES.none { o -> o.id == it } }
                ?: ELEVENLABS_DEFAULT
            else -> v
        }
    }

    private suspend fun <T> readPref(context: Context, key: Preferences.Key<T>, default: T): T =
        context.dataStore.data.first()[key] ?: default

    // the settings store seals both keys on disk (SecretPreferences); sealing twice made them unreadable
    private fun sealKey(plain: String): String = plain.trim()

    private fun openKey(stored: String): String = stored.trim()

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /* ── Guardado ── */

    suspend fun provider(context: Context): String =
        readPref(context, DjTtsProviderKey, FREE)

    suspend fun apiKey(context: Context): String {
        val stored = readPref(context, DjTtsApiKeyKey, "")
        if (stored.isBlank()) return ""
        return openKey(stored)
    }

    /** Guarda proveedor, clave y voz de una vez (lo que deja el asistente). */
    suspend fun save(context: Context, provider: String, key: String, voice: String, voiceName: String) {
        val enc = if (provider == FREE || key.isBlank()) "" else sealKey(key)
        context.dataStore.edit {
            it[DjTtsProviderKey] = provider
            it[DjTtsApiKeyKey] = enc
            it[DjVoiceKey] = voice
            it[DjVoiceNameKey] = voiceName
        }
    }

    /** El DJ solo se abre con las dos claves puestas: la de Gemini y una de voz. */
    suspend fun hasAllKeys(context: Context): Boolean =
        geminiKey(context).isNotBlank() && provider(context) != FREE && apiKey(context).isNotBlank()

    /** Borra la clave y queda sin voz. */
    suspend fun forget(context: Context) {
        context.dataStore.edit {
            it[DjTtsProviderKey] = FREE
            it[DjTtsApiKeyKey] = ""
            it[DjVoiceNameKey] = ""
        }
    }

    /* ── Clave de Gemini (el guion del DJ) ── */

    const val GEMINI_KEY_URL = "https://aistudio.google.com/app/apikey"

    suspend fun geminiKey(context: Context): String {
        val stored = readPref(context, DjGeminiKeyKey, "")
        if (stored.isBlank()) return ""
        return openKey(stored)
    }

    suspend fun saveGeminiKey(context: Context, key: String) {
        val enc = if (key.isBlank()) "" else sealKey(key)
        context.dataStore.edit { it[DjGeminiKeyKey] = enc }
    }

    suspend fun checkGemini(key: String): KeyCheck = withContext(Dispatchers.IO) {
        val k = key.trim()
        if (k.isEmpty()) return@withContext KeyCheck(false, appText(R.string.dj_key_hint))
        runCatching {
            http.newCall(
                Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1")
                    .header("x-goog-api-key", k)
                    .build(),
            ).execute().use { r ->
                when {
                    r.isSuccessful -> KeyCheck(true, appText(R.string.txt_valid_key))
                    r.code == 400 || r.code == 401 || r.code == 403 -> KeyCheck(false, appText(R.string.txt_that_key_isn_t_valid))
                    r.code == 429 -> KeyCheck(false, appText(R.string.txt_you_ve_reached_today_s))
                    else -> KeyCheck(false, appText(R.string.txt_google_isn_t_responding, r.code))
                }
            }
        }.getOrElse { KeyCheck(false, appText(R.string.txt_no_connection_try_again)) }
    }

    /* ── Comprobar claves ── */

    suspend fun check(provider: String, key: String): KeyCheck = withContext(Dispatchers.IO) {
        val k = key.trim()
        if (k.isEmpty()) return@withContext KeyCheck(false, appText(R.string.dj_key_hint))
        runCatching {
            when (provider) {
                ELEVENLABS -> checkElevenLabs(k)
                OPENAI -> checkOpenAi(k)
                else -> KeyCheck(true, appText(R.string.txt_no_key_needed))
            }
        }.getOrElse { KeyCheck(false, appText(R.string.txt_no_connection_try_again)) }
    }

    private fun checkElevenLabs(key: String): KeyCheck {
        val voices = http.newCall(
            Request.Builder().url("https://api.elevenlabs.io/v1/voices").header("xi-api-key", key).build(),
        ).execute().use { r ->
            if (r.code == 401 || r.code == 403) return KeyCheck(false, appText(R.string.txt_that_key_isn_t_valid))
            if (!r.isSuccessful) return KeyCheck(false, appText(R.string.txt_elevenlabs_isn_t_responding, r.code))
            val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("voices")
            buildList {
                for (i in 0 until (arr?.length() ?: 0)) {
                    val o = arr!!.getJSONObject(i)
                    val labels = o.optJSONObject("labels")
                    val desc = listOfNotNull(
                        labels?.optString("description")?.takeIf { it.isNotBlank() },
                        labels?.optString("accent")?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { labels?.optString("gender").orEmpty() }
                    add(
                        Voice(
                            o.optString("voice_id"),
                            o.optString("name").ifBlank { appText(R.string.dj_voice) },
                            desc.replaceFirstChar { it.uppercase() },
                            o.optString("preview_url").takeIf { it.startsWith("http") },
                        ),
                    )
                }
            }.filter { it.id.isNotBlank() }
        }
        // Las claves con permisos recortados pueden no leer el plan: no pasa nada.
        val remaining = runCatching {
            http.newCall(
                Request.Builder().url("https://api.elevenlabs.io/v1/user/subscription").header("xi-api-key", key).build(),
            ).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val o = JSONObject(r.body?.string().orEmpty())
                (o.optInt("character_limit") - o.optInt("character_count")).coerceAtLeast(0)
            }
        }.getOrNull()
        val msg = if (remaining != null) appText(R.string.txt_valid_key_characters_left, String.format(Locale.getDefault(), "%,d", remaining)) else appText(R.string.txt_valid_key)
        return KeyCheck(true, msg, voices, remaining)
    }

    private fun checkOpenAi(key: String): KeyCheck =
        http.newCall(
            Request.Builder().url("https://api.openai.com/v1/models").header("Authorization", "Bearer $key").build(),
        ).execute().use { r ->
            when {
                r.code == 401 -> KeyCheck(false, appText(R.string.txt_that_key_isn_t_valid))
                r.code == 429 -> KeyCheck(false, appText(R.string.txt_your_openai_account_has_no))
                !r.isSuccessful -> KeyCheck(false, appText(R.string.txt_openai_isn_t_responding, r.code))
                else -> KeyCheck(true, appText(R.string.txt_valid_key), OPENAI_VOICES)
            }
        }

    /* ── Hablar ── */

    /**
     * Graba `text` en `out` con el proveedor y la voz guardados. Falla
     * si no hay clave o el proveedor no responde.
     */
    suspend fun synthesize(context: Context, text: String, out: File): Result<File> {
        val provider = provider(context)
        if (provider == FREE) return Result.failure(IllegalStateException(appText(R.string.dj_err_no_voice)))
        val key = apiKey(context)
        if (key.isBlank()) return Result.failure(IllegalStateException(appText(R.string.dj_err_no_key)))
        val voice = voiceFor(provider, readPref(context, DjVoiceKey, ""))
        return synthesizeWith(provider, key, voice, text, out, readPref(context, DjStyleKey, "radio"))
    }

    /** Igual que [synthesize] pero con lo que se está eligiendo en el asistente (para «Probar»). */
    suspend fun synthesizeWith(
        provider: String,
        key: String,
        voice: String,
        text: String,
        out: File,
        style: String = "radio",
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = when (provider) {
                    ELEVENLABS -> Request.Builder()
                        .url("https://api.elevenlabs.io/v1/text-to-speech/$voice")
                        .header("xi-api-key", key.trim())
                        .post(
                            JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2").toString()
                                .toRequestBody(JSON),
                        )
                    OPENAI -> Request.Builder()
                        .url("https://api.openai.com/v1/audio/speech")
                        .header("Authorization", "Bearer ${key.trim()}")
                        .post(
                            JSONObject()
                                .put("model", "gpt-4o-mini-tts")
                                .put("input", text)
                                .put("voice", voice)
                                .put("response_format", "mp3")
                                .put("instructions", styleInstructions(style))
                                .toString()
                                .toRequestBody(JSON),
                        )
                    else -> error(appText(R.string.dj_err_no_voice))
                }.build()
                http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) error(appText(R.string.dj_err_provider_code, providerName(provider), r.code))
                    val body = r.body ?: error(appText(R.string.dj_err_empty_response))
                    out.outputStream().use { body.byteStream().copyTo(it) }
                }
                out
            }
        }

    private fun styleInstructions(style: String) = when (style) {
        "party" -> "Speak in the language of the input text like an upbeat club DJ: high energy, brisk pace, joyful tone."
        "chill" -> "Speak in the language of the input text calmly, warmly, and gently, like a late-night radio host."
        else -> "Speak in the language of the input text like a friendly, rhythmic radio host."
    }

    private val JSON = "application/json; charset=utf-8".toMediaType()
}
