package com.homeserver.homevoice

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class VoiceIntentResponse(
    val ok: Boolean,
    val matched: Boolean,
    val say: String,
    val intent: String?,
    val error: String?
)

object HomeVoiceApiClient {

    fun sendVoiceIntent(
        serverUrl: String,
        token: String,
        deviceName: String,
        text: String,
        lang: String = "es-ES",
        confidence: Double = 1.0
    ): VoiceIntentResponse {
        val cleanServerUrl = serverUrl.trim().trimEnd('/')
        val endpoint = "$cleanServerUrl/api/v1/voice/intent"

        val body = JSONObject()
            .put("device", deviceName)
            .put("text", text)
            .put("lang", lang)
            .put("confidence", confidence)
            .toString()

        val connection = URL(endpoint).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5000
            connection.readTimeout = 8000
            connection.doOutput = true

            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
            }

            val responseCode = connection.responseCode

            val responseText = if (responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?: """{"ok":false,"error":"http_$responseCode","say":"Error HTTP $responseCode"}"""
            }

            val json = JSONObject(responseText)

            return VoiceIntentResponse(
                ok = json.optBoolean("ok", false),
                matched = json.optBoolean("matched", false),
                say = json.optString("say", "Respuesta recibida sin texto para hablar."),
                intent = json.optString("intent", null),
                error = json.optString("error", null)
            )
        } finally {
            connection.disconnect()
        }
    }
    fun fetchVoicePhrasesSnapshot(
        serverUrl: String,
        token: String
    ): JSONObject {
        val cleanServerUrl = serverUrl.trim().trimEnd('/')
        val endpoint = "$cleanServerUrl/api/v1/voice/phrases"

        val connection = URL(endpoint).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${token.trim()}")

            val responseCode = connection.responseCode
            val responseText = if (responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?: """{"ok":false,"error":"http_$responseCode"}"""
            }

            val json = JSONObject(responseText)
            if (responseCode !in 200..299) {
                throw RuntimeException("Voice phrases HTTP $responseCode: ${json.optString("error", responseText)}")
            }

            return json
        } finally {
            connection.disconnect()
        }
    }

}