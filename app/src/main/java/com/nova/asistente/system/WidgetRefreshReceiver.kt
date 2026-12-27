package com.nova.asistente.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Actualizador periódico ligero del widget de pantalla de inicio usando AlarmManager inexacto
 * (respeta Doze y el ahorro de batería de Android).
 */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (VexiaWidgetProvider.hasInstalledWidget(context)) {
            VexiaWidgetProvider.updateAllAsync(context, statusOverride = "", probePing = false)
        } else {
            cancel(context)
        }
    }

    companion object {
        private const val REQ_CODE = 8091
        private const val INTERVAL_MS = 15L * 60L * 1000L

        fun schedule(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = pendingIntent(context)
            runCatching {
                am.setInexactRepeating(
                    AlarmManager.RTC,
                    System.currentTimeMillis() + INTERVAL_MS,
                    INTERVAL_MS,
                    pi
                )
            }
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            runCatching { am.cancel(pendingIntent(context)) }
        }

        private fun pendingIntent(context: Context): PendingIntent {
            val i = Intent(context, WidgetRefreshReceiver::class.java)
            return PendingIntent.getBroadcast(
                context,
                REQ_CODE,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
