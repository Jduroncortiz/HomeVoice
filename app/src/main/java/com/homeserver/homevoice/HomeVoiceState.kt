package com.homeserver.homevoice

import android.content.Context

object HomeVoiceState {
    private const val PREFS_NAME = "homevoice_prefs"
    private const val KEY_SERVICE_RUNNING = "service_running"
    private const val KEY_AMBIENT_WAKE_PROFILE = "ambient_wake_profile"
    private const val KEY_AMBIENT_LEVEL_DBFS = "ambient_level_dbfs"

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
}
