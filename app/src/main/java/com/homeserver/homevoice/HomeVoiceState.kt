package com.homeserver.homevoice

import android.content.Context

object HomeVoiceState {
    private const val PREFS_NAME = "homevoice_prefs"
    private const val KEY_SERVICE_RUNNING = "service_running"
    private const val KEY_AMBIENT_WAKE_PROFILE = "ambient_wake_profile"
    private const val KEY_AMBIENT_LEVEL_DBFS = "ambient_level_dbfs"
    private const val KEY_RUNTIME_TITLE = "runtime_title"
    private const val KEY_RUNTIME_DETAIL = "runtime_detail"
    private const val KEY_RUNTIME_LISTENING = "runtime_listening"
    private const val KEY_RUNTIME_TIMER_NAME = "runtime_timer_name"
    private const val KEY_RUNTIME_TIMER_END_MS = "runtime_timer_end_ms"
    private const val KEY_RUNTIME_UPDATED_MS = "runtime_updated_ms"
    private const val KEY_RUNTIME_EVENT_LOG = "runtime_event_log"
    private const val KEY_V2_PIPELINE_STATE = "v2_pipeline_state"
    private const val KEY_V2_RMS_DBFS = "v2_rms_dbfs"
    private const val KEY_V2_NOISE_FLOOR_DBFS = "v2_noise_floor_dbfs"
    private const val KEY_V2_VAD_ACTIVE = "v2_vad_active"
    private const val KEY_V2_RING_MS = "v2_ring_ms"
    private const val KEY_V2_UPDATED_MS = "v2_updated_ms"

