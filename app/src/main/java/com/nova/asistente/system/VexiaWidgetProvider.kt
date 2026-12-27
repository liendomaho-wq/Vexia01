package com.nova.asistente.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.nova.asistente.MainActivity
import com.nova.asistente.R
import com.nova.asistente.core.DeviceCleaner
import com.nova.asistente.core.SoundEffects
import com.nova.asistente.data.VexiaPrefs
import java.util.Locale

/**
 * Widget holográfico de pantalla de inicio de Vexia con telemetría en vivo,
 * optimización real de caché/basura desde la pantalla principal y acceso directo por voz.
 */
class VexiaWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshReceiver.schedule(context)
    }

    override fun onDisabled(context: Context) {
        WidgetRefreshReceiver.cancel(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRefreshReceiver.schedule(context)
        updateAllAsync(context, statusOverride = "", probePing = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                SoundEffects.playActionAck(context)
                updateAllAsync(context, statusOverride = "ACTUALIZANDO TELEMETRÍA…", probePing = true)
            }
            ACTION_OPTIMIZE -> {
                Thread({
                    val report = DeviceCleaner.clean(context)
                    SoundEffects.playCleanChime(context)
                    val msg = if (report.freedBytes > 0L) {
                        String.format(Locale.US, "LIBERADOS %.1f MB · %d ARCHIVOS", report.freedMb, report.filesDeleted)
                    } else {
                        "SISTEMA LIMPIO · SIN BASURA"
                    }
                    pushFrame(context, statusOverride = msg, probePing = true)
                }, "vexia-widget-clean").start()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.nova.asistente.WIDGET_REFRESH"
        const val ACTION_OPTIMIZE = "com.nova.asistente.WIDGET_OPTIMIZE"

        fun requestPin(context: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, VexiaWidgetProvider::class.java)
            return if (mgr.isRequestPinAppWidgetSupported) {
                runCatching { mgr.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
            } else {
                false
            }
        }

        fun hasInstalledWidget(context: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, VexiaWidgetProvider::class.java))
            return ids.isNotEmpty()
        }

        fun updateAllAsync(context: Context, statusOverride: String = "", probePing: Boolean = false) {
            val appCtx = context.applicationContext
            Thread({
                pushFrame(appCtx, statusOverride, probePing)
            }, "vexia-widget-update").start()
        }

        private fun pushFrame(ctx: Context, statusOverride: String, probePing: Boolean) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, VexiaWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val phase = ((VexiaPrefs.getFloat(ctx, "widget_phase", 0f) + 0.45f) % 62.8f)
            VexiaPrefs.set(ctx, "widget_phase", phase.toString())

            val tel = VexiaWidgetRenderer.collectRealTelemetry(ctx, statusOverride, phase, probePing)
            val bmp = VexiaWidgetRenderer.render(tel)

            val micIntent = Intent(ctx, MainActivity::class.java).apply {
                action = Intent.ACTION_ASSIST
                putExtra("vexia_listen", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val micPi = PendingIntent.getActivity(
                ctx, 701, micIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val refreshIntent = Intent(ctx, VexiaWidgetProvider::class.java).apply { action = ACTION_REFRESH }
            val refreshPi = PendingIntent.getBroadcast(
                ctx, 702, refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val optIntent = Intent(ctx, VexiaWidgetProvider::class.java).apply { action = ACTION_OPTIMIZE }
            val optPi = PendingIntent.getBroadcast(
                ctx, 703, optIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (id in ids) {
                val views = RemoteViews(ctx.packageName, R.layout.vexia_widget).apply {
                    setImageViewBitmap(R.id.widget_hud_image, bmp)
                    setOnClickPendingIntent(R.id.widget_btn_mic, micPi)
                    setOnClickPendingIntent(R.id.widget_btn_optimize, optPi)
                    setOnClickPendingIntent(R.id.widget_btn_refresh_top, refreshPi)
                    setOnClickPendingIntent(R.id.widget_btn_refresh_mid, refreshPi)
                    setOnClickPendingIntent(R.id.widget_btn_refresh_bottom, refreshPi)
                }
                mgr.updateAppWidget(id, views)
            }
        }
    }
}
