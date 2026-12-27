package com.nova.asistente.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nova.asistente.data.VexiaPrefs

/** Restaura la presencia de Vexia tras reiniciar el dispositivo. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        if (VexiaPrefs.guardian(context)) {
            runCatching { context.startForegroundService(Intent(context, GuardianService::class.java)) }
        }
        if (VexiaPrefs.floatOrb(context)) {
            runCatching { context.startForegroundService(Intent(context, FloatingOrbService::class.java)) }
        }
        if (VexiaPrefs.handsFree(context)) {
            runCatching { context.startForegroundService(Intent(context, WakeWordService::class.java)) }
        }
    }
}
