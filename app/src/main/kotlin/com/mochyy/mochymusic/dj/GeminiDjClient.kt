// Ported from OpenTune (DJ)
package com.mochyy.mochymusic.dj

import com.mochyy.mochymusic.i18n.AppLanguage
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Alias que Google actualiza solo; los nombres con versión (p. ej. 1.5-flash-8b) se retiran. */
private const val MODEL_ID = "gemini-flash-lite-latest"

/**
 * Guion, vibras y búsquedas del DJ con Gemini. `apiKey` es la del usuario (Ajustes › DJ); Mochy
 * no lleva ninguna. Sin clave, cada llamada falla al momento y el DJ usa sus frases de reserva.
 */
class GeminiDjClient(private val client: OkHttpClient, private val apiKey: String) {

    /** La clave va en cabecera, no en la URL, para que no acabe en registros. */
    private fun key(): String = apiKey.trim().ifEmpty { throw IllegalStateException("Sin clave de Gemini") }

    private val hasKey: Boolean get() = apiKey.isNotBlank()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private fun languageInstruction(djLanguage: String): String {
        val code = djLanguage.takeUnless { it.isBlank() || it == "auto" }
            ?.lowercase(Locale.ROOT)
            ?.take(2)
            ?: AppLanguage.current.value.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)?.take(2)
            ?: Locale.getDefault().language.lowercase(Locale.ROOT).take(2)
        return when (code) {
            "es" -> "Responde en Español."
            "en" -> "Respond in English."
            "ru" -> "Отвечай по-русски."
            "de" -> "Antworte auf Deutsch."
            "az" -> "Azərbaycan dilində cavab ver."
            else -> "Respond in the app's language ($code)."
        }
    }

    private fun languageName(djLanguage: String): String {
        val code = djLanguage.takeUnless { it.isBlank() || it == "auto" }
            ?.lowercase(Locale.ROOT)
            ?.take(2)
            ?: AppLanguage.current.value.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)?.take(2)
            ?: Locale.getDefault().language.lowercase(Locale.ROOT).take(2)
        return when (code) {
            "es" -> "Spanish"
            "en" -> "English"
            "ru" -> "Russian"
            "de" -> "German"
            "az" -> "Azerbaijani"
            else -> Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
        }
    }

    suspend fun generateScript(
        djName: String,
        username: String,
        djLanguage: String,
        songTitle: String,
        artistName: String,
        isFirstSong: Boolean = true,
        customRequest: String? = null,
        style: String = "radio",
        recentLines: List<String> = emptyList(),
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasKey) return@withContext Result.failure(IllegalStateException("Sin clave de Gemini"))
        try {
            val modelId = MODEL_ID
            
            val languageInstruction = languageInstruction(djLanguage)

            // Sólo la primera vez se presenta y saluda por su nombre; después ni su nombre ni el del oyente.
            val identity = if (isFirstSong) {
                "Eres $djName, el DJ con IA de la app Mochy." + (if (username.isNotBlank()) " El oyente se llama $username." else "")
            } else {
                "Eres el DJ con IA de la app Mochy y ya estás en mitad de la sesión."
            }
            val rules = if (isFirstSong) {
                "Preséntate por tu nombre y saluda en una sola frase corta."
            } else {
                "REGLAS: ya te presentaste. NO digas tu nombre, NO saludes y NO digas el nombre del oyente. " +
                    "No empieces con «¡Hola!», «¿Qué tal?» ni «Seguimos»."
            }
            // Cada intervención con un enfoque distinto para que no suene a plantilla.
            val angle = if (isFirstSong) "" else " Enfoque de esta vez: " + listOf(
                "un dato curioso y poco conocido de la canción",
                "una anécdota de cómo se grabó o se compuso",
                "qué detalle escuchar en la canción (un instrumento, la voz, el ritmo)",
                "cómo conecta con lo que sonaba antes",
                "el momento o ambiente ideal para esta canción",
                "algo sobre la trayectoria del artista en ese momento",
            ).random() + "."
            val memory = if (recentLines.isEmpty()) "" else
                " Lo que ya dijiste antes (no repitas ideas, aperturas ni muletillas): " + recentLines.takeLast(4).joinToString(" | ") { "«$it»" } + "."

            val basePrompt = buildString {
                append(identity).append(' ').append(rules)
                if (customRequest != null) append(" Contexto: ").append(customRequest)
                append(" Va a sonar '$songTitle' de '$artistName'.")
                append(angle).append(memory)
                append(" Habla natural, como un locutor que conoce al oyente. Máximo 2 frases. ").append(languageInstruction)
            }
            // Estilo elegido en Ajustes › DJ.
            val styleInstruction = when (style) {
                "party" -> "Estilo: fiesta, muy animado, como un DJ de club. Frases cortas."
                "chill" -> "Estilo: tranquilo, cálido y pausado, como radio de madrugada. Nada de gritos ni exceso de energía."
                else -> "Estilo: locutor de radio cercano y con ritmo."
            }
            val prompt = "$basePrompt $styleInstruction"

            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("maxOutputTokens", 85) // Un poco más holgado para permitir datos interesantes
                    put("temperature", 0.8) // Más creativo/entusiasta
                })
            }

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                .header("x-goog-api-key", key())
                .header("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()

            val response = client.newCall(request).execute()
            val bodyString = response.body?.string() ?: ""

            if (response.isSuccessful) {
                val responseJson = JSONObject(bodyString)
                val text = responseJson.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "") ?: ""

                if (text.isNotBlank()) {
                    Result.success(text.trim())
                } else {
                    Result.failure(Exception("Respuesta vacía de Gemini"))
                }
            } else {
                Result.failure(Exception("Error Gemini: ${response.code}"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }


    /** Primera vez: el DJ se presenta y pregunta qué le gusta al oyente para armarle una estación. */
    suspend fun generateTasteQuestion(
        djName: String,
        username: String,
        djLanguage: String,
        style: String = "radio",
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasKey) return@withContext Result.failure(IllegalStateException("Sin clave de Gemini"))
        try {
            val language = languageInstruction(djLanguage)
            val who = if (username.isNotBlank()) " El usuario se llama $username." else ""
            val tone = when (style) {
                "party" -> "Estilo: fiesta, animado, frases cortas."
                "chill" -> "Estilo: tranquilo y cálido."
                else -> "Estilo: locutor de radio cercano."
            }
            val prompt = "Eres $djName, el DJ con IA de la app de música Mochy.$who Es la primera vez que hablas con él y todavía no conoces sus gustos. " +
                "Preséntate en una frase y pídele con naturalidad que te cuente qué música le gusta (artistas, géneros o el momento) para ponerle una estación basada en eso. " +
                "Máximo 2 frases, sin listas ni emojis. $language $tone"
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                put("generationConfig", JSONObject().apply {
                    put("maxOutputTokens", 90)
                    put("temperature", 0.8)
                })
            }
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL_ID:generateContent")
                .header("x-goog-api-key", key())
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) return@withContext Result.failure(Exception("Error Gemini: ${response.code}"))
                val text = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                    ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text", "").orEmpty()
                    .replace("*", "").trim()
                if (text.isNotBlank()) Result.success(text) else Result.failure(Exception("Respuesta vacía de Gemini"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateSearchQuery(userRequest: String): Result<String> = withContext(Dispatchers.IO) {
        if (!hasKey) return@withContext Result.failure(IllegalStateException("Sin clave de Gemini"))
        try {
            val modelId = MODEL_ID
            val prompt = "El usuario de una app de música ha introducido la siguiente petición textual: '$userRequest'. Tu tarea es devolver ÚNICAMENTE los términos de búsqueda ideales (nombre de género, artista o mood) para buscar en YouTube Music. Por ejemplo, si dice 'acabo de terminar con mi novia', devuelve 'sad breakup songs' o 'canciones tristes de desamor'. Si dice 'vamos a entrenar', devuelve 'workout hype music'. Nunca repitas palabras genéricas de la petición como 'vibra', 'vibe', 'mood' o 'mix': tradúcelas a géneros o ambientes concretos. Devuelve SOLO la consulta de búsqueda, sin comillas, ni explicaciones adicionales."
            
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.7)
                })
            }

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                .header("x-goog-api-key", key())
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()

            val response = client.newCall(request).execute()
            val bodyStr = response.body?.string()

            if (response.isSuccessful && bodyStr != null) {
                val jsonResponse = JSONObject(bodyStr)
                val textResponse = jsonResponse.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                Result.success(textResponse.trim())
            } else {
                Result.failure(Exception("Error en Gemini API: ${response.code}"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateVibeCards(topContext: String, djLanguage: String = "auto"): List<String> = withContext(Dispatchers.IO) {
        if (!hasKey) return@withContext emptyList()
        try {
            val modelId = MODEL_ID
            val targetLang = languageName(djLanguage)
            val prompt = """
                Based on these user listening habits: "$topContext", generate exactly 4 short music vibe or mood suggestions in $targetLang, in the style of an AI radio DJ (for example: "Atmospheric lo-fi house for tonight", "High-energy trap for working out").
                Return a JSON object with field "vibes": an array of 4 strings, max 8 words each, all written in $targetLang.
            """.trimIndent()

            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.7)
                    put("response_mime_type", "application/json")
                })
            }

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                .header("x-goog-api-key", key())
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()

            val response = client.newCall(request).execute()
            val bodyStr = response.body?.string()

            if (response.isSuccessful && bodyStr != null) {
                val jsonResponse = JSONObject(bodyStr)
                val textResponse = jsonResponse.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")

                val parsed = JSONObject(textResponse.trim().removePrefix("```json").removeSuffix("```").trim())
                val vibesArray = parsed.optJSONArray("vibes")
                if (vibesArray != null && vibesArray.length() > 0) {
                    val list = mutableListOf<String>()
                    for (i in 0 until vibesArray.length()) {
                        val item = vibesArray.getString(i).trim()
                        if (item.isNotBlank()) list.add(item)
                    }
                    if (list.isNotEmpty()) return@withContext list
                }
            }
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
}