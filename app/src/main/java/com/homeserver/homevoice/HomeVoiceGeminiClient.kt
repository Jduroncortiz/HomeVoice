
package com.homeserver.homevoice

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object HomeVoiceGeminiClient {

    fun ask(
        apiKey: String,
        model: String,
        question: String,
        defaultLocation: String
    ): String {
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim().ifBlank { "gemini-2.5-flash-lite" }
        val cleanQuestion = question.trim()

        if (cleanKey.isBlank()) {
            throw IllegalArgumentException("Falta configurar la API key de Gemini.")
        }

        if (cleanQuestion.isBlank()) {
            throw IllegalArgumentException("La pregunta está vacía.")
        }

        val prompt = buildString {
            append(
                """
                Eres HomeVoice, un asistente doméstico por voz.
                Responde siempre en español.
                Responde de forma breve, clara y fácil de escuchar en voz alta.
                No des listas largas salvo que el usuario lo pida.
                Si el usuario pregunta por el tiempo, clima, actualidad, precios o datos cambiantes, usa búsqueda si está disponible.
                """.trimIndent()
            )

            if (defaultLocation.isNotBlank()) {
                append("\n\nUbicación por defecto del usuario: ")
                append(defaultLocation.trim())
            }

            append("\n\nPregunta del usuario:\n")
            append(cleanQuestion)
        }

        val body = JSONObject()
            .put(
                "contents",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "parts",
                                JSONArray()
                                    .put(JSONObject().put("text", prompt))
                            )
                    )
            )
            .put(
                "tools",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("google_search", JSONObject())
                    )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.4)
                    .put("maxOutputTokens", 300)
            )
            .toString()

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val connection = URL(endpoint).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 12000
            connection.readTimeout = 30000
            connection.doOutput = true

            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", cleanKey)

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
            }

            val responseCode = connection.responseCode

            val responseText = if (responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?: "HTTP error $responseCode"
            }

            if (responseCode !in 200..299) {
                throw RuntimeException("Gemini HTTP $responseCode: $responseText")
            }

            val extracted = extractText(responseText)

            if (extracted.isBlank()) {
                throw RuntimeException("Respuesta de Gemini sin texto legible: $responseText")
            }

            return extracted
        } finally {
            connection.disconnect()
        }
    }

    private fun extractText(responseText: String): String {
        val json = JSONObject(responseText)
        val candidates = json.optJSONArray("candidates") ?: return ""

        if (candidates.length() == 0) {
            return ""
        }

        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""

        val texts = mutableListOf<String>()

        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val text = part.optString("text", "")
            if (text.isNotBlank()) {
                texts.add(text)
            }
        }

        return texts.joinToString("\n").trim()
    }
}