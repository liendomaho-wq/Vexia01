package com.nova.asistente.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.nova.asistente.data.BluetoothHeadsetInfo

/**
 * Inspector real de auriculares y dispositivos Bluetooth conectados.
 * Usa AudioManager + BluetoothManager + permiso oficial BLUETOOTH_CONNECT (API 31+).
 * Lee el nivel de batería real cuando el auricular lo reporta mediante el perfil estándar de Android.
 */
object BluetoothHelper {
    fun hasConnectPerm(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun inspectHeadset(ctx: Context): BluetoothHeadsetInfo {
        val am = ctx.getSystemService(AudioManager::class.java)
        val audioBtDevices = runCatching {
            am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.filter {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }.orEmpty()
        }.getOrDefault(emptyList())

        val hasAudioBt = audioBtDevices.isNotEmpty()
        val hasPerm = hasConnectPerm(ctx)
        if (!hasPerm) {
            return BluetoothHeadsetInfo(
                connected = hasAudioBt,
                permissionGranted = false,
                deviceName = audioBtDevices.firstOrNull()?.productName?.toString().orEmpty(),
                batteryPct = -1,
                profileLabel = if (hasAudioBt) "Audio Bluetooth" else "Sin permiso"
            )
        }

        val bm = ctx.getSystemService(BluetoothManager::class.java)
        val adapter = bm?.adapter ?: return BluetoothHeadsetInfo(
            connected = hasAudioBt,
            permissionGranted = true,
            deviceName = if (hasAudioBt) "Auricular Bluetooth" else "",
            batteryPct = -1,
            profileLabel = "Bluetooth N/D"
        )
        if (!adapter.isEnabled) {
            return BluetoothHeadsetInfo(
                connected = false,
                permissionGranted = true,
                deviceName = "",
                batteryPct = -1,
                profileLabel = "Apagado"
            )
        }

        val connectedBonded = runCatching {
            adapter.bondedDevices?.firstOrNull { dev -> isDeviceConnected(dev) }
        }.getOrNull()

        if (connectedBonded != null) {
            val name = runCatching { connectedBonded.name }.getOrNull().orEmpty().ifBlank { "Auricular Bluetooth" }
            val bat = readBatteryLevel(connectedBonded)
            val a2dp = runCatching { bm.getConnectionState(connectedBonded, BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
            val hfp = runCatching { bm.getConnectionState(connectedBonded, BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
            val profile = when {
                a2dp && hfp -> "A2DP + HFP"
                a2dp -> "A2DP Audio"
                hfp -> "Manos libres HFP"
                else -> "Conectado"
            }
            return BluetoothHeadsetInfo(
                connected = true,
                permissionGranted = true,
                deviceName = name,
                batteryPct = bat,
                profileLabel = profile
            )
        }

        val fallbackName = audioBtDevices.firstOrNull()?.productName?.toString().orEmpty()
        return BluetoothHeadsetInfo(
            connected = hasAudioBt,
            permissionGranted = true,
            deviceName = fallbackName,
            batteryPct = -1,
            profileLabel = if (hasAudioBt) "Audio activo" else "Desconectado"
        )
    }

    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val method = device.javaClass.getMethod("isConnected")
            (method.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    /** Android expone getBatteryLevel() en BluetoothDevice cuando el dispositivo reporta batería HFP/GATT. */
    private fun readBatteryLevel(device: BluetoothDevice): Int {
        return runCatching {
            val method = device.javaClass.getMethod("getBatteryLevel")
            val pct = (method.invoke(device) as? Int) ?: -1
            if (pct in 0..100) pct else -1
        }.getOrDefault(-1)
    }
}
