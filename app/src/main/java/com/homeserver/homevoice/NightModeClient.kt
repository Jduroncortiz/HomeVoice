package com.homeserver.homevoice

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalTime

object NightModeClient {
    data class NightModeState(
        val enabled: Boolean,
        val start: String,
        val end: String,
        val inNightModeWindow: Boolean,
        val shouldListen: Boolean
    )

    fun fetch(url: String): NightModeState {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            throw IllegalArgumentException("Night config URL is empty")
        }

        val connection = URL(cleanUrl).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/json")

            val responseCode = connection.responseCode
            val responseText = if (responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?: "HTTP error $responseCode"
            }

            if (responseCode !in 200..299) {
                throw RuntimeException("Night config HTTP $responseCode: $responseText")
            }

            val root = JSONObject(responseText)
            val nightMode = root.optJSONObject("night_mode")
                ?: throw RuntimeException("Missing night_mode object")

            val enabled = nightMode.optBoolean("enabled", false)
            val start = nightMode.optString("start", "23:00")
            val end = nightMode.optString("end", "08:00")
            val inNightModeWindow = enabled && isNowInsideRange(start, end)

            return NightModeState(
                enabled = enabled,
                start = start,
                end = end,
                inNightModeWindow = inNightModeWindow,
                shouldListen = !inNightModeWindow
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun isNowInsideRange(startText: String, endText: String): Boolean {
        val now = LocalTime.now()
        val start = parseTime(startText)
        val end = parseTime(endText)

        return if (start == end) {
            true
        } else if (start.isBefore(end)) {
            !now.isBefore(start) && now.isBefore(end)
        } else {
            !now.isBefore(start) || now.isBefore(end)
        }
    }

    private fun parseTime(value: String): LocalTime {
        val parts = value.trim().split(":")
        if (parts.size < 2) {
            throw IllegalArgumentException("Invalid time: $value")
        }

        val hour = parts[0].toInt().coerceIn(0, 23)
        val minute = parts[1].toInt().coerceIn(0, 59)
        return LocalTime.of(hour, minute)
    }
}
