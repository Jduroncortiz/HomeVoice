package com.homeserver.homevoice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class HomeVoiceSpeaker(context: Context) : TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "HomeVoiceSpeaker"
    }

    private val appContext = context.applicationContext
    private var ready = false
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()
    private val tts = TextToSpeech(appContext, this)

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("es", "ES"))

            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )

            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    // Nothing needed.
                }

                override fun onDone(utteranceId: String?) {
                    utteranceId?.let {
                        callbacks.remove(it)?.invoke()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    utteranceId?.let {
                        callbacks.remove(it)?.invoke()
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    utteranceId?.let {
                        callbacks.remove(it)?.invoke()
                    }
                }
            })

            ready = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED

            applyConfiguredVoiceStyle()

            Log.d(TAG, "TextToSpeech ready=$ready")
        } else {
            ready = false
            Log.e(TAG, "TextToSpeech init failed")
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!ready) {
            Log.w(TAG, "TTS not ready yet")
            onDone?.invoke()
            return
        }

        applyConfiguredVoiceStyle()

        val utteranceId = "homevoice_${System.currentTimeMillis()}_${UUID.randomUUID()}"

        if (onDone != null) {
            callbacks[utteranceId] = onDone
        }

        tts.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            utteranceId
        )
    }

    fun shutdown() {
        callbacks.clear()
        tts.stop()
        tts.shutdown()
    }

    private fun applyConfiguredVoiceStyle() {
        val style = HomeVoiceConfig.getTtsVoiceStyle(appContext)

        val candidate = findBestVoiceForStyle(style)
        if (candidate != null) {
            val result = tts.setVoice(candidate)
            Log.d(TAG, "TTS voice selected style=$style result=$result voice=${candidate.name}")
        } else {
            Log.d(TAG, "No specific TTS voice found for style=$style; using pitch fallback")
            tts.setLanguage(Locale("es", "ES"))
        }

        when (style) {
            HomeVoiceConfig.TTS_VOICE_MALE -> {
                tts.setPitch(0.82f)
                tts.setSpeechRate(0.98f)
            }
            HomeVoiceConfig.TTS_VOICE_CHILD -> {
                tts.setPitch(1.30f)
                tts.setSpeechRate(1.06f)
            }
            else -> {
                tts.setPitch(1.00f)
                tts.setSpeechRate(1.00f)
            }
        }
    }

    private fun findBestVoiceForStyle(style: String): Voice? {
        val voices = try {
            tts.voices ?: return null
        } catch (e: Exception) {
            Log.w(TAG, "Cannot read TTS voices", e)
            return null
        }

        val spanishVoices = voices
            .filter { voice ->
                val language = voice.locale?.language?.lowercase(Locale.ROOT).orEmpty()
                val name = normalize(voice.name)
                language == "es" || name.contains("spanish") || name.contains("spa") || name.contains("es_") || name.contains("es-")
            }
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )

        if (spanishVoices.isEmpty()) {
            return null
        }

        val keywords = when (style) {
            HomeVoiceConfig.TTS_VOICE_MALE -> listOf(
                "male", "mascul", "hombre", "man", "varon", "masc"
            )
            HomeVoiceConfig.TTS_VOICE_CHILD -> listOf(
                "child", "kid", "boy", "girl", "nino", "nina", "infant", "childish"
            )
            else -> listOf(
                "female", "fem", "mujer", "woman", "hembra"
            )
        }

        return spanishVoices.firstOrNull { voice ->
            val haystack = buildString {
                append(normalize(voice.name))
                append(' ')
                append(voice.features?.joinToString(" ") { normalize(it) }.orEmpty())
            }
            keywords.any { keyword -> haystack.contains(keyword) }
        }
    }

    private fun normalize(input: String): String {
        val lower = input.lowercase(Locale.ROOT).trim()
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9_\\-\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
