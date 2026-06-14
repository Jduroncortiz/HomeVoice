package com.homeserver.homevoice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

    private val mainHandler = Handler(Looper.getMainLooper())

    private var bestPartialResult: String = ""
    private var startGeneration = 0
    private var pendingStart: Runnable? = null
    private var startedAtMs = 0L
    private var readyAtMs = 0L
    private var speechBeganAtMs = 0L
    private var lastPartialAtMs = 0L
    private var maxRmsDb = Float.NEGATIVE_INFINITY
    private var activeLanguageTag = HomeVoiceConfig.SPEECH_LANG_ES_ES
    private var earlyNoMatchProtectUntilMs = 0L
    private var earlyNoMatchProtectLabel = ""

    /**
     * Guard after recognizer.cancel(). Some Samsung / Google recognizer builds lose the
     * first utterance if startListening() is called immediately after cancel() or just after
     * another microphone client released the input stream.
     */
    private val cancelToStartGuardMs = 150L

    init {
        recognizer.setRecognitionListener(this)
    }

    fun startListening(
        languageTag: String = HomeVoiceConfig.SPEECH_LANG_ES_ES,
        earlyNoMatchProtectUntilMs: Long = 0L,
        earlyNoMatchProtectLabel: String = ""
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorMessage("No hay servicio de reconocimiento de voz disponible en este teléfono.")
            return
        }

        startGeneration += 1
        val generation = startGeneration
        activeLanguageTag = languageTag
        this.earlyNoMatchProtectUntilMs = earlyNoMatchProtectUntilMs
        this.earlyNoMatchProtectLabel = earlyNoMatchProtectLabel

        pendingStart?.let { mainHandler.removeCallbacks(it) }
        pendingStart = null

        bestPartialResult = ""
        startedAtMs = 0L
        readyAtMs = 0L
        speechBeganAtMs = 0L
        lastPartialAtMs = 0L
        maxRmsDb = Float.NEGATIVE_INFINITY

        val remainingProtectionMs = (earlyNoMatchProtectUntilMs - System.currentTimeMillis()).coerceAtLeast(0L).toInt()
        val minSpeechMs = maxOf(1600, remainingProtectionMs.coerceAtMost(5000))
        val completeSilenceMs = maxOf(900, (remainingProtectionMs / 2).coerceAtMost(2500).toInt())
        val possibleSilenceMs = maxOf(650, (remainingProtectionMs / 3).coerceAtMost(1800).toInt())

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
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)

            /*
             * Perfil rápido para órdenes domésticas cortas. Estos extras son sugerencias:
             * muchos reconocedores Android los ignoran parcialmente, pero bajarlos reduce
             * esperas innecesarias cuando la frase ya terminó.
             */
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, minSpeechMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, completeSilenceMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, possibleSilenceMs)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Di el comando completo")
        }

        try {
            recognizer.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "cancel before start failed", e)
        }

        val delayedStart = Runnable {
            if (generation != startGeneration) {
                Log.d(TAG, "[RECOGNITION][ANDROID][START_SKIPPED] stale generation=$generation current=$startGeneration")
                return@Runnable
            }

            try {
                startedAtMs = System.currentTimeMillis()
                val protectRemaining = (this.earlyNoMatchProtectUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)
                Log.d(TAG, "[RECOGNITION][ANDROID][START] language=$languageTag guardMs=$cancelToStartGuardMs minMs=$minSpeechMs completeSilenceMs=$completeSilenceMs possibleSilenceMs=$possibleSilenceMs protectRemainingMs=$protectRemaining")
                HomeVoiceState.appendRuntimeEvent(context, "Android inicia", "Idioma $languageTag · guardia ${cancelToStartGuardMs}ms · protegido ${protectRemaining}ms")
                onStatus("Escuchando comando con Android ($languageTag)...")
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "startListening failed", e)
                onErrorMessage("No he podido iniciar el reconocimiento de voz: ${e.message}")
            }
        }

        pendingStart = delayedStart
        mainHandler.postDelayed(delayedStart, cancelToStartGuardMs)
    }

    fun extendEarlyNoMatchProtection(untilMs: Long, label: String) {
        if (untilMs > earlyNoMatchProtectUntilMs) {
            earlyNoMatchProtectUntilMs = untilMs
            earlyNoMatchProtectLabel = label
            val remaining = (untilMs - System.currentTimeMillis()).coerceAtLeast(0L)
            Log.d(TAG, "[RECOGNITION][ANDROID][EARLY_CLOSE_PROTECT_EXTENDED] label=$label remainingMs=$remaining")
            HomeVoiceState.appendRuntimeEvent(context, "Android protegido", "$label · ${remaining}ms")
        }
    }

    fun stopListening() {
        startGeneration += 1
        earlyNoMatchProtectUntilMs = 0L
        earlyNoMatchProtectLabel = ""
        pendingStart?.let { mainHandler.removeCallbacks(it) }
        pendingStart = null
        try {
            recognizer.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "stopListening failed", e)
        }
    }

    fun cancelListening() {
        startGeneration += 1
        earlyNoMatchProtectUntilMs = 0L
        earlyNoMatchProtectLabel = ""
        pendingStart?.let { mainHandler.removeCallbacks(it) }
        pendingStart = null
        try {
            recognizer.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "cancelListening failed", e)
        }
    }

    fun destroy() {
        startGeneration += 1
        earlyNoMatchProtectUntilMs = 0L
        earlyNoMatchProtectLabel = ""
        pendingStart?.let { mainHandler.removeCallbacks(it) }
        pendingStart = null
        try {
            recognizer.cancel()
            recognizer.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "destroy failed", e)
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {
        readyAtMs = System.currentTimeMillis()
        val latencyMs = if (startedAtMs > 0L) readyAtMs - startedAtMs else -1L
        Log.d(TAG, "[RECOGNITION][ANDROID][READY] latencyMs=$latencyMs")
        HomeVoiceState.appendRuntimeEvent(context, "Android listo", "Mic abierto en ${latencyMs}ms · si oyes Dime, puedes hablar casi seguido")
        onStatus("Listo para el comando.")
    }

    override fun onBeginningOfSpeech() {
        speechBeganAtMs = System.currentTimeMillis()
        val fromStartMs = if (startedAtMs > 0L) speechBeganAtMs - startedAtMs else -1L
        val fromReadyMs = if (readyAtMs > 0L) speechBeganAtMs - readyAtMs else -1L
        Log.d(TAG, "[RECOGNITION][ANDROID][SPEECH_BEGIN] fromStartMs=$fromStartMs fromReadyMs=$fromReadyMs")
        HomeVoiceState.appendRuntimeEvent(context, "Android detectó voz", "Inicio de frase · listo→voz ${fromReadyMs}ms")
        onStatus("Te estoy escuchando...")
    }

    override fun onRmsChanged(rmsdB: Float) {
        if (rmsdB > maxRmsDb) {
            maxRmsDb = rmsdB
        }
    }

    override fun onBufferReceived(buffer: ByteArray?) {
        // No hacemos nada todavía.
    }

    override fun onEndOfSpeech() {
        val now = System.currentTimeMillis()
        val durationMs = if (speechBeganAtMs > 0L) now - speechBeganAtMs else -1L
        val readyToEndMs = if (readyAtMs > 0L) now - readyAtMs else -1L
        val rmsText = if (maxRmsDb.isFinite()) "%.1f".format(maxRmsDb) else "-"
        Log.d(TAG, "[RECOGNITION][ANDROID][SPEECH_END] bestPartial=$bestPartialResult durationMs=$durationMs readyToEndMs=$readyToEndMs maxRms=$rmsText")
        if (bestPartialResult.isBlank()) {
            HomeVoiceState.appendRuntimeEvent(context, "Android fin sin parcial", "dur=${durationMs}ms · rmsMax=$rmsText")
        }
        onStatus("Procesando voz...")
    }

    override fun onError(error: Int) {
        val nowForProtection = System.currentTimeMillis()
        val remainingProtectionMs = earlyNoMatchProtectUntilMs - nowForProtection
        if (
            (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
            bestPartialResult.isBlank() &&
            remainingProtectionMs > 0L
        ) {
            val rmsText = if (maxRmsDb.isFinite()) "%.1f".format(maxRmsDb) else "-"
            Log.w(TAG, "[RECOGNITION][ANDROID][EARLY_CLOSE_RESTART] code=$error remainingMs=$remainingProtectionMs label=$earlyNoMatchProtectLabel maxRms=$rmsText")
            HomeVoiceState.appendRuntimeEvent(context, "Android cerró pronto", "Reabro escucha · quedan ${remainingProtectionMs}ms · rms=$rmsText")
            mainHandler.postDelayed({
                if (System.currentTimeMillis() < earlyNoMatchProtectUntilMs) {
                    startListening(
                        languageTag = activeLanguageTag,
                        earlyNoMatchProtectUntilMs = earlyNoMatchProtectUntilMs,
                        earlyNoMatchProtectLabel = earlyNoMatchProtectLabel
                    )
                } else {
                    onErrorMessage("No he entendido el comando.")
                }
            }, 80L)
            return
        }

        /*
         * A veces Android lanza ERROR_NO_MATCH aunque sí hubiese un resultado parcial útil.
         * En ese caso usamos el mejor parcial.
         */
        if (
            (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
            bestPartialResult.isNotBlank()
        ) {
            Log.w(TAG, "[RECOGNITION][ANDROID][FALLBACK_PARTIAL_AFTER_ERROR] text=$bestPartialResult")
            HomeVoiceState.appendRuntimeEvent(context, "Android usa parcial", bestPartialResult.take(120))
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

        val now = System.currentTimeMillis()
        val fromStartMs = if (startedAtMs > 0L) now - startedAtMs else -1L
        val readyMs = if (readyAtMs > 0L) readyAtMs - startedAtMs else -1L
        val speechMs = if (speechBeganAtMs > 0L) now - speechBeganAtMs else -1L
        val rmsText = if (maxRmsDb.isFinite()) "%.1f".format(maxRmsDb) else "-"
        Log.w(TAG, "[RECOGNITION][ANDROID][ERROR] code=$error message=$message bestPartial=$bestPartialResult fromStartMs=$fromStartMs readyLatencyMs=$readyMs speechMs=$speechMs maxRms=$rmsText")
        HomeVoiceState.appendRuntimeEvent(context, "Android error", "$message · parcial: ${bestPartialResult.take(80)} · rms=$rmsText")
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

        val elapsedMs = if (startedAtMs > 0L) System.currentTimeMillis() - startedAtMs else -1L
        Log.d(TAG, "[RECOGNITION][ANDROID][FINAL_CANDIDATES] $candidates elapsedMs=$elapsedMs")
        Log.d(TAG, "[RECOGNITION][ANDROID][SELECTED] $bestMatch")
        HomeVoiceState.appendRuntimeEvent(context, "Android detectó", "${bestMatch.take(100)} · ${elapsedMs}ms")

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

            lastPartialAtMs = System.currentTimeMillis()
            val elapsedMs = if (startedAtMs > 0L) lastPartialAtMs - startedAtMs else -1L
            Log.d(TAG, "[RECOGNITION][ANDROID][PARTIAL] candidates=$matches selected=$partial best=$bestPartialResult elapsedMs=$elapsedMs")
            onStatus("Oyendo: $partial")
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {
        // No hacemos nada todavía.
    }
}