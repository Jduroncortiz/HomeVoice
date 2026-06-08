package com.homeserver.homevoice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

class HomeVoiceSpeechRecognizer(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onTextRecognized: (String) -> Unit,
    private val onErrorMessage: (String) -> Unit
) : RecognitionListener {

    companion object {
        private const val TAG = "HomeVoiceSpeech"
    }

    private val recognizer: SpeechRecognizer =
        SpeechRecognizer.createSpeechRecognizer(context.applicationContext)

    private var bestPartialResult: String = ""

    init {
        recognizer.setRecognitionListener(this)
    }

    fun startListening(languageTag: String = HomeVoiceConfig.SPEECH_LANG_ES_ES) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorMessage("No hay servicio de reconocimiento de voz disponible en este teléfono.")
            return
        }

        bestPartialResult = ""

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )

            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

            /*
             * Importante:
             * Antes estos tiempos eran demasiado agresivos.
             * Eso hacía que frases como "enciende el aire acondicionado"
             * acabaran como "enciende el aire".
             */
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3500)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800)

            /*
             * Esto intenta evitar que Android use un modo demasiado corto.
             */
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Di el comando completo")
        }

        try {
            recognizer.cancel()
            onStatus("Escuchando comando con Android ($languageTag)...")
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "startListening failed", e)
            onErrorMessage("No he podido iniciar el reconocimiento de voz: ${e.message}")
        }
    }

    fun stopListening() {
        try {
            recognizer.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "stopListening failed", e)
        }
    }

    fun cancelListening() {
        try {
            recognizer.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "cancelListening failed", e)
        }
    }

    fun destroy() {
        try {
            recognizer.cancel()
            recognizer.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "destroy failed", e)
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {
        onStatus("Listo. Di el comando completo.")
    }

    override fun onBeginningOfSpeech() {
        onStatus("Te estoy escuchando...")
    }

    override fun onRmsChanged(rmsdB: Float) {
        // No hacemos nada todavía.
    }

    override fun onBufferReceived(buffer: ByteArray?) {
        // No hacemos nada todavía.
    }

    override fun onEndOfSpeech() {
        onStatus("Procesando voz...")
    }

    override fun onError(error: Int) {
        /*
         * A veces Android lanza ERROR_NO_MATCH aunque sí hubiese un resultado parcial útil.
         * En ese caso usamos el mejor parcial.
         */
        if (
            (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
            bestPartialResult.isNotBlank()
        ) {
            Log.w(TAG, "Using partial result after error: $bestPartialResult")
            onTextRecognized(bestPartialResult)
            return
        }

        val message = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Error de audio."
            SpeechRecognizer.ERROR_CLIENT -> "Error del cliente de reconocimiento."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono."
            SpeechRecognizer.ERROR_NETWORK -> "Error de red durante el reconocimiento."
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Tiempo de espera de red agotado."
            SpeechRecognizer.ERROR_NO_MATCH -> "No he entendido el comando."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El reconocedor de voz está ocupado."
            SpeechRecognizer.ERROR_SERVER -> "Error del servicio de reconocimiento."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No he oído ningún comando."
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Demasiadas solicitudes de reconocimiento."
            else -> "Error de reconocimiento de voz: $error"
        }

        Log.w(TAG, message)
        onErrorMessage(message)
    }

    override fun onResults(results: Bundle?) {
        val finalMatches =
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?: arrayListOf()

        val candidates = mutableListOf<String>()

        candidates.addAll(finalMatches.map { it.trim() })

        if (bestPartialResult.isNotBlank()) {
            candidates.add(bestPartialResult.trim())
        }

        /*
         * Elegimos el candidato con más palabras.
         * Esto ayuda cuando el resultado final pierde la última palabra
         * pero el parcial sí la tenía.
         */
        val bestMatch = candidates
            .filter { it.isNotBlank() }
            .maxWithOrNull(
                compareBy<String> { it.split(Regex("\\s+")).size }
                    .thenBy { it.length }
            )

        if (bestMatch.isNullOrBlank()) {
            onErrorMessage("No he entendido el comando.")
            return
        }

        Log.d(TAG, "Recognized final candidates: $candidates")
        Log.d(TAG, "Selected: $bestMatch")

        onTextRecognized(bestMatch)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches =
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?: return

        val partial = matches
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .maxWithOrNull(
                compareBy<String> { it.split(Regex("\\s+")).size }
                    .thenBy { it.length }
            )

        if (!partial.isNullOrBlank()) {
            if (
                partial.split(Regex("\\s+")).size > bestPartialResult.split(Regex("\\s+")).size ||
                partial.length > bestPartialResult.length
            ) {
                bestPartialResult = partial
            }

            onStatus("Oyendo: $partial")
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {
        // No hacemos nada todavía.
    }
}