package com.homeserver.homevoice

import android.content.Context

object HomeVoiceConfig {
    const val SERVICE_MODE_MANUAL = "manual"
    const val SERVICE_MODE_AUTO = "auto"

    const val TTS_VOICE_FEMALE = "female"
    const val TTS_VOICE_MALE = "male"
    const val TTS_VOICE_CHILD = "child"

    const val COMMAND_RECOGNITION_VOSK = "vosk"
    const val COMMAND_RECOGNITION_ANDROID = "android"

    const val SPEECH_LANG_ES_ES = "es-ES"
    const val SPEECH_LANG_ES_US = "es-US"
    const val SPEECH_LANG_ES_MX = "es-MX"
    const val SPEECH_LANG_ES_CO = "es-CO"
    const val SPEECH_LANG_ES_AR = "es-AR"

    const val WAKE_SENSITIVITY_FLEXIBLE = "flexible"
    const val WAKE_SENSITIVITY_NORMAL = "normal"
    const val WAKE_SENSITIVITY_STRICT = "strict"
    const val WAKE_SENSITIVITY_MOVIE = "movie"

    const val AMBIENT_PROFILE_QUIET = "quiet"
    const val AMBIENT_PROFILE_NOISY = "noisy"
    const val AMBIENT_PROFILE_VERY_NOISY = "very_noisy"

    private const val PREFS_NAME = "homevoice_config"

    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_TOKEN = "token"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_EXTRA_PHRASES = "extra_phrases"
    private const val KEY_WAKE_PHRASES = "wake_phrases"
    private const val KEY_MOVIE_WAKE_PHRASES = "movie_wake_phrases"
    private const val KEY_FOLLOW_UP_END_PHRASES = "follow_up_end_phrases"
    private const val KEY_USE_BLUETOOTH_AUDIO = "use_bluetooth_audio"
    private const val KEY_GEMINI_API_KEY = "gemini_api_key"
    private const val KEY_GEMINI_MODEL = "gemini_model"
    private const val KEY_HOME_LOCATION = "home_location"
    private const val KEY_TTS_VOICE_STYLE = "tts_voice_style"
    private const val KEY_COMMAND_RECOGNITION_MODE = "command_recognition_mode"
    private const val KEY_SPEECH_LANGUAGE_TAG = "speech_language_tag"
    private const val KEY_WAKE_SENSITIVITY = "wake_sensitivity"
    private const val KEY_ALLOW_WAKE_WITH_COMMAND = "allow_wake_with_command"
    private const val KEY_ADAPTIVE_WAKE_ENABLED = "adaptive_wake_enabled"
    private const val KEY_AMBIENT_NOISY_DBFS = "ambient_noisy_dbfs"
    private const val KEY_AMBIENT_VERY_NOISY_DBFS = "ambient_very_noisy_dbfs"
    private const val KEY_AMBIENT_SAMPLE_INTERVAL_SECONDS = "ambient_sample_interval_seconds"

    private const val KEY_SERVICE_MODE = "service_mode"
    private const val KEY_NIGHT_CONFIG_URL = "night_config_url"
    private const val KEY_NIGHT_POLL_SECONDS = "night_poll_seconds"
    private const val KEY_MAX_COMMAND_FAILURES = "max_command_failures"

    private const val KEY_PHONE_DIME_LISTEN_DELAY_MS = "phone_dime_listen_delay_ms"
    private const val KEY_BLUETOOTH_DIME_SPEAK_DELAY_MS = "bluetooth_dime_speak_delay_ms"
    private const val KEY_BLUETOOTH_DIME_LISTEN_DELAY_MS = "bluetooth_dime_listen_delay_ms"
    private const val KEY_BLUETOOTH_SPEAK_DELAY_MS = "bluetooth_speak_delay_ms"
    private const val KEY_BLUETOOTH_WARMUP_MS = "bluetooth_warmup_ms"
    private const val KEY_COMMAND_SILENCE_DELAY_MS = "command_silence_delay_ms"
    private const val KEY_COMMAND_MAX_WAIT_MS = "command_max_wait_ms"
    private const val KEY_RETRY_PHONE_LISTEN_DELAY_MS = "retry_phone_listen_delay_ms"
    private const val KEY_RETRY_BLUETOOTH_LISTEN_DELAY_MS = "retry_bluetooth_listen_delay_ms"
    private const val KEY_FOLLOW_UP_WINDOW_MS = "follow_up_window_ms"