    fun setServiceRunning(context: Context, running: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SERVICE_RUNNING, running)
            .apply()
    }

    fun isServiceRunning(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SERVICE_RUNNING, false)
    }

    fun setAmbientWakeProfile(context: Context, profile: String) {
        val clean = when (profile) {
            HomeVoiceConfig.AMBIENT_PROFILE_NOISY -> HomeVoiceConfig.AMBIENT_PROFILE_NOISY
            HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY -> HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY
            else -> HomeVoiceConfig.AMBIENT_PROFILE_QUIET
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AMBIENT_WAKE_PROFILE, clean)
            .apply()
    }

    fun getAmbientWakeProfile(context: Context): String {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_AMBIENT_WAKE_PROFILE, HomeVoiceConfig.AMBIENT_PROFILE_QUIET)

        return when (saved) {
            HomeVoiceConfig.AMBIENT_PROFILE_NOISY -> HomeVoiceConfig.AMBIENT_PROFILE_NOISY
            HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY -> HomeVoiceConfig.AMBIENT_PROFILE_VERY_NOISY
            else -> HomeVoiceConfig.AMBIENT_PROFILE_QUIET
        }
    }

    fun setAmbientLevelDbfs(context: Context, dbfs: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_AMBIENT_LEVEL_DBFS, dbfs)
            .apply()
    }

    fun getAmbientLevelDbfs(context: Context): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_AMBIENT_LEVEL_DBFS, -90f)
    }


    fun setRuntimeState(
        context: Context,
        title: String,
        detail: String = "",
        listening: Boolean = false,
        timerName: String = "",
        timerEndMs: Long = 0L
    ) {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val event = buildRuntimeEventLine(
            now = now,
            title = title,
            detail = detail,
            listening = listening,
            timerName = timerName,
            timerEndMs = timerEndMs
        )
        val updatedLog = appendEventLine(prefs.getString(KEY_RUNTIME_EVENT_LOG, "") ?: "", event)

        prefs.edit()
            .putString(KEY_RUNTIME_TITLE, title)
            .putString(KEY_RUNTIME_DETAIL, detail)
            .putBoolean(KEY_RUNTIME_LISTENING, listening)
            .putString(KEY_RUNTIME_TIMER_NAME, timerName)
            .putLong(KEY_RUNTIME_TIMER_END_MS, timerEndMs)
            .putLong(KEY_RUNTIME_UPDATED_MS, now)
            .putString(KEY_RUNTIME_EVENT_LOG, updatedLog)
            .apply()
    }

    fun setRuntimeTimer(
        context: Context,
        timerName: String,
        timerEndMs: Long,
        title: String? = null,
        detail: String? = null,
        listening: Boolean? = null
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_RUNTIME_TIMER_NAME, timerName)
            .putLong(KEY_RUNTIME_TIMER_END_MS, timerEndMs)
            .putLong(KEY_RUNTIME_UPDATED_MS, System.currentTimeMillis())

        if (title != null) {
            editor.putString(KEY_RUNTIME_TITLE, title)
        }
        if (detail != null) {
            editor.putString(KEY_RUNTIME_DETAIL, detail)
        }
        if (listening != null) {
            editor.putBoolean(KEY_RUNTIME_LISTENING, listening)
        }

        editor.apply()
    }

    fun clearRuntimeTimer(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RUNTIME_TIMER_NAME, "")
            .putLong(KEY_RUNTIME_TIMER_END_MS, 0L)
            .putLong(KEY_RUNTIME_UPDATED_MS, System.currentTimeMillis())
            .apply()
    }

    fun appendRuntimeEvent(context: Context, title: String, detail: String = "") {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val listening = prefs.getBoolean(KEY_RUNTIME_LISTENING, false)
        val timerName = prefs.getString(KEY_RUNTIME_TIMER_NAME, "") ?: ""
        val timerEndMs = prefs.getLong(KEY_RUNTIME_TIMER_END_MS, 0L)
        val event = buildRuntimeEventLine(
            now = now,
            title = title,
            detail = detail,
            listening = listening,
            timerName = timerName,
            timerEndMs = timerEndMs
        )
        val updatedLog = appendEventLine(prefs.getString(KEY_RUNTIME_EVENT_LOG, "") ?: "", event)

        prefs.edit()
            .putString(KEY_RUNTIME_EVENT_LOG, updatedLog)
            .putLong(KEY_RUNTIME_UPDATED_MS, now)
            .apply()
    }

    fun getRuntimeTitle(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RUNTIME_TITLE, "Sin información") ?: "Sin información"
    }

    fun getRuntimeDetail(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RUNTIME_DETAIL, "") ?: ""
    }

    fun isRuntimeListening(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RUNTIME_LISTENING, false)
    }

    fun getRuntimeTimerName(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RUNTIME_TIMER_NAME, "") ?: ""
    }

    fun getRuntimeTimerEndMs(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_RUNTIME_TIMER_END_MS, 0L)
    }

    fun getRuntimeUpdatedMs(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_RUNTIME_UPDATED_MS, 0L)
    }

    fun getRuntimeEventLog(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RUNTIME_EVENT_LOG, "") ?: ""
    }


    fun setV2PipelineTelemetry(
        context: Context,
        state: String,
        rmsDbfs: Float,
        noiseFloorDbfs: Float,
        vadActive: Boolean,
        ringMs: Int
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_V2_PIPELINE_STATE, state)
            .putFloat(KEY_V2_RMS_DBFS, rmsDbfs)
            .putFloat(KEY_V2_NOISE_FLOOR_DBFS, noiseFloorDbfs)
            .putBoolean(KEY_V2_VAD_ACTIVE, vadActive)
            .putInt(KEY_V2_RING_MS, ringMs)
            .putLong(KEY_V2_UPDATED_MS, System.currentTimeMillis())
            .apply()
    }

    fun getV2PipelineState(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_V2_PIPELINE_STATE, "Inactivo") ?: "Inactivo"
    }

    fun getV2RmsDbfs(context: Context): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_V2_RMS_DBFS, -90f)
    }

    fun getV2NoiseFloorDbfs(context: Context): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_V2_NOISE_FLOOR_DBFS, -90f)
    }

    fun isV2VadActive(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_V2_VAD_ACTIVE, false)
    }

    fun getV2RingMs(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_V2_RING_MS, 0)
    }

    fun getV2TelemetryUpdatedMs(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_V2_UPDATED_MS, 0L)
    }

    fun clearRuntimeEventLog(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RUNTIME_EVENT_LOG, "")
            .apply()
    }

    private fun buildRuntimeEventLine(
        now: Long,
        title: String,
        detail: String,
        listening: Boolean,
        timerName: String,
        timerEndMs: Long
    ): String {
        val seconds = (now / 1000L) % 60L
        val minutes = (now / 60000L) % 60L
        val hours = (now / 3600000L) % 24L
        val time = "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        val ear = if (listening) "👂" else "·"
        val timerText = if (timerName.isNotBlank() && timerEndMs > now) {
            val remaining = ((timerEndMs - now) / 100L) / 10.0
            " · $timerName · ${remaining}s"
        } else {
            ""
        }
        val cleanDetail = detail.replace("\n", " ").take(80)
        val detailText = if (cleanDetail.isNotBlank()) " — $cleanDetail" else ""
        return "$time $ear $title$timerText$detailText"
    }

    private fun appendEventLine(currentLog: String, event: String): String {
        val lines = currentLog
            .lines()
            .filter { it.isNotBlank() }
            .toMutableList()

        if (lines.lastOrNull() == event) {
            return lines.joinToString("\n")
        }

        lines.add(event)
        return lines.takeLast(18).joinToString("\n")
    }
}
