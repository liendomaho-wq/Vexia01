package com.nova.asistente.system

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.nova.asistente.MainActivity
import com.nova.asistente.R
import com.nova.asistente.core.DeviceActions
import com.nova.asistente.core.RoutineEngine
import com.nova.asistente.data.RoutineItem
import java.util.Calendar

/**
 * Ejecuta rutinas programadas por horario o geocerca GPS en segundo plano
 * de forma amigable con la batería y muestra una notificación real con los pasos realizados.
 */
class RoutineTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val routineId = intent.getStringExtra(EXTRA_ROUTINE_ID) ?: return
        val routine = RoutineEngine.load(context).firstOrNull { it.id == routineId && it.enabled } ?: return
        val actions = DeviceActions(context)
        val log = RoutineEngine.executeActions(context, routine, actions)
        postRoutineNotification(context, routine, log.joinToString(" · "))

        // Reprogramar siguiente día para rutinas con horario fijo
        if (routine.scheduledHour in 0..23) {
            RoutineScheduler.scheduleTimeRoutine(context, routine)
        }
    }

    private fun postRoutineNotification(ctx: Context, routine: RoutineItem, summary: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Rutinas automáticas",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(ch)
        }
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (routine.runBriefing) putExtra("vexia_command", "buenos dias")
        }
        val pi = PendingIntent.getActivity(
            ctx,
            routine.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Rutina activada · ${routine.name}")
            .setContentText(summary.ifBlank { routine.summary })
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(routine.id.hashCode(), notif) }
    }

    companion object {
        const val EXTRA_ROUTINE_ID = "routine_id"
        private const val CHANNEL_ID = "vexia_routines"
    }
}

object RoutineScheduler {
    fun syncAll(ctx: Context, routines: List<RoutineItem>) {
        routines.forEach { r ->
            if (r.enabled && r.scheduledHour in 0..23) {
                scheduleTimeRoutine(ctx, r)
            } else {
                cancelTimeRoutine(ctx, r.id)
            }
        }
    }

    fun scheduleTimeRoutine(ctx: Context, routine: RoutineItem) {
        if (routine.scheduledHour !in 0..23) return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, routine.scheduledHour)
            set(Calendar.MINUTE, routine.scheduledMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        val intent = Intent(ctx, RoutineTriggerReceiver::class.java).apply {
            putExtra(RoutineTriggerReceiver.EXTRA_ROUTINE_ID, routine.id)
        }
        val pi = PendingIntent.getBroadcast(
            ctx,
            routine.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    fun cancelTimeRoutine(ctx: Context, routineId: String) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(ctx, RoutineTriggerReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx,
            routineId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        runCatching { am.cancel(pi) }
    }
}
