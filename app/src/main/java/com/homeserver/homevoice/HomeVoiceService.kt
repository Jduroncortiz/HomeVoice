package com.homeserver.homevoice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import java.text.Normalizer
import java.time.LocalTime

class HomeVoiceService : Service() {

    companion object {
        private const val CHANNEL_ID = "homevoice_service_channel"
        private const val CHANNEL_NAME = "HomeVoice service"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "HomeVoiceService"
        private const val FOLLOW_UP_WINDOW_MS = 5000L
        private const val ANDROID_MIC_HANDOFF_GUARD_MS = 150L
        private const val ESTIMATED_DIME_DURATION_MS = 850L
        private const val ANDROID_DIME_PREARM_OFFSET_MS = 0L
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var speaker: HomeVoiceSpeaker? = null
    private var voskEngine: HomeVoiceVoskEngine? = null
    private var speechRecognizer: HomeVoiceSpeechRecognizer? = null
    private var ambientMonitor: HomeVoiceAmbientMonitor? = null
    private var voicePhrasesWebSocketClient: HomeVoiceVoicePhrasesWebSocketClient? = null
    private var audioRouter: HomeVoiceAudioRouter? = null
    private var v2AudioPipeline: HomeVoiceV2AudioPipeline? = null

    private var useBluetoothAudio = false
    private var serviceMode = HomeVoiceConfig.SERVICE_MODE_MANUAL
    private var remoteVoiceEnabled = true
    private var voiceActive = false
    private var nightStatus = "Manual"
    private var ambientProfile = HomeVoiceConfig.AMBIENT_PROFILE_QUIET
    private var ambientDbfs = -90.0
    private var inInteractiveSession = false

    private var autoCheckRunnable: Runnable? = null
    private var audioRouteCheckRunnable: Runnable? = null
    private var waitingForGeminiQuestion = false
    private var retryCount = 0
    private var followUpMode = false
    private var followUpTimeoutRunnable: Runnable? = null
    private var followUpDeadlineMs = 0L
    private var suppressNextAndroidSpeechError = false
    private var androidStartRunnable: Runnable? = null
    private var androidPrearmedForDime = false

    private val retryPrompts = listOf(
        "Perdón, ¿puedes repetir eso?",
        "¿Me lo repites?",
        "No te he oído bien, repítelo por favor.",
        "Perdona, no lo he entendido. Dímelo otra vez.",
        "Creo que no te he entendido bien. Repítelo, por favor.",
        "No estoy segura de haberlo entendido. ¿Puedes repetir?",
        "Otra vez, por favor.",
        "No he captado el comando. Dímelo de nuevo."
    )

    private val cancelReplies = listOf(
        "Sin problema",
        "De acuerdo, hasta ahora.",
        "Vale, lo dejamos.",
        "Entendido, cancelo la orden.",
        "De acuerdo. Vuelvo a escuchar.",
        "De acuerdo, cancelo.",
        "Entendido, no hago nada.",
        "Sin problema, vuelvo a esperar.",
        "De acuerdo, olvido este comando.",
        "Lo dejamos aquí.",
        "Vale, vuelvo al modo espera.",
        "De acuerdo, ya sabes donde estoy."
    )

    private val falseWakeReplies = listOf(
        "Creo que me he activado por error. Vuelvo a esperar.",
        "No he entendido nada claro. Vuelvo a esperar.",
        "Parece que no era para mí. Sigo escuchando la palabra de activación.",
        "No he captado ningún comando válido. Vuelvo al modo de espera."
    )

    private val thanksReplies = listOf(
        "No hay de qué.",
        "De nada.",
        "Con gusto.",
        "Para eso estoy.",
        "Un placer.",
        "Cuando quieras."
    )

    private val followUpOffers = listOf(
        "¿Necesitas algo más?",
        "¿Puedo ayudarte con algo más?",
        "¿Algo más?",
        "¿Quieres hacer otra cosa?",
        "¿Te ayudo con algo más?"
    )

    private val followUpEndReplies = listOf(
        "De acuerdo.",
        "Perfecto, lo dejamos aquí.",
        "Entendido, vuelvo al modo espera.",
        "Vale, hasta ahora.",
        "Muy bien, sigo esperando la palabra de activación.",
        "De acuerdo, aquí estaré."
    )

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate()")

        createNotificationChannel()

        audioRouter = HomeVoiceAudioRouter(this)
        speaker = HomeVoiceSpeaker(this)

        v2AudioPipeline = HomeVoiceV2AudioPipeline(
            context = applicationContext,
            onRuntimeState = { title, detail, listening ->
                mainHandler.post { runtimeState(title, detail, listening) }
            },
            onEvent = { title, detail ->
                mainHandler.post { HomeVoiceState.appendRuntimeEvent(this, title, detail) }
            }
        )

        ambientMonitor = HomeVoiceAmbientMonitor(
            context = applicationContext,
            onAmbientChanged = { profile, dbfs ->
                mainHandler.post {
                    handleAmbientProfileChanged(profile, dbfs)
                }
            },
            onAmbientSample = { profile, dbfs ->
                mainHandler.post {
                    ambientProfile = profile
                    ambientDbfs = dbfs
                    updateNotification()
                }
            }
        )

        voicePhrasesWebSocketClient = HomeVoiceVoicePhrasesWebSocketClient(
            serverUrlProvider = { HomeVoiceConfig.getServerUrl(this) },
            deviceIdProvider = { HomeVoiceConfig.getDeviceName(this).ifBlank { "HomeVoice" } },
            serviceEnabledProvider = { HomeVoiceConfig.getRemoteVoiceEnabled(this) },
            onRemoteServiceCommand = { enabled, source ->
                mainHandler.post {
                    handleRemoteVoiceServiceCommand(enabled, source)
                }
            },
            onSnapshot = { snapshot ->
                mainHandler.post {
                    applyVoicePhrasesSnapshot(snapshot, "websocket")
                }
            },
            onStatus = { message ->
                Log.d(TAG, message)
                HomeVoiceState.appendRuntimeEvent(this, "Frases servidor", message.take(120))
            }
        )

        speechRecognizer = HomeVoiceSpeechRecognizer(
            context = applicationContext,
            onStatus = { message ->
                Log.d(TAG, "Android speech status: $message")
            },
            onTextRecognized = { text ->
                mainHandler.post {
                    val cleaned = stripDimePromptEcho(text)
                    Log.d(TAG, "[RECOGNITION][SERVICE][ANDROID_RAW] $text")
                    if (cleaned != normalize(text)) {
                        Log.d(TAG, "[RECOGNITION][SERVICE][ANDROID_PROMPT_ECHO_STRIPPED] raw=$text cleaned=$cleaned")
                        HomeVoiceState.appendRuntimeEvent(this, "Android quitó eco", "raw=${text.take(60)} → ${cleaned.take(60)}")
                    }

                    HomeVoiceState.appendRuntimeEvent(this, "Android texto", text.take(120))

                    if (cleaned.isBlank()) {
                        Log.d(TAG, "[RECOGNITION][SERVICE][ANDROID_PROMPT_ONLY] raw=$text · reopen command capture without counting failure")
                        HomeVoiceState.appendRuntimeEvent(this, "Android solo oyó Dime", "Reabriendo escucha sin reintento")
                        mainHandler.postDelayed({
                            if (voiceActive) {
                                startCommandCapture()
                            }
                        }, 100L)
                        return@post
                    }

                    androidPrearmedForDime = false
                    handleRecognizedCommand(cleaned)
                }
            },
            onErrorMessage = { message ->
                mainHandler.post {
                    Log.w(TAG, "Android speech error: $message")

                    if (suppressNextAndroidSpeechError) {
                        suppressNextAndroidSpeechError = false
                        Log.d(TAG, "Ignoring Android speech error after intentional stop")
                        return@post
                    }

                    handleCommandNotUnderstood()
                }
            }
        )

        voskEngine = HomeVoiceVoskEngine(
            context = applicationContext,
            onStatus = { message ->
                Log.d(TAG, "Vosk status: $message")
                mainHandler.post {
                    if (voiceActive && !inInteractiveSession) {
                        if (message.contains("Escuchando", ignoreCase = true)) {
                            runtimeState(
                                title = "Escuchando activación",
                                detail = message,
                                listening = true
                            )
                        } else if (message.contains("Cargando", ignoreCase = true) || message.contains("modelo", ignoreCase = true)) {
                            runtimeState(
                                title = "Cargando escucha",
                                detail = message,
                                listening = false
                            )
                        }
                    }
                }
            },
            onWakeDetected = { trailingCommand ->
                mainHandler.post {
                    inInteractiveSession = true
                    cancelFollowUpWindow()
                    retryCount = 0
                    waitingForGeminiQuestion = false

                    if (trailingCommand.isNullOrBlank()) {
                        Log.d(TAG, "Wake detected. Asking for command.")
                        speakDimeThenStartListening()
                    } else {
                        Log.d(TAG, "[RECOGNITION][SERVICE][WAKE_TRAILING_COMMAND] $trailingCommand")
                        HomeVoiceState.appendRuntimeEvent(this, "Wake + comando", trailingCommand.take(120))
                        handleRecognizedCommand(trailingCommand)
                    }
                }
            },
            onCommand = { command ->
                mainHandler.post {
                    Log.d(TAG, "[RECOGNITION][SERVICE][VOSK_COMMAND_RAW] $command")
                    HomeVoiceState.appendRuntimeEvent(this, "Vosk comando", command.take(120))
                    handleRecognizedCommand(command)
                }
            },
            onNoCommandHeard = {
                mainHandler.post {
                    handleCommandNotUnderstood()
                }
            },
            onErrorMessage = { message ->
                mainHandler.post {
                    Log.w(TAG, message)
                    handleCommandNotUnderstood()
                }
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand()")

        serviceMode = HomeVoiceConfig.getServiceMode(this)
        remoteVoiceEnabled = HomeVoiceConfig.getRemoteVoiceEnabled(this)

        applyBestAvailableAudioRoute(restartWakeIfChanged = false)
        startAudioRouteController()
        startAmbientMonitor()
        refreshVoicePhrasesFromServer("service_start")
        startVoicePhrasesWebSocket()

        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        HomeVoiceState.setServiceRunning(this, true)
        HomeVoiceState.clearRuntimeEventLog(this)
        runtimeState("Servicio iniciado", "Preparando HomeVoice", false)
        Log.d(TAG, "startForeground() called")

        if (!remoteVoiceEnabled) {
            stopAutoController()
            nightStatus = "Control remoto: OFF"
            stopVoiceListeningOnly("remote switch is OFF")
        } else if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
            startAutoController()
        } else {
            stopAutoController()
            nightStatus = "Manual"
            ensureVoiceListeningActive("manual mode")
        }

        updateNotification()

        return START_STICKY
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy()")

        stopAutoController()
        stopAudioRouteController()
        stopAmbientMonitor()
        stopVoicePhrasesWebSocket()

        v2AudioPipeline?.shutdown()
        v2AudioPipeline = null

        voskEngine?.shutdown()
        voskEngine = null

        speechRecognizer?.destroy()
        speechRecognizer = null

        speaker?.shutdown()
        speaker = null

        audioRouter?.release()
        audioRouter = null

        HomeVoiceState.setServiceRunning(this, false)
        HomeVoiceState.setRuntimeState(this, "Servicio detenido", "HomeVoice no está escuchando", false)

        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.d(TAG, "onTaskRemoved()")
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    private fun refreshVoicePhrasesFromServer(reason: String) {
        val cleanUrl = HomeVoiceConfig.getServerUrl(this).trim()
        val cleanToken = HomeVoiceConfig.getToken(this).trim()

        if (cleanUrl.isBlank() || cleanToken.isBlank()) {
            Log.w(TAG, "Cannot sync voice phrases: missing server URL or token")
            HomeVoiceState.appendRuntimeEvent(this, "Frases servidor", "No sincronizo: falta URL o token")
            return
        }

        Thread {
            try {
                val snapshot = HomeVoiceApiClient.fetchVoicePhrasesSnapshot(
                    serverUrl = cleanUrl,
                    token = cleanToken
                )

                mainHandler.post {
                    applyVoicePhrasesSnapshot(snapshot, reason)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch voice phrases from server", e)
                mainHandler.post {
                    HomeVoiceState.appendRuntimeEvent(
                        this,
                        "Frases servidor",
                        "Error descargando frases: ${e.message ?: "desconocido"}"
                    )
                }
            }
        }.start()
    }

    private fun applyVoicePhrasesSnapshot(snapshot: org.json.JSONObject, source: String) {
        val saved = HomeVoiceRemotePhrases.saveSnapshot(this, snapshot)
        if (!saved) return

        val info = HomeVoiceRemotePhrases.getSnapshotInfo(this)
        val message = "${info.phraseCount} frases, ${info.fuzzyPhraseCount} fuzzy, v=${info.version.ifBlank { "-" }} ($source)"
        Log.d(TAG, "[RECOGNITION][REMOTE_PHRASES][SYNC] $message")
        HomeVoiceState.appendRuntimeEvent(this, "Frases servidor", message.take(120))
    }

    private fun startVoicePhrasesWebSocket() {
        voicePhrasesWebSocketClient?.start()
    }

    private fun stopVoicePhrasesWebSocket() {
        voicePhrasesWebSocketClient?.stop()
    }

    private fun handleRemoteVoiceServiceCommand(enabled: Boolean, source: String) {
        remoteVoiceEnabled = enabled
        HomeVoiceConfig.saveRemoteVoiceEnabled(this, enabled)
        HomeVoiceState.appendRuntimeEvent(
            this,
            "Control remoto",
            if (enabled) "Servidor pidió ON ($source)" else "Servidor pidió OFF ($source)"
        )
        Log.d(TAG, "[REMOTE_CONTROL][HOMEVOICE] applying enabled=$enabled source=$source")

        if (!enabled) {
            stopAutoController()
            nightStatus = "Control remoto: OFF"
            stopVoiceListeningOnly("remote command OFF")
            return
        }

        if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
            startAutoController()
        } else {
            nightStatus = "Manual"
            ensureVoiceListeningActive("remote command ON")
        }
    }

    private fun applyBestAvailableAudioRoute(restartWakeIfChanged: Boolean = true) {
        val wasUsingBluetooth = useBluetoothAudio

        val bluetoothActive = audioRouter?.useBluetoothAudio() ?: false

        if (bluetoothActive) {
            useBluetoothAudio = true
            Log.d(TAG, "Automatic audio route: Bluetooth hands-free selected")
        } else {
            useBluetoothAudio = false
            audioRouter?.usePhoneAudio()
            Log.d(TAG, "Automatic audio route: Samsung phone selected")
        }

        if (wasUsingBluetooth != useBluetoothAudio) {
            Log.d(TAG, "Audio route changed. bluetooth=$useBluetoothAudio")
            if (HomeVoiceState.isServiceRunning(this)) {
                updateNotification()
            }

            if (restartWakeIfChanged && voiceActive) {
                cancelFollowUpWindow()
                retryCount = 0
                waitingForGeminiQuestion = false
                stopAndroidCommandRecognizerQuietly()
                startWakeListeningNow("return to wake")
            }
        }
    }

    private fun startAudioRouteController() {
        stopAudioRouteController()

        audioRouteCheckRunnable = Runnable {
            applyBestAvailableAudioRoute(restartWakeIfChanged = true)
            startAudioRouteController()
        }

        mainHandler.postDelayed(audioRouteCheckRunnable!!, 5000L)
    }

    private fun stopAudioRouteController() {
        audioRouteCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        audioRouteCheckRunnable = null
    }

    private fun startAmbientMonitor() {
        if (!HomeVoiceConfig.getAdaptiveWakeEnabled(this)) {
            HomeVoiceState.setAmbientWakeProfile(this, HomeVoiceConfig.AMBIENT_PROFILE_QUIET)
            ambientProfile = HomeVoiceConfig.AMBIENT_PROFILE_QUIET
            ambientDbfs = HomeVoiceState.getAmbientLevelDbfs(this).toDouble()
            return
        }

        ambientProfile = HomeVoiceState.getAmbientWakeProfile(this)
        ambientDbfs = HomeVoiceState.getAmbientLevelDbfs(this).toDouble()
        ambientMonitor?.start()
    }

    private fun stopAmbientMonitor() {
        ambientMonitor?.stop()
    }

    private fun handleAmbientProfileChanged(profile: String, dbfs: Double) {
        ambientProfile = profile
        ambientDbfs = dbfs

        Log.d(TAG, "Ambient profile changed in service: profile=$profile dbfs=$dbfs interactive=$inInteractiveSession voiceActive=$voiceActive")

        updateNotification()

        if (voiceActive && !inInteractiveSession) {
            startWakeListeningNow("ambient profile changed to $profile")
        }
    }

    private fun startWakeListeningNow(reason: String) {
        if (!voiceActive) {
            Log.d(TAG, "Not starting wake because voiceActive=false. reason=$reason")
            return
        }

        inInteractiveSession = false
        stopAndroidCommandRecognizerQuietly()

        if (usesV2Engine()) {
            voskEngine?.stopListeningOnly()
            runtimeState(
                title = "HomeVoice 2.0: preparando pipeline",
                detail = "AudioRecord único + ring buffer. Wake/ASR reales se conectarán en las siguientes iteraciones.",
                listening = true
            )
            Log.d(TAG, "Starting HomeVoice 2.0 pipeline. reason=$reason ambient=$ambientProfile dbfs=$ambientDbfs")
            v2AudioPipeline?.start(reason)
            return
        }

        v2AudioPipeline?.stop("legacy wake requested")
        runtimeState(
            title = "Escuchando activación",
            detail = "Perfil ambiente: $ambientProfile · ${ambientDbfs.toInt()} dBFS",
            listening = true
        )
        Log.d(TAG, "Starting wake listening. reason=$reason ambient=$ambientProfile dbfs=$ambientDbfs")
        voskEngine?.startWakeListening()
    }

    private fun startAutoController() {
        stopAutoController()
        nightStatus = "Auto: comprobando modo noche"
        evaluateNightModeNow()
        scheduleNextAutoCheck()
    }

    private fun stopAutoController() {
        autoCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        autoCheckRunnable = null
    }

    private fun scheduleNextAutoCheck() {
        val delayMs = HomeVoiceConfig.getNightPollSeconds(this).toLong() * 1000L

        autoCheckRunnable = Runnable {
            if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                evaluateNightModeNow()
                scheduleNextAutoCheck()
            }
        }

        mainHandler.postDelayed(autoCheckRunnable!!, delayMs)
    }

    private fun evaluateNightModeNow() {
        val url = HomeVoiceConfig.getNightConfigUrl(this)

        Thread {
            try {
                val state = NightModeClient.fetch(url)

                mainHandler.post {
                    if (serviceMode != HomeVoiceConfig.SERVICE_MODE_AUTO) {
                        return@post
                    }
                    if (!remoteVoiceEnabled) {
                        nightStatus = "Control remoto: OFF"
                        stopVoiceListeningOnly("remote switch is OFF")
                        updateNotification()
                        return@post
                    }

                    nightStatus = if (!state.enabled) {
                        "Auto: modo noche desactivado; escucha activa"
                    } else if (state.inNightModeWindow) {
                        "Auto: pausado por modo noche ${state.start}-${state.end}"
                    } else {
                        "Auto: fuera de horario de modo noche; escucha activa"
                    }

                    if (state.shouldListen) {
                        ensureVoiceListeningActive("auto: allowed by night-mode config")
                    } else {
                        stopVoiceListeningOnly("auto: paused by night-mode window")
                    }

                    updateNotification()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Night mode check failed", e)

                mainHandler.post {
                    if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                        nightStatus = "Auto: error leyendo modo noche"
                        stopVoiceListeningOnly("auto night mode error")
                        updateNotification()
                    }
                }
            }
        }.start()
    }

    private fun ensureVoiceListeningActive(reason: String) {
        if (!remoteVoiceEnabled) {
            Log.d(TAG, "Not activating voice listener because remoteVoiceEnabled=false. reason=$reason")
            stopVoiceListeningOnly("remote switch is OFF")
            return
        }
        if (!voiceActive) {
            Log.d(TAG, "Activating voice listener: $reason")
            voiceActive = true
            inInteractiveSession = false
            cancelFollowUpWindow()
            retryCount = 0
            waitingForGeminiQuestion = false
            if (usesV2Engine()) {
                runtimeState("HomeVoice 2.0: cargando pipeline", "Inicializando AudioRecord continuo", false)
                voskEngine?.stopListeningOnly()
                v2AudioPipeline?.start("voice activated: $reason")
            } else {
                v2AudioPipeline?.stop("legacy engine selected")
                runtimeState("Cargando escucha", "Inicializando Vosk / wake", false)
                voskEngine?.initializeAndStart()
            }
        } else {
            Log.d(TAG, "Voice listener already active: $reason")
            if (usesV2Engine() && v2AudioPipeline?.isRunning() != true) {
                voskEngine?.stopListeningOnly()
                v2AudioPipeline?.start("voice already active, V2 selected: $reason")
            } else if (!usesV2Engine() && v2AudioPipeline?.isRunning() == true) {
                v2AudioPipeline?.stop("legacy engine selected while active")
                voskEngine?.initializeAndStart()
            }
        }
        updateNotification()
    }

    private fun stopVoiceListeningOnly(reason: String) {
        Log.d(TAG, "Stopping voice listener only: $reason")
        voiceActive = false
        inInteractiveSession = false
        cancelFollowUpWindow()
        retryCount = 0
        waitingForGeminiQuestion = false
        stopAndroidCommandRecognizerQuietly()
        v2AudioPipeline?.stop(reason)
        voskEngine?.stopListeningOnly()
        runtimeState("Escucha pausada", reason, false)
        updateNotification()
    }

    private fun returnToWakeWhenAllowed(delayMs: Long) {
        cancelFollowUpWindow()
        runtimeTimer(
            title = "Volviendo a modo espera",
            detail = "Retorno automático a activación",
            listening = false,
            timerName = "Retorno a wake",
            delayMs = delayMs
        )

        mainHandler.postDelayed({
            if (voiceActive) {
                stopAndroidCommandRecognizerQuietly()
                startWakeListeningNow("audio route changed")
            } else {
                Log.d(TAG, "Not returning to wake because voiceActive=false")
            }
        }, delayMs)
    }

    private fun stopAndroidCommandRecognizerQuietly() {
        suppressNextAndroidSpeechError = true
        androidStartRunnable?.let { mainHandler.removeCallbacks(it) }
        androidStartRunnable = null
        speechRecognizer?.cancelListening()
        androidPrearmedForDime = false
    }

    private fun startAndroidCommandRecognizerAfterMicGuard(
        languageTag: String,
        detail: String,
        earlyNoMatchProtectUntilMs: Long = 0L,
        earlyNoMatchProtectLabel: String = ""
    ) {
        androidStartRunnable?.let { mainHandler.removeCallbacks(it) }

        val protectedRemaining = (earlyNoMatchProtectUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)
        runtimeTimer(
            title = "Preparando escucha Android",
            detail = "$detail · guardia micrófono ${ANDROID_MIC_HANDOFF_GUARD_MS}ms · protección anti-cierre ${protectedRemaining}ms",
            listening = false,
            timerName = "Guardia micrófono antes de Android",
            delayMs = ANDROID_MIC_HANDOFF_GUARD_MS
        )

        androidStartRunnable = Runnable {
            androidStartRunnable = null
            if (!voiceActive) {
                Log.d(TAG, "Not starting Android recognizer because voiceActive=false")
                return@Runnable
            }

            runtimeState(
                title = "Escuchando comando",
                detail = "Android avanzado · idioma $languageTag",
                listening = true
            )
            suppressNextAndroidSpeechError = false
            val remaining = (earlyNoMatchProtectUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)
            Log.d(TAG, "[RECOGNITION][SERVICE][ANDROID_START_AFTER_GUARD] language=$languageTag protectRemainingMs=$remaining label=$earlyNoMatchProtectLabel")
            speechRecognizer?.startListening(
                languageTag = languageTag,
                earlyNoMatchProtectUntilMs = earlyNoMatchProtectUntilMs,
                earlyNoMatchProtectLabel = earlyNoMatchProtectLabel
            )
        }

        mainHandler.postDelayed(androidStartRunnable!!, ANDROID_MIC_HANDOFF_GUARD_MS)
    }

    private fun runtimeState(
        title: String,
        detail: String = "",
        listening: Boolean = false,
        timerName: String = "",
        delayMs: Long = 0L
    ) {
        val endMs = if (delayMs > 0L) System.currentTimeMillis() + delayMs else 0L
        HomeVoiceState.setRuntimeState(
            context = this,
            title = title,
            detail = detail,
            listening = listening,
            timerName = timerName,
            timerEndMs = endMs
        )
    }

    private fun runtimeTimer(
        title: String,
        detail: String,
        listening: Boolean,
        timerName: String,
        delayMs: Long
    ) {
        HomeVoiceState.setRuntimeState(
            context = this,
            title = title,
            detail = detail,
            listening = listening,
            timerName = timerName,
            timerEndMs = System.currentTimeMillis() + delayMs
        )
    }

    private fun commandRecognitionUsesAndroid(): Boolean {
        return HomeVoiceConfig.getCommandRecognitionMode(this) == HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID
    }

    private fun usesV2Engine(): Boolean {
        return HomeVoiceConfig.getEngineMode(this) == HomeVoiceConfig.ENGINE_MODE_V2_EXPERIMENTAL
    }

    private fun startAndroidCommandRecognizerPrearmedForDime(
        languageTag: String,
        routeLabel: String,
        postDimeTargetMs: Long
    ) {
        if (!voiceActive) {
            Log.d(TAG, "Not prearming Android recognizer because voiceActive=false")
            return
        }

        inInteractiveSession = true
        androidPrearmedForDime = true
        voskEngine?.stopListeningOnly()

        val initialProtectUntilMs = System.currentTimeMillis() + ESTIMATED_DIME_DURATION_MS + postDimeTargetMs
        runtimeState(
            title = "Android prearmado",
            detail = "$routeLabel · micrófono durante “Dime”; no acepto cierre temprano hasta Dime + ${postDimeTargetMs}ms",
            listening = true
        )

        Log.d(TAG, "[RECOGNITION][SERVICE][ANDROID_PREARM_DURING_DIME] language=$languageTag route=$routeLabel postDimeTargetMs=$postDimeTargetMs initialProtectForMs=${ESTIMATED_DIME_DURATION_MS + postDimeTargetMs}")
        startAndroidCommandRecognizerAfterMicGuard(
            languageTag = languageTag,
            detail = "$routeLabel · prearmado durante “Dime” para compensar la latencia READY",
            earlyNoMatchProtectUntilMs = initialProtectUntilMs,
            earlyNoMatchProtectLabel = "$routeLabel: Dime + #1/#3"
        )
    }

    private fun stripDimePromptEcho(raw: String): String {
        val text = normalize(raw)
        if (text.isBlank()) return ""

        val promptPatterns = listOf(
            Regex("^(dime el comando|dime comando|di me|dime)\\b\\s*"),
            Regex("^(time|tiene|dimen|dimee)\\b\\s*")
        )

        var cleaned = text
        var changed: Boolean
        do {
            changed = false
            for (pattern in promptPatterns) {
                val next = cleaned.replace(pattern, "").trim()
                if (next != cleaned) {
                    cleaned = next
                    changed = true
                }
            }
        } while (changed)

        return cleaned
    }

    private fun startCommandCapture() {
        if (!voiceActive) {
            Log.d(TAG, "Not starting command capture because voiceActive=false")
            return
        }

        inInteractiveSession = true

        if (commandRecognitionUsesAndroid()) {
            val languageTag = HomeVoiceConfig.getSpeechLanguageTag(this)
            Log.d(TAG, "[RECOGNITION][SERVICE][START_COMMAND_CAPTURE] engine=android language=$languageTag")
            voskEngine?.stopListeningOnly()
            startAndroidCommandRecognizerAfterMicGuard(
                languageTag = languageTag,
                detail = "Android avanzado · Vosk liberado antes de abrir SpeechRecognizer"
            )
        } else {
            Log.d(TAG, "[RECOGNITION][SERVICE][START_COMMAND_CAPTURE] engine=vosk")
            runtimeTimer(
                title = "Escuchando comando",
                detail = "Vosk offline · límite máximo de escucha",
                listening = true,
                timerName = "#7 Vosk: máximo escuchando comando",
                delayMs = HomeVoiceConfig.getCommandMaxWaitMs(this).toLong()
            )
            stopAndroidCommandRecognizerQuietly()
            voskEngine?.startCommandListening()
        }
    }

    private fun startCommandCaptureAfterPostResponseDelay() {
        val delayMs = HomeVoiceConfig.getPostResponseListenDelayMs(this).toLong()
        runtimeTimer(
            title = "Esperando antes de escuchar",
            detail = "Margen corto tras respuesta antes de capturar comando",
            listening = false,
            timerName = "#11 Tras respuesta: margen antes de escuchar",
            delayMs = delayMs
        )

        mainHandler.postDelayed({
            if (voiceActive) {
                startCommandCapture()
            }
        }, delayMs)
    }

    private fun cancelFollowUpWindow() {
        followUpTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        followUpTimeoutRunnable = null
        followUpMode = false
        followUpDeadlineMs = 0L
    }

    private fun speakThenListenForFollowUp(text: String) {
        if (text.isBlank()) {
            startFollowUpListeningWindow()
            return
        }

        speakForCurrentRoute(text) {
            val delayMs = HomeVoiceConfig.getPostResponseListenDelayMs(this).toLong()
            runtimeTimer(
                title = "Esperando antes del follow-up",
                detail = "Margen corto tras respuesta antes de escuchar otra interacción",
                listening = false,
                timerName = "#11 Tras respuesta: margen antes de escuchar",
                delayMs = delayMs
            )
            mainHandler.postDelayed({
                startFollowUpListeningWindow()
            }, delayMs)
        }
    }

    private fun startFollowUpListeningWindow() {
        if (!voiceActive) {
            Log.d(TAG, "Not starting follow-up window because voiceActive=false")
            return
        }

        Log.d(TAG, "Starting follow-up interaction window")

        cancelFollowUpWindow()

        followUpMode = true
        inInteractiveSession = true
        retryCount = 0
        waitingForGeminiQuestion = false
        val followUpMs = HomeVoiceConfig.getFollowUpWindowMs(this).toLong()
        followUpDeadlineMs = System.currentTimeMillis() + followUpMs
        runtimeTimer(
            title = "Follow-up activo",
            detail = "Escuchando otra orden, pregunta, gracias o cierre",
            listening = true,
            timerName = "#10 Follow-up: esperar otra interacción",
            delayMs = followUpMs
        )

        startCommandCapture()

        followUpTimeoutRunnable = Runnable {
            if (followUpMode) {
                Log.d(TAG, "Follow-up window expired. Returning silently to wake mode.")

                followUpMode = false
                retryCount = 0
                waitingForGeminiQuestion = false

                if (voiceActive) {
                    runtimeState("Follow-up terminado", "Sin interacción; volviendo a activación", false)
                    startWakeListeningNow("follow-up expired")
                }
            }
        }

        mainHandler.postDelayed(
            followUpTimeoutRunnable!!,
            HomeVoiceConfig.getFollowUpWindowMs(this).toLong()
        )
    }

    private fun handleRecognizedCommand(command: String) {
        val cleanCommand = normalize(command)
        val wasFollowUp = followUpMode

        inInteractiveSession = true
        cancelFollowUpWindow()

        Log.d(TAG, "[RECOGNITION][SERVICE][HANDLE_COMMAND] raw=$command clean=$cleanCommand wasFollowUp=$wasFollowUp engine=${HomeVoiceConfig.getCommandRecognitionMode(this)}")
        HomeVoiceState.appendRuntimeEvent(this, "Procesando texto", cleanCommand.take(120))

        if (wasFollowUp && isFollowUpEndCommand(cleanCommand)) {
            handleFollowUpFinished()
            return
        }

        if (isCancelCommand(cleanCommand)) {
            waitingForGeminiQuestion = false
            handleUserCancelled()
            return
        }

        if (wasFollowUp && isThanksCommand(cleanCommand)) {
            handleUserThanks()
            return
        }

        if (isLocalTimeCommand(cleanCommand)) {
            answerLocalTime()
            return
        }

        if (waitingForGeminiQuestion) {
            waitingForGeminiQuestion = false
            askGeminiQuestion(cleanCommand)
            return
        }

        if (isGeminiQuestionModeTrigger(cleanCommand)) {
            waitingForGeminiQuestion = true
            speakForCurrentRoute("Claro, ¿qué quieres preguntar?") {
                startCommandCaptureAfterPostResponseDelay()
            }

            return
        }

        if (isGeminiCommand(cleanCommand) || looksLikeDirectQuestionForGemini(cleanCommand)) {
            askGeminiFromApp(cleanCommand)
            return
        }

        val fuzzyResult = HomeVoiceFuzzyMatcher.correctIfSimilar(this, cleanCommand)
        val commandForServer = fuzzyResult.canonical

        if (fuzzyResult.matched) {
            Log.d(
                TAG,
                "[RECOGNITION][FUZZY][MATCH] ${fuzzyResult.original} -> ${fuzzyResult.canonical} score=${fuzzyResult.scorePercent}%"
            )
            HomeVoiceState.appendRuntimeEvent(
                this,
                "Corrección similitud",
                "${fuzzyResult.original} → ${fuzzyResult.canonical} (${fuzzyResult.scorePercent}%)"
            )
        } else {
            Log.d(
                TAG,
                "[RECOGNITION][FUZZY][NO_MATCH] ${fuzzyResult.original} bestScore=${fuzzyResult.scorePercent}%"
            )
        }

        sendCommandToServer(commandForServer)
    }

    private fun handleCommandNotUnderstood() {
        if (followUpMode) {
            val remainingMs = followUpDeadlineMs - System.currentTimeMillis()

            if (remainingMs > 500L) {
                Log.d(TAG, "No follow-up speech yet. Keeping window alive for ${remainingMs} ms.")

                mainHandler.postDelayed({
                    if (followUpMode && voiceActive) {
                        startCommandCapture()
                    }
                }, 150L)
            } else {
                Log.d(TAG, "Follow-up window expired after no speech. Returning silently to wake mode.")

                cancelFollowUpWindow()
                retryCount = 0
                waitingForGeminiQuestion = false

                if (voiceActive) {
                    runtimeState("Follow-up terminado", "Sin interacción; volviendo a activación", false)
                    startWakeListeningNow("follow-up expired")
                }
            }

            return
        }

        val maxFailures = HomeVoiceConfig.getMaxCommandFailures(this)
        retryCount += 1

        Log.d(TAG, "Command not understood. retryCount=$retryCount maxFailures=$maxFailures")

        if (retryCount >= maxFailures) {
            cancelFollowUpWindow()
            retryCount = 0
            waitingForGeminiQuestion = false
            speakForCurrentRoute(falseWakeReplies.random())
            returnToWakeWhenAllowed(if (useBluetoothAudio) 4200L else 2800L)
            return
        }

        val phrase = retryPrompts.random()
        speakForCurrentRoute(phrase) {
            val retryDelay = if (useBluetoothAudio) {
                HomeVoiceConfig.getRetryBluetoothListenDelayMs(this).toLong()
            } else {
                HomeVoiceConfig.getRetryPhoneListenDelayMs(this).toLong()
            }

            runtimeTimer(
                title = "Reintento pendiente",
                detail = "La app acaba de pedir que repitas",
                listening = false,
                timerName = if (useBluetoothAudio) "#9 Reintento Bluetooth: tras terminar respuesta" else "#8 Reintento Samsung: tras terminar respuesta",
                delayMs = retryDelay
            )
            mainHandler.postDelayed({
                if (voiceActive) {
                    startCommandCapture()
                }
            }, retryDelay)
        }
    }

    private fun handleUserCancelled() {
        cancelFollowUpWindow()
        retryCount = 0
        waitingForGeminiQuestion = false

        val reply = cancelReplies.random()

        Log.d(TAG, "User cancelled flow")

        speakForCurrentRoute(reply)
        returnToWakeWhenAllowed(if (useBluetoothAudio) 3200L else 2200L)
    }

    private fun sendCommandToServer(command: String) {
        val cleanUrl = HomeVoiceConfig.getServerUrl(this).trim()
        val cleanToken = HomeVoiceConfig.getToken(this).trim()
        val cleanDeviceName = HomeVoiceConfig.getDeviceName(this).trim().ifBlank { "HomeVoice" }
        val cleanCommand = command.trim()

        if (cleanUrl.isBlank() || cleanToken.isBlank() || cleanCommand.isBlank()) {
            Log.w(TAG, "Missing server URL, token, or command")
            speakThenListenForFollowUp("Falta configurar el servidor o el token.")
            return
        }

        runtimeState("Procesando comando", "Enviando al servidor: $cleanCommand", false)
        Log.d(TAG, "Sending command to server: $cleanCommand")

        Thread {
            try {
                val response = HomeVoiceApiClient.sendVoiceIntent(
                    serverUrl = cleanUrl,
                    token = cleanToken,
                    deviceName = cleanDeviceName,
                    text = cleanCommand
                )

                mainHandler.post {
                    Log.d(
                        TAG,
                        "Server response: ok=${response.ok}, matched=${response.matched}, intent=${response.intent}, error=${response.error}"
                    )

                    if (!response.ok) {
                        speakThenListenForFollowUp(
                            response.say.ifBlank {
                                "Ha ocurrido un error al ejecutar el comando."
                            }
                        )
                        return@post
                    }

                    if (!response.matched) {
                        handleCommandNotUnderstood()
                        return@post
                    }

                    retryCount = 0
                    waitingForGeminiQuestion = false

                    if (response.say.isNotBlank()) {
                        speakThenListenForFollowUp(response.say)
                    } else {
                        startFollowUpListeningWindow()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send command to server", e)

                mainHandler.post {
                    speakThenListenForFollowUp("No he podido conectar con el servidor.")
                }
            }
        }.start()
    }

    private fun isThanksCommand(command: String): Boolean {
        val text = normalize(command)

        val phrases = listOf(
            "gracias",
            "muchas gracias",
            "gracias mil",
            "mil gracias",
            "te lo agradezco",
            "muy amable",
            "gracias asistente",
            "gracias casa",
            "perfecto gracias",
            "vale gracias",
            "ok gracias"
        )

        return phrases.any { phrase ->
            text == phrase || text.contains(phrase)
        }
    }

    private fun isFollowUpEndCommand(command: String): Boolean {
        val text = normalize(command)

        val builtInEndPhrases = listOf(
            "no",
            "no gracias",
            "no muchas gracias",
            "no necesito nada mas",
            "no necesito mas",
            "nada mas",
            "nada mas gracias",
            "gracias nada mas",
            "eso es todo",
            "eso era todo",
            "eso seria todo",
            "eso seria todo gracias",
            "eso es todo gracias",
            "gracias eso es todo",
            "gracias eso era todo",
            "muchas gracias eso es todo",
            "muchas gracias eso era todo",
            "mil gracias eso es todo",
            "gracias no necesito nada mas",
            "muchas gracias no necesito nada mas",
            "ya esta gracias",
            "gracias ya esta",
            "listo gracias",
            "gracias listo",
            "todo listo gracias",
            "gracias por ahora",
            "por ahora nada mas",
            "ya esta",
            "listo",
            "todo listo"
        )

        val configuredEndPhrases = HomeVoiceConfig.getFollowUpEndPhrasesList(this)
            .map { normalize(it) }
            .filter { it.isNotBlank() }

        return (builtInEndPhrases + configuredEndPhrases)
            .distinct()
            .any { phrase ->
                val wordCount = phrase.split(Regex("\\s+")).filter { it.isNotBlank() }.size

                if (phrase.length <= 3 || wordCount <= 1) {
                    text == phrase
                } else {
                    text == phrase || text.contains(phrase)
                }
            }
    }

    private fun handleFollowUpFinished() {
        cancelFollowUpWindow()
        retryCount = 0
        waitingForGeminiQuestion = false

        val reply = followUpEndReplies.random()

        Log.d(TAG, "User thanked and ended follow-up. Returning to wake mode.")

        speakForCurrentRoute(reply)
        returnToWakeWhenAllowed(if (useBluetoothAudio) 3200L else 2200L)
    }

    private fun handleUserThanks() {
        retryCount = 0
        waitingForGeminiQuestion = false

        val reply = "${thanksReplies.random()} ${followUpOffers.random()}"

        Log.d(TAG, "User thanked during follow-up. Continuing interaction window.")

        speakThenListenForFollowUp(reply)
    }

    private fun isLocalTimeCommand(command: String): Boolean {
        val text = normalize(command)

        val phrases = listOf(
            "que hora es",
            "dime la hora",
            "me dices la hora",
            "puedes decirme la hora",
            "hora actual",
            "la hora",
            "que hora tenemos",
            "que horas son",
            "que hora es ahora"
        )

        return phrases.any { phrase ->
            text == phrase || text.contains(phrase)
        }
    }

    private fun answerLocalTime() {
        retryCount = 0
        waitingForGeminiQuestion = false

        val now = LocalTime.now()
        val hour = now.hour
        val minute = now.minute

        val phrase = if (minute == 0) {
            "Son las $hour en punto."
        } else {
            "Son las $hour y ${minute.toString().padStart(2, '0')}."
        }

        Log.d(TAG, "Answering local time: $phrase")
        speakThenListenForFollowUp(phrase)
    }

    private fun isGeminiQuestionModeTrigger(command: String): Boolean {
        val text = normalize(command)

        val triggers = listOf(
            "tengo una pregunta",
            "quiero hacer una pregunta",
            "quiero preguntarte algo",
            "puedo hacer una pregunta",
            "puedo preguntarte algo",
            "te puedo preguntar algo",
            "quiero consultar algo",
            "tengo una duda",
            "quiero resolver una duda"
        )

        return triggers.any { trigger ->
            text == trigger || text.contains(trigger)
        }
    }

    private fun looksLikeDirectQuestionForGemini(command: String): Boolean {
        val text = normalize(command)

        if (text.isBlank()) {
            return false
        }

        // Evita robar comandos domésticos aunque empiecen de forma rara.
        val homeCommandPrefixes = listOf(
            "enciende", "apaga", "pon", "quita", "activa", "desactiva",
            "sube", "baja", "abre", "cierra", "prende", "enciende la", "apaga la"
        )

        if (homeCommandPrefixes.any { prefix -> text == prefix || text.startsWith("$prefix ") }) {
            return false
        }

        val directQuestionPrefixes = listOf(
            "que ",
            "quien ",
            "quienes ",
            "cuando ",
            "donde ",
            "como ",
            "cual ",
            "cuales ",
            "cuanto ",
            "cuanta ",
            "cuantos ",
            "cuantas ",
            "por que ",
            "porque ",
            "sabes ",
            "sabes si ",
            "me puedes decir ",
            "puedes decirme ",
            "dime ",
            "explicame ",
            "cuentame "
        )

        return directQuestionPrefixes.any { prefix ->
            text.startsWith(prefix)
        }
    }

    private fun isGeminiCommand(command: String): Boolean {
        val text = normalize(command)

        val prefixes = listOf(
            "pregunta a gemini",
            "preguntale a gemini",
            "consulta a gemini",
            "busca en gemini",
            "pregunta a gpt",
            "preguntale a gpt",
            "consulta a gpt",
            "pregunta",
            "consulta",
            "define",
            "explica",
            "que es",
            "que significa",
            "quien es",
            "quienes son",
            "cuando es",
            "donde esta",
            "donde queda",
            "como se",
            "cual es",
            "cuales son",
            "por que",
            "porque",
            "sabes si",
            "me puedes decir",
            "puedes decirme",
            "dime",
            "explicame",
            "cuentame",
            "cuanto es",
            "que tiempo hace",
            "que tiempo hara",
            "que tiempo va a hacer",
            "como esta el tiempo",
            "como estara el tiempo",
            "como esta el clima",
            "como estara el clima",
            "tiempo de hoy",
            "tiempo de manana",
            "clima de hoy",
            "clima de manana"
        )

        return prefixes.any { prefix ->
            text == prefix || text.startsWith("$prefix ")
        }
    }

    private fun askGeminiQuestion(question: String) {
        val cleanQuestion = normalize(question)

        if (cleanQuestion.isBlank()) {
            waitingForGeminiQuestion = true
            speakForCurrentRoute("No he oído la pregunta. Repítela, por favor.") {
                startCommandCaptureAfterPostResponseDelay()
            }

            return
        }

        askGeminiFromApp("pregunta a gemini $cleanQuestion")
    }

    private fun extractGeminiQuestion(command: String): String {
        var text = normalize(command)

        val prefixes = listOf(
            "pregunta a gemini",
            "preguntale a gemini",
            "consulta a gemini",
            "busca en gemini",
            "pregunta a gpt",
            "preguntale a gpt",
            "consulta a gpt",
            "define",
            "explica",
            "explicame",
            "consulta",
            "pregunta",
            "me puedes decir",
            "puedes decirme",
            "dime",
            "cuentame"
        )

        for (prefix in prefixes) {
            if (text.startsWith("$prefix ")) {
                text = text.removePrefix(prefix).trim()
                break
            }
        }

        return text
    }

    private fun askGeminiFromApp(command: String) {
        val apiKey = HomeVoiceConfig.getGeminiApiKey(this)
        val model = HomeVoiceConfig.getGeminiModel(this)
        val location = HomeVoiceConfig.getHomeLocation(this)
        val question = extractGeminiQuestion(command)

        if (apiKey.isBlank()) {
            speakThenListenForFollowUp("Falta configurar la clave de Gemini en la app.")
            return
        }

        if (question.isBlank()) {
            waitingForGeminiQuestion = true
            speakForCurrentRoute("¿Qué quieres que pregunte?") {
                startCommandCaptureAfterPostResponseDelay()
            }

            return
        }

        runtimeState("Consultando Gemini", question, false)
        Log.d(TAG, "Asking Gemini directly from app: $question")
        speakForCurrentRoute("Un momento.")

        Thread {
            try {
                val answer = HomeVoiceGeminiClient.ask(
                    apiKey = apiKey,
                    model = model,
                    question = question,
                    defaultLocation = location
                )

                mainHandler.post {
                    val spokenAnswer = answer.trim().ifBlank {
                        "Gemini ha respondido, pero no he podido leer la respuesta."
                    }

                    Log.d(TAG, "Gemini answer to speak: $spokenAnswer")
                    speakThenListenForFollowUp(spokenAnswer)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gemini request failed", e)

                mainHandler.post {
                    speakThenListenForFollowUp("No he podido obtener una respuesta de Gemini.")
                }
            }
        }.start()
    }

    private fun isCancelCommand(command: String): Boolean {
        val text = normalize(command)

        val cancelPhrases = listOf(
            "olvidalo",
            "dejalo",
            "no importa",
            "cancela",
            "cancelar",
            "cancelalo",
            "para",
            "para ya",
            "da igual",
            "nada",
            "mejor no",
            "dejalo estar",
            "olvida lo anterior",
            "olvida eso",
            "no hagas nada"
        )

        return cancelPhrases.any { phrase ->
            text == phrase || text.contains(phrase)
        }
    }

    private fun speakDimeThenStartListening() {
        if (commandRecognitionUsesAndroid()) {
            val languageTag = HomeVoiceConfig.getSpeechLanguageTag(this)
            if (useBluetoothAudio) {
                val speakDelay = HomeVoiceConfig.getBluetoothDimeSpeakDelayMs(this).toLong()
                val warmupMs = HomeVoiceConfig.getBluetoothWarmupMs(this).toLong()
                val listenDelay = HomeVoiceConfig.getBluetoothDimeListenDelayMs(this).toLong()

                runtimeTimer(
                    title = "Preparando Bluetooth",
                    detail = "Warmup silencioso antes de decir “Dime”",
                    listening = false,
                    timerName = "#5 Bluetooth: warmup silencioso",
                    delayMs = warmupMs
                )

                warmUpBluetoothAudio {
                    runtimeTimer(
                        title = "Esperando para decir “Dime”",
                        detail = "Bluetooth: margen después del warmup",
                        listening = false,
                        timerName = "#2 Bluetooth: decir “Dime” tras warmup",
                        delayMs = speakDelay
                    )

                    mainHandler.postDelayed({
                        runtimeState(
                            title = "Diciendo “Dime” + Android prearmado",
                            detail = "Bluetooth: Android se abre durante “Dime”; espera objetivo tras Dime ≈ 100 ms",
                            listening = true
                        )

                        mainHandler.postDelayed({
                            if (voiceActive) {
                                startAndroidCommandRecognizerPrearmedForDime(languageTag, "Bluetooth", listenDelay)
                            }
                        }, ANDROID_DIME_PREARM_OFFSET_MS)

                        speaker?.speak("Dime.") {
                            speechRecognizer?.extendEarlyNoMatchProtection(
                                untilMs = System.currentTimeMillis() + listenDelay,
                                label = "Bluetooth: tras fin real de Dime + #3"
                            )
                            Log.d(TAG, "[RECOGNITION][SERVICE][DIME_FINISHED] route=Bluetooth protectExtraMs=$listenDelay")
                            runtimeTimer(
                                title = "Puedes hablar ya",
                                detail = "Bluetooth: Android debería estar prearmado; margen visual tras “Dime”",
                                listening = true,
                                timerName = "#3 Bluetooth: objetivo tras “Dime”",
                                delayMs = listenDelay
                            )
                        }
                    }, speakDelay)
                }
            } else {
                val listenDelay = HomeVoiceConfig.getPhoneDimeListenDelayMs(this).toLong()

                runtimeState(
                    title = "Diciendo “Dime” + Android prearmado",
                    detail = "Samsung/audio local: Android se abre durante “Dime”; espera objetivo tras Dime ≈ 100 ms",
                    listening = true
                )

                mainHandler.postDelayed({
                    if (voiceActive) {
                        startAndroidCommandRecognizerPrearmedForDime(languageTag, "Samsung/audio local", listenDelay)
                    }
                }, ANDROID_DIME_PREARM_OFFSET_MS)

                speaker?.speak("Dime.") {
                    speechRecognizer?.extendEarlyNoMatchProtection(
                        untilMs = System.currentTimeMillis() + listenDelay,
                        label = "Samsung/audio local: tras fin real de Dime + #1"
                    )
                    Log.d(TAG, "[RECOGNITION][SERVICE][DIME_FINISHED] route=Samsung/audio local protectExtraMs=$listenDelay")
                    runtimeTimer(
                        title = "Puedes hablar ya",
                        detail = "Samsung/audio local: Android debería estar prearmado; margen visual tras “Dime”",
                        listening = true,
                        timerName = "#1 Samsung: objetivo tras “Dime”",
                        delayMs = listenDelay
                    )
                }
            }
            return
        }

        if (useBluetoothAudio) {
            val speakDelay = HomeVoiceConfig.getBluetoothDimeSpeakDelayMs(this).toLong()
            val listenDelay = HomeVoiceConfig.getBluetoothDimeListenDelayMs(this).toLong()
            val warmupMs = HomeVoiceConfig.getBluetoothWarmupMs(this).toLong()

            runtimeTimer(
                title = "Preparando Bluetooth",
                detail = "Warmup silencioso antes de decir “Dime”",
                listening = false,
                timerName = "#5 Bluetooth: warmup silencioso",
                delayMs = warmupMs
            )

            warmUpBluetoothAudio {
                runtimeTimer(
                    title = "Esperando para decir “Dime”",
                    detail = "Bluetooth: margen después del warmup",
                    listening = false,
                    timerName = "#2 Bluetooth: decir “Dime” tras warmup",
                    delayMs = speakDelay
                )

                mainHandler.postDelayed({
                    runtimeState(
                        title = "Diciendo “Dime”",
                        detail = "Bluetooth: TTS activo; “Dime” estimado 850 ms; todavía no escucha",
                        listening = false
                    )
                    speaker?.speak("Dime.") {
                        runtimeTimer(
                            title = "Esperando tras “Dime”",
                            detail = "Bluetooth: margen después de terminar “Dime”",
                            listening = false,
                            timerName = "#3 Bluetooth: escuchar tras “Dime”",
                            delayMs = listenDelay
                        )
                        mainHandler.postDelayed({
                            if (voiceActive) {
                                startCommandCapture()
                            }
                        }, listenDelay)
                    }
                }, speakDelay)
            }
        } else {
            val listenDelay = HomeVoiceConfig.getPhoneDimeListenDelayMs(this).toLong()

            runtimeState(
                title = "Diciendo “Dime”",
                detail = "Samsung/audio local: TTS activo; “Dime” estimado 850 ms; todavía no escucha",
                listening = false
            )
            speaker?.speak("Dime.") {
                runtimeTimer(
                    title = "Esperando tras “Dime”",
                    detail = "Samsung/audio local: margen después de terminar “Dime”",
                    listening = false,
                    timerName = "#1 Samsung: escuchar tras “Dime”",
                    delayMs = listenDelay
                )
                mainHandler.postDelayed({
                    if (voiceActive) {
                        startCommandCapture()
                    }
                }, listenDelay)
            }
        }
    }

    private fun speakForCurrentRoute(text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank()) {
            onDone?.invoke()
            return
        }

        if (useBluetoothAudio) {
            val speakDelay = HomeVoiceConfig.getBluetoothSpeakDelayMs(this).toLong()
            val warmupMs = HomeVoiceConfig.getBluetoothWarmupMs(this).toLong()

            runtimeTimer(
                title = "Preparando respuesta Bluetooth",
                detail = "Warmup silencioso antes de hablar",
                listening = false,
                timerName = "#5 Bluetooth: warmup silencioso",
                delayMs = warmupMs
            )

            warmUpBluetoothAudio {
                runtimeTimer(
                    title = "Esperando para hablar",
                    detail = "Bluetooth: margen después del warmup antes de respuesta",
                    listening = false,
                    timerName = "#4 Bluetooth: hablar respuesta tras warmup",
                    delayMs = speakDelay
                )
                mainHandler.postDelayed({
                    runtimeState("Hablando respuesta", text.take(80), false)
                    speaker?.speak(text) {
                        onDone?.invoke()
                    }
                }, speakDelay)
            }
        } else {
            runtimeState("Hablando respuesta", text.take(80), false)
            speaker?.speak(text) {
                onDone?.invoke()
            }
        }
    }

    private fun warmUpBluetoothAudio(onDone: (() -> Unit)? = null) {
        Thread {
            try {
                val sampleRate = 16000
                val durationMs = HomeVoiceConfig.getBluetoothWarmupMs(this)
                val samples = sampleRate * durationMs / 1000

                val silence = ShortArray(samples) { 0 }

                val audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(silence.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                audioTrack.write(silence, 0, silence.size)
                audioTrack.play()

                Thread.sleep(durationMs.toLong())

                audioTrack.stop()
                audioTrack.release()

                Log.d(TAG, "Silent Bluetooth warmup completed")
            } catch (e: Exception) {
                Log.w(TAG, "Silent Bluetooth warmup failed", e)
            } finally {
                if (onDone != null) {
                    mainHandler.post { onDone.invoke() }
                }
            }
        }.start()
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

    private fun ambientProfileToText(profile: String): String {
        return when (profile) {
            HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY -> "Ambiente: mucho ruido"
            HomeVoiceConfig.AMBIENT_PROFILE_NOISY -> "Ambiente: ruido"
            else -> "Ambiente: tranquilo"
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val audioText = if (useBluetoothAudio) "Manos libres Bluetooth" else "Samsung"
        val modeText = if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) "Auto" else "Manual"
        val engineText = if (usesV2Engine()) "2.0" else "Legacy"
        val listenText = if (voiceActive) "escuchando" else "en espera"
        val ambientText = ambientProfileToText(ambientProfile)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("HomeVoice activo")
            .setContentText("$engineText · $modeText · $listenText · $ambientText · Audio: $audioText")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification() {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update notification", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}
