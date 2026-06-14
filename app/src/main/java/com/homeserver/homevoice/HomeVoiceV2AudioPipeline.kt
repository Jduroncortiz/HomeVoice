package com.homeserver.homevoice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import kotlin.math.log10
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * HomeVoice 2.0 base audio pipeline.
 *
 * This is intentionally model-free for the first experimental iteration: it keeps a single
 * AudioRecord stream open, maintains a ring buffer and performs basic RMS/VAD telemetry.
 * The next iterations can plug real engines into this pipeline:
 * - WakeEngine: openWakeWord / ONNX
 * - VadEngine: Silero VAD / ONNX
 * - AsrEngine: local/server Whisper
 */
class HomeVoiceV2AudioPipeline(
    private val context: Context,
    private val onRuntimeState: (title: String, detail: String, listening: Boolean) -> Unit,
    private val onEvent: (title: String, detail: String) -> Unit
) {
    companion object {
        private const val TAG = "HomeVoiceV2"
        private const val SAMPLE_RATE = 16_000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val RING_SECONDS = 5
        private const val READ_CHUNK_MS = 40
        private const val CALIBRATION_MS = 2_500
        private const val SPEECH_START_HOLD_MS = 200
        private const val SPEECH_END_HOLD_MS = 700
        private const val SUSTAINED_NOISE_RECLASSIFY_MS = 8_000
        private const val ACTIVE_SPEECH_HARD_LIMIT_MS = 14_000
        private const val QUIET_START_DB_ABOVE_FLOOR = 10.0f
        private const val NOISY_START_DB_ABOVE_FLOOR = 12.0f
        private const val QUIET_END_DB_ABOVE_FLOOR = 5.0f
        private const val NOISY_END_DB_ABOVE_FLOOR = 7.0f
        private const val MIN_START_DBFS = -55.0f
        private const val MIN_END_DBFS = -62.0f
        private const val HIGH_NOISE_FLOOR_DBFS = -45.0f
    }

    private val lock = Any()
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    @Volatile private var running = false

    private val ringBuffer = PcmRingBuffer(SAMPLE_RATE * RING_SECONDS)
    private var vadActive = false
    private var aboveStartMs = 0
    private var belowEndMs = 0
    private var activeMs = 0
    private var activeDbfsEwma = -90.0f
    private var activeAbsDeltaEwma = 0.0f
    private var activePeakDbfs = -90.0f
    private var activeLastDbfs = -90.0f
    private var noiseFloorDbfs = -75.0f
    private var calibrationMs = 0
    private var calibrationSumDbfs = 0.0f
    private var calibrated = false
    private var lastTelemetryAtMs = 0L
    private var lastState = "Inactivo"

    fun start(reason: String) {
        synchronized(lock) {
            if (running) {
                Log.d(TAG, "Pipeline already running. reason=$reason")
                return
            }
            running = true
        }

        calibrationMs = 0
        calibrationSumDbfs = 0.0f
        calibrated = false
        noiseFloorDbfs = -75.0f
        vadActive = false
        aboveStartMs = 0
        belowEndMs = 0
        activeMs = 0
        activeDbfsEwma = -90.0f
        activeAbsDeltaEwma = 0.0f
        activePeakDbfs = -90.0f
        activeLastDbfs = -90.0f

        onRuntimeState(
            "HomeVoice 2.0: pipeline activo",
            "AudioRecord único + ring buffer + VAD básico. Wake/ASR reales aún no activos.",
            true
        )
        onEvent("V2 pipeline", "Iniciado: $reason")
        Log.d(TAG, "[V2][PIPELINE][START] reason=$reason")

        worker = Thread({ runAudioLoop() }, "HomeVoiceV2AudioPipeline").apply {
            isDaemon = true
            start()
        }
    }

    fun stop(reason: String) {
        synchronized(lock) {
            if (!running) return
            running = false
        }
        onEvent("V2 pipeline", "Detenido: $reason")
        Log.d(TAG, "[V2][PIPELINE][STOP] reason=$reason")
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        worker = null
        vadActive = false
        HomeVoiceState.setV2PipelineTelemetry(context, "Inactivo", -90f, noiseFloorDbfs, false, ringBuffer.durationMs())
    }

    fun shutdown() {
        stop("shutdown")
    }

    fun isRunning(): Boolean = running

    private fun runAudioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onRuntimeState("HomeVoice 2.0: sin permiso", "Falta permiso RECORD_AUDIO", false)
            onEvent("V2 error", "Falta permiso RECORD_AUDIO")
            Log.e(TAG, "[V2][PIPELINE][ERROR] RECORD_AUDIO permission missing")
            running = false
            return
        }

        val minBufferBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufferBytes <= 0) {
            onRuntimeState("HomeVoice 2.0: error audio", "AudioRecord.getMinBufferSize=$minBufferBytes", false)
            onEvent("V2 error", "Buffer inválido: $minBufferBytes")
            Log.e(TAG, "[V2][PIPELINE][ERROR] invalid min buffer: $minBufferBytes")
            running = false
            return
        }

        val chunkSamples = SAMPLE_RATE * READ_CHUNK_MS / 1000
        val recordBufferBytes = max(minBufferBytes, chunkSamples * 2 * 4)
        val chunk = ShortArray(chunkSamples)

        try {
            audioRecord = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_CONFIG)
                        .setEncoding(AUDIO_FORMAT)
                        .build()
                )
                .setBufferSizeInBytes(recordBufferBytes)
                .build()

            val recorder = audioRecord ?: error("AudioRecord builder returned null")
            recorder.startRecording()
            lastState = "Escuchando audio"
            onRuntimeState(
                "HomeVoice 2.0: escuchando audio",
                "16 kHz mono · buffer ${RING_SECONDS}s · VAD básico activo",
                true
            )
            Log.d(TAG, "[V2][PIPELINE][RECORDING] sampleRate=$SAMPLE_RATE minBufferBytes=$minBufferBytes bufferBytes=$recordBufferBytes chunkSamples=$chunkSamples")

            while (running) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) {
                    Log.w(TAG, "[V2][PIPELINE][READ_WARN] read=$read")
                    continue
                }
                ringBuffer.write(chunk, read)
                processChunk(chunk, read)
            }
        } catch (e: Exception) {
            Log.e(TAG, "[V2][PIPELINE][ERROR] ${e.message}", e)
            onRuntimeState("HomeVoice 2.0: error audio", e.message ?: "Error desconocido", false)
            onEvent("V2 error", e.message ?: "Error desconocido")
        } finally {
            try {
                audioRecord?.stop()
            } catch (_: Exception) {
            }
            try {
                audioRecord?.release()
            } catch (_: Exception) {
            }
            audioRecord = null
            running = false
            vadActive = false
            HomeVoiceState.setV2PipelineTelemetry(context, "Inactivo", -90f, noiseFloorDbfs, false, ringBuffer.durationMs())
            Log.d(TAG, "[V2][PIPELINE][ENDED]")
        }
    }

    private fun processChunk(buffer: ShortArray, length: Int) {
        val dbfs = calculateDbfs(buffer, length)

        if (!calibrated) {
            calibrationMs += READ_CHUNK_MS
            calibrationSumDbfs += dbfs
            noiseFloorDbfs = calibrationSumDbfs / (calibrationMs / READ_CHUNK_MS).coerceAtLeast(1)
            vadActive = false
            aboveStartMs = 0
            belowEndMs = 0
            lastState = "Calibrando ambiente"
            publishTelemetryIfDue("Calibrando ambiente", dbfs)

            if (calibrationMs >= CALIBRATION_MS) {
                calibrated = true
                onRuntimeState(
                    "HomeVoice 2.0: esperando wake real",
                    "Calibración terminada · suelo=${noiseFloorDbfs.format1()} dBFS · VAD básico adaptativo",
                    true
                )
                onEvent("V2 calibración", "Suelo ambiente=${noiseFloorDbfs.format1()} dBFS")
                Log.d(TAG, "[V2][CALIBRATION][DONE] floor=${noiseFloorDbfs.format1()} ms=$calibrationMs")
            }
            return
        }

        if (!vadActive) {
            noiseFloorDbfs = updateNoiseFloor(noiseFloorDbfs, dbfs)
        }

        val startMargin = if (noiseFloorDbfs >= HIGH_NOISE_FLOOR_DBFS) NOISY_START_DB_ABOVE_FLOOR else QUIET_START_DB_ABOVE_FLOOR
        val endMargin = if (noiseFloorDbfs >= HIGH_NOISE_FLOOR_DBFS) NOISY_END_DB_ABOVE_FLOOR else QUIET_END_DB_ABOVE_FLOOR
        val startThreshold = max(noiseFloorDbfs + startMargin, MIN_START_DBFS)
        val endThreshold = max(noiseFloorDbfs + endMargin, MIN_END_DBFS)

        if (!vadActive) {
            if (dbfs >= startThreshold) {
                aboveStartMs += READ_CHUNK_MS
            } else {
                aboveStartMs = 0
            }
            if (aboveStartMs >= SPEECH_START_HOLD_MS) {
                vadActive = true
                belowEndMs = 0
                aboveStartMs = 0
                activeMs = 0
                activeDbfsEwma = dbfs
                activeAbsDeltaEwma = 0.0f
                activePeakDbfs = dbfs
                activeLastDbfs = dbfs
                lastState = "Voz detectada"
                onRuntimeState(
                    "HomeVoice 2.0: voz detectada",
                    "VAD básico activo · rms=${dbfs.format1()} dBFS · suelo=${noiseFloorDbfs.format1()} dBFS · umbral=${startThreshold.format1()} dBFS",
                    true
                )
                onEvent("V2 VAD", "Inicio voz · rms=${dbfs.format1()} dBFS · suelo=${noiseFloorDbfs.format1()} dBFS · umbral=${startThreshold.format1()} dBFS")
                Log.d(TAG, "[V2][VAD][START] rms=${dbfs.format1()} floor=${noiseFloorDbfs.format1()} startThreshold=${startThreshold.format1()} margin=${startMargin.format1()}")
            }
        } else {
            activeMs += READ_CHUNK_MS
            val absDelta = abs(dbfs - activeLastDbfs)
            activeDbfsEwma = (activeDbfsEwma * 0.94f) + (dbfs * 0.06f)
            activeAbsDeltaEwma = (activeAbsDeltaEwma * 0.92f) + (absDelta * 0.08f)
            activePeakDbfs = max(activePeakDbfs, dbfs)
            activeLastDbfs = dbfs

            if (dbfs <= endThreshold) {
                belowEndMs += READ_CHUNK_MS
            } else {
                belowEndMs = 0
            }

            when {
                belowEndMs >= SPEECH_END_HOLD_MS -> {
                    finishVadSegment(dbfs, endThreshold, "END")
                }
                shouldReclassifySustainedNoise(startThreshold) -> {
                    val segmentMs = activeMs
                    val segmentEwma = activeDbfsEwma
                    val segmentDelta = activeAbsDeltaEwma
                    val previousFloor = noiseFloorDbfs
                    noiseFloorDbfs = max(noiseFloorDbfs, activeDbfsEwma).coerceIn(-90.0f, -10.0f)
                    finishVadSegment(dbfs, endThreshold, "RECLASSIFY_NOISE")
                    lastState = "Ruido sostenido"
                    onRuntimeState(
                        "HomeVoice 2.0: ruido sostenido",
                        "El VAD básico ha reclasificado el sonido continuo como ambiente · suelo ${previousFloor.format1()}→${noiseFloorDbfs.format1()} dBFS",
                        true
                    )
                    onEvent("V2 VAD", "Ruido sostenido reclasificado · suelo ${previousFloor.format1()}→${noiseFloorDbfs.format1()} dBFS")
                    Log.d(TAG, "[V2][VAD][RECLASSIFY_NOISE] activeMs=$segmentMs rms=${dbfs.format1()} ewma=${segmentEwma.format1()} absDelta=${segmentDelta.format1()} oldFloor=${previousFloor.format1()} newFloor=${noiseFloorDbfs.format1()} startThreshold=${startThreshold.format1()}")
                }
                activeMs >= ACTIVE_SPEECH_HARD_LIMIT_MS -> {
                    val segmentMs = activeMs
                    val segmentEwma = activeDbfsEwma
                    val previousFloor = noiseFloorDbfs
                    noiseFloorDbfs = max(noiseFloorDbfs, activeDbfsEwma - 2.0f).coerceIn(-90.0f, -10.0f)
                    finishVadSegment(dbfs, endThreshold, "HARD_LIMIT")
                    lastState = "Segmento cerrado"
                    onRuntimeState(
                        "HomeVoice 2.0: segmento cerrado",
                        "Cierre de seguridad del VAD básico tras ${segmentMs} ms · suelo ${previousFloor.format1()}→${noiseFloorDbfs.format1()} dBFS",
                        true
                    )
                    onEvent("V2 VAD", "Cierre de seguridad · suelo ${previousFloor.format1()}→${noiseFloorDbfs.format1()} dBFS")
                    Log.d(TAG, "[V2][VAD][HARD_LIMIT] activeMs=$segmentMs rms=${dbfs.format1()} ewma=${segmentEwma.format1()} oldFloor=${previousFloor.format1()} newFloor=${noiseFloorDbfs.format1()}")
                }
            }
        }

        publishTelemetryIfDue(if (vadActive) "Voz detectada" else idleStateFor(dbfs), dbfs)
    }

    private fun shouldReclassifySustainedNoise(startThreshold: Float): Boolean {
        if (activeMs < SUSTAINED_NOISE_RECLASSIFY_MS) return false

        // A real utterance should usually be short in this experimental telemetry mode.
        // If the RMS stays above the wake/VAD threshold for many seconds, it is much more
        // likely to be TV, fan, music, appliance noise, or a changed ambient floor than a
        // useful command. Reclassify it as background so the UI does not get stuck forever.
        val moderateContinuousLevel = activeDbfsEwma <= startThreshold + 10.0f
        val lowModulation = activeAbsDeltaEwma <= 2.2f
        return moderateContinuousLevel || lowModulation
    }

    private fun finishVadSegment(dbfs: Float, endThreshold: Float, reason: String) {
        val segmentMs = activeMs
        val segmentEwma = activeDbfsEwma
        val segmentPeak = activePeakDbfs
        val segmentDelta = activeAbsDeltaEwma
        vadActive = false
        belowEndMs = 0
        aboveStartMs = 0
        activeMs = 0
        activeDbfsEwma = -90.0f
        activeAbsDeltaEwma = 0.0f
        activePeakDbfs = -90.0f
        activeLastDbfs = -90.0f
        lastState = "Escuchando audio"
        if (reason == "END") {
            onRuntimeState(
                "HomeVoice 2.0: esperando wake real",
                "Segmento cerrado por VAD básico. Próximo paso: openWakeWord/Silero/Whisper.",
                true
            )
            onEvent("V2 VAD", "Fin voz · rms=${dbfs.format1()} dBFS · suelo=${noiseFloorDbfs.format1()} dBFS · ring=${ringBuffer.durationMs()}ms")
            Log.d(TAG, "[V2][VAD][END] activeMs=$segmentMs rms=${dbfs.format1()} ewma=${segmentEwma.format1()} peak=${segmentPeak.format1()} absDelta=${segmentDelta.format1()} floor=${noiseFloorDbfs.format1()} endThreshold=${endThreshold.format1()} ringMs=${ringBuffer.durationMs()}")
        }
    }

    private fun idleStateFor(dbfs: Float): String {
        val delta = dbfs - noiseFloorDbfs
        return when {
            !calibrated -> "Calibrando ambiente"
            dbfs >= -40.0f || delta >= 22.0f -> "Mucho ruido"
            dbfs >= -50.0f || delta >= 14.0f -> "Ruido"
            else -> "Escuchando audio"
        }
    }

    private fun updateNoiseFloor(currentFloor: Float, dbfs: Float): Float {
        val delta = dbfs - currentFloor
        val alpha = when {
            delta < -2.0f -> 0.14f       // Ambient got quieter: follow quickly.
            delta <= 3.0f -> 0.045f      // Stable ambient: follow gently.
            delta <= 8.0f -> 0.006f      // Possible background increase: rise very slowly.
            else -> 0.0015f              // Likely speech/transient: do not learn it as noise.
        }
        return ((currentFloor * (1.0f - alpha)) + (dbfs * alpha)).coerceIn(-90.0f, -10.0f)
    }

    private fun publishTelemetryIfDue(state: String, dbfs: Float) {
        val now = System.currentTimeMillis()
        if (now - lastTelemetryAtMs >= 500L) {
            lastTelemetryAtMs = now
            HomeVoiceState.setV2PipelineTelemetry(context, state, dbfs, noiseFloorDbfs, vadActive, ringBuffer.durationMs())
            Log.d(TAG, "[V2][METRICS] state=$state rms=${dbfs.format1()} floor=${noiseFloorDbfs.format1()} vad=$vadActive calibrated=$calibrated ringMs=${ringBuffer.durationMs()}")
        }
    }

    private fun calculateDbfs(buffer: ShortArray, length: Int): Float {
        if (length <= 0) return -90f
        var sum = 0.0
        for (i in 0 until length) {
            val normalized = buffer[i].toDouble() / Short.MAX_VALUE.toDouble()
            sum += normalized * normalized
        }
        val rms = sqrt(sum / length.toDouble()).coerceAtLeast(1e-6)
        return (20.0 * log10(rms)).toFloat().coerceIn(-90f, 0f)
    }

    private fun Float.format1(): String = String.format(java.util.Locale.US, "%.1f", this)
}

private class PcmRingBuffer(private val capacitySamples: Int) {
    private val data = ShortArray(capacitySamples)
    private var writeIndex = 0
    private var storedSamples = 0

    @Synchronized
    fun write(buffer: ShortArray, length: Int) {
        val safeLength = length.coerceIn(0, buffer.size)
        for (i in 0 until safeLength) {
            data[writeIndex] = buffer[i]
            writeIndex = (writeIndex + 1) % capacitySamples
            if (storedSamples < capacitySamples) storedSamples += 1
        }
    }

    @Synchronized
    fun durationMs(sampleRate: Int = 16_000): Int {
        return (storedSamples * 1000L / sampleRate).toInt()
    }

    @Synchronized
    fun snapshotLast(samples: Int): ShortArray {
        val count = samples.coerceAtMost(storedSamples).coerceAtLeast(0)
        val out = ShortArray(count)
        val start = (writeIndex - count + capacitySamples) % capacitySamples
        for (i in 0 until count) {
            out[i] = data[(start + i) % capacitySamples]
        }
        return out
    }
}
