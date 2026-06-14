package com.homeserver.homevoice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.homeserver.homevoice.ui.theme.HomeVoiceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            HomeVoiceTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    HomeVoiceScreen()
                }
            }
        }
    }
}

private const val ESTIMATED_DIME_DURATION_MS = 850
private const val ESTIMATED_ANDROID_INTERNAL_GUARDS_MS = 300
private const val ESTIMATED_ANDROID_READY_TYPICAL_MS = 250
private const val ANDROID_DIME_PREARM_OFFSET_MS = 0
private const val RECOMMENDED_DIME_MARGIN_MS = 100f
private const val RECOMMENDED_BLUETOOTH_WARMUP_MS = 350f
private const val RECOMMENDED_BLUETOOTH_SPEAK_MARGIN_MS = 250f
private const val RECOMMENDED_POST_RESPONSE_MARGIN_MS = 250f
private const val RECOMMENDED_FOLLOW_UP_WINDOW_MS = 4000f

private enum class HomeVoicePage {
    STATUS,
    CONNECTIONS,
    VOICE,
    TIMINGS,
    ADVANCED
}

@Composable
fun HomeVoiceScreen() {
    val context = LocalContext.current
    val speaker = remember { HomeVoiceSpeaker(context) }

    DisposableEffect(Unit) {
        onDispose {
            speaker.shutdown()
        }
    }

    var currentPage by remember { mutableStateOf(HomeVoicePage.STATUS) }

    var serviceRunning by remember {
        mutableStateOf(HomeVoiceState.isServiceRunning(context))
    }

    var serviceMode by remember {
        mutableStateOf(HomeVoiceConfig.getServiceMode(context))
    }

    var engineMode by remember {
        mutableStateOf(HomeVoiceConfig.getEngineMode(context))
    }

    var serverUrl by remember {
        mutableStateOf(HomeVoiceConfig.getServerUrl(context))
    }

    var token by remember {
        mutableStateOf(HomeVoiceConfig.getToken(context))
    }

    var geminiApiKey by remember {
        mutableStateOf(HomeVoiceConfig.getGeminiApiKey(context))
    }

    var geminiModel by remember {
        mutableStateOf(HomeVoiceConfig.getGeminiModel(context))
    }

    var homeLocation by remember {
        mutableStateOf(HomeVoiceConfig.getHomeLocation(context))
    }

    var nightConfigUrl by remember {
        mutableStateOf(HomeVoiceConfig.getNightConfigUrl(context))
    }

    var nightPollSeconds by remember {
        mutableStateOf(HomeVoiceConfig.getNightPollSeconds(context).toFloat())
    }

    var maxCommandFailures by remember {
        mutableStateOf(HomeVoiceConfig.getMaxCommandFailures(context).toFloat())
    }

    var fuzzyCommandCorrectionEnabled by remember {
        mutableStateOf(HomeVoiceConfig.getFuzzyCommandCorrectionEnabled(context))
    }

    var fuzzyCommandThresholdPercent by remember {
        mutableStateOf(HomeVoiceConfig.getFuzzyCommandThresholdPercent(context).toFloat())
    }

    var fuzzyCommandPhrases by remember {
        mutableStateOf(HomeVoiceConfig.getFuzzyCommandPhrasesText(context))
    }

    var remoteVoicePhrasesInfo by remember {
        mutableStateOf(formatRemoteVoicePhrasesInfo(context))
    }

    var deviceName by remember {
        mutableStateOf(HomeVoiceConfig.getDeviceName(context))
    }

    var ttsVoiceStyle by remember {
        mutableStateOf(HomeVoiceConfig.getTtsVoiceStyle(context))
    }

    var commandRecognitionMode by remember {
        mutableStateOf(HomeVoiceConfig.getCommandRecognitionMode(context))
    }

    var speechLanguageTag by remember {
        mutableStateOf(HomeVoiceConfig.getSpeechLanguageTag(context))
    }

    var wakeSensitivity by remember {
        mutableStateOf(HomeVoiceConfig.getWakeSensitivity(context))
    }

    var allowWakeWithCommand by remember {
        mutableStateOf(HomeVoiceConfig.getAllowWakeWithCommand(context))
    }

    var adaptiveWakeEnabled by remember {
        mutableStateOf(HomeVoiceConfig.getAdaptiveWakeEnabled(context))
    }

    var ambientNoisyDbfs by remember {
        mutableStateOf(HomeVoiceConfig.getAmbientNoisyDbfs(context).toFloat())
    }

    var ambientVeryNoisyDbfs by remember {
        mutableStateOf(HomeVoiceConfig.getAmbientVeryNoisyDbfs(context).toFloat())
    }

    var ambientSampleIntervalSeconds by remember {
        mutableStateOf(HomeVoiceConfig.getAmbientSampleIntervalSeconds(context).toFloat())
    }

    var wakePhrases by remember {
        mutableStateOf(HomeVoiceConfig.getWakePhrasesText(context))
    }

    var movieWakePhrases by remember {
        mutableStateOf(HomeVoiceConfig.getMovieWakePhrasesText(context))
    }

    var extraPhrases by remember {
        mutableStateOf(HomeVoiceConfig.getExtraPhrasesText(context))
    }

    var followUpEndPhrases by remember {
        mutableStateOf(HomeVoiceConfig.getFollowUpEndPhrasesText(context))
    }

    var phoneDimeDelay by remember {
        mutableStateOf(HomeVoiceConfig.getPhoneDimeListenDelayMs(context).toFloat())
    }

    var bluetoothDimeSpeakDelay by remember {
        mutableStateOf(HomeVoiceConfig.getBluetoothDimeSpeakDelayMs(context).toFloat())
    }

    var bluetoothDimeListenDelay by remember {
        mutableStateOf(HomeVoiceConfig.getBluetoothDimeListenDelayMs(context).toFloat())
    }

    var bluetoothSpeakDelay by remember {
        mutableStateOf(HomeVoiceConfig.getBluetoothSpeakDelayMs(context).toFloat())
    }

    var bluetoothWarmupMs by remember {
        mutableStateOf(HomeVoiceConfig.getBluetoothWarmupMs(context).toFloat())
    }

    var commandSilenceDelay by remember {
        mutableStateOf(HomeVoiceConfig.getCommandSilenceDelayMs(context).toFloat())
    }

    var commandMaxWait by remember {
        mutableStateOf(HomeVoiceConfig.getCommandMaxWaitMs(context).toFloat())
    }

    var retryPhoneDelay by remember {
        mutableStateOf(HomeVoiceConfig.getRetryPhoneListenDelayMs(context).toFloat())
    }

    var retryBluetoothDelay by remember {
        mutableStateOf(HomeVoiceConfig.getRetryBluetoothListenDelayMs(context).toFloat())
    }

    var followUpWindowMs by remember {
        mutableStateOf(HomeVoiceConfig.getFollowUpWindowMs(context).toFloat())
    }

    var postResponseListenDelayMs by remember {
        mutableStateOf(HomeVoiceConfig.getPostResponseListenDelayMs(context).toFloat())
    }

    var status by remember {
        mutableStateOf(if (serviceRunning) "Activo" else "Detenido")
    }

    var detail by remember {
        mutableStateOf(
            if (serviceRunning) {
                if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                    "Servicio activo en modo Auto. La escucha se pausa durante las horas de modo noche si night_mode.enabled=true."
                } else {
                    "Servicio activo en modo Manual."
                }
            } else {
                "Servicio detenido."
            }
        )
    }

    var autoNightSummary by remember { mutableStateOf("Auto: pendiente de comprobar") }
    var autoNightPaused by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }

    var runtimeTitle by remember { mutableStateOf(HomeVoiceState.getRuntimeTitle(context)) }
    var runtimeDetail by remember { mutableStateOf(HomeVoiceState.getRuntimeDetail(context)) }
    var runtimeListening by remember { mutableStateOf(HomeVoiceState.isRuntimeListening(context)) }
    var runtimeTimerName by remember { mutableStateOf(HomeVoiceState.getRuntimeTimerName(context)) }
    var runtimeTimerRemainingMs by remember { mutableStateOf(0L) }
    var runtimeUpdatedAgoMs by remember { mutableStateOf(0L) }
    var runtimeEventLog by remember { mutableStateOf(HomeVoiceState.getRuntimeEventLog(context)) }
    var v2PipelineState by remember { mutableStateOf(HomeVoiceState.getV2PipelineState(context)) }
    var v2RmsDbfs by remember { mutableStateOf(HomeVoiceState.getV2RmsDbfs(context)) }
    var v2NoiseFloorDbfs by remember { mutableStateOf(HomeVoiceState.getV2NoiseFloorDbfs(context)) }
    var v2VadActive by remember { mutableStateOf(HomeVoiceState.isV2VadActive(context)) }
    var v2RingMs by remember { mutableStateOf(HomeVoiceState.getV2RingMs(context)) }
    var v2UpdatedAgoMs by remember { mutableStateOf(0L) }

    fun saveAllConfig() {
        // Timings are edited in guided mode. Keep equivalent timings linked so
        // the real runtime behaviour matches what the UI shows.
        bluetoothDimeListenDelay = phoneDimeDelay
        bluetoothSpeakDelay = bluetoothDimeSpeakDelay
        commandMaxWait = maxOf(commandMaxWait, commandSilenceDelay + 2000f)
        retryPhoneDelay = postResponseListenDelayMs
        retryBluetoothDelay = postResponseListenDelayMs

        HomeVoiceConfig.saveServiceMode(context, serviceMode)
        HomeVoiceConfig.saveEngineMode(context, engineMode)
        HomeVoiceConfig.saveServerUrl(context, serverUrl)
        HomeVoiceConfig.saveToken(context, token)
        HomeVoiceConfig.saveGeminiApiKey(context, geminiApiKey)
        HomeVoiceConfig.saveGeminiModel(context, geminiModel)
        HomeVoiceConfig.saveHomeLocation(context, homeLocation)
        HomeVoiceConfig.saveNightConfigUrl(context, nightConfigUrl)
        HomeVoiceConfig.saveNightPollSeconds(context, nightPollSeconds.toInt())
        HomeVoiceConfig.saveMaxCommandFailures(context, maxCommandFailures.toInt())
        HomeVoiceConfig.saveFuzzyCommandCorrectionEnabled(context, fuzzyCommandCorrectionEnabled)
        HomeVoiceConfig.saveFuzzyCommandThresholdPercent(context, fuzzyCommandThresholdPercent.toInt())
        HomeVoiceConfig.saveFuzzyCommandPhrases(context, fuzzyCommandPhrases)
        HomeVoiceConfig.saveDeviceName(context, deviceName)
        HomeVoiceConfig.saveTtsVoiceStyle(context, ttsVoiceStyle)
        HomeVoiceConfig.saveCommandRecognitionMode(context, commandRecognitionMode)
        HomeVoiceConfig.saveSpeechLanguageTag(context, speechLanguageTag)
        HomeVoiceConfig.saveWakeSensitivity(context, wakeSensitivity)
        HomeVoiceConfig.saveAllowWakeWithCommand(context, allowWakeWithCommand)
        HomeVoiceConfig.saveAdaptiveWakeEnabled(context, adaptiveWakeEnabled)
        HomeVoiceConfig.saveAmbientNoisyDbfs(context, ambientNoisyDbfs.toInt())
        HomeVoiceConfig.saveAmbientVeryNoisyDbfs(context, ambientVeryNoisyDbfs.toInt())
        HomeVoiceConfig.saveAmbientSampleIntervalSeconds(context, ambientSampleIntervalSeconds.toInt())
        HomeVoiceConfig.saveWakePhrases(context, wakePhrases)
        HomeVoiceConfig.saveMovieWakePhrases(context, movieWakePhrases)
        HomeVoiceConfig.saveExtraPhrases(context, extraPhrases)
        HomeVoiceConfig.saveFollowUpEndPhrases(context, followUpEndPhrases)
        HomeVoiceConfig.savePhoneDimeListenDelayMs(context, phoneDimeDelay.toInt())
        HomeVoiceConfig.saveBluetoothDimeSpeakDelayMs(context, bluetoothDimeSpeakDelay.toInt())
        HomeVoiceConfig.saveBluetoothDimeListenDelayMs(context, bluetoothDimeListenDelay.toInt())
        HomeVoiceConfig.saveBluetoothSpeakDelayMs(context, bluetoothSpeakDelay.toInt())
        HomeVoiceConfig.saveBluetoothWarmupMs(context, bluetoothWarmupMs.toInt())
        HomeVoiceConfig.saveCommandSilenceDelayMs(context, commandSilenceDelay.toInt())
        HomeVoiceConfig.saveCommandMaxWaitMs(context, commandMaxWait.toInt())
        HomeVoiceConfig.saveRetryPhoneListenDelayMs(context, retryPhoneDelay.toInt())
        HomeVoiceConfig.saveRetryBluetoothListenDelayMs(context, retryBluetoothDelay.toInt())
        HomeVoiceConfig.saveFollowUpWindowMs(context, followUpWindowMs.toInt())
        HomeVoiceConfig.savePostResponseListenDelayMs(context, postResponseListenDelayMs.toInt())
    }

    LaunchedEffect(currentPage, serviceMode, nightConfigUrl, nightPollSeconds, serviceRunning) {
        if (serviceMode == HomeVoiceConfig.SERVICE_MODE_MANUAL) {
            autoNightPaused = false
            autoNightSummary = "Modo Manual: el modo noche no controla el micrófono."
            return@LaunchedEffect
        }

        if (currentPage != HomeVoicePage.STATUS) {
            return@LaunchedEffect
        }

        while (true) {
            autoNightSummary = "Auto: comprobando modo noche..."

            try {
                val state = withContext(Dispatchers.IO) {
                    NightModeClient.fetch(nightConfigUrl)
                }

                autoNightPaused = state.enabled && state.inNightModeWindow
                autoNightSummary = when {
                    !state.enabled -> "Modo noche global desactivado: la escucha permanece activa."
                    state.inNightModeWindow -> "Dentro del horario ${state.start}-${state.end}: la escucha está pausada."
                    else -> "Fuera del horario ${state.start}-${state.end}: la escucha está activa."
                }
            } catch (e: Exception) {
                autoNightPaused = true
                autoNightSummary = "No he podido leer el modo noche: ${e.message ?: "error desconocido"}."
            }

            val pollMs = (nightPollSeconds.toLong().coerceIn(5L, 3600L)) * 1000L
            delay(pollMs)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            runtimeTitle = HomeVoiceState.getRuntimeTitle(context)
            runtimeDetail = HomeVoiceState.getRuntimeDetail(context)
            runtimeListening = HomeVoiceState.isRuntimeListening(context)
            runtimeTimerName = HomeVoiceState.getRuntimeTimerName(context)
            val timerEnd = HomeVoiceState.getRuntimeTimerEndMs(context)
            runtimeTimerRemainingMs = if (timerEnd > now) timerEnd - now else 0L
            val updatedAt = HomeVoiceState.getRuntimeUpdatedMs(context)
            runtimeUpdatedAgoMs = if (updatedAt > 0L) now - updatedAt else 0L
            runtimeEventLog = HomeVoiceState.getRuntimeEventLog(context)
            v2PipelineState = HomeVoiceState.getV2PipelineState(context)
            v2RmsDbfs = HomeVoiceState.getV2RmsDbfs(context)
            v2NoiseFloorDbfs = HomeVoiceState.getV2NoiseFloorDbfs(context)
            v2VadActive = HomeVoiceState.isV2VadActive(context)
            v2RingMs = HomeVoiceState.getV2RingMs(context)
            val v2UpdatedAt = HomeVoiceState.getV2TelemetryUpdatedMs(context)
            v2UpdatedAgoMs = if (v2UpdatedAt > 0L) now - v2UpdatedAt else 0L
            remoteVoicePhrasesInfo = formatRemoteVoicePhrasesInfo(context)
            delay(500L)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasRequiredPermissions(context)) {
            saveAllConfig()
            startHomeVoiceService(context)
            serviceRunning = true
            HomeVoiceState.setServiceRunning(context, true)
            status = "Activo"
            detail = if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                "Servicio iniciado en modo Auto."
            } else {
                "Servicio iniciado en modo Manual."
            }
        } else {
            status = "Permisos incompletos"
            detail = "HomeVoice necesita permiso de micrófono, notificaciones y Bluetooth si lo usas."
        }
    }

    fun startServiceFromUi() {
        if (hasRequiredPermissions(context)) {
            saveAllConfig()
            startHomeVoiceService(context)
            serviceRunning = true
            HomeVoiceState.setServiceRunning(context, true)
            status = "Activo"
            detail = if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                "Servicio iniciado en modo Auto."
            } else {
                "Servicio iniciado en modo Manual."
            }
        } else {
            permissionLauncher.launch(requiredPermissions())
        }
    }

    fun stopServiceFromUi() {
        stopHomeVoiceService(context)
        serviceRunning = false
        HomeVoiceState.setServiceRunning(context, false)
        status = "Detenido"
        detail = "Servicio detenido."
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 22.dp,
                    top = 42.dp,
                    end = 22.dp,
                    bottom = 22.dp
                ),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "HomeVoice",
                style = MaterialTheme.typography.headlineLarge
            )

            Spacer(modifier = Modifier.height(12.dp))

            when (currentPage) {
                HomeVoicePage.STATUS -> {
                    StatusPage(
                        status = status,
                        detail = detail,
                        serviceRunning = serviceRunning,
                        serviceMode = serviceMode,
                        engineMode = engineMode,
                        autoNightSummary = autoNightSummary,
                        autoNightPaused = autoNightPaused,
                        runtimeTitle = runtimeTitle,
                        runtimeDetail = runtimeDetail,
                        runtimeListening = runtimeListening,
                        runtimeTimerName = runtimeTimerName,
                        runtimeTimerRemainingMs = runtimeTimerRemainingMs,
                        runtimeUpdatedAgoMs = runtimeUpdatedAgoMs,
                        runtimeEventLog = runtimeEventLog,
                        v2PipelineState = v2PipelineState,
                        v2RmsDbfs = v2RmsDbfs,
                        v2NoiseFloorDbfs = v2NoiseFloorDbfs,
                        v2VadActive = v2VadActive,
                        v2RingMs = v2RingMs,
                        v2UpdatedAgoMs = v2UpdatedAgoMs,
                        onAutoModeChange = { enabled ->
                            serviceMode = if (enabled) {
                                HomeVoiceConfig.SERVICE_MODE_AUTO
                            } else {
                                HomeVoiceConfig.SERVICE_MODE_MANUAL
                            }

                            HomeVoiceConfig.saveServiceMode(context, serviceMode)
                            detail = "Modo cambiado. Detén e inicia el servicio para aplicarlo."
                        },
                        onServiceEnabledChange = { enabled ->
                            if (enabled) {
                                startServiceFromUi()
                            } else {
                                stopServiceFromUi()
                            }
                        }
                    )
                }

                HomeVoicePage.CONNECTIONS -> {
                    ConnectionsPage(
                        serverUrl = serverUrl,
                        token = token,
                        geminiApiKey = geminiApiKey,
                        geminiModel = geminiModel,
                        homeLocation = homeLocation,
                        nightConfigUrl = nightConfigUrl,
                        nightPollSeconds = nightPollSeconds,
                        showToken = showToken,
                        onServerUrlChange = { serverUrl = it },
                        onTokenChange = { token = it },
                        onGeminiApiKeyChange = { geminiApiKey = it },
                        onGeminiModelChange = { geminiModel = it },
                        onHomeLocationChange = { homeLocation = it },
                        onNightConfigUrlChange = { nightConfigUrl = it },
                        onNightPollSecondsChange = { nightPollSeconds = it },
                        onShowTokenChange = { showToken = it },
                        onSave = {
                            saveAllConfig()
                            detail = "Conexiones guardadas."
                        }
                    )
                }

                HomeVoicePage.VOICE -> {
                    VoicePage(
                        deviceName = deviceName,
                        engineMode = engineMode,
                        ttsVoiceStyle = ttsVoiceStyle,
                        commandRecognitionMode = commandRecognitionMode,
                        speechLanguageTag = speechLanguageTag,
                        wakeSensitivity = wakeSensitivity,
                        allowWakeWithCommand = allowWakeWithCommand,
                        adaptiveWakeEnabled = adaptiveWakeEnabled,
                        ambientNoisyDbfs = ambientNoisyDbfs,
                        ambientVeryNoisyDbfs = ambientVeryNoisyDbfs,
                        ambientSampleIntervalSeconds = ambientSampleIntervalSeconds,
                        wakePhrases = wakePhrases,
                        movieWakePhrases = movieWakePhrases,
                        extraPhrases = extraPhrases,
                        followUpEndPhrases = followUpEndPhrases,
                        onDeviceNameChange = { deviceName = it },
                        onEngineModeChange = { engineMode = it },
                        onTtsVoiceStyleChange = { ttsVoiceStyle = it },
                        onCommandRecognitionModeChange = { commandRecognitionMode = it },
                        onSpeechLanguageTagChange = { speechLanguageTag = it },
                        onWakeSensitivityChange = { wakeSensitivity = it },
                        onAllowWakeWithCommandChange = { allowWakeWithCommand = it },
                        onAdaptiveWakeEnabledChange = { adaptiveWakeEnabled = it },
                        onAmbientNoisyDbfsChange = { ambientNoisyDbfs = it },
                        onAmbientVeryNoisyDbfsChange = { ambientVeryNoisyDbfs = it },
                        onAmbientSampleIntervalSecondsChange = { ambientSampleIntervalSeconds = it },
                        onWakePhrasesChange = { wakePhrases = it },
                        onMovieWakePhrasesChange = { movieWakePhrases = it },
                        onExtraPhrasesChange = { extraPhrases = it },
                        onFollowUpEndPhrasesChange = { followUpEndPhrases = it },
                        onSave = {
                            saveAllConfig()
                            detail = "Voz guardada. Detén e inicia el servicio para recargar frases."
                        },
                        onTestSpeaker = {
                            saveAllConfig()
                            speaker.speak("HomeVoice está listo.")
                        }
                    )
                }

                HomeVoicePage.TIMINGS -> {
                    TimingsPage(
                        phoneDimeDelay = phoneDimeDelay,
                        bluetoothDimeSpeakDelay = bluetoothDimeSpeakDelay,
                        bluetoothDimeListenDelay = bluetoothDimeListenDelay,
                        bluetoothSpeakDelay = bluetoothSpeakDelay,
                        bluetoothWarmupMs = bluetoothWarmupMs,
                        commandSilenceDelay = commandSilenceDelay,
                        commandMaxWait = commandMaxWait,
                        retryPhoneDelay = retryPhoneDelay,
                        retryBluetoothDelay = retryBluetoothDelay,
                        followUpWindowMs = followUpWindowMs,
                        postResponseListenDelayMs = postResponseListenDelayMs,
                        commandRecognitionMode = commandRecognitionMode,
                        onPhoneDimeDelayChange = {
                            phoneDimeDelay = it
                            bluetoothDimeListenDelay = it
                        },
                        onBluetoothDimeSpeakDelayChange = {
                            bluetoothDimeSpeakDelay = it
                            bluetoothSpeakDelay = it
                        },
                        onBluetoothDimeListenDelayChange = { bluetoothDimeListenDelay = it },
                        onBluetoothSpeakDelayChange = { bluetoothSpeakDelay = it },
                        onBluetoothWarmupMsChange = { bluetoothWarmupMs = it },
                        onCommandSilenceDelayChange = {
                            commandSilenceDelay = it
                            if (commandMaxWait < it + 2000f) {
                                commandMaxWait = it + 2000f
                            }
                        },
                        onCommandMaxWaitChange = { commandMaxWait = maxOf(it, commandSilenceDelay + 2000f) },
                        onRetryPhoneDelayChange = { retryPhoneDelay = it },
                        onRetryBluetoothDelayChange = { retryBluetoothDelay = it },
                        onFollowUpWindowChange = { followUpWindowMs = it },
                        onPostResponseListenDelayChange = {
                            postResponseListenDelayMs = it
                            retryPhoneDelay = it
                            retryBluetoothDelay = it
                        },
                        onApplyFastAndroidPreset = {
                            phoneDimeDelay = RECOMMENDED_DIME_MARGIN_MS
                            bluetoothDimeListenDelay = RECOMMENDED_DIME_MARGIN_MS
                            bluetoothDimeSpeakDelay = RECOMMENDED_BLUETOOTH_SPEAK_MARGIN_MS
                            bluetoothSpeakDelay = RECOMMENDED_BLUETOOTH_SPEAK_MARGIN_MS
                            bluetoothWarmupMs = RECOMMENDED_BLUETOOTH_WARMUP_MS
                            postResponseListenDelayMs = RECOMMENDED_POST_RESPONSE_MARGIN_MS
                            retryPhoneDelay = RECOMMENDED_POST_RESPONSE_MARGIN_MS
                            retryBluetoothDelay = RECOMMENDED_POST_RESPONSE_MARGIN_MS
                            followUpWindowMs = maxOf(followUpWindowMs, RECOMMENDED_FOLLOW_UP_WINDOW_MS)
                            detail = "Perfil rápido Android aplicado. Pulsa Guardar tiempos vinculados."
                        },
                        onSave = {
                            saveAllConfig()
                            detail = "Tiempos guardados."
                        }
                    )
                }

                HomeVoicePage.ADVANCED -> {
                    AdvancedPage(
                        maxCommandFailures = maxCommandFailures,
                        fuzzyCommandCorrectionEnabled = fuzzyCommandCorrectionEnabled,
                        fuzzyCommandThresholdPercent = fuzzyCommandThresholdPercent,
                        fuzzyCommandPhrases = fuzzyCommandPhrases,
                        remoteVoicePhrasesInfo = remoteVoicePhrasesInfo,
                        onMaxCommandFailuresChange = { maxCommandFailures = it },
                        onFuzzyCommandCorrectionEnabledChange = { fuzzyCommandCorrectionEnabled = it },
                        onFuzzyCommandThresholdPercentChange = { fuzzyCommandThresholdPercent = it },
                        onFuzzyCommandPhrasesChange = { fuzzyCommandPhrases = it },
                        onSave = {
                            saveAllConfig()
                            detail = "Avanzado guardado."
                        }
                    )
                }
            }
        }

        NavigationBar {
            BottomNavItem(R.drawable.ic_status_24, "Estado", HomeVoicePage.STATUS, currentPage, onPageSelected = { currentPage = it })
            BottomNavItem(R.drawable.ic_connections_24, "Conexiones", HomeVoicePage.CONNECTIONS, currentPage, onPageSelected = { currentPage = it })
            BottomNavItem(R.drawable.ic_voice_24, "Voz", HomeVoicePage.VOICE, currentPage, onPageSelected = { currentPage = it })
            BottomNavItem(R.drawable.ic_timings_24, "Tiempos", HomeVoicePage.TIMINGS, currentPage, onPageSelected = { currentPage = it })
            BottomNavItem(R.drawable.ic_advanced_24, "Avanzado", HomeVoicePage.ADVANCED, currentPage, onPageSelected = { currentPage = it })
        }
    }
}

