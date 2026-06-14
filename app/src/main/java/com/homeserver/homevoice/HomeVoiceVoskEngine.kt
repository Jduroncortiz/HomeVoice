package com.homeserver.homevoice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.text.Normalizer

class HomeVoiceVoskEngine(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onWakeDetected: (String?) -> Unit,
    private val onCommand: (String) -> Unit,
    private val onNoCommandHeard: () -> Unit,
    private val onErrorMessage: (String) -> Unit
) : RecognitionListener {

    companion object {
        private const val TAG = "HomeVoiceVosk"
        private const val MODEL_ASSET_FOLDER = "model-es"
        private const val MODEL_OUTPUT_FOLDER = "model-es"
        private const val SAMPLE_RATE = 16000.0f
    }

    private enum class Mode {
        IDLE,
        WAKE,
        COMMAND
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speechService: SpeechService? = null

    private var loading = false
    private var mode = Mode.IDLE

    private var bestCommandCandidate = ""
    private var finishCommandRunnable: Runnable? = null
    private var maxCommandTimeoutRunnable: Runnable? = null

    fun initializeAndStart() {
        if (model != null) {
            startWakeListening()
            return
        }

        if (loading) {
            Log.d(TAG, "Model already loading")
            return
        }

        loading = true
        onStatus("Cargando modelo Vosk offline...")

        StorageService.unpack(
            context,
            MODEL_ASSET_FOLDER,
            MODEL_OUTPUT_FOLDER,
            { loadedModel ->
                loading = false
                model = loadedModel
                Log.d(TAG, "Vosk model loaded")
                onStatus("Modelo Vosk cargado. Escuchando palabra de activación.")
                startWakeListening()
            },
            { exception ->
                loading = false
                Log.e(TAG, "Failed to load Vosk model", exception)
                onErrorMessage("No he podido cargar el modelo Vosk: ${exception.message}")
            }
        )
    }

    fun startWakeListening() {
        if (model == null) {
            initializeAndStart()
            return
        }

        bestCommandCandidate = ""

        val baseWakePhrases = buildWakeGrammarPhrases()

        val wakeGrammar = toVoskGrammarJson(
            phrases = baseWakePhrases,
            includeUnknown = false
        )

        Log.d(TAG, "Starting wake listener")
        Log.d(TAG, "Wake grammar: $wakeGrammar")

        startListening(
            newMode = Mode.WAKE,
            grammar = wakeGrammar
        )

        val primaryWake = getWakePhrases().firstOrNull() ?: "oye casa"
        val profile = HomeVoiceState.getAmbientWakeProfile(context)
        val effectiveSensitivity = getEffectiveWakeSensitivity()
        onStatus("Escuchando: $primaryWake · ambiente=$profile · sensibilidad=$effectiveSensitivity")
    }

    fun startCommandListening() {
        if (model == null) {
            onErrorMessage("El modelo Vosk todavía no está cargado.")
            return
        }

        bestCommandCandidate = ""

        val baseCommandPhrases = buildCommandGrammarPhrases()
        val extraCommandPhrases = HomeVoiceConfig.getExtraPhrasesList(context).mapNotNull { phrase ->
            val clean = stripWakePrefix(normalize(phrase))
            clean.ifBlank { null }
        }

        val followUpEndCommandPhrases = HomeVoiceConfig.getFollowUpEndPhrasesList(context).mapNotNull { phrase ->
            val clean = normalize(phrase)
            clean.ifBlank { null }
        }

        val commandGrammar = toVoskGrammarJson(
            phrases = baseCommandPhrases + extraCommandPhrases + followUpEndCommandPhrases,
            includeUnknown = true
        )

        Log.d(TAG, "Starting command listener")
        Log.d(TAG, "Command grammar: $commandGrammar")

        startListening(
            newMode = Mode.COMMAND,
            grammar = commandGrammar
        )

        onStatus("Dime el comando.")

        maxCommandTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        maxCommandTimeoutRunnable = Runnable {
            if (mode == Mode.COMMAND) {
                Log.d(TAG, "Max command timeout")
                finishCommandFromBestCandidate()
            }
        }

        val maxWaitMs = HomeVoiceConfig.getCommandMaxWaitMs(context).toLong()
        HomeVoiceState.setRuntimeTimer(
            context = context,
            timerName = "#7 Vosk: máximo escuchando comando",
            timerEndMs = System.currentTimeMillis() + maxWaitMs,
            title = "Escuchando comando",
            detail = "Vosk offline: límite máximo activo",
            listening = true
        )

        mainHandler.postDelayed(
            maxCommandTimeoutRunnable!!,
            maxWaitMs
        )
    }

    fun stopListeningOnly() {
        stopCurrentListening()
        HomeVoiceState.setRuntimeState(context, "Escucha detenida", "Vosk no está escuchando", false)
        onStatus("Escucha detenida.")
    }

    private fun startListening(newMode: Mode, grammar: String?) {
        val loadedModel = model ?: return

        stopCurrentListening()

        try {
            recognizer?.close()

            recognizer = if (grammar == null) {
                Recognizer(loadedModel, SAMPLE_RATE)
            } else {
                Recognizer(loadedModel, SAMPLE_RATE, grammar)
            }

            speechService = SpeechService(recognizer, SAMPLE_RATE)
            mode = newMode
            speechService?.startListening(this)

            Log.d(TAG, "Listening started. mode=$mode")
        } catch (e: Exception) {
            mode = Mode.IDLE
            Log.e(TAG, "Failed to start listening", e)
            onErrorMessage("No he podido iniciar Vosk: ${e.message}")
        }
    }

    private fun stopCurrentListening() {
        finishCommandRunnable?.let { mainHandler.removeCallbacks(it) }
        finishCommandRunnable = null

        maxCommandTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        maxCommandTimeoutRunnable = null

        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop SpeechService", e)
        }

        speechService = null
        mode = Mode.IDLE
    }

    fun shutdown() {
        stopCurrentListening()

        try {
            recognizer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to close recognizer", e)
        }

        recognizer = null

        try {
            model?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to close model", e)
        }

        model = null
    }

    override fun onPartialResult(hypothesis: String) {
        val text = extractText(hypothesis, "partial")
        if (text.isBlank()) return

        Log.d(TAG, "[RECOGNITION][VOSK][PARTIAL][mode=$mode] $text")

        when (mode) {
            Mode.WAKE -> {
                // Do not wake on partial results. Partials cause too many false activations
                // when a movie, phone call, or normal conversation is audible.
                onStatus("Oyendo posible activación: $text")
            }

            Mode.COMMAND -> {
                updateBestCommand(text)
                scheduleCommandFinish()
                onStatus("Oyendo: $text")
            }

            Mode.IDLE -> Unit
        }
    }

    override fun onResult(hypothesis: String) {
        val text = extractText(hypothesis, "text")
        if (text.isBlank()) return

        Log.d(TAG, "[RECOGNITION][VOSK][RESULT][mode=$mode] $text")
        HomeVoiceState.appendRuntimeEvent(context, "Vosk resultado", "${mode.name}: ${text.take(100)}")

        when (mode) {
            Mode.WAKE -> handleWakeText(text)
            Mode.COMMAND -> {
                updateBestCommand(text)
                scheduleCommandFinish()
                onStatus("Detectado: $text")
            }

            Mode.IDLE -> Unit
        }
    }

    override fun onFinalResult(hypothesis: String) {
        val text = extractText(hypothesis, "text")
        Log.d(TAG, "[RECOGNITION][VOSK][FINAL][mode=$mode] $text")
        if (text.isNotBlank()) {
            HomeVoiceState.appendRuntimeEvent(context, "Vosk final", "${mode.name}: ${text.take(100)}")
        }

        when (mode) {
            Mode.WAKE -> {
                if (text.isNotBlank()) {
                    handleWakeText(text)
                }
            }

            Mode.COMMAND -> {
                if (text.isNotBlank()) {
                    updateBestCommand(text)
                    scheduleCommandFinish()
                }
            }

            Mode.IDLE -> Unit
        }
    }

    override fun onError(exception: Exception) {
        Log.e(TAG, "Vosk error", exception)

        if (mode == Mode.COMMAND && bestCommandCandidate.isNotBlank()) {
            finishCommandFromBestCandidate()
            return
        }

        if (mode == Mode.COMMAND) {
            onNoCommandHeard()
            return
        }

        onErrorMessage("Error de Vosk: ${exception.message}")
    }

    override fun onTimeout() {
        Log.w(TAG, "Vosk timeout")

        if (mode == Mode.COMMAND) {
            finishCommandFromBestCandidate()
        }
    }

    private fun scheduleCommandFinish() {
        finishCommandRunnable?.let { mainHandler.removeCallbacks(it) }

        finishCommandRunnable = Runnable {
            if (mode == Mode.COMMAND) {
                finishCommandFromBestCandidate()
            }
        }

        val silenceDelayMs = HomeVoiceConfig.getCommandSilenceDelayMs(context).toLong()
        HomeVoiceState.setRuntimeTimer(
            context = context,
            timerName = "#6 Vosk: silencio para cerrar comando",
            timerEndMs = System.currentTimeMillis() + silenceDelayMs,
            title = "Escuchando comando",
            detail = "Vosk detectó habla; esperando silencio para cerrar",
            listening = true
        )

        mainHandler.postDelayed(
            finishCommandRunnable!!,
            silenceDelayMs
        )
    }

    private fun finishCommandFromBestCandidate() {
        val command = polishCommand(bestCommandCandidate.trim())

        stopCurrentListening()

        if (command.isBlank()) {
            Log.w(TAG, "No command candidate")
            onNoCommandHeard()
            return
        }

        HomeVoiceState.setRuntimeState(context, "Comando detectado", command, false)
        Log.d(TAG, "[RECOGNITION][VOSK][COMMAND_SELECTED] $command")
        onCommand(command)
    }

    private fun handleWakeText(text: String) {
        val normalized = normalize(text)
        val wakePhrases = getWakePhrases().sortedByDescending { it.length }
        val sensitivity = getEffectiveWakeSensitivity()
        val allowWakeWithCommand = getEffectiveAllowWakeWithCommand(sensitivity)

        for (wake in wakePhrases) {
            val trailingCommand = findWakeTrailingCommand(
                recognizedText = normalized,
                wakePhrase = wake,
                sensitivity = sensitivity,
                allowWakeWithCommand = allowWakeWithCommand
            ) ?: continue

            Log.d(
                TAG,
                "Wake detected: $wake, sensitivity=$sensitivity, allowWakeWithCommand=$allowWakeWithCommand, trailing=$trailingCommand"
            )

            stopCurrentListening()

            if (trailingCommand.isBlank()) {
                onWakeDetected(null)
            } else {
                onWakeDetected(polishCommand(trailingCommand))
            }

            return
        }

        Log.d(
            TAG,
            "[RECOGNITION][VOSK][WAKE_REJECTED] text=$normalized sensitivity=$sensitivity allowWakeWithCommand=$allowWakeWithCommand phrases=$wakePhrases"
        )
        HomeVoiceState.appendRuntimeEvent(context, "Wake rechazado", normalized.take(100))
    }

    private fun findWakeTrailingCommand(
        recognizedText: String,
        wakePhrase: String,
        sensitivity: String,
        allowWakeWithCommand: Boolean
    ): String? {
        val wakeWordCount = wakePhrase.split(Regex("\\s+")).count { it.isNotBlank() }

        return when (sensitivity) {
            HomeVoiceConfig.WAKE_SENSITIVITY_FLEXIBLE -> {
                if (allowWakeWithCommand) {
                    val index = recognizedText.indexOf(wakePhrase)
                    if (index >= 0) {
                        recognizedText.substring(index + wakePhrase.length).trim()
                    } else {
                        null
                    }
                } else if (recognizedText == wakePhrase) {
                    ""
                } else {
                    null
                }
            }

            HomeVoiceConfig.WAKE_SENSITIVITY_NORMAL -> {
                if (recognizedText == wakePhrase) {
                    ""
                } else if (allowWakeWithCommand && recognizedText.startsWith("$wakePhrase ")) {
                    recognizedText.removePrefix(wakePhrase).trim()
                } else {
                    null
                }
            }

            HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE -> {
                if (wakeWordCount < 3) {
                    null
                } else if (recognizedText == wakePhrase) {
                    ""
                } else if (allowWakeWithCommand && recognizedText.startsWith("$wakePhrase ")) {
                    recognizedText.removePrefix(wakePhrase).trim()
                } else {
                    null
                }
            }

            else -> {
                if (recognizedText == wakePhrase) "" else null
            }
        }
    }

    private fun updateBestCommand(text: String) {
        val clean = polishCommand(text)

        if (clean.isBlank()) {
            return
        }

        val currentWords = bestCommandCandidate
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .size

        val newWords = clean
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .size

        if (newWords > currentWords || clean.length > bestCommandCandidate.length) {
            bestCommandCandidate = clean
            Log.d(TAG, "[RECOGNITION][VOSK][BEST_COMMAND_CANDIDATE] $bestCommandCandidate")
        }
    }

    private fun polishCommand(input: String): String {
        var text = normalize(input)

        text = stripWakePrefix(text)

        text = text
            // Aire acondicionado
            .replace("a acondicionado", "aire acondicionado")
            .replace("el a condicionado", "el aire acondicionado")
            .replace("aire condicionados", "aire acondicionado")
            .replace("aire condiciones", "aire acondicionado")
            .replace("aire condiciones ado", "aire acondicionado")
            .replace("aire condiciona do", "aire acondicionado")
            .replace("aire condicionado", "aire acondicionado")
            .replace("el clima", "el aire acondicionado")
            .replace("clima", "aire acondicionado")

            // Sinónimos latinoamericanos comunes
            .replace("el abanico", "el ventilador")
            .replace("abanico", "ventilador")
            .replace("la lampara", "la luz")
            .replace("lampara", "luz")
            .replace("el foco", "la luz")
            .replace("foco", "luz")

            // Verbos sin artículo
            .replace("prende aire", "prende el aire")
            .replace("pon aire", "pon el aire")
            .replace("apaga aire", "apaga el aire")
            .replace("quita aire", "quita el aire")
            .replace("activa aire", "activa el aire")
            .replace("desactiva aire", "desactiva el aire")

            .replace("prende ventilador", "prende el ventilador")
            .replace("pon ventilador", "pon el ventilador")
            .replace("apaga ventilador", "apaga el ventilador")
            .replace("quita ventilador", "quita el ventilador")
            .replace("activa ventilador", "activa el ventilador")
            .replace("desactiva ventilador", "desactiva el ventilador")

            .replace("prende luz", "prende la luz")
            .replace("pon luz", "pon la luz")
            .replace("apaga luz", "apaga la luz")
            .replace("quita luz", "quita la luz")
            .replace("activa luz", "activa la luz")
            .replace("desactiva luz", "desactiva la luz")

            // Forma canónica para que el servidor reciba frases más consistentes.
            .replace("prende el aire", "enciende el aire")
            .replace("prende el ventilador", "enciende el ventilador")
            .replace("prende la luz", "enciende la luz")
            .replace("prende las luces", "enciende las luces")
            .replace("prender el aire", "enciende el aire")
            .replace("prender el ventilador", "enciende el ventilador")
            .replace("prender la luz", "enciende la luz")

        text = replaceSpanishTemperatureWords(text)

        return text
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun replaceSpanishTemperatureWords(input: String): String {
        var text = input

        val replacements = listOf(
            "veinte y nueve" to "29",
            "veinte y ocho" to "28",
            "veinte y siete" to "27",
            "veinte y seis" to "26",
            "veinte y cinco" to "25",
            "veinte y cuatro" to "24",
            "veinte y tres" to "23",
            "veinte y dos" to "22",
            "veinte y uno" to "21",

            "diez y nueve" to "19",
            "diez y ocho" to "18",
            "diez y siete" to "17",
            "diez y seis" to "16",

            "veintinueve" to "29",
            "veintiocho" to "28",
            "veintisiete" to "27",
            "veintiseis" to "26",
            "veinticinco" to "25",
            "veinticuatro" to "24",
            "veintitres" to "23",
            "veintidos" to "22",
            "veintiuno" to "21",

            "diecinueve" to "19",
            "dieciocho" to "18",
            "diecisiete" to "17",
            "dieciseis" to "16",

            "treinta" to "30",
            "veinte" to "20"
        )

        for ((word, number) in replacements) {
            text = text.replace(Regex("\\b$word\\b"), number)
        }

        return text
    }

    private fun extractText(jsonText: String, key: String): String {
        return try {
            JSONObject(jsonText).optString(key, "").trim()
        } catch (e: Exception) {
            ""
        }
    }

    private fun normalize(input: String): String {
        val lower = input.lowercase().trim()

        val noAccents = Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

        return noAccents
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun startsWithWakePhrase(input: String): Boolean {
        val text = normalize(input)
        return getWakePhrases().any { wake ->
            text == wake || text.startsWith("$wake ")
        }
    }

    private fun stripWakePrefix(input: String): String {
        var text = normalize(input)
        val wakePrefixes = getWakePhrases().sortedByDescending { it.length }

        for (prefix in wakePrefixes) {
            if (text == prefix) {
                return ""
            }

            if (text.startsWith("$prefix ")) {
                text = text.removePrefix(prefix).trim()
                break
            }
        }

        return text
    }

    private fun getEffectiveWakeSensitivity(): String {
        val configured = HomeVoiceConfig.getWakeSensitivity(context)

        if (!HomeVoiceConfig.getAdaptiveWakeEnabled(context)) {
            return configured
        }

        return when (HomeVoiceState.getAmbientWakeProfile(context)) {
            HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY -> HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE
            HomeVoiceConfig.AMBIENT_PROFILE_NOISY -> when (configured) {
                HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE -> HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE
                else -> HomeVoiceConfig.WAKE_SENSITIVITY_STRICT
            }
            else -> configured
        }
    }

    private fun getEffectiveAllowWakeWithCommand(sensitivity: String): Boolean {
        return HomeVoiceConfig.getAllowWakeWithCommand(context) &&
                sensitivity != HomeVoiceConfig.WAKE_SENSITIVITY_STRICT
    }

    private fun getWakePhrases(): List<String> {
        val sensitivity = getEffectiveWakeSensitivity()

        if (sensitivity == HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE) {
            return HomeVoiceConfig.getMovieWakePhrasesList(context)
                .map { normalize(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .filter { phrase ->
                    phrase.split(Regex("\\s+")).count { it.isNotBlank() } >= 3
                }
                .ifEmpty {
                    listOf(
                        "oye asistente de casa",
                        "sistema de casa escucha",
                        "casa inteligente escucha"
                    )
                }
        }

        return HomeVoiceConfig.getWakePhrasesList(context)
            .map { normalize(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .ifEmpty { listOf("oye asistente", "asistente escucha", "casa escucha") }
    }

    private fun buildWakeGrammarPhrases(): List<String> {
        val wakePhrases = getWakePhrases()
        val sensitivity = getEffectiveWakeSensitivity()
        val allowWakeWithCommand = getEffectiveAllowWakeWithCommand(sensitivity)

        if (!allowWakeWithCommand) {
            return wakePhrases
        }

        val commonCommands = buildCommandGrammarPhrases()
            .filterNot { phrase ->
                phrase == "pregunta" || phrase == "consulta" || phrase == "define" || phrase == "explica"
            }

        return wakePhrases + wakePhrases.flatMap { wake ->
            commonCommands.map { command -> "$wake $command" }
        }
    }

    private fun buildCommandGrammarPhrases(): List<String> {
        return listOf(
            // Aire acondicionado - encender
            "enciende el aire acondicionado",
            "enciende el aire",
            "pon el aire",
            "activa el aire",
            "prende el aire",
            "prender el aire",
            "enciende el clima",
            "prende el clima",
            "prender el clima",
            "pon el clima",
            "activa el clima",

            // Aire acondicionado - apagar
            "apaga el aire acondicionado",
            "apaga el aire",
            "quita el aire",
            "desactiva el aire",
            "apaga el clima",
            "quita el clima",
            "desactiva el clima",

            // Aire acondicionado - temperatura
            "sube el aire",
            "baja el aire",
            "sube la temperatura",
            "baja la temperatura",
            "sube el clima",
            "baja el clima",

            "pon el aire a dieciseis",
            "pon el aire a diecisiete",
            "pon el aire a dieciocho",
            "pon el aire a diecinueve",
            "pon el aire a veinte",
            "pon el aire a veintiuno",
            "pon el aire a veintidos",
            "pon el aire a veintitres",
            "pon el aire a veinticuatro",
            "pon el aire a veinticinco",

            "pon la temperatura a dieciseis",
            "pon la temperatura a diecisiete",
            "pon la temperatura a dieciocho",
            "pon la temperatura a diecinueve",
            "pon la temperatura a veinte",
            "pon la temperatura a veintiuno",
            "pon la temperatura a veintidos",
            "pon la temperatura a veintitres",
            "pon la temperatura a veinticuatro",
            "pon la temperatura a veinticinco",

            // Ventilador
            "enciende el ventilador",
            "enciende ventilador",
            "pon el ventilador",
            "activa el ventilador",
            "prende el ventilador",
            "prender el ventilador",
            "enciende el abanico",
            "prende el abanico",
            "prender el abanico",
            "pon el abanico",
            "activa el abanico",
            "apaga el ventilador",
            "apaga ventilador",
            "quita el ventilador",
            "desactiva el ventilador",
            "apaga el abanico",
            "quita el abanico",
            "desactiva el abanico",
            "sube el ventilador",
            "baja el ventilador",
            "pon el ventilador al minimo",
            "pon el ventilador al maximo",

            // Luz
            "enciende la luz",
            "enciende las luces",
            "prende la luz",
            "prende las luces",
            "prender la luz",
            "enciende la lampara",
            "prende la lampara",
            "enciende el foco",
            "prende el foco",
            "pon la luz",
            "pon las luces",
            "activa la luz",
            "activa las luces",
            "apaga la luz",
            "apaga las luces",
            "quita la luz",
            "quita las luces",
            "desactiva la luz",
            "desactiva las luces",
            "apaga la lampara",
            "quita la lampara",
            "apaga el foco",
            "quita el foco",

            // Enchufe
            "enciende el enchufe",
            "apaga el enchufe",

            // Cancelar / salir
            "olvidalo",
            "dejalo",
            "no importa",
            "cancela",
            "cancelar",
            "para",
            "para ya",
            "da igual",
            "nada",
            "mejor no",
            "cancelalo",
            "dejalo estar",
            "olvida eso",
            "no hagas nada",

            // Gracias y cierre durante follow-up
            "gracias",
            "muchas gracias",
            "gracias mil",
            "mil gracias",
            "te lo agradezco",
            "muy amable",
            "perfecto gracias",
            "vale gracias",
            "ok gracias",
            "no",
            "no gracias",
            "no muchas gracias",
            "no necesito nada mas",
            "no necesito mas",
            "gracias eso es todo",
            "muchas gracias eso es todo",
            "gracias eso era todo",
            "gracias nada mas",
            "nada mas gracias",
            "gracias ya esta",
            "ya esta gracias",
            "listo gracias",
            "eso es todo",
            "eso era todo",
            "nada mas",
            "ya esta",
            "listo",

            // Gemini / preguntas generales
            "tengo una pregunta",
            "quiero hacer una pregunta",
            "quiero preguntarte algo",
            "puedo hacer una pregunta",
            "puedo preguntarte algo",
            "te puedo preguntar algo",
            "tengo una duda",
            "quiero resolver una duda",
            "pregunta a gemini",
            "preguntale a gemini",
            "consulta a gemini",
            "busca en gemini",
            "pregunta a gpt",
            "preguntale a gpt",
            "consulta a gpt",
            "busca en gpt",
            "pregunta",
            "consulta",
            "que es",
            "que significa",
            "quien es",
            "quienes son",
            "cuando es",
            "donde esta",
            "donde queda",
            "como se",
            "como funciona",
            "cual es",
            "cuales son",
            "por que",
            "porque",
            "sabes si",
            "me puedes decir",
            "puedes decirme",
            "dime",
            "dime que es",
            "dime quien es",
            "dime cuando es",
            "dime donde esta",
            "dime como se",
            "define",
            "explica",
            "explicame",
            "cuentame",
            "cuanto es",

            // Hora local
            "que hora es",
            "que hora es ahora",
            "que horas son",
            "dime la hora",
            "me dices la hora",
            "puedes decirme la hora",
            "hora actual",
            "la hora",

            // Tiempo / clima directo, sin decir "tengo una pregunta"
            "que tiempo hace",
            "que tiempo hace hoy",
            "que tiempo hara hoy",
            "que tiempo hara manana",
            "que tiempo va a hacer hoy",
            "que tiempo va a hacer manana",
            "como esta el tiempo",
            "como esta el tiempo hoy",
            "como estara el tiempo hoy",
            "como estara el tiempo manana",
            "como esta el clima",
            "como esta el clima hoy",
            "como estara el clima manana",
            "tiempo de hoy",
            "tiempo de manana",
            "clima de hoy",
            "clima de manana"
        )
    }

    private fun toVoskGrammarJson(
        phrases: List<String>,
        includeUnknown: Boolean
    ): String {
        val cleanPhrases = phrases
            .map { normalize(it) }
            .filter { it.isNotBlank() }
            .filter { it != "unk" }
            .distinct()
            .toMutableList()

        if (includeUnknown) {
            cleanPhrases.add("[unk]")
        }

        return cleanPhrases.joinToString(
            prefix = "[",
            postfix = "]",
            separator = ","
        ) { phrase ->
            JSONObject.quote(phrase)
        }
    }
}
