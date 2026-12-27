package com.nova.asistente.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.nova.asistente.MainActivity
import com.nova.asistente.data.VexiaPrefs

/** Servicio en primer plano que mantiene a Vexia disponible con una notificación discreta. */
class GuardianService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val name = VexiaPrefs.assistantName(this)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "$name · Siempre disponible", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Mantiene el núcleo de $name listo para responder al instante"
                    setShowBadge(false)
                }
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            putExtra("vexia_listen", true)
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            10,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setContentTitle("$name está lista")
            .setContentText("Toca para hablar al instante")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        runCatching { startForeground(NOTIF_ID, notif) }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "vexia_guardian"
        private const val NOTIF_ID = 4041
    }
}
