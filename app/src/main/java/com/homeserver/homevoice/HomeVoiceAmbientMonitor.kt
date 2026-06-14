package com.homeserver.homevoice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

class HomeVoiceAmbientMonitor(
    private val context: Context,
    private val onAmbientChanged: (profile: String, dbfs: Double) -> Unit,
    private val onAmbientSample: (profile: String, dbfs: Double) -> Unit = { _, _ -> }
) {
    companion object {
        private const val TAG = "HomeVoiceAmbient"
        private const val SAMPLE_RATE = 16000
        private const val SAMPLE_SECONDS = 1
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var running = false

    @Volatile
    private var measuring = false

    private var currentProfile = HomeVoiceConfig.AMBIENT_PROFILE_QUIET
    private var quietCandidateCount = 0

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (!running) return

            if (HomeVoiceConfig.getAdaptiveWakeEnabled(context)) {
                measureOnceAsync()
            }

            val nextDelayMs = HomeVoiceConfig.getAmbientSampleIntervalSeconds(context)
                .coerceIn(3, 120)
                .toLong() * 1000L

            mainHandler.postDelayed(this, nextDelayMs)
        }
    }

    fun start() {
        if (running) return

        running = true
        currentProfile = HomeVoiceState.getAmbientWakeProfile(context)
        quietCandidateCount = 0

        mainHandler.postDelayed(loopRunnable, 1500L)
        Log.d(TAG, "Ambient monitor started")
    }

    fun stop() {
        running = false
        measuring = false
        mainHandler.removeCallbacks(loopRunnable)
        Log.d(TAG, "Ambient monitor stopped")
    }

    private fun measureOnceAsync() {
        if (measuring) return

        measuring = true

        Thread {
            try {
                val dbfs = measureDbfs()

                if (dbfs != null) {
                    val rawProfile = classify(dbfs)
                    val stableProfile = stabilize(rawProfile)

                    HomeVoiceState.setAmbientLevelDbfs(context, dbfs.toFloat())
                    onAmbientSample(stableProfile, dbfs)

                    if (stableProfile != currentProfile) {
                        currentProfile = stableProfile
                        HomeVoiceState.setAmbientWakeProfile(context, stableProfile)
                        Log.d(TAG, "Ambient profile changed: profile=$stableProfile dbfs=$dbfs")
                        onAmbientChanged(stableProfile, dbfs)
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "No RECORD_AUDIO permission for ambient monitor", e)
            } catch (e: Exception) {
                Log.w(TAG, "Ambient measurement failed", e)
            } finally {
                measuring = false
            }
        }.start()
    }

    private fun classify(dbfs: Double): String {
        val veryNoisyThreshold = HomeVoiceConfig.getAmbientVeryNoisyDbfs(context).toDouble()
        val noisyThreshold = HomeVoiceConfig.getAmbientNoisyDbfs(context).toDouble()

        return when {
            dbfs >= veryNoisyThreshold -> HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY
            dbfs >= noisyThreshold -> HomeVoiceConfig.AMBIENT_PROFILE_NOISY
            else -> HomeVoiceConfig.AMBIENT_PROFILE_QUIET
        }
    }

    private fun stabilize(rawProfile: String): String {
        // We climb to stricter profiles immediately. We recover to QUIET only after
        // two consecutive quiet samples, so a short pause in a film does not instantly
        // make wake detection sensitive again.
        return if (rawProfile == HomeVoiceConfig.AMBIENT_PROFILE_QUIET) {
            quietCandidateCount += 1
            if (quietCandidateCount >= 2) {
                HomeVoiceConfig.AMBIENT_PROFILE_QUIET
            } else {
                currentProfile
            }
        } else {
            quietCandidateCount = 0
            rawProfile
        }
    }

    private fun measureDbfs(): Double? {
        val minBufferBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (minBufferBytes <= 0) {
            Log.w(TAG, "Invalid AudioRecord min buffer size: $minBufferBytes")
            return null
        }

        val sampleCount = SAMPLE_RATE * SAMPLE_SECONDS
        val bufferSamples = ShortArray(1024)
        val bufferBytes = max(minBufferBytes, sampleCount * 2)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes
        )

        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.w(TAG, "Ambient AudioRecord not initialized")
                return null
            }

            recorder.startRecording()

            var samplesRead = 0
            var sumSquares = 0.0

            while (running && samplesRead < sampleCount) {
                val read = recorder.read(bufferSamples, 0, bufferSamples.size)

                if (read <= 0) {
                    break
                }

                for (i in 0 until read) {
                    val normalized = bufferSamples[i] / 32768.0
                    sumSquares += normalized * normalized
                }

                samplesRead += read
            }

            if (samplesRead <= 0) {
                return null
            }

            val rms = sqrt(sumSquares / samplesRead).coerceAtLeast(0.000001)
            return 20.0 * log10(rms)
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }

            recorder.release()
        }
    }
}
