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

    fun saveAllConfig() {
        HomeVoiceConfig.saveServiceMode(context, serviceMode)
        HomeVoiceConfig.saveServerUrl(context, serverUrl)
        HomeVoiceConfig.saveToken(context, token)
        HomeVoiceConfig.saveGeminiApiKey(context, geminiApiKey)
        HomeVoiceConfig.saveGeminiModel(context, geminiModel)
        HomeVoiceConfig.saveHomeLocation(context, homeLocation)
        HomeVoiceConfig.saveNightConfigUrl(context, nightConfigUrl)
        HomeVoiceConfig.saveNightPollSeconds(context, nightPollSeconds.toInt())
        HomeVoiceConfig.saveMaxCommandFailures(context, maxCommandFailures.toInt())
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
                        autoNightSummary = autoNightSummary,
                        autoNightPaused = autoNightPaused,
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
                        onPhoneDimeDelayChange = { phoneDimeDelay = it },
                        onBluetoothDimeSpeakDelayChange = { bluetoothDimeSpeakDelay = it },
                        onBluetoothDimeListenDelayChange = { bluetoothDimeListenDelay = it },
                        onBluetoothSpeakDelayChange = { bluetoothSpeakDelay = it },
                        onBluetoothWarmupMsChange = { bluetoothWarmupMs = it },
                        onCommandSilenceDelayChange = { commandSilenceDelay = it },
                        onCommandMaxWaitChange = { commandMaxWait = it },
                        onRetryPhoneDelayChange = { retryPhoneDelay = it },
                        onRetryBluetoothDelayChange = { retryBluetoothDelay = it },
                        onFollowUpWindowChange = { followUpWindowMs = it },
                        onSave = {
                            saveAllConfig()
                            detail = "Tiempos guardados."
                        }
                    )
                }

                HomeVoicePage.ADVANCED -> {
                    AdvancedPage(
                        maxCommandFailures = maxCommandFailures,
                        onMaxCommandFailuresChange = { maxCommandFailures = it },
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

@Composable
private fun StatusPage(
    status: String,
    detail: String,
    serviceRunning: Boolean,
    serviceMode: String,
    autoNightSummary: String,
    autoNightPaused: Boolean,
    onAutoModeChange: (Boolean) -> Unit,
    onServiceEnabledChange: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Estado general", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Servicio: $status", style = MaterialTheme.typography.bodyLarge)
            Text("Modo: ${if (serviceMode == HomeVoiceConfig.SERVICE_MODE_AUTO) "Auto" else "Manual"}")
            Text("Audio: automático, manos libres Bluetooth si está conectado; si no, Samsung")
            Text(detail, style = MaterialTheme.typography.bodyMedium)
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

    Spacer(modifier = Modifier.height(10.dp))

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


    Spacer(modifier = Modifier.height(10.dp))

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

    Spacer(modifier = Modifier.height(18.dp))
    Divider()
    Spacer(modifier = Modifier.height(18.dp))

    Text("Modo noche", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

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

    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
        Text("Guardar conexiones")
    }
}

@Composable
private fun VoicePage(
    deviceName: String,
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

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
        value = deviceName,
        onValueChange = onDeviceNameChange,
        label = { Text("Device name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(10.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Audio automático", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Si hay un manos libres Bluetooth conectado, HomeVoice usará su micrófono y altavoz. Si lo apagas o se desconecta, volverá automáticamente al micrófono y altavoz del Samsung.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Activación / palabra de activación", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Endurece la activación con Vosk. En modo Película se usan frases largas configuradas abajo y se exige coincidencia exacta.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "Flexible",
                    selected = wakeSensitivity == HomeVoiceConfig.WAKE_SENSITIVITY_FLEXIBLE,
                    onClick = { onWakeSensitivityChange(HomeVoiceConfig.WAKE_SENSITIVITY_FLEXIBLE) }
                )
                VoiceStyleButton(
                    label = "Normal",
                    selected = wakeSensitivity == HomeVoiceConfig.WAKE_SENSITIVITY_NORMAL,
                    onClick = { onWakeSensitivityChange(HomeVoiceConfig.WAKE_SENSITIVITY_NORMAL) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "Estricto",
                    selected = wakeSensitivity == HomeVoiceConfig.WAKE_SENSITIVITY_STRICT,
                    onClick = { onWakeSensitivityChange(HomeVoiceConfig.WAKE_SENSITIVITY_STRICT) }
                )
                VoiceStyleButton(
                    label = "Película",
                    selected = wakeSensitivity == HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE,
                    onClick = { onWakeSensitivityChange(HomeVoiceConfig.WAKE_SENSITIVITY_MOVIE) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            SettingSwitchRow(
                title = "Permitir activación + comando",
                subtitle = if (allowWakeWithCommand) {
                    "Más cómodo en ambiente tranquilo. En Película solo funciona con frases largas configuradas abajo."
                } else {
                    "Más robusto: primero palabra de activación, luego Dime, luego comando."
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
                    "Tranquilo = sensibilidad configurada. Ruido = Estricto. Mucho ruido/película = Película."
                } else {
                    "Usa siempre la sensibilidad seleccionada arriba."
                },
                checked = adaptiveWakeEnabled,
                onCheckedChange = onAdaptiveWakeEnabledChange
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Recomendación: deja Wake adaptativo activado. Baja el umbral de ruido si cambia tarde a Estricto; súbelo si se endurece demasiado pronto.",
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(10.dp))

            DbfsSlider(
                title = "Umbral Ruido → Estricto",
                valueDbfs = ambientNoisyDbfs,
                range = -60f..-25f,
                stepDb = 1,
                onValueChange = onAmbientNoisyDbfsChange
            )

            DbfsSlider(
                title = "Umbral Mucho ruido → Película",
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
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Reconocimiento de comandos", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Vosk es completamente offline. Android avanzado suele entender mejor distintos acentos, pero puede depender del reconocedor del sistema/Google.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "Vosk offline",
                    selected = commandRecognitionMode == HomeVoiceConfig.COMMAND_RECOGNITION_VOSK,
                    onClick = { onCommandRecognitionModeChange(HomeVoiceConfig.COMMAND_RECOGNITION_VOSK) }
                )
                VoiceStyleButton(
                    label = "Android avanzado",
                    selected = commandRecognitionMode == HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID,
                    onClick = { onCommandRecognitionModeChange(HomeVoiceConfig.COMMAND_RECOGNITION_ANDROID) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Variante de español para Android avanzado", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "ES",
                    selected = speechLanguageTag == HomeVoiceConfig.SPEECH_LANG_ES_ES,
                    onClick = { onSpeechLanguageTagChange(HomeVoiceConfig.SPEECH_LANG_ES_ES) }
                )
                VoiceStyleButton(
                    label = "US",
                    selected = speechLanguageTag == HomeVoiceConfig.SPEECH_LANG_ES_US,
                    onClick = { onSpeechLanguageTagChange(HomeVoiceConfig.SPEECH_LANG_ES_US) }
                )
                VoiceStyleButton(
                    label = "MX",
                    selected = speechLanguageTag == HomeVoiceConfig.SPEECH_LANG_ES_MX,
                    onClick = { onSpeechLanguageTagChange(HomeVoiceConfig.SPEECH_LANG_ES_MX) }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "CO",
                    selected = speechLanguageTag == HomeVoiceConfig.SPEECH_LANG_ES_CO,
                    onClick = { onSpeechLanguageTagChange(HomeVoiceConfig.SPEECH_LANG_ES_CO) }
                )
                VoiceStyleButton(
                    label = "AR",
                    selected = speechLanguageTag == HomeVoiceConfig.SPEECH_LANG_ES_AR,
                    onClick = { onSpeechLanguageTagChange(HomeVoiceConfig.SPEECH_LANG_ES_AR) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Voz de respuesta", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Selecciona el estilo de voz. Android puede no tener voces reales de hombre o niño; si no las encuentra, HomeVoice ajusta tono y velocidad.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                VoiceStyleButton(
                    label = "Mujer",
                    selected = ttsVoiceStyle == HomeVoiceConfig.TTS_VOICE_FEMALE,
                    onClick = { onTtsVoiceStyleChange(HomeVoiceConfig.TTS_VOICE_FEMALE) }
                )
                VoiceStyleButton(
                    label = "Hombre",
                    selected = ttsVoiceStyle == HomeVoiceConfig.TTS_VOICE_MALE,
                    onClick = { onTtsVoiceStyleChange(HomeVoiceConfig.TTS_VOICE_MALE) }
                )
                VoiceStyleButton(
                    label = "Niño",
                    selected = ttsVoiceStyle == HomeVoiceConfig.TTS_VOICE_CHILD,
                    onClick = { onTtsVoiceStyleChange(HomeVoiceConfig.TTS_VOICE_CHILD) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Frases de activación", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Usa frases naturales en español y evita palabras difíciles de pronunciar. En películas/ruido conviene una frase más larga y poco común.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Recomendadas normal: “oye asistente”, “asistente escucha”, “casa escucha”.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Recomendadas película: “oye asistente de casa”, “sistema de casa escucha”, “casa inteligente escucha”.",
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
    }

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
        value = extraPhrases,
        onValueChange = onExtraPhrasesChange,
        label = { Text("Frases extra para Vosk, una por línea") },
        minLines = 5,
        maxLines = 10,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
        value = followUpEndPhrases,
        onValueChange = onFollowUpEndPhrasesChange,
        label = { Text("Frases para decir NO / terminar follow-up, una por línea") },
        minLines = 5,
        maxLines = 10,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(10.dp))

    Text(
        text = "Estas frases solo cierran la conversación durante el follow-up. Ejemplos: no, no gracias, nada más, eso es todo.",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(10.dp))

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
    onSave: () -> Unit
) {
    Text("Tiempos de espera", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(10.dp))

    DelaySlider(
        title = "Samsung: escuchar tras “Dime”",
        valueMs = phoneDimeDelay,
        range = 300f..2500f,
        stepMs = 50,
        onValueChange = onPhoneDimeDelayChange
    )

    DelaySlider(
        title = "Bluetooth: decir “Dime” tras warmup",
        valueMs = bluetoothDimeSpeakDelay,
        range = 300f..2500f,
        stepMs = 50,
        onValueChange = onBluetoothDimeSpeakDelayChange
    )

    DelaySlider(
        title = "Bluetooth: escuchar tras “Dime”",
        valueMs = bluetoothDimeListenDelay,
        range = 1000f..5000f,
        stepMs = 100,
        onValueChange = onBluetoothDimeListenDelayChange
    )

    DelaySlider(
        title = "Bluetooth: hablar respuesta tras warmup",
        valueMs = bluetoothSpeakDelay,
        range = 300f..2500f,
        stepMs = 50,
        onValueChange = onBluetoothSpeakDelayChange
    )

    DelaySlider(
        title = "Bluetooth: warmup silencioso",
        valueMs = bluetoothWarmupMs,
        range = 200f..2000f,
        stepMs = 50,
        onValueChange = onBluetoothWarmupMsChange
    )

    DelaySlider(
        title = "Vosk: silencio para cerrar comando",
        valueMs = commandSilenceDelay,
        range = 1000f..5000f,
        stepMs = 100,
        onValueChange = onCommandSilenceDelayChange
    )

    DelaySlider(
        title = "Vosk: máximo escuchando comando",
        valueMs = commandMaxWait,
        range = 5000f..20000f,
        stepMs = 500,
        onValueChange = onCommandMaxWaitChange
    )

    DelaySlider(
        title = "Reintento Samsung: volver a escuchar",
        valueMs = retryPhoneDelay,
        range = 1000f..5000f,
        stepMs = 100,
        onValueChange = onRetryPhoneDelayChange
    )

    DelaySlider(
        title = "Reintento Bluetooth: volver a escuchar",
        valueMs = retryBluetoothDelay,
        range = 1500f..7000f,
        stepMs = 100,
        onValueChange = onRetryBluetoothDelayChange
    )

    DelaySlider(
        title = "Follow-up: esperar otra interacción",
        valueMs = followUpWindowMs,
        range = 1000f..15000f,
        stepMs = 500,
        onValueChange = onFollowUpWindowChange
    )

    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
        Text("Guardar tiempos")
    }
}

@Composable
private fun AdvancedPage(
    maxCommandFailures: Float,
    onMaxCommandFailuresChange: (Float) -> Unit,
    onSave: () -> Unit
) {
    Text("Avanzado", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())

    Spacer(modifier = Modifier.height(10.dp))

    Text(
        text = "Para evitar falsos despertares en conversaciones, llamadas o películas, HomeVoice deja de pedir comandos tras varios fallos y vuelve al modo de espera.",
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

    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
        Text("Guardar avanzado")
    }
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
