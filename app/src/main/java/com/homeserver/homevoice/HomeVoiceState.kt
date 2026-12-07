package com.homeserver.homevoice

import android.content.Context

object HomeVoiceState {
    private const val PREFS_NAME = "homevoice_prefs"
    private const val KEY_SERVICE_RUNNING = "service_running"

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
}