@Composable
private fun RowScope.BottomNavItem(
    iconRes: Int,
    description: String,
    page: HomeVoicePage,
    currentPage: HomeVoicePage,
    onPageSelected: (HomeVoicePage) -> Unit
) {
    val selected = currentPage == page
    val tint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .weight(1f)
            .clickable { onPageSelected(page) }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(26.dp)
        )
    }
}

private fun formatRuntimeRemaining(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    return if (safeMs < 1000L) {
        "${safeMs} ms"
    } else {
        val seconds = safeMs / 1000L
        val tenths = (safeMs % 1000L) / 100L
        "$seconds.${tenths} s"
    }
}

@Composable
private fun StatusPage(
    status: String,
    detail: String,
    serviceRunning: Boolean,
    serviceMode: String,
    engineMode: String,
    autoNightSummary: String,
    autoNightPaused: Boolean,
    runtimeTitle: String,
    runtimeDetail: String,
    runtimeListening: Boolean,
    runtimeTimerName: String,
    runtimeTimerRemainingMs: Long,
    runtimeUpdatedAgoMs: Long,
    runtimeEventLog: String,
    v2PipelineState: String,
    v2RmsDbfs: Float,
    v2NoiseFloorDbfs: Float,
    v2VadActive: Boolean,
    v2RingMs: Int,
    v2UpdatedAgoMs: Long,
    onAutoModeChange: (Boolean) -> Unit,
    onServiceEnabledChange: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Estado general", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Servicio: $status", style = MaterialTheme.typography.bodyLarge)
            Text("Modo: ${if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) "Auto" else "Manual"}")
            Text("Motor: ${if (engineMode == HomeVoiceConfig.ENGINE_MODE_V2_EXPERIMENTAL) "HomeVoice 2.0 experimental" else "Legacy estable"}")
            Text("Audio: automático, manos libres Bluetooth si está conectado; si no, Samsung")
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Actividad en tiempo real", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (runtimeListening) "Escuchando ahora" else "No está escuchando ahora",
                style = MaterialTheme.typography.bodyLarge
            )
            Text(runtimeTitle, style = MaterialTheme.typography.bodyMedium)
            if (runtimeDetail.isNotBlank()) {
                Text(runtimeDetail, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (runtimeTimerName.isNotBlank() && runtimeTimerRemainingMs > 0L) {
                Text(
                    text = "Tiempo activo: $runtimeTimerName",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Restante: ${formatRuntimeRemaining(runtimeTimerRemainingMs)}",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text("Sin temporizador activo", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                text = "Actualizado hace ${formatRuntimeRemaining(runtimeUpdatedAgoMs)}",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("HomeVoice 2.0 · telemetría de audio", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Estado pipeline: $v2PipelineState", style = MaterialTheme.typography.bodyMedium)
            Text("VAD básico: ${if (v2VadActive) "voz detectada" else "silencio/ambiente"}")
            Text("RMS actual: ${String.format(java.util.Locale.US, "%.1f", v2RmsDbfs)} dBFS")
            Text("Suelo de ruido estimado: ${String.format(java.util.Locale.US, "%.1f", v2NoiseFloorDbfs)} dBFS")
            Text("Ring buffer cargado: ${v2RingMs} ms")
            Text("Telemetría hace ${formatRuntimeRemaining(v2UpdatedAgoMs)}", style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Esta primera base 2.0 no ejecuta comandos todavía: valida AudioRecord único, ring buffer y VAD antes de conectar wake word real y Whisper.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Cronología para ajustar tiempos", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (runtimeEventLog.isBlank()) "Aún no hay eventos registrados." else runtimeEventLog,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Esta lista no va a la velocidad del contador: conserva los últimos cambios de estado para que puedas ver solapes y huecos.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            SettingSwitchRow(
                title = "Servicio activo",
                subtitle = if (serviceRunning) "HomeVoice está ejecutándose." else "HomeVoice está detenido.",
                checked = serviceRunning,
                onCheckedChange = onServiceEnabledChange
            )

            Divider(modifier = Modifier.padding(vertical = 12.dp))

            SettingSwitchRow(
                title = "Modo automático",
                subtitle = if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                    "El servicio se regula por el JSON de modo noche."
                } else {
                    "Control manual desde esta pantalla."
                },
                checked = serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO,
                onCheckedChange = onAutoModeChange
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Modo noche", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) {
                Text(
                    text = if (autoNightPaused) "Micrófono pausado" else "Micrófono activo",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(autoNightSummary, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("No aplica en modo Manual.", style = MaterialTheme.typography.bodyMedium)
                Text("El JSON de modo noche solo se usa cuando activas el modo automático.")
            }
        }
    }
}

@Composable
private fun ConnectionsPage(
    serverUrl: String,
    token: String,
    geminiApiKey: String,
    geminiModel: String,
    homeLocation: String,
    nightConfigUrl: String,
    nightPollSeconds: Float,
    showToken: Boolean,
    onServerUrlChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onGeminiApiKeyChange: (String) -> Unit,
    onGeminiModelChange: (String) -> Unit,
    onHomeLocationChange: (String) -> Unit,
    onNightConfigUrlChange: (String) -> Unit,
    onNightPollSecondsChange: (Float) -> Unit,
    onShowTokenChange: (Boolean) -> Unit,
    onSave: () -> Unit
) {
    Text("Conexiones", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(12.dp))

    SectionCard(title = "Servidor HomeVoice") {
        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text("Server URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = token,
            onValueChange = onTokenChange,
            label = { Text("Bearer token") },
            singleLine = true,
            visualTransformation = if (showToken) {
                androidx.compose.ui.text.input.VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Gemini") {
        OutlinedTextField(
            value = geminiModel,
            onValueChange = onGeminiModelChange,
            label = { Text("Gemini model") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = geminiApiKey,
            onValueChange = onGeminiApiKeyChange,
            label = { Text("Gemini API key") },
            singleLine = true,
            visualTransformation = if (showToken) {
                androidx.compose.ui.text.input.VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = homeLocation,
            onValueChange = onHomeLocationChange,
            label = { Text("Ubicación para clima/preguntas locales") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        SettingSwitchRow(
            title = "Mostrar claves",
            subtitle = "Muestra u oculta los tokens configurados.",
            checked = showToken,
            onCheckedChange = onShowTokenChange
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Modo noche") {
        Text(
            text = "HomeVoice sigue usando el JSON actual de homestatus para activar o pausar la escucha en modo Auto.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = nightConfigUrl,
            onValueChange = onNightConfigUrlChange,
            label = { Text("Night config URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        SecondsSlider(
            title = "Intervalo de consulta del JSON",
            valueSeconds = nightPollSeconds,
            range = 15f..300f,
            stepSeconds = 5,
            onValueChange = onNightPollSecondsChange
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard {
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar conexiones")
        }
    }
}

@Composable
private fun VoicePage(
    deviceName: String,
    engineMode: String,
    ttsVoiceStyle: String,
    commandRecognitionMode: String,
    speechLanguageTag: String,
    wakeSensitivity: String,
    allowWakeWithCommand: Boolean,
    adaptiveWakeEnabled: Boolean,
    ambientNoisyDbfs: Float,
    ambientVeryNoisyDbfs: Float,
    ambientSampleIntervalSeconds: Float,
    wakePhrases: String,
    movieWakePhrases: String,
    extraPhrases: String,
    followUpEndPhrases: String,
    onDeviceNameChange: (String) -> Unit,
    onEngineModeChange: (String) -> Unit,
    onTtsVoiceStyleChange: (String) -> Unit,
    onCommandRecognitionModeChange: (String) -> Unit,
    onSpeechLanguageTagChange: (String) -> Unit,
    onWakeSensitivityChange: (String) -> Unit,
    onAllowWakeWithCommandChange: (Boolean) -> Unit,
    onAdaptiveWakeEnabledChange: (Boolean) -> Unit,
    onAmbientNoisyDbfsChange: (Float) -> Unit,
    onAmbientVeryNoisyDbfsChange: (Float) -> Unit,
    onAmbientSampleIntervalSecondsChange: (Float) -> Unit,
    onWakePhrasesChange: (String) -> Unit,
    onMovieWakePhrasesChange: (String) -> Unit,
    onExtraPhrasesChange: (String) -> Unit,
    onFollowUpEndPhrasesChange: (String) -> Unit,
    onSave: () -> Unit,
    onTestSpeaker: () -> Unit
) {
    Text("Voz", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(12.dp))

    SectionCard(title = "Dispositivo y audio") {
        OutlinedTextField(
            value = deviceName,
            onValueChange = onDeviceNameChange,
            label = { Text("Device name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Audio automático",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Si hay un manos libres Bluetooth conectado, HomeVoice usará su micrófono y altavoz. Si se desconecta, volverá automáticamente al Samsung.",
            style = MaterialTheme.typography.bodyMedium
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Motor de arquitectura") {
        Text(
            text = "Legacy conserva Vosk + Android avanzado. HomeVoice 2.0 es la nueva base con AudioRecord único, ring buffer y VAD básico; en siguientes iteraciones conectaremos openWakeWord, Silero y Whisper.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        ChoiceSlider(
            title = "Motor principal",
            labels = listOf("Legacy estable", "HomeVoice 2.0"),
            selectedIndex = if (engineMode == HomeVoiceConfig.ENGINE_MODE_V2_EXPERIMENTAL) 1 else 0,
            onSelectedIndexChange = { index ->
                onEngineModeChange(
                    if (index == 1) HomeVoiceConfig.ENGINE_MODE_V2_EXPERIMENTAL else HomeVoiceConfig.ENGINE_MODE_LEGACY
                )
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (engineMode == HomeVoiceConfig.ENGINE_MODE_V2_EXPERIMENTAL) {
                "2.0 activo al reiniciar servicio: no usará Vosk wake; mostrará telemetría del pipeline de audio. Todavía no ejecuta órdenes."
            } else {
                "Legacy activo: comportamiento actual intacto."
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Activación / palabra de activación") {
        Text(
            text = "El wake adaptativo endurece la activación con ruido ambiente: tranquilo usa tu modo elegido, ruido usa Estricto y mucho ruido usa Película.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        val wakeIndex = when (wakeSensitivity) {
            HomeVoiceConfig.WAKE_SENSITIVITY_FLEXIBLE -> 0
            HomeVoiceConfig.WAKE_SENSITIVITY_NORMAL -> 1
            HomeVoiceConfig.WAKE_SENSITIVITY_STRICT -> 2
            HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE -> 3
            else -> 1
        }
        ChoiceSlider(
            title = "Sensibilidad manual",
            labels = listOf("Flexible", "Normal", "Estricto", "Película"),
            selectedIndex = wakeIndex,
            onSelectedIndexChange = { index ->
                onWakeSensitivityChange(
                    when (index) {
                        0 -> HomeVoiceConfig.WAKE_SENSITIVITY_FLEXIBLE
                        2 -> HomeVoiceConfig.WAKE_SENSITIVITY_STRICT
                        3 -> HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE
                        else -> HomeVoiceConfig.WAKE_SENSITIVITY_NORMAL
                    }
                )
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        SettingSwitchRow(
            title = "Permitir activación + comando",
            subtitle = if (allowWakeWithCommand) {
                "Permite decir la orden en la misma frase. En Película solo usa frases largas."
            } else {
                "Más estricto: activación, Dime, y después el comando."
            },
            checked = allowWakeWithCommand,
            onCheckedChange = onAllowWakeWithCommandChange
        )

        Spacer(modifier = Modifier.height(12.dp))
        Divider()
        Spacer(modifier = Modifier.height(12.dp))

        SettingSwitchRow(
            title = "Wake adaptativo por ambiente",
            subtitle = if (adaptiveWakeEnabled) {
                "Tranquilo = manual. Ruido = Estricto. Mucho ruido/película = Película."
            } else {
                "Usa siempre la sensibilidad manual."
            },
            checked = adaptiveWakeEnabled,
            onCheckedChange = onAdaptiveWakeEnabledChange
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Recomendación: mantenlo activado. Si cambia tarde a Película, baja el umbral de mucho ruido; si se endurece demasiado pronto, súbelo.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(10.dp))

        DbfsSlider(
            title = "Ruido → Estricto",
            valueDbfs = ambientNoisyDbfs,
            range = -60f..-25f,
            stepDb = 1,
            onValueChange = onAmbientNoisyDbfsChange
        )

        DbfsSlider(
            title = "Mucho ruido → Película",
            valueDbfs = ambientVeryNoisyDbfs,
            range = -50f..-15f,
            stepDb = 1,
            onValueChange = onAmbientVeryNoisyDbfsChange
        )

        SecondsSlider(
            title = "Comprobar ambiente cada",
            valueSeconds = ambientSampleIntervalSeconds,
            range = 3f..60f,
            stepSeconds = 1,
            onValueChange = onAmbientSampleIntervalSecondsChange
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Reconocimiento de comandos") {
        Text(
            text = "Vosk es offline. Android avanzado entiende mejor algunos acentos, pero puede depender del reconocedor del sistema.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        ChoiceSlider(
            title = "Motor de comandos",
            labels = listOf("Vosk offline", "Android avanzado"),
            selectedIndex = if (commandRecognitionMode == HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID) 1 else 0,
            onSelectedIndexChange = { index ->
                onCommandRecognitionModeChange(
                    if (index == 1) HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID else HomeVoiceConfig.COMMAND_RECOGNITION_VOSK
                )
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        val speechIndex = when (speechLanguageTag) {
            HomeVoiceConfig.SPEECH_LANG_ES_US -> 1
            HomeVoiceConfig.SPEECH_LANG_ES_MX -> 2
            HomeVoiceConfig.SPEECH_LANG_ES_CO -> 3
            HomeVoiceConfig.SPEECH_LANG_ES_AR -> 4
            else -> 0
        }
        ChoiceSlider(
            title = "Español para Android avanzado",
            labels = listOf("es-ES", "es-US", "es-MX", "es-CO", "es-AR"),
            selectedIndex = speechIndex,
            onSelectedIndexChange = { index ->
                onSpeechLanguageTagChange(
                    when (index) {
                        1 -> HomeVoiceConfig.SPEECH_LANG_ES_US
                        2 -> HomeVoiceConfig.SPEECH_LANG_ES_MX
                        3 -> HomeVoiceConfig.SPEECH_LANG_ES_CO
                        4 -> HomeVoiceConfig.SPEECH_LANG_ES_AR
                        else -> HomeVoiceConfig.SPEECH_LANG_ES_ES
                    }
                )
            }
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Voz de respuesta") {
        Text(
            text = "Android puede no tener voces reales de hombre o niño; si no las encuentra, HomeVoice ajusta tono y velocidad.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        val ttsIndex = when (ttsVoiceStyle) {
            HomeVoiceConfig.TTS_VOICE_MALE -> 1
            HomeVoiceConfig.TTS_VOICE_CHILD -> 2
            else -> 0
        }
        ChoiceSlider(
            title = "Estilo de voz",
            labels = listOf("Mujer", "Hombre", "Niño"),
            selectedIndex = ttsIndex,
            onSelectedIndexChange = { index ->
                onTtsVoiceStyleChange(
                    when (index) {
                        1 -> HomeVoiceConfig.TTS_VOICE_MALE
                        2 -> HomeVoiceConfig.TTS_VOICE_CHILD
                        else -> HomeVoiceConfig.TTS_VOICE_FEMALE
                    }
                )
            }
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Frases de activación") {
        Text(
            text = "Usa frases naturales en español. En películas/ruido conviene una frase más larga y poco común.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Normal: “oye asistente”, “asistente escucha”, “casa escucha”.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Película: “oye asistente de casa”, “sistema de casa escucha”, “casa inteligente escucha”.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = wakePhrases,
            onValueChange = onWakePhrasesChange,
            label = { Text("Frases de activación normal, una por línea") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = movieWakePhrases,
            onValueChange = onMovieWakePhrasesChange,
            label = { Text("Frases de activación en película/ruido") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Frases adicionales") {
        OutlinedTextField(
            value = extraPhrases,
            onValueChange = onExtraPhrasesChange,
            label = { Text("Frases extra para Vosk, una por línea") },
            minLines = 5,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = followUpEndPhrases,
            onValueChange = onFollowUpEndPhrasesChange,
            label = { Text("Frases para decir NO / terminar follow-up") },
            minLines = 5,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Estas frases solo cierran la conversación durante el follow-up. Ejemplos: no, no gracias, nada más, eso es todo.",
            style = MaterialTheme.typography.bodySmall
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(onClick = onSave) {
                Text("Guardar voz")
            }

            Button(onClick = onTestSpeaker) {
                Text("Probar altavoz")
            }
        }
    }
}

@Composable
private fun TimingsPage(
    phoneDimeDelay: Float,
    bluetoothDimeSpeakDelay: Float,
    bluetoothDimeListenDelay: Float,
    bluetoothSpeakDelay: Float,
    bluetoothWarmupMs: Float,
    commandSilenceDelay: Float,
    commandMaxWait: Float,
    retryPhoneDelay: Float,
    retryBluetoothDelay: Float,
    followUpWindowMs: Float,
    postResponseListenDelayMs: Float,
    commandRecognitionMode: String,
    onPhoneDimeDelayChange: (Float) -> Unit,
    onBluetoothDimeSpeakDelayChange: (Float) -> Unit,
    onBluetoothDimeListenDelayChange: (Float) -> Unit,
    onBluetoothSpeakDelayChange: (Float) -> Unit,
    onBluetoothWarmupMsChange: (Float) -> Unit,
    onCommandSilenceDelayChange: (Float) -> Unit,
    onCommandMaxWaitChange: (Float) -> Unit,
    onRetryPhoneDelayChange: (Float) -> Unit,
    onRetryBluetoothDelayChange: (Float) -> Unit,
    onFollowUpWindowChange: (Float) -> Unit,
    onPostResponseListenDelayChange: (Float) -> Unit,
    onApplyFastAndroidPreset: () -> Unit,
    onSave: () -> Unit
) {
    val linkedDimeDelay = phoneDimeDelay
    val linkedBluetoothSpeakMargin = bluetoothDimeSpeakDelay
    val linkedResponseMargin = postResponseListenDelayMs
    val minimumCommandMaxWait = commandSilenceDelay + 2000f
    val safeCommandMaxWait = maxOf(commandMaxWait, minimumCommandMaxWait)
    val estimatedSamsungWakeToListen = ESTIMATED_DIME_DURATION_MS + linkedDimeDelay
    val estimatedBluetoothWakeToListen = bluetoothWarmupMs + linkedBluetoothSpeakMargin + ESTIMATED_DIME_DURATION_MS + linkedDimeDelay
    val estimatedSamsungAndroidPrearmReady = ANDROID_DIME_PREARM_OFFSET_MS + ESTIMATED_ANDROID_INTERNAL_GUARDS_MS + ESTIMATED_ANDROID_READY_TYPICAL_MS
    val estimatedBluetoothAndroidPrearmReady = bluetoothWarmupMs + linkedBluetoothSpeakMargin + ANDROID_DIME_PREARM_OFFSET_MS + ESTIMATED_ANDROID_INTERNAL_GUARDS_MS + ESTIMATED_ANDROID_READY_TYPICAL_MS
    val estimatedBluetoothResponseBeforeTts = bluetoothWarmupMs + linkedBluetoothSpeakMargin
    val usesAndroidCommandRecognition = commandRecognitionMode == HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID

    Text("Tiempos de espera", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(12.dp))

    SectionCard(title = "Modo guiado") {
        Text(
            text = "Modo guiado: los 11 tiempos reales se guardan vinculados. Con Android avanzado, la captura se prearma mientras HomeVoice dice “Dime”, pero #1/#3 ahora también protege contra cierres tempranos del reconocedor.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text("#1 y #3 se editan juntos: con Vosk son espera tras “Dime”; con Android avanzado son protección mínima anti-cierre tras terminar “Dime”.", style = MaterialTheme.typography.bodySmall)
        Text("#2 y #4 se editan juntos: margen Bluetooth tras warmup antes de hablar.", style = MaterialTheme.typography.bodySmall)
        Text("#8, #9 y #11 se editan juntos: margen tras terminar una respuesta antes de escuchar.", style = MaterialTheme.typography.bodySmall)
        Text("#7 siempre se fuerza a ser al menos #6 + 2000 ms.", style = MaterialTheme.typography.bodySmall)
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Totales estimados para afinar") {
        Text(
            text = "Duración estimada de “Dime”: ${ESTIMATED_DIME_DURATION_MS} ms.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Samsung con Vosk: wake → escucha ≈ ${estimatedSamsungWakeToListen.toInt()} ms = 850 + #1.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Bluetooth con Vosk: wake → inicio captura ≈ ${estimatedBluetoothWakeToListen.toInt()} ms = #5 + #2 + 850 + #3.",
            style = MaterialTheme.typography.bodySmall
        )
        if (usesAndroidCommandRecognition) {
            Text(
                text = "Samsung con Android prearmado: Android listo típico ≈ ${estimatedSamsungAndroidPrearmReady.toInt()} ms desde que empieza “Dime”; ya no espera a que “Dime” termine.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Bluetooth con Android prearmado: Android listo típico ≈ ${estimatedBluetoothAndroidPrearmReady.toInt()} ms = #5 + #2 + prearm + guardias + READY.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            text = "Bluetooth antes de hablar una respuesta ≈ ${estimatedBluetoothResponseBeforeTts.toInt()} ms = #5 + #4.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = if (usesAndroidCommandRecognition) {
                "Estás usando Android avanzado: #6 y #7 no cierran el comando; Android decide el fin de frase. Ahora #1/#3 impide que un NO_MATCH temprano cierre la escucha antes de Dime + ese margen; si cierra pronto, la app reabre Android en silencio."
            } else {
                "Estás usando Vosk offline: #6 cierra por silencio y #7 es el máximo absoluto de escucha."
            },
            style = MaterialTheme.typography.bodySmall
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Perfil rápido para Android avanzado") {
        Text(
            text = "Este perfil usa prearmado durante “Dime”. Es rápido, pero si Android cierra demasiado pronto, sube #1/#3 para ampliar la protección anti-cierre.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text("#1/#3 = 100 ms · #8/#9/#11 = 250 ms", style = MaterialTheme.typography.bodySmall)
        Text("#5 = 350 ms · #2/#4 = 250 ms · follow-up 4000 ms", style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(10.dp))
        Button(onClick = onApplyFastAndroidPreset, modifier = Modifier.fillMaxWidth()) {
            Text("Aplicar perfil prearmado Android")
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Activación, “Dime” y respuestas") {
        DelaySlider(
            title = "#1/#3 Tras “Dime” / protección anti-cierre",
            valueMs = linkedDimeDelay,
            range = 0f..4000f,
            stepMs = 50,
            onValueChange = {
                onPhoneDimeDelayChange(it)
                onBluetoothDimeListenDelayChange(it)
            }
        )

        DelaySlider(
            title = "#5 Bluetooth: warmup silencioso",
            valueMs = bluetoothWarmupMs,
            range = 0f..1500f,
            stepMs = 50,
            onValueChange = onBluetoothWarmupMsChange
        )

        DelaySlider(
            title = "#2/#4 Bluetooth: margen tras warmup antes de hablar",
            valueMs = linkedBluetoothSpeakMargin,
            range = 0f..1500f,
            stepMs = 50,
            onValueChange = {
                onBluetoothDimeSpeakDelayChange(it)
                onBluetoothSpeakDelayChange(it)
            }
        )

        DelaySlider(
            title = "#8/#9/#11 Tras respuesta: margen antes de escuchar",
            valueMs = linkedResponseMargin,
            range = 0f..5000f,
            stepMs = 100,
            onValueChange = {
                onPostResponseListenDelayChange(it)
                onRetryPhoneDelayChange(it)
                onRetryBluetoothDelayChange(it)
            }
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Captura de comando") {
        if (usesAndroidCommandRecognition) {
            Text(
                text = "Nota: con Android avanzado estos dos tiempos se muestran para Vosk/fallback, pero no controlan cuándo Android cierra la frase. Android usa sus propios parciales/finales; quedan registrados en Logcat como [RECOGNITION][ANDROID].",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        DelaySlider(
            title = "#6 Vosk: silencio para cerrar comando",
            valueMs = commandSilenceDelay,
            range = 700f..3500f,
            stepMs = 100,
            onValueChange = {
                onCommandSilenceDelayChange(it)
                if (safeCommandMaxWait < it + 2000f) {
                    onCommandMaxWaitChange(it + 2000f)
                }
            }
        )

        DelaySlider(
            title = "#7 Vosk: máximo escuchando comando",
            valueMs = safeCommandMaxWait,
            range = minimumCommandMaxWait..15000f,
            stepMs = 500,
            onValueChange = { onCommandMaxWaitChange(maxOf(it, minimumCommandMaxWait)) }
        )

        Text(
            text = "Relación activa: #7 no puede ser menor que #6 + 2000 ms. Ahora el mínimo de #7 es ${minimumCommandMaxWait.toInt()} ms.",
            style = MaterialTheme.typography.bodySmall
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Follow-up") {
        DelaySlider(
            title = "#10 Follow-up: esperar otra interacción",
            valueMs = followUpWindowMs,
            range = 1000f..10000f,
            stepMs = 500,
            onValueChange = onFollowUpWindowChange
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Valores derivados que se guardarán") {
        Text("#1 Samsung tras “Dime” = ${linkedDimeDelay.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#3 Bluetooth tras “Dime” = ${linkedDimeDelay.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#2 Bluetooth antes de decir “Dime” = ${linkedBluetoothSpeakMargin.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#4 Bluetooth antes de hablar respuesta = ${linkedBluetoothSpeakMargin.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#5 Warmup Bluetooth = ${bluetoothWarmupMs.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#6 Cierre por silencio = ${commandSilenceDelay.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#7 Máximo escuchando = ${safeCommandMaxWait.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#8 Reintento Samsung = ${linkedResponseMargin.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#9 Reintento Bluetooth = ${linkedResponseMargin.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#10 Follow-up = ${followUpWindowMs.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        Text("#11 Tras respuesta = ${linkedResponseMargin.toInt()} ms", style = MaterialTheme.typography.bodySmall)
        if (usesAndroidCommandRecognition) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Android avanzado: se prearma durante “Dime”; #1/#3 protege contra cierre temprano tras Dime", style = MaterialTheme.typography.bodySmall)
            Text("Latencia READY real: mírala en Logcat como [ANDROID][READY] latencyMs=...", style = MaterialTheme.typography.bodySmall)
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard {
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar tiempos vinculados")
        }
    }
}

@Composable
private fun AdvancedPage(
    maxCommandFailures: Float,
    fuzzyCommandCorrectionEnabled: Boolean,
    fuzzyCommandThresholdPercent: Float,
    fuzzyCommandPhrases: String,
    remoteVoicePhrasesInfo: String,
    onMaxCommandFailuresChange: (Float) -> Unit,
    onFuzzyCommandCorrectionEnabledChange: (Boolean) -> Unit,
    onFuzzyCommandThresholdPercentChange: (Float) -> Unit,
    onFuzzyCommandPhrasesChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Text("Avanzado", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(12.dp))

    SectionCard(title = "Protección ante comandos no entendidos") {
        Text(
            text = "Si HomeVoice se activa por error y no entiende comandos, vuelve al modo espera tras varios fallos.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        CountSlider(
            title = "Fallos antes de volver a esperar",
            value = maxCommandFailures,
            range = 1f..6f,
            step = 1,
            onValueChange = onMaxCommandFailuresChange
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard(title = "Corrección por similitud") {
        Text(
            text = "Si el reconocedor capta algo parecido a una orden doméstica, HomeVoice puede corregirlo antes de enviarlo al servidor. Ejemplo: ‘entiende la luz’ → ‘enciende la luz’. No se aplica a preguntas, hora, gracias, cancelaciones ni cierres de follow-up.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = remoteVoicePhrasesInfo,
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        SettingSwitchRow(
            title = "Activar corrección por similitud",
            subtitle = "Útil con Android avanzado o Vosk cuando una palabra cambia ligeramente.",
            checked = fuzzyCommandCorrectionEnabled,
            onCheckedChange = onFuzzyCommandCorrectionEnabledChange
        )

        Spacer(modifier = Modifier.height(12.dp))

        CountSlider(
            title = "Similitud mínima (%)",
            value = fuzzyCommandThresholdPercent,
            range = 60f..98f,
            step = 1,
            onValueChange = onFuzzyCommandThresholdPercentChange
        )

        Text(
            text = "Recomendación: empieza en 82%. Si corrige demasiado poco, baja a 78–80%. Si corrige cosas que no debe, sube a 88–92%.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = fuzzyCommandPhrases,
            onValueChange = onFuzzyCommandPhrasesChange,
            label = { Text("Frases fallback locales, una por línea") },
            minLines = 6,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SectionCard {
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar avanzado")
        }
    }
}

@Composable
private fun SectionCard(
    title: String? = null,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(10.dp))
            }
            content()
        }
    }
}

@Composable
private fun ChoiceSlider(
    title: String,
    labels: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit
) {
    val safeLabels = labels.ifEmpty { listOf("-") }
    val maxIndex = safeLabels.lastIndex
    val safeIndex = selectedIndex.coerceIn(0, maxIndex)

    Text(
        text = "$title: ${safeLabels[safeIndex]}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth()
    )

    Slider(
        value = safeIndex.toFloat(),
        onValueChange = { value ->
            onSelectedIndexChange(value.roundToInt().coerceIn(0, maxIndex))
        },
        valueRange = 0f..maxIndex.toFloat(),
        steps = (safeLabels.size - 2).coerceAtLeast(0),
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun VoiceStyleButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Button(onClick = onClick) {
        Text(if (selected) "✓ $label" else label)
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun DbfsSlider(
    title: String,
    valueDbfs: Float,
    range: ClosedFloatingPointRange<Float>,
    stepDb: Int,
    onValueChange: (Float) -> Unit
) {
    val rounded = ((valueDbfs / stepDb).toInt() * stepDb).toFloat().coerceIn(range.start, range.endInclusive)

    Text(
        text = "$title: ${rounded.toInt()} dBFS",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth()
    )

    Slider(
        value = rounded,
        onValueChange = { newValue ->
            val stepped = ((newValue / stepDb).toInt() * stepDb).toFloat().coerceIn(range.start, range.endInclusive)
            onValueChange(stepped)
        },
        valueRange = range,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun DelaySlider(
    title: String,
    valueMs: Float,
    range: ClosedFloatingPointRange<Float>,
    stepMs: Int,
    onValueChange: (Float) -> Unit
) {
    val rounded = ((valueMs / stepMs).toInt() * stepMs).toFloat().coerceIn(range.start, range.endInclusive)

    Text(
        text = "$title: ${rounded.toInt()} ms",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth()
    )

    Slider(
        value = rounded,
        onValueChange = { newValue ->
            val stepped = ((newValue / stepMs).toInt() * stepMs).toFloat().coerceIn(range.start, range.endInclusive)
            onValueChange(stepped)
        },
        valueRange = range,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun SecondsSlider(
    title: String,
    valueSeconds: Float,
    range: ClosedFloatingPointRange<Float>,
    stepSeconds: Int,
    onValueChange: (Float) -> Unit
) {
    val rounded = ((valueSeconds / stepSeconds).toInt() * stepSeconds).toFloat().coerceIn(range.start, range.endInclusive)

    Text(
        text = "$title: ${rounded.toInt()} s",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth()
    )

    Slider(
        value = rounded,
        onValueChange = { newValue ->
            val stepped = ((newValue / stepSeconds).toInt() * stepSeconds).toFloat().coerceIn(range.start, range.endInclusive)
            onValueChange(stepped)
        },
        valueRange = range,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun CountSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Int,
    onValueChange: (Float) -> Unit
) {
    val rounded = ((value / step).toInt() * step).toFloat().coerceIn(range.start, range.endInclusive)

    Text(
        text = "$title: ${rounded.toInt()}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth()
    )

    Slider(
        value = rounded,
        onValueChange = { newValue ->
            val stepped = ((newValue / step).toInt() * step).toFloat().coerceIn(range.start, range.endInclusive)
            onValueChange(stepped)
        },
        valueRange = range,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(8.dp))
}

private fun formatRemoteVoicePhrasesInfo(context: Context): String {
    val info = HomeVoiceRemotePhrases.getSnapshotInfo(context)
    if (info.phraseCount <= 0) {
        return "Frases del servidor: todavía no hay snapshot cargado. Se usará fallback local hasta sincronizar."
    }

    val ageText = if (info.lastSyncMs > 0L) {
        val seconds = ((System.currentTimeMillis() - info.lastSyncMs) / 1000L).coerceAtLeast(0L)
        when {
            seconds < 60 -> "hace ${seconds}s"
            seconds < 3600 -> "hace ${seconds / 60}min"
            else -> "hace ${seconds / 3600}h"
        }
    } else {
        "sin fecha"
    }

    val versionText = info.version.ifBlank { "-" }
    return "Frases del servidor: ${info.phraseCount} frases, ${info.fuzzyPhraseCount} fuzzy, ${info.enabledRuleCount}/${info.ruleCount} reglas activas, sync $ageText, v=$versionText"
}

private fun startHomeVoiceService(context: Context) {
    val intent = Intent(context, HomeVoiceService::class.java)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private fun stopHomeVoiceService(context: Context) {
    val intent = Intent(context, HomeVoiceService::class.java)
    context.stopService(intent)
}

private fun requiredPermissions(): Array<String> {
    val permissions = mutableListOf(
        Manifest.permission.RECORD_AUDIO
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions.add(Manifest.permission.POST_NOTIFICATIONS)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
    }

    return permissions.toTypedArray()
}

private fun hasRequiredPermissions(context: Context): Boolean {
    return requiredPermissions().all { permission ->
        ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }
}
