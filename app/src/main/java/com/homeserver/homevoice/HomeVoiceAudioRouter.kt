package com.homeserver.homevoice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

class HomeVoiceAudioRouter(private val context: Context) {

    companion object {
        private const val TAG = "HomeVoiceAudioRouter"
    }

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun applyConfiguredRoute(useBluetooth: Boolean): Boolean {
        return if (useBluetooth) {
            useBluetoothAudio()
        } else {
            usePhoneAudio()
            false
        }
    }

    fun usePhoneAudio() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

                val devices = audioManager.availableCommunicationDevices

                val phoneDevice = devices.firstOrNull { device ->
                    device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } ?: devices.firstOrNull { device ->
                    device.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }

                if (phoneDevice != null) {
                    val ok = audioManager.setCommunicationDevice(phoneDevice)
                    Log.d(TAG, "Forced Samsung audio ok=$ok, device=${phoneDevice.productName}")
                } else {
                    audioManager.clearCommunicationDevice()
                    Log.w(TAG, "No built-in communication device found; cleared route")
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false

                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()

                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = true

                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                Log.d(TAG, "Forced Samsung audio on older Android")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to force Samsung audio", e)
        }
    }

    fun useBluetoothAudio(): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.BLUETOOTH_CONNECT
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    Log.w(TAG, "BLUETOOTH_CONNECT permission not granted")
                    usePhoneAudio()
                    return false
                }

                val devices = audioManager.availableCommunicationDevices

                devices.forEach { device ->
                    Log.d(
                        TAG,
                        "Available communication device: type=${device.type}, name=${device.productName}"
                    )
                }

                val bluetoothDevice = devices.firstOrNull { device ->
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }

                if (bluetoothDevice == null) {
                    Log.w(TAG, "No Bluetooth headset/microphone communication device found")
                    usePhoneAudio()
                    return false
                }

                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

                val ok = audioManager.setCommunicationDevice(bluetoothDevice)

                Log.d(
                    TAG,
                    "Bluetooth communication device selected ok=$ok, name=${bluetoothDevice.productName}"
                )

                if (!ok) {
                    usePhoneAudio()
                    return false
                }

                return true
            } else {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

                @Suppress("DEPRECATION")
                audioManager.startBluetoothSco()

                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = true

                Log.d(TAG, "Bluetooth SCO requested on older Android")
                return true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to route audio to Bluetooth", e)
            usePhoneAudio()
            return false
        }
    }

    fun release() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false

                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()

                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }

            audioManager.mode = AudioManager.MODE_NORMAL
            Log.d(TAG, "Audio route released")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release audio route", e)
        }
    }
}