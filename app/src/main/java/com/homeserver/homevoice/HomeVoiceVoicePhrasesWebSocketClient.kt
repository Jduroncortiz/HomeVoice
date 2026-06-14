package com.homeserver.homevoice

import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import javax.net.ssl.SSLSocketFactory

class HomeVoiceVoicePhrasesWebSocketClient(
    private val serverUrlProvider: () -> String,
    private val deviceIdProvider: () -> String,
    private val serviceEnabledProvider: () -> Boolean,
    private val onRemoteServiceCommand: (enabled: Boolean, source: String) -> Unit,
    private val onSnapshot: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit
) {
    companion object {
        private const val TAG = "HomeVoicePhrasesWS"
        private const val RECONNECT_DELAY_MS = 15000L
        private const val HEARTBEAT_MS = 15000L
    }

    @Volatile
    private var running = false

    private var worker: Thread? = null
    private var socket: Socket? = null

    fun start() {
        if (running) return
        running = true

        worker = Thread {
            while (running) {
                val candidates = buildWsCandidates(serverUrlProvider())
                var connectedOnce = false

                for (uri in candidates) {
                    if (!running) break
                    try {
                        connectLoop(uri)
                        connectedOnce = true
                    } catch (e: Exception) {
                        Log.w(TAG, "WebSocket connection failed for $uri", e)
                        onStatus("WS frases voz: error ${e.message ?: "desconocido"}")
                    } finally {
                        closeSocket()
                    }

                    if (connectedOnce || !running) break
                }

                if (running) {
                    try {
                        Thread.sleep(RECONNECT_DELAY_MS)
                    } catch (_: InterruptedException) {
                    }
                }
            }
        }.apply {
            name = "HomeVoiceVoicePhrasesWS"
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        closeSocket()
        worker?.interrupt()
        worker = null
    }

    private fun connectLoop(uri: URI) {
        Log.d(TAG, "Connecting to $uri")
        onStatus("WS frases voz: conectando")

        val port = when {
            uri.port > 0 -> uri.port
            uri.scheme == "wss" -> 443
            else -> 80
        }

        val rawSocket = if (uri.scheme == "wss") {
            SSLSocketFactory.getDefault().createSocket(uri.host, port) as Socket
        } else {
            Socket(uri.host, port)
        }

        rawSocket.soTimeout = 35000
        socket = rawSocket

        val input = BufferedInputStream(rawSocket.getInputStream())
        val output = BufferedOutputStream(rawSocket.getOutputStream())

        performHandshake(uri, input, output)
        onStatus("WS frases voz: conectado")
        Log.d(TAG, "Connected to $uri")

        sendText(output, registerPayload())

        var lastHeartbeat = System.currentTimeMillis()

        while (running && rawSocket.isConnected && !rawSocket.isClosed) {
            val now = System.currentTimeMillis()
            if (now - lastHeartbeat >= HEARTBEAT_MS) {
                sendText(output, heartbeatPayload())
                lastHeartbeat = now
            }

            val text = readTextFrame(input, output) ?: break
            handleMessage(text, output)
        }
    }

    private fun performHandshake(uri: URI, input: BufferedInputStream, output: BufferedOutputStream) {
        val keyBytes = ByteArray(16)
        SecureRandom().nextBytes(keyBytes)
        val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val path = if (uri.rawPath.isNullOrBlank()) "/" else uri.rawPath
        val query = if (uri.rawQuery.isNullOrBlank()) "" else "?${uri.rawQuery}"
        val port = if (uri.port > 0) uri.port else if (uri.scheme == "wss") 443 else 80
        val hostHeader = if ((uri.scheme == "ws" && port == 80) || (uri.scheme == "wss" && port == 443)) {
            uri.host
        } else {
            "${uri.host}:$port"
        }

        val request = buildString {
            append("GET $path$query HTTP/1.1\r\n")
            append("Host: $hostHeader\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $key\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }

        output.write(request.toByteArray(Charsets.UTF_8))
        output.flush()

        val response = readHttpHeaders(input)
        if (!response.startsWith("HTTP/1.1 101") && !response.startsWith("HTTP/1.0 101")) {
            throw RuntimeException("WebSocket handshake rejected: ${response.lineSequence().firstOrNull() ?: response.take(80)}")
        }
    }

    private fun readHttpHeaders(input: BufferedInputStream): String {
        val out = StringBuilder()
        var prev3 = -1
        var prev2 = -1
        var prev1 = -1

        while (true) {
            val c = input.read()
            if (c < 0) throw RuntimeException("Unexpected EOF during WebSocket handshake")
            out.append(c.toChar())
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && c == '\n'.code) break
            prev3 = prev2
            prev2 = prev1
            prev1 = c
            if (out.length > 8192) throw RuntimeException("WebSocket handshake too large")
        }
        return out.toString()
    }

    private fun handleMessage(text: String, output: BufferedOutputStream) {
        try {
            val json = JSONObject(text)
            val action = json.optString("action", "").uppercase()
            val target = json.optString("target", "")
            val deviceId = deviceIdProvider().ifBlank { "HomeVoice-Android" }

            if (target == "HOMEVOICE" && action == "VOICE_PHRASES_SYNC") {
                val payload = json.optJSONObject("payload") ?: return
                onSnapshot(payload)
                return
            }

            val addressedToThisDevice = target.equals(deviceId, ignoreCase = true) || target == "HOMEVOICE"
            if (addressedToThisDevice && (action == "SET" || action == "UPDATE" || action == "VOICE_SERVICE_SET" || action == "START" || action == "STOP")) {
                val payload = json.optJSONObject("payload") ?: JSONObject()
                val requested = when {
                    action == "START" -> true
                    action == "STOP" -> false
                    payload.has("enabled") -> payload.optBoolean("enabled", true)
                    payload.has("voiceEnabled") -> payload.optBoolean("voiceEnabled", true)
                    else -> payload.optString("state", "ON").equals("ON", ignoreCase = true) ||
                        payload.optString("command", "").equals("ON", ignoreCase = true)
                }
                Log.d(TAG, "[REMOTE_CONTROL][HOMEVOICE] requested enabled=$requested action=$action target=$target")
                onRemoteServiceCommand(requested, "websocket:$action")
                sendText(output, ackPayload(requested, action))
                return
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring invalid WebSocket message: ${text.take(200)}", e)
        }
    }

    private fun registerPayload(): String {
        return JSONObject()
            .put("target", "SOCKET")
            .put("action", "REGISTER")
            .put("payload", statusPayload("register"))
            .toString()
    }

    private fun heartbeatPayload(): String {
        return JSONObject()
            .put("target", "SOCKET")
            .put("action", "HEARTBEAT")
            .put("payload", statusPayload("heartbeat"))
            .toString()
    }

    private fun ackPayload(enabled: Boolean, sourceAction: String): String {
        val deviceId = deviceIdProvider().ifBlank { "HomeVoice-Android" }
        val payload = statusPayload("ack")
            .put("state", if (enabled) "ON" else "OFF")
            .put("enabled", enabled)
            .put("voiceEnabled", enabled)
            .put("sourceAction", sourceAction)

        return JSONObject()
            .put("target", deviceId)
            .put("action", "ACK")
            .put("payload", payload)
            .toString()
    }

    private fun statusPayload(source: String): JSONObject {
        val deviceId = deviceIdProvider().ifBlank { "HomeVoice-Android" }
        val enabled = serviceEnabledProvider()
        return JSONObject()
            .put("clientType", "HOMEVOICE")
            .put("deviceId", deviceId)
            .put("device_id", deviceId)
            .put("deviceName", deviceId)
            .put("deviceType", "HOMEVOICE_CLIENT")
            .put("device_type", "HOMEVOICE_CLIENT")
            .put("physicalDeviceType", "ANDROID_HOMEVOICE")
            .put("type", "Switch")
            .put("state", if (enabled) "ON" else "OFF")
            .put("enabled", enabled)
            .put("voiceEnabled", enabled)
            .put("firmwareVersion", "homevoice-android")
            .put("source", source)
    }

    private fun sendText(output: BufferedOutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        output.write(0x81)
        writeMaskedLengthAndPayload(output, payload)
        output.flush()
    }

    private fun sendPong(output: BufferedOutputStream, payload: ByteArray) {
        output.write(0x8A)
        writeMaskedLengthAndPayload(output, payload)
        output.flush()
    }

    private fun writeMaskedLengthAndPayload(output: BufferedOutputStream, payload: ByteArray) {
        val mask = ByteArray(4)
        SecureRandom().nextBytes(mask)

        when {
            payload.size < 126 -> output.write(0x80 or payload.size)
            payload.size <= 65535 -> {
                output.write(0x80 or 126)
                output.write((payload.size shr 8) and 0xFF)
                output.write(payload.size and 0xFF)
            }
            else -> {
                output.write(0x80 or 127)
                val len = payload.size.toLong()
                for (shift in 56 downTo 0 step 8) output.write(((len shr shift) and 0xFF).toInt())
            }
        }

        output.write(mask)
        for (i in payload.indices) {
            val b = payload[i].toInt() and 0xFF
            val m = mask[i % 4].toInt() and 0xFF
            output.write(b xor m)
        }
    }

    private fun readTextFrame(input: BufferedInputStream, output: BufferedOutputStream): String? {
        while (running) {
            val b0 = input.read()
            if (b0 < 0) return null
            val b1 = input.read()
            if (b1 < 0) return null

            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                length = ((input.read() and 0xFF) shl 8 or (input.read() and 0xFF)).toLong()
            } else if (length == 127L) {
                length = 0L
                repeat(8) {
                    val next = input.read()
                    if (next < 0) return null
                    length = (length shl 8) or (next.toLong() and 0xFF)
                }
            }

            if (length > 2_000_000L) throw RuntimeException("WebSocket frame too large: $length")

            val mask = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(length.toInt())
            readFully(input, payload)

            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x1 -> return String(payload, Charsets.UTF_8)
                0x8 -> return null
                0x9 -> sendPong(output, payload)
                0xA -> Unit
                else -> Unit
            }
        }
        return null
    }

    private fun readFully(input: BufferedInputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw RuntimeException("Unexpected EOF reading WebSocket frame")
            offset += read
        }
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    private fun buildWsCandidates(serverUrl: String): List<URI> {
        val clean = serverUrl.trim().ifBlank { "http://server.home" }
        val uri = URI(clean)
        val scheme = when (uri.scheme?.lowercase()) {
            "https", "wss" -> "wss"
            else -> "ws"
        }
        val host = uri.host ?: clean.removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
        val path = if (uri.rawPath.isNullOrBlank()) "/" else uri.rawPath
        val samePort = if (uri.port > 0) uri.port else if (scheme == "wss") 443 else 80

        val candidates = mutableListOf<URI>()
        candidates.add(URI(scheme, null, host, samePort, path, null, null))

        // In this project the Node/WebSocket/API service commonly runs on 8081. If the app is configured
        // with http://server.home without an explicit port, try 8081 as a fallback too.
        if (uri.port <= 0 && scheme == "ws" && samePort != 8081) {
            candidates.add(URI(scheme, null, host, 8081, "/", null, null))
        }

        return candidates.distinct()
    }
}