    fun saveServerUrl(context: Context, value: String) {
        prefs(context).edit().putString(KEY_SERVER_URL, value.trim()).apply()
    }

    fun saveToken(context: Context, value: String) {
        prefs(context).edit().putString(KEY_TOKEN, value.trim()).apply()
    }

    fun saveDeviceName(context: Context, value: String) {
        prefs(context).edit().putString(KEY_DEVICE_NAME, value.trim()).apply()
    }

    fun saveExtraPhrases(context: Context, value: String) {
        prefs(context).edit().putString(KEY_EXTRA_PHRASES, value.trim()).apply()
    }

    fun saveWakePhrases(context: Context, value: String) {
        prefs(context).edit().putString(KEY_WAKE_PHRASES, value.trim()).apply()
    }

    fun saveMovieWakePhrases(context: Context, value: String) {
        prefs(context).edit().putString(KEY_MOVIE_WAKE_PHRASES, value.trim()).apply()
    }

    fun saveFollowUpEndPhrases(context: Context, value: String) {
        prefs(context).edit().putString(KEY_FOLLOW_UP_END_PHRASES, value.trim()).apply()
    }

    fun saveUseBluetoothAudio(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_USE_BLUETOOTH_AUDIO, value).apply()
    }

    fun saveServiceMode(context: Context, value: String) {
        val clean = if (value == SERVICE_MODE_AUTO) SERVICE_MODE_AUTO else SERVICE_MODE_MANUAL
        prefs(context).edit().putString(KEY_SERVICE_MODE, clean).apply()
    }

    fun saveNightConfigUrl(context: Context, value: String) {
        prefs(context).edit().putString(KEY_NIGHT_CONFIG_URL, value.trim()).apply()
    }

    fun saveNightPollSeconds(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_NIGHT_POLL_SECONDS, value.coerceIn(15, 3600)).apply()
    }

    fun saveMaxCommandFailures(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_MAX_COMMAND_FAILURES, value.coerceIn(1, 10)).apply()
    }

    fun getServerUrl(context: Context): String {
        return prefs(context).getString(KEY_SERVER_URL, "http://server.home") ?: "http://server.home"
    }

    fun getToken(context: Context): String {
        return prefs(context).getString(KEY_TOKEN, "") ?: ""
    }

    fun getDeviceName(context: Context): String {
        return prefs(context).getString(KEY_DEVICE_NAME, "A32") ?: "A32"
    }

    fun getUseBluetoothAudio(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_USE_BLUETOOTH_AUDIO, false)
    }

    fun getServiceMode(context: Context): String {
        return prefs(context).getString(KEY_SERVICE_MODE, SERVICE_MODE_MANUAL) ?: SERVICE_MODE_MANUAL
    }

    fun getNightConfigUrl(context: Context): String {
        return prefs(context).getString(KEY_NIGHT_CONFIG_URL, "http://server.home/homestatus-config.json")
            ?: "http://server.home/homestatus-config.json"
    }

    fun getNightPollSeconds(context: Context): Int {
        return prefs(context).getInt(KEY_NIGHT_POLL_SECONDS, 60).coerceIn(15, 3600)
    }

    fun getMaxCommandFailures(context: Context): Int {
        return prefs(context).getInt(KEY_MAX_COMMAND_FAILURES, 3).coerceIn(1, 10)
    }

    fun getWakePhrasesText(context: Context): String {
        return prefs(context).getString(KEY_WAKE_PHRASES, defaultWakePhrases()) ?: defaultWakePhrases()
    }

    fun getWakePhrasesList(context: Context): List<String> {
        return getWakePhrasesText(context)
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun getMovieWakePhrasesText(context: Context): String {
        return prefs(context).getString(KEY_MOVIE_WAKE_PHRASES, defaultMovieWakePhrases())
            ?: defaultMovieWakePhrases()
    }

    fun getMovieWakePhrasesList(context: Context): List<String> {
        return getMovieWakePhrasesText(context)
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun getExtraPhrasesText(context: Context): String {
        return prefs(context).getString(KEY_EXTRA_PHRASES, defaultExtraPhrases()) ?: defaultExtraPhrases()
    }

    fun getExtraPhrasesList(context: Context): List<String> {
        return getExtraPhrasesText(context)
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun getFollowUpEndPhrasesText(context: Context): String {
        return prefs(context).getString(KEY_FOLLOW_UP_END_PHRASES, defaultFollowUpEndPhrases())
            ?: defaultFollowUpEndPhrases()
    }

    fun getFollowUpEndPhrasesList(context: Context): List<String> {
        return getFollowUpEndPhrasesText(context)
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun defaultWakePhrases(): String {
        return """
            oye asistente
            asistente escucha
            casa escucha
            oye casa
        """.trimIndent()
    }

    private fun defaultMovieWakePhrases(): String {
        return """
            oye asistente de casa
            asistente de casa despierta
            sistema de casa escucha
            casa inteligente escucha
            asistente doméstico escucha
        """.trimIndent()
    }

    private fun defaultExtraPhrases(): String {
        return """
            enciende el ventilador
            prende el ventilador
            apaga el ventilador
            pon el ventilador
            quita el ventilador
            enciende el abanico
            prende el abanico
            apaga el abanico
            enciende el clima
            prende el clima
            apaga el clima
            pon el clima
            sube el clima
            baja el clima
            prende la luz
            prende las luces
            apaga la luz
            apaga las luces
            prende la lampara
            apaga la lampara
            prende el foco
            apaga el foco
            oye asistente enciende el ventilador
            casa escucha apaga el ventilador
        """.trimIndent()
    }

    private fun defaultFollowUpEndPhrases(): String {
        return """
            no
            no gracias
            no muchas gracias
            no necesito nada mas
            no necesito mas
            nada mas
            nada mas gracias
            gracias nada mas
            eso es todo
            eso era todo
            eso seria todo
            gracias eso es todo
            muchas gracias eso es todo
            ya esta
            ya esta gracias
            gracias ya esta
            listo
            listo gracias
            gracias listo
            todo listo
            por ahora nada mas
            gracias por ahora
        """.trimIndent()
    }

    fun saveGeminiApiKey(context: Context, value: String) {
        prefs(context).edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()
    }

    fun saveGeminiModel(context: Context, value: String) {
        prefs(context).edit().putString(KEY_GEMINI_MODEL, value.trim()).apply()
    }

    fun saveHomeLocation(context: Context, value: String) {
        prefs(context).edit().putString(KEY_HOME_LOCATION, value.trim()).apply()
    }

    fun getGeminiApiKey(context: Context): String {
        return prefs(context).getString(KEY_GEMINI_API_KEY, "") ?: ""
    }

    fun getGeminiModel(context: Context): String {
        return prefs(context).getString(KEY_GEMINI_MODEL, "gemini-2.5-flash-lite")
            ?: "gemini-2.5-flash-lite"
    }

    fun getHomeLocation(context: Context): String {
        return prefs(context).getString(KEY_HOME_LOCATION, "Leuven, Belgium") ?: "Leuven, Belgium"
    }

    fun saveTtsVoiceStyle(context: Context, value: String) {
        val clean = when (value) {
            TTS_VOICE_MALE -> TTS_VOICE_MALE
            TTS_VOICE_CHILD -> TTS_VOICE_CHILD
            else -> TTS_VOICE_FEMALE
        }
        prefs(context).edit().putString(KEY_TTS_VOICE_STYLE, clean).apply()
    }

    fun getTtsVoiceStyle(context: Context): String {
        val saved = prefs(context).getString(KEY_TTS_VOICE_STYLE, TTS_VOICE_FEMALE)
        return when (saved) {
            TTS_VOICE_MALE -> TTS_VOICE_MALE
            TTS_VOICE_CHILD -> TTS_VOICE_CHILD
            else -> TTS_VOICE_FEMALE
        }
    }

    fun saveCommandRecognitionMode(context: Context, value: String) {
        val clean = when (value) {
            COMMAND_RECOGNITION_ANDROID -> COMMAND_RECOGNITION_ANDROID
            else -> COMMAND_RECOGNITION_VOSK
        }
        prefs(context).edit().putString(KEY_COMMAND_RECOGNITION_MODE, clean).apply()
    }

    fun getCommandRecognitionMode(context: Context): String {
        val saved = prefs(context).getString(KEY_COMMAND_RECOGNITION_MODE, COMMAND_RECOGNITION_VOSK)
        return when (saved) {
            COMMAND_RECOGNITION_ANDROID -> COMMAND_RECOGNITION_ANDROID
            else -> COMMAND_RECOGNITION_VOSK
        }
    }

    fun saveSpeechLanguageTag(context: Context, value: String) {
        val clean = when (value) {
            SPEECH_LANG_ES_US -> SPEECH_LANG_ES_US
            SPEECH_LANG_ES_MX -> SPEECH_LANG_ES_MX
            SPEECH_LANG_ES_CO -> SPEECH_LANG_ES_CO
            SPEECH_LANG_ES_AR -> SPEECH_LANG_ES_AR
            else -> SPEECH_LANG_ES_ES
        }
        prefs(context).edit().putString(KEY_SPEECH_LANGUAGE_TAG, clean).apply()
    }

    fun getSpeechLanguageTag(context: Context): String {
        val saved = prefs(context).getString(KEY_SPEECH_LANGUAGE_TAG, SPEECH_LANG_ES_ES)
        return when (saved) {
            SPEECH_LANG_ES_US -> SPEECH_LANG_ES_US
            SPEECH_LANG_ES_MX -> SPEECH_LANG_ES_MX
            SPEECH_LANG_ES_CO -> SPEECH_LANG_ES_CO
            SPEECH_LANG_ES_AR -> SPEECH_LANG_ES_AR
            else -> SPEECH_LANG_ES_ES
        }
    }

    fun saveWakeSensitivity(context: Context, value: String) {
        val clean = when (value) {
            WAKE_SENSITIVITY_FLEXIBLE -> WAKE_SENSITIVITY_FLEXIBLE
            WAKE_SENSITIVITY_NORMAL -> WAKE_SENSITIVITY_NORMAL
            WAKE_SENSITIVITY_MOVIE -> WAKE_SENSITIVITY_MOVIE
            else -> WAKE_SENSITIVITY_STRICT
        }
        prefs(context).edit().putString(KEY_WAKE_SENSITIVITY, clean).apply()
    }

    fun getWakeSensitivity(context: Context): String {
        val saved = prefs(context).getString(KEY_WAKE_SENSITIVITY, WAKE_SENSITIVITY_STRICT)
        return when (saved) {
            WAKE_SENSITIVITY_FLEXIBLE -> WAKE_SENSITIVITY_FLEXIBLE
            WAKE_SENSITIVITY_NORMAL -> WAKE_SENSITIVITY_NORMAL
            WAKE_SENSITIVITY_MOVIE -> WAKE_SENSITIVITY_MOVIE
            else -> WAKE_SENSITIVITY_STRICT
        }
    }

    fun saveAllowWakeWithCommand(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALLOW_WAKE_WITH_COMMAND, value).apply()
    }

    fun getAllowWakeWithCommand(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_ALLOW_WAKE_WITH_COMMAND, false)
    }

    fun saveAdaptiveWakeEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ADAPTIVE_WAKE_ENABLED, value).apply()
    }

    fun getAdaptiveWakeEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_ADAPTIVE_WAKE_ENABLED, true)
    }

    fun saveAmbientNoisyDbfs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_AMBIENT_NOISY_DBFS, value.coerceIn(-70, -15)).apply()
    }

    fun getAmbientNoisyDbfs(context: Context): Int {
        return prefs(context).getInt(KEY_AMBIENT_NOISY_DBFS, -44).coerceIn(-70, -15)
    }

    fun saveAmbientVeryNoisyDbfs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_AMBIENT_VERY_NOISY_DBFS, value.coerceIn(-70, -15)).apply()
    }

    fun getAmbientVeryNoisyDbfs(context: Context): Int {
        return prefs(context).getInt(KEY_AMBIENT_VERY_NOISY_DBFS, -32).coerceIn(-70, -15)
    }

    fun saveAmbientSampleIntervalSeconds(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_AMBIENT_SAMPLE_INTERVAL_SECONDS, value.coerceIn(3, 120)).apply()
    }

    fun getAmbientSampleIntervalSeconds(context: Context): Int {
        return prefs(context).getInt(KEY_AMBIENT_SAMPLE_INTERVAL_SECONDS, 12).coerceIn(3, 120)
    }

    fun savePhoneDimeListenDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_PHONE_DIME_LISTEN_DELAY_MS, value).apply()
    }

    fun saveBluetoothDimeSpeakDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_BLUETOOTH_DIME_SPEAK_DELAY_MS, value).apply()
    }

    fun saveBluetoothDimeListenDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_BLUETOOTH_DIME_LISTEN_DELAY_MS, value).apply()
    }

    fun saveBluetoothSpeakDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_BLUETOOTH_SPEAK_DELAY_MS, value).apply()
    }

    fun saveBluetoothWarmupMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_BLUETOOTH_WARMUP_MS, value).apply()
    }

    fun saveCommandSilenceDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_COMMAND_SILENCE_DELAY_MS, value).apply()
    }

    fun saveCommandMaxWaitMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_COMMAND_MAX_WAIT_MS, value).apply()
    }

    fun saveRetryPhoneListenDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_RETRY_PHONE_LISTEN_DELAY_MS, value).apply()
    }

    fun saveRetryBluetoothListenDelayMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_RETRY_BLUETOOTH_LISTEN_DELAY_MS, value).apply()
    }

    fun saveFollowUpWindowMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_FOLLOW_UP_WINDOW_MS, value.coerceIn(1000, 20000)).apply()
    }

    fun getPhoneDimeListenDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_PHONE_DIME_LISTEN_DELAY_MS, 850)
    }

    fun getBluetoothDimeSpeakDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_BLUETOOTH_DIME_SPEAK_DELAY_MS, 700)
    }

    fun getBluetoothDimeListenDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_BLUETOOTH_DIME_LISTEN_DELAY_MS, 2100)
    }

    fun getBluetoothSpeakDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_BLUETOOTH_SPEAK_DELAY_MS, 900)
    }

    fun getBluetoothWarmupMs(context: Context): Int {
        return prefs(context).getInt(KEY_BLUETOOTH_WARMUP_MS, 700)
    }

    fun getCommandSilenceDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_COMMAND_SILENCE_DELAY_MS, 2600)
    }

    fun getCommandMaxWaitMs(context: Context): Int {
        return prefs(context).getInt(KEY_COMMAND_MAX_WAIT_MS, 12000)
    }

    fun getRetryPhoneListenDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_RETRY_PHONE_LISTEN_DELAY_MS, 2100)
    }

    fun getRetryBluetoothListenDelayMs(context: Context): Int {
        return prefs(context).getInt(KEY_RETRY_BLUETOOTH_LISTEN_DELAY_MS, 3300)
    }

    fun getFollowUpWindowMs(context: Context): Int {
        return prefs(context).getInt(KEY_FOLLOW_UP_WINDOW_MS, 5000).coerceIn(1000, 20000)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
