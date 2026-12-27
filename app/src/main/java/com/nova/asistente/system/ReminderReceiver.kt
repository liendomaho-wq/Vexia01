package com.nova.asistente.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nova.asistente.MainActivity
import com.nova.asistente.data.VexiaPrefs

/** Recordatorios reales que Vexia programa con AlarmManager. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        runCatching {
            val text = intent?.getStringExtra("text")?.takeIf { it.isNotBlank() }
                ?: "Es hora de tu recordatorio"
            val name = VexiaPrefs.assistantName(context)
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                val ch = NotificationChannel(
                    CHANNEL,
                    "Recordatorios de $name",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Avisos que programaste hablando con tu asistente"
                }
                nm.createNotificationChannel(ch)
            }
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                2,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(context, CHANNEL)
                .setContentTitle("$name te recuerda")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notification)
        }
    }

    companion object {
        private const val CHANNEL = "vexia_reminders"
    }
}